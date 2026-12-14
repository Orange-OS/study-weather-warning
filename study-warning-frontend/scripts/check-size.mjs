// 实测大屏在不同窗口尺寸下的实际渲染尺寸与缩放比
import { spawn } from 'node:child_process'
import { setTimeout as sleep } from 'node:timers/promises'

const TARGET = process.argv[2] || 'http://192.168.1.8/'
const PORT = 9301
const CHROME = 'C:\\Program Files\\Google\\Chrome\\Application\\chrome.exe'

const chrome = spawn(CHROME, [
  '--headless=new', `--remote-debugging-port=${PORT}`,
  '--user-data-dir=' + process.env.TEMP + '\\cdp-size-' + Date.now(),
  '--window-size=1920,1080', '--enable-unsafe-swiftshader', '--use-angle=swiftshader',
  '--no-sandbox', '--disable-dev-shm-usage', '--hide-scrollbars',
  TARGET
], { stdio: 'ignore' })

let id = 0
const rpc = (ws, method, params = {}) => {
  const my = ++id
  return new Promise((res, rej) => {
    const on = (ev) => {
      const m = JSON.parse(ev.data)
      if (m.id === my) { ws.removeEventListener('message', on); m.error ? rej(new Error(JSON.stringify(m.error))) : res(m.result) }
    }
    ws.addEventListener('message', on)
    ws.send(JSON.stringify({ id: my, method, params }))
  })
}

const probe = (ws) => rpc(ws, 'Runtime.evaluate', {
  expression: `(() => {
    const stage = document.querySelector('.stage')
    const r = stage.getBoundingClientRect()
    const cs = getComputedStyle(stage)
    const screen = document.querySelector('.screen').getBoundingClientRect()
    const mapCanvas = document.querySelector('#map canvas')
    const mid = document.querySelector('.col.mid') ? document.querySelector('.col.mid').getBoundingClientRect() : null
    return {
      viewport: [window.innerWidth, window.innerHeight],
      dpr: window.devicePixelRatio,
      stageCss: [stage.clientWidth, stage.clientHeight],
      stageRendered: [Math.round(r.width), Math.round(r.height)],
      stageLeftRightGap: [Math.round(r.left), Math.round(window.innerWidth - r.right)],
      midWidth: mid ? Math.round(mid.width) : null,
      transform: cs.transform,
      screenRendered: [Math.round(screen.width), Math.round(screen.height)],
      mapCanvasBuffer: mapCanvas ? [mapCanvas.width, mapCanvas.height] : null,
      mapCanvasCss: mapCanvas ? [mapCanvas.clientWidth, mapCanvas.clientHeight] : null,
      scroll: [document.documentElement.scrollWidth, document.documentElement.scrollHeight]
    }
  })()`,
  returnByValue: true
})

const sizes = [
  [1920, 1080, '标准 16:9 大屏'],
  [2560, 1440, '2K 16:9'],
  [1366, 768, '笔记本 16:9 小屏'],
  [1920, 1200, '16:10（非 16:9）'],
  [1080, 1920, '竖屏'],
  [3840, 2160, '4K 16:9']
]

try {
  let targets
  for (let i = 0; i < 40; i++) {
    try { targets = await (await fetch(`http://127.0.0.1:${PORT}/json/list`)).json(); if (targets.some(t => t.type === 'page')) break } catch {}
    await sleep(250)
  }
  const ws = new WebSocket(targets.find(t => t.type === 'page').webSocketDebuggerUrl)
  await new Promise(r => ws.addEventListener('open', r, { once: true }))
  await rpc(ws, 'Runtime.enable')
  await rpc(ws, 'Emulation.setDeviceMetricsOverride', { width: 1920, height: 1080, deviceScaleFactor: 1, mobile: false })
  await sleep(18000)

  for (const [w, h, label] of sizes) {
    await rpc(ws, 'Emulation.setDeviceMetricsOverride', { width: w, height: h, deviceScaleFactor: 1, mobile: false })
    // deviceMetricsOverride 不一定会派发 resize 事件，手动补一次
    await rpc(ws, 'Runtime.evaluate', { expression: `window.dispatchEvent(new Event('resize'))` })
    await sleep(1800)
    const v = (await probe(ws)).result.value
    const scale = v.stageRendered[0] / 1920
    console.log(`${label.padEnd(16)} 视口 ${v.viewport.join('×').padEnd(10)} 缩放 ${scale.toFixed(3)}  stage=${v.stageCss.join('×')} → 实际 ${v.stageRendered.join('×')}  左右留边 ${v.stageLeftRightGap.join('/')}px  中列 ${v.midWidth}px  map ${v.mapCanvasCss ? v.mapCanvasCss.join('×') : '-'}`)
  }
  ws.close()
} catch (e) {
  console.error('failed:', e.message)
  process.exitCode = 1
} finally {
  chrome.kill()
}

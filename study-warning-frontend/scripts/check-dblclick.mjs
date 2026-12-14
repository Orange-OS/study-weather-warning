// 验证双击区县弹窗：双击地图某区县 → 弹窗出现 → 7 列预报数据
import { spawn } from 'node:child_process'
import { writeFile } from 'node:fs/promises'
import { setTimeout as sleep } from 'node:timers/promises'

const TARGET = process.argv[2] || 'http://192.168.1.8/'
const PORT = 9361
const CHROME = 'C:\\Program Files\\Google\\Chrome\\Application\\chrome.exe'

const chrome = spawn(CHROME, [
  '--headless=new', `--remote-debugging-port=${PORT}`,
  '--user-data-dir=' + process.env.TEMP + '\\cdp-dbl-' + Date.now(),
  '--window-size=1920,1080', '--enable-unsafe-swiftshader', '--use-angle=swiftshader',
  '--no-sandbox', '--disable-dev-shm-usage', '--hide-scrollbars', '--force-device-scale-factor=1',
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

const evalJs = async (ws, expression) => {
  const r = await rpc(ws, 'Runtime.evaluate', { expression, returnByValue: true, awaitPromise: true })
  if (r.exceptionDetails) {
    console.error('EVAL ERR:', (r.exceptionDetails.exception?.description || r.exceptionDetails.text || '').split('\n')[0])
    return null
  }
  return r.result.value
}

try {
  let targets
  for (let i = 0; i < 40; i++) {
    try { targets = await (await fetch(`http://127.0.0.1:${PORT}/json/list`)).json(); if (targets.some(t => t.type === 'page')) break } catch {}
    await sleep(250)
  }
  const ws = new WebSocket(targets.find(t => t.type === 'page').webSocketDebuggerUrl)
  await new Promise(r => ws.addEventListener('open', r, { once: true }))
  await rpc(ws, 'Runtime.enable')
  await rpc(ws, 'Page.enable')
  await rpc(ws, 'Emulation.setDeviceMetricsOverride', { width: 1920, height: 1080, deviceScaleFactor: 1, mobile: false })
  await sleep(19000)

  // 用地图当前中心计算屏幕坐标（中心点一定落在某个区县内）
  const pos = await evalJs(ws, `(() => {
    const m = window.__meteoMap
    const c = m.getCenter()
    const p = m.project(c)
    const r = document.querySelector('#map').getBoundingClientRect()
    const inBox = p.x >= 0 && p.y >= 0 && p.x <= r.width && p.y <= r.height
    return { x: Math.round(r.left + p.x), y: Math.round(r.top + p.y), center: [Number(c.lng.toFixed(3)), Number(c.lat.toFixed(3))], inBox }
  })()`)
  console.log('双击坐标:', JSON.stringify(pos))

  // 标准双击序列：down(1) up(1) down(2) up(2)
  const seq = [
    ['mousePressed', 1], ['mouseReleased', 1],
    ['mousePressed', 2], ['mouseReleased', 2]
  ]
  for (const [type, clickCount] of seq) {
    await rpc(ws, 'Input.dispatchMouseEvent', { type, x: pos.x, y: pos.y, button: 'left', clickCount })
    await sleep(70)
  }

  await sleep(2500)

  const state = await evalJs(ws, `(() => {
    const dlg = document.querySelector('.forecast-dialog')
    const cols = [...document.querySelectorAll('.df-col')]
    return {
      dialogVisible: !!dlg && getComputedStyle(dlg).display !== 'none',
      title: document.querySelector('.df-name')?.innerText || null,
      code: document.querySelector('.df-code')?.innerText || null,
      cols: cols.length,
      first: cols[0] ? cols[0].innerText.replace(/\\n/g, ' ').trim() : null,
      last: cols.length ? cols[cols.length - 1].innerText.replace(/\\n/g, ' ').trim() : null,
      loading: !!document.querySelector('.df-loading'),
      error: document.querySelector('.df-error')?.innerText?.trim() || null
    }
  })()`)
  console.log('弹窗状态:', JSON.stringify(state, null, 2))

  const shot = await rpc(ws, 'Page.captureScreenshot', { format: 'png' })
  await writeFile('_dblclick-forecast.png', Buffer.from(shot.data, 'base64'))
  console.log('saved _dblclick-forecast.png')

  ws.close()
} catch (e) {
  console.error('failed:', e.message)
  process.exitCode = 1
} finally {
  chrome.kill()
}

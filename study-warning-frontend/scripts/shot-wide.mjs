// 指定视口尺寸截图（验证宽屏铺满）
import { spawn } from 'node:child_process'
import { writeFile } from 'node:fs/promises'
import { setTimeout as sleep } from 'node:timers/promises'

const TARGET = process.argv[2] || 'http://192.168.1.8/'
const OUT = process.argv[3] || 'preview-wide.png'
const W = Number(process.argv[4] || 3440)
const H = Number(process.argv[5] || 1440)
const PORT = 9321
const CHROME = 'C:\\Program Files\\Google\\Chrome\\Application\\chrome.exe'

const chrome = spawn(CHROME, [
  '--headless=new', `--remote-debugging-port=${PORT}`,
  '--user-data-dir=' + process.env.TEMP + '\\cdp-wide-' + Date.now(),
  `--window-size=${W},${H}`, '--enable-unsafe-swiftshader', '--use-angle=swiftshader',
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
  await rpc(ws, 'Emulation.setDeviceMetricsOverride', { width: W, height: H, deviceScaleFactor: 1, mobile: false })
  await rpc(ws, 'Runtime.evaluate', { expression: `window.dispatchEvent(new Event('resize'))` })

  // 等瓦片与区县就绪
  for (let i = 0; i < 30; i++) {
    await sleep(1000)
    const r = await rpc(ws, 'Runtime.evaluate', {
      expression: `(() => {
        const m = window.__meteoMap
        if (!m) return { ok: false }
        let n = 0
        try { n = m.queryRenderedFeatures({ layers: ['districts-fill'] }).length } catch (e) { n = -1 }
        const w = document.querySelector('.mapwrap').getBoundingClientRect()
        const st = document.querySelector('.stage').getBoundingClientRect()
        return { ok: m.areTilesLoaded() && n > 0, fill: n, mapW: Math.round(w.width), stageW: Math.round(st.width) }
      })()`,
      returnByValue: true
    })
    if (r.result.value?.ok) { console.log('ready:', JSON.stringify(r.result.value)); break }
  }
  await sleep(1500)
  const shot = await rpc(ws, 'Page.captureScreenshot', { format: 'png' })
  await writeFile(OUT, Buffer.from(shot.data, 'base64'))
  console.log('saved', OUT, `(${W}x${H})`)
  ws.close()
} catch (e) {
  console.error('failed:', e.message)
  process.exitCode = 1
} finally {
  chrome.kill()
}

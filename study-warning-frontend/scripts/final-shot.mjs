// 用 CDP 真实等待渲染完成后再截图（虚拟时间截图对 MapLibre 首帧不可靠）
import { spawn } from 'node:child_process'
import { writeFile } from 'node:fs/promises'
import { setTimeout as sleep } from 'node:timers/promises'

const TARGET = process.argv[2] || 'http://192.168.1.8/'
const OUT = process.argv[3] || 'preview.png'
const SCALE = Number(process.argv[4] || 1)
const PORT = 9251
const CHROME = 'C:\\Program Files\\Google\\Chrome\\Application\\chrome.exe'

const chrome = spawn(CHROME, [
  '--headless=new', `--remote-debugging-port=${PORT}`,
  '--user-data-dir=' + process.env.TEMP + '\\cdp-shot-' + Date.now(),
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

try {
  let targets
  for (let i = 0; i < 40; i++) {
    try { targets = await (await fetch(`http://127.0.0.1:${PORT}/json/list`)).json(); if (targets.some(t => t.type === 'page')) break } catch {}
    await sleep(250)
  }
  const page = targets.find(t => t.type === 'page')
  const ws = new WebSocket(page.webSocketDebuggerUrl)
  await new Promise(r => ws.addEventListener('open', r, { once: true }))

  await rpc(ws, 'Runtime.enable')
  await rpc(ws, 'Page.enable')
  await rpc(ws, 'Emulation.setDeviceMetricsOverride', {
    width: 1920, height: 1080, deviceScaleFactor: SCALE, mobile: false
  })

  // 轮询直到地图瓦片就绪且区县面已渲染（最多 40s）
  let ready = false
  let info = null
  for (let i = 0; i < 40; i++) {
    await sleep(1000)
    const r = await rpc(ws, 'Runtime.evaluate', {
      expression: `(() => {
        const m = window.__meteoMap
        if (!m) return { ok: false }
        let n = 0
        try { n = m.queryRenderedFeatures({ layers: ['districts-fill'] }).length } catch (e) { n = -1 }
        return { ok: m.areTilesLoaded() && n > 0, tiles: m.areTilesLoaded(), fill: n, zoom: Number(m.getZoom().toFixed(2)) }
      })()`,
      returnByValue: true
    })
    info = r.result.value
    if (info && info.ok) { ready = true; break }
  }
  console.log('ready:', ready, JSON.stringify(info))
  await sleep(1200)

  const shot = await rpc(ws, 'Page.captureScreenshot', { format: 'png', captureBeyondViewport: false })
  await writeFile(OUT, Buffer.from(shot.data, 'base64'))
  console.log('saved', OUT)
  ws.close()
} catch (e) {
  console.error('shot failed:', e.message)
  process.exitCode = 1
} finally {
  chrome.kill()
}

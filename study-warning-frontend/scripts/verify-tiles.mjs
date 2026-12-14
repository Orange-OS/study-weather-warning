// 验证前端是否真的用上了 martin 矢量瓦片：图层、瓦片请求、渲染要素、颜色
import { spawn } from 'node:child_process'
import { setTimeout as sleep } from 'node:timers/promises'

const TARGET = process.argv[2] || 'http://192.168.1.8/'
const PORT = 9281
const CHROME = 'C:\\Program Files\\Google\\Chrome\\Application\\chrome.exe'

const chrome = spawn(CHROME, [
  '--headless=new', `--remote-debugging-port=${PORT}`,
  '--user-data-dir=' + process.env.TEMP + '\\cdp-tiles-' + Date.now(),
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

  // 记录瓦片请求
  const tileReqs = []
  await rpc(ws, 'Network.enable')
  ws.addEventListener('message', (ev) => {
    const msg = JSON.parse(ev.data)
    if (msg.method === 'Network.responseReceived') {
      const u = msg.params.response.url
      if (u.includes('/tiles/')) tileReqs.push(`${msg.params.response.status} ${u.replace(/^https?:\/\/[^/]+/, '')}`)
    }
  })

  // headless + swiftshader 下 WebGL 首帧较慢，等 22 秒再取样
  await sleep(22000)

  const r = await rpc(ws, 'Runtime.evaluate', {
    expression: `(() => {
      const m = window.__meteoMap
      if (!m) return { error: 'no map' }
      const src = m.getSource('districts')
      let rendered = -1
      try { rendered = m.queryRenderedFeatures({ layers: ['districts-fill'] }).length } catch (e) { rendered = -2 }
      const el = document.getElementById('map')
      const cx = el.clientWidth / 2, cy = el.clientHeight / 2
      let center = null
      try {
        const f = m.queryRenderedFeatures([cx, cy], { layers: ['districts-fill'] })
        center = f.map(x => x.properties)
      } catch (e) {}
      return {
        badge: document.querySelector('.map-title .c')?.innerText,
        sourceType: src ? src.type : 'missing',
        tiles: src && src.tiles ? src.tiles[0] : null,
        renderedFill: rendered,
        centerFeature: center,
        markers: document.querySelectorAll('.mk').length
      }
    })()`,
    returnByValue: true
  })
  console.log(JSON.stringify(r.result.value, null, 2))
  console.log('\ntile requests:', tileReqs.length)
  console.log([...new Set(tileReqs)].slice(0, 8).join('\n'))
  ws.close()
} catch (e) {
  console.error('failed:', e.message)
  process.exitCode = 1
} finally {
  chrome.kill()
}

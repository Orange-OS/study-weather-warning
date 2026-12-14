// 精确判断市域 bbox 四角是否都在画布内（map.getBounds 与容器尺寸口径不同，用 project 更准）
import { spawn } from 'node:child_process'
import { setTimeout as sleep } from 'node:timers/promises'

const TARGET = process.argv[2] || 'http://192.168.1.8/'
const PORT = 9431
const CHROME = 'C:\\Program Files\\Google\\Chrome\\Application\\chrome.exe'

const chrome = spawn(CHROME, [
  '--headless=new', `--remote-debugging-port=${PORT}`,
  '--user-data-dir=' + process.env.TEMP + '\\cdp-view-' + Date.now(),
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
  await sleep(22000)

  const r = await rpc(ws, 'Runtime.evaluate', {
    expression: `(() => {
      const m = window.__meteoMap
      const el = document.getElementById('map')
      const W = el.clientWidth, H = el.clientHeight
      const bb = { w: 113.525, s: 37.435, e: 115.483, n: 38.763 }
      const corners = {
        nw: m.project([bb.w, bb.n]),
        ne: m.project([bb.e, bb.n]),
        sw: m.project([bb.w, bb.s]),
        se: m.project([bb.e, bb.s])
      }
      const inside = (p) => p.x >= 0 && p.x <= W && p.y >= 0 && p.y <= H
      const margin = {
        left: Math.round(Math.min(corners.nw.x, corners.sw.x)),
        right: Math.round(W - Math.max(corners.ne.x, corners.se.x)),
        top: Math.round(Math.min(corners.nw.y, corners.ne.y)),
        bottom: Math.round(H - Math.max(corners.sw.y, corners.se.y))
      }
      return {
        zoom: Number(m.getZoom().toFixed(2)),
        canvas: [W, H],
        allInside: Object.values(corners).every(inside),
        margins: margin,
        corners: Object.fromEntries(Object.entries(corners).map(([k, v]) => [k, [Math.round(v.x), Math.round(v.y)]]))
      }
    })()`,
    returnByValue: true
  })
  console.log(JSON.stringify(r.result.value, null, 2))
  ws.close()
} catch (e) {
  console.error('failed:', e.message)
  process.exitCode = 1
} finally {
  chrome.kill()
}

// 检查时间轴水平/垂直是否居中
import { spawn } from 'node:child_process'
import { setTimeout as sleep } from 'node:timers/promises'

const TARGET = process.argv[2] || 'http://192.168.1.8/'
const PORT = 9401
const CHROME = 'C:\\Program Files\\Google\\Chrome\\Application\\chrome.exe'

const chrome = spawn(CHROME, [
  '--headless=new', `--remote-debugging-port=${PORT}`,
  '--user-data-dir=' + process.env.TEMP + '\\cdp-tlc2-' + Date.now(),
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
      const rect = (el) => { const b = el.getBoundingClientRect(); return { cx: Math.round(b.left + b.width / 2), cy: Math.round(b.top + b.height / 2), w: Math.round(b.width), h: Math.round(b.height), top: Math.round(b.top), bottom: Math.round(b.bottom) } }
      const panelEl = document.querySelector('.col.mid .panel:last-child')
      const panel = rect(panelEl)
      const timeline = rect(document.querySelector('.timeline'))
      const items = rect(document.querySelector('.tl-items'))
      const label = rect(document.querySelector('.tl-label'))
      const next = rect(document.querySelector('.tl-next'))
      const nodes = [...document.querySelectorAll('.tl')].map(e => rect(e))
      const firstNode = nodes[0]
      const card = document.querySelector('.map-card')?.getBoundingClientRect()
      const title = document.querySelector('.map-title')?.getBoundingClientRect()
      const legend = document.querySelector('.map-legend')?.getBoundingClientRect()
      return {
        panel,
        timeline,
        horizontalOffsetPx: items.cx - panel.cx,
        verticalOffsetPx: firstNode.cy - panel.cy,
        itemsWidth: items.w,
        labelWidth: label.w,
        nextWidth: next.w,
        nodeCentersX: nodes.map(n => n.cx),
        nodeCount: nodes.length,
        slots: [...document.querySelectorAll('.tl .tm')].map(e => e.innerText),
        nodeCenterY: firstNode.cy,
        timelineHeight: timeline.h,
        card: card ? { left: Math.round(card.left), top: Math.round(card.top), bottom: Math.round(card.bottom), right: Math.round(card.right) } : null,
        cardOverlapsTitle: card && title ? Math.round(title.bottom - card.top) : null,
        cardOverlapsLegend: card && legend ? Math.round(card.bottom - legend.top) : null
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

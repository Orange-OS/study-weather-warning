// 检查头部布局：溢出、元素位置、数值是否正确
import { spawn } from 'node:child_process'
import { setTimeout as sleep } from 'node:timers/promises'

const TARGET = process.argv[2] || 'http://192.168.1.8/'
const PORT = 9261
const CHROME = 'C:\\Program Files\\Google\\Chrome\\Application\\chrome.exe'

const chrome = spawn(CHROME, [
  '--headless=new', `--remote-debugging-port=${PORT}`,
  '--user-data-dir=' + process.env.TEMP + '\\cdp-head-' + Date.now(),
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
  const ws = new WebSocket(targets.find(t => t.type === 'page').webSocketDebuggerUrl)
  await new Promise(r => ws.addEventListener('open', r, { once: true }))
  await rpc(ws, 'Runtime.enable')
  await rpc(ws, 'Emulation.setDeviceMetricsOverride', { width: 1920, height: 1080, deviceScaleFactor: 1, mobile: false })
  await sleep(7000)

  const r = await rpc(ws, 'Runtime.evaluate', {
    expression: `(() => {
      const h = document.querySelector('header')
      const hr = h.getBoundingClientRect()
      const box = (sel) => {
        const el = document.querySelector(sel)
        if (!el) return null
        const b = el.getBoundingClientRect()
        return { l: Math.round(b.left), r: Math.round(b.right), w: Math.round(b.width) }
      }
      const stats = [...document.querySelectorAll('.hstat')].map(el => ({
        text: el.innerText.replace(/\\n/g, ' '),
        w: Math.round(el.getBoundingClientRect().width),
        right: Math.round(el.getBoundingClientRect().right)
      }))
      return {
        header: { h: Math.round(hr.height), scrollW: h.scrollWidth, clientW: h.clientWidth, overflow: h.scrollWidth > h.clientWidth + 1 },
        brand: box('.brand'),
        statsBox: box('.hstats'),
        right: box('.hright'),
        clock: document.querySelector('.clock .t')?.innerText,
        date: document.querySelector('.clock .d')?.innerText,
        stats,
        daybarWidth: document.querySelector('.daybar i')?.style.width,
        bodyOverflow: document.documentElement.scrollWidth > window.innerWidth
      }
    })()`,
    returnByValue: true
  })
  console.log(JSON.stringify(r.result.value, null, 2))
  ws.close()
} catch (e) {
  console.error('failed:', e.message)
} finally {
  chrome.kill()
}

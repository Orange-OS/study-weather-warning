// 检查趋势图 X 轴标签：是否显示完整「时:分」、是否重叠、是否在容器内
import { spawn } from 'node:child_process'
import { setTimeout as sleep } from 'node:timers/promises'

const TARGET = process.argv[2] || 'http://192.168.1.8/'
const PORT = 9411
const CHROME = 'C:\\Program Files\\Google\\Chrome\\Application\\chrome.exe'

const chrome = spawn(CHROME, [
  '--headless=new', `--remote-debugging-port=${PORT}`,
  '--user-data-dir=' + process.env.TEMP + '\\cdp-trend-' + Date.now(),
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
      const wrap = document.querySelector('.trend-labels')
      const spans = [...document.querySelectorAll('.trend-labels span')]
      const boxes = spans.map(e => { const b = e.getBoundingClientRect(); return { t: e.innerText, l: Math.round(b.left), r: Math.round(b.right) } })
      let overlaps = 0
      for (let i = 1; i < boxes.length; i++) if (boxes[i].l < boxes[i - 1].r) overlaps++
      const parent = document.querySelector('.trend').getBoundingClientRect()
      return {
        labels: boxes.map(b => b.t),
        hasMinutes: boxes.every(b => b.t.includes(':')),
        count: boxes.length,
        overlaps,
        insideContainer: boxes.every(b => b.l >= parent.left - 1 && b.r <= parent.right + 1),
        firstLeft: boxes[0]?.l,
        lastRight: boxes[boxes.length - 1]?.r,
        container: { l: Math.round(parent.left), r: Math.round(parent.right) }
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

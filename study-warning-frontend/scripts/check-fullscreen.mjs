// 验证地图全屏按钮：初始尺寸 -> 点击放大 -> 再点恢复
import { spawn } from 'node:child_process'
import { writeFile } from 'node:fs/promises'
import { setTimeout as sleep } from 'node:timers/promises'

const TARGET = process.argv[2] || 'http://192.168.1.8/'
const PORT = 9291
const CHROME = 'C:\\Program Files\\Google\\Chrome\\Application\\chrome.exe'

const chrome = spawn(CHROME, [
  '--headless=new', `--remote-debugging-port=${PORT}`,
  '--user-data-dir=' + process.env.TEMP + '\\cdp-fs-' + Date.now(),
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

const measure = (ws) => rpc(ws, 'Runtime.evaluate', {
  expression: `(() => {
    const w = document.querySelector('.mapwrap')
    const r = w.getBoundingClientRect()
    const canvas = document.querySelector('#map canvas')
    const btn = document.querySelector('.map-fs')
    return {
      box: [Math.round(r.left), Math.round(r.top), Math.round(r.width), Math.round(r.height)],
      canvas: canvas ? [canvas.clientWidth, canvas.clientHeight] : null,
      btnText: btn ? btn.getAttribute('title') : null,
      expanded: w.classList.contains('is-full')
    }
  })()`,
  returnByValue: true
})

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
  await sleep(20000)

  console.log('1) 初始:', JSON.stringify((await measure(ws)).result.value))

  await rpc(ws, 'Runtime.evaluate', { expression: `document.querySelector('.map-fs').click()` })
  await sleep(1500)
  const full = (await measure(ws)).result.value
  console.log('2) 点击后:', JSON.stringify(full))
  const shot1 = await rpc(ws, 'Page.captureScreenshot', { format: 'png' })
  await writeFile('_fullscreen.png', Buffer.from(shot1.data, 'base64'))

  await rpc(ws, 'Runtime.evaluate', { expression: `document.querySelector('.map-fs').click()` })
  await sleep(1500)
  console.log('3) 再点后:', JSON.stringify((await measure(ws)).result.value))

  console.log('saved _fullscreen.png')
  ws.close()
} catch (e) {
  console.error('failed:', e.message)
  process.exitCode = 1
} finally {
  chrome.kill()
}

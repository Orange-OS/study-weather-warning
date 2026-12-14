// 确认地图右下角只剩「数据更新时间」一行
import { spawn } from 'node:child_process'
import { setTimeout as sleep } from 'node:timers/promises'

const TARGET = process.argv[2] || 'http://192.168.1.8/'
const PORT = 9451
const CHROME = 'C:\\Program Files\\Google\\Chrome\\Application\\chrome.exe'

const chrome = spawn(CHROME, [
  '--headless=new', `--remote-debugging-port=${PORT}`,
  '--user-data-dir=' + process.env.TEMP + '\\cdp-clock-' + Date.now(),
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
  await sleep(20000)

  const r = await rpc(ws, 'Runtime.evaluate', {
    expression: `(() => {
      const el = document.querySelector('.map-clock')
      return {
        text: el ? el.innerText.replace(/\\n/g, ' | ') : null,
        lines: el ? el.innerText.split('\\n').length : 0,
        containsNextRun: el ? el.innerText.includes('下一轮') : null,
        containsSource: el ? el.innerText.includes('Open-Meteo') : null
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

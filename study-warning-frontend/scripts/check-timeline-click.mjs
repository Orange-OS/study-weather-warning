// 验证时间轴节点可点击：点击后 KPI/列表/地图点位/时间轴高亮一起切换
import { spawn } from 'node:child_process'
import { writeFile } from 'node:fs/promises'
import { setTimeout as sleep } from 'node:timers/promises'

const TARGET = process.argv[2] || 'http://192.168.1.8/'
const PORT = 9371
const CHROME = 'C:\\Program Files\\Google\\Chrome\\Application\\chrome.exe'

const chrome = spawn(CHROME, [
  '--headless=new', `--remote-debugging-port=${PORT}`,
  '--user-data-dir=' + process.env.TEMP + '\\cdp-tlc-' + Date.now(),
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

const snapshot = (ws) => evalJs(ws, `(() => {
  const tl = [...document.querySelectorAll('.tl')]
  const active = document.querySelector('.tl.now')
  const rows = [...document.querySelectorAll('.list .lrow')]
  const markers = [...document.querySelectorAll('.mk')].map(e => e.querySelector('.tag')?.innerText.replace(/\\n/g,' ').trim())
  return {
    activeSlot: active ? active.querySelector('.tm')?.innerText : null,
    tlLabel: document.querySelector('.tl-label b')?.innerText,
    kpiTime: document.querySelector('.panel .tail')?.innerText.trim(),
    kpiAvg: document.querySelector('.kpi .val')?.innerText.trim(),
    listTop: rows[0]?.innerText.replace(/\\n/g,' ').trim(),
    marker0: markers[0],
    slots: tl.map(e => e.querySelector('.tm')?.innerText)
  }
})()`)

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
  await sleep(26000)

  console.log('初始     :', JSON.stringify(await snapshot(ws)))

  // 点击时间轴第 2 个节点（较早一档）
  const clicked = await evalJs(ws, `(() => {
    const tl = [...document.querySelectorAll('.tl')]
    const t = tl[1]
    t.click()
    return t.querySelector('.tm')?.innerText
  })()`)
  await sleep(1800)
  console.log(`点 ${clicked} 后:`, JSON.stringify(await snapshot(ws)))
  const shot = await rpc(ws, 'Page.captureScreenshot', { format: 'png' })
  await writeFile('_timeline-click.png', Buffer.from(shot.data, 'base64'))

  // 点回最后一档
  const back = await evalJs(ws, `(() => {
    const tl = [...document.querySelectorAll('.tl')]
    const t = tl[tl.length - 1]
    t.click()
    return t.querySelector('.tm')?.innerText
  })()`)
  await sleep(1500)
  console.log(`点 ${back} 后:`, JSON.stringify(await snapshot(ws)))

  ws.close()
} catch (e) {
  console.error('failed:', e.message)
  process.exitCode = 1
} finally {
  chrome.kill()
}

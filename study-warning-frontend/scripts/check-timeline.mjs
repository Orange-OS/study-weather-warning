// 验证「区县实况」时间档位选择：默认最新、切换后列表数据变化
import { spawn } from 'node:child_process'
import { writeFile } from 'node:fs/promises'
import { setTimeout as sleep } from 'node:timers/promises'

const TARGET = process.argv[2] || 'http://192.168.1.8/'
const PORT = 9351
const CHROME = 'C:\\Program Files\\Google\\Chrome\\Application\\chrome.exe'

const chrome = spawn(CHROME, [
  '--headless=new', `--remote-debugging-port=${PORT}`,
  '--user-data-dir=' + process.env.TEMP + '\\cdp-time-' + Date.now(),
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
  const rows = [...document.querySelectorAll('.list .lrow')]
  const first = rows[0]
  return {
    selectValue: document.querySelector('.time-select input')?.value || null,
    rowCount: rows.length,
    top3: rows.slice(0, 3).map(r => r.innerText.replace(/\\n/g, ' ').trim()),
    last: rows.length ? rows[rows.length - 1].innerText.replace(/\\n/g, ' ').trim() : null,
    kpiAvg: document.querySelector('.kpi .val')?.innerText.trim(),
    optionCount: 0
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
  await sleep(18000)

  console.log('默认状态 :', JSON.stringify(await snapshot(ws)))

  // 打开下拉，统计选项
  await evalJs(ws, `document.querySelector('.time-select .el-select__wrapper, .time-select .el-input__wrapper')?.click()`)
  await sleep(800)
  const opts = await evalJs(ws, `[...document.querySelectorAll('.time-select-popper .el-select-dropdown__item')].map(e => e.innerText.trim())`)
  console.log('可选档位 :', JSON.stringify(opts))

  // 选第 3 个（更早一档）
  await evalJs(ws, `(() => {
    const items = [...document.querySelectorAll('.time-select-popper .el-select-dropdown__item')]
    const target = items[2] || items[items.length - 1]
    target.click()
    return target.innerText.trim()
  })()`)
  await sleep(1200)
  console.log('切到较早 :', JSON.stringify(await snapshot(ws)))
  const shot = await rpc(ws, 'Page.captureScreenshot', { format: 'png' })
  await writeFile('_time-pick.png', Buffer.from(shot.data, 'base64'))

  // 切回最新
  await evalJs(ws, `document.querySelector('.time-select .el-select__wrapper, .time-select .el-input__wrapper')?.click()`)
  await sleep(700)
  await evalJs(ws, `(() => {
    const items = [...document.querySelectorAll('.time-select-popper .el-select-dropdown__item')]
    items[0].click()
    return items[0].innerText.trim()
  })()`)
  await sleep(1200)
  console.log('切回最新 :', JSON.stringify(await snapshot(ws)))

  ws.close()
} catch (e) {
  console.error('failed:', e.message)
  process.exitCode = 1
} finally {
  chrome.kill()
}

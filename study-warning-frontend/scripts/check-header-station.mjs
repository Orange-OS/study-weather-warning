// 验证：标题居中且无图标、站点可单独显隐
import { spawn } from 'node:child_process'
import { writeFile } from 'node:fs/promises'
import { setTimeout as sleep } from 'node:timers/promises'

const TARGET = process.argv[2] || 'http://192.168.1.8/'
const PORT = 9421
const CHROME = 'C:\\Program Files\\Google\\Chrome\\Application\\chrome.exe'

const chrome = spawn(CHROME, [
  '--headless=new', `--remote-debugging-port=${PORT}`,
  '--user-data-dir=' + process.env.TEMP + '\\cdp-hdr-' + Date.now(),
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

const headerState = (ws) => evalJs(ws, `(() => {
  const h = document.querySelector('header').getBoundingClientRect()
  const t = document.querySelector('.brand-t').getBoundingClientRect()
  const mark = document.querySelector('.brand-mark')
  const stats = document.querySelector('.h-left').getBoundingClientRect()
  const right = document.querySelector('.h-right').getBoundingClientRect()
  const dl = document.querySelector('.deco-l')?.getBoundingClientRect()
  const dr = document.querySelector('.deco-r')?.getBoundingClientRect()
  return {
    headerCenterX: Math.round(h.left + h.width / 2),
    titleCenterX: Math.round(t.left + t.width / 2),
    offset: Math.round((t.left + t.width / 2) - (h.left + h.width / 2)),
    iconExists: !!mark,
    overlapLeft: Math.round(stats.right - t.left),
    overlapRight: Math.round(t.right - right.left),
    decoLeft: dl ? { left: Math.round(dl.left), right: Math.round(dl.right), cy: Math.round(dl.top + dl.height / 2) } : null,
    decoRight: dr ? { left: Math.round(dr.left), right: Math.round(dr.right), cy: Math.round(dr.top + dr.height / 2) } : null,
    titleCenterY: Math.round(t.top + t.height / 2),
    decoVsStatsGap: dl ? Math.round(dl.left - stats.right) : null,
    decoVsClockGap: dr ? Math.round(right.left - dr.right) : null,
    leftGap: Math.round(t.left - stats.right),
    rightGap: Math.round(right.left - t.right),
    gapDelta: Math.round((t.left - stats.right) - (right.left - t.right)),
    midCenter: Math.round((stats.right + right.left) / 2)
  }
})()`)

const visibilityState = (ws) => evalJs(ws, `(() => {
  const all = [...document.querySelectorAll('.mk')]
  return {
    markersTotal: all.length,
    markersVisible: all.filter(e => e.style.display !== 'none').length,
    rows: document.querySelectorAll('.list .lrow').length,
    hiddenRows: [...document.querySelectorAll('.list .lrow.is-hidden')].map(r => r.querySelector('.nm')?.innerText)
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
  await sleep(22000)

  console.log('头部    :', JSON.stringify(await headerState(ws)))
  console.log('显隐初始:', JSON.stringify(await visibilityState(ws)))

  // 点第 3、4 行的眼睛
  for (const idx of [2, 3]) {
    await evalJs(ws, `(() => {
      const rows = [...document.querySelectorAll('.list .lrow')]
      rows[${idx}].querySelector('.eye').click()
      return true
    })()`)
    await sleep(500)
  }
  console.log('隐藏两个:', JSON.stringify(await visibilityState(ws)))
  const shot = await rpc(ws, 'Page.captureScreenshot', { format: 'png' })
  await writeFile('_header-hide.png', Buffer.from(shot.data, 'base64'))

  // 恢复
  for (const idx of [2, 3]) {
    await evalJs(ws, `(() => {
      const rows = [...document.querySelectorAll('.list .lrow')]
      rows[${idx}].querySelector('.eye').click()
      return true
    })()`)
    await sleep(400)
  }
  console.log('恢复    :', JSON.stringify(await visibilityState(ws)))

  ws.close()
} catch (e) {
  console.error('failed:', e.message)
  process.exitCode = 1
} finally {
  chrome.kill()
}

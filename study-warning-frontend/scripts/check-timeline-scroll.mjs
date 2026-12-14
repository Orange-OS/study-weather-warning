// 验证时间轴铺满 + 横向滚动能力
import { spawn } from 'node:child_process'
import { writeFile } from 'node:fs/promises'
import { setTimeout as sleep } from 'node:timers/promises'

const TARGET = process.argv[2] || 'http://192.168.1.8/'
const PORT = 9441
const CHROME = 'C:\\Program Files\\Google\\Chrome\\Application\\chrome.exe'

const chrome = spawn(CHROME, [
  '--headless=new', `--remote-debugging-port=${PORT}`,
  '--user-data-dir=' + process.env.TEMP + '\\cdp-tlscroll-' + Date.now(),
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

  const state = (ws) => evalJs(ws, `(() => {
    const sc = document.querySelector('.tl-items')
    const tr = document.querySelector('.tl-track')
    const nodes = [...document.querySelectorAll('.tl')]
    const first = nodes[0], last = nodes[nodes.length - 1]
    const panel = document.querySelector('.col.mid .panel:last-child').getBoundingClientRect()
    const label = document.querySelector('.tl-label').getBoundingClientRect()
    const next = document.querySelector('.tl-next').getBoundingClientRect()
    const scRect = sc.getBoundingClientRect()
    return {
      nodes: nodes.length,
      scrollable: sc.scrollWidth > sc.clientWidth + 1,
      clientWidth: Math.round(sc.clientWidth),
      scrollWidth: Math.round(sc.scrollWidth),
      scrollLeft: Math.round(sc.scrollLeft),
      trackWidth: Math.round(tr.getBoundingClientRect().width),
      labelRight: Math.round(label.right),
      scLeft: Math.round(scRect.left),
      scRight: Math.round(scRect.right),
      nextLeft: Math.round(next.left),
      firstTm: first?.querySelector('.tm')?.innerText,
      lastTm: last?.querySelector('.tm')?.innerText,
      activeTm: document.querySelector('.tl.now')?.querySelector('.tm')?.innerText || null,
      activeVisible: (() => {
        const a = document.querySelector('.tl.now')
        if (!a) return null
        const r = a.getBoundingClientRect()
        return r.left >= scRect.left - 1 && r.right <= scRect.right + 1
      })()
    }
  })()`)

  console.log('初始:', JSON.stringify(await state(ws), null, 2))
  const shot = await rpc(ws, 'Page.captureScreenshot', { format: 'png' })
  await writeFile('_timeline-scroll.png', Buffer.from(shot.data, 'base64'))

  // 向左滚到最老
  await evalJs(ws, `document.querySelector('.tl-items').scrollLeft = 0`)
  await sleep(700)
  console.log('滚到最左:', JSON.stringify(await state(ws)))

  ws.close()
} catch (e) {
  console.error('failed:', e.message)
  process.exitCode = 1
} finally {
  chrome.kill()
}

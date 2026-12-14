// 验证图层控制（Element Plus 版）：popover 面板、el-radio 底图、el-checkbox 叠加层
import { spawn } from 'node:child_process'
import { writeFile } from 'node:fs/promises'
import { setTimeout as sleep } from 'node:timers/promises'

const TARGET = process.argv[2] || 'http://192.168.1.8/'
const PORT = 9341
const CHROME = 'C:\\Program Files\\Google\\Chrome\\Application\\chrome.exe'

const chrome = spawn(CHROME, [
  '--headless=new', `--remote-debugging-port=${PORT}`,
  '--user-data-dir=' + process.env.TEMP + '\\cdp-ep-' + Date.now(),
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

const state = (ws) => evalJs(ws, `(() => {
  const m = window.__meteoMap
  const src = m.getSource('base')
  const vis = (id) => { try { return m.getLayoutProperty(id, 'visibility') || 'visible' } catch (e) { return 'missing' } }
  const pop = document.querySelector('.map-layer-pop')
  return {
    popover: !!pop && getComputedStyle(pop).display !== 'none',
    elRadioCount: document.querySelectorAll('.map-layer-pop .el-radio').length,
    elCheckboxCount: document.querySelectorAll('.map-layer-pop .el-checkbox').length,
    checkedRadio: document.querySelector('.map-layer-pop .el-radio.is-checked')?.innerText.trim(),
    baseTile: src && src.tiles ? src.tiles[0].split('/services/')[1]?.split('/MapServer')[0] : null,
    fill: vis('districts-fill'),
    border: vis('districts-line'),
    city: vis('city-line'),
    markersVisible: [...document.querySelectorAll('.mk')].filter(e => e.style.display !== 'none').length,
    elButtons: document.querySelectorAll('.map-tools .el-button').length,
    tags: document.querySelectorAll('.link .el-tag').length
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

  console.log('初始     :', JSON.stringify(await state(ws)))

  await evalJs(ws, `document.querySelectorAll('.map-tools .el-button')[0].click()`)
  await sleep(800)
  console.log('打开面板 :', JSON.stringify(await state(ws)))

  await evalJs(ws, `[...document.querySelectorAll('.map-layer-pop .el-radio')].find(e => e.innerText.includes('卫星')).click()`)
  await sleep(3200)
  console.log('切卫星   :', JSON.stringify(await state(ws)))
  const s1 = await rpc(ws, 'Page.captureScreenshot', { format: 'png' })
  await writeFile('_ep-imagery.png', Buffer.from(s1.data, 'base64'))

  // 逐个点击并等待 Vue 更新，避免同步点击被批处理覆盖
  for (const label of ['区县气温', '监测点位', '市界轮廓']) {
    await evalJs(ws, `(() => {
      const box = [...document.querySelectorAll('.map-layer-pop .el-checkbox')].find(e => e.innerText.includes('${label}'))
      box.querySelector('input').click()
      return true
    })()`)
    await sleep(450)
  }
  await sleep(1200)
  console.log('改叠加层 :', JSON.stringify(await state(ws)))
  const s2 = await rpc(ws, 'Page.captureScreenshot', { format: 'png' })
  await writeFile('_ep-city.png', Buffer.from(s2.data, 'base64'))

  await evalJs(ws, `[...document.querySelectorAll('.map-layer-pop .el-radio')].find(e => e.innerText.includes('暗灰')).click()`)
  await sleep(500)
  for (const [label, want] of [['区县气温', true], ['区县边界', true], ['监测点位', true], ['市界轮廓', false]]) {
    await evalJs(ws, `(() => {
      const box = [...document.querySelectorAll('.map-layer-pop .el-checkbox')].find(e => e.innerText.includes('${label}'))
      if (box.classList.contains('is-checked') !== ${want}) box.querySelector('input').click()
      return true
    })()`)
    await sleep(450)
  }
  await sleep(1800)
  console.log('恢复默认 :', JSON.stringify(await state(ws)))

  ws.close()
} catch (e) {
  console.error('failed:', e.message)
  process.exitCode = 1
} finally {
  chrome.kill()
}

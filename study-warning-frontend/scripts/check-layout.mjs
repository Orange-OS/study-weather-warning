// 去掉底栏后的布局检查：无 footer、列表不溢出、各面板高度合理
import { spawn } from 'node:child_process'
import { setTimeout as sleep } from 'node:timers/promises'

const TARGET = process.argv[2] || 'http://192.168.1.8/'
const PORT = 9391
const CHROME = 'C:\\Program Files\\Google\\Chrome\\Application\\chrome.exe'

const chrome = spawn(CHROME, [
  '--headless=new', `--remote-debugging-port=${PORT}`,
  '--user-data-dir=' + process.env.TEMP + '\\cdp-lay-' + Date.now(),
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
      const h = (sel) => { const e = document.querySelector(sel); return e ? Math.round(e.getBoundingClientRect().height) : null }
      const lb = document.querySelector('.lbody')
      const rows = [...document.querySelectorAll('.list .lrow')]
      const lbTop = lb ? lb.getBoundingClientRect().top : 0
      const lastBottom = rows.length ? Math.round(rows[rows.length - 1].getBoundingClientRect().bottom - lbTop) : 0
      return {
        footerExists: !!document.querySelector('footer'),
        footerText: document.querySelector('footer')?.innerText?.slice(0, 40) || null,
        screenRows: getComputedStyle(document.querySelector('.screen')).gridTemplateRows,
        bodyH: h('.body'),
        mapwrapH: h('.mapwrap'),
        timelineH: h('.col.mid .panel:last-child'),
        kpiH: h('.col.left .panel:nth-child(1)'),
        listPanelH: h('.col.left .panel:nth-child(2)'),
        trendH: h('.col.left .panel:nth-child(3)'),
        forecastH: h('.col.right .panel:nth-child(1)'),
        pipelineH: h('.col.right .panel:nth-child(3)'),
        listRows: rows.length,
        lbodyH: lb ? Math.round(lb.getBoundingClientRect().height) : null,
        lastRowBottom: lastBottom,
        listOverflow: lb ? lastBottom > lb.getBoundingClientRect().height + 1 : null,
        docOverflow: document.documentElement.scrollHeight > window.innerHeight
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

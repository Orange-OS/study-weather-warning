// 读线上/本地页面的地图容器状态：class、滤镜、瓦片源、图层与着色
import { spawn } from 'node:child_process'
import { setTimeout as sleep } from 'node:timers/promises'

const TARGET = process.argv[2] || 'http://localhost:4173/'
const PORT = 9241
const CHROME = 'C:\\Program Files\\Google\\Chrome\\Application\\chrome.exe'

const chrome = spawn(CHROME, [
  '--headless=new', `--remote-debugging-port=${PORT}`,
  '--user-data-dir=' + process.env.TEMP + '\\cdp-state-' + Date.now(),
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
  const page = targets.find(t => t.type === 'page')
  const ws = new WebSocket(page.webSocketDebuggerUrl)
  await new Promise(r => ws.addEventListener('open', r, { once: true }))
  await rpc(ws, 'Runtime.enable')
  await rpc(ws, 'Log.enable')

  const events = []
  ws.addEventListener('message', (ev) => {
    const msg = JSON.parse(ev.data)
    if (msg.method === 'Runtime.exceptionThrown') {
      const d = msg.params.exceptionDetails
      events.push('EXCEPTION: ' + (d.exception?.description || d.text || '').split('\n')[0])
    }
    if (msg.method === 'Runtime.consoleAPICalled') {
      const txt = msg.params.args.map((a) => a.value ?? a.description ?? a.type).join(' ')
      if (msg.params.type === 'error' || msg.params.type === 'warning') events.push(`console.${msg.params.type}: ${txt}`.slice(0, 300))
    }
    if (msg.method === 'Log.entryAdded' && msg.params.entry.level === 'error') {
      events.push('log: ' + String(msg.params.entry.text).slice(0, 300))
    }
  })
  await sleep(14000)
  if (events.length) {
    console.log('--- page errors ---')
    console.log([...new Set(events)].slice(0, 12).join('\n'))
    console.log('--- end errors ---')
  }

  const r = await rpc(ws, 'Runtime.evaluate', {
    expression: `(() => {
      const m = window.__meteoMap
      const el = document.getElementById('map')
      const cv = el.querySelector('canvas')
      const src = m && m.getSource('base')
      const view = m ? m.getBounds() : null
      return {
        mapClass: el.className,
        viewBounds: view ? [Number(view.getWest().toFixed(3)), Number(view.getSouth().toFixed(3)), Number(view.getEast().toFixed(3)), Number(view.getNorth().toFixed(3))] : null,
        cityFullyVisible: view ? (view.getWest() <= 113.525 && view.getEast() >= 115.483 && view.getSouth() <= 37.435 && view.getNorth() >= 38.763) : null,
        canvasFilter: cv ? getComputedStyle(cv).filter : 'no canvas',
        tileUrl: src && src.tiles ? src.tiles[0] : null,
        tilesLoaded: m ? m.areTilesLoaded() : null,
        zoom: m ? Number(m.getZoom().toFixed(2)) : null,
        fill: m ? JSON.stringify(m.getPaintProperty('districts-fill','fill-color')).slice(0,260) : null,
        fillOpacity: m ? JSON.stringify(m.getPaintProperty('districts-fill','fill-opacity')) : null,
        rasterBrightnessMin: m ? m.getPaintProperty('base','raster-brightness-min') : null,
        rasterBrightnessMax: m ? m.getPaintProperty('base','raster-brightness-max') : null,
        renderedAtCenter: (() => {
          if (!m) return null
          const el = document.getElementById('map')
          const feats = m.queryRenderedFeatures([el.clientWidth / 2, el.clientHeight / 2], { layers: ['districts-fill'] })
          return feats.slice(0, 2).map(f => f.properties)
        })(),
        renderedCount: (() => {
          if (!m) return null
          try { return m.queryRenderedFeatures({ layers: ['districts-fill'] }).length } catch (e) { return 'err: ' + e.message }
        })(),
        stageScale: (() => { const s = document.querySelector('.stage'); return s ? getComputedStyle(s).transform : null })(),
        viewport: [window.innerWidth, window.innerHeight]
      }
    })()`,
    returnByValue: true
  })
  if (r.exceptionDetails) {
    console.log('EVAL EXCEPTION:', JSON.stringify(r.exceptionDetails, null, 2).slice(0, 1200))
  }
  console.log(JSON.stringify(r.result?.value ?? r.result ?? null, null, 2))
  ws.close()
} catch (e) {
  console.error('failed:', e.message)
} finally {
  chrome.kill()
}

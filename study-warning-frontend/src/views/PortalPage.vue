<script setup>
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import { RouterLink, useRouter } from 'vue-router'
import ConsoleIcon from '../components/console/ConsoleIcon.vue'
import monitorThumb from '../assets/images/screen-monitor-thumb.svg'
import warningThumb from '../assets/images/screen-warning-thumb.svg'
import serviceThumb from '../assets/images/screen-service-thumb.svg'

const router = useRouter()
const toast = ref('')
let toastTimer = null

/* 1920×1080 等比缩放：取宽高比值的较小者，禁止只按宽度缩放 */
const scale = ref(1)
const stageWidth = ref(1920)
const stageHeight = ref(1080)
function fit() {
  const nextScale = Math.min(window.innerWidth / 1920, window.innerHeight / 1080) || 1
  scale.value = nextScale
  stageWidth.value = Math.max(1920, window.innerWidth / nextScale)
  stageHeight.value = Math.max(1080, window.innerHeight / nextScale)
}
onMounted(() => { fit(); window.addEventListener('resize', fit) })
onBeforeUnmount(() => { window.removeEventListener('resize', fit); window.clearTimeout(toastTimer) })

const screens = [
  { key: 'monitor', name: '气象监测大屏', en: 'METEOROLOGICAL MONITORING', thumb: monitorThumb, status: '运行正常 22站在线', dot: 'green', route: '/dashboard' },
  { key: 'warning', name: '预警指挥大屏', en: 'EARLY WARNING COMMAND', thumb: warningThumb, status: '2条预警生效 · 黄色预警', dot: 'yellow', badge: '2条预警生效' },
  { key: 'service', name: '气象服务大屏', en: 'METEOROLOGICAL SERVICE', thumb: serviceThumb, status: '运行正常 趋势 · 实况 · 预报', dot: 'green' }
]

const businessModules = [
  { key: 'workbench', name: '工作台', en: 'WORKBENCH', icon: 'grid', status: '运行正常', dot: 'green' },
  { key: 'stations', name: '站点管理', en: 'STATION MANAGEMENT', icon: 'pin', status: '22个站点 · 1需关注', dot: 'green' },
  { key: 'data', name: '数据管理', en: 'DATA MANAGEMENT', icon: 'database', status: '已接入 800 条', dot: 'none' },
  { key: 'alert', name: '预警发布', en: 'ALERT PUBLISH', icon: 'alert-triangle', status: '2条待发布', dot: 'yellow' },
  { key: 'tasks', name: '任务调度', en: 'TASK SCHEDULING', icon: 'calendar', status: '4个任务运行中', dot: 'green' },
  { key: 'users', name: '用户权限', en: 'USER PERMISSIONS', icon: 'users', status: '22人 · 3个角色', dot: 'green' },
  { key: 'settings', name: '系统设置', en: 'SYSTEM SETTINGS', icon: 'settings', status: '配置版本 V2.4.1', dot: 'green', routeName: 'system' }
]

function showToast(message) {
  toast.value = message
  window.clearTimeout(toastTimer)
  toastTimer = window.setTimeout(() => { toast.value = '' }, 2400)
}
function openBizModule(item) {
  if (item.routeName) router.push({ name: item.routeName })
  else showToast(`${item.name}模块页面将在后续阶段接入`)
}
function openScreen(item) {
  if (item.route) router.push(item.route)
  else showToast(`${item.name}将在后续阶段接入`)
}
</script>

<template>
  <div class="portal-page" translate="no">
    <div class="portal-stage" :style="{ width: `${stageWidth}px`, height: `${stageHeight}px`, transform: `translate(-50%, -50%) scale(${scale})` }">
      <!-- 背景层留在 stage 内，用切图原始尺寸：顶 1920×187 / 底 1920×255 -->
      <img class="portal-art portal-art-top" src="../assets/images/portal-top-scene.png" alt="" aria-hidden="true" />
      <img class="portal-art portal-art-bottom" src="../assets/images/portal-bridge-bottom.png" alt="" aria-hidden="true" />

      <!-- 内嵌面板：左右各留 124px、顶 108px 给山塔、底 142px 给桥水面 -->
      <main class="portal-frame" aria-label="气象智慧平台导航中心">
        <header class="portal-header">
          <div class="brand">
            <svg class="brand-logo" viewBox="0 0 48 36" fill="none" aria-hidden="true">
              <path d="M13 29h22a8 8 0 0 0 1.2-15.9A12.5 12.5 0 0 0 12 12.8 8.5 8.5 0 0 0 13 29Z" />
              <path d="M17 24c3-4 8-5 12-2" />
            </svg>
            <div class="brand-text">
              <h1>气象智慧平台</h1>
              <span class="en">METEOROLOGICAL INTELLIGENCE PLATFORM</span>
            </div>
          </div>
          <div class="nav-title">
            <strong>导航中心</strong>
            <span>NAVIGATION CENTER</span>
          </div>
          <div class="user">
            <span class="user-avatar"><ConsoleIcon name="user" :size="22" :stroke-width="1.5" /></span>
            <span class="user-name">
              <b>管理员</b>
              <i>ADMIN</i>
            </span>
            <svg class="user-caret" viewBox="0 0 12 12" fill="none" aria-hidden="true">
              <path d="m2.5 4.5 3.5 3.5 3.5-3.5" />
            </svg>
          </div>
        </header>

        <div class="portal-main">
          <section class="col">
            <div class="section-head">
              <svg class="section-icon" viewBox="0 0 24 24" fill="none" aria-hidden="true">
                <rect x="3" y="3" width="7" height="7" rx="1.2" />
                <rect x="14" y="3" width="7" height="7" rx="1.2" />
                <rect x="3" y="14" width="7" height="7" rx="1.2" />
                <rect x="14" y="14" width="7" height="7" rx="1.2" />
              </svg>
              <h2>大屏中心</h2><span class="en">LARGE SCREEN CENTER</span>
              <span class="line"></span><span class="note">已接入 3 个大屏 · 支持扩展</span>
            </div>
            <div class="stack screens">
              <article v-for="s in screens" :key="s.key" class="card screen-card" role="button" tabindex="0"
                @click="openScreen(s)" @keydown.enter.prevent="openScreen(s)">
                <img class="thumb" :src="s.thumb" alt="" aria-hidden="true" />
                <span v-if="s.badge" class="badge">{{ s.badge }}</span>
                <div class="screen-body">
                  <h3>{{ s.name }}</h3><span class="en">{{ s.en }}</span>
                  <div class="status" :class="{ warn: s.dot === 'yellow' }">
                    <i class="dot" :class="s.dot"></i>{{ s.status }}
                  </div>
                  <span class="enter">进入 ›</span>
                </div>
              </article>
              <article class="card add" role="button" tabindex="0" @click="showToast('新增大屏功能将在后续阶段接入')">
                <span class="plus">+</span><h3>新增大屏</h3>
                <span class="en">ADD NEW SCREEN</span><p>自定义布局 · 支持扩展</p>
              </article>
            </div>
          </section>

          <section class="col">
            <div class="section-head">
              <svg class="section-icon" viewBox="0 0 24 24" fill="none" aria-hidden="true">
                <rect x="3" y="3" width="7" height="7" rx="1.2" />
                <rect x="14" y="3" width="7" height="7" rx="1.2" />
                <rect x="3" y="14" width="7" height="7" rx="1.2" />
                <rect x="14" y="14" width="7" height="7" rx="1.2" />
              </svg>
              <h2>业务管理</h2><span class="en">BUSINESS MANAGEMENT</span>
              <span class="line"></span><span class="note">7 个模块</span>
            </div>
            <div class="stack biz">
              <article v-for="item in businessModules" :key="item.key" class="card"
                :class="{ wide: item.key === 'settings' }" role="button" tabindex="0"
                @click="openBizModule(item)" @keydown.enter.prevent="openBizModule(item)">
                <div class="biz-head">
                  <ConsoleIcon :name="item.icon" :size="28" :stroke-width="1.3" />
                  <div><h3>{{ item.name }}</h3><span class="en">{{ item.en }}</span></div>
                </div>
                <div class="status" :class="{ warn: item.dot === 'yellow' }">
                  <i v-if="item.dot !== 'none'" class="dot" :class="item.dot"></i>{{ item.status }}
                </div>
                <span class="enter">进入 ›</span>
              </article>

              <section class="card overview">
                <div class="overview-title">
                  <svg class="overview-icon" viewBox="0 0 24 24" fill="none" aria-hidden="true">
                    <path d="M5 20V10M11 20V5M17 20v-7" />
                  </svg>
                  <div><h3>系统概况</h3><span class="en">SYSTEM OVERVIEW</span></div>
                </div>
                <div class="metric"><span>在线站点</span><b>22/22</b><span>全部正常运行</span></div>
                <div class="metric"><span>今日数据</span><b>800</b><span>条 · 实时同步</span></div>
                <div class="metric"><span>生效预警</span><b class="warn-num">2</b><span>条 · 黄色预警</span></div>
                <div class="metric"><span>任务成功率</span><b>99.2%</b><span>近24小时无重大异常</span></div>
              </section>
            </div>
          </section>
        </div>

      </main>

      <footer class="frame-footer">
          <span class="footer-left">
            <span class="footer-item"><i class="dot green"></i>系统运行正常</span>
            <span class="footer-divider" aria-hidden="true"></span>
            <span class="footer-item">数据最后同步 22:40:12</span>
          </span>
          <span class="footer-version">版本 V2.4.1</span>
      </footer>

      <div v-if="toast" class="toast" role="status">{{ toast }}</div>
    </div>
  </div>
</template>

<style scoped>
.portal-page {
  position: fixed; inset: 0; overflow: hidden;
  background: radial-gradient(120% 90% at 50% 40%, #071426 0%, #040B14 100%);
  color: #E8F0F7;
  font-family: "MiSans", "PingFang SC", "Microsoft YaHei", sans-serif;
}
.portal-stage {
  position: absolute; left: 50%; top: 50%;
  width: 1920px; height: 1080px; transform-origin: center;
}
.portal-art {
  position: absolute; left: 0; width: 100%; z-index: 0; pointer-events: none;
  -webkit-mask-image: linear-gradient(90deg, transparent 0%, #000 4%, #000 96%, transparent 100%);
  mask-image: linear-gradient(90deg, transparent 0%, #000 4%, #000 96%, transparent 100%);
}
.portal-art-top { top: 0; height: 187px; object-fit: cover; object-position: center top; opacity: .95; }
.portal-art-bottom { bottom: 0; height: 255px; object-fit: cover; object-position: center bottom; filter: brightness(.88) saturate(.7); }

.portal-frame {
  position: absolute; left: 8px; right: 8px; top: 0; bottom: 150px;
  z-index: 1; padding: 68px 43px 0;
  display: flex; flex-direction: column;
  background: transparent;
  border: 0; border-radius: 0;
  box-shadow: none;
  transform: none;
}
.portal-header { height: 80px; flex: none; display: flex; align-items: center; gap: 72px; margin-bottom: 28px; }
/* 兼容项目全局 header 样式，仅在本组件内抵消 */
.portal-header { padding: 0 6px; }
.portal-header::before,
.portal-header::after { content: none; display: none; }
.portal-header h1 { font-size: 34px; line-height: 1.1; letter-spacing: 1px; margin: 0; font-weight: 600; white-space: nowrap; }
.en { font-size: 10px; color: #93A7BC; letter-spacing: .6px; }
.brand { display: flex; align-items: center; gap: 13px; flex: none; }
.brand-logo { width: 58px; height: 44px; flex: none; color: #4CC4E8; stroke: currentColor; stroke-width: 1.8; stroke-linecap: round; stroke-linejoin: round; }
.brand-text .en { display: block; margin-top: 2px; color: #63C8E7; font-size: 13px; line-height: 1; letter-spacing: 1px; white-space: nowrap; }
.nav-title { display: flex; flex-direction: column; align-items: flex-start; flex: none; gap: 2px; font-size: 26px; line-height: 1.1; font-weight: 500; color: #E8F0F7; white-space: nowrap; }
.nav-title strong { font-weight: 500; }
.nav-title span { font-size: 11px; line-height: 1; font-weight: 400; color: #7EA3BC; letter-spacing: 1px; }
.user { margin-left: auto; display: flex; align-items: center; flex: none; gap: 10px; font-size: 18px; color: #E8F0F7; }
.user-avatar {
  width: 38px; height: 38px; flex: none; display: inline-flex; align-items: center; justify-content: center;
  border: 1px solid rgba(126,166,200,.5); border-radius: 50%; color: #78CDEB;
}
.user-name { display: flex; flex-direction: column; align-items: flex-start; gap: 1px; line-height: 1.15; }
.user-name b { font-size: 18px; font-weight: 500; color: #E8F0F7; }
.user-name i { font-style: normal; font-size: 11px; color: #93A7BC; letter-spacing: .4px; }
.user-caret { width: 14px; height: 14px; flex: none; stroke: #93A7BC; stroke-width: 1.5; stroke-linecap: round; stroke-linejoin: round; margin-left: 2px; }

.portal-main { flex: 1; min-height: 0; display: grid; grid-template-columns: 560px minmax(0,1fr); column-gap: 20px; }
.col { display: flex; flex-direction: column; min-height: 0; min-width: 0; gap: 0; }
.section-head { height: 40px; flex: none; display: flex; align-items: center; gap: 10px; }
.section-icon { width: 22px; height: 22px; flex: none; color: #45C2E2; stroke: currentColor; stroke-width: 1.7; }
.section-head h2 { margin: 0; font-size: 26px; line-height: 1; font-weight: 500; letter-spacing: 1px; color: #E8F0F7; white-space: nowrap; }
.section-head .line { flex: 1; height: 1px; background: linear-gradient(90deg, rgba(46,185,214,.65), transparent); }
.section-head .note { font-size: 13px; color: #93A7BC; white-space: nowrap; }

.stack { flex: 1; min-height: 0; display: grid; gap: 14px; }
.screens { grid-template-rows: repeat(4, minmax(0,1fr)); }
.biz { grid-template-columns: repeat(2, minmax(0,1fr)); grid-template-rows: repeat(3, minmax(0,1fr)) .9fr .9fr; }

.card {
  position: relative; min-height: 0; overflow: hidden; cursor: pointer;
  border: 1px solid rgba(126,166,200,.16); border-radius: 10px;
  background: linear-gradient(180deg, rgba(10,25,44,.92), rgba(9,20,36,.9));
  box-shadow: inset 0 1px 0 rgba(126,196,230,.08);
  padding: 14px;
}
.card:hover { border-color: rgba(46,185,214,.45); }
.card h3 { font-size: 20px; font-weight: 500; }
.wide { grid-column: 1 / -1; }

.thumb { position: absolute; left: 0; right: 0; top: 0; width: 100%; height: calc(100% - 76px); object-fit: cover; }
.screen-card::after {
  content: ""; position: absolute; inset: 0;
  background: linear-gradient(180deg, transparent 40%, rgba(10,22,36,.95) 72%);
}
.screen-body { position: absolute; left: 14px; right: 14px; bottom: 0; height: 76px; z-index: 1; display: flex; flex-direction: column; justify-content: center; }
.badge {
  position: absolute; top: 10px; right: 10px; z-index: 2; font-size: 13px; color: #F2B544;
  border: 1px solid rgba(242,181,68,.45); border-radius: 12px; padding: 3px 9px; background: rgba(10,22,36,.88);
}
.status { font-size: 13px; color: #93A7BC; margin-top: 4px; }
.biz .status { position: absolute; left: 14px; bottom: 12px; margin: 0; }
.warn { color: #F2B544; }
.dot { display: inline-block; width: 6px; height: 6px; border-radius: 50%; margin-right: 6px; box-shadow: none; animation: none; }
.dot.green { background: #34C38F; } .dot.yellow { background: #F2B544; }
.enter {
  position: absolute; right: 14px; bottom: 10px; font-size: 13px; color: #93A7BC;
  border: 1px solid rgba(126,166,200,.22); border-radius: 13px; padding: 3px 11px;
}
.screen-body .enter { right: 0; bottom: 26px; }
.biz-head { display: flex; gap: 10px; align-items: flex-start; color: #2EB9D6; }
.biz-head h3 { color: #E8F0F7; font-size: 20px; }

.add { display: flex; flex-direction: column; align-items: center; justify-content: center; border-style: dashed; background: rgba(10,22,36,.55); }
.add .plus {
  width: 38px; height: 38px; margin-bottom: 6px; border: 1px solid rgba(46,185,214,.55);
  border-radius: 50%; display: flex; align-items: center; justify-content: center; color: #2EB9D6; font-size: 20px;
}
.add p { font-size: 13px; color: #93A7BC; margin-top: 4px; }

.overview { grid-column: 1 / -1; display: flex; align-items: center; gap: 0; }
.overview-title { display: flex; align-items: center; gap: 10px; flex: 0 0 174px; }
.overview-icon { width: 24px; height: 24px; flex: none; color: #2EB9D6; stroke: currentColor; stroke-width: 1.8; stroke-linecap: round; }
.overview-title h3 { margin: 0; font-size: 20px; line-height: 1.1; }
.overview-title .en { display: block; margin-top: 2px; }
.metric { flex: 1; min-width: 0; padding-left: 22px; border-left: 1px solid rgba(126,166,200,.16); }
.metric span { display: block; font-size: 13px; color: #93A7BC; }
.metric b { display: block; margin: 4px 0 3px; font-size: 32px; line-height: 1; font-weight: 600; color: #2EB9D6; font-family: "Bahnschrift", "DIN Alternate", "Segoe UI", sans-serif; }
.metric b.warn-num { color: #F2B544; }

.frame-footer {
  position: absolute; left: 62px; right: 62px; bottom: 14px; z-index: 1;
  height: 26px; display: flex; justify-content: space-between; align-items: center;
  font-size: 15px; color: #93A7BC; border-top: 0;
  text-shadow: 0 1px 3px rgba(0,0,0,.55);
}
.footer-left { display: flex; align-items: center; gap: 14px; }
.footer-item { display: inline-flex; align-items: center; gap: 7px; white-space: nowrap; }
.footer-item .dot { width: 8px; height: 8px; margin-right: 0; }
.footer-divider { width: 1px; height: 18px; background: rgba(126,166,200,.35); }
.footer-version { white-space: nowrap; }
.toast {
  position: absolute; left: 50%; top: 16px; z-index: 20; transform: translateX(-50%);
  padding: 8px 20px; border-radius: 999px; font-size: 13px;
  border: 1px solid rgba(126,166,200,.25); background: rgba(6,13,22,.94);
}
</style>

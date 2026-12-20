<script setup>
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import { RouterView, useRoute, useRouter } from 'vue-router'
import ConsoleIcon from '../../components/console/ConsoleIcon.vue'
import WeatherIcon from '../../components/WeatherIcon.vue'
import { useConsoleStage } from '../../composables/useConsoleStage'
import { ensureWorkbenchData, useWorkbenchData } from '../../composables/useWorkbenchData'
import { ADMIN_MENU } from '../../config/adminMenu'
import adminBg from '../../assets/images/admin-bg.png'

const route = useRoute()
const router = useRouter()
const { scale, stageWidth, stageHeight } = useConsoleStage()
const { weather, searchStations } = useWorkbenchData()

// 后台与工作台共用同一份实况快照，进入后台即开始加载
ensureWorkbenchData()

/* ── 当前标题 / 菜单高亮 ─────────────────────────────────── */

const userName = ref('管理员')
try {
  const raw =
    sessionStorage.getItem('weather-console-user') ||
    localStorage.getItem('weather-console-user') ||
    'null'
  const saved = JSON.parse(raw)
  if (saved && typeof saved.name === 'string' && saved.name) userName.value = saved.name
} catch {
  // 忽略损坏的本地缓存
}

const heading = computed(() => route.meta.heading || '工作台')
const subtitle = computed(() => String(route.meta.subtitle || '').replace('{user}', userName.value))
const currentMenuKey = computed(() => route.meta.menuKey || 'workbench')

function openMenu(item) {
  if (route.name !== item.routeName) router.push({ name: item.routeName })
}

function goDashboard() {
  router.push({ name: 'dashboard' })
}

/* ── 时钟 ─────────────────────────────────────────────────── */

const now = ref(new Date())
let clockTimer = null
const WEEKDAYS = ['星期日', '星期一', '星期二', '星期三', '星期四', '星期五', '星期六']
const pad2 = (value) => String(value).padStart(2, '0')

const dateText = computed(() => {
  const value = now.value
  return `${value.getFullYear()}-${pad2(value.getMonth() + 1)}-${pad2(value.getDate())}`
})
const weekdayText = computed(() => WEEKDAYS[now.value.getDay()])
const timeText = computed(
  () => `${pad2(now.value.getHours())}:${pad2(now.value.getMinutes())}:${pad2(now.value.getSeconds())}`
)

/* ── 顶部搜索 ─────────────────────────────────────────────── */

const keyword = ref('')
const searchOpen = ref(false)
const searchWrapRef = ref(null)
const searchInputRef = ref(null)

const menuResults = computed(() => {
  const kw = keyword.value.trim()
  if (!kw) return []
  return ADMIN_MENU.filter((item) => item.label.includes(kw)).map((item) => ({
    type: 'menu',
    key: `menu-${item.key}`,
    label: item.label,
    sub: '后台菜单',
    routeName: item.routeName
  }))
})

const stationResults = computed(() => {
  const kw = keyword.value.trim()
  if (!kw) return []
  return searchStations.value
    .filter(
      (station) =>
        station.label.includes(kw) || station.sub.includes(kw) || String(station.code).includes(kw)
    )
    .slice(0, 5)
    .map((station) => ({
      type: 'station',
      key: `station-${station.code}`,
      label: station.label,
      sub: `${station.sub} · ${station.code}`
    }))
})

const searchResults = computed(() => [...menuResults.value, ...stationResults.value])

function selectResult(result) {
  keyword.value = ''
  searchOpen.value = false
  if (result.type === 'menu') router.push({ name: result.routeName })
  else router.push({ name: 'admin-stations', query: { code: result.key.replace('station-', '') } })
}

function submitSearch() {
  const first = searchResults.value[0]
  if (first) selectResult(first)
  else if (keyword.value.trim()) notify(`未找到「${keyword.value.trim()}」相关内容`)
}

function closeSearch() {
  searchOpen.value = false
  searchInputRef.value?.blur()
}

function onKeydown(event) {
  if ((event.ctrlKey || event.metaKey) && event.key.toLowerCase() === 'k') {
    event.preventDefault()
    searchInputRef.value?.focus()
    searchInputRef.value?.select()
    if (keyword.value.trim()) searchOpen.value = true
  }
}

function onDocumentMouseDown(event) {
  if (searchOpen.value && searchWrapRef.value && !searchWrapRef.value.contains(event.target)) {
    searchOpen.value = false
  }
}

/* ── 提示 ─────────────────────────────────────────────────── */

const toast = ref('')
let toastTimer = null

function notify(message) {
  toast.value = message
  window.clearTimeout(toastTimer)
  toastTimer = window.setTimeout(() => {
    toast.value = ''
  }, 2400)
}

function onBell() {
  notify('暂无新的预警消息')
}

onMounted(() => {
  clockTimer = window.setInterval(() => {
    now.value = new Date()
  }, 1000)
  window.addEventListener('keydown', onKeydown)
  document.addEventListener('mousedown', onDocumentMouseDown)
})

onBeforeUnmount(() => {
  window.clearInterval(clockTimer)
  window.clearTimeout(toastTimer)
  window.removeEventListener('keydown', onKeydown)
  document.removeEventListener('mousedown', onDocumentMouseDown)
})
</script>

<template>
  <div class="admin-page" translate="no">
    <div
      class="admin-stage"
      :style="{
        width: `${stageWidth}px`,
        height: `${stageHeight}px`,
        transform: `translate(-50%, -50%) scale(${scale})`
      }"
    >
      <img class="admin-bg" :src="adminBg" alt="" aria-hidden="true" />
      <div class="admin-scrim" aria-hidden="true"></div>

      <div class="admin-shell">
        <aside class="admin-side">
          <div class="side-brand">
            <svg class="brand-logo" viewBox="0 0 64 64" fill="none" aria-hidden="true">
              <circle cx="31" cy="34" r="16" />
              <ellipse cx="31" cy="34" rx="23" ry="7.4" transform="rotate(-18 31 34)" />
              <ellipse cx="31" cy="34" rx="23" ry="7.4" transform="rotate(30 31 34)" opacity=".55" />
              <circle cx="50" cy="11.5" r="4.2" />
              <path d="M50 3.4v2.2M50 17.4v2.2M41.9 11.5h2.2M55.9 11.5h2.2" />
              <path d="M20 44.5c2.6-3 6.9-3.6 9.9-1.2 2.5-2.7 7-2.3 8.9.9" />
            </svg>
            <div class="brand-copy">
              <b>石家庄市气象局</b>
              <span>SHIJIAZHUANG METEOROLOGICAL BUREAU</span>
            </div>
          </div>

          <div class="side-title">
            <h2>气象监测后台</h2>
            <span>METEOROLOGICAL MONITORING</span>
          </div>

          <nav class="side-nav" aria-label="后台菜单">
            <button
              v-for="item in ADMIN_MENU"
              :key="item.key"
              type="button"
              class="nav-item"
              :class="{ active: currentMenuKey === item.key }"
              :aria-current="currentMenuKey === item.key ? 'page' : undefined"
              @click="openMenu(item)"
            >
              <ConsoleIcon :name="item.icon" :size="21" :stroke-width="1.55" />
              <span>{{ item.label }}</span>
              <ConsoleIcon
                v-if="currentMenuKey !== item.key"
                class="nav-arrow"
                name="chevron-right"
                :size="16"
                :stroke-width="1.5"
              />
            </button>
          </nav>

          <div class="side-foot">
            <span class="side-foot-dot" aria-hidden="true"></span>
            <span>系统运行正常</span>
          </div>
        </aside>

        <div class="admin-main">
          <header class="admin-header">
            <div class="head-title">
              <h1>{{ heading }}</h1>
              <p>{{ subtitle }}</p>
            </div>

            <div class="head-tools">
              <div class="tool-weather" :title="`湿度 ${weather.humidity}%`">
                <WeatherIcon :type="weather.text" :size="38" />
                <div class="weather-copy">
                  <div class="weather-line">
                    <b>{{ weather.city }}</b>
                    <span>{{ weather.text }}</span>
                    <strong>{{ Math.round(weather.temp) }}°C</strong>
                  </div>
                  <div class="weather-sub">
                    湿度 {{ weather.humidity }}%　风速 {{ weather.windSpeed }}m/s　{{ weather.windDir }}
                  </div>
                </div>
              </div>

              <span class="tool-sep" aria-hidden="true"></span>

              <div class="tool-time">
                <ConsoleIcon class="time-icon" name="calendar" :size="30" :stroke-width="1.4" />
                <div class="time-copy">
                  <b>{{ dateText }}</b>
                  <span>{{ weekdayText }} {{ timeText }}</span>
                </div>
              </div>

              <button class="tool-bell" type="button" title="消息通知" @click="onBell">
                <ConsoleIcon name="bell" :size="23" :stroke-width="1.45" />
                <i class="bell-badge" aria-hidden="true">3</i>
              </button>

              <div class="tool-user">
                <span class="user-avatar">
                  <ConsoleIcon name="user" :size="23" :stroke-width="1.4" />
                </span>
                <span class="user-copy">
                  <b>{{ userName }}</b>
                  <span>系统管理员</span>
                </span>
              </div>

              <button class="btn-screen" type="button" @click="goDashboard">
                <ConsoleIcon name="monitor" :size="19" :stroke-width="1.5" />
                <span>返回大屏</span>
              </button>
            </div>
          </header>

          <div ref="searchWrapRef" class="admin-search-row">
            <label class="admin-search">
              <ConsoleIcon name="search" :size="17" :stroke-width="1.6" />
              <input
                ref="searchInputRef"
                v-model="keyword"
                type="text"
                name="admin-search"
                autocomplete="off"
                placeholder="搜索站点、数据、预警、任务..."
                aria-label="搜索站点、数据、预警、任务"
                @focus="searchOpen = !!keyword.trim()"
                @input="searchOpen = true"
                @keydown.enter.prevent="submitSearch"
                @keydown.esc.prevent="closeSearch"
              />
              <kbd>Ctrl + K</kbd>
            </label>

            <div v-if="searchOpen && keyword.trim()" class="search-drop" role="listbox">
              <button
                v-for="result in searchResults"
                :key="result.key"
                type="button"
                class="search-item"
                role="option"
                @click="selectResult(result)"
              >
                <ConsoleIcon
                  :name="result.type === 'menu' ? 'grid' : 'pin'"
                  :size="15"
                  :stroke-width="1.5"
                />
                <b>{{ result.label }}</b>
                <span>{{ result.sub }}</span>
              </button>
              <p v-if="!searchResults.length" class="search-empty">未找到相关内容</p>
            </div>
          </div>

          <div class="admin-route">
            <RouterView />
          </div>
        </div>
      </div>

      <div v-if="toast" class="admin-toast" role="status">{{ toast }}</div>
    </div>
  </div>
</template>

<style scoped>
.admin-page {
  --console-accent: #4fc3ff;
  --console-line: rgba(78, 146, 214, 0.32);
  --console-line-strong: rgba(96, 178, 250, 0.6);
  --console-text: #dcebfa;
  --console-muted: #8fa9c4;
  font-family: "MiSans", "PingFang SC", "Microsoft YaHei", "Segoe UI", sans-serif;
  position: fixed;
  inset: 0;
  overflow: hidden;
  color: var(--console-text);
  background: #050c1a;
}

.admin-stage {
  position: absolute;
  left: 50%;
  top: 50%;
  transform-origin: center center;
}

.admin-bg {
  position: absolute;
  inset: 0;
  z-index: 0;
  width: 100%;
  height: 100%;
  object-fit: cover;
  pointer-events: none;
  user-select: none;
}

.admin-scrim {
  position: absolute;
  inset: 0;
  z-index: 1;
  pointer-events: none;
  background:
    radial-gradient(52% 60% at 78% 40%, rgba(22, 62, 120, 0.16), transparent 70%),
    linear-gradient(180deg, rgba(3, 9, 20, 0.16) 0%, rgba(3, 9, 20, 0.32) 100%);
}

.admin-shell {
  position: absolute;
  inset: 0;
  z-index: 2;
  display: grid;
  grid-template-columns: 286px minmax(0, 1fr);
}

/* ── 左侧栏 ─────────────────────────────────────────────── */
.admin-side {
  position: relative;
  display: flex;
  flex-direction: column;
  min-height: 0;
  padding: 22px 20px 26px 24px;
  border-right: 1px solid rgba(86, 148, 214, 0.14);
  background: linear-gradient(180deg, rgba(4, 12, 27, 0.72) 0%, rgba(4, 11, 25, 0.46) 62%, rgba(4, 11, 25, 0.2) 100%);
}

.side-brand {
  display: flex;
  align-items: center;
  gap: 11px;
  flex: none;
}

.brand-logo {
  width: 48px;
  height: 48px;
  flex: none;
  color: #6fd4ff;
  stroke: currentColor;
  stroke-width: 1.4;
  stroke-linecap: round;
  stroke-linejoin: round;
  filter: drop-shadow(0 0 9px rgba(79, 195, 255, 0.38));
}

.brand-copy b {
  display: block;
  font-size: 21px;
  line-height: 1.1;
  font-weight: 600;
  letter-spacing: 1px;
  color: #f1f8ff;
  white-space: nowrap;
}

.brand-copy span {
  display: block;
  margin-top: 5px;
  font-size: 7px;
  letter-spacing: 0.55px;
  color: #7d9ec0;
  white-space: nowrap;
}

.side-title {
  flex: none;
  margin-top: 48px;
  padding-left: 2px;
}

.side-title h2 {
  margin: 0;
  font-size: 29px;
  line-height: 1.1;
  font-weight: 600;
  letter-spacing: 1.5px;
  color: #f4f9ff;
  white-space: nowrap;
  text-shadow: 0 2px 16px rgba(0, 0, 0, 0.5);
}

.side-title span {
  display: block;
  margin-top: 10px;
  font-size: 9px;
  letter-spacing: 1.15px;
  color: #7fa2c5;
  white-space: nowrap;
}

.side-nav {
  flex: none;
  margin-top: 38px;
  display: flex;
  flex-direction: column;
  gap: 5px;
}

.nav-item {
  position: relative;
  display: flex;
  align-items: center;
  gap: 13px;
  width: 100%;
  height: 49px;
  padding: 0 15px;
  border: 1px solid transparent;
  border-radius: 8px;
  background: transparent;
  color: #b8cfe6;
  font: inherit;
  font-size: 18px;
  letter-spacing: 0.6px;
  text-align: left;
  cursor: pointer;
  transition: background 0.16s, border-color 0.16s, color 0.16s;
}

.nav-item > .console-icon:first-child {
  flex: none;
  color: #93b9dc;
}

.nav-item > span {
  flex: 1;
  min-width: 0;
  white-space: nowrap;
}

.nav-item .nav-arrow {
  flex: none;
  color: #6b8fb0;
  transition: transform 0.16s, color 0.16s;
}

.nav-item:hover {
  color: #eef8ff;
  background: rgba(64, 138, 220, 0.12);
}

.nav-item:hover > .console-icon:first-child {
  color: #a9d8ff;
}

.nav-item:hover .nav-arrow {
  color: #a9d8ff;
  transform: translateX(2px);
}

.nav-item.active {
  color: #ffffff;
  border-color: rgba(94, 180, 252, 0.55);
  background: linear-gradient(90deg, rgba(38, 112, 200, 0.72) 0%, rgba(18, 76, 154, 0.4) 62%, rgba(10, 48, 104, 0.12) 100%);
  box-shadow:
    inset 0 1px 0 rgba(166, 216, 255, 0.22),
    0 0 22px rgba(42, 124, 222, 0.24);
}

.nav-item.active > .console-icon:first-child {
  color: #86e0ff;
  filter: drop-shadow(0 0 8px rgba(79, 195, 255, 0.55));
}

.side-foot {
  margin-top: auto;
  display: flex;
  align-items: center;
  gap: 9px;
  padding-left: 4px;
  font-size: 12px;
  letter-spacing: 0.5px;
  color: #7c9bbb;
}

.side-foot-dot {
  width: 7px;
  height: 7px;
  border-radius: 50%;
  background: #35d6a4;
  box-shadow: 0 0 10px rgba(53, 214, 164, 0.9);
}

/* ── 右侧主区 ───────────────────────────────────────────── */
.admin-main {
  display: flex;
  flex-direction: column;
  min-width: 0;
  min-height: 0;
  padding: 16px 60px 24px 24px;
}

.admin-header {
  flex: none;
  display: flex;
  align-items: center;
  gap: 24px;
  height: 74px;
  /* 抵消 main.css 里大屏 header 的全局 padding 与上下装饰线 */
  padding: 0;
}

.admin-header::before,
.admin-header::after {
  content: none;
  display: none;
}

.head-title {
  position: relative;
  min-width: 0;
  padding-left: 18px;
}

.head-title::before {
  content: "";
  position: absolute;
  left: 0;
  top: 3px;
  width: 5px;
  height: 28px;
  border-radius: 3px;
  background: linear-gradient(180deg, #a4ecff, #2f8fe0);
  box-shadow: 0 0 12px rgba(79, 195, 255, 0.7);
}

.head-title h1 {
  margin: 0;
  font-size: 30px;
  line-height: 1.1;
  font-weight: 600;
  letter-spacing: 2px;
  color: #f4f9ff;
  white-space: nowrap;
}

.head-title p {
  margin: 13px 0 0;
  font-size: 13.5px;
  letter-spacing: 0.5px;
  color: #95b1cd;
  white-space: nowrap;
}

.head-tools {
  flex: none;
  margin-left: auto;
  display: flex;
  align-items: center;
  gap: 22px;
}

.tool-weather {
  display: flex;
  align-items: center;
  gap: 10px;
}

.weather-copy {
  display: flex;
  flex-direction: column;
  gap: 5px;
}

.weather-line {
  display: flex;
  align-items: baseline;
  gap: 10px;
  font-size: 16px;
  letter-spacing: 0.4px;
  color: #dcebfa;
  white-space: nowrap;
}

.weather-line b {
  font-weight: 500;
}

.weather-line strong {
  font-family: "Bahnschrift", "DIN Alternate", "Segoe UI", sans-serif;
  font-size: 22px;
  font-weight: 600;
  color: #ffffff;
}

.weather-sub {
  font-size: 12px;
  letter-spacing: 0.2px;
  color: #8ea9c5;
  white-space: nowrap;
}

.tool-sep {
  width: 1px;
  height: 38px;
  flex: none;
  background: linear-gradient(180deg, transparent, rgba(120, 170, 220, 0.45), transparent);
}

.tool-time {
  display: flex;
  align-items: center;
  gap: 10px;
  flex: none;
}

.time-icon {
  color: #7fcaf2;
  flex: none;
}

.time-copy b {
  display: block;
  font-family: "Bahnschrift", "DIN Alternate", "Segoe UI", sans-serif;
  font-size: 17px;
  font-weight: 500;
  letter-spacing: 0.4px;
  color: #e4f0fc;
  white-space: nowrap;
}

.time-copy span {
  display: block;
  margin-top: 4px;
  font-size: 12px;
  letter-spacing: 0.3px;
  color: #91abc6;
  white-space: nowrap;
}

.tool-bell {
  position: relative;
  flex: none;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 40px;
  height: 40px;
  padding: 0;
  border: 0;
  border-radius: 50%;
  background: transparent;
  color: #b9d5ec;
  cursor: pointer;
  transition: background 0.16s, color 0.16s;
}

.tool-bell:hover {
  background: rgba(79, 195, 255, 0.13);
  color: #9fe6ff;
}

.bell-badge {
  position: absolute;
  top: 0;
  right: 0;
  min-width: 18px;
  height: 18px;
  padding: 0 4px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  border-radius: 9px;
  background: linear-gradient(180deg, #ff6a5c, #f0382f);
  box-shadow: 0 0 10px rgba(255, 74, 60, 0.55);
  color: #ffffff;
  font-family: "Bahnschrift", "DIN Alternate", "Segoe UI", sans-serif;
  font-size: 11px;
  font-style: normal;
  font-weight: 600;
}

.tool-user {
  display: flex;
  align-items: center;
  gap: 10px;
  flex: none;
}

.user-avatar {
  width: 42px;
  height: 42px;
  flex: none;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  border-radius: 50%;
  border: 1px solid rgba(120, 190, 255, 0.55);
  background: radial-gradient(circle at 35% 28%, #3d6fa6, #12294a 72%);
  color: #d9edff;
  box-shadow: inset 0 0 14px rgba(90, 170, 255, 0.25);
}

.user-copy b {
  display: block;
  font-size: 16px;
  line-height: 1.15;
  font-weight: 500;
  color: #edf6ff;
  white-space: nowrap;
}

.user-copy span {
  display: block;
  margin-top: 3px;
  font-size: 12px;
  color: #8ca7c2;
  white-space: nowrap;
}

.btn-screen {
  flex: none;
  display: inline-flex;
  align-items: center;
  gap: 8px;
  height: 42px;
  padding: 0 17px;
  border: 1px solid rgba(96, 176, 246, 0.62);
  border-radius: 9px;
  background: linear-gradient(180deg, rgba(32, 96, 176, 0.5), rgba(12, 46, 96, 0.46));
  box-shadow:
    inset 0 1px 0 rgba(170, 218, 255, 0.2),
    0 0 18px rgba(42, 124, 222, 0.18);
  color: #dcefff;
  font: inherit;
  font-size: 15px;
  letter-spacing: 0.6px;
  cursor: pointer;
  transition: border-color 0.16s, color 0.16s, background 0.16s;
}

.btn-screen:hover {
  border-color: #a5dcff;
  background: linear-gradient(180deg, rgba(46, 120, 206, 0.62), rgba(16, 58, 118, 0.52));
  color: #ffffff;
}

/* ── 搜索 ───────────────────────────────────────────────── */
.admin-search-row {
  position: relative;
  flex: none;
  height: 40px;
  margin: 8px 0 18px;
}

.admin-search {
  display: flex;
  align-items: center;
  gap: 10px;
  width: 640px;
  height: 40px;
  padding: 0 13px;
  border: 1px solid rgba(84, 148, 220, 0.38);
  border-radius: 9px;
  background: rgba(6, 16, 36, 0.62);
  box-shadow: inset 0 1px 0 rgba(120, 180, 240, 0.08);
  cursor: text;
  transition: border-color 0.16s, box-shadow 0.16s;
}

.admin-search:focus-within {
  border-color: rgba(112, 194, 255, 0.78);
  box-shadow: 0 0 0 1px rgba(79, 195, 255, 0.16), 0 0 20px rgba(42, 124, 222, 0.22);
}

.admin-search > .console-icon {
  flex: none;
  color: #7fa3c8;
}

.admin-search input {
  flex: 1;
  min-width: 0;
  height: 100%;
  padding: 0;
  border: 0;
  outline: 0;
  background: transparent;
  color: #e8f2ff;
  font: inherit;
  font-size: 14px;
  letter-spacing: 0.3px;
  caret-color: #7fd2ff;
}

.admin-search input::placeholder {
  color: #7a93ae;
  letter-spacing: 0.4px;
}

.admin-search kbd {
  flex: none;
  height: 24px;
  padding: 0 9px;
  display: inline-flex;
  align-items: center;
  border: 1px solid rgba(90, 140, 200, 0.35);
  border-radius: 5px;
  background: rgba(17, 40, 74, 0.7);
  color: #8ea9c6;
  font-family: inherit;
  font-size: 11px;
  letter-spacing: 0.3px;
}

.search-drop {
  position: absolute;
  left: 0;
  top: 46px;
  z-index: 20;
  width: 640px;
  max-height: 320px;
  overflow: auto;
  padding: 6px;
  border: 1px solid rgba(86, 158, 232, 0.42);
  border-radius: 10px;
  background: rgba(6, 18, 38, 0.97);
  box-shadow: 0 18px 42px rgba(0, 0, 0, 0.5), 0 0 24px rgba(42, 124, 222, 0.16);
}

.search-item {
  display: flex;
  align-items: center;
  gap: 10px;
  width: 100%;
  height: 40px;
  padding: 0 11px;
  border: 0;
  border-radius: 7px;
  background: transparent;
  color: #cfe3f7;
  font: inherit;
  text-align: left;
  cursor: pointer;
}

.search-item:hover {
  background: rgba(56, 128, 210, 0.2);
}

.search-item .console-icon {
  flex: none;
  color: #7fc7f5;
}

.search-item b {
  font-size: 14px;
  font-weight: 500;
  white-space: nowrap;
}

.search-item span {
  margin-left: auto;
  overflow: hidden;
  font-size: 12px;
  color: #86a2c0;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.search-empty {
  margin: 0;
  padding: 14px 10px;
  font-size: 13px;
  color: #86a2c0;
  text-align: center;
}

/* ── 子页面容器 ─────────────────────────────────────────── */
.admin-route {
  flex: 1;
  min-height: 0;
  min-width: 0;
}

.admin-toast {
  position: absolute;
  left: 50%;
  top: 26px;
  z-index: 40;
  transform: translateX(-50%);
  padding: 10px 24px;
  border: 1px solid rgba(112, 178, 240, 0.46);
  border-radius: 999px;
  background: rgba(6, 19, 40, 0.95);
  box-shadow: 0 14px 34px rgba(0, 0, 0, 0.45), 0 0 24px rgba(42, 124, 222, 0.22);
  color: #dcefff;
  font-size: 14px;
  letter-spacing: 0.4px;
  white-space: nowrap;
}
</style>

<script setup>
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import { RouterView, useRoute, useRouter } from 'vue-router'
import ConsoleIcon from '../../components/console/ConsoleIcon.vue'
import MenuNav from '../../components/console/MenuNav.vue'
import WeatherIcon from '../../components/WeatherIcon.vue'
import { useConsoleStage } from '../../composables/useConsoleStage'
import { ensureWorkbenchData, useWorkbenchData } from '../../composables/useWorkbenchData'
import { authState, logout } from '../../auth/session'
import { confirmLogout } from '../../auth/logoutFlow'
import adminBg from '../../assets/images/admin-bg.png'

const route = useRoute()
const router = useRouter()
const { scale, stageWidth, stageHeight } = useConsoleStage()
const { weather, searchStations } = useWorkbenchData()
const session = authState()

// 后台与工作台共用同一份实况快照，进入后台即开始加载
ensureWorkbenchData()

/* ── 当前标题 / 菜单高亮 ─────────────────────────────────── */

const userName = computed(() => session.user?.nickname || session.user?.username || '')
const userRole = computed(() => {
  const names = session.roles.map((role) => role.name).filter(Boolean)
  return names.length ? names.join(' / ') : '已登录用户'
})
const adminMenus = computed(() => session.menus.filter((node) => node.scope === 'ADMIN'))

function flattenMenuPages(nodes, result = []) {
  ;(nodes || []).forEach((node) => {
    if (node.routeName && node.enabled !== 0) result.push(node)
    if (node.children?.length) flattenMenuPages(node.children, result)
  })
  return result
}

const heading = computed(() => route.meta.heading || '工作台')
const subtitle = computed(() => String(route.meta.subtitle || '').replace('{user}', userName.value))
const currentRouteName = computed(() => String(route.name || ''))
const searchableMenus = computed(() => flattenMenuPages(adminMenus.value))

function openMenu(item) {
  if (item.routeName && route.name !== item.routeName) router.push({ name: item.routeName })
}

function goPortal() {
  router.push({ name: 'portal' })
}

async function handleLogout() {
  userMenuOpen.value = false
  if (!(await confirmLogout())) return
  await logout()
  await router.replace({ name: 'login' })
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
const userMenuOpen = ref(false)
const userMenuRef = ref(null)

function toggleUserMenu() {
  userMenuOpen.value = !userMenuOpen.value
  if (userMenuOpen.value) searchOpen.value = false
}

const menuResults = computed(() => {
  const kw = keyword.value.trim()
  if (!kw) return []
  return searchableMenus.value.filter((item) => item.name.includes(kw)).map((item) => ({
    type: 'menu',
    key: `menu-${item.id}`,
    label: item.name,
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
  if (event.key === 'Escape' && userMenuOpen.value) {
    userMenuOpen.value = false
    return
  }
  if ((event.ctrlKey || event.metaKey) && event.key.toLowerCase() === 'k') {
    event.preventDefault()
    userMenuOpen.value = false
    searchInputRef.value?.focus()
    searchInputRef.value?.select()
    if (keyword.value.trim()) searchOpen.value = true
  }
}

function onDocumentMouseDown(event) {
  if (searchOpen.value && searchWrapRef.value && !searchWrapRef.value.contains(event.target)) {
    searchOpen.value = false
  }
  if (userMenuOpen.value && userMenuRef.value && !userMenuRef.value.contains(event.target)) {
    userMenuOpen.value = false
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
            <MenuNav
              :items="adminMenus"
              :current="currentRouteName"
              @select="openMenu"
            />
          </nav>

          <div class="side-bottom">
            <div class="side-clock" aria-label="当前时间">
              <ConsoleIcon class="side-clock-icon" name="calendar" :size="23" :stroke-width="1.4" />
              <div class="side-clock-copy">
                <b>{{ timeText }}</b>
                <span>{{ dateText }}　{{ weekdayText }}</span>
              </div>
            </div>
            <button class="side-back" type="button" @click="goPortal">
              <ConsoleIcon name="grid" :size="18" :stroke-width="1.5" />
              <span>返回导航</span>
              <ConsoleIcon class="side-back-arrow" name="arrow-right" :size="15" :stroke-width="1.6" />
            </button>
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

              <div ref="userMenuRef" class="tool-user-wrap">
                <button
                  class="tool-user"
                  type="button"
                  aria-haspopup="menu"
                  :aria-expanded="userMenuOpen"
                  @click="toggleUserMenu"
                >
                  <span class="user-avatar">
                    <ConsoleIcon name="user" :size="23" :stroke-width="1.4" />
                  </span>
                  <span class="user-copy">
                    <b>{{ userName }}</b>
                    <span :title="userRole">{{ userRole }}</span>
                  </span>
                  <ConsoleIcon
                    class="user-caret"
                    :class="{ open: userMenuOpen }"
                    name="chevron-down"
                    :size="14"
                    :stroke-width="1.6"
                  />
                </button>

                <Transition name="user-menu">
                  <div v-if="userMenuOpen" class="user-menu" role="menu">
                    <button
                      class="user-menu-item"
                      type="button"
                      role="menuitem"
                      @click="handleLogout"
                    >
                      <ConsoleIcon name="arrow-right" :size="16" :stroke-width="1.6" />
                      <span>退出登录</span>
                    </button>
                  </div>
                </Transition>
              </div>

              <button class="tool-bell" type="button" title="消息通知" @click="onBell">
                <ConsoleIcon name="bell" :size="23" :stroke-width="1.45" />
                <i class="bell-badge" aria-hidden="true">3</i>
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
                placeholder="搜索站点、菜单、功能..."
                aria-label="搜索站点、菜单、功能"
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
  border-right: 1px solid rgba(103, 169, 238, 0.22);
  background: linear-gradient(180deg, rgba(12, 40, 78, 0.48) 0%, rgba(8, 29, 60, 0.28) 62%, rgba(6, 22, 48, 0.1) 100%);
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
  flex: 1 1 auto;
  min-height: 0;
  margin-top: 38px;
  padding-right: 2px;
  overflow-y: auto;
  display: flex;
  flex-direction: column;
  gap: 4px;
  scrollbar-width: thin;
  scrollbar-color: rgba(86, 148, 214, 0.35) transparent;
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

.side-bottom {
  margin-top: auto;
  display: flex;
  flex-direction: column;
  gap: 11px;
  padding-top: 14px;
  border-top: 1px solid rgba(86, 148, 214, 0.16);
}

.side-clock {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 9px 11px;
  border: 1px solid rgba(92, 158, 226, 0.28);
  border-radius: 9px;
  background: linear-gradient(160deg, rgba(25, 69, 124, 0.32), rgba(7, 27, 58, 0.22));
}

.side-clock-icon {
  flex: none;
  color: #86d2ff;
  filter: drop-shadow(0 0 7px rgba(79, 195, 255, 0.36));
}

.side-clock-copy {
  display: flex;
  flex-direction: column;
  gap: 3px;
  min-width: 0;
}

.side-clock-copy b {
  color: #eaf6ff;
  font-family: "Bahnschrift", "DIN Alternate", "Segoe UI", sans-serif;
  font-size: 19px;
  font-weight: 600;
  line-height: 1.1;
  letter-spacing: 1px;
  white-space: nowrap;
}

.side-clock-copy span {
  color: #8eabc8;
  font-size: 11px;
  letter-spacing: 0.2px;
  white-space: nowrap;
}

.side-back {
  display: flex;
  align-items: center;
  gap: 10px;
  width: 100%;
  height: 42px;
  padding: 0 13px;
  border: 1px solid rgba(101, 171, 240, 0.42);
  border-radius: 9px;
  background: linear-gradient(180deg, rgba(28, 78, 140, 0.34), rgba(9, 34, 68, 0.24));
  color: #cfe6fb;
  font: inherit;
  font-size: 14px;
  text-align: left;
  cursor: pointer;
  transition: border-color 0.16s, background 0.16s, color 0.16s;
}

.side-back > .console-icon:first-child {
  flex: none;
  color: #82cffb;
}

.side-back > span {
  flex: 1;
  min-width: 0;
}

.side-back-arrow {
  flex: none;
  color: #74a9d4;
  transition: transform 0.16s, color 0.16s;
}

.side-back:hover,
.side-back:focus-visible {
  border-color: rgba(148, 211, 255, 0.8);
  background: linear-gradient(180deg, rgba(47, 116, 195, 0.52), rgba(16, 56, 108, 0.4));
  color: #ffffff;
  outline: 0;
}

.side-back:hover .side-back-arrow,
.side-back:focus-visible .side-back-arrow {
  color: #c8ecff;
  transform: translateX(2px);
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

.tool-user-wrap {
  position: relative;
  flex: none;
}

.tool-user {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 0;
  border: 0;
  background: transparent;
  color: inherit;
  font: inherit;
  text-align: left;
  cursor: pointer;
}

.tool-user:hover .user-caret {
  color: #d4efff;
}

.tool-user:focus-visible {
  outline: 2px solid rgba(120, 193, 245, 0.72);
  outline-offset: 4px;
  border-radius: 9px;
}

.user-caret {
  flex: none;
  color: #86a9c8;
  transition: transform 0.16s ease, color 0.16s ease;
}

.user-caret.open {
  transform: rotate(180deg);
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
  max-width: 180px;
  overflow: hidden;
  font-size: 12px;
  color: #8ca7c2;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.user-menu {
  position: absolute;
  top: calc(100% + 11px);
  right: 0;
  z-index: 60;
  width: 164px;
  padding: 6px;
  border: 1px solid rgba(94, 162, 232, 0.42);
  border-radius: 11px;
  background: linear-gradient(180deg, rgba(9, 31, 62, 0.99), rgba(4, 16, 36, 0.99));
  box-shadow: 0 18px 44px rgba(0, 0, 0, 0.5), 0 0 22px rgba(42, 124, 222, 0.16);
  backdrop-filter: blur(10px);
}

.user-menu-item {
  display: flex;
  align-items: center;
  gap: 9px;
  width: 100%;
  height: 37px;
  padding: 0 10px;
  border: 0;
  border-radius: 7px;
  background: transparent;
  color: #c7dcf1;
  font: inherit;
  font-size: 13px;
  text-align: left;
  cursor: pointer;
  transition: background 0.16s, color 0.16s;
}

.user-menu-item > .console-icon {
  flex: none;
  color: #86c9f8;
}

.user-menu-item:hover,
.user-menu-item:focus-visible {
  background: rgba(56, 126, 204, 0.24);
  color: #ffffff;
  outline: 0;
}

.user-menu-enter-active,
.user-menu-leave-active {
  transition: opacity 0.16s ease, transform 0.16s ease;
}

.user-menu-enter-from,
.user-menu-leave-to {
  opacity: 0;
  transform: translateY(-5px) scale(0.98);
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
  overflow: auto;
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

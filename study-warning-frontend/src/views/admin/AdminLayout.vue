<script setup>
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import { RouterView, useRoute, useRouter } from 'vue-router'
import ConsoleIcon from '../../components/console/ConsoleIcon.vue'
import MenuNav from '../../components/console/MenuNav.vue'
import { notify } from '../../composables/useNotice'
import { authState, logout } from '../../auth/session'
import { confirmLogout } from '../../auth/logoutFlow'
import adminBg from '../../assets/images/admin-bg.png'

const route = useRoute()
const router = useRouter()
const session = authState()

/* ── 当前标题 / 菜单高亮 ─────────────────────────────────── */

const userName = computed(() => session.user?.nickname || session.user?.username || '')
const userRole = computed(() => {
  const names = session.roles.map((role) => role.name).filter(Boolean)
  return names.length ? names.join(' / ') : '已登录用户'
})
const adminMenus = computed(() => session.menus.filter((node) => node.scope === 'ADMIN'))

const heading = computed(() => route.meta.heading || '工作台')
const currentRouteName = computed(() => String(route.name || ''))

function openMenu(item) {
  if (item.routeName && route.name !== item.routeName) router.push({ name: item.routeName })
}

function firstRouteName(node) {
  if (!node || node.enabled === 0) return null
  if (node.routeName) return node.routeName
  for (const child of node.children || []) {
    const found = firstRouteName(child)
    if (found) return found
  }
  return null
}

function openTopMenu(menu) {
  if (menu.enabled === 0) return
  const target = firstRouteName(menu)
  if (target) router.push({ name: target })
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

/* ── 用户菜单 ─────────────────────────────────────────────── */

const userMenuOpen = ref(false)
const userMenuRef = ref(null)

function toggleUserMenu() {
  userMenuOpen.value = !userMenuOpen.value
}

/* ── 面包屑：按菜单树回溯当前页面的层级 ───────────────────── */

function findMenuTrail(nodes, routeName, trail = []) {
  for (const node of nodes || []) {
    const path = [...trail, node]
    if (node.routeName === routeName) return path
    if (node.children?.length) {
      const found = findMenuTrail(node.children, routeName, path)
      if (found) return found
    }
  }
  return null
}

const menuTrail = computed(() => findMenuTrail(adminMenus.value, currentRouteName.value))

const breadcrumb = computed(() => {
  const trail = menuTrail.value
  if (trail?.length) return trail
  return [{ id: `crumb-${currentRouteName.value}`, name: heading.value }]
})

/** 当前一级菜单 id，用于顶栏高亮和左侧二级菜单筛选 */
const activeTopId = computed(() => menuTrail.value?.[0]?.id ?? null)

/** 左侧栏只保留当前一级菜单下的二级/更深菜单 */
const sideMenuItems = computed(() => {
  const top = adminMenus.value.find((node) => node.id === activeTopId.value)
  return (top?.children || []).filter((node) => node.enabled !== 0)
})

function onKeydown(event) {
  if (event.key === 'Escape' && userMenuOpen.value) {
    userMenuOpen.value = false
  }
}

function onDocumentMouseDown(event) {
  if (userMenuOpen.value && userMenuRef.value && !userMenuRef.value.contains(event.target)) {
    userMenuOpen.value = false
  }
}

function onBell() {
  notify('暂无新的预警消息')
}

onMounted(() => {
  // 后台切到浅色主题：body 上的类让传送到 body 的 Element Plus 浮层（下拉、日期等）一起变浅
  document.body.classList.add('admin-light')
  clockTimer = window.setInterval(() => {
    now.value = new Date()
  }, 1000)
  window.addEventListener('keydown', onKeydown)
  document.addEventListener('mousedown', onDocumentMouseDown)
})

onBeforeUnmount(() => {
  document.body.classList.remove('admin-light')
  window.clearInterval(clockTimer)
  window.removeEventListener('keydown', onKeydown)
  document.removeEventListener('mousedown', onDocumentMouseDown)
})
</script>

<template>
  <div class="admin-page" translate="no">
    <div class="admin-stage">
      <img class="admin-bg" :src="adminBg" alt="" aria-hidden="true" />
      <div class="admin-scrim" aria-hidden="true"></div>

      <div class="admin-shell">
        <header class="admin-header">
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

          <nav class="head-crumb" aria-label="面包屑">
              <button
                type="button"
                class="crumb-link"
                @click="router.push({ name: 'admin-workbench' })"
              >
                首页
              </button>
              <template v-for="(item, index) in breadcrumb" :key="item.id || item.name">
                <ConsoleIcon
                  class="crumb-sep"
                  name="chevron-right"
                  :size="12"
                  :stroke-width="1.8"
                  aria-hidden="true"
                />
                <button
                  v-if="item.routeName && index < breadcrumb.length - 1"
                  type="button"
                  class="crumb-link"
                  @click="router.push({ name: item.routeName })"
                >
                  {{ item.name }}
                </button>
                <span
                  v-else
                  class="crumb-current"
                  :aria-current="index === breadcrumb.length - 1 ? 'page' : undefined"
                >
                  {{ item.name }}
                </span>
              </template>
          </nav>

          <nav class="head-nav" aria-label="一级菜单">
            <button
              v-for="menu in adminMenus"
              :key="menu.id"
              type="button"
              class="head-nav-item"
              :class="{ active: activeTopId === menu.id }"
              @click="openTopMenu(menu)"
            >
              <ConsoleIcon :name="menu.icon || 'grid'" :size="18" :stroke-width="1.5" />
              <span>{{ menu.name }}</span>
            </button>
          </nav>

          <div class="head-tools">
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

        <div class="admin-body" :class="{ 'no-side': !sideMenuItems.length }">
          <aside v-if="sideMenuItems.length" class="admin-side">
            <nav class="side-nav" aria-label="后台子菜单">
              <MenuNav
                :items="sideMenuItems"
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
            </div>
          </aside>

          <div class="admin-route">
            <RouterView />
          </div>
        </div>
      </div>
    </div>
  </div>
</template>

<style scoped>
.admin-page {
  --console-accent: #2563eb;
  --console-line: #d7e1ee;
  --console-line-strong: #b9cbe0;
  --console-text: #1e2a3a;
  --console-muted: #64748b;
  font-family: "MiSans", "PingFang SC", "Microsoft YaHei", "Segoe UI", sans-serif;
  position: fixed;
  inset: 0;
  overflow: hidden;
  color: var(--console-text);
  background: #eef3f9;
}

.admin-stage {
  position: absolute;
  inset: 0;
  width: 100%;
  height: 100%;
}

.admin-bg {
  display: none;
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
  display: none;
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
  display: flex;
  flex-direction: column;
  min-height: 0;
}

.admin-body {
  flex: 1;
  min-height: 0;
  display: grid;
  grid-template-columns: 286px minmax(0, 1fr);
}

.admin-body.no-side {
  grid-template-columns: minmax(0, 1fr);
}

/* ── 左侧栏 ─────────────────────────────────────────────── */
.admin-side {
  position: relative;
  display: flex;
  flex-direction: column;
  min-height: 0;
  padding: 22px 20px 26px 24px;
  border-right: 1px solid #d7e1ee;
  background: #ffffff;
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
  color: #2563eb;
  stroke: currentColor;
  stroke-width: 1.4;
  stroke-linecap: round;
  stroke-linejoin: round;
  filter: none;
}

.brand-copy b {
  display: block;
  font-size: 21px;
  line-height: 1.1;
  font-weight: 600;
  letter-spacing: 1px;
  color: #1e2a3a;
  white-space: nowrap;
}

.brand-copy span {
  display: block;
  margin-top: 5px;
  font-size: 7px;
  letter-spacing: 0.55px;
  color: #64748b;
  white-space: nowrap;
}

.side-nav {
  flex: 1 1 auto;
  min-height: 0;
  margin-top: 0;
  padding-right: 2px;
  overflow-y: auto;
  display: flex;
  flex-direction: column;
  gap: 4px;
  scrollbar-width: thin;
  scrollbar-color: #cbd5e1 transparent;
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
  color: #334155;
  font: inherit;
  font-size: 18px;
  letter-spacing: 0.6px;
  text-align: left;
  cursor: pointer;
  transition: background 0.16s, border-color 0.16s, color 0.16s;
}

.nav-item > .console-icon:first-child {
  flex: none;
  color: #64748b;
}

.nav-item > span {
  flex: 1;
  min-width: 0;
  white-space: nowrap;
}

.nav-item .nav-arrow {
  flex: none;
  color: #94a3b8;
  transition: transform 0.16s, color 0.16s;
}

.nav-item:hover {
  color: #2563eb;
  background: #eff6ff;
}

.nav-item:hover > .console-icon:first-child {
  color: #2563eb;
}

.nav-item:hover .nav-arrow {
  color: #2563eb;
  transform: translateX(2px);
}

.nav-item.active {
  color: #ffffff;
  border-color: #2563eb;
  background: linear-gradient(90deg, #2563eb 0%, #1d4ed8 100%);
  box-shadow: 0 8px 20px rgba(37, 99, 235, 0.18);
}

.nav-item.active > .console-icon:first-child {
  color: #ffffff;
  filter: none;
}

.side-bottom {
  margin-top: auto;
  display: flex;
  flex-direction: column;
  gap: 11px;
  padding-top: 14px;
  border-top: 1px solid #d7e1ee;
}

.side-clock {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 9px 11px;
  border: 1px solid #d7e1ee;
  border-radius: 9px;
  background: #f8fbff;
}

.side-clock-icon {
  flex: none;
  color: #2563eb;
  filter: none;
}

.side-clock-copy {
  display: flex;
  flex-direction: column;
  gap: 3px;
  min-width: 0;
}

.side-clock-copy b {
  color: #1e2a3a;
  font-family: "Bahnschrift", "DIN Alternate", "Segoe UI", sans-serif;
  font-size: 19px;
  font-weight: 600;
  line-height: 1.1;
  letter-spacing: 1px;
  white-space: nowrap;
}

.side-clock-copy span {
  color: #64748b;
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
  border: 1px solid #d7e1ee;
  border-radius: 9px;
  background: #ffffff;
  color: #334155;
  font: inherit;
  font-size: 14px;
  text-align: left;
  cursor: pointer;
  transition: border-color 0.16s, background 0.16s, color 0.16s;
}

.side-back > .console-icon:first-child {
  flex: none;
  color: #2563eb;
}

.side-back > span {
  flex: 1;
  min-width: 0;
}

.side-back-arrow {
  flex: none;
  color: #94a3b8;
  transition: transform 0.16s, color 0.16s;
}

.side-back:hover,
.side-back:focus-visible {
  border-color: #2563eb;
  background: #eff6ff;
  color: #2563eb;
  outline: 0;
}

.side-back:hover .side-back-arrow,
.side-back:focus-visible .side-back-arrow {
  color: #2563eb;
  transform: translateX(2px);
}

/* ── 右侧主区 ───────────────────────────────────────────── */
.admin-header {
  flex: none;
  display: flex;
  align-items: center;
  gap: 24px;
  height: 64px;
  /* 抵消 main.css 里大屏 header 的全局 padding 与上下装饰线 */
  padding: 0 60px 0 24px;
  background: #eef3f9;
}

.admin-header::before,
.admin-header::after {
  content: none;
  display: none;
}

.head-nav {
  flex: none;
  display: flex;
  align-items: stretch;
  align-self: stretch;
  gap: 2px;
  margin-left: 4px;
}

.head-nav-item {
  position: relative;
  display: inline-flex;
  align-items: center;
  gap: 8px;
  height: 100%;
  padding: 0 16px;
  border: 0;
  border-radius: 8px 8px 0 0;
  background: transparent;
  color: #64748b;
  font: inherit;
  font-size: 16px;
  letter-spacing: 0.2px;
  white-space: nowrap;
  cursor: pointer;
  transition: color 0.16s, background 0.16s;
}

.head-nav-item .console-icon {
  flex: none;
}

.head-nav-item:hover {
  background: #eff6ff;
  color: #2563eb;
}

.head-nav-item.active {
  color: #2563eb;
  font-weight: 600;
}

.head-nav-item.active::after {
  content: "";
  position: absolute;
  left: 16px;
  right: 16px;
  bottom: 0;
  height: 2px;
  border-radius: 2px 2px 0 0;
  background: #2563eb;
}

.head-tools {
  flex: none;
  margin-left: auto;
  display: flex;
  align-items: center;
  gap: 22px;
}

.tool-sep {
  width: 1px;
  height: 38px;
  flex: none;
  background: linear-gradient(180deg, transparent, #cbd5e1, transparent);
}

.tool-time {
  display: flex;
  align-items: center;
  gap: 10px;
  flex: none;
}

.time-icon {
  color: #2563eb;
  flex: none;
}

.time-copy b {
  display: block;
  font-family: "Bahnschrift", "DIN Alternate", "Segoe UI", sans-serif;
  font-size: 17px;
  font-weight: 500;
  letter-spacing: 0.4px;
  color: #1e2a3a;
  white-space: nowrap;
}

.time-copy span {
  display: block;
  margin-top: 4px;
  font-size: 12px;
  letter-spacing: 0.3px;
  color: #64748b;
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
  color: #64748b;
  cursor: pointer;
  transition: background 0.16s, color 0.16s;
}

.tool-bell:hover {
  background: #eff6ff;
  color: #2563eb;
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
  color: #2563eb;
}

.tool-user:focus-visible {
  outline: 2px solid rgba(37, 99, 235, 0.55);
  outline-offset: 4px;
  border-radius: 9px;
}

.user-caret {
  flex: none;
  color: #94a3b8;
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
  border: 1px solid rgba(37, 99, 235, 0.28);
  background: radial-gradient(circle at 35% 28%, #dbeafe, #eff6ff 72%);
  color: #2563eb;
  box-shadow: none;
}

.user-copy b {
  display: block;
  font-size: 16px;
  line-height: 1.15;
  font-weight: 500;
  color: #1e2a3a;
  white-space: nowrap;
}

.user-copy span {
  display: block;
  margin-top: 3px;
  max-width: 180px;
  overflow: hidden;
  font-size: 12px;
  color: #64748b;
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
  border: 1px solid #d7e1ee;
  border-radius: 11px;
  background: #ffffff;
  box-shadow: 0 18px 44px rgba(15, 23, 42, 0.12);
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
  color: #334155;
  font: inherit;
  font-size: 13px;
  text-align: left;
  cursor: pointer;
  transition: background 0.16s, color 0.16s;
}

.user-menu-item > .console-icon {
  flex: none;
  color: #2563eb;
}

.user-menu-item:hover,
.user-menu-item:focus-visible {
  background: #eff6ff;
  color: #2563eb;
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

.head-crumb {
  display: flex;
  align-items: center;
  gap: 6px;
  max-width: 100%;
  overflow: hidden;
  font-size: 12.5px;
  line-height: 1.4;
  color: #64748b;
  white-space: nowrap;
}

.crumb-link {
  flex: none;
  padding: 0;
  border: 0;
  background: none;
  color: #64748b;
  font: inherit;
  cursor: pointer;
  transition: color 0.16s;
}

.crumb-link:hover,
.crumb-link:focus-visible {
  color: #2563eb;
  outline: 0;
}

.crumb-current {
  min-width: 0;
  overflow: hidden;
  color: #1e2a3a;
  font-weight: 500;
  text-overflow: ellipsis;
}

.crumb-sep {
  flex: none;
  color: #94a3b8;
}

/* ── 子页面容器 ─────────────────────────────────────────── */
.admin-route {
  flex: 1;
  min-height: 0;
  min-width: 0;
  overflow: auto;
  padding: 16px 60px 24px 24px;
}

</style>

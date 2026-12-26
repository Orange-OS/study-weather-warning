<script setup>
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { accessibleMenu, allMenusForScope, authState, logout } from '../auth/session'
import { confirmLogout } from '../auth/logoutFlow'
import ConsoleIcon from '../components/console/ConsoleIcon.vue'
import monitorThumb from '../assets/images/screen-monitor-thumb.svg'
import warningThumb from '../assets/images/screen-warning-thumb.svg'
import serviceThumb from '../assets/images/screen-service-thumb.svg'

const router = useRouter()
const session = authState()
const userName = computed(() => session.user?.nickname || session.user?.username || '')
const userRole = computed(() => {
  const names = session.roles.map((role) => role.name).filter(Boolean)
  return names.length ? names.join(' / ') : '已登录用户'
})
const toast = ref('')
let toastTimer = null
const userMenuOpen = ref(false)
const userMenuRef = ref(null)

function notify(message) {
  toast.value = message
  window.clearTimeout(toastTimer)
  toastTimer = window.setTimeout(() => {
    toast.value = ''
  }, 2400)
}

function toggleUserMenu() {
  userMenuOpen.value = !userMenuOpen.value
}

function onDocumentMouseDown(event) {
  if (userMenuOpen.value && userMenuRef.value && !userMenuRef.value.contains(event.target)) {
    userMenuOpen.value = false
  }
}

function onKeydown(event) {
  if (event.key === 'Escape') {
    userMenuOpen.value = false
  }
}

function navigate(routeName, label) {
  if (routeName === 'dashboard' && !accessibleMenu('dashboard')) {
    notify(`当前账号暂无${label}访问权限`)
    return
  }
  if (routeName.startsWith('admin-') && !accessibleMenu(routeName)) {
    const first = allMenusForScope('ADMIN').find(
      (node) => node.enabled !== 0 && node.routeName && accessibleMenu(node.routeName)
    )
    if (first) {
      router.push({ name: first.routeName })
      return
    }
    notify(`当前账号暂无${label}访问权限`)
    return
  }
  router.push({ name: routeName })
}

async function handleLogout() {
  userMenuOpen.value = false
  if (!(await confirmLogout())) return
  await logout()
  await router.replace({ name: 'login' })
}

/* ── 大屏入口 ─────────────────────────────────────────────── */

const SCREEN_META = {
  'screen.monitor': {
    en: 'METEOROLOGICAL MONITORING',
    desc: '全域实况监测 · 多要素融合感知',
    thumb: monitorThumb
  },
  'screen.warning': {
    en: 'EARLY WARNING COMMAND',
    desc: '灾害预警研判 · 联动指挥调度',
    thumb: warningThumb
  },
  'screen.service': {
    en: 'METEOROLOGICAL SERVICE',
    desc: '面向公众民生 · 行业精细化服务',
    thumb: serviceThumb
  }
}

const screens = computed(() =>
  session.menus
    .filter((node) => node.scope === 'SCREEN' && node.enabled !== 0)
    .slice()
    .sort((a, b) => (a.sortNo ?? 0) - (b.sortNo ?? 0) || a.id - b.id)
    .map((menu, index) => {
      const meta = SCREEN_META[menu.code]
      return {
        key: menu.code || String(menu.id),
        no: String(index + 1).padStart(2, '0'),
        name: menu.name,
        en: meta?.en || 'CUSTOM DASHBOARD',
        desc: meta?.desc || '按业务需要配置的大屏入口',
        thumb: meta?.thumb || monitorThumb,
        routeName: menu.routeName || null
      }
    })
)

function openScreen(item) {
  if (item.routeName) {
    navigate(item.routeName, item.name)
    return
  }
  notify(`${item.name}将在后续阶段接入`)
}

/* ── 业务管理模块 ─────────────────────────────────────────── */

const modules = [
  { key: 'workbench', name: '工作台', desc: '统一入口 · 待办事项 · 快捷应用', icon: 'grid', routeName: 'admin-workbench' },
  { key: 'stations', name: '站点管理', desc: '站点布局 · 状态监控 · 运维管理', icon: 'pin', routeName: 'admin-stations' },
  { key: 'data', name: '数据管理', desc: '数据接入 · 质量控制 · 资源目录', icon: 'database', routeName: 'admin-data' },
  { key: 'warning', name: '预警发布', desc: '预警制作 · 审核发布 · 分发跟踪', icon: 'bell', routeName: 'admin-warnings' },
  { key: 'tasks', name: '任务调度', desc: '定时任务 · 流程调度 · 任务监控', icon: 'calendar', routeName: 'admin-tasks' },
  { key: 'users', name: '用户权限', desc: '账号管理 · 角色授权 · 安全审计', icon: 'users', routeName: 'admin-users' },
  {
    key: 'color-scale',
    name: '色卡管理',
    desc: '地图着色 · 色阶配置 · 统一展示',
    icon: 'database',
    routeName: 'admin-color-scales'
  },
  { key: 'overview', name: '系统概况', desc: '运行态势 · 指标统计 · 可视分析', icon: 'activity' }
]

function openModule(item) {
  if (item.routeName) {
    navigate(item.routeName, item.name)
    return
  }
  notify(`${item.name}模块页面将在后续阶段接入`)
}

onMounted(() => {
  document.addEventListener('mousedown', onDocumentMouseDown)
  window.addEventListener('keydown', onKeydown)
})

onBeforeUnmount(() => {
  document.removeEventListener('mousedown', onDocumentMouseDown)
  window.removeEventListener('keydown', onKeydown)
  window.clearTimeout(toastTimer)
})
</script>

<template>
  <div class="portal-page" translate="no">
    <div class="portal-stage">
      <img class="portal-bg" src="../assets/images/portal-bg-line.png" alt="" aria-hidden="true" />
      <div class="portal-scrim" aria-hidden="true"></div>

      <div class="portal-shell">
        <header class="portal-header">
          <div class="portal-logo">
            <svg class="logo-art" viewBox="0 0 64 64" fill="none" aria-hidden="true">
              <circle cx="31" cy="34" r="16" />
              <ellipse cx="31" cy="34" rx="23" ry="7.4" transform="rotate(-18 31 34)" />
              <ellipse cx="31" cy="34" rx="23" ry="7.4" transform="rotate(30 31 34)" opacity=".55" />
              <circle cx="50" cy="11.5" r="4.2" />
              <path d="M50 3.4v2.2M50 17.4v2.2M41.9 11.5h2.2M55.9 11.5h2.2" />
              <path d="M20 44.5c2.6-3 6.9-3.6 9.9-1.2 2.5-2.7 7-2.3 8.9.9" />
            </svg>
            <div class="logo-copy">
              <h1>石家庄市气象局</h1>
              <span>SHIJIAZHUANG METEOROLOGICAL BUREAU</span>
            </div>
          </div>

          <div class="header-right">
            <div ref="userMenuRef" class="user-wrap">
              <button
                class="user"
                type="button"
                aria-haspopup="menu"
                :aria-expanded="userMenuOpen"
                @click="toggleUserMenu"
              >
                <span class="user-avatar">
                  <ConsoleIcon name="user" :size="22" :stroke-width="1.4" />
                </span>
                <span class="user-copy"><b>{{ userName }}</b><i>{{ userRole }}</i></span>
                <svg
                  class="user-caret"
                  :class="{ open: userMenuOpen }"
                  viewBox="0 0 12 12"
                  fill="none"
                  aria-hidden="true"
                >
                  <path d="m2.5 4.5 3.5 3.5 3.5-3.5" />
                </svg>
              </button>

              <Transition name="user-menu">
                <div v-if="userMenuOpen" class="user-menu" role="menu">
                  <button
                    class="user-menu-item"
                    type="button"
                    role="menuitem"
                    @click="handleLogout"
                  >
                    <ConsoleIcon name="arrow-right" :size="15" :stroke-width="1.6" />
                    <span>退出登录</span>
                  </button>
                </div>
              </Transition>
            </div>

            <span class="header-sep" aria-hidden="true"></span>
            <button class="bell" type="button" title="消息通知" @click="notify('暂无新的预警消息')">
              <ConsoleIcon name="bell" :size="21" :stroke-width="1.4" />
              <i class="bell-dot" aria-hidden="true"></i>
            </button>
          </div>
        </header>

        <main class="portal-main">
          <section class="portal-hero" aria-label="系统标题">
            <h2 class="hero-title">石家庄市气象监测与预警系统</h2>
            <div class="hero-sub">SHIJIAZHUANG METEOROLOGICAL MONITORING AND EARLY WARNING SYSTEM</div>
          </section>

          <section class="portal-section" aria-label="大屏入口">
            <header class="section-head">
              <span class="section-bar" aria-hidden="true"></span>
              <h3>大屏入口</h3>
              <span class="section-en">COMMAND SCREENS</span>
              <span class="section-line" aria-hidden="true"></span>
            </header>

            <div class="portal-screens">
              <article
                v-for="item in screens"
                :key="item.key"
                class="screen-card"
                role="button"
                tabindex="0"
                @click="openScreen(item)"
                @keydown.enter.prevent="openScreen(item)"
              >
                <img class="screen-thumb" :src="item.thumb" alt="" aria-hidden="true" />
                <div class="screen-shade" aria-hidden="true"></div>
                <div class="screen-content">
                  <div class="screen-top">
                    <span class="screen-no">{{ item.no }}</span>
                    <span class="screen-tag">DASHBOARD</span>
                  </div>
                  <div class="screen-copy">
                    <h3>{{ item.name }}</h3>
                    <span class="screen-en">{{ item.en }}</span>
                    <p class="screen-desc">{{ item.desc }}</p>
                  </div>
                  <span class="screen-enter">
                    进入大屏
                    <ConsoleIcon name="arrow-right" :size="17" :stroke-width="1.8" />
                  </span>
                </div>
              </article>

              <article
                class="screen-card screen-add"
                role="button"
                tabindex="0"
                @click="notify('新增大屏功能将在后续阶段接入')"
                @keydown.enter.prevent="notify('新增大屏功能将在后续阶段接入')"
              >
                <span class="add-plus" aria-hidden="true">+</span>
                <h3>新增大屏</h3>
                <span class="add-en">NEW DASHBOARD</span>
                <p>可根据业务需求扩展定制新大屏</p>
              </article>
            </div>
          </section>

          <section class="portal-section biz-section" aria-label="业务管理模块">
            <header class="section-head">
              <span class="section-bar" aria-hidden="true"></span>
              <h3>业务管理模块</h3>
              <span class="section-en">BUSINESS MANAGEMENT</span>
              <span class="section-line" aria-hidden="true"></span>
              <button class="biz-all" type="button" @click="notify('全部业务模块将在后续阶段接入')">
                全部模块 <ConsoleIcon name="arrow-right" :size="15" :stroke-width="1.8" />
              </button>
            </header>

            <div class="biz-grid">
              <article
                v-for="item in modules"
                :key="item.key"
                class="biz-card"
                role="button"
                tabindex="0"
                @click="openModule(item)"
                @keydown.enter.prevent="openModule(item)"
              >
                <span class="biz-icon">
                  <ConsoleIcon :name="item.icon" :size="25" :stroke-width="1.4" />
                </span>
                <div class="biz-copy">
                  <h3>{{ item.name }}</h3>
                  <p>{{ item.desc }}</p>
                </div>
                <ConsoleIcon class="biz-arrow" name="chevron-right" :size="18" :stroke-width="1.6" />
              </article>
            </div>
          </section>
        </main>
      </div>

      <div v-if="toast" class="toast" role="status">{{ toast }}</div>
    </div>
  </div>
</template>

<style scoped>
.portal-page {
  position: fixed;
  inset: 0;
  overflow: hidden;
  background:
    radial-gradient(120% 110% at 50% 0%, #0d2744 0%, #08182d 46%, #040b15 100%);
  color: #e8f1f8;
  font-family: "MiSans", "PingFang SC", "Microsoft YaHei", sans-serif;
}

.portal-stage {
  position: absolute;
  inset: 0;
  width: 100%;
  height: 100%;
}

.portal-bg {
  position: absolute;
  z-index: 1;
  inset: 0;
  width: 100%;
  height: 100%;
  /* 背景完整铺满舞台，不裁切、不留左右空边 */
  object-fit: fill;
  pointer-events: none;
  user-select: none;
}

.portal-scrim {
  position: absolute;
  z-index: 2;
  inset: 0;
  pointer-events: none;
  background:
    radial-gradient(60% 42% at 50% 13%, rgba(3, 10, 20, .45) 0%, transparent 75%),
    linear-gradient(180deg, rgba(3, 10, 19, .56) 0%, rgba(3, 10, 19, .12) 24%, rgba(3, 10, 19, .08) 60%, rgba(3, 10, 19, .42) 100%);
}

.portal-shell {
  position: relative;
  z-index: 3;
  display: flex;
  flex-direction: column;
  width: 100%;
  height: 100%;
}

/* ── 顶栏 ─────────────────────────────────────────────── */
.portal-header {
  position: relative;
  flex: none;
  display: flex;
  align-items: center;
  gap: 18px;
  height: 84px;
  padding: 0 46px;
}

/* 抵消 main.css 里全局 header 的装饰线/渐变背景 */
.portal-header::before,
.portal-header::after {
  content: none;
  display: none;
}

.portal-logo {
  flex: none;
  display: flex;
  align-items: center;
  gap: 13px;
}

.logo-art {
  width: 50px;
  height: 50px;
  flex: none;
  color: #65d8f0;
  stroke: currentColor;
  stroke-width: 1.5;
  stroke-linecap: round;
  stroke-linejoin: round;
  filter: drop-shadow(0 0 10px rgba(70, 198, 230, .32));
}

.logo-copy h1 {
  margin: 0;
  font-size: 25px;
  line-height: 1.08;
  font-weight: 600;
  letter-spacing: 2px;
  color: #f2f9ff;
  white-space: nowrap;
}

.logo-copy span {
  display: block;
  margin-top: 4px;
  font-size: 8.5px;
  letter-spacing: 1.1px;
  color: #83a6bf;
  white-space: nowrap;
}

.header-right {
  flex: none;
  margin-left: auto;
  display: flex;
  align-items: center;
  gap: 16px;
}

.header-sep {
  width: 1px;
  height: 30px;
  background: linear-gradient(180deg, transparent, rgba(126, 196, 230, .32), transparent);
}

.bell {
  position: relative;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 38px;
  height: 38px;
  border: 1px solid transparent;
  border-radius: 50%;
  background: transparent;
  color: #b9d5e8;
  cursor: pointer;
  transition: background .16s, border-color .16s, color .16s;
}

.bell:hover {
  border-color: rgba(126, 196, 230, .32);
  background: rgba(70, 165, 220, .14);
  color: #8fe9fb;
}

.bell-dot {
  position: absolute;
  top: 8px;
  right: 9px;
  width: 7px;
  height: 7px;
  border-radius: 50%;
  background: #f2b544;
  box-shadow: 0 0 8px rgba(242, 181, 68, .9);
}

.user {
  position: relative;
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

.user:focus-visible {
  outline: 2px solid rgba(120, 193, 245, .65);
  outline-offset: 4px;
  border-radius: 8px;
}

.user-avatar {
  width: 38px;
  height: 38px;
  flex: none;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  border-radius: 50%;
  border: 1px solid rgba(95, 214, 238, .42);
  background: radial-gradient(circle at 35% 30%, #1e4a63, #0a2133);
  color: #bfeaf5;
}

.user-copy {
  display: flex;
  flex-direction: column;
  gap: 2px;
}

.user-copy b {
  font-size: 15px;
  font-weight: 500;
  color: #e8f0f7;
  white-space: nowrap;
}

.user-copy i {
  font-style: normal;
  font-size: 11.5px;
  color: #8ca8bf;
  white-space: nowrap;
}

.user-caret {
  width: 12px;
  height: 12px;
  flex: none;
  stroke: #8ca8bf;
  stroke-width: 1.5;
  stroke-linecap: round;
  stroke-linejoin: round;
  transition: transform .16s ease, stroke .16s ease;
}

.user:hover .user-caret {
  stroke: #c8ecff;
}

.user-caret.open {
  transform: rotate(180deg);
}

.user-wrap {
  position: relative;
  flex: none;
}

.user-menu {
  position: absolute;
  top: calc(100% + 12px);
  right: 0;
  z-index: 30;
  width: 154px;
  padding: 6px;
  border: 1px solid rgba(94, 162, 232, .42);
  border-radius: 11px;
  background: rgba(6, 18, 38, .97);
  box-shadow: 0 18px 44px rgba(0, 0, 0, .5), 0 0 22px rgba(42, 124, 222, .16);
  backdrop-filter: blur(10px);
}

.user-menu-item {
  display: flex;
  align-items: center;
  gap: 9px;
  width: 100%;
  height: 36px;
  padding: 0 10px;
  border: 0;
  border-radius: 7px;
  background: transparent;
  color: #cfe3f7;
  font: inherit;
  font-size: 13px;
  text-align: left;
  cursor: pointer;
  transition: background .16s, color .16s;
}

.user-menu-item .console-icon {
  flex: none;
  color: #86c9f8;
}

.user-menu-item:hover,
.user-menu-item:focus-visible {
  background: rgba(56, 126, 204, .24);
  color: #ffffff;
  outline: 0;
}

.user-menu-enter-active,
.user-menu-leave-active {
  transition: opacity .16s ease, transform .16s ease;
}

.user-menu-enter-from,
.user-menu-leave-to {
  opacity: 0;
  transform: translateY(-5px) scale(.98);
}

/* ── 主体 ─────────────────────────────────────────────── */
.portal-main {
  flex: 1;
  min-height: 0;
  display: flex;
  flex-direction: column;
  gap: 26px;
  padding: 18px 110px 34px;
}

.portal-hero {
  flex: none;
  display: flex;
  flex-direction: column;
  align-items: center;
  padding: 16px 0 10px;
  text-align: center;
}

.hero-title {
  margin: 0;
  font-family: "Source Han Serif SC", "Noto Serif SC", "Songti SC", "STSong", SimSun, serif;
  font-size: 62px;
  line-height: 1.08;
  font-weight: 700;
  letter-spacing: 6px;
  text-indent: 6px;
  background: linear-gradient(180deg, #ffffff 0%, #e5f2ff 46%, #a8d8ee 100%);
  -webkit-background-clip: text;
  background-clip: text;
  color: transparent;
  filter: drop-shadow(0 6px 24px rgba(0, 0, 0, .5)) drop-shadow(0 0 28px rgba(60, 150, 200, .26));
  white-space: nowrap;
}

.hero-sub {
  margin-top: 15px;
  display: flex;
  align-items: center;
  gap: 16px;
  font-size: 12px;
  letter-spacing: 3.8px;
  color: #9ecfe6;
  white-space: nowrap;
  text-shadow: 0 1px 12px rgba(0, 0, 0, .55);
}

.hero-sub::before,
.hero-sub::after {
  content: "";
  width: 60px;
  height: 1px;
  background: linear-gradient(90deg, transparent, rgba(126, 210, 238, .65));
}

.hero-sub::after {
  background: linear-gradient(90deg, rgba(126, 210, 238, .65), transparent);
}

.portal-section {
  flex: none;
}

.section-head {
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 0;
  margin-bottom: 14px;
}

/* 抵消 main.css 里全局 header 的装饰线/渐变背景 */
.section-head::before,
.section-head::after {
  content: none;
  display: none;
}

.section-bar {
  width: 4px;
  height: 20px;
  flex: none;
  border-radius: 3px;
  background: linear-gradient(180deg, #8fe9fb, #2b8fc9);
  box-shadow: 0 0 12px rgba(80, 190, 240, .45);
}

.section-head h3 {
  margin: 0;
  font-size: 21px;
  line-height: 1.2;
  font-weight: 600;
  letter-spacing: 1px;
  color: #eef7ff;
  white-space: nowrap;
}

.section-en {
  flex: none;
  margin-top: 3px;
  font-size: 9.5px;
  letter-spacing: 1.8px;
  color: #7193ad;
  white-space: nowrap;
}

.section-line {
  flex: 1;
  height: 1px;
  background: linear-gradient(90deg, rgba(126, 196, 230, .3), rgba(126, 196, 230, 0));
}

/* ── 大屏卡片 ─────────────────────────────────────────── */
.portal-screens {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 16px;
}

.screen-card {
  position: relative;
  overflow: hidden;
  height: 258px;
  border: 1px solid rgba(116, 180, 228, .24);
  border-radius: 14px;
  background: linear-gradient(155deg, rgba(11, 31, 54, .86) 0%, rgba(5, 15, 28, .92) 100%);
  box-shadow: 0 14px 36px rgba(0, 0, 0, .26), inset 0 1px 0 rgba(160, 215, 255, .08);
  cursor: pointer;
  transition: transform .18s ease, border-color .18s ease, box-shadow .18s ease;
}

.screen-card:hover,
.screen-card:focus-visible {
  border-color: rgba(111, 211, 243, .68);
  box-shadow: 0 18px 42px rgba(0, 0, 0, .34), 0 0 26px rgba(60, 170, 215, .18);
  transform: translateY(-3px);
  outline: 0;
}

.screen-thumb {
  position: absolute;
  inset: 0;
  width: 100%;
  height: 100%;
  object-fit: cover;
  opacity: .55;
  filter: saturate(.95) brightness(.95);
  transition: opacity .2s ease, transform .3s ease;
}

.screen-card:hover .screen-thumb {
  opacity: .68;
  transform: scale(1.03);
}

.screen-shade {
  position: absolute;
  inset: 0;
  z-index: 1;
  pointer-events: none;
  background:
    linear-gradient(90deg, rgba(4, 12, 23, .94) 0%, rgba(4, 12, 23, .72) 40%, rgba(4, 12, 23, .14) 100%),
    linear-gradient(180deg, rgba(4, 12, 23, .42) 0%, transparent 36%, rgba(4, 12, 23, .76) 100%);
}

.screen-content {
  position: relative;
  z-index: 2;
  display: flex;
  flex-direction: column;
  height: 100%;
  padding: 18px 20px 17px;
}

.screen-top {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
}

.screen-no {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  min-width: 38px;
  height: 30px;
  padding: 0 8px;
  border: 1px solid rgba(110, 210, 240, .42);
  border-radius: 8px;
  background: rgba(8, 26, 41, .55);
  color: #bfeafa;
  font-family: "Bahnschrift", "DIN Alternate", "Segoe UI", sans-serif;
  font-size: 17px;
  letter-spacing: 1px;
}

.screen-tag {
  font-size: 8.5px;
  letter-spacing: 1.6px;
  color: rgba(146, 203, 228, .58);
  white-space: nowrap;
}

.screen-copy {
  margin-top: 22px;
  min-width: 0;
}

.screen-copy h3 {
  margin: 0;
  font-size: 25px;
  line-height: 1.15;
  font-weight: 600;
  letter-spacing: 1.2px;
  color: #ffffff;
  white-space: nowrap;
  text-shadow: 0 2px 14px rgba(0, 0, 0, .38);
}

.screen-en {
  display: block;
  margin-top: 6px;
  font-size: 9.5px;
  letter-spacing: 1.5px;
  color: #75c9e6;
  white-space: nowrap;
}

.screen-desc {
  margin: 13px 0 0;
  font-size: 13px;
  letter-spacing: .4px;
  color: #c5dceb;
  white-space: nowrap;
}

.screen-enter {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  align-self: flex-start;
  margin-top: auto;
  padding: 6px 12px;
  border: 1px solid rgba(126, 196, 230, .26);
  border-radius: 999px;
  background: rgba(6, 22, 39, .48);
  color: #e3f5ff;
  font-size: 13px;
  letter-spacing: .5px;
  transition: border-color .18s, background .18s, color .18s;
}

.screen-card:hover .screen-enter {
  border-color: rgba(126, 210, 238, .62);
  background: rgba(38, 112, 160, .36);
  color: #8fe9fb;
}

.screen-add {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 5px;
  padding: 20px;
  border: 1.5px dashed rgba(94, 180, 225, .4);
  background: rgba(6, 18, 33, .42);
  text-align: center;
  box-shadow: none;
}

.screen-add:hover {
  border-color: rgba(111, 211, 243, .72);
  background: rgba(10, 32, 54, .55);
}

.add-plus {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 50px;
  height: 50px;
  margin-bottom: 6px;
  border: 1px solid rgba(95, 214, 238, .55);
  border-radius: 50%;
  background: rgba(20, 60, 90, .36);
  color: #8fe9fb;
  font-size: 30px;
  font-weight: 300;
  line-height: 1;
}

.screen-add h3 {
  margin: 0;
  font-size: 21px;
  font-weight: 600;
  letter-spacing: 1px;
  color: #eef7ff;
}

.add-en {
  font-size: 9px;
  letter-spacing: 1.5px;
  color: #79b5d2;
}

.screen-add p {
  margin: 9px 0 0;
  font-size: 12px;
  letter-spacing: .3px;
  color: #91aec4;
}

/* ── 业务模块 ─────────────────────────────────────────── */
.biz-section {
  margin-top: 2px;
}

.biz-all {
  flex: none;
  display: inline-flex;
  align-items: center;
  gap: 4px;
  padding: 3px 2px;
  border: 0;
  background: none;
  color: #93b8cf;
  font: inherit;
  font-size: 12px;
  letter-spacing: .3px;
  cursor: pointer;
  transition: color .16s;
}

.biz-all:hover {
  color: #8fe9fb;
}

.biz-grid {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 14px;
}

.biz-card {
  position: relative;
  display: flex;
  align-items: center;
  gap: 13px;
  min-width: 0;
  min-height: 92px;
  padding: 14px 18px;
  border: 1px solid rgba(94, 160, 214, .22);
  border-radius: 13px;
  background: linear-gradient(160deg, rgba(10, 29, 52, .7) 0%, rgba(5, 16, 31, .78) 100%);
  box-shadow: inset 0 1px 0 rgba(150, 205, 255, .06);
  backdrop-filter: blur(5px);
  cursor: pointer;
  transition: border-color .18s, background .18s, transform .18s, box-shadow .18s;
}

.biz-card:hover,
.biz-card:focus-visible {
  border-color: rgba(111, 211, 243, .58);
  background: linear-gradient(160deg, rgba(16, 45, 77, .82) 0%, rgba(7, 22, 42, .86) 100%);
  box-shadow: 0 10px 26px rgba(0, 0, 0, .22);
  transform: translateY(-2px);
  outline: 0;
}

.biz-icon {
  flex: none;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 42px;
  height: 42px;
  border: 1px solid rgba(100, 190, 235, .3);
  border-radius: 11px;
  background: linear-gradient(145deg, rgba(25, 82, 130, .5), rgba(8, 30, 54, .5));
  color: #78d6f4;
}

.biz-copy {
  min-width: 0;
  flex: 1;
}

.biz-copy h3 {
  margin: 0;
  font-size: 17px;
  line-height: 1.2;
  font-weight: 500;
  letter-spacing: .8px;
  color: #eef7ff;
  white-space: nowrap;
}

.biz-copy p {
  margin: 5px 0 0;
  overflow: hidden;
  font-size: 11.5px;
  letter-spacing: .25px;
  color: #8ea9bf;
  white-space: nowrap;
  text-overflow: ellipsis;
}

.biz-arrow {
  margin-left: auto;
  flex: none;
  color: #6c9ab5;
  transition: color .16s, transform .16s;
}

.biz-card:hover .biz-arrow {
  color: #8fe9fb;
  transform: translateX(2px);
}

/* ── 提示 ─────────────────────────────────────────────── */
.toast {
  position: absolute;
  left: 50%;
  top: 96px;
  z-index: 20;
  transform: translateX(-50%);
  padding: 8px 20px;
  border: 1px solid rgba(126, 166, 200, .25);
  border-radius: 999px;
  background: rgba(6, 13, 22, .94);
  font-size: 13px;
  color: #dbe9f3;
  white-space: nowrap;
}
</style>

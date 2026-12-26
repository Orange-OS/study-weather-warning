<script setup>
import { computed, onBeforeUnmount, ref } from 'vue'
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

function notify(message) {
  toast.value = message
  window.clearTimeout(toastTimer)
  toastTimer = window.setTimeout(() => {
    toast.value = ''
  }, 2400)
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

onBeforeUnmount(() => {
  window.clearTimeout(toastTimer)
})
</script>

<template>
  <div class="portal-page" translate="no">
    <div class="portal-stage">
      <!-- 整页背景切图：山塔与桥一次成型，随舞台一起缩放，不单独做 transform -->
      <img class="portal-bg" src="../assets/images/portal-bg.png" alt="" aria-hidden="true" />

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
            <button class="bell" type="button" title="消息通知" @click="notify('暂无新的预警消息')">
              <ConsoleIcon name="bell" :size="22" :stroke-width="1.4" />
              <i class="bell-dot" aria-hidden="true"></i>
            </button>

            <div class="user">
              <span class="user-avatar"><ConsoleIcon name="user" :size="24" :stroke-width="1.4" /></span>
              <span class="user-copy"><b>{{ userName }}</b><i>{{ userRole }}</i></span>
              <svg class="user-caret" viewBox="0 0 12 12" fill="none" aria-hidden="true">
                <path d="m2.5 4.5 3.5 3.5 3.5-3.5" />
              </svg>
            </div>
            <button class="portal-logout" type="button" title="退出登录" @click="handleLogout">
              退出
            </button>
          </div>
        </header>

        <div class="portal-hero">
          <div class="hero-title-row">
            <span class="hero-line" aria-hidden="true"></span>
            <span class="hero-diamond" aria-hidden="true"></span>
            <h2 class="hero-title">石家庄市气象监测与预警系统</h2>
            <span class="hero-diamond" aria-hidden="true"></span>
            <span class="hero-line right" aria-hidden="true"></span>
          </div>
          <div class="hero-sub">SHIJIAZHUANG METEOROLOGICAL MONITORING AND EARLY WARNING SYSTEM</div>
        </div>

        <section v-if="screens.length" class="portal-screens" aria-label="大屏中心">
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
            <div class="screen-top">
              <span class="screen-no">{{ item.no }}</span>
              <div class="screen-title">
                <h3>{{ item.name }}</h3>
                <span>{{ item.en }}</span>
              </div>
            </div>
            <p class="screen-desc">{{ item.desc }}</p>
            <span class="screen-enter">进入大屏 <ConsoleIcon name="arrow-right" :size="18" :stroke-width="1.8" /></span>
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
            <p>可根据业务需求 扩展定制新大屏</p>
          </article>
        </section>

        <section class="biz-section" aria-label="业务管理模块">
          <div class="biz-head">
            <span class="biz-bar" aria-hidden="true"></span>
            <h2>业务管理模块</h2>
            <span class="biz-en">BUSINESS MANAGEMENT</span>
            <span class="biz-line" aria-hidden="true"></span>
            <button class="biz-all" type="button" @click="notify('全部业务模块将在后续阶段接入')">
              全部模块 <ConsoleIcon name="arrow-right" :size="16" :stroke-width="1.8" />
            </button>
          </div>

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
                <ConsoleIcon :name="item.icon" :size="27" :stroke-width="1.35" />
              </span>
              <div class="biz-copy">
                <h3>{{ item.name }}</h3>
                <p>{{ item.desc }}</p>
              </div>
              <ConsoleIcon class="biz-arrow" name="chevron-right" :size="20" :stroke-width="1.6" />
            </article>
          </div>
        </section>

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
  background: radial-gradient(120% 100% at 50% 18%, #0a1c33 0%, #061223 45%, #060d16 100%);
  color: #e8f0f7;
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
  inset: 0;
  width: 100%;
  height: 100%;
  object-fit: cover;
  z-index: 0;
  pointer-events: none;
}

.portal-shell {
  position: absolute;
  inset: 0;
  z-index: 1;
  display: flex;
  flex-direction: column;
}

/* ── 顶栏 ─────────────────────────────────────────────── */
.portal-header {
  position: relative;
  flex: none;
  height: 78px;
  display: flex;
  align-items: center;
  gap: 16px;
  padding: 0 34px;
  background: linear-gradient(180deg, rgba(3, 10, 18, .92) 0%, rgba(3, 10, 18, .62) 72%, rgba(3, 10, 18, 0) 100%);
}
/* 抵消 main.css 里大屏 header 的全局装饰线 */
.portal-header::before,
.portal-header::after {
  content: none;
  display: none;
}
.portal-logo {
  flex: none;
  display: flex;
  align-items: center;
  gap: 12px;
}
.logo-art {
  width: 52px;
  height: 52px;
  flex: none;
  color: #46c6e6;
  stroke: currentColor;
  stroke-width: 1.5;
  stroke-linecap: round;
  stroke-linejoin: round;
  filter: drop-shadow(0 0 8px rgba(70, 198, 230, .35));
}
.logo-copy h1 {
  margin: 0;
  font-size: 25px;
  line-height: 1.08;
  font-weight: 600;
  letter-spacing: 1.5px;
  white-space: nowrap;
}
.logo-copy span {
  display: block;
  margin-top: 3px;
  font-size: 8.5px;
  letter-spacing: .8px;
  color: #8fb7cd;
  white-space: nowrap;
}
.header-right {
  flex: none;
  margin-left: auto;
  display: flex;
  align-items: center;
  gap: 18px;
}
.bell {
  position: relative;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 36px;
  height: 36px;
  border: 0;
  border-radius: 50%;
  background: none;
  color: #bcd9e8;
  cursor: pointer;
}
.bell:hover {
  background: rgba(95, 214, 238, .12);
  color: #8fe9fb;
}
.bell-dot {
  position: absolute;
  top: 6px;
  right: 7px;
  width: 7px;
  height: 7px;
  border-radius: 50%;
  background: #f2b544;
  box-shadow: 0 0 8px rgba(242, 181, 68, .9);
}
.user {
  display: flex;
  align-items: center;
  gap: 9px;
}
.user-avatar {
  width: 40px;
  height: 40px;
  flex: none;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  border-radius: 50%;
  border: 1px solid rgba(95, 214, 238, .45);
  background: radial-gradient(circle at 35% 30%, #1e4a63, #0a2133);
  color: #bfeaf5;
}
.user-copy {
  display: flex;
  flex-direction: column;
  gap: 1px;
}
.user-copy b {
  font-size: 16px;
  font-weight: 500;
  color: #e8f0f7;
  white-space: nowrap;
}
.user-copy i {
  font-style: normal;
  font-size: 12px;
  color: #93a7bc;
  white-space: nowrap;
}
.user-caret {
  width: 13px;
  height: 13px;
  flex: none;
  stroke: #93a7bc;
  stroke-width: 1.5;
  stroke-linecap: round;
  stroke-linejoin: round;
}

.portal-logout {
  padding: 5px 10px;
  border: 1px solid rgba(109, 174, 214, 0.38);
  border-radius: 6px;
  background: rgba(9, 26, 42, 0.5);
  color: #9db6c9;
  font-family: inherit;
  font-size: 12px;
  cursor: pointer;
  transition: color 0.16s, border-color 0.16s;
}

.portal-logout:hover {
  border-color: rgba(155, 213, 245, 0.75);
  color: #e8f6ff;
}

/* ── 中央标题 ─────────────────────────────────────────── */
.portal-hero {
  position: relative;
  flex: none;
  height: 318px;
  padding-top: 6px;
  display: flex;
  flex-direction: column;
  align-items: center;
}
/* 标题区轻雾：只压暗塔尖附近一小片，保证副标题与标语压在塔身上也清晰，不改变背景主体 */
.portal-hero::before {
  content: "";
  position: absolute;
  left: 50%;
  top: 24px;
  width: 1440px;
  height: 250px;
  transform: translateX(-50%);
  pointer-events: none;
  background: radial-gradient(56% 62% at 50% 52%, rgba(3, 10, 18, .5) 0%, rgba(3, 10, 18, .22) 56%, transparent 78%);
}
.hero-title-row,
.hero-sub {
  position: relative;
  z-index: 1;
}
.hero-title-row {
  display: flex;
  align-items: center;
  gap: 16px;
}
.hero-line {
  width: 156px;
  height: 1px;
  background: linear-gradient(90deg, transparent, rgba(126, 210, 238, .8));
}
.hero-line.right {
  background: linear-gradient(90deg, rgba(126, 210, 238, .8), transparent);
}
.hero-diamond {
  width: 9px;
  height: 9px;
  flex: none;
  border: 1px solid rgba(126, 210, 238, .85);
  transform: rotate(45deg);
}
.hero-title {
  margin: 0;
  font-family: "Source Han Serif SC", "Noto Serif SC", "Songti SC", "STSong", SimSun, serif;
  font-size: 78px;
  line-height: 1.05;
  font-weight: 700;
  letter-spacing: 7px;
  text-indent: 7px;
  background: linear-gradient(180deg, #ffffff 0%, #e6f4ff 42%, #a9dcf1 100%);
  -webkit-background-clip: text;
  background-clip: text;
  color: transparent;
  filter: drop-shadow(0 5px 22px rgba(0, 0, 0, .55)) drop-shadow(0 0 26px rgba(60, 150, 200, .3));
  white-space: nowrap;
}
.hero-sub {
  margin-top: 12px;
  display: flex;
  align-items: center;
  gap: 16px;
  font-size: 13.5px;
  letter-spacing: 4px;
  color: #9fd8ee;
  white-space: nowrap;
  text-shadow: 0 1px 10px rgba(0, 0, 0, .65);
}
.hero-sub::before,
.hero-sub::after {
  content: "";
  width: 54px;
  height: 1px;
  background: linear-gradient(90deg, transparent, rgba(126, 210, 238, .75));
}
.hero-sub::after {
  background: linear-gradient(90deg, rgba(126, 210, 238, .75), transparent);
}
/* ── 大屏入口 ─────────────────────────────────────────── */
.portal-screens {
  flex: none;
  height: 257px;
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 14px;
  padding: 0 140px;
}
.screen-card {
  position: relative;
  overflow: hidden;
  border: 1px solid rgba(94, 180, 225, .3);
  border-radius: 10px;
  background: rgba(10, 22, 36, .72);
  cursor: pointer;
  transition: border-color .18s, box-shadow .18s, transform .18s;
}
.screen-card::before {
  content: "";
  position: absolute;
  inset: 0;
  z-index: 1;
  pointer-events: none;
  background:
    linear-gradient(90deg, rgba(4, 11, 20, .95) 0%, rgba(4, 11, 20, .72) 34%, rgba(4, 11, 20, .06) 76%),
    linear-gradient(180deg, rgba(4, 11, 20, .5) 0%, transparent 38%, rgba(4, 11, 20, .78) 100%);
}
.screen-card:hover {
  border-color: rgba(95, 214, 238, .7);
  box-shadow: 0 0 22px rgba(60, 170, 215, .22), inset 0 0 24px rgba(60, 170, 215, .12);
  transform: translateY(-2px);
}
.screen-thumb {
  position: absolute;
  inset: 0;
  width: 100%;
  height: 100%;
  object-fit: cover;
  opacity: .95;
  filter: brightness(1.15) saturate(1.05);
}
.screen-top {
  position: absolute;
  top: 16px;
  left: 16px;
  right: 16px;
  z-index: 2;
  display: flex;
  align-items: flex-start;
  gap: 13px;
}
.screen-no {
  flex: none;
  width: 46px;
  height: 46px;
  display: flex;
  align-items: center;
  justify-content: center;
  border: 1px solid rgba(110, 210, 240, .55);
  border-radius: 6px;
  background: rgba(8, 26, 41, .6);
  color: #bfeafa;
  font-family: "Bahnschrift", "DIN Alternate", "Segoe UI", sans-serif;
  font-size: 23px;
  letter-spacing: .5px;
}
.screen-title h3 {
  margin: 0;
  font-size: 28px;
  line-height: 1.1;
  font-weight: 600;
  letter-spacing: 1.5px;
  color: #ffffff;
  white-space: nowrap;
}
.screen-title span {
  display: block;
  margin-top: 5px;
  font-size: 11.5px;
  letter-spacing: 1.4px;
  color: #7fd6ee;
  white-space: nowrap;
}
.screen-desc {
  position: absolute;
  left: 17px;
  top: 96px;
  z-index: 2;
  margin: 0;
  font-size: 14.5px;
  letter-spacing: .8px;
  color: #dbeaf4;
  white-space: nowrap;
}
.screen-enter {
  position: absolute;
  left: 17px;
  bottom: 16px;
  z-index: 2;
  display: inline-flex;
  align-items: center;
  gap: 6px;
  font-size: 16px;
  letter-spacing: .5px;
  color: #eaf8ff;
}
.screen-card:hover .screen-enter {
  color: #7fe6fb;
}
.screen-add {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 5px;
  border: 2px dashed rgba(94, 180, 225, .42);
  background: rgba(10, 22, 36, .72);
}
.screen-add::before {
  content: none;
}
.screen-add .add-plus {
  width: 68px;
  height: 68px;
  margin-bottom: 8px;
  display: flex;
  align-items: center;
  justify-content: center;
  border: 1px solid rgba(95, 214, 238, .65);
  border-radius: 50%;
  color: #5fd6ee;
  font-size: 40px;
  font-weight: 300;
  line-height: 1;
  box-shadow: 0 0 22px rgba(60, 190, 230, .22), inset 0 0 18px rgba(60, 190, 230, .16);
}
.screen-add h3 {
  margin: 0;
  font-size: 25px;
  font-weight: 500;
  letter-spacing: 2px;
  color: #e8f0f7;
}
.screen-add .add-en {
  font-size: 11px;
  letter-spacing: 2.4px;
  color: #6fc9e0;
}
.screen-add p {
  margin: 7px 0 0;
  font-size: 14.5px;
  letter-spacing: 1.5px;
  color: #9fb6c8;
}

/* ── 业务管理模块 ─────────────────────────────────────── */
.biz-section {
  flex: none;
  margin-top: 22px;
  padding: 0 140px;
}
.biz-head {
  height: 40px;
  display: flex;
  align-items: center;
  gap: 12px;
}
.biz-bar {
  width: 4px;
  height: 23px;
  flex: none;
  border-radius: 2px;
  background: linear-gradient(180deg, #8fe9fb, #2a8fb5);
  box-shadow: 0 0 10px rgba(95, 214, 238, .7);
}
.biz-head h2 {
  margin: 0;
  font-size: 24px;
  font-weight: 600;
  letter-spacing: 1.5px;
  color: #eef7ff;
  white-space: nowrap;
}
.biz-en {
  font-size: 10.5px;
  letter-spacing: 1.8px;
  color: #7fc6dd;
  white-space: nowrap;
}
.biz-line {
  flex: 1;
  height: 1px;
  margin: 0 14px;
  background: linear-gradient(90deg, rgba(90, 180, 220, .4), transparent 78%);
}
.biz-all {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  padding: 4px 0;
  border: 0;
  background: none;
  color: #cfe6f5;
  font: inherit;
  font-size: 14.5px;
  letter-spacing: .5px;
  cursor: pointer;
  white-space: nowrap;
}
.biz-all:hover {
  color: #8fe9fb;
}
.biz-grid {
  margin-top: 6px;
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  grid-template-rows: repeat(2, 82px);
  gap: 12px 14px;
}
.biz-card {
  position: relative;
  display: flex;
  align-items: center;
  gap: 14px;
  padding: 0 16px;
  border: 1px solid rgba(94, 180, 225, .24);
  border-radius: 10px;
  background: rgba(10, 22, 36, .72);
  box-shadow: inset 0 1px 0 rgba(126, 196, 230, .08);
  color: inherit;
  font: inherit;
  text-align: left;
  cursor: pointer;
  transition: border-color .18s, box-shadow .18s;
}
.biz-card:hover {
  border-color: rgba(95, 214, 238, .62);
  box-shadow: 0 0 18px rgba(60, 170, 215, .18), inset 0 0 20px rgba(60, 170, 215, .1);
}
.biz-icon {
  width: 52px;
  height: 52px;
  flex: none;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  border: 1px solid rgba(95, 214, 238, .42);
  border-radius: 12px;
  background: radial-gradient(circle at 50% 42%, rgba(60, 170, 210, .24), rgba(7, 22, 36, .12));
  box-shadow: inset 0 0 14px rgba(60, 190, 230, .18);
  color: #5fd6ee;
}
.biz-copy {
  min-width: 0;
}
.biz-copy h3 {
  margin: 0;
  font-size: 19px;
  font-weight: 500;
  letter-spacing: 1px;
  color: #eef7ff;
  white-space: nowrap;
}
.biz-copy p {
  margin: 5px 0 0;
  font-size: 12.5px;
  letter-spacing: .3px;
  color: #93a7bc;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}
.biz-arrow {
  margin-left: auto;
  flex: none;
  color: #7fb7cc;
}
.biz-card:hover .biz-arrow {
  color: #8fe9fb;
}

/* ── 提示 ─────────────────────────────────────────────── */
.toast {
  position: absolute;
  left: 50%;
  top: 16px;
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

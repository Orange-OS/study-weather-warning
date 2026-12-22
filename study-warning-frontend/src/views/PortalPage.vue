<script setup>
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { accessibleMenu, allMenusForScope, authState, logout } from '../auth/session'
import { confirmLogout } from '../auth/logoutFlow'
import ConsoleIcon from '../components/console/ConsoleIcon.vue'
import WeatherIcon from '../components/WeatherIcon.vue'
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
/** 平面满幅：宽、高分别按 1920×1080 反算缩放比，任何窗口都铺满且没有黑边 */
const scaleX = ref(1)
const scaleY = ref(1)

function fit() {
  scaleX.value = (window.innerWidth || 1920) / 1920
  scaleY.value = (window.innerHeight || 1080) / 1080
}

const toast = ref('')
let toastTimer = null

function notify(message) {
  toast.value = message
  window.clearTimeout(toastTimer)
  toastTimer = window.setTimeout(() => {
    toast.value = ''
  }, 2400)
}

/* ── 顶栏：导航 / 天气 / 时间 / 用户 ─────────────────────────── */

const navItems = [
  { key: 'home', label: '首页', active: true },
  { key: 'monitor', label: '监测预警', routeName: 'dashboard' },
  { key: 'business', label: '业务管理', routeName: 'admin-workbench' },
  { key: 'data', label: '数据资源' },
  { key: 'decision', label: '决策支持' },
  { key: 'help', label: '帮助中心' }
]

const visibleNavItems = computed(() =>
  navItems.filter((item) => item.key !== 'monitor' || accessibleMenu('dashboard'))
)

function openNav(item) {
  if (item.active) return
  if (item.routeName) {
    navigate(item.routeName, item.label)
    return
  }
  notify(`${item.label}模块将在后续阶段接入`)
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

const now = ref(new Date())
let clockTimer = null
const WEEKDAYS = ['星期日', '星期一', '星期二', '星期三', '星期四', '星期五', '星期六']
const pad2 = (value) => String(value).padStart(2, '0')
const dateText = computed(
  () => `${now.value.getFullYear()}年${now.value.getMonth() + 1}月${now.value.getDate()}日`
)
const weekText = computed(() => WEEKDAYS[now.value.getDay()])
const timeText = computed(
  () => `${pad2(now.value.getHours())}:${pad2(now.value.getMinutes())}:${pad2(now.value.getSeconds())}`
)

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
  fit()
  window.addEventListener('resize', fit)
  clockTimer = window.setInterval(() => {
    now.value = new Date()
  }, 1000)
})

onBeforeUnmount(() => {
  window.removeEventListener('resize', fit)
  window.clearInterval(clockTimer)
  window.clearTimeout(toastTimer)
})
</script>

<template>
  <div class="portal-page" translate="no">
    <div class="portal-stage" :style="{ transform: `translate(-50%, -50%) scale(${scaleX}, ${scaleY})` }">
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

          <span class="header-divider" aria-hidden="true"></span>

          <div class="system-title">
            <b>气象监测与预警</b>
            <span>METEOROLOGICAL MONITORING &amp; EARLY WARNING</span>
          </div>

          <nav class="portal-nav" aria-label="主导航">
            <button
              v-for="item in visibleNavItems"
              :key="item.key"
              type="button"
              :class="{ active: item.active }"
              @click="openNav(item)"
            >
              {{ item.label }}
            </button>
          </nav>

          <div class="header-right">
            <div class="weather">
              <WeatherIcon type="晴间多云" :size="42" />
              <div class="weather-copy">
                <div class="weather-line"><b>石家庄</b><span>晴</span><strong>-3°C</strong></div>
                <div class="weather-sub">湿度 36%　东北风 2级</div>
              </div>
            </div>

            <span class="header-sep" aria-hidden="true"></span>

            <div class="datetime">
              <ConsoleIcon class="datetime-icon" name="calendar" :size="28" :stroke-width="1.4" />
              <div class="datetime-copy">
                <b>{{ dateText }}</b>
                <span>{{ weekText }} {{ timeText }}</span>
              </div>
            </div>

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
          <div class="hero-tagline">
            <span>监测</span><i aria-hidden="true"></i>
            <span>预警</span><i aria-hidden="true"></i>
            <span>指挥</span><i aria-hidden="true"></i>
            <span>服务</span>
            <em aria-hidden="true"></em>
            <span>以高精度气象保障高质量发展</span>
          </div>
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

        <footer class="portal-footer">
          <div class="footer-status">
            <span class="status-dot" aria-hidden="true"></span>
            <span class="status-copy">
              <b>系统运行正常</b>
              <span>SYSTEM RUNNING NORMALLY</span>
            </span>
          </div>
          <span class="footer-sep" aria-hidden="true"></span>
          <div class="footer-metric">
            <ConsoleIcon class="footer-icon" name="users" :size="22" :stroke-width="1.4" />
            <span class="footer-metric-copy"><label>在线站点</label><b>22 / 22</b></span>
          </div>
          <span class="footer-sep" aria-hidden="true"></span>
          <div class="footer-metric">
            <ConsoleIcon class="footer-icon" name="sync" :size="22" :stroke-width="1.4" />
            <span class="footer-metric-copy"><label>数据接入</label><b>实时正常</b></span>
          </div>
          <span class="footer-sep" aria-hidden="true"></span>
          <div class="footer-metric">
            <ConsoleIcon class="footer-icon" name="bell" :size="22" :stroke-width="1.4" />
            <span class="footer-metric-copy"><label>今日预警发布</label><b>2 次</b></span>
          </div>
          <span class="footer-sep" aria-hidden="true"></span>
          <div class="footer-metric">
            <span class="footer-metric-copy"><label>服务覆盖</label><b>全市 22 个县（区）</b></span>
          </div>

          <span class="footer-spacer"></span>

          <div class="footer-meta">
            <span>石家庄市气象监测与预警系统 V3.0</span>
            <span class="footer-copy">
              <svg class="shield" viewBox="0 0 20 20" fill="none" aria-hidden="true">
                <path d="M10 2.6 16.4 5v5.1c0 3.6-2.6 6.4-6.4 7.6-3.8-1.2-6.4-4-6.4-7.6V5L10 2.6Z" />
                <path d="m7.3 9.9 2 2 3.5-3.9" />
              </svg>
              © 石家庄市气象局 版权所有
            </span>
          </div>
        </footer>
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
  left: 50%;
  top: 50%;
  width: 1920px;
  height: 1080px;
  transform-origin: center;
}
.portal-bg {
  position: absolute;
  inset: 0;
  width: 1920px;
  height: 1080px;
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
.header-divider {
  flex: none;
  width: 1px;
  height: 40px;
  margin: 0 6px;
  background: linear-gradient(180deg, transparent, rgba(126, 196, 230, .45), transparent);
}
.system-title {
  flex: none;
  display: flex;
  flex-direction: column;
  gap: 2px;
  padding-right: 10px;
}
.system-title b {
  font-size: 19px;
  font-weight: 500;
  letter-spacing: 1.5px;
  white-space: nowrap;
}
.system-title span {
  font-size: 8.5px;
  letter-spacing: .7px;
  color: #8fb7cd;
  white-space: nowrap;
}
.portal-nav {
  flex: 1;
  min-width: 0;
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 30px;
}
.portal-nav button {
  position: relative;
  padding: 5px 2px;
  border: 0;
  background: none;
  color: #cfe3ef;
  font: inherit;
  font-size: 18px;
  letter-spacing: 1.5px;
  cursor: pointer;
  white-space: nowrap;
}
.portal-nav button:hover {
  color: #8fe9fb;
}
.portal-nav button.active {
  color: #5fd6ee;
}
.portal-nav button.active::after {
  content: "";
  position: absolute;
  left: 50%;
  bottom: -3px;
  width: 46px;
  height: 3px;
  border-radius: 2px;
  transform: translateX(-50%);
  background: linear-gradient(90deg, transparent, #5fd6ee 30%, #5fd6ee 70%, transparent);
  box-shadow: 0 0 10px rgba(95, 214, 238, .8);
}
.header-right {
  flex: none;
  display: flex;
  align-items: center;
  gap: 18px;
}
.weather {
  display: flex;
  align-items: center;
  gap: 9px;
}
.weather-copy {
  display: flex;
  flex-direction: column;
  gap: 3px;
}
.weather-line {
  display: flex;
  align-items: baseline;
  gap: 8px;
  font-size: 17px;
  letter-spacing: .5px;
  white-space: nowrap;
}
.weather-line b {
  font-weight: 500;
}
.weather-line strong {
  font-size: 21px;
  font-weight: 600;
  color: #ffffff;
  font-family: "Bahnschrift", "DIN Alternate", "Segoe UI", sans-serif;
}
.weather-sub {
  font-size: 12.5px;
  color: #93a7bc;
  letter-spacing: .4px;
  white-space: nowrap;
}
.header-sep {
  width: 1px;
  height: 40px;
  background: linear-gradient(180deg, transparent, rgba(126, 196, 230, .35), transparent);
}
.datetime {
  display: flex;
  align-items: center;
  gap: 9px;
}
.datetime-icon {
  color: #5fd6ee;
  flex: none;
}
.datetime-copy b {
  display: block;
  font-size: 14.5px;
  font-weight: 500;
  color: #dbe9f3;
  white-space: nowrap;
}
.datetime-copy span {
  display: block;
  margin-top: 2px;
  font-size: 12.5px;
  color: #9fb6c8;
  white-space: nowrap;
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
.hero-sub,
.hero-tagline {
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
.hero-tagline {
  margin-top: 14px;
  display: flex;
  align-items: center;
  gap: 10px;
  font-size: 15.5px;
  letter-spacing: 5px;
  color: #cfe6f5;
  white-space: nowrap;
  text-shadow: 0 1px 10px rgba(0, 0, 0, .7);
}
.hero-tagline i {
  width: 4px;
  height: 4px;
  border-radius: 50%;
  background: rgba(126, 210, 238, .8);
}
.hero-tagline em {
  width: 9px;
  height: 9px;
  margin: 0 4px;
  border: 1px solid rgba(126, 210, 238, .7);
  transform: rotate(45deg);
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

/* ── 底栏 ─────────────────────────────────────────────── */
.portal-footer {
  position: absolute;
  left: 0;
  right: 0;
  bottom: 0;
  z-index: 3;
  height: 66px;
  display: flex;
  align-items: center;
  gap: 18px;
  padding: 0 42px 0 46px;
  background: linear-gradient(180deg, transparent, rgba(6, 13, 22, .85));
}
.footer-status {
  display: flex;
  align-items: center;
  gap: 11px;
  flex: none;
}
.status-dot {
  width: 9px;
  height: 9px;
  flex: none;
  border-radius: 50%;
  background: #34c38f;
  box-shadow: 0 0 10px rgba(52, 195, 143, .9);
}
.status-copy b {
  display: block;
  font-size: 17px;
  font-weight: 600;
  letter-spacing: .8px;
  color: #f2fbff;
  white-space: nowrap;
}
.status-copy span {
  display: block;
  margin-top: 2px;
  font-size: 9px;
  letter-spacing: 1.3px;
  color: #5fd6ee;
  white-space: nowrap;
}
.footer-sep {
  width: 1px;
  height: 34px;
  flex: none;
  background: linear-gradient(180deg, transparent, rgba(126, 196, 230, .32), transparent);
}
.footer-metric {
  display: flex;
  align-items: center;
  gap: 9px;
  flex: none;
}
.footer-icon {
  color: #5fd6ee;
  flex: none;
}
.footer-metric-copy label {
  display: block;
  font-size: 12px;
  letter-spacing: .4px;
  color: #9fb6c8;
  white-space: nowrap;
}
.footer-metric-copy b {
  display: block;
  margin-top: 2px;
  font-size: 15.5px;
  font-weight: 500;
  letter-spacing: .5px;
  color: #eaf5fc;
  white-space: nowrap;
}
.footer-spacer {
  flex: 1;
}
.footer-meta {
  display: flex;
  align-items: center;
  gap: 18px;
  flex: none;
  font-size: 13.5px;
  color: #b9d2e2;
  white-space: nowrap;
}
.footer-copy {
  display: inline-flex;
  align-items: center;
  gap: 7px;
  color: #9fb6c8;
}
.shield {
  width: 17px;
  height: 17px;
  flex: none;
  stroke: #9fb6c8;
  stroke-width: 1.4;
  stroke-linecap: round;
  stroke-linejoin: round;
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

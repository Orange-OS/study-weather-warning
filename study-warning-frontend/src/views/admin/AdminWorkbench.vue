<script setup>
import { useRouter } from 'vue-router'
import ConsoleIcon from '../../components/console/ConsoleIcon.vue'
import AdminTrendPanel from '../../components/admin/AdminTrendPanel.vue'
import { ensureWorkbenchData, useWorkbenchData } from '../../composables/useWorkbenchData'

const router = useRouter()
ensureWorkbenchData()

const { stationRows, totalCount, onlineCount, allOnline, currentRows } = useWorkbenchData()

/* ── 演示数据：预警 / 任务 / 公告后端暂无接口 ─────────────── */

const warnings = [
  { label: '寒潮', count: 1 },
  { label: '道路结冰', count: 1 }
]

const tasks = [
  { name: '自动数据质控任务', type: '数据质控', tone: 'blue', time: '09:30:00', state: 'done' },
  { name: '预警信息分发任务', type: '预警发布', tone: 'amber', time: '09:15:22', state: 'done' },
  { name: '站点状态巡检任务', type: '巡检任务', tone: 'violet', time: '08:45:10', state: 'done' },
  { name: '历史数据备份任务', type: '数据备份', tone: 'cyan', time: '08:00:05', state: 'running', progress: 68 }
]

const notices = [
  {
    title: '关于系统升级维护的通知',
    tag: '系统',
    tone: 'blue',
    desc: '系统将于01月18日02:00-04:00进行升级维护',
    date: '01-14'
  },
  {
    title: '寒潮天气过程监测预警说明',
    tag: '预警',
    tone: 'amber',
    desc: '预计15-16日石家庄有寒潮过程，请加强监测',
    date: '01-13'
  },
  {
    title: '2026年冬季气象数据质量检查通报',
    tag: '数据',
    tone: 'cyan',
    desc: '各站点1月上半月数据质量检查结果已发布',
    date: '01-12'
  },
  {
    title: '用户权限季度审核提醒',
    tag: '管理',
    tone: 'violet',
    desc: '请各单位于01月20日前完成权限审核',
    date: '01-10'
  }
]

const successRate = 99.2
const RING_RADIUS = 34
const RING_LENGTH = 2 * Math.PI * RING_RADIUS
const ringDash = `${(successRate / 100) * RING_LENGTH} ${RING_LENGTH}`

function go(routeName) {
  router.push({ name: routeName })
}
</script>

<template>
  <div class="wb">
    <!-- ── KPI 指标卡 ─────────────────────────────────────── -->
    <section class="kpi-row" aria-label="核心指标">
      <article
        class="kpi-card tone-cyan"
        role="button"
        tabindex="0"
        @click="go('admin-stations')"
        @keydown.enter.prevent="go('admin-stations')"
      >
        <div class="kpi-head">
          <span class="kpi-icon"><ConsoleIcon name="pin" :size="21" :stroke-width="1.6" /></span>
          <span class="kpi-title">在线站点</span>
        </div>
        <div class="kpi-value">
          <b>{{ onlineCount }}</b>
          <small>/{{ totalCount }}</small>
        </div>
        <div class="kpi-note">
          <span class="ok">{{ allOnline ? '全部正常运行' : `${totalCount - onlineCount} 个站点离线` }}</span>
          <em v-if="allOnline" class="up">↑</em>
        </div>
        <div class="kpi-foot">
          <svg class="spark" viewBox="0 0 86 20" preserveAspectRatio="none" aria-hidden="true">
            <polyline
              points="1,15 9,12 17,14 25,9 33,11 41,6 49,9 57,4 65,8 73,5 85,2"
              fill="none"
              stroke="rgba(79,195,255,.85)"
              stroke-width="1.6"
              stroke-linecap="round"
              stroke-linejoin="round"
            />
          </svg>
          <span>较昨日持平</span>
        </div>
        <svg class="kpi-art art-globe" viewBox="0 0 140 140" fill="none" aria-hidden="true">
          <circle cx="70" cy="70" r="48" stroke="currentColor" stroke-width="1.3" />
          <ellipse cx="70" cy="70" rx="48" ry="18" stroke="currentColor" stroke-width="1.1" opacity=".55" />
          <ellipse cx="70" cy="70" rx="22" ry="48" stroke="currentColor" stroke-width="1.1" opacity=".5" />
          <path d="M24 54h92M24 86h92" stroke="currentColor" stroke-width="1" opacity=".4" />
          <circle cx="112" cy="26" r="9" stroke="currentColor" stroke-width="1.3" />
          <path d="M112 17v18M103 26h18" stroke="currentColor" stroke-width="1" opacity=".6" />
          <circle cx="22" cy="112" r="5" fill="currentColor" opacity=".45" />
        </svg>
      </article>

      <article
        class="kpi-card tone-blue"
        role="button"
        tabindex="0"
        @click="go('admin-data')"
        @keydown.enter.prevent="go('admin-data')"
      >
        <div class="kpi-head">
          <span class="kpi-icon"><ConsoleIcon name="database" :size="21" :stroke-width="1.6" /></span>
          <span class="kpi-title">今日数据</span>
        </div>
        <div class="kpi-value">
          <b>{{ currentRows }}</b>
          <small>条</small>
        </div>
        <div class="kpi-note">
          <span>已接入</span>
          <i class="live-dot" aria-hidden="true"></i>
          <span>实时更新中</span>
        </div>
        <div class="kpi-foot">
          <span class="trend-up">▲ 12.5%</span>
        </div>
        <svg class="kpi-art art-db" viewBox="0 0 120 120" fill="none" aria-hidden="true">
          <circle cx="60" cy="55" r="46" stroke="currentColor" stroke-width="1.2" opacity=".5" />
          <ellipse cx="60" cy="38" rx="28" ry="10" stroke="currentColor" stroke-width="1.4" />
          <path d="M32 38v18c0 5.5 12.5 10 28 10s28-4.5 28-10V38" stroke="currentColor" stroke-width="1.4" />
          <path d="M32 56v18c0 5.5 12.5 10 28 10s28-4.5 28-10V56" stroke="currentColor" stroke-width="1.4" opacity=".7" />
        </svg>
        <svg class="mini-bars" viewBox="0 0 68 40" aria-hidden="true">
          <defs>
            <linearGradient id="kpi-bar-fill" x1="0" y1="0" x2="0" y2="1">
              <stop offset="0" stop-color="#6ec8ff" />
              <stop offset="1" stop-color="#2f7fe0" stop-opacity=".35" />
            </linearGradient>
          </defs>
          <rect x="0" y="27" width="6" height="13" rx="1.5" fill="url(#kpi-bar-fill)" opacity=".65" />
          <rect x="10" y="22" width="6" height="18" rx="1.5" fill="url(#kpi-bar-fill)" opacity=".75" />
          <rect x="20" y="25" width="6" height="15" rx="1.5" fill="url(#kpi-bar-fill)" opacity=".65" />
          <rect x="30" y="17" width="6" height="23" rx="1.5" fill="url(#kpi-bar-fill)" opacity=".85" />
          <rect x="40" y="12" width="6" height="28" rx="1.5" fill="url(#kpi-bar-fill)" />
          <rect x="50" y="19" width="6" height="21" rx="1.5" fill="url(#kpi-bar-fill)" opacity=".8" />
          <rect x="60" y="8" width="6" height="32" rx="1.5" fill="url(#kpi-bar-fill)" />
        </svg>
      </article>

      <article
        class="kpi-card tone-amber"
        role="button"
        tabindex="0"
        @click="go('admin-warnings')"
        @keydown.enter.prevent="go('admin-warnings')"
      >
        <div class="kpi-head">
          <span class="kpi-icon"><ConsoleIcon name="alert-triangle" :size="21" :stroke-width="1.6" /></span>
          <span class="kpi-title">生效预警</span>
        </div>
        <div class="kpi-value">
          <b>2</b>
          <small>条</small>
        </div>
        <div class="kpi-note">
          <span>当前生效中</span>
          <span class="warn-badge">需关注</span>
        </div>
        <div class="kpi-chips">
          <span v-for="item in warnings" :key="item.label">{{ item.label }} {{ item.count }} 条</span>
        </div>
        <svg class="kpi-art art-alert" viewBox="0 0 130 130" fill="none" aria-hidden="true">
          <path d="M65 20 118 108H12L65 20Z" stroke="currentColor" stroke-width="1.6" opacity=".6" />
          <path d="M65 44v34M65 88v.5" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" opacity=".7" />
        </svg>
      </article>

      <article
        class="kpi-card tone-teal"
        role="button"
        tabindex="0"
        @click="go('admin-tasks')"
        @keydown.enter.prevent="go('admin-tasks')"
      >
        <div class="kpi-head">
          <span class="kpi-icon"><ConsoleIcon name="check-circle" :size="21" :stroke-width="1.6" /></span>
          <span class="kpi-title">任务成功率</span>
        </div>
        <div class="kpi-value">
          <b>{{ successRate }}</b>
          <small>%</small>
        </div>
        <div class="kpi-note">
          <span>近7日平均</span>
          <span class="trend-up">▲ 0.6%</span>
        </div>
        <svg class="kpi-ring" viewBox="0 0 96 96" aria-hidden="true">
          <defs>
            <linearGradient id="kpi-ring-fill" x1="0" y1="0" x2="1" y2="1">
              <stop offset="0" stop-color="#8ff0e2" />
              <stop offset="1" stop-color="#2fb7a4" />
            </linearGradient>
          </defs>
          <circle cx="48" cy="48" r="34" fill="none" stroke="rgba(60,130,180,.28)" stroke-width="6" />
          <circle
            cx="48"
            cy="48"
            r="34"
            fill="none"
            stroke="url(#kpi-ring-fill)"
            stroke-width="6"
            stroke-linecap="round"
            :stroke-dasharray="ringDash"
            transform="rotate(-90 48 48)"
          />
          <text x="48" y="53" text-anchor="middle" class="ring-text">{{ successRate }}%</text>
        </svg>
      </article>
    </section>

    <!-- ── 趋势 + 站点状态 ─────────────────────────────────── -->
    <section class="mid-row">
      <AdminTrendPanel />

      <article class="panel station-panel">
        <header class="panel-head">
          <h3 class="panel-title">
            <ConsoleIcon class="title-icon" name="pin" :size="21" :stroke-width="1.6" />
            站点状态
          </h3>
          <button class="more-link" type="button" @click="go('admin-stations')">
            查看全部
            <ConsoleIcon name="chevron-right" :size="14" :stroke-width="1.6" />
          </button>
        </header>

        <ul class="station-list">
          <li v-for="station in stationRows" :key="station.code" class="station-row">
            <span class="status-dot" :class="{ off: !station.online }" aria-hidden="true"></span>
            <span class="station-name">
              <b>{{ station.title }}</b>
              <span>{{ station.sub }}</span>
            </span>
            <span class="station-state" :class="{ off: !station.online }">
              {{ station.online ? '在线' : '离线' }}
            </span>
            <span class="station-value">{{ station.temp }}</span>
            <span class="station-value">{{ station.wind }}</span>
          </li>
        </ul>

        <footer class="station-foot">
          <span class="station-total">
            共 {{ totalCount }} 个站点 · {{ allOnline ? '全部在线' : `${onlineCount} 个在线` }}
          </span>
          <span class="foot-dot" aria-hidden="true"></span>
          <span class="station-bar" aria-hidden="true">
            <i :style="{ width: `${(onlineCount / Math.max(totalCount, 1)) * 100}%` }"></i>
          </span>
        </footer>
      </article>
    </section>

    <!-- ── 最近任务 + 公告通知 ─────────────────────────────── -->
    <section class="bottom-row">
      <article class="panel task-panel">
        <header class="panel-head">
          <h3 class="panel-title">
            <ConsoleIcon class="title-icon" name="clock" :size="21" :stroke-width="1.6" />
            最近任务
          </h3>
          <button class="more-link" type="button" @click="go('admin-tasks')">
            查看全部
            <ConsoleIcon name="chevron-right" :size="14" :stroke-width="1.6" />
          </button>
        </header>

        <div class="task-table" role="table" aria-label="最近任务">
          <div class="task-row task-head" role="row">
            <span>任务名称</span>
            <span>类型</span>
            <span>执行时间</span>
            <span>状态</span>
          </div>

          <div v-for="task in tasks" :key="task.name" class="task-row" role="row">
            <span class="task-name">
              <span class="task-icon" :class="`t-${task.tone}`">
                <ConsoleIcon name="file-text" :size="15" :stroke-width="1.6" />
              </span>
              {{ task.name }}
            </span>
            <span>
              <span class="type-chip" :class="`t-${task.tone}`">{{ task.type }}</span>
            </span>
            <span class="task-time">{{ task.time }}</span>
            <span class="task-status">
              <template v-if="task.state === 'running'">
                <span class="run-state"><i aria-hidden="true"></i>执行中</span>
                <span class="run-progress" aria-hidden="true">
                  <i :style="{ width: `${task.progress}%` }"></i>
                </span>
                <em class="run-percent">{{ task.progress }}%</em>
              </template>
              <span v-else class="done-chip">
                <ConsoleIcon name="check" :size="11" :stroke-width="2.6" />
                已完成
              </span>
            </span>
          </div>
        </div>
      </article>

      <article class="panel notice-panel">
        <header class="panel-head">
          <h3 class="panel-title">
            <ConsoleIcon class="title-icon" name="megaphone" :size="21" :stroke-width="1.6" />
            公告通知
          </h3>
          <button class="more-link" type="button" @click="go('admin-notices')">
            查看全部
            <ConsoleIcon name="chevron-right" :size="14" :stroke-width="1.6" />
          </button>
        </header>

        <ul class="notice-list">
          <li v-for="notice in notices" :key="notice.title" class="notice-item">
            <div class="notice-main">
              <div class="notice-line">
                <i class="notice-bullet" :class="`t-${notice.tone}`" aria-hidden="true"></i>
                <b>{{ notice.title }}</b>
                <span class="notice-tag" :class="`t-${notice.tone}`">{{ notice.tag }}</span>
              </div>
              <p>{{ notice.desc }}</p>
            </div>
            <time class="notice-date">{{ notice.date }}</time>
          </li>
        </ul>
      </article>
    </section>
  </div>
</template>

<style scoped>
.wb {
  display: flex;
  flex-direction: column;
  gap: 20px;
  height: 100%;
  min-height: 0;
}

/* ── KPI 卡片 ───────────────────────────────────────────── */
.kpi-row {
  flex: none;
  width: calc(100% - 320px);
  height: 200px;
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 24px;
}

.kpi-card {
  position: relative;
  overflow: hidden;
  display: flex;
  flex-direction: column;
  min-width: 0;
  padding: 17px 20px 14px;
  border: 1px solid rgba(var(--accent-rgb), 0.34);
  border-radius: 14px;
  background: linear-gradient(155deg, rgba(14, 36, 66, 0.88) 0%, rgba(8, 22, 46, 0.8) 58%, rgba(6, 17, 38, 0.74) 100%);
  box-shadow:
    inset 0 1px 0 rgba(150, 205, 255, 0.12),
    0 14px 32px rgba(0, 0, 0, 0.25);
  backdrop-filter: blur(8px);
  color: inherit;
  font: inherit;
  text-align: left;
  cursor: pointer;
  transition: border-color 0.18s, transform 0.18s, box-shadow 0.18s;
}

.kpi-card::before {
  content: "";
  position: absolute;
  right: -46px;
  top: -58px;
  width: 200px;
  height: 200px;
  background: radial-gradient(circle, rgba(var(--accent-rgb), 0.17), transparent 68%);
  pointer-events: none;
}

.kpi-card:hover {
  border-color: rgba(var(--accent-rgb), 0.72);
  transform: translateY(-2px);
  box-shadow:
    0 18px 38px rgba(0, 0, 0, 0.32),
    0 0 26px rgba(var(--accent-rgb), 0.15);
}

.kpi-card:focus-visible {
  outline: 2px solid rgba(var(--accent-rgb), 0.8);
  outline-offset: 2px;
}

.tone-cyan { --accent-rgb: 79, 195, 255; }
.tone-blue { --accent-rgb: 77, 151, 255; }
.tone-amber { --accent-rgb: 246, 169, 75; }
.tone-teal { --accent-rgb: 57, 214, 184; }

.kpi-head {
  position: relative;
  z-index: 1;
  display: flex;
  align-items: center;
  gap: 12px;
}

.kpi-icon {
  width: 42px;
  height: 42px;
  flex: none;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  border: 1px solid rgba(var(--accent-rgb), 0.55);
  border-radius: 11px;
  background: radial-gradient(circle at 32% 26%, rgba(var(--accent-rgb), 0.28), rgba(7, 22, 44, 0.4));
  box-shadow: inset 0 0 18px rgba(var(--accent-rgb), 0.16);
  color: rgb(var(--accent-rgb));
}

.kpi-title {
  font-size: 15.5px;
  letter-spacing: 0.5px;
  color: #b6d0e9;
  white-space: nowrap;
}

.kpi-value {
  position: relative;
  z-index: 1;
  display: flex;
  align-items: baseline;
  gap: 6px;
  margin-top: 12px;
}

.kpi-value b {
  font-family: "Bahnschrift", "DIN Alternate", "Segoe UI", sans-serif;
  font-size: 42px;
  line-height: 1;
  font-weight: 600;
  letter-spacing: 0.5px;
  color: #f5faff;
  text-shadow: 0 0 18px rgba(var(--accent-rgb), 0.24);
}

.kpi-value small {
  font-family: "Bahnschrift", "DIN Alternate", "Segoe UI", sans-serif;
  font-size: 16px;
  letter-spacing: 0.3px;
  color: #9db7d3;
}

.kpi-note {
  position: relative;
  z-index: 1;
  display: flex;
  align-items: center;
  gap: 8px;
  margin-top: 9px;
  font-size: 13px;
  color: #9db7d3;
  white-space: nowrap;
}

.kpi-note .ok {
  color: #b9d6ef;
}

.kpi-note .up {
  font-style: normal;
  font-weight: 600;
  color: #42e0a5;
}

.kpi-note .trend-up {
  color: #42e0a5;
  font-weight: 500;
}

.live-dot {
  width: 6px;
  height: 6px;
  border-radius: 50%;
  background: #42e0a5;
  box-shadow: 0 0 8px rgba(66, 224, 165, 0.85);
}

.warn-badge {
  display: inline-flex;
  align-items: center;
  height: 21px;
  padding: 0 8px;
  border: 1px solid rgba(246, 169, 75, 0.5);
  border-radius: 4px;
  background: rgba(246, 169, 75, 0.12);
  color: #f6b25d;
  font-size: 11.5px;
}

.kpi-chips {
  position: relative;
  z-index: 1;
  display: flex;
  align-items: center;
  gap: 8px;
  margin-top: auto;
}

.kpi-chips span {
  display: inline-flex;
  align-items: center;
  height: 26px;
  padding: 0 10px;
  border: 1px solid rgba(150, 180, 215, 0.32);
  border-radius: 4px;
  background: rgba(20, 45, 80, 0.38);
  color: #c6daee;
  font-size: 12px;
  white-space: nowrap;
}

.kpi-foot {
  position: relative;
  z-index: 1;
  margin-top: auto;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  font-size: 12px;
  color: #8ba7c4;
}

.kpi-foot .trend-up {
  color: #42e0a5;
  font-weight: 500;
}

.spark {
  width: 82px;
  height: 20px;
  flex: none;
}

.kpi-art {
  position: absolute;
  z-index: 0;
  pointer-events: none;
}

.art-globe {
  right: 6px;
  top: 26px;
  width: 104px;
  height: 104px;
  color: rgba(var(--accent-rgb), 0.5);
}

.art-db {
  right: 12px;
  top: 16px;
  width: 110px;
  height: 110px;
  color: rgba(var(--accent-rgb), 0.42);
}

.mini-bars {
  position: absolute;
  right: 18px;
  bottom: 16px;
  width: 68px;
  height: 40px;
  pointer-events: none;
}

.art-alert {
  right: 4px;
  top: 18px;
  width: 108px;
  height: 108px;
  color: rgba(var(--accent-rgb), 0.42);
  transform: rotate(8deg);
}

.kpi-ring {
  position: absolute;
  right: 10px;
  top: 50%;
  width: 88px;
  height: 88px;
  transform: translateY(-50%);
  pointer-events: none;
}

.ring-text {
  fill: #9ff2e6;
  font-family: "Bahnschrift", "DIN Alternate", "Segoe UI", sans-serif;
  font-size: 15px;
  font-weight: 600;
  letter-spacing: 0.3px;
}

/* ── 通用面板 ───────────────────────────────────────────── */
.mid-row,
.bottom-row {
  flex: none;
  display: grid;
  gap: 24px;
  min-width: 0;
}

.mid-row {
  height: 382px;
  grid-template-columns: minmax(0, 1fr) 597px;
}

.bottom-row {
  height: 272px;
  grid-template-columns: repeat(2, minmax(0, 1fr));
}

.panel {
  position: relative;
  display: flex;
  flex-direction: column;
  min-width: 0;
  min-height: 0;
  overflow: hidden;
  border: 1px solid var(--console-line);
  border-radius: 14px;
  background: linear-gradient(160deg, rgba(11, 31, 58, 0.86), rgba(6, 18, 38, 0.8));
  box-shadow:
    inset 0 1px 0 rgba(130, 190, 245, 0.1),
    0 16px 38px rgba(0, 0, 0, 0.26);
  backdrop-filter: blur(8px);
}

.panel-head {
  flex: none;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding: 16px 22px 10px;
}

.panel-head::before,
.panel-head::after {
  content: none;
  display: none;
}

.panel-title {
  display: flex;
  align-items: center;
  gap: 10px;
  margin: 0;
  font-size: 20px;
  line-height: 1.2;
  font-weight: 600;
  letter-spacing: 0.6px;
  color: #edf6ff;
  white-space: nowrap;
}

.title-icon {
  flex: none;
  color: #7ccfff;
  filter: drop-shadow(0 0 8px rgba(79, 195, 255, 0.35));
}

.more-link {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  padding: 2px 0;
  border: 0;
  background: none;
  color: #9fc4e8;
  font: inherit;
  font-size: 13px;
  letter-spacing: 0.2px;
  white-space: nowrap;
  cursor: pointer;
  transition: color 0.16s;
}

.more-link:hover {
  color: #e8f6ff;
}

.more-link .console-icon {
  color: #86adda;
}

/* ── 站点状态 ───────────────────────────────────────────── */
.station-list {
  flex: 1;
  min-height: 0;
  display: flex;
  flex-direction: column;
  margin: 0;
  padding: 0 22px;
  list-style: none;
}

.station-row {
  flex: 1;
  min-height: 0;
  display: grid;
  grid-template-columns: 10px minmax(0, 1fr) 48px 74px 72px;
  align-items: center;
  column-gap: 10px;
  border-bottom: 1px solid rgba(90, 140, 200, 0.12);
}

.station-row:last-child {
  border-bottom: 0;
}

.status-dot {
  width: 8px;
  height: 8px;
  border-radius: 50%;
  background: #35d6a4;
  box-shadow: 0 0 9px rgba(53, 214, 164, 0.9);
}

.status-dot.off {
  background: #ff6b6b;
  box-shadow: 0 0 9px rgba(255, 107, 107, 0.9);
}

.station-name {
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.station-name b {
  overflow: hidden;
  font-size: 15.5px;
  line-height: 1.1;
  font-weight: 500;
  letter-spacing: 0.3px;
  color: #e4f0fc;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.station-name span {
  overflow: hidden;
  font-size: 12px;
  line-height: 1.1;
  color: #829bb8;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.station-state {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 46px;
  height: 22px;
  border: 1px solid rgba(56, 204, 150, 0.48);
  border-radius: 4px;
  background: rgba(38, 196, 138, 0.1);
  color: #4fe0a8;
  font-size: 11.5px;
  white-space: nowrap;
}

.station-state.off {
  border-color: rgba(255, 107, 107, 0.48);
  background: rgba(255, 107, 107, 0.1);
  color: #ff8f8f;
}

.station-value {
  font-family: "Bahnschrift", "DIN Alternate", "Segoe UI", sans-serif;
  font-size: 13.5px;
  letter-spacing: 0.2px;
  color: #d3e3f3;
  text-align: right;
  white-space: nowrap;
}

.station-foot {
  flex: none;
  height: 44px;
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 0 22px;
  font-size: 13px;
  color: #9fb9d4;
}

.station-total {
  flex: 1;
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.foot-dot {
  width: 7px;
  height: 7px;
  flex: none;
  border-radius: 50%;
  background: #35d6a4;
  box-shadow: 0 0 8px rgba(53, 214, 164, 0.85);
}

.station-bar {
  flex: none;
  width: 190px;
  height: 6px;
  overflow: hidden;
  border-radius: 4px;
  background: rgba(52, 110, 180, 0.3);
}

.station-bar i {
  display: block;
  height: 100%;
  border-radius: 4px;
  background: linear-gradient(90deg, #2665b8 0%, #3ea6ea 45%, #7fe3ff 100%);
  box-shadow: 0 0 10px rgba(79, 195, 255, 0.5);
}

/* ── 最近任务 ───────────────────────────────────────────── */
.task-table {
  padding: 0 22px 8px;
}

.task-row {
  display: grid;
  grid-template-columns: minmax(0, 1fr) 122px 140px 158px;
  align-items: center;
  column-gap: 8px;
  height: 44px;
  border-bottom: 1px solid rgba(90, 140, 200, 0.1);
  font-size: 14px;
  color: #cfe1f3;
}

.task-row.task-head {
  height: 30px;
  border-bottom-color: rgba(90, 140, 200, 0.14);
  font-size: 12px;
  letter-spacing: 0.3px;
  color: #7f9bbb;
}

.task-row:last-child {
  border-bottom: 0;
}

.task-name {
  display: flex;
  align-items: center;
  gap: 10px;
  min-width: 0;
  overflow: hidden;
  letter-spacing: 0.3px;
  white-space: nowrap;
  text-overflow: ellipsis;
}

.task-icon {
  width: 24px;
  height: 24px;
  flex: none;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  border: 1px solid rgba(var(--tone-rgb), 0.42);
  border-radius: 6px;
  background: rgba(var(--tone-rgb), 0.12);
  color: rgb(var(--tone-rgb));
}

.t-blue { --tone-rgb: 84, 160, 255; }
.t-amber { --tone-rgb: 246, 169, 75; }
.t-violet { --tone-rgb: 154, 130, 255; }
.t-cyan { --tone-rgb: 66, 214, 230; }

.type-chip {
  display: inline-flex;
  align-items: center;
  height: 22px;
  padding: 0 8px;
  border: 1px solid rgba(var(--tone-rgb), 0.45);
  border-radius: 4px;
  background: rgba(var(--tone-rgb), 0.1);
  color: rgb(var(--tone-rgb));
  font-size: 11.5px;
  white-space: nowrap;
}

.task-time {
  font-family: "Bahnschrift", "DIN Alternate", "Segoe UI", sans-serif;
  font-size: 13.5px;
  letter-spacing: 0.3px;
  color: #c9dced;
  white-space: nowrap;
}

.task-status {
  display: flex;
  align-items: center;
  gap: 6px;
  min-width: 0;
  white-space: nowrap;
}

.done-chip {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  height: 22px;
  padding: 0 8px;
  border: 1px solid rgba(56, 204, 150, 0.48);
  border-radius: 4px;
  background: rgba(38, 196, 138, 0.1);
  color: #4fe0a8;
  font-size: 11.5px;
}

.run-state {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  color: #7fc9ff;
  font-size: 12px;
}

.run-state i {
  width: 6px;
  height: 6px;
  border-radius: 50%;
  background: #4fb4ff;
  box-shadow: 0 0 8px rgba(79, 180, 255, 0.9);
}

.run-progress {
  flex: none;
  width: 54px;
  height: 5px;
  overflow: hidden;
  border-radius: 3px;
  background: rgba(52, 110, 180, 0.32);
}

.run-progress i {
  display: block;
  height: 100%;
  border-radius: 3px;
  background: linear-gradient(90deg, #2f8fe0, #6fd4ff);
  box-shadow: 0 0 8px rgba(79, 195, 255, 0.55);
}

.run-percent {
  font-family: "Bahnschrift", "DIN Alternate", "Segoe UI", sans-serif;
  font-size: 10.5px;
  font-style: normal;
  color: #8fb1d2;
}

/* ── 公告通知 ───────────────────────────────────────────── */
.notice-list {
  flex: 1;
  min-height: 0;
  display: flex;
  flex-direction: column;
  margin: 0;
  padding: 0 22px 4px;
  list-style: none;
}

.notice-item {
  flex: 1;
  min-height: 0;
  display: flex;
  align-items: center;
  gap: 16px;
  border-bottom: 1px solid rgba(90, 140, 200, 0.1);
}

.notice-item:last-child {
  border-bottom: 0;
}

.notice-main {
  flex: 1;
  min-width: 0;
}

.notice-line {
  display: flex;
  align-items: center;
  gap: 8px;
  min-width: 0;
}

.notice-bullet {
  width: 6px;
  height: 6px;
  flex: none;
  border-radius: 50%;
  background: rgb(var(--tone-rgb));
  box-shadow: 0 0 8px rgba(var(--tone-rgb), 0.8);
}

.notice-line b {
  min-width: 0;
  overflow: hidden;
  font-size: 14.5px;
  line-height: 1.2;
  font-weight: 600;
  letter-spacing: 0.3px;
  color: #e6f1fc;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.notice-tag {
  flex: none;
  display: inline-flex;
  align-items: center;
  height: 19px;
  padding: 0 7px;
  border: 1px solid rgba(var(--tone-rgb), 0.45);
  border-radius: 4px;
  background: rgba(var(--tone-rgb), 0.1);
  color: rgb(var(--tone-rgb));
  font-size: 10.5px;
  white-space: nowrap;
}

.notice-item p {
  margin: 6px 0 0 14px;
  overflow: hidden;
  font-size: 12px;
  letter-spacing: 0.2px;
  color: #8fa9c4;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.notice-date {
  flex: none;
  font-family: "Bahnschrift", "DIN Alternate", "Segoe UI", sans-serif;
  font-size: 12px;
  color: #7f99b7;
  white-space: nowrap;
}
</style>

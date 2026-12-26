<script setup>
import { computed, onBeforeUnmount, onMounted, reactive, ref } from 'vue'
import { scheduleTaskApi } from '../../api/system'
import { can } from '../../auth/session'
import { confirmAction } from '../../composables/useConfirm'
import { notify, notifyError } from '../../composables/useNotice'

const tasks = ref([])
const loading = ref(false)
const editing = ref(null)
const editVisible = ref(false)
const saving = ref(false)
const editForm = reactive({
  cron: '',
  zone: 'Asia/Shanghai',
  paramsText: '{}'
})
const logsVisible = ref(false)
const logsTask = ref(null)
const logs = ref([])
const logsLoading = ref(false)
const expandedLogIds = ref([])
const logLines = reactive({})
const logLinesLoading = reactive({})

const TYPE_LABELS = {
  WEATHER_CURRENT: '实况同步',
  WEATHER_FORECAST: '预报同步',
  GRID_SOURCE: '网格下载'
}

const STATUS_META = {
  RUNNING: { label: '执行中', cls: 'is-info' },
  SUCCESS: { label: '成功', cls: '' },
  FAILED: { label: '失败', cls: 'is-danger' },
  SKIPPED: { label: '跳过', cls: 'is-off' }
}

const PARAM_HINTS = {
  WEATHER_CURRENT: '支持 locationCodes：点位编码数组或逗号分隔字符串，留空表示全部启用点位。',
  WEATHER_FORECAST: '支持 locationCodes，以及 forecastDays（1~16，覆盖默认预报天数）。',
  GRID_SOURCE:
    '支持 lookbackHours（6~720）、retentionDays（0~365）、priority、paramCodes、initHours、stepsSpec。'
}

const enabledCount = computed(() => tasks.value.filter((task) => task.enabled).length)

let refreshTimer = null

async function load() {
  loading.value = true
  try {
    const data = await scheduleTaskApi.list()
    tasks.value = Array.isArray(data) ? data : []
  } catch (err) {
    notifyError(err, '任务列表加载失败')
  } finally {
    loading.value = false
  }
}

function openEdit(task) {
  editing.value = task
  editForm.cron = task.cron || ''
  editForm.zone = task.zone || 'Asia/Shanghai'
  editForm.paramsText = JSON.stringify(task.params || {}, null, 2)
  editVisible.value = true
}

function parseParams() {
  let value
  try {
    value = JSON.parse(editForm.paramsText || '{}')
  } catch {
    throw new Error('运行参数不是合法的 JSON')
  }
  if (!value || typeof value !== 'object' || Array.isArray(value)) {
    throw new Error('运行参数必须是 JSON 对象')
  }
  return value
}

async function saveEdit() {
  if (saving.value || !editing.value) return
  let params
  try {
    params = parseParams()
  } catch (err) {
    return notify(err.message, 'error')
  }
  if (!editForm.cron.trim()) return notify('请输入 cron 表达式', 'error')
  saving.value = true
  try {
    await scheduleTaskApi.update(editing.value.key, {
      cron: editForm.cron.trim(),
      zone: editForm.zone.trim() || 'Asia/Shanghai',
      params
    })
    notify('任务配置已保存', 'success')
    editVisible.value = false
    await load()
  } catch (err) {
    notifyError(err, '保存任务配置失败')
  } finally {
    saving.value = false
  }
}

async function toggleTask(task) {
  const stopping = task.enabled
  const confirmed = await confirmAction({
    title: stopping ? '停用任务' : '启用任务',
    message: stopping
      ? `确定停用「${task.name}」吗？停用后不会再按 cron 自动执行。`
      : `确定启用「${task.name}」吗？启用后将按当前 cron 自动执行。`,
    confirmText: stopping ? '停用' : '启用',
    tone: stopping ? 'danger' : 'primary'
  })
  if (!confirmed) return
  try {
    if (stopping) await scheduleTaskApi.stop(task.key)
    else await scheduleTaskApi.start(task.key)
    notify(stopping ? '任务已停用' : '任务已启用', 'success')
    await load()
  } catch (err) {
    notifyError(err, stopping ? '停用任务失败' : '启用任务失败')
  }
}

async function runTask(task) {
  const confirmed = await confirmAction({
    title: '立即执行任务',
    message: `将立即执行一次「${task.name}」，确定继续吗？`,
    confirmText: '执行'
  })
  if (!confirmed) return
  try {
    await scheduleTaskApi.run(task.key)
    notify('任务已触发，稍后可查看执行日志', 'success')
    if (logsVisible.value && logsTask.value?.key === task.key) {
      window.setTimeout(() => loadLogs(task), 1500)
    } else {
      window.setTimeout(load, 1500)
    }
  } catch (err) {
    notifyError(err, '触发任务失败')
  }
}

async function openLogs(task) {
  logsTask.value = task
  logsVisible.value = true
  expandedLogIds.value = []
  await loadLogs(task)
}

async function loadLogs(task) {
  if (!task) return
  logsLoading.value = true
  try {
    const data = await scheduleTaskApi.logs(task.key, 100)
    logs.value = Array.isArray(data) ? data : []
  } catch (err) {
    notifyError(err, '执行日志加载失败')
  } finally {
    logsLoading.value = false
  }
}

async function toggleLogLines(log) {
  const id = log.id
  if (!id) return
  if (expandedLogIds.value.includes(id)) {
    expandedLogIds.value = expandedLogIds.value.filter((item) => item !== id)
    return
  }
  expandedLogIds.value = [...expandedLogIds.value, id]
  if (logLines[id]) return
  logLinesLoading[id] = true
  try {
    const data = await scheduleTaskApi.logLines(id)
    logLines[id] = Array.isArray(data) ? data : []
  } catch (err) {
    notifyError(err, '日志明细加载失败')
  } finally {
    logLinesLoading[id] = false
  }
}

function typeLabel(type) {
  return TYPE_LABELS[type] || type || '未知'
}

function statusMeta(status) {
  return STATUS_META[status] || { label: status || '未执行', cls: 'is-off' }
}

function triggerLabel(trigger) {
  return trigger === 'MANUAL' ? '手动' : trigger === 'SCHEDULE' ? '定时' : trigger || '—'
}

function formatTime(value) {
  if (!value) return '—'
  const date = new Date(value)
  if (Number.isNaN(date.getTime())) return String(value).replace('T', ' ').slice(0, 19)
  const pad = (n) => String(n).padStart(2, '0')
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())} ${pad(
    date.getHours()
  )}:${pad(date.getMinutes())}:${pad(date.getSeconds())}`
}

function formatCost(ms) {
  if (ms === null || ms === undefined) return '—'
  if (ms < 1000) return `${ms} ms`
  return `${(ms / 1000).toFixed(1)} s`
}

function formatLineTime(value) {
  const text = formatTime(value)
  return text === '—' ? text : text.slice(11)
}

function shortLogger(name) {
  if (!name) return ''
  const parts = String(name).split('.')
  return parts[parts.length - 1]
}

onMounted(() => {
  load()
  refreshTimer = window.setInterval(() => {
    if (!editVisible.value && !logsVisible.value) load()
  }, 15000)
})

onBeforeUnmount(() => {
  window.clearInterval(refreshTimer)
})
</script>

<template>
  <div class="mgmt-page">
    <div class="mgmt-toolbar">
      <div class="mgmt-summary">
        共 <strong>{{ tasks.length }}</strong> 个任务，已启用 <strong>{{ enabledCount }}</strong> 个
        <span v-if="loading"> · 加载中…</span>
      </div>
      <div class="mgmt-actions">
        <el-button :loading="loading" @click="load">刷新</el-button>
      </div>
    </div>

    <div class="mgmt-card">
      <div class="mgmt-table-wrap">
        <el-table :data="tasks" height="100%">
          <el-table-column label="任务名称" min-width="280">
            <template #default="{ row }">
              <div class="task-name-cell">
                <b>{{ row.name }}</b>
                <span>{{ row.description }}</span>
              </div>
            </template>
          </el-table-column>
          <el-table-column label="类型" width="120">
            <template #default="{ row }">
              <span class="mgmt-tag is-info">{{ typeLabel(row.type) }}</span>
            </template>
          </el-table-column>
          <el-table-column label="Cron" min-width="210">
            <template #default="{ row }">
              <div class="task-cron">
                <span class="mgmt-code">{{ row.cron }}</span>
                <small>{{ row.zone }}</small>
              </div>
            </template>
          </el-table-column>
          <el-table-column label="状态" width="90">
            <template #default="{ row }">
              <span class="mgmt-tag" :class="{ 'is-off': !row.enabled }">
                {{ row.enabled ? '启用' : '停用' }}
              </span>
            </template>
          </el-table-column>
          <el-table-column label="上次执行" min-width="220">
            <template #default="{ row }">
              <div class="task-last">
                <template v-if="row.lastRunAt">
                  <span class="mgmt-tag" :class="statusMeta(row.lastStatus).cls">
                    {{ statusMeta(row.lastStatus).label }}
                  </span>
                  <span>{{ formatTime(row.lastRunAt) }}</span>
                  <small v-if="row.lastMessage" :title="row.lastMessage">
                    {{ row.lastMessage }}
                  </small>
                </template>
                <span v-else class="task-muted">尚未执行</span>
              </div>
            </template>
          </el-table-column>
          <el-table-column label="下次执行" width="170">
            <template #default="{ row }">
              <span>{{ row.enabled ? formatTime(row.nextRunAt) : '—' }}</span>
            </template>
          </el-table-column>
          <el-table-column label="操作" width="300" fixed="right">
            <template #default="{ row }">
              <div class="task-actions">
                <el-button
                  v-if="can('system:task:update')"
                  link
                  type="primary"
                  size="small"
                  @click="openEdit(row)"
                >
                  编辑
                </el-button>
                <el-button
                  v-if="can('system:task:update')"
                  link
                  :type="row.enabled ? 'danger' : 'primary'"
                  size="small"
                  @click="toggleTask(row)"
                >
                  {{ row.enabled ? '停用' : '启用' }}
                </el-button>
                <el-button
                  v-if="can('system:task:run')"
                  link
                  type="primary"
                  size="small"
                  @click="runTask(row)"
                >
                  立即执行
                </el-button>
                <el-button
                  v-if="can('system:task:query')"
                  link
                  type="primary"
                  size="small"
                  @click="openLogs(row)"
                >
                  日志
                </el-button>
              </div>
            </template>
          </el-table-column>
        </el-table>
      </div>
      <div class="mgmt-footer">
        <span class="task-footer-tip">
          修改 cron 或参数后立即生效，无需重启服务。停用任务后不会自动执行，仍可手动触发。
        </span>
      </div>
    </div>

    <el-dialog
      v-model="editVisible"
      :title="editing ? `编辑任务 · ${editing.name}` : '编辑任务'"
      width="620px"
      class="mgmt-dialog"
      :lock-scroll="false"
      append-to-body
    >
      <el-form label-width="96px" @submit.prevent>
        <el-form-item label="任务标识">
          <span class="mgmt-code">{{ editing?.key }}</span>
        </el-form-item>
        <el-form-item label="Cron">
          <el-input v-model="editForm.cron" placeholder="0 0 * * * ?" maxlength="100" />
        </el-form-item>
        <el-form-item label="时区">
          <el-input v-model="editForm.zone" placeholder="Asia/Shanghai" maxlength="64" />
        </el-form-item>
        <el-form-item label="运行参数">
          <el-input
            v-model="editForm.paramsText"
            class="task-params-input"
            type="textarea"
            :rows="8"
            spellcheck="false"
          />
          <p class="mgmt-form-tip task-param-tip">
            {{ PARAM_HINTS[editing?.type] || '使用 JSON 对象填写任务运行参数。' }}
          </p>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="editVisible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="saveEdit">保存</el-button>
      </template>
    </el-dialog>

    <el-dialog
      v-model="logsVisible"
      :title="logsTask ? `执行日志 · ${logsTask.name}` : '执行日志'"
      width="820px"
      class="mgmt-dialog"
      :lock-scroll="false"
      append-to-body
    >
      <div class="task-log-head">
        <span>最近 100 条执行记录</span>
        <el-button size="small" :loading="logsLoading" @click="loadLogs(logsTask)">刷新</el-button>
      </div>
      <div v-if="logsLoading" class="mgmt-loading">正在加载执行日志…</div>
      <div v-else-if="!logs.length" class="mgmt-empty">暂无执行记录</div>
      <div v-else class="task-log-list">
        <div v-for="log in logs" :key="log.id" class="task-log-row">
          <div class="task-log-line">
            <span class="mgmt-tag" :class="statusMeta(log.status).cls">
              {{ statusMeta(log.status).label }}
            </span>
            <span class="task-log-trigger">{{ triggerLabel(log.triggerType) }}</span>
            <span>{{ formatTime(log.startedAt) }}</span>
            <span class="task-log-cost">耗时 {{ formatCost(log.costMs) }}</span>
            <button type="button" class="task-log-toggle" @click="toggleLogLines(log)">
              {{ expandedLogIds.includes(log.id) ? '收起明细' : '查看明细' }}
            </button>
          </div>
          <p v-if="log.message">{{ log.message }}</p>
          <div v-if="expandedLogIds.includes(log.id)" class="task-log-detail">
            <div v-if="logLinesLoading[log.id]" class="task-log-empty">正在加载日志明细…</div>
            <div v-else-if="!(logLines[log.id] && logLines[log.id].length)" class="task-log-empty">
              本次执行没有捕获到日志明细
            </div>
            <div v-else class="task-log-entries">
              <div
                v-for="line in logLines[log.id]"
                :key="line.id || line.lineNo"
                class="task-log-entry"
              >
                <span class="task-log-time">{{ formatLineTime(line.loggedAt) }}</span>
                <span class="task-log-level" :class="`lv-${String(line.level || '').toLowerCase()}`">
                  {{ line.level || 'LOG' }}
                </span>
                <span class="task-log-logger" :title="line.logger">{{ shortLogger(line.logger) }}</span>
                <span class="task-log-message">{{ line.message }}</span>
              </div>
            </div>
          </div>
        </div>
      </div>
    </el-dialog>
  </div>
</template>

<style scoped>
.task-name-cell {
  display: flex;
  flex-direction: column;
  gap: 3px;
  min-width: 0;
}

.task-name-cell b {
  color: #1e2a3a;
  font-weight: 500;
}

.task-name-cell span {
  overflow: hidden;
  color: #64748b;
  font-size: 12px;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.task-cron,
.task-last {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: 4px;
  min-width: 0;
}

.task-cron small {
  color: #94a3b8;
  font-size: 11px;
}

.task-last small {
  display: block;
  max-width: 100%;
  overflow: hidden;
  color: #64748b;
  font-size: 11px;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.task-muted {
  color: #94a3b8;
  font-size: 12px;
}

.task-actions {
  display: flex;
  align-items: center;
  gap: 2px;
  flex-wrap: wrap;
}

.task-footer-tip {
  color: #64748b;
  font-size: 12px;
}

.mgmt-tag.is-danger {
  border-color: rgba(220, 38, 38, 0.35);
  background: rgba(220, 38, 38, 0.08);
  color: #b91c1c;
}

.task-params-input :deep(.el-textarea__inner) {
  font-family: "Cascadia Code", Consolas, monospace;
  font-size: 12px;
  line-height: 1.6;
}

.task-param-tip {
  margin: 6px 0 0;
}

.task-log-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 10px;
  color: #64748b;
  font-size: 12px;
}

.task-log-list {
  display: flex;
  flex-direction: column;
  gap: 8px;
  max-height: 58vh;
  overflow-y: auto;
  padding-right: 4px;
}

.task-log-row {
  padding: 10px 12px;
  border: 1px solid #e2e8f0;
  border-radius: 8px;
  background: #f8fafc;
}

.task-log-line {
  display: flex;
  align-items: center;
  gap: 12px;
  flex-wrap: wrap;
  color: #334155;
  font-size: 12.5px;
}

.task-log-trigger {
  color: #2563eb;
}

.task-log-cost {
  margin-left: auto;
  color: #64748b;
}

.task-log-toggle {
  padding: 0;
  border: 0;
  background: none;
  color: #2563eb;
  font: inherit;
  font-size: 12px;
  cursor: pointer;
}

.task-log-toggle:hover {
  color: #1d4ed8;
  text-decoration: underline;
}

.task-log-row p {
  margin: 7px 0 0;
  color: #64748b;
  font-size: 12px;
  line-height: 1.6;
  word-break: break-word;
}

.task-log-detail {
  margin-top: 8px;
  padding-top: 8px;
  border-top: 1px dashed #e2e8f0;
}

.task-log-entries {
  display: flex;
  flex-direction: column;
  gap: 4px;
  max-height: 240px;
  overflow: auto;
  padding-right: 4px;
}

.task-log-entry {
  display: grid;
  grid-template-columns: 64px 44px 110px minmax(0, 1fr);
  gap: 8px;
  align-items: start;
  color: #334155;
  font-family: "Cascadia Code", Consolas, monospace;
  font-size: 11.5px;
  line-height: 1.55;
}

.task-log-time {
  color: #94a3b8;
}

.task-log-level {
  color: #64748b;
  font-size: 10.5px;
  font-weight: 600;
  text-transform: uppercase;
}

.task-log-level.lv-info {
  color: #2563eb;
}

.task-log-level.lv-debug {
  color: #64748b;
}

.task-log-level.lv-warn {
  color: #b45309;
}

.task-log-level.lv-error {
  color: #dc2626;
}

.task-log-logger {
  overflow: hidden;
  color: #64748b;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.task-log-message {
  white-space: pre-wrap;
  word-break: break-word;
}

.task-log-empty {
  padding: 4px 0;
  color: #94a3b8;
  font-size: 12px;
}
</style>

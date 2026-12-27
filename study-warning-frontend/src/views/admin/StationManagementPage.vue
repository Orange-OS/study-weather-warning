<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { stationApi } from '../../api/system'
import { searchCurrents } from '../../api/weather'
import { can } from '../../auth/session'
import { notify, notifyError } from '../../composables/useNotice'

const stations = ref([])
const latestByCode = ref(new Map())
const loading = ref(false)
const keyword = ref('')
const statusFilter = ref('')
const togglingId = ref(null)

const dialogVisible = ref(false)
const editingId = ref(null)
const saving = ref(false)
const form = reactive({
  code: '',
  name: '',
  province: '河北省',
  city: '石家庄市',
  longitude: null,
  latitude: null,
  timezone: 'Asia/Shanghai',
  enabled: true,
  sortNo: 0
})

const enabledCount = computed(() => stations.value.filter((item) => item.enabled === 1).length)

const filteredStations = computed(() => {
  const kw = keyword.value.trim().toLowerCase()
  return stations.value.filter((item) => {
    if (statusFilter.value === 'enabled' && item.enabled !== 1) return false
    if (statusFilter.value === 'disabled' && item.enabled === 1) return false
    if (!kw) return true
    return `${item.name || ''} ${item.code || ''} ${item.city || ''}`.toLowerCase().includes(kw)
  })
})

async function load() {
  loading.value = true
  try {
    const [stationResult, currentResult] = await Promise.allSettled([
      stationApi.list(),
      searchCurrents({ limit: 2000 })
    ])
    if (stationResult.status === 'fulfilled') {
      stations.value = Array.isArray(stationResult.value) ? stationResult.value : []
    } else {
      notifyError(stationResult.reason, '站点列表加载失败')
    }
    latestByCode.value =
      currentResult.status === 'fulfilled'
        ? buildLatestMap(currentResult.value)
        : new Map()
  } finally {
    loading.value = false
  }
}

function buildLatestMap(rows) {
  const map = new Map()
  for (const row of rows || []) {
    if (!row?.locationCode || map.has(row.locationCode)) continue
    map.set(row.locationCode, row)
  }
  return map
}

function latestFor(row) {
  return latestByCode.value.get(row.code)
}

function formatTime(value) {
  if (!value) return '—'
  return String(value).replace('T', ' ').slice(0, 16)
}

function formatCoord(value) {
  if (value === null || value === undefined || value === '') return '—'
  const number = Number(value)
  return Number.isNaN(number) ? String(value) : number.toFixed(4)
}

function formatTemp(value) {
  if (value === null || value === undefined || value === '') return '—'
  const number = Number(value)
  return Number.isNaN(number) ? String(value) : `${number.toFixed(1)} ℃`
}

function resetForm() {
  form.code = ''
  form.name = ''
  form.province = '河北省'
  form.city = '石家庄市'
  form.longitude = null
  form.latitude = null
  form.timezone = 'Asia/Shanghai'
  form.enabled = true
  form.sortNo = 0
}

function openCreate() {
  editingId.value = null
  resetForm()
  dialogVisible.value = true
}

function openEdit(row) {
  editingId.value = row.id
  form.code = row.code || ''
  form.name = row.name || ''
  form.province = row.province || ''
  form.city = row.city || ''
  form.longitude = row.longitude === null || row.longitude === undefined ? null : Number(row.longitude)
  form.latitude = row.latitude === null || row.latitude === undefined ? null : Number(row.latitude)
  form.timezone = row.timezone || 'Asia/Shanghai'
  form.enabled = row.enabled === 1
  form.sortNo = row.sortNo ?? 0
  dialogVisible.value = true
}

async function saveStation() {
  if (saving.value) return
  if (!/^[A-Za-z0-9_-]{1,32}$/.test(form.code.trim())) {
    return notify('点位编码只能包含字母、数字、下划线或短横线，且不超过 32 位', 'error')
  }
  if (!form.name.trim()) return notify('请输入站点名称', 'error')
  if (form.longitude === null || form.longitude === undefined) {
    return notify('请输入经度', 'error')
  }
  if (form.latitude === null || form.latitude === undefined) {
    return notify('请输入纬度', 'error')
  }
  const payload = {
    code: form.code.trim(),
    name: form.name.trim(),
    province: form.province.trim() || null,
    city: form.city.trim() || null,
    longitude: Number(form.longitude),
    latitude: Number(form.latitude),
    timezone: form.timezone.trim() || 'Asia/Shanghai',
    enabled: form.enabled ? 1 : 0,
    sortNo: Number(form.sortNo) || 0
  }
  saving.value = true
  try {
    if (editingId.value) {
      await stationApi.update(editingId.value, payload)
      notify('站点已保存', 'success')
    } else {
      await stationApi.create(payload)
      notify('站点已创建', 'success')
    }
    dialogVisible.value = false
    await load()
  } catch (err) {
    notifyError(err, '保存站点失败')
  } finally {
    saving.value = false
  }
}

async function toggleEnabled(row, value) {
  if (togglingId.value) return
  const target = value ? 1 : 0
  togglingId.value = row.id
  try {
    await stationApi.setEnabled(row.id, target)
    notify(target === 1 ? '站点已启用' : '站点已停用', 'success')
    await load()
  } catch (err) {
    notifyError(err, '切换站点状态失败')
    await load()
  } finally {
    togglingId.value = null
  }
}

onMounted(load)
</script>

<template>
  <div class="mgmt-page">
    <div class="mgmt-toolbar station-toolbar">
      <div class="mgmt-summary">
        共 <strong>{{ stations.length }}</strong> 个站点 · 启用 <strong>{{ enabledCount }}</strong> 个
        <span v-if="loading"> · 加载中…</span>
      </div>
      <div class="station-filters">
        <el-input
          v-model="keyword"
          clearable
          placeholder="站点名称 / 编码"
          class="station-search"
        />
        <el-select
          v-model="statusFilter"
          clearable
          placeholder="全部状态"
          class="station-status-select"
        >
          <el-option label="启用" value="enabled" />
          <el-option label="停用" value="disabled" />
        </el-select>
        <el-button
          v-if="can('weather:station:create')"
          type="primary"
          @click="openCreate"
        >
          新增站点
        </el-button>
      </div>
    </div>

    <div class="mgmt-card">
      <div class="mgmt-table-wrap">
        <el-table :data="filteredStations" height="100%" class="station-table">
          <el-table-column label="站点名称" min-width="180" align="center">
            <template #default="{ row }">
              <div class="station-name">
                <b>{{ row.name }}</b>
                <span>{{ row.code }}</span>
              </div>
            </template>
          </el-table-column>
          <el-table-column label="所属区域" min-width="150" align="center">
            <template #default="{ row }">
              <span>{{ [row.province, row.city].filter(Boolean).join(' / ') || '—' }}</span>
            </template>
          </el-table-column>
          <el-table-column label="经度" min-width="110" align="center">
            <template #default="{ row }">
              <span class="station-code">{{ formatCoord(row.longitude) }}</span>
            </template>
          </el-table-column>
          <el-table-column label="纬度" min-width="110" align="center">
            <template #default="{ row }">
              <span class="station-code">{{ formatCoord(row.latitude) }}</span>
            </template>
          </el-table-column>
          <el-table-column label="最新观测时间" min-width="160" align="center">
            <template #default="{ row }">
              <span class="station-time">{{ formatTime(latestFor(row)?.dataTime) }}</span>
            </template>
          </el-table-column>
          <el-table-column label="最新气温" min-width="100" align="center">
            <template #default="{ row }">{{ formatTemp(latestFor(row)?.temperature) }}</template>
          </el-table-column>
          <el-table-column label="时区" min-width="120" align="center">
            <template #default="{ row }">{{ row.timezone || '—' }}</template>
          </el-table-column>
          <el-table-column prop="sortNo" label="排序" width="80" align="center" />
          <el-table-column label="启用状态" width="100" align="center">
            <template #default="{ row }">
              <el-switch
                :model-value="row.enabled === 1"
                :disabled="!can('weather:station:update') || togglingId === row.id"
                @change="(value) => toggleEnabled(row, value)"
              />
            </template>
          </el-table-column>
          <el-table-column label="操作" width="110" align="center" fixed="right">
            <template #default="{ row }">
              <el-button
                v-if="can('weather:station:update')"
                link
                type="primary"
                size="small"
                @click="openEdit(row)"
              >
                编辑
              </el-button>
              <span v-else class="station-muted">—</span>
            </template>
          </el-table-column>
        </el-table>
      </div>
      <div class="mgmt-footer">
        <span>
          当前筛选 <strong>{{ filteredStations.length }}</strong> 个站点
        </span>
        <span class="station-footer-tip">站点启停后，下一轮实况与预报抓取立即生效。</span>
      </div>
    </div>

    <el-dialog
      v-model="dialogVisible"
      :title="editingId ? '编辑站点' : '新增站点'"
      width="620px"
      class="mgmt-dialog"
      :lock-scroll="false"
      append-to-body
    >
      <el-form class="station-form" label-position="top" @submit.prevent>
        <div class="station-form-grid">
          <el-form-item label="站点编码">
            <el-input v-model="form.code" :disabled="Boolean(editingId)" maxlength="32" />
          </el-form-item>
          <el-form-item label="站点名称">
            <el-input v-model="form.name" maxlength="64" />
          </el-form-item>
          <el-form-item label="省份">
            <el-input v-model="form.province" maxlength="32" />
          </el-form-item>
          <el-form-item label="城市">
            <el-input v-model="form.city" maxlength="32" />
          </el-form-item>
          <el-form-item label="经度">
            <el-input-number
              v-model="form.longitude"
              :precision="6"
              :min="-180"
              :max="180"
              :controls="false"
              style="width: 100%"
            />
          </el-form-item>
          <el-form-item label="纬度">
            <el-input-number
              v-model="form.latitude"
              :precision="6"
              :min="-90"
              :max="90"
              :controls="false"
              style="width: 100%"
            />
          </el-form-item>
          <el-form-item label="时区">
            <el-input v-model="form.timezone" maxlength="64" />
          </el-form-item>
          <el-form-item label="排序号">
            <el-input-number
              v-model="form.sortNo"
              :precision="0"
              :min="0"
              :step="1"
              style="width: 100%"
            />
          </el-form-item>
          <el-form-item label="启用状态" class="station-form-wide">
            <el-switch v-model="form.enabled" />
          </el-form-item>
        </div>
      </el-form>
      <template #footer>
        <el-button @click="dialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="saveStation">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.station-toolbar {
  flex-wrap: wrap;
  gap: 10px;
}

.station-filters {
  display: flex;
  align-items: center;
  gap: 10px;
  margin-left: auto;
  flex-wrap: wrap;
}

.station-search {
  width: 210px;
}

.station-status-select {
  width: 130px;
}

.station-name {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 2px;
  min-width: 0;
}

.station-name b {
  color: #1e2a3a;
  font-weight: 500;
}

.station-name span,
.station-code {
  color: #94a3b8;
  font-family: "Cascadia Code", Consolas, monospace;
  font-size: 11px;
}

.station-time {
  color: #475569;
  font-family: "Bahnschrift", "DIN Alternate", "Segoe UI", sans-serif;
  letter-spacing: 0.2px;
}

.station-muted {
  color: #94a3b8;
}

.station-footer-tip {
  color: #64748b;
  font-size: 12px;
}

.station-form-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 0 18px;
}

.station-form-wide {
  grid-column: 1 / -1;
}

.station-form :deep(.el-form-item__label) {
  font-size: 13px;
  color: #475569;
}

.station-table :deep(.el-table__header th) {
  font-weight: 500;
}
</style>

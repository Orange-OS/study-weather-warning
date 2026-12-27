<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { degToDir, loadLocations, searchCurrents } from '../../api/weather'
import { notifyError } from '../../composables/useNotice'

const locations = ref([])
const rows = ref([])
const loading = ref(false)

function todayText() {
  const d = new Date()
  const pad = (n) => String(n).padStart(2, '0')
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}`
}

const filters = reactive({
  locationCode: '',
  date: todayText()
})

const latestTime = computed(() => {
  if (!rows.value.length) return ''
  return String(rows.value[0].dataTime || '').replace('T', ' ').slice(0, 19)
})

const summaryText = computed(() => {
  const parts = [`共 ${rows.value.length} 条实况`]
  if (latestTime.value) parts.push(`最新 ${latestTime.value}`)
  return parts.join(' · ')
})

async function loadStationOptions() {
  try {
    locations.value = await loadLocations()
  } catch (err) {
    notifyError(err, '点位列表加载失败')
  }
}

async function query() {
  loading.value = true
  try {
    const startTime = filters.date ? `${filters.date}T00:00:00` : undefined
    const endTime = filters.date ? `${filters.date}T23:59:59` : undefined
    rows.value = await searchCurrents({
      locationCode: filters.locationCode,
      startTime,
      endTime,
      limit: 2000
    })
  } catch (err) {
    notifyError(err, '实况数据查询失败')
  } finally {
    loading.value = false
  }
}

function resetFilters() {
  filters.locationCode = ''
  filters.date = todayText()
  query()
}

function formatTime(value) {
  if (!value) return '—'
  return String(value).replace('T', ' ').slice(0, 16)
}

function formatNumber(value, digits = 1, unit = '') {
  if (value === null || value === undefined || value === '' || Number.isNaN(Number(value))) {
    return '--'
  }
  return `${Number(value).toFixed(digits)}${unit}`
}

function formatHumidity(value) {
  if (value === null || value === undefined || value === '' || Number.isNaN(Number(value))) {
    return '--'
  }
  return `${Math.round(Number(value))}%`
}

function formatWindDir(value) {
  if (value === null || value === undefined || value === '') return '--'
  if (Number.isNaN(Number(value))) return String(value)
  return `${degToDir(value)} ${Math.round(Number(value))}°`
}

onMounted(async () => {
  await loadStationOptions()
  await query()
})
</script>

<template>
  <div class="mgmt-page">
    <div class="mgmt-toolbar data-toolbar">
      <div class="mgmt-summary">
        {{ summaryText }}
        <span v-if="loading"> · 查询中…</span>
      </div>
      <div class="data-filters">
        <el-select
          v-model="filters.locationCode"
          clearable
          filterable
          placeholder="全部点位"
          class="data-station-select"
          @change="query"
        >
          <el-option
            v-for="item in locations"
            :key="item.code"
            :label="`${item.name}（${item.code}）`"
            :value="item.code"
          />
        </el-select>
        <el-date-picker
          v-model="filters.date"
          type="date"
          value-format="YYYY-MM-DD"
          placeholder="全天"
          clearable
          class="data-date-picker"
          @change="query"
        />
        <el-button :loading="loading" @click="query">查询</el-button>
        <el-button @click="resetFilters">重置</el-button>
      </div>
    </div>

    <div class="mgmt-card">
      <div class="mgmt-table-wrap">
        <el-table :data="rows" height="100%" class="current-table">
          <el-table-column label="观测时间" min-width="150" align="center">
            <template #default="{ row }">
              <span class="data-time">{{ formatTime(row.dataTime) }}</span>
            </template>
          </el-table-column>
          <el-table-column label="点位" min-width="220" align="center">
            <template #default="{ row }">
              <div class="data-station">
                <b>{{ row.locationName }}</b>
                <span>{{ row.locationCode }}</span>
              </div>
            </template>
          </el-table-column>
          <el-table-column label="气温" min-width="100" align="center">
            <template #default="{ row }">{{ formatNumber(row.temperature, 1, ' ℃') }}</template>
          </el-table-column>
          <el-table-column label="体感温度" min-width="110" align="center">
            <template #default="{ row }">{{ formatNumber(row.apparentTemp, 1, ' ℃') }}</template>
          </el-table-column>
          <el-table-column label="湿度" min-width="90" align="center">
            <template #default="{ row }">{{ formatHumidity(row.humidity) }}</template>
          </el-table-column>
          <el-table-column label="降水" min-width="100" align="center">
            <template #default="{ row }">{{ formatNumber(row.precipitation, 1, ' mm') }}</template>
          </el-table-column>
          <el-table-column label="天气现象" min-width="110" align="center">
            <template #default="{ row }">{{ row.weatherText || '—' }}</template>
          </el-table-column>
          <el-table-column label="风速" min-width="120" align="center">
            <template #default="{ row }">{{ formatNumber(row.windSpeed, 1, ' km/h') }}</template>
          </el-table-column>
          <el-table-column label="风向" min-width="120" align="center">
            <template #default="{ row }">{{ formatWindDir(row.windDir) }}</template>
          </el-table-column>
          <el-table-column label="气压" min-width="120" align="center">
            <template #default="{ row }">{{ formatNumber(row.pressure, 1, ' hPa') }}</template>
          </el-table-column>
        </el-table>
      </div>
      <div class="mgmt-footer">
        <span class="data-footer-tip">单次最多返回 2000 条记录，可按点位和日期筛选查询。</span>
      </div>
    </div>
  </div>
</template>

<style scoped>
.data-toolbar {
  flex-wrap: wrap;
  gap: 10px;
}

.data-filters {
  display: flex;
  align-items: center;
  gap: 10px;
  margin-left: auto;
  flex-wrap: wrap;
}

.data-station-select {
  width: 210px;
}

.data-date-picker {
  width: 160px !important;
}

.data-time {
  color: #475569;
  font-family: "Bahnschrift", "DIN Alternate", "Segoe UI", sans-serif;
  letter-spacing: 0.2px;
}

.data-station {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 2px;
  min-width: 0;
  text-align: center;
}

.data-station b {
  color: #1e2a3a;
  font-weight: 500;
}

.data-station span {
  color: #94a3b8;
  font-family: "Cascadia Code", Consolas, monospace;
  font-size: 11px;
}

.data-footer-tip {
  color: #64748b;
  font-size: 12px;
}

.current-table :deep(.el-table__header th) {
  font-weight: 500;
}
</style>

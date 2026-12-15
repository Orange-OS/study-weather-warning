<script setup>
import { computed, nextTick, onMounted, ref, watch } from 'vue'

const props = defineProps({
  series: { type: Array, required: true },
  /** 全部可选档位（ISO 字符串，倒序） */
  times: { type: Array, default: () => [] },
  /** 当前选中档位（实况） */
  selectedTime: { type: String, default: '' },
  meta: { type: Object, required: true },
  /** 七日预报（预报档位时间轴的档位） */
  forecast: { type: Array, default: () => [] },
  /** 选中的预报日（MM-DD） */
  selectedDay: { type: String, default: '' },
  /** 格点场次（ISO 字符串，倒序），用于在实况轴上标出最近一场色斑的时次 */
  gridTimes: { type: Array, default: () => [] },
  /** 当前展示模式：observed = 实况档位，forecast = 预报档位（与色斑开关联动） */
  mode: { type: String, default: 'observed' }
})

const emit = defineEmits(['select', 'select-day', 'update:mode'])

/** 实况轴：最近 24 档（约 6 小时），超出可视宽度时横向滚动 */
const items = computed(() => props.series.slice(-24))

/** 预报轴：逐日 7 档 */
const days = computed(() => props.forecast || [])

const liveScroller = ref(null)
const fcScroller = ref(null)

/** 实况选中档的 HH:mm，用于高亮 */
const activeTm = computed(() => {
  const t = props.selectedTime || props.times?.[0] || ''
  return t ? String(t).slice(11, 16) : ''
})

/** 选中的预报日（默认第一天） */
const activeDay = computed(() => props.selectedDay || days.value[0]?.date || '')

const activeDayInfo = computed(() => days.value.find((d) => d.date === activeDay.value) || null)

const dayLabel = computed(() => {
  const d = activeDayInfo.value
  if (!d) return '--'
  return `${d.week} ${d.date}`
})

/** 最新一场格点时间，形如 15:00 —— 实况轴上给它打一个「色斑场次」锚点 */
const latestGridTime = computed(() => {
  const t = props.gridTimes?.[0]
  if (!t) return ''
  const s = String(t)
  return s.length >= 16 ? s.slice(11, 16) : ''
})

/** 最新实况档（HH:mm）：网格滞差以它为准，和「当前画面上的最新数据」比较 */
const newestTm = computed(() => {
  const t = props.times?.[0] || ''
  return t ? String(t).slice(11, 16) : ''
})

/** 最新格点场次与最新实况档的时间差（分钟），负值表示网格落后 */
const gridLag = computed(() => {
  const t = props.gridTimes?.[0]
  if (!t || !newestTm.value) return null
  const g = String(t).slice(11, 16)
  const toMin = (hm) => {
    const [h, m] = hm.split(':').map(Number)
    return h * 60 + m
  }
  return toMin(g) - toMin(newestTm.value)
})

const gridLagText = computed(() => {
  const v = gridLag.value
  if (v === null) return '—'
  if (v === 0) return '同档'
  return v > 0 ? `领先实况 ${v} 分钟` : `落后实况 ${-v} 分钟`
})

/** 时间轴的 tm 只有 HH:mm，需要回查到完整的 ISO 档位 */
function isoOf(tm) {
  return (props.times || []).find((t) => String(t).slice(11, 16) === tm) || null
}

function pick(item) {
  const iso = isoOf(item.tm)
  if (iso && iso !== props.selectedTime) emit('select', iso)
}

function pickDay(day) {
  if (day.date !== activeDay.value) emit('select-day', day.date)
}

function switchMode(m) {
  if (props.mode === m) return
  emit('update:mode', m)
}

/** 滚到最右，让最新档默认可见 */
function scrollToLatest() {
  ;[liveScroller.value, fcScroller.value].forEach((el) => {
    if (el) el.scrollLeft = el.scrollWidth
  })
}

onMounted(() => nextTick(scrollToLatest))

// 档位变化（换时间/刷新）后重新贴右
watch(() => props.series.length, () => nextTick(scrollToLatest))
watch(() => props.forecast.length, () => nextTick(scrollToLatest))
</script>

<template>
  <div class="panel">
    <!-- 模式切换标签 -->
    <div class="tl-mode-bar">
      <button
        class="tl-mode-btn"
        :class="{ active: mode === 'observed' }"
        @click="switchMode('observed')"
      >实况</button>
      <button
        class="tl-mode-btn"
        :class="{ active: mode === 'forecast' }"
        @click="switchMode('forecast')"
      >预报</button>
    </div>

    <!-- 实况档位时间轴 -->
    <div v-show="mode === 'observed'" class="timeline">
      <div class="tl-label">
        实况档位<b>{{ activeTm || '--:--' }}</b>
      </div>

      <div ref="liveScroller" class="tl-items">
        <div class="tl-track">
          <div
            v-for="(s, i) in items"
            :key="s.tm"
            class="tl clickable"
            :class="{
              now: s.tm === activeTm,
              latest: i === items.length - 1,
              'grid-anchor': s.tm === latestGridTime
            }"
            :title="`查看 ${s.tm} 档实况`"
            @click="pick(s)"
          >
            <span class="b"></span>
            <span class="tm num">{{ s.tm }}</span>
            <span class="vv num">{{ s.avg.toFixed(2) }}</span>
          </div>
        </div>
      </div>

      <div class="tl-next">
        下一轮采集<b>{{ meta.nextRun }}</b><br />间隔 15 分钟
      </div>
    </div>

    <!-- 预报档位时间轴 -->
    <div v-show="mode === 'forecast'" class="timeline">
      <div class="tl-label">
        预报档位<b>{{ dayLabel }}</b>
      </div>

      <div ref="fcScroller" class="tl-items is-fc">
        <div class="tl-track">
          <div
            v-for="(d, i) in days"
            :key="d.date"
            class="tl tl-fc clickable"
            :class="{ now: d.date === activeDay, first: i === 0 }"
            :title="`预报 ${d.date}：${d.hi.toFixed(1)}° / ${d.lo.toFixed(1)}°`"
            @click="pickDay(d)"
          >
            <span class="b"></span>
            <span class="tm">{{ d.week }}<i>{{ d.date }}</i></span>
            <span class="vv num"><b class="hi">{{ d.hi.toFixed(1) }}</b> / <b class="lo">{{ d.lo.toFixed(1) }}</b></span>
          </div>
          <div v-if="!days.length" class="tl-empty">暂无预报档位</div>
        </div>
      </div>

      <div class="tl-next">
        该日预报<b>{{ activeDayInfo ? `${activeDayInfo.hi.toFixed(1)}° / ${activeDayInfo.lo.toFixed(1)}°` : '—' }}</b>
        <br />色斑场次 {{ latestGridTime || '—' }} · {{ gridLagText }}
      </div>
    </div>
  </div>
</template>
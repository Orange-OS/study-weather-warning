<script setup>
import { computed, nextTick, onMounted, ref, watch } from 'vue'
import { bjHourLabel } from '../utils/format'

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
  /** 当前展示模式：observed = 实况档位，forecast = 预报档位 */
  mode: { type: String, default: 'observed' },
  /** 选中的网格文件（含 steps）：有值时预报轴改成网格时效，否则退回 7 天逐日 */
  grid: { type: Object, default: null },
  /** 选中的网格时效（小时） */
  gridStep: { type: Number, default: null }
})

const emit = defineEmits(['select', 'select-day', 'update:mode', 'select-step'])

/**
 * 实况轴：最近 24 个整点档（≈最近 24 小时），按时间升序从左到右排；
 * 超出可视宽度时横向滚动；跨天处插入日期分隔标签（不占档位，圆点仍对齐时刻）。
 * 优先用 times 里的完整时间戳（能区分不同日期），接口不可用时回退 mock 的 series。
 */
const items = computed(() => {
  const raw = (props.times || []).filter(Boolean)
  if (raw.length) {
    const recent = [...raw].sort().slice(-24)
    return recent.map((iso, i) => {
      const date = String(iso).slice(0, 10)
      const prevDate = i ? String(recent[i - 1]).slice(0, 10) : ''
      return {
        key: iso,
        iso,
        date,
        tm: String(iso).slice(11, 16),
        isDayStart: i > 0 && date !== prevDate
      }
    })
  }
  return (props.series || []).slice(-24).map((s) => ({
    key: s.tm,
    iso: '',
    date: '',
    tm: s.tm,
    isDayStart: false
  }))
})

/** 预报轴：逐日 7 档 */
const days = computed(() => props.forecast || [])

/** 网格时效档位（选中网格文件后才有） */
const gridSteps = computed(() => props.grid?.steps || [])

const gridActive = computed(() => props.gridStep ?? gridSteps.value[0]?.step ?? null)

/**
 * 网格时效档位：轴上只放时刻（HH:mm），圆点与时刻严格居中对应。
 * 日期不放在轴上——带日期的档位会把自己的时刻挤宽、导致圆点对不齐，
 * 完整日期时间放在 title 里，起报日期由左侧标签给出。
 */
const gridCells = computed(() =>
  gridSteps.value.map((s, i) => {
    const [date, time] = bjHourLabel(s.validTime).split(' ')
    const prevDate = i === 0 ? '' : bjHourLabel(gridSteps.value[i - 1].validTime).split(' ')[0]
    // 跨天处插一个日期分隔标签：不占档位宽度，圆点仍然严格对齐时刻
    return { ...s, date: date || '--', time: time || '--', isDayStart: i > 0 && date !== prevDate }
  })
)

const liveScroller = ref(null)
const fcScroller = ref(null)

/** 实况选中档的完整时间戳（优先）与 HH:mm（回退），用于高亮 */
const activeIso = computed(() => props.selectedTime || props.times?.[0] || '')

const activeTm = computed(() => {
  const t = props.selectedTime || props.times?.[0] || ''
  return t ? String(t).slice(11, 16) : ''
})

function isActive(it) {
  return it.iso ? it.iso === activeIso.value : it.tm === activeTm.value
}

/** 选中的预报日（默认第一天） */
const activeDay = computed(() => props.selectedDay || days.value[0]?.date || '')

const activeDayInfo = computed(() => days.value.find((d) => d.date === activeDay.value) || null)

const dayLabel = computed(() => {
  const d = activeDayInfo.value
  if (!d) return '--'
  return `${d.week} ${d.date}`
})

/** 时间轴的 tm 只有 HH:mm，需要回查到完整的 ISO 档位 */
function isoOf(tm) {
  return (props.times || []).find((t) => String(t).slice(11, 16) === tm) || null
}

function pick(item) {
  if (item.iso) {
    if (item.iso !== props.selectedTime) emit('select', item.iso)
    return
  }
  const iso = isoOf(item.tm)
  if (iso && iso !== props.selectedTime) emit('select', iso)
}

/** 实况轴滚轮：把竖向滚轮转成横向滚动（鼠标没有横向滚轮也能翻） */
function onLiveWheel(e) {
  const el = liveScroller.value
  if (!el || el.scrollWidth <= el.clientWidth) return
  const delta = Math.abs(e.deltaX) > Math.abs(e.deltaY) ? e.deltaX : e.deltaY
  if (!delta) return
  el.scrollLeft += delta
  e.preventDefault()
}

function pickDay(day) {
  if (day.date !== activeDay.value) emit('select-day', day.date)
}

/** 选中网格文件里的某个预报时效 */
function pickStep(stepInfo) {
  if (stepInfo.step !== gridActive.value) emit('select-step', stepInfo.step)
}

/** 滚到最右，让最新档默认可见 */
function scrollToLatest() {
  ;[liveScroller.value, fcScroller.value].forEach((el) => {
    if (el) el.scrollLeft = el.scrollWidth
  })
}

onMounted(() => nextTick(scrollToLatest))

// 档位变化（换时间/刷新）后重新贴右
watch(() => items.value.length, () => nextTick(scrollToLatest))
watch(() => props.forecast.length, () => nextTick(scrollToLatest))
</script>

<template>
  <div class="panel">
    <!-- 实况档位时间轴：显示哪一条由地图右侧的「实况 / 预报」按钮决定 -->
    <div v-show="mode === 'observed'" class="timeline">
      <div class="tl-label">
        实况档位<b>{{ activeTm || '--:--' }}</b>
      </div>

      <div ref="liveScroller" class="tl-items" @wheel="onLiveWheel">
        <div class="tl-track">
          <template v-for="(s, i) in items" :key="s.key">
            <div v-if="s.isDayStart" class="tl-day obs" :title="`跨天 · ${s.date}`">
              {{ s.date.slice(5) }}
            </div>
            <div
              class="tl clickable"
              :class="{
                now: isActive(s),
                latest: i === items.length - 1
              }"
              :title="s.iso ? `查看 ${s.date} ${s.tm} 档实况` : `查看 ${s.tm} 档实况`"
              @click="pick(s)"
            >
              <span class="b"></span>
              <span class="tm num">{{ s.tm }}</span>
            </div>
          </template>
          <div v-if="!items.length" class="tl-empty">暂无实况档位</div>
        </div>
      </div>

    </div>

    <!-- 预报档位时间轴：选了网格文件就按文件里的时效排，否则退回 7 天逐日 -->
    <div v-show="mode === 'forecast'" class="timeline">
      <div class="tl-label">
        预报档位<b>{{ gridSteps.length ? (grid.initLabel || '--') : dayLabel }}</b>
      </div>

      <div ref="fcScroller" class="tl-items is-fc" :class="{ 'is-grid': gridSteps.length }">
        <div class="tl-track">
          <template v-if="gridSteps.length">
            <template v-for="s in gridCells" :key="s.step">
              <div v-if="s.isDayStart" class="tl-day">{{ s.date }}</div>
              <div
                class="tl tl-fc tl-grid clickable"
                :class="{ now: s.step === gridActive }"
                :title="`时效 +${s.step}h · ${s.date} ${s.time}（北京时间）`"
                @click="pickStep(s)"
              >
                <span class="b"></span>
                <span class="tm num">{{ s.time }}</span>
              </div>
            </template>
          </template>
          <template v-else>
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
            </div>
            <div v-if="!days.length" class="tl-empty">暂无预报档位</div>
          </template>
        </div>
      </div>

    </div>
  </div>
</template>

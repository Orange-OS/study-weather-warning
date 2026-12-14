<script setup>
import { computed, nextTick, onMounted, ref, watch } from 'vue'

const props = defineProps({
  series: { type: Array, required: true },
  /** 全部可选档位（ISO 字符串，倒序） */
  times: { type: Array, default: () => [] },
  /** 当前选中档位 */
  selectedTime: { type: String, default: '' },
  meta: { type: Object, required: true }
})

const emit = defineEmits(['select'])

/** 展示最近 24 档（约 6 小时），超出可视宽度时横向滚动 */
const items = computed(() => props.series.slice(-24))

const scroller = ref(null)

/** 选中档的 HH:mm，用于高亮 */
const activeTm = computed(() => {
  const t = props.selectedTime || props.times?.[0] || ''
  return t ? String(t).slice(11, 16) : ''
})

/** 时间轴的 tm 只有 HH:mm，需要回查到完整的 ISO 档位 */
function isoOf(tm) {
  return (props.times || []).find((t) => String(t).slice(11, 16) === tm) || null
}

function pick(item) {
  const iso = isoOf(item.tm)
  if (iso && iso !== props.selectedTime) emit('select', iso)
}

/** 滚到最右，让最新档默认可见 */
function scrollToLatest() {
  const el = scroller.value
  if (el) el.scrollLeft = el.scrollWidth
}

onMounted(() => nextTick(scrollToLatest))

// 档位变化（换时间/刷新）后重新贴右
watch(() => props.series.length, () => nextTick(scrollToLatest))
</script>

<template>
  <div class="panel">
    <div class="timeline">
      <div class="tl-label">
        采集档位<b>{{ activeTm || '--:--' }}</b>
      </div>

      <div ref="scroller" class="tl-items">
        <div class="tl-track">
          <div
            v-for="(s, i) in items"
            :key="s.tm"
            class="tl clickable"
            :class="{ now: s.tm === activeTm, latest: i === items.length - 1 }"
            :title="`查看 ${s.tm} 档`"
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
  </div>
</template>

<script setup>
import { computed } from 'vue'
import { mean, minus } from '../utils/format'

const props = defineProps({
  stations: { type: Array, required: true },
  meta: { type: Object, required: true },
  /** 当前查看档位的 HH:mm（跟随时间轴/下拉选择） */
  timeLabel: { type: String, default: '' }
})

const avgTemp = computed(() => mean(props.stations, 't'))
const avgFeel = computed(() => mean(props.stations, 'at'))

const minTemp = computed(() => Math.min(...props.stations.map((s) => s.t)))
const maxTemp = computed(() => Math.max(...props.stations.map((s) => s.t)))

const minNames = computed(() =>
  props.stations.filter((s) => s.t === minTemp.value).map((s) => s.name).join(' / ')
)
const maxNames = computed(() =>
  props.stations.filter((s) => s.t === maxTemp.value).map((s) => s.name).join(' / ')
)
</script>

<template>
  <div class="panel">
    <div class="ph">
      <span class="bar"></span>
      <h3>全市实况</h3>
      <span class="sub">CURRENT</span>
      <span class="tail">{{ timeLabel || meta.updatedAt?.slice(11, 16) || '--:--' }} 观测</span>
    </div>
    <div class="kpis">
      <div class="kpi cool">
        <div class="lab">平均气温</div>
        <div class="val num">{{ minus(avgTemp) }}<i>℃</i></div>
        <div class="hint">{{ stations.length }} 站均值</div>
      </div>
      <div class="kpi cold">
        <div class="lab">最低气温</div>
        <div class="val num">{{ minus(minTemp) }}<i>℃</i></div>
        <div class="hint">{{ minNames }}</div>
      </div>
      <div class="kpi warm">
        <div class="lab">最高气温</div>
        <div class="val num">{{ minus(maxTemp) }}<i>℃</i></div>
        <div class="hint">{{ maxNames }}</div>
      </div>
      <div class="kpi">
        <div class="lab">平均体感</div>
        <div class="val num">{{ minus(avgFeel) }}<i>℃</i></div>
        <div class="hint">风寒效应明显</div>
      </div>
    </div>
  </div>
</template>

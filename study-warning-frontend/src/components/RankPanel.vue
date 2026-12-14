<script setup>
import { computed } from 'vue'
import { signed } from '../utils/format'

const props = defineProps({
  stations: { type: Array, required: true }
})

const hot = computed(() => [...props.stations].sort((a, b) => b.t - a.t).slice(0, 5))
const cold = computed(() => [...props.stations].sort((a, b) => a.t - b.t).slice(0, 5))
</script>

<template>
  <div class="panel">
    <div class="ph">
      <span class="bar"></span>
      <h3>气温排行</h3>
      <span class="sub">RANKING</span>
      <span class="tail">{{ stations.length }} 站</span>
    </div>
    <div class="rank">
      <div class="rk hot">
        <div class="ttl">偏高 TOP5</div>
        <div v-for="(s, i) in hot" :key="s.code" class="it">
          <span class="n">{{ i + 1 }}</span>
          <span class="t">{{ s.name }}</span>
          <span class="v num">{{ signed(s.t) }}°</span>
        </div>
      </div>
      <div class="rk cold">
        <div class="ttl">偏低 TOP5</div>
        <div v-for="(s, i) in cold" :key="s.code" class="it">
          <span class="n">{{ i + 1 }}</span>
          <span class="t">{{ s.name }}</span>
          <span class="v num">{{ signed(s.t) }}°</span>
        </div>
      </div>
    </div>
  </div>
</template>

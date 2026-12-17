<script setup>
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'

// meta / stations / live 仍然接收，避免父组件传参退化成一堆 DOM 属性；
// 头部目前只保留标题与时钟，不再展示左侧指标与 LIVE 角标。
defineProps({
  meta: { type: Object, default: () => ({}) },
  stations: { type: Array, default: () => [] },
  live: { type: Boolean, default: false }
})

/** 后台地址：大屏被后台以新标签页打开时优先跳这里，可用 VITE_ADMIN_URL 覆盖 */
const ADMIN_URL = import.meta.env.VITE_ADMIN_URL || '/admin/'

/** 返回后台：优先回到来源页；无来源则退回浏览器历史；再不行落到后台地址 */
function goAdmin() {
  const ref = document.referrer
  if (ref && ref !== window.location.href) {
    window.location.href = ref
    return
  }
  if (window.history.length > 1) {
    window.history.back()
    return
  }
  window.location.href = ADMIN_URL
}

const now = ref(new Date())
let timer = null

onMounted(() => {
  timer = setInterval(() => (now.value = new Date()), 1000)
})
onBeforeUnmount(() => clearInterval(timer))

const pad = (n) => String(n).padStart(2, '0')

const clock = computed(() => {
  const d = now.value
  return `${pad(d.getHours())}:${pad(d.getMinutes())}:${pad(d.getSeconds())}`
})

const dateText = computed(() => {
  const d = now.value
  const week = ['周日', '周一', '周二', '周三', '周四', '周五', '周六'][d.getDay()]
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())} ${week}`
})

/** 当日时间进度（0~100%），用于头部底部的细进度条 */
const dayProgress = computed(() => {
  const d = now.value
  return ((d.getHours() * 3600 + d.getMinutes() * 60 + d.getSeconds()) / 86400) * 100
})
</script>

<template>
  <header>
    <!-- 中：标题（绝对居中，不被两侧内容挤偏，无图标） -->
    <div class="brand-center">
      <!-- 标题外框：上下收边线 + 四角折角 + 两侧信号条 -->
      <div class="brand-frame">
        <span class="bf-corner bfc-tl"></span>
        <span class="bf-corner bfc-tr"></span>
        <span class="bf-corner bfc-bl"></span>
        <span class="bf-corner bfc-br"></span>

        <span class="brand-wing l"><i></i><i></i><i></i><i></i></span>

        <div class="brand-line">
          <span class="deco deco-l"></span>
          <span class="brand-t">石家庄市气象监测与预警大屏</span>
          <span class="deco deco-r"></span>
        </div>
        <div class="brand-s">SHIJIAZHUANG METEOROLOGICAL MONITORING DASHBOARD</div>

        <span class="brand-wing r"><i></i><i></i><i></i><i></i></span>
      </div>
    </div>

    <!-- 右：返回后台按钮 + 时钟（右侧视觉重心） -->
    <div class="h-right">
      <button class="back-btn" type="button" title="返回后台页面" @click="goAdmin">
        <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2"
             stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">
          <path d="M19 12H5" />
          <path d="M12 19l-7-7 7-7" />
        </svg>
        <span>返回后台</span>
      </button>
      <div class="clock">
        <div class="t num">{{ clock }}</div>
        <div class="d">{{ dateText }}</div>
      </div>
    </div>

    <!-- 头部底部：当日时间进度 -->
    <div class="daybar"><i :style="{ width: dayProgress + '%' }"></i></div>
  </header>
</template>

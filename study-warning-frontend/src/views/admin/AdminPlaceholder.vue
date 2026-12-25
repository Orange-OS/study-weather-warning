<script setup>
import { computed } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import ConsoleIcon from '../../components/console/ConsoleIcon.vue'

const route = useRoute()
const router = useRouter()

const icon = computed(() => route.meta.icon || 'grid')
const heading = computed(() => route.meta.heading || '功能模块')
const message = computed(() => route.meta.placeholder || '该模块正在建设中，敬请期待。')

function goWorkbench() {
  router.push({ name: 'admin-workbench' })
}
</script>

<template>
  <section class="placeholder-panel">
    <div class="placeholder-inner">
      <span class="placeholder-icon" aria-hidden="true">
        <ConsoleIcon :name="icon" :size="40" :stroke-width="1.2" />
      </span>
      <h2>{{ heading }}</h2>
      <p>{{ message }}</p>
      <button class="placeholder-btn" type="button" @click="goWorkbench">
        <ConsoleIcon name="arrow-right" :size="15" :stroke-width="1.6" />
        返回工作台
      </button>
    </div>
  </section>
</template>

<style scoped>
.placeholder-panel {
  position: relative;
  height: 100%;
  min-height: 0;
  display: flex;
  align-items: center;
  justify-content: center;
  overflow: hidden;
  border: 1px solid var(--console-line);
  border-radius: 14px;
  background: #ffffff;
  box-shadow: 0 6px 18px rgba(15, 23, 42, 0.06);
  backdrop-filter: blur(8px);
}

.placeholder-panel::before {
  content: "";
  position: absolute;
  left: 50%;
  top: 50%;
  width: 760px;
  height: 760px;
  transform: translate(-50%, -50%);
  border: 1px dashed #e2e8f0;
  border-radius: 50%;
  pointer-events: none;
}

.placeholder-panel::after {
  content: "";
  position: absolute;
  left: 50%;
  top: 50%;
  width: 480px;
  height: 480px;
  transform: translate(-50%, -50%);
  border: 1px solid #eef2f7;
  border-radius: 50%;
  pointer-events: none;
}

.placeholder-inner {
  position: relative;
  z-index: 1;
  display: flex;
  flex-direction: column;
  align-items: center;
  padding: 0 40px;
  text-align: center;
}

.placeholder-icon {
  width: 96px;
  height: 96px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  border: 1px solid #dbeafe;
  border-radius: 24px;
  background: #eff6ff;
  box-shadow: 0 8px 20px rgba(37, 99, 235, 0.08);
  color: #2563eb;
}

.placeholder-inner h2 {
  margin: 26px 0 0;
  font-size: 28px;
  font-weight: 600;
  letter-spacing: 2px;
  color: #1e2a3a;
}

.placeholder-inner p {
  margin: 14px 0 0;
  font-size: 14.5px;
  letter-spacing: 0.4px;
  color: #64748b;
}

.placeholder-btn {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  margin-top: 28px;
  height: 40px;
  padding: 0 20px;
  border: 1px solid #2563eb;
  border-radius: 9px;
  background: #2563eb;
  color: #ffffff;
  font: inherit;
  font-size: 14px;
  letter-spacing: 0.5px;
  cursor: pointer;
  transition: border-color 0.16s, color 0.16s;
}

.placeholder-btn:hover {
  border-color: #1d4ed8;
  color: #ffffff;
}
</style>

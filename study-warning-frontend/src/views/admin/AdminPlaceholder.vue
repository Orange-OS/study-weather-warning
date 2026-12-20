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
  background: linear-gradient(160deg, rgba(11, 31, 58, 0.86), rgba(6, 18, 38, 0.8));
  box-shadow:
    inset 0 1px 0 rgba(130, 190, 245, 0.1),
    0 16px 38px rgba(0, 0, 0, 0.26);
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
  border: 1px dashed rgba(90, 160, 230, 0.16);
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
  border: 1px solid rgba(90, 160, 230, 0.1);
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
  border: 1px solid rgba(96, 178, 250, 0.45);
  border-radius: 24px;
  background: radial-gradient(circle at 35% 28%, rgba(79, 195, 255, 0.22), rgba(7, 22, 44, 0.4));
  box-shadow: inset 0 0 26px rgba(79, 195, 255, 0.16), 0 0 30px rgba(42, 124, 222, 0.16);
  color: #7fd2ff;
}

.placeholder-inner h2 {
  margin: 26px 0 0;
  font-size: 28px;
  font-weight: 600;
  letter-spacing: 2px;
  color: #f0f8ff;
}

.placeholder-inner p {
  margin: 14px 0 0;
  font-size: 14.5px;
  letter-spacing: 0.4px;
  color: #93aec9;
}

.placeholder-btn {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  margin-top: 28px;
  height: 40px;
  padding: 0 20px;
  border: 1px solid rgba(96, 176, 246, 0.6);
  border-radius: 9px;
  background: linear-gradient(180deg, rgba(32, 96, 176, 0.48), rgba(12, 46, 96, 0.44));
  color: #d8ecff;
  font: inherit;
  font-size: 14px;
  letter-spacing: 0.5px;
  cursor: pointer;
  transition: border-color 0.16s, color 0.16s;
}

.placeholder-btn:hover {
  border-color: #a5dcff;
  color: #ffffff;
}
</style>

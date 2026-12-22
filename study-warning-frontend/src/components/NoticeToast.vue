<script setup>
import { noticeState } from '../composables/useNotice'

const notice = noticeState()
</script>

<template>
  <Transition name="notice-fade">
    <div
      v-if="notice.visible"
      class="notice-toast"
      :class="`is-${notice.type}`"
      role="status"
      aria-live="polite"
    >
      {{ notice.message }}
    </div>
  </Transition>
</template>

<style scoped>
.notice-toast {
  position: fixed;
  left: 50%;
  top: 24px;
  z-index: 4000;
  max-width: min(640px, calc(100vw - 40px));
  padding: 10px 24px;
  border: 1px solid rgba(112, 178, 240, 0.48);
  border-radius: 999px;
  background: rgba(6, 19, 40, 0.96);
  box-shadow: 0 14px 34px rgba(0, 0, 0, 0.45), 0 0 24px rgba(42, 124, 222, 0.22);
  color: #dcefff;
  font-size: 14px;
  letter-spacing: 0.4px;
  text-align: center;
  transform: translateX(-50%);
  backdrop-filter: blur(10px);
}

.notice-toast.is-error {
  border-color: rgba(255, 122, 108, 0.65);
  background: rgba(42, 12, 14, 0.96);
  color: #ffd9d3;
}

.notice-toast.is-success {
  border-color: rgba(80, 210, 164, 0.6);
  background: rgba(6, 30, 25, 0.96);
  color: #ccf7e7;
}

.notice-fade-enter-active,
.notice-fade-leave-active {
  transition: opacity 0.2s ease, transform 0.2s ease;
}

.notice-fade-enter-from,
.notice-fade-leave-to {
  opacity: 0;
  transform: translate(-50%, -8px);
}
</style>

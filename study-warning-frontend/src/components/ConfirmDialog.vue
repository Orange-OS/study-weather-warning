<script setup>
import { nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import ConsoleIcon from './console/ConsoleIcon.vue'
import { confirmState, settleConfirm } from '../composables/useConfirm'

const state = confirmState()
const cancelButton = ref(null)

function cancel() {
  settleConfirm(false)
}

function confirm() {
  settleConfirm(true)
}

function onKeydown(event) {
  if (!state.visible) return
  if (event.key === 'Escape') {
    event.preventDefault()
    cancel()
  }
}

watch(
  () => state.visible,
  (visible) => {
    if (visible) nextTick(() => cancelButton.value?.focus())
  }
)

onMounted(() => window.addEventListener('keydown', onKeydown))
onBeforeUnmount(() => window.removeEventListener('keydown', onKeydown))
</script>

<template>
  <Teleport to="body">
    <Transition name="confirm-fade">
      <div v-if="state.visible" class="confirm-mask" @click.self="cancel">
        <section
          class="confirm-card"
          role="alertdialog"
          aria-modal="true"
          aria-labelledby="confirm-dialog-title"
          aria-describedby="confirm-dialog-message"
        >
          <div class="confirm-head">
            <span class="confirm-icon" aria-hidden="true">
              <ConsoleIcon name="info" :size="21" :stroke-width="1.5" />
            </span>
            <div class="confirm-copy">
              <h2 id="confirm-dialog-title">{{ state.title }}</h2>
              <p id="confirm-dialog-message">{{ state.message }}</p>
            </div>
          </div>
          <div class="confirm-actions">
            <button ref="cancelButton" type="button" class="confirm-cancel" @click="cancel">
              {{ state.cancelText }}
            </button>
            <button
              type="button"
              class="confirm-primary"
              :class="{ 'is-danger': state.tone === 'danger' }"
              @click="confirm"
            >
              {{ state.confirmText }}
            </button>
          </div>
        </section>
      </div>
    </Transition>
  </Teleport>
</template>

<style scoped>
.confirm-mask {
  position: fixed;
  inset: 0;
  z-index: 5000;
  display: grid;
  place-items: center;
  padding: 24px;
  background: rgba(2, 9, 21, 0.66);
  backdrop-filter: blur(2px);
}

.confirm-card {
  width: min(420px, 100%);
  overflow: hidden;
  border: 1px solid rgba(100, 168, 238, 0.42);
  border-radius: 13px;
  background:
    radial-gradient(90% 80% at 100% 0%, rgba(41, 110, 190, 0.18), transparent 60%),
    linear-gradient(180deg, rgba(9, 30, 61, 0.99), rgba(4, 14, 31, 0.99));
  box-shadow: 0 26px 72px rgba(0, 0, 0, 0.58), 0 0 32px rgba(42, 124, 222, 0.15);
  color: #dcebfa;
  font-family: "MiSans", "PingFang SC", "Microsoft YaHei", "Segoe UI", sans-serif;
}

.confirm-head {
  display: flex;
  align-items: flex-start;
  gap: 13px;
  padding: 22px 22px 18px;
}

.confirm-icon {
  display: inline-flex;
  flex: none;
  align-items: center;
  justify-content: center;
  width: 38px;
  height: 38px;
  border: 1px solid rgba(103, 181, 248, 0.5);
  border-radius: 10px;
  background: rgba(32, 90, 154, 0.3);
  color: #8fd6ff;
}

.confirm-copy {
  min-width: 0;
  padding-top: 1px;
}

.confirm-copy h2 {
  margin: 0;
  color: #f0f8ff;
  font-size: 17px;
  font-weight: 500;
  letter-spacing: 0.8px;
}

.confirm-copy p {
  margin: 7px 0 0;
  color: #98b5d1;
  font-size: 13px;
  line-height: 1.7;
}

.confirm-actions {
  display: flex;
  justify-content: flex-end;
  gap: 10px;
  padding: 14px 22px 18px;
  border-top: 1px solid rgba(85, 141, 199, 0.18);
  background: rgba(4, 16, 34, 0.28);
}

.confirm-actions button {
  height: 34px;
  padding: 0 18px;
  border-radius: 8px;
  font: inherit;
  font-size: 13px;
  cursor: pointer;
  transition: border-color 0.16s, background 0.16s, color 0.16s;
}

.confirm-cancel {
  border: 1px solid rgba(91, 150, 214, 0.4);
  background: rgba(8, 27, 54, 0.72);
  color: #bad5ee;
}

.confirm-cancel:hover,
.confirm-cancel:focus-visible {
  border-color: rgba(126, 197, 255, 0.75);
  background: rgba(25, 65, 112, 0.6);
  color: #edf8ff;
  outline: 0;
}

.confirm-primary {
  border: 1px solid rgba(113, 194, 255, 0.82);
  background: linear-gradient(180deg, #2484d8, #155fae);
  color: #f5faff;
  box-shadow: 0 0 16px rgba(48, 140, 230, 0.24);
}

.confirm-primary:hover,
.confirm-primary:focus-visible {
  border-color: rgba(145, 213, 255, 0.92);
  background: linear-gradient(180deg, #3297ea, #1a6dc1);
  color: #ffffff;
  box-shadow: 0 0 20px rgba(48, 140, 230, 0.34);
  outline: 0;
}

.confirm-primary.is-danger {
  border-color: rgba(255, 151, 135, 0.78);
  background: linear-gradient(180deg, #d96858, #ad3d33);
  box-shadow: 0 0 16px rgba(220, 93, 75, 0.24);
}

.confirm-primary.is-danger:hover,
.confirm-primary.is-danger:focus-visible {
  background: linear-gradient(180deg, #e87b6a, #bb463b);
  box-shadow: 0 0 20px rgba(220, 93, 75, 0.34);
}

.confirm-fade-enter-active,
.confirm-fade-leave-active {
  transition: opacity 0.18s ease;
}

.confirm-fade-enter-active .confirm-card,
.confirm-fade-leave-active .confirm-card {
  transition: transform 0.18s ease, opacity 0.18s ease;
}

.confirm-fade-enter-from,
.confirm-fade-leave-to {
  opacity: 0;
}

.confirm-fade-enter-from .confirm-card,
.confirm-fade-leave-to .confirm-card {
  opacity: 0;
  transform: translateY(-6px) scale(0.985);
}
</style>

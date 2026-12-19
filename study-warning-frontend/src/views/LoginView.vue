<script setup>
import { computed, onBeforeUnmount, onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import ConsoleIcon from '../components/console/ConsoleIcon.vue'
import { useConsoleStage } from '../composables/useConsoleStage'

const router = useRouter()
const { scale, stageWidth, stageHeight } = useConsoleStage()
/** 视口比 16:9 更高时，舞台向下延展，登录卡跟着下移以保持视觉居中 */
const cardTop = computed(() => 196 + Math.max(0, (stageHeight.value - 1080) / 2))

const CAPTCHA_CHARS = '23456789ABCDEFGHJKLMNPQRSTUVWXYZ'
const form = reactive({
  username: '',
  password: '',
  captcha: '',
  remember: false
})

const captcha = ref('7K2D')
const captchaNonce = ref(0)
const showPassword = ref(false)
const shaking = ref(false)
const toast = ref('')

const captchaChars = computed(() => captcha.value.split(''))

let toastTimer = null
let shakeTimer = null

function notify(message) {
  toast.value = message
  window.clearTimeout(toastTimer)
  toastTimer = window.setTimeout(() => {
    toast.value = ''
  }, 2600)
}

function shakeCard() {
  shaking.value = false
  window.clearTimeout(shakeTimer)
  window.requestAnimationFrame(() => {
    shaking.value = true
    shakeTimer = window.setTimeout(() => {
      shaking.value = false
    }, 430)
  })
}

function refreshCaptcha() {
  let next = ''
  do {
    next = Array.from(
      { length: 4 },
      () => CAPTCHA_CHARS[Math.floor(Math.random() * CAPTCHA_CHARS.length)]
    ).join('')
  } while (next === captcha.value)
  captcha.value = next
  captchaNonce.value += 1
  form.captcha = ''
}

function handleForgot() {
  notify('请联系系统管理员重置密码')
}

function handleSubmit() {
  if (!form.username) {
    notify('请输入账号')
    shakeCard()
    return
  }
  if (!form.password) {
    notify('请输入密码')
    shakeCard()
    return
  }
  if (!form.captcha) {
    notify('请输入验证码')
    shakeCard()
    return
  }
  if (form.captcha.toUpperCase() !== captcha.value) {
    notify('验证码不正确，请重新输入')
    refreshCaptcha()
    shakeCard()
    return
  }

  const profile = { name: form.username, loginAt: Date.now() }
  try {
    sessionStorage.setItem('weather-console-user', JSON.stringify(profile))
    if (form.remember) localStorage.setItem('weather-console-user', JSON.stringify(profile))
    else localStorage.removeItem('weather-console-user')
  } catch {
    // 浏览器禁用存储时仍允许进入门户，本阶段不依赖后端会话
  }
  router.push('/portal')
}

onMounted(() => {
  try {
    const saved = JSON.parse(localStorage.getItem('weather-console-user') || 'null')
    if (saved && typeof saved.name === 'string' && saved.name) {
      form.username = saved.name
      form.remember = true
    }
  } catch {
    // 忽略损坏的本地缓存
  }
})

onBeforeUnmount(() => {
  window.clearTimeout(toastTimer)
  window.clearTimeout(shakeTimer)
})
</script>

<template>
  <div class="login-page">
    <div
      class="login-stage"
      :style="{
        width: `${stageWidth}px`,
        height: `${stageHeight}px`,
        transform: `translate(-50%, -50%) scale(${scale})`
      }"
    >
      <div class="login-bg" aria-hidden="true"></div>
      <div class="login-vignette" aria-hidden="true"></div>

      <section
        class="login-card"
        :class="{ 'is-shaking': shaking }"
        :style="{ top: `${cardTop}px` }"
        aria-labelledby="login-title"
      >
        <svg
          class="card-shape"
          viewBox="0 0 560 622"
          preserveAspectRatio="none"
          aria-hidden="true"
        >
          <defs>
            <linearGradient id="login-card-fill" x1="0" y1="0" x2="0" y2="1">
              <stop offset="0" stop-color="#123560" stop-opacity=".72" />
              <stop offset=".28" stop-color="#0a2344" stop-opacity=".78" />
              <stop offset=".7" stop-color="#061a32" stop-opacity=".85" />
              <stop offset="1" stop-color="#08223e" stop-opacity=".82" />
            </linearGradient>
            <linearGradient id="login-card-stroke" x1="0" y1="0" x2="1" y2="1">
              <stop offset="0" stop-color="#b6ddff" stop-opacity=".86" />
              <stop offset=".24" stop-color="#3f8fdc" stop-opacity=".4" />
              <stop offset=".54" stop-color="#9cd0fa" stop-opacity=".78" />
              <stop offset=".8" stop-color="#3b82ca" stop-opacity=".4" />
              <stop offset="1" stop-color="#a5d5ff" stop-opacity=".84" />
            </linearGradient>
            <linearGradient id="login-card-sheen" x1="0" y1="0" x2="1" y2="0">
              <stop offset="0" stop-color="#8bc7ff" stop-opacity="0" />
              <stop offset=".5" stop-color="#b7e2ff" stop-opacity=".34" />
              <stop offset="1" stop-color="#8bc7ff" stop-opacity="0" />
            </linearGradient>
            <filter id="login-card-blur" x="-20%" y="-12%" width="140%" height="124%">
              <feGaussianBlur stdDeviation="5" />
            </filter>
          </defs>
          <path
            d="M44 14Q280 0 516 14Q546 18 548 50V568Q548 602 516 610Q280 626 44 610Q12 604 12 568V50Q14 18 44 14Z"
            fill="none"
            stroke="#4293df"
            stroke-width="7"
            opacity=".4"
            filter="url(#login-card-blur)"
          />
          <path
            d="M44 14Q280 0 516 14Q546 18 548 50V568Q548 602 516 610Q280 626 44 610Q12 604 12 568V50Q14 18 44 14Z"
            fill="url(#login-card-fill)"
            stroke="url(#login-card-stroke)"
            stroke-width="1.35"
          />
          <path
            d="M74 24Q280 13 486 24"
            fill="none"
            stroke="url(#login-card-sheen)"
            stroke-width="1.5"
          />
          <path
            d="M72 601Q280 613 488 601"
            fill="none"
            stroke="url(#login-card-sheen)"
            stroke-width="1"
            opacity=".7"
          />
        </svg>

        <div class="card-stars" aria-hidden="true"></div>

        <div class="card-inner">
          <div class="emblem-wrap" aria-hidden="true">
            <svg class="emblem" viewBox="0 0 160 112" fill="none">
              <defs>
                <linearGradient id="emblem-stroke" x1="18" y1="20" x2="142" y2="96" gradientUnits="userSpaceOnUse">
                  <stop stop-color="#5ca5e6" />
                  <stop offset=".5" stop-color="#c4e8ff" />
                  <stop offset="1" stop-color="#6bb8f2" />
                </linearGradient>
                <radialGradient id="emblem-core" cx=".5" cy=".45" r=".62">
                  <stop stop-color="#2d73b6" stop-opacity=".38" />
                  <stop offset="1" stop-color="#0a2a55" stop-opacity=".08" />
                </radialGradient>
              </defs>
              <ellipse cx="80" cy="57" rx="72" ry="26" stroke="url(#emblem-stroke)" stroke-opacity=".2" />
              <circle cx="80" cy="56" r="43" fill="url(#emblem-core)" stroke="url(#emblem-stroke)" stroke-width="1.25" />
              <circle
                cx="80"
                cy="56"
                r="36.5"
                stroke="#82c2f7"
                stroke-opacity=".55"
                stroke-width=".9"
                stroke-dasharray="118 10"
              />
              <g stroke="url(#emblem-stroke)" stroke-width="1.15" stroke-linecap="round">
                <path d="M8 56c9-6 17-6 23-1 5-8 16-9 22-2 6-4 12-4 17 1" opacity=".86" />
                <path d="M152 56c-9-6-17-6-23-1-5-8-16-9-22-2-6-4-12-4-17 1" opacity=".86" />
                <path d="M15 62c8-3 14-3 20 0M145 62c-8-3-14-3-20 0" opacity=".5" />
                <path d="M25 50c6-3 12-3 18 0M135 50c-6-3-12-3-18 0" opacity=".42" />
              </g>
              <g stroke="url(#emblem-stroke)" stroke-width="1.2" stroke-linecap="round" stroke-linejoin="round">
                <path d="M80 20v10" />
                <path d="M73 32Q80 26 87 32" />
                <path d="M72.5 32v5M87.5 32v5" />
                <path d="M67 40Q80 33 93 40" />
                <path d="M68.5 40v6M91.5 40v6" />
                <path d="M61 49Q80 41 99 49" />
                <path d="M64 49v7M96 49v7" />
                <path d="M56 59Q80 50 104 59" />
                <path d="M60 59v9M100 59v9" />
                <path d="M56 69h48" />
                <path d="M63 69v6M71 69v7M80 69v8M89 69v7M97 69v6" opacity=".55" />
                <path d="M71 78h18" opacity=".6" />
                <path d="M76 32h8M72 40h16M66 49h28M61 59h38" opacity=".38" />
              </g>
              <g fill="#c1e8ff" opacity=".8">
                <circle cx="49" cy="31" r="1" />
                <circle cx="111" cy="31" r="1" />
                <circle cx="35" cy="45" r=".9" />
                <circle cx="125" cy="45" r=".9" />
                <circle cx="80" cy="14" r="1.2" />
              </g>
            </svg>
          </div>

          <h1 id="login-title" class="login-title">石家庄市气象监测与预警系统</h1>
          <p class="login-subtitle">石家庄市气象局 · SHIJIAZHUANG METEOROLOGICAL BUREAU</p>
          <div class="login-divider" aria-hidden="true">
            <span class="line"></span>
            <span class="diamond"></span>
            <span class="line"></span>
          </div>

          <form class="login-form" novalidate @submit.prevent="handleSubmit">
            <label class="field">
              <ConsoleIcon name="user" class="field-icon" :size="23" />
              <input
                v-model.trim="form.username"
                type="text"
                name="username"
                autocomplete="username"
                placeholder="请输入账号"
                aria-label="账号"
              />
            </label>

            <label class="field">
              <ConsoleIcon name="lock" class="field-icon" :size="22" />
              <input
                v-model="form.password"
                :type="showPassword ? 'text' : 'password'"
                name="password"
                autocomplete="current-password"
                placeholder="请输入密码"
                aria-label="密码"
              />
              <button
                type="button"
                class="eye-btn"
                :aria-label="showPassword ? '隐藏密码' : '显示密码'"
                :title="showPassword ? '隐藏密码' : '显示密码'"
                @click.prevent="showPassword = !showPassword"
              >
                <ConsoleIcon :name="showPassword ? 'eye-off' : 'eye'" :size="21" />
              </button>
            </label>

            <div class="captcha-row">
              <label class="field captcha-field">
                <ConsoleIcon name="grid" class="field-icon" :size="21" />
                <input
                  v-model.trim="form.captcha"
                  type="text"
                  name="captcha"
                  maxlength="4"
                  autocomplete="off"
                  spellcheck="false"
                  placeholder="请输入验证码"
                  aria-label="验证码"
                />
              </label>
              <button
                type="button"
                class="captcha-card"
                title="点击刷新验证码"
                aria-label="验证码，点击刷新"
                @click="refreshCaptcha"
              >
                <span
                  v-for="(char, index) in captchaChars"
                  :key="`${captchaNonce}-${index}`"
                  class="captcha-char"
                >{{ char }}</span>
              </button>
            </div>

            <div class="login-options">
              <label class="remember">
                <input v-model="form.remember" type="checkbox" />
                <span class="checkbox-ui" aria-hidden="true">
                  <ConsoleIcon v-if="form.remember" name="check" :size="11" :stroke-width="2.6" />
                </span>
                <span>记住登录状态</span>
              </label>
              <button type="button" class="forgot-btn" @click="handleForgot">忘记密码</button>
            </div>

            <button type="submit" class="submit-btn">
              <span>登</span><span>录</span>
            </button>
          </form>

          <p class="browser-tip">
            <ConsoleIcon name="info" :size="13" />
            <span>建议使用 Chrome 浏览器以获得最佳体验</span>
          </p>
        </div>
      </section>

      <footer class="login-footer">
        <span class="footer-item"><i class="status-dot"></i>系统运行正常</span>
        <span class="footer-sep">|</span>
        <span class="footer-item footer-version">版本 V2.4.1</span>
        <span class="footer-sep">|</span>
        <span class="footer-item">© 石家庄市气象局 版权所有</span>
      </footer>

      <Transition name="toast">
        <div v-if="toast" class="login-toast" role="status" aria-live="polite">{{ toast }}</div>
      </Transition>
    </div>
  </div>
</template>

<style scoped>
.login-page {
  --login-title-font: "FZDaBiaoSong-B06S", "Source Han Serif SC", "Noto Serif SC", "Songti SC", "STSong", "SimSun", serif;
  position: fixed;
  inset: 0;
  overflow: hidden;
  background:
    radial-gradient(70% 70% at 50% 50%, #081426 0%, #040b16 72%, #030911 100%);
  color: #e8f0f7;
  font-family: "MiSans", "PingFang SC", "Microsoft YaHei", "Segoe UI", sans-serif;
  -webkit-font-smoothing: antialiased;
}

.login-bg {
  position: absolute;
  inset: 0;
  background: #060d16 url("../assets/images/login-bg.webp") center / cover no-repeat;
  filter: saturate(1) brightness(1.02);
}

.login-vignette {
  position: absolute;
  inset: 0;
  background:
    radial-gradient(58% 62% at 50% 47%, rgba(8, 30, 60, .02) 0%, rgba(3, 11, 23, .12) 68%, rgba(1, 6, 14, .48) 100%),
    linear-gradient(180deg, rgba(2, 7, 17, .26) 0%, rgba(2, 7, 17, 0) 26%, rgba(2, 8, 17, 0) 70%, rgba(1, 6, 14, .4) 100%);
  pointer-events: none;
}

.login-stage {
  position: absolute;
  left: 50%;
  top: 50%;
  width: 1920px;
  height: 1080px;
  transform-origin: center center;
}

.login-card {
  position: absolute;
  left: 50%;
  top: 196px;
  width: 560px;
  height: 622px;
  transform: translateX(-50%);
  filter: drop-shadow(0 28px 48px rgba(0, 6, 18, .58)) drop-shadow(0 0 22px rgba(46, 128, 228, .24));
}

.card-shape {
  position: absolute;
  inset: 0;
  width: 100%;
  height: 100%;
  pointer-events: none;
}

.card-stars {
  position: absolute;
  inset: 19px 18px;
  border-radius: 28px;
  overflow: hidden;
  opacity: .7;
  background-image:
    radial-gradient(circle at 18% 24%, rgba(178, 222, 255, .86) 0 1px, transparent 1.5px),
    radial-gradient(circle at 73% 12%, rgba(144, 196, 255, .6) 0 1px, transparent 1.4px),
    radial-gradient(circle at 42% 76%, rgba(204, 235, 255, .68) 0 .9px, transparent 1.4px),
    radial-gradient(circle at 87% 63%, rgba(130, 190, 255, .55) 0 .8px, transparent 1.3px),
    radial-gradient(circle at 8% 84%, rgba(177, 220, 255, .5) 0 .8px, transparent 1.2px);
  background-size: 131px 113px, 173px 149px, 89px 97px, 211px 181px, 67px 71px;
  pointer-events: none;
}

.card-stars::after {
  content: "";
  position: absolute;
  inset: 0;
  background: radial-gradient(65% 55% at 50% 38%, rgba(28, 80, 146, .12), transparent 74%);
}

.card-inner {
  position: relative;
  z-index: 2;
  display: flex;
  flex-direction: column;
  align-items: center;
  height: 100%;
  padding: 10px 52px 0;
}

.emblem-wrap {
  display: flex;
  align-items: center;
  justify-content: center;
  width: 100%;
  height: 98px;
  flex: none;
}

.emblem {
  display: block;
  width: 128px;
  height: 92px;
  color: #b8e2ff;
  filter: drop-shadow(0 0 10px rgba(67, 149, 255, .5));
}

.login-title {
  margin-top: 2px;
  font-family: var(--login-title-font);
  font-size: 33px;
  font-weight: 500;
  line-height: 42px;
  letter-spacing: 1.1px;
  color: #f4f9ff;
  text-shadow: 0 0 22px rgba(86, 158, 255, .3);
  white-space: nowrap;
}

.login-subtitle {
  margin-top: 9px;
  font-size: 10.5px;
  line-height: 14px;
  font-weight: 400;
  letter-spacing: 1.02px;
  color: #a4bfdc;
  white-space: nowrap;
}

.login-divider {
  display: flex;
  align-items: center;
  gap: 9px;
  width: 456px;
  margin-top: 31px;
  margin-bottom: 32px;
}

.login-divider .line {
  flex: 1;
  height: 1px;
  background: linear-gradient(90deg, rgba(112, 164, 226, 0), rgba(120, 173, 231, .6));
}

.login-divider .line:last-child {
  transform: scaleX(-1);
}

.login-divider .diamond {
  width: 7px;
  height: 7px;
  border: 1px solid rgba(165, 210, 255, .88);
  background: rgba(37, 84, 138, .68);
  box-shadow: 0 0 9px rgba(94, 170, 255, .6);
  transform: rotate(45deg);
}

.login-form {
  display: flex;
  flex-direction: column;
  width: 456px;
}

.field {
  display: flex;
  align-items: center;
  width: 100%;
  height: 52px;
  padding: 0 16px;
  border: 1px solid rgba(97, 146, 202, .44);
  border-radius: 12px;
  background: linear-gradient(180deg, rgba(5, 18, 35, .6), rgba(5, 18, 35, .4));
  box-shadow: inset 0 0 20px rgba(18, 72, 133, .14);
  transition: border-color .2s ease, box-shadow .2s ease, background .2s ease;
  cursor: text;
}

.login-form > .field + .field {
  margin-top: 18px;
}

.field:focus-within {
  border-color: rgba(101, 187, 244, .9);
  background: linear-gradient(180deg, rgba(8, 26, 48, .74), rgba(5, 19, 36, .52));
  box-shadow:
    0 0 0 1px rgba(58, 141, 221, .16),
    0 0 19px rgba(40, 124, 219, .26),
    inset 0 0 20px rgba(23, 84, 153, .22);
}

.field-icon {
  flex: none;
  margin-right: 12px;
  color: rgba(143, 191, 235, .9);
  transition: color .2s ease;
}

.field:focus-within .field-icon {
  color: #a8d8ff;
}

.field input {
  flex: 1;
  min-width: 0;
  height: 100%;
  padding: 0;
  border: 0;
  outline: 0;
  background: transparent;
  color: #edf5ff;
  font: inherit;
  font-size: 15px;
  letter-spacing: .35px;
  caret-color: #72c7ff;
}

.field input::placeholder {
  color: #708daf;
  opacity: .96;
  letter-spacing: .5px;
}

.field input:-webkit-autofill,
.field input:-webkit-autofill:hover,
.field input:-webkit-autofill:focus {
  -webkit-text-fill-color: #edf5ff;
  box-shadow: 0 0 0 1000px #0a1d36 inset;
  transition: background-color 9999s ease-out;
}

.eye-btn {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  flex: none;
  width: 30px;
  height: 30px;
  margin-right: -5px;
  padding: 0;
  border: 0;
  border-radius: 50%;
  background: transparent;
  color: #84acd8;
  cursor: pointer;
  transition: color .2s ease, background .2s ease;
}

.eye-btn:hover {
  color: #c6e7ff;
  background: rgba(67, 134, 209, .16);
}

.eye-btn:focus-visible {
  outline: 2px solid rgba(120, 193, 245, .8);
  outline-offset: 1px;
}

.captcha-row {
  display: flex;
  gap: 17px;
  margin-top: 16px;
}

.captcha-field {
  flex: 1;
  min-width: 0;
}

.captcha-card {
  position: relative;
  display: flex;
  align-items: center;
  justify-content: center;
  flex: none;
  gap: 2px;
  width: 171px;
  height: 52px;
  padding: 0;
  overflow: hidden;
  border: 1px solid rgba(101, 157, 218, .52);
  border-radius: 12px;
  background:
    repeating-linear-gradient(112deg, rgba(131, 186, 238, .055) 0 2px, transparent 2px 12px),
    linear-gradient(135deg, rgba(13, 43, 79, .74), rgba(7, 25, 48, .5));
  box-shadow: inset 0 0 22px rgba(26, 88, 156, .22);
  cursor: pointer;
  transition: border-color .2s ease, box-shadow .2s ease, filter .2s ease;
}

.captcha-card::before,
.captcha-card::after {
  content: "";
  position: absolute;
  left: -10%;
  right: -10%;
  height: 1px;
  background: rgba(132, 189, 242, .36);
  transform: rotate(-12deg);
  pointer-events: none;
}

.captcha-card::before {
  top: 19px;
}

.captcha-card::after {
  bottom: 16px;
  background: rgba(132, 189, 242, .2);
  transform: rotate(10deg);
}

.captcha-card:hover {
  border-color: rgba(127, 194, 249, .9);
  box-shadow: 0 0 19px rgba(45, 131, 226, .26), inset 0 0 22px rgba(27, 92, 164, .26);
  filter: brightness(1.06);
}

.captcha-card:focus-visible {
  outline: 2px solid rgba(129, 198, 250, .85);
  outline-offset: 2px;
}

.captcha-char {
  position: relative;
  z-index: 1;
  display: inline-block;
  font-family: "Bahnschrift", "DIN Alternate", "Segoe UI", sans-serif;
  font-size: 31px;
  font-weight: 600;
  line-height: 1;
  color: #c8e7ff;
  text-shadow: 0 0 11px rgba(80, 154, 255, .6);
}

.captcha-char:nth-child(1) {
  transform: rotate(-4deg) translateY(1px);
}

.captcha-char:nth-child(2) {
  transform: rotate(2deg) translateY(-1px);
}

.captcha-char:nth-child(3) {
  transform: rotate(-2deg) translateY(1px);
}

.captcha-char:nth-child(4) {
  transform: rotate(3deg) translateY(-1px);
}

.login-options {
  display: flex;
  align-items: center;
  justify-content: space-between;
  height: 24px;
  margin-top: 16px;
}

.remember {
  position: relative;
  display: inline-flex;
  align-items: center;
  gap: 9px;
  color: #a8bfd8;
  font-size: 12.5px;
  letter-spacing: .15px;
  cursor: pointer;
}

.remember input {
  position: absolute;
  width: 1px;
  height: 1px;
  opacity: 0;
  pointer-events: none;
}

.checkbox-ui {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  flex: none;
  width: 15px;
  height: 15px;
  border: 1px solid rgba(116, 158, 208, .7);
  border-radius: 3px;
  background: rgba(7, 22, 42, .62);
  color: #e6f6ff;
  transition: border-color .18s ease, background .18s ease, box-shadow .18s ease;
}

.remember:hover .checkbox-ui {
  border-color: rgba(153, 204, 247, .9);
}

.remember input:checked + .checkbox-ui {
  border-color: #5bb9ef;
  background: linear-gradient(180deg, #2f94d8, #1765ae);
  box-shadow: 0 0 10px rgba(45, 150, 235, .45);
}

.remember input:focus-visible + .checkbox-ui {
  outline: 2px solid rgba(108, 188, 241, .65);
  outline-offset: 2px;
}

.forgot-btn {
  padding: 2px 0;
  border: 0;
  background: transparent;
  color: #adc2d9;
  font: inherit;
  font-size: 12.5px;
  letter-spacing: .15px;
  cursor: pointer;
  transition: color .2s ease;
}

.forgot-btn:hover {
  color: #def0ff;
}

.forgot-btn:focus-visible {
  outline: 2px solid rgba(108, 188, 241, .65);
  outline-offset: 3px;
  border-radius: 3px;
}

.submit-btn {
  position: relative;
  display: flex;
  align-items: center;
  justify-content: center;
  width: 100%;
  height: 52px;
  margin-top: 34px;
  padding: 0 0 0 9px;
  overflow: hidden;
  border: 1px solid rgba(113, 194, 255, .82);
  border-radius: 11px;
  background: linear-gradient(180deg, rgba(31, 123, 219, .95) 0%, rgba(21, 100, 192, .97) 48%, rgba(12, 77, 159, .98) 100%);
  box-shadow:
    0 0 25px rgba(32, 123, 228, .4),
    inset 0 1px 0 rgba(198, 232, 255, .48),
    inset 0 -10px 20px rgba(6, 42, 102, .42);
  color: #f2f9ff;
  font: inherit;
  font-size: 21px;
  font-weight: 500;
  letter-spacing: 9px;
  text-shadow: 0 0 12px rgba(139, 207, 255, .55);
  cursor: pointer;
  transition: transform .18s ease, box-shadow .18s ease, filter .18s ease;
}

.submit-btn::before {
  content: "";
  position: absolute;
  top: 1px;
  left: 8%;
  right: 8%;
  height: 1px;
  background: linear-gradient(90deg, transparent, rgba(215, 240, 255, .96), transparent);
}

.submit-btn span {
  display: inline-block;
  position: relative;
  z-index: 1;
}

.submit-btn:hover {
  filter: brightness(1.1);
  transform: translateY(-1px);
  box-shadow:
    0 0 33px rgba(37, 137, 247, .52),
    inset 0 1px 0 rgba(215, 241, 255, .58),
    inset 0 -10px 20px rgba(6, 42, 102, .38);
}

.submit-btn:active {
  transform: translateY(1px) scale(.995);
  filter: brightness(.97);
}

.submit-btn:focus-visible {
  outline: 2px solid #9ad6ff;
  outline-offset: 3px;
}

.browser-tip {
  display: flex;
  align-items: center;
  gap: 6px;
  margin-top: 15px;
  color: #7796b8;
  font-size: 10.5px;
  line-height: 16px;
  letter-spacing: .3px;
  white-space: nowrap;
}

.browser-tip :deep(svg) {
  color: #7da2cb;
  flex: none;
}

.login-footer {
  position: absolute;
  left: 50%;
  bottom: 36px;
  display: flex;
  align-items: center;
  gap: 16px;
  transform: translateX(-50%);
  color: #7d99b8;
  font-size: 12px;
  line-height: 16px;
  letter-spacing: .45px;
  white-space: nowrap;
  text-shadow: 0 1px 8px rgba(0, 0, 0, .85);
}

.footer-item {
  display: inline-flex;
  align-items: center;
  gap: 8px;
}

.footer-version {
  color: #a3bbd5;
}

.footer-sep {
  color: rgba(132, 166, 203, .38);
}

.status-dot {
  display: inline-block;
  width: 6px;
  height: 6px;
  border-radius: 50%;
  background: #34c38f;
  box-shadow: 0 0 8px rgba(52, 195, 143, .9), 0 0 15px rgba(52, 195, 143, .42);
}

.login-toast {
  position: absolute;
  left: 50%;
  top: 108px;
  z-index: 10;
  padding: 9px 22px;
  border: 1px solid rgba(114, 174, 230, .46);
  border-radius: 999px;
  background: rgba(6, 22, 42, .93);
  box-shadow: 0 12px 32px rgba(0, 0, 0, .42), 0 0 24px rgba(45, 130, 225, .22);
  color: #dcefff;
  font-size: 13px;
  letter-spacing: .4px;
  white-space: nowrap;
  transform: translateX(-50%);
  backdrop-filter: blur(12px);
}

.toast-enter-active,
.toast-leave-active {
  transition: opacity .2s ease, transform .2s ease;
}

.toast-enter-from,
.toast-leave-to {
  opacity: 0;
  transform: translate(-50%, -8px);
}

@keyframes card-shake {
  0%, 100% { transform: translateX(-50%); }
  18% { transform: translateX(calc(-50% - 7px)); }
  36% { transform: translateX(calc(-50% + 6px)); }
  54% { transform: translateX(calc(-50% - 4px)); }
  72% { transform: translateX(calc(-50% + 3px)); }
  88% { transform: translateX(calc(-50% - 2px)); }
}

.login-card.is-shaking {
  animation: card-shake .4s ease;
}

@media (prefers-reduced-motion: reduce) {
  .login-card.is-shaking {
    animation: none;
  }

  .submit-btn,
  .login-toast,
  .field,
  .captcha-card {
    transition: none;
  }
}
</style>

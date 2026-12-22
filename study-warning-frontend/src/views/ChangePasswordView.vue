<script setup>
import { reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import ConsoleIcon from '../components/console/ConsoleIcon.vue'
import { authState, changePassword, logout } from '../auth/session'
import { confirmLogout } from '../auth/logoutFlow'
import { notify, notifyError } from '../composables/useNotice'

const router = useRouter()
const session = authState()
const form = reactive({
  oldPassword: '',
  newPassword: '',
  confirmPassword: ''
})
const submitting = ref(false)

async function submit() {
  if (submitting.value) return
  if (!form.oldPassword) return notify('请输入原密码', 'error')
  if (form.newPassword.length < 8 || form.newPassword.length > 64) {
    return notify('新密码长度需为 8-64 位', 'error')
  }
  if (!/[A-Za-z]/.test(form.newPassword) || !/\d/.test(form.newPassword)) {
    return notify('新密码必须同时包含字母和数字', 'error')
  }
  if (form.newPassword !== form.confirmPassword) {
    return notify('两次输入的新密码不一致', 'error')
  }
  submitting.value = true
  try {
    await changePassword({ oldPassword: form.oldPassword, newPassword: form.newPassword })
    notify('密码已修改，请使用新密码重新登录', 'success')
    await router.replace({ name: 'login' })
  } catch (err) {
    notifyError(err, '修改密码失败')
  } finally {
    submitting.value = false
  }
}

async function signOut() {
  if (!(await confirmLogout())) return
  await logout()
  await router.replace({ name: 'login' })
}
</script>

<template>
  <div class="auth-page">
    <section class="auth-card">
      <div class="auth-emblem" aria-hidden="true">
        <ConsoleIcon name="lock" :size="30" :stroke-width="1.4" />
      </div>
      <p class="auth-kicker">ACCOUNT SECURITY</p>
      <h1>修改密码</h1>
      <p v-if="session.user?.mustChangePassword" class="auth-tip">
        首次登录或密码被重置后，需要先修改密码才能继续使用系统。
      </p>
      <p v-else class="auth-tip">修改成功后当前账号的所有登录会话都会失效。</p>

      <form class="auth-form" @submit.prevent="submit">
        <label>
          <span>原密码</span>
          <input
            v-model="form.oldPassword"
            type="password"
            autocomplete="current-password"
            placeholder="请输入原密码"
          />
        </label>
        <label>
          <span>新密码</span>
          <input
            v-model="form.newPassword"
            type="password"
            autocomplete="new-password"
            placeholder="8-64 位，同时包含字母和数字"
          />
        </label>
        <label>
          <span>确认新密码</span>
          <input
            v-model="form.confirmPassword"
            type="password"
            autocomplete="new-password"
            placeholder="请再次输入新密码"
          />
        </label>
        <button class="auth-primary" type="submit" :disabled="submitting">
          {{ submitting ? '提交中…' : '确认修改' }}
        </button>
      </form>

      <div class="auth-foot">
        <span>{{ session.user?.nickname || session.user?.username || '' }}</span>
        <button type="button" @click="signOut">退出登录</button>
      </div>
    </section>
  </div>
</template>

<style scoped>
.auth-page {
  position: fixed;
  inset: 0;
  display: grid;
  place-items: center;
  overflow: auto;
  padding: 32px 20px;
  background:
    radial-gradient(60% 60% at 50% 38%, rgba(25, 68, 126, 0.5), transparent 70%),
    #040b16;
  color: #dcebfa;
  font-family: "MiSans", "PingFang SC", "Microsoft YaHei", "Segoe UI", sans-serif;
}

.auth-card {
  width: min(440px, 100%);
  padding: 38px 38px 26px;
  border: 1px solid rgba(99, 164, 228, 0.48);
  border-radius: 18px;
  background: linear-gradient(180deg, rgba(12, 36, 68, 0.94), rgba(5, 17, 35, 0.96));
  box-shadow: 0 26px 70px rgba(0, 0, 0, 0.55), 0 0 32px rgba(44, 126, 224, 0.18);
}

.auth-emblem {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 54px;
  height: 54px;
  border: 1px solid rgba(111, 188, 255, 0.6);
  border-radius: 14px;
  color: #8ed7ff;
  background: rgba(25, 74, 132, 0.45);
  box-shadow: 0 0 18px rgba(64, 156, 255, 0.25);
}

.auth-kicker {
  margin: 22px 0 6px;
  color: #80a4c8;
  font-size: 11px;
  letter-spacing: 1.6px;
}

h1 {
  margin: 0;
  color: #f4f9ff;
  font-size: 27px;
  font-weight: 600;
  letter-spacing: 1.5px;
}

.auth-tip {
  margin: 14px 0 24px;
  color: #98b3ce;
  font-size: 13px;
  line-height: 1.8;
}

.auth-form {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.auth-form label {
  display: flex;
  flex-direction: column;
  gap: 8px;
  color: #a9c1d9;
  font-size: 13px;
}

.auth-form input {
  height: 44px;
  padding: 0 14px;
  border: 1px solid rgba(94, 148, 204, 0.45);
  border-radius: 9px;
  outline: 0;
  background: rgba(5, 18, 35, 0.66);
  color: #ecf5ff;
  font: inherit;
  font-size: 14px;
}

.auth-form input:focus {
  border-color: rgba(102, 187, 244, 0.9);
  box-shadow: 0 0 0 2px rgba(57, 141, 221, 0.15);
}

.auth-primary {
  height: 46px;
  margin-top: 6px;
  border: 1px solid rgba(113, 194, 255, 0.82);
  border-radius: 10px;
  background: linear-gradient(180deg, #1f7bdb, #0c4d9f);
  color: #f2f9ff;
  font: inherit;
  font-size: 16px;
  letter-spacing: 2px;
  cursor: pointer;
}

.auth-primary:disabled {
  opacity: 0.65;
  cursor: wait;
}

.auth-foot {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-top: 22px;
  padding-top: 16px;
  border-top: 1px solid rgba(85, 133, 184, 0.22);
  color: #7f9bb8;
  font-size: 12px;
}

.auth-foot button {
  border: 0;
  background: transparent;
  color: #a9d5ff;
  font: inherit;
  cursor: pointer;
}
</style>

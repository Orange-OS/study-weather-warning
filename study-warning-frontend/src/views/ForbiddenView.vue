<script setup>
import { useRouter } from 'vue-router'
import ConsoleIcon from '../components/console/ConsoleIcon.vue'
import { logout } from '../auth/session'
import { confirmLogout } from '../auth/logoutFlow'

const router = useRouter()

async function signOut() {
  if (!(await confirmLogout())) return
  await logout()
  await router.replace({ name: 'login' })
}
</script>

<template>
  <div class="forbidden-page">
    <section class="forbidden-card">
      <span class="forbidden-code">403</span>
      <ConsoleIcon name="lock" :size="34" :stroke-width="1.4" />
      <h1>没有访问权限</h1>
      <p>当前账号未被授予该页面或该操作所需的权限。如需开通，请联系系统管理员。</p>
      <div class="forbidden-actions">
        <button class="primary" type="button" @click="router.replace({ name: 'admin-workbench' })">返回工作台</button>
        <button type="button" @click="signOut">退出登录</button>
      </div>
    </section>
  </div>
</template>

<style scoped>
.forbidden-page {
  position: fixed;
  inset: 0;
  display: grid;
  place-items: center;
  padding: 24px;
  background:
    radial-gradient(55% 55% at 50% 42%, rgba(28, 74, 134, 0.42), transparent 72%),
    #040b16;
  color: #dcebfa;
  font-family: "MiSans", "PingFang SC", "Microsoft YaHei", "Segoe UI", sans-serif;
}

.forbidden-card {
  position: relative;
  width: min(520px, 100%);
  padding: 44px 42px 38px;
  border: 1px solid rgba(96, 164, 230, 0.42);
  border-radius: 18px;
  background: linear-gradient(180deg, rgba(11, 33, 63, 0.94), rgba(5, 16, 32, 0.96));
  box-shadow: 0 24px 64px rgba(0, 0, 0, 0.5);
  text-align: center;
}

.forbidden-code {
  position: absolute;
  right: 28px;
  top: 18px;
  color: rgba(128, 182, 235, 0.16);
  font-family: "Bahnschrift", "DIN Alternate", "Segoe UI", sans-serif;
  font-size: 62px;
  font-weight: 600;
  line-height: 1;
}

h1 {
  margin: 20px 0 10px;
  color: #f4f9ff;
  font-size: 25px;
  font-weight: 600;
  letter-spacing: 1.4px;
}

p {
  margin: 0;
  color: #95b0cb;
  font-size: 13.5px;
  line-height: 1.9;
}

.forbidden-actions {
  display: flex;
  justify-content: center;
  gap: 12px;
  margin-top: 28px;
}

button {
  height: 40px;
  padding: 0 22px;
  border: 1px solid rgba(96, 176, 246, 0.55);
  border-radius: 9px;
  background: rgba(12, 46, 96, 0.4);
  color: #dcefff;
  font: inherit;
  font-size: 14px;
  cursor: pointer;
}

button.primary {
  border-color: rgba(114, 192, 255, 0.82);
  background: linear-gradient(180deg, #1f7bdb, #0c4d9f);
}
</style>

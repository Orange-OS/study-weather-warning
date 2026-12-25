<script setup>
import { onMounted, reactive, ref } from 'vue'
import { userApi } from '../../api/system'
import { authState, can } from '../../auth/session'
import { confirmAction } from '../../composables/useConfirm'
import { notify, notifyError } from '../../composables/useNotice'

const session = authState()
const currentUserId = () => session.user?.id

const rows = ref([])
const total = ref(0)
const page = ref(1)
const pageSize = 10
const keyword = ref('')
const loading = ref(false)

const userDialogVisible = ref(false)
const editingId = ref(null)
const userForm = reactive({
  username: '',
  nickname: '',
  password: '',
  enabled: true
})
const saving = ref(false)

const roleDialogVisible = ref(false)
const roleTarget = ref(null)
const roleOptions = ref([])
const selectedRoleIds = ref([])
const roleSaving = ref(false)

const passwordDialogVisible = ref(false)
const passwordTarget = ref(null)
const passwordForm = reactive({ newPassword: '', confirmPassword: '' })
const passwordSaving = ref(false)

async function load() {
  loading.value = true
  try {
    const data = await userApi.page({ keyword: keyword.value.trim(), page: page.value, size: pageSize })
    rows.value = Array.isArray(data?.records) ? data.records : []
    total.value = Number(data?.total || 0)
  } catch (err) {
    notifyError(err, '用户列表加载失败')
  } finally {
    loading.value = false
  }
}

function search() {
  page.value = 1
  load()
}

function openCreate() {
  editingId.value = null
  userForm.username = ''
  userForm.nickname = ''
  userForm.password = ''
  userForm.enabled = true
  userDialogVisible.value = true
}

function openEdit(row) {
  editingId.value = row.id
  userForm.username = row.username
  userForm.nickname = row.nickname
  userForm.password = ''
  userForm.enabled = row.enabled === 1
  userDialogVisible.value = true
}

async function saveUser() {
  if (saving.value) return
  if (!editingId.value) {
    if (!/^[A-Za-z0-9_.-]{3,32}$/.test(userForm.username.trim())) {
      return notify('账号需为 3-32 位字母、数字、下划线、点或短横线', 'error')
    }
    if (!isValidPassword(userForm.password)) {
      return notify('初始密码需为 8-64 位，且同时包含字母和数字', 'error')
    }
  }
  if (!userForm.nickname.trim()) return notify('请输入显示名称', 'error')
  saving.value = true
  try {
    if (editingId.value) {
      await userApi.update(editingId.value, {
        nickname: userForm.nickname.trim(),
        enabled: userForm.enabled
      })
      notify('用户信息已保存', 'success')
    } else {
      await userApi.create({
        username: userForm.username.trim(),
        password: userForm.password,
        nickname: userForm.nickname.trim(),
        enabled: userForm.enabled
      })
      notify('用户已创建，首次登录需要修改密码', 'success')
    }
    userDialogVisible.value = false
    await load()
  } catch (err) {
    notifyError(err, '保存用户失败')
  } finally {
    saving.value = false
  }
}

async function openRoles(row) {
  roleTarget.value = row
  selectedRoleIds.value = (row.roles || []).map((role) => role.id)
  roleDialogVisible.value = true
  try {
    roleOptions.value = await userApi.roleOptions()
  } catch (err) {
    notifyError(err, '角色选项加载失败')
  }
}

async function saveRoles() {
  if (roleSaving.value || !roleTarget.value) return
  roleSaving.value = true
  try {
    await userApi.assignRoles(roleTarget.value.id, selectedRoleIds.value)
    notify('用户角色已更新', 'success')
    roleDialogVisible.value = false
    await load()
  } catch (err) {
    notifyError(err, '分配角色失败')
  } finally {
    roleSaving.value = false
  }
}

function openPassword(row) {
  passwordTarget.value = row
  passwordForm.newPassword = ''
  passwordForm.confirmPassword = ''
  passwordDialogVisible.value = true
}

async function savePassword() {
  if (passwordSaving.value || !passwordTarget.value) return
  if (!isValidPassword(passwordForm.newPassword)) {
    return notify('新密码需为 8-64 位，且同时包含字母和数字', 'error')
  }
  if (passwordForm.newPassword !== passwordForm.confirmPassword) {
    return notify('两次输入的新密码不一致', 'error')
  }
  passwordSaving.value = true
  try {
    await userApi.resetPassword(passwordTarget.value.id, passwordForm.newPassword)
    notify('密码已重置，该用户的登录会话已失效', 'success')
    passwordDialogVisible.value = false
  } catch (err) {
    notifyError(err, '重置密码失败')
  } finally {
    passwordSaving.value = false
  }
}

async function removeUser(row) {
  const confirmed = await confirmAction({
    title: '删除用户',
    message: `确定删除用户「${row.nickname || row.username}」吗？该操作不可撤销。`,
    confirmText: '删除',
    tone: 'danger'
  })
  if (!confirmed) return
  try {
    await userApi.remove(row.id)
    notify('用户已删除', 'success')
    if (rows.value.length === 1 && page.value > 1) page.value -= 1
    await load()
  } catch (err) {
    notifyError(err, '删除用户失败')
  }
}

function isValidPassword(value) {
  return (
    typeof value === 'string' &&
    value.length >= 8 &&
    value.length <= 64 &&
    /[A-Za-z]/.test(value) &&
    /\d/.test(value)
  )
}

onMounted(load)
</script>

<template>
  <div class="mgmt-page">
    <div class="mgmt-toolbar">
      <div class="mgmt-summary">
        共 <strong>{{ total }}</strong> 个账号
        <span v-if="loading"> · 加载中…</span>
      </div>
      <div class="mgmt-actions">
        <el-input
          v-model="keyword"
          clearable
          placeholder="按账号或显示名称搜索"
          @keyup.enter="search"
          @clear="search"
        />
        <el-button @click="search">搜索</el-button>
        <el-button v-if="can('system:user:create')" type="primary" @click="openCreate">
          新增用户
        </el-button>
      </div>
    </div>

    <div class="mgmt-card">
      <div class="mgmt-table-wrap">
        <el-table :data="rows" height="100%">
          <el-table-column label="账号" min-width="140">
            <template #default="{ row }">
              <span class="mgmt-code">{{ row.username }}</span>
            </template>
          </el-table-column>
          <el-table-column prop="nickname" label="显示名称" min-width="120" />
          <el-table-column label="角色" min-width="200">
            <template #default="{ row }">
              <template v-if="row.roles?.length">
                <span
                  v-for="role in row.roles"
                  :key="role.id"
                  class="mgmt-tag is-info"
                  style="margin: 2px 5px 2px 0"
                >
                  {{ role.name }}
                </span>
              </template>
              <span v-else>—</span>
            </template>
          </el-table-column>
          <el-table-column label="状态" width="88">
            <template #default="{ row }">
              <span class="mgmt-tag" :class="{ 'is-off': row.enabled !== 1 }">
                {{ row.enabled === 1 ? '启用' : '停用' }}
              </span>
            </template>
          </el-table-column>
          <el-table-column label="密码状态" width="110">
            <template #default="{ row }">
              <span v-if="row.mustChangePassword" class="mgmt-tag is-warn">待修改</span>
              <span v-else class="mgmt-tag">已设置</span>
            </template>
          </el-table-column>
          <el-table-column label="最后登录" min-width="160">
            <template #default="{ row }">
              {{ row.lastLoginAt ? String(row.lastLoginAt).replace('T', ' ') : '—' }}
            </template>
          </el-table-column>
          <el-table-column label="操作" width="290" fixed="right">
            <template #default="{ row }">
              <div style="display: flex; align-items: center; gap: 2px; flex-wrap: wrap">
                <el-button v-if="can('system:user:update')" link type="primary" size="small" @click="openEdit(row)">
                  编辑
                </el-button>
                <el-button
                  v-if="can('system:user:assign-role')"
                  link
                  type="primary"
                  size="small"
                  @click="openRoles(row)"
                >
                  角色
                </el-button>
                <el-button
                  v-if="can('system:user:reset-password') && row.id !== currentUserId()"
                  link
                  type="primary"
                  size="small"
                  @click="openPassword(row)"
                >
                  重置密码
                </el-button>
                <el-button
                  v-if="can('system:user:delete') && row.id !== currentUserId()"
                  link
                  type="danger"
                  size="small"
                  @click="removeUser(row)"
                >
                  删除
                </el-button>
                <span v-if="row.id === currentUserId()" class="mgmt-tag">当前</span>
              </div>
            </template>
          </el-table-column>
        </el-table>
      </div>
      <div v-if="total > 0" class="mgmt-footer">
        <el-pagination
          v-model:current-page="page"
          :page-size="pageSize"
          :total="total"
          layout="prev, pager, next"
          size="small"
          background
          @current-change="load"
        />
      </div>
    </div>

    <el-dialog
      v-model="userDialogVisible"
      :title="editingId ? '编辑用户' : '新增用户'"
      width="480px"
      class="mgmt-dialog"
      :lock-scroll="false"
      append-to-body
    >
      <el-form label-width="88px" @submit.prevent>
        <el-form-item label="账号">
          <el-input v-model="userForm.username" :disabled="Boolean(editingId)" maxlength="32" />
        </el-form-item>
        <el-form-item v-if="!editingId" label="初始密码">
          <el-input
            v-model="userForm.password"
            type="password"
            show-password
            maxlength="64"
            placeholder="8-64 位，同时包含字母和数字"
          />
        </el-form-item>
        <el-form-item label="显示名称">
          <el-input v-model="userForm.nickname" maxlength="64" />
        </el-form-item>
        <el-form-item label="是否启用">
          <el-switch
            v-model="userForm.enabled"
            :disabled="Boolean(editingId) && editingId === currentUserId()"
          />
        </el-form-item>
        <p v-if="!editingId" class="mgmt-form-tip" style="margin-left: 88px">
          新用户首次登录必须修改初始密码。
        </p>
      </el-form>
      <template #footer>
        <el-button @click="userDialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="saveUser">保存</el-button>
      </template>
    </el-dialog>

    <el-dialog
      v-model="roleDialogVisible"
      :title="`分配角色 · ${roleTarget?.nickname || ''}`"
      width="520px"
      class="mgmt-dialog"
      :lock-scroll="false"
      append-to-body
    >
      <p class="mgmt-form-tip">账号的角色变更在下一次请求时立即影响菜单和接口权限。</p>
      <div v-if="roleOptions.length" class="mgmt-check-list">
        <label v-for="role in roleOptions" :key="role.id" class="mgmt-check-item">
          <input v-model="selectedRoleIds" type="checkbox" :value="role.id" />
          <span>{{ role.name }}</span>
          <span class="mgmt-code">{{ role.code }}</span>
        </label>
      </div>
      <p v-else class="mgmt-form-tip">暂无可选角色。</p>
      <template #footer>
        <el-button @click="roleDialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="roleSaving" @click="saveRoles">保存</el-button>
      </template>
    </el-dialog>

    <el-dialog
      v-model="passwordDialogVisible"
      :title="`重置密码 · ${passwordTarget?.nickname || ''}`"
      width="460px"
      class="mgmt-dialog"
      :lock-scroll="false"
      append-to-body
    >
      <p class="mgmt-form-tip">
        重置后该用户全部登录会话立即失效，下次登录必须再次修改密码。
      </p>
      <el-form label-width="92px" @submit.prevent>
        <el-form-item label="新密码">
          <el-input v-model="passwordForm.newPassword" type="password" show-password maxlength="64" />
        </el-form-item>
        <el-form-item label="确认新密码">
          <el-input v-model="passwordForm.confirmPassword" type="password" show-password maxlength="64" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="passwordDialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="passwordSaving" @click="savePassword">确认重置</el-button>
      </template>
    </el-dialog>
  </div>
</template>

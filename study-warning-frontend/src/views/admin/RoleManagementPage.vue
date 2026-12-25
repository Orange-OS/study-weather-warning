<script setup>
import { computed, nextTick, onMounted, reactive, ref } from 'vue'
import { roleApi } from '../../api/system'
import { can } from '../../auth/session'
import { confirmAction } from '../../composables/useConfirm'
import { notify, notifyError } from '../../composables/useNotice'

const roles = ref([])
const loading = ref(false)

const roleDialogVisible = ref(false)
const editingRole = ref(null)
const roleForm = reactive({
  code: '',
  name: '',
  sortNo: 0,
  enabled: true
})
const savingRole = ref(false)

const assignVisible = ref(false)
const assignTarget = ref(null)
const menuOptions = ref([])
const permissionOptions = ref([])
const menuTreeRef = ref(null)
const selectedMenuIds = ref([])
const selectedPermissionIds = ref([])
const assignLoading = ref(false)
const assignSaving = ref(false)

const permissionGroups = computed(() => {
  const groups = new Map()
  permissionOptions.value.forEach((permission) => {
    const key = permission.module || '未分组'
    if (!groups.has(key)) groups.set(key, [])
    groups.get(key).push(permission)
  })
  return [...groups.entries()].map(([module, permissions]) => ({ module, permissions }))
})

async function load() {
  loading.value = true
  try {
    const data = await roleApi.list()
    roles.value = Array.isArray(data) ? data : []
  } catch (err) {
    notifyError(err, '角色列表加载失败')
  } finally {
    loading.value = false
  }
}

function openCreate() {
  editingRole.value = null
  roleForm.code = ''
  roleForm.name = ''
  roleForm.sortNo = 0
  roleForm.enabled = true
  roleDialogVisible.value = true
}

function openEdit(row) {
  editingRole.value = row
  roleForm.code = row.code
  roleForm.name = row.name
  roleForm.sortNo = row.sortNo ?? 0
  roleForm.enabled = row.enabled === 1
  roleDialogVisible.value = true
}

async function saveRole() {
  if (savingRole.value) return
  if (!editingRole.value && !/^[a-z][a-z0-9_.-]{1,63}$/.test(roleForm.code.trim())) {
    return notify('角色编码需以小写字母开头，只含小写字母、数字、下划线、点或短横线', 'error')
  }
  if (!roleForm.name.trim()) return notify('请输入角色名称', 'error')
  savingRole.value = true
  try {
    if (editingRole.value) {
      await roleApi.update(editingRole.value.id, {
        name: roleForm.name.trim(),
        sortNo: Number(roleForm.sortNo) || 0,
        enabled: roleForm.enabled
      })
      notify('角色信息已保存', 'success')
    } else {
      await roleApi.create({
        code: roleForm.code.trim(),
        name: roleForm.name.trim(),
        sortNo: Number(roleForm.sortNo) || 0,
        enabled: roleForm.enabled
      })
      notify('角色已创建，请继续分配菜单与权限', 'success')
    }
    roleDialogVisible.value = false
    await load()
  } catch (err) {
    notifyError(err, '保存角色失败')
  } finally {
    savingRole.value = false
  }
}

async function loadOptions() {
  if (menuOptions.value.length && permissionOptions.value.length) return
  const [menus, permissions] = await Promise.all([
    roleApi.menuOptions(),
    roleApi.permissionOptions()
  ])
  menuOptions.value = Array.isArray(menus) ? menus : []
  permissionOptions.value = Array.isArray(permissions) ? permissions : []
}

async function openAssign(row) {
  if (row.builtin) {
    notify('超级管理员自动拥有全部菜单和权限，无需手工分配', 'info')
    return
  }
  assignTarget.value = row
  selectedMenuIds.value = [...(row.menuIds || [])]
  selectedPermissionIds.value = [...(row.permissionIds || [])]
  assignVisible.value = true
  assignLoading.value = true
  try {
    await loadOptions()
    await nextTick()
    menuTreeRef.value?.setCheckedKeys(selectedMenuIds.value)
  } catch (err) {
    notifyError(err, '授予选项加载失败')
  } finally {
    assignLoading.value = false
  }
}

async function saveAssign() {
  if (assignSaving.value || !assignTarget.value) return
  const checkedMenus = menuTreeRef.value ? menuTreeRef.value.getCheckedKeys() : selectedMenuIds.value
  assignSaving.value = true
  try {
    await roleApi.assignMenus(assignTarget.value.id, checkedMenus)
    await roleApi.assignPermissions(assignTarget.value.id, selectedPermissionIds.value)
    notify('角色授权已更新', 'success')
    assignVisible.value = false
    await load()
  } catch (err) {
    notifyError(err, '保存角色授权失败')
    await load()
  } finally {
    assignSaving.value = false
  }
}

async function removeRole(row) {
  const confirmed = await confirmAction({
    title: '删除角色',
    message: `确定删除角色「${row.name}」吗？该操作不可撤销。`,
    confirmText: '删除',
    tone: 'danger'
  })
  if (!confirmed) return
  try {
    await roleApi.remove(row.id)
    notify('角色已删除', 'success')
    await load()
  } catch (err) {
    notifyError(err, '删除角色失败')
  }
}

onMounted(load)
</script>

<template>
  <div class="mgmt-page">
    <div class="mgmt-toolbar">
      <div class="mgmt-summary">
        共 <strong>{{ roles.length }}</strong> 个角色
        <span v-if="loading"> · 加载中…</span>
      </div>
      <div class="mgmt-actions">
        <el-button v-if="can('system:role:create')" type="primary" @click="openCreate">新增角色</el-button>
      </div>
    </div>

    <div class="mgmt-card">
      <div class="mgmt-table-wrap">
        <el-table :data="roles" height="100%">
          <el-table-column prop="name" label="角色名称" min-width="160" />
          <el-table-column label="角色编码" min-width="170">
            <template #default="{ row }">
              <span class="mgmt-code">{{ row.code }}</span>
            </template>
          </el-table-column>
          <el-table-column label="类型" width="100">
            <template #default="{ row }">
              <span v-if="row.builtin" class="mgmt-tag is-warn">内置</span>
              <span v-else class="mgmt-tag is-info">自定义</span>
            </template>
          </el-table-column>
          <el-table-column label="状态" width="90">
            <template #default="{ row }">
              <span class="mgmt-tag" :class="{ 'is-off': row.enabled !== 1 }">
                {{ row.enabled === 1 ? '启用' : '停用' }}
              </span>
            </template>
          </el-table-column>
          <el-table-column prop="sortNo" label="排序" width="80" />
          <el-table-column label="已授菜单 / 权限" width="160">
            <template #default="{ row }">
              {{ row.menuIds?.length || 0 }} / {{ row.permissionIds?.length || 0 }}
            </template>
          </el-table-column>
          <el-table-column label="操作" width="220" fixed="right">
            <template #default="{ row }">
              <div style="display: flex; align-items: center; gap: 2px">
                <el-button v-if="can('system:role:update')" link type="primary" size="small" @click="openEdit(row)">
                  编辑
                </el-button>
                <el-button
                  v-if="can('system:role:assign') && !row.builtin"
                  link
                  type="primary"
                  size="small"
                  @click="openAssign(row)"
                >
                  授权
                </el-button>
                <span v-if="row.builtin" class="mgmt-form-tip" style="margin: 0 0 0 6px">自动全量</span>
                <el-button
                  v-if="can('system:role:delete') && !row.builtin"
                  link
                  type="danger"
                  size="small"
                  @click="removeRole(row)"
                >
                  删除
                </el-button>
              </div>
            </template>
          </el-table-column>
        </el-table>
      </div>
    </div>

    <el-dialog
      v-model="roleDialogVisible"
      :title="editingRole ? '编辑角色' : '新增角色'"
      width="480px"
      class="mgmt-dialog"
      :lock-scroll="false"
      append-to-body
    >
      <el-form label-width="88px" @submit.prevent>
        <el-form-item label="角色编码">
          <el-input v-model="roleForm.code" :disabled="Boolean(editingRole)" maxlength="64" />
        </el-form-item>
        <el-form-item label="角色名称">
          <el-input v-model="roleForm.name" maxlength="64" />
        </el-form-item>
        <el-form-item label="排序号">
          <el-input-number v-model="roleForm.sortNo" :min="0" :max="9999" />
        </el-form-item>
        <el-form-item label="是否启用">
          <el-switch v-model="roleForm.enabled" :disabled="editingRole?.builtin" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="roleDialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="savingRole" @click="saveRole">保存</el-button>
      </template>
    </el-dialog>

    <el-dialog
      v-model="assignVisible"
      :title="`角色授权 · ${assignTarget?.name || ''}`"
      width="920px"
      class="mgmt-dialog"
      :lock-scroll="false"
      append-to-body
    >
      <p class="mgmt-form-tip">
        菜单只控制导航与页面准入，权限才控制接口和按钮。两者需要分别勾选。
      </p>
      <div v-if="assignLoading" class="mgmt-loading">加载菜单与权限选项…</div>
      <div v-else class="mgmt-assign-grid">
        <section class="mgmt-assign-column">
          <h3>菜单</h3>
          <el-tree
            ref="menuTreeRef"
            :data="menuOptions"
            node-key="id"
            :props="{ label: 'name', children: 'children' }"
            show-checkbox
            check-strictly
            default-expand-all
          >
            <template #default="{ data }">
              <span class="mgmt-tree-node">
                <span>{{ data.name }}</span>
                <span v-if="data.scope" class="mgmt-tag is-info">{{ data.scope }}</span>
                <span v-if="data.enabled === 0" class="mgmt-tag is-off">停用</span>
                <span v-if="data.routeName" class="node-route">{{ data.routeName }}</span>
                <span v-else class="node-route">
                  {{ data.scope === 'SCREEN' ? '大屏入口' : '目录' }}
                </span>
              </span>
            </template>
          </el-tree>
        </section>
        <section class="mgmt-assign-column">
          <h3>权限</h3>
          <div v-if="permissionGroups.length" class="mgmt-permission-groups">
            <div v-for="group in permissionGroups" :key="group.module" class="mgmt-permission-group">
              <h4>{{ group.module }}</h4>
              <div class="mgmt-check-list">
                <label
                  v-for="permission in group.permissions"
                  :key="permission.id"
                  class="mgmt-check-item"
                  :title="permission.description || permission.code"
                >
                  <input
                    v-model="selectedPermissionIds"
                    type="checkbox"
                    :value="permission.id"
                  />
                  <span>{{ permission.name }}</span>
                  <span v-if="permission.enabled === 0" class="mgmt-tag is-off">停用</span>
                </label>
              </div>
            </div>
          </div>
          <p v-else class="mgmt-form-tip">暂无可分配权限。</p>
        </section>
      </div>
      <template #footer>
        <el-button @click="assignVisible = false">取消</el-button>
        <el-button type="primary" :loading="assignSaving" @click="saveAssign">保存授权</el-button>
      </template>
    </el-dialog>
  </div>
</template>

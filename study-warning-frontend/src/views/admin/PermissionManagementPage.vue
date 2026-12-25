<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { permissionApi } from '../../api/system'
import { can } from '../../auth/session'
import { confirmAction } from '../../composables/useConfirm'
import { notify, notifyError } from '../../composables/useNotice'

const permissions = ref([])
const loading = ref(false)
const keyword = ref('')
const moduleFilter = ref('')

const dialogVisible = ref(false)
const editingPermission = ref(null)
const form = reactive({
  code: '',
  name: '',
  module: '',
  description: '',
  sortNo: 0,
  enabled: true
})
const saving = ref(false)

const modules = computed(() => [...new Set(permissions.value.map((item) => item.module).filter(Boolean))])

const filtered = computed(() => {
  const kw = keyword.value.trim().toLowerCase()
  return permissions.value.filter((item) => {
    if (moduleFilter.value && item.module !== moduleFilter.value) return false
    if (!kw) return true
    return [item.code, item.name, item.description || ''].some((value) =>
      String(value).toLowerCase().includes(kw)
    )
  })
})

async function load() {
  loading.value = true
  try {
    const data = await permissionApi.list()
    permissions.value = Array.isArray(data) ? data : []
  } catch (err) {
    notifyError(err, '权限列表加载失败')
  } finally {
    loading.value = false
  }
}

function openCreate() {
  editingPermission.value = null
  form.code = ''
  form.name = ''
  form.module = ''
  form.description = ''
  form.sortNo = 0
  form.enabled = true
  dialogVisible.value = true
}

function openEdit(row) {
  editingPermission.value = row
  form.code = row.code
  form.name = row.name
  form.module = row.module
  form.description = row.description || ''
  form.sortNo = row.sortNo ?? 0
  form.enabled = row.enabled === 1
  dialogVisible.value = true
}

async function save() {
  if (saving.value) return
  if (!editingPermission.value && !/^[a-z][a-z0-9_-]*(:[a-z][a-z0-9_-]*)+$/.test(form.code.trim())) {
    return notify('权限标识格式应为 模块:资源:操作，如 system:user:query', 'error')
  }
  if (!form.name.trim()) return notify('请输入权限名称', 'error')
  if (!form.module.trim()) return notify('请输入所属模块', 'error')
  const payload = {
    name: form.name.trim(),
    module: form.module.trim(),
    description: form.description.trim() || null,
    sortNo: Number(form.sortNo) || 0,
    enabled: form.enabled
  }
  saving.value = true
  try {
    if (editingPermission.value) {
      await permissionApi.update(editingPermission.value.id, payload)
      notify('权限已保存', 'success')
    } else {
      await permissionApi.create({ ...payload, code: form.code.trim() })
      notify('权限已创建', 'success')
    }
    dialogVisible.value = false
    await load()
  } catch (err) {
    notifyError(err, '保存权限失败')
  } finally {
    saving.value = false
  }
}

async function removePermission(row) {
  const confirmed = await confirmAction({
    title: '删除权限',
    message: `确定删除权限「${row.name}」吗？该操作不可撤销。`,
    confirmText: '删除',
    tone: 'danger'
  })
  if (!confirmed) return
  try {
    await permissionApi.remove(row.id)
    notify('权限已删除', 'success')
    await load()
  } catch (err) {
    notifyError(err, '删除权限失败')
  }
}

onMounted(load)
</script>

<template>
  <div class="mgmt-page">
    <div class="mgmt-toolbar">
      <div class="mgmt-summary">
        共 <strong>{{ permissions.length }}</strong> 项权限，当前显示 {{ filtered.length }} 项
        <span v-if="loading"> · 加载中…</span>
      </div>
      <div class="mgmt-actions">
        <el-select v-model="moduleFilter" clearable placeholder="全部模块" style="width: 150px">
          <el-option v-for="item in modules" :key="item" :label="item" :value="item" />
        </el-select>
        <el-input v-model="keyword" clearable placeholder="搜索标识或名称" />
        <el-button v-if="can('system:permission:create')" type="primary" @click="openCreate">
          新增权限
        </el-button>
      </div>
    </div>

    <div class="mgmt-card">
      <div class="mgmt-table-wrap">
        <el-table :data="filtered" height="100%">
          <el-table-column label="权限标识" min-width="230">
            <template #default="{ row }">
              <span class="mgmt-code">{{ row.code }}</span>
            </template>
          </el-table-column>
          <el-table-column prop="name" label="权限名称" min-width="130" />
          <el-table-column prop="module" label="所属模块" min-width="110" />
          <el-table-column label="说明" min-width="220">
            <template #default="{ row }">{{ row.description || '—' }}</template>
          </el-table-column>
          <el-table-column prop="sortNo" label="排序" width="76" />
          <el-table-column label="状态" width="88">
            <template #default="{ row }">
              <span class="mgmt-tag" :class="{ 'is-off': row.enabled !== 1 }">
                {{ row.enabled === 1 ? '启用' : '停用' }}
              </span>
            </template>
          </el-table-column>
          <el-table-column label="操作" width="140" fixed="right">
            <template #default="{ row }">
              <el-button
                v-if="can('system:permission:update')"
                link
                type="primary"
                size="small"
                @click="openEdit(row)"
              >
                编辑
              </el-button>
              <el-button
                v-if="can('system:permission:delete')"
                link
                type="danger"
                size="small"
                @click="removePermission(row)"
              >
                删除
              </el-button>
            </template>
          </el-table-column>
        </el-table>
      </div>
    </div>

    <el-dialog
      v-model="dialogVisible"
      :title="editingPermission ? '编辑权限' : '新增权限'"
      width="500px"
      class="mgmt-dialog"
      :lock-scroll="false"
      append-to-body
    >
      <p class="mgmt-form-tip">权限标识创建后不可修改，后端接口和前端按钮通过它校验权限。</p>
      <el-form label-width="88px" @submit.prevent>
        <el-form-item label="权限标识">
          <el-input v-model="form.code" :disabled="Boolean(editingPermission)" maxlength="100" />
        </el-form-item>
        <el-form-item label="权限名称">
          <el-input v-model="form.name" maxlength="64" />
        </el-form-item>
        <el-form-item label="所属模块">
          <el-input v-model="form.module" maxlength="64" placeholder="如 用户管理" />
        </el-form-item>
        <el-form-item label="说明">
          <el-input v-model="form.description" type="textarea" :rows="3" maxlength="255" show-word-limit />
        </el-form-item>
        <el-form-item label="排序号">
          <el-input-number v-model="form.sortNo" :min="0" :max="9999" />
        </el-form-item>
        <el-form-item label="是否启用">
          <el-switch v-model="form.enabled" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="save">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>

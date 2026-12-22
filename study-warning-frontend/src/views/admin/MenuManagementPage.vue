<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import ConsoleIcon from '../../components/console/ConsoleIcon.vue'
import { menuApi } from '../../api/system'
import { can } from '../../auth/session'
import { notify, notifyError } from '../../composables/useNotice'
import { MENU_ICON_OPTIONS, PAGE_ROUTE_OPTIONS, SCREEN_ROUTE_OPTIONS } from '../../config/routeOptions'

const menuTree = ref([])
const loading = ref(false)
const treeKey = ref(0)
const activeScope = ref('ADMIN')

const dialogVisible = ref(false)
const editingMenu = ref(null)
const form = reactive({
  code: '',
  parentId: 0,
  scope: 'ADMIN',
  name: '',
  routeName: '',
  icon: '',
  sortNo: 0,
  enabled: true
})
const saving = ref(false)

function flatten(nodes, trail = [], result = []) {
  ;(nodes || []).forEach((node) => {
    const path = [...trail, node.name]
    result.push({ node, path })
    if (node.children?.length) flatten(node.children, path, result)
  })
  return result
}

function countNodes(nodes) {
  return (nodes || []).reduce((sum, node) => sum + 1 + countNodes(node.children), 0)
}

const allMenus = computed(() => flatten(menuTree.value))

const scopeTabs = computed(() => [
  {
    value: 'ADMIN',
    label: '后台菜单',
    count: countNodes(menuTree.value.filter((node) => node.scope === 'ADMIN'))
  },
  {
    value: 'SCREEN',
    label: '大屏菜单',
    count: countNodes(menuTree.value.filter((node) => node.scope === 'SCREEN'))
  }
])

const routeOptions = computed(() =>
  form.scope === 'SCREEN' ? SCREEN_ROUTE_OPTIONS : PAGE_ROUTE_OPTIONS
)

const newRootLabel = computed(() => {
  return activeScope.value === 'SCREEN' ? '新增大屏菜单' : '新增后台根菜单'
})

const activeTree = computed(() =>
  menuTree.value.filter((node) => node.scope === activeScope.value)
)

const parentOptions = computed(() => {
  const excluded = new Set()
  if (editingMenu.value) {
    excluded.add(editingMenu.value.id)
    const collect = (node) => {
      ;(node.children || []).forEach((child) => {
        excluded.add(child.id)
        collect(child)
      })
    }
    collect(editingMenu.value)
  }
  const options = [{ value: 0, label: '（无父级 / 根目录）' }]
  allMenus.value.forEach(({ node, path }) => {
    if (node.routeName) return
    if (node.scope !== form.scope) return
    if (excluded.has(node.id)) return
    options.push({ value: node.id, label: path.join(' / ') })
  })
  return options
})

async function load() {
  loading.value = true
  try {
    const data = await menuApi.tree()
    menuTree.value = Array.isArray(data) ? data : []
    treeKey.value += 1
  } catch (err) {
    notifyError(err, '菜单树加载失败')
  } finally {
    loading.value = false
  }
}

function switchScope(scope) {
  activeScope.value = scope
}

function openCreate(parent) {
  editingMenu.value = null
  form.code = ''
  form.parentId = parent?.id || 0
  form.scope = parent?.scope || activeScope.value
  form.name = ''
  form.routeName = ''
  form.icon = ''
  form.sortNo = 0
  form.enabled = true
  dialogVisible.value = true
}

function openEdit(node) {
  editingMenu.value = node
  form.code = node.code
  form.parentId = node.parentId || 0
  form.scope = node.scope
  form.name = node.name
  form.routeName = node.routeName || ''
  form.icon = node.icon || ''
  form.sortNo = node.sortNo ?? 0
  form.enabled = node.enabled !== 0
  dialogVisible.value = true
}

function onScopeChange() {
  form.parentId = 0
}

async function saveMenu() {
  if (saving.value) return
  if (!editingMenu.value && !/^[a-z][a-z0-9_.-]{1,99}$/.test(form.code.trim())) {
    return notify('菜单编码需以小写字母开头，只含小写字母、数字、下划线、点或短横线', 'error')
  }
  if (!form.name.trim()) return notify('请输入菜单名称', 'error')
  const payload = {
    name: form.name.trim(),
    parentId: form.parentId || 0,
    icon: form.icon?.trim() || null,
    sortNo: Number(form.sortNo) || 0,
    enabled: form.enabled
  }
  saving.value = true
  try {
    if (editingMenu.value) {
      await menuApi.update(editingMenu.value.id, payload)
      notify('菜单已保存', 'success')
    } else {
      await menuApi.create({
        ...payload,
        code: form.code.trim(),
        scope: form.scope,
        routeName: form.routeName || null
      })
      notify('菜单已创建', 'success')
    }
    dialogVisible.value = false
    await load()
  } catch (err) {
    notifyError(err, '保存菜单失败')
  } finally {
    saving.value = false
  }
}

async function removeMenu(node) {
  try {
    await menuApi.remove(node.id)
    notify('菜单已删除', 'success')
    await load()
  } catch (err) {
    notifyError(err, '删除菜单失败')
  }
}

onMounted(load)
</script>

<template>
  <div class="mgmt-page">
    <div class="mgmt-toolbar">
      <div class="menu-tabs" role="tablist" aria-label="菜单布局">
        <button
          v-for="tab in scopeTabs"
          :key="tab.value"
          type="button"
          role="tab"
          class="menu-tab"
          :class="{ active: activeScope === tab.value }"
          :aria-selected="activeScope === tab.value"
          @click="switchScope(tab.value)"
        >
          <span>{{ tab.label }}</span>
          <em>{{ tab.count }}</em>
        </button>
      </div>
      <div class="mgmt-actions">
        <el-button v-if="can('system:menu:create')" type="primary" @click="openCreate(null)">
          {{ newRootLabel }}
        </el-button>
      </div>
    </div>

    <div class="mgmt-card">
      <div class="mgmt-table-wrap">
        <el-table
          :key="`${activeScope}-${treeKey}`"
          :data="activeTree"
          row-key="id"
          :tree-props="{ children: 'children' }"
          default-expand-all
          height="100%"
          class="menu-tree-table"
        >
          <el-table-column label="菜单名称" min-width="250">
            <template #default="{ row }">
              <span class="menu-cell">
                <ConsoleIcon
                  :name="row.icon || (row.routeName ? 'file-text' : 'grid')"
                  :size="16"
                  :stroke-width="1.5"
                />
                <span class="menu-name">{{ row.name }}</span>
                <span v-if="row.scope !== 'SCREEN' && !row.routeName" class="mgmt-tag is-info">
                  目录
                </span>
                <span v-if="row.scope === 'SCREEN' && !row.routeName" class="mgmt-tag is-warn">
                  待接入
                </span>
              </span>
            </template>
          </el-table-column>
          <el-table-column label="菜单编码" min-width="165">
            <template #default="{ row }">
              <span class="mgmt-code">{{ row.code }}</span>
            </template>
          </el-table-column>
          <el-table-column label="页面路由" min-width="190">
            <template #default="{ row }">
              <span v-if="row.routeName" class="mgmt-code">{{ row.routeName }}</span>
              <span v-else class="menu-muted">—</span>
            </template>
          </el-table-column>
          <el-table-column prop="sortNo" label="排序" width="72" align="center" />
          <el-table-column label="状态" width="84" align="center">
            <template #default="{ row }">
              <span class="mgmt-tag" :class="{ 'is-off': row.enabled === 0 }">
                {{ row.enabled === 0 ? '停用' : '启用' }}
              </span>
            </template>
          </el-table-column>
          <el-table-column label="操作" width="205" fixed="right" align="right">
            <template #default="{ row }">
              <span class="menu-actions">
                <el-button
                  v-if="can('system:menu:create') && row.scope !== 'SCREEN' && !row.routeName"
                  link
                  type="primary"
                  size="small"
                  @click="openCreate(row)"
                >
                  子菜单
                </el-button>
                <el-button
                  v-if="can('system:menu:update')"
                  link
                  type="primary"
                  size="small"
                  @click="openEdit(row)"
                >
                  编辑
                </el-button>
                <el-popconfirm
                  v-if="can('system:menu:delete')"
                  title="确定删除这个菜单吗？"
                  @confirm="removeMenu(row)"
                >
                  <template #reference>
                    <el-button link type="danger" size="small">删除</el-button>
                  </template>
                </el-popconfirm>
              </span>
            </template>
          </el-table-column>
        </el-table>
      </div>
      <div class="mgmt-footer menu-footer">
        <span>
          当前布局共 <strong>{{ activeTree.length ? countNodes(activeTree) : 0 }}</strong> 个节点
          <span v-if="loading"> · 加载中…</span>
        </span>
        <span class="menu-footer-tip">菜单只控制导航可见性，接口权限请在角色管理中配置</span>
      </div>
    </div>

    <el-dialog
      v-model="dialogVisible"
      :title="editingMenu ? '编辑菜单' : '新增菜单'"
      width="680px"
      class="mgmt-dialog"
      append-to-body
    >
      <div class="menu-dialog-tip">
        <ConsoleIcon name="info" :size="16" :stroke-width="1.5" />
        <span>菜单只控制导航和页面准入，不能替代接口权限；页面菜单必须选择前端已经存在的静态路由。</span>
      </div>
      <el-form class="menu-form" label-position="top" @submit.prevent>
        <el-form-item label="菜单编码">
          <el-input v-model="form.code" :disabled="Boolean(editingMenu)" maxlength="100" />
        </el-form-item>
        <el-form-item label="所属布局">
          <el-select
            v-model="form.scope"
            :disabled="Boolean(editingMenu)"
            style="width: 100%"
            @change="onScopeChange"
          >
            <el-option label="后台 ADMIN" value="ADMIN" />
            <el-option label="大屏 SCREEN" value="SCREEN" />
          </el-select>
        </el-form-item>
        <el-form-item label="菜单名称" :class="{ 'menu-form-wide': form.scope === 'SCREEN' }">
          <el-input v-model="form.name" maxlength="64" />
        </el-form-item>
        <el-form-item v-if="form.scope !== 'SCREEN'" label="父级">
          <el-select v-model="form.parentId" style="width: 100%">
            <el-option
              v-for="option in parentOptions"
              :key="option.value"
              :label="option.label"
              :value="option.value"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="页面路由">
          <el-select
            v-model="form.routeName"
            clearable
            :disabled="Boolean(editingMenu)"
            placeholder="留空表示目录"
            style="width: 100%"
          >
            <el-option
              v-for="route in routeOptions"
              :key="route.value"
              :label="`${route.label}（${route.value}）`"
              :value="route.value"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="图标">
          <el-select
            v-model="form.icon"
            clearable
            filterable
            allow-create
            default-first-option
            placeholder="选择或输入图标名"
            style="width: 100%"
          >
            <el-option v-for="icon in MENU_ICON_OPTIONS" :key="icon" :label="icon" :value="icon" />
          </el-select>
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
        <el-button type="primary" :loading="saving" @click="saveMenu">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.menu-tabs {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  padding: 4px;
  border: 1px solid rgba(84, 141, 203, 0.28);
  border-radius: 10px;
  background: rgba(5, 16, 34, 0.6);
}

.menu-tab {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  height: 34px;
  padding: 0 15px;
  border: 1px solid transparent;
  border-radius: 7px;
  background: transparent;
  color: #93acc5;
  font: inherit;
  font-size: 14px;
  letter-spacing: 0.3px;
  cursor: pointer;
  transition: color 0.16s, background 0.16s, border-color 0.16s;
}

.menu-tab em {
  min-width: 20px;
  padding: 1px 6px;
  border-radius: 9px;
  background: rgba(72, 123, 177, 0.2);
  color: #8eaac6;
  font-family: "Bahnschrift", "DIN Alternate", "Segoe UI", sans-serif;
  font-size: 12px;
  font-style: normal;
  text-align: center;
}

.menu-tab:hover {
  color: #d7ebfc;
  background: rgba(50, 111, 180, 0.12);
}

.menu-tab.active {
  border-color: rgba(94, 180, 252, 0.5);
  background: linear-gradient(180deg, rgba(40, 112, 194, 0.62), rgba(18, 62, 119, 0.48));
  color: #f1f8ff;
  box-shadow: inset 0 1px 0 rgba(170, 216, 255, 0.18), 0 0 16px rgba(42, 124, 222, 0.16);
}

.menu-tab.active em {
  background: rgba(8, 33, 68, 0.6);
  color: #9bdcff;
}

.menu-cell {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  min-width: 0;
}

.menu-cell > .console-icon {
  flex: none;
  color: #7fc4f4;
}

.menu-name {
  overflow: hidden;
  color: #dbeaf9;
  font-size: 14px;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.menu-muted {
  color: #6f8ca9;
}

.menu-actions {
  display: inline-flex;
  align-items: center;
  justify-content: flex-end;
  gap: 2px;
  white-space: nowrap;
}

.menu-footer {
  justify-content: space-between;
  color: #8caac7;
  font-size: 12px;
}

.menu-footer strong {
  margin: 0 2px;
  color: #b6e3ff;
  font-weight: 500;
}

.menu-footer-tip {
  color: #6f8ba7;
  font-size: 12px;
}

:deep(.menu-tree-table .el-table__cell) {
  padding: 9px 0;
}

:deep(.menu-tree-table .el-table__expand-icon) {
  color: #88bde8;
}

.menu-dialog-tip {
  display: flex;
  align-items: flex-start;
  gap: 8px;
  margin-bottom: 18px;
  padding: 10px 13px;
  border: 1px solid rgba(83, 150, 220, 0.28);
  border-radius: 8px;
  background: rgba(21, 62, 110, 0.22);
  color: #94b6d6;
  font-size: 12px;
  line-height: 1.6;
}

.menu-dialog-tip .console-icon {
  flex: none;
  margin-top: 2px;
  color: #78c9ff;
}

.menu-form {
  display: grid;
  grid-template-columns: minmax(0, 1fr) minmax(0, 1fr);
  column-gap: 18px;
}

.menu-form :deep(.el-form-item) {
  margin-bottom: 15px;
}

.menu-form :deep(.menu-form-wide) {
  grid-column: 1 / -1;
}

.menu-form :deep(.el-form-item__label) {
  padding-bottom: 6px;
  line-height: 1.3;
}
</style>

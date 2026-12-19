<script setup>
import { computed, nextTick, ref, watch } from 'vue'
import { RouterLink, RouterView, useRoute, useRouter } from 'vue-router'
import ConsoleIcon from '../../components/console/ConsoleIcon.vue'
import { SYSTEM_MENU } from '../../config/systemMenu'
import '../../styles/system.css'

const route = useRoute()
const router = useRouter()
const treeRef = ref(null)

/** 当前路由对应的菜单节点，由子路由 meta.menuKey 指定 */
const currentMenuKey = computed(() => route.meta.menuKey || '')

function syncCurrentNode() {
  nextTick(() => {
    treeRef.value?.setCurrentKey(currentMenuKey.value || null)
  })
}

function handleNodeClick(data) {
  if (data.children?.length) {
    // 点击分组只展开/收起，不让分组抢走当前页面的高亮状态
    nextTick(() => treeRef.value?.setCurrentKey(currentMenuKey.value || null))
    return
  }
  if (data.routeName && route.name !== data.routeName) {
    router.push({ name: data.routeName })
  }
}

watch(() => [route.name, currentMenuKey.value], syncCurrentNode, {
  immediate: true,
  flush: 'post'
})
</script>

<template>
  <div class="system-page">
    <div class="system-header" role="banner">
      <div class="system-brand">
        <span class="system-brand-icon" aria-hidden="true">
          <ConsoleIcon name="settings" :size="22" :stroke-width="1.4" />
        </span>
        <div>
          <h1>系统管理</h1>
          <p>SYSTEM MANAGEMENT · 石家庄市气象监测与预警系统</p>
        </div>
      </div>
      <div class="system-actions">
        <RouterLink
          class="system-action"
          :to="{ name: 'dashboard' }"
          target="_blank"
          rel="noopener"
        >
          打开监控大屏 ↗
        </RouterLink>
        <RouterLink class="system-action primary" :to="{ name: 'portal' }">返回导航</RouterLink>
      </div>
    </div>

    <div class="system-body">
      <aside class="system-sidebar" aria-label="系统管理菜单">
        <div class="system-sidebar-head">
          <span>功能菜单</span>
          <span>SYSTEM MENU</span>
        </div>
        <el-tree
          ref="treeRef"
          class="system-tree"
          :data="SYSTEM_MENU"
          node-key="key"
          :props="{ label: 'label', children: 'children' }"
          default-expand-all
          highlight-current
          :expand-on-click-node="true"
          :current-node-key="currentMenuKey"
          @node-click="handleNodeClick"
        >
          <template #default="{ data }">
            <span class="system-tree-node">
              <ConsoleIcon :name="data.icon || 'diamond'" :size="16" :stroke-width="1.5" />
              <span>{{ data.label }}</span>
            </span>
          </template>
        </el-tree>
      </aside>

      <main class="system-content">
        <RouterView />
      </main>
    </div>
  </div>
</template>

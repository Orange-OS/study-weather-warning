<script setup>
import { computed, ref } from 'vue'
import ConsoleIcon from './ConsoleIcon.vue'

const props = defineProps({
  items: { type: Array, default: () => [] },
  current: { type: String, default: '' },
  depth: { type: Number, default: 0 }
})

const emit = defineEmits(['select'])

const collapsedIds = ref(new Set())
const visibleItems = computed(() => filterItems(props.items))

function filterItems(items) {
  return (Array.isArray(items) ? items : [])
    .map((item) => {
      const children = filterItems(item.children)
      return { ...item, children }
    })
    .filter((item) => {
      if (item.enabled === 0) return false
      return Boolean(item.routeName) || item.children.length > 0
    })
}

function choose(item) {
  if (item.routeName) emit('select', item)
}

function isCollapsed(id) {
  return collapsedIds.value.has(id)
}

function toggleGroup(item) {
  const next = new Set(collapsedIds.value)
  if (next.has(item.id)) next.delete(item.id)
  else next.add(item.id)
  collapsedIds.value = next
}

function containsCurrent(nodes, routeName) {
  return (nodes || []).some(
    (node) => node.routeName === routeName || containsCurrent(node.children, routeName)
  )
}
</script>

<template>
  <template v-for="item in visibleItems" :key="item.id">
    <button
      v-if="item.routeName"
      type="button"
      class="menu-nav-item"
      :class="{ active: current === item.routeName, nested: depth > 0 }"
      :aria-current="current === item.routeName ? 'page' : undefined"
      @click="choose(item)"
    >
      <ConsoleIcon :name="item.icon || 'grid'" :size="20" :stroke-width="1.5" />
      <span>{{ item.name }}</span>
      <ConsoleIcon
        v-if="current !== item.routeName"
        class="nav-arrow"
        name="chevron-right"
        :size="15"
        :stroke-width="1.5"
      />
    </button>
    <div
      v-else
      class="menu-nav-group"
      :class="{ collapsed: isCollapsed(item.id) }"
    >
      <button
        type="button"
        class="menu-nav-group-btn"
        :class="{ 'contains-active': containsCurrent(item.children, current) }"
        :aria-expanded="!isCollapsed(item.id)"
        @click="toggleGroup(item)"
      >
        <ConsoleIcon :name="item.icon || 'grid'" :size="18" :stroke-width="1.5" />
        <span>{{ item.name }}</span>
        <ConsoleIcon
          class="group-chevron"
          name="chevron-down"
          :size="15"
          :stroke-width="1.6"
        />
      </button>
      <div v-show="!isCollapsed(item.id)" class="menu-nav-children">
        <MenuNav
          :items="item.children"
          :current="current"
          :depth="depth + 1"
          @select="choose"
        />
      </div>
    </div>
  </template>
</template>

<style scoped>
.menu-nav-item {
  display: flex;
  align-items: center;
  gap: 12px;
  width: 100%;
  height: 44px;
  padding: 0 13px;
  border: 1px solid transparent;
  border-radius: 8px;
  background: transparent;
  color: #b8cfe6;
  font: inherit;
  font-size: 16px;
  letter-spacing: 0.4px;
  text-align: left;
  cursor: pointer;
  transition: background 0.16s, border-color 0.16s, color 0.16s;
}

.menu-nav-item.nested {
  height: 39px;
  padding-left: 10px;
  font-size: 14px;
}

.menu-nav-item > :first-child {
  flex: none;
  color: #93b9dc;
}

.menu-nav-item > span {
  flex: 1;
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.menu-nav-item .nav-arrow {
  flex: none;
  color: #6b8fb0;
  transition: transform 0.16s, color 0.16s;
}

.menu-nav-item:hover {
  color: #eef8ff;
  background: rgba(64, 138, 220, 0.12);
}

.menu-nav-item:hover > :first-child {
  color: #a9d8ff;
}

.menu-nav-item:hover .nav-arrow {
  color: #a9d8ff;
  transform: translateX(2px);
}

.menu-nav-item.active {
  color: #ffffff;
  border-color: rgba(94, 180, 252, 0.55);
  background: linear-gradient(90deg, rgba(38, 112, 200, 0.72) 0%, rgba(18, 76, 154, 0.4) 62%, rgba(10, 48, 104, 0.12) 100%);
  box-shadow: inset 0 1px 0 rgba(166, 216, 255, 0.22), 0 0 22px rgba(42, 124, 222, 0.24);
}

.menu-nav-item.active > :first-child {
  color: #86e0ff;
  filter: drop-shadow(0 0 8px rgba(79, 195, 255, 0.55));
}

.menu-nav-group {
  margin: 3px 0 2px;
}

.menu-nav-group-btn {
  display: flex;
  align-items: center;
  gap: 10px;
  width: 100%;
  height: 40px;
  padding: 0 12px;
  border: 1px solid transparent;
  border-radius: 8px;
  background: transparent;
  color: #9fbfdd;
  font: inherit;
  font-size: 14px;
  letter-spacing: 0.6px;
  text-align: left;
  cursor: pointer;
  transition: background 0.16s, color 0.16s, border-color 0.16s;
}

.menu-nav-group-btn > .console-icon:first-child {
  flex: none;
  color: #7fa8cd;
}

.menu-nav-group-btn > span {
  flex: 1;
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.menu-nav-group-btn .group-chevron {
  flex: none;
  color: #6f94b6;
  transition: transform 0.18s ease, color 0.16s;
}

.menu-nav-group.collapsed .group-chevron {
  transform: rotate(-90deg);
}

.menu-nav-group-btn:hover {
  background: rgba(64, 138, 220, 0.1);
  color: #d9edff;
}

.menu-nav-group-btn:hover > .console-icon:first-child {
  color: #a9d8ff;
}

.menu-nav-group-btn.contains-active {
  color: #d4ebff;
}

.menu-nav-group-btn.contains-active > .console-icon:first-child {
  color: #87d5ff;
}

.menu-nav-children {
  display: flex;
  flex-direction: column;
  gap: 2px;
  margin: 1px 0 7px 18px;
  padding-left: 10px;
  border-left: 1px solid rgba(97, 160, 226, 0.2);
}

.menu-nav-children .menu-nav-group-btn {
  height: 36px;
  padding-left: 8px;
  font-size: 13px;
}
</style>

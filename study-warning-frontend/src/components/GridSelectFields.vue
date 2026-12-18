<script setup>
import { bjHourLabel } from '../utils/format'

defineProps({
  sources: { type: Array, default: () => [] },
  sourceCode: { type: String, default: '' },
  files: { type: Array, default: () => [] },
  fileId: { type: Number, default: null },
  paramOptions: { type: Array, default: () => [] },
  param: { type: String, default: '' },
  loading: { type: Boolean, default: false }
})

const emit = defineEmits(['source', 'file', 'param'])
</script>

<template>
  <div class="grid-fields">
    <div class="row">
      <span class="k">数据源</span>
      <el-select
        :model-value="sourceCode"
        size="small"
        placeholder="选择数据源"
        popper-class="grid-select-popper"
        :loading="loading"
        @update:model-value="emit('source', $event)"
      >
        <el-option v-for="s in sources" :key="s.sourceCode" :label="s.sourceName" :value="s.sourceCode" />
      </el-select>
    </div>
    <div class="row">
      <span class="k">起报时间</span>
      <el-select
        :model-value="fileId"
        size="small"
        placeholder="选择起报"
        popper-class="grid-select-popper"
        :disabled="!files.length"
        @update:model-value="emit('file', $event)"
      >
        <el-option v-for="f in files" :key="f.id" :label="bjHourLabel(f.initTime)" :value="f.id" />
      </el-select>
    </div>
    <div class="row">
      <span class="k">要素</span>
      <el-select
        :model-value="param"
        size="small"
        placeholder="选择要素"
        popper-class="grid-select-popper"
        :disabled="!paramOptions.length"
        @update:model-value="emit('param', $event)"
      >
        <el-option v-for="p in paramOptions" :key="p.value" :label="p.label" :value="p.value" />
      </el-select>
    </div>
  </div>
</template>

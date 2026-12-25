<script setup>
import { computed, ref, watch } from 'vue'
import { cloneScale, normalizeScale, validateScale } from '../utils/colorScale'
import { defaultScaleFor } from '../config/elements'
import { saveColorScale } from '../api/weather'
import ColorScaleEditor from './ColorScaleEditor.vue'

const props = defineProps({
  modelValue: { type: Boolean, default: false },
  /** 各要素已保存的色卡 */
  scales: { type: Object, required: true },
  /** 要素注册表 */
  elements: { type: Array, required: true },
  /** 地图当前着色要素 */
  activeElementKey: { type: String, default: 'temperature' },
  /** 当前着色要素的着色区间（自适应预览刻度用） */
  activeDomain: { type: Object, default: () => ({ min: 0, max: 1, span: 1 }) }
})

const emit = defineEmits(['update:modelValue', 'preview', 'saved'])

const visible = computed({
  get: () => props.modelValue,
  set: (v) => emit('update:modelValue', v)
})

const currentKey = ref('temperature')
const drafts = ref({})
const saving = ref(false)
const error = ref('')

const currentElement = computed(
  () => props.elements.find((e) => e.key === currentKey.value) || props.elements[0]
)

const draft = computed(
  () => drafts.value[currentKey.value] || defaultScaleFor(currentElement.value)
)

const dirty = computed(() => {
  if (!currentElement.value) return false
  const saved = props.scales[currentKey.value] || defaultScaleFor(currentElement.value)
  return JSON.stringify(normalizeScale(draft.value, currentElement.value)) !== JSON.stringify(saved)
})

function resetDrafts() {
  const next = {}
  props.elements.forEach((el) => {
    const saved = props.scales[el.key]
    next[el.key] = cloneScale(saved && !validateScale(saved, el) ? saved : defaultScaleFor(el))
  })
  drafts.value = next
}

function setDraft(scale) {
  drafts.value[currentKey.value] = cloneScale(scale)
}

function emitPreview() {
  if (!props.modelValue) return
  if (currentKey.value === props.activeElementKey) {
    emit('preview', { element: currentKey.value, scale: cloneScale(draft.value) })
  } else {
    emit('preview', null)
  }
}

watch(
  () => props.modelValue,
  (open) => {
    if (open) {
      resetDrafts()
      const hasActive = props.elements.some((e) => e.key === props.activeElementKey)
      currentKey.value = hasActive ? props.activeElementKey : props.elements[0]?.key || 'temperature'
      error.value = ''
    } else {
      emit('preview', null)
    }
  },
  { immediate: true }
)

watch(currentKey, () => {
  error.value = ''
  emitPreview()
})

watch(
  drafts,
  () => {
    error.value = ''
    emitPreview()
  },
  { deep: true }
)

function restoreDefault() {
  setDraft(defaultScaleFor(currentElement.value))
  error.value = ''
}

async function save() {
  const el = currentElement.value
  const message = validateScale(draft.value, el)
  if (message) {
    error.value = message
    return
  }
  saving.value = true
  error.value = ''
  try {
    const res = await saveColorScale(el.key, draft.value)
    const normalized = normalizeScale(res || draft.value, el)
    setDraft(normalized)
    emit('saved', { element: el.key, scale: normalized })
  } catch (err) {
    error.value =
      err?.name === 'AbortError' ? '保存超时，请稍后重试' : err?.message || '保存失败，请稍后重试'
  } finally {
    saving.value = false
  }
}
</script>

<template>
  <el-dialog
    v-model="visible"
    class="color-scale-dialog"
    width="700px"
    align-center
    destroy-on-close
    :lock-scroll="false"
    :close-on-click-modal="true"
  >
    <template #header>
      <div class="cs-head">
        <span class="cs-badge">COLOR SCALE</span>
        <span class="cs-name">色卡管理</span>
        <span class="cs-sub">{{ currentElement.label }} · {{ currentElement.unit }}</span>
      </div>
    </template>

    <div class="cs-tabs">
      <button
        v-for="el in elements"
        :key="el.key"
        type="button"
        class="cs-tab"
        :class="{ on: el.key === currentKey }"
        @click="currentKey = el.key"
      >
        {{ el.label }}
      </button>
    </div>

    <div class="cs-body">
      <ColorScaleEditor
        :element="currentElement"
        :scale="draft"
        :active-domain="activeDomain"
        :use-active-domain="currentKey === activeElementKey"
      />
      <div v-if="error" class="cs-error">{{ error }}</div>
    </div>

    <template #footer>
      <div class="cs-foot">
        <el-button size="small" @click="restoreDefault">恢复默认</el-button>
        <RouterLink
          class="cs-admin-link"
          :to="{ name: 'admin-color-scales', query: { element: currentKey } }"
          target="_blank"
          rel="noopener"
        >
          打开色卡管理页 ↗
        </RouterLink>
        <span class="cs-dirty" :class="{ on: dirty }">{{ dirty ? '有未保存修改' : '已保存' }}</span>
        <span class="cs-spacer"></span>
        <el-button size="small" @click="visible = false">取消</el-button>
        <el-button size="small" type="primary" :loading="saving" @click="save">
          保存当前要素
        </el-button>
      </div>
    </template>
  </el-dialog>
</template>

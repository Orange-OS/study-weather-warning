<script setup>
import { computed, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import '../../styles/admin.css'
import ColorScaleEditor from '../../components/ColorScaleEditor.vue'
import { ELEMENTS, defaultScaleFor } from '../../config/elements'
import { loadColorScales, saveColorScale } from '../../api/weather'
import { cloneScale, normalizeScale, validateScale } from '../../utils/colorScale'

const route = useRoute()
const router = useRouter()
const queryElement = Array.isArray(route.query.element)
  ? route.query.element[0]
  : route.query.element
const initialKey = queryElement
const currentKey = ref(
  ELEMENTS.some((e) => e.key === initialKey) ? initialKey : 'temperature'
)

/** 已保存的各要素色卡 */
const scales = ref(
  Object.fromEntries(ELEMENTS.map((el) => [el.key, defaultScaleFor(el)]))
)
/** 各要素编辑中的草稿 */
const drafts = ref({})
const loading = ref(true)
const saving = ref(false)
const error = ref('')
const message = ref('')
const loadWarning = ref('')

const currentElement = computed(
  () => ELEMENTS.find((e) => e.key === currentKey.value) || ELEMENTS[0]
)
const draft = computed(
  () => drafts.value[currentKey.value] || defaultScaleFor(currentElement.value)
)

function isDirty(key) {
  const el = ELEMENTS.find((e) => e.key === key)
  if (!el) return false
  const saved = JSON.stringify(scales.value[key] || defaultScaleFor(el))
  return JSON.stringify(drafts.value[key] || defaultScaleFor(el)) !== saved
}

const dirtyByKey = computed(() =>
  Object.fromEntries(ELEMENTS.map((el) => [el.key, isDirty(el.key)]))
)
const dirty = computed(() => !!dirtyByKey.value[currentKey.value])

function resetDrafts() {
  drafts.value = Object.fromEntries(
    ELEMENTS.map((el) => [
      el.key,
      cloneScale(scales.value[el.key] || defaultScaleFor(el))
    ])
  )
}

async function init() {
  loading.value = true
  const data = await loadColorScales()
  if (data) {
    const next = {}
    ELEMENTS.forEach((el) => {
      next[el.key] =
        data[el.key] !== undefined
          ? normalizeScale(data[el.key], el)
          : defaultScaleFor(el)
    })
    scales.value = next
  } else {
    loadWarning.value = '色卡接口暂不可用，当前显示内置默认配置；保存前请确认后端服务已就绪。'
  }
  resetDrafts()
  loading.value = false
}

function selectElement(key) {
  if (currentKey.value === key) return
  currentKey.value = key
  router.replace({ name: 'system-color-scales', query: { ...route.query, element: key } })
  error.value = ''
  message.value = ''
}

function restoreDefault() {
  drafts.value[currentKey.value] = defaultScaleFor(currentElement.value)
  error.value = ''
  message.value = ''
}

function discard() {
  const el = currentElement.value
  drafts.value[currentKey.value] = cloneScale(
    scales.value[el.key] || defaultScaleFor(el)
  )
  error.value = ''
  message.value = ''
}

function modeLabel(scale) {
  return scale?.mode === 'adaptive' ? '自动伸缩' : '固定分级'
}

async function save() {
  const el = currentElement.value
  const err = validateScale(draft.value, el)
  if (err) {
    error.value = err
    message.value = ''
    return
  }
  saving.value = true
  error.value = ''
  message.value = ''
  try {
    const res = await saveColorScale(el.key, draft.value)
    const normalized = normalizeScale(res || draft.value, el)
    scales.value = { ...scales.value, [el.key]: normalized }
    drafts.value[el.key] = cloneScale(normalized)
    message.value = `${el.label}色卡已保存，大屏刷新后生效。`
  } catch (e) {
    error.value =
      e?.name === 'AbortError' ? '保存超时，请稍后重试' : e?.message || '保存失败，请稍后重试'
  } finally {
    saving.value = false
  }
}

watch(() => route.query.element, (value) => {
  const key = Array.isArray(value) ? value[0] : value
  if (key === currentKey.value || !ELEMENTS.some((el) => el.key === key)) return
  currentKey.value = key
  error.value = ''
  message.value = ''
})

onMounted(init)
</script>

<template>
  <div class="color-scale-page">
    <div class="admin-top">
      <div class="admin-title-wrap">
        <div class="admin-title">色卡管理</div>
        <div class="admin-sub">COLOR SCALE ADMIN · 石家庄市气象监测与预警大屏</div>
      </div>
      <div class="admin-top-actions">
        <el-button size="small" @click="init">重新加载</el-button>
      </div>
    </div>

    <div class="admin-layout">
      <aside class="admin-side">
        <div class="admin-side-h">
          <span>着色要素</span>
          <span class="admin-side-count">{{ ELEMENTS.length }} 项</span>
        </div>
        <button
          v-for="el in ELEMENTS"
          :key="el.key"
          type="button"
          class="admin-elem"
          :class="{ on: el.key === currentKey }"
          @click="selectElement(el.key)"
        >
          <span class="ae-main">
            <b>{{ el.label }}</b><i>{{ el.unit }}</i>
          </span>
          <span class="ae-meta">
            {{ modeLabel(drafts[el.key]) }} · {{ drafts[el.key]?.stops?.length || 0 }} 级
            <span v-if="dirtyByKey[el.key]" class="ae-dot">未保存</span>
          </span>
        </button>
      </aside>

      <main class="admin-main">
        <div class="admin-main-head">
          <div>
            <div class="am-title">
              {{ currentElement.label }} <span>{{ currentElement.unit }}</span>
            </div>
            <div class="am-desc">
              色阶数值直接使用{{ currentElement.label }}的实际值，保存后所有打开的大屏统一使用新色卡。
            </div>
          </div>
          <div class="am-status" :class="{ dirty }">
            {{ dirty ? '有未保存修改' : '已保存' }}
          </div>
        </div>

        <div v-if="loading" class="admin-empty">正在加载色卡配置…</div>
        <template v-else>
          <div v-if="loadWarning" class="admin-warn">{{ loadWarning }}</div>
          <div class="admin-editor">
            <ColorScaleEditor
              :key="currentKey"
              :element="currentElement"
              :scale="draft"
            />
          </div>

          <div v-if="error" class="cs-error">{{ error }}</div>
          <div v-if="message" class="admin-ok">{{ message }}</div>

          <div class="admin-foot">
            <el-button size="small" @click="restoreDefault">恢复默认</el-button>
            <el-button size="small" :disabled="!dirty" @click="discard">放弃修改</el-button>
            <span class="cs-spacer"></span>
            <el-button size="small" type="primary" :loading="saving" @click="save">
              保存{{ currentElement.label }}色卡
            </el-button>
          </div>
        </template>
      </main>
    </div>
  </div>
</template>

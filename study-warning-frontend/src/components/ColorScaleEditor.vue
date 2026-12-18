<script setup>
import { computed, ref } from 'vue'
import { cloneScale, colorAt, gradientCss, legendTicks, resolveDomain } from '../utils/colorScale'
import { formatElementTick, formatElementValue } from '../config/elements'

const props = defineProps({
  /** 要素注册表条目 */
  element: { type: Object, required: true },
  /** 正在编辑的色卡草稿对象（由父组件持有，本组件直接修改其字段） */
  scale: { type: Object, required: true },
  /** 当前着色要素的着色区间（仅 useActiveDomain 为 true 时用于自适应预览刻度） */
  activeDomain: { type: Object, default: () => ({ min: 0, max: 1, span: 1 }) },
  /** 是否使用外部传入的当前数据区间做自适应预览 */
  useActiveDomain: { type: Boolean, default: false }
})

const error = ref('')

function applyPreset(preset) {
  Object.assign(props.scale, cloneScale(preset.scale))
  error.value = ''
}

function addStop() {
  const stops = props.scale.stops
  if (stops.length >= 20) {
    error.value = '色阶数量最多 20 个'
    return
  }
  const a = Number(stops[stops.length - 2]?.value)
  const b = Number(stops[stops.length - 1]?.value)
  if (!Number.isFinite(a) || !Number.isFinite(b) || b <= a) {
    error.value = '请先保证现有色阶数值有效且严格递增，再增加色阶'
    return
  }
  const value = Number(((a + b) / 2).toFixed(3))
  const domain = resolveDomain([], props.scale, props.element)
  const color = colorAt(value, props.scale, domain)
  stops.splice(stops.length - 1, 0, { value, color })
  error.value = ''
}

function removeStop(index) {
  if (props.scale.stops.length <= 2) {
    error.value = '至少保留 2 个色阶'
    return
  }
  props.scale.stops.splice(index, 1)
  error.value = ''
}

const previewDomain = computed(() => {
  if (props.scale.mode === 'adaptive' && props.useActiveDomain) return props.activeDomain
  return resolveDomain([], props.scale, props.element)
})

const previewGradient = computed(() => gradientCss(props.scale))
const previewTicks = computed(() => legendTicks(props.scale, previewDomain.value, 7))
const previewUnit = computed(() => props.element?.unit || '')
</script>

<template>
  <div class="cs-editor">
    <div class="cs-row">
      <span class="cs-k">温区方式</span>
      <el-radio-group v-model="scale.mode" size="small">
        <el-radio value="fixed">固定分级</el-radio>
        <el-radio value="adaptive">自动伸缩</el-radio>
      </el-radio-group>
      <span class="cs-hint">
        {{ scale.mode === 'fixed' ? '按色阶实际数值着色' : '按色阶跨度映射到当前数据区间' }}
      </span>
    </div>

    <div class="cs-row">
      <span class="cs-k">插值方式</span>
      <el-radio-group v-model="scale.interpolation" size="small">
        <el-radio value="linear">连续渐变</el-radio>
        <el-radio value="step">分段硬切</el-radio>
      </el-radio-group>
    </div>

    <div v-if="element.presets?.length" class="cs-row">
      <span class="cs-k">温度预设</span>
      <div class="cs-presets">
        <button
          v-for="preset in element.presets"
          :key="preset.label"
          type="button"
          class="cs-preset"
          @click="applyPreset(preset)"
        >
          {{ preset.label }}
        </button>
      </div>
    </div>

    <div class="cs-row">
      <span class="cs-k">无数据色</span>
      <input
        class="cs-color"
        type="color"
        :value="scale.noDataColor"
        @input="scale.noDataColor = $event.target.value"
      />
      <input
        class="cs-hex"
        type="text"
        maxlength="7"
        :value="scale.noDataColor"
        @input="scale.noDataColor = $event.target.value"
      />
    </div>

    <div class="cs-stops-head">
      <span>色阶等级（{{ element.unit }}，从低到高）</span>
      <span class="cs-stops-cols">颜色</span>
    </div>
    <div class="cs-stops">
      <div v-for="(stop, i) in scale.stops" :key="i" class="cs-stop">
        <span class="cs-idx num">{{ String(i + 1).padStart(2, '0') }}</span>
        <input v-model.number="stop.value" class="cs-val" type="number" step="any" />
        <span class="cs-unit">{{ element.unit }}</span>
        <input
          class="cs-color"
          type="color"
          :value="stop.color"
          @input="stop.color = $event.target.value"
        />
        <input v-model.trim="stop.color" class="cs-hex" type="text" maxlength="7" />
        <button
          type="button"
          class="cs-del"
          :disabled="scale.stops.length <= 2"
          title="删除该色阶"
          @click="removeStop(i)"
        >
          ×
        </button>
      </div>
    </div>
    <button type="button" class="cs-add" @click="addStop">+ 增加色阶</button>

    <div class="cs-preview">
      <div class="cs-preview-h">
        <span>着色预览</span>
        <span>{{ scale.mode === 'adaptive' ? '自动伸缩到当前数据区间' : '固定数值区间' }}</span>
      </div>
      <div class="cs-grad" :style="{ background: previewGradient }"></div>
      <div class="cs-ticks">
        <span
          v-for="tk in previewTicks"
          :key="`${tk.percent}-${tk.value}`"
          :style="{ left: tk.percent + '%' }"
        >
          {{ formatElementTick(tk.value, element) }}{{ previewUnit }}
        </span>
      </div>
      <div class="cs-preview-note">
        示例：{{ formatElementValue(previewDomain.min, element) }} →
        {{ formatElementValue(previewDomain.max, element) }}
      </div>
    </div>

    <div v-if="error" class="cs-error">{{ error }}</div>
  </div>
</template>

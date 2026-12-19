import { onBeforeUnmount, onMounted, ref } from 'vue'

/** 设计稿基准尺寸：1920 × 1080，两端页面共用等比缩放的舞台 */
export const CONSOLE_STAGE_WIDTH = 1920
export const CONSOLE_STAGE_HEIGHT = 1080

/**
 * 以 1920×1080 为基准计算舞台尺寸，并让舞台始终铺满整个视口：
 *  - 缩放比取宽、高两个方向中较小的比例；
 *  - 舞台宽高再按视口反算，至少为 1920×1080，多出的宽或高由舞台背景继续铺满；
 *  - 这样 16:9 以外的浏览器窗口也不会出现左右或上下黑边。
 */
export function useConsoleStage() {
  const scale = ref(1)
  const stageWidth = ref(CONSOLE_STAGE_WIDTH)
  const stageHeight = ref(CONSOLE_STAGE_HEIGHT)

  function update() {
    const viewportWidth = window.innerWidth || CONSOLE_STAGE_WIDTH
    const viewportHeight = window.innerHeight || CONSOLE_STAGE_HEIGHT
    const nextScale = Math.min(
      viewportWidth / CONSOLE_STAGE_WIDTH,
      viewportHeight / CONSOLE_STAGE_HEIGHT
    )
    scale.value = nextScale || 1
    // 用浮点舞台尺寸精确贴合视口，避免取整后残留 1px 黑边
    stageWidth.value = Math.max(CONSOLE_STAGE_WIDTH, viewportWidth / scale.value)
    stageHeight.value = Math.max(CONSOLE_STAGE_HEIGHT, viewportHeight / scale.value)
  }

  onMounted(() => {
    update()
    window.addEventListener('resize', update, { passive: true })
  })

  onBeforeUnmount(() => {
    window.removeEventListener('resize', update)
  })

  return { scale, stageWidth, stageHeight, update }
}

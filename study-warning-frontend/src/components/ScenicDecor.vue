<script setup>
defineProps({
  side: { type: String, default: 'left' }
})
</script>

<template>
  <svg
    v-if="side === 'left'"
    class="scenic-deco left"
    viewBox="0 0 116 48"
    fill="none"
    aria-hidden="true"
  >
    <title>赵州桥与正定古城</title>
    <g stroke="currentColor" stroke-width="1.15" stroke-linecap="round" stroke-linejoin="round">
      <!-- 赵州桥：敞肩石拱桥 -->
      <path d="M2 17 Q38 12 76 17" />
      <path d="M2 10 Q38 5 76 10" />
      <path d="M10 9.4 V15.3 M19 8.2 V14.5 M28 7.3 V13.8 M37 6.8 V13.3 M46 6.7 V13.2 M55 7 V13.5 M64 7.6 V14 M73 8.7 V15" opacity=".8" />
      <path d="M5 39 Q38 16 71 39" />
      <path d="M12 39 Q38 21 64 39" />
      <path d="M18 30 Q23 24 28 30" />
      <path d="M31 25 Q35 21 39 25" />
      <path d="M39 25 Q43 21 47 25" />
      <path d="M50 30 Q55 24 60 30" />
      <path d="M2 39 H6 M70 39 H78" />
      <path d="M4 44 Q11 41 18 44 T32 44 T46 44 T60 44 T74 44" opacity=".45" />
      <path d="M20 47 Q27 45 34 47 T48 47 T62 47" opacity=".3" />
      <!-- 正定古城：凌霄塔剪影 -->
      <g transform="translate(82 0)">
        <path d="M16 4 V8" />
        <path d="M11 12 Q16 8 21 12" />
        <path d="M12 12 V17 M20 12 V17" />
        <path d="M8 18 Q16 14 24 18" />
        <path d="M10 18 V24 M22 18 V24" />
        <path d="M5 25 Q16 20 27 25" />
        <path d="M7 25 V32 M25 25 V32" />
        <path d="M2 33 Q16 28 30 33" />
        <path d="M5 33 V42 M27 33 V42" />
        <path d="M1 42 H31" />
      </g>
    </g>
  </svg>

  <svg
    v-else
    class="scenic-deco right"
    viewBox="0 0 116 48"
    fill="none"
    aria-hidden="true"
  >
    <title>西柏坡与苍岩山</title>
    <g stroke="currentColor" stroke-width="1.15" stroke-linecap="round" stroke-linejoin="round">
      <!-- 西柏坡：旧址与红旗 -->
      <path d="M8 42 V8" />
      <path d="M8 10 Q16 8 24 12 Q16 16 8 14 Z" fill="currentColor" fill-opacity=".18" />
      <path d="M2 42 H62" />
      <path d="M22 42 V30 H58 V42" />
      <path d="M18 30 L40 16 L62 30" />
      <path d="M26 30 V42 M54 30 V42" opacity=".6" />
      <path d="M36 42 V34 H44 V42" />
      <path d="M28 34 H32 M48 34 H52" opacity=".7" />
      <!-- 苍岩山：山峰与桥楼殿 -->
      <path d="M64 42 L78 22 L86 32 L96 12 L108 32 L114 24 L116 42" />
      <path d="M82 29 Q92 23 102 29" />
      <path d="M84 29 V37 M100 29 V37" />
      <path d="M80 37 H104" />
      <path d="M86 37 Q92 33 98 37" opacity=".7" />
      <path d="M68 45 H112" opacity=".45" />
    </g>
  </svg>
</template>

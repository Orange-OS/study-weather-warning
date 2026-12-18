<script setup>
defineProps({
  side: { type: String, default: 'left' }
})
</script>

<template>
  <svg
    v-if="side === 'left'"
    class="scenic-stripe"
    viewBox="0 0 420 52"
    preserveAspectRatio="xMidYMid slice"
    fill="none"
    aria-hidden="true"
  >
    <title>太行山、正定古城与赵州桥</title>
    <g stroke="currentColor" stroke-width="1" stroke-linecap="round" stroke-linejoin="round">
      <!-- 远山与云 -->
      <path d="M2 46 L26 30 L40 38 L62 20 L80 36 L96 28 L116 46" opacity=".55" />
      <path d="M90 46 L112 32 L124 40 L138 34 L150 46" opacity=".35" />
      <path d="M18 14 Q26 10 34 14 M28 19 Q38 15 48 19" opacity=".3" />
      <!-- 正定古城墙与城楼 -->
      <path d="M150 46 V34 H272 V46" />
      <path d="M152 30 H270" stroke-dasharray="4 4" opacity=".8" />
      <path d="M202 46 V38 Q209 30 216 38 V46" />
      <path d="M166 34 Q210 24 254 34" />
      <path d="M174 34 V26 M246 34 V26" opacity=".7" />
      <path d="M168 26 Q210 16 252 26" />
      <path d="M184 26 V18 M236 26 V18" opacity=".7" />
      <path d="M176 18 Q210 9 244 18" />
      <path d="M196 18 V11 M224 18 V11" opacity=".7" />
      <path d="M191 11 H229" />
      <!-- 赵州桥 -->
      <path d="M284 30 Q345 24 406 30" />
      <path d="M284 23 Q345 17 406 23" />
      <path d="M292 22.4 V28.6 M302 21.5 V27.7 M312 20.8 V27 M322 20.3 V26.5 M332 20 V26.2 M342 20 V26.2 M352 20.3 V26.5 M362 20.8 V27 M372 21.5 V27.7 M382 22.4 V28.6 M392 23.4 V29.6" opacity=".7" />
      <path d="M288 44 Q345 20 402 44" />
      <path d="M296 44 Q345 26 394 44" />
      <path d="M304 36 Q310 30 316 36" />
      <path d="M316 31 Q321 27 326 31" />
      <path d="M364 31 Q369 27 374 31" />
      <path d="M374 36 Q380 30 386 36" />
      <path d="M284 44 H290 M400 44 H408" />
      <path d="M286 49 Q294 46 302 49 T318 49 T334 49 T350 49 T366 49 T382 49 T398 49" opacity=".45" />
    </g>
  </svg>

  <svg
    v-else
    class="scenic-stripe"
    viewBox="0 0 420 52"
    preserveAspectRatio="xMidYMid slice"
    fill="none"
    aria-hidden="true"
  >
    <title>西柏坡、苍岩山与抱犊寨</title>
    <g stroke="currentColor" stroke-width="1.05" stroke-linecap="round" stroke-linejoin="round">
      <!-- 西柏坡纪念碑与红旗 -->
      <path d="M4 46 H118" opacity=".55" />
      <path d="M12 44 V10" />
      <path d="M12 12 Q22 8 32 13 Q22 18 12 16 Z" fill="currentColor" fill-opacity=".16" />
      <path d="M40 46 H88 M45 43 H83 M50 40 H78" opacity=".8" />
      <path d="M56 40 L59 20 H69 L72 40" />
      <path d="M64 7 L66.2 11.6 L71.2 12.2 L67.5 15.7 L68.5 20.7 L64 18.1 L59.5 20.7 L60.5 15.7 L56.8 12.2 L61.8 11.6 Z" fill="currentColor" fill-opacity=".32" />
      <path d="M86 44 L94 34 L100 40 L108 30 L116 46" opacity=".5" />
      <!-- 苍岩山桥楼殿：双崖之间的拱桥与殿阁 -->
      <path d="M126 46 L138 20 L150 20 L160 34 L166 46" />
      <path d="M232 46 L238 34 L248 20 L260 20 L274 46" />
      <path d="M150 35 Q199 18 248 35" />
      <path d="M146 28 H252" />
      <path d="M166 28 V34 M232 28 V34" opacity=".7" />
      <path d="M170 28 Q199 19 228 28" />
      <path d="M178 28 V20 M220 28 V20" opacity=".75" />
      <path d="M174 20 Q199 11 224 20" />
      <path d="M186 20 V13 M212 20 V13" opacity=".75" />
      <path d="M182 13 H216" />
      <path d="M192 13 V9 M206 13 V9" opacity=".6" />
      <!-- 抱犊寨：平顶山寨墙、寨门与登山石阶 -->
      <path d="M280 46 L300 30 L318 24 H380 L398 32 L416 46" />
      <path d="M318 24 V17 H380 V24" opacity=".85" />
      <path d="M320 17 H378" stroke-dasharray="4 4" opacity=".75" />
      <path d="M338 17 Q349 10 360 17" />
      <path d="M341 17 V13 M357 17 V13" opacity=".7" />
      <path d="M344 24 V18 Q349 13 354 18 V24" />
      <path d="M330 46 L341 24 M368 46 L357 24" opacity=".6" />
      <path d="M336 40 H347 M333 34 H351 M338 28 H354" opacity=".4" />
    </g>
  </svg>
</template>

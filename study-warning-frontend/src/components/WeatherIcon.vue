<script setup>
defineProps({
  type: { type: String, default: '阴' },
  size: { type: Number, default: 26 }
})
</script>

<template>
  <svg v-if="type === '多云'" :width="size" :height="size" viewBox="0 0 24 24" fill="none">
    <circle cx="9" cy="9" r="3.4" fill="#ffd08a" opacity=".95" />
    <path d="M7 18a3.6 3.6 0 0 1 .4-7.2A5 5 0 0 1 17 11.6a3.5 3.5 0 0 1-.7 6.4Z" fill="#9fd8ee" opacity=".92" />
  </svg>

  <svg v-else-if="type === '晴间多云'" :width="size" :height="size" viewBox="0 0 24 24" fill="none">
    <circle cx="8.4" cy="8" r="3.2" fill="#ffd08a" />
    <path d="M9 19a3.4 3.4 0 0 1 .4-6.8A4.7 4.7 0 0 1 18 12.4a3.3 3.3 0 0 1-.6 6.6Z" fill="#9fd8ee" opacity=".9" />
  </svg>

  <svg v-else-if="type === '晴'" :width="size" :height="size" viewBox="0 0 24 24" fill="none">
    <circle cx="12" cy="12" r="4.2" fill="#ffd08a" />
    <path d="M12 3.2v2M12 18.8v2M3.2 12h2M18.8 12h2M6.4 6.4l1.4 1.4M16.2 16.2l1.4 1.4M17.6 6.4l-1.4 1.4M7.8 16.2l-1.4 1.4"
      stroke="#ffd08a" stroke-width="1.5" stroke-linecap="round" opacity=".85" />
  </svg>

  <svg v-else-if="type === '小雨'" :width="size" :height="size" viewBox="0 0 24 24" fill="none">
    <path d="M6.5 15.5a4 4 0 0 1 .5-8A5.6 5.6 0 0 1 17.6 7.5a3.9 3.9 0 0 1-.8 7.9Z" fill="#7f93a3" opacity=".95" />
    <path d="M9 19.2l-.8 1.6M12.4 19.2l-.8 1.6M15.8 19.2l-.8 1.6" stroke="#5fc9ef" stroke-width="1.5" stroke-linecap="round" />
  </svg>

  <svg v-else :width="size" :height="size" viewBox="0 0 24 24" fill="none">
    <path d="M6.5 18a4 4 0 0 1 .5-8A5.6 5.6 0 0 1 17.6 10a3.9 3.9 0 0 1-.8 7.9Z" fill="#5f8ea8" opacity=".95" />
    <path d="M8 15.6a2.6 2.6 0 0 1 .3-5.2 3.7 3.7 0 0 1 7 0 2.6 2.6 0 0 1-.5 5.2Z" fill="#9fd8ee" opacity=".55" />
  </svg>
</template>

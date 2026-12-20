<script setup>
defineProps({
  name: { type: String, required: true },
  size: { type: [Number, String], default: 24 },
  strokeWidth: { type: [Number, String], default: 1.5 }
})
</script>

<template>
  <svg
    class="console-icon"
    :width="size"
    :height="size"
    viewBox="0 0 24 24"
    fill="none"
    stroke="currentColor"
    :stroke-width="strokeWidth"
    stroke-linecap="round"
    stroke-linejoin="round"
    aria-hidden="true"
  >
    <template v-if="name === 'user'">
      <circle cx="12" cy="8" r="4" />
      <path d="M4 21c0-4 3.6-6.4 8-6.4s8 2.4 8 6.4" />
    </template>
    <template v-else-if="name === 'lock'">
      <rect x="5" y="10.5" width="14" height="10.5" rx="2.4" />
      <path d="M8 10.5V8a4 4 0 0 1 8 0v2.5" />
      <path d="M12 14.7v2.2" />
    </template>
    <template v-else-if="name === 'eye'">
      <path d="M2.2 12S6 5.5 12 5.5 21.8 12 21.8 12 18 18.5 12 18.5 2.2 12 2.2 12Z" />
      <circle cx="12" cy="12" r="3" />
    </template>
    <template v-else-if="name === 'eye-off'">
      <path d="M4 4l16 16" />
      <path d="M9.6 6.1A10.8 10.8 0 0 1 12 5.5c6 0 9.8 6.5 9.8 6.5a17 17 0 0 1-3.3 4.1" />
      <path d="M6.4 7.4A17 17 0 0 0 2.2 12S6 18.5 12 18.5c1.3 0 2.5-.3 3.6-.8" />
      <path d="M9.9 9.9a3 3 0 0 0 4.2 4.2" />
    </template>
    <template v-else-if="name === 'grid'">
      <rect x="3.2" y="3.2" width="7" height="7" rx="1.2" />
      <rect x="13.8" y="3.2" width="7" height="7" rx="1.2" />
      <rect x="3.2" y="13.8" width="7" height="7" rx="1.2" />
      <rect x="13.8" y="13.8" width="7" height="7" rx="1.2" />
    </template>
    <template v-else-if="name === 'info'">
      <circle cx="12" cy="12" r="9.2" />
      <path d="M12 16.2v-4.6" />
      <path d="M12 8.1h.01" />
    </template>
    <template v-else-if="name === 'pin'">
      <path d="M20 10c0 6-8 12-8 12s-8-6-8-12a8 8 0 0 1 16 0Z" />
      <circle cx="12" cy="10" r="3" />
    </template>
    <template v-else-if="name === 'database'">
      <ellipse cx="12" cy="5.2" rx="8" ry="3" />
      <path d="M4 5.2v6c0 1.66 3.58 3 8 3s8-1.34 8-3v-6" />
      <path d="M4 11.2v6c0 1.66 3.58 3 8 3s8-1.34 8-3v-6" />
    </template>
    <template v-else-if="name === 'alert-triangle'">
      <path d="M10.3 3.9 2.3 17.2A2 2 0 0 0 4 20.2h16a2 2 0 0 0 1.7-3L13.7 3.9a2 2 0 0 0-3.4 0Z" />
      <path d="M12 9.2v4.4" />
      <path d="M12 16.9h.01" />
    </template>
    <template v-else-if="name === 'activity'">
      <path d="M2.2 12.2h3.6l2.5-6.1 4.9 12 2.6-5.9h6" />
    </template>
    <template v-else-if="name === 'users'">
      <path d="M16 21v-2a4 4 0 0 0-4-4H6a4 4 0 0 0-4 4v2" />
      <circle cx="9" cy="7" r="4" />
      <path d="M22 21v-2a4 4 0 0 0-3-3.87" />
      <path d="M16 3.13a4 4 0 0 1 0 7.75" />
    </template>
    <template v-else-if="name === 'settings'">
      <path d="M12.22 2h-.44a2 2 0 0 0-2 2v.18a2 2 0 0 1-1 1.73l-.43.25a2 2 0 0 1-2 0l-.15-.08a2 2 0 0 0-2.73.73l-.22.38a2 2 0 0 0 .73 2.73l.15.1a2 2 0 0 1 1 1.72v.51a2 2 0 0 1-1 1.74l-.15.09a2 2 0 0 0-.73 2.73l.22.38a2 2 0 0 0 2.73.73l.15-.08a2 2 0 0 1 2 0l.43.25a2 2 0 0 1 1 1.73V20a2 2 0 0 0 2 2h.44a2 2 0 0 0 2-2v-.18a2 2 0 0 1 1-1.73l.43-.25a2 2 0 0 1 2 0l.15.08a2 2 0 0 0 2.73-.73l.22-.39a2 2 0 0 0-.73-2.73l-.15-.08a2 2 0 0 1-1-1.74v-.5a2 2 0 0 1 1-1.74l.15-.09a2 2 0 0 0 .73-2.73l-.22-.38a2 2 0 0 0-2.73-.73l-.15.08a2 2 0 0 1-2 0l-.43-.25a2 2 0 0 1-1-1.73V4a2 2 0 0 0-2-2Z" />
      <circle cx="12" cy="12" r="3" />
    </template>
    <template v-else-if="name === 'chevron-right'">
      <path d="m9 18 6-6-6-6" />
    </template>
    <template v-else-if="name === 'arrow-right'">
      <path d="M4 12h15" />
      <path d="m13 6 6 6-6 6" />
    </template>
    <template v-else-if="name === 'refresh'">
      <path d="M20 11a8 8 0 0 0-14.6-4.4L3 9" />
      <path d="M3 4v5h5" />
      <path d="M4 13a8 8 0 0 0 14.6 4.4L21 15" />
      <path d="M21 20v-5h-5" />
    </template>
    <template v-else-if="name === 'sync'">
      <path d="M21 12a9 9 0 0 0-15.2-6.5L3 8" />
      <path d="M3 3v5h5" />
      <path d="M3 12a9 9 0 0 0 15.2 6.5L21 16" />
      <path d="M21 21v-5h-5" />
    </template>
    <template v-else-if="name === 'star'">
      <path
        d="M12 2.6l2.86 5.8 6.4.93-4.63 4.52 1.09 6.38L12 17.22l-5.72 3.01 1.09-6.38L2.74 9.33l6.4-.93L12 2.6Z"
        fill="currentColor"
        stroke="none"
      />
    </template>
    <template v-else-if="name === 'diamond'">
      <path d="M12 2.4 21.6 12 12 21.6 2.4 12 12 2.4Z" />
      <path d="M12 6.8 17.2 12 12 17.2 6.8 12 12 6.8Z" />
    </template>
    <template v-else-if="name === 'check'">
      <path d="m4.5 12.5 5 5 10-11" />
    </template>
    <template v-else-if="name === 'check-circle'">
      <circle cx="12" cy="12" r="9.2" />
      <path d="m7.8 12.2 3 3 5.4-6.4" />
    </template>
    <template v-else-if="name === 'calendar'">
      <rect x="3.2" y="5" width="17.6" height="15.8" rx="2.2" />
      <path d="M16 3.1v4M8 3.1v4M3.2 10h17.6" />
      <path d="M8 14h.01M12 14h.01M16 14h.01M8 17.4h.01M12 17.4h.01M16 17.4h.01" />
    </template>
    <template v-else-if="name === 'clock'">
      <circle cx="12" cy="12" r="9.2" />
      <path d="M12 7v5.3l3.2 2" />
    </template>
    <template v-else-if="name === 'cloud-rain'">
      <path d="M17.2 16.6H7.1a4.6 4.6 0 1 1 1.6-8.9A5.6 5.6 0 0 1 19 10.1a3.7 3.7 0 0 1-1.8 6.5Z" />
      <path d="m8.4 19.4-.9 1.9M12.5 19.4l-.9 1.9M16.6 19.4l-.9 1.9" />
    </template>
    <template v-else-if="name === 'wind'">
      <path d="M3 8h10.4a2.9 2.9 0 1 0-2.8-3.6" />
      <path d="M3 12h15.5a2.9 2.9 0 1 1-2.8 3.5" />
      <path d="M3 16h7.4a2.3 2.3 0 1 1-2.2 2.7" />
    </template>
    <template v-else-if="name === 'bell'">
      <path d="M18 8.4a6 6 0 0 0-12 0c0 6.6-2.8 6.9-2.8 8.8h17.6c0-1.9-2.8-2.2-2.8-8.8Z" />
      <path d="M10 20.6a2.2 2.2 0 0 0 4 0" />
    </template>
    <template v-else-if="name === 'plus'">
      <path d="M12 5v14M5 12h14" />
    </template>
    <template v-else-if="name === 'workbench'">
      <rect x="3.2" y="3.2" width="17.6" height="17.6" rx="3.6" />
      <rect x="7" y="7" width="4.6" height="4.6" rx="1" />
      <path d="M14.6 7.8h2.4M14.6 10.2h2.4M14.6 12.6h2.4M7.4 14.8h9.4M7.4 17.2h5.6" />
    </template>
    <template v-else-if="name === 'search'">
      <circle cx="10.8" cy="10.8" r="7" />
      <path d="m20.2 20.2-4-4" />
    </template>
    <template v-else-if="name === 'chevron-down'">
      <path d="m6 9 6 6 6-6" />
    </template>
    <template v-else-if="name === 'monitor'">
      <rect x="2.8" y="4" width="18.4" height="12.6" rx="2.2" />
      <path d="M8.6 20.4h6.8M12 16.6v3.8" />
    </template>
    <template v-else-if="name === 'file-text'">
      <path d="M14 2.8H7a2 2 0 0 0-2 2v14.4a2 2 0 0 0 2 2h10a2 2 0 0 0 2-2V8Z" />
      <path d="M14 2.8V8h5" />
      <path d="M9 12.6h6M9 16.2h6" />
    </template>
    <template v-else-if="name === 'megaphone'">
      <path d="M3.4 10.2v3.6a1 1 0 0 0 1 1h2.1l7.7 4.4V4.8L6.5 9.2H4.4a1 1 0 0 0-1 1Z" />
      <path d="M17.4 8.4a5.2 5.2 0 0 1 0 7.2" />
      <path d="M7.6 14.8v3a1.7 1.7 0 0 0 3.2.7" />
    </template>
  </svg>
</template>

<script setup>
import { RouterView } from 'vue-router'
import NoticeToast from './components/NoticeToast.vue'
import ConfirmDialog from './components/ConfirmDialog.vue'
</script>

<template>
  <RouterView />
  <NoticeToast />
  <ConfirmDialog />
</template>

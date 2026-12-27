<script setup>
import { RouterView } from 'vue-router'
import { ElConfigProvider } from 'element-plus'
import zhCn from 'element-plus/es/locale/lang/zh-cn'
import NoticeToast from './components/NoticeToast.vue'
import ConfirmDialog from './components/ConfirmDialog.vue'
</script>

<template>
  <el-config-provider :locale="zhCn">
    <RouterView />
    <NoticeToast />
    <ConfirmDialog />
  </el-config-provider>
</template>

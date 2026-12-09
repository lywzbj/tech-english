<script setup lang="ts">
import { ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import AccountForm from '@/components/common/AccountForm.vue'
import AuthFrame from '@/components/common/AuthFrame.vue'
import { useAuthStore } from '@/stores/auth'
import { errorMessage } from '@/utils/error'

const router = useRouter()
const auth = useAuthStore()
const loading = ref(false)

async function submit(payload: { email: string; password: string; displayName: string }) {
  loading.value = true
  try {
    await auth.setup(payload)
    ElMessage.success('账号已创建')
    await router.replace('/onboarding')
  } catch (error) {
    ElMessage.error(errorMessage(error, '创建账号失败'))
  } finally {
    loading.value = false
  }
}
</script>

<template>
  <AuthFrame
    eyebrow="FIRST RUN"
    title="创建你的学习空间"
    subtitle="首次启动先创建第一个账号；之后也可以在登录页注册更多账号。学习数据只保存在本机 SQLite（或你配置的 MySQL）里。"
  >
    <AccountForm :loading="loading" submit-label="进入 Tech English" @submit="submit" />
    <p class="foot">已经创建过账号？<router-link to="/login">直接登录</router-link></p>
  </AuthFrame>
</template>

<style scoped>
.foot {
  margin-top: 18px;
  color: var(--muted);
  font-size: 12px;
  text-align: center;
}

.foot a {
  color: var(--green);
  font-weight: 600;
  text-decoration: underline;
  text-underline-offset: 3px;
}
</style>

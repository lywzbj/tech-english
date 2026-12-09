<script setup lang="ts">
import { onMounted, onUnmounted } from 'vue'
import { useRouter } from 'vue-router'
import { useAuthStore } from '@/stores/auth'

const auth = useAuthStore()
const router = useRouter()

function handleExpired() {
  auth.clearSession()
  const authPages = ['login', 'register', 'setup']
  if (!authPages.includes(String(router.currentRoute.value.name))) {
    router.replace({ name: auth.setupRequired ? 'setup' : 'login' })
  }
}

onMounted(() => window.addEventListener('auth:expired', handleExpired))
onUnmounted(() => window.removeEventListener('auth:expired', handleExpired))
</script>

<template>
  <router-view />
</template>

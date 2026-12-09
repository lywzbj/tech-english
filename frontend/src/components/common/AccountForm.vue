<script setup lang="ts">
import { reactive, ref } from 'vue'
import type { FormInstance, FormRules } from 'element-plus'

defineProps<{
  loading: boolean
  submitLabel: string
}>()

const emit = defineEmits<{
  submit: [payload: { email: string; password: string; displayName: string }]
}>()

const formRef = ref<FormInstance>()

const form = reactive({
  email: '',
  password: '',
  confirmPassword: '',
  displayName: '',
})

const rules: FormRules<typeof form> = {
  email: [
    { required: true, message: '请输入邮箱', trigger: 'blur' },
    { pattern: /^[^\s@]+@[^\s@]+$/, message: '邮箱格式不正确', trigger: 'blur' },
  ],
  password: [
    { required: true, message: '请输入密码', trigger: 'blur' },
    { min: 8, max: 72, message: '密码长度需要 8-72 位', trigger: 'blur' },
  ],
  confirmPassword: [
    { required: true, message: '请再次输入密码', trigger: 'blur' },
    {
      validator: (_rule, value, callback) => {
        if (value !== form.password) callback(new Error('两次输入的密码不一致'))
        else callback()
      },
      trigger: 'blur',
    },
  ],
}

async function submit() {
  if (!formRef.value) return
  const valid = await formRef.value.validate().catch(() => false)
  if (!valid) return
  emit('submit', {
    email: form.email.trim(),
    password: form.password,
    displayName: form.displayName.trim() || form.email.split('@')[0],
  })
}
</script>

<template>
  <el-form ref="formRef" :model="form" :rules="rules" label-position="top" @submit.prevent="submit">
    <el-form-item label="称呼" prop="displayName">
      <el-input v-model="form.displayName" size="large" placeholder="例如 Alex" maxlength="80" />
    </el-form-item>
    <el-form-item label="邮箱" prop="email">
      <el-input v-model="form.email" size="large" placeholder="you@example.com" />
    </el-form-item>
    <el-form-item label="密码" prop="password">
      <el-input v-model="form.password" type="password" show-password size="large" placeholder="至少 8 位" />
    </el-form-item>
    <el-form-item label="确认密码" prop="confirmPassword">
      <el-input
        v-model="form.confirmPassword"
        type="password"
        show-password
        size="large"
        placeholder="再输入一次"
        @keyup.enter="submit"
      />
    </el-form-item>
    <el-button type="primary" size="large" class="submit" :loading="loading" @click="submit">
      {{ submitLabel }}
    </el-button>
  </el-form>
</template>

<style scoped>
.submit {
  width: 100%;
  margin-top: 6px;
}
</style>

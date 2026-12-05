import { createRouter, createWebHistory } from 'vue-router'
import { useAuthStore } from '@/stores/auth'

declare module 'vue-router' {
  interface RouteMeta {
    public?: boolean
    title?: string
  }
}

const router = createRouter({
  history: createWebHistory(),
  scrollBehavior: (to, from, savedPosition) => {
    if (savedPosition) return savedPosition
    // Query-only updates (e.g. the reading tag filter) must not jump to the top.
    if (to.path === from.path) return false
    return { top: 0 }
  },
  routes: [
    {
      path: '/setup',
      name: 'setup',
      component: () => import('@/views/auth/SetupView.vue'),
      meta: { public: true, title: '创建账号' },
    },
    {
      path: '/login',
      name: 'login',
      component: () => import('@/views/auth/LoginView.vue'),
      meta: { public: true, title: '登录' },
    },
    {
      path: '/onboarding',
      name: 'onboarding',
      component: () => import('@/views/auth/OnboardingView.vue'),
      meta: { title: '设定目标' },
    },
    {
      path: '/',
      component: () => import('@/layouts/AppShell.vue'),
      children: [
        {
          path: '',
          name: 'dashboard',
          component: () => import('@/views/dashboard/DashboardView.vue'),
          meta: { title: '今日学习' },
        },
        {
          path: 'plan',
          name: 'plan',
          component: () => import('@/views/plan/PlanView.vue'),
          meta: { title: '学习计划' },
        },
        {
          path: 'grammar',
          name: 'grammar',
          component: () => import('@/views/grammar/GrammarPathView.vue'),
          meta: { title: '语法闯关' },
        },
        {
          // Static segment; vue-router prefers it over the dynamic 'grammar/:slug' below.
          path: 'grammar/tree',
          name: 'grammar-tree',
          component: () => import('@/views/grammar/GrammarTreeView.vue'),
          meta: { title: '知识树' },
        },
        {
          path: 'grammar/:slug',
          name: 'grammar-lesson',
          component: () => import('@/views/grammar/GrammarLessonView.vue'),
          meta: { title: '语法课' },
        },
        {
          path: 'grammar/:slug/practice',
          name: 'grammar-practice',
          component: () => import('@/views/grammar/GrammarPracticeView.vue'),
          meta: { title: '语法练习' },
        },
        {
          path: 'grammar/:slug/wrong',
          name: 'grammar-wrong',
          component: () => import('@/views/grammar/GrammarWrongView.vue'),
          meta: { title: '最近错题' },
        },
        {
          path: 'exams',
          name: 'exams',
          component: () => import('@/views/exams/ExamListView.vue'),
          meta: { title: '试卷' },
        },
        {
          // Static segment; vue-router prefers it over the dynamic 'exams/:id' below.
          path: 'exams/attempts/:attemptId',
          name: 'exam-attempt',
          component: () => import('@/views/exams/ExamAttemptResultView.vue'),
          meta: { title: '作答成绩' },
        },
        {
          path: 'exams/:id',
          name: 'exam-detail',
          component: () => import('@/views/exams/ExamDetailView.vue'),
          meta: { title: '试卷详情' },
        },
        {
          path: 'exams/:id/practice',
          name: 'exam-practice',
          component: () => import('@/views/exams/ExamPracticeView.vue'),
          meta: { title: '试卷做题' },
        },
        {
          path: 'review',
          name: 'review',
          component: () => import('@/views/review/ReviewView.vue'),
          meta: { title: '到期复习' },
        },
        {
          path: 'vocabulary',
          name: 'vocabulary',
          component: () => import('@/views/vocabulary/VocabularyView.vue'),
          meta: { title: '词汇本' },
        },
        {
          path: 'reading',
          name: 'reading',
          component: () => import('@/views/reading/ReadingListView.vue'),
          meta: { title: '阅读实验室' },
        },
        {
          // Static segment; vue-router prefers it over the dynamic 'reading/:id' below.
          path: 'reading/tags',
          name: 'reading-tags',
          component: () => import('@/views/reading/TagManageView.vue'),
          meta: { title: '标签管理' },
        },
        {
          path: 'reading/:id/preview',
          name: 'reading-preview',
          component: () => import('@/views/reading/ReadingPreviewView.vue'),
          meta: { title: '阅读预习' },
        },
        {
          path: 'reading/:id',
          name: 'reading-detail',
          component: () => import('@/views/reading/ReadingDetailView.vue'),
          meta: { title: '阅读' },
        },
        {
          path: 'search',
          name: 'search',
          component: () => import('@/views/search/SearchView.vue'),
          meta: { title: '知识搜索' },
        },
        {
          path: 'settings',
          name: 'settings',
          component: () => import('@/views/settings/SettingsView.vue'),
          meta: { title: '设置' },
        },
      ],
    },
    {
      path: '/:pathMatch(.*)*',
      name: 'not-found',
      component: () => import('@/views/system/NotFoundView.vue'),
      meta: { title: '页面不存在' },
    },
  ],
})

router.beforeEach(async (to) => {
  const auth = useAuthStore()
  if (!auth.bootstrapped) {
    await auth.bootstrap()
  }

  if (to.meta.public) {
    if (auth.setupRequired && to.name !== 'setup') {
      return { name: 'setup' }
    }
    if (!auth.setupRequired && to.name === 'setup') {
      return auth.isAuthenticated
        ? { name: auth.isOnboarded ? 'dashboard' : 'onboarding' }
        : { name: 'login' }
    }
    if (auth.isAuthenticated && (to.name === 'login' || to.name === 'setup')) {
      return { name: auth.isOnboarded ? 'dashboard' : 'onboarding' }
    }
    return true
  }

  if (auth.setupRequired) {
    return { name: 'setup' }
  }
  if (!auth.isAuthenticated) {
    return { name: 'login', query: { redirect: to.fullPath } }
  }
  if (!auth.isOnboarded && to.name !== 'onboarding') {
    return { name: 'onboarding' }
  }
  if (auth.isOnboarded && to.name === 'onboarding') {
    return { name: 'dashboard' }
  }
  return true
})

router.afterEach((to) => {
  document.title = to.meta.title ? `${to.meta.title} · Tech English` : 'Tech English'
})

export default router

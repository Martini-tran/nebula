import { createRouter, createWebHistory } from 'vue-router'
import { pinia } from '../stores'
import { useAuthStore } from '../stores/auth'
import { getDesktopBridge } from '../utils/desktopBridge'

declare module 'vue-router' {
  interface RouteMeta {
    /** 需要登录：作品数据按账号隔离，未登录一律先去登录页 */
    requiresAuth?: boolean
  }
}

/**
 * 三套外壳：
 * - DefaultLayout：带页头页脚的公开展示页（首页 /）。
 * - WorkspaceLayout：工具型左导航工作区（作品、设定库、时间线、灵感）。
 * - 独立无壳：登录页 /login、写作台 /editor 与创作对话 /chat。
 */
const router = createRouter({
  history: createWebHistory(),
  scrollBehavior(to, from, savedPosition) {
    if (savedPosition) return savedPosition
    if (to.path !== from.path) return { top: 0 }
    return undefined
  },
  routes: [
    {
      path: '/',
      component: () => import('../layouts/DefaultLayout.vue'),
      children: [
        {
          path: '',
          name: 'home',
          component: () => import('../views/home/index.vue'),
        },
        {
          // 免登录公开 MCP 接入指南页（供访客浏览与 AI Agent 直接读取自动接入）
          path: 'mcp-guide',
          name: 'mcp-guide',
          component: () => import('../views/mcp/guide.vue'),
        },
      ],
    },
    {
      path: '/',
      component: () => import('../layouts/WorkspaceLayout.vue'),
      children: [
        {
          path: 'works',
          name: 'works',
          component: () => import('../views/works/index.vue'),
          meta: { requiresAuth: true },
        },
        {
          path: 'works/:id',
          name: 'work-detail',
          component: () => import('../views/works/detail.vue'),
          meta: { requiresAuth: true },
        },
        {
          path: 'characters',
          name: 'characters',
          component: () => import('../views/characters/index.vue'),
          meta: { requiresAuth: true },
        },
        {
          path: 'casting',
          name: 'casting',
          component: () => import('../views/casting/index.vue'),
          meta: { requiresAuth: true },
        },
        {
          path: 'models',
          name: 'models',
          component: () => import('../views/models/index.vue'),
          meta: { requiresAuth: true },
        },
        {
          path: 'studio3d/scenes',
          name: 'studio3d-scenes',
          component: () => import('../views/studio3d/scenes/index.vue'),
          meta: { requiresAuth: true },
        },
        {
          path: 'studio3d/renders',
          name: 'studio3d-renders',
          component: () => import('../views/studio3d/renders/index.vue'),
          meta: { requiresAuth: true },
        },
        {
          path: 'storyboard',
          name: 'storyboard',
          component: () => import('../views/storyboard/index.vue'),
          meta: { requiresAuth: true },
        },
        {
          path: 'canvas',
          name: 'video-canvas',
          component: () => import('../views/canvas/index.vue'),
          meta: { requiresAuth: true },
        },
        {
          path: 'episodes',
          name: 'episodes',
          component: () => import('../views/episodes/index.vue'),
          meta: { requiresAuth: true },
        },
        {
          path: 'lore',
          name: 'lore',
          component: () => import('../views/lore/index.vue'),
          meta: { requiresAuth: true },
        },
        {
          path: 'timeline',
          name: 'timeline',
          component: () => import('../views/timeline/index.vue'),
          meta: { requiresAuth: true },
        },
        {
          path: 'memory',
          name: 'memory',
          component: () => import('../views/memory/index.vue'),
          meta: { requiresAuth: true },
        },
        {
          path: 'prompts',
          name: 'prompts',
          component: () => import('../views/prompts/index.vue'),
          meta: { requiresAuth: true },
        },
        {
          path: 'skills',
          name: 'skills',
          component: () => import('../views/skills/index.vue'),
          meta: { requiresAuth: true },
        },
        {
          path: 'ideas',
          name: 'ideas',
          component: () => import('../views/ideas/index.vue'),
        },
        {
          path: 'discover',
          redirect: '/ideas',
        },
        {
          path: 'mcp',
          name: 'mcp',
          component: () => import('../views/mcp/index.vue'),
        },
        {
          path: 'local-studio',
          name: 'local-studio',
          component: () => import('../views/local-studio/index.vue'),
        },
        {
          path: 'settings',
          name: 'settings',
          component: () => import('../views/settings/index.vue'),
          meta: { requiresAuth: true },
        },
      ],
    },
    {
      path: '/login',
      name: 'login',
      component: () => import('../views/login/index.vue'),
    },
    {
      // 远程 MCP OAuth 2.0 授权确认页（供 Gemini/Claude/ChatGPT 网页版连接器跳转）
      path: '/oauth/authorize',
      name: 'oauth-authorize',
      component: () => import('../views/mcp/oauth-authorize.vue'),
      meta: { requiresAuth: true },
    },
    {
      // 创作对话同样独占全屏（设计文档 7.6）；dialogId 为空即「新对话」草稿
      path: '/chat/:dialogId?',
      name: 'chat',
      component: () => import('../views/chat/index.vue'),
      meta: { requiresAuth: true },
    },
    {
      // 早期入口的兼容跳转，保留 ?q 等参数
      path: '/ai',
      redirect: (to) => ({ name: 'chat', query: to.query }),
    },
    {
      path: '/editor/:workId/:chapterId?',
      name: 'editor',
      component: () => import('../views/editor/index.vue'),
      meta: { requiresAuth: true },
    },
    {
      path: '/:pathMatch(.*)*',
      redirect: '/',
    },
  ],
})

router.beforeEach(async (to) => {
  const authStore = useAuthStore(pinia)
  if (!authStore.isLoggedIn && authStore.canRestoreTrustedSession) {
    await authStore.tryRestoreTrustedSession()
  }
  // 桌面端客户端启动直接进入工作台（已登录进 /works，未登录直达 /login），跳过 Web 营销展示首页
  if (to.path === '/' && getDesktopBridge()) {
    return authStore.isLoggedIn ? '/works' : { name: 'login', query: { redirect: '/works' } }
  }
  if (to.meta.requiresAuth && !authStore.isLoggedIn) {
    return { name: 'login', query: { redirect: to.fullPath } }
  }
  if (to.name === 'login' && authStore.isLoggedIn) {
    const raw = to.query.redirect
    const target = typeof raw === 'string' && raw.startsWith('/') && !raw.startsWith('//') ? raw : '/works'
    return target
  }
  return true
})

export default router

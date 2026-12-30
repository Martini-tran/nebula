import { createRouter, createWebHistory } from 'vue-router'
import CommerceLayout from '../layouts/CommerceLayout.vue'

const router = createRouter({
  history: createWebHistory(),
  routes: [
    {
      path: '/',
      component: CommerceLayout,
      redirect: '/projects',
      children: [
        {
          path: 'products',
          name: 'Products',
          component: () => import('../views/ProductsView.vue'),
          meta: { title: '商品资产库' },
        },
        {
          path: 'projects',
          name: 'Projects',
          component: () => import('../views/ProjectsView.vue'),
          meta: { title: '带货项目与分镜台' },
        },
        {
          path: 'templates',
          name: 'Templates',
          component: () => import('../views/TemplatesView.vue'),
          meta: { title: '爆款公式与提示词工坊' },
        },
        {
          path: 'compliance',
          name: 'Compliance',
          component: () => import('../views/ComplianceView.vue'),
          meta: { title: '广告法合规体检' },
        },
        {
          path: 'local-studio',
          name: 'LocalStudio',
          component: () => import('../views/LocalStudioView.vue'),
          meta: { title: '桌面本地工作站' },
        },
      ],
    },
  ],
})

export default router

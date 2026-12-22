<script setup lang="ts">
import { useRoute, useRouter } from 'vue-router'
import { Icon } from '@iconify/vue'
import { buildMockLoginResult } from '../api/auth'
import { MOCK_TOKEN, isMockMode, setMockMode } from '../api/mock'
import { useAuthStore } from '../stores/auth'

const route = useRoute()
const router = useRouter()
const authStore = useAuthStore()

const toggle = async () => {
  const next = !isMockMode.value
  setMockMode(next)

  if (next) {
    if (!authStore.isLoggedIn) {
      authStore.login(buildMockLoginResult('demo'))
    }
    if (route.name === 'login') {
      const raw = route.query.redirect
      const target = typeof raw === 'string' && raw.startsWith('/') && !raw.startsWith('//') ? raw : '/works'
      await router.replace(target)
      return
    }
  } else if (authStore.token === MOCK_TOKEN) {
    authStore.logout()
  }

  // 刷新当前视图，确保已加载的数据立即切换到对应数据源
  window.location.reload()
}
</script>

<template>
  <button
    type="button"
    :class="['mock-toggle', { 'mock-toggle--on': isMockMode }]"
    :aria-pressed="isMockMode"
    :title="isMockMode ? '当前为无后端 Mock 模式（全部本地假数据），点击切回真实后端' : '当前走真实后端接口，点击开启无后端 Mock 模式'"
    @click="toggle"
  >
    <span class="mock-toggle__dot" aria-hidden="true" />
    <Icon :icon="isMockMode ? 'lucide:flask-conical' : 'lucide:server'" class="mock-toggle__icon" />
    <span>{{ isMockMode ? 'Mock' : '后端' }}</span>
  </button>
</template>

<style scoped lang="scss">
.mock-toggle {
  display: inline-flex;
  align-items: center;
  gap: 0.32rem;
  height: 2.25rem;
  padding: 0 0.65rem;
  border: 1px solid var(--color-border);
  border-radius: var(--radius-md);
  background: var(--color-bg-surface);
  color: var(--color-text-secondary);
  font-size: 0.78rem;
  font-weight: 700;
  cursor: pointer;
  white-space: nowrap;
  transition:
    border-color 0.18s ease,
    background 0.18s ease,
    color 0.18s ease;
}

.mock-toggle:hover {
  border-color: var(--color-brand);
  color: var(--color-text-primary);
}

.mock-toggle--on {
  border-color: color-mix(in srgb, var(--color-warning) 45%, var(--color-border));
  background: color-mix(in srgb, var(--color-warning) 12%, var(--color-bg-surface));
  color: var(--color-warning);
}

.mock-toggle__dot {
  width: 0.42rem;
  height: 0.42rem;
  border-radius: 999px;
  background: var(--color-text-secondary);
  opacity: 0.55;
}

.mock-toggle--on .mock-toggle__dot {
  background: var(--color-warning);
  opacity: 1;
}

.mock-toggle__icon {
  width: 0.9rem;
  height: 0.9rem;
}
</style>

<script setup lang="ts">
import { ref } from 'vue'
import AppSidebar from '../components/layout/AppSidebar.vue'
import AppHeader from '../components/layout/AppHeader.vue'
import QuickCapture from '../components/QuickCapture.vue'
import FocusHost from '../components/focus/FocusHost.vue'
import SearchPalette from '../components/search/SearchPalette.vue'
import { useSettingsStore } from '../stores/settings'
import { useReminders } from '../composables/useReminders'

// 偏好先用本机缓存渲染，再从服务端取一次最新的
useSettingsStore().load()
useReminders()

const SIDEBAR_KEY = 'nebula-space:sidebar-collapsed'
const sidebarCollapsed = ref((() => {
  try {
    return localStorage.getItem(SIDEBAR_KEY) === '1'
  } catch {
    return false
  }
})())
const mobileOpen = ref(false)

const toggleSidebar = () => {
  sidebarCollapsed.value = !sidebarCollapsed.value
  try {
    localStorage.setItem(SIDEBAR_KEY, sidebarCollapsed.value ? '1' : '0')
  } catch {
    // 存储不可用时仅保持当前会话状态
  }
}
</script>

<template>
  <div class="shell">
    <AppSidebar
      :collapsed="sidebarCollapsed"
      :mobile-open="mobileOpen"
      @toggle-collapse="toggleSidebar"
      @close-mobile="mobileOpen = false"
    />
    <div class="shell__body">
      <AppHeader
        :sidebar-collapsed="sidebarCollapsed"
        @open-mobile="mobileOpen = true"
      />
      <main class="shell__main">
        <router-view v-slot="{ Component, route }">
          <transition name="view-fade" mode="out-in">
            <component :is="Component" :key="route.path" />
          </transition>
        </router-view>
      </main>
    </div>
    <QuickCapture />
    <FocusHost />
    <SearchPalette />
  </div>
</template>

<style scoped lang="scss">
.shell {
  display: flex;
  min-height: 100vh;
}

.shell__body {
  display: flex;
  flex-direction: column;
  flex: 1;
  min-width: 0;
}

.shell__main {
  flex: 1;
  min-width: 0;
}

.view-fade-enter-active {
  transition:
    opacity var(--duration-enter) var(--ease-soft),
    transform var(--duration-enter) var(--ease-soft);
}

.view-fade-leave-active {
  transition: opacity var(--duration-leave) ease-out;
}

.view-fade-enter-from {
  opacity: 0;
  transform: translateY(4px);
}

.view-fade-leave-to {
  opacity: 0;
}

@media (prefers-reduced-motion: reduce) {
  .view-fade-enter-active,
  .view-fade-leave-active {
    transition: none;
  }

  .view-fade-enter-from,
  .view-fade-leave-to {
    transform: none;
  }
}
</style>

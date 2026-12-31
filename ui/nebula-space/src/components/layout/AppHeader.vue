<script setup lang="ts">
/**
 * 极简顶部工具条：只保留移动端抽屉按钮、当前模块标识、全局搜索、专注胶囊、主题与账号菜单。
 */
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { Icon } from '@iconify/vue'
import ThemeToggle from '../ThemeToggle.vue'
import { logout as logoutApi } from '../../api/auth'
import { useAuthStore } from '../../stores/auth'
import { useBadgeStore } from '../../stores/badges'
import { useFocusStore } from '../../stores/focus'
import { useSettingsStore } from '../../stores/settings'
import { quickCapture } from '../../composables/useQuickCapture'
import { searchPalette } from '../../composables/useSearchPalette'
import { MODULES } from '../../config/modules'

defineProps<{
  sidebarCollapsed: boolean
}>()

const emit = defineEmits<{
  'open-mobile': []
}>()

const route = useRoute()
const router = useRouter()
const authStore = useAuthStore()
const badges = useBadgeStore()
const focus = useFocusStore()
const settings = useSettingsStore()

const isMac = /Mac|iPhone|iPad/.test(navigator.platform)

const pill = computed(() => {
  const sec = focus.remainingSec
  const clock = `${String(Math.floor(sec / 60)).padStart(2, '0')}:${String(sec % 60).padStart(2, '0')}`
  if (focus.phase === 'break') return { icon: 'lucide:coffee', text: clock }
  if (focus.phase === 'ask') return { icon: 'lucide:timer', text: '完成一轮' }
  return { icon: focus.paused ? 'lucide:pause' : 'lucide:timer', text: clock }
})

const currentContext = computed(() => {
  const mod = MODULES.find((m) => route.path.startsWith(m.path))
  if (mod) return { icon: mod.icon, label: mod.label }
  if (route.path.startsWith('/review/report')) return { icon: 'lucide:file-pen-line', label: '日报与周报' }
  if (route.path.startsWith('/review')) return { icon: 'lucide:calendar-check', label: '周回顾' }
  if (route.path.startsWith('/settings')) return { icon: 'lucide:settings', label: '设置' }
  if (route.path.startsWith('/focus')) return { icon: 'lucide:timer', label: '专注' }
  return { icon: 'lucide:compass', label: '个人空间' }
})

const userOpen = ref(false)
const userRef = ref<HTMLElement | null>(null)

watch(() => route.fullPath, () => (userOpen.value = false))
watch(
  () => route.path,
  () => authStore.isLoggedIn && badges.refresh(),
  { immediate: true },
)

const onDocClick = (event: MouseEvent) => {
  const target = event.target as Node
  if (userOpen.value && !userRef.value?.contains(target)) userOpen.value = false
}
const onKeydown = (event: KeyboardEvent) => {
  if (event.key === 'Escape') userOpen.value = false
}

onMounted(() => {
  document.addEventListener('click', onDocClick)
  window.addEventListener('keydown', onKeydown)
})
onBeforeUnmount(() => {
  document.removeEventListener('click', onDocClick)
  window.removeEventListener('keydown', onKeydown)
})

const initial = computed(() => authStore.displayName.trim().charAt(0).toUpperCase() || '我')

const onLogout = async () => {
  userOpen.value = false
  try {
    await logoutApi()
  } catch {
    // 服务端会话可能已过期，本地照样清掉
  }
  authStore.logout()
  router.push({ name: 'login' })
}
</script>

<template>
  <header class="topbar">
    <div class="topbar__inner">
      <div class="topbar__left">
        <button
          type="button"
          class="topbar__menu"
          aria-label="打开导航菜单"
          @click="emit('open-mobile')"
        >
          <Icon icon="lucide:menu" />
        </button>

        <div class="topbar__ctx">
          <Icon :icon="currentContext.icon" class="topbar__ctx-ico" />
          <span class="topbar__ctx-label">{{ currentContext.label }}</span>
        </div>
      </div>

      <button class="gsearch" type="button" aria-label="搜索全部（Ctrl+K）" @click="searchPalette.show()">
        <Icon icon="lucide:search" class="gsearch__ico" />
        <span class="gsearch__text">搜索任务、笔记、书签或会议…</span>
        <kbd class="gsearch__kbd">{{ isMac ? '⌘' : 'Ctrl' }} K</kbd>
      </button>

      <div class="topbar__right">
        <button
          v-if="focus.phase !== 'idle' && !focus.expanded"
          class="pill"
          type="button"
          :title="focus.running?.taskTitle ?? focus.result?.taskTitle"
          @click="focus.expanded = true"
        >
          <Icon :icon="pill.icon" />
          <span>{{ pill.text }}</span>
        </button>

        <button
          class="topbar__add"
          type="button"
          title="快速记录（Ctrl+Shift+Space）"
          aria-label="快速记录"
          @click="quickCapture.show(settings.data.captureMode)"
        >
          <Icon icon="lucide:plus" />
        </button>

        <ThemeToggle />

        <div v-if="authStore.isLoggedIn" ref="userRef" class="user">
          <button
            class="avatar"
            type="button"
            :title="authStore.displayName"
            :aria-expanded="userOpen"
            aria-haspopup="menu"
            @click="userOpen = !userOpen"
          >
            {{ initial }}
          </button>
          <transition name="pop">
            <div v-if="userOpen" class="user__panel surface" role="menu">
              <div class="user__who">
                <b>{{ authStore.displayName }}</b>
                <small>Nebula 统一账号</small>
              </div>
              <router-link class="user__item" :to="{ path: '/review/report', query: { type: 'day' } }" role="menuitem">
                <Icon icon="lucide:file-pen-line" />日报与周报
              </router-link>
              <router-link class="user__item" to="/review" role="menuitem">
                <Icon icon="lucide:calendar-check" />周回顾
              </router-link>
              <router-link class="user__item" to="/settings" role="menuitem">
                <Icon icon="lucide:settings" />设置
              </router-link>
              <div class="user__sep" />
              <button class="user__item user__item--danger" type="button" role="menuitem" @click="onLogout">
                <Icon icon="lucide:log-out" />退出登录
              </button>
            </div>
          </transition>
        </div>
      </div>
    </div>
  </header>
</template>

<style scoped lang="scss">
.topbar {
  position: sticky;
  top: env(safe-area-inset-top, 0px);
  z-index: 40;
  height: var(--header-height);
  border-bottom: 1px solid var(--color-border);
  background: color-mix(in srgb, var(--color-bg-canvas) 88%, transparent);
  backdrop-filter: blur(10px);
}

.topbar__inner {
  display: flex;
  align-items: center;
  gap: 0.75rem;
  height: 100%;
  max-width: var(--container-max-width);
  margin: 0 auto;
  padding-inline: var(--space-page-x);
}

.topbar__left {
  display: flex;
  align-items: center;
  gap: 0.6rem;
  min-width: 0;
}

.topbar__menu {
  display: none;
  place-items: center;
  width: 2.15rem;
  height: 2.15rem;
  border: 1px solid var(--color-border);
  border-radius: var(--radius-md);
  background: var(--color-bg-surface);
  color: var(--color-text-primary);
  cursor: pointer;
}

.topbar__menu svg {
  width: 1.1rem;
  height: 1.1rem;
}

.topbar__ctx {
  display: inline-flex;
  align-items: center;
  gap: 0.45rem;
  min-width: 0;
}

.topbar__ctx-ico {
  width: 1rem;
  height: 1rem;
  color: var(--color-brand);
  flex: none;
}

.topbar__ctx-label {
  font-size: 0.92rem;
  font-weight: 700;
  letter-spacing: -0.01em;
  color: var(--color-text-primary);
  white-space: nowrap;
}

.gsearch {
  display: flex;
  align-items: center;
  gap: 0.5rem;
  flex: 1;
  max-width: 24rem;
  height: 2.15rem;
  margin-left: auto;
  padding: 0 0.65rem;
  border: 1px solid var(--color-border);
  border-radius: var(--radius-md);
  background: var(--color-bg-surface);
  color: var(--color-text-secondary);
  font-size: 0.84rem;
  cursor: pointer;
  transition:
    border-color 0.15s ease,
    color 0.15s ease;
}

.gsearch:hover {
  border-color: var(--color-border-strong);
  color: var(--color-text-primary);
}

.gsearch__ico {
  width: 0.95rem;
  height: 0.95rem;
  flex: none;
}

.gsearch__text {
  flex: 1;
  overflow: hidden;
  text-align: left;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.gsearch__kbd {
  flex: none;
  font-size: 0.68rem;
  white-space: nowrap;
}

.topbar__right {
  display: flex;
  align-items: center;
  gap: 0.45rem;
  flex: none;
}

.topbar__add {
  display: none;
  place-items: center;
  width: 2.15rem;
  height: 2.15rem;
  border: 0;
  border-radius: var(--radius-md);
  background: var(--color-ink);
  color: var(--color-on-ink);
  cursor: pointer;
}

.topbar__add svg {
  width: 1.05rem;
  height: 1.05rem;
}

.pill {
  display: inline-flex;
  align-items: center;
  gap: 0.35rem;
  height: 2.15rem;
  padding: 0 0.7rem;
  border: 1px solid color-mix(in srgb, var(--color-danger) 35%, var(--color-border));
  border-radius: 999px;
  background: var(--color-danger-soft);
  color: var(--color-danger);
  font-family: var(--font-mono);
  font-size: 0.8rem;
  font-weight: 700;
  font-variant-numeric: tabular-nums;
  cursor: pointer;
}

.pill svg {
  width: 0.9rem;
  height: 0.9rem;
}

.user {
  position: relative;
}

.avatar {
  display: grid;
  place-items: center;
  width: 2.15rem;
  height: 2.15rem;
  border: 1px solid var(--color-border);
  border-radius: var(--radius-md);
  background: var(--color-brand-soft);
  color: var(--color-brand);
  font-size: 0.85rem;
  font-weight: 800;
  cursor: pointer;
  transition: border-color 0.15s ease;
}

.avatar:hover {
  border-color: var(--color-brand);
}

.user__panel {
  position: absolute;
  top: calc(100% + 0.5rem);
  right: 0;
  z-index: 60;
  width: 13.5rem;
  padding: 0.35rem;
  box-shadow: var(--shadow-lg);
}

.user__who {
  display: flex;
  flex-direction: column;
  padding: 0.5rem 0.6rem 0.6rem;
  border-bottom: 1px solid var(--color-border);
  margin-bottom: 0.25rem;
}

.user__who b {
  font-size: 0.9rem;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.user__who small {
  font-size: 0.74rem;
  color: var(--color-text-secondary);
}

.user__item {
  display: flex;
  align-items: center;
  gap: 0.55rem;
  width: 100%;
  padding: 0.48rem 0.6rem;
  border: 0;
  border-radius: var(--radius-sm);
  background: none;
  color: var(--color-text-primary);
  text-align: left;
  font-size: 0.85rem;
  font-weight: 500;
  cursor: pointer;
}

.user__item svg {
  width: 0.95rem;
  height: 0.95rem;
  color: var(--color-text-secondary);
  flex: none;
}

.user__item:hover {
  background: var(--color-bg-soft);
}

.user__item--danger:hover,
.user__item--danger:hover svg {
  color: var(--color-danger);
}

.user__sep {
  height: 1px;
  margin: 0.25rem 0.35rem;
  background: var(--color-border);
}

.pop-enter-active,
.pop-leave-active {
  transition:
    opacity 0.14s ease,
    transform 0.14s var(--ease-soft);
}

.pop-enter-from,
.pop-leave-to {
  opacity: 0;
  transform: translateY(-4px);
}

@media (max-width: 960px) {
  .topbar__menu,
  .topbar__add {
    display: inline-grid;
  }
}

@media (max-width: 640px) {
  .gsearch {
    flex: none;
    justify-content: center;
    width: 2.15rem;
    padding: 0;
  }

  .gsearch__text,
  .gsearch__kbd {
    display: none;
  }
}
</style>

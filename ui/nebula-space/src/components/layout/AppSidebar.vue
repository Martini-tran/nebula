<script setup lang="ts">
/**
 * 左侧可折叠导航栏：建筑 Bento 轨道层，收拢全部日常模块与工具箱。
 * 桌面端支持展开（232px）与图标轨道（68px）切换，移动端（<=960px）化为抽屉。
 */
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import { Icon } from '@iconify/vue'
import BrandMark from '../BrandMark.vue'
import { useBadgeStore } from '../../stores/badges'
import { useSettingsStore } from '../../stores/settings'
import { quickCapture } from '../../composables/useQuickCapture'
import { MAIN_MODULES, MODULES, MORE_MODULES, defaultHomePath } from '../../config/modules'

const props = defineProps<{
  collapsed: boolean
  mobileOpen: boolean
}>()

const emit = defineEmits<{
  'toggle-collapse': []
  'close-mobile': []
}>()

const route = useRoute()
const badges = useBadgeStore()
const settings = useSettingsStore()

const mainModules = computed(() => MAIN_MODULES.filter((m) => settings.isEnabled(m.key)))
const moreModules = computed(() => MORE_MODULES.filter((m) => settings.isEnabled(m.key)))
const activeKey = computed(() => MODULES.find((m) => route.path.startsWith(m.path))?.key)

const isMac = /Mac|iPhone|iPad/.test(navigator.platform)
const toolsExpanded = ref(true)

watch(
  () => route.fullPath,
  () => {
    if (props.mobileOpen) emit('close-mobile')
  },
)

const onKeydown = (event: KeyboardEvent) => {
  if (event.key === 'Escape' && props.mobileOpen) emit('close-mobile')
}

onMounted(() => window.addEventListener('keydown', onKeydown))
onBeforeUnmount(() => window.removeEventListener('keydown', onKeydown))

const openQuickCapture = () => {
  if (props.mobileOpen) emit('close-mobile')
  quickCapture.show(settings.data.captureMode)
}
</script>

<template>
  <transition name="backdrop">
    <div v-if="mobileOpen" class="rail-backdrop" aria-hidden="true" @click="emit('close-mobile')" />
  </transition>

  <aside
    class="rail"
    :class="{ 'rail--collapsed': collapsed, 'rail--open': mobileOpen }"
    aria-label="主导航"
  >
    <div class="rail__head">
      <router-link :to="defaultHomePath()" class="rail__brand" title="Space 个人空间">
        <BrandMark :size="28" />
        <span v-if="!collapsed || mobileOpen" class="rail__wordmark">Space</span>
      </router-link>

      <button
        type="button"
        class="rail__toggle rail__toggle--desktop"
        :title="collapsed ? '展开侧边栏' : '收起侧边栏'"
        :aria-label="collapsed ? '展开侧边栏' : '收起侧边栏'"
        @click="emit('toggle-collapse')"
      >
        <Icon :icon="collapsed ? 'lucide:panel-left-open' : 'lucide:panel-left-close'" />
      </button>

      <button
        type="button"
        class="rail__toggle rail__toggle--mobile"
        aria-label="关闭导航"
        @click="emit('close-mobile')"
      >
        <Icon icon="lucide:x" />
      </button>
    </div>

    <div class="rail__cta-wrap">
      <button
        type="button"
        class="rail__cta"
        :title="`快速记录（${isMac ? '⌘⇧Space' : 'Ctrl+Shift+Space'}）`"
        @click="openQuickCapture"
      >
        <Icon icon="lucide:plus" class="rail__cta-ico" />
        <span v-if="!collapsed || mobileOpen" class="rail__cta-label">快速记录</span>
        <kbd v-if="!collapsed || mobileOpen" class="rail__cta-kbd">{{ isMac ? '⌘⇧␣' : '⇧␣' }}</kbd>
      </button>
    </div>

    <nav class="rail__nav scrollbar-slim">
      <div class="rail__group">
        <p v-if="!collapsed || mobileOpen" class="rail__section-title">日常</p>
        <router-link
          v-for="m in mainModules"
          :key="m.key"
          :to="m.path"
          class="rail__item"
          :class="{ 'rail__item--active': activeKey === m.key }"
          :title="m.label"
          :aria-current="activeKey === m.key ? 'page' : undefined"
        >
          <Icon :icon="m.icon" class="rail__icon" />
          <span v-if="!collapsed || mobileOpen" class="rail__label">{{ m.label }}</span>
          <span
            v-if="badges.counts[m.key]"
            class="rail__badge"
            :class="{ 'rail__badge--dot': collapsed && !mobileOpen }"
          >
            {{ badges.counts[m.key] }}
          </span>
        </router-link>
      </div>

      <div v-if="moreModules.length" class="rail__group">
        <button
          v-if="!collapsed || mobileOpen"
          type="button"
          class="rail__section-btn"
          :aria-expanded="toolsExpanded"
          @click="toolsExpanded = !toolsExpanded"
        >
          <span>工具箱</span>
          <Icon :icon="toolsExpanded ? 'lucide:chevron-down' : 'lucide:chevron-right'" />
        </button>
        <div v-else class="rail__divider" aria-hidden="true" />

        <template v-if="toolsExpanded || (collapsed && !mobileOpen)">
          <router-link
            v-for="m in moreModules"
            :key="m.key"
            :to="m.path"
            class="rail__item"
            :class="{ 'rail__item--active': activeKey === m.key }"
            :title="m.label"
            :aria-current="activeKey === m.key ? 'page' : undefined"
          >
            <Icon :icon="m.icon" class="rail__icon" />
            <span v-if="!collapsed || mobileOpen" class="rail__label">{{ m.label }}</span>
          </router-link>
        </template>
      </div>
    </nav>

    <div class="rail__foot">
      <router-link
        to="/review"
        class="rail__item rail__item--subtle"
        :class="{ 'rail__item--active': route.path === '/review' }"
        title="周回顾"
      >
        <Icon icon="lucide:calendar-check" class="rail__icon" />
        <span v-if="!collapsed || mobileOpen" class="rail__label">周回顾</span>
      </router-link>
      <router-link
        :to="{ path: '/review/report', query: { type: 'day' } }"
        class="rail__item rail__item--subtle"
        :class="{ 'rail__item--active': route.path.startsWith('/review/report') }"
        title="日报与周报"
      >
        <Icon icon="lucide:file-pen-line" class="rail__icon" />
        <span v-if="!collapsed || mobileOpen" class="rail__label">日报周报</span>
      </router-link>
      <router-link
        to="/settings"
        class="rail__item rail__item--subtle"
        :class="{ 'rail__item--active': route.path.startsWith('/settings') }"
        title="设置"
      >
        <Icon icon="lucide:settings" class="rail__icon" />
        <span v-if="!collapsed || mobileOpen" class="rail__label">设置</span>
      </router-link>
    </div>
  </aside>
</template>

<style scoped lang="scss">
.rail-backdrop {
  display: none;
}

.rail {
  position: sticky;
  top: 0;
  z-index: 45;
  display: flex;
  flex-direction: column;
  flex: none;
  width: var(--sidebar-width);
  height: 100vh;
  background: var(--color-bg-rail);
  border-right: 1px solid var(--color-border);
  transition: width 0.2s var(--ease-soft);
}

.rail--collapsed {
  width: var(--sidebar-rail-width);
}

.rail__head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 0.4rem;
  height: var(--header-height);
  padding: 0 0.75rem 0 0.9rem;
  border-bottom: 1px solid var(--color-border);
  flex: none;
}

.rail--collapsed .rail__head {
  justify-content: center;
  padding: 0 0.5rem;
}

.rail__brand {
  display: inline-flex;
  align-items: center;
  gap: 0.55rem;
  min-width: 0;
}

.rail--collapsed .rail__brand {
  display: none;
}

.rail__wordmark {
  font-size: 1.02rem;
  font-weight: 800;
  letter-spacing: -0.025em;
  color: var(--color-text-primary);
}

.rail__toggle {
  display: inline-grid;
  place-items: center;
  width: 2rem;
  height: 2rem;
  border: 1px solid transparent;
  border-radius: var(--radius-md);
  background: none;
  color: var(--color-text-secondary);
  cursor: pointer;
  transition:
    background 0.15s ease,
    color 0.15s ease,
    border-color 0.15s ease;
}

.rail__toggle:hover {
  background: var(--color-bg-surface);
  border-color: var(--color-border);
  color: var(--color-text-primary);
}

.rail__toggle svg {
  width: 1.05rem;
  height: 1.05rem;
}

.rail__toggle--mobile {
  display: none;
}

.rail__cta-wrap {
  padding: 0.75rem 0.65rem 0.45rem;
  flex: none;
}

.rail__cta {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 0.45rem;
  width: 100%;
  height: 2.3rem;
  padding: 0 0.75rem;
  border: 0;
  border-radius: var(--radius-md);
  background: var(--color-ink);
  color: var(--color-on-ink);
  font-size: 0.85rem;
  font-weight: 600;
  cursor: pointer;
  transition:
    background 0.15s ease,
    transform 0.12s ease;
}

.rail__cta:hover {
  background: var(--color-ink-hover);
}

.rail__cta:active {
  transform: translateY(1px);
}

.rail--collapsed .rail__cta {
  padding: 0;
}

.rail__cta-ico {
  width: 1rem;
  height: 1rem;
  flex: none;
}

.rail__cta-label {
  flex: 1;
  text-align: left;
  white-space: nowrap;
}

.rail__cta-kbd {
  border-color: color-mix(in srgb, var(--color-on-ink) 24%, transparent);
  background: color-mix(in srgb, var(--color-on-ink) 12%, transparent);
  color: color-mix(in srgb, var(--color-on-ink) 86%, transparent);
  font-size: 0.66rem;
  line-height: 1.35;
}

.rail__nav {
  flex: 1;
  min-height: 0;
  overflow-y: auto;
  display: flex;
  flex-direction: column;
  gap: 0.9rem;
  padding: 0.35rem 0.6rem 0.75rem;
}

.rail__group {
  display: flex;
  flex-direction: column;
  gap: 0.125rem;
}

.rail__section-title,
.rail__section-btn {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 0.25rem 0.55rem 0.3rem;
  border: 0;
  background: none;
  color: var(--color-text-secondary);
  font-size: 0.74rem;
  font-weight: 600;
  text-align: left;
}

.rail__section-btn {
  cursor: pointer;
  border-radius: var(--radius-sm);
}

.rail__section-btn:hover {
  color: var(--color-text-primary);
}

.rail__section-btn svg {
  width: 0.85rem;
  height: 0.85rem;
}

.rail__divider {
  height: 1px;
  margin: 0.25rem 0.5rem 0.45rem;
  background: var(--color-border);
}

.rail__item {
  position: relative;
  display: flex;
  align-items: center;
  gap: 0.6rem;
  height: 2.2rem;
  padding: 0 0.6rem;
  border: 1px solid transparent;
  border-radius: var(--radius-md);
  color: var(--color-text-secondary);
  font-size: 0.875rem;
  font-weight: 500;
  white-space: nowrap;
  transition:
    background 0.14s ease,
    color 0.14s ease,
    border-color 0.14s ease;
}

.rail--collapsed .rail__item {
  justify-content: center;
  padding: 0;
}

.rail__item:hover {
  background: color-mix(in srgb, var(--color-bg-surface) 65%, transparent);
  color: var(--color-text-primary);
}

.rail__item--active,
.rail__item--active:hover {
  background: var(--color-bg-surface);
  border-color: var(--color-border);
  color: var(--color-text-primary);
  font-weight: 700;
}

.rail__item--active .rail__icon {
  color: var(--color-brand);
}

.rail__icon {
  width: 1.05rem;
  height: 1.05rem;
  flex: none;
}

.rail__label {
  flex: 1;
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
}

.rail__badge {
  min-width: 1.25rem;
  padding: 0 0.35rem;
  border-radius: 999px;
  background: var(--color-bg-soft);
  color: var(--color-text-secondary);
  font-family: var(--font-mono);
  font-size: 0.7rem;
  font-weight: 600;
  font-variant-numeric: tabular-nums;
  line-height: 1.2rem;
  text-align: center;
}

.rail__item--active .rail__badge {
  background: var(--color-brand-soft);
  color: var(--color-brand);
}

.rail__badge--dot {
  position: absolute;
  top: 0.2rem;
  right: 0.2rem;
  min-width: 0.95rem;
  padding: 0 0.2rem;
  font-size: 0.6rem;
  line-height: 0.95rem;
}

.rail__foot {
  display: flex;
  flex-direction: column;
  gap: 0.125rem;
  padding: 0.55rem 0.6rem 0.7rem;
  border-top: 1px solid var(--color-border);
  flex: none;
}

.rail__item--subtle {
  height: 2.05rem;
  font-size: 0.84rem;
}

.backdrop-enter-active,
.backdrop-leave-active {
  transition: opacity 0.2s ease;
}

.backdrop-enter-from,
.backdrop-leave-to {
  opacity: 0;
}

@media (max-width: 960px) {
  .rail-backdrop {
    display: block;
    position: fixed;
    inset: 0;
    z-index: 70;
    background: rgba(11, 14, 20, 0.48);
    backdrop-filter: blur(2px);
  }

  .rail {
    position: fixed;
    top: 0;
    left: 0;
    bottom: 0;
    z-index: 80;
    width: 15.5rem;
    transform: translateX(-100%);
    box-shadow: var(--shadow-lg);
    transition: transform 0.22s var(--ease-soft);
  }

  .rail--collapsed {
    width: 15.5rem;
  }

  .rail--open {
    transform: translateX(0);
  }

  .rail--collapsed .rail__head {
    justify-content: space-between;
    padding: 0 0.75rem 0 0.9rem;
  }

  .rail--collapsed .rail__brand {
    display: inline-flex;
  }

  .rail--collapsed .rail__item {
    justify-content: flex-start;
    padding: 0 0.6rem;
  }

  .rail--collapsed .rail__cta {
    padding: 0 0.75rem;
  }

  .rail__toggle--desktop {
    display: none;
  }

  .rail__toggle--mobile {
    display: inline-grid;
  }
}

@media (prefers-reduced-motion: reduce) {
  .rail,
  .backdrop-enter-active,
  .backdrop-leave-active {
    transition: none;
  }
}
</style>

<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { Icon } from '@iconify/vue'
import { ElButton, ElPopover, ElSegmented } from 'element-plus'
import BrandMark from '../BrandMark.vue'
import MockToggle from '../MockToggle.vue'
import ThemeToggle from '../ThemeToggle.vue'
import { navItems, product, socialLinks } from '../../data/product'
import type { NavItem } from '../../data/product'
import { logout as logoutApi } from '../../api/auth'
import { useAuthStore } from '../../stores/auth'
import { useThemeStore } from '../../stores/theme'
import { THEME_PRESETS, type ThemeMode } from '../../utils/theme'

const route = useRoute()
const router = useRouter()
const authStore = useAuthStore()
const themeStore = useThemeStore()

const scrolled = ref(false)
const mobileOpen = ref(false)
const userMenuOpen = ref(false)

const themeOptions = THEME_PRESETS.map((item) => ({ label: item.label, value: item.id }))

const avatarLetter = computed(() => {
  const name = authStore.displayName.trim()
  return name ? name.slice(0, 1).toUpperCase() : 'U'
})

const onScroll = () => {
  scrolled.value = window.scrollY > 8
}

onMounted(() => {
  onScroll()
  window.addEventListener('scroll', onScroll, { passive: true })
})

onBeforeUnmount(() => {
  window.removeEventListener('scroll', onScroll)
})

const isActive = (item: NavItem) => {
  if (item.kind !== 'route') return false
  if (item.href === '/') return route.path === '/'
  // 非首页：精确匹配或作为前缀（如 /works 命中 /works/1 详情页）
  return route.path === item.href || route.path.startsWith(`${item.href}/`)
}

const goLogin = () => {
  mobileOpen.value = false
  router.push({ name: 'login', query: { redirect: route.fullPath } })
}

const onLogout = async () => {
  mobileOpen.value = false
  userMenuOpen.value = false
  try {
    await logoutApi({
      deviceId: authStore.deviceId,
      trustedDeviceToken: authStore.trustedDeviceToken || undefined,
    })
  } catch {
    // 服务端会话可能已过期，本地照样清掉
  }
  authStore.logout()
  router.push('/')
}

const goAndClose = (path: string) => {
  userMenuOpen.value = false
  router.push(path)
}

const onNav = (item: NavItem) => {
  mobileOpen.value = false
  if (item.kind === 'soon') return
  if (item.kind === 'external') {
    window.open(item.href, '_blank', 'noopener')
    return
  }
  router.push(item.href)
}
</script>

<template>
  <header class="app-header" :class="{ 'app-header--scrolled': scrolled }">
    <div class="app-header__inner">
      <button class="brand" type="button" aria-label="回到首页" @click="router.push('/')">
        <BrandMark :size="34" />
        <span class="brand__name">{{ product.name }}</span>
      </button>

      <nav class="nav" aria-label="主导航">
        <button
          v-for="item in navItems"
          :key="item.label"
          type="button"
          class="nav__link"
          :class="{
            'nav__link--active': isActive(item),
            'nav__link--soon': item.kind === 'soon',
          }"
          :disabled="item.kind === 'soon'"
          :title="item.kind === 'soon' ? '即将上线' : undefined"
          @click="onNav(item)"
        >
          <Icon v-if="item.icon" :icon="item.icon" class="nav__icon" />
          {{ item.label }}
          <span v-if="item.kind === 'soon'" class="nav__badge">即将上线</span>
        </button>
      </nav>

      <div class="actions">
        <ElPopover
          v-if="authStore.isLoggedIn"
          v-model:visible="userMenuOpen"
          trigger="click"
          placement="bottom-end"
          :width="236"
          :show-arrow="false"
          popper-style="padding: 8px;"
        >
          <template #reference>
            <button
              class="avatar-btn"
              type="button"
              :title="authStore.displayName"
              aria-label="账号菜单"
            >
              {{ avatarLetter }}
            </button>
          </template>

          <div class="avatar-pop" role="menu">
            <div class="avatar-pop__head">
              <span class="avatar-pop__badge" aria-hidden="true">{{ avatarLetter }}</span>
              <div class="avatar-pop__meta">
                <strong>{{ authStore.displayName }}</strong>
                <small v-if="authStore.user?.username">@{{ authStore.user.username }}</small>
              </div>
            </div>

            <div class="avatar-pop__section">
              <button class="avatar-pop__item" type="button" role="menuitem" @click="goAndClose('/works')">
                <Icon icon="lucide:library" />
                我的作品
              </button>
              <button class="avatar-pop__item" type="button" role="menuitem" @click="goAndClose('/ideas')">
                <Icon icon="lucide:lightbulb" />
                灵感池
              </button>
              <button class="avatar-pop__item" type="button" role="menuitem" @click="goAndClose('/casting')">
                <Icon icon="lucide:clapperboard" />
                视觉定妆
              </button>
              <button class="avatar-pop__item" type="button" role="menuitem" @click="goAndClose('/storyboard')">
                <Icon icon="lucide:film" />
                分镜台
              </button>
              <button class="avatar-pop__item" type="button" role="menuitem" @click="goAndClose('/episodes')">
                <Icon icon="lucide:tv" />
                剧集发行
              </button>
              <button class="avatar-pop__item" type="button" role="menuitem" @click="goAndClose('/lore')">
                <Icon icon="lucide:book-marked" />
                设定库
              </button>
              <button class="avatar-pop__item" type="button" role="menuitem" @click="goAndClose('/timeline')">
                <Icon icon="lucide:clock-3" />
                时间线
              </button>
              <button class="avatar-pop__item" type="button" role="menuitem" @click="goAndClose('/settings')">
                <Icon icon="lucide:sliders-horizontal" />
                模型与存储
              </button>
            </div>

            <div class="avatar-pop__section">
              <ElSegmented
                :model-value="themeStore.currentTheme"
                :options="themeOptions"
                size="small"
                block
                @update:model-value="(val) => themeStore.apply(val as ThemeMode)"
              />
              <div class="avatar-pop__row">
                <span>数据源</span>
                <MockToggle />
              </div>
            </div>

            <div class="avatar-pop__section">
              <button
                class="avatar-pop__item avatar-pop__item--danger"
                type="button"
                role="menuitem"
                @click="onLogout"
              >
                <Icon icon="lucide:log-out" />
                退出登录
              </button>
            </div>
          </div>
        </ElPopover>

        <template v-else>
          <MockToggle />
          <ThemeToggle />
          <ElButton type="primary" class="login-btn" @click="goLogin">登录</ElButton>
        </template>

        <button
          class="menu-toggle"
          type="button"
          :aria-expanded="mobileOpen"
          aria-label="切换菜单"
          @click="mobileOpen = !mobileOpen"
        >
          <Icon :icon="mobileOpen ? 'lucide:x' : 'lucide:menu'" />
        </button>
      </div>
    </div>

    <transition name="sheet">
      <nav v-if="mobileOpen" class="mobile-nav" aria-label="移动端导航">
        <button
          v-for="item in navItems"
          :key="item.label"
          type="button"
          class="mobile-nav__link"
          :class="{ 'mobile-nav__link--soon': item.kind === 'soon' }"
          :disabled="item.kind === 'soon'"
          @click="onNav(item)"
        >
          <Icon v-if="item.icon" :icon="item.icon" />
          {{ item.label }}
          <span v-if="item.kind === 'soon'" class="nav__badge">即将上线</span>
        </button>

        <button v-if="authStore.isLoggedIn" type="button" class="mobile-nav__link" @click="onLogout">
          <Icon icon="lucide:log-out" />
          退出（{{ authStore.displayName }}）
        </button>
        <button v-else type="button" class="mobile-nav__link" @click="goLogin">
          <Icon icon="lucide:log-in" />
          登录
        </button>

        <div class="mobile-nav__socials">
          <a
            v-for="social in socialLinks"
            :key="social.label"
            class="icon-link"
            :href="social.href"
            target="_blank"
            rel="noopener"
            :aria-label="social.label"
          >
            <Icon :icon="social.icon" />
            <span>{{ social.label }}</span>
          </a>
        </div>
      </nav>
    </transition>
  </header>
</template>

<style scoped lang="scss">
.app-header {
  position: sticky;
  top: 0;
  z-index: 50;
  background: color-mix(in srgb, var(--color-bg-canvas) 94%, transparent);
  backdrop-filter: blur(16px) saturate(140%);
  -webkit-backdrop-filter: blur(16px) saturate(140%);
  border-bottom: 1px solid transparent;
  transition:
    border-color 0.25s var(--ease-soft),
    box-shadow 0.25s var(--ease-soft),
    background 0.25s var(--ease-soft);
}

.app-header--scrolled {
  background: color-mix(in srgb, var(--color-bg-surface) 96%, transparent);
  border-bottom-color: var(--color-border);
  box-shadow: var(--shadow-xs);
}

.app-header__inner {
  display: flex;
  align-items: center;
  gap: 1.5rem;
  max-width: var(--container-max-width);
  margin: 0 auto;
  padding: 0.75rem var(--space-page-x);
}

.brand {
  display: inline-flex;
  align-items: center;
  gap: 0.6rem;
  border: 0;
  background: none;
  cursor: pointer;
  padding: 0;
}

.brand__name {
  font-family: var(--font-serif);
  font-size: 1.24rem;
  font-weight: 700;
  letter-spacing: 0.02em;
  color: var(--color-text-primary);
}

.nav {
  display: flex;
  align-items: center;
  gap: 0.25rem;
  margin-right: auto;
}

.nav__link {
  display: inline-flex;
  align-items: center;
  gap: 0.35rem;
  border: 0;
  background: none;
  cursor: pointer;
  padding: 0.42rem 0.62rem;
  border-radius: var(--radius-md);
  font-size: 0.9rem;
  font-weight: 600;
  white-space: nowrap;
  color: var(--color-text-secondary);
  transition:
    color 0.2s ease,
    background 0.2s ease;
}

.nav__link:hover:not(.nav__link--soon),
.nav__link--active {
  color: var(--color-brand);
  background: var(--color-brand-soft);
}

.nav__link--soon {
  cursor: default;
  opacity: 0.7;
}

.nav__icon {
  width: 1.05rem;
  height: 1.05rem;
}

.nav__badge {
  font-size: 0.6rem;
  font-weight: 700;
  line-height: 1;
  padding: 0.18rem 0.35rem;
  border-radius: 999px;
  color: var(--color-accent-text);
  background: var(--color-accent-soft);
  white-space: nowrap;
}

.actions {
  display: flex;
  align-items: center;
  gap: 0.5rem;
}

.avatar-menu {
  position: relative;
}

.avatar-btn {
  display: inline-grid;
  place-items: center;
  width: 2.15rem;
  height: 2.15rem;
  border: 1px solid var(--color-border-strong);
  border-radius: 999px;
  background: var(--color-brand-soft);
  color: var(--color-brand);
  font-size: 0.88rem;
  font-weight: 700;
  cursor: pointer;
  transition:
    border-color 0.18s var(--ease-soft),
    box-shadow 0.18s var(--ease-soft),
    transform 0.15s var(--ease-soft);
}

.avatar-btn:hover {
  border-color: var(--color-brand);
  box-shadow: 0 0 0 3px var(--color-brand-soft);
}

.avatar-pop {
  display: flex;
  flex-direction: column;
}

.avatar-pop__head {
  display: flex;
  align-items: center;
  gap: 0.65rem;
  padding: 0.5rem 0.55rem 0.65rem;
}

.avatar-pop__badge {
  display: inline-grid;
  place-items: center;
  width: 2rem;
  height: 2rem;
  border-radius: 999px;
  background: var(--color-brand-soft);
  color: var(--color-brand);
  font-size: 0.85rem;
  font-weight: 700;
  flex-shrink: 0;
}

.avatar-pop__meta {
  display: flex;
  flex-direction: column;
  min-width: 0;
}

.avatar-pop__meta strong {
  font-size: 0.88rem;
  font-weight: 700;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.avatar-pop__meta small {
  font-size: 0.74rem;
  color: var(--color-text-secondary);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.avatar-pop__section {
  display: flex;
  flex-direction: column;
  gap: 0.25rem;
  padding: 0.4rem 0;
  border-top: 1px solid var(--color-border);
}

.avatar-pop__item {
  display: flex;
  align-items: center;
  gap: 0.55rem;
  width: 100%;
  padding: 0.48rem 0.6rem;
  border: 0;
  border-radius: var(--radius-sm);
  background: transparent;
  color: var(--color-text-primary);
  font-size: 0.84rem;
  font-weight: 500;
  text-align: left;
  cursor: pointer;
  transition: background-color 0.14s var(--ease-soft);
}

.avatar-pop__item svg {
  width: 0.95rem;
  height: 0.95rem;
  color: var(--color-text-secondary);
}

.avatar-pop__item:hover {
  background: var(--color-bg-soft);
}

.avatar-pop__item--danger {
  color: var(--color-danger);
}

.avatar-pop__item--danger svg {
  color: var(--color-danger);
}

.avatar-pop__item--danger:hover {
  background: color-mix(in srgb, var(--color-danger) 10%, transparent);
}

.avatar-pop__row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 0.35rem 0.45rem 0.1rem;
  font-size: 0.78rem;
  color: var(--color-text-secondary);
}

.icon-link {
  display: inline-grid;
  place-items: center;
  width: 2.25rem;
  height: 2.25rem;
  border-radius: var(--radius-md);
  color: var(--color-text-secondary);
  transition:
    color 0.2s ease,
    background 0.2s ease;
}

.icon-link svg {
  width: 1.2rem;
  height: 1.2rem;
}

.icon-link:hover {
  color: var(--color-text-primary);
  background: var(--color-bg-soft);
}

.menu-toggle {
  display: none;
  width: 2.5rem;
  height: 2.5rem;
  place-items: center;
  border: 1px solid var(--color-border);
  border-radius: var(--radius-md);
  background: var(--color-bg-surface);
  color: var(--color-text-primary);
  cursor: pointer;
  font-size: 1.2rem;
}

.mobile-nav {
  display: none;
  flex-direction: column;
  gap: 0.25rem;
  padding: 0.5rem var(--space-page-x) 1rem;
  border-bottom: 1px solid var(--color-border);
  background: var(--color-bg-canvas);
}

.mobile-nav__link {
  display: flex;
  align-items: center;
  gap: 0.5rem;
  text-align: left;
  border: 0;
  background: none;
  cursor: pointer;
  padding: 0.7rem 0.75rem;
  border-radius: var(--radius-md);
  font-size: 1rem;
  font-weight: 600;
  color: var(--color-text-primary);
}

.mobile-nav__link:hover:not(.mobile-nav__link--soon) {
  background: var(--color-brand-soft);
  color: var(--color-brand);
}

.mobile-nav__link--soon {
  cursor: default;
  opacity: 0.7;
}

.mobile-nav__link svg {
  width: 1.1rem;
  height: 1.1rem;
}

.mobile-nav__socials {
  display: flex;
  gap: 0.5rem;
  margin-top: 0.5rem;
  padding-top: 0.75rem;
  border-top: 1px solid var(--color-border);
}

.mobile-nav__socials .icon-link {
  width: auto;
  gap: 0.45rem;
  padding: 0.5rem 0.75rem;
  font-size: 0.95rem;
  font-weight: 600;
  color: var(--color-text-primary);
}

.sheet-enter-active,
.sheet-leave-active {
  transition:
    opacity 0.2s ease,
    transform 0.2s ease;
}

.sheet-enter-from,
.sheet-leave-to {
  opacity: 0;
  transform: translateY(-6px);
}

@media (max-width: 960px) {
  .nav,
  .login-btn {
    display: none;
  }

  .menu-toggle {
    display: grid;
  }

  .mobile-nav {
    display: flex;
  }
}
</style>

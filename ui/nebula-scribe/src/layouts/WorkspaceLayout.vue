<script setup lang="ts">
/**
 * 工具工作区外壳（登录后业务页使用）：
 * 左侧固定导航栏（支持折叠为图标栏，窄屏切 ElDrawer）+ 右侧独立滚动内容区，无页脚干扰。
 */
import { computed, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { Icon } from '@iconify/vue'
import { ElDrawer, ElPopover, ElSegmented, ElTooltip } from 'element-plus'
import BrandMark from '../components/BrandMark.vue'
import MockToggle from '../components/MockToggle.vue'
import { fetchWorks } from '../api/work'
import { logout as logoutApi } from '../api/auth'
import { useAuthStore } from '../stores/auth'
import { useThemeStore } from '../stores/theme'
import { THEME_PRESETS, type ThemeMode } from '../utils/theme'
import type { WorkListItem } from '../types/work'

const route = useRoute()
const router = useRouter()
const authStore = useAuthStore()
const themeStore = useThemeStore()

const COLLAPSE_KEY = 'nebula-scribe:sidebar-collapsed'

const readCollapsed = () => {
  try {
    return localStorage.getItem(COLLAPSE_KEY) === '1'
  } catch {
    return false
  }
}

const collapsed = ref(readCollapsed())
const mobileDrawerOpen = ref(false)
const userMenuOpen = ref(false)

watch(collapsed, (val) => {
  try {
    localStorage.setItem(COLLAPSE_KEY, val ? '1' : '0')
  } catch {
    // ignore
  }
})

const workspaceNav = [
  { label: '我的作品', href: '/works', icon: 'lucide:library' },
  { label: '人物', href: '/characters', icon: 'lucide:users' },
  { label: '视觉定妆', href: '/casting', icon: 'lucide:clapperboard' },
  { label: '分镜台', href: '/storyboard', icon: 'lucide:film' },
  { label: '视频画布', href: '/canvas', icon: 'lucide:workflow' },
  { label: '剧集发行', href: '/episodes', icon: 'lucide:tv' },
  { label: '设定库', href: '/lore', icon: 'lucide:book-marked' },
  { label: '时间线', href: '/timeline', icon: 'lucide:clock-3' },
  { label: '作品记忆', href: '/memory', icon: 'lucide:brain' },
  { label: '提示词工坊', href: '/prompts', icon: 'lucide:sparkles' },
  { label: '制片技能', href: '/skills', icon: 'lucide:book-open-check' },
  { label: '灵感', href: '/discover', icon: 'lucide:lightbulb' },
  { label: 'MCP 接入', href: '/mcp', icon: 'lucide:plug-zap' },
  { label: '模型与存储', href: '/settings', icon: 'lucide:sliders-horizontal' },
] as const

const themeOptions = THEME_PRESETS.map((item) => ({ label: item.label, value: item.id }))

const avatarLetter = computed(() => {
  const name = authStore.displayName.trim()
  return name ? name.slice(0, 1).toUpperCase() : 'U'
})

const isActive = (href: string) => {
  return route.path === href || route.path.startsWith(`${href}/`)
}

// ----------------------------------------------------------------- 最近作品快捷入口

const recentWorks = ref<WorkListItem[]>([])

const loadRecentWorks = async () => {
  if (!authStore.isLoggedIn) {
    recentWorks.value = []
    return
  }
  try {
    const page = await fetchWorks({ pageNum: 1, pageSize: 4, sort: 'recent' })
    recentWorks.value = page.records
  } catch {
    // 侧栏快捷区静默降级，不阻断主页面
  }
}

onMounted(() => {
  void loadRecentWorks()
})

watch(
  () => route.path,
  () => {
    mobileDrawerOpen.value = false
  },
)

const go = (path: string) => {
  mobileDrawerOpen.value = false
  userMenuOpen.value = false
  router.push(path)
}

const onLogout = async () => {
  userMenuOpen.value = false
  mobileDrawerOpen.value = false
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
</script>

<template>
  <div :class="['ws', { 'ws--collapsed': collapsed }]">
    <!-- 桌面端左侧导航栏 -->
    <aside class="ws__aside" aria-label="工作区导航">
      <div class="aside-inner">
        <header class="aside__brand">
          <button class="brand-btn" type="button" title="返回首页" @click="go('/')">
            <BrandMark :size="28" />
            <span v-if="!collapsed" class="brand-btn__name">Scribe</span>
          </button>
          <button
            class="icon-btn icon-btn--sm aside__toggle"
            type="button"
            :title="collapsed ? '展开侧边栏' : '收起侧边栏'"
            :aria-label="collapsed ? '展开侧边栏' : '收起侧边栏'"
            @click="collapsed = !collapsed"
          >
            <Icon :icon="collapsed ? 'lucide:panel-left-open' : 'lucide:panel-left-close'" />
          </button>
        </header>

        <nav class="aside__nav" aria-label="主导航">
          <ElTooltip
            v-for="item in workspaceNav"
            :key="item.href"
            :content="item.label"
            placement="right"
            :disabled="!collapsed"
          >
            <button
              type="button"
              :class="['nav-item', { 'nav-item--active': isActive(item.href) }]"
              :aria-current="isActive(item.href) ? 'page' : undefined"
              @click="go(item.href)"
            >
              <Icon :icon="item.icon" class="nav-item__icon" />
              <span v-if="!collapsed" class="nav-item__label">{{ item.label }}</span>
            </button>
          </ElTooltip>
        </nav>

        <section v-if="!collapsed && recentWorks.length" class="aside__recent" aria-label="最近作品">
          <div class="aside__section-head">
            <span>最近作品</span>
            <button
              class="aside__section-more"
              type="button"
              title="全部作品"
              @click="go('/works')"
            >
              全部
            </button>
          </div>
          <ul class="recent-list">
            <li
              v-for="work in recentWorks"
              :key="String(work.id)"
              :class="['recent-item', { 'recent-item--active': route.path === `/works/${work.id}` }]"
            >
              <button
                class="recent-item__main"
                type="button"
                :title="work.title"
                @click="go(`/works/${work.id}`)"
              >
                <span class="recent-item__dot" aria-hidden="true" />
                <span class="recent-item__title">{{ work.title }}</span>
              </button>
              <button
                class="recent-item__edit"
                type="button"
                :title="`进入《${work.title}》写作台`"
                :aria-label="`进入《${work.title}》写作台`"
                @click.stop="go(`/editor/${work.id}`)"
              >
                <Icon icon="lucide:pen-line" />
              </button>
            </li>
          </ul>
        </section>

        <div class="aside__spacer" />

        <footer class="aside__foot">
          <ElPopover
            v-if="authStore.isLoggedIn"
            v-model:visible="userMenuOpen"
            trigger="click"
            placement="right-end"
            :width="236"
            :show-arrow="false"
            popper-style="padding: 8px;"
          >
            <template #reference>
              <button
                class="account-btn"
                type="button"
                :title="authStore.displayName"
                aria-label="账号与偏好设置"
              >
                <span class="account-btn__avatar" aria-hidden="true">{{ avatarLetter }}</span>
                <span v-if="!collapsed" class="account-btn__info">
                  <strong>{{ authStore.displayName }}</strong>
                  <small v-if="authStore.user?.username">@{{ authStore.user.username }}</small>
                </span>
                <Icon v-if="!collapsed" icon="lucide:chevrons-up-down" class="account-btn__caret" />
              </button>
            </template>

            <div class="user-pop" role="menu">
              <div class="user-pop__section">
                <ElSegmented
                  :model-value="themeStore.currentTheme"
                  :options="themeOptions"
                  size="small"
                  block
                  @update:model-value="(val) => themeStore.apply(val as ThemeMode)"
                />
                <div class="user-pop__row">
                  <span>数据源</span>
                  <MockToggle />
                </div>
                <div v-if="authStore.isTrustedDevice" class="user-pop__row user-pop__row--trust">
                  <span>当前设备</span>
                  <span class="trust-pill">已信任 · 30天免登</span>
                </div>
              </div>

              <div class="user-pop__section">
                <button class="user-pop__item" type="button" role="menuitem" @click="go('/')">
                  <Icon icon="lucide:home" />
                  返回首页
                </button>
                <button
                  class="user-pop__item user-pop__item--danger"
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

          <button
            v-else
            class="nav-item"
            type="button"
            @click="go('/login')"
          >
            <Icon icon="lucide:log-in" class="nav-item__icon" />
            <span v-if="!collapsed" class="nav-item__label">登录</span>
          </button>
        </footer>
      </div>
    </aside>

    <!-- 右侧主内容区 -->
    <div class="ws__content">
      <!-- 移动端紧凑顶条 -->
      <header class="ws__mobile-bar">
        <button
          class="icon-btn"
          type="button"
          aria-label="打开导航菜单"
          @click="mobileDrawerOpen = true"
        >
          <Icon icon="lucide:menu" />
        </button>
        <button class="brand-btn" type="button" @click="go('/')">
          <BrandMark :size="24" />
          <span class="brand-btn__name">Scribe</span>
        </button>
      </header>

      <main class="ws__scroll">
        <router-view />
      </main>
    </div>

    <!-- 移动端抽屉导航 -->
    <ElDrawer
      v-model="mobileDrawerOpen"
      direction="ltr"
      size="256px"
      :with-header="false"
      class="ws-drawer"
    >
      <div class="aside-inner aside-inner--drawer">
        <header class="aside__brand">
          <button class="brand-btn" type="button" @click="go('/')">
            <BrandMark :size="28" />
            <span class="brand-btn__name">Scribe</span>
          </button>
          <button
            class="icon-btn icon-btn--sm"
            type="button"
            aria-label="关闭导航"
            @click="mobileDrawerOpen = false"
          >
            <Icon icon="lucide:x" />
          </button>
        </header>

        <nav class="aside__nav" aria-label="移动端工作区导航">
          <button
            v-for="item in workspaceNav"
            :key="item.href"
            type="button"
            :class="['nav-item', { 'nav-item--active': isActive(item.href) }]"
            @click="go(item.href)"
          >
            <Icon :icon="item.icon" class="nav-item__icon" />
            <span class="nav-item__label">{{ item.label }}</span>
          </button>
        </nav>

        <section v-if="recentWorks.length" class="aside__recent">
          <div class="aside__section-head">
            <span>最近作品</span>
          </div>
          <ul class="recent-list">
            <li v-for="work in recentWorks" :key="String(work.id)" class="recent-item">
              <button class="recent-item__main" type="button" @click="go(`/works/${work.id}`)">
                <span class="recent-item__dot" aria-hidden="true" />
                <span class="recent-item__title">{{ work.title }}</span>
              </button>
              <button
                class="recent-item__edit recent-item__edit--always"
                type="button"
                @click.stop="go(`/editor/${work.id}`)"
              >
                <Icon icon="lucide:pen-line" />
              </button>
            </li>
          </ul>
        </section>

        <div class="aside__spacer" />

        <div class="drawer-prefs">
          <ElSegmented
            :model-value="themeStore.currentTheme"
            :options="themeOptions"
            size="small"
            block
            @update:model-value="(val) => themeStore.apply(val as ThemeMode)"
          />
          <div class="user-pop__row">
            <span>数据源</span>
            <MockToggle />
          </div>
          <button
            v-if="authStore.isLoggedIn"
            class="user-pop__item user-pop__item--danger"
            type="button"
            @click="onLogout"
          >
            <Icon icon="lucide:log-out" />
            退出（{{ authStore.displayName }}）
          </button>
        </div>
      </div>
    </ElDrawer>
  </div>
</template>

<style scoped lang="scss">
.ws {
  display: flex;
  height: 100dvh;
  overflow: hidden;
  background: var(--color-bg-canvas);
}

.ws__aside {
  width: 14.5rem;
  flex-shrink: 0;
  border-right: 1px solid var(--color-border);
  background: var(--color-bg-surface);
  transition: width 0.22s var(--ease-soft);
}

.ws--collapsed .ws__aside {
  width: 4rem;
}

.aside-inner {
  display: flex;
  flex-direction: column;
  height: 100%;
  padding: 0.75rem 0.65rem;
}

.aside-inner--drawer {
  padding: 0;
}

.aside__brand {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 0.35rem;
  padding: 0.15rem 0.25rem 0.75rem;
}

.ws--collapsed .aside__brand {
  flex-direction: column;
  gap: 0.5rem;
  padding-inline: 0;
}

.brand-btn {
  display: inline-flex;
  align-items: center;
  gap: 0.55rem;
  border: 0;
  background: none;
  padding: 0.2rem;
  border-radius: var(--radius-md);
  color: var(--color-text-primary);
  cursor: pointer;
}

.brand-btn__name {
  font-family: var(--font-serif);
  font-size: 1.12rem;
  font-weight: 700;
  letter-spacing: 0.02em;
}

.aside__nav {
  display: flex;
  flex-direction: column;
  gap: 0.2rem;
}

.nav-item {
  display: flex;
  align-items: center;
  gap: 0.6rem;
  width: 100%;
  padding: 0.52rem 0.65rem;
  border: 0;
  border-radius: var(--radius-md);
  background: transparent;
  color: var(--color-text-secondary);
  font-size: 0.88rem;
  font-weight: 500;
  text-align: left;
  cursor: pointer;
  transition:
    background-color 0.15s var(--ease-soft),
    color 0.15s var(--ease-soft);
}

.ws--collapsed .nav-item {
  justify-content: center;
  padding: 0.58rem;
}

.nav-item:hover {
  background: var(--color-bg-soft);
  color: var(--color-text-primary);
}

.nav-item--active {
  background: var(--color-brand-soft);
  color: var(--color-brand);
  font-weight: 600;
}

.nav-item__icon {
  width: 1.05rem;
  height: 1.05rem;
  flex-shrink: 0;
}

.nav-item__label {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

/* ── 最近作品快捷区 ── */
.aside__recent {
  margin-top: 1.25rem;
  padding-top: 0.9rem;
  border-top: 1px solid var(--color-border);
}

.aside__section-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 0 0.55rem 0.45rem;
  font-size: 0.72rem;
  font-weight: 600;
  color: var(--color-text-secondary);
}

.aside__section-more {
  border: 0;
  background: none;
  padding: 0;
  font-size: 0.72rem;
  color: var(--color-text-secondary);
  cursor: pointer;
}

.aside__section-more:hover {
  color: var(--color-brand);
}

.recent-list {
  display: flex;
  flex-direction: column;
  gap: 0.12rem;
  margin: 0;
  padding: 0;
  list-style: none;
}

.recent-item {
  display: flex;
  align-items: center;
  gap: 0.25rem;
  border-radius: var(--radius-md);
  transition: background-color 0.14s var(--ease-soft);
}

.recent-item:hover,
.recent-item--active {
  background: var(--color-bg-soft);
}

.recent-item__main {
  flex: 1;
  min-width: 0;
  display: flex;
  align-items: center;
  gap: 0.5rem;
  padding: 0.42rem 0.55rem;
  border: 0;
  background: none;
  color: var(--color-text-primary);
  font-size: 0.83rem;
  text-align: left;
  cursor: pointer;
}

.recent-item__dot {
  width: 0.36rem;
  height: 0.36rem;
  border-radius: 999px;
  background: var(--color-border-strong);
  flex-shrink: 0;
}

.recent-item--active .recent-item__dot {
  background: var(--color-brand);
}

.recent-item__title {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.recent-item__edit {
  display: inline-grid;
  place-items: center;
  width: 1.6rem;
  height: 1.6rem;
  margin-right: 0.25rem;
  border: 0;
  border-radius: var(--radius-sm);
  background: transparent;
  color: var(--color-text-secondary);
  opacity: 0;
  cursor: pointer;
  flex-shrink: 0;
  transition:
    opacity 0.14s var(--ease-soft),
    background-color 0.14s var(--ease-soft),
    color 0.14s var(--ease-soft);
}

.recent-item:hover .recent-item__edit,
.recent-item__edit:focus-visible,
.recent-item__edit--always {
  opacity: 1;
}

.recent-item__edit:hover {
  background: var(--color-brand-soft);
  color: var(--color-brand);
}

.recent-item__edit svg {
  width: 0.85rem;
  height: 0.85rem;
}

.aside__spacer {
  flex: 1;
}

/* ── 底部账号区 ── */
.aside__foot {
  padding-top: 0.65rem;
  border-top: 1px solid var(--color-border);
}

.account-btn {
  display: flex;
  align-items: center;
  gap: 0.6rem;
  width: 100%;
  padding: 0.42rem 0.5rem;
  border: 0;
  border-radius: var(--radius-md);
  background: transparent;
  text-align: left;
  cursor: pointer;
  transition: background-color 0.15s var(--ease-soft);
}

.ws--collapsed .account-btn {
  justify-content: center;
  padding: 0.35rem;
}

.account-btn:hover {
  background: var(--color-bg-soft);
}

.account-btn__avatar {
  display: inline-grid;
  place-items: center;
  width: 1.95rem;
  height: 1.95rem;
  border: 1px solid var(--color-border-strong);
  border-radius: 999px;
  background: var(--color-brand-soft);
  color: var(--color-brand);
  font-size: 0.82rem;
  font-weight: 700;
  flex-shrink: 0;
}

.account-btn__info {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
}

.account-btn__info strong {
  font-size: 0.84rem;
  font-weight: 600;
  color: var(--color-text-primary);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.account-btn__info small {
  font-size: 0.72rem;
  color: var(--color-text-secondary);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.account-btn__caret {
  width: 0.9rem;
  height: 0.9rem;
  color: var(--color-text-secondary);
  flex-shrink: 0;
}

.user-pop {
  display: flex;
  flex-direction: column;
}

.user-pop__section {
  display: flex;
  flex-direction: column;
  gap: 0.3rem;
  padding: 0.35rem 0;
}

.user-pop__section + .user-pop__section {
  border-top: 1px solid var(--color-border);
}

.user-pop__row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 0.35rem 0.35rem 0.1rem;
  font-size: 0.78rem;
  color: var(--color-text-secondary);
}

.trust-pill {
  padding: 0.12rem 0.45rem;
  border-radius: 999px;
  background: var(--color-accent-soft);
  color: var(--color-accent-text);
  font-size: 0.7rem;
  font-weight: 600;
}

.user-pop__item {
  display: flex;
  align-items: center;
  gap: 0.55rem;
  width: 100%;
  padding: 0.46rem 0.55rem;
  border: 0;
  border-radius: var(--radius-sm);
  background: transparent;
  color: var(--color-text-primary);
  font-size: 0.84rem;
  text-align: left;
  cursor: pointer;
}

.user-pop__item svg {
  width: 0.95rem;
  height: 0.95rem;
  color: var(--color-text-secondary);
}

.user-pop__item:hover {
  background: var(--color-bg-soft);
}

.user-pop__item--danger,
.user-pop__item--danger svg {
  color: var(--color-danger);
}

.user-pop__item--danger:hover {
  background: color-mix(in srgb, var(--color-danger) 10%, transparent);
}

/* ── 右侧内容区 ── */
.ws__content {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  height: 100%;
}

.ws__mobile-bar {
  display: none;
  align-items: center;
  gap: 0.5rem;
  padding: 0.55rem 0.85rem;
  border-bottom: 1px solid var(--color-border);
  background: var(--color-bg-surface);
}

.ws__scroll {
  flex: 1;
  min-height: 0;
  overflow-y: auto;
}

.drawer-prefs {
  display: flex;
  flex-direction: column;
  gap: 0.5rem;
  padding-top: 0.75rem;
  border-top: 1px solid var(--color-border);
}

@media (max-width: 900px) {
  .ws__aside {
    display: none;
  }

  .ws__mobile-bar {
    display: flex;
  }
}
</style>

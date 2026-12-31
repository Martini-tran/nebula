<script setup lang="ts">
/**
 * 工具工作区外壳（登录后业务页使用）：
 * 左侧可折叠分组导航栏（顶部固定品牌 + 中间独立滚动分组菜单/最近作品 + 底部固定系统设置与账号），
 * 窄屏自动切 ElDrawer；始终保留完整导航分组，聚焦具体作品时自动透传 workId。
 */
import { computed, onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { Icon } from '@iconify/vue'
import { ElDrawer, ElPopover, ElSegmented, ElTag, ElTooltip } from 'element-plus'
import BrandMark from '../components/BrandMark.vue'
import MockToggle from '../components/MockToggle.vue'
import { fetchWorkDetail, fetchWorks } from '../api/work'
import { logout as logoutApi } from '../api/auth'
import { useAuthStore } from '../stores/auth'
import { useThemeStore } from '../stores/theme'
import { THEME_PRESETS, type ThemeMode } from '../utils/theme'
import { getDesktopBridge } from '../utils/desktopBridge'
import {
  resolveWorkType,
  WORK_TYPE_SHORT_LABEL,
  type WorkListItem,
} from '../types/work'

const route = useRoute()
const router = useRouter()
const authStore = useAuthStore()
const themeStore = useThemeStore()

const COLLAPSE_KEY = 'nebula-scribe:sidebar-collapsed'
const GROUPS_KEY = 'nebula-scribe:sidebar-groups'

const readCollapsed = () => {
  try {
    return localStorage.getItem(COLLAPSE_KEY) === '1'
  } catch {
    return false
  }
}

type GroupKey = 'story' | 'drama' | 'studio3d' | 'studio'

const readGroupOpen = (): Record<GroupKey, boolean> => {
  const defaults: Record<GroupKey, boolean> = {
    story: true,
    drama: true,
    studio3d: true,
    studio: false,
  }
  try {
    const raw = localStorage.getItem(GROUPS_KEY)
    if (!raw) return defaults
    const parsed = JSON.parse(raw) as Partial<Record<GroupKey, boolean>>
    return {
      story: parsed.story ?? defaults.story,
      drama: parsed.drama ?? defaults.drama,
      studio3d: parsed.studio3d ?? defaults.studio3d,
      studio: parsed.studio ?? defaults.studio,
    }
  } catch {
    return defaults
  }
}

const collapsed = ref(readCollapsed())
const mobileDrawerOpen = ref(false)
const userMenuOpen = ref(false)
const groupOpen = reactive<Record<GroupKey, boolean>>(readGroupOpen())

watch(collapsed, (val) => {
  try {
    localStorage.setItem(COLLAPSE_KEY, val ? '1' : '0')
  } catch {
    // ignore
  }
})

const toggleGroup = (key: GroupKey) => {
  groupOpen[key] = !groupOpen[key]
  try {
    localStorage.setItem(GROUPS_KEY, JSON.stringify(groupOpen))
  } catch {
    // ignore
  }
}

interface WorkspaceNavItem {
  label: string
  href: string
  icon: string
  /** 聚焦作品时自动透传 ?workId=... */
  workScoped?: boolean
}

interface WorkspaceNavGroup {
  key: GroupKey
  title: string
  items: WorkspaceNavItem[]
}

const primaryNavItems: WorkspaceNavItem[] = [
  {
    label: '我的作品',
    href: '/works',
    icon: 'lucide:library',
  },
  {
    label: '灵感池',
    href: '/ideas',
    icon: 'lucide:lightbulb',
    workScoped: true,
  },
]

const settingsNavItem: WorkspaceNavItem = {
  label: '模型与存储',
  href: '/settings',
  icon: 'lucide:sliders-horizontal',
}

const navGroups: WorkspaceNavGroup[] = [
  {
    key: 'story',
    title: '故事与设定',
    items: [
      { label: '人物', href: '/characters', icon: 'lucide:users', workScoped: true },
      { label: '设定库', href: '/lore', icon: 'lucide:book-marked', workScoped: true },
      { label: '时间线', href: '/timeline', icon: 'lucide:clock-3', workScoped: true },
      { label: '作品记忆', href: '/memory', icon: 'lucide:brain', workScoped: true },
    ],
  },
  {
    key: 'drama',
    title: 'AI 短剧制片',
    items: [
      { label: '视觉定妆', href: '/casting', icon: 'lucide:clapperboard', workScoped: true },
      { label: '分镜台', href: '/storyboard', icon: 'lucide:film', workScoped: true },
      { label: '视频画布', href: '/canvas', icon: 'lucide:workflow', workScoped: true },
      { label: '剧集发行', href: '/episodes', icon: 'lucide:tv', workScoped: true },
    ],
  },
  {
    key: 'studio3d',
    title: '3D 制片工坊',
    items: [
      { label: '3D 模型库', href: '/models', icon: 'lucide:box' },
      { label: '3D 场景工程', href: '/studio3d/scenes', icon: 'lucide:boxes', workScoped: true },
      { label: '3D 渲染出片', href: '/studio3d/renders', icon: 'lucide:video', workScoped: true },
    ],
  },
  {
    key: 'studio',
    title: 'AI 工坊',
    items: [
      { label: '提示词工坊', href: '/prompts', icon: 'lucide:sparkles' },
      { label: '制片技能', href: '/skills', icon: 'lucide:book-open-check' },
      { label: 'MCP 接入', href: '/mcp', icon: 'lucide:plug-zap' },
      ...(getDesktopBridge()
        ? [{ label: '桌面工作站', href: '/local-studio', icon: 'lucide:monitor-play' }]
        : []),
    ],
  },
]

const themeOptions = THEME_PRESETS.map((item) => ({ label: item.label, value: item.id }))

const avatarLetter = computed(() => {
  const name = authStore.displayName.trim()
  return name ? name.slice(0, 1).toUpperCase() : 'U'
})

const isPrimaryActive = (href: string) => route.path === href || route.path.startsWith(`${href}/`)

const isActive = (href: string) => {
  return route.path === href || route.path.startsWith(`${href}/`)
}

// ----------------------------------------------------------------- 最近作品与当前聚焦作品

const recentWorks = ref<WorkListItem[]>([])
const activeWork = ref<WorkListItem | null>(null)

const activeWorkId = computed<string | null>(() => {
  const fromQuery = typeof route.query.workId === 'string' && route.query.workId ? route.query.workId : null
  if (fromQuery) return fromQuery
  if (route.path.startsWith('/works/') && typeof route.params.id === 'string' && route.params.id) {
    return route.params.id
  }
  return null
})

const syncActiveWork = async (id: string | null) => {
  if (!id || !authStore.isLoggedIn) {
    activeWork.value = null
    return
  }
  const cached = recentWorks.value.find((w) => String(w.id) === id)
  if (cached) {
    activeWork.value = cached
    return
  }
  try {
    activeWork.value = await fetchWorkDetail(id)
  } catch {
    activeWork.value = null
  }
}

const onWorkUpdated = (event: Event) => {
  const updated = (event as CustomEvent<WorkListItem>).detail
  if (!updated) return
  const updatedId = String(updated.id)
  if (activeWork.value && String(activeWork.value.id) === updatedId) {
    activeWork.value = { ...activeWork.value, ...updated }
  }
  recentWorks.value = recentWorks.value.map((item) =>
    String(item.id) === updatedId ? { ...item, ...updated } : item,
  )
}

const loadRecentWorks = async () => {
  if (!authStore.isLoggedIn) {
    recentWorks.value = []
    return
  }
  try {
    const page = await fetchWorks({ pageNum: 1, pageSize: 4, sort: 'recent' })
    recentWorks.value = page.records
    void syncActiveWork(activeWorkId.value)
  } catch {
    // 侧栏快捷区静默降级，不阻断主页面
  }
}

/** 命中折叠分组下的路由时自动展开该分组，避免当前页高亮不可见 */
const ensureActiveGroupExpanded = () => {
  for (const group of navGroups) {
    if (group.items.some((item) => isActive(item.href))) {
      groupOpen[group.key] = true
    }
  }
}

onMounted(() => {
  ensureActiveGroupExpanded()
  void loadRecentWorks()
  window.addEventListener('scribe:work-updated', onWorkUpdated)
})

onBeforeUnmount(() => {
  window.removeEventListener('scribe:work-updated', onWorkUpdated)
})

watch(activeWorkId, (id) => {
  void syncActiveWork(id)
})

watch(
  () => route.path,
  () => {
    mobileDrawerOpen.value = false
    ensureActiveGroupExpanded()
  },
)

const go = (path: string) => {
  mobileDrawerOpen.value = false
  userMenuOpen.value = false
  router.push(path)
}

const goNav = (item: WorkspaceNavItem) => {
  mobileDrawerOpen.value = false
  userMenuOpen.value = false
  if (item.workScoped && activeWorkId.value) {
    router.push({ path: item.href, query: { workId: activeWorkId.value } })
    return
  }
  router.push(item.href)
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

        <!-- 中间可滚动导航与最近作品区 -->
        <div class="aside__body">
          <!-- 顶级主入口 -->
          <div class="aside__primary">
            <ElTooltip
              v-for="item in primaryNavItems"
              :key="item.href"
              :content="item.label"
              placement="right"
              :disabled="!collapsed"
            >
              <button
                type="button"
                :class="['nav-item', { 'nav-item--active': isPrimaryActive(item.href) }]"
                :aria-current="isPrimaryActive(item.href) ? 'page' : undefined"
                @click="goNav(item)"
              >
                <Icon :icon="item.icon" class="nav-item__icon" />
                <span v-if="!collapsed" class="nav-item__label">{{ item.label }}</span>
              </button>
            </ElTooltip>
          </div>

          <!-- 当前聚焦作品提示条 -->
          <div v-if="!collapsed && activeWork" class="aside__context">
            <div class="aside__context-main" :title="`当前作品：${activeWork.title}`" @click="go(`/works/${activeWork.id}`)">
              <span class="aside__context-title">{{ activeWork.title }}</span>
              <ElTag size="small" effect="plain" type="info">
                {{ WORK_TYPE_SHORT_LABEL[resolveWorkType(activeWork)] }}
              </ElTag>
            </div>
            <button
              class="aside__context-clear"
              type="button"
              title="返回全部作品"
              aria-label="返回全部作品"
              @click="go('/works')"
            >
              <Icon icon="lucide:x" />
            </button>
          </div>

          <!-- 分组折叠导航 -->
          <nav class="aside__groups" aria-label="主导航">
            <section
              v-for="group in navGroups"
              :key="group.key"
              class="nav-group"
            >
              <button
                v-if="!collapsed"
                type="button"
                class="nav-group__head"
                :aria-expanded="groupOpen[group.key]"
                @click="toggleGroup(group.key)"
              >
                <span>{{ group.title }}</span>
                <Icon
                  :icon="groupOpen[group.key] ? 'lucide:chevron-down' : 'lucide:chevron-right'"
                  class="nav-group__chevron"
                />
              </button>
              <div v-else class="nav-group__divider" aria-hidden="true" />

              <div v-show="collapsed || groupOpen[group.key]" class="nav-group__list">
                <ElTooltip
                  v-for="item in group.items"
                  :key="item.href"
                  :content="item.label"
                  placement="right"
                  :disabled="!collapsed"
                >
                  <button
                    type="button"
                    :class="['nav-item', { 'nav-item--active': isActive(item.href) }]"
                    :aria-current="isActive(item.href) ? 'page' : undefined"
                    @click="goNav(item)"
                  >
                    <Icon :icon="item.icon" class="nav-item__icon" />
                    <span v-if="!collapsed" class="nav-item__label">{{ item.label }}</span>
                  </button>
                </ElTooltip>
              </div>
            </section>
          </nav>

          <!-- 最近作品快捷区 -->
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
                  :title="`${work.title}（${WORK_TYPE_SHORT_LABEL[resolveWorkType(work)]}）`"
                  @click="go(`/works/${work.id}`)"
                >
                  <span class="recent-item__dot" aria-hidden="true" />
                  <span class="recent-item__title">{{ work.title }}</span>
                  <span class="recent-item__type">{{ WORK_TYPE_SHORT_LABEL[resolveWorkType(work)] }}</span>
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
        </div>

        <!-- 底部固定系统设置与账号区 -->
        <footer class="aside__foot">
          <ElTooltip :content="settingsNavItem.label" placement="right" :disabled="!collapsed">
            <button
              type="button"
              :class="['nav-item nav-item--foot', { 'nav-item--active': isActive(settingsNavItem.href) }]"
              :aria-current="isActive(settingsNavItem.href) ? 'page' : undefined"
              @click="go(settingsNavItem.href)"
            >
              <Icon :icon="settingsNavItem.icon" class="nav-item__icon" />
              <span v-if="!collapsed" class="nav-item__label">{{ settingsNavItem.label }}</span>
            </button>
          </ElTooltip>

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

        <div class="aside__body">
          <div class="aside__primary">
            <button
              v-for="item in primaryNavItems"
              :key="item.href"
              type="button"
              :class="['nav-item', { 'nav-item--active': isPrimaryActive(item.href) }]"
              @click="goNav(item)"
            >
              <Icon :icon="item.icon" class="nav-item__icon" />
              <span class="nav-item__label">{{ item.label }}</span>
            </button>
          </div>

          <nav class="aside__groups" aria-label="移动端工作区导航">
            <section v-for="group in navGroups" :key="group.key" class="nav-group">
              <button
                type="button"
                class="nav-group__head"
                :aria-expanded="groupOpen[group.key]"
                @click="toggleGroup(group.key)"
              >
                <span>{{ group.title }}</span>
                <Icon
                  :icon="groupOpen[group.key] ? 'lucide:chevron-down' : 'lucide:chevron-right'"
                  class="nav-group__chevron"
                />
              </button>
              <div v-show="groupOpen[group.key]" class="nav-group__list">
                <button
                  v-for="item in group.items"
                  :key="item.href"
                  type="button"
                  :class="['nav-item', { 'nav-item--active': isActive(item.href) }]"
                  @click="goNav(item)"
                >
                  <Icon :icon="item.icon" class="nav-item__icon" />
                  <span class="nav-item__label">{{ item.label }}</span>
                </button>
              </div>
            </section>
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
        </div>

        <div class="drawer-prefs">
          <button
            type="button"
            :class="['nav-item', { 'nav-item--active': isActive(settingsNavItem.href) }]"
            @click="go(settingsNavItem.href)"
          >
            <Icon :icon="settingsNavItem.icon" class="nav-item__icon" />
            <span class="nav-item__label">{{ settingsNavItem.label }}</span>
          </button>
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
  height: calc(100dvh - var(--nebula-titlebar-height, 0px));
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
  padding: 0.15rem 0.25rem 0.65rem;
  flex-shrink: 0;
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

/* 中间独立滚动容器，隐藏系统粗滚动条，保留滚轮平滑滚动 */
.aside__body {
  flex: 1;
  min-height: 0;
  overflow-y: auto;
  overflow-x: hidden;
  scrollbar-width: none;
  -ms-overflow-style: none;
}

.aside__body::-webkit-scrollbar {
  display: none;
  width: 0;
  height: 0;
}

.aside__primary {
  display: flex;
  flex-direction: column;
  gap: 0.15rem;
  margin-bottom: 0.5rem;
}

.aside__context {
  display: flex;
  align-items: center;
  gap: 0.25rem;
  margin-bottom: 0.65rem;
  padding: 0.32rem 0.35rem 0.32rem 0.55rem;
  border: 1px solid var(--color-border);
  border-radius: var(--radius-md);
  background: var(--color-bg-canvas);
}

.aside__context-main {
  flex: 1;
  min-width: 0;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 0.35rem;
  cursor: pointer;
}

.aside__context-title {
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  font-size: 0.78rem;
  font-weight: 600;
  color: var(--color-text-primary);
}

.aside__context-clear {
  display: inline-grid;
  place-items: center;
  width: 1.35rem;
  height: 1.35rem;
  border: 0;
  border-radius: var(--radius-sm);
  background: transparent;
  color: var(--color-text-secondary);
  cursor: pointer;
  flex-shrink: 0;
}

.aside__context-clear:hover {
  background: var(--color-bg-soft);
  color: var(--color-text-primary);
}

.aside__context-clear svg {
  width: 0.8rem;
  height: 0.8rem;
}

/* ── 分组导航 ── */
.aside__groups {
  display: flex;
  flex-direction: column;
  gap: 0.55rem;
}

.nav-group {
  display: flex;
  flex-direction: column;
  gap: 0.14rem;
}

.nav-group__head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  width: 100%;
  padding: 0.22rem 0.55rem;
  border: 0;
  border-radius: var(--radius-sm);
  background: transparent;
  color: var(--color-text-secondary);
  font-size: 0.72rem;
  font-weight: 600;
  letter-spacing: 0.03em;
  cursor: pointer;
  transition: color 0.14s var(--ease-soft);
}

.nav-group__head:hover {
  color: var(--color-text-primary);
}

.nav-group__chevron {
  width: 0.82rem;
  height: 0.82rem;
  opacity: 0.75;
}

.nav-group__divider {
  height: 1px;
  margin: 0.25rem 0.4rem;
  background: var(--color-border);
}

.nav-group__list {
  display: flex;
  flex-direction: column;
  gap: 0.14rem;
}

.nav-item {
  display: flex;
  align-items: center;
  gap: 0.6rem;
  width: 100%;
  padding: 0.46rem 0.65rem;
  border: 0;
  border-radius: var(--radius-md);
  background: transparent;
  color: var(--color-text-secondary);
  font-size: 0.86rem;
  font-weight: 500;
  text-align: left;
  cursor: pointer;
  transition:
    background-color 0.15s var(--ease-soft),
    color 0.15s var(--ease-soft);
}

.nav-item--foot {
  margin-bottom: 0.25rem;
}

.ws--collapsed .nav-item {
  justify-content: center;
  padding: 0.54rem;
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
  width: 1.02rem;
  height: 1.02rem;
  flex-shrink: 0;
}

.nav-item__label {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

/* ── 最近作品快捷区 ── */
.aside__recent {
  margin-top: 0.9rem;
  padding-top: 0.75rem;
  border-top: 1px solid var(--color-border);
}

.aside__section-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 0 0.55rem 0.4rem;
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
  gap: 0.45rem;
  padding: 0.38rem 0.5rem;
  border: 0;
  background: none;
  color: var(--color-text-primary);
  font-size: 0.82rem;
  text-align: left;
  cursor: pointer;
}

.recent-item__dot {
  width: 0.34rem;
  height: 0.34rem;
  border-radius: 999px;
  background: var(--color-border-strong);
  flex-shrink: 0;
}

.recent-item--active .recent-item__dot {
  background: var(--color-brand);
}

.recent-item__title {
  flex: 1;
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.recent-item__type {
  font-size: 0.68rem;
  color: var(--color-text-secondary);
  flex-shrink: 0;
}

.recent-item__edit {
  display: inline-grid;
  place-items: center;
  width: 1.55rem;
  height: 1.55rem;
  margin-right: 0.2rem;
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

/* ── 底部固定区 ── */
.aside__foot {
  flex-shrink: 0;
  padding-top: 0.55rem;
  margin-top: 0.4rem;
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
  flex-shrink: 0;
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

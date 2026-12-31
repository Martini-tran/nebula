<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { Icon } from '@iconify/vue'
import { ElButton } from 'element-plus'
import { fetchWorks } from '../../../api/work'
import StateBlock from '../../../components/StateBlock.vue'
import WorkCard from '../../works/components/WorkCard.vue'
import type { WorkListItem } from '../../../types/work'
import { useAuthStore } from '../../../stores/auth'

const router = useRouter()
const authStore = useAuthStore()

const works = ref<WorkListItem[]>([])
const loading = ref(true)
const failed = ref(false)

onMounted(async () => {
  // 未登录不请求：作品按账号隔离，请求只会 401 并把人从首页踢去登录页
  if (!authStore.isLoggedIn) {
    loading.value = false
    return
  }
  try {
    const page = await fetchWorks({ pageNum: 1, pageSize: 3, sort: 'recent' })
    works.value = page.records
  } catch {
    failed.value = true
  } finally {
    loading.value = false
  }
})
</script>

<template>
  <!-- 未登录访客：用单行轻提示条替代大块空白占位，避免打断首页浏览节奏 -->
  <section v-if="!authStore.isLoggedIn" class="resume-strip" aria-label="账号同步提示">
    <div class="resume-strip__inner">
      <div class="resume-strip__copy">
        <Icon icon="lucide:book-open-check" class="resume-strip__icon" />
        <p class="resume-strip__text">
          <strong>已有创作进度？</strong>
          <span>登录后自动同步云端作品、角色定妆与分镜台进度；也可以免登录先逛灵感池。</span>
        </p>
      </div>
      <div class="resume-strip__actions">
        <ElButton size="small" text @click="router.push('/ideas')">
          先逛灵感池
        </ElButton>
        <ElButton
          type="primary"
          size="small"
          plain
          @click="router.push({ name: 'login', query: { redirect: '/works' } })"
        >
          登录继续写
          <Icon icon="lucide:arrow-right" class="resume-strip__arrow" />
        </ElButton>
      </div>
    </div>
  </section>

  <!-- 已登录作者：直接展示最近作品卡片，方便一眼续写 -->
  <section v-else class="recent page">
    <header class="recent__head">
      <div>
        <h2 class="recent__title">继续未完成的</h2>
        <p class="page-subtitle">上次停笔的地方还在等你。</p>
      </div>
      <ElButton text @click="router.push('/works')">
        全部作品
        <Icon icon="lucide:arrow-right" class="recent__arrow" />
      </ElButton>
    </header>

    <StateBlock v-if="loading" state="loading" />
    <StateBlock v-else-if="failed" state="error" description="稍后重试，或检查后端服务是否已启动。" />
    <StateBlock
      v-else-if="works.length === 0"
      state="empty"
      title="还没有作品"
      description="从一句话立意开始，创建你的第一本书。"
      action-label="新建作品"
      @action="router.push('/works')"
    />
    <div v-else class="recent__grid">
      <WorkCard v-for="item in works" :key="item.id" :work="item" />
    </div>
  </section>
</template>

<style scoped lang="scss">
.resume-strip {
  border-bottom: 1px solid var(--color-border);
  background: var(--color-bg-canvas);
}

.resume-strip__inner {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 0.75rem 1.25rem;
  max-width: var(--container-max-width);
  margin: 0 auto;
  padding: 0.9rem var(--space-page-x);
}

.resume-strip__copy {
  display: flex;
  align-items: center;
  gap: 0.6rem;
  min-width: 0;
}

.resume-strip__icon {
  width: 1.05rem;
  height: 1.05rem;
  color: var(--color-brand);
  flex-shrink: 0;
}

.resume-strip__text {
  font-size: 0.88rem;
  line-height: 1.55;
  color: var(--color-text-secondary);

  strong {
    margin-right: 0.45rem;
    font-weight: 700;
    color: var(--color-text-primary);
  }
}

.resume-strip__actions {
  display: inline-flex;
  align-items: center;
  gap: 0.4rem;
  flex-shrink: 0;
}

.resume-strip__arrow,
.recent__arrow {
  width: 0.9rem;
  height: 0.9rem;
  margin-left: 0.25rem;
}

.recent__head {
  display: flex;
  flex-wrap: wrap;
  align-items: flex-end;
  justify-content: space-between;
  gap: 1rem;
  margin-bottom: 1.5rem;
}

.recent__title {
  font-family: var(--font-serif);
  font-size: clamp(1.4rem, 2.5vw, 1.8rem);
  font-weight: 700;
  line-height: 1.3;
  letter-spacing: -0.015em;
  color: var(--color-text-primary);
}

.recent__grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(18rem, 1fr));
  gap: 1rem;
}
</style>

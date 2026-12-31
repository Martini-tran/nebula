<script setup lang="ts">
import { useRouter } from 'vue-router'
import { Icon } from '@iconify/vue'
import { ElButton } from 'element-plus'
import { product } from '../../../data/product'
import HeroBrowserDemo from './HeroBrowserDemo.vue'

const router = useRouter()

function scrollToDesktopDownload() {
  document.getElementById('desktop-download')?.scrollIntoView({ behavior: 'smooth' })
}
</script>

<template>
  <section class="hero">
    <div class="hero__inner">
      <div class="hero__head">
        <h1 class="hero__title">从第一行小说到每一帧短剧分镜，一气呵成</h1>
        <p class="hero__desc">{{ product.description }}</p>

        <div class="hero__actions">
          <ElButton type="primary" size="large" @click="router.push('/works')">
            <Icon icon="lucide:pen-line" class="hero__btn-icon" />
            打开写作台
          </ElButton>
          <ElButton size="large" plain @click="router.push('/mcp-guide')">
            <Icon icon="lucide:plug-zap" class="hero__btn-icon" />
            接入 AI / MCP
          </ElButton>
        </div>

        <nav class="hero__quick" aria-label="快捷入口">
          <button type="button" class="hero__quick-link" @click="router.push('/ideas')">
            <Icon icon="lucide:lightbulb" />
            灵感池
          </button>
          <span class="hero__quick-sep" aria-hidden="true">·</span>
          <button type="button" class="hero__quick-link" @click="router.push('/casting')">
            <Icon icon="lucide:clapperboard" />
            视觉定妆
          </button>
          <span class="hero__quick-sep" aria-hidden="true">·</span>
          <button type="button" class="hero__quick-link" @click="router.push('/storyboard')">
            <Icon icon="lucide:film" />
            分镜台
          </button>
          <span class="hero__quick-sep" aria-hidden="true">·</span>
          <button type="button" class="hero__quick-link" @click="scrollToDesktopDownload">
            <Icon icon="lucide:monitor-down" />
            下载桌面端
          </button>
        </nav>
      </div>

      <!-- 交互式模拟浏览器操作演示 -->
      <HeroBrowserDemo />
    </div>
  </section>
</template>

<style scoped lang="scss">
.hero {
  border-bottom: 1px solid var(--color-border);
  background: var(--gradient-hero), var(--color-bg-surface);
}

.hero__inner {
  max-width: var(--container-max-width);
  margin: 0 auto;
  padding: clamp(2.5rem, 5vw, 4rem) var(--space-page-x) clamp(2.5rem, 5vw, 3.75rem);
}

.hero__head {
  display: flex;
  flex-direction: column;
  align-items: center;
  text-align: center;
  max-width: 48rem;
  margin: 0 auto;
}

.hero__title {
  font-family: var(--font-serif);
  font-size: clamp(1.95rem, 3.7vw, 2.9rem);
  font-weight: 700;
  line-height: 1.22;
  letter-spacing: -0.025em;
  color: var(--color-text-primary);
  text-wrap: balance;
}

.hero__desc {
  margin-top: 1rem;
  max-width: 40rem;
  font-size: 0.98rem;
  line-height: 1.75;
  color: var(--color-text-secondary);
}

.hero__actions {
  display: flex;
  flex-wrap: wrap;
  justify-content: center;
  gap: 0.75rem;
  margin-top: 1.6rem;
}

.hero__btn-icon {
  width: 0.98rem;
  height: 0.98rem;
  margin-right: 0.4rem;
}

.hero__quick {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: center;
  gap: 0.35rem 0.6rem;
  margin-top: 1rem;
  font-size: 0.84rem;
  color: var(--color-text-secondary);
}

.hero__quick-link {
  display: inline-flex;
  align-items: center;
  gap: 0.32rem;
  padding: 0.2rem 0.35rem;
  border: 0;
  border-radius: var(--radius-sm);
  background: transparent;
  color: var(--color-text-secondary);
  font-weight: 500;
  cursor: pointer;
  transition: color 0.18s var(--ease-soft);

  svg {
    width: 0.86rem;
    height: 0.86rem;
    opacity: 0.85;
  }

  &:hover {
    color: var(--color-brand);
  }
}

.hero__quick-sep {
  opacity: 0.4;
  user-select: none;
}
</style>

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
        <p class="hero__kicker">长篇小说写作 · AI 短剧视频辅助创作台</p>
        <h1 class="hero__title">从第一行小说到每一帧短剧分镜，一气呵成</h1>
        <p class="hero__desc">{{ product.description }}</p>

        <div class="hero__actions">
          <ElButton type="primary" size="large" @click="router.push('/works')">
            <Icon icon="lucide:pen-line" class="hero__btn-icon" />
            打开写作台
          </ElButton>
          <ElButton size="large" @click="router.push('/storyboard')">
            <Icon icon="lucide:film" class="hero__btn-icon" />
            进入分镜台
          </ElButton>
          <ElButton size="large" plain @click="router.push('/casting')">
            <Icon icon="lucide:clapperboard" class="hero__btn-icon" />
            视觉定妆
          </ElButton>
          <ElButton size="large" text @click="router.push('/mcp-guide')">
            <Icon icon="lucide:plug-zap" class="hero__btn-icon" />
            接入 MCP
          </ElButton>
          <ElButton size="large" text @click="scrollToDesktopDownload">
            <Icon icon="lucide:monitor-down" class="hero__btn-icon" />
            下载桌面端
          </ElButton>
        </div>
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
  padding: clamp(2.8rem, 5.5vw, 4.5rem) var(--space-page-x) clamp(2.5rem, 5vw, 3.8rem);
}

.hero__head {
  display: flex;
  flex-direction: column;
  align-items: center;
  text-align: center;
  max-width: 46rem;
  margin: 0 auto;
}

.hero__kicker {
  font-size: 0.78rem;
  font-weight: 700;
  letter-spacing: 0.12em;
  color: var(--color-brand);
}

.hero__title {
  margin-top: 0.75rem;
  font-family: var(--font-serif);
  font-size: clamp(1.75rem, 3.3vw, 2.55rem);
  font-weight: 700;
  line-height: 1.3;
  letter-spacing: -0.02em;
  color: var(--color-text-primary);
  text-wrap: balance;
}

.hero__desc {
  margin-top: 0.9rem;
  max-width: 38rem;
  font-size: 0.95rem;
  line-height: 1.75;
  color: var(--color-text-secondary);
}

.hero__actions {
  display: flex;
  flex-wrap: wrap;
  justify-content: center;
  gap: 0.65rem;
  margin-top: 1.55rem;
}

.hero__btn-icon {
  width: 0.95rem;
  height: 0.95rem;
  margin-right: 0.38rem;
}

/* ── 宽幅工作台画框 ── */
.showcase {
  margin-top: clamp(2.1rem, 4.2vw, 3rem);
  overflow: hidden;
  border: 1px solid var(--color-border);
  border-radius: var(--radius-xl);
  background: var(--color-bg-canvas);
  box-shadow:
    inset 0 1px 0 var(--color-surface-highlight),
    var(--shadow-md);
}

.showcase__bar {
  display: flex;
  align-items: center;
  gap: 0.85rem;
  padding: 0.55rem 1rem;
  border-bottom: 1px solid var(--color-border);
  background: var(--color-bg-surface);
  font-size: 0.76rem;
  color: var(--color-text-secondary);
  flex-wrap: wrap;
}

.showcase__dots {
  display: inline-flex;
  gap: 0.35rem;
  flex-shrink: 0;
}

.showcase__dots span {
  width: 0.52rem;
  height: 0.52rem;
  border-radius: 999px;
  background: var(--color-border-strong);
}

.showcase__crumb {
  flex: 1;
  min-width: 10rem;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.showcase__crumb b {
  color: var(--color-text-primary);
  font-weight: 600;
}

.showcase__switcher {
  flex-shrink: 0;
}

.showcase__grid {
  display: grid;
  grid-template-columns: 13rem minmax(0, 1fr) 15rem;
  min-height: 22rem;
}

.showcase__rail {
  padding: 0.95rem 0.75rem;
  border-right: 1px solid var(--color-border);
  background: var(--color-bg-soft);
}

.showcase__sec-title {
  padding: 0 0.35rem 0.55rem;
  font-size: 0.72rem;
  font-weight: 700;
  color: var(--color-text-secondary);
}

.anchor-list {
  display: flex;
  flex-direction: column;
  gap: 0.5rem;
}

.anchor-item {
  padding: 0.55rem 0.65rem;
  border: 1px solid var(--color-border);
  border-radius: var(--radius-md);
  background: var(--color-bg-surface);
}

.anchor-item.is-locked {
  border-color: color-mix(in srgb, var(--color-brand) 38%, var(--color-border));
}

.anchor-item__top {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 0.35rem;
}

.anchor-item__top strong {
  font-size: 0.78rem;
  font-weight: 700;
  color: var(--color-text-primary);
}

.anchor-item__top span {
  font-size: 0.65rem;
  font-weight: 600;
  padding: 0.05rem 0.35rem;
  border-radius: var(--radius-sm);
  background: var(--color-brand-soft);
  color: var(--color-brand);
  white-space: nowrap;
}

.anchor-item p {
  margin: 0.3rem 0 0;
  font-size: 0.71rem;
  line-height: 1.5;
  color: var(--color-text-secondary);
}

.showcase__stage--video {
  padding: 1rem 1.1rem;
  gap: 0.85rem;
}

.shots-strip {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 0.75rem;
}

.shot-mini {
  display: flex;
  flex-direction: column;
  border: 1px solid var(--color-border);
  border-radius: var(--radius-md);
  background: var(--color-bg-surface);
  overflow: hidden;
}

.shot-mini__frame {
  display: flex;
  flex-direction: column;
  justify-content: space-between;
  padding: 0.55rem 0.6rem;
  min-height: 6.7rem;
  background: linear-gradient(
    145deg,
    color-mix(in srgb, var(--color-brand-soft) 72%, var(--color-bg-soft)) 0%,
    var(--color-bg-soft) 100%
  );
  border-bottom: 1px solid var(--color-border);
}

.shot-mini__badges {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 0.35rem;
}

.shot-mini__code {
  font-family: var(--font-mono);
  font-size: 0.72rem;
  font-weight: 700;
  padding: 0.08rem 0.4rem;
  border-radius: var(--radius-sm);
  background: var(--color-bg-surface);
  color: var(--color-text-primary);
  border: 1px solid var(--color-border);
}

.shot-mini__ratio {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 0.35rem;
  font-size: 0.72rem;
  font-weight: 600;
  color: var(--color-text-secondary);
}

.shot-mini__ratio svg {
  width: 0.88rem;
  height: 0.88rem;
  color: var(--color-brand);
}

.shot-mini__foot {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 0.3rem;
  font-size: 0.68rem;
  color: var(--color-text-secondary);
}

.shot-mini__foot em {
  font-style: normal;
  font-weight: 600;
  color: var(--color-accent-text);
}

.shot-mini__visual {
  margin: 0;
  padding: 0.55rem 0.65rem 0.3rem;
  font-size: 0.74rem;
  line-height: 1.5;
  color: var(--color-text-primary);
  flex: 1;
}

.shot-mini__line {
  margin: 0;
  padding: 0.3rem 0.65rem 0.55rem;
  font-size: 0.7rem;
  color: var(--color-text-secondary);
  border-top: 1px dashed var(--color-border);
}

.prompt-strip {
  padding: 0.7rem 0.85rem;
  border: 1px solid color-mix(in srgb, var(--color-brand) 30%, var(--color-border));
  border-radius: var(--radius-md);
  background: var(--color-bg-surface);
}

.prompt-strip__head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 0.5rem;
  flex-wrap: wrap;
  margin-bottom: 0.35rem;
}

.prompt-strip__label {
  display: inline-flex;
  align-items: center;
  gap: 0.38rem;
  font-size: 0.75rem;
  font-weight: 700;
  color: var(--color-brand);
}

.prompt-strip__label svg {
  width: 0.88rem;
  height: 0.88rem;
}

.prompt-strip__meta {
  font-size: 0.7rem;
  font-weight: 600;
  color: var(--color-text-secondary);
  font-variant-numeric: tabular-nums;
}

.prompt-strip__text {
  margin: 0;
  font-size: 0.76rem;
  line-height: 1.55;
  color: var(--color-text-secondary);
}

.showcase__toc {
  display: flex;
  flex-direction: column;
  gap: 0.2rem;
  margin: 0;
  padding: 0;
  list-style: none;
}

.showcase__toc li {
  display: flex;
  flex-direction: column;
  gap: 0.1rem;
  padding: 0.42rem 0.55rem;
  border-radius: var(--radius-sm);
  font-size: 0.78rem;
  color: var(--color-text-secondary);
}

.showcase__toc li small {
  font-size: 0.68rem;
  opacity: 0.75;
}

.showcase__toc li.is-active {
  background: var(--color-bg-surface);
  color: var(--color-text-primary);
  font-weight: 600;
  box-shadow: inset 2px 0 0 var(--color-brand);
}

.showcase__stage {
  display: flex;
  flex-direction: column;
  justify-content: space-between;
  padding: 1.25rem 1.5rem 0.85rem;
  background: var(--color-bg-canvas);
}

.showcase__paper {
  max-width: 34rem;
  width: 100%;
  margin: 0 auto;
  padding: 1.4rem 1.75rem 1.25rem;
  border: 1px solid var(--color-border);
  border-radius: var(--radius-lg);
  background: var(--color-bg-surface);
  font-family: var(--font-serif);
}

.showcase__chapter {
  font-size: 1.1rem;
  font-weight: 700;
  color: var(--color-text-primary);
}

.showcase__synopsis {
  margin-top: 0.55rem;
  padding: 0.45rem 0.7rem;
  border-left: 2px solid color-mix(in srgb, var(--color-brand) 45%, var(--color-border));
  border-radius: 0 var(--radius-sm) var(--radius-sm) 0;
  background: color-mix(in srgb, var(--color-bg-soft) 55%, transparent);
  font-family: var(--font-sans);
  font-size: 0.76rem;
  line-height: 1.6;
  color: var(--color-text-secondary);
}

.showcase__para {
  margin-top: 0.85rem;
  font-size: 0.88rem;
  line-height: 1.95;
  color: var(--color-text-primary);
  text-indent: 2em;
}

.showcase__para--fade {
  opacity: 0.55;
}

.showcase__foot {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 0.55rem;
  margin-top: 0.9rem;
  font-size: 0.72rem;
  color: var(--color-text-secondary);
  font-variant-numeric: tabular-nums;
}

.showcase__foot b {
  color: var(--color-text-primary);
}

.showcase__progress {
  display: inline-block;
  width: 5.5rem;
  height: 0.3rem;
  border-radius: 999px;
  background: var(--color-bg-soft);
  overflow: hidden;
}

.showcase__progress i {
  display: block;
  width: 71%;
  height: 100%;
  border-radius: 999px;
  background: var(--color-accent);
}

.showcase__lore {
  padding: 0.9rem 0.8rem;
  border-left: 1px solid var(--color-border);
  background: var(--color-bg-soft);
}

.showcase__lore-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 0.65rem;
  font-size: 0.76rem;
  font-weight: 700;
  color: var(--color-text-primary);
}

.showcase__lore-head small {
  font-weight: 600;
  color: var(--color-accent-text);
}

.showcase__cards {
  display: flex;
  flex-direction: column;
  gap: 0.5rem;
}

.lore-mini {
  padding: 0.55rem 0.65rem;
  border: 1px solid var(--color-border);
  border-radius: var(--radius-md);
  background: var(--color-bg-surface);
}

.lore-mini.is-hit {
  border-color: color-mix(in srgb, var(--color-accent) 35%, var(--color-border));
}

.lore-mini__top {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 0.35rem;
}

.lore-mini__top strong {
  font-size: 0.8rem;
  font-weight: 700;
  color: var(--color-text-primary);
}

.lore-mini__top em {
  padding: 0.02rem 0.35rem;
  border-radius: var(--radius-sm);
  background: var(--color-accent-soft);
  color: var(--color-accent-text);
  font-style: normal;
  font-size: 0.66rem;
  font-weight: 600;
}

.lore-mini p {
  margin-top: 0.3rem;
  font-size: 0.72rem;
  line-height: 1.5;
  color: var(--color-text-secondary);
}

@media (max-width: 1080px) {
  .showcase__grid {
    grid-template-columns: 12rem minmax(0, 1fr);
  }

  .showcase__lore {
    display: none;
  }
}

@media (max-width: 820px) {
  .shots-strip {
    grid-template-columns: minmax(0, 1fr);
  }
}

@media (max-width: 680px) {
  .showcase__grid {
    grid-template-columns: minmax(0, 1fr);
  }

  .showcase__rail {
    display: none;
  }

  .showcase__stage {
    padding: 0.9rem;
  }

  .showcase__paper {
    padding: 1rem 1.1rem;
  }
}
</style>

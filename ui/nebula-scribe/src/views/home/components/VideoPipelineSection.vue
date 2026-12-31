<script setup lang="ts">
import { useRouter } from 'vue-router'
import { Icon } from '@iconify/vue'
import { ElButton } from 'element-plus'
import { compatibleVideoTools, videoPipelineSteps } from '../../../data/product'

const router = useRouter()
</script>

<template>
  <section class="pipeline" aria-labelledby="pipeline-heading">
    <div class="pipeline__inner page">
      <header class="pipeline__head">
        <div class="pipeline__head-copy">
          <h2 id="pipeline-heading" class="pipeline__heading">
            从一行小说到一条短剧成片，每一步都有据可依
          </h2>
          <p class="page-subtitle">
            不再靠零散聊天窗口反复抽卡——把文字剧情、定妆锚点、分镜首帧与运镜提示词串成可复用、可追踪的制片流水线。
          </p>
        </div>
        <ElButton plain @click="router.push('/mcp-guide')">
          <Icon icon="lucide:plug-zap" class="pipeline__btn-icon" />
          用 AI / MCP 自动跑完这条流水线
        </ElButton>
      </header>

      <ol class="pipeline__grid">
        <li v-for="item in videoPipelineSteps" :key="item.step" class="step-card">
          <div class="step-card__meta">
            <span class="step-card__num">{{ item.step }}</span>
            <span class="step-card__dot" aria-hidden="true">·</span>
            <span class="step-card__tag">{{ item.tag }}</span>
          </div>

          <div class="step-card__title-row">
            <Icon :icon="item.icon" class="step-card__icon" />
            <h3 class="step-card__title">{{ item.title }}</h3>
          </div>

          <p class="step-card__desc">{{ item.desc }}</p>

          <ul class="step-card__list">
            <li v-for="point in item.highlights" :key="point">
              <Icon icon="lucide:check" />
              <span>{{ point }}</span>
            </li>
          </ul>

          <div class="step-card__foot">
            <ElButton text type="primary" size="small" @click="router.push(item.route)">
              {{ item.actionLabel }}
              <Icon icon="lucide:arrow-right" class="step-card__arrow" />
            </ElButton>
          </div>
        </li>
      </ol>

      <div class="pipeline__compat">
        <span class="pipeline__compat-label">
          <Icon icon="lucide:sparkles" />
          分镜首帧与提示词包可直接衔接：
        </span>
        <ul class="pipeline__compat-list" aria-label="兼容的下游视频工具">
          <li v-for="tool in compatibleVideoTools" :key="tool" class="pipeline__compat-item">
            {{ tool }}
          </li>
        </ul>
      </div>
    </div>
  </section>
</template>

<style scoped lang="scss">
.pipeline {
  background: var(--color-bg-canvas);
}

.pipeline__head {
  display: flex;
  align-items: flex-end;
  justify-content: space-between;
  gap: 1.25rem;
  flex-wrap: wrap;
  margin-bottom: 2rem;
}

.pipeline__head-copy {
  max-width: 42rem;
}

.pipeline__heading {
  margin: 0;
  font-family: var(--font-serif);
  font-size: clamp(1.45rem, 2.5vw, 1.85rem);
  font-weight: 700;
  line-height: 1.3;
  letter-spacing: -0.015em;
  color: var(--color-text-primary);
  text-wrap: balance;
}

.pipeline__btn-icon {
  width: 0.95rem;
  height: 0.95rem;
  margin-right: 0.38rem;
}

.pipeline__grid {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 1rem;
  margin: 0;
  padding: 0;
  list-style: none;
}

.step-card {
  display: flex;
  flex-direction: column;
  padding: 1.25rem 1.2rem 1rem;
  border: 1px solid var(--color-border);
  border-radius: var(--radius-xl);
  background: var(--color-bg-surface);
  transition:
    border-color 0.2s var(--ease-soft),
    transform 0.2s var(--ease-soft);
}

.step-card:hover {
  border-color: color-mix(in srgb, var(--color-brand) 40%, var(--color-border));
  transform: translateY(-2px);
}

.step-card__meta {
  display: flex;
  align-items: center;
  gap: 0.35rem;
  margin-bottom: 0.8rem;
  font-size: 0.76rem;
  color: var(--color-text-secondary);
}

.step-card__num {
  font-family: var(--font-mono);
  font-weight: 700;
  letter-spacing: 0.04em;
  color: var(--color-brand);
  font-variant-numeric: tabular-nums;
}

.step-card__dot {
  opacity: 0.45;
}

.step-card__tag {
  font-weight: 600;
}

.step-card__title-row {
  display: flex;
  align-items: center;
  gap: 0.45rem;
}

.step-card__icon {
  width: 1.05rem;
  height: 1.05rem;
  color: var(--color-brand);
  flex-shrink: 0;
}

.step-card__title {
  margin: 0;
  font-size: 1rem;
  font-weight: 700;
  line-height: 1.38;
  color: var(--color-text-primary);
}

.step-card__desc {
  margin: 0.6rem 0 0;
  font-size: 0.86rem;
  line-height: 1.68;
  color: var(--color-text-secondary);
  flex: 1;
}

.step-card__list {
  display: flex;
  flex-direction: column;
  gap: 0.36rem;
  margin: 0.95rem 0 0;
  padding: 0.8rem 0 0;
  list-style: none;
  border-top: 1px solid var(--color-border);
}

.step-card__list li {
  display: flex;
  align-items: center;
  gap: 0.42rem;
  font-size: 0.8rem;
  color: var(--color-text-primary);
}

.step-card__list svg {
  width: 0.82rem;
  height: 0.82rem;
  color: var(--color-accent-text);
  flex-shrink: 0;
}

.step-card__foot {
  margin-top: 0.85rem;
  margin-left: -0.45rem;
}

.step-card__arrow {
  width: 0.85rem;
  height: 0.85rem;
  margin-left: 0.25rem;
}

.pipeline__compat {
  margin-top: 1.5rem;
  padding: 0.9rem 0 0;
  border-top: 1px solid var(--color-border);
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 0.75rem 1.25rem;
  flex-wrap: wrap;
}

.pipeline__compat-label {
  display: inline-flex;
  align-items: center;
  gap: 0.42rem;
  font-size: 0.84rem;
  font-weight: 600;
  color: var(--color-text-secondary);

  svg {
    width: 0.92rem;
    height: 0.92rem;
    color: var(--color-brand);
  }
}

.pipeline__compat-list {
  display: flex;
  flex-wrap: wrap;
  gap: 0.45rem;
  margin: 0;
  padding: 0;
  list-style: none;
}

.pipeline__compat-item {
  padding: 0.24rem 0.65rem;
  border: 1px solid var(--color-border);
  border-radius: 999px;
  background: var(--color-bg-surface);
  font-size: 0.78rem;
  font-weight: 600;
  color: var(--color-text-primary);
}

@media (max-width: 1080px) {
  .pipeline__grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
}

@media (max-width: 640px) {
  .pipeline__grid {
    grid-template-columns: minmax(0, 1fr);
  }
}
</style>

<script setup lang="ts">
import { useRouter } from 'vue-router'
import { Icon } from '@iconify/vue'
import { ElButton, ElTag } from 'element-plus'
import { compatibleVideoTools, videoPipelineSteps } from '../../../data/product'

const router = useRouter()
</script>

<template>
  <section class="pipeline" aria-labelledby="pipeline-heading">
    <div class="pipeline__inner page">
      <header class="pipeline__head">
        <div>
          <p class="pipeline__kicker">AI 视频辅助制片链路</p>
          <h2 id="pipeline-heading" class="pipeline__heading">从一行小说到一条短剧成片，每一步都有据可依</h2>
          <p class="page-subtitle">
            不再靠零散聊天窗口反复抽卡——把文字剧情、定妆锚点、分镜首帧与运镜提示词串成可复用、可追踪的制片流水线。
          </p>
        </div>
        <ElButton plain @click="router.push('/mcp-guide')">
          <Icon icon="lucide:plug-zap" class="pipeline__btn-icon" />
          用 AI / MCP 自动跑完这条流水线
        </ElButton>
      </header>

      <div class="pipeline__grid">
        <article v-for="item in videoPipelineSteps" :key="item.step" class="step-card">
          <div class="step-card__top">
            <span class="step-card__num">{{ item.step }}</span>
            <ElTag size="small" effect="plain" type="info">{{ item.tag }}</ElTag>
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
        </article>
      </div>

      <div class="pipeline__compat">
        <span class="pipeline__compat-label">
          <Icon icon="lucide:sparkles" />
          分镜首帧与提示词包可直接衔接主流视频生成工作流：
        </span>
        <div class="pipeline__compat-tags">
          <ElTag
            v-for="tool in compatibleVideoTools"
            :key="tool"
            size="small"
            effect="light"
            type="info"
          >
            {{ tool }}
          </ElTag>
        </div>
      </div>
    </div>
  </section>
</template>

<style scoped lang="scss">
.pipeline {
  border-top: 1px solid var(--color-border);
  background: var(--color-bg-canvas);
}

.pipeline__head {
  display: flex;
  align-items: flex-end;
  justify-content: space-between;
  gap: 1.25rem;
  flex-wrap: wrap;
  margin-bottom: 1.85rem;
}

.pipeline__kicker {
  margin: 0 0 0.45rem;
  font-size: 0.76rem;
  font-weight: 700;
  letter-spacing: 0.1em;
  color: var(--color-brand);
}

.pipeline__heading {
  margin: 0;
  font-family: var(--font-serif);
  font-size: clamp(1.35rem, 2.4vw, 1.75rem);
  font-weight: 700;
  line-height: 1.32;
  letter-spacing: -0.015em;
  color: var(--color-text-primary);
}

.pipeline__btn-icon {
  width: 0.95rem;
  height: 0.95rem;
  margin-right: 0.35rem;
}

.pipeline__grid {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 1rem;
}

.step-card {
  display: flex;
  flex-direction: column;
  padding: 1.15rem 1.15rem 0.95rem;
  border: 1px solid var(--color-border);
  border-radius: var(--radius-lg);
  background: var(--color-bg-surface);
  box-shadow: var(--shadow-xs);
  transition:
    border-color 0.2s var(--ease-soft),
    transform 0.2s var(--ease-soft);
}

.step-card:hover {
  border-color: var(--color-border-strong);
  transform: translateY(-2px);
}

.step-card__top {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 0.5rem;
  margin-bottom: 0.75rem;
}

.step-card__num {
  font-family: var(--font-mono);
  font-size: 0.78rem;
  font-weight: 700;
  letter-spacing: 0.06em;
  color: var(--color-brand);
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
  font-size: 0.98rem;
  font-weight: 700;
  line-height: 1.35;
  color: var(--color-text-primary);
}

.step-card__desc {
  margin: 0.55rem 0 0;
  font-size: 0.85rem;
  line-height: 1.65;
  color: var(--color-text-secondary);
  flex: 1;
}

.step-card__list {
  display: flex;
  flex-direction: column;
  gap: 0.32rem;
  margin: 0.85rem 0 0;
  padding: 0.75rem 0 0;
  list-style: none;
  border-top: 1px dashed var(--color-border);
}

.step-card__list li {
  display: flex;
  align-items: center;
  gap: 0.4rem;
  font-size: 0.78rem;
  color: var(--color-text-primary);
}

.step-card__list svg {
  width: 0.82rem;
  height: 0.82rem;
  color: var(--color-accent-text);
  flex-shrink: 0;
}

.step-card__foot {
  margin-top: 0.75rem;
  margin-left: -0.4rem;
}

.step-card__arrow {
  width: 0.85rem;
  height: 0.85rem;
  margin-left: 0.25rem;
}

.pipeline__compat {
  margin-top: 1.25rem;
  padding: 0.9rem 1.15rem;
  border: 1px solid var(--color-border);
  border-radius: var(--radius-md);
  background: var(--color-bg-surface);
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 0.85rem;
  flex-wrap: wrap;
}

.pipeline__compat-label {
  display: inline-flex;
  align-items: center;
  gap: 0.45rem;
  font-size: 0.84rem;
  font-weight: 600;
  color: var(--color-text-secondary);
}

.pipeline__compat-label svg {
  width: 0.95rem;
  height: 0.95rem;
  color: var(--color-brand);
}

.pipeline__compat-tags {
  display: flex;
  flex-wrap: wrap;
  gap: 0.45rem;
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

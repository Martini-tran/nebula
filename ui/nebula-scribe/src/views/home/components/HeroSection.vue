<script setup lang="ts">
import { useRouter } from 'vue-router'
import { Icon } from '@iconify/vue'
import { ElButton } from 'element-plus'
import { product } from '../../../data/product'

const router = useRouter()
</script>

<template>
  <section class="hero">
    <div class="hero__inner">
      <div class="hero__copy">
        <p class="hero__kicker">长篇小说写作台</p>
        <h1 class="hero__title">
          写到第三百章，<br />
          仍记得第三章埋下的那把刀。
        </h1>
        <p class="hero__desc">{{ product.description }}</p>

        <div class="hero__actions">
          <ElButton type="primary" size="large" @click="router.push('/works')">
            <Icon icon="lucide:pen-line" class="hero__btn-icon" />
            打开写作台
          </ElButton>
          <ElButton size="large" @click="router.push('/lore')">
            <Icon icon="lucide:book-marked" class="hero__btn-icon" />
            浏览设定库
          </ElButton>
        </div>
      </div>

      <!-- 写作台静态预览：还原安静的稿纸与目录结构 -->
      <div class="preview" aria-hidden="true">
        <div class="preview__bar">
          <span class="preview__crumb">断刀记 / 第一卷 / <b>第三章 空屋里的灯</b></span>
          <span class="preview__meta">2,480 字 · 已保存</span>
        </div>
        <div class="preview__body">
          <aside class="preview__rail">
            <p class="preview__label">目录</p>
            <ul class="preview__toc">
              <li>第一章 子时落雨</li>
              <li>第二章 鼓楼更夫</li>
              <li class="is-active">第三章 空屋里的灯</li>
              <li>第四章 窗台半印</li>
            </ul>
            <p class="preview__label preview__label--sub">本章提及</p>
            <div class="preview__tags">
              <span>沈砚</span>
              <span>鼓楼</span>
              <span>更漏规则</span>
            </div>
          </aside>
          <div class="preview__paper">
            <p class="preview__chapter">第三章 空屋里的灯</p>
            <p class="preview__synopsis">梗概：沈砚夜探旧宅，发现窗闩未动却留有朝外脚印。</p>
            <p class="preview__line">
              他推开门。屋里没有人，桌上的茶还温着，杯沿留着一道极浅的口脂痕。
            </p>
            <p class="preview__line">
              窗是从里面闩上的，可窗台的灰上印着半只脚印——朝外。沈砚在桌边坐下，把断刀横放在膝上。
            </p>
          </div>
        </div>
      </div>
    </div>
  </section>
</template>

<style scoped lang="scss">
.hero {
  border-bottom: 1px solid var(--color-border);
  background: var(--color-bg-surface);
}

.hero__inner {
  display: grid;
  grid-template-columns: minmax(0, 1.02fr) minmax(0, 1fr);
  align-items: center;
  gap: clamp(2.25rem, 4.5vw, 4rem);
  max-width: var(--container-max-width);
  margin: 0 auto;
  padding: clamp(2.5rem, 5.2vw, 4.25rem) var(--space-page-x);
}

.hero__kicker {
  font-size: 0.78rem;
  font-weight: 600;
  letter-spacing: 0.1em;
  color: var(--color-text-secondary);
}

.hero__title {
  margin-top: 0.7rem;
  font-family: var(--font-serif);
  font-size: clamp(1.7rem, 2.9vw, 2.35rem);
  font-weight: 700;
  line-height: 1.38;
  letter-spacing: -0.015em;
  color: var(--color-text-primary);
  text-wrap: balance;
}

.hero__desc {
  margin-top: 0.95rem;
  max-width: 29rem;
  font-size: 0.95rem;
  line-height: 1.75;
  color: var(--color-text-secondary);
}

.hero__actions {
  display: flex;
  flex-wrap: wrap;
  gap: 0.65rem;
  margin-top: 1.65rem;
}

.hero__btn-icon {
  width: 0.95rem;
  height: 0.95rem;
  margin-right: 0.4rem;
}

.preview {
  overflow: hidden;
  border: 1px solid var(--color-border);
  border-radius: var(--radius-lg);
  background: var(--color-bg-canvas);
  box-shadow: var(--shadow-sm);
}

.preview__bar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 0.75rem;
  padding: 0.58rem 0.9rem;
  border-bottom: 1px solid var(--color-border);
  background: var(--color-bg-surface);
  font-size: 0.75rem;
  color: var(--color-text-secondary);
}

.preview__crumb {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.preview__crumb b {
  color: var(--color-text-primary);
  font-weight: 600;
}

.preview__meta {
  flex-shrink: 0;
  font-variant-numeric: tabular-nums;
}

.preview__body {
  display: grid;
  grid-template-columns: 9.25rem minmax(0, 1fr);
  min-height: 15.25rem;
}

.preview__rail {
  padding: 0.85rem 0.75rem;
  border-right: 1px solid var(--color-border);
  background: var(--color-bg-soft);
}

.preview__label {
  font-size: 0.7rem;
  font-weight: 600;
  color: var(--color-text-secondary);
  margin-bottom: 0.4rem;
}

.preview__label--sub {
  margin-top: 0.95rem;
}

.preview__toc {
  display: flex;
  flex-direction: column;
  gap: 0.2rem;
  margin: 0;
  padding: 0;
  list-style: none;
  font-size: 0.74rem;
  color: var(--color-text-secondary);
}

.preview__toc li {
  padding: 0.28rem 0.45rem;
  border-radius: var(--radius-sm);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.preview__toc li.is-active {
  background: var(--color-bg-surface);
  color: var(--color-text-primary);
  font-weight: 600;
  box-shadow: inset 2px 0 0 var(--color-brand);
}

.preview__tags {
  display: flex;
  flex-wrap: wrap;
  gap: 0.25rem;
}

.preview__tags span {
  padding: 0.12rem 0.42rem;
  border: 1px solid var(--color-border);
  border-radius: var(--radius-sm);
  background: var(--color-bg-surface);
  font-size: 0.68rem;
  color: var(--color-text-secondary);
}

.preview__paper {
  padding: 1.2rem 1.4rem;
  background: var(--color-bg-surface);
  font-family: var(--font-serif);
}

.preview__chapter {
  font-size: 0.98rem;
  font-weight: 700;
  color: var(--color-text-primary);
}

.preview__synopsis {
  margin-top: 0.5rem;
  padding: 0.35rem 0.6rem;
  border-left: 2px solid var(--color-border-strong);
  font-family: var(--font-sans);
  font-size: 0.74rem;
  line-height: 1.55;
  color: var(--color-text-secondary);
}

.preview__line {
  margin-top: 0.75rem;
  font-size: 0.86rem;
  line-height: 1.9;
  color: var(--color-text-primary);
  text-indent: 2em;
}

@media (max-width: 900px) {
  .hero__inner {
    grid-template-columns: minmax(0, 1fr);
    gap: 2rem;
  }

  .preview__body {
    grid-template-columns: minmax(0, 1fr);
  }

  .preview__rail {
    display: none;
  }
}
</style>

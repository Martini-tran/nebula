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
      <div class="hero__head">
        <p class="hero__kicker">长篇小说写作台</p>
        <h1 class="hero__title">写到第三百章，仍记得第三章埋下的那把刀</h1>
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

      <!-- 宽幅三栏写作台画框：目录 / 稿纸 / 设定库速查 -->
      <div class="showcase" aria-hidden="true">
        <div class="showcase__bar">
          <div class="showcase__dots">
            <span /><span /><span />
          </div>
          <span class="showcase__crumb">断刀记 / 第一卷 / <b>第三章 空屋里的灯</b></span>
          <div class="showcase__meta">
            <span class="showcase__pill">草稿</span>
            <span>2,480 字</span>
            <span class="showcase__saved">
              <Icon icon="lucide:check" />
              已保存
            </span>
          </div>
        </div>

        <div class="showcase__grid">
          <aside class="showcase__rail">
            <p class="showcase__sec-title">第一卷 · 落雨入城</p>
            <ul class="showcase__toc">
              <li>
                <span>第一章 子时落雨</span>
                <small>2,140 字</small>
              </li>
              <li>
                <span>第二章 鼓楼更夫</span>
                <small>2,680 字</small>
              </li>
              <li class="is-active">
                <span>第三章 空屋里的灯</span>
                <small>2,480 字</small>
              </li>
              <li>
                <span>第四章 窗台半印</span>
                <small>大纲</small>
              </li>
            </ul>
          </aside>

          <div class="showcase__stage">
            <article class="showcase__paper">
              <h2 class="showcase__chapter">第三章 空屋里的灯</h2>
              <p class="showcase__synopsis">
                梗概：沈砚夜探旧宅，发现茶尚温、窗闩完好，唯独窗台积灰上留着半只朝外的脚印。
              </p>
              <p class="showcase__para">
                他推开门。屋里没有人，桌上的茶还温着，杯沿留着一道极浅的口脂痕。
              </p>
              <p class="showcase__para">
                窗是从里面闩上的，可窗台的灰上印着半只脚印——朝外。沈砚在桌边坐下，把断刀横放在膝上。雨声忽然停了，静得能听见自己的心跳。
              </p>
              <p class="showcase__para showcase__para--fade">
                他数到七，灯芯轻轻爆了一下。巷口远远传来三更的梆子声，比平日慢了半拍……
              </p>
            </article>
            <div class="showcase__foot">
              <span>今日 <b>1,420</b> / 2,000 字</span>
              <span class="showcase__progress"><i /></span>
              <span>71%</span>
            </div>
          </div>

          <aside class="showcase__lore">
            <div class="showcase__lore-head">
              <span>设定库</span>
              <small>本章提及 3</small>
            </div>
            <div class="showcase__cards">
              <div class="lore-mini is-hit">
                <div class="lore-mini__top">
                  <strong>沈砚</strong>
                  <em>本章</em>
                </div>
                <p>旧案查勘人，随身佩一把缺口断刀，习惯在暗处默数更声。</p>
              </div>
              <div class="lore-mini is-hit">
                <div class="lore-mini__top">
                  <strong>鼓楼</strong>
                  <em>本章</em>
                </div>
                <p>城北最高处，每夜五更敲鼓传全城，近半月屡次漏敲半拍。</p>
              </div>
              <div class="lore-mini is-hit">
                <div class="lore-mini__top">
                  <strong>更漏规则</strong>
                  <em>本章</em>
                </div>
                <p>子时起每七刻一巡，漏敲一更则城中必有一人被抹去记忆。</p>
              </div>
            </div>
          </aside>
        </div>
      </div>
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
  padding: clamp(3rem, 6vw, 4.75rem) var(--space-page-x) clamp(2.5rem, 5vw, 4rem);
}

.hero__head {
  display: flex;
  flex-direction: column;
  align-items: center;
  text-align: center;
  max-width: 44rem;
  margin: 0 auto;
}

.hero__kicker {
  font-size: 0.78rem;
  font-weight: 600;
  letter-spacing: 0.12em;
  color: var(--color-brand);
}

.hero__title {
  margin-top: 0.8rem;
  font-family: var(--font-serif);
  font-size: clamp(1.75rem, 3.3vw, 2.55rem);
  font-weight: 700;
  line-height: 1.32;
  letter-spacing: -0.02em;
  color: var(--color-text-primary);
  text-wrap: balance;
}

.hero__desc {
  margin-top: 0.9rem;
  max-width: 34rem;
  font-size: 0.96rem;
  line-height: 1.75;
  color: var(--color-text-secondary);
}

.hero__actions {
  display: flex;
  flex-wrap: wrap;
  justify-content: center;
  gap: 0.65rem;
  margin-top: 1.65rem;
}

.hero__btn-icon {
  width: 0.95rem;
  height: 0.95rem;
  margin-right: 0.4rem;
}

/* ── 宽幅三栏写作台画框 ── */
.showcase {
  margin-top: clamp(2.25rem, 4.5vw, 3.25rem);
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
  padding: 0.62rem 1rem;
  border-bottom: 1px solid var(--color-border);
  background: var(--color-bg-surface);
  font-size: 0.76rem;
  color: var(--color-text-secondary);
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
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.showcase__crumb b {
  color: var(--color-text-primary);
  font-weight: 600;
}

.showcase__meta {
  display: inline-flex;
  align-items: center;
  gap: 0.65rem;
  flex-shrink: 0;
  font-variant-numeric: tabular-nums;
}

.showcase__pill {
  padding: 0.1rem 0.45rem;
  border: 1px solid var(--color-border);
  border-radius: var(--radius-sm);
  background: var(--color-bg-canvas);
  font-size: 0.7rem;
}

.showcase__saved {
  display: inline-flex;
  align-items: center;
  gap: 0.22rem;
  color: var(--color-accent-text);
  font-weight: 600;
}

.showcase__saved svg {
  width: 0.8rem;
  height: 0.8rem;
}

.showcase__grid {
  display: grid;
  grid-template-columns: 12.5rem minmax(0, 1fr) 14.5rem;
  min-height: 21rem;
}

.showcase__rail {
  padding: 0.95rem 0.7rem;
  border-right: 1px solid var(--color-border);
  background: var(--color-bg-soft);
}

.showcase__sec-title {
  padding: 0 0.45rem 0.45rem;
  font-size: 0.72rem;
  font-weight: 700;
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

@media (max-width: 960px) {
  .showcase__grid {
    grid-template-columns: 11rem minmax(0, 1fr);
  }

  .showcase__lore {
    display: none;
  }
}

@media (max-width: 680px) {
  .showcase__grid {
    grid-template-columns: minmax(0, 1fr);
  }

  .showcase__rail,
  .showcase__pill {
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

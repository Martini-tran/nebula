<script setup lang="ts">
import { ref } from 'vue'
import { useRouter } from 'vue-router'
import { Icon } from '@iconify/vue'
import { ElButton, ElSegmented, ElTag } from 'element-plus'
import { product } from '../../../data/product'

const router = useRouter()

function scrollToDesktopDownload() {
  document.getElementById('desktop-download')?.scrollIntoView({ behavior: 'smooth' })
}

type ShowcaseMode = 'video' | 'writing'
const showcaseMode = ref<ShowcaseMode>('video')

const showcaseOptions = [
  { label: '短剧分镜与视频辅助', value: 'video' },
  { label: '长篇写作与设定', value: 'writing' },
]

const demoShots = [
  {
    code: 'S01',
    beat: '黄金钩子',
    beatType: 'warning' as const,
    duration: '4s',
    camera: '中近景 · 缓推',
    visual: '暴雨夜铜罩吊灯摇晃，林舟停下擦杯的手，冷眸抬望推开的木门。',
    dialogue: '“子时已到，当铺开市。”',
    refs: '林舟 + 当铺正厅',
    status: '首帧就绪',
  },
  {
    code: 'S02',
    beat: '冲突升级',
    beatType: 'danger' as const,
    duration: '5s',
    camera: '特写 · 急推',
    visual: '戴暗银素戒的左手拨开青铜怀表翻盖，视线落入内盖刻字骤然凝固。',
    dialogue: '“当铺只认当票，不认血缘。”',
    refs: '林舟 + 怀表道具',
    status: '首帧就绪',
  },
  {
    code: 'S03',
    beat: '集尾卡点',
    beatType: 'success' as const,
    duration: '6s',
    camera: '大特写 · 闪电闪切',
    visual: '停摆三年的 00:07 怀表秒针在两人注视下突然「咔哒」跳动一格。',
    dialogue: '音效：闷雷 + 机械齿轮卡顿声',
    refs: '三锚点 i2i',
    status: 'Prompt 就绪',
  },
]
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

      <!-- 宽幅工作台画框：支持切换「短剧分镜与视频辅助」与「长篇写作与设定」 -->
      <div class="showcase">
        <div class="showcase__bar">
          <div class="showcase__dots" aria-hidden="true">
            <span /><span /><span />
          </div>
          <span class="showcase__crumb">
            <template v-if="showcaseMode === 'video'">
              灯火当铺 / EP01 · <b>零点零七分：停摆的怀表（9:16 竖屏短剧）</b>
            </template>
            <template v-else>
              断刀记 / 第一卷 / <b>第三章 空屋里的灯</b>
            </template>
          </span>
          <div class="showcase__switcher">
            <ElSegmented v-model="showcaseMode" :options="showcaseOptions" size="small" />
          </div>
        </div>

        <!-- 视图 A：短剧分镜与 AI 生视频辅助 -->
        <div v-if="showcaseMode === 'video'" class="showcase__grid showcase__grid--video">
          <aside class="showcase__rail">
            <p class="showcase__sec-title">原文段落 & 定妆锚点</p>
            <div class="anchor-list">
              <div class="anchor-item is-locked">
                <div class="anchor-item__top">
                  <strong>林舟 · 主角定妆</strong>
                  <span>2 图锁定</span>
                </div>
                <p>正脸特写 + 全身立绘，墨绿毛呢风衣、左手暗银素戒。</p>
              </div>
              <div class="anchor-item is-locked">
                <div class="anchor-item__top">
                  <strong>灯火当铺正厅</strong>
                  <span>场景锚点</span>
                </div>
                <p>暖琥珀铜罩吊灯 × 窗外青蓝暴雨夜，35mm 电影胶片感。</p>
              </div>
              <div class="anchor-item">
                <div class="anchor-item__top">
                  <strong>青铜怀表 · 00:07</strong>
                  <span>道具特写</span>
                </div>
                <p>泛黄瓷白表盘与表盖内侧微刻痕，供大特写镜复用。</p>
              </div>
            </div>
          </aside>

          <div class="showcase__stage showcase__stage--video">
            <div class="shots-strip">
              <div v-for="shot in demoShots" :key="shot.code" class="shot-mini">
                <div class="shot-mini__frame">
                  <div class="shot-mini__badges">
                    <span class="shot-mini__code">{{ shot.code }}</span>
                    <ElTag :type="shot.beatType" size="small" effect="light">{{ shot.beat }}</ElTag>
                  </div>
                  <div class="shot-mini__ratio">
                    <Icon icon="lucide:clapperboard" />
                    <span>9:16 首帧 · {{ shot.refs }}</span>
                  </div>
                  <div class="shot-mini__foot">
                    <span>{{ shot.duration }} · {{ shot.camera }}</span>
                    <em>{{ shot.status }}</em>
                  </div>
                </div>
                <p class="shot-mini__visual">{{ shot.visual }}</p>
                <p class="shot-mini__line">{{ shot.dialogue }}</p>
              </div>
            </div>

            <div class="prompt-strip">
              <div class="prompt-strip__head">
                <span class="prompt-strip__label">
                  <Icon icon="lucide:video" />
                  自动合成的视频生成提示词（可灵 / 即梦 / Seedance / Runway 可用）
                </span>
                <span class="prompt-strip__meta">28s · 5 镜 · 含对口型与音效</span>
              </div>
              <p class="prompt-strip__text">
                9:16 电影级悬疑实拍，暖琥珀吊灯与青蓝雨夜对比。中近景缓推：锁定林舟定妆锚点，左手拨开青铜怀表翻盖，瞳孔微缩，配暴雨声与老钟滴答……
              </p>
            </div>
          </div>

          <aside class="showcase__lore">
            <div class="showcase__lore-head">
              <span>视频制片交付包</span>
              <small>就绪 100%</small>
            </div>
            <div class="showcase__cards">
              <div class="lore-mini is-hit">
                <div class="lore-mini__top">
                  <strong>一致化首帧图</strong>
                  <em>5 / 5 镜</em>
                </div>
                <p>自动附带角色与场景主参考图做图生图，确保每镜人物脸型与服化一致。</p>
              </div>
              <div class="lore-mini is-hit">
                <div class="lore-mini__top">
                  <strong>有声动态预演</strong>
                  <em>28 秒</em>
                </div>
                <p>成片前直接按镜连播首帧、台词字幕与节拍张力曲线，提前修节奏。</p>
              </div>
              <div class="lore-mini">
                <div class="lore-mini__top">
                  <strong>导出 & 多平台排期</strong>
                  <em>JSON / CSV</em>
                </div>
                <p>一键导出完整视频提示词清单与 9:16 竖版封面，跟踪红果 / 抖音上线。</p>
              </div>
            </div>
          </aside>
        </div>

        <!-- 视图 B：长篇小说写作与设定库速查 -->
        <div v-else class="showcase__grid">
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
              <span>设定与记忆</span>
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
                  <em>伏笔</em>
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

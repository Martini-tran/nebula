<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, onMounted, ref } from 'vue'
import { Icon } from '@iconify/vue'
import { ElButton, ElSegmented, ElTag } from 'element-plus'

type ShowcaseMode = 'video' | 'writing'

interface DemoShot {
  code: string
  beat: string
  beatType: 'warning' | 'danger' | 'success'
  duration: string
  camera: string
  visual: string
  dialogue: string
  refs: string
  status: string
  videoPrompt: string
}

const showcaseMode = ref<ShowcaseMode>('video')
const showcaseOptions = [
  { label: '短剧分镜与视频辅助', value: 'video' },
  { label: '长篇写作与设定', value: 'writing' },
]

// 模拟浏览器步骤：0 写作并触发拆镜 -> 1 锁定道具锚点 -> 2 选中 S03 生成首帧与视频词 -> 3 一键导出交付包
const DEMO_STEPS = [
  { id: 0, label: '1. 写作拆镜', url: 'scribe.orccode.com/works/6/editor', mode: 'writing' as ShowcaseMode },
  { id: 1, label: '2. 锁定定妆', url: 'scribe.orccode.com/works/6/casting', mode: 'video' as ShowcaseMode },
  { id: 2, label: '3. 生图与 I2V', url: 'scribe.orccode.com/works/6/storyboard', mode: 'video' as ShowcaseMode },
  { id: 3, label: '4. 交付排期', url: 'scribe.orccode.com/works/6/episodes', mode: 'video' as ShowcaseMode },
]

const currentStep = ref(0)
const isAutoPlaying = ref(true)
const isHovered = ref(false)
const toastMessage = ref('')

// 交互状态（由虚拟鼠标或用户真实点击驱动）
const watchLocked = ref(false)
const selectedShotCode = ref('S01')
const s03Ready = ref(false)
const exportDone = ref(false)
const typedSuffix = ref('')
const fullTypedSentence = '巷口远远传来三更的梆子声，比平日慢了半拍……'

// 虚拟光标状态
const stageRef = ref<HTMLElement | null>(null)
const cursorX = ref(180)
const cursorY = ref(140)
const cursorVisible = ref(false)
const cursorClicking = ref(false)
const rippleX = ref(0)
const rippleY = ref(0)
const rippleKey = ref(0)

const demoShots = computed<DemoShot[]>(() => [
  {
    code: 'S01',
    beat: '黄金钩子',
    beatType: 'warning',
    duration: '4s',
    camera: '中近景 · 缓推',
    visual: '暴雨夜铜罩吊灯摇晃，林舟停下擦杯的手，冷眸抬望推开的木门。',
    dialogue: '“子时已到，当铺开市。”',
    refs: '林舟 + 当铺正厅',
    status: '首帧就绪',
    videoPrompt:
      '中近景极缓推镜：林舟停下擦杯动作缓缓抬头望向门口，窗外雨滴滑落玻璃，吊灯微晃；人物五官与墨绿风衣严格保持稳定。',
  },
  {
    code: 'S02',
    beat: '冲突升级',
    beatType: 'danger',
    duration: '5s',
    camera: '特写 · 急推',
    visual: '戴暗银素戒的左手拨开青铜怀表翻盖，视线落入内盖刻字骤然凝固。',
    dialogue: '“当铺只认当票，不认血缘。”',
    refs: '林舟 + 怀表道具',
    status: '首帧就绪',
    videoPrompt:
      '手部特写缓推：戴暗银素戒的拇指轻弹开青铜怀表翻盖，暖琥珀灯影掠过表盘刻字，手部五指自然无畸变。',
  },
  {
    code: 'S03',
    beat: '集尾卡点',
    beatType: 'success',
    duration: '6s',
    camera: '大特写 · 闪电闪切',
    visual: '停摆三年的 00:07 怀表秒针在两人注视下突然「咔哒」跳动一格。',
    dialogue: '音效：闷雷 + 机械齿轮卡顿声',
    refs: watchLocked.value ? '三锚点 i2i ✓' : '三锚点 i2i',
    status: s03Ready.value ? '首帧就绪 ✓' : 'Prompt 就绪',
    videoPrompt:
      '微距大特写固定机位：停在 00:07 的黄铜秒针轻微震颤后突然咔哒跳动一格，窗外冷蓝闪电瞬间照亮瓷白表盘，镜面质感稳定。',
  },
])

const activeShot = computed(
  () => demoShots.value.find((s) => s.code === selectedShotCode.value) ?? demoShots.value[0],
)

const currentUrl = computed(() => {
  const step = DEMO_STEPS[currentStep.value]
  if (!isAutoPlaying.value) {
    return showcaseMode.value === 'writing'
      ? 'scribe.orccode.com/works/6/editor'
      : 'scribe.orccode.com/works/6/storyboard'
  }
  return step.url
})

let timers: number[] = []
let typingInterval: number | null = null

function clearAllTimers() {
  for (const id of timers) window.clearTimeout(id)
  timers = []
  if (typingInterval !== null) {
    window.clearInterval(typingInterval)
    typingInterval = null
  }
}

function schedule(fn: () => void, ms: number) {
  const id = window.setTimeout(fn, ms)
  timers.push(id)
}

function showToast(msg: string) {
  toastMessage.value = msg
  schedule(() => {
    if (toastMessage.value === msg) toastMessage.value = ''
  }, 2400)
}

async function moveCursorTo(selector: string, clickAfterMs = 680, onClick?: () => void) {
  await nextTick()
  const root = stageRef.value
  if (!root) return
  const target = root.querySelector<HTMLElement>(selector)
  if (!target) return

  const rootRect = root.getBoundingClientRect()
  const rect = target.getBoundingClientRect()
  const x = Math.round(rect.left - rootRect.left + rect.width * 0.55)
  const y = Math.round(rect.top - rootRect.top + rect.height * 0.55)

  cursorVisible.value = true
  cursorX.value = x
  cursorY.value = y

  schedule(() => {
    if (!isAutoPlaying.value || isHovered.value) return
    cursorClicking.value = true
    rippleX.value = x
    rippleY.value = y
    rippleKey.value += 1
    onClick?.()
    schedule(() => {
      cursorClicking.value = false
    }, 220)
  }, clickAfterMs)
}

function startTypingEffect() {
  typedSuffix.value = ''
  let idx = 0
  if (typingInterval !== null) window.clearInterval(typingInterval)
  typingInterval = window.setInterval(() => {
    idx += 1
    typedSuffix.value = fullTypedSentence.slice(0, idx)
    if (idx >= fullTypedSentence.length && typingInterval !== null) {
      window.clearInterval(typingInterval)
      typingInterval = null
    }
  }, 55)
}

function runStep(stepIdx: number) {
  clearAllTimers()
  currentStep.value = stepIdx

  if (stepIdx === 0) {
    // 重置演示态
    watchLocked.value = false
    s03Ready.value = false
    exportDone.value = false
    selectedShotCode.value = 'S01'
    showcaseMode.value = 'writing'
    startTypingEffect()

    schedule(() => {
      if (!isAutoPlaying.value || isHovered.value) return
      void moveCursorTo('[data-demo="split-btn"]', 700, () => {
        showToast('已按原文段落拆解为 3 镜短剧分镜脚本')
      })
    }, 1150)

    schedule(() => {
      if (isAutoPlaying.value && !isHovered.value) runStep(1)
    }, 3400)
    return
  }

  if (stepIdx === 1) {
    showcaseMode.value = 'video'
    schedule(() => {
      if (!isAutoPlaying.value || isHovered.value) return
      void moveCursorTo('[data-demo="anchor-watch"]', 680, () => {
        watchLocked.value = true
        showToast('已锁定「青铜怀表 · 00:07」定妆参考锚点')
      })
    }, 450)

    schedule(() => {
      if (isAutoPlaying.value && !isHovered.value) runStep(2)
    }, 3000)
    return
  }

  if (stepIdx === 2) {
    showcaseMode.value = 'video'
    watchLocked.value = true
    schedule(() => {
      if (!isAutoPlaying.value || isHovered.value) return
      void moveCursorTo('[data-demo="shot-S03"]', 680, () => {
        selectedShotCode.value = 'S03'
        s03Ready.value = true
        showToast('S03 首帧生成完成，已同步动静分离 I2V 提示词')
      })
    }, 420)

    schedule(() => {
      if (isAutoPlaying.value && !isHovered.value) runStep(3)
    }, 3200)
    return
  }

  if (stepIdx === 3) {
    showcaseMode.value = 'video'
    watchLocked.value = true
    selectedShotCode.value = 'S03'
    s03Ready.value = true
    schedule(() => {
      if (!isAutoPlaying.value || isHovered.value) return
      void moveCursorTo('[data-demo="export-card"]', 680, () => {
        exportDone.value = true
        showToast('✓ 已归档首帧与视频提示词包至 MinIO，可直接投产')
      })
    }, 420)

    schedule(() => {
      if (isAutoPlaying.value && !isHovered.value) runStep(0)
    }, 3600)
  }
}

function toggleAutoPlay() {
  isAutoPlaying.value = !isAutoPlaying.value
  if (isAutoPlaying.value) {
    isHovered.value = false
    runStep(currentStep.value)
  } else {
    clearAllTimers()
    cursorVisible.value = false
  }
}

function jumpToStep(stepIdx: number) {
  isAutoPlaying.value = false
  clearAllTimers()
  cursorVisible.value = false
  currentStep.value = stepIdx
  showcaseMode.value = DEMO_STEPS[stepIdx].mode
  if (stepIdx === 0) {
    typedSuffix.value = fullTypedSentence
  } else if (stepIdx === 1) {
    watchLocked.value = true
  } else if (stepIdx === 2) {
    watchLocked.value = true
    selectedShotCode.value = 'S03'
    s03Ready.value = true
  } else if (stepIdx === 3) {
    watchLocked.value = true
    selectedShotCode.value = 'S03'
    s03Ready.value = true
    exportDone.value = true
  }
}

function onManualModeChange() {
  isAutoPlaying.value = false
  clearAllTimers()
  cursorVisible.value = false
  if (showcaseMode.value === 'writing') {
    typedSuffix.value = fullTypedSentence
  }
}

function onMouseEnter() {
  isHovered.value = true
  if (isAutoPlaying.value) {
    clearAllTimers()
    cursorVisible.value = false
  }
}

function onMouseLeave() {
  isHovered.value = false
  if (isAutoPlaying.value) {
    schedule(() => {
      if (isAutoPlaying.value && !isHovered.value) {
        runStep((currentStep.value + 1) % DEMO_STEPS.length)
      }
    }, 600)
  }
}

function handleManualSelectShot(code: string) {
  isAutoPlaying.value = false
  clearAllTimers()
  cursorVisible.value = false
  selectedShotCode.value = code
  if (code === 'S03') s03Ready.value = true
}

function handleManualLockWatch() {
  isAutoPlaying.value = false
  clearAllTimers()
  cursorVisible.value = false
  watchLocked.value = !watchLocked.value
  showToast(watchLocked.value ? '已锁定「青铜怀表 · 00:07」锚点' : '已取消锁定')
}

function handleManualExport() {
  isAutoPlaying.value = false
  clearAllTimers()
  cursorVisible.value = false
  exportDone.value = true
  showToast('✓ 已导出 9:16 分镜首帧与 I2V 提示词交付包')
}

onMounted(() => {
  const prefersReduced =
    typeof window !== 'undefined' &&
    window.matchMedia?.('(prefers-reduced-motion: reduce)').matches
  if (prefersReduced) {
    isAutoPlaying.value = false
    typedSuffix.value = fullTypedSentence
    watchLocked.value = true
    s03Ready.value = true
    return
  }
  schedule(() => runStep(0), 500)
})

onBeforeUnmount(() => {
  clearAllTimers()
})
</script>

<template>
  <div
    ref="stageRef"
    class="browser-demo"
    @mouseenter="onMouseEnter"
    @mouseleave="onMouseLeave"
  >
    <!-- 仿真浏览器顶栏 -->
    <div class="browser-demo__bar">
      <div class="browser-demo__dots" aria-hidden="true">
        <span class="dot-red" /><span class="dot-yellow" /><span class="dot-green" />
      </div>

      <div class="browser-demo__url">
        <Icon icon="lucide:lock" class="browser-demo__lock" />
        <span class="browser-demo__url-text">https://{{ currentUrl }}</span>
        <span v-if="isAutoPlaying && !isHovered" class="browser-demo__live">
          <i /> 演示中
        </span>
      </div>

      <div class="browser-demo__controls">
        <ElSegmented
          v-model="showcaseMode"
          :options="showcaseOptions"
          size="small"
          @change="onManualModeChange"
        />
        <ElButton
          size="small"
          text
          class="browser-demo__play-btn"
          @click="toggleAutoPlay"
        >
          <Icon :icon="isAutoPlaying ? 'lucide:pause' : 'lucide:play'" />
          <span>{{ isAutoPlaying ? '暂停' : '自动演示' }}</span>
        </ElButton>
      </div>
    </div>

    <!-- 步骤进度条 -->
    <div class="browser-demo__steps">
      <button
        v-for="step in DEMO_STEPS"
        :key="step.id"
        type="button"
        class="step-pill"
        :class="{ 'is-active': currentStep === step.id }"
        @click="jumpToStep(step.id)"
      >
        {{ step.label }}
      </button>
    </div>

    <!-- 视图 A：短剧分镜与 AI 生视频辅助 -->
    <div v-if="showcaseMode === 'video'" class="showcase__grid showcase__grid--video">
      <aside class="showcase__rail">
        <p class="showcase__sec-title">原文段落 &amp; 定妆锚点</p>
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
          <div
            data-demo="anchor-watch"
            class="anchor-item is-clickable"
            :class="{ 'is-locked': watchLocked }"
            @click="handleManualLockWatch"
          >
            <div class="anchor-item__top">
              <strong>青铜怀表 · 00:07</strong>
              <span>{{ watchLocked ? '已锁定 ✓' : '点击锁定' }}</span>
            </div>
            <p>泛黄瓷白表盘与表盖内侧微刻痕，供大特写镜复用。</p>
          </div>
        </div>
      </aside>

      <div class="showcase__stage showcase__stage--video">
        <div class="shots-strip">
          <div
            v-for="shot in demoShots"
            :key="shot.code"
            :data-demo="`shot-${shot.code}`"
            class="shot-mini is-clickable"
            :class="{ 'is-selected': selectedShotCode === shot.code }"
            @click="handleManualSelectShot(shot.code)"
          >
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
              {{ activeShot.code }} · 动静分离 I2V 视频提示词（可灵 / 即梦 / Seedance 可用）
            </span>
            <span class="prompt-strip__meta">{{ activeShot.duration }} · {{ activeShot.camera }}</span>
          </div>
          <p class="prompt-strip__text">{{ activeShot.videoPrompt }}</p>
        </div>
      </div>

      <aside class="showcase__lore">
        <div class="showcase__lore-head">
          <span>视频制片交付包</span>
          <small>{{ exportDone ? '已归档 MinIO' : '就绪 100%' }}</small>
        </div>
        <div class="showcase__cards">
          <div class="lore-mini is-hit">
            <div class="lore-mini__top">
              <strong>一致化首帧图</strong>
              <em>{{ s03Ready ? '5 / 5 镜' : '4 / 5 镜' }}</em>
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
          <div
            data-demo="export-card"
            class="lore-mini is-clickable"
            :class="{ 'is-hit': exportDone }"
            @click="handleManualExport"
          >
            <div class="lore-mini__top">
              <strong>导出 &amp; 多平台排期</strong>
              <em>{{ exportDone ? '已导出 ✓' : 'JSON / CSV' }}</em>
            </div>
            <p>一键导出完整视频提示词清单与 9:16 竖版封面，跟踪红果 / 抖音上线。</p>
          </div>
        </div>
      </aside>
    </div>

    <!-- 视图 B：长篇小说写作与 AI 一键拆镜 -->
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
          <div class="showcase__paper-head">
            <h2 class="showcase__chapter">第三章 空屋里的灯</h2>
            <ElButton
              data-demo="split-btn"
              type="primary"
              size="small"
              plain
              @click="jumpToStep(1)"
            >
              <Icon icon="lucide:sparkles" class="mr-1" />
              一键拆分为短剧分镜
            </ElButton>
          </div>
          <p class="showcase__synopsis">
            梗概：沈砚夜探旧宅，发现茶尚温、窗闩完好，唯独窗台积灰上留着半只朝外的脚印。
          </p>
          <p class="showcase__para">
            他推开门。屋里没有人，桌上的茶还温着，杯沿留着一道极浅的口脂痕。
          </p>
          <p class="showcase__para">
            窗是从里面闩上的，可窗台的灰上印着半只脚印——朝外。沈砚在桌边坐下，把断刀横放在膝上。雨声忽然停了，静得能听见自己的心跳。
          </p>
          <p class="showcase__para showcase__para--typing">
            他数到七，灯芯轻轻爆了一下。{{ typedSuffix }}<span class="typing-caret" />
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
          <span>设定与四层记忆</span>
          <small>自动召回 3</small>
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

    <!-- 模拟操作结果轻提示 -->
    <Transition name="demo-toast">
      <div v-if="toastMessage" class="browser-demo__toast">
        <Icon icon="lucide:check-circle-2" />
        <span>{{ toastMessage }}</span>
      </div>
    </Transition>

    <!-- 点击涟漪 -->
    <span
      v-if="rippleKey > 0"
      :key="rippleKey"
      class="demo-ripple"
      :style="{ left: `${rippleX}px`, top: `${rippleY}px` }"
    />

    <!-- 虚拟鼠标光标 -->
    <div
      class="demo-cursor"
      :class="{ 'is-visible': cursorVisible, 'is-clicking': cursorClicking }"
      :style="{ transform: `translate3d(${cursorX}px, ${cursorY}px, 0)` }"
      aria-hidden="true"
    >
      <svg width="22" height="22" viewBox="0 0 24 24" fill="none">
        <path
          d="M5.5 3.5L18.5 11.2L12.6 12.8L10.3 18.8L5.5 3.5Z"
          fill="var(--color-brand)"
          stroke="#ffffff"
          stroke-width="1.8"
          stroke-linejoin="round"
        />
      </svg>
    </div>
  </div>
</template>

<style scoped lang="scss">
.browser-demo {
  position: relative;
  margin-top: 2.4rem;
  border: 1px solid var(--color-border);
  border-radius: var(--radius-lg, 14px);
  background: var(--color-bg-surface);
  box-shadow: var(--shadow-lg, 0 18px 40px -24px rgba(15, 23, 42, 0.2));
  overflow: hidden;
  text-align: left;
}

.browser-demo__bar {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 0.75rem;
  padding: 0.6rem 1rem;
  border-bottom: 1px solid var(--color-border);
  background: var(--color-bg-muted);
}

.browser-demo__dots {
  display: inline-flex;
  gap: 6px;
  span {
    width: 10px;
    height: 10px;
    border-radius: 50%;
    opacity: 0.85;
  }
  .dot-red { background: #ef4444; }
  .dot-yellow { background: #f59e0b; }
  .dot-green { background: #22c55e; }
}

.browser-demo__url {
  flex: 1;
  min-width: 200px;
  display: inline-flex;
  align-items: center;
  gap: 0.4rem;
  padding: 0.28rem 0.75rem;
  border-radius: 999px;
  border: 1px solid var(--color-border);
  background: var(--color-bg-surface);
  font-size: 0.75rem;
  color: var(--color-text-secondary);
}

.browser-demo__lock {
  font-size: 0.8rem;
  color: var(--color-brand);
  flex-shrink: 0;
}

.browser-demo__url-text {
  font-family: var(--font-mono, monospace);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.browser-demo__live {
  margin-left: auto;
  display: inline-flex;
  align-items: center;
  gap: 0.3rem;
  font-size: 0.7rem;
  font-weight: 600;
  color: var(--color-brand);
  flex-shrink: 0;

  i {
    width: 6px;
    height: 6px;
    border-radius: 50%;
    background: var(--color-brand);
    animation: pulse-dot 1.4s ease-in-out infinite;
  }
}

.browser-demo__controls {
  display: inline-flex;
  align-items: center;
  gap: 0.4rem;
}

.browser-demo__play-btn {
  display: inline-flex;
  align-items: center;
  gap: 0.25rem;
  font-size: 0.75rem;
}

.browser-demo__steps {
  display: flex;
  flex-wrap: wrap;
  gap: 0.4rem;
  padding: 0.45rem 1rem;
  border-bottom: 1px solid var(--color-border);
  background: var(--color-bg-surface);
}

.step-pill {
  padding: 0.22rem 0.65rem;
  border-radius: 999px;
  border: 1px solid var(--color-border);
  background: transparent;
  color: var(--color-text-secondary);
  font-size: 0.73rem;
  cursor: pointer;
  transition: all 0.2s ease;

  &:hover {
    border-color: var(--color-brand);
    color: var(--color-brand);
  }

  &.is-active {
    background: var(--color-brand-soft);
    border-color: var(--color-brand);
    color: var(--color-brand);
    font-weight: 600;
  }
}

.showcase__grid {
  display: grid;
  grid-template-columns: 220px minmax(0, 1fr) 235px;
  min-height: 360px;

  @media (max-width: 960px) {
    grid-template-columns: 1fr;
  }
}

.showcase__rail,
.showcase__lore {
  padding: 0.95rem;
  background: var(--color-bg-muted);
}

.showcase__rail {
  border-right: 1px solid var(--color-border);
}

.showcase__lore {
  border-left: 1px solid var(--color-border);
}

.showcase__sec-title,
.showcase__lore-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin: 0 0 0.7rem;
  font-size: 0.76rem;
  font-weight: 700;
  color: var(--color-text-secondary);

  small {
    font-weight: 600;
    color: var(--color-brand);
  }
}

.anchor-list,
.showcase__cards {
  display: flex;
  flex-direction: column;
  gap: 0.6rem;
}

.anchor-item,
.lore-mini {
  padding: 0.65rem 0.7rem;
  border-radius: 10px;
  border: 1px solid var(--color-border);
  background: var(--color-bg-surface);
  transition: border-color 0.2s ease, box-shadow 0.2s ease, transform 0.2s ease;

  &.is-clickable {
    cursor: pointer;
    &:hover {
      border-color: var(--color-brand);
    }
  }

  &.is-locked,
  &.is-hit {
    border-color: var(--color-brand);
    background: var(--color-bg-surface);
    box-shadow: 0 0 0 1px var(--color-brand-soft);
  }

  p {
    margin: 0.3rem 0 0;
    font-size: 0.73rem;
    line-height: 1.5;
    color: var(--color-text-secondary);
  }
}

.anchor-item__top,
.lore-mini__top {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 0.4rem;

  strong {
    font-size: 0.78rem;
    color: var(--color-text);
  }

  span,
  em {
    font-style: normal;
    font-size: 0.68rem;
    padding: 0.1rem 0.42rem;
    border-radius: 999px;
    background: var(--color-brand-soft);
    color: var(--color-brand);
    font-weight: 600;
    white-space: nowrap;
  }
}

.showcase__stage {
  padding: 0.95rem 1.05rem;
  display: flex;
  flex-direction: column;
  justify-content: space-between;
  gap: 0.85rem;
  background: var(--color-bg-surface);
}

.shots-strip {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 0.75rem;

  @media (max-width: 720px) {
    grid-template-columns: 1fr;
  }
}

.shot-mini {
  padding: 0.65rem;
  border-radius: 10px;
  border: 1px solid var(--color-border);
  background: var(--color-bg-muted);
  transition: all 0.25s ease;

  &.is-clickable {
    cursor: pointer;
    &:hover {
      border-color: var(--color-brand);
    }
  }

  &.is-selected {
    border-color: var(--color-brand);
    background: var(--color-bg-surface);
    box-shadow: 0 8px 20px -12px var(--color-brand);
    transform: translateY(-2px);
  }
}

.shot-mini__frame {
  padding: 0.55rem;
  border-radius: 8px;
  border: 1px dashed var(--color-border);
  background: var(--color-bg-surface);
  display: flex;
  flex-direction: column;
  gap: 0.5rem;
}

.shot-mini__badges,
.shot-mini__foot {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 0.35rem;
  font-size: 0.7rem;
  color: var(--color-text-secondary);
}

.shot-mini__code {
  font-weight: 700;
  color: var(--color-text);
}

.shot-mini__ratio {
  display: inline-flex;
  align-items: center;
  gap: 0.35rem;
  font-size: 0.72rem;
  font-weight: 600;
  color: var(--color-brand);
}

.shot-mini__foot em {
  font-style: normal;
  font-weight: 600;
  color: var(--color-brand);
}

.shot-mini__visual {
  margin: 0.55rem 0 0;
  font-size: 0.74rem;
  line-height: 1.5;
  color: var(--color-text);
}

.shot-mini__line {
  margin: 0.35rem 0 0;
  font-size: 0.72rem;
  color: var(--color-text-secondary);
}

.prompt-strip {
  padding: 0.75rem 0.9rem;
  border-radius: 10px;
  border: 1px solid var(--color-border);
  background: var(--color-bg-muted);
}

.prompt-strip__head {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 0.5rem;
  font-size: 0.74rem;
  margin-bottom: 0.4rem;
}

.prompt-strip__label {
  display: inline-flex;
  align-items: center;
  gap: 0.35rem;
  font-weight: 600;
  color: var(--color-brand);
}

.prompt-strip__meta {
  font-size: 0.72rem;
  color: var(--color-text-secondary);
}

.prompt-strip__text {
  margin: 0;
  font-size: 0.76rem;
  line-height: 1.6;
  color: var(--color-text);
}

.showcase__toc {
  list-style: none;
  margin: 0;
  padding: 0;
  display: flex;
  flex-direction: column;
  gap: 0.4rem;

  li {
    display: flex;
    justify-content: space-between;
    align-items: center;
    padding: 0.45rem 0.6rem;
    border-radius: 8px;
    font-size: 0.76rem;
    color: var(--color-text-secondary);

    &.is-active {
      background: var(--color-brand-soft);
      color: var(--color-brand);
      font-weight: 600;
    }

    small {
      font-size: 0.68rem;
      opacity: 0.8;
    }
  }
}

.showcase__paper-head {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 0.6rem;
  margin-bottom: 0.5rem;
}

.showcase__chapter {
  margin: 0;
  font-size: 1.05rem;
  font-weight: 700;
  color: var(--color-text);
}

.showcase__synopsis {
  margin: 0 0 0.75rem;
  padding: 0.5rem 0.7rem;
  border-radius: 8px;
  background: var(--color-bg-muted);
  font-size: 0.76rem;
  color: var(--color-text-secondary);
}

.showcase__para {
  margin: 0 0 0.65rem;
  font-size: 0.84rem;
  line-height: 1.75;
  color: var(--color-text);
}

.typing-caret {
  display: inline-block;
  width: 2px;
  height: 0.95em;
  vertical-align: text-bottom;
  margin-left: 2px;
  background: var(--color-brand);
  animation: blink-caret 0.9s step-end infinite;
}

.showcase__foot {
  display: flex;
  align-items: center;
  gap: 0.75rem;
  padding-top: 0.65rem;
  border-top: 1px solid var(--color-border);
  font-size: 0.74rem;
  color: var(--color-text-secondary);
}

.showcase__progress {
  flex: 1;
  height: 6px;
  border-radius: 999px;
  background: var(--color-bg-muted);
  overflow: hidden;

  i {
    display: block;
    width: 71%;
    height: 100%;
    border-radius: 999px;
    background: var(--color-brand);
  }
}

.browser-demo__toast {
  position: absolute;
  left: 50%;
  bottom: 14px;
  transform: translateX(-50%);
  display: inline-flex;
  align-items: center;
  gap: 0.45rem;
  padding: 0.45rem 0.9rem;
  border-radius: 999px;
  background: var(--color-text);
  color: var(--color-bg-surface);
  font-size: 0.76rem;
  font-weight: 500;
  box-shadow: 0 10px 24px -8px rgba(15, 23, 42, 0.35);
  pointer-events: none;
  z-index: 15;
}

.demo-toast-enter-active,
.demo-toast-leave-active {
  transition: all 0.25s ease;
}

.demo-toast-enter-from,
.demo-toast-leave-to {
  opacity: 0;
  transform: translate(-50%, 10px);
}

.demo-cursor {
  position: absolute;
  top: 0;
  left: 0;
  z-index: 20;
  pointer-events: none;
  opacity: 0;
  transition:
    transform 0.62s cubic-bezier(0.22, 1, 0.36, 1),
    opacity 0.22s ease;

  &.is-visible {
    opacity: 1;
  }

  &.is-clicking svg {
    transform: scale(0.84);
  }

  svg {
    display: block;
    filter: drop-shadow(0 3px 6px rgba(15, 23, 42, 0.28));
    transition: transform 0.14s ease;
  }
}

.demo-ripple {
  position: absolute;
  width: 28px;
  height: 28px;
  margin-left: -14px;
  margin-top: -14px;
  border-radius: 50%;
  border: 2px solid var(--color-brand);
  pointer-events: none;
  z-index: 18;
  animation: ripple-out 0.55s ease-out forwards;
}

@keyframes ripple-out {
  0% {
    transform: scale(0.35);
    opacity: 0.9;
  }
  100% {
    transform: scale(1.9);
    opacity: 0;
  }
}

@keyframes pulse-dot {
  0%, 100% { opacity: 1; transform: scale(1); }
  50% { opacity: 0.4; transform: scale(0.75); }
}

@keyframes blink-caret {
  0%, 100% { opacity: 1; }
  50% { opacity: 0; }
}
</style>

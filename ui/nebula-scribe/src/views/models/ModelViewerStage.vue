<script setup lang="ts">
import { onMounted, ref, watch } from 'vue'
import { Icon } from '@iconify/vue'
import {
  ElButton,
  ElMessage,
  ElOption,
  ElSegmented,
  ElSelect,
  ElSwitch,
  ElTooltip,
} from 'element-plus'

const props = defineProps<{
  src: string
  alt: string
  poster?: string
}>()

const emit = defineEmits<{
  (e: 'capture-cover', dataUrl: string): void
  (e: 'capture-snapshot', dataUrl: string): void
}>()

type StageBackdrop = 'light' | 'dark' | 'grid'

interface ModelViewerElement extends HTMLElement {
  availableAnimations?: string[]
  animationName?: string
  paused?: boolean
  play?: () => void
  pause?: () => void
  resetTurntableRotation?: () => void
  jumpCameraToGoal?: () => void
  cameraOrbit?: string
  cameraTarget?: string
  fieldOfView?: string
  toDataURL?: (type?: string, encoderOptions?: number) => string
}

const viewerRef = ref<ModelViewerElement | null>(null)
const ready = ref(false)
const loading = ref(true)
const loadError = ref<string | null>(null)

const autoRotate = ref(false)
const backdrop = ref<StageBackdrop>('light')
const animations = ref<string[]>([])
const currentAnimation = ref<string>('')
const isPlaying = ref(false)

const backdropOptions = [
  { label: '浅灰', value: 'light' },
  { label: '深灰', value: 'dark' },
  { label: '网格', value: 'grid' },
]

onMounted(async () => {
  try {
    await import('@google/model-viewer')
    ready.value = true
  } catch (err) {
    loadError.value = err instanceof Error ? err.message : '3D 预览引擎加载失败'
    loading.value = false
  }
})

watch(
  () => props.src,
  () => {
    loading.value = true
    loadError.value = null
    animations.value = []
    currentAnimation.value = ''
    isPlaying.value = false
  },
)

const handleModelLoad = () => {
  loading.value = false
  loadError.value = null
  const el = viewerRef.value
  const list = el?.availableAnimations ?? []
  animations.value = [...list]
  if (list.length > 0) {
    const walkAnim = list.find((name) => /walk|run/i.test(name)) ?? list[0]!
    currentAnimation.value = walkAnim
    isPlaying.value = true
  } else {
    currentAnimation.value = ''
    isPlaying.value = false
  }
}

const handleModelError = () => {
  loading.value = false
  loadError.value = '无法加载该 .glb 文件，请确认文件完整或重新上传'
}

const togglePlay = () => {
  const el = viewerRef.value
  if (!el || !currentAnimation.value) return
  if (isPlaying.value) {
    el.pause?.()
    isPlaying.value = false
  } else {
    el.play?.()
    isPlaying.value = true
  }
}

const handleAnimationChange = (name: string) => {
  currentAnimation.value = name
  const el = viewerRef.value
  if (!el) return
  el.animationName = name
  if (isPlaying.value) {
    el.play?.()
  }
}

const resetCamera = () => {
  const el = viewerRef.value
  if (!el) return
  el.cameraOrbit = 'auto auto auto'
  el.cameraTarget = 'auto auto auto'
  el.fieldOfView = 'auto'
  el.resetTurntableRotation?.()
}

const captureCurrentFrame = (target: 'cover' | 'snapshot') => {
  const el = viewerRef.value
  if (!el || typeof el.toDataURL !== 'function') {
    ElMessage.warning('3D 模型尚未就绪，请稍后再试')
    return
  }
  try {
    const dataUrl = el.toDataURL('image/png', 0.95)
    if (!dataUrl || dataUrl.length < 64) {
      ElMessage.warning('当前画面未能导出截图，请稍后重试')
      return
    }
    if (target === 'cover') {
      emit('capture-cover', dataUrl)
    } else {
      emit('capture-snapshot', dataUrl)
    }
  } catch {
    ElMessage.error('截图失败：请确认模型资源允许跨域导出')
  }
}
</script>

<template>
  <div class="mv-stage" :class="`mv-stage--${backdrop}`">
    <div class="mv-stage__topbar">
      <div class="mv-stage__controls">
        <ElSegmented v-model="backdrop" :options="backdropOptions" size="small" />
        <label class="mv-stage__toggle">
          <span>自动旋转</span>
          <ElSwitch v-model="autoRotate" size="small" />
        </label>
        <ElTooltip content="重置镜头视角" placement="bottom">
          <ElButton size="small" plain @click="resetCamera">
            <Icon icon="lucide:rotate-ccw" class="mv-stage__icon" />
            <span>重置视角</span>
          </ElButton>
        </ElTooltip>
      </div>

      <div v-if="animations.length > 0" class="mv-stage__anim">
        <ElSelect
          :model-value="currentAnimation"
          size="small"
          style="width: 148px"
          placeholder="选择动画"
          @update:model-value="handleAnimationChange"
        >
          <ElOption v-for="anim in animations" :key="anim" :label="anim" :value="anim" />
        </ElSelect>
        <ElButton size="small" plain @click="togglePlay">
          <Icon :icon="isPlaying ? 'lucide:pause' : 'lucide:play'" class="mv-stage__icon" />
          <span>{{ isPlaying ? '暂停' : '播放' }}</span>
        </ElButton>
      </div>
    </div>

    <div class="mv-stage__viewport">
      <model-viewer
        v-if="ready"
        ref="viewerRef"
        class="mv-stage__viewer"
        :src="src"
        :alt="alt"
        :poster="poster"
        camera-controls
        shadow-intensity="0.85"
        exposure="1.0"
        interaction-prompt="none"
        crossorigin="anonymous"
        :auto-rotate="autoRotate ? '' : undefined"
        :animation-name="currentAnimation || undefined"
        :autoplay="isPlaying ? '' : undefined"
        @load="handleModelLoad"
        @error="handleModelError"
      />

      <div v-if="loading && !loadError" class="mv-stage__overlay">
        <Icon icon="lucide:loader-2" class="mv-stage__spin" />
        <span>正在加载 3D 模型…</span>
      </div>

      <div v-if="loadError" class="mv-stage__overlay mv-stage__overlay--error">
        <Icon icon="lucide:alert-circle" class="mv-stage__err-icon" />
        <span>{{ loadError }}</span>
      </div>
    </div>

    <div class="mv-stage__footer">
      <span class="mv-stage__hint">
        <Icon icon="lucide:mouse" class="mv-stage__icon" />
        左键旋转 · 滚轮缩放 · 右键平移
      </span>
      <div class="mv-stage__actions">
        <ElButton size="small" plain :disabled="loading || Boolean(loadError)" @click="captureCurrentFrame('cover')">
          <Icon icon="lucide:image" class="mv-stage__icon" />
          <span>设为封面</span>
        </ElButton>
        <ElButton
          size="small"
          type="primary"
          :disabled="loading || Boolean(loadError)"
          @click="captureCurrentFrame('snapshot')"
        >
          <Icon icon="lucide:camera" class="mv-stage__icon" />
          <span>截取视角用于视频</span>
        </ElButton>
      </div>
    </div>
  </div>
</template>

<style scoped lang="scss">
.mv-stage {
  display: flex;
  flex-direction: column;
  height: 100%;
  min-height: 480px;
  border: 1px solid var(--color-border);
  border-radius: var(--radius-xl);
  overflow: hidden;
  background: var(--color-bg-soft);

  &--light {
    .mv-stage__viewport {
      background: radial-gradient(circle at 50% 35%, var(--color-bg-surface), var(--color-bg-soft));
    }
  }

  &--dark {
    .mv-stage__viewport {
      background: radial-gradient(circle at 50% 35%, var(--color-bg-elevated), #0b0f19);
    }
  }

  &--grid {
    .mv-stage__viewport {
      background-color: var(--color-bg-canvas);
      background-image:
        linear-gradient(45deg, var(--color-border) 25%, transparent 25%),
        linear-gradient(-45deg, var(--color-border) 25%, transparent 25%),
        linear-gradient(45deg, transparent 75%, var(--color-border) 75%),
        linear-gradient(-45deg, transparent 75%, var(--color-border) 75%);
      background-size: 20px 20px;
      background-position:
        0 0,
        0 10px,
        10px -10px,
        -10px 0;
    }
  }

  &__topbar,
  &__footer {
    display: flex;
    align-items: center;
    justify-content: space-between;
    flex-wrap: wrap;
    gap: 10px;
    padding: 10px 14px;
    background: var(--color-bg-surface);
  }

  &__topbar {
    border-bottom: 1px solid var(--color-border);
  }

  &__footer {
    border-top: 1px solid var(--color-border);
  }

  &__controls,
  &__anim,
  &__actions {
    display: flex;
    align-items: center;
    flex-wrap: wrap;
    gap: 8px;
  }

  &__toggle {
    display: inline-flex;
    align-items: center;
    gap: 6px;
    font-size: 12px;
    color: var(--color-text-secondary);
    padding: 0 4px;
  }

  &__viewport {
    position: relative;
    flex: 1;
    min-height: 360px;
  }

  &__viewer {
    width: 100%;
    height: 100%;
    min-height: 360px;
    display: block;
    --poster-color: transparent;
  }

  &__overlay {
    position: absolute;
    inset: 0;
    display: flex;
    flex-direction: column;
    align-items: center;
    justify-content: center;
    gap: 8px;
    background: color-mix(in srgb, var(--color-bg-canvas) 75%, transparent);
    color: var(--color-text-secondary);
    font-size: 13px;
    pointer-events: none;

    &--error {
      color: var(--color-danger);
      padding: 20px;
      text-align: center;
    }
  }

  &__spin {
    font-size: 24px;
    animation: mv-spin 1s linear infinite;
  }

  &__err-icon {
    font-size: 24px;
  }

  &__hint {
    display: inline-flex;
    align-items: center;
    gap: 6px;
    font-size: 12px;
    color: var(--color-text-secondary);
  }

  &__icon {
    font-size: 14px;
    margin-right: 4px;
  }
}

@keyframes mv-spin {
  from {
    transform: rotate(0deg);
  }
  to {
    transform: rotate(360deg);
  }
}
</style>

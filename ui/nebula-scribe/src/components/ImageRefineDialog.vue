<script setup lang="ts">
/**
 * 通用「以图改图 / 局部精修重绘」弹窗（复用 Element Plus 组件）：
 * 1. 支持两种模式：「基于原图精修改图」（以当前图作底图调用 /images/edits）与「换构图重新抽卡」；
 * 2. 内置常见瑕疵快捷修复词条、可选附带定妆防跑脸参考图（总数自动限制 ≤ 3 张对齐后端约束）；
 * 3. 原图与修改结果并排对比 + 全屏 ElImageViewer 缩放 + 支持「以结果继续二改」迭代精修。
 */
import { computed, ref, watch } from 'vue'
import { Icon } from '@iconify/vue'
import {
  ElAlert,
  ElButton,
  ElCheckbox,
  ElCollapse,
  ElCollapseItem,
  ElDialog,
  ElForm,
  ElFormItem,
  ElImageViewer,
  ElInput,
  ElMessage,
  ElOption,
  ElSegmented,
  ElSelect,
  ElTag,
} from 'element-plus'
import { generateImage } from '../api/ai'
import { recordPromptFeedback } from '../api/promptWorkshop'
import type { ImageGenerateResult } from '../types/ai'
import { ASPECT_RATIO_LABEL, type DramaAspectRatio } from '../types/casting'

export interface RefineExtraReference {
  url: string
  label: string
}

export interface ImageRefineApplyPayload {
  mode: 'new' | 'replace'
  result: ImageGenerateResult
  instruction: string
  fullPrompt: string
}

const props = withDefaults(
  defineProps<{
    open: boolean
    title?: string
    sourceImageUrl: string
    sourceLabel?: string
    basePrompt?: string
    negativePrompt?: string
    aspectRatio?: string
    extraReferences?: RefineExtraReference[]
    allowReplace?: boolean
    applyAsNewLabel?: string
    applyReplaceLabel?: string
    promptCode?: string
    workId?: string
  }>(),
  {
    title: '以图改图 / 局部精修',
    sourceLabel: '当前原图',
    basePrompt: '',
    negativePrompt: '',
    aspectRatio: '9:16',
    extraReferences: () => [],
    allowReplace: false,
    applyAsNewLabel: '保存为新版本并启用',
    applyReplaceLabel: '直接替换当前原图',
    promptCode: '',
    workId: '',
  },
)

const emit = defineEmits<{
  'update:open': [value: boolean]
  apply: [payload: ImageRefineApplyPayload]
}>()

const refineMode = ref<'edit' | 'regenerate'>('edit')
const refineModeOptions = [
  { label: '基于原图精修改图（保构图）', value: 'edit' },
  { label: '换构图重新抽卡', value: 'regenerate' },
]

const QUICK_FIX_CHIPS = [
  '修正手部与手指结构，保证五指自然无畸变',
  '优化面部五官与眼神清晰度，表情更自然生动',
  '保持原构图与人物不变，增强电影感明暗光影层次',
  '去除画面中多余文字、水印与杂乱畸变元素',
  '优化服装布料质感与细节，背景柔和浅景深',
]

const aspectOptions = Object.entries(ASPECT_RATIO_LABEL) as Array<[DramaAspectRatio, string]>

const workingBaseUrl = ref('')
const workingBaseLabel = ref('')
const instruction = ref('')
const editableBasePrompt = ref('')
const editableNegativePrompt = ref('')
const editableAspectRatio = ref<DramaAspectRatio>('9:16')
const selectedExtraRefUrls = ref<string[]>([])
const advancedOpen = ref<string[]>([])

const generating = ref(false)
const generatedResult = ref<ImageGenerateResult | null>(null)
const lastFullPrompt = ref('')
const reportFeedbackToWorkshop = ref(true)

// 弹窗内大图预览
const viewerOpen = ref(false)
const viewerIndex = ref(0)

const normalizeRatio = (raw?: string): DramaAspectRatio => {
  if (raw === '16:9' || raw === '3:4' || raw === '1:1' || raw === '9:16') return raw
  return '9:16'
}

const dedupedExtraRefs = computed(() => {
  const seen = new Set<string>([workingBaseUrl.value])
  const out: RefineExtraReference[] = []
  for (const item of props.extraReferences ?? []) {
    if (item.url && !seen.has(item.url)) {
      seen.add(item.url)
      out.push(item)
    }
  }
  return out
})

const maxSelectableExtraRefs = computed(() => (refineMode.value === 'edit' ? 2 : 3))

watch(
  () => [props.open, props.sourceImageUrl] as const,
  ([isOpen, srcUrl]) => {
    if (!isOpen) return
    refineMode.value = 'edit'
    workingBaseUrl.value = srcUrl || ''
    workingBaseLabel.value = props.sourceLabel || '当前原图'
    instruction.value = ''
    editableBasePrompt.value = props.basePrompt || ''
    editableNegativePrompt.value = props.negativePrompt || ''
    editableAspectRatio.value = normalizeRatio(props.aspectRatio)
    generatedResult.value = null
    lastFullPrompt.value = ''
    advancedOpen.value = []

    // 默认选中前 2 张附加定妆参考图，兼顾原图构图与人物脸部一致性
    const initExtras: string[] = []
    for (const refItem of props.extraReferences ?? []) {
      if (refItem.url && refItem.url !== srcUrl && !initExtras.includes(refItem.url) && initExtras.length < 2) {
        initExtras.push(refItem.url)
      }
    }
    selectedExtraRefUrls.value = initExtras
  },
  { immediate: true },
)

const isExtraRefSelected = (url: string) => selectedExtraRefUrls.value.includes(url)

const toggleExtraRef = (url: string, checked: boolean) => {
  if (checked) {
    if (selectedExtraRefUrls.value.includes(url)) return
    if (selectedExtraRefUrls.value.length >= maxSelectableExtraRefs.value) {
      ElMessage.info(`当前模式最多附加 ${maxSelectableExtraRefs.value} 张辅助参考图（单次总参考图上限 3 张）`)
      return
    }
    selectedExtraRefUrls.value.push(url)
  } else {
    selectedExtraRefUrls.value = selectedExtraRefUrls.value.filter((u) => u !== url)
  }
}

const appendQuickChip = (text: string) => {
  const cur = instruction.value.trim()
  if (cur.includes(text)) return
  instruction.value = cur ? `${cur}；${text}` : text
}

const buildFinalPrompt = (): string => {
  const inst = instruction.value.trim()
  const base = editableBasePrompt.value.trim()
  const parts: string[] = []
  if (refineMode.value === 'edit') {
    parts.push('请严格基于第1张参考图进行局部精修与重绘，保持原画面主体人物五官、机位构图与整体画风连贯一致。')
    if (inst) {
      parts.push(`本次具体修改要求：${inst}。`)
    }
    if (selectedExtraRefUrls.value.length > 0) {
      parts.push('同时参考其余定妆参考图，确保人物面部特征、发型与服饰细节不走样。')
    }
    if (base) {
      parts.push(`原画面设定参考：${base}`)
    }
  } else {
    if (base) {
      parts.push(base)
    }
    if (inst) {
      parts.push(`本次调整重点：${inst}。`)
    }
    if (selectedExtraRefUrls.value.length > 0) {
      parts.push('参考所附定妆图，保持人物五官、发型、服化道与全剧画风一致。')
    }
  }
  return parts.join('\n').trim()
}

const onGenerate = async () => {
  const inst = instruction.value.trim()
  const base = editableBasePrompt.value.trim()
  if (refineMode.value === 'edit' && !inst) {
    ElMessage.warning('请先填写需要修改的地方（也可点击下方快捷修复词条）')
    return
  }
  if (refineMode.value === 'regenerate' && !inst && !base) {
    ElMessage.warning('请填写调整要求或展开高级设置填写完整画面提示词')
    return
  }

  const finalPrompt = buildFinalPrompt()
  const refUrls: string[] = []
  if (refineMode.value === 'edit' && workingBaseUrl.value) {
    refUrls.push(workingBaseUrl.value)
  }
  for (const u of selectedExtraRefUrls.value) {
    if (u && !refUrls.includes(u) && refUrls.length < 3) {
      refUrls.push(u)
    }
  }

  generating.value = true
  try {
    const res = await generateImage({
      prompt: finalPrompt,
      negativePrompt: editableNegativePrompt.value.trim() || undefined,
      aspectRatio: editableAspectRatio.value,
      referenceImages: refUrls.length > 0 ? refUrls : undefined,
    })
    generatedResult.value = res
    lastFullPrompt.value = finalPrompt
    const sec = res.costMs ? `（耗时 ${(res.costMs / 1000).toFixed(1)}s）` : ''
    ElMessage.success(`修改图已生成${sec}，可点击图片放大对比或继续迭代修改`)
  } catch (err) {
    ElMessage.error(err instanceof Error ? err.message : '生成修改图失败，请稍后重试')
  } finally {
    generating.value = false
  }
}

/** 将本轮生成的图设为下一轮底图，支持连续多轮局部微调 */
const continueFromResult = () => {
  if (!generatedResult.value?.url) return
  workingBaseUrl.value = generatedResult.value.url
  workingBaseLabel.value = '上一轮修改图'
  generatedResult.value = null
  instruction.value = ''
  refineMode.value = 'edit'
  ElMessage.info('已将上轮结果设为新底图，请输入下一处修改要求')
}

const compareViewerUrls = computed(() => {
  const list: string[] = []
  if (workingBaseUrl.value) list.push(workingBaseUrl.value)
  if (generatedResult.value?.url) list.push(generatedResult.value.url)
  return list
})

const openCompareViewer = (which: 'before' | 'after') => {
  if (!compareViewerUrls.value.length) return
  viewerIndex.value = which === 'after' && compareViewerUrls.value.length > 1 ? 1 : 0
  viewerOpen.value = true
}

const onApply = (mode: 'new' | 'replace') => {
  if (!generatedResult.value) return
  const instText = instruction.value.trim()
  if (props.promptCode && reportFeedbackToWorkshop.value && instText) {
    void recordPromptFeedback(props.promptCode, {
      feedbackType: 'refine_issue',
      feedbackText: instText,
      workId: props.workId || undefined,
    }).catch(() => {
      // 反馈回流为非阻塞增强，失败不影响主流程采纳
    })
  }
  emit('apply', {
    mode,
    result: generatedResult.value,
    instruction: instText || (refineMode.value === 'edit' ? '局部精修改图' : '换构图重抽'),
    fullPrompt: lastFullPrompt.value || buildFinalPrompt(),
  })
  emit('update:open', false)
}
</script>

<template>
  <ElDialog
    :model-value="open"
    :title="title"
    width="820px"
    top="5vh"
    destroy-on-close
    append-to-body
    @update:model-value="(val) => emit('update:open', val)"
  >
    <div class="refine">
      <!-- 模式选择 -->
      <div class="refine__mode-row">
        <ElSegmented v-model="refineMode" :options="refineModeOptions" />
        <ElTag size="small" type="info" effect="plain">
          {{ refineMode === 'edit' ? '以当前图作底图 → /images/edits' : '抛弃原构图 → 结合定妆重新生成' }}
        </ElTag>
      </div>

      <!-- 前后并排对比画布 -->
      <section class="compare-grid" aria-label="修改前后对比">
        <div class="compare-card">
          <div class="compare-card__head">
            <span>修改前 · {{ workingBaseLabel }}</span>
            <ElButton
              v-if="workingBaseUrl"
              size="small"
              text
              type="primary"
              @click="openCompareViewer('before')"
            >
              <Icon icon="lucide:zoom-in" class="btn-ic" />
              放大原图
            </ElButton>
          </div>
          <div class="compare-card__stage compare-card__stage--zoomable" @click="openCompareViewer('before')">
            <img v-if="workingBaseUrl" :src="workingBaseUrl" :alt="workingBaseLabel" />
            <div v-else class="compare-card__empty">无底图</div>
          </div>
        </div>

        <div class="compare-card">
          <div class="compare-card__head">
            <span>
              修改后预览
              <ElTag v-if="generatedResult?.costMs" size="small" type="success" effect="plain" style="margin-left: 6px">
                {{ (generatedResult.costMs / 1000).toFixed(1) }}s
              </ElTag>
            </span>
            <div class="compare-card__head-ops">
              <ElButton
                v-if="generatedResult?.url"
                size="small"
                text
                @click="continueFromResult"
              >
                以此图继续二改
              </ElButton>
              <ElButton
                v-if="generatedResult?.url"
                size="small"
                text
                type="primary"
                @click="openCompareViewer('after')"
              >
                <Icon icon="lucide:zoom-in" class="btn-ic" />
                放大对比
              </ElButton>
            </div>
          </div>

          <div
            :class="['compare-card__stage', { 'compare-card__stage--zoomable': Boolean(generatedResult?.url) }]"
            @click="generatedResult?.url && openCompareViewer('after')"
          >
            <div v-if="generating" class="compare-card__loading">
              <Icon icon="lucide:loader-circle" class="spin-ic" />
              <strong>AI 正在精修重绘中…</strong>
              <small>通常需要 10–40 秒，请耐心等待</small>
            </div>
            <img
              v-else-if="generatedResult?.url"
              :src="generatedResult.url"
              alt="AI 精修改图结果"
            />
            <div v-else class="compare-card__empty">
              <Icon icon="lucide:wand-sparkles" class="empty-ic" />
              <span>在下方写明修改要求后点击「开始精修重绘」</span>
            </div>
          </div>
        </div>
      </section>

      <!-- 修改要求与快捷修复词条 -->
      <ElForm label-position="top" class="refine__form">
        <ElFormItem
          :label="refineMode === 'edit' ? '告诉 AI 你想修改哪里（越具体越准）' : '补充新构图或画面调整方向'"
        >
          <ElInput
            v-model="instruction"
            type="textarea"
            :rows="3"
            placeholder="例如：保持人物脸和姿态不变，把右手里的瓷杯换成一块旧青铜怀表，窗外加上倾盆大雨与冷蓝色月光"
          />
          <div class="chips">
            <span class="chips__label">快捷修复：</span>
            <ElButton
              v-for="chip in QUICK_FIX_CHIPS"
              :key="chip"
              size="small"
              plain
              @click="appendQuickChip(chip)"
            >
              + {{ chip }}
            </ElButton>
          </div>
        </ElFormItem>

        <!-- 可选辅助参考图（定妆防跑脸） -->
        <ElFormItem
          v-if="dedupedExtraRefs.length > 0"
          :label="`附带定妆参考图防跑脸（最多选 ${maxSelectableExtraRefs} 张）`"
        >
          <div class="extra-refs">
            <label
              v-for="item in dedupedExtraRefs"
              :key="item.url"
              :class="['extra-ref', { 'extra-ref--active': isExtraRefSelected(item.url) }]"
            >
              <img :src="item.url" :alt="item.label" />
              <div class="extra-ref__foot">
                <ElCheckbox
                  :model-value="isExtraRefSelected(item.url)"
                  @update:model-value="(val) => toggleExtraRef(item.url, Boolean(val))"
                >
                  <span class="extra-ref__name">{{ item.label }}</span>
                </ElCheckbox>
              </div>
            </label>
          </div>
        </ElFormItem>

        <!-- 高级参数折叠区 -->
        <ElCollapse v-model="advancedOpen">
          <ElCollapseItem title="高级设置：画幅比例、原基础描述与负向排除词" name="adv">
            <div class="adv-grid">
              <ElFormItem label="输出画幅">
                <ElSelect v-model="editableAspectRatio" style="width: 100%">
                  <ElOption v-for="[v, l] in aspectOptions" :key="v" :label="l" :value="v" />
                </ElSelect>
              </ElFormItem>

              <ElFormItem label="负向排除词（不想出现的内容）">
                <ElInput
                  v-model="editableNegativePrompt"
                  placeholder="例如：多余手指、文字水印、模糊畸变"
                  clearable
                />
              </ElFormItem>
            </div>

            <ElFormItem label="原画面基础设定提示词（自动附在修改指令后保持一致性）">
              <ElInput
                v-model="editableBasePrompt"
                type="textarea"
                :rows="3"
                placeholder="可留空或按需微调原分镜/定妆基础提示词"
              />
            </ElFormItem>
          </ElCollapseItem>
        </ElCollapse>
      </ElForm>

      <ElAlert
        v-if="generatedResult"
        type="success"
        show-icon
        :closable="false"
        title="修改图已就绪：点击图片可全屏左右键 A/B 对比，满意后在右下角确认采纳。"
      />

      <div v-if="promptCode" class="feedback-sync-row">
        <ElCheckbox v-model="reportFeedbackToWorkshop">
          采纳时将本次精修经验同步反馈至「提示词工坊」（帮助 AI 持续优化该模板）
        </ElCheckbox>
      </div>
    </div>

    <template #footer>
      <div class="dialog-foot">
        <div class="dialog-foot__left">
          <ElButton
            type="primary"
            :loading="generating"
            @click="onGenerate"
          >
            <Icon v-if="!generating" icon="lucide:wand-sparkles" class="btn-ic" />
            {{ generating ? '精修生成中…' : generatedResult ? '不满意，再生成一版' : '开始精修重绘' }}
          </ElButton>
        </div>

        <div class="dialog-foot__right">
          <ElButton @click="emit('update:open', false)">取消</ElButton>
          <ElButton
            v-if="allowReplace"
            :disabled="!generatedResult || generating"
            @click="onApply('new')"
          >
            {{ applyAsNewLabel }}
          </ElButton>
          <ElButton
            v-if="allowReplace"
            type="success"
            :disabled="!generatedResult || generating"
            @click="onApply('replace')"
          >
            {{ applyReplaceLabel }}
          </ElButton>
          <ElButton
            v-else
            type="success"
            :disabled="!generatedResult || generating"
            @click="onApply('new')"
          >
            {{ applyAsNewLabel }}
          </ElButton>
        </div>
      </div>
    </template>
  </ElDialog>

  <ElImageViewer
    v-if="viewerOpen"
    :url-list="compareViewerUrls"
    :initial-index="viewerIndex"
    :z-index="3600"
    show-progress
    hide-on-click-modal
    teleported
    @close="viewerOpen = false"
  >
    <template #progress="{ activeIndex, total }">
      <span>{{ activeIndex + 1 }} / {{ total }} · {{ activeIndex === 0 ? '修改前（原图）' : '修改后（新图）' }}</span>
    </template>
  </ElImageViewer>
</template>

<style scoped lang="scss">
.refine {
  display: flex;
  flex-direction: column;
  gap: 0.95rem;
}

.refine__mode-row {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 0.6rem;
}

.compare-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 0.85rem;
}

.compare-card {
  display: flex;
  flex-direction: column;
  border: 1px solid var(--color-border);
  border-radius: var(--radius-md);
  background: var(--color-bg-canvas);
  overflow: hidden;
}

.compare-card__head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 0.4rem;
  padding: 0.45rem 0.7rem;
  border-bottom: 1px solid var(--color-border);
  background: var(--color-bg-surface);
  font-size: 0.78rem;
  font-weight: 600;
  color: var(--color-text-primary);
}

.compare-card__head-ops {
  display: inline-flex;
  align-items: center;
  gap: 0.15rem;
}

.compare-card__stage {
  position: relative;
  height: 17rem;
  background: var(--color-bg-soft);
  display: grid;
  place-items: center;
  overflow: hidden;
}

.compare-card__stage--zoomable {
  cursor: zoom-in;
}

.compare-card__stage img {
  width: 100%;
  height: 100%;
  object-fit: contain;
  display: block;
}

.compare-card__empty,
.compare-card__loading {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 0.45rem;
  padding: 1rem;
  text-align: center;
  color: var(--color-text-secondary);
  font-size: 0.8rem;
}

.empty-ic,
.spin-ic {
  width: 1.75rem;
  height: 1.75rem;
  color: var(--color-brand);
}

.spin-ic {
  animation: spin 1s linear infinite;
}

@keyframes spin {
  to {
    transform: rotate(360deg);
  }
}

.refine__form {
  display: flex;
  flex-direction: column;
  gap: 0.25rem;
}

.chips {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 0.35rem;
  margin-top: 0.45rem;
}

.chips__label {
  font-size: 0.75rem;
  color: var(--color-text-secondary);
}

.extra-refs {
  display: flex;
  flex-wrap: wrap;
  gap: 0.6rem;
}

.extra-ref {
  width: 6.5rem;
  border: 1px solid var(--color-border);
  border-radius: var(--radius-sm);
  background: var(--color-bg-canvas);
  overflow: hidden;
  cursor: pointer;
  transition: border-color 0.15s var(--ease-soft);
}

.extra-ref--active {
  border-color: var(--color-brand);
  box-shadow: 0 0 0 2px var(--color-brand-soft);
}

.extra-ref img {
  width: 100%;
  height: 5.5rem;
  object-fit: cover;
  object-position: center top;
  display: block;
}

.extra-ref__foot {
  padding: 0.2rem 0.35rem;
}

.extra-ref__name {
  font-size: 0.72rem;
  max-width: 4.5rem;
  display: inline-block;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  vertical-align: bottom;
}

.adv-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 0 0.85rem;
}

.btn-ic {
  width: 0.88rem;
  height: 0.88rem;
  margin-right: 0.25rem;
}

.dialog-foot {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 0.65rem;
}

.dialog-foot__right {
  display: inline-flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 0.5rem;
}

.feedback-sync-row {
  padding-top: 0.2rem;
}

@media (max-width: 720px) {
  .compare-grid,
  .adv-grid {
    grid-template-columns: minmax(0, 1fr);
  }
}
</style>

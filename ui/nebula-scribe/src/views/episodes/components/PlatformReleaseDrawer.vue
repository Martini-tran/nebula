<script setup lang="ts">
/**
 * 单集「制片状态 & 多平台发布管理」抽屉（ElDrawer）：
 * - 管理单集的制片阶段、付费属性、计划交付日与制片备注
 * - 为每个已启用平台单独维护：发布状态、平台适配标题、话题标签、定时时间、线上链接、审核/驳回意见、播放量与完播率
 * - 一键复制适配该平台的宣发发布文案包
 */
import { computed, reactive, ref, watch } from 'vue'
import { Icon } from '@iconify/vue'
import {
  ElButton,
  ElDrawer,
  ElForm,
  ElFormItem,
  ElInput,
  ElInputNumber,
  ElMessage,
  ElOption,
  ElSelect,
  ElTabPane,
  ElTabs,
  ElTag,
} from 'element-plus'
import { getReleaseOfPlatform } from '../../../api/episode'
import type { StoryboardEpisode } from '../../../types/storyboard'
import {
  EPISODE_ACCESS_LABEL,
  EPISODE_STAGE_LABEL,
  EPISODE_STAGE_ORDER,
  PLATFORM_SPECS,
  RELEASE_STATUS_LABEL,
  type EpisodeAccessType,
  type EpisodeDistributionMeta,
  type EpisodePlatformRelease,
  type EpisodeStage,
  type PlatformReleaseStatus,
  type PublishPlatform,
  type WorkDistributionConfig,
} from '../../../types/episode'

const props = defineProps<{
  open: boolean
  saving?: boolean
  episode: StoryboardEpisode | null
  meta: EpisodeDistributionMeta | null
  config: WorkDistributionConfig | null
  initialPlatform?: PublishPlatform | null
}>()

const emit = defineEmits<{
  'update:open': [value: boolean]
  save: [payload: Omit<EpisodeDistributionMeta, 'workId' | 'episodeId' | 'updateTime'>]
  openStoryboard: [episodeId: string]
}>()

const stageOptions = EPISODE_STAGE_ORDER.map((s) => ({ label: EPISODE_STAGE_LABEL[s], value: s }))
const accessOptions = Object.entries(EPISODE_ACCESS_LABEL) as Array<[EpisodeAccessType, string]>
const releaseStatusOptions = Object.entries(RELEASE_STATUS_LABEL) as Array<[PlatformReleaseStatus, string]>

const enabledPlatforms = computed<PublishPlatform[]>(
  () => props.config?.enabledPlatforms ?? ['hongguo', 'douyin'],
)

const activePlatform = ref<PublishPlatform>('hongguo')

interface EditableRelease {
  platform: PublishPlatform
  status: PlatformReleaseStatus
  customTitle: string
  hashtagsText: string
  publishAt: string
  publishUrl: string
  reviewNote: string
  views: number | undefined
  completionRate: number | undefined
}

const form = reactive<{
  stage: EpisodeStage
  accessType: EpisodeAccessType
  plannedReleaseDate: string
  producerNote: string
  releases: Record<string, EditableRelease>
}>({
  stage: 'planning',
  accessType: 'free',
  plannedReleaseDate: '',
  producerNote: '',
  releases: {},
})

watch(
  () => [props.open, props.meta, props.initialPlatform] as const,
  ([isOpen, meta, initPlat]) => {
    if (!isOpen || !meta) return
    form.stage = meta.stage
    form.accessType = meta.accessType
    form.plannedReleaseDate = meta.plannedReleaseDate ?? ''
    form.producerNote = meta.producerNote ?? ''

    const nextReleases: Record<string, EditableRelease> = {}
    enabledPlatforms.value.forEach((pid) => {
      const existing = getReleaseOfPlatform(meta, pid)
      const tags = existing.hashtags?.length
        ? existing.hashtags
        : props.config?.defaultHashtags ?? []
      nextReleases[pid] = {
        platform: pid,
        status: existing.status,
        customTitle: existing.customTitle ?? '',
        hashtagsText: tags.join(' '),
        publishAt: existing.publishAt ?? '',
        publishUrl: existing.publishUrl ?? '',
        reviewNote: existing.reviewNote ?? '',
        views: existing.views ?? undefined,
        completionRate: existing.completionRate ?? undefined,
      }
    })
    form.releases = nextReleases
    activePlatform.value =
      initPlat && enabledPlatforms.value.includes(initPlat)
        ? initPlat
        : enabledPlatforms.value[0] ?? 'hongguo'
  },
  { immediate: true },
)

const currentRelease = computed(() => form.releases[activePlatform.value] ?? null)

const STATUS_TAG_TYPE: Record<PlatformReleaseStatus, 'info' | 'warning' | 'primary' | 'success' | 'danger'> = {
  unscheduled: 'info',
  reviewing: 'warning',
  scheduled: 'primary',
  published: 'success',
  rejected: 'danger',
}

/** 一键复制适配当前平台的发布宣发包 */
const copyPublishCopy = async () => {
  const rel = currentRelease.value
  const ep = props.episode
  if (!rel || !ep) return
  const spec = PLATFORM_SPECS[rel.platform]
  const title = rel.customTitle.trim() || ep.title
  const lines = [
    `【${spec.name} · 发布文案】`,
    `标题：${title}`,
    ep.hook ? `前3秒看点：${ep.hook}` : '',
    ep.cliffhanger ? `引导追更：${ep.cliffhanger}` : '',
    rel.hashtagsText.trim() ? `话题：${rel.hashtagsText.trim()}` : '',
    props.config?.filingNumber ? `备案号：${props.config.filingNumber}` : '',
  ].filter(Boolean)
  try {
    await navigator.clipboard.writeText(lines.join('\n'))
    ElMessage.success(`已复制「${spec.shortName}」发布文案包`)
  } catch {
    ElMessage.error('复制失败')
  }
}

const onSave = () => {
  const releases: EpisodePlatformRelease[] = enabledPlatforms.value.map((pid) => {
    const r = form.releases[pid]
    const tags = (r?.hashtagsText ?? '')
      .split(/[\s,，、]+/)
      .map((s) => s.trim())
      .filter(Boolean)
      .map((s) => (s.startsWith('#') ? s : `#${s}`))
    return {
      platform: pid,
      status: r?.status ?? 'unscheduled',
      customTitle: r?.customTitle.trim() || null,
      hashtags: [...new Set(tags)],
      publishAt: r?.publishAt.trim() || null,
      publishUrl: r?.publishUrl.trim() || null,
      reviewNote: r?.reviewNote.trim() || null,
      views: typeof r?.views === 'number' ? r.views : null,
      completionRate: typeof r?.completionRate === 'number' ? r.completionRate : null,
      updateTime: new Date().toISOString(),
    }
  })

  emit('save', {
    stage: form.stage,
    accessType: form.accessType,
    plannedReleaseDate: form.plannedReleaseDate.trim() || null,
    coverUrl: props.meta?.coverUrl ?? null,
    coverTitle: props.meta?.coverTitle ?? null,
    producerNote: form.producerNote.trim() || null,
    releases,
  })
}
</script>

<template>
  <ElDrawer
    :model-value="open"
    :title="`剧集与发行管理 · ${episode?.title ?? ''}`"
    size="600px"
    destroy-on-close
    @update:model-value="(val) => emit('update:open', val)"
  >
    <template v-if="episode">
      <!-- 顶部制片状态与商业属性 -->
      <section class="sec">
        <div class="sec__head">
          <h4>制片与商业化属性</h4>
          <ElButton size="small" type="primary" link @click="emit('openStoryboard', episode.id)">
            <Icon icon="lucide:film" class="btn-ic" />
            前往分镜台（{{ episode.shots.length }} 镜）
          </ElButton>
        </div>

        <ElForm label-position="top">
          <div class="grid-3">
            <ElFormItem label="制片阶段">
              <ElSelect v-model="form.stage" style="width: 100%">
                <ElOption v-for="o in stageOptions" :key="o.value" :label="o.label" :value="o.value" />
              </ElSelect>
            </ElFormItem>
            <ElFormItem label="观看 / 收费策略">
              <ElSelect v-model="form.accessType" style="width: 100%">
                <ElOption v-for="[v, l] in accessOptions" :key="v" :label="l" :value="v" />
              </ElSelect>
            </ElFormItem>
            <ElFormItem label="计划上线日期">
              <ElInput v-model="form.plannedReleaseDate" placeholder="2026-08-20" />
            </ElFormItem>
          </div>

          <ElFormItem label="制片 / 审核总备注">
            <ElInput
              v-model="form.producerNote"
              type="textarea"
              :rows="2"
              placeholder="记录本集制作重点、送审注意事项或卡点说明"
            />
          </ElFormItem>
        </ElForm>
      </section>

      <!-- 各平台独立排期与复盘数据 -->
      <section class="sec">
        <div class="sec__head">
          <h4>多平台发行排期与数据复盘</h4>
          <ElButton size="small" plain @click="copyPublishCopy">
            <Icon icon="lucide:copy" class="btn-ic" />
            复制本平台宣发包
          </ElButton>
        </div>

        <ElTabs v-model="activePlatform">
          <ElTabPane
            v-for="pid in enabledPlatforms"
            :key="pid"
            :name="pid"
          >
            <template #label>
              <span class="tab-label">
                <Icon :icon="PLATFORM_SPECS[pid].icon" />
                {{ PLATFORM_SPECS[pid].shortName }}
                <ElTag
                  v-if="form.releases[pid]"
                  size="small"
                  :type="STATUS_TAG_TYPE[form.releases[pid]!.status]"
                  effect="plain"
                >
                  {{ RELEASE_STATUS_LABEL[form.releases[pid]!.status] }}
                </ElTag>
              </span>
            </template>

            <div v-if="form.releases[pid]" class="plat-panel">
              <p class="plat-hint">
                {{ PLATFORM_SPECS[pid].name }} · {{ PLATFORM_SPECS[pid].ratioHint }} · {{ PLATFORM_SPECS[pid].note }}
              </p>

              <ElForm label-position="top">
                <div class="grid-2">
                  <ElFormItem label="平台发布状态">
                    <ElSelect v-model="form.releases[pid]!.status" style="width: 100%">
                      <ElOption v-for="[v, l] in releaseStatusOptions" :key="v" :label="l" :value="v" />
                    </ElSelect>
                  </ElFormItem>
                  <ElFormItem label="排期 / 发布时间">
                    <ElInput
                      v-model="form.releases[pid]!.publishAt"
                      placeholder="如：2026-08-18 18:00"
                    />
                  </ElFormItem>
                </div>

                <ElFormItem label="平台适配爆款标题（留空沿用剧集原标题）">
                  <ElInput
                    v-model="form.releases[pid]!.customTitle"
                    maxlength="80"
                    :placeholder="episode.title"
                  />
                </ElFormItem>

                <ElFormItem label="平台话题标签（空格分隔）">
                  <ElInput
                    v-model="form.releases[pid]!.hashtagsText"
                    placeholder="#断刀记 #悬疑短剧 #反转"
                  />
                </ElFormItem>

                <ElFormItem label="线上作品链接 / 平台剧集 ID">
                  <ElInput
                    v-model="form.releases[pid]!.publishUrl"
                    placeholder="https://... 或平台后台剧集 ID"
                  />
                </ElFormItem>

                <ElFormItem label="审核意见 / 驳回修改项 / 投流记录">
                  <ElInput
                    v-model="form.releases[pid]!.reviewNote"
                    type="textarea"
                    :rows="2"
                    placeholder="如：审核通过 / 第 2 秒画面偏暗需补光 / 首日投流 ROI 达标"
                  />
                </ElFormItem>

                <div class="grid-2">
                  <ElFormItem label="播放量（回填复盘）">
                    <ElInputNumber
                      v-model="form.releases[pid]!.views"
                      :min="0"
                      :step="1000"
                      controls-position="right"
                      style="width: 100%"
                    />
                  </ElFormItem>
                  <ElFormItem label="完播率（%，用于反推钩子优化）">
                    <ElInputNumber
                      v-model="form.releases[pid]!.completionRate"
                      :min="0"
                      :max="100"
                      :precision="1"
                      :step="1"
                      controls-position="right"
                      style="width: 100%"
                    />
                  </ElFormItem>
                </div>
              </ElForm>
            </div>
          </ElTabPane>
        </ElTabs>
      </section>
    </template>

    <template #footer>
      <ElButton @click="emit('update:open', false)">取消</ElButton>
      <ElButton type="primary" :loading="saving" @click="onSave">保存发行状态</ElButton>
    </template>
  </ElDrawer>
</template>

<style scoped lang="scss">
.sec {
  padding-bottom: 0.9rem;
  margin-bottom: 0.9rem;
  border-bottom: 1px solid var(--color-border);
}

.sec:last-child {
  border-bottom: 0;
  margin-bottom: 0;
}

.sec__head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 0.5rem;
  margin-bottom: 0.7rem;
}

.sec h4 {
  font-size: 0.88rem;
  font-weight: 700;
}

.btn-ic {
  width: 0.88rem;
  height: 0.88rem;
  margin-right: 0.25rem;
}

.grid-2 {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 0 0.75rem;
}

.grid-3 {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 0 0.65rem;
}

.tab-label {
  display: inline-flex;
  align-items: center;
  gap: 0.35rem;
  font-size: 0.82rem;
}

.plat-panel {
  padding-top: 0.35rem;
}

.plat-hint {
  margin-bottom: 0.75rem;
  padding: 0.5rem 0.7rem;
  border-radius: var(--radius-sm);
  background: var(--color-bg-soft);
  font-size: 0.76rem;
  color: var(--color-text-secondary);
}
</style>

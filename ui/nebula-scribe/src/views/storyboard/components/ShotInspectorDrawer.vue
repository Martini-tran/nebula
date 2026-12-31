<script setup lang="ts">
/**
 * 单镜深度精修抽屉（ElDrawer）：
 * - Tab 1「脚本与剧情走势」：景别/运镜/机位/时长/镜间续接、剧情节拍与张力值、关联时间线事件、台词与语速实时测算
 * - Tab 2「定妆资产与抽卡 Takes」：绑定人物+具体造型组、场景+时段组、道具、一键拼装生视频 Prompt、多版本抽卡池（Takes）
 */
import { computed, nextTick, reactive, ref, watch } from 'vue'
import { Icon } from '@iconify/vue'
import {
  ElButton,
  ElCheckbox,
  ElDrawer,
  ElForm,
  ElFormItem,
  ElImageViewer,
  ElInput,
  ElInputNumber,
  ElMessage,
  ElOption,
  ElPopconfirm,
  ElSelect,
  ElSlider,
  ElTabPane,
  ElTabs,
  ElTag,
  ElUpload,
  type UploadFile,
} from 'element-plus'
import { generateImage } from '../../../api/ai'
import { fileToImageAsset, getCharacterPrimaryImageUrl } from '../../../api/casting'
import { uploadScribeMedia } from '../../../api/media'
import { isMockMode } from '../../../api/mock'
import {
  assembleShotImagePrompt,
  assembleShotVideoPrompt,
  detectNonEastAsianCharacter,
  estimateDialogueSeconds,
  normalizeShotVideoConfig,
} from '../../../api/storyboard'
import { loadImageConcurrencyPref, runWithConcurrency } from '../../../utils/concurrency'
import ImageRefineDialog, {
  type ImageRefineApplyPayload,
  type RefineExtraReference,
} from '../../../components/ImageRefineDialog.vue'
import type { LoreEntry } from '../../../types/lore'
import type { TimelineEvent } from '../../../types/timeline'
import type {
  CharacterImageGroup,
  CharacterVoiceProfile,
  WorkStyleBible,
} from '../../../types/casting'
import {
  CAMERA_ANGLE_LABEL,
  CAMERA_MOVE_LABEL,
  CONTINUITY_LABEL,
  DEFAULT_SHOT_VIDEO_CONFIG,
  MOTION_SPEED_LABEL,
  PLOT_BEAT_LABEL,
  SHOT_SIZE_LABEL,
  SHOT_TAKE_KIND_LABEL,
  SHOT_TAKE_KIND_TAG_TYPE,
  SHOT_STATUS_LABEL,
  VIDEO_GEN_MODE_LABEL,
  VIDEO_PROMPT_LANG_LABEL,
  VOICE_MODE_LABEL,
  type CameraAngle,
  type CameraMove,
  type MotionSpeed,
  type PlotBeatType,
  type ShotCharacterBinding,
  type ShotContinuity,
  type ShotSize,
  type ShotStatus,
  type ShotTake,
  type ShotVideoConfig,
  type StoryboardShot,
  type VideoGenMode,
  type VideoPromptLang,
  type VoiceMode,
} from '../../../types/storyboard'

const props = defineProps<{
  open: boolean
  shot: StoryboardShot | null
  shotCode: string
  aspectRatio?: string
  loreEntries: LoreEntry[]
  castingGroups: CharacterImageGroup[]
  voices: CharacterVoiceProfile[]
  styleBible: WorkStyleBible | null
  timelineEvents: TimelineEvent[]
}>()

const emit = defineEmits<{
  'update:open': [value: boolean]
  save: [updated: StoryboardShot]
  jumpCasting: [assetId: string]
}>()

const activeTab = ref<'script' | 'visual'>('script')

const shotSizeOptions = Object.entries(SHOT_SIZE_LABEL) as Array<[ShotSize, string]>
const cameraMoveOptions = Object.entries(CAMERA_MOVE_LABEL) as Array<[CameraMove, string]>
const cameraAngleOptions = Object.entries(CAMERA_ANGLE_LABEL) as Array<[CameraAngle, string]>
const continuityOptions = Object.entries(CONTINUITY_LABEL) as Array<[ShotContinuity, string]>
const beatOptions = Object.entries(PLOT_BEAT_LABEL) as Array<[PlotBeatType, string]>
const voiceModeOptions = Object.entries(VOICE_MODE_LABEL) as Array<[VoiceMode, string]>
const statusOptions = Object.entries(SHOT_STATUS_LABEL) as Array<[ShotStatus, string]>
const videoGenModeOptions = Object.entries(VIDEO_GEN_MODE_LABEL) as Array<[VideoGenMode, string]>
const motionSpeedOptions = Object.entries(MOTION_SPEED_LABEL) as Array<[MotionSpeed, string]>
const promptLangOptions = Object.entries(VIDEO_PROMPT_LANG_LABEL) as Array<[VideoPromptLang, string]>

const tensionMarks = { 1: '1', 2: '2', 3: '3', 4: '4', 5: '5' }

const characters = computed(() => props.loreEntries.filter((e) => e.kind === 'character'))
const locations = computed(() => props.loreEntries.filter((e) => e.kind === 'location'))
const items = computed(() => props.loreEntries.filter((e) => e.kind === 'item'))

const loreMap = computed(() => new Map(props.loreEntries.map((e) => [String(e.id), e])))
const groupMap = computed(() => new Map(props.castingGroups.map((g) => [g.id, g])))

const groupsOfAsset = (assetId: string | number) =>
  props.castingGroups.filter((g) => String(g.characterId) === String(assetId))

const draft = reactive<{
  durationSec: number
  shotSize: ShotSize
  cameraMove: CameraMove
  cameraAngle: CameraAngle
  continuity: ShotContinuity
  transitionNote: string
  timelineEventId: string
  beatType: PlotBeatType
  tension: number
  characterBindings: ShotCharacterBinding[]
  locationId: string
  locationGroupId: string
  itemIds: string[]
  visualAction: string
  dialogue: string
  speakerId: string
  voiceMode: VoiceMode
  sfx: string
  imagePrompt: string
  videoPrompt: string
  videoConfig: ShotVideoConfig
  status: ShotStatus
  takes: ShotTake[]
}>({
  durationSec: 4,
  shotSize: 'medium',
  cameraMove: 'static',
  cameraAngle: 'eye',
  continuity: 'cut',
  transitionNote: '',
  timelineEventId: '',
  beatType: 'setup',
  tension: 3,
  characterBindings: [],
  locationId: '',
  locationGroupId: '',
  itemIds: [],
  visualAction: '',
  dialogue: '',
  speakerId: '',
  voiceMode: 'vo',
  sfx: '',
  imagePrompt: '',
  videoPrompt: '',
  videoConfig: { ...DEFAULT_SHOT_VIDEO_CONFIG },
  status: 'draft',
  takes: [],
})

watch(
  () => [props.open, props.shot] as const,
  ([isOpen, shot]) => {
    if (!isOpen || !shot) return
    activeTab.value = 'script'
    draft.durationSec = shot.durationSec
    draft.shotSize = shot.shotSize
    draft.cameraMove = shot.cameraMove
    draft.cameraAngle = shot.cameraAngle
    draft.continuity = shot.continuity
    draft.transitionNote = shot.transitionNote ?? ''
    draft.timelineEventId = shot.timelineEventId ? String(shot.timelineEventId) : ''
    draft.beatType = shot.beatType
    draft.tension = shot.tension
    draft.characterBindings = shot.characterBindings.map((b) => ({ ...b }))
    draft.locationId = shot.locationId ? String(shot.locationId) : ''
    draft.locationGroupId = shot.locationGroupId ?? ''
    draft.itemIds = shot.itemIds.map((id) => String(id))
    draft.visualAction = shot.visualAction
    draft.dialogue = shot.dialogue ?? ''
    draft.speakerId = shot.speakerId ? String(shot.speakerId) : ''
    draft.voiceMode = shot.voiceMode
    draft.sfx = shot.sfx ?? ''
    draft.imagePrompt = shot.imagePrompt ?? ''
    draft.videoPrompt = shot.videoPrompt ?? ''
    draft.videoConfig = normalizeShotVideoConfig(shot.videoConfig)
    draft.status = shot.status
    draft.takes = shot.takes.map((t, idx) => ({
      ...t,
      id: t.id || `take-init-${idx}-${Date.now()}`,
    }))
  },
  { immediate: true },
)

const buildCurrentShotObject = (): StoryboardShot => {
  const base = props.shot!
  return {
    ...base,
    durationSec: Math.max(1, Math.round(draft.durationSec)),
    shotSize: draft.shotSize,
    cameraMove: draft.cameraMove,
    cameraAngle: draft.cameraAngle,
    continuity: draft.continuity,
    transitionNote: draft.transitionNote.trim() || null,
    timelineEventId: draft.timelineEventId || null,
    beatType: draft.beatType,
    tension: Math.min(5, Math.max(1, Math.round(draft.tension))) as 1 | 2 | 3 | 4 | 5,
    characterBindings: draft.characterBindings.map((b) => ({ ...b })),
    locationId: draft.locationId || null,
    locationGroupId: draft.locationGroupId || null,
    itemIds: [...draft.itemIds],
    visualAction: draft.visualAction.trim(),
    dialogue: draft.dialogue.trim() || null,
    speakerId: draft.speakerId || null,
    voiceMode: draft.voiceMode,
    sfx: draft.sfx.trim() || null,
    imagePrompt: draft.imagePrompt.trim() || null,
    videoPrompt: draft.videoPrompt.trim() || null,
    videoConfig: normalizeShotVideoConfig(draft.videoConfig),
    status: draft.status,
    takes: draft.takes.map((t) => ({ ...t })),
    updateTime: new Date().toISOString(),
  }
}

/** 实时台词语速测算 */
const speechMetrics = computed(() => {
  if (!props.shot) return { chars: 0, rate: 4.5, estimatedSec: 0, isOverrun: false }
  return estimateDialogueSeconds(buildCurrentShotObject(), props.voices)
})

const locationGroups = computed(() => (draft.locationId ? groupsOfAsset(draft.locationId) : []))

const onPickLocation = (locId: string) => {
  draft.locationId = locId
  const groups = locId ? groupsOfAsset(locId) : []
  const def = groups.find((g) => g.isDefault) ?? groups[0]
  draft.locationGroupId = def?.id ?? ''
}

// 绑定/解绑角色
const charToAdd = ref('')

const addCharacterBinding = () => {
  if (!charToAdd.value) return
  if (draft.characterBindings.some((b) => String(b.characterId) === charToAdd.value)) {
    ElMessage.info('该角色已绑定在本镜头')
    return
  }
  const groups = groupsOfAsset(charToAdd.value)
  const def = groups.find((g) => g.isDefault) ?? groups[0]
  draft.characterBindings.push({
    characterId: charToAdd.value,
    groupId: def?.id ?? null,
  })
  charToAdd.value = ''
}

const removeCharacterBinding = (charId: string | number) => {
  draft.characterBindings = draft.characterBindings.filter(
    (b) => String(b.characterId) !== String(charId),
  )
}

/** 当前镜头在 auto 路由下是否自动切换为英文视频词（防欧美角色变亚洲脸） */
const autoEnglishRouted = computed(() => {
  if (!props.shot) return false
  if (draft.videoConfig.promptLang === 'en') return true
  if (draft.videoConfig.promptLang === 'zh') return false
  return detectNonEastAsianCharacter(buildCurrentShotObject(), loreMap.value, groupMap.value)
})

const onAssembleImagePrompt = () => {
  if (!props.shot) return
  draft.imagePrompt = assembleShotImagePrompt({
    shot: buildCurrentShotObject(),
    styleBible: props.styleBible,
    loreMap: loreMap.value,
    groupMap: groupMap.value,
  })
  ElMessage.success('已融合画风圣经与绑定定妆组，生成本镜「首帧生图提示词」')
}

const copyImagePrompt = async () => {
  if (!draft.imagePrompt.trim()) {
    ElMessage.warning('生图提示词为空，可先点「一键拼装生图词」')
    return
  }
  try {
    await navigator.clipboard.writeText(draft.imagePrompt)
    ElMessage.success('已复制首帧生图提示词')
  } catch {
    ElMessage.error('复制失败')
  }
}

const onAssemblePrompt = () => {
  if (!props.shot) return
  draft.videoPrompt = assembleShotVideoPrompt({
    shot: buildCurrentShotObject(),
    styleBible: props.styleBible,
    loreMap: loreMap.value,
    groupMap: groupMap.value,
  })
  ElMessage.success(
    autoEnglishRouted.value
      ? '已按 M1 动静分离规范生成英文「图生视频提示词」（防欧变亚）'
      : '已按 M1 动静分离规范生成「图生视频提示词」（不含静态重绘词）',
  )
}

const copyPrompt = async () => {
  if (!draft.videoPrompt.trim()) {
    ElMessage.warning('视频提示词为空，可先点「一键拼装视频词」')
    return
  }
  try {
    await navigator.clipboard.writeText(draft.videoPrompt)
    ElMessage.success('已复制图生视频提示词')
  } catch {
    ElMessage.error('复制失败')
  }
}

// ----------------------------------------------------------------- 抽卡版本池（Takes）

const takeModel = ref('Kling 2.1')
const takeNote = ref('')
const takeUrlInput = ref('')
const useBoundRefs = ref(true)
const uploadingTake = ref(false)
const generatingTake = ref(false)
const takeBatchCount = ref<number>(1)
const takeGenDone = ref(0)
const takeBatchCountOptions = [
  { label: '生成 1 张', value: 1 },
  { label: '并发抽 2 张', value: 2 },
  { label: '并发抽 3 张', value: 3 },
  { label: '并发抽 4 张', value: 4 },
]

/** 收集本镜头绑定角色与场景的主参考图（最多 3 张），用于图生图保持跨镜一致 */
const boundReferenceImageUrls = computed(() => {
  const urls: string[] = []
  const pushUnique = (url?: string | null) => {
    if (url && !urls.includes(url) && urls.length < 3) {
      urls.push(url)
    }
  }
  for (const b of draft.characterBindings) {
    if (b.groupId) {
      const grp = groupMap.value.get(b.groupId)
      const img = grp?.images.find((i) => i.isPrimary) ?? grp?.images[0]
      pushUnique(img?.url)
    } else {
      pushUnique(getCharacterPrimaryImageUrl(props.castingGroups, b.characterId))
    }
  }
  if (draft.locationGroupId) {
    const grp = groupMap.value.get(draft.locationGroupId)
    const img = grp?.images.find((i) => i.isPrimary) ?? grp?.images[0]
    pushUnique(img?.url)
  } else if (draft.locationId) {
    pushUnique(getCharacterPrimaryImageUrl(props.castingGroups, draft.locationId))
  }
  return urls
})

const onGenerateAiTake = async () => {
  if (!props.shot) return
  if (!draft.imagePrompt.trim()) {
    draft.imagePrompt = assembleShotImagePrompt({
      shot: buildCurrentShotObject(),
      styleBible: props.styleBible,
      loreMap: loreMap.value,
      groupMap: groupMap.value,
    })
  }
  if (!draft.imagePrompt.trim()) {
    ElMessage.warning('请先填写画面动作描述或首帧生图提示词')
    return
  }

  generatingTake.value = true
  takeGenDone.value = 0
  const total = Math.max(1, Math.min(4, takeBatchCount.value))
  const threads = total === 1 ? 1 : Math.min(total, Math.max(2, loadImageConcurrencyPref(3)))
  try {
    const refs = useBoundRefs.value ? boundReferenceImageUrls.value : []
    const tasks = Array.from({ length: total }, (_, idx) => idx)
    let firstAdded = false
    const summary = await runWithConcurrency(
      tasks,
      threads,
      () =>
        generateImage({
          prompt: draft.imagePrompt.trim(),
          negativePrompt: props.styleBible?.negativePrompt ?? undefined,
          aspectRatio: props.aspectRatio || props.styleBible?.aspectRatio || '9:16',
          referenceImages: refs.length ? refs : undefined,
        }),
      {
        onSuccess: (_t, res) => {
          takeGenDone.value += 1
          const nextIdx = draft.takes.length + 1
          const selectThis = !firstAdded
          if (selectThis) {
            firstAdded = true
            draft.takes.forEach((t) => {
              t.selected = false
            })
          }
          const costSec = res.costMs ? `${(res.costMs / 1000).toFixed(1)}s` : ''
          draft.takes.push({
            id: `take-${Date.now()}-${Math.random().toString(36).slice(2, 5)}`,
            label: `Take ${nextIdx} · AI 首帧`,
            kind: 'keyframe',
            imageUrl: res.url,
            model: res.model ? `${res.provider}/${res.model}` : `Rova (${res.mode === 'i2i' ? '参考图' : '文生图'})`,
            note: takeNote.value.trim() || (costSec ? `耗时 ${costSec}` : undefined),
            selected: selectThis,
            createTime: new Date().toISOString(),
          })
          if (draft.status === 'draft') draft.status = 'keyframe_ready'
        },
        onError: (_t, err) => {
          takeGenDone.value += 1
          ElMessage.error(err instanceof Error ? err.message : 'AI 生成分镜首帧失败')
        },
      },
    )
    takeNote.value = ''
    if (summary.succeeded > 0) {
      ElMessage.success(
        total === 1
          ? '已 AI 生成新首帧并选定入片'
          : `已并发生成 ${summary.succeeded} / ${total} 版首帧，可点大图左右键对比选片`,
      )
    }
  } finally {
    generatingTake.value = false
  }
}

const getInheritedPosterUrl = () =>
  draft.takes.find((t) => t.selected && t.imageUrl)?.imageUrl
  || draft.takes.find((t) => t.imageUrl)?.imageUrl
  || ''

const resolveWorkId = (): string | undefined => {
  const id = props.castingGroups[0]?.workId ?? props.loreEntries[0]?.workId
  return id != null ? String(id) : undefined
}

const onUploadTake = async (uploadFile: UploadFile) => {
  const raw = uploadFile.raw
  const isImage = Boolean(raw && raw.type.startsWith('image/'))
  const isVideo = Boolean(
    raw && (raw.type.startsWith('video/') || /\.(mp4|webm|mov|m4v)$/i.test(raw.name)),
  )
  if (!raw || (!isImage && !isVideo)) {
    ElMessage.warning('请上传图片（PNG/JPG/WebP）或视频片段（MP4/WebM/MOV）')
    return
  }

  uploadingTake.value = true
  try {
    let imageUrl = ''
    let videoUrl: string | undefined
    if (isMockMode.value) {
      if (isVideo) {
        videoUrl = URL.createObjectURL(raw)
        imageUrl = getInheritedPosterUrl()
      } else {
        const asset = await fileToImageAsset(raw)
        imageUrl = asset.url
      }
    } else {
      const uploaded = await uploadScribeMedia(raw, {
        workId: resolveWorkId(),
        category: isVideo ? 'video' : 'storyboard',
      })
      if (uploaded.mediaKind === 'video') {
        videoUrl = uploaded.url
        imageUrl = getInheritedPosterUrl()
      } else {
        imageUrl = uploaded.url
      }
    }

    const nextIdx = draft.takes.length + 1
    draft.takes.forEach((t) => {
      t.selected = false
    })
    draft.takes.push({
      id: `take-${Date.now()}-${Math.random().toString(36).slice(2, 5)}`,
      label: `Take ${nextIdx} · ${raw.name.replace(/\.[^.]+$/, '').slice(0, 14)}`,
      kind: isVideo ? 'video' : 'keyframe',
      imageUrl,
      videoUrl,
      model: takeModel.value.trim() || undefined,
      note: takeNote.value.trim() || undefined,
      selected: true,
      createTime: new Date().toISOString(),
    })
    if (isVideo) {
      draft.status = 'video_ready'
    } else if (draft.status === 'draft') {
      draft.status = 'keyframe_ready'
    }
    takeNote.value = ''
    ElMessage.success(isVideo ? `已上传视频 Take ${nextIdx} 并选定入片` : `已上传首帧 Take ${nextIdx} 并选定入片`)
  } catch (err) {
    ElMessage.error(err instanceof Error ? err.message : '上传素材失败，请稍后重试')
  } finally {
    uploadingTake.value = false
  }
}

const onAddTakeByUrl = () => {
  const url = takeUrlInput.value.trim()
  if (!/^https?:\/\//i.test(url)) {
    ElMessage.warning('请输入以 http:// 或 https:// 开头的图片或视频链接')
    return
  }
  const isVideo = /\.(mp4|webm|mov|m4v)(\?.*)?$/i.test(url)
  const nextIdx = draft.takes.length + 1
  draft.takes.forEach((t) => {
    t.selected = false
  })
  draft.takes.push({
    id: `take-${Date.now()}-${Math.random().toString(36).slice(2, 5)}`,
    label: `Take ${nextIdx} · ${isVideo ? '外链视频' : '外链首帧'}`,
    kind: isVideo ? 'video' : 'keyframe',
    imageUrl: isVideo ? getInheritedPosterUrl() : url,
    videoUrl: isVideo ? url : undefined,
    model: takeModel.value.trim() || undefined,
    note: takeNote.value.trim() || undefined,
    selected: true,
    createTime: new Date().toISOString(),
  })
  if (isVideo) {
    draft.status = 'video_ready'
  } else if (draft.status === 'draft') {
    draft.status = 'keyframe_ready'
  }
  takeUrlInput.value = ''
  takeNote.value = ''
  ElMessage.success(`已添加外链 Take ${nextIdx} 并选定入片`)
}

const selectTake = (takeId: string, index?: number) => {
  draft.takes.forEach((t, i) => {
    t.selected = index !== undefined ? i === index : t.id === takeId
  })
}

const removeTake = (takeId: string, index?: number) => {
  const idx = index !== undefined ? index : draft.takes.findIndex((t) => t.id === takeId)
  if (idx === -1) return
  const wasSelected = draft.takes[idx]?.selected
  draft.takes.splice(idx, 1)
  if (wasSelected && draft.takes[0]) {
    draft.takes[0].selected = true
  }
}

const onSave = () => {
  if (!props.shot) return
  emit('save', buildCurrentShotObject())
  emit('update:open', false)
}

// ----------------------------------------------------------------- 抽屉内大图放大预览

interface PreviewTakeEntry {
  url: string
  label: string
  takeIndex: number | null
}

const previewOpen = ref(false)
const previewEntries = ref<PreviewTakeEntry[]>([])
const previewIndex = ref(0)

const previewUrls = computed(() => previewEntries.value.map((e) => e.url))

const focusImageViewer = () => {
  void nextTick(() => {
    const el = document.querySelector('.el-image-viewer__wrapper') as HTMLElement | null
    el?.focus()
  })
}

const openTakeImagePreview = (takeIndex: number) => {
  const entries: PreviewTakeEntry[] = []
  let targetIdx = -1
  draft.takes.forEach((t, i) => {
    if (!t.imageUrl) return
    if (i === takeIndex) targetIdx = entries.length
    entries.push({
      url: t.imageUrl,
      label: t.label || `Take ${i + 1}`,
      takeIndex: i,
    })
  })
  if (targetIdx === -1) return
  previewEntries.value = entries
  previewIndex.value = targetIdx
  previewOpen.value = true
  focusImageViewer()
}

const openSingleImagePreview = (url?: string | null, label = '定妆参考图') => {
  if (!url) return
  previewEntries.value = [{ url, label, takeIndex: null }]
  previewIndex.value = 0
  previewOpen.value = true
  focusImageViewer()
}

const selectPreviewedTake = (activeIdx: number) => {
  const entry = previewEntries.value[activeIdx]
  if (!entry || entry.takeIndex === null) return
  const target = draft.takes[entry.takeIndex]
  if (!target) return
  selectTake(target.id, entry.takeIndex)
  ElMessage.success(`已选定「${entry.label}」，点「保存镜头修改」生效`)
}

// ----------------------------------------------------------------- 基于抽卡版本「以图改图 / 精修」

const refineOpen = ref(false)
const refiningTake = ref<ShotTake | null>(null)

const refineExtraRefs = computed<RefineExtraReference[]>(() => {
  const out: RefineExtraReference[] = []
  const seen = new Set<string>(refiningTake.value?.imageUrl ? [refiningTake.value.imageUrl] : [])
  const pushRef = (url: string | null | undefined, label: string) => {
    if (!url || seen.has(url)) return
    seen.add(url)
    out.push({ url, label })
  }
  for (const b of draft.characterBindings) {
    const name = loreMap.value.get(String(b.characterId))?.name ?? '角色'
    if (b.groupId) {
      const grp = groupMap.value.get(b.groupId)
      const img = grp?.images.find((i) => i.isPrimary) ?? grp?.images[0]
      pushRef(img?.url, `${name} · ${grp?.name ?? '定妆'}`)
    } else {
      pushRef(getCharacterPrimaryImageUrl(props.castingGroups, b.characterId), `${name} · 主定妆`)
    }
  }
  if (draft.locationGroupId) {
    const grp = groupMap.value.get(draft.locationGroupId)
    const img = grp?.images.find((i) => i.isPrimary) ?? grp?.images[0]
    const locName = draft.locationId ? loreMap.value.get(draft.locationId)?.name ?? '场景' : '场景'
    pushRef(img?.url, `${locName} · ${grp?.name ?? '场景'}`)
  } else if (draft.locationId) {
    const locName = loreMap.value.get(draft.locationId)?.name ?? '场景'
    pushRef(getCharacterPrimaryImageUrl(props.castingGroups, draft.locationId), `${locName} · 场景`)
  }
  return out
})

const openTakeRefine = (take: ShotTake) => {
  if (!take.imageUrl) return
  refiningTake.value = take
  refineOpen.value = true
}

const onApplyTakeRefine = (payload: ImageRefineApplyPayload) => {
  const srcLabel = refiningTake.value?.label || '原版'
  const nextIdx = draft.takes.length + 1
  draft.takes.forEach((t) => {
    t.selected = false
  })
  const costSec = payload.result.costMs ? ` · ${(payload.result.costMs / 1000).toFixed(1)}s` : ''
  draft.takes.push({
    id: `take-${Date.now()}-${Math.random().toString(36).slice(2, 5)}`,
    label: `Take ${nextIdx} · 精修改图`,
    kind: 'keyframe',
    imageUrl: payload.result.url,
    model: payload.result.model
      ? `${payload.result.provider}/${payload.result.model}`
      : `AI 改图 (${payload.result.mode === 'i2i' ? '精修' : '重抽'})`,
    note: `基于 ${srcLabel}：${payload.instruction.slice(0, 64)}${costSec}`,
    selected: true,
    createTime: new Date().toISOString(),
  })
  if (draft.status === 'draft') draft.status = 'keyframe_ready'
  ElMessage.success(`已新增 Take ${nextIdx} 并选定入片，点击底部「保存镜头修改」即可生效`)
}
</script>

<template>
  <ElDrawer
    :model-value="open"
    :title="`精修镜头 · ${shotCode}`"
    size="580px"
    destroy-on-close
    @update:model-value="(val) => emit('update:open', val)"
  >
    <template v-if="shot">
      <ElTabs v-model="activeTab">
        <!-- Tab 1：脚本、声音与剧情走势 -->
        <ElTabPane label="脚本与剧情走势" name="script">
          <ElForm label-position="top">
            <div v-if="shot.sourceQuote" class="source-quote">
              <div class="source-quote__head">
                <Icon icon="lucide:book-open-text" />
                <span>锚定原文（第 {{ shot.sourceParagraphs.join('、') || '-' }} 段）</span>
              </div>
              <p>{{ shot.sourceQuote }}</p>
            </div>

            <div class="grid-3">
              <ElFormItem label="景别">
                <ElSelect v-model="draft.shotSize" style="width: 100%">
                  <ElOption v-for="[v, l] in shotSizeOptions" :key="v" :label="l" :value="v" />
                </ElSelect>
              </ElFormItem>
              <ElFormItem label="运镜">
                <ElSelect v-model="draft.cameraMove" style="width: 100%">
                  <ElOption v-for="[v, l] in cameraMoveOptions" :key="v" :label="l" :value="v" />
                </ElSelect>
              </ElFormItem>
              <ElFormItem label="机位角度">
                <ElSelect v-model="draft.cameraAngle" style="width: 100%">
                  <ElOption v-for="[v, l] in cameraAngleOptions" :key="v" :label="l" :value="v" />
                </ElSelect>
              </ElFormItem>
            </div>

            <div class="grid-3">
              <ElFormItem label="镜长（秒）">
                <ElInputNumber v-model="draft.durationSec" :min="1" :max="15" style="width: 100%" />
              </ElFormItem>
              <ElFormItem label="镜间续接">
                <ElSelect v-model="draft.continuity" style="width: 100%">
                  <ElOption v-for="[v, l] in continuityOptions" :key="v" :label="l" :value="v" />
                </ElSelect>
              </ElFormItem>
              <ElFormItem label="出片状态">
                <ElSelect v-model="draft.status" style="width: 100%">
                  <ElOption v-for="[v, l] in statusOptions" :key="v" :label="l" :value="v" />
                </ElSelect>
              </ElFormItem>
            </div>

            <div class="grid-2">
              <ElFormItem label="剧情节拍类型">
                <ElSelect v-model="draft.beatType" style="width: 100%">
                  <ElOption v-for="[v, l] in beatOptions" :key="v" :label="l" :value="v" />
                </ElSelect>
              </ElFormItem>
              <ElFormItem label="关联时间线剧情节点">
                <ElSelect
                  v-model="draft.timelineEventId"
                  clearable
                  filterable
                  placeholder="可选：绑定剧情事件"
                  style="width: 100%"
                >
                  <ElOption
                    v-for="ev in timelineEvents"
                    :key="ev.id"
                    :label="`${ev.timeLabel} · ${ev.title}`"
                    :value="String(ev.id)"
                  />
                </ElSelect>
              </ElFormItem>
            </div>

            <ElFormItem :label="`情绪 / 冲突张力值（${draft.tension} / 5）`">
              <div class="slider-wrap">
                <ElSlider v-model="draft.tension" :min="1" :max="5" :step="1" :marks="tensionMarks" show-stops />
              </div>
            </ElFormItem>

            <ElFormItem label="画面动作与构图描写">
              <ElInput
                v-model="draft.visualAction"
                type="textarea"
                :rows="3"
                placeholder="描述画面里谁在做什么、光线氛围与核心视觉焦点"
              />
            </ElFormItem>

            <div class="grid-2">
              <ElFormItem label="发声 / 口型驱动方式">
                <ElSelect v-model="draft.voiceMode" style="width: 100%">
                  <ElOption v-for="[v, l] in voiceModeOptions" :key="v" :label="l" :value="v" />
                </ElSelect>
              </ElFormItem>
              <ElFormItem label="说话角色（按音色卡算语速）">
                <ElSelect
                  v-model="draft.speakerId"
                  clearable
                  filterable
                  placeholder="旁白或选择角色"
                  style="width: 100%"
                >
                  <ElOption v-for="c in characters" :key="c.id" :label="c.name" :value="String(c.id)" />
                </ElSelect>
              </ElFormItem>
            </div>

            <ElFormItem label="台词 / 旁白">
              <ElInput
                v-model="draft.dialogue"
                type="textarea"
                :rows="2"
                :disabled="draft.voiceMode === 'silent'"
                placeholder="输入本镜台词或内心独白"
              />
              <div v-if="draft.voiceMode !== 'silent' && speechMetrics.chars > 0" class="speech-meter">
                <ElTag :type="speechMetrics.isOverrun ? 'danger' : 'success'" size="small" effect="plain">
                  {{ speechMetrics.chars }} 字 · 按 {{ speechMetrics.rate }} 字/秒 ≈ {{ speechMetrics.estimatedSec }}s
                </ElTag>
                <span v-if="speechMetrics.isOverrun" class="speech-meter__warn">
                  超出当前镜长 {{ draft.durationSec }}s，建议加长镜长或精简对白！
                </span>
              </div>
            </ElFormItem>

            <div class="grid-2">
              <ElFormItem label="音效 / BGM 提示">
                <ElInput v-model="draft.sfx" placeholder="如：暴雨声、远方更鼓声、拔刀声" />
              </ElFormItem>
              <ElFormItem label="剪辑 / 轴线备注">
                <ElInput v-model="draft.transitionNote" placeholder="如：承接上一镜尾帧、声音提前入" />
              </ElFormItem>
            </div>
          </ElForm>
        </ElTabPane>

        <!-- Tab 2：定妆资产绑定 + 提示词 + 抽卡版本池 -->
        <ElTabPane label="定妆资产与抽卡 Takes" name="visual">
          <section class="sec">
            <div class="sec__head">
              <h4>出场人物 & 绑定定妆造型组</h4>
              <div class="add-char-row">
                <ElSelect
                  v-model="charToAdd"
                  size="small"
                  filterable
                  placeholder="选择出场人物"
                  style="width: 9.5rem"
                >
                  <ElOption v-for="c in characters" :key="c.id" :label="c.name" :value="String(c.id)" />
                </ElSelect>
                <ElButton size="small" type="primary" plain :disabled="!charToAdd" @click="addCharacterBinding">
                  + 绑定
                </ElButton>
              </div>
            </div>

            <p v-if="draft.characterBindings.length === 0" class="sec__empty">
              未绑定出场人物（空景/环境镜可留空）。
            </p>
            <ul v-else class="binding-list">
              <li v-for="b in draft.characterBindings" :key="String(b.characterId)" class="binding-item">
                <img
                  v-if="getCharacterPrimaryImageUrl(castingGroups, b.characterId)"
                  :src="getCharacterPrimaryImageUrl(castingGroups, b.characterId)!"
                  class="binding-thumb binding-thumb--zoomable"
                  title="点击放大查看定妆参考图"
                  alt=""
                  @click="openSingleImagePreview(getCharacterPrimaryImageUrl(castingGroups, b.characterId), loreMap.get(String(b.characterId))?.name || '定妆参考图')"
                />
                <span v-else class="binding-avatar">
                  {{ (loreMap.get(String(b.characterId))?.name ?? '?').slice(0, 1) }}
                </span>

                <div class="binding-info">
                  <strong>{{ loreMap.get(String(b.characterId))?.name ?? `角色#${b.characterId}` }}</strong>
                  <ElSelect
                    v-model="b.groupId"
                    size="small"
                    placeholder="选择定妆造型组"
                    style="width: 100%"
                  >
                    <ElOption
                      v-for="g in groupsOfAsset(b.characterId)"
                      :key="g.id"
                      :label="`${g.name}（${g.images.length}张）`"
                      :value="g.id"
                    />
                  </ElSelect>
                </div>

                <ElButton size="small" text @click="emit('jumpCasting', String(b.characterId))">
                  去定妆
                </ElButton>
                <ElButton
                  size="small"
                  text
                  type="danger"
                  @click="removeCharacterBinding(b.characterId)"
                >
                  <Icon icon="lucide:x" />
                </ElButton>
              </li>
            </ul>
          </section>

          <section class="sec">
            <h4>场景定妆 & 关键道具</h4>
            <div class="grid-2">
              <ElFormItem label="绑定场景地点">
                <ElSelect
                  :model-value="draft.locationId"
                  size="small"
                  clearable
                  filterable
                  placeholder="选择设定库地点"
                  style="width: 100%"
                  @update:model-value="(val) => onPickLocation(String(val || ''))"
                >
                  <ElOption v-for="loc in locations" :key="loc.id" :label="loc.name" :value="String(loc.id)" />
                </ElSelect>
              </ElFormItem>
              <ElFormItem label="场景时段 / 光影定妆组">
                <ElSelect
                  v-model="draft.locationGroupId"
                  size="small"
                  clearable
                  :disabled="!draft.locationId"
                  placeholder="选择场景定妆组"
                  style="width: 100%"
                >
                  <ElOption
                    v-for="g in locationGroups"
                    :key="g.id"
                    :label="`${g.name}（${g.images.length}张）`"
                    :value="g.id"
                  />
                </ElSelect>
              </ElFormItem>
            </div>

            <ElFormItem label="涉及关键道具">
              <ElSelect
                v-model="draft.itemIds"
                size="small"
                multiple
                clearable
                placeholder="如：断刀"
                style="width: 100%"
              >
                <ElOption v-for="it in items" :key="it.id" :label="it.name" :value="String(it.id)" />
              </ElSelect>
            </ElFormItem>
          </section>

          <section class="sec">
            <div class="sec__head">
              <h4>
                首帧生图提示词（Image Prompt）
                <ElTag size="small" type="info" effect="plain" style="margin-left: 0.35rem">
                  含定妆外貌 / 场景 / 画风圣经
                </ElTag>
              </h4>
              <div class="sec__ops">
                <ElButton size="small" type="primary" link @click="onAssembleImagePrompt">
                  <Icon icon="lucide:image" class="btn-ic" />
                  一键拼装生图词
                </ElButton>
                <ElButton size="small" link @click="copyImagePrompt">复制</ElButton>
              </div>
            </div>
            <ElInput
              v-model="draft.imagePrompt"
              type="textarea"
              :rows="4"
              placeholder="用于 AI 生成或精修首帧图片：点击「一键拼装生图词」自动融合定妆外貌、场景材质与全剧画风圣经"
            />
          </section>

          <section class="sec">
            <div class="sec__head">
              <h4>
                图生视频提示词（Video Prompt · I2V 动静分离）
                <ElTag
                  size="small"
                  :type="autoEnglishRouted ? 'warning' : 'success'"
                  effect="plain"
                  style="margin-left: 0.35rem"
                >
                  {{ autoEnglishRouted ? '英文防漂移路由' : '仅描述运动与稳态护栏' }}
                </ElTag>
              </h4>
              <div class="sec__ops">
                <ElButton size="small" type="primary" link @click="onAssemblePrompt">
                  <Icon icon="lucide:sparkles" class="btn-ic" />
                  一键拼装视频词
                </ElButton>
                <ElButton size="small" link @click="copyPrompt">复制</ElButton>
              </div>
            </div>

            <div class="grid-3 video-cfg-row">
              <ElFormItem label="生成模式">
                <ElSelect v-model="draft.videoConfig.mode" size="small" style="width: 100%">
                  <ElOption
                    v-for="[val, label] in videoGenModeOptions"
                    :key="val"
                    :label="label"
                    :value="val"
                  />
                </ElSelect>
              </ElFormItem>
              <ElFormItem label="运动速度">
                <ElSelect v-model="draft.videoConfig.speed" size="small" style="width: 100%">
                  <ElOption
                    v-for="[val, label] in motionSpeedOptions"
                    :key="val"
                    :label="label"
                    :value="val"
                  />
                </ElSelect>
              </ElFormItem>
              <ElFormItem label="语言路由">
                <ElSelect v-model="draft.videoConfig.promptLang" size="small" style="width: 100%">
                  <ElOption
                    v-for="[val, label] in promptLangOptions"
                    :key="val"
                    :label="label"
                    :value="val"
                  />
                </ElSelect>
              </ElFormItem>
            </div>

            <ElFormItem label="身份 / 空间防穿帮锁词（可选）" style="margin-bottom: 0.6rem">
              <ElInput
                v-model="draft.videoConfig.stabilityAnchor"
                size="small"
                clearable
                placeholder="如：the same European man / 车辆始终紧贴轨道上方（拼装时自动置顶锁定）"
              />
            </ElFormItem>

            <ElInput
              v-model="draft.videoPrompt"
              type="textarea"
              :rows="4"
              placeholder="用于图生视频（可灵 / 即梦 / Veo / ComfyUI）：不含静态外貌与画风重绘词，只描述单动作、微物理、运镜与防变形护栏"
            />
          </section>

          <section class="sec">
            <div class="sec__head">
              <h4>抽卡版本池（Takes · 共 {{ draft.takes.length }} 版）</h4>
              <div class="sec__ops">
                <ElSelect
                  v-model="takeBatchCount"
                  size="small"
                  :disabled="generatingTake"
                  style="width: 6.8rem"
                  aria-label="单次并发抽卡数量"
                >
                  <ElOption
                    v-for="opt in takeBatchCountOptions"
                    :key="opt.value"
                    :label="opt.label"
                    :value="opt.value"
                  />
                </ElSelect>
                <ElButton
                  size="small"
                  type="primary"
                  :loading="generatingTake"
                  @click="onGenerateAiTake"
                >
                  <Icon v-if="!generatingTake" icon="lucide:wand-sparkles" class="btn-ic" />
                  {{
                    generatingTake
                      ? takeBatchCount > 1
                        ? `并发中 ${takeGenDone}/${takeBatchCount}…`
                        : 'AI 生成中…'
                      : takeBatchCount > 1
                        ? `并发抽 ${takeBatchCount} 张`
                        : 'AI 生成首帧'
                  }}
                </ElButton>
              </div>
            </div>

            <div class="take-ai-hint">
              <ElCheckbox v-model="useBoundRefs" :disabled="boundReferenceImageUrls.length === 0">
                附带已绑定定妆参考图（{{ boundReferenceImageUrls.length }} 张，保持人物/场景一致）
              </ElCheckbox>
            </div>

            <div class="take-upload-bar">
              <ElInput v-model="takeModel" size="small" placeholder="模型（如 Kling 2.1）" style="width: 9rem" />
              <ElInput v-model="takeNote" size="small" placeholder="抽卡备注（可选）" style="flex: 1" />
              <ElUpload
                accept="image/*,video/mp4,video/webm,video/quicktime"
                :auto-upload="false"
                :show-file-list="false"
                :disabled="uploadingTake"
                :on-change="onUploadTake"
              >
                <ElButton size="small" type="primary" plain :loading="uploadingTake">
                  <Icon v-if="!uploadingTake" icon="lucide:upload" class="btn-ic" />
                  {{ uploadingTake ? '上传中…' : '上传首帧 / 视频' }}
                </ElButton>
              </ElUpload>
            </div>

            <div class="take-upload-bar">
              <ElInput
                v-model="takeUrlInput"
                size="small"
                clearable
                placeholder="或粘贴图片 / MP4 视频直链（如可灵 / 即梦导出链接）"
                style="flex: 1"
                @keyup.enter="onAddTakeByUrl"
              />
              <ElButton size="small" plain @click="onAddTakeByUrl">
                <Icon icon="lucide:link" class="btn-ic" />
                贴入链接
              </ElButton>
            </div>

            <p v-if="draft.takes.length === 0" class="sec__empty">
              暂无抽卡版本，上传首帧图片或生成视频片段（MP4/WebM/MOV）可在此对比选片。
            </p>
            <div v-else class="takes-grid">
              <article
                v-for="(take, takeIdx) in draft.takes"
                :key="`${take.id}-${takeIdx}`"
                :class="['take-card', { 'take-card--selected': take.selected }]"
              >
                <div
                  :class="['take-card__media', { 'take-card__media--zoomable': Boolean(take.imageUrl && !take.videoUrl) }]"
                  :title="take.imageUrl && !take.videoUrl ? '点击放大对比查看' : undefined"
                  @click="take.imageUrl && !take.videoUrl ? openTakeImagePreview(takeIdx) : selectTake(take.id, takeIdx)"
                >
                  <video
                    v-if="take.videoUrl"
                    :src="take.videoUrl"
                    :poster="take.imageUrl || undefined"
                    controls
                    playsinline
                    preload="metadata"
                    class="take-card__video"
                    @click.stop
                  />
                  <img v-else-if="take.imageUrl" :src="take.imageUrl" :alt="take.label" />

                  <div class="take-card__badges">
                    <ElTag
                      v-if="take.kind && take.kind !== 'keyframe'"
                      size="small"
                      :type="SHOT_TAKE_KIND_TAG_TYPE[take.kind] ?? 'info'"
                      effect="dark"
                    >
                      {{ SHOT_TAKE_KIND_LABEL[take.kind] ?? '视频' }}
                    </ElTag>
                    <ElTag
                      v-else-if="take.videoUrl"
                      size="small"
                      type="success"
                      effect="dark"
                    >
                      成片视频
                    </ElTag>
                    <ElTag
                      v-if="take.selected"
                      size="small"
                      type="primary"
                      effect="dark"
                    >
                      已选入片
                    </ElTag>
                  </div>

                  <div v-if="take.imageUrl" class="take-card__media-ops">
                    <button
                      type="button"
                      class="take-card__media-btn"
                      title="基于此图精修 / 重新生成"
                      aria-label="基于此图精修改图"
                      @click.stop="openTakeRefine(take)"
                    >
                      <Icon icon="lucide:wand-sparkles" />
                    </button>
                    <button
                      type="button"
                      class="take-card__media-btn"
                      title="放大查看首帧"
                      aria-label="放大查看首帧"
                      @click.stop="openTakeImagePreview(takeIdx)"
                    >
                      <Icon icon="lucide:zoom-in" />
                    </button>
                  </div>
                </div>
                <div class="take-card__body">
                  <strong>{{ take.label }}</strong>
                  <small v-if="take.model">{{ take.model }}{{ take.seed ? ` · #${take.seed}` : '' }}</small>
                  <p v-if="take.note">{{ take.note }}</p>
                  <div class="take-card__foot">
                    <ElButton
                      size="small"
                      text
                      type="primary"
                      :disabled="take.selected"
                      @click="selectTake(take.id, takeIdx)"
                    >
                      {{ take.selected ? '当前采用' : '选定入片' }}
                    </ElButton>
                    <ElPopconfirm
                      title="删除该抽卡版本？"
                      confirm-button-text="删除"
                      cancel-button-text="取消"
                      confirm-button-type="danger"
                      @confirm="removeTake(take.id, takeIdx)"
                    >
                      <template #reference>
                        <ElButton size="small" text type="danger">删除</ElButton>
                      </template>
                    </ElPopconfirm>
                  </div>
                </div>
              </article>
            </div>
          </section>
        </ElTabPane>
      </ElTabs>
    </template>

    <template #footer>
      <ElButton @click="emit('update:open', false)">取消</ElButton>
      <ElButton type="primary" @click="onSave">保存镜头修改</ElButton>
    </template>
  </ElDrawer>

  <ElImageViewer
    v-if="previewOpen"
    :url-list="previewUrls"
    :initial-index="previewIndex"
    :z-index="3500"
    show-progress
    hide-on-click-modal
    teleported
    @close="previewOpen = false"
  >
    <template #progress="{ activeIndex, total }">
      <span class="viewer-progress-pill">
        <span>{{ activeIndex + 1 }} / {{ total }} · {{ previewEntries[activeIndex]?.label || '' }}</span>
        <template v-if="previewEntries[activeIndex]?.takeIndex !== null && previewEntries[activeIndex]?.takeIndex !== undefined">
          <ElTag
            v-if="draft.takes[previewEntries[activeIndex]!.takeIndex!]?.selected"
            size="small"
            type="primary"
            effect="dark"
          >
            当前采用
          </ElTag>
          <ElButton
            v-else
            size="small"
            type="primary"
            @click.stop="selectPreviewedTake(activeIndex)"
          >
            选定此版入片
          </ElButton>
        </template>
      </span>
    </template>
  </ElImageViewer>

  <ImageRefineDialog
    v-model:open="refineOpen"
    :title="`精修改图 · ${shotCode}`"
    :source-image-url="refiningTake?.imageUrl ?? ''"
    :source-label="refiningTake?.label ?? '当前抽卡图'"
    :base-prompt="draft.imagePrompt || draft.videoPrompt"
    :negative-prompt="styleBible?.negativePrompt ?? ''"
    :aspect-ratio="aspectRatio || styleBible?.aspectRatio || '9:16'"
    :extra-references="refineExtraRefs"
    apply-as-new-label="加入抽卡池并选定入片"
    @apply="onApplyTakeRefine"
  />
</template>

<style scoped lang="scss">
.source-quote {
  margin-bottom: 0.9rem;
  padding: 0.65rem 0.8rem;
  border-left: 3px solid var(--color-brand);
  border-radius: 0 var(--radius-md) var(--radius-md) 0;
  background: var(--color-bg-soft);
}

.source-quote__head {
  display: inline-flex;
  align-items: center;
  gap: 0.35rem;
  font-size: 0.74rem;
  font-weight: 700;
  color: var(--color-brand);
  margin-bottom: 0.25rem;
}

.source-quote p {
  font-size: 0.8rem;
  line-height: 1.55;
  color: var(--color-text-secondary);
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

.slider-wrap {
  width: 100%;
  padding: 0 0.5rem 0.65rem;
}

.speech-meter {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 0.45rem;
  margin-top: 0.35rem;
}

.speech-meter__warn {
  font-size: 0.75rem;
  font-weight: 600;
  color: var(--color-danger);
}

.sec {
  display: flex;
  flex-direction: column;
  gap: 0.6rem;
  padding-bottom: 0.95rem;
  margin-bottom: 0.95rem;
  border-bottom: 1px solid var(--color-border);
}

.sec:last-child {
  border-bottom: 0;
  margin-bottom: 0;
}

.sec__head {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 0.5rem;
}

.sec h4 {
  font-size: 0.86rem;
  font-weight: 700;
}

.sec__ops,
.add-char-row {
  display: inline-flex;
  align-items: center;
  gap: 0.4rem;
}

.sec__empty {
  font-size: 0.8rem;
  color: var(--color-text-secondary);
}

.binding-list {
  display: flex;
  flex-direction: column;
  gap: 0.5rem;
  margin: 0;
  padding: 0;
  list-style: none;
}

.binding-item {
  display: flex;
  align-items: center;
  gap: 0.55rem;
  padding: 0.5rem 0.6rem;
  border: 1px solid var(--color-border);
  border-radius: var(--radius-md);
  background: var(--color-bg-canvas);
}

.binding-thumb {
  width: 2.3rem;
  height: 2.8rem;
  border-radius: var(--radius-sm);
  object-fit: cover;
  flex-shrink: 0;
}

.binding-thumb--zoomable {
  cursor: zoom-in;
}

.binding-avatar {
  display: inline-grid;
  place-items: center;
  width: 2.3rem;
  height: 2.8rem;
  border-radius: var(--radius-sm);
  background: var(--color-brand-soft);
  color: var(--color-brand);
  font-weight: 700;
  flex-shrink: 0;
}

.binding-info {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 0.25rem;
}

.binding-info strong {
  font-size: 0.84rem;
}

.btn-ic {
  width: 0.85rem;
  height: 0.85rem;
  margin-right: 0.25rem;
}

.take-ai-hint {
  margin-bottom: 0.45rem;
}

.take-upload-bar {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 0.45rem;
}

.takes-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 0.7rem;
}

.take-card {
  border: 1px solid var(--color-border);
  border-radius: var(--radius-md);
  background: var(--color-bg-canvas);
  overflow: hidden;
}

.take-card--selected {
  border-color: var(--color-brand);
}

.take-card__media {
  position: relative;
  aspect-ratio: 3 / 4;
  cursor: pointer;
  background: var(--color-bg-soft);
  overflow: hidden;
}

.take-card__media--zoomable {
  cursor: zoom-in;
}

.take-card__media img,
.take-card__video {
  width: 100%;
  height: 100%;
  object-fit: cover;
  display: block;
}

.take-card__badges {
  position: absolute;
  top: 0.4rem;
  left: 0.4rem;
  z-index: 2;
  display: flex;
  flex-wrap: wrap;
  gap: 0.25rem;
}

.take-card__media-ops {
  position: absolute;
  top: 0.4rem;
  right: 0.4rem;
  z-index: 3;
  display: inline-flex;
  align-items: center;
  gap: 0.25rem;
}

.take-card__media-btn {
  display: inline-grid;
  place-items: center;
  width: 1.75rem;
  height: 1.75rem;
  border: 1px solid var(--color-border-strong);
  border-radius: 999px;
  background: color-mix(in srgb, var(--color-bg-surface) 88%, transparent);
  backdrop-filter: blur(6px);
  color: var(--color-text-primary);
  cursor: pointer;
  transition:
    background-color 0.16s var(--ease-soft),
    color 0.16s var(--ease-soft),
    transform 0.16s var(--ease-soft);
}

.take-card__media-btn svg {
  width: 0.9rem;
  height: 0.9rem;
}

.take-card__media-btn:hover {
  background: var(--color-brand);
  border-color: var(--color-brand);
  color: var(--color-on-brand);
  transform: scale(1.06);
}

.take-card__body {
  display: flex;
  flex-direction: column;
  gap: 0.2rem;
  padding: 0.5rem 0.6rem;
}

.take-card__body strong {
  font-size: 0.8rem;
}

.take-card__body small,
.take-card__body p {
  font-size: 0.72rem;
  color: var(--color-text-secondary);
}

.take-card__foot {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-top: 0.25rem;
}

.viewer-progress-pill {
  display: inline-flex;
  align-items: center;
  gap: 0.55rem;
}
</style>

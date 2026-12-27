<script setup lang="ts">
/**
 * 视觉定妆独立功能页（/casting）：
 * 面向「小说转短剧视频生成」的独立视觉资产库。
 *
 * - 支持「人物定妆 / 场景定妆 / 道具定妆」三类资产按造型/时段分组管理「一组多张」参考图
 * - 维护「全剧画风圣经（Style Bible）」供分镜台统一继承，杜绝跨镜画风漂移
 * - 维护「角色音色卡（Voice Casting）」供分镜台自动测算台词语速与匹配 TTS 音色
 */
import { computed, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { Icon } from '@iconify/vue'
import {
  ElButton,
  ElImageViewer,
  ElInput,
  ElMessage,
  ElOption,
  ElPopconfirm,
  ElProgress,
  ElSegmented,
  ElSelect,
  ElTag,
  ElTooltip,
} from 'element-plus'
import { fetchWorks } from '../../api/work'
import { fetchLoreEntries, fetchLoreEntry } from '../../api/lore'
import {
  addImagesToGroup,
  createCharacterImageGroup,
  deleteCharacterImageGroup,
  deleteGroupImage,
  fetchCharacterImageGroups,
  fetchCharacterVoices,
  fetchWorkStyleBible,
  getCharacterPrimaryImageUrl,
  reorderGroupImages,
  saveCharacterVoice,
  saveWorkStyleBible,
  updateCharacterImageGroup,
  updateGroupImage,
} from '../../api/casting'
import StateBlock from '../../components/StateBlock.vue'
import ImageRefineDialog, {
  type ImageRefineApplyPayload,
  type RefineExtraReference,
} from '../../components/ImageRefineDialog.vue'
import GroupFormDialog from './components/GroupFormDialog.vue'
import AddImagesDialog from './components/AddImagesDialog.vue'
import ImageEditDialog from './components/ImageEditDialog.vue'
import ExportManifestDialog from './components/ExportManifestDialog.vue'
import StyleBibleDialog from './components/StyleBibleDialog.vue'
import VoiceProfileDialog from './components/VoiceProfileDialog.vue'
import type { WorkListItem } from '../../types/work'
import type { LoreEntry } from '../../types/lore'
import {
  ASPECT_RATIO_LABEL,
  CASTING_ASSET_KIND_LABEL,
  GROUP_STATUS_LABEL,
  RECOMMENDED_SHOT_ROLES_BY_KIND,
  SHOT_ROLE_LABEL,
  VISUAL_STYLE_LABEL,
  type CastingAssetKind,
  type CharacterImageAddItem,
  type CharacterImageGroup,
  type CharacterImageGroupSaveRequest,
  type CharacterImageItem,
  type CharacterImageUpdateRequest,
  type CharacterVoiceProfile,
  type ShotRole,
  type WorkStyleBible,
} from '../../types/casting'

const route = useRoute()
const router = useRouter()

const LAST_WORK_KEY = 'nebula-scribe:casting-work'
const queryOf = (key: string) => (typeof route.query[key] === 'string' ? route.query[key] : '')

const workId = computed(() => queryOf('workId'))
const queryCharacterId = computed(() => queryOf('characterId'))

// ----------------------------------------------------------------- 作品选择

const works = ref<WorkListItem[]>([])
const worksLoading = ref(true)
const worksFailed = ref(false)

const currentWork = computed(() => works.value.find((w) => String(w.id) === workId.value) ?? null)

const ensureWork = () => {
  if (!works.value.length) return
  if (workId.value && works.value.some((w) => String(w.id) === workId.value)) {
    try {
      localStorage.setItem(LAST_WORK_KEY, workId.value)
    } catch {
      // ignore
    }
    return
  }
  let remembered = ''
  try {
    remembered = localStorage.getItem(LAST_WORK_KEY) ?? ''
  } catch {
    // ignore
  }
  const fallback = works.value.find((w) => String(w.id) === remembered) ?? works.value[0]!
  router.replace({ query: { ...route.query, workId: String(fallback.id) } })
}

const loadWorks = async () => {
  worksLoading.value = true
  worksFailed.value = false
  try {
    const page = await fetchWorks({ pageNum: 1, pageSize: 100, sort: 'recent' })
    works.value = page.records
    ensureWork()
  } catch {
    worksFailed.value = true
  } finally {
    worksLoading.value = false
  }
}

const onPickWork = (nextId: string) => {
  if (!nextId || nextId === workId.value) return
  router.replace({ query: { workId: nextId } })
}

// ----------------------------------------------------------------- 资产类型（人物 / 场景 / 道具）与定妆数据

const assetKind = ref<CastingAssetKind>('character')
const assetKindOptions = [
  { label: '人物定妆', value: 'character' },
  { label: '场景定妆', value: 'location' },
  { label: '道具定妆', value: 'item' },
]

const allLoreEntries = ref<LoreEntry[]>([])
const groups = ref<CharacterImageGroup[]>([])
const styleBible = ref<WorkStyleBible | null>(null)
const voices = ref<CharacterVoiceProfile[]>([])

const loading = ref(false)
const loadFailed = ref(false)

const selectedAssetId = ref<string>('')
const selectedAssetDetail = ref<LoreEntry | null>(null)
const selectedGroupId = ref<string>('')

const assetKeyword = ref('')
const readinessFilter = ref<'all' | 'ready' | 'todo'>('all')
const readinessOptions = [
  { label: '全部', value: 'all' },
  { label: '已定妆', value: 'ready' },
  { label: '待完善', value: 'todo' },
]

const roleFilter = ref<'all' | ShotRole>('all')
const roleOptions = Object.entries(SHOT_ROLE_LABEL) as Array<[ShotRole, string]>

const assetList = computed(() =>
  allLoreEntries.value.filter((item) => item.kind === assetKind.value),
)

const voiceMap = computed(
  () => new Map(voices.value.map((v) => [String(v.characterId), v])),
)

const groupsByAsset = computed(() => {
  const map = new Map<string, CharacterImageGroup[]>()
  groups.value.forEach((g) => {
    const key = String(g.characterId)
    const list = map.get(key) ?? []
    list.push(g)
    map.set(key, list)
  })
  map.forEach((list) => {
    list.sort(
      (a, b) =>
        Number(Boolean(b.isDefault)) - Number(Boolean(a.isDefault)) ||
        (b.updateTime ?? '').localeCompare(a.updateTime ?? ''),
    )
  })
  return map
})

type AssetReadiness = 'ready' | 'draft' | 'empty'

const readinessOf = (assetId: string): AssetReadiness => {
  const list = groupsByAsset.value.get(assetId) ?? []
  if (list.length === 0) return 'empty'
  const hasLockedWithImages = list.some((g) => g.status === 'locked' && g.images.length > 0)
  return hasLockedWithImages ? 'ready' : 'draft'
}

const imageCountOf = (assetId: string) =>
  (groupsByAsset.value.get(assetId) ?? []).reduce((sum, g) => sum + g.images.length, 0)

const groupCountOf = (assetId: string) => (groupsByAsset.value.get(assetId) ?? []).length

const primaryThumbOf = (assetId: string) => getCharacterPrimaryImageUrl(groups.value, assetId)

const currentKindGroups = computed(() => {
  const ids = new Set(assetList.value.map((a) => String(a.id)))
  return groups.value.filter((g) => ids.has(String(g.characterId)))
})

const readyAssetCount = computed(
  () => assetList.value.filter((a) => readinessOf(String(a.id)) === 'ready').length,
)

const totalKindImageCount = computed(() =>
  currentKindGroups.value.reduce((sum, g) => sum + g.images.length, 0),
)

const readinessPercent = computed(() => {
  if (!assetList.value.length) return 0
  return Math.round((readyAssetCount.value / assetList.value.length) * 100)
})

const filteredAssets = computed(() => {
  const q = assetKeyword.value.trim().toLowerCase()
  return assetList.value.filter((item) => {
    const id = String(item.id)
    const state = readinessOf(id)
    if (readinessFilter.value === 'ready' && state !== 'ready') return false
    if (readinessFilter.value === 'todo' && state === 'ready') return false
    if (!q) return true
    const hay = [item.name, item.summary ?? '', ...(item.aliases ?? []), ...(item.tags ?? [])]
      .join(' ')
      .toLowerCase()
    return hay.includes(q)
  })
})

const selectedAsset = computed(
  () => assetList.value.find((c) => String(c.id) === selectedAssetId.value) ?? null,
)

const selectedAssetVoice = computed(() =>
  assetKind.value === 'character' && selectedAssetId.value
    ? voiceMap.value.get(selectedAssetId.value) ?? null
    : null,
)

const selectedAssetGroups = computed(
  () => groupsByAsset.value.get(selectedAssetId.value) ?? [],
)

const activeGroup = computed(
  () => selectedAssetGroups.value.find((g) => g.id === selectedGroupId.value) ?? null,
)

const visibleImages = computed(() => {
  if (!activeGroup.value) return []
  if (roleFilter.value === 'all') return activeGroup.value.images
  return activeGroup.value.images.filter((img) => img.role === roleFilter.value)
})

const recommendedRoles = computed(() => RECOMMENDED_SHOT_ROLES_BY_KIND[assetKind.value])

const activeGroupRoles = computed(() => {
  const set = new Set<ShotRole>()
  activeGroup.value?.images.forEach((img) => set.add(img.role))
  return set
})

const syncActiveGroup = (preferredGroupId?: string) => {
  const list = selectedAssetGroups.value
  if (!list.length) {
    selectedGroupId.value = ''
    return
  }
  if (preferredGroupId && list.some((g) => g.id === preferredGroupId)) {
    selectedGroupId.value = preferredGroupId
    return
  }
  if (selectedGroupId.value && list.some((g) => g.id === selectedGroupId.value)) {
    return
  }
  selectedGroupId.value = list[0]!.id
}

const selectAsset = (assetId: string) => {
  if (!assetId) return
  selectedAssetId.value = assetId
  roleFilter.value = 'all'
  syncActiveGroup()
  if (queryCharacterId.value !== assetId) {
    router.replace({ query: { workId: workId.value, characterId: assetId } })
  }
}

watch(assetKind, () => {
  roleFilter.value = 'all'
  const first = assetList.value[0]
  selectedAssetId.value = first ? String(first.id) : ''
  selectedGroupId.value = ''
  syncActiveGroup()
})

const loadBundle = async () => {
  const id = workId.value
  if (!id) return
  loading.value = true
  loadFailed.value = false
  try {
    const [lore, allGroups, bible, voiceList] = await Promise.all([
      fetchLoreEntries(id),
      fetchCharacterImageGroups(id),
      fetchWorkStyleBible(id),
      fetchCharacterVoices(id),
    ])
    if (workId.value !== id) return
    allLoreEntries.value = lore
    groups.value = allGroups
    styleBible.value = bible
    voices.value = voiceList

    // 若 URL 指定了 characterId，自动切到该条目对应的资产类型
    const targetFromQuery = queryCharacterId.value
      ? lore.find((item) => String(item.id) === queryCharacterId.value)
      : null
    if (
      targetFromQuery &&
      (targetFromQuery.kind === 'character' ||
        targetFromQuery.kind === 'location' ||
        targetFromQuery.kind === 'item')
    ) {
      assetKind.value = targetFromQuery.kind
    }

    const candidates = lore.filter((item) => item.kind === assetKind.value)
    selectedAssetId.value =
      targetFromQuery && candidates.some((c) => String(c.id) === String(targetFromQuery.id))
        ? String(targetFromQuery.id)
        : candidates[0]
          ? String(candidates[0].id)
          : ''
    selectedGroupId.value = ''
    syncActiveGroup()
  } catch {
    if (workId.value === id) loadFailed.value = true
  } finally {
    if (workId.value === id) loading.value = false
  }
}

watch(
  selectedAssetId,
  async (id) => {
    syncActiveGroup()
    if (!id || !workId.value) {
      selectedAssetDetail.value = null
      return
    }
    try {
      selectedAssetDetail.value = await fetchLoreEntry(workId.value, id)
    } catch {
      selectedAssetDetail.value = selectedAsset.value
    }
  },
  { immediate: true },
)

watch(queryCharacterId, (id) => {
  if (!id || id === selectedAssetId.value) return
  const found = allLoreEntries.value.find((item) => String(item.id) === id)
  if (
    found &&
    (found.kind === 'character' || found.kind === 'location' || found.kind === 'item')
  ) {
    assetKind.value = found.kind
    selectedAssetId.value = id
    syncActiveGroup()
  }
})

watch(
  workId,
  () => {
    ensureWork()
    void loadBundle()
  },
  { immediate: true },
)

void loadWorks()

// ----------------------------------------------------------------- 全剧画风圣经 & 音色卡

const bibleOpen = ref(false)
const bibleSaving = ref(false)

const submitStyleBible = async (payload: Omit<WorkStyleBible, 'workId' | 'updateTime'>) => {
  bibleSaving.value = true
  try {
    styleBible.value = await saveWorkStyleBible(workId.value, payload)
    bibleOpen.value = false
    ElMessage.success('已保存全剧画风圣经，分镜台将自动继承')
  } catch {
    ElMessage.error('保存画风圣经失败')
  } finally {
    bibleSaving.value = false
  }
}

const voiceOpen = ref(false)
const voiceSaving = ref(false)

const submitVoice = async (
  payload: Omit<CharacterVoiceProfile, 'workId' | 'characterId' | 'updateTime'>,
) => {
  if (!selectedAsset.value) return
  voiceSaving.value = true
  try {
    const saved = await saveCharacterVoice(workId.value, selectedAsset.value.id, payload)
    const idx = voices.value.findIndex((v) => String(v.characterId) === String(saved.characterId))
    if (idx === -1) voices.value.push(saved)
    else voices.value.splice(idx, 1, saved)
    voiceOpen.value = false
    ElMessage.success(`已更新「${selectedAsset.value.name}」的音色卡`)
  } catch {
    ElMessage.error('保存音色卡失败')
  } finally {
    voiceSaving.value = false
  }
}

// ----------------------------------------------------------------- 分组 CRUD

const replaceGroupInState = (updated: CharacterImageGroup) => {
  const idx = groups.value.findIndex((g) => g.id === updated.id)
  if (idx === -1) {
    groups.value.unshift(updated)
  } else {
    groups.value.splice(idx, 1, updated)
  }
  if (updated.isDefault) {
    groups.value.forEach((g) => {
      if (String(g.characterId) === String(updated.characterId) && g.id !== updated.id) {
        g.isDefault = false
      }
    })
  }
}

const groupDialogOpen = ref(false)
const groupSaving = ref(false)
const editingGroup = ref<CharacterImageGroup | null>(null)

const openCreateGroup = () => {
  if (!selectedAsset.value) {
    ElMessage.warning('请先选择一条资产')
    return
  }
  editingGroup.value = null
  groupDialogOpen.value = true
}

const openEditGroup = (group: CharacterImageGroup) => {
  editingGroup.value = group
  groupDialogOpen.value = true
}

const submitGroupForm = async (payload: CharacterImageGroupSaveRequest) => {
  groupSaving.value = true
  try {
    if (editingGroup.value) {
      const updated = await updateCharacterImageGroup(workId.value, editingGroup.value.id, payload)
      replaceGroupInState(updated)
      syncActiveGroup(updated.id)
      ElMessage.success(`已更新图集组「${updated.name}」`)
    } else {
      const created = await createCharacterImageGroup(workId.value, payload)
      replaceGroupInState(created)
      syncActiveGroup(created.id)
      ElMessage.success(`已创建图集组「${created.name}」，现在可以批量添加参考图`)
    }
    groupDialogOpen.value = false
  } catch (err) {
    ElMessage.error(err instanceof Error ? err.message : '保存图集组失败')
  } finally {
    groupSaving.value = false
  }
}

const toggleGroupStatus = async (group: CharacterImageGroup) => {
  const nextStatus = group.status === 'locked' ? 'draft' : 'locked'
  if (nextStatus === 'locked' && group.images.length === 0) {
    ElMessage.warning('请先至少上传一张参考图，再标记为「已定妆」')
    return
  }
  try {
    const updated = await updateCharacterImageGroup(workId.value, group.id, { status: nextStatus })
    replaceGroupInState(updated)
    ElMessage.success(nextStatus === 'locked' ? '已锁定为「已定妆 · 可出片」' : '已切换为草稿状态')
  } catch {
    ElMessage.error('切换状态失败')
  }
}

const setDefaultGroup = async (group: CharacterImageGroup) => {
  if (group.isDefault) return
  try {
    const updated = await updateCharacterImageGroup(workId.value, group.id, { isDefault: true })
    replaceGroupInState(updated)
    ElMessage.success(`已将「${updated.name}」设为默认出片组`)
  } catch {
    ElMessage.error('设置默认组失败')
  }
}

const removeGroup = async (group: CharacterImageGroup) => {
  try {
    await deleteCharacterImageGroup(workId.value, group.id)
    groups.value = groups.value.filter((g) => g.id !== group.id)
    if (group.isDefault) {
      const next = groups.value.find((g) => String(g.characterId) === String(group.characterId))
      if (next) next.isDefault = true
    }
    selectedGroupId.value = ''
    syncActiveGroup()
    ElMessage.success(`已删除图集组「${group.name}」`)
  } catch {
    ElMessage.error('删除图集组失败')
  }
}

// ----------------------------------------------------------------- 组内多图操作

const addImagesOpen = ref(false)
const addingImages = ref(false)

const openAddImages = () => {
  if (!activeGroup.value) return
  addImagesOpen.value = true
}

const submitAddImages = async (items: CharacterImageAddItem[]) => {
  if (!activeGroup.value) return
  addingImages.value = true
  try {
    const updated = await addImagesToGroup(workId.value, activeGroup.value.id, items)
    replaceGroupInState(updated)
    addImagesOpen.value = false
    ElMessage.success(`已向「${updated.name}」添加 ${items.length} 张参考图`)
  } catch (err) {
    ElMessage.error(err instanceof Error ? err.message : '添加图片失败')
  } finally {
    addingImages.value = false
  }
}

const onInlineRoleChange = async (image: CharacterImageItem, role: ShotRole) => {
  if (!activeGroup.value || image.role === role) return
  try {
    const updated = await updateGroupImage(workId.value, activeGroup.value.id, image.id, { role })
    replaceGroupInState(updated)
  } catch {
    ElMessage.error('更新视角标签失败')
  }
}

const setPrimaryImage = async (image: CharacterImageItem) => {
  if (!activeGroup.value || image.isPrimary) return
  try {
    const updated = await updateGroupImage(workId.value, activeGroup.value.id, image.id, {
      isPrimary: true,
    })
    replaceGroupInState(updated)
    ElMessage.success('已设为本组主参考图')
  } catch {
    ElMessage.error('设置主参考图失败')
  }
}

const moveImage = async (image: CharacterImageItem, offset: -1 | 1) => {
  if (!activeGroup.value) return
  const list = activeGroup.value.images.slice()
  const idx = list.findIndex((item) => item.id === image.id)
  const targetIdx = idx + offset
  if (idx < 0 || targetIdx < 0 || targetIdx >= list.length) return
  const [moved] = list.splice(idx, 1)
  list.splice(targetIdx, 0, moved!)
  try {
    const updated = await reorderGroupImages(
      workId.value,
      activeGroup.value.id,
      list.map((item) => item.id),
    )
    replaceGroupInState(updated)
  } catch {
    ElMessage.error('调整顺序失败')
  }
}

const removeImage = async (image: CharacterImageItem) => {
  if (!activeGroup.value) return
  try {
    const updated = await deleteGroupImage(workId.value, activeGroup.value.id, image.id)
    replaceGroupInState(updated)
    ElMessage.success('已移除参考图')
  } catch {
    ElMessage.error('移除参考图失败')
  }
}

const editImageOpen = ref(false)
const editImageSaving = ref(false)
const editingImage = ref<CharacterImageItem | null>(null)

// ----------------------------------------------------------------- 基于单张定妆图「以图改图 / 重绘」

const refineImageOpen = ref(false)
const refiningImage = ref<CharacterImageItem | null>(null)

const castingRefineBasePrompt = computed(() => {
  const parts: string[] = []
  if (styleBible.value?.stylePrompt?.trim()) parts.push(styleBible.value.stylePrompt.trim())
  if (activeGroup.value?.visualPrompt?.trim()) parts.push(activeGroup.value.visualPrompt.trim())
  else if (activeGroup.value?.description?.trim()) parts.push(activeGroup.value.description.trim())
  return parts.join('\n')
})

const castingRefineNegativePrompt = computed(() =>
  [styleBible.value?.negativePrompt?.trim(), activeGroup.value?.negativePrompt?.trim()]
    .filter(Boolean)
    .join('，'),
)

const castingRefineExtraRefs = computed<RefineExtraReference[]>(() => {
  const group = activeGroup.value
  const srcId = refiningImage.value?.id
  if (!group) return []
  return group.images
    .filter((img) => img.id !== srcId && Boolean(img.url))
    .slice(0, 3)
    .map((img) => ({
      url: img.url,
      label: img.label || SHOT_ROLE_LABEL[img.role],
    }))
})

const openRefineImage = (image: CharacterImageItem) => {
  refiningImage.value = image
  refineImageOpen.value = true
}

const onApplyCastingRefine = async (payload: ImageRefineApplyPayload) => {
  const group = activeGroup.value
  const target = refiningImage.value
  if (!group || !target) return
  try {
    const baseLabel = target.label || SHOT_ROLE_LABEL[target.role]
    const item: CharacterImageAddItem = {
      url: payload.result.url,
      role: target.role,
      label: payload.mode === 'replace' ? baseLabel : `${baseLabel} · 精修`,
      note: payload.instruction.slice(0, 140),
      isPrimary: payload.mode === 'replace' ? Boolean(target.isPrimary) : false,
      width: payload.result.width ?? undefined,
      height: payload.result.height ?? undefined,
    }
    let updated = await addImagesToGroup(workId.value, group.id, [item])
    if (payload.mode === 'replace') {
      updated = await deleteGroupImage(workId.value, group.id, target.id)
      ElMessage.success(`已使用精修图替换「${baseLabel}」`)
    } else {
      ElMessage.success(`已将精修图新增到「${group.name}」`)
    }
    replaceGroupInState(updated)
  } catch (err) {
    ElMessage.error(err instanceof Error ? err.message : '保存精修图失败')
  }
}

const openEditImage = (image: CharacterImageItem) => {
  editingImage.value = image
  editImageOpen.value = true
}

const submitEditImage = async (payload: CharacterImageUpdateRequest) => {
  if (!activeGroup.value || !editingImage.value) return
  editImageSaving.value = true
  try {
    const updated = await updateGroupImage(
      workId.value,
      activeGroup.value.id,
      editingImage.value.id,
      payload,
    )
    replaceGroupInState(updated)
    editImageOpen.value = false
    ElMessage.success('已更新参考图信息')
  } catch {
    ElMessage.error('更新参考图失败')
  } finally {
    editImageSaving.value = false
  }
}

// ----------------------------------------------------------------- 大图预览 / 提示词复制 / 导出

const viewerOpen = ref(false)
const viewerIndex = ref(0)
const viewerUrls = computed(() => visibleImages.value.map((img) => img.url))

const openViewer = (index: number) => {
  viewerIndex.value = index
  viewerOpen.value = true
}

const copyGroupPrompt = async (group: CharacterImageGroup) => {
  const parts: string[] = []
  if (styleBible.value?.stylePrompt) parts.push(styleBible.value.stylePrompt)
  if (group.visualPrompt) parts.push(group.visualPrompt)
  if (group.negativePrompt) parts.push(`--no ${group.negativePrompt}`)
  if (!parts.length) {
    ElMessage.warning('当前图集组还未填写提示词，请先点击「编辑组设定」补充')
    return
  }
  try {
    await navigator.clipboard.writeText(parts.join('\n'))
    ElMessage.success('已复制完整提示词（含全剧画风圣经词缀）')
  } catch {
    ElMessage.error('复制失败')
  }
}

const exportOpen = ref(false)
const exportScope = ref<'work' | 'asset'>('work')

const exportEntries = computed(() =>
  exportScope.value === 'asset' && selectedAsset.value
    ? [selectedAsset.value]
    : allLoreEntries.value.filter(
        (e) => e.kind === 'character' || e.kind === 'location' || e.kind === 'item',
      ),
)

const exportGroups = computed(() =>
  exportScope.value === 'asset' ? selectedAssetGroups.value : groups.value,
)

const exportScopeLabel = computed(() =>
  exportScope.value === 'asset'
    ? selectedAsset.value?.name ?? '当前资产'
    : currentWork.value?.title ?? '全书',
)

const openExport = (scope: 'work' | 'asset') => {
  exportScope.value = scope
  exportOpen.value = true
}
</script>

<template>
  <div class="page">
    <header class="head">
      <div>
        <h1 class="page-title">视觉定妆</h1>
        <p class="page-subtitle">
          面向短剧视频生成的人物、场景与道具多图资产库，统一画风圣经与角色音色。
        </p>
      </div>
      <div v-if="works.length" class="head__actions">
        <ElSelect
          :model-value="workId"
          class="work-picker"
          filterable
          placeholder="选择作品"
          aria-label="当前作品"
          @update:model-value="(val) => onPickWork(String(val))"
        >
          <template #prefix>
            <Icon icon="lucide:book-open" class="picker-icon" />
          </template>
          <ElOption v-for="item in works" :key="item.id" :label="item.title" :value="String(item.id)" />
        </ElSelect>

        <ElButton @click="bibleOpen = true">
          <Icon icon="lucide:palette" class="btn-icon" />
          画风圣经
        </ElButton>
        <ElButton :disabled="groups.length === 0" @click="openExport('work')">
          <Icon icon="lucide:package-check" class="btn-icon" />
          导出参考包
        </ElButton>
        <ElButton type="primary" :disabled="!selectedAsset" @click="openCreateGroup">
          <Icon icon="lucide:folder-plus" class="btn-icon" />
          新建图集组
        </ElButton>
      </div>
    </header>

    <StateBlock v-if="worksLoading" state="loading" />
    <StateBlock
      v-else-if="worksFailed"
      state="error"
      description="加载作品列表失败。"
      action-label="重试"
      @action="loadWorks"
    />
    <StateBlock
      v-else-if="works.length === 0"
      state="empty"
      title="还没有作品"
      description="先创建一部作品并录入人物与设定，再在这里管理短剧视觉定妆。"
      action-label="前往我的作品"
      @action="router.push('/works')"
    />

    <template v-else>
      <!-- 顶部：资产分类切换 + 出片进度 + 画风圣经摘要 -->
      <section class="summary-bar surface" aria-label="定妆分类与进度概览">
        <div class="summary-bar__left">
          <ElSegmented v-model="assetKind" :options="assetKindOptions" />
          <div class="metric">
            <span class="metric__label">{{ CASTING_ASSET_KIND_LABEL[assetKind] }}就绪</span>
            <strong class="metric__val">{{ readyAssetCount }} / {{ assetList.length }}</strong>
          </div>
          <div class="metric-progress">
            <ElProgress :percentage="readinessPercent" :stroke-width="7" :show-text="false" />
          </div>
          <span class="summary-bar__stat">
            {{ currentKindGroups.length }} 组 · {{ totalKindImageCount }} 张图
          </span>
        </div>

        <div class="summary-bar__right">
          <ElTag v-if="styleBible" size="small" type="info" effect="plain">
            {{ VISUAL_STYLE_LABEL[styleBible.style] }} · {{ styleBible.aspectRatio }}
          </ElTag>
          <ElSegmented v-model="readinessFilter" :options="readinessOptions" size="small" />
        </div>
      </section>

      <StateBlock v-if="loading" state="loading" />
      <StateBlock
        v-else-if="loadFailed"
        state="error"
        description="加载定妆数据失败。"
        action-label="重试"
        @action="loadBundle"
      />
      <StateBlock
        v-else-if="assetList.length === 0"
        state="empty"
        :title="`本作品还没有${assetKind === 'character' ? '人物' : assetKind === 'location' ? '场景地点' : '关键道具'}`"
        description="先在设定库录入对应条目，即可回来建立多图定妆参考组。"
        action-label="去设定库新建"
        @action="router.push({ name: 'lore', query: { workId } })"
      />

      <!-- 主工作区：左侧资产花名册 + 右侧定妆工作台 -->
      <div v-else class="studio">
        <aside class="roster surface" aria-label="资产列表">
          <div class="roster__head">
            <ElInput
              v-model="assetKeyword"
              size="small"
              clearable
              placeholder="搜名称、别名、标签…"
            >
              <template #prefix>
                <Icon icon="lucide:search" class="picker-icon" />
              </template>
            </ElInput>
          </div>

          <p v-if="filteredAssets.length === 0" class="roster__empty">
            没有符合条件的条目。
          </p>

          <ul v-else class="roster__list">
            <li
              v-for="item in filteredAssets"
              :key="item.id"
              :class="['roster-item', { 'roster-item--active': String(item.id) === selectedAssetId }]"
            >
              <button
                type="button"
                class="roster-item__btn"
                @click="selectAsset(String(item.id))"
              >
                <img
                  v-if="primaryThumbOf(String(item.id))"
                  :src="primaryThumbOf(String(item.id))!"
                  :alt="item.name"
                  class="roster-item__thumb"
                />
                <span v-else class="roster-item__avatar">{{ item.name.slice(0, 1) }}</span>

                <div class="roster-item__info">
                  <div class="roster-item__top">
                    <strong>{{ item.name }}</strong>
                    <ElTag
                      size="small"
                      effect="plain"
                      :type="
                        readinessOf(String(item.id)) === 'ready'
                          ? 'success'
                          : readinessOf(String(item.id)) === 'draft'
                            ? 'warning'
                            : 'info'
                      "
                    >
                      {{
                        readinessOf(String(item.id)) === 'ready'
                          ? '已定妆'
                          : readinessOf(String(item.id)) === 'draft'
                            ? '草稿'
                            : '未建图'
                      }}
                    </ElTag>
                  </div>
                  <small class="roster-item__meta">
                    {{ groupCountOf(String(item.id)) }} 组 · {{ imageCountOf(String(item.id)) }} 张参考图
                  </small>
                </div>
              </button>
            </li>
          </ul>

          <footer class="roster__foot">
            <ElButton
              size="small"
              text
              @click="router.push({ name: 'storyboard', query: { workId } })"
            >
              <Icon icon="lucide:film" class="btn-icon" />
              去分镜台引用定妆
            </ElButton>
          </footer>
        </aside>

        <!-- 右侧：选中资产的定妆图集组与多图墙 -->
        <section class="workbench" aria-label="定妆工作台">
          <template v-if="selectedAsset">
            <header class="char-banner surface">
              <div class="char-banner__main">
                <img
                  v-if="primaryThumbOf(String(selectedAsset.id))"
                  :src="primaryThumbOf(String(selectedAsset.id))!"
                  :alt="selectedAsset.name"
                  class="char-banner__thumb"
                />
                <span v-else class="char-banner__avatar">{{ selectedAsset.name.slice(0, 1) }}</span>
                <div class="char-banner__meta">
                  <div class="char-banner__title-row">
                    <h2>{{ selectedAsset.name }}</h2>
                    <span v-if="(selectedAsset.aliases ?? []).length" class="char-banner__aliases">
                      {{ selectedAsset.aliases?.join(' · ') }}
                    </span>
                  </div>
                  <p class="char-banner__summary">
                    {{ selectedAsset.summary || '暂无简介，可在设定库补充外观或材质细节。' }}
                  </p>
                </div>
              </div>

              <div class="char-banner__actions">
                <ElButton
                  size="small"
                  text
                  @click="router.push({ name: 'lore', query: { workId, entry: String(selectedAsset.id) } })"
                >
                  查看设定
                </ElButton>
                <ElButton
                  size="small"
                  :disabled="selectedAssetGroups.length === 0"
                  @click="openExport('asset')"
                >
                  <Icon icon="lucide:file-json" class="btn-icon" />
                  导出该项
                </ElButton>
                <ElButton size="small" type="primary" @click="openCreateGroup">
                  <Icon icon="lucide:plus" class="btn-icon" />
                  新建图集组
                </ElButton>
              </div>
            </header>

            <!-- 角色专属：音色卡（Voice Casting） -->
            <section
              v-if="assetKind === 'character'"
              class="voice-strip surface"
              aria-label="角色音色卡"
            >
              <div class="voice-strip__main">
                <Icon icon="lucide:mic" class="voice-strip__icon" />
                <template v-if="selectedAssetVoice">
                  <div class="voice-strip__text">
                    <strong>音色卡：</strong>
                    <span>{{ selectedAssetVoice.voiceTone }}</span>
                    <ElTag size="small" type="info" effect="plain">
                      语速 {{ selectedAssetVoice.speakingRate }} 字/秒
                    </ElTag>
                    <ElTag v-if="selectedAssetVoice.ttsVoiceId" size="small" effect="plain">
                      {{ selectedAssetVoice.ttsVoiceId }}
                    </ElTag>
                  </div>
                </template>
                <span v-else class="voice-strip__empty">
                  尚未配置角色音色卡（配置后，分镜台将按该角色语速自动校验台词是否超过镜头时长）。
                </span>
              </div>
              <ElButton size="small" plain @click="voiceOpen = true">
                {{ selectedAssetVoice ? '编辑音色' : '配置音色卡' }}
              </ElButton>
            </section>

            <div v-if="selectedAssetGroups.length === 0" class="surface empty-casting">
              <StateBlock
                state="empty"
                :title="`「${selectedAsset.name}」还没有定妆图集`"
                description="短剧视频生成需要多视角参考图来保持脸部、服饰、场景结构与道具细节一致。先新建一个图集组，再批量上传参考图。"
                action-label="新建第一个图集组"
                @action="openCreateGroup"
              />
            </div>

            <template v-else>
              <div class="group-tabs" role="tablist" aria-label="视觉定妆图集组">
                <button
                  v-for="group in selectedAssetGroups"
                  :key="group.id"
                  type="button"
                  role="tab"
                  :aria-selected="group.id === selectedGroupId"
                  :class="['group-tab', { 'group-tab--active': group.id === selectedGroupId }]"
                  @click="
                    selectedGroupId = group.id;
                    roleFilter = 'all'
                  "
                >
                  <span class="group-tab__title">
                    <Icon
                      :icon="group.status === 'locked' ? 'lucide:check-circle-2' : 'lucide:clock-4'"
                      :class="['group-tab__status-ic', group.status === 'locked' ? 'is-locked' : 'is-draft']"
                    />
                    {{ group.name }}
                  </span>
                  <span class="group-tab__meta">
                    <span v-if="group.isDefault" class="group-tab__default">默认</span>
                    {{ group.images.length }} 张 · {{ group.aspectRatio }}
                  </span>
                </button>

                <button type="button" class="group-tab group-tab--add" @click="openCreateGroup">
                  <Icon icon="lucide:plus" />
                  新增图集组
                </button>
              </div>

              <div v-if="activeGroup" class="group-panel surface">
                <header class="group-head">
                  <div class="group-head__info">
                    <div class="group-head__title-row">
                      <h3>{{ activeGroup.name }}</h3>
                      <ElTag
                        size="small"
                        :type="activeGroup.status === 'locked' ? 'success' : 'warning'"
                        effect="plain"
                      >
                        {{ GROUP_STATUS_LABEL[activeGroup.status] }}
                      </ElTag>
                      <ElTag v-if="activeGroup.isDefault" size="small" type="primary" effect="plain">
                        默认出片组
                      </ElTag>
                    </div>
                    <p v-if="activeGroup.description" class="group-head__desc">
                      {{ activeGroup.description }}
                    </p>
                    <div class="group-head__specs">
                      <ElTag size="small" type="info" effect="plain">
                        {{ VISUAL_STYLE_LABEL[activeGroup.style] }}
                      </ElTag>
                      <ElTag size="small" type="info" effect="plain">
                        {{ ASPECT_RATIO_LABEL[activeGroup.aspectRatio] }}
                      </ElTag>
                      <ElTag v-if="activeGroup.episodeScope" size="small" type="info" effect="plain">
                        {{ activeGroup.episodeScope }}
                      </ElTag>
                    </div>
                  </div>

                  <div class="group-head__actions">
                    <ElButton size="small" type="primary" @click="openAddImages">
                      <Icon icon="lucide:image-plus" class="btn-icon" />
                      批量添加图片
                    </ElButton>
                    <ElButton size="small" @click="toggleGroupStatus(activeGroup)">
                      <Icon
                        :icon="activeGroup.status === 'locked' ? 'lucide:unlock' : 'lucide:lock'"
                        class="btn-icon"
                      />
                      {{ activeGroup.status === 'locked' ? '取消锁定' : '锁定定妆' }}
                    </ElButton>
                    <ElButton v-if="!activeGroup.isDefault" size="small" @click="setDefaultGroup(activeGroup)">
                      设为默认
                    </ElButton>
                    <ElButton size="small" @click="openEditGroup(activeGroup)">
                      编辑组设定
                    </ElButton>
                    <ElPopconfirm
                      :title="`确定删除图集组「${activeGroup.name}」及组内 ${activeGroup.images.length} 张图片？`"
                      confirm-button-text="删除"
                      cancel-button-text="取消"
                      confirm-button-type="danger"
                      width="240"
                      @confirm="removeGroup(activeGroup)"
                    >
                      <template #reference>
                        <ElButton size="small" type="danger" plain>删除组</ElButton>
                      </template>
                    </ElPopconfirm>
                  </div>
                </header>

                <!-- 视角覆盖度 + 筛选工具条 -->
                <div class="wall-bar">
                  <div class="coverage" aria-label="推荐视角覆盖">
                    <span class="coverage__label">出片视角覆盖：</span>
                    <span
                      v-for="role in recommendedRoles"
                      :key="role"
                      :class="['coverage__pill', { 'coverage__pill--ok': activeGroupRoles.has(role) }]"
                    >
                      <Icon :icon="activeGroupRoles.has(role) ? 'lucide:check' : 'lucide:circle-dashed'" />
                      {{ SHOT_ROLE_LABEL[role] }}
                    </span>
                  </div>

                  <div class="wall-bar__right">
                    <ElSelect v-model="roleFilter" size="small" style="width: 8.5rem">
                      <ElOption label="全部视角" value="all" />
                      <ElOption v-for="[val, label] in roleOptions" :key="val" :label="label" :value="val" />
                    </ElSelect>
                  </div>
                </div>

                <!-- 组内多张参考图网格 -->
                <div v-if="activeGroup.images.length === 0" class="empty-images">
                  <Icon icon="lucide:images" class="empty-images__icon" />
                  <h4>本图集组还没有参考图</h4>
                  <p>支持一次选择或拖拽多张图片，统一锁定视觉结构与细节。</p>
                  <ElButton type="primary" @click="openAddImages">
                    <Icon icon="lucide:upload" class="btn-icon" />
                    批量上传参考图
                  </ElButton>
                </div>

                <div v-else-if="visibleImages.length === 0" class="empty-images">
                  <p>当前视角筛选下暂无图片。</p>
                  <ElButton size="small" @click="roleFilter = 'all'">查看本组全部图片</ElButton>
                </div>

                <div v-else class="image-grid">
                  <article
                    v-for="(img, index) in visibleImages"
                    :key="img.id"
                    :class="['img-card', { 'img-card--primary': img.isPrimary }]"
                  >
                    <div class="img-card__media" @click="openViewer(index)">
                      <img :src="img.url" :alt="img.label || SHOT_ROLE_LABEL[img.role]" loading="lazy" />
                      <div class="img-card__badges">
                        <ElTag v-if="img.isPrimary" size="small" type="primary" effect="dark">
                          主参考图
                        </ElTag>
                        <ElTag size="small" effect="plain">
                          #{{ index + 1 }}
                        </ElTag>
                      </div>
                      <span class="img-card__zoom" title="放大预览">
                        <Icon icon="lucide:maximize-2" />
                      </span>
                    </div>

                    <div class="img-card__body">
                      <div class="img-card__title-row">
                        <strong class="img-card__title" :title="img.label || SHOT_ROLE_LABEL[img.role]">
                          {{ img.label || SHOT_ROLE_LABEL[img.role] }}
                        </strong>
                      </div>

                      <ElSelect
                        :model-value="img.role"
                        size="small"
                        class="img-card__role"
                        aria-label="参考视角"
                        @update:model-value="(val) => onInlineRoleChange(img, val as ShotRole)"
                      >
                        <ElOption v-for="[val, label] in roleOptions" :key="val" :label="label" :value="val" />
                      </ElSelect>

                      <p v-if="img.note" class="img-card__note" :title="img.note">
                        {{ img.note }}
                      </p>

                      <footer class="img-card__actions">
                        <ElTooltip content="设为本组主参考图" placement="top">
                          <ElButton
                            class="img-action-btn"
                            size="small"
                            text
                            :type="img.isPrimary ? 'primary' : undefined"
                            :disabled="img.isPrimary"
                            @click="setPrimaryImage(img)"
                          >
                            <Icon icon="lucide:star" />
                          </ElButton>
                        </ElTooltip>

                        <ElTooltip content="前移" placement="top">
                          <ElButton
                            class="img-action-btn"
                            size="small"
                            text
                            :disabled="roleFilter !== 'all' || index === 0"
                            @click="moveImage(img, -1)"
                          >
                            <Icon icon="lucide:arrow-left" />
                          </ElButton>
                        </ElTooltip>

                        <ElTooltip content="后移" placement="top">
                          <ElButton
                            class="img-action-btn"
                            size="small"
                            text
                            :disabled="roleFilter !== 'all' || index === visibleImages.length - 1"
                            @click="moveImage(img, 1)"
                          >
                            <Icon icon="lucide:arrow-right" />
                          </ElButton>
                        </ElTooltip>

                        <ElTooltip content="基于此图精修 / 重新生成" placement="top">
                          <ElButton
                            class="img-action-btn"
                            size="small"
                            text
                            type="primary"
                            @click="openRefineImage(img)"
                          >
                            <Icon icon="lucide:wand-sparkles" />
                          </ElButton>
                        </ElTooltip>

                        <ElTooltip content="编辑说明与视角" placement="top">
                          <ElButton class="img-action-btn" size="small" text @click="openEditImage(img)">
                            <Icon icon="lucide:pencil" />
                          </ElButton>
                        </ElTooltip>

                        <ElPopconfirm
                          title="移除这张参考图？"
                          confirm-button-text="移除"
                          cancel-button-text="取消"
                          confirm-button-type="danger"
                          @confirm="removeImage(img)"
                        >
                          <template #reference>
                            <ElButton class="img-action-btn" size="small" text type="danger" title="移除">
                              <Icon icon="lucide:trash-2" />
                            </ElButton>
                          </template>
                        </ElPopconfirm>
                      </footer>
                    </div>
                  </article>

                  <button
                    v-if="roleFilter === 'all'"
                    type="button"
                    class="add-tile"
                    @click="openAddImages"
                  >
                    <Icon icon="lucide:image-plus" class="add-tile__icon" />
                    <strong>继续添加参考图</strong>
                    <span>支持 AI 生图、多选上传或贴入链接</span>
                  </button>
                </div>

                <!-- 一致性生视频提示词卡片 -->
                <section class="prompt-box" aria-label="生视频一致性提示词">
                  <div class="prompt-box__head">
                    <span class="prompt-box__label">
                      <Icon icon="lucide:clapperboard" />
                      短剧生视频一致性提示词
                    </span>
                    <div class="prompt-box__ops">
                      <ElButton size="small" link type="primary" @click="copyGroupPrompt(activeGroup)">
                        <Icon icon="lucide:copy" class="btn-icon" />
                        复制完整提示词
                      </ElButton>
                      <ElButton size="small" link @click="openEditGroup(activeGroup)">修改</ElButton>
                    </div>
                  </div>
                  <p v-if="activeGroup.visualPrompt" class="prompt-box__text">
                    {{ activeGroup.visualPrompt }}
                  </p>
                  <p v-else class="prompt-box__empty">
                    尚未填写提示词，点「修改」可一键从设定档案提取描述。
                  </p>
                  <p v-if="activeGroup.negativePrompt" class="prompt-box__neg">
                    <span>负向排除：</span>{{ activeGroup.negativePrompt }}
                  </p>
                </section>
              </div>
            </template>
          </template>
        </section>
      </div>
    </template>

    <ElImageViewer
      v-if="viewerOpen"
      :url-list="viewerUrls"
      :initial-index="viewerIndex"
      teleported
      @close="viewerOpen = false"
    />

    <ImageRefineDialog
      v-model:open="refineImageOpen"
      :title="`精修定妆图 · ${refiningImage?.label || (refiningImage ? SHOT_ROLE_LABEL[refiningImage.role] : '')}`"
      :source-image-url="refiningImage?.url ?? ''"
      :source-label="refiningImage?.label || (refiningImage ? SHOT_ROLE_LABEL[refiningImage.role] : '当前参考图')"
      :base-prompt="castingRefineBasePrompt"
      :negative-prompt="castingRefineNegativePrompt"
      :aspect-ratio="activeGroup?.aspectRatio || styleBible?.aspectRatio || '9:16'"
      :extra-references="castingRefineExtraRefs"
      :prompt-code="`scribe.image.casting.${assetKind}`"
      :work-id="workId"
      allow-replace
      apply-as-new-label="新增为同组参考图"
      apply-replace-label="直接替换当前原图"
      @apply="onApplyCastingRefine"
    />

    <GroupFormDialog
      v-model:open="groupDialogOpen"
      :saving="groupSaving"
      :character="selectedAsset"
      :character-detail="selectedAssetDetail"
      :editing-group="editingGroup"
      @submit="submitGroupForm"
    />

    <AddImagesDialog
      v-model:open="addImagesOpen"
      :saving="addingImages"
      :group-name="activeGroup?.name ?? ''"
      :asset-name="selectedAsset?.name ?? ''"
      :group="activeGroup"
      :style-bible="styleBible"
      @submit="submitAddImages"
    />

    <ImageEditDialog
      v-model:open="editImageOpen"
      :saving="editImageSaving"
      :image="editingImage"
      @submit="submitEditImage"
    />

    <ExportManifestDialog
      v-model:open="exportOpen"
      :work-title="currentWork?.title ?? ''"
      :scope-label="exportScopeLabel"
      :characters="exportEntries"
      :groups="exportGroups"
    />

    <StyleBibleDialog
      v-model:open="bibleOpen"
      :saving="bibleSaving"
      :bible="styleBible"
      @submit="submitStyleBible"
    />

    <VoiceProfileDialog
      v-model:open="voiceOpen"
      :saving="voiceSaving"
      :character-name="selectedAsset?.name ?? ''"
      :voice="selectedAssetVoice"
      @submit="submitVoice"
    />
  </div>
</template>

<style scoped lang="scss">
.head {
  display: flex;
  flex-wrap: wrap;
  align-items: flex-end;
  justify-content: space-between;
  gap: 1rem;
  margin-bottom: 1.2rem;
}

.head__actions {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 0.5rem;
}

.work-picker {
  width: 12.5rem;
}

.picker-icon {
  width: 0.9rem;
  height: 0.9rem;
  color: var(--color-text-secondary);
}

.btn-icon {
  width: 0.92rem;
  height: 0.92rem;
  margin-right: 0.3rem;
}

.summary-bar {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 0.75rem 1.15rem;
  padding: 0.75rem 1rem;
  margin-bottom: 1.15rem;
}

.summary-bar__left,
.summary-bar__right {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 0.75rem;
}

.metric {
  display: inline-flex;
  align-items: baseline;
  gap: 0.4rem;
}

.metric__label {
  font-size: 0.8rem;
  color: var(--color-text-secondary);
}

.metric__val {
  font-size: 0.96rem;
  font-weight: 700;
  color: var(--color-text-primary);
  font-variant-numeric: tabular-nums;
}

.metric-progress {
  width: 7rem;
}

.summary-bar__stat {
  font-size: 0.8rem;
  color: var(--color-text-secondary);
  font-variant-numeric: tabular-nums;
}

.studio {
  display: grid;
  grid-template-columns: 17.5rem minmax(0, 1fr);
  gap: 1.15rem;
  align-items: start;
}

.roster {
  display: flex;
  flex-direction: column;
  padding: 0.85rem;
  position: sticky;
  top: 1rem;
  max-height: calc(100dvh - 10rem);
}

.roster__head {
  margin-bottom: 0.65rem;
}

.roster__empty {
  padding: 1.5rem 0.5rem;
  text-align: center;
  font-size: 0.82rem;
  color: var(--color-text-secondary);
}

.roster__list {
  flex: 1;
  min-height: 0;
  overflow-y: auto;
  display: flex;
  flex-direction: column;
  gap: 0.3rem;
  margin: 0;
  padding: 0;
  list-style: none;
}

.roster-item__btn {
  display: flex;
  align-items: center;
  gap: 0.65rem;
  width: 100%;
  padding: 0.55rem 0.6rem;
  border: 1px solid transparent;
  border-radius: var(--radius-md);
  background: transparent;
  text-align: left;
  cursor: pointer;
  transition:
    background-color 0.15s var(--ease-soft),
    border-color 0.15s var(--ease-soft);
}

.roster-item__btn:hover {
  background: var(--color-bg-soft);
}

.roster-item--active .roster-item__btn {
  background: var(--color-brand-soft);
  border-color: color-mix(in srgb, var(--color-brand) 35%, transparent);
}

.roster-item__thumb {
  width: 2.55rem;
  height: 3.1rem;
  border-radius: var(--radius-sm);
  object-fit: cover;
  flex-shrink: 0;
  border: 1px solid var(--color-border);
  background: var(--color-bg-soft);
}

.roster-item__avatar {
  display: inline-grid;
  place-items: center;
  width: 2.55rem;
  height: 3.1rem;
  border-radius: var(--radius-sm);
  background: var(--color-bg-soft);
  color: var(--color-brand);
  font-family: var(--font-serif);
  font-size: 1.05rem;
  font-weight: 700;
  flex-shrink: 0;
}

.roster-item__info {
  flex: 1;
  min-width: 0;
}

.roster-item__top {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 0.35rem;
}

.roster-item__top strong {
  font-size: 0.9rem;
  font-weight: 700;
  color: var(--color-text-primary);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.roster-item__meta {
  display: block;
  margin-top: 0.25rem;
  font-size: 0.74rem;
  color: var(--color-text-secondary);
  font-variant-numeric: tabular-nums;
}

.roster__foot {
  margin-top: 0.7rem;
  padding-top: 0.65rem;
  border-top: 1px solid var(--color-border);
  display: flex;
  justify-content: center;
}

.workbench {
  display: flex;
  flex-direction: column;
  gap: 0.95rem;
  min-width: 0;
}

.char-banner {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 0.85rem 1.25rem;
  padding: 0.95rem 1.15rem;
}

.char-banner__main {
  display: flex;
  align-items: center;
  gap: 0.85rem;
  flex: 1;
  min-width: 15rem;
}

.char-banner__thumb {
  width: 3.1rem;
  height: 3.8rem;
  border-radius: var(--radius-md);
  object-fit: cover;
  border: 1px solid var(--color-border);
  flex-shrink: 0;
}

.char-banner__avatar {
  display: inline-grid;
  place-items: center;
  width: 3.1rem;
  height: 3.8rem;
  border-radius: var(--radius-md);
  background: var(--color-brand-soft);
  color: var(--color-brand);
  font-family: var(--font-serif);
  font-size: 1.2rem;
  font-weight: 700;
  flex-shrink: 0;
}

.char-banner__meta {
  min-width: 0;
}

.char-banner__title-row {
  display: flex;
  flex-wrap: wrap;
  align-items: baseline;
  gap: 0.5rem;
}

.char-banner__title-row h2 {
  font-family: var(--font-serif);
  font-size: 1.18rem;
  font-weight: 700;
}

.char-banner__aliases {
  font-size: 0.78rem;
  color: var(--color-text-secondary);
}

.char-banner__summary {
  margin-top: 0.22rem;
  font-size: 0.83rem;
  line-height: 1.55;
  color: var(--color-text-secondary);
}

.char-banner__actions {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 0.45rem;
}

/* ── 角色音色卡条 ── */
.voice-strip {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 0.65rem;
  padding: 0.65rem 1rem;
}

.voice-strip__main {
  display: flex;
  align-items: center;
  gap: 0.55rem;
  flex: 1;
  min-width: 14rem;
}

.voice-strip__icon {
  width: 1rem;
  height: 1rem;
  color: var(--color-accent);
  flex-shrink: 0;
}

.voice-strip__text {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 0.45rem;
  font-size: 0.82rem;
  color: var(--color-text-primary);
}

.voice-strip__empty {
  font-size: 0.8rem;
  color: var(--color-text-secondary);
}

.empty-casting {
  padding: 2rem 1.25rem;
}

.group-tabs {
  display: flex;
  flex-wrap: wrap;
  gap: 0.55rem;
}

.group-tab {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: 0.2rem;
  padding: 0.6rem 0.9rem;
  border: 1px solid var(--color-border);
  border-radius: var(--radius-md);
  background: var(--color-bg-surface);
  color: var(--color-text-primary);
  cursor: pointer;
  transition:
    border-color 0.16s var(--ease-soft),
    background-color 0.16s var(--ease-soft),
    box-shadow 0.16s var(--ease-soft);
}

.group-tab:hover {
  border-color: var(--color-border-strong);
}

.group-tab--active {
  border-color: var(--color-brand);
  background: var(--color-brand-soft);
  box-shadow: var(--shadow-xs);
}

.group-tab__title {
  display: inline-flex;
  align-items: center;
  gap: 0.35rem;
  font-size: 0.86rem;
  font-weight: 700;
}

.group-tab__status-ic {
  width: 0.9rem;
  height: 0.9rem;
}

.group-tab__status-ic.is-locked {
  color: var(--color-success);
}

.group-tab__status-ic.is-draft {
  color: var(--color-warning);
}

.group-tab__meta {
  display: inline-flex;
  align-items: center;
  gap: 0.35rem;
  font-size: 0.74rem;
  color: var(--color-text-secondary);
  font-variant-numeric: tabular-nums;
}

.group-tab__default {
  padding: 0.06rem 0.35rem;
  border-radius: var(--radius-sm);
  background: var(--color-brand);
  color: var(--color-on-brand);
  font-size: 0.68rem;
  font-weight: 600;
}

.group-tab--add {
  flex-direction: row;
  align-items: center;
  justify-content: center;
  border-style: dashed;
  color: var(--color-text-secondary);
  font-size: 0.82rem;
  font-weight: 600;
}

.group-tab--add:hover {
  border-color: var(--color-brand);
  color: var(--color-brand);
}

.group-panel {
  display: flex;
  flex-direction: column;
  gap: 1rem;
  padding: 1.2rem;
}

.group-head {
  display: flex;
  flex-wrap: wrap;
  align-items: flex-start;
  justify-content: space-between;
  gap: 0.85rem 1.25rem;
}

.group-head__info {
  flex: 1;
  min-width: 16rem;
}

.group-head__title-row {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 0.45rem;
}

.group-head__title-row h3 {
  font-family: var(--font-serif);
  font-size: 1.12rem;
  font-weight: 700;
}

.group-head__desc {
  margin-top: 0.35rem;
  font-size: 0.84rem;
  line-height: 1.6;
  color: var(--color-text-secondary);
}

.group-head__specs {
  display: flex;
  flex-wrap: wrap;
  gap: 0.35rem;
  margin-top: 0.5rem;
}

.group-head__actions {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 0.45rem;
}

.wall-bar {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 0.75rem;
}

.coverage {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 0.4rem;
}

.coverage__label {
  font-size: 0.78rem;
  font-weight: 600;
  color: var(--color-text-secondary);
}

.coverage__pill {
  display: inline-flex;
  align-items: center;
  gap: 0.25rem;
  padding: 0.18rem 0.5rem;
  border-radius: 999px;
  border: 1px solid var(--color-border);
  background: var(--color-bg-soft);
  font-size: 0.74rem;
  color: var(--color-text-secondary);
}

.coverage__pill svg {
  width: 0.75rem;
  height: 0.75rem;
}

.coverage__pill--ok {
  border-color: color-mix(in srgb, var(--color-success) 35%, transparent);
  background: color-mix(in srgb, var(--color-success) 10%, transparent);
  color: var(--color-success);
  font-weight: 600;
}

.empty-images {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 0.55rem;
  padding: 2.5rem 1rem;
  border: 1px dashed var(--color-border-strong);
  border-radius: var(--radius-lg);
  background: var(--color-bg-canvas);
  text-align: center;
}

.empty-images__icon {
  width: 2.2rem;
  height: 2.2rem;
  color: var(--color-brand);
}

.empty-images h4 {
  font-size: 0.98rem;
  font-weight: 700;
}

.empty-images p {
  max-width: 28rem;
  font-size: 0.82rem;
  line-height: 1.6;
  color: var(--color-text-secondary);
}

.image-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(13.25rem, 1fr));
  gap: 0.9rem;
}

.img-card {
  display: flex;
  flex-direction: column;
  border: 1px solid var(--color-border);
  border-radius: var(--radius-md);
  background: var(--color-bg-canvas);
  overflow: hidden;
  transition:
    border-color 0.18s var(--ease-soft),
    box-shadow 0.18s var(--ease-soft);
}

.img-card:hover {
  border-color: var(--color-border-strong);
  box-shadow: var(--shadow-sm);
}

.img-card--primary {
  border-color: var(--color-brand);
}

.img-card__media {
  position: relative;
  aspect-ratio: 3 / 4;
  background: var(--color-bg-soft);
  overflow: hidden;
  cursor: zoom-in;
}

.img-card__media img {
  width: 100%;
  height: 100%;
  object-fit: cover;
  display: block;
  transition: transform 0.25s var(--ease-soft);
}

.img-card__media:hover img {
  transform: scale(1.03);
}

.img-card__badges {
  position: absolute;
  top: 0.5rem;
  left: 0.5rem;
  display: flex;
  align-items: center;
  gap: 0.3rem;
}

.img-card__zoom {
  position: absolute;
  right: 0.5rem;
  bottom: 0.5rem;
  display: inline-grid;
  place-items: center;
  width: 1.8rem;
  height: 1.8rem;
  border-radius: var(--radius-sm);
  background: color-mix(in srgb, var(--color-bg-elevated) 72%, transparent);
  color: var(--color-on-brand);
  opacity: 0;
  transition: opacity 0.16s var(--ease-soft);
}

.img-card__media:hover .img-card__zoom {
  opacity: 1;
}

.img-card__zoom svg {
  width: 0.9rem;
  height: 0.9rem;
}

.img-card__body {
  display: flex;
  flex-direction: column;
  gap: 0.45rem;
  padding: 0.65rem 0.7rem 0.5rem;
  flex: 1;
}

.img-card__title-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 0.3rem;
}

.img-card__title {
  font-size: 0.84rem;
  font-weight: 700;
  color: var(--color-text-primary);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.img-card__role {
  width: 100%;
}

.img-card__note {
  font-size: 0.74rem;
  line-height: 1.45;
  color: var(--color-text-secondary);
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
}

.img-card__actions {
  margin-top: auto;
  padding-top: 0.45rem;
  border-top: 1px solid var(--color-border);
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.img-action-btn {
  padding: 0.25rem 0.35rem;
  margin-left: 0;
}

.add-tile {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 0.4rem;
  min-height: 15rem;
  padding: 1.25rem;
  border: 1.5px dashed var(--color-border-strong);
  border-radius: var(--radius-md);
  background: transparent;
  color: var(--color-text-secondary);
  cursor: pointer;
  transition:
    border-color 0.16s var(--ease-soft),
    color 0.16s var(--ease-soft),
    background-color 0.16s var(--ease-soft);
}

.add-tile:hover {
  border-color: var(--color-brand);
  color: var(--color-brand);
  background: var(--color-brand-soft);
}

.add-tile__icon {
  width: 1.75rem;
  height: 1.75rem;
}

.add-tile strong {
  font-size: 0.86rem;
}

.add-tile span {
  font-size: 0.74rem;
}

.prompt-box {
  padding: 0.8rem 0.95rem;
  border: 1px solid var(--color-border);
  border-radius: var(--radius-md);
  background: var(--color-bg-canvas);
}

.prompt-box__head {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 0.5rem;
  margin-bottom: 0.4rem;
}

.prompt-box__label {
  display: inline-flex;
  align-items: center;
  gap: 0.35rem;
  font-size: 0.8rem;
  font-weight: 700;
  color: var(--color-text-primary);
}

.prompt-box__label svg {
  width: 0.92rem;
  height: 0.92rem;
  color: var(--color-brand);
}

.prompt-box__ops {
  display: inline-flex;
  align-items: center;
  gap: 0.4rem;
}

.prompt-box__text {
  font-size: 0.82rem;
  line-height: 1.65;
  color: var(--color-text-primary);
  word-break: break-word;
}

.prompt-box__empty {
  font-size: 0.8rem;
  color: var(--color-text-secondary);
}

.prompt-box__neg {
  margin-top: 0.4rem;
  padding-top: 0.4rem;
  border-top: 1px dashed var(--color-border);
  font-size: 0.76rem;
  line-height: 1.5;
  color: var(--color-text-secondary);
}

.prompt-box__neg span {
  font-weight: 600;
}

@media (max-width: 960px) {
  .studio {
    grid-template-columns: minmax(0, 1fr);
  }

  .roster {
    position: static;
    max-height: 18rem;
  }
}
</style>

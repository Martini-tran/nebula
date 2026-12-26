<script setup lang="ts">
/**
 * 导出短剧视频生成参考包弹窗（JSON 清单 / 可读提示词摘要）。
 * 便于直接导入可灵 / 即梦 / Seedance / ComfyUI 等短剧视频生成管线。
 */
import { computed, ref } from 'vue'
import { Icon } from '@iconify/vue'
import { ElButton, ElDialog, ElMessage, ElSegmented } from 'element-plus'
import type { LoreEntry } from '../../../types/lore'
import {
  SHOT_ROLE_LABEL,
  VISUAL_STYLE_LABEL,
  type CharacterImageGroup,
} from '../../../types/casting'

const props = defineProps<{
  open: boolean
  workTitle: string
  scopeLabel: string
  characters: LoreEntry[]
  groups: CharacterImageGroup[]
}>()

const emit = defineEmits<{
  'update:open': [value: boolean]
}>()

const format = ref<'json' | 'prompt'>('json')
const formatOptions = [
  { label: '视频管线 JSON 清单', value: 'json' },
  { label: '生视频提示词清单', value: 'prompt' },
]

const manifestObject = computed(() => {
  const charMap = new Map(props.characters.map((c) => [String(c.id), c]))
  const byChar = new Map<string, CharacterImageGroup[]>()

  props.groups.forEach((g) => {
    const key = String(g.characterId)
    const list = byChar.get(key) ?? []
    list.push(g)
    byChar.set(key, list)
  })

  return {
    schema: 'nebula-scribe.short-drama-casting.v1',
    workTitle: props.workTitle,
    exportedAt: new Date().toISOString(),
    characters: Array.from(byChar.entries()).map(([charId, groups]) => {
      const char = charMap.get(charId)
      return {
        characterId: charId,
        name: char?.name ?? `角色#${charId}`,
        aliases: char?.aliases ?? [],
        summary: char?.summary ?? '',
        imageGroups: groups.map((g) => ({
          groupId: g.id,
          name: g.name,
          isDefault: Boolean(g.isDefault),
          status: g.status,
          style: g.style,
          styleLabel: VISUAL_STYLE_LABEL[g.style],
          aspectRatio: g.aspectRatio,
          episodeScope: g.episodeScope ?? '',
          description: g.description ?? '',
          visualPrompt: g.visualPrompt ?? '',
          negativePrompt: g.negativePrompt ?? '',
          referenceImages: g.images.map((img, idx) => ({
            index: idx + 1,
            role: img.role,
            roleLabel: SHOT_ROLE_LABEL[img.role],
            label: img.label ?? '',
            note: img.note ?? '',
            isPrimary: Boolean(img.isPrimary),
            // 避免把超大 base64 全量塞入预览文本时仍保留真实可用性
            url: img.url,
          })),
        })),
      }
    }),
  }
})

/** 界面展示用文本：若图片是 data: URL 则在预览中截断，下载文件时保留完整内容 */
const previewText = computed(() => {
  if (format.value === 'json') {
    const safeForPreview = {
      ...manifestObject.value,
      characters: manifestObject.value.characters.map((c) => ({
        ...c,
        imageGroups: c.imageGroups.map((g) => ({
          ...g,
          referenceImages: g.referenceImages.map((img) => ({
            ...img,
            url: img.url.startsWith('data:')
              ? `${img.url.slice(0, 48)}... (本地图片 DataURI, 下载 JSON 可含完整数据)`
              : img.url,
          })),
        })),
      })),
    }
    return JSON.stringify(safeForPreview, null, 2)
  }

  const lines: string[] = [`# 短剧角色定妆参考清单 · ${props.workTitle}`, '']
  manifestObject.value.characters.forEach((c) => {
    lines.push(`## ${c.name}${c.aliases.length ? `（${c.aliases.join(' / ')}）` : ''}`)
    if (c.summary) lines.push(`人设：${c.summary}`)
    lines.push('')
    c.imageGroups.forEach((g) => {
      lines.push(`### 【${g.name}】 ${g.styleLabel} · ${g.aspectRatio}${g.episodeScope ? ` · ${g.episodeScope}` : ''}`)
      if (g.description) lines.push(`造型说明：${g.description}`)
      if (g.visualPrompt) lines.push(`Prompt: ${g.visualPrompt}`)
      if (g.negativePrompt) lines.push(`Negative: ${g.negativePrompt}`)
      lines.push(`参考图（共 ${g.referenceImages.length} 张）：`)
      g.referenceImages.forEach((img) => {
        const anchor = img.isPrimary ? ' [主参考图]' : ''
        lines.push(`  - ${img.index}. [${img.roleLabel}] ${img.label || '未命名'}${anchor}${img.note ? ` — ${img.note}` : ''}`)
      })
      lines.push('')
    })
  })
  return lines.join('\n')
})

const copyContent = async () => {
  try {
    const text =
      format.value === 'json' ? JSON.stringify(manifestObject.value, null, 2) : previewText.value
    await navigator.clipboard.writeText(text)
    ElMessage.success('已复制到剪贴板')
  } catch {
    ElMessage.error('复制失败，请手动选中复制')
  }
}

const downloadJson = () => {
  const blob = new Blob([JSON.stringify(manifestObject.value, null, 2)], {
    type: 'application/json;charset=utf-8',
  })
  const url = URL.createObjectURL(blob)
  const a = document.createElement('a')
  a.href = url
  a.download = `${props.workTitle || 'scribe'}-短剧角色定妆包.json`
  a.click()
  URL.revokeObjectURL(url)
  ElMessage.success('已导出 JSON 定妆参考包')
}
</script>

<template>
  <ElDialog
    :model-value="open"
    :title="`导出短剧参考包 · ${scopeLabel}`"
    width="680px"
    destroy-on-close
    @update:model-value="(val) => emit('update:open', val)"
  >
    <div class="export-bar">
      <ElSegmented v-model="format" :options="formatOptions" />
      <span class="export-stat">
        共 {{ manifestObject.characters.length }} 位角色 · {{ groups.length }} 组定妆
      </span>
    </div>

    <pre class="code-box">{{ previewText }}</pre>

    <template #footer>
      <ElButton @click="emit('update:open', false)">关闭</ElButton>
      <ElButton @click="copyContent">
        <Icon icon="lucide:copy" class="btn-ic" />
        复制内容
      </ElButton>
      <ElButton type="primary" @click="downloadJson">
        <Icon icon="lucide:download" class="btn-ic" />
        下载 JSON 包
      </ElButton>
    </template>
  </ElDialog>
</template>

<style scoped lang="scss">
.export-bar {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 0.75rem;
  margin-bottom: 0.85rem;
}

.export-stat {
  font-size: 0.8rem;
  color: var(--color-text-secondary);
  font-variant-numeric: tabular-nums;
}

.code-box {
  margin: 0;
  padding: 0.9rem 1rem;
  max-height: 360px;
  overflow: auto;
  border: 1px solid var(--color-border);
  border-radius: var(--radius-md);
  background: var(--color-bg-canvas);
  color: var(--color-text-primary);
  font-family: ui-monospace, SFMono-Regular, Menlo, Consolas, monospace;
  font-size: 0.78rem;
  line-height: 1.6;
  white-space: pre-wrap;
  word-break: break-all;
}

.btn-ic {
  width: 0.9rem;
  height: 0.9rem;
  margin-right: 0.3rem;
}
</style>

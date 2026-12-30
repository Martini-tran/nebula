<script setup lang="ts">
/**
 * 分镜工程导出弹窗：
 * 1. 视频生成管线 JSON（含全剧画风圣经、每镜拼装 Prompt、首尾帧接力标记与绑定角色/场景多图引用）
 * 2. 标准 SRT 字幕文件（可直接导入剪映 / Premiere / CapCut）
 * 3. 导演分镜脚本（Markdown 表格）
 */
import { computed, ref } from 'vue'
import { Icon } from '@iconify/vue'
import { ElButton, ElDialog, ElMessage, ElSegmented } from 'element-plus'
import {
  assembleShotImagePrompt,
  assembleShotVideoPrompt,
  buildEpisodeSrt,
  formatShotCode,
  getSelectedTake,
} from '../../../api/storyboard'
import type { LoreEntry } from '../../../types/lore'
import type { CharacterImageGroup, WorkStyleBible } from '../../../types/casting'
import {
  CAMERA_ANGLE_LABEL,
  CAMERA_MOVE_LABEL,
  CONTINUITY_LABEL,
  PLOT_BEAT_LABEL,
  SHOT_SIZE_LABEL,
  VOICE_MODE_LABEL,
  type StoryboardEpisode,
} from '../../../types/storyboard'

const props = defineProps<{
  open: boolean
  workTitle: string
  episode: StoryboardEpisode | null
  loreEntries: LoreEntry[]
  castingGroups: CharacterImageGroup[]
  styleBible: WorkStyleBible | null
}>()

const emit = defineEmits<{
  'update:open': [value: boolean]
}>()

const format = ref<'json' | 'srt' | 'markdown'>('json')
const formatOptions = [
  { label: '视频管线 JSON', value: 'json' },
  { label: 'SRT 字幕文件', value: 'srt' },
  { label: '导演脚本 Markdown', value: 'markdown' },
]

const loreMap = computed(() => new Map(props.loreEntries.map((e) => [String(e.id), e])))
const groupMap = computed(() => new Map(props.castingGroups.map((g) => [g.id, g])))

const pipelineManifest = computed(() => {
  const ep = props.episode
  if (!ep) return null
  let cursor = 0
  return {
    schema: 'nebula-scribe.short-drama-storyboard.v1',
    workTitle: props.workTitle,
    exportedAt: new Date().toISOString(),
    styleBible: props.styleBible,
    episode: {
      id: ep.id,
      episodeNo: ep.episodeNo,
      title: ep.title,
      aspectRatio: ep.aspectRatio,
      targetDurationSec: ep.targetDurationSec,
      hook: ep.hook,
      climax: ep.climax,
      cliffhanger: ep.cliffhanger,
      shots: ep.shots.map((shot, idx) => {
        const startSec = cursor
        cursor += shot.durationSec
        const selectedTake = getSelectedTake(shot)
        const imagePrompt =
          shot.imagePrompt?.trim() ||
          assembleShotImagePrompt({
            shot,
            styleBible: props.styleBible,
            loreMap: loreMap.value,
            groupMap: groupMap.value,
          })
        const videoPrompt =
          shot.videoPrompt?.trim() ||
          assembleShotVideoPrompt({
            shot,
            styleBible: props.styleBible,
            loreMap: loreMap.value,
            groupMap: groupMap.value,
          })
        return {
          code: formatShotCode(idx),
          startSec,
          endSec: cursor,
          durationSec: shot.durationSec,
          beat: PLOT_BEAT_LABEL[shot.beatType],
          tension: shot.tension,
          shotSize: SHOT_SIZE_LABEL[shot.shotSize],
          cameraMove: CAMERA_MOVE_LABEL[shot.cameraMove],
          cameraAngle: CAMERA_ANGLE_LABEL[shot.cameraAngle],
          continuity: shot.continuity,
          carryPreviousTailFrame: shot.continuity === 'carry_tail',
          sourceParagraphs: shot.sourceParagraphs,
          sourceQuote: shot.sourceQuote ?? '',
          visualAction: shot.visualAction,
          voiceMode: shot.voiceMode,
          speaker: shot.speakerId ? loreMap.value.get(String(shot.speakerId))?.name ?? '' : '',
          dialogue: shot.dialogue ?? '',
          sfx: shot.sfx ?? '',
          imagePrompt,
          videoPrompt,
          videoConfig: shot.videoConfig ?? null,
          assembledPrompt: videoPrompt,
          selectedKeyframeUrl: selectedTake?.imageUrl ?? null,
          characterReferences: shot.characterBindings.map((b) => {
            const grp = b.groupId ? groupMap.value.get(b.groupId) : undefined
            return {
              name: loreMap.value.get(String(b.characterId))?.name ?? String(b.characterId),
              groupName: grp?.name ?? '',
              images: (grp?.images ?? []).map((img) => ({
                role: img.role,
                isPrimary: Boolean(img.isPrimary),
                url: img.url,
              })),
            }
          }),
          locationReference: shot.locationGroupId
            ? {
                groupName: groupMap.value.get(shot.locationGroupId)?.name ?? '',
                images: (groupMap.value.get(shot.locationGroupId)?.images ?? []).map((img) => img.url),
              }
            : null,
        }
      }),
    },
  }
})

const srtContent = computed(() =>
  props.episode ? buildEpisodeSrt(props.episode, loreMap.value) : '',
)

const markdownContent = computed(() => {
  const ep = props.episode
  if (!ep) return ''
  const lines = [
    `# ${props.workTitle} · ${ep.title}`,
    '',
    `- 画幅：${ep.aspectRatio} | 目标集长：${ep.targetDurationSec}s | 镜头数：${ep.shots.length}`,
    ep.hook ? `- 开篇钩子：${ep.hook}` : '',
    ep.climax ? `- 本集爆点：${ep.climax}` : '',
    ep.cliffhanger ? `- 集尾卡点：${ep.cliffhanger}` : '',
    '',
    '| 镜号 | 秒数 | 节拍/张力 | 景别与运镜 | 续接 | 画面动作 | 台词与发声 | 音效 |',
    '| :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- |',
  ].filter((l) => l !== '')

  ep.shots.forEach((s, idx) => {
    const speaker = s.speakerId ? loreMap.value.get(String(s.speakerId))?.name : ''
    const dial =
      s.voiceMode === 'silent'
        ? '（无对白）'
        : `[${VOICE_MODE_LABEL[s.voiceMode]}] ${speaker ? `${speaker}：` : ''}${s.dialogue ?? ''}`
    lines.push(
      `| ${formatShotCode(idx)} | ${s.durationSec}s | ${PLOT_BEAT_LABEL[s.beatType]} (${s.tension}/5) | ${SHOT_SIZE_LABEL[s.shotSize]} / ${CAMERA_MOVE_LABEL[s.cameraMove]} | ${CONTINUITY_LABEL[s.continuity]} | ${s.visualAction.replace(/\|/g, '｜')} | ${dial.replace(/\|/g, '｜')} | ${(s.sfx ?? '').replace(/\|/g, '｜')} |`,
    )
  })
  return lines.join('\n')
})

const displayText = computed(() => {
  if (format.value === 'srt') return srtContent.value || '（本集暂无可导出的对白字幕）'
  if (format.value === 'markdown') return markdownContent.value
  if (!pipelineManifest.value) return ''
  // 预览时缩短 DataURI，下载文件时输出完整 JSON
  const safe = JSON.parse(JSON.stringify(pipelineManifest.value))
  safe.episode.shots.forEach((s: Record<string, unknown>) => {
    if (typeof s.selectedKeyframeUrl === 'string' && s.selectedKeyframeUrl.startsWith('data:')) {
      s.selectedKeyframeUrl = `${s.selectedKeyframeUrl.slice(0, 42)}... (下载含完整数据)`
    }
    if (Array.isArray(s.characterReferences)) {
      s.characterReferences.forEach((ref: { images: Array<{ url: string }> }) => {
        ref.images.forEach((img) => {
          if (img.url.startsWith('data:')) {
            img.url = `${img.url.slice(0, 42)}...`
          }
        })
      })
    }
  })
  return JSON.stringify(safe, null, 2)
})

const rawExportPayload = computed(() => {
  if (format.value === 'srt') return { text: srtContent.value, ext: 'srt', mime: 'text/plain;charset=utf-8' }
  if (format.value === 'markdown') {
    return { text: markdownContent.value, ext: 'md', mime: 'text/markdown;charset=utf-8' }
  }
  return {
    text: JSON.stringify(pipelineManifest.value, null, 2),
    ext: 'json',
    mime: 'application/json;charset=utf-8',
  }
})

const copyAll = async () => {
  try {
    await navigator.clipboard.writeText(rawExportPayload.value.text)
    ElMessage.success('已复制到剪贴板')
  } catch {
    ElMessage.error('复制失败')
  }
}

const downloadFile = () => {
  const { text, ext, mime } = rawExportPayload.value
  const blob = new Blob([text], { type: mime })
  const url = URL.createObjectURL(blob)
  const a = document.createElement('a')
  a.href = url
  a.download = `${props.workTitle || 'scribe'}-${props.episode?.title || 'storyboard'}.${ext}`
  a.click()
  URL.revokeObjectURL(url)
  ElMessage.success(`已导出 .${ext} 文件`)
}
</script>

<template>
  <ElDialog
    :model-value="open"
    :title="`导出分镜工程 · ${episode?.title ?? ''}`"
    width="700px"
    destroy-on-close
    @update:model-value="(val) => emit('update:open', val)"
  >
    <div class="bar">
      <ElSegmented v-model="format" :options="formatOptions" />
      <span class="stat">{{ episode?.shots.length ?? 0 }} 个镜头</span>
    </div>

    <pre class="code-box">{{ displayText }}</pre>

    <template #footer>
      <ElButton @click="emit('update:open', false)">关闭</ElButton>
      <ElButton @click="copyAll">
        <Icon icon="lucide:copy" class="btn-ic" />
        复制内容
      </ElButton>
      <ElButton type="primary" @click="downloadFile">
        <Icon icon="lucide:download" class="btn-ic" />
        下载文件
      </ElButton>
    </template>
  </ElDialog>
</template>

<style scoped lang="scss">
.bar {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 0.75rem;
  margin-bottom: 0.85rem;
}

.stat {
  font-size: 0.8rem;
  color: var(--color-text-secondary);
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
  font-size: 0.76rem;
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

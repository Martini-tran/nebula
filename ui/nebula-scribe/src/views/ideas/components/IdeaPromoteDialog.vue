<script setup lang="ts">
/**
 * 一键转正弹窗（ElDialog）：
 * 将一条成熟的想法沉淀为「新作品 / 设定条目 / L2 伏笔 / 大纲章」，
 * 直接调用 Scribe 现有真实或 Mock API，并回写转正记录。
 */
import { computed, reactive, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import {
  ElAlert,
  ElButton,
  ElDialog,
  ElForm,
  ElFormItem,
  ElInput,
  ElMessage,
  ElOption,
  ElSegmented,
  ElSelect,
} from 'element-plus'
import { createChapter, createWork, saveChapter } from '../../../api/work'
import { createLoreEntry } from '../../../api/lore'
import { createForeshadowing } from '../../../api/memory'
import { isMockMode, setMockMode } from '../../../api/mock'
import { useAuthStore } from '../../../stores/auth'
import { LORE_KIND_LABEL, type LoreKind } from '../../../types/lore'
import { FORESHADOWING_PRIORITY_LABEL, type ForeshadowingPriority } from '../../../types/memory'
import {
  IDEA_PROMOTE_LABEL,
  type IdeaItem,
  type IdeaPromoteTarget,
  type IdeaPromotion,
} from '../../../types/idea'
import type { EntityId, WorkListItem } from '../../../types/work'

const props = defineProps<{
  visible: boolean
  idea: IdeaItem | null
  initialTarget: IdeaPromoteTarget
  works: WorkListItem[]
}>()

const emit = defineEmits<{
  'update:visible': [val: boolean]
  promoted: [ideaId: string, record: Omit<IdeaPromotion, 'id' | 'promotedAt'>]
  worksChanged: []
}>()

const router = useRouter()
const authStore = useAuthStore()

const target = ref<IdeaPromoteTarget>('work')
const submitting = ref(false)
const errorMsg = ref('')

const targetOptions = (Object.entries(IDEA_PROMOTE_LABEL) as Array<[IdeaPromoteTarget, string]>).map(
  ([value, label]) => ({ label, value }),
)

const loreKindOptions = Object.entries(LORE_KIND_LABEL) as Array<[LoreKind, string]>
const priorityOptions = Object.entries(FORESHADOWING_PRIORITY_LABEL) as Array<
  [ForeshadowingPriority, string]
>

const form = reactive({
  // 公共目标作品（lore / foreshadowing / chapter 使用）
  workId: '',
  // 创建新作品
  workTitle: '',
  genre: '',
  logline: '',
  protagonists: '',
  // 存入设定库
  loreKind: 'character' as LoreKind,
  loreName: '',
  loreSummary: '',
  loreDetail: '',
  // 记为伏笔
  fsTitle: '',
  fsDetail: '',
  fsPriority: 'medium' as ForeshadowingPriority,
  fsPayoffHint: '',
  // 建为大纲章
  chapterTitle: '',
  chapterSynopsis: '',
})

const needsAuthWarning = computed(() => !authStore.isLoggedIn && !isMockMode.value)

const buildRichBody = (idea: IdeaItem): string => {
  const userNotes = idea.notes.filter((n) => n.role === 'user').map((n) => `- ${n.content}`)
  if (!userNotes.length) return idea.content
  return `${idea.content}\n\n【孵化补充】\n${userNotes.join('\n')}`
}

watch(
  () => [props.visible, props.idea, props.initialTarget] as const,
  ([open, idea, initTarget]) => {
    if (!open || !idea) return
    target.value = initTarget
    errorMsg.value = ''

    const defaultWorkId =
      idea.workId != null
        ? String(idea.workId)
        : props.works[0]?.id != null
          ? String(props.works[0].id)
          : ''
    const titleFallback = idea.title?.trim() || idea.content.slice(0, 16)
    const rich = buildRichBody(idea)

    form.workId = defaultWorkId
    form.workTitle = titleFallback
    form.genre = idea.tags[0] ?? ''
    form.logline = idea.content.slice(0, 120)
    form.protagonists = ''

    form.loreKind =
      idea.kind === 'character'
        ? 'character'
        : idea.kind === 'world'
          ? 'rule'
          : 'item'
    form.loreName = titleFallback
    form.loreSummary = idea.content.slice(0, 80)
    form.loreDetail = rich

    form.fsTitle = titleFallback
    form.fsDetail = rich
    form.fsPriority = 'medium'
    form.fsPayoffHint = ''

    form.chapterTitle = titleFallback
    form.chapterSynopsis = rich
  },
  { immediate: true },
)

const enableLocalMock = () => {
  setMockMode(true)
  emit('worksChanged')
  ElMessage.success('已开启本地无后端体验模式，现在可以直接体验一键转正')
}

const onConfirm = async () => {
  if (!props.idea) return
  errorMsg.value = ''

  if (needsAuthWarning.value) {
    errorMsg.value = '当前未登录且未开启本地体验模式，请先开启本地体验模式或登录后再转正。'
    return
  }

  submitting.value = true
  try {
    if (target.value === 'work') {
      if (!form.workTitle.trim()) {
        errorMsg.value = '请填写新作品名称'
        return
      }
      const protagonists = form.protagonists
        .split(/[,，、]+/)
        .map((s) => s.trim())
        .filter(Boolean)
      const created = await createWork({
        title: form.workTitle.trim(),
        workType: 'novel',
        genre: form.genre.trim() || undefined,
        logline: form.logline.trim() || undefined,
        summary: form.logline.trim() || undefined,
        intro: buildRichBody(props.idea),
        protagonists: protagonists.length ? protagonists : undefined,
        tags: props.idea.tags.length ? props.idea.tags : undefined,
      })
      emit('promoted', props.idea.id, {
        targetType: 'work',
        targetId: created.id,
        targetLabel: created.title,
        workId: created.id,
        workTitle: created.title,
      })
      emit('worksChanged')
      emit('update:visible', false)
      ElMessage.success(`已创建新作品《${created.title}》`)
      return
    }

    if (!form.workId) {
      errorMsg.value = '请先选择要转入的目标作品'
      return
    }
    const targetWork = props.works.find((w) => String(w.id) === form.workId)
    const targetWorkId: EntityId = targetWork?.id ?? form.workId
    const targetWorkTitle = targetWork?.title ?? null

    if (target.value === 'lore') {
      if (!form.loreName.trim()) {
        errorMsg.value = '请填写设定名称'
        return
      }
      const created = await createLoreEntry(targetWorkId, {
        kind: form.loreKind,
        name: form.loreName.trim(),
        summary: form.loreSummary.trim() || undefined,
        detail: form.loreDetail.trim() || undefined,
        tags: props.idea.tags,
        pinned: true,
      })
      emit('promoted', props.idea.id, {
        targetType: 'lore',
        targetId: created.id,
        targetLabel: created.name,
        workId: targetWorkId,
        workTitle: targetWorkTitle,
      })
      emit('update:visible', false)
      ElMessage.success(`已存入《${targetWorkTitle ?? '作品'}》设定库`)
      return
    }

    if (target.value === 'foreshadowing') {
      if (!form.fsTitle.trim()) {
        errorMsg.value = '请填写伏笔标题'
        return
      }
      const created = await createForeshadowing(targetWorkId, {
        title: form.fsTitle.trim(),
        detail: form.fsDetail.trim() || form.fsTitle.trim(),
        status: 'open',
        priority: form.fsPriority,
        payoffHint: form.fsPayoffHint.trim() || undefined,
      })
      emit('promoted', props.idea.id, {
        targetType: 'foreshadowing',
        targetId: created.id,
        targetLabel: created.title,
        workId: targetWorkId,
        workTitle: targetWorkTitle,
      })
      emit('update:visible', false)
      ElMessage.success(`已记入《${targetWorkTitle ?? '作品'}》L2 伏笔账本`)
      return
    }

    if (target.value === 'chapter') {
      const created = await createChapter(targetWorkId, {
        title: form.chapterTitle.trim() || undefined,
      })
      if (form.chapterSynopsis.trim()) {
        await saveChapter(targetWorkId, created.id, {
          synopsis: form.chapterSynopsis.trim(),
          status: 'outline',
          revision: created.revision,
        })
      }
      emit('promoted', props.idea.id, {
        targetType: 'chapter',
        targetId: created.id,
        targetLabel: created.title,
        workId: targetWorkId,
        workTitle: targetWorkTitle,
      })
      emit('update:visible', false)
      ElMessage.success(`已在《${targetWorkTitle ?? '作品'}》建为大纲章`)
    }
  } catch (err) {
    errorMsg.value = err instanceof Error ? err.message : '转正失败，请稍后重试'
  } finally {
    submitting.value = false
  }
}
</script>

<template>
  <ElDialog
    :model-value="visible"
    title="将想法转正到创作流水线"
    width="520px"
    destroy-on-close
    @update:model-value="(val) => emit('update:visible', val)"
  >
    <div class="promo-body">
      <ElSegmented v-model="target" :options="targetOptions" block />

      <ElAlert
        v-if="needsAuthWarning"
        type="warning"
        :closable="false"
        show-icon
        title="当前尚未登录，转正写入需要登录或开启本地无后端体验模式"
      >
        <template #default>
          <div class="auth-tip">
            <ElButton size="small" type="primary" plain @click="enableLocalMock">
              一键开启本地体验模式
            </ElButton>
            <ElButton size="small" text @click="router.push('/login')">前往登录</ElButton>
          </div>
        </template>
      </ElAlert>

      <ElAlert v-if="errorMsg" type="error" :title="errorMsg" :closable="false" show-icon />

      <ElForm label-position="top" size="default" class="promo-form">
        <!-- 目标作品（除建新书外必选） -->
        <ElFormItem v-if="target !== 'work'" label="目标作品" required>
          <ElSelect
            v-model="form.workId"
            placeholder="选择要沉淀到哪部作品"
            style="width: 100%"
          >
            <ElOption
              v-for="w in works"
              :key="String(w.id)"
              :label="w.title"
              :value="String(w.id)"
            />
          </ElSelect>
        </ElFormItem>

        <!-- 1. 创建新作品 -->
        <template v-if="target === 'work'">
          <ElFormItem label="作品名称" required>
            <ElInput v-model="form.workTitle" placeholder="先起一个暂定书名，随时可改" />
          </ElFormItem>
          <div class="two-col">
            <ElFormItem label="题材">
              <ElInput v-model="form.genre" placeholder="如：古风悬疑 / 都市群像" />
            </ElFormItem>
            <ElFormItem label="主角名（逗号分隔）">
              <ElInput v-model="form.protagonists" placeholder="如：沈砚，苏晚晴" />
            </ElFormItem>
          </div>
          <ElFormItem label="一句话核心（Logline）">
            <ElInput v-model="form.logline" type="textarea" :rows="3" />
          </ElFormItem>
        </template>

        <!-- 2. 存入设定库 -->
        <template v-else-if="target === 'lore'">
          <div class="two-col">
            <ElFormItem label="设定类型" required>
              <ElSelect v-model="form.loreKind" style="width: 100%">
                <ElOption
                  v-for="[val, label] in loreKindOptions"
                  :key="val"
                  :label="label"
                  :value="val"
                />
              </ElSelect>
            </ElFormItem>
            <ElFormItem label="设定名称" required>
              <ElInput v-model="form.loreName" placeholder="如：柳三娘 / 雨夜更鼓规矩" />
            </ElFormItem>
          </div>
          <ElFormItem label="一句话概述">
            <ElInput v-model="form.loreSummary" />
          </ElFormItem>
          <ElFormItem label="详细设定">
            <ElInput v-model="form.loreDetail" type="textarea" :rows="4" />
          </ElFormItem>
        </template>

        <!-- 3. 记为伏笔 -->
        <template v-else-if="target === 'foreshadowing'">
          <div class="two-col">
            <ElFormItem label="伏笔标题" required>
              <ElInput v-model="form.fsTitle" />
            </ElFormItem>
            <ElFormItem label="优先级">
              <ElSelect v-model="form.fsPriority" style="width: 100%">
                <ElOption
                  v-for="[val, label] in priorityOptions"
                  :key="val"
                  :label="label"
                  :value="val"
                />
              </ElSelect>
            </ElFormItem>
          </div>
          <ElFormItem label="伏笔内容">
            <ElInput v-model="form.fsDetail" type="textarea" :rows="3" />
          </ElFormItem>
          <ElFormItem label="回收构想（可选）">
            <ElInput v-model="form.fsPayoffHint" placeholder="计划在什么节点揭晓或反转…" />
          </ElFormItem>
        </template>

        <!-- 4. 建为大纲章 -->
        <template v-else>
          <ElFormItem label="章节标题">
            <ElInput v-model="form.chapterTitle" placeholder="留空则自动按顺序编号" />
          </ElFormItem>
          <ElFormItem label="本章梗概 / 场景大纲">
            <ElInput v-model="form.chapterSynopsis" type="textarea" :rows="5" />
          </ElFormItem>
        </template>
      </ElForm>
    </div>

    <template #footer>
      <ElButton @click="emit('update:visible', false)">取消</ElButton>
      <ElButton type="primary" :loading="submitting" @click="onConfirm">
        确认{{ IDEA_PROMOTE_LABEL[target] }}
      </ElButton>
    </template>
  </ElDialog>
</template>

<style scoped lang="scss">
.promo-body {
  display: flex;
  flex-direction: column;
  gap: 0.9rem;
}

.promo-form {
  margin-top: 0.2rem;
}

.two-col {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 0.75rem;
}

.auth-tip {
  display: flex;
  align-items: center;
  gap: 0.5rem;
  margin-top: 0.45rem;
}
</style>

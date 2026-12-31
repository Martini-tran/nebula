<script setup lang="ts">
import { ref, watch } from 'vue'
import { Icon } from '@iconify/vue'
import {
  ElButton,
  ElDialog,
  ElForm,
  ElFormItem,
  ElInput,
  ElMessage,
  ElOption,
  ElSelect,
} from 'element-plus'
import { addImagesToGroup, fetchCharacterImageGroups } from '../../api/casting'
import type { CharacterImageGroup } from '../../types/casting'
import type { WorkListItem } from '../../types/work'

const props = defineProps<{
  visible: boolean
  snapshotDataUrl: string
  assetName: string
  works: WorkListItem[]
}>()

const emit = defineEmits<{
  (e: 'update:visible', val: boolean): void
  (
    e: 'sent-to-casting',
    payload: {
      workId: string
      workTitle: string
      groupName: string
      snapshotUrl: string
      remark?: string
    },
  ): void
}>()

const selectedWorkId = ref<string>('')
const groups = ref<CharacterImageGroup[]>([])
const loadingGroups = ref(false)
const selectedGroupId = ref<string>('')
const imageLabel = ref('')
const note = ref('')
const sending = ref(false)

watch(
  () => props.visible,
  (open) => {
    if (open) {
      imageLabel.value = `${props.assetName} · 3D 视角参考`
      note.value = '由 3D 模型资产库摆拍截取，用于保持空间构图与结构一致'
      if (!selectedWorkId.value && props.works.length > 0) {
        selectedWorkId.value = String(props.works[0]!.id)
      }
    }
  },
)

watch(
  () => selectedWorkId.value,
  async (workId) => {
    selectedGroupId.value = ''
    groups.value = []
    if (!workId) return
    loadingGroups.value = true
    try {
      const list = await fetchCharacterImageGroups(workId)
      groups.value = list
      if (list.length > 0) {
        selectedGroupId.value = list[0]!.id
      }
    } catch {
      groups.value = []
    } finally {
      loadingGroups.value = false
    }
  },
  { immediate: true },
)

const downloadPng = () => {
  if (!props.snapshotDataUrl) return
  const link = document.createElement('a')
  link.href = props.snapshotDataUrl
  link.download = `${props.assetName || 'model'}-snapshot-${Date.now()}.png`
  document.body.appendChild(link)
  link.click()
  document.body.removeChild(link)
  ElMessage.success('已下载当前 3D 视角截图')
}

const sendToCasting = async () => {
  if (!selectedWorkId.value) {
    ElMessage.warning('请先选择目标作品')
    return
  }
  if (!selectedGroupId.value) {
    ElMessage.warning('该作品暂无视觉定妆分组，请先在「视觉定妆」页创建一个分组，或先下载 PNG')
    return
  }
  const work = props.works.find((w) => String(w.id) === selectedWorkId.value)
  const group = groups.value.find((g) => g.id === selectedGroupId.value)
  if (!work || !group) return

  sending.value = true
  try {
    await addImagesToGroup(work.id, group.id, [
      {
        url: props.snapshotDataUrl,
        role: 'establishing',
        label: imageLabel.value.trim() || `${props.assetName} 3D 视角`,
        note: note.value.trim() || undefined,
        fileName: `${props.assetName}-3d-view.png`,
      },
    ])
    emit('sent-to-casting', {
      workId: String(work.id),
      workTitle: work.title,
      groupName: group.name,
      snapshotUrl: props.snapshotDataUrl,
      remark: note.value.trim() || undefined,
    })
    ElMessage.success(`已发送到《${work.title}》的定妆组「${group.name}」，并记录作品引用`)
    emit('update:visible', false)
  } catch (err) {
    ElMessage.error(err instanceof Error ? err.message : '发送至视觉定妆失败')
  } finally {
    sending.value = false
  }
}
</script>

<template>
  <ElDialog
    :model-value="visible"
    title="3D 视角截图 · 用于视频创作"
    width="560px"
    destroy-on-close
    @update:model-value="emit('update:visible', $event)"
  >
    <div class="snap-dialog">
      <div class="snap-dialog__preview">
        <img v-if="snapshotDataUrl" :src="snapshotDataUrl" alt="3D 视角截图" />
      </div>

      <ElForm label-position="top">
        <ElFormItem label="选择目标作品">
          <ElSelect v-model="selectedWorkId" placeholder="请选择作品" style="width: 100%" filterable>
            <ElOption
              v-for="w in works"
              :key="String(w.id)"
              :label="w.title"
              :value="String(w.id)"
            />
          </ElSelect>
        </ElFormItem>

        <ElFormItem label="目标「视觉定妆」分组">
          <ElSelect
            v-model="selectedGroupId"
            :loading="loadingGroups"
            placeholder="请选择要加入的定妆图集组"
            style="width: 100%"
            no-data-text="该作品暂无定妆分组，可直接下载 PNG"
          >
            <ElOption v-for="g in groups" :key="g.id" :label="g.name" :value="g.id" />
          </ElSelect>
        </ElFormItem>

        <ElFormItem label="参考图标签">
          <ElInput v-model="imageLabel" placeholder="例如：主角侧面走路构图参考" />
        </ElFormItem>

        <ElFormItem label="引用备注（可选）">
          <ElInput v-model="note" type="textarea" :rows="2" placeholder="备注镜头角度或用途" />
        </ElFormItem>
      </ElForm>
    </div>

    <template #footer>
      <div class="snap-dialog__footer">
        <ElButton plain @click="downloadPng">
          <Icon icon="lucide:download" class="snap-dialog__icon" />
          <span>仅下载 PNG</span>
        </ElButton>
        <div class="snap-dialog__footer-right">
          <ElButton @click="emit('update:visible', false)">取消</ElButton>
          <ElButton
            type="primary"
            :loading="sending"
            :disabled="!selectedGroupId"
            @click="sendToCasting"
          >
            <Icon icon="lucide:send" class="snap-dialog__icon" />
            <span>发送到定妆参考图</span>
          </ElButton>
        </div>
      </div>
    </template>
  </ElDialog>
</template>

<style scoped lang="scss">
.snap-dialog {
  display: flex;
  flex-direction: column;
  gap: 14px;

  &__preview {
    width: 100%;
    height: 220px;
    border-radius: var(--radius-lg);
    border: 1px solid var(--color-border);
    background: var(--color-bg-soft);
    display: flex;
    align-items: center;
    justify-content: center;
    overflow: hidden;

    img {
      max-width: 100%;
      max-height: 100%;
      object-fit: contain;
    }
  }

  &__footer {
    display: flex;
    align-items: center;
    justify-content: space-between;
    gap: 10px;
  }

  &__footer-right {
    display: flex;
    align-items: center;
    gap: 8px;
  }

  &__icon {
    margin-right: 4px;
  }
}
</style>

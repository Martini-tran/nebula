<script setup lang="ts">
/**
 * 作品级「短剧发行与平台配置」弹窗：
 * 配置目标上线平台（红果/抖音/视频号/快手/B站/出海）、变现模式、免费试看集数、备案号与默认宣发标签。
 */
import { reactive, watch } from 'vue'
import { Icon } from '@iconify/vue'
import {
  ElButton,
  ElCheckbox,
  ElDialog,
  ElForm,
  ElFormItem,
  ElInput,
  ElInputNumber,
  ElMessage,
  ElOption,
  ElSelect,
} from 'element-plus'
import {
  ALL_PLATFORMS,
  PLATFORM_SPECS,
  type PublishPlatform,
  type WorkDistributionConfig,
} from '../../../types/episode'

const props = defineProps<{
  open: boolean
  saving?: boolean
  config: WorkDistributionConfig | null
}>()

const emit = defineEmits<{
  'update:open': [value: boolean]
  submit: [payload: Omit<WorkDistributionConfig, 'workId' | 'updateTime'>]
}>()

const monetizationOptions = [
  { label: '前 N 集免费 + 付费解锁（主流投流）', value: 'freemium_paywall' },
  { label: '全集免费看广告（红果/分账模式）', value: 'free_ad' },
  { label: '平台采买 / 保底分账', value: 'platform_buyout' },
] as const

const form = reactive<{
  enabledPlatforms: PublishPlatform[]
  monetizationModel: WorkDistributionConfig['monetizationModel']
  freeEpisodeLimit: number
  plannedTotalEpisodes: number
  filingNumber: string
  promoTagline: string
  defaultHashtagsText: string
}>({
  enabledPlatforms: ['hongguo', 'douyin'],
  monetizationModel: 'freemium_paywall',
  freeEpisodeLimit: 10,
  plannedTotalEpisodes: 24,
  filingNumber: '',
  promoTagline: '',
  defaultHashtagsText: '',
})

watch(
  () => [props.open, props.config] as const,
  ([isOpen, cfg]) => {
    if (!isOpen || !cfg) return
    form.enabledPlatforms = [...cfg.enabledPlatforms]
    form.monetizationModel = cfg.monetizationModel
    form.freeEpisodeLimit = cfg.freeEpisodeLimit
    form.plannedTotalEpisodes = cfg.plannedTotalEpisodes
    form.filingNumber = cfg.filingNumber ?? ''
    form.promoTagline = cfg.promoTagline ?? ''
    form.defaultHashtagsText = cfg.defaultHashtags.join(' ')
  },
  { immediate: true },
)

const togglePlatform = (id: PublishPlatform, checked: boolean) => {
  if (checked) {
    if (!form.enabledPlatforms.includes(id)) {
      form.enabledPlatforms = [...form.enabledPlatforms, id]
    }
  } else {
    form.enabledPlatforms = form.enabledPlatforms.filter((p) => p !== id)
  }
}

const onSubmit = () => {
  if (form.enabledPlatforms.length === 0) {
    ElMessage.warning('请至少勾选一个发布平台')
    return
  }
  const tags = form.defaultHashtagsText
    .split(/[\s,，、]+/)
    .map((s) => s.trim())
    .filter(Boolean)
    .map((s) => (s.startsWith('#') ? s : `#${s}`))

  emit('submit', {
    enabledPlatforms: [...form.enabledPlatforms],
    monetizationModel: form.monetizationModel,
    freeEpisodeLimit: form.freeEpisodeLimit,
    plannedTotalEpisodes: form.plannedTotalEpisodes,
    filingNumber: form.filingNumber.trim(),
    promoTagline: form.promoTagline.trim(),
    defaultHashtags: [...new Set(tags)],
  })
}
</script>

<template>
  <ElDialog
    :model-value="open"
    title="短剧发行与平台配置"
    width="640px"
    top="5vh"
    destroy-on-close
    @update:model-value="(val) => emit('update:open', val)"
  >
    <ElForm label-position="top" @submit.prevent="onSubmit">
      <ElFormItem label="目标发布平台（勾选后将在发行矩阵展开对应排期列）" required>
        <div class="platform-grid">
          <label
            v-for="pid in ALL_PLATFORMS"
            :key="pid"
            :class="['plat-card', { 'plat-card--active': form.enabledPlatforms.includes(pid) }]"
          >
            <div class="plat-card__top">
              <ElCheckbox
                :model-value="form.enabledPlatforms.includes(pid)"
                @update:model-value="(val) => togglePlatform(pid, Boolean(val))"
              >
                <span class="plat-card__name">
                  <Icon :icon="PLATFORM_SPECS[pid].icon" />
                  {{ PLATFORM_SPECS[pid].name }}
                </span>
              </ElCheckbox>
            </div>
            <p class="plat-card__meta">
              {{ PLATFORM_SPECS[pid].ratioHint }} · {{ PLATFORM_SPECS[pid].monetizationHint }}
            </p>
            <small class="plat-card__note">{{ PLATFORM_SPECS[pid].note }}</small>
          </label>
        </div>
      </ElFormItem>

      <div class="grid-3">
        <ElFormItem label="变现与发行模式" style="grid-column: span 2">
          <ElSelect v-model="form.monetizationModel" style="width: 100%">
            <ElOption
              v-for="opt in monetizationOptions"
              :key="opt.value"
              :label="opt.label"
              :value="opt.value"
            />
          </ElSelect>
        </ElFormItem>
        <ElFormItem label="计划全剧总集数">
          <ElInputNumber v-model="form.plannedTotalEpisodes" :min="1" :max="200" style="width: 100%" />
        </ElFormItem>
      </div>

      <div class="grid-2">
        <ElFormItem label="前 N 集免费引流（超出自动标为付费卡点）">
          <ElInputNumber v-model="form.freeEpisodeLimit" :min="0" :max="200" style="width: 100%" />
        </ElFormItem>
        <ElFormItem label="微短剧备案号 / 登记号（选填）">
          <ElInput v-model="form.filingNumber" maxlength="80" placeholder="如：（京）网微剧备字〔2026〕第 xxxx 号" />
        </ElFormItem>
      </div>

      <ElFormItem label="全剧宣发一句话卖点">
        <ElInput
          v-model="form.promoTagline"
          maxlength="160"
          placeholder="用于封面副标与平台简介的一句话钩子"
        />
      </ElFormItem>

      <ElFormItem label="默认宣发话题标签（空格分隔）">
        <ElInput
          v-model="form.defaultHashtagsText"
          placeholder="#断刀记 #古装悬疑短剧 #AI短剧"
        />
      </ElFormItem>
    </ElForm>

    <template #footer>
      <ElButton @click="emit('update:open', false)">取消</ElButton>
      <ElButton type="primary" :loading="saving" @click="onSubmit">保存发行配置</ElButton>
    </template>
  </ElDialog>
</template>

<style scoped lang="scss">
.platform-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 0.6rem;
  width: 100%;
}

.plat-card {
  display: flex;
  flex-direction: column;
  gap: 0.2rem;
  padding: 0.6rem 0.7rem;
  border: 1px solid var(--color-border);
  border-radius: var(--radius-md);
  background: var(--color-bg-canvas);
  cursor: pointer;
  transition:
    border-color 0.15s var(--ease-soft),
    background-color 0.15s var(--ease-soft);
}

.plat-card--active {
  border-color: var(--color-brand);
  background: var(--color-brand-soft);
}

.plat-card__name {
  display: inline-flex;
  align-items: center;
  gap: 0.35rem;
  font-size: 0.84rem;
  font-weight: 700;
  color: var(--color-text-primary);
}

.plat-card__meta {
  font-size: 0.72rem;
  font-weight: 600;
  color: var(--color-text-secondary);
}

.plat-card__note {
  font-size: 0.7rem;
  line-height: 1.4;
  color: var(--color-text-secondary);
}

.grid-2 {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 0 0.8rem;
}

.grid-3 {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 0 0.8rem;
}

@media (max-width: 600px) {
  .platform-grid,
  .grid-2,
  .grid-3 {
    grid-template-columns: minmax(0, 1fr);
  }
}
</style>

<script setup lang="ts">
/**
 * 写作台作者级「模型与存储」配置中心（/settings）：
 * 1. 按作者账号独立配置文本大模型（LLM）、AI 生图引擎与自定义对象存储（七牛云 Kodo / 通用 S3）；
 * 2. 所有密钥经后端 AES-GCM 加密入库，页面仅展示脱敏掩码；未开启自定义时自动回退系统默认；
 * 3. 支持保存前一键测试连通性与按模块/一键恢复系统默认，立即生效无需重启服务。
 */
import { computed, onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { Icon } from '@iconify/vue'
import {
  ElAlert,
  ElButton,
  ElCheckbox,
  ElDivider,
  ElForm,
  ElFormItem,
  ElInput,
  ElInputNumber,
  ElMessage,
  ElOption,
  ElPopconfirm,
  ElSegmented,
  ElSelect,
  ElSwitch,
  ElTabPane,
  ElTabs,
  ElTag,
} from 'element-plus'
import {
  fetchAiSettings,
  resetAiSettings,
  saveAiSettings,
  testAiSettings,
  type ScribeAiSettingsSaveRequest,
  type ScribeAiSettingsVO,
  type ScribeAiTestResultVO,
  type SettingsSection,
  type StorageMode,
  type TestTarget,
} from '../../api/settings'
import { isMockMode, MOCK_TOKEN, setMockMode } from '../../api/mock'
import { useAuthStore } from '../../stores/auth'

const router = useRouter()
const authStore = useAuthStore()

const loading = ref(true)
const savingSection = ref<SettingsSection | null>(null)
const testingTarget = ref<TestTarget | null>(null)
const resettingSection = ref<SettingsSection | null>(null)
const activeTab = ref<'llm' | 'image' | 'storage'>('llm')
const serverData = ref<ScribeAiSettingsVO | null>(null)

const testResults = reactive<Record<TestTarget, ScribeAiTestResultVO | null>>({
  llm: null,
  image: null,
  storage: null,
})

const form = reactive({
  // 文本大模型
  llmEnabled: false,
  llmProvider: 'openai',
  llmBaseUrl: '',
  llmApiKey: '',
  clearLlmApiKey: false,
  llmModel: '',
  llmTemperature: 0.7,
  llmMaxTokens: 4096,
  llmTimeoutMs: 120000,

  // AI 生图引擎
  imageEnabled: false,
  imageProvider: 'rova',
  imageBaseUrl: '',
  imageApiKey: '',
  clearImageApiKey: false,
  imageModel: '',
  imageDefaultSize: '1024x1792',
  imageTimeoutMs: 240000,

  // 对象存储
  storageMode: 'system' as StorageMode,
  storageEndpoint: '',
  storageRegion: 'z0',
  storageBucket: '',
  storageAccessKey: '',
  clearStorageAccessKey: false,
  storageSecretKey: '',
  clearStorageSecretKey: false,
  storagePublicDomain: '',
  storagePathPrefix: 'scribe',
})

const llmProviderOptions = [
  { label: 'OpenAI 兼容（Geek2API / 中转 / 官方）', value: 'openai' },
  { label: 'DeepSeek', value: 'deepseek' },
  { label: '自定义 OpenAI 兼容网关', value: 'custom' },
]

const imageProviderOptions = [
  { label: 'Rova Chat（推荐 · OpenAI Images 兼容）', value: 'rova' },
  { label: 'OpenAI Images 官方 / 中转', value: 'openai' },
  { label: '自定义生图网关', value: 'custom' },
]

const imageSizeOptions = [
  { label: '1024x1792 · 9:16 竖屏短剧（推荐）', value: '1024x1792' },
  { label: '1792x1024 · 16:9 横屏电影', value: '1792x1024' },
  { label: '896x1152 · 3:4 封面 / 定妆', value: '896x1152' },
  { label: '1024x1024 · 1:1 头像 / 图标', value: '1024x1024' },
]

const storageModeOptions = [
  { label: '系统默认 MinIO', value: 'system' },
  { label: '七牛云 Kodo', value: 'qiniu' },
  { label: '通用 S3 (COS / OSS / R2 / MinIO)', value: 's3' },
]

const qiniuRegionOptions = [
  { label: '华东-浙江 (z0)', value: 'z0', host: 'https://up-z0.qiniup.com' },
  { label: '华东-浙江2 (cn-east-2)', value: 'cn-east-2', host: 'https://up-cn-east-2.qiniup.com' },
  { label: '华北-河北 (z1)', value: 'z1', host: 'https://up-z1.qiniup.com' },
  { label: '华南-广东 (z2)', value: 'z2', host: 'https://up-z2.qiniup.com' },
  { label: '北美 (na0)', value: 'na0', host: 'https://up-na0.qiniup.com' },
  { label: '东南亚 (as0)', value: 'as0', host: 'https://up-as0.qiniup.com' },
]

const llmPresets = [
  { label: 'Geek2API', provider: 'openai', baseUrl: 'https://www.geek2api.com/v1', model: 'gpt-4o-mini' },
  { label: 'DeepSeek', provider: 'deepseek', baseUrl: 'https://api.deepseek.com/v1', model: 'deepseek-chat' },
  { label: 'OpenAI 官方', provider: 'openai', baseUrl: 'https://api.openai.com/v1', model: 'gpt-4o-mini' },
  { label: '通义千问兼容', provider: 'custom', baseUrl: 'https://dashscope.aliyuncs.com/compatible-mode/v1', model: 'qwen-plus' },
]

const imagePresets = [
  { label: 'Rova Chat', provider: 'rova', baseUrl: 'https://api.rova.chat/v1', model: '', size: '1024x1792' },
  { label: 'OpenAI Images', provider: 'openai', baseUrl: 'https://api.openai.com/v1', model: 'gpt-image-1', size: '1024x1536' },
]

const s3Presets = [
  { label: 'Cloudflare R2', endpoint: 'https://<account-id>.r2.cloudflarestorage.com', region: 'auto' },
  { label: '阿里云 OSS', endpoint: 'https://oss-cn-beijing.aliyuncs.com', region: 'oss-cn-beijing' },
  { label: '腾讯云 COS', endpoint: 'https://cos.ap-beijing.myqcloud.com', region: 'ap-beijing' },
  { label: '本地 / 自建 MinIO', endpoint: 'http://127.0.0.1:9000', region: 'us-east-1' },
]

const syncFormFromServer = (vo: ScribeAiSettingsVO) => {
  serverData.value = vo
  form.llmEnabled = Boolean(vo.llmEnabled)
  form.llmProvider = vo.llmProvider || 'openai'
  form.llmBaseUrl = vo.llmBaseUrl || ''
  form.llmApiKey = ''
  form.clearLlmApiKey = false
  form.llmModel = vo.llmModel || ''
  form.llmTemperature = vo.llmTemperature ?? 0.7
  form.llmMaxTokens = vo.llmMaxTokens ?? 4096
  form.llmTimeoutMs = vo.llmTimeoutMs ?? 120000

  form.imageEnabled = Boolean(vo.imageEnabled)
  form.imageProvider = vo.imageProvider || 'rova'
  form.imageBaseUrl = vo.imageBaseUrl || ''
  form.imageApiKey = ''
  form.clearImageApiKey = false
  form.imageModel = vo.imageModel || ''
  form.imageDefaultSize = vo.imageDefaultSize || '1024x1792'
  form.imageTimeoutMs = vo.imageTimeoutMs ?? 240000

  form.storageMode = vo.storageMode || 'system'
  form.storageEndpoint = vo.storageEndpoint || ''
  form.storageRegion = vo.storageRegion || (vo.storageMode === 'qiniu' ? 'z0' : '')
  form.storageBucket = vo.storageBucket || ''
  form.storageAccessKey = ''
  form.clearStorageAccessKey = false
  form.storageSecretKey = ''
  form.clearStorageSecretKey = false
  form.storagePublicDomain = vo.storagePublicDomain || ''
  form.storagePathPrefix = vo.storagePathPrefix || 'scribe'
}

const loadSettings = async () => {
  loading.value = true
  try {
    const data = await fetchAiSettings()
    syncFormFromServer(data)
  } catch (err) {
    ElMessage.error(err instanceof Error ? err.message : '加载配置失败')
  } finally {
    loading.value = false
  }
}

onMounted(() => {
  void loadSettings()
})

const switchToRealBackend = async () => {
  setMockMode(false)
  if (authStore.token === MOCK_TOKEN) {
    authStore.logout()
  }
  await router.push('/login?redirect=/settings')
}

const applyLlmPreset = (preset: (typeof llmPresets)[number]) => {
  form.llmEnabled = true
  form.llmProvider = preset.provider
  form.llmBaseUrl = preset.baseUrl
  form.llmModel = preset.model
  ElMessage.success(`已填入 ${preset.label} 模板，请填写 API Key 后测试或保存`)
}

const applyImagePreset = (preset: (typeof imagePresets)[number]) => {
  form.imageEnabled = true
  form.imageProvider = preset.provider
  form.imageBaseUrl = preset.baseUrl
  form.imageModel = preset.model
  form.imageDefaultSize = preset.size
  ElMessage.success(`已填入 ${preset.label} 模板，请填写 API Key 后测试或保存`)
}

const applyS3Preset = (preset: (typeof s3Presets)[number]) => {
  form.storageMode = 's3'
  form.storageEndpoint = preset.endpoint
  form.storageRegion = preset.region
  ElMessage.success(`已填入 ${preset.label} 端点模板`)
}

const currentQiniuDefaultHost = computed(() => {
  const matched = qiniuRegionOptions.find((item) => item.value === form.storageRegion)
  return matched?.host ?? 'https://up-z0.qiniup.com'
})

const buildLlmPayload = (): ScribeAiSettingsSaveRequest => ({
  llmEnabled: form.llmEnabled,
  llmProvider: form.llmProvider,
  llmBaseUrl: form.llmBaseUrl.trim(),
  llmApiKey: form.llmApiKey.trim() || undefined,
  clearLlmApiKey: form.clearLlmApiKey,
  llmModel: form.llmModel.trim(),
  llmTemperature: form.llmTemperature,
  llmMaxTokens: form.llmMaxTokens,
  llmTimeoutMs: form.llmTimeoutMs,
})

const buildImagePayload = (): ScribeAiSettingsSaveRequest => ({
  imageEnabled: form.imageEnabled,
  imageProvider: form.imageProvider,
  imageBaseUrl: form.imageBaseUrl.trim(),
  imageApiKey: form.imageApiKey.trim() || undefined,
  clearImageApiKey: form.clearImageApiKey,
  imageModel: form.imageModel.trim(),
  imageDefaultSize: form.imageDefaultSize.trim(),
  imageTimeoutMs: form.imageTimeoutMs,
})

const buildStoragePayload = (): ScribeAiSettingsSaveRequest => ({
  storageMode: form.storageMode,
  storageEndpoint: form.storageEndpoint.trim(),
  storageRegion: form.storageRegion.trim(),
  storageBucket: form.storageBucket.trim(),
  storageAccessKey: form.storageAccessKey.trim() || undefined,
  clearStorageAccessKey: form.clearStorageAccessKey,
  storageSecretKey: form.storageSecretKey.trim() || undefined,
  clearStorageSecretKey: form.clearStorageSecretKey,
  storagePublicDomain: form.storagePublicDomain.trim(),
  storagePathPrefix: form.storagePathPrefix.trim() || 'scribe',
})

const saveSection = async (section: 'llm' | 'image' | 'storage') => {
  savingSection.value = section
  try {
    const payload =
      section === 'llm'
        ? buildLlmPayload()
        : section === 'image'
          ? buildImagePayload()
          : buildStoragePayload()
    const updated = await saveAiSettings(payload)
    syncFormFromServer(updated)
    const labelMap = {
      llm: '文本大模型配置',
      image: 'AI 生图引擎配置',
      storage: '对象存储配置',
    }
    ElMessage.success(`${labelMap[section]}已保存并立即生效`)
  } catch (err) {
    ElMessage.error(err instanceof Error ? err.message : '保存配置失败')
  } finally {
    savingSection.value = null
  }
}

const runTest = async (target: TestTarget) => {
  testingTarget.value = target
  testResults[target] = null
  try {
    const base =
      target === 'llm'
        ? buildLlmPayload()
        : target === 'image'
          ? buildImagePayload()
          : buildStoragePayload()
    const res = await testAiSettings({ ...base, target })
    testResults[target] = res
    if (res.ok) {
      ElMessage.success(res.message)
    } else {
      ElMessage.warning(res.message)
    }
  } catch (err) {
    const msg = err instanceof Error ? err.message : '连通性测试失败'
    testResults[target] = {
      target,
      ok: false,
      latencyMs: 0,
      message: msg,
      detail: null,
    }
    ElMessage.error(msg)
  } finally {
    testingTarget.value = null
  }
}

const handleReset = async (section: SettingsSection) => {
  resettingSection.value = section
  try {
    const updated = await resetAiSettings(section)
    syncFormFromServer(updated)
    if (section === 'all') {
      testResults.llm = null
      testResults.image = null
      testResults.storage = null
    } else {
      testResults[section] = null
    }
    ElMessage.success(section === 'all' ? '已全部恢复系统默认配置' : '已恢复系统默认配置')
  } catch (err) {
    ElMessage.error(err instanceof Error ? err.message : '恢复默认配置失败')
  } finally {
    resettingSection.value = null
  }
}

const llmSourceBadge = computed(() => {
  const src = serverData.value?.llmEffectiveSource ?? 'none'
  if (src === 'custom') return { text: '作者自定义', type: 'primary' as const }
  if (src === 'system') return { text: '系统默认', type: 'success' as const }
  return { text: '未配置', type: 'info' as const }
})

const imageSourceBadge = computed(() => {
  const src = serverData.value?.imageEffectiveSource ?? 'none'
  if (src === 'custom') return { text: '作者自定义', type: 'primary' as const }
  if (src === 'system') return { text: '系统默认', type: 'success' as const }
  return { text: '未配置', type: 'info' as const }
})

const storageSourceBadge = computed(() => {
  const src = serverData.value?.storageEffectiveSource ?? 'inline'
  if (src === 'qiniu') return { text: '七牛云 Kodo', type: 'primary' as const }
  if (src === 's3') return { text: '自定义 S3', type: 'primary' as const }
  if (src === 'system') return { text: '系统 MinIO', type: 'success' as const }
  return { text: '本地内联降级', type: 'warning' as const }
})

const llmActiveSummary = computed(() => {
  const vo = serverData.value
  if (!vo) return '加载中…'
  if (vo.llmEffectiveSource === 'custom') {
    return `${vo.llmModel || '未填模型'} · ${vo.llmBaseUrl || ''}`
  }
  const sys = vo.systemDefaults
  if (sys?.llmAvailable) {
    return `${sys.llmModel || '默认模型'} · ${sys.llmBaseUrl || sys.llmProvider || '系统默认'}`
  }
  return '当前未配置可用文本模型'
})

const imageActiveSummary = computed(() => {
  const vo = serverData.value
  if (!vo) return '加载中…'
  if (vo.imageEffectiveSource === 'custom') {
    return `${vo.imageProvider || 'custom'} · ${vo.imageDefaultSize || '1024x1792'} · ${vo.imageBaseUrl || ''}`
  }
  const sys = vo.systemDefaults
  if (sys?.imageAvailable) {
    return `${sys.imageProvider || 'rova'} · ${sys.imageDefaultSize || '1024x1792'} · ${sys.imageBaseUrl || ''}`
  }
  return '当前未配置可用生图引擎'
})

const storageActiveSummary = computed(() => {
  const vo = serverData.value
  if (!vo) return '加载中…'
  if (vo.storageEffectiveSource === 'qiniu') {
    return `空间 ${vo.storageBucket || '-'} · ${vo.storagePublicDomain || '请填写访问域名'}`
  }
  if (vo.storageEffectiveSource === 's3') {
    return `桶 ${vo.storageBucket || '-'} · ${vo.storagePublicDomain || vo.storageEndpoint || ''}`
  }
  if (vo.storageEffectiveSource === 'system') {
    return `系统公共桶 ${vo.systemDefaults?.storageBucket || 'public'}`
  }
  return '未启用系统 MinIO，图片将降级为内联 DataURI（建议配置七牛云或 S3）'
})
</script>

<template>
  <div class="settings-page">
    <header class="page-head">
      <div class="page-head__titles">
        <div class="page-head__eyebrow">
          <Icon icon="lucide:sliders-horizontal" />
          <span>作者级 BYOK 配置</span>
        </div>
        <h1>模型与存储</h1>
        <p class="page-head__sub">
          为当前账号独立配置文本大模型、AI 生图引擎与对象存储；所有 API Key 与密钥均经 AES-GCM 加密入库，关闭自定义即自动回退系统默认。
        </p>
      </div>

      <div class="page-head__actions">
        <ElButton :loading="loading" @click="loadSettings">
          <Icon icon="lucide:refresh-cw" class="btn-ico" />
          刷新状态
        </ElButton>
        <ElPopconfirm
          title="确认清空全部自定义配置并恢复系统默认？"
          confirm-button-text="确认恢复"
          cancel-button-text="取消"
          width="280"
          @confirm="handleReset('all')"
        >
          <template #reference>
            <ElButton type="danger" plain :loading="resettingSection === 'all'">
              <Icon icon="lucide:rotate-ccw" class="btn-ico" />
              全部恢复默认
            </ElButton>
          </template>
        </ElPopconfirm>
      </div>
    </header>

    <ElAlert
      v-if="isMockMode"
      type="warning"
      show-icon
      :closable="false"
      class="mock-banner"
      title="当前处于前端 Mock 演示模式"
    >
      <template #default>
        <div class="mock-banner__body">
          <span>配置仅保存在浏览器本地存储，不会写入后端数据库或发起真实网络探测。</span>
          <ElButton size="small" type="primary" plain @click="switchToRealBackend">
            切换到真实后端
          </ElButton>
        </div>
      </template>
    </ElAlert>

    <!-- 当前生效来源总览 -->
    <section class="status-grid" aria-label="当前实际生效状态">
      <article
        :class="['status-card', { 'status-card--active': activeTab === 'llm' }]"
        @click="activeTab = 'llm'"
      >
        <div class="status-card__top">
          <span class="status-card__title">
            <Icon icon="lucide:sparkles" />
            文本大模型
          </span>
          <ElTag :type="llmSourceBadge.type" size="small" effect="light">
            {{ llmSourceBadge.text }}
          </ElTag>
        </div>
        <p class="status-card__summary" :title="llmActiveSummary">{{ llmActiveSummary }}</p>
      </article>

      <article
        :class="['status-card', { 'status-card--active': activeTab === 'image' }]"
        @click="activeTab = 'image'"
      >
        <div class="status-card__top">
          <span class="status-card__title">
            <Icon icon="lucide:image" />
            AI 生图引擎
          </span>
          <ElTag :type="imageSourceBadge.type" size="small" effect="light">
            {{ imageSourceBadge.text }}
          </ElTag>
        </div>
        <p class="status-card__summary" :title="imageActiveSummary">{{ imageActiveSummary }}</p>
      </article>

      <article
        :class="['status-card', { 'status-card--active': activeTab === 'storage' }]"
        @click="activeTab = 'storage'"
      >
        <div class="status-card__top">
          <span class="status-card__title">
            <Icon icon="lucide:hard-drive" />
            对象存储
          </span>
          <ElTag :type="storageSourceBadge.type" size="small" effect="light">
            {{ storageSourceBadge.text }}
          </ElTag>
        </div>
        <p class="status-card__summary" :title="storageActiveSummary">{{ storageActiveSummary }}</p>
      </article>
    </section>

    <!-- 三大配置标签页 -->
    <section class="panel">
      <ElTabs v-model="activeTab" class="settings-tabs">
        <!-- Tab 1: 文本大模型 -->
        <ElTabPane name="llm">
          <template #label>
            <span class="tab-label">
              <Icon icon="lucide:sparkles" />
              文本大模型
            </span>
          </template>

          <div class="section-head">
            <div class="section-head__info">
              <h2>写作辅助 · 记忆提炼 · 分镜脚本文本模型</h2>
              <p>兼容所有 OpenAI Chat Completions 协议（如 Geek2API、DeepSeek、OpenAI、通义千问兼容模式等）。</p>
            </div>
            <div class="section-head__switch">
              <span class="switch-caption">{{ form.llmEnabled ? '使用自定义文本模型' : '使用系统默认' }}</span>
              <ElSwitch v-model="form.llmEnabled" />
            </div>
          </div>

          <div class="preset-bar">
            <span class="preset-bar__label">快捷填充模板：</span>
            <ElButton
              v-for="preset in llmPresets"
              :key="preset.label"
              size="small"
              plain
              @click="applyLlmPreset(preset)"
            >
              {{ preset.label }}
            </ElButton>
          </div>

          <ElForm label-position="top" class="cfg-form">
            <div class="form-row form-row--2">
              <ElFormItem label="服务商类型">
                <ElSelect v-model="form.llmProvider" style="width: 100%">
                  <ElOption
                    v-for="opt in llmProviderOptions"
                    :key="opt.value"
                    :label="opt.label"
                    :value="opt.value"
                  />
                </ElSelect>
              </ElFormItem>

              <ElFormItem label="模型名称（Model）">
                <ElInput
                  v-model="form.llmModel"
                  placeholder="例如：gpt-4o-mini、deepseek-chat、claude-sonnet-4-5"
                  clearable
                />
              </ElFormItem>
            </div>

            <ElFormItem label="API 根地址（Base URL，含 /v1）">
              <ElInput
                v-model="form.llmBaseUrl"
                placeholder="例如：https://www.geek2api.com/v1"
                clearable
              />
            </ElFormItem>

            <ElFormItem label="API Key（加密存储，不回显明文）">
              <div class="secret-field">
                <ElInput
                  v-model="form.llmApiKey"
                  type="password"
                  show-password
                  autocomplete="off"
                  :disabled="form.clearLlmApiKey"
                  :placeholder="
                    serverData?.llmHasApiKey
                      ? `已保存：${serverData.llmApiKeyMask || '****'}（留空则保留原密钥）`
                      : '请输入 sk-... 密钥'
                  "
                />
                <ElCheckbox v-if="serverData?.llmHasApiKey" v-model="form.clearLlmApiKey">
                  清空已保存密钥
                </ElCheckbox>
              </div>
            </ElFormItem>

            <ElDivider content-position="left">推理参数</ElDivider>

            <div class="form-row form-row--3">
              <ElFormItem label="采样温度（Temperature）">
                <ElInputNumber
                  v-model="form.llmTemperature"
                  :min="0"
                  :max="2"
                  :step="0.1"
                  :precision="2"
                  style="width: 100%"
                />
              </ElFormItem>

              <ElFormItem label="最大输出 Token">
                <ElInputNumber
                  v-model="form.llmMaxTokens"
                  :min="128"
                  :max="65536"
                  :step="256"
                  style="width: 100%"
                />
              </ElFormItem>

              <ElFormItem label="请求超时（毫秒）">
                <ElInputNumber
                  v-model="form.llmTimeoutMs"
                  :min="5000"
                  :max="300000"
                  :step="5000"
                  style="width: 100%"
                />
              </ElFormItem>
            </div>
          </ElForm>

          <ElAlert
            v-if="testResults.llm"
            :type="testResults.llm.ok ? 'success' : 'error'"
            show-icon
            closable
            class="test-alert"
            :title="`${testResults.llm.message}${testResults.llm.latencyMs ? ` · 耗时 ${testResults.llm.latencyMs}ms` : ''}`"
            :description="testResults.llm.detail || undefined"
            @close="testResults.llm = null"
          />

          <div class="section-foot">
            <div class="section-foot__left">
              <ElButton :loading="testingTarget === 'llm'" @click="runTest('llm')">
                <Icon icon="lucide:plug-zap" class="btn-ico" />
                测试文本模型连接
              </ElButton>
              <ElPopconfirm
                title="清空自定义文本大模型配置并回退系统默认？"
                confirm-button-text="确认恢复"
                cancel-button-text="取消"
                @confirm="handleReset('llm')"
              >
                <template #reference>
                  <ElButton text type="danger" :loading="resettingSection === 'llm'">
                    恢复系统默认
                  </ElButton>
                </template>
              </ElPopconfirm>
            </div>

            <ElButton type="primary" :loading="savingSection === 'llm'" @click="saveSection('llm')">
              <Icon icon="lucide:save" class="btn-ico" />
              保存文本模型配置
            </ElButton>
          </div>
        </ElTabPane>

        <!-- Tab 2: AI 生图引擎 -->
        <ElTabPane name="image">
          <template #label>
            <span class="tab-label">
              <Icon icon="lucide:image" />
              AI 生图引擎
            </span>
          </template>

          <div class="section-head">
            <div class="section-head__info">
              <h2>人物视觉定妆 · 场景道具参考图 · 分镜首帧生图</h2>
              <p>兼容 OpenAI <code>/images/generations</code> 与 <code>/images/edits</code>（带参考图垫图）协议。</p>
            </div>
            <div class="section-head__switch">
              <span class="switch-caption">{{ form.imageEnabled ? '使用自定义生图引擎' : '使用系统默认' }}</span>
              <ElSwitch v-model="form.imageEnabled" />
            </div>
          </div>

          <div class="preset-bar">
            <span class="preset-bar__label">快捷填充模板：</span>
            <ElButton
              v-for="preset in imagePresets"
              :key="preset.label"
              size="small"
              plain
              @click="applyImagePreset(preset)"
            >
              {{ preset.label }}
            </ElButton>
          </div>

          <ElForm label-position="top" class="cfg-form">
            <div class="form-row form-row--2">
              <ElFormItem label="生图服务商">
                <ElSelect v-model="form.imageProvider" style="width: 100%">
                  <ElOption
                    v-for="opt in imageProviderOptions"
                    :key="opt.value"
                    :label="opt.label"
                    :value="opt.value"
                  />
                </ElSelect>
              </ElFormItem>

              <ElFormItem label="生图模型名称（可选，留空由上游决定）">
                <ElInput
                  v-model="form.imageModel"
                  placeholder="Rova Chat 可留空；OpenAI 可填 gpt-image-1"
                  clearable
                />
              </ElFormItem>
            </div>

            <ElFormItem label="生图 API 根地址（Base URL，含 /v1）">
              <ElInput
                v-model="form.imageBaseUrl"
                placeholder="例如：https://api.rova.chat/v1"
                clearable
              />
            </ElFormItem>

            <ElFormItem label="API Key（加密存储，不回显明文）">
              <div class="secret-field">
                <ElInput
                  v-model="form.imageApiKey"
                  type="password"
                  show-password
                  autocomplete="off"
                  :disabled="form.clearImageApiKey"
                  :placeholder="
                    serverData?.imageHasApiKey
                      ? `已保存：${serverData.imageApiKeyMask || '****'}（留空则保留原密钥）`
                      : '请输入生图 API Key'
                  "
                />
                <ElCheckbox v-if="serverData?.imageHasApiKey" v-model="form.clearImageApiKey">
                  清空已保存密钥
                </ElCheckbox>
              </div>
            </ElFormItem>

            <div class="form-row form-row--2">
              <ElFormItem label="默认画面尺寸">
                <ElSelect
                  v-model="form.imageDefaultSize"
                  filterable
                  allow-create
                  default-first-option
                  style="width: 100%"
                >
                  <ElOption
                    v-for="opt in imageSizeOptions"
                    :key="opt.value"
                    :label="opt.label"
                    :value="opt.value"
                  />
                </ElSelect>
              </ElFormItem>

              <ElFormItem label="生图超时（毫秒，建议 ≥ 120000）">
                <ElInputNumber
                  v-model="form.imageTimeoutMs"
                  :min="10000"
                  :max="300000"
                  :step="10000"
                  style="width: 100%"
                />
              </ElFormItem>
            </div>
          </ElForm>

          <ElAlert
            v-if="testResults.image"
            :type="testResults.image.ok ? 'success' : 'error'"
            show-icon
            closable
            class="test-alert"
            :title="`${testResults.image.message}${testResults.image.latencyMs ? ` · 耗时 ${testResults.image.latencyMs}ms` : ''}`"
            :description="testResults.image.detail || undefined"
            @close="testResults.image = null"
          />

          <div class="section-foot">
            <div class="section-foot__left">
              <ElButton :loading="testingTarget === 'image'" @click="runTest('image')">
                <Icon icon="lucide:plug-zap" class="btn-ico" />
                测试生图连通性（不扣额度）
              </ElButton>
              <ElPopconfirm
                title="清空自定义生图配置并回退系统默认？"
                confirm-button-text="确认恢复"
                cancel-button-text="取消"
                @confirm="handleReset('image')"
              >
                <template #reference>
                  <ElButton text type="danger" :loading="resettingSection === 'image'">
                    恢复系统默认
                  </ElButton>
                </template>
              </ElPopconfirm>
            </div>

            <ElButton type="primary" :loading="savingSection === 'image'" @click="saveSection('image')">
              <Icon icon="lucide:save" class="btn-ico" />
              保存生图配置
            </ElButton>
          </div>
        </ElTabPane>

        <!-- Tab 3: 对象存储 -->
        <ElTabPane name="storage">
          <template #label>
            <span class="tab-label">
              <Icon icon="lucide:hard-drive" />
              对象存储（七牛云 / S3）
            </span>
          </template>

          <div class="section-head">
            <div class="section-head__info">
              <h2>定妆图 · 分镜首帧 · 短剧视频上传存储目标</h2>
              <p>配置自己的七牛云 Kodo 或 S3 兼容存储后，通过前端上传与 MCP <code>upload_storyboard_media</code> 上传的媒体都将直传你的存储空间。</p>
            </div>
          </div>

          <div class="storage-mode-bar">
            <ElSegmented v-model="form.storageMode" :options="storageModeOptions" />
          </div>

          <!-- 模式 A：系统默认 -->
          <div v-if="form.storageMode === 'system'" class="system-storage-box">
            <ElAlert
              type="info"
              show-icon
              :closable="false"
              :title="
                serverData?.systemDefaults?.storageAvailable
                  ? `当前使用系统默认 MinIO 对象存储（公开桶：${serverData.systemDefaults.storageBucket || 'public'}）`
                  : '当前本地环境未开启系统 MinIO，图片将自动降级为内联 DataURI，视频无法上传'
              "
              description="如需直传到七牛云、阿里云 OSS、腾讯云 COS、Cloudflare R2 或自建 MinIO，请在上方切换对应模式。"
            />
          </div>

          <!-- 模式 B：七牛云 Kodo -->
          <ElForm v-else-if="form.storageMode === 'qiniu'" label-position="top" class="cfg-form">
            <div class="form-row form-row--2">
              <ElFormItem label="存储区域（Region）">
                <ElSelect v-model="form.storageRegion" style="width: 100%">
                  <ElOption
                    v-for="opt in qiniuRegionOptions"
                    :key="opt.value"
                    :label="opt.label"
                    :value="opt.value"
                  />
                </ElSelect>
              </ElFormItem>

              <ElFormItem label="空间名称（Bucket）">
                <ElInput v-model="form.storageBucket" placeholder="例如：nebula-scribe-media" clearable />
              </ElFormItem>
            </div>

            <div class="form-row form-row--2">
              <ElFormItem label="公开访问域名（含 http:// 或 https://）">
                <ElInput
                  v-model="form.storagePublicDomain"
                  placeholder="例如：https://media.yourdomain.com 或测试域名"
                  clearable
                />
              </ElFormItem>

              <ElFormItem label="上传端点（可选，留空按区域自动匹配）">
                <ElInput
                  v-model="form.storageEndpoint"
                  :placeholder="`默认：${currentQiniuDefaultHost}`"
                  clearable
                />
              </ElFormItem>
            </div>

            <div class="form-row form-row--2">
              <ElFormItem label="AccessKey（AK，加密存储）">
                <div class="secret-field">
                  <ElInput
                    v-model="form.storageAccessKey"
                    type="password"
                    show-password
                    autocomplete="off"
                    :disabled="form.clearStorageAccessKey"
                    :placeholder="
                      serverData?.storageHasAccessKey
                        ? `已保存：${serverData.storageAccessKeyMask || '****'}（留空保留）`
                        : '请输入七牛云 AccessKey'
                    "
                  />
                  <ElCheckbox v-if="serverData?.storageHasAccessKey" v-model="form.clearStorageAccessKey">
                    清空 AK
                  </ElCheckbox>
                </div>
              </ElFormItem>

              <ElFormItem label="SecretKey（SK，加密存储）">
                <div class="secret-field">
                  <ElInput
                    v-model="form.storageSecretKey"
                    type="password"
                    show-password
                    autocomplete="off"
                    :disabled="form.clearStorageSecretKey"
                    :placeholder="
                      serverData?.storageHasSecretKey
                        ? `已保存：${serverData.storageSecretKeyMask || '****'}（留空保留）`
                        : '请输入七牛云 SecretKey'
                    "
                  />
                  <ElCheckbox v-if="serverData?.storageHasSecretKey" v-model="form.clearStorageSecretKey">
                    清空 SK
                  </ElCheckbox>
                </div>
              </ElFormItem>
            </div>

            <ElFormItem label="对象路径前缀">
              <ElInput v-model="form.storagePathPrefix" placeholder="默认：scribe" clearable style="max-width: 320px" />
            </ElFormItem>
          </ElForm>

          <!-- 模式 C：通用 S3 -->
          <div v-else>
            <div class="preset-bar">
              <span class="preset-bar__label">常见 S3 服务模板：</span>
              <ElButton
                v-for="preset in s3Presets"
                :key="preset.label"
                size="small"
                plain
                @click="applyS3Preset(preset)"
              >
                {{ preset.label }}
              </ElButton>
            </div>

            <ElForm label-position="top" class="cfg-form">
              <div class="form-row form-row--2">
                <ElFormItem label="S3 Endpoint（含 http:// 或 https://）">
                  <ElInput
                    v-model="form.storageEndpoint"
                    placeholder="例如：https://oss-cn-beijing.aliyuncs.com"
                    clearable
                  />
                </ElFormItem>

                <ElFormItem label="区域 Region（可选）">
                  <ElInput v-model="form.storageRegion" placeholder="例如：us-east-1 / auto / ap-beijing" clearable />
                </ElFormItem>
              </div>

              <div class="form-row form-row--2">
                <ElFormItem label="存储桶名称（Bucket）">
                  <ElInput v-model="form.storageBucket" placeholder="请输入 Bucket 名称" clearable />
                </ElFormItem>

                <ElFormItem label="公开访问域名（可选，推荐填 CDN 域名）">
                  <ElInput
                    v-model="form.storagePublicDomain"
                    placeholder="留空则默认按 Endpoint/Bucket 拼接"
                    clearable
                  />
                </ElFormItem>
              </div>

              <div class="form-row form-row--2">
                <ElFormItem label="AccessKey（加密存储）">
                  <div class="secret-field">
                    <ElInput
                      v-model="form.storageAccessKey"
                      type="password"
                      show-password
                      autocomplete="off"
                      :disabled="form.clearStorageAccessKey"
                      :placeholder="
                        serverData?.storageHasAccessKey
                          ? `已保存：${serverData.storageAccessKeyMask || '****'}（留空保留）`
                          : '请输入 S3 AccessKey'
                      "
                    />
                    <ElCheckbox v-if="serverData?.storageHasAccessKey" v-model="form.clearStorageAccessKey">
                      清空 AK
                    </ElCheckbox>
                  </div>
                </ElFormItem>

                <ElFormItem label="SecretKey（加密存储）">
                  <div class="secret-field">
                    <ElInput
                      v-model="form.storageSecretKey"
                      type="password"
                      show-password
                      autocomplete="off"
                      :disabled="form.clearStorageSecretKey"
                      :placeholder="
                        serverData?.storageHasSecretKey
                          ? `已保存：${serverData.storageSecretKeyMask || '****'}（留空保留）`
                          : '请输入 S3 SecretKey'
                      "
                    />
                    <ElCheckbox v-if="serverData?.storageHasSecretKey" v-model="form.clearStorageSecretKey">
                      清空 SK
                    </ElCheckbox>
                  </div>
                </ElFormItem>
              </div>

              <ElFormItem label="对象路径前缀">
                <ElInput v-model="form.storagePathPrefix" placeholder="默认：scribe" clearable style="max-width: 320px" />
              </ElFormItem>
            </ElForm>
          </div>

          <ElAlert
            v-if="testResults.storage"
            :type="testResults.storage.ok ? 'success' : 'error'"
            show-icon
            closable
            class="test-alert"
            :title="`${testResults.storage.message}${testResults.storage.latencyMs ? ` · 耗时 ${testResults.storage.latencyMs}ms` : ''}`"
            :description="testResults.storage.detail || undefined"
            @close="testResults.storage = null"
          />

          <div class="section-foot">
            <div class="section-foot__left">
              <ElButton :loading="testingTarget === 'storage'" @click="runTest('storage')">
                <Icon icon="lucide:plug-zap" class="btn-ico" />
                测试存储连通性
              </ElButton>
              <ElPopconfirm
                title="清空自定义对象存储并切回系统默认？"
                confirm-button-text="确认恢复"
                cancel-button-text="取消"
                @confirm="handleReset('storage')"
              >
                <template #reference>
                  <ElButton text type="danger" :loading="resettingSection === 'storage'">
                    恢复系统默认
                  </ElButton>
                </template>
              </ElPopconfirm>
            </div>

            <ElButton type="primary" :loading="savingSection === 'storage'" @click="saveSection('storage')">
              <Icon icon="lucide:save" class="btn-ico" />
              保存对象存储配置
            </ElButton>
          </div>
        </ElTabPane>
      </ElTabs>
    </section>
  </div>
</template>

<style scoped lang="scss">
.settings-page {
  max-width: 980px;
  margin: 0 auto;
  padding: 1.75rem clamp(1rem, 3vw, 2rem) 3.5rem;
  display: flex;
  flex-direction: column;
  gap: 1.25rem;
}

.page-head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 1rem;
  flex-wrap: wrap;
}

.page-head__titles {
  flex: 1;
  min-width: 260px;
}

.page-head__eyebrow {
  display: inline-flex;
  align-items: center;
  gap: 0.38rem;
  font-size: 0.78rem;
  font-weight: 600;
  color: var(--color-brand);
  margin-bottom: 0.35rem;
}

.page-head__titles h1 {
  margin: 0;
  font-family: var(--font-serif);
  font-size: 1.65rem;
  font-weight: 700;
  color: var(--color-text-primary);
}

.page-head__sub {
  margin: 0.45rem 0 0;
  font-size: 0.88rem;
  line-height: 1.6;
  color: var(--color-text-secondary);
}

.page-head__actions {
  display: flex;
  align-items: center;
  gap: 0.55rem;
  flex-shrink: 0;
}

.btn-ico {
  width: 0.95rem;
  height: 0.95rem;
  margin-right: 0.35rem;
}

.mock-banner__body {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 0.75rem;
  flex-wrap: wrap;
}

.status-grid {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 0.85rem;
}

.status-card {
  padding: 0.95rem 1.05rem;
  border: 1px solid var(--color-border);
  border-radius: var(--radius-lg);
  background: var(--color-bg-surface);
  cursor: pointer;
  transition:
    border-color 0.16s var(--ease-soft),
    box-shadow 0.16s var(--ease-soft),
    transform 0.16s var(--ease-soft);
}

.status-card:hover {
  border-color: var(--color-border-strong);
  box-shadow: var(--shadow-xs);
}

.status-card--active {
  border-color: var(--color-brand);
  box-shadow: 0 0 0 2px var(--color-brand-soft);
}

.status-card__top {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 0.5rem;
  margin-bottom: 0.5rem;
}

.status-card__title {
  display: inline-flex;
  align-items: center;
  gap: 0.42rem;
  font-size: 0.9rem;
  font-weight: 600;
  color: var(--color-text-primary);
}

.status-card__summary {
  margin: 0;
  font-size: 0.78rem;
  color: var(--color-text-secondary);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.panel {
  padding: 1.15rem 1.35rem 1.45rem;
  border: 1px solid var(--color-border);
  border-radius: var(--radius-lg);
  background: var(--color-bg-surface);
  box-shadow: var(--shadow-xs);
}

.tab-label {
  display: inline-flex;
  align-items: center;
  gap: 0.4rem;
}

.section-head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 1rem;
  flex-wrap: wrap;
  margin: 0.35rem 0 1rem;
}

.section-head__info h2 {
  margin: 0;
  font-size: 1rem;
  font-weight: 600;
  color: var(--color-text-primary);
}

.section-head__info p {
  margin: 0.3rem 0 0;
  font-size: 0.82rem;
  color: var(--color-text-secondary);
}

.section-head__info code {
  padding: 0.08rem 0.35rem;
  border-radius: var(--radius-sm);
  background: var(--color-bg-soft);
  font-size: 0.78rem;
}

.section-head__switch {
  display: inline-flex;
  align-items: center;
  gap: 0.6rem;
  padding: 0.35rem 0.75rem;
  border: 1px solid var(--color-border);
  border-radius: var(--radius-md);
  background: var(--color-bg-soft);
}

.switch-caption {
  font-size: 0.8rem;
  font-weight: 500;
  color: var(--color-text-primary);
}

.preset-bar {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 0.45rem;
  margin-bottom: 1.05rem;
  padding: 0.65rem 0.85rem;
  border-radius: var(--radius-md);
  background: var(--color-bg-soft);
}

.preset-bar__label {
  font-size: 0.78rem;
  color: var(--color-text-secondary);
  margin-right: 0.2rem;
}

.storage-mode-bar {
  margin-bottom: 1.1rem;
}

.system-storage-box {
  margin-bottom: 1rem;
}

.cfg-form {
  display: flex;
  flex-direction: column;
}

.form-row {
  display: grid;
  gap: 0 1rem;
}

.form-row--2 {
  grid-template-columns: repeat(2, minmax(0, 1fr));
}

.form-row--3 {
  grid-template-columns: repeat(3, minmax(0, 1fr));
}

.secret-field {
  display: flex;
  align-items: center;
  gap: 0.75rem;
  width: 100%;
}

.test-alert {
  margin: 0.75rem 0 0.25rem;
}

.section-foot {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 0.75rem;
  flex-wrap: wrap;
  margin-top: 1.2rem;
  padding-top: 1rem;
  border-top: 1px solid var(--color-border);
}

.section-foot__left {
  display: flex;
  align-items: center;
  gap: 0.5rem;
  flex-wrap: wrap;
}

@media (max-width: 760px) {
  .status-grid,
  .form-row--2,
  .form-row--3 {
    grid-template-columns: minmax(0, 1fr);
  }

  .secret-field {
    flex-direction: column;
    align-items: flex-start;
  }
}
</style>

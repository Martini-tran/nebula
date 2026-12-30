<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import {
  ElAlert,
  ElButton,
  ElCheckbox,
  ElDialog,
  ElDivider,
  ElForm,
  ElFormItem,
  ElInput,
  ElMessage,
  ElSegmented,
  ElTag,
  ElTooltip,
  type FormInstance,
  type FormRules,
  type InputInstance,
} from 'element-plus'
import { buildMockLoginResult, login, register } from '../../api/auth'
import { isMockMode, setMockMode } from '../../api/mock'
import BrandMark from '../../components/BrandMark.vue'
import SliderCaptcha from '../../components/SliderCaptcha.vue'
import { useAuthStore } from '../../stores/auth'
import { useThemeStore } from '../../stores/theme'
import type { CaptchaType } from '../../types/auth'
import { ApiError } from '../../utils/request'
import { THEME_PRESETS, type ThemeMode } from '../../utils/theme'

const LAST_USERNAME_KEY = 'nebula-scribe:last-username'
const TRUST_PREF_KEY = 'nebula-scribe:trust-device-pref'
const CAPTCHA_REQUIRED_CODE = 40104

const route = useRoute()
const router = useRouter()
const authStore = useAuthStore()
const themeStore = useThemeStore()

const formRef = ref<FormInstance>()
const usernameInputRef = ref<InputInstance>()
const passwordInputRef = ref<InputInstance>()

type AuthMode = 'login' | 'register'
const authMode = ref<AuthMode>(route.query.mode === 'register' ? 'register' : 'login')
const authModeOptions = [
  { label: '登录', value: 'login' },
  { label: '注册新账号', value: 'register' },
]

const form = reactive({
  username: '',
  nickname: '',
  password: '',
  confirmPassword: '',
})

const readTrustPref = (): boolean => {
  try {
    const raw = localStorage.getItem(TRUST_PREF_KEY)
    return raw === null ? true : raw === '1'
  } catch {
    return true
  }
}

const rememberUsername = ref(true)
/** 勾选后签发 30 天长会话 + 受信任设备凭证，后续自动保持登录无需反复输入密码 */
const trustDevice = ref(readTrustPref())
/** 仅在后端风控（连续输错触发 40104）时按需弹出滑块拼图，常规登录免验证码 */
const captchaOpen = ref(false)
const submitting = ref(false)
const errorMessage = ref('')

const rules: FormRules<typeof form> = {
  username: [
    { required: true, message: '请输入用户名', trigger: 'blur' },
    {
      validator: (_rule, value: string, cb) => {
        if (authMode.value === 'register' && value && (value.trim().length < 4 || value.trim().length > 32)) {
          cb(new Error('用户名长度需在 4~32 个字符之间'))
          return
        }
        cb()
      },
      trigger: 'blur',
    },
  ],
  password: [
    { required: true, message: '请输入密码', trigger: 'blur' },
    {
      validator: (_rule, value: string, cb) => {
        if (authMode.value === 'register' && value && (value.length < 6 || value.length > 64)) {
          cb(new Error('密码长度需在 6~64 个字符之间'))
          return
        }
        cb()
      },
      trigger: 'blur',
    },
  ],
  confirmPassword: [
    {
      validator: (_rule, value: string, cb) => {
        if (authMode.value !== 'register') {
          cb()
          return
        }
        if (!value) {
          cb(new Error('请再次输入密码'))
          return
        }
        if (value !== form.password) {
          cb(new Error('两次输入的密码不一致'))
          return
        }
        cb()
      },
      trigger: 'blur',
    },
  ],
}

const switchAuthMode = () => {
  errorMessage.value = ''
  formRef.value?.clearValidate()
}

const themeOptions = THEME_PRESETS.map((item) => ({
  label: item.label,
  value: item.id,
}))

const activeTheme = computed<ThemeMode>({
  get: () => themeStore.currentTheme,
  set: (value) => themeStore.apply(value),
})

/** 仅允许站内相对路径跳转，防止开放重定向 */
const redirectTarget = computed(() => {
  const raw = route.query.redirect
  return typeof raw === 'string' && raw.startsWith('/') && !raw.startsWith('//') ? raw : '/works'
})

const persistLoginPreferences = (name: string) => {
  try {
    if (rememberUsername.value && name) {
      localStorage.setItem(LAST_USERNAME_KEY, name)
    } else {
      localStorage.removeItem(LAST_USERNAME_KEY)
    }
    localStorage.setItem(TRUST_PREF_KEY, trustDevice.value ? '1' : '0')
  } catch {
    // 隐私模式下忽略本地存储异常
  }
}

const executeLogin = async (captcha?: { captchaType: CaptchaType; verifyToken: string }) => {
  submitting.value = true
  try {
    const trimmedUsername = form.username.trim()
    const result = await login({
      username: trimmedUsername,
      password: form.password,
      captchaType: captcha?.captchaType,
      captchaVerifyToken: captcha?.verifyToken,
      trustDevice: trustDevice.value,
      deviceId: authStore.deviceId,
      trustedDeviceToken: authStore.trustedDeviceToken || undefined,
    })
    persistLoginPreferences(trimmedUsername)
    authStore.login(result, trustDevice.value)
    captchaOpen.value = false
    await router.replace(redirectTarget.value)
  } catch (error) {
    captchaOpen.value = false
    if (error instanceof ApiError && error.code === CAPTCHA_REQUIRED_CODE) {
      errorMessage.value = '连续输错次数较多，请完成一次滑块安全验证后继续登录'
      captchaOpen.value = true
      return
    }
    errorMessage.value = error instanceof Error ? error.message : '用户名或密码不正确，请检查后重试'
  } finally {
    submitting.value = false
  }
}

const executeRegister = async (captcha: { captchaType: CaptchaType; verifyToken: string }) => {
  submitting.value = true
  try {
    const trimmedUsername = form.username.trim()
    await register({
      username: trimmedUsername,
      nickname: form.nickname.trim() || undefined,
      password: form.password,
      captchaType: captcha.captchaType,
      captchaVerifyToken: captcha.verifyToken,
    })
    captchaOpen.value = false
    ElMessage.success('注册成功，正在为你登录写作台…')
    // 注册成功后直接免密复用刚提交的账号密码登录
    await executeLogin()
  } catch (error) {
    captchaOpen.value = false
    errorMessage.value = error instanceof Error ? error.message : '注册失败，请检查输入信息后重试'
  } finally {
    submitting.value = false
  }
}

const submit = async () => {
  errorMessage.value = ''
  if (submitting.value || !formRef.value) {
    return
  }
  const valid = await formRef.value.validate().catch(() => false)
  if (!valid) {
    return
  }
  persistLoginPreferences(form.username.trim())
  if (authMode.value === 'register') {
    if (isMockMode.value) {
      await executeRegister({ captchaType: 'blockPuzzle', verifyToken: 'mock' })
      return
    }
    captchaOpen.value = true
    return
  }
  await executeLogin()
}

/** 滑块验证通过后按当前模式执行登录或注册 */
const onCaptchaPassed = async (payload: { captchaType: CaptchaType; verifyToken: string }) => {
  errorMessage.value = ''
  if (authMode.value === 'register') {
    await executeRegister(payload)
    return
  }
  await executeLogin(payload)
}

const toggleDataMode = () => {
  const next = !isMockMode.value
  setMockMode(next)
  errorMessage.value = ''
}

/** 无后端一键进入离线 Mock 体验 */
const enterMockMode = async () => {
  setMockMode(true)
  authStore.login(buildMockLoginResult(form.username.trim() || 'demo'))
  await router.replace(redirectTarget.value)
}

onMounted(() => {
  try {
    const saved = localStorage.getItem(LAST_USERNAME_KEY)
    if (saved) {
      form.username = saved
      passwordInputRef.value?.focus()
      return
    }
  } catch {
    // 忽略本地存储读取失败
  }
  usernameInputRef.value?.focus()
})
</script>

<template>
  <section class="login-page">
    <header class="login-bar">
      <button class="login-brand" type="button" aria-label="返回首页" @click="router.push('/')">
        <BrandMark :size="30" />
        <span class="login-brand__name">Scribe</span>
        <span class="login-brand__sub">长篇小说写作台</span>
      </button>

      <div class="login-bar__actions">
        <ElTooltip
          :content="isMockMode ? '当前使用本地模拟数据，点击切回真实后端接口' : '当前已连接真实后端服务，点击切换为离线 Mock 模式'"
          placement="bottom"
        >
          <ElButton
            size="small"
            plain
            :type="isMockMode ? 'warning' : 'default'"
            @click="toggleDataMode"
          >
            <span class="mode-dot" :class="{ 'mode-dot--mock': isMockMode }" aria-hidden="true" />
            {{ isMockMode ? 'Mock 体验模式' : '已连接后端' }}
          </ElButton>
        </ElTooltip>

        <ElSegmented v-model="activeTheme" :options="themeOptions" size="small" aria-label="切换阅读主题" />
      </div>
    </header>

    <main class="login-stage">
      <div class="login-shell">
        <aside class="editorial-pane" aria-label="写作台工作流预览">
          <div class="editorial-copy">
            <h1 class="editorial-headline">把百章世界观，<br />落在一张安静书桌上。</h1>
            <p class="editorial-lead">
              从大纲、设定、四层记忆防吃书，到角色定妆、短剧分镜与本地 AI 协同，全链路都在同一套稿纸里自然衔接。
            </p>
          </div>

          <figure class="manuscript-sheet" aria-label="章节稿纸与记忆侧批示例">
            <div class="manuscript-sheet__header">
              <div class="manuscript-sheet__chapter">
                <span class="manuscript-sheet__vol">第一卷 霜落北境</span>
                <strong class="manuscript-sheet__title">第 42 章 · 孤灯照雪夜</strong>
              </div>
              <ElTag size="small" effect="plain" type="primary">记忆同步中</ElTag>
            </div>

            <div class="manuscript-sheet__body">
              <div class="manuscript-prose">
                <p>
                  残雪压折了檐角铜铃，沈清晏推开北窗时，炭盆里的余烬正好暗下去一寸。他摸向袖中那半枚旧印，指腹触到去年冬至留下的缺口。
                </p>
                <p class="manuscript-prose__muted">
                  窗外官道尽头亮起两点火光，比驿站约定的时辰早了半刻。
                </p>
              </div>

              <div class="manuscript-notes">
                <div class="margin-note">
                  <span class="margin-note__key">伏笔提醒</span>
                  <span class="margin-note__val">半枚旧印（第 7 章埋设 · 待回收）</span>
                </div>
                <div class="margin-note">
                  <span class="margin-note__key">角色状态</span>
                  <span class="margin-note__val">沈清晏 · 右肩旧伤未愈 / 携寒江令</span>
                </div>
                <div class="margin-note">
                  <span class="margin-note__key">短剧分镜</span>
                  <span class="margin-note__val">EP04 镜 12 · 推窗冷光近景已关联</span>
                </div>
              </div>
            </div>

            <figcaption class="manuscript-sheet__footer">
              <span>支持浅色 / 护眼纸张 / 暮夜三主题</span>
              <span>开放 24 项意图级 MCP 工具直连本地 AI</span>
            </figcaption>
          </figure>
        </aside>

        <section class="auth-pane" aria-label="账号登录与注册">
          <div class="auth-card">
            <header class="auth-card__head">
              <div class="auth-card__title-row">
                <h2 class="auth-card__title">
                  {{ authMode === 'register' ? '创建你的创作账号' : '欢迎回到书桌' }}
                </h2>
                <ElTag v-if="isMockMode" size="small" type="warning" effect="light">Mock 模式</ElTag>
              </div>
              <p class="auth-card__subtitle">
                {{
                  authMode === 'register'
                    ? '免费注册 Nebula Scribe 创作者账号，数据独立隔离，开箱即用写作与短剧分镜。'
                    : '使用 Nebula 账号登录，继续你的长篇创作与分镜编排。'
                }}
              </p>
              <ElSegmented
                v-model="authMode"
                :options="authModeOptions"
                block
                style="margin-top: 0.75rem"
                @change="switchAuthMode"
              />
            </header>

            <ElForm
              ref="formRef"
              :model="form"
              :rules="rules"
              label-position="top"
              hide-required-asterisk
              class="auth-form"
              @submit.prevent="submit"
            >
              <ElFormItem label="用户名" prop="username">
                <ElInput
                  ref="usernameInputRef"
                  v-model="form.username"
                  size="large"
                  placeholder="请输入用户名（如 nebula）"
                  autocomplete="username"
                  clearable
                  @keyup.enter="passwordInputRef?.focus()"
                >
                  <template #prefix>
                    <svg class="input-icon" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" aria-hidden="true">
                      <circle cx="12" cy="8" r="4" />
                      <path d="M5 20a7 7 0 0 1 14 0" stroke-linecap="round" />
                    </svg>
                  </template>
                </ElInput>
              </ElFormItem>

              <ElFormItem v-if="authMode === 'register'" label="笔名 / 昵称（可选）" prop="nickname">
                <ElInput
                  v-model="form.nickname"
                  size="large"
                  placeholder="展示在写作台的作者名（留空默认同用户名）"
                  clearable
                />
              </ElFormItem>

              <ElFormItem :label="authMode === 'register' ? '设置密码（6~64 位）' : '密码'" prop="password">
                <ElInput
                  ref="passwordInputRef"
                  v-model="form.password"
                  type="password"
                  size="large"
                  :placeholder="authMode === 'register' ? '请设置 6~64 位登录密码' : '请输入登录密码'"
                  :autocomplete="authMode === 'register' ? 'new-password' : 'current-password'"
                  show-password
                  @keyup.enter="authMode === 'login' && submit()"
                >
                  <template #prefix>
                    <svg class="input-icon" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" aria-hidden="true">
                      <rect x="4" y="11" width="16" height="9" rx="2" />
                      <path d="M8 11V7a4 4 0 0 1 8 0v4" stroke-linecap="round" />
                    </svg>
                  </template>
                </ElInput>
              </ElFormItem>

              <ElFormItem v-if="authMode === 'register'" label="确认密码" prop="confirmPassword">
                <ElInput
                  v-model="form.confirmPassword"
                  type="password"
                  size="large"
                  placeholder="请再次输入密码"
                  autocomplete="new-password"
                  show-password
                  @keyup.enter="submit"
                />
              </ElFormItem>

              <div class="auth-form__meta">
                <div class="auth-form__checks">
                  <ElTooltip
                    content="勾选后将在本设备保持 30 天免重复登录，会话到期时自动无感续签；公共电脑建议取消勾选"
                    placement="top"
                  >
                    <ElCheckbox v-model="trustDevice">信任此设备（30 天免重复登录）</ElCheckbox>
                  </ElTooltip>
                  <ElCheckbox v-if="authMode === 'login'" v-model="rememberUsername">记住用户名</ElCheckbox>
                </div>
                <span class="auth-form__security-hint">
                  {{
                    isMockMode
                      ? '离线体验模式免验证码'
                      : authMode === 'register'
                        ? '注册需完成一次滑块安全验证，默认授予 Scribe 创作者角色'
                        : '常规登录免验证码，异常输错时自动启用滑块校验'
                  }}
                </span>
              </div>

              <ElAlert
                v-if="errorMessage"
                :title="errorMessage"
                type="error"
                show-icon
                :closable="false"
                class="auth-form__alert"
              />

              <ElButton
                type="primary"
                size="large"
                native-type="submit"
                :loading="submitting"
                class="auth-form__submit"
              >
                {{
                  submitting
                    ? authMode === 'register'
                      ? '正在创建账号…'
                      : '正在进入工作台…'
                    : authMode === 'register'
                      ? '完成滑块验证并注册'
                      : isMockMode
                        ? '使用 Mock 模式登录'
                        : '登录工作台'
                }}
              </ElButton>
            </ElForm>

            <ElDivider class="auth-divider">或先离线体验</ElDivider>

            <div class="auth-alt">
              <ElButton
                size="default"
                plain
                :disabled="submitting"
                class="auth-alt__btn"
                @click="enterMockMode"
              >
                无后端快速体验（Mock 演示数据）
              </ElButton>
              <p class="auth-alt__note">
                体验模式仅在本地生成示例数据，不会写入服务器。
              </p>
            </div>
          </div>
        </section>
      </div>
    </main>

    <ElDialog
      v-model="captchaOpen"
      title="安全验证"
      width="358px"
      align-center
      destroy-on-close
      :close-on-click-modal="!submitting"
      :close-on-press-escape="!submitting"
      :show-close="!submitting"
    >
      <div class="captcha-modal-body">
        <p class="captcha-modal-tip">向右拖动滑块对齐缺口，验证通过后将自动登录。</p>
        <SliderCaptcha @success="onCaptchaPassed" />
        <p v-if="submitting" class="captcha-modal-status" role="status">正在验证凭据并进入工作台…</p>
      </div>
    </ElDialog>
  </section>
</template>

<style scoped lang="scss">
.login-page {
  display: flex;
  flex-direction: column;
  min-height: 100dvh;
  background: var(--gradient-hero), var(--color-bg-canvas);
  color: var(--color-text-primary);
}

.login-bar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 1rem;
  width: 100%;
  max-width: var(--container-max-width);
  margin: 0 auto;
  padding: 1.15rem var(--space-page-x);
}

.login-brand {
  display: inline-flex;
  align-items: center;
  gap: 0.6rem;
  border: 0;
  background: none;
  padding: 0.25rem 0.35rem;
  border-radius: var(--radius-md);
  color: var(--color-text-primary);
  cursor: pointer;
  transition: opacity 0.18s ease;
}

.login-brand:hover {
  opacity: 0.86;
}

.login-brand__name {
  font-family: var(--font-serif);
  font-size: 1.2rem;
  font-weight: 700;
  letter-spacing: 0.02em;
}

.login-brand__sub {
  font-size: 0.82rem;
  color: var(--color-text-secondary);
  padding-left: 0.55rem;
  border-left: 1px solid var(--color-border-strong);
}

.login-bar__actions {
  display: flex;
  align-items: center;
  gap: 0.65rem;
  flex-wrap: wrap;
}

.mode-dot {
  display: inline-block;
  width: 0.45rem;
  height: 0.45rem;
  margin-right: 0.4rem;
  border-radius: 999px;
  background: var(--color-success);
}

.mode-dot--mock {
  background: var(--color-warning);
}

.login-stage {
  flex: 1;
  display: grid;
  place-items: center;
  padding: 0.75rem var(--space-page-x) 2.25rem;
}

.login-shell {
  width: min(68rem, 100%);
  display: grid;
  grid-template-columns: minmax(0, 1.12fr) minmax(0, 0.88fr);
  align-items: center;
  gap: clamp(2rem, 4.5vw, 4.5rem);
}

.editorial-pane {
  display: flex;
  flex-direction: column;
  gap: 2rem;
}

.editorial-copy {
  display: flex;
  flex-direction: column;
  gap: 0.85rem;
}

.editorial-headline {
  margin: 0;
  font-family: var(--font-serif);
  font-size: clamp(1.85rem, 2.8vw, 2.55rem);
  font-weight: 700;
  line-height: 1.28;
  letter-spacing: -0.01em;
  color: var(--color-text-primary);
}

.editorial-lead {
  margin: 0;
  max-width: 31rem;
  font-size: 0.96rem;
  line-height: 1.75;
  color: var(--color-text-secondary);
}

.manuscript-sheet {
  margin: 0;
  border: 1px solid var(--color-border);
  border-radius: var(--radius-xl);
  background: var(--color-bg-surface);
  box-shadow:
    inset 0 1px 0 var(--color-surface-highlight),
    var(--shadow-md);
  overflow: hidden;
}

.manuscript-sheet__header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 0.75rem;
  padding: 0.95rem 1.25rem;
  border-bottom: 1px solid var(--color-border);
  background: color-mix(in srgb, var(--color-bg-soft) 55%, var(--color-bg-surface));
}

.manuscript-sheet__chapter {
  display: flex;
  flex-direction: column;
  gap: 0.15rem;
}

.manuscript-sheet__vol {
  font-size: 0.75rem;
  color: var(--color-text-secondary);
}

.manuscript-sheet__title {
  font-family: var(--font-serif);
  font-size: 1rem;
  font-weight: 700;
  color: var(--color-text-primary);
}

.manuscript-sheet__body {
  display: flex;
  flex-direction: column;
  gap: 1.15rem;
  padding: 1.25rem;
}

.manuscript-prose {
  display: flex;
  flex-direction: column;
  gap: 0.65rem;
  padding-left: 0.95rem;
  border-left: 2px solid color-mix(in srgb, var(--color-brand) 42%, transparent);
  font-family: var(--font-serif);
  font-size: 0.94rem;
  line-height: 1.85;
  color: var(--color-text-primary);
}

.manuscript-prose p {
  margin: 0;
}

.manuscript-prose__muted {
  color: var(--color-text-secondary);
}

.manuscript-notes {
  display: grid;
  gap: 0.55rem;
  padding-top: 0.95rem;
  border-top: 1px dashed var(--color-border-strong);
}

.margin-note {
  display: flex;
  align-items: baseline;
  gap: 0.65rem;
  font-size: 0.82rem;
  line-height: 1.5;
}

.margin-note__key {
  flex: 0 0 auto;
  padding: 0.1rem 0.45rem;
  border-radius: var(--radius-sm);
  background: var(--color-brand-soft);
  color: var(--color-brand);
  font-weight: 600;
  font-size: 0.75rem;
}

.margin-note__val {
  color: var(--color-text-secondary);
}

.manuscript-sheet__footer {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 0.75rem;
  padding: 0.75rem 1.25rem;
  border-top: 1px solid var(--color-border);
  background: color-mix(in srgb, var(--color-bg-soft) 35%, var(--color-bg-surface));
  font-size: 0.76rem;
  color: var(--color-text-secondary);
}

.auth-pane {
  display: flex;
  justify-content: center;
  width: 100%;
}

.auth-card {
  width: min(26.5rem, 100%);
  padding: 2rem 1.85rem 1.75rem;
  border: 1px solid var(--color-border);
  border-radius: var(--radius-2xl);
  background: var(--color-bg-surface);
  box-shadow:
    inset 0 1px 0 var(--color-surface-highlight),
    var(--shadow-lg);
}

.auth-card__head {
  margin-bottom: 1.5rem;
}

.auth-card__title-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 0.5rem;
  margin-bottom: 0.4rem;
}

.auth-card__title {
  margin: 0;
  font-family: var(--font-serif);
  font-size: 1.5rem;
  font-weight: 700;
  color: var(--color-text-primary);
}

.auth-card__subtitle {
  margin: 0;
  font-size: 0.88rem;
  line-height: 1.6;
  color: var(--color-text-secondary);
}

.auth-form {
  display: flex;
  flex-direction: column;
}

.input-icon {
  width: 1rem;
  height: 1rem;
  color: var(--color-text-secondary);
}

.auth-form__meta {
  display: flex;
  flex-direction: column;
  gap: 0.35rem;
  margin: -0.25rem 0 1rem;
}

.auth-form__checks {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 0.3rem 0.75rem;
}

.auth-form__security-hint {
  font-size: 0.78rem;
  color: var(--color-text-secondary);
}

.auth-form__alert {
  margin-bottom: 1rem;
}

.auth-form__submit {
  width: 100%;
  font-weight: 600;
  letter-spacing: 0.02em;
}

.auth-divider {
  margin: 1.35rem 0 1rem;
}

.auth-alt {
  display: flex;
  flex-direction: column;
  gap: 0.55rem;
}

.auth-alt__btn {
  width: 100%;
}

.auth-alt__note {
  margin: 0;
  font-size: 0.76rem;
  line-height: 1.55;
  text-align: center;
  color: var(--color-text-secondary);
}

.captcha-modal-body {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 0.75rem;
}

.captcha-modal-tip {
  margin: 0;
  width: 100%;
  font-size: 0.82rem;
  color: var(--color-text-secondary);
}

.captcha-modal-status {
  margin: 0;
  font-size: 0.84rem;
  color: var(--color-brand);
}

@media (max-width: 960px) {
  .login-shell {
    grid-template-columns: minmax(0, 1fr);
    max-width: 28rem;
  }

  .editorial-pane {
    display: none;
  }

  .login-brand__sub {
    display: none;
  }
}

@media (max-width: 540px) {
  .login-bar {
    flex-wrap: wrap;
    padding-block: 0.85rem;
  }

  .auth-card {
    padding: 1.5rem 1.25rem 1.35rem;
  }

  .auth-form__meta {
    flex-direction: column;
    align-items: flex-start;
  }
}
</style>

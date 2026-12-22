<script setup lang="ts">
import { computed, onBeforeUnmount, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { Icon } from '@iconify/vue'
import { buildMockLoginResult, login } from '../../api/auth'
import { isMockMode, setMockMode } from '../../api/mock'
import BrandMark from '../../components/BrandMark.vue'
import MockToggle from '../../components/MockToggle.vue'
import SliderCaptcha from '../../components/SliderCaptcha.vue'
import ThemeToggle from '../../components/ThemeToggle.vue'
import { useAuthStore } from '../../stores/auth'
import type { CaptchaType } from '../../types/auth'

const route = useRoute()
const router = useRouter()
const authStore = useAuthStore()

const username = ref('')
const password = ref('')
/** 点登录且表单填好后才弹出验证码；每次打开重新挂载组件，拿到新图 */
const captchaOpen = ref(false)

const submitting = ref(false)
const errorMessage = ref('')
/** 懒校验：提交过一次后才对空字段标红 */
const submitted = ref(false)

const usernameMissing = computed(() => submitted.value && !username.value.trim())
const passwordMissing = computed(() => submitted.value && !password.value)

/** 只接受站内路径，防止 ?redirect= 被拿来跳到外站 */
const redirectTarget = computed(() => {
  const raw = route.query.redirect
  return typeof raw === 'string' && raw.startsWith('/') && !raw.startsWith('//') ? raw : '/works'
})

/** 第一步：校验表单，通过后弹出验证码；Mock 模式下直接免验证码进入 */
const submit = async () => {
  submitted.value = true
  errorMessage.value = ''
  if (!username.value.trim() || !password.value || submitting.value) {
    return
  }
  if (isMockMode.value) {
    submitting.value = true
    try {
      const result = await login({
        username: username.value.trim(),
        password: password.value,
        captchaType: 'blockPuzzle',
        captchaVerifyToken: 'mock-verify-token',
      })
      authStore.login(result)
      await router.replace(redirectTarget.value)
    } finally {
      submitting.value = false
    }
    return
  }
  captchaOpen.value = true
}

/** 无后端一键进入 Mock 体验模式 */
const enterMockMode = async () => {
  setMockMode(true)
  authStore.login(buildMockLoginResult(username.value.trim() || 'demo'))
  await router.replace(redirectTarget.value)
}

/** 第二步：拼图通过即带着一次性 verifyToken 登录，无需再点一次按钮 */
const onCaptchaPassed = async (payload: { captchaType: CaptchaType; verifyToken: string }) => {
  submitting.value = true
  try {
    const result = await login({
      username: username.value.trim(),
      password: password.value,
      captchaType: payload.captchaType,
      captchaVerifyToken: payload.verifyToken,
    })
    authStore.login(result)
    captchaOpen.value = false
    await router.replace(redirectTarget.value)
  } catch (error) {
    // verifyToken 已被消费，关掉弹窗；再点登录会重新出一张图
    captchaOpen.value = false
    errorMessage.value = error instanceof Error ? error.message : '登录失败，请稍后重试'
  } finally {
    submitting.value = false
  }
}

const closeCaptcha = () => {
  if (!submitting.value) {
    captchaOpen.value = false
  }
}

const onKeydown = (event: KeyboardEvent) => {
  if (event.key === 'Escape') closeCaptcha()
}

watch(captchaOpen, (open) => {
  if (open) {
    window.addEventListener('keydown', onKeydown)
  } else {
    window.removeEventListener('keydown', onKeydown)
  }
})

onBeforeUnmount(() => window.removeEventListener('keydown', onKeydown))
</script>

<template>
  <section class="login">
    <div class="login__bar">
      <button class="login__brand" type="button" aria-label="返回首页" @click="router.push('/')">
        <BrandMark :size="30" />
        <span>Scribe</span>
      </button>
      <div class="login__bar-actions">
        <MockToggle />
        <ThemeToggle />
      </div>
    </div>

    <div class="login__main">
      <div class="login__card surface">
        <header class="login__head">
          <h1 class="login__title">登录 Scribe</h1>
          <p class="page-subtitle">回到你的书桌，接着写下去。</p>
        </header>

      <form class="form" novalidate @submit.prevent="submit">
        <div class="field">
          <label class="field__label" for="login-username">
            用户名
            <span class="field__required" aria-hidden="true">*</span>
          </label>
          <input
            id="login-username"
            v-model="username"
            class="field__input"
            :class="{ 'field__input--invalid': usernameMissing }"
            type="text"
            autocomplete="username"
            :aria-invalid="usernameMissing"
          />
          <p v-if="usernameMissing" class="field__error">请填写用户名</p>
        </div>

        <div class="field">
          <label class="field__label" for="login-password">
            密码
            <span class="field__required" aria-hidden="true">*</span>
          </label>
          <input
            id="login-password"
            v-model="password"
            class="field__input"
            :class="{ 'field__input--invalid': passwordMissing }"
            type="password"
            autocomplete="current-password"
            :aria-invalid="passwordMissing"
          />
          <p v-if="passwordMissing" class="field__error">请填写密码</p>
        </div>

        <p v-if="errorMessage" class="form__error" role="alert">{{ errorMessage }}</p>

        <button class="btn btn--primary login__submit" type="submit" :disabled="submitting">
          <Icon v-if="submitting" icon="lucide:loader-circle" class="spin" />
          {{ submitting ? '登录中…' : isMockMode ? 'Mock 登录' : '登录' }}
        </button>

        <button class="btn btn--ghost login__mock" type="button" :disabled="submitting" @click="enterMockMode">
          <Icon icon="lucide:flask-conical" />
          无后端体验（开启 Mock 模式）
        </button>
      </form>
      </div>
    </div>

    <transition name="dialog">
      <div v-if="captchaOpen" class="mask" @click.self="closeCaptcha">
        <div class="captcha-dialog surface" role="dialog" aria-modal="true" aria-labelledby="captcha-title">
          <header class="captcha-dialog__head">
            <h2 id="captcha-title" class="captcha-dialog__title">安全验证</h2>
            <button
              class="btn btn--quiet captcha-dialog__close"
              type="button"
              aria-label="关闭"
              :disabled="submitting"
              @click="closeCaptcha"
            >
              <Icon icon="lucide:x" />
            </button>
          </header>
          <div class="captcha-dialog__body">
            <SliderCaptcha @success="onCaptchaPassed" />
            <p v-if="submitting" class="captcha-dialog__status" role="status">
              <Icon icon="lucide:loader-circle" class="spin" />
              登录中…
            </p>
          </div>
        </div>
      </div>
    </transition>
  </section>
</template>

<style scoped lang="scss">
.login {
  display: flex;
  flex-direction: column;
  min-height: 100dvh;
  background: var(--gradient-hero), var(--color-bg-canvas);
}

.login__bar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 1rem var(--space-page-x);
}

.login__brand {
  display: inline-flex;
  align-items: center;
  gap: 0.55rem;
  border: 0;
  background: none;
  padding: 0.2rem 0.3rem;
  border-radius: var(--radius-md);
  font-family: var(--font-serif);
  font-size: 1.15rem;
  font-weight: 700;
  letter-spacing: 0.02em;
  color: var(--color-text-primary);
  cursor: pointer;
}

.login__bar-actions {
  display: flex;
  align-items: center;
  gap: 0.5rem;
}

.login__main {
  flex: 1;
  display: grid;
  place-items: center;
  padding: 1.5rem var(--space-page-x) 4rem;
}

.login__card {
  width: min(24.5rem, 100%);
  box-shadow:
    inset 0 1px 0 var(--color-surface-highlight),
    var(--shadow-lg);
}

.login__head {
  padding: 1.65rem 1.45rem 0;
}

.login__title {
  font-family: var(--font-serif);
  font-size: 1.45rem;
  font-weight: 700;
  margin-bottom: 0.35rem;
}

.login__mock {
  width: 100%;
  justify-content: center;
  font-size: 0.85rem;
}

.login__mock svg {
  width: 0.95rem;
  height: 0.95rem;
}

.mask {
  position: fixed;
  inset: 0;
  z-index: 100;
  display: grid;
  place-items: center;
  padding: 1rem;
  background: rgba(10, 8, 6, 0.45);
  backdrop-filter: blur(2px);
}

.captcha-dialog {
  box-shadow: var(--shadow-lg);
}

.captcha-dialog__head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 0.9rem 1.1rem;
  border-bottom: 1px solid var(--color-border);
}

.captcha-dialog__title {
  font-size: 1rem;
  font-weight: 700;
}

.captcha-dialog__close {
  padding: 0.3rem;
}

.captcha-dialog__close svg {
  width: 1.1rem;
  height: 1.1rem;
}

.captcha-dialog__body {
  display: flex;
  flex-direction: column;
  gap: 0.75rem;
  padding: 1.1rem;
}

.captcha-dialog__status {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 0.4rem;
  font-size: 0.88rem;
  color: var(--color-text-secondary);
}

.dialog-enter-active,
.dialog-leave-active {
  transition: opacity 0.18s ease;
}

.dialog-enter-from,
.dialog-leave-to {
  opacity: 0;
}

.login__submit {
  justify-content: center;
  width: 100%;
  padding-block: 0.7rem;
}
</style>

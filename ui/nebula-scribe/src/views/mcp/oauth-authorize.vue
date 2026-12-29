<script setup lang="ts">
/**
 * 远程 MCP OAuth 2.0 授权确认页（/oauth/authorize）：
 * 供 Gemini 网页版 / Claude Web / ChatGPT 等远程连接器弹窗引导作者确认授权。
 * 未登录时自动跳转 /login 并在登录后回到本页；确认后调用 POST /scribe/oauth/approve 签发一次性 code 并跳回连接器。
 */
import { computed, onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { Icon } from '@iconify/vue'
import { ElAlert, ElButton, ElTag } from 'element-plus'
import BrandMark from '../../components/BrandMark.vue'
import { post } from '../../utils/request'
import { useAuthStore } from '../../stores/auth'

const route = useRoute()
const router = useRouter()
const authStore = useAuthStore()

const q = (key: string) => {
  const val = route.query[key]
  return typeof val === 'string' ? val : ''
}

const clientId = computed(() => q('client_id'))
const redirectUri = computed(() => q('redirect_uri'))
const codeChallenge = computed(() => q('code_challenge'))
const codeChallengeMethod = computed(() => q('code_challenge_method') || 'S256')
const scope = computed(() => q('scope'))
const state = computed(() => q('state'))

const redirectHost = computed(() => {
  try {
    return new URL(redirectUri.value).host
  } catch {
    return redirectUri.value || '未知回调地址'
  }
})

const invalidParams = computed(() => !clientId.value || !redirectUri.value || !codeChallenge.value)

const submitting = ref(false)
const errorMsg = ref('')

onMounted(() => {
  if (!authStore.isLoggedIn) {
    router.replace({ path: '/login', query: { redirect: route.fullPath } })
  }
})

const approve = async () => {
  if (invalidParams.value || submitting.value) return
  submitting.value = true
  errorMsg.value = ''
  try {
    const res = await post<{ redirectUrl: string }>('/scribe/oauth/approve', {
      clientId: clientId.value,
      redirectUri: redirectUri.value,
      codeChallenge: codeChallenge.value,
      codeChallengeMethod: codeChallengeMethod.value,
      scope: scope.value,
      state: state.value,
    })
    window.location.href = res.redirectUrl
  } catch (err) {
    errorMsg.value = err instanceof Error ? err.message : '授权失败，请重试'
    submitting.value = false
  }
}

const deny = () => {
  if (!redirectUri.value) {
    router.replace('/works')
    return
  }
  const sep = redirectUri.value.includes('?') ? '&' : '?'
  const target = `${redirectUri.value}${sep}error=access_denied${state.value ? `&state=${encodeURIComponent(state.value)}` : ''}`
  window.location.href = target
}
</script>

<template>
  <div class="oauth-page">
    <section class="oauth-card surface">
      <header class="oauth-head">
        <BrandMark :size="36" />
        <div>
          <h1 class="oauth-title">授权外部 AI 客户端接入 Nebula Scribe</h1>
          <p class="oauth-sub">当前登录账号：{{ authStore.displayName }}</p>
        </div>
      </header>

      <ElAlert
        v-if="invalidParams"
        type="error"
        :closable="false"
        title="授权请求参数不完整（缺少 client_id、redirect_uri 或 PKCE code_challenge）"
        show-icon
      />

      <template v-else>
        <div class="client-box">
          <div class="client-box__row">
            <span class="client-box__label">回调目标</span>
            <strong class="client-box__val">{{ redirectHost }}</strong>
          </div>
          <div class="client-box__row">
            <span class="client-box__label">Client ID</span>
            <code class="client-box__code">{{ clientId }}</code>
          </div>
          <div class="client-box__row">
            <span class="client-box__label">安全校验</span>
            <ElTag size="small" type="success" effect="plain">OAuth 2.0 + PKCE ({{ codeChallengeMethod }})</ElTag>
          </div>
        </div>

        <div class="perm-list">
          <p class="perm-list__title">授权后该 AI 客户端将可以代表你访问：</p>
          <ul>
            <li><Icon icon="lucide:check" /> 读取与检索你的作品、章节、设定库、时间线与 4 层记忆（含混合 RAG）</li>
            <li><Icon icon="lucide:check" /> 协助写入/修改章节草稿、单章记忆卡、伏笔与短剧分镜</li>
            <li><Icon icon="lucide:shield-check" /> 凭证将自动记录在「MCP 接入」密钥列表中，你可随时一键吊销</li>
          </ul>
        </div>

        <ElAlert v-if="errorMsg" type="error" :title="errorMsg" :closable="false" show-icon />

        <footer class="oauth-actions">
          <ElButton :disabled="submitting" @click="deny">拒绝</ElButton>
          <ElButton type="primary" :loading="submitting" @click="approve">
            允许授权并接入
          </ElButton>
        </footer>
      </template>
    </section>
  </div>
</template>

<style scoped lang="scss">
.oauth-page {
  min-height: 100dvh;
  display: grid;
  place-items: center;
  padding: 1.5rem;
  background: var(--color-bg-canvas);
}

.oauth-card {
  width: min(32rem, 100%);
  padding: 1.75rem;
  display: flex;
  flex-direction: column;
  gap: 1.15rem;
}

.oauth-head {
  display: flex;
  align-items: center;
  gap: 0.85rem;
}

.oauth-title {
  margin: 0;
  font-size: 1.15rem;
  font-weight: 700;
  color: var(--color-text-primary);
}

.oauth-sub {
  margin: 0.2rem 0 0;
  font-size: 0.82rem;
  color: var(--color-text-secondary);
}

.client-box {
  display: flex;
  flex-direction: column;
  gap: 0.5rem;
  padding: 0.85rem 1rem;
  border: 1px solid var(--color-border);
  border-radius: var(--radius-md);
  background: var(--color-bg-canvas);
}

.client-box__row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 0.75rem;
  font-size: 0.84rem;
}

.client-box__label {
  color: var(--color-text-secondary);
}

.client-box__val {
  color: var(--color-text-primary);
}

.client-box__code {
  font-size: 0.78rem;
  color: var(--color-text-primary);
  word-break: break-all;
}

.perm-list__title {
  margin: 0 0 0.5rem;
  font-size: 0.85rem;
  font-weight: 600;
  color: var(--color-text-primary);
}

.perm-list ul {
  margin: 0;
  padding: 0;
  list-style: none;
  display: flex;
  flex-direction: column;
  gap: 0.45rem;
}

.perm-list li {
  display: flex;
  align-items: flex-start;
  gap: 0.45rem;
  font-size: 0.83rem;
  line-height: 1.5;
  color: var(--color-text-secondary);
}

.perm-list li svg {
  width: 0.95rem;
  height: 0.95rem;
  margin-top: 0.2rem;
  flex-shrink: 0;
  color: var(--color-brand);
}

.oauth-actions {
  display: flex;
  justify-content: flex-end;
  gap: 0.65rem;
  padding-top: 0.35rem;
}
</style>

<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { Icon } from '@iconify/vue'
import { ElButton } from 'element-plus'
import { features } from '../../../data/product'
import { fetchMcpCatalog } from '../../../api/mcp'

const router = useRouter()
const mcpSummary = ref<{ groups: number; tools: number } | null>(null)

onMounted(async () => {
  try {
    const { catalog, live } = await fetchMcpCatalog()
    if (live && catalog.totalTools > 0) {
      mcpSummary.value = {
        groups: catalog.groups.length,
        tools: catalog.totalTools,
      }
    }
  } catch {
    // 首页静默降级为中性默认文案
  }
})

const resolvedFeatures = computed(() =>
  features.map((item) => {
    if (item.icon !== 'lucide:plug-zap' || !mcpSummary.value) {
      return item
    }
    const { groups, tools } = mcpSummary.value
    return {
      ...item,
      desc: `提供免登录公开接入规范（/mcp-guide 与 /mcp.md）及 ${groups} 组 ${tools} 个意图级工具，接入 Claude Code、Codex 或 Antigravity 后即可自动记灵感、写稿、生定妆与拆镜出图。`,
    }
  }),
)

/** 顶部两项核心支柱能力（视觉定妆锚点 + 开放 MCP 协议），突出产品差异化 */
const featuredPillars = computed(() => {
  const casting = resolvedFeatures.value.find((f) => f.icon === 'lucide:clapperboard')
  const mcp = resolvedFeatures.value.find((f) => f.icon === 'lucide:plug-zap')
  return [
    casting ? { ...casting, route: '/casting', cta: '打开视觉定妆' } : null,
    mcp ? { ...mcp, route: '/mcp-guide', cta: '查看 MCP 接入指南' } : null,
  ].filter((x): x is NonNullable<typeof x> => Boolean(x))
})

/** 其余四项作为简洁的编辑式能力索引呈现 */
const secondaryFeatures = computed(() =>
  resolvedFeatures.value.filter(
    (f) => f.icon !== 'lucide:clapperboard' && f.icon !== 'lucide:plug-zap',
  ),
)
</script>

<template>
  <section id="features" class="features">
    <div class="features__inner page">
      <header class="features__head">
        <h2 class="features__heading">覆盖连载写作与 AI 视频辅助的核心能力</h2>
        <p class="page-subtitle">
          从长篇文字世界观到一致化短剧分镜首帧，全部围绕真实创作与制片流程打磨。
        </p>
      </header>

      <!-- 两项核心支柱：视觉一致性 + MCP 自动化 -->
      <div class="pillars">
        <article v-for="pillar in featuredPillars" :key="pillar.title" class="pillar">
          <div class="pillar__icon-wrap" aria-hidden="true">
            <Icon :icon="pillar.icon" class="pillar__icon" />
          </div>
          <div class="pillar__body">
            <h3 class="pillar__title">{{ pillar.title }}</h3>
            <p class="pillar__desc">{{ pillar.desc }}</p>
            <div class="pillar__foot">
              <ElButton text type="primary" size="small" @click="router.push(pillar.route)">
                {{ pillar.cta }}
                <Icon icon="lucide:arrow-right" class="pillar__arrow" />
              </ElButton>
            </div>
          </div>
        </article>
      </div>

      <!-- 其余四项核心能力：轻分割线排版，避免大面积卡片疲劳 -->
      <div class="features__grid">
        <article v-for="item in secondaryFeatures" :key="item.title" class="feature">
          <div class="feature__head">
            <Icon :icon="item.icon" class="feature__icon" />
            <h3 class="feature__title">{{ item.title }}</h3>
          </div>
          <p class="feature__desc">{{ item.desc }}</p>
        </article>
      </div>
    </div>
  </section>
</template>

<style scoped lang="scss">
.features {
  border-top: 1px solid var(--color-border);
  background: var(--color-bg-surface);
}

.features__head {
  max-width: 40rem;
  margin-bottom: 2rem;
}

.features__heading {
  font-family: var(--font-serif);
  font-size: clamp(1.45rem, 2.5vw, 1.85rem);
  font-weight: 700;
  line-height: 1.3;
  letter-spacing: -0.015em;
  color: var(--color-text-primary);
}

.pillars {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 1.15rem;
  margin-bottom: 2.25rem;
}

.pillar {
  display: flex;
  align-items: flex-start;
  gap: 1rem;
  padding: 1.4rem 1.45rem 1.25rem;
  border: 1px solid var(--color-border);
  border-radius: var(--radius-xl);
  background: var(--color-bg-canvas);
  transition: border-color 0.2s var(--ease-soft);

  &:hover {
    border-color: color-mix(in srgb, var(--color-brand) 38%, var(--color-border));
  }
}

.pillar__icon-wrap {
  flex-shrink: 0;
  width: 2.35rem;
  height: 2.35rem;
  border-radius: var(--radius-lg);
  display: inline-flex;
  align-items: center;
  justify-content: center;
  background: var(--color-brand-soft);
  color: var(--color-brand);
}

.pillar__icon {
  width: 1.2rem;
  height: 1.2rem;
}

.pillar__body {
  display: flex;
  flex-direction: column;
  min-width: 0;
}

.pillar__title {
  font-size: 1.04rem;
  font-weight: 700;
  line-height: 1.38;
  color: var(--color-text-primary);
}

.pillar__desc {
  margin-top: 0.5rem;
  font-size: 0.9rem;
  line-height: 1.7;
  color: var(--color-text-secondary);
}

.pillar__foot {
  margin-top: 0.75rem;
  margin-left: -0.45rem;
}

.pillar__arrow {
  width: 0.86rem;
  height: 0.86rem;
  margin-left: 0.25rem;
}

.features__grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 1.75rem 2.5rem;
}

.feature {
  padding-top: 1.25rem;
  border-top: 1px solid var(--color-border);
}

.feature__head {
  display: flex;
  align-items: center;
  gap: 0.52rem;
}

.feature__icon {
  width: 1.05rem;
  height: 1.05rem;
  color: var(--color-brand);
  flex-shrink: 0;
}

.feature__title {
  font-size: 0.98rem;
  font-weight: 700;
  color: var(--color-text-primary);
}

.feature__desc {
  margin-top: 0.48rem;
  font-size: 0.89rem;
  line-height: 1.72;
  color: var(--color-text-secondary);
}

@media (max-width: 860px) {
  .pillars {
    grid-template-columns: minmax(0, 1fr);
  }
}

@media (max-width: 720px) {
  .features__grid {
    grid-template-columns: minmax(0, 1fr);
    gap: 1.35rem;
  }
}
</style>

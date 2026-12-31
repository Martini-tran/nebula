<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { Icon } from '@iconify/vue'
import { features } from '../../../data/product'
import { fetchMcpCatalog } from '../../../api/mcp'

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
</script>

<template>
  <section id="features" class="features">
    <div class="features__inner page">
      <header class="features__head">
        <h2 class="features__heading">覆盖连载写作与 AI 视频辅助的核心能力</h2>
        <p class="page-subtitle">从长篇文字世界观到一致化短剧分镜首帧，全部围绕真实创作与制片流程打磨。</p>
      </header>

      <div class="features__grid">
        <article v-for="item in resolvedFeatures" :key="item.title" class="feature">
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
}

.features__head {
  max-width: 36rem;
  margin-bottom: 2rem;
}

.features__heading {
  font-family: var(--font-serif);
  font-size: clamp(1.35rem, 2.4vw, 1.7rem);
  font-weight: 700;
  line-height: 1.35;
  letter-spacing: -0.015em;
}

.features__grid {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 1.75rem 2.25rem;
}

.feature {
  padding-top: 1.15rem;
  border-top: 1px solid var(--color-border);
}

.feature__head {
  display: flex;
  align-items: center;
  gap: 0.5rem;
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
  margin-top: 0.45rem;
  font-size: 0.9rem;
  line-height: 1.7;
  color: var(--color-text-secondary);
}

@media (max-width: 960px) {
  .features__grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
    gap: 1.5rem 2rem;
  }
}

@media (max-width: 720px) {
  .features__grid {
    grid-template-columns: minmax(0, 1fr);
    gap: 1.25rem;
  }
}
</style>

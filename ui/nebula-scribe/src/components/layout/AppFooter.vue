<script setup lang="ts">
import { useRouter } from 'vue-router'
import { Icon } from '@iconify/vue'
import BrandMark from '../BrandMark.vue'
import { product } from '../../data/product'

const router = useRouter()

interface FooterLink {
  label: string
  href: string
  external?: boolean
}

const workspaceLinks: FooterLink[] = [
  { label: '我的作品', href: '/works' },
  { label: '灵感池', href: '/ideas' },
  { label: '视觉定妆', href: '/casting' },
  { label: '分镜台', href: '/storyboard' },
  { label: '剧集发行', href: '/episodes' },
]

const protocolLinks: FooterLink[] = [
  { label: 'MCP 接入指南', href: '/mcp-guide' },
  { label: 'MCP 规范文档', href: '/mcp.md', external: true },
  { label: '核心能力', href: '#features' },
  { label: '桌面工作站', href: '#desktop-download' },
]

const communityLinks: FooterLink[] = [
  { label: 'GitHub', href: product.github, external: true },
  { label: 'Gitee', href: product.gitee, external: true },
]

const scrollToAnchor = (hash: string) => {
  const id = hash.replace('#', '')
  const el = document.getElementById(id)
  el?.scrollIntoView({ behavior: 'smooth', block: 'start' })
}

const onLink = (link: FooterLink) => {
  if (link.external) {
    window.open(link.href, '_blank', 'noopener')
    return
  }
  if (link.href.startsWith('#')) {
    if (router.currentRoute.value.path !== '/') {
      router.push('/').then(() =>
        requestAnimationFrame(() => requestAnimationFrame(() => scrollToAnchor(link.href))),
      )
    } else {
      scrollToAnchor(link.href)
    }
    return
  }
  router.push(link.href)
}
</script>

<template>
  <footer class="app-footer">
    <div class="app-footer__inner">
      <div class="brand-col">
        <div class="brand-col__head">
          <BrandMark :size="32" />
          <span class="brand-col__name">{{ product.name }}</span>
        </div>
        <p class="brand-col__desc">{{ product.tagline }}</p>
      </div>

      <div class="links">
        <h3 class="links__title">创作工作台</h3>
        <button
          v-for="link in workspaceLinks"
          :key="link.href"
          type="button"
          class="links__item"
          @click="onLink(link)"
        >
          {{ link.label }}
        </button>
      </div>

      <div class="links">
        <h3 class="links__title">接入与产品</h3>
        <button
          v-for="link in protocolLinks"
          :key="link.href"
          type="button"
          class="links__item"
          @click="onLink(link)"
        >
          {{ link.label }}
          <Icon v-if="link.external" icon="lucide:external-link" class="links__ext" />
        </button>
      </div>

      <div class="links">
        <h3 class="links__title">开源社区</h3>
        <button
          v-for="link in communityLinks"
          :key="link.href"
          type="button"
          class="links__item"
          @click="onLink(link)"
        >
          {{ link.label }}
          <Icon v-if="link.external" icon="lucide:external-link" class="links__ext" />
        </button>
      </div>
    </div>

    <div class="app-footer__bottom">
      <p>© {{ product.year }} {{ product.author }} · {{ product.name }}</p>
      <p class="license">
        <Icon icon="lucide:scale" class="license__icon" />
        {{ product.license }}
      </p>
    </div>
  </footer>
</template>

<style scoped lang="scss">
.app-footer {
  border-top: 1px solid var(--color-border);
  background: var(--color-bg-soft);
}

.app-footer__inner {
  display: grid;
  grid-template-columns: 1.55fr 1fr 1fr 0.85fr;
  gap: 2.25rem;
  max-width: var(--container-max-width);
  margin: 0 auto;
  padding: 2.75rem var(--space-page-x) 2.5rem;
}

.brand-col__head {
  display: inline-flex;
  align-items: center;
  gap: 0.55rem;
}

.brand-col__name {
  font-family: var(--font-serif);
  font-size: 1.18rem;
  font-weight: 700;
  letter-spacing: 0.02em;
  color: var(--color-text-primary);
}

.brand-col__desc {
  margin-top: 0.75rem;
  max-width: 21rem;
  font-size: 0.9rem;
  line-height: 1.65;
  color: var(--color-text-secondary);
}

.links {
  display: flex;
  flex-direction: column;
  gap: 0.18rem;
}

.links__title {
  font-size: 0.8rem;
  font-weight: 700;
  letter-spacing: 0.05em;
  color: var(--color-text-primary);
  margin-bottom: 0.55rem;
}

.links__item {
  display: inline-flex;
  align-items: center;
  gap: 0.32rem;
  align-self: flex-start;
  border: 0;
  background: none;
  cursor: pointer;
  padding: 0.28rem 0;
  color: var(--color-text-secondary);
  font-size: 0.88rem;
  transition: color 0.18s var(--ease-soft);
}

.links__item:hover {
  color: var(--color-brand);
}

.links__ext {
  width: 0.84rem;
  height: 0.84rem;
  opacity: 0.8;
}

.app-footer__bottom {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 0.5rem;
  max-width: var(--container-max-width);
  margin: 0 auto;
  padding: 1.15rem var(--space-page-x);
  border-top: 1px solid var(--color-border);
  color: var(--color-text-secondary);
  font-size: 0.82rem;
}

.license {
  display: inline-flex;
  align-items: center;
  gap: 0.4rem;
}

.license__icon {
  width: 0.95rem;
  height: 0.95rem;
}

@media (max-width: 860px) {
  .app-footer__inner {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }

  .brand-col {
    grid-column: 1 / -1;
  }
}
</style>

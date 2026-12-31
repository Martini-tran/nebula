<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { Icon } from '@iconify/vue'
import { ElButton, ElMessage } from 'element-plus'

interface DesktopReleaseManifest {
  version: string
  releaseDate?: string
  notes?: string
  windowsUrl?: string
  windowsSize?: string
  macUrl?: string
  macSize?: string
}

const MANIFEST_URL = 'https://s3.orccode.com/public/releases/nebula-studio/latest.json'

const release = ref<DesktopReleaseManifest | null>(null)
const loading = ref(true)

const highlights = [
  {
    icon: 'lucide:film',
    title: '本地 FFmpeg GPU 整集合成',
    desc: '调用本机 NVIDIA NVENC / CPU，将分镜视频切片、配音与 SRT 字幕一键合成为 9:16 或 16:9 整集 MP4。',
  },
  {
    icon: 'lucide:cpu',
    title: 'ComfyUI 与本地推理队列',
    desc: '直连本机 ComfyUI（127.0.0.1:8188）与 Python TTS / Whisper 脚本，GPU 单并发通道防爆显存。',
  },
  {
    icon: 'lucide:layers',
    title: '多平台独立 Cookie 发行窗口',
    desc: '为抖音、快手、视频号、小红书、B 站分配独立隔离会话分区，支持多矩阵账号并行分发。',
  },
]

async function loadManifest() {
  try {
    const resp = await fetch(`${MANIFEST_URL}?t=${Date.now()}`, { cache: 'no-store' })
    if (resp.ok) {
      release.value = (await resp.json()) as DesktopReleaseManifest
    }
  } catch {
    // 尚未发布或网络异常时保持优雅降级状态
  } finally {
    loading.value = false
  }
}

function triggerDownload(url: string | undefined, platformLabel: string) {
  if (!url) {
    ElMessage.info(`${platformLabel} 安装包正在整理发布中，敬请期待`)
    return
  }
  const link = document.createElement('a')
  link.href = url
  link.target = '_blank'
  link.rel = 'noopener noreferrer'
  document.body.appendChild(link)
  link.click()
  link.remove()
}

onMounted(() => {
  void loadManifest()
})
</script>

<template>
  <section id="desktop-download" class="desktop-dl">
    <div class="desktop-dl__inner page">
      <div class="desktop-dl__surface">
        <div class="desktop-dl__head">
          <div class="desktop-dl__copy">
            <h2 class="desktop-dl__title">需要本地 GPU 合成或 ComfyUI 调度？下载 Nebula Studio 桌面工作站</h2>
            <p class="desktop-dl__desc">
              网页版专注随时随地的云端写作、定妆、分镜与 MCP 协作；安装 Nebula Studio 桌面端后，即可解锁「桌面工作站」菜单，直连本机显卡与本地素材目录。
            </p>
            <p class="desktop-dl__meta">
              <span>官方直链分发 · Windows / macOS</span>
              <span v-if="release?.version" class="desktop-dl__ver">v{{ release.version }}</span>
              <span v-if="release?.notes">
                {{ release.releaseDate ? `${release.releaseDate} · ` : '' }}{{ release.notes }}
              </span>
            </p>
          </div>

          <div class="desktop-dl__actions">
            <ElButton
              type="primary"
              size="large"
              :loading="loading"
              :disabled="!loading && !release?.windowsUrl"
              @click="triggerDownload(release?.windowsUrl, 'Windows')"
            >
              <Icon icon="lucide:download" class="desktop-dl__btn-icon" />
              {{ release?.windowsUrl ? `Windows 安装包${release.windowsSize ? ` (${release.windowsSize})` : ''}` : 'Windows 版即将发布' }}
            </ElButton>
            <ElButton
              size="large"
              plain
              :disabled="!loading && !release?.macUrl"
              @click="triggerDownload(release?.macUrl, 'macOS')"
            >
              <Icon icon="lucide:laptop" class="desktop-dl__btn-icon" />
              {{ release?.macUrl ? `macOS 安装包${release.macSize ? ` (${release.macSize})` : ''}` : 'macOS 版即将发布' }}
            </ElButton>
          </div>
        </div>

        <div class="desktop-dl__grid">
          <div v-for="item in highlights" :key="item.title" class="desktop-dl__item">
            <div class="desktop-dl__item-head">
              <Icon :icon="item.icon" class="desktop-dl__icon" />
              <h3 class="desktop-dl__item-title">{{ item.title }}</h3>
            </div>
            <p class="desktop-dl__item-desc">{{ item.desc }}</p>
          </div>
        </div>
      </div>
    </div>
  </section>
</template>

<style scoped lang="scss">
.desktop-dl {
  border-top: 1px solid var(--color-border);
  background: var(--color-bg-canvas);
}

.desktop-dl__surface {
  border: 1px solid var(--color-border);
  border-radius: var(--radius-2xl);
  background: var(--color-bg-surface);
  overflow: hidden;
}

.desktop-dl__head {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 1.5rem 2rem;
  padding: clamp(1.5rem, 3vw, 2.25rem);
  border-bottom: 1px solid var(--color-border);
}

.desktop-dl__copy {
  max-width: 41rem;
}

.desktop-dl__title {
  margin: 0;
  font-family: var(--font-serif);
  font-size: clamp(1.3rem, 2.2vw, 1.6rem);
  line-height: 1.32;
  font-weight: 700;
  letter-spacing: -0.015em;
  color: var(--color-text-primary);
  text-wrap: balance;
}

.desktop-dl__desc {
  margin: 0.65rem 0 0;
  font-size: 0.92rem;
  line-height: 1.68;
  color: var(--color-text-secondary);
}

.desktop-dl__meta {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 0.45rem 0.75rem;
  margin: 0.75rem 0 0;
  font-size: 0.8rem;
  color: var(--color-text-secondary);
}

.desktop-dl__ver {
  padding: 0.08rem 0.45rem;
  border-radius: 999px;
  background: var(--color-accent-soft);
  color: var(--color-accent-text);
  font-family: var(--font-mono);
  font-size: 0.74rem;
  font-weight: 700;
}

.desktop-dl__actions {
  display: flex;
  flex-wrap: wrap;
  gap: 0.75rem;
}

.desktop-dl__btn-icon {
  width: 0.98rem;
  height: 0.98rem;
  margin-right: 0.42rem;
}

.desktop-dl__grid {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  background: var(--color-bg-soft);
}

.desktop-dl__item {
  padding: 1.35rem 1.5rem;
  border-right: 1px solid var(--color-border);

  &:last-child {
    border-right: 0;
  }
}

.desktop-dl__item-head {
  display: flex;
  align-items: center;
  gap: 0.5rem;
  margin-bottom: 0.45rem;
}

.desktop-dl__icon {
  width: 1.05rem;
  height: 1.05rem;
  color: var(--color-brand);
  flex-shrink: 0;
}

.desktop-dl__item-title {
  margin: 0;
  font-size: 0.94rem;
  font-weight: 700;
  color: var(--color-text-primary);
}

.desktop-dl__item-desc {
  margin: 0;
  font-size: 0.84rem;
  line-height: 1.65;
  color: var(--color-text-secondary);
}

@media (max-width: 860px) {
  .desktop-dl__grid {
    grid-template-columns: minmax(0, 1fr);
  }

  .desktop-dl__item {
    border-right: 0;
    border-bottom: 1px solid var(--color-border);

    &:last-child {
      border-bottom: 0;
    }
  }
}
</style>

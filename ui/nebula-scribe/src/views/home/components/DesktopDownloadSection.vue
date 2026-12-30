<script setup lang="ts">
import { Icon } from '@iconify/vue'
import { ElButton, ElTag } from 'element-plus'

const RELEASES_URL = 'https://gitee.com/forwardable/nebula/releases'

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

function openReleases() {
  window.open(RELEASES_URL, '_blank', 'noopener,noreferrer')
}
</script>

<template>
  <section id="desktop-download" class="desktop-dl">
    <div class="desktop-dl__inner">
      <div class="desktop-dl__card">
        <div class="desktop-dl__head">
          <div class="desktop-dl__copy">
            <div class="desktop-dl__badges">
              <ElTag type="primary" effect="light" round size="small">Nebula Studio 桌面端</ElTag>
              <ElTag type="info" effect="plain" round size="small">Electron · Windows / macOS</ElTag>
            </div>
            <h2 class="desktop-dl__title">需要本地 GPU 合成或 ComfyUI 调度？下载桌面工作站</h2>
            <p class="desktop-dl__desc">
              网页版专注随时随地的云端写作、定妆、分镜与 MCP 协作；安装 Nebula Studio 桌面端后，即可解锁「桌面工作站」菜单，直连本机显卡与本地素材目录。
            </p>
          </div>

          <div class="desktop-dl__actions">
            <ElButton type="primary" size="large" @click="openReleases">
              <Icon icon="lucide:download" class="desktop-dl__btn-icon" />
              下载桌面工作站（Windows / macOS）
            </ElButton>
          </div>
        </div>

        <div class="desktop-dl__grid">
          <div v-for="item in highlights" :key="item.title" class="desktop-dl__item">
            <div class="desktop-dl__icon-box">
              <Icon :icon="item.icon" class="desktop-dl__icon" />
            </div>
            <div>
              <h3 class="desktop-dl__item-title">{{ item.title }}</h3>
              <p class="desktop-dl__item-desc">{{ item.desc }}</p>
            </div>
          </div>
        </div>
      </div>
    </div>
  </section>
</template>

<style scoped lang="scss">
.desktop-dl {
  padding: 2rem 1.5rem 4.5rem;
}

.desktop-dl__inner {
  max-width: 1120px;
  margin: 0 auto;
}

.desktop-dl__card {
  border: 1px solid var(--color-border);
  border-radius: 16px;
  background: var(--color-surface);
  padding: 2rem;
}

.desktop-dl__head {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 1.5rem;
  padding-bottom: 1.5rem;
  border-bottom: 1px solid var(--color-border);
}

.desktop-dl__copy {
  max-width: 680px;
}

.desktop-dl__badges {
  display: flex;
  flex-wrap: wrap;
  gap: 0.5rem;
  margin-bottom: 0.75rem;
}

.desktop-dl__title {
  margin: 0;
  font-size: 1.375rem;
  line-height: 1.35;
  font-weight: 700;
  color: var(--color-text);
}

.desktop-dl__desc {
  margin: 0.6rem 0 0;
  font-size: 0.925rem;
  line-height: 1.65;
  color: var(--color-text-secondary);
}

.desktop-dl__actions {
  display: flex;
  flex-wrap: wrap;
  gap: 0.75rem;
}

.desktop-dl__btn-icon {
  margin-right: 0.45rem;
  font-size: 1rem;
}

.desktop-dl__grid {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 1.25rem;
  margin-top: 1.5rem;

  @media (max-width: 860px) {
    grid-template-columns: 1fr;
  }
}

.desktop-dl__item {
  display: flex;
  gap: 0.85rem;
  align-items: flex-start;
  padding: 1rem;
  border-radius: 12px;
  border: 1px solid var(--color-border);
  background: var(--color-bg);
}

.desktop-dl__icon-box {
  flex-shrink: 0;
  width: 34px;
  height: 34px;
  border-radius: 10px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  background: var(--color-brand-soft);
  color: var(--color-brand);
}

.desktop-dl__icon {
  font-size: 1.1rem;
}

.desktop-dl__item-title {
  margin: 0 0 0.35rem;
  font-size: 0.95rem;
  font-weight: 600;
  color: var(--color-text);
}

.desktop-dl__item-desc {
  margin: 0;
  font-size: 0.825rem;
  line-height: 1.6;
  color: var(--color-text-secondary);
}
</style>

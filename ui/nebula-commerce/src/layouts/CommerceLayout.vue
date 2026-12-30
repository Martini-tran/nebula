<template>
  <el-container
    class="bg-[#f5f7fb] overflow-hidden"
    style="height: calc(100vh - var(--nebula-titlebar-height, 0px))"
  >
    <el-aside width="228px" class="bg-white border-r border-slate-200 flex flex-col h-full overflow-hidden">
      <div class="px-5 py-5 border-b border-slate-100">
        <div class="text-base font-bold text-slate-900 tracking-tight">Nebula Commerce</div>
        <div class="text-xs text-slate-500 mt-1">电商带货视频工业化工作台</div>
      </div>

      <el-menu
        :default-active="route.path"
        router
        class="border-none flex-1 min-h-0 overflow-y-auto py-2"
      >
        <el-menu-item index="/projects">
          <span>带货项目与分镜台</span>
        </el-menu-item>
        <el-menu-item index="/products">
          <span>商品与锁形资产库</span>
        </el-menu-item>
        <el-menu-item index="/templates">
          <span>爆款公式与提示词</span>
        </el-menu-item>
        <el-menu-item index="/compliance">
          <span>广告法合规体检</span>
        </el-menu-item>
        <el-menu-item index="/local-studio">
          <span>桌面本地工作站</span>
        </el-menu-item>
      </el-menu>

      <div class="p-4 border-t border-slate-100 text-xs text-slate-400">
        <div>独立服务端口：8086</div>
        <div class="mt-0.5">路由前缀：/commerce/**</div>
      </div>
    </el-aside>

    <el-container class="min-w-0">
      <el-header height="56px" class="bg-white border-b border-slate-200 flex items-center justify-between px-6">
        <div class="font-semibold text-slate-800">{{ route.meta.title || '工作台' }}</div>
        <div class="flex items-center gap-3 text-xs text-slate-500">
          <el-tag type="success" effect="plain" size="small">E1~E5 电商闸门已就绪</el-tag>
          <el-tag type="warning" effect="plain" size="small">9:16 安全区护栏</el-tag>
        </div>
      </el-header>

      <el-main class="p-6 overflow-y-auto">
        <router-view />
      </el-main>
    </el-container>
  </el-container>
</template>

<script setup lang="ts">
import { useRoute } from 'vue-router'

const route = useRoute()
</script>

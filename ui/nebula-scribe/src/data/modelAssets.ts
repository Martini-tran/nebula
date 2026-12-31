import type { ModelAsset } from '../types/modelAsset'

/**
 * 第一期 3D 模型资产库初始演示数据：
 * - 包含带 .glb（含骨骼走路动画）的可交互资产
 * - 包含无 .glb、仅上传 .blend/.fbx 展示说明备注文字的资产
 */
export const mockModelAssets: ModelAsset[] = [
  {
    id: 'mdl-robot-walk',
    name: '机甲原型 · 含走路与挥手动画',
    category: 'character',
    tags: ['科幻', '骨骼动画', '走路循环', 'Mixamo 兼容'],
    description:
      '标准人形骨骼比例机甲角色，内置 Walking / Running / Idle / Wave 等多组骨骼动画。适合在网页 3D 预览中暂停至指定迈步姿态后截取机位参考图，直接送入视觉定妆或分镜首帧生图。',
    source: 'glTF Sample Assets / Blender 导出',
    previewGlbUrl: 'https://modelviewer.dev/shared-assets/models/RobotExpressive.glb',
    files: [
      {
        id: 'mf-robot-glb',
        format: 'glb',
        fileName: 'RobotExpressive.glb',
        fileUrl: 'https://modelviewer.dev/shared-assets/models/RobotExpressive.glb',
        fileSize: 472_064,
        isPreview: true,
        remark: '网页 3D 预览版（含多组骨骼动画与 PBR 材质）',
        createdAt: '2026-12-28T10:20:00.000Z',
      },
      {
        id: 'mf-robot-fbx',
        format: 'fbx',
        fileName: 'RobotExpressive_Walking.fbx',
        fileUrl: 'https://modelviewer.dev/shared-assets/models/RobotExpressive.glb',
        fileSize: 1_845_200,
        isPreview: false,
        remark: 'Mixamo / Unity 通用骨骼动画源文件（演示占位）',
        createdAt: '2026-12-28T10:25:00.000Z',
      },
    ],
    usages: [
      {
        id: 'mu-1',
        workId: '1',
        workTitle: '演示作品 · 雾都纪事',
        usageType: 'casting_ref',
        targetName: '主角机甲定妆组',
        remark: '采用侧面 45° 行走姿态截图作为角色比例参考',
        createdAt: '2026-12-29T14:10:00.000Z',
      },
    ],
    createdAt: '2026-12-28T10:20:00.000Z',
    updatedAt: '2026-12-29T14:10:00.000Z',
  },
  {
    id: 'mdl-astronaut-01',
    name: '深空宇航员 · 写实道具装束',
    category: 'character',
    tags: ['宇航员', '硬表面', '全身定妆'],
    description:
      '高精度宇航服角色静态模型，头盔反光与背包管线结构清晰。可用于科幻短剧正侧面三视图摆拍，保证不同分镜下宇航服肩甲与头盔结构完全一致。',
    source: 'Blender 4.2 自建',
    previewGlbUrl: 'https://modelviewer.dev/shared-assets/models/Astronaut.glb',
    files: [
      {
        id: 'mf-astro-glb',
        format: 'glb',
        fileName: 'Astronaut.glb',
        fileUrl: 'https://modelviewer.dev/shared-assets/models/Astronaut.glb',
        fileSize: 2_845_120,
        isPreview: true,
        remark: '轻量 .glb 展示与截图版本',
        createdAt: '2026-12-27T09:00:00.000Z',
      },
    ],
    usages: [],
    createdAt: '2026-12-27T09:00:00.000Z',
    updatedAt: '2026-12-27T09:00:00.000Z',
  },
  {
    id: 'mdl-rainy-alley-blend',
    name: '雨夜旧巷 · Blender 场景工程',
    category: 'scene',
    tags: ['都市夜景', '街道', 'Blender 源文件'],
    description:
      '包含旧式砖墙巷道、霓虹灯箱、路灯与积水地面节点材质的 Blender 工程包（使用 Cycles 渲染设置）。\n\n【使用说明】\n1. 当前仅上传了 .blend 源文件与 .fbx 建筑白模，尚未导出 .glb 预览版，因此详情页仅展示本备注说明；\n2. 下载 .blend 后在 Blender 4.2+ 打开即可调整雨滴粒子与霓虹文字；\n3. 如需在网页端直接 360° 摆拍机位，可在 Blender 导出 glTF 2.0 (.glb) 后点击左侧「补充上传 .glb」开启 3D 预览。',
    source: 'Blender 4.2 自建',
    files: [
      {
        id: 'mf-alley-blend',
        format: 'blend',
        fileName: 'rainy_alley_scene_v2.blend',
        fileUrl: '',
        fileSize: 48_620_000,
        isPreview: false,
        remark: '完整工程文件（含灯光预设与积水着色器）',
        createdAt: '2026-12-30T16:30:00.000Z',
      },
      {
        id: 'mf-alley-fbx',
        format: 'fbx',
        fileName: 'rainy_alley_blockout.fbx',
        fileUrl: '',
        fileSize: 12_340_000,
        isPreview: false,
        remark: '街道建筑白模结构（可用于 UE/Unity 布局）',
        createdAt: '2026-12-30T16:32:00.000Z',
      },
    ],
    usages: [
      {
        id: 'mu-2',
        workId: '1',
        workTitle: '演示作品 · 雾都纪事',
        usageType: 'scene_asset',
        targetName: '第 1 集开场追逐戏',
        remark: '巷口俯拍构图基础场景',
        createdAt: '2026-12-30T18:00:00.000Z',
      },
    ],
    createdAt: '2026-12-30T16:30:00.000Z',
    updatedAt: '2026-12-30T18:00:00.000Z',
  },
]

---
name: ecom-video-pipeline
description: Nebula Commerce 电商带货视频工业化全流程总编导 Skill。负责将商品实拍图与卖点 Brief 端到端推进为高转化带货短视频（资产锁形 → 爆款公式拆镜与广告法合规体检 → 商品保真首帧审图 → 稳态微距/口播 I2V → MinIO 归档交付），严格执行 E1~E5 五道商业质量闸门。触发词：做带货视频、电商短视频、商品种草视频、生成带货分镜、ecommerce video pipeline。
---

# Nebula Commerce · 电商带货视频全流程总编导（E1~E5 闸门）

本 Skill 对应独立模块 `nebula-service-commerce`（路由 `/commerce/**`，MCP 端点 `POST /commerce/mcp`），用于端到端制作高转化、商品不畸变、符合广告法与平台安全区规范的电商带货短视频。

## 五道强制商业质量闸门

| 阶段 | 质量闸门 | 核心验收标准 |
| :--- | :--- | :--- |
| **阶段 0 · 资产锁形** | **E1 商品与达人定锚** | 商品已上传真实高清实拍主图（`primaryAssetId` 锁定）；出场达人与商业空镜场景状态 `locked` |
| **阶段 1 · 转化拆镜** | **E2 漏斗与合规体检** | 选用 4 大爆款公式（`FORMULA_PAS_SEEDING` / `FORMULA_UGC_TALKING` / `FORMULA_UNBOXING_MACRO` / `FORMULA_TVC_PREMIUM`）；S01 前 3 秒强钩子；口播字数 ≤ `durationSec × speakingRate × 0.9`；广告法违禁词 0 阻断 |
| **阶段 2 · 锁形首帧** | **E3 商品保真多模态审图** | 逐镜核查 6 项硬指标：商品外形比例一致、Logo/包装文字清晰无乱码、无色差、手握五指无穿模、达人五官一致、9:16 底部 22% 与右侧 15% 安全区干净 |
| **阶段 3 · 稳态运镜** | **E4 动效防变形与归档** | 使用 `ecom.video.i2v.product_macro` / `ecom.video.i2v.ugc_dialogue` 动静分离模板；严禁大甩手/快速翻面导致 Logo 融化；成片永久归档 MinIO |
| **阶段 4 · 交付与进化** | **E5 交付与模板进化** | 输出带货分镜视频包、高点击封面底图（`ecom.image.cover.high_ctr`）与合规报告；同类缺陷 ≥ 2 条记录进 `ecom_prompt_feedback` |

## 电商专属模板提示词编码速查

- `ecom.brief.extract`：商品详情页文案提炼结构化 Brief 与合规风险
- `ecom.storyboard.split`：爆款转化漏斗分镜拆镜
- `ecom.compliance.check`：广告法与平台违禁词审校与合规改写
- `ecom.image.product.studio`：商品锁形棚拍与场景融合
- `ecom.image.ugc.keyframe`：达人手持带货 UGC 首帧
- `ecom.video.i2v.product_macro`：商品微距质感展示 I2V
- `ecom.video.i2v.ugc_dialogue`：达人手持口播稳态 I2V
- `ecom.image.cover.high_ctr`：9:16 高点击带货封面底图

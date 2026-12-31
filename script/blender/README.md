# Nebula Scribe · Blender 4.x 无头导出与自动回传脚本

`export_nebula_previs.py` 是 Nebula Scribe 3D 制片工坊的标准无头执行脚本，**零第三方 Python 依赖**（仅依赖 Blender 内置 `bpy` 与标准库），支持以下两条出片路线：

## 1. 路线 A：3D 灰模预演 + Depth 深度图（供 AI 风格化重绘）

一次输出 3 个文件：
- `<shot>_preview.mp4`：Workbench 语义色块灰模预演视频
- `<shot>_frame0_depth.png`：第 1 帧归一化深度图（近白远黑，标准 ControlNet Depth）
- `<shot>_depth.mp4`：全镜归一化深度图视频（供 Wan + VACE / ControlNet Depth 强控重绘）

```bash
blender -b "ep01_chase.blend" --python script/blender/export_nebula_previs.py -- \
  --mode previs_depth --resolution 720x1280 --fps 16 \
  --start-frame 1 --end-frame 80 --shot-no S01 --output-dir ./nebula_exports
```

## 2. 路线 B：Blender 3D 直出成片（Eevee Next / Cycles）

输出最终 H.264 MP4 与第 1 帧封面图：

```bash
blender -b "ep02_courtyard.blend" --python script/blender/export_nebula_previs.py -- \
  --mode eevee_next --resolution 1920x1080 --fps 24 --samples 64 \
  --start-frame 1 --end-frame 120 --shot-no S01 --output-dir ./nebula_exports
```

## 3. 自动回传渲染进度并上传至 MinIO

配置环境变量 `NEBULA_API_KEY`（在「设置 / MCP 接入」页面生成），并在命令后追加 `--api-base` 与 `--job-id`：

```bash
# PowerShell
$env:NEBULA_API_KEY = "sk-your-key"
blender -b "ep01_chase.blend" --python script/blender/export_nebula_previs.py -- \
  --mode previs_depth --resolution 720x1280 --fps 16 --start-frame 1 --end-frame 80 \
  --shot-no S01 --api-base https://scribe.orccode.com/api/scribe --job-id 12
```

渲染过程中脚本会自动上报进度到「3D 渲染出片」队列，渲染完成后自动上传所有产物到 MinIO 并标记任务完成。

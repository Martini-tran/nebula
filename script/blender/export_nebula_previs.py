#!/usr/bin/env python3
"""
Nebula Scribe 3D 制片工坊 · Blender 4.x 无头导出与自动回传脚本
========================================================================
支持双路线：
  1. previs_depth（3D 灰模预演 + AI 重绘）：
     一次输出三件套：
       - <shot>_preview.mp4      语义色块灰模预演视频（Workbench）
       - <shot>_frame0_depth.png 第 1 帧归一化黑白深度图（近白远黑，ControlNet Depth 标准）
       - <shot>_depth.mp4        全镜归一化深度图视频（供 Wan + VACE / ControlNet Depth 驱动）
  2. eevee_next / cycles（Blender 3D 直出成片）：
     输出：
       - <shot>_final.mp4        3D 渲染最终 MP4 视频
       - <shot>_poster.png       第 1 帧封面图（可选参考）

零第三方依赖（仅使用 Blender 内置 bpy + Python 标准库），可选通过 --api-base / --api-key / --job-id
将渲染进度实时回传 Nebula Scribe 并自动上传所有产物到 MinIO。

典型用法：
  blender -b ep01_chase.blend --python script/blender/export_nebula_previs.py -- \\
    --mode previs_depth --ratio 9:16 --fps 16 --start-frame 1 --end-frame 80 \\
    --shot-no S01 --output-dir ./exports \\
    --api-base https://scribe.orccode.com/api/scribe --job-id 12 --api-key sk-xxx

说明：
  - 也可设置环境变量 NEBULA_API_KEY 避免命令行暴露密钥。
  - 本脚本不会覆盖保存原 .blend 文件。
"""

from __future__ import annotations

import argparse
import json
import mimetypes
import os
import sys
import traceback
import urllib.error
import urllib.request
import uuid
from pathlib import Path
from typing import Dict, List, Optional, Tuple


RATIO_DEFAULTS: Dict[str, Tuple[int, int]] = {
    "9:16": (720, 1280),
    "16:9": (1280, 720),
    "1:1": (1024, 1024),
}


def parse_cli_args(argv: List[str]) -> argparse.Namespace:
    """提取 Blender `--` 之后的业务命令行参数。"""
    if "--" in argv:
        user_argv = argv[argv.index("--") + 1 :]
    else:
        user_argv = argv[1:]

    parser = argparse.ArgumentParser(
        description="Nebula Scribe Blender 无头导出脚本（支持 3D 直出与 Depth 预演双路线）"
    )
    parser.add_argument(
        "--mode",
        choices=["previs_depth", "eevee_next", "cycles"],
        default="previs_depth",
        help="输出路线：previs_depth（灰模+Depth三件套）| eevee_next | cycles（3D直出）",
    )
    parser.add_argument(
        "--ratio",
        choices=["9:16", "16:9", "1:1"],
        default="9:16",
        help="画幅比例预设（未指定 --resolution 时生效）",
    )
    parser.add_argument(
        "--resolution",
        default="",
        help="显式像素分辨率，如 720x1280 / 1080x1920 / 1920x1080",
    )
    parser.add_argument(
        "--fps",
        type=int,
        default=0,
        help="目标帧率（默认 previs_depth=16, eevee_next/cycles=24）",
    )
    parser.add_argument(
        "--samples",
        type=int,
        default=0,
        help="渲染采样数（默认 previs_depth=16, eevee_next=64, cycles=128）",
    )
    parser.add_argument(
        "--start-frame",
        type=int,
        default=None,
        help="起始帧（默认读取 .blend 场景 frame_start）",
    )
    parser.add_argument(
        "--end-frame",
        type=int,
        default=None,
        help="结束帧（默认读取 .blend 场景 frame_end）",
    )
    parser.add_argument(
        "--shot-no",
        default="S01",
        help="文件名前缀（如 S01）",
    )
    parser.add_argument(
        "--output-dir",
        default="",
        help="本地输出目录（默认当前目录 ./nebula_exports）",
    )
    parser.add_argument(
        "--api-base",
        default=os.environ.get("NEBULA_API_BASE", ""),
        help="可选：Nebula Scribe API 根地址，如 https://scribe.orccode.com/api/scribe",
    )
    parser.add_argument(
        "--api-key",
        default=os.environ.get("NEBULA_API_KEY", ""),
        help="可选：Nebula API Key（也可通过环境变量 NEBULA_API_KEY 传入）",
    )
    parser.add_argument(
        "--auth-token",
        default=os.environ.get("NEBULA_AUTH_TOKEN", ""),
        help="可选：登录态 Bearer Token（供桌面端通过环境变量 NEBULA_AUTH_TOKEN 安全透传）",
    )
    parser.add_argument(
        "--job-id",
        default="",
        help="可选：Nebula 3D 渲染任务 ID，传入后自动上报进度并上传产物至 MinIO",
    )
    parser.add_argument(
        "--self-test",
        action="store_true",
        help="脱离 Blender 执行参数解析与 HTTP 编码自检",
    )
    return parser.parse_args(user_argv)


def resolve_resolution(ratio: str, resolution_str: str) -> Tuple[int, int]:
    """解析目标输出分辨率（保证偶数宽高满足 H.264 编码要求）。"""
    if resolution_str:
        clean = resolution_str.lower().replace("×", "x").strip()
        if "x" in clean:
            parts = clean.split("x", 1)
            w = max(64, int(parts[0].strip()))
            h = max(64, int(parts[1].strip()))
            return (w - (w % 2), h - (h % 2))
    return RATIO_DEFAULTS.get(ratio, (720, 1280))


def sanitize_prefix(shot_no: str) -> str:
    """生成安全的文件名前缀。"""
    cleaned = "".join(ch for ch in (shot_no or "S01") if ch.isalnum() or ch in ("-", "_"))
    return cleaned or "S01"


def emit_progress(pct: int, detail: str) -> None:
    """打印可供 Nebula Studio 桌面端正则解析的标准进度日志。"""
    clamped = max(0, min(100, int(pct)))
    print(f"[NEBULA_PROGRESS] {clamped}% {detail}", flush=True)


def build_multipart_body(
    fields: Dict[str, str],
    file_field: str,
    file_path: Path,
) -> Tuple[bytes, str]:
    """零依赖构造标准 multipart/form-data 请求体。"""
    boundary = f"----NebulaBoundary{uuid.uuid4().hex}"
    chunks: List[bytes] = []

    for key, val in fields.items():
        chunks.append(f"--{boundary}\r\n".encode("utf-8"))
        chunks.append(f'Content-Disposition: form-data; name="{key}"\r\n\r\n'.encode("utf-8"))
        chunks.append(str(val).encode("utf-8"))
        chunks.append(b"\r\n")

    mime_type = mimetypes.guess_type(file_path.name)[0] or "application/octet-stream"
    file_bytes = file_path.read_bytes()
    chunks.append(f"--{boundary}\r\n".encode("utf-8"))
    chunks.append(
        f'Content-Disposition: form-data; name="{file_field}"; filename="{file_path.name}"\r\n'.encode(
            "utf-8"
        )
    )
    chunks.append(f"Content-Type: {mime_type}\r\n\r\n".encode("utf-8"))
    chunks.append(file_bytes)
    chunks.append(b"\r\n")
    chunks.append(f"--{boundary}--\r\n".encode("utf-8"))
    return b"".join(chunks), f"multipart/form-data; boundary={boundary}"


class NebulaApiClient:
    """轻量级 Nebula Scribe Studio3D 回调与上传客户端（同时支持 apikey 与登录态 Bearer Token）。"""

    def __init__(self, api_base: str, api_key: str, job_id: str, auth_token: str = "") -> None:
        self.api_base = api_base.rstrip("/")
        self.api_key = (api_key or "").strip()
        self.auth_token = (auth_token or "").strip()
        self.job_id = str(job_id or "").strip()
        self.enabled = bool(self.api_base and self.job_id and (self.api_key or self.auth_token))

    def _headers(self, content_type: Optional[str] = None) -> Dict[str, str]:
        headers = {
            "Accept": "application/json",
            "User-Agent": "NebulaBlenderExporter/1.0",
        }
        if self.api_key:
            headers["apikey"] = self.api_key
        elif self.auth_token:
            token = self.auth_token
            headers["Authorization"] = token if token.lower().startswith("bearer ") else f"Bearer {token}"
        if content_type:
            headers["Content-Type"] = content_type
        return headers

    def update_status(self, status: str, progress: int, error_message: Optional[str] = None) -> None:
        if not self.enabled:
            return
        url = f"{self.api_base}/studio3d/renders/{self.job_id}/status"
        payload: Dict[str, object] = {
            "status": status,
            "progress": max(0, min(100, int(progress))),
        }
        if error_message:
            payload["errorMessage"] = error_message[:950]
        body = json.dumps(payload).encode("utf-8")
        req = urllib.request.Request(
            url, data=body, headers=self._headers("application/json"), method="PUT"
        )
        try:
            with urllib.request.urlopen(req, timeout=20) as resp:
                resp.read()
        except Exception as exc:
            print(f"[nebula-warn] 上报进度失败 ({status} {progress}%): {exc}", flush=True)

    def upload_output(self, kind: str, file_path: Path, mark_succeeded: bool = False) -> None:
        if not self.enabled:
            return
        url = f"{self.api_base}/studio3d/renders/{self.job_id}/outputs/upload"
        body, content_type = build_multipart_body(
            fields={
                "kind": kind,
                "markSucceeded": "true" if mark_succeeded else "false",
            },
            file_field="file",
            file_path=file_path,
        )
        req = urllib.request.Request(
            url, data=body, headers=self._headers(content_type), method="POST"
        )
        print(
            f"[nebula-upload] 正在上传 {kind} ({file_path.name}, {file_path.stat().st_size / 1024:.1f} KB) ...",
            flush=True,
        )
        try:
            with urllib.request.urlopen(req, timeout=180) as resp:
                raw = resp.read().decode("utf-8", errors="replace")
                print(f"[nebula-upload] {kind} 上传完成 HTTP {resp.status}", flush=True)
                if '"code":200' not in raw and '"code": 200' not in raw:
                    print(f"[nebula-warn] 响应内容: {raw[:300]}", flush=True)
        except urllib.error.HTTPError as exc:
            err_body = exc.read().decode("utf-8", errors="replace")
            raise RuntimeError(f"上传产物 {kind} 失败 (HTTP {exc.code}): {err_body[:300]}") from exc


def pick_eevee_engine(scene) -> str:
    """兼容 Blender 4.2+ BLENDER_EEVEE_NEXT 与旧版 BLENDER_EEVEE。"""
    items = set(scene.render.bl_rna.properties["engine"].enum_items.keys())
    if "BLENDER_EEVEE_NEXT" in items:
        return "BLENDER_EEVEE_NEXT"
    return "BLENDER_EEVEE"


def configure_mp4_output(scene, output_path: Path, fps: int) -> None:
    """配置通用 H.264 MP4 输出格式（YUV420P 高兼容性，适配浏览器与视频平台）。"""
    render = scene.render
    render.filepath = str(output_path)
    render.fps = fps
    render.fps_base = 1.0
    render.image_settings.file_format = "FFMPEG"
    render.image_settings.color_mode = "RGB"
    render.ffmpeg.format = "MPEG4"
    render.ffmpeg.codec = "H264"
    render.ffmpeg.constant_rate_factor = "HIGH"
    render.ffmpeg.ffmpeg_preset = "GOOD"
    render.ffmpeg.audio_codec = "NONE"


def configure_png_output(scene, output_path: Path, grayscale: bool = False) -> None:
    """配置单帧 PNG 图像输出。"""
    render = scene.render
    render.filepath = str(output_path)
    render.image_settings.file_format = "PNG"
    render.image_settings.color_mode = "BW" if grayscale else "RGB"
    render.image_settings.color_depth = "8"


def configure_cycles_gpu(bpy_mod, scene, samples: int) -> None:
    """尝试为 Cycles 启用 GPU 加速，不可用时安全回退 CPU。"""
    scene.render.engine = "CYCLES"
    scene.cycles.samples = samples
    scene.cycles.use_denoising = True
    try:
        prefs = bpy_mod.context.preferences.addons["cycles"].preferences
        for backend in ("OPTIX", "CUDA", "HIP", "ONEAPI", "METAL"):
            try:
                prefs.compute_device_type = backend
                prefs.get_devices()
                gpu_found = False
                for dev in prefs.devices:
                    if dev.type != "CPU":
                        dev.use = True
                        gpu_found = True
                if gpu_found:
                    scene.cycles.device = "GPU"
                    print(f"[nebula-cycles] 已启用 GPU 加速 ({backend})", flush=True)
                    return
            except Exception:
                continue
    except Exception:
        pass
    scene.cycles.device = "CPU"
    print("[nebula-cycles] 未探测到可用 GPU，使用 CPU 渲染", flush=True)


def setup_depth_compositor(scene) -> None:
    """搭建标准归一化深度图合成节点（近白远黑，直接对齐 ControlNet / VACE Depth）。"""
    scene.view_layers[0].use_pass_z = True
    scene.use_nodes = True
    tree = scene.node_tree
    if tree is None:
        raise RuntimeError("当前 Blender 场景无法启用合成器节点树（scene.node_tree 为空）")
    tree.nodes.clear()

    rl = tree.nodes.new("CompositorNodeRLayers")
    rl.location = (-400, 0)

    norm = tree.nodes.new("CompositorNodeNormalize")
    norm.location = (-140, 0)

    inv = tree.nodes.new("CompositorNodeInvert")
    inv.location = (100, 0)
    if "Fac" in inv.inputs:
        inv.inputs["Fac"].default_value = 1.0

    comp = tree.nodes.new("CompositorNodeComposite")
    comp.location = (360, 0)

    depth_socket = rl.outputs.get("Depth") or rl.outputs.get("Z")
    if depth_socket is None:
        raise RuntimeError("Render Layers 节点未找到 Depth/Z 输出接口，请检查 view_layer.use_pass_z")

    tree.links.new(depth_socket, norm.inputs[0])
    tree.links.new(norm.outputs[0], inv.inputs["Color"] if "Color" in inv.inputs else inv.inputs[1])
    tree.links.new(inv.outputs[0], comp.inputs["Image"] if "Image" in comp.inputs else comp.inputs[0])


def run_blender_export(args: argparse.Namespace) -> None:
    """执行 Blender 渲染主流程（自动处理双路线与实时进度回传）。"""
    import bpy  # type: ignore

    scene = bpy.context.scene
    if scene.camera is None:
        raise RuntimeError("当前 .blend 场景没有激活摄影机（scene.camera 为空），请先设置主摄像机")

    width, height = resolve_resolution(args.ratio, args.resolution)
    fps = args.fps if args.fps > 0 else (16 if args.mode == "previs_depth" else 24)
    samples = args.samples if args.samples > 0 else (
        16 if args.mode == "previs_depth" else (64 if args.mode == "eevee_next" else 128)
    )
    start_frame = args.start_frame if args.start_frame is not None else int(scene.frame_start)
    end_frame = args.end_frame if args.end_frame is not None else int(scene.frame_end)
    if end_frame < start_frame:
        end_frame = start_frame

    prefix = sanitize_prefix(args.shot_no)
    if args.output_dir:
        out_dir = Path(args.output_dir).expanduser().resolve()
    else:
        blend_path = Path(bpy.data.filepath) if bpy.data.filepath else Path.cwd() / "scene.blend"
        out_dir = (blend_path.parent / "nebula_exports").resolve()
    out_dir.mkdir(parents=True, exist_ok=True)

    api = NebulaApiClient(args.api_base, args.api_key, args.job_id, args.auth_token)

    scene.render.resolution_x = width
    scene.render.resolution_y = height
    scene.render.resolution_percentage = 100
    scene.frame_start = start_frame
    scene.frame_end = end_frame

    total_frames = max(1, end_frame - start_frame + 1)
    phase_state = {"name": "init", "base": 5, "span": 80, "last_sent": -1}

    def on_render_post(_scene, _depsgraph=None):
        cur = max(start_frame, int(_scene.frame_current))
        done = min(total_frames, cur - start_frame + 1)
        pct = phase_state["base"] + int(done * phase_state["span"] / total_frames)
        emit_progress(pct, f"phase={phase_state['name']} frame={cur}/{end_frame}")
        if pct - phase_state["last_sent"] >= 8 or done == total_frames:
            phase_state["last_sent"] = pct
            api.update_status("running", min(92, pct))

    bpy.app.handlers.render_post.append(on_render_post)

    try:
        emit_progress(5, f"mode={args.mode} res={width}x{height} fps={fps} frames={start_frame}-{end_frame}")
        api.update_status("running", 5)

        if args.mode == "previs_depth":
            preview_mp4 = out_dir / f"{prefix}_preview.mp4"
            frame0_png = out_dir / f"{prefix}_frame0_depth.png"
            depth_mp4 = out_dir / f"{prefix}_depth.mp4"

            # Pass 1: Workbench 语义色块灰模预演视频
            phase_state.update({"name": "previs_video", "base": 5, "span": 40, "last_sent": 5})
            scene.use_nodes = False
            scene.render.engine = "BLENDER_WORKBENCH"
            try:
                scene.display.shading.light = "STUDIO"
                scene.display.shading.color_type = "MATERIAL"
            except Exception:
                pass
            configure_mp4_output(scene, preview_mp4, fps)
            bpy.ops.render.render(animation=True)

            # Pass 2: 归一化 Depth（需要 Eevee 产出精确 Z-Buffer Depth Pass）
            eevee_engine = pick_eevee_engine(scene)
            scene.render.engine = eevee_engine
            if hasattr(scene, "eevee") and hasattr(scene.eevee, "taa_render_samples"):
                scene.eevee.taa_render_samples = max(4, min(samples, 32))
            setup_depth_compositor(scene)

            # Pass 2A: 第 1 帧深度图 PNG
            phase_state.update({"name": "depth_frame0", "base": 46, "span": 4, "last_sent": 46})
            scene.frame_set(start_frame)
            configure_png_output(scene, frame0_png, grayscale=True)
            bpy.ops.render.render(write_still=True)

            # Pass 2B: 全镜深度图视频 MP4
            phase_state.update({"name": "depth_video", "base": 50, "span": 38, "last_sent": 50})
            configure_mp4_output(scene, depth_mp4, fps)
            bpy.ops.render.render(animation=True)

            emit_progress(92, "uploading 3 previs/depth outputs")
            api.upload_output("previs_video", preview_mp4, mark_succeeded=False)
            api.upload_output("depth_frame0", frame0_png, mark_succeeded=False)
            api.upload_output("depth_video", depth_mp4, mark_succeeded=True)
            emit_progress(100, f"done outputs={preview_mp4.name},{depth_mp4.name},{frame0_png.name}")
        else:
            final_mp4 = out_dir / f"{prefix}_final.mp4"
            poster_png = out_dir / f"{prefix}_poster.png"

            if args.mode == "cycles":
                configure_cycles_gpu(bpy, scene, samples)
            else:
                scene.render.engine = pick_eevee_engine(scene)
                if hasattr(scene, "eevee") and hasattr(scene.eevee, "taa_render_samples"):
                    scene.eevee.taa_render_samples = samples

            phase_state.update({"name": "final_video", "base": 5, "span": 83, "last_sent": 5})
            configure_mp4_output(scene, final_mp4, fps)
            bpy.ops.render.render(animation=True)

            # 输出第 1 帧静态封面图便于本地核对
            scene.frame_set(start_frame)
            configure_png_output(scene, poster_png, grayscale=False)
            bpy.ops.render.render(write_still=True)

            emit_progress(92, f"uploading final_video {final_mp4.name}")
            api.upload_output("final_video", final_mp4, mark_succeeded=True)
            emit_progress(100, f"done output={final_mp4.name}")

    except Exception as exc:
        err_text = f"{type(exc).__name__}: {exc}"
        print(f"[nebula-error] {err_text}", flush=True)
        traceback.print_exc()
        api.update_status("failed", phase_state.get("last_sent", 0), err_text)
        raise
    finally:
        if on_render_post in bpy.app.handlers.render_post:
            bpy.app.handlers.render_post.remove(on_render_post)


def run_self_test() -> None:
    """脱离 Blender 的快速自检，验证参数解析与 multipart 编码。"""
    parsed = parse_cli_args(
        [
            "blender",
            "-b",
            "scene.blend",
            "--",
            "--mode",
            "previs_depth",
            "--ratio",
            "9:16",
            "--resolution",
            "720×1280",
            "--fps",
            "16",
            "--shot-no",
            "S01",
        ]
    )
    assert parsed.mode == "previs_depth"
    assert resolve_resolution(parsed.ratio, parsed.resolution) == (720, 1280)
    assert sanitize_prefix("S01 · test") == "S01test"
    tmp = Path(__file__)
    body, ctype = build_multipart_body({"kind": "depth_frame0"}, "file", tmp)
    assert ctype.startswith("multipart/form-data; boundary=")
    assert b"depth_frame0" in body
    print("[self-test] export_nebula_previs.py OK")


def main() -> None:
    args = parse_cli_args(sys.argv)
    if args.self_test:
        run_self_test()
        return
    run_blender_export(args)


if __name__ == "__main__":
    main()

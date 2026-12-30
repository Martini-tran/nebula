#!/usr/bin/env python3
"""
Nebula Studio 桌面端安装包发布脚本（托管到自有首尔 MinIO，不依赖 GitHub/Gitee）

发布位置：
  - 版本清单：https://s3.orccode.com/public/releases/nebula-studio/latest.json
  - 安装包：  https://s3.orccode.com/public/releases/nebula-studio/<文件名>

用法示例：
  python deploy/seoul/publish-desktop.py --version 1.0.0 --win desktop/nebula-studio/release/Nebula-Studio-Setup-1.0.0.exe --notes "支持本地 FFmpeg GPU 合成"
  python deploy/seoul/publish-desktop.py --version 1.0.0 --win dist/win.exe --mac dist/mac.dmg
  python deploy/seoul/publish-desktop.py --init-placeholder   # 仅写入初始占位 latest.json
"""

import argparse
import datetime
import json
import os
import sys
from pathlib import Path

import paramiko

PUBLIC_BASE = "https://s3.orccode.com/public/releases/nebula-studio"
REMOTE_TMP = "/tmp/nebula-desktop-release"


def fast_upload(ssh: paramiko.SSHClient, local_path: Path, remote_path: str) -> None:
    size_mb = local_path.stat().st_size / (1024 * 1024)
    print(f"[publish] Uploading {local_path.name} ({size_mb:.1f} MB) -> {remote_path}", flush=True)
    chan = ssh.get_transport().open_session(window_size=16 * 1024 * 1024, max_packet_size=1024 * 1024)
    chan.exec_command(f"cat > {remote_path}")
    with open(local_path, "rb") as fp:
        while True:
            chunk = fp.read(256 * 1024)
            if not chunk:
                break
            chan.sendall(chunk)
    chan.shutdown_write()
    rc = chan.recv_exit_status()
    chan.close()
    if rc != 0:
        raise RuntimeError(f"上传失败: {local_path} (rc={rc})")


def format_size(size_bytes: int) -> str:
    mb = size_bytes / (1024 * 1024)
    return f"{mb:.1f} MB"


def main() -> None:
    parser = argparse.ArgumentParser(description="发布 Nebula Studio 桌面端安装包到自有 MinIO 公开桶")
    parser.add_argument("--version", default="0.1.0", help="版本号，如 1.0.0")
    parser.add_argument("--win", help="Windows 安装包路径（.exe）")
    parser.add_argument("--mac", help="macOS 安装包路径（.dmg）")
    parser.add_argument("--notes", default="", help="本次版本更新说明")
    parser.add_argument("--init-placeholder", action="store_true", help="仅初始化占位 latest.json")
    args = parser.parse_args()

    host = os.environ.get("SEOUL_HOST", "43.133.71.130")
    user = os.environ.get("SEOUL_USER", "ubuntu")
    pwd = os.environ.get("SEOUL_PASS", "Luxq@0801")

    manifest = {
        "version": args.version,
        "releaseDate": datetime.date.today().isoformat(),
        "notes": args.notes or ("桌面端安装包整理中，发布后将开放直链下载。" if args.init_placeholder else ""),
        "windowsUrl": "",
        "windowsSize": "",
        "macUrl": "",
        "macSize": "",
    }

    ssh = paramiko.SSHClient()
    ssh.set_missing_host_key_policy(paramiko.AutoAddPolicy())
    ssh.connect(host, username=user, password=pwd, timeout=15)

    try:
        ssh.exec_command(f"mkdir -p {REMOTE_TMP}")[1].channel.recv_exit_status()
        uploaded_files = []

        if args.win:
            p = Path(args.win)
            if not p.is_file():
                raise FileNotFoundError(f"找不到 Windows 安装包: {p}")
            remote_name = p.name
            fast_upload(ssh, p, f"{REMOTE_TMP}/{remote_name}")
            uploaded_files.append(remote_name)
            manifest["windowsUrl"] = f"{PUBLIC_BASE}/{remote_name}"
            manifest["windowsSize"] = format_size(p.stat().st_size)

        if args.mac:
            p = Path(args.mac)
            if not p.is_file():
                raise FileNotFoundError(f"找不到 macOS 安装包: {p}")
            remote_name = p.name
            fast_upload(ssh, p, f"{REMOTE_TMP}/{remote_name}")
            uploaded_files.append(remote_name)
            manifest["macUrl"] = f"{PUBLIC_BASE}/{remote_name}"
            manifest["macSize"] = format_size(p.stat().st_size)

        # Write latest.json
        sftp = ssh.open_sftp()
        with sftp.file(f"{REMOTE_TMP}/latest.json", "w") as fp:
            fp.write(json.dumps(manifest, ensure_ascii=False, indent=2))
        sftp.close()
        uploaded_files.append("latest.json")

        # Put files into MinIO via mc or direct S3 PUT inside Seoul host
        put_cmds = "\n".join(
            f'docker run --rm --network nebula-seoul_nebula-net '
            f'-v {REMOTE_TMP}:/src:ro '
            f'-e MC_HOST_local="http://${{MINIO_ACCESS_KEY}}:${{MINIO_SECRET_KEY}}@minio:9000" '
            f'minio/mc:RELEASE.2025-04-16T18-13-26Z cp "/src/{fn}" "local/public/releases/nebula-studio/{fn}"'
            for fn in uploaded_files
        )

        cmd = f"""echo '{pwd}' | sudo -S bash -c '
set -e
cd /opt/nebula-seoul
MINIO_ACCESS_KEY=$(grep -E "^MINIO_ACCESS_KEY=" .env | head -1 | cut -d= -f2-)
MINIO_SECRET_KEY=$(grep -E "^MINIO_SECRET_KEY=" .env | head -1 | cut -d= -f2-)
{put_cmds}
rm -rf {REMOTE_TMP}
'"""
        stdin, stdout, stderr = ssh.exec_command(cmd, get_pty=True)
        for line in iter(stdout.readline, ""):
            sys.stdout.write(line)
            sys.stdout.flush()
        rc = stdout.channel.recv_exit_status()
        if rc != 0:
            raise RuntimeError(f"上传至 MinIO 失败 (rc={rc})")
    finally:
        ssh.close()

    print(f"[publish] 发布成功！Manifest: {PUBLIC_BASE}/latest.json", flush=True)


if __name__ == "__main__":
    main()

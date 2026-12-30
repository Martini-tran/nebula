#!/usr/bin/env python3
"""
Nebula 首尔节点本地打包 + 分服务独立上传部署脚本（彻底取代 nebula-all 与服务器构建）

用法示例：
  python deploy/seoul/deploy-backend.py scribe                 # 只打包并发布 scribe
  python deploy/seoul/deploy-backend.py manager scribe         # 打包并发布 manager + scribe
  python deploy/seoul/deploy-backend.py gateway manager scribe # 发布全部三个独立服务
  python deploy/seoul/deploy-backend.py scribe --skip-build    # 跳过 mvn，直接上传现有 JAR

环境变量（可选，默认读取首尔节点配置）：
  SEOUL_HOST=43.133.71.130
  SEOUL_USER=ubuntu
  SEOUL_PASS=...
"""

import argparse
import glob
import os
import subprocess
import sys
from pathlib import Path

import paramiko

REPO_ROOT = Path(__file__).resolve().parents[2]
COMPOSE_FILE = REPO_ROOT / "deploy" / "seoul" / "docker-compose.yml"
REMOTE_DIR = "/opt/nebula-seoul"

SERVICE_MAP = {
    "gateway": {
        "module": "nebula-services/nebula-service-gateway",
        "jar_glob": "nebula-service-gateway-*.jar",
        "remote_jar": f"{REMOTE_DIR}/jars/nebula-service-gateway.jar",
    },
    "manager": {
        "module": "nebula-services/nebula-service-manager",
        "jar_glob": "nebula-service-manager-*-app.jar",
        "remote_jar": f"{REMOTE_DIR}/jars/nebula-service-manager.jar",
    },
    "scribe": {
        "module": "nebula-services/nebula-service-scribe",
        "jar_glob": "nebula-service-scribe-*-app.jar",
        "remote_jar": f"{REMOTE_DIR}/jars/nebula-service-scribe.jar",
    },
}


def pick_latest_jar(service: str) -> Path:
    cfg = SERVICE_MAP[service]
    target_dir = REPO_ROOT / cfg["module"] / "target"
    candidates = [
        Path(p)
        for p in glob.glob(str(target_dir / cfg["jar_glob"]))
        if not p.endswith(".original") and "-sources.jar" not in p
    ]
    if not candidates:
        raise FileNotFoundError(f"未找到 {service} 可执行 JAR: {target_dir / cfg['jar_glob']}")
    candidates.sort(key=lambda p: p.stat().st_mtime, reverse=True)
    return candidates[0]


def local_maven_build(services: list[str], offline: bool) -> None:
    modules = ",".join(SERVICE_MAP[s]["module"] for s in services)
    cmd = ["mvn"]
    if offline:
        cmd.append("-o")
    cmd += [
        "-f",
        str(REPO_ROOT / "pom.xml"),
        "-pl",
        modules,
        "-am",
        "package",
        "-DskipTests",
        "-Dmaven.test.skip=true",
    ]
    print(f"[build] {' '.join(cmd)}", flush=True)
    res = subprocess.run(cmd, cwd=str(REPO_ROOT), shell=(os.name == "nt"))
    if res.returncode != 0:
        raise SystemExit(res.returncode)


def fast_upload(ssh: paramiko.SSHClient, local_path: Path, remote_path: str) -> None:
    size_mb = local_path.stat().st_size / (1024 * 1024)
    tmp_remote = remote_path + ".uploading"
    print(f"[upload] {local_path.name} ({size_mb:.1f} MB) -> {remote_path}", flush=True)
    chan = ssh.get_transport().open_session(window_size=16 * 1024 * 1024, max_packet_size=1024 * 1024)
    chan.exec_command(f"cat > {tmp_remote} && mv -f {tmp_remote} {remote_path}")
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
        raise RuntimeError(f"上传失败: {local_path} -> {remote_path} (rc={rc})")
    print(f"[upload] {local_path.name} OK", flush=True)


def run_remote(ssh: paramiko.SSHClient, cmd: str) -> None:
    stdin, stdout, stderr = ssh.exec_command(cmd, get_pty=True)
    for line in iter(stdout.readline, ""):
        sys.stdout.write(line)
        sys.stdout.flush()
    rc = stdout.channel.recv_exit_status()
    if rc != 0:
        raise RuntimeError(f"远端命令执行失败 (rc={rc})")


def main() -> None:
    parser = argparse.ArgumentParser(description="Nebula 首尔独立服务本地打包与部署工具")
    parser.add_argument("services", nargs="+", choices=list(SERVICE_MAP.keys()), help="要发布的服务列表")
    parser.add_argument("--skip-build", action="store_true", help="跳过本地 mvn package，直接上传现有 JAR")
    parser.add_argument("--online", action="store_true", help="允许 Maven 联网拉依赖（默认离线 -o）")
    parser.add_argument("--sync-compose", action="store_true", help="同步上传 deploy/seoul/docker-compose.yml")
    args = parser.parse_args()

    host = os.environ.get("SEOUL_HOST", "43.133.71.130")
    user = os.environ.get("SEOUL_USER", "ubuntu")
    pwd = os.environ.get("SEOUL_PASS", "Luxq@0801")

    if not args.skip_build:
        local_maven_build(args.services, offline=not args.online)

    ssh = paramiko.SSHClient()
    ssh.set_missing_host_key_policy(paramiko.AutoAddPolicy())
    print(f"[deploy] Connecting to {user}@{host} ...", flush=True)
    ssh.connect(host, username=user, password=pwd, timeout=15)
    ssh.get_transport().set_keepalive(15)

    try:
        if args.sync_compose:
            fast_upload(ssh, COMPOSE_FILE, f"{REMOTE_DIR}/docker-compose.yml")

        for svc in args.services:
            jar = pick_latest_jar(svc)
            fast_upload(ssh, jar, SERVICE_MAP[svc]["remote_jar"])

        svc_list = " ".join(args.services)
        run_remote(
            ssh,
            f"echo '{pwd}' | sudo -S bash -c 'cd {REMOTE_DIR} && "
            f"docker rm -f nebula-all 2>/dev/null || true && "
            f"rm -f {REMOTE_DIR}/jars/nebula-service-all.jar 2>/dev/null || true && "
            f"docker compose up -d --force-recreate --no-deps {svc_list} && "
            f"docker ps --format \"table {{{{.Names}}}}\\t{{{{.Status}}}}\\t{{{{.Ports}}}}\"'",
        )
    finally:
        ssh.close()

    print(f"[deploy] 完成：{', '.join(args.services)}", flush=True)


if __name__ == "__main__":
    main()

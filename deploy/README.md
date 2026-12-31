# Nebula 部署套件

当前采用 **双节点完全隔离 + PostgreSQL 17（pgvector）+ 本地打 JAR 直传** 方案，不再使用 WireGuard 跨国转发、MySQL 与 `nebula-all` 聚合容器：

```text
首尔节点 (2c4g · 43.133.71.130) —— 独立承载 Scribe 短剧与创作台
  浏览器 ──HTTPS──> Nginx (:443)
                     ├─ scribe.orccode.com  ──> /var/www/nebula/scribe + /api/** -> 127.0.0.1:19000 (gateway)
                     │                                                             ├─ manager :8081
                     │                                                             └─ scribe  :8085
                     └─ s3.orccode.com      ──> 127.0.0.1:9000 (minio)
  本机基础设施（/opt/nebula-seoul）：nebula-postgres (PG 17 + pgvector) / nebula-redis / nebula-minio

北京节点 (4c4g · 49.233.77.29) —— 公共数据库底座 + 个人空间与博客
  公共基础设施（/opt/shared-infra，网络 shared-infra-net，供多项目复用）：
    ├─ shared-postgres (PG 17 + pgvector, 0.0.0.0:15432, scram-sha-256)
    └─ shared-redis    (Redis 7.4,        0.0.0.0:16379, AOF+RDB)
  Nebula 个人空间与博客（/opt/nebula-beijing，接入 shared-infra-net）：
    ├─ Nginx :18081 -> 个人空间 (ui/nebula-space)  + /api/** -> 127.0.0.1:19000 (gateway)
    ├─ Nginx :18082 -> 博客前台 (ui/nebula-blog-ui)+ /api/** -> 127.0.0.1:19000 (gateway)
    ├─ Nginx :18083 -> 管理后台 (ui/nebula-ui)     + /api/** -> 127.0.0.1:19000 (gateway)
    └─ Nginx :18089 -> MinIO S3 回源 (127.0.0.1:9000)
    业务容器：nebula-gateway / nebula-manager / nebula-blog / nebula-space / nebula-minio / nebula-meilisearch
```

## 节点信息（私有仓库）

| 节点角色 | 公网 IP | 主机名 | SSH 账号 | 部署目录 | 当前承载服务 |
| :--- | :--- | :--- | :--- | :--- | :--- |
| 首尔节点（2c4g） | `43.133.71.130` | `VM-0-13-ubuntu` | `ubuntu` | `/opt/nebula-seoul` | Nginx(HTTPS) / PG 17 / Redis / MinIO / Gateway / Manager / Scribe |
| 北京节点（4c4g） | `49.233.77.29` | `VM-0-5-ubuntu` | `ubuntu` | `/opt/shared-infra`<br>`/opt/nebula-beijing` | 公共 PG 17(:15432) + Redis(:16379) / MinIO / Meilisearch / Gateway / Manager / Blog / Space / Nginx(:18081~18083,18089) |

> SSH 密码与数据库凭据仅保存在本地忽略文件 `deploy/DEPLOY_LOCAL.md` 及服务器 `.env`（`chmod 600`）中。

## 目录结构

```text
deploy/
├── Dockerfile                    # 通用 Java 镜像（备用）
├── docker-compose.yml            # 通用单机参考编排
├── docker-compose.pg.yml         # PostgreSQL 17 叠加编排参考
├── .env.example                  # 配置模板
├── scripts/
│   ├── init-pg-db.sh             # 生成有序 PostgreSQL 初始化脚本（deploy/pg-init/）
│   ├── verify-mysql-vs-pg.sh     # MySQL vs PostgreSQL 逐表行数对账脚本
│   ├── switch-to-pg.sh           # 线上切 PG 参考流程脚本
│   └── health.sh                 # 容器 / 内存 / 端口巡检脚本
└── seoul/
    ├── docker-compose.yml        # 首尔独立节点编排（PG 17 + Redis + MinIO + Gateway/Manager/Scribe）
    ├── deploy-backend.py         # 本地打 JAR + 直传发布首尔后端服务
    ├── deploy-frontend.sh        # 本地构建前端并原子推送到首尔 Nginx
    ├── publish-desktop.py        # 打包发布 Nebula Studio 桌面端至首尔 MinIO
    ├── nginx.conf                # 首尔站点配置（回源本机 127.0.0.1）
    ├── snippets/                 # Nginx 公共片段：TLS / SPA / API 转发 / S3
    └── setup.sh                  # 首尔：安装 Nginx + Certbot + 站点配置
```

---

## 首尔节点日常发布（Scribe + Manager）

### 1. 后端发布（本地打包 JAR 直传）

```bash
# 仅发布 scribe
python deploy/seoul/deploy-backend.py scribe

# 同时发布 manager + scribe
python deploy/seoul/deploy-backend.py manager scribe

# 同步 compose 文件并重启
python deploy/seoul/deploy-backend.py scribe --sync-compose
```

### 2. 前端发布

```bash
SEOUL=ubuntu@43.133.71.130 bash deploy/seoul/deploy-frontend.sh scribe
```

### 3. 桌面端安装包发布

```bash
python deploy/seoul/publish-desktop.py
```

---

## 北京节点日常运维（公共底座 + Space & Blog）

### 1. 公共 PostgreSQL 17 & Redis 7.4（`/opt/shared-infra`）

- 启停管理：
  ```bash
  cd /opt/shared-infra
  sudo docker compose ps
  sudo docker compose up -d
  ```
- **为其他新项目一键建独立库与专属账号**（自动继承 `pgvector` 扩展）：
  ```bash
  sudo /opt/shared-infra/create-project-db.sh <项目名> [可选密码]
  ```
- **同机 Docker 项目接入方式**：在项目 `docker-compose.yml` 声明外部网络 `shared-infra-net`，直连 `shared-postgres:5432` 与 `shared-redis:6379`。

### 2. Nebula 个人空间与博客（`/opt/nebula-beijing`）

- 高位端口访问入口（需在腾讯云安全组放行 TCP `18081`、`18082`、`18083`、`18089`）：
  - 个人空间：`http://49.233.77.29:18081`
  - 博客前台：`http://49.233.77.29:18082`
  - 管理后台：`http://49.233.77.29:18083`
  - 对象存储 S3：`http://49.233.77.29:18089`
- 常用运维命令（在北京节点执行）：
  ```bash
  cd /opt/nebula-beijing
  sudo docker compose ps
  sudo docker compose up -d --force-recreate --no-deps space blog
  sudo docker logs --tail 100 nebula-space
  sudo docker logs --tail 100 nebula-blog
  ```
- 本地打包更新 `space` / `blog` JAR：
  ```bash
  mvn -pl nebula-services/nebula-service-space,nebula-services/nebula-service-blog -am package -DskipTests
  # 上传 target/*-app.jar 覆盖 /opt/nebula-beijing/jars/nebula-service-{space,blog}.jar 后重建对应容器
  ```

---

## 内存预算概览

### 首尔节点（2c4g）

| 容器 | 内存上限 |
| :--- | :--- |
| `nebula-postgres` (PG 17) | `256M` |
| `nebula-redis` | `96M` |
| `nebula-minio` | `320M` |
| `nebula-gateway` | `320M` |
| `nebula-manager` | `576M` |
| `nebula-scribe` | `640M` |
| **实测总占用（含系统）** | **≈ 1.77G / 3.72G**（可用 ≈ 1.95G） |

### 北京节点（4c4g）

| 容器 | 内存上限 |
| :--- | :--- |
| `shared-postgres` (公共 PG 17) | `768M` |
| `shared-redis` (公共 Redis 7.4) | `320M` |
| `nebula-minio` | `256M` |
| `nebula-meilisearch` | `192M` |
| `nebula-gateway` | `256M` |
| `nebula-manager` | `448M` |
| `nebula-blog` | `448M` |
| `nebula-space` | `448M` |
| **实测总占用（含系统）** | **≈ 2.21G / 3.72G**（可用 ≈ 1.52G） |

---

## 注意事项

- **不要随意修改 `AI_PROFILE_SECRET`**：它是 `ai_model_profile.api_key` 与作者 BYOK 密钥的 AES 加密密钥，修改后历史密钥将无法解密。
- **北京宿主机 Nginx 勿动 `pingping.conf`**：`/etc/nginx/conf.d/pingping.conf` 服务独立站点 `poker.qsub.cn`（80/443），Nebula 配置独立维护在 `/etc/nginx/conf.d/nebula-beijing.conf`。
- **MinIO 反代必须透传 `$http_host`**：使用非默认端口（如 `18089`）时不可写成 `$host`，否则预签名 URL 验签失败（`SignatureDoesNotMatch`）。
- **PostgreSQL 建表脚本**：统一维护在 `script/postgresql/`，向新库初始化时通过 `deploy/scripts/init-pg-db.sh` 生成有序脚本。

#!/usr/bin/env bash
#
# Nebula 线上 MySQL 8.4 -> PostgreSQL 17 一键安全切换脚本（保留 MySQL 不删除）
#
# 执行流程：
#   1. 校验 .env（需要 MYSQL_PASSWORD 与 PG_PASSWORD）
#   2. 生成 PG 建表初始化脚本并启动 nebula-postgres（保留 nebula-mysql 运行）
#   3. 停止写入 MySQL 的 Java 业务容器（停写窗口约 2~5 分钟）
#   4. 对线上 MySQL 做全量冷备留档（deploy/backups/）
#   5. 通过 pgloader 将线上 MySQL 数据全量同步至 PostgreSQL 并重置所有自增序列
#   6. 运行 verify-mysql-vs-pg.sh 逐表核对行数（任意 1 表不一致立刻中止，不切流）
#   7. 备份 .env -> .env.before-pg，写入 DB_* 指向 PostgreSQL 并重启 Java 业务容器
#      （注意：原 nebula-mysql 容器与 mysql-data 数据卷全程保留，待你确认无问题后再手动清理）
#
# 用法：
#   先在 deploy/.env 中设置 PG_PASSWORD=<强密码>，然后执行：
#   ./deploy/scripts/switch-to-pg.sh

set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
DEPLOY_DIR="$(dirname "$SCRIPT_DIR")"
ENV_FILE="$DEPLOY_DIR/.env"
BACKUP_DIR="$DEPLOY_DIR/backups"

# 自动检测当前线上是 --all-in-one 模式（nebula-all）还是独立服务模式
if docker ps -a --format '{{.Names}}' | grep -qx 'nebula-all'; then
  ALL_IN_ONE=true
  COMPOSE="docker compose -f $DEPLOY_DIR/docker-compose.yml -f $DEPLOY_DIR/docker-compose.all-in-one.yml -f $DEPLOY_DIR/docker-compose.pg.yml --env-file $ENV_FILE"
  APP_SERVICES=(nebula-all)
else
  ALL_IN_ONE=false
  COMPOSE="docker compose -f $DEPLOY_DIR/docker-compose.yml -f $DEPLOY_DIR/docker-compose.pg.yml --env-file $ENV_FILE"
  APP_SERVICES=(manager blog space forge)
fi

log()  { printf '\033[0;32m[switch-to-pg]\033[0m %s\n' "$*"; }
warn() { printf '\033[0;33m[warn]\033[0m %s\n' "$*"; }
die()  { printf '\033[0;31m[error]\033[0m %s\n' "$*" >&2; exit 1; }

[[ -f "$ENV_FILE" ]] || die "找不到 $ENV_FILE，请先准备 deploy/.env"

set -a
# shellcheck disable=SC1090
source "$ENV_FILE"
set +a

: "${MYSQL_PASSWORD:?请在 deploy/.env 中设置 MYSQL_PASSWORD}"
: "${PG_PASSWORD:?请在 deploy/.env 中先设置 PG_PASSWORD（PostgreSQL 密码）}"
MYSQL_DATABASE="${MYSQL_DATABASE:-nebula}"
MYSQL_USERNAME="${MYSQL_USERNAME:-nebula}"
PG_DATABASE="${PG_DATABASE:-nebula}"
PG_USERNAME="${PG_USERNAME:-nebula}"

# 1. 生成 PostgreSQL 初始化脚本
log "1/7 生成 PostgreSQL 建表脚本到 deploy/pg-init/..."
bash "$SCRIPT_DIR/init-pg-db.sh"

# 2. 启动 PostgreSQL 容器（保留 MySQL）
log "2/7 启动 nebula-postgres 容器（原 nebula-mysql 保持不动）..."
$COMPOSE up -d postgres

log "等待 nebula-postgres 就绪..."
for _ in $(seq 1 30); do
  if docker exec nebula-postgres pg_isready -U "$PG_USERNAME" -d "$PG_DATABASE" >/dev/null 2>&1; then
    break
  fi
  sleep 2
done
docker exec nebula-postgres pg_isready -U "$PG_USERNAME" -d "$PG_DATABASE" >/dev/null 2>&1 || die "nebula-postgres 启动超时"

# 3. 停止业务 Java 容器，确保停写一致性
log "3/7 停止业务 Java 容器（${APP_SERVICES[*]}）确保停写..."
$COMPOSE stop "${APP_SERVICES[@]}" || true

# 4. 线上 MySQL 最终全量冷备
mkdir -p "$BACKUP_DIR"
TS="$(date +%Y%m%d_%H%M%S)"
DUMP_FILE="$BACKUP_DIR/mysql-before-pg-$TS.sql"
log "4/7 备份线上 MySQL 全量数据 -> $DUMP_FILE ..."
docker exec nebula-mysql mysqldump --single-transaction --routines --triggers \
  -u"$MYSQL_USERNAME" -p"$MYSQL_PASSWORD" "$MYSQL_DATABASE" > "$DUMP_FILE"
log "冷备完成（大小：$(du -h "$DUMP_FILE" | awk '{print $1}')）"

# 5. 使用 pgloader 同步数据（仅导数据 + 重置自增序列）
log "5/7 使用 pgloader 将线上 MySQL 数据同步至 PostgreSQL..."
NETWORK_NAME="$(docker inspect -f '{{range $k,$v := .NetworkSettings.Networks}}{{$k}}{{end}}' nebula-mysql | awk '{print $1}')"
[[ -n "$NETWORK_NAME" ]] || die "无法获取 nebula-mysql 所在的 Docker 网络名"

TMP_LOAD="$(mktemp)"
trap 'rm -f "$TMP_LOAD"' EXIT
sed \
  -e "s|{{MYSQL_PASSWORD}}|$MYSQL_PASSWORD|g" \
  -e "s|{{PG_PASSWORD}}|$PG_PASSWORD|g" \
  "$SCRIPT_DIR/migrate-mysql-to-pg.load" > "$TMP_LOAD"

docker run --rm --network "$NETWORK_NAME" \
  -v "$TMP_LOAD:/migrate.load:ro" \
  dimitri/pgloader:latest pgloader /migrate.load

# 6. 逐表对账校验
log "6/7 执行逐表行数自动对账..."
if ! MYSQL_USER="$MYSQL_USERNAME" MYSQL_PASSWORD="$MYSQL_PASSWORD" \
     PG_USER="$PG_USERNAME" DB_NAME="$MYSQL_DATABASE" \
     bash "$SCRIPT_DIR/verify-mysql-vs-pg.sh"; then
  warn "对账未通过！未修改 .env，正在重新拉起原 MySQL 模式业务服务..."
  $COMPOSE up -d "${APP_SERVICES[@]}"
  die "已中止切流并恢复原服务，请检查对账差异日志。"
fi

# 7. 备份 .env 并切换 DB_* 指向 PostgreSQL，重启业务容器
log "7/7 备份 deploy/.env -> deploy/.env.before-pg 并切换业务数据源至 PostgreSQL..."
cp "$ENV_FILE" "$DEPLOY_DIR/.env.before-pg"

# 移除旧 DB_* 行并追加 PG 配置
grep -Ev '^(DB_DRIVER|DB_URL|DB_USERNAME|DB_PASSWORD|DB_POOL_MAX)=' "$DEPLOY_DIR/.env.before-pg" > "$ENV_FILE"
cat >> "$ENV_FILE" <<EOF

# === Switched to PostgreSQL at $TS (backup: .env.before-pg) ===
DB_DRIVER=org.postgresql.Driver
DB_URL=jdbc:postgresql://postgres:5432/${PG_DATABASE}?TimeZone=Asia/Shanghai&stringtype=unspecified
DB_USERNAME=${PG_USERNAME}
DB_PASSWORD=${PG_PASSWORD}
DB_POOL_MAX=8
EOF

log "正在以 PostgreSQL 数据源重启业务容器（${APP_SERVICES[*]}）..."
$COMPOSE up -d "${APP_SERVICES[@]}"

echo ""
log "=== 切换完成！原 nebula-mysql 容器与 mysql-data 数据卷已完整保留 ==="
echo "  - 如需检查健康状态：  ./deploy/scripts/health.sh"
if [[ "$ALL_IN_ONE" == "true" ]]; then
  echo "  - 万一需要秒级回滚：  cp deploy/.env.before-pg deploy/.env && docker compose -f deploy/docker-compose.yml -f deploy/docker-compose.all-in-one.yml --env-file deploy/.env up -d nebula-all"
else
  echo "  - 万一需要秒级回滚：  cp deploy/.env.before-pg deploy/.env && docker compose -f deploy/docker-compose.yml --env-file deploy/.env up -d manager blog space forge"
fi
echo "  - 确认稳定后删除 MySQL（请确认无误后再执行）："
echo "      docker stop nebula-mysql && docker rm nebula-mysql"
echo "      （如需一并释放数据卷，再手动执行 docker volume rm <mysql-data卷名>）"

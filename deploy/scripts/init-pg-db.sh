#!/usr/bin/env bash
#
# 生成 PostgreSQL 首次初始化脚本目录（deploy/pg-init）
#
# 用法：./deploy/scripts/init-pg-db.sh
# 说明：
#   1. 00_extensions.sql 自动启用 pgvector 扩展（供后续 AI 向量记忆检索使用）；
#   2. 其余脚本按依赖顺序编号拷贝至 deploy/pg-init/，供 docker-compose.pg.yml 挂载。

set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
DEPLOY_DIR="$(dirname "$SCRIPT_DIR")"
REPO_ROOT="$(dirname "$DEPLOY_DIR")"
SRC_DIR="$REPO_ROOT/script/postgresql"
OUT_DIR="$DEPLOY_DIR/pg-init"

log() { printf '\033[0;32m[init-pg-db]\033[0m %s\n' "$*"; }
die() { printf '\033[0;31m[error]\033[0m %s\n' "$*" >&2; exit 1; }

ORDERED=(
  "nebula.sql"
  "ai_skill.sql"
  "sys_api_key.sql"
  "space_mcp.sql"
  "scribe_relation_timeline.sql"
  "scribe_casting.sql"
  "scribe_storyboard_episode.sql"
  "scribe_storyboard_shot_m1_prompt_split.sql"
  "scribe_episode_final_video.sql"
  "scribe_work_type.sql"
  "scribe_mcp.sql"
  "scribe_memory.sql"
  "scribe_ai_prompts.sql"
  "scribe_ai_skills.sql"
  "scribe_prompt_workshop.sql"
  "scribe_user_settings.sql"
  "scribe_idea.sql"
  "commerce_core.sql"
  "commerce_prompts_skills.sql"
)

[[ -d "$SRC_DIR" ]] || die "找不到源目录 $SRC_DIR"
mkdir -p "$OUT_DIR"

find "$OUT_DIR" -maxdepth 1 -name '*.sql' -delete

cat > "$OUT_DIR/00_extensions.sql" <<'EOF'
-- 启用 pgvector 扩展（若使用 pgvector/pgvector:pg17 镜像自动可用）
CREATE EXTENSION IF NOT EXISTS vector;
EOF
log "00 <- 00_extensions.sql (pgvector)"

idx=1
for f in "${ORDERED[@]}"; do
  src="$SRC_DIR/$f"
  if [[ ! -f "$src" ]]; then
    die "缺少 $src —— 请确认 script/postgresql/ 目录完整"
  fi
  dst="$(printf '%s/%02d_%s' "$OUT_DIR" "$idx" "$f")"
  cp "$src" "$dst"
  log "$(printf '%02d' "$idx") <- $f"
  idx=$((idx + 1))
done

log "已生成 $((idx)) 个 PostgreSQL 初始化脚本到 deploy/pg-init/"

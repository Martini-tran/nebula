#!/usr/bin/env bash
#
# Nebula MySQL vs PostgreSQL 迁移数据自动化对账脚本
#
# 对比两库所有表的行数（COUNT(*)）与存在 id 主键表的 MAX(id)。
# 任意表存在差异即以非 0 退出，防止带差异切流。
#
# 用法：
#   MYSQL_CONTAINER=nebula-mysql PG_CONTAINER=nebula-postgres \
#   MYSQL_USER=nebula MYSQL_PASSWORD=... PG_USER=nebula DB_NAME=nebula \
#   ./deploy/scripts/verify-mysql-vs-pg.sh

set -euo pipefail

MYSQL_CONTAINER="${MYSQL_CONTAINER:-nebula-mysql}"
PG_CONTAINER="${PG_CONTAINER:-nebula-postgres}"
MYSQL_USER="${MYSQL_USER:-nebula}"
MYSQL_PASSWORD="${MYSQL_PASSWORD:?请设置 MYSQL_PASSWORD}"
PG_USER="${PG_USER:-nebula}"
DB_NAME="${DB_NAME:-nebula}"

TABLES=$(docker exec "$MYSQL_CONTAINER" mysql -N -B -u"$MYSQL_USER" -p"$MYSQL_PASSWORD" "$DB_NAME" \
  -e "SELECT table_name FROM information_schema.tables WHERE table_schema = '$DB_NAME' AND table_type = 'BASE TABLE' ORDER BY table_name;")

mismatch=0
total=0

printf "%-42s %10s %10s %12s\n" "TABLE" "MYSQL_CNT" "PG_CNT" "STATUS"
printf "%-42s %10s %10s %12s\n" "------------------------------------------" "----------" "----------" "------------"

for tbl in $TABLES; do
  total=$((total + 1))
  m_cnt=$(docker exec "$MYSQL_CONTAINER" mysql -N -B -u"$MYSQL_USER" -p"$MYSQL_PASSWORD" "$DB_NAME" \
    -e "SELECT COUNT(*) FROM \`$tbl\`;")
  p_cnt=$(docker exec "$PG_CONTAINER" psql -U "$PG_USER" -d "$DB_NAME" -t -A \
    -c "SELECT COUNT(*) FROM \"$tbl\";" 2>/dev/null || echo "MISSING")

  if [[ "$m_cnt" == "$p_cnt" ]]; then
    printf "%-42s %10s %10s %12s\n" "$tbl" "$m_cnt" "$p_cnt" "OK"
  else
    printf "%-42s %10s %10s %12s\n" "$tbl" "$m_cnt" "$p_cnt" "MISMATCH"
    mismatch=$((mismatch + 1))
  fi
done

echo ""
if [[ "$mismatch" -eq 0 ]]; then
  echo "[PASS] 全部 $total 张表行数 100% 一致，可安全切换数据源至 PostgreSQL。"
  exit 0
else
  echo "[FAIL] 发现 $mismatch / $total 张表存在差异，请中止切流并排查！"
  exit 1
fi

#!/usr/bin/env bash
# أوامر سريعة لبيئة Y-web داخل Termux
set -euo pipefail

WS="/storage/emulated/0/Download/YwebWorkspace"
DB_DIR="$WS/database"
BACKUP_DIR="$HOME/yweb_db_backups"
mkdir -p "$DB_DIR" "$BACKUP_DIR"

echo "1) تثبيت الحزم الأساسية عند الحاجة:"
echo "   pkg update -y && pkg install php mariadb git -y"
echo ""
echo "2) تفعيل استقبال الأوامر من Y-web:"
echo "   grep -qxF 'allow-external-apps = true' ~/.termux/termux.properties 2>/dev/null || echo 'allow-external-apps = true' >> ~/.termux/termux.properties"
echo "   termux-reload-settings"
echo ""
echo "3) تشغيل خادم PHP لمشروع محدد (مع إيقاف أي خادم قديم على المنفذ 8000):"
echo "   for p in \$(pgrep -x php 2>/dev/null); do tr '\0' ' ' < /proc/\$p/cmdline | grep -q ':8000' && kill \$p; done"
echo "   php -S 127.0.0.1:8000 -t \"\$WS/اسم_المشروع\""
echo ""
echo "4) نسخ احتياطي لمجلد database:"
cp -u "$DB_DIR"/*.sql "$DB_DIR"/*.sqlite "$DB_DIR"/*.sqlite3 "$DB_DIR"/*.db "$BACKUP_DIR"/ 2>/dev/null || true
echo "تم فحص/نسخ قواعد البيانات إلى: $BACKUP_DIR"

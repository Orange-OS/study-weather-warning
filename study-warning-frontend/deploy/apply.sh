#!/usr/bin/env bash
# 前端替换包应用脚本（由 release.ps1 上传后执行）
# 用法: bash apply.sh <remote_dir> <package_name> <keep_old> <http_port>
set -euo pipefail

REMOTE_DIR="${1:-/opt/study-warning-web}"
PKG_NAME="${2:?package name required}"
KEEP_OLD="${3:-3}"
PORT="${4:-80}"

cd "$REMOTE_DIR"
TS=$(date +%Y%m%d-%H%M%S)

echo "==> extract $PKG_NAME"
rm -rf html.new
mkdir -p html.new
tar -xzf "artifacts/$PKG_NAME" -C html.new
chmod -R 755 html.new

# 关键：不能 mv 目录本身。docker bind mount 绑定的是目录 inode，
# 换掉 html/ 会让容器继续服务旧 inode（表现为「部署了但页面没变」）。
# 这里保留 html/ 目录，只替换其内容。
if [ -d html ] && [ -n "$(ls -A html 2>/dev/null || true)" ]; then
  mkdir -p "html.old-$TS"
  cp -a html/. "html.old-$TS/"
  find html -mindepth 1 -maxdepth 1 -exec rm -rf {} +
else
  mkdir -p html
fi
cp -a html.new/. html/
rm -rf html.new

echo '--- current html ---'
ls -1 html

echo '==> apply compose config and reload nginx'
docker compose up -d --quiet-pull 2>&1 | tail -3
docker exec study-warning-web nginx -t
docker exec study-warning-web nginx -s reload

echo '==> verify container serves the same bundle'
HOST_JS=""
for f in html/assets/main-*.js html/assets/index-*.js; do
  if [ -f "$f" ]; then HOST_JS=$(basename "$f"); break; fi
done
BOX_JS=$(docker exec study-warning-web sh -c 'for f in /usr/share/nginx/html/assets/main-*.js /usr/share/nginx/html/assets/index-*.js; do if [ -f "$f" ]; then basename "$f"; break; fi; done' | tr -d '\r')
echo "host: $HOST_JS"
echo "box : $BOX_JS"

if [ "$HOST_JS" != "$BOX_JS" ]; then
  echo '--- container mounted an old inode, recreating container ---'
  docker compose up -d --force-recreate 2>&1 | tail -3
  sleep 3
  BOX_JS=$(docker exec study-warning-web sh -c 'for f in /usr/share/nginx/html/assets/main-*.js /usr/share/nginx/html/assets/index-*.js; do if [ -f "$f" ]; then basename "$f"; break; fi; done' | tr -d '\r')
  echo "box after recreate: $BOX_JS"
  if [ "$HOST_JS" != "$BOX_JS" ]; then
    echo 'ERROR: container still serving old bundle'
    exit 2
  fi
fi

echo "==> cleanup old releases (keep $KEEP_OLD)"
ls -1dt html.old-* 2>/dev/null | tail -n +$((KEEP_OLD + 1)) | xargs -r rm -rf || true
ls -1dt html.old-* 2>/dev/null | head -5 || true

echo '==> verify http'
docker ps --filter name=study-warning-web --format '{{.Names}} | {{.Status}} | {{.Ports}}'
curl -s -o /dev/null -w 'GET /            %{http_code}  %{size_download} B\n' "http://127.0.0.1:$PORT/"
curl -s -o /dev/null -w 'GET /assets/js   %{http_code}  %{size_download} B\n' "http://127.0.0.1:$PORT/assets/$HOST_JS"
curl -s -o /dev/null -w 'GET /portal     %{http_code}  %{size_download} B\n' "http://127.0.0.1:$PORT/portal"
curl -s -o /dev/null -w 'GET /system/color-scales %{http_code}  %{size_download} B\n' "http://127.0.0.1:$PORT/system/color-scales"
curl -s -o /dev/null -w 'GET /weather-3d  %{http_code}  %{size_download} B\n' "http://127.0.0.1:$PORT/weather-3d"
curl -s -o /dev/null -w 'GET /cesium-worker %{http_code}  %{size_download} B\n' "http://127.0.0.1:$PORT/cesium-assets/Workers/createBoxGeometry.js"
# head 读够就关管道，curl 会拿到 SIGPIPE 并以 23(Write error) 退出；
# 配合 set -o pipefail 会让整个脚本以 23 结束，被 release.ps1 误判成部署失败。
curl -s -m 8 "http://127.0.0.1:$PORT/api/weather/current?locationCode=130125" | head -c 160 || true
echo

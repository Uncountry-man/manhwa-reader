#!/usr/bin/env bash
# Publica uma nova versão no GitHub Releases (o app avisa e se atualiza sozinho).
# Uso: ./release.sh 1.0.1 "Notas da versão em **markdown**"
set -euo pipefail
cd "$(dirname "$0")"
VER="${1:?informe a versão, ex.: ./release.sh 1.0.1 \"notas\"}"
NOTES="${2:-}"
[ -f "$NOTES" ] && NOTES="$(cat "$NOTES")"  # aceita arquivo .md
REPO=$(grep -oP 'UPDATE_REPO", "\\"\K[^\\]+' app/build.gradle.kts)

# 1) grava a versão no gradle (o versionCode é calculado a partir dela)
sed -i -E "s/versionName = \"[0-9.]+\"/versionName = \"$VER\"/" app/build.gradle.kts

# 2) compila o APK assinado
./gradlew assembleRelease -q
APK="ManhwaReader-v$VER.apk"
cp app/build/outputs/apk/release/app-release.apk "$APK"
# cópia com nome fixo: o site baixa sempre .../releases/latest/download/ManhwaReader.apk
cp "$APK" ManhwaReader.apk

# 3) cria o repositório na primeira vez e publica a release com o APK
gh repo view "$REPO" >/dev/null 2>&1 || gh repo create "$REPO" --public --description "Komi (RunGo Studios) - releases"
gh release create "v$VER" "$APK" ManhwaReader.apk --repo "$REPO" --title "v$VER" --notes "${NOTES:-Versão $VER}"

# 4) atualiza a versão e o tamanho nos dados do site (Google) e a data do sitemap
SIZE_MB=$(( ($(stat -c %s "$APK") + 524287) / 1048576 ))
sed -i -E "s/\"softwareVersion\":\"[^\"]*\"/\"softwareVersion\":\"$VER\"/; s/\"fileSize\":\"[^\"]*\"/\"fileSize\":\"$SIZE_MB MB\"/" docs/index.html
sed -i -E "s#<lastmod>[^<]*</lastmod>#<lastmod>$(date +%F)</lastmod>#" docs/sitemap.xml
rm -f "$APK" ManhwaReader.apk
git add app/build.gradle.kts docs/index.html docs/sitemap.xml
git commit -q -m "v$VER" && git push -q || true
echo "Publicado: https://github.com/$REPO/releases/tag/v$VER"

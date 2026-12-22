#!/bin/bash
# Sestaví podepsané release APK a vydá ho na GitHub Releases (pro Obtainium).
set -euo pipefail
cd "$(dirname "$0")"

if [ ! -f signing/keystore.properties ]; then
  echo "Chybí signing/keystore.properties – bez podpisového klíče nelze vydat aktualizaci." >&2
  exit 1
fi
export PATH="$HOME/.local/bin:$PATH"
command -v gh >/dev/null || { echo "Chybí GitHub CLI (gh). Nainstaluj ho a přihlas se: gh auth login" >&2; exit 1; }

VERSION=$(sed -nE "s/^ *versionName '([^']+)'.*/\1/p" app/build.gradle)
TAG="v$VERSION"
if git rev-parse "$TAG" >/dev/null 2>&1; then
  echo "Tag $TAG už existuje – zvyš versionCode a versionName v app/build.gradle." >&2
  exit 1
fi
# Novinky pro GitHub (a Obtainium) se berou z CHANGELOG.md: sekce „## <verze> — datum“.
NOTES=$(awk -v v="$VERSION" '/^## / { p = ($2 == v); next } p' CHANGELOG.md | sed '/^[[:space:]]*$/d')
if [ -z "$NOTES" ]; then
  echo "V CHANGELOG.md chybí sekce „## $VERSION — datum“ s novinkami." >&2
  exit 1
fi
# Anglické novinky (aplikace v angličtině je ukazuje v okně What's new).
if [ -z "$(awk -v v="$VERSION" '/^## / { p = ($2 == v); next } p' CHANGELOG.en.md | sed '/^[[:space:]]*$/d')" ]; then
  echo "V CHANGELOG.en.md chybí sekce „## $VERSION — date“ s anglickými novinkami." >&2
  exit 1
fi
if [ -n "$(git status --porcelain)" ]; then
  echo "Máš necommitnuté změny – nejdřív commitni." >&2
  exit 1
fi

export JAVA_HOME="${JAVA_HOME:-$(/usr/libexec/java_home -v 17)}"
./gradlew --offline assembleRelease -q || ./gradlew assembleRelease -q

mkdir -p dist
APK="dist/DynamicIsland-$TAG.apk"
cp app/build.nosync/outputs/apk/release/app-release.apk "$APK"

git tag -a "$TAG" -m "Dynamic Island $TAG"
git push origin HEAD "$TAG"
gh release create "$TAG" "$APK" --title "Dynamic Island $TAG" --notes "$NOTES"
echo "Hotovo: $TAG"

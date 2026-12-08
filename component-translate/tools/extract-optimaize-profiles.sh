#!/usr/bin/env bash
# extract-optimaize-profiles.sh — vendor the language-detector profile subset
# into component-translate/src/main/resources/languages-subset/.
#
# Why vendored: AGP strips resources from DEPENDENCY JARs when packaging the
# APK, so LanguageProfileReader.readBuiltIn(...) cannot find profiles inside
# com.optimaize.languagedetector:language-detector at runtime. The module's
# OWN src/main/resources ARE packaged, so the needed profile files are copied
# there (see src/main/resources/languages-subset/README.md for provenance).
#
# The subset is the union of all source/target languages in the bundled
# Mozilla model registry (src/main/resources/bergamot/models.json) that
# optimaize also ships, computed once (2026-12-07):
#   53 profiles: af ar be bg bn ca cs da de el en es et eu fa fi fr gl gu he
#   hi hr hu id is it ja kn ko lt lv ml mr ms nl no pl pt ro ru sk sl sq sr sv
#   ta te th tl tr uk ur vi
#
# Usage: ./extract-optimaize-profiles.sh [module-root]
# (module root defaults to the parent of this directory)
set -euo pipefail

MODULE_ROOT="${1:-$(cd "$(dirname "$0")/.." && pwd)}"
LANG_DIR="$MODULE_ROOT/src/main/resources/languages-subset"
WORK="$(mktemp -d)"
trap 'rm -rf "$WORK"' EXIT

VERSION="0.6"
JAR_URL="https://repo1.maven.org/maven2/com/optimaize/languagedetector/language-detector/$VERSION/language-detector-$VERSION.jar"

mkdir -p "$LANG_DIR"
echo ">> downloading language-detector $VERSION from Maven Central"
curl -sL -o "$WORK/language-detector.jar" "$JAR_URL"
echo ">> extracting languages/*"
unzip -o -q "$WORK/language-detector.jar" "languages/*" -d "$WORK/extract"

SUBSET="af ar be bg bn ca cs da de el en es et eu fa fi fr gl gu he hi hr hu id is it ja kn ko lt lv ml mr ms nl no pl pt ro ru sk sl sq sr sv ta te th tl tr uk ur vi"

for lang in $SUBSET; do
    if [ ! -f "$WORK/extract/languages/$lang" ]; then
        echo "!! profile missing in jar: $lang" >&2
        exit 1
    fi
    cp "$WORK/extract/languages/$lang" "$LANG_DIR/$lang"
done

echo ">> vendored $(ls "$LANG_DIR" | wc -l) profile files into $LANG_DIR"

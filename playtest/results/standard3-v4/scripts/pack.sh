#!/bin/sh
# Упаковка прогона в каталог результатов: полный JSON партии (gzip), выжимка .txt, карта .png и из журнала
# решений — только достроенные постройки (Аполлон, части корабля, чудеса), gzip.
# Использование: pack.sh <каталог с отчётами партий> <каталог назначения>
src=$1; dst=$2
mkdir -p "$dst"
for f in "$src"/standard3-*.json; do
  b=$(basename "$f" .json)
  case "$b" in *[!0-9-]*series*) continue;; esac
  gzip -9 -c "$f" > "$dst/$b.json.gz"
  [ -f "$src/$b.txt" ] && cp "$src/$b.txt" "$dst/"
  [ -f "$src/$b.png" ] && cp "$src/$b.png" "$dst/"
  [ -f "$src/$b.decisions.jsonl" ] && grep '"kind":"built"' "$src/$b.decisions.jsonl" | grep '"building"' | gzip -9 > "$dst/$b.buildings.jsonl.gz"
done

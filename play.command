#!/bin/sh
# macOS: двойной клик в Finder открывает Terminal и запускает игру.
cd "$(dirname "$0")" || exit 1
sh ./play.sh
status=$?
[ $status -ne 0 ] && { echo; echo "Нажмите Enter, чтобы закрыть окно."; read -r _; }
exit $status

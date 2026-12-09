#!/bin/sh
# Аналог run.cmd: запускает игру (прототип desktop); «имя:значение» -> -Ds4x.имя=значение. Пример:
#   ./run.sh spec:settle seed:31     ./run.sh load:файл.save
cd "$(dirname "$0")" || exit 1
for arg in "$@"; do
  set -- "$@" "-Ds4x.${arg%%:*}=${arg#*:}"
  shift
done
if [ "$(uname)" = "Darwin" ]; then
  # LWJGL3 на macOS требует -XstartOnFirstThread, а exec:java запускает игру не в главном потоке:
  # собираем и запускаем java напрямую.
  JAVA="${JAVA_HOME:+$JAVA_HOME/bin/}java"
  CP_FILE="$PWD/desktop/target/classpath.txt"
  sh ./mvnw -q -pl desktop -am compile dependency:build-classpath "-Dmdep.outputFile=$CP_FILE" || exit 1
  exec "$JAVA" -XstartOnFirstThread "$@" -cp "$(cat "$CP_FILE")" dev.game4x.desktop.DesktopLauncher
fi
exec sh ./mvnw -q -pl desktop -am compile exec:java "$@"

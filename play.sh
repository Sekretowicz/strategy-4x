#!/bin/sh
# Запуск игры на Linux и macOS: ./play.sh  (или двойной клик по play.command на macOS).
# Находит JDK 21+, собирает проект (первый раз — несколько минут) и открывает окно игры.
cd "$(dirname "$0")" || exit 1

java_major() { "$1" -version 2>&1 | sed -n 's/.*version "\([0-9]*\).*/\1/p' | head -n 1; }

find_jdk() {
  # 1) JAVA_HOME, 2) java из PATH, 3) macOS java_home, 4) типичные каталоги
  for home in "$JAVA_HOME" \
      "$( [ -x /usr/libexec/java_home ] && /usr/libexec/java_home -v 21+ 2>/dev/null )" \
      $HOME/.jdks/* $HOME/.sdkman/candidates/java/* /usr/lib/jvm/* /Library/Java/JavaVirtualMachines/*/Contents/Home; do
    if [ -n "$home" ] && [ -x "$home/bin/java" ] && [ "$(java_major "$home/bin/java")" -ge 21 ] 2>/dev/null; then
      echo "$home"; return 0
    fi
  done
  if command -v java >/dev/null 2>&1 && [ "$(java_major java)" -ge 21 ] 2>/dev/null; then
    dirname "$(dirname "$(readlink -f "$(command -v java)" 2>/dev/null || command -v java)")"; return 0
  fi
  return 1
}

JAVA_HOME="$(find_jdk)" || {
  echo "Не найден JDK 21 или новее / JDK 21+ not found."
  echo "Установите Temurin 21 (https://adoptium.net) или задайте JAVA_HOME и запустите ещё раз."
  exit 2
}
export JAVA_HOME
echo "Using JDK: $JAVA_HOME"
echo "Первый запуск собирает проект и занимает несколько минут; окно откроется само."
sh ./playtest.sh ui:game || { echo; echo "Игра завершилась с ошибкой (см. выше)."; exit 1; }

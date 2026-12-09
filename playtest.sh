#!/bin/sh
# Аналог playtest.cmd: каждый аргумент «имя:значение» превращается в -Ds4x.имя=значение. Пример:
#   ./playtest.sh spec:ancient seeds:31,32 turns:300     ./playtest.sh ui:game
cd "$(dirname "$0")" || exit 1
for arg in "$@"; do
  set -- "$@" "-Ds4x.${arg%%:*}=${arg#*:}"
  shift
done
exec sh ./mvnw -q -pl playtest -am compile exec:java -Dplaytest.skip=false "$@"

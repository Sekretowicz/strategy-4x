#!/bin/sh
# one.sh <классы> <каталог> <seed> [доп. -D...]: одна партия standard3 (Зулу вместо Китая) в своей JVM на снимке классов
c=$1; d=$2; s=$3; shift 3
W=/tmp/claude-0/-home-user-strategy-4x/e98057b9-b002-5bb3-864b-fb6935212fc9/scratchpad/w
cd /home/user/strategy-4x
CP="$c/playtest:$c/core-0.1.0-SNAPSHOT.jar:$c/civ3-import-0.1.0-SNAPSHOT.jar:$(cat $W/cp-ext.txt)"
mkdir -p $d/runs $d/logs
t0=$(date +%s)
java -Xmx3g -cp "$CP" -Ds4x.spec=standard3 -Ds4x.seeds=$s -Ds4x.civs=Rome,Greece,Babylon,Persia,Egypt,Zululand,Germany,Aztecs -Ds4x.wins=domination,conquest,culture,space_race,time "$@" -Ds4x.out=$d/runs dev.game4x.playtest.Playtest > $d/logs/$s.log 2>&1
echo "$s $t0 $(date +%s) $?" > $d/logs/$s.time

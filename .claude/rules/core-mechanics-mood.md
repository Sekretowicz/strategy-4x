---
paths:
  - "core/src/main/java/dev/game4x/core/mechanics/MoodRules.java"
  - "core/src/test/java/dev/game4x/core/mechanics/MoodRulesTest.java"
---

# core.mechanics: настроение жителей

Общее о правилах — `core/src/main/java/dev/game4x/core/mechanics/CLAUDE.md`.

`core.mechanics.MoodRules` — настроение жителей по Civ3 (числа — `GameRules.mood`, `MoodParams`; без них
все довольны): `mood` — счастливые, довольные, недовольные и развлекатели (жители не на клетках) одним
`long`; довольные лица — постройки (`BuildingDef.happy`, `Stat.CONTENT_EMPIRE` — другим городам владельца,
`Stat.CONTENT_OF` — процент к лицам чужой постройки, метка `continental`) и войска в городе, счастливые —
виды роскоши, дошедшие до города по торговой сети (`TradeRules.luxuries`, метка рынка `luxury_trade`), и
`CityRules.cityLuxury` (доля торговли плюс развлекатели). Настроение не хранится — считается из мира.
`disorder` — недовольных больше, чем счастливых: `cityShields`, `cityCommerce`, наука и налоги города — ноль,
еда не копится. `World.continentOf` — материк клетки. В снимке — `cityHappy/Content/Unhappy/Entertainers`,
`cityDisorder`, `cityCelebrating`, `cityHasResource`, `cityCrowded`/`cityResentful` (причины недовольства),
`cityGovernor`, колонии. Решения и отличия от оригинала — `docs/design/cities-mood.md`.

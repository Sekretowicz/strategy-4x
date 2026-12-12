---
paths:
  - "core/src/main/java/dev/game4x/core/mechanics/TradeRules.java"
  - "core/src/test/java/dev/game4x/core/mechanics/GovernmentAndTradeTest.java"
---

# core.mechanics: торговая сеть и колонии

Общее о правилах — `core/src/main/java/dev/game4x/core/mechanics/CLAUDE.md`.

`core.mechanics.TradeRules` — торговая сеть: ресурс доходит до города по дорогам через свою и ничью землю от
клетки в границах игрока или под его колонией (на клетке ресурса нужна дорога); города с гаванью
(`TAG_WATER_TRADE`) связаны, когда между ними можно проплыть по доступной игроку воде: побережье — сразу, клетки
с метками `TerrainDef.TAG_SEA`/`TAG_OCEAN` — с технологией с меткой `TechDef.TAG_SEA_TRADE`/`TAG_OCEAN_TRADE`
(`TechDef.tags`, из `.biq` — биты 13 и 14 флагов TECH); города с аэропортом (`TAG_AIR_TRADE`) связаны между собой;
`connected` — в сети ли город столицы владельца (сеть города — `World.cityNetwork`, в снимке `cityConnected`);
пересчёт целиком, когда `World.tradeStale()` (менялись дороги, границы, города, постройки, колонии, изучена технология), итог
хранит `World` (`setTrade`). Колония — работа `Job.COLONY` (метка `work_colony`, сооружение 2): только на ничьей клетке с
небонусным ресурсом, рабочий уходит в неё; чья она — список в `World` (`colonyAt`, номер непостоянен);
пропадает в чьих-либо границах, от чужого юнита и от разорения (`WorkRules.dropColony`).

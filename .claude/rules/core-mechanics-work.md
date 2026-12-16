---
paths:
  - "core/src/main/java/dev/game4x/core/mechanics/WorkRules.java"
  - "core/src/test/java/dev/game4x/core/mechanics/WorkRulesTest.java"
  - "core/src/test/java/dev/game4x/core/mechanics/RailroadTest.java"
---

# core.mechanics: работы рабочих и железные дороги

Общее о правилах — `core/src/main/java/dev/game4x/core/mechanics/CLAUDE.md`.

`core.mechanics.WorkRules` — работы рабочих (`Job`: дорога, шахта, орошение, крепость; свойства работы —
метка юнита, урожай, поле записи улучшений и номер в нём — в самом `Job`, в мире работа хранится как `Job.stored()`): улучшения клетки —
`short` в `World`, разбитый на поля (`Job.Layer`: биты 0–1 транспорт — уровни, дорога 1, под железную дорогу 2; биты 2–6 поле — шахта 1,
орошение 2; биты 7–11 сооружение — крепость 1, колония 2; биты 12–15 свободны под порчу клетки): в поле одно улучшение, поэтому улучшения одного поля
вытесняют друг друга сами, а разных — уживаются; проверка — `job.in(запись)`, добавление — `job.addTo`, запись одного улучшения — `job.code()`.
Железная дорога — `Job.RAILROAD` (метка `work_railroad`, транспорт 2: считается и за дорогу, разорение оставляет
дорогу): только поверх дороги (`Work.NO_ROAD`; приказ «тянуть до клетки» сначала кладёт дорогу), нужны технология и
ресурсы работы (`JobDef.requiresResources`, `WorkRules.supplied` — дошли хотя бы до одного города владельца, иначе
`Work.NO_RESOURCE`); шаг между клетками с ней стоит ноль (`UnitMovement.stepCost`; `World.hasRailroads` выключает оценку
поиска пути), шахте и орошению прибавляет `GameRules.railroadBonus`; под городом появляется сама (`WorkRules.endTurn`).
Работы на клетке идут по местам (`Job.slot`, `Job.SLOTS` на клетку: по одному на поле записи улучшений и одно на снятие
покрова): `World.tileJob(tile, slot)`, `tileJobProgress(tile, slot)`, `WorkRules.progress(world, tile, job)`. Разные
рабочие строят дорогу и шахту разом; работа, начатая на занятом месте, вытесняет прежнюю. Сколько ходов осталось —
`turnsLeft(world, tile, job)`, сколько займёт, если юнит возьмётся, — `turnsWith(world, unit, job)` (подсказка кнопки).
Вырубка леса и расчистка джунглей и болот — `Job.CLEAR_FOREST`, `Job.CLEAR_WETLANDS` (метки `work_clear_forest`,
`work_clear_wetlands`; поля улучшений нет — `layer()` null): снимает покров тот, у кого `TerrainDef.clearedBy` — эта
работа; `World.clearCover` меняет покров на своей копии карты (`WorldMap.ownCopy`, цена входа и непроходимость
пересчитываются, при смене высоты — `rebuildVision`). Щиты (`JobDef.shields`) уходят ближайшему городу владельца
(`WorkRules.nearestCity`), слушатель мира узнаёт через `WorldEvents.coverCleared` (клиент пишет их над клеткой).

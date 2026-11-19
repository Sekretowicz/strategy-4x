# core.rules

Правила игры: только эти функции меняют `World`. Здесь же — что из состояния партии хранит `World` для каждой
механики. Общие правила — в корневом `CLAUDE.md`, устройство карты и сетки — в `core/CLAUDE.md`.

Подробности по механикам — в правилах `.claude/rules/core-rules-*.md`: каждое подгружается само, когда читаешь
класс механики или его тест; берясь за механику из теста или из другого пакета, прочитай нужное правило сам.
- `MoodRules` — настроение жителей, роскошь, беспорядки и праздник — `.claude/rules/core-rules-mood.md`
- `OccupationRules` — захват: сопротивление, ассимиляция, переход города; черты цивилизаций (`CivDef.modifiers`); грабёж — `.claude/rules/core-rules-occupation.md`
- `AirRules` — авиация: базы, аэродромы, авианосцы, задания, перехват, ПВО — `.claude/rules/core-rules-air.md`
- `BombardRules` — обстрел и ракеты; руины разрушенных городов — `.claude/rules/core-rules-bombard.md`
- `TradeRules` — торговая сеть по дорогам, воде и воздуху; колонии — `.claude/rules/core-rules-trade.md`
- наместник (`CityGovernor`, `keepOrder`), ускорение (`hurry`), `GovernmentRules` — формы правления и анархия — `.claude/rules/core-rules-government.md`
- `CorruptionRules` — коррупция и waste города: сбор входных чисел из мира для модуля `corruption` (расстояние до дворца,
  города и численность армии державы `World.armyUnits`, кэш расстояний до дворца `World.corruptionStale`, постройки с `Stat.CORRUPTION`/`CORRUPTION_CAP`, черта `CORRUPTION_OCN`);
  потери вычитаются из сырых торговли и щитов в `CityRules` до процентов построек; нет форм правления — нет коррупции;
  набор чисел — `GovernmentDef.corruption`; армия крадёт при любой форме правления; праздник города (`World.cityCelebrating`,
  фиксируется в конце хода `MoodRules.updateCelebration`, события `celebrationStarted/Ended`) сокращает только waste
  (`wasteBp`) и даёт форме правления прибавки клеткам (`GovernmentDef.celebration`, `GovernmentRules.celebrationBonus`); оценка для ИИ — `centerSaving`, `lostUnder` (`ai.GovernmentChoice` выбирает форму правления); план — `docs/PLAN_CORRUPTION.md`
- `TransportRules` — корабли с грузом, посадка, высадка — `.claude/rules/core-rules-transport.md`
- `WorkRules` — работы (`Job`), поля улучшений клетки, железная дорога — `.claude/rules/core-rules-work.md`
- `VictoryRules` — режимы победы, очки, выбывание — `.claude/rules/core-rules-victory.md`
- `VisionRules` — обзор, разведанное, память игрока о скрытых клетках — `.claude/rules/core-rules-vision.md`
- `BarbarianRules`, `BarbarianAi` — лагеря, набеги, корабли, шкала агрессивности — `.claude/rules/core-rules-barbarians.md`
- `DiseaseRules` — болезни от рельефа (`TerrainDef.diseasePercent`, `DiseaseParams` из `data/rules/disease.json`):
  город бросает раз за ход на сумму клеток округи, военный юнит (невоенные не болеют) — на свою клетку, если простоял ход; пойму лечит технология
  с `TechDef.TAG_CURES_DISEASE`. Звать до `UnitRules.endTurn` (там очки движения возвращаются) — так делают
  `Autoplay`, прототип и трассы `desktop`; события `WorldEvents.diseaseStruck`, `unitDiseased`.
- Дипломатия — пакет `core.diplomacy` со своим `CLAUDE.md`.

## Города, юниты, бой, наука, постройки

`core.rules.CityRules` — правила городов по Civ3: где можно основать (`canFound` возвращает
причину отказа), территория, культура города и границы по ней (`borderLevel` — степени
`GameRules.borderFactor`: 10, 100, 1000; `borderArea` — форма Civ3, шаг через угол за полтора;
`setCulture` раздвигает границы, занятых клеток не отбирает; культуру дают постройки и
из сценария; при захвате культура своя у каждого владельца — `World.cityPastCulture`, отвоевавший получает
свою назад, великое чудо даёт культуру только построившему — `World.wonderBuilder`), рабочие клетки («толстый крест» в своих границах), урожай клеток
и города, рост и голод, ручная расстановка жителей, производство юнитов (щиты копятся,
готовый юнит появляется в городе; `canBuild` возвращает причину отказа; строить можно типы
с меткой `UnitRules.TAG_BUILDABLE`, если известна технология типа, он положен цивилизации и до города дошли нужные ему
ресурсы — `UnitDef.requiresResources`, из `.biq` поля PRTO 120..128, иначе `NEEDS_RESOURCE`; без ресурса прежний тип не
устаревает; пропал ресурс, пока юнит строился, — город переходит на `defaultProduction`). `core.rules.UnitRules` — юниты: шаг и его
цена, путь до цели насколько хватает хода, основание города поселенцем, конец хода для всего
мира; команды юнита и постоянные приказы (`UnitOrder` в `World`: приказ, клетка-цель, работа; `unitOrderTurn` — ход,
когда что-то из трёх сменилось последний раз: по нему ИИ видит застрявший замысел):
`fortify`, `sentry`, `goTo`, `route` («тянуть дорогу до клетки»), `wake`; `advance` выполняет приказ
идти в начале каждого хода (`endTurn`) по пути, запомненному в `World` (`unitPath`, `unitPathAt`; смена приказа
или цели его стирает), а заново прокладывает, только когда шаг перекрыт; `path` сразу отвечает «пути нет», если на
саму цель не встать, через пустой город того, с кем мир, не идёт (`seizesInPeace`: шаг в него объявил бы войну;
кончаться в нём путь может), а приказ идти и `moveAlong` в такой город не входят вовсе — война мимоходом не
начинается, `turnsToReach` считает ходы по пути; разовые `pillage` и
`joinCity` (метки `TAG_PILLAGE`, `TAG_JOINS_CITY`); улучшение `upgrade` (`canUpgrade` — причина отказа, метка
`TAG_UPGRADES` — «Upgrade Unit» из `.biq`): в своём городе с постройкой для стихии юнита (метки ветеранов —
казармы, гавань, аэропорт), до последнего типа цепочки `upgradesTo`, который город мог бы строить (`upgradeTarget`;
недоступные звенья пропускаются), за `upgradeCost` = разница цен в щитах × `GameRules.upgradeGoldPerShield`, вдвое
дешевле с чудом `TAG_HALF_UPGRADE_COST`; нужны очки движения, ход юнита кончается, опыт, приказ и урон остаются
(`World.setUnitType`). Тест — `UnitUpgradeTest`. Юнита с приказом `nextUnitToMove` (и обратный `previousUnitToMove`) не предлагает;
`stack(юнит, sameType)` — кто пойдёт по приказу всей стопке: свои с очками движения, той же стихии и с тем же носителем. В `World` юниты — параллельные массивы со списком на клетку (стопки) и переиспользованием
номеров. `core.rules.CombatRules` — бой на карте: нападение на соседнюю
клетку, выбор защитника, прибавки к защите (рельеф, город, река, крепость, укрепившийся юнит —
`GameRules.fortifyDefensePercent`/`fortressDefensePercent`), боевой опыт (уровень юнита в `World`, уровни —
`GameRules.experience`: повышение после победы, отступление быстрых), бросок кубиков явно переданным
`RandomGenerator`; пустой чужой город занимается шагом (`UnitRules.canCapture`,
`CityRules.capture`); город по сделке — `CityRules.cede` (гарнизон уходит в столицу прежнего владельца), во что он
обходится — `CityRules.worth` (постройки по цене и жители по цене жителя у поселенца). Гибель юнита, захват и
разрушение города идут ещё и в счёт войны (`core.diplomacy.WarRules`). `core.data.GameRules` — числа правил. У игрока в `World` —
цивилизация (`CivDef`), казна, доля науки, известные технологии (`TechDef`) и изучаемая;
`core.rules.ResearchRules` — что можно изучать, цена, срок, конец хода игрока; очередь исследований (`World.researchQueued`:
`path` к цели, `setGoal`, `researchNext` — в конце хода после изученной и при получении изучаемой по сделке;
`setResearch` очередь очищает; в снимке — `techQueuePlace`); доли науки и развлечений
(`setScienceRate`, `setLuxuryRate`) идут шагами по `RATE_STEP` = 5 %, а лишнее сверх ста уступает другая доля.
`core.rules.BuildingRules` — постройки (`BuildingDef`: обычные, малые и великие чудеса): что город
может строить (`canConstruct` возвращает причину отказа; чудо держава строит в одном городе за раз — `WONDER_IN_PROGRESS`;
второй дворец — метка `BuildingDef.TAG_SECOND_PALACE` (Forbidden Palace, Secret Police HQ): не в городе, где уже есть дворец или такой
же центр (`PALACE_HERE`), и не раньше половины оптимального числа городов (`TOO_FEW_CITIES`); он — второй центр отсчёта расстояния
для коррупции) и что построенное даёт — культура и
содержание за ход, проценты к щитам, колбам, налогам (`Stat` + `Modifier`), прибавки клеткам воды,
амбар, предел роста без акведука и больницы, стены, ветераны из казарм, дворец как признак
столицы, «богатство» (`Stat.WEALTH`, `shieldsPerGold`: не достраивается, щиты уходят в казну). Действует ли
постройка в городе — `acts`: стоит в нём и (чудо) не устарела — `expired`, либо её даёт чудо владельца (`Stat.GRANTS`,
`GRANTS_CONTINENT`, `World.buildingGrantedBy`); на `acts` стоят `percent`, `hasTag`, `tileBonus` и лица `MoodRules`.
Чудеса на всю державу — `empireHas` (метка), `empireFlat`/`empirePercent` (`World.buildingFlat`, `buildingPercent`):
`SHIP_MOVES` (`UnitRules.fullMoves`), `VS_BARBARIANS` (бой), `GROWTH_CITIZENS` (рост), `FREE_TECHS` (`complete` →
`ResearchRules.grantCurrent`), `TAG_SHARED_KNOWLEDGE` (`ResearchRules.endTurn`), `TAG_PAYS_COMMERCIAL_UPKEEP`
(`maintenance`); `TRADE_TILE_COMMERCE` — в `tileBonus`. Части корабля — `Stat.SPACESHIP` (см. правило победы). Тест —
`WonderRulesTest`. В `World` постройки — бит на пару (город, постройка); город строит либо юнита
(`cityBuild`), либо постройку (`cityConstruction`).
Дипломатия (война и мир, знакомство, посольства, сделки) — отдельный пакет `core.diplomacy` со своим `CLAUDE.md`; правила отсюда зовут его (`DiplomacyRules.provoke` из боя и захвата, `DealRules.endTurn` из `UnitRules.endTurn`).

## Общее

Идущая работа и её накопленный объём — по клетке, занятость — по юниту. Очки
движения в `World` мелкие: одно очко из `UnitDef` — это `World.moveScale()` мелких, шаг по дороге
стоит одно. Под городом дорога ставится при основании (`CityRules.place`). Город без имени
называется по списку цивилизации (`CityRules.nextCityName`; имя, которое уже носит другой город на карте, — с «New »
впереди). Мир меняют только функции `core.rules`.
`MapSnapshot.of(World)` копирует города и территорию: после изменения мира клиент берёт новый.

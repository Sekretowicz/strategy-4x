# core.rules

Правила игры: только эти функции меняют `World`. Здесь же — что из состояния партии хранит `World` для каждой
механики. Общие правила — в корневом `CLAUDE.md`, устройство карты и сетки — в `core/CLAUDE.md`.

`core.rules.CityRules` — правила городов по Civ3: где можно основать (`canFound` возвращает
причину отказа), территория, культура города и границы по ней (`borderLevel` — степени
`GameRules.borderFactor`: 10, 100, 1000; `borderArea` — форма Civ3, шаг через угол за полтора;
`setCulture` раздвигает границы, занятых клеток не отбирает; культуру дают постройки и
из сценария; при захвате культура своя у каждого владельца — `World.cityPastCulture`, отвоевавший получает
свою назад, великое чудо даёт культуру только построившему — `World.wonderBuilder`), рабочие клетки («толстый крест» в своих границах), урожай клеток
и города, рост и голод, ручная расстановка жителей, производство юнитов (щиты копятся,
готовый юнит появляется в городе; `canBuild` возвращает причину отказа; строить можно типы
с меткой `UnitRules.TAG_BUILDABLE`, если известна технология типа и он положен цивилизации). `core.rules.UnitRules` — юниты: шаг и его
цена, путь до цели насколько хватает хода, основание города поселенцем, конец хода для всего
мира; команды юнита и постоянные приказы (`UnitOrder` в `World`: приказ, клетка-цель, работа):
`fortify`, `sentry`, `goTo`, `route` («тянуть дорогу до клетки»), `wake`; `advance` выполняет приказ
идти в начале каждого хода (`endTurn`) по пути, запомненному в `World` (`unitPath`, `unitPathAt`; смена приказа
или цели его стирает), а заново прокладывает, только когда шаг перекрыт; `path` сразу отвечает «пути нет», если на
саму цель не встать, `turnsToReach` считает ходы по пути; разовые `pillage` и
`joinCity` (метки `TAG_PILLAGE`, `TAG_JOINS_CITY`). Юнита с приказом `nextUnitToMove` не предлагает. В `World` юниты — параллельные массивы со списком на клетку (стопки) и переиспользованием
номеров. `core.rules.CombatRules` — бой на карте: нападение на соседнюю
клетку, выбор защитника, прибавки к защите (рельеф, город, река, крепость, укрепившийся юнит —
`GameRules.fortifyDefensePercent`/`fortressDefensePercent`), боевой опыт (уровень юнита в `World`, уровни —
`GameRules.experience`: повышение после победы, отступление быстрых), бросок кубиков явно переданным
`RandomGenerator`; пустой чужой город занимается шагом (`UnitRules.canCapture`,
`CityRules.capture`). `core.data.GameRules` — числа правил. У игрока в `World` —
цивилизация (`CivDef`), казна, доля науки, известные технологии (`TechDef`) и изучаемая;
`core.rules.ResearchRules` — что можно изучать, цена, срок, конец хода игрока; доли науки и развлечений
(`setScienceRate`, `setLuxuryRate`) идут шагами по `RATE_STEP` = 5 %, а лишнее сверх ста уступает другая доля.
`core.rules.BuildingRules` — постройки (`BuildingDef`: обычные, малые и великие чудеса): что город
может строить (`canConstruct` возвращает причину отказа) и что построенное даёт — культура и
содержание за ход, проценты к щитам, колбам, налогам (`Stat` + `Modifier`), прибавки клеткам воды,
амбар, предел роста без акведука и больницы, стены, ветераны из казарм, дворец как признак
столицы, «богатство» (`Stat.WEALTH`, `shieldsPerGold`: не достраивается, щиты уходят в казну). В `World` постройки — бит на пару (город, постройка); город строит либо юнита
(`cityBuild`), либо постройку (`cityConstruction`).
`core.rules.MoodRules` — настроение жителей по Civ3 (числа — `GameRules.mood`, `MoodParams`; без них
все довольны): `mood` — счастливые, довольные, недовольные и развлекатели (жители не на клетках) одним
`long`; довольные лица — постройки (`BuildingDef.happy`, `Stat.CONTENT_EMPIRE` — другим городам владельца,
`Stat.CONTENT_OF` — процент к лицам чужой постройки, метка `continental`) и войска в городе, счастливые —
виды роскоши, дошедшие до города по торговой сети (`TradeRules.luxuries`, метка рынка `luxury_trade`), и
`CityRules.cityLuxury` (доля торговли плюс развлекатели). Настроение не хранится — считается из мира.
`disorder` — недовольных больше, чем счастливых: `cityShields`, `cityCommerce`, наука и налоги города — ноль,
еда не копится. `World.continentOf` — материк клетки. В снимке — `cityHappy/Content/Unhappy/Entertainers`,
`cityDisorder`, `cityCelebrating`, `cityHasResource`, `cityCrowded`/`cityResentful` (причины недовольства),
`cityGovernor`, колонии. Решения и отличия от оригинала — `DESIGN.md`, «Города».
`core.rules.OccupationRules` — захваченные города по Civ3 (числа — `MoodParams.occupation`, `OccupationParams`;
`NONE` — захват без последствий): взятый город помечен (`World.cityUnsettled`), в конце хода жители прежнего
владельца решают, сопротивляться ли (`resistChance`: отношение культур держав и формы правления —
`GovernmentDef.resistance`); сопротивляющиеся (`World.cityResisters`, `cityResistNation`) не работают, не едят,
в `MoodRules.mood` не входят (`CityRules.citizens` — жители без них), стройку не ускорить (`Hurry.RESISTANCE`);
гарнизон (`garrison`: сухопутные с атакой или защитой) усмиряет по одному на юнита за ход; `aggrieved` — жители,
с чьей державой владелец воюет (рождённые довольными недовольны); ассимиляция — `GovernmentDef.assimilation`;
переход города — `flipPressure`, `flipDivisor`, `flipChance`, `safeGarrison`, `garrisonFor`, сам переход —
`CityRules.defect` (гарнизон пропадает). Всё случайное — `OccupationRules.endTurn(world, random)`: звать после
`UnitRules.endTurn`, как `BarbarianRules.endTurn`; `settle` решает о сопротивлении сразу (клиенту для окна
советника). У экспансионистов (`CivDef.EXPANSIONIST`) ассимиляция вдвое быстрее. Взявший город силой забирает
долю казны (`CityRules.plunder`); город помнит это — `World.cityConquered`, `cityLoot`. В снимке —
`cityResisters`, `cityAggrieved`, `cityFlipRisk`.
`core.rules.AirRules` — авиация: самолёт (`TAG_AIR`) по карте не ходит, стоит на базе (`base`: свой город или
аэродром `Job.AIRFIELD` на своей или ничьей клетке без чужих юнитов) или на своём авианосце с местом
(`canLand`; авианосец — корабль с меткой `TransportRules.TAG_CARRIES_AIR`, `isCarrier`, `hangarSpace`,
`carrierFor`; сухопутных он не возит) и раз в ход перелетает (`rebase`) не дальше `UnitDef.rebase` клеток.
Аэродром строит рабочий с меткой `work_airfield` на своей или ничьей суше (`Work.FOREIGN`) и уходит в него.
Задания — одно за ход в радиусе `UnitDef.range`: бомбёжка (`canBomb`, `bomb`, итог — `Sortie`; метка
`air_bombing`) — обстрел `BombardRules.volley`, до которого три преграды: дежурный истребитель (`interceptor`;
шанс — `BombardParams.interceptPercent`, по невидимке `stealth` — свой; бой насмерть, перехваченный не бомбит),
зенитная батарея города (`battery`, `Stat.AIR_DEFENSE`), юниты ПВО клетки (`UnitDef.airDefense`,
`flakPermille`); дежурство (`patrol`, `patrolling`, метка `air_intercept`) — приказ `UnitOrder.INTERCEPT`,
перехват в половине радиуса раз за ход. Точной бомбёжки и разведки нет. ИИ — `Barrage.fly`.
`core.rules.BombardRules` — обстрел по Civ3 и ракеты: стрелок (`shooter`: сухопутный или корабль с
`UnitDef.bombard` и `bombardRange`) бьёт по клетке в дальности (`canBombard` — причина отказа, `bombard` — итог в
`Result`), `rateOfFire` выстрелов с шансом `B / (B + D)`; цель — юнит, которого можно ранить (`victim`; не убивает
без меток `lethal_land`/`lethal_sea`), иначе жители и постройки города или улучшения клетки; цель — клетка с чужими юнитами с атакой или защитой, городом
или любым улучшением в чужих границах (`targetOwner`) (`GameRules.bombard`,
`BombardParams`; `Job.bombed`); ракета (`one_shot`) пропадает; тактическую (`TransportRules.TAG_TACTICAL`) возит
ракетоносец (`TAG_CARRIES_MISSILES`), и она стреляет с борта. `TransportRules.accepts`/`room` — кто кого возит.
Ядерных ракет и защитного обстрела нет. Город в одного жителя при взятии разрушается
(`CityRules.capture`); разрушенные города — руины в `World` (`ruinCount`, `ruinVictim`, `ruinBy`, `ruinKind`...).
`core.rules.TradeRules` — торговая сеть: ресурс доходит до города по дорогам через свою и ничью землю от
клетки в границах игрока или под его колонией (на клетке ресурса нужна дорога); города с гаванью
(`TAG_WATER_TRADE`) связаны, когда между ними можно проплыть по доступной игроку воде: побережье — сразу, клетки
с метками `TerrainDef.TAG_SEA`/`TAG_OCEAN` — с технологией с меткой `TechDef.TAG_SEA_TRADE`/`TAG_OCEAN_TRADE`
(`TechDef.tags`, из `.biq` — биты 13 и 14 флагов TECH); города с аэропортом (`TAG_AIR_TRADE`) связаны между собой;
пересчёт целиком, когда `World.tradeStale()` (менялись дороги, границы, города, постройки, колонии, изучена технология), итог
хранит `World` (`setTrade`). Колония — работа `Job.COLONY` (метка `work_colony`, сооружение 2): только на ничьей клетке с
небонусным ресурсом, рабочий уходит в неё; чья она — список в `World` (`colonyAt`, номер непостоянен);
пропадает в чьих-либо границах, от чужого юнита и от разорения (`WorkRules.dropColony`).
Наместник — биты `CityGovernor` на город (`World.cityGovernor`, образец новых городов —
`playerGovernor`, по умолчанию `MOODS`): `CityRules.keepOrder` усмиряет город и возвращает жителей на
клетки (зовётся из `assignWorkers`, после роста и в `endTurn`), поручения «налегать» меняют веса
расстановки, `AiPlayer.govern` ведёт производство городов с `PRODUCTION`. Поэтому тест, которому нужны
беспорядки, снимает поручение (`world.setPlayerGovernor(player, 0)` до основания города).
Ускорение — `CityRules.canHurry` (причина отказа), `hurryCitizens`/`hurryGold`, `hurry`: способ — от формы
правления (`GovernmentRules.hurry`): жители за щиты (`MoodParams.hurryShields`), память о них —
`World.cityResentment` в ходах, `MoodRules.resentful`; или золото (`MoodParams.hurryGold` за щит, вдвое с
пустым ящиком). `core.rules.GovernmentRules` — формы правления (`GovernmentDef` в `GameRules.governments`,
у игрока — `World.playerGovernment`, без них действуют числа `MoodParams`): `revolt` уводит в переходную форму
(анархию) на `GameRules.anarchyTurns` ходов, после неё `adopt` принимает выбранную; от формы зависят только
способ ускорения и предел военной полиции (`militaryPolice`).
`core.rules.DiplomacyRules` — ядро дипломатии: война или мир на пару игроков (бит в `World`, `atWar`/`setWar`),
с варварами воюют все и всегда; `canDeclareWar`/`canMakePeace` возвращают причину отказа; удар по юниту и захват
города того, с кем мир, сами объявляют войну (`provoke` из `CombatRules.attack` и `UnitRules.move`); объявление
войны рвёт сделки пары и зовёт партнёров жертвы по пакту (`DealRules.Kind.MPP`). Фиксированные союзы сценария —
`DiplomacyRules.lock` (бит на пару, `World.relationLocked`): такой паре не объявить войну и не помириться
(`War.LOCKED`, `Peace.LOCKED`, `Offer.LOCKED`), а при зафиксированном мире — не ударить (`Attack.ALLY`) и не занять
город (`lockedPeace`); из `.biq` — секция GAME (`Civ3Scenario.civAlliances`, `allianceNames`). Знакомство — бит на пару
(`World.hasContact`; `updateContacts` в конце `UnitRules.endTurn`: юниты или границы сошлись), посольство — бит на
направленную пару (`canEstablishEmbassy`/`establishEmbassy`, причина отказа — `Embassy`), `capital`, `knowsTag`
(умение технологий с меткой; нет такой технологии в правилах — открыто всем), `rightOfPassage` — только флаг.
Числа — `GameRules.diplomacy` (`DiplomacyParams`; `NONE` — сделок и посольств нет), метки технологий —
`TechDef.TAG_EMBASSY`, `TAG_PROTECTION`, `TAG_PASSAGE`, `TAG_ALLIANCE`, `TAG_EMBARGO`, `TAG_MAP_TRADE`,
`TAG_CONTACT_TRADE` (из `.biq` — биты 0, 8–11, 15, 16 флагов TECH, `Civ3Scenario.TECH_FLAG_TAGS`).
`core.rules.DealRules` — сделки: пункт — один `long` (`item(вид, кто даёт, аргумент, количество)`, вид — `Kind`),
предложение — `long[]`; `canOffer` (причина — `Offer`), `offerable`, `canSign`/`sign` (разовые пункты исполняются,
длящиеся — действующая сделка в `World`: параллельные массивы, номера переиспользуются), `find`, `turnsLeft`,
`canCancel`/`cancel` (до срока — срыв, `World.brokeDeal`), `endTurn` (в `UnitRules.endTurn`: золото за ход, обрыв
без платы, пути или источника). Ресурс по сделке — источник в сети столицы получателя (`TradeRules.linked`,
`exportable`); эмбарго, союз (объявляет цели войну), мир (`Kind.PEACE`). Решения и отличия — `DESIGN.md`,
«Дипломатия, ядро». `core.ai.DealAi` — заглушка ИИ на столе торга: `worth`, `judge` (`Verdict` из пяти ступеней),
`counter`, `bid`, `negotiate` (из `AiPlayer.playTurn`: мир и обмен роскошью только с компьютерными игроками —
`World.playerHuman`, прототип отмечает так активного игрока). В снимке — `hasContact`, `atWar`, `hasEmbassy`,
`rightOfPassage`, `mutualProtection`, `allied`, `brokeDeal`, сделки (`dealCount`, `dealItem`, `dealTurnsLeft`,
`dealNumber`). Интерфейса дипломатии нет.
`core.rules.TransportRules` — перевозка по морю: корабль (`TAG_SEA`) с `UnitDef.capacity` > 0 везёт столько
сухопутных юнитов владельца; груз стоит в стопке клетки корабля, его корабль — `World.unitCarrier` (в снимке
`MapSnapshot.unitCarrier`), `World.cargoCount`. Посадка — шаг сухопутного на воду со своим кораблём с местом
(`canStand` → `transportFor`; севший без приказа — часовой) или `board` в порту; высадка — шаг на сушу или
`unload` в порту; `relocate` переносит корабль с грузом (зовут `UnitRules.move` и бой). В море груз не
защищается (`CombatRules.defender`, `defensePower`) и пропадает с кораблём (`World.removeUnit`; в городе —
сходит на берег); с борта нападает только `UnitRules.TAG_AMPHIBIOUS` (иначе `Attack.FROM_SHIP`). Варвары не
садятся. Пути «через море» для сухопутного нет (свой корабль — только мост): перевозку ведёт ИИ (`Convoy`).
`core.rules.WorkRules` — работы рабочих (`Job`: дорога, шахта, орошение, крепость; свойства работы —
метка юнита, урожай, поле записи улучшений и номер в нём — в самом `Job`, в мире работа хранится как `Job.stored()`): улучшения клетки —
`short` в `World`, разбитый на поля (`Job.Layer`: биты 0–1 транспорт — уровни, дорога 1, под железную дорогу 2; биты 2–6 поле — шахта 1,
орошение 2; биты 7–11 сооружение — крепость 1, колония 2; биты 12–15 свободны под порчу клетки): в поле одно улучшение, поэтому улучшения одного поля
вытесняют друг друга сами, а разных — уживаются; проверка — `job.in(запись)`, добавление — `job.addTo`, запись одного улучшения — `job.code()`.
Железная дорога — `Job.RAILROAD` (метка `work_railroad`, транспорт 2: считается и за дорогу, разорение оставляет
дорогу): только поверх дороги (`Work.NO_ROAD`; приказ «тянуть до клетки» сначала кладёт дорогу), нужны технология и
ресурсы работы (`JobDef.requiresResources`, `WorkRules.supplied` — дошли хотя бы до одного города владельца, иначе
`Work.NO_RESOURCE`); шаг между клетками с ней стоит ноль (`UnitRules.stepCost`; `World.hasRailroads` выключает оценку
поиска пути), шахте и орошению прибавляет `GameRules.railroadBonus`; под городом появляется сама (`WorkRules.endTurn`).
`core.rules.VictoryRules` — победа и выбывание (`GameRules.victory`, `VictoryParams`: режимы `Mode`, предел ходов,
пределы и цены очков; `NONE` — победы нет): `endTurn` (последним в `UnitRules.endTurn`) начисляет очки за точки
победы (`World.victoryLocations`, `holder`), ведёт счёт, стирает выбывших (`defeat`: юниты и колонии пропадают,
города сносятся — `CityRules.raze`, `World.removeCity`, после него номера городов непостоянны) и ищет победителя
(`World.winner`, `Win`: господство, завоевание, культура, очки, время); события сообщают правила сами —
`unitDefeated`, `cityTaken`, `techLearned`, `wonderBuilt` (всегда последним действием: выбывание меняет номера
городов); король — `UnitDef.TAG_KING`, счёт королей ведёт `World`; коалиция — `allied` (зафиксированный мир при
`VictoryParams.coalition`), `points`, `score`, `won`. В снимке — `victory`, `victoryLocation*`, `playerPoints`,
`playerScore`, `playerDefeated`, `playerInGame`, `playerWon`, `win`, `winner`, `turnsLeft`. Цены очков за юнита,
город, технологию и чудо — догадка, не оригинал; решения — `DESIGN.md`, «Победа и режимы партии». ИИ о победе не знает.
Туман войны по Civ3 (`GameRules.vision`, `VisionParams`; `NONE` — тумана нет, все видят всё; правила оригинала —
`REFERENCE_CIV3_MECHANICS.md`, «Обзор и туман войны», решения — `DESIGN.md`, «Обзор и туман войны»): ведёт сам
`World` — смотрящие (юнит, город, каждая клетка территории игрока) видят на `radius` шагов, город — на
`cityRadius`, с возвышенности (`heights` по id рельефа, у клетки — наибольшая из трёх осей) ещё кольцо, если между
ними есть клетка ниже смотрящего, юнит с меткой `UnitDef.TAG_RADAR` — на `radarRadius` сквозь рельеф. Видимость —
счётчик смотрящих на пару (игрок, клетка) (`sightCount`, `visible`), разведанное — `Bits` (`explored`); правится
по ходу дела в `addUnit`, `removeUnit`, `setUnitTile` (сначала новая округа, потом снять старую), `setUnitOwner`,
`addCity`, `removeCity`, `setCityOwner`, `claimTile` — менять владельца клетки или юнита в обход них нельзя.
Скрывшуюся клетку игрок запоминает (`knownImprovements`, `knownOwner`, города — `cityMemoryAt`, `cityMemory*`, номер
записи непостоянен); `rebuildVision` — сверка с нуля для тестов; варвары видят всё. `core.rules.VisionRules` —
`giveMap` (обмен картами действием, пунктом сделки не стал), `exploredCount`. В снимке — `fog`, `explored`,
`visible`, `knownImprovements`, `knowsImprovement`, `knownOwner`, `rememberedCityAt`, `rememberedCity*`; правду
снимок несёт по-прежнему — прятать скрытое должен клиент (в `desktop` прячет: `desktop/CLAUDE.md`, «Туман войны»). ИИ тумана не учитывает (видит всё).
`core.rules.BarbarianRules` — варвары: их юнитами владеет номер `World.barbarianPlayer()`
(сразу за последним игроком: перебор `player < playerCount()` варваров не задевает, а данные игрока под
этим номером есть), лагеря — параллельные массивы в `World` (клетка, счётчик до следующего юнита, восстание;
номер лагеря непостоянен), `canPlaceCamp` возвращает причину отказа, `placeCamp` ставит лагерь со сторожем,
вошедший в пустой лагерь юнит игрока разоряет его за золото (`UnitRules.move` и победитель в `CombatRules.attack`),
`unitType`/`lineType` — каким типом варвары сейчас воюют (догоняют игроков: технологию должно знать больше
половины живых), `endTurn(world, random)` — лагеря появляются, копят отряд и восстают (звать после
`UnitRules.endTurn`), `sack` — варвар грабит беззащитный город по соседству и исчезает с добычей. Числа —
`GameRules.barbarians` (`BarbarianParams`); без них варваров нет. Обычно числа выводятся из одного —
агрессивности варваров: `BarbarianScale.params(агрессивность, типы юнитов)` (0 — нет варваров, уровни Civ3 —
константы `SEDENTARY` 50, `ROAMING` 100 — прежние числа, `RESTLESS` 150, `RAGING` 200; каждое число — степенная
кривая `base × (a/100)^exponent`, коэффициенты — `data/rules/barbarians.json`, сборка `core` кладёт `data/rules`
в classpath под `rules/`: `BarbarianScale.standard()`; мод — `DataRegistry.barbarianScale`); явные числа —
для тестов. Порог нападения и разброс цели ИИ варваров — тоже там (`attackPercent`, `targetJitter`). `CombatRules.attackPower`/`defensePower` —
грубые оценки силы для ИИ. `core.ai.BarbarianAi.playTurn(world, ..., random)` — ход варваров (после игроков,
перед концом хода): полный отряд выходит в набег на слабейший город в досягаемости или, если тот не по
силам, разорять улучшения; намерение юнита — приказ `UnitOrder.RAID` (цель — клетка города, без цели —
разорять; работа приказа 1 — «из восставшего лагеря, шансов не считает»). Морские варвары: лагерь у моря
(`BarbarianRules.harbor` — соседняя вода, не озеро) раз в `shipTurns` ходов спускает корабль типа
`shipType` (сильнейший в атаке морской тип, известный большинству; начальный — `BarbarianParams.navalUnit`),
пока кораблей меньше `maxShips`; корабли ходит `BarbarianAi` без приказа — охотятся на корабли игроков,
иначе плывут в случайную сторону. Предел числа варваров — `BarbarianRules.maxUnits`/`room`
(`BarbarianParams.unitsPerPlayer`, `landTilesPerUnit`: на игрока и на клетки суши; на пределе лагеря не копят, не
восстают, не спускают корабли, новых лагерей нет; счёт юнитов по владельцу — `World.unitCountOf`, суша — `landTiles`).
ИИ игроков против варваров — `core.ai.BarbarianHunt` (см. ниже). Решения и их причины — `DESIGN.md`, «Варвары».
Идущая работа и её накопленный объём — по клетке, занятость — по юниту. Очки
движения в `World` мелкие: одно очко из `UnitDef` — это `World.moveScale()` мелких, шаг по дороге
стоит одно. Под городом дорога ставится при основании (`CityRules.place`). Город без имени
называется по списку цивилизации (`CityRules.nextCityName`). Мир меняют только функции `core.rules`.
`MapSnapshot.of(World)` копирует города и территорию: после изменения мира клиент берёт новый.

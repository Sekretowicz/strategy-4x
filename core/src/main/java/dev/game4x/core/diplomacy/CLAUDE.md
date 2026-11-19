# core.diplomacy

Дипломатия: отношения игроков и сделки между ними. Отдельный пакет ядра (решение пользователя от 2026-10-12: дипломатия — свой модуль, а не часть `core.rules`). Отдельным модулем Maven не стала: её состояние хранит `World`, а бой и захват города объявляют войну (`provoke`), так что `core.rules` и `core.diplomacy` зовут друг друга. Мир меняют только функции этого пакета и `core.rules`. Общие правила — в корневом `CLAUDE.md`, остальные правила — `../rules/CLAUDE.md`. Тесты — `src/test/.../core/diplomacy` (`DiplomacyFixture` — общая заготовка мира, ею пользуются и тесты `rules`, `ai`).

`DiplomacyRules` — ядро дипломатии: война или мир на пару игроков (бит в `World`, `atWar`/`setWar`),
с варварами воюют все и всегда; `canDeclareWar`/`canMakePeace` возвращают причину отказа; удар по юниту и захват
города того, с кем мир, сами объявляют войну (`provoke` из `CombatRules.attack` и `UnitRules.move`); объявление
войны рвёт сделки пары и зовёт партнёров жертвы по пакту (`DealRules.Kind.MPP`; кто вступится — `defends`, одно правило для объявления и для ИИ). Фиксированные союзы сценария —
`DiplomacyRules.lock` (бит на пару, `World.relationLocked`): такой паре не объявить войну и не помириться
(`War.LOCKED`, `Peace.LOCKED`, `Offer.LOCKED`), а при зафиксированном мире — не ударить (`Attack.ALLY`) и не занять
город (`lockedPeace`); союз сценария — `allyForever` (мир зафиксирован и бит `World.scenarioAllied`, проверка —
`scenarioAllies`): только у него наивысшее отношение, цены союзника в `DealAi` и общая коалиционная победа, а
просто зафиксированный мир (партия без войн, `PlaytestSpec.peace`) их не даёт; из `.biq` — секция GAME (`Civ3Scenario.civAlliances`, `allianceNames`). Знакомство — бит на пару
(`World.hasContact`; `updateContacts` в конце `UnitRules.endTurn`: юниты или границы сошлись), окликнуть хозяина видимого чужого юнита (меню клетки «Contact») — `canContact`/`contact`, знакомит сразу; посольство — бит на
направленную пару (`canEstablishEmbassy`/`establishEmbassy`, причина отказа — `Embassy`), `capital`, `knowsTag`
(умение технологий с меткой; нет такой технологии в правилах — открыто всем), `rightOfPassage` — флаг сделки; без него боевой юнит в чужих границах при мире обижает хозяина (`AttitudeRules.trespass`, обида `Grievance.TRESPASS`, зовётся в `UnitRules.endTurn`), запрета входить нет. `PassageRules` — вторжение (`intrusion`, `trespassers`) и требование убрать войска: `demands` (кубик `BargainParams.withdrawPercent`, повтор `withdrawTurns`, счёт жалоб в `World.withdrawDemands`), `agree` (со второй жалобы — `UnitRules.teleport` за границу), `refuse` (обида). Окно — `DiplomacyScreen.demand`, зовёт `PrototypeGame.aiProposal`.
Числа — `GameRules.diplomacy` (`DiplomacyParams`; `NONE` — сделок и посольств нет), метки технологий —
`TechDef.TAG_EMBASSY`, `TAG_PROTECTION`, `TAG_PASSAGE`, `TAG_ALLIANCE`, `TAG_EMBARGO`, `TAG_MAP_TRADE`,
`TAG_CONTACT_TRADE` (из `.biq` — биты 0, 8–11, 15, 16 флагов TECH, `Civ3Scenario.TECH_FLAG_TAGS`).
`DealRules` — сделки: пункт — один `long` (`item(вид, кто даёт, аргумент, количество)`, вид — `Kind`),
предложение — `long[]`; `canOffer` (причина — `Offer`; рабочего отдают только из своей столицы — `NOT_IN_CAPITAL`), `offerable`, `canSign`/`sign` (разовые пункты исполняются,
длящиеся — действующая сделка в `World`: параллельные массивы, номера переиспользуются; подписанную слышит слушатель
мира — `WorldEvents.dealSigned`), `find`, `turnsLeft`,
`canCancel`/`cancel` (до срока — срыв: обида партнёра, `World.brokeDeal`), `endTurn` (в `UnitRules.endTurn`: золото за ход, обрыв
без платы, пути или источника, конец срока, если каждый ход даёт одна сторона — `expired`: соглашения, кроме мира, считаются за обе стороны, мир после неё остаётся). Ресурс по сделке — источник в сети столицы получателя (`TradeRules.linked`,
`exportable`); эмбарго, союз (объявляет цели войну), мир (`Kind.PEACE`), город (`Kind.CITY`: свой, не столица —
`Offer.CAPITAL`, только в войну и значит при мирном договоре — иначе `Offer.NOT_AT_WAR`; отдаётся `CityRules.cede`, гарнизон уходит в столицу); в войну к миру можно приложить золото, золото
за ход, технологии, ресурсы, рабочего и города; подписанный мир снимает с предложившего часть обиды на принявшего
(`AttitudeRules.peaceSigned` по `tribute` — сколько предложивший отдал, мерка правил в золоте). Решения и отличия — `docs/design/open-questions.md`,
«Дипломатия, ядро». `core.ai.DealAi` — ИИ на столе торга: `worth`, `judge` (`Verdict` из пяти ступеней; монополию — `monopoly` — отдаёт
только за технологию, золото за свою технологию ценит в `BargainParams.goldPercent`, отдаваемое — дороже при плохом
отношении), `counter` (сначала просит технологию, потом полезный ресурс, потом золото; за ресурс — золотом за ход в пределах свободного дохода, остаток разово), `bid`; `reviewDeals` — ИИ отменяет отслужившую срок сделку с ИИ, где каждый ход дают обе стороны, а он отдаёт больше, чем получает, покупатель приходит снова по новой цене; цена ресурса — польза получателю (`resourceWorth`: роскошь за город; стратегический — щиты державы × срок сделки × прибавка лучшему юниту, `lift`, плюс `resourceWorth` правил за открытую работу), отдающий теряет цену технологии и ресурса в доле `rivalryPercent` (общий враг: `свои города / (свои + города общих врагов)`, иначе 100), от того, с кем враг общий, монополию не берегут; `negotiate` (из `AiPlayer.playTurn`: посольство у каждого
знакомого, с кем его нет ни в одну сторону, при казне от трёх его цен — и у человека; мир, обмен технологиями
поиск сделки `trade` — с теми, с кем мир, если выпал кубик `rolled` (`BargainParams.dealPercent`, общий враг поднимает шанс; без генератора — со всеми): ИИ просит по очереди всё, чего хочет (`wishes`, дорогое вперёд), платит любым своим товаром (`barter`), остаток — `counter`; подписывает только с компьютерными игроками — `World.playerHuman`, прототип отмечает так активного игрока;
мир — по счёту войны (кто из пары предлагает — монетка `proposes`: младший по номеру с половинным шансом, старший после него — всегда; `WarScore.peaceGain`: плюс — хочет и заплатит, минус — хочет плату; проигрывающий платит
технологией, ресурсом, золотом и золотом за ход, без казны — городами: сначала взятыми у победителя, потом не больше
двух исконных, `ORIGINAL_CITY_PERCENT`; город ИИ отдаёт только за мир; сепаратного мира при союзе против врага в его
сроке нет); союзы — `seekAllies`: воюющий зовёт каждого ИИ, с кем мир и кто с врагом не воюет, в союз против врага и доплачивает; цена союза —
`allianceGain` со знаком, по силам армий и числу своих городов, вступающему — `мерка × log₂` его желания
(`WarDecision.willingness`: те же множители, что о нападении, — силы вместе с воюющими против цели, обида, ущерб,
реванш, свободная земля, сорванные сделки, чужая ссора, баланс сил; плюс — вступает даром); воюющий зовёт по
убыванию желания; плату вступающий просит технологией, ресурсом, потом золотом (`counter`); в союз-войну ИИ не
вступает, уже воюя, и против того, с кем подписал мир в этот же ход (`peaceThisTurn`); свободная земля и сделка с целью в её сроке не запрещают, а поднимают цену), `proposal` — с чем ИИ сам приходит к
человеку (ту же сделку, что уже приносил, — не раньше `BargainParams.repeatTurns` ходов: `World.proposalPrint`,
`proposalTurn`) (в войну — мир: с доплатой от себя, если мир ему нужен, или с требованием платы). Числа торга — `DiplomacyParams.bargain`
(`BargainParams`, стандартные — `data/rules/bargain.json`, мод — `DataRegistry.bargain`). В снимке — `hasContact`, `atWar`, `hasEmbassy`,
`rightOfPassage`, `mutualProtection`, `allied`, `brokeDeal`, сделки (`dealCount`, `dealItem`, `dealTurnsLeft`,
`dealNumber`), `relationLocked`. Интерфейс — в `desktop`: страница внешнего советника и экран переговоров (`desktop/CLAUDE.md`).

`WarRules` — счёт войны пары (хранилище — `World.war*`, заново с каждой войной, `begin` из `DiplomacyRules`): ходы
войны (`turns`), ходы без перемен (`stalled`: с начала войны или последнего взятого либо разрушенного города любой
стороной, `World.warChangeTurn`), убитые сухопутные юниты каждой стороны (`kills`, из `VictoryRules.unitDefeated` — бой, обстрел,
авиация), прирост и убыль клеток (`tilesGained`), взятые и удержанные города (`citiesHeld`: взятые за войну, но не больше
отнятых силой и удержанных, `World.cityTakenFrom`), разрушенные (`razed`, из `CityRules.destroy`; ещё и вечная обида
жертвы `Grievance.RAZED_CITY`), соприкасающиеся клетки (`contested`; ноль — общей границы нет), союзники стороны в этой
войне (`allies`). По нему судит о мире `core.ai.WarScore`. История пары за всю партию с новой войной не
сбрасывается (`World.warsEver`, `warPeaceTurn`, `warCapturesEver`, `warRazedEver`, `warKillsEver`): `warsEver`,
`peaceTurn` (пишет `ended` из `DealRules.peaceMade`), `capturesEver`, `razedEver`, `killsEver`, `alliancesEver`
(сколько раз пара подписывала союз против кого-то — пишет `DealRules.sign`, `World.addAllianceRecord`), `peacesEver`
(мир сделкой), `tradesEver` (обмены — `DealRules.exchange`: дали обе стороны, без мира и союза), `citiesTakenHeld`
(отнятые силой за любую войну) — постоянная память ущерба, на отношение не влияет; по ней `core.ai.WarDecision`
помнит реванш, прошлые войны и вражду. `DealRules.boundDeals` — сколько сделок в сроке сорвёт война пары.

`EspionageRules` — миссии дипломатов и шпионов экрана шпионажа: список — `DiplomacyParams.missions` (`MissionDef`: id
`EspionageRules.MISSION_*`, имя, описание, базовая цена, кто проводит; из `.biq` — секция ESPN, `Civ3Scenario.missions`),
`canPerform` (причина — `Mission`), `perform`, `diplomaticAdvance` (технология посольств), `espionageAdvance` (знает
технологию разведуправления), `intelligenceCenter` (город с постройкой `BuildingDef.TAG_SPY_MISSIONS`), `canConduct`
(кнопка E), `needsCity`, `risky`, `implemented`. Дипломатические миссии, кроме посольства, требуют посольства у цели;
шпионские — разведуправления и внедрённого шпиона (`World.hasSpy`, бит на направленную пару). `canPerform` без режима
риска — пускают ли правила; с ним — ещё город, режим риска и деньги (`NO_GOLD`). `cost` — цена по формуле оригинала,
`perform(..., risk, random)` — платит, бросает и возвращает итог одним `int` (`outcome` — `Outcome`, `stolenTech`);
`endTurn(world, random)` (в `Autoplay` и прототипе после `OccupationRules.endTurn`) снимает запрет на новое внедрение
(`World.spyBarred`). Пойманный — обида цели (`World.caughtSpying`), войны нет. Числа — `DiplomacyParams.espionage`
(`EspionageParams`). Кража планов, пропаганда, саботаж — `NOT_IMPLEMENTED`. Решение — `docs/design/open-questions.md`,
«Дипломатия, ядро», «Шпионаж».
`AttitudeRules` — отношение игрока к другому (направленное, одно для человека и ИИ), шкала прямая: выше нуля — хорошее; у союзников сценария (`scenarioAllies`) оно всегда наивысшее, а `DealAi` отдаёт им всё по нижней границе, 10% цены, золото берёт по номиналу и монополию не бережёт.
Складывается из расположения минус обиды. Расположение (`AttitudeParams.Goodwill`, хранимое — `Favor`, `World.favor`):
обмен (`TRADE`: сделка, где дали обе стороны или есть обоюдное соглашение, — очко без накопления, сходит за 20 ходов),
подарок (`GIFT`: дала одна сторона — очко за `gift.gold` золотых мерки `DealRules.tribute`, золото в `goldPercent`,
технология в `techPercent`; предел, сходит за `gift.turns`), ресурс по действующей сделке (`resourceDeal`, пока
получатель его берёт); всё вместе не выше `goodwill.max`; мир сюда не идёт; объявление войны обнуляет расположение
жертвы к напавшему (`forfeit`). Зовёт `DealRules.sign` (`AttitudeRules.dealSigned`). Обиды (`AttitudeParams.Grievance`: `WAR` — жертвы к агрессору, `BROKEN_DEAL`,
`CAUGHT_SPYING`, `RAZED_CITY` — вечная, срок ноль): `offend` прибавляет размер вида до предела, `endTurn` (в
`UnitRules.endTurn` после `DealRules.endTurn`) снимает долю, с которой один случай сходит за срок; обида на агрессора не
тает, пока идёт война; мир снимает с предложившего долю `peaceReliefPercent × мерка / (мерка + дань)` обиды за войну
(`peaceSigned`).
Агрессор — кто зовёт `declareWar` (сам, ударом через `provoke`, союзом при подписании); партнёры по пакту — нет.
Хранилище — `World.grievance` в сотых очка; наружу — `score` (сотые), `attitude` (целые очки), `level` (ярлык
`Level` по `AttitudeParams.Levels`). Числа — `DiplomacyParams.attitude` (`AttitudeParams`, стандартные —
`data/rules/attitude.json`, `AttitudeParams.standard()`, мод — `DataRegistry.attitude`); в снимке — `attitude`,
`attitudeLevel`. Решения — `docs/design/open-questions.md`, «Дипломатия, ядро».

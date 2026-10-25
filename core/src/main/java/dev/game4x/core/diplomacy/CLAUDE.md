# core.diplomacy

Дипломатия: отношения игроков и сделки между ними. Отдельный пакет ядра (решение пользователя от 2026-10-12: дипломатия — свой модуль, а не часть `core.rules`). Отдельным модулем Maven не стала: её состояние хранит `World`, а бой и захват города объявляют войну (`provoke`), так что `core.rules` и `core.diplomacy` зовут друг друга. Мир меняют только функции этого пакета и `core.rules`. Общие правила — в корневом `CLAUDE.md`, остальные правила — `../rules/CLAUDE.md`. Тесты — `src/test/.../core/diplomacy` (`DiplomacyFixture` — общая заготовка мира, ею пользуются и тесты `rules`, `ai`).

`DiplomacyRules` — ядро дипломатии: война или мир на пару игроков (бит в `World`, `atWar`/`setWar`),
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
`DealRules` — сделки: пункт — один `long` (`item(вид, кто даёт, аргумент, количество)`, вид — `Kind`),
предложение — `long[]`; `canOffer` (причина — `Offer`; рабочего отдают только из своей столицы — `NOT_IN_CAPITAL`), `offerable`, `canSign`/`sign` (разовые пункты исполняются,
длящиеся — действующая сделка в `World`: параллельные массивы, номера переиспользуются; подписанную слышит слушатель
мира — `WorldEvents.dealSigned`), `find`, `turnsLeft`,
`canCancel`/`cancel` (до срока — срыв: обида партнёра, `World.brokeDeal`), `endTurn` (в `UnitRules.endTurn`: золото за ход, обрыв
без платы, пути или источника). Ресурс по сделке — источник в сети столицы получателя (`TradeRules.linked`,
`exportable`); эмбарго, союз (объявляет цели войну), мир (`Kind.PEACE`). Решения и отличия — `docs/design/open-questions.md`,
«Дипломатия, ядро». `core.ai.DealAi` — ИИ на столе торга: `worth`, `judge` (`Verdict` из пяти ступеней; монополию — `monopoly` — отдаёт
только за технологию, золото за свою технологию ценит в `BargainParams.goldPercent`, отдаваемое — дороже при плохом
отношении), `counter` (сначала просит технологию, потом золото), `bid`, `negotiate` (из `AiPlayer.playTurn`: посольство у каждого
знакомого, с кем его нет ни в одну сторону, при казне от трёх его цен — и у человека; мир, обмен технологиями
`tradeTechs` и роскошью только с компьютерными игроками — `World.playerHuman`, прототип отмечает так активного игрока;
союзы — `seekAllies`: воюющий зовёт каждого ИИ, с кем мир и кто с врагом не воюет, в союз против врага и доплачивает; цена союза —
`allianceWorth`, по силам армий и числу своих городов; в союз-войну ИИ не вступает, пока ему есть куда расселяться
(`WarDecision.freeLand`) и уже воюя), `proposal` — с каким обменом ИИ сам приходит к человеку. Числа торга — `DiplomacyParams.bargain`
(`BargainParams`, стандартные — `data/rules/bargain.json`, мод — `DataRegistry.bargain`). В снимке — `hasContact`, `atWar`, `hasEmbassy`,
`rightOfPassage`, `mutualProtection`, `allied`, `brokeDeal`, сделки (`dealCount`, `dealItem`, `dealTurnsLeft`,
`dealNumber`), `relationLocked`. Интерфейс — в `desktop`: страница внешнего советника и экран переговоров (`desktop/CLAUDE.md`).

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
`AttitudeRules` — отношение игрока к другому (направленное, одно для человека и ИИ), шкала прямая: выше нуля — хорошее.
Пока складывается только из обид (`AttitudeParams.Grievance`: `WAR` — жертвы к агрессору, `BROKEN_DEAL`,
`CAUGHT_SPYING`): `offend` прибавляет размер вида до предела, `endTurn` (в `UnitRules.endTurn` после
`DealRules.endTurn`) снимает долю, с которой один случай сходит за срок; обида на агрессора не тает, пока идёт война.
Агрессор — кто зовёт `declareWar` (сам, ударом через `provoke`, союзом при подписании); партнёры по пакту — нет.
Хранилище — `World.grievance` в сотых очка; наружу — `score` (сотые), `attitude` (целые очки), `level` (ярлык
`Level` по `AttitudeParams.Levels`). Числа — `DiplomacyParams.attitude` (`AttitudeParams`, стандартные —
`data/rules/attitude.json`, `AttitudeParams.standard()`, мод — `DataRegistry.attitude`); в снимке — `attitude`,
`attitudeLevel`. Решения — `docs/design/open-questions.md`, «Дипломатия, ядро».

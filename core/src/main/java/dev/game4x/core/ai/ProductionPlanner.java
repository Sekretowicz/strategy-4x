package dev.game4x.core.ai;

import dev.game4x.core.data.BuildFocus;
import dev.game4x.core.data.BuildingDef;
import dev.game4x.core.data.CityGovernor;
import dev.game4x.core.data.CivDef;
import dev.game4x.core.data.GameRules;
import dev.game4x.core.data.UnitDef;
import dev.game4x.core.data.VictoryParams;
import dev.game4x.core.effect.Modifier;
import dev.game4x.core.effect.Stat;
import dev.game4x.core.grid.GridTopology;
import dev.game4x.core.rules.AirRules;
import dev.game4x.core.rules.BuildingRules;
import dev.game4x.core.rules.CityRules;
import dev.game4x.core.rules.CorruptionRules;
import dev.game4x.core.rules.CombatRules;
import dev.game4x.core.rules.GovernmentRules;
import dev.game4x.core.rules.ResearchRules;
import dev.game4x.core.rules.MoodRules;
import dev.game4x.core.rules.TransportRules;
import dev.game4x.core.rules.UnitRules;
import dev.game4x.core.world.World;

import java.util.Arrays;

/**
 * Что ИИ строит в городе. Спорят все типы юнитов и все постройки, которые город может строить; у
 * каждого варианта ценность — сумма слагаемых ({@link Term}): за что именно он городу нужен. Слагаемое
 * умножается на пристрастие цивилизации к своему роду ({@link CivDef#buildOften},
 * {@link CivDef#buildNever}), сумма делится на срок постройки с запасом терпения:
 * {@code оценка = ценность / (ходы + терпение)}. Числа — {@link Weights}.
 *
 * <p>Юниты. Пустому городу любой сухопутный боец ценен одинаково и сильно — поэтому побеждает тот, кто
 * готов раньше, а при равном сроке сильнейший. Защитник — нехватка гарнизона (нужный гарнизон — от
 * чужой атаки рядом с городом и предела военной полиции; размер города и столица его не прибавляют) на
 * квадрат отношения его защиты к
 * лучшей из доступных городу; нападающий — так же по атаке, на скорость и на нажим: нужду в атаке против чужой
 * защиты ({@link MilitaryPower}), которая с перевесом убывает плавно и не до нуля — «нужной численности» армии нет. Сила берётся относительно лучшего доступного, а не сама:
 * иначе с каждой эпохой юниты перевешивали бы постройки. Квадрат — потому что в правилах Civ3 сила на
 * щит у всей древней линейки одна, а один сильный юнит лучше двух слабых. Военный замысел
 * ({@link MilitaryDemand}) добавляет нападающим слагаемое за нехватку в ударной группе (морской пехоте —
 * больше, когда группа поплывёт), а городам у воды порта — транспорты и корабли охраны. Поселенец —
 * когда есть куда селиться, город может отдать жителей ({@link GrowthPlan}) и есть провожатый; рабочий —
 * пока рабочих меньше, чем городов. Боевые корабли — для замысла, береговой охраны и во флот (нажим против
 * сильнейшего чужого флота, как у нападающих). Бомбардировщики — тем же нажимом против чужой защиты и флота;
 * истребители — по чужой угрозе с воздуха городу на своё прикрытие ({@link MilitaryPower#airThreat}); авианосцы — по
 * самолётам на палубу. Разведчиков и орудий не строит: пользоваться ими он не умеет.
 *
 * <p>Когда городу не годится ничто — даже бойцы (их нечем строить), — он берётся за «богатство» — щиты в казну
 * ({@link BuildingRules#shieldsPerGold}).
 *
 * <p>Постройки — сумма по всему, что постройка даёт: культура, довольные лица (по числу жителей, которых
 * они успокоят), проценты и прибавки клеткам ценой урожая из {@link YieldWeights}, снятие предела роста
 * (тем ценнее, чем ближе город к пределу к концу стройки), минус содержание. За чудеса берутся только
 * города, первые у игрока по щитам.
 */
public final class ProductionPlanner {

    /** Выбор города: тип юнита или постройка; другое — {@link World#NONE}. Оба пусты — строить нечего. */
    public record Choice(int unitType, int building) {

        public static final Choice NOTHING = new Choice(World.NONE, World.NONE);
    }

    /** За что вариант получает очки. */
    public enum Term {
        /** Боец пустому городу. */
        EMPTY,
        /** Провожатый поселенцу. */
        ESCORT,
        DEFENSE,
        OFFENSE,
        /** Нападающий в ударную группу замысла. */
        CAMPAIGN,
        /** Места на транспортах для замысла. */
        TRANSPORT,
        /** Корабль охраны для замысла и береговой охраны. */
        NAVY,
        /** Боевой корабль во флот — против чужого флота, без замысла. */
        FLEET,
        /** Бомбардировщик: удар с воздуха. */
        STRIKE,
        /** Истребитель: городу под угрозой с воздуха. */
        COVER,
        /** Авианосец: палубы самолётам; бомбардировщик — пустым палубам в этом порту. */
        CARRIER,
        SETTLE,
        WORK,
        CULTURE,
        /** Довольные лица. */
        CALM,
        /** Проценты к урожаю города и прибавки клеткам. */
        YIELD,
        /** Снятие предела роста, амбар. */
        GROWTH,
        /** Меньше коррупции и waste: суд, полицейский участок, второй дворец. */
        CORRUPTION,
        WALLS,
        /** Казармы. */
        VETERANS,
        /** Космическая программа и части корабля в партии с космической гонкой. */
        SPACE,
        /** Содержание — вычитается. */
        UPKEEP;

        static final int COUNT = values().length;
    }

    /**
     * Числа выбора производства. Очки слагаемых — в одной шкале: по ним юниты спорят с постройками.
     *
     * @param patience         терпение в ходах: ценность делится на {@code ходы + терпение}. Меньше — ИИ
     *                         берёт то, что быстрее, больше — то, что ценнее
     * @param oftenPercent     на сколько процентов «build often» умножает слагаемое своего рода
     * @param neverPercent     то же для «build never»
     * @param empty            очки бойцу, пока в городе ни одного; должны быть в несколько раз больше очков
     *                         защитника, иначе молодой город возьмётся за дорогого
     * @param escort           очки второму бойцу, когда город готов строить поселенца
     * @param defense          очки лучшему из доступных защитников за каждого недостающего в гарнизоне;
     *                         слабейшему — меньше в квадрат отношения его защиты к лучшей
     * @param offense          очки лучшему из доступных нападающих с одним ходом при полной нехватке атаки;
     *                         слабейшему — меньше так же, быстрому — больше в {@code (ходы + 1) / 2} раз
     * @param settle           очки поселенцу
     * @param worker           очки рабочему, пока рабочих не хватает, при полном приоритете города
     *                         ({@link WorkerNeed#priority}: размер города, его земля и нехватка рабочих на город)
     * @param garrisonThreat   сколько сотых бойца прибавляет полная нехватка защиты города против чужой атаки
     *                         рядом с ним ({@code threatRadius})
     * @param guardPercent     какая доля чужой атаки рядом с городом — нужная ему защита
     * @param siegePercent     какая доля чужой защиты — нужная игроку атака
     * @param overseasPercent  какой долей считается армия соперника с другого материка
     * @param warPercent       во сколько процентов считается армия соперника, с которым игрок воюет
     * @param armyFloorPercent нужда в нападающих, в процентах от полной, у армии, во много раз сильнее чужой
     *                         защиты: войск не бывает слишком много, и нападающий всегда ценнее «богатства», но
     *                         с постройками спорит тем слабее, чем больше перевес
     * @param culture          очки за единицу культуры в ход
     * @param crampedPercent   множитель культуры для города, у которого её ещё нет: первое расширение
     *                         границ даёт городу всю рабочую округу
     * @param calm             очки за каждого жителя, которого постройка успокоит
     * @param calmSpare        очки за довольные лица, когда успокаивать некого
     * @param yield            очки за единицу цены урожая ({@link YieldWeights}), которую постройка прибавит в ход
     * @param growth           очки за снятие предела роста, когда город в него упёрся
     * @param granary          очки амбару в растущем городе
     * @param walls            очки стенам при полной нехватке защиты
     * @param veterans         очки казармам при полной нехватке войск
     * @param gold             сколько очков отнимает единица содержания
     * @param wonderCities     сколько городов игрока, первых по щитам, берутся за чудеса
     * @param settleRadius     на сколько шагов от города искать место под новый, решая, нужен ли поселенец
     * @param threatRadius     в скольких клетках от города чужая атака ему угрожает
     * @param peaceThreatPercent какой долей считается атака того, с кем мир (враг и варвары — целиком)
     * @param campaign         очки лучшему из доступных нападающих за каждого недостающего в ударной группе
     *                         (не больше трёх); слабейшему — меньше так же, как в {@code offense}
     * @param transport        очки транспорту за каждое нужное место, которое он закроет
     * @param navy             очки кораблю охраны, когда замыслу его не хватает
     * @param amphibiousPercent во сколько процентов ценнее для группы, которая поплывёт, морская пехота
     * @param patrol           очки боевому кораблю, когда береговой охране его не хватает; сильнейшему — полные
     * @param fleet            очки сильнейшему боевому кораблю во флот при полном нажиме на море (чужой флот есть,
     *                         своего нет); нижняя доля нажима — {@code fleetFloorPercent}
     * @param urgentPercent    во сколько процентов ценнее транспорты и охрана, когда бойцы набраны и ждут только их
     * @param bomber           очки сильнейшему бомбардировщику при полном нажиме; слабейшему — меньше в квадрат
     * @param interceptor      очки сильнейшему истребителю при полной угрозе городу с воздуха
     * @param carrier          очки авианосцу при полной нехватке палуб
     * @param wing             очки сильнейшему бомбардировщику в порту, где ждут пустые палубы своих авианосцев (с
     *                         числом мест {@code n} — доля {@code n / (n + 1)}); вровень с {@code fleet}: авианосец
     *                         без крыла — простаивающий флот, и порт иначе строил линкоры (Токио, WW2)
     * @param coverPercent     во сколько процентов атаки истребителя засчитывается против силы вылета врага
     * @param shipyardReach    не дальше стольких клеток от порта замысла город строит ему корабли: одинокий
     *                         транспорт издалека до порта не доходит
     * @param space            очки космической программе и каждой части корабля, когда в партии космическая
     *                         гонка (не подогнаны плейтестом: партий до космической эпохи пока нет)
     * @param fleetPeacePercent какой долей считается во флоте ({@code fleet}) флот того, с кем мир (враг — целиком)
     * @param fleetFloorPercent нижняя доля нажима на море без чужого флота: корабль — когда больше строить нечего
     * @param strikePeacePercent какой долей бомбардировщику ({@code bomber}) считаются защита и флот того, с кем мир
     */
    public record Weights(int patience, int oftenPercent, int neverPercent, int empty, int escort, int defense,
                          int offense, int settle, int worker,
                          int garrisonThreat, int guardPercent, int siegePercent, int overseasPercent,
                          int warPercent, int armyFloorPercent, int culture, int crampedPercent, int calm, int calmSpare,
                          int yield, int growth, int granary, int walls, int veterans, int gold,
                          int wonderCities, int settleRadius, int threatRadius, int peaceThreatPercent, int campaign,
                          int transport, int navy, int patrol, int fleet, int amphibiousPercent, int urgentPercent,
                          int bomber, int interceptor, int carrier, int wing, int coverPercent, int shipyardReach,
                          int space, int fleetPeacePercent, int fleetFloorPercent,
                          int strikePeacePercent) {

        public static final Weights DEFAULT = new Weights(10, 150, 30, 1000, 400, 60, 50, 350, 300,
                200, 50, 50, 25, 300, 25, 20, 250, 80, 10, 4, 300, 60, 30, 80, 8, 2, 7, 6, 50, 120, 120, 300, 150, 1000, 200, 300, 100, 120, 120, 1000, 450, 45,
                1000, 10, 5, 25);

        /** Оценка армий с поправками из этих чисел. */
        public MilitaryPower forces(World world) {
            return new MilitaryPower(world, overseasPercent, warPercent);
        }
    }

    /** Кому планировщик показывает каждый вариант, который он оценил: для трассы решений. */
    public interface Trace {

        /**
         * @param terms слагаемые по номеру {@link Term}, уже с пристрастием; массив общий, не хранить
         * @param score итог: сумма слагаемых, делённая на срок; ноль — вариант не годится
         */
        void option(boolean building, int index, int turns, long[] terms, long score);
    }

    /** Во столько раз оценка крупнее частного: чтобы деление на срок не съедало разницу. */
    private static final int SCORE_SCALE = 1000;

    private ProductionPlanner() {
    }

    /**
     * Город берётся за то, что выбрал планировщик. Начатое больше чем наполовину не бросает.
     *
     * @return изменилось ли производство
     */
    public static boolean apply(World world, int city, CitySites sites, MilitaryPower forces) {
        return apply(world, city, sites, forces, MilitaryDemand.NONE);
    }

    /** То же с нуждами военного замысла игрока. */
    public static boolean apply(World world, int city, CitySites sites, MilitaryPower forces, MilitaryDemand demand) {
        if (committed(world, city)) {
            return false;
        }
        Choice choice = choose(world, city, sites, forces, Weights.DEFAULT, demand, null);
        if (choice.building() != World.NONE) {
            return world.cityConstruction(city) != choice.building()
                    && BuildingRules.setConstruction(world, city, choice.building());
        }
        if (choice.unitType() == World.NONE) {
            return false;
        }
        return world.cityBuild(city) != choice.unitType() && CityRules.setProduction(world, city, choice.unitType());
    }

    /**
     * Город держится за начатое: построено больше половины, и планировщик его выбор не пересматривает.
     * Иначе выбор пересчитывается каждый ход ({@link #apply}).
     */
    public static boolean committed(World world, int city) {
        int cost = CityRules.buildCost(world, city);
        int stock = world.cityShieldStock(city);
        // Щитов меньше, чем город даёт за ход, — это остаток прошлой стройки, а не начатое: иначе богатый
        // город, достроив дешёвого юнита, строил бы таких же без конца. Щитов уже хватает, а вещь не готова —
        // юнит ждёт жителей, которых у города нет: держаться за него незачем.
        return cost > 0 && stock * 2 >= cost && stock < cost && stock >= CityRules.cityShields(world, city)
                && allowed(world, city);
    }

    /** Можно ли городу и дальше строить то, что он строит. */
    private static boolean allowed(World world, int city) {
        int construction = world.cityConstruction(city);
        return construction != World.NONE
                ? BuildingRules.canConstruct(world, city, construction) == BuildingRules.Construct.OK
                : CityRules.canBuild(world, city, world.cityBuild(city)) == CityRules.Build.OK;
    }

    /**
     * Что городу строить.
     *
     * @param sites  оценка мест под города этого игрока: по ней решается, нужен ли поселенец
     * @param forces оценка армий: по ней решается, сколько нужно войск
     */
    public static Choice choose(World world, int city, CitySites sites, MilitaryPower forces) {
        return choose(world, city, sites, forces, Weights.DEFAULT, null);
    }

    /**
     * @param trace кому показать все оценённые варианты; {@code null} — никому
     */
    public static Choice choose(World world, int city, CitySites sites, MilitaryPower forces, Weights weights,
                                Trace trace) {
        return choose(world, city, sites, forces, weights, MilitaryDemand.NONE, trace);
    }

    /**
     * @param demand чего не хватает военному замыслу игрока
     * @param trace  кому показать все оценённые варианты; {@code null} — никому
     */
    public static Choice choose(World world, int city, CitySites sites, MilitaryPower forces, Weights weights,
                                MilitaryDemand demand, Trace trace) {
        int owner = world.cityOwner(city);
        CivDef civ = world.playerCiv(owner);
        int stock = world.cityShieldStock(city);
        int shields = CityRules.cityShields(world, city);

        // Что у игрока уже есть и что уже строится в других городах.
        int tile = world.cityTile(city);
        int settlers = 0;
        int workers = 0;
        int defenders = 0;
        boolean waiting = false;
        for (int unit = 0; unit < world.unitSlots(); unit++) {
            if (!world.unitExists(unit) || world.unitOwner(unit) != owner) {
                continue;
            }
            UnitDef def = world.unitDef(unit);
            if (def.tags().contains(UnitRules.TAG_FOUNDS_CITY)) {
                settlers++;
                // Поселенец, который стоит в городе, ждёт провожатого.
                waiting |= world.unitTile(unit) == tile;
            } else if (WorkerPlanner.isWorker(world, unit)) {
                workers++;
            } else {
                defenders += world.unitTile(unit) == tile && UnitRole.garrison(def) ? 1 : 0;
            }
        }
        // Что для замысла уже строят другие города.
        int campaignBuilding = 0;
        int placesBuilding = 0;
        int escortsBuilding = 0;
        int cities = 0;
        int coastal = 0;
        int richer = 0;
        for (int other = 0; other < world.cityCount(); other++) {
            if (world.cityOwner(other) != owner) {
                continue;
            }
            cities++;
            coastal += CityRules.atWater(world, world.cityTile(other)) ? 1 : 0;
            richer += other != city && CityRules.cityShields(world, other) > shields ? 1 : 0;
            int build = world.cityBuild(other);
            if (other != city && world.cityConstruction(other) == World.NONE && build != World.NONE) {
                UnitDef def = world.unitTypes().get(build);
                settlers += def.tags().contains(UnitRules.TAG_FOUNDS_CITY) ? 1 : 0;
                workers += !def.tags().contains(UnitRules.TAG_FOUNDS_CITY) && UnitRole.TERRAFORM.of(def) ? 1 : 0;
                // Нужду замысла закрывает только то, что другой город достроит не позже этого: иначе островок,
                // которому строить транспорт тридцать ходов, держал бы без кораблей всю верфь страны.
                int theirs = CityRules.turnsToBuild(world, other);
                int ours = CityRules.turnsToBuild(def.cost(), stock, shields);
                if (theirs >= 0 && (ours < 0 || theirs <= ours)) {
                    campaignBuilding += attacker(def) ? 1 : 0;
                    placesBuilding += Forces.transport(def) ? def.capacity() : 0;
                    escortsBuilding += Forces.warship(def) || Forces.selfEscorting(def) ? 1 : 0;
                }
            }
        }
        // Нужды замысла, которые этот город может закрыть: бойцов — с материка места сбора, корабли — у его воды.
        // Замыслов на разных театрах может быть несколько: город строит для того, кому может помочь.
        demand = demand.serving(world, tile, weights.shipyardReach());
        int muster = demand.muster();
        int campaignShort = muster != World.NONE && world.continentOf(tile) == world.continentOf(muster)
                ? Math.min(3, demand.attackers() - campaignBuilding) : 0;
        boolean harbor = muster != World.NONE && Forces.sharesWater(world, tile, muster)
                && world.map().grid().distance(tile, muster) <= weights.shipyardReach();
        int placesShort = harbor ? demand.transport() - placesBuilding : 0;
        // Поселенцы в этом порту ждут корабля за море (Colonists): транспорт на столько мест, сколько их ждёт, за
        // вычетом мест на транспортах, что уже здесь или плывут сюда. Строит только сам порт: корабль из другого
        // порта поселенцы позовут сами.
        int colonists = Colonists.coastal(world, tile) ? Colonists.waiting(world, owner, tile, sites) : 0;
        boolean escortShort = harbor && demand.escorts() > escortsBuilding;
        // Береговую охрану строит любой город у воды; корабли, идущие в охрану похода, ей тоже засчитываются.
        boolean patrolShort = demand.patrols() > escortsBuilding;
        int bestNaval = 0;
        long freshNaval = 0;
        int bestBomb = 0;
        long freshBomb = 0;
        int bestFighter = 0;
        for (int type = 0; type < world.unitTypes().size(); type++) {
            UnitDef def = world.unitTypes().get(type);
            if (CityRules.canBuild(world, city, type) != CityRules.Build.OK) {
                continue;
            }
            if (Forces.warship(def) && MilitaryPower.naval(def) > bestNaval) {
                bestNaval = MilitaryPower.naval(def);
                freshNaval = bestNaval * MilitaryPower.fresh(world, def);
            }
            if (AirRules.bomber(def) && MilitaryPower.bomb(def) > bestBomb) {
                bestBomb = MilitaryPower.bomb(def);
                freshBomb = bestBomb * MilitaryPower.fresh(world, def);
            }
            bestFighter = AirRules.fighter(def) ? Math.max(bestFighter, def.attack()) : bestFighter;
        }

        // Сколько войск не хватает против сильнейшего соперника, в процентах от нужного.
        // Гарнизон и стены — против того, что стоит рядом с городом, а не против всей чужой армии: иначе на
        // войне, где армия врага считается втрое, каждый город копил бы защитников без предела.
        int localShort = shortage(CombatRules.defensePower(world, tile), MilitaryPower.attackNear(world, owner, tile,
                weights.threatRadius(), weights.peaceThreatPercent()) * weights.guardPercent() / 100);
        // Нужная атака — доля чужой защиты (на войне она считается втрое). Нажим — гладкая нужда в нападающих без
        // «нужной численности»: без армии — полная, при равенстве — между полной и нижней, при многократном
        // перевесе — к нижней (armyFloorPercent), но не к нулю. С пределом «нападающих на город» города при войне
        // строили «богатство», копя казну («Napoleonic Europe»: «богатство» у половины городов к концу партии).
        long need = forces.resistance(owner) * weights.siegePercent() / 100;
        long own = forces.attack(owner);
        int pressure = need + own <= 0 ? weights.armyFloorPercent()
                : (int) ((100 * need + weights.armyFloorPercent() * own) / (need + own));
        int attackShort = shortage(own, need);
        // Флот — нажимом против сильнейшего чужого флота: корабли топят транспорты и бьют по берегу, а без замысла
        // их не строили вовсе (Испания «Napoleonic Europe» — ни одного корабля за партию). Мерка «своего флота
        // хватает» без чужого — береговая охрана всем своим городам у воды (корабль на coastPerShip городов) из
        // лучших, что город может строить. Нажим (100·чужой² + нижняя доля·мерка²) / (чужой² + мерка² + свой²):
        // без своего флота — от нижней доли до полного, при равенстве с чужим — около половины, при перевесе —
        // к нулю, но не до нуля. С прежней постоянной нижней долей сильнейший корабль стоил не меньше четверти
        // полных очков — больше любой постройки, и порты строили корабли без конца (WW2: 76 городов из 108
        // к концу боя).
        // Мирный флот — малой долей (fleetPeacePercent), и нижняя доля — малая (fleetFloorPercent): с долей
        // peaceThreatPercent (50) и нижней долей сухопутных (25) нажим при равных флотах не падал ниже пятой части, корабль
        // во флот перевешивал любую постройку, и все строили флоты друг против друга — ~1200 боевых кораблей на партию,
        // по 0,1–0,4 атаки на корабль за партию (standard3, seed 1–40; у 605 держав из 800 — 15 курраг и больше разом).
        long rivalNavy = forces.rivalFleet(owner, weights.fleetPeacePercent());
        long ownNavy = forces.navy(owner);
        long coastNavy = coastal * freshNaval / MilitaryAi.Weights.DEFAULT.coastPerShip();
        long rivalSquare = rivalNavy * rivalNavy;
        long coastSquare = coastNavy * coastNavy;
        long seaSum = rivalSquare + coastSquare + ownNavy * ownNavy;
        // Округление вверх: при любом перевесе нужда не падает до нуля.
        int seaPressure = seaSum <= 0 ? weights.fleetFloorPercent()
                : (int) ((100 * rivalSquare + weights.fleetFloorPercent() * coastSquare + seaSum - 1) / seaSum);

        // Удар с воздуха — нажимом против всего, что есть бомбить: (100·цели + нижняя доля·(свои·цели / (цели + м) + м))
        // / (цели + свои + м). Здесь м — мирная мерка: свежий лучший бомбардировщик на каждый свой город, тающая
        // при целях (мерка² / (мерка + цели)). Целей много — как прежде и как у сухопутных нападающих: от полного до
        // нижней доли, без «нужной численности». Бомбить нечего — нижняя доля, тающая с каждым своим бомбардировщиком,
        // но не до нуля (округление вверх). С постоянной нижней долей бомбардировщики в вечном мире (ancient,
        // seed 31–41) копились сотнями; с формой флота (в квадратах, при перевесе — к нулю) в WW2 самолётов строили на
        // треть меньше. Истребители — по угрозе этому городу, палубы — по числу самолётов и этому же нажиму.
        // Защита и флот того, с кем мир, — долей strikePeacePercent: с полной долей бомбардировщик выигрывал выбор почти в
        // каждом городе вглубь суши и в мирное время — ~720 на партию standard3 против ~7 истребителей.
        long airNeed = forces.resistance(owner, weights.strikePeacePercent())
                + forces.navalThreat(owner, weights.strikePeacePercent());
        long airOwn = forces.strike(owner);
        long airMark = peaceMark(cities * freshBomb, airNeed);
        long airSum = airNeed + airOwn + airMark;
        long airFloor = (airNeed + airMark <= 0 ? 0 : airOwn * airNeed / (airNeed + airMark)) + airMark;
        int airPressure = airSum <= 0 ? weights.armyFloorPercent()
                : (int) ((100 * airNeed + weights.armyFloorPercent() * airFloor + airSum - 1) / airSum);
        // Истребитель — нажимом против угрозы с воздуха этому городу: (100·угроза + нижняя доля·м) /
        // (угроза + прикрытие + м), м — мирная мерка от прикрытия одного лучшего истребителя. Без угрозы — нижняя
        // доля, тающая с каждым истребителем над городом: прикрытие нужно и в мире, но немного; под угрозой — как
        // прежде. Прежде без угрозы нажим был нулём, и в вечном мире держава строила сотни бомбардировщиков и ни одного
        // истребителя.
        // Угроза — не только бомбардировщики врага в радиусе сейчас (airThreat), но и все бомбардировщики соседей, кто
        // дотянется до города со своих городов (airMenace; мирный — долей peaceThreatPercent): истребители нужны до
        // первого налёта. Только по airThreat истребители появлялись, когда война уже шла, — ~7 на партию standard3.
        long skyThreat = bestFighter > 0 ? Math.max(forces.airThreat(owner, tile),
                forces.airMenace(owner, tile, weights.peaceThreatPercent())) : 0;
        long skyCover = MilitaryPower.airCover(world, owner, tile) * weights.coverPercent() / 100;
        long skyMark = peaceMark((long) bestFighter * weights.coverPercent() / 100, skyThreat);
        int skyPressure = skyThreat + skyMark <= 0 ? 0
                : (int) ((100 * skyThreat + weights.armyFloorPercent() * skyMark) / (skyThreat + skyMark + skyCover));
        int planes = forces.planes(owner);
        int decks = forces.decks(owner);
        // Палубы нужны самолётам, которым есть куда лететь: нехватка палуб — на нажим удара. Прежде палубы шли по одному
        // числу самолётов, и без целей круг замыкался: самолёты просят авианосец, пустые палубы — крыло (ancient:
        // две трети выборов бомбардировщика и все авианосцы в вечном мире).
        int deckPressure = planes + decks <= 0 ? 0
                : (100 * planes + weights.armyFloorPercent() * decks) / (planes + decks) * airPressure / 100;
        // Пустые палубы своих авианосцев в этом порту: самолёт отсюда сядет на них сразу, а без него авианосец не выйдет.
        int emptyDecks = 0;
        for (int unit = world.firstUnitAt(tile); unit != World.NONE; unit = world.nextUnit(unit)) {
            emptyDecks += world.unitOwner(unit) == owner ? TransportRules.hangarSpace(world, unit) : 0;
        }

        // Нужный гарнизон, в сотых бойца: для обороны и для порядка — тех же бойцов хватает на оба дела.
        // Ни размер города, ни столица его не прибавляют: большому городу помогает прибавка защиты за размер.
        int wanted = 100 + weights.garrisonThreat() * localShort / 100;
        // Порядок: полиция до предела формы правления, усмирение, защита от перехода города (Garrison).
        wanted = Math.max(wanted, 100 * Garrison.wanted(world, city, MilitaryAi.Weights.DEFAULT.occupationGarrison()));
        int deficit = Math.max(0, wanted - 100 * defenders);

        // Поселенец и рабочий — по одному типу, самому дешёвому: сила им ни к чему. Бойцы меряются с
        // лучшим из тех, кого город может строить сейчас.
        int settler = World.NONE;
        int worker = World.NONE;
        int bestDefense = 0;
        int bestAttack = 0;
        for (int type = 0; type < world.unitTypes().size(); type++) {
            UnitDef def = world.unitTypes().get(type);
            if (!land(def) || CityRules.canBuild(world, city, type) != CityRules.Build.OK) {
                continue;
            }
            if (UnitRole.SETTLE.of(def) && def.tags().contains(UnitRules.TAG_FOUNDS_CITY)
                    && (settler == World.NONE || def.cost() < world.unitTypes().get(settler).cost())) {
                settler = type;
            }
            if (UnitRole.TERRAFORM.of(def)
                    && (worker == World.NONE || def.cost() < world.unitTypes().get(worker).cost())) {
                worker = type;
            }
            bestDefense = UnitRole.garrison(def) ? Math.max(bestDefense, def.defense()) : bestDefense;
            bestAttack = attacker(def) ? Math.max(bestAttack, def.attack()) : bestAttack;
        }
        // Поселенец нужен, когда есть куда селиться и город может отдать жителей, не пересохнув; начатого
        // поселенца город не бросает, пока тот выйдет (GrowthPlan.underway).
        boolean settle = settler != World.NONE && settlers < 1 + cities / 2
                && sites.anyNear(tile, weights.settleRadius())
                && (GrowthPlan.ready(world, city, settler) || GrowthPlan.underway(world, city, settler));
        // Рабочих — сколько нужно земле городов, меньше у молодой державы и при многих варварах; строит их
        // город, доросший до предела посёлка, чьи жители стоят на неулучшенных клетках, и тем охотнее, чем
        // меньше рабочих приходится на город ({@link WorkerNeed}).
        int wantedWorkers = sites.workersWanted();
        int workPercent = worker != World.NONE && defenders > 0 && workers < wantedWorkers
                ? WorkerNeed.priority(world, city, workers, WorkerNeed.Weights.DEFAULT) : 0;
        boolean work = workPercent > 0 && GrowthPlan.ready(world, city, worker);

        long[] terms = new long[Term.COUNT];
        // Юнит сверх бесплатных стоит золота каждый ход (GovernmentRules.unitSupport) — как содержание постройки.
        long unitUpkeep = (long) weights.gold() * GovernmentRules.nextUnitSupport(world, owner);
        Army army = army(world, owner);
        int best = World.NONE;
        boolean bestIsBuilding = false;
        long bestScore = 0;
        for (int type = 0; type < world.unitTypes().size(); type++) {
            UnitDef def = world.unitTypes().get(type);
            if (CityRules.canBuild(world, city, type) != CityRules.Build.OK) {
                continue;
            }
            Arrays.fill(terms, 0);
            if (!land(def)) {
                if (def.tags().contains(UnitRules.TAG_AIR)) {
                    if (AirRules.bomber(def) && bestBomb > 0) {
                        long might = MilitaryPower.bomb(def);
                        add(terms, Term.STRIKE, weights.bomber() * might * might * airPressure
                                / (100L * bestBomb * bestBomb), BuildFocus.AIR, civ, weights);
                        // Палубы в порту ждут крыло: очки насыщаются по числу мест, сильнейшему — полные.
                        add(terms, Term.CARRIER, (long) weights.wing() * emptyDecks * might
                                / ((emptyDecks + 1L) * bestBomb), BuildFocus.AIR, civ, weights);
                    }
                    if (AirRules.fighter(def) && bestFighter > 0) {
                        add(terms, Term.COVER, (long) weights.interceptor() * def.attack() * def.attack() * skyPressure
                                / (100L * bestFighter * bestFighter), BuildFocus.AIR, civ, weights);
                    }
                }
                if (TransportRules.isCarrier(def)) {
                    add(terms, Term.CARRIER, (long) weights.carrier() * deckPressure / 100, BuildFocus.NAVAL, civ,
                            weights);
                }
                int hurry = demand.urgent() ? weights.urgentPercent() : 100;
                if (colonists > 0 && Forces.transport(def)) {
                    add(terms, Term.TRANSPORT, (long) weights.transport() * Math.min(colonists, def.capacity()),
                            BuildFocus.NAVAL, civ, weights);
                }
                if (placesShort > 0 && Forces.transport(def)) {
                    add(terms, Term.TRANSPORT, (long) weights.transport() * Math.min(placesShort, def.capacity())
                            * hurry / 100, BuildFocus.NAVAL, civ, weights);
                }
                if (escortShort && Forces.warship(def) && bestNaval > 0) {
                    // Сильнейший корабль — полные очки, слабейший — меньше в отношение сил, а не в его квадрат, как у
                    // береговой охраны: охрана нужна, чтобы конвой вышел, и срок важнее силы. С квадратом порт, где
                    // ждали войска, брался за линкор на 18 ходов вместо эсминца на 3 (Апарри, «WWII in the Pacific»).
                    int might = MilitaryPower.naval(def);
                    add(terms, Term.NAVY, (long) weights.navy() * might * hurry / 100 / bestNaval,
                            BuildFocus.NAVAL, civ, weights);
                } else if (escortShort && Forces.selfEscorting(def)) {
                    add(terms, Term.NAVY, (long) weights.navy() * hurry / 200, BuildFocus.NAVAL, civ, weights);
                }
                if (Forces.warship(def) && bestNaval > 0) {
                    // Сильнейший — полные очки, слабейший — меньше в квадрат отношения сил, как у бойцов.
                    int might = MilitaryPower.naval(def);
                    long square = (long) might * might;
                    long strongest = (long) bestNaval * bestNaval;
                    if (patrolShort) {
                        add(terms, Term.NAVY, weights.patrol() * square / strongest, BuildFocus.NAVAL, civ, weights);
                    }
                    // Во флот — в отношение сил, а не в его квадрат: эсминец вдвое дешевле линкора и нужен не меньше.
                    add(terms, Term.FLEET, (long) weights.fleet() * might * seaPressure / (100L * bestNaval),
                            BuildFocus.NAVAL, civ, weights);
                }
            } else if (UnitRole.garrison(def)) {
                if (defenders == 0) {
                    // Без пристрастия: «build never» не мешает защитить пустой город.
                    terms[Term.EMPTY.ordinal()] = weights.empty();
                } else if (defenders == 1 && (settle || waiting)) {
                    // Из незащищённого города поселенец не выходит: нужны страж городу и провожатый ему.
                    add(terms, Term.ESCORT, weights.escort(), BuildFocus.SETTLERS, civ, weights);
                }
                add(terms, Term.DEFENSE, (long) weights.defense() * def.defense() * def.defense() * deficit
                        / (100L * bestDefense * bestDefense), BuildFocus.DEFENSE, civ, weights);
            }
            if (attacker(def) && campaignShort > 0) {
                int amphibious = demand.overseas() && def.tags().contains(UnitRules.TAG_AMPHIBIOUS)
                        ? weights.amphibiousPercent() : 100;
                add(terms, Term.CAMPAIGN, (long) weights.campaign() * campaignShort * def.attack() * def.attack()
                        * (def.moves() + 1) * amphibious / (200L * bestAttack * bestAttack), BuildFocus.OFFENSE, civ,
                        weights);
            }
            if (attacker(def)) {
                add(terms, Term.OFFENSE, (long) weights.offense() * def.attack() * def.attack() * (def.moves() + 1)
                        * pressure / (200L * bestAttack * bestAttack), BuildFocus.OFFENSE, civ, weights);
            }
            if (type == settler && settle && defenders > 1) {
                add(terms, Term.SETTLE, weights.settle(), BuildFocus.SETTLERS, civ, weights);
            }
            if (type == worker && work) {
                add(terms, Term.WORK, (long) weights.worker() * workPercent / 100, BuildFocus.WORKERS, civ, weights);
            }
            if (army != Army.FREE && !UnitRole.SETTLE.of(def) && !UnitRole.TERRAFORM.of(def)) {
                army.restrain(terms, deficit > 0);
            }
            terms[Term.UPKEEP.ordinal()] -= unitUpkeep;
            int turns = CityRules.turnsToBuild(def.cost(), stock, shields);
            long score = score(terms, turns, weights);
            if (trace != null) {
                trace.option(false, type, turns, terms, score);
            }
            // При равной оценке — кто дешевле: лишние щиты достанутся следующей стройке.
            if (score > bestScore || score == bestScore && score > 0
                    && def.cost() < world.unitTypes().get(best).cost()) {
                bestScore = score;
                best = type;
            }
        }
        // Чудо, за которое город взялся бы, не будь у игрока городов побогаче: на случай, когда больше нечего.
        int spare = World.NONE;
        long spareScore = 0;
        int governor = world.cityGovernor(city);
        for (int building = 0; building < world.buildings().size(); building++) {
            if (BuildingRules.canConstruct(world, city, building) != BuildingRules.Construct.OK) {
                continue;
            }
            BuildingDef def = world.buildings().get(building);
            // Наместнику могли запретить чудеса.
            if (def.kind() == BuildingDef.Kind.WONDER && (governor & CityGovernor.NO_WONDERS) != 0
                    || def.kind() == BuildingDef.Kind.SMALL_WONDER && (governor & CityGovernor.NO_SMALL_WONDERS) != 0) {
                continue;
            }
            int turns = CityRules.turnsToBuild(BuildingRules.cost(world, city, building), stock, shields);
            Arrays.fill(terms, 0);
            buildingTerms(world, city, building, turns, localShort, attackShort, weights, terms);
            long score = score(terms, turns, weights);
            // Строить чудеса стоит там, где щитов больше всего.
            if (def.kind() != BuildingDef.Kind.IMPROVEMENT && richer >= weights.wonderCities()) {
                if (score > spareScore) {
                    spareScore = score;
                    spare = building;
                }
                continue;
            }
            if (trace != null) {
                trace.option(true, building, turns, terms, score);
            }
            if (score > bestScore) {
                bestScore = score;
                best = building;
                bestIsBuilding = true;
            }
        }
        if (best == World.NONE && spare != World.NONE) {
            return new Choice(World.NONE, spare);
        }
        if (best == World.NONE) {
            // Ни в чём нет нужды: щиты — в казну, если в правилах есть «богатство»; иначе то же, что выбрали бы
            // правила (а они строят защитника — без «богатства» праздный город копит войска).
            for (int building = 0; building < world.buildings().size(); building++) {
                if (BuildingRules.shieldsPerGold(world, building) > 0
                        && BuildingRules.canConstruct(world, city, building) == BuildingRules.Construct.OK) {
                    return new Choice(World.NONE, building);
                }
            }
            int fallback = CityRules.defaultProduction(world, city);
            return fallback == World.NONE ? Choice.NOTHING : new Choice(fallback, World.NONE);
        }
        return bestIsBuilding ? new Choice(World.NONE, best) : new Choice(best, World.NONE);
    }

    /**
     * Что в мирное время армии не положено (решение пользователя от 2026-11-14: в стресс-серии ИИ платил за тысячу
     * юнитов наукой — доля науки падала до нуля). Пустому городу боец, провожатый поселенцу и защита городу, которому
     * не хватает гарнизона (угроза рядом), нужны всегда.
     */
    enum Army {
        /** Война или нет причины сдерживать: армия спорит со всем на общих основаниях. */
        FREE {
            @Override
            void restrain(long[] terms, boolean garrisonShort) {
            }
        },
        /**
         * Мир, гарнизонов хватает всем городам, а науке есть куда расти (срок технологии длиннее наименьшего, и доля
         * науки не упёрлась в сто процентов с развлечениями): стоящая армия — нападающие, лишняя оборона, флот,
         * авиация — не в счёт; нужды замысла (бойцы, транспорты, охрана) остаются: иначе ИИ не готовился бы к войне.
         * Строится что-либо кроме армии, а нечего — «богатство» или защитник, как без нужд.
         */
        STANDING {
            @Override
            void restrain(long[] terms, boolean garrisonShort) {
                for (Term term : new Term[] {Term.OFFENSE, Term.DEFENSE, Term.FLEET, Term.STRIKE, Term.COVER,
                        Term.CARRIER}) {
                    if (term != Term.DEFENSE || !garrisonShort) {
                        terms[term.ordinal()] = 0;
                    }
                }
            }
        },
        /** Мир, а новый юнит сверх бесплатных увёл бы доход в минус: армия — только пустому городу и провожатым. */
        UNPAID {
            @Override
            void restrain(long[] terms, boolean garrisonShort) {
                for (Term term : Term.values()) {
                    if (term != Term.EMPTY && term != Term.ESCORT && term != Term.UPKEEP
                            && (term != Term.DEFENSE || !garrisonShort)) {
                        terms[term.ordinal()] = 0;
                    }
                }
            }
        };

        /**
         * Снимает слагаемые, которых армии не положено.
         *
         * @param garrisonShort городу не хватает гарнизона (угроза рядом, порядок): защита ему остаётся
         */
        abstract void restrain(long[] terms, boolean garrisonShort);
    }

    /** Сдерживать ли армию игрока сейчас ({@link Army}). */
    static Army army(World world, int player) {
        for (int other = 0; other < world.playerCount(); other++) {
            if (other != player && world.playerAlive(other) && world.atWar(player, other)) {
                return Army.FREE;
            }
        }
        int upkeep = GovernmentRules.nextUnitSupport(world, player);
        if (upkeep > 0 && ResearchRules.income(world, player) < upkeep) {
            return Army.UNPAID;
        }
        int tech = world.playerResearch(player);
        boolean slow = tech != World.NONE && (long) ResearchRules.science(world, player)
                * world.rules().minResearchTurns() < ResearchRules.cost(world, tech);
        boolean room = world.playerScienceRate(player) + world.playerLuxuryRate(player) < 100;
        return slow && room && garrisoned(world, player) ? Army.STANDING : Army.FREE;
    }

    /** Хватает ли каждому городу игрока бойцов в нём ({@link Garrison#wanted}). */
    private static boolean garrisoned(World world, int player) {
        int cap = MilitaryAi.Weights.DEFAULT.occupationGarrison();
        for (int city = 0; city < world.cityCount(); city++) {
            if (world.cityOwner(city) != player) {
                continue;
            }
            int soldiers = 0;
            for (int unit = world.firstUnitAt(world.cityTile(city)); unit != World.NONE; unit = world.nextUnit(unit)) {
                soldiers += world.unitOwner(unit) == player && Garrison.soldier(world, unit) ? 1 : 0;
            }
            if (soldiers < Garrison.wanted(world, city, cap)) {
                return false;
            }
        }
        return true;
    }

    /**
     * Мирная мерка: {@code мерка² / (мерка + нужда)} — без нужды вся мерка, при нужде много больше мерки — к нулю.
     * Так нижняя доля нажима тает с числом своих юнитов только в мире, а на войне нажим тот же, что без мерки.
     */
    static long peaceMark(long mark, long need) {
        return mark + need <= 0 ? 0 : mark * mark / (mark + need);
    }

    /** Сколько процентов нужного не хватает. */
    private static int shortage(long have, long need) {
        return need <= 0 || have >= need ? 0 : (int) (100 - have * 100 / need);
    }

    /** Сумма слагаемых, делённая на срок с терпением; ноль — не строить. */
    private static long score(long[] terms, int turns, Weights weights) {
        long value = 0;
        for (long term : terms) {
            value += term;
        }
        return value <= 0 || turns < 0 ? 0 : value * SCORE_SCALE / (turns + weights.patience());
    }

    /** Прибавляет слагаемое, умножив его на пристрастие цивилизации к этому роду. */
    private static void add(long[] terms, Term term, long value, BuildFocus focus, CivDef civ, Weights weights) {
        int percent = civ == null ? 100 : civ.buildOften().contains(focus) ? weights.oftenPercent()
                : civ.buildNever().contains(focus) ? weights.neverPercent() : 100;
        terms[term.ordinal()] += value * percent / 100;
    }

    private static boolean land(UnitDef def) {
        return !def.tags().contains(UnitRules.TAG_SEA) && !def.tags().contains(UnitRules.TAG_AIR);
    }

    /** Сухопутный ли это тип, который ИИ держит для нападения. */
    private static boolean attacker(UnitDef def) {
        return def.attack() > 0 && land(def) && UnitRole.OFFENSE.of(def);
    }

    /**
     * Что постройка даёт городу, по слагаемым.
     *
     * @param turns через сколько ходов город её достроит; меньше нуля — никогда
     */
    static void buildingTerms(World world, int city, int building, int turns, int defenseShort, int attackShort,
                              Weights weights, long[] terms) {
        BuildingDef def = world.buildings().get(building);
        if (def.tags().contains(BuildingDef.TAG_CAPITAL)) {
            return;
        }
        CivDef civ = world.playerCiv(world.cityOwner(city));
        GameRules rules = world.rules();
        int population = world.cityPopulation(city);
        int limit = BuildingRules.maxPopulation(world, city);
        if (def.culture() > 0) {
            boolean cramped = CityRules.borderLevel(world, city) == 0
                    && BuildingRules.cultureGain(world, city) == 0;
            add(terms, Term.CULTURE, (long) weights.culture() * def.culture()
                    * (cramped ? weights.crampedPercent() : 100) / 100, BuildFocus.CULTURE, civ, weights);
        }
        // Кого довольные лица успокоят: недовольных и тех, кого ради порядка сняли с клеток.
        long mood = MoodRules.mood(world, city);
        int troubled = rules.mood().active() ? MoodRules.unhappy(mood) + MoodRules.entertainers(mood) : 0;
        if (def.happy() > 0) {
            int calmed = Math.min(troubled, MoodRules.buildingFaces(world, city, building));
            add(terms, Term.CALM, calmed == 0 ? weights.calmSpare() : (long) weights.calm() * calmed,
                    BuildFocus.HAPPINESS, civ, weights);
        }
        if (def.tags().contains(BuildingDef.TAG_SIZE_CITY) && limit == rules.townMaxSize()
                || def.tags().contains(BuildingDef.TAG_SIZE_METROPOLIS) && limit == rules.cityMaxSize()) {
            // Постройка идеально готова в тот ход, когда город упирается в предел; чем дольше до него
            // после конца стройки, тем меньше в ней нужды.
            int reach = turnsToLimit(world, city, limit);
            if (reach >= 0 && turns >= 0) {
                add(terms, Term.GROWTH, weights.growth() / (1 + Math.max(0, reach - turns)), BuildFocus.GROWTH,
                        civ, weights);
            }
        }
        if (world.rules().victory().has(VictoryParams.Mode.SPACE_RACE)) {
            int owner = world.cityOwner(city);
            if (world.buildingFlat(building, Stat.SPACESHIP) > 0) {
                add(terms, Term.SPACE, weights.space(), BuildFocus.SCIENCE, civ, weights);
            } else if (def.tags().contains(BuildingDef.TAG_SPACE_PROGRAM) && !BuildingRules.spaceProgram(world, owner)) {
                add(terms, Term.SPACE, weights.space(), BuildFocus.SCIENCE, civ, weights);
            }
        }
        if (def.tags().contains(BuildingDef.TAG_VETERAN_LAND)) {
            add(terms, Term.VETERANS, (long) weights.veterans() * Math.max(defenseShort, attackShort) / 100,
                    BuildFocus.OFFENSE, civ, weights);
        }
        int prices = YieldWeights.of(world, city);
        int[] area = null;
        int count = 0;
        for (Modifier modifier : def.modifiers()) {
            switch (modifier.stat()) {
                case SHIELDS -> add(terms, Term.YIELD, (long) weights.yield() * YieldWeights.shields(prices)
                        * CityRules.cityShields(world, city) * modifier.percent() / 100, BuildFocus.PRODUCTION,
                        civ, weights);
                case SCIENCE -> add(terms, Term.YIELD, (long) weights.yield() * YieldWeights.commerce(prices)
                        * CityRules.cityScience(world, city) * modifier.percent() / 100, BuildFocus.SCIENCE,
                        civ, weights);
                case TAXES -> add(terms, Term.YIELD, (long) weights.yield() * YieldWeights.commerce(prices)
                        * CityRules.cityTaxes(world, city) * modifier.percent() / 100, BuildFocus.WEALTH,
                        civ, weights);
                case LUXURY -> add(terms, Term.YIELD, troubled == 0 ? 0 : (long) weights.yield()
                        * YieldWeights.commerce(prices) * CityRules.cityLuxury(world, city) * modifier.percent()
                        / 100, BuildFocus.HAPPINESS, civ, weights);
                case FOOD_KEPT -> add(terms, Term.GROWTH, population >= limit ? 0 : weights.granary(),
                        BuildFocus.GROWTH, civ, weights);
                case CORRUPTION -> {
                    // Суд снимает часть потерь города: выгода — сколько торговли и щитов он вернёт.
                    int reduction = Math.max(0, -modifier.percent()) * 100;
                    int commerceBp = CorruptionRules.bp(world, city);
                    int wasteBp = CorruptionRules.wasteBp(world, city);
                    // В сотых долях, чтобы малые города не округляли выгоду до нуля.
                    long commerce = commerceBp <= 0 ? 0 : (long) CityRules.commerceLost(world, city) * 100
                            * Math.min(reduction, commerceBp) / commerceBp;
                    long shields = wasteBp <= 0 ? 0 : (long) CityRules.shieldsLost(world, city) * 100
                            * Math.min(reduction, wasteBp) / wasteBp;
                    add(terms, Term.CORRUPTION, (long) weights.yield() * YieldWeights.commerce(prices) * commerce / 100,
                            BuildFocus.WEALTH, civ, weights);
                    add(terms, Term.CORRUPTION, (long) weights.yield() * YieldWeights.shields(prices) * shields / 100,
                            BuildFocus.PRODUCTION, civ, weights);
                }
                case DEFENSE -> add(terms, Term.WALLS, (long) weights.walls() * defenseShort / 100,
                        BuildFocus.DEFENSE, civ, weights);
                case TILE_FOOD, TILE_SHIELDS, TILE_COMMERCE -> {
                    if (area == null) {
                        area = new int[CityRules.MAX_WORK_AREA];
                        count = CityRules.workArea(world, world.cityTile(city), area);
                    }
                    int tiles = 0;
                    for (int i = 0; i < count; i++) {
                        tiles += world.tileOwner(area[i]) == world.cityOwner(city) && area[i] != world.cityTile(city)
                                && modifier.vs().matches(world.map().terrainAt(area[i]).tags()) ? 1 : 0;
                    }
                    // Прибавку дают только клетки, на которых кто-то работает.
                    tiles = Math.min(tiles, population);
                    boolean food = modifier.stat() == Stat.TILE_FOOD;
                    boolean shields = modifier.stat() == Stat.TILE_SHIELDS;
                    int price = food ? YieldWeights.food(prices) : shields ? YieldWeights.shields(prices)
                            : YieldWeights.commerce(prices);
                    add(terms, Term.YIELD, (long) weights.yield() * price * tiles * modifier.flat(),
                            food ? BuildFocus.GROWTH : shields ? BuildFocus.PRODUCTION : BuildFocus.TRADE,
                            civ, weights);
                }
                default -> {
                }
            }
        }
        if (def.tags().contains(BuildingDef.TAG_SECOND_PALACE)) {
            // Второй центр: всем городам державы ближе до дворца — меньше теряют.
            CorruptionRules.Saving saving = CorruptionRules.centerSaving(world, city);
            add(terms, Term.CORRUPTION, (long) weights.yield() * YieldWeights.commerce(prices) * saving.commerce() / 100,
                    BuildFocus.WEALTH, civ, weights);
            add(terms, Term.CORRUPTION, (long) weights.yield() * YieldWeights.shields(prices) * saving.shields() / 100,
                    BuildFocus.PRODUCTION, civ, weights);
        }
        terms[Term.UPKEEP.ordinal()] -= (long) weights.gold() * def.maintenance();
    }

    /**
     * Через сколько ходов город дорастёт до предела размера при нынешнем излишке еды.
     *
     * @return ноль — уже упёрся; меньше нуля — не дорастёт: еды сверх прокорма нет
     */
    private static int turnsToLimit(World world, int city, int limit) {
        int left = limit - world.cityPopulation(city);
        if (left <= 0) {
            return 0;
        }
        int surplus = CityRules.cityFoodSurplus(world, city);
        if (surplus <= 0) {
            return -1;
        }
        int box = CityRules.growthFood(world, city);
        long food = Math.max(0, box - world.cityFoodStock(city)) + (long) (left - 1) * box;
        return (int) ((food + surplus - 1) / surplus);
    }
}

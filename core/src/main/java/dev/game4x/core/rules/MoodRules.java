package dev.game4x.core.rules;

import dev.game4x.core.data.BuildingDef;
import dev.game4x.core.data.MoodParams;
import dev.game4x.core.data.UnitDef;
import dev.game4x.core.world.World;

/**
 * Настроение жителей города, как в Civ3. Житель счастлив, доволен или недоволен; житель, не занятый
 * на клетке, — развлекатель, настроения у него нет. Сколько-то жителей рождаются довольными
 * ({@link MoodParams#contentCitizens}), остальные — недовольными («слишком тесно»); ещё по одному
 * довольному делает недовольным каждый житель, отданный принудительному труду, пока город его помнит
 * ({@link #resentful}). Дальше работают «лица»:
 *
 * <ul>
 *   <li>довольное лицо делает одного недовольного довольным; их дают постройки и чудеса
 *       ({@link #buildingFaces}) и войска в городе ({@link #policeFaces}); лишние пропадают;</li>
 *   <li>счастливое лицо делает одного довольного счастливым; их дают виды роскоши, дошедшие до
 *       города по торговой сети ({@link #luxuryFaces}, {@link TradeRules}), и торговля, отданная на развлечения, вместе с развлекателями
 *       ({@link CityRules#cityLuxury}). Когда довольных не осталось, лишние счастливые лица
 *       работают вполсилы: два лица делают недовольного довольным.</li>
 * </ul>
 *
 * <p>Город, где недовольных больше, чем счастливых, охвачен беспорядками ({@link #disorder}): не даёт
 * ни щитов, ни торговли и не копит еду. Всё здесь — чистые функции от состояния мира: настроение
 * нигде не хранится и меняется в тот же миг, когда меняется его причина.
 */
public final class MoodRules {

    private MoodRules() {
    }

    /**
     * Настроение жителей города одним числом; части достаются через {@link #happy}, {@link #content},
     * {@link #unhappy} и {@link #entertainers}, вместе они — все жители города, кроме сопротивляющихся
     * ({@link World#cityResisters}). Довольный от рождения недоволен, пока город помнит принудительный труд
     * ({@link #resentful}) или пока владелец воюет с его родиной ({@link OccupationRules#aggrieved}).
     */
    public static long mood(World world, int city) {
        MoodParams params = world.rules().mood();
        // Сопротивляющиеся в настроении не участвуют: они не работают, и лица на них не действуют.
        int citizens = CityRules.citizens(world, city);
        int entertainers = Math.max(0, citizens - CityRules.workingCitizens(world, city));
        int workers = citizens - entertainers;
        if (!params.active()) {
            return pack(0, workers, 0, entertainers);
        }
        int content = Math.min(workers, params.contentCitizens());
        int unhappy = workers - content;
        int resentful = Math.min(content, resentful(world, city));
        content -= resentful;
        unhappy += resentful;
        int aggrieved = Math.min(content, OccupationRules.aggrieved(world, city));
        content -= aggrieved;
        unhappy += aggrieved;
        int calmed = Math.min(unhappy, buildingFaces(world, city) + policeFaces(world, city));
        unhappy -= calmed;
        content += calmed;
        int happy = 0;
        int faces = luxuryFaces(world, city) + CityRules.cityLuxury(world, city);
        while (faces > 0) {
            if (content > 0) {
                content--;
                happy++;
                faces--;
            } else if (unhappy > 0 && faces >= 2) {
                unhappy--;
                content++;
                faces -= 2;
            } else {
                break;
            }
        }
        return pack(happy, content, unhappy, entertainers);
    }

    private static long pack(int happy, int content, int unhappy, int entertainers) {
        return happy | (long) content << 16 | (long) unhappy << 32 | (long) entertainers << 48;
    }

    public static int happy(long mood) {
        return (int) (mood & 0xFFFF);
    }

    public static int content(long mood) {
        return (int) (mood >>> 16 & 0xFFFF);
    }

    public static int unhappy(long mood) {
        return (int) (mood >>> 32 & 0xFFFF);
    }

    /** Жители, не занятые на клетках. */
    public static int entertainers(long mood) {
        return (int) (mood >>> 48);
    }

    /**
     * Скольких жителей город не может простить: по одному на каждые начатые
     * {@link MoodParams#resentmentTurns} ходов памяти о принудительном труде.
     */
    public static int resentful(World world, int city) {
        int turns = world.rules().mood().resentmentTurns();
        return turns <= 0 ? 0 : (world.cityResentment(city) + turns - 1) / turns;
    }

    /**
     * Отчего в городе недовольны, до всяких лиц: сколько жителей недовольны теснотой (младшие 16 бит)
     * и сколько — принудительным трудом (следующие 16). Доли причин клиент считает сам.
     */
    public static int causes(World world, int city) {
        MoodParams params = world.rules().mood();
        if (!params.active()) {
            return 0;
        }
        int workers = Math.min(CityRules.citizens(world, city), CityRules.workingCitizens(world, city));
        int content = Math.min(workers, params.contentCitizens());
        return workers - content | Math.min(content, resentful(world, city)) << 16;
    }

    /** Беспорядки: недовольных в городе больше, чем счастливых. */
    public static boolean disorder(World world, int city) {
        if (!world.rules().mood().active()) {
            return false;
        }
        long mood = mood(world, city);
        return unhappy(mood) > happy(mood);
    }

    /**
     * Празднует ли город сейчас: состояние, зафиксированное в конце прошлого хода ({@link #updateCelebration}). По нему
     * считаются эффекты праздника — прибавки клеткам формы правления, меньшие потери от waste, шанс переворота города.
     * Само условие ({@link #celebrating}) зависит от развлечений, а те — от торговли, которую праздник прибавляет, поэтому
     * считать эффекты по условию напрямую нельзя: цикл. Так же и в Civ3 — праздник наступает со сменой хода.
     */
    public static boolean celebration(World world, int city) {
        return world.cityCelebrating(city);
    }

    /** Фиксирует праздник города по его настроению к концу хода; зовёт {@code CityRules.endTurn}. */
    public static void updateCelebration(World world, int city) {
        world.setCityCelebrating(city, celebrating(world, city));
    }

    /**
     * Выполняется ли условие праздника («We Love the King Day»): город достаточно велик, не голодает, недовольных нет,
     * а счастливых больше, чем довольных. Эффекты праздника ({@link #celebration}) идут по зафиксированному состоянию.
     */
    public static boolean celebrating(World world, int city) {
        MoodParams params = world.rules().mood();
        if (!params.active() || params.celebrationSize() == 0
                || world.cityPopulation(city) < params.celebrationSize()) {
            return false;
        }
        long mood = mood(world, city);
        return unhappy(mood) == 0 && happy(mood) > content(mood) && CityRules.cityFoodSurplus(world, city) >= 0;
    }

    /**
     * Сколько довольных лиц дают городу постройки: его собственные и чудеса владельца, стоящие в
     * других его городах.
     */
    public static int buildingFaces(World world, int city) {
        int owner = world.cityOwner(city);
        int sum = 0;
        for (int building = 0; building < world.buildings().size(); building++) {
            sum += world.buildings().get(building).happy() > 0 && BuildingRules.acts(world, city, building)
                    ? faces(world, owner, building) : 0;
        }
        for (int building : world.contentEmpireBuildings()) {
            sum += BuildingRules.acts(world, city, building) ? 0 : empireFaces(world, city, building);
        }
        return sum;
    }

    /**
     * Сколько довольных лиц постройка даёт или дала бы этому городу, стой она в нём: с прибавками
     * чудес владельца (Оракул удваивает храмы).
     */
    public static int buildingFaces(World world, int city, int building) {
        return faces(world, world.cityOwner(city), building);
    }

    private static int faces(World world, int owner, int building) {
        int happy = world.buildings().get(building).happy();
        int[] boosters = world.buildingContentBoosters(building);
        if (happy <= 0 || boosters.length == 0) {
            return Math.max(0, happy);
        }
        int percent = 100;
        for (int i = 0; i < boosters.length; i += 2) {
            percent += cityWith(world, owner, boosters[i]) != World.NONE ? boosters[i + 1] : 0;
        }
        return happy * percent / 100;
    }

    /** Лица, которые городу даёт постройка, стоящая в другом городе его владельца. */
    private static int empireFaces(World world, int city, int building) {
        int home = cityWith(world, world.cityOwner(city), building);
        if (home == World.NONE) {
            return 0;
        }
        boolean reaches = !world.buildings().get(building).tags().contains(BuildingDef.TAG_CONTINENTAL)
                || world.continentOf(world.cityTile(home)) == world.continentOf(world.cityTile(city));
        return reaches ? world.buildingContentEmpire(building) : 0;
    }

    /** Город игрока с такой действующей постройкой (чудо — не устаревшее) или {@link World#NONE}. */
    private static int cityWith(World world, int owner, int building) {
        return BuildingRules.cityWith(world, owner, building);
    }

    /**
     * Сколько довольных лиц дают войска в городе («военная полиция»): по лицу на сухопутного юнита
     * владельца, умеющего нападать, но не больше предела его формы правления.
     */
    public static int policeFaces(World world, int city) {
        int owner = world.cityOwner(city);
        int limit = GovernmentRules.militaryPolice(world, owner);
        int count = 0;
        for (int unit = world.firstUnitAt(world.cityTile(city)); unit != World.NONE && count < limit;
                unit = world.nextUnit(unit)) {
            UnitDef def = world.unitDef(unit);
            count += world.unitOwner(unit) == owner && def.attack() > 0 && !def.tags().contains(UnitRules.TAG_SEA)
                    && !def.tags().contains(UnitRules.TAG_AIR) ? 1 : 0;
        }
        return count;
    }

    /**
     * Сколько счастливых лиц дают городу виды роскоши, дошедшие до него по торговой сети: по лицу на
     * вид, а в городе с рынком ({@link BuildingDef#TAG_LUXURY_TRADE}) каждая следующая пара видов даёт
     * на лицо больше — 1, 2, 4, 6, 9, 12, 16, 20.
     */
    public static int luxuryFaces(World world, int city) {
        int kinds = TradeRules.luxuries(world, city);
        if (kinds == 0 || !BuildingRules.hasTag(world, city, BuildingDef.TAG_LUXURY_TRADE)) {
            return kinds;
        }
        int pairs = kinds / 2;
        return pairs * (pairs + 1) + (kinds % 2 == 0 ? 0 : pairs + 1);
    }
}

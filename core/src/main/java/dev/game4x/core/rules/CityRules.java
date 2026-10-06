package dev.game4x.core.rules;

import dev.game4x.core.data.CivDef;
import dev.game4x.core.data.GameRules;
import dev.game4x.core.data.Job;
import dev.game4x.core.data.ResourceDef;
import dev.game4x.core.data.TerrainDef;
import dev.game4x.core.data.UnitDef;
import dev.game4x.core.grid.GridTopology;
import dev.game4x.core.world.World;
import dev.game4x.core.world.WorldMap;

/**
 * Правила городов: где можно основать город, какую территорию он получает, какие клетки
 * обрабатывает и сколько они дают. За основу взяты правила Civ3.
 *
 * <p>Проверки ({@code can...}) и расчёты — чистые функции от состояния мира. Мир меняют только
 * {@link #found}, {@link #place}, {@link #assignWorkers}, {@link #toggleWorker}, {@link #setProduction}
 * и {@link #endTurn}; вызывать их можно лишь последовательно.
 */
public final class CityRules {

    /** Почему нельзя основать город; {@link #OK} — можно. */
    public enum FoundCity {
        OK,
        /** Такого игрока нет. */
        UNKNOWN_PLAYER,
        /** Клетка — вода. */
        WATER,
        /** Рельеф не позволяет: горы, вулкан. */
        TERRAIN,
        /** На клетке уже стоит город. */
        OCCUPIED,
        /** Слишком близко к другому городу. */
        TOO_CLOSE,
        /** Клетка в территории другого игрока. */
        FOREIGN_TERRITORY
    }

    /** Почему город не может строить юнита такого типа; {@link #OK} — может. */
    public enum Build {
        OK,
        /** Такого города нет. */
        NO_CITY,
        /** Такого типа юнита нет. */
        UNKNOWN_TYPE,
        /** Этот тип в городах не строят: нет метки {@link UnitRules#TAG_BUILDABLE} или цены. */
        NOT_BUILDABLE,
        /** Корабль строят только в городе у воды. */
        NEEDS_COAST,
        /** Владелец города не знает нужной технологии. */
        NO_TECH,
        /** Юнит другой цивилизации. */
        OTHER_CIV,
        /** Юнит устарел: город уже может строить то, во что он улучшается. */
        OBSOLETE
    }

    /** Больше клеток в рабочей округе города не бывает: квадрат 5×5. */
    public static final int MAX_WORK_AREA = 25;

    /** Вес еды, щитов и торговли, когда город сам выбирает, какие клетки обрабатывать. */
    private static final int FOOD_WEIGHT = 4;
    private static final int SHIELDS_WEIGHT = 2;
    private static final int COMMERCE_WEIGHT = 1;

    private CityRules() {
    }

    // ---- Основание

    /** Можно ли игроку основать город на клетке. */
    public static FoundCity canFound(World world, int player, int tile) {
        WorldMap map = world.map();
        GridTopology grid = map.grid();
        if (player < 0 || player >= world.playerCount()) {
            return FoundCity.UNKNOWN_PLAYER;
        }
        if (map.isWater(tile)) {
            return FoundCity.WATER;
        }
        if (!map.allowsCity(tile)) {
            return FoundCity.TERRAIN;
        }
        if (world.cityAt(tile) != World.NONE) {
            return FoundCity.OCCUPIED;
        }
        int minDistance = world.rules().minCityDistance();
        for (int city = 0; city < world.cityCount(); city++) {
            if (grid.distance(tile, world.cityTile(city)) < minDistance) {
                return FoundCity.TOO_CLOSE;
            }
        }
        int owner = world.tileOwner(tile);
        if (owner != World.NONE && owner != player) {
            return FoundCity.FOREIGN_TERRITORY;
        }
        return FoundCity.OK;
    }

    /**
     * Основывает город, если это разрешено правилами: первый город игрока становится столицей,
     * город получает территорию вокруг и сразу ставит жителя на лучшую клетку.
     *
     * @param name имя города; {@code null} — следующее из списка цивилизации игрока, см. {@link #nextCityName}
     * @return номер нового города или {@link World#NONE}, если основать нельзя (почему — {@link #canFound})
     */
    public static int found(World world, int player, int tile, String name) {
        if (canFound(world, player, tile) != FoundCity.OK) {
            return World.NONE;
        }
        String given = name == null ? nextCityName(world, player) : name;
        world.countCityFounded(player);
        return place(world, player, tile, 1, given, world.cityCountOf(player) == 0);
    }

    /**
     * Имя для следующего города игрока: по порядку из списка его цивилизации; когда список
     * кончился, имена идут по второму кругу с номером. У игрока без цивилизации — «City N».
     */
    public static String nextCityName(World world, int player) {
        CivDef civ = world.playerCiv(player);
        int founded = world.playerCitiesFounded(player);
        if (civ == null || civ.cityNames().isEmpty()) {
            return "City " + (founded + 1);
        }
        int count = civ.cityNames().size();
        String name = civ.cityNames().get(founded % count);
        return founded < count ? name : name + " " + (founded / count + 1);
    }

    /**
     * Ставит город без проверки правил основания — для готовых сценариев, где города уже
     * расставлены автором. Территорию и рабочие клетки город получает как обычно.
     */
    public static int place(World world, int player, int tile, int population, String name, boolean capital) {
        GridTopology grid = world.map().grid();
        int city = world.addCity(tile, player, population, name, capital);
        int[] around = new int[side(world.rules().borderRadius())];
        int count = grid.area(tile, world.rules().borderRadius(), around);
        for (int i = 0; i < count; i++) {
            // Чужую территорию новый город не отбирает; свою клетку получает всегда.
            if (world.tileBorderCity(around[i]) == World.NONE || around[i] == tile) {
                world.claimTile(around[i], city);
            }
        }
        assignWorkers(world, city);
        world.setCityBuild(city, defaultProduction(world, city));
        return city;
    }

    private static int side(int radius) {
        return (2 * radius + 1) * (2 * radius + 1);
    }

    // ---- Рабочая округа

    /**
     * Клетки рабочей округи города, включая его собственную: все в пределах рабочего радиуса, кроме
     * дальних угловых («толстый крест», 21 клетка при радиусе 2).
     *
     * @param out место под {@link #MAX_WORK_AREA} номеров клеток
     * @return сколько клеток записано; порядок стабильный
     */
    public static int workArea(World world, int center, int[] out) {
        GridTopology grid = world.map().grid();
        int radius = world.rules().workRadius();
        int count = grid.area(center, radius, out);
        if (radius < 2) {
            return count;
        }
        // Дальний угол — два шага подряд в одну сторону «через угол клетки».
        int[] neighbors = grid.neighborTable();
        int directions = grid.directions();
        for (int d = 0; d < directions; d++) {
            if (!grid.touchesAtCorner(d)) {
                continue;
            }
            int near = neighbors[center * directions + d];
            int far = near == GridTopology.NO_TILE ? GridTopology.NO_TILE : neighbors[near * directions + d];
            for (int i = 0; i < count && far != GridTopology.NO_TILE; i++) {
                if (out[i] == far) {
                    System.arraycopy(out, i + 1, out, i, count - i - 1);
                    count--;
                    break;
                }
            }
        }
        return count;
    }

    /** Может ли город обрабатывать клетку: она в его рабочей округе и в территории его владельца, без города. */
    private static boolean canWork(World world, int city, int tile) {
        return world.tileOwner(tile) == world.cityOwner(city)
                && world.cityAt(tile) == World.NONE
                && (world.tileWorker(tile) == World.NONE || world.tileWorker(tile) == city);
    }

    /**
     * Город сам расставляет жителей по клеткам: каждый берёт лучшую из свободных, еда важнее щитов,
     * щиты важнее торговли. Кому клетки не хватило, тот ничего не обрабатывает.
     */
    public static void assignWorkers(World world, int city) {
        int[] area = new int[MAX_WORK_AREA];
        int count = workArea(world, world.cityTile(city), area);
        for (int i = 0; i < count; i++) {
            if (world.tileWorker(area[i]) == city) {
                world.setTileWorker(area[i], World.NONE);
            }
        }
        for (int citizen = 0; citizen < world.cityPopulation(city); citizen++) {
            int best = GridTopology.NO_TILE;
            int bestScore = -1;
            for (int i = 0; i < count; i++) {
                int tile = area[i];
                if (!canWork(world, city, tile) || world.tileWorker(tile) == city) {
                    continue;
                }
                int score = FOOD_WEIGHT * food(world, tile) + SHIELDS_WEIGHT * shields(world, tile)
                        + COMMERCE_WEIGHT * commerce(world, tile);
                if (score > bestScore) {
                    bestScore = score;
                    best = tile;
                }
            }
            if (best == GridTopology.NO_TILE) {
                break;
            }
            world.setTileWorker(best, city);
        }
    }

    /** Сколько жителей города сейчас обрабатывают клетки. */
    public static int workingCitizens(World world, int city) {
        int[] area = new int[MAX_WORK_AREA];
        int count = workArea(world, world.cityTile(city), area);
        int working = 0;
        for (int i = 0; i < count; i++) {
            working += world.tileWorker(area[i]) == city ? 1 : 0;
        }
        return working;
    }

    /**
     * Игрок сам ставит жителя на клетку или снимает его: клетка, которую город обрабатывал,
     * освобождается; свободную клетку занимает незанятый житель, если такой есть.
     *
     * @return изменилось ли что-нибудь: {@code false}, если клетку обрабатывать нельзя или свободных
     *         жителей нет
     */
    public static boolean toggleWorker(World world, int city, int tile) {
        if (world.tileWorker(tile) == city) {
            world.setTileWorker(tile, World.NONE);
            return true;
        }
        int[] area = new int[MAX_WORK_AREA];
        int count = workArea(world, world.cityTile(city), area);
        boolean inArea = false;
        for (int i = 0; i < count; i++) {
            inArea |= area[i] == tile;
        }
        if (!inArea || !canWork(world, city, tile)
                || workingCitizens(world, city) >= world.cityPopulation(city)) {
            return false;
        }
        world.setTileWorker(tile, city);
        return true;
    }

    /** Сколько еды нужно накопить городу такого размера, чтобы вырасти на одного жителя. */
    public static int growthFood(World world, int city) {
        GameRules rules = world.rules();
        return switch (sizeLevel(world, city)) {
            case 0 -> rules.growthFoodTown();
            case 1 -> rules.growthFoodCity();
            default -> rules.growthFoodMetropolis();
        };
    }

    /**
     * Город переходит к другому игроку: с территорией, жителями и запасом еды. Накопленные щиты
     * пропадают, строить он начинает заново. Если это была столица, столицей прежнего владельца
     * становится самый старый из оставшихся у него городов.
     */
    public static void capture(World world, int city, int newOwner) {
        int oldOwner = world.cityOwner(city);
        boolean wasCapital = world.isCapital(city);
        world.setCityOwner(city, newOwner);
        world.setCityShieldStock(city, 0);
        world.setCityBuild(city, defaultProduction(world, city));
        // Соседние города прежнего владельца теряют клетки, ушедшие вместе с городом.
        int tiles = world.map().grid().tileCount();
        for (int tile = 0; tile < tiles; tile++) {
            int worker = world.tileWorker(tile);
            if (world.tileBorderCity(tile) == city && worker != World.NONE && worker != city) {
                world.setTileWorker(tile, World.NONE);
                assignWorkers(world, worker);
            }
        }
        assignWorkers(world, city);
        for (int other = 0; wasCapital && other < world.cityCount(); other++) {
            if (world.cityOwner(other) == oldOwner) {
                world.setCapital(other, true);
                break;
            }
        }
    }

    // ---- Производство

    /**
     * Может ли город строить юнита такого типа. Как в Civ3, устаревшего строить нельзя: если городу
     * доступен тип, в который этот улучшается (или следующий по цепочке), остаётся только новый.
     */
    public static Build canBuild(World world, int city, int unitType) {
        Build verdict = canBuildIgnoringUpgrades(world, city, unitType);
        if (verdict != Build.OK) {
            return verdict;
        }
        // Цепочка улучшений не длиннее числа типов: защита от круга в данных.
        int next = world.unitTypeUpgrade(unitType);
        for (int guard = world.unitTypes().size(); next != World.NONE && guard > 0; guard--) {
            if (canBuildIgnoringUpgrades(world, city, next) == Build.OK) {
                return Build.OBSOLETE;
            }
            next = world.unitTypeUpgrade(next);
        }
        return Build.OK;
    }

    private static Build canBuildIgnoringUpgrades(World world, int city, int unitType) {
        if (city < 0 || city >= world.cityCount()) {
            return Build.NO_CITY;
        }
        if (unitType < 0 || unitType >= world.unitTypes().size()) {
            return Build.UNKNOWN_TYPE;
        }
        UnitDef def = world.unitTypes().get(unitType);
        if (def.cost() <= 0 || !def.tags().contains(UnitRules.TAG_BUILDABLE)) {
            return Build.NOT_BUILDABLE;
        }
        int owner = world.cityOwner(city);
        CivDef civ = world.playerCiv(owner);
        if (civ != null && !def.civs().isEmpty() && !def.civs().contains(civ.id())) {
            return Build.OTHER_CIV;
        }
        int tech = world.unitTypeTech(unitType);
        if (tech != World.NONE && !world.knows(owner, tech)) {
            return Build.NO_TECH;
        }
        if (def.tags().contains(UnitRules.TAG_SEA) && !atWater(world, world.cityTile(city))) {
            return Build.NEEDS_COAST;
        }
        return Build.OK;
    }

    private static boolean atWater(World world, int tile) {
        GridTopology grid = world.map().grid();
        int[] neighbors = grid.neighborTable();
        int directions = grid.directions();
        for (int d = 0; d < directions; d++) {
            int next = neighbors[tile * directions + d];
            if (next != GridTopology.NO_TILE && world.map().isWater(next)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Город начинает строить юнита другого типа; накопленные щиты остаются.
     *
     * @return {@code false}, если строить такого нельзя (почему — {@link #canBuild}); тогда ничего не меняется
     */
    public static boolean setProduction(World world, int city, int unitType) {
        if (canBuild(world, city, unitType) != Build.OK) {
            return false;
        }
        world.setCityBuild(city, unitType);
        return true;
    }

    /**
     * Что город строит, пока игрок не выбрал сам: лучшего сухопутного защитника из доступных
     * (при равной защите — того, кто дешевле); если защищаться некому — просто самого дешёвого.
     *
     * @return номер типа юнита или {@link World#NONE}, если строить городу нечего
     */
    public static int defaultProduction(World world, int city) {
        int best = World.NONE;
        boolean bestDefends = false;
        for (int type = 0; type < world.unitTypes().size(); type++) {
            if (canBuild(world, city, type) != Build.OK) {
                continue;
            }
            UnitDef def = world.unitTypes().get(type);
            boolean defends = def.defense() > 0 && !def.tags().contains(UnitRules.TAG_SEA)
                    && !def.tags().contains(UnitRules.TAG_AIR);
            UnitDef current = best == World.NONE ? null : world.unitTypes().get(best);
            boolean better = current == null || defends && !bestDefends
                    || defends && bestDefends && (def.defense() > current.defense()
                            || def.defense() == current.defense() && def.cost() < current.cost())
                    || !defends && !bestDefends && def.cost() < current.cost();
            if (better) {
                best = type;
                bestDefends = defends;
            }
        }
        return best;
    }

    /**
     * Через сколько ходов город достроит то, что строит, если урожай щитов не изменится.
     * Юнит, забирающий жителей, ждёт ещё и роста города — этого ожидания здесь нет.
     *
     * @return число ходов, не меньше одного; -1 — никогда (город ничего не строит или не даёт щитов)
     */
    public static int turnsToBuild(World world, int city) {
        int build = world.cityBuild(city);
        if (build == World.NONE) {
            return -1;
        }
        return turnsToBuild(world.unitTypes().get(build).cost(), world.cityShieldStock(city),
                cityShields(world, city));
    }

    /**
     * Сколько ходов копить щиты на вещь такой цены при таком запасе и урожае.
     *
     * @return число ходов, не меньше одного; -1 — никогда
     */
    public static int turnsToBuild(int cost, int stock, int shieldsPerTurn) {
        if (stock >= cost) {
            return 1;
        }
        return shieldsPerTurn <= 0 ? -1 : (cost - stock + shieldsPerTurn - 1) / shieldsPerTurn;
    }

    /**
     * Конец хода для города. Еда: излишек копится, и при полном запасе город вырастает на жителя;
     * при нехватке запас тает, а когда он пуст — город теряет жителя (последнего не теряет).
     * Потом щиты: копятся на то, что город строит; готовый юнит появляется в городе, и город строит
     * следующего такого же.
     */
    public static void endTurn(World world, int city) {
        endTurnFood(world, city);
        endTurnProduction(world, city);
    }

    /**
     * Юнит готов, когда хватает щитов и в городе останется хотя бы один житель: поселенец ждёт роста
     * города, а щиты в это время не копятся сверх цены. Излишек щитов после постройки, в отличие от
     * Civ3, не пропадает, а переходит на следующего юнита — но не больше его цены.
     */
    private static void endTurnProduction(World world, int city) {
        int build = world.cityBuild(city);
        if (build == World.NONE) {
            return;
        }
        UnitDef def = world.unitTypes().get(build);
        int stock = world.cityShieldStock(city) + cityShields(world, city);
        if (stock >= def.cost() && world.cityPopulation(city) > def.populationCost()) {
            world.addUnit(build, world.cityOwner(city), world.cityTile(city));
            stock -= def.cost();
            if (def.populationCost() > 0) {
                world.setCityPopulation(city, world.cityPopulation(city) - def.populationCost());
                assignWorkers(world, city);
            }
        }
        world.setCityShieldStock(city, Math.min(stock, def.cost()));
    }

    private static void endTurnFood(World world, int city) {
        int stock = world.cityFoodStock(city) + cityFoodSurplus(world, city);
        if (stock >= growthFood(world, city)) {
            world.setCityPopulation(city, world.cityPopulation(city) + 1);
            world.setCityFoodStock(city, 0);
            // Новый житель сам встаёт на лучшую свободную клетку; остальных не трогаем.
            placeIdleCitizen(world, city);
        } else if (stock < 0) {
            world.setCityFoodStock(city, 0);
            if (world.cityPopulation(city) > 1) {
                world.setCityPopulation(city, world.cityPopulation(city) - 1);
                assignWorkers(world, city);
            }
        } else {
            world.setCityFoodStock(city, stock);
        }
    }

    /** Ставит одного незанятого жителя на лучшую свободную клетку, если такие есть. */
    private static void placeIdleCitizen(World world, int city) {
        if (workingCitizens(world, city) >= world.cityPopulation(city)) {
            return;
        }
        int[] area = new int[MAX_WORK_AREA];
        int count = workArea(world, world.cityTile(city), area);
        int best = GridTopology.NO_TILE;
        int bestScore = -1;
        for (int i = 0; i < count; i++) {
            int tile = area[i];
            if (!canWork(world, city, tile) || world.tileWorker(tile) == city) {
                continue;
            }
            int score = FOOD_WEIGHT * food(world, tile) + SHIELDS_WEIGHT * shields(world, tile)
                    + COMMERCE_WEIGHT * commerce(world, tile);
            if (score > bestScore) {
                bestScore = score;
                best = tile;
            }
        }
        if (best != GridTopology.NO_TILE) {
            world.setTileWorker(best, city);
        }
    }

    // ---- Урожай клетки

    /**
     * Тип рельефа, который определяет урожай клетки: покров, если он есть; иначе высота; иначе грунт.
     * Как в Civ3: лес даёт урожай леса, на чём бы ни рос.
     */
    private static TerrainDef yieldTerrain(WorldMap map, int tile) {
        return map.terrainAt(tile);
    }

    /** Насколько центр города крупнее посёлка: 0 — посёлок, 1 — город, 2 — мегаполис. */
    private static int sizeLevel(World world, int city) {
        GameRules rules = world.rules();
        int population = world.cityPopulation(city);
        return population <= rules.townMaxSize() ? 0 : population <= rules.cityMaxSize() ? 1 : 2;
    }

    /** Еда клетки за ход. Под городом — постоянная, рельеф и ресурс не важны. */
    public static int food(World world, int tile) {
        if (world.cityAt(tile) != World.NONE) {
            return world.rules().cityCenterFood();
        }
        WorldMap map = world.map();
        ResourceDef resource = map.resourceAt(tile);
        return yieldTerrain(map, tile).food() + (resource == null ? 0 : resource.food())
                + (WorkRules.has(world, tile, Job.IRRIGATION) ? WorkRules.bonus(world, tile, Job.IRRIGATION) : 0);
    }

    /** Щиты клетки за ход. Под городом рельеф не важен, но ресурс и размер города прибавляют. */
    public static int shields(World world, int tile) {
        WorldMap map = world.map();
        ResourceDef resource = map.resourceAt(tile);
        int bonus = resource == null ? 0 : resource.shields();
        int city = world.cityAt(tile);
        if (city != World.NONE) {
            return world.rules().cityCenterShields() + sizeLevel(world, city) + bonus;
        }
        return yieldTerrain(map, tile).shields() + bonus
                + (WorkRules.has(world, tile, Job.MINE) ? WorkRules.bonus(world, tile, Job.MINE) : 0);
    }

    /** Торговля клетки за ход. Река прибавляет; под столицей — не меньше столичной. */
    public static int commerce(World world, int tile) {
        WorldMap map = world.map();
        GameRules rules = world.rules();
        ResourceDef resource = map.resourceAt(tile);
        int bonus = (resource == null ? 0 : resource.commerce())
                + (map.rivers().borders(tile) ? rules.riverCommerce() : 0);
        int city = world.cityAt(tile);
        if (city != World.NONE) {
            int regular = rules.cityCenterCommerce() + sizeLevel(world, city) + bonus;
            return world.isCapital(city) ? Math.max(regular, rules.capitalCommerce()) : regular;
        }
        return yieldTerrain(map, tile).commerce() + bonus
                + (WorkRules.has(world, tile, Job.ROAD) ? WorkRules.bonus(world, tile, Job.ROAD) : 0);
    }

    // ---- Урожай города

    /** Еда города за ход: клетка под городом и клетки, которые обрабатывают жители. */
    public static int cityFood(World world, int city) {
        return cityYield(world, city, 0);
    }

    public static int cityShields(World world, int city) {
        return cityYield(world, city, 1);
    }

    public static int cityCommerce(World world, int city) {
        return cityYield(world, city, 2);
    }

    /** Колбы города за ход: доля его торговли, которую владелец отдаёт науке. */
    public static int cityScience(World world, int city) {
        return cityCommerce(world, city) * world.playerScienceRate(world.cityOwner(city)) / 100;
    }

    /** Торговля города, уходящая на развлечения. */
    public static int cityLuxury(World world, int city) {
        return cityCommerce(world, city) * world.playerLuxuryRate(world.cityOwner(city)) / 100;
    }

    /** Золото города в казну за ход: торговля, не ушедшая ни в науку, ни на развлечения. */
    public static int cityTaxes(World world, int city) {
        return cityCommerce(world, city) - cityScience(world, city) - cityLuxury(world, city);
    }

    /** Сколько еды за ход остаётся городу после того, как жители поели; отрицательное — голод. */
    public static int cityFoodSurplus(World world, int city) {
        return cityFood(world, city) - world.cityPopulation(city) * world.rules().foodPerCitizen();
    }

    private static int cityYield(World world, int city, int kind) {
        int[] area = new int[MAX_WORK_AREA];
        int count = workArea(world, world.cityTile(city), area);
        int sum = 0;
        for (int i = 0; i < count; i++) {
            int tile = area[i];
            if (tile == world.cityTile(city) || world.tileWorker(tile) == city) {
                sum += kind == 0 ? food(world, tile) : kind == 1 ? shields(world, tile) : commerce(world, tile);
            }
        }
        return sum;
    }
}

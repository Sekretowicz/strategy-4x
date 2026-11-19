package dev.game4x.core.rules;

import dev.game4x.core.data.BuildingDef;
import dev.game4x.core.data.CityGovernor;
import dev.game4x.core.data.CivDef;
import dev.game4x.core.data.MoodParams;
import dev.game4x.core.data.GameRules;
import dev.game4x.core.data.GovernmentDef;
import dev.game4x.core.data.Job;
import dev.game4x.core.data.ResourceDef;
import dev.game4x.core.data.TerrainDef;
import dev.game4x.core.data.UnitDef;
import dev.game4x.core.diplomacy.DiplomacyRules;
import dev.game4x.core.diplomacy.WarRules;
import dev.game4x.core.effect.Stat;
import dev.game4x.core.grid.GridTopology;
import dev.game4x.core.util.Bits;
import dev.game4x.core.world.World;
import dev.game4x.core.world.WorldMap;

import java.util.Arrays;

/**
 * Правила городов: где можно основать город, какую территорию он получает, какие клетки
 * обрабатывает и сколько они дают. За основу взяты правила Civ3.
 *
 * <p>Проверки ({@code can...}) и расчёты — чистые функции от состояния мира. Мир меняют только
 * {@link #found}, {@link #place}, {@link #assignWorkers(World, int)}, {@link #toggleWorker}, {@link #setProduction}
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
        OBSOLETE,
        /** До города не дошёл по торговой сети ресурс, нужный юниту ({@link UnitDef#requiresResources}). */
        NEEDS_RESOURCE
    }

    /** Почему производство города нельзя ускорить; {@link #OK} — можно. */
    public enum Hurry {
        OK,
        /** Такого города нет. */
        NO_CITY,
        /** В правилах ускорения нет. */
        UNAVAILABLE,
        /** Город ничего не строит. */
        NOTHING,
        /** Чудеса не ускоряют. */
        WONDER,
        /** Город в беспорядках. */
        DISORDER,
        /** В городе сопротивляются новому владельцу. */
        RESISTANCE,
        /** Город и так достроит это в конце хода. */
        NOT_NECESSARY,
        /** Жителей понадобилось бы слишком много: больше половины города. */
        TOO_MANY,
        /** В казне не хватает золота. */
        NO_GOLD
    }

    /** Больше клеток в рабочей округе города не бывает: квадрат 5×5. */
    public static final int MAX_WORK_AREA = 25;

    /** Вес еды, щитов и торговли, когда город сам выбирает, какие клетки обрабатывать. */
    private static final int FOOD_WEIGHT = 4;
    private static final int SHIELDS_WEIGHT = 2;
    private static final int COMMERCE_WEIGHT = 1;
    /** На столько вырастает вес урожая, на который наместнику велено налегать. */
    private static final int EMPHASIS = 4;

    private CityRules() {
    }

    // ---- Основание

    /** Можно ли игроку основать город на клетке. */
    public static FoundCity canFound(World world, int player, int tile) {
        return canFound(world, player, tile, null);
    }

    /**
     * То же, что {@link #canFound(World, int, int)}, для того, кто спрашивает о многих клетках разом:
     * близость к городам берётся из заранее отмеченных клеток, а не перебором городов на каждую клетку.
     *
     * @param tooClose клетки, отмеченные {@link #markTooClose} для этого же мира
     */
    public static FoundCity canFound(World world, int player, int tile, long[] tooClose) {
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
        if (tooClose != null) {
            if (Bits.get(tooClose, tile)) {
                return FoundCity.TOO_CLOSE;
            }
        } else {
            int minDistance = world.rules().minCityDistance();
            for (int city = 0; city < world.cityCount(); city++) {
                if (grid.distance(tile, world.cityTile(city)) < minDistance) {
                    return FoundCity.TOO_CLOSE;
                }
            }
        }
        int owner = world.tileOwner(tile);
        if (owner != World.NONE && owner != player) {
            return FoundCity.FOREIGN_TERRITORY;
        }
        return FoundCity.OK;
    }

    /**
     * Отмечает в {@code out} клетки, где новый город встал бы слишком близко к уже стоящему
     * ({@code GameRules.minCityDistance}). Действует, пока в мире не появился или не пропал город.
     *
     * @param out биты по номеру клетки; прежние отметки стираются
     */
    public static void markTooClose(World world, long[] out) {
        GridTopology grid = world.map().grid();
        Arrays.fill(out, 0L);
        int minDistance = world.rules().minCityDistance();
        if (minDistance <= 0) {
            return;
        }
        int[] around = new int[(2 * minDistance - 1) * (2 * minDistance - 1)];
        for (int city = 0; city < world.cityCount(); city++) {
            int center = world.cityTile(city);
            int count = grid.area(center, minDistance - 1, around);
            for (int i = 0; i < count; i++) {
                if (grid.distance(around[i], center) < minDistance) {
                    Bits.set(out, around[i]);
                }
            }
        }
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

    /** Слово перед именем города, которое на карте уже носит другой город. */
    public static final String NEW_NAME_PREFIX = "New ";

    /**
     * Имя для следующего города игрока: по порядку из списка его цивилизации; когда список
     * кончился, имена идут по второму кругу с номером. У игрока без цивилизации — «City N».
     * Имя, которое на карте уже носит другой город (списки цивилизаций пересекаются: Lugdunum у римлян и
     * кельтов; одна цивилизация у двух игроков), получает впереди «New » — столько раз, сколько нужно.
     */
    public static String nextCityName(World world, int player) {
        CivDef civ = world.playerCiv(player);
        int founded = world.playerCitiesFounded(player);
        String name;
        if (civ == null || civ.cityNames().isEmpty()) {
            name = "City " + (founded + 1);
        } else {
            int count = civ.cityNames().size();
            name = civ.cityNames().get(founded % count);
            name = founded < count ? name : name + " " + (founded / count + 1);
        }
        while (cityNamed(world, name)) {
            name = NEW_NAME_PREFIX + name;
        }
        return name;
    }

    /** Носит ли это имя какой-нибудь город на карте. */
    private static boolean cityNamed(World world, String name) {
        for (int city = 0; city < world.cityCount(); city++) {
            if (name.equals(world.cityName(city))) {
                return true;
            }
        }
        return false;
    }

    /**
     * Ставит город без проверки правил основания — для готовых сценариев, где города уже
     * расставлены автором. Территорию и рабочие клетки город получает как обычно. Под городом
     * сразу лежит дорога: она остаётся на клетке, даже если города не станет.
     */
    public static int place(World world, int player, int tile, int population, String name, boolean capital) {
        int city = world.addCity(tile, player, population, name, capital);
        if (!WorkRules.has(world, tile, Job.ROAD)) {
            world.setTileImprovements(tile, Job.ROAD.addTo(world.tileImprovements(tile)));
        }
        if (capital) {
            BuildingRules.makeCapital(world, city);
        }
        claimBorders(world, city, world.rules().borderRadius());
        assignWorkers(world, city);
        world.setCityBuild(city, defaultProduction(world, city));
        return city;
    }

    private static int side(int radius) {
        return (2 * radius + 1) * (2 * radius + 1);
    }

    // ---- Культура и границы

    /**
     * Сколько раз такая культура раздвинула границы города: по разу на каждую степень
     * {@code borderFactor}, которой она достигла (10, 100, 1000 — уровни 1, 2, 3), но не больше
     * {@code maxBorderLevel}.
     */
    public static int borderLevel(GameRules rules, int culture) {
        return borderLevel(rules, 100, culture);
    }

    /**
     * То же при порогах в {@code percent} процентов от обычных ({@link World#borderCulturePercent}):
     * при 80 — 8, 80, 800.
     */
    public static int borderLevel(GameRules rules, int percent, int culture) {
        int level = 0;
        if (rules.borderFactor() < 2) {
            return level;
        }
        for (long threshold = rules.borderFactor(); level < rules.maxBorderLevel()
                && culture * 100L >= threshold * percent; threshold *= rules.borderFactor()) {
            level++;
        }
        return level;
    }

    /** Сколько раз культура города раздвинула его границы: пороги — владельца города. */
    public static int borderLevel(World world, int city) {
        return borderLevel(world.rules(), world.borderCulturePercent(world.cityOwner(city)), world.cityCulture(city));
    }

    /** На сколько шагов от города сейчас простираются его границы: начальный радиус плюс уровень культуры. */
    public static int borderRadius(World world, int city) {
        return world.rules().borderRadius() + borderLevel(world, city);
    }

    /**
     * Сколько культуры нужно городу до следующего расширения границ.
     *
     * @return порог или 0, если границы больше не растут
     */
    public static int nextBorderCulture(World world, int city) {
        GameRules rules = world.rules();
        int level = borderLevel(world, city);
        if (rules.borderFactor() < 2 || level >= rules.maxBorderLevel()) {
            return 0;
        }
        long threshold = rules.borderFactor();
        for (int i = 0; i < level; i++) {
            threshold *= rules.borderFactor();
        }
        // Вверх: культура с дробным порогом раздвигает границы, только перейдя его.
        threshold = (threshold * world.borderCulturePercent(world.cityOwner(city)) + 99) / 100;
        return (int) Math.min(threshold, Integer.MAX_VALUE);
    }

    /**
     * Клетки в границах радиуса вокруг клетки, включая её саму. Как в Civ3, шаг через угол клетки
     * считается за полтора: радиус 1 — квадрат 3×3, радиус 2 — «толстый крест» из 21 клетки,
     * радиус 3 — 37 клеток. На сетке без угловых соседей это обычный радиус.
     *
     * @param out место под {@code (2 * radius + 1)²} номеров клеток
     * @return сколько клеток записано; порядок стабильный
     */
    public static int borderArea(World world, int center, int radius, int[] out) {
        GridTopology grid = world.map().grid();
        int[] neighbors = grid.neighborTable();
        int directions = grid.directions();
        // Расстояния в полушагах: через сторону — 2, через угол — 3; половина в конце отбрасывается.
        int limit = 2 * radius + 1;
        int[] reach = new int[side(radius)];
        int count = 1;
        out[0] = center;
        for (boolean changed = true; changed; ) {
            changed = false;
            for (int i = 0; i < count; i++) {
                for (int d = 0; d < directions; d++) {
                    int next = neighbors[out[i] * directions + d];
                    int cost = reach[i] + (grid.touchesAtCorner(d) ? 3 : 2);
                    if (next == GridTopology.NO_TILE || cost > limit) {
                        continue;
                    }
                    int known = 0;
                    while (known < count && out[known] != next) {
                        known++;
                    }
                    if (known == count) {
                        out[count] = next;
                        reach[count++] = cost;
                        changed = true;
                    } else if (cost < reach[known]) {
                        reach[known] = cost;
                        changed = true;
                    }
                }
            }
        }
        return count;
    }

    /**
     * Город забирает ничьи клетки в границах радиуса; занятую территорию — ни чужую, ни другого
     * своего города — не отбирает, клетку под собой получает всегда. Жители без дела встают на
     * новые клетки.
     *
     * @return сколько клеток город получил
     */
    public static int claimBorders(World world, int city, int radius) {
        int center = world.cityTile(city);
        int[] around = new int[side(radius)];
        int count = borderArea(world, center, radius, around);
        int claimed = 0;
        for (int i = 0; i < count; i++) {
            int holder = world.tileBorderCity(around[i]);
            if (holder == World.NONE || around[i] == center && holder != city) {
                world.claimTile(around[i], city);
                // Колония в чьих-то границах не нужна: ресурс теперь везут по дороге.
                WorkRules.dropColony(world, around[i]);
                claimed++;
            }
        }
        for (int idle = citizens(world, city) - workingCitizens(world, city); claimed > 0 && idle > 0; idle--) {
            placeIdleCitizen(world, city);
        }
        return claimed;
    }

    /**
     * Меняет культуру города; если она перешла порог, границы раздвигаются. С потерей культуры
     * границы не сжимаются.
     */
    public static void setCulture(World world, int city, int culture) {
        int before = borderRadius(world, city);
        world.setCityCulture(city, Math.max(0, culture));
        int after = borderRadius(world, city);
        // По шагу за раз: ближние клетки достаются раньше дальних.
        for (int radius = before + 1; radius <= after; radius++) {
            claimBorders(world, city, radius);
        }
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
     * щиты важнее торговли — если наместнику не велено налегать на другое ({@link CityGovernor}).
     * Кому клетки не хватило, тот ничего не обрабатывает. Потом наместник, если ему это поручено,
     * усмиряет город ({@link #keepOrder}).
     */
    public static void assignWorkers(World world, int city) {
        int governor = world.cityGovernor(city);
        assignWorkers(world, city, foodWeight(governor), shieldsWeight(governor), commerceWeight(governor));
        keepOrder(world, city);
    }

    private static int foodWeight(int governor) {
        return FOOD_WEIGHT + ((governor & CityGovernor.FOOD) != 0 ? EMPHASIS : 0);
    }

    private static int shieldsWeight(int governor) {
        return SHIELDS_WEIGHT + ((governor & CityGovernor.SHIELDS) != 0 ? EMPHASIS : 0);
    }

    private static int commerceWeight(int governor) {
        return COMMERCE_WEIGHT + ((governor & CityGovernor.COMMERCE) != 0 ? EMPHASIS : 0);
    }

    /**
     * Наместник следит за настроением, если ему это поручено ({@link CityGovernor#MOODS}): пока в
     * городе беспорядки, снимает жителей с худших клеток в развлекатели, а когда порядку ничто не
     * грозит — возвращает незанятых на лучшие свободные клетки. Зовётся всякий раз, когда правила
     * сами меняют расстановку или число жителей, и в конце хода.
     *
     * @return изменилась ли расстановка
     */
    public static boolean keepOrder(World world, int city) {
        int governor = world.cityGovernor(city);
        if ((governor & CityGovernor.MOODS) == 0 || !world.rules().mood().active()) {
            return false;
        }
        int food = foodWeight(governor);
        int shields = shieldsWeight(governor);
        int commerce = commerceWeight(governor);
        if (calm(world, city, food, shields, commerce) > 0) {
            return true;
        }
        boolean changed = false;
        int[] area = new int[MAX_WORK_AREA];
        int count = workArea(world, world.cityTile(city), area);
        for (int idle = citizens(world, city) - workingCitizens(world, city); idle > 0; idle--) {
            int best = bestFreeTile(world, city, area, count, food, shields, commerce);
            if (best == GridTopology.NO_TILE) {
                break;
            }
            world.setTileWorker(best, city);
            if (MoodRules.disorder(world, city)) {
                world.setTileWorker(best, World.NONE);
                break;
            }
            changed = true;
        }
        return changed;
    }

    /**
     * Усмиряет город: пока недовольных больше, чем счастливых, снимает жителя с клетки, которая по
     * этим весам даёт меньше всех. Снятый становится развлекателем — недовольным меньше, счастливым
     * лицом больше; город без жителей на клетках спокоен, так что цикл конечен.
     *
     * @return сколько жителей снято
     */
    public static int calm(World world, int city, int foodWeight, int shieldsWeight, int commerceWeight) {
        int[] area = new int[MAX_WORK_AREA];
        int count = workArea(world, world.cityTile(city), area);
        int removed = 0;
        while (MoodRules.disorder(world, city)) {
            int worst = GridTopology.NO_TILE;
            int worstScore = Integer.MAX_VALUE;
            for (int i = 0; i < count; i++) {
                if (world.tileWorker(area[i]) != city) {
                    continue;
                }
                int score = score(world, city, area[i], foodWeight, shieldsWeight, commerceWeight);
                if (score < worstScore) {
                    worstScore = score;
                    worst = area[i];
                }
            }
            if (worst == GridTopology.NO_TILE) {
                break;
            }
            world.setTileWorker(worst, World.NONE);
            removed++;
        }
        return removed;
    }

    private static int bestFreeTile(World world, int city, int[] area, int count, int foodWeight, int shieldsWeight,
                                    int commerceWeight) {
        int best = GridTopology.NO_TILE;
        int bestScore = -1;
        for (int i = 0; i < count; i++) {
            int tile = area[i];
            if (!canWork(world, city, tile) || world.tileWorker(tile) == city) {
                continue;
            }
            int score = score(world, city, tile, foodWeight, shieldsWeight, commerceWeight);
            if (score > bestScore) {
                bestScore = score;
                best = tile;
            }
        }
        return best;
    }

    /**
     * Та же расстановка с другими весами еды, щитов и торговли: так городом распоряжается тот, кому
     * виднее, что городу сейчас нужно (ИИ, наместник). Веса не отрицательные.
     */
    public static void assignWorkers(World world, int city, int foodWeight, int shieldsWeight, int commerceWeight) {
        int[] area = new int[MAX_WORK_AREA];
        int count = workArea(world, world.cityTile(city), area);
        for (int i = 0; i < count; i++) {
            if (world.tileWorker(area[i]) == city) {
                world.setTileWorker(area[i], World.NONE);
            }
        }
        for (int citizen = 0; citizen < citizens(world, city); citizen++) {
            int best = GridTopology.NO_TILE;
            int bestScore = -1;
            for (int i = 0; i < count; i++) {
                int tile = area[i];
                if (!canWork(world, city, tile) || world.tileWorker(tile) == city) {
                    continue;
                }
                int score = score(world, city, tile, foodWeight, shieldsWeight, commerceWeight);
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

    /** Насколько клетка хороша для жителя этого города: урожай с прибавками построек, взвешенный. */
    private static int score(World world, int city, int tile) {
        int governor = world.cityGovernor(city);
        return score(world, city, tile, foodWeight(governor), shieldsWeight(governor), commerceWeight(governor));
    }

    private static int score(World world, int city, int tile, int foodWeight, int shieldsWeight, int commerceWeight) {
        return foodWeight * (food(world, tile) + BuildingRules.tileBonus(world, city, tile, 0))
                + shieldsWeight * (shields(world, tile) + BuildingRules.tileBonus(world, city, tile, 1))
                + commerceWeight * (commerce(world, tile) + BuildingRules.tileBonus(world, city, tile, 2));
    }

    /** Жители, которыми город распоряжается: все, кроме сопротивляющихся новому владельцу. */
    public static int citizens(World world, int city) {
        return world.cityPopulation(city) - world.cityResisters(city);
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
                || workingCitizens(world, city) >= citizens(world, city)) {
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
     * пропадают, строить он начинает заново; часть построек гибнет ({@link BuildingRules#captured}).
     * Культура, как в Civ3, у каждого владельца своя: новый начинает с нуля, а город помнит, сколько
     * накопил прежний, и отдаёт ему это, если тот вернёт город. Если это была столица, столицей прежнего владельца становится самый старый из оставшихся у него
     * городов.
     */
    public static void capture(World world, int city, int newOwner) {
        if (world.rules().mood().occupation().active() && world.cityPopulation(city) <= 1) {
            destroy(world, city, newOwner);
            return;
        }
        transfer(world, city, newOwner, true);
    }

    /**
     * Город в одного жителя захвата не переживает — так в Civ3: он разрушается, захватчик получает свою долю
     * казны, а в мире остаются руины ({@link World#addRuin}). Действует в правилах с последствиями захвата.
     */
    private static void destroy(World world, int city, int newOwner) {
        int oldOwner = world.cityOwner(city);
        int population = world.cityPopulation(city);
        int gold = plunder(world, city);
        world.setPlayerGold(oldOwner, world.playerGold(oldOwner) - gold);
        world.setPlayerGold(newOwner, world.playerGold(newOwner) + gold);
        world.addRuin(world.cityTile(city), world.cityName(city), oldOwner, newOwner, gold, World.RUIN_DESTROYED);
        WarRules.cityRazed(world, newOwner, oldOwner);
        BuildingRules.cityLost(world, city, newOwner);
        erase(world, city);
        // Последним: потерявший город может выбыть, и тогда номера городов меняются.
        VictoryRules.cityTaken(world, oldOwner, newOwner, population);
    }

    /**
     * Город отдан по сделке ({@code DealRules}): как переход без боя, но гарнизон прежнего владельца не пропадает, а
     * уходит в его столицу (нет столицы — пропадает). Жители не сопротивляются, очков победы за город никто не получает.
     */
    public static void cede(World world, int city, int newOwner) {
        int tile = world.cityTile(city);
        int oldOwner = world.cityOwner(city);
        int capital = DiplomacyRules.capital(world, oldOwner);
        int home = capital == World.NONE || capital == city ? World.NONE : world.cityTile(capital);
        for (int unit = world.firstUnitAt(tile); unit != World.NONE; unit = world.firstUnitAt(tile)) {
            if (home == World.NONE || world.unitOwner(unit) != oldOwner) {
                world.removeUnit(unit);
            } else {
                TransportRules.relocate(world, unit, home);
            }
        }
        transfer(world, city, newOwner, false);
    }

    /**
     * Во что город обходится в щитах: постройки по их цене и жители — по цене жителя у самого дешёвого типа, что
     * основывает города (поселенец 30 щитов за двух жителей — 15); такого типа нет — по 10. Мерка для сделок: что
     * стоит отданный город.
     */
    public static long worth(World world, int city) {
        long citizen = 0;
        for (UnitDef def : world.unitTypes()) {
            if (def.tags().contains(UnitRules.TAG_FOUNDS_CITY) && def.populationCost() > 0) {
                long each = def.cost() / def.populationCost();
                citizen = citizen == 0 ? each : Math.min(citizen, each);
            }
        }
        long worth = (long) world.cityPopulation(city) * (citizen == 0 ? 10 : citizen);
        for (int building = 0; building < world.buildings().size(); building++) {
            worth += world.hasBuilding(city, building) ? Math.max(0, world.buildings().get(building).cost()) : 0;
        }
        return worth;
    }

    /**
     * Город сам уходит к другой державе ({@link OccupationRules}): как при захвате, но гарнизон прежнего
     * владельца пропадает, жители не сопротивляются, а очков победы за город никто не получает. Новый владелец
     * получает в городе сильнейшего защитника, какого город мог бы для него строить ({@link #bestDefender}), —
     * иначе перешедший город стоял пустым и его брали первым же шагом (решение пользователя от 2026-11-14).
     */
    public static void defect(World world, int city, int newOwner) {
        int tile = world.cityTile(city);
        for (int unit = world.firstUnitAt(tile); unit != World.NONE; unit = world.firstUnitAt(tile)) {
            world.removeUnit(unit);
        }
        transfer(world, city, newOwner, false);
        int defender = bestDefender(world, city);
        if (defender != World.NONE) {
            world.addUnit(defender, newOwner, world.cityTile(city));
        }
    }

    /**
     * Сколько золота из казны владельца достанется тому, кто возьмёт город: казна, умноженная на размер
     * города и делённая на число жителей всех городов владельца плюс один (последний город в один житель
     * отдаёт половину казны). Правило Civ3 по наблюдениям игроков; ноль — в правилах без последствий захвата.
     */
    public static int plunder(World world, int city) {
        if (!world.rules().mood().occupation().active()) {
            return 0;
        }
        int owner = world.cityOwner(city);
        long citizens = 0;
        for (int other = 0; other < world.cityCount(); other++) {
            citizens += world.cityOwner(other) == owner ? world.cityPopulation(other) : 0;
        }
        return (int) ((long) world.playerGold(owner) * world.cityPopulation(city) / (citizens + 1));
    }

    private static void transfer(World world, int city, int newOwner, boolean conquest) {
        int oldOwner = world.cityOwner(city);
        world.setCityLoot(city, World.NONE, World.NONE);
        if (conquest) {
            int gold = plunder(world, city);
            world.setPlayerGold(oldOwner, world.playerGold(oldOwner) - gold);
            world.setPlayerGold(newOwner, world.playerGold(newOwner) + gold);
            world.setCityLoot(city, gold, oldOwner);
            WarRules.cityCaptured(world, newOwner, oldOwner);
        }
        int population = world.cityPopulation(city);
        boolean wasCapital = world.isCapital(city);
        // Культура — своя у каждого владельца: прежний уносит память о своей, новый начинает с того, что
        // накопил здесь сам, когда владел городом раньше (никогда не владел — с нуля). Границы, как и при
        // любой потере культуры, не сжимаются.
        world.setCityPastCulture(city, oldOwner, world.cityCulture(city));
        world.setCityCulture(city, 0);
        BuildingRules.cityLost(world, city, newOwner);
        world.setCityOwner(city, newOwner);
        // Прежнее сопротивление кончилось вместе с прежним владельцем; кто станет сопротивляться новому,
        // решится в конце хода (OccupationRules.endTurn) — там есть генератор случайных чисел.
        boolean resists = conquest && world.rules().mood().occupation().resistance()
                && world.cityNationals(city, oldOwner) > 0;
        world.setCityResistance(city, resists ? oldOwner : World.NONE, 0, resists);
        setCulture(world, city, world.cityPastCulture(city, newOwner));
        BuildingRules.captured(world, city);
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
                BuildingRules.makeCapital(world, other);
                break;
            }
        }
        // Последним: потерявший город может выбыть, и тогда номера городов меняются.
        if (conquest) {
            VictoryRules.cityTaken(world, oldOwner, newOwner, population);
        }
    }

    /**
     * Город стирается с карты: его клетки становятся ничьими, и соседние города забирают те из них, что
     * лежат в их границах. Юниты на клетке остаются, дорога под городом тоже. Номер снесённого города
     * достаётся последнему городу мира. В мире остаются руины: взятый силой город снесён захватчиком
     * ({@link World#RUIN_RAZED}), прочий — пропал сам ({@link World#RUIN_FALLEN}).
     */
    public static void raze(World world, int city) {
        int owner = world.cityOwner(city);
        if (world.cityConquered(city)) {
            world.addRuin(world.cityTile(city), world.cityName(city), world.cityTakenFrom(city), owner,
                    world.cityLoot(city), World.RUIN_RAZED);
        } else {
            world.addRuin(world.cityTile(city), world.cityName(city), owner, World.NONE, 0, World.RUIN_FALLEN);
        }
        // Взятый город программы прежнего владельца уже не держит: она ушла при взятии.
        BuildingRules.cityLost(world, city, world.cityConquered(city) ? owner : World.NONE);
        erase(world, city);
    }

    private static void erase(World world, int city) {
        int owner = world.cityOwner(city);
        boolean wasCapital = world.isCapital(city);
        // Жители других городов, работавшие в его границах: клетки станут ничьими, и они останутся без дела.
        int last = world.cityCount() - 1;
        int[] displaced = new int[world.cityCount()];
        for (int tile = 0; tile < world.map().grid().tileCount(); tile++) {
            int worker = world.tileWorker(tile);
            if (world.tileBorderCity(tile) == city && worker != World.NONE && worker != city) {
                displaced[worker]++;
            }
        }
        displaced[city] = displaced[last];
        world.removeCity(city);
        for (int other = 0; other < world.cityCount(); other++) {
            for (int radius = 1, reach = borderRadius(world, other); radius <= reach; radius++) {
                claimBorders(world, other, radius);
            }
            for (int n = displaced[other]; n > 0; n--) {
                placeIdleCitizen(world, other);
            }
        }
        for (int other = 0; wasCapital && other < world.cityCount(); other++) {
            if (world.cityOwner(other) == owner) {
                BuildingRules.makeCapital(world, other);
                break;
            }
        }
    }

    // ---- Производство

    /**
     * Может ли город строить юнита такого типа. Как в Civ3, устаревшего строить нельзя: если городу
     * доступен тип, в который этот улучшается (или следующий по цепочке), остаётся только новый. Нужные ресурсы
     * должны дойти до города по торговой сети ({@link TradeRules#has}).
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

    /**
     * Положен ли тип юнита игроку вообще: строится в городах и доступен его цивилизации.
     * Технологию, город и устаревание не проверяет — это делает {@link #canBuild}.
     */
    public static boolean availableTo(World world, int player, int unitType) {
        UnitDef def = world.unitTypes().get(unitType);
        CivDef civ = world.playerCiv(player);
        return def.cost() > 0 && def.tags().contains(UnitRules.TAG_BUILDABLE)
                && (civ == null || def.civs().isEmpty() || def.civs().contains(civ.id()));
    }

    /** Может ли город строить тип, не глядя на устаревание: технология, ресурсы, цивилизация, берег. */
    static Build canBuildIgnoringUpgrades(World world, int city, int unitType) {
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
        // Как в Civ3: нужен каждый ресурс, и дойти он должен до самого города. Без него тип не строится, а
        // устаревание не наступает — город строит прежний (копейщика, пока нет железа для пикинёра).
        for (int resource : world.unitTypeResources(unitType)) {
            if (!TradeRules.has(world, city, resource)) {
                return Build.NEEDS_RESOURCE;
            }
        }
        return Build.OK;
    }

    /** Есть ли у клетки соседняя вода: город на ней строит корабли. */
    public static boolean atWater(World world, int tile) {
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
        int defender = bestDefender(world, city);
        if (defender != World.NONE) {
            return defender;
        }
        int cheapest = World.NONE;
        for (int type = 0; type < world.unitTypes().size(); type++) {
            if (canBuild(world, city, type) == Build.OK && (cheapest == World.NONE
                    || world.unitTypes().get(type).cost() < world.unitTypes().get(cheapest).cost())) {
                cheapest = type;
            }
        }
        return cheapest;
    }

    /**
     * Лучший сухопутный защитник, которого город может строить ({@link #canBuild}: технология, ресурсы,
     * цивилизация владельца): с наибольшей защитой, при равной — дешевле, при равной цене — первый по номеру.
     *
     * @return номер типа юнита или {@link World#NONE}, если защищаться городу некем
     */
    public static int bestDefender(World world, int city) {
        int best = World.NONE;
        for (int type = 0; type < world.unitTypes().size(); type++) {
            UnitDef def = world.unitTypes().get(type);
            if (def.defense() <= 0 || def.tags().contains(UnitRules.TAG_SEA) || def.tags().contains(UnitRules.TAG_AIR)
                    || canBuild(world, city, type) != Build.OK) {
                continue;
            }
            UnitDef current = best == World.NONE ? null : world.unitTypes().get(best);
            if (current == null || def.defense() > current.defense()
                    || def.defense() == current.defense() && def.cost() < current.cost()) {
                best = type;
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
        int cost = buildCost(world, city);
        return cost < 0 ? -1 : turnsToBuild(cost, world.cityShieldStock(city), cityShields(world, city));
    }

    /** Цена того, что город строит, — постройки или юнита; -1 — он ничего не строит. */
    public static int buildCost(World world, int city) {
        int construction = world.cityConstruction(city);
        if (construction != World.NONE) {
            return BuildingRules.cost(world, city, construction);
        }
        int build = world.cityBuild(city);
        return build == World.NONE ? -1 : world.unitTypes().get(build).cost();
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
     * следующего такого же; после готовой постройки город берётся за {@link #defaultProduction};
     * «богатство» ({@link BuildingRules#shieldsPerGold}) не достраивается — щиты уходят в казну.
     * Потом культура: постройки прибавляют её городу, и по ней раздвигаются границы.
     * Город в беспорядках ({@link MoodRules#disorder}) еду не копит, а щитов не даёт вовсе.
     */
    public static void endTurn(World world, int city) {
        // За ход могло измениться многое (ушёл гарнизон, перерезали дорогу): наместник наводит порядок.
        keepOrder(world, city);
        if (world.cityResentment(city) > 0) {
            world.setCityResentment(city, world.cityResentment(city) - 1);
        }
        // Настроение и щиты — какими были к концу хода: рост города в этот ход их уже не меняет.
        boolean disorder = MoodRules.disorder(world, city);
        int shields = cityShields(world, city);
        endTurnFood(world, city, disorder);
        endTurnProduction(world, city, shields);
        int culture = BuildingRules.cultureGain(world, city);
        if (culture > 0) {
            setCulture(world, city, world.cityCulture(city) + culture);
        }
        // Построенный юнит или постройка могли успокоить город: наместник возвращает жителей на клетки.
        keepOrder(world, city);
        // Праздник наступает и кончается со сменой хода, по настроению на её конец.
        MoodRules.updateCelebration(world, city);
    }

    /**
     * Постройка готова, когда хватает щитов; излишек переходит на то, за что город берётся следом.
     * Постройку, которую строить больше нельзя (чудо достроил другой), город бросает, щиты остаются.
     */
    private static void endTurnConstruction(World world, int city, int shields) {
        int construction = world.cityConstruction(city);
        int stock = world.cityShieldStock(city) + shields;
        int perGold = BuildingRules.shieldsPerGold(world, construction);
        if (perGold > 0) {
            // «Богатство» не достраивается: щиты уходят в казну, остаток ждёт следующего хода.
            int owner = world.cityOwner(city);
            world.setPlayerGold(owner, world.playerGold(owner) + stock / perGold);
            world.setCityShieldStock(city, stock % perGold);
            return;
        }
        boolean allowed = BuildingRules.canConstruct(world, city, construction) == BuildingRules.Construct.OK;
        int cost = BuildingRules.cost(world, city, construction);
        if (allowed && stock < cost) {
            world.setCityShieldStock(city, stock);
            return;
        }
        if (allowed) {
            BuildingRules.complete(world, city, construction);
            VictoryRules.wonderBuilt(world, world.cityOwner(city), construction);
            stock -= cost;
        }
        world.setCityBuild(city, defaultProduction(world, city));
        int next = buildCost(world, city);
        world.setCityShieldStock(city, next < 0 ? stock : Math.min(stock, next));
    }

    /**
     * Юнит готов, когда хватает щитов и в городе останется хотя бы один житель: поселенец ждёт роста
     * города, а щиты в это время не копятся сверх цены. Излишек щитов после постройки, в отличие от
     * Civ3, не пропадает, а переходит на следующего юнита — но не больше его цены.
     */
    private static void endTurnProduction(World world, int city, int shields) {
        if (world.cityConstruction(city) != World.NONE) {
            endTurnConstruction(world, city, shields);
            return;
        }
        int build = world.cityBuild(city);
        if (build != World.NONE && canBuildIgnoringUpgrades(world, city, build) == Build.NEEDS_RESOURCE) {
            // Ресурс пропал, пока юнит строился: как в Civ3, город берётся за то, что ему доступно; щиты остаются.
            build = defaultProduction(world, city);
            world.setCityBuild(city, build);
        }
        if (build == World.NONE) {
            return;
        }
        UnitDef def = world.unitTypes().get(build);
        int stock = world.cityShieldStock(city) + shields;
        if (stock >= def.cost() && world.cityPopulation(city) > def.populationCost()) {
            int unit = world.addUnit(build, world.cityOwner(city), world.cityTile(city));
            // Казармы и им подобные выпускают юнита опытнее обычного.
            int level = BuildingRules.unitLevel(world, city, build);
            if (level != world.unitLevel(unit)) {
                world.setUnitLevel(unit, level);
                world.setUnitHitPoints(unit, world.unitMaxHitPoints(unit));
            }
            stock -= def.cost();
            if (def.populationCost() > 0) {
                // Юнит той национальности, что и ушедший в него житель; уходят сперва чужие.
                world.setUnitNation(unit, world.removeCitizen(city));
                world.setCityPopulation(city, world.cityPopulation(city) - (def.populationCost() - 1));
                assignWorkers(world, city);
            }
        }
        world.setCityShieldStock(city, Math.min(stock, def.cost()));
    }

    private static void endTurnFood(World world, int city, boolean disorder) {
        int surplus = cityFoodSurplus(world, city);
        int stock = world.cityFoodStock(city) + (disorder ? Math.min(0, surplus) : surplus);
        if (stock >= growthFood(world, city) && world.cityPopulation(city) >= BuildingRules.maxPopulation(world, city)) {
            // Расти некуда (нет акведука или больницы): запас остаётся полным.
            world.setCityFoodStock(city, growthFood(world, city));
        } else if (stock >= growthFood(world, city)) {
            // Чудо вроде долголетия прибавляет за рост больше одного жителя, но не сверх предела размера.
            int grown = 1 + BuildingRules.empireFlat(world, world.cityOwner(city), Stat.GROWTH_CITIZENS);
            world.setCityPopulation(city, Math.min(world.cityPopulation(city) + grown,
                    Math.max(world.cityPopulation(city) + 1, BuildingRules.maxPopulation(world, city))));
            // Амбар оставляет городу часть запаса — долю нового порога роста.
            int kept = Math.min(100, BuildingRules.percent(world, city, Stat.FOOD_KEPT));
            world.setCityFoodStock(city, growthFood(world, city) * kept / 100);
            // Новый житель сам встаёт на лучшую свободную клетку; остальных не трогаем — разве что
            // наместнику придётся усмирять выросший город.
            for (int i = 0; i < grown; i++) {
                placeIdleCitizen(world, city);
            }
            keepOrder(world, city);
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
        if (workingCitizens(world, city) >= citizens(world, city)) {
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
            int score = score(world, city, tile);
            if (score > bestScore) {
                bestScore = score;
                best = tile;
            }
        }
        if (best != GridTopology.NO_TILE) {
            world.setTileWorker(best, city);
        }
    }

    // ---- Ускорение производства

    /**
     * Скольких жителей стоит достроить сейчас то, что город строит: по одному на каждые начатые
     * {@link MoodParams#hurryShields} недостающих щитов. Ноль — ускорять нечего или нельзя.
     */
    public static int hurryCitizens(World world, int city) {
        int perCitizen = world.rules().mood().hurryShields();
        int cost = buildCost(world, city);
        int missing = cost - world.cityShieldStock(city);
        return perCitizen <= 0 || cost < 0 || missing <= 0 ? 0 : (missing + perCitizen - 1) / perCitizen;
    }

    /**
     * Сколько золота стоит достроить сейчас то, что город строит: {@link MoodParams#hurryGold} за
     * недостающий щит, а когда в ящике щитов пусто — вдвое больше. Ноль — ускорять нечего или нельзя.
     */
    public static int hurryGold(World world, int city) {
        int perShield = world.rules().mood().hurryGold();
        int cost = buildCost(world, city);
        int missing = cost - world.cityShieldStock(city);
        return perShield <= 0 || cost < 0 || missing <= 0 ? 0
                : missing * perShield * (world.cityShieldStock(city) == 0 ? 2 : 1);
    }

    /**
     * Можно ли ускорить производство города. Способ — от формы правления владельца
     * ({@link GovernmentRules#hurry}): принудительным трудом можно отдать не больше половины жителей,
     * за золото — сколько хватит казны; при анархии нельзя вовсе. Чудеса не ускоряют, в беспорядках —
     * тоже.
     */
    public static Hurry canHurry(World world, int city) {
        if (city < 0 || city >= world.cityCount()) {
            return Hurry.NO_CITY;
        }
        GovernmentDef.Hurry method = GovernmentRules.hurry(world, world.cityOwner(city));
        MoodParams numbers = world.rules().mood();
        if (method == GovernmentDef.Hurry.NONE || method == GovernmentDef.Hurry.LABOR && numbers.hurryShields() <= 0
                || method == GovernmentDef.Hurry.GOLD && numbers.hurryGold() <= 0) {
            return Hurry.UNAVAILABLE;
        }
        int construction = world.cityConstruction(city);
        if (buildCost(world, city) < 0) {
            return Hurry.NOTHING;
        }
        if (construction != World.NONE
                && world.buildings().get(construction).kind() != BuildingDef.Kind.IMPROVEMENT) {
            return Hurry.WONDER;
        }
        if (MoodRules.disorder(world, city)) {
            return Hurry.DISORDER;
        }
        if (world.cityResisters(city) > 0) {
            return Hurry.RESISTANCE;
        }
        if (world.cityShieldStock(city) + cityShields(world, city) >= buildCost(world, city)) {
            return Hurry.NOT_NECESSARY;
        }
        if (method == GovernmentDef.Hurry.GOLD) {
            return hurryGold(world, city) > world.playerGold(world.cityOwner(city)) ? Hurry.NO_GOLD : Hurry.OK;
        }
        return hurryCitizens(world, city) * 2 > world.cityPopulation(city) ? Hurry.TOO_MANY : Hurry.OK;
    }

    /**
     * Ускоряет производство: щитов становится ровно на то, что город строит, — готово оно будет в
     * конце хода. Платит город жителями ({@link #hurryCitizens}) или владелец золотом
     * ({@link #hurryGold}) — по форме правления. Каждого отданного жителя город помнит
     * {@link MoodParams#resentmentTurns} ходов ({@link MoodRules#resentful}).
     *
     * @return {@link Hurry#OK} или причина отказа; при отказе ничего не меняется
     */
    public static Hurry hurry(World world, int city) {
        Hurry verdict = canHurry(world, city);
        if (verdict != Hurry.OK) {
            return verdict;
        }
        int owner = world.cityOwner(city);
        if (GovernmentRules.hurry(world, owner) == GovernmentDef.Hurry.GOLD) {
            world.setPlayerGold(owner, world.playerGold(owner) - hurryGold(world, city));
            world.setCityShieldStock(city, buildCost(world, city));
            return Hurry.OK;
        }
        int citizens = hurryCitizens(world, city);
        world.setCityShieldStock(city, buildCost(world, city));
        world.setCityPopulation(city, world.cityPopulation(city) - citizens);
        world.setCityResentment(city,
                world.cityResentment(city) + citizens * world.rules().mood().resentmentTurns());
        assignWorkers(world, city);
        return Hurry.OK;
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
    public static int sizeLevel(World world, int city) {
        GameRules rules = world.rules();
        int population = world.cityPopulation(city);
        return population <= rules.townMaxSize() ? 0 : population <= rules.cityMaxSize() ? 1 : 2;
    }

    /** Еда клетки за ход. Под городом — постоянная, рельеф и ресурс не важны. */
    public static int food(World world, int tile) {
        return food(world, tile, world.tileImprovements(tile));
    }

    /**
     * Еда клетки за ход, будь на ней такие улучшения (запись, как в {@link World#tileImprovements}).
     * Этим, а не своей арифметикой, считает выгоду улучшения тот, кто решает, что строить рабочим:
     * всё, что правила делают с урожаем клетки, попадает в расчёт само.
     */
    public static int food(World world, int tile, int improvements) {
        if (world.cityAt(tile) != World.NONE) {
            return world.rules().cityCenterFood();
        }
        WorldMap map = world.map();
        ResourceDef resource = map.resourceAt(tile);
        return yieldTerrain(map, tile).food() + (resource == null ? 0 : resource.food())
                + (Job.IRRIGATION.in(improvements) ? WorkRules.bonus(world, tile, Job.IRRIGATION)
                + (Job.RAILROAD.in(improvements) ? world.rules().railroadBonus() : 0) : 0);
    }

    /** Щиты клетки за ход. Под городом рельеф не важен, но ресурс и размер города прибавляют. */
    public static int shields(World world, int tile) {
        return shields(world, tile, world.tileImprovements(tile));
    }

    /** Щиты клетки за ход, будь на ней такие улучшения; см. {@link #food(World, int, int)}. */
    public static int shields(World world, int tile, int improvements) {
        WorldMap map = world.map();
        ResourceDef resource = map.resourceAt(tile);
        int bonus = resource == null ? 0 : resource.shields();
        int city = world.cityAt(tile);
        if (city != World.NONE) {
            return world.rules().cityCenterShields() + sizeLevel(world, city) + bonus;
        }
        return yieldTerrain(map, tile).shields() + bonus
                + (Job.MINE.in(improvements) ? WorkRules.bonus(world, tile, Job.MINE)
                + (Job.RAILROAD.in(improvements) ? world.rules().railroadBonus() : 0) : 0);
    }

    /** Торговля клетки за ход. Река прибавляет; под столицей — не меньше столичной. */
    public static int commerce(World world, int tile) {
        return commerce(world, tile, world.tileImprovements(tile));
    }

    /** Торговля клетки за ход, будь на ней такие улучшения; см. {@link #food(World, int, int)}. */
    public static int commerce(World world, int tile, int improvements) {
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
                + (Job.ROAD.in(improvements) ? WorkRules.bonus(world, tile, Job.ROAD) : 0);
    }

    // ---- Урожай города

    /** Еда города за ход: клетка под городом и клетки, которые обрабатывают жители. */
    public static int cityFood(World world, int city) {
        return cityYield(world, city, 0);
    }

    /** Щиты города за ход вместе с процентами построек (фабрика); в беспорядках — ноль. */
    public static int cityShields(World world, int city) {
        return MoodRules.disorder(world, city) ? 0
                : BuildingRules.boosted(world, city, Stat.SHIELDS, afterWaste(world, city));
    }

    /** Сырая торговля с клеток города — до коррупции и беспорядков (для оценки форм правления). */
    public static int rawCommerce(World world, int city) {
        return cityYield(world, city, 2);
    }

    /** Сырые щиты с клеток города — до waste, процентов построек и беспорядков. */
    public static int rawShields(World world, int city) {
        return cityYield(world, city, 1);
    }

    /** Сколько торговли город теряет на коррупцию за ход; в беспорядках торговли нет, и терять нечего. */
    public static int commerceLost(World world, int city) {
        return MoodRules.disorder(world, city) ? 0 : CorruptionRules.lostCommerce(world, city, cityYield(world, city, 2));
    }

    /** Сколько щитов город теряет на waste за ход; в беспорядках щитов нет, и терять нечего. */
    public static int shieldsLost(World world, int city) {
        return MoodRules.disorder(world, city) ? 0 : CorruptionRules.lostShields(world, city, cityYield(world, city, 1));
    }

    /** Щиты с клеток города за вычетом waste: потери считаются от сырых щитов, до процентов построек. */
    private static int afterWaste(World world, int city) {
        int raw = cityYield(world, city, 1);
        return raw - CorruptionRules.lostShields(world, city, raw);
    }

    /** Торговля с клеток города за вычетом коррупции — какой она была бы без беспорядков. */
    private static int afterCorruption(World world, int city) {
        int raw = cityYield(world, city, 2);
        return raw - CorruptionRules.lostCommerce(world, city, raw);
    }

    /** Торговля города за ход; в беспорядках — ноль, а с ней нет ни науки, ни налогов. */
    public static int cityCommerce(World world, int city) {
        return MoodRules.disorder(world, city) ? 0 : afterCorruption(world, city);
    }

    /** Колбы города за ход: доля его торговли, которую владелец отдаёт науке. */
    public static int cityScience(World world, int city) {
        return BuildingRules.boosted(world, city, Stat.SCIENCE, scienceShare(world, city));
    }

    /** Торговля города, отданная науке, до прибавок построек. */
    private static int scienceShare(World world, int city) {
        return cityCommerce(world, city) * world.playerScienceRate(world.cityOwner(city)) / 100;
    }

    /** Доля торговли на развлечения — от торговли, какой она была бы без беспорядков: по ней и судят о настроении. */
    private static int luxuryShare(World world, int city) {
        return afterCorruption(world, city) * world.playerLuxuryRate(world.cityOwner(city)) / 100;
    }

    /**
     * Развлечения города: доля его торговли и то, что дают жители, не занятые на клетках. Каждая
     * единица — счастливое лицо ({@link MoodRules}). Беспорядки этого числа не обнуляют: по нему
     * считается само настроение.
     */
    public static int cityLuxury(World world, int city) {
        int entertainers = Math.max(0, citizens(world, city) - workingCitizens(world, city));
        return BuildingRules.boosted(world, city, Stat.LUXURY,
                luxuryShare(world, city) + entertainers * world.rules().mood().entertainerLuxury());
    }

    /** Золото города в казну за ход: торговля, не ушедшая ни в науку, ни на развлечения. */
    public static int cityTaxes(World world, int city) {
        int commerce = cityCommerce(world, city);
        return commerce == 0 ? 0 : BuildingRules.boosted(world, city, Stat.TAXES,
                commerce - scienceShare(world, city) - luxuryShare(world, city));
    }

    /** Сколько еды за ход остаётся городу после того, как жители поели; отрицательное — голод. */
    public static int cityFoodSurplus(World world, int city) {
        // Сопротивляющиеся не работают и не едят.
        return cityFood(world, city) - citizens(world, city) * world.rules().foodPerCitizen();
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
            if (world.tileWorker(tile) == city) {
                sum += BuildingRules.tileBonus(world, city, tile, kind);
                sum += GovernmentRules.celebrationBonus(world, city, tile, kind);
            }
        }
        return sum;
    }
}

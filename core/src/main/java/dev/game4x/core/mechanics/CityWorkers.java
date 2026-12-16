package dev.game4x.core.mechanics;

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
 * Правила городов по Civ3: рабочая округа: какие клетки обрабатывают жители, расстановка, рост. Часть бывшего {@code CityRules}; проверки ({@code can...}) и расчёты — чистые
 * функции от состояния мира, мир меняют только перечисленные в документации методов, и вызывать их можно лишь последовательно.
 */
public final class CityWorkers {

    /** Больше клеток в рабочей округе города не бывает: квадрат 5×5. */
    public static final int MAX_WORK_AREA = 25;

    /** Вес еды, щитов и торговли, когда город сам выбирает, какие клетки обрабатывать. */
    static final int FOOD_WEIGHT = 4;

    static final int SHIELDS_WEIGHT = 2;

    static final int COMMERCE_WEIGHT = 1;

    /** На столько вырастает вес урожая, на который наместнику велено налегать. */
    static final int EMPHASIS = 4;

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
    static boolean canWork(World world, int city, int tile) {
        return world.tileOwner(tile) == world.cities().owner(city)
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
        int governor = world.cities().governor(city);
        assignWorkers(world, city, foodWeight(governor), shieldsWeight(governor), commerceWeight(governor));
        keepOrder(world, city);
    }

    static int foodWeight(int governor) {
        return FOOD_WEIGHT + ((governor & CityGovernor.FOOD) != 0 ? EMPHASIS : 0);
    }

    static int shieldsWeight(int governor) {
        return SHIELDS_WEIGHT + ((governor & CityGovernor.SHIELDS) != 0 ? EMPHASIS : 0);
    }

    static int commerceWeight(int governor) {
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
        int governor = world.cities().governor(city);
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
        int count = workArea(world, world.cities().tile(city), area);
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
        int count = workArea(world, world.cities().tile(city), area);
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

    static int bestFreeTile(World world, int city, int[] area, int count, int foodWeight, int shieldsWeight,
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
        int count = workArea(world, world.cities().tile(city), area);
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
    static int score(World world, int city, int tile) {
        int governor = world.cities().governor(city);
        return score(world, city, tile, foodWeight(governor), shieldsWeight(governor), commerceWeight(governor));
    }

    static int score(World world, int city, int tile, int foodWeight, int shieldsWeight, int commerceWeight) {
        return foodWeight * (CityYield.food(world, tile) + BuildingRules.tileBonus(world, city, tile, 0))
                + shieldsWeight * (CityYield.shields(world, tile) + BuildingRules.tileBonus(world, city, tile, 1))
                + commerceWeight * (CityYield.commerce(world, tile) + BuildingRules.tileBonus(world, city, tile, 2));
    }

    /** Жители, которыми город распоряжается: все, кроме сопротивляющихся новому владельцу. */
    public static int citizens(World world, int city) {
        return world.cities().population(city) - world.cities().resisters(city);
    }

    /** Сколько жителей города сейчас обрабатывают клетки. */
    public static int workingCitizens(World world, int city) {
        int[] area = new int[MAX_WORK_AREA];
        int count = workArea(world, world.cities().tile(city), area);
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
        int count = workArea(world, world.cities().tile(city), area);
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
        return switch (CityYield.sizeLevel(world, city)) {
            case 0 -> rules.growthFoodTown();
            case 1 -> rules.growthFoodCity();
            default -> rules.growthFoodMetropolis();
        };
    }

    private CityWorkers() {
    }
}

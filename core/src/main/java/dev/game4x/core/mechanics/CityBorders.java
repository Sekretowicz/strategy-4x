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
 * Правила городов по Civ3: культура города и границы по ней. Часть бывшего {@code CityRules}; проверки ({@code can...}) и расчёты — чистые
 * функции от состояния мира, мир меняют только перечисленные в документации методов, и вызывать их можно лишь последовательно.
 */
public final class CityBorders {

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
        return borderLevel(world.rules(), world.borderCulturePercent(world.cities().owner(city)), world.cities().culture(city));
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
        threshold = (threshold * world.borderCulturePercent(world.cities().owner(city)) + 99) / 100;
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
        int[] reach = new int[CityFounding.side(radius)];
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
        int center = world.cities().tile(city);
        int[] around = new int[CityFounding.side(radius)];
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
        for (int idle = CityWorkers.citizens(world, city) - CityWorkers.workingCitizens(world, city); claimed > 0 && idle > 0; idle--) {
            CityProduction.placeIdleCitizen(world, city);
        }
        return claimed;
    }

    /**
     * Меняет культуру города; если она перешла порог, границы раздвигаются. С потерей культуры
     * границы не сжимаются.
     */
    public static void setCulture(World world, int city, int culture) {
        int before = borderRadius(world, city);
        world.cities().setCulture(city, Math.max(0, culture));
        int after = borderRadius(world, city);
        // По шагу за раз: ближние клетки достаются раньше дальних.
        for (int radius = before + 1; radius <= after; radius++) {
            claimBorders(world, city, radius);
        }
    }

    private CityBorders() {
    }
}

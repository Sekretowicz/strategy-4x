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
 * Правила городов по Civ3: урожай клетки и города: еда, щиты, торговля, наука, налоги, роскошь. Часть бывшего {@code CityRules}; проверки ({@code can...}) и расчёты — чистые
 * функции от состояния мира, мир меняют только перечисленные в документации методов, и вызывать их можно лишь последовательно.
 */
public final class CityYield {

    /**
     * Тип рельефа, который определяет урожай клетки: покров, если он есть; иначе высота; иначе грунт.
     * Как в Civ3: лес даёт урожай леса, на чём бы ни рос.
     */
    static TerrainDef yieldTerrain(WorldMap map, int tile) {
        return map.terrainAt(tile);
    }

    /** Насколько центр города крупнее посёлка: 0 — посёлок, 1 — город, 2 — мегаполис. */
    public static int sizeLevel(World world, int city) {
        GameRules rules = world.rules();
        int population = world.cities().population(city);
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
            return world.cities().isCapital(city) ? Math.max(regular, rules.capitalCommerce()) : regular;
        }
        return yieldTerrain(map, tile).commerce() + bonus
                + (Job.ROAD.in(improvements) ? WorkRules.bonus(world, tile, Job.ROAD) : 0);
    }

    /** Еда города за ход: клетка под городом и клетки, которые обрабатывают жители. */
    public static int cityFood(World world, int city) {
        return cityYield(world, city, 0);
    }

    /** Щиты города за ход вместе с процентами построек (фабрика); в беспорядках — ноль. */
    public static int cityShields(World world, int city) {
        return MoodRules.disorder(world, city) ? 0
                : BuildingRules.boosted(world, city, Stat.SHIELDS, cityYield(world, city, 1));
    }

    /** Торговля города за ход; в беспорядках — ноль, а с ней нет ни науки, ни налогов. */
    public static int cityCommerce(World world, int city) {
        return MoodRules.disorder(world, city) ? 0 : cityYield(world, city, 2);
    }

    /** Колбы города за ход: доля его торговли, которую владелец отдаёт науке. */
    public static int cityScience(World world, int city) {
        return BuildingRules.boosted(world, city, Stat.SCIENCE, scienceShare(world, city));
    }

    /** Торговля города, отданная науке, до прибавок построек. */
    static int scienceShare(World world, int city) {
        return cityCommerce(world, city) * world.players().playerScienceRate(world.cities().owner(city)) / 100;
    }

    /** Доля торговли на развлечения — от торговли, какой она была бы без беспорядков: по ней и судят о настроении. */
    static int luxuryShare(World world, int city) {
        return cityYield(world, city, 2) * world.players().playerLuxuryRate(world.cities().owner(city)) / 100;
    }

    /**
     * Развлечения города: доля его торговли и то, что дают жители, не занятые на клетках. Каждая
     * единица — счастливое лицо ({@link MoodRules}). Беспорядки этого числа не обнуляют: по нему
     * считается само настроение.
     */
    public static int cityLuxury(World world, int city) {
        int entertainers = Math.max(0, CityWorkers.citizens(world, city) - CityWorkers.workingCitizens(world, city));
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
        return cityFood(world, city) - CityWorkers.citizens(world, city) * world.rules().foodPerCitizen();
    }

    static int cityYield(World world, int city, int kind) {
        int[] area = new int[CityWorkers.MAX_WORK_AREA];
        int count = CityWorkers.workArea(world, world.cities().tile(city), area);
        int sum = 0;
        for (int i = 0; i < count; i++) {
            int tile = area[i];
            if (tile == world.cities().tile(city) || world.tileWorker(tile) == city) {
                sum += kind == 0 ? food(world, tile) : kind == 1 ? shields(world, tile) : commerce(world, tile);
            }
            if (world.tileWorker(tile) == city) {
                sum += BuildingRules.tileBonus(world, city, tile, kind);
            }
        }
        return sum;
    }

    private CityYield() {
    }
}

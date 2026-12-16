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
 * Правила городов по Civ3: ускорение производства за золото и жителей. Часть бывшего {@code CityRules}; проверки ({@code can...}) и расчёты — чистые
 * функции от состояния мира, мир меняют только перечисленные в документации методов, и вызывать их можно лишь последовательно.
 */
public final class CityHurry {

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

    /**
     * Скольких жителей стоит достроить сейчас то, что город строит: по одному на каждые начатые
     * {@link MoodParams#hurryShields} недостающих щитов. Ноль — ускорять нечего или нельзя.
     */
    public static int hurryCitizens(World world, int city) {
        int perCitizen = world.rules().mood().hurryShields();
        int cost = CityProduction.buildCost(world, city);
        int missing = cost - world.cities().shieldStock(city);
        return perCitizen <= 0 || cost < 0 || missing <= 0 ? 0 : (missing + perCitizen - 1) / perCitizen;
    }

    /**
     * Сколько золота стоит достроить сейчас то, что город строит: {@link MoodParams#hurryGold} за
     * недостающий щит, а когда в ящике щитов пусто — вдвое больше. Ноль — ускорять нечего или нельзя.
     */
    public static int hurryGold(World world, int city) {
        int perShield = world.rules().mood().hurryGold();
        int cost = CityProduction.buildCost(world, city);
        int missing = cost - world.cities().shieldStock(city);
        return perShield <= 0 || cost < 0 || missing <= 0 ? 0
                : missing * perShield * (world.cities().shieldStock(city) == 0 ? 2 : 1);
    }

    /**
     * Можно ли ускорить производство города. Способ — от формы правления владельца
     * ({@link GovernmentRules#hurry}): принудительным трудом можно отдать не больше половины жителей,
     * за золото — сколько хватит казны; при анархии нельзя вовсе. Чудеса не ускоряют, в беспорядках —
     * тоже.
     */
    public static Hurry canHurry(World world, int city) {
        if (city < 0 || city >= world.cities().count()) {
            return Hurry.NO_CITY;
        }
        GovernmentDef.Hurry method = GovernmentRules.hurry(world, world.cities().owner(city));
        MoodParams numbers = world.rules().mood();
        if (method == GovernmentDef.Hurry.NONE || method == GovernmentDef.Hurry.LABOR && numbers.hurryShields() <= 0
                || method == GovernmentDef.Hurry.GOLD && numbers.hurryGold() <= 0) {
            return Hurry.UNAVAILABLE;
        }
        int construction = world.cities().construction(city);
        if (CityProduction.buildCost(world, city) < 0) {
            return Hurry.NOTHING;
        }
        if (construction != World.NONE
                && world.buildings().get(construction).kind() != BuildingDef.Kind.IMPROVEMENT) {
            return Hurry.WONDER;
        }
        if (MoodRules.disorder(world, city)) {
            return Hurry.DISORDER;
        }
        if (world.cities().resisters(city) > 0) {
            return Hurry.RESISTANCE;
        }
        if (world.cities().shieldStock(city) + CityYield.cityShields(world, city) >= CityProduction.buildCost(world, city)) {
            return Hurry.NOT_NECESSARY;
        }
        if (method == GovernmentDef.Hurry.GOLD) {
            return hurryGold(world, city) > world.players().playerGold(world.cities().owner(city)) ? Hurry.NO_GOLD : Hurry.OK;
        }
        return hurryCitizens(world, city) * 2 > world.cities().population(city) ? Hurry.TOO_MANY : Hurry.OK;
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
        int owner = world.cities().owner(city);
        if (GovernmentRules.hurry(world, owner) == GovernmentDef.Hurry.GOLD) {
            world.players().setPlayerGold(owner, world.players().playerGold(owner) - hurryGold(world, city));
            world.cities().setShieldStock(city, CityProduction.buildCost(world, city));
            return Hurry.OK;
        }
        int citizens = hurryCitizens(world, city);
        world.cities().setShieldStock(city, CityProduction.buildCost(world, city));
        world.cities().setPopulation(city, world.cities().population(city) - citizens);
        world.cities().setResentment(city,
                world.cities().resentment(city) + citizens * world.rules().mood().resentmentTurns());
        CityWorkers.assignWorkers(world, city);
        return Hurry.OK;
    }

    private CityHurry() {
    }
}

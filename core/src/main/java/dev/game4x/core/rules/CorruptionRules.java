package dev.game4x.core.rules;

import dev.game4x.core.data.BuildingDef;
import dev.game4x.core.data.CivDef;
import dev.game4x.core.data.GovernmentDef;
import dev.game4x.core.effect.Modifier;
import dev.game4x.core.effect.Stat;
import dev.game4x.core.diplomacy.DiplomacyRules;
import dev.game4x.core.grid.GridTopology;
import dev.game4x.core.world.World;
import dev.game4x.corruption.Breakdown;
import dev.game4x.corruption.Model;
import dev.game4x.corruption.Table;
import dev.game4x.corruption.Weights;

/**
 * Коррупция и waste: потерянная торговля и потерянные щиты города. Математика — в модуле {@code corruption}
 * (числа в числа); здесь только сбор входных чисел из мира: расстояние до ближайшего дворца, число городов державы,
 * её военная сила, действие построек города. Состояния не хранит: считается из мира в тот же миг, что и его причина.
 *
 * <p>Нет форм правления в правилах — нет и коррупции (правила без правлений, тесты). Набор чисел — по имени у формы
 * правления ({@link GovernmentDef#corruption()}), таблица — {@code data/corruption/presets.json}.
 *
 * <p>Центр отсчёта — дворец или любое чудо с меткой {@link BuildingDef#TAG_SECOND_PALACE} (Forbidden Palace,
 * Secret Police HQ). Дворцы и суды снимают потери в своём городе постройками с {@link Stat#CORRUPTION} и
 * {@link Stat#CORRUPTION_CAP}, особого случая для столицы нет. Чудеса против коррупции у державы повышают её
 * оптимальное число городов (Gp оригинала) — но ранга, от которого в оригинале растёт плата, у нас нет вовсе.
 *
 * <p>Праздник города ({@code World.cityCelebrating}) сокращает только waste, не коррупцию (см. {@link #wasteBp}).
 * Остаётся сделать: кэш расстояний до дворца (сейчас считается на каждый запрос города).
 */
public final class CorruptionRules {

    private static final Table TABLE = Table.standard();

    private CorruptionRules() {
    }

    /** Набор чисел державы по её форме правления; без форм правления — {@link Weights#NONE}. */
    public static Weights weights(World world, int player) {
        GovernmentDef government = GovernmentRules.of(world, player);
        return government == null ? Weights.NONE : TABLE.preset(government.corruption());
    }

    /** Доля потерь торговли (коррупции) города в десятитысячных (10000 = всё). Расстояния, размер державы и армия — из мира. */
    public static int bp(World world, int city) {
        return breakdown(world, city, false, false).total();
    }

    /**
     * Доля потерянных щитов (waste) города. От коррупции отличается только праздником: у празднующего города плата за
     * расстояние ниже, а оптимальное число городов державы выше ({@link Weights#celebrationDistancePercent},
     * {@link Weights#celebrationNoptPm}) — как в Civ3, где праздник сокращает только waste.
     */
    public static int wasteBp(World world, int city) {
        return breakdown(world, city, false, true).total();
    }

    /** Потерянная торговля города из сырой. */
    public static int lostCommerce(World world, int city, int raw) {
        return Model.lost(raw, bp(world, city));
    }

    /** Потерянные щиты города из сырых. */
    public static int lostShields(World world, int city, int raw) {
        return Model.lost(raw, wasteBp(world, city));
    }

    /** Разбивка потерь города для экрана: слагаемые, потолок, итог и слово уровня. */
    public static Breakdown breakdown(World world, int city) {
        return breakdown(world, city, true, false);
    }

    private static Breakdown breakdown(World world, int city, boolean withLevel, boolean waste) {
        int owner = world.cityOwner(city);
        Weights weights = weights(world, owner);
        if (weights == Weights.NONE || weights.capBp() == 0) {
            return new Breakdown(0, 0, 0, 0, 0, 0, 0, TABLE.levelOf(0));
        }
        GridTopology grid = world.map().grid();
        int maxDistance = grid.corruptionMaxDistance();
        int distance = distanceToPalace(world, city, maxDistance);
        int cities = world.cityCountOf(owner);
        // OCN мира с поправкой на уровень сложности (L в формуле Civ3).
        int ocn = (int) ((long) world.rules().optimalCities() * world.rules().optimalCitiesPercent() / 100);
        boolean celebrating = waste && world.cityCelebrating(city);
        int nopt = ocn <= 0 ? Math.max(1, cities)
                : Model.nopt(weights, ocn, bonusPm(world, owner) + (celebrating ? weights.celebrationNoptPm() : 0),
                        wonders(world, owner));
        int distancePercent = celebrating ? weights.celebrationDistancePercent() : 100;
        // Оптимума нет в правилах — платы за размер нет, а армия меряется по числу городов.
        int sizeCities = ocn <= 0 ? 0 : cities;
        long armyFree = Model.armyFree(weights, cities);
        int reduction = -BuildingRules.percent(world, city, Stat.CORRUPTION) * 100;
        int capReduction = -BuildingRules.percent(world, city, Stat.CORRUPTION_CAP) * 100;
        boolean inNetwork = TradeRules.connected(world, city);
        if (!withLevel) {
            int total = Model.totalBp(weights, distance, maxDistance, inNetwork, sizeCities, nopt,
                    world.armyUnits(owner), armyFree, reduction, capReduction, distancePercent);
            return new Breakdown(0, 0, 0, 0, 0, 0, total, "");
        }
        return Breakdown.of(weights, TABLE, distance, maxDistance, inNetwork, sizeCities, nopt,
                world.armyUnits(owner), armyFree, reduction, capReduction, distancePercent);
    }

    /**
     * Расстояние от города до ближайшего центра державы — дворца или чуда с меткой второго дворца; без дворца — наибольшее
     * (потери от расстояния полные).
     */
    static int distanceToPalace(World world, int city, int maxDistance) {
        int owner = world.cityOwner(city);
        GridTopology grid = world.map().grid();
        int tile = world.cityTile(city);
        int best = Integer.MAX_VALUE;
        int capital = DiplomacyRules.capital(world, owner);
        if (capital != World.NONE) {
            best = grid.corruptionDistance(tile, world.cityTile(capital));
        }
        for (int building = 0; building < world.buildings().size() && best > 0; building++) {
            if (world.buildings().get(building).tags().contains(BuildingDef.TAG_SECOND_PALACE)) {
                int home = BuildingRules.cityWith(world, owner, building);
                if (home != World.NONE) {
                    best = Math.min(best, grid.corruptionDistance(tile, world.cityTile(home)));
                }
            }
        }
        return best == Integer.MAX_VALUE ? maxDistance : best;
    }

    /** Сколько действующих чудес против коррупции у державы (Gp оригинала поднимает оптимум городов). */
    static int wonders(World world, int player) {
        int count = 0;
        for (int building = 0; building < world.buildings().size(); building++) {
            if (world.buildings().get(building).tags().contains(BuildingDef.TAG_SECOND_PALACE)
                    && BuildingRules.cityWith(world, player, building) != World.NONE) {
                count++;
            }
        }
        return count;
    }

    /** Прибавка к оптимальному числу городов от черт цивилизации, в тысячных (торговые — 250). */
    static int bonusPm(World world, int player) {
        CivDef civ = world.playerCiv(player);
        int percent = 0;
        if (civ != null && civ.modifiers() != null) {
            for (Modifier modifier : civ.modifiers()) {
                if (modifier.stat() == Stat.CORRUPTION_OCN) {
                    percent += modifier.percent();
                }
            }
        }
        return percent * 10;
    }
}

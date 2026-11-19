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
        refresh(world);
        int distance = world.cityCorruptionDistance(city) < 0 ? maxDistance : world.cityCorruptionDistance(city);
        int cities = world.cityCountOf(owner);
        // OCN мира с поправкой на уровень сложности (L в формуле Civ3).
        int ocn = (int) ((long) world.rules().optimalCities() * world.rules().optimalCitiesPercent() / 100);
        boolean celebrating = waste && world.cityCelebrating(city);
        int nopt = ocn <= 0 ? Math.max(1, cities)
                : Model.nopt(weights, ocn, bonusPm(world, owner) + (celebrating ? weights.celebrationNoptPm() : 0),
                        world.playerCorruptionWonders(owner));
        int distancePercent = celebrating ? weights.celebrationDistancePercent() : 100;
        // Оптимума нет в правилах — платы за размер нет, а армия меряется по числу городов.
        int sizeCities = ocn <= 0 ? 0 : cities;
        long armyFree = Model.armyFree(weights, cities);
        int reduction = world.cityCorruptionReduction(city);
        int capReduction = world.cityCorruptionCapReduction(city);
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
     * Пересчитывает кэш коррупции мира, когда он устарел ({@code World.corruptionStale}): расстояние каждого города до
     * ближайшего центра державы — дворца или чуда с меткой второго дворца, действие построек города
     * ({@link Stat#CORRUPTION}, {@link Stat#CORRUPTION_CAP}) и число чудес против коррупции у каждой державы. Без кэша эти
     * числа считались бы заново на каждый запрос торговли или щитов города.
     */
    private static void refresh(World world) {
        if (!world.corruptionStale()) {
            return;
        }
        GridTopology grid = world.map().grid();
        int cities = world.cityCount();
        int players = world.playerCount() + 1;
        int[] distance = new int[Math.max(1, cities)];
        int[] reduction = new int[Math.max(1, cities)];
        int[] capReduction = new int[Math.max(1, cities)];
        int[] wonders = new int[players];
        int[] centers = new int[Math.max(1, cities)];
        for (int player = 0; player < players; player++) {
            int count = 0;
            int capital = DiplomacyRules.capital(world, player);
            if (capital != World.NONE) {
                centers[count++] = capital;
            }
            for (int building = 0; building < world.buildings().size(); building++) {
                if (world.buildings().get(building).tags().contains(BuildingDef.TAG_SECOND_PALACE)) {
                    int home = BuildingRules.cityWith(world, player, building);
                    if (home != World.NONE) {
                        wonders[player]++;
                        centers[count++] = home;
                    }
                }
            }
            for (int city = 0; city < cities; city++) {
                if (world.cityOwner(city) != player) {
                    continue;
                }
                int best = -1;
                for (int i = 0; i < count; i++) {
                    int d = grid.corruptionDistance(world.cityTile(city), world.cityTile(centers[i]));
                    best = best < 0 ? d : Math.min(best, d);
                }
                distance[city] = best;
                reduction[city] = -BuildingRules.percent(world, city, Stat.CORRUPTION) * 100;
                capReduction[city] = -BuildingRules.percent(world, city, Stat.CORRUPTION_CAP) * 100;
            }
        }
        world.setCorruptionCache(distance, reduction, capReduction, wonders);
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

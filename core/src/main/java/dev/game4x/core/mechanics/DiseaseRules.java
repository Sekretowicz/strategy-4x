package dev.game4x.core.mechanics;

import dev.game4x.core.data.DiseaseParams;
import dev.game4x.core.data.TechDef;
import dev.game4x.core.data.TerrainDef;
import dev.game4x.core.data.UnitDef;
import dev.game4x.core.world.World;
import dev.game4x.core.world.WorldMap;

import java.util.random.RandomGenerator;

/**
 * Болезни от рельефа, как в Civ3: джунгли, болото и пойма ({@link TerrainDef#diseasePercent()}) убивают жителей
 * городов, в чьей округе лежат, обрабатываются они или нет, и юнитов, простоявших на них ход. Пойма перестаёт
 * болеть у игрока, знающего технологию с {@link TechDef#TAG_CURES_DISEASE}; джунгли и болото — только когда рабочие
 * их расчистят. Формулы оригинала нет: шанс клетки — {@link DiseaseParams#chancePerMille()} × сила / 100.
 * <ul>
 *   <li>город крупнее одного жителя бросает раз за ход на сумму шансов клеток округи (с собственной) ×
 *       {@link DiseaseParams#cityPercent()}; неудача — минус один житель (сопротивляющиеся первыми);</li>
 *   <li>военный юнит (с атакой или защитой) вне города, простоявший весь ход (очки движения целы), бросает на
 *       свою клетку ×
 *       {@link DiseaseParams#unitPercent()}; неудача — юнит погиб.</li>
 * </ul>
 * Звать до {@link UnitTurn#endTurn}: там юнитам возвращаются очки движения.
 */
public final class DiseaseRules {

    /** Знаменатель броска: тысячные шанса × проценты силы × проценты множителя. */
    private static final long ROLL = 1000L * 100 * 100;

    private DiseaseRules() {
    }

    /** Болезни за ход: города по номеру, затем юниты по номеру. */
    public static void endTurn(World world, RandomGenerator random) {
        DiseaseParams params = world.rules().disease();
        if (params.chancePerMille() == 0) {
            return;
        }
        boolean[] cured = cured(world);
        int[] area = new int[CityWorkers.MAX_WORK_AREA];
        for (int city = 0; city < world.cities().count(); city++) {
            if (world.cities().population(city) <= 1) {
                continue;
            }
            int owner = world.cities().owner(city);
            int count = CityWorkers.workArea(world, world.cities().tile(city), area);
            long strength = 0;
            for (int i = 0; i < count; i++) {
                strength += strength(world, area[i], cured[owner]);
            }
            if (strength > 0 && strikes(random, params.chancePerMille() * strength * params.cityPercent())) {
                world.cities().setPopulation(city, world.cities().population(city) - 1);
                CityWorkers.assignWorkers(world, city);
                world.events().diseaseStruck(city);
            }
        }
        for (int unit = 0; unit < world.units().slots(); unit++) {
            if (!world.units().exists(unit) || !stoodStill(world, unit)) {
                continue;
            }
            int tile = world.units().tile(unit);
            if (world.cityAt(tile) != World.NONE) {
                continue;
            }
            long strength = strength(world, tile, cured[world.units().owner(unit)]);
            if (strength > 0 && strikes(random, params.chancePerMille() * strength * params.unitPercent())) {
                world.events().unitDiseased(unit);
                world.removeUnit(unit);
            }
        }
    }

    /**
     * Сила болезни клетки для игрока: наибольшая из её грунта, высоты и покрова; болезнь, которую лечит технология,
     * не считается у знающего её.
     */
    public static int strength(World world, int tile, boolean cured) {
        WorldMap map = world.map();
        int strength = strength(map.groundAt(tile), cured);
        TerrainDef relief = map.reliefAt(tile);
        if (relief != null) {
            strength = Math.max(strength, strength(relief, cured));
        }
        TerrainDef cover = map.coverAt(tile);
        if (cover != null) {
            strength = Math.max(strength, strength(cover, cured));
        }
        return strength;
    }

    private static int strength(TerrainDef terrain, boolean cured) {
        return cured && terrain.tags().contains(TerrainDef.TAG_CURABLE_DISEASE) ? 0 : terrain.diseasePercent();
    }

    /** Знает ли игрок технологию, лечащую болезнь; номер варваров — последний, они её не знают. */
    private static boolean[] cured(World world) {
        boolean[] cured = new boolean[world.playerCount() + 1];
        for (int tech = 0; tech < world.techs().size(); tech++) {
            if (world.techs().get(tech).tags().contains(TechDef.TAG_CURES_DISEASE)) {
                for (int player = 0; player < world.playerCount(); player++) {
                    cured[player] |= world.players().knows(player, tech);
                }
            }
        }
        return cured;
    }

    /**
     * Военный юнит простоял весь ход на клетке: не тратил очков движения. Невоенные (без атаки и защиты: рабочие,
     * поселенцы) не болеют — иначе гибли бы рабочие, расчищающие джунгли.
     */
    private static boolean stoodStill(World world, int unit) {
        UnitDef def = world.units().def(unit);
        return (def.attack() > 0 || def.defense() > 0) && world.units().moves(unit) >= UnitMovement.fullMoves(world, unit);
    }

    private static boolean strikes(RandomGenerator random, long chance) {
        return random.nextLong(ROLL) < chance;
    }
}

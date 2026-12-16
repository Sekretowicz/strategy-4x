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
 * Правила городов по Civ3: захват, передача по сделке, переход, грабёж и разрушение города. Часть бывшего {@code CityRules}; проверки ({@code can...}) и расчёты — чистые
 * функции от состояния мира, мир меняют только перечисленные в документации методов, и вызывать их можно лишь последовательно.
 */
public final class CityTransfer {

    /**
     * Город переходит к другому игроку: с территорией, жителями и запасом еды. Накопленные щиты
     * пропадают, строить он начинает заново; часть построек гибнет ({@link BuildingRules#captured}).
     * Культура, как в Civ3, у каждого владельца своя: новый начинает с нуля, а город помнит, сколько
     * накопил прежний, и отдаёт ему это, если тот вернёт город. Если это была столица, столицей прежнего владельца становится самый старый из оставшихся у него
     * городов.
     */
    public static void capture(World world, int city, int newOwner) {
        if (world.rules().mood().occupation().active() && world.cities().population(city) <= 1) {
            destroy(world, city, newOwner);
            return;
        }
        transfer(world, city, newOwner, true);
    }

    /**
     * Город в одного жителя захвата не переживает — так в Civ3: он разрушается, захватчик получает свою долю
     * казны, а в мире остаются руины ({@link World#addRuin}). Действует в правилах с последствиями захвата.
     */
    static void destroy(World world, int city, int newOwner) {
        int oldOwner = world.cities().owner(city);
        int population = world.cities().population(city);
        int gold = plunder(world, city);
        world.players().setPlayerGold(oldOwner, world.players().playerGold(oldOwner) - gold);
        world.players().setPlayerGold(newOwner, world.players().playerGold(newOwner) + gold);
        world.addRuin(world.cities().tile(city), world.cities().name(city), oldOwner, newOwner, gold, World.RUIN_DESTROYED);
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
        int tile = world.cities().tile(city);
        int oldOwner = world.cities().owner(city);
        int capital = DiplomacyRules.capital(world, oldOwner);
        int home = capital == World.NONE || capital == city ? World.NONE : world.cities().tile(capital);
        for (int unit = world.units().firstAt(tile); unit != World.NONE; unit = world.units().firstAt(tile)) {
            if (home == World.NONE || world.units().owner(unit) != oldOwner) {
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
        long worth = (long) world.cities().population(city) * (citizen == 0 ? 10 : citizen);
        for (int building = 0; building < world.buildings().size(); building++) {
            worth += world.cities().hasBuilding(city, building) ? Math.max(0, world.buildings().get(building).cost()) : 0;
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
        int tile = world.cities().tile(city);
        for (int unit = world.units().firstAt(tile); unit != World.NONE; unit = world.units().firstAt(tile)) {
            world.removeUnit(unit);
        }
        transfer(world, city, newOwner, false);
        int defender = CityProduction.bestDefender(world, city);
        if (defender != World.NONE) {
            world.addUnit(defender, newOwner, world.cities().tile(city));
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
        int owner = world.cities().owner(city);
        long citizens = 0;
        for (int other = 0; other < world.cities().count(); other++) {
            citizens += world.cities().owner(other) == owner ? world.cities().population(other) : 0;
        }
        return (int) ((long) world.players().playerGold(owner) * world.cities().population(city) / (citizens + 1));
    }

    static void transfer(World world, int city, int newOwner, boolean conquest) {
        int oldOwner = world.cities().owner(city);
        world.cities().setLoot(city, World.NONE, World.NONE);
        if (conquest) {
            int gold = plunder(world, city);
            world.players().setPlayerGold(oldOwner, world.players().playerGold(oldOwner) - gold);
            world.players().setPlayerGold(newOwner, world.players().playerGold(newOwner) + gold);
            world.cities().setLoot(city, gold, oldOwner);
            WarRules.cityCaptured(world, newOwner, oldOwner);
        }
        int population = world.cities().population(city);
        boolean wasCapital = world.cities().isCapital(city);
        // Культура — своя у каждого владельца: прежний уносит память о своей, новый начинает с того, что
        // накопил здесь сам, когда владел городом раньше (никогда не владел — с нуля). Границы, как и при
        // любой потере культуры, не сжимаются.
        world.cities().setPastCulture(city, oldOwner, world.cities().culture(city));
        world.cities().setCulture(city, 0);
        BuildingRules.cityLost(world, city, newOwner);
        world.setCityOwner(city, newOwner);
        // Прежнее сопротивление кончилось вместе с прежним владельцем; кто станет сопротивляться новому,
        // решится в конце хода (OccupationRules.endTurn) — там есть генератор случайных чисел.
        boolean resists = conquest && world.rules().mood().occupation().resistance()
                && world.cities().nationals(city, oldOwner) > 0;
        world.cities().setResistance(city, resists ? oldOwner : World.NONE, 0, resists);
        CityBorders.setCulture(world, city, world.cities().pastCulture(city, newOwner));
        BuildingRules.captured(world, city);
        world.cities().setShieldStock(city, 0);
        world.cities().setBuild(city, CityProduction.defaultProduction(world, city));
        // Соседние города прежнего владельца теряют клетки, ушедшие вместе с городом.
        int tiles = world.map().grid().tileCount();
        for (int tile = 0; tile < tiles; tile++) {
            int worker = world.tileWorker(tile);
            if (world.tileBorderCity(tile) == city && worker != World.NONE && worker != city) {
                world.setTileWorker(tile, World.NONE);
                CityWorkers.assignWorkers(world, worker);
            }
        }
        CityWorkers.assignWorkers(world, city);
        for (int other = 0; wasCapital && other < world.cities().count(); other++) {
            if (world.cities().owner(other) == oldOwner) {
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
        int owner = world.cities().owner(city);
        if (world.cities().conquered(city)) {
            world.addRuin(world.cities().tile(city), world.cities().name(city), world.cities().takenFrom(city), owner,
                    world.cities().loot(city), World.RUIN_RAZED);
        } else {
            world.addRuin(world.cities().tile(city), world.cities().name(city), owner, World.NONE, 0, World.RUIN_FALLEN);
        }
        // Взятый город программы прежнего владельца уже не держит: она ушла при взятии.
        BuildingRules.cityLost(world, city, world.cities().conquered(city) ? owner : World.NONE);
        erase(world, city);
    }

    static void erase(World world, int city) {
        int owner = world.cities().owner(city);
        boolean wasCapital = world.cities().isCapital(city);
        // Жители других городов, работавшие в его границах: клетки станут ничьими, и они останутся без дела.
        int last = world.cities().count() - 1;
        int[] displaced = new int[world.cities().count()];
        for (int tile = 0; tile < world.map().grid().tileCount(); tile++) {
            int worker = world.tileWorker(tile);
            if (world.tileBorderCity(tile) == city && worker != World.NONE && worker != city) {
                displaced[worker]++;
            }
        }
        displaced[city] = displaced[last];
        world.removeCity(city);
        for (int other = 0; other < world.cities().count(); other++) {
            for (int radius = 1, reach = CityBorders.borderRadius(world, other); radius <= reach; radius++) {
                CityBorders.claimBorders(world, other, radius);
            }
            for (int n = displaced[other]; n > 0; n--) {
                CityProduction.placeIdleCitizen(world, other);
            }
        }
        for (int other = 0; wasCapital && other < world.cities().count(); other++) {
            if (world.cities().owner(other) == owner) {
                BuildingRules.makeCapital(world, other);
                break;
            }
        }
    }

    private CityTransfer() {
    }
}

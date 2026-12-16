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
 * Правила городов по Civ3: основание города: где можно, имя, первый город. Часть бывшего {@code CityRules}; проверки ({@code can...}) и расчёты — чистые
 * функции от состояния мира, мир меняют только перечисленные в документации методов, и вызывать их можно лишь последовательно.
 */
public final class CityFounding {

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
            for (int city = 0; city < world.cities().count(); city++) {
                if (grid.distance(tile, world.cities().tile(city)) < minDistance) {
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
        for (int city = 0; city < world.cities().count(); city++) {
            int center = world.cities().tile(city);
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
        world.players().countCityFounded(player);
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
        CivDef civ = world.players().playerCiv(player);
        int founded = world.players().playerCitiesFounded(player);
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
    static boolean cityNamed(World world, String name) {
        for (int city = 0; city < world.cities().count(); city++) {
            if (name.equals(world.cities().name(city))) {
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
        CityBorders.claimBorders(world, city, world.rules().borderRadius());
        CityWorkers.assignWorkers(world, city);
        world.cities().setBuild(city, CityProduction.defaultProduction(world, city));
        return city;
    }

    static int side(int radius) {
        return (2 * radius + 1) * (2 * radius + 1);
    }

    private CityFounding() {
    }
}

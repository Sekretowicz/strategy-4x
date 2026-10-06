package dev.game4x.desktop;

import dev.game4x.assets.civ3.Civ3Install;
import dev.game4x.civ3.BiqFile;
import dev.game4x.civ3.Civ3Scenario;
import dev.game4x.core.data.TerrainAxis;
import dev.game4x.core.data.TerrainDef;
import dev.game4x.core.grid.DiamondGrid;
import dev.game4x.core.mapgen.MapGenParams;
import dev.game4x.core.mapgen.MapGenerator;
import dev.game4x.core.world.WorldMap;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Карты из генератора ядра для прототипа. Типы рельефа берутся из стандартных правил Civ3,
 * а без установленной игры — условные.
 */
final class GeneratedMap {

    private final List<TerrainDef> terrainTypes;

    GeneratedMap(Optional<Civ3Install> civ3) {
        this.terrainTypes = terrainTypes(civ3);
    }

    /**
     * @param width  ширина в координатах сетки; нечётная округляется вниз до чётной
     * @param height при завороте по Y нечётная тоже округляется вниз до чётной
     * @throws IllegalArgumentException если параметры невыполнимы на карте такого размера
     */
    WorldMap create(int width, int height, boolean wrapX, boolean wrapY, MapGenParams params) {
        DiamondGrid grid = new DiamondGrid(width / 2 * 2, wrapY ? height / 2 * 2 : height, wrapX, wrapY);
        return MapGenerator.generate(grid, params, terrainTypes);
    }

    private static List<TerrainDef> terrainTypes(Optional<Civ3Install> civ3) {
        Optional<Path> rules = civ3.map(install -> install.root().resolve("Conquests").resolve("conquests.biq"))
                .filter(Files::isRegularFile);
        if (rules.isPresent()) {
            return Civ3Scenario.terrainTypes(BiqFile.read(rules.get()));
        }
        // Без Civ3 взять числа негде: рельеф условный, только чтобы карта собралась.
        List<TerrainDef> stub = new ArrayList<>();
        for (String id : List.of("desert", "plains", "grassland", "tundra", "flood_plain", "hills", "mountains",
                "forest", "jungle", "marsh")) {
            stub.add(new TerrainDef(id, TerrainAxis.ofStandardId(id), id, 1, false, 0, 0, 0, 0, Set.of()));
        }
        for (String id : List.of("coast", "sea", "ocean")) {
            stub.add(new TerrainDef(id, TerrainAxis.ofStandardId(id), id, 1, false, 0, 0, 0, 0, Set.of(TerrainDef.TAG_WATER)));
        }
        return stub;
    }
}

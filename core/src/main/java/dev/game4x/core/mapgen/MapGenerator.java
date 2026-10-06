package dev.game4x.core.mapgen;

import dev.game4x.core.data.ResourceDef;
import dev.game4x.core.data.TerrainDef;
import dev.game4x.core.grid.GridTopology;
import dev.game4x.core.world.Rivers;
import dev.game4x.core.world.WorldMap;

import java.util.List;

/**
 * Генератор карты: чистая функция «сетка + параметры → карта». Случайность только из
 * {@link MapGenParams#seed()}; результат не зависит ни от числа потоков, ни от машины.
 *
 * <p>Фазы: {@link LandShaper} решает, где суша (континенты, острова, внутренние воды),
 * {@link TerrainPainter} назначает рельеф и прокладывает реки ({@link RiverCarver}),
 * {@link ResourcePlacer} раскладывает ресурсы, {@link StartPlacer} выбирает стартовые позиции.
 */
public final class MapGenerator {

    private MapGenerator() {
    }

    /**
     * @param terrainTypes типы рельефа, из которых собирается карта; нужны id desert, plains, grassland,
     *                     tundra, flood_plain, hills, mountains, forest, jungle, marsh, coast, sea, ocean
     * @throws IllegalArgumentException если параметры невыполнимы на такой сетке
     *                                  (например, слишком много континентов для её размера)
     */
    public static WorldMap generate(GridTopology grid, MapGenParams params, List<TerrainDef> terrainTypes) {
        return generate(grid, params, terrainTypes, List.of(), true);
    }

    /** @param parallel считать ли независимые по клеткам шаги в несколько потоков; на результат не влияет */
    public static WorldMap generate(GridTopology grid, MapGenParams params, List<TerrainDef> terrainTypes,
                                    boolean parallel) {
        return generate(grid, params, terrainTypes, List.of(), parallel);
    }

    /**
     * @param resourceTypes ресурсы, которые раскладываются по карте; с пустым списком ресурсов не будет
     */
    public static WorldMap generate(GridTopology grid, MapGenParams params, List<TerrainDef> terrainTypes,
                                    List<ResourceDef> resourceTypes, boolean parallel) {
        PositionNoise noise = new PositionNoise(params.seed(), grid);
        LandShaper.Result shape = LandShaper.shape(grid, params, noise);
        TerrainPainter painter = new TerrainPainter(grid, params, noise, shape.land(), terrainTypes, parallel);
        painter.paint();
        byte[] resource = ResourcePlacer.place(grid, params, noise, shape.land(), painter.ground, painter.relief,
                painter.cover, terrainTypes, resourceTypes);
        int[] starts = StartPlacer.place(grid, params, shape.land(), painter.ground, painter.relief, painter.cover,
                painter.riverSides, resource, terrainTypes);
        return new WorldMap(grid, terrainTypes, painter.ground, painter.relief, painter.cover, painter.features,
                Rivers.ofSides(grid, painter.riverSides))
                .withResources(resourceTypes, resource)
                .withStarts(starts);
    }
}

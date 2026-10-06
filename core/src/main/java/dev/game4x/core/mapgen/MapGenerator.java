package dev.game4x.core.mapgen;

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
 * {@link TerrainPainter} назначает рельеф и прокладывает реки ({@link RiverCarver}).
 * Ресурсов и стартовых позиций пока нет.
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
        return generate(grid, params, terrainTypes, true);
    }

    /** @param parallel считать ли независимые по клеткам шаги в несколько потоков; на результат не влияет */
    public static WorldMap generate(GridTopology grid, MapGenParams params, List<TerrainDef> terrainTypes,
                                    boolean parallel) {
        PositionNoise noise = new PositionNoise(params.seed(), grid);
        LandShaper.Result shape = LandShaper.shape(grid, params, noise);
        TerrainPainter painter = new TerrainPainter(grid, params, noise, shape.land(), terrainTypes, parallel);
        painter.paint();
        return new WorldMap(grid, terrainTypes, painter.ground, painter.relief, painter.cover, painter.features,
                Rivers.ofSides(grid, painter.riverSides));
    }
}

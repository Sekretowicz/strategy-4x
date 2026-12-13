package dev.game4x.civ3render;

import com.badlogic.gdx.graphics.OrthographicCamera;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.graphics.glutils.ShapeRenderer;
import dev.game4x.rendercommon.MapLayer;

import java.util.Optional;
import java.util.function.BiConsumer;

/**
 * Земля на листах Civ3: базовый рельеф → реки → надстройки → улучшения → ресурсы → границы → города → сетка → туман. Порядок
 * слоёв — правило проекта ({@code desktop-render.md}); каждый слой идёт по всем повторам карты, чтобы надстройки выше клетки
 * перекрывали соседей и в повторах тоже.
 */
public final class Civ3MapLayer implements MapLayer {
    private final Civ3TerrainRenderer terrain;
    private final Optional<Civ3RiverRenderer> rivers;
    private final Optional<Civ3OverlayRenderer> overlays;
    private final Civ3ImprovementRenderer improvements;
    private final Optional<Civ3ResourceRenderer> resources;
    private final Civ3CityRenderer cities;
    private final Civ3FogRenderer fog;
    /** Рисует сетку клеток под туманом; зовётся между {@code batch.end()} и {@code batch.begin()}. */
    private final BiConsumer<float[], float[]> grid;

    public Civ3MapLayer(Civ3TerrainRenderer terrain, Optional<Civ3RiverRenderer> rivers,
                        Optional<Civ3OverlayRenderer> overlays, Civ3ImprovementRenderer improvements,
                        Optional<Civ3ResourceRenderer> resources, Civ3CityRenderer cities, Civ3FogRenderer fog,
                        BiConsumer<float[], float[]> grid) {
        this.terrain = terrain;
        this.rivers = rivers;
        this.overlays = overlays;
        this.improvements = improvements;
        this.resources = resources;
        this.cities = cities;
        this.fog = fog;
        this.grid = grid;
    }

    @Override
    public void draw(SpriteBatch batch, ShapeRenderer shapes, OrthographicCamera camera, float[] shiftsX,
                     float[] shiftsY, float time, boolean showGrid) {
        batch.setProjectionMatrix(camera.combined);
        batch.begin();
        for (float dy : shiftsY) {
            for (float dx : shiftsX) {
                terrain.draw(batch, camera, dx, dy);
            }
        }
        // Реки — поверх базового рельефа, но под лесом и горами.
        for (float dy : shiftsY) {
            for (float dx : shiftsX) {
                rivers.ifPresent(layer -> layer.draw(batch, camera, dx, dy));
            }
        }
        for (float dy : shiftsY) {
            for (float dx : shiftsX) {
                overlays.ifPresent(layer -> layer.draw(batch, camera, dx, dy));
            }
        }
        // Улучшения клеток: орошение, дороги, шахты.
        for (float dy : shiftsY) {
            for (float dx : shiftsX) {
                improvements.draw(batch, camera, dx, dy);
            }
        }
        for (float dy : shiftsY) {
            for (float dx : shiftsX) {
                resources.ifPresent(layer -> layer.draw(batch, camera, dx, dy));
            }
        }
        for (float dy : shiftsY) {
            for (float dx : shiftsX) {
                cities.drawBorders(batch, dx, dy);
            }
        }
        for (float dy : shiftsY) {
            for (float dx : shiftsX) {
                cities.drawCities(batch, dx, dy);
                cities.drawBadges(batch, dx, dy);
                cities.drawEffects(batch, dx, dy, time);
            }
        }
        if (showGrid) {
            // Сетка — под туманом: на клетках в тумане она темнеет вместе с ними.
            batch.end();
            grid.accept(shiftsX, shiftsY);
            batch.begin();
        }
        // Туман затемняет рельеф и города; юниты и таблички рисуются поверх него.
        for (float dy : shiftsY) {
            for (float dx : shiftsX) {
                fog.draw(batch, camera, dx, dy);
            }
        }
        batch.end();
    }
}

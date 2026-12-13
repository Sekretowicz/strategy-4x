package dev.game4x.renderproc;

import com.badlogic.gdx.graphics.OrthographicCamera;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.graphics.glutils.ShapeRenderer;
import dev.game4x.rendercommon.MapLayer;

import java.util.function.BiConsumer;

/**
 * Земля своей графики: грунт → дороги → надстройки и ресурсы сзади вперёд → города → сетка. Города рисует хозяин через
 * {@code cities}: их отрисовка общая с Civ3 (там же запасной вид без листов), а о Civ3 этот модуль не знает.
 */
public final class ProcMapLayer implements MapLayer {
    /** Рисует города в одном повторе карты; зовётся при открытом {@code batch}. */
    public interface Cities {
        void draw(SpriteBatch batch, float dx, float dy);
    }

    private final ProcTerrainRenderer terrain;
    private final Cities cities;
    private final BiConsumer<float[], float[]> grid;

    public ProcMapLayer(ProcTerrainRenderer terrain, Cities cities, BiConsumer<float[], float[]> grid) {
        this.terrain = terrain;
        this.cities = cities;
        this.grid = grid;
    }

    @Override
    public void draw(SpriteBatch batch, ShapeRenderer shapes, OrthographicCamera camera, float[] shiftsX,
                     float[] shiftsY, float time, boolean showGrid) {
        for (float dy : shiftsY) {
            for (float dx : shiftsX) {
                batch.setProjectionMatrix(camera.combined);
                batch.begin();
                terrain.drawGround(batch, camera, dx, dy);
                batch.end();
                shapes.setProjectionMatrix(camera.combined);
                shapes.begin(ShapeRenderer.ShapeType.Filled);
                terrain.drawRoads(shapes, camera, dx, dy);
                shapes.end();
                batch.begin();
                terrain.drawObjects(batch, camera, dx, dy);
                cities.draw(batch, dx, dy);
                batch.end();
            }
        }
        if (showGrid) {
            grid.accept(shiftsX, shiftsY);
        }
    }
}

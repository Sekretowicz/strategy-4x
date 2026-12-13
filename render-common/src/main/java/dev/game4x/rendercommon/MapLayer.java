package dev.game4x.rendercommon;

import com.badlogic.gdx.graphics.OrthographicCamera;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.graphics.glutils.ShapeRenderer;

/**
 * Слой земли кадра карты: рельеф, реки, дороги и улучшения, ресурсы, города и (у листов Civ3) границы и туман. Единственное
 * место, где рендеры различаются по картинке карты: оболочка зовёт один метод, а какой слой стоит — Civ3 или своя графика —
 * решает выбор рендера. Юниты, таблички и всё поверх земли рисует оболочка.
 */
public interface MapLayer {
    /**
     * Рисует землю во всех повторах заворачивающейся карты.
     *
     * @param shiftsX сдвиги повторов по X (мировые точки), {@code shiftsY} — по Y
     * @param time    время в секундах: анимации городов
     * @param grid    нужна ли сетка клеток
     */
    void draw(SpriteBatch batch, ShapeRenderer shapes, OrthographicCamera camera, float[] shiftsX, float[] shiftsY,
              float time, boolean grid);
}

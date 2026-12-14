package dev.game4x.rendercommon;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;

/**
 * Чем рисовать город и юнита, когда у основного рендера нет своих картинок (нет листа, нет ролика). Основной рендер
 * ничего не знает о том, кто это: собственная графика или заглушка клиента.
 */
public interface FallbackPainter {
    /**
     * Город размера {@code sizeLevel} (0..2: малый город, город, мегаполис) в цвете владельца; {@code cx, cy} — центр клетки.
     *
     * @param era   эпоха владельца, 0..3 (древность, средневековье, индустриальная, современность)
     * @param style стиль застройки по культуре: {@code ProcArt.CITY_*} (европейский, восточноазиатский, ближневосточный,
     *              мезоамериканский, африканский); откуда он берётся у державы, знает клиент, не ядро
     */
    void drawCity(SpriteBatch batch, int sizeLevel, int era, int style, Color owner, float cx, float cy);

    /** Маркер юнита; {@code tired} — ходов не осталось. */
    void drawUnit(SpriteBatch batch, String unitId, Color owner, boolean tired, float cx, float cy);
}

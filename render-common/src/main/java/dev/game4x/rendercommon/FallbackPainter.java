package dev.game4x.rendercommon;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;

/**
 * Чем рисовать город и юнита, когда у основного рендера нет своих картинок (нет листа, нет ролика). Основной рендер
 * ничего не знает о том, кто это: собственная графика или заглушка клиента.
 */
public interface FallbackPainter {
    /** Город размера {@code sizeLevel} (0..2) в цвете владельца; {@code cx, cy} — центр клетки. */
    void drawCity(SpriteBatch batch, int sizeLevel, Color owner, float cx, float cy);

    /** Маркер юнита; {@code tired} — ходов не осталось. */
    void drawUnit(SpriteBatch batch, String unitId, Color owner, boolean tired, float cx, float cy);
}

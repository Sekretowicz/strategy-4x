package dev.game4x.rendercommon;

/** Как клетка сетки ложится на экран: рендер не знает ни о каком конкретном проекторе, только об этом. */
public interface Projection {
    float worldX(int tx, int ty);

    float worldY(int tx, int ty);

    float halfW();

    float halfH();
}

package dev.game4x.desktop;

import dev.game4x.core.grid.TilePos;

/**
 * Изометрическая проекция «ромбами» как в Civ3 (тайл 128×64) для карты на {@code DiamondGrid}:
 * координаты клетки удвоенные, поэтому шаг по X — полширины ромба, шаг по Y — полвысоты.
 * Изометрия существует только здесь, в рендере.
 * Ось Y экрана в LibGDX направлена вверх, поэтому мировая Y инвертирована.
 */
public final class IsoProjection implements dev.game4x.renderproc.Projection {

    private final float halfW;
    private final float halfH;

    public IsoProjection(float tileWidth, float tileHeight) {
        this.halfW = tileWidth / 2f;
        this.halfH = tileHeight / 2f;
    }

    /** Центр клетки (x, y) в мировых координатах. */
    @Override
    public float worldX(int tx, int ty) {
        return tx * halfW;
    }

    @Override
    public float worldY(int tx, int ty) {
        return -ty * halfH;
    }

    /** Клетка, в ромб которой попадает мировая точка. Принадлежность карте не проверяется. */
    public TilePos tileAt(float wx, float wy) {
        float a = wx / halfW;
        float b = -wy / halfH;
        // В осях вдоль сторон ромба клетки — единичные квадраты с центрами в целых точках.
        int u = Math.round((a + b) / 2f);
        int v = Math.round((b - a) / 2f);
        return new TilePos(u - v, u + v);
    }

    @Override
    public float halfW() {
        return halfW;
    }

    @Override
    public float halfH() {
        return halfH;
    }
}

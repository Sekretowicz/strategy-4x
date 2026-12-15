package dev.game4x.assets.proc;

import java.awt.Color;

/** Заводские здания с дымящими трубами: появляются в индустриальную эпоху и остаются в современной. */
abstract class IndustryKit extends HouseKit {

    IndustryKit(int style, int era, int level) {
        super(style, era, level);
    }

    /** Завод на участке; стены и кровля — материалы культуры (в современную эпоху — металл). */
    void drawIndustry(CitySkin.Industry type, double x, double y, double w, double d) {
        Color wall = era == 3 ? rgb(176, 180, 188) : p.brick;
        Color roof = era == 3 ? rgb(110, 118, 130) : p.slate;
        switch (type) {
            case FACTORY -> {                        // пильчатая крыша и труба
                stack(x + w * .8, y + d * .22, 50);              // труба у задней стены: цех закрывает её низ
                box(x, y, w, d, 13, 0, wall, win(rgb(240, 220, 140), 1, 3));
                sawtooth(x, y, w, d, 13, 5, roof, wall, 3);
            }
            case TWIN_STACK -> {                     // низкий корпус с двумя трубами разной высоты
                stack(x + w * .22, y + d * .25, 44);
                stack(x + w * .78, y + d * .25, 56);
                box(x, y, w, d, 11, 0, wall, win(rgb(240, 220, 140), 1, 3));
                gable(x, y, w, d, 11, 5, roof, wall, true, .02);
            }
            default -> {                             // TANK_WORKS: цех, цистерна и труба
                stack(x + w * .22, y + d * .2, 46);
                box(x, y, w * .6, d, 10, 0, wall, win(rgb(240, 220, 140), 1, 2));
                gable(x, y, w * .6, d, 10, 4, roof, wall, true, .02);
                cyl(x + w * .8, y + d * .62, .16, 0, 15, rgb(150, 156, 164));
            }
        }
    }

    /** Кирпичная труба высотой {@code h} с дымом над ней. */
    void stack(double cx, double cy, double h) {
        cyl(cx, cy, .1, 0, h, shade(p.brick, .95));
        smoke(cx, cy, h + 2, 3);
    }
}

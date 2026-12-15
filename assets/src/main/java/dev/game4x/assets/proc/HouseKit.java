package dev.game4x.assets.proc;

import java.awt.Color;

/**
 * Типовые дома и фирменные здания культур. Дом — тип {@link CitySkin.House} на участке любого размера: один модуль рисует
 * его в палитре скина; какие типы у культуры в какую эпоху, говорит скин.
 */
abstract class HouseKit extends LandmarkKit {

    static final Color[] PASTELS = {rgb(236, 190, 160), rgb(240, 214, 150), rgb(190, 214, 196), rgb(226, 170, 170),
            rgb(220, 224, 200)};
    /** Гарлемские браунстоуны: бурый и красно-бурый кирпич и камень. */
    static final Color[] BROWNSTONES = {rgb(128, 84, 62), rgb(146, 98, 70), rgb(112, 76, 64)};
    /** Деревянная обшивка старой американской застройки: белая, жёлтая, голубая, шалфейная, розовая. */
    static final Color[] CLAPBOARD = {rgb(238, 232, 214), rgb(226, 206, 150), rgb(176, 196, 206), rgb(184, 200, 172),
            rgb(214, 176, 160)};
    static final Color[] AFRI_PAINT = {rgb(228, 204, 156), rgb(216, 152, 104), rgb(238, 232, 216), rgb(200, 170, 120)};

    HouseKit(int style, int era, int level) {
        super(style, era, level);
    }

    /** Типовой дом на участке ({@code x}, {@code y}, {@code w}, {@code d}) высотой около {@code h}. */
    void drawHouse(CitySkin.House type, double x, double y, double w, double d, double h) {
        CitySkin.Pal pp = p.tinted(.9 + .2 * r.nextDouble(), .88 + .24 * r.nextDouble());
        double cx = x + w / 2;
        double cy = y + d / 2;
        int rows = Math.max(1, floorDiv(h, 11));
        switch (type) {
            case ROUND_HUT -> {                      // круглая хижина с конической соломенной крышей
                double rad = Math.min(w, d) * .5;
                cyl(cx, cy, rad * .92, 0, h * .75, pp.mud);
                cone(cx, cy, rad * 1.22, h * .75, h * .9, pp.thatch);
            }
            case CABIN -> {                          // избушка: бревенчатые стены, крутая соломенная крыша
                box(x, y, w, d, h * .8, 0, pp.wood, win(rgb(40, 30, 24), 1, 1));
                gable(x, y, w, d, h * .8, h * .75, pp.thatch, pp.wood, r.nextBoolean(), .1);
            }
            case DUGOUT -> {                         // землянка: вкопана в землю, крыша в дёрне
                box(x, y, w, d, h * .35, 0, rgb(118, 92, 62));
                gable(x, y, w, d, h * .35, h * .5, rgb(104, 132, 70), rgb(118, 92, 62), r.nextBoolean(), .08);
            }
            case PAGODA_HUT -> {
                box(x, y, w, d, h * .75, 0, pp.wood);
                pagodaRoof(x, y, w, d, h * .75, h * .7, pp.roof, .12);
            }
            case MUD_BOX -> {
                box(x, y, w, d, h * .8, 0, pp.mud, win(rgb(60, 40, 30), 1, 1));
                if (r.nextDouble() < .4) {
                    box(x + w * .1, y + d * .1, w * .35, d * .35, h * .4, h * .8, pp.mud);
                } else if (r.nextDouble() < .5) {
                    dome(cx, cy, Math.min(w, d) * .28, h * .8, pp.accent, 1.0);
                }
            }
            case TILED_HUT -> {
                box(x, y, w, d, h * .8, 0, pp.mud, win(rgb(60, 40, 30), 1, 1));
                hip(x, y, w, d, h * .8, h * .25, pp.roof2, .06);
            }
            case THATCH_HOUSE -> {
                box(x, y, w, d, h * .6, 0, pp.mud);
                gable(x, y, w, d, h * .6, h * .55, pp.thatch, pp.mud, r.nextBoolean(), .1);
            }
            case PLASTER_GABLE -> {
                box(x, y, w, d, h, 0, pp.wall, win(rgb(70, 60, 70), 1, 2));
                gable(x, y, w, d, h, h * .65, pp.roof, pp.wall, r.nextBoolean());
            }
            case PAGODA_HOUSE -> {
                box(x, y, w, d, h * .8, 0, pp.wall, win(pp.wood, 1, 2));
                pagodaRoof(x, y, w, d, h * .8, h * .7, pp.roof, .22);
            }
            case DOME_BOX -> {
                box(x, y, w, d, h, 0, pp.wall, win(rgb(50, 80, 90), 1, 2));
                if (r.nextDouble() < .35) {
                    dome(cx, cy, Math.min(w, d) * .3, h, pp.roof, 1.0);
                }
            }
            case LOW_GABLE -> {
                box(x, y, w, d, h, 0, pp.wall, win(pp.accent, 1, 2));
                gable(x, y, w, d, h, h * .38, pp.roof, pp.wall, r.nextBoolean(), .07);
            }
            case HIP_HOUSE -> {
                box(x, y, w, d, h * .8, 0, pp.wall, win(rgb(60, 50, 40), 1, 2));
                hip(x, y, w, d, h * .8, h * .5, pp.roof, .08);
            }
            case SPIKE_MUD -> {
                box(x, y, w, d, h, 0, pp.wall, win(rgb(60, 40, 30), 1, 2));
                spikes(x, y, w, d, h, pp.wall2);
            }
            case ROW_HOUSE -> {
                Color col = r.nextDouble() < .7 ? pp.brick : pp.wall2;
                box(x, y, w, d, h, 0, col, win(rgb(236, 220, 150), rows, 2));
                gable(x, y, w, d, h, h * .32, pp.slate, col, r.nextBoolean());
                box(x + w * .65, y + d * .2, .14, .14, 8, h + h * .1, shade(col, .8));
            }
            case PAGODA_ROW -> {
                box(x, y, w, d, h, 0, pp.brick, win(rgb(240, 220, 150), rows, 2));
                pagodaRoof(x, y, w, d, h, h * .38, pp.roof2, .12);
            }
            case FLAT_HOUSE -> {
                box(x, y, w, d, h, 0, pp.wall, win(pp.accent, rows, 2));
                box(x - .03, y - .03, w + .06, d + .06, 2.5, h, pp.wall2);
            }
            case PASTEL_GABLE -> {
                Color col = PASTELS[r.nextInt(PASTELS.length)];
                box(x, y, w, d, h, 0, col, win(pp.accent, rows, 2));
                gable(x, y, w, d, h, h * .3, pp.roof, col, r.nextBoolean(), .07);
            }
            case CLAPBOARD -> {                      // деревянный дом с обшивкой и двускатной крышей, иногда с башенкой
                Color col = CLAPBOARD[r.nextInt(CLAPBOARD.length)];
                double hh = h * .6;
                box(x, y, w, d, hh, 0, col, win(rgb(70, 80, 90), Math.max(1, floorDiv(hh, 11)), 2));
                gable(x, y, w, d, hh, hh * .55, rgb(104, 96, 92), col, r.nextBoolean(), .08);
                if (r.nextDouble() < .4) {           // викторианская башенка с бирюзовой пирамидкой, как у пирамид
                    box(x + w * .6, y + d * .6, w * .38, d * .38, hh * 1.25, 0, col);
                    pyramid(x + w * .58, y + d * .58, w * .42, d * .42, hh * 1.25, 8, pp.accent, .02);
                }
            }
            case BROWNSTONE -> {                     // браунстоун, как в Гарлеме: бурый кирпич, карниз, крыльцо
                Color col = BROWNSTONES[r.nextInt(BROWNSTONES.length)];
                box(x, y, w, d, h * .85, 0, col, win(rgb(236, 216, 150), Math.max(1, floorDiv(h * .85, 11)), 2));
                box(x - .03, y - .03, w + .06, d + .06, 2.5, h * .85, shade(col, .85));
                box(x + w * .35, y + d, w * .3, .1, 3, 0, pp.stone);
            }
            case SPIKE_OCHRE -> {
                Color col = AFRI_PAINT[r.nextInt(AFRI_PAINT.length)];
                box(x, y, w, d, h, 0, col, win(rgb(70, 60, 60), rows, 2));
                spikes(x, y, w, d, h, shade(col, .85));
            }
            case LOWRISE -> {                        // невысокий дом современного города с местной крышей
                Color col = r.nextInt(PASTELS.length + 1) == PASTELS.length ? rgb(236, 236, 236) : PASTELS[r.nextInt(PASTELS.length)];
                double hh = h * .55;
                box(x, y, w, d, hh, 0, col, win(rgb(90, 130, 170), Math.max(1, floorDiv(hh, 10)), 2));
                switch (skin.lowRoof) {
                    case GABLE -> gable(x, y, w, d, hh, hh * .4, pp.roof, col, r.nextBoolean());
                    case PAGODA -> pagodaRoof(x, y, w, d, hh, hh * .45, pp.roof, .14);
                    case STEPPED -> {
                        box(x - .03, y - .03, w + .06, d + .06, 2.5, hh, shade(col, .85));
                        if (r.nextDouble() < .55) {
                            stepCap(x, y, w, d, hh + 2.5, hh * .35, col);
                        } else if (r.nextDouble() < .4) {
                            waterTank(x + w * .3, y + d * .3, hh + 2.5);
                        }
                    }
                    case SPIKES -> spikes(x, y, w, d, hh, shade(col, .85));
                    case HIP -> hip(x, y, w, d, hh, hh * .28, pp.roof, .08);
                    default -> box(x - .03, y - .03, w + .06, d + .06, 2.5, hh, pp.wall2);
                }
            }
            default -> {                             // TOWER: башня из стекла и материалов культуры
                Color glass = skin.facades[r.nextInt(skin.facades.length)];
                double hh = Math.min(h * (1.4 + .9 * r.nextDouble()), 62);
                box(x, y, w, d, hh, 0, glass, win(skin.pane, Math.max(2, floorDiv(hh, 6)), 3));
                if (hh > 38 && r.nextDouble() < .6) {
                    box(x + w * .15, y + d * .15, w * .7, d * .7, hh * .25, hh, shade(glass, .9), win(skin.pane, 3, 2));
                    hh += hh * .25;
                }
                if (skin.crown == CitySkin.Crown.TURQUOISE_PYRAMID || r.nextDouble() < .45) {   // у американских башен венец всегда
                    crown(x, y, w, d, hh);
                } else {
                    box(x + w * .25, y + d * .25, w * .3, d * .3, 5, hh, rgb(176, 178, 184));
                }
            }
        }
    }

    /** Фирменное здание культуры на месте обычного дома; влезает в тот же участок. */
    void drawIcon(CitySkin.Icon icon, double x, double y, double w, double d) {
        double cx = x + w / 2;
        double cy = y + d / 2;
        double m = Math.min(w, d);
        switch (icon) {
            case HALL -> {                           // длинный дом с огромной соломенной крышей
                box(x - .05, y + d * .1, w + .1, d * .8, 11, 0, p.wood, win(rgb(50, 40, 30), 1, 2));
                gable(x - .05, y + d * .1, w + .1, d * .8, 11, 13, p.thatch, p.wood, true, .1);
            }
            case CHURCH -> {                         // церковь со шпилем (и среди небоскрёбов)
                box(x, y + d * .25, w, d * .5, 17, 0, p.stone, win(rgb(60, 80, 130), 1, 3));
                gable(x, y + d * .25, w, d * .5, 17, 9, p.slate, p.stone, true);
                box(x + w * .62, y + d * .1, w * .38, d * .8, 32, 0, p.stone, win(rgb(50, 50, 60), 1, 1));
                pyramid(x + w * .62, y + d * .1, w * .38, d * .8, 32, 22, p.slate, .03);
            }
            case PAVILION -> {                       // павильон на помосте
                box(x + .03, y + .03, w - .06, d - .06, 4, 0, p.stone);
                for (double ix : new double[] {.08, w - .17}) {
                    for (double iy : new double[] {.08, d - .17}) {
                        box(x + ix, y + iy, .09, .09, 16, 4, p.wood);
                    }
                }
                pagodaRoof(x, y, w, d, 20, 12, p.roof, .15);
            }
            case PAGODA -> {                         // пагода (в современном городе — выше)
                int tiers = era == 3 ? 4 : 3;
                double th = era == 3 ? 12 : 10;
                double z = 0;
                for (int t = 0; t < tiers; t++) {
                    double bw = m * (1 - t * .14);
                    box(cx - bw / 2, cy - bw / 2, bw, bw, th, z, p.wall, win(p.wood, 1, 2));
                    pagodaRoof(cx - bw / 2, cy - bw / 2, bw, bw, z + th, 8, p.roof, .16);
                    z += th + 2;
                }
                spire(cx, cy, z + 1, 12, p.accent, .04);
            }
            case ZIGGURAT -> {                       // малый зиккурат
                double z = 0;
                for (int t = 0; t < 3; t++) {
                    double bw = m * (1.15 - t * .3);
                    box(cx - bw / 2, cy - bw / 2, bw, bw, 7, z, t % 2 == 0 ? p.mud : p.wall2);
                    z += 7;
                }
                dome(cx, cy, .12, z, p.accent, 1.0);
            }
            case MOSQUE -> {                         // мечеть с куполом и минаретом
                box(x, y, w, d, 15, 0, p.wall, win(p.accent, 1, 2));
                dome(cx, cy, m * .36, 15, p.roof, 1.0);
                cyl(x + w * .95, y + d * .1, .08, 0, 42, p.wall);
                cone(x + w * .95, y + d * .1, .11, 42, 11, p.roof2);
            }
            case PYRAMID -> {                        // малая ступенчатая пирамида
                double z = 0;
                for (int t = 0; t < 3; t++) {
                    double bw = m * (1.15 - t * .3);
                    box(cx - bw / 2, cy - bw / 2, bw, bw, 7, z, t % 2 == 0 ? p.stone : p.wall2);
                    stairs(cx, cy, bw, z, 7, .07, 1.1);
                    z += 7;
                }
                box(cx - .1, cy - .1, .2, .2, 5, z, p.stone);
                pyramid(cx - .12, cy - .12, .24, .24, z + 5, 5, p.accent, .02);
            }
            case CHURCH_WHITE -> {                   // белая церковь с колокольней, как в Новой Англии
                Color white = rgb(240, 236, 226);
                box(x, y + d * .25, w, d * .5, 15, 0, white, win(rgb(70, 80, 90), 1, 3));
                gable(x, y + d * .25, w, d * .5, 15, 8, rgb(104, 96, 92), white, true);
                box(x + w * .6, y + d * .15, w * .4, d * .7, 28, 0, white, win(rgb(70, 80, 90), 1, 1));
                pyramid(x + w * .6, y + d * .15, w * .4, d * .7, 28, 22, p.accent, .02);
            }
            case CONE_TOWER -> {                     // каменная башня-конус
                cyl(cx, cy, m * .4, 0, 32, p.stone);
                cone(cx, cy, m * .45, 32, 9, p.stone);
            }
            case MUD_MOSQUE -> {                     // глинобитная мечеть с шипастыми башнями
                Color col = era == 2 ? p.accent : p.wall;
                box(x, y + d * .3, w, d * .55, 15, 0, col, win(rgb(60, 40, 30), 1, 3));
                box(x + w * .35, y + d * .35, .3, .3, 38, 0, col);
                pyramid(x + w * .35, y + d * .35, .3, .3, 38, 11, shade(col, .92));
                for (int i = 0; i < 3; i++) {
                    double tx = x + i * (w - .2) / 2;
                    box(tx, y + d * .78, .2, .2, 25, 0, col);
                    pyramid(tx, y + d * .78, .2, .2, 25, 9, shade(col, .92));
                }
            }
            case TEMPLE -> {                         // малый храм
                box(x, y, w, d, 2, 0, p.wall2);
                colonnade(x + .06, y + .08, w - .12, 2, 13, 4, p.stone);
                box(x + .15, y + .2, w - .3, d - .4, 13, 2, p.wall);
                colonnade(x + .06, y + d - .17, w - .12, 2, 13, 4, p.stone);
                box(x + .02, y, w - .04, d, 2, 15, p.wall2);
                gable(x + .02, y, w - .04, d, 17, 7, p.roof, p.wall, false, .03);
            }
            case AQUEDUCT -> {
                box(x - .05, y + d * .3, w + .1, d * .35, 18, 0, p.stone);
                for (int i = 0; i < 3; i++) {
                    double ax = x - .05 + (i + .2) * (w + .1) / 3;
                    double aw = (w + .1) / 3 * .6;
                    poly(rgb(70, 60, 50), 0.8, ax, y + d * .65, 0, ax + aw, y + d * .65, 0, ax + aw, y + d * .65, 11,
                            ax, y + d * .65, 11);
                }
                box(x - .05, y + d * .38, w + .1, d * .2, 3, 18, rgb(120, 160, 190));
            }
            case COLONNADE -> {                      // здание с колоннадой и фронтоном
                box(x, y, w, d, 17, 0, p.stone, win(rgb(60, 80, 110), 1, 3));
                colonnade(x + .05, y + d, w - .1, 0, 17, 4, p.wall);
                gable(x, y, w, d, 17, 7, p.roof, p.wall, false);
            }
            case CLASSIC_DOME -> {                   // классическое здание с зелёным куполом
                box(x, y, w, d, 16, 0, p.wall, win(rgb(120, 160, 190), 1, 3));
                colonnade(x + .05, y + d, w - .1, 0, 16, 4, p.stone);
                dome(cx, cy, m * .32, 16, rgb(110, 170, 150), .9);
            }
            default -> drawTower(skin.signature, cx, cy, m * .95, .62, 0);        // SIGNATURE: небоскрёб-визитка
        }
    }

    /** Верхний уступ дома с бирюзовым навершием: ступенчатые силуэты пирамид в современных домах. */
    void stepCap(double x, double y, double w, double d, double z, double h, Color col) {
        box(x + w * .18, y + d * .18, w * .64, d * .64, h, z, col, win(rgb(236, 216, 150), 1, 2));
        pyramid(x + w * .3, y + d * .3, w * .4, d * .4, z + h, 6, p.accent, .02);
    }

    /** Водонапорный бак на опорах, какие стоят на крышах американских домов; {@code z} — уровень крыши. */
    void waterTank(double x, double y, double z) {
        for (int ix = 0; ix < 2; ix++) {
            for (int iy = 0; iy < 2; iy++) {
                box(x + ix * .17, y + iy * .17, .03, .03, 5, z, p.wood);
            }
        }
        cyl(x + .1, y + .1, .1, z + 5, 9, rgb(128, 90, 60));
        cone(x + .1, y + .1, .12, z + 14, 5, rgb(96, 70, 50));
    }
}

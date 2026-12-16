package dev.game4x.assets.proc;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.geom.Line2D;

/**
 * Небоскрёбы: башни с гигантскими часами, с куполом, с медной крышей, арт-деко, простой высокий дом (центры городов
 * поздних эпох), малые небоскрёбы-визитки культур ({@link CitySkin.Tower}) и венцы башен ({@link CitySkin.Crown}).
 */
abstract class TowerKit extends CityBrush {

    TowerKit(int style, int era, int level) {
        super(style, era, level);
    }

    // ---------------------------------------------------------------- ближний восток

    /**
     * Башня с часами, как мекканская Абрадж аль-Бейт: кирпично-бурый ствол, широкий блок с гигантскими золотыми часами на
     * гранях, тёмно-зелёный стеклянный фонарь и золотой шпиль с полумесяцем; по углам низкие павильоны с золотыми куполами.
     * {@code hs} — множитель высоты.
     */
    void clockTower(double x, double y, double s, double hs) {
        double cx = x + s / 2;
        double cy = y + s / 2;
        Color brick = rgb(176, 104, 84);
        Color sand = rgb(228, 210, 166);
        Color gold = rgb(214, 172, 62);
        box(x - .1, y + .05, s * 1.15, s * .95, 8, 0, sand, win(rgb(120, 90, 70), 1, 6));
        double[][] flanks = {{x - .05, y + .1}, {x + s * .8, y + .1}, {x - .05, y + s * .7}, {x + s * .8, y + s * .7}};
        for (int i = 0; i < 3; i++) {
            flank(flanks[i][0], flanks[i][1], brick, gold);
        }
        double w = s * .6;
        double shaftH = 62 * hs;
        box(cx - w / 2, cy - w / 2, w, w, shaftH, 8, brick, win(rgb(236, 220, 180), Math.max(4, floorDiv(shaftH, 6)), 4));
        double z = 8 + shaftH;
        double wb = w * 1.18;
        double blockH = 30 * hs;
        box(cx - wb / 2, cy - wb / 2, wb, wb, blockH, z, sand);
        clockFaces(cx, cy, wb, z + blockH / 2, wb * .42, wb * .42 * U);
        z += blockH;
        box(cx - wb / 2 - .02, cy - wb / 2 - .02, wb + .04, wb + .04, 3, z, gold);
        z += 3;
        double w1 = w * .62;
        double lanternH = 26 * hs;
        frustum(new double[] {cx - w1 / 2, cy - w1 / 2, w1, w1, z}, new double[] {cx - w1 * .27, cy - w1 * .27, w1 * .54, w1 * .54, z + lanternH}, rgb(56, 102, 92));
        z += lanternH;
        box(cx - .02, cy - .02, .04, .04, 24 * hs, z, gold);
        z += 24 * hs;
        flank(flanks[3][0], flanks[3][1], brick, gold);
        crescent(sx(cx, cy), sy(cx, cy, z), gold);
    }

    /** Угловой павильон комплекса: бурая башенка с золотым куполом. */
    void flank(double x, double y, Color brick, Color gold) {
        box(x, y, .34, .34, 32, 8, brick, win(rgb(236, 220, 180), 4, 2));
        dome(x + .17, y + .17, .15, 40, gold, .9);
    }

    /** Золотые часы с белым циферблатом на двух видимых гранях блока. */
    void clockFaces(double cx, double cy, double w, double zc, double a, double b) {
        Color white = rgb(248, 246, 238);
        Color dark = rgb(40, 34, 30);
        double yf = cy + w / 2 + .005;
        double xf = cx + w / 2 + .005;
        for (int side = 0; side < 2; side++) {
            for (int ring = 0; ring < 2; ring++) {
                double k = ring == 0 ? 1 : .82;
                double[] pts = new double[3 * 28];
                for (int i = 0; i < 28; i++) {
                    double th = Math.PI * 2 * i / 28;
                    pts[i * 3] = side == 0 ? cx + a * k * Math.cos(th) : xf;
                    pts[i * 3 + 1] = side == 0 ? yf : cy + a * k * Math.cos(th);
                    pts[i * 3 + 2] = zc + b * k * Math.sin(th);
                }
                poly(ring == 0 ? rgb(214, 172, 62) : white, 0.8, pts);
            }
            double hx = side == 0 ? sx(cx, yf) : sx(xf, cy);
            double hy = side == 0 ? sy(cx, yf, zc) : sy(xf, cy, zc);
            g.setColor(dark);
            g.setStroke(new BasicStroke(1.3f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.draw(new Line2D.Double(hx, hy, hx - b * .4, hy - b * .35));
            g.draw(new Line2D.Double(hx, hy, hx + b * .35, hy - b * .6));
        }
    }

    /** Башня средних размеров: песчаный подиум, бурый ствол с аркадой, малые минареты и золотой купол. */
    void domeTower(double x, double y, double s, double hs) {
        double cx = x + s / 2;
        double cy = y + s / 2;
        box(x - .05, y + .1, s * 1.05, s * .9, 8, 0, rgb(228, 210, 166), win(rgb(120, 90, 70), 1, 6));
        domeShaft(cx, cy, s * .52, hs, 8);
    }

    /** Бурый ствол шириной {@code w}, песчаный верх с аркадой, четыре малых минарета и золотой купол. */
    void domeShaft(double cx, double cy, double w, double hs, double z0) {
        Color brick = rgb(176, 104, 84);
        Color sand = rgb(228, 210, 166);
        Color gold = rgb(214, 172, 62);
        double shaftH = 52 * hs;
        box(cx - w / 2, cy - w / 2, w, w, shaftH, z0, brick, win(rgb(236, 220, 180), Math.max(4, floorDiv(shaftH, 6)), 4));
        double z = z0 + shaftH;
        double w2 = w * .82;
        double upperH = 22 * hs;
        box(cx - w2 / 2, cy - w2 / 2, w2, w2, upperH, z, sand, win(p.accent, 2, 3));
        z += upperH;
        box(cx - w2 / 2 - .02, cy - w2 / 2 - .02, w2 + .04, w2 + .04, 3, z, gold);
        z += 3;
        for (int ix = -1; ix <= 1; ix += 2) {        // малые минареты на углах: передний рисуется после купола
            for (int iy = -1; iy <= 1; iy += 2) {
                if (ix == 1 && iy == 1) {
                    continue;
                }
                double mx = cx + ix * (w2 / 2 - .05);
                double my = cy + iy * (w2 / 2 - .05);
                cyl(mx, my, .05, z - 3, 14, sand);
                cone(mx, my, .07, z + 11, 8, gold);
            }
        }
        dome(cx, cy, w2 * .5, z, gold, 1.0);
        double fx = cx + (w2 / 2 - .05);
        double fy = cy + (w2 / 2 - .05);
        cyl(fx, fy, .05, z - 3, 14, sand);
        cone(fx, fy, .07, z + 11, 8, gold);
    }

    // ---------------------------------------------------------------- американский город

    /** Простой высокий прямоугольный дом с карнизом и машинным отделением: центр малого американского города. */
    /** Цилиндрический небоскрёб: стеклянные этажи с белыми перекрытиями, уступ сверху, терракотовый купол и антенна. */
    void cylTower(double cx, double cy, double bw, double hs, double z0) {
        double rad = bw * .5;
        double total = 74 * hs;
        double fl = 6.5;
        int n = Math.max(6, (int) (total * .8 / fl));
        Color glass = rgb(138, 182, 208);
        Color slab = rgb(240, 236, 226);
        double z = z0;
        cyl(cx, cy, rad * 1.1, z, 3, shade(slab, .92));
        z += 3;
        for (int i = 0; i < n; i++) {
            cyl(cx, cy, rad, z, fl - 1.8, glass);
            cyl(cx, cy, rad * 1.04, z + fl - 1.8, 1.8, slab);
            z += fl;
        }
        double r2 = rad * .72;
        for (int i = 0; i < 3; i++) {
            cyl(cx, cy, r2, z, fl - 1.8, glass);
            cyl(cx, cy, r2 * 1.04, z + fl - 1.8, 1.8, slab);
            z += fl;
        }
        dome(cx, cy, r2 * 1.02, z, p.roof, .9);
        double top = z + r2 * Math.sqrt(2) * U * .9 - 1;
        spire(cx, cy, top, 14, rgb(200, 200, 205), .02);
    }

    void plainTower(double cx, double cy, double bw, double hs, double z0, Color stone, Color pane) {
        double h = 84 * hs;
        box(cx - bw / 2, cy - bw / 2, bw, bw, h, z0, stone, win(pane, Math.max(4, floorDiv(h, 6)), 4));
        box(cx - bw / 2 - .03, cy - bw / 2 - .03, bw + .06, bw + .06, 3, z0 + h, shade(stone, .85));
        box(cx - bw * .2, cy - bw * .2, bw * .4, bw * .4, 7, z0 + h + 3, shade(stone, .9));
    }

    /**
     * Башня с зелёной медной крышей-пирамидой по мотивам нью-йоркского небоскрёба 1930 года: каменный ствол, уступ,
     * башенки на плечах и невысокая пирамидальная крыша без шпиля.
     */
    void copperTower(double cx, double cy, double bw, double hs, double z0) {
        Color stone = rgb(222, 214, 196);
        Color green = rgb(112, 196, 160);
        double z = z0;
        double h1 = 44 * hs;
        box(cx - bw / 2, cy - bw / 2, bw, bw, h1, z, stone, win(rgb(96, 116, 146), Math.max(3, floorDiv(h1, 6)), 4));
        z += h1;
        double w2 = bw * .84;
        double h2 = 22 * hs;
        box(cx - w2 / 2, cy - w2 / 2, w2, w2, h2, z, stone, win(rgb(96, 116, 146), Math.max(2, floorDiv(h2, 6)), 3));
        z += h2;
        for (int ix = -1; ix <= 1; ix += 2) {        // башенки на плечах крыши: передняя стоит перед крышей и рисуется после неё
            for (int iy = -1; iy <= 1; iy += 2) {
                if (ix == 1 && iy == 1) {
                    continue;
                }
                double tx = cx + ix * (w2 / 2 - .07) - .07;
                double ty = cy + iy * (w2 / 2 - .07) - .07;
                box(tx, ty, .14, .14, 8, z, stone);
                pyramid(tx - .01, ty - .01, .16, .16, z + 8, 6, green);
            }
        }
        pyramid(cx - w2 * .46, cy - w2 * .46, w2 * .92, w2 * .92, z, 28 * hs, green);     // низкая пирамидальная крыша, без шпиля
        double fx = cx + (w2 / 2 - .07) - .07;
        double fy = cy + (w2 / 2 - .07) - .07;
        box(fx, fy, .14, .14, 8, z, stone);
        pyramid(fx - .01, fy - .01, .16, .16, z + 8, 6, green);
    }

    /**
     * Небоскрёб в стиле арт-деко, как Крайслер или Эмпайр-стейт: четыре яруса с уступами. С {@code spire} — стальной венец
     * с солнечными арками и игла (такой один, в центре города), без — простой бирюзовый пирамидальный наконечник, как у
     * пирамид. {@code bw} — ширина нижнего яруса, {@code hs} — множитель высоты, {@code z0} — уровень земли под ним.
     */
    void decoTower(double cx, double cy, double bw, double hs, double z0, boolean spire) {
        Color stone = rgb(222, 214, 196);
        double[] widths = {1.0, .8, .62, .46};
        double[] heights = {30, 22, 16, 12};
        double z = z0;
        for (int t = 0; t < 4; t++) {
            double w = bw * widths[t];
            double h = heights[t] * hs;
            box(cx - w / 2, cy - w / 2, w, w, h, z, stone, win(rgb(96, 116, 146), Math.max(2, floorDiv(h, 6)), 3));
            z += h;
        }
        double cw = bw * widths[3];
        if (!spire) {
            pyramid(cx - cw / 2, cy - cw / 2, cw, cw, z, 12 * hs, p.accent, .02);
            return;
        }
        Color steel = rgb(204, 210, 218);
        for (int t = 0; t < 3; t++) {
            double w = cw * (1 - t * .28);
            double h = 7 * hs;
            frustum(new double[] {cx - w / 2, cy - w / 2, w, w, z}, new double[] {cx - w * .36, cy - w * .36, w * .72, w * .72, z + h}, steel);
            // Солнечные арки на лицевой грани венца.
            double yFace = cy + w * .45;
            for (int j = 0; j < 2; j++) {
                double a = w * .38 * (1 - j * .35);
                double b = h * .75 * (1 - j * .3);
                double[] pts = new double[3 * 13];
                for (int i = 0; i <= 12; i++) {
                    double th = Math.PI * i / 12;
                    pts[i * 3] = cx + a * Math.cos(th);
                    pts[i * 3 + 1] = yFace;
                    pts[i * 3 + 2] = z + h * .12 + b * Math.sin(th);
                }
                poly(j == 0 ? rgb(150, 156, 166) : rgb(238, 241, 246), 0.8, pts);
            }
            z += h;
        }
        box(cx - .025, cy - .025, .05, .05, 22 * hs, z, steel);
        pyramid(cx - .04, cy - .04, .08, .08, z + 22 * hs, 8, steel);
    }

    // ---------------------------------------------------------------- небоскрёбы-визитки

    /** Европейский: каменные ярусы-уступы с пинаклями и высокий сланцевый шпиль, как у готических небоскрёбов. */
    void gothicTower(double cx, double cy, double bw, double hs, double z0) {
        Color stone = rgb(222, 214, 198);
        double[] widths = {1.0, .82, .62};
        double[] heights = {36, 22, 14};
        double z = z0;
        double[] front = null;                       // передний пинакль яруса: рисуется после следующего яруса, он стоит перед ним
        for (int t = 0; t < 3; t++) {
            double w = bw * widths[t];
            double h = heights[t] * hs;
            box(cx - w / 2, cy - w / 2, w, w, h, z, stone, win(rgb(96, 116, 146), Math.max(2, floorDiv(h, 6)), 3));
            if (front != null) {
                pyramid(front[0], front[1], .1, .1, front[2], front[3], p.slate);
            }
            z += h;
            double ph = t == 2 ? 10 : 7;
            for (int ix = -1; ix <= 1; ix += 2) {    // пинакли на плечах яруса
                for (int iy = -1; iy <= 1; iy += 2) {
                    if (ix == 1 && iy == 1) {
                        continue;
                    }
                    pyramid(cx + ix * (w / 2 - .05) - .05, cy + iy * (w / 2 - .05) - .05, .1, .1, z, ph, p.slate);
                }
            }
            front = new double[] {cx + (w / 2 - .05) - .05, cy + (w / 2 - .05) - .05, z, ph};
        }
        double w = bw * widths[2];
        pyramid(cx - w * .4, cy - w * .4, w * .8, w * .8, z, 44 * hs, p.slate, .02);
        pyramid(front[0], front[1], .1, .1, front[2], front[3], p.slate);
    }

    /** Восточноазиатский: шесть ярусов с загнутыми карнизами, как у современных пагод-небоскрёбов, и золотой шпиль. */
    void pagodaTower(double cx, double cy, double bw, double hs, double z0) {
        double z = z0;
        for (int t = 0; t < 6; t++) {
            double w = bw * (1 - t * .1);
            double th = 13 * hs;
            box(cx - w / 2, cy - w / 2, w, w, th, z, t % 2 == 0 ? p.wall : shade(p.wall, .92), win(skin.pane, 2, 3));
            pagodaRoof(cx - w / 2, cy - w / 2, w, w, z + th, 7 * hs, p.roof, .14);
            z += th + 2;
        }
        spire(cx, cy, z + 1, 18 * hs, p.accent, .035);
    }

    /** Африканский: охристые глинобитные ярусы, на каждом шипы по углам, наверху большой шип. */
    void spikeTower(double cx, double cy, double bw, double hs, double z0) {
        double z = z0;
        double[] front = null;                       // передний шип яруса: рисуется после следующего яруса
        for (int t = 0; t < 4; t++) {
            double w = bw * (1 - t * .17);
            double h = 20 * hs;
            Color col = shade(p.wall, 1 - t * .03);
            box(cx - w / 2, cy - w / 2, w, w, h, z, col, win(rgb(60, 40, 30), 2, 3));
            if (front != null) {
                spikeFront(front[0], front[1], front[2], front[2], front[3], shade(col, .88));
            }
            z += h;
            spikesBack(cx - w / 2, cy - w / 2, w, w, z, shade(col, .88));
            front = new double[] {cx - w / 2, cy - w / 2, w, z};
        }
        pyramid(cx - .1, cy - .1, .2, .2, z, 16 * hs, shade(p.wall, .92));
        spikeFront(front[0], front[1], front[2], front[2], front[3], shade(p.wall, .8));
    }

    /** Средиземноморский: стройная кампанила из белого мрамора с лоджией и терракотовой пирамидой. */
    void campanile(double cx, double cy, double bw, double hs, double z0) {
        double w = bw * .72;
        double h = 82 * hs;
        box(cx - w / 2, cy - w / 2, w, w, h, z0, p.wall, win(rgb(70, 90, 70), Math.max(4, floorDiv(h, 6)), 2));
        double lw = w * 1.14;
        double lh = 14 * hs;
        box(cx - lw / 2, cy - lw / 2, lw, lw, lh, z0 + h, p.wall2, win(rgb(70, 60, 50), 1, 3));
        pyramid(cx - lw / 2, cy - lw / 2, lw, lw, z0 + h + lh, 24 * hs, p.roof, .03);
        spire(cx, cy, z0 + h + lh + 24 * hs, 8, rgb(214, 172, 62), .02);
    }

    /** Небоскрёб-визитка: малый, на месте квартала. */
    void drawTower(CitySkin.Tower t, double cx, double cy, double bw, double hs, double z0) {
        switch (t) {
            case GOTHIC -> gothicTower(cx, cy, bw, hs, z0);
            case PAGODA -> pagodaTower(cx, cy, bw, hs, z0);
            case MINARET -> domeShaft(cx, cy, bw, hs, z0);
            case DECO_SMALL -> decoTower(cx, cy, bw, hs, z0, false);
            case SPIKE -> spikeTower(cx, cy, bw, hs, z0);
            case CYLINDER -> cylTower(cx, cy, bw, hs, z0);
            default -> campanile(cx, cy, bw, hs, z0);
        }
    }

    // ---------------------------------------------------------------- венцы

    /** Венец башни современного города: у каждой культуры свой силуэт крыши. */
    void crown(double x, double y, double w, double d, double z) {
        double cx = x + w / 2;
        double cy = y + d / 2;
        switch (skin.crown) {
            case SPIRE -> pyramid(x + w * .3, y + d * .3, w * .4, d * .4, z, 18, rgb(190, 195, 205));
            case PAGODA -> {
                pagodaRoof(x, y, w, d, z, 12, p.roof, .2);
                pagodaRoof(x + w * .2, y + d * .2, w * .6, d * .6, z + 9, 10, p.roof, .12);
                spire(cx, cy, z + 17, 9, p.accent, .03);
            }
            case GOLD_DOME -> dome(cx, cy, Math.min(w, d) * .36, z, rgb(214, 176, 70), 1.0);
            case TURQUOISE_PYRAMID -> pyramid(x + w * .12, y + d * .12, w * .76, d * .76, z, 12, p.accent, .02);
            case SPIKES -> {
                for (int ix = 0; ix < 2; ix++) {
                    for (int iy = 0; iy < 2; iy++) {
                        pyramid(x + ix * (w - .12), y + iy * (d - .12), .12, .12, z, 9, p.stone);
                    }
                }
            }
            default -> dome(cx, cy, Math.min(w, d) * .34, z, rgb(110, 170, 150), .9);
        }
    }
}

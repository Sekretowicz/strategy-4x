package dev.game4x.assets.proc;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;

/** Центральные постройки городов: зал со стеллой, храм, собор, пагода, мечеть, пирамида, Дуомо и центры-небоскрёбы. */
abstract class LandmarkKit extends TowerKit {

    LandmarkKit(int style, int era, int level) {
        super(style, era, level);
    }

    /** Центральная постройка в квадрате со стороной {@code s} и углом ({@code x}, {@code y}); растёт с размером города. */
    void drawCentre(CitySkin.Centre c, double x, double y, double s) {
        double cx = x + s / 2;
        double cy = y + s / 2;
        double k = level == 0 ? .9 : level == 1 ? 1.0 : 1.15;
        double tcx = x + .05 + s * .5;
        double tcy = y + .15 + s * .475;
        switch (c) {
            case HALL_STELE -> {                     // большой зал и каменная стелла
                box(x - .15, y - .05, s * .8, s * .45, 12, 0, p.wood);
                gable(x - .15, y - .05, s * .8, s * .45, 12, 14, p.thatch, p.wood, true, .12);
                stele(x + s * .55, y + s * .78);
            }
            case PAVILION -> {                       // павильон на помосте
                box(x + .1, y + .1, s - .2, s - .2, 6, 0, p.stone);
                for (double ix : new double[] {.25, 1.35}) {
                    for (double iy : new double[] {.25, 1.35}) {
                        box(x + ix, y + iy, .12, .12, 20, 6, p.wood);
                    }
                }
                pagodaRoof(x + .1, y + .1, s - .2, s - .2, 26, 20, p.roof, .25);
            }
            case ZIGGURAT -> {
                double z = 0;
                for (int t = 0; t < 3; t++) {
                    double bw = s * (1.0 - t * .25);
                    box(cx - bw / 2, cy - bw / 2, bw, bw, 11, z, t % 2 == 0 ? p.mud : p.wall2);
                    z += 11;
                }
                box(cx - .25, cy - .25, .5, .5, 10, z, p.wall);
                dome(cx, cy, .2, z + 10, p.accent, 1.0);
            }
            case PYRAMID4 -> {                       // ступенчатая пирамида
                double z = 0;
                for (int t = 0; t < 4; t++) {
                    double bw = s * (1.05 - t * .22);
                    box(cx - bw / 2, cy - bw / 2, bw, bw, 10, z, t % 2 == 0 ? p.stone : p.wall2);
                    stairs(cx, cy, bw, z, 10, .12, 1.1);
                    z += 10;
                }
                box(cx - .22, cy - .22, .44, .44, 9, z, p.stone);
                pyramid(cx - .22, cy - .22, .44, .44, z + 9, 8, p.accent, .06);
            }
            case HALL_CONE -> {                      // большой зал и каменная башня-конус
                cyl(cx - .15, cy + .15, s * .42, 0, 12, p.mud);
                cone(cx - .15, cy + .15, s * .55, 12, 22, p.thatch);
                cyl(x + s * .95, y + .35, .3, 0, 38, p.stone);
                cone(x + s * .95, y + .35, .34, 38, 10, p.stone);
            }
            case TEMPLE -> {
                box(x, y + .1, s * 1.1, s * .8, 3, 0, p.wall2);
                colonnade(x + .12, y + .15, s * 1.1 - .24, 3, 18, 6, p.stone);
                box(x + .25, y + .3, s * 1.1 - .5, s * .4, 18, 3, p.wall);
                colonnade(x + .12, y + .1 + s * .8 - .14, s * 1.1 - .24, 3, 18, 6, p.stone);
                box(x + .05, y + .1, s * 1.1 - .1, s * .8, 3, 21, p.wall2);
                gable(x + .05, y + .1, s * 1.1 - .1, s * .8, 24, 9, p.roof, p.wall, false, .04);
            }
            case CHURCH -> {                         // церковь со шпилем
                box(x, y + .3, s * 1.1, s * .55, 22 * k, 0, p.stone, win(rgb(60, 80, 130), 1, 4));
                gable(x, y + .3, s * 1.1, s * .55, 22 * k, 14, p.slate, p.stone, true);
                box(x + s * 1.1 - .55, y + .15, .6, .85, 42 * k, 0, p.stone, win(rgb(50, 50, 60), 1, 1));
                pyramid(x + s * 1.1 - .55, y + .15, .6, .85, 42 * k, 26 * k, p.slate, .05);
            }
            case MINSTER -> minster(cx, cy, k);
            case GOTHIC -> gothicCathedral(cx, cy, k);
            case BASILICA -> basilica(cx, cy, k);
            case DOME_CHURCH -> domeChurch(cx, cy, k);
            case PAGODA -> {                         // пагода: 3, 5 или 7 ярусов по размеру города
                int tiers = level == 0 ? 3 : level == 1 ? 5 : 7;
                double z = 0;
                double w = s * .9;
                for (int t = 0; t < tiers; t++) {
                    double bw = w * (1 - t * .65 / tiers);
                    double bx = cx - bw / 2;
                    double by = cy - bw / 2;
                    box(bx, by, bw, bw, 11 * k, z, p.wall, win(p.wood, 1, 2));
                    pagodaRoof(bx, by, bw, bw, z + 11 * k, 9 * k, p.roof, .26);
                    z += 13 * k;
                }
                spire(cx, cy, z + 2, 16, p.accent, .05);
            }
            case MOSQUE -> {                         // мечеть с куполом и двумя минаретами
                cyl(x, y, .13, 0, 52 * k, p.wall);                   // дальний минарет стоит за зданием
                cone(x, y, .17, 52 * k, 14, p.accent);
                box(x + .1, y + .1, s - .2, s - .2, 20 * k, 0, p.wall, win(rgb(40, 100, 120), 1, 3));
                dome(cx, cy, s * .38, 20 * k, p.roof, 1.0);
                cyl(x + s, y + s, .13, 0, 52 * k, p.wall);           // ближний — перед ним
                cone(x + s, y + s, .17, 52 * k, 14, p.accent);
            }
            case PYRAMID5 -> {                       // большая ступенчатая пирамида с храмом
                double z = 0;
                for (int t = 0; t < 5; t++) {
                    double bw = s * (1.2 - t * .2);
                    box(cx - bw / 2, cy - bw / 2, bw, bw, 9, z, t % 2 == 0 ? p.stone : p.wall2);
                    stairs(cx, cy, bw, z, 9, .14, 1.12);
                    z += 9;
                }
                box(cx - .3, cy - .3, .6, .6, 12, z, p.wall);
                pyramid(cx - .3, cy - .3, .6, .6, z + 12, 12, p.accent, .1);
            }
            case MUD_MOSQUE -> {                     // глинобитная мечеть с шипастыми башнями
                Color col = p.wall;
                box(x, y + .2, s * 1.15, s * .85, 22 * k, 0, col, win(rgb(60, 40, 30), 1, 4));
                box(x + s * .3, y + .35, .55, .55, 44 * k, 22 * k, col);          // высокая башня стоит за передними
                pyramid(x + s * .3, y + .35, .55, .55, 66 * k, 14, shade(col, .92));
                for (int i = 0; i < 4; i++) {
                    double tx = x + .05 + i * (s * 1.15 - .4) / 3;
                    box(tx, y + s * .85 + .05, .32, .22, 32 * k, 0, col);
                    pyramid(tx, y + s * .85 + .05, .32, .22, 32 * k, 12, shade(col, .92));
                    for (int j = 0; j < 3; j++) {
                        box(tx - .05, y + s * .85 + .12, .05, .05, 2, 7 + j * 7, p.wood);
                    }
                }
            }
            case DUOMO -> duomo(x, y, s, k);
            case PLAIN_TOWER_STONE -> plainTower(cx, cy, s * .62, k, 0, rgb(206, 196, 176), rgb(96, 116, 146));
            case PLAIN_TOWER_SAND -> plainTower(cx, cy, s * .62, k, 0, rgb(214, 186, 148), p.accent);
            case COPPER_TOWER -> {
                box(x + .05, y + .15, s, s * .95, 10, 0, rgb(206, 198, 180), win(rgb(96, 116, 146), 1, 5));
                copperTower(tcx, tcy, s * .74, k * .85, 10);
            }
            case DECO_TOWER -> {
                box(x + .05, y + .15, s, s * .95, 10, 0, rgb(206, 198, 180), win(rgb(96, 116, 146), 1, 5));
                decoTower(tcx, tcy, s * .8, k * .9, 10, true);
            }
            case DOME_TOWER -> domeTower(x, y, s, k * .85);
            default -> clockTower(x, y, s, k * .8);
        }
    }

    /** Крестообразная церковь: неф, трансепт, шпиль над средокрестием и одна башня-шпиль на западном фасаде. */
    void minster(double cx, double cy, double k) {
        Color stone = shade(p.stone, 1.12);
        Color dark = rgb(54, 48, 52);
        double nh = 22 * k;
        box(cx - .4, cy - 1.1, .8, 1.7, nh, 0, stone, win(dark, 1, 2));
        gable(cx - .4, cy - 1.1, .8, 1.7, nh, 11, p.slate, stone, false, .05);
        box(cx - .7, cy - .3, 1.4, .5, nh, 0, stone, win(dark, 1, 3));
        gable(cx - .7, cy - .3, 1.4, .5, nh, 10, p.slate, stone, true, .04);
        pyramid(cx - .14, cy - .12, .28, .28, nh + 7, 30 * k, p.slate);
        westTower(cx - .28, cy + .5, .56, .5, 50 * k, stone, dark, k * .85);
        pointedArch(cx, cy + 1.0 + .004, .26, 0, 15, dark);
    }

    /** Базилика: неф под терракотовой крышей, фасад-фронтон с порталом и отдельная кампанила. */
    void basilica(double cx, double cy, double k) {
        Color dark = rgb(60, 50, 50);
        double nh = 17 * k;
        box(cx - .42, cy - .8, .84, 1.5, nh, 0, p.wall, win(p.accent, 1, 3));
        gable(cx - .42, cy - .8, .84, 1.5, nh, 10, p.roof, p.wall, false, .05);
        roundArch(cx, cy + .7 + .004, .26, 0, 12, dark);
        box(cx + .58, cy + .15, .34, .34, 46 * k, 0, p.wall, win(dark, 3, 1));
        pyramid(cx + .56, cy + .13, .38, .38, 46 * k, 16 * k, p.roof);
    }

    /** Церковь с куполом (город): уменьшенный собор Флоренции — полосатый мрамор, рёберный купол, апсиды, колокольня. */
    void domeChurch(double cx, double cy, double k) {
        florence(cx + .1, cy - .1, k, 1.0, false);
    }

    /**
     * Собор Флоренции: длинный неф в полосатом мраморе, восьмигранный барабан с круглыми окнами, терракотовый купол с белыми
     * рёбрами и фонарём, малые апсиды-полукупола спереди и высокая мраморная колокольня. {@code q} — масштаб, {@code grand} —
     * величественная версия (мегаполис): больше, три апсиды-купола, колокольня выше.
     */
    void florence(double cx, double cy, double k, double q, boolean grand) {
        Color marble = p.wall;
        Color green = rgb(70, 96, 76);
        // Неф идёт назад-влево от купола.
        double nl = (grand ? 1.5 : 1.15) * q;
        double nh = 13 * k * (grand ? 1.1 : 1);
        box(cx - nl, cy - .3 * q, nl, .6 * q, nh, 0, marble, win(green, 1, grand ? 6 : 4));
        gable(cx - nl, cy - .3 * q, nl, .6 * q, nh, 6, p.roof, marble, true, .03);
        // Барабан.
        double dr = .56 * q;
        double drumH = (grand ? 22 : 15) * k;
        cyl(cx, cy, dr, 0, drumH, marble);
        double wz = drumH;
        cyl(cx, cy, dr * .92, wz, 6, marble);
        for (int i = 0; i < 7; i++) {
            double a = -Math.PI / 4 + (i + .5) * Math.PI / 7;
            double r = dr * .92;
            double a1 = a - .1;
            double a2 = a + .1;
            poly(green, 0.8, cx + r * Math.cos(a1), cy + r * Math.sin(a1), wz + 1.5,
                    cx + r * Math.cos(a2), cy + r * Math.sin(a2), wz + 1.5,
                    cx + r * Math.cos(a2), cy + r * Math.sin(a2), wz + 4.5,
                    cx + r * Math.cos(a1), cy + r * Math.sin(a1), wz + 4.5);
        }
        // Купол, рёбра, фонарь и золотой шар.
        double domeZ = wz + 6;
        double hm = grand ? 1.25 : 1.15;
        dome(cx, cy, dr, domeZ, p.roof, hm);
        domeRibs(cx, cy, dr, domeZ, hm);
        double lz = domeZ + dr * Math.sqrt(2) * U * hm - 1;
        cyl(cx, cy, .08 * q, lz, 8, marble);
        pyramid(cx - .08 * q, cy - .08 * q, .16 * q, .16 * q, lz + 8, 7, marble);
        g.setColor(rgb(224, 184, 64));
        g.fill(new java.awt.geom.Ellipse2D.Double(sx(cx, cy) - 1.8, sy(cx, cy, lz + 16) - 1.8, 3.6, 3.6));
        // Апсиды-полукупола спереди (по x и по y).
        double[][] apses = grand
                ? new double[][] {{cx + dr + .12, cy - .1}, {cx + dr * .72, cy + dr * .72 + .12}, {cx - .1, cy + dr + .12}}
                : new double[][] {{cx + dr + .06, cy - .05}, {cx - .05, cy + dr + .06}};
        for (double[] a : apses) {
            cyl(a[0], a[1], .26 * q, 0, 9, marble);
            dome(a[0], a[1], .27 * q, 9, p.roof, .85);
        }
        // Колокольня — полосатая, отдельно спереди слева, рисуется последней.
        double bw = grand ? .46 : .38;
        double bh = (grand ? 70 : 52) * k;
        double bx = cx - nl * .7;
        double by = cy + .75 * q;
        box(bx - bw / 2, by - bw / 2, bw, bw, bh, 0, marble, win(green, grand ? 6 : 4, 1));
        box(bx - bw * .6, by - bw * .6, bw * 1.2, bw * 1.2, 7, bh, p.wall2, win(green, 1, 3));
        pyramid(bx - bw * .6, by - bw * .6, bw * 1.2, bw * 1.2, bh + 7, 9, p.roof, .03);
    }

    /** Полукруглая арка (проём портала) в плоскости {@code y}: ширина {@code w}, высота {@code h}. */
    void roundArch(double cx, double y, double w, double z0, double h, Color col) {
        double rv = Math.min(h * .4, w * U / 2);
        double[] pts = new double[3 * 11];
        pts[0] = cx - w / 2;
        pts[1] = y;
        pts[2] = z0;
        pts[3] = cx + w / 2;
        pts[4] = y;
        pts[5] = z0;
        for (int i = 0; i <= 8; i++) {
            double a = Math.PI * i / 8;
            pts[6 + i * 3] = cx + w / 2 * Math.cos(a);
            pts[7 + i * 3] = y;
            pts[8 + i * 3] = z0 + h - rv + rv * Math.sin(a);
        }
        face(col, pts);
    }

    /**
     * Готический собор Западной Европы: неф с аркбутанами, трансепт, шпиль над средокрестием и западный фасад с двумя
     * башнями-шпилями, стрельчатыми порталами и розой. Фасад смотрит на зрителя (грань +y), неф уходит назад.
     */
    void gothicCathedral(double cx, double cy, double k) {
        Color stone = shade(p.stone, 1.18);
        Color dark = rgb(54, 48, 52);
        double nh = 24 * k;
        for (int i = 0; i < 3; i++) {                                 // дальние аркбутаны
            flyingButtress(cx - .4, cy - 1.15 + i * .35, -1, nh, stone);
        }
        box(cx - .4, cy - 1.3, .8, 2.0, nh, 0, stone, win(dark, 1, 2));
        gable(cx - .4, cy - 1.3, .8, 2.0, nh, 12, p.slate, stone, false, .05);
        for (int i = 0; i < 3; i++) {                                 // ближние аркбутаны
            flyingButtress(cx + .4, cy - 1.15 + i * .35, 1, nh, stone);
        }
        box(cx - .78, cy - .25, 1.56, .55, nh, 0, stone, win(dark, 1, 3));      // трансепт
        gable(cx - .78, cy - .25, 1.56, .55, nh, 11, p.slate, stone, true, .04);
        pyramid(cx - .15, cy - .05, .3, .3, nh + 8, 40 * k, p.slate);            // шпиль над средокрестием
        double fy = cy + .62;
        double th = 58 * k;
        westTower(cx - .76, fy, .46, .56, th, stone, dark, k);
        double ch = 34 * k;                                                      // центральная часть фасада
        box(cx - .3, fy, .6, .5, ch, 0, stone);
        gable(cx - .3, fy, .6, .5, ch, 11, p.slate, stone, false, .03);
        double front = fy + .5 + .004;
        pointedArch(cx, front, .3, 0, 19, dark);
        double roseZ = 26 * k;
        double[] ring = new double[3 * 24];
        double[] glass = new double[3 * 24];
        for (int i = 0; i < 24; i++) {
            double a = Math.PI * 2 * i / 24;
            ring[i * 3] = cx + .15 * Math.cos(a);
            ring[i * 3 + 1] = front;
            ring[i * 3 + 2] = roseZ + 7.5 * Math.sin(a);
            glass[i * 3] = cx + .1 * Math.cos(a);
            glass[i * 3 + 1] = front;
            glass[i * 3 + 2] = roseZ + 5 * Math.sin(a);
        }
        poly(dark, 0.8, ring);
        poly(rgb(96, 108, 160), 0.8, glass);
        westTower(cx + .30, fy, .46, .56, th, stone, dark, k);
        pointedArch(cx - .76 + .23, fy + .56 + .004, .24, 0, 14, dark);
        pointedArch(cx + .30 + .23, fy + .56 + .004, .24, 0, 14, dark);
    }

    /** Башня западного фасада: ярусы стрельчатых окон, четыре пинакля и высокий сланцевый шпиль. */
    void westTower(double x, double y, double w, double d, double h, Color stone, Color dark, double k) {
        box(x, y, w, d, h, 0, stone, win(dark, 3, 1));
        pyramid(x - .02, y - .02, w + .04, d + .04, h, 40 * k, p.slate);
        for (int ix = 0; ix < 2; ix++) {
            for (int iy = 0; iy < 2; iy++) {
                pyramid(x + ix * (w - .07), y + iy * (d - .07), .07, .07, h, 9, p.slate);
            }
        }
    }

    /** Аркбутан: опора-контрфорс у стены нефа и летящая арка к ней; {@code side} — сторона нефа (-1 левая, 1 правая). */
    void flyingButtress(double wallX, double yi, int side, double nh, Color stone) {
        double pierX = side > 0 ? wallX + .22 : wallX - .34;
        box(pierX, yi, .12, .16, 17, 0, stone);
        pyramid(pierX, yi, .12, .16, 17, 7, shade(stone, .9));
        double inner = side > 0 ? pierX : pierX + .12;
        face(shade(stone, .9), wallX, yi + .03, nh - 4, wallX, yi + .13, nh - 4, inner, yi + .13, 15, inner, yi + .03, 15);
    }

    /** Стрельчатая арка (тёмный проём портала) в плоскости {@code y}: ширина {@code w}, высота {@code h}. */
    void pointedArch(double cx, double y, double w, double z0, double h, Color col) {
        face(col, cx - w / 2, y, z0, cx + w / 2, y, z0, cx + w / 2, y, z0 + h * .65, cx, y, z0 + h, cx - w / 2, y, z0 + h * .65);
    }

    /** Дуомо (мегаполис): величественный собор Флоренции — крупнее, с тремя апсидами и высокой колокольней. */
    void duomo(double x, double y, double s, double k) {
        florence(x + s * .8, y + s * .5, k, 1.5, true);
    }

    /** Белые рёбра на куполе: меридианы от основания к вершине. */
    void domeRibs(double cx, double cy, double rad, double z0, double hmul) {
        double rxs = rad * Math.sqrt(2) * U;
        double ox = sx(cx, cy);
        double oy = sy(cx, cy, z0);
        double hd = rxs * hmul;
        g.setColor(rgb(244, 240, 230));
        g.setStroke(new BasicStroke(1.6f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        for (double f : new double[] {-.82, -.45, 0, .45, .82}) {
            Path2D.Double rib = new Path2D.Double();
            for (int i = 0; i <= 16; i++) {
                double t = Math.PI / 2 * i / 16;
                double px = ox + f * rxs * Math.cos(t);
                double py = oy - hd * Math.sin(t);
                if (i == 0) {
                    rib.moveTo(px, py);
                } else {
                    rib.lineTo(px, py);
                }
            }
            g.draw(rib);
        }
    }

    /** Каменная стелла на подножии: крупная островерхая плита с высеченным солнечным знаком и рунами на лицевой грани. */
    void stele(double cx, double cy) {
        double m = 1.55;                             // крупнее обычного: главная примета древнего города
        Color stone = rgb(188, 184, 176);
        double slabZ = 4;
        double slabH = 34 * m;
        box(cx - .3 * m, cy - .16 * m, .6 * m, .32 * m, slabZ, 0, shade(stone, .9));
        box(cx - .2 * m, cy - .07 * m, .4 * m, .14 * m, slabH, slabZ, stone);
        pyramid(cx - .2 * m, cy - .07 * m, .4 * m, .14 * m, slabZ + slabH, 7 * m, shade(stone, 1.06));
        Color groove = rgb(70, 66, 62);
        double yf = cy + .07 * m;
        double zs = slabZ + 24 * m;                  // центр солнечного знака
        double[] ring = new double[3 * 24];
        double[] hole = new double[3 * 24];
        for (int i = 0; i < 24; i++) {
            double th = Math.PI * 2 * i / 24;
            ring[i * 3] = cx + .11 * m * Math.cos(th);
            ring[i * 3 + 1] = yf;
            ring[i * 3 + 2] = zs + 7.5 * m * Math.sin(th);
            hole[i * 3] = cx + .065 * m * Math.cos(th);
            hole[i * 3 + 1] = yf;
            hole[i * 3 + 2] = zs + 4.5 * m * Math.sin(th);
        }
        poly(groove, 0.8, ring);
        poly(stone, 0.9, hole);
        face(groove, cx - .015 * m, yf, zs - 1.5 * m, cx + .015 * m, yf, zs - 1.5 * m, cx + .015 * m, yf, zs + 1.5 * m,
                cx - .015 * m, yf, zs + 1.5 * m);
        // Руны ниже знака.
        face(groove, cx - .015 * m, yf, slabZ + 4 * m, cx + .015 * m, yf, slabZ + 4 * m, cx + .015 * m, yf, slabZ + 14 * m,
                cx - .015 * m, yf, slabZ + 14 * m);
        face(groove, cx - .09 * m, yf, slabZ + 11 * m, cx + .09 * m, yf, slabZ + 11 * m, cx + .09 * m, yf, slabZ + 12.5 * m,
                cx - .09 * m, yf, slabZ + 12.5 * m);
        face(groove, cx - .07 * m, yf, slabZ + 6.5 * m, cx + .07 * m, yf, slabZ + 6.5 * m, cx + .07 * m, yf, slabZ + 8 * m,
                cx - .07 * m, yf, slabZ + 8 * m);
    }
}

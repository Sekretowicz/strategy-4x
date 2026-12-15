package dev.game4x.assets.proc;

import dev.game4x.assets.RgbaImage;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Area;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Города для собственной графики: изометрические спрайты по стилю (культуре), эпохе и размеру. Всё рисуется кодом
 * (Java2D) из примитивов — коробки, усечённые пирамиды, двускатные крыши, цилиндры, конусы, купола, — детерминированно:
 * семя берётся из тройки (стиль, эпоха, размер). Листы-превью — {@code docs/city-previews/}, пересобирает их {@code CityPreview}.
 *
 * <p>Холст {@link #W}×{@link #H} (с запасом по краям) вдвое крупнее клетки ({@link ProcArt#SPRITE}): на экране его рисуют в половину размера,
 * mip-фильтр сохраняет мелкие детали. Мир 8×8 условных единиц лежит ромбом на клетке, центр ромба — в точке
 * ({@code W / 2}, {@link #ANCHOR}) считая сверху. Грунт не рисуется — город стоит на плитке рельефа: только мощёная
 * площадка, улицы, дома, фирменные здания культуры, главное здание, заводы и деревья вокруг. Стен у городов нет.
 */
final class CityArt {

    /** Стили: номера совпадают с {@link ProcArt#CITY_EURO} и далее. */
    static final int STYLES = 6;
    static final int ERAS = 4;
    static final int LEVELS = 3;

    /** Запас по бокам: площадка и дома большого города подходят к краям ромба клетки. */
    static final int W = 272;
    /** Запас снизу: площадка у ближнего угла клетки подходит к краю ромба. */
    static final int H = 272;
    static final int ANCHOR = 192;

    private static final int EURO = 0;
    private static final int ASIA = 1;
    private static final int MIDE = 2;
    private static final int MESO = 3;
    private static final int AFRI = 4;
    private static final int MEDI = 5;

    private static final double U = 16;
    private static final double N = 8;
    private static final double OX = W / 2.0;
    private static final double OY = ANCHOR - N * U / 2;
    /** Освещённость граней: левая, правая, верх. */
    private static final double L = 1.0;
    private static final double R = 0.74;
    private static final double T = 1.12;

    private static final BasicStroke OUTLINE = new BasicStroke(1.0f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND);

    private static final Color[] PASTELS = {rgb(236, 190, 160), rgb(240, 214, 150), rgb(190, 214, 196),
            rgb(226, 170, 170), rgb(220, 224, 200)};
    /** Гарлемские браунстоуны: бурый и красно-бурый кирпич и камень. */
    private static final Color[] BROWNSTONES = {rgb(128, 84, 62), rgb(146, 98, 70), rgb(112, 76, 64)};
    /** Деревянная обшивка старой американской застройки: белая, жёлтая, голубая, шалфейная, розовая. */
    private static final Color[] CLAPBOARD = {rgb(238, 232, 214), rgb(226, 206, 150), rgb(176, 196, 206), rgb(184, 200, 172),
            rgb(214, 176, 160)};
    /** Фасады башен современного города по стилям: стекло вперемешку с материалами своей культуры. */
    private static final Color[][] FACADES = {
            {rgb(118, 160, 192), rgb(150, 176, 196), rgb(190, 180, 170), rgb(160, 110, 95)},      // европейский: стекло, камень, кирпич
            {rgb(118, 160, 192), rgb(228, 224, 214), rgb(180, 90, 80), rgb(150, 176, 196)},       // восточноазиатский: белое, красное
            {rgb(222, 200, 152), rgb(210, 184, 140), rgb(150, 196, 200), rgb(232, 214, 172)},     // ближневосточный: песчаник
            {rgb(222, 214, 196), rgb(206, 198, 180), rgb(110, 184, 170), rgb(150, 176, 196)},     // мезо/американский: известняк, бирюза
            {rgb(214, 150, 104), rgb(200, 144, 98), rgb(228, 204, 156), rgb(150, 176, 196)},      // африканский: охра
            {rgb(238, 234, 224), rgb(214, 200, 176), rgb(200, 120, 90), rgb(150, 176, 196)}};     // средиземноморский: мрамор, терракота
    private static final Color[] AFRI_PAINT = {rgb(228, 204, 156), rgb(216, 152, 104), rgb(238, 232, 216), rgb(200, 170, 120)};

    private record Pal(Color wall, Color wall2, Color roof, Color roof2, Color stone, Color thatch, Color mud, Color brick,
                       Color slate, Color wood, Color paving, Color accent) {
    }

    private static Pal pal(int... v) {
        Color[] c = new Color[12];
        for (int i = 0; i < 12; i++) {
            c[i] = rgb(v[i * 3], v[i * 3 + 1], v[i * 3 + 2]);
        }
        return new Pal(c[0], c[1], c[2], c[3], c[4], c[5], c[6], c[7], c[8], c[9], c[10], c[11]);
    }

    private static final Pal[] PALS = {
            pal(234, 222, 196, 214, 196, 160, 178, 78, 54, 120, 70, 55, 160, 158, 150, 196, 168, 90,
                    176, 140, 100, 150, 74, 56, 84, 90, 104, 110, 78, 50, 168, 156, 132, 190, 40, 40),
            pal(240, 236, 224, 226, 214, 190, 70, 96, 98, 52, 70, 74, 170, 170, 165, 190, 164, 96,
                    190, 160, 120, 120, 118, 118, 60, 66, 76, 150, 40, 36, 188, 180, 160, 196, 150, 40),
            pal(226, 200, 152, 210, 178, 128, 60, 150, 160, 220, 180, 70, 214, 196, 160, 196, 170, 110,
                    204, 168, 120, 210, 184, 140, 200, 190, 170, 120, 80, 50, 222, 204, 160, 36, 120, 150),
            pal(200, 194, 172, 176, 170, 150, 170, 90, 60, 190, 160, 70, 184, 180, 160, 190, 160, 80,
                    190, 150, 100, 200, 120, 90, 150, 90, 70, 100, 70, 40, 172, 166, 140, 40, 150, 120),
            pal(200, 144, 98, 176, 122, 82, 150, 100, 70, 120, 132, 144, 188, 136, 96, 208, 178, 100,
                    192, 136, 92, 180, 112, 78, 128, 138, 150, 98, 68, 44, 208, 178, 130, 238, 228, 204),
            pal(238, 234, 224, 214, 200, 176, 196, 98, 62, 170, 80, 52, 206, 200, 188, 196, 170, 100,
                    205, 178, 130, 190, 110, 80, 160, 150, 140, 120, 84, 52, 200, 190, 170, 40, 110, 170)};

    private record Win(Color color, int rows, int cols) {
    }

    private final Graphics2D g;
    private final BufferedImage image;
    private final Random r;
    private final Pal p;
    private final int style;
    private final int era;
    private final int level;

    private CityArt(int style, int era, int level) {
        this.style = style;
        this.era = era;
        this.level = level;
        p = PALS[style];
        r = new Random(7919L * (style * ERAS * LEVELS + era * LEVELS + level) + 17);
        image = new BufferedImage(W, H, BufferedImage.TYPE_INT_ARGB);
        g = image.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
    }

    /** Город стиля {@code style} (0..4), эпохи {@code era} (0..3) и размера {@code level} (0..2: малый, город, мегаполис). */
    static RgbaImage build(int style, int era, int level) {
        CityArt art = new CityArt(style, era, level);
        art.city();
        art.g.dispose();
        return ProcArt.rgba(art.image);
    }

    // ---------------------------------------------------------------- примитивы

    private static Color rgb(int r, int g, int b) {
        return new Color(r, g, b);
    }

    private static Color shade(Color c, double f) {
        return new Color(clamp(c.getRed() * f), clamp(c.getGreen() * f), clamp(c.getBlue() * f));
    }

    private static int clamp(double v) {
        return (int) Math.max(0, Math.min(255, v));
    }

    private static int floorDiv(double v, double by) {
        return (int) Math.floor(v / by);
    }

    private double sx(double x, double y) {
        return OX + (x - y) * U;
    }

    private double sy(double x, double y, double z) {
        return OY + (x + y) * U / 2 - z;
    }

    /** Многоугольник по тройкам (x, y, z) в координатах мира. */
    private void poly(Color fill, double line, double... xyz) {
        Path2D.Float path = new Path2D.Float();
        for (int i = 0; i < xyz.length; i += 3) {
            float px = (float) sx(xyz[i], xyz[i + 1]);
            float py = (float) sy(xyz[i], xyz[i + 1], xyz[i + 2]);
            if (i == 0) {
                path.moveTo(px, py);
            } else {
                path.lineTo(px, py);
            }
        }
        path.closePath();
        g.setColor(fill);
        g.fill(path);
        g.setColor(shade(fill, line));
        g.setStroke(OUTLINE);
        g.draw(path);
    }

    private void face(Color fill, double... xyz) {
        poly(fill, 0.62, xyz);
    }

    /** Многоугольник в экранных координатах холста (пары x, y). */
    private void sface(Color fill, double line, double[] xy) {
        Path2D.Float path = new Path2D.Float();
        for (int i = 0; i < xy.length; i += 2) {
            if (i == 0) {
                path.moveTo(xy[i], xy[i + 1]);
            } else {
                path.lineTo(xy[i], xy[i + 1]);
            }
        }
        path.closePath();
        g.setColor(fill);
        g.fill(path);
        g.setColor(shade(fill, line));
        g.setStroke(OUTLINE);
        g.draw(path);
    }

    private void box(double x, double y, double w, double d, double h, double z0, Color col, Color top, Win win) {
        double z1 = z0 + h;
        face(shade(col, L), x, y + d, z0, x + w, y + d, z0, x + w, y + d, z1, x, y + d, z1);
        face(shade(col, R), x + w, y + d, z0, x + w, y, z0, x + w, y, z1, x + w, y + d, z1);
        face(top != null ? top : shade(col, T), x, y, z1, x + w, y, z1, x + w, y + d, z1, x, y + d, z1);
        if (win == null) {
            return;
        }
        for (int row = 0; row < win.rows; row++) {
            for (int c = 0; c < win.cols; c++) {
                double v0 = (row + .30) / win.rows;
                double v1 = (row + .70) / win.rows;
                double u0 = (c + .3) / win.cols;
                double u1 = (c + .7) / win.cols;
                poly(shade(win.color, L), 0.8, x + u0 * w, y + d, z0 + v0 * h, x + u1 * w, y + d, z0 + v0 * h,
                        x + u1 * w, y + d, z0 + v1 * h, x + u0 * w, y + d, z0 + v1 * h);
                int n = Math.max(1, (int) (win.cols * d / Math.max(w, .01) + .5));
                if (c >= n) {
                    continue;
                }
                double a0 = (c + .3) / n;
                double a1 = (c + .7) / n;
                poly(shade(win.color, R), 0.8, x + w, y + d - a0 * d, z0 + v0 * h, x + w, y + d - a1 * d, z0 + v0 * h,
                        x + w, y + d - a1 * d, z0 + v1 * h, x + w, y + d - a0 * d, z0 + v1 * h);
            }
        }
    }

    private void box(double x, double y, double w, double d, double h, double z0, Color col) {
        box(x, y, w, d, h, z0, col, null, null);
    }

    private void box(double x, double y, double w, double d, double h, double z0, Color col, Win win) {
        box(x, y, w, d, h, z0, col, null, win);
    }

    private static Win win(Color c, int rows, int cols) {
        return new Win(c, rows, cols);
    }

    /** Усечённая пирамида между двумя прямоугольниками {x, y, w, d, z}; верхний с нулевой шириной — остриё. */
    private void frustum(double[] b, double[] t, Color col) {
        double x0 = b[0], y0 = b[1], w0 = b[2], d0 = b[3], z0 = b[4];
        double x1 = t[0], y1 = t[1], w1 = t[2], d1 = t[3], z1 = t[4];
        face(shade(col, L), x0, y0 + d0, z0, x0 + w0, y0 + d0, z0, x1 + w1, y1 + d1, z1, x1, y1 + d1, z1);
        face(shade(col, R), x0 + w0, y0 + d0, z0, x0 + w0, y0, z0, x1 + w1, y1, z1, x1 + w1, y1 + d1, z1);
        if (w1 > 0 && d1 > 0) {
            face(shade(col, T), x1, y1, z1, x1 + w1, y1, z1, x1 + w1, y1 + d1, z1, x1, y1 + d1, z1);
        }
    }

    private void pyramid(double x, double y, double w, double d, double z, double rh, Color col, double ov) {
        frustum(new double[] {x - ov, y - ov, w + 2 * ov, d + 2 * ov, z}, new double[] {x + w / 2, y + d / 2, 0, 0, z + rh}, col);
    }

    private void pyramid(double x, double y, double w, double d, double z, double rh, Color col) {
        pyramid(x, y, w, d, z, rh, col, 0);
    }

    private void hip(double x, double y, double w, double d, double z, double rh, Color col, double ov) {
        double k = Math.min(w, d) / 2;
        frustum(new double[] {x - ov, y - ov, w + 2 * ov, d + 2 * ov, z},
                new double[] {x + k, y + k, Math.max(0, w - 2 * k), Math.max(0, d - 2 * k), z + rh}, col);
    }

    /** Крыша с широким пологим карнизом и крутым верхом. */
    private void pagodaRoof(double x, double y, double w, double d, double z, double rh, Color col, double ov) {
        frustum(new double[] {x - ov, y - ov, w + 2 * ov, d + 2 * ov, z + 2},
                new double[] {x + w * .12, y + d * .12, w * .76, d * .76, z + 2 + rh * .28}, col);
        frustum(new double[] {x + w * .12, y + d * .12, w * .76, d * .76, z + 2 + rh * .28},
                new double[] {x + w / 2, y + d / 2, 0, 0, z + rh}, col);
    }

    /** Двускатная крыша; конёк вдоль x или y ({@code ridgeX}). */
    private void gable(double x, double y, double w, double d, double z, double rh, Color col, Color wall, boolean ridgeX,
                       double ov) {
        x -= ov;
        y -= ov;
        w += 2 * ov;
        d += 2 * ov;
        if (ridgeX) {
            face(shade(wall, R), x + w, y, z, x + w, y + d, z, x + w, y + d / 2, z + rh);
            face(shade(col, L), x, y + d, z, x + w, y + d, z, x + w, y + d / 2, z + rh, x, y + d / 2, z + rh);
            poly(shade(col, R * 1.05), 0.7, x, y + d / 2, z + rh, x + w, y + d / 2, z + rh, x + w, y, z, x, y, z);
        } else {
            face(shade(wall, L), x, y + d, z, x + w, y + d, z, x + w / 2, y + d, z + rh);
            face(shade(col, R), x + w, y, z, x + w, y + d, z, x + w / 2, y + d, z + rh, x + w / 2, y, z + rh);
        }
    }

    private void gable(double x, double y, double w, double d, double z, double rh, Color col, Color wall, boolean ridgeX) {
        gable(x, y, w, d, z, rh, col, wall, ridgeX, 0.06);
    }

    private void sawtooth(double x, double y, double w, double d, double z, double rh, Color col, Color wall, int teeth) {
        double s = w / teeth;
        for (int i = 0; i < teeth; i++) {
            gable(x + i * s, y, s, d, z, rh, col, wall, true, 0);
        }
    }

    private static double[] ellipsePts(double cx, double cy, double z, double rad, double a0, double a1, int n) {
        double[] out = new double[(n + 1) * 3];
        for (int i = 0; i <= n; i++) {
            double a = a0 + (a1 - a0) * i / n;
            out[i * 3] = cx + rad * Math.cos(a);
            out[i * 3 + 1] = cy + rad * Math.sin(a);
            out[i * 3 + 2] = z;
        }
        return out;
    }

    private void cyl(double cx, double cy, double rad, double z0, double h, Color col) {
        double[][] arcs = {{-Math.PI / 4, Math.PI / 4, R}, {Math.PI / 4, Math.PI * .75, L}};
        for (double[] a : arcs) {
            double[] arc = ellipsePts(cx, cy, z0, rad, a[0], a[1], 10);
            double[] pts = new double[arc.length * 2];
            System.arraycopy(arc, 0, pts, 0, arc.length);
            for (int i = arc.length / 3 - 1, k = arc.length; i >= 0; i--, k += 3) {
                pts[k] = arc[i * 3];
                pts[k + 1] = arc[i * 3 + 1];
                pts[k + 2] = z0 + h;
            }
            poly(shade(col, a[2]), 0.78, pts);
        }
        face(shade(col, T), ellipsePts(cx, cy, z0 + h, rad, 0, Math.PI * 2, 24));
    }

    private void cone(double cx, double cy, double rad, double z0, double h, Color col) {
        double[][] arcs = {{-Math.PI / 4, Math.PI / 4, R}, {Math.PI / 4, Math.PI * .75, L}};
        for (double[] a : arcs) {
            double[] arc = ellipsePts(cx, cy, z0, rad, a[0], a[1], 10);
            double[] pts = new double[arc.length + 3];
            System.arraycopy(arc, 0, pts, 0, arc.length);
            pts[arc.length] = cx;
            pts[arc.length + 1] = cy;
            pts[arc.length + 2] = z0 + h;
            poly(shade(col, a[2]), 0.7, pts);
        }
    }

    private void dome(double cx, double cy, double rad, double z0, Color col, double hmul) {
        double rxs = rad * Math.sqrt(2) * U;
        double ox = sx(cx, cy);
        double oy = sy(cx, cy, z0);
        double ry = rxs / 2;
        double hd = rxs * hmul;
        for (int half = -1; half <= 1; half += 2) {
            double[] pts = new double[2 * 20];
            for (int i = 0; i <= 18; i++) {
                double a = Math.PI * i / 18;
                pts[i * 2] = ox + half * rxs * Math.cos(a);
                pts[i * 2 + 1] = oy - hd * Math.sin(a);
            }
            pts[38] = ox;
            pts[39] = oy;
            sface(shade(col, half == -1 ? R : L), 0.7, pts);
        }
        double[] lip = new double[26];
        for (int i = 0; i <= 12; i++) {
            double a = Math.PI * i / 12;
            lip[i * 2] = ox + rxs * Math.cos(a);
            lip[i * 2 + 1] = oy + ry * Math.sin(a);
        }
        sface(shade(col, 0.85), 0.6, lip);
        g.setColor(new Color(255, 255, 255, 70));
        g.fill(new Ellipse2D.Double(ox - rxs * .35, oy - hd * .75, rxs * .25, hd * .2));
    }

    /** Ряд из {@code n} колонн вдоль x на отрезке [x, x + w] при y. */
    private void colonnade(double x, double y, double w, double z, double h, int n, Color col) {
        for (int i = 0; i < n; i++) {
            box(x + i * (w - .09) / (n - 1), y, .09, .09, h, z, col);
        }
    }

    private void spire(double cx, double cy, double z, double h, Color col, double w) {
        pyramid(cx - w, cy - w, 2 * w, 2 * w, z, h, col);
    }

    private void smoke(double cx, double cy, double z, int n) {
        double x = sx(cx, cy);
        double y = sy(cx, cy, z);
        for (int i = 0; i < n; i++) {
            double rad = 5 + i * 2.2;
            g.setColor(new Color(95, 95, 100, 150 - i * 25));
            g.fill(new Ellipse2D.Double(x + i * 4 - rad, y - i * 9 - rad, rad * 2, rad * 2));
        }
    }

    private void tree(double x, double y) {
        double xs = sx(x, y);
        double ys = sy(x, y, 0);
        if (style == AFRI) {                         // акация: тонкий ствол и плоская крона
            Path2D.Double trunk = new Path2D.Double();
            trunk.moveTo(xs - 3, ys);
            trunk.lineTo(xs + 3, ys);
            trunk.lineTo(xs + 1.5, ys - 13);
            trunk.lineTo(xs - 1.5, ys - 13);
            trunk.closePath();
            g.setColor(rgb(110, 84, 60));
            g.fill(trunk);
            g.setColor(rgb(120, 140, 62));
            g.fill(new Ellipse2D.Double(xs - 11, ys - 22, 22, 11));
            g.setColor(rgb(70, 90, 40));
            g.setStroke(OUTLINE);
            g.draw(new Ellipse2D.Double(xs - 11, ys - 22, 22, 11));
            return;
        }
        if (style == MEDI) {                         // кипарисы и оливы
            boolean cypress = ((int) (x * 10) + (int) (y * 10)) % 2 == 0;
            g.setColor(rgb(90, 62, 40));
            g.fill(new java.awt.geom.Rectangle2D.Double(xs - 1, ys - 6, 2, 6));
            Ellipse2D.Double crown = cypress ? new Ellipse2D.Double(xs - 4, ys - 30, 8, 26)
                    : new Ellipse2D.Double(xs - 8, ys - 17, 16, 12);
            g.setColor(cypress ? rgb(46, 96, 58) : rgb(128, 150, 96));
            g.fill(crown);
            g.setColor(shade(cypress ? rgb(46, 96, 58) : rgb(128, 150, 96), .6));
            g.setStroke(OUTLINE);
            g.draw(crown);
            return;
        }
        Color leaf = style != MIDE ? rgb(60, 120, 60) : rgb(110, 140, 70);
        g.setColor(rgb(90, 62, 40));
        g.fill(new java.awt.geom.Rectangle2D.Double(xs - 1, ys - 7, 2, 7));
        double[][] blobs = {{0, -12, 7}, {-4, -9, 5}, {4, -9, 5}};
        for (int i = 0; i < blobs.length; i++) {
            double[] b = blobs[i];
            Ellipse2D.Double e = new Ellipse2D.Double(xs + b[0] - b[2], ys + b[1] - b[2], b[2] * 2, b[2] * 2);
            g.setColor(shade(leaf, 1.0 + .08 * i));
            g.fill(e);
            g.setColor(shade(leaf, .6));
            g.setStroke(OUTLINE);
            g.draw(e);
        }
    }

    // ---------------------------------------------------------------- дома

    private void house(double x, double y, double w, double d, double h) {
        if (era == 3) {
            modernHouse(x, y, w, d, h);
            return;
        }
        if (style == AFRI) {
            afriHouse(x, y, w, d, h);
            return;
        }
        double cx = x + w / 2;
        double cy = y + d / 2;
        if (era == 0) {
            switch (style) {
                case EURO -> {
                    if (r.nextDouble() < .6) {       // избушка: бревенчатые стены, крутая соломенная крыша
                        box(x, y, w, d, h * .8, 0, p.wood, win(rgb(40, 30, 24), 1, 1));
                        gable(x, y, w, d, h * .8, h * .75, p.thatch, p.wood, r.nextBoolean(), .1);
                    } else {                         // землянка: вкопана в землю, крыша в дёрне
                        box(x, y, w, d, h * .35, 0, rgb(118, 92, 62));
                        gable(x, y, w, d, h * .35, h * .5, rgb(104, 132, 70), rgb(118, 92, 62), r.nextBoolean(), .08);
                    }
                }
                case ASIA -> {
                    box(x, y, w, d, h * .75, 0, p.wood);
                    pagodaRoof(x, y, w, d, h * .75, h * .7, p.roof, .12);
                }
                case MIDE -> {
                    box(x, y, w, d, h * .8, 0, p.mud, win(rgb(60, 40, 30), 1, 1));
                    if (r.nextDouble() < .4) {
                        box(x + w * .1, y + d * .1, w * .35, d * .35, h * .4, h * .8, p.mud);
                    } else if (r.nextDouble() < .5) {
                        dome(cx, cy, Math.min(w, d) * .28, h * .8, p.accent, 1.0);
                    }
                }
                case MEDI -> {
                    box(x, y, w, d, h * .8, 0, p.mud, win(rgb(60, 40, 30), 1, 1));
                    hip(x, y, w, d, h * .8, h * .25, p.roof2, .06);
                }
                default -> {
                    box(x, y, w, d, h * .6, 0, p.mud);
                    gable(x, y, w, d, h * .6, h * .55, p.thatch, p.mud, r.nextBoolean(), .1);
                }
            }
        } else if (era == 1) {
            switch (style) {
                case EURO -> {
                    box(x, y, w, d, h, 0, p.wall, win(rgb(70, 60, 70), 1, 2));
                    gable(x, y, w, d, h, h * .65, p.roof, p.wall, r.nextBoolean());
                }
                case ASIA -> {
                    box(x, y, w, d, h * .8, 0, p.wall, win(p.wood, 1, 2));
                    pagodaRoof(x, y, w, d, h * .8, h * .7, p.roof, .22);
                }
                case MIDE -> {
                    box(x, y, w, d, h, 0, p.wall, win(rgb(50, 80, 90), 1, 2));
                    if (r.nextDouble() < .35) {
                        dome(cx, cy, Math.min(w, d) * .3, h, p.roof, 1.0);
                    }
                }
                case MEDI -> {
                    box(x, y, w, d, h, 0, p.wall, win(p.accent, 1, 2));
                    gable(x, y, w, d, h, h * .38, p.roof, p.wall, r.nextBoolean(), .07);
                }
                default -> {
                    box(x, y, w, d, h * .8, 0, p.wall, win(rgb(60, 50, 40), 1, 2));
                    hip(x, y, w, d, h * .8, h * .5, p.roof, .08);
                }
            }
        } else {
            int rows = Math.max(1, floorDiv(h, 11));
            switch (style) {
                case EURO -> {
                    Color col = r.nextDouble() < .7 ? p.brick : p.wall2;
                    box(x, y, w, d, h, 0, col, win(rgb(236, 220, 150), rows, 2));
                    gable(x, y, w, d, h, h * .32, p.slate, col, r.nextBoolean());
                    box(x + w * .65, y + d * .2, .14, .14, 8, h + h * .1, shade(col, .8));
                }
                case ASIA -> {
                    box(x, y, w, d, h, 0, p.brick, win(rgb(240, 220, 150), rows, 2));
                    pagodaRoof(x, y, w, d, h, h * .38, p.roof2, .12);
                }
                case MIDE -> {
                    box(x, y, w, d, h, 0, p.wall, win(p.accent, rows, 2));
                    box(x - .03, y - .03, w + .06, d + .06, 2.5, h, p.wall2);
                }
                case MEDI -> {
                    Color col = PASTELS[r.nextInt(PASTELS.length)];
                    box(x, y, w, d, h, 0, col, win(p.accent, rows, 2));
                    gable(x, y, w, d, h, h * .3, p.roof, col, r.nextBoolean(), .07);
                }
                default -> {                         // MESO: старая американская застройка XVIII–XIX веков
                    if (r.nextDouble() < .15) {      // браунстоун, как в Гарлеме: бурый кирпич, карниз, крыльцо
                        Color col = BROWNSTONES[r.nextInt(BROWNSTONES.length)];
                        box(x, y, w, d, h * .85, 0, col, win(rgb(236, 216, 150), Math.max(1, floorDiv(h * .85, 11)), 2));
                        box(x - .03, y - .03, w + .06, d + .06, 2.5, h * .85, shade(col, .85));
                        box(x + w * .35, y + d, w * .3, .1, 3, 0, p.stone);
                    } else {                         // деревянный дом с обшивкой и двускатной крышей, иногда с башенкой
                        Color col = CLAPBOARD[r.nextInt(CLAPBOARD.length)];
                        double hh = h * .6;
                        box(x, y, w, d, hh, 0, col, win(rgb(70, 80, 90), Math.max(1, floorDiv(hh, 11)), 2));
                        gable(x, y, w, d, hh, hh * .55, rgb(104, 96, 92), col, r.nextBoolean(), .08);
                        if (r.nextDouble() < .4) {   // викторианская башенка с бирюзовой пирамидкой, как у пирамид
                            box(x + w * .6, y + d * .6, w * .38, d * .38, hh * 1.25, 0, col);
                            pyramid(x + w * .58, y + d * .58, w * .42, d * .42, hh * 1.25, 8, p.accent, .02);
                        }
                    }
                }
            }
        }
    }

    private void afriHouse(double x, double y, double w, double d, double h) {
        double cx = x + w / 2;
        double cy = y + d / 2;
        double rad = Math.min(w, d) * .5;
        if (era == 0 || era == 1 && r.nextDouble() < .3) {
            cyl(cx, cy, rad * .92, 0, h * .75, p.mud);
            cone(cx, cy, rad * 1.22, h * .75, h * .9, p.thatch);
        } else if (era == 1) {
            box(x, y, w, d, h, 0, p.wall, win(rgb(60, 40, 30), 1, 2));
            spikes(x, y, w, d, h, p.wall2);
        } else {
            Color col = AFRI_PAINT[r.nextInt(AFRI_PAINT.length)];
            box(x, y, w, d, h, 0, col, win(rgb(70, 60, 60), Math.max(1, floorDiv(h, 11)), 2));
            spikes(x, y, w, d, h, shade(col, .85));
        }
    }

    private void modernHouse(double x, double y, double w, double d, double h) {
        if (r.nextDouble() < .4) {                  // невысокий дом с местной крышей
            Color col = r.nextInt(PASTELS.length + 1) == PASTELS.length ? rgb(236, 236, 236) : PASTELS[r.nextInt(PASTELS.length)];
            double hh = h * .55;
            box(x, y, w, d, hh, 0, col, win(rgb(90, 130, 170), Math.max(1, floorDiv(hh, 10)), 2));
            switch (style) {
                case EURO -> gable(x, y, w, d, hh, hh * .4, p.roof, col, r.nextBoolean());
                case ASIA -> pagodaRoof(x, y, w, d, hh, hh * .45, p.roof, .14);
                case MESO -> {
                    box(x - .03, y - .03, w + .06, d + .06, 2.5, hh, shade(col, .85));
                    if (r.nextDouble() < .55) {
                        stepCap(x, y, w, d, hh + 2.5, hh * .35, col);
                    } else if (r.nextDouble() < .4) {
                        waterTank(x + w * .3, y + d * .3, hh + 2.5);
                    }
                }
                case AFRI -> spikes(x, y, w, d, hh, shade(col, .85));
                case MEDI -> hip(x, y, w, d, hh, hh * .28, p.roof, .08);
                default -> box(x - .03, y - .03, w + .06, d + .06, 2.5, hh, p.wall2);
            }
        } else {                                     // башня из стекла и бетона
            Color glass = FACADES[style][r.nextInt(FACADES[style].length)];
            Color pane = style == MESO ? rgb(176, 236, 224) : rgb(206, 228, 244);
            double hh = Math.min(h * (1.4 + .9 * r.nextDouble()), 62);
            box(x, y, w, d, hh, 0, glass, win(pane, Math.max(2, floorDiv(hh, 6)), 3));
            if (hh > 38 && r.nextDouble() < .6) {
                box(x + w * .15, y + d * .15, w * .7, d * .7, hh * .25, hh, shade(glass, .9),
                        win(pane, 3, 2));
                hh += hh * .25;
            }
            if (style == MESO || r.nextDouble() < .45) {      // у американских башен навершие всегда
                crown(x, y, w, d, hh);
            } else {
                box(x + w * .25, y + d * .25, w * .3, d * .3, 5, hh, rgb(176, 178, 184));
            }
        }
    }

    // ---------------------------------------------------------------- американский город

    // ---------------------------------------------------------------- ближний восток

    /**
     * Башня с часами, как мекканская Абрадж аль-Бейт: кирпично-бурый ствол, широкий блок с гигантскими золотыми часами на
     * гранях, тёмно-зелёный стеклянный фонарь и золотой шпиль с полумесяцем; по углам низкие павильоны с золотыми куполами.
     * {@code hs} — множитель высоты.
     */
    private void clockTower(double x, double y, double s, double hs) {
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

    /** Золотой шар и полумесяц рогами вверх; ({@code px}, {@code py}) — точка на экране, где кончается шпиль. */
    private void crescent(double px, double py, Color gold) {
        g.setColor(gold);
        g.fill(new Ellipse2D.Double(px - 2, py - 3, 4, 4));
        Area moon = new Area(new Ellipse2D.Double(px - 7, py - 17, 14, 14));
        moon.subtract(new Area(new Ellipse2D.Double(px - 6, py - 20, 12, 12)));
        g.fill(moon);
        g.setColor(shade(gold, .6));
        g.setStroke(OUTLINE);
        g.draw(moon);
    }

    /** Башня средних размеров: бурый ствол, песчаный верх с аркадой, четыре минарета-шпиля и золотой купол с полумесяцем. */
    private void domeTower(double x, double y, double s, double hs) {
        double cx = x + s / 2;
        double cy = y + s / 2;
        Color brick = rgb(176, 104, 84);
        Color sand = rgb(228, 210, 166);
        Color gold = rgb(214, 172, 62);
        box(x - .05, y + .1, s * 1.05, s * .9, 8, 0, sand, win(rgb(120, 90, 70), 1, 6));
        double w = s * .52;
        double shaftH = 52 * hs;
        box(cx - w / 2, cy - w / 2, w, w, shaftH, 8, brick, win(rgb(236, 220, 180), Math.max(4, floorDiv(shaftH, 6)), 4));
        double z = 8 + shaftH;
        double w2 = w * .82;
        double upperH = 22 * hs;
        box(cx - w2 / 2, cy - w2 / 2, w2, w2, upperH, z, sand, win(p.accent, 2, 3));
        z += upperH;
        box(cx - w2 / 2 - .02, cy - w2 / 2 - .02, w2 + .04, w2 + .04, 3, z, gold);
        z += 3;
        for (int ix = -1; ix <= 1; ix += 2) {        // малые минареты на углах
            for (int iy = -1; iy <= 1; iy += 2) {
                double mx = cx + ix * (w2 / 2 - .05);
                double my = cy + iy * (w2 / 2 - .05);
                cyl(mx, my, .05, z - 3, 14, sand);
                cone(mx, my, .07, z + 11, 8, gold);
            }
        }
        dome(cx, cy, w2 * .46, z, gold, 1.0);
        double domeTop = z + w2 * .46 * Math.sqrt(2) * U;
        box(cx - .02, cy - .02, .04, .04, 12, domeTop - 2, gold);
        crescent(sx(cx, cy), sy(cx, cy, domeTop + 10), gold);
    }

    /** Угловой павильон комплекса: бурая башенка с золотым куполом. */
    private void flank(double x, double y, Color brick, Color gold) {
        box(x, y, .34, .34, 32, 8, brick, win(rgb(236, 220, 180), 4, 2));
        dome(x + .17, y + .17, .15, 40, gold, .9);
    }

    /** Золотые часы с белым циферблатом на двух видимых гранях блока. */
    private void clockFaces(double cx, double cy, double w, double zc, double a, double b) {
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

    /** Простой высокий прямоугольный дом с карнизом и машинным отделением: центр малого американского города. */
    private void plainTower(double cx, double cy, double bw, double hs, double z0, Color stone, Color pane) {
        double h = 84 * hs;
        box(cx - bw / 2, cy - bw / 2, bw, bw, h, z0, stone, win(pane, Math.max(4, floorDiv(h, 6)), 4));
        box(cx - bw / 2 - .03, cy - bw / 2 - .03, bw + .06, bw + .06, 3, z0 + h, shade(stone, .85));
        box(cx - bw * .2, cy - bw * .2, bw * .4, bw * .4, 7, z0 + h + 3, shade(stone, .9));
    }

    /**
     * Башня с высокой зелёной медной крышей-пирамидой, фонарём и иглой, как у нью-йоркского небоскрёба 1930 года:
     * каменный ствол с вертикальными пилонами, уступ и крутая крыша.
     */
    private void copperTower(double cx, double cy, double bw, double hs, double z0) {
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
        for (int ix = -1; ix <= 1; ix += 2) {        // башенки на плечах крыши
            for (int iy = -1; iy <= 1; iy += 2) {
                double tx = cx + ix * (w2 / 2 - .07) - .07;
                double ty = cy + iy * (w2 / 2 - .07) - .07;
                box(tx, ty, .14, .14, 8, z, stone);
                pyramid(tx - .01, ty - .01, .16, .16, z + 8, 6, green);
            }
        }
        double w3 = w2 * .92;
        frustum(new double[] {cx - w3 / 2, cy - w3 / 2, w3, w3, z}, new double[] {cx - w3 * .22, cy - w3 * .22, w3 * .44, w3 * .44, z + 30 * hs}, green);
        frustum(new double[] {cx - w3 * .22, cy - w3 * .22, w3 * .44, w3 * .44, z + 30 * hs}, new double[] {cx - .07, cy - .07, .14, .14, z + 52 * hs}, green);
        box(cx - .07, cy - .07, .14, .14, 12 * hs, z + 52 * hs, shade(green, .92));
        pyramid(cx - .09, cy - .09, .18, .18, z + 64 * hs, 8 * hs, green);
        box(cx - .015, cy - .015, .03, .03, 20 * hs, z + 72 * hs, rgb(190, 196, 204));
    }

    /** Верхний уступ дома с бирюзовым навершием: ступенчатые силуэты пирамид в современных домах. */
    private void stepCap(double x, double y, double w, double d, double z, double h, Color col) {
        box(x + w * .18, y + d * .18, w * .64, d * .64, h, z, col, win(rgb(236, 216, 150), 1, 2));
        pyramid(x + w * .3, y + d * .3, w * .4, d * .4, z + h, 6, p.accent, .02);
    }

    /** Четыре шипа по углам крыши глинобитного дома. */
    private void spikes(double x, double y, double w, double d, double z, Color col) {
        double[][] corners = {{x, y}, {x + w - .1, y}, {x, y + d - .1}, {x + w - .1, y + d - .1}};
        for (double[] c : corners) {
            pyramid(c[0], c[1], .1, .1, z, 5, col);
        }
    }

    /** Водонапорный бак на опорах, какие стоят на крышах американских домов; {@code z} — уровень крыши. */
    private void waterTank(double x, double y, double z) {
        for (int ix = 0; ix < 2; ix++) {
            for (int iy = 0; iy < 2; iy++) {
                box(x + ix * .17, y + iy * .17, .03, .03, 5, z, p.wood);
            }
        }
        cyl(x + .1, y + .1, .1, z + 5, 9, rgb(128, 90, 60));
        cone(x + .1, y + .1, .12, z + 14, 5, rgb(96, 70, 50));
    }

    /**
     * Небоскрёб в стиле арт-деко, как Крайслер или Эмпайр-стейт: четыре яруса с уступами. С {@code spire} — стальной венец
     * с солнечными арками и игла (такой один, в центре города), без — простой бирюзовый пирамидальный наконечник, как у
     * пирамид. {@code bw} — ширина нижнего яруса, {@code hs} — множитель высоты, {@code z0} — уровень земли под ним.
     */
    private void decoTower(double cx, double cy, double bw, double hs, double z0, boolean spire) {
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

    // ---------------------------------------------------------------- фирменные здания

    /** Венец башни современного города: у каждой культуры свой силуэт крыши. */
    private void crown(double x, double y, double w, double d, double z) {
        double cx = x + w / 2;
        double cy = y + d / 2;
        switch (style) {
            case EURO -> pyramid(x + w * .3, y + d * .3, w * .4, d * .4, z, 18, rgb(190, 195, 205));
            case ASIA -> {
                pagodaRoof(x, y, w, d, z, 12, p.roof, .2);
                pagodaRoof(x + w * .2, y + d * .2, w * .6, d * .6, z + 9, 10, p.roof, .12);
                spire(cx, cy, z + 17, 9, p.accent, .03);
            }
            case MIDE -> dome(cx, cy, Math.min(w, d) * .36, z, rgb(214, 176, 70), 1.0);
            case MESO -> pyramid(x + w * .12, y + d * .12, w * .76, d * .76, z, 12, p.accent, .02);    // как навершие пирамиды
            case AFRI -> {
                for (int ix = 0; ix < 2; ix++) {
                    for (int iy = 0; iy < 2; iy++) {
                        pyramid(x + ix * (w - .12), y + iy * (d - .12), .12, .12, z, 9, p.stone);
                    }
                }
            }
            default -> dome(cx, cy, Math.min(w, d) * .34, z, rgb(110, 170, 150), .9);
        }
    }

    /** Фирменное здание культуры на месте обычного дома; влезает в тот же участок (w, d). */
    private void icon(double x, double y, double w, double d) {
        double cx = x + w / 2;
        double cy = y + d / 2;
        double m = Math.min(w, d);
        switch (style) {
            case EURO -> {
                if (era == 0) {                      // длинный дом с огромной соломенной крышей
                    box(x - .05, y + d * .1, w + .1, d * .8, 11, 0, p.wood, win(rgb(50, 40, 30), 1, 2));
                    gable(x - .05, y + d * .1, w + .1, d * .8, 11, 13, p.thatch, p.wood, true, .1);
                } else {                             // церковь со шпилем (и среди небоскрёбов)
                    box(x, y + d * .25, w, d * .5, 17, 0, p.stone, win(rgb(60, 80, 130), 1, 3));
                    gable(x, y + d * .25, w, d * .5, 17, 9, p.slate, p.stone, true);
                    box(x + w * .62, y + d * .1, w * .38, d * .8, 32, 0, p.stone, win(rgb(50, 50, 60), 1, 1));
                    pyramid(x + w * .62, y + d * .1, w * .38, d * .8, 32, 22, p.slate, .03);
                }
            }
            case ASIA -> {
                if (era == 0) {                      // павильон на помосте
                    box(x + .03, y + .03, w - .06, d - .06, 4, 0, p.stone);
                    for (double ix : new double[] {.08, w - .17}) {
                        for (double iy : new double[] {.08, d - .17}) {
                            box(x + ix, y + iy, .09, .09, 16, 4, p.wood);
                        }
                    }
                    pagodaRoof(x, y, w, d, 20, 12, p.roof, .15);
                } else {                             // пагода (в современном городе — выше)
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
            }
            case MIDE -> {
                if (era == 0) {                      // малый зиккурат
                    double z = 0;
                    for (int t = 0; t < 3; t++) {
                        double bw = m * (1.15 - t * .3);
                        box(cx - bw / 2, cy - bw / 2, bw, bw, 7, z, t % 2 == 0 ? p.mud : p.wall2);
                        z += 7;
                    }
                    dome(cx, cy, .12, z, p.accent, 1.0);
                } else {                             // мечеть с куполом и минаретом
                    box(x, y, w, d, 15, 0, p.wall, win(p.accent, 1, 2));
                    dome(cx, cy, m * .36, 15, p.roof, 1.0);
                    cyl(x + w * .95, y + d * .1, .08, 0, 42, p.wall);
                    cone(x + w * .95, y + d * .1, .11, 42, 11, p.roof2);
                }
            }
            case MESO -> {
                if (era <= 1) {                      // малая ступенчатая пирамида
                    double z = 0;
                    for (int t = 0; t < 3; t++) {
                        double bw = m * (1.15 - t * .3);
                        box(cx - bw / 2, cy - bw / 2, bw, bw, 7, z, t % 2 == 0 ? p.stone : p.wall2);
                        stairs(cx, cy, bw, z, 7, .07, 1.1);
                        z += 7;
                    }
                    box(cx - .1, cy - .1, .2, .2, 5, z, p.stone);
                    pyramid(cx - .12, cy - .12, .24, .24, z + 5, 5, p.accent, .02);
                } else if (era == 2) {               // белая церковь с колокольней, как в Новой Англии
                    Color white = rgb(240, 236, 226);
                    box(x, y + d * .25, w, d * .5, 15, 0, white, win(rgb(70, 80, 90), 1, 3));
                    gable(x, y + d * .25, w, d * .5, 15, 8, rgb(104, 96, 92), white, true);
                    box(x + w * .6, y + d * .15, w * .4, d * .7, 28, 0, white, win(rgb(70, 80, 90), 1, 1));
                    pyramid(x + w * .6, y + d * .15, w * .4, d * .7, 28, 22, p.accent, .02);
                } else {                             // небоскрёб арт-деко поменьше
                    decoTower(cx, cy, m * .95, .6, 0, false);
                }
            }
            case AFRI -> {
                if (era == 0) {                      // каменная башня-конус
                    cyl(cx, cy, m * .4, 0, 32, p.stone);
                    cone(cx, cy, m * .45, 32, 9, p.stone);
                } else {                             // глинобитная мечеть с шипастыми башнями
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
            }
            default -> {                             // MEDI
                if (era == 0) {                      // малый храм
                    box(x, y, w, d, 2, 0, p.wall2);
                    colonnade(x + .06, y + .08, w - .12, 2, 13, 4, p.stone);
                    box(x + .15, y + .2, w - .3, d - .4, 13, 2, p.wall);
                    colonnade(x + .06, y + d - .17, w - .12, 2, 13, 4, p.stone);
                    box(x + .02, y, w - .04, d, 2, 15, p.wall2);
                    gable(x + .02, y, w - .04, d, 17, 7, p.roof, p.wall, false, .03);
                } else if (era == 1) {               // акведук
                    box(x - .05, y + d * .3, w + .1, d * .35, 18, 0, p.stone);
                    for (int i = 0; i < 3; i++) {
                        double ax = x - .05 + (i + .2) * (w + .1) / 3;
                        double aw = (w + .1) / 3 * .6;
                        poly(rgb(70, 60, 50), 0.8, ax, y + d * .65, 0, ax + aw, y + d * .65, 0, ax + aw, y + d * .65, 11,
                                ax, y + d * .65, 11);
                    }
                    box(x - .05, y + d * .38, w + .1, d * .2, 3, 18, rgb(120, 160, 190));
                } else if (era == 2) {               // здание с колоннадой и фронтоном
                    box(x, y, w, d, 17, 0, p.stone, win(rgb(60, 80, 110), 1, 3));
                    colonnade(x + .05, y + d, w - .1, 0, 17, 4, p.wall);
                    gable(x, y, w, d, 17, 7, p.roof, p.wall, false);
                } else {                             // классическое здание с зелёным куполом
                    box(x, y, w, d, 16, 0, p.wall, win(rgb(120, 160, 190), 1, 3));
                    colonnade(x + .05, y + d, w - .1, 0, 16, 4, p.stone);
                    dome(cx, cy, m * .32, 16, rgb(110, 170, 150), .9);
                }
            }
        }
    }

    // ---------------------------------------------------------------- главное здание

    /**
     * Главное здание в центре. В древности у каждой культуры своё; со второй эпохи — один и тот же памятник культуры
     * (собор, пагода, мечеть, пирамида...), который остаётся во всех следующих эпохах.
     */
    private void landmark(double x, double y, double s) {
        if (era >= 1) {
            monument(x, y, s);
            return;
        }
        switch (style) {
            case EURO -> {                   // большой зал и каменная стелла
                box(x - .15, y - .05, s * .8, s * .45, 12, 0, p.wood);
                gable(x - .15, y - .05, s * .8, s * .45, 12, 14, p.thatch, p.wood, true, .12);
                stele(x + s * .55, y + s * .78);
            }
            case ASIA -> {                   // павильон на помосте
                box(x + .1, y + .1, s - .2, s - .2, 6, 0, p.stone);
                for (double ix : new double[] {.25, 1.35}) {
                    for (double iy : new double[] {.25, 1.35}) {
                        box(x + ix, y + iy, .12, .12, 20, 6, p.wood);
                    }
                }
                pagodaRoof(x + .1, y + .1, s - .2, s - .2, 26, 20, p.roof, .25);
            }
            case MIDE -> {                   // зиккурат
                double cx = x + s / 2;
                double cy = y + s / 2;
                double z = 0;
                for (int t = 0; t < 3; t++) {
                    double bw = s * (1.0 - t * .25);
                    box(cx - bw / 2, cy - bw / 2, bw, bw, 11, z, t % 2 == 0 ? p.mud : p.wall2);
                    z += 11;
                }
                box(cx - .25, cy - .25, .5, .5, 10, z, p.wall);
                dome(cx, cy, .2, z + 10, p.accent, 1.0);
            }
            case MESO -> {                   // ступенчатая пирамида
                double cx = x + s / 2;
                double cy = y + s / 2;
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
            case AFRI -> {                   // большой зал и каменная башня-конус
                double cx = x + s / 2;
                double cy = y + s / 2;
                cyl(cx - .15, cy + .15, s * .42, 0, 12, p.mud);
                cone(cx - .15, cy + .15, s * .55, 12, 22, p.thatch);
                cyl(x + s * .95, y + .35, .3, 0, 38, p.stone);
                cone(x + s * .95, y + .35, .34, 38, 10, p.stone);
            }
            default -> {                     // MEDI: храм
                box(x, y + .1, s * 1.1, s * .8, 3, 0, p.wall2);
                colonnade(x + .12, y + .15, s * 1.1 - .24, 3, 18, 6, p.stone);
                box(x + .25, y + .3, s * 1.1 - .5, s * .4, 18, 3, p.wall);
                colonnade(x + .12, y + .1 + s * .8 - .14, s * 1.1 - .24, 3, 18, 6, p.stone);
                box(x + .05, y + .1, s * 1.1 - .1, s * .8, 3, 21, p.wall2);
                gable(x + .05, y + .1, s * 1.1 - .1, s * .8, 24, 9, p.roof, p.wall, false, .04);
            }
        }
    }

    /** Памятник культуры: стоит в центре со второй эпохи до конца, размер растёт с размером города. */
    private void monument(double x, double y, double s) {
        double cx = x + s / 2;
        double cy = y + s / 2;
        double k = level == 0 ? .9 : level == 1 ? 1.0 : 1.15;
        switch (style) {
            case EURO -> {                   // собор со шпилем
                box(x, y + .3, s * 1.1, s * .55, 22 * k, 0, p.stone, win(rgb(60, 80, 130), 1, 4));
                gable(x, y + .3, s * 1.1, s * .55, 22 * k, 14, p.slate, p.stone, true);
                box(x + s * 1.1 - .55, y + .15, .6, .85, 42 * k, 0, p.stone, win(rgb(50, 50, 60), 1, 1));
                pyramid(x + s * 1.1 - .55, y + .15, .6, .85, 42 * k, 26 * k, p.slate, .05);
            }
            case ASIA -> {                   // пятиярусная пагода
                double z = 0;
                double w = s * .9;
                for (int t = 0; t < 5; t++) {
                    double bw = w * (1 - t * .13);
                    double bx = cx - bw / 2;
                    double by = cy - bw / 2;
                    box(bx, by, bw, bw, 11 * k, z, p.wall, win(p.wood, 1, 2));
                    pagodaRoof(bx, by, bw, bw, z + 11 * k, 9 * k, p.roof, .26);
                    z += 13 * k;
                }
                spire(cx, cy, z + 2, 16, p.accent, .05);
            }
            case MIDE -> {
                if (era >= 2) {              // центр зависит от размера; мечети остаются среди домов
                    if (level == 0) {                // малый город: просто заметный высотный дом
                        plainTower(cx, cy, s * .62, k, 0, rgb(214, 186, 148), p.accent);
                    } else if (level == 1) {         // город: башня с золотым куполом и полумесяцем
                        domeTower(x, y, s, k * .85);
                    } else {                         // мегаполис: башня с гигантскими часами, как в Мекке
                        clockTower(x, y, s, k * .8);
                    }
                } else {                     // мечеть с куполом и двумя минаретами
                    box(x + .1, y + .1, s - .2, s - .2, 20 * k, 0, p.wall, win(rgb(40, 100, 120), 1, 3));
                    dome(cx, cy, s * .38, 20 * k, p.roof, 1.0);
                    double[][] minarets = {{x - .1, y - .1}, {x + s - .1, y + s - .1}};
                    for (double[] m : minarets) {
                        cyl(m[0] + .1, m[1] + .1, .13, 0, 52 * k, p.wall);
                        cone(m[0] + .1, m[1] + .1, .17, 52 * k, 14, p.accent);
                    }
                }
            }
            case MESO -> {
                if (era >= 2) {              // американский город: центр зависит от размера
                    double tcx = x + .05 + s * .5;
                    double tcy = y + .15 + s * .475;
                    if (level == 0) {                // малый город: просто заметный прямоугольный высотный дом
                        plainTower(cx, cy, s * .62, k, 0, rgb(206, 196, 176), rgb(96, 116, 146));
                    } else {
                        box(x + .05, y + .15, s, s * .95, 10, 0, rgb(206, 198, 180), win(rgb(96, 116, 146), 1, 5));
                        if (level == 1) {            // город: башня с зелёной медной крышей-пирамидой
                            copperTower(tcx, tcy, s * .74, k * .85, 10);
                        } else {                     // мегаполис: небоскрёб арт-деко со шпилем
                            decoTower(tcx, tcy, s * .8, k * .9, 10, true);
                        }
                    }
                } else {                     // большая ступенчатая пирамида с храмом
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
            }
            case AFRI -> {                   // глинобитная мечеть с шипастыми башнями
                Color col = p.wall;
                box(x, y + .2, s * 1.15, s * .85, 22 * k, 0, col, win(rgb(60, 40, 30), 1, 4));
                for (int i = 0; i < 4; i++) {
                    double tx = x + .05 + i * (s * 1.15 - .4) / 3;
                    box(tx, y + s * .85 + .05, .32, .22, 32 * k, 0, col);
                    pyramid(tx, y + s * .85 + .05, .32, .22, 32 * k, 12, shade(col, .92));
                    for (int j = 0; j < 3; j++) {
                        box(tx - .05, y + s * .85 + .12, .05, .05, 2, 7 + j * 7, p.wood);
                    }
                }
                box(x + s * .3, y + .35, .55, .55, 44 * k, 22 * k, col);
                pyramid(x + s * .3, y + .35, .55, .55, 66 * k, 14, shade(col, .92));
            }
            default -> duomo(x, y, s, k);
        }
    }

    /**
     * Флорентийский собор: терракотовый купол с белыми рёбрами на барабане, малые апсиды, неф и отдельная колокольня.
     * Неф уходит назад, апсиды и колокольня — вперёд.
     */
    private void duomo(double x, double y, double s, double k) {
        double cx = x + s * .62;
        double cy = y + s * .5;
        Color marble = p.wall;
        // Неф.
        box(x - .15, cy - .3, s * .62, .6, 14 * k, 0, marble, win(rgb(70, 90, 70), 1, 3));
        gable(x - .15, cy - .3, s * .62, .6, 14 * k, 7, p.roof, marble, true, .03);
        // Средокрестие и барабан с окнами.
        cyl(cx, cy, .62, 0, 14 * k, marble);
        double drumZ = 14 * k;
        cyl(cx, cy, .52, drumZ, 8, marble);
        for (int i = 0; i < 7; i++) {
            double a = -Math.PI / 4 + (i + .5) * Math.PI / 7;
            double a1 = a - .1;
            double a2 = a + .1;
            poly(rgb(70, 90, 70), 0.8, cx + .52 * Math.cos(a1), cy + .52 * Math.sin(a1), drumZ + 2,
                    cx + .52 * Math.cos(a2), cy + .52 * Math.sin(a2), drumZ + 2,
                    cx + .52 * Math.cos(a2), cy + .52 * Math.sin(a2), drumZ + 6,
                    cx + .52 * Math.cos(a1), cy + .52 * Math.sin(a1), drumZ + 6);
        }
        // Малые апсиды перед средокрестием.
        double[][] apses = {{cx + .72, cy - .05}, {cx + .52, cy + .52}, {cx - .05, cy + .72}};
        for (double[] a : apses) {
            cyl(a[0], a[1], .26, 0, 9, marble);
            dome(a[0], a[1], .27, 9, p.roof, .85);
        }
        // Купол, рёбра и фонарь.
        double domeZ = drumZ + 8;
        dome(cx, cy, .62, domeZ, p.roof, 1.1);
        domeRibs(cx, cy, .62, domeZ, 1.1);
        double lanternZ = domeZ + .62 * Math.sqrt(2) * U * 1.1 - 1;
        cyl(cx, cy, .08, lanternZ, 7, marble);
        pyramid(cx - .08, cy - .08, .16, .16, lanternZ + 7, 6, marble);
        g.setColor(rgb(224, 184, 64));
        g.fill(new Ellipse2D.Double(sx(cx, cy) - 1.8, sy(cx, cy, lanternZ + 13.5) - 1.8, 3.6, 3.6));
        // Колокольня.
        box(x + s * .2, y + s * .95, .42, .42, 56 * k, 0, marble, win(rgb(70, 80, 70), 4, 1));
        pyramid(x + s * .2, y + s * .95, .42, .42, 56 * k, 9, p.roof, .04);
    }

    /** Белые рёбра на куполе: меридианы от основания к вершине. */
    private void domeRibs(double cx, double cy, double rad, double z0, double hmul) {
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
    private void stele(double cx, double cy) {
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

    /** Лестница на передней грани яруса пирамиды. */
    private void stairs(double cx, double cy, double bw, double z, double h, double half, double light) {
        face(shade(p.wall, light), cx - half, cy + bw / 2, z, cx + half, cy + bw / 2, z, cx + half, cy + bw / 2, z + h,
                cx - half, cy + bw / 2, z + h);
    }

    /** Завод с дымящей трубой: появляется в индустриальную эпоху и остаётся в современной. */
    private void factory(double x, double y, double w, double d) {
        Color wall = era == 3 ? rgb(176, 180, 188) : rgb(150, 78, 58);
        box(x, y, w, d, 13, 0, wall, win(rgb(240, 220, 140), 1, 3));
        sawtooth(x, y, w, d, 13, 5, era == 3 ? rgb(110, 118, 130) : p.slate, wall, 3);
        cyl(x + w * .8, y + d * .22, .1, 0, 50, rgb(143, 74, 55));
        smoke(x + w * .8, y + d * .22, 52, 3);
    }

    // ---------------------------------------------------------------- город

    private record Item(double key, Runnable draw) {
    }

    private void city() {
        Color paving = era == 3 ? rgb(142, 144, 150) : p.paving;
        double rad = level == 0 ? 2.4 : level == 1 ? 3.0 : 3.55;
        double c = N / 2;
        double fp = rad + .3;
        // Мощёная площадка и две улицы.
        poly(shade(paving, .96), .85, c - fp, c - fp, 0, c + fp, c - fp, 0, c + fp, c + fp, 0, c - fp, c + fp, 0);
        poly(shade(paving, 1.1), 1.0, c - .18, c - fp, 0, c + .18, c - fp, 0, c + .18, c + fp, 0, c - .18, c + fp, 0);
        poly(shade(paving, 1.1), 1.0, c - fp, c - .18, 0, c + fp, c - .18, 0, c + fp, c + .18, 0, c - fp, c + .18, 0);

        List<Item> items = new ArrayList<>();
        double ls = level == 0 ? 1.6 : 1.8;
        double lx = c - ls / 2 - (level > 0 ? .1 : 0);
        items.add(new Item(lx + ls + lx + ls, () -> landmark(lx, lx, ls)));
        double hmul = level == 0 ? 1.05 : level == 1 ? 1.2 : 1.4;
        double baseH = new double[] {11, 19, 26, 24}[era];
        List<double[]> lots = new ArrayList<>();
        // Американские города поздних эпох строятся и вдоль центральной улицы: к обычным кварталам добавляется несколько домов.
        boolean[][] extra = new boolean[(int) N][(int) N];
        if (style == MESO && era >= 2) {
            List<int[]> spots = new ArrayList<>();
            for (int i = 0; i < (int) N; i++) {
                for (int j = 0; j < (int) N; j++) {
                    double gx = i + .5;
                    double gy = j + .5;
                    if (Math.abs(gx - c) < .75 && Math.hypot(gx - c, gy - c) <= rad
                            && !(Math.abs(gx - c) < ls / 2 + .55 && Math.abs(gy - c) < ls / 2 + .55)) {
                        spots.add(new int[] {i, j});
                    }
                }
            }
            for (int n = Math.min(spots.size(), level + 2); n > 0; n--) {
                int[] pick = spots.remove(r.nextInt(spots.size()));
                extra[pick[0]][pick[1]] = true;
            }
        }
        for (int i = 0; i < (int) N; i++) {
            for (int j = 0; j < (int) N; j++) {
                double gx = i + .5;
                double gy = j + .5;
                double dist = Math.hypot(gx - c, gy - c);
                if (dist > rad || Math.abs(gx - c) < .75 && !extra[i][j]) {
                    continue;
                }
                if (Math.abs(gx - c) < .5 || Math.abs(gy - c) < .5) {
                    continue;
                }
                if (Math.abs(gx - c) < ls / 2 + .55 && Math.abs(gy - c) < ls / 2 + .55) {
                    continue;
                }
                if (style == EURO && era == 0 && Math.hypot(gx - (lx + ls * .55), gy - (lx + ls * .78)) < 1.25) {
                    continue;                // вокруг стеллы — свободная площадка
                }
                double w = .62 + .24 * r.nextDouble();
                double d = .62 + .24 * r.nextDouble();
                double x = i + (1 - w) / 2 + (r.nextDouble() - .5) * .1;
                double y = j + (1 - d) / 2 + (r.nextDouble() - .5) * .1;
                double centr = 1.0 + Math.max(0, (rad - dist) / rad) * (era >= 2 ? .55 : .25);
                double h = baseH * hmul * (.8 + .3 * r.nextDouble()) * centr;
                // Дома прямо перед памятником (на экране под ним) низкие, чтобы не закрывать его.
                double dx = gx - c;
                double dy = gy - c;
                boolean front = Math.abs(dx - dy) < 2.4 && dx + dy > .4;
                lots.add(new double[] {x, y, w, d, front ? Math.min(h, 9) : h, front ? 1 : 0});
            }
        }
        // Часть кварталов — фирменные здания культуры: пагоды, мечети, храмы, ступенчатые пирамиды.
        boolean[] iconic = new boolean[lots.size()];
        int free = 0;
        for (double[] lot : lots) {
            free += lot[5] == 0 ? 1 : 0;
        }
        for (int n = 0, want = Math.min(free, level == 0 ? 2 : level == 1 ? 4 : 6); n < want; ) {
            int pick = r.nextInt(lots.size());
            if (!iconic[pick] && lots.get(pick)[5] == 0) {
                iconic[pick] = true;
                n++;
            }
        }
        // С индустриальной эпохи — заводы с дымящими трубами (остаются и в современности).
        boolean[] plant = new boolean[lots.size()];
        if (era >= 2) {
            for (int n = 0, want = Math.min(Math.max(0, free - 2), level == 0 ? 1 : level == 1 ? 2 : 3); n < want; ) {
                int pick = r.nextInt(lots.size());
                if (!iconic[pick] && !plant[pick] && lots.get(pick)[5] == 0) {
                    plant[pick] = true;
                    n++;
                }
            }
        }
        for (int i = 0; i < lots.size(); i++) {
            double[] lot = lots.get(i);
            double x = lot[0];
            double y = lot[1];
            double w = lot[2];
            double d = lot[3];
            double h = lot[4];
            Runnable draw = iconic[i] ? () -> icon(x, y, w, d) : plant[i] ? () -> factory(x, y, w, d) : () -> house(x, y, w, d, h);
            items.add(new Item(x + w + y + d, draw));
        }
        // Деревья вокруг: только там, куда город не дотянулся.
        for (int n = era < 2 ? 14 : 8; n > 0; n--) {
            double gx = .3 + (N - .6) * r.nextDouble();
            double gy = .3 + (N - .6) * r.nextDouble();
            if (Math.max(Math.abs(gx - c), Math.abs(gy - c)) < rad + .95) {
                continue;
            }
            items.add(new Item(gx + gy + .01, () -> tree(gx, gy)));
        }
        items.sort((a, b) -> Double.compare(a.key, b.key));
        for (Item item : items) {
            item.draw.run();
        }
    }
}

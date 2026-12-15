package dev.game4x.assets.proc;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Area;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.image.BufferedImage;
import java.util.Random;

/**
 * Основа рисования городов: холст, изометрическая проекция и примитивы (коробки, усечённые пирамиды, крыши, цилиндры,
 * конусы, купола). Модули зданий — {@link TowerKit}, {@link LandmarkKit}, {@link HouseKit}, {@link IndustryKit} — наследуют
 * её по цепочке и рисуют только через эти примитивы; что и где ставить, решают скин {@link CitySkin} и планировка
 * {@link CityArt}.
 *
 * <p>Холст {@link #W}×{@link #H} (с запасом по краям) вдвое крупнее клетки ({@link ProcArt#SPRITE}): на экране его рисуют
 * в половину размера, mip-фильтр сохраняет мелкие детали. Мир 8×8 условных единиц лежит ромбом на клетке, центр ромба —
 * в точке ({@code W / 2}, {@link #ANCHOR}) считая сверху. Грунт не рисуется: город стоит на плитке рельефа.
 */
abstract class CityBrush {

    /** Стили: номера совпадают с {@link ProcArt#CITY_EURO} и далее. */
    static final int STYLES = 6;
    static final int ERAS = 4;
    static final int LEVELS = 3;

    /** Запас по бокам и снизу: площадка и дома мегаполиса подходят к краям и немного выходят за ромб клетки. */
    static final int W = 272;
    static final int H = 272;
    static final int ANCHOR = 192;

    static final int EURO = 0;
    static final int ASIA = 1;
    static final int MIDE = 2;
    static final int MESO = 3;
    static final int AFRI = 4;
    static final int MEDI = 5;

    static final double U = 16;
    static final double N = 8;
    static final double OX = W / 2.0;
    static final double OY = ANCHOR - N * U / 2;
    /** Освещённость граней: левая, правая, верх. */
    static final double L = 1.0;
    static final double R = 0.74;
    static final double T = 1.12;

    static final BasicStroke OUTLINE = new BasicStroke(1.0f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND);

    record Win(Color color, int rows, int cols) {
    }

    final Graphics2D g;
    final BufferedImage image;
    final Random r;
    final CitySkin skin;
    final CitySkin.Pal p;
    final int style;
    final int era;
    final int level;

    CityBrush(int style, int era, int level) {
        this.style = style;
        this.era = era;
        this.level = level;
        skin = CitySkin.of(style);
        p = skin.pal;
        r = new Random(7919L * (style * ERAS * LEVELS + era * LEVELS + level) + 17);
        image = new BufferedImage(W, H, BufferedImage.TYPE_INT_ARGB);
        g = image.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
    }

    // ---------------------------------------------------------------- примитивы

    static Color rgb(int r, int g, int b) {
        return new Color(r, g, b);
    }

    static Color shade(Color c, double f) {
        return new Color(clamp(c.getRed() * f), clamp(c.getGreen() * f), clamp(c.getBlue() * f));
    }

    static int clamp(double v) {
        return (int) Math.max(0, Math.min(255, v));
    }

    static int floorDiv(double v, double by) {
        return (int) Math.floor(v / by);
    }

    double sx(double x, double y) {
        return OX + (x - y) * U;
    }

    double sy(double x, double y, double z) {
        return OY + (x + y) * U / 2 - z;
    }

    /** Многоугольник по тройкам (x, y, z) в координатах мира. */
    void poly(Color fill, double line, double... xyz) {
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

    void face(Color fill, double... xyz) {
        poly(fill, 0.62, xyz);
    }

    /** Многоугольник в экранных координатах холста (пары x, y). */
    void sface(Color fill, double line, double[] xy) {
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

    void box(double x, double y, double w, double d, double h, double z0, Color col, Color top, Win win) {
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

    void box(double x, double y, double w, double d, double h, double z0, Color col) {
        box(x, y, w, d, h, z0, col, null, null);
    }

    void box(double x, double y, double w, double d, double h, double z0, Color col, Win win) {
        box(x, y, w, d, h, z0, col, null, win);
    }

    static Win win(Color c, int rows, int cols) {
        return new Win(c, rows, cols);
    }

    /** Усечённая пирамида между двумя прямоугольниками {x, y, w, d, z}; верхний с нулевой шириной — остриё. */
    void frustum(double[] b, double[] t, Color col) {
        double x0 = b[0], y0 = b[1], w0 = b[2], d0 = b[3], z0 = b[4];
        double x1 = t[0], y1 = t[1], w1 = t[2], d1 = t[3], z1 = t[4];
        face(shade(col, L), x0, y0 + d0, z0, x0 + w0, y0 + d0, z0, x1 + w1, y1 + d1, z1, x1, y1 + d1, z1);
        face(shade(col, R), x0 + w0, y0 + d0, z0, x0 + w0, y0, z0, x1 + w1, y1, z1, x1 + w1, y1 + d1, z1);
        if (w1 > 0 && d1 > 0) {
            face(shade(col, T), x1, y1, z1, x1 + w1, y1, z1, x1 + w1, y1 + d1, z1, x1, y1 + d1, z1);
        }
    }

    void pyramid(double x, double y, double w, double d, double z, double rh, Color col, double ov) {
        frustum(new double[] {x - ov, y - ov, w + 2 * ov, d + 2 * ov, z}, new double[] {x + w / 2, y + d / 2, 0, 0, z + rh}, col);
    }

    void pyramid(double x, double y, double w, double d, double z, double rh, Color col) {
        pyramid(x, y, w, d, z, rh, col, 0);
    }

    void hip(double x, double y, double w, double d, double z, double rh, Color col, double ov) {
        double k = Math.min(w, d) / 2;
        frustum(new double[] {x - ov, y - ov, w + 2 * ov, d + 2 * ov, z},
                new double[] {x + k, y + k, Math.max(0, w - 2 * k), Math.max(0, d - 2 * k), z + rh}, col);
    }

    /** Крыша с широким пологим карнизом и крутым верхом. */
    void pagodaRoof(double x, double y, double w, double d, double z, double rh, Color col, double ov) {
        frustum(new double[] {x - ov, y - ov, w + 2 * ov, d + 2 * ov, z + 2},
                new double[] {x + w * .12, y + d * .12, w * .76, d * .76, z + 2 + rh * .28}, col);
        frustum(new double[] {x + w * .12, y + d * .12, w * .76, d * .76, z + 2 + rh * .28},
                new double[] {x + w / 2, y + d / 2, 0, 0, z + rh}, col);
    }

    /** Двускатная крыша; конёк вдоль x или y ({@code ridgeX}). */
    void gable(double x, double y, double w, double d, double z, double rh, Color col, Color wall, boolean ridgeX,
                       double ov) {
        x -= ov;
        y -= ov;
        w += 2 * ov;
        d += 2 * ov;
        // Задний скат смотрит от зрителя: рисуем его первым, чтобы он не закрыл торец и передний скат (виден он лишь над
        // коньком у пологой крыши).
        if (ridgeX) {
            poly(shade(col, R * 1.05), 0.7, x, y + d / 2, z + rh, x + w, y + d / 2, z + rh, x + w, y, z, x, y, z);
            face(shade(wall, R), x + w, y, z, x + w, y + d, z, x + w, y + d / 2, z + rh);
            face(shade(col, L), x, y + d, z, x + w, y + d, z, x + w, y + d / 2, z + rh, x, y + d / 2, z + rh);
        } else {
            poly(shade(col, .9), 0.7, x, y, z, x, y + d, z, x + w / 2, y + d, z + rh, x + w / 2, y, z + rh);
            face(shade(wall, L), x, y + d, z, x + w, y + d, z, x + w / 2, y + d, z + rh);
            face(shade(col, R), x + w, y, z, x + w, y + d, z, x + w / 2, y + d, z + rh, x + w / 2, y, z + rh);
        }
    }

    void gable(double x, double y, double w, double d, double z, double rh, Color col, Color wall, boolean ridgeX) {
        gable(x, y, w, d, z, rh, col, wall, ridgeX, 0.06);
    }

    void sawtooth(double x, double y, double w, double d, double z, double rh, Color col, Color wall, int teeth) {
        double s = w / teeth;
        for (int i = 0; i < teeth; i++) {
            gable(x + i * s, y, s, d, z, rh, col, wall, true, 0);
        }
    }

    static double[] ellipsePts(double cx, double cy, double z, double rad, double a0, double a1, int n) {
        double[] out = new double[(n + 1) * 3];
        for (int i = 0; i <= n; i++) {
            double a = a0 + (a1 - a0) * i / n;
            out[i * 3] = cx + rad * Math.cos(a);
            out[i * 3 + 1] = cy + rad * Math.sin(a);
            out[i * 3 + 2] = z;
        }
        return out;
    }

    void cyl(double cx, double cy, double rad, double z0, double h, Color col) {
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

    void cone(double cx, double cy, double rad, double z0, double h, Color col) {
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

    void dome(double cx, double cy, double rad, double z0, Color col, double hmul) {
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
    void colonnade(double x, double y, double w, double z, double h, int n, Color col) {
        for (int i = 0; i < n; i++) {
            box(x + i * (w - .09) / (n - 1), y, .09, .09, h, z, col);
        }
    }

    void spire(double cx, double cy, double z, double h, Color col, double w) {
        pyramid(cx - w, cy - w, 2 * w, 2 * w, z, h, col);
    }

    /** Дым рисуется после всех зданий (поверх них), поэтому только откладывается. */
    final java.util.List<Runnable> smokes = new java.util.ArrayList<>();

    void smoke(double cx, double cy, double z, int n) {
        smokes.add(() -> drawSmoke(cx, cy, z, n));
    }

    private void drawSmoke(double cx, double cy, double z, int n) {
        double x = sx(cx, cy);
        double y = sy(cx, cy, z);
        for (int i = 0; i < n; i++) {
            double rad = 5 + i * 2.2;
            g.setColor(new Color(95, 95, 100, 150 - i * 25));
            g.fill(new Ellipse2D.Double(x + i * 4 - rad, y - i * 9 - rad, rad * 2, rad * 2));
        }
    }

    /** Лестница на передней грани яруса пирамиды. */
    void stairs(double cx, double cy, double bw, double z, double h, double half, double light) {
        face(shade(p.wall, light), cx - half, cy + bw / 2, z, cx + half, cy + bw / 2, z, cx + half, cy + bw / 2, z + h,
                cx - half, cy + bw / 2, z + h);
    }

    /** Золотой шар и полумесяц рогами вверх; ({@code px}, {@code py}) — точка на экране, где кончается шпиль. */
    void crescent(double px, double py, Color gold) {
        g.setColor(gold);
        g.fill(new Ellipse2D.Double(px - 2, py - 3, 4, 4));
        Area moon = new Area(new Ellipse2D.Double(px - 7, py - 17, 14, 14));
        moon.subtract(new Area(new Ellipse2D.Double(px - 6, py - 20, 12, 12)));
        g.fill(moon);
        g.setColor(shade(gold, .6));
        g.setStroke(OUTLINE);
        g.draw(moon);
    }

    /** Четыре шипа по углам крыши глинобитного дома. */
    void spikes(double x, double y, double w, double d, double z, Color col) {
        spikesBack(x, y, w, d, z, col);
        spikeFront(x, y, w, d, z, col);
    }

    /** Три дальних шипа крыши (все, кроме переднего угла). */
    void spikesBack(double x, double y, double w, double d, double z, Color col) {
        pyramid(x, y, .1, .1, z, 5, col);
        pyramid(x + w - .1, y, .1, .1, z, 5, col);
        pyramid(x, y + d - .1, .1, .1, z, 5, col);
    }

    /** Передний шип крыши: рисуется после всего, что стоит сзади и выше него. */
    void spikeFront(double x, double y, double w, double d, double z, Color col) {
        pyramid(x + w - .1, y + d - .1, .1, .1, z, 5, col);
    }

    /** Дерево по скину: лиственное, сухое, акация, кипарис с оливой. */
    void tree(double x, double y) {
        double xs = sx(x, y);
        double ys = sy(x, y, 0);
        switch (skin.tree) {
            case ACACIA -> {                         // тонкий ствол и плоская крона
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
            }
            case CYPRESS -> {                        // кипарисы и оливы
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
            }
            default -> {
                Color leaf = skin.tree == CitySkin.Tree.DRY_BROADLEAF ? rgb(110, 140, 70) : rgb(60, 120, 60);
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
        }
    }
}

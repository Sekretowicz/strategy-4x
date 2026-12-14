package dev.game4x.assets.proc;

import dev.game4x.assets.RgbaImage;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.geom.AffineTransform;
import java.awt.geom.Arc2D;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.geom.Rectangle2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Значки типов юнитов, нарисованные кодом (Java2D): плоские цветные фигуры с тёмным контуром на холсте
 * {@link #SIZE}×{@link #SIZE}. Один тип юнита — одна картинка, ключ — id типа из сценария
 * (имя в нижнем регистре, всё кроме букв и цифр — «_»). Всё детерминировано. Для неизвестного id картинки нет:
 * рендер берёт запасной значок ({@link ProcEmoji}).
 */
public final class ProcUnitArt {

    public static final int SIZE = 64;

    private static final Color INK = new Color(0x1d232b);
    private static final Color STEEL = new Color(0xcbd3da);
    private static final Color STEEL_D = new Color(0x8e9aa7);
    private static final Color IRON = new Color(0x58626e);
    private static final Color WOOD = new Color(0x8a5a2b);
    private static final Color WOOD_L = new Color(0xb98550);
    private static final Color GOLD = new Color(0xe3a92c);
    private static final Color RED = new Color(0xc0392b);
    private static final Color BLUE = new Color(0x2f65a8);
    private static final Color GREEN = new Color(0x3f8a4a);
    private static final Color OLIVE = new Color(0x6b7a3a);
    private static final Color CREAM = new Color(0xf1ead6);
    private static final Color SKIN = new Color(0xeab98d);
    private static final Color SKIN_D = new Color(0x9a6a45);
    private static final Color SKIN_T = new Color(0xc98d5e);
    private static final Color WHITE = new Color(0xfafafa);
    private static final Color ORANGE = new Color(0xe9862b);
    private static final Color SEA = new Color(0x4f86b8);

    private static final Map<String, Painter> PAINTERS = new LinkedHashMap<>();

    @FunctionalInterface
    private interface Painter {
        void paint(Pen p);
    }

    static {
        registerGround();
        registerSea();
        registerAir();
        registerRanged();
        registerMounted();
        registerFoot();
        registerLeaders();
    }

    private ProcUnitArt() {
    }

    /** Id всех типов юнитов, у которых есть нарисованный значок, в стабильном порядке. */
    public static String[] ids() {
        return PAINTERS.keySet().toArray(new String[0]);
    }

    public static boolean has(String id) {
        return PAINTERS.containsKey(id);
    }

    /** Значок типа юнита или {@code null}, если такого типа в таблице нет. */
    public static RgbaImage icon(String id) {
        Painter painter = PAINTERS.get(id);
        if (painter == null) {
            return null;
        }
        BufferedImage image = new BufferedImage(SIZE, SIZE, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = image.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        painter.paint(new Pen(g));
        g.dispose();
        return new RgbaImage(SIZE, SIZE, image.getRGB(0, 0, SIZE, SIZE, null, 0, SIZE));
    }

    private static void reg(Painter painter, String... ids) {
        for (String id : ids) {
            if (PAINTERS.put(id, painter) != null) {
                throw new IllegalStateException("Duplicate unit icon " + id);
            }
        }
    }

    // ================================================================ кисть

    /** Обёртка над Graphics2D: заливка с контуром, линии с обводкой, поворот. */
    private static final class Pen {
        final Graphics2D g;

        Pen(Graphics2D g) {
            this.g = g;
        }

        void fill(Shape s, Color c) {
            g.setColor(c);
            g.fill(s);
            g.setColor(INK);
            g.setStroke(new BasicStroke(2.4f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.draw(s);
        }

        /** Заливка без контура (блики, детали). */
        void paint(Shape s, Color c) {
            g.setColor(c);
            g.fill(s);
        }

        void poly(Color c, double... xy) {
            fill(path(xy), c);
        }

        Path2D.Double path(double... xy) {
            Path2D.Double path = new Path2D.Double();
            path.moveTo(xy[0], xy[1]);
            for (int i = 2; i + 1 < xy.length; i += 2) {
                path.lineTo(xy[i], xy[i + 1]);
            }
            path.closePath();
            return path;
        }

        void circ(double cx, double cy, double r, Color c) {
            fill(new Ellipse2D.Double(cx - r, cy - r, 2 * r, 2 * r), c);
        }

        void oval(double cx, double cy, double rx, double ry, Color c) {
            fill(new Ellipse2D.Double(cx - rx, cy - ry, 2 * rx, 2 * ry), c);
        }

        void rect(double x, double y, double w, double h, Color c) {
            fill(new Rectangle2D.Double(x, y, w, h), c);
        }

        void rrect(double x, double y, double w, double h, double r, Color c) {
            fill(new RoundRectangle2D.Double(x, y, w, h, r, r), c);
        }

        /** Линия цветом {@code c} толщиной {@code w} с тёмной обводкой. */
        void line(double x1, double y1, double x2, double y2, Color c, double w) {
            Line2D.Double l = new Line2D.Double(x1, y1, x2, y2);
            g.setColor(INK);
            g.setStroke(new BasicStroke((float) w + 2.6f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.draw(l);
            g.setColor(c);
            g.setStroke(new BasicStroke((float) w, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.draw(l);
        }

        /** Дуга/кривая как линия с обводкой. */
        void stroke(Shape s, Color c, double w) {
            g.setColor(INK);
            g.setStroke(new BasicStroke((float) w + 2.6f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.draw(s);
            g.setColor(c);
            g.setStroke(new BasicStroke((float) w, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.draw(s);
        }

        /** Рисует {@code body} в системе координат с началом в ({@code x}, {@code y}), повёрнутой на {@code deg}. */
        void at(double x, double y, double deg, double scale, Runnable body) {
            AffineTransform saved = g.getTransform();
            g.translate(x, y);
            g.rotate(Math.toRadians(deg));
            g.scale(scale, scale);
            body.run();
            g.setTransform(saved);
        }

        void dot(double x, double y, double r, Color c) {
            paint(new Ellipse2D.Double(x - r, y - r, 2 * r, 2 * r), c);
        }
    }

    // ================================================================ детали: оружие и щиты

    /** Меч остриём вверх: рукоять в начале координат. */
    private static void sword(Pen p, double x, double y, double deg, double len, Color blade) {
        p.at(x, y, deg, 1, () -> {
            p.poly(blade, -3, -6, 3, -6, 2, -len, 0, -len - 6, -2, -len);
            p.rect(-8, -7, 16, 4, GOLD);
            p.rect(-2, -3, 4, 10, WOOD);
            p.circ(0, 9, 3, GOLD);
        });
    }

    private static void dagger(Pen p, double x, double y, double deg, double len) {
        p.at(x, y, deg, 1, () -> {
            p.poly(STEEL, -3, -4, 3, -4, 0, -len);
            p.rect(-6, -5, 12, 3, GOLD);
            p.rect(-2, -2, 4, 8, WOOD);
        });
    }

    private static void spear(Pen p, double x, double y, double deg, double len) {
        p.at(x, y, deg, 1, () -> {
            p.line(0, 4, 0, -len + 6, WOOD_L, 3);
            p.poly(STEEL, 0, -len - 6, 4.5, -len + 6, 0, -len + 3, -4.5, -len + 6);
        });
    }

    private static void axe(Pen p, double x, double y, double deg, double len) {
        p.at(x, y, deg, 1, () -> {
            p.line(0, 6, 0, -len, WOOD, 3.4);
            Path2D.Double blade = new Path2D.Double();
            blade.moveTo(1, -len + 2);
            blade.quadTo(14, -len - 4, 12, -len + 13);
            blade.quadTo(7, -len + 8, 1, -len + 12);
            blade.closePath();
            p.fill(blade, STEEL);
        });
    }

    private static void club(Pen p, double x, double y, double deg) {
        p.at(x, y, deg, 1, () -> {
            p.poly(WOOD_L, -2, 10, 2, 10, 6, -18, 0, -24, -6, -18);
            p.dot(-2, -14, 1.4, INK);
            p.dot(2, -8, 1.4, INK);
            p.dot(-1, -19, 1.2, INK);
        });
    }

    /** Лук выпуклостью влево, центр по ({@code cx}, {@code cy}); со стрелой — она летит вправо. */
    private static void bow(Pen p, double cx, double cy, double h, boolean arrow) {
        double ex = cx + 0.4 * h;
        double rx = 0.55 * h;
        Arc2D.Double arc = new Arc2D.Double(ex - rx, cy - h / 2, 2 * rx, h, 118, 124, Arc2D.OPEN);
        double sx = ex - rx * Math.cos(Math.toRadians(62));
        double dy = h / 2 * Math.sin(Math.toRadians(62));
        p.stroke(arc, WOOD_L, 3.4);
        p.line(sx, cy - dy, sx, cy + dy, CREAM, 1.2);
        if (arrow) {
            double tip = sx + 0.4 * h;
            p.line(sx - 6, cy, tip, cy, WOOD, 2);
            p.poly(STEEL, tip + 7, cy, tip - 1, cy - 4, tip - 1, cy + 4);
            p.poly(RED, sx - 6, cy, sx - 12, cy - 4, sx - 10, cy, sx - 12, cy + 4);
        }
    }

    private static void roundShield(Pen p, double cx, double cy, double r, Color c, Color rim) {
        p.circ(cx, cy, r, rim);
        p.circ(cx, cy, r * 0.72, c);
        p.circ(cx, cy, r * 0.22, STEEL);
    }

    private static void kiteShield(Pen p, double cx, double cy, double w, double h, Color c, Color band) {
        Path2D.Double s = new Path2D.Double();
        s.moveTo(cx - w / 2, cy - h / 2);
        s.lineTo(cx + w / 2, cy - h / 2);
        s.lineTo(cx + w / 2, cy);
        s.quadTo(cx + w / 2, cy + h * 0.35, cx, cy + h / 2);
        s.quadTo(cx - w / 2, cy + h * 0.35, cx - w / 2, cy);
        s.closePath();
        p.fill(s, c);
        p.paint(new Rectangle2D.Double(cx - w / 2 + 1.2, cy - h * 0.18, w - 2.4, h * 0.2), band);
        p.g.setColor(INK);
        p.g.setStroke(new BasicStroke(2.4f));
        p.g.draw(s);
    }

    private static void star(Pen p, double cx, double cy, double r, Color c) {
        Path2D.Double s = new Path2D.Double();
        for (int i = 0; i < 10; i++) {
            double a = Math.toRadians(-90 + i * 36);
            double rr = i % 2 == 0 ? r : r * 0.42;
            double x = cx + rr * Math.cos(a);
            double y = cy + rr * Math.sin(a);
            if (i == 0) {
                s.moveTo(x, y);
            } else {
                s.lineTo(x, y);
            }
        }
        s.closePath();
        p.fill(s, c);
    }

    private static void cross(Pen p, double cx, double cy, double r, Color c) {
        p.poly(c, cx - r * 0.3, cy - r, cx + r * 0.3, cy - r, cx + r * 0.3, cy - r * 0.3, cx + r, cy - r * 0.3,
                cx + r, cy + r * 0.3, cx + r * 0.3, cy + r * 0.3, cx + r * 0.3, cy + r, cx - r * 0.3, cy + r,
                cx - r * 0.3, cy + r * 0.3, cx - r, cy + r * 0.3, cx - r, cy - r * 0.3, cx - r * 0.3, cy - r * 0.3);
    }

    private static void crescent(Pen p, double cx, double cy, double r, Color c) {
        Path2D.Double s = new Path2D.Double();
        s.append(new Ellipse2D.Double(cx - r, cy - r, 2 * r, 2 * r), false);
        java.awt.geom.Area a = new java.awt.geom.Area(s);
        a.subtract(new java.awt.geom.Area(new Ellipse2D.Double(cx - r * 0.55, cy - r * 1.05, 2 * r * 0.95, 2 * r * 0.95)));
        p.fill(a, c);
    }

    private static void wheel(Pen p, double cx, double cy, double r) {
        p.circ(cx, cy, r, WOOD_L);
        p.circ(cx, cy, r * 0.62, new Color(0, 0, 0, 0));
        for (int i = 0; i < 4; i++) {
            double a = Math.toRadians(i * 45);
            p.line(cx - r * 0.85 * Math.cos(a), cy - r * 0.85 * Math.sin(a),
                    cx + r * 0.85 * Math.cos(a), cy + r * 0.85 * Math.sin(a), WOOD, 1.6);
        }
        p.circ(cx, cy, r * 0.25, IRON);
    }

    // ================================================================ детали: головы

    /** Голова коня мордой вправо в рамке примерно 40×46 с началом в ({@code x}, {@code y}). */
    private static void horseHead(Pen p, double x, double y, double scale, Color coat, Color mane) {
        p.at(x, y, 0, scale, () -> {
            Path2D.Double mane1 = new Path2D.Double();
            mane1.moveTo(8, 8);
            mane1.lineTo(2, 24);
            mane1.lineTo(0, 44);
            mane1.lineTo(10, 42);
            mane1.lineTo(12, 18);
            mane1.closePath();
            p.fill(mane1, mane);
            p.poly(coat, 3, 46, 5, 26, 9, 12, 13, 1, 18, 11, 25, 14, 37, 30, 40, 37, 38, 43, 31, 42, 27, 35,
                    21, 34, 19, 40, 23, 46);
            p.poly(mane, 9, 12, 13, 1, 18, 11, 14, 14);
            p.dot(23, 20, 1.9, INK);
            p.line(31, 36, 36, 38, INK, 1.4);
        });
    }

    private static void bridle(Pen p, double x, double y, double scale, Color c) {
        p.at(x, y, 0, scale, () -> {
            p.line(18, 12, 30, 40, c, 2);
            p.line(31, 28, 38, 32, c, 2);
        });
    }

    /** Простая голова-бюст: возвращает ничего, рисует лицо и плечи вокруг ({@code 32, 34}). */
    private static void shoulders(Pen p, Color cloth) {
        Path2D.Double s = new Path2D.Double();
        s.moveTo(8, 63);
        s.curveTo(8, 50, 18, 46, 26, 46);
        s.lineTo(38, 46);
        s.curveTo(46, 46, 56, 50, 56, 63);
        s.closePath();
        p.fill(s, cloth);
    }

    private static void face(Pen p, Color skin, boolean female) {
        p.rect(27, 40, 10, 9, skin);
        p.oval(32, 30, female ? 9.5 : 10.5, 12, skin);
        p.dot(28, 30, 1.5, INK);
        p.dot(36, 30, 1.5, INK);
        p.line(29.5, 37.5, 34.5, 37.5, female ? RED : new Color(0x7a3b2e), 1.2);
    }

    private static void beard(Pen p, Color c, double length) {
        Path2D.Double s = new Path2D.Double();
        s.moveTo(22, 31);
        s.quadTo(22, 31 + length, 32, 33 + length);
        s.quadTo(42, 31 + length, 42, 31);
        s.quadTo(37, 36, 32, 36);
        s.quadTo(27, 36, 22, 31);
        s.closePath();
        p.fill(s, c);
    }

    private static void mustache(Pen p, Color c) {
        p.line(26, 36, 32, 34.5, c, 2.4);
        p.line(38, 36, 32, 34.5, c, 2.4);
    }

    private static void hair(Pen p, Color c, boolean long_) {
        Path2D.Double s = new Path2D.Double();
        s.moveTo(21, 31);
        s.curveTo(18, 12, 46, 12, 43, 31);
        if (long_) {
            s.lineTo(45, 48);
            s.lineTo(39, 40);
            s.lineTo(39, 24);
            s.lineTo(25, 24);
            s.lineTo(25, 40);
            s.lineTo(19, 48);
        } else {
            s.lineTo(40, 25);
            s.lineTo(24, 25);
        }
        s.closePath();
        p.fill(s, c);
    }

    // ---------------------------------------------------------------- шлемы и шляпы (на лице 32,30)

    private static void capHelmet(Pen p, Color c) {
        Path2D.Double s = new Path2D.Double();
        s.moveTo(20, 31);
        s.curveTo(18, 10, 46, 10, 44, 31);
        s.lineTo(40, 26);
        s.lineTo(24, 26);
        s.closePath();
        p.fill(s, c);
    }

    private static void corinthian(Pen p, Color c, Color plume) {
        Path2D.Double crest = new Path2D.Double();
        crest.moveTo(20, 18);
        crest.curveTo(26, 0, 40, 0, 46, 14);
        crest.lineTo(40, 20);
        crest.lineTo(26, 20);
        crest.closePath();
        p.fill(crest, plume);
        Path2D.Double s = new Path2D.Double();
        s.moveTo(20, 30);
        s.curveTo(16, 10, 48, 10, 44, 30);
        s.lineTo(43, 44);
        s.lineTo(37, 41);
        s.lineTo(37, 34);
        s.lineTo(32, 31);
        s.lineTo(27, 34);
        s.lineTo(27, 41);
        s.lineTo(21, 44);
        s.closePath();
        p.fill(s, c);
        p.dot(27, 29, 2.2, INK);
        p.dot(37, 29, 2.2, INK);
    }

    private static void wingedHelm(Pen p, Color c) {
        capHelmet(p, c);
        p.poly(WHITE, 20, 22, 8, 12, 12, 24, 5, 24, 12, 31, 20, 29);
        p.poly(WHITE, 44, 22, 56, 12, 52, 24, 59, 24, 52, 31, 44, 29);
    }

    private static void hornedHelm(Pen p, Color c) {
        capHelmet(p, c);
        p.poly(CREAM, 20, 24, 10, 22, 6, 8, 12, 14, 18, 16);
        p.poly(CREAM, 44, 24, 54, 22, 58, 8, 52, 14, 46, 16);
    }

    private static void kabuto(Pen p) {
        capHelmet(p, IRON);
        p.poly(IRON, 19, 28, 8, 40, 14, 42, 22, 34);
        p.poly(IRON, 45, 28, 56, 40, 50, 42, 42, 34);
        p.poly(GOLD, 32, 2, 36, 14, 32, 20, 28, 14);
        p.line(22, 22, 42, 22, GOLD, 2);
    }

    private static void turban(Pen p, Color c, boolean tall) {
        p.oval(32, tall ? 15 : 20, tall ? 14 : 13, tall ? 11 : 9, c);
        if (tall) {
            p.rrect(22, 5, 20, 14, 8, c);
        }
        p.line(21, tall ? 18 : 22, 43, tall ? 14 : 18, new Color(0, 0, 0, 60), 1.4);
        p.dot(32, tall ? 19 : 24, 2.2, GOLD);
    }

    private static void laurel(Pen p) {
        for (int i = 0; i < 5; i++) {
            double y = 28 - i * 3.6;
            p.fill(new Ellipse2D.Double(18 - i * 0.2, y - 2, 6, 3.4), GREEN);
            p.fill(new Ellipse2D.Double(40 + i * 0.2, y - 2, 6, 3.4), GREEN);
        }
    }

    private static void crown(Pen p, double cx, double y, double w, Color c) {
        p.poly(c, cx - w / 2, y + 9, cx - w / 2, y, cx - w / 4, y + 5, cx, y - 2, cx + w / 4, y + 5, cx + w / 2, y,
                cx + w / 2, y + 9);
        p.dot(cx, y + 5.5, 1.5, RED);
    }

    private static void feathers(Pen p, int n, Color[] colors, double baseY) {
        for (int i = 0; i < n; i++) {
            double a = Math.toRadians(-70 + i * (140.0 / (n - 1)));
            double x = 32 + 8 * Math.sin(a);
            p.at(x, baseY, Math.toDegrees(a), 1, () -> p.oval(0, -9, 3.4, 10, colors[(int) (Math.abs(x) % colors.length)]));
        }
    }

    // ================================================================ детали: техника

    private static void tank(Pen p, Color hull, Color turret, int variant) {
        p.rrect(7, 40, 50, 14, 12, IRON);
        for (int i = 0; i < 5; i++) {
            p.circ(14 + i * 9, 48, 3.2, STEEL_D);
        }
        p.poly(hull, 10, 40, 14, 31, 50, 31, 55, 40);
        if (variant == 1) {
            p.poly(turret, 22, 31, 25, 21, 42, 21, 46, 31);
            p.line(44, 26, 62, 24, IRON, 3.4);
            cross(p, 34, 36, 3.2, WHITE);
        } else if (variant == 2) {
            p.poly(turret, 20, 31, 26, 22, 44, 22, 47, 31);
            p.line(44, 26, 63, 26, IRON, 3);
            p.rect(30, 17, 8, 5, STEEL_D);
        } else {
            p.rrect(21, 21, 24, 11, 6, turret);
            p.line(40, 26, 62, 24, IRON, 4);
            p.circ(30, 20, 3.6, turret);
        }
    }

    private static void truck(Pen p, double x, double y, Color body) {
        p.rrect(x, y + 6, 46, 18, 3, body);
        p.poly(body, x + 34, y + 6, x + 34, y - 4, x + 48, y + 8, x + 48, y + 20, x + 34, y + 20);
        p.poly(STEEL, x + 37, y + 1, x + 37, y + 8, x + 46, y + 8);
        p.circ(x + 10, y + 26, 5.4, IRON);
        p.circ(x + 38, y + 26, 5.4, IRON);
        p.dot(x + 10, y + 26, 2, STEEL);
        p.dot(x + 38, y + 26, 2, STEEL);
    }

    private static void missile(Pen p, double x, double y, double deg, double len, double w, Color body, boolean flame) {
        p.at(x, y, deg, 1, () -> {
            if (flame) {
                p.poly(ORANGE, -w / 2, 4, w / 2, 4, 0, 18);
                p.poly(GOLD, -w / 4, 4, w / 4, 4, 0, 11);
            }
            p.poly(RED, -w / 2, 2, -w / 2 - w * 0.7, 10, -w / 2, 6);
            p.poly(RED, w / 2, 2, w / 2 + w * 0.7, 10, w / 2, 6);
            Path2D.Double b = new Path2D.Double();
            b.moveTo(-w / 2, 6);
            b.lineTo(-w / 2, -len + 10);
            b.quadTo(-w / 2, -len, 0, -len - 4);
            b.quadTo(w / 2, -len, w / 2, -len + 10);
            b.lineTo(w / 2, 6);
            b.closePath();
            p.fill(b, body);
            p.paint(new Rectangle2D.Double(-w / 2 + 1.2, -len * 0.5, w - 2.4, 3.2), RED);
        });
    }

    private static void cannonBarrel(Pen p, double x, double y, double deg, double len, double w) {
        p.at(x, y, deg, 1, () -> {
            p.rrect(-4, -w / 2, len, w, w, IRON);
            p.rrect(len - 6, -w / 2 - 1.5, 7, w + 3, 3, IRON);
            p.circ(0, 0, w * 0.75, IRON);
        });
    }

    // ================================================================ корабли

    private static void hull(Pen p, double x1, double x2, double y, double depth, Color c, boolean ramBow) {
        Path2D.Double s = new Path2D.Double();
        s.moveTo(x1 - 3, y - 3);
        s.lineTo(x2 + 3, y - 3);
        s.quadTo(x2 - 4, y + depth, x2 - 12, y + depth);
        s.lineTo(x1 + 10, y + depth);
        s.quadTo(x1 + 2, y + depth * 0.7, x1 - 3, y - 3);
        s.closePath();
        p.fill(s, c);
        if (ramBow) {
            p.poly(GOLD, x2, y - 1, x2 + 7, y + 3, x2, y + 6);
        }
    }

    private static void waves(Pen p, double y) {
        Path2D.Double w = new Path2D.Double();
        w.moveTo(2, y);
        for (int i = 0; i < 8; i++) {
            w.quadTo(2 + i * 8 + 2, y - 3, 2 + i * 8 + 4, y);
            w.quadTo(2 + i * 8 + 6, y + 3, 2 + i * 8 + 8, y);
        }
        p.g.setColor(SEA);
        p.g.setStroke(new BasicStroke(3f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        p.g.draw(w);
    }

    private static void sail(Pen p, double mastX, double top, double bottom, double width, Color c) {
        Path2D.Double s = new Path2D.Double();
        s.moveTo(mastX + 1, top);
        s.quadTo(mastX + width * 1.1, (top + bottom) / 2, mastX + 1, bottom);
        s.closePath();
        p.fill(s, c);
    }

    private static void mast(Pen p, double x, double top, double bottom) {
        p.line(x, bottom, x, top, WOOD, 2.6);
    }

    private static void flag(Pen p, double x, double y, Color c) {
        p.poly(c, x, y, x + 9, y + 2.5, x, y + 5);
    }

    private static void steelHull(Pen p, double x1, double x2, double y, double depth, Color c, double bow) {
        p.poly(c, x1, y, x2, y, x2 + bow, y - depth * 0.4, x2 - 4, y + depth, x1 + 4, y + depth);
        p.line(x1 + 3, y + 3, x2 - 2, y + 3, STEEL_D, 1.4);
    }

    private static void gunTurret(Pen p, double x, double y, double len, double dir) {
        p.rrect(x - 5, y - 4, 10, 6, 3, IRON);
        p.line(x + dir * 2, y - 2, x + dir * len, y - 4, IRON, 2.6);
    }

    // ================================================================ самолёты

    private static void jetShape(Pen p, Color body, double sweep, boolean stealth) {
        p.at(32, 34, -45, 1, () -> {
            if (stealth) {
                p.poly(body, 0, -26, 6, -10, 26, 12, 8, 8, 4, 20, 0, 24, -4, 20, -8, 8, -26, 12, -6, -10);
                p.line(0, -14, 0, 12, new Color(0, 0, 0, 90), 2);
            } else {
                p.poly(body, -3, -26, 3, -26, 4, -6, 4 + sweep, 10, 4 + sweep, 15, 4, 12, 4, 16, 10, 22, 10, 26, 0, 24,
                        -10, 26, -10, 22, -4, 16, -4, 12, -4 - sweep, 15, -4 - sweep, 10, -4, -6);
                p.oval(0, -14, 2.6, 6, BLUE);
            }
        });
    }

    // ================================================================ регистрация: земля, техника, прочее

    private static void registerGround() {
        reg(p -> { // settler: крытая повозка
            p.rrect(8, 36, 46, 12, 4, WOOD);
            wheel(p, 18, 50, 8);
            wheel(p, 44, 50, 8);
            Path2D.Double canopy = new Path2D.Double();
            canopy.moveTo(10, 38);
            canopy.curveTo(10, 14, 50, 14, 52, 38);
            canopy.closePath();
            p.fill(canopy, CREAM);
            p.line(24, 20, 24, 37, new Color(0xb9ad90), 1.4);
            p.line(37, 20, 37, 37, new Color(0xb9ad90), 1.4);
            p.line(54, 40, 62, 36, WOOD, 3);
        }, "settler");
        reg(p -> { // worker: кирка и лопата
            p.at(32, 34, 40, 1, () -> {
                p.line(0, 22, 0, -22, WOOD, 3.6);
                Path2D.Double head = new Path2D.Double();
                head.moveTo(-17, -12);
                head.quadTo(0, -26, 17, -12);
                head.quadTo(0, -20, -17, -12);
                head.closePath();
                p.fill(head, STEEL);
            });
            p.at(32, 34, -40, 1, () -> {
                p.line(0, 24, 0, -8, WOOD, 3.6);
                p.poly(STEEL, -7, -8, 7, -8, 8, -24, 0, -28, -8, -24);
            });
        }, "worker");
        reg(p -> { // scout: подзорная труба
            p.at(32, 34, -35, 1, () -> {
                p.rrect(-24, -5, 14, 10, 4, WOOD);
                p.rrect(-12, -7, 22, 14, 4, GOLD);
                p.rrect(8, -9, 18, 18, 5, IRON);
                p.oval(26, 0, 3, 7, new Color(0x9fd3ee));
            });
        }, "scout");
        reg(p -> { // explorer: компас
            p.circ(32, 32, 24, GOLD);
            p.circ(32, 32, 18, CREAM);
            p.poly(RED, 32, 15, 36, 32, 28, 32);
            p.poly(IRON, 32, 49, 36, 32, 28, 32);
            p.dot(32, 32, 2.4, GOLD);
            p.line(32, 8, 32, 12, INK, 2);
            p.line(32, 52, 32, 56, INK, 2);
            p.line(8, 32, 12, 32, INK, 2);
            p.line(52, 32, 56, 32, INK, 2);
        }, "explorer");
        reg(p -> { // chasqui scout: квипу
            p.line(8, 12, 56, 12, WOOD, 4);
            Color[] cols = {RED, GOLD, BLUE, GREEN, WHITE, ORANGE};
            for (int i = 0; i < 6; i++) {
                double x = 12 + i * 8;
                p.line(x, 12, x + (i % 2 == 0 ? 1 : -1), 44 + (i % 3) * 5, cols[i], 2.6);
                p.dot(x, 26 + (i % 3) * 4, 3, cols[(i + 2) % 6]);
                p.dot(x + 0.4, 38 + (i % 2) * 6, 3, cols[(i + 4) % 6]);
            }
        }, "chasqui_scout");
        reg(p -> { // tank
            tank(p, OLIVE, GREEN, 0);
        }, "tank");
        reg(p -> tank(p, new Color(0x7c7f86), new Color(0x8a8d95), 1), "panzer");
        reg(p -> tank(p, new Color(0x3e4a5a), new Color(0x4f6075), 2), "modern_armor");
        reg(p -> { // mech infantry: БТР
            p.rrect(6, 40, 52, 11, 8, IRON);
            for (int i = 0; i < 4; i++) {
                p.circ(15 + i * 11, 48, 4, STEEL_D);
            }
            p.poly(OLIVE, 8, 40, 12, 26, 38, 26, 44, 33, 58, 36, 58, 40);
            p.poly(STEEL, 41, 29, 38, 29, 38, 35, 47, 35);
            p.rect(14, 29, 7, 5, STEEL_D);
            p.rect(24, 29, 7, 5, STEEL_D);
            p.line(24, 22, 40, 20, IRON, 3);
            p.rect(22, 20, 10, 6, IRON);
        }, "mech_infantry");
        reg(p -> { // catapult
            p.poly(WOOD, 6, 50, 58, 50, 54, 42, 10, 42);
            wheel(p, 14, 52, 7);
            wheel(p, 50, 52, 7);
            p.poly(WOOD_L, 20, 42, 26, 24, 32, 24, 32, 42);
            p.at(28, 30, -50, 1, () -> {
                p.line(0, 0, 0, -26, WOOD, 4);
                p.circ(0, -28, 6, IRON);
            });
            p.line(18, 28, 34, 28, WOOD, 3.4);
        }, "catapult");
        reg(p -> { // trebuchet
            p.poly(WOOD, 8, 52, 56, 52, 50, 46, 14, 46);
            p.line(18, 48, 32, 14, WOOD_L, 3.6);
            p.line(46, 48, 32, 14, WOOD_L, 3.6);
            p.at(32, 16, -35, 1, () -> {
                p.line(0, 8, 0, -26, WOOD, 3.4);
                p.rect(-5, 7, 10, 14, IRON);
            });
            p.line(34, 12, 56, 10, CREAM, 1.5);
            p.circ(56, 14, 5, IRON);
        }, "trebuchet");
        reg(p -> { // cannon
            wheel(p, 22, 46, 11);
            cannonBarrel(p, 16, 38, -18, 42, 9);
            p.circ(54, 48, 4, IRON);
            p.circ(60, 52, 3, IRON);
        }, "cannon");
        reg(p -> { // artillery
            p.poly(OLIVE, 6, 52, 40, 52, 36, 42, 12, 42);
            p.circ(18, 52, 6, IRON);
            p.circ(34, 52, 6, IRON);
            cannonBarrel(p, 20, 40, -30, 40, 8);
        }, "artillery");
        reg(p -> { // radar artillery
            p.poly(OLIVE, 6, 54, 38, 54, 34, 44, 12, 44);
            p.circ(18, 54, 5, IRON);
            p.circ(32, 54, 5, IRON);
            cannonBarrel(p, 18, 42, -28, 36, 7);
            p.line(46, 52, 46, 36, IRON, 3);
            p.at(46, 34, -20, 1, () -> {
                p.fill(new Arc2D.Double(-11, -11, 22, 22, 90, 180, Arc2D.CHORD), STEEL);
                p.line(0, 0, 8, 0, IRON, 2);
            });
            p.line(52, 24, 56, 20, RED, 2);
            p.line(54, 30, 59, 28, RED, 2);
        }, "radar_artillery");
        reg(p -> { // flak
            p.poly(OLIVE, 12, 54, 52, 54, 46, 46, 18, 46);
            p.circ(18, 56, 4, IRON);
            p.circ(46, 56, 4, IRON);
            p.rrect(24, 38, 16, 10, 4, IRON);
            p.at(28, 40, -20, 1, () -> p.rrect(-2, -30, 4, 32, 2, IRON));
            p.at(36, 40, 20, 1, () -> p.rrect(-2, -30, 4, 32, 2, IRON));
            p.dot(24, 8, 2, ORANGE);
            p.dot(40, 8, 2, ORANGE);
        }, "flak");
        reg(p -> { // mobile SAM
            truck(p, 6, 34, OLIVE);
            p.at(22, 36, -20, 1, () -> missile(p, 0, 0, 0, 20, 7, WHITE, false));
            p.at(34, 36, 20, 1, () -> missile(p, 0, 0, 0, 20, 7, WHITE, false));
        }, "mobile_sam");
        reg(p -> missile(p, 32, 40, 80, 30, 12, WHITE, true), "cruise_missile");
        reg(p -> missile(p, 32, 48, 0, 40, 16, new Color(0xdfe4ea), true), "icbm");
        reg(p -> { // nuke: гриб
            p.poly(GOLD, 26, 58, 38, 58, 36, 36, 28, 36);
            p.oval(32, 26, 20, 11, ORANGE);
            p.oval(32, 20, 13, 11, GOLD);
            p.oval(18, 30, 8, 6, ORANGE);
            p.oval(46, 30, 8, 6, ORANGE);
            p.dot(32, 17, 4, WHITE);
        }, "tactical_nuke", "nuke");
        reg(p -> { // army: знамя со скрещёнными мечами
            p.line(32, 6, 32, 58, WOOD, 3.4);
            p.poly(RED, 32, 10, 56, 14, 52, 24, 56, 34, 32, 30);
            star(p, 44, 22, 5, GOLD);
            sword(p, 20, 52, -50, 22, STEEL);
            sword(p, 44, 52, 50, 22, STEEL);
        }, "army");
        reg(p -> { // leader: корона
            crown(p, 32, 20, 40, GOLD);
            p.rrect(12, 32, 40, 12, 3, RED);
            p.dot(20, 38, 2.4, WHITE);
            p.dot(32, 38, 2.4, WHITE);
            p.dot(44, 38, 2.4, WHITE);
            p.poly(GOLD, 12, 44, 52, 44, 56, 52, 8, 52);
        }, "leader");
    }

    private static void registerSea() {
        reg(p -> { // curragh: кожаная лодка
            Path2D.Double b = new Path2D.Double();
            b.moveTo(6, 34);
            b.quadTo(32, 66, 58, 34);
            b.closePath();
            p.fill(b, new Color(0x9a6b3c));
            p.line(20, 40, 44, 40, WOOD, 2);
            p.line(24, 34, 18, 20, WOOD, 3);
            p.line(40, 34, 46, 20, WOOD, 3);
            p.poly(CREAM, 18, 20, 32, 8, 46, 20, 32, 24);
            waves(p, 56);
        }, "curragh");
        reg(p -> { // galley: вёсла
            hull(p, 6, 58, 34, 14, WOOD_L, true);
            for (int i = 0; i < 5; i++) {
                p.line(14 + i * 9, 38, 10 + i * 9, 54, WOOD, 2.4);
            }
            mast(p, 32, 8, 34);
            sail(p, 32, 10, 28, 18, CREAM);
            waves(p, 56);
        }, "galley");
        reg(p -> { // dromon: вёсла и красный парус
            hull(p, 6, 58, 36, 12, WOOD, true);
            for (int i = 0; i < 4; i++) {
                p.line(16 + i * 9, 40, 12 + i * 9, 54, WOOD_L, 2.4);
            }
            mast(p, 30, 6, 36);
            sail(p, 30, 8, 28, 20, RED);
            waves(p, 56);
        }, "dromon");
        reg(p -> { // caravel
            hull(p, 6, 56, 40, 12, WOOD, false);
            mast(p, 22, 8, 40);
            mast(p, 42, 14, 40);
            sail(p, 22, 10, 30, 14, CREAM);
            sail(p, 42, 16, 32, 12, CREAM);
            cross(p, 28, 20, 3, RED);
            waves(p, 56);
        }, "caravel");
        reg(p -> { // carrack: три мачты
            hull(p, 6, 58, 42, 12, WOOD, false);
            p.rect(6, 34, 12, 8, WOOD_L);
            mast(p, 20, 6, 42);
            mast(p, 34, 4, 42);
            mast(p, 47, 12, 42);
            sail(p, 20, 8, 26, 12, CREAM);
            sail(p, 34, 6, 28, 14, CREAM);
            sail(p, 47, 14, 28, 10, CREAM);
            flag(p, 34, 1, RED);
            waves(p, 57);
        }, "carrack");
        reg(p -> { // galleon: высокая корма и золото
            hull(p, 6, 58, 40, 14, new Color(0x6e4a28), false);
            p.rect(6, 28, 14, 12, new Color(0x6e4a28));
            p.line(8, 44, 56, 44, GOLD, 2);
            mast(p, 24, 6, 40);
            mast(p, 42, 10, 40);
            sail(p, 24, 8, 28, 15, WHITE);
            sail(p, 42, 12, 30, 13, WHITE);
            flag(p, 24, 2, GOLD);
            waves(p, 57);
        }, "galleon");
        reg(p -> { // frigate
            hull(p, 6, 58, 40, 13, IRON, false);
            p.line(12, 43, 52, 43, STEEL_D, 2);
            for (int i = 0; i < 4; i++) {
                p.dot(16 + i * 11, 46, 1.8, INK);
            }
            mast(p, 20, 8, 40);
            mast(p, 36, 4, 40);
            mast(p, 50, 12, 40);
            sail(p, 20, 10, 30, 12, CREAM);
            sail(p, 36, 6, 30, 14, CREAM);
            sail(p, 50, 14, 30, 8, CREAM);
            waves(p, 58);
        }, "frigate");
        reg(p -> { // man-o-war: три палубы пушек
            hull(p, 4, 60, 38, 16, new Color(0x4a3a2a), false);
            for (int row = 0; row < 2; row++) {
                for (int i = 0; i < 5; i++) {
                    p.dot(14 + i * 9, 44 + row * 5, 1.8, RED);
                }
            }
            mast(p, 18, 6, 38);
            mast(p, 32, 2, 38);
            mast(p, 46, 8, 38);
            sail(p, 18, 8, 26, 11, WHITE);
            sail(p, 32, 4, 28, 13, WHITE);
            sail(p, 46, 10, 26, 10, WHITE);
            waves(p, 59);
        }, "man_o_war");
        reg(p -> { // privateer: чёрный парус и череп
            hull(p, 6, 58, 42, 12, new Color(0x3a2a22), false);
            mast(p, 28, 4, 42);
            sail(p, 28, 6, 30, 22, new Color(0x2a2f36));
            p.circ(37, 17, 5, WHITE);
            p.dot(35.4, 16.5, 1.2, INK);
            p.dot(38.6, 16.5, 1.2, INK);
            p.line(33, 25, 41, 21, WHITE, 1.8);
            p.line(33, 21, 41, 25, WHITE, 1.8);
            waves(p, 57);
        }, "privateer");
        reg(p -> { // ironclad: броня и труба
            steelHull(p, 6, 56, 38, 12, IRON, 4);
            p.poly(STEEL_D, 14, 38, 20, 28, 46, 28, 52, 38);
            p.rect(30, 8, 8, 20, new Color(0x3a3f47));
            p.oval(34, 6, 5, 3, STEEL_D);
            p.line(46, 33, 60, 31, IRON, 3);
            waves(p, 56);
        }, "ironclad");
        reg(p -> { // transport
            steelHull(p, 4, 58, 38, 14, new Color(0x4d6a85), 4);
            p.rect(12, 24, 38, 14, STEEL);
            p.rect(16, 16, 12, 8, CREAM);
            p.rect(36, 10, 6, 14, RED);
            p.line(12, 22, 46, 22, STEEL_D, 2);
            waves(p, 58);
        }, "transport");
        reg(p -> { // destroyer
            steelHull(p, 4, 54, 38, 10, STEEL_D, 8);
            p.poly(STEEL, 20, 38, 24, 28, 40, 28, 44, 38);
            p.line(30, 28, 30, 12, IRON, 2.4);
            gunTurret(p, 12, 36, 10, 1);
            p.line(41, 24, 41, 30, IRON, 3);
            waves(p, 56);
        }, "destroyer");
        reg(p -> { // cruiser
            steelHull(p, 3, 56, 38, 11, new Color(0x7d8b99), 7);
            p.poly(STEEL, 20, 38, 24, 26, 42, 26, 46, 38);
            p.rect(30, 10, 5, 16, IRON);
            p.rect(24, 16, 14, 4, STEEL_D);
            gunTurret(p, 12, 36, 10, 1);
            gunTurret(p, 50, 36, -10, -1);
            waves(p, 57);
        }, "cruiser");
        reg(p -> { // battleship
            steelHull(p, 2, 58, 38, 12, IRON, 6);
            p.poly(STEEL_D, 22, 38, 26, 22, 40, 22, 44, 38);
            p.rect(31, 6, 5, 16, STEEL);
            gunTurret(p, 11, 36, 14, 1);
            gunTurret(p, 22, 34, 14, 1);
            gunTurret(p, 49, 36, -14, -1);
            waves(p, 57);
        }, "battleship");
        reg(p -> { // carrier
            p.poly(STEEL_D, 2, 38, 62, 38, 58, 50, 8, 50);
            p.poly(IRON, 4, 30, 62, 30, 62, 38, 2, 38);
            p.line(10, 34, 56, 34, WHITE, 1.6);
            p.rect(40, 18, 8, 12, STEEL);
            p.line(44, 18, 44, 10, IRON, 2);
            p.poly(BLUE, 16, 28, 22, 22, 28, 28, 22, 26);
            waves(p, 57);
        }, "carrier");
        reg(p -> { // aegis cruiser: радар
            steelHull(p, 3, 56, 40, 11, new Color(0x6e7e90), 7);
            p.poly(STEEL, 16, 40, 20, 24, 44, 24, 48, 40);
            p.rect(24, 28, 6, 6, BLUE);
            p.rect(33, 28, 6, 6, BLUE);
            p.line(32, 24, 32, 12, IRON, 2.4);
            p.fill(new Arc2D.Double(24, 4, 16, 14, 0, 180, Arc2D.CHORD), STEEL);
            gunTurret(p, 10, 38, 8, 1);
            waves(p, 58);
        }, "aegis_cruiser");
        reg(p -> { // submarine
            p.oval(32, 40, 28, 11, IRON);
            p.rect(26, 22, 12, 16, STEEL_D);
            p.line(32, 22, 32, 10, IRON, 2.6);
            p.line(32, 12, 38, 12, IRON, 2.6);
            p.poly(IRON, 56, 36, 62, 28, 62, 50, 56, 44);
            p.dot(14, 40, 2.4, new Color(0x9fd3ee));
            p.dot(22, 40, 2.4, new Color(0x9fd3ee));
            waves(p, 56);
        }, "submarine");
        reg(p -> { // nuclear submarine
            p.oval(32, 40, 28, 11, new Color(0x2f3640));
            p.rect(26, 22, 12, 16, IRON);
            p.line(32, 22, 32, 12, IRON, 2.6);
            p.poly(new Color(0x2f3640), 56, 36, 62, 28, 62, 50, 56, 44);
            p.circ(16, 40, 6, GOLD);
            p.dot(16, 40, 1.6, INK);
            for (int i = 0; i < 3; i++) {
                double a = Math.toRadians(90 + i * 120);
                p.line(16, 40, 16 + 4.6 * Math.cos(a), 40 + 4.6 * Math.sin(a), INK, 2);
            }
            waves(p, 56);
        }, "nuclear_submarine");
    }

    private static void registerAir() {
        reg(p -> { // fighter: винтовой
            p.at(32, 34, -45, 1, () -> {
                p.poly(STEEL_D, -24, 2, 24, 2, 24, 9, -24, 9);
                p.poly(STEEL_D, -9, 24, 9, 24, 8, 29, -8, 29);
                p.oval(0, 4, 5, 20, STEEL);
                p.oval(0, -14, 3.6, 3.6, GOLD);
                p.line(-10, -18, 10, -18, IRON, 2);
                p.oval(0, -2, 2.6, 5, BLUE);
            });
        }, "fighter");
        reg(p -> jetShape(p, STEEL, 12, false), "jet_fighter");
        reg(p -> jetShape(p, new Color(0x7f93a8), 8, false), "f_15");
        reg(p -> jetShape(p, new Color(0x3a4350), 0, true), "stealth_fighter");
        reg(p -> { // stealth bomber: летающее крыло
            p.at(32, 34, 0, 1, () -> {
                p.poly(new Color(0x2f3640), 0, -22, 30, 12, 20, 14, 12, 8, 6, 16, 0, 12, -6, 16, -12, 8, -20, 14, -30, 12);
                p.line(0, -14, 0, 8, new Color(0, 0, 0, 90), 2);
            });
        }, "stealth_bomber");
        reg(p -> { // bomber: четыре мотора
            p.at(32, 34, -45, 1, () -> {
                p.poly(STEEL_D, -28, 0, 28, 0, 28, 8, -28, 8);
                p.poly(STEEL_D, -10, 24, 10, 24, 9, 30, -9, 30);
                p.oval(0, 4, 6, 24, new Color(0xaeb9c4));
                p.oval(0, -4, 3, 6, BLUE);
                for (int i = -1; i <= 1; i += 2) {
                    p.oval(i * 11, -1, 2.8, 5, IRON);
                    p.oval(i * 21, 2, 2.8, 5, IRON);
                }
            });
            p.dot(14, 52, 2.4, IRON);
            p.dot(20, 55, 2.4, IRON);
        }, "bomber");
        reg(p -> { // helicopter
            p.oval(28, 36, 15, 11, OLIVE);
            p.poly(OLIVE, 40, 33, 60, 28, 60, 34, 40, 41);
            p.poly(OLIVE, 56, 24, 62, 24, 62, 36, 58, 34);
            p.oval(22, 36, 7, 6, new Color(0x9fd3ee));
            p.line(28, 24, 28, 28, IRON, 3);
            p.line(4, 22, 54, 22, IRON, 3);
            p.line(14, 52, 44, 52, IRON, 3);
            p.line(20, 46, 18, 52, IRON, 2.4);
            p.line(38, 46, 40, 52, IRON, 2.4);
            p.circ(60, 30, 4, new Color(0x3a4350));
        }, "helicopter");
    }

    // ================================================================ дальний бой и пехота

    private static void registerRanged() {
        reg(p -> { // archer
            bow(p, 26, 32, 46, true);
        }, "archer");
        reg(p -> { // bowman: лук и колчан
            p.at(50, 40, 20, 0.9, () -> {
                p.rrect(-5, -16, 10, 28, 4, WOOD);
                for (int i = 0; i < 3; i++) {
                    p.line(-3 + i * 3, -16, -4 + i * 4, -26, WOOD_L, 1.6);
                    p.poly(RED, -4 + i * 4 - 2, -26, -4 + i * 4 + 2, -26, -4 + i * 4, -31);
                }
            });
            bow(p, 18, 32, 44, false);
        }, "bowman");
        reg(p -> { // longbowman: длинный лук, две стрелы
            Arc2D.Double arc = new Arc2D.Double(4, 2, 30, 60, -75, 150, Arc2D.OPEN);
            p.stroke(arc, WOOD, 3.6);
            p.line(21, 5, 21, 59, CREAM, 1.2);
            p.line(22, 32, 54, 32, WOOD_L, 2);
            p.poly(STEEL, 62, 32, 54, 28, 54, 36);
            p.poly(RED, 24, 32, 31, 28, 32, 32, 31, 36);
            p.line(22, 26, 52, 20, WOOD_L, 1.8);
        }, "longbowman");
        reg(p -> { // javelin thrower
            roundShield(p, 24, 36, 14, RED, WOOD);
            spear(p, 40, 52, 32, 44);
            spear(p, 50, 56, 50, 38);
            spear(p, 30, 58, 22, 36);
        }, "javelin_thrower");
        reg(p -> { // hwacha: стойка с зажжёнными стрелами
            p.poly(WOOD, 8, 52, 52, 52, 56, 44, 4, 44);
            p.at(30, 44, 0, 1, () -> p.rect(-26, -30, 52, 30, WOOD_L));
            for (int r = 0; r < 3; r++) {
                for (int c = 0; c < 6; c++) {
                    p.dot(10 + c * 8.6, 22 + r * 8, 2.4, INK);
                    p.dot(10 + c * 8.6, 22 + r * 8, 1.2, ORANGE);
                }
            }
            wheel(p, 14, 54, 6);
            wheel(p, 46, 54, 6);
            p.line(6, 14, 10, 6, ORANGE, 2.6);
            p.line(26, 14, 28, 5, ORANGE, 2.6);
            p.line(46, 14, 50, 6, ORANGE, 2.6);
        }, "hwach_a");
    }

    private static void registerFoot() {
        reg(p -> { // warrior: дубина и круглый щит
            club(p, 38, 36, 40);
            roundShield(p, 24, 40, 15, new Color(0xa5532d), WOOD);
        }, "warrior");
        reg(p -> { // enkidu: дикарь с рогами
            hair(p, new Color(0x5a3b22), true);
            shoulders(p, new Color(0x9a6b3c));
            face(p, SKIN_T, false);
            beard(p, new Color(0x5a3b22), 10);
            p.poly(CREAM, 20, 22, 8, 18, 4, 4, 12, 10, 18, 12);
            p.poly(CREAM, 44, 22, 56, 18, 60, 4, 52, 10, 46, 12);
        }, "enkidu_warrior");
        reg(p -> jaguar(p, ORANGE, false), "jaguar_warrior");
        reg(p -> jaguar(p, new Color(0x3e4650), true), "smoke_jaguar");
        reg(p -> { // spearman
            spear(p, 22, 56, 14, 52);
            roundShield(p, 38, 40, 15, BLUE, WOOD);
        }, "spearman");
        reg(p -> { // hoplite
            shoulders(p, new Color(0xb55a3a));
            face(p, SKIN, false);
            corinthian(p, new Color(0xc79b3b), RED);
        }, "hoplite");
        reg(p -> { // pikeman: длинная пика с вымпелом
            p.line(12, 60, 52, 6, WOOD, 3.4);
            p.poly(STEEL, 56, 0, 51, 12, 47, 7);
            p.poly(RED, 44, 16, 32, 14, 36, 20, 30, 24, 40, 24);
            kiteShield(p, 24, 44, 18, 22, GREEN, CREAM);
        }, "pikeman");
        reg(p -> { // swordsman
            sword(p, 38, 38, 22, 34, STEEL);
            kiteShield(p, 22, 40, 22, 26, RED, GOLD);
        }, "swordsman");
        reg(p -> { // impi: вытянутый щит и короткое копьё
            p.oval(26, 34, 13, 24, CREAM);
            p.oval(26, 34, 13, 24, CREAM);
            p.line(26, 12, 26, 56, WOOD, 2.6);
            for (int i = 0; i < 4; i++) {
                p.dot(20 + (i % 2) * 12, 22 + i * 7, 2.4, INK);
            }
            spear(p, 48, 54, 12, 38);
        }, "impi");
        reg(p -> { // legionary
            shoulders(p, RED);
            face(p, SKIN, false);
            capHelmet(p, new Color(0xc79b3b));
            p.poly(RED, 24, 14, 32, 2, 40, 14, 32, 18);
            p.rect(21, 28, 4, 12, new Color(0xc79b3b));
            p.rect(39, 28, 4, 12, new Color(0xc79b3b));
        }, "legionary");
        reg(p -> { // gallic swordsman
            hair(p, new Color(0xd8a33a), true);
            shoulders(p, GREEN);
            face(p, SKIN, false);
            wingedHelm(p, new Color(0xc79b3b));
            mustache(p, new Color(0xd8a33a));
            sword(p, 52, 58, 20, 20, STEEL);
        }, "gallic_swordsman");
        reg(p -> { // immortals: высокая шапка и борода
            shoulders(p, new Color(0x7c3f8a));
            face(p, SKIN_T, false);
            beard(p, new Color(0x2c2018), 11);
            turban(p, GOLD, true);
        }, "immortals");
        reg(p -> { // samurai
            shoulders(p, new Color(0x9b2f2a));
            face(p, SKIN, false);
            kabuto(p);
            mustache(p, INK);
        }, "samurai");
        reg(p -> { // berserk
            shoulders(p, new Color(0x6a4b32));
            face(p, SKIN, false);
            beard(p, new Color(0xc2602b), 12);
            hornedHelm(p, IRON);
            axe(p, 54, 56, 20, 26);
        }, "berserk");
        reg(p -> { // ansar warrior: полумесяц и ятаган
            crescent(p, 32, 22, 16, GOLD);
            p.at(32, 56, 28, 1, () -> {
                Path2D.Double b = new Path2D.Double();
                b.moveTo(-3, 0);
                b.quadTo(-8, -26, 8, -42);
                b.quadTo(2, -22, 3, 0);
                b.closePath();
                p.fill(b, STEEL);
                p.rect(-6, 0, 12, 3.4, GOLD);
                p.rect(-1.6, 3, 3.2, 8, WOOD);
            });
        }, "ansar_warrior");
        reg(p -> { // numidian mercenary: монета и дротик
            roundShield(p, 28, 38, 16, new Color(0xb4472b), GOLD);
            spear(p, 48, 56, 22, 42);
            p.circ(50, 16, 8, GOLD);
            p.dot(50, 16, 4, new Color(0xf5d27a));
        }, "numidian_mercenary");
        reg(p -> { // swiss mercenary: алебарда
            p.line(14, 60, 42, 10, WOOD, 3.4);
            Path2D.Double blade = new Path2D.Double();
            blade.moveTo(41, 14);
            blade.quadTo(62, 6, 54, 30);
            blade.quadTo(48, 22, 38, 24);
            blade.closePath();
            p.fill(blade, STEEL);
            p.poly(STEEL, 42, 8, 46, 0, 42, 14);
            p.circ(24, 44, 8, GOLD);
            p.dot(24, 44, 3.6, new Color(0xf5d27a));
            p.line(30, 14, 36, 12, RED, 3);
        }, "swiss_mercenary");
        reg(p -> { // medieval infantry
            shoulders(p, BLUE);
            face(p, SKIN, false);
            capHelmet(p, STEEL_D);
            p.rect(30, 24, 4, 16, STEEL_D);
            sword(p, 52, 58, 18, 20, STEEL);
        }, "medieval_infantry");
        reg(p -> { // musketman
            p.line(10, 58, 54, 14, WOOD, 4.4);
            p.line(30, 38, 58, 10, IRON, 3);
            p.poly(WOOD, 8, 60, 20, 50, 16, 46, 6, 54);
            p.dot(28, 44, 2.6, GOLD);
        }, "musketman");
        reg(p -> { // musketeer: треуголка и мушкет
            shoulders(p, BLUE);
            face(p, SKIN, false);
            p.poly(IRON, 14, 24, 32, 6, 50, 24, 40, 24, 32, 16, 24, 24);
            p.poly(IRON, 18, 22, 32, 12, 46, 22);
            p.line(32, 8, 32, 14, WHITE, 2);
            p.line(54, 60, 58, 14, WOOD, 3.4);
            p.line(58, 14, 58, 6, IRON, 2.6);
        }, "musketeer");
        reg(p -> { // rifleman: винтовка со штыком
            p.line(14, 58, 50, 22, WOOD, 4.4);
            p.line(30, 42, 52, 20, IRON, 3);
            p.poly(STEEL, 52, 20, 62, 6, 56, 22);
            p.poly(WOOD, 12, 60, 22, 52, 18, 48, 8, 56);
            p.rrect(34, 44, 12, 5, 2, OLIVE);
        }, "rifleman");
        reg(p -> { // infantry: каска + винтовка
            shoulders(p, OLIVE);
            face(p, SKIN, false);
            p.oval(32, 22, 15, 11, new Color(0x6b7a3a));
            p.rect(17, 24, 30, 4, new Color(0x56622e));
            p.line(50, 60, 54, 20, WOOD, 3.4);
            p.line(54, 20, 55, 10, IRON, 2.4);
        }, "infantry");
        reg(p -> { // guerilla: берет, звезда
            hair(p, INK, false);
            shoulders(p, new Color(0x5d6b3a));
            face(p, SKIN_T, false);
            beard(p, INK, 7);
            p.oval(30, 18, 16, 7, new Color(0x2c3a2c));
            star(p, 30, 17, 4, RED);
            p.line(52, 60, 56, 26, WOOD, 3.4);
        }, "guerilla");
        reg(p -> { // marine: якорь и каска
            shoulders(p, BLUE);
            face(p, SKIN, false);
            p.oval(32, 22, 15, 11, BLUE);
            p.rect(17, 24, 30, 4, new Color(0x244d82));
            p.line(32, 12, 32, 22, GOLD, 2);
            Arc2D.Double anchor = new Arc2D.Double(25, 52, 14, 10, 200, 140, Arc2D.OPEN);
            p.stroke(anchor, GOLD, 2.4);
            p.line(32, 46, 32, 58, GOLD, 2.4);
            p.line(27, 49, 37, 49, GOLD, 2.4);
        }, "marine");
        reg(p -> paratrooper(p, OLIVE), "paratrooper");
        reg(p -> paratrooper(p, new Color(0x3a4a66)), "modern_paratrooper");
        reg(p -> { // TOW infantry: пусковая труба с ракетой
            p.at(32, 36, -30, 1, () -> {
                p.rrect(-26, -6, 52, 12, 5, OLIVE);
                p.rrect(-30, -8, 10, 16, 4, IRON);
                p.rect(8, -10, 8, 4, STEEL_D);
                missile(p, 30, 0, 90, 18, 7, WHITE, false);
            });
            p.line(24, 46, 16, 60, IRON, 3);
            p.line(30, 44, 38, 60, IRON, 3);
        }, "tow_infantry");
    }

    private static void jaguar(Pen p, Color coat, boolean smoky) {
        if (smoky) {
            p.oval(14, 20, 8, 6, new Color(0xaab4bd));
            p.oval(50, 16, 9, 6, new Color(0xaab4bd));
            p.oval(52, 50, 7, 5, new Color(0xaab4bd));
        }
        p.circ(16, 18, 7, coat);
        p.circ(48, 18, 7, coat);
        p.dot(16, 18, 3, INK);
        p.dot(48, 18, 3, INK);
        p.oval(32, 34, 22, 20, coat);
        for (int i = 0; i < 6; i++) {
            p.dot(18 + (i % 3) * 14, 18 + (i / 3) * 6, 2.2, INK);
        }
        p.oval(32, 42, 10, 8, CREAM);
        p.dot(22, 31, 3, new Color(0xe9e04a));
        p.dot(42, 31, 3, new Color(0xe9e04a));
        p.dot(22, 31, 1.4, INK);
        p.dot(42, 31, 1.4, INK);
        p.poly(INK, 29, 39, 35, 39, 32, 43);
        p.line(32, 43, 32, 47, INK, 1.6);
        p.poly(WHITE, 26, 47, 29, 47, 27.5, 53);
        p.poly(WHITE, 35, 47, 38, 47, 36.5, 53);
    }

    private static void paratrooper(Pen p, Color cloth) {
        Path2D.Double canopy = new Path2D.Double();
        canopy.moveTo(6, 30);
        canopy.curveTo(8, 2, 56, 2, 58, 30);
        canopy.quadTo(48, 24, 41, 30);
        canopy.quadTo(32, 24, 23, 30);
        canopy.quadTo(16, 24, 6, 30);
        p.fill(canopy, cloth);
        p.line(32, 6, 32, 24, new Color(0, 0, 0, 70), 2);
        p.line(8, 30, 30, 50, CREAM, 1.2);
        p.line(56, 30, 34, 50, CREAM, 1.2);
        p.line(23, 30, 31, 50, CREAM, 1.2);
        p.line(41, 30, 33, 50, CREAM, 1.2);
        p.circ(32, 52, 5, SKIN);
        p.oval(32, 49, 6, 4, cloth);
        p.line(32, 56, 32, 62, IRON, 3);
    }

    // ================================================================ конница

    private static void registerMounted() {
        reg(p -> { // horseman
            horseHead(p, 8, 14, 1.0, new Color(0xa5683a), INK);
            bridle(p, 8, 14, 1.0, RED);
            spear(p, 46, 62, 12, 46);
        }, "horseman");
        reg(p -> { // rider
            horseHead(p, 4, 18, 1.0, new Color(0xc9a06a), new Color(0x6a4a2a));
            bridle(p, 4, 18, 1.0, BLUE);
            p.oval(48, 26, 10, 9, RED);
            p.circ(48, 14, 6, SKIN);
            capHelmet(p, STEEL_D);
        }, "rider");
        reg(p -> { // ancient cavalry: попона и копьё
            horseHead(p, 4, 14, 1.0, new Color(0xd9d2c4), new Color(0x7b5a3a));
            p.poly(BLUE, 4, 46, 10, 36, 20, 38, 22, 58, 6, 60);
            p.line(8, 54, 20, 54, GOLD, 2.4);
            spear(p, 44, 62, 14, 46);
        }, "ancient_cavalry");
        reg(p -> { // mounted warrior: перья и боевая раскраска
            horseHead(p, 6, 16, 1.0, new Color(0xb4783c), new Color(0x4a2f1c));
            bridle(p, 6, 16, 1.0, GOLD);
            p.line(18, 24, 28, 26, RED, 2.4);
            p.line(18, 29, 28, 31, BLUE, 2.4);
            feathers(p, 4, new Color[] {RED, WHITE}, 14);
        }, "mounted_warrior");
        reg(p -> { // knight: попона в клетку и копьё с вымпелом
            horseHead(p, 4, 14, 1.0, STEEL, RED);
            p.poly(RED, 2, 44, 14, 34, 22, 36, 24, 60, 4, 62);
            p.poly(WHITE, 4, 48, 10, 44, 14, 50, 8, 54);
            p.line(16, 26, 36, 26, STEEL_D, 2);
            p.line(36, 54, 62, 8, WOOD, 3.4);
            p.poly(RED, 58, 14, 46, 14, 50, 20, 44, 26, 56, 24);
        }, "knight");
        reg(p -> { // crusader
            horseHead(p, 6, 20, 0.95, new Color(0xe6dfce), new Color(0x7a5a38));
            p.poly(WHITE, 4, 48, 12, 38, 22, 40, 24, 62, 4, 62);
            cross(p, 46, 22, 14, RED);
            sword(p, 46, 60, 18, 20, STEEL);
        }, "crusader");
        reg(p -> { // cavalry: сабля
            horseHead(p, 4, 14, 1.0, new Color(0x6b4a30), INK);
            bridle(p, 4, 14, 1.0, GOLD);
            p.at(46, 62, 20, 0.8, () -> {
                Path2D.Double b = new Path2D.Double();
                b.moveTo(-3, 0);
                b.quadTo(-9, -26, 7, -44);
                b.quadTo(2, -22, 3, 0);
                b.closePath();
                p.fill(b, STEEL);
                p.rect(-6, 0, 12, 3.4, GOLD);
                p.rect(-1.6, 3, 3.2, 8, WOOD);
            });
        }, "cavalry");
        reg(p -> { // sipahi: полумесяц и знамя
            horseHead(p, 4, 16, 1.0, new Color(0x3b2f2a), new Color(0xc0392b));
            p.line(54, 60, 54, 6, WOOD, 3);
            p.poly(GREEN, 54, 8, 62, 12, 54, 24);
            crescent(p, 49, 14, 6, WHITE);
        }, "sipahi");
        reg(p -> { // keshik: конь и короткий лук
            horseHead(p, 2, 16, 0.95, new Color(0xd0a06a), new Color(0x4a2f1c));
            bow(p, 38, 36, 30, true);
        }, "keshik");
        reg(p -> { // cossack: папаха и сабля
            shoulders(p, new Color(0x2f5d8a));
            face(p, SKIN, false);
            mustache(p, new Color(0x4a2f1c));
            p.oval(32, 17, 17, 12, new Color(0x4a3a2c));
            p.poly(RED, 28, 12, 36, 12, 36, 20, 28, 20);
            sword(p, 52, 60, 20, 20, STEEL);
        }, "cossack");
        reg(p -> { // conquistador: морион
            shoulders(p, STEEL_D);
            face(p, SKIN, false);
            beard(p, new Color(0x3b2a1c), 6);
            p.poly(STEEL, 18, 24, 14, 22, 32, 18, 50, 22, 46, 24, 32, 20);
            p.poly(STEEL, 22, 22, 26, 8, 38, 8, 42, 22);
            p.poly(STEEL, 26, 8, 32, 0, 38, 8);
            p.line(30, 36, 34, 36, INK, 0);
            p.line(52, 62, 56, 34, STEEL, 3);
            cross(p, 55, 33, 5, RED);
        }, "conquistador");
        reg(p -> { // chariot
            chariot(p, 1, false);
        }, "chariot");
        reg(p -> chariot(p, 1, true), "war_chariot");
        reg(p -> chariot(p, 3, false), "three_man_chariot");
        reg(p -> { // war elephant
            p.oval(30, 36, 20, 14, new Color(0x8b8f96));
            p.rect(14, 44, 7, 14, new Color(0x7c8087));
            p.rect(26, 46, 7, 12, new Color(0x7c8087));
            p.rect(36, 46, 7, 12, new Color(0x7c8087));
            p.oval(48, 28, 11, 11, new Color(0x8b8f96));
            Path2D.Double trunk = new Path2D.Double();
            trunk.moveTo(54, 34);
            trunk.quadTo(64, 42, 58, 54);
            trunk.quadTo(54, 56, 54, 52);
            trunk.quadTo(58, 44, 50, 38);
            trunk.closePath();
            p.fill(trunk, new Color(0x8b8f96));
            p.poly(WHITE, 52, 34, 62, 34, 56, 42);
            p.oval(42, 26, 6, 9, new Color(0x777b82));
            p.dot(52, 26, 1.8, INK);
            p.poly(RED, 18, 22, 44, 22, 40, 28, 22, 28);
            p.rect(24, 12, 14, 10, GOLD);
            p.line(24, 12, 31, 5, RED, 2);
            p.line(38, 12, 31, 5, RED, 2);
        }, "war_elephant");
    }

    private static void chariot(Pen p, int riders, boolean scythe) {
        horseHead(p, 36, 12, 0.7, new Color(0xa5683a), INK);
        p.rrect(6, 30, 32, 14, 3, WOOD_L);
        p.line(36, 38, 46, 34, WOOD, 3);
        wheel(p, 18, 48, 11);
        if (scythe) {
            p.poly(STEEL, 6, 48, -2, 40, 8, 52);
            p.poly(STEEL, 30, 48, 40, 54, 30, 58);
        }
        for (int i = 0; i < riders; i++) {
            double x = 24 - i * (riders > 1 ? 9 : 0) + (riders == 1 ? -2 : 0);
            p.circ(x + 2, 20, 4.8, SKIN);
            p.oval(x + 2, 31, 5, 7, i == 1 ? BLUE : RED);
        }
        if (riders == 1) {
            spear(p, 14, 34, 24, 26);
        }
    }

    // ================================================================ лидеры

    private static void bust(Pen p, Color skin, Color cloth, boolean female) {
        shoulders(p, cloth);
        face(p, skin, female);
    }

    private static void registerLeaders() {
        reg(p -> { // princess
            hair(p, new Color(0xd6a13a), true);
            bust(p, SKIN, new Color(0xc86ba5), true);
            crown(p, 32, 14, 16, GOLD);
        }, "princess");
        reg(p -> { // lincoln
            bust(p, SKIN, INK, false);
            beard(p, INK, 8);
            p.rect(14, 22, 36, 4, INK);
            p.rrect(21, 0, 22, 24, 4, INK);
            p.rect(21, 15, 22, 4, RED);
        }, "lincoln");
        reg(p -> { // hammurabi
            bust(p, SKIN_T, new Color(0x7c3f8a), false);
            beard(p, INK, 14);
            p.oval(32, 18, 14, 8, GOLD);
            p.rect(18, 16, 28, 4, RED);
        }, "hammurabi");
        reg(p -> { // mao
            bust(p, SKIN, new Color(0x5d6b3a), false);
            p.oval(32, 20, 15, 8, new Color(0x4a5a2a));
            star(p, 32, 19, 3.6, RED);
            p.rect(17, 22, 30, 3, new Color(0x3a4a1a));
        }, "mao");
        reg(p -> { // bismarck
            bust(p, SKIN, new Color(0x2f4a6e), false);
            mustache(p, new Color(0x8a7a60));
            p.oval(32, 20, 14, 9, STEEL);
            p.rect(18, 22, 28, 4, STEEL_D);
            p.poly(GOLD, 32, 0, 35, 12, 29, 12);
        }, "bismarck");
        reg(p -> { // alexander
            hair(p, new Color(0xc8903a), true);
            bust(p, SKIN, new Color(0xb53a3a), false);
            hair(p, new Color(0xc8903a), false);
            laurel(p);
        }, "alexander");
        reg(p -> { // caesar
            bust(p, SKIN, new Color(0xa23b9b), false);
            hair(p, new Color(0x8a8a8a), false);
            laurel(p);
        }, "caesar");
        reg(p -> { // xerxes
            bust(p, SKIN_T, new Color(0x7c3f8a), false);
            beard(p, INK, 16);
            p.rrect(22, 4, 20, 18, 4, GOLD);
            p.rect(20, 18, 24, 4, RED);
            p.line(22, 10, 42, 10, RED, 1.4);
        }, "xerxes");
        reg(p -> { // hiawatha
            hair(p, INK, true);
            bust(p, SKIN_T, new Color(0x9a6b3c), false);
            p.rect(18, 18, 28, 4, RED);
            feathers(p, 3, new Color[] {WHITE, RED}, 18);
        }, "hiawatha");
        reg(p -> { // shaka
            bust(p, SKIN_D, new Color(0xb4472b), false);
            feathers(p, 5, new Color[] {WHITE, BLUE, RED}, 18);
            p.rect(18, 18, 28, 4, CREAM);
        }, "shaka");
        reg(p -> { // montezuma
            bust(p, SKIN_T, new Color(0x2f8a6a), false);
            feathers(p, 7, new Color[] {GREEN, new Color(0x2fb08a), BLUE}, 20);
            p.rect(18, 18, 28, 5, GOLD);
        }, "montezuma");
        reg(p -> { // cleopatra
            hair(p, INK, true);
            bust(p, SKIN_T, WHITE, true);
            p.poly(GOLD, 18, 24, 20, 8, 32, 4, 44, 8, 46, 24, 40, 24, 40, 14, 24, 14, 24, 24);
            p.line(24, 12, 40, 12, BLUE, 2);
            p.poly(GREEN, 30, 8, 34, 8, 32, 2);
        }, "cleopatra");
        reg(p -> { // elizabeth
            hair(p, new Color(0xc8602a), true);
            bust(p, new Color(0xf6dcc4), RED, true);
            p.oval(32, 50, 18, 5, WHITE);
            crown(p, 32, 14, 18, GOLD);
        }, "elizabeth");
        reg(p -> { // catherine
            hair(p, new Color(0x7a4a2a), true);
            bust(p, SKIN, new Color(0x2f8a6a), true);
            p.oval(32, 17, 15, 8, WHITE);
            crown(p, 32, 8, 14, GOLD);
        }, "catherine");
        reg(p -> { // abu
            bust(p, SKIN_T, WHITE, false);
            beard(p, INK, 10);
            turban(p, WHITE, false);
        }, "abu");
        reg(p -> { // hannibal
            bust(p, SKIN_D, new Color(0xb53a3a), false);
            beard(p, INK, 6);
            capHelmet(p, new Color(0xb08a3a));
            p.poly(RED, 28, 10, 32, 0, 36, 10);
        }, "hannibal");
        reg(p -> { // osman
            bust(p, SKIN, new Color(0x2f8a6a), false);
            mustache(p, INK);
            turban(p, WHITE, true);
            p.poly(RED, 32, 4, 35, 12, 29, 12);
        }, "osman");
        reg(p -> { // temujin
            bust(p, SKIN_T, new Color(0x2f5d8a), false);
            mustache(p, INK);
            p.oval(32, 17, 17, 10, new Color(0x6a4a2a));
            p.poly(new Color(0x6a4a2a), 26, 8, 38, 8, 34, 0, 30, 0);
        }, "temujin");
        reg(p -> { // gandhi
            bust(p, SKIN_T, WHITE, false);
            p.circ(27, 30, 4.4, new Color(0, 0, 0, 0));
            p.stroke(new Ellipse2D.Double(23, 26, 8, 8), INK, 1.2);
            p.stroke(new Ellipse2D.Double(33, 26, 8, 8), INK, 1.2);
            p.line(31, 30, 33, 30, INK, 1.2);
        }, "gandhi");
        reg(p -> { // ragnar
            hair(p, new Color(0xe0b05a), true);
            bust(p, new Color(0xf3d2b2), new Color(0x5d7a8a), false);
            beard(p, new Color(0xe0b05a), 14);
            capHelmet(p, STEEL_D);
            p.rect(30, 22, 4, 12, STEEL_D);
        }, "ragnar");
        reg(p -> { // brennus
            hair(p, new Color(0xe0b05a), true);
            bust(p, SKIN, GREEN, false);
            wingedHelm(p, new Color(0xc79b3b));
            mustache(p, new Color(0xe0b05a));
            p.line(26, 37, 24, 46, new Color(0xe0b05a), 2.4);
            p.line(38, 37, 40, 46, new Color(0xe0b05a), 2.4);
        }, "brennus");
        reg(p -> { // tokugawa
            bust(p, SKIN, new Color(0x2c3a5a), false);
            hair(p, INK, false);
            p.oval(32, 8, 5, 6, INK);
            p.rect(20, 24, 24, 2, INK);
        }, "tokugawa");
        reg(p -> { // joan d'arc
            hair(p, new Color(0x6a4a2a), false);
            bust(p, SKIN, STEEL_D, true);
            p.oval(32, 20, 13, 8, STEEL_D);
            p.rect(19, 22, 26, 3, STEEL);
            p.line(50, 60, 54, 20, WOOD, 3);
            p.poly(BLUE, 54, 20, 62, 24, 54, 30);
        }, "joan_d_arc");
        reg(p -> { // wang kon
            bust(p, SKIN, new Color(0x2f5d8a), false);
            beard(p, INK, 6);
            p.oval(32, 22, 22, 3.6, INK);
            p.oval(32, 14, 10, 9, INK);
        }, "wang_kon");
        reg(p -> { // isabella
            hair(p, new Color(0x3b2a1c), true);
            bust(p, SKIN, new Color(0xb53a6a), true);
            p.poly(WHITE, 18, 28, 18, 10, 32, 6, 46, 10, 46, 28, 50, 52, 14, 52);
            face(p, SKIN, true);
            crown(p, 32, 6, 16, GOLD);
        }, "isabella");
        reg(p -> { // mursilis
            bust(p, SKIN_T, new Color(0x9a6b3c), false);
            beard(p, INK, 12);
            p.poly(CREAM, 22, 22, 28, 2, 36, 2, 42, 22);
            p.line(24, 18, 40, 18, RED, 2.4);
        }, "mursilis");
        reg(p -> { // gilgamesh
            hair(p, INK, true);
            bust(p, SKIN_T, new Color(0xb4472b), false);
            beard(p, INK, 15);
            crown(p, 32, 12, 20, GOLD);
            p.poly(CREAM, 20, 16, 12, 12, 10, 2, 18, 8);
            p.poly(CREAM, 44, 16, 52, 12, 54, 2, 46, 8);
        }, "gilgamesh");
        reg(p -> { // henry
            bust(p, SKIN, new Color(0x7a2f3a), false);
            beard(p, new Color(0xa5532d), 8);
            p.oval(32, 18, 18, 8, INK);
            p.line(44, 14, 58, 6, WHITE, 3);
        }, "henry");
        reg(p -> { // william of orange
            hair(p, new Color(0x6a4a2a), true);
            bust(p, SKIN, ORANGE, false);
            mustache(p, new Color(0x3b2a1c));
            p.oval(32, 20, 24, 4.4, INK);
            p.oval(32, 14, 11, 8, INK);
            p.line(24, 8, 48, 4, ORANGE, 3.4);
        }, "william_of_orange");
        reg(p -> { // pachacuti
            bust(p, SKIN_T, new Color(0xc0392b), false);
            hair(p, INK, false);
            p.rect(18, 18, 28, 5, RED);
            p.poly(GOLD, 28, 4, 36, 4, 36, 18, 28, 18);
            p.circ(24, 36, 3, GOLD);
            p.circ(40, 36, 3, GOLD);
        }, "pachacuti");
        reg(p -> { // theodora
            hair(p, INK, true);
            bust(p, SKIN, new Color(0x7c3f8a), true);
            crown(p, 32, 10, 24, GOLD);
            p.line(21, 18, 19, 32, GOLD, 2);
            p.line(43, 18, 45, 32, GOLD, 2);
            p.dot(19, 33, 2.4, RED);
            p.dot(45, 33, 2.4, RED);
        }, "theodora");
    }
}

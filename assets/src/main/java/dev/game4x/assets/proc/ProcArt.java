package dev.game4x.assets.proc;

import dev.game4x.assets.RgbaImage;

import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.RadialGradientPaint;
import java.awt.RenderingHints;
import java.awt.geom.AffineTransform;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.geom.Point2D;
import java.awt.geom.QuadCurve2D;
import java.awt.image.BufferedImage;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Random;

/**
 * Процедурная графика карты: всё рисуется кодом (Java2D), детерминированно — одно и то же при каждом запуске.
 * Своя графика проекта, без Civ3: плитки рельефа ромбом 128×64, надстройки (лес, холмы, горы...), реки,
 * берег, дома города и маркеры юнитов. Стиль условный — плоские формы с мягкой тенью, как у настольной игры.
 *
 * <p>Надстройки рисуются на холсте {@link #SPRITE}×{@link #SPRITE}: центр ромба клетки — в точке
 * ({@code SPRITE / 2}, {@link #ANCHOR_Y}) считая сверху. Всё, что красится под игрока (кольцо маркера, флаг,
 * ободок города), рисуется белым — рендер красит его множителем цвета.
 */
public final class ProcArt {

    public static final int TILE_W = 128;
    public static final int TILE_H = 64;
    /** Сторона холста надстройки. */
    public static final int SPRITE = 128;
    /** Расстояние от верха холста надстройки до центра ромба клетки. */
    public static final int ANCHOR_Y = 96;
    /** Размер холста маркера юнита и положение «ног» (низ маркера) от его верха. */
    public static final int MARKER_W = 48;
    public static final int MARKER_H = 64;
    public static final int MARKER_FEET_Y = 56;
    /** Центр и радиус белого круга маркера, куда рисуется значок. */
    public static final int MARKER_DISC_Y = 30;
    public static final int MARKER_DISC_R = 15;
    public static final int BADGE = 32;
    public static final int VARIANTS = 3;

    private ProcArt() {
    }

    /** Все картинки одним словарём: имя → изображение. Порядок вставки стабилен. */
    public static Map<String, RgbaImage> buildAll() {
        Map<String, RgbaImage> all = new LinkedHashMap<>();
        String[] grounds = {"grassland", "plains", "desert", "tundra", "flood_plain", "coast", "sea", "ocean", "unknown"};
        for (String id : grounds) {
            for (int v = 0; v < VARIANTS; v++) {
                all.put("g:" + id + ":" + v, groundTile(id, v));
            }
        }
        for (int v = 0; v < VARIANTS; v++) {
            all.put("o:forest:" + v, forest(v, false));
            all.put("o:pine:" + v, forest(v, true));
            all.put("o:jungle:" + v, jungle(v));
            all.put("o:hills:" + v, hills(v));
            all.put("o:mountains:" + v, mountains(v, false));
            all.put("o:snow:" + v, mountains(v, true));
            all.put("o:marsh:" + v, marsh(v));
        }
        for (int level = 0; level < 3; level++) {
            all.put("city:" + level, city(level));
        }
        all.put("city:ring", cityRing());
        all.put("city:flag", flag());
        for (int side = 0; side < 4; side++) {
            all.put("river:" + side, riverSide(side));
            all.put("shore:" + side, shoreSide(side));
        }
        all.put("marker:body", markerBody());
        all.put("marker:ring", markerRing());
        all.put("badge", badge());
        for (String id : ProcUnitArt.ids()) {
            all.put("unit:" + id, ProcUnitArt.icon(id));
        }
        for (String code : ProcEmoji.CODES) {
            RgbaImage image = ProcEmoji.load(code);
            if (image != null) {
                all.put("em:" + code, image);
            }
        }
        return all;
    }

    // ---------------------------------------------------------------- рельеф

    /** Плитка грунта: ромб 128×64 со сглаженными краями. */
    public static RgbaImage groundTile(String id, int variant) {
        BufferedImage layer = image(TILE_W, TILE_H);
        Graphics2D g = graphics(layer);
        Color base = groundColor(id);
        boolean water = isWaterId(id);
        g.setPaint(new GradientPaint(0, 0, scale(base, water ? 1.02f : 1.07f), 0, TILE_H,
                scale(base, water ? 0.97f : 0.9f)));
        g.fillRect(0, 0, TILE_W, TILE_H);
        Random r = new Random(id.hashCode() * 7919L + variant * 104729L + 17);
        groundDetail(g, id, r);
        // Мягкая подсветка по центру: ромбы читаются как отдельные плитки.
        g.setPaint(new RadialGradientPaint(new Point2D.Float(60, 26), 56, new float[] {0f, 1f},
                new Color[] {new Color(255, 255, 255, 22), new Color(255, 255, 255, 0)}));
        g.fillRect(0, 0, TILE_W, TILE_H);
        g.dispose();
        BufferedImage mask = image(TILE_W, TILE_H);
        Graphics2D m = graphics(mask);
        m.setColor(Color.WHITE);
        m.fill(diamond(64, 32, 64.4, 32.2));
        m.dispose();
        Graphics2D apply = graphics(layer);
        apply.setComposite(AlphaComposite.DstIn);
        apply.drawImage(mask, 0, 0, null);
        apply.dispose();
        if (!isWaterId(id)) {
            bevel(layer);
        }
        return rgba(layer);
    }

    private static boolean isWaterId(String id) {
        return id.equals("coast") || id.equals("sea") || id.equals("ocean");
    }

    private static Color groundColor(String id) {
        return switch (id) {
            case "grassland" -> new Color(104, 160, 74);
            case "plains" -> new Color(176, 174, 92);
            case "desert" -> new Color(226, 200, 134);
            case "tundra" -> new Color(168, 184, 172);
            case "flood_plain" -> new Color(128, 176, 82);
            case "coast" -> new Color(82, 168, 206);
            case "sea" -> new Color(54, 124, 188);
            case "ocean" -> new Color(34, 86, 154);
            default -> new Color(150, 150, 150);
        };
    }

    private static void groundDetail(Graphics2D g, String id, Random r) {
        Color base = groundColor(id);
        switch (id) {
            case "grassland", "flood_plain" -> {
                blobs(g, r, 60, scale(base, 1.18f), scale(base, 0.82f), 4, 16, 34);
                tufts(g, r, 46, scale(base, 1.32f), 4);
                if (id.equals("flood_plain")) {
                    for (int i = 0; i < 5; i++) {
                        g.setColor(new Color(110, 170, 200, 70));
                        g.setStroke(new BasicStroke(2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                        float x = 10 + r.nextInt(100);
                        float y = 8 + r.nextInt(48);
                        g.draw(new QuadCurve2D.Float(x, y, x + 10, y - 4, x + 20, y));
                    }
                }
            }
            case "plains" -> {
                blobs(g, r, 50, scale(base, 1.15f), scale(base, 0.85f), 4, 14, 30);
                tufts(g, r, 60, new Color(214, 196, 98), 5);
            }
            case "desert" -> {
                g.setStroke(new BasicStroke(2.2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                for (int i = 0; i < 8; i++) {
                    float x = r.nextInt(110);
                    float y = 6 + r.nextInt(52);
                    float len = 18 + r.nextInt(26);
                    g.setColor(new Color(196, 160, 100, 90));
                    g.draw(new QuadCurve2D.Float(x, y, x + len / 2, y - 7, x + len, y));
                    g.setColor(new Color(255, 238, 190, 90));
                    g.draw(new QuadCurve2D.Float(x, y - 3, x + len / 2, y - 10, x + len, y - 3));
                }
                blobs(g, r, 24, scale(base, 1.08f), scale(base, 0.92f), 3, 8, 24);
            }
            case "tundra" -> {
                blobs(g, r, 30, scale(base, 1.1f), scale(base, 0.88f), 4, 12, 30);
                blobs(g, r, 14, new Color(246, 250, 252), new Color(236, 242, 248), 10, 22, 150);
                for (int i = 0; i < 18; i++) {
                    g.setColor(new Color(90, 100, 96, 90));
                    g.fill(new Ellipse2D.Float(r.nextInt(124), r.nextInt(60), 2.5f, 2f));
                }
            }
            case "coast", "sea", "ocean" -> {
                boolean deep = id.equals("ocean");
                g.setStroke(new BasicStroke(1.6f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                for (int i = 0; i < (deep ? 7 : 11); i++) {
                    float x = r.nextInt(112);
                    float y = 4 + r.nextInt(56);
                    g.setColor(new Color(255, 255, 255, deep ? 16 : 30));
                    g.draw(new QuadCurve2D.Float(x, y, x + 6, y - 3, x + 12, y));
                    g.draw(new QuadCurve2D.Float(x + 12, y, x + 18, y + 3, x + 24, y));
                }
                blobs(g, r, 18, scale(base, 1.06f), scale(base, 0.94f), 8, 22, 14);
            }
            default -> blobs(g, r, 30, scale(base, 1.1f), scale(base, 0.9f), 4, 14, 30);
        }
    }

    private static void blobs(Graphics2D g, Random r, int count, Color light, Color dark, int minSize, int maxSize,
                              int alpha) {
        for (int i = 0; i < count; i++) {
            Color c = r.nextBoolean() ? light : dark;
            g.setColor(new Color(c.getRed(), c.getGreen(), c.getBlue(), alpha));
            float w = minSize + r.nextInt(maxSize - minSize + 1);
            g.fill(new Ellipse2D.Float(r.nextInt(128) - w / 2, r.nextInt(64) - w / 4, w, w / 2f));
        }
    }

    private static void tufts(Graphics2D g, Random r, int count, Color color, int size) {
        g.setStroke(new BasicStroke(1.2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.setColor(new Color(color.getRed(), color.getGreen(), color.getBlue(), 170));
        for (int i = 0; i < count; i++) {
            float x = r.nextInt(124) + 2;
            float y = r.nextInt(58) + 4;
            g.draw(new Line2D.Float(x, y, x - 1.5f, y - size));
            g.draw(new Line2D.Float(x, y, x + 1.5f, y - size + 1));
            g.draw(new Line2D.Float(x, y, x + 0.2f, y - size - 1));
        }
    }

    /** Светлая кромка сверху и тёмная снизу: плитка слегка «выпуклая». */
    private static void bevel(BufferedImage layer) {
        Graphics2D g = graphics(layer);
        g.setStroke(new BasicStroke(1.4f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER));
        g.setColor(new Color(255, 255, 255, 46));
        g.draw(new Line2D.Float(1.5f, 32, 64, 1.2f));
        g.draw(new Line2D.Float(64, 1.2f, 126.5f, 32));
        g.setColor(new Color(0, 0, 0, 46));
        g.draw(new Line2D.Float(1.5f, 32, 64, 62.8f));
        g.draw(new Line2D.Float(64, 62.8f, 126.5f, 32));
        g.dispose();
    }

    /** Полоса мелководья вдоль стороны водной плитки, за которой суша: сторона 0..3 — СВ, ЮВ, ЮЗ, СЗ. */
    public static RgbaImage shoreSide(int side) {
        BufferedImage layer = image(TILE_W, TILE_H);
        Graphics2D g = graphics(layer);
        Point2D.Float[] corners = {new Point2D.Float(64, 0), new Point2D.Float(128, 32), new Point2D.Float(64, 64),
                new Point2D.Float(0, 32)};
        // Стороны по часовой стрелке от верхнего угла: СВ — верх→право, ЮВ — право→низ, ЮЗ — низ→лево, СЗ — лево→верх.
        Point2D.Float a = corners[side];
        Point2D.Float b = corners[(side + 1) % 4];
        float mx = (a.x + b.x) / 2;
        float my = (a.y + b.y) / 2;
        float nx = 64 - mx;
        float ny = 32 - my;
        float len = (float) Math.hypot(nx, ny);
        nx /= len;
        ny /= len;
        float depth = 15;
        Path2D band = new Path2D.Float();
        band.moveTo(a.x - nx * 2, a.y - ny * 2);
        band.lineTo(b.x - nx * 2, b.y - ny * 2);
        band.lineTo(b.x + nx * depth, b.y + ny * depth);
        band.lineTo(a.x + nx * depth, a.y + ny * depth);
        band.closePath();
        g.setPaint(new GradientPaint(mx, my, new Color(214, 240, 246, 190), mx + nx * depth, my + ny * depth,
                new Color(214, 240, 246, 0)));
        g.fill(band);
        g.setStroke(new BasicStroke(1.5f));
        g.setColor(new Color(255, 255, 255, 120));
        g.draw(new Line2D.Float(a.x + nx * 1.5f, a.y + ny * 1.5f, b.x + nx * 1.5f, b.y + ny * 1.5f));
        g.dispose();
        BufferedImage mask = image(TILE_W, TILE_H);
        Graphics2D m = graphics(mask);
        m.setColor(Color.WHITE);
        m.fill(diamond(64, 32, 64.4, 32.2));
        m.dispose();
        Graphics2D apply = graphics(layer);
        apply.setComposite(AlphaComposite.DstIn);
        apply.drawImage(mask, 0, 0, null);
        apply.dispose();
        return rgba(layer);
    }

    /** Река вдоль стороны клетки: холст 128×64 с центром ромба посередине, линия чуть выходит за ромб. */
    public static RgbaImage riverSide(int side) {
        BufferedImage layer = image(TILE_W + 16, TILE_H + 16);
        Graphics2D g = graphics(layer);
        float ox = 8;
        float oy = 8;
        Point2D.Float[] corners = {new Point2D.Float(64, 0), new Point2D.Float(128, 32), new Point2D.Float(64, 64),
                new Point2D.Float(0, 32)};
        Point2D.Float a = corners[side];
        Point2D.Float b = corners[(side + 1) % 4];
        float mx = (a.x + b.x) / 2 + (side % 2 == 0 ? 3 : -3);
        float my = (a.y + b.y) / 2 + (side < 2 ? -2 : 2);
        Path2D path = new Path2D.Float();
        path.moveTo(a.x + ox, a.y + oy);
        path.quadTo(mx + ox, my + oy, b.x + ox, b.y + oy);
        g.setStroke(new BasicStroke(8f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.setColor(new Color(36, 92, 158, 230));
        g.draw(path);
        g.setStroke(new BasicStroke(4.6f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.setColor(new Color(96, 170, 226, 255));
        g.draw(path);
        g.setStroke(new BasicStroke(1.4f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.setColor(new Color(200, 232, 250, 200));
        g.draw(path);
        g.dispose();
        return rgba(layer);
    }

    // ---------------------------------------------------------------- надстройки

    /** Лес: широколиственный или хвойный. */
    public static RgbaImage forest(int variant, boolean pine) {
        BufferedImage im = image(SPRITE, SPRITE);
        Graphics2D g = graphics(im);
        Random r = new Random(pine ? 4001 + variant * 31 : 1001 + variant * 37);
        int count = 8;
        float[][] spots = scatter(r, count, 0.82f);
        for (float[] s : spots) {
            float scale = 0.85f + r.nextFloat() * 0.35f;
            if (pine) {
                pineTree(g, s[0], s[1], scale);
            } else {
                Color leaf = r.nextBoolean() ? new Color(54, 126, 52) : new Color(76, 146, 58);
                broadleaf(g, s[0], s[1], scale, leaf);
            }
        }
        g.dispose();
        return rgba(im);
    }

    public static RgbaImage jungle(int variant) {
        BufferedImage im = image(SPRITE, SPRITE);
        Graphics2D g = graphics(im);
        Random r = new Random(2001 + variant * 41);
        float[][] spots = scatter(r, 9, 0.86f);
        for (float[] s : spots) {
            float scale = 0.9f + r.nextFloat() * 0.3f;
            if (r.nextInt(3) == 0) {
                palm(g, s[0], s[1], scale, r);
            } else {
                broadleaf(g, s[0], s[1], scale, r.nextBoolean() ? new Color(30, 112, 58) : new Color(44, 134, 64));
            }
        }
        g.dispose();
        return rgba(im);
    }

    /** Болото: лужи и камыш в пределах ромба. */
    public static RgbaImage marsh(int variant) {
        BufferedImage im = image(SPRITE, SPRITE);
        Graphics2D g = graphics(im);
        Random r = new Random(3001 + variant * 43);
        float[][] spots = scatter(r, 6, 0.8f);
        for (float[] s : spots) {
            float w = 18 + r.nextInt(16);
            g.setColor(new Color(40, 100, 96, 150));
            g.fill(new Ellipse2D.Float(s[0] - w / 2, s[1] - w / 4, w, w / 2));
            g.setColor(new Color(130, 190, 190, 110));
            g.fill(new Ellipse2D.Float(s[0] - w / 2 + 2, s[1] - w / 4 + 1, w * 0.6f, w * 0.18f));
        }
        g.setStroke(new BasicStroke(1.3f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        for (float[] s : scatter(r, 10, 0.85f)) {
            g.setColor(new Color(92, 118, 56));
            for (int k = -1; k <= 1; k++) {
                g.draw(new Line2D.Float(s[0] + k * 1.6f, s[1], s[0] + k * 3.4f, s[1] - 9 - r.nextInt(4)));
            }
            g.setColor(new Color(120, 82, 50));
            g.fill(new Ellipse2D.Float(s[0] + 1, s[1] - 12, 2.4f, 5));
        }
        g.dispose();
        return rgba(im);
    }

    public static RgbaImage hills(int variant) {
        BufferedImage im = image(SPRITE, SPRITE);
        Graphics2D g = graphics(im);
        Random r = new Random(5001 + variant * 47);
        float[][] mounds = {{44, 97, 54, 25}, {86, 99, 52, 23}, {65, 90, 60, 30}};
        for (float[] m : mounds) {
            float jitter = r.nextFloat() * 6 - 3;
            mound(g, m[0] + jitter, m[1], m[2], m[3] + r.nextInt(4), new Color(150, 158, 82));
        }
        g.dispose();
        return rgba(im);
    }

    public static RgbaImage mountains(int variant, boolean snow) {
        BufferedImage im = image(SPRITE, SPRITE);
        Graphics2D g = graphics(im);
        Random r = new Random(6001 + variant * 53);
        peak(g, 36 + r.nextInt(6), 100, 52, 40 + r.nextInt(6), snow);
        peak(g, 88 + r.nextInt(6) - 3, 102, 56, 44 + r.nextInt(6), snow);
        peak(g, 62, 96, 70, 62 + r.nextInt(8), snow);
        g.dispose();
        return rgba(im);
    }

    /** Случайные точки внутри ромба клетки, отсортированные по y (сзади вперёд). */
    private static float[][] scatter(Random r, int count, float fill) {
        float[][] out = new float[count][];
        for (int i = 0; i < count; i++) {
            float u = (r.nextFloat() - 0.5f) * fill;
            float v = (r.nextFloat() - 0.5f) * fill;
            out[i] = new float[] {64 + (u - v) * 58, ANCHOR_Y + (u + v) * 29};
        }
        java.util.Arrays.sort(out, (p, q) -> Float.compare(p[1], q[1]));
        return out;
    }

    private static void shadow(Graphics2D g, float x, float y, float w) {
        g.setColor(new Color(20, 40, 20, 62));
        g.fill(new Ellipse2D.Float(x - w / 2, y - w / 6, w, w / 3));
    }

    private static void broadleaf(Graphics2D g, float x, float y, float s, Color leaf) {
        shadow(g, x + 2 * s, y, 18 * s);
        g.setColor(new Color(92, 62, 38));
        g.fill(new Path2D.Float(new java.awt.geom.Rectangle2D.Float(x - 1.6f * s, y - 9 * s, 3.2f * s, 9 * s)));
        float r = 10 * s;
        float cy = y - 16 * s;
        g.setPaint(new RadialGradientPaint(new Point2D.Float(x - 3 * s, cy - 4 * s), r * 1.5f, new float[] {0f, 1f},
                new Color[] {scale(leaf, 1.35f), scale(leaf, 0.72f)}));
        g.fill(new Ellipse2D.Float(x - r, cy - r, 2 * r, 2 * r * 0.95f));
        g.setColor(new Color(0, 0, 0, 36));
        g.setStroke(new BasicStroke(1f));
        g.draw(new Ellipse2D.Float(x - r, cy - r, 2 * r, 2 * r * 0.95f));
    }

    private static void pineTree(Graphics2D g, float x, float y, float s) {
        shadow(g, x + 2 * s, y, 16 * s);
        g.setColor(new Color(86, 58, 36));
        g.fill(new java.awt.geom.Rectangle2D.Float(x - 1.5f * s, y - 6 * s, 3 * s, 6 * s));
        float[] widths = {17, 13.5f, 10};
        float top = y - 4 * s;
        for (int i = 0; i < 3; i++) {
            float w = widths[i] * s;
            float h = 13 * s;
            float by = top - i * 8.5f * s;
            Path2D left = new Path2D.Float();
            left.moveTo(x - w / 2, by);
            left.lineTo(x, by - h);
            left.lineTo(x, by);
            left.closePath();
            Path2D right = new Path2D.Float();
            right.moveTo(x + w / 2, by);
            right.lineTo(x, by - h);
            right.lineTo(x, by);
            right.closePath();
            g.setColor(new Color(46, 120, 80 - i * 4));
            g.fill(left);
            g.setColor(new Color(30, 88, 62));
            g.fill(right);
        }
    }

    private static void palm(Graphics2D g, float x, float y, float s, Random r) {
        shadow(g, x + 2 * s, y, 16 * s);
        g.setColor(new Color(110, 84, 52));
        g.setStroke(new BasicStroke(2.6f * s, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        float topX = x + (r.nextFloat() - 0.5f) * 6 * s;
        float topY = y - 24 * s;
        g.draw(new QuadCurve2D.Float(x, y, x + 3 * s, y - 12 * s, topX, topY));
        AffineTransform before = g.getTransform();
        for (int i = 0; i < 6; i++) {
            g.setTransform(before);
            g.translate(topX, topY);
            g.rotate(Math.toRadians(-90 + i * 60 - 30));
            g.setColor(i % 2 == 0 ? new Color(38, 140, 66) : new Color(26, 112, 56));
            g.fill(new Ellipse2D.Float(0, -2.4f * s, 13 * s, 4.8f * s));
        }
        g.setTransform(before);
    }

    private static void mound(Graphics2D g, float cx, float baseY, float w, float h, Color color) {
        Path2D p = new Path2D.Float();
        p.moveTo(cx - w / 2, baseY);
        p.curveTo(cx - w / 4, baseY - h * 1.35f, cx + w / 4, baseY - h * 1.35f, cx + w / 2, baseY);
        p.closePath();
        g.setPaint(new GradientPaint(cx - w / 3, baseY - h, scale(color, 1.22f), cx + w / 2, baseY, scale(color, 0.7f)));
        g.fill(p);
        g.setColor(new Color(60, 56, 24, 80));
        g.setStroke(new BasicStroke(1.1f));
        g.draw(p);
        g.setColor(new Color(255, 255, 220, 40));
        g.fill(new Ellipse2D.Float(cx - w / 4, baseY - h * 0.85f, w * 0.28f, h * 0.2f));
    }

    private static void peak(Graphics2D g, float cx, float baseY, float w, float h, boolean snow) {
        shadow(g, cx + 6, baseY, w * 0.9f);
        Path2D lit = new Path2D.Float();
        lit.moveTo(cx - w / 2, baseY);
        lit.lineTo(cx - w * 0.2f, baseY - h * 0.6f);
        lit.lineTo(cx, baseY - h);
        lit.lineTo(cx + w * 0.04f, baseY);
        lit.closePath();
        Path2D dark = new Path2D.Float();
        dark.moveTo(cx, baseY - h);
        dark.lineTo(cx + w * 0.22f, baseY - h * 0.56f);
        dark.lineTo(cx + w / 2, baseY);
        dark.lineTo(cx + w * 0.04f, baseY);
        dark.closePath();
        g.setPaint(new GradientPaint(cx, baseY - h, new Color(168, 146, 128), cx, baseY, new Color(126, 108, 96)));
        g.fill(lit);
        g.setPaint(new GradientPaint(cx, baseY - h, new Color(120, 100, 92), cx, baseY, new Color(86, 72, 68)));
        g.fill(dark);
        g.setColor(new Color(40, 30, 28, 90));
        g.setStroke(new BasicStroke(1f));
        g.draw(lit);
        g.draw(dark);
        if (snow) {
            Path2D capLit = new Path2D.Float();
            capLit.moveTo(cx, baseY - h);
            capLit.lineTo(cx - w * 0.16f, baseY - h * 0.64f);
            capLit.lineTo(cx - w * 0.08f, baseY - h * 0.7f);
            capLit.lineTo(cx - w * 0.02f, baseY - h * 0.58f);
            capLit.lineTo(cx + w * 0.02f, baseY - h * 0.7f);
            capLit.closePath();
            Path2D capDark = new Path2D.Float();
            capDark.moveTo(cx, baseY - h);
            capDark.lineTo(cx + w * 0.02f, baseY - h * 0.7f);
            capDark.lineTo(cx + w * 0.07f, baseY - h * 0.55f);
            capDark.lineTo(cx + w * 0.12f, baseY - h * 0.66f);
            capDark.lineTo(cx + w * 0.18f, baseY - h * 0.6f);
            capDark.closePath();
            g.setColor(new Color(250, 252, 255));
            g.fill(capLit);
            g.setColor(new Color(208, 220, 236));
            g.fill(capDark);
        }
    }

    // ---------------------------------------------------------------- город

    /** Дома города: размер 0 — посёлок, 1 — город, 2 — большой город. Крыши терракотовые, игрок — флагом и ободком. */
    public static RgbaImage city(int level) {
        BufferedImage im = image(SPRITE, SPRITE);
        Graphics2D g = graphics(im);
        // Площадка под застройку.
        g.setColor(new Color(0, 0, 0, 40));
        g.fill(diamond(66, ANCHOR_Y + 2, 56, 28));
        g.setPaint(new GradientPaint(0, ANCHOR_Y - 28, new Color(196, 176, 130), 0, ANCHOR_Y + 28,
                new Color(166, 146, 104)));
        g.fill(diamond(64, ANCHOR_Y, 54, 27));
        Color[] roofs = {new Color(190, 86, 62), new Color(176, 98, 60), new Color(160, 72, 58), new Color(204, 120, 70)};
        double[][] houses;
        double[][] towers;
        if (level == 0) {
            houses = new double[][] {{-0.40, -0.05, 0.30, 0.28, 17}, {0.12, 0.18, 0.30, 0.30, 15}, {0.22, -0.40, 0.26, 0.24, 13}};
            towers = new double[0][];
        } else if (level == 1) {
            houses = new double[][] {{-0.62, 0.0, 0.28, 0.26, 17}, {-0.20, -0.52, 0.28, 0.26, 16}, {0.34, -0.50, 0.28, 0.26, 15},
                    {-0.30, 0.34, 0.30, 0.28, 18}, {0.24, 0.28, 0.30, 0.30, 16}, {0.62, 0.0, 0.24, 0.24, 14}};
            towers = new double[][] {{-0.1, -0.04, 0.20, 0.20, 36}};
        } else {
            houses = new double[][] {{-0.74, 0.0, 0.26, 0.24, 18}, {-0.40, -0.58, 0.26, 0.24, 17}, {0.08, -0.74, 0.26, 0.24, 16},
                    {0.56, -0.50, 0.26, 0.24, 17}, {-0.52, 0.42, 0.28, 0.26, 20}, {0.0, 0.62, 0.28, 0.26, 18},
                    {0.58, 0.30, 0.28, 0.26, 19}, {0.76, -0.06, 0.22, 0.22, 15}, {-0.30, 0.0, 0.26, 0.24, 24}};
            towers = new double[][] {{0.16, -0.12, 0.24, 0.24, 50}, {-0.60, -0.28, 0.18, 0.18, 34}};
        }
        // Сзади вперёд: по сумме u + v.
        java.util.List<double[]> all = new java.util.ArrayList<>();
        for (double[] h : houses) {
            all.add(new double[] {h[0], h[1], h[2], h[3], h[4], 0});
        }
        for (double[] t : towers) {
            all.add(new double[] {t[0], t[1], t[2], t[3], t[4], 1});
        }
        all.sort((p, q) -> Double.compare(p[0] + p[1], q[0] + q[1]));
        int index = 0;
        for (double[] b : all) {
            if (b[5] == 0) {
                house(g, b[0], b[1], b[2], b[3], (float) b[4], roofs[index % roofs.length]);
            } else {
                tower(g, b[0], b[1], b[2], b[3], (float) b[4]);
            }
            index++;
        }
        g.dispose();
        return rgba(im);
    }

    private static Point2D.Float p(double u, double v, double z) {
        return new Point2D.Float((float) (64 + (u - v) * 32), (float) (ANCHOR_Y + (u + v) * 16 - z));
    }

    private static Path2D poly(Point2D.Float... points) {
        Path2D path = new Path2D.Float();
        path.moveTo(points[0].x, points[0].y);
        for (int i = 1; i < points.length; i++) {
            path.lineTo(points[i].x, points[i].y);
        }
        path.closePath();
        return path;
    }

    private static void fillOutlined(Graphics2D g, Path2D shape, Color fill) {
        g.setColor(fill);
        g.fill(shape);
        g.setColor(new Color(50, 30, 20, 90));
        g.setStroke(new BasicStroke(0.9f));
        g.draw(shape);
    }

    private static void house(Graphics2D g, double cu, double cv, double du, double dv, float h, Color roof) {
        du *= 1.3;
        dv *= 1.3;
        h *= 1.25f;
        double u0 = cu - du / 2;
        double u1 = cu + du / 2;
        double v0 = cv - dv / 2;
        double v1 = cv + dv / 2;
        double um = cu;
        float rise = h * 0.55f;
        // Стена, смотрящая вдоль v (левая нижняя) с фронтоном, и стена вдоль u (правая нижняя).
        fillOutlined(g, poly(p(u0, v1, 0), p(u1, v1, 0), p(u1, v1, h), p(um, v1, h + rise), p(u0, v1, h)),
                new Color(240, 226, 198));
        fillOutlined(g, poly(p(u1, v0, 0), p(u1, v1, 0), p(u1, v1, h), p(u1, v0, h)), new Color(204, 188, 158));
        fillOutlined(g, poly(p(u0, v0, h), p(u0, v1, h), p(um, v1, h + rise), p(um, v0, h + rise)), scale(roof, 1.12f));
        fillOutlined(g, poly(p(u1, v0, h), p(u1, v1, h), p(um, v1, h + rise), p(um, v0, h + rise)), scale(roof, 0.78f));
        // Окошко и дверь на фронтоне.
        g.setColor(new Color(70, 50, 36, 190));
        g.fill(poly(p(um - du * 0.1, v1, 2), p(um + du * 0.1, v1, 2), p(um + du * 0.1, v1, h * 0.55), p(um - du * 0.1, v1, h * 0.55)));
    }

    private static void tower(Graphics2D g, double cu, double cv, double du, double dv, float h) {
        du *= 1.25;
        dv *= 1.25;
        h *= 1.2f;
        double u0 = cu - du / 2;
        double u1 = cu + du / 2;
        double v0 = cv - dv / 2;
        double v1 = cv + dv / 2;
        fillOutlined(g, poly(p(u0, v1, 0), p(u1, v1, 0), p(u1, v1, h), p(u0, v1, h)), new Color(224, 218, 206));
        fillOutlined(g, poly(p(u1, v0, 0), p(u1, v1, 0), p(u1, v1, h), p(u1, v0, h)), new Color(180, 174, 164));
        float rise = h * 0.45f;
        Point2D.Float apex = p(cu, cv, h + rise);
        Color roof = new Color(150, 66, 56);
        fillOutlined(g, poly(p(u0, v0, h), p(u0, v1, h), apex), scale(roof, 1.1f));
        fillOutlined(g, poly(p(u0, v1, h), p(u1, v1, h), apex), scale(roof, 1.0f));
        fillOutlined(g, poly(p(u1, v0, h), p(u1, v1, h), apex), scale(roof, 0.74f));
        g.setColor(new Color(60, 44, 36, 200));
        g.fill(poly(p(cu - du * 0.12, v1, h * 0.55), p(cu + du * 0.12, v1, h * 0.55), p(cu + du * 0.12, v1, h * 0.8),
                p(cu - du * 0.12, v1, h * 0.8)));
    }

    /** Белый ободок площадки города: красится в цвет игрока. */
    public static RgbaImage cityRing() {
        BufferedImage im = image(SPRITE, SPRITE);
        Graphics2D g = graphics(im);
        g.setStroke(new BasicStroke(3.2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.setColor(Color.WHITE);
        g.draw(diamond(64, ANCHOR_Y, 55, 27.5));
        g.dispose();
        return rgba(im);
    }

    /** Белый флажок на шесте, красится в цвет игрока; холст 128×128, шест на правом краю площадки. */
    public static RgbaImage flag() {
        BufferedImage im = image(SPRITE, SPRITE);
        Graphics2D g = graphics(im);
        float x = 92;
        float y = ANCHOR_Y + 6;
        g.setColor(new Color(60, 50, 44));
        g.setStroke(new BasicStroke(1.6f));
        g.draw(new Line2D.Float(x, y, x, y - 30));
        Path2D cloth = new Path2D.Float();
        cloth.moveTo(x + 0.8f, y - 30);
        cloth.quadTo(x + 8, y - 31, x + 15, y - 26);
        cloth.quadTo(x + 8, y - 23, x + 0.8f, y - 20);
        cloth.closePath();
        g.setColor(Color.WHITE);
        g.fill(cloth);
        g.dispose();
        return rgba(im);
    }

    // ---------------------------------------------------------------- юниты и значки

    /** Тело маркера юнита: тень, указатель, тёмный кант и белый круг под значок. Кольцо — отдельно, белое. */
    public static RgbaImage markerBody() {
        BufferedImage im = image(MARKER_W, MARKER_H);
        Graphics2D g = graphics(im);
        g.setColor(new Color(0, 0, 0, 70));
        g.fill(new Ellipse2D.Float(24 - 14, MARKER_FEET_Y - 4, 28, 9));
        Path2D pointer = new Path2D.Float();
        pointer.moveTo(16, 44);
        pointer.lineTo(24, MARKER_FEET_Y);
        pointer.lineTo(32, 44);
        pointer.closePath();
        g.setColor(new Color(34, 34, 40));
        g.fill(pointer);
        g.setColor(new Color(34, 34, 40));
        g.fill(new Ellipse2D.Float(24 - 21, MARKER_DISC_Y - 21, 42, 42));
        g.setPaint(new GradientPaint(0, MARKER_DISC_Y - 15, new Color(255, 253, 246), 0, MARKER_DISC_Y + 15,
                new Color(226, 222, 210)));
        g.fill(new Ellipse2D.Float(24 - MARKER_DISC_R, MARKER_DISC_Y - MARKER_DISC_R, 2 * MARKER_DISC_R, 2 * MARKER_DISC_R));
        g.dispose();
        return rgba(im);
    }

    /** Белое кольцо маркера между тёмным кантом и кругом: красится в цвет игрока. */
    public static RgbaImage markerRing() {
        BufferedImage im = image(MARKER_W, MARKER_H);
        Graphics2D g = graphics(im);
        g.setColor(Color.WHITE);
        g.fill(new Ellipse2D.Float(24 - 19, MARKER_DISC_Y - 19, 38, 38));
        g.setComposite(AlphaComposite.Clear);
        g.fill(new Ellipse2D.Float(24 - MARKER_DISC_R, MARKER_DISC_Y - MARKER_DISC_R, 2 * MARKER_DISC_R, 2 * MARKER_DISC_R));
        g.dispose();
        Graphics2D pointer = graphics(im);
        Path2D tip = new Path2D.Float();
        tip.moveTo(18, 46);
        tip.lineTo(24, MARKER_FEET_Y - 2);
        tip.lineTo(30, 46);
        tip.closePath();
        pointer.setColor(Color.WHITE);
        pointer.fill(tip);
        pointer.dispose();
        return rgba(im);
    }

    /** Круглая плашка под значок ресурса. */
    public static RgbaImage badge() {
        BufferedImage im = image(BADGE, BADGE);
        Graphics2D g = graphics(im);
        g.setColor(new Color(0, 0, 0, 70));
        g.fill(new Ellipse2D.Float(3, 5, 26, 24));
        g.setColor(new Color(30, 34, 44, 235));
        g.fill(new Ellipse2D.Float(2, 2, 27, 27));
        g.setColor(new Color(250, 246, 232));
        g.fill(new Ellipse2D.Float(4, 4, 23, 23));
        g.dispose();
        return rgba(im);
    }

    // ---------------------------------------------------------------- общее

    private static Path2D diamond(double cx, double cy, double hw, double hh) {
        Path2D path = new Path2D.Double();
        path.moveTo(cx - hw, cy);
        path.lineTo(cx, cy - hh);
        path.lineTo(cx + hw, cy);
        path.lineTo(cx, cy + hh);
        path.closePath();
        return path;
    }

    static Color scale(Color color, float factor) {
        return new Color(Math.min(255, Math.round(color.getRed() * factor)),
                Math.min(255, Math.round(color.getGreen() * factor)),
                Math.min(255, Math.round(color.getBlue() * factor)), color.getAlpha());
    }

    private static BufferedImage image(int w, int h) {
        return new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
    }

    private static Graphics2D graphics(BufferedImage image) {
        Graphics2D g = image.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        return g;
    }

    static RgbaImage rgba(BufferedImage image) {
        int w = image.getWidth();
        int h = image.getHeight();
        return new RgbaImage(w, h, image.getRGB(0, 0, w, h, null, 0, w));
    }
}

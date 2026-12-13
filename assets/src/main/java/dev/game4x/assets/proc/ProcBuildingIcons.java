package dev.game4x.assets.proc;

import dev.game4x.assets.RgbaImage;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.geom.Arc2D;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Значки построек и чудес, нарисованные кодом (Java2D): плашка цвета категории и узнаваемый символ.
 * Ключ — id постройки ({@code Civ3Buildings}: имя в нижнем регистре, не-буквы → {@code _}).
 * Все числа здесь — координаты рисунка на сетке 64×64, игровых чисел нет. Рисуется вдвое крупнее и сжимается —
 * края гладкие. Для неизвестного id — серая плашка со знаком вопроса-колонной.
 */
public final class ProcBuildingIcons {

    public static final int SIZE = 64;
    private static final int SUPER = 2;

    private static final Color CREAM = new Color(0xF4ECD6);
    private static final Color DARK = new Color(0x2A2630);
    private static final Color GOLD = new Color(0xE8B93A);
    private static final Color RED = new Color(0xC8402F);
    private static final Color BLUE = new Color(0x3F7FC8);
    private static final Color GREEN = new Color(0x4DA84D);
    private static final Color STONE = new Color(0xB9B3A7);
    private static final Color BROWN = new Color(0x8E5B2C);
    private static final Color WATER = new Color(0x58AEDC);
    private static final Color GREY = new Color(0x7C8088);
    private static final Color BLACK = new Color(0x22232A);

    /** Категория задаёт цвет плашки. */
    private enum Cat {
        CULTURE(0x7B4FA3, 0x4A2D6E), COMMERCE(0xC98F1E, 0x8A5C0C), SCIENCE(0x3C79C2, 0x1F4A8A),
        INDUSTRY(0x8A8F98, 0x4C515A), MILITARY(0xB23A2E, 0x6E1C16), LIFE(0x4E9E4E, 0x2A6A33),
        SEA(0x2E9AB8, 0x146A86), SPACE(0x2B3A78, 0x0D1230), STATE(0xA8882E, 0x6B5311), WONDER_STONE(0xC9A24B, 0x7A5A18);

        final Color top;
        final Color bottom;

        Cat(int top, int bottom) {
            this.top = new Color(top);
            this.bottom = new Color(bottom);
        }
    }

    private ProcBuildingIcons() {
    }

    /** Все значки одним словарём id → картинка; порядок стабилен. */
    public static Map<String, RgbaImage> buildAll() {
        Map<String, RgbaImage> all = new LinkedHashMap<>();
        for (String id : IDS) {
            all.put(id, icon(id));
        }
        return all;
    }

    /** Значок постройки по id в базовом размере {@link #SIZE}. */
    public static RgbaImage icon(String id) {
        return icon(id, SIZE);
    }

    /**
     * Значок постройки по id, нарисованный сразу в нужном размере (не растянутый из маленького): рисунок задан
     * на сетке 64×64 и масштабируется вместе с толщиной линий. Неизвестному id — нейтральный значок.
     * Меньше 24 px мелкие детали сливаются — для таких размеров лучше брать крупнее и сжимать при показе.
     */
    public static RgbaImage icon(String id, int size) {
        if (size < 8 || size > 1024) {
            throw new IllegalArgumentException("size " + size);
        }
        int n = size * SUPER;
        BufferedImage big = new BufferedImage(n, n, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = big.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        double k = (double) n / SIZE;
        g.scale(k, k);
        Cat cat = category(id);
        plate(g, cat, isGreatWonder(id), isSmallWonder(id));
        g.setStroke(new BasicStroke(1.3f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        glyph(g, id);
        g.dispose();
        return downscale(big, size);
    }

    private static RgbaImage downscale(BufferedImage big, int size) {
        int[] out = new int[size * size];
        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) {
                int a = 0;
                int r = 0;
                int gr = 0;
                int b = 0;
                for (int dy = 0; dy < SUPER; dy++) {
                    for (int dx = 0; dx < SUPER; dx++) {
                        int p = big.getRGB(x * SUPER + dx, y * SUPER + dy);
                        int pa = p >>> 24;
                        a += pa;
                        r += ((p >> 16) & 255) * pa;
                        gr += ((p >> 8) & 255) * pa;
                        b += (p & 255) * pa;
                    }
                }
                if (a == 0) {
                    continue;
                }
                out[y * size + x] = ((a / (SUPER * SUPER)) << 24) | ((r / a) << 16) | ((gr / a) << 8) | (b / a);
            }
        }
        return new RgbaImage(size, size, out);
    }

    // ---------------------------------------------------------------- плашка

    private static void plate(Graphics2D g, Cat cat, boolean wonder, boolean small) {
        RoundRectangle2D body = new RoundRectangle2D.Float(2, 2, 60, 60, 14, 14);
        g.setPaint(new GradientPaint(0, 2, cat.top, 0, 62, cat.bottom));
        g.fill(body);
        // Блик сверху.
        g.setPaint(new Color(255, 255, 255, 45));
        g.fill(new RoundRectangle2D.Float(5, 4, 54, 24, 10, 10));
        g.setStroke(new BasicStroke(2f));
        g.setPaint(DARK);
        g.draw(body);
        if (wonder) {
            g.setStroke(new BasicStroke(1.6f));
            g.setPaint(GOLD);
            g.draw(new RoundRectangle2D.Float(4.2f, 4.2f, 55.6f, 55.6f, 11, 11));
            g.setPaint(new Color(255, 236, 160, 200));
            g.fill(star(55, 9, 3.6f));
        } else if (small) {
            // Малое чудо: серебряная кайма и ромбик — отличие от золотой каймы и звезды великих чудес.
            g.setStroke(new BasicStroke(1.6f));
            g.setPaint(new Color(0xD5DEE8));
            g.draw(new RoundRectangle2D.Float(4.2f, 4.2f, 55.6f, 55.6f, 11, 11));
            g.setPaint(new Color(0xF2F6FA));
            g.fill(poly(55, 4.6, 59.4, 9, 55, 13.4, 50.6, 9));
            g.setPaint(DARK);
            g.setStroke(new BasicStroke(0.7f));
            g.draw(poly(55, 4.6, 59.4, 9, 55, 13.4, 50.6, 9));
        }
    }

    private static Cat category(String id) {
        return switch (id) {
            case "palace", "forbidden_palace", "secret_police_hq", "courthouse", "police_station", "civil_defense",
                 "the_united_nations", "universal_suffrage", "heroic_epic" -> Cat.STATE;
            case "temple", "cathedral", "colosseum", "the_oracle", "sistine_chapel", "shakespeare_s_theater",
                 "js_bach_s_cathedral", "the_temple_of_artemis", "the_statue_of_zeus",
                 "the_mausoleum_of_mausollos", "the_hanging_gardens" -> Cat.CULTURE;
            case "marketplace", "bank", "wealth", "stock_exchange", "wall_street", "smith_s_trading_company",
                 "airport", "the_colossus", "magellan_s_voyage" -> Cat.COMMERCE;
            case "library", "university", "research_lab", "the_great_library", "copernicus_observatory",
                 "newton_s_university", "leonardo_s_workshop", "the_internet", "seti_program",
                 "theory_of_evolution", "intelligence_agency" -> Cat.SCIENCE;
            case "factory", "manufacturing_plant", "recycling_center", "coal_plant", "hydro_plant", "nuclear_plant",
                 "solar_plant", "iron_works", "hoover_dam", "the_pyramids", "mass_transit_system" -> Cat.INDUSTRY;
            case "barracks", "walls", "sam_missile_battery", "coastal_fortress", "the_great_wall",
                 "sun_tzu_s_art_of_war", "the_manhattan_project", "military_academy", "the_pentagon",
                 "strategic_missile_defense", "knights_templar" -> Cat.MILITARY;
            case "granary", "aqueduct", "hospital", "longevity", "cure_for_cancer", "battlefield_medicine" -> Cat.LIFE;
            case "harbor", "offshore_platform", "commercial_dock", "the_great_lighthouse" -> Cat.SEA;
            case "apollo_program", "ss_thrusters", "ss_engine", "ss_docking_bay", "ss_cockpit", "ss_fuel_cells",
                 "ss_life_support_system", "ss_stasis_chamber", "ss_storage_supply",
                 "ss_planetary_party_lounge", "ss_exterior_casing" -> Cat.SPACE;
            default -> Cat.WONDER_STONE;
        };
    }

    private static boolean isGreatWonder(String id) {
        return contains(GREAT_WONDERS, id);
    }

    private static boolean isSmallWonder(String id) {
        return contains(SMALL_WONDERS, id);
    }

    private static boolean contains(String[] list, String id) {
        for (String w : list) {
            if (w.equals(id)) {
                return true;
            }
        }
        return false;
    }

    // ---------------------------------------------------------------- примитивы

    private static Shape rect(double x, double y, double w, double h) {
        return new java.awt.geom.Rectangle2D.Double(x, y, w, h);
    }

    private static Shape oval(double x, double y, double w, double h) {
        return new Ellipse2D.Double(x, y, w, h);
    }

    private static Shape poly(double... xy) {
        Path2D.Double p = new Path2D.Double();
        p.moveTo(xy[0], xy[1]);
        for (int i = 2; i < xy.length; i += 2) {
            p.lineTo(xy[i], xy[i + 1]);
        }
        p.closePath();
        return p;
    }

    /** Полукруг-купол над линией y: центр cx, радиус r. */
    private static Shape dome(double cx, double y, double r) {
        Path2D.Double p = new Path2D.Double();
        p.append(new Arc2D.Double(cx - r, y - r, 2 * r, 2 * r, 0, 180, Arc2D.CHORD), false);
        return p;
    }

    private static Shape arch(double x, double y, double w, double h) {
        Path2D.Double p = new Path2D.Double();
        p.moveTo(x, y + h);
        p.lineTo(x, y + w / 2);
        p.append(new Arc2D.Double(x, y, w, w, 180, -180, Arc2D.OPEN), true);
        p.lineTo(x + w, y + h);
        p.closePath();
        return p;
    }

    private static Shape star(double cx, double cy, double r) {
        double[] xy = new double[20];
        for (int i = 0; i < 10; i++) {
            double a = -Math.PI / 2 + i * Math.PI / 5;
            double rr = i % 2 == 0 ? r : r * 0.42;
            xy[2 * i] = cx + Math.cos(a) * rr;
            xy[2 * i + 1] = cy + Math.sin(a) * rr;
        }
        return poly(xy);
    }

    private static void fill(Graphics2D g, Shape s, Color c) {
        g.setPaint(c);
        g.fill(s);
    }

    /** Заливка с тёмным кантом. */
    private static void o(Graphics2D g, Shape s, Color c) {
        g.setPaint(c);
        g.fill(s);
        g.setPaint(DARK);
        g.draw(s);
    }

    private static void line(Graphics2D g, double x1, double y1, double x2, double y2, double w, Color c) {
        java.awt.Stroke old = g.getStroke();
        g.setStroke(new BasicStroke((float) w, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.setPaint(c);
        g.draw(new java.awt.geom.Line2D.Double(x1, y1, x2, y2));
        g.setStroke(old);
    }

    private static void stroke(Graphics2D g, Shape s, double w, Color c) {
        java.awt.Stroke old = g.getStroke();
        g.setStroke(new BasicStroke((float) w, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.setPaint(c);
        g.draw(s);
        g.setStroke(old);
    }

    private static Shape arc(double x, double y, double w, double h, double start, double extent) {
        return new Arc2D.Double(x, y, w, h, start, extent, Arc2D.OPEN);
    }

    private static Shape pie(double x, double y, double w, double h, double start, double extent) {
        return new Arc2D.Double(x, y, w, h, start, extent, Arc2D.PIE);
    }

    private static void coin(Graphics2D g, double cx, double cy, double r) {
        o(g, oval(cx - r, cy - r, 2 * r, 2 * r), GOLD);
        stroke(g, oval(cx - r * 0.62, cy - r * 0.62, r * 1.24, r * 1.24), 0.9, new Color(0xA8741A));
    }

    /** Колоннада: n колонн от x0 до x1 между y0 и y1. */
    private static void columns(Graphics2D g, double x0, double x1, double y0, double y1, int n, Color c) {
        for (int i = 0; i < n; i++) {
            double x = n == 1 ? (x0 + x1) / 2 : x0 + (x1 - x0) * i / (n - 1);
            o(g, rect(x - 1.6, y0, 3.2, y1 - y0), c);
        }
    }

    private static void wave(Graphics2D g, double x0, double x1, double y, double amp, Color c, double w) {
        Path2D.Double p = new Path2D.Double();
        p.moveTo(x0, y);
        double step = (x1 - x0) / 6;
        for (int i = 0; i < 6; i++) {
            double xa = x0 + step * i;
            p.quadTo(xa + step / 2, y + (i % 2 == 0 ? -amp : amp), xa + step, y);
        }
        stroke(g, p, w, c);
    }

    private static void gear(Graphics2D g, double cx, double cy, double r, Color c) {
        Path2D.Double p = new Path2D.Double();
        int teeth = 8;
        for (int i = 0; i < teeth * 2; i++) {
            double a0 = Math.PI * i / teeth - Math.PI / (teeth * 4);
            double a1 = Math.PI * i / teeth + Math.PI / (teeth * 4);
            double rr = i % 2 == 0 ? r : r * 0.78;
            if (i == 0) {
                p.moveTo(cx + Math.cos(a0) * rr, cy + Math.sin(a0) * rr);
            } else {
                p.lineTo(cx + Math.cos(a0) * rr, cy + Math.sin(a0) * rr);
            }
            p.lineTo(cx + Math.cos(a1) * rr, cy + Math.sin(a1) * rr);
        }
        p.closePath();
        o(g, p, c);
        o(g, oval(cx - r * 0.34, cy - r * 0.34, r * 0.68, r * 0.68), new Color(0x4C515A));
    }

    private static void bolt(Graphics2D g, double cx, double cy, double s, Color c) {
        o(g, poly(cx + 0.2 * s, cy - s, cx - 0.5 * s, cy + 0.1 * s, cx - 0.05 * s, cy + 0.1 * s,
                cx - 0.25 * s, cy + s, cx + 0.5 * s, cy - 0.2 * s, cx + 0.05 * s, cy - 0.2 * s), c);
    }

    private static void ship(Graphics2D g, double cx, double cy, double s, Color sail) {
        // Корпус и две мачты с парусами.
        o(g, poly(cx - s, cy, cx + s, cy, cx + s * 0.7, cy + s * 0.45, cx - s * 0.7, cy + s * 0.45), BROWN);
        line(g, cx, cy, cx, cy - s * 1.35, 1.4, DARK);
        o(g, poly(cx + 1, cy - s * 1.25, cx + s * 0.85, cy - s * 0.2, cx + 1, cy - s * 0.2), sail);
        o(g, poly(cx - 1, cy - s * 0.95, cx - s * 0.7, cy - s * 0.2, cx - 1, cy - s * 0.2), sail);
    }

    private static void book(Graphics2D g, double x, double y, double w, double h, Color cover) {
        o(g, rect(x, y, w, h), cover);
        line(g, x + 2, y + 1.5, x + 2, y + h - 1.5, 1, CREAM);
        fill(g, rect(x + w - 1.6, y + 1, 1.6, h - 2), CREAM);
    }

    // ---------------------------------------------------------------- символы

    private static void glyph(Graphics2D g, String id) {
        switch (id) {
            case "palace" -> palace(g);
            case "barracks" -> {
                o(g, poly(14, 50, 32, 26, 50, 50), RED);
                o(g, poly(26, 50, 32, 38, 38, 50), DARK);
                line(g, 16, 16, 48, 44, 3, CREAM);
                line(g, 48, 16, 16, 44, 3, CREAM);
                line(g, 14, 20, 20, 14, 2.4, GOLD);
                line(g, 50, 20, 44, 14, 2.4, GOLD);
            }
            case "granary" -> {
                o(g, rect(18, 28, 28, 24), BROWN);
                o(g, poly(14, 28, 32, 12, 50, 28), new Color(0xC9A24B));
                for (int i = 0; i < 3; i++) {
                    line(g, 24 + i * 8, 30, 24 + i * 8, 50, 0.9, new Color(0x5E3A16));
                }
                o(g, arch(28, 38, 8, 14), DARK);
                line(g, 52, 54, 52, 38, 1.2, new Color(0xE2C14B));
                for (int i = 0; i < 3; i++) {
                    o(g, oval(50, 36 + i * 4, 4, 3), new Color(0xE2C14B));
                }
            }
            case "temple" -> temple(g, CREAM);
            case "marketplace" -> {
                o(g, rect(14, 34, 36, 18), BROWN);
                for (int i = 0; i < 6; i++) {
                    o(g, poly(12 + i * 7.2, 20, 19.2 + i * 7.2, 20, 19.2 + i * 7.2, 32, 12 + i * 7.2, 32),
                            i % 2 == 0 ? RED : CREAM);
                }
                o(g, poly(10, 20, 54, 20, 50, 13, 14, 13), RED);
                o(g, oval(18, 38, 8, 7), new Color(0xE9873A));
                o(g, oval(28, 38, 8, 7), new Color(0xD5483A));
                o(g, oval(38, 38, 8, 7), new Color(0xE2C14B));
            }
            case "library" -> {
                book(g, 14, 38, 36, 9, BLUE);
                book(g, 18, 29, 30, 9, RED);
                book(g, 12, 20, 34, 9, GREEN);
                o(g, rect(12, 47, 40, 4), BROWN);
                o(g, poly(46, 20, 50, 22, 52, 46, 48, 44), CREAM);
            }
            case "courthouse" -> scales(g);
            case "walls" -> wall(g, 10, 54, 28);
            case "aqueduct" -> {
                o(g, rect(8, 22, 48, 8), STONE);
                for (int i = 0; i < 3; i++) {
                    o(g, arch(11 + i * 15, 32, 12, 20), STONE);
                    fill(g, arch(14 + i * 15, 36, 6, 16), DARK);
                }
                fill(g, rect(8, 18, 48, 5), WATER);
                wave(g, 8, 56, 20.5, 1.4, CREAM, 1);
                o(g, rect(8, 52, 48, 4), BROWN);
            }
            case "bank" -> {
                o(g, poly(10, 24, 32, 10, 54, 24), CREAM);
                columns(g, 17, 47, 26, 46, 4, CREAM);
                o(g, rect(10, 46, 44, 6), STONE);
                o(g, rect(8, 52, 48, 4), STONE);
                coin(g, 32, 20, 4);
            }
            case "cathedral" -> cathedral(g, false);
            case "university" -> {
                // Академическая шапка над книгой.
                o(g, poly(32, 14, 56, 25, 32, 36, 8, 25), DARK);
                o(g, poly(18, 30, 18, 42, 32, 49, 46, 42, 46, 30, 32, 36), BLUE);
                line(g, 52, 27, 52, 42, 1.5, GOLD);
                o(g, oval(49.5, 41, 5, 6), GOLD);
            }
            case "colosseum" -> {
                o(g, oval(8, 20, 48, 30), STONE);
                for (int i = 0; i < 5; i++) {
                    fill(g, arch(14 + i * 7.6, 31, 4.6, 12), DARK);
                }
                for (int i = 0; i < 6; i++) {
                    fill(g, arch(11 + i * 7.6, 24, 3.6, 5), DARK);
                }
                stroke(g, oval(8, 20, 48, 30), 1.4, DARK);
                fill(g, rect(12, 50, 40, 3), BROWN);
            }
            case "factory" -> factory(g, false);
            case "manufacturing_plant" -> {
                factory(g, true);
            }
            case "recycling_center" -> recycle(g);
            case "coal_plant" -> {
                o(g, rect(14, 34, 26, 18), GREY);
                o(g, rect(40, 18, 8, 34), STONE);
                o(g, rect(14, 28, 8, 6), STONE);
                o(g, oval(46, 8, 10, 8), new Color(0x555861));
                o(g, oval(40, 12, 9, 7), new Color(0x6B6E78));
                o(g, poly(18, 52, 24, 44, 30, 52), BLACK);
                o(g, poly(26, 52, 32, 42, 38, 52), BLACK);
                fill(g, rect(14, 52, 34, 3), BLACK);
            }
            case "hydro_plant" -> {
                o(g, poly(14, 14, 28, 14, 38, 52, 14, 52), STONE);
                fill(g, rect(30, 36, 24, 16), WATER);
                wave(g, 28, 56, 40, 1.8, CREAM, 1.2);
                wave(g, 28, 56, 48, 1.8, CREAM, 1.2);
                bolt(g, 22, 30, 11, GOLD);
            }
            case "nuclear_plant" -> {
                o(g, poly(18, 52, 22, 28, 28, 14, 38, 14, 44, 28, 48, 52), STONE);
                atom(g, 33, 38, 9, GOLD);
                o(g, oval(26, 6, 10, 7), CREAM);
                o(g, oval(34, 4, 9, 6), CREAM);
            }
            case "hospital" -> {
                o(g, rect(12, 20, 40, 32), CREAM);
                o(g, poly(12, 20, 32, 10, 52, 20), CREAM);
                cross(g, 32, 34, 9, RED);
                o(g, rect(26, 44, 12, 8), BLUE);
            }
            case "research_lab" -> flask(g);
            case "mass_transit_system" -> {
                o(g, rect(14, 18, 36, 26), CREAM);
                o(g, rect(18, 22, 12, 9), BLUE);
                o(g, rect(34, 22, 12, 9), BLUE);
                fill(g, rect(14, 35, 36, 3), RED);
                coin(g, 22, 40, 0.01);
                o(g, oval(18, 43, 7, 7), DARK);
                o(g, oval(39, 43, 7, 7), DARK);
                line(g, 8, 54, 56, 54, 2, STONE);
                line(g, 12, 51, 12, 57, 1.2, BROWN);
                line(g, 32, 51, 32, 57, 1.2, BROWN);
                line(g, 52, 51, 52, 57, 1.2, BROWN);
                line(g, 24, 10, 40, 10, 1.4, DARK);
                line(g, 32, 10, 32, 18, 1.4, DARK);
            }
            case "sam_missile_battery" -> missile(g, 32, 31, 28, -0.9, true);
            case "coastal_fortress" -> {
                wall(g, 10, 52, 30);
                o(g, rect(20, 22, 22, 10), STONE);
                line(g, 36, 25, 54, 18, 4.4, DARK);
                line(g, 36, 25, 54, 18, 2.6, GREY);
                wave(g, 4, 60, 56, 1.6, WATER, 2.4);
            }
            case "solar_plant" -> {
                sun(g, 32, 22, 9);
                o(g, poly(10, 54, 18, 34, 54, 34, 58, 54), BLUE);
                line(g, 14, 44, 56, 44, 1, CREAM);
                line(g, 26, 34, 22, 54, 1, CREAM);
                line(g, 38, 34, 38, 54, 1, CREAM);
                line(g, 48, 34, 52, 54, 1, CREAM);
            }
            case "harbor" -> anchor(g, 32, 32, 1.0, CREAM);
            case "offshore_platform" -> {
                o(g, rect(14, 26, 36, 6), STONE);
                line(g, 18, 32, 14, 54, 2.4, GREY);
                line(g, 46, 32, 50, 54, 2.4, GREY);
                line(g, 32, 32, 32, 54, 2.4, GREY);
                o(g, poly(26, 26, 32, 8, 38, 26), GREY);
                line(g, 28, 20, 36, 20, 1, DARK);
                line(g, 27, 15, 37, 15, 1, DARK);
                o(g, oval(40, 18, 8, 8), new Color(0xE9873A));
                wave(g, 4, 60, 52, 1.8, WATER, 3);
                wave(g, 4, 60, 58, 1.8, new Color(0x2E7FA3), 2.4);
            }
            case "airport" -> plane(g, 32, 32, 1.0, CREAM, -0.5);
            case "police_station" -> {
                o(g, poly(32, 8, 52, 16, 52, 34, 32, 54, 12, 34, 12, 16), BLUE);
                stroke(g, poly(32, 8, 52, 16, 52, 34, 32, 54, 12, 34, 12, 16), 1.3, DARK);
                o(g, star(32, 29, 12), GOLD);
            }
            case "wealth" -> {
                coin(g, 22, 44, 9);
                coin(g, 40, 46, 9);
                coin(g, 31, 33, 9);
                coin(g, 44, 28, 7);
                coin(g, 20, 24, 6);
            }
            case "the_pyramids" -> {
                o(g, poly(6, 52, 32, 14, 58, 52), new Color(0xE2C27A));
                o(g, poly(32, 14, 58, 52, 40, 52), new Color(0xB98F45));
                line(g, 19, 33, 45, 33, 0.9, new Color(0x8A6A2E));
                line(g, 13, 43, 51, 43, 0.9, new Color(0x8A6A2E));
                fill(g, oval(10, 5, 8, 8), new Color(0xFFE08A));
            }
            case "the_hanging_gardens" -> {
                o(g, rect(14, 40, 36, 12), STONE);
                o(g, rect(18, 28, 28, 12), STONE);
                o(g, rect(22, 18, 20, 10), STONE);
                for (int i = 0; i < 4; i++) {
                    o(g, oval(12 + i * 9, 34, 9, 7), GREEN);
                }
                for (int i = 0; i < 3; i++) {
                    o(g, oval(18 + i * 9, 23, 8, 7), new Color(0x66BF5A));
                }
                o(g, oval(24, 13, 8, 8), new Color(0x66BF5A));
                o(g, oval(32, 13, 8, 8), GREEN);
                line(g, 16, 41, 14, 52, 1.3, GREEN);
                line(g, 46, 41, 49, 52, 1.3, GREEN);
            }
            case "the_colossus" -> {
                // Статуя, расставившая ноги над водой.
                o(g, poly(22, 54, 26, 30, 32, 30, 30, 54), STONE);
                o(g, poly(42, 54, 38, 30, 32, 30, 34, 54), STONE);
                o(g, rect(26, 18, 12, 14), STONE);
                o(g, oval(27, 8, 10, 10), STONE);
                line(g, 38, 20, 46, 8, 2.4, STONE);
                o(g, oval(42, 3, 8, 8), new Color(0xFFD25A));
                wave(g, 4, 60, 56, 1.6, WATER, 3);
            }
            case "the_great_lighthouse" -> lighthouse(g);
            case "the_great_library" -> {
                columns(g, 16, 48, 28, 50, 4, CREAM);
                o(g, poly(10, 28, 32, 12, 54, 28), CREAM);
                o(g, rect(10, 50, 44, 5), STONE);
                book(g, 25, 31, 14, 10, BLUE);
                stroke(g, arc(22, 4, 20, 14, 0, 180), 1.4, GOLD);
            }
            case "the_oracle" -> {
                // Треножник с пламенем.
                o(g, poly(24, 32, 40, 32, 36, 38, 28, 38), GOLD);
                line(g, 26, 38, 18, 54, 2.4, GOLD);
                line(g, 38, 38, 46, 54, 2.4, GOLD);
                line(g, 32, 38, 32, 54, 2.4, GOLD);
                flame(g, 32, 31, 11);
            }
            case "the_great_wall" -> {
                Path2D.Double p = new Path2D.Double();
                o(g, poly(4, 42, 24, 30, 44, 30, 60, 22, 60, 30, 44, 38, 24, 38, 4, 50), STONE);
                for (int i = 0; i < 5; i++) {
                    fill(g, rect(8 + i * 10.6, 40 - i * 4.4 - 2.4, 4, 3.2), DARK);
                }
                o(g, rect(26, 18, 12, 18), GREY);
                fill(g, rect(26, 14, 3, 5), GREY);
                fill(g, rect(31, 14, 3, 5), GREY);
                fill(g, rect(36, 14, 3, 5), GREY);
                fill(g, arch(30, 26, 5, 10), DARK);
            }
            case "sun_tzu_s_art_of_war" -> {
                o(g, rect(18, 14, 28, 36), CREAM);
                o(g, oval(14, 10, 8, 8), new Color(0xD8C79B));
                o(g, oval(14, 46, 8, 8), new Color(0xD8C79B));
                o(g, oval(42, 10, 8, 8), new Color(0xD8C79B));
                o(g, oval(42, 46, 8, 8), new Color(0xD8C79B));
                for (int i = 0; i < 4; i++) {
                    line(g, 24, 22 + i * 6, 40, 22 + i * 6, 1.1, DARK);
                }
                line(g, 12, 56, 52, 12, 2.6, DARK);
                line(g, 12, 56, 52, 12, 1.2, STONE);
            }
            case "sistine_chapel" -> cathedral(g, true);
            case "magellan_s_voyage" -> {
                ship(g, 32, 36, 16, CREAM);
                wave(g, 4, 60, 52, 2, WATER, 3);
                wave(g, 4, 60, 58, 2, new Color(0x2E7FA3), 2.4);
                o(g, oval(46, 8, 10, 10), new Color(0x3FA0D0));
                stroke(g, arc(46, 8, 10, 10, 90, 180), 1, GREEN);
            }
            case "copernicus_observatory" -> {
                o(g, rect(16, 34, 32, 18), CREAM);
                o(g, dome(32, 34, 16), STONE);
                fill(g, poly(29, 18, 35, 18, 38, 34, 26, 34), DARK);
                o(g, star(50, 14, 5), GOLD);
                o(g, star(14, 18, 3.4), GOLD);
                fill(g, arch(28, 42, 8, 10), DARK);
            }
            case "shakespeare_s_theater" -> {
                mask(g, 22, 30, 14, CREAM, true);
                mask(g, 42, 34, 14, GOLD, false);
            }
            case "leonardo_s_workshop" -> {
                gear(g, 24, 38, 13, GOLD);
                // Крыло летательной машины.
                o(g, poly(32, 36, 38, 14, 60, 8, 54, 22, 46, 24, 50, 32, 42, 32, 40, 40), CREAM);
                line(g, 38, 16, 42, 34, 1, DARK);
                line(g, 46, 12, 48, 28, 1, DARK);
            }
            case "js_bach_s_cathedral" -> {
                for (int i = 0; i < 6; i++) {
                    double h = 14 + (i < 3 ? i : 5 - i) * 7 + 6;
                    o(g, poly(10 + i * 8, 52, 10 + i * 8, 52 - h, 14 + i * 8, 52 - h - 1, 18 + i * 8, 52 - h,
                            18 + i * 8, 52), i % 2 == 0 ? GOLD : new Color(0xF2D067));
                    fill(g, oval(12.5 + i * 8, 52 - h * 0.45, 3, 3.6), DARK);
                }
                o(g, rect(8, 50, 48, 6), BROWN);
            }
            case "newton_s_university" -> {
                // Яблоко и орбита.
                stroke(g, oval(8, 24, 48, 16), 1.2, CREAM);
                o(g, oval(22, 20, 22, 22), RED);
                line(g, 33, 21, 35, 12, 1.6, BROWN);
                o(g, poly(35, 14, 42, 10, 40, 17), GREEN);
                o(g, oval(46, 20, 6, 6), WATER);
                fill(g, rect(14, 48, 36, 3), CREAM);
                fill(g, rect(18, 52, 28, 2), CREAM);
            }
            case "smith_s_trading_company" -> {
                // Обмен: две встречные стрелки над мешком с золотом.
                o(g, poly(12, 14, 12, 10, 14, 10, 14, 7, 22, 12, 14, 17, 14, 14), CREAM);
                o(g, poly(52, 22, 52, 18, 50, 18, 50, 15, 42, 20, 50, 25, 50, 22), CREAM);
                line(g, 14, 12, 40, 12, 2.4, CREAM);
                line(g, 24, 20, 50, 20, 2.4, CREAM);
                Path2D.Double sack = new Path2D.Double();
                sack.moveTo(26, 30);
                sack.curveTo(10, 38, 8, 56, 32, 57);
                sack.curveTo(56, 56, 54, 38, 38, 30);
                sack.closePath();
                o(g, sack, new Color(0xB98B4E));
                o(g, poly(26, 30, 38, 30, 41, 25, 35, 28, 32, 24, 29, 28, 23, 25), new Color(0xB98B4E));
                line(g, 25, 31, 39, 31, 2, BROWN);
                coin(g, 32, 45, 8);
                line(g, 32, 40, 32, 50, 1.4, new Color(0xA8741A));
                line(g, 29, 42, 35, 42, 1.4, new Color(0xA8741A));
                line(g, 29, 48, 35, 48, 1.4, new Color(0xA8741A));
            }
            case "universal_suffrage" -> {
                o(g, rect(14, 34, 36, 20), BROWN);
                fill(g, rect(14, 34, 36, 3), new Color(0x5E3A16));
                fill(g, rect(24, 33.5, 16, 2.2), DARK);
                o(g, poly(24, 14, 40, 14, 40, 32, 24, 32), CREAM);
                line(g, 28, 20, 36, 20, 1.2, GREY);
                line(g, 28, 25, 36, 25, 1.2, GREY);
                line(g, 28, 17, 36, 25, 0.001, DARK);
                o(g, star(46, 20, 6), GOLD);
            }
            case "hoover_dam" -> {
                o(g, poly(6, 22, 58, 22, 58, 30, 50, 52, 14, 52, 6, 30), STONE);
                fill(g, poly(14, 52, 50, 52, 58, 30, 6, 30), new Color(0xA19B8F));
                for (int i = 0; i < 5; i++) {
                    fill(g, rect(14 + i * 8, 34, 4, 14), WATER);
                }
                stroke(g, poly(6, 22, 58, 22, 58, 30, 50, 52, 14, 52, 6, 30), 1.4, DARK);
                bolt(g, 32, 12, 8, GOLD);
            }
            case "theory_of_evolution" -> dna(g);
            case "the_united_nations" -> {
                o(g, oval(14, 12, 36, 36), new Color(0x6CB4E4));
                fill(g, poly(22, 22, 30, 18, 36, 24, 30, 32, 24, 30), GREEN);
                fill(g, poly(34, 32, 42, 30, 40, 40, 34, 40), GREEN);
                stroke(g, oval(14, 12, 36, 36), 1.4, DARK);
                stroke(g, arc(8, 10, 48, 48, 200, 140), 2.6, CREAM);
                stroke(g, arc(8, 10, 48, 48, 200, 140), 0.8, GREEN);
            }
            case "the_manhattan_project" -> {
                // Гриб.
                o(g, oval(14, 12, 36, 22), new Color(0xE9873A));
                o(g, oval(20, 10, 24, 14), new Color(0xF2B04A));
                o(g, poly(26, 32, 38, 32, 36, 52, 28, 52), new Color(0xD66A2E));
                fill(g, rect(14, 52, 36, 3), BLACK);
                atom(g, 32, 30, 0.1, GOLD);
            }
            case "cure_for_cancer" -> {
                heart(g, 32, 34, 22, RED);
                cross(g, 32, 34, 7, CREAM);
            }
            case "longevity" -> {
                heart(g, 32, 28, 18, RED);
                // Знак бесконечности.
                stroke(g, oval(12, 40, 20, 12), 3, CREAM);
                stroke(g, oval(32, 40, 20, 12), 3, CREAM);
            }
            case "seti_program" -> {
                // Тарелка антенны под звёздами.
                o(g, poly(20, 54, 28, 36, 36, 36, 44, 54), GREY);
                Path2D.Double dish = new Path2D.Double();
                dish.moveTo(12, 34);
                dish.quadTo(32, 56, 52, 34);
                dish.closePath();
                o(g, dish, CREAM);
                line(g, 32, 38, 40, 18, 1.6, DARK);
                o(g, oval(38, 15, 5, 5), RED);
                o(g, star(16, 14, 4.4), GOLD);
                o(g, star(50, 12, 3.4), GOLD);
                o(g, star(8, 26, 3), GOLD);
            }
            case "heroic_epic" -> {
                // Лавровый венок с мечом.
                stroke(g, arc(10, 14, 44, 44, 190, 160), 3.4, GREEN);
                stroke(g, arc(10, 14, 44, 44, 190, 160), 0.8, new Color(0xA3E09A));
                for (int i = 0; i < 5; i++) {
                    double a = Math.toRadians(205 + i * 25);
                    o(g, oval(32 + Math.cos(a) * 21 - 3, 36 + Math.sin(a) * 21 - 2, 6, 4), GREEN);
                    double b = Math.toRadians(335 - i * 25);
                    o(g, oval(32 + Math.cos(b) * 21 - 3, 36 + Math.sin(b) * 21 - 2, 6, 4), GREEN);
                }
                line(g, 32, 12, 32, 48, 3.6, DARK);
                line(g, 32, 14, 32, 46, 2, CREAM);
                line(g, 24, 42, 40, 42, 3, GOLD);
                o(g, star(32, 28, 5), GOLD);
            }
            case "iron_works" -> anvil(g);
            case "forbidden_palace" -> pagoda(g);
            case "military_academy" -> {
                o(g, poly(10, 28, 32, 16, 54, 28, 54, 34, 10, 34), DARK);
                o(g, rect(14, 34, 36, 8), new Color(0x3A4A2E));
                o(g, star(32, 25, 6), GOLD);
                o(g, rect(12, 46, 40, 5), GOLD);
                line(g, 12, 48.5, 52, 48.5, 0.8, DARK);
                book(g, 22, 44, 20, 4, RED);
            }
            case "the_pentagon" -> {
                Path2D.Double outer = new Path2D.Double();
                double[] xy = new double[10];
                for (int i = 0; i < 5; i++) {
                    double a = -Math.PI / 2 + i * 2 * Math.PI / 5;
                    xy[2 * i] = 32 + Math.cos(a) * 25;
                    xy[2 * i + 1] = 34 + Math.sin(a) * 25;
                }
                o(g, poly(xy), STONE);
                for (int i = 0; i < 5; i++) {
                    double a = -Math.PI / 2 + i * 2 * Math.PI / 5;
                    xy[2 * i] = 32 + Math.cos(a) * 14;
                    xy[2 * i + 1] = 34 + Math.sin(a) * 14;
                }
                o(g, poly(xy), new Color(0x55704A));
                o(g, star(32, 34, 5), GOLD);
            }
            case "wall_street" -> bull(g);
            case "apollo_program" -> {
                o(g, oval(38, 6, 18, 18), new Color(0xD9D4C7));
                o(g, oval(42, 11, 4, 4), new Color(0xB5AFA0));
                missile(g, 28, 34, 36, -0.5, false);
            }
            case "strategic_missile_defense" -> {
                o(g, arch(10, 18, 44, 36), new Color(0x4F8FD6));
                stroke(g, arch(10, 18, 44, 36), 1.4, DARK);
                fill(g, arch(16, 24, 32, 30), new Color(0x6FB0F0));
                missile(g, 32, 40, 24, -1.5708, false);
            }
            case "intelligence_agency" -> eye(g, 32, 32, 22);
            case "battlefield_medicine" -> {
                o(g, dome(32, 38, 20), new Color(0x5C6B3E));
                o(g, rect(12, 38, 40, 5), new Color(0x3F4B2A));
                o(g, oval(24, 17, 16, 16), CREAM);
                cross(g, 32, 25, 6, RED);
                cross(g, 32, 50, 6, RED);
            }
            case "ss_thrusters" -> {
                o(g, rect(22, 12, 20, 16), GREY);
                o(g, poly(22, 28, 42, 28, 48, 42, 16, 42), STONE);
                o(g, poly(20, 44, 44, 44, 38, 60, 26, 60), new Color(0xF2A63A));
                fill(g, poly(26, 44, 38, 44, 35, 54, 29, 54), new Color(0xFFE79A));
            }
            case "ss_engine" -> {
                gear(g, 32, 28, 14, GREY);
                o(g, rect(22, 40, 20, 8), STONE);
                o(g, poly(24, 48, 40, 48, 36, 58, 28, 58), new Color(0xF2A63A));
                bolt(g, 32, 28, 7, GOLD);
            }
            case "ss_docking_bay" -> {
                o(g, rect(6, 22, 52, 22), GREY);
                o(g, rect(20, 26, 24, 14), DARK);
                o(g, rect(26, 29, 12, 8), new Color(0x3F7FC8));
                line(g, 6, 33, 20, 33, 2, CREAM);
                line(g, 44, 33, 58, 33, 2, CREAM);
                o(g, rect(2, 28, 5, 10), STONE);
                o(g, rect(57, 28, 5, 10), STONE);
            }
            case "ss_cockpit" -> {
                o(g, poly(10, 50, 14, 24, 32, 10, 50, 24, 54, 50), GREY);
                o(g, poly(18, 40, 20, 26, 32, 20, 44, 26, 46, 40), new Color(0x6FD0F0));
                fill(g, poly(22, 30, 28, 24, 30, 30), new Color(0xD8F6FF));
                o(g, rect(22, 44, 20, 6), DARK);
            }
            case "ss_fuel_cells" -> {
                for (int i = 0; i < 3; i++) {
                    o(g, rect(12 + i * 15, 16, 12, 38), i == 1 ? GREEN : new Color(0x7BC96A));
                    o(g, rect(15.5 + i * 15, 12, 5, 4), GREY);
                    bolt(g, 18 + i * 15, 35, 6, GOLD);
                }
            }
            case "ss_life_support_system" -> {
                o(g, oval(10, 10, 44, 44), new Color(0x8FD6F0));
                stroke(g, oval(10, 10, 44, 44), 1.4, DARK);
                o(g, poly(32, 44, 32, 28, 40, 18, 46, 24, 40, 34, 32, 36), GREEN);
                o(g, poly(32, 38, 24, 30, 18, 32, 22, 40, 30, 42), new Color(0x66BF5A));
                line(g, 32, 46, 32, 30, 1.4, new Color(0x2A6A33));
            }
            case "ss_stasis_chamber" -> {
                o(g, rect(14, 14, 36, 36), new Color(0xA8DCF0));
                o(g, rect(14, 50, 36, 5), GREY);
                snowflake(g, 32, 32, 12, CREAM);
            }
            case "ss_storage_supply" -> {
                o(g, rect(10, 28, 22, 22), BROWN);
                o(g, rect(32, 28, 22, 22), new Color(0xA16C37));
                o(g, rect(20, 10, 24, 18), new Color(0xB57E42));
                for (double[] c : new double[][] {{10, 28, 22}, {32, 28, 22}, {20, 10, 24}}) {
                    line(g, c[0], c[1] + 3, c[0] + c[2], c[1] + 3, 1, new Color(0x5E3A16));
                    line(g, c[0] + c[2] / 2, c[1], c[0] + c[2] / 2, c[1] + 6, 1, new Color(0x5E3A16));
                }
            }
            case "ss_planetary_party_lounge" -> {
                // Бокал и конфетти.
                o(g, poly(20, 14, 44, 14, 32, 34), new Color(0xF28AC0));
                line(g, 32, 34, 32, 50, 2, CREAM);
                line(g, 24, 52, 40, 52, 2.4, CREAM);
                o(g, oval(40, 8, 8, 8), RED);
                fill(g, oval(10, 30, 4, 4), GOLD);
                fill(g, oval(50, 36, 4, 4), CREAM);
                fill(g, oval(14, 44, 3, 3), GREEN);
                fill(g, oval(48, 24, 3, 3), GOLD);
                o(g, star(14, 18, 4), GOLD);
            }
            case "ss_exterior_casing" -> {
                o(g, poly(8, 44, 18, 16, 46, 16, 56, 44), GREY);
                o(g, poly(14, 52, 22, 26, 42, 26, 50, 52), STONE);
                for (int i = 0; i < 4; i++) {
                    fill(g, oval(22 + i * 6, 38, 2.4, 2.4), DARK);
                }
                line(g, 32, 16, 32, 26, 1, DARK);
            }
            case "the_internet" -> {
                o(g, oval(12, 12, 40, 40), new Color(0x4A74C9));
                stroke(g, oval(12, 12, 40, 40), 1.4, DARK);
                double[][] n = {{22, 22}, {42, 20}, {32, 34}, {20, 42}, {44, 42}};
                int[][] e = {{0, 1}, {0, 2}, {1, 2}, {2, 3}, {2, 4}, {3, 4}, {1, 4}};
                for (int[] ed : e) {
                    line(g, n[ed[0]][0], n[ed[0]][1], n[ed[1]][0], n[ed[1]][1], 1, CREAM);
                }
                for (double[] p : n) {
                    o(g, oval(p[0] - 3, p[1] - 3, 6, 6), GOLD);
                }
            }
            case "civil_defense" -> {
                o(g, oval(10, 10, 44, 44), new Color(0xE8C436));
                stroke(g, oval(10, 10, 44, 44), 1.6, DARK);
                o(g, poly(32, 18, 46, 42, 18, 42), DARK);
                fill(g, poly(32, 24, 41, 40, 23, 40), new Color(0xE8C436));
                fill(g, rect(30.6, 29, 2.8, 6), DARK);
                fill(g, oval(30.6, 36, 2.8, 2.8), DARK);
            }
            case "stock_exchange" -> {
                o(g, rect(10, 12, 44, 34), new Color(0x1E2A44));
                Path2D.Double chart = new Path2D.Double();
                chart.moveTo(14, 40);
                chart.lineTo(24, 30);
                chart.lineTo(32, 36);
                chart.lineTo(42, 20);
                chart.lineTo(49, 24);
                stroke(g, chart, 2.6, new Color(0x59D66A));
                o(g, poly(42, 16, 52, 16, 52, 26), new Color(0x59D66A));
                o(g, rect(8, 46, 48, 8), STONE);
                columns(g, 14, 50, 46, 54, 3, CREAM);
            }
            case "commercial_dock" -> {
                o(g, rect(6, 44, 52, 7), BROWN);
                o(g, rect(14, 18, 5, 26), RED);
                o(g, rect(14, 18, 30, 5), RED);
                line(g, 42, 23, 42, 34, 1.2, DARK);
                o(g, rect(36, 34, 14, 9), new Color(0xD08A32));
                o(g, rect(22, 36, 10, 8), new Color(0x4F8FD6));
                wave(g, 4, 60, 56, 1.6, WATER, 3);
            }
            case "the_temple_of_artemis" -> {
                o(g, poly(14, 24, 32, 14, 50, 24), CREAM);
                columns(g, 18, 46, 26, 46, 4, CREAM);
                o(g, rect(12, 46, 40, 5), STONE);
                // Полумесяц и стрела.
                Path2D.Double moon = new Path2D.Double();
                moon.append(new Arc2D.Double(24, 3, 14, 14, 60, 240, Arc2D.CHORD), false);
                o(g, moon, new Color(0xF2E5A0));
            }
            case "the_statue_of_zeus" -> {
                o(g, rect(22, 48, 20, 6), STONE);
                o(g, poly(26, 48, 28, 28, 36, 28, 38, 48), CREAM);
                o(g, oval(27.5, 14, 9, 11), CREAM);
                line(g, 26, 14, 26, 26, 4, new Color(0xE6E0D0));
                line(g, 38, 14, 38, 26, 4, new Color(0xE6E0D0));
                o(g, rect(26.4, 24, 11, 6), new Color(0xD9D2BE));
                bolt(g, 49, 22, 10, GOLD);
                line(g, 38, 30, 46, 24, 2.6, CREAM);
            }
            case "the_mausoleum_of_mausollos" -> {
                o(g, rect(14, 40, 36, 12), CREAM);
                columns(g, 18, 46, 24, 40, 5, CREAM);
                o(g, poly(14, 24, 50, 24, 44, 18, 20, 18), STONE);
                o(g, poly(20, 18, 44, 18, 38, 12, 26, 12), STONE);
                o(g, poly(26, 12, 38, 12, 32, 4), GOLD);
                o(g, rect(10, 52, 44, 4), STONE);
            }
            case "knights_templar" -> {
                Shape shield = poly(32, 8, 52, 14, 52, 34, 32, 56, 12, 34, 12, 14);
                o(g, shield, CREAM);
                fill(g, rect(28, 12, 8, 40), RED);
                fill(g, rect(16, 24, 32, 8), RED);
                stroke(g, shield, 1.4, DARK);
            }
            case "secret_police_hq" -> {
                eye(g, 32, 24, 14);
                o(g, rect(18, 36, 28, 18), DARK);
                stroke(g, arc(23, 24, 18, 22, 0, 180), 3, DARK);
                o(g, oval(29, 41, 6, 6), GOLD);
                fill(g, rect(31, 45, 2, 5), GOLD);
            }
            default -> {
                columns(g, 18, 46, 20, 46, 3, CREAM);
                o(g, rect(14, 46, 36, 5), STONE);
                o(g, poly(14, 20, 32, 10, 50, 20), CREAM);
            }
        }
    }

    // ---------------------------------------------------------------- составные

    private static void palace(Graphics2D g) {
        o(g, rect(10, 38, 44, 14), CREAM);
        o(g, rect(14, 28, 36, 10), CREAM);
        o(g, rect(26, 24, 12, 26), STONE);
        o(g, dome(32, 24, 9), GOLD);
        line(g, 32, 6, 32, 15, 1.4, DARK);
        o(g, poly(32, 6, 42, 9, 32, 12), RED);
        o(g, rect(8, 30, 6, 22), STONE);
        o(g, rect(50, 30, 6, 22), STONE);
        o(g, dome(11, 30, 4), GOLD);
        o(g, dome(53, 30, 4), GOLD);
        fill(g, arch(29, 38, 6, 12), DARK);
        for (int i = 0; i < 2; i++) {
            fill(g, rect(17 + i * 24, 41, 3, 5), DARK);
        }
    }

    private static void temple(Graphics2D g, Color c) {
        o(g, poly(10, 24, 32, 10, 54, 24), c);
        o(g, rect(12, 24, 40, 4), c);
        columns(g, 17, 47, 28, 46, 4, c);
        o(g, rect(10, 46, 44, 4), STONE);
        o(g, rect(8, 50, 48, 5), STONE);
        fill(g, oval(29, 16, 6, 4), new Color(0xC9A24B));
    }

    private static void cathedral(Graphics2D g, boolean rose) {
        o(g, rect(16, 30, 32, 24), CREAM);
        o(g, poly(14, 30, 32, 18, 50, 30), STONE);
        o(g, rect(8, 36, 8, 18), STONE);
        o(g, rect(48, 36, 8, 18), STONE);
        o(g, poly(8, 36, 12, 26, 16, 36), RED);
        o(g, poly(48, 36, 52, 26, 56, 36), RED);
        o(g, poly(26, 20, 32, 6, 38, 20), STONE);
        line(g, 32, 2, 32, 9, 1.4, GOLD);
        line(g, 29.5, 4.5, 34.5, 4.5, 1.4, GOLD);
        if (rose) {
            o(g, oval(26, 30, 12, 12), new Color(0xE8C436));
            stroke(g, oval(26, 30, 12, 12), 1, DARK);
            line(g, 32, 30, 32, 42, 0.9, DARK);
            line(g, 26, 36, 38, 36, 0.9, DARK);
            fill(g, arch(28, 44, 8, 10), DARK);
        } else {
            fill(g, arch(28, 40, 8, 14), DARK);
            fill(g, arch(11, 41, 2.6, 6), DARK);
            fill(g, arch(51, 41, 2.6, 6), DARK);
        }
    }

    private static void wall(Graphics2D g, double x0, double x1, double base) {
        double y1 = 54;
        o(g, rect(x0, base + 6, x1 - x0, y1 - base - 6), STONE);
        int n = 5;
        double step = (x1 - x0) / (2 * n - 1);
        for (int i = 0; i < n; i++) {
            o(g, rect(x0 + i * 2 * step, base, step, 7), STONE);
        }
        for (int row = 0; row < 3; row++) {
            line(g, x0, base + 14 + row * 7, x1, base + 14 + row * 7, 0.8, new Color(0x7C766B));
        }
        for (int i = 0; i < 4; i++) {
            line(g, x0 + 6 + i * 10, base + 7, x0 + 6 + i * 10, base + 14, 0.8, new Color(0x7C766B));
        }
    }

    private static void scales(Graphics2D g) {
        line(g, 32, 12, 32, 50, 2.6, GOLD);
        o(g, rect(22, 50, 20, 4), GOLD);
        line(g, 12, 20, 52, 20, 2.6, GOLD);
        o(g, oval(29, 8, 6, 6), GOLD);
        for (int s = 0; s < 2; s++) {
            double x = s == 0 ? 14 : 50;
            line(g, x, 20, x - 7, 36, 0.9, CREAM);
            line(g, x, 20, x + 7, 36, 0.9, CREAM);
            Path2D.Double pan = new Path2D.Double();
            pan.moveTo(x - 9, 36);
            pan.quadTo(x, 46, x + 9, 36);
            pan.closePath();
            o(g, pan, CREAM);
        }
    }

    private static void factory(Graphics2D g, boolean heavy) {
        o(g, rect(10, 30, 44, 22), heavy ? new Color(0x6F747C) : new Color(0xA3A8B0));
        // Пилообразная крыша.
        o(g, poly(10, 30, 10, 20, 24, 30, 24, 20, 38, 30, 38, 20, 54, 30), heavy ? GREY : STONE);
        o(g, rect(42, 8, 7, 22), new Color(0x8E5B2C));
        o(g, oval(40, 2, 10, 7), new Color(0xD8D8D8));
        if (heavy) {
            o(g, rect(14, 6, 6, 14), new Color(0x8E5B2C));
            gear(g, 28, 41, 8, GOLD);
        } else {
            for (int i = 0; i < 3; i++) {
                fill(g, rect(14 + i * 11, 40, 7, 6), new Color(0xF2D067));
            }
        }
        fill(g, rect(10, 52, 44, 3), BLACK);
    }

    private static void recycle(Graphics2D g) {
        for (int i = 0; i < 3; i++) {
            double a = Math.toRadians(-90 + i * 120);
            double cx = 32 + Math.cos(a) * 15;
            double cy = 33 + Math.sin(a) * 15;
            Path2D.Double arrow = new Path2D.Double();
            double b = a + Math.toRadians(90);
            // Дуга-стрелка вокруг центра.
            stroke(g, arc(32 - 15, 33 - 15, 30, 30, -Math.toDegrees(a) - 40 + 0, 80), 5, GREEN);
            double ta = a + Math.toRadians(40);
            double tx = 32 + Math.cos(ta) * 15;
            double ty = 33 + Math.sin(ta) * 15;
            double dx = -Math.sin(ta);
            double dy = Math.cos(ta);
            double nx = Math.cos(ta);
            double ny = Math.sin(ta);
            o(g, poly(tx + dx * 8, ty + dy * 8, tx + nx * 7, ty + ny * 7, tx - nx * 7, ty - ny * 7), GREEN);
        }
        stroke(g, oval(26, 27, 12, 12), 0.01, GREEN);
    }

    private static void atom(Graphics2D g, double cx, double cy, double r, Color c) {
        if (r < 1) {
            return;
        }
        for (int i = 0; i < 3; i++) {
            java.awt.geom.AffineTransform t = g.getTransform();
            g.rotate(Math.toRadians(i * 60), cx, cy);
            stroke(g, oval(cx - r, cy - r * 0.38, 2 * r, r * 0.76), 1.1, c);
            g.setTransform(t);
        }
        fill(g, oval(cx - 2, cy - 2, 4, 4), c);
    }

    private static void cross(Graphics2D g, double cx, double cy, double r, Color c) {
        o(g, poly(cx - r * 0.35, cy - r, cx + r * 0.35, cy - r, cx + r * 0.35, cy - r * 0.35, cx + r, cy - r * 0.35,
                cx + r, cy + r * 0.35, cx + r * 0.35, cy + r * 0.35, cx + r * 0.35, cy + r, cx - r * 0.35, cy + r,
                cx - r * 0.35, cy + r * 0.35, cx - r, cy + r * 0.35, cx - r, cy - r * 0.35, cx - r * 0.35,
                cy - r * 0.35), c);
    }

    private static void flask(Graphics2D g) {
        Path2D.Double f = new Path2D.Double();
        f.moveTo(26, 10);
        f.lineTo(38, 10);
        f.lineTo(38, 26);
        f.lineTo(52, 50);
        f.quadTo(54, 56, 48, 56);
        f.lineTo(16, 56);
        f.quadTo(10, 56, 12, 50);
        f.lineTo(26, 26);
        f.closePath();
        o(g, f, new Color(0xD6EEF8));
        Path2D.Double liquid = new Path2D.Double();
        liquid.moveTo(20, 40);
        liquid.lineTo(44, 40);
        liquid.lineTo(52, 50);
        liquid.quadTo(54, 56, 48, 56);
        liquid.lineTo(16, 56);
        liquid.quadTo(10, 56, 12, 50);
        liquid.closePath();
        fill(g, liquid, new Color(0x6FD06A));
        stroke(g, f, 1.4, DARK);
        o(g, rect(24, 7, 16, 4), STONE);
        fill(g, oval(26, 44, 5, 5), new Color(0xB4F2AE));
        fill(g, oval(36, 36, 4, 4), new Color(0xB4F2AE));
    }

    private static void missile(Graphics2D g, double cx, double cy, double len, double angle, boolean launcher) {
        java.awt.geom.AffineTransform t = g.getTransform();
        if (launcher) {
            o(g, rect(14, 48, 36, 6), GREY);
            o(g, oval(18, 52, 8, 7), DARK);
            o(g, oval(38, 52, 8, 7), DARK);
            o(g, rect(22, 40, 20, 10), new Color(0x5C6B3E));
        }
        g.translate(cx, cy);
        g.rotate(angle);
        double h = len / 2;
        o(g, poly(-h, -4, h - 8, -4, h, 0, h - 8, 4, -h, 4), CREAM);
        o(g, poly(h - 8, -4, h, 0, h - 8, 4), RED);
        o(g, poly(-h, -4, -h - 2, -9, -h + 7, -4), RED);
        o(g, poly(-h, 4, -h - 2, 9, -h + 7, 4), RED);
        if (!launcher) {
            o(g, poly(-h, -2, -h - 9, 0, -h, 2), new Color(0xF2A63A));
        }
        g.setTransform(t);
    }

    private static void sun(Graphics2D g, double cx, double cy, double r) {
        for (int i = 0; i < 8; i++) {
            double a = i * Math.PI / 4;
            line(g, cx + Math.cos(a) * (r + 3), cy + Math.sin(a) * (r + 3), cx + Math.cos(a) * (r + 8),
                    cy + Math.sin(a) * (r + 8), 2, GOLD);
        }
        o(g, oval(cx - r, cy - r, 2 * r, 2 * r), new Color(0xFFD25A));
    }

    private static void anchor(Graphics2D g, double cx, double cy, double s, Color c) {
        stroke(g, oval(cx - 4, 8, 8, 8), 3, DARK);
        stroke(g, oval(cx - 4, 8, 8, 8), 1.6, c);
        line(g, cx, 16, cx, 52, 5, DARK);
        line(g, cx, 16, cx, 52, 3, c);
        line(g, cx - 9, 24, cx + 9, 24, 5, DARK);
        line(g, cx - 9, 24, cx + 9, 24, 3, c);
        Path2D.Double fluke = new Path2D.Double();
        fluke.moveTo(cx - 20, 38);
        fluke.quadTo(cx - 18, 54, cx, 54);
        fluke.quadTo(cx + 18, 54, cx + 20, 38);
        stroke(g, fluke, 5, DARK);
        stroke(g, fluke, 3, c);
        o(g, poly(cx - 24, 38, cx - 16, 36, cx - 20, 44), c);
        o(g, poly(cx + 24, 38, cx + 16, 36, cx + 20, 44), c);
        wave(g, 4, 60, 58, 1.4, WATER, 2.4);
    }

    private static void plane(Graphics2D g, double cx, double cy, double s, Color c, double angle) {
        java.awt.geom.AffineTransform t = g.getTransform();
        g.translate(cx, cy);
        g.rotate(angle);
        g.scale(0.72 * s, 0.72 * s);
        o(g, poly(-26, 0, -18, -3, 8, -3, 22, -22, 28, -22, 22, -3, 28, -3, 31, -9, 34, -9, 31, 0, 34, 9, 31, 9, 28,
                3, 22, 3, 28, 22, 22, 22, 8, 3, -18, 3), c);
        o(g, poly(-26, 0, -20, -2, -20, 2), RED);
        g.setTransform(t);
    }

    private static void flame(Graphics2D g, double cx, double bottom, double h) {
        Path2D.Double f = new Path2D.Double();
        f.moveTo(cx, bottom - h * 2);
        f.curveTo(cx + h * 0.2, bottom - h * 1.3, cx + h * 0.9, bottom - h * 1.1, cx + h * 0.7, bottom - h * 0.4);
        f.curveTo(cx + h * 0.6, bottom, cx - h * 0.6, bottom, cx - h * 0.7, bottom - h * 0.4);
        f.curveTo(cx - h * 0.9, bottom - h * 1.1, cx - h * 0.2, bottom - h * 1.3, cx, bottom - h * 2);
        o(g, f, new Color(0xF2A63A));
        Path2D.Double in = new Path2D.Double();
        in.moveTo(cx, bottom - h * 1.2);
        in.curveTo(cx + h * 0.5, bottom - h * 0.8, cx + h * 0.4, bottom - h * 0.1, cx, bottom - h * 0.1);
        in.curveTo(cx - h * 0.4, bottom - h * 0.1, cx - h * 0.5, bottom - h * 0.8, cx, bottom - h * 1.2);
        fill(g, in, new Color(0xFFE79A));
    }

    private static void lighthouse(Graphics2D g) {
        o(g, poly(24, 54, 28, 22, 36, 22, 40, 54), CREAM);
        o(g, poly(26, 38, 38, 38, 39, 46, 25, 46), RED);
        o(g, poly(27, 22, 37, 22, 37, 12, 27, 12), new Color(0xFFE79A));
        o(g, poly(25, 12, 39, 12, 32, 4), RED);
        fill(g, poly(37, 14, 58, 6, 58, 22, 37, 20), new Color(255, 240, 160, 150));
        fill(g, poly(27, 14, 6, 6, 6, 22, 27, 20), new Color(255, 240, 160, 150));
        o(g, rect(20, 52, 24, 4), STONE);
        wave(g, 4, 60, 58, 1.4, WATER, 2.4);
    }

    private static void mask(Graphics2D g, double cx, double cy, double w, Color c, boolean happy) {
        Path2D.Double m = new Path2D.Double();
        m.moveTo(cx - w * 0.8, cy - w * 0.8);
        m.quadTo(cx, cy - w * 1.1, cx + w * 0.8, cy - w * 0.8);
        m.quadTo(cx + w * 0.9, cy + w * 0.5, cx, cy + w * 1.1);
        m.quadTo(cx - w * 0.9, cy + w * 0.5, cx - w * 0.8, cy - w * 0.8);
        o(g, m, c);
        fill(g, new Ellipse2D.Double(cx - w * 0.5, cy - w * 0.35, w * 0.35, w * 0.22), DARK);
        fill(g, new Ellipse2D.Double(cx + w * 0.15, cy - w * 0.35, w * 0.35, w * 0.22), DARK);
        if (happy) {
            stroke(g, arc(cx - w * 0.45, cy - w * 0.1, w * 0.9, w * 0.7, 200, 140), 1.6, DARK);
        } else {
            stroke(g, arc(cx - w * 0.45, cy + w * 0.35, w * 0.9, w * 0.6, 20, 140), 1.6, DARK);
        }
    }

    private static void dna(Graphics2D g) {
        Path2D.Double a = new Path2D.Double();
        Path2D.Double b = new Path2D.Double();
        for (int i = 0; i <= 40; i++) {
            double y = 8 + i * 1.2;
            double x1 = 32 + Math.sin(i * 0.3) * 14;
            double x2 = 32 - Math.sin(i * 0.3) * 14;
            if (i == 0) {
                a.moveTo(x1, y);
                b.moveTo(x2, y);
            } else {
                a.lineTo(x1, y);
                b.lineTo(x2, y);
            }
        }
        for (int i = 2; i <= 40; i += 5) {
            double y = 8 + i * 1.2;
            double dx = Math.sin(i * 0.3) * 14;
            line(g, 32 - dx, y, 32 + dx, y, 1.6, GOLD);
        }
        stroke(g, a, 3.6, DARK);
        stroke(g, b, 3.6, DARK);
        stroke(g, a, 2.2, new Color(0x6FD0F0));
        stroke(g, b, 2.2, new Color(0xF28AC0));
    }

    private static void anvil(Graphics2D g) {
        o(g, poly(8, 24, 52, 24, 58, 20, 58, 30, 48, 32, 42, 38, 42, 44, 50, 52, 14, 52, 22, 44, 22, 38, 18, 32, 8,
                30), new Color(0x575C66));
        fill(g, poly(10, 25, 52, 25, 52, 28, 10, 28), new Color(0x8A909B));
        o(g, rect(12, 52, 40, 4), BROWN);
        for (int i = 0; i < 4; i++) {
            fill(g, oval(26 + i * 6 - (i % 2) * 2, 6 + (i % 2) * 6, 3, 3), new Color(0xF2A63A));
        }
        line(g, 30, 14, 36, 22, 1.6, new Color(0xF2A63A));
        line(g, 40, 12, 40, 22, 1.6, new Color(0xF2A63A));
        line(g, 20, 14, 24, 22, 1.6, new Color(0xF2A63A));
    }

    private static void pagoda(Graphics2D g) {
        for (int i = 0; i < 3; i++) {
            double y = 38 - i * 13;
            double w = 22 - i * 4;
            o(g, rect(32 - w / 2 + 2, y, w - 4, 11), i % 2 == 0 ? new Color(0xA33A2B) : new Color(0xB8493A));
            o(g, poly(32 - w / 2 - 6, y + 1, 32 + w / 2 + 6, y + 1, 32 + w / 2 + 2, y - 5, 32 - w / 2 - 2, y - 5),
                    new Color(0x3F6B4A));
            fill(g, rect(30, y + 4, 4, 7), DARK);
        }
        line(g, 32, 4, 32, 12, 1.4, GOLD);
        o(g, rect(14, 52, 36, 4), STONE);
        o(g, rect(26, 50, 12, 3), STONE);
    }

    private static void bull(Graphics2D g) {
        Color body = new Color(0x3A2A22);
        o(g, new Ellipse2D.Double(14, 24, 32, 20), body);
        o(g, poly(14, 28, 10, 34, 16, 44, 22, 36), body);
        o(g, new Ellipse2D.Double(10, 20, 18, 16), body);
        // Рога.
        Path2D.Double h1 = new Path2D.Double();
        h1.moveTo(12, 24);
        h1.quadTo(6, 18, 8, 10);
        stroke(g, h1, 3, DARK);
        stroke(g, h1, 1.6, CREAM);
        Path2D.Double h2 = new Path2D.Double();
        h2.moveTo(24, 22);
        h2.quadTo(30, 16, 26, 8);
        stroke(g, h2, 3, DARK);
        stroke(g, h2, 1.6, CREAM);
        fill(g, oval(13, 25, 3, 3), new Color(0xFFD25A));
        o(g, rect(18, 42, 5, 12), body);
        o(g, rect(38, 42, 5, 12), body);
        o(g, rect(28, 42, 4, 11), body);
        line(g, 46, 28, 54, 34, 1.8, body);
        line(g, 46, 30, 52, 44, 0.01, body);
        coin(g, 46, 14, 7);
        fill(g, rect(45.2, 9, 1.8, 10), new Color(0xA8741A));
        // Стрелка роста.
        o(g, poly(44, 52, 52, 44, 52, 48, 58, 48, 58, 56, 52, 56, 52, 60), new Color(0x59D66A));
    }

    private static void heart(Graphics2D g, double cx, double cy, double w, Color c) {
        Path2D.Double p = new Path2D.Double();
        p.moveTo(cx, cy + w * 0.5);
        p.curveTo(cx - w * 0.9, cy - w * 0.1, cx - w * 0.5, cy - w * 0.7, cx, cy - w * 0.25);
        p.curveTo(cx + w * 0.5, cy - w * 0.7, cx + w * 0.9, cy - w * 0.1, cx, cy + w * 0.5);
        o(g, p, c);
    }

    private static void eye(Graphics2D g, double cx, double cy, double w) {
        Path2D.Double lid = new Path2D.Double();
        lid.moveTo(cx - w, cy);
        lid.quadTo(cx, cy - w * 0.95, cx + w, cy);
        lid.quadTo(cx, cy + w * 0.95, cx - w, cy);
        o(g, lid, CREAM);
        o(g, oval(cx - w * 0.42, cy - w * 0.42, w * 0.84, w * 0.84), new Color(0x3F7FC8));
        fill(g, oval(cx - w * 0.2, cy - w * 0.2, w * 0.4, w * 0.4), DARK);
        fill(g, oval(cx + w * 0.05, cy - w * 0.28, w * 0.16, w * 0.16), CREAM);
    }

    private static void snowflake(Graphics2D g, double cx, double cy, double r, Color c) {
        for (int i = 0; i < 3; i++) {
            double a = i * Math.PI / 3;
            line(g, cx - Math.cos(a) * r, cy - Math.sin(a) * r, cx + Math.cos(a) * r, cy + Math.sin(a) * r, 3.2,
                    DARK);
        }
        for (int i = 0; i < 3; i++) {
            double a = i * Math.PI / 3;
            line(g, cx - Math.cos(a) * r, cy - Math.sin(a) * r, cx + Math.cos(a) * r, cy + Math.sin(a) * r, 1.8, c);
        }
    }

    // ---------------------------------------------------------------- состав

    /** Великие чудеса (Kind.WONDER в {@code conquests.biq}): золотая кайма и звезда. */
    private static final String[] GREAT_WONDERS = {
            "the_pyramids", "the_hanging_gardens", "the_colossus", "the_great_lighthouse", "the_great_library",
            "the_oracle", "the_great_wall", "sun_tzu_s_art_of_war", "sistine_chapel", "magellan_s_voyage",
            "copernicus_observatory", "shakespeare_s_theater", "leonardo_s_workshop", "js_bach_s_cathedral",
            "newton_s_university", "smith_s_trading_company", "universal_suffrage", "hoover_dam",
            "theory_of_evolution", "the_united_nations", "the_manhattan_project", "cure_for_cancer", "longevity",
            "seti_program", "the_internet", "the_temple_of_artemis", "the_statue_of_zeus",
            "the_mausoleum_of_mausollos", "knights_templar"
    };

    /** Малые чудеса (Kind.SMALL_WONDER): серебряная кайма и ромбик. */
    private static final String[] SMALL_WONDERS = {
            "heroic_epic", "iron_works", "forbidden_palace", "military_academy", "the_pentagon", "wall_street",
            "apollo_program", "strategic_missile_defense", "intelligence_agency", "battlefield_medicine",
            "secret_police_hq"
    };

    /** Все id, для которых есть рисунок, в порядке {@code conquests.biq}. */
    public static final String[] IDS = {
            "palace", "barracks", "granary", "temple", "marketplace", "library", "courthouse", "walls", "aqueduct",
            "bank", "cathedral", "university", "colosseum", "factory", "manufacturing_plant", "recycling_center",
            "coal_plant", "hydro_plant", "nuclear_plant", "hospital", "research_lab", "mass_transit_system",
            "sam_missile_battery", "coastal_fortress", "solar_plant", "harbor", "offshore_platform", "airport",
            "police_station", "wealth", "the_pyramids", "the_hanging_gardens", "the_colossus",
            "the_great_lighthouse", "the_great_library", "the_oracle", "the_great_wall", "sun_tzu_s_art_of_war",
            "sistine_chapel", "magellan_s_voyage", "copernicus_observatory", "shakespeare_s_theater",
            "leonardo_s_workshop", "js_bach_s_cathedral", "newton_s_university", "smith_s_trading_company",
            "universal_suffrage", "hoover_dam", "theory_of_evolution", "the_united_nations",
            "the_manhattan_project", "cure_for_cancer", "longevity", "seti_program", "heroic_epic", "iron_works",
            "forbidden_palace", "military_academy", "the_pentagon", "wall_street", "apollo_program",
            "strategic_missile_defense", "intelligence_agency", "battlefield_medicine", "ss_thrusters", "ss_engine",
            "ss_docking_bay", "ss_cockpit", "ss_fuel_cells", "ss_life_support_system", "ss_stasis_chamber",
            "ss_storage_supply", "ss_planetary_party_lounge", "ss_exterior_casing", "the_internet", "civil_defense",
            "stock_exchange", "commercial_dock", "the_temple_of_artemis", "the_statue_of_zeus",
            "the_mausoleum_of_mausollos", "knights_templar", "secret_police_hq"
    };
}

package dev.game4x.assets.proc;

import dev.game4x.assets.RgbaImage;

import java.awt.Color;
import java.util.ArrayList;
import java.util.List;

/**
 * Города для собственной графики: изометрические спрайты по стилю (культуре), эпохе и размеру. Структура одна на всех
 * культур, у каждой свой скин ({@link CitySkin}): планировка здесь расставляет модули зданий — типовые дома
 * ({@link HouseKit}), фирменные здания, центральную постройку ({@link LandmarkKit}), небоскрёбы-визитки ({@link TowerKit})
 * и заводы с трубами ({@link IndustryKit}); рисуют они через примитивы {@link CityBrush}. Детерминированно: семя берётся
 * из тройки (стиль, эпоха, размер). Листы-превью — {@code docs/city-previews/}, пересобирает их {@code CityPreview}.
 *
 * <p>Застройка — не решётка одинаковых домиков: каждый ряд клеток делится на участки разной ширины (узкие, широкие, длинные
 * дома), соседние дома разных типов и оттенков, между ними бывают дворы и скверы с деревьями. Малый город — несколько
 * кварталов вокруг центра; город шире и застраивает ещё и центральную улицу; мегаполис выходит за границы своей клетки на
 * одну клетку мира. Стен у городов нет.
 */
final class CityArt extends IndustryKit {

    private CityArt(int style, int era, int level) {
        super(style, era, level);
    }

    /** Город стиля {@code style} (0..5), эпохи {@code era} (0..3) и размера {@code level} (0..2: малый, город, мегаполис). */
    static RgbaImage build(int style, int era, int level) {
        CityArt art = new CityArt(style, era, level);
        art.city();
        art.g.dispose();
        return ProcArt.rgba(art.image);
    }

    /**
     * Что рисуется: {@code key} — запасной порядок «дальше — ближе», прямоугольник ({@code x0..x1}, {@code y0..y1}) —
     * занятое место на земле, {@code top} — до какой высоты (px) оно поднимается.
     */
    private record Item(double key, double x0, double y0, double x1, double y1, double top, Runnable draw) {
    }

    /** Участок под здание; {@code type} — тип дома, если на участке стоит обычный дом. */
    private record Lot(double x, double y, double w, double d, double h, boolean front, CitySkin.House type) {
    }

    /** Занятый отрезок ряда: чтобы дом в следующем ряду не повторял тип дома напротив. */
    private record Span(double x0, double x1, CitySkin.House type) {
    }

    // ---- параметры текущего города
    private double c;
    private double rad;
    private double ls;
    private double lx;
    private double hmul;
    private double baseH;
    private int lo;
    private int hi;
    private boolean[][] extra;
    private final List<Item> items = new ArrayList<>();
    private final List<Lot> lots = new ArrayList<>();
    private List<Span> prevRow = new ArrayList<>();
    private List<Span> row = new ArrayList<>();
    private CitySkin.House lastType;

    private <T> T pick(T[] types) {
        return types[r.nextInt(types.length)];
    }

    /** Клетка мира (центр смещён от центра города на dx, dy) входит в город; у мегаполиса — скруглённый квадрат шире тайла. */
    private boolean inside(double dx, double dy) {
        double dist = Math.hypot(dx, dy);
        return level == 2 ? Math.max(Math.abs(dx), Math.abs(dy)) <= 4.5 && dist <= rad : dist <= rad;
    }

    /** Клетка занята центральной постройкой (или площадкой у стеллы) и под дом не годится. */
    private boolean occupied(double gx, double gy) {
        if (Math.abs(gx - c) < ls / 2 + .55 && Math.abs(gy - c) < ls / 2 + .55) {
            return true;
        }
        return style == EURO && era == 0 && Math.hypot(gx - (lx + ls * .55), gy - (lx + ls * .78)) < 1.25;
    }

    /** Клетка (i, j) годится под застройку: внутри города, не центральная улица (если её не застраивают) и не занята центром. */
    private boolean usable(int i, int j) {
        double gx = i + .5;
        double gy = j + .5;
        double dx = gx - c;
        return inside(dx, gy - c) && !(Math.abs(dx) < .75 && !extra[i - lo][j - lo]) && !occupied(gx, gy);
    }

    private void city() {
        Color paving = era == 3 ? rgb(142, 144, 150) : p.paving;
        c = N / 2;
        rad = level == 0 ? 2.4 : level == 1 ? 3.6 : 4.9;
        double fp = level == 2 ? 4.35 : rad + .3;
        // Мощёная площадка (у мегаполиса восьмиугольная, шире тайла) и две улицы.
        if (level == 2) {
            double cut = 1.6;
            poly(shade(paving, .96), .85,
                    c - fp + cut, c - fp, 0, c + fp - cut, c - fp, 0, c + fp, c - fp + cut, 0, c + fp, c + fp - cut, 0,
                    c + fp - cut, c + fp, 0, c - fp + cut, c + fp, 0, c - fp, c + fp - cut, 0, c - fp, c - fp + cut, 0);
        } else {
            poly(shade(paving, .96), .85, c - fp, c - fp, 0, c + fp, c - fp, 0, c + fp, c + fp, 0, c - fp, c + fp, 0);
        }
        poly(shade(paving, 1.1), 1.0, c - .18, c - fp, 0, c + .18, c - fp, 0, c + .18, c + fp, 0, c - .18, c + fp, 0);
        poly(shade(paving, 1.1), 1.0, c - fp, c - .18, 0, c + fp, c - .18, 0, c + fp, c + .18, 0, c - fp, c + .18, 0);

        ls = level == 0 ? 1.6 : 1.8;
        lx = c - ls / 2 - (level > 0 ? .1 : 0);
        CitySkin.Centre centre = skin.centre(era, level);
        items.add(new Item(lx + ls + lx + ls, lx - .35, lx - .35, lx + ls * 1.25 + .3, lx + ls * 1.25 + .3, 140, () -> drawCentre(centre, lx, lx, ls)));

        hmul = level == 0 ? 1.05 : level == 1 ? 1.2 : 1.4;
        baseH = new double[] {11, 19, 26, 24}[era];
        lo = level == 2 ? -1 : 0;
        hi = level == 2 ? 8 : 7;
        int span = hi - lo + 1;

        // Улица посередине обычно пуста; города побольше (и американские поздних эпох) застраивают её частично.
        extra = new boolean[span][span];
        int wanted = Math.max(level == 0 ? 0 : level == 1 ? 3 : 5, style == MESO && era >= 2 ? level + 2 : 0);
        List<int[]> spots = new ArrayList<>();
        for (int i = lo; i <= hi; i++) {
            for (int j = lo; j <= hi; j++) {
                double gx = i + .5;
                double gy = j + .5;
                if (Math.abs(gx - c) < .75 && inside(gx - c, gy - c) && !occupied(gx, gy)) {
                    spots.add(new int[] {i, j});
                }
            }
        }
        for (int n = Math.min(spots.size(), wanted); n > 0; n--) {
            int[] spot = spots.remove(r.nextInt(spots.size()));
            extra[spot[0] - lo][spot[1] - lo] = true;
        }

        // Ряды клеток делятся на участки разной ширины: не решётка одинаковых домиков.
        for (int j = lo; j <= hi; j++) {
            row = new ArrayList<>();
            int i = lo;
            while (i <= hi) {
                if (!usable(i, j)) {
                    i++;
                    continue;
                }
                int start = i;
                while (i <= hi && usable(i, j)) {
                    i++;
                }
                fillRun(start, i, j);
            }
            prevRow = row;
        }

        // Часть участков — фирменные здания культуры, а с индустриальной эпохи ещё и заводы с дымящими трубами.
        boolean[] iconic = new boolean[lots.size()];
        boolean[] plant = new boolean[lots.size()];
        int open = 0;
        for (Lot lot : lots) {
            open += eligible(lot) ? 1 : 0;
        }
        int icons = Math.min(open, level == 0 ? 2 : level == 1 ? 5 : 8);
        mark(iconic, null, icons);
        if (skin.industry(era).length > 0) {
            mark(plant, iconic, Math.min(open - icons, level == 0 ? 1 : level == 1 ? 3 : 5));
        }
        for (int i = 0; i < lots.size(); i++) {
            Lot lot = lots.get(i);
            Runnable draw;
            if (iconic[i]) {
                CitySkin.Icon icon = pick(skin.icons(era));
                double w = Math.min(lot.w, 1.1);
                double x = lot.x + (lot.w - w) / 2;
                draw = () -> drawIcon(icon, x, lot.y, w, lot.d);
            } else if (plant[i]) {
                CitySkin.Industry works = pick(skin.industry(era));
                double w = Math.min(lot.w, 1.1);
                double x = lot.x + (lot.w - w) / 2;
                draw = () -> drawIndustry(works, x, lot.y, w, lot.d);
            } else {
                draw = () -> drawHouse(lot.type, lot.x, lot.y, lot.w, lot.d, lot.h);
            }
            items.add(new Item(lot.x + lot.w + lot.y + lot.d, lot.x, lot.y, lot.x + lot.w, lot.y + lot.d, 40 + lot.h * 1.4, draw));
        }

        // Деревья вокруг: только там, куда город не дотянулся (у мегаполиса места нет).
        double treeRad = level == 2 ? 5.0 : rad;
        for (int n = era < 2 ? 14 : 8; n > 0; n--) {
            double gx = .3 + (N - .6) * r.nextDouble();
            double gy = .3 + (N - .6) * r.nextDouble();
            if (Math.max(Math.abs(gx - c), Math.abs(gy - c)) < treeRad + .95) {
                continue;
            }
            items.add(new Item(gx + gy + .01, gx - .12, gy - .12, gx + .12, gy + .12, 32, () -> tree(gx, gy)));
        }
        for (Item item : drawOrder(items)) {
            item.draw.run();
        }
        for (Runnable smoke : smokes) {
            smoke.run();
        }
        smokes.clear();
    }

    /**
     * Порядок рисования «от дальнего к ближнему». Зритель смотрит со стороны больших x и y, поэтому здание, целиком лежащее
     * левее другого по x или выше по y, стоит позади него и рисуется раньше. Одним числом (сумма x и y) это не решить для
     * участков разной ширины: длинный дом получал неверный порядок с соседями. Пары, у которых нет однозначного порядка
     * (участки пересекаются или каждый впереди другого по своей оси), либо не пересекаются на экране, порядка не требуют;
     * остальное решает топологическая сортировка, при равенстве — запасной ключ.
     */
    private static List<Item> drawOrder(List<Item> items) {
        int n = items.size();
        boolean[][] before = new boolean[n][n];
        int[] incoming = new int[n];
        for (int a = 0; a < n; a++) {
            for (int b = a + 1; b < n; b++) {
                Item ia = items.get(a);
                Item ib = items.get(b);
                if (!overlapOnScreen(ia, ib)) {
                    continue;
                }
                double e = 1e-6;
                boolean aFirst = ia.x1 <= ib.x0 + e || ia.y1 <= ib.y0 + e;
                boolean bFirst = ib.x1 <= ia.x0 + e || ib.y1 <= ia.y0 + e;
                if (aFirst && !bFirst) {
                    before[a][b] = true;
                    incoming[b]++;
                } else if (bFirst && !aFirst) {
                    before[b][a] = true;
                    incoming[a]++;
                }
            }
        }
        List<Item> ordered = new ArrayList<>(n);
        boolean[] done = new boolean[n];
        for (int step = 0; step < n; step++) {
            int best = -1;
            for (int i = 0; i < n; i++) {                    // из свободных берём самый дальний по запасному ключу
                if (!done[i] && incoming[i] == 0 && (best < 0 || items.get(i).key < items.get(best).key)) {
                    best = i;
                }
            }
            if (best < 0) {                                  // цикл: берём самый дальний из оставшихся
                for (int i = 0; i < n; i++) {
                    if (!done[i] && (best < 0 || items.get(i).key < items.get(best).key)) {
                        best = i;
                    }
                }
            }
            done[best] = true;
            ordered.add(items.get(best));
            for (int i = 0; i < n; i++) {
                if (before[best][i]) {
                    before[best][i] = false;
                    incoming[i]--;
                }
            }
        }
        return ordered;
    }

    /** Закрывают ли два предмета друг друга на экране: по горизонтали и по вертикали (с запасом на высоту). */
    private static boolean overlapOnScreen(Item a, Item b) {
        double ax0 = (a.x0 - a.y1) * U;
        double ax1 = (a.x1 - a.y0) * U;
        double bx0 = (b.x0 - b.y1) * U;
        double bx1 = (b.x1 - b.y0) * U;
        if (ax1 <= bx0 || bx1 <= ax0) {
            return false;
        }
        double ay0 = (a.x0 + a.y0) * U / 2 - a.top;
        double ay1 = (a.x1 + a.y1) * U / 2;
        double by0 = (b.x0 + b.y0) * U / 2 - b.top;
        double by1 = (b.x1 + b.y1) * U / 2;
        return ay1 > by0 && by1 > ay0;
    }

    /** Участок годится под фирменное здание или завод: не перед памятником, не слишком узкий и не слишком длинный. */
    private static boolean eligible(Lot lot) {
        return !lot.front && lot.w >= .8 && lot.w <= 1.4;
    }

    /** Отмечает {@code want} случайных подходящих участков; {@code taken} — уже занятые другой отметкой. */
    private void mark(boolean[] flags, boolean[] taken, int want) {
        for (int n = 0; n < want; ) {
            int index = r.nextInt(lots.size());
            if (!flags[index] && (taken == null || !taken[index]) && eligible(lots.get(index))) {
                flags[index] = true;
                n++;
            }
        }
    }

    /** Ширина следующего участка в ряду: узкие, средние и (с первой эпохи) длинные дома вперемешку. */
    private double width(double room) {
        double[] options = era == 0 ? new double[] {.66, .8, .95, 1.15} : new double[] {.66, .8, .95, 1.15, 1.6, 2.1};
        double[] fit = new double[options.length];
        int n = 0;
        for (double option : options) {
            if (option <= room) {
                fit[n++] = option;
            }
        }
        return n == 0 ? 0 : fit[r.nextInt(n)];
    }

    /** Тип дома, не совпадающий с соседом слева и с домами напротив в предыдущем ряду (если у скина есть выбор). */
    private CitySkin.House houseType(double x0, double x1) {
        CitySkin.House[] options = skin.houses(era);
        CitySkin.House chosen = pick(options);
        for (int tries = 0; tries < 6; tries++) {
            CitySkin.House candidate = pick(options);
            boolean clash = candidate == lastType;
            for (Span other : prevRow) {
                if (other.type == candidate && other.x1 > x0 + .3 && other.x0 < x1 - .3) {
                    clash = true;
                }
            }
            chosen = candidate;
            if (!clash) {
                break;
            }
        }
        return chosen;
    }

    /** Заполняет участок ряда {@code j} между клетками {@code start} и {@code end} (не включая) домами разной ширины и дворами. */
    private void fillRun(int start, int end, int j) {
        double pos = start + .05 + .1 * r.nextDouble();
        double stop = end - .05;
        double yardChance = level == 0 ? .08 : level == 1 ? .16 : .2;
        boolean lastYard = true;
        lastType = null;
        while (stop - pos >= .66) {
            double w = width(stop - pos);
            if (w <= 0) {
                break;
            }
            double dx = pos + w / 2 - c;
            double dy = j + .5 - c;
            boolean front = Math.abs(dx - dy) < 2.4 && dx + dy > .4;
            double t = Math.hypot(dx, dy) / rad;
            if (!lastYard && r.nextDouble() < yardChance) {       // двор или сквер: деревья вместо дома
                yard(pos, j, w);
                lastYard = true;
                pos += w + .1 + .15 * r.nextDouble();
                continue;
            }
            lastYard = false;
            boolean large = !front && era >= 2 && t < .6 && w >= .9 && r.nextDouble() < .45;
            double d = (large ? .9 : .66) + (large ? .1 : .3) * r.nextDouble();
            double h0 = baseH * hmul * (1.0 + Math.max(0, 1 - t) * (era >= 2 ? .55 : .25));
            double h = h0 * (large ? 1.25 : 1.0) * (.75 + .5 * r.nextDouble());
            double y = j + (1 - d) / 2 + (r.nextDouble() - .5) * .12;
            CitySkin.House type = houseType(pos, pos + w);
            lots.add(new Lot(pos, y, w, d, front ? Math.min(h, 9) : h, front, type));
            row.add(new Span(pos, pos + w, type));
            lastType = type;
            pos += w + .08 + .22 * r.nextDouble();
        }
    }

    /** Двор: свободное место с одним-тремя деревьями. */
    private void yard(double x0, int j, double w) {
        int trees = 1 + (w >= 1.1 ? 1 : 0) + (r.nextDouble() < .3 ? 1 : 0);
        for (int n = 0; n < trees; n++) {
            double tx = x0 + .2 + (w - .4) * r.nextDouble();
            double ty = j + .25 + .5 * r.nextDouble();
            items.add(new Item(tx + ty + .01, tx - .12, ty - .12, tx + .12, ty + .12, 32, () -> tree(tx, ty)));
        }
    }
}

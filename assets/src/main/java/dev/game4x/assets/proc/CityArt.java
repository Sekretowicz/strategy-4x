package dev.game4x.assets.proc;

import dev.game4x.assets.RgbaImage;

import java.awt.Color;
import java.util.ArrayList;
import java.util.List;

/**
 * Города для собственной графики: изометрические спрайты по стилю (культуре), эпохе и размеру. Структура одна на всех
 * культур, у каждой свой скин ({@link CitySkin}): планировка здесь расставляет модули зданий — типовые дома трёх размеров
 * ({@link HouseKit}), фирменные здания, центральную постройку ({@link LandmarkKit}), небоскрёбы-визитки ({@link TowerKit})
 * и заводы с трубами ({@link IndustryKit}); рисуют они через примитивы {@link CityBrush}. Детерминированно: семя берётся
 * из тройки (стиль, эпоха, размер). Листы-превью — {@code docs/city-previews/}, пересобирает их {@code CityPreview}.
 *
 * <p>Малый город — несколько кварталов вокруг центра; город — больше, клетки дробятся на малые домики и застройка идёт и
 * вдоль центральной улицы; мегаполис ещё и выходит за границы своей клетки на одну клетку мира. Стен у городов нет.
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

    private record Item(double key, Runnable draw) {
    }

    /** Участок под здание; {@code solo} — целая не малая клетка: годится под фирменное здание и завод. */
    private record Lot(double x, double y, double w, double d, double h, boolean front, boolean solo) {
    }

    private <T> T pick(T[] types) {
        return types[r.nextInt(types.length)];
    }

    /** Клетка мира (центр смещён от центра города на dx, dy) входит в город; у мегаполиса — скруглённый квадрат шире тайла. */
    private boolean inside(double dx, double dy, double rad) {
        double dist = Math.hypot(dx, dy);
        return level == 2 ? Math.max(Math.abs(dx), Math.abs(dy)) <= 4.5 && dist <= rad : dist <= rad;
    }

    private void city() {
        Color paving = era == 3 ? rgb(142, 144, 150) : p.paving;
        double c = N / 2;
        double rad = level == 0 ? 2.4 : level == 1 ? 3.3 : 4.9;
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

        List<Item> items = new ArrayList<>();
        double ls = level == 0 ? 1.6 : 1.8;
        double lx = c - ls / 2 - (level > 0 ? .1 : 0);
        CitySkin.Centre centre = skin.centre(era, level);
        items.add(new Item(lx + ls + lx + ls, () -> drawCentre(centre, lx, lx, ls)));

        double hmul = level == 0 ? 1.05 : level == 1 ? 1.2 : 1.4;
        double baseH = new double[] {11, 19, 26, 24}[era];
        int lo = level == 2 ? -1 : 0;
        int hi = level == 2 ? 8 : 7;
        int span = hi - lo + 1;

        // Улица посередине обычно пуста; города побольше (и американские поздних эпох) застраивают её частично.
        boolean[][] extra = new boolean[span][span];
        int wanted = Math.max(level == 0 ? 0 : level == 1 ? 3 : 5, style == MESO && era >= 2 ? level + 2 : 0);
        List<int[]> spots = new ArrayList<>();
        for (int i = lo; i <= hi; i++) {
            for (int j = lo; j <= hi; j++) {
                double gx = i + .5;
                double gy = j + .5;
                if (Math.abs(gx - c) < .75 && inside(gx - c, gy - c, rad) && !occupied(gx, gy, c, ls, lx)) {
                    spots.add(new int[] {i, j});
                }
            }
        }
        for (int n = Math.min(spots.size(), wanted); n > 0; n--) {
            int[] spot = spots.remove(r.nextInt(spots.size()));
            extra[spot[0] - lo][spot[1] - lo] = true;
        }

        List<Lot> lots = new ArrayList<>();
        for (int i = lo; i <= hi; i++) {
            for (int j = lo; j <= hi; j++) {
                double gx = i + .5;
                double gy = j + .5;
                double dx = gx - c;
                double dy = gy - c;
                if (!inside(dx, dy, rad) || Math.abs(dx) < .75 && !extra[i - lo][j - lo] || occupied(gx, gy, c, ls, lx)) {
                    continue;
                }
                // Дома прямо перед центральной постройкой (на экране под ней) низкие, чтобы не закрывать её.
                boolean front = Math.abs(dx - dy) < 2.4 && dx + dy > .4;
                double t = Math.hypot(dx, dy) / rad;
                double h0 = baseH * hmul * (1.0 + Math.max(0, 1 - t) * (era >= 2 ? .55 : .25));
                boolean large = !front && era >= 2 && t < .6 && r.nextDouble() < .5;
                boolean small = !large && t > .62 && r.nextDouble() < .4;
                boolean split = !large && level >= 1 && r.nextDouble() < (level == 1 ? .4 : .55);
                if (split) {                         // клетка дробится на два малых домика
                    boolean alongX = r.nextBoolean();
                    for (int part = 0; part < 2; part++) {
                        double a = .38 + .08 * r.nextDouble();
                        double b = .6 + .26 * r.nextDouble();
                        double w = alongX ? a : b;
                        double d = alongX ? b : a;
                        double ox = alongX ? part * .5 + (.5 - a) / 2 : (1 - b) / 2;
                        double oy = alongX ? (1 - b) / 2 : part * .5 + (.5 - a) / 2;
                        double h = h0 * .85 * (.8 + .3 * r.nextDouble());
                        lots.add(new Lot(i + ox, j + oy, w, d, front ? Math.min(h, 9) : h, front, false));
                    }
                } else {
                    double w = (large ? .88 : small ? .52 : .62) + (large ? .12 : small ? .14 : .24) * r.nextDouble();
                    double d = (large ? .88 : small ? .52 : .62) + (large ? .12 : small ? .14 : .24) * r.nextDouble();
                    double x = i + (1 - w) / 2 + (r.nextDouble() - .5) * .1;
                    double y = j + (1 - d) / 2 + (r.nextDouble() - .5) * .1;
                    double h = h0 * (large ? 1.25 : small ? .8 : 1.0) * (.8 + .3 * r.nextDouble());
                    lots.add(new Lot(x, y, w, d, front ? Math.min(h, 9) : h, front, !small));
                }
            }
        }

        // Часть кварталов — фирменные здания культуры, а с индустриальной эпохи ещё и заводы с дымящими трубами.
        boolean[] iconic = new boolean[lots.size()];
        boolean[] plant = new boolean[lots.size()];
        int open = 0;
        for (Lot lot : lots) {
            open += lot.solo && !lot.front ? 1 : 0;
        }
        int icons = Math.min(open, level == 0 ? 2 : level == 1 ? 5 : 8);
        mark(lots, iconic, null, icons);
        if (skin.industry(era).length > 0) {
            mark(lots, plant, iconic, Math.min(open - icons, level == 0 ? 1 : level == 1 ? 3 : 5));
        }
        for (int i = 0; i < lots.size(); i++) {
            Lot lot = lots.get(i);
            Runnable draw;
            if (iconic[i]) {
                CitySkin.Icon icon = pick(skin.icons(era));
                draw = () -> drawIcon(icon, lot.x, lot.y, lot.w, lot.d);
            } else if (plant[i]) {
                CitySkin.Industry works = pick(skin.industry(era));
                draw = () -> drawIndustry(works, lot.x, lot.y, lot.w, lot.d);
            } else {
                CitySkin.House type = pick(skin.houses(era));
                draw = () -> drawHouse(type, lot.x, lot.y, lot.w, lot.d, lot.h);
            }
            items.add(new Item(lot.x + lot.w + lot.y + lot.d, draw));
        }

        // Деревья вокруг: только там, куда город не дотянулся (у мегаполиса места нет).
        double treeRad = level == 2 ? 5.0 : rad;
        for (int n = era < 2 ? 14 : 8; n > 0; n--) {
            double gx = .3 + (N - .6) * r.nextDouble();
            double gy = .3 + (N - .6) * r.nextDouble();
            if (Math.max(Math.abs(gx - c), Math.abs(gy - c)) < treeRad + .95) {
                continue;
            }
            items.add(new Item(gx + gy + .01, () -> tree(gx, gy)));
        }
        items.sort((a, b) -> Double.compare(a.key, b.key));
        for (Item item : items) {
            item.draw.run();
        }
    }

    /** Клетка занята центральной постройкой (или площадкой у стеллы) и под дом не годится. */
    private boolean occupied(double gx, double gy, double c, double ls, double lx) {
        if (Math.abs(gx - c) < ls / 2 + .55 && Math.abs(gy - c) < ls / 2 + .55) {
            return true;
        }
        return style == EURO && era == 0 && Math.hypot(gx - (lx + ls * .55), gy - (lx + ls * .78)) < 1.25;
    }

    /** Отмечает {@code want} случайных целых участков не перед памятником; {@code taken} — уже занятые другой отметкой. */
    private void mark(List<Lot> lots, boolean[] flags, boolean[] taken, int want) {
        for (int n = 0; n < want; ) {
            int pickIndex = r.nextInt(lots.size());
            Lot lot = lots.get(pickIndex);
            if (!flags[pickIndex] && (taken == null || !taken[pickIndex]) && lot.solo && !lot.front) {
                flags[pickIndex] = true;
                n++;
            }
        }
    }
}

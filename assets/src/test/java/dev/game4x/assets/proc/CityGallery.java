package dev.game4x.assets.proc;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * Галерея модулей городов крупным планом: каждый тип дома, фирменное здание, центр и небоскрёб-визитка отдельно, чтобы
 * искать ошибки порядка отрисовки граней. Не тест: запуск вручную, как у {@link CityPreview}:
 * {@code java -cp assets/target/classes:assets/target/test-classes dev.game4x.assets.proc.CityGallery <каталог>}.
 */
public final class CityGallery {

    private static final int SCALE = 2;

    /** Пустой холст со скином стиля: модули рисуют на нём по одному. */
    private static final class Canvas extends IndustryKit {
        Canvas(int style, int era, int level) {
            super(style, era, level);
        }

        void ground() {
            poly(new Color(170, 160, 140), 0.85, 0, 0, 0, 8, 0, 0, 8, 8, 0, 0, 8, 0);
        }
    }

    private CityGallery() {
    }

    public static void main(String[] args) throws IOException {
        File out = new File(args[0]);
        out.mkdirs();
        for (int style = 0; style < CityBrush.STYLES; style++) {
            Set<String> names = new LinkedHashSet<>();
            java.util.List<BufferedImage> cells = new java.util.ArrayList<>();
            java.util.List<String> labels = new java.util.ArrayList<>();
            CitySkin skin = CitySkin.of(style);
            for (int era = 0; era < CityBrush.ERAS; era++) {
                for (CitySkin.House type : skin.houses(era)) {
                    if (names.add("H" + type)) {
                        Canvas c = new Canvas(style, era, 1);
                        c.ground();
                        c.drawHouse(type, 3.3, 3.4, 1.3, .9, era == 3 ? 24 : 20);
                        cells.add(c.image);
                        labels.add("house " + type + " (era " + era + ")");
                    }
                }
                for (CitySkin.Icon icon : skin.icons(era)) {
                    if (names.add("I" + icon + (icon == CitySkin.Icon.SIGNATURE ? "" : era >= 1 ? "1" : "0"))) {
                        Canvas c = new Canvas(style, era, 1);
                        c.ground();
                        c.drawIcon(icon, 3.2, 3.2, 1.1, .95);
                        cells.add(c.image);
                        labels.add("icon " + icon + " (era " + era + ")");
                    }
                }
                for (int level = 0; level < CityBrush.LEVELS; level++) {
                    CitySkin.Centre centre = skin.centre(era, level);
                    if (names.add("C" + centre)) {
                        Canvas c = new Canvas(style, era, level);
                        c.ground();
                        double s = level == 0 ? 1.6 : 1.8;
                        double x = 4 - s / 2 - (level > 0 ? .1 : 0);
                        c.drawCentre(centre, x, x, s);
                        cells.add(c.image);
                        labels.add("centre " + centre + " (era " + era + ", level " + level + ")");
                    }
                }
                for (CitySkin.Industry works : skin.industry(era)) {
                    if (names.add("W" + works)) {
                        Canvas c = new Canvas(style, era, 1);
                        c.ground();
                        c.drawIndustry(works, 3.3, 3.4, 1.1, .9);
                        cells.add(c.image);
                        labels.add("industry " + works + " (era " + era + ")");
                    }
                }
            }
            int cols = 6;
            int rows = (cells.size() + cols - 1) / cols;
            int cw = CityBrush.W * SCALE;
            int ch = CityBrush.H * SCALE;
            BufferedImage sheet = new BufferedImage(cols * cw, rows * ch, BufferedImage.TYPE_INT_RGB);
            Graphics2D g = sheet.createGraphics();
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g.setColor(new Color(40, 44, 52));
            g.fillRect(0, 0, sheet.getWidth(), sheet.getHeight());
            g.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 14));
            for (int i = 0; i < cells.size(); i++) {
                int x = (i % cols) * cw;
                int y = (i / cols) * ch;
                g.drawImage(cells.get(i), x, y, cw, ch, null);
                g.setColor(new Color(220, 224, 232));
                g.drawString(labels.get(i), x + 8, y + 18);
            }
            g.dispose();
            ImageIO.write(sheet, "png", new File(out, "gallery_" + style + ".png"));
        }
    }
}

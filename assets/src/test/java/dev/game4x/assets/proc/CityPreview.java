package dev.game4x.assets.proc;

import dev.game4x.assets.RgbaImage;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;

/**
 * Листы-превью городов собственной графики: по листу на стиль, строки — эпохи, столбцы — размеры. Не тест (surefire
 * берёт только {@code *Test}): запуск вручную после {@code mvn -pl assets test-compile},
 * {@code java -cp assets/target/classes:assets/target/test-classes dev.game4x.assets.proc.CityPreview <каталог> [atlas]}.
 * Кроме листов по стилям пишет {@code city_sheet.png} — все 72 города одним листом с подписями; с аргументом
 * {@code atlas} ещё {@code city_atlas.png} (тот же порядок, прозрачный фон, без подписей) и {@code city_atlas.json} с
 * координатами каждого спрайта.
 */
public final class CityPreview {

    private static final String[] STYLES = {"European", "East Asian", "Middle Eastern", "Mesoamerican", "African", "Mediterranean"};
    private static final String[] FILES = {"euro", "asia", "mide", "meso", "afri", "medi"};
    private static final String[] ERAS = {"Ancient", "Medieval", "Industrial", "Modern"};
    private static final String[] SIZES = {"Small city", "City", "Metropolis"};

    private CityPreview() {
    }

    public static void main(String[] args) throws IOException {
        File out = new File(args[0]);
        out.mkdirs();
        for (int style = 0; style < ProcArt.CITY_STYLES; style++) {
            ImageIO.write(sheet(style), "png", new File(out, "city_" + FILES[style] + ".png"));
        }
        ImageIO.write(grid(true), "png", new File(out, "city_sheet.png"));
        if (args.length > 1 && args[1].equals("atlas")) {
            ImageIO.write(grid(false), "png", new File(out, "city_atlas.png"));
            StringBuilder json = new StringBuilder("{\n  \"cell\": [" + CityArt.W + ", " + CityArt.H + "],\n  \"sprites\": {\n");
            boolean first = true;
            for (int style = 0; style < ProcArt.CITY_STYLES; style++) {
                for (int era = 0; era < CityArt.ERAS; era++) {
                    for (int level = 0; level < CityArt.LEVELS; level++) {
                        json.append(first ? "" : ",\n").append("    \"city:").append(style).append(':').append(era).append(':')
                                .append(level).append("\": [").append((era * CityArt.LEVELS + level) * CityArt.W).append(", ")
                                .append(style * CityArt.H).append(", ").append(CityArt.W).append(", ").append(CityArt.H).append(']');
                        first = false;
                    }
                }
            }
            json.append("\n  }\n}\n");
            java.nio.file.Files.writeString(new File(out, "city_atlas.json").toPath(), json);
        }
    }

    /**
     * Все города одной сеткой: строка — стиль, столбцы — эпоха × размер (по три на эпоху). С подписями — на тёмном
     * фоне, без — прозрачная картинка для атласа.
     */
    private static BufferedImage grid(boolean labeled) {
        int left = labeled ? 150 : 0;
        int top = labeled ? 48 : 0;
        int columns = CityArt.ERAS * CityArt.LEVELS;
        BufferedImage sheet = new BufferedImage(left + columns * CityArt.W, top + ProcArt.CITY_STYLES * CityArt.H,
                labeled ? BufferedImage.TYPE_INT_RGB : BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = sheet.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        if (labeled) {
            g.setColor(new Color(40, 44, 52));
            g.fillRect(0, 0, sheet.getWidth(), sheet.getHeight());
        }
        for (int style = 0; style < ProcArt.CITY_STYLES; style++) {
            if (labeled) {
                g.setColor(new Color(240, 240, 240));
                g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 15));
                g.drawString(STYLES[style], 10, top + style * CityArt.H + 24);
            }
            for (int era = 0; era < CityArt.ERAS; era++) {
                for (int level = 0; level < CityArt.LEVELS; level++) {
                    RgbaImage image = ProcArt.city(style, era, level);
                    BufferedImage cell = new BufferedImage(image.width(), image.height(), BufferedImage.TYPE_INT_ARGB);
                    cell.setRGB(0, 0, image.width(), image.height(), image.argb(), 0, image.width());
                    int x = left + (era * CityArt.LEVELS + level) * CityArt.W;
                    int y = top + style * CityArt.H;
                    g.drawImage(cell, x, y, null);
                    if (labeled && style == 0) {
                        g.setColor(new Color(200, 205, 215));
                        g.setFont(new Font(Font.SANS_SERIF, level == 0 ? Font.BOLD : Font.PLAIN, level == 0 ? 15 : 11));
                        g.drawString(level == 0 ? ERAS[era] + " — " + SIZES[level] : SIZES[level], x + 8, level == 0 ? 20 : 36);
                    }
                }
            }
        }
        g.dispose();
        return sheet;
    }

    private static BufferedImage sheet(int style) {
        int pad = 26;
        BufferedImage sheet = new BufferedImage(CityArt.W * 3, pad + CityArt.H * 4, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = sheet.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        g.setColor(new Color(40, 44, 52));
        g.fillRect(0, 0, sheet.getWidth(), sheet.getHeight());
        g.setColor(new Color(240, 240, 240));
        g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 15));
        g.drawString(STYLES[style], 10, 18);
        g.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 11));
        for (int era = 0; era < CityArt.ERAS; era++) {
            for (int level = 0; level < CityArt.LEVELS; level++) {
                RgbaImage image = ProcArt.city(style, era, level);
                BufferedImage cell = new BufferedImage(image.width(), image.height(), BufferedImage.TYPE_INT_ARGB);
                cell.setRGB(0, 0, image.width(), image.height(), image.argb(), 0, image.width());
                g.drawImage(cell, level * CityArt.W, pad + era * CityArt.H, null);
                g.setColor(new Color(200, 205, 215));
                g.drawString(ERAS[era] + " / " + SIZES[level], level * CityArt.W + 8, pad + era * CityArt.H + 14);
            }
        }
        g.dispose();
        return sheet;
    }
}

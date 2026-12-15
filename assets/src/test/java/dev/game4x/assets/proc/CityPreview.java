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
 * {@code java -cp assets/target/classes:assets/target/test-classes dev.game4x.assets.proc.CityPreview <каталог>}.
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

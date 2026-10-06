package dev.game4x.assets;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Optional;
import java.util.Properties;
import java.util.concurrent.ConcurrentHashMap;

/**
 * ВРЕМЕННЫЙ провайдер: читает графику из ЛОКАЛЬНОЙ установки Civ3 пользователя.
 * Файлы Civ3 никогда не копируются в репозиторий и не распространяются.
 *
 * <p>Маппинг «SpriteKey → файл» лежит в civ3-mapping.properties, а не в коде.
 * Чтение PCX — через плагин TwelveMonkeys для ImageIO.
 *
 * <p>TODO:
 * <ul>
 *   <li>вырезка отдельных тайлов из листов (Civ3 хранит рельеф листами с переходами);</li>
 *   <li>прозрачность по служебным цветам палитры (уточнить индексы по реальным файлам);</li>
 *   <li>FLC-анимации юнитов — свой парсер (формат простой).</li>
 * </ul>
 */
public final class Civ3AssetProvider implements AssetProvider {

    private final Path civ3Root;
    private final Properties mapping;
    private final Map<SpriteKey, Optional<RgbaImage>> cache = new ConcurrentHashMap<>();

    public Civ3AssetProvider(Path civ3Root, Properties mapping) {
        if (!Files.isDirectory(civ3Root)) {
            throw new IllegalArgumentException("Civ3 directory not found: " + civ3Root);
        }
        this.civ3Root = civ3Root;
        this.mapping = mapping;
    }

    public static Properties loadMapping(Path file) {
        Properties props = new Properties();
        try (InputStream in = Files.newInputStream(file)) {
            props.load(in);
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot read mapping " + file, e);
        }
        return props;
    }

    @Override
    public Optional<RgbaImage> sprite(SpriteKey key) {
        return cache.computeIfAbsent(key, this::load);
    }

    private Optional<RgbaImage> load(SpriteKey key) {
        String relative = mapping.getProperty(key.category() + "." + key.id() + "." + key.variant());
        if (relative == null) {
            relative = mapping.getProperty(key.category() + "." + key.id());
        }
        if (relative == null) {
            return Optional.empty();
        }
        Path file = civ3Root.resolve(relative);
        try {
            BufferedImage image = ImageIO.read(file.toFile());
            return image == null ? Optional.empty() : Optional.of(toRgba(image));
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot read " + file, e);
        }
    }

    private static RgbaImage toRgba(BufferedImage image) {
        int w = image.getWidth();
        int h = image.getHeight();
        int[] argb = image.getRGB(0, 0, w, h, null, 0, w);
        return new RgbaImage(w, h, argb);
    }
}

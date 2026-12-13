package dev.game4x.playtest;

import dev.game4x.core.grid.GridTopology;
import dev.game4x.core.world.World;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Path;

/**
 * Карта партии картинкой: суша и вода, чьи границы, где города и лагеря варваров. Чтобы увидеть, как игроки
 * расселились, не запуская прототип. Клетка — прямоугольник {@link #SCALE}×{@link #SCALE} на своих координатах
 * сетки (у ромбов они удвоенные, поэтому клетки идут в шахматном порядке и соседние ряды перекрываются наполовину).
 */
final class MapImage {

    private static final int SCALE = 12;
    private static final int WATER = 0x1d3a5f;
    private static final int LAND = 0x6f7f5a;
    private static final int HILLS = 0x8a8468;
    private static final int CITY = 0xffffff;
    private static final int CAMP = 0x000000;
    /** Цвета границ игроков по номеру. */
    static final int[] PLAYERS = {0xd03030, 0x3070e0, 0xe0c020, 0x30b050, 0xc050c0, 0xe08020, 0x40c0c0, 0x905030};

    private MapImage() {
    }

    static void write(World world, Path file) throws IOException {
        ImageIO.write(image(world), "png", file.toFile());
    }

    /** Картинка карты: для файла и для мини-карты окна запуска. */
    static BufferedImage image(World world) {
        GridTopology grid = world.map().grid();
        int width = 0;
        int height = 0;
        for (int tile = 0; tile < grid.tileCount(); tile++) {
            width = Math.max(width, grid.x(tile) + 2);
            height = Math.max(height, grid.y(tile) + 2);
        }
        BufferedImage image = new BufferedImage(width * SCALE / 2, height * SCALE / 2, BufferedImage.TYPE_INT_RGB);
        for (int tile = 0; tile < grid.tileCount(); tile++) {
            int owner = world.tileOwner(tile);
            int color;
            if (world.map().isWater(tile)) {
                color = WATER;
            } else if (owner >= 0 && owner < world.playerCount()) {
                color = mix(PLAYERS[owner % PLAYERS.length], LAND);
            } else {
                color = world.map().moveCost(tile) > 1 ? HILLS : LAND;
            }
            fill(image, grid.x(tile), grid.y(tile), color, 0);
        }
        for (int camp = 0; camp < world.barbarians().campCount(); camp++) {
            fill(image, grid.x(world.barbarians().campTile(camp)), grid.y(world.barbarians().campTile(camp)), CAMP, 1);
        }
        if (world.cities().count() == 0) {
            // Мир до первого хода (мини-карта окна запуска): вместо городов — стартовые клетки игроков.
            for (int player = 0; player < Math.min(world.playerCount(), world.map().startCount()); player++) {
                int tile = world.map().startTile(player);
                fill(image, grid.x(tile), grid.y(tile), CITY, 0);
                fill(image, grid.x(tile), grid.y(tile), PLAYERS[player % PLAYERS.length], 2);
            }
        }
        for (int city = 0; city < world.cities().count(); city++) {
            int tile = world.cities().tile(city);
            int owner = world.cities().owner(city);
            fill(image, grid.x(tile), grid.y(tile), CITY, 0);
            fill(image, grid.x(tile), grid.y(tile), PLAYERS[owner % PLAYERS.length], 2);
        }
        return image;
    }

    private static int mix(int color, int base) {
        int r = ((color >> 16 & 0xff) * 3 + (base >> 16 & 0xff)) / 4;
        int g = ((color >> 8 & 0xff) * 3 + (base >> 8 & 0xff)) / 4;
        int b = ((color & 0xff) * 3 + (base & 0xff)) / 4;
        return r << 16 | g << 8 | b;
    }

    /** Закрашивает клетку; {@code inset} — отступ от её краёв в пикселях. */
    private static void fill(BufferedImage image, int x, int y, int color, int inset) {
        for (int dy = inset; dy < SCALE - inset; dy++) {
            for (int dx = inset; dx < SCALE - inset; dx++) {
                int px = x * SCALE / 2 + dx;
                int py = y * SCALE / 2 + dy;
                if (px < image.getWidth() && py < image.getHeight()) {
                    image.setRGB(px, py, color);
                }
            }
        }
    }
}

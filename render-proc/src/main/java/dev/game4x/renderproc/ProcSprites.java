package dev.game4x.renderproc;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.graphics.glutils.PixmapTextureData;
import com.badlogic.gdx.utils.Disposable;
import dev.game4x.assets.RgbaImage;
import dev.game4x.assets.proc.ProcArt;
import dev.game4x.assets.proc.ProcEmoji;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Собственная графика проекта без Civ3: все картинки {@link ProcArt} и запечённые эмодзи в одной текстуре
 * (один атлас — рендер не переключает текстуры между плитками), плюс рисование города, юнита и значка ресурса.
 * Всё, что красится под игрока, — белые спрайты, цвет даёт множитель батча.
 */
public final class ProcSprites implements Disposable, dev.game4x.rendercommon.FallbackPainter {

    private static final int ATLAS_W = 2048;
    private static final int PAD = 2;

    private final Texture texture;
    private final Map<String, TextureRegion> regions = new HashMap<>();
    /** Значки типов юнитов и ресурсов: подбор по id кэшируется. */
    private final Map<String, TextureRegion> unitIcons = new HashMap<>();
    private final Map<String, TextureRegion> resourceIcons = new HashMap<>();

    private ProcSprites(Texture texture) {
        this.texture = texture;
    }

    public static ProcSprites create() {
        Map<String, RgbaImage> images = ProcArt.buildAll();
        List<Map.Entry<String, RgbaImage>> order = new ArrayList<>(images.entrySet());
        order.sort((a, b) -> Integer.compare(b.getValue().height(), a.getValue().height()));
        // Полки: слева направо, строка высотой с самую высокую картинку в ней.
        int x = PAD;
        int y = PAD;
        int rowHeight = 0;
        int[][] placed = new int[order.size()][];
        for (int i = 0; i < order.size(); i++) {
            RgbaImage image = order.get(i).getValue();
            if (x + image.width() + PAD > ATLAS_W) {
                x = PAD;
                y += rowHeight + PAD;
                rowHeight = 0;
            }
            placed[i] = new int[] {x, y};
            x += image.width() + PAD;
            rowHeight = Math.max(rowHeight, image.height());
        }
        int height = 1;
        while (height < y + rowHeight + PAD) {
            height <<= 1;
        }
        int[] pixels = new int[ATLAS_W * height];
        for (int i = 0; i < order.size(); i++) {
            RgbaImage image = order.get(i).getValue();
            for (int row = 0; row < image.height(); row++) {
                System.arraycopy(image.argb(), row * image.width(), pixels,
                        (placed[i][1] + row) * ATLAS_W + placed[i][0], image.width());
            }
        }
        bleed(pixels, ATLAS_W, height);
        bleed(pixels, ATLAS_W, height);
        Pixmap pixmap = new Pixmap(ATLAS_W, height, Pixmap.Format.RGBA8888);
        ByteBuffer out = pixmap.getPixels();
        for (int argb : pixels) {
            out.put((byte) (argb >> 16)).put((byte) (argb >> 8)).put((byte) argb).put((byte) (argb >>> 24));
        }
        out.flip();
        Texture texture = new Texture(new PixmapTextureData(pixmap, null, true, true));
        texture.setFilter(Texture.TextureFilter.MipMapLinearLinear, Texture.TextureFilter.Linear);
        ProcSprites sprites = new ProcSprites(texture);
        for (int i = 0; i < order.size(); i++) {
            RgbaImage image = order.get(i).getValue();
            sprites.regions.put(order.get(i).getKey(),
                    new TextureRegion(texture, placed[i][0], placed[i][1], image.width(), image.height()));
        }
        return sprites;
    }

    /**
     * Прозрачным пикселям рядом с видимыми даём цвет соседа: иначе линейная фильтрация тянет цвет к чёрному
     * (в файле у прозрачного пикселя цвет нулевой) и по краям спрайтов виден тёмный ободок.
     */
    private static void bleed(int[] pixels, int w, int h) {
        int[] copy = pixels.clone();
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                if ((copy[y * w + x] >>> 24) != 0) {
                    continue;
                }
                int found = 0;
                for (int dy = -1; dy <= 1 && found == 0; dy++) {
                    for (int dx = -1; dx <= 1; dx++) {
                        int nx = x + dx;
                        int ny = y + dy;
                        if (nx < 0 || ny < 0 || nx >= w || ny >= h) {
                            continue;
                        }
                        int neighbor = copy[ny * w + nx];
                        if ((neighbor >>> 24) != 0) {
                            found = neighbor & 0x00FFFFFF;
                            break;
                        }
                    }
                }
                if (found != 0) {
                    pixels[y * w + x] = found;
                }
            }
        }
    }

    public TextureRegion region(String name) {
        return regions.get(name);
    }

    /** Значок типа юнита (эмодзи) по id. */
    public TextureRegion unitIcon(String id) {
        return unitIcons.computeIfAbsent(id, key -> regions.get("em:" + ProcEmoji.forUnit(key)));
    }

    public TextureRegion resourceIcon(String id, String name) {
        return resourceIcons.computeIfAbsent(id, key -> regions.get("em:" + ProcEmoji.forResource(key, name)));
    }

    public TextureRegion emoji(String code) {
        return regions.get("em:" + code);
    }

    // ---------------------------------------------------------------- рисование

    /**
     * Дома города на клетке с центром ({@code cx}, {@code cy}); ободок и флаг красятся в цвет игрока. Спрайт города вдвое
     * крупнее клетки ({@link ProcArt#CITY_SCALE}) и показывается уменьшенным: мелкие детали остаются при mip-фильтрации.
     */
    @Override
    public void drawCity(SpriteBatch batch, int sizeLevel, int era, int style, Color owner, float cx, float cy) {
        float left = cx - ProcArt.SPRITE / 2f;
        float bottom = cy - (ProcArt.SPRITE - ProcArt.ANCHOR_Y);
        batch.setColor(owner);
        batch.draw(regions.get("city:ring"), left, bottom);
        batch.setColor(Color.WHITE);
        String key = "city:" + Math.max(0, Math.min(ProcArt.CITY_STYLES - 1, style)) + ":" + Math.max(0, Math.min(3, era))
                + ":" + Math.max(0, Math.min(2, sizeLevel));
        TextureRegion houses = regions.get(key);
        float width = houses.getRegionWidth() / (float) ProcArt.CITY_SCALE;
        float height = houses.getRegionHeight() / (float) ProcArt.CITY_SCALE;
        batch.draw(houses, cx - width / 2, cy - (height - ProcArt.ANCHOR_Y), width, height);
        batch.setColor(owner);
        batch.draw(regions.get("city:flag"), left, bottom);
        batch.setColor(Color.WHITE);
    }

    /**
     * Маркер юнита: тело с кругом, цветное кольцо и значок типа. Ноги приходятся чуть ниже центра клетки.
     *
     * @param tired юнит уже сходил: маркер тусклый
     */
    @Override
    public void drawUnit(SpriteBatch batch, String unitId, Color owner, boolean tired, float cx, float cy) {
        float left = cx - ProcArt.MARKER_W / 2f;
        float bottom = cy - 12;
        float shade = tired ? 0.66f : 1f;
        batch.setColor(shade, shade, shade, 1f);
        batch.draw(regions.get("marker:body"), left, bottom);
        batch.setColor(owner.r * shade, owner.g * shade, owner.b * shade, 1f);
        batch.draw(regions.get("marker:ring"), left, bottom);
        TextureRegion icon = unitIcon(unitId);
        if (icon != null) {
            float size = 21;
            float discY = bottom + (ProcArt.MARKER_H - ProcArt.MARKER_DISC_Y);
            batch.setColor(shade, shade, shade, 1f);
            batch.draw(icon, cx - size / 2, discY - size / 2, size, size);
        }
        batch.setColor(Color.WHITE);
    }

    /** Значок ресурса на круглой плашке; ({@code x}, {@code y}) — центр плашки. */
    public void drawResource(SpriteBatch batch, TextureRegion icon, float x, float y) {
        batch.draw(regions.get("badge"), x - ProcArt.BADGE / 2f, y - ProcArt.BADGE / 2f + 1);
        if (icon != null) {
            batch.draw(icon, x - 9.5f, y - 8.5f, 19, 19);
        }
    }

    @Override
    public void dispose() {
        texture.dispose();
    }
}

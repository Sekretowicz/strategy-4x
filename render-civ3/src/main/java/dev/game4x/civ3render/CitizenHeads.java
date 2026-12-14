package dev.game4x.civ3render;

import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.utils.Disposable;
import dev.game4x.assets.civ3.Civ3Install;
import dev.game4x.assets.civ3.Civ3Palette;
import dev.game4x.assets.civ3.PcxImage;
import dev.game4x.assets.civ3.PcxReader;
import dev.game4x.core.view.MapSnapshot;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;

/**
 * Лица жителей из листа {@code Art/SmallHeads/popHeads.pcx} (клетки 50×50). Лист устроен так:
 * столбцы 0–4 — мужчины пяти культурных групп (американская, европейская, средиземноморская,
 * ближневосточная, азиатская), столбцы 5–9 — женщины тех же групп; строки идут четвёрками по
 * эпохам, внутри четвёрки — настроение (доволен, счастлив, зол — сопротивляется, грустен — недоволен). Ниже —
 * три строки специалистов (артист, сборщик налогов, учёный), где столбец — эпоха.
 *
 * <p>Одежда нарисована номерами палитры 0..63, которые игра подменяет палитрой цвета цивилизации
 * ({@code Art/Units/Palettes/ntpNN.pcx}), — как у юнитов; в самом листе они зелёные. Поэтому на каждую
 * державу свой лист, перекрашенный её палитрой.
 *
 * <p>Культурная группа и цвет игрока — знание о картинке: их задают снаружи, в ядре их нет.
 */
public final class CitizenHeads implements Disposable {

    public static final int CELL = 50;
    private static final int GROUPS = 5;
    private static final int MOODS = 4;
    /** Настроение жителя; строку в четвёрке эпохи даёт {@link #MOOD_ROW}, развлекатель рисуется из строк специалистов. */
    public static final int HAPPY = 0;
    public static final int CONTENT = 1;
    public static final int UNHAPPY = 2;
    public static final int ENTERTAINER = -1;
    /** Сопротивляется новому владельцу: злое лицо, третья строка в четвёрке эпохи. */
    public static final int RESISTER = 3;
    /**
     * Строка листа по настроению: в листе первым идёт довольный, за ним счастливый, потом злой и грустный.
     * Недовольный — грустный, злой — тот, кто сопротивляется (сверено пользователем по оригиналу).
     */
    private static final int[] MOOD_ROW = {1, 0, 3, 2};
    private static final int ENTERTAINER_ROW = 16;
    private static final int ERAS = 4;

    /** Сколько первых номеров палитры игра подменяет палитрой цвета цивилизации. */
    private static final int CIV_PALETTE_SIZE = 64;

    private final Optional<Civ3Install> civ3;
    private final Optional<PcxImage> sheet;
    /** Лист как есть, с зелёной одеждой: для игрока без цвета цивилизации. */
    private final Optional<Texture> texture;
    /** Культурная группа каждого игрока; у игрока без цивилизации — нулевая. */
    private int[] playerCulture = new int[0];
    /** Номер палитры цвета каждого игрока ({@code ntpNN.pcx}) или -1. */
    private int[] playerColor = new int[0];
    /** Лист, перекрашенный в цвет игрока; собирается, когда впервые понадобился. */
    private Texture[] playerTexture = new Texture[0];

    public CitizenHeads(Optional<Civ3Install> civ3) {
        this.civ3 = civ3;
        sheet = civ3.flatMap(install -> install.pcx("Art/SmallHeads/popHeads.pcx"));
        texture = sheet.map(Civ3Palette::toRgba).map(Civ3TerrainRenderer::toTexture);
    }

    public void setPlayerCultures(int[] cultures) {
        playerCulture = cultures;
    }

    /** @param colors номер палитры цвета цивилизации каждого игрока; -1 — цвета нет, одежда остаётся как в листе */
    public void setPlayerColors(int[] colors) {
        for (Texture old : playerTexture) {
            if (old != null) {
                old.dispose();
            }
        }
        playerColor = colors;
        playerTexture = new Texture[colors.length];
    }

    /** Лист лиц в цвете игрока. */
    private Texture sheetOf(int player) {
        if (player < 0 || player >= playerColor.length || playerColor[player] < 0) {
            return texture.get();
        }
        if (playerTexture[player] == null) {
            Path file = civ3.get().root().resolve(String.format("Art/Units/Palettes/ntp%02d.pcx", playerColor[player]));
            if (!Files.isRegularFile(file)) {
                playerColor[player] = -1;
                return texture.get();
            }
            int[] palette = sheet.get().paletteRgb().clone();
            System.arraycopy(PcxReader.read(file).paletteRgb(), 0, palette, 0, CIV_PALETTE_SIZE);
            PcxImage source = sheet.get();
            playerTexture[player] = Civ3TerrainRenderer.toTexture(Civ3Palette.toRgba(
                    new PcxImage(source.width(), source.height(), source.indices(), palette)));
        }
        return playerTexture[player];
    }

    /** Культурная группа игрока, 0..4. */
    public int culture(int player) {
        return player >= 0 && player < playerCulture.length ? Math.max(0, Math.min(GROUPS - 1, playerCulture[player])) : 0;
    }

    public boolean available() {
        return texture.isPresent();
    }

    /**
     * Настроение жителя города по счёту: как в оригинале, слева счастливые, за ними довольные,
     * недовольные и развлекатели, последними — сопротивляющиеся новому владельцу.
     */
    public static int mood(MapSnapshot map, int city, int citizen) {
        int happy = map.cities().cityHappy(city);
        int content = happy + map.cities().cityContent(city);
        int unhappy = content + map.cities().cityUnhappy(city);
        return citizen < happy ? HAPPY : citizen < content ? CONTENT : citizen < unhappy ? UNHAPPY
                : citizen < unhappy + map.cities().cityEntertainers(city) ? ENTERTAINER : RESISTER;
    }

    /**
     * Сколько промежутков между группами настроения стоит перед жителем: счастливые, довольные,
     * недовольные и развлекатели рисуются кучками, как в оригинале. Пустые группы промежутка не дают.
     */
    public static int gapsBefore(MapSnapshot map, int city, int citizen) {
        int[] groups = {map.cities().cityHappy(city), map.cities().cityContent(city), map.cities().cityUnhappy(city),
                map.cities().cityEntertainers(city), map.cities().cityResisters(city)};
        int gaps = 0;
        int start = 0;
        for (int size : groups) {
            if (size > 0 && start > 0 && citizen >= start) {
                gaps++;
            }
            start += size;
        }
        return gaps;
    }

    /**
     * Рисует лицо жителя: мужчины и женщины идут через одного.
     *
     * @param player  держава, из которой житель родом: её культурная группа и её цвет одежды
     * @param era     эпоха владельца города
     * @param citizen номер жителя в городе: чётные — мужчины, нечётные — женщины
     * @param mood    {@link #HAPPY}, {@link #CONTENT}, {@link #UNHAPPY} или {@link #ENTERTAINER}
     * @param size    сторона картинки на экране
     */
    public void draw(SpriteBatch batch, int player, int era, int citizen, int mood, float x, float y, float size) {
        if (texture.isEmpty()) {
            return;
        }
        boolean idle = mood == ENTERTAINER;
        int age = Math.max(0, Math.min(ERAS - 1, era));
        int female = citizen % 2 * GROUPS;
        int column = idle ? age + female : culture(player) + female;
        int row = idle ? ENTERTAINER_ROW : age * MOODS + MOOD_ROW[mood];
        batch.draw(sheetOf(player), x, y, size, size, column * CELL, row * CELL, CELL, CELL, false, false);
    }

    @Override
    public void dispose() {
        texture.ifPresent(Texture::dispose);
        setPlayerColors(new int[0]);
    }
}

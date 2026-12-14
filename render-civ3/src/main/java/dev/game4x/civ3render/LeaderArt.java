package dev.game4x.civ3render;

import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.utils.Disposable;
import dev.game4x.assets.civ3.Civ3Install;
import dev.game4x.assets.civ3.Civ3PediaIcons;
import dev.game4x.core.view.MapSnapshot;

import java.util.List;
import java.util.Optional;

/**
 * Портреты правителей Civ3 по игрокам: круглые головы для внешнего советника и большой портрет для
 * переговоров. Файлы называет запись цивилизации в {@code PediaIcons.txt} ({@code #RACE_ROMANS}): первая
 * строка — портрет {@code Art/leaderheads/CE.pcx} (200×240), вторая — лист голов
 * {@code Art/Advisors/CE_all.pcx} (столбцы — эпоха, строки — настроение). Грузятся при первом показе;
 * у цивилизации без записи или без файлов картинок нет — рисует заглушку тот, кто спрашивал.
 */
public final class LeaderArt implements Disposable {

    /** Настроения — строки листа голов. */
    public static final int HAPPY = 0;
    public static final int NEUTRAL = 1;
    public static final int ANGRY = 2;
    /** Сторона ячейки листа голов и размеры большого портрета. */
    public static final int HEAD = 115;
    public static final int PORTRAIT_W = 200;
    public static final int PORTRAIT_H = 240;
    private static final int ERAS = 4;

    private final Optional<Civ3Install> civ3;
    private final Civ3PediaIcons pediaIcons;
    private String[] pediaKeys = new String[0];
    private String[] titles = new String[0];
    /** По игроку: {@code null} — ещё не грузили, пусто — картинки нет. */
    private Optional<Texture>[] heads = empty(0);
    private Optional<Texture>[] portraits = empty(0);
    private Optional<Texture>[] icons = empty(0);

    public LeaderArt(Optional<Civ3Install> civ3) {
        this.civ3 = civ3;
        pediaIcons = Civ3PediaIcons.read(civ3.map(Civ3Install::searchRoots).orElse(List.of()));
    }

    @SuppressWarnings("unchecked")
    private static Optional<Texture>[] empty(int size) {
        return new Optional[size];
    }

    /**
     * @param keys  ключ записи цивилопедии цивилизации каждого игрока ({@code RACE_Romans}) или {@code null}
     * @param ranks титул правителя каждого игрока («Caesar») или пустая строка
     */
    public void setPlayers(String[] keys, String[] ranks) {
        dispose();
        pediaKeys = keys.clone();
        titles = ranks.clone();
        heads = empty(keys.length);
        portraits = empty(keys.length);
        icons = empty(keys.length);
    }

    private Optional<Texture> load(int player, int line) {
        if (player >= pediaKeys.length || pediaKeys[player] == null) {
            return Optional.empty();
        }
        List<String> lines = pediaIcons.lines(pediaKeys[player]);
        return line >= lines.size() ? Optional.empty()
                : civ3.flatMap(install -> install.art(lines.get(line).trim())).map(Civ3TerrainRenderer::toTexture);
    }

    /** Как правителя называют на экранах дипломатии: «Queen Wilhelmina of Netherlands». */
    public String label(MapSnapshot map, int player) {
        String leader = map.players().playerLeader(player);
        if (leader.isEmpty()) {
            return map.players().playerName(player);
        }
        String title = player < titles.length ? titles[player] : "";
        return (title.isEmpty() ? "" : title + " ") + leader + " of " + map.players().playerName(player);
    }

    /**
     * Рисует круглую голову правителя в квадрате со стороной {@code size}, левый нижний угол — в точке.
     *
     * @return нарисована ли: без картинки рисовать заглушку должен тот, кто звал
     */
    public boolean drawHead(SpriteBatch batch, int player, int era, int mood, float x, float y, float size) {
        if (player >= heads.length) {
            return false;
        }
        if (heads[player] == null) {
            heads[player] = load(player, 1);
        }
        if (heads[player].isEmpty()) {
            return false;
        }
        // Ячейки листа — по 115 точек, после первой между ними прозрачная точка: начала 0, 116, 231, 346.
        int column = Math.max(0, Math.min(ERAS - 1, era));
        batch.draw(heads[player].get(), x, y, size, size, column * HEAD + Math.min(column, 1),
                mood * HEAD + Math.min(mood, 1), HEAD - 1, HEAD - 1, false, false);
        return true;
    }

    /** Есть ли у игрока лист голов: без него вместо головы рисуется круг его цвета. */
    public boolean hasHead(int player) {
        if (player >= heads.length) {
            return false;
        }
        if (heads[player] == null) {
            heads[player] = load(player, 1);
        }
        return heads[player].isPresent();
    }

    /**
     * Рисует малый значок цивилизации из цивилопедии ({@code #ICON_RACE_...}, вторая строка — 32×32; в сценариях это
     * часто флаг, и он шире), левый нижний угол — в точке; {@code size} — высота, ширина — по картинке.
     *
     * @return нарисован ли: без картинки рисовать заглушку должен тот, кто звал
     */
    public boolean drawIcon(SpriteBatch batch, int player, float x, float y, float size) {
        if (player >= icons.length || player >= pediaKeys.length || pediaKeys[player] == null) {
            return false;
        }
        if (icons[player] == null) {
            List<String> lines = pediaIcons.lines("ICON_" + pediaKeys[player]);
            icons[player] = lines.size() < 2 ? Optional.empty()
                    : civ3.flatMap(install -> install.art(lines.get(1).trim())).map(Civ3TerrainRenderer::toTexture);
        }
        icons[player].ifPresent(texture -> batch.draw(texture, x, y, size * texture.getWidth() / texture.getHeight(),
                size));
        return icons[player].isPresent();
    }

    /** Большой портрет правителя или пусто. */
    public Optional<Texture> portrait(int player) {
        if (player >= portraits.length) {
            return Optional.empty();
        }
        if (portraits[player] == null) {
            portraits[player] = load(player, 0);
        }
        return portraits[player];
    }

    @Override
    public void dispose() {
        for (Optional<Texture>[] set : List.of(heads, portraits, icons)) {
            for (Optional<Texture> texture : set) {
                if (texture != null) {
                    texture.ifPresent(Texture::dispose);
                }
            }
        }
        heads = empty(0);
        portraits = empty(0);
        icons = empty(0);
    }
}

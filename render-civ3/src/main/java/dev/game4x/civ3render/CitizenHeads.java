package dev.game4x.civ3render;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.utils.Disposable;
import dev.game4x.core.view.MapSnapshot;

/**
 * Лица жителей — жёлтые бесполые эмодзи Noto (Apache 2.0, см. {@code resources/emoji/NOTICE.md}):
 * счастливый 😊, довольный 🙂, недовольный ☹️, развлекатель 🧑‍🎤, сопротивляющийся 🤯. Спрайты лежат в ресурсах
 * модуля, установка Civ3 не нужна. Ни пола, ни цвета кожи, ни эпохи у лица нет (решение пользователя от 2026-12-14);
 * держава жителя видна только в подсказке.
 *
 * <p>Культурная группа игрока остаётся здесь: её знает клиент, а не ядро, и по ней рендер выбирает лист города
 * и значки построек.
 */
public final class CitizenHeads implements Disposable {

    private static final int GROUPS = 5;
    /** Настроение жителя. */
    public static final int HAPPY = 0;
    public static final int CONTENT = 1;
    public static final int UNHAPPY = 2;
    public static final int ENTERTAINER = -1;
    /** Сопротивляется новому владельцу. */
    public static final int RESISTER = 3;

    /** Файл спрайта по настроению: счастливый, довольный, недовольный, сопротивляющийся. */
    private static final String[] MOOD_FILE = {"happy", "content", "unhappy", "resister"};
    private static final String ENTERTAINER_FILE = "entertainer";

    private final Texture[] mood = new Texture[MOOD_FILE.length];
    private Texture entertainer;
    /** Культурная группа каждого игрока; у игрока без цивилизации — нулевая. */
    private int[] playerCulture = new int[0];

    public CitizenHeads() {
        for (int i = 0; i < MOOD_FILE.length; i++) {
            mood[i] = load(MOOD_FILE[i]);
        }
        entertainer = load(ENTERTAINER_FILE);
    }

    private static Texture load(String name) {
        Texture texture = new Texture(Gdx.files.classpath("emoji/" + name + ".png"));
        texture.setFilter(Texture.TextureFilter.Linear, Texture.TextureFilter.Linear);
        return texture;
    }

    public void setPlayerCultures(int[] cultures) {
        playerCulture = cultures;
    }

    /** Культурная группа игрока, 0..4. */
    public int culture(int player) {
        return player >= 0 && player < playerCulture.length ? Math.max(0, Math.min(GROUPS - 1, playerCulture[player])) : 0;
    }

    public boolean available() {
        return entertainer != null;
    }

    /**
     * Настроение жителя города по счёту: слева счастливые, за ними довольные, недовольные и развлекатели,
     * последними — сопротивляющиеся новому владельцу.
     */
    public static int mood(MapSnapshot map, int city, int citizen) {
        int happy = map.cityHappy(city);
        int content = happy + map.cityContent(city);
        int unhappy = content + map.cityUnhappy(city);
        return citizen < happy ? HAPPY : citizen < content ? CONTENT : citizen < unhappy ? UNHAPPY
                : citizen < unhappy + map.cityEntertainers(city) ? ENTERTAINER : RESISTER;
    }

    /**
     * Сколько промежутков между группами настроения стоит перед жителем: счастливые, довольные,
     * недовольные и развлекатели рисуются кучками. Пустые группы промежутка не дают.
     */
    public static int gapsBefore(MapSnapshot map, int city, int citizen) {
        int[] groups = {map.cityHappy(city), map.cityContent(city), map.cityUnhappy(city),
                map.cityEntertainers(city), map.cityResisters(city)};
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
     * Рисует лицо жителя.
     *
     * @param mood {@link #HAPPY}, {@link #CONTENT}, {@link #UNHAPPY}, {@link #RESISTER} или {@link #ENTERTAINER}
     * @param size сторона картинки на экране
     */
    public void draw(SpriteBatch batch, int mood, float x, float y, float size) {
        Texture texture = mood == ENTERTAINER ? entertainer : this.mood[Math.max(0, Math.min(MOOD_FILE.length - 1, mood))];
        batch.draw(texture, x, y, size, size);
    }

    @Override
    public void dispose() {
        for (Texture texture : mood) {
            texture.dispose();
        }
        entertainer.dispose();
    }
}

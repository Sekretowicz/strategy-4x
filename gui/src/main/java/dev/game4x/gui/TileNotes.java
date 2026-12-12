package dev.game4x.gui;

import java.util.ArrayList;
import java.util.List;

/**
 * Уведомления, привязанные к клетке карты, как в оригинале: «юнит уже ходил», беспорядки в городе, праздник и всё остальное,
 * что случается в определённом месте. Уведомление висит {@link #SECONDS} и гаснет за {@link #FADE}; на клетке оно одно —
 * новое заменяет прежнее.
 *
 * <p>Где клетка на экране (в том числе во всех повторах замкнутой карты), знает оболочка: каждый кадр она зовёт
 * {@link #beginFrame}, затем {@link #place} для каждого видимого повтора и {@link #paint}. Размер плашки в точках экрана
 * постоянный при любом масштабе карты.
 */
public final class TileNotes {

    public static final float SECONDS = 3f;
    public static final float FADE = 0.5f;

    /** Живое уведомление: клетка, текст, сколько осталось и прозрачность сейчас. */
    public record Active(int tile, String text, float alpha) {
    }

    private static final class Entry {
        final int tile;
        String text;
        float left;

        Entry(int tile, String text) {
            this.tile = tile;
            this.text = text;
            this.left = SECONDS;
        }
    }

    private final List<Entry> entries = new ArrayList<>();
    private final List<Notification> placed = new ArrayList<>();

    /** Показывает уведомление над клеткой; прежнее уведомление этой клетки заменяется. */
    public void show(int tile, String text) {
        for (Entry entry : entries) {
            if (entry.tile == tile) {
                entry.text = text;
                entry.left = SECONDS;
                return;
            }
        }
        entries.add(new Entry(tile, text));
    }

    /** Снимает уведомление клетки, если оно есть. */
    public void hide(int tile) {
        for (Entry entry : entries) {
            if (entry.tile == tile) {
                entry.left = 0;
            }
        }
    }

    public void clear() {
        entries.clear();
        placed.clear();
    }

    /** Время идёт: погасшие уведомления уходят. */
    public void update(float seconds) {
        for (Entry entry : entries) {
            entry.left -= seconds;
        }
        entries.removeIf(entry -> entry.left <= 0);
    }

    /** Живые уведомления в порядке показа. */
    public List<Active> active() {
        List<Active> result = new ArrayList<>(entries.size());
        for (Entry entry : entries) {
            result.add(new Active(entry.tile, entry.text, Math.min(1f, entry.left / FADE)));
        }
        return result;
    }

    /** Начало кадра: места прошлого кадра забыты. */
    public void beginFrame() {
        placed.clear();
    }

    /**
     * Ставит уведомление над точкой экрана: плашка по центру точки, низом на ней. Зовётся для каждого видимого повтора
     * клетки.
     *
     * @param anchorX     середина плашки, точки экрана
     * @param anchorYDown низ плашки, сверху вниз
     * @param metrics     рендер, который измеряет текст
     */
    public void place(Active note, float anchorX, float anchorYDown, Render metrics) {
        float width = metrics.textWidth(TextRole.NOTE, note.text()) + 2 * Notification.PAD_X;
        float height = metrics.capHeight(TextRole.NOTE) + 2 * Notification.PAD_Y + Notification.EXTRA_HEIGHT;
        Notification widget = new Notification(note.text(), note.alpha());
        widget.setBounds(new Rect(anchorX - width / 2, anchorYDown - height, width, height));
        placed.add(widget);
    }

    /** Рисует поставленные в этом кадре уведомления. */
    public void paint(Render render) {
        for (Notification note : placed) {
            note.paintTree(render);
        }
    }
}

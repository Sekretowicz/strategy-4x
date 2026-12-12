package dev.game4x.gui;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Простой виджет: прямоугольник, состояние курсора и дети. Виджеты — данные: их строит общий слой, ввод разбирает он же,
 * рендер видит только то, что нужно для рисования. Координаты прямоугольника — на экране, не относительные.
 */
public abstract class Widget {
    private Rect bounds = Rect.EMPTY;
    private boolean hovered;
    private boolean pressed;
    private final List<Widget> children = new ArrayList<>();

    public Rect bounds() {
        return bounds;
    }

    public void setBounds(Rect bounds) {
        this.bounds = bounds;
    }

    /** Курсор над виджетом. */
    public boolean hovered() {
        return hovered;
    }

    /** Курсор над виджетом и левая кнопка зажата. */
    public boolean pressed() {
        return pressed;
    }

    public void setState(boolean hovered, boolean pressed) {
        this.hovered = hovered;
        this.pressed = pressed;
    }

    public List<Widget> children() {
        return Collections.unmodifiableList(children);
    }

    public <T extends Widget> T add(T child) {
        children.add(child);
        return child;
    }

    /** Рисует только этот виджет: двойная диспетчеризация по виду виджета. */
    protected abstract void paint(Render render);

    /** Рисует виджет, затем его детей по порядку. */
    public final void paintTree(Render render) {
        paint(render);
        for (Widget child : children) {
            child.paintTree(render);
        }
    }

    /** Первый потомок указанного вида (прямой ребёнок), если есть. */
    public <T extends Widget> T child(Class<T> kind) {
        for (Widget child : children) {
            if (kind.isInstance(child)) {
                return kind.cast(child);
            }
        }
        return null;
    }
}

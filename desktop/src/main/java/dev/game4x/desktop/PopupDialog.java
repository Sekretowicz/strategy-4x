package dev.game4x.desktop;

import dev.game4x.gui.FrameInput;
import dev.game4x.gui.Popup;
import dev.game4x.gui.PopupScreen;
import dev.game4x.gui.Render;
import dev.game4x.gui.UiAction;
import dev.game4x.civ3render.SoundPlayer;

import java.util.ArrayDeque;

/**
 * Очередь всплывающих окон и ответы на них: окно показывает общий {@link PopupScreen}, здесь — какое окно следующее, кому
 * сообщить о закрытии и звуки. Забирает весь ввод, пока открыто хоть одно окно.
 */
final class PopupDialog {
    /** Кому сообщить, что окно закрыто; выбранное читается из самого {@link Popup}. */
    interface Answer {
        /** @param ok игрок согласился (кнопка с кругом, Enter), а не отказался (крестик, Esc) */
        void closed(Popup popup, boolean ok);
    }

    private final PopupScreen screen = new PopupScreen();
    private final ArrayDeque<Popup> waiting = new ArrayDeque<>();
    private final ArrayDeque<Answer> waitingAnswers = new ArrayDeque<>();
    private final SoundPlayer sounds;
    private Answer answer;
    private int era;

    PopupDialog(SoundPlayer sounds) {
        this.sounds = sounds;
    }

    /** Показывает окно; если одно уже открыто — после него. */
    void show(Popup shown, Answer whenClosed) {
        if (!screen.isOpen()) {
            screen.show(shown, era);
            answer = whenClosed;
        } else {
            waiting.add(shown);
            waitingAnswers.add(whenClosed);
        }
    }

    /** Окно, о закрытии которого никому знать не нужно. */
    void show(Popup shown) {
        show(shown, (closed, ok) -> { });
    }

    boolean isOpen() {
        return screen.isOpen();
    }

    // ---- Для проверки по кадру

    void openChoice(int choice) {
        screen.openChoice(choice);
    }

    void choose(int item) {
        Popup shown = screen.popup();
        if (shown != null && item >= 0 && item < shown.items.size()) {
            shown.activeItem = item;
            close(true);
        }
    }

    void nextTab() {
        screen.nextTab();
    }

    void focus(int field) {
        screen.focus(field);
    }

    void typed(char character) {
        screen.typed(character);
    }

    void step(int direction) {
        screen.step(direction);
    }

    private void close(boolean ok) {
        Popup closed = screen.popup();
        Answer told = answer;
        screen.close();
        Popup next = waiting.poll();
        answer = waitingAnswers.poll();
        if (next != null) {
            screen.show(next, era);
        }
        sounds.ui(ok ? SoundPlayer.CLICK : SoundPlayer.CANCEL);
        told.closed(closed, ok);
    }

    /** Ввод открытого окна; вызывать раз в кадр, пока {@link #isOpen}. */
    void update(FrameInput input, int screenWidth, int screenHeight, Render render, int playerEra) {
        era = playerEra;
        for (UiAction action : screen.update(input, screenWidth, screenHeight, render)) {
            switch (action) {
                case UiAction.PopupClose close -> {
                    close(close.ok());
                    return;
                }
                case UiAction.PlaySound sound -> sounds.ui(SoundPlayer.CLICK);
                default -> { }
            }
        }
    }

    void paint(Render render, int screenWidth, int screenHeight, int playerEra) {
        era = playerEra;
        screen.paint(render, screenWidth, screenHeight, System.currentTimeMillis());
    }
}

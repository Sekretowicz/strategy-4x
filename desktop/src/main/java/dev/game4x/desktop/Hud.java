package dev.game4x.desktop;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.graphics.g2d.GlyphLayout;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.graphics.glutils.ShapeRenderer;
import com.badlogic.gdx.utils.Align;

/**
 * Надписи и кнопки поверх карты: строка режимов вверху справа, сведения о клетке под курсором
 * внизу слева, сведения об открытом городе или выбранном юните внизу посередине. Как и панель
 * генератора — простейший интерфейс без библиотеки виджетов.
 *
 * <p>У кнопок «Unit» и «Player» есть выпадающий список ({@link #openMenu}): он раскладывается
 * в несколько столбцов, чтобы сотня типов юнитов поместилась без прокрутки.
 */
final class Hud {

    /** Что делает щелчок по карте. */
    enum Mode {
        /** Игра: выбирать юнитов, водить их, открывать города. */
        PLAY,
        /** Редактор: щелчок основывает город активного игрока. */
        CITY,
        /** Редактор: щелчок ставит юнита выбранного типа. */
        UNIT
    }

    static final int NO_BUTTON = -1;
    static final int BUTTON_PLAY = 0;
    static final int BUTTON_CITY = 1;
    static final int BUTTON_UNIT = 2;
    static final int BUTTON_PLAYER = 3;
    static final int BUTTON_RESEARCH = 4;
    static final int BUTTON_END_TURN = 5;
    private static final int BUTTONS = 6;

    private static final int MARGIN = 12;
    private static final int BUTTON_W = 156;
    private static final int BUTTON_H = 28;
    private static final int GAP = 6;
    private static final int LINE = 20;
    private static final int PAD = 10;
    private static final Color BACK = new Color(0.06f, 0.08f, 0.11f, 0.88f);
    private static final Color BUTTON = new Color(0.22f, 0.30f, 0.40f, 1f);
    private static final Color BUTTON_ON = new Color(0.36f, 0.52f, 0.30f, 1f);

    private final BitmapFont font;
    private final boolean russian;
    private final GlyphLayout layout = new GlyphLayout();
    /** Все юниты сходили: кнопка конца хода мигает зелёным и зовёт закончить ход. */
    private boolean turnReady;
    private float blink;

    void setTurnReady(boolean ready, float blink) {
        this.turnReady = ready;
        this.blink = blink;
    }

    private static final int ITEM_H = 22;
    private static final int ITEM_W = 168;
    /** Под списком остаётся место для нижних панелей. */
    private static final int MENU_BOTTOM_MARGIN = 150;
    private static final Color ITEM_HOVER = new Color(0.30f, 0.42f, 0.56f, 1f);
    private static final Color ITEM_CURRENT = new Color(0.30f, 0.44f, 0.26f, 1f);
    /** Кнопка, чей список открыт, или {@link #NO_BUTTON}; его строки, цветные метки строк и выбранная сейчас. */
    private int menuButton = NO_BUTTON;
    private String[] menuItems = new String[0];
    private Color[] menuSwatches;
    private int menuCurrent;

    Hud(BitmapFont font, boolean russian) {
        this.font = font;
        this.russian = russian;
    }

    private static int buttonLeft(int button, int screenWidth) {
        return screenWidth - MARGIN - (BUTTONS - button) * BUTTON_W - (BUTTONS - 1 - button) * GAP;
    }

    /**
     * Открывает выпадающий список под кнопкой.
     *
     * @param swatches цвет-метка перед каждой строкой или {@code null}, если метки не нужны
     * @param current  строка, выбранная сейчас: она выделена
     */
    void openMenu(int button, String[] items, Color[] swatches, int current) {
        menuButton = button;
        menuItems = items;
        menuSwatches = swatches;
        menuCurrent = current;
    }

    void closeMenu() {
        menuButton = NO_BUTTON;
    }

    /** Кнопка, чей список сейчас открыт, или {@link #NO_BUTTON}. */
    int menuButton() {
        return menuButton;
    }

    private int menuRows(int screenHeight) {
        int fit = Math.max(1, (screenHeight - MARGIN - BUTTON_H - GAP - MENU_BOTTOM_MARGIN) / ITEM_H);
        return Math.min(fit, Math.max(1, menuItems.length));
    }

    private int menuColumns(int screenHeight) {
        int rows = menuRows(screenHeight);
        return (menuItems.length + rows - 1) / rows;
    }

    /** Левый край списка: правым краем он равняется на свою кнопку, но за левый край окна не уходит. */
    private int menuLeft(int screenWidth, int screenHeight) {
        int width = menuColumns(screenHeight) * ITEM_W;
        return Math.max(MARGIN, buttonLeft(menuButton, screenWidth) + BUTTON_W - width);
    }

    /** Строка открытого списка под точкой экрана ({@code yDown} — от верхнего края) или -1. */
    int menuItemAt(int x, int yDown, int screenWidth, int screenHeight) {
        if (menuButton == NO_BUTTON) {
            return -1;
        }
        int rows = menuRows(screenHeight);
        int column = Math.floorDiv(x - menuLeft(screenWidth, screenHeight), ITEM_W);
        int row = Math.floorDiv(yDown - (MARGIN + BUTTON_H + GAP), ITEM_H);
        int item = column * rows + row;
        return column >= 0 && row >= 0 && row < rows && item < menuItems.length ? item : -1;
    }

    /** Кнопка под точкой экрана ({@code yDown} — от верхнего края) или {@link #NO_BUTTON}. */
    int buttonAt(int x, int yDown, int screenWidth) {
        if (yDown < MARGIN || yDown >= MARGIN + BUTTON_H) {
            return NO_BUTTON;
        }
        for (int button = 0; button < BUTTONS; button++) {
            int left = buttonLeft(button, screenWidth);
            if (x >= left && x < left + BUTTON_W) {
                return button;
            }
        }
        return NO_BUTTON;
    }

    /**
     * @param unitType    тип юнита, который ставит режим редактора
     * @param playerName  название цивилизации активного игрока
     * @param research    что он изучает и сколько ходов осталось
     * @param playerColor цвет активного игрока — им закрашена его кнопка
     * @param tileInfo    строка о клетке под курсором или {@code null}
     * @param details     строки об открытом городе или выбранном юните; пустой массив — ничего
     * @param hover       кнопка под курсором или {@link #NO_BUTTON}: она светлее
     * @param pressed     кнопка, на которой зажата мышь, или {@link #NO_BUTTON}: она темнее и утоплена
     * @param menuHover   строка открытого списка под курсором или -1
     */
    void draw(ShapeRenderer shapes, SpriteBatch batch, int screenWidth, int screenHeight, Mode mode,
              String unitType, String playerName, String research, Color playerColor, int turn, String tileInfo,
              String[] details,
              int hover, int pressed, int menuHover) {
        shapes.getProjectionMatrix().setToOrtho2D(0, 0, screenWidth, screenHeight);
        shapes.updateMatrices();
        batch.getProjectionMatrix().setToOrtho2D(0, 0, screenWidth, screenHeight);
        String[] labels = {
                russian ? "Игра" : "Play",
                russian ? "Основать город" : "Found city",
                (russian ? "Юнит: " : "Unit: ") + unitType,
                playerName,
                research,
                turnReady ? "All moved: End turn " + turn
                        : (russian ? "Конец хода " : "End turn ") + turn,
        };

        int detailsWidth = 0;
        for (String line : details) {
            layout.setText(font, line);
            detailsWidth = Math.max(detailsWidth, (int) layout.width);
        }
        int detailsHeight = details.length * LINE + 2 * PAD - 4;
        int detailsLeft = (screenWidth - detailsWidth) / 2 - PAD;
        int tileWidth = 0;
        if (tileInfo != null) {
            layout.setText(font, tileInfo);
            tileWidth = (int) layout.width + 2 * PAD;
        }

        Gdx.gl.glEnable(GL20.GL_BLEND);
        Gdx.gl.glBlendFunc(GL20.GL_SRC_ALPHA, GL20.GL_ONE_MINUS_SRC_ALPHA);
        shapes.begin(ShapeRenderer.ShapeType.Filled);
        for (int button = 0; button < BUTTONS; button++) {
            boolean on = button == BUTTON_PLAY && mode == Mode.PLAY || button == BUTTON_CITY && mode == Mode.CITY
                    || button == BUTTON_UNIT && mode == Mode.UNIT;
            Color base = button == BUTTON_PLAYER ? playerColor : on ? BUTTON_ON : BUTTON;
            if (button == BUTTON_END_TURN && turnReady) {
                base = new Color(0.25f + 0.2f * blink, 0.55f + 0.2f * blink, 0.25f + 0.1f * blink, 1f);
            }
            boolean down = button == pressed && button == hover;
            float light = down ? 0.7f : button == hover ? 1.3f : 1f;
            // Тень под кнопкой; нажатая кнопка съезжает на неё.
            shapes.setColor(0, 0, 0, 0.5f);
            shapes.rect(buttonLeft(button, screenWidth) + 2, screenHeight - MARGIN - BUTTON_H - 2, BUTTON_W, BUTTON_H);
            shapes.setColor(Math.min(1, base.r * light), Math.min(1, base.g * light), Math.min(1, base.b * light), 1);
            shapes.rect(buttonLeft(button, screenWidth) + (down ? 2 : 0),
                    screenHeight - MARGIN - BUTTON_H - (down ? 2 : 0), BUTTON_W, BUTTON_H);
        }
        shapes.setColor(BACK);
        if (tileInfo != null) {
            shapes.rect(MARGIN, MARGIN, tileWidth, LINE + PAD);
        }
        // Сведения — над строкой о клетке, чтобы длинные строки их не перекрывали.
        int detailsBottom = MARGIN + LINE + PAD + GAP;
        if (details.length > 0) {
            shapes.rect(detailsLeft, detailsBottom, detailsWidth + 2 * PAD, detailsHeight);
        }
        shapes.end();

        batch.begin();
        for (int button = 0; button < BUTTONS; button++) {
            // На цветной кнопке игрока белый текст с тенью читается на любом цвете.
            boolean down = button == pressed && button == hover;
            int left = buttonLeft(button, screenWidth) + (down ? 2 : 0);
            float y = screenHeight - MARGIN - 7 - (down ? 2 : 0);
            if (button == BUTTON_PLAYER) {
                font.setColor(Color.BLACK);
                font.draw(batch, labels[button], left + 1, y - 1, BUTTON_W, Align.center, false);
            }
            font.setColor(Color.WHITE);
            font.draw(batch, labels[button], left, y, BUTTON_W, Align.center, false);
        }
        if (tileInfo != null) {
            font.setColor(0.85f, 0.9f, 0.85f, 1);
            font.draw(batch, tileInfo, MARGIN + PAD, MARGIN + LINE + 2);
        }
        for (int i = 0; i < details.length; i++) {
            font.setColor(i == 0 ? Color.WHITE : new Color(0.8f, 0.86f, 0.8f, 1));
            font.draw(batch, details[i], detailsLeft + PAD, detailsBottom + detailsHeight - PAD - i * LINE + 2);
        }
        font.setColor(Color.WHITE);
        batch.end();
        if (menuButton != NO_BUTTON) {
            drawMenu(shapes, batch, screenWidth, screenHeight, menuHover);
        }
    }

    private void drawMenu(ShapeRenderer shapes, SpriteBatch batch, int screenWidth, int screenHeight, int hover) {
        int rows = menuRows(screenHeight);
        int columns = menuColumns(screenHeight);
        int left = menuLeft(screenWidth, screenHeight);
        int top = screenHeight - MARGIN - BUTTON_H - GAP;
        shapes.begin(ShapeRenderer.ShapeType.Filled);
        shapes.setColor(0, 0, 0, 0.5f);
        shapes.rect(left + 3, top - rows * ITEM_H - 3, columns * ITEM_W, rows * ITEM_H);
        shapes.setColor(BACK.r, BACK.g, BACK.b, 0.96f);
        shapes.rect(left, top - rows * ITEM_H, columns * ITEM_W, rows * ITEM_H);
        for (int item = 0; item < menuItems.length; item++) {
            float x = left + item / rows * ITEM_W;
            float y = top - (item % rows + 1) * ITEM_H;
            if (item == hover || item == menuCurrent) {
                shapes.setColor(item == hover ? ITEM_HOVER : ITEM_CURRENT);
                shapes.rect(x + 1, y, ITEM_W - 2, ITEM_H);
            }
            if (menuSwatches != null) {
                shapes.setColor(menuSwatches[item]);
                shapes.rect(x + 8, y + 5, 12, 12);
            }
        }
        shapes.end();
        batch.begin();
        font.setColor(Color.WHITE);
        float textLeft = menuSwatches != null ? 28 : 10;
        for (int item = 0; item < menuItems.length; item++) {
            font.draw(batch, menuItems[item], left + item / rows * ITEM_W + textLeft,
                    top - item % rows * ITEM_H - 5, ITEM_W - textLeft - 4, Align.left, false);
        }
        batch.end();
    }
}

package dev.game4x.gui;

import dev.game4x.core.view.MapSnapshot;

import java.util.ArrayList;
import java.util.List;

/**
 * Сведения о клетке по правому щелчку: окно у самой клетки, превью клетки, две строки слева (рельеф, ресурс), две справа
 * (урожай, щиты) и крестик. Раскладка и содержание — как в Civ3 (решение пользователя: раскладка Civ3 — эталон для всех
 * рендеров), размеры в точках листа оригинала 256×173; места текста и крестика сняты со снимка оригинала 1024×768.
 *
 * <p>Окно встаёт так, что ромб клетки на нём ложится на клетку карты, по которой щёлкнули ({@link #place}); закрывают его
 * крестик, Esc, Enter или щелчок мимо окна ({@link #update}). Рисуют рендеры по дереву виджетов ({@link #paint}).
 */
public final class TileInfoScreen {

    public static final int W = 256;
    public static final int H = 173;
    /** Середина ромба клетки в окне от левого верхнего угла. */
    private static final int DIAMOND_X = 128;
    private static final int DIAMOND_Y = 54;
    /** Вставка вокруг ромба: левый край, верх, ширина, высота. */
    private static final int[] PREVIEW = {64, 19, 128, 70};
    /** Панель текста: левый столбец — у края, правый — посередине своей половины; верх двух строк. */
    private static final int TEXT_LEFT = 30;
    private static final int TEXT_LEFT_WIDTH = 100;
    private static final int TEXT_RIGHT_CENTER = 145;
    private static final int TEXT_RIGHT_WIDTH = 120;
    private static final int[] ROW_TOP = {109, 136};
    private static final int ROW_HEIGHT = 20;
    /** Крестик: место на окне и размер. */
    private static final int CLOSE_X = 232;
    private static final int CLOSE_Y = 10;
    private static final int CLOSE_W = 15;
    private static final int CLOSE_H = 19;

    private final Window window = new Window(WindowKind.TILE_INFO);
    private final TilePreview preview = window.add(new TilePreview());
    private final Label[] leftLabels = new Label[ROW_TOP.length];
    private final Label[] rightLabels = new Label[ROW_TOP.length];
    private final Button close = new Button(ButtonKind.CLOSE);
    private int tile = -1;
    private boolean placed;

    public TileInfoScreen() {
        for (int i = 0; i < ROW_TOP.length; i++) {
            leftLabels[i] = window.add(new Label(TextRole.PANEL, TextAlign.LEFT, ""));
            rightLabels[i] = window.add(new Label(TextRole.PANEL, TextAlign.CENTER, ""));
        }
        window.add(close);
    }

    /** Строки слева: название рельефа (с покровом, если он есть) и ресурс. */
    public static String[] leftLines(MapSnapshot map, int tile) {
        String name = map.terrainAt(tile).name();
        if (map.reliefAt(tile) != null && map.coverAt(tile) != null) {
            name = map.coverAt(tile).name() + " (" + map.reliefAt(tile).name() + ")";
        }
        return map.resourceAt(tile) != null ? new String[] {name, map.resourceAt(tile).name()} : new String[] {name};
    }

    /** Строки справа: урожай и щиты. */
    public static String[] rightLines(MapSnapshot map, int tile) {
        return new String[] {"Food: " + map.cities().tileFood(tile) + "   Gold: " + map.cities().tileCommerce(tile),
                "Shields: " + map.cities().tileShields(tile)};
    }

    /** Открывает окно о клетке; место ему даёт {@link #place}. */
    public void open(MapSnapshot map, int tile) {
        open(tile, leftLines(map, tile), rightLines(map, tile));
    }

    /** То же с готовыми строками (до двух слева и справа). */
    public void open(int tile, String[] left, String[] right) {
        this.tile = tile;
        placed = false;
        for (int i = 0; i < ROW_TOP.length; i++) {
            leftLabels[i].setText(i < left.length ? left[i] : "");
            rightLabels[i].setText(i < right.length ? right[i] : "");
        }
    }

    /**
     * Ставит окно на место: ромб окна — на клетку, окно — целиком на экране. Зовётся на первом кадре после {@link #open},
     * когда камера уже на месте.
     *
     * @param tileX     середина клетки на экране, точки GUI
     * @param tileYDown то же по вертикали, сверху вниз
     */
    public void place(float tileX, float tileYDown, int screenWidth, int screenHeight) {
        placed = true;
        float left = Math.max(0, Math.min(Math.round(tileX - DIAMOND_X), screenWidth - W));
        float top = Math.max(0, Math.min(Math.round(tileYDown - DIAMOND_Y), screenHeight - H));
        window.setBounds(new Rect(left, top, W, H));
        preview.setBounds(new Rect(left + PREVIEW[0], top + PREVIEW[1], PREVIEW[2], PREVIEW[3]));
        preview.set(tile, left + DIAMOND_X, top + DIAMOND_Y);
        for (int i = 0; i < ROW_TOP.length; i++) {
            leftLabels[i].setBounds(new Rect(left + TEXT_LEFT, top + ROW_TOP[i], TEXT_LEFT_WIDTH, ROW_HEIGHT));
            rightLabels[i].setBounds(new Rect(left + TEXT_RIGHT_CENTER - TEXT_RIGHT_WIDTH / 2f, top + ROW_TOP[i],
                    TEXT_RIGHT_WIDTH, ROW_HEIGHT));
        }
        close.setBounds(new Rect(left + CLOSE_X, top + CLOSE_Y, CLOSE_W, CLOSE_H));
    }

    public boolean isOpen() {
        return tile >= 0;
    }

    /** Поставлено ли окно на место после открытия. */
    public boolean placed() {
        return placed;
    }

    /** Клетка, о которой окно; -1 — окно закрыто. */
    public int tile() {
        return tile;
    }

    public void close() {
        tile = -1;
        placed = false;
    }

    public Rect bounds() {
        return window.bounds();
    }

    /**
     * Разбирает ввод кадра: наведение на крестик, закрытие. Нажатия считаются только после {@link #place}: до того окна
     * на экране нет, а Esc и Enter закрывают его всегда.
     *
     * @return что просит окно у оболочки; пусто — ничего
     */
    public List<UiAction> update(FrameInput input) {
        List<UiAction> actions = new ArrayList<>();
        if (!isOpen()) {
            return actions;
        }
        boolean onClose = false;
        boolean outside = false;
        if (placed) {
            boolean hover = close.bounds().contains(input.mouseX(), input.mouseY());
            close.setState(hover, hover && input.leftDown());
            onClose = input.leftReleased() && hover;
            outside = (input.leftJustDown() || input.rightJustDown())
                    && !window.bounds().contains(input.mouseX(), input.mouseY());
        }
        if (input.escape() || input.enter() || onClose || outside) {
            if (onClose) {
                actions.add(new UiAction.PlaySound(UiSound.CLICK));
            }
            close();
            actions.add(new UiAction.Closed(true));
        }
        return actions;
    }

    /** Рисует окно рендером; закрытое и ещё не поставленное на место не рисуется. */
    public void paint(Render render) {
        if (isOpen() && placed) {
            window.paintTree(render);
        }
    }
}

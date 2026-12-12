package dev.game4x.civ3render;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.graphics.glutils.ShapeRenderer;
import com.badlogic.gdx.utils.Align;
import com.badlogic.gdx.utils.Disposable;
import dev.game4x.assets.RgbaImage;
import dev.game4x.assets.civ3.Civ3Install;
import dev.game4x.gui.Button;
import dev.game4x.gui.Commands;
import dev.game4x.gui.ConsoleScreen;
import dev.game4x.gui.Label;
import dev.game4x.gui.MinimapFrame;
import dev.game4x.gui.Panel;
import dev.game4x.gui.PanelKind;
import dev.game4x.gui.Rect;

import java.util.Optional;

/**
 * Нижняя панель Civ3 из её же графики ({@code Art/interface}): рамки, золотые кнопки команд, кнопки над правой панелью, квадратные
 * D и E, кнопки меню, конец хода. Раскладку даёт общий слой {@code gui} ({@link ConsoleScreen}); здесь только листы, вырезки
 * в них и рисование. Каждый метод возвращает {@code false}, если нужного листа нет: тогда вызывающий рисует запасной вид кодом.
 */
final class Civ3ConsolePainter implements Disposable {

    /**
     * Где кнопка команды лежит в листе кнопок: столбец и строка; у конца хода своя картинка.
     * Раскладка — листа из Conquests (он перекрывает лист базовой игры, а устроен иначе).
     */
    private static final int[][] COMMAND_CELL = {{0, 0}, {1, 0}, {3, 0}, {5, 2}, {0, 0}, {6, 2}, {1, 3}, {2, 3},
            {2, 0}, {6, 0}, {4, 0}, {2, 1}, {0, 4}, {0, 3}, {5, 5}, {4, 2}, {7, 2}, {6, 5}, {6, 4}, {5, 0}, {5, 4}, {7, 4}, {0, 5},
            {3, 3}, {4, 3},
            // 25..34 — кнопки над панелью и на её колонне, у них свои листы.
            null, null, null, null, null, null, null, null, null, null,
            {7, 1}};

    /**
     * Кнопки над правой панелью: вырезка в листе {@code x_cycle button *.PCX} (столбец и строка в точках листа; кнопки 29×28 —
     * столбцы 0 и 29, ряды 0, 28 и 56; стрелки 15×28 — столбец 58: вправо в первом ряду, влево во втором). Левый край, верх и ширину
     * кнопок даёт общий слой.
     */
    private static final int[][] CYCLE_CELLS = {{58, 28}, {0, 28}, {58, 0}, {0, 0}, {29, 0}, {58, 28}, {0, 56}, {58, 0}};
    /** Вырезки кнопок в листе {@code menuButtons.pcx}: столбцы и строки состояний (обычная, под курсором, нажатая). */
    private static final int[] MENU_CELL_X = {1, 37, 74};
    private static final int[] MENU_CELL_Y = {1, 61, 120};
    private static final Color INK = new Color(0.22f, 0.15f, 0.07f, 1);

    private final Optional<Texture> leftBox;
    private final Optional<Texture> rightBox;
    private final Optional<Texture> buttons;
    private final Optional<Texture> buttonsHover;
    private final Optional<Texture> menuButtons;
    private final Optional<Texture> buttonsPressed;
    private final Optional<Texture> nextTurn;
    private final Optional<Texture> console;
    /** Лист кнопок над правой панелью в трёх состояниях: обычном, под курсором, нажатом. */
    private final Optional<Texture>[] cycle;
    private final SpriteBatch batch;
    private final ShapeRenderer shapes;
    private final BitmapFont font;

    Civ3ConsolePainter(Optional<Civ3Install> civ3, SpriteBatch batch, ShapeRenderer shapes, BitmapFont font) {
        this.leftBox = masked(civ3, "Art/interface/box left color.pcx", "Art/interface/box left alpha.pcx");
        this.rightBox = masked(civ3, "Art/interface/box right color.pcx", "Art/interface/box right alpha.pcx");
        this.menuButtons = masked(civ3, "Art/interface/menuButtons.pcx", "Art/interface/menuButtonsAlpha.pcx");
        this.buttons = masked(civ3, "Art/interface/NormButtons.PCX", null);
        this.buttonsHover = masked(civ3, "Art/interface/rolloverbuttons.PCX", null);
        this.buttonsPressed = masked(civ3, "Art/interface/highlightedbuttons.PCX", null);
        this.nextTurn = masked(civ3, "Art/interface/nextturn states color.pcx",
                "Art/interface/nextturn states alpha.pcx");
        this.console = masked(civ3, "Art/interface/consoleButtons.pcx", null);
        @SuppressWarnings("unchecked")
        Optional<Texture>[] sheets = new Optional[] {
                cycleSheet(civ3, "Art/interface/x_cycle button normal.PCX"),
                cycleSheet(civ3, "Art/interface/x_cycle button rollover.PCX"),
                cycleSheet(civ3, "Art/interface/x_cycle button select.PCX")};
        this.cycle = sheets;
        this.batch = batch;
        this.shapes = shapes;
        this.font = font;
    }

    /**
     * Картинка с прозрачностью из отдельного листа-маски: чем светлее точка маски, тем плотнее точка
     * картинки. Без маски прозрачны только «прозрачные» цвета палитры.
     */
    private static Optional<Texture> masked(Optional<Civ3Install> civ3, String colorPath, String alphaPath) {
        Optional<RgbaImage> color = civ3.flatMap(install -> install.art(colorPath));
        if (color.isEmpty()) {
            return Optional.empty();
        }
        Optional<RgbaImage> alpha = alphaPath == null ? Optional.empty() : civ3.flatMap(install -> install.art(alphaPath));
        RgbaImage image = color.get();
        if (alpha.isEmpty() || alpha.get().width() != image.width() || alpha.get().height() != image.height()) {
            return Optional.of(Civ3TerrainRenderer.toTexture(image));
        }
        int[] pixels = image.argb().clone();
        int[] mask = alpha.get().argb();
        for (int i = 0; i < pixels.length; i++) {
            int opacity = mask[i] >>> 24 == 0 ? 0 : mask[i] >> 8 & 0xFF;
            pixels[i] = opacity << 24 | pixels[i] & 0xFFFFFF;
        }
        return Optional.of(Civ3TerrainRenderer.toTexture(new RgbaImage(image.width(), image.height(), pixels)));
    }

    /**
     * Лист кнопок над правой панелью: прозрачность — из общей маски {@code x_cycle button alpha.PCX} (она 128×128, а
     * обычный лист больше: на нём ещё нарисована разметка — за маской всё прозрачно).
     */
    private static Optional<Texture> cycleSheet(Optional<Civ3Install> civ3, String colorPath) {
        Optional<RgbaImage> color = civ3.flatMap(install -> install.art(colorPath));
        Optional<RgbaImage> alpha = civ3.flatMap(install -> install.art("Art/interface/x_cycle button alpha.PCX"));
        if (color.isEmpty() || alpha.isEmpty()) {
            return Optional.empty();
        }
        RgbaImage image = color.get();
        RgbaImage mask = alpha.get();
        int width = Math.min(image.width(), mask.width());
        int height = Math.min(image.height(), mask.height());
        int[] pixels = new int[width * height];
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int bright = mask.argb()[y * mask.width() + x] >> 8 & 0xFF;
                pixels[y * width + x] = bright << 24 | image.argb()[y * image.width() + x] & 0xFFFFFF;
            }
        }
        return Optional.of(Civ3TerrainRenderer.toTexture(new RgbaImage(width, height, pixels)));
    }

    private void project(int width, int height) {
        batch.getProjectionMatrix().setToOrtho2D(0, 0, width, height);
        Gdx.gl.glEnable(GL20.GL_BLEND);
        Gdx.gl.glBlendFunc(GL20.GL_SRC_ALPHA, GL20.GL_ONE_MINUS_SRC_ALPHA);
    }

    /** Есть ли листы обеих рамок панели: без них вся панель рисуется запасным видом. */
    boolean hasPanels() {
        return leftBox.isPresent() && rightBox.isPresent();
    }

    /** Рамка панели листом оригинала, у левого нижнего (правого нижнего) угла окна. */
    boolean panel(Panel panel, int width, int height) {
        Optional<Texture> sheet = panel.kind() == PanelKind.CONSOLE_LEFT ? leftBox : rightBox;
        if (sheet.isEmpty()) {
            return false;
        }
        Rect bounds = panel.bounds();
        project(width, height);
        batch.begin();
        batch.setColor(Color.WHITE);
        batch.draw(sheet.get(), bounds.x(), height - bounds.bottom());
        batch.end();
        return true;
    }

    /** Кнопка любого вида; {@code false}, если её листа нет. */
    boolean button(Button button, int width, int height) {
        Rect bounds = button.bounds();
        float left = bounds.x();
        float bottom = height - bounds.bottom();
        boolean hover = button.hovered();
        boolean pressed = button.pressed();
        switch (button.kind()) {
            case END_TURN -> {
                if (nextTurn.isEmpty()) {
                    return false;
                }
                // Три состояния кнопки в листе: обычное, под курсором и нажатое. Обычная уже нарисована в левом верхнем углу
                // листа панели — состояние кладётся точно на неё, иначе кнопка двоится. Когда всем юнитам уже нечем ходить,
                // кнопка мигает, зовя закончить ход.
                int state = pressed && hover ? 2 : hover ? 1 : button.pulsing() && button.pulse() > 0.5f ? 1 : 0;
                project(width, height);
                batch.begin();
                batch.setColor(Color.WHITE);
                batch.draw(nextTurn.get(), left, bottom, ConsoleScreen.TURN_W, ConsoleScreen.TURN_H,
                        state * ConsoleScreen.TURN_W, 0, ConsoleScreen.TURN_W, ConsoleScreen.TURN_H, false, false);
                batch.end();
                return true;
            }
            case CYCLE -> {
                if (cycle[0].isEmpty()) {
                    return false;
                }
                int index = button.command() - Commands.COMMAND_CITY_PREV;
                int state = !hover ? 0 : pressed ? 2 : 1;
                Texture sheet = cycle[state].orElse(cycle[0].get());
                project(width, height);
                batch.begin();
                batch.setColor(Color.WHITE);
                batch.draw(sheet, left, bottom, bounds.width(), ConsoleScreen.CYCLE_H, CYCLE_CELLS[index][0],
                        CYCLE_CELLS[index][1], (int) bounds.width(), ConsoleScreen.CYCLE_H, false, false);
                batch.end();
                return true;
            }
            case CONSOLE -> {
                if (console.isEmpty()) {
                    return false;
                }
                // Как в оригинале: под курсором кнопка оранжевая, нажатая (и пока открыто её окно) — голубая.
                int state = button.highlighted() || pressed && hover ? 2 : hover ? 1 : 0;
                project(width, height);
                batch.begin();
                batch.setColor(Color.WHITE);
                batch.draw(console.get(), left, bottom, ConsoleScreen.CONSOLE_SIZE, ConsoleScreen.CONSOLE_SIZE,
                        1 + state * 16, 1, ConsoleScreen.CONSOLE_SIZE, ConsoleScreen.CONSOLE_SIZE, false, false);
                font.setColor(Color.BLACK);
                font.draw(batch, button.text(), left, bottom + ConsoleScreen.CONSOLE_SIZE - 1,
                        ConsoleScreen.CONSOLE_SIZE, Align.center, false);
                font.setColor(Color.WHITE);
                batch.end();
                return true;
            }
            case COMMAND -> {
                int[] cell = button.command() >= 0 && button.command() < COMMAND_CELL.length
                        ? COMMAND_CELL[button.command()] : null;
                if (buttons.isEmpty() || cell == null) {
                    return false;
                }
                // Как в оригинале, у кнопки три листа: обычный, под курсором и нажатый.
                Texture sheet = hover && pressed && buttonsPressed.isPresent() ? buttonsPressed.get()
                        : hover && buttonsHover.isPresent() ? buttonsHover.get() : buttons.get();
                project(width, height);
                batch.begin();
                batch.setColor(Color.WHITE);
                batch.draw(sheet, left, bottom, ConsoleScreen.BUTTON, ConsoleScreen.BUTTON,
                        cell[0] * ConsoleScreen.BUTTON, cell[1] * ConsoleScreen.BUTTON, ConsoleScreen.BUTTON,
                        ConsoleScreen.BUTTON, false, false);
                batch.end();
                return true;
            }
            case MENU -> {
                if (menuButtons.isEmpty()) {
                    return false;
                }
                int state = !hover ? 0 : pressed ? 2 : 1;
                project(width, height);
                batch.begin();
                batch.setColor(Color.WHITE);
                batch.draw(menuButtons.get(), left, bottom, ConsoleScreen.MENU_SIZE, ConsoleScreen.MENU_SIZE,
                        MENU_CELL_X[button.command()], MENU_CELL_Y[state], ConsoleScreen.MENU_SIZE,
                        ConsoleScreen.MENU_SIZE, false, false);
                batch.end();
                return true;
            }
            default -> {
                return false;
            }
        }
    }

    /** Мини-карта: картинка поверх рамки (в оригинале — в окне внутри левой рамки). */
    void minimap(Rect bounds, Texture image, int width, int height) {
        if (image == null) {
            return;
        }
        project(width, height);
        batch.begin();
        batch.setColor(Color.WHITE);
        batch.draw(image, bounds.x(), height - bounds.bottom(), bounds.width(), bounds.height());
        batch.end();
    }

    /** Строка сведений на пергаментной панели: тёмно-коричневыми чернилами. */
    void infoLine(Label label, int width, int height) {
        Rect bounds = label.bounds();
        project(width, height);
        batch.begin();
        font.setColor(INK);
        font.draw(batch, label.text(), bounds.x(), height - bounds.y(), bounds.width(), Align.left, false);
        font.setColor(Color.WHITE);
        batch.end();
    }

    /** Рамка камеры на мини-карте. */
    void minimapFrame(MinimapFrame frame, int width, int height) {
        Rect bounds = frame.bounds();
        float bx = bounds.x();
        float by = height - bounds.bottom();
        float x0 = bx + bounds.width() * clamp(frame.left());
        float x1 = bx + bounds.width() * clamp(frame.right());
        float y0 = by + bounds.height() * (1 - clamp(frame.bottom()));
        float y1 = by + bounds.height() * (1 - clamp(frame.top()));
        shapes.getProjectionMatrix().setToOrtho2D(0, 0, width, height);
        shapes.updateMatrices();
        shapes.begin(ShapeRenderer.ShapeType.Line);
        shapes.setColor(Color.WHITE);
        shapes.rect(x0, y0, x1 - x0, y1 - y0);
        shapes.end();
    }

    private static float clamp(float fraction) {
        return Math.max(0, Math.min(1, fraction));
    }

    @Override
    public void dispose() {
        leftBox.ifPresent(Texture::dispose);
        rightBox.ifPresent(Texture::dispose);
        buttons.ifPresent(Texture::dispose);
        buttonsHover.ifPresent(Texture::dispose);
        menuButtons.ifPresent(Texture::dispose);
        buttonsPressed.ifPresent(Texture::dispose);
        nextTurn.ifPresent(Texture::dispose);
        console.ifPresent(Texture::dispose);
        for (Optional<Texture> sheet : cycle) {
            sheet.ifPresent(Texture::dispose);
        }
    }
}

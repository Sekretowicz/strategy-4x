package dev.game4x.renderproc;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.graphics.g2d.GlyphLayout;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.graphics.glutils.ShapeRenderer;
import com.badlogic.gdx.utils.Align;
import dev.game4x.core.grid.GridTopology;
import dev.game4x.gui.Advisor;
import dev.game4x.gui.AdvisorFace;
import dev.game4x.gui.Picture;
import dev.game4x.gui.RowKind;
import dev.game4x.gui.Slider;
import dev.game4x.rendercommon.PlainAdvisorPainter;
import dev.game4x.rendercommon.PlainCityPainter;
import dev.game4x.rendercommon.PlainPopupPainter;
import dev.game4x.gui.Button;
import dev.game4x.gui.Checkbox;
import dev.game4x.gui.Row;
import dev.game4x.rendercommon.PlainEspionagePainter;
import dev.game4x.gui.ButtonKind;
import dev.game4x.gui.DropdownList;
import dev.game4x.gui.Icon;
import dev.game4x.gui.Label;
import dev.game4x.gui.Menu;
import dev.game4x.gui.Minimap;
import dev.game4x.gui.MinimapFrame;
import dev.game4x.gui.Notification;
import dev.game4x.gui.Panel;
import dev.game4x.gui.PanelKind;
import dev.game4x.gui.Portrait;
import dev.game4x.gui.Rect;
import dev.game4x.gui.Render;
import dev.game4x.gui.TextAlign;
import dev.game4x.gui.TextRole;
import dev.game4x.gui.TilePreview;
import dev.game4x.gui.UiSound;
import dev.game4x.gui.Window;
import dev.game4x.gui.WindowKind;
import dev.game4x.rendercommon.MinimapImage;
import dev.game4x.rendercommon.PlainConsolePainter;
import dev.game4x.rendercommon.PlainDialogPainter;
import dev.game4x.rendercommon.PlainPainter;
import dev.game4x.rendercommon.PreviewViewport;
import dev.game4x.rendercommon.Projection;

/**
 * Собственный рендер GUI без Civ3: реализация {@link Render}, которая рисует окна кодом (рамки, заливки, значки) по той же
 * раскладке, что общий слой {@code gui} берёт у Civ3 (решение пользователя: раскладка Civ3 — эталон). Картинок оригинала не читает.
 *
 * <p>Превью клетки рисует слой карты собственного рендера ({@link ProcTerrainRenderer}); оболочка отдаёт его через
 * {@link #bindMap}, когда карта (пере)создана.
 */
public final class ProcRender implements Render {
    private static final Color EDGE = new Color(0.45f, 0.55f, 0.7f, 1f);
    private static final Color BACK = new Color(0.07f, 0.09f, 0.13f, 0.97f);
    private static final Color INSET = new Color(0.02f, 0.03f, 0.05f, 1f);
    private static final Color PANEL = new Color(0.86f, 0.87f, 0.9f, 1f);
    private static final Color INK = new Color(0.08f, 0.09f, 0.12f, 1f);
    private static final Color CLOSE_IDLE = new Color(0.8f, 0.5f, 0.15f, 1f);
    private static final Color CLOSE_PRESSED = new Color(1f, 0.85f, 0.4f, 1f);
    /** Светлая панель текста внутри окна 256×173: отступ от краёв и высота снизу (как на листе оригинала). */
    private static final float PANEL_MARGIN = 14;
    private static final float PANEL_BOTTOM = 13;
    private static final float PANEL_HEIGHT = 62;
    private static final float PANEL_TEXT_SCALE = 0.8f;

    private final SpriteBatch batch;
    private final ShapeRenderer shapes;
    /** Шрифт обычного текста окон и мелкий (текст на светлой панели). */
    private final BitmapFont font;
    private final BitmapFont smallFont;
    private final PlainPainter plain;
    private final PlainConsolePainter console;
    private final PlainDialogPainter dialog;
    private final PlainEspionagePainter espionage;
    private final PlainAdvisorPainter advisors;
    private boolean cityActive;
    private final PlainPopupPainter popup;
    private final PlainCityPainter city;
    private MinimapImage minimapImage;
    private final PreviewViewport preview = new PreviewViewport();
    private final GlyphLayout layout = new GlyphLayout();
    private Projection iso;
    private GridTopology grid;
    private ProcTerrainRenderer terrain;
    private int width;
    private int height;

    public ProcRender(SpriteBatch batch, ShapeRenderer shapes, BitmapFont font, BitmapFont smallFont,
                      ProcSprites sprites) {
        this.batch = batch;
        this.shapes = shapes;
        this.font = font;
        this.smallFont = smallFont;
        this.plain = new PlainPainter(batch, shapes, font, smallFont);
        this.dialog = new PlainDialogPainter(batch, shapes, font);
        this.espionage = new PlainEspionagePainter(batch, shapes, font);
        this.advisors = new PlainAdvisorPainter(batch, shapes, font, smallFont);
        this.popup = new PlainPopupPainter(batch, shapes, font);
        this.city = new PlainCityPainter(batch, shapes, font, smallFont);
        advisors.icons().setSources(sprites::emoji, sprites::unitIcon);
        city.icons().setSources(sprites::emoji, sprites::unitIcon);
        this.console = new PlainConsolePainter(batch, shapes, font, smallFont, command -> {
            String code = ProcCommandIcons.code(command);
            return code == null ? null : sprites.emoji(code);
        });
    }

    /** Подключает слой карты для превью клетки; зовётся при каждом (пере)создании карты. */
    public void bindMap(Projection iso, GridTopology grid, ProcTerrainRenderer terrain) {
        this.iso = iso;
        this.grid = grid;
        this.terrain = terrain;
    }

    /** Подключает картинку мини-карты, которую собирает оболочка при каждом снимке мира. */
    public void bindMinimap(MinimapImage minimapImage) {
        this.minimapImage = minimapImage;
    }

    @Override
    public void begin(int width, int height) {
        this.width = width;
        this.height = height;
    }

    @Override
    public void end() {
    }

    @Override
    public void paint(Window window) {
        if (window.kind() == WindowKind.POPUP) {
            popup.window(window, width, height);
            return;
        }
        cityActive = window.kind() == WindowKind.CITY;
        if (window.kind() == WindowKind.CITY) {
            city.window(window, width, height);
            return;
        }
        if (window.kind() == WindowKind.ADVISOR) {
            advisors.window(window, width, height);
            return;
        }
        if (window.kind() == WindowKind.ESPIONAGE) {
            espionage.window(window, width, height);
            return;
        }
        if (window.kind() != WindowKind.TILE_INFO) {
            dialog.window(window, width, height);
            return;
        }
        Rect bounds = window.bounds();
        TilePreview tile = window.child(TilePreview.class);
        Gdx.gl.glEnable(GL20.GL_BLEND);
        Gdx.gl.glBlendFunc(GL20.GL_SRC_ALPHA, GL20.GL_ONE_MINUS_SRC_ALPHA);
        beginShapes();
        shapes.setColor(EDGE);
        rect(bounds.x() - 2, bounds.y() - 2, bounds.width() + 4, bounds.height() + 4);
        shapes.setColor(BACK);
        rect(bounds.x(), bounds.y(), bounds.width(), bounds.height());
        if (tile != null) {
            shapes.setColor(INSET);
            rect(tile.bounds().x(), tile.bounds().y(), tile.bounds().width(), tile.bounds().height());
        }
        shapes.setColor(PANEL);
        rect(bounds.x() + PANEL_MARGIN, bounds.bottom() - PANEL_BOTTOM - PANEL_HEIGHT,
                bounds.width() - 2 * PANEL_MARGIN, PANEL_HEIGHT);
        shapes.end();
        if (terrain != null && tile != null && tile.tile() >= 0) {
            int x = grid.x(tile.tile());
            int y = grid.y(tile.tile());
            // Клетка видна в ромбе вставки: рельеф и дороги — под маской, соседние клетки она закрывает.
            preview.draw(batch, iso, x, y, tile.bounds(), tile.centerX(), tile.centerY(), width, height, camera -> {
                terrain.drawGround(batch, camera, 0, 0);
                batch.end();
                shapes.setProjectionMatrix(camera.combined);
                shapes.begin(ShapeRenderer.ShapeType.Filled);
                terrain.drawRoads(shapes, camera, 0, 0);
                shapes.end();
                batch.begin();
            });
            maskAroundDiamond(tile);
        }
    }

    /** Закрашивает вставку вокруг ромба клетки: сквозь «ромбовое окно» видна только сама клетка. */
    private void maskAroundDiamond(TilePreview tile) {
        Rect inset = tile.bounds();
        float hw = iso.halfW();
        float hh = iso.halfH();
        float cx = tile.centerX();
        float cy = tile.centerY();
        float left = inset.x();
        float right = inset.right();
        float top = inset.y();
        float bottom = inset.bottom();
        beginShapes();
        shapes.setColor(INSET);
        // Выше и ниже ромба — по две выпуклые части (вершина ромба посередине вогнута, поэтому делим по вертикали).
        triangle(left, top, cx, top, cx, cy - hh);
        triangle(left, top, cx, cy - hh, left, cy);
        triangle(cx, top, right, top, right, cy);
        triangle(cx, top, right, cy, cx, cy - hh);
        triangle(left, bottom, cx, bottom, cx, cy + hh);
        triangle(left, bottom, cx, cy + hh, left, cy);
        triangle(cx, bottom, right, bottom, right, cy);
        triangle(cx, bottom, right, cy, cx, cy + hh);
        shapes.end();
        // Края ромба вставки не шире окна листа: полосы слева и справа от вершин ромба.
        beginShapes();
        shapes.setColor(INSET);
        rect(left, cy - hh, Math.max(0, cx - hw - left), 2 * hh);
        rect(cx + hw, cy - hh, Math.max(0, right - cx - hw), 2 * hh);
        shapes.end();
    }

    @Override
    public void paint(TilePreview tile) {
        if (terrain == null || tile.tile() < 0) {
            return;
        }
        int x = grid.x(tile.tile());
        int y = grid.y(tile.tile());
        // Надстройки (горы, лес) выше ромба: рисуются поверх маски, в пределах вставки.
        preview.draw(batch, iso, x, y, tile.bounds(), tile.centerX(), tile.centerY(), width, height,
                camera -> terrain.drawObjects(batch, camera, 0, 0));
    }

    @Override
    public void paint(Label label) {
        switch (label.role()) {
            case CONSOLE -> console.infoLine(label, width, height);
            case TOOLTIP -> plain.tooltip(label, width, height);
            case POPUP, POPUP_TITLE -> popup.label(label, width, height);
            case CITY, CITY_TITLE -> city.label(label, width, height);
            case ADVISOR, ADVISOR_BIG -> advisors.label(label, width, height);
            case SCREEN_TITLE, SCREEN_HEADING, SCREEN_TEXT, SCREEN_NAME, SCREEN_ROW, SCREEN_STATUS ->
                    espionage.label(label, width, height);
            case DIALOG_SPEECH, DIALOG_CHOICE, DIALOG_LINK, DIALOG_HEADING, DIALOG_NOTE, DIALOG_ROW, DIALOG_ADVICE ->
                    dialog.label(label, width, height);
            default -> paintPanelText(label);
        }
    }

    private void paintPanelText(Label label) {
        batch.getProjectionMatrix().setToOrtho2D(0, 0, width, height);
        batch.setProjectionMatrix(batch.getProjectionMatrix());
        batch.begin();
        // Шрифт своего рендера шире шрифта Civ3, а раскладка общая: на светлой панели текст чуть мельче, чтобы столбцы не слипались.
        BitmapFont used = fontFor(label.role());
        float scale = used.getData().scaleX;
        used.getData().setScale(scale * PANEL_TEXT_SCALE);
        used.setColor(INK);
        Rect bounds = label.bounds();
        used.draw(batch, label.text(), bounds.x(), height - bounds.y(), bounds.width(),
                label.align() == TextAlign.CENTER ? Align.center : Align.left, false);
        used.setColor(Color.WHITE);
        used.getData().setScale(scale);
        batch.end();
    }

    @Override
    public void paint(Button button) {
        if (button.kind() == ButtonKind.TOOLBAR) {
            plain.toolbarButton(button, width, height);
            return;
        }
        if (button.kind() == ButtonKind.POPUP_OK || button.kind() == ButtonKind.POPUP_CANCEL) {
            popup.button(button, width, height);
            return;
        }
        if (button.kind() == ButtonKind.CITY_CLOSE || button.kind() == ButtonKind.CITY_STEP) {
            city.button(button, width, height);
            return;
        }
        if (button.kind() == ButtonKind.ADVISOR_TAB || button.kind() == ButtonKind.ADVISOR_EXIT
                || button.kind() == ButtonKind.ERA_STEP) {
            advisors.button(button, width, height);
            return;
        }
        if (button.kind() == ButtonKind.EXIT_OK || button.kind() == ButtonKind.EXIT_CANCEL) {
            espionage.exit(button, width, height);
            return;
        }
        if (button.kind() == ButtonKind.ARROW_UP || button.kind() == ButtonKind.ARROW_DOWN) {
            dialog.arrow(button, width, height);
            return;
        }
        if (button.kind() != ButtonKind.CLOSE) {
            console.button(button, width, height);
            return;
        }
        Rect bounds = button.bounds();
        Gdx.gl.glEnable(GL20.GL_BLEND);
        beginShapes();
        shapes.setColor(button.hovered() && button.pressed() ? CLOSE_PRESSED : CLOSE_IDLE);
        rect(bounds.x(), bounds.y(), bounds.width(), bounds.height());
        shapes.setColor(Color.WHITE);
        float pad = 4;
        line(bounds.x() + pad, bounds.y() + pad, bounds.right() - pad, bounds.bottom() - pad);
        line(bounds.right() - pad, bounds.y() + pad, bounds.x() + pad, bounds.bottom() - pad);
        shapes.end();
    }

    @Override
    public void paint(DropdownList list) {
        plain.dropdown(list, width, height);
    }

    @Override
    public void paint(Panel panel) {
        if (panel.kind() == PanelKind.DIALOG_BOX) {
            dialog.box(panel, width, height);
            return;
        }
        console.panel(panel, width, height);
    }

    @Override
    public void paint(Minimap minimap) {
        console.minimap(minimap.bounds(), minimapImage == null ? null : minimapImage.texture(), width, height);
    }

    @Override
    public void paint(MinimapFrame frame) {
        console.minimapFrame(frame, width, height);
    }

    @Override
    public void paint(Portrait portrait) {
        dialog.portrait(portrait, width, height);
    }

    @Override
    public void paint(Advisor advisor) {
        dialog.advisor(advisor, width, height);
    }

    @Override
    public void paint(Row row) {
        if (row.kind() == RowKind.OPTION_BOX || row.kind() == RowKind.OPTION) {
            popup.row(row, width, height);
            return;
        }
        if (row.kind() == RowKind.CHOOSER_ROW) {
            city.chooserRow(row, width, height);
            return;
        }
        if (row.kind() == RowKind.CITY_CARD) {
            city.card(row, width, height);
            return;
        }
        if (row.kind() == RowKind.LINE) {
            advisors.row(row, width, height);
            return;
        }
        espionage.row(row, width, height);
    }

    @Override
    public void paint(Checkbox checkbox) {
        if (checkbox.advisor()) {
            advisors.checkbox(checkbox, width, height);
            return;
        }
        espionage.checkbox(checkbox, width, height);
    }

    /** Цвет значка державы в списке шпионажа. */
    public void setCivColor(java.util.function.IntFunction<Color> civColor) {
        espionage.setCivColor(civColor);
        advisors.setPlayerColor(civColor);
        city.setPlayerColor(civColor);
    }

    @Override
    public void paint(Picture picture) {
        if (picture.kind() == dev.game4x.gui.PictureKind.POPUP_PORTRAIT) {
            popup.portrait(picture, width, height);
            return;
        }
        if (cityActive) {
            city.picture(picture, width, height);
            return;
        }
        advisors.picture(picture, width, height);
    }

    @Override
    public void paint(Slider slider) {
        advisors.slider(slider, width, height);
    }

    @Override
    public void paint(dev.game4x.gui.Tooltip tooltip) {
        advisors.tooltip(tooltip, width, height);
    }

    @Override
    public void paint(dev.game4x.gui.TechBox box) {
        advisors.techBox(box, width, height);
    }

    @Override
    public void paint(dev.game4x.gui.IconRow row) {
        city.iconRow(row, width, height);
    }

    @Override
    public void paint(dev.game4x.gui.IconBox box) {
        city.iconBox(box, width, height);
    }

    @Override
    public void paint(dev.game4x.gui.ProgressBar bar) {
        city.progress(bar, width, height);
    }

    @Override
    public void paint(dev.game4x.gui.Toggle toggle) {
        popup.toggle(toggle, width, height);
    }

    @Override
    public void paint(dev.game4x.gui.Combo combo) {
        popup.combo(combo, width, height);
    }

    @Override
    public void paint(dev.game4x.gui.Field field) {
        popup.field(field, width, height);
    }

    @Override
    public void paint(dev.game4x.gui.TrackSlider slider) {
        popup.slider(slider, width, height);
    }

    @Override
    public float paragraphHeight(TextRole role, String text, float wrapWidth) {
        return popup.paragraphHeight(text, wrapWidth);
    }

    @Override
    public void paint(dev.game4x.gui.Segment segment) {
        advisors.segment(segment, width, height);
    }

    @Override
    public void paint(dev.game4x.gui.MapOverlay overlay) {
        advisors.overlay(overlay, width, height);
    }

    @Override
    public void paint(dev.game4x.gui.ScrollBar bar) {
        advisors.scrollBar(bar, width, height);
    }

    @Override
    public void paint(AdvisorFace face) {
        advisors.face(face, width, height);
    }

    @Override
    public void paint(Icon icon) {
        dialog.icon(icon, width, height);
    }

    @Override
    public void paint(Menu menu) {
        plain.menu(menu, width, height);
    }

    @Override
    public void paint(Notification note) {
        plain.note(note, width, height);
    }

    private BitmapFont fontFor(TextRole role) {
        return role == TextRole.PANEL || role == TextRole.NOTE ? smallFont : font;
    }

    @Override
    public float textWidth(TextRole role, String text) {
        layout.setText(fontFor(role), text);
        return layout.width;
    }

    @Override
    public float lineHeight(TextRole role) {
        return fontFor(role).getLineHeight();
    }

    @Override
    public float capHeight(TextRole role) {
        return fontFor(role).getCapHeight();
    }

    @Override
    public void sound(UiSound sound) {
        // Собственный рендер пока без звука.
    }

    private void beginShapes() {
        shapes.getProjectionMatrix().setToOrtho2D(0, 0, width, height);
        shapes.updateMatrices();
        shapes.begin(ShapeRenderer.ShapeType.Filled);
    }

    /** Прямоугольник по точкам GUI (Y вниз) в координатах экрана (Y вверх). */
    private void rect(float x, float yDown, float w, float h) {
        shapes.rect(x, height - yDown - h, w, h);
    }

    private void triangle(float x1, float y1, float x2, float y2, float x3, float y3) {
        shapes.triangle(x1, height - y1, x2, height - y2, x3, height - y3);
    }

    private void line(float x1, float y1, float x2, float y2) {
        shapes.rectLine(x1, height - y1, x2, height - y2, 2);
    }
}

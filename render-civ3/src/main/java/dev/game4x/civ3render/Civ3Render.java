package dev.game4x.civ3render;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.graphics.g2d.GlyphLayout;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.graphics.glutils.ShapeRenderer;
import com.badlogic.gdx.utils.Align;
import com.badlogic.gdx.utils.Disposable;
import dev.game4x.assets.civ3.Civ3Install;
import dev.game4x.core.grid.GridTopology;
import dev.game4x.gui.Button;
import dev.game4x.gui.ButtonKind;
import dev.game4x.gui.DropdownList;
import dev.game4x.gui.Label;
import dev.game4x.gui.Menu;
import dev.game4x.gui.Minimap;
import dev.game4x.gui.MinimapFrame;
import dev.game4x.gui.Notification;
import dev.game4x.gui.Panel;
import dev.game4x.gui.Rect;
import dev.game4x.gui.Render;
import dev.game4x.gui.TextAlign;
import dev.game4x.gui.TextRole;
import dev.game4x.gui.TilePreview;
import dev.game4x.gui.UiSound;
import dev.game4x.gui.Window;
import dev.game4x.rendercommon.MinimapImage;
import dev.game4x.rendercommon.PlainConsolePainter;
import dev.game4x.rendercommon.PlainPainter;
import dev.game4x.rendercommon.PreviewViewport;
import dev.game4x.rendercommon.Projection;

import java.util.Optional;

/**
 * Рендер GUI на листах Civ3: реализация {@link Render} для общего слоя {@code gui}. Окна рисуются листами оригинала, текст —
 * шрифтом оригинала, сигналы — звуками установки. Без листов окна рисуются простой рамкой (правило 9: нет картинки — не ошибка).
 *
 * <p>Превью клетки берёт слой карты этого же рендера: оболочка отдаёт его через {@link #bindMap}, когда карта (пере)создана.
 */
public final class Civ3Render implements Render, Disposable {
    private static final Color INK = new Color(0.08f, 0.07f, 0.05f, 1);
    private static final Color FALLBACK_EDGE = new Color(0.55f, 0.45f, 0.25f, 1);
    private static final Color FALLBACK_BACK = new Color(0.1f, 0.09f, 0.07f, 0.97f);
    private static final Color FALLBACK_PANEL = new Color(0.9f, 0.87f, 0.78f, 1);
    /** Крестик на листе кнопок {@code X-o_ALLstates-sprite.pcx}: состояния идут слева направо через 36 точек. */
    private static final int CLOSE_SPRITE_X = 21;
    private static final int CLOSE_SPRITE_STEP = 36;

    private final Optional<Texture> tileInfoSheet;
    private final Optional<Texture> buttons;
    private final SpriteBatch batch;
    private final ShapeRenderer shapes;
    /** Шрифт обычного текста окон и мелкий (текст на светлой панели). */
    private final BitmapFont font;
    private final BitmapFont smallFont;
    private final PlainPainter plain;
    private final Civ3ConsolePainter console;
    private final PlainConsolePainter plainConsole;
    private MinimapImage minimapImage;
    private final SoundPlayer sounds;
    private final PreviewViewport preview = new PreviewViewport();
    private final GlyphLayout layout = new GlyphLayout();
    private Projection iso;
    private GridTopology grid;
    private Optional<Civ3TerrainRenderer> terrain = Optional.empty();
    private Optional<Civ3RiverRenderer> rivers = Optional.empty();
    private Optional<Civ3OverlayRenderer> overlays = Optional.empty();
    private Civ3ImprovementRenderer improvements;
    private Optional<Civ3ResourceRenderer> resources = Optional.empty();
    private int width;
    private int height;

    public Civ3Render(Optional<Civ3Install> civ3, SpriteBatch batch, ShapeRenderer shapes, BitmapFont font,
                      BitmapFont smallFont, SoundPlayer sounds) {
        this.tileInfoSheet = civ3.flatMap(install -> install.art("Art/TileInfo.pcx")).map(Civ3TerrainRenderer::toTexture);
        this.buttons = civ3.flatMap(install -> install.art("Art/X-o_ALLstates-sprite.pcx"))
                .map(Civ3TerrainRenderer::toTexture);
        this.batch = batch;
        this.shapes = shapes;
        this.font = font;
        this.smallFont = smallFont;
        this.plain = new PlainPainter(batch, shapes, font, smallFont);
        this.console = new Civ3ConsolePainter(civ3, batch, shapes, font);
        this.plainConsole = new PlainConsolePainter(batch, shapes, font, smallFont, null);
        this.sounds = sounds;
    }

    /** Подключает слой карты, которым рисуется превью клетки; зовётся при каждом (пере)создании карты. */
    public void bindMap(Projection iso, GridTopology grid, Optional<Civ3TerrainRenderer> terrain,
                        Optional<Civ3RiverRenderer> rivers, Optional<Civ3OverlayRenderer> overlays,
                        Civ3ImprovementRenderer improvements, Optional<Civ3ResourceRenderer> resources) {
        this.iso = iso;
        this.grid = grid;
        this.terrain = terrain;
        this.rivers = rivers;
        this.overlays = overlays;
        this.improvements = improvements;
        this.resources = resources;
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
        Rect bounds = window.bounds();
        TilePreview tile = window.child(TilePreview.class);
        // Клетка видна сквозь прозрачный ромб листа: базовый рельеф — до листа, лист закрывает соседей.
        if (terrain.isPresent() && tile != null && tile.tile() >= 0) {
            preview.draw(batch, iso, grid.x(tile.tile()), grid.y(tile.tile()), tile.bounds(), tile.centerX(),
                    tile.centerY(), width, height, camera -> {
                        terrain.get().draw(batch, camera, 0, 0);
                        rivers.ifPresent(river -> river.draw(batch, camera, 0, 0));
                    });
        }
        if (tileInfoSheet.isPresent()) {
            projectScreen();
            Gdx.gl.glEnable(GL20.GL_BLEND);
            Gdx.gl.glBlendFunc(GL20.GL_SRC_ALPHA, GL20.GL_ONE_MINUS_SRC_ALPHA);
            batch.begin();
            batch.setColor(Color.WHITE);
            batch.draw(tileInfoSheet.get(), bounds.x(), height - bounds.y() - bounds.height());
            batch.end();
        } else {
            fallbackFrame(bounds, tile);
        }
    }

    /** Окно без листа: рамка, тёмная вставка и светлая панель текста тех же размеров. */
    private void fallbackFrame(Rect bounds, TilePreview tile) {
        shapes.getProjectionMatrix().setToOrtho2D(0, 0, width, height);
        shapes.updateMatrices();
        Gdx.gl.glEnable(GL20.GL_BLEND);
        Gdx.gl.glBlendFunc(GL20.GL_SRC_ALPHA, GL20.GL_ONE_MINUS_SRC_ALPHA);
        shapes.begin(ShapeRenderer.ShapeType.Filled);
        float bottom = height - bounds.y() - bounds.height();
        shapes.setColor(FALLBACK_EDGE);
        shapes.rect(bounds.x() - 2, bottom - 2, bounds.width() + 4, bounds.height() + 4);
        shapes.setColor(FALLBACK_BACK);
        shapes.rect(bounds.x(), bottom, bounds.width(), bounds.height());
        if (tile != null) {
            Rect inset = tile.bounds();
            shapes.setColor(Color.BLACK);
            shapes.rect(inset.x(), height - inset.y() - inset.height(), inset.width(), inset.height());
        }
        shapes.setColor(FALLBACK_PANEL);
        shapes.rect(bounds.x() + 14, bottom + 13, bounds.width() - 28, 62);
        shapes.end();
    }

    @Override
    public void paint(TilePreview tile) {
        if (terrain.isEmpty() || tile.tile() < 0) {
            return;
        }
        // Надстройка, улучшения и ресурс — поверх листа, в пределах вставки: горы и лес выше ромба не обрезаны.
        int x = grid.x(tile.tile());
        int y = grid.y(tile.tile());
        preview.draw(batch, iso, x, y, tile.bounds(), tile.centerX(), tile.centerY(), width, height, camera -> {
            overlays.ifPresent(over -> over.drawTile(batch, tile.tile()));
            improvements.drawTile(batch, x, y);
            resources.ifPresent(res -> res.drawTile(batch, iso.worldX(x, y), iso.worldY(x, y)));
        });
    }

    @Override
    public void paint(Label label) {
        switch (label.role()) {
            case CONSOLE -> {
                if (console.hasPanels()) {
                    console.infoLine(label, width, height);
                } else {
                    plainConsole.infoLine(label, width, height);
                }
            }
            case TOOLTIP -> plain.tooltip(label, width, height);
            default -> paintPanelText(label);
        }
    }

    private void paintPanelText(Label label) {
        projectScreen();
        batch.begin();
        BitmapFont used = fontFor(label.role());
        used.getData().setScale(1);
        used.setColor(INK);
        Rect bounds = label.bounds();
        used.draw(batch, label.text(), bounds.x(), height - bounds.y(), bounds.width(),
                label.align() == TextAlign.CENTER ? Align.center : Align.left, false);
        used.setColor(Color.WHITE);
        batch.end();
    }

    @Override
    public void paint(Button button) {
        if (button.kind() == ButtonKind.TOOLBAR) {
            plain.toolbarButton(button, width, height);
            return;
        }
        if (button.kind() != ButtonKind.CLOSE) {
            if (!console.button(button, width, height)) {
                plainConsole.button(button, width, height);
            }
            return;
        }
        Rect bounds = button.bounds();
        projectScreen();
        batch.begin();
        if (buttons.isPresent()) {
            // На снимке оригинала крестик оранжевый — второе состояние листа; нажатый — третье.
            int state = button.hovered() && button.pressed() ? 2 : 1;
            batch.draw(buttons.get(), bounds.x(), height - bounds.y() - bounds.height(), bounds.width(),
                    bounds.height(), CLOSE_SPRITE_X + state * CLOSE_SPRITE_STEP, 1, (int) bounds.width(),
                    (int) bounds.height(), false, false);
        }
        batch.end();
    }

    @Override
    public void paint(DropdownList list) {
        plain.dropdown(list, width, height);
    }

    @Override
    public void paint(Panel panel) {
        if (!console.panel(panel, width, height)) {
            plainConsole.panel(panel, width, height);
        }
    }

    @Override
    public void paint(Minimap minimap) {
        com.badlogic.gdx.graphics.Texture image = minimapImage == null ? null : minimapImage.texture();
        if (console.hasPanels()) {
            console.minimap(minimap.bounds(), image, width, height);
        } else {
            plainConsole.minimap(minimap.bounds(), image, width, height);
        }
    }

    @Override
    public void paint(MinimapFrame frame) {
        console.minimapFrame(frame, width, height);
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
        if (sound == UiSound.CLICK) {
            sounds.ui(SoundPlayer.CLICK);
        }
    }

    private void projectScreen() {
        batch.getProjectionMatrix().setToOrtho2D(0, 0, width, height);
        batch.setProjectionMatrix(batch.getProjectionMatrix());
    }

    @Override
    public void dispose() {
        console.dispose();
        tileInfoSheet.ifPresent(Texture::dispose);
        buttons.ifPresent(Texture::dispose);
    }
}

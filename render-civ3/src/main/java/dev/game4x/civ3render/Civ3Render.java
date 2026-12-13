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
    private final Civ3DiplomacyPainter diplomacy;
    private final PlainDialogPainter plainDialog;
    private boolean cityActive;
    private boolean popupActive;
    private final Civ3PopupPainter popup;
    private final PlainPopupPainter plainPopup;
    private final Civ3CityPainter city;
    private final PlainCityPainter plainCity;
    private final Civ3AdvisorPainter advisors;
    private final PlainAdvisorPainter plainAdvisors;
    private final Civ3EspionagePainter espionage;
    private final PlainEspionagePainter plainEspionage;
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
        this.diplomacy = new Civ3DiplomacyPainter(civ3, batch, shapes, font);
        this.popup = new Civ3PopupPainter(civ3, batch, shapes, font);
        this.plainPopup = new PlainPopupPainter(batch, shapes, font);
        this.city = new Civ3CityPainter(civ3, batch, shapes, font, smallFont);
        this.plainCity = new PlainCityPainter(batch, shapes, font, smallFont);
        this.advisors = new Civ3AdvisorPainter(civ3, batch, shapes, font, smallFont);
        this.plainAdvisors = new PlainAdvisorPainter(batch, shapes, font, smallFont);
        advisors.setPlain(plainAdvisors);
        this.espionage = new Civ3EspionagePainter(civ3, batch, font);
        this.plainEspionage = new PlainEspionagePainter(batch, shapes, font);
        this.plainDialog = new PlainDialogPainter(batch, shapes, font);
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

    /** Подключает портреты правителей для переговоров. */
    public void bindLeaders(LeaderArt leaders) {
        diplomacy.bindLeaders(leaders);
        espionage.bindLeaders(leaders);
        advisors.bindLeaders(leaders);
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
        popupActive = window.kind() == WindowKind.POPUP;
        if (popupActive) {
            if (popup.hasSheets()) {
                popup.window(window, width, height);
            } else {
                plainPopup.window(window, width, height);
            }
            return;
        }
        cityActive = window.kind() == WindowKind.CITY;
        if (window.kind() == WindowKind.CITY) {
            if (city.hasSheets()) {
                city.window(window, width, height);
            } else {
                plainCity.window(window, width, height);
            }
            return;
        }
        if (window.kind() == WindowKind.ADVISOR) {
            if (advisors.hasSheets()) {
                advisors.window(window, width, height);
            } else {
                plainAdvisors.window(window, width, height);
            }
            return;
        }
        if (window.kind() == WindowKind.ESPIONAGE) {
            if (espionage.hasSheets()) {
                espionage.window(window, width, height);
            } else {
                plainEspionage.window(window, width, height);
            }
            return;
        }
        if (window.kind() != WindowKind.TILE_INFO) {
            if (diplomacy.hasSheets()) {
                diplomacy.window(window, width, height);
            } else {
                plainDialog.window(window, width, height);
            }
            return;
        }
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
            case POPUP, POPUP_TITLE -> {
                if (popup.hasSheets()) {
                    popup.label(label, width, height);
                } else {
                    plainPopup.label(label, width, height);
                }
            }
            case CITY, CITY_TITLE -> {
                if (city.hasSheets()) {
                    city.label(label, width, height);
                } else {
                    plainCity.label(label, width, height);
                }
            }
            case ADVISOR, ADVISOR_BIG -> {
                if (advisors.hasSheets()) {
                    advisors.label(label, width, height);
                } else {
                    plainAdvisors.label(label, width, height);
                }
            }
            case SCREEN_TITLE, SCREEN_HEADING, SCREEN_TEXT, SCREEN_NAME, SCREEN_ROW, SCREEN_STATUS -> {
                if (espionage.hasSheets()) {
                    espionage.label(label, width, height);
                } else {
                    plainEspionage.label(label, width, height);
                }
            }
            case DIALOG_SPEECH, DIALOG_CHOICE, DIALOG_LINK, DIALOG_HEADING, DIALOG_NOTE, DIALOG_ROW, DIALOG_ADVICE -> {
                if (diplomacy.hasSheets()) {
                    diplomacy.label(label, width, height);
                } else {
                    plainDialog.label(label, width, height);
                }
            }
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
        if (button.kind() == ButtonKind.POPUP_OK || button.kind() == ButtonKind.POPUP_CANCEL) {
            if (popup.hasSheets()) {
                popup.button(button, width, height);
            } else {
                plainPopup.button(button, width, height);
            }
            return;
        }
        if (button.kind() == ButtonKind.CITY_CLOSE || button.kind() == ButtonKind.CITY_STEP) {
            if (city.hasSheets()) {
                city.button(button, width, height);
            } else {
                plainCity.button(button, width, height);
            }
            return;
        }
        if (button.kind() == ButtonKind.ADVISOR_TAB || button.kind() == ButtonKind.ADVISOR_EXIT
                || button.kind() == ButtonKind.ERA_STEP) {
            if (advisors.hasSheets()) {
                advisors.button(button, width, height);
            } else {
                plainAdvisors.button(button, width, height);
            }
            return;
        }
        if (button.kind() == ButtonKind.EXIT_OK || button.kind() == ButtonKind.EXIT_CANCEL) {
            if (espionage.hasSheets()) {
                espionage.exit(button, width, height);
            } else {
                plainEspionage.exit(button, width, height);
            }
            return;
        }
        if (button.kind() == ButtonKind.ARROW_UP || button.kind() == ButtonKind.ARROW_DOWN) {
            if (diplomacy.hasSheets()) {
                diplomacy.arrow(button, width, height);
            } else {
                plainDialog.arrow(button, width, height);
            }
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
        if (panel.kind() == PanelKind.DIALOG_BOX) {
            // Лист переговоров уже нарисовал свои рамки; без листа — рамка кодом.
            if (!diplomacy.hasSheets()) {
                plainDialog.box(panel, width, height);
            }
            return;
        }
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
    public void paint(Portrait portrait) {
        if (diplomacy.hasSheets()) {
            diplomacy.portrait(portrait, width, height);
        } else {
            plainDialog.portrait(portrait, width, height);
        }
    }

    @Override
    public void paint(Advisor advisor) {
        if (diplomacy.hasSheets()) {
            diplomacy.advisor(advisor, width, height);
        } else {
            plainDialog.advisor(advisor, width, height);
        }
    }

    @Override
    public void paint(Row row) {
        if (row.kind() == RowKind.OPTION_BOX || row.kind() == RowKind.OPTION) {
            if (popup.hasSheets()) {
                popup.row(row, width, height);
            } else {
                plainPopup.row(row, width, height);
            }
            return;
        }
        if (row.kind() == RowKind.CHOOSER_ROW) {
            if (city.hasSheets()) {
                city.chooserRow(row, width, height);
            } else {
                plainCity.chooserRow(row, width, height);
            }
            return;
        }
        if (row.kind() == RowKind.CITY_CARD) {
            if (city.hasSheets()) {
                city.card(row, width, height);
            } else {
                plainCity.card(row, width, height);
            }
            return;
        }
        if (row.kind() == RowKind.LINE) {
            if (advisors.hasSheets()) {
                advisors.row(row, width, height);
            } else {
                plainAdvisors.row(row, width, height);
            }
            return;
        }
        if (espionage.hasSheets()) {
            espionage.row(row, width, height);
        } else {
            plainEspionage.row(row, width, height);
        }
    }

    @Override
    public void paint(Checkbox checkbox) {
        if (checkbox.advisor()) {
            if (advisors.hasSheets()) {
                advisors.checkbox(checkbox, width, height);
            } else {
                plainAdvisors.checkbox(checkbox, width, height);
            }
            return;
        }
        if (espionage.hasSheets()) {
            espionage.checkbox(checkbox, width, height);
        } else {
            plainEspionage.checkbox(checkbox, width, height);
        }
    }

    /** Цвет значка державы в списке шпионажа, когда картинки значка нет. */
    public void setCivColor(java.util.function.IntFunction<Color> civColor) {
        espionage.setCivColor(civColor);
        plainCity.setPlayerColor(civColor);
        plainEspionage.setCivColor(civColor);
        plainAdvisors.setPlayerColor(civColor);
    }

    @Override
    public void paint(Picture picture) {
        if (picture.kind() == dev.game4x.gui.PictureKind.POPUP_PORTRAIT) {
            if (popup.hasSheets()) {
                popup.portrait(picture, width, height);
            } else {
                plainPopup.portrait(picture, width, height);
            }
            return;
        }
        if (picture.kind() == dev.game4x.gui.PictureKind.CITY_PLAQUE || picture.kind() == dev.game4x.gui.PictureKind.BUILDING_ICON
                || picture.kind() == dev.game4x.gui.PictureKind.CHOOSER_PANEL
                || (cityActive && picture.kind() == dev.game4x.gui.PictureKind.CITY_ICON)
                || (cityActive && picture.kind() == dev.game4x.gui.PictureKind.UNIT_ICON)) {
            if (city.hasSheets()) {
                if (picture.kind() == dev.game4x.gui.PictureKind.CITY_PLAQUE) {
                    city.plaque(picture, width, height);
                } else {
                    city.picture(picture, width, height);
                }
            } else {
                plainCity.picture(picture, width, height);
            }
            return;
        }
        if (advisors.hasSheets()) {
            advisors.picture(picture, width, height);
        } else {
            plainAdvisors.picture(picture, width, height);
        }
    }

    @Override
    public void paint(Slider slider) {
        if (advisors.hasSheets()) {
            advisors.slider(slider, width, height);
        } else {
            plainAdvisors.slider(slider, width, height);
        }
    }

    @Override
    public void paint(dev.game4x.gui.Tooltip tooltip) {
        if (advisors.hasSheets()) {
            advisors.tooltip(tooltip, width, height);
        } else {
            plainAdvisors.tooltip(tooltip, width, height);
        }
    }

    @Override
    public void paint(dev.game4x.gui.TechBox box) {
        if (advisors.hasSheets()) {
            advisors.techBox(box, width, height);
        } else {
            plainAdvisors.techBox(box, width, height);
        }
    }

    /** Ключи цивилопедии технологий по id для значков научного советника. */
    public void setAdvisorTechIcons(java.util.Map<String, String> pediaKeys) {
        advisors.setTechIcons(pediaKeys);
    }

    @Override
    public void paint(dev.game4x.gui.IconRow row) {
        if (city.hasSheets()) {
            city.iconRow(row, width, height);
        } else {
            plainCity.iconRow(row, width, height);
        }
    }

    @Override
    public void paint(dev.game4x.gui.IconBox box) {
        if (city.hasSheets()) {
            city.iconBox(box, width, height);
        } else {
            plainCity.iconBox(box, width, height);
        }
    }

    @Override
    public void paint(dev.game4x.gui.ProgressBar bar) {
        if (city.hasSheets()) {
            city.progress(bar, width, height);
        } else {
            plainCity.progress(bar, width, height);
        }
    }

    @Override
    public void paint(dev.game4x.gui.Toggle toggle) {
        if (popup.hasSheets()) {
            popup.toggle(toggle, width, height);
        } else {
            plainPopup.toggle(toggle, width, height);
        }
    }

    @Override
    public void paint(dev.game4x.gui.Combo combo) {
        if (popup.hasSheets()) {
            popup.combo(combo, width, height);
        } else {
            plainPopup.combo(combo, width, height);
        }
    }

    @Override
    public void paint(dev.game4x.gui.Field field) {
        if (popup.hasSheets()) {
            popup.field(field, width, height);
        } else {
            plainPopup.field(field, width, height);
        }
    }

    @Override
    public void paint(dev.game4x.gui.TrackSlider slider) {
        if (popup.hasSheets()) {
            popup.slider(slider, width, height);
        } else {
            plainPopup.slider(slider, width, height);
        }
    }

    @Override
    public float paragraphHeight(TextRole role, String text, float wrapWidth) {
        return popup.paragraphHeight(text, wrapWidth);
    }

    @Override
    public void paint(dev.game4x.gui.Segment segment) {
        plainAdvisors.segment(segment, width, height);
    }

    @Override
    public void paint(dev.game4x.gui.MapOverlay overlay) {
        plainAdvisors.overlay(overlay, width, height);
    }

    @Override
    public void paint(dev.game4x.gui.ScrollBar bar) {
        plainAdvisors.scrollBar(bar, width, height);
    }

    @Override
    public void paint(AdvisorFace face) {
        if (advisors.hasSheets()) {
            advisors.face(face, width, height);
        } else {
            plainAdvisors.face(face, width, height);
        }
    }

    /** Значки построек, жителей и юнитов на экране города. */
    public void bindCity(CitizenHeads heads, BuildingIcons buildingIcons, Civ3UnitRenderer units,
                         java.util.function.IntFunction<Color> playerColor) {
        city.bind(heads, buildingIcons, units, playerColor);
    }

    /** Жители и значки юнитов в списках советников. */
    public void bindAdvisors(CitizenHeads heads, Civ3UnitRenderer units, java.util.function.IntFunction<Color> playerColor) {
        advisors.bind(heads, units, playerColor);
    }

    @Override
    public void paint(Icon icon) {
        if (diplomacy.hasSheets()) {
            diplomacy.icon(icon, width, height);
        } else {
            plainDialog.icon(icon, width, height);
        }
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
        diplomacy.dispose();
        espionage.dispose();
        advisors.dispose();
        city.dispose();
        popup.dispose();
        tileInfoSheet.ifPresent(Texture::dispose);
        buttons.ifPresent(Texture::dispose);
    }
}

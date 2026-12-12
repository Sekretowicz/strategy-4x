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
import dev.game4x.assets.civ3.Civ3Install;
import dev.game4x.gui.Advisor;
import dev.game4x.gui.Button;
import dev.game4x.gui.ButtonKind;
import dev.game4x.gui.DiplomacyScreen;
import dev.game4x.gui.Icon;
import dev.game4x.gui.Label;
import dev.game4x.gui.Portrait;
import dev.game4x.gui.Rect;
import dev.game4x.gui.TextAlign;
import dev.game4x.gui.Window;
import dev.game4x.gui.WindowKind;

import java.util.Optional;

/**
 * Переговоры на снимках оригинала: портрет правителя в рамке листа, разговор ({@code Art/Diplomacy/talk_offer.pcx}), стол торга
 * ({@code counter.pcx}), значки разделов ({@code diplo_icons.pcx}), советник справа вверху и стрелки прокрутки. Раскладку даёт
 * общий слой {@code gui} ({@link DiplomacyScreen}); здесь листы, вырезки в них и цвета чернил.
 */
final class Civ3DiplomacyPainter implements Disposable {
    private static final Color INK = new Color(0.25f, 0.17f, 0.08f, 1);
    private static final Color FAINT_INK = new Color(0.45f, 0.36f, 0.24f, 1);
    private static final Color HOVER_INK = new Color(0.15f, 0.15f, 0.85f, 1);
    /** Шапка окна и реплика собеседника. */
    private static final Color SPEECH_INK = new Color(0.50f, 0.42f, 0.05f, 1);
    private static final Color NOTE_INK = new Color(0.85f, 0.10f, 0.10f, 1);
    /** Значки в листе {@code diplo_icons.pcx}: мелкие и крупные — {@code {x листа, шаг по разделам}}. */
    private static final int[] SMALL_ICON = {231, 19};
    private static final int[] LARGE_ICON = {2, 39};
    private static final int ADVISOR_CELL = 150;
    private static final int ADVISOR_SHOWN = 108;

    private final Optional<Texture> talkSheet;
    private final Optional<Texture> tableSheet;
    private final Optional<Texture> icons;
    private final Optional<Texture> advisor;
    private final Optional<Texture> speech;
    private final Optional<Texture> upArrow;
    private final Optional<Texture> downArrow;
    private final SpriteBatch batch;
    private final ShapeRenderer shapes;
    private final BitmapFont font;
    private LeaderArt leaders;

    Civ3DiplomacyPainter(Optional<Civ3Install> civ3, SpriteBatch batch, ShapeRenderer shapes, BitmapFont font) {
        this.talkSheet = load(civ3, "Art/Diplomacy/talk_offer.pcx");
        this.tableSheet = load(civ3, "Art/Diplomacy/counter.pcx");
        this.icons = load(civ3, "Art/Diplomacy/diplo_icons.pcx");
        this.advisor = load(civ3, "Art/SmallHeads/popupFOREIGN.pcx");
        this.speech = load(civ3, "Art/Advisors/diplowinbox.pcx");
        this.upArrow = load(civ3, "Art/Diplomacy/uparrow.pcx");
        this.downArrow = load(civ3, "Art/Diplomacy/downarrow.pcx");
        this.batch = batch;
        this.shapes = shapes;
        this.font = font;
    }

    private static Optional<Texture> load(Optional<Civ3Install> civ3, String path) {
        return civ3.flatMap(install -> install.art(path)).map(Civ3TerrainRenderer::toTexture);
    }

    /** Подключает портреты правителей (их читает отдельный класс). */
    void bindLeaders(LeaderArt leaders) {
        this.leaders = leaders;
    }

    /** Есть ли листы переговоров: без них вся картина рисуется запасным видом кодом. */
    boolean hasSheets() {
        return talkSheet.isPresent() && tableSheet.isPresent();
    }

    private void project(int width, int height) {
        shapes.getProjectionMatrix().setToOrtho2D(0, 0, width, height);
        shapes.updateMatrices();
        batch.getProjectionMatrix().setToOrtho2D(0, 0, width, height);
    }

    /**
     * Окно: сначала портрет под листом (лист оставляет для него окно), затем сам лист. Без картинки портрета в рамке цвет
     * державы.
     */
    void window(Window window, int width, int height) {
        Rect bounds = window.bounds();
        Portrait portrait = window.child(Portrait.class);
        Optional<Texture> art = portrait == null || leaders == null ? Optional.empty() : leaders.portrait(portrait.player());
        project(width, height);
        if (portrait != null && art.isEmpty()) {
            Gdx.gl.glDisable(GL20.GL_BLEND);
            shapes.begin(ShapeRenderer.ShapeType.Filled);
            float[] tint = portrait.tint();
            shapes.setColor(tint[0], tint[1], tint[2], 1f);
            shapes.rect(portrait.bounds().x(), height - portrait.bounds().bottom(), portrait.bounds().width(),
                    portrait.bounds().height());
            shapes.end();
        }
        Gdx.gl.glEnable(GL20.GL_BLEND);
        Gdx.gl.glBlendFunc(GL20.GL_SRC_ALPHA, GL20.GL_ONE_MINUS_SRC_ALPHA);
        batch.begin();
        batch.setColor(Color.WHITE);
        if (portrait != null) {
            Rect at = portrait.bounds();
            art.ifPresent(texture -> batch.draw(texture, at.x(), height - at.bottom(), at.width(), at.height()));
        }
        (window.kind() == WindowKind.DIPLOMACY_TABLE ? tableSheet : talkSheet)
                .ifPresent(texture -> batch.draw(texture, bounds.x(), height - bounds.bottom(), bounds.width(),
                        bounds.height()));
        batch.end();
    }

    /** Название державы на месте портрета, пока картинки портрета нет. */
    void portrait(Portrait portrait, int width, int height) {
        Optional<Texture> art = leaders == null ? Optional.empty() : leaders.portrait(portrait.player());
        if (art.isPresent()) {
            return;
        }
        Rect bounds = portrait.bounds();
        project(width, height);
        batch.begin();
        float scale = font.getData().scaleX;
        font.getData().setScale(2);
        font.setColor(Color.WHITE);
        font.draw(batch, portrait.name(), bounds.x(), height - (bounds.y() + 100 * bounds.width() / 200f), bounds.width(),
                Align.center, false);
        font.getData().setScale(scale == 1 ? 1 : scale);
        batch.end();
    }

    /** Советник справа вверху: голова по эпохе, окошко и замечание в нём. */
    void advisor(Advisor advice, int width, int height) {
        Rect head = advice.bounds();
        Rect box = advice.speech();
        float s = box.width() / 207f;
        project(width, height);
        batch.begin();
        batch.setColor(Color.WHITE);
        advisor.ifPresent(texture -> batch.draw(texture, head.x(), height - head.bottom(), head.width(), head.height(), 0,
                40 + advice.era() * ADVISOR_CELL + 2, ADVISOR_CELL, ADVISOR_SHOWN, false, false));
        speech.ifPresent(texture -> batch.draw(texture, box.x(), height - box.bottom(), box.width(), box.height()));
        font.setColor(Color.BLACK);
        font.draw(batch, advice.text(), box.x() + 12 * s, height - (box.y() + 12 * s), box.width() - 24 * s, Align.left, true);
        font.setColor(Color.WHITE);
        batch.end();
    }

    /** Значок раздела из листа: мелкий у свёрнутого, крупный у раскрытого. */
    void icon(Icon icon, int width, int height) {
        Rect bounds = icon.bounds();
        int[] cell = icon.large() ? LARGE_ICON : SMALL_ICON;
        int size = icon.large() ? 38 : 19;
        project(width, height);
        batch.begin();
        batch.setColor(Color.WHITE);
        icons.ifPresent(texture -> batch.draw(texture, bounds.x(), height - bounds.bottom(), bounds.width(),
                bounds.height(), cell[0], icon.section() * cell[1], size, size, false, false));
        batch.end();
    }

    /** Стрелка прокрутки списка из листа. */
    void arrow(Button button, int width, int height) {
        Rect bounds = button.bounds();
        Optional<Texture> sheet = button.kind() == ButtonKind.ARROW_UP ? upArrow : downArrow;
        project(width, height);
        batch.begin();
        batch.setColor(Color.WHITE);
        sheet.ifPresent(texture -> batch.draw(texture, bounds.x(), height - bounds.bottom(), bounds.width(),
                bounds.height()));
        batch.end();
    }

    /** Строка переговоров чернилами оригинала: цвет по роли и состоянию. */
    void label(Label label, int width, int height) {
        Rect bounds = label.bounds();
        Color color = switch (label.role()) {
            case DIALOG_SPEECH -> SPEECH_INK;
            case DIALOG_CHOICE -> label.hovered() ? HOVER_INK : Color.BLACK;
            case DIALOG_LINK -> label.highlighted() ? HOVER_INK : label.hovered() ? INK : Color.BLACK;
            case DIALOG_HEADING -> HOVER_INK;
            case DIALOG_NOTE -> NOTE_INK;
            case DIALOG_ROW -> label.dimmed() ? FAINT_INK : label.hovered() ? HOVER_INK : Color.BLACK;
            default -> Color.BLACK;
        };
        int align = label.align() == TextAlign.CENTER ? Align.center : label.align() == TextAlign.RIGHT ? Align.right
                : Align.left;
        project(width, height);
        batch.begin();
        font.setColor(color);
        if (label.wrap()) {
            font.draw(batch, label.text(), bounds.x(), height - bounds.y(), bounds.width(), align, true);
        } else {
            font.draw(batch, label.text(), bounds.x(), height - bounds.y(), 0, label.text().length(), bounds.width(), align,
                    false, "...");
        }
        font.setColor(Color.WHITE);
        batch.end();
    }

    @Override
    public void dispose() {
        for (Optional<Texture> texture : java.util.Arrays.asList(talkSheet, tableSheet, icons, advisor, speech, upArrow,
                downArrow)) {
            texture.ifPresent(Texture::dispose);
        }
    }
}

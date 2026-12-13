package dev.game4x.civ3render;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.glutils.ShapeRenderer;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.utils.Align;
import com.badlogic.gdx.utils.Disposable;
import dev.game4x.assets.civ3.Civ3Install;
import dev.game4x.gui.AdvisorFace;
import dev.game4x.rendercommon.PlainAdvisorPainter;
import dev.game4x.gui.AdvisorScreen;
import dev.game4x.gui.Button;
import dev.game4x.gui.ButtonKind;
import dev.game4x.gui.Label;
import dev.game4x.gui.Picture;
import dev.game4x.gui.Rect;
import dev.game4x.gui.Row;
import dev.game4x.gui.Slider;
import dev.game4x.gui.TextAlign;
import dev.game4x.gui.TextRole;
import dev.game4x.gui.Tone;
import dev.game4x.gui.Window;

import java.util.Optional;
import java.util.function.IntFunction;

/**
 * Экраны советников на листах оригинала ({@code Art/Advisors}, {@code Art/SmallHeads}, {@code CityIcons}): фон, головы-закладки,
 * голова с репликой, значки, ползунки и цвета чернил. Раскладку и ввод ведёт общий слой {@code gui}.
 */
final class Civ3AdvisorPainter implements Disposable {
    private static final String[] BACKGROUNDS = {"domestic", "trade", "military", "foreign", "culture"};
    private static final String[] SCIENCE = {"science_ancient", "science_middle", "science_industrial", "science_modern"};
    private static final String[] PORTRAITS = {"DOMESTIC", "TRADE", "MILITARY", "FOREIGN", "CULTURE", "SCIENCE"};
    private static final int TAB_SIZE = 56;
    private static final int PORTRAIT_CELL = 150;
    private static final int PORTRAIT_TOP = 40;
    private static final int PORTRAIT_SHOWN = 108;
    private static final int PORTRAIT_SKIP = 2;
    private static final int CLOSE_W = 28;
    private static final int CLOSE_H = 34;
    /** Вырезки значков в листе {@code CityIcons.pcx} по {@code CityIcon}: x, y, ширина, высота. */
    private static final int[][] CITY_ICONS = {{39, 3, 16, 28}, {382, 9, 13, 15}, {66, 4, 25, 24}, {132, 9, 16, 18},
            {192, 8, 20, 19}, {163, 9, 16, 18}, {97, 4, 25, 24}, {221, 10, 22, 16}, {536, 10, 15, 15}, {746, 3, 29, 27}, {567, 8, 14, 16}};
    private static final int[][][] TECH_BOXES = {
            {{3, 9, 98, 64}, {1, 88, 159, 70}, {1, 170, 161, 101}, {1, 278, 188, 70}},
            {{3, 365, 98, 64}, {1, 445, 159, 70}, {1, 529, 160, 100}, {1, 636, 188, 70}},
            {{3, 719, 104, 67}, {3, 798, 158, 75}, {2, 883, 159, 101}, {1, 989, 188, 72}},
            {{1, 1075, 106, 69}, {1, 1156, 163, 75}, {1, 1238, 163, 103}, {1, 1346, 188, 72}}};
    private static final int SIGN_W = 11;
    private static final int MINUS_H = 5;
    private static final int PLUS_H = 12;
    private static final Color INK = new Color(0.25f, 0.17f, 0.08f, 1);
    private static final Color FAINT_INK = new Color(0.45f, 0.36f, 0.24f, 1);
    private static final Color HOT_INK = new Color(0.60f, 0.12f, 0.05f, 1);
    private static final Color GREEN_INK = new Color(0.10f, 0.45f, 0.10f, 1);
    private static final Color BLUE_INK = new Color(0.10f, 0.20f, 0.60f, 1);
    private static final Color PURPLE_INK = new Color(0.55f, 0.10f, 0.55f, 1);
    private static final Color GOLD_INK = new Color(0.50f, 0.42f, 0.05f, 1);
    private static final Color TECH_INK = new Color(0.06f, 0.12f, 0.40f, 1);
    private static final Color QUEUE_INK = new Color(0.00f, 0.66f, 0.84f, 1);
    private static final Color LINK_INK = new Color(0.10f, 0.45f, 0.75f, 1);
    private static final Color ORANGE_INK = new Color(0.90f, 0.40f, 0.10f, 1);
    private static final Color ROW_HOVER = new Color(0.80f, 0.66f, 0.38f, 0.45f);

    private final Optional<Texture>[] backgrounds;
    private final Optional<Texture>[] scienceBackgrounds;
    private final Optional<Texture> exit;
    private final Optional<Texture> tabs;
    private final Optional<Texture> speech;
    private final Optional<Texture> icons;
    private final Optional<Texture> signs;
    private final Optional<Texture> resources;
    private final Optional<Texture> foreignPanel;
    private final Optional<Texture> checks;
    private LeaderArt leaders;
    private final Optional<Texture> boxes;
    private final Optional<Texture> nav;
    private final Optional<Texture> optionalSign;
    private final Optional<Civ3Install> civ3;
    private final dev.game4x.assets.civ3.Civ3PediaIcons pediaIcons;
    private java.util.Map<String, String> techPediaKeys = java.util.Map.of();
    private final java.util.Map<String, Optional<Texture>> techIcons = new java.util.HashMap<>();
    private final java.util.Map<String, Optional<Texture>[]> pediaSmall = new java.util.HashMap<>();
    private final Optional<Texture> meter;
    private final Optional<Texture> arrow;
    private final Optional<Texture>[] portraits;
    private final SpriteBatch batch;
    private final ShapeRenderer shapes;
    private final BitmapFont font;
    private final BitmapFont smallFont;
    private CitizenHeads heads;
    private Civ3UnitRenderer units;
    private IntFunction<Color> playerColor = player -> Color.GRAY;

    @SuppressWarnings("unchecked")
    Civ3AdvisorPainter(Optional<Civ3Install> civ3, SpriteBatch batch, ShapeRenderer shapes, BitmapFont font,
                       BitmapFont smallFont) {
        this.batch = batch;
        this.civ3 = civ3;
        this.shapes = shapes;
        pediaIcons = dev.game4x.assets.civ3.Civ3PediaIcons.read(civ3.map(Civ3Install::searchRoots).orElse(java.util.List.of()));
        foreignPanel = load(civ3, "Art/Advisors/foreignTAB.pcx");
        checks = load(civ3, "Art/3checkboxes-USE.pcx");
        boxes = load(civ3, "Art/Advisors/techboxes.pcx");
        nav = load(civ3, "Art/Tech Chooser/scienceNAV.pcx");
        optionalSign = load(civ3, "Art/Advisors/non_required.pcx");
        this.font = font;
        this.smallFont = smallFont;
        backgrounds = new Optional[BACKGROUNDS.length];
        for (int i = 0; i < BACKGROUNDS.length; i++) {
            backgrounds[i] = load(civ3, "Art/Advisors/" + BACKGROUNDS[i] + ".pcx");
        }
        scienceBackgrounds = new Optional[SCIENCE.length];
        for (int i = 0; i < SCIENCE.length; i++) {
            scienceBackgrounds[i] = load(civ3, "Art/Advisors/" + SCIENCE[i] + ".pcx");
        }
        exit = load(civ3, "Art/Advisors/advisor_EXIT.pcx");
        tabs = load(civ3, "Art/SmallHeads/advisor_tab.pcx");
        speech = load(civ3, "Art/Advisors/dialogbox.pcx");
        icons = load(civ3, "Art/city screen/CityIcons.pcx");
        signs = load(civ3, "Art/Advisors/domestic_plusminus.pcx");
        resources = load(civ3, "Art/resources.pcx");
        meter = load(civ3, "Art/Advisors/cultureometer.pcx");
        arrow = load(civ3, "Art/Advisors/arrowdot.pcx");
        portraits = new Optional[PORTRAITS.length];
        for (int i = 0; i < PORTRAITS.length; i++) {
            portraits[i] = load(civ3, "Art/SmallHeads/popup" + PORTRAITS[i] + ".pcx");
        }
    }

    private static Optional<Texture> load(Optional<Civ3Install> civ3, String path) {
        return civ3.flatMap(install -> install.art(path)).map(Civ3TerrainRenderer::toTexture);
    }

    /** Ключи записей цивилопедии технологий по id: значок технологии ищется по ним в {@code PediaIcons.txt}. */
    void setTechIcons(java.util.Map<String, String> pediaKeys) {
        techPediaKeys = pediaKeys;
        techIcons.values().forEach(texture -> texture.ifPresent(Texture::dispose));
        techIcons.clear();
        for (Optional<Texture>[] icons : pediaSmall.values()) {
            for (Optional<Texture> icon : icons) {
                icon.ifPresent(Texture::dispose);
            }
        }
        pediaSmall.clear();
    }

    private Optional<Texture> techIcon(String tech) {
        return techIcons.computeIfAbsent(tech, id -> Optional.ofNullable(techPediaKeys.get(id))
                .flatMap(pediaIcons::first).flatMap(path -> load(civ3, path)));
    }

    /**
     * Мелкие картинки записи цивилопедии. Запись юнита в {@code PediaIcons.txt} — крупная и мелкая; запись постройки — слово
     * SINGLE, ERA или CULTURE, номер в листе значков, затем крупные картинки и столько же мелких.
     */
    @SuppressWarnings("unchecked")
    private Optional<Texture>[] pediaSmall(String pediaKey) {
        Optional<Texture>[] icons = pediaSmall.get(pediaKey);
        if (icons == null) {
            java.util.List<String> lines = pediaIcons.lines("ICON_" + pediaKey);
            int first = 0;
            while (first < lines.size() && !lines.get(first).toLowerCase(java.util.Locale.ROOT).endsWith(".pcx")) {
                first++;
            }
            int variants = (lines.size() - first) / 2;
            icons = new Optional[variants];
            for (int i = 0; i < variants; i++) {
                icons[i] = load(civ3, lines.get(first + variants + i));
            }
            pediaSmall.put(pediaKey, icons);
        }
        return icons;
    }

    void bindLeaders(LeaderArt leaders) {
        this.leaders = leaders;
    }

    void bind(CitizenHeads heads, Civ3UnitRenderer units, IntFunction<Color> playerColor) {
        this.civColor = playerColor;
        this.heads = heads;
        this.units = units;
        this.playerColor = playerColor;
    }

    /** Есть ли фоны советников; без них экран рисуется запасным видом кодом. */
    boolean hasSheets() {
        return backgrounds[0].isPresent();
    }

    private void project(int width, int height) {
        batch.getProjectionMatrix().setToOrtho2D(0, 0, width, height);
        Gdx.gl.glEnable(GL20.GL_BLEND);
        Gdx.gl.glBlendFunc(GL20.GL_SRC_ALPHA, GL20.GL_ONE_MINUS_SRC_ALPHA);
    }

    private void fill(float x, float y, float w, float h, Color color, int width, int height) {
        shapes.getProjectionMatrix().setToOrtho2D(0, 0, width, height);
        shapes.updateMatrices();
        Gdx.gl.glEnable(GL20.GL_BLEND);
        Gdx.gl.glBlendFunc(GL20.GL_SRC_ALPHA, GL20.GL_ONE_MINUS_SRC_ALPHA);
        shapes.begin(ShapeRenderer.ShapeType.Filled);
        shapes.setColor(color);
        shapes.rect(x, y, w, h);
        shapes.end();
    }

    void window(Window window, int width, int height) {
        Rect bounds = window.bounds();
        Optional<Texture> background = window.variant() == AdvisorScreen.SCIENCE
                ? scienceBackgrounds[Math.max(0, Math.min(SCIENCE.length - 1, window.variant2()))]
                        .or(() -> scienceBackgrounds[0])
                : backgrounds[Math.min(window.variant(), BACKGROUNDS.length - 1)];
        project(width, height);
        // Экран советника закрывает всё: под ним чёрное.
        fill(0, 0, width, height, Color.BLACK, width, height);
        batch.begin();
        batch.setColor(Color.WHITE);
        background.ifPresent(texture -> batch.draw(texture, bounds.x(), height - bounds.bottom(), bounds.width(),
                bounds.height()));
        batch.end();
    }

    void button(Button button, int width, int height) {
        Rect bounds = button.bounds();
        project(width, height);
        batch.begin();
        batch.setColor(Color.WHITE);
        if (button.kind() == ButtonKind.ERA_STEP) {
            batch.end();
            eraStep(button, width, height);
            return;
        }
        if (button.kind() == ButtonKind.ADVISOR_TAB) {
            int row = button.command();
            int state = button.highlighted() ? 2 : button.hovered() ? 1 : 0;
            tabs.ifPresent(texture -> batch.draw(texture, bounds.x(), height - bounds.bottom(), bounds.width(),
                    bounds.height(), state * TAB_SIZE, row * TAB_SIZE, TAB_SIZE, TAB_SIZE, false, false));
        } else {
            int state = button.hovered() ? 1 : 0;
            exit.ifPresent(texture -> batch.draw(texture, bounds.x(), height - bounds.bottom(), bounds.width(),
                    bounds.height(), state * CLOSE_W, 0, CLOSE_W, CLOSE_H, false, false));
        }
        batch.end();
    }

    void face(AdvisorFace face, int width, int height) {
        Rect head = face.bounds();
        Rect box = face.speech();
        float s = box.width() / 207f;
        int row = Math.min(3, face.era());
        project(width, height);
        batch.begin();
        batch.setColor(Color.WHITE);
        portraits[face.advisor()].ifPresent(texture -> batch.draw(texture, head.x(), height - head.bottom(), head.width(),
                head.height(), face.mood() * PORTRAIT_CELL, PORTRAIT_TOP + row * PORTRAIT_CELL + PORTRAIT_SKIP,
                PORTRAIT_CELL, PORTRAIT_SHOWN, false, false));
        speech.ifPresent(texture -> batch.draw(texture, box.x(), height - box.bottom(), box.width(), box.height()));
        smallFont.setColor(Color.BLACK);
        smallFont.draw(batch, face.remark(), box.x() + 12 * s, height - (box.y() + 12 * s), box.width() - 24 * s,
                Align.left, true);
        smallFont.setColor(Color.WHITE);
        batch.end();
    }

    private static Color ink(Tone tone) {
        return switch (tone) {
            case BLACK -> Color.BLACK;
            case GOOD -> GREEN_INK;
            case BAD -> HOT_INK;
            case FAINT -> FAINT_INK;
            case LINK -> BLUE_INK;
            case PURPLE -> PURPLE_INK;
            case GOLD -> GOLD_INK;
            case ALERT -> Color.RED;
            case RED -> new Color(0.93f * 0.8f, 0.42f * 0.8f, 0.38f * 0.8f, 1);
            case BLUE -> new Color(0.47f * 0.8f, 0.42f * 0.8f, 0.85f * 0.8f, 1);
            case TEAL -> new Color(0.25f * 0.8f, 0.62f * 0.8f, 0.58f * 0.8f, 1);
            case GREEN -> new Color(0.25f * 0.8f, 0.65f * 0.8f, 0.25f * 0.8f, 1);
            case GREY -> new Color(0.62f * 0.8f, 0.62f * 0.8f, 0.58f * 0.8f, 1);
            case YELLOW -> new Color(0.72f * 0.8f, 0.68f * 0.8f, 0.36f * 0.8f, 1);
            case TECH -> TECH_INK;
            case QUEUE -> QUEUE_INK;
            case ORANGE -> ORANGE_INK;
            default -> INK;
        };
    }

    void label(Label label, int width, int height) {
        Rect bounds = label.bounds();
        boolean title = label.role() == TextRole.SCREEN_TITLE;
        boolean era = label.role() == TextRole.ADVISOR_ERA;
        BitmapFont used = label.role() == TextRole.ADVISOR ? smallFont : font;
        int align = label.align() == TextAlign.CENTER ? Align.center : label.align() == TextAlign.RIGHT ? Align.right
                : Align.left;
        String text = label.text();
        if (title) {
            // Заголовок вразрядку, как в оригинале.
            StringBuilder spaced = new StringBuilder();
            for (char letter : text.toCharArray()) {
                spaced.append(letter).append(letter == ' ' ? "   " : "  ");
            }
            text = spaced.toString().trim();
        }
        project(width, height);
        batch.begin();
        float scale = used.getData().scaleX;
        used.getData().setScale(title ? scale * 1.5f : era ? scale * 1.6f : scale);
        Color tint = ink(label.tone());
        if (label.tone() == Tone.PLAYER) {
            Color base = civColor.apply(label.player());
            tint = label.highlighted() ? base : new Color(base).mul(0.55f, 0.55f, 0.55f, 1);
        } else if (label.tone() == Tone.ORANGE && label.role() == TextRole.ADVISOR && label.text().length() > 0
                && !label.highlighted()) {
            tint = new Color(0.93f, 0.50f, 0.25f, 1);
        }
        used.setColor(title ? INK : tint);
        used.draw(batch, text, bounds.x(), height - bounds.y(), 0, text.length(), bounds.width(), align, false, "...");
        used.setColor(Color.WHITE);
        used.getData().setScale(scale);
        batch.end();
    }

    /** Строка списка: фон листа уже с линейками, под курсором — лёгкая подсветка. */
    void row(Row row, int width, int height) {
        if (!row.hovered()) {
            return;
        }
        Rect bounds = row.bounds();
        fill(bounds.x(), height - bounds.bottom(), bounds.width(), bounds.height(), ROW_HOVER, width, height);
    }

    private void cityIcon(int[] source, Rect bounds, int height) {
        float h = bounds.height();
        float w = h * source[2] / source[3];
        icons.ifPresent(texture -> batch.draw(texture, bounds.x(), height - bounds.bottom(), w, h, source[0], source[1],
                source[2], source[3], false, false));
    }

    void picture(Picture picture, int width, int height) {
        Rect bounds = picture.bounds();
        project(width, height);
        batch.begin();
        batch.setColor(Color.WHITE);
        switch (picture.kind()) {
            case CITY_ICON -> cityIcon(CITY_ICONS[picture.id()], bounds, height);
            case CITIZEN -> {
                if (heads != null && heads.available()) {
                    heads.draw(batch, picture.id(), picture.era(), picture.index(), picture.mood(), bounds.x(),
                            height - bounds.bottom(), bounds.height());
                }
            }
            case UNIT_ICON -> {
                if (units != null) {
                    units.drawIcon(batch, font, picture.key(), bounds.x(), height - bounds.bottom(), bounds.height(),
                            playerColor.apply(picture.owner()));
                }
            }
            case RESOURCE -> resources.ifPresent(texture -> {
                int icon = picture.id();
                if (icon >= 0 && (icon / 6 + 1) * 50 <= texture.getHeight()) {
                    batch.draw(texture, bounds.x(), height - bounds.bottom(), bounds.width(), bounds.height(),
                            icon % 6 * 50, icon / 6 * 50, 50, 50, false, false);
                }
            });
            case TECH -> techIcon(picture.key()).ifPresent(texture -> batch.draw(texture, bounds.x(),
                    height - bounds.bottom(), bounds.width(), bounds.height()));
            case PEDIA -> {
                Optional<Texture>[] variants = picture.key().isEmpty() ? null : pediaSmall(picture.key());
                Optional<Texture> icon = variants == null || variants.length == 0 ? Optional.empty()
                        : variants[variants.length == 4 ? Math.min(3, picture.era()) : 0];
                if (icon.isPresent()) {
                    batch.draw(icon.get(), bounds.x(), height - bounds.bottom(), bounds.width(), bounds.height());
                } else if (units != null && !picture.fallback().isEmpty()) {
                    // Без записи в цивилопедии у юнита остаётся значок с карты.
                    units.drawIcon(batch, font, picture.fallback(), bounds.x(), height - bounds.bottom(), bounds.height(),
                            playerColor.apply(picture.owner()));
                }
            }
            case OPTIONAL_SIGN -> optionalSign.ifPresent(texture -> batch.draw(texture, bounds.x(), height - bounds.bottom(),
                    bounds.width(), bounds.height(), 5, 1, 21, 21, false, false));
            case LEADER_HEAD -> {
                if (leaders != null && leaders.hasHead(picture.owner())) {
                    leaders.drawHead(batch, picture.owner(), picture.era(), picture.mood(), bounds.x(),
                            height - bounds.bottom(), bounds.height());
                } else {
                    batch.end();
                    plainHead(picture, width, height);
                    batch.begin();
                }
            }
            case SELECT_RING -> {
                batch.end();
                plainRing(picture, width, height);
                batch.begin();
            }
            case FOREIGN_PANEL -> foreignPanel.ifPresent(texture -> batch.draw(texture, bounds.x(), height - bounds.bottom(),
                    bounds.width(), bounds.height(), 1 + picture.id() * 224, 1, 222, 236, false, false));
            case METER -> meter.ifPresent(texture -> batch.draw(texture, bounds.x(), height - bounds.bottom(),
                    bounds.width(), bounds.height(), 1, 1, 73, 13, false, false));
            case ARROW_DOT -> arrow.ifPresent(texture -> batch.draw(texture, bounds.x(), height - bounds.bottom(),
                    bounds.width(), bounds.height(), 1, 1, 50, 13, false, false));
            default -> {
            }
        }
        batch.end();
    }

    /** Белая табличка с подписью места под курсором, в тонкой чёрной рамке. */
    void tooltip(dev.game4x.gui.Tooltip tip, int width, int height) {
        Rect bounds = tip.bounds();
        fill(bounds.x() - 1, height - bounds.bottom() - 1, bounds.width() + 2, bounds.height() + 2, Color.BLACK, width, height);
        fill(bounds.x(), height - bounds.bottom(), bounds.width(), bounds.height(), Color.WHITE, width, height);
        project(width, height);
        batch.begin();
        smallFont.setColor(Color.BLACK);
        smallFont.draw(batch, tip.text(), bounds.x() + 4, height - bounds.y() - 2);
        smallFont.setColor(Color.WHITE);
        batch.end();
    }

    /** Рамка технологии из листа {@code techboxes}: столбцы — известна, изучается, можно изучать, закрыта. */
    void techBox(dev.game4x.gui.TechBox box, int width, int height) {
        int[][][] boxesAt = TECH_BOXES;
        int[] cell = boxesAt[Math.min(3, box.era())][box.size()];
        Rect bounds = box.bounds();
        project(width, height);
        batch.begin();
        batch.setColor(Color.WHITE);
        boxes.ifPresent(texture -> batch.draw(texture, bounds.x(), height - bounds.bottom(), bounds.width(),
                bounds.height(), cell[0] + box.state() * 189, cell[1], cell[2], cell[3], false, false));
        batch.end();
    }

    /** Кнопка соседней эпохи: плашка, стрелка снаружи от неё и подпись «To …». */
    void eraStep(Button button, int width, int height) {
        Rect bounds = button.bounds();
        float s = bounds.width() / 128f;
        boolean back = button.command() == 0;
        float arrowX = back ? bounds.x() - 42 * s : bounds.x() + 126 * s;
        int state = button.hovered() ? 1 : 0;
        project(width, height);
        batch.begin();
        batch.setColor(Color.WHITE);
        nav.ifPresent(texture -> {
            batch.draw(texture, bounds.x(), height - bounds.bottom(), bounds.width(), bounds.height(), 1, 1 + state * 34,
                    128, 33, false, false);
            batch.draw(texture, arrowX, height - (bounds.y() + (33 + 9) / 2f * s), 44 * s, 9 * s,
                    1 + (back ? 0 : 1) * 45, 103, 44, 9, false, false);
        });
        smallFont.setColor(Color.BLACK);
        smallFont.draw(batch, button.text(), bounds.x(), height - (bounds.y() + 10 * s), bounds.width(), Align.center, false);
        smallFont.setColor(Color.WHITE);
        batch.end();
    }

    private IntFunction<Color> civColor = player -> Color.GRAY;
    private PlainAdvisorPainter plain;

    void setPlain(PlainAdvisorPainter plain) {
        this.plain = plain;
    }

    private void plainHead(Picture picture, int width, int height) {
        plain.picture(picture, width, height);
    }

    private void plainRing(Picture picture, int width, int height) {
        plain.picture(picture, width, height);
    }

    /** Флажок панели внешнего советника из листа {@code 3checkboxes-USE}: обычный, под курсором, отмечен. */
    void checkbox(dev.game4x.gui.Checkbox box, int width, int height) {
        Rect bounds = box.bounds();
        int state = box.checked() ? 2 : box.hovered() ? 1 : 0;
        project(width, height);
        batch.begin();
        batch.setColor(Color.WHITE);
        checks.ifPresent(texture -> batch.draw(texture, bounds.x(), height - bounds.bottom(), bounds.width(),
                bounds.height(), 1 + state * 16, 1, 15, 15, false, false));
        batch.end();
    }

    void slider(Slider slider, int width, int height) {
        Rect bounds = slider.bounds();
        float s = bounds.width() / 190f;
        float knob = bounds.x() + bounds.width() * slider.percent() / 100f;
        project(width, height);
        batch.begin();
        batch.setColor(Color.WHITE);
        int[] source = CITY_ICONS[slider.science() ? 0 : 1];
        float h = (slider.science() ? 26 : 16) * s;
        Rect at = new Rect(knob - 7 * s, bounds.y() + (slider.science() ? 0 : 9 * s), h * source[2] / source[3], h);
        cityIcon(source, at, height);
        // «−» и «+» между дорожками; под курсором — второе состояние.
        signs.ifPresent(texture -> {
            float x = bounds.x() - 3 * s;
            float minusTop = bounds.y() + (slider.science() ? 15 : 29) * s;
            float plusTop = bounds.y() + (slider.science() ? 11 : 25) * s;
            batch.draw(texture, x, height - (minusTop + MINUS_H * s), SIGN_W * s, MINUS_H * s,
                    1 + (slider.sign() < 0 ? 12 : 0), 2, SIGN_W, MINUS_H, false, false);
            batch.draw(texture, bounds.x() + 169 * s, height - (plusTop + PLUS_H * s), SIGN_W * s, PLUS_H * s,
                    1 + (slider.sign() > 0 ? 12 : 0), 9, SIGN_W, PLUS_H, false, false);
        });
        batch.end();
    }

    @Override
    public void dispose() {
        for (Optional<Texture> texture : backgrounds) {
            texture.ifPresent(Texture::dispose);
        }
        for (Optional<Texture> texture : scienceBackgrounds) {
            texture.ifPresent(Texture::dispose);
        }
        for (Optional<Texture> texture : portraits) {
            texture.ifPresent(Texture::dispose);
        }
        setTechIcons(java.util.Map.of());
        for (Optional<Texture> texture : java.util.Arrays.asList(exit, tabs, speech, icons, signs, resources, meter, arrow,
                boxes, nav, optionalSign, foreignPanel, checks)) {
            texture.ifPresent(Texture::dispose);
        }
    }
}

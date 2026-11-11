package dev.game4x.desktop;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.graphics.g2d.GlyphLayout;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.graphics.glutils.ShapeRenderer;
import com.fasterxml.jackson.databind.JsonNode;

import java.util.ArrayList;
import java.util.List;

/**
 * Экран статистики записанной партии (меню игры → «Statistics»): ряд выбранной метрики по замерам для каждой державы
 * — тот же {@code series} отчёта, что пишет {@link GameRecord}, свой счёт экран не ведёт. Сверху — метрики (щелчок
 * или ←/→), линия человека толще, вертикальные метки — ходы с комментариями (F10). Закрывается Esc, Enter или щелчком
 * по «Close». Это инструмент разбора партии, поэтому туман ряды не прячет.
 */
final class StatsScreen {

    /** Метрики экрана: имя в отчёте ({@code Metric} строчными) и подпись. */
    static final String[][] METRICS = {
            {"cities", "Cities"}, {"citizens", "Citizens"}, {"territory", "Territory"}, {"score", "Score"},
            {"techs", "Techs"}, {"gold", "Gold"}, {"income", "Income"}, {"shields", "Shields"},
            {"commerce", "Commerce"}, {"science", "Science"}, {"culture", "Culture"}, {"units", "Units"},
            {"offense", "Offense"}, {"defense", "Defense"}};

    private static final Color BACK = new Color(0.08f, 0.09f, 0.11f, 0.98f);
    private static final Color GRID = new Color(1, 1, 1, 0.12f);
    private static final Color NOTE = new Color(1f, 0.85f, 0.3f, 0.5f);
    private static final Color TAB = new Color(1, 1, 1, 0.08f);
    private static final Color TAB_ON = new Color(0.35f, 0.55f, 0.85f, 0.8f);
    /** Свои цвета линий: цвета держав на карте у соседей по списку бывают одинаковыми. */
    private static final Color[] LINES = {
            Color.valueOf("4e9cf5"), Color.valueOf("f5a623"), Color.valueOf("7ed321"), Color.valueOf("e8505b"),
            Color.valueOf("b07cf2"), Color.valueOf("50e3c2"), Color.valueOf("f8e71c"), Color.valueOf("f78fc6"),
            Color.valueOf("a0a0a0"), Color.valueOf("8b572a")};
    private static final float PAD = 24;
    private static final float TAB_HEIGHT = 26;

    private final BitmapFont font;
    private final GlyphLayout layout = new GlyphLayout();
    private boolean open;
    private int metric;
    private JsonNode series;
    private JsonNode turns;
    private String human = "";
    private final List<String> notes = new ArrayList<>();
    private final List<Integer> noteTurns = new ArrayList<>();
    /** Прямоугольники вкладок и кнопки «Close» в координатах экрана с началом внизу: x, y, ширина, высота. */
    private final float[][] tabs = new float[METRICS.length][4];
    private final float[] close = new float[4];

    StatsScreen(BitmapFont font) {
        this.font = font;
    }

    void open(GameRecord record, String humanCiv) {
        series = record.series();
        turns = record.sampleTurns();
        human = humanCiv;
        notes.clear();
        noteTurns.clear();
        for (String note : record.notes()) {
            notes.add(note);
            int colon = note.indexOf(':');
            noteTurns.add(colon > 0 ? Integer.parseInt(note.substring(0, colon)) : 0);
        }
        open = true;
    }

    boolean isOpen() {
        return open;
    }

    void close() {
        open = false;
    }

    void step(int by) {
        metric = Math.floorMod(metric + by, METRICS.length);
    }

    /** Щелчок по экрану: {@code x}, {@code y} — от левого верхнего угла, как у {@code Gdx.input}. */
    void click(int x, int y, int screenHeight) {
        float fy = screenHeight - y;
        for (int i = 0; i < tabs.length; i++) {
            if (inside(tabs[i], x, fy)) {
                metric = i;
                return;
            }
        }
        if (inside(close, x, fy)) {
            open = false;
        }
    }

    private static boolean inside(float[] r, float x, float y) {
        return x >= r[0] && x < r[0] + r[2] && y >= r[1] && y < r[1] + r[3];
    }

    void draw(ShapeRenderer shapes, SpriteBatch batch, int width, int height) {
        Color[] colors = LINES;
        if (!open) {
            return;
        }
        String key = METRICS[metric][0];
        List<String> civs = new ArrayList<>();
        series.fieldNames().forEachRemaining(civs::add);
        int samples = turns.size();
        double max = 1;
        double min = 0;
        for (String civ : civs) {
            for (JsonNode value : series.path(civ).path(key)) {
                max = Math.max(max, value.asDouble());
                min = Math.min(min, value.asDouble());
            }
        }
        int lastTurn = samples == 0 ? 1 : Math.max(1, turns.get(samples - 1).asInt());
        // Шкала из четырёх делений: у целых метрик — целые деления.
        double step = Math.max(1, Math.ceil((max - min) / 4));
        max = min + step * 4;

        // Вкладки метрик: раскладка до рисования, чтобы прямоугольники совпадали со щелчками этого кадра.
        float x = PAD;
        float tabY = height - PAD - TAB_HEIGHT;
        for (int i = 0; i < METRICS.length; i++) {
            layout.setText(font, METRICS[i][1]);
            float w = layout.width + 16;
            if (x + w > width - PAD) {
                x = PAD;
                tabY -= TAB_HEIGHT + 4;
            }
            tabs[i][0] = x;
            tabs[i][1] = tabY;
            tabs[i][2] = w;
            tabs[i][3] = TAB_HEIGHT;
            x += w + 4;
        }
        layout.setText(font, "Close");
        close[2] = layout.width + 20;
        close[3] = TAB_HEIGHT;
        close[0] = width - PAD - close[2];
        close[1] = PAD;
        float legendWidth = 170;
        float left = PAD + 50;
        float right = width - PAD - legendWidth;
        float noteLines = Math.min(notes.size(), 5);
        float bottom = PAD + TAB_HEIGHT + 12 + noteLines * (font.getLineHeight() + 2) + 24;
        float top = tabY - 16;

        shapes.getProjectionMatrix().setToOrtho2D(0, 0, width, height);
        shapes.updateMatrices();
        batch.getProjectionMatrix().setToOrtho2D(0, 0, width, height);
        Gdx.gl.glEnable(GL20.GL_BLEND);
        shapes.begin(ShapeRenderer.ShapeType.Filled);
        shapes.setColor(BACK);
        shapes.rect(0, 0, width, height);
        for (int i = 0; i < METRICS.length; i++) {
            shapes.setColor(i == metric ? TAB_ON : TAB);
            shapes.rect(tabs[i][0], tabs[i][1], tabs[i][2], tabs[i][3]);
        }
        shapes.setColor(TAB);
        shapes.rect(close[0], close[1], close[2], close[3]);
        shapes.end();

        shapes.begin(ShapeRenderer.ShapeType.Line);
        shapes.setColor(GRID);
        for (int line = 0; line <= 4; line++) {
            float y = bottom + (top - bottom) * line / 4;
            shapes.line(left, y, right, y);
        }
        shapes.setColor(NOTE);
        for (int turn : noteTurns) {
            float nx = left + (right - left) * Math.min(turn, lastTurn) / lastTurn;
            shapes.line(nx, bottom, nx, top);
        }
        shapes.end();

        shapes.begin(ShapeRenderer.ShapeType.Filled);
        double range = max - min;
        for (int player = 0; player < civs.size(); player++) {
            JsonNode values = series.path(civs.get(player)).path(key);
            shapes.setColor(colors[player % colors.length]);
            float thickness = civs.get(player).equals(human) ? 3.5f : 1.5f;
            for (int i = 1; i < Math.min(samples, values.size()); i++) {
                float x0 = left + (right - left) * turns.get(i - 1).asInt() / lastTurn;
                float x1 = left + (right - left) * turns.get(i).asInt() / lastTurn;
                float y0 = (float) (bottom + (top - bottom) * (values.get(i - 1).asDouble() - min) / range);
                float y1 = (float) (bottom + (top - bottom) * (values.get(i).asDouble() - min) / range);
                shapes.rectLine(x0, y0, x1, y1, thickness);
            }
        }
        // Значки легенды.
        for (int player = 0; player < civs.size(); player++) {
            shapes.setColor(colors[player % colors.length]);
            shapes.rect(right + 16, top - 14 - player * (font.getLineHeight() + 4), 12, 10);
        }
        shapes.end();

        batch.begin();
        for (int i = 0; i < METRICS.length; i++) {
            font.setColor(Color.WHITE);
            font.draw(batch, METRICS[i][1], tabs[i][0] + 8, tabs[i][1] + TAB_HEIGHT - 6);
        }
        font.draw(batch, "Close", close[0] + 10, close[1] + TAB_HEIGHT - 6);
        for (int line = 0; line <= 4; line++) {
            float y = bottom + (top - bottom) * line / 4;
            font.draw(batch, format(min + range * line / 4), PAD, y + font.getCapHeight() / 2);
        }
        font.draw(batch, "turn 0", left, bottom - 6);
        layout.setText(font, "turn " + lastTurn);
        font.draw(batch, "turn " + lastTurn, right - layout.width, bottom - 6);
        for (int player = 0; player < civs.size(); player++) {
            JsonNode values = series.path(civs.get(player)).path(key);
            String last = values.isEmpty() ? "-" : format(values.get(values.size() - 1).asDouble());
            String label = civs.get(player) + (civs.get(player).equals(human) ? " (you)" : "") + "  " + last;
            font.draw(batch, label, right + 34, top - 4 - player * (font.getLineHeight() + 4));
        }
        float noteY = PAD + TAB_HEIGHT + 12 + noteLines * (font.getLineHeight() + 2);
        if (!notes.isEmpty()) {
            font.setColor(NOTE.r, NOTE.g, NOTE.b, 1);
            for (int i = Math.max(0, notes.size() - 5); i < notes.size(); i++) {
                font.draw(batch, "Turn " + notes.get(i), PAD, noteY);
                noteY -= font.getLineHeight() + 2;
            }
            font.setColor(Color.WHITE);
        }
        font.draw(batch, "Left/Right: metric   Esc: close", PAD, PAD + font.getCapHeight());
        batch.end();
    }

    private static String format(double value) {
        return value == Math.rint(value) ? Long.toString((long) value) : String.format(java.util.Locale.ROOT, "%.1f", value);
    }
}

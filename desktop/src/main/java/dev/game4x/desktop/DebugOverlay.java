package dev.game4x.desktop;

import dev.game4x.rendercommon.UnitNames;
import dev.game4x.civ3render.Civ3UnitRenderer;
import dev.game4x.rendercommon.IsoProjection;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.graphics.glutils.ShapeRenderer;
import dev.game4x.core.ai.CitySites;
import dev.game4x.core.ai.MilitaryPower;
import dev.game4x.core.ai.ProductionPlanner;
import dev.game4x.core.data.UnitOrder;
import dev.game4x.core.grid.GridTopology;
import dev.game4x.core.mechanics.CityProduction;
import dev.game4x.core.mechanics.CityYield;
import dev.game4x.core.mechanics.CombatRules;
import dev.game4x.core.diplomacy.DiplomacyRules;
import dev.game4x.core.mechanics.MoodRules;
import dev.game4x.core.view.MapSnapshot;
import dev.game4x.core.world.World;

/**
 * Отладочный слой поверх игры (F9 или {@code -Ds4x.debug=on}): то, чего игроку не показывают, а
 * разработчику нужно видеть.
 * <ul>
 *   <li>Приоритеты производства города (открытого или под курсором): все варианты, которые оценил
 *       {@link ProductionPlanner}, по убыванию оценки; длина полосы — оценка, цветные куски — слагаемые
 *       ({@link ProductionPlanner.Term}). Считается так же, как у ИИ и наместника, но без нужд военного
 *       замысла ({@code MilitaryDemand}): их знает только военный ИИ в свой ход.</li>
 *   <li>Числа города: урожай, запас щитов, настроение, угроза рядом, защита клетки.</li>
 *   <li>Приказы юнитов линиями до цели: «идти» и «тянуть дорогу» — цветом владельца, поход и набег —
 *       красным, перевозка и охрана — голубым.</li>
 *   <li>Таблица держав: города, юниты, казна, наука, оценка армии глазами ИИ ({@link MilitaryPower}), войны.</li>
 *   <li>Под курсором — оценка места под город для активного игрока ({@link CitySites}) и сила защиты клетки.</li>
 * </ul>
 * Читает мир и планировщики ИИ напрямую, мимо снимка: это инструмент, а не часть клиента игры.
 */
final class DebugOverlay {

    private static final int ROWS = 12;
    private static final float ROW = 30;
    private static final float PANEL_W = 500;
    private static final float BAR_X = 250;
    /** От верха панели города до первой строки вариантов. */
    private static final float HEAD = 106;
    private static final float BAR_W = 235;
    private static final Color BACK = new Color(0.05f, 0.06f, 0.09f, 0.86f);
    private static final Color PICKED = new Color(1f, 1f, 1f, 0.12f);
    private static final Color DIM = new Color(0.72f, 0.74f, 0.78f, 1);
    /** Цвет слагаемого по номеру {@link ProductionPlanner.Term}: военные — красные, рост — зелёные и так далее. */
    private static final Color[] TERM_COLORS = {
            new Color(0.95f, 0.25f, 0.25f, 1), new Color(0.95f, 0.5f, 0.3f, 1), new Color(0.35f, 0.55f, 0.95f, 1),
            new Color(0.85f, 0.2f, 0.55f, 1), new Color(0.7f, 0.1f, 0.1f, 1), new Color(0.2f, 0.75f, 0.85f, 1),
            new Color(0.15f, 0.45f, 0.7f, 1), new Color(0.45f, 0.8f, 0.3f, 1), new Color(0.75f, 0.6f, 0.35f, 1),
            new Color(0.7f, 0.45f, 0.9f, 1), new Color(0.95f, 0.85f, 0.3f, 1), new Color(0.95f, 0.7f, 0.15f, 1),
            new Color(0.2f, 0.6f, 0.25f, 1), new Color(0.6f, 0.6f, 0.65f, 1), new Color(0.85f, 0.4f, 0.4f, 1),
            new Color(0.4f, 0.4f, 0.4f, 1)};

    private boolean on = "on".equals(System.getProperty("s4x.debug"));

    /** Варианты производства города, для которого считали в последний раз, по убыванию оценки. */
    private Object rowsFor;
    private int rowsCity = World.NONE;
    private int rowCount;
    private final String[] rowName = new String[ROWS];
    private final int[] rowTurns = new int[ROWS];
    private final long[] rowScore = new long[ROWS];
    private final long[][] rowTerms = new long[ROWS][ProductionPlanner.Term.values().length];
    private final boolean[] rowCurrent = new boolean[ROWS];
    private int options;
    private String chosen = "";
    /** Оценки мест под город активного игрока и армии — на один снимок мира. */
    private Object sitesFor;
    private int sitesPlayer = World.NONE;
    private CitySites sites;
    private MilitaryPower forces;

    boolean on() {
        return on;
    }

    void toggle() {
        on = !on;
    }

    /** Пересчитывает варианты производства, если город или мир с прошлого раза сменились. */
    private void rows(World world, Object snapshot, int city) {
        if (rowsFor == snapshot && rowsCity == city) {
            return;
        }
        rowsFor = snapshot;
        rowsCity = city;
        rowCount = 0;
        options = 0;
        int owner = world.cities().owner(city);
        int building = world.cities().construction(city);
        int unit = world.cities().build(city);
        ProductionPlanner.Weights weights = ProductionPlanner.Weights.DEFAULT;
        ProductionPlanner.Choice choice = ProductionPlanner.choose(world, city, new CitySites(world, owner),
                weights.forces(world), weights, (isBuilding, index, turns, terms, score) -> {
                    if (score <= 0) {
                        return;
                    }
                    options++;
                    // Вставка в отсортированный по убыванию список; при равенстве раньше тот, кого увидели раньше.
                    int at = rowCount;
                    while (at > 0 && rowScore[at - 1] < score) {
                        at--;
                    }
                    if (at >= ROWS) {
                        return;
                    }
                    long[] spare = rowTerms[Math.min(rowCount, ROWS - 1)];
                    for (int i = Math.min(rowCount, ROWS - 1); i > at; i--) {
                        rowName[i] = rowName[i - 1];
                        rowTurns[i] = rowTurns[i - 1];
                        rowScore[i] = rowScore[i - 1];
                        rowTerms[i] = rowTerms[i - 1];
                        rowCurrent[i] = rowCurrent[i - 1];
                    }
                    rowTerms[at] = spare;
                    System.arraycopy(terms, 0, spare, 0, spare.length);
                    rowName[at] = isBuilding ? world.buildings().get(index).name()
                            : UnitNames.display(world.unitTypes().get(index).id());
                    rowTurns[at] = turns;
                    rowScore[at] = score;
                    rowCurrent[at] = isBuilding ? building == index : building == World.NONE && unit == index;
                    rowCount = Math.min(ROWS, rowCount + 1);
                });
        chosen = choice.building() != World.NONE ? world.buildings().get(choice.building()).name()
                : choice.unitType() != World.NONE
                ? UnitNames.display(world.unitTypes().get(choice.unitType()).id()) : "nothing";
    }

    private void evaluations(World world, Object snapshot, int player) {
        if (sitesFor != snapshot || sitesPlayer != player) {
            sitesFor = snapshot;
            sitesPlayer = player;
            sites = new CitySites(world, player);
            forces = ProductionPlanner.Weights.DEFAULT.forces(world);
        }
    }

    /**
     * Линии приказов юнитов — в координатах карты; вызывать вне {@code begin()}/{@code end()}, проекция
     * {@code shapes} — камера карты.
     */
    void drawOrders(ShapeRenderer shapes, MapSnapshot map, IsoProjection iso, Color[] playerColors, float dx, float dy,
                    float mapWidth, float mapHeight) {
        if (!on) {
            return;
        }
        GridTopology grid = map.grid();
        Gdx.gl.glEnable(GL20.GL_BLEND);
        Gdx.gl.glLineWidth(2);
        shapes.begin(ShapeRenderer.ShapeType.Line);
        for (int unit = 0; unit < map.units().unitSlots(); unit++) {
            if (!map.units().unitExists(unit)) {
                continue;
            }
            UnitOrder order = map.units().unitOrder(unit);
            int goal = map.units().unitGoal(unit);
            if (goal == MapSnapshot.NONE || goal < 0 || goal >= grid.tileCount() || order == UnitOrder.NONE
                    || order == UnitOrder.FORTIFY || order == UnitOrder.SENTRY || order == UnitOrder.INTERCEPT) {
                continue;
            }
            Color owner = playerColors[map.units().unitOwner(unit) % playerColors.length];
            switch (order) {
                case ASSAULT, RAID, HUNT -> shapes.setColor(1f, 0.15f, 0.1f, 0.9f);
                case FERRY, ESCORT -> shapes.setColor(0.2f, 0.9f, 1f, 0.9f);
                default -> shapes.setColor(owner.r, owner.g, owner.b, 0.9f);
            }
            int tile = map.units().unitTile(unit);
            float x = iso.worldX(grid.x(tile), grid.y(tile));
            float y = iso.worldY(grid.x(tile), grid.y(tile));
            // Короткой дорогой: на замкнутой карте цель бывает «через край».
            float toX = iso.worldX(grid.x(goal), grid.y(goal)) - x;
            float toY = iso.worldY(grid.x(goal), grid.y(goal)) - y;
            toX = grid.wrapsX() && Math.abs(toX) > mapWidth / 2 ? toX - Math.signum(toX) * mapWidth : toX;
            toY = grid.wrapsY() && Math.abs(toY) > mapHeight / 2 ? toY - Math.signum(toY) * mapHeight : toY;
            shapes.line(x + dx, y + dy, x + toX + dx, y + toY + dy);
            // Цель — ромбик.
            float gx = x + toX + dx;
            float gy = y + toY + dy;
            shapes.line(gx - 10, gy, gx, gy + 5);
            shapes.line(gx, gy + 5, gx + 10, gy);
            shapes.line(gx + 10, gy, gx, gy - 5);
            shapes.line(gx, gy - 5, gx - 10, gy);
        }
        shapes.end();
        Gdx.gl.glLineWidth(1);
    }

    /**
     * Панели в координатах экрана: державы слева, город справа.
     *
     * @param snapshot снимок, по которому клиент сейчас рисует: пока он тот же, ничего не пересчитывается
     * @param city     город, чьи приоритеты показать, или {@link World#NONE}
     * @param hovered  клетка под курсором или -1
     * @param scenes   идут ли сейчас сцены (мир на экране отстаёт от настоящего)
     */
    void drawPanels(ShapeRenderer shapes, SpriteBatch batch, BitmapFont font, int width, int height, World world,
                    MapSnapshot snapshot, int activePlayer, int city, int hovered, boolean scenes) {
        if (!on || world.playerCount() == 0) {
            return;
        }
        evaluations(world, snapshot, activePlayer);
        boolean cityShown = city != World.NONE && city < world.cities().count();
        if (cityShown) {
            rows(world, snapshot, city);
        }
        int players = 0;
        for (int player = 0; player < world.playerCount(); player++) {
            players += world.cityCountOf(player) > 0 || units(world, player) > 0 ? 1 : 0;
        }
        float playersH = 22 + 18 * (players + 1) + 26;
        float playersX = 12;
        float playersTop = height - 130;
        float cityX = width - PANEL_W - 12;
        float cityTop = height - 60;
        float cityH = HEAD + rowCount * ROW + 62;

        shapes.getProjectionMatrix().setToOrtho2D(0, 0, width, height);
        shapes.updateMatrices();
        Gdx.gl.glEnable(GL20.GL_BLEND);
        shapes.begin(ShapeRenderer.ShapeType.Filled);
        shapes.setColor(BACK);
        shapes.rect(playersX, playersTop - playersH, 640, playersH);
        if (cityShown) {
            shapes.rect(cityX, cityTop - cityH, PANEL_W, cityH);
            long best = rowCount == 0 ? 1 : Math.max(1, rowScore[0]);
            for (int row = 0; row < rowCount; row++) {
                float y = cityTop - HEAD - row * ROW;
                if (rowCurrent[row]) {
                    shapes.setColor(PICKED);
                    shapes.rect(cityX + 4, y - ROW + 2, PANEL_W - 8, ROW - 2);
                }
                // Длина полосы — оценка; куски — доли положительных слагаемых.
                long positive = 0;
                for (long term : rowTerms[row]) {
                    positive += Math.max(0, term);
                }
                float length = BAR_W * rowScore[row] / best;
                float x = cityX + BAR_X;
                for (int term = 0; term < rowTerms[row].length && positive > 0; term++) {
                    if (rowTerms[row][term] > 0) {
                        float part = length * rowTerms[row][term] / positive;
                        shapes.setColor(TERM_COLORS[term % TERM_COLORS.length]);
                        shapes.rect(x, y - 13, part, 10);
                        x += part;
                    }
                }
            }
            // Легенда: цвет каждого слагаемого.
            ProductionPlanner.Term[] terms = ProductionPlanner.Term.values();
            for (int term = 0; term < terms.length; term++) {
                shapes.setColor(TERM_COLORS[term % TERM_COLORS.length]);
                shapes.rect(cityX + 10 + term % 5 * 96, cityTop - cityH + 50 - term / 5 * 15, 8, 8);
            }
        }
        shapes.end();

        batch.getProjectionMatrix().setToOrtho2D(0, 0, width, height);
        batch.begin();
        float y = playersTop - 8;
        font.setColor(Color.WHITE);
        font.draw(batch, "DEBUG (F9)  turn " + world.turn() + (scenes ? "  scenes playing: map shows the world before them"
                : ""), playersX + 8, y);
        y -= 20;
        font.setColor(DIM);
        String[] heads = {"player", "cities", "units", "gold", "sci%", "attack", "defense", "at war with"};
        float[] columns = {8, 150, 200, 250, 305, 350, 410, 480};
        for (int i = 0; i < heads.length; i++) {
            font.draw(batch, heads[i], playersX + columns[i], y);
        }
        for (int player = 0; player < world.playerCount(); player++) {
            int count = units(world, player);
            if (world.cityCountOf(player) == 0 && count == 0) {
                continue;
            }
            y -= 18;
            font.setColor(player == activePlayer ? Color.WHITE : DIM);
            StringBuilder wars = new StringBuilder();
            for (int other = 0; other < world.playerCount(); other++) {
                if (other != player && !world.victory().playerDefeated(other) && DiplomacyRules.atWar(world, player, other)) {
                    wars.append(wars.length() == 0 ? "" : ", ").append(snapshot.players().playerName(other));
                }
            }
            String[] cells = {snapshot.players().playerName(player), Integer.toString(world.cityCountOf(player)),
                    Integer.toString(count), Integer.toString(world.players().playerGold(player)),
                    Integer.toString(world.players().playerScienceRate(player)),
                    Long.toString(forces.attack(player) / MilitaryPower.SCALE),
                    Long.toString(forces.defense(player) / MilitaryPower.SCALE),
                    wars.length() > 22 ? wars.substring(0, 22) + "…" : wars.toString()};
            for (int i = 0; i < cells.length; i++) {
                font.draw(batch, cells[i], playersX + columns[i], y);
            }
        }
        y -= 22;
        font.setColor(Color.WHITE);
        if (hovered >= 0) {
            int score = sites.score(hovered);
            font.draw(batch, "tile (" + world.map().grid().x(hovered) + ", " + world.map().grid().y(hovered)
                    + "): city site score " + (score == CitySites.NO_SITE ? "none" : Integer.toString(score))
                    + ", defense power " + CombatRules.defensePower(world, hovered), playersX + 8, y);
        }

        if (cityShown) {
            int owner = world.cities().owner(city);
            int cost = CityProduction.buildCost(world, city);
            int stock = world.cities().shieldStock(city);
            ProductionPlanner.Weights weights = ProductionPlanner.Weights.DEFAULT;
            long mood = MoodRules.mood(world, city);
            float top = cityTop - 8;
            font.setColor(Color.WHITE);
            font.draw(batch, world.cities().name(city) + " (" + snapshot.players().playerName(owner) + ", size "
                    + world.cities().population(city) + "): production priorities", cityX + 10, top);
            font.setColor(DIM);
            font.draw(batch, "food " + CityYield.cityFood(world, city) + "  shields " + CityYield.cityShields(world, city)
                    + "  commerce " + CityYield.cityCommerce(world, city) + "  stock " + stock + "/" + cost
                    + (MoodRules.disorder(world, city) ? "  DISORDER" : ""), cityX + 10, top - 18);
            font.draw(batch, "mood " + MoodRules.happy(mood) + "/" + MoodRules.content(mood) + "/"
                    + MoodRules.unhappy(mood) + "  enemy attack near " + MilitaryPower.attackNear(world, owner,
                    world.cities().tile(city), weights.threatRadius(), weights.peaceThreatPercent()) / MilitaryPower.SCALE
                    + "  tile defense " + CombatRules.defensePower(world, world.cities().tile(city)), cityX + 10, top - 36);
            font.setColor(ProductionPlanner.committed(world, city) ? Color.ORANGE : Color.WHITE);
            font.draw(batch, ProductionPlanner.committed(world, city)
                    ? "planner would pick " + chosen + ", but the build is over half done: kept"
                    : "planner picks " + chosen + " (" + options + " options scored, every turn)", cityX + 10, top - 54);
            font.setColor(DIM);
            font.draw(batch, "option", cityX + 10, top - 74);
            font.draw(batch, "turns", cityX + 160, top - 74);
            font.draw(batch, "score", cityX + 200, top - 74);
            for (int row = 0; row < rowCount; row++) {
                float line = cityTop - HEAD - row * ROW;
                font.setColor(rowCurrent[row] ? Color.WHITE : DIM);
                String name = rowName[row].length() > 16 ? rowName[row].substring(0, 16) : rowName[row];
                font.draw(batch, name, cityX + 10, line);
                font.draw(batch, Integer.toString(rowTurns[row]), cityX + 160, line);
                font.draw(batch, Long.toString(rowScore[row]), cityX + 200, line);
                StringBuilder terms = new StringBuilder();
                for (ProductionPlanner.Term term : ProductionPlanner.Term.values()) {
                    if (rowTerms[row][term.ordinal()] != 0) {
                        terms.append(term.name().toLowerCase()).append(' ').append(rowTerms[row][term.ordinal()])
                                .append("  ");
                    }
                }
                font.setColor(DIM);
                font.draw(batch, terms.toString(), cityX + BAR_X, line - 14);
            }
            ProductionPlanner.Term[] terms = ProductionPlanner.Term.values();
            for (int term = 0; term < terms.length; term++) {
                font.draw(batch, terms[term].name().toLowerCase(), cityX + 22 + term % 5 * 96,
                        cityTop - cityH + 60 - term / 5 * 15);
            }
        }
        font.setColor(Color.WHITE);
        batch.end();
    }

    private static int units(World world, int player) {
        int count = 0;
        for (int unit = 0; unit < world.units().slots(); unit++) {
            count += world.units().exists(unit) && world.units().owner(unit) == player ? 1 : 0;
        }
        return count;
    }
}

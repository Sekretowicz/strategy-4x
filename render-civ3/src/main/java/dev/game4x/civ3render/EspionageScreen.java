package dev.game4x.civ3render;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.utils.Align;
import com.badlogic.gdx.utils.Disposable;
import com.badlogic.gdx.Gdx;
import dev.game4x.assets.civ3.Civ3Install;
import dev.game4x.core.data.MissionDef;
import dev.game4x.core.diplomacy.DiplomacyRules;
import dev.game4x.core.diplomacy.EspionageRules;
import dev.game4x.core.diplomacy.EspionageRules.Mission;
import dev.game4x.core.view.MapSnapshot;
import dev.game4x.core.world.World;

import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;
import java.util.random.RandomGenerator;

/**
 * Экран шпионажа по снимку оригинала (Play the World, {@code civ3PTW/Art/Espionage}): слева знакомые державы
 * со значками посольства и шпиона, посередине вид миссии (дипломатическая или шпионская), сами миссии и
 * «активы» игрока, справа города выбранной державы, режим риска и «Execute». Миссии и их исполнителей
 * задают правила ({@link EspionageRules}, из .biq — секция ESPN); что недоступно, бледное. Цена миссии — в
 * «Operational Costs» (у рискованной — по режиму риска), «Execute» проводит миссию броском переданного генератора,
 * итог сообщает клиент. О миссии, механики которой в ядре ещё нет, экран говорит строкой внизу.
 *
 * <p>Части экрана — из листа {@code X_ESPIONAGE PARTS.PCX} (строки держав в трёх состояниях, значки, полосы,
 * флажки) и {@code X_ESPIONAGE PARTS2.PCX} (отмеченный флажок); места — по снимку оригинала.
 */
public final class EspionageScreen implements Disposable {

    /** Что проведено: клиент берёт новый снимок мира и сообщает итог. */
    public interface Listener {
        /** @param result итог {@link EspionageRules#perform}: {@link EspionageRules#outcome}, украденная технология */
        void performed(int target, int mission, int city, int result);
    }

    private static final int WIDTH = 1024;
    private static final int HEIGHT = 768;
    /** Строки держав: левый верхний угол первой, шаг, сколько видно; вырезки листа — обычная, выбранная, под курсором. */
    private static final int CIV_X = 54;
    private static final int CIV_Y = 92;
    private static final int CIV_STEP = 58;
    private static final int CIV_ROWS = 10;
    private static final int CIV_W = 321;
    private static final int CIV_H = 48;
    private static final int[] CIV_CELL_Y = {0, 56, 336};
    /** Значки посольства и шпиона (24×23) в листе и их место в строке. */
    private static final int ICON_W = 24;
    private static final int ICON_H = 23;
    private static final int EMBASSY_CELL_Y = 121;
    private static final int SPY_CELL_Y = 158;
    private static final int ICON_Y = 14;
    private static final int EMBASSY_X = 254;
    private static final int SPY_X = 226;
    /** Значок державы (32 точки высотой) и имя в строке. */
    private static final int FLAG_X = 3;
    private static final int FLAG_Y = 8;
    private static final int FLAG_H = 32;
    private static final int NAME_X = 58;
    private static final int NAME_Y = 17;
    /** Полоса прокрутки списка держав: стрелки у её верха и низа. */
    private static final int SCROLL_X = 12;
    private static final int SCROLL_W = 30;
    private static final int SCROLL_TOP = 94;
    private static final int SCROLL_BOTTOM = 688;
    /** Полосы 256×24: обычная, выбранная, бледная — строки листа. */
    private static final int BAR_W = 256;
    private static final int BAR_H = 24;
    private static final int BAR_NORMAL_Y = 195;
    private static final int BAR_SELECTED_Y = 230;
    private static final int BAR_FAINT_Y = 300;
    /** Флажки 24×23: открытый и бледный — в листе частей, отмеченный и под курсором — в {@code PARTS2}. */
    private static final int BOX_W = 24;
    private static final int BOX_H = 23;
    private static final int BOX_X = 291;
    private static final int BOX_OPEN_Y = 249;
    private static final int BOX_FAINT_Y = 283;
    private static final int BOX_HOVER_Y = 0;
    private static final int BOX_CHECKED_Y = 25;
    /** Средняя панель: вид миссии, миссии, активы. */
    private static final int MID_X = 395;
    private static final int TYPE_Y = 90;
    private static final int TYPE_BOX_Y = 107;
    private static final int[] TYPE_BOX_X = {403, 527};
    private static final int MISSIONS_Y = 137;
    private static final int MISSION_Y = 161;
    private static final int MISSION_STEP = 32;
    private static final int MISSION_BOX_X = 402;
    /** Подпись справа от флажка. */
    private static final int LABEL_X = 30;
    private static final int ASSETS_Y = 504;
    private static final int TREASURY_X = 401;
    private static final int TREASURY_Y = 546;
    private static final int TREASURY_W = 212;
    private static final int ASSET_LINES_Y = 576;
    private static final int ASSET_STEP = 23;
    /** Правая панель: города выбранной державы, режим риска, «Execute» и «Cancel». */
    private static final int RIGHT_X = 713;
    private static final int CITY_X = 717;
    private static final int CITY_Y = 107;
    private static final int CITY_STEP = 24;
    private static final int CITY_ROWS = 13;
    private static final int CITY_ARROW_X = 976;
    private static final int COSTS_Y = 500;
    private static final int RISK_BOX_X = 728;
    private static final int RISK_Y = 526;
    private static final int RISK_STEP = 32;
    private static final int EXECUTE_Y = 640;
    private static final int[] ACTION_BOX_X = {728, 858};
    /** Кнопки выхода внизу справа ({@code X-o_ALLstates-sprite.pcx}, как у окон): согласие и крестик. */
    private static final int EXIT_Y = 730;
    private static final int OK_X = 960;
    private static final int OK_W = 19;
    private static final int CANCEL_X = 996;
    private static final int CANCEL_W = 15;
    private static final int EXIT_H = 19;
    /** Строка о миссии под курсором и об итоге. */
    private static final int STATUS_Y = 692;
    private static final String[] RISKS = {"Immediately", "Carefully", "Safely"};
    /** Цвета сняты со снимка оригинала: заголовки и города — чёрные, открытое — светлое, закрытое — серое. */
    private static final Color INK = Color.BLACK;
    private static final Color LIGHT_INK = new Color(1f, 0.98f, 0.89f, 1);
    private static final Color FAINT_INK = new Color(0.72f, 0.70f, 0.66f, 1);
    private static final Color NAME_INK = new Color(1f, 0.96f, 0.81f, 1);

    private final LeaderArt leaders;
    private final BitmapFont font;
    private final Listener listener;
    /** Кубики миссий — генератор клиента (тот же, что у боя). */
    private final Supplier<RandomGenerator> dice;
    private final Optional<Texture> background;
    private final Optional<Texture> parts;
    private final Optional<Texture> checked;
    private final Optional<Texture> exit;
    private final Optional<Texture> upArrow;
    private final Optional<Texture> downArrow;

    private World world;
    private int me = World.NONE;
    /** Знакомые державы по порядку номеров и прокрутка их списка. */
    private int[] targets = new int[0];
    private int civScroll;
    private int target = World.NONE;
    private boolean spy;
    private int mission = -1;
    /** Города выбранной державы: столица первой, дальше по порядку основания. */
    private int[] cities = new int[0];
    private int cityScroll;
    private int city = World.NONE;
    private int risk = -1;
    private String status = "";
    private float originX;
    private float originY;
    private float scale = 1;

    public EspionageScreen(Optional<Civ3Install> civ3, LeaderArt leaders, BitmapFont font, Supplier<RandomGenerator> dice,
                    Listener listener) {
        this.leaders = leaders;
        this.font = font;
        this.dice = dice;
        this.listener = listener;
        background = load(civ3, "Art/Espionage/X_ESPIONAGEbkg.pcx");
        parts = load(civ3, "Art/Espionage/X_ESPIONAGE PARTS.PCX");
        checked = load(civ3, "Art/Espionage/X_ESPIONAGE PARTS2.PCX");
        exit = load(civ3, "Art/X-o_ALLstates-sprite.pcx");
        upArrow = load(civ3, "Art/Diplomacy/uparrow.pcx");
        downArrow = load(civ3, "Art/Diplomacy/downarrow.pcx");
    }

    private static Optional<Texture> load(Optional<Civ3Install> civ3, String path) {
        return civ3.flatMap(install -> install.art(path)).map(Civ3TerrainRenderer::toTexture);
    }

    /** Есть ли листы экрана; без них он не открывается. */
    public boolean available() {
        return background.isPresent() && parts.isPresent();
    }

    public boolean isOpen() {
        return world != null;
    }

    /** Открывает экран игрока {@code player}; {@code first} — какую державу выбрать сразу ({@link World#NONE} — первую). */
    public void open(World inWorld, int player, int first) {
        world = inWorld;
        me = player;
        int[] known = new int[world.playerCount()];
        int count = 0;
        for (int other = 0; other < world.playerCount(); other++) {
            if (other != player && other != world.barbarianPlayer() && world.hasContact(player, other)
                    && (world.cityCountOf(other) > 0 || world.unitCountOf(other) > 0)) {
                known[count++] = other;
            }
        }
        targets = java.util.Arrays.copyOf(known, count);
        civScroll = 0;
        spy = !EspionageRules.diplomaticAdvance(world, me) && EspionageRules.intelligenceCenter(world, me);
        mission = -1;
        risk = -1;
        status = targets.length == 0 ? "We don't know of any other civilizations." : "";
        selectTarget(first != World.NONE && contains(targets, first) ? first : count > 0 ? targets[0] : World.NONE);
    }

    public void close() {
        world = null;
    }

    private static boolean contains(int[] values, int value) {
        for (int each : values) {
            if (each == value) {
                return true;
            }
        }
        return false;
    }

    private void selectTarget(int player) {
        target = player;
        city = World.NONE;
        cityScroll = 0;
        if (player == World.NONE) {
            cities = new int[0];
            return;
        }
        int capital = DiplomacyRules.capital(world, player);
        int[] list = new int[world.cityCount()];
        int count = 0;
        if (capital != World.NONE) {
            list[count++] = capital;
        }
        for (int each = 0; each < world.cityCount(); each++) {
            if (world.cityOwner(each) == player && each != capital) {
                list[count++] = each;
            }
        }
        cities = java.util.Arrays.copyOf(list, count);
        if (mission >= 0 && !offered(mission)) {
            mission = -1;
            risk = -1;
        }
    }

    // ---- Для проверки по кадру

    /** Вид миссии: шпионская или дипломатическая, если он открыт. */
    public void chooseSpy(boolean spies) {
        if (isOpen() && typeOpen(spies)) {
            spy = spies;
            mission = -1;
        }
    }

    /** Выбирает миссию по номеру в правилах, если она сейчас открыта. */
    public void chooseMission(int index) {
        if (isOpen() && index >= 0 && index < missions().size() && offered(index)) {
            mission = index;
            risk = -1;
        }
    }

    /** Выбирает город по счёту в списке. */
    public void chooseCity(int index) {
        if (isOpen() && index >= 0 && index < cities.length) {
            city = cities[index];
        }
    }

    /** Выбирает режим риска ({@link EspionageRules#IMMEDIATELY}...), если миссия рискованная. */
    public void chooseRisk(int level) {
        if (isOpen() && risky() && level >= 0 && level < RISKS.length) {
            risk = level;
        }
    }

    /** Жмёт «Execute», если можно. */
    public void pressExecute() {
        if (isOpen() && ready()) {
            execute();
        }
    }

    // ---- Правила

    private List<MissionDef> missions() {
        return world.rules().diplomacy().missions();
    }

    private boolean typeOpen(boolean spies) {
        return spies ? EspionageRules.intelligenceCenter(world, me) : EspionageRules.diplomaticAdvance(world, me);
    }

    private Mission verdict(int index, int inCity) {
        return target == World.NONE ? Mission.NO_PLAYER
                : EspionageRules.canPerform(world, me, target, index, spy, inCity);
    }

    /**
     * Открыта ли миссия выбранной державе: правила пускают (даже если механики ещё нет или посольству мешают
     * деньги и война — о причине скажет строка внизу).
     */
    private boolean offered(int index) {
        Mission verdict = verdict(index, World.NONE);
        return verdict == Mission.OK || verdict == Mission.NOT_IMPLEMENTED || verdict == Mission.EMBASSY_REFUSED;
    }

    private boolean needsCity() {
        return mission >= 0 && EspionageRules.needsCity(missions().get(mission));
    }

    private boolean risky() {
        return mission >= 0 && EspionageRules.risky(missions().get(mission));
    }

    /** Можно ли нажать «Execute»: миссия выбрана, у неё есть город (если нужен) и режим риска (если нужен). */
    private boolean ready() {
        return mission >= 0 && (!needsCity() || city != World.NONE) && (!risky() || risk >= 0);
    }

    private void execute() {
        int inCity = needsCity() ? city : World.NONE;
        Mission verdict = EspionageRules.canPerform(world, me, target, mission, spy, inCity, risk);
        if (verdict == Mission.OK) {
            int result = EspionageRules.perform(world, me, target, mission, spy, inCity, risk, dice.get());
            int done = mission;
            mission = -1;
            risk = -1;
            status = "";
            listener.performed(target, done, inCity, result);
        } else {
            status = reason(verdict);
        }
    }

    /** Цена выбранной миссии в режиме риска; -1 — не посчитать (нет города, нет механики). */
    private int cost(int level) {
        return mission < 0 || target == World.NONE ? -1
                : EspionageRules.cost(world, me, target, mission, needsCity() ? city : World.NONE, level);
    }

    private String reason(Mission verdict) {
        return switch (verdict) {
            case NOT_IMPLEMENTED -> "This mission is not in the game yet.";
            case EMBASSY_REFUSED -> embassyReason();
            case NO_GOLD -> "We need " + cost(risk) + " gold for this mission.";
            case BARRED -> "Our last agent there was caught. We must wait before trying again.";
            case NO_CAPITAL -> "They have no capital.";
            case NO_CITY -> "Select a city first.";
            case NO_RISK -> "Choose how carefully to act.";
            case ALREADY -> "Already done.";
            case NO_EMBASSY -> "Diplomatic missions need an embassy with them.";
            case NO_SPY -> "We have no spy there.";
            case NO_CENTER -> "Spy missions need an Intelligence Agency.";
            case NO_TECH -> "We lack the diplomatic advance.";
            case WRONG_AGENT -> spy ? "Diplomats only." : "Spies only.";
            case NO_CONTACT -> "We have not met them.";
            default -> "";
        };
    }

    private String embassyReason() {
        return switch (DiplomacyRules.canEstablishEmbassy(world, me, target)) {
            case AT_WAR -> "We are at war with them.";
            case NO_CAPITAL -> "They have no capital.";
            default -> "Diplomatic missions are currently unavailable.";
        };
    }

    // ---- Ввод

    public void layout(int screenWidth, int screenHeight) {
        scale = Math.min(1f, Math.min(screenWidth / (float) WIDTH, screenHeight / (float) HEIGHT));
        originX = (screenWidth - WIDTH * scale) / 2;
        originY = (screenHeight - HEIGHT * scale) / 2;
    }

    private float sx(float x) {
        return originX + x * scale;
    }

    private float sy(float yFromTop) {
        return originY + (HEIGHT - yFromTop) * scale;
    }

    private static boolean inside(float fx, float fy, float x, float y, float w, float h) {
        return fx >= x && fx < x + w && fy >= y && fy < y + h;
    }

    /** Колесо мыши: над правой панелью листает города, иначе — державы. */
    public void scroll(int amount, int x) {
        if (!isOpen()) {
            return;
        }
        if ((x - originX) / scale >= RIGHT_X) {
            cityScroll = Math.max(0, Math.min(Math.max(0, cities.length - CITY_ROWS), cityScroll + amount));
        } else {
            civScroll = Math.max(0, Math.min(Math.max(0, targets.length - CIV_ROWS), civScroll + amount));
        }
    }

    /** Щелчок; {@code yDown} — от верхнего края окна. @return закрыт ли экран этим щелчком */
    public boolean click(int x, int yDown, int screenHeight) {
        float fx = (x - originX) / scale;
        float fy = HEIGHT - (screenHeight - yDown - originY) / scale;
        if (inside(fx, fy, OK_X, EXIT_Y, OK_W, EXIT_H) || inside(fx, fy, CANCEL_X, EXIT_Y, CANCEL_W, EXIT_H)) {
            close();
            return true;
        }
        if (inside(fx, fy, SCROLL_X, SCROLL_TOP, SCROLL_W, 40)) {
            scroll(-1, x);
            return false;
        }
        if (inside(fx, fy, SCROLL_X, SCROLL_BOTTOM - 40, SCROLL_W, 40)) {
            scroll(1, x);
            return false;
        }
        int row = civRowAt(fx, fy);
        if (row >= 0) {
            selectTarget(targets[row]);
            status = "";
            return false;
        }
        for (int type = 0; type < 2; type++) {
            if (inside(fx, fy, TYPE_BOX_X[type], TYPE_BOX_Y, BOX_W + 100, BOX_H) && typeOpen(type == 1)) {
                chooseSpy(type == 1);
                status = "";
                return false;
            }
        }
        int line = missionAt(fx, fy);
        if (line >= 0) {
            if (offered(line)) {
                mission = line;
                risk = -1;
                status = "";
            } else {
                status = reason(verdict(line, World.NONE));
            }
            return false;
        }
        if (inside(fx, fy, CITY_ARROW_X, CITY_Y, 26, 24)) {
            cityScroll = Math.max(0, cityScroll - 1);
            return false;
        }
        if (inside(fx, fy, CITY_ARROW_X, CITY_Y + CITY_ROWS * CITY_STEP - 24, 26, 24)) {
            scroll(1, (int) sx(RIGHT_X));
            return false;
        }
        int cityRow = cityRowAt(fx, fy);
        if (cityRow >= 0) {
            city = cities[cityRow];
            return false;
        }
        for (int level = 0; level < RISKS.length; level++) {
            if (risky() && inside(fx, fy, RISK_BOX_X, RISK_Y + level * RISK_STEP, BOX_W + 160, BOX_H)) {
                risk = level;
                return false;
            }
        }
        if (inside(fx, fy, ACTION_BOX_X[0], EXECUTE_Y, BOX_W + 80, BOX_H) && ready()) {
            execute();
            return false;
        }
        if (inside(fx, fy, ACTION_BOX_X[1], EXECUTE_Y, BOX_W + 80, BOX_H) && mission >= 0) {
            mission = -1;
            risk = -1;
            status = "";
        }
        return false;
    }

    private int civRowAt(float fx, float fy) {
        for (int i = 0; i < CIV_ROWS && civScroll + i < targets.length; i++) {
            if (inside(fx, fy, CIV_X, CIV_Y + i * CIV_STEP, CIV_W, CIV_H)) {
                return civScroll + i;
            }
        }
        return -1;
    }

    private int missionAt(float fx, float fy) {
        for (int i = 0; i < missions().size(); i++) {
            if (inside(fx, fy, MISSION_BOX_X, MISSION_Y + i * MISSION_STEP, 260, BOX_H)) {
                return i;
            }
        }
        return -1;
    }

    private int cityRowAt(float fx, float fy) {
        for (int i = 0; i < CITY_ROWS && cityScroll + i < cities.length; i++) {
            if (inside(fx, fy, CITY_X, CITY_Y + i * CITY_STEP, BAR_W, BAR_H)) {
                return cityScroll + i;
            }
        }
        return -1;
    }

    // ---- Отрисовка

    /**
     * @param map    снимок мира: имена держав, городов и казна
     * @param colors цвета игроков: заглушка значка державы
     */
    public void draw(SpriteBatch batch, int screenWidth, int screenHeight, MapSnapshot map, Color[] colors, int mouseX,
              int mouseYDown) {
        layout(screenWidth, screenHeight);
        float fx = (mouseX - originX) / scale;
        float fy = HEIGHT - (screenHeight - mouseYDown - originY) / scale;
        batch.getProjectionMatrix().setToOrtho2D(0, 0, screenWidth, screenHeight);
        Gdx.gl.glEnable(GL20.GL_BLEND);
        Gdx.gl.glBlendFunc(GL20.GL_SRC_ALPHA, GL20.GL_ONE_MINUS_SRC_ALPHA);
        batch.begin();
        batch.setColor(Color.WHITE);
        background.ifPresent(texture -> batch.draw(texture, originX, originY, WIDTH * scale, HEIGHT * scale));

        font.getData().setScale(1.5f);
        text(batch, "ESPIONAGE", 0, 18, WIDTH, Align.center, INK);
        font.getData().setScale(1);

        drawCivs(batch, map, colors, fx, fy);
        drawMissions(batch, fx, fy);
        drawAssets(batch, map);
        drawCities(batch, map, fx, fy);
        drawActions(batch, fx, fy);

        int hoveredMission = missionAt(fx, fy);
        // Под курсором открытая миссия — её описание, закрытая — почему закрыта.
        String line = !status.isEmpty() ? status
                : hoveredMission < 0 ? ""
                : offered(hoveredMission) ? missions().get(hoveredMission).description()
                : reason(verdict(hoveredMission, World.NONE));
        text(batch, line, 0, STATUS_Y, WIDTH, Align.center, INK);

        exit.ifPresent(texture -> {
            int ok = inside(fx, fy, OK_X, EXIT_Y, OK_W, EXIT_H) ? 1 : 0;
            int cancel = inside(fx, fy, CANCEL_X, EXIT_Y, CANCEL_W, EXIT_H) ? 1 : 0;
            batch.draw(texture, sx(OK_X), sy(EXIT_Y + EXIT_H), OK_W * scale, EXIT_H * scale, 1 + ok * 36, 1, OK_W,
                    EXIT_H, false, false);
            batch.draw(texture, sx(CANCEL_X), sy(EXIT_Y + EXIT_H), CANCEL_W * scale, EXIT_H * scale, 21 + cancel * 36,
                    1, CANCEL_W, EXIT_H, false, false);
        });
        font.setColor(Color.WHITE);
        batch.end();
    }

    private void drawCivs(SpriteBatch batch, MapSnapshot map, Color[] colors, float fx, float fy) {
        int hover = civRowAt(fx, fy);
        if (civScroll > 0) {
            upArrow.ifPresent(texture -> part(batch, texture, SCROLL_X + 2, SCROLL_TOP + 2, 26, 24, 0, 0, 26, 24));
        }
        if (civScroll + CIV_ROWS < targets.length) {
            downArrow.ifPresent(texture -> part(batch, texture, SCROLL_X + 2, SCROLL_BOTTOM - 26, 26, 24, 0, 0, 26,
                    24));
        }
        for (int i = 0; i < CIV_ROWS && civScroll + i < targets.length; i++) {
            int player = targets[civScroll + i];
            int state = player == target ? 1 : civScroll + i == hover ? 2 : 0;
            float top = CIV_Y + i * CIV_STEP;
            part(batch, parts.get(), CIV_X, top, CIV_W, CIV_H, 2, CIV_CELL_Y[state], CIV_W, CIV_H);
            if (!leaders.drawIcon(batch, player, sx(CIV_X + FLAG_X), sy(top + FLAG_Y + FLAG_H), FLAG_H * scale)) {
                // Без значка — квадрат цвета державы: светлый кусок полосы, окрашенный в её цвет.
                batch.setColor(colors[player % colors.length]);
                part(batch, parts.get(), CIV_X + FLAG_X + 3, top + FLAG_Y, FLAG_H, FLAG_H, 10, BAR_NORMAL_Y + 8, 8, 8);
                batch.setColor(Color.WHITE);
            }
            text(batch, map.playerName(player), CIV_X + NAME_X, top + NAME_Y, CIV_W - 120, Align.left, NAME_INK);
            if (world.hasEmbassy(me, player)) {
                 part(batch, parts.get(), CIV_X + EMBASSY_X, top + ICON_Y, ICON_W, ICON_H, 1, EMBASSY_CELL_Y, ICON_W,
                        ICON_H);
            }
            if (EspionageRules.hasSpy(world, me, player)) {
                part(batch, parts.get(), CIV_X + SPY_X, top + ICON_Y, ICON_W, ICON_H, 1, SPY_CELL_Y, ICON_W, ICON_H);
            }
        }
    }

    private void drawMissions(SpriteBatch batch, float fx, float fy) {
        text(batch, "Select Mission Type", MID_X, TYPE_Y, 0, Align.left, INK);
        String[] types = {"Diplomatic", "Spy"};
        for (int type = 0; type < 2; type++) {
            boolean open = typeOpen(type == 1);
            boolean on = spy == (type == 1);
             box(batch, TYPE_BOX_X[type], TYPE_BOX_Y, open, on && open,
                    open && inside(fx, fy, TYPE_BOX_X[type], TYPE_BOX_Y, BOX_W + 100, BOX_H));
             text(batch, types[type], TYPE_BOX_X[type] + LABEL_X, TYPE_BOX_Y + 4, 0, Align.left,
                    open ? LIGHT_INK : FAINT_INK);
        }
        text(batch, "Select Mission", MID_X, MISSIONS_Y, 0, Align.left, INK);
        int hover = missionAt(fx, fy);
        for (int i = 0; i < missions().size(); i++) {
            boolean open = typeOpen(spy) && offered(i);
            float top = MISSION_Y + i * MISSION_STEP;
            box(batch, MISSION_BOX_X, top, open, open && i == mission, open && i == hover);
             text(batch, missions().get(i).name(), MISSION_BOX_X + LABEL_X, top + 4, 0, Align.left,
                    open ? LIGHT_INK : FAINT_INK);
        }
    }

    private void drawAssets(SpriteBatch batch, MapSnapshot map) {
        text(batch, map.playerName(me) + " - Assets", MID_X, ASSETS_Y, 0, Align.left, INK);
        text(batch, "Treasury", MID_X + 8, ASSETS_Y + 21, 0, Align.left, INK);
        part(batch, parts.get(), TREASURY_X, TREASURY_Y, TREASURY_W, BAR_H, 1, BAR_NORMAL_Y, TREASURY_W, BAR_H);
        text(batch, world.playerGold(me) + " Gold", TREASURY_X + 9, TREASURY_Y + 6, 0, Align.left, INK);
        String[] lines = {"Diplomatic Advance: " + yes(EspionageRules.diplomaticAdvance(world, me)),
                "Espionage Advance:  " + yes(EspionageRules.espionageAdvance(world, me)),
                "Intelligence Center: " + yes(EspionageRules.intelligenceCenter(world, me)),
                // Опыта у шпионов в ядре нет: все обычные, и шансы у них — обычного шпиона.
                "Spy Experience: Regular"};
        for (int i = 0; i < lines.length; i++) {
            text(batch, lines[i], MID_X + 8, ASSET_LINES_Y + i * ASSET_STEP, 0, Align.left, LIGHT_INK);
        }
    }

    private static String yes(boolean value) {
        return value ? "Yes" : "No";
    }

    private void drawCities(SpriteBatch batch, MapSnapshot map, float fx, float fy) {
        text(batch, "Select City", RIGHT_X, TYPE_Y, 0, Align.left, INK);
        int hover = cityRowAt(fx, fy);
        for (int i = 0; i < CITY_ROWS; i++) {
            float top = CITY_Y + i * CITY_STEP;
            int index = cityScroll + i;
            int cell = index >= cities.length ? BAR_FAINT_Y : cities[index] == city ? BAR_SELECTED_Y : BAR_NORMAL_Y;
            part(batch, parts.get(), CITY_X, top, BAR_W, BAR_H, 1, cell, BAR_W, BAR_H);
            if (index < cities.length) {
                 text(batch, map.cityName(cities[index]), CITY_X + 11, top + 5, 0, Align.left,
                        index == hover ? LIGHT_INK : INK);
            }
        }
        if (cityScroll > 0) {
            upArrow.ifPresent(texture -> part(batch, texture, CITY_ARROW_X, CITY_Y, 26, 24, 0, 0, 26, 24));
        }
        if (cityScroll + CITY_ROWS < cities.length) {
            downArrow.ifPresent(texture -> part(batch, texture, CITY_ARROW_X, CITY_Y + CITY_ROWS * CITY_STEP - 24, 26,
                    24, 0, 0, 26, 24));
        }
    }

    private void drawActions(SpriteBatch batch, float fx, float fy) {
        boolean risky = risky();
        // У миссии без режима риска цена одна — в заголовке; у рискованной — у каждого режима.
        int single = risky ? -1 : cost(World.NONE);
         text(batch, "Operational Costs" + (single >= 0 ? ": " + single + " Gold" : ""), RIGHT_X, COSTS_Y, 0,
                Align.left, INK);
        for (int level = 0; level < RISKS.length; level++) {
            float top = RISK_Y + level * RISK_STEP;
             box(batch, RISK_BOX_X, top, risky, risky && level == risk,
                    risky && inside(fx, fy, RISK_BOX_X, top, BOX_W + 160, BOX_H));
            int price = risky ? cost(level) : -1;
             text(batch, RISKS[level] + (price >= 0 ? " (" + price + " Gold)" : ""), RISK_BOX_X + LABEL_X, top + 4, 0,
                    Align.left, risky ? LIGHT_INK : FAINT_INK);
        }
        String[] actions = {"Execute", "Cancel"};
        boolean[] open = {ready(), mission >= 0};
        for (int i = 0; i < 2; i++) {
             box(batch, ACTION_BOX_X[i], EXECUTE_Y, open[i], false,
                    open[i] && inside(fx, fy, ACTION_BOX_X[i], EXECUTE_Y, BOX_W + 80, BOX_H));
             text(batch, actions[i], ACTION_BOX_X[i] + LABEL_X, EXECUTE_Y + 4, 0, Align.left,
                    open[i] ? LIGHT_INK : FAINT_INK);
        }
    }

    /** Флажок: бледный — закрыт, отмеченный — оранжевый, под курсором — голубой. */
    private void box(SpriteBatch batch, float x, float y, boolean open, boolean on, boolean hover) {
        if (open && (on || hover) && checked.isPresent()) {
            part(batch, checked.get(), x, y, BOX_W, BOX_H, 0, on ? BOX_CHECKED_Y : BOX_HOVER_Y, BOX_W, BOX_H);
        } else {
            part(batch, parts.get(), x, y, BOX_W, BOX_H, BOX_X, open ? BOX_OPEN_Y : BOX_FAINT_Y, BOX_W, BOX_H);
        }
    }

    /** Кусок листа в точку экрана оригинала ({@code y} — верх, от верхнего края). */
    private void part(SpriteBatch batch, Texture sheet, float x, float y, float w, float h, int cellX, int cellY,
                      int cellW, int cellH) {
        batch.draw(sheet, sx(x), sy(y + h), w * scale, h * scale, cellX, cellY, cellW, cellH, false, false);
    }

    /** Строка; {@code y} — верх строки от верхнего края экрана оригинала. */
    private void text(SpriteBatch batch, String value, float x, float y, float width, int align, Color color) {
        font.setColor(color);
        font.draw(batch, value, sx(x), sy(y), width * scale, align, false);
    }

    @Override
    public void dispose() {
        background.ifPresent(Texture::dispose);
        parts.ifPresent(Texture::dispose);
        checked.ifPresent(Texture::dispose);
        exit.ifPresent(Texture::dispose);
        upArrow.ifPresent(Texture::dispose);
        downArrow.ifPresent(Texture::dispose);
    }
}

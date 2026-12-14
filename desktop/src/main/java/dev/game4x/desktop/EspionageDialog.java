package dev.game4x.desktop;

import dev.game4x.core.data.MissionDef;
import dev.game4x.core.diplomacy.DiplomacyRules;
import dev.game4x.core.diplomacy.EspionageRules;
import dev.game4x.core.diplomacy.EspionageRules.Mission;
import dev.game4x.core.view.MapSnapshot;
import dev.game4x.core.world.World;
import dev.game4x.gui.EspionageScreen;
import dev.game4x.gui.FrameInput;
import dev.game4x.gui.Render;
import dev.game4x.gui.UiAction;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Supplier;
import java.util.random.RandomGenerator;

/**
 * Игра на экране шпионажа: какие державы знакомы, какие миссии открыты и почему закрыты, цены, выбор и проведение миссии
 * ({@link EspionageRules}, кубики клиента). Раскладку и ввод ведёт общий {@link EspionageScreen}, рисует
 * {@link Render}; здесь каждый кадр собирается {@link EspionageScreen.View} и исполняются действия экрана.
 */
final class EspionageDialog {
    /** Что проведено: клиент берёт новый снимок мира и сообщает итог. */
    interface Listener {
        /** @param result итог {@link EspionageRules#perform}: {@link EspionageRules#outcome}, украденная технология */
        void performed(int target, int mission, int city, int result);
    }

    private static final String[] RISKS = {"Immediately", "Carefully", "Safely"};

    private final EspionageScreen screen = new EspionageScreen();
    private final Supplier<RandomGenerator> dice;
    private final Listener listener;

    private World world;
    private MapSnapshot map;
    private int me = World.NONE;
    private int[] targets = new int[0];
    private int target = World.NONE;
    private boolean spy;
    private int mission = -1;
    /** Города выбранной державы: столица первой, дальше по порядку основания. */
    private int[] cities = new int[0];
    private int city = World.NONE;
    private int risk = -1;
    private String status = "";

    EspionageDialog(Supplier<RandomGenerator> dice, Listener listener) {
        this.dice = dice;
        this.listener = listener;
    }

    boolean isOpen() {
        return world != null && screen.isOpen();
    }

    /** Открывает экран игрока {@code player}; {@code first} — какую державу выбрать сразу ({@link World#NONE} — первую). */
    void open(World inWorld, int player, int first, MapSnapshot snapshot) {
        world = inWorld;
        map = snapshot;
        me = player;
        int[] known = new int[world.playerCount()];
        int count = 0;
        for (int other = 0; other < world.playerCount(); other++) {
            if (other != player && other != world.barbarianPlayer() && world.diplomacy().hasContact(player, other)
                    && (world.cityCountOf(other) > 0 || world.units().countOf(other) > 0)) {
                known[count++] = other;
            }
        }
        targets = Arrays.copyOf(known, count);
        spy = !EspionageRules.diplomaticAdvance(world, me) && EspionageRules.intelligenceCenter(world, me);
        mission = -1;
        risk = -1;
        status = targets.length == 0 ? "We don't know of any other civilizations." : "";
        selectTarget(first != World.NONE && contains(targets, first) ? first : count > 0 ? targets[0] : World.NONE);
        screen.open();
    }

    void close() {
        world = null;
        screen.close();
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
        if (player == World.NONE) {
            cities = new int[0];
            return;
        }
        int capital = DiplomacyRules.capital(world, player);
        int[] list = new int[world.cities().count()];
        int count = 0;
        if (capital != World.NONE) {
            list[count++] = capital;
        }
        for (int each = 0; each < world.cities().count(); each++) {
            if (world.cities().owner(each) == player && each != capital) {
                list[count++] = each;
            }
        }
        cities = Arrays.copyOf(list, count);
        if (mission >= 0 && !offered(mission)) {
            mission = -1;
            risk = -1;
        }
    }

    // ---- Для проверки по кадру

    void chooseSpy(boolean spies) {
        if (isOpen() && typeOpen(spies)) {
            spy = spies;
            mission = -1;
        }
    }

    void chooseMission(int index) {
        if (isOpen() && index >= 0 && index < missions().size() && offered(index)) {
            mission = index;
            risk = -1;
        }
    }

    void chooseCity(int index) {
        if (isOpen() && index >= 0 && index < cities.length) {
            city = cities[index];
        }
    }

    void chooseRisk(int level) {
        if (isOpen() && risky() && level >= 0 && level < RISKS.length) {
            risk = level;
        }
    }

    void pressExecute() {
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

    private static String yes(boolean value) {
        return value ? "Yes" : "No";
    }

    // ---- Экран

    private EspionageScreen.View view() {
        List<EspionageScreen.Civ> civs = new ArrayList<>();
        int selected = -1;
        for (int i = 0; i < targets.length; i++) {
            civs.add(new EspionageScreen.Civ(targets[i], map.players().playerName(targets[i]), world.diplomacy().hasEmbassy(me, targets[i]),
                    EspionageRules.hasSpy(world, me, targets[i])));
            if (targets[i] == target) {
                selected = i;
            }
        }
        List<EspionageScreen.Mission> shown = new ArrayList<>();
        boolean typeOpen = typeOpen(spy);
        for (int i = 0; i < missions().size(); i++) {
            boolean open = typeOpen && offered(i);
            // Под курсором открытая миссия — её описание, закрытая — почему закрыта.
            String hint = open ? missions().get(i).description() : reason(verdict(i, World.NONE));
            shown.add(new EspionageScreen.Mission(missions().get(i).name(), open, open && i == mission, hint));
        }
        List<String> assets = List.of("Diplomatic Advance: " + yes(EspionageRules.diplomaticAdvance(world, me)),
                "Espionage Advance:  " + yes(EspionageRules.espionageAdvance(world, me)),
                "Intelligence Center: " + yes(EspionageRules.intelligenceCenter(world, me)),
                // Опыта у шпионов в ядре нет: все обычные, и шансы у них — обычного шпиона.
                "Spy Experience: Regular");
        List<String> cityNames = new ArrayList<>();
        int selectedCity = -1;
        for (int i = 0; i < cities.length; i++) {
            cityNames.add(map.cities().cityName(cities[i]));
            if (cities[i] == city) {
                selectedCity = i;
            }
        }
        boolean risky = risky();
        // У миссии без режима риска цена одна — в заголовке; у рискованной — у каждого режима.
        int single = risky ? -1 : cost(World.NONE);
        List<String> riskLabels = new ArrayList<>();
        for (int level = 0; level < RISKS.length; level++) {
            int price = risky ? cost(level) : -1;
            riskLabels.add(RISKS[level] + (price >= 0 ? " (" + price + " Gold)" : ""));
        }
        return new EspionageScreen.View(civs, selected, spy, typeOpen(false), typeOpen(true), shown,
                map.players().playerName(me) + " - Assets", world.players().playerGold(me) + " Gold", assets, cityNames, selectedCity,
                "Operational Costs" + (single >= 0 ? ": " + single + " Gold" : ""), risky, risk, riskLabels, ready(),
                mission >= 0, status);
    }

    /** Разбирает ввод кадра и исполняет действия экрана; {@code snapshot} — свежий снимок мира для имён. */
    void update(FrameInput input, int screenWidth, int screenHeight, MapSnapshot snapshot) {
        if (!isOpen()) {
            return;
        }
        map = snapshot;
        screen.setView(view());
        for (UiAction action : screen.update(input, screenWidth, screenHeight)) {
            run(action);
            if (!isOpen()) {
                return;
            }
        }
    }

    private void run(UiAction action) {
        switch (action) {
            case UiAction.EspionageClose close -> close();
            case UiAction.EspionageCiv civ -> {
                selectTarget(targets[civ.index()]);
                status = "";
            }
            case UiAction.EspionageType type -> {
                chooseSpy(type.spy());
                status = "";
            }
            case UiAction.EspionageMission line -> {
                if (typeOpen(spy) && offered(line.index())) {
                    mission = line.index();
                    risk = -1;
                    status = "";
                } else {
                    status = reason(verdict(line.index(), World.NONE));
                }
            }
            case UiAction.EspionageCity row -> city = cities[row.index()];
            case UiAction.EspionageRisk level -> risk = level.level();
            case UiAction.EspionageExecute execute -> execute();
            case UiAction.EspionageCancelMission cancel -> {
                mission = -1;
                risk = -1;
                status = "";
            }
            default -> {
            }
        }
    }

    void scroll(int amount, int mouseX, int screenWidth, int screenHeight) {
        screen.scroll(amount, mouseX, screenWidth, screenHeight);
    }

    void paint(Render render, int screenWidth, int screenHeight, int mouseX, int mouseYDown, MapSnapshot snapshot) {
        if (!isOpen()) {
            return;
        }
        map = snapshot;
        screen.setView(view());
        screen.paint(render, screenWidth, screenHeight, mouseX, mouseYDown, false);
    }
}

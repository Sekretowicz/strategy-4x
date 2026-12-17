package dev.game4x.desktop;

import dev.game4x.civ3render.Civ3Hud;
import dev.game4x.civ3render.Popup;
import dev.game4x.civ3render.CitizenHeads;
import dev.game4x.civ3render.Civ3UnitSprites;
import dev.game4x.civ3render.Civ3OverlayRenderer;
import dev.game4x.civ3render.PathOverlay;
import dev.game4x.civ3render.Civ3RiverRenderer;
import dev.game4x.civ3render.Civ3ResourceRenderer;
import dev.game4x.civ3render.DiplomacyScreen;
import dev.game4x.civ3render.CityView;
import dev.game4x.civ3render.Civ3ImprovementRenderer;
import dev.game4x.civ3render.StrikeOverlay;
import dev.game4x.civ3render.Civ3FogRenderer;
import dev.game4x.civ3render.SoundPlayer;
import dev.game4x.civ3render.CityLabels;
import dev.game4x.civ3render.BuildingIcons;
import dev.game4x.civ3render.AdvisorScreen;
import dev.game4x.civ3render.ForeignAdvisor;
import dev.game4x.civ3render.Civ3CityRenderer;
import dev.game4x.civ3render.LeaderArt;
import dev.game4x.civ3render.PopupWindow;
import dev.game4x.civ3render.Civ3UnitRenderer;
import dev.game4x.civ3render.EspionageScreen;
import dev.game4x.civ3render.CityScreen;
import dev.game4x.civ3render.TileInfoWindow;
import dev.game4x.civ3render.UnitAnimator;
import dev.game4x.civ3render.Civ3TerrainRenderer;
import dev.game4x.rendercommon.IsoProjection;

import dev.game4x.renderproc.ProcAdvisorButton;
import dev.game4x.renderproc.ProcAdvisorScreen;
import dev.game4x.renderproc.ProcTileInfo;
import dev.game4x.renderproc.ProcCityScreen;
import dev.game4x.renderproc.ProcCommandBar;
import dev.game4x.renderproc.ProcDiplomacyScreen;
import dev.game4x.renderproc.ProcMinimap;
import dev.game4x.renderproc.ProcSprites;
import dev.game4x.renderproc.ProcTerrainRenderer;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.utils.Align;
import com.badlogic.gdx.ApplicationAdapter;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Input;
import com.badlogic.gdx.InputAdapter;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.OrthographicCamera;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.PixmapIO;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.graphics.glutils.ShapeRenderer;
import com.badlogic.gdx.math.Vector3;
import dev.game4x.assets.civ3.Civ3Install;
import dev.game4x.assets.civ3.Civ3Script;
import dev.game4x.core.data.BuildingDef;
import dev.game4x.core.data.CityGovernor;
import dev.game4x.core.data.GovernmentDef;
import dev.game4x.core.rules.GovernmentRules;
import dev.game4x.assets.civ3.Civ3UnitArt;
import dev.game4x.assets.proc.ProcArt;
import dev.game4x.civ3.Civ3Scenario;
import dev.game4x.core.data.TerrainDef;
import dev.game4x.core.data.Job;
import dev.game4x.core.data.UnitOrder;
import dev.game4x.core.grid.CornerTopology;
import dev.game4x.core.grid.GridTopology;
import dev.game4x.core.grid.TilePos;
import dev.game4x.core.path.Pathfinder;
import dev.game4x.core.rules.BuildingRules;
import dev.game4x.core.rules.AirRules;
import dev.game4x.core.rules.CityRules;
import dev.game4x.core.rules.CombatRules;
import dev.game4x.core.rules.ResearchRules;
import dev.game4x.core.diplomacy.DiplomacyRules;
import dev.game4x.core.diplomacy.EspionageRules;
import dev.game4x.core.rules.UnitRules;
import dev.game4x.core.rules.WorkRules;
import dev.game4x.core.view.MapSnapshot;
import dev.game4x.core.world.World;
import dev.game4x.core.world.WorldMap;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.SplittableRandom;
import java.util.zip.Deflater;

/**
 * Прототип: карта сценария Civ3 или карта из генератора, рельеф и его надстройки спрайтами игры,
 * камера, выбор клетки мышью, путь A* до клетки под курсором, панель параметров генератора.
 * Без установленной Civ3 (local.properties) — карта из генератора цветными ромбами.
 *
 * <p>Вверху справа — режимы. «Игра»: щелчок выбирает юнита активного игрока, ведёт выбранного или
 * открывает экран города; Пробел — следующий юнит, B — основать город поселенцем, Enter — конец
 * хода, Esc — закрыть город или снять выбор. «Основать город» и «Юнит» — редактор: щелчок ставит
 * город или юнита активного игрока (клавиши 1–9 выбирают игрока, {@code [} и {@code ]} — тип юнита).
 *
 * <p>Управление: стрелки или правая кнопка мыши — двигать карту, колесо или {@code +}/{@code -} —
 * масштаб, {@code Tab} — показать или скрыть панель генератора. Любое изменение на панели сразу
 * строит новую карту. Панель есть только на карте из генератора: в сценарии её не открыть.
 *
 * <p>Параметры запуска:
 * <ul>
 *   <li>{@code -Ds4x.biq=файл.biq} — сценарий: путь или имя файла из {@code Conquests/Scenarios};</li>
 *   <li>{@code -Ds4x.map=generated} — начать с карты из генератора, а не со сценария; начальные
 *       значения панели: {@code s4x.seed}, {@code s4x.size} (140x100), {@code s4x.wrapX},
 *       {@code s4x.wrapY} (true/false), {@code s4x.continents}, {@code s4x.land}, {@code s4x.islands},
 *       {@code s4x.waters}, {@code s4x.bonus}, {@code s4x.players}; {@code s4x.found=x,y;x,y} — основать
 *       города на этих клетках; затем по порядку {@code s4x.turns=N} — закончить N ходов,
 *       {@code s4x.place=игрок:тип:x,y;...} — поставить юнитов, {@code s4x.upgradeprep=on} — казармы (гавань,
 *       аэропорт) в своих городах, золото и технологии для улучшения своих юнитов, {@code s4x.select=x,y} и
 *       {@code s4x.move=x,y} — щелчки по этим клеткам в режиме игры (щелчок по врагу — нападение;
 *       кубики боя — {@code s4x.combatseed}; {@code s4x.anim=секунды} — на каком моменте сцены этого
 *       действия снять кадр, без него сцена доиграна); со снимком в консоль печатаются стартовые
 *       клетки и нет звука, {@code s4x.sound=off} выключает звук и без снимка,
 *       {@code s4x.city=x,y} — открыть экран города на клетке ({@code s4x.citizen=N} — курсор над головой
 *       N-го жителя: табличка с настроением и национальностью), {@code s4x.build=id} — города активного игрока строят юнита или постройку
 *       этого типа (применяется до {@code s4x.turns}), {@code s4x.keys=NBECP} — действия по буквам:
 *       следующий юнит, основать город, конец хода, открыть свой город, открыть список производства,
 *       G — следующий город на экране города, O — список производства следующего города из плашки городов,
 *       K — окно борьбы с коррупцией в открытом городе, F — окно финансирования города, T — следующая
 *       закладка открытого окна, X — набор в его первое поле, цифра — выбрать этот по счёту пункт открытого окна;
 *       команды выбранному юниту: Z — укрепиться, Y — часовой, H — стоять, A — подождать, J — влиться в город,
 *       V — разорить, Q — крепость; {@code s4x.goto=x,y} и {@code s4x.roadto=x,y} — приказ выбранному юниту идти
 *       к клетке или тянуть до неё дорогу, {@code s4x.turnsafter=N} — закончить после этого N ходов,
 *       {@code s4x.debug=on} — отладочный слой ({@link DebugOverlay}, в игре — F9),
 *       {@code s4x.camp=x,y:N;...} — лагерь варваров со сторожем и ещё N юнитами, {@code s4x.barbarians=off} — без варваров,
 *       {@code s4x.target=goto|road} и {@code s4x.hover=x,y} — игрок указывает цель приказа, курсор над этой
 *       клеткой (линия пути и овал с числом ходов), {@code s4x.hills}, {@code s4x.mountains},
 *       {@code s4x.wet}, {@code s4x.temp};</li>
 *   <li>{@code -Ds4x.spec=settle} — партия по спеке плейтеста с записью для разбора ({@link GameRecord}): мир из
 *       {@code biq/conquests.biq} тот же, что у партии ИИ с этим seed ({@code s4x.seed}, иначе первый seed спеки),
 *       человек — игрок 0, за остальных ходит ИИ (как {@code s4x.ai=on}); после каждого хода отчёт пишется в
 *       {@code playtest/recorded}. F10 (в {@code s4x.keys} — {@code #}) — комментарий к ходу, {@code s4x.note=текст} —
 *       то же без окна;</li>
 *   <li>{@code -Ds4x.popup=ИМЯ} — показать всплывающее окно: запись {@code Text/script.txt} оригинала
 *       (например {@code hurry_cannot}, {@code changemobilization}; подстановки —
 *       {@code s4x.popupargs=первая|вторая}) или {@code governor} — образец формы с закладками;
 *       {@code s4x.popupchoice=N} раскрывает её N-й выпадающий список;</li>
 *   <li>{@code -Ds4x.ai=on|all} — в конце хода за остальных игроков (all — и за активного) ходит ИИ:
 *       поселенцы, рабочие, жители и производство городов;</li>
 *   <li>{@code -Ds4x.grid=on} — сетка клеток (в игре — Ctrl+G);</li>
 *   <li>{@code -Ds4x.fog=on|off} — туман войны на экране (в игре — F7): без параметра он есть, когда за
 *       остальных ходит ИИ ({@code s4x.ai=on}), и карту видно глазами активного игрока;</li>
 *   <li>{@code -Ds4x.screenshot=файл.png} — сохранить кадр и закрыть окно;</li>
 *   <li>{@code -Ds4x.zoom=4} — начальный масштаб; {@code -Ds4x.window=1920x1080} — размер окна;</li>
 *   <li>{@code -Ds4x.center=20,30} — клетка, на которую смотрит камера при запуске;</li>
 *   <li>{@code -Ds4x.panel=off} — запустить со скрытой панелью (на карте из генератора).</li>
 * </ul>
 */
public final class PrototypeGame extends ApplicationAdapter {

    private static final String DEFAULT_SCENARIO = "9 MP WWII in the Pacific.biq";
    private static final Color BACKGROUND = new Color(0.08f, 0.1f, 0.14f, 1);
    /** Насколько темнее под туманом разведанная клетка, которую игрок сейчас не видит. */
    private static final float FOG_SHADE = 0.45f;
    /** Сетка клеток (Ctrl+G): тёмные полупрозрачные линии, как в оригинале. */
    private static final Color GRID_COLOR = new Color(0.1f, 0.1f, 0.05f, 0.45f);
    /** Углы клетки по кругу в долях её полуширины и полувысоты: верхний, правый, нижний, левый; сторона k — от угла k к k + 1. */
    private static final int[] FOG_CORNER_X = {0, 1, 0, -1};
    private static final int[] FOG_CORNER_Y = {1, 0, -1, 0};
    /** Цвета игроков без цивилизаций; у игрока с цивилизацией цвет её палитры, см. {@link #applyCivColors}. */
    private static final Color[] DEFAULT_COLORS = {
            Color.RED, Color.BLUE, Color.GOLD, Color.PURPLE, Color.ORANGE, Color.CYAN, Color.MAGENTA, Color.BROWN,
    };
    /** Цвет каждого игрока по его номеру; содержимое меняется при смене карты, сам массив — нет. */
    private static final Color[] PLAYER_COLORS = new Color[32];
    /**
     * Стиль собственных городов по культурной группе Civ3 (американская, европейская, средиземноморская, ближневосточная,
     * азиатская): американская — мезоамериканский (с индустриальной эпохи с американским обликом), европейская — европейский, средиземноморская — средиземноморский,
     * ближневосточная — ближневосточный, азиатская — восточноазиатский. Африканский стиль ({@code ProcArt.CITY_AFRI}) отдельной группы
     * в Civ3 не имеет и ждёт своей культуры в данных.
     */
    private static final int[] PROC_STYLE_OF_GROUP = {ProcArt.CITY_MESO, ProcArt.CITY_EURO, ProcArt.CITY_MEDI,
            ProcArt.CITY_MIDE, ProcArt.CITY_ASIA};
    private int[] procCityStyles = new int[0];

    static {
        for (int player = 0; player < PLAYER_COLORS.length; player++) {
            PLAYER_COLORS[player] = new Color(DEFAULT_COLORS[player % DEFAULT_COLORS.length]);
        }
    }

    /** Какой цвет палитры цивилизации считать её цветом: седьмой из оттенков одежды — насыщенный, не блик. */
    private static final int CIV_COLOR_SHADE = 6;
    private static final float CAMERA_SPEED = 600f;
    private static final float MIN_ZOOM = 0.25f;
    private static final float MAX_ZOOM = 32f;
    private static final int SCREENSHOT_FRAME = 3;

    private final IsoProjection iso = new IsoProjection(128, 64);

    private Optional<Civ3Install> civ3 = Optional.empty();
    /** Собственная графика проекта: есть, когда установки Civ3 нет (или задан {@code -Ds4x.art=proc}). */
    private ProcSprites proc;
    private ProcTerrainRenderer procTerrain;
    private ProcCommandBar commandBar;
    private ProcMinimap procMinimap;
    private ProcAdvisorButton procAdvisorButton;
    private boolean procAdvisorButtonHover;
    private boolean procAdvisorButtonDown;
    private ProcCityScreen procCity;
    private ProcAdvisorScreen procAdvisors;
    /** Какой ползунок тянут на странице внутреннего советника (-1 — никакой). */
    private int procSliderDrag = -1;
    private ProcTileInfo procTileInfo;
    private ProcDiplomacyScreen procDiplomacy;
    private int hoveredProcCommand = Civ3Hud.NO_COMMAND;
    private int pressedProcCommand = Civ3Hud.NO_COMMAND;
    private GeneratedMap generatedMaps;
    /** Запись партии по спеке плейтеста ({@code s4x.spec}); {@code null} — партия не пишется. */
    private GameRecord record;
    /** Партия ИИ кончилась бы на этом ходу: о том сказано один раз. */
    private boolean recordEndShown;
    /** Экран статистики записанной партии (меню игры → «Statistics»). */
    private StatsScreen stats;
    private GeneratorPanel panel;
    private boolean panelVisible;
    /**
     * Рисовать ли туман войны: карта глазами активного игрока. По умолчанию — в партии против ИИ
     * ({@code s4x.ai=on}); в песочнице без ИИ и в автоигре всё видно. {@code s4x.fog=on|off}, в игре — F7.
     */
    private boolean fogShown = "on".equals(System.getProperty("s4x.fog", System.getProperty("s4x.ai", "off")));
    /** Сетка клеток на карте, как в оригинале, — Ctrl+G ({@code -Ds4x.grid=on}). */
    private boolean gridShown = "on".equals(System.getProperty("s4x.grid"));
    /** Карта пришла из генератора: только тогда панель генератора вообще можно открыть. */
    private boolean generatorAvailable;

    /** Изменяемое состояние партии; рендер читает его только через снимок {@link #map}. */
    private World world;
    /** От чьего имени щелчок по карте основывает город. */
    private int activePlayer;
    private Civ3CityRenderer cities;
    private CityLabels cityLabels;
    private MapSnapshot map;
    private GridTopology grid;
    private Pathfinder pathfinder;
    private OrthographicCamera camera;
    private ShapeRenderer shapes;
    private SpriteBatch batch;
    private Optional<Civ3TerrainRenderer> civ3Terrain = Optional.empty();
    private Optional<Civ3OverlayRenderer> civ3Overlays = Optional.empty();
    private Optional<Civ3RiverRenderer> civ3Rivers = Optional.empty();
    private Optional<Civ3ResourceRenderer> civ3Resources = Optional.empty();
    private Civ3ImprovementRenderer improvements;
    private Civ3FogRenderer fog;
    private AdvisorScreen advisors;
    /** Портреты правителей и экран переговоров с другим игроком (щелчок по правителю у внешнего советника). */
    private LeaderArt leaderArt;
    private DiplomacyScreen diplomacy;
    /** Экран шпионажа (кнопка E на правой панели) и открыто ли окно выбора державы для переговоров (кнопка D). */
    private EspionageScreen espionage;
    private boolean pickingCiv;
    /**
     * В начале хода ИИ может прийти со сделкой: стол торга открывается, когда закрыты все окна и экраны начала
     * хода (выбор исследования, советник «What's the big picture?»...), — по одному, а не поверх них.
     */
    private boolean proposalPending;
    /** Всплывающие окна поверх любого экрана и их описания из {@code Text/script.txt} оригинала. */
    private PopupWindow popups;
    private Civ3Script script;
    /** Лица жителей; заодно помнит культурную группу каждого игрока — по ней же выглядят города. */
    private CitizenHeads citizenHeads;
    /** Кнопка меню вверху слева под курсором, см. {@code Civ3Hud.MENU_*}. */
    private int menuButtonHovered = Civ3Hud.MENU_NONE;
    private Pathfinder.Scratch pathScratch;
    /** Кубики боя: на каждой карте начинают с одного и того же зерна ({@code s4x.combatseed}). */
    private java.util.random.RandomGenerator combatRandom = new SplittableRandom(1);
    private TilePos hovered;
    /**
     * Путь выбранного юнита до клетки под курсором, пока игрок указывает цель приказа: номера клеток,
     * первая — где он стоит.
     */
    private int[] path = new int[0];
    /** Игрок указывает на карте цель приказа: никакую, «идти к клетке» или «тянуть улучшение до клетки». */
    private static final int TARGET_NONE = 0;
    private static final int TARGET_GOTO = 1;
    private static final int TARGET_ROUTE = 2;
    /** Игрок указывает клетку под обстрел выбранным стрелком. */
    private static final int TARGET_BOMBARD = 3;
    /** Игрок указывает самолёту базу для перелёта. */
    private static final int TARGET_REBASE = 4;
    private int targeting = TARGET_NONE;
    /** Что тянуть до указанной клетки при {@link #TARGET_ROUTE}. */
    private Job targetJob = Job.ROAD;
    private PathOverlay pathOverlay;
    /** Уведомление над клеткой, которое ждёт конца сцены ({@code null} — нет). */
    private String pendingNote;
    private int pendingNoteTile;
    private StrikeOverlay strikeOverlay;
    /** Контекстное меню клетки (правый щелчок по своим юнитам или городу) и что значат его строки. */
    private ContextMenu contextMenu;
    private static final int MENU_ACTIVATE = 0;
    private static final int MENU_FORTIFY_ALL = 1;
    private static final int MENU_ZOOM_CITY = 2;
    private static final int MENU_PRODUCTION = 3;
    private static final int MENU_TILE_INFO = 4;
    private static final int MENU_CONTACT = 5;
    private int contextHovered = ContextMenu.NONE;
    /** Строка меню «под курсором» для проверки по кадру ({@code s4x.menuhover}) или -1. */
    private int forcedMenuHover = ContextMenu.NONE;
    /** Курсор над экраном советника для проверки по кадру ({@code s4x.mouse=x,y}, точки окна) или {@code null}. */
    private final int[] forcedMouse = System.getProperty("s4x.mouse") == null ? null
            : java.util.Arrays.stream(System.getProperty("s4x.mouse").split(",")).mapToInt(Integer::parseInt).toArray();
    /** Клетка «под курсором» для проверки по кадру ({@code s4x.hover}) или {@code null}. */
    private Integer forcedHover;
    /** Сдвиг на экране для клавиш цифрового блока 1–9: вправо и вверх. */
    private static final int[][] NUMPAD_STEP = {{-1, -1}, {0, -1}, {1, -1}, {-1, 0}, {0, 0}, {1, 0}, {-1, 1}, {0, 1},
            {1, 1}};
    private int frame;

    private Hud hud;
    private Hud.Mode mode = Hud.Mode.PLAY;
    private Civ3UnitRenderer units;
    private Civ3UnitSprites unitSprites;
    private UnitAnimator animator;
    /** Отладочный слой: приоритеты производства, приказы юнитов, державы (F9). */
    private final DebugOverlay debug = new DebugOverlay();
    /**
     * Мир уже изменился, а снимок у клиента прежний: пока идут сцены, карта показывает то, что было до
     * них, — новый снимок берётся, когда сцены доиграны ({@link #scenesDone}).
     */
    private boolean snapshotStale;
    /** Уведомления и окна о случившемся, которые ждут конца сцен ({@link #whenShown}). */
    private final java.util.ArrayDeque<Runnable> afterScenes = new java.util.ArrayDeque<>();
    /** Идёт разбор параметров запуска: сцены прежних действий доигрываются сразу, на экране «видно» всё. */
    private boolean scripted = true;
    private SoundPlayer sounds;
    /** Строка об исходе боя, которая ждёт конца его сцены, или {@code null}. */
    private String fightResult;
    private boolean fightWon;
    private CityView cityView;
    private CityScreen cityScreen;
    private BuildingIcons buildingIcons;
    private Civ3Hud civ3Hud;
    /** Город, под экран которого сейчас поставлена камера, и где она стояла до этого. */
    private int framedCity = World.NONE;
    private float savedCameraX;
    private float savedCameraY;
    private float savedZoom;
    /** Тип юнита, который ставит режим редактора: номер в списке типов мира. */
    private int unitTypeToPlace;
    /** Выбранный юнит или {@link World#NONE}. */
    private int selectedUnit = World.NONE;
    /** Уведомления над клетками карты: юнит уже ходил, беспорядки, праздник. */
    private TileNotes tileNotes;
    /** Сведения о клетке по правому щелчку. */
    private TileInfoWindow tileInfo;
    /** Камера картинки клетки в окне сведений: смотрит на одну клетку. */
    private final OrthographicCamera tileInfoCamera = new OrthographicCamera();
    /** Точка экрана, у которой открыли окно сведений: на замкнутой карте по ней выбирается повтор клетки. */
    private float[] tileInfoNear = new float[2];
    /** Юниты стопки, которым игрок сейчас указывает цель (X, J); пусто — цель для одного выбранного. */
    private int[] targetStack = new int[0];
    /** Город, на котором остановился перебор городов (кнопки над правой панелью); {@code World.NONE} — ещё ни на каком. */
    private int cycledCity = World.NONE;
    private static final String NOTE_SPENT = "This unit has already moved.";
    private static final String NOTE_DISORDER = "Civil disorder in %s!";
    private static final String NOTE_CELEBRATION = "'We love the King' day celebrated.";
    /** Вырубили лес: щиты ушли ближайшему городу. */
    private static final String NOTE_CLEARED = "Forest cleared: +%d shields for %s";
    /** Болезнь в округе убила жителя ({@code SUMMARY_DISEASE} оригинала) и юнита ({@code UNITJUNGLEDISEASE}). */
    private static final String NOTE_DISEASE = "Disease strikes %s.";
    private static final String NOTE_UNIT_DISEASE = "Our %s has died of disease!";
    /** Город, экран которого открыт, или {@link World#NONE}. */
    private int openCity = World.NONE;
    private float time;
    /** Команда на панели Civ3 под курсором: для подсветки кнопки и подсказки. */
    private int hoveredCommand = Civ3Hud.NO_COMMAND;
    /**
     * Кнопки срабатывают, как в оригинале, при отпускании мыши над той же кнопкой, на которой её
     * нажали; пока мышь зажата, кнопка рисуется нажатой. Здесь — на чём сейчас зажата мышь.
     */
    private int pressedCommand = Civ3Hud.NO_COMMAND;
    private int hoveredButton = Hud.NO_BUTTON;
    private int pressedButton = Hud.NO_BUTTON;
    /** Строка открытого выпадающего списка под курсором или -1. */
    private int menuHovered = -1;
    /** Тип юнита для каждой строки списка под кнопкой «Unit». */
    private int[] unitMenuTypes = new int[0];
    /** Технология для каждой строки списка под кнопкой науки. */
    private int[] researchMenuTechs = new int[0];
    private boolean closeHovered;
    /** Клетка с городом, по которой щёлкнули один раз и ждут второго щелчка, или {@link World#NONE}. */
    private int pendingCityClick = World.NONE;
    private float pendingCityClickAt;
    private static final float DOUBLE_CLICK_SECONDS = 0.3f;
    /** Правая кнопка: была ли нажата в прошлом кадре и сколько точек мышь прошла с нажатия. */
    private boolean rightWasDown;
    private float rightDragged;
    private static final float RIGHT_CLICK_SLACK = 6;
    /** Экран города: курсор над блоком производства и строка списка производства под курсором. */
    private boolean productionHovered;
    private int actionHovered = CityScreen.NO_ACTION;
    private int chooserHovered = World.NONE;
    private boolean closePressed;
    private boolean leftWasDown;
    private boolean leftJustDown;
    private boolean leftReleased;

    @Override
    public void create() {
        civ3 = findCiv3();
        proc = civ3.isEmpty() ? ProcSprites.create() : null;
        commandBar = proc == null ? null : new ProcCommandBar(proc, procCommands(), Civ3Hud.NO_COMMAND);
        procMinimap = proc == null ? null : new ProcMinimap();
        procAdvisorButton = proc == null ? null : new ProcAdvisorButton();
        uiScale = proc == null ? 1f : Float.parseFloat(System.getProperty("s4x.uiscale",
                String.valueOf(Gdx.app.getPreferences("strategy4x-ui").getFloat("uiscale", 1f))));
        procCity = proc == null ? null : new ProcCityScreen(proc);
        procAdvisors = proc == null ? null : new ProcAdvisorScreen(proc);
        if (procAdvisors != null) {
            procAdvisors.setPlayerColors(PLAYER_COLORS);
        }
        procTileInfo = proc == null ? null : new ProcTileInfo();
        procDiplomacy = proc == null ? null : new ProcDiplomacyScreen(this::refresh);
        // Партия по спеке: мир из файла правил плейтеста, сценария нет.
        record = GameRecord.fromProperties().orElse(null);
        // За остальных ходит ИИ, поэтому туман по умолчанию есть, как в партии против ИИ.
        fogShown |= record != null && System.getProperty("s4x.fog") == null;
        // Графика сценария подключается до того, как кто-нибудь начнёт читать картинки.
        if (record == null && !"generated".equals(System.getProperty("s4x.map"))) {
            scenarioFile(System.getProperty("s4x.biq", DEFAULT_SCENARIO))
                    .ifPresent(file -> civ3.ifPresent(install -> install.useScenario(file)));
        }
        generatedMaps = new GeneratedMap(civ3);
        panel = new GeneratorPanel(proc == null ? 1 : UI_OVERSAMPLE);
        cityLabels = new CityLabels(civ3, GeneratorPanel.FONT_FILES, GeneratorPanel.CYRILLIC,
                panel.isRussian() ? "Столица Город" : "Capital City", proc == null ? 1 : UI_OVERSAMPLE);
        hud = new Hud(panel.font(), panel.isRussian());
        tileNotes = new TileNotes(panel.smallFont());
        tileInfo = new TileInfoWindow(civ3, panel.smallFont());
        unitSprites = new Civ3UnitSprites(civ3);
        improvements = new Civ3ImprovementRenderer(civ3, iso);
        fog = new Civ3FogRenderer(civ3, iso);
        citizenHeads = new CitizenHeads(civ3);
        leaderArt = new LeaderArt(civ3);
        advisors = new AdvisorScreen(civ3, panel.font(), panel.smallFont(), citizenHeads, leaderArt);
        stats = new StatsScreen(panel.font());
        // Запуск ради кадра — без звука, если его не включили явно (-Ds4x.sound=on); -Ds4x.sound=off глушит всегда.
        String sound = System.getProperty("s4x.sound", System.getProperty("s4x.screenshot") != null ? "off" : "on");
        sounds = new SoundPlayer(civ3, "off".equals(sound));
        animator = new UnitAnimator(unitSprites, sounds, iso, PLAYER_COLORS);
        // Сцену, которая игрока не задевает, он видит, только если её клетка в окне и в его обзоре.
        animator.setScreen(tile -> scripted || onScreen(tile)
                && (viewer() == MapSnapshot.NONE || world.visible(activePlayer, tile)));
        popups = new PopupWindow(civ3, panel.font(), sounds);
        advisors.setTradeDesk(this::tradeGoods);
        diplomacy = new DiplomacyScreen(civ3, leaderArt, popups, panel.font(), this::refresh,
                dev.game4x.assets.civ3.Civ3Diplomacy.read(civ3.map(Civ3Install::searchRoots).orElse(java.util.List.of())),
                debug::on);
        // Вопросы игрока на столе торга — в запись партии по спеке.
        // Запись берётся в момент вопроса: загрузка в том же окне подменяет её.
        diplomacy.onAsked((with, items, ask, answer, reply) -> {
            if (record != null) {
                record.offer(with, items, ask, answer, reply);
            }
        });
        script = Civ3Script.read(civ3.map(Civ3Install::searchRoots).orElse(java.util.List.of()));
        espionage = new EspionageScreen(civ3, leaderArt, panel.font(), () -> combatRandom, this::missionDone);
        units = new Civ3UnitRenderer(civ3, iso, unitSprites);
        units.setProc(proc);
        pathOverlay = new PathOverlay(civ3, iso);
        strikeOverlay = new StrikeOverlay(civ3);
        contextMenu = new ContextMenu(panel.font());
        units.setCursorSprite(pathOverlay.available());
        cityView = new CityView(civ3, iso);
        if (proc != null) {
            // Без листа Civ3 урожай клеток — те же значки, что в сводке города: еда, щиты, торговля.
            cityView.setFallbackIcons(proc.emoji("1f33e"), proc.emoji("1f528"), proc.emoji("1f4b0"));
        }
        cityScreen = new CityScreen(civ3, panel.font(), panel.smallFont(), citizenHeads);
        buildingIcons = new BuildingIcons(civ3);
        cityScreen.setBuildingIcons(buildingIcons);
        civ3Hud = new Civ3Hud(civ3, panel.font(), panel.isRussian());
        camera = new OrthographicCamera(Gdx.graphics.getWidth(), Gdx.graphics.getHeight());
        shapes = new ShapeRenderer();
        batch = new SpriteBatch();

        Optional<Path> scenario = record != null || "generated".equals(System.getProperty("s4x.map"))
                ? Optional.empty()
                : scenarioFile(System.getProperty("s4x.biq", DEFAULT_SCENARIO));
        // В сценарии новый мир не строят: панели генератора там нет вовсе.
        // В партии по спеке тоже: новая карта выбросила бы запись.
        generatorAvailable = scenario.isEmpty() && record == null;
        panelVisible = generatorAvailable && !"off".equals(System.getProperty("s4x.panel"));
        if (scenario.isPresent()) {
            Civ3Scenario loaded = Civ3Scenario.load(scenario.get());
            Gdx.graphics.setTitle("strategy-4x — " + loaded.title());
            advisors.setTechPositions(loaded.techPositions());
            if (procAdvisors != null) {
                procAdvisors.setTechPositions(loaded.techPositions());
            }
            advisors.setTechIcons(loaded.techPediaKeys(), loaded.unitPediaKeys(), loaded.techBuildings());
            unitSprites.setPedia(loaded.unitPediaKeys(), loaded.eraPediaKeys());
            buildingIcons.setPediaKeys(loaded.buildingPediaKeys());
            civWords = loaded.civWords();
            eraResearchers = loaded.eraResearchers();
            civPediaKeys = loaded.civPediaKeys();
            civNumbers = loaded.civNumbers();
            showMap(loaded.world(), loaded.resourceIcons(), loaded.unitIcons(), loaded.rangedUnits(),
                    loaded.civColors(), loaded.civCultures());
            lookAt(centerTile());
        } else if (record != null) {
            showRecorded();
            fitCamera();
            if (viewer() != MapSnapshot.NONE && activePlayer < map.startCount()) {
                lookAt(grid.posAt(map.startTile(activePlayer)));
                camera.zoom = 1;
            }
        } else {
            regenerate();
            fitCamera();
            if (viewer() != MapSnapshot.NONE && activePlayer < map.startCount()) {
                // Под туманом вся карта чёрная: смотреть туда, где стоят свои.
                lookAt(grid.posAt(map.startTile(activePlayer)));
                camera.zoom = 1;
            }
        }
        // Для проверки беспорядков: s4x.governor=off — наместники новых городов за настроением не следят.
        if ("off".equals(System.getProperty("s4x.governor"))) {
            for (int player = 0; player < world.playerCount(); player++) {
                world.setPlayerGovernor(player, 0);
            }
        }
        // Для проверки без мыши: основать города активного игрока на перечисленных клетках.
        for (String place : System.getProperty("s4x.found", "").split(";")) {
            if (!place.isBlank()) {
                String[] xy = place.split(",");
                int tile = grid.indexOf(Integer.parseInt(xy[0].trim()), Integer.parseInt(xy[1].trim()));
                if (tile != GridTopology.NO_TILE) {
                    foundCity(tile);
                }
            }
        }
        // s4x.build=id — все города активного игрока строят юнита этого типа или постройку с таким id.
        String build = System.getProperty("s4x.build");
        for (int city = 0; build != null && world.buildingIndex(build) != World.NONE && city < world.cityCount(); city++) {
            if (world.cityOwner(city) == activePlayer) {
                BuildingRules.setConstruction(world, city, world.buildingIndex(build));
            }
        }
        for (int type = 0; build != null && type < world.unitTypes().size(); type++) {
            if (world.unitTypes().get(type).id().equals(build)) {
                for (int city = 0; city < world.cityCount(); city++) {
                    if (world.cityOwner(city) == activePlayer) {
                        CityRules.setProduction(world, city, type);
                    }
                }
                refresh();
                break;
            }
        }
        // Остальные проверочные параметры повторяют действия игрока в том же порядке.
        for (int i = Integer.getInteger("s4x.turns", 0); i > 0; i--) {
            endTurn();
        }
        // Действия игрока по буквам: N — следующий юнит, B — основать город, E — конец хода,
        // C — открыть первый город активного игрока, P — открыть в нём список производства.
        for (char action : System.getProperty("s4x.keys", "").toUpperCase().toCharArray()) {
            // Каждая буква — новое действие игрока: сцены прежнего к нему доиграны.
            settle();
            switch (action) {
                case 'N' -> selectNextUnit();
                case 'B' -> foundCityWithSelected();
                case 'E' -> endTurn();
                case 'C' -> {
                    for (int city = 0; city < world.cityCount(); city++) {
                        if (world.cityOwner(city) == activePlayer) {
                            openCity = city;
                            selectedUnit = World.NONE;
                            lookAt(grid.posAt(world.cityTile(city)));
                            break;
                        }
                    }
                }
                case 'P' -> cityScreen.openChooser(openCity);
                case 'G' -> openCity = openCity == World.NONE ? openCity : CityScreen.neighborCity(map, openCity, 1);
                case 'O' -> {
                    if (openCity != World.NONE) {
                        cityScreen.layout(uiW(), uiH());
                        cityScreen.openListChooser(map, CityScreen.neighborCity(map, openCity, 1), openCity);
                    }
                }
                case '8' -> startRevolution();
                case 'D' -> openGovernor(openCity);
                case 'S' -> hurryProduction(openCity);
                case '7' -> showUnhappiness(openCity);
                case '9' -> showVictoryStatus();
                case 'K' -> fightCorruption(openCity);
                case 'F' -> fundCity(openCity);
                case 'T' -> popups.nextTab();
                case 'X' -> popups.focus(0);
                case '#' -> openNote();
                case '~' -> openGameMenu();
                case '$' -> openStats();
                case '1', '2', '3', '4' -> popups.choose(action - '1');
                case 'U' -> openUnitMenu();
                case 'L' -> openPlayerMenu();
                case 'R' -> openResearchMenu();
                case 'W' -> startJob(Job.ROAD);
                case 'M' -> startJob(Job.MINE);
                case 'I' -> startJob(Job.IRRIGATION);
                case 'Q' -> startJob(Job.FORTRESS);
                case 'Z' -> runCommand(Civ3Hud.COMMAND_FORTIFY);
                case 'Y' -> runCommand(Civ3Hud.COMMAND_SENTRY);
                case '*' -> runCommand(Civ3Hud.COMMAND_INTERCEPT);
                case 'H' -> runCommand(Civ3Hud.COMMAND_SKIP);
                case 'A' -> runCommand(Civ3Hud.COMMAND_WAIT);
                case 'J' -> runCommand(Civ3Hud.COMMAND_JOIN_CITY);
                case 'V' -> runCommand(Civ3Hud.COMMAND_PILLAGE);
                default -> {
                }
            }
        }
        // s4x.improve=x,y:road+mine;... — улучшения клетки напрямую, для проверки отрисовки: имена работ через «+».
        for (String improve : System.getProperty("s4x.improve", "").split(";")) {
            String[] parts = improve.trim().split(":");
            if (parts.length == 2) {
                String[] xy = parts[0].split(",");
                int tile = grid.indexOf(Integer.parseInt(xy[0].trim()), Integer.parseInt(xy[1].trim()));
                if (tile != GridTopology.NO_TILE) {
                    int improvements = 0;
                    for (String name : parts[1].trim().split("\\+")) {
                        improvements = Job.valueOf(name.trim().toUpperCase()).addTo(improvements);
                    }
                    world.setTileImprovements(tile, improvements);
                    refresh();
                }
            }
        }
        // s4x.camp=x,y:N;... — лагерь варваров со сторожем и ещё N юнитами в нём (без «:N» — один сторож).
        for (String camp : System.getProperty("s4x.camp", "").split(";")) {
            String[] parts = camp.trim().split(":");
            String[] xy = parts[0].split(",");
            if (xy.length != 2) {
                continue;
            }
            int tile = grid.indexOf(Integer.parseInt(xy[0].trim()), Integer.parseInt(xy[1].trim()));
            if (tile == GridTopology.NO_TILE) {
                continue;
            }
            var verdict = dev.game4x.core.rules.BarbarianRules.placeCamp(world, tile);
            if (verdict != dev.game4x.core.rules.BarbarianRules.Camp.OK) {
                System.out.println("s4x.camp " + parts[0] + ": " + verdict);
                continue;
            }
            for (int n = parts.length > 1 ? Integer.parseInt(parts[1].trim()) : 0; n > 0; n--) {
                UnitRules.fortify(world, world.addUnit(world.unitTypeIndex(world.firstUnitAt(tile)),
                        world.barbarianPlayer(), tile));
            }
            refresh();
        }
        // s4x.place=игрок:тип:x,y;... — поставить юнитов (игроки с нуля).
        for (String place : System.getProperty("s4x.place", "").split(";")) {
            String[] parts = place.trim().split(":");
            if (parts.length != 3) {
                continue;
            }
            String[] xy = parts[2].split(",");
            int tile = grid.indexOf(Integer.parseInt(xy[0].trim()), Integer.parseInt(xy[1].trim()));
            for (int type = 0; tile != GridTopology.NO_TILE && type < world.unitTypes().size(); type++) {
                if (world.unitTypes().get(type).id().equals(parts[1])) {
                    world.addUnit(type, Integer.parseInt(parts[0]), tile);
                    refresh();
                    break;
                }
            }
        }
        // s4x.upgradeprep=on — для проверки улучшения по кадру: в городах активного игрока казармы, гавань и аэропорт,
        // 5000 золотых и технологии следующих по цепочке типов его юнитов.
        if ("on".equals(System.getProperty("s4x.upgradeprep"))) {
            for (int city = 0; city < world.cityCount(); city++) {
                for (int building = 0; city < world.cityCount() && world.cityOwner(city) == activePlayer
                        && building < world.buildings().size(); building++) {
                    java.util.Set<String> tags = world.buildings().get(building).tags();
                    if (tags.contains(BuildingDef.TAG_VETERAN_LAND) || tags.contains(BuildingDef.TAG_VETERAN_SEA)
                            || tags.contains(BuildingDef.TAG_VETERAN_AIR)) {
                        world.addBuilding(city, building);
                    }
                }
            }
            for (int unit = 0; unit < world.unitSlots(); unit++) {
                int next = world.unitExists(unit) && world.unitOwner(unit) == activePlayer
                        ? world.unitTypeUpgrade(world.unitTypeIndex(unit)) : World.NONE;
                if (next != World.NONE && world.unitTypeTech(next) != World.NONE) {
                    world.learn(activePlayer, world.unitTypeTech(next));
                }
            }
            world.setPlayerGold(activePlayer, 5000);
            refresh();
        }
        if (System.getProperty("s4x.screenshot") != null) {
            for (int player = 0; player < map.startCount(); player++) {
                int start = map.startTile(player);
                System.out.println("start " + player + ": " + grid.x(start) + "," + grid.y(start));
            }
        }
        // Щелчки ниже — новые приказы: сцены прежних действий к ним уже доиграны. Без них сцена последней буквы
        // s4x.keys остаётся — её момент для кадра задаёт s4x.anim.
        for (String later : new String[] {"s4x.select", "s4x.job", "s4x.move", "s4x.goto", "s4x.bombard",
                "s4x.roadto", "s4x.turnsafter"}) {
            if (System.getProperty(later) != null) {
                settle();
                break;
            }
        }
        Integer selectAt = tileProperty("s4x.select");
        if (selectAt != null) {
            singleClick(selectAt);
        }
        // s4x.job=road|mine|irrigation — выбранный юнит берётся за работу.
        String jobName = System.getProperty("s4x.job");
        if (jobName != null) {
            startJob(Job.valueOf(jobName.toUpperCase()));
        }
        Integer moveTo = tileProperty("s4x.move");
        if (moveTo != null) {
            // Щелчок юнита больше не ведёт (только «Go to»), а параметр по-прежнему ведёт выбранного.
            if (mode == Hud.Mode.PLAY && openCity == World.NONE && world.unitExists(selectedUnit)) {
                moveSelected(moveTo);
            } else {
                singleClick(moveTo);
            }
        }
        // s4x.goto=x,y и s4x.roadto=x,y — приказ выбранному юниту идти к клетке или тянуть до неё дорогу;
        // s4x.turnsafter=N — после этого закончить ещё N ходов.
        Integer goTo = tileProperty("s4x.goto");
        if (goTo != null && world.unitExists(selectedUnit)) {
            moveSelected(goTo);
        }
        // s4x.patrol=on — истребители остальных игроков встают на дежурство (для проверки перехвата по кадру).
        if ("on".equals(System.getProperty("s4x.patrol"))) {
            for (int unit = 0; unit < world.unitSlots(); unit++) {
                if (world.unitExists(unit) && world.unitOwner(unit) != activePlayer) {
                    AirRules.patrol(world, unit);
                }
            }
        }
        // s4x.bombard=x,y — выбранный стрелок обстреливает клетку.
        Integer bombardAt = tileProperty("s4x.bombard");
        if (bombardAt != null && world.unitExists(selectedUnit)) {
            bombardWithSelected(bombardAt);
        }
        Integer roadTo = tileProperty("s4x.roadto");
        if (roadTo != null && world.unitExists(selectedUnit)) {
            routeWithSelected(roadTo, Job.ROAD);
        }
        for (int i = Integer.getInteger("s4x.turnsafter", 0); i > 0; i--) {
            endTurn();
        }
        // s4x.note=текст — комментарий к ходу в записи партии, как из окна F10.
        if (record != null && System.getProperty("s4x.note") != null) {
            record.note(System.getProperty("s4x.note"));
        }
        // s4x.target=goto|road и s4x.hover=x,y — игрок указывает цель приказа, курсор над этой клеткой.
        String target = System.getProperty("s4x.target");
        forcedHover = tileProperty("s4x.hover");
        if (target != null) {
            settle();
            Integer unitAt = tileProperty("s4x.select");
            if (unitAt != null && !world.unitExists(selectedUnit)) {
                selectUnitAt(unitAt);
            }
            runCommand(target.equals("road") ? Civ3Hud.COMMAND_ROAD_TO : !target.equals("bombard")
                    ? Civ3Hud.COMMAND_GOTO : world.unitExists(selectedUnit) && world.unitAir(selectedUnit)
                    ? Civ3Hud.COMMAND_BOMBING : Civ3Hud.COMMAND_BOMBARD);
        }
        // s4x.menu=x,y — контекстное меню этой клетки посреди окна; s4x.menuhover=N — строка под курсором.
        Integer menuAt = tileProperty("s4x.menu");
        if (menuAt != null) {
            openContextMenu(menuAt, uiW() / 2, uiH() / 3);
            forcedMenuHover = Integer.getInteger("s4x.menuhover", ContextMenu.NONE);
        }
        // s4x.tileinfo=x,y — окно сведений об этой клетке, как по правому щелчку, посреди окна.
        Integer infoAt = tileProperty("s4x.tileinfo");
        if (infoAt != null) {
            openTileInfo(infoAt, uiW() / 2, uiH() / 3);
        }
        // Со снимком сцена последнего действия промотана на s4x.anim секунд (по умолчанию — до конца).
        if (System.getProperty("s4x.screenshot") != null) {
            animator.update(Float.parseFloat(System.getProperty("s4x.anim", "1000")));
            if (!animator.busy()) {
                scenesDone();
            }
            showPendingNote();
        }
        // s4x.advisor=domestic|trade|military|foreign|culture|science — открыть экран советника; s4x.era=N — эпоха на научном.
        // s4x.research=id — как щелчок по технологии на научном советнике: открытую изучать, закрытую — целью.
        String research = System.getProperty("s4x.research");
        if (research != null && world.techIndex(research) != World.NONE) {
            int tech = world.techIndex(research);
            if (!ResearchRules.setResearch(world, activePlayer, tech)) {
                ResearchRules.setGoal(world, activePlayer, tech);
            }
            refresh();
        }
        String advisor = System.getProperty("s4x.advisor");
        if (advisor != null) {
            openAdvisor(java.util.List.of("domestic", "trade", "military", "foreign", "culture", "science")
                    .indexOf(advisor));
            advisors.shiftEra(Integer.getInteger("s4x.era", 0));
            if (procAdvisors != null && "city".equals(System.getProperty("s4x.army"))) {
                procAdvisors.setArmyByCity(true);
            }
            if (procAdvisors != null && Integer.getInteger("s4x.era") != null) {
                procAdvisors.showEra(Integer.getInteger("s4x.era"));
            }
            // s4x.army=city|unit — как военный советник разбивает армии; s4x.rival=N — с каким игроком
            // сравнивает, s4x.rival=menu — раскрыть список игроков.
            advisors.setArmyView("unit".equals(System.getProperty("s4x.army")));
            if ("menu".equals(System.getProperty("s4x.rival"))) {
                advisors.openRivalMenu();
            } else if (Integer.getInteger("s4x.rival") != null) {
                advisors.setRival(Integer.getInteger("s4x.rival"));
            }
        }
        // s4x.leaders=N+M у внешнего советника — выделить ещё и этих игроков; s4x.treaty=N+M — переключить
        // показ этих видов соглашений (номера строк панели с нуля).
        if ("foreign".equals(advisor)) {
            // s4x.foreigntab=trades — закладка торговли.
            if ("trades".equals(System.getProperty("s4x.foreigntab"))) {
                advisors.foreign().setTab(ForeignAdvisor.TRADES);
            }
            for (String chosen : System.getProperty("s4x.leaders", "").split("\\+")) {
                if (!chosen.isBlank()) {
                    advisors.foreign().select(Integer.parseInt(chosen.trim()));
                }
            }
            for (String treaty : System.getProperty("s4x.treaty", "").split("\\+")) {
                if (!treaty.isBlank()) {
                    advisors.foreign().toggle(Integer.parseInt(treaty.trim()));
                }
            }
        }
        // s4x.war=N — активный игрок объявляет войну игроку N (знакомит их, если надо); s4x.warkills=K — и уже убил у
        // него K сухопутных юнитов (счёт войны, WarRules); s4x.proposal=N — игрок N сразу приходит к активному со своим
        // предложением, как в начале хода (DealAi.offerTo — без расписания предложений).
        Integer warWith = Integer.getInteger("s4x.war");
        if (warWith != null) {
            world.setContact(activePlayer, warWith);
            dev.game4x.core.diplomacy.DiplomacyRules.declareWar(world, activePlayer, warWith);
            for (int i = Integer.getInteger("s4x.warkills", 0); i > 0; i--) {
                world.addWarKill(activePlayer, warWith);
            }
            refresh();
        }
        Integer proposer = Integer.getInteger("s4x.proposal");
        if (proposer != null) {
            long[] deal = dev.game4x.core.ai.DealAi.offerTo(world, proposer, activePlayer);
            if (deal.length > 0) {
                diplomacy.offer(world, activePlayer, proposer, deal);
            } else {
                System.out.println("s4x.proposal: player " + proposer + " has nothing to offer");
            }
        }
        // s4x.talk=N — переговоры с игроком N; s4x.table=on — сразу стол торга; s4x.offer=сторона:раздел+... —
        // раскрыть разделы списков (сторона 0 — левый список, собеседника, 1 — правый, свой); s4x.dealitem=сторона:номер+... — положить на
        // стол пункты по их номерам среди предлагаемого стороной; s4x.say=N+... — выбрать ответы по счёту сверху.
        if (Integer.getInteger("s4x.talk") != null) {
            openDiplomacy(Integer.getInteger("s4x.talk"));
            if (System.getProperty("s4x.table") != null) {
                diplomacy.openTable();
            }
            for (String offer : System.getProperty("s4x.offer", "").split("\\+")) {
                String[] parts = offer.trim().split(":");
                if (parts.length == 2) {
                    diplomacy.expand(Integer.parseInt(parts[0]), Integer.parseInt(parts[1]));
                }
            }
            for (String item : System.getProperty("s4x.dealitem", "").split("\\+")) {
                String[] parts = item.trim().split(":");
                if (parts.length == 2) {
                    diplomacy.placeOffer(Integer.parseInt(parts[0]), Integer.parseInt(parts[1]));
                }
            }
            for (String answer : System.getProperty("s4x.say", "").split("\\+")) {
                if (!answer.isBlank()) {
                    diplomacy.choose(Integer.parseInt(answer.trim()));
                }
            }
            // s4x.table=active — показать действующие сделки; s4x.after=trade|foreign|... — после переговоров
            // открыть советника (посмотреть, как он показывает заключённую сделку).
            if ("active".equals(System.getProperty("s4x.table"))) {
                diplomacy.showActive();
            }
            int after = java.util.List.of("domestic", "trade", "military", "foreign", "culture", "science")
                    .indexOf(System.getProperty("s4x.after", ""));
            if (after >= 0) {
                diplomacy.close();
                openAdvisor(after);
            }
        }
        // s4x.espionage=N|on — экран шпионажа (держава N выбрана сразу); s4x.spy=on — шпионские миссии;
        // s4x.mission=N — выбрать миссию по номеру в правилах; s4x.spycity=N — город по счёту в списке;
        // s4x.spyrisk=N — режим риска (0 — сразу, 1 — осторожно, 2 — безопасно); s4x.spyexec=on — нажать «Execute»
        // (кубики — s4x.combatseed); s4x.spyprep=on — заранее дать игроку посольство и шпиона у выбранной державы
        // и разведуправление в столице.
        // s4x.pickwhom=on — окно выбора державы для переговоров, как по кнопке D.
        String spying = System.getProperty("s4x.espionage");
        if (spying != null) {
            int spied = spying.equals("on") ? World.NONE : Integer.parseInt(spying);
            if ("on".equals(System.getProperty("s4x.spyprep")) && spied != World.NONE) {
                prepareSpying(spied);
            }
            openEspionage(spied);
            espionage.chooseSpy("on".equals(System.getProperty("s4x.spy")));
            espionage.chooseMission(Integer.getInteger("s4x.mission", -1));
            espionage.chooseCity(Integer.getInteger("s4x.spycity", -1));
            espionage.chooseRisk(Integer.getInteger("s4x.spyrisk", -1));
            if ("on".equals(System.getProperty("s4x.spyexec"))) {
                espionage.pressExecute();
            }
        }
        if ("on".equals(System.getProperty("s4x.pickwhom"))) {
            pickCivilization();
        }
        String popup = System.getProperty("s4x.popup");
        if (popup != null) {
            showSamplePopup(popup, System.getProperty("s4x.popupargs", "").split("\\|"));
            popups.openChoice(Integer.getInteger("s4x.popupchoice", -1));
        }
        // В первый ход игрок сам выбирает исследование: окно встаёт сразу (в кадрах — только с s4x.askresearch).
        // s4x.askresearch=first — это окно, advanced — окно «изучено» (будто только что изучена первая известная).
        String askResearch = System.getProperty("s4x.askresearch");
        if ("advanced".equals(askResearch)) {
            int known = World.NONE;
            for (int tech = map.techs().size() - 1; tech >= 0; tech--) {
                known = world.knows(activePlayer, tech) ? tech : known;
            }
            if (known != World.NONE) {
                askResearch(known);
            }
        } else if ("first".equals(askResearch)
                || System.getProperty("s4x.screenshot") == null && researchUnchosen()) {
            askResearch(World.NONE);
        }
        Integer cityAt = tileProperty("s4x.city");
        if (cityAt != null && world.cityAt(cityAt) != World.NONE) {
            openCity = world.cityAt(cityAt);
            selectedUnit = World.NONE;
        }
        if (System.getProperty("s4x.center") != null) {
            lookAt(centerTile());
        }
        if (System.getProperty("s4x.zoom") != null) {
            camera.zoom = Float.parseFloat(System.getProperty("s4x.zoom"));
        }

        scripted = false;
        Gdx.input.setInputProcessor(new InputAdapter() {
            @Override
            public boolean keyTyped(char character) {
                // Набор с клавиатуры нужен только полям ввода всплывающего окна.
                popups.typed(character);
                return popups.isOpen();
            }

            @Override
            public boolean scrolled(float amountX, float amountY) {
                if (popups.isOpen()) {
                    return true;
                }
                if (diplomacy.isOpen()) {
                    diplomacy.scroll((int) Math.signum(amountY), uiMX());
                    return true;
                }
                if (procDiplomacy != null && procDiplomacy.isOpen()) {
                    procDiplomacy.scroll((int) Math.signum(amountY), uiMX(), uiW());
                    return true;
                }
                if (espionage.isOpen()) {
                    espionage.scroll((int) Math.signum(amountY), uiMX());
                    return true;
                }
                if (advisors.kind() != AdvisorScreen.NONE) {
                    // У советника колесо листает список городов.
                    advisors.scroll((int) Math.signum(amountY), map, activePlayer, uiMX());
                    return true;
                }
                if (procAdvisors != null && procAdvisors.isOpen()) {
                    procAdvisors.scroll((int) Math.signum(amountY));
                    return true;
                }
                if (procCityOpen()) {
                    if (procCity.contains(uiMX(), uiMY(), uiW(), uiH())) {
                        procCity.scroll((int) Math.signum(amountY), map, openCity);
                    } else {
                        // Над картой между панелями колесо приближает и отдаляет её, как обычно.
                        zoomBy((float) Math.pow(1.15, amountY));
                    }
                    return true;
                }
                if (cityScreenOpen()) {
                    // На экране города масштаб карты закреплён, а колесо листает список производства.
                    cityScreen.scrollChooser((int) Math.signum(amountY), map, openCity);
                    return true;
                }
                zoomBy((float) Math.pow(1.15, amountY));
                return true;
            }
        });
    }

    /**
     * Борьба с коррупцией в городе — пока только окна: выбор меры и реплика внутреннего советника
     * о том, чем она кончилась. В мире ничего не меняется: коррупции в правилах ещё нет.
     */
    private void fightCorruption(int city) {
        if (city == World.NONE) {
            return;
        }
        String name = map.cityName(city);
        Popup measures = Popup.text("Corruption is eating away at " + name + ". What shall we do?").width(480)
                .cancellable().items("Execute the corrupt official.", "Launch an investigation.");
        popups.show(measures, (closed, ok) -> {
            if (!ok) {
                return;
            }
            popups.show(closed.item() == 0
                    ? Popup.text("A corrupt official has been executed in " + name
                            + ". They say people in other cities have even started stealing less!")
                            .advisor(Popup.DOMESTIC, Popup.SURPRISED)
                    : Popup.text("The investigation has shown that officials in " + name + " are stealing...")
                            .advisor(Popup.DOMESTIC, Popup.SAD));
        });
    }

    /**
     * Финансирование города — заглушка ради проверки элементов окна: закладки, поля ввода, выпадающие
     * списки, ползунки, пункты выбора, флажки. В мире ничего не меняется; внутренний советник лишь
     * пересказывает, что было выбрано.
     */
    private void fundCity(int city) {
        if (city == World.NONE) {
            return;
        }
        String name = map.cityName(city);
        String[] sources = {"National treasury", "City taxes", "Governor's pocket"};
        String[] terms = {"5 turns", "10 turns", "20 turns"};
        String[] plans = {"in full", "by half", "on paper only"};
        Popup funding = Popup.text("How shall we support " + name + "?").title("City Funding").width(680)
                .cancellable()
                .items("Fund in full.", "Fund by half.", "Promise and forget.")
                .tab("Budget")
                .row("Project name").field("New aqueduct", 22)
                .row("Paid from").choice(0, sources)
                .row("Gold per turn").slider(10, 50)
                .row("Duration").choice(1, terms).label("starting").choice(0, "Now", "Next turn")
                .tab("Oversight")
                .row("Auditor").field("", 22)
                .row("Audit every").slider(5, 20).label("turns")
                .row("If gold goes missing").choice(0, "Look away", "Investigate", "Execute")
                .checkbox("Report spending to the people", true)
                .checkbox("Let the governor handle it", false);
        popups.show(funding, (closed, ok) -> {
            if (!ok) {
                return;
            }
            String auditor = closed.field(1).isBlank() ? "nobody" : closed.field(1).strip();
            popups.show(Popup.text("\"" + closed.field(0).strip() + "\" in " + name + " is funded "
                            + plans[closed.item()] + ": " + closed.slider(0) + " gold per turn for "
                            + terms[closed.choice(1)] + " from the " + sources[closed.choice(0)].toLowerCase() + ".",
                    "Audited by " + auditor + " every " + closed.slider(1) + " turns. "
                            + (closed.checked(0) ? "The people will be told." : "The people need not know.")
                            + (closed.checked(1) ? " The governor is delighted." : ""))
                    .advisor(Popup.DOMESTIC, closed.checked(1) ? Popup.SURPRISED : Popup.HAPPY));
        });
    }

    /** Поручения наместнику в порядке строк окна — и битов {@link CityGovernor}. */
    private static final String[] GOVERNOR_ROWS = {"Manage citizen moods", "Emphasize Food", "Emphasize Production",
            "Emphasize Commerce", "Manage Production", "Never build Wonders", "Never build Small Wonders"};

    /**
     * Окно наместника города, как в оригинале: по строке на поручение — «да» или «нет» и где: в этом
     * городе, во всех городах игрока или в городах того же материка. Флажок внизу делает поручения
     * этого города образцом для новых. Закладки «Production» оригинала (пристрастия наместника в
     * производстве) нет: он выбирает так же, как ИИ.
     */
    private void openGovernor(int city) {
        if (city == World.NONE || world.cityOwner(city) != activePlayer) {
            return;
        }
        int flags = world.cityGovernor(city);
        Popup governor = Popup.titled("City Governor").width(675).height(619).cancellable().tab("General");
        for (int row = 0; row < GOVERNOR_ROWS.length; row++) {
            governor.row(GOVERNOR_ROWS[row]).choice(flags >>> row & 1, "No", "Yes").label("in")
                    .choice(0, "This City", "All Cities", "Continental Cities");
        }
        popups.show(governor.checkbox("Default Setting for New Cities", false), (closed, ok) -> {
            if (!ok) {
                return;
            }
            int continent = world.continentOf(world.cityTile(city));
            for (int other = 0; other < world.cityCount(); other++) {
                if (world.cityOwner(other) != activePlayer) {
                    continue;
                }
                int before = world.cityGovernor(other);
                int after = before;
                for (int row = 0; row < GOVERNOR_ROWS.length; row++) {
                    int where = closed.choice(row * 2 + 1);
                    boolean applies = other == city || where == 1
                            || where == 2 && world.continentOf(world.cityTile(other)) == continent;
                    if (applies) {
                        after = closed.choice(row * 2) == 1 ? after | 1 << row : after & ~(1 << row);
                    }
                }
                if (after != before) {
                    world.setCityGovernor(other, after);
                    // Новые поручения — новая расстановка жителей.
                    CityRules.assignWorkers(world, other);
                }
            }
            if (closed.checked(0)) {
                world.setPlayerGovernor(activePlayer, world.cityGovernor(city));
            }
            refresh();
            openCity = city;
        });
    }

    /**
     * Ускорение производства принудительным трудом: окна и слова — из {@code script.txt} оригинала.
     * Отказ объясняет внутренний советник; согласие игрока стоит городу жителей.
     */
    private void hurryProduction(int city) {
        if (city == World.NONE || world.cityOwner(city) != activePlayer) {
            return;
        }
        int construction = world.cityConstruction(city);
        int build = world.cityBuild(city);
        String what = construction != World.NONE ? world.buildings().get(construction).name()
                : build != World.NONE ? Civ3UnitRenderer.displayName(world.unitTypes().get(build).id()) : "nothing";
        CityRules.Hurry verdict = CityRules.canHurry(world, city);
        String refusal = switch (verdict) {
            case OK -> null;
            case DISORDER -> "HURRY_CIVIL_DISORDER";
            case RESISTANCE -> "HURRY_RESISTANCE";
            case NOT_NECESSARY, NOTHING -> "HURRY_NOT_NECESSARY";
            case TOO_MANY -> "HURRY_NOT_ENOUGH_PEOPLE";
            case NO_GOLD -> "HURRY_NOT_ENOUGH_GOLD";
            case UNAVAILABLE -> GovernmentRules.inAnarchy(world, activePlayer) ? "GOVERNMENT_CANNOT_HURRY"
                    : "HURRY_UNAVAILABLE";
            default -> "HURRY_CANNOT";
        };
        boolean gold = GovernmentRules.hurry(world, activePlayer) == GovernmentDef.Hurry.GOLD;
        if (refusal != null) {
            // В отказе «не хватает золота» под номером 0 стоит цена, в остальных — имя стройки.
            String arg = verdict == CityRules.Hurry.NO_GOLD ? Integer.toString(CityRules.hurryGold(world, city)) : what;
            if (!showScriptPopup(refusal, (closed, ok) -> { }, arg)) {
                panel.showError("Cannot hurry " + what);
            }
            return;
        }
        int citizens = gold ? CityRules.hurryGold(world, city) : CityRules.hurryCitizens(world, city);
        PopupWindow.Answer answer = (closed, ok) -> {
            if (ok && closed.item() == 0 && CityRules.hurry(world, city) == CityRules.Hurry.OK) {
                refresh();
                openCity = city;
            }
        };
        Optional<Civ3Script.Popup> found = script.popup(gold ? "HURRY_GOLD" : "HURRY_PEOPLE");
        if (found.isPresent()) {
            // И имя стройки, и число жителей в записи идут под номером 0: число подставляем сами.
            Civ3Script.Popup asked = found.get();
            List<String> text = asked.text().stream().map(line -> line.replace("$NUM0", Integer.toString(citizens)))
                    .toList();
            popups.show(Popup.of(new Civ3Script.Popup(asked.name(), asked.advisor(), asked.mood(), asked.caption(),
                    asked.width(), text, asked.items(), asked.itemIds(), asked.active(), asked.centered()), what),
                    answer);
        } else {
            popups.show(Popup.text(gold ? "Are you sure? Hurrying " + what + " will cost " + citizens + " gold..."
                    : "Hurrying " + what + " could cost the lives of " + citizens + " citizens...")
                    .advisor(Popup.DOMESTIC, Popup.SAD).items("Yes.", "Never mind."),
                    answer);
        }
    }

    /**
     * Игрок хочет сменить форму правления: окна и слова — из {@code script.txt} оригинала. Революция
     * уводит державу в анархию; когда та кончится, игрок выбирает новую форму ({@link #chooseGovernment}).
     */
    private void startRevolution() {
        if (GovernmentRules.awaitsChoice(world, activePlayer)) {
            chooseGovernment();
            return;
        }
        GovernmentRules.Revolt verdict = GovernmentRules.canRevolt(world, activePlayer);
        if (verdict != GovernmentRules.Revolt.OK) {
            String refusal = verdict == GovernmentRules.Revolt.ALREADY ? "ALREADYREVOLTING" : "REVOLUTIONNOTAVAILABLE";
            if (!showScriptPopup(refusal, (closed, ok) -> { })) {
                panel.showError("No revolution now");
            }
            return;
        }
        String old = GovernmentRules.of(world, activePlayer).name();
        PopupWindow.Answer answer = (closed, ok) -> {
            if (!ok || closed.item() != 0 || GovernmentRules.revolt(world, activePlayer) != GovernmentRules.Revolt.OK) {
                return;
            }
            refresh();
            if (GovernmentRules.inAnarchy(world, activePlayer)) {
                showScriptPopup("REVOLUTION", (shown, fine) -> { }, old);
            } else {
                // В правилах без анархии новую форму выбирают сразу.
                chooseGovernment();
            }
        };
        if (!showScriptPopup("CONFIRMREVOLUTION", answer)) {
            popups.show(Popup.text("You say you want a Revolution?").advisor(Popup.DOMESTIC, Popup.SURPRISED)
                    .items("Yes.", "No."), answer);
        }
    }

    /** Окно выбора формы правления после революции: формы, чьи технологии игрок знает. */
    private void chooseGovernment() {
        List<String> names = new ArrayList<>();
        List<Integer> offered = new ArrayList<>();
        for (int government = 0; government < world.rules().governments().size(); government++) {
            if (GovernmentRules.canAdopt(world, activePlayer, government)) {
                names.add(world.rules().governments().get(government).name());
                offered.add(government);
            }
        }
        if (offered.isEmpty()) {
            return;
        }
        popups.show(Popup.text("Select a new government type.").title("Government Types").width(420)
                .items(names.toArray(new String[0])), (closed, ok) -> {
                    // Отказаться нельзя: держава не может остаться в анархии, выбранным считается отмеченный пункт.
                    GovernmentRules.adopt(world, activePlayer, offered.get(closed.item()));
                    refresh();
                });
    }

    /** Как народ игрока зовёт учёных в его эпохе ({@code $WISEMEN}): одно из имён эпохи, по ходу. */
    private List<List<String>> eraResearchers = List.of();

    private String wisemen() {
        int era = map.playerEra(activePlayer);
        List<String> names = era < eraResearchers.size() ? eraResearchers.get(era) : List.of();
        return names.isEmpty() ? "scholars" : names.get(world.turn() % names.size());
    }

    /**
     * Окно научного советника с выбором исследования, как в оригинале: {@code #TECH_FIRST} — когда игрок
     * ничего не изучает (начало партии), {@code #TECH_ADVANCED} — технология {@code learned} изучена, а следующей
     * очередь не дала. Отказаться нельзя: берётся технология из списка; «What's the big picture?» вдобавок
     * открывает дерево технологий.
     */
    private void askResearch(int learned) {
        List<String> labels = new ArrayList<>();
        List<Integer> offered = new ArrayList<>();
        int suggested = ResearchRules.defaultResearch(world, activePlayer);
        int selected = 0;
        for (int tech = 0; tech < map.techs().size(); tech++) {
            if (map.playerCanResearch(activePlayer, tech)) {
                selected = tech == suggested ? offered.size() : selected;
                int turns = map.techTurns(activePlayer, tech);
                labels.add(map.techs().get(tech).name() + " (" + turns + (turns == 1 ? " turn)" : " turns)"));
                offered.add(tech);
            }
        }
        if (offered.isEmpty()) {
            return;
        }
        boolean first = learned == World.NONE;
        String learnedName = first ? "" : map.techs().get(learned).name();
        Optional<Civ3Script.Popup> found = script.popup(first ? "TECH_FIRST" : "TECH_ADVANCED");
        Popup popup;
        if (found.isPresent()) {
            // Строку со списком ($DROPLINK0) окно ставит само — под текстом.
            Civ3Script.Popup asked = found.get();
            List<String> text = asked.text().stream().filter(line -> !line.contains("$DROPLINK")).toList();
            popup = Popup.of(new Civ3Script.Popup(asked.name(), asked.advisor(), asked.mood(), asked.caption(),
                    asked.width(), text, asked.items(), asked.itemIds(), asked.active(), asked.centered()),
                    "RULER_TITLE0=" + rulerTitle(), "WISEMEN1=" + wisemen(), "LINK0=" + learnedName);
        } else {
            popup = Popup.text(first ? rulerTitle() + ", our " + wisemen() + " need direction.\n^Shall we look into the secrets of"
                    : "^" + rulerTitle() + ", our " + wisemen() + " have learned the secret of\n^" + learnedName
                            + ".\n^What shall we explore now?")
                    .advisor(Popup.SCIENCE, Popup.HAPPY).items(first ? "OK." : "OK. Sounds good.", "What's the big picture?");
        }
        popups.show(popup.dropdown(selected, labels.toArray(new String[0])),
                (closed, ok) -> {
                    int unit = selectedUnit;
                    ResearchRules.setResearch(world, activePlayer, offered.get(closed.choice(0)));
                    refresh();
                    selectedUnit = unit;
                    if (closed.item() == 1) {
                        openAdvisor(AdvisorScreen.SCIENCE);
                    }
                });
    }

    /** Человек ничего не изучает, хотя есть что: пора выбрать (в автоигре выбирает ИИ). */
    private boolean researchUnchosen() {
        return world.playerCount() > 0 && !"all".equals(System.getProperty("s4x.ai"))
                && world.playerResearch(activePlayer) == World.NONE
                && ResearchRules.defaultResearch(world, activePlayer) != World.NONE;
    }

    /**
     * Окно «Unhappiness Causes», как в оригинале: доля каждой причины недовольства и слова жителей о ней
     * (строки {@code #CITIZEN_UNHAPPY_REASONS} из {@code labels.txt}).
     */
    private void showUnhappiness(int city) {
        if (city == World.NONE) {
            return;
        }
        int crowded = map.cityCrowded(city);
        int resentful = map.cityResentful(city);
        int aggrieved = map.cityAggrieved(city);
        int all = Math.max(1, crowded + resentful + aggrieved);
        List<String> lines = new ArrayList<>();
        if (crowded > 0) {
            lines.add(crowded * 100 / all + "% \"It's just way too crowded.\"");
        }
        if (aggrieved > 0) {
            lines.add(aggrieved * 100 / all + "% \"Stop the aggression against our mother country!\"");
        }
        if (resentful > 0) {
            lines.add((100 - crowded * 100 / all - aggrieved * 100 / all)
                    + "% \"We cannot forget the cruel oppression you have bore down upon us.\"");
        }
        if (lines.isEmpty()) {
            lines.add("Nobody here is unhappy.");
        }
        popups.show(Popup.text(lines.toArray(new String[0])).title("Unhappiness Causes").width(375));
    }

    /**
     * Показывает окно из {@code Text/script.txt} оригинала.
     *
     * @param args подстановки по номерам: {@code $CITY1} — {@code args[1]}
     * @return {@code false}, если такой записи нет (нет и окна)
     */
    private boolean showScriptPopup(String name, PopupWindow.Answer answer, String... args) {
        Optional<Civ3Script.Popup> found = script.popup(name);
        found.ifPresent(popup -> popups.show(Popup.of(popup, args), answer));
        return found.isPresent();
    }

    /**
     * Окно для проверки ({@code s4x.popup}): запись {@code script.txt} или {@code governor} — окно
     * губернатора города из оригинала, собранное как образец формы. Что в окне выбрали, пишется
     * строкой сообщений.
     */
    private void showSamplePopup(String name, String[] args) {
        PopupWindow.Answer report = (closed, ok) -> panel.showNote("Popup " + name + ": " + (ok ? "ok" : "cancelled")
                + (closed.items.isEmpty() ? "" : ", item " + closed.item()));
        if (name.equals("governor")) {
            String[] yesNo = {"No", "Yes"};
            String[] where = {"This City", "All Cities", "Continental Cities"};
            Popup governor = Popup.titled("City Governor").width(675).height(619).cancellable().tab("General");
            for (String label : new String[] {"Manage citizen moods", "Emphasize Food", "Emphasize Production",
                    "Emphasize Commerce", "Manage Production", "Never build Wonders", "Never build Small Wonders"}) {
                governor.row(label).choice(0, yesNo).label("in").choice(0, where);
            }
            governor.tab("Production");
            for (String label : new String[] {"Build offensive ground units", "Build defensive ground units",
                    "Build workers", "Build settlers", "Build growth", "Build wealth"}) {
                governor.row(label).choice(1, "Never", "Sometimes", "Often");
            }
            popups.show(governor.checkbox("Default Setting for New Cities", false), report);
        } else if (!showScriptPopup(name, report, args)) {
            panel.showError("No popup " + name + " in Text/script.txt");
        }
    }

    /** Клетка из параметра запуска вида {@code x,y} или {@code null}, если параметр не задан или мимо карты. */
    private Integer tileProperty(String name) {
        String value = System.getProperty(name);
        if (value == null) {
            return null;
        }
        String[] xy = value.split(",");
        int tile = grid.indexOf(Integer.parseInt(xy[0].trim()), Integer.parseInt(xy[1].trim()));
        return tile == GridTopology.NO_TILE ? null : tile;
    }

    /** Запуск бывает и из корня проекта, и из каталога модуля. */
    private static Optional<Civ3Install> findCiv3() {
        // Собственная графика проекта вместо Civ3: -Ds4x.art=proc или переменная окружения S4X_ART=proc
        // (переменная доходит и до игры, запущенной из окна запуска).
        if ("proc".equals(System.getProperty("s4x.art", System.getenv("S4X_ART")))) {
            return Optional.empty();
        }
        // Каталог установки, выбранный в окне запуска (S4X_CIV3) или заданный -Ds4x.civ3=каталог, важнее local.properties.
        String chosen = System.getProperty("s4x.civ3", System.getenv("S4X_CIV3"));
        if (chosen != null && !chosen.isBlank()) {
            Optional<Civ3Install> install = Civ3Install.fromDirectory(Path.of(chosen.trim()));
            if (install.isEmpty()) {
                System.out.println("Not a Civ3 folder: " + chosen + " — using the built-in graphics");
            }
            return install;
        }
        return Civ3Install.fromLocalProperties(Path.of("local.properties"))
                .or(() -> Civ3Install.fromLocalProperties(Path.of("..", "local.properties")));
    }

    /**
     * Места рамок технологий для собственного экрана советника: из установки Civ3 (если есть), иначе из
     * {@code biq/conquests.biq} — те же правила, что у партии по спеке.
     */
    private java.util.Map<String, int[]> procTechPositions() {
        if (!generatedMaps.techPositions().isEmpty()) {
            return generatedMaps.techPositions();
        }
        Path rules = Path.of("biq", "conquests.biq");
        if (!java.nio.file.Files.isRegularFile(rules)) {
            rules = Path.of("..", "biq", "conquests.biq");
        }
        try {
            return java.nio.file.Files.isRegularFile(rules)
                    ? Civ3Scenario.techPositions(dev.game4x.civ3.BiqFile.read(rules)) : java.util.Map.of();
        } catch (RuntimeException e) {
            return java.util.Map.of();
        }
    }

    private Optional<Path> scenarioFile(String name) {
        Path direct = Path.of(name);
        if (Files.isRegularFile(direct)) {
            return Optional.of(direct);
        }
        // Сценарии одиночной игры лежат в Conquests/Conquests, сетевые («MP ...») и правила — в Conquests/Scenarios.
        for (String folder : new String[] {"Conquests", "Scenarios"}) {
            Optional<Path> found = civ3.map(install -> install.root().resolve("Conquests").resolve(folder)
                    .resolve(name)).filter(Files::isRegularFile);
            if (found.isPresent()) {
                return found;
            }
        }
        if (System.getProperty("s4x.biq") != null) {
            System.out.println("scenario not found: " + name + " (looked in Conquests/Conquests and"
                    + " Conquests/Scenarios of the Civ3 install); showing a generated map instead");
        }
        return Optional.empty();
    }

    /**
     * Мир партии по спеке ({@link GameRecord}): картинки, имена и значки — из установки Civ3, как у карты из
     * генератора; кубики — от seed партии; события мира слышит и запись.
     */
    private void showRecorded() {
        advisors.setTechPositions(generatedMaps.techPositions());
        if (procAdvisors != null) {
            procAdvisors.setTechPositions(procTechPositions());
        }
        buildingIcons.setPediaKeys(generatedMaps.buildingPediaKeys());
        advisors.setTechIcons(generatedMaps.techPediaKeys(), generatedMaps.unitPediaKeys(),
                generatedMaps.techBuildings());
        unitSprites.setPedia(generatedMaps.unitPediaKeys(), generatedMaps.eraPediaKeys());
        civWords = generatedMaps.civWords();
        eraResearchers = generatedMaps.eraResearchers();
        civPediaKeys = generatedMaps.civPediaKeys();
        civNumbers = generatedMaps.civNumbers();
        showMap(record.world(), generatedMaps.resourceIcons(), generatedMaps.unitIcons(),
                generatedMaps.rangedUnits(), generatedMaps.civColors(), generatedMaps.civCultures());
        // Кубики партии — её же генератор: сохранение продолжит их с того же места.
        combatRandom = record.random();
        world.setEvents(record.events());
        recordTitle();
        if (!record.missing().isEmpty()) {
            panel.showNote("The save is older than the code; kept as in a new game: "
                    + String.join(", ", record.missing()));
        }
    }

    /** Ctrl+S: сохранение этого хода отдельным файлом; само сохранение после хода идёт и без него. */
    private void saveTurn() {
        if (record == null) {
            panel.showNote("Saving needs a game record: start with -Ds4x.spec=<name>");
            return;
        }
        panel.showNote("Saved to " + record.saveTurn().getFileName());
    }

    private void recordTitle() {
        Gdx.graphics.setTitle("strategy-4x — spec " + record.specName() + ", seed " + record.seed() + ", turn "
                + record.turn() + ", recording to " + record.file().getFileName());
    }

    /** Слушатель событий мира: свой ({@code null} — никакого) и запись партии, если она идёт. */
    private dev.game4x.core.view.WorldEvents events(dev.game4x.core.view.WorldEvents own) {
        if (record == null) {
            return own;
        }
        return own == null ? record.events() : dev.game4x.core.view.WorldEvents.both(own, record.events());
    }

    /** Трасса военного ИИ: удары по игроку на экране и запись партии, если она идёт. */
    private dev.game4x.core.ai.MilitaryTrace militaryTrace() {
        return record == null ? strikesOnUs : dev.game4x.core.ai.MilitaryTrace.both(strikesOnUs, record.trace());
    }

    /**
     * Меню игры (Esc, когда отменять нечего): сохранение под своим именем, загрузка, комментарий к ходу, статистика,
     * выход. Без записи партии ({@code s4x.spec}) сохранять нечего: остаются загрузка и выход.
     */
    private void openGameMenu() {
        if (record == null) {
            popups.show(Popup.text("Game").title("Game").width(360).cancellable()
                    .items("Load game...", "Difficulty...", "Quit"), (closed, ok) -> {
                        if (ok && closed.item() == 0) {
                            openLoadMenu();
                        } else if (ok && closed.item() == 1) {
                            openDifficultyMenu();
                        } else if (ok && closed.item() == 2) {
                            Gdx.app.exit();
                        }
                    });
            return;
        }
        popups.show(Popup.text("Turn " + record.turn() + ". The game is saved after every turn to "
                        + record.file().getFileName().toString().replaceFirst("\\.json$", ".save") + ".")
                .title("Game").width(440).cancellable()
                .items("Save game as...", "Load game... (Ctrl+L)", "Turn note (F10)", "Statistics", "Difficulty...", "Quit"),
                (closed, ok) -> {
                    if (!ok) {
                        return;
                    }
                    switch (closed.item()) {
                        case 0 -> openSaveAs();
                        case 1 -> openLoadMenu();
                        case 2 -> openNote();
                        case 3 -> openStats();
                        case 4 -> openDifficultyMenu();
                        case 5 -> Gdx.app.exit();
                        default -> {
                        }
                    }
                });
    }

    /** Уровень сложности с запуска ({@code s4x.difficulty}): номер уровня; нет такого — по умолчанию. */
    private void applyStartDifficulty() {
        Integer level = Integer.getInteger("s4x.difficulty");
        if (level != null && level >= 0 && level < world.difficultyLevels().size()) {
            world.setDifficulty(level);
        }
    }

    /** «Difficulty»: смена уровня на лету; действует с ближайших расчётов (щиты ИИ, цена технологий, довольные). */
    private void openDifficultyMenu() {
        java.util.List<dev.game4x.core.data.DifficultyDef> levels = world.difficultyLevels();
        if (levels.isEmpty()) {
            panel.showNote("This game has no difficulty levels");
            return;
        }
        String[] labels = new String[levels.size()];
        for (int i = 0; i < labels.length; i++) {
            labels[i] = levels.get(i).name() + (i == world.difficulty() ? "  (current)" : "");
        }
        popups.show(Popup.text("Difficulty can be changed at any time; it applies from the next calculation.")
                .title("Difficulty").width(440).cancellable().items(labels), (closed, ok) -> {
                    if (ok) {
                        world.setDifficulty(closed.item());
                        refresh();
                        panel.showNote("Difficulty: " + levels.get(closed.item()).name());
                    }
                });
    }

    /** «Save game as…»: имя файла в каталоге партии; файл не перепишется следующими ходами. */
    private void openSaveAs() {
        popups.show(Popup.text("Save the game in " + record.dir().getFileName() + "/ as:").title("Save Game")
                .width(520).cancellable().row("Name").field(record.file().getFileName().toString()
                        .replaceFirst("\\.json$", "") + "-turn" + record.turn(), 60), (closed, ok) -> {
                    if (ok) {
                        try {
                            panel.showNote("Saved to " + record.saveAs(closed.field(0)).getFileName());
                        } catch (RuntimeException e) {
                            panel.showError("Cannot save: " + e.getMessage());
                        }
                    }
                });
        popups.focus(0);
    }

    /** Сколько последних сохранений предлагает «Load game…». */
    private static final int LOAD_CHOICES = 10;

    /**
     * «Load game…» (и Ctrl+L): последние сохранения каталога партии (без записи — {@code playtest/recorded}), новые
     * первыми. Загрузка — в том же окне ({@link #loadGame}).
     */
    private void openLoadMenu() {
        Path dir = record != null ? record.dir() : GameRecord.defaultDir();
        java.util.List<Path> saves = GameRecord.saves(dir);
        if (saves.size() > LOAD_CHOICES) {
            saves = saves.subList(0, LOAD_CHOICES);
        }
        if (saves.isEmpty()) {
            panel.showNote("No saved games in " + dir);
            return;
        }
        java.time.format.DateTimeFormatter when = java.time.format.DateTimeFormatter.ofPattern("MMM d HH:mm",
                java.util.Locale.ENGLISH);
        String[] labels = new String[saves.size()];
        for (int i = 0; i < labels.length; i++) {
            java.time.LocalDateTime time = java.time.LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(
                    saves.get(i).toFile().lastModified()), java.time.ZoneId.systemDefault());
            labels[i] = saves.get(i).getFileName().toString().replaceFirst("\\.save$", "")
                    + "  (" + when.format(time) + ")";
        }
        java.util.List<Path> shown = saves;
        popups.show(Popup.text("Load which game? A snapshot loads as a new branch and stays as it was.")
                .title("Load Game").width(640).cancellable().items(labels), (closed, ok) -> {
                    if (ok) {
                        loadGame(shown.get(closed.item()));
                    }
                });
    }

    /**
     * Партия из сохранения в том же окне ({@link GameRecord#load}): мир, запись и кубики меняются целиком, как при
     * запуске с {@code s4x.load}; ИИ состояния между ходами не держит, поэтому подменять больше нечего.
     */
    private void loadGame(Path file) {
        GameRecord loaded;
        try {
            loaded = GameRecord.load(file);
        } catch (RuntimeException e) {
            panel.showError("Cannot load " + file.getFileName() + ": " + (e.getCause() != null
                    ? e.getCause().getMessage() : e.getMessage()));
            return;
        }
        settle();
        record = loaded;
        recordEndShown = false;
        generatorAvailable = false;
        panelVisible = false;
        targeting = TARGET_NONE;
        stats.close();
        if (tileInfo.isOpen()) {
            tileInfo.close();
        }
        if (procTileInfo != null) {
            procTileInfo.close();
        }
        if (contextMenu.isOpen()) {
            contextMenu.close();
        }
        showRecorded();
        refresh();
        // Камера — на первый свой город, иначе на первый свой юнит.
        int look = World.NONE;
        for (int city = 0; city < world.cityCount() && look == World.NONE; city++) {
            if (world.cityOwner(city) == activePlayer) {
                look = world.cityTile(city);
            }
        }
        for (int unit = 0; unit < world.unitSlots() && look == World.NONE; unit++) {
            if (world.unitExists(unit) && world.unitOwner(unit) == activePlayer) {
                look = world.unitTile(unit);
            }
        }
        if (look != World.NONE) {
            lookAt(grid.posAt(look));
            camera.zoom = 1;
        }
        panel.showNote("Loaded " + file.getFileName() + "; recording to " + record.file().getFileName());
    }

    /** Экран статистики записанной партии. */
    private void openStats() {
        if (record == null) {
            panel.showNote("Statistics need a game record: start a game from the launcher or with -Ds4x.spec=<name>");
            return;
        }
        String human = world.playerCount() == 0 || world.playerCiv(activePlayer) == null ? ""
                : world.playerCiv(activePlayer).id();
        stats.open(record, human);
    }

    private void handleStatsInput() {
        if (Gdx.input.isKeyJustPressed(Input.Keys.ESCAPE) || Gdx.input.isKeyJustPressed(Input.Keys.ENTER)) {
            stats.close();
            return;
        }
        if (Gdx.input.isKeyJustPressed(Input.Keys.LEFT)) {
            stats.step(-1);
        }
        if (Gdx.input.isKeyJustPressed(Input.Keys.RIGHT)) {
            stats.step(1);
        }
        if (leftReleased) {
            stats.click(uiMX(), uiMY(), uiH());
        }
    }

    /** Окно комментария к ходу (F10): текст идёт в запись партии событием {@code note}. */
    private void openNote() {
        if (record == null) {
            panel.showNote("Notes go to a game record: start with -Ds4x.spec=<name>");
            return;
        }
        popups.show(Popup.text("What happened on turn " + record.turn() + "?").title("Turn Note").width(560)
                .cancellable().row("Note").field("", 120), (closed, ok) -> {
                    if (ok && !closed.field(0).isBlank()) {
                        record.note(closed.field(0));
                        panel.showNote("Note saved to " + record.file().getFileName());
                    }
                });
        popups.focus(0);
    }

    /** Строит карту по текущим значениям панели; при невыполнимых параметрах оставляет прежнюю. */
    private void regenerate() {
        try {
            long started = System.nanoTime();
            WorldMap generated = generatedMaps.create(panel.width.value, panel.height.value,
                    panel.wrapX.value == 1, panel.wrapY.value == 1, panel.params());
            long millis = (System.nanoTime() - started) / 1_000_000;
            World generatedWorld = generatedMaps.createWorld(generated, panel.seed.value);
            // Как в начале партии Civ3: у каждого игрока поселенец и рабочий, у экспансионистов ещё разведчик.
            int settler = unitType(generatedWorld, "settler", true);
            int worker = unitType(generatedWorld, "worker", false);
            int scout = unitType(generatedWorld, "scout", false);
            for (int player = 0; player < generated.startCount(); player++) {
                if (settler != World.NONE) {
                    generatedWorld.addUnit(settler, player, generated.startTile(player));
                }
                if (worker != World.NONE) {
                    generatedWorld.addUnit(worker, player, generated.startTile(player));
                }
                var civ = generatedWorld.playerCiv(player);
                if (scout != World.NONE && civ != null && civ.traits().contains("expansionist")) {
                    generatedWorld.addUnit(scout, player, generated.startTile(player));
                }
            }
            advisors.setTechPositions(generatedMaps.techPositions());
        if (procAdvisors != null) {
            procAdvisors.setTechPositions(procTechPositions());
        }
            buildingIcons.setPediaKeys(generatedMaps.buildingPediaKeys());
            advisors.setTechIcons(generatedMaps.techPediaKeys(), generatedMaps.unitPediaKeys(),
                    generatedMaps.techBuildings());
            unitSprites.setPedia(generatedMaps.unitPediaKeys(), generatedMaps.eraPediaKeys());
            civWords = generatedMaps.civWords();
            eraResearchers = generatedMaps.eraResearchers();
            civPediaKeys = generatedMaps.civPediaKeys();
            civNumbers = generatedMaps.civNumbers();
            showMap(generatedWorld, generatedMaps.resourceIcons(), generatedMaps.unitIcons(),
                    generatedMaps.rangedUnits(), generatedMaps.civColors(), generatedMaps.civCultures());
            Gdx.graphics.setTitle("strategy-4x — generated map, seed " + panel.seed.value);
            panel.showGenerated(generated.grid().tileCount(), millis, composition(generated));
            if (System.getProperty("s4x.screenshot") == null) {
                // Настройки запоминаются сами; разовый запуск ради кадра их не трогает.
                panel.save();
            }
        } catch (IllegalArgumentException e) {
            panel.showError(e.getMessage());
            if (map == null) {
                throw e;
            }
        }
    }

    /**
     * Номер типа юнита с таким id; если его нет — первый сухопутный тип, умеющий (или не умеющий)
     * основывать города; {@link World#NONE}, если не нашлось и такого.
     */
    /**
     * Красит игроков в цвета их цивилизаций: цвет берётся из палитры одежды юнитов
     * {@code Art/Units/Palettes/ntpNN.pcx}. Игроки без цивилизации остаются при цветах по умолчанию.
     */
    private void applyCivColors(World shown, Map<String, Integer> civColors) {
        for (int player = 0; player < PLAYER_COLORS.length; player++) {
            PLAYER_COLORS[player].set(DEFAULT_COLORS[player % DEFAULT_COLORS.length]);
            var civ = player < shown.playerCount() ? shown.playerCiv(player) : null;
            Integer index = civ == null ? null : civColors.get(civ.id());
            if (index == null || civ3.isEmpty()) {
                continue;
            }
            Path palette = civ3.get().root().resolve(String.format("Art/Units/Palettes/ntp%02d.pcx", index));
            if (java.nio.file.Files.isRegularFile(palette)) {
                int rgb = dev.game4x.assets.civ3.PcxReader.read(palette).paletteRgb()[CIV_COLOR_SHADE];
                PLAYER_COLORS[player].set((rgb >> 16 & 0xFF) / 255f, (rgb >> 8 & 0xFF) / 255f, (rgb & 0xFF) / 255f, 1);
            }
        }
        // Варвары — белые: их номер идёт сразу за последним игроком.
        PLAYER_COLORS[shown.barbarianPlayer() % PLAYER_COLORS.length].set(Color.WHITE);
    }

    private static int unitType(World in, String id, boolean foundsCity) {
        int fallback = World.NONE;
        for (int type = 0; type < in.unitTypes().size(); type++) {
            var def = in.unitTypes().get(type);
            if (def.id().equals(id)) {
                return type;
            }
            boolean land = !def.tags().contains(UnitRules.TAG_SEA) && !def.tags().contains(UnitRules.TAG_AIR);
            if (fallback == World.NONE && land && def.tags().contains(UnitRules.TAG_FOUNDS_CITY) == foundsCity) {
                fallback = type;
            }
        }
        return fallback;
    }

    /**
     * Состав карты для панели: доля суши и из какого рельефа она состоит, в процентах от суши.
     * Высота и покров считаются независимо (лес на холмах — и лес, и холмы), грунт — у открытых
     * ровных клеток.
     */
    private String composition(WorldMap worldMap) {
        GridTopology topology = worldMap.grid();
        Map<String, Integer> tiles = new HashMap<>();
        int land = 0;
        for (int i = 0; i < topology.tileCount(); i++) {
            if (worldMap.isWater(i)) {
                continue;
            }
            land++;
            if (worldMap.reliefAt(i) != null) {
                tiles.merge(worldMap.reliefAt(i).id(), 1, Integer::sum);
            }
            if (worldMap.coverAt(i) != null) {
                tiles.merge(worldMap.coverAt(i).id(), 1, Integer::sum);
            }
            if (worldMap.reliefAt(i) == null && worldMap.coverAt(i) == null) {
                tiles.merge(worldMap.groundAt(i).id(), 1, Integer::sum);
            }
        }
        boolean russian = panel.isRussian();
        String[][] names = {
                {"grassland", "луг", "grass"}, {"plains", "равнина", "plains"}, {"desert", "пустыня", "desert"},
                {"tundra", "тундра", "tundra"}, {"flood_plain", "поймы", "flood plains"}, {"forest", "лес", "forest"}, {"jungle", "джунгли", "jungle"},
                {"marsh", "болота", "marsh"}, {"hills", "холмы", "hills"}, {"mountains", "горы", "mountains"},
        };
        StringBuilder text = new StringBuilder(russian ? "Суша " : "Land ")
                .append(Math.round(100f * land / topology.tileCount())).append(russian ? "% карты. Из неё:" : "% of map:");
        for (String[] name : names) {
            int percent = land == 0 ? 0 : Math.round(100f * tiles.getOrDefault(name[0], 0) / land);
            text.append(' ').append(name[russian ? 1 : 2]).append(' ').append(percent).append("%,");
        }
        text.setLength(text.length() - 1);
        return text.toString();
    }

    private void showMap(World shown, Map<String, Integer> resourceIcons, Map<String, Integer> unitIcons,
                         java.util.Set<String> rangedUnits, Map<String, Integer> civColors,
                         Map<String, Integer> civCultures) {
        tileNotes.clear();
        applyCivColors(shown, civColors);
        int[] cultures = new int[shown.playerCount()];
        int[] palettes = new int[shown.playerCount()];
        for (int player = 0; player < cultures.length; player++) {
            palettes[player] = shown.playerCiv(player) == null ? -1
                    : civColors.getOrDefault(shown.playerCiv(player).id(), -1);
            // У безымянного игрока — европейская группа: так города выглядели до появления цивилизаций.
            cultures[player] = shown.playerCiv(player) == null ? 1
                    : civCultures.getOrDefault(shown.playerCiv(player).id(), 1);
        }
        citizenHeads.setPlayerCultures(cultures);
        procCityStyles = new int[cultures.length];
        for (int player = 0; player < cultures.length; player++) {
            procCityStyles[player] = PROC_STYLE_OF_GROUP[Math.max(0, Math.min(PROC_STYLE_OF_GROUP.length - 1, cultures[player]))];
        }
        citizenHeads.setPlayerColors(palettes);
        String[] leaderKeys = new String[shown.playerCount()];
        String[] leaderTitles = new String[shown.playerCount()];
        int[] raceNumbers = new int[shown.playerCount()];
        String[] peoples = new String[shown.playerCount()];
        for (int player = 0; player < leaderKeys.length; player++) {
            String[] words = shown.playerCiv(player) == null ? null : civWords.get(shown.playerCiv(player).id());
            leaderKeys[player] = shown.playerCiv(player) == null ? null : civPediaKeys.get(shown.playerCiv(player).id());
            leaderTitles[player] = words == null ? "" : words[1];
            peoples[player] = words == null ? "" : words[0];
            raceNumbers[player] = shown.playerCiv(player) == null ? 0
                    : civNumbers.getOrDefault(shown.playerCiv(player).id(), 0);
        }
        leaderArt.setPlayers(leaderKeys, leaderTitles);
        diplomacy.setPlayers(raceNumbers, peoples);
        diplomacy.close();
        espionage.close();
        advisors.close();
        advisors.setResourceIcons(resourceIcons);
        cityScreen.setResourceIcons(resourceIcons);
        world = shown;
        applyStartDifficulty();
        activePlayer = 0;
        pendingCityClick = World.NONE;
        combatRandom = new SplittableRandom(Long.getLong("s4x.combatseed", 1L));
        selectedUnit = World.NONE;
        openCity = World.NONE;
        unitTypeToPlace = Math.max(0, unitType(shown, "warrior", false));
        units.setIcons(unitIcons);
        WorldMap worldMap = shown.map();
        civ3Terrain.ifPresent(Civ3TerrainRenderer::dispose);
        civ3Overlays.ifPresent(Civ3OverlayRenderer::dispose);
        civ3Rivers.ifPresent(Civ3RiverRenderer::dispose);
        map = MapSnapshot.of(shown);
        grid = map.grid();
        if (cities != null) {
            cities.dispose();
        }
        cities = new Civ3CityRenderer(civ3, iso, map, PLAYER_COLORS, citizenHeads);
        cities.setProc(proc);
        cities.setProcStyles(procCityStyles);
        cities.update(map, viewer());
        units.setViewer(viewer());
        pathfinder = new Pathfinder(grid);
        pathScratch = pathfinder.newScratch();
        civ3Terrain = civ3.flatMap(install -> Civ3TerrainRenderer.create(install, iso, map));
        civ3Overlays = civ3Terrain.map(terrain -> new Civ3OverlayRenderer(civ3.get(), iso, map));
        civ3Rivers = civ3Terrain.map(terrain -> new Civ3RiverRenderer(civ3.get(), iso, map));
        civ3Resources.ifPresent(Civ3ResourceRenderer::dispose);
        civ3Resources = civ3Terrain.map(terrain -> new Civ3ResourceRenderer(civ3.get(), iso, map, resourceIcons));
        procTerrain = proc == null ? null : new ProcTerrainRenderer(iso, proc);
        if (procTerrain != null) {
            procTerrain.update(map, viewer());
        }

        hovered = null;
        path = new int[0];
        improvements.update(map, viewer());
        fog.update(map, viewer());
        civ3Hud.setMap(map, PLAYER_COLORS, mapWidthPixels(), mapHeightPixels(), viewer());
        animator.reset(grid, mapWidthPixels(), mapHeightPixels(), rangedUnits);
    }

    /** Открывает экран советника активного игрока, если есть его графика и есть игроки. */
    private void openAdvisor(int advisor) {
        if (!advisors.available() && procAdvisors != null && world.playerCount() > 0 && advisor >= 0) {
            sounds.ui(SoundPlayer.CLICK);
            openCity = World.NONE;
            hud.closeMenu();
            procAdvisors.open(advisor);
            return;
        }
        if (!advisors.available() || world.playerCount() == 0) {
            panel.showError("Advisor screens need the Civilization III art and at least one player");
            return;
        }
        sounds.ui(SoundPlayer.CLICK);
        openCity = World.NONE;
        hud.closeMenu();
        advisors.open(advisor, map, activePlayer);
    }

    /** Ввод при открытом экране советника: F1–F6 меняют советника, Esc закрывает, щелчки — по самому экрану. */
    private void handleAdvisorInput() {
        hovered = null;
        path = new int[0];
        if (Gdx.input.isKeyJustPressed(Input.Keys.ESCAPE)) {
            sounds.ui(SoundPlayer.CANCEL);
            advisors.close();
            return;
        }
        for (int advisor = 0; advisor < 6; advisor++) {
            if (Gdx.input.isKeyJustPressed(Input.Keys.F1 + advisor)) {
                advisors.open(advisor, map, activePlayer);
            }
        }
        if (Gdx.input.isKeyJustPressed(Input.Keys.LEFT)) advisors.shiftEra(-1);
        if (Gdx.input.isKeyJustPressed(Input.Keys.RIGHT)) advisors.shiftEra(1);
        advisors.layout(uiW(), uiH());
        // Ползунки науки и развлечений: щелчок по дорожке, «−» или «+»; зажатой мышью ручку можно тянуть.
        if (Gdx.input.isButtonPressed(Input.Buttons.LEFT)) {
            for (int slider = 0; slider < 2; slider++) {
                boolean science = slider == AdvisorScreen.SCIENCE_SLIDER;
                int current = science ? world.playerScienceRate(activePlayer) : world.playerLuxuryRate(activePlayer);
                int value = advisors.sliderValue(slider, uiMX(), uiMY(), uiH(),
                        current, !leftJustDown);
                if (value < 0) {
                    continue;
                }
                if (value != current) {
                    if (science) {
                        ResearchRules.setScienceRate(world, activePlayer, value);
                    } else {
                        ResearchRules.setLuxuryRate(world, activePlayer, value);
                    }
                    refresh();
                }
                return;
            }
        }
        if (!leftJustDown) {
            return;
        }
        int action = advisors.click(uiMX(), uiMY(), uiH(), map, activePlayer);
        int value = advisors.actionValue();
        switch (action) {
            case AdvisorScreen.ACT_CLOSE -> {
                sounds.ui(SoundPlayer.CANCEL);
                advisors.close();
            }
            case AdvisorScreen.ACT_GOVERNMENT -> {
                sounds.ui(SoundPlayer.CLICK);
                startRevolution();
            }
            case AdvisorScreen.ACT_CITY -> {
                sounds.ui(SoundPlayer.CITY);
                advisors.close();
                selectedUnit = World.NONE;
                openCity = value;
                lookAt(grid.posAt(world.cityTile(value)));
            }
            case AdvisorScreen.ACT_UNIT -> {
                // Свой юнит становится выбранным, на чужого камера только смотрит.
                sounds.ui(SoundPlayer.CLICK);
                advisors.close();
                selectedUnit = world.unitOwner(value) == activePlayer ? value : World.NONE;
                lookAt(grid.posAt(world.unitTile(value)));
            }
            case AdvisorScreen.ACT_RESEARCH -> {
                sounds.ui(SoundPlayer.CLICK);
                // Открытую технологию игрок берёт сразу, закрытую — целью: путь к ней встаёт в очередь.
                if (!ResearchRules.setResearch(world, activePlayer, value)) {
                    ResearchRules.setGoal(world, activePlayer, value);
                }
                refresh();
            }
            case AdvisorScreen.ACT_TALK -> openDiplomacy(value);
            default -> {
            }
        }
    }

    /**
     * Что другой игрок может сейчас продать активному: номера ресурсов; {@code null} — между столицами нет
     * торгового пути (или идёт война). Для торгового советника.
     */
    private int[] tradeGoods(int other) {
        if (!dev.game4x.core.rules.TradeRules.linked(world, activePlayer, other)) {
            return null;
        }
        long[] items = dev.game4x.core.diplomacy.DealRules.offerable(world, other, activePlayer);
        int[] goods = new int[items.length];
        int count = 0;
        for (long item : items) {
            if (dev.game4x.core.diplomacy.DealRules.kind(item) == dev.game4x.core.diplomacy.DealRules.Kind.RESOURCE) {
                goods[count++] = dev.game4x.core.diplomacy.DealRules.arg(item);
            }
        }
        return java.util.Arrays.copyOf(goods, count);
    }

    /** Начинает переговоры активного игрока с другим: экран поверх карты, советник закрывается. */
    private void openDiplomacy(int other) {
        if (!diplomacy.available() && procDiplomacy != null && other != activePlayer && other >= 0
                && other < world.playerCount()) {
            sounds.ui(SoundPlayer.CLICK);
            if (procAdvisors != null) {
                procAdvisors.close();
            }
            openCity = World.NONE;
            hud.closeMenu();
            procDiplomacy.open(new ProcDiplomacyPort(world, activePlayer, other), activePlayer, other);
            return;
        }
        if (!diplomacy.available() || other == activePlayer || other < 0 || other >= world.playerCount()) {
            return;
        }
        sounds.ui(SoundPlayer.CLICK);
        advisors.close();
        openCity = World.NONE;
        hud.closeMenu();
        diplomacy.open(world, activePlayer, other);
    }

    /**
     * Квадратные кнопки правой панели, которые сейчас видны: D — когда игроку открыты посольства, E — когда он может
     * вести шпионаж ({@link EspionageRules#canConduct}: дипломатами или шпионами разведуправления).
     */
    private int consoleButtons() {
        if (world.playerCount() == 0 || activePlayer >= world.playerCount()) {
            return 0;
        }
        int shown = 0;
        if (diplomacy.available() && EspionageRules.diplomaticAdvance(world, activePlayer)) {
            shown |= Civ3Hud.CONSOLE_DIPLOMACY;
        }
        if (espionage.available() && EspionageRules.canConduct(world, activePlayer)) {
            shown |= Civ3Hud.CONSOLE_ESPIONAGE;
        }
        return shown;
    }

    /** Знакомые активному игроку державы, с которыми можно говорить, по порядку номеров. */
    private int[] knownCivilizations() {
        int[] known = new int[world.playerCount()];
        int count = 0;
        for (int other = 0; other < world.playerCount(); other++) {
            if (other != activePlayer && other != world.barbarianPlayer() && world.hasContact(activePlayer, other)
                    && (world.cityCountOf(other) > 0 || world.unitCountOf(other) > 0)) {
                known[count++] = other;
            }
        }
        return java.util.Arrays.copyOf(known, count);
    }

    /**
     * Кнопка D, как в оригинале: окно {@code #PICKWHOM} «Pick the civilization...» со знакомыми державами
     * («Prussia (at Peace)»); выбор начинает переговоры.
     */
    private void pickCivilization() {
        int[] known = knownCivilizations();
        if (known.length == 0) {
            popups.show(Popup.text("We don't know of any other civilizations.").title("Foreign Ministry"));
            return;
        }
        String[] labels = new String[known.length];
        for (int i = 0; i < known.length; i++) {
            labels[i] = map.playerName(known[i]) + (world.atWar(activePlayer, known[i]) ? " (at War)" : " (at Peace)");
        }
        Popup pick = script.popup("PICKWHOM").map(found -> Popup.of(found))
                .orElse(Popup.titled("Pick the civilization...").width(400));
        pickingCiv = true;
        popups.show(pick.items(labels).cancellable(), (closed, ok) -> {
            pickingCiv = false;
            if (ok && closed.item() >= 0 && closed.item() < known.length) {
                openDiplomacy(known[closed.item()]);
            }
        });
    }

    /** Кнопка E: экран шпионажа активного игрока; {@code target} — какую державу выбрать сразу. */
    private void openEspionage(int target) {
        if (!espionage.available() && procDiplomacy != null && world.playerCount() > 0) {
            procEspionage(target);
            return;
        }
        if (!espionage.available() || world.playerCount() == 0) {
            return;
        }
        sounds.ui(SoundPlayer.CLICK);
        advisors.close();
        openCity = World.NONE;
        hud.closeMenu();
        espionage.open(world, activePlayer, target);
    }

    /**
     * Шпионаж без листов Civ3: цепочка окон «держава → миссия → город → режим риска», затем та же
     * {@code EspionageRules.perform}, что у {@code EspionageScreen}, и тот же {@code missionDone}.
     */
    private void procEspionage(int chosenTarget) {
        if (!EspionageRules.canConduct(world, activePlayer)) {
            popups.show(Popup.text("We have no diplomats or spies able to work abroad. Learn the technology for "
                    + "embassies or build an intelligence center.").title("Espionage"));
            return;
        }
        int[] known = knownCivilizations();
        if (known.length == 0) {
            popups.show(Popup.text("We don't know of any other civilizations.").title("Espionage"));
            return;
        }
        if (chosenTarget != World.NONE) {
            procMission(chosenTarget);
            return;
        }
        String[] labels = new String[known.length];
        for (int i = 0; i < known.length; i++) {
            labels[i] = map.playerName(known[i]);
        }
        popups.show(Popup.titled("Espionage: choose the civilization").width(400).items(labels).cancellable(),
                (closed, ok) -> {
                    if (ok && closed.item() >= 0 && closed.item() < known.length) {
                        procMission(known[closed.item()]);
                    }
                });
    }

    private void procMission(int target) {
        boolean spy = !EspionageRules.diplomaticAdvance(world, activePlayer)
                && EspionageRules.intelligenceCenter(world, activePlayer);
        var missions = world.rules().diplomacy().missions();
        java.util.List<Integer> open = new java.util.ArrayList<>();
        java.util.List<String> labels = new java.util.ArrayList<>();
        for (int i = 0; i < missions.size(); i++) {
            EspionageRules.Mission verdict = EspionageRules.canPerform(world, activePlayer, target, i, spy,
                    World.NONE);
            if (verdict == EspionageRules.Mission.OK || verdict == EspionageRules.Mission.NO_GOLD) {
                open.add(i);
                int price = EspionageRules.cost(world, activePlayer, target, i, World.NONE,
                        EspionageRules.IMMEDIATELY);
                labels.add(missions.get(i).name() + (price < 0 ? "" : " (" + price + " gold)"));
            }
        }
        if (open.isEmpty()) {
            popups.show(Popup.text("No mission against " + map.playerName(target) + " is possible now.")
                    .title("Espionage"));
            return;
        }
        popups.show(Popup.titled("Mission against " + map.playerName(target)).width(460)
                .items(labels.toArray(new String[0])).cancellable(), (closed, ok) -> {
            if (!ok || closed.item() < 0 || closed.item() >= open.size()) {
                return;
            }
            int mission = open.get(closed.item());
            if (!EspionageRules.needsCity(missions.get(mission))) {
                procRisk(target, mission, World.NONE, spy);
                return;
            }
            java.util.List<Integer> cities = new java.util.ArrayList<>();
            java.util.List<String> names = new java.util.ArrayList<>();
            for (int city = 0; city < world.cityCount(); city++) {
                if (world.cityOwner(city) == target) {
                    cities.add(city);
                    names.add(world.cityName(city));
                }
            }
            if (cities.isEmpty()) {
                return;
            }
            popups.show(Popup.titled("Which city?").width(400).items(names.toArray(new String[0])).cancellable(),
                    (second, okCity) -> {
                        if (okCity && second.item() >= 0 && second.item() < cities.size()) {
                            procRisk(target, mission, cities.get(second.item()), spy);
                        }
                    });
        });
    }

    private void procRisk(int target, int mission, int city, boolean spy) {
        if (!EspionageRules.risky(world.rules().diplomacy().missions().get(mission))) {
            procPerform(target, mission, city, spy, EspionageRules.IMMEDIATELY);
            return;
        }
        String[] labels = new String[3];
        String[] names = {"Immediately", "Carefully", "Safely"};
        for (int level = 0; level < 3; level++) {
            labels[level] = names[level] + " (" + EspionageRules.cost(world, activePlayer, target, mission, city,
                    level) + " gold)";
        }
        popups.show(Popup.titled("How much risk?").width(400).items(labels).cancellable(), (closed, ok) -> {
            if (ok && closed.item() >= 0 && closed.item() < 3) {
                procPerform(target, mission, city, spy, closed.item());
            }
        });
    }

    private void procPerform(int target, int mission, int city, boolean spy, int risk) {
        EspionageRules.Mission verdict = EspionageRules.canPerform(world, activePlayer, target, mission, spy, city,
                risk);
        if (verdict != EspionageRules.Mission.OK) {
            popups.show(Popup.text(verdict == EspionageRules.Mission.NO_GOLD ? "We do not have enough gold."
                    : verdict == EspionageRules.Mission.NOT_IMPLEMENTED ? "This mission is not in the game yet."
                    : "This mission cannot be carried out now.").title("Espionage"));
            return;
        }
        int result = EspionageRules.perform(world, activePlayer, target, mission, spy, city, risk, combatRandom);
        missionDone(target, mission, city, result);
    }

    /** Ввод на экране шпионажа: щелчки — по самому экрану, Esc закрывает. */
    private void handleEspionageInput() {
        hovered = null;
        path = new int[0];
        espionage.layout(uiW(), uiH());
        if (Gdx.input.isKeyJustPressed(Input.Keys.ESCAPE)) {
            sounds.ui(SoundPlayer.CANCEL);
            espionage.close();
        } else if (leftJustDown) {
            sounds.ui(SoundPlayer.CLICK);
            espionage.click(uiMX(), uiMY(), uiH());
        }
    }

    /**
     * Для проверки по кадру ({@code s4x.spyprep}): посольство и шпион активного игрока у {@code target},
     * разведуправление в его столице и 5000 золотых — чтобы с экрана шпионажа были открыты все миссии.
     */
    private void prepareSpying(int target) {
        if (target < 0 || target >= world.playerCount() || target == activePlayer) {
            return;
        }
        world.setContact(activePlayer, target);
        world.setEmbassy(activePlayer, target);
        world.setSpy(activePlayer, target, true);
        world.setPlayerGold(activePlayer, Math.max(world.playerGold(activePlayer), 5000));
        int capital = DiplomacyRules.capital(world, activePlayer);
        for (int building = 0; building < world.buildings().size() && capital != World.NONE; building++) {
            if (world.buildings().get(building).tags().contains(dev.game4x.core.data.BuildingDef.TAG_SPY_MISSIONS)
                    && !EspionageRules.intelligenceCenter(world, activePlayer)) {
                world.addBuilding(capital, building);
            }
        }
        refresh();
    }

    /**
     * Миссия с экрана шпионажа проведена: новый снимок мира и доклад — окно оригинала {@code #ESPIONAGE_MISSION_*}
     * по миссии и итогу (без {@code script.txt} — строка от нас). После осмотра города открывается его экран.
     */
    private void missionDone(int target, int mission, int city, int result) {
        refresh();
        String id = world.rules().diplomacy().missions().get(mission).id();
        EspionageRules.Outcome outcome = EspionageRules.outcome(result);
        int capital = DiplomacyRules.capital(world, target);
        String theirs = city != World.NONE ? world.cityName(city) : capital != World.NONE ? world.cityName(capital) : "";
        String noun = civWord(target, 0, map.playerName(target));
        String title = civWord(target, 1, "");
        String leader = world.playerCiv(target) == null || world.playerCiv(target).leader().isEmpty()
                ? map.playerName(target) : world.playerCiv(target).leader();
        switch (id) {
            case EspionageRules.MISSION_EMBASSY -> {
                if (capital == World.NONE) {
                    return;
                }
                int size = world.cityPopulation(capital);
                String kind = size <= world.rules().townMaxSize() ? "town"
                        : size <= world.rules().cityMaxSize() ? "city" : "metropolis";
                String adjective = world.playerCiv(target) == null ? map.playerName(target)
                        : world.playerCiv(target).adjective();
                missionReport("ESPIONAGE_MISSION_ESTABLISH_EMBASSY_SUCCESS", Popup.HAPPY,
                        "We have established an embassy in " + theirs + ".", "TITLE0=" + rulerTitle(),
                        "CIVADJ1=" + adjective, "CITYSIZE2=" + kind, "CITY3=" + theirs);
            }
            case EspionageRules.MISSION_INVESTIGATE_CITY -> {
                Runnable open = () -> {
                    if (city < world.cityCount() && world.cityOwner(city) == target) {
                        openCity = city;
                        selectedUnit = World.NONE;
                    }
                };
                if (!showScriptPopup("ESPIONAGE_MISSION_INVESTIGATE_CITY_SUCCESS", (closed, ok) -> open.run(),
                        "CITY0=" + theirs, "CITY1=" + theirs)) {
                    open.run();
                }
            }
            case EspionageRules.MISSION_STEAL_TECH -> {
                switch (outcome) {
                    case SUCCESS -> {
                        String tech = world.techs().get(EspionageRules.stolenTech(result)).name();
                        missionReport("ESPIONAGE_MISSION_STEAL_TECH_SUCCESS", Popup.HAPPY,
                                "We have stolen " + tech + " from the " + noun + ".", "CITY0=" + theirs,
                                "CIVNOUN1=" + noun);
                        panel.showNote("Stolen technology: " + tech);
                    }
                    case UNABLE -> missionReport("ESPIONAGE_MISSION_STEAL_TECH_UNABLE", Popup.SAD,
                            "The " + noun + " know nothing we could steal.", "CITY0=" + theirs, "CIVNOUN1=" + noun,
                            "RULER_TITLE2=" + rulerTitle());
                    case FAILED -> missionReport("ESPIONAGE_MISSION_STEAL_TECH_FAILURE", Popup.SAD,
                            "Our agent in " + theirs + " failed to steal a technology.", "CITY0=" + theirs,
                            "CITY1=" + theirs);
                    default -> missionReport("ESPIONAGE_MISSION_STEAL_TECH_FAILURE_CAUGHT", Popup.ANGRY,
                            "Our agent in " + theirs + " was caught.", "CITY0=" + theirs, "CITY1=" + theirs,
                            "TITLE2=" + title, "LEADER3=" + leader);
                }
            }
            case EspionageRules.MISSION_STEAL_MAP -> {
                switch (outcome) {
                    case SUCCESS -> missionReport("ESPIONAGE_MISSION_STEAL_WORLD_MAP_SUCCESS", Popup.HAPPY,
                            "We have stolen the world map of the " + noun + ".", "CITY0=" + theirs,
                            "CIVNOUN1=" + noun);
                    case FAILED -> missionReport("ESPIONAGE_MISSION_STEAL_WORLD_MAP_FAILURE", Popup.SAD,
                            "Our spy in " + theirs + " failed to steal the world map.", "CITY0=" + theirs,
                            "CITY1=" + theirs);
                    default -> missionReport("ESPIONAGE_MISSION_STEAL_WORLD_MAP_FAILURE_CAUGHT", Popup.ANGRY,
                            "Our spy in " + theirs + " was caught.", "CITY0=" + theirs, "CITY1=" + theirs,
                            "TITLE2=" + title, "LEADER3=" + leader);
                }
            }
            case EspionageRules.MISSION_PLANT_SPY -> {
                if (outcome == EspionageRules.Outcome.SUCCESS) {
                    missionReport("ESPIONAGE_MISSION_PLANT_MOLE_SUCCESS", Popup.HAPPY,
                            "We now have an agent in " + theirs + ".", "CITY0=" + theirs);
                } else {
                    missionReport("ESPIONAGE_MISSION_PLANT_MOLE_FAILURE", Popup.ANGRY,
                            "Our agent in " + theirs + " was caught and killed.", "CITY0=" + theirs,
                            "TITLE1=" + title, "LEADER2=" + leader);
                }
            }
            case EspionageRules.MISSION_EXPOSE_SPY -> {
                // Шпион цели сидел в нашей столице, наш — в её.
                int home = DiplomacyRules.capital(world, activePlayer);
                String ours = home == World.NONE ? "" : world.cityName(home);
                switch (outcome) {
                    case SUCCESS -> missionReport("ESPIONAGE_MISSION_EXPOSE_MOLE_SUCCESS", Popup.HAPPY,
                            "We have exposed the spy of " + leader + " in " + ours + ".", "CITY0=" + ours,
                            "TITLE1=" + title, "LEADER2=" + leader);
                    // Своей строки у оригинала нет: наш агент ушёл непойманным, но никого не нашёл.
                    case FAILED -> popups.show(Popup.text("Our agent in " + theirs + " found no spy of "
                            + leader + " among us.").advisor(Popup.FOREIGN, Popup.SAD));
                    default -> missionReport("ESPIONAGE_MISSION_EXPOSE_MOLE_FAILURE", Popup.ANGRY,
                            "Our spy in " + theirs + " was caught.", "CITY0=" + theirs, "TITLE1=" + title,
                            "LEADER2=" + leader);
                }
            }
            default -> {
            }
        }
    }

    /** Окно итога миссии из {@code script.txt}; без него — строка {@code fallback} у внешнего советника. */
    private void missionReport(String name, int mood, String fallback, String... args) {
        if (!showScriptPopup(name, (closed, ok) -> { }, args)) {
            popups.show(Popup.text(fallback).advisor(Popup.FOREIGN, mood));
        }
    }

    /** Ввод при открытых переговорах: щелчки — по самому экрану, Esc — шаг назад. */
    private void handleDiplomacyInput() {
        hovered = null;
        path = new int[0];
        diplomacy.layout(uiW(), uiH());
        if (Gdx.input.isKeyJustPressed(Input.Keys.ESCAPE)) {
            sounds.ui(SoundPlayer.CANCEL);
            diplomacy.back();
        } else if (leftJustDown) {
            sounds.ui(SoundPlayer.CLICK);
            diplomacy.click(uiMX(), uiMY(), uiH());
        } else if (Gdx.input.isButtonJustPressed(Input.Buttons.RIGHT)) {
            diplomacy.rightClick(uiMX(), uiMY(), uiH());
        }
        // Правая кнопка на экране переговоров не должна потом стать щелчком по карте.
        rightWasDown = false;
    }

    /** Левый край кнопок меню: вверху слева, а при открытой панели генератора — сразу за ней. */
    private int menuLeft() {
        return panelVisible ? 412 : 21;
    }

    /** Ввод при собственном экране советника: F1–F6 и закладки меняют советника, Esc и крестик закрывают. */
    private void handleProcAdvisorInput() {
        hovered = null;
        path = new int[0];
        if (Gdx.input.isKeyJustPressed(Input.Keys.ESCAPE)) {
            procAdvisors.close();
            return;
        }
        if (Gdx.input.isKeyJustPressed(Input.Keys.ENTER)) {
            endTurn();
            return;
        }
        boolean click = leftJustDown;
        if (Gdx.input.isKeyJustPressed(Input.Keys.LEFT)) {
            procAdvisors.scroll(-1);
        } else if (Gdx.input.isKeyJustPressed(Input.Keys.RIGHT)) {
            procAdvisors.scroll(1);
        }
        // Ползунки науки и развлечений внутреннего советника: нажали на дорожке и тянем, пока кнопка зажата.
        if (click) {
            procSliderDrag = procAdvisors.sliderAt(uiMX(), uiMY(), uiW(), uiH());
        } else if (!Gdx.input.isButtonPressed(Input.Buttons.LEFT)) {
            procSliderDrag = -1;
        }
        if (procSliderDrag >= 0) {
            boolean science = procSliderDrag == ProcAdvisorScreen.SCIENCE_SLIDER;
            int value = procAdvisors.sliderValue(uiMX(), uiW());
            int current = science ? map.playerScienceRate(activePlayer) : map.playerLuxuryRate(activePlayer);
            if (value != current) {
                if (science) {
                    ResearchRules.setScienceRate(world, activePlayer, value);
                } else {
                    ResearchRules.setLuxuryRate(world, activePlayer, value);
                }
                refresh();
            }
            return;
        }
        if (!click) {
            return;
        }
        int hit = procAdvisors.hit(uiMX(), uiMY(), uiW(),
                uiH(), map, activePlayer);
        if (hit == ProcAdvisorScreen.ACTION_CLOSE) {
            sounds.ui(SoundPlayer.CANCEL);
            procAdvisors.close();
        } else if (hit == ProcAdvisorScreen.RATE_SCIENCE || hit == ProcAdvisorScreen.RATE_LUXURY) {
            boolean science = hit == ProcAdvisorScreen.RATE_SCIENCE;
            int before = science ? map.playerScienceRate(activePlayer) : map.playerLuxuryRate(activePlayer);
            if (science) {
                ResearchRules.setScienceRate(world, activePlayer, before + 10);
            } else {
                ResearchRules.setLuxuryRate(world, activePlayer, before + 10);
            }
            refresh();
            int after = science ? map.playerScienceRate(activePlayer) : map.playerLuxuryRate(activePlayer);
            if (after == before) {
                if (science) {
                    ResearchRules.setScienceRate(world, activePlayer, 0);
                } else {
                    ResearchRules.setLuxuryRate(world, activePlayer, 0);
                }
                refresh();
            }
        } else if (hit == ProcAdvisorScreen.REVOLUTION) {
            startRevolution();
        } else if (hit == ProcAdvisorScreen.ARMY_VIEW) {
            procAdvisors.toggleArmyView();
        } else if (hit >= ProcAdvisorScreen.CULTURE_PICK) {
            procAdvisors.pickCultureCity(hit - ProcAdvisorScreen.CULTURE_PICK);
        } else if (hit >= ProcAdvisorScreen.ERA_TAB) {
            procAdvisors.showEra(hit - ProcAdvisorScreen.ERA_TAB);
        } else if (hit >= ProcAdvisorScreen.TALK) {
            procAdvisors.close();
            openDiplomacy(hit - ProcAdvisorScreen.TALK);
        } else if (hit >= ProcAdvisorScreen.TECH) {
            if (ResearchRules.setResearch(world, activePlayer, hit - ProcAdvisorScreen.TECH)) {
                refresh();
            }
        } else if (hit >= ProcAdvisorScreen.CITY) {
            procAdvisors.close();
            selectedUnit = World.NONE;
            openCity = hit - ProcAdvisorScreen.CITY;
            lookAt(grid.posAt(world.cityTile(openCity)));
        } else if (hit >= ProcAdvisorScreen.TAB) {
            procAdvisors.open(hit - ProcAdvisorScreen.TAB);
        }
    }

    /** Кнопки панели команд собственного рендера: что умеет юнит (биты Civ3Hud.CAN_*) → команда → значок и подпись. */
    private static java.util.List<ProcCommandBar.Entry> procCommands() {
        return java.util.List.of(
                new ProcCommandBar.Entry(Civ3Hud.CAN_FOUND_CITY, Civ3Hud.COMMAND_FOUND_CITY, "1f3e0", "Found city", "B"),
                new ProcCommandBar.Entry(Civ3Hud.CAN_COLONY, Civ3Hud.COMMAND_COLONY, "26fa", "Colony", "B"),
                new ProcCommandBar.Entry(Civ3Hud.CAN_JOIN_CITY, Civ3Hud.COMMAND_JOIN_CITY, "1f3db", "Join city", "Shift+J"),
                new ProcCommandBar.Entry(Civ3Hud.CAN_ROAD, Civ3Hud.COMMAND_ROAD, "1f9f1", "Road", "R"),
                new ProcCommandBar.Entry(Civ3Hud.CAN_RAILROAD, Civ3Hud.COMMAND_RAILROAD, "2699", "Railroad", "Shift+R"),
                new ProcCommandBar.Entry(Civ3Hud.CAN_MINE, Civ3Hud.COMMAND_MINE, "26cf", "Mine", "M"),
                new ProcCommandBar.Entry(Civ3Hud.CAN_IRRIGATE, Civ3Hud.COMMAND_IRRIGATE, "1f4a7", "Irrigate", "I"),
                new ProcCommandBar.Entry(Civ3Hud.CAN_CLEAR_FOREST, Civ3Hud.COMMAND_CLEAR_FOREST, "1f332", "Clear", "Shift+C"),
                new ProcCommandBar.Entry(Civ3Hud.CAN_CLEAR_WETLANDS, Civ3Hud.COMMAND_CLEAR_WETLANDS, "1f4a7", "Drain", "Shift+C"),
                new ProcCommandBar.Entry(Civ3Hud.CAN_FORTRESS, Civ3Hud.COMMAND_FORTRESS, "1f3f0", "Fortress", "Ctrl+F"),
                new ProcCommandBar.Entry(Civ3Hud.CAN_AIRFIELD, Civ3Hud.COMMAND_AIRFIELD, "2708", "Airfield", "Ctrl+A"),
                new ProcCommandBar.Entry(Civ3Hud.CAN_GOTO, Civ3Hud.COMMAND_GOTO, "1f9ed", "Go to", "G"),
                new ProcCommandBar.Entry(Civ3Hud.CAN_FORTIFY, Civ3Hud.COMMAND_FORTIFY, "1f6e1", "Fortify", "F"),
                new ProcCommandBar.Entry(Civ3Hud.CAN_SENTRY, Civ3Hud.COMMAND_SENTRY, "1f6a9", "Sentry", "Y"),
                new ProcCommandBar.Entry(Civ3Hud.CAN_SKIP, Civ3Hud.COMMAND_SKIP, "270b", "Hold", "Space"),
                new ProcCommandBar.Entry(Civ3Hud.CAN_WAIT, Civ3Hud.COMMAND_WAIT, "23f3", "Wait", "W"),
                new ProcCommandBar.Entry(Civ3Hud.CAN_BOMBARD, Civ3Hud.COMMAND_BOMBARD, "1f4a3", "Bombard", "B"),
                new ProcCommandBar.Entry(Civ3Hud.CAN_BOMBING, Civ3Hud.COMMAND_BOMBING, "1f4a5", "Bomb", "B"),
                new ProcCommandBar.Entry(Civ3Hud.CAN_INTERCEPT, Civ3Hud.COMMAND_INTERCEPT, "2708", "Intercept", "S"),
                new ProcCommandBar.Entry(Civ3Hud.CAN_REBASE, Civ3Hud.COMMAND_REBASE, "2708", "Rebase", ""),
                new ProcCommandBar.Entry(Civ3Hud.CAN_UPGRADE, Civ3Hud.COMMAND_UPGRADE, "2b50", "Upgrade", "U"),
                new ProcCommandBar.Entry(Civ3Hud.CAN_PILLAGE, Civ3Hud.COMMAND_PILLAGE, "1f525", "Pillage", "P"),
                new ProcCommandBar.Entry(Civ3Hud.CAN_DISBAND, Civ3Hud.COMMAND_DISBAND, "1f480", "Disband", "D"));
    }

    /** Открыт ли собственный экран города (режим без листов Civ3). */
    private boolean procCityOpen() {
        return procCity != null && openCity != World.NONE && !cityScreen.available()
                && !(procAdvisors != null && procAdvisors.isOpen());
    }

    /** Ввод при собственном экране города: строка списка меняет производство, кнопки — остальное. */
    private void handleProcCityInput() {
        hovered = null;
        path = new int[0];
        if (Gdx.input.isKeyJustPressed(Input.Keys.ESCAPE)) {
            openCity = World.NONE;
            procCity.reset();
            return;
        }
        if (Gdx.input.isKeyJustPressed(Input.Keys.ENTER)) {
            endTurn();
            return;
        }
        if (Gdx.input.isKeyPressed(Input.Keys.CONTROL_LEFT) || Gdx.input.isKeyPressed(Input.Keys.CONTROL_RIGHT)) {
            if (Gdx.input.isKeyJustPressed(Input.Keys.EQUALS) || Gdx.input.isKeyJustPressed(Input.Keys.PLUS)) {
                stepUiScale(1);
            } else if (Gdx.input.isKeyJustPressed(Input.Keys.MINUS)) {
                stepUiScale(-1);
            } else if (Gdx.input.isKeyJustPressed(Input.Keys.NUM_0)) {
                setUiScale(1f);
            }
        } else {
            if (Gdx.input.isKeyJustPressed(Input.Keys.EQUALS)) zoomBy(0.8f);
            if (Gdx.input.isKeyJustPressed(Input.Keys.MINUS)) zoomBy(1.25f);
        }
        if (!leftJustDown) {
            return;
        }
        if (!procCity.contains(uiMX(), uiMY(), uiW(), uiH())) {
            // Щелчок по карте между панелями: поставить или снять жителя на этой клетке.
            Vector3 point = camera.unproject(new Vector3(Gdx.input.getX(), Gdx.input.getY(), 0));
            TilePos tile = iso.tileAt(point.x, point.y);
            if (grid.contains(tile)) {
                clickInCity(grid.indexOf(grid.normalize(tile)));
            }
            return;
        }
        int hit = procCity.hit(uiMX(), uiMY(), uiW(),
                uiH(), map, openCity);
        switch (hit) {
            case ProcCityScreen.NONE -> {
            }
            case ProcCityScreen.ACTION_CLOSE -> {
                sounds.ui(SoundPlayer.CANCEL);
                openCity = World.NONE;
                procCity.reset();
            }
            case ProcCityScreen.ACTION_PREVIOUS, ProcCityScreen.ACTION_NEXT -> {
                int other = CityScreen.neighborCity(map, openCity, hit == ProcCityScreen.ACTION_NEXT ? 1 : -1);
                if (other != World.NONE) {
                    openCity = other;
                    procCity.reset();
                }
            }
            case ProcCityScreen.ACTION_HURRY -> hurryProduction(openCity);
            case ProcCityScreen.ACTION_WORKERS -> {
                CityRules.assignWorkers(world, openCity);
                int shown = openCity;
                refresh();
                openCity = shown;
            }
            default -> {
                int item = procCity.itemAt(hit, map, openCity);
                if (item != ProcCityScreen.NONE) {
                    sounds.ui(SoundPlayer.CLICK);
                    chooseProduction(openCity, item);
                }
            }
        }
    }

    /** Открыт ли полноэкранный экран города (а не просто подсветка округи на карте). */
    private boolean cityScreenOpen() {
        return openCity != World.NONE && cityScreen.available();
    }

    /**
     * Ставит камеру под экран города, когда он открывается, и возвращает на место, когда закрывается:
     * город должен оказаться посередине окна в рамке, в натуральном масштабе.
     */
    private void frameCity() {
        int wanted = cityScreenOpen() || procCityOpen() ? openCity : World.NONE;
        cityScreen.layout(uiW(), uiH());
        if (wanted == World.NONE) {
            cityScreen.closeChooser();
        }
        if (wanted == framedCity) {
            if (procCityOpen()) {
                // Камеру могли сдвинуть, окно или масштаб интерфейса — измениться: город держим ровно посередине.
                centerProcCity(wanted);
            }
            return;
        }
        if (framedCity == World.NONE) {
            savedCameraX = camera.position.x;
            savedCameraY = camera.position.y;
            savedZoom = camera.zoom;
        }
        if (wanted == World.NONE) {
            camera.position.set(savedCameraX, savedCameraY, 0);
            camera.zoom = savedZoom;
        } else {
            int tile = world.cityTile(wanted);
            if (procCityOpen()) {
                centerProcCity(wanted);
                framedCity = wanted;
                return;
            }
            camera.zoom = 1;
            camera.position.set(
                    iso.worldX(grid.x(tile), grid.y(tile)) - (cityScreen.windowCenterX() - uiW() / 2f),
                    iso.worldY(grid.x(tile), grid.y(tile)) - (cityScreen.windowCenterY() - uiH() / 2f),
                    0);
        }
        framedCity = wanted;
    }

    /**
     * Две панели города по краям (поля и ширины — {@code ProcCityScreen}): город ставится ровно на середину
     * просвета между ними по горизонтали и посередине окна по вертикали, округа вписана зумом.
     */
    private void centerProcCity(int city) {
        int tile = world.cityTile(city);
        float scale = uiScale();
        float freeLeft = ProcCityScreen.LEFT_WIDTH + ProcCityScreen.MARGIN;
        float freeRight = uiW() - ProcCityScreen.RIGHT_WIDTH - ProcCityScreen.MARGIN;
        camera.zoom = Math.max(0.5f, Math.min(2f, 560f / Math.max(1f, (freeRight - freeLeft) * scale)));
        float centerX = (freeLeft + freeRight) / 2f;
        camera.position.set(
                iso.worldX(grid.x(tile), grid.y(tile)) - (centerX * scale - Gdx.graphics.getWidth() / 2f) * camera.zoom,
                iso.worldY(grid.x(tile), grid.y(tile)), 0);
    }

    /** Берёт новый снимок мира после того, как правила его изменили. */
    private void refresh() {
        if (!world.unitExists(selectedUnit)) {
            selectedUnit = World.NONE;
        }
        path = new int[0];
        hovered = null;
        if (animator.busy()) {
            // Случившееся ещё показывают сцены: на карте оно появится, когда они доиграют.
            snapshotStale = true;
            return;
        }
        takeSnapshot();
    }

    /**
     * Покров клеток, каким его нарисовали надстройки рельефа. Надстройки собираются один раз на карту, а рабочие
     * вырубают лес и расчищают болота: тогда их приходится собрать заново (соседний лес тоже рисуется иначе).
     */
    private TerrainDef[] shownCover = new TerrainDef[0];

    private void rebuildOverlaysIfCoverChanged() {
        boolean changed = shownCover.length != grid.tileCount();
        for (int tile = 0; !changed && tile < shownCover.length; tile++) {
            changed = shownCover[tile] != map.coverAt(tile);
        }
        if (!changed) {
            return;
        }
        boolean first = shownCover.length != grid.tileCount();
        shownCover = new TerrainDef[grid.tileCount()];
        for (int tile = 0; tile < shownCover.length; tile++) {
            shownCover[tile] = map.coverAt(tile);
        }
        if (!first && civ3Overlays.isPresent()) {
            civ3Overlays.get().dispose();
            civ3Overlays = Optional.of(new Civ3OverlayRenderer(civ3.get(), iso, map));
        }
    }

    private void takeSnapshot() {
        snapshotStale = false;
        map = MapSnapshot.of(world);
        rebuildOverlaysIfCoverChanged();
        unitSprites.setEras(map);
        int viewer = viewer();
        units.setViewer(viewer);
        improvements.update(map, viewer);
        fog.update(map, viewer);
        cities.update(map, viewer);
        if (procTerrain != null) {
            procTerrain.update(map, viewer);
        }
        civ3Hud.setMap(map, PLAYER_COLORS, mapWidthPixels(), mapHeightPixels(), viewer);
    }

    /**
     * Чьими глазами рисуется карта: активного игрока, если туман войны есть в партии и показан на экране;
     * иначе {@link MapSnapshot#NONE} — видно всё. В автоигре ({@code s4x.ai=all}) зрителя нет.
     */
    private int viewer() {
        return fogShown && map.fog() && !"all".equals(System.getProperty("s4x.ai")) ? activePlayer : MapSnapshot.NONE;
    }

    /**
     * Туман войны простыми ромбами: неразведанная клетка чёрная, разведанная вне обзора — затемнена.
     * Так он рисуется без листа тумана оригинала; с листом ({@link Civ3FogRenderer}) здесь остаётся только
     * сплошная чернота вдали от разведанного — она закрывает швы между ромбами листа при дробном масштабе.
     * Вызывать между {@code shapes.begin(Filled)} и {@code end()} при включённом смешивании.
     */
    private void drawFog(float dx, float dy) {
        int viewer = viewer();
        if (viewer == MapSnapshot.NONE) {
            return;
        }
        float hw = iso.halfW();
        float hh = iso.halfH();
        float halfViewW = camera.viewportWidth * camera.zoom / 2 + hw;
        float halfViewH = camera.viewportHeight * camera.zoom / 2 + hh;
        CornerTopology corners = grid instanceof CornerTopology topology ? topology : null;
        boolean sheet = civ3Terrain.isPresent() && fog.available(map);
        int[] near = grid.neighborTable();
        int directions = grid.directions();
        for (int tile = 0; tile < grid.tileCount(); tile++) {
            if (map.visible(viewer, tile)) {
                continue;
            }
            boolean deep = !map.explored(viewer, tile);
            for (int d = 0; deep && d < directions; d++) {
                int other = near[tile * directions + d];
                deep = other == GridTopology.NO_TILE || !map.explored(viewer, other);
            }
            if (sheet && !deep) {
                continue;
            }
            float cx = iso.worldX(grid.x(tile), grid.y(tile)) + dx;
            float cy = iso.worldY(grid.x(tile), grid.y(tile)) + dy;
            if (Math.abs(cx - camera.position.x) > halfViewW || Math.abs(cy - camera.position.y) > halfViewH) {
                continue;
            }
            // Чёрные ромбы чуть шире клетки, чтобы между ними не светились швы; затемнение — ровно по клетке,
            // иначе внахлёст оно ложится полосами.
            boolean explored = map.explored(viewer, tile);
            float grow = explored ? 0 : camera.zoom;
            shapes.setColor(0, 0, 0, explored ? FOG_SHADE : 1);
            shapes.triangle(cx - hw - grow, cy, cx, cy + hh + grow, cx + hw + grow, cy);
            shapes.triangle(cx - hw - grow, cy, cx, cy - hh - grow, cx + hw + grow, cy);
            // У края карты рельеф торчит за крайние клетки зубцами до ровной линии края: закрыть и их.
            for (int side = 0; corners != null && side < CornerTopology.SIDES; side++) {
                if (corners.sideNeighbor(tile, side) == GridTopology.NO_TILE) {
                    int next = (side + 1) % CornerTopology.SIDES;
                    shapes.triangle(cx + FOG_CORNER_X[side] * hw, cy + FOG_CORNER_Y[side] * hh,
                            cx + FOG_CORNER_X[next] * hw, cy + FOG_CORNER_Y[next] * hh,
                            cx + (FOG_CORNER_X[side] + FOG_CORNER_X[next]) * hw,
                            cy + (FOG_CORNER_Y[side] + FOG_CORNER_Y[next]) * hh);
                }
            }
        }
    }

    /**
     * Сообщить игроку о случившемся — уведомлением, окном, строкой — после того, как он это увидел: когда
     * доиграны все сцены. Сцен нет — сразу.
     */
    private void whenShown(Runnable report) {
        if (animator.busy()) {
            afterScenes.add(report);
        } else {
            report.run();
        }
    }

    /** Сцены доиграны: карта показывает новый мир, отложенные уведомления и окна выходят по порядку. */
    private void scenesDone() {
        if (snapshotStale) {
            takeSnapshot();
        }
        while (!afterScenes.isEmpty() && !animator.busy()) {
            afterScenes.poll().run();
        }
    }

    /** Доигрывает все сцены разом, без звука. */
    private void settle() {
        animator.skip();
        scenesDone();
    }

    /** Видна ли клетка сейчас в окне: по этому решается, играть ли сцену, которая игрока не задевает. */
    private boolean onScreen(int tile) {
        if (cityScreenOpen() || advisors.kind() != AdvisorScreen.NONE) {
            return false;
        }
        float dx = iso.worldX(grid.x(tile), grid.y(tile)) - camera.position.x;
        float dy = iso.worldY(grid.x(tile), grid.y(tile)) - camera.position.y;
        if (grid.wrapsX()) {
            dx -= Math.round(dx / mapWidthPixels()) * mapWidthPixels();
        }
        if (grid.wrapsY()) {
            dy -= Math.round(dy / mapHeightPixels()) * mapHeightPixels();
        }
        return Math.abs(dx) < camera.viewportWidth * camera.zoom / 2 + iso.halfW()
                && Math.abs(dy) < camera.viewportHeight * camera.zoom / 2 + iso.halfH();
    }

    private TilePos centerTile() {
        String requested = System.getProperty("s4x.center");
        if (requested != null) {
            String[] xy = requested.split(",");
            return new TilePos(Integer.parseInt(xy[0].trim()), Integer.parseInt(xy[1].trim()));
        }
        return grid.posAt(grid.tileCount() / 2 + grid.width() / 4);
    }

    private void lookAt(TilePos tile) {
        camera.position.set(iso.worldX(tile.x(), tile.y()), iso.worldY(tile.x(), tile.y()), 0);
    }

    /** Ставит камеру так, чтобы карта целиком поместилась в окно. */
    private void fitCamera() {
        float mapWidth = grid.width() * iso.halfW();
        float mapHeight = grid.height() * iso.halfH();
        camera.position.set(mapWidth / 2, -mapHeight / 2, 0);
        camera.zoom = Math.min(MAX_ZOOM, 1.05f * Math.max(
                mapWidth / camera.viewportWidth, mapHeight / camera.viewportHeight));
    }

    /** Запас чёткости шрифтов под масштаб интерфейса: см. {@link GeneratorPanel#GeneratorPanel(int)}. */
    private static final int UI_OVERSAMPLE = 3;
    private static final float[] UI_SCALES = {1f, 1.25f, 1.5f, 1.75f, 2f, 2.5f, 3f};
    private float uiScale = 1f;

    /** Масштаб интерфейса: только у собственной графики, у листов Civ3 рисунок свой и не растягивается. */
    private float uiScale() {
        // Не крупнее, чем нужно, чтобы полоса кнопок сверху (≈980 точек) влезла в окно.
        if (proc == null) {
            return 1f;
        }
        float fit = Gdx.graphics.getWidth() / 1000f;
        if (procCityOpen()) {
            // Две панели города (≈780 точек) и просвет карты между ними (≈320) должны помещаться.
            fit = Math.min(Gdx.graphics.getWidth() / 1100f, Gdx.graphics.getHeight() / 520f);
        }
        return Math.max(1f, Math.min(uiScale, fit));
    }

    /** Размеры окна и положение мыши в «точках интерфейса»: физические пикселы, делённые на масштаб. */
    private int uiW() {
        return Math.round(Gdx.graphics.getWidth() / uiScale());
    }

    private int uiH() {
        return Math.round(Gdx.graphics.getHeight() / uiScale());
    }

    private int uiMX() {
        return Math.round(Gdx.input.getX() / uiScale());
    }

    private int uiMY() {
        return Math.round(Gdx.input.getY() / uiScale());
    }

    private void stepUiScale(int direction) {
        int best = 0;
        for (int i = 0; i < UI_SCALES.length; i++) {
            if (Math.abs(UI_SCALES[i] - uiScale) < Math.abs(UI_SCALES[best] - uiScale)) {
                best = i;
            }
        }
        setUiScale(UI_SCALES[Math.max(0, Math.min(UI_SCALES.length - 1, best + direction))]);
    }

    private void setUiScale(float scale) {
        uiScale = scale;
        com.badlogic.gdx.Preferences prefs = Gdx.app.getPreferences("strategy4x-ui");
        prefs.putFloat("uiscale", scale);
        prefs.flush();
        panel.showNote("Interface size: " + Math.round(scale * 100) + "%  (Ctrl +/-, Ctrl 0 resets)");
    }

    private void zoomBy(float factor) {
        camera.zoom = Math.max(MIN_ZOOM, Math.min(MAX_ZOOM, camera.zoom * factor));
    }

    @Override
    public void resize(int width, int height) {
        camera.viewportWidth = width;
        camera.viewportHeight = height;
    }

    @Override
    public void render() {
        cityLabels.setUiScale(uiScale());
        tileNotes.setUiScale(uiScale());
        handleInput(Gdx.graphics.getDeltaTime());
        // Для проверки по кадру без мыши: s4x.buttonstate=hover:3 или pressed:3 — команда панели Civ3
        // под курсором или нажата; hover:close и pressed:close — крестик экрана города.
        String forced = System.getProperty("s4x.buttonstate");
        if (forced != null) {
            boolean pressed = forced.startsWith("pressed:");
            String what = forced.substring(forced.indexOf(':') + 1);
            if (what.equals("close")) {
                closeHovered = true;
                closePressed = pressed;
            } else {
                hoveredCommand = Integer.parseInt(what);
                pressedCommand = pressed ? hoveredCommand : Civ3Hud.NO_COMMAND;
                hoveredButton = Hud.BUTTON_CITY;
                pressedButton = pressed ? Hud.BUTTON_CITY : Hud.NO_BUTTON;
            }
        }
        frameCity();
        boolean fullCity = cityScreenOpen();
        wrapCamera();
        camera.update();
        float[] shiftsX = mapShifts(grid.wrapsX(), mapWidthPixels(), camera.position.x, camera.viewportWidth);
        float[] shiftsY = mapShifts(grid.wrapsY(), mapHeightPixels(), camera.position.y, camera.viewportHeight);

        Gdx.gl.glClearColor(BACKGROUND.r, BACKGROUND.g, BACKGROUND.b, 1);
        Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT);

        if (civ3Terrain.isPresent()) {
            batch.setProjectionMatrix(camera.combined);
            batch.begin();
            for (float dy : shiftsY) {
                for (float dx : shiftsX) {
                    civ3Terrain.get().draw(batch, camera, dx, dy);
                }
            }
            // Реки — поверх базового рельефа, но под лесом и горами.
            for (float dy : shiftsY) {
                for (float dx : shiftsX) {
                    float shiftX = dx;
                    float shiftY = dy;
                    civ3Rivers.ifPresent(rivers -> rivers.draw(batch, camera, shiftX, shiftY));
                }
            }
            // Надстройки выше клетки и перекрывают соседей: повторы карты тоже идут сзади вперёд.
            for (float dy : shiftsY) {
                for (float dx : shiftsX) {
                    float shiftX = dx;
                    float shiftY = dy;
                    civ3Overlays.ifPresent(overlays -> overlays.draw(batch, camera, shiftX, shiftY));
                }
            }
            // Улучшения клеток: орошение, дороги, шахты.
            for (float dy : shiftsY) {
                for (float dx : shiftsX) {
                    improvements.draw(batch, camera, dx, dy);
                }
            }
            for (float dy : shiftsY) {
                for (float dx : shiftsX) {
                    float shiftX = dx;
                    float shiftY = dy;
                    civ3Resources.ifPresent(resources -> resources.draw(batch, camera, shiftX, shiftY));
                }
            }
            for (float dy : shiftsY) {
                for (float dx : shiftsX) {
                    cities.drawBorders(batch, dx, dy);
                }
            }
            for (float dy : shiftsY) {
                for (float dx : shiftsX) {
                    cities.drawCities(batch, dx, dy);
                    cities.drawBadges(batch, dx, dy);
                    cities.drawEffects(batch, dx, dy, time);
                }
            }
            if (gridShown) {
                // Сетка — под туманом: на клетках в тумане она темнеет вместе с ними.
                batch.end();
                drawGrid(shiftsX, shiftsY);
                batch.begin();
            }
            // Туман затемняет рельеф и города; юниты и таблички рисуются поверх него.
            for (float dy : shiftsY) {
                for (float dx : shiftsX) {
                    fog.draw(batch, camera, dx, dy);
                }
            }
            batch.end();
        } else {
            for (float dy : shiftsY) {
                for (float dx : shiftsX) {
                    if (procTerrain == null) {
                        drawPlaceholderTerrain(dx, dy);
                        continue;
                    }
                    batch.setProjectionMatrix(camera.combined);
                    batch.begin();
                    procTerrain.drawGround(batch, camera, dx, dy);
                    batch.end();
                    shapes.setProjectionMatrix(camera.combined);
                    shapes.begin(ShapeRenderer.ShapeType.Filled);
                    procTerrain.drawRoads(shapes, camera, dx, dy);
                    shapes.end();
                    batch.begin();
                    procTerrain.drawObjects(batch, camera, dx, dy);
                    cities.drawCities(batch, dx, dy);
                    batch.end();
                }
            }
            if (gridShown) {
                drawGrid(shiftsX, shiftsY);
            }
        }

        Gdx.gl.glEnable(GL20.GL_BLEND);
        Gdx.gl.glBlendFunc(GL20.GL_SRC_ALPHA, GL20.GL_ONE_MINUS_SRC_ALPHA);
        shapes.setProjectionMatrix(camera.combined);
        shapes.begin(ShapeRenderer.ShapeType.Filled);
        for (float dy : shiftsY) {
            for (float dx : shiftsX) {
                drawFog(dx, dy);
            }
        }
        // Край карты без заворота — ровная линия по углам крайних клеток, как в Civ3:
        // всё, что торчит за неё зубцами, закрашивается фоном.
        shapes.setColor(BACKGROUND);
        float far = 1e6f;
        if (!grid.wrapsY()) {
            shapes.rect(-far, iso.worldY(0, 0) + iso.halfH(), 2 * far, far);
            shapes.rect(-far, iso.worldY(0, grid.height() - 1) - iso.halfH() - far, 2 * far, far);
        }
        if (!grid.wrapsX()) {
            shapes.rect(iso.worldX(0, 0) - iso.halfW() - far, -far, far, 2 * far);
            shapes.rect(iso.worldX(grid.width() - 1, 0) + iso.halfW(), -far, far, 2 * far);
        }
        // Стартовые позиции игроков: белый ромб с цветной серединой.
        for (float dy : shiftsY) {
            for (float dx : shiftsX) {
                for (int player = 0; player < map.startCount(); player++) {
                    if (map.cityAt(map.startTile(player)) != MapSnapshot.NONE
                            || map.firstUnitAt(map.startTile(player)) != MapSnapshot.NONE
                            || !map.explored(viewer(), map.startTile(player))) {
                        continue; // на старте уже стоит город или кто-то из юнитов
                    }
                    TilePos start = grid.posAt(map.startTile(player));
                    shapes.setColor(Color.WHITE);
                    fillDiamond(start, 0.62f, dx, dy);
                    shapes.setColor(PLAYER_COLORS[player % PLAYER_COLORS.length]);
                    fillDiamond(start, 0.44f, dx, dy);
                }
            }
        }
        float blink = (float) (Math.sin(time * 6) + 1) / 2;
        for (float dy : shiftsY) {
            for (float dx : shiftsX) {
                if (openCity != World.NONE) {
                    cityView.drawShade(shapes, map, openCity, dx, dy);
                }
                if (!fullCity) {
                    units.drawBases(shapes, camera, map, PLAYER_COLORS, selectedUnit, blink, dx, dy, animator);
                    animator.drawBars(shapes, dx, dy);
                }
            }
        }
        shapes.end();

        if (!cities.hasBorderSprites()) {
            shapes.begin(ShapeRenderer.ShapeType.Line);
            Gdx.gl.glLineWidth(2);
            for (float dy : shiftsY) {
                for (float dx : shiftsX) {
                    cities.drawBorderLines(shapes, dx, dy);
                }
            }
            shapes.end();
            Gdx.gl.glLineWidth(1);
        }

        // Таблички городов: сначала плашки, поверх них текст.
        shapes.begin(ShapeRenderer.ShapeType.Filled);
        for (float dy : shiftsY) {
            for (float dx : shiftsX) {
                if (!fullCity) {
                    cityLabels.drawBoxes(shapes, camera, iso, map, PLAYER_COLORS, viewer(), dx, dy);
                    tileNotes.drawBoxes(shapes, camera, iso, grid, dx, dy);
                }
            }
        }
        shapes.end();
        batch.setProjectionMatrix(camera.combined);
        batch.begin();
        for (float dy : shiftsY) {
            for (float dx : shiftsX) {
                if (!fullCity) {
                    if (mode == Hud.Mode.PLAY && map.unitExists(selectedUnit) && !animator.hides(selectedUnit)) {
                        // Курсор оригинала под выбранным юнитом: овал с бегущими по кругу стрелками.
                        int tile = map.unitTile(selectedUnit);
                        pathOverlay.drawCursor(batch, iso.worldX(grid.x(tile), grid.y(tile)) + dx,
                                iso.worldY(grid.x(tile), grid.y(tile)) + dy, time);
                    }
                    units.drawIcons(batch, panel.font(), camera, map, PLAYER_COLORS, selectedUnit, time, dx, dy,
                            animator);
                    animator.draw(batch, dx, dy);
                    cityLabels.drawText(batch, camera, iso, map, viewer(), dx, dy);
                    tileNotes.drawText(batch, camera, iso, grid, dx, dy);
                }
                if (openCity != World.NONE) {
                    cityView.drawYields(batch, panel.font(), map, openCity, dx, dy);
                }
            }
        }
        batch.end();

        boolean pointing = (targeting == TARGET_BOMBARD || targeting == TARGET_REBASE) && mode == Hud.Mode.PLAY
                && world.unitExists(selectedUnit) && openCity == World.NONE;
        boolean aiming = pointing && targeting == TARGET_BOMBARD;
        int aimed = pointing && hovered != null ? grid.indexOf(hovered) : World.NONE;
        // Как в оригинале: над годной клеткой — бомба (удар) или прицел (перелёт), над негодной — знак запрета.
        boolean valid = aimed != World.NONE && (aiming ? canStrike(selectedUnit, aimed)
                : AirRules.canRebase(world, selectedUnit, aimed) == AirRules.Rebase.OK);
        int pointer = advisors.kind() != AdvisorScreen.NONE ? (advisors.pediaHover() ? StrikeOverlay.PEDIA
                : StrikeOverlay.ARROW) : !pointing ? StrikeOverlay.ARROW : !valid ? StrikeOverlay.FORBIDDEN
                : aiming ? StrikeOverlay.BOMB : StrikeOverlay.CROSSHAIR;
        strikeOverlay.point(pointer);
        if (pointing && !aiming && strikeOverlay.available() && (valid || forcedHover != null && aimed != World.NONE)) {
            // Перелёт: сетки нет, рамка — только на годной базе под курсором.
            batch.begin();
            for (float dy : shiftsY) {
                for (float dx : shiftsX) {
                    float x = iso.worldX(grid.x(aimed), grid.y(aimed)) + dx;
                    float y = iso.worldY(grid.x(aimed), grid.y(aimed)) + dy;
                    if (valid) {
                        strikeOverlay.drawHover(batch, x, y);
                    }
                    if (forcedHover != null) {
                        strikeOverlay.drawPointer(batch, x, y, pointer);
                    }
                }
            }
            batch.end();
        }
        if (aiming && strikeOverlay.available()) {
            // Игрок указывает цель обстрела: клетки в дальности — в красных ромбах, под курсором — толстый ромб.
            int from = world.unitTile(selectedUnit);
            int reach = bombReach(selectedUnit);
            int[] area = new int[(2 * reach + 1) * (2 * reach + 1)];
            int count = grid.area(from, reach, area);
            shapes.setProjectionMatrix(camera.combined);
            Gdx.gl.glLineWidth(1);
            shapes.begin(ShapeRenderer.ShapeType.Line);
            for (float dy : shiftsY) {
                for (float dx : shiftsX) {
                    for (int i = 0; i < count; i++) {
                        if (area[i] != from) {
                            strikeOverlay.drawReach(shapes, iso.worldX(grid.x(area[i]), grid.y(area[i])) + dx,
                                    iso.worldY(grid.x(area[i]), grid.y(area[i])) + dy);
                        }
                    }
                }
            }
            shapes.end();
            batch.begin();
            for (float dy : shiftsY) {
                for (float dx : shiftsX) {
                    if (aimed != World.NONE && aimed != from) {
                        float x = iso.worldX(grid.x(aimed), grid.y(aimed)) + dx;
                        float y = iso.worldY(grid.x(aimed), grid.y(aimed)) + dy;
                        // Рамка под курсором — только на клетке с целью, как в оригинале.
                        if (valid) {
                            strikeOverlay.drawHover(batch, x, y);
                        }
                        if (forcedHover != null) {
                            strikeOverlay.drawPointer(batch, x, y, pointer);
                        }
                    }
                }
            }
            batch.end();
        }

        if (targeting != TARGET_NONE && path.length > 1 && map.unitExists(selectedUnit)) {
            // Игрок указывает цель приказа: тонкая красная линия пути и овал с числом ходов на цели.
            int turns = UnitRules.turnsToReach(world, selectedUnit, path);
            float[] ends = new float[shiftsX.length * shiftsY.length * 2];
            int count = 0;
            shapes.begin(ShapeRenderer.ShapeType.Line);
            for (float dy : shiftsY) {
                for (float dx : shiftsX) {
                    float[] end = new float[2];
                    pathOverlay.drawLine(shapes, grid, path, dx, dy, mapWidthPixels(), mapHeightPixels(), end);
                    ends[count++] = end[0];
                    ends[count++] = end[1];
                }
            }
            shapes.end();
            batch.begin();
            for (int i = 0; i < count; i += 2) {
                pathOverlay.drawTurns(batch, panel.font(), ends[i], ends[i + 1], turns, time);
            }
            batch.end();
        }

        if (openCity != World.NONE) {
            shapes.begin(ShapeRenderer.ShapeType.Line);
            for (float dy : shiftsY) {
                for (float dx : shiftsX) {
                    cityView.drawFrames(shapes, map, openCity, dx, dy);
                }
            }
            shapes.end();
        }

        int foundingAt = foundingSquareTile();
        if (foundingAt != World.NONE) {
            // Поселенец: квадрат будущих границ города в цвет игрока — вокруг него, а при «Go to» — вокруг цели.
            float side = 2 * world.rules().borderRadius() + 1;
            shapes.begin(ShapeRenderer.ShapeType.Line);
            Gdx.gl.glLineWidth(2);
            shapes.setColor(PLAYER_COLORS[activePlayer % PLAYER_COLORS.length]);
            for (float dy : shiftsY) {
                for (float dx : shiftsX) {
                    outlineDiamond(grid.posAt(foundingAt), side, dx, dy);
                }
            }
            shapes.end();
            Gdx.gl.glLineWidth(1);
        }

        // Пока игрок указывает цель удара или базу, клетку под курсором отмечает рамка оригинала, а не эта.
        if (hovered != null && !pointing) {
            shapes.begin(ShapeRenderer.ShapeType.Line);
            // В режиме основания города: зелёная рамка — здесь можно, красная — нельзя.
            int hoveredTile = grid.indexOf(hovered);
            shapes.setColor(mode != Hud.Mode.CITY || world.playerCount() == 0 ? Color.WHITE
                    : CityRules.canFound(world, activePlayer, hoveredTile) == CityRules.FoundCity.OK
                    ? Color.GREEN : Color.RED);
            for (float dy : shiftsY) {
                for (float dx : shiftsX) {
                    outlineDiamond(hovered, dx, dy);
                }
            }
            shapes.end();
        }

        if (!fullCity && advisors.kind() == AdvisorScreen.NONE) {
            shapes.setProjectionMatrix(camera.combined);
            for (float dy : shiftsY) {
                for (float dx : shiftsX) {
                    debug.drawOrders(shapes, map, iso, PLAYER_COLORS, dx, dy, mapWidthPixels(), mapHeightPixels());
                }
            }
        }
        if (advisors.kind() != AdvisorScreen.NONE) {
            // Экран советника закрывает всё.
            advisors.draw(shapes, batch, uiW(), uiH(), map, activePlayer,
                    PLAYER_COLORS, units, civ3Hud.minimap(), forcedMouse == null ? uiMX() : forcedMouse[0],
                    forcedMouse == null ? uiMY() : forcedMouse[1]);
            finishFrame();
            return;
        }
        if (fullCity) {
            // Экран города закрывает всё, кроме окна с картой округи; панель и кнопки под ним не нужны.
            cityScreen.draw(shapes, batch, uiW(), uiH(), map, openCity, units,
                    PLAYER_COLORS[map.cityOwner(openCity) % PLAYER_COLORS.length],
                    closeHovered && closePressed ? 2 : closeHovered ? 1 : 0, productionHovered, chooserHovered,
                    actionHovered);
            finishFrame();
            return;
        }
        boolean cityOverlay = procCityOpen();
        if (cityOverlay) {
            // Над картой между панелями города — только сообщения игры; полосу кнопок и сведения прячем.
            // Проекцию экрана выставлял Hud.draw; без него — сами: окна поверх рисуют в точках интерфейса.
            shapes.getProjectionMatrix().setToOrtho2D(0, 0, uiW(), uiH());
            batch.getProjectionMatrix().setToOrtho2D(0, 0, uiW(), uiH());
            panel.drawStatus(batch, uiW(), uiH(), ProcCityScreen.LEFT_WIDTH + 24, 24);
        } else if (panelVisible) {
            panel.draw(shapes, batch, uiW(), uiH());
        } else {
            // Сообщения игры живут в панели; без неё — строкой под кнопками меню.
            panel.drawStatus(batch, uiW(), uiH(), menuLeft(), 58);
        }
        String placing = world.unitTypes().isEmpty() ? "—" : world.unitTypes().get(unitTypeToPlace).id();
        boolean civ3Panels = civ3Hud.available();
        String tile = hovered == null ? null : tileInfo(grid.indexOf(hovered));
        boolean turnReady = mode == Hud.Mode.PLAY && world.playerCount() > 0
                && UnitRules.nextUnitToMove(world, activePlayer, World.NONE) == World.NONE;
        hud.setTurnReady(turnReady, (float) (Math.sin(time * 6) + 1) / 2);
        if (!cityOverlay) {
            hud.draw(shapes, batch, uiW(), uiH(), mode, placing,
                    world.playerCount() == 0 ? "-" : map.playerName(activePlayer), researchLabel(),
                    PLAYER_COLORS[activePlayer % PLAYER_COLORS.length], world.turn(),
                    civ3Panels ? null : tile, civ3Panels ? new String[0] : details(), hoveredButton, pressedButton,
                    menuHovered);
            civ3Hud.drawMenuButtons(batch, uiW(), uiH(), menuLeft(),
                    menuButtonHovered, Gdx.input.isButtonPressed(Input.Buttons.LEFT));
        }
        contextMenu.draw(shapes, batch, uiW(), uiH(), contextHovered);
        if (civ3Panels) {
            boolean unit = mode == Hud.Mode.PLAY && world.unitExists(selectedUnit);
            civ3Hud.draw(shapes, batch, uiW(), uiH(), camera,
                    infoLines(tile), hoveredCommand, commandTurns(hoveredCommand), pressedCommand, unit, abilities(),
                    world.playerCount() > 0 && UnitRules.nextUnitToMove(world, activePlayer, World.NONE) == World.NONE,
                    (float) (Math.sin(time * 6) + 1) / 2, consoleButtons(),
                    pickingCiv && popups.isOpen() ? Civ3Hud.COMMAND_DIPLOMACY
                            : espionage.isOpen() ? Civ3Hud.COMMAND_ESPIONAGE : Civ3Hud.NO_COMMAND);
        }
        if (commandBar != null && !civ3Panels && mode == Hud.Mode.PLAY && !cityScreenOpen() && !procCityOpen()
                && !(procAdvisors != null && procAdvisors.isOpen())) {
            commandBar.draw(shapes, batch, panel.smallFont(), abilities(), hoveredProcCommand, pressedProcCommand);
        }
        if (procMinimap != null && !civ3Panels && !cityScreenOpen() && !procCityOpen()
                && !(procAdvisors != null && procAdvisors.isOpen())) {
            procMinimap.draw(shapes, batch, civ3Hud.minimap(), camera, uiW(),
                    uiH(), mapWidthPixels(), mapHeightPixels());
        }
        if (procAdvisorButton != null && !civ3Panels && !cityScreenOpen() && !procCityOpen()
                && !procAdvisors.isOpen()) {
            procAdvisorButton.draw(shapes, batch, panel.smallFont(), uiW(), uiH(),
                    procAdvisorButtonHover, procAdvisorButtonDown && procAdvisorButtonHover);
        }
        if (procAdvisors != null && procAdvisors.isOpen()) {
            scaleProcFonts(PROC_SCREEN_FONT);
            procAdvisors.draw(shapes, batch, panel.font(), panel.smallFont(), map, activePlayer,
                    uiW(), uiH(), procAdvisors.hit(uiMX(),
                            uiMY(), uiW(), uiH(), map, activePlayer));
            scaleProcFonts(1f / PROC_SCREEN_FONT);
        }
        if (procCityOpen()) {
            scaleProcFonts(PROC_SCREEN_FONT);
            procCity.draw(shapes, batch, panel.font(), panel.smallFont(), map, openCity,
                    PLAYER_COLORS[map.cityOwner(openCity) % PLAYER_COLORS.length], uiW(),
                    uiH(), procCity.hit(uiMX(), uiMY(),
                            uiW(), uiH(), map, openCity));
            scaleProcFonts(1f / PROC_SCREEN_FONT);
        }
        if (tileInfo.isOpen()) {
            drawTileInfo();
        }
        if (procTileInfo != null && procTileInfo.isOpen()) {
            procTileInfo.draw(shapes, batch, panel.font(), panel.smallFont(), uiW(),
                    uiH());
        }
        if (procDiplomacy != null && procDiplomacy.isOpen()) {
            procDiplomacy.draw(shapes, batch, panel.font(), panel.smallFont(), map, PLAYER_COLORS,
                    uiW(), uiH(), uiMX(), uiMY());
        }
        if (diplomacy.isOpen()) {
            // Переговоры идут поверх карты и панелей, как в оригинале.
            diplomacy.draw(shapes, batch, uiW(), uiH(), map, PLAYER_COLORS,
                    uiMX(), uiMY());
        }
        if (espionage.isOpen()) {
            espionage.draw(batch, uiW(), uiH(), map, PLAYER_COLORS,
                    forcedMouse == null ? uiMX() : forcedMouse[0],
                    forcedMouse == null ? uiMY() : forcedMouse[1]);
        }
        stats.draw(shapes, batch, uiW(), uiH());

        finishFrame();
    }

    /**
     * Окно сведений о клетке ({@link TileInfoWindow}). Клетку рисуют те же листы, что и карту, отдельной камерой во
     * вставке окна: базовый рельеф и реки — до листа окна (они захватывают соседей, лист закрывает их вокруг ромба),
     * надстройка, улучшения и ресурс только этой клетки — после него, в пределах вставки.
     */
    /** Во сколько раз шрифт экрана города и советников крупнее обычного интерфейса. */
    private static final float PROC_SCREEN_FONT = 1.25f;

    private void scaleProcFonts(float factor) {
        panel.font().getData().setScale(panel.font().getData().scaleX * factor);
        panel.smallFont().getData().setScale(panel.smallFont().getData().scaleX * factor);
    }

    private void drawTileInfo() {
        int width = uiW();
        int height = uiH();
        int tile = tileInfo.tile();
        if (!tileInfo.placed()) {
            float[] at = tileOnScreen(tile, tileInfoNear[0], tileInfoNear[1]);
            tileInfo.place(at[0], at[1], width, height);
        }
        float[] inset = tileInfo.inset(height);
        float[] center = tileInfo.diamondCenter(height);
        int x = grid.x(tile);
        int y = grid.y(tile);
        tileInfoCamera.setToOrtho(false, inset[2], inset[3]);
        tileInfoCamera.position.set(iso.worldX(x, y) + inset[0] + inset[2] / 2 - center[0],
                iso.worldY(x, y) + inset[1] + inset[3] / 2 - center[1], 0);
        tileInfoCamera.update();
        int backWidth = Gdx.graphics.getBackBufferWidth();
        int backHeight = Gdx.graphics.getBackBufferHeight();
        float scaleX = backWidth / (float) width;
        float scaleY = backHeight / (float) height;
        Runnable viewport = () -> Gdx.gl.glViewport(Math.round(inset[0] * scaleX), Math.round(inset[1] * scaleY),
                Math.round(inset[2] * scaleX), Math.round(inset[3] * scaleY));
        if (civ3Terrain.isPresent()) {
            viewport.run();
            batch.setProjectionMatrix(tileInfoCamera.combined);
            batch.begin();
            civ3Terrain.get().draw(batch, tileInfoCamera, 0, 0);
            civ3Rivers.ifPresent(rivers -> rivers.draw(batch, tileInfoCamera, 0, 0));
            batch.end();
            Gdx.gl.glViewport(0, 0, backWidth, backHeight);
        }
        tileInfo.drawSheet(batch, width, height);
        if (civ3Terrain.isPresent()) {
            viewport.run();
            batch.setProjectionMatrix(tileInfoCamera.combined);
            batch.begin();
            civ3Overlays.ifPresent(overlays -> overlays.drawTile(batch, tile));
            improvements.drawTile(batch, x, y);
            civ3Resources.ifPresent(resources -> resources.drawTile(batch, iso.worldX(x, y), iso.worldY(x, y)));
            batch.end();
            Gdx.gl.glViewport(0, 0, backWidth, backHeight);
        }
        int mouseX = uiMX();
        int mouseY = uiMY();
        boolean hover = tileInfo.closeHit(mouseX, mouseY);
        tileInfo.drawText(batch, width, height, hover, hover && Gdx.input.isButtonPressed(Input.Buttons.LEFT));
    }

    /**
     * Середина клетки на экране: точки окна, Y сверху вниз. На замкнутой карте клетка видна в нескольких повторах —
     * берётся ближайший к точке {@code nearX, nearYDown}.
     */
    private float[] tileOnScreen(int tile, float nearX, float nearYDown) {
        camera.update();
        Vector3 near = camera.unproject(new Vector3(nearX, nearYDown, 0));
        float worldX = iso.worldX(grid.x(tile), grid.y(tile));
        float worldY = iso.worldY(grid.x(tile), grid.y(tile));
        if (grid.wrapsX()) {
            worldX += Math.round((near.x - worldX) / mapWidthPixels()) * mapWidthPixels();
        }
        if (grid.wrapsY()) {
            worldY += Math.round((near.y - worldY) / mapHeightPixels()) * mapHeightPixels();
        }
        Vector3 screen = camera.project(new Vector3(worldX, worldY, 0));
        return new float[] {screen.x, uiH() - screen.y};
    }

    /** Открывает сведения о клетке над ней самой; о неразведанной клетке сказать нечего. */
    private void openTileInfo(int tile, float nearX, float nearYDown) {
        if (!map.explored(viewer(), tile) || !tileInfo.available() && procTileInfo == null && popups.isOpen()) {
            return;
        }
        String name = map.terrainAt(tile).name();
        if (map.reliefAt(tile) != null && map.coverAt(tile) != null) {
            name = map.coverAt(tile).name() + " (" + map.reliefAt(tile).name() + ")";
        }
        java.util.List<String> left = new java.util.ArrayList<>();
        left.add(name);
        if (map.resourceAt(tile) != null) {
            left.add(map.resourceAt(tile).name());
        }
        String[] right = {"Food: " + map.tileFood(tile) + "   Gold: " + map.tileCommerce(tile),
                "Shields: " + map.tileShields(tile)};
        if (!tileInfo.available() && procTileInfo != null) {
            procTileInfo.open(map, viewer(), tile, grid.x(tile), grid.y(tile), nearX, nearYDown);
            contextMenu.close();
            targeting = TARGET_NONE;
            path = new int[0];
            return;
        }
        if (!tileInfo.available()) {
            // Без листа окна сведения идут обычным окном-сообщением.
            popups.show(Popup.text(String.join("\n", left) + "\n" + String.join("\n", right)
                    + (map.cityAt(tile) != World.NONE ? "\nCity: " + map.cityName(map.cityAt(tile)) : ""))
                    .title("Tile " + grid.x(tile) + "," + grid.y(tile)));
            contextMenu.close();
            return;
        }
        tileInfo.open(tile, left.toArray(new String[0]), right);
        tileInfoNear = new float[] {nearX, nearYDown};
        contextMenu.close();
        targeting = TARGET_NONE;
        path = new int[0];
    }

    /** Карточка «Tile Info» собственного рендера: любой щелчок, Esc или Enter закрывают её. */
    private void handleProcTileInfo() {
        boolean rightJust = Gdx.input.isButtonJustPressed(Input.Buttons.RIGHT);
        if (Gdx.input.isKeyJustPressed(Input.Keys.ESCAPE) || Gdx.input.isKeyJustPressed(Input.Keys.ENTER)
                || leftJustDown || rightJust) {
            procTileInfo.close();
            // Щелчок, закрывший карточку, ни карте, ни меню не достаётся.
            rightWasDown = false;
        }
    }

    /** Ввод при открытом окне сведений о клетке: крестик, Esc, Enter или щелчок мимо окна закрывают его. */
    private void handleTileInfo() {
        int x = uiMX();
        int y = uiMY();
        boolean rightJust = Gdx.input.isButtonJustPressed(Input.Buttons.RIGHT);
        boolean onClose = leftReleased && tileInfo.closeHit(x, y);
        if (Gdx.input.isKeyJustPressed(Input.Keys.ESCAPE) || Gdx.input.isKeyJustPressed(Input.Keys.ENTER) || onClose
                || (leftJustDown || rightJust) && !tileInfo.contains(x, y)) {
            if (onClose) {
                sounds.ui(SoundPlayer.CLICK);
            }
            tileInfo.close();
            // Щелчок, закрывший окно, ни карте, ни меню не достаётся.
            rightWasDown = false;
        }
    }

    private void handleInput(float dt) {
        time += dt;
        tileNotes.update(dt);
        if (Gdx.input.isKeyJustPressed(Input.Keys.F9)) {
            debug.toggle();
        }
        if (Gdx.input.isKeyJustPressed(Input.Keys.F7)) {
            fogShown = !fogShown;
            refresh();
        }
        if (procDiplomacy != null && !popups.isOpen() && mode == Hud.Mode.PLAY) {
            if (Gdx.input.isKeyJustPressed(Input.Keys.F11)) {
                pickCivilization();
            } else if (Gdx.input.isKeyJustPressed(Input.Keys.F12)) {
                openEspionage(World.NONE);
            }
        }
        animator.frame(dt);
        if (!animator.busy()) {
            scenesDone();
        }
        int battlefield = animator.takeFocus();
        if (battlefield >= 0) {
            // Бой начал не игрок: показать, где он идёт.
            lookAt(grid.posAt(battlefield));
        }
        showPendingNote();
        if (proposalPending && !animator.busy() && !popups.isOpen() && !diplomacy.isOpen()
                && !(procDiplomacy != null && procDiplomacy.isOpen()) && !espionage.isOpen()
                && !stats.isOpen() && !tileInfo.isOpen() && advisors.kind() == AdvisorScreen.NONE && !cityScreenOpen()) {
            proposalPending = false;
            aiProposal();
        }
        sounds.update(dt);
        if (fightResult != null && !animator.busy()) {
            if (fightWon) {
                panel.showNote(fightResult);
            } else {
                panel.showError(fightResult);
            }
            fightResult = null;
        }
        boolean leftDown = Gdx.input.isButtonPressed(Input.Buttons.LEFT);
        leftJustDown = leftDown && !leftWasDown;
        leftReleased = !leftDown && leftWasDown;
        leftWasDown = leftDown;
        if (pendingCityClick != World.NONE && time - pendingCityClickAt >= DOUBLE_CLICK_SECONDS) {
            // Второго щелчка не было: это был обычный щелчок по клетке с городом.
            int tile = pendingCityClick;
            pendingCityClick = World.NONE;
            singleClick(tile);
        }
        if (popups.isOpen()) {
            // Всплывающее окно забирает весь ввод, какой бы экран под ним ни был.
            popups.update(uiMX(), uiMY(), uiW(), uiH(),
                    leftJustDown, leftReleased);
            return;
        }
        if (animator.busy()) {
            // Пока идут сцены, мир на экране прежний, и приказов игрок не отдаёт: можно только двигать карту
            // и доиграть всё разом (Esc).
            if (Gdx.input.isKeyJustPressed(Input.Keys.ESCAPE)) {
                settle();
                return;
            }
            float pan = CAMERA_SPEED * dt * camera.zoom;
            if (Gdx.input.isKeyPressed(Input.Keys.LEFT)) camera.position.x -= pan;
            if (Gdx.input.isKeyPressed(Input.Keys.RIGHT)) camera.position.x += pan;
            if (Gdx.input.isKeyPressed(Input.Keys.UP)) camera.position.y += pan;
            if (Gdx.input.isKeyPressed(Input.Keys.DOWN)) camera.position.y -= pan;
            rightWasDown = Gdx.input.isButtonPressed(Input.Buttons.RIGHT);
            if (rightWasDown) {
                camera.position.x -= Gdx.input.getDeltaX() * camera.zoom;
                camera.position.y += Gdx.input.getDeltaY() * camera.zoom;
                // Отпущенная после сцен кнопка — конец протяжки, а не щелчок: меню клетки не откроется.
                rightDragged = RIGHT_CLICK_SLACK;
            }
            return;
        }
        if (procDiplomacy != null && procDiplomacy.isOpen()) {
            hovered = null;
            path = new int[0];
            if (Gdx.input.isKeyJustPressed(Input.Keys.ESCAPE)) {
                procDiplomacy.back();
            } else if (leftJustDown) {
                sounds.ui(SoundPlayer.CLICK);
                procDiplomacy.click(uiMX(), uiMY(), uiW(),
                        uiH());
            }
            return;
        }
        if (diplomacy.isOpen()) {
            handleDiplomacyInput();
            return;
        }
        if (espionage.isOpen()) {
            handleEspionageInput();
            return;
        }
        if (advisors.kind() != AdvisorScreen.NONE) {
            handleAdvisorInput();
            return;
        }
        if (stats.isOpen()) {
            handleStatsInput();
            return;
        }
        if (Gdx.input.isKeyJustPressed(Input.Keys.F8)) {
            showVictoryStatus();
            return;
        }
        if (Gdx.input.isKeyJustPressed(Input.Keys.F10)) {
            openNote();
            return;
        }
        if (Gdx.input.isKeyJustPressed(Input.Keys.S) && (Gdx.input.isKeyPressed(Input.Keys.CONTROL_LEFT)
                || Gdx.input.isKeyPressed(Input.Keys.CONTROL_RIGHT))) {
            saveTurn();
            return;
        }
        if (Gdx.input.isKeyJustPressed(Input.Keys.L) && (Gdx.input.isKeyPressed(Input.Keys.CONTROL_LEFT)
                || Gdx.input.isKeyPressed(Input.Keys.CONTROL_RIGHT))) {
            openLoadMenu();
            return;
        }
        for (int advisor = 0; advisor < 6; advisor++) {
            if (Gdx.input.isKeyJustPressed(Input.Keys.F1 + advisor)) {
                openAdvisor(advisor);
                return;
            }
        }
        if (cityScreenOpen()) {
            handleCityScreenInput();
            return;
        }
        if (procAdvisors != null && procAdvisors.isOpen()) {
            handleProcAdvisorInput();
            return;
        }
        if (procCityOpen()) {
            handleProcCityInput();
            return;
        }
        if (procTileInfo != null && procTileInfo.isOpen()) {
            handleProcTileInfo();
            return;
        }
        if (tileInfo.isOpen()) {
            handleTileInfo();
            return;
        }
        if (contextMenu.isOpen()) {
            handleContextMenu();
            return;
        }
        float speed = CAMERA_SPEED * dt * camera.zoom;
        if (Gdx.input.isKeyPressed(Input.Keys.LEFT)) camera.position.x -= speed;
        if (Gdx.input.isKeyPressed(Input.Keys.RIGHT)) camera.position.x += speed;
        if (Gdx.input.isKeyPressed(Input.Keys.UP)) camera.position.y += speed;
        if (Gdx.input.isKeyPressed(Input.Keys.DOWN)) camera.position.y -= speed;
        boolean ctrl = Gdx.input.isKeyPressed(Input.Keys.CONTROL_LEFT) || Gdx.input.isKeyPressed(Input.Keys.CONTROL_RIGHT);
        if (ctrl && proc != null) {
            // Ctrl+= / Ctrl+- / Ctrl+0 — размер интерфейса собственной графики.
            if (Gdx.input.isKeyJustPressed(Input.Keys.EQUALS) || Gdx.input.isKeyJustPressed(Input.Keys.PLUS)) {
                stepUiScale(1);
            } else if (Gdx.input.isKeyJustPressed(Input.Keys.MINUS)) {
                stepUiScale(-1);
            } else if (Gdx.input.isKeyJustPressed(Input.Keys.NUM_0)) {
                setUiScale(1f);
            }
        } else {
            if (Gdx.input.isKeyJustPressed(Input.Keys.EQUALS)) zoomBy(0.8f);
            if (Gdx.input.isKeyJustPressed(Input.Keys.MINUS)) zoomBy(1.25f);
        }
        if (generatorAvailable && Gdx.input.isKeyJustPressed(Input.Keys.TAB)) panelVisible = !panelVisible;
        boolean rightDown = Gdx.input.isButtonPressed(Input.Buttons.RIGHT);
        if (rightDown) {
            // Правая кнопка с движением таскает карту; без движения — меню клетки.
            rightDragged = rightWasDown ? rightDragged + Math.abs(Gdx.input.getDeltaX()) + Math.abs(Gdx.input.getDeltaY()) : 0;
            camera.position.x -= Gdx.input.getDeltaX() * camera.zoom;
            camera.position.y += Gdx.input.getDeltaY() * camera.zoom;
        } else if (rightWasDown && rightDragged < RIGHT_CLICK_SLACK && targeting != TARGET_NONE) {
            cancelTargeting();
        } else if (rightWasDown && rightDragged < RIGHT_CLICK_SLACK && hovered != null) {
            // Как в оригинале: правый щелчок по своим юнитам или городу открывает меню клетки,
            // по любой другой клетке — сведения о ней.
            int tile = grid.indexOf(hovered);
            if (mode == Hud.Mode.PLAY && openCity == World.NONE && !animator.busy()
                    && (hasOwnThings(tile) || contactable(tile) != World.NONE)) {
                openContextMenu(tile, uiMX(), uiMY());
            } else if (mode == Hud.Mode.PLAY && openCity == World.NONE && !animator.busy()) {
                openTileInfo(tile, uiMX(), uiMY());
            }
        }
        rightWasDown = rightDown;

        for (int key = Input.Keys.NUM_1; key <= Input.Keys.NUM_9; key++) {
            if (Gdx.input.isKeyJustPressed(key) && key - Input.Keys.NUM_1 < world.playerCount()) {
                setActivePlayer(key - Input.Keys.NUM_1);
            }
        }
        // Клавиши команд — как в оригинале; Ctrl меняет команду на её «дальнюю» разновидность.
        boolean shift = Gdx.input.isKeyPressed(Input.Keys.SHIFT_LEFT) || Gdx.input.isKeyPressed(Input.Keys.SHIFT_RIGHT);
        if (Gdx.input.isKeyJustPressed(Input.Keys.ENTER)) endTurn();
        if (Gdx.input.isKeyJustPressed(Input.Keys.SPACE)) {
            // Как в оригинале: когда ходить больше некому, пробел заканчивает ход.
            if (mode == Hud.Mode.PLAY && world.playerCount() > 0
                    && UnitRules.nextUnitToMove(world, activePlayer, World.NONE) == World.NONE) {
                endTurn();
            } else {
                runCommand(Civ3Hud.COMMAND_SKIP);
            }
        }
        if (Gdx.input.isKeyJustPressed(Input.Keys.W)
                || !generatorAvailable && Gdx.input.isKeyJustPressed(Input.Keys.TAB)) {
            runCommand(Civ3Hud.COMMAND_WAIT);
        }
        // B у поселенца основывает город, у рабочего на ресурсе вне границ — колонию, как в оригинале.
        if (Gdx.input.isKeyJustPressed(Input.Keys.B)) {
            if (world.unitExists(selectedUnit)
                    && dev.game4x.core.rules.BombardRules.shooter(world.unitDef(selectedUnit))) {
                // У стрелка B — обстрел, как в оригинале.
                runCommand(Civ3Hud.COMMAND_BOMBARD);
            } else if (world.unitExists(selectedUnit) && AirRules.bomber(world.unitDef(selectedUnit))) {
                // У самолёта B — бомбёжка.
                runCommand(Civ3Hud.COMMAND_BOMBING);
            } else if (world.unitExists(selectedUnit) && canWork(selectedUnit, Job.COLONY)) {
                runCommand(Civ3Hud.COMMAND_COLONY);
            } else {
                foundCityWithSelected();
            }
        }
        if (Gdx.input.isKeyJustPressed(Input.Keys.R)) {
            if (shift) {
                runCommand(ctrl ? Civ3Hud.COMMAND_RAILROAD_TO : Civ3Hud.COMMAND_RAILROAD);
            } else {
                runCommand(ctrl ? Civ3Hud.COMMAND_ROAD_TO : Civ3Hud.COMMAND_ROAD);
            }
        }
        if (ctrl && Gdx.input.isKeyJustPressed(Input.Keys.A)) runCommand(Civ3Hud.COMMAND_AIRFIELD);
        if (Gdx.input.isKeyJustPressed(Input.Keys.M)) runCommand(Civ3Hud.COMMAND_MINE);
        if (Gdx.input.isKeyJustPressed(Input.Keys.I)) runCommand(Civ3Hud.COMMAND_IRRIGATE);
        if (Gdx.input.isKeyJustPressed(Input.Keys.F)) runCommand(ctrl ? Civ3Hud.COMMAND_FORTRESS : Civ3Hud.COMMAND_FORTIFY);
        if (Gdx.input.isKeyJustPressed(Input.Keys.Y)) runCommand(Civ3Hud.COMMAND_SENTRY);
        // S у истребителя — дежурство («air superiority»), как в оригинале.
        if (Gdx.input.isKeyJustPressed(Input.Keys.S) && !ctrl && world.unitExists(selectedUnit)
                && AirRules.fighter(world.unitDef(selectedUnit))) {
            runCommand(Civ3Hud.COMMAND_INTERCEPT);
        }
        if (ctrl && Gdx.input.isKeyJustPressed(Input.Keys.G)) {
            gridShown = !gridShown;
        } else if (Gdx.input.isKeyJustPressed(Input.Keys.G)) {
            runCommand(Civ3Hud.COMMAND_GOTO);
        }
        if (Gdx.input.isKeyJustPressed(Input.Keys.P)) runCommand(Civ3Hud.COMMAND_PILLAGE);
        if (Gdx.input.isKeyJustPressed(Input.Keys.U) && !shift) runCommand(Civ3Hud.COMMAND_UPGRADE);
        // X и J — приказ идти всей стопке, с Ctrl — юнитам того же типа; влиться в город — Shift+J.
        if (Gdx.input.isKeyJustPressed(Input.Keys.J) && shift) {
            runCommand(Civ3Hud.COMMAND_JOIN_CITY);
        } else if (Gdx.input.isKeyJustPressed(Input.Keys.X) || Gdx.input.isKeyJustPressed(Input.Keys.J)) {
            runCommand(ctrl ? Civ3Hud.COMMAND_STACK_TYPE : Civ3Hud.COMMAND_STACK_ALL);
        }
        if (Gdx.input.isKeyJustPressed(Input.Keys.D)) runCommand(Civ3Hud.COMMAND_DISBAND);
        if (shift && Gdx.input.isKeyJustPressed(Input.Keys.C) && world.unitExists(selectedUnit)) {
            // Shift+C — снять покров, как в оригинале: на клетке он один, и снимает его одна из двух работ.
            runCommand(canWork(selectedUnit, Job.CLEAR_WETLANDS) ? Civ3Hud.COMMAND_CLEAR_WETLANDS
                    : Civ3Hud.COMMAND_CLEAR_FOREST);
        } else if (Gdx.input.isKeyJustPressed(Input.Keys.C) && world.unitExists(selectedUnit)) {
            lookAt(grid.posAt(world.unitTile(selectedUnit)));
        }
        for (int key = 0; key < NUMPAD_STEP.length; key++) {
            if (Gdx.input.isKeyJustPressed(Input.Keys.NUMPAD_1 + key)) {
                stepSelected(NUMPAD_STEP[key][0], NUMPAD_STEP[key][1]);
            }
        }
        if (Gdx.input.isKeyJustPressed(Input.Keys.COMMA)) changeScienceRate(-ResearchRules.RATE_STEP);
        if (Gdx.input.isKeyJustPressed(Input.Keys.PERIOD)) changeScienceRate(ResearchRules.RATE_STEP);
        if (Gdx.input.isKeyJustPressed(Input.Keys.LEFT_BRACKET)) cycleUnitType(-1);
        if (Gdx.input.isKeyJustPressed(Input.Keys.RIGHT_BRACKET)) cycleUnitType(1);
        if (Gdx.input.isKeyJustPressed(Input.Keys.ESCAPE)) {
            if (targeting != TARGET_NONE) {
                cancelTargeting();
            } else if (openCity != World.NONE) {
                openCity = World.NONE;
            } else if (selectedUnit != World.NONE) {
                selectedUnit = World.NONE;
                path = new int[0];
            } else {
                // Отменять больше нечего: меню игры.
                openGameMenu();
            }
        }

        int mouseX = uiMX();
        int mouseY = uiMY();
        boolean overPanel = panelVisible && panel.contains(mouseX, mouseY);
        int button = overPanel ? Hud.NO_BUTTON : hud.buttonAt(mouseX, mouseY, uiW());
        boolean clicked = Gdx.input.isButtonJustPressed(Input.Buttons.LEFT);
        if (overPanel && clicked) {
            switch (panel.click(mouseX, mouseY)) {
                case REGENERATE -> {
                    int tilesBefore = grid.tileCount();
                    regenerate();
                    if (grid.tileCount() != tilesBefore) {
                        fitCamera();
                    }
                }
                case FIT_CAMERA -> fitCamera();
                default -> {
                }
            }
        }
        menuButtonHovered = overPanel ? Civ3Hud.MENU_NONE : civ3Hud.menuButtonAt(mouseX, mouseY, menuLeft());
        if (menuButtonHovered != Civ3Hud.MENU_NONE && hud.menuButton() == Hud.NO_BUTTON) {
            hovered = null;
            path = new int[0];
            if (leftJustDown) {
                switch (menuButtonHovered) {
                    case Civ3Hud.MENU_MENU -> {
                        sounds.ui(SoundPlayer.CLICK);
                        if (generatorAvailable) {
                            panelVisible = !panelVisible;
                        } else {
                            panel.showNote("The game menu is not in the game yet");
                        }
                    }
                    case Civ3Hud.MENU_PEDIA -> panel.showNote("The Civilopedia is not in the game yet");
                    default -> openAdvisor(AdvisorScreen.DOMESTIC);
                }
            }
            return;
        }
        if (hud.menuButton() != Hud.NO_BUTTON) {
            // Пока открыт выпадающий список, щелчок либо выбирает строку, либо закрывает его.
            menuHovered = hud.menuItemAt(mouseX, mouseY, uiW(), uiH());
            hoveredButton = Hud.NO_BUTTON;
            hovered = null;
            path = new int[0];
            if (leftJustDown || Gdx.input.isKeyJustPressed(Input.Keys.ESCAPE)) {
                if (leftJustDown && menuHovered >= 0) {
                    chooseMenuItem(hud.menuButton(), menuHovered);
                }
                hud.closeMenu();
                menuHovered = -1;
                pressedButton = Hud.NO_BUTTON;
            }
            return;
        }
        hoveredButton = button;
        if (leftJustDown) {
            pressedButton = button;
        }
        if (leftReleased) {
            if (pressedButton != Hud.NO_BUTTON && pressedButton == button) {
                pressButton(button);
            }
            pressedButton = Hud.NO_BUTTON;
        }

        // Панели Civ3 внизу экрана: кнопки команд, конец хода, мини-карта.
        int width = uiW();
        int height = uiH();
        boolean civ3Panels = civ3Hud.available() && !overPanel && button == Hud.NO_BUTTON;
        boolean unitSelected = mode == Hud.Mode.PLAY && world.unitExists(selectedUnit);
        hoveredCommand = !civ3Panels ? Civ3Hud.NO_COMMAND : civ3Hud.commandAt(mouseX, mouseY, width, height,
                unitSelected, abilities(), consoleButtons());
        // Панель команд собственной графики: колонка слева, значит, щелчок по ней карте не достаётся.
        boolean procBar = commandBar != null && !overPanel && button == Hud.NO_BUTTON && unitSelected;
        hoveredProcCommand = !procBar ? Civ3Hud.NO_COMMAND : commandBar.commandAt(mouseX, mouseY, height, abilities());
        if (leftJustDown) {
            pressedProcCommand = hoveredProcCommand;
        }
        if (leftReleased) {
            if (pressedProcCommand != Civ3Hud.NO_COMMAND && pressedProcCommand == hoveredProcCommand) {
                runCommand(hoveredProcCommand);
            }
            pressedProcCommand = Civ3Hud.NO_COMMAND;
        }
        float[] miniTarget = procMinimap == null || overPanel || button != Hud.NO_BUTTON ? null
                : procMinimap.target(mouseX, mouseY, width, height, mapWidthPixels(), mapHeightPixels());
        procAdvisorButtonHover = procAdvisorButton != null && !overPanel && button == Hud.NO_BUTTON
                && !civ3Hud.available() && procAdvisorButton.contains(mouseX, mouseY, width, height);
        if (leftJustDown) {
            procAdvisorButtonDown = procAdvisorButtonHover;
        }
        if (leftReleased) {
            if (procAdvisorButtonDown && procAdvisorButtonHover) {
                openAdvisor(0);
            }
            procAdvisorButtonDown = false;
        }
        boolean overHud = civ3Panels && (hoveredCommand != Civ3Hud.NO_COMMAND
                || civ3Hud.contains(mouseX, mouseY, width, height))
                || hoveredProcCommand != Civ3Hud.NO_COMMAND || miniTarget != null || procAdvisorButtonHover;
        if (miniTarget != null && Gdx.input.isButtonPressed(Input.Buttons.LEFT)) {
            // По мини-карте можно и щёлкать, и вести мышью: камера идёт следом.
            camera.position.set(miniTarget[0], miniTarget[1], 0);
        }
        if (leftJustDown) {
            pressedCommand = hoveredCommand;
        }
        if (leftReleased) {
            if (pressedCommand != Civ3Hud.NO_COMMAND && pressedCommand == hoveredCommand) {
                runCommand(hoveredCommand);
            }
            pressedCommand = Civ3Hud.NO_COMMAND;
        }
        if (overHud && hoveredCommand == Civ3Hud.NO_COMMAND && Gdx.input.isButtonPressed(Input.Buttons.LEFT)) {
            // По мини-карте можно и щёлкать, и вести мышью: камера идёт следом.
            float[] target = civ3Hud.minimapTarget(mouseX, mouseY, height);
            if (target != null) {
                camera.position.set(target[0], target[1], 0);
            }
        }

        TilePos next = null;
        if (!overPanel && button == Hud.NO_BUTTON && !overHud) {
            Vector3 point = camera.unproject(new Vector3(Gdx.input.getX(), Gdx.input.getY(), 0));
            TilePos candidate = iso.tileAt(point.x, point.y);
            next = grid.contains(candidate) ? grid.normalize(candidate) : null;
        }
        if (next != null && clicked) {
            clickTile(grid.indexOf(next));
        }
        if (forcedHover != null) {
            next = grid.posAt(forcedHover);
        }
        if (targeting != TARGET_NONE && (mode != Hud.Mode.PLAY || !world.unitExists(selectedUnit))) {
            targeting = TARGET_NONE;
        }
        if (next != null && !next.equals(hovered)) {
            // Путь показывается, только пока игрок указывает выбранному юниту цель приказа.
            path = targeting != TARGET_NONE && targeting != TARGET_BOMBARD && targeting != TARGET_REBASE
                    && openCity == World.NONE
                    ? UnitRules.path(world, selectedUnit, grid.indexOf(next), pathfinder, pathScratch) : new int[0];
        }
        hovered = next;
    }

    private boolean hasOwnThings(int tile) {
        int city = world.cityAt(tile);
        return hasOwnUnits(tile) || city != World.NONE && world.cityOwner(city) == activePlayer;
    }

    /**
     * Чужой юнит на клетке, с чьим хозяином можно заговорить из меню клетки ({@link DiplomacyRules#canContact}), или
     * {@link World#NONE}. Без экрана переговоров — никого.
     */
    private int contactable(int tile) {
        if (!(diplomacy.available() || procDiplomacy != null) || world.playerCount() == 0) {
            return World.NONE;
        }
        for (int unit = world.firstUnitAt(tile); unit != World.NONE; unit = world.nextUnit(unit)) {
            if (DiplomacyRules.canContact(world, activePlayer, unit)) {
                return unit;
            }
        }
        return World.NONE;
    }

    /**
     * Строка чужого юнита в меню клетки, как в оригинале: «Contact Netherlands, Regular (3/3) Musketman (2.4.1)» —
     * уровень, здоровье, имя, атака.защита.скорость.
     */
    private String contactMenuLine(int unit) {
        var def = map.unitDef(unit);
        boolean combat = def.attack() > 0 || def.defense() > 0;
        String level = map.unitLevelName(unit);
        return "Contact " + map.playerName(map.unitOwner(unit)) + ","
                + (combat && !level.isEmpty() ? " " + level : "")
                + (combat ? " (" + map.unitHitPoints(unit) + "/" + map.unitMaxHitPoints(unit) + ")" : "")
                + " " + Civ3UnitRenderer.displayName(def.id())
                + " (" + def.attack() + "." + def.defense() + "." + def.moves() + ")";
    }

    /**
     * Строка юнита в меню клетки, как в оригинале: «Activate Regular (3/3) Warrior (1.1.0/1)» —
     * уровень опыта, здоровье, имя, атака.защита.потрачено хода/скорость. У небоевых уровня и здоровья
     * нет; стоящего по приказу (укрепился, часовой) строка «будит».
     */
    private String unitMenuLine(int unit) {
        var def = map.unitDef(unit);
        UnitOrder order = map.unitOrder(unit);
        boolean combat = def.attack() > 0 || def.defense() > 0;
        String level = map.unitLevelName(unit);
        int used = Math.max(0, def.moves() * map.moveScale() - map.unitMoves(unit));
        return (order == UnitOrder.FORTIFY || order == UnitOrder.SENTRY ? "Wake" : "Activate")
                + (combat && !level.isEmpty() ? " " + level : "")
                + (combat ? " (" + map.unitHitPoints(unit) + "/" + map.unitMaxHitPoints(unit) + ")" : "")
                + " " + Civ3UnitRenderer.displayName(def.id()) + foreignNation(unit)
                + " (" + def.attack() + "." + def.defense() + "." + moves(used) + "/" + def.moves() + ")";
    }

    /** Приписка к имени чужого по национальности юнита — « (Japan)»; у своего пусто. */
    private String foreignNation(int unit) {
        int nation = map.unitNation(unit);
        return nation != map.unitOwner(unit) && nation >= 0 && nation < map.playerCount()
                ? " (" + map.playerName(nation) + ")" : "";
    }

    /** Собирает и показывает меню клетки: свои юниты на ней, «укрепить всех», команды своего города. */
    private void openContextMenu(int tile, int x, int yDown) {
        contextMenu.clear();
        int own = 0;
        for (int unit = map.firstUnitAt(tile); unit != MapSnapshot.NONE; unit = map.nextUnit(unit)) {
            if (map.unitOwner(unit) == activePlayer) {
                contextMenu.add(unitMenuLine(unit), MENU_ACTIVATE, unit);
                own++;
            }
        }
        if (own > 1) {
            contextMenu.add(" Fortify All (" + own + " units)", MENU_FORTIFY_ALL, tile);
        }
        int city = world.cityAt(tile);
        if (city != World.NONE && world.cityOwner(city) == activePlayer) {
            contextMenu.separator();
            contextMenu.add("Zoom to " + world.cityName(city), MENU_ZOOM_CITY, city);
            contextMenu.separator();
            contextMenu.add("Change Production", MENU_PRODUCTION, city);
        }
        contextMenu.separator();
        contextMenu.add("Tile Info", MENU_TILE_INFO, tile);
        int foreign = contactable(tile);
        if (foreign != World.NONE) {
            contextMenu.separator();
            contextMenu.add(contactMenuLine(foreign), MENU_CONTACT, foreign);
        }
        contextMenu.open(x, yDown, uiW(), uiH());
        contextHovered = ContextMenu.NONE;
        targeting = TARGET_NONE;
        path = new int[0];
    }

    /** Ввод при открытом меню клетки: щелчок по строке выполняет её, любой другой щелчок и Esc закрывают меню. */
    private void handleContextMenu() {
        hovered = null;
        contextHovered = forcedMenuHover != ContextMenu.NONE ? forcedMenuHover
                : contextMenu.itemAt(uiMX(), uiMY());
        // Правая кнопка, которой меню закрыли, не должна стать приказом, когда её отпустят.
        rightWasDown = false;
        if (Gdx.input.isKeyJustPressed(Input.Keys.ESCAPE) || Gdx.input.isButtonJustPressed(Input.Buttons.RIGHT)) {
            contextMenu.close();
            return;
        }
        if (!leftJustDown) {
            return;
        }
        int item = contextHovered;
        contextMenu.close();
        if (item == ContextMenu.NONE) {
            return;
        }
        sounds.ui(SoundPlayer.CLICK);
        int value = contextMenu.value(item);
        switch (contextMenu.action(item)) {
            case MENU_ACTIVATE -> {
                if (world.unitExists(value) && world.unitMoves(value) <= 0) {
                    // Сходившего не выбрать, как в оригинале: только уведомление.
                    tileNotes.show(world.unitTile(value), NOTE_SPENT);
                } else if (world.unitExists(value)) {
                    // Выбранный через меню юнит снова ждёт игрока: приказ, который он выполнял сам, снят.
                    UnitRules.wake(world, value);
                    refresh();
                    selectedUnit = value;
                }
            }
            case MENU_TILE_INFO -> openTileInfo(value, contextMenu.left(), contextMenu.top());
            case MENU_CONTACT -> {
                // Незнакомая держава знакомится сразу и появляется у внешнего советника.
                int owner = DiplomacyRules.contact(world, activePlayer, value);
                if (owner != World.NONE) {
                    refresh();
                    openDiplomacy(owner);
                }
            }
            case MENU_FORTIFY_ALL -> {
                boolean shown = false;
                for (int unit = world.firstUnitAt(value); unit != World.NONE; unit = world.nextUnit(unit)) {
                    if (world.unitOwner(unit) == activePlayer) {
                        UnitRules.fortify(world, unit);
                        // Ролик — у одного: стопка на клетке рисуется одним юнитом, остальные укрепятся разом.
                        shown = shown || fortifyScene(unit);
                    }
                }
                refresh();
                selectedUnit = UnitRules.nextUnitToMove(world, activePlayer, World.NONE);
            }
            case MENU_ZOOM_CITY, MENU_PRODUCTION -> {
                sounds.ui(SoundPlayer.CITY);
                openCity = value;
                selectedUnit = World.NONE;
                if (contextMenu.action(item) == MENU_PRODUCTION && cityScreen.available()) {
                    cityScreen.layout(uiW(), uiH());
                    cityScreen.openChooser(value);
                }
            }
            default -> {
            }
        }
    }

    /** Игрок передумал указывать цель приказа. */
    private void cancelTargeting() {
        targeting = TARGET_NONE;
        targetStack = new int[0];
        path = new int[0];
        panel.showNote("Order cancelled");
    }

    /**
     * Приказ идти всей стопке выбранного юнита ({@code sameType} — только юнитам его типа): игрок указывает цель, как
     * для «Go to», и каждый, кто в стопке ещё может ходить ({@code UnitRules.stack}), получает приказ идти туда.
     */
    private void beginStackTargeting(boolean sameType) {
        int[] stack = UnitRules.stack(world, selectedUnit, sameType);
        if (stack.length == 0) {
            tileNotes.show(world.unitTile(selectedUnit), NOTE_SPENT);
            return;
        }
        beginTargeting(world.unitAir(selectedUnit) ? TARGET_REBASE : TARGET_GOTO, null);
        targetStack = stack;
        panel.showNote((sameType ? "Move " + stack.length + " units of this type" : "Move " + stack.length
                + (stack.length == 1 ? " unit" : " units") + " in stack") + ": click the destination, Esc cancels");
    }

    /**
     * Стопка идёт к клетке: каждый юнит — своим путём и со своей скоростью, как по отдельному «Go to». На врага
     * нападает только выбранный: бой — не общий приказ.
     */
    private void moveStack(int tile) {
        int[] stack = targetStack;
        targetStack = new int[0];
        int lead = selectedUnit;
        if (CombatRules.hasEnemy(world, world.unitOwner(lead), tile)) {
            moveSelected(tile);
            return;
        }
        int from = world.unitTile(lead);
        int[] holders = cityHolders();
        int ruins = world.ruinCount();
        int ships = world.spaceshipLossCount();
        for (int unit : stack) {
            if (world.unitExists(unit) && world.unitTile(unit) == from && world.unitMoves(unit) > 0) {
                selectedUnit = unit;
                moveSelectedUnit(tile);
            }
        }
        whenShown(() -> {
            announceCaptures(holders);
            announceRuins(ruins);
            announceSpaceships(ships);
        });
        selectedUnit = world.unitExists(lead) && world.unitMoves(lead) > 0
                && world.unitOrder(lead) != UnitOrder.GO_TO.ordinal() ? lead
                : UnitRules.nextUnitToMove(world, activePlayer, lead);
    }

    /**
     * Кнопки перебора над правой панелью: города (стрелки — соседний свой город, середина — показать текущий) и юниты
     * (стрелки — соседний юнит, которому есть чем ходить, середина — показать выбранного).
     *
     * @return была ли это кнопка перебора
     */
    private boolean cycle(int command) {
        switch (command) {
            case Civ3Hud.COMMAND_CITY_PREV, Civ3Hud.COMMAND_CITY_NEXT, Civ3Hud.COMMAND_CITY -> {
                int step = command == Civ3Hud.COMMAND_CITY_PREV ? -1 : command == Civ3Hud.COMMAND_CITY_NEXT ? 1 : 0;
                int city = nextOwnCity(cycledCity, step);
                if (city == World.NONE) {
                    panel.showNote("We have no cities");
                } else {
                    cycledCity = city;
                    lookAt(grid.posAt(world.cityTile(city)));
                    panel.showNote(world.cityName(city));
                }
            }
            case Civ3Hud.COMMAND_UNIT_PREV, Civ3Hud.COMMAND_UNIT_NEXT -> {
                int unit = command == Civ3Hud.COMMAND_UNIT_NEXT
                        ? UnitRules.nextUnitToMove(world, activePlayer, selectedUnit)
                        : UnitRules.previousUnitToMove(world, activePlayer, selectedUnit);
                targeting = TARGET_NONE;
                targetStack = new int[0];
                path = new int[0];
                if (unit == World.NONE) {
                    panel.showNote("All units have moved: Space or Enter ends the turn");
                } else {
                    openCity = World.NONE;
                    selectedUnit = unit;
                    lookAt(grid.posAt(world.unitTile(unit)));
                }
            }
            case Civ3Hud.COMMAND_UNIT -> {
                if (world.unitExists(selectedUnit)) {
                    lookAt(grid.posAt(world.unitTile(selectedUnit)));
                }
            }
            default -> {
                return false;
            }
        }
        return true;
    }

    /**
     * Свой город по номеру рядом с данным: {@code step} 1 — следующий, -1 — предыдущий, 0 — этот же, если он ещё свой
     * (иначе следующий).
     */
    private int nextOwnCity(int from, int step) {
        int count = world.cityCount();
        if (step == 0 && from != World.NONE && from < count && world.cityOwner(from) == activePlayer) {
            return from;
        }
        int direction = step < 0 ? -1 : 1;
        int start = from == World.NONE ? (direction > 0 ? -1 : 0) : from;
        for (int i = 1; i <= count; i++) {
            int city = Math.floorMod(start + direction * i, Math.max(1, count));
            if (world.cityOwner(city) == activePlayer) {
                return city;
            }
        }
        return World.NONE;
    }

    /** Выбранный юнит ждёт, пока игрок укажет на карте цель приказа: линия пути идёт за курсором. */
    private void beginTargeting(int kind, Job job) {
        if (kind == TARGET_ROUTE) {
            WorkRules.Work able = WorkRules.able(world, selectedUnit, job);
            if (able != WorkRules.Work.OK) {
                panel.showError(workError(able));
                return;
            }
        }
        targeting = kind;
        targetJob = job;
        // Путь пересчитается, как только курсор окажется над клеткой.
        hovered = null;
        path = new int[0];
        int reach = world.unitExists(selectedUnit) ? bombReach(selectedUnit) : 0;
        panel.showNote(kind == TARGET_BOMBARD ? (world.unitAir(selectedUnit) ? "Bombing mission" : "Bombard")
                + ": click a target within " + reach + (reach == 1 ? " tile" : " tiles") + ", Esc cancels"
                : kind == TARGET_REBASE ? "Re-base: click a city, airfield or carrier of ours within "
                + world.unitDef(selectedUnit).rebase() + " tiles, Esc cancels"
                : (kind == TARGET_GOTO ? "Go to" : job == Job.RAILROAD ? "Build railroad to" : "Build road to")
                + ": click the destination, Esc cancels");
    }

    /**
     * Шаг выбранного юнита на соседнюю клетку клавишей цифрового блока: направление задано на экране,
     * а сосед берётся из сетки — тот, что лежит в эту сторону.
     */
    private void stepSelected(int right, int up) {
        if (mode != Hud.Mode.PLAY || openCity != World.NONE || !world.unitExists(selectedUnit) || animator.busy()
                || right == 0 && up == 0) {
            return;
        }
        int tile = world.unitTile(selectedUnit);
        int[] neighbors = grid.neighborTable();
        int directions = grid.directions();
        int best = GridTopology.NO_TILE;
        double bestDot = 0.9;
        for (int d = 0; d < directions; d++) {
            int next = neighbors[tile * directions + d];
            if (next == GridTopology.NO_TILE) {
                continue;
            }
            float vx = iso.worldX(grid.x(next), grid.y(next)) - iso.worldX(grid.x(tile), grid.y(tile));
            float vy = iso.worldY(grid.x(next), grid.y(next)) - iso.worldY(grid.x(tile), grid.y(tile));
            if (grid.wrapsX() && Math.abs(vx) > mapWidthPixels() / 2) {
                vx -= Math.signum(vx) * mapWidthPixels();
            }
            if (grid.wrapsY() && Math.abs(vy) > mapHeightPixels() / 2) {
                vy -= Math.signum(vy) * mapHeightPixels();
            }
            vx /= iso.halfW();
            vy /= iso.halfH();
            double dot = (vx * right + vy * up) / (Math.hypot(vx, vy) * Math.hypot(right, up));
            if (dot > bestDot) {
                bestDot = dot;
                best = next;
            }
        }
        if (best != GridTopology.NO_TILE) {
            targeting = TARGET_NONE;
            moveSelected(best);
        }
    }

    /**
     * Ввод при открытом экране города: карта закреплена, щелчок по клетке в окне ставит или снимает
     * жителя, крестик и Esc закрывают экран, Enter заканчивает ход, не закрывая его.
     */
    private void handleCityScreenInput() {
        hovered = null;
        path = new int[0];
        if (Gdx.input.isKeyJustPressed(Input.Keys.ESCAPE)) {
            // Esc сначала закрывает список производства, потом сам экран.
            if (cityScreen.chooserOpen()) {
                cityScreen.closeChooser();
            } else {
                openCity = World.NONE;
            }
            return;
        }
        if (Gdx.input.isKeyJustPressed(Input.Keys.ENTER)) {
            endTurn();
            return;
        }
        int mouseX = uiMX();
        int mouseY = uiMY();
        int height = uiH();
        cityScreen.layout(uiW(), height);
        if (cityScreen.chooserOpen()) {
            // Пока открыт список, щелчок либо выбирает строку, либо закрывает его.
            closeHovered = false;
            productionHovered = false;
            actionHovered = CityScreen.NO_ACTION;
            cityScreen.hoverCitizen(-1);
            chooserHovered = cityScreen.chooserTypeAt(mouseX, mouseY, height, map);
            if (leftJustDown) {
                if (chooserHovered != World.NONE) {
                    sounds.ui(SoundPlayer.CLICK);
                    chooseProduction(cityScreen.chooserCity(), chooserHovered);
                }
                cityScreen.closeChooser();
                chooserHovered = World.NONE;
            }
            return;
        }
        chooserHovered = World.NONE;
        // s4x.citizen=N — для проверки по кадру: курсор над головой N-го жителя.
        cityScreen.hoverCitizen(Integer.getInteger("s4x.citizen",
                cityScreen.citizenAt(mouseX, mouseY, height, map, openCity)));
        productionHovered = cityScreen.productionHit(mouseX, mouseY, height);
        if (leftJustDown && productionHovered) {
            sounds.ui(SoundPlayer.CHOOSE);
            cityScreen.openChooser(openCity);
            return;
        }
        actionHovered = cityScreen.actionAt(mouseX, mouseY, height);
        if (leftJustDown && actionHovered != CityScreen.NO_ACTION) {
            sounds.ui(SoundPlayer.CLICK);
            if (actionHovered == CityScreen.ACTION_GOVERNOR) {
                openGovernor(openCity);
            } else {
                hurryProduction(openCity);
            }
            return;
        }
        // Стрелки у имени и строки плашки слева переходят к другому городу того же владельца.
        int arrow = cityScreen.arrowAt(mouseX, mouseY, height);
        int otherCity = arrow != 0 ? CityScreen.neighborCity(map, openCity, arrow)
                : cityScreen.listCityAt(mouseX, mouseY, height, map, openCity);
        if (leftJustDown && arrow == 0 && otherCity != World.NONE && cityScreen.listProductionAt(mouseX)) {
            // Значок производства в строке плашки: список производства этого города, сам экран остаётся на месте.
            sounds.ui(SoundPlayer.CHOOSE);
            cityScreen.openListChooser(map, otherCity, openCity);
            return;
        }
        if (leftJustDown && otherCity != World.NONE && otherCity != openCity) {
            sounds.ui(SoundPlayer.CLICK);
            openCity = otherCity;
            return;
        }
        closeHovered = cityScreen.closeHit(mouseX, mouseY, height);
        if (leftJustDown) {
            closePressed = closeHovered;
        }
        if (leftReleased) {
            boolean close = closePressed && closeHovered;
            closePressed = false;
            if (close) {
                sounds.ui(SoundPlayer.CANCEL);
                closeHovered = false;
                openCity = World.NONE;
                return;
            }
        }
        if (!leftJustDown || closeHovered) {
            return;
        }
        // Головы жителей лежат поверх карты округи: щелчок по недовольному — отчего он недоволен.
        int citizen = cityScreen.citizenAt(mouseX, mouseY, height, map, openCity);
        if (citizen >= 0) {
            if (CitizenHeads.mood(map, openCity, citizen) == CitizenHeads.UNHAPPY) {
                sounds.ui(SoundPlayer.CLICK);
                showUnhappiness(openCity);
            }
            return;
        }
        if (cityScreen.insideWindow(mouseX, mouseY, height) && framedCity == openCity) {
            Vector3 point = camera.unproject(new Vector3(mouseX, mouseY, 0));
            TilePos tile = iso.tileAt(point.x, point.y);
            if (grid.contains(tile)) {
                clickInCity(grid.indexOf(tile));
            }
        }
    }

    /** Команда с панели Civ3 или с клавиатуры для выбранного юнита; конец хода — для всех. */
    private void runCommand(int command) {
        if (animator.busy()) {
            return;
        }
        if (command != Civ3Hud.COMMAND_END_TURN) {
            sounds.ui(SoundPlayer.CLICK);
        }
        if (command == Civ3Hud.COMMAND_END_TURN) {
            endTurn();
            return;
        }
        if (command == Civ3Hud.COMMAND_DIPLOMACY) {
            pickCivilization();
            return;
        }
        if (command == Civ3Hud.COMMAND_ESPIONAGE) {
            openEspionage(World.NONE);
            return;
        }
        if (mode == Hud.Mode.PLAY && cycle(command)) {
            return;
        }
        if (mode != Hud.Mode.PLAY || !world.unitExists(selectedUnit)) {
            return;
        }
        int unit = selectedUnit;
        // Повторное нажатие команды, которая ждёт цель на карте, отменяет её.
        boolean again = (command == Civ3Hud.COMMAND_GOTO || command == Civ3Hud.COMMAND_REBASE
                || command == Civ3Hud.COMMAND_STACK_ALL || command == Civ3Hud.COMMAND_STACK_TYPE)
                && (targeting == TARGET_GOTO || targeting == TARGET_REBASE)
                || command == Civ3Hud.COMMAND_ROAD_TO && targeting == TARGET_ROUTE && targetJob == Job.ROAD
                || command == Civ3Hud.COMMAND_RAILROAD_TO && targeting == TARGET_ROUTE && targetJob == Job.RAILROAD
                || (command == Civ3Hud.COMMAND_BOMBARD || command == Civ3Hud.COMMAND_BOMBING)
                && targeting == TARGET_BOMBARD;
        if (again) {
            cancelTargeting();
            return;
        }
        targeting = TARGET_NONE;
        targetStack = new int[0];
        path = new int[0];
        String type = world.unitDef(unit).id();
        switch (command) {
            case Civ3Hud.COMMAND_STACK_ALL, Civ3Hud.COMMAND_STACK_TYPE ->
                    beginStackTargeting(command == Civ3Hud.COMMAND_STACK_TYPE);
            case Civ3Hud.COMMAND_FOUND_CITY -> foundCityWithSelected();
            case Civ3Hud.COMMAND_COLONY -> startJob(Job.COLONY);
            case Civ3Hud.COMMAND_WAIT -> selectNextUnit();
            case Civ3Hud.COMMAND_ROAD -> startJob(Job.ROAD);
            case Civ3Hud.COMMAND_MINE -> startJob(Job.MINE);
            case Civ3Hud.COMMAND_IRRIGATE -> startJob(Job.IRRIGATION);
            case Civ3Hud.COMMAND_CLEAR_FOREST -> startJob(Job.CLEAR_FOREST);
            case Civ3Hud.COMMAND_CLEAR_WETLANDS -> startJob(Job.CLEAR_WETLANDS);
            case Civ3Hud.COMMAND_FORTRESS -> startJob(Job.FORTRESS);
            case Civ3Hud.COMMAND_AIRFIELD -> startJob(Job.AIRFIELD);
            case Civ3Hud.COMMAND_GOTO, Civ3Hud.COMMAND_REBASE ->
                    beginTargeting(world.unitAir(unit) ? TARGET_REBASE : TARGET_GOTO, null);
            case Civ3Hud.COMMAND_BOMBARD -> {
                if (dev.game4x.core.rules.BombardRules.shooter(world.unitDef(unit))) {
                    beginTargeting(TARGET_BOMBARD, null);
                }
            }
            case Civ3Hud.COMMAND_BOMBING -> {
                if (AirRules.bomber(world.unitDef(unit))) {
                    beginTargeting(TARGET_BOMBARD, null);
                }
            }
            case Civ3Hud.COMMAND_INTERCEPT -> {
                if (AirRules.patrol(world, unit)) {
                    refresh();
                    panel.showNote(Civ3UnitRenderer.displayName(type) + " flies air superiority within "
                            + AirRules.interceptRange(world.unitDef(unit)) + " tiles");
                    selectedUnit = UnitRules.nextUnitToMove(world, activePlayer, unit);
                }
            }
            case Civ3Hud.COMMAND_ROAD_TO -> beginTargeting(TARGET_ROUTE, Job.ROAD);
            case Civ3Hud.COMMAND_RAILROAD -> startJob(Job.RAILROAD);
            case Civ3Hud.COMMAND_RAILROAD_TO -> beginTargeting(TARGET_ROUTE, Job.RAILROAD);
            case Civ3Hud.COMMAND_FORTIFY -> {
                UnitRules.fortify(world, unit);
                fortifyScene(unit);
                refresh();
                panel.showNote(Civ3UnitRenderer.displayName(type) + " fortified");
                selectedUnit = UnitRules.nextUnitToMove(world, activePlayer, unit);
            }
            case Civ3Hud.COMMAND_SENTRY -> {
                UnitRules.sentry(world, unit);
                refresh();
                panel.showNote(Civ3UnitRenderer.displayName(type) + " stands sentry");
                selectedUnit = UnitRules.nextUnitToMove(world, activePlayer, unit);
            }
            case Civ3Hud.COMMAND_PILLAGE -> {
                UnitRules.Pillage verdict = UnitRules.pillage(world, unit);
                if (verdict != UnitRules.Pillage.OK) {
                    panel.showError(switch (verdict) {
                        case CANNOT -> "This unit cannot pillage";
                        case NO_MOVES -> "The unit has no movement left";
                        default -> "Nothing to pillage here";
                    });
                    return;
                }
                refresh();
                panel.showNote(Civ3UnitRenderer.displayName(type) + " pillaged the tile");
                selectedUnit = world.unitMoves(unit) > 0 ? unit : UnitRules.nextUnitToMove(world, activePlayer, unit);
            }
            case Civ3Hud.COMMAND_UPGRADE -> {
                int target = UnitRules.upgradeTarget(world, unit);
                int cost = target == World.NONE ? 0 : UnitRules.upgradeCost(world, unit, target);
                UnitRules.Upgrade verdict = UnitRules.upgrade(world, unit);
                if (verdict != UnitRules.Upgrade.OK) {
                    panel.showError(switch (verdict) {
                        case CANNOT -> "This unit cannot be upgraded";
                        case NO_CITY -> "The unit must stand in one of our cities";
                        case NO_FACILITY -> world.unitSea(unit) ? "Upgrading ships needs a Harbor"
                                : world.unitAir(unit) ? "Upgrading aircraft needs an Airport"
                                : "Upgrading needs Barracks";
                        case NOT_OBSOLETE -> "There is nothing to upgrade this unit to yet";
                        case NO_MOVES -> "This unit has already moved";
                        case NO_GOLD -> "We need " + cost + " gold for this upgrade";
                        default -> "The unit cannot be upgraded";
                    });
                    return;
                }
                refresh();
                panel.showNote(Civ3UnitRenderer.displayName(type) + " upgraded to "
                        + Civ3UnitRenderer.displayName(world.unitDef(unit).id()) + " for " + cost + " gold");
                selectedUnit = UnitRules.nextUnitToMove(world, activePlayer, unit);
            }
            case Civ3Hud.COMMAND_JOIN_CITY -> {
                int city = world.cityAt(world.unitTile(unit));
                UnitRules.Join verdict = UnitRules.joinCity(world, unit);
                if (verdict != UnitRules.Join.OK) {
                    panel.showError(switch (verdict) {
                        case CANNOT -> "This unit cannot join a city";
                        case FULL -> "The city cannot grow any larger yet";
                        default -> "The unit must stand in one of our cities";
                    });
                    return;
                }
                refresh();
                panel.showNote(Civ3UnitRenderer.displayName(type) + " joined " + world.cityName(city));
                selectedUnit = UnitRules.nextUnitToMove(world, activePlayer, unit);
            }
            case Civ3Hud.COMMAND_SKIP -> {
                // «Стоять»: заодно отменяет приказ, который юнит выполнял сам.
                UnitRules.wake(world, unit);
                UnitRules.skipTurn(world, unit);
                refresh();
                selectedUnit = UnitRules.nextUnitToMove(world, activePlayer, unit);
            }
            case Civ3Hud.COMMAND_DISBAND -> {
                UnitRules.disband(world, unit);
                refresh();
                selectedUnit = UnitRules.nextUnitToMove(world, activePlayer, unit);
            }
            default -> {
            }
        }
    }

    /**
     * Что выбранный юнит может сделать прямо сейчас: биты {@code Civ3Hud.CAN_*} для кнопок команд.
     * Допустимость решает ядро; кнопки того, в чём оно отказало бы, не показываются.
     */
    private int abilities() {
        if (mode != Hud.Mode.PLAY || !world.unitExists(selectedUnit)) {
            return 0;
        }
        int unit = selectedUnit;
        int order = world.unitOrder(unit);
        boolean moves = world.unitMoves(unit) > 0;
        return (moves && UnitRules.canFoundCity(world, unit) == CityRules.FoundCity.OK ? Civ3Hud.CAN_FOUND_CITY : 0)
                | (canWork(unit, Job.COLONY) ? Civ3Hud.CAN_COLONY : 0)
                | (canWork(unit, Job.ROAD) ? Civ3Hud.CAN_ROAD : 0)
                | (canWork(unit, Job.MINE) ? Civ3Hud.CAN_MINE : 0)
                | (canWork(unit, Job.IRRIGATION) ? Civ3Hud.CAN_IRRIGATE : 0)
                | (canWork(unit, Job.CLEAR_FOREST) ? Civ3Hud.CAN_CLEAR_FOREST : 0)
                | (canWork(unit, Job.CLEAR_WETLANDS) ? Civ3Hud.CAN_CLEAR_WETLANDS : 0)
                | (canWork(unit, Job.FORTRESS) ? Civ3Hud.CAN_FORTRESS : 0)
                | (canWork(unit, Job.AIRFIELD) ? Civ3Hud.CAN_AIRFIELD : 0)
                | (WorkRules.able(world, unit, Job.ROAD) == WorkRules.Work.OK ? Civ3Hud.CAN_ROAD_TO : 0)
                | (canWork(unit, Job.RAILROAD) ? Civ3Hud.CAN_RAILROAD : 0)
                | (WorkRules.able(world, unit, Job.RAILROAD) == WorkRules.Work.OK ? Civ3Hud.CAN_RAILROAD_TO : 0)
                | (UnitRules.canPillage(world, unit) == UnitRules.Pillage.OK ? Civ3Hud.CAN_PILLAGE : 0)
                | (UnitRules.canJoinCity(world, unit) == UnitRules.Join.OK ? Civ3Hud.CAN_JOIN_CITY : 0)
                | (UnitRules.canUpgrade(world, unit) == UnitRules.Upgrade.OK ? Civ3Hud.CAN_UPGRADE : 0)
                | (moves ? Civ3Hud.CAN_SKIP : 0)
                | (UnitRules.nextUnitToMove(world, activePlayer, unit) != unit
                        && UnitRules.nextUnitToMove(world, activePlayer, unit) != World.NONE ? Civ3Hud.CAN_WAIT : 0)
                | (order != UnitOrder.FORTIFY.ordinal() ? Civ3Hud.CAN_FORTIFY : 0)
                | (order != UnitOrder.SENTRY.ordinal() ? Civ3Hud.CAN_SENTRY : 0)
                | (moves && dev.game4x.core.rules.BombardRules.shooter(world.unitDef(unit)) ? Civ3Hud.CAN_BOMBARD : 0)
                | (moves && AirRules.bomber(world.unitDef(unit)) ? Civ3Hud.CAN_BOMBING : 0)
                | (AirRules.fighter(world.unitDef(unit)) && order != UnitOrder.INTERCEPT.ordinal()
                        ? Civ3Hud.CAN_INTERCEPT : 0)
                // Самолёт не ходит, а перелетает: у него вместо «идти» своя кнопка, как в оригинале.
                | (world.unitAir(unit) ? (moves ? Civ3Hud.CAN_REBASE : 0) : Civ3Hud.CAN_GOTO) | Civ3Hud.CAN_DISBAND;
    }

    private boolean canWork(int unit, Job job) {
        return WorkRules.canWork(world, unit, job) == WorkRules.Work.OK;
    }

    /**
     * За сколько ходов выбранный юнит сделает работу кнопки вместе с теми, кто уже занят ею на его клетке; 0 — кнопка не
     * работа или юнит за неё не возьмётся. Число — для подсказки к кнопке.
     */
    private int commandTurns(int command) {
        Job job = switch (command) {
            case Civ3Hud.COMMAND_ROAD -> Job.ROAD;
            case Civ3Hud.COMMAND_MINE -> Job.MINE;
            case Civ3Hud.COMMAND_IRRIGATE -> Job.IRRIGATION;
            case Civ3Hud.COMMAND_FORTRESS -> Job.FORTRESS;
            case Civ3Hud.COMMAND_RAILROAD -> Job.RAILROAD;
            case Civ3Hud.COMMAND_AIRFIELD -> Job.AIRFIELD;
            case Civ3Hud.COMMAND_COLONY -> Job.COLONY;
            case Civ3Hud.COMMAND_CLEAR_FOREST -> Job.CLEAR_FOREST;
            case Civ3Hud.COMMAND_CLEAR_WETLANDS -> Job.CLEAR_WETLANDS;
            default -> null;
        };
        return job == null || !world.unitExists(selectedUnit) || !canWork(selectedUnit, job) ? 0
                : WorkRules.turnsWith(world, selectedUnit, job);
    }

    /** Выбранный юнит берётся за работу на своей клетке; при отказе — объяснение. */
    private void startJob(Job job) {
        int unit = selectedUnit;
        if (WorkRules.canWork(world, unit, job) == WorkRules.Work.OK) {
            // Новая команда отменяет приказ, который юнит выполнял сам (тянул дорогу в другое место).
            UnitRules.wake(world, unit);
        }
        WorkRules.Work verdict = WorkRules.start(world, unit, job);
        if (verdict != WorkRules.Work.OK) {
            panel.showError(workError(verdict));
            return;
        }
        sounds.play(unitSprites.sound(world.unitDef(unit).id(), jobArt(job)));
        refresh();
        panel.showNote(jobName(job) + ": " + WorkRules.turnsLeft(world, world.unitTile(unit), job) + " turns");
        selectedUnit = UnitRules.nextUnitToMove(world, activePlayer, unit);
    }

    private static String workError(WorkRules.Work verdict) {
        return switch (verdict) {
            case CANNOT -> "This unit cannot do that";
            case NO_TECH -> "We do not know how to do that yet";
            case NO_MOVES -> "The unit has no movement left";
            case TERRAIN -> "That cannot be built on this terrain";
            case DONE -> "It is already here";
            case NO_WATER -> "No water nearby: irrigation needs a river, a lake or an irrigated tile next to it";
            case NO_RESOURCE -> "None of our cities has the resources this needs";
            case NO_ROAD -> "A railroad needs a road under it";
            case FOREIGN -> "An airfield can only be built on our own or unclaimed land";
            default -> "Nothing to do";
        };
    }

    /** Ролик и звук юнита за работой. */
    private static String jobArt(Job job) {
        return switch (job) {
            case ROAD, RAILROAD -> Civ3UnitArt.ROAD;
            case MINE -> Civ3UnitArt.MINE;
            case IRRIGATION -> Civ3UnitArt.IRRIGATE;
            case FORTRESS, COLONY, AIRFIELD -> Civ3UnitArt.FORTRESS;
            case CLEAR_FOREST -> Civ3UnitArt.FOREST;
            case CLEAR_WETLANDS -> Civ3UnitArt.JUNGLE;
        };
    }

    private static String jobName(Job job) {
        return switch (job) {
            case ROAD -> "Building a road";
            case MINE -> "Building a mine";
            case IRRIGATION -> "Irrigating";
            case FORTRESS -> "Building a fortress";
            case COLONY -> "Founding a colony";
            case RAILROAD -> "Building a railroad";
            case AIRFIELD -> "Building an airfield";
            case CLEAR_FOREST -> "Clearing the forest";
            case CLEAR_WETLANDS -> "Clearing the wetlands";
        };
    }

    /** Что юнит делает по постоянному приказу, строкой для панели сведений; {@code null} — приказа нет. */
    private String orderName(int unit) {
        int goal = map.unitGoal(unit);
        String where = goal == MapSnapshot.NONE ? "" : " (" + grid.x(goal) + ", " + grid.y(goal) + ")";
        return switch (map.unitOrder(unit)) {
            case FORTIFY -> "Fortified (+" + world.rules().fortifyDefensePercent() + "% defence)";
            case SENTRY -> "On sentry";
            case GO_TO -> "Going to" + where;
            case ROUTE -> (world.unitOrderJob(unit) == Job.RAILROAD.stored() ? "Building a railroad to" : "Building a road to")
                    + where;
            case RAID -> "Raiding";
            case ASSAULT -> "Attacking" + where;
            case FERRY -> "Ferrying troops to" + where;
            case ESCORT -> "Escorting to" + where;
            case INTERCEPT -> "On air superiority mission";
            case HUNT -> "Clearing the barbarian camp at" + where;
            case COLONIZE -> "Carrying settlers to" + where;
            case NONE -> null;
        };
    }

    /** Очки движения для показа: в мире они мелкие, игроку — целые с дробью («1», «2/3», «1 1/3»). */
    private String moves(int small) {
        int scale = map.moveScale();
        int whole = small / scale;
        int rest = small % scale;
        return rest == 0 ? Integer.toString(whole) : (whole > 0 ? whole + " " : "") + rest + "/" + scale;
    }

    /** Строки для панели сведений Civ3: выбранный юнит или режим, клетка под курсором, ход и игрок. */
    private String[] infoLines(String tile) {
        boolean russian = panel.isRussian();
        java.util.List<String> lines = new java.util.ArrayList<>();
        if (mode == Hud.Mode.PLAY && map.unitExists(selectedUnit)) {
            var def = map.unitDef(selectedUnit);
            // У гражданского юнита нет ни здоровья, ни уровня опыта, который бы что-то значил.
            boolean combat = map.unitMaxHitPoints(selectedUnit) > 0;
            String level = combat ? map.unitLevelName(selectedUnit) : "";
            lines.add((level.isEmpty() ? "" : level + " ") + Civ3UnitRenderer.displayName(def.id())
                    + foreignNation(selectedUnit) + "  "
                    + def.attack() + "." + def.defense() + "." + def.moves());
            lines.add("Moves " + moves(map.unitMoves(selectedUnit)) + "/" + def.moves() + (combat ? "   HP "
                    + map.unitHitPoints(selectedUnit) + "/" + map.unitMaxHitPoints(selectedUnit) : ""));
            // Над соседним врагом — шансы нападения, иначе рельеф под юнитом.
            double chance = hovered == null ? -1 : CombatRules.winChance(world, selectedUnit, grid.indexOf(hovered));
            Job job = map.unitJob(selectedUnit);
            String order = orderName(selectedUnit);
            lines.add(chance >= 0 ? "Attack: " + Math.round(100 * chance) + "% to win"
                    : job != null ? jobName(job) + " (" + WorkRules.turnsLeft(world, map.unitTile(selectedUnit), job) + ")"
                    : order != null ? order
                    : map.terrainAt(map.unitTile(selectedUnit)).name());
            if (job != null && order != null) {
                lines.add(order);
            }
        } else {
            lines.add(switch (mode) {
                case PLAY -> russian ? "Юнит не выбран" : "No unit selected";
                case CITY -> russian ? "Редактор: города" : "Editor: cities";
                case UNIT -> russian ? "Редактор: юниты" : "Editor: units";
            });
            if (hovered != null) {
                int tileIndex = grid.indexOf(hovered);
                lines.add(map.terrainAt(tileIndex).name() + "  " + map.tileFood(tileIndex) + "/"
                        + map.tileShields(tileIndex) + "/" + map.tileCommerce(tileIndex));
                if (map.resourceAt(tileIndex) != null) {
                    lines.add(map.resourceAt(tileIndex).name());
                }
            }
        }
        // Что изучается и сколько ходов осталось — всегда, если строк юнита не четыре.
        if (world.playerCount() > 0 && !map.techs().isEmpty() && lines.size() < 4) {
            lines.add(map.playerResearch(activePlayer) == MapSnapshot.NONE ? "Research: nothing"
                    : "Research: " + researchLabel());
        }
        boolean points = map.victory().has(dev.game4x.core.data.VictoryParams.Mode.VICTORY_POINTS);
        if (points && world.playerCount() > 0 && lines.size() < 4) {
            lines.add("Victory points: " + map.playerPoints(activePlayer) + "/" + map.victory().pointLimit());
        }
        while (lines.size() < 4) {
            lines.add("");
        }
        lines.add(world.playerCount() == 0 ? "turn " + world.turn()
                : map.playerName(activePlayer) + "  ·  turn " + world.turn()
                        + (map.turnsLeft() >= 0 ? "/" + map.victory().turnLimit() : "") + "  ·  "
                        + map.playerGold(activePlayer) + " gold (+" + map.playerIncome(activePlayer) + ")");
        return lines.toArray(new String[0]);
    }

    private void pressButton(int button) {
        sounds.ui(SoundPlayer.CLICK);
        switch (button) {
            case Hud.BUTTON_PLAY -> mode = Hud.Mode.PLAY;
            case Hud.BUTTON_CITY -> mode = Hud.Mode.CITY;
            case Hud.BUTTON_UNIT -> {
                mode = Hud.Mode.UNIT;
                openUnitMenu();
            }
            case Hud.BUTTON_PLAYER -> openPlayerMenu();
            case Hud.BUTTON_RESEARCH -> openResearchMenu();
            case Hud.BUTTON_END_TURN -> endTurn();
            default -> {
            }
        }
        if (mode != Hud.Mode.PLAY) {
            openCity = World.NONE;
            path = new int[0];
        }
    }

    /** Список типов юнитов под кнопкой «Unit»: какого ставит редактор. */
    private void openUnitMenu() {
        // Безымянные записи правил Civ3 (копии типов для второй роли ИИ) в список не идут.
        java.util.List<String> items = new java.util.ArrayList<>();
        int[] types = new int[world.unitTypes().size()];
        int current = -1;
        for (int type = 0; type < types.length; type++) {
            String id = world.unitTypes().get(type).id();
            if (id.matches("unit_[0-9]+")) {
                continue;
            }
            current = type == unitTypeToPlace ? items.size() : current;
            types[items.size()] = type;
            items.add(Civ3UnitRenderer.displayName(id));
        }
        unitMenuTypes = types;
        if (!items.isEmpty()) {
            hud.openMenu(Hud.BUTTON_UNIT, items.toArray(new String[0]), null, current);
        }
    }

    /** Список игроков под кнопкой «Player»: за кого сейчас играем. */
    private void openPlayerMenu() {
        String[] items = new String[world.playerCount()];
        Color[] colors = new Color[items.length];
        for (int player = 0; player < items.length; player++) {
            items[player] = map.playerName(player);
            colors[player] = PLAYER_COLORS[player % PLAYER_COLORS.length];
        }
        if (items.length > 0) {
            hud.openMenu(Hud.BUTTON_PLAYER, items, colors, activePlayer);
        }
    }

    /** Подпись кнопки науки: что изучает активный игрок и через сколько ходов изучит. */
    private String researchLabel() {
        if (world.playerCount() == 0 || map.techs().isEmpty()) {
            return "No science";
        }
        int tech = map.playerResearch(activePlayer);
        return tech == MapSnapshot.NONE ? "Research..." : map.techs().get(tech).name() + " ("
                + map.playerResearchTurns(activePlayer) + ")";
    }

    /** Список технологий, открытых активному игроку для изучения, с числом ходов на каждую. */
    private void openResearchMenu() {
        if (world.playerCount() == 0) {
            return;
        }
        java.util.List<String> items = new java.util.ArrayList<>();
        int[] techs = new int[map.techs().size()];
        int current = -1;
        for (int tech = 0; tech < techs.length; tech++) {
            if (!map.playerCanResearch(activePlayer, tech)) {
                continue;
            }
            current = tech == map.playerResearch(activePlayer) ? items.size() : current;
            techs[items.size()] = tech;
            items.add(map.techs().get(tech).name() + " (" + map.techTurns(activePlayer, tech) + ")");
        }
        researchMenuTechs = techs;
        if (items.isEmpty()) {
            panel.showNote("Nothing left to research");
        } else {
            hud.openMenu(Hud.BUTTON_RESEARCH, items.toArray(new String[0]), null, current);
        }
    }

    /** Активный игрок отдаёт науке на {@code step} процентов торговли больше или меньше. */
    private void changeScienceRate(int step) {
        if (world.playerCount() == 0) {
            return;
        }
        int city = openCity;
        ResearchRules.setScienceRate(world, activePlayer, world.playerScienceRate(activePlayer) + step);
        refresh();
        openCity = city;
        panel.showNote("Science " + world.playerScienceRate(activePlayer) + "%, taxes "
                + (100 - world.playerScienceRate(activePlayer) - world.playerLuxuryRate(activePlayer)) + "%");
    }

    private void chooseMenuItem(int button, int item) {
        sounds.ui(SoundPlayer.CLICK);
        if (button == Hud.BUTTON_RESEARCH) {
            int unit = selectedUnit;
            ResearchRules.setResearch(world, activePlayer, researchMenuTechs[item]);
            refresh();
            selectedUnit = unit;
        } else if (button == Hud.BUTTON_UNIT) {
            unitTypeToPlace = unitMenuTypes[item];
        } else if (button == Hud.BUTTON_PLAYER) {
            setActivePlayer(item);
        }
    }

    private void setActivePlayer(int player) {
        activePlayer = player;
        selectedUnit = World.NONE;
        // Туман у каждого игрока свой.
        refresh();
    }

    private void cycleUnitType(int step) {
        if (!world.unitTypes().isEmpty()) {
            unitTypeToPlace = Math.floorMod(unitTypeToPlace + step, world.unitTypes().size());
        }
    }

    /** Щелчок по клетке карты: что он значит, зависит от режима. */
    /**
     * Щелчок по клетке. В игре город открывается двойным щелчком, а одиночный по клетке с городом
     * действует как по любой другой — выбирает юнита. Одиночный щелчок по городу выполняется с
     * задержкой: иначе двойной успел бы сменить выбранного юнита, прежде чем открыть город.
     */
    private void clickTile(int tile) {
        if (animator.busy()) {
            return;
        }
        if (targeting != TARGET_NONE && mode == Hud.Mode.PLAY && world.unitExists(selectedUnit)) {
            // Игрок указал цель приказа.
            int kind = targeting;
            if (kind == TARGET_BOMBARD && !canStrike(selectedUnit, tile) || kind == TARGET_REBASE
                    && AirRules.canRebase(world, selectedUnit, tile) != AirRules.Rebase.OK) {
                // Как в оригинале: по клетке без цели не стреляют — щелчок ничего не делает, цель ждём дальше.
                return;
            }
            targeting = TARGET_NONE;
            pendingCityClick = World.NONE;
            if (world.unitTile(selectedUnit) == tile && kind == TARGET_GOTO) {
                path = new int[0];
                targetStack = new int[0];
            } else if ((kind == TARGET_GOTO || kind == TARGET_REBASE) && targetStack.length > 1) {
                moveStack(tile);
            } else if (kind == TARGET_GOTO || kind == TARGET_REBASE) {
                targetStack = new int[0];
                moveSelected(tile);
            } else if (kind == TARGET_BOMBARD) {
                bombardWithSelected(tile);
            } else {
                routeWithSelected(tile, targetJob);
            }
            return;
        }
        if (mode == Hud.Mode.PLAY && openCity == World.NONE && world.cityAt(tile) != World.NONE
                && map.visible(viewer(), tile)) {
            if (pendingCityClick == tile) {
                pendingCityClick = World.NONE;
                sounds.ui(SoundPlayer.CITY);
                openCity = world.cityAt(tile);
                selectedUnit = World.NONE;
                path = new int[0];
            } else {
                pendingCityClick = tile;
                pendingCityClickAt = time;
            }
            return;
        }
        pendingCityClick = World.NONE;
        singleClick(tile);
    }

    private void singleClick(int tile) {
        switch (mode) {
            case CITY -> foundCity(tile);
            case UNIT -> placeUnit(tile);
            case PLAY -> {
                if (openCity != World.NONE) {
                    clickInCity(tile);
                } else if (hasOwnUnits(tile)) {
                    selectUnitAt(tile);
                }
                // Щелчок по любой другой клетке юнита никуда не ведёт: слишком легко увести его
                // случайно. Идти — командой «Go to» (G) с указанием цели или цифровым блоком.
            }
        }
    }

    private boolean hasOwnUnits(int tile) {
        int first = world.firstUnitAt(tile);
        return first != World.NONE && world.unitOwner(first) == activePlayer;
    }


    /**
     * Выбирает юнита активного игрока на клетке; повторный щелчок перебирает стопку. Сходивших, как в оригинале, не
     * выбрать: если в стопке ходить больше некому, выбор остаётся прежним, а над клеткой — уведомление.
     */
    private void selectUnitAt(int tile) {
        int start = world.unitExists(selectedUnit) && world.unitTile(selectedUnit) == tile
                ? world.nextUnit(selectedUnit) : world.firstUnitAt(tile);
        int found = World.NONE;
        for (int pass = 0; pass < 2 && found == World.NONE; pass++) {
            for (int unit = pass == 0 ? start : world.firstUnitAt(tile); unit != World.NONE; unit = world.nextUnit(unit)) {
                if (world.unitOwner(unit) == activePlayer && world.unitMoves(unit) > 0) {
                    found = unit;
                    break;
                }
            }
        }
        if (found == World.NONE) {
            tileNotes.show(tile, NOTE_SPENT);
            return;
        }
        if (found != selectedUnit) {
            sounds.ui(SoundPlayer.SELECT);
        }
        selectedUnit = found;
        path = new int[0];
    }

    private void selectNextUnit() {
        if (world.playerCount() == 0 || animator.busy()) {
            return;
        }
        openCity = World.NONE;
        selectedUnit = UnitRules.nextUnitToMove(world, activePlayer, selectedUnit);
        path = new int[0];
        if (selectedUnit != World.NONE) {
            lookAt(grid.posAt(world.unitTile(selectedUnit)));
        } else {
            panel.showNote(panel.isRussian() ? "Все юниты игрока уже сходили: Enter — конец хода"
                    : "All units have moved: Enter ends the turn");
        }
    }

    /** Ведёт выбранного юнита к клетке, насколько хватит хода; при отказе объясняет, почему. */
    private void moveSelected(int tile) {
        int[] holders = cityHolders();
        int ruins = world.ruinCount();
        int ships = world.spaceshipLossCount();
        moveSelectedUnit(tile);
        // Советник докладывает о взятом городе, когда бой за него доигран.
        whenShown(() -> {
            announceCaptures(holders);
            announceRuins(ruins);
            announceSpaceships(ships);
        });
    }

    /** Кто владел каждым городом до действия игрока: пары «клетка, владелец». */
    private int[] cityHolders() {
        int[] holders = new int[world.cityCount() * 2];
        for (int city = 0; city < world.cityCount(); city++) {
            holders[city * 2] = world.cityTile(city);
            holders[city * 2 + 1] = world.cityOwner(city);
        }
        return holders;
    }

    /**
     * Города, которые активный игрок только что взял: как в оригинале, военный советник докладывает о
     * победе и добыче и спрашивает, оставить город или снести; если в оставленном городе сопротивляются —
     * докладывает и об этом. Кто сопротивляется, решается тут же ({@code OccupationRules.settle}).
     */
    private void announceCaptures(int[] holders) {
        for (int i = 0; i < holders.length; i += 2) {
            int tile = holders[i];
            int city = world.cityAt(tile);
            if (city == World.NONE || holders[i + 1] == activePlayer || world.cityOwner(city) != activePlayer) {
                continue;
            }
            int resisters = dev.game4x.core.rules.OccupationRules.settle(world, city, combatRandom);
            String name = world.cityName(city);
            int loot = world.cityLoot(city);
            refresh();
            PopupWindow.Answer answer = (closed, ok) -> {
                int taken = world.cityAt(tile);
                if (taken == World.NONE || world.cityOwner(taken) != activePlayer) {
                    return;
                }
                if (ok && closed.item() == 1) {
                    CityRules.raze(world, taken);
                    refresh();
                    panel.showNote(name + " is razed");
                } else if (resisters > 0) {
                    showScriptPopup("RESISTERS", (shown, fine) -> { }, "RULER_TITLE0=" + rulerTitle(),
                            "NUM0=" + resisters, "CITY1=" + name);
                }
            };
            if (!showScriptPopup("WE_CAPTURE_CITY_GOLD", answer, "RULER_TITLE0=" + rulerTitle(), "CITY1=" + name,
                    "NUM0=" + loot)) {
                panel.showNote("Captured " + name + ": " + loot + " gold" + (resisters > 0 ? ", " + resisters
                        + (resisters == 1 ? " resister" : " resisters") : ""));
            }
        }
    }

    /**
     * Выбранный стрелок обстреливает клетку. Итог, как в оригинале, — строкой над клеткой цели (тексты записей
     * {@code script.txt}: {@code BOMBARDFAILED}, {@code UNITBOMBARDSUCEEDED}, {@code BOMBARDSUCCEEDED}).
     */
    private void bombardWithSelected(int tile) {
        int unit = selectedUnit;
        String type = world.unitDef(unit).id();
        if (world.unitAir(unit)) {
            bombWithSelected(tile);
            return;
        }
        dev.game4x.core.rules.BombardRules.Result result = new dev.game4x.core.rules.BombardRules.Result();
        int owner = world.unitOwner(unit);
        int from = world.unitTile(unit);
        dev.game4x.core.rules.BombardRules.Bombard verdict =
                dev.game4x.core.rules.BombardRules.bombard(world, unit, tile, combatRandom, result);
        if (verdict != dev.game4x.core.rules.BombardRules.Bombard.OK) {
            panel.showError(switch (verdict) {
                case NO_MOVES -> "This unit has already moved";
                case TOO_FAR -> "Out of range: " + Civ3UnitRenderer.displayName(type) + " reaches "
                        + world.unitDef(unit).bombardRange() + (world.unitDef(unit).bombardRange() == 1 ? " tile" : " tiles");
                case NO_TARGET -> "Nothing to bombard there";
                case ALLY -> "We cannot bombard our allies";
                case FROM_SHIP -> "This unit cannot bombard from a ship";
                default -> "This unit cannot bombard";
            });
            return;
        }
        if (!animator.bombard(unit, type, owner, from, tile, world.unitExists(unit))) {
            sounds.play(unitSprites.sound(type, Civ3UnitArt.ATTACK));
        }
        refresh();
        String note = result.unitsKilled > 0 ? "Bombardment successful! Enemy units destroyed."
                : result.unitHits > 0 ? "Artillery bombardment successful! Enemy units injured."
                : result.improvements + result.buildings > 0 ? "Artillery bombardment successful! Improvements destroyed."
                : result.citizens > 0 ? "Artillery bombardment successful! Citizens killed."
                : "Artillery bombardment failed.";
        // Итог — когда залп доигран.
        whenShown(() -> {
            tileNotes.show(tile, note);
            panel.showNote(Civ3UnitRenderer.displayName(type) + ": " + note);
        });
        if (result.spent || !world.unitExists(selectedUnit)) {
            selectedUnit = UnitRules.nextUnitToMove(world, activePlayer, World.NONE);
        } else {
            selectedUnit = UnitRules.nextUnitToMove(world, activePlayer, unit);
        }
    }

    /** Может ли юнит сейчас ударить по клетке: самолёт — бомбить, стрелок — обстрелять. */
    private boolean canStrike(int unit, int tile) {
        return (world.unitAir(unit) ? AirRules.canBomb(world, unit, tile)
                : dev.game4x.core.rules.BombardRules.canBombard(world, unit, tile))
                == dev.game4x.core.rules.BombardRules.Bombard.OK;
    }

    private void showPendingNote() {
        if (pendingNote != null && !animator.busy()) {
            tileNotes.show(pendingNoteTile, pendingNote);
            pendingNote = null;
        }
    }

    /** На сколько клеток юнит достаёт обстрелом: самолёт — радиус действия, прочие — дальность обстрела. */
    private int bombReach(int unit) {
        return world.unitAir(unit) ? world.unitDef(unit).range() : world.unitDef(unit).bombardRange();
    }

    /**
     * Выбранный самолёт летит бомбить клетку. Итог — строкой над клеткой цели, тексты — записи {@code script.txt}:
     * {@code AIRINTERCEPTED}, {@code AIRINTERCEPTORDESTROYED}, {@code AIRSAMINTERCEPTED}, {@code AIRFLAKINTERCEPTED},
     * {@code UNITBOMBSUCEEDED}, {@code BOMBSUCCEEDED}, {@code BOMBFAILED}.
     */
    private void bombWithSelected(int tile) {
        int unit = selectedUnit;
        String type = world.unitDef(unit).id();
        AirRules.Sortie sortie = new AirRules.Sortie();
        int owner = world.unitOwner(unit);
        int base = world.unitTile(unit);
        int fullHp = world.unitMaxHitPoints(unit);
        // Кто перехватит, известно до вылета; после боя погибшего в мире уже нет.
        int fighter = AirRules.interceptor(world, owner, tile);
        String fighterType = fighter == World.NONE ? null : world.unitDef(fighter).id();
        int fighterOwner = fighter == World.NONE ? 0 : world.unitOwner(fighter);
        int fighterFullHp = fighter == World.NONE ? 1 : world.unitMaxHitPoints(fighter);
        dev.game4x.core.rules.BombardRules.Bombard verdict = AirRules.bomb(world, unit, tile, combatRandom, sortie);
        if (verdict != dev.game4x.core.rules.BombardRules.Bombard.OK) {
            panel.showError(switch (verdict) {
                case NO_MOVES -> "This unit has already flown this turn";
                case TOO_FAR -> "Out of range: " + Civ3UnitRenderer.displayName(type) + " reaches "
                        + world.unitDef(unit).range() + " tiles";
                case NO_TARGET -> "Nothing to bomb there";
                case ALLY -> "We cannot bomb our allies";
                default -> "This unit cannot fly bombing missions";
            });
            return;
        }
        animator.sortie(unit, type, owner, base, tile, fullHp, sortie, world.unitExists(unit), fighterType,
                fighterOwner, fighterFullHp);
        refresh();
        dev.game4x.core.rules.BombardRules.Result result = sortie.strike;
        String note = switch (sortie.stopped) {
            case AirRules.Sortie.INTERCEPTOR -> sortie.shotDown ? "We were shot down by an enemy interceptor!"
                    : "We shot down an enemy interceptor!";
            case AirRules.Sortie.BATTERY -> sortie.shotDown ? "We were shot down by an enemy SAM!"
                    : "Our bombing run failed.";
            case AirRules.Sortie.FLAK -> "We were shot down by enemy anti-aircraft!";
            default -> result.unitsKilled > 0 ? "Bombing run successful! Enemy units destroyed."
                    : result.unitHits > 0 ? "Bombing run successful! Enemy units injured."
                    : result.improvements + result.buildings > 0 ? "Bombing run successful--improvements destroyed."
                    : result.citizens > 0 ? "Bombing run successful! Citizens killed."
                    : "Our bombing run failed.";
        };
        // Итог над клеткой — когда сцена вылета доиграна.
        pendingNoteTile = tile;
        pendingNote = note;
        whenShown(() -> panel.showNote(Civ3UnitRenderer.displayName(type) + ": " + note));
        selectedUnit = UnitRules.nextUnitToMove(world, activePlayer, world.unitExists(unit) ? unit : World.NONE);
    }

    /**
     * Что ИИ рассказывает игроку о своих ударах по его клеткам: строка над клеткой, как в оригинале
     * ({@code THEIRUNITBOMBSUCEEDED}, {@code THEIRBOMBFAILED}, {@code AIRINTERCEPTSUCCESS},
     * {@code AIRINTERCEPTFAILURE}, {@code THEIRUNITBOMBARDSUCEEDED}, {@code THEIRBOMBARDFAILED}).
     */
    private final dev.game4x.core.ai.MilitaryTrace strikesOnUs = new dev.game4x.core.ai.MilitaryTrace() {
        private boolean ours(int player, int tile) {
            if (player == activePlayer || "all".equals(System.getProperty("s4x.ai"))) {
                return false;
            }
            int first = world.firstUnitAt(tile);
            int city = world.cityAt(tile);
            return first != World.NONE && world.unitOwner(first) == activePlayer
                    || city != World.NONE && world.cityOwner(city) == activePlayer
                    || world.tileOwner(tile) == activePlayer;
        }

        /** Последний вылет или залп ИИ показан сценой: его итог над клеткой ждёт её конца. */
        private boolean strikeShown;

        private boolean watched() {
            return !"all".equals(System.getProperty("s4x.ai"));
        }

        /** Сцена, добавленная последней: бьют игрока — показать её клетку, иначе она играется, только если на экране. */
        private void stage(boolean ours, int tile) {
            if (ours) {
                animator.last(tile, null);
            } else {
                animator.background();
            }
        }

        @Override
        public void battle(int attacker, int attackerType, int attackerOwner, int from, int attackerHp,
                           int attackerFullHp, int defender, int defenderType, int defenderOwner, int tile,
                           int defenderHp, int defenderFullHp, CombatRules.Rounds rounds, boolean won,
                           boolean advanced) {
            if (!watched()) {
                return;
            }
            // Где оба стоят после боя; вход победителя на клетку и отступление покажет сама сцена боя.
            int attackerEnd = world.unitExists(attacker) ? world.unitTile(attacker) : -1;
            int defenderEnd = world.unitExists(defender) ? world.unitTile(defender) : -1;
            if (attackerEnd >= 0 && attackerEnd != from) {
                animator.unstep(attacker, from, attackerEnd);
            }
            if (defenderEnd >= 0 && defenderEnd != tile) {
                animator.unstep(defender, tile, defenderEnd);
            }
            if (animator.fight(attacker, world.unitTypes().get(attackerType).id(), attackerOwner, from, attackerHp,
                    attackerFullHp, defender, world.unitTypes().get(defenderType).id(), defenderOwner, tile,
                    defenderHp, defenderFullHp, rounds, won, advanced,
                    rounds.retreated() != CombatRules.Rounds.NOBODY, attackerEnd, defenderEnd)) {
                // Бои, в которых бьют игрока, показываются всегда; чужие между собой — если идут на экране.
                stage(defenderOwner == activePlayer, tile);
            }
        }

        @Override
        public void sortie(int plane, int type, int owner, int base, int target, int fullHp, AirRules.Sortie sortie,
                           boolean returns, int fighterType, int fighterOwner, int fighterFullHp) {
            strikeShown = watched() && animator.sortie(plane, world.unitTypes().get(type).id(), owner,
                    base, target, fullHp, sortie, returns,
                    fighterType == World.NONE ? null : world.unitTypes().get(fighterType).id(),
                    Math.max(0, fighterOwner), Math.max(1, fighterFullHp));
            if (strikeShown) {
                stage(ours(owner, target), target);
            }
        }

        @Override
        public void volley(int unit, int type, int owner, int from, int tile, boolean survives) {
            strikeShown = watched() && animator.bombard(unit, world.unitTypes().get(type).id(), owner, from, tile,
                    survives);
            if (strikeShown) {
                stage(ours(owner, tile), tile);
            }
        }

        /** Итог удара над клеткой — когда его сцена доиграна; без сцены — когда доиграны все. */
        private void report(int tile, String note) {
            if (strikeShown) {
                animator.last(tile, () -> tileNotes.show(tile, note));
            } else {
                whenShown(() -> tileNotes.show(tile, note));
            }
        }

        @Override
        public void bombed(int player, int type, int tile, int stopped, boolean shotDown, boolean interceptorLost,
                           int hits, int kills) {
            if (ours(player, tile)) {
                report(tile, stopped == AirRules.Sortie.INTERCEPTOR
                        ? (interceptorLost ? "Our interceptor was shot down!" : "We intercepted an enemy!")
                        : shotDown ? "We shot down an enemy bomber!"
                        : hits > 0 ? "Enemy bombing run successful. Our units injured." : "Their bombing run failed.");
            }
            strikeShown = false;
        }

        @Override
        public void bombarded(int player, int type, int tile, int hits, int kills) {
            if (ours(player, tile)) {
                report(tile, hits > 0 ? "Enemy artillery bombardment successful. Our units injured."
                        : "Enemy artillery bombardment failed.");
            }
            strikeShown = false;
        }
    };

    /**
     * Перемещения юнитов за конец хода (ход ИИ и варваров, приказы «идти» своих юнитов): ядро сообщает о
     * каждом шаге, сцены из них складывает {@link UnitAnimator#step}.
     */
    private final dev.game4x.core.view.WorldEvents unitMoves = new dev.game4x.core.view.WorldEvents() {
        // Щиты за вырубку леса — над клеткой, как в оригинале, когда сцены хода доиграны.
        @Override
        public void coverCleared(int tile, int player, int city, int shields) {
            if (player == activePlayer && city != World.NONE) {
                String note = String.format(NOTE_CLEARED, shields, world.cityName(city));
                whenShown(() -> tileNotes.show(tile, note));
            }
        }

        // Болезнь — над городом или клеткой юнита, когда сцены хода доиграны.
        @Override
        public void diseaseStruck(int city) {
            if (world.cityOwner(city) == activePlayer) {
                int tile = world.cityTile(city);
                String note = String.format(NOTE_DISEASE, world.cityName(city));
                whenShown(() -> tileNotes.show(tile, note));
            }
        }

        @Override
        public void unitDiseased(int unit) {
            if (world.unitOwner(unit) == activePlayer) {
                int tile = world.unitTile(unit);
                String note = String.format(NOTE_UNIT_DISEASE,
                        Civ3UnitRenderer.displayName(world.unitDef(unit).id()));
                whenShown(() -> tileNotes.show(tile, note));
            }
        }

        @Override
        public void unitMoved(int unit, int from, int to) {
            String type = world.unitDef(unit).id();
            int owner = world.unitOwner(unit);
            // Самолёт перелетает без сцены, как в оригинале; несоседние клетки — тоже не шаг.
            boolean walk = !world.unitAir(unit) && grid.distance(from, to) == 1;
            // Груз в море едет на корабле, а не идёт сам.
            boolean riding = world.unitCarrier(unit) != World.NONE && world.map().isWater(to);
            animator.step(unit, type, owner, from, to, walk, riding);
            if (world.unitDef(unit).capacity() > 0) {
                // Корабль пришёл с грузом (груз переставлен раньше него): груз не шёл, его везли.
                for (int other = world.firstUnitAt(to); other != World.NONE; other = world.nextUnit(other)) {
                    if (world.unitCarrier(other) == unit) {
                        animator.unstep(other, from, to);
                        animator.step(other, world.unitDef(other).id(), world.unitOwner(other), from, to, false, true);
                    }
                }
            }
        }
    };

    /**
     * Города, разрушенные с указанного счёта руин: как в оригинале, довольный военный советник докладывает о
     * городе, который разрушили мы (город в одного жителя захвата не переживает), сердитый — о нашем городе,
     * который враг разрушил при взятии ({@code THEY_DESTROY_CITY_GOLD}) или снёс, взяв ({@code THEY_RAZE_CITY_GOLD}).
     */
    private void announceRuins(int before) {
        for (int ruin = before; ruin < world.ruinCount(); ruin++) {
            int by = world.ruinBy(ruin);
            String name = world.ruinName(ruin);
            int loot = world.ruinLoot(ruin);
            boolean shown = true;
            if (by == activePlayer && world.ruinKind(ruin) == World.RUIN_DESTROYED) {
                shown = showScriptPopup("WE_DESTROY_CITY_GOLD", (closed, ok) -> { }, "RULER_TITLE0=" + rulerTitle(),
                        "CITY1=" + name, "NUM0=" + loot);
            } else if (world.ruinVictim(ruin) == activePlayer && by != World.NONE && by != activePlayer) {
                shown = showScriptPopup(world.ruinKind(ruin) == World.RUIN_RAZED ? "THEY_RAZE_CITY_GOLD"
                                : "THEY_DESTROY_CITY_GOLD", (closed, ok) -> { }, "RULER_TITLE0=" + rulerTitle(),
                        "CITY1=" + name, "CIVNOUN2=" + civWord(by, 0, map.playerName(by)), "NUM0=" + loot);
            }
            if (!shown) {
                panel.showNote(name + " is destroyed");
            }
        }
    }

    /**
     * Погибшие с указанного счёта космические корабли: как в оригинале, довольный научный советник докладывает о
     * корабле, который погубили мы ({@code #DESTROYEDSPACESHIP}), сердитый — о нашем ({@code #LOSTSPACESHIP}).
     */
    private void announceSpaceships(int before) {
        for (int loss = before; loss < world.spaceshipLossCount(); loss++) {
            int victim = world.spaceshipLossVictim(loss);
            int by = world.spaceshipLossBy(loss);
            if (by == activePlayer && victim != activePlayer) {
                String adjective = civWord(victim, 2, map.playerName(victim));
                if (!showScriptPopup("DESTROYEDSPACESHIP", (closed, ok) -> { }, "CIVADJ0=" + adjective)) {
                    popups.show(Popup.text("We have destroyed the " + adjective + " spaceship!")
                            .advisor(Popup.SCIENCE, Popup.HAPPY));
                }
            } else if (victim == activePlayer && by != World.NONE && by != activePlayer) {
                String nation = civWord(by, 0, map.playerName(by));
                if (!showScriptPopup("LOSTSPACESHIP", (closed, ok) -> { }, "CIVNOUN0=" + nation)) {
                    popups.show(Popup.text("The " + nation + " have destroyed our spaceship!")
                            .advisor(Popup.SCIENCE, Popup.ANGRY));
                }
            }
        }
    }

    /**
     * Слова цивилизаций для сообщений советников по id: народ, титул правителя, прилагательное
     * ({@code Civ3Scenario.civWords}); знание клиента, из правил Civ3.
     */
    private Map<String, String[]> civWords = Map.of();
    /** Ключ записи цивилопедии по id цивилизации: по нему находятся портреты правителя. */
    private Map<String, String> civPediaKeys = Map.of();
    /** Номер записи цивилизации в правилах по её id: блок её реплик в {@code Text/diplomacy.txt}. */
    private Map<String, Integer> civNumbers = Map.of();

    private String civWord(int player, int index, String fallback) {
        dev.game4x.core.data.CivDef civ = player < world.playerCount() ? world.playerCiv(player) : null;
        String[] words = civ == null ? null : civWords.get(civ.id());
        return words == null || index >= words.length || words[index].isEmpty() ? fallback : words[index];
    }

    /** Как советники обращаются к игроку: титул правителя его цивилизации. */
    private String rulerTitle() {
        return civWord(activePlayer, 1, "Sire");
    }

    /** С кем игрок {@code player} воюет: бит на державу (варвары не в счёт — с ними война всегда). */
    private long warsOf(int player) {
        long wars = 0;
        for (int other = 0; other < world.playerCount() && other < Long.SIZE; other++) {
            wars |= other != player && world.atWar(player, other) ? 1L << other : 0;
        }
        return wars;
    }

    /**
     * Кто за конец хода объявил войну активному игроку: окно оригинала {@code #SUMMARY_THEY_DECLARE_WAR_ON_US}
     * на каждого (без {@code script.txt} — простое окно с той же строкой).
     *
     * @param before с кем игрок воевал до конца хода ({@link #warsOf})
     */
    private void announceWars(long before) {
        long started = warsOf(activePlayer) & ~before;
        for (int other = 0; other < world.playerCount() && other < Long.SIZE; other++) {
            if ((started >>> other & 1) == 0) {
                continue;
            }
            String nation = civWord(other, 0, map.playerName(other));
            if (!showScriptPopup("SUMMARY_THEY_DECLARE_WAR_ON_US", (closed, ok) -> { }, "CIVNOUN0=" + nation)) {
                popups.show(Popup.text("The " + nation + " declared war on us!").advisor(Popup.FOREIGN, Popup.ANGRY));
            }
        }
    }

    /**
     * Что за ход стало с городами активного игрока: как в оригинале, сердитый военный советник докладывает о
     * взятом врагом городе и украденном золоте или о городе, который сам ушёл к сопернику; довольный — о
     * городе, перешедшем к нам (его можно не принять: тогда он возвращается прежнему владельцу).
     *
     * @param holders кто владел городами до конца хода ({@link #cityHolders})
     */
    private void announceTurnCaptures(int[] holders) {
        for (int i = 0; i < holders.length; i += 2) {
            int tile = holders[i];
            int before = holders[i + 1];
            int city = world.cityAt(tile);
            if (city == World.NONE || world.cityOwner(city) == before) {
                continue;
            }
            int owner = world.cityOwner(city);
            String name = world.cityName(city);
            if (before == activePlayer) {
                String nation = civWord(owner, 0, map.playerName(owner));
                boolean shown = world.cityConquered(city)
                        ? showScriptPopup("THEY_CAPTURE_CITY_GOLD", (closed, ok) -> { }, "RULER_TITLE0=" + rulerTitle(),
                                "CITY1=" + name, "CIVNOUN2=" + nation, "NUM0=" + world.cityLoot(city))
                        : showScriptPopup("THEY_CONVERT_CITY", (closed, ok) -> { }, "RULER_TITLE0=" + rulerTitle(),
                                "CITY1=" + name, "CIVNOUN2=" + nation);
                if (!shown) {
                    panel.showNote(name + (world.cityConquered(city) ? " was captured by " : " went over to ") + nation);
                }
            } else if (owner == activePlayer && !world.cityConquered(city)) {
                PopupWindow.Answer answer = (closed, ok) -> {
                    int ours = world.cityAt(tile);
                    if (ok && closed.item() == 1 && ours != World.NONE && world.cityOwner(ours) == activePlayer
                            && before < world.playerCount() && !world.playerDefeated(before)) {
                        // «Rebuff the rebels»: город остаётся у прежнего владельца.
                        CityRules.defect(world, ours, before);
                        refresh();
                        panel.showNote(name + " is returned");
                    }
                };
                if (!showScriptPopup("WE_CONVERT_CITY", answer, "RULER_TITLE0=" + rulerTitle(), "CITY1=" + name)) {
                    panel.showNote(name + " has joined us");
                }
            }
        }
    }

    private void moveSelectedUnit(int tile) {
        int unit = selectedUnit;
        if (world.unitAir(unit)) {
            // Самолёт по карте не ходит: «идти» для него — перелёт на другую базу.
            // Перелёт, как в оригинале, идёт без сцены: самолёт сразу стоит на новой базе.
            dev.game4x.core.rules.AirRules.Rebase verdict = dev.game4x.core.rules.AirRules.rebase(world, unit, tile);
            if (verdict != dev.game4x.core.rules.AirRules.Rebase.OK) {
                panel.showError(switch (verdict) {
                    case NO_BASE -> "Aircraft can only land in our cities, on airfields and on our carriers";
                    case TOO_FAR -> "That base is too far: re-basing reaches " + world.unitDef(unit).rebase() + " tiles";
                    case NO_MOVES -> "This aircraft has already flown this turn";
                    default -> "It is already here";
                });
                return;
            }
            refresh();
            panel.showNote(Civ3UnitRenderer.displayName(world.unitDef(unit).id()) + " re-based");
            selectedUnit = UnitRules.nextUnitToMove(world, activePlayer, unit);
            return;
        }
        if (CombatRules.hasEnemy(world, world.unitOwner(unit), tile)) {
            attackWithSelected(tile);
            return;
        }
        int[] planned = UnitRules.path(world, unit, tile, pathfinder, pathScratch);
        String type = world.unitDef(unit).id();
        if (planned.length == 0) {
            UnitRules.Move verdict = UnitRules.canStand(world, unit, tile);
            panel.showError(verdict == UnitRules.Move.TERRAIN ? "This unit cannot go there"
                    : verdict == UnitRules.Move.FOREIGN ? "This unit cannot enter an enemy city"
                    : "No path there");
            return;
        }
        // Приказ идти: чего не хватило в этом ходу, юнит дойдёт сам в следующие.
        int steps = UnitRules.goTo(world, unit, tile, pathfinder, pathScratch);
        if (steps > 0) {
            animator.move(unit, type, world.unitOwner(unit), java.util.Arrays.copyOf(planned, steps + 1));
        }
        boolean onTheWay = world.unitOrder(unit) == UnitOrder.GO_TO.ordinal();
        if (steps == 0 && !onTheWay) {
            panel.showError("No path there");
            return;
        }
        if (onTheWay) {
            int turns = UnitRules.turnsToReach(world, unit, UnitRules.path(world, unit, tile, pathfinder, pathScratch));
            panel.showNote(Civ3UnitRenderer.displayName(type) + " is on the way: " + Math.max(1, turns - 1)
                    + (turns - 1 > 1 ? " more turns" : " more turn"));
        }
        refresh();
        selectedUnit = unit;
        if (world.unitMoves(unit) <= 0 || onTheWay) {
            // Сходил — как в Civ3, выбор переходит к следующему юниту, которому есть чем ходить.
            selectedUnit = UnitRules.nextUnitToMove(world, activePlayer, unit);
        }
    }

    /** Выбранный юнит тянет улучшение до клетки: идёт к ней и по дороге строит его на каждой клетке. */
    private void routeWithSelected(int tile, Job job) {
        int unit = selectedUnit;
        String type = world.unitDef(unit).id();
        int[] planned = UnitRules.path(world, unit, tile, pathfinder, pathScratch);
        if (planned.length == 0) {
            panel.showError("No path there");
            return;
        }
        WorkRules.Work verdict = UnitRules.route(world, unit, tile, job, pathfinder, pathScratch);
        if (verdict != WorkRules.Work.OK) {
            panel.showError(workError(verdict));
            return;
        }
        // Клетки, где работа не нужна, юнит прошёл сразу: показать этот переход.
        int reached = 0;
        for (int i = 0; i < planned.length; i++) {
            reached = planned[i] == world.unitTile(unit) ? i : reached;
        }
        if (reached > 0) {
            animator.move(unit, type, world.unitOwner(unit), java.util.Arrays.copyOf(planned, reached + 1));
        }
        if (world.unitJob(unit) != 0) {
            sounds.play(unitSprites.sound(type, jobArt(job)));
        }
        refresh();
        panel.showNote(world.unitOrder(unit) == UnitOrder.ROUTE.ordinal()
                ? jobName(job) + " to (" + grid.x(tile) + ", " + grid.y(tile) + "): " + (planned.length) + " tiles"
                : "It is already here");
        selectedUnit = UnitRules.nextUnitToMove(world, activePlayer, unit);
    }

    /** Выбранный юнит нападает на клетку с врагом; итог боя — строкой в панели. */
    private void attackWithSelected(int tile) {
        int unit = selectedUnit;
        CombatRules.Attack verdict = CombatRules.canAttack(world, unit, tile);
        if (verdict != CombatRules.Attack.OK) {
            panel.showError(switch (verdict) {
                case NOT_ADJACENT -> "Move next to the enemy to attack";
                case NO_MOVES -> "The unit has no movement left";
                case CANNOT_ATTACK -> "This unit cannot attack";
                case TERRAIN -> "This unit cannot attack there";
                default -> "Nothing to attack there";
            });
            return;
        }
        String attacker = Civ3UnitRenderer.displayName(world.unitDef(unit).id());
        int defender = CombatRules.defender(world, unit, tile);
        String defended = Civ3UnitRenderer.displayName(world.unitDef(defender).id());
        int chance = (int) Math.round(100 * CombatRules.winChance(world, unit, tile));
        String attackerType = world.unitDef(unit).id();
        String defenderType = world.unitDef(defender).id();
        int attackerTypeIndex = world.unitTypeIndex(unit);
        int defenderTypeIndex = world.unitTypeIndex(defender);
        int attackerOwner = world.unitOwner(unit);
        int defenderOwner = world.unitOwner(defender);
        int from = world.unitTile(unit);
        int attackerHp = world.unitHitPoints(unit);
        int defenderHp = world.unitHitPoints(defender);
        int attackerFullHp = world.unitMaxHitPoints(unit);
        int defenderFullHp = world.unitMaxHitPoints(defender);
        CombatRules.Rounds rounds = new CombatRules.Rounds();
        CombatRules.attack(world, unit, tile, combatRandom, rounds);
        if (rounds.count() == 0 && world.unitExists(unit) && world.unitTile(unit) == tile) {
            // Беззащитных взяли без боя: рабочие в плену, остальные погибли — сцены боя нет.
            refresh();
            panel.showNote(rounds.captured() > 0 ? attacker + " captured " + rounds.captured()
                    + (rounds.captured() == 1 ? " worker" : " workers") : attacker + " destroyed " + defended);
            selectedUnit = world.unitMoves(unit) > 0 ? unit : UnitRules.nextUnitToMove(world, activePlayer, unit);
            return;
        }
        boolean won = world.unitExists(unit) && rounds.retreated() != CombatRules.Rounds.ATTACKER;
        boolean nobodyDied = rounds.retreated() != CombatRules.Rounds.NOBODY;
        if (record != null) {
            // Бой человека — в запись наравне с боями ИИ: счётчики боёв и потерь по типам.
            record.trace().battle(unit, attackerTypeIndex, attackerOwner, from, attackerHp, attackerFullHp, defender,
                    defenderTypeIndex, defenderOwner, tile, defenderHp, defenderFullHp, rounds, won,
                    won && world.unitTile(unit) == tile);
        }
        animator.fight(unit, attackerType, attackerOwner, from, attackerHp, attackerFullHp, defender, defenderType,
                defenderOwner, tile, defenderHp, defenderFullHp, rounds, won, won && world.unitTile(unit) == tile,
                nobodyDied, world.unitExists(unit) ? world.unitTile(unit) : -1,
                world.unitExists(defender) ? world.unitTile(defender) : -1);
        int survivor = won ? unit : defender;
        String promotion = rounds.promoted()
                ? ", promoted to " + world.rules().experience().get(world.unitLevel(survivor)).name() : "";
        String result = rounds.retreated() == CombatRules.Rounds.ATTACKER
                ? attacker + " retreated from " + defended + " (odds were " + chance + "%)"
                : rounds.retreated() == CombatRules.Rounds.DEFENDER
                ? defended + " retreated from " + attacker + " (odds were " + chance + "%)"
                : won ? attacker + " defeated " + defended + " (" + world.unitHitPoints(unit) + "/"
                        + world.unitMaxHitPoints(unit) + " HP left, odds were " + chance + "%" + promotion + ")"
                : attacker + " was lost attacking " + defended + " (odds were " + chance + "%" + promotion + ")";
        refresh();
        // Итог боя объявляется, когда сцена доиграна: иначе строка выдала бы исход заранее.
        fightResult = result;
        fightWon = won;
        selectedUnit = world.unitExists(unit) && world.unitMoves(unit) > 0 ? unit : UnitRules.nextUnitToMove(world, activePlayer, unit);
    }

    /** Укрепившийся играет ролик «укрепиться» со звуком; {@code false} — ролика нет, юнит укрепился без сцены. */
    private boolean fortifyScene(int unit) {
        return animator.perform(unit, world.unitDef(unit).id(), world.unitOwner(unit), world.unitTile(unit),
                Civ3UnitArt.FORTIFY, true);
    }

    private void foundCityWithSelected() {
        boolean russian = panel.isRussian();
        if (!world.unitExists(selectedUnit) || animator.busy()) {
            return;
        }
        if (!world.unitDef(selectedUnit).tags().contains(UnitRules.TAG_FOUNDS_CITY)) {
            panel.showError(russian ? "Этот юнит не умеет основывать города" : "This unit cannot found cities");
            return;
        }
        int tile = world.unitTile(selectedUnit);
        if (UnitRules.canFoundCity(world, selectedUnit) != CityRules.FoundCity.OK) {
            foundCity(tile); // объяснит причину отказа
            return;
        }
        boolean first = world.cityCountOf(activePlayer) == 0;
        // Поселенец играет ролик «строить» и исчезает; город появится, когда ролик доиграет.
        animator.perform(selectedUnit, world.unitDef(selectedUnit).id(), activePlayer, tile, Civ3UnitArt.BUILD,
                false);
        int city = UnitRules.foundCity(world, selectedUnit, null);
        refresh();
        String name = world.cityName(city);
        whenShown(() -> panel.showNote((russian ? "Основан город " : "Founded ") + name));
        selectedUnit = UnitRules.nextUnitToMove(world, activePlayer, World.NONE);
    }

    /** Редактор: ставит юнита выбранного типа, если такой юнит может стоять на клетке. */
    private void placeUnit(int tile) {
        boolean russian = panel.isRussian();
        if (world.playerCount() == 0 || world.unitTypes().isEmpty()) {
            panel.showError(russian ? "На этой карте нет игроков или типов юнитов" : "No players or unit types here");
            return;
        }
        int unit = world.addUnit(unitTypeToPlace, activePlayer, tile);
        animator.forget(unit);
        UnitRules.Move verdict = UnitRules.canStand(world, unit, tile);
        if (verdict != UnitRules.Move.OK) {
            world.removeUnit(unit);
            panel.showError(verdict == UnitRules.Move.TERRAIN
                    ? (russian ? "Этот юнит не может здесь стоять" : "This unit cannot stand here")
                    : (russian ? "Клетка занята чужими" : "The tile is held by someone else"));
            return;
        }
        refresh();
    }

    /** Открытый город начинает строить юнита другого типа. */
    private void chooseProduction(int city, int item) {
        int shown = openCity;
        // Строки списка: типы юнитов, за ними постройки — номер постройки плюс число типов.
        int units = world.unitTypes().size();
        if (item < units ? CityRules.setProduction(world, city, item)
                : BuildingRules.setConstruction(world, city, item - units)) {
            refresh();
            openCity = shown;
        }
    }

    /** Щелчок при открытом экране города: клетка округи — поставить или снять жителя, сам город — расставить заново. */
    private void clickInCity(int tile) {
        int[] area = new int[CityRules.MAX_WORK_AREA];
        int count = map.cityWorkArea(openCity, area);
        boolean inside = false;
        for (int i = 0; i < count; i++) {
            inside |= area[i] == tile;
        }
        if (!inside) {
            // На полноэкранном экране города щелчок мимо округи ничего не значит: закрывает его крестик.
            return;
        }
        int city = openCity;
        if (tile == world.cityTile(city)) {
            CityRules.assignWorkers(world, city);
        } else if (!CityRules.toggleWorker(world, city, tile)) {
            panel.showError(panel.isRussian()
                    ? "Клетку нельзя обрабатывать или свободных жителей нет: сначала снимите жителя с другой клетки"
                    : "The tile cannot be worked or no citizen is free: take one off another tile first");
            return;
        }
        refresh();
        openCity = city;
    }

    private void endTurn() {
        if (scripted) {
            settle();
        }
        if (world.playerCount() == 0 || animator.busy()) {
            return;
        }
        if (!scripted && researchUnchosen()) {
            // Ход не кончается, пока игрок сам не выбрал исследование (заданные свойствами ходы выбор оставляют ядру).
            if (!popups.isOpen()) {
                askResearch(World.NONE);
            }
            return;
        }
        int city = openCity;
        // Не дождавшееся своего часа предложение прошлого хода устарело.
        proposalPending = false;
        tileNotes.clear();
        sounds.ui(SoundPlayer.END_TURN);
        int slotsBefore = world.unitSlots();
        long[] existed = dev.game4x.core.util.Bits.create(slotsBefore);
        for (int unit = 0; unit < slotsBefore; unit++) {
            if (world.unitExists(unit)) {
                dev.game4x.core.util.Bits.set(existed, unit);
            }
        }
        int researched = world.playerResearch(activePlayer);
        int[] holders = cityHolders();
        int ruinsBefore = world.ruinCount();
        int shipsBefore = world.spaceshipLossCount();
        long defeated = 0;
        for (int player = 0; player < world.playerCount() && player < Long.SIZE; player++) {
            defeated |= world.playerDefeated(player) ? 1L << player : 0;
        }
        long defeatedBefore = defeated;
        long warsBefore = warsOf(activePlayer);
        boolean decided = world.winner() != World.NONE;
        // Клетки городов, которые праздновали и до конца хода: о празднике сообщается, когда он начался.
        long[] celebrated = dev.game4x.core.util.Bits.create(grid.tileCount());
        for (int other = 0; other < world.cityCount(); other++) {
            if (dev.game4x.core.rules.MoodRules.celebrating(world, other)) {
                dev.game4x.core.util.Bits.set(celebrated, world.cityTile(other));
            }
        }
        targeting = TARGET_NONE;
        // s4x.ai=on — за остальных игроков ходит ИИ; s4x.ai=all — и за активного тоже (автоигра).
        String ai = System.getProperty("s4x.ai", record != null ? "on" : "off");
        // Человек — активный игрок, если за него не ходит ИИ: с ним ИИ сам не договаривается.
        for (int player = 0; player < world.playerCount(); player++) {
            world.setPlayerHuman(player, player == activePlayer && !"all".equals(ai));
        }
        // Всё, что двигается до конца хода, игрок увидит сценами; в автоигре (s4x.ai=all) сцен нет.
        world.setEvents(events("all".equals(ai) ? null : unitMoves));
        if (!"off".equals(ai)) {
            dev.game4x.core.ai.Reach reach = new dev.game4x.core.ai.Reach(grid);
            for (int player = 0; player < world.playerCount(); player++) {
                if (player != activePlayer || "all".equals(ai)) {
                    // Военный ИИ бросает кубики тем же генератором, что и бои игрока (s4x.combatseed).
                    dev.game4x.core.ai.AiPlayer.playTurn(world, player, pathfinder, pathScratch, reach, combatRandom,
                            militaryTrace());
                }
            }
        }
        // За человека производство выбирают наместники тех городов, где им это поручено.
        if (!"all".equals(ai)) {
            dev.game4x.core.ai.AiPlayer.govern(world, activePlayer);
        }
        // Варвары ходят после игроков; s4x.barbarians=off — их нет: лагеря не появляются.
        boolean barbarians = !"off".equals(System.getProperty("s4x.barbarians", "on"));
        if (barbarians) {
            dev.game4x.core.ai.BarbarianAi.playTurn(world, pathfinder, pathScratch, combatRandom, militaryTrace());
        }
        // Болезни — до конца хода: юнит, простоявший ход, ещё не получил очки движения назад.
        dev.game4x.core.rules.DiseaseRules.endTurn(world, combatRandom);
        UnitRules.endTurn(world, pathfinder, pathScratch);
        if (barbarians) {
            dev.game4x.core.rules.BarbarianRules.endTurn(world, combatRandom);
        }
        // Захваченные города: сопротивление, ассимиляция, переход к сопернику — теми же кубиками.
        dev.game4x.core.rules.OccupationRules.endTurn(world, combatRandom);
        EspionageRules.endTurn(world, combatRandom);
        world.setEvents(events(null));
        if (record != null) {
            // Ход доигран: запись хода и начало следующего, файлы — сразу, чтобы закрытое окно ничего не теряло.
            Optional<String> over = record.turnPlayed();
            recordTitle();
            if (over.isPresent() && !recordEndShown) {
                recordEndShown = true;
                String reason = over.get();
                whenShown(() -> panel.showNote("The AI game of this spec would end here (" + reason
                        + "); the record goes on"));
            }
        }
        if (cityScreenOpen() || advisors.kind() != AdvisorScreen.NONE) {
            // Карты игрок не видит: сцены показывать некому.
            animator.skip();
        }
        boolean learned = researched != World.NONE && world.knows(activePlayer, researched);
        // Построенный юнит мог занять номер погибшего: его взгляд наследовать незачем.
        for (int unit = 0; unit < world.unitSlots(); unit++) {
            if (world.unitExists(unit) && (unit >= slotsBefore || !dev.game4x.core.util.Bits.get(existed, unit))) {
                animator.forget(unit);
            }
        }
        refresh();
        openCity = city;
        selectedUnit = openCity == World.NONE ? UnitRules.nextUnitToMove(world, activePlayer, World.NONE) : World.NONE;
        // Всё о новом ходе — уведомления, окна советников, выбор исследования — после сцен конца хода.
        whenShown(() -> {
            // Города активного игрока: о беспорядках, как в оригинале, сообщается в начале каждого хода,
            // о празднике — когда он начался; уведомление встаёт над самим городом.
            for (int other = 0; other < world.cityCount(); other++) {
                if (world.cityOwner(other) != activePlayer) {
                    continue;
                }
                int tile = world.cityTile(other);
                if (dev.game4x.core.rules.MoodRules.disorder(world, other)) {
                    tileNotes.show(tile, String.format(NOTE_DISORDER, world.cityName(other)));
                } else if (dev.game4x.core.rules.MoodRules.celebrating(world, other)
                        && !dev.game4x.core.util.Bits.get(celebrated, tile)) {
                    tileNotes.show(tile, NOTE_CELEBRATION);
                }
            }
            panel.showNote(learned ? "Turn " + world.turn() + ": learned " + world.techs().get(researched).name()
                    : "Turn " + world.turn());
            // Анархия кончилась: пора выбирать новую форму правления.
            if (GovernmentRules.awaitsChoice(world, activePlayer) && !"all".equals(ai)) {
                chooseGovernment();
            }
            if (learned && researchUnchosen()) {
                // Как в оригинале: изучив технологию, игрок сразу выбирает следующую — если её не дала очередь.
                askResearch(researched);
            }
            if (!"all".equals(ai)) {
                announceWars(warsBefore);
                announceTurnCaptures(holders);
                announceRuins(ruinsBefore);
                announceSpaceships(shipsBefore);
            }
            reportVictory(defeatedBefore, decided);
            if (!"off".equals(ai) && !"all".equals(ai)) {
                // Стол торга — после всех окон и экранов начала хода, а не поверх них ({@link #proposalPending}).
                proposalPending = true;
            }
        });
    }

    /**
     * ИИ сам приходит к игроку с обменом ({@code DealAi.proposal}): сразу стол торга с его сделкой. За ход —
     * не больше одного, первый по номеру игрока.
     */
    private void aiProposal() {
        if (!(diplomacy.available() || procDiplomacy != null) || diplomacy.isOpen()
                || procDiplomacy != null && procDiplomacy.isOpen()) {
            return;
        }
        for (int player = 0; player < world.playerCount(); player++) {
            long[] deal = dev.game4x.core.ai.DealAi.proposal(world, player, activePlayer, combatRandom);
            if (deal.length > 0) {
                advisors.close();
                openCity = World.NONE;
                hud.closeMenu();
                if (diplomacy.available()) {
                    diplomacy.offer(world, activePlayer, player, deal);
                } else {
                    procDiplomacy.offer(new ProcDiplomacyPort(world, activePlayer, player), activePlayer, player, deal);
                }
                if (record != null) {
                    record.proposal(player, deal);
                }
                return;
            }
        }
    }

    /** Как называется победа в текстах оригинала ({@code labels.txt}). */
    private static String winName(dev.game4x.core.rules.VictoryRules.Win win) {
        return switch (win) {
            case DOMINATION -> "a Domination Victory";
            case CONQUEST -> "a Conquest Victory";
            case CULTURE -> "a Cultural Victory";
            case POINTS -> "a Victory Point Victory";
            case SPACE -> "a Spaceship Victory";
            case TIME, NONE -> "victory";
        };
    }

    /**
     * Что случилось с победой за ход: кто выбыл и не кончилась ли партия. Окна — по текстам оригинала
     * ({@code #CIV_DESTROYED_BY_PLAYER}, {@code #END_GAME_WIN}, {@code #END_GAME_WIN2}); после победы
     * игру можно продолжать, как в оригинале, — судить её ядро больше не будет.
     *
     * @param defeatedBefore кто выбыл ещё до этого хода: бит на игрока
     * @param decided        была ли партия выиграна до этого хода
     */
    private void reportVictory(long defeatedBefore, boolean decided) {
        for (int player = 0; player < world.playerCount() && player < Long.SIZE; player++) {
            if (world.playerDefeated(player) && (defeatedBefore >>> player & 1) == 0) {
                popups.show(player == activePlayer
                        ? Popup.text("Our civilization has been destroyed.").title("We are disgraced!")
                        : Popup.text("The " + map.playerName(player) + " have been destroyed.")
                                .advisor(Popup.MILITARY, Popup.HAPPY));
            }
        }
        if (decided || world.winner() == World.NONE) {
            return;
        }
        dev.game4x.core.rules.VictoryRules.Win win = map.win();
        boolean timeUp = win == dev.game4x.core.rules.VictoryRules.Win.TIME;
        String who = map.playerName(world.winner());
        if (map.playerWon(activePlayer)) {
            popups.show(Popup.text(timeUp ? "Time has run out, and you are the victor, " + map.playerName(activePlayer) + "!"
                    : "Congratulations " + map.playerName(activePlayer) + "!  You have achieved " + winName(win) + ".")
                    .title(timeUp ? "Congratulations!" : "You Win!!"));
        } else {
            popups.show(Popup.text(timeUp ? "Time has run out. " + who + " is the victor."
                    : who + " has achieved " + winName(win) + ".").title("We are disgraced!"));
        }
    }

    /**
     * Окно «Victory Status» (F8, как в оригинале): какие условия победы включены, сколько осталось до
     * каждого и как идут дела у всех, кто ещё в партии. Экрана оригинала с его раскладкой нет — это
     * обычное всплывающее окно.
     */
    private void showVictoryStatus() {
        dev.game4x.core.data.VictoryParams victory = map.victory();
        List<String> lines = new ArrayList<>();
        if (!victory.enabled()) {
            lines.add("This game has no victory conditions.");
        }
        for (dev.game4x.core.data.VictoryParams.Mode mode : dev.game4x.core.data.VictoryParams.Mode.values()) {
            if (!victory.has(mode)) {
                continue;
            }
            lines.add(switch (mode) {
                case DOMINATION -> "Domination: " + victory.dominationLandPercent() + "% of world area, "
                        + victory.dominationPopulationPercent() + "% of world population";
                case CONQUEST -> "Conquest: eliminate all rivals";
                case CULTURE -> "Cultural: one city " + victory.cityCulture() + ", entire civilization "
                        + victory.civCulture();
                case VICTORY_POINTS -> "Victory Points: limit " + victory.pointLimit() + ", "
                        + map.victoryLocationCount() + " victory locations";
                case ELIMINATION -> "Elimination: lose cities: " + victory.citiesLost();
                case REGICIDE -> "Regicide: lose kings: 1";
                case MASS_REGICIDE -> "Regicide: lose kings: all";
                case SPACE_RACE -> "Space Race: build all " + map.spaceshipNeeded() + " spaceship parts";
            });
        }
        if (map.turnsLeft() >= 0) {
            lines.add("Turns in game: " + victory.turnLimit() + ", turns left: " + map.turnsLeft());
        }
        if (victory.coalition()) {
            lines.add("Coalition victory: locked allies win together");
        }
        lines.add("");
        boolean points = victory.has(dev.game4x.core.data.VictoryParams.Mode.VICTORY_POINTS);
        boolean space = victory.has(dev.game4x.core.data.VictoryParams.Mode.SPACE_RACE) && map.spaceshipNeeded() > 0;
        for (int player = 0; player < world.playerCount(); player++) {
            if (map.playerInGame(player) || map.playerDefeated(player)) {
                lines.add(map.playerName(player) + ": " + (map.playerDefeated(player) ? "destroyed"
                        : map.playerWon(player) ? "victorious"
                        : points ? map.playerPoints(player) + " victory points" : "score " + map.playerScore(player))
                        + (space ? ", spaceship " + map.playerSpaceship(player) + "/" + map.spaceshipNeeded() : ""));
            }
        }
        popups.show(Popup.text(lines.toArray(new String[0])).title("Victory Status").width(460));
    }

    /** Строка о клетке под курсором: координаты, слои рельефа, урожай, ресурс, защита. */
    private String tileInfo(int tile) {
        if (!map.explored(viewer(), tile)) {
            return "(" + grid.x(tile) + ", " + grid.y(tile) + ") Unexplored";
        }
        boolean russian = panel.isRussian();
        StringBuilder text = new StringBuilder("(" + grid.x(tile) + ", " + grid.y(tile) + ") ")
                .append(map.groundAt(tile).name());
        if (map.reliefAt(tile) != null) {
            text.append(", ").append(map.reliefAt(tile).name());
        }
        if (map.coverAt(tile) != null) {
            text.append(", ").append(map.coverAt(tile).name());
        }
        text.append("  ·  ").append(map.tileFood(tile)).append(" / ").append(map.tileShields(tile)).append(" / ")
                .append(map.tileCommerce(tile));
        if (map.resourceAt(tile) != null) {
            text.append("  ·  ").append(map.resourceAt(tile).name());
        }
        if (!map.isWater(tile)) {
            text.append("  ·  ").append(russian ? "защита +" : "defence +")
                    .append(world.map().defenseBonusPercent(tile)).append('%');
        }
        return text.toString();
    }

    /** Строки внизу экрана: об открытом городе, о выбранном юните или подсказка по режиму. */
    private String[] details() {
        boolean russian = panel.isRussian();
        if (openCity != World.NONE && openCity < map.cityCount()) {
            int city = openCity;
            int surplus = map.cityFoodSurplus(city);
            int left = map.cityGrowthFood(city) - map.cityFoodStock(city);
            String growth = surplus > 0
                    ? (russian ? ", рост через " : ", grows in ") + (left + surplus - 1) / surplus + (russian ? " ход." : " turns")
                    : surplus < 0 ? (russian ? ", голод" : ", starving") : (russian ? ", не растёт" : ", no growth");
            int working = 0;
            int[] area = new int[CityRules.MAX_WORK_AREA];
            for (int i = 0, n = map.cityWorkArea(city, area); i < n; i++) {
                working += map.tileWorker(area[i]) == city ? 1 : 0;
            }
            return new String[] {
                    map.cityName(city) + (russian ? " — размер " : " — size ") + map.cityPopulation(city)
                            + (map.isCapital(city) ? (russian ? ", столица" : ", capital") : "")
                            + (russian ? ", игрок " : ", player ") + (map.cityOwner(city) + 1),
                    (russian ? "Еда " : "Food ") + map.cityFood(city) + (russian ? ", излишек " : ", surplus ")
                            + (surplus > 0 ? "+" : "") + surplus + (russian ? ", запас " : ", stock ")
                            + map.cityFoodStock(city) + (russian ? " из " : " of ") + map.cityGrowthFood(city) + growth,
                    (russian ? "Щиты " : "Shields ") + map.cityShields(city) + (russian ? "  ·  торговля " : "  ·  commerce ")
                            + map.cityCommerce(city) + (russian ? "  ·  жителей на клетках " : "  ·  citizens on tiles ")
                            + working + (russian ? " из " : " of ") + map.cityPopulation(city),
                    russian ? "Щелчок по клетке — поставить или снять жителя  ·  по городу — расставить заново  ·  Esc — закрыть"
                            : "Click a tile to place or remove a citizen  ·  the city to reassign  ·  Esc closes",
            };
        }
        if (map.unitExists(selectedUnit)) {
            var def = map.unitDef(selectedUnit);
            return new String[] {
                    def.id() + (russian ? " — игрок " : " — player ") + (map.unitOwner(selectedUnit) + 1),
                    (russian ? "Ход " : "Moves ") + map.unitMoves(selectedUnit) + (russian ? " из " : " of ") + def.moves()
                            + (russian ? "  ·  атака " : "  ·  attack ") + def.attack()
                            + (russian ? "  ·  защита " : "  ·  defence ") + def.defense(),
                    russian ? "Щелчок — идти  ·  B — основать город  ·  Пробел — следующий юнит  ·  Enter — конец хода"
                            : "Click to move  ·  B founds a city  ·  Space: next unit  ·  Enter ends the turn",
            };
        }
        return new String[] {switch (mode) {
            case PLAY -> russian ? "Щелчок по юниту — выбрать, по городу — открыть  ·  Пробел — следующий юнит  ·  Enter — конец хода  ·  1-9 — игрок"
                    : "Click a unit to select, a city to open  ·  Space: next unit  ·  Enter ends the turn  ·  1-9: player";
            case CITY -> russian ? "Редактор: щелчок основывает город активного игрока"
                    : "Editor: a click founds a city for the active player";
            case UNIT -> russian ? "Редактор: щелчок ставит юнита  ·  [ и ] или повторное нажатие кнопки — другой тип"
                    : "Editor: a click places a unit  ·  [ and ] or the button again: another type";
        }};
    }

    /**
     * Щелчок по карте: активный игрок основывает город. Решает ядро; при отказе в строке состояния
     * панели появляется причина.
     */
    private void foundCity(int tile) {
        boolean russian = panel.isRussian();
        if (world.playerCount() == 0) {
            panel.showError(russian ? "На этой карте нет игроков" : "This map has no players");
            return;
        }
        CityRules.FoundCity verdict = CityRules.canFound(world, activePlayer, tile);
        if (verdict != CityRules.FoundCity.OK) {
            panel.showError((russian ? "Здесь город не основать: " : "Cannot found a city here: ") + switch (verdict) {
                case WATER -> russian ? "вода" : "water";
                case TERRAIN -> russian ? "рельеф не позволяет" : "terrain does not allow it";
                case OCCUPIED -> russian ? "здесь уже город" : "there is a city already";
                case TOO_CLOSE -> russian ? "слишком близко к другому городу" : "too close to another city";
                case FOREIGN_TERRITORY -> russian ? "чужая территория" : "foreign territory";
                default -> verdict.toString();
            });
            return;
        }
        int city = CityRules.found(world, activePlayer, tile, null);
        refresh();
        panel.showNote(world.cityName(city) + (russian ? ": еда " : ": food ") + CityRules.cityFood(world, city)
                + (russian ? ", щиты " : ", shields ") + CityRules.cityShields(world, city)
                + (russian ? ", торговля " : ", commerce ") + CityRules.cityCommerce(world, city));
    }

    private void drawPlaceholderTerrain(float dx, float dy) {
        shapes.setProjectionMatrix(camera.combined);
        shapes.begin(ShapeRenderer.ShapeType.Filled);
        for (int i = 0; i < grid.tileCount(); i++) {
            TilePos pos = grid.posAt(i);
            shapes.setColor(placeholderColor(map.terrainAt(pos)));
            fillDiamond(pos, 1f, dx, dy);
        }
        shapes.end();
    }

    private float mapWidthPixels() {
        return grid.width() * iso.halfW();
    }

    private float mapHeightPixels() {
        return grid.height() * iso.halfH();
    }

    /** На замкнутом мире камера не уходит дальше одного периода карты: так координаты не растут без конца. */
    private void wrapCamera() {
        if (grid.wrapsX()) {
            float period = mapWidthPixels();
            camera.position.x = ((camera.position.x % period) + period) % period;
        }
        if (grid.wrapsY()) {
            float period = mapHeightPixels();
            camera.position.y = -(((-camera.position.y % period) + period) % period);
        }
    }

    /**
     * Сдвиги, с которыми нужно нарисовать карту, чтобы закрыть весь экран её повторами.
     * Идут от больших к меньшим: по вертикали это порядок «сзади вперёд».
     */
    private float[] mapShifts(boolean wraps, float period, float cameraCenter, float viewportSize) {
        if (!wraps) {
            return new float[] {0};
        }
        float halfView = viewportSize * camera.zoom / 2 + 256;
        int first = (int) Math.floor((cameraCenter - halfView) / period) - 1;
        int last = (int) Math.floor((cameraCenter + halfView) / period) + 1;
        float[] shifts = new float[last - first + 1];
        for (int i = 0; i < shifts.length; i++) {
            shifts[i] = (last - i) * period;
        }
        return shifts;
    }

    private static Color placeholderColor(TerrainDef terrain) {
        return switch (terrain.id()) {
            case "desert" -> new Color(0.80f, 0.72f, 0.45f, 1f);
            case "plains" -> new Color(0.62f, 0.60f, 0.30f, 1f);
            case "grassland" -> new Color(0.30f, 0.55f, 0.25f, 1f);
            case "tundra" -> new Color(0.75f, 0.78f, 0.75f, 1f);
            case "flood_plain" -> new Color(0.55f, 0.70f, 0.30f, 1f);
            case "hills" -> new Color(0.45f, 0.42f, 0.22f, 1f);
            case "mountains" -> new Color(0.45f, 0.36f, 0.32f, 1f);
            case "forest" -> new Color(0.15f, 0.38f, 0.16f, 1f);
            case "jungle" -> new Color(0.10f, 0.45f, 0.20f, 1f);
            case "marsh" -> new Color(0.35f, 0.50f, 0.45f, 1f);
            case "coast" -> new Color(0.25f, 0.50f, 0.70f, 1f);
            case "sea" -> new Color(0.18f, 0.38f, 0.62f, 1f);
            case "ocean" -> new Color(0.12f, 0.26f, 0.50f, 1f);
            default -> terrain.isWater() ? new Color(0.2f, 0.4f, 0.6f, 1f) : new Color(0.5f, 0.5f, 0.5f, 1f);
        };
    }

    private void fillDiamond(TilePos pos, float scale, float dx, float dy) {
        float cx = iso.worldX(pos.x(), pos.y()) + dx;
        float cy = iso.worldY(pos.x(), pos.y()) + dy;
        float hw = iso.halfW() * scale;
        float hh = iso.halfH() * scale;
        shapes.triangle(cx - hw, cy, cx, cy + hh, cx + hw, cy);
        shapes.triangle(cx - hw, cy, cx, cy - hh, cx + hw, cy);
    }

    /**
     * Клетка, вокруг которой стоит квадрат будущего города: клетка выбранного поселенца, а пока игрок указывает
     * ему цель «Go to», — клетка под курсором; {@link World#NONE}, если квадрата нет.
     */
    private int foundingSquareTile() {
        if (mode != Hud.Mode.PLAY || openCity != World.NONE || !map.unitExists(selectedUnit)
                || animator.hides(selectedUnit)
                || !world.unitDef(selectedUnit).tags().contains(UnitRules.TAG_FOUNDS_CITY)) {
            return World.NONE;
        }
        if (targeting == TARGET_NONE) {
            return map.unitTile(selectedUnit);
        }
        return targeting == TARGET_GOTO && hovered != null ? grid.indexOf(hovered) : World.NONE;
    }

    /** Сетка клеток (Ctrl+G): контур каждой клетки в окне; неразведанное закроет туман, он рисуется позже. */
    private void drawGrid(float[] shiftsX, float[] shiftsY) {
        float halfViewW = camera.viewportWidth * camera.zoom / 2 + iso.halfW();
        float halfViewH = camera.viewportHeight * camera.zoom / 2 + iso.halfH();
        Gdx.gl.glEnable(GL20.GL_BLEND);
        Gdx.gl.glBlendFunc(GL20.GL_SRC_ALPHA, GL20.GL_ONE_MINUS_SRC_ALPHA);
        shapes.setProjectionMatrix(camera.combined);
        shapes.begin(ShapeRenderer.ShapeType.Line);
        shapes.setColor(GRID_COLOR);
        for (float dy : shiftsY) {
            for (float dx : shiftsX) {
                for (int tile = 0; tile < grid.tileCount(); tile++) {
                    float cx = iso.worldX(grid.x(tile), grid.y(tile)) + dx;
                    float cy = iso.worldY(grid.x(tile), grid.y(tile)) + dy;
                    if (Math.abs(cx - camera.position.x) > halfViewW || Math.abs(cy - camera.position.y) > halfViewH) {
                        continue;
                    }
                    outlineDiamond(grid.posAt(tile), dx, dy);
                }
            }
        }
        shapes.end();
    }

    private void outlineDiamond(TilePos pos, float dx, float dy) {
        outlineDiamond(pos, 1, dx, dy);
    }

    /** Контур ромба с центром в клетке; {@code scale} — во сколько клеток он шириной. */
    private void outlineDiamond(TilePos pos, float scale, float dx, float dy) {
        float cx = iso.worldX(pos.x(), pos.y()) + dx;
        float cy = iso.worldY(pos.x(), pos.y()) + dy;
        float hw = iso.halfW() * scale;
        float hh = iso.halfH() * scale;
        shapes.line(cx - hw, cy, cx, cy + hh);
        shapes.line(cx, cy + hh, cx + hw, cy);
        shapes.line(cx + hw, cy, cx, cy - hh);
        shapes.line(cx, cy - hh, cx - hw, cy);
    }

    /** Конец кадра: всплывающее окно поверх того, что нарисовано, и снимок, если его просили. */
    private void finishFrame() {
        int debugTile = hovered == null ? -1 : grid.indexOf(hovered);
        debug.drawPanels(shapes, batch, panel.font(), uiW(), uiH(), world, map,
                activePlayer, openCity != World.NONE ? openCity : debugTile < 0 ? World.NONE : world.cityAt(debugTile),
                debugTile, animator.busy());
        popups.draw(shapes, batch, uiW(), uiH(),
                world.playerCount() == 0 ? 0 : map.playerEra(activePlayer));
        saveScreenshotIfRequested();
    }

    private void saveScreenshotIfRequested() {
        String target = System.getProperty("s4x.screenshot");
        if (target == null || ++frame != SCREENSHOT_FRAME) {
            return;
        }
        Pixmap pixmap = Pixmap.createFromFrameBuffer(0, 0,
                Gdx.graphics.getBackBufferWidth(), Gdx.graphics.getBackBufferHeight());
        PixmapIO.writePNG(Gdx.files.absolute(Path.of(target).toAbsolutePath().toString()),
                pixmap, Deflater.DEFAULT_COMPRESSION, true);
        pixmap.dispose();
        Gdx.app.exit();
    }

    @Override
    public void dispose() {
        tileInfo.dispose();
        if (proc != null) {
            proc.dispose();
        }
        civ3Terrain.ifPresent(Civ3TerrainRenderer::dispose);
        civ3Overlays.ifPresent(Civ3OverlayRenderer::dispose);
        civ3Rivers.ifPresent(Civ3RiverRenderer::dispose);
        civ3Resources.ifPresent(Civ3ResourceRenderer::dispose);
        cities.dispose();
        units.dispose();
        pathOverlay.dispose();
        strikeOverlay.dispose();
        unitSprites.dispose();
        improvements.dispose();
        fog.dispose();
        advisors.dispose();
        diplomacy.dispose();
        espionage.dispose();
        leaderArt.dispose();
        popups.dispose();
        citizenHeads.dispose();
        sounds.dispose();
        cityView.dispose();
        cityScreen.dispose();
        buildingIcons.dispose();
        civ3Hud.dispose();
        cityLabels.dispose();
        panel.dispose();
        batch.dispose();
        shapes.dispose();
    }
}

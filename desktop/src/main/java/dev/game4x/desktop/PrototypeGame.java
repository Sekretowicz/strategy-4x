package dev.game4x.desktop;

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
import dev.game4x.civ3.Civ3Scenario;
import dev.game4x.core.data.TerrainDef;
import dev.game4x.core.grid.GridTopology;
import dev.game4x.core.grid.TilePos;
import dev.game4x.core.path.MoveCost;
import dev.game4x.core.path.Pathfinder;
import dev.game4x.core.rules.CityRules;
import dev.game4x.core.view.MapSnapshot;
import dev.game4x.core.world.World;
import dev.game4x.core.world.WorldMap;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.zip.Deflater;

/**
 * Прототип: карта сценария Civ3 или карта из генератора, рельеф и его надстройки спрайтами игры,
 * камера, выбор клетки мышью, путь A* до клетки под курсором, панель параметров генератора.
 * Без установленной Civ3 (local.properties) — карта из генератора цветными ромбами.
 *
 * <p>Щелчок левой кнопкой по карте основывает город активного игрока (клавиши 1–9 выбирают игрока).
 *
 * <p>Управление: стрелки или правая кнопка мыши — двигать карту, колесо или {@code +}/{@code -} —
 * масштаб, {@code Tab} — показать или скрыть панель генератора. Любое изменение на панели сразу
 * строит новую карту.
 *
 * <p>Параметры запуска:
 * <ul>
 *   <li>{@code -Ds4x.biq=файл.biq} — сценарий: путь или имя файла из {@code Conquests/Scenarios};</li>
 *   <li>{@code -Ds4x.map=generated} — начать с карты из генератора, а не со сценария; начальные
 *       значения панели: {@code s4x.seed}, {@code s4x.size} (140x100), {@code s4x.wrapX},
 *       {@code s4x.wrapY} (true/false), {@code s4x.continents}, {@code s4x.land}, {@code s4x.islands},
 *       {@code s4x.waters}, {@code s4x.bonus}, {@code s4x.players}; {@code s4x.found=x,y;x,y} — основать
 *       города на этих клетках, как щелчком, {@code s4x.hills}, {@code s4x.mountains},
 *       {@code s4x.wet}, {@code s4x.temp};</li>
 *   <li>{@code -Ds4x.screenshot=файл.png} — сохранить кадр и закрыть окно;</li>
 *   <li>{@code -Ds4x.zoom=4} — начальный масштаб;</li>
 *   <li>{@code -Ds4x.center=20,30} — клетка, на которую смотрит камера при запуске;</li>
 *   <li>{@code -Ds4x.panel=off} — запустить со скрытой панелью.</li>
 * </ul>
 */
public final class PrototypeGame extends ApplicationAdapter {

    private static final String DEFAULT_SCENARIO = "9 MP WWII in the Pacific.biq";
    private static final Color BACKGROUND = new Color(0.08f, 0.1f, 0.14f, 1);
    private static final Color[] PLAYER_COLORS = {
            Color.RED, Color.BLUE, Color.GOLD, Color.PURPLE, Color.ORANGE, Color.CYAN, Color.MAGENTA, Color.BROWN,
    };
    private static final float CAMERA_SPEED = 600f;
    private static final float MIN_ZOOM = 0.25f;
    private static final float MAX_ZOOM = 32f;
    private static final int SCREENSHOT_FRAME = 3;

    private final IsoProjection iso = new IsoProjection(128, 64);

    private Optional<Civ3Install> civ3 = Optional.empty();
    private GeneratedMap generatedMaps;
    private GeneratorPanel panel;
    private boolean panelVisible;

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
    private TilePos pathStart;
    private TilePos hovered;
    private List<TilePos> path = List.of();
    private int frame;

    @Override
    public void create() {
        civ3 = findCiv3();
        generatedMaps = new GeneratedMap(civ3);
        panel = new GeneratorPanel();
        cityLabels = new CityLabels(civ3, GeneratorPanel.FONT_FILES, GeneratorPanel.CYRILLIC,
                panel.isRussian() ? "Столица Город" : "Capital City");
        panelVisible = !"off".equals(System.getProperty("s4x.panel"));
        camera = new OrthographicCamera(Gdx.graphics.getWidth(), Gdx.graphics.getHeight());
        shapes = new ShapeRenderer();
        batch = new SpriteBatch();

        Optional<Path> scenario = "generated".equals(System.getProperty("s4x.map"))
                ? Optional.empty()
                : scenarioFile(System.getProperty("s4x.biq", DEFAULT_SCENARIO));
        if (scenario.isPresent()) {
            Civ3Scenario loaded = Civ3Scenario.load(scenario.get());
            Gdx.graphics.setTitle("strategy-4x — " + loaded.title());
            showMap(loaded.world(), loaded.resourceIcons());
            lookAt(centerTile());
        } else {
            regenerate();
            fitCamera();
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
        if (System.getProperty("s4x.center") != null) {
            lookAt(centerTile());
        }
        if (System.getProperty("s4x.zoom") != null) {
            camera.zoom = Float.parseFloat(System.getProperty("s4x.zoom"));
        }

        Gdx.input.setInputProcessor(new InputAdapter() {
            @Override
            public boolean scrolled(float amountX, float amountY) {
                zoomBy((float) Math.pow(1.15, amountY));
                return true;
            }
        });
    }

    /** Запуск бывает и из корня проекта, и из каталога модуля. */
    private static Optional<Civ3Install> findCiv3() {
        return Civ3Install.fromLocalProperties(Path.of("local.properties"))
                .or(() -> Civ3Install.fromLocalProperties(Path.of("..", "local.properties")));
    }

    private Optional<Path> scenarioFile(String name) {
        Path direct = Path.of(name);
        if (Files.isRegularFile(direct)) {
            return Optional.of(direct);
        }
        return civ3.map(install -> install.root().resolve("Conquests").resolve("Scenarios").resolve(name))
                .filter(Files::isRegularFile);
    }

    /** Строит карту по текущим значениям панели; при невыполнимых параметрах оставляет прежнюю. */
    private void regenerate() {
        try {
            long started = System.nanoTime();
            WorldMap generated = generatedMaps.create(panel.width.value, panel.height.value,
                    panel.wrapX.value == 1, panel.wrapY.value == 1, panel.params());
            long millis = (System.nanoTime() - started) / 1_000_000;
            World generatedWorld = new World(generated, generatedMaps.rules(), generated.startCount());
            // Вместо поселенцев, которых пока нет: каждый игрок сразу основывает столицу на своём старте.
            for (int player = 0; player < generated.startCount(); player++) {
                CityRules.found(generatedWorld, player, generated.startTile(player),
                        (panel.isRussian() ? "Столица " : "Capital ") + (player + 1));
            }
            showMap(generatedWorld, generatedMaps.resourceIcons());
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

    private void showMap(World shown, Map<String, Integer> resourceIcons) {
        world = shown;
        activePlayer = 0;
        WorldMap worldMap = shown.map();
        civ3Terrain.ifPresent(Civ3TerrainRenderer::dispose);
        civ3Overlays.ifPresent(Civ3OverlayRenderer::dispose);
        civ3Rivers.ifPresent(Civ3RiverRenderer::dispose);
        map = MapSnapshot.of(shown);
        grid = map.grid();
        if (cities != null) {
            cities.dispose();
        }
        cities = new Civ3CityRenderer(civ3, iso, map, PLAYER_COLORS);
        pathfinder = new Pathfinder(grid);
        civ3Terrain = civ3.flatMap(install -> Civ3TerrainRenderer.create(install, iso, map));
        civ3Overlays = civ3Terrain.map(terrain -> new Civ3OverlayRenderer(civ3.get(), iso, map));
        civ3Rivers = civ3Terrain.map(terrain -> new Civ3RiverRenderer(civ3.get(), iso, map));
        civ3Resources.ifPresent(Civ3ResourceRenderer::dispose);
        civ3Resources = civ3Terrain.map(terrain -> new Civ3ResourceRenderer(civ3.get(), iso, map, resourceIcons));

        TilePos center = grid.posAt(grid.tileCount() / 2 + grid.width() / 4);
        pathStart = grid.area(center, Math.max(grid.width(), grid.height())).stream()
                .filter(this::isPassable)
                .min((a, b) -> Integer.compare(grid.distance(center, a), grid.distance(center, b)))
                .orElse(center);
        hovered = null;
        path = List.of();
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
        handleInput(Gdx.graphics.getDeltaTime());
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
                }
            }
            batch.end();
        } else {
            for (float dy : shiftsY) {
                for (float dx : shiftsX) {
                    drawPlaceholderTerrain(dx, dy);
                }
            }
        }

        Gdx.gl.glEnable(GL20.GL_BLEND);
        Gdx.gl.glBlendFunc(GL20.GL_SRC_ALPHA, GL20.GL_ONE_MINUS_SRC_ALPHA);
        shapes.setProjectionMatrix(camera.combined);
        shapes.begin(ShapeRenderer.ShapeType.Filled);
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
                    if (map.cityAt(map.startTile(player)) != MapSnapshot.NONE) {
                        continue; // на старте уже стоит город
                    }
                    TilePos start = grid.posAt(map.startTile(player));
                    shapes.setColor(Color.WHITE);
                    fillDiamond(start, 0.62f, dx, dy);
                    shapes.setColor(PLAYER_COLORS[player % PLAYER_COLORS.length]);
                    fillDiamond(start, 0.44f, dx, dy);
                }
            }
        }
        shapes.setColor(1f, 0.85f, 0.2f, 0.8f);
        for (float dy : shiftsY) {
            for (float dx : shiftsX) {
                for (TilePos p : path) {
                    fillDiamond(p, 0.3f, dx, dy);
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
                cityLabels.drawBoxes(shapes, camera, iso, map, PLAYER_COLORS, dx, dy);
            }
        }
        shapes.end();
        batch.setProjectionMatrix(camera.combined);
        batch.begin();
        for (float dy : shiftsY) {
            for (float dx : shiftsX) {
                cityLabels.drawText(batch, camera, iso, map, dx, dy);
            }
        }
        batch.end();

        if (hovered != null) {
            shapes.begin(ShapeRenderer.ShapeType.Line);
            // Зелёная рамка — активный игрок может основать здесь город, красная — суша, где нельзя.
            int hoveredTile = grid.indexOf(hovered);
            shapes.setColor(map.isWater(hoveredTile) || world.playerCount() == 0 ? Color.WHITE
                    : CityRules.canFound(world, activePlayer, hoveredTile) == CityRules.FoundCity.OK
                    ? Color.GREEN : Color.RED);
            for (float dy : shiftsY) {
                for (float dx : shiftsX) {
                    outlineDiamond(hovered, dx, dy);
                }
            }
            shapes.end();
        }

        if (panelVisible) {
            panel.draw(shapes, batch, Gdx.graphics.getWidth(), Gdx.graphics.getHeight());
        }

        saveScreenshotIfRequested();
    }

    private void handleInput(float dt) {
        float speed = CAMERA_SPEED * dt * camera.zoom;
        if (Gdx.input.isKeyPressed(Input.Keys.LEFT)) camera.position.x -= speed;
        if (Gdx.input.isKeyPressed(Input.Keys.RIGHT)) camera.position.x += speed;
        if (Gdx.input.isKeyPressed(Input.Keys.UP)) camera.position.y += speed;
        if (Gdx.input.isKeyPressed(Input.Keys.DOWN)) camera.position.y -= speed;
        if (Gdx.input.isKeyJustPressed(Input.Keys.EQUALS)) zoomBy(0.8f);
        if (Gdx.input.isKeyJustPressed(Input.Keys.MINUS)) zoomBy(1.25f);
        if (Gdx.input.isKeyJustPressed(Input.Keys.TAB)) panelVisible = !panelVisible;
        if (Gdx.input.isButtonPressed(Input.Buttons.RIGHT)) {
            camera.position.x -= Gdx.input.getDeltaX() * camera.zoom;
            camera.position.y += Gdx.input.getDeltaY() * camera.zoom;
        }

        int mouseX = Gdx.input.getX();
        int mouseY = Gdx.input.getY();
        boolean overPanel = panelVisible && panel.contains(mouseX, mouseY);
        if (overPanel && Gdx.input.isButtonJustPressed(Input.Buttons.LEFT)) {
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

        for (int key = Input.Keys.NUM_1; key <= Input.Keys.NUM_9; key++) {
            if (Gdx.input.isKeyJustPressed(key) && key - Input.Keys.NUM_1 < world.playerCount()) {
                activePlayer = key - Input.Keys.NUM_1;
                panel.showNote((panel.isRussian() ? "Города основывает игрок " : "Cities are founded by player ")
                        + (activePlayer + 1));
            }
        }

        TilePos next = null;
        if (!overPanel) {
            Vector3 point = camera.unproject(new Vector3(mouseX, mouseY, 0));
            TilePos candidate = iso.tileAt(point.x, point.y);
            next = grid.contains(candidate) ? grid.normalize(candidate) : null;
        }
        if (next != null && Gdx.input.isButtonJustPressed(Input.Buttons.LEFT)) {
            foundCity(grid.indexOf(next));
        }
        if (next != null && !next.equals(hovered)) {
            path = pathfinder.findPath(pathStart, next, this::moveCost, 1).orElse(List.of());
        }
        hovered = next;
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
        int city = CityRules.found(world, activePlayer, tile,
                (russian ? "Город " : "City ") + (world.cityCount() + 1));
        map = MapSnapshot.of(world);
        cities.update(map);
        panel.showNote(world.cityName(city) + (russian ? ": еда " : ": food ") + CityRules.cityFood(world, city)
                + (russian ? ", щиты " : ", shields ") + CityRules.cityShields(world, city)
                + (russian ? ", торговля " : ", commerce ") + CityRules.cityCommerce(world, city));
    }

    /** Заглушка правил движения сухопутного юнита: настоящие появятся в core вместе с юнитами. */
    private int moveCost(int from, int to) {
        return map.isWater(to) || map.impassable(to) ? MoveCost.IMPASSABLE : map.moveCost(to);
    }

    private boolean isPassable(TilePos pos) {
        int tile = grid.indexOf(pos);
        return !map.isWater(tile) && !map.impassable(tile);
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

    private void outlineDiamond(TilePos pos, float dx, float dy) {
        float cx = iso.worldX(pos.x(), pos.y()) + dx;
        float cy = iso.worldY(pos.x(), pos.y()) + dy;
        float hw = iso.halfW();
        float hh = iso.halfH();
        shapes.line(cx - hw, cy, cx, cy + hh);
        shapes.line(cx, cy + hh, cx + hw, cy);
        shapes.line(cx + hw, cy, cx, cy - hh);
        shapes.line(cx, cy - hh, cx - hw, cy);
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
        civ3Terrain.ifPresent(Civ3TerrainRenderer::dispose);
        civ3Overlays.ifPresent(Civ3OverlayRenderer::dispose);
        civ3Rivers.ifPresent(Civ3RiverRenderer::dispose);
        civ3Resources.ifPresent(Civ3ResourceRenderer::dispose);
        cities.dispose();
        cityLabels.dispose();
        panel.dispose();
        batch.dispose();
        shapes.dispose();
    }
}

package dev.game4x.core.view;

import dev.game4x.core.data.BuildingDef;
import dev.game4x.core.data.Job;
import dev.game4x.core.data.ResourceDef;
import dev.game4x.core.data.TechDef;
import dev.game4x.core.data.TerrainDef;
import dev.game4x.core.data.UnitDef;
import dev.game4x.core.data.VictoryParams;
import dev.game4x.core.data.UnitOrder;
import dev.game4x.core.grid.GridTopology;
import dev.game4x.core.grid.TilePos;
import dev.game4x.core.mechanics.BuildingRules;
import dev.game4x.core.mechanics.CityRules;
import dev.game4x.core.diplomacy.AttitudeRules;
import dev.game4x.core.diplomacy.DealRules;
import dev.game4x.core.diplomacy.DiplomacyRules;
import dev.game4x.core.data.GovernmentDef;
import dev.game4x.core.mechanics.MoodRules;
import dev.game4x.core.mechanics.OccupationRules;
import dev.game4x.core.mechanics.TradeRules;
import dev.game4x.core.mechanics.ResearchRules;
import dev.game4x.core.mechanics.VictoryRules;
import dev.game4x.core.util.Bits;
import dev.game4x.core.world.TileFeature;
import dev.game4x.core.world.World;
import dev.game4x.core.world.WorldMap;

import java.util.List;

/**
 * Граница ядра: то, что видит клиент (рендер, консоль, ИИ). Клиент читает карту только отсюда,
 * а не из {@code core.world}.
 *
 * <p>Снимок показывает всю карту целиком, а туман войны — отдельно: что каждый игрок разведал и видит
 * сейчас ({@link #explored}, {@link #visible}), что помнит о скрытых клетках ({@link #knownImprovements},
 * {@link #knownOwner}) и последние увиденные им города ({@link #rememberedCityAt}). Прятать скрытое — дело
 * клиента: рисовать туман и не показывать чужое под ним.
 */
public final class MapSnapshot {

    /** Номер типа, которого у клетки нет: ровная клетка без высоты, открытая без покрова. */
    public static final int NO_TYPE = WorldMap.NO_TYPE;

    /** «Никто»: ничья клетка, нет города. */
    public static final int NONE = World.NONE;

    private final WorldMap map;
    /** Копии состояния мира на момент снимка; у снимка одной карты — пустые. */
    private final byte[] tileOwner;
    private final short[] tileCity;
    private final short[] tileWorker;
    /** Улучшения клетки (запись в 16 бит, см. {@code Job}). */
    private final short[] tileImprovements;
    private final DiplomacyView diplomacy;
    private final int playerCount;
    private final int turn;
    private final VictoryParams victory;
    private final VictoryView outcome;
    private final SightView sight;
    private final PlayersView players;
    private final UnitsView units;
    private final CitiesView cities;

    private MapSnapshot(WorldMap map, World world) {
        this.map = map;
        int tileCount = map.grid().tileCount();
        int tiles = map.grid().tileCount();
        this.playerCount = world == null ? 0 : world.playerCount();
        this.victory = world == null ? VictoryParams.NONE : world.rules().victory();
        this.outcome = VictoryView.of(world, playerCount);
        this.units = UnitsView.of(map, world, playerCount);
        this.players = PlayersView.of(world, playerCount, units.unitTypes());
        this.diplomacy = DiplomacyView.of(world, playerCount);
        this.turn = world == null ? 0 : world.turn();
        this.tileOwner = new byte[tiles];
        this.tileCity = new short[tiles];
        this.tileWorker = new short[tiles];
        this.tileImprovements = new short[world == null ? 0 : tiles];
        this.sight = SightView.of(map, world, tileImprovements, tileOwner);
        for (int tile = 0; tile < tiles && world != null; tile++) {
            tileImprovements[tile] = (short) world.tileImprovements(tile);
        }
        this.cities = CitiesView.of(map, world, playerCount, units.unitTypes(), players);
        for (int tile = 0; tile < tiles; tile++) {
            tileOwner[tile] = (byte) (world == null ? NONE : world.tileOwner(tile));
            tileCity[tile] = (short) (world == null ? NONE : world.cityAt(tile));
            tileWorker[tile] = (short) (world == null ? NONE : world.tileWorker(tile));
        }
    }

    /** Снимок одной карты, без городов и территории. */
    public static MapSnapshot of(WorldMap map) {
        return new MapSnapshot(map, null);
    }

    /**
     * Снимок мира на этот момент: карта общая (она неизменяема), города и территория копируются,
     * поэтому дальнейшие изменения мира в снимке не видны.
     */
    public static MapSnapshot of(World world) {
        return new MapSnapshot(world.map(), world);
    }

    /** Отношения игроков и действующие сделки. */
    public DiplomacyView diplomacy() {
        return diplomacy;
    }

    // ---- Ход и юниты

    /** Номер хода, с единицы; 0 у снимка одной карты. */
    public int turn() {
        return turn;
    }

    // ---- Победа

    /** Условия победы и режимы партии. */
    public VictoryParams victory() {
        return victory;
    }

    /** Итоги партии: точки победы, очки, счёт, космический корабль, победитель. */
    public VictoryView outcome() {
        return outcome;
    }

    /** Есть ли на клетке улучшение. */
    public boolean hasImprovement(int tile, Job job) {
        return tileImprovements.length > 0 && job.in(tileImprovements[tile] & 0xFFFF);
    }

    /** Города: население, урожай, настроение, постройки, производство. */
    public CitiesView cities() {
        return cities;
    }

    /** Юниты, их стопки на клетках и лагеря варваров. */
    public UnitsView units() {
        return units;
    }

    /** Игроки: казна, наука, технологии, правительство, колонии. */
    public PlayersView players() {
        return players;
    }

    /** Туман войны: что игрок разведал, видит и помнит. */
    public SightView sight() {
        return sight;
    }

    // ---- Города и территория

    public int playerCount() {
        return playerCount;
    }

    /** Игрок, которому принадлежит клетка, или {@link #NONE}. */
    public int tileOwner(int tile) {
        return tileOwner[tile];
    }

    /** Город, стоящий на клетке, или {@link #NONE}. */
    public int cityAt(int tile) {
        return tileCity[tile];
    }

    /** Город, жители которого обрабатывают клетку, или {@link #NONE}. */
    public int tileWorker(int tile) {
        return tileWorker[tile];
    }

    // ---- Постройки

    public GridTopology grid() {
        return map.grid();
    }

    /** Типы рельефа карты; клетки ссылаются на них номером. */
    public List<TerrainDef> terrainTypes() {
        return map.terrainTypes();
    }

    // ---- По номеру клетки ({@code grid().indexOf}): без объектов, для обхода всей карты.

    /** Номер типа грунта клетки в {@link #terrainTypes()}. */
    public int groundIndex(int tile) {
        return map.groundIndex(tile);
    }

    /** Номер типа высоты клетки (холмы, горы) или {@link #NO_TYPE}. */
    public int reliefIndex(int tile) {
        return map.reliefIndex(tile);
    }

    /** Номер типа покрова клетки (лес, джунгли, болото) или {@link #NO_TYPE}. */
    public int coverIndex(int tile) {
        return map.coverIndex(tile);
    }

    /** Самое заметное в клетке: покров, иначе высота, иначе грунт. */
    public int terrainIndex(int tile) {
        return map.terrainIndex(tile);
    }

    public TerrainDef groundAt(int tile) {
        return map.groundAt(tile);
    }

    /** Тип высоты клетки или {@code null}. */
    public TerrainDef reliefAt(int tile) {
        return map.reliefAt(tile);
    }

    /** Тип покрова клетки или {@code null}. */
    public TerrainDef coverAt(int tile) {
        return map.coverAt(tile);
    }

    public TerrainDef terrainAt(int tile) {
        return map.terrainAt(tile);
    }

    public boolean isWater(int tile) {
        return map.isWater(tile);
    }

    /** Стоимость входа на клетку с учётом грунта, высоты и покрова. */
    public int moveCost(int tile) {
        return map.moveCost(tile);
    }

    public boolean impassable(int tile) {
        return map.impassable(tile);
    }

    /** Можно ли основать город на клетке. */
    public boolean allowsCity(int tile) {
        return map.allowsCity(tile);
    }

    /** Признаки клетки маской, см. {@link TileFeature#maskOf}. */
    public int features(int tile) {
        return map.features(tile);
    }

    /** Маска сторон клетки, вдоль которых течёт река; нумерация сторон — {@code CornerTopology}. */
    public int riverSides(int tile) {
        return map.rivers().sides(tile);
    }

    /** Ресурсы карты; клетки ссылаются на них номером. */
    public List<ResourceDef> resourceTypes() {
        return map.resourceTypes();
    }

    /** Номер ресурса клетки в {@link #resourceTypes()} или {@link #NO_TYPE}. */
    public int resourceIndex(int tile) {
        return map.resourceIndex(tile);
    }

    /** Ресурс клетки или {@code null}. */
    public ResourceDef resourceAt(int tile) {
        return map.resourceAt(tile);
    }

    public int startCount() {
        return map.startCount();
    }

    /** Клетка стартовой позиции игрока с данным номером. */
    public int startTile(int player) {
        return map.startTile(player);
    }

    // ---- По позиции.

    /** Самое заметное в клетке: покров, иначе высота, иначе грунт. */
    public TerrainDef terrainAt(TilePos pos) {
        return map.terrainAt(pos);
    }

    /** Грунт клетки: что лежит под лесом, холмами и горами. */
    public TerrainDef baseTerrainAt(TilePos pos) {
        return map.baseTerrainAt(pos);
    }

    public boolean hasFeature(TilePos pos, TileFeature feature) {
        return map.hasFeature(pos, feature);
    }

    /** Есть ли река на границе между двумя клетками. */
    public boolean hasRiver(TilePos first, TilePos second) {
        return map.rivers().between(first, second);
    }
}

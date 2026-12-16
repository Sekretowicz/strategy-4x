package dev.game4x.core.mechanics;

import dev.game4x.core.data.BarbarianParams;
import dev.game4x.core.data.UnitDef;
import dev.game4x.core.grid.GridTopology;
import dev.game4x.core.world.World;
import dev.game4x.core.world.WorldMap;

import java.util.random.RandomGenerator;

/**
 * Правила варваров: где может стоять лагерь, какими юнитами варвары сейчас воюют, что бывает с
 * лагерем, в который вошёл чужой юнит. Варвары — не игрок: у них нет городов, казны и науки, а их
 * юниты принадлежат номеру {@link World#barbarianPlayer()} и враждуют со всеми.
 *
 * <p>Здесь то, что с варварами происходит само ({@link #endTurn}: лагеря появляются, копят отряд,
 * восстают, спускают корабли), и то, что им разрешено ({@link #sack}). Куда идти и на кого нападать, решает
 * {@code core.ai.BarbarianAi}. Случайность — только из явно переданного генератора.
 */
public final class BarbarianRules {

    /** Можно ли поставить лагерь на клетку, и если нет — почему. */
    public enum Camp {
        OK,
        /** В правилах варваров нет. */
        NO_BARBARIANS,
        /** Вода или непроходимая клетка. */
        TERRAIN,
        /** Клетка в чьих-то границах или под городом. */
        OWNED,
        /** На клетке или вплотную к ней стоит юнит игрока. */
        OCCUPIED,
        /** Слишком близко к другому лагерю. */
        TOO_CLOSE,
        /** Лагерей уже столько, сколько разрешают правила. */
        LIMIT
    }

    /** Что унёс варвар, ограбивший город. */
    public enum Loot {
        /** Ограбить нельзя: не варвар, город не рядом, в нём есть защитники или ходить нечем. */
        CANNOT,
        /** Часть казны владельца. */
        GOLD,
        /** Щиты, накопленные городом на то, что он строит. */
        PRODUCTION,
        /** Один житель. */
        POPULATION,
        /** Взять было нечего. */
        NOTHING
    }

    /** Сколько случайных клеток пробуется под новый лагерь за ход. */
    private static final int CAMP_TRIES = 64;
    /** Корабль спускают только на воду, по которой можно уплыть хотя бы на столько клеток: не в озеро. */
    private static final int SEA_ROOM = 24;

    private BarbarianRules() {
    }

    /**
     * Конец хода варваров: лагеря получают юнитов и восстают, появляется новый лагерь. Звать после
     * {@link UnitTurn#endTurn}, чтобы игроки весь свой ход видели, что в лагерях прибавилось.
     */
    public static void endTurn(World world, RandomGenerator random) {
        BarbarianParams params = world.rules().barbarians();
        if (!params.active() || world.barbarians().basicType() == World.NONE) {
            return;
        }
        callUprisings(world, random);
        for (int camp = 0; camp < world.barbarians().campCount(); camp++) {
            int tile = world.barbarians().campTile(camp);
            int uprising = world.barbarians().campUprising(camp);
            if (uprising == 1) {
                int type = lineType(world, 1) != World.NONE ? lineType(world, 1) : lineType(world, 0);
                // Орда восстания тоже не выходит за предел числа варваров.
                for (int n = 0; n < params.uprisingSize() && room(world) > 0; n++) {
                    spawn(world, tile, type);
                }
                world.barbarians().setCampUprising(camp, World.CAMP_RISEN);
            } else if (uprising > 1) {
                world.barbarians().setCampUprising(camp, uprising - 1);
            }
            if (params.unitTurns() > 0 && squad(world, tile) <= params.raidSize() && room(world) > 0) {
                int stock = world.barbarians().campStock(camp) + 1;
                if (stock >= params.unitTurns()) {
                    stock = 0;
                    int advanced = lineType(world, 1);
                    spawn(world, tile, advanced != World.NONE && random.nextInt(100) < params.advancedPercent()
                            ? advanced : lineType(world, 0));
                }
                world.barbarians().setCampStock(camp, stock);
            }
        }
        launchShips(world);
        if (params.campTurns() > 0 && world.turn() >= params.firstCampTurn() && world.barbarians().campCount() < maxCamps(world)
                && room(world) > 0 && random.nextInt(params.campTurns()) == 0) {
            int tiles = world.map().grid().tileCount();
            for (int n = 0; n < CAMP_TRIES; n++) {
                if (placeCamp(world, random.nextInt(tiles)) == Camp.OK) {
                    break;
                }
            }
        }
    }

    /**
     * Лагеря у моря спускают корабли: каждый раз в {@code shipTurns} ходов (у каждого лагеря свой ход —
     * по номеру клетки, без счётчика в мире), пока кораблей варваров в мире меньше предела. Корабль
     * в лагере стоять не может, поэтому появляется на воде рядом и к лагерю больше не привязан.
     */
    private static void launchShips(World world) {
        BarbarianParams params = world.rules().barbarians();
        int type = shipType(world);
        if (type == World.NONE || params.shipTurns() <= 0) {
            return;
        }
        int ships = ships(world);
        int limit = maxShips(world);
        for (int camp = 0; camp < world.barbarians().campCount() && ships < limit && room(world) > 0; camp++) {
            int tile = world.barbarians().campTile(camp);
            if ((world.turn() + tile) % params.shipTurns() != 0) {
                continue;
            }
            int water = harbor(world, tile);
            if (water != GridTopology.NO_TILE) {
                world.addUnit(type, world.barbarianPlayer(), water);
                ships++;
            }
        }
    }

    /**
     * Сколько юнитов варваров может быть в мире разом: на каждого игрока партии и на клетки суши карты
     * ({@code BarbarianParams.unitsPerPlayer}, {@code landTilesPerUnit}). Сверх предела лагеря не копят отряд, не
     * восстают, не спускают корабли, и новых лагерей не появляется; уже живые юниты не пропадают.
     *
     * @return предел; {@link Integer#MAX_VALUE} — предела нет
     */
    public static int maxUnits(World world) {
        BarbarianParams params = world.rules().barbarians();
        if (params.unitsPerPlayer() == 0 && params.landTilesPerUnit() == 0) {
            return Integer.MAX_VALUE;
        }
        return world.playerCount() * params.unitsPerPlayer()
                + (params.landTilesPerUnit() == 0 ? 0 : world.landTiles() / params.landTilesPerUnit());
    }

    /** Сколько ещё юнитов варваров может появиться до предела. */
    public static int room(World world) {
        int max = maxUnits(world);
        return max == Integer.MAX_VALUE ? max : max - world.units().countOf(world.barbarianPlayer());
    }

    /** Сколько кораблей варваров может быть в мире разом: доля от числа игроков партии. */
    public static int maxShips(World world) {
        return world.playerCount() * world.rules().barbarians().shipsPercent() / 100;
    }

    /** Сколько кораблей варваров сейчас в мире. */
    public static int ships(World world) {
        int count = 0;
        for (int unit = 0; unit < world.units().slots(); unit++) {
            count += world.units().exists(unit) && world.units().owner(unit) == world.barbarianPlayer()
                    && world.units().def(unit).tags().contains(UnitTags.TAG_SEA) ? 1 : 0;
        }
        return count;
    }

    /**
     * Каким кораблём варвары сейчас воюют: самым сильным в атаке морским типом, чью технологию знает
     * больше половины живых игроков. Не по цепочке улучшений, как на суше: у галеры она ведёт в
     * транспорты, а возить варварам некого. Уникальные юниты цивилизаций пропускаются.
     *
     * @return номер типа или {@link World#NONE}: кораблей в правилах нет или технологию начального
     *         типа в мире ещё мало кто знает
     */
    public static int shipType(World world) {
        String id = world.rules().barbarians().navalUnit();
        int best = World.NONE;
        for (int type = 0; id != null && type < world.unitTypes().size(); type++) {
            if (world.unitTypes().get(type).id().equals(id)) {
                best = type;
            }
        }
        if (best == World.NONE || !widelyKnown(world, world.unitTypeTech(best))) {
            return World.NONE;
        }
        for (int type = 0; type < world.unitTypes().size(); type++) {
            UnitDef def = world.unitTypes().get(type);
            if (def.tags().contains(UnitTags.TAG_SEA) && def.attack() > world.unitTypes().get(best).attack()
                    && def.civs().size() != 1 && widelyKnown(world, world.unitTypeTech(type))) {
                best = type;
            }
        }
        return best;
    }

    /**
     * Вода у клетки, куда лагерь может спустить корабль: соседняя клетка без чужих юнитов, с которой
     * открыто не меньше {@link #SEA_ROOM} клеток воды. Первая такая по порядку направлений.
     *
     * @return номер клетки или {@link GridTopology#NO_TILE}: лагерь не у моря
     */
    public static int harbor(World world, int tile) {
        GridTopology grid = world.map().grid();
        int[] neighbors = grid.neighborTable();
        int directions = grid.directions();
        for (int d = 0; d < directions; d++) {
            int next = neighbors[tile * directions + d];
            if (next != GridTopology.NO_TILE && world.map().isWater(next) && !strangerAt(world, next)
                    && openWater(world, next)) {
                return next;
            }
        }
        return GridTopology.NO_TILE;
    }

    /** Наберётся ли от клетки {@link #SEA_ROOM} клеток связной воды. */
    private static boolean openWater(World world, int from) {
        GridTopology grid = world.map().grid();
        int[] neighbors = grid.neighborTable();
        int directions = grid.directions();
        int[] found = new int[SEA_ROOM];
        int count = 1;
        found[0] = from;
        for (int head = 0; head < count && count < SEA_ROOM; head++) {
            for (int d = 0; d < directions && count < SEA_ROOM; d++) {
                int next = neighbors[found[head] * directions + d];
                if (next == GridTopology.NO_TILE || !world.map().isWater(next)) {
                    continue;
                }
                boolean seen = false;
                for (int n = 0; n < count && !seen; n++) {
                    seen = found[n] == next;
                }
                if (!seen) {
                    found[count++] = next;
                }
            }
        }
        return count >= SEA_ROOM;
    }

    /**
     * Когда варвары получают новый тип юнита (или вторую линию), часть лагерей назначает себе
     * восстание — каждый через своё число ходов, чтобы не поднимались разом.
     */
    private static void callUprisings(World world, RandomGenerator random) {
        BarbarianParams params = world.rules().barbarians();
        boolean changed = false;
        for (int line = 0; line < 2; line++) {
            int type = lineType(world, line);
            int seen = world.barbarians().seenType(line);
            changed |= seen != World.NOT_SEEN && seen != type;
            world.barbarians().setSeenType(line, type);
        }
        for (int camp = 0; changed && camp < world.barbarians().campCount(); camp++) {
            if (world.barbarians().campUprising(camp) == 0 && random.nextInt(100) < params.uprisingPercent()) {
                // Единица — «в этот же ход»: счётчик проверяется сразу после назначения.
                world.barbarians().setCampUprising(camp, 1 + random.nextInt(params.uprisingDelay() + 1));
            }
        }
    }

    /**
     * Каким типом варвары сейчас воюют на линии.
     *
     * @param line 0 — пешая линия, 1 — вторая
     * @return номер типа или {@link World#NONE}: линии нет или технологию её начального типа в мире
     *         ещё мало кто знает
     */
    public static int lineType(World world, int line) {
        int base = line == 0 ? world.barbarians().basicType() : world.barbarians().advancedType();
        if (base == World.NONE || line != 0 && !widelyKnown(world, world.unitTypeTech(base))) {
            return World.NONE;
        }
        return unitType(world, base);
    }

    /** Сколько юнитов варваров стоит в лагере, считая сторожа. */
    public static int squad(World world, int tile) {
        int count = 0;
        for (int unit = world.units().firstAt(tile); unit != World.NONE; unit = world.units().next(unit)) {
            count += world.units().owner(unit) == world.barbarianPlayer() ? 1 : 0;
        }
        return count;
    }

    private static void spawn(World world, int tile, int type) {
        UnitOrders.fortify(world, world.addUnit(type, world.barbarianPlayer(), tile));
    }

    /** Может ли варвар ограбить город на соседней клетке: в городе не должно быть юнитов. */
    public static boolean canSack(World world, int unit, int tile) {
        if (!world.units().exists(unit) || world.units().owner(unit) != world.barbarianPlayer()
                || world.units().moves(unit) <= 0 || world.map().grid().distance(world.units().tile(unit), tile) != 1) {
            return false;
        }
        int city = world.cityAt(tile);
        return city != World.NONE && world.cities().owner(city) != world.barbarianPlayer()
                && world.units().firstAt(tile) == World.NONE && world.units().def(unit).attack() > 0
                && !world.units().def(unit).tags().contains(UnitTags.TAG_SEA)
                && !world.units().def(unit).tags().contains(UnitTags.TAG_AIR);
    }

    /**
     * Варвар грабит беззащитный город на соседней клетке и уходит с добычей — исчезает. Берёт первое,
     * что есть: долю казны владельца ({@code BarbarianParams.sackGoldPercent}, не меньше одной монеты),
     * иначе накопленные городом щиты, иначе одного жителя (последнего не трогает). Город остаётся
     * владельцу.
     *
     * @return что унесено; {@link Loot#CANNOT} — ограбить нельзя, и ничего не меняется
     */
    public static Loot sack(World world, int unit, int tile) {
        if (!canSack(world, unit, tile)) {
            return Loot.CANNOT;
        }
        int city = world.cityAt(tile);
        int owner = world.cities().owner(city);
        int gold = world.players().playerGold(owner);
        int percent = world.rules().barbarians().sackGoldPercent();
        Loot loot = Loot.NOTHING;
        if (gold > 0 && percent > 0) {
            world.players().setPlayerGold(owner, gold - Math.max(1, gold * percent / 100));
            loot = Loot.GOLD;
        } else if (world.cities().shieldStock(city) > 0) {
            world.cities().setShieldStock(city, 0);
            loot = Loot.PRODUCTION;
        } else if (world.cities().population(city) > 1) {
            world.cities().setPopulation(city, world.cities().population(city) - 1);
            CityWorkers.assignWorkers(world, city);
            loot = Loot.POPULATION;
        }
        world.removeUnit(unit);
        return loot;
    }

    /** Сколько лагерей может быть в мире разом: доля от числа игроков партии. */
    public static int maxCamps(World world) {
        return world.playerCount() * world.rules().barbarians().campsPercent() / 100;
    }

    /**
     * Можно ли поставить лагерь на клетку: только на ничьей проходимой суше, не вплотную к юнитам
     * игроков и не слишком близко к другому лагерю.
     */
    public static Camp canPlaceCamp(World world, int tile) {
        BarbarianParams params = world.rules().barbarians();
        if (!params.active() || world.barbarians().basicType() == World.NONE) {
            return Camp.NO_BARBARIANS;
        }
        WorldMap map = world.map();
        if (map.isWater(tile) || map.impassable(tile)) {
            return Camp.TERRAIN;
        }
        if (world.tileOwner(tile) != World.NONE || world.cityAt(tile) != World.NONE) {
            return Camp.OWNED;
        }
        GridTopology grid = map.grid();
        int[] neighbors = grid.neighborTable();
        int directions = grid.directions();
        if (strangerAt(world, tile)) {
            return Camp.OCCUPIED;
        }
        for (int d = 0; d < directions; d++) {
            int next = neighbors[tile * directions + d];
            if (next != GridTopology.NO_TILE && strangerAt(world, next)) {
                return Camp.OCCUPIED;
            }
        }
        for (int camp = 0; camp < world.barbarians().campCount(); camp++) {
            int other = world.barbarians().campTile(camp);
            if (other == tile || grid.distance(tile, other) < params.campSpacing()) {
                return Camp.TOO_CLOSE;
            }
        }
        return world.barbarians().campCount() < maxCamps(world) ? Camp.OK : Camp.LIMIT;
    }

    /** Стоит ли на клетке юнит кого-то из игроков. */
    private static boolean strangerAt(World world, int tile) {
        int first = world.units().firstAt(tile);
        return first != World.NONE && world.units().owner(first) != world.barbarianPlayer();
    }

    /**
     * Ставит лагерь и сторожа в нём: укрепившегося юнита пешей линии.
     *
     * @return {@link Camp#OK}, если лагерь поставлен; иначе причина отказа, и ничего не меняется
     */
    public static Camp placeCamp(World world, int tile) {
        Camp verdict = canPlaceCamp(world, tile);
        if (verdict == Camp.OK) {
            world.barbarians().addCamp(tile);
            int guard = world.addUnit(unitType(world, world.barbarians().basicType()), world.barbarianPlayer(), tile);
            UnitOrders.fortify(world, guard);
        }
        return verdict;
    }

    /**
     * Каким типом варвары сейчас заменяют начальный тип линии: самым дальним в цепочке улучшений,
     * чью технологию знает больше половины живых игроков. Уникальные юниты цивилизаций в цепочке
     * пропускаются. Уже существующих юнитов это не меняет.
     *
     * @param base начальный тип линии: номер в {@code world.unitTypes()}
     */
    public static int unitType(World world, int base) {
        int best = base;
        int type = world.unitTypeUpgrade(base);
        // Цепочка в данных может замыкаться в кольцо: дальше числа типов по ней идти незачем.
        for (int steps = world.unitTypes().size(); type != World.NONE && steps > 0; steps--) {
            if (world.unitTypes().get(type).civs().size() != 1 && widelyKnown(world, world.unitTypeTech(type))) {
                best = type;
            }
            type = world.unitTypeUpgrade(type);
        }
        return best;
    }

    /** Знает ли технологию больше половины живых игроков; {@link World#NONE} — «технология не нужна». */
    public static boolean widelyKnown(World world, int tech) {
        if (tech == World.NONE) {
            return true;
        }
        int alive = 0;
        int know = 0;
        for (int player = 0; player < world.playerCount(); player++) {
            if (world.playerAlive(player)) {
                alive++;
                know += world.players().knows(player, tech) ? 1 : 0;
            }
        }
        return know * 2 > alive;
    }

    /**
     * Юнит игрока, вошедший в лагерь, разоряет его: лагерь исчезает, владелец юнита получает золото
     * ({@code BarbarianParams.campGold}). Зовут {@link UnitMovement#move} после шага и
     * {@link CombatRules#attack}, когда победитель занял клетку.
     *
     * @return разорён ли лагерь
     */
    static boolean disperse(World world, int unit) {
        int camp = world.barbarians().campAt(world.units().tile(unit));
        int owner = world.units().owner(unit);
        if (camp == World.NONE || owner == world.barbarianPlayer()) {
            return false;
        }
        world.barbarians().removeCamp(camp);
        world.players().setPlayerGold(owner, world.players().playerGold(owner) + world.rules().barbarians().campGold());
        return true;
    }
}

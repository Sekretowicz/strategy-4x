package dev.game4x.core.ai;

import dev.game4x.core.data.ExperienceLevel;
import dev.game4x.core.data.UnitDef;
import dev.game4x.core.grid.GridTopology;
import dev.game4x.core.mechanics.AirRules;
import dev.game4x.core.mechanics.CityProduction;
import dev.game4x.core.mechanics.CombatRules;
import dev.game4x.core.diplomacy.DiplomacyRules;
import dev.game4x.core.mechanics.TransportRules;
import dev.game4x.core.mechanics.UnitRules;
import dev.game4x.core.world.World;

import java.util.Arrays;
import java.util.List;

/**
 * Грубая оценка сухопутных армий всех игроков и варваров — по ней ИИ решает, сколько войск ему нужно.
 * ИИ знает чужие армии целиком, тумана для него нет.
 *
 * <p>Сила юнита — атака и защита его типа, умноженные на опыт и скорость:
 * {@code опыт = (полное здоровье − здоровье низшего уровня + здоровье начального) / здоровье начального}
 * (элита вдвое ценнее новобранца), {@code скорость = (ходы + 1) / 2} (три хода вдвое ценнее одного).
 * Здоровье берётся полное, а не нынешнее: раненая армия — не повод строить меньше. Авиация в армию не считается (у неё {@link #strike}, {@link #airThreat}). Боевые
 * корабли — отдельно, флотом ({@link #navy}): городов они не берут, но топят транспорты и обстреливают берег.
 *
 * <p>Все силы — в сотых ({@link #SCALE}). Снимок: после изменения мира брать новый.
 */
public final class MilitaryPower {

    /** Во столько раз сила здесь крупнее произведения атаки на множители. */
    public static final int SCALE = 100;

    private final World world;
    private final int overseasPercent;
    private final int warPercent;
    /** По номеру игрока; последний — варвары. */
    private final long[] attack;
    private final long[] defense;
    private final long[] navy;
    /** Сила бомбёжки игрока, число самолётов и мест на палубах. */
    private final long[] strike;
    private final int[] planes;
    private final int[] decks;
    /** Сильнейший бомбардировщик, которого игрок может строить: сила вылета и радиус. */
    private final int[] bestBomber;
    private final int[] bestReach;
    /** Дальность самых дальних бомбардировщиков игрока, какие у него уже есть. */
    private final int[] strikeReach;

    /**
     * @param overseasPercent какую долю силы соперника считать, когда у него нет города (у варваров —
     *                        лагеря) на одном материке с городом игрока
     * @param warPercent      во сколько процентов считать силу соперника, с которым игрок воюет
     */
    public MilitaryPower(World world, int overseasPercent, int warPercent) {
        this.world = world;
        this.overseasPercent = overseasPercent;
        this.warPercent = warPercent;
        attack = new long[world.playerCount() + 1];
        defense = new long[world.playerCount() + 1];
        navy = new long[world.playerCount() + 1];
        strike = new long[world.playerCount() + 1];
        planes = new int[world.playerCount() + 1];
        decks = new int[world.playerCount() + 1];
        bestBomber = new int[world.playerCount() + 1];
        bestReach = new int[world.playerCount() + 1];
        strikeReach = new int[world.playerCount() + 1];
        for (int unit = 0; unit < world.units().slots(); unit++) {
            if (!world.units().exists(unit)) {
                continue;
            }
            if (world.units().sea(unit)) {
                if (Forces.warship(world.units().def(unit))) {
                    navy[world.units().owner(unit)] += naval(world.units().def(unit)) * factor(world, unit);
                }
                decks[world.units().owner(unit)] += TransportRules.isCarrier(world.units().def(unit))
                        ? world.units().def(unit).capacity() : 0;
                continue;
            }
            if (world.units().air(unit)) {
                planes[world.units().owner(unit)]++;
                strike[world.units().owner(unit)] += AirRules.bomber(world.units().def(unit))
                        ? bomb(world.units().def(unit)) * factor(world, unit) : 0;
                if (AirRules.bomber(world.units().def(unit))) {
                    strikeReach[world.units().owner(unit)] = Math.max(strikeReach[world.units().owner(unit)],
                            world.units().def(unit).range());
                }
                continue;
            }
            UnitDef def = world.units().def(unit);
            long factor = factor(world, unit);
            attack[world.units().owner(unit)] += def.attack() * factor;
            defense[world.units().owner(unit)] += def.defense() * factor;
        }
        for (int city = 0; city < world.cities().count(); city++) {
            int owner = world.cities().owner(city);
            if (owner >= world.playerCount() || bestBomber[owner] > 0) {
                continue;
            }
            for (int type = 0; type < world.unitTypes().size(); type++) {
                UnitDef def = world.unitTypes().get(type);
                if (AirRules.bomber(def) && bomb(def) > bestBomber[owner]
                        && CityProduction.canBuild(world, city, type) == CityProduction.Build.OK) {
                    bestBomber[owner] = bomb(def);
                    bestReach[owner] = def.range();
                }
            }
        }
    }

    /** Сила вылета: обстрел со скорострельностью. */
    public static int bomb(UnitDef def) {
        return def.bombard() * Math.max(1, def.rateOfFire());
    }

    /** Сила бомбёжки игрока, с опытом. */
    public long strike(int player) {
        return strike[player];
    }

    /** Сколько у игрока самолётов. */
    public int planes(int player) {
        return planes[player];
    }

    /** Сколько у игрока мест на палубах. */
    public int decks(int player) {
        return decks[player];
    }

    /**
     * Чем враг может бомбить клетку: его бомбардировщики в радиусе и, если до клетки достаёт его город, сильнейший
     * бомбардировщик, которого он может построить (одним вылетом): город под ударом и до первого налёта.
     */
    public long airThreat(int player, int tile) {
        GridTopology grid = world.map().grid();
        long threat = 0;
        for (int unit = 0; unit < world.units().slots(); unit++) {
            if (world.units().exists(unit) && world.units().air(unit) && world.units().owner(unit) != player
                    && AirRules.bomber(world.units().def(unit)) && DiplomacyRules.atWar(world, player, world.units().owner(unit))
                    && grid.distance(world.units().tile(unit), tile) <= world.units().def(unit).range()) {
                threat += bomb(world.units().def(unit));
            }
        }
        for (int rival = 0; rival < world.playerCount(); rival++) {
            if (rival == player || bestBomber[rival] == 0 || !world.diplomacy().atWar(player, rival)) {
                continue;
            }
            for (int city = 0; city < world.cities().count(); city++) {
                if (world.cities().owner(city) == rival && grid.distance(world.cities().tile(city), tile) <= bestReach[rival]) {
                    threat += bestBomber[rival];
                    break;
                }
            }
        }
        return threat;
    }

    /**
     * Сколько бомбардировщиков соседей может дотянуться до клетки: вся бомбёжка ({@link #strike}, в силе вылета)
     * каждого соперника, у которого есть город в радиусе его бомбардировщиков (уже построенных или лучших, каких он
     * может строить), — враг целиком, тот, с кем мир, — долей {@code peacePercent}, с кем мир закреплён, — никак. Не
     * где самолёты сейчас ({@link #airThreat}), а чем город могут бомбить: истребители нужны заранее, а не после
     * первого налёта.
     */
    public long airMenace(int player, int tile, int peacePercent) {
        GridTopology grid = world.map().grid();
        long menace = 0;
        for (int rival = 0; rival < world.playerCount(); rival++) {
            int reach = Math.max(strikeReach[rival], bestReach[rival]);
            if (rival == player || strike[rival] == 0 || reach == 0 || DiplomacyRules.lockedPeace(world, player, rival)) {
                continue;
            }
            for (int city = 0; city < world.cities().count(); city++) {
                if (world.cities().owner(city) == rival && grid.distance(world.cities().tile(city), tile) <= reach) {
                    long sum = strike[rival] / 100;
                    menace += world.diplomacy().atWar(player, rival) ? sum : sum * peacePercent / 100;
                    break;
                }
            }
        }
        return menace;
    }

    /** {@link #airThreat} всех клеток сразу, по номеру клетки: так стоянку флота ищут без обхода юнитов на клетку. */
    public long[] airThreatMap(int player) {
        GridTopology grid = world.map().grid();
        long[] threat = new long[grid.tileCount()];
        int[] area = new int[0];
        for (int unit = 0; unit < world.units().slots(); unit++) {
            if (world.units().exists(unit) && world.units().air(unit) && world.units().owner(unit) != player
                    && AirRules.bomber(world.units().def(unit)) && DiplomacyRules.atWar(world, player, world.units().owner(unit))) {
                area = spread(grid, threat, world.units().tile(unit), world.units().def(unit).range(), bomb(world.units().def(unit)),
                        null, area);
            }
        }
        boolean[] reached = new boolean[grid.tileCount()];
        for (int rival = 0; rival < world.playerCount(); rival++) {
            if (rival == player || bestBomber[rival] == 0 || !world.diplomacy().atWar(player, rival)) {
                continue;
            }
            Arrays.fill(reached, false);
            for (int city = 0; city < world.cities().count(); city++) {
                if (world.cities().owner(city) == rival) {
                    area = spread(grid, threat, world.cities().tile(city), bestReach[rival], bestBomber[rival], reached, area);
                }
            }
        }
        return threat;
    }

    /**
     * {@link #airCover} всех клеток сразу, без самолётов на палубах: они уходят вместе с авианосцем, и их
     * прикрытие считает тот, кто ведёт корабль.
     */
    public static long[] airCoverMap(World world, int player) {
        GridTopology grid = world.map().grid();
        long[] cover = new long[grid.tileCount()];
        int[] area = new int[0];
        for (int unit = 0; unit < world.units().slots(); unit++) {
            if (world.units().exists(unit) && world.units().owner(unit) == player && AirRules.fighter(world.units().def(unit))
                    && world.units().carrier(unit) == World.NONE) {
                area = spread(grid, cover, world.units().tile(unit), AirRules.interceptRange(world.units().def(unit)),
                        world.units().def(unit).attack(), null, area);
            }
        }
        return cover;
    }

    /**
     * Прибавляет силу ко всем клеткам в радиусе; с {@code once} — только к тем, что ещё не отмечены (одна прибавка
     * на соперника, сколько бы его городов ни доставало), и отмечает их.
     *
     * @return буфер клеток, тот же или больше
     */
    private static int[] spread(GridTopology grid, long[] map, int center, int radius, long power, boolean[] once,
                                int[] area) {
        int side = 2 * radius + 1;
        int[] buffer = area.length < side * side ? new int[side * side] : area;
        int count = grid.area(center, radius, buffer);
        for (int i = 0; i < count; i++) {
            int tile = buffer[i];
            if (once == null) {
                map[tile] += power;
            } else if (!once[tile]) {
                once[tile] = true;
                map[tile] += power;
            }
        }
        return buffer;
    }

    /** Атака истребителей игрока, которым клетка в пределах перехвата. */
    public static long airCover(World world, int player, int tile) {
        GridTopology grid = world.map().grid();
        long cover = 0;
        for (int unit = 0; unit < world.units().slots(); unit++) {
            if (world.units().exists(unit) && world.units().owner(unit) == player && AirRules.fighter(world.units().def(unit))
                    && grid.distance(world.units().tile(unit), tile) <= AirRules.interceptRange(world.units().def(unit))) {
                cover += world.units().def(unit).attack();
            }
        }
        return cover;
    }

    /** Множитель опыта и скорости юнита, в сотых; у гражданского — ноль. */
    public static long factor(World world, int unit) {
        int full = world.units().maxHitPoints(unit);
        return full <= 0 ? 0 : factor(world, world.units().def(unit), full);
    }

    /** Множитель только что построенного юнита этого типа (опыт стартовый), в сотых. */
    public static long fresh(World world, UnitDef def) {
        return factor(world, def, def.hitPoints());
    }

    private static long factor(World world, UnitDef def, int full) {
        int start = def.hitPoints();
        List<ExperienceLevel> levels = world.rules().experience();
        int lowest = levels.isEmpty() ? start : Math.max(1, start + levels.get(0).hitPoints()
                - levels.get(world.rules().startExperience()).hitPoints());
        return (long) SCALE * (full - lowest + start) * (def.moves() + 1) / (start * 2L);
    }

    /**
     * Атака чужих сухопутных юнитов не дальше {@code radius} клеток от клетки игрока: то, от чего городу
     * защищаться сейчас. С другого материка считаются только те, кого уже везут корабли: войско за проливом
     * без транспорта до города не дойдёт. Враг и варвары считаются целиком, с кем мир — долей
     * {@code peacePercent}, с кем мир закреплён ({@link DiplomacyRules#lockedPeace}) — никак: напасть он не может.
     * Сила — {@link CombatRules#attackPower}, в тех же единицах, что {@link CombatRules#defensePower}.
     */
    public static long attackNear(World world, int player, int tile, int radius, int peacePercent) {
        GridTopology grid = world.map().grid();
        int continent = world.continentOf(tile);
        long power = 0;
        for (int unit = 0; unit < world.units().slots(); unit++) {
            if (!world.units().exists(unit) || world.units().owner(unit) == player
                    || DiplomacyRules.lockedPeace(world, player, world.units().owner(unit))) {
                continue;
            }
            UnitDef def = world.units().def(unit);
            int at = world.units().tile(unit);
            if (def.attack() <= 0 || def.tags().contains(UnitRules.TAG_SEA) || def.tags().contains(UnitRules.TAG_AIR)
                    || grid.distance(tile, at) > radius
                    || world.units().carrier(unit) == World.NONE && world.continentOf(at) != continent) {
                continue;
            }
            long attack = CombatRules.attackPower(world, unit);
            power += DiplomacyRules.atWar(world, player, world.units().owner(unit)) ? attack : attack * peacePercent / 100;
        }
        return power;
    }

    /** Сила боевого корабля: атака, защита и обстрел со скорострельностью — корабль и топит, и бьёт по берегу. */
    public static int naval(UnitDef def) {
        return def.attack() + def.defense() + def.bombard() * Math.max(1, def.rateOfFire());
    }

    /** Сила боевых кораблей игрока ({@link #naval}, с опытом и скоростью). */
    public long navy(int player) {
        return navy[player];
    }

    /**
     * С каким флотом игроку тягаться на море: сильнейший чужой, флот врага — с надбавкой войны. Моря общие:
     * доли «с другого материка» здесь нет — флот за проливом как раз и доплывёт. С кем мир закреплён — не в счёт.
     */
    public long navalThreat(int player) {
        return navalThreat(player, 100);
    }

    /** {@link #navalThreat}, где флот того, с кем мир, считается долей {@code peacePercent}. */
    public long navalThreat(int player, int peacePercent) {
        long worst = 0;
        for (int rival = 0; rival < navy.length; rival++) {
            if (rival != player && !DiplomacyRules.lockedPeace(world, player, rival)) {
                worst = Math.max(worst, world.diplomacy().atWar(player, rival) ? navy[rival] * warPercent / 100
                        : navy[rival] * peacePercent / 100);
            }
        }
        return worst;
    }

    /**
     * Сильнейший чужой флот, с которым игроку мериться, строя корабли: флот врага — целиком, того, с кем мир, —
     * долей {@code peacePercent}. Без надбавки войны: с ней флот врага втрое и «своего хватает» не наступало
     * никогда («WWII in the Pacific»: у морских держав нажим на море весь бой держался на 75–90 %). С кем мир
     * закреплён — не в счёт: его флот не нападёт никогда (союзник по сценарию, вечный мир плейтеста).
     */
    public long rivalFleet(int player, int peacePercent) {
        long worst = 0;
        for (int rival = 0; rival < navy.length; rival++) {
            if (rival != player && !DiplomacyRules.lockedPeace(world, player, rival)) {
                worst = Math.max(worst, world.diplomacy().atWar(player, rival) ? navy[rival] : navy[rival] * peacePercent / 100);
            }
        }
        return worst;
    }

    /** Сумма атаки армии игрока. */
    public long attack(int player) {
        return attack[player];
    }

    /** Сумма защиты армии игрока. */
    public long defense(int player) {
        return defense[player];
    }

    /** Общая сила армии: атака весит в полтора раза больше защиты, как у военного советника Civ3. */
    public long strength(int player) {
        return attack[player] * 3 / 2 + defense[player];
    }

    /**
     * От какой атаки игроку защищаться: наибольшая среди соперников; заморская — долей, врага — с надбавкой; с кем мир
     * закреплён — не в счёт.
     */
    public long threat(int player) {
        return worst(player, attack, 100);
    }

    /**
     * Какую защиту игроку пробивать, вздумай он напасть: наибольшая среди соперников, с теми же поправками; на того, с
     * кем мир закреплён, напасть нельзя — не в счёт.
     */
    public long resistance(int player) {
        return worst(player, defense, 100);
    }

    /** {@link #resistance}, где защита того, с кем мир, считается долей {@code peacePercent}. */
    public long resistance(int player, int peacePercent) {
        return worst(player, defense, peacePercent);
    }

    private long worst(int player, long[] power, int peacePercent) {
        long worst = 0;
        for (int rival = 0; rival < power.length; rival++) {
            if (rival == player || power[rival] == 0 || DiplomacyRules.lockedPeace(world, player, rival)) {
                continue;
            }
            long weighed = neighbors(player, rival) ? power[rival] : power[rival] * overseasPercent / 100;
            worst = Math.max(worst, world.diplomacy().atWar(player, rival) ? weighed * warPercent / 100
                    : weighed * peacePercent / 100);
        }
        return worst;
    }

    /** Есть ли у соперника город (у варваров — лагерь) на материке, где стоит город игрока. */
    private boolean neighbors(int player, int rival) {
        boolean barbarians = rival == world.barbarianPlayer();
        for (int city = 0; city < world.cities().count(); city++) {
            if (world.cities().owner(city) != player) {
                continue;
            }
            int continent = world.continentOf(world.cities().tile(city));
            for (int camp = 0; barbarians && camp < world.barbarians().campCount(); camp++) {
                if (world.continentOf(world.barbarians().campTile(camp)) == continent) {
                    return true;
                }
            }
            for (int other = 0; !barbarians && other < world.cities().count(); other++) {
                if (world.cities().owner(other) == rival && world.continentOf(world.cities().tile(other)) == continent) {
                    return true;
                }
            }
        }
        return false;
    }
}

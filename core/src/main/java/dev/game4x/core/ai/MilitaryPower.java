package dev.game4x.core.ai;

import dev.game4x.core.data.ExperienceLevel;
import dev.game4x.core.data.UnitDef;
import dev.game4x.core.grid.GridTopology;
import dev.game4x.core.rules.CombatRules;
import dev.game4x.core.diplomacy.DiplomacyRules;
import dev.game4x.core.rules.UnitRules;
import dev.game4x.core.world.World;

import java.util.List;

/**
 * Грубая оценка сухопутных армий всех игроков и варваров — по ней ИИ решает, сколько войск ему нужно.
 * ИИ знает чужие армии целиком, тумана для него нет.
 *
 * <p>Сила юнита — атака и защита его типа, умноженные на опыт и скорость:
 * {@code опыт = (полное здоровье − здоровье низшего уровня + здоровье начального) / здоровье начального}
 * (элита вдвое ценнее новобранца), {@code скорость = (ходы + 1) / 2} (три хода вдвое ценнее одного).
 * Здоровье берётся полное, а не нынешнее: раненая армия — не повод строить меньше. Авиация не считается. Боевые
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
        for (int unit = 0; unit < world.unitSlots(); unit++) {
            if (!world.unitExists(unit)) {
                continue;
            }
            if (world.unitSea(unit)) {
                if (Forces.warship(world.unitDef(unit))) {
                    navy[world.unitOwner(unit)] += naval(world.unitDef(unit)) * factor(world, unit);
                }
                continue;
            }
            if (world.unitAir(unit)) {
                continue;
            }
            UnitDef def = world.unitDef(unit);
            long factor = factor(world, unit);
            attack[world.unitOwner(unit)] += def.attack() * factor;
            defense[world.unitOwner(unit)] += def.defense() * factor;
        }
    }

    /** Множитель опыта и скорости юнита, в сотых; у гражданского — ноль. */
    public static long factor(World world, int unit) {
        int full = world.unitMaxHitPoints(unit);
        if (full <= 0) {
            return 0;
        }
        UnitDef def = world.unitDef(unit);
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
     * {@code peacePercent}. Сила — {@link CombatRules#attackPower}, в тех же единицах, что
     * {@link CombatRules#defensePower}.
     */
    public static long attackNear(World world, int player, int tile, int radius, int peacePercent) {
        GridTopology grid = world.map().grid();
        int continent = world.continentOf(tile);
        long power = 0;
        for (int unit = 0; unit < world.unitSlots(); unit++) {
            if (!world.unitExists(unit) || world.unitOwner(unit) == player) {
                continue;
            }
            UnitDef def = world.unitDef(unit);
            int at = world.unitTile(unit);
            if (def.attack() <= 0 || def.tags().contains(UnitRules.TAG_SEA) || def.tags().contains(UnitRules.TAG_AIR)
                    || grid.distance(tile, at) > radius
                    || world.unitCarrier(unit) == World.NONE && world.continentOf(at) != continent) {
                continue;
            }
            long attack = CombatRules.attackPower(world, unit);
            power += DiplomacyRules.atWar(world, player, world.unitOwner(unit)) ? attack : attack * peacePercent / 100;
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
     * доли «с другого материка» здесь нет — флот за проливом как раз и доплывёт.
     */
    public long navalThreat(int player) {
        long worst = 0;
        for (int rival = 0; rival < navy.length; rival++) {
            if (rival != player) {
                worst = Math.max(worst, world.atWar(player, rival) ? navy[rival] * warPercent / 100 : navy[rival]);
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

    /** От какой атаки игроку защищаться: наибольшая среди соперников; заморская — долей, врага — с надбавкой. */
    public long threat(int player) {
        return worst(player, attack);
    }

    /** Какую защиту игроку пробивать, вздумай он напасть: наибольшая среди соперников, с теми же поправками. */
    public long resistance(int player) {
        return worst(player, defense);
    }

    private long worst(int player, long[] power) {
        long worst = 0;
        for (int rival = 0; rival < power.length; rival++) {
            if (rival == player || power[rival] == 0) {
                continue;
            }
            long weighed = neighbors(player, rival) ? power[rival] : power[rival] * overseasPercent / 100;
            worst = Math.max(worst, world.atWar(player, rival) ? weighed * warPercent / 100 : weighed);
        }
        return worst;
    }

    /** Есть ли у соперника город (у варваров — лагерь) на материке, где стоит город игрока. */
    private boolean neighbors(int player, int rival) {
        boolean barbarians = rival == world.barbarianPlayer();
        for (int city = 0; city < world.cityCount(); city++) {
            if (world.cityOwner(city) != player) {
                continue;
            }
            int continent = world.continentOf(world.cityTile(city));
            for (int camp = 0; barbarians && camp < world.campCount(); camp++) {
                if (world.continentOf(world.campTile(camp)) == continent) {
                    return true;
                }
            }
            for (int other = 0; !barbarians && other < world.cityCount(); other++) {
                if (world.cityOwner(other) == rival && world.continentOf(world.cityTile(other)) == continent) {
                    return true;
                }
            }
        }
        return false;
    }
}

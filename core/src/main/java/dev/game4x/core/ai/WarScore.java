package dev.game4x.core.ai;

import dev.game4x.core.data.UnitOrder;
import dev.game4x.core.diplomacy.DiplomacyRules;
import dev.game4x.core.diplomacy.WarRules;
import dev.game4x.core.world.World;

/**
 * Как идёт война для ИИ и сколько ему стоит мир. Чистые функции над счётом войны ({@link WarRules}) и армиями
 * ({@link MilitaryPower}), без состояния.
 *
 * <p>Успехи стороны — в «убитых»: сухопутные юниты, убитые у врага, плюс {@link Weights#cityKills} за каждый взятый и
 * удержанный город, {@link Weights#razeKills} за разрушенный и по одному за {@link Weights#tilesPerKill} отнятых клеток.
 * Перевес ({@link #balance}, от −1 до 1) — среднее из перевеса успехов {@code (свои − чужие) / (свои + чужие + 2)} и
 * перевеса сил с союзниками {@code 2 × своя / (своя + чужая) − 1}. На кону ({@link #stakes}) — успехи обеих сторон,
 * убыль клеток и соприкасающиеся клетки (по одной на {@link Weights#contestedPerKill}).
 *
 * <p>Желание мира ({@link #desire}): {@code усталость × (1 + затишье) + проигрыш × (1 − затишье) + цена потерь − пыл}.
 * Затишье — {@code calm / (calm + на кону)}: без общей границы и без потерь оно — единица. Усталость —
 * {@code t³ / (t³ + T³)}, где {@code t} — сколько ходов ни одна сторона не взяла и не разрушила город другой
 * ({@code WarRules.stalled}), {@code T} — {@link Weights#stallTurns}: первые ходы войны мира почти не дают, а война
 * без перемен через несколько десятков ходов кончается; взятый город заводит часы заново, так что война, где одна
 * сторона берёт города, идёт, пока та не устанет или другая не запросит мира. В формальной войне (затишье — единица)
 * усталость вдвое: без границы воевать незачем. Проигрыш — минус перевес; проигрывающий ценит мир в
 * {@link Weights#lossPercent} процентов (ему есть что терять: города), выигрывающий — хочет за мир плату, но тем
 * меньше, чем дольше война без перемен ({@code × (1 − усталость)}): перевес, который городов не приносит, — не
 * выигрыш, а бедному проигравшему иначе вечно нечем заплатить. Цена потерь —
 * {@code потери / (потери + K)}: свои сухопутные юниты, убитые этим врагом за войну, голым числом (в каждой эпохе
 * юниты свои), {@code K} — {@link Weights#lossesHalf}. Пыл — {@link Weights#zealPercent}: без причины воюющий мира
 * сразу не ищет; у того, чей поход на врага уже выступил, — вдвое: идущий поход миром не кончается.
 *
 * <p>В золоте ({@link #peaceGain}) — желание × цена мира ({@code DiplomacyParams.peaceWorth}) за каждый свой город:
 * плюс — ИИ мир хочет и готов за него платить, минус — хочет плату.
 */
public final class WarScore {

    /**
     * Числа оценки войны. Наши, до плейтестов.
     *
     * @param cityKills        скольким убитым равен взятый и удержанный город
     * @param razeKills        скольким убитым равен разрушенный город
     * @param tilesPerKill     сколько отнятых клеток — один убитый
     * @param contestedPerKill сколько соприкасающихся клеток добавляют на кону одного убитого
     * @param calm             при скольких «убитых» на кону затишье — половина
     * @param zealPercent      пыл воюющего в процентах цены мира
     * @param lossPercent      во сколько процентов проигрывающий ценит свой проигрыш
     * @param stallTurns       за сколько ходов без взятого или разрушенного города усталость — половина
     * @param lossesHalf       при скольких своих убитых сухопутных юнитах цена потерь — половина цены мира
     */
    public record Weights(int cityKills, int razeKills, int tilesPerKill, int contestedPerKill, int calm,
                          int zealPercent, int lossPercent, int stallTurns, int lossesHalf) {

        public static final Weights DEFAULT = new Weights(4, 6, 4, 8, 3, 50, 200, 60, 20);
    }

    private WarScore() {
    }

    /** Успехи {@code player} в войне с {@code enemy}, в «убитых». */
    static double gains(World world, int player, int enemy, Weights weights) {
        return WarRules.kills(world, player, enemy)
                + (double) weights.cityKills() * WarRules.citiesHeld(world, player, enemy)
                + (double) weights.razeKills() * WarRules.razed(world, player, enemy)
                + Math.max(0, WarRules.tilesGained(world, player, enemy)) / (double) weights.tilesPerKill();
    }

    /** Сколько на кону в войне пары, в «убитых»: успехи обеих сторон, убыль клеток и соприкасающиеся клетки. */
    static double stakes(World world, int player, int enemy, Weights weights) {
        int lost = Math.max(0, -WarRules.tilesGained(world, player, enemy))
                + Math.max(0, -WarRules.tilesGained(world, enemy, player));
        return gains(world, player, enemy, weights) + gains(world, enemy, player, weights)
                + lost / (double) weights.tilesPerKill()
                + WarRules.contested(world, player, enemy) / (double) weights.contestedPerKill();
    }

    /** Сила стороны в войне: своя армия и армии союзников против этого врага ({@link WarRules#allies}). */
    static long side(World world, int player, int enemy, MilitaryPower power) {
        long sum = power.strength(player);
        for (int ally = 0; ally < world.playerCount(); ally++) {
            if (ally != player && ally != enemy && world.diplomacy().atWar(ally, enemy)
                    && DiplomacyRules.allied(world, player, ally, enemy)) {
                sum += power.strength(ally);
            }
        }
        return sum;
    }

    /** Перевес {@code player} в войне с {@code enemy}: от −1 (проигрывает всё) до 1. */
    public static double balance(World world, int player, int enemy, MilitaryPower power, Weights weights) {
        double mine = gains(world, player, enemy, weights);
        double theirs = gains(world, enemy, player, weights);
        double progress = (mine - theirs) / (mine + theirs + 2);
        long own = side(world, player, enemy, power);
        long rival = side(world, enemy, player, power);
        double share = own + rival == 0 ? 0.5 : (double) own / (own + rival);
        return (progress + 2 * share - 1) / 2;
    }

    /** Желание мира у {@code player} в войне с {@code enemy}, в долях цены мира (см. класс). */
    public static double desire(World world, int player, int enemy, MilitaryPower power, Weights weights) {
        double calm = weights.calm() / (weights.calm() + stakes(world, player, enemy, weights));
        double balance = balance(world, player, enemy, power, weights);
        double tired = tired(world, player, enemy, weights);
        double loss = balance < 0 ? -balance * weights.lossPercent() / 100.0 : -balance * (1 - tired);
        double zeal = weights.zealPercent() / 100.0 * (attacking(world, player, enemy) ? 2 : 1);
        return tired * (1 + calm) + loss * (1 - calm) + bleeding(world, player, enemy, weights) - zeal;
    }

    /** Усталость от войны без перемен: {@code t³ / (t³ + T³)}, от 0 до 1 (см. класс). */
    static double tired(World world, int player, int enemy, Weights weights) {
        double t = WarRules.stalled(world, player, enemy) / (double) weights.stallTurns();
        double cube = t * t * t;
        return cube / (cube + 1);
    }

    /** Цена своих потерь: {@code потери / (потери + K)}, от 0 до 1 (см. класс). */
    static double bleeding(World world, int player, int enemy, Weights weights) {
        int lost = WarRules.kills(world, enemy, player);
        return lost / (double) (lost + weights.lossesHalf());
    }

    /**
     * Сколько мир стоит для {@code ai}, в золоте: плюс — хочет и заплатит до стольких, минус — хочет столько платы.
     */
    public static long peaceGain(World world, int ai, int enemy, MilitaryPower power) {
        long base = (long) world.rules().diplomacy().peaceWorth() * Math.max(1, world.cityCountOf(ai));
        return Math.round(base * desire(world, ai, enemy, power, Weights.DEFAULT));
    }

    /** Выступил ли поход {@code player} на город {@code enemy}: юнит с приказом похода уже в пути. */
    static boolean attacking(World world, int player, int enemy) {
        for (int unit = 0; unit < world.units().slots(); unit++) {
            if (!world.units().exists(unit) || world.units().owner(unit) != player
                    || world.units().orderJob(unit) != Forces.UNDER_WAY
                    || world.units().order(unit) != UnitOrder.ASSAULT.ordinal()
                    && world.units().order(unit) != UnitOrder.FERRY.ordinal()) {
                continue;
            }
            int city = world.cityAt(world.units().goal(unit));
            if (city != World.NONE && world.cities().owner(city) == enemy) {
                return true;
            }
        }
        return false;
    }
}

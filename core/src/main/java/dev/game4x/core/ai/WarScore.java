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
 * <p>Желание мира ({@link #desire}): {@code усталость × (затишье + weary) + проигрыш × (1 − затишье) − пыл × (1 −
 * усталость)}. Затишье — {@code calm / (calm + на кону)}: без общей границы и без потерь оно — единица, и формальная
 * война кончается миром даром через несколько ходов. Усталость — {@code ходы / (ходы + tireTurns)}. Проигрыш — минус
 * перевес; проигрывающий ценит мир в {@link Weights#lossPercent} процентов (ему есть что терять: города), выигрывающий —
 * хочет за мир плату. Пыл — {@link Weights#zealPercent}, у того, чей поход на врага уже выступил, — вдвое: свежая
 * война, а тем более идущий поход, миром сразу не кончаются.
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
     * @param tireTurns        за сколько ходов войны усталость — половина
     * @param wearyPercent     сколько процентов цены мира усталость прибавляет и без затишья
     * @param zealPercent      пыл свежей войны в процентах цены мира
     * @param lossPercent      во сколько процентов проигрывающий ценит свой проигрыш
     */
    public record Weights(int cityKills, int razeKills, int tilesPerKill, int contestedPerKill, int calm,
                          int tireTurns, int wearyPercent, int zealPercent, int lossPercent) {

        public static final Weights DEFAULT = new Weights(4, 6, 4, 8, 3, 10, 30, 50, 200);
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
            if (ally != player && ally != enemy && world.atWar(ally, enemy)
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
        int turns = WarRules.turns(world, player, enemy);
        double tired = turns / (double) (turns + weights.tireTurns());
        double balance = balance(world, player, enemy, power, weights);
        double loss = balance < 0 ? -balance * weights.lossPercent() / 100.0 : -balance;
        double zeal = weights.zealPercent() / 100.0 * (attacking(world, player, enemy) ? 2 : 1);
        return tired * (calm + weights.wearyPercent() / 100.0) + loss * (1 - calm) - zeal * (1 - tired);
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
        for (int unit = 0; unit < world.unitSlots(); unit++) {
            if (!world.unitExists(unit) || world.unitOwner(unit) != player
                    || world.unitOrderJob(unit) != Forces.UNDER_WAY
                    || world.unitOrder(unit) != UnitOrder.ASSAULT.ordinal()
                    && world.unitOrder(unit) != UnitOrder.FERRY.ordinal()) {
                continue;
            }
            int city = world.cityAt(world.unitGoal(unit));
            if (city != World.NONE && world.cityOwner(city) == enemy) {
                return true;
            }
        }
        return false;
    }
}

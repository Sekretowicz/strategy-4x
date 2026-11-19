package dev.game4x.core.ai;

import dev.game4x.core.data.GovernmentDef;
import dev.game4x.core.rules.CityRules;
import dev.game4x.core.rules.CorruptionRules;
import dev.game4x.core.rules.GovernmentRules;
import dev.game4x.core.world.World;

import java.util.List;

/**
 * Выбор формы правления ИИ (решение пользователя от 2026-11-19, {@code docs/design/cities-government.md}, «Революции ИИ»).
 * Форма оценивается золотом за ход: минус потери торговли и щитов на коррупцию, минус плата за содержание юнитов сверх
 * бесплатных (щит стоит три, торговля и золото — два, как в {@code CitizenOracle}). Берётся наивыгоднейшая из доступных.
 * Революцию ИИ устраивает, когда выгода за {@link #HORIZON} ходов перекрывает потерю торговли за ход анархии; на войне не
 * устраивает вовсе. После анархии выбирает сразу.
 *
 * <p>Не оценивается пока: бонус к торговле и щитам от праздника (ИИ не празднует), усталость от войны, предел науки,
 * скорость рабочих — их в ядре нет или ИИ их не использует; длительность анархии постоянная (у религиозных — ход).
 * Поэтому ИИ выбирает по двум слагаемым: коррупции и содержанию юнитов.
 */
public final class GovernmentChoice {

    /** Цена щита и торговли в одних единицах, как в оценке расстановки жителей ({@code CitizenOracle}). */
    static final int SHIELD_PRICE = 3;
    static final int COMMERCE_PRICE = 2;
    /** На сколько ходов вперёд считается выгода от новой формы правления. */
    static final int HORIZON = 30;
    /** Как часто держава пересматривает форму правления: раз в столько ходов (со сдвигом по номеру игрока). */
    static final int PERIOD = 5;

    private GovernmentChoice() {
    }

    /** Оценка формы правления для державы, в сотых долях единицы за ход; больше — лучше. */
    public static long score(World world, int player, int government) {
        GovernmentDef def = world.rules().governments().get(government);
        CorruptionRules.Saving lost = CorruptionRules.lostUnder(world, player, def);
        long upkeep = (long) GovernmentRules.unitSupport(world, player, def) * COMMERCE_PRICE * 100;
        return -(lost.commerce() * COMMERCE_PRICE + lost.shields() * SHIELD_PRICE) - upkeep;
    }

    /**
     * Наилучшая из доступных форм правления; при равенстве оценок — прежняя (если она доступна), иначе с меньшим номером.
     * {@link World#NONE}, если выбрать не из чего.
     */
    public static int best(World world, int player) {
        int current = world.playerGovernment(player);
        int best = World.NONE;
        long bestScore = Long.MIN_VALUE;
        List<GovernmentDef> governments = world.rules().governments();
        for (int government = 0; government < governments.size(); government++) {
            if (!GovernmentRules.available(world, player, government)) {
                continue;
            }
            long score = score(world, player, government);
            if (score > bestScore || score == bestScore && government == current) {
                best = government;
                bestScore = score;
            }
        }
        return best;
    }

    /** Ход ИИ по форме правления: выбрать после анархии или устроить революцию, если она окупится. */
    public static void play(World world, int player) {
        if (world.rules().governments().isEmpty() || world.cityCountOf(player) == 0) {
            return;
        }
        if (GovernmentRules.awaitsChoice(world, player)) {
            int best = best(world, player);
            if (best != World.NONE) {
                GovernmentRules.adopt(world, player, best);
            }
            return;
        }
        if (GovernmentRules.inAnarchy(world, player) || world.turn() % PERIOD != player % PERIOD) {
            return;
        }
        for (int other = 0; other < world.playerCount(); other++) {
            if (other != player && world.atWar(player, other)) {
                return;
            }
        }
        int best = best(world, player);
        int current = world.playerGovernment(player);
        if (best == World.NONE || best == current || GovernmentRules.canRevolt(world, player)
                != GovernmentRules.Revolt.OK) {
            return;
        }
        long gain = score(world, player, best) - score(world, player, current);
        // Во время анархии вся торговля уходит впустую: потеря — торговля городов за ход анархии.
        long commerce = 0;
        for (int city = 0; city < world.cityCount(); city++) {
            if (world.cityOwner(city) == player) {
                commerce += CityRules.cityCommerce(world, city);
            }
        }
        int turns = world.rules().anarchyTurns();
        long cost = (long) turns * commerce * COMMERCE_PRICE * 100;
        if (gain * HORIZON > cost) {
            GovernmentRules.revolt(world, player);
        }
    }
}

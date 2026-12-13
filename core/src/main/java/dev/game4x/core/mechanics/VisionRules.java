package dev.game4x.core.mechanics;

import dev.game4x.core.diplomacy.DealRules;
import dev.game4x.core.world.World;

/**
 * Туман войны по Civ3: кто что видит, ведёт сам {@link World} (обзор юнитов, городов и территории меняется
 * вместе с ними), числа — {@code GameRules.vision}. Здесь — то, что складывается из этого обзора.
 *
 * <p>Обмен картами (в Civ3 — «карта мира» и «карта территории» в сделке, технология с
 * {@code TechDef.TAG_MAP_TRADE}) — пока только действие {@link #giveMap}: пунктом сделки ({@code DealRules})
 * оно не стало, ИИ его не ценит и не предлагает.
 */
public final class VisionRules {

    private VisionRules() {
    }

    /**
     * Игрок {@code from} отдаёт карту игроку {@code to}: каждая клетка, разведанная {@code from}, становится
     * разведанной у {@code to} с тем, что о ней знает {@code from}. Клетки, которые {@code to} видит сам, не
     * меняются; уже разведанные им, но скрытые — меняются, только если {@code from} видит их сейчас (иначе
     * неизвестно, чья память свежее).
     *
     * @param territoryOnly только клетки территории {@code from} («карта территории» Civ3)
     * @return сколько клеток {@code to} узнал или обновил
     */
    public static int giveMap(World world, int from, int to, boolean territoryOnly) {
        if (!world.vision().fog() || from == to) {
            return 0;
        }
        int learned = 0;
        int tiles = world.map().grid().tileCount();
        for (int tile = 0; tile < tiles; tile++) {
            if (!world.vision().explored(from, tile) || world.vision().visible(to, tile)
                    || territoryOnly && world.tileOwner(tile) != from
                    || world.vision().explored(to, tile) && !world.vision().visible(from, tile)) {
                continue;
            }
            world.vision().learnTile(to, tile, from);
            learned++;
        }
        return learned;
    }

    /** Сколько клеток разведал игрок. */
    public static int exploredCount(World world, int player) {
        int count = 0;
        int tiles = world.map().grid().tileCount();
        for (int tile = 0; tile < tiles; tile++) {
            count += world.vision().explored(player, tile) ? 1 : 0;
        }
        return count;
    }
}

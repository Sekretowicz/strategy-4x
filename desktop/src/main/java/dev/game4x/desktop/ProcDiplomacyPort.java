package dev.game4x.desktop;

import dev.game4x.core.ai.DealAi;
import dev.game4x.core.data.ResourceDef;
import dev.game4x.core.diplomacy.DealRules;
import dev.game4x.core.diplomacy.DiplomacyRules;
import dev.game4x.core.world.World;
import dev.game4x.renderproc.DiplomacyPort;
import dev.game4x.rendercommon.UnitNames;

import java.util.ArrayList;
import java.util.List;

/** Порт переговоров собственного рендера: правила и ИИ дёргаются здесь, на живом мире, а не в {@code render-proc}. */
final class ProcDiplomacyPort implements DiplomacyPort {

    private final World world;
    private final int me;
    private final int other;

    ProcDiplomacyPort(World world, int me, int other) {
        this.world = world;
        this.me = me;
        this.other = other;
    }

    @Override
    public long[] offerable(int giver, int taker) {
        return DealRules.offerable(world, giver, taker);
    }

    @Override
    public String itemName(long item) {
        int arg = DealRules.arg(item);
        return switch (DealRules.kind(item)) {
            case PEACE -> "Peace Treaty";
            case ROP -> "Right of Passage";
            case MPP -> "Mutual Protection Pact";
            case ALLIANCE -> "Alliance vs. " + playerName(arg);
            case EMBARGO -> "Embargo vs. " + playerName(arg);
            case CONTACT -> "Contact with " + playerName(arg);
            case WORLD_MAP -> "World Map";
            case TERRITORY_MAP -> "Territory Map";
            case RESOURCE -> world.map().resourceTypes().get(arg).name()
                    + (world.map().resourceTypes().get(arg).kind() == ResourceDef.Kind.LUXURY ? " (luxury)" : "");
            case GOLD -> "Gold";
            case GOLD_PER_TURN -> "Gold per turn";
            case TECH -> world.techs().get(arg).name();
            case CITY -> "City: " + world.cityName(arg);
            case WORKER -> "Worker: " + UnitNames.display(world.unitDef(arg).id());
        };
    }

    @Override
    public String playerName(int player) {
        return world.playerCiv(player) == null ? "Player " + (player + 1) : world.playerCiv(player).name();
    }

    @Override
    public boolean atWar() {
        return world.atWar(me, other);
    }

    @Override
    public boolean hasEmbassy() {
        return world.hasEmbassy(me, other);
    }

    @Override
    public DealAi.Verdict judge(long[] items) {
        return DealAi.judge(world, other, me, items);
    }

    @Override
    public boolean sign(long[] items) {
        return DealRules.sign(world, me, other, items) == DealRules.Offer.OK;
    }

    @Override
    public long[] counter(long[] asking) {
        return DealAi.counter(world, other, me, asking);
    }

    @Override
    public long[] bid(long[] giving) {
        return DealAi.bid(world, other, me, giving);
    }

    @Override
    public boolean canDeclareWar() {
        return DiplomacyRules.canDeclareWar(world, me, other) == DiplomacyRules.War.OK;
    }

    @Override
    public boolean declareWar() {
        return DiplomacyRules.declareWar(world, me, other) == DiplomacyRules.War.OK;
    }

    @Override
    public List<long[]> activeDeals() {
        List<long[]> rows = new ArrayList<>();
        for (int number = 0; number < world.dealSlots(); number++) {
            if (!world.dealExists(number) || !DealRules.party(world, number, me)
                    || !DealRules.party(world, number, other)) {
                continue;
            }
            for (long item : world.dealItems(number)) {
                rows.add(new long[] {number, item});
            }
        }
        return rows;
    }

    @Override
    public int turnsLeft(int deal) {
        return DealRules.turnsLeft(world, deal);
    }
}

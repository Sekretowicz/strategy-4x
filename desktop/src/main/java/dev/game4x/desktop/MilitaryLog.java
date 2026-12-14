package dev.game4x.desktop;

import dev.game4x.core.ai.Campaign;
import dev.game4x.core.ai.MilitaryTrace;
import dev.game4x.core.grid.GridTopology;
import dev.game4x.core.world.World;

/** Трасса военного ИИ для {@link AiTrace}: строка в консоль на каждое решение. */
final class MilitaryLog implements MilitaryTrace {

    private final World world;

    MilitaryLog(World world) {
        this.world = world;
    }

    private String who(Campaign campaign) {
        var civ = world.players().playerCiv(campaign.player());
        return "turn " + world.turn() + ": " + (civ == null ? "player " + campaign.player() : civ.id());
    }

    private String at(int tile) {
        GridTopology grid = world.map().grid();
        return grid.x(tile) + "," + grid.y(tile);
    }

    private String type(int unit) {
        return world.units().exists(unit) ? world.units().def(unit).id() : "unit " + unit;
    }

    @Override
    public void planned(Campaign campaign) {
        System.out.printf("%s plans to take %s at %s (%s, need %d, muster %s)%n", who(campaign),
                world.cities().name(campaign.city()), at(campaign.targetTile()),
                campaign.overseas() ? "by sea, landing " + at(campaign.landing()) : "by land",
                campaign.need(), at(campaign.muster()));
    }

    @Override
    public void launched(Campaign campaign, int units) {
        System.out.printf("%s launches %d units at %s%n", who(campaign), units, at(campaign.targetTile()));
    }

    @Override
    public void departed(Campaign campaign, int transports, int escorts, boolean selfEscorting) {
        System.out.printf("%s convoy leaves %s: %d transports, %d escorts%s%n", who(campaign), at(campaign.muster()),
                transports, escorts, escorts == 0 ? (selfEscorting ? " (self-escorting)" : " (UNGUARDED)") : "");
    }

    @Override
    public void sailed(Campaign campaign, int transport, int cargo, int escorts, boolean alone) {
        System.out.printf("%s %s with %d aboard at %s, %d escorts%s%n", who(campaign), type(transport), cargo,
                at(world.units().tile(transport)), escorts, alone ? " (ALONE)" : "");
    }

    @Override
    public void landed(Campaign campaign, int unit, int tile) {
        System.out.printf("%s %s lands at %s%n", who(campaign), type(unit), at(tile));
    }

    @Override
    public void attacked(Campaign campaign, int unit, int tile, boolean fromShip, boolean won) {
        System.out.printf("%s %s attacks %s%s: %s%n", who(campaign), type(unit), at(tile),
                fromShip ? " from a ship" : "", won ? "won" : "lost");
    }

    @Override
    public void hunted(int player, int ship, int tile, boolean won) {
        var civ = world.players().playerCiv(player);
        System.out.printf("turn %d: %s %s hunts a ship at %s: %s%n", world.turn(), civ == null ? "player " + player
                : civ.id(), type(ship), at(tile), won ? "won" : "lost");
    }

    @Override
    public void huntPlanned(int player, int camp, int units) {
        var civ = world.players().playerCiv(player);
        System.out.printf("turn %d: %s goes for the barbarian camp at %s with %d units%n", world.turn(),
                civ == null ? "player " + player : civ.id(), at(camp), units);
    }

    @Override
    public void huntEnded(int player, int camp, boolean cleared) {
        var civ = world.players().playerCiv(player);
        System.out.printf("turn %d: %s %s the barbarian camp at %s%n", world.turn(),
                civ == null ? "player " + player : civ.id(), cleared ? "cleared" : "gives up on", at(camp));
    }

    @Override
    public void bombarded(int player, int type, int tile, int hits, int kills) {
        var civ = world.players().playerCiv(player);
        System.out.printf("turn %d: %s %s bombards %s: %d hits, %d killed%n", world.turn(), civ == null
                ? "player " + player : civ.id(), world.unitTypes().get(type).id(), at(tile), hits, kills);
    }

    @Override
    public void bombed(int player, int type, int tile, int stopped, boolean shotDown, boolean interceptorLost,
                       int hits, int kills) {
        var civ = world.players().playerCiv(player);
        System.out.printf("turn %d: %s %s bombs %s: %s%s, %d hits, %d killed%n", world.turn(), civ == null
                ? "player " + player : civ.id(), world.unitTypes().get(type).id(), at(tile),
                new String[] {"got through", "intercepted", "stopped by a battery", "shot down by flak"}[stopped],
                shotDown ? " and lost" : interceptorLost ? ", interceptor downed" : "", hits, kills);
    }

    @Override
    public void captured(Campaign campaign) {
        System.out.printf("%s captures %s%n", who(campaign), world.cities().name(campaign.city()));
    }

    @Override
    public void abandoned(Campaign campaign) {
        System.out.printf("%s abandons the attack on %s%n", who(campaign), at(campaign.targetTile()));
    }
}

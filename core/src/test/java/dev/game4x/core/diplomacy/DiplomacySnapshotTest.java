package dev.game4x.core.diplomacy;

import dev.game4x.core.diplomacy.DealRules.Kind;
import dev.game4x.core.view.MapSnapshot;
import dev.game4x.core.world.World;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** Дипломатия в снимке для клиента: отношения по парам и действующие сделки. */
class DiplomacySnapshotTest {

    private final DiplomacyFixture fixture = new DiplomacyFixture();

    @Test
    void snapshotShowsRelationsAndDeals() {
        World world = fixture.acquainted();
        world.players().learn(0, DiplomacyFixture.MAP_MAKING);
        world.players().learn(1, DiplomacyFixture.MAP_MAKING);
        DiplomacyRules.establishEmbassy(world, 0, 1);
        DealRules.sign(world, 0, 1, new long[] {DealRules.item(Kind.ROP, 0),
                DealRules.item(Kind.GOLD_PER_TURN, 1, DealRules.NO_ARG, 3)});
        DealRules.sign(world, 0, 1, new long[] {DealRules.item(Kind.ALLIANCE, 1, 2, 0)});
        world.advanceTurn();

        MapSnapshot snapshot = MapSnapshot.of(world);

        assertThat(snapshot.hasContact(0, 1)).isTrue();
        assertThat(snapshot.hasEmbassy(0, 1)).isTrue();
        assertThat(snapshot.hasEmbassy(1, 0)).isFalse();
        assertThat(snapshot.rightOfPassage(1, 0)).isTrue();
        assertThat(snapshot.mutualProtection(0, 1)).isFalse();
        assertThat(snapshot.atWar(0, 2)).isTrue();
        assertThat(snapshot.atWar(0, 1)).isFalse();
        assertThat(snapshot.allied(1, 0, 2)).isTrue();
        assertThat(snapshot.dealCount()).isEqualTo(2);
        assertThat(snapshot.dealFirst(0)).isZero();
        assertThat(snapshot.dealSecond(0)).isEqualTo(1);
        assertThat(snapshot.dealTurnsLeft(0)).isEqualTo(19);
        assertThat(snapshot.dealItemCount(0)).isEqualTo(2);
        assertThat(DealRules.kind(snapshot.dealItem(0, 1))).isEqualTo(Kind.GOLD_PER_TURN);
        assertThat(snapshot.dealNumber(1)).isEqualTo(DealRules.find(world, 0, 1, Kind.ALLIANCE, 2));

        // Снимок — копия: отмена в мире его не меняет.
        DealRules.cancel(world, snapshot.dealNumber(0), 1);
        assertThat(snapshot.dealCount()).isEqualTo(2);
        assertThat(MapSnapshot.of(world).dealCount()).isEqualTo(1);
        assertThat(MapSnapshot.of(world).brokeDeal(1, 0)).isTrue();
    }

    @Test
    void snapshotShowsLockedRelations() {
        World world = fixture.acquainted();
        DiplomacyRules.lock(world, 0, 1, true);

        MapSnapshot snapshot = MapSnapshot.of(world);

        assertThat(snapshot.relationLocked(0, 1)).isTrue();
        assertThat(snapshot.relationLocked(1, 0)).isTrue();
        assertThat(snapshot.atWar(1, 0)).isTrue();
        assertThat(snapshot.relationLocked(0, 2)).isFalse();
    }
}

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

        assertThat(snapshot.diplomacy().hasContact(0, 1)).isTrue();
        assertThat(snapshot.diplomacy().hasEmbassy(0, 1)).isTrue();
        assertThat(snapshot.diplomacy().hasEmbassy(1, 0)).isFalse();
        assertThat(snapshot.diplomacy().rightOfPassage(1, 0)).isTrue();
        assertThat(snapshot.diplomacy().mutualProtection(0, 1)).isFalse();
        assertThat(snapshot.diplomacy().atWar(0, 2)).isTrue();
        assertThat(snapshot.diplomacy().atWar(0, 1)).isFalse();
        assertThat(snapshot.diplomacy().allied(1, 0, 2)).isTrue();
        assertThat(snapshot.diplomacy().dealCount()).isEqualTo(2);
        assertThat(snapshot.diplomacy().dealFirst(0)).isZero();
        assertThat(snapshot.diplomacy().dealSecond(0)).isEqualTo(1);
        assertThat(snapshot.diplomacy().dealTurnsLeft(0)).isEqualTo(19);
        assertThat(snapshot.diplomacy().dealItemCount(0)).isEqualTo(2);
        assertThat(DealRules.kind(snapshot.diplomacy().dealItem(0, 1))).isEqualTo(Kind.GOLD_PER_TURN);
        assertThat(snapshot.diplomacy().dealNumber(1)).isEqualTo(DealRules.find(world, 0, 1, Kind.ALLIANCE, 2));

        // Снимок — копия: отмена в мире его не меняет.
        DealRules.cancel(world, snapshot.diplomacy().dealNumber(0), 1);
        assertThat(snapshot.diplomacy().dealCount()).isEqualTo(2);
        assertThat(MapSnapshot.of(world).diplomacy().dealCount()).isEqualTo(1);
        assertThat(MapSnapshot.of(world).diplomacy().brokeDeal(1, 0)).isTrue();
    }

    @Test
    void snapshotShowsLockedRelations() {
        World world = fixture.acquainted();
        DiplomacyRules.lock(world, 0, 1, true);

        MapSnapshot snapshot = MapSnapshot.of(world);

        assertThat(snapshot.diplomacy().relationLocked(0, 1)).isTrue();
        assertThat(snapshot.diplomacy().relationLocked(1, 0)).isTrue();
        assertThat(snapshot.diplomacy().atWar(1, 0)).isTrue();
        assertThat(snapshot.diplomacy().relationLocked(0, 2)).isFalse();
    }
}

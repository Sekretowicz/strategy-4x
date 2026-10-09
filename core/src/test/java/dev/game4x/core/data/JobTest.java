package dev.game4x.core.data;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** Запись улучшений клетки: поля, номера в них, вытеснение и разорение. */
class JobTest {

    @Test
    void improvementsLieInTheirFieldsOfTheRecord() {
        // Биты 0–1 — транспорт, 2–6 — поле, 7–11 — сооружение.
        assertThat(Job.ROAD.code()).isEqualTo(0b1);
        assertThat(Job.MINE.code()).isEqualTo(0b1_00);
        assertThat(Job.IRRIGATION.code()).isEqualTo(0b10_00);
        assertThat(Job.FORTRESS.code()).isEqualTo(0b1_00000_00);

        int tile = Job.ROAD.code() | Job.IRRIGATION.code() | Job.FORTRESS.code();
        assertThat(tile).isLessThan(1 << 12);
        // Клетка с дорогой — нечётное число.
        assertThat(tile & 1).isEqualTo(1);
        assertThat(Job.Layer.TRANSPORT.of(tile)).isEqualTo(1);
        assertThat(Job.Layer.FIELD.of(tile)).isEqualTo(2);
        assertThat(Job.Layer.STRUCTURE.of(tile)).isEqualTo(1);
        assertThat(Job.IRRIGATION.in(tile)).isTrue();
        assertThat(Job.MINE.in(tile)).isFalse();
    }

    @Test
    void improvementOfTheSameFieldPushesTheOldOneOut() {
        int tile = Job.MINE.addTo(Job.ROAD.addTo(0));
        tile = Job.FORTRESS.addTo(tile);
        assertThat(Job.ROAD.in(tile) && Job.MINE.in(tile) && Job.FORTRESS.in(tile)).isTrue();

        tile = Job.IRRIGATION.addTo(tile);
        assertThat(Job.IRRIGATION.in(tile)).isTrue();
        assertThat(Job.MINE.in(tile)).isFalse();
        assertThat(Job.ROAD.in(tile) && Job.FORTRESS.in(tile)).isTrue();
    }

    @Test
    void higherTransportLevelCountsAsTheRoad() {
        // Второй уровень транспорта (будущая железная дорога) — тоже дорога.
        assertThat(Job.ROAD.in(2)).isTrue();
        assertThat(Job.ROAD.in(0)).isFalse();
    }

    @Test
    void pillageClearsOneFieldAtATimeFromTheTop() {
        int tile = Job.ROAD.code() | Job.MINE.code() | Job.FORTRESS.code();

        tile = Job.pillaged(tile);
        assertThat(tile).isEqualTo(Job.ROAD.code() | Job.MINE.code());
        tile = Job.pillaged(tile);
        assertThat(tile).isEqualTo(Job.ROAD.code());
        assertThat(Job.pillaged(tile)).isZero();
        assertThat(Job.pillaged(0)).isZero();
    }

    @Test
    void storedNumberLeavesZeroForNoJob() {
        assertThat(Job.of(0)).isNull();
        for (Job job : Job.values()) {
            assertThat(Job.of(job.stored())).isEqualTo(job);
        }
    }
}

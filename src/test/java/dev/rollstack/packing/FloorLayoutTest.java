package dev.rollstack.packing;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class FloorLayoutTest {

    @Test
    void fillsTheFloorExactlyWhenTheFootprintsTile() {
        FloorLayout floor = new FloorLayout(700, 600);
        List<FloorLayout.Spot> spots = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            FloorLayout.Spot spot = floor.find(350, 300).orElseThrow();
            floor.take(spot);
            spots.add(spot);
        }

        assertThat(floor.find(10, 10)).isEmpty();
        assertThat(spots).extracting(s -> s.x() + ":" + s.y())
                .containsExactlyInAnyOrder("0:0", "350:0", "0:300", "350:300");
    }

    @Test
    void turnsAFootprintWhenOnlyThatFits() {
        FloorLayout floor = new FloorLayout(700, 600);
        floor.take(floor.find(700, 200).orElseThrow());

        FloorLayout.Spot spot = floor.find(400, 600).orElseThrow();

        assertThat(spot.turned()).isTrue();
        assertThat(spot.width()).isEqualTo(600);
        assertThat(spot.depth()).isEqualTo(400);
    }

    @Test
    void neverHandsOutOverlappingSpots() {
        FloorLayout floor = new FloorLayout(700, 600);
        List<FloorLayout.Spot> taken = new ArrayList<>();
        int[][] sizes = {{300, 200}, {270, 180}, {400, 300}, {285, 195}, {320, 240}, {250, 380}, {180, 260}};
        for (int[] size : sizes) {
            floor.find(size[0], size[1]).ifPresent(spot -> {
                floor.take(spot);
                taken.add(spot);
            });
        }

        for (FloorLayout.Spot a : taken) {
            assertThat(a.x() + a.width()).isLessThanOrEqualTo(700);
            assertThat(a.y() + a.depth()).isLessThanOrEqualTo(600);
            for (FloorLayout.Spot b : taken) {
                boolean apart = a == b || a.x() + a.width() <= b.x() || b.x() + b.width() <= a.x()
                        || a.y() + a.depth() <= b.y() || b.y() + b.depth() <= a.y();
                assertThat(apart).as("%s and %s", a, b).isTrue();
            }
        }
    }
}

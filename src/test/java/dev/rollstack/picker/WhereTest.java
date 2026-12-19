package dev.rollstack.picker;

import static org.assertj.core.api.Assertions.assertThat;

import dev.rollstack.packing.Dimensions;
import dev.rollstack.packing.Placement;
import dev.rollstack.packing.Product;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class WhereTest {

    private static final Dimensions INNER = new Dimensions(700, 600, 1500);
    private static final Product BOX = new Product("BOX", "Box", new Dimensions(200, 200, 200), 1000, false);
    private static final Product CRATE = new Product("CRATE", "Crate", new Dimensions(400, 300, 200), 5000, false);

    @ParameterizedTest
    @CsvSource({
            "0,   0,   back left",
            "500, 0,   back right",
            "250, 0,   'back, middle'",
            "250, 200, centre",
            "0,   200, middle left",
            "500, 400, front right",
            "250, 400, 'front, middle'"})
    void namesTheSpotFromThePickersSide(int x, int y, String expected) {
        assertThat(Where.spot(at(BOX, x, y, 0), INNER)).isEqualTo(expected);
    }

    @Test
    void floorUnitsAreOnTheFloor() {
        assertThat(Where.level(at(BOX, 0, 0, 0), List.of())).isEqualTo("on the floor");
    }

    @Test
    void namesTheUnitItMostlyRestsOn() {
        Placement crate = at(CRATE, 0, 0, 0);
        Placement smallBox = at(BOX, 400, 0, 0);
        Placement onTop = at(BOX, 250, 0, 200);

        assertThat(Where.level(onTop, List.of(crate, smallBox))).isEqualTo("on Crate, at 200 mm");
    }

    @Test
    void unitsInOtherContainersAreIgnored() {
        Placement elsewhere = new Placement(1, CRATE, 0, 0, 0, CRATE.size(), false);

        assertThat(Where.level(at(BOX, 0, 0, 200), List.of(elsewhere))).isEqualTo("at 200 mm");
    }

    private static Placement at(Product product, int x, int y, int z) {
        return new Placement(0, product, x, y, z, product.size(), false);
    }
}

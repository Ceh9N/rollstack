package dev.rollstack.stock;

import static org.assertj.core.api.Assertions.assertThat;

import dev.rollstack.packing.Product;
import dev.rollstack.packing.SyntheticCatalogue;
import java.util.List;
import org.junit.jupiter.api.Test;

class LocationsTest {

    private final Locations locations = new Locations();

    @Test
    void everyProductHasItsOwnLocation() {
        List<Location> all = SyntheticCatalogue.PRODUCTS.stream().map(Product::sku).map(locations::of).toList();

        assertThat(all).doesNotHaveDuplicates().hasSameSizeAs(SyntheticCatalogue.PRODUCTS);
    }

    @Test
    void locationsAreWrittenAsOnTheShelfLabel() {
        assertThat(new Location('A', 23, 3, 3)).hasToString("A-23 3-3");
        assertThat(new Location('B', 4, 3, 1)).hasToString("B-04 3-1");
    }
}

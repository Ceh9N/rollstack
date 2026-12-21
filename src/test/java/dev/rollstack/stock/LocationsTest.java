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
    void aCodeMatchesWhateverItsSeparatorsAndCase() {
        Location location = new Location('A', 23, 3, 3);

        assertThat(location).hasToString("A-23 3-3");
        assertThat(List.of("A-23 3-3", "a-23-3-3", " A 23 3 3 ")).allMatch(location::matches);
        assertThat(List.of("A-23 3-4", "A-2 33-3", "4006381333931", "")).noneMatch(location::matches);
        assertThat(new Location('B', 4, 3, 1)).hasToString("B-04 3-1");
    }
}

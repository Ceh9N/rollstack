package dev.rollstack.packing;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Shared test data. */
final class TestProducts {

    private TestProducts() {
    }

    static Product box(String sku, int w, int d, int h, int grams, boolean fragile) {
        return new Product(sku, sku, new Dimensions(w, d, h), grams, fragile);
    }

    static Product find(String sku) {
        return SyntheticCatalogue.PRODUCTS.stream().filter(p -> p.sku().equals(sku)).findFirst().orElseThrow();
    }

    /** Two units of every catalogue product: heavy, light and fragile, enough for several containers. */
    static List<Product> mixedUnits() {
        List<Product> units = new ArrayList<>();
        for (Product product : SyntheticCatalogue.PRODUCTS) {
            units.addAll(Collections.nCopies(2, product));
        }
        return units;
    }
}

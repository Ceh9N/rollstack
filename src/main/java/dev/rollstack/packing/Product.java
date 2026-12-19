package dev.rollstack.packing;

import java.util.Objects;

/**
 * A stock keeping unit with a fixed size and weight. Products always stay upright.
 * Nothing may be stacked on a fragile product.
 */
public record Product(String sku, String name, Dimensions size, int weightGrams, boolean fragile) {

    public Product {
        Objects.requireNonNull(sku, "sku");
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(size, "size");
        if (sku.isBlank()) {
            throw new IllegalArgumentException("SKU must not be blank");
        }
        if (weightGrams <= 0) {
            throw new IllegalArgumentException("Weight must be positive for " + sku);
        }
    }
}

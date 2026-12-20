package dev.rollstack.packing;

import java.util.Objects;

/**
 * A stock keeping unit with a fixed size and weight. Products always stay upright.
 *
 * @param fragile            handle with care; shown to the picker
 * @param maxLoadOnTopGrams  most weight that may rest on the product, including what
 *                           rests on that in turn. {@link #UNLIMITED} for sturdy cases.
 */
public record Product(String sku, String name, Dimensions size, int weightGrams, boolean fragile, int maxLoadOnTopGrams) {

    public static final int UNLIMITED = Integer.MAX_VALUE;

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
        if (maxLoadOnTopGrams < 0) {
            throw new IllegalArgumentException("Load limit must not be negative for " + sku);
        }
    }

    /** A product without an explicit load limit: nothing on a fragile one, no limit otherwise. */
    public Product(String sku, String name, Dimensions size, int weightGrams, boolean fragile) {
        this(sku, name, size, weightGrams, fragile, fragile ? 0 : UNLIMITED);
    }

    public boolean limitsLoad() {
        return maxLoadOnTopGrams != UNLIMITED;
    }
}

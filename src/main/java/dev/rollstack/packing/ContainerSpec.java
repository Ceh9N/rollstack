package dev.rollstack.packing;

import java.util.Objects;

/**
 * Usable inside space and limits of one roll container.
 *
 * @param inner             usable inside dimensions
 * @param maxPayloadGrams   maximum load
 * @param minSupportPercent share of a product's base that must rest on products below it
 */
public record ContainerSpec(Dimensions inner, int maxPayloadGrams, int minSupportPercent) {

    /** Assumed defaults until real container data is available. Override them in configuration. */
    public static final ContainerSpec DEFAULT = new ContainerSpec(new Dimensions(700, 600, 1500), 250_000, 75);

    public ContainerSpec {
        Objects.requireNonNull(inner, "inner");
        if (maxPayloadGrams <= 0) {
            throw new IllegalArgumentException("Maximum payload must be positive");
        }
        if (minSupportPercent < 1 || minSupportPercent > 100) {
            throw new IllegalArgumentException("Minimum support must be between 1 and 100 percent");
        }
    }

    /** Whether the product fits into an empty container in at least one upright orientation. */
    public boolean canHold(Product product) {
        Dimensions size = product.size();
        boolean footprint = size.width() <= inner.width() && size.depth() <= inner.depth()
                || size.depth() <= inner.width() && size.width() <= inner.depth();
        return footprint && size.height() <= inner.height() && product.weightGrams() <= maxPayloadGrams;
    }
}

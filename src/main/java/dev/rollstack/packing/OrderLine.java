package dev.rollstack.packing;

import java.util.Objects;

public record OrderLine(Product product, int quantity) {

    public OrderLine {
        Objects.requireNonNull(product, "product");
        if (quantity < 1) {
            throw new IllegalArgumentException("Quantity must be at least 1");
        }
    }
}

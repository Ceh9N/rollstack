package dev.rollstack.packing;

import java.util.Objects;

/**
 * A product placed in a container. (x, y, z) is the corner nearest the container's
 * back-left floor corner. {@code size} is already turned when {@code turned} is true.
 */
public record Placement(int container, Product product, int x, int y, int z, Dimensions size, boolean turned) {

    public Placement {
        Objects.requireNonNull(product, "product");
        Objects.requireNonNull(size, "size");
        if (container < 0 || x < 0 || y < 0 || z < 0) {
            throw new IllegalArgumentException("Container index and coordinates must not be negative");
        }
    }

    public int maxX() {
        return x + size.width();
    }

    public int maxY() {
        return y + size.depth();
    }

    public int top() {
        return z + size.height();
    }

    public int weightGrams() {
        return product.weightGrams();
    }

    /** True when both boxes are in the same container and share some volume. */
    public boolean overlaps(Placement other) {
        return container == other.container
                && x < other.maxX() && other.x < maxX()
                && y < other.maxY() && other.y < maxY()
                && z < other.top() && other.z < top();
    }

    /** Area of this box's footprint that lies over the given rectangle. */
    long footprintOverlap(int otherX, int otherY, int width, int depth) {
        long w = Math.min(maxX(), otherX + width) - Math.max(x, otherX);
        long d = Math.min(maxY(), otherY + depth) - Math.max(y, otherY);
        return w > 0 && d > 0 ? w * d : 0;
    }
}

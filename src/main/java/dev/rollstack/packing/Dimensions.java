package dev.rollstack.packing;

/** Width (x), depth (y) and height (z) in millimetres. */
public record Dimensions(int width, int depth, int height) {

    public Dimensions {
        if (width <= 0 || depth <= 0 || height <= 0) {
            throw new IllegalArgumentException("Dimensions must be positive: " + width + "x" + depth + "x" + height);
        }
    }

    public long volume() {
        return (long) width * depth * height;
    }

    public long baseArea() {
        return (long) width * depth;
    }

    /** The same box turned 90 degrees around the vertical axis. */
    public Dimensions turned() {
        return new Dimensions(depth, width, height);
    }
}

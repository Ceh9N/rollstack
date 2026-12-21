package dev.rollstack.stock;

import java.util.Locale;

/**
 * A storage location, written "A-23 3-3": aisle A, bay 23, shelf 3 from the floor, place 3
 * from the left.
 */
public record Location(char aisle, int bay, int shelf, int place) {

    @Override
    public String toString() {
        return "%c-%02d %d-%d".formatted(aisle, bay, shelf, place);
    }

    /** True when a scanned or typed code names this location. Case, spaces and dashes may differ. */
    public boolean matches(String code) {
        return normalised(toString()).equals(normalised(code));
    }

    private static String normalised(String code) {
        return code.strip().toUpperCase(Locale.ROOT).replaceAll("[\\s-]+", "-");
    }
}

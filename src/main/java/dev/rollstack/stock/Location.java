package dev.rollstack.stock;

/**
 * A storage location, written "A-23 3-3": aisle A, bay 23, shelf 3 from the floor, place 3
 * from the left.
 */
public record Location(char aisle, int bay, int shelf, int place) {

    @Override
    public String toString() {
        return "%c-%02d %d-%d".formatted(aisle, bay, shelf, place);
    }
}

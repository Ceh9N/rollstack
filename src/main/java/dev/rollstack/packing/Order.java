package dev.rollstack.packing;

import java.util.Collections;
import java.util.List;
import java.util.Objects;

public record Order(String id, List<OrderLine> lines) {

    public Order {
        Objects.requireNonNull(id, "id");
        lines = List.copyOf(lines);
    }

    /** One entry per physical unit. */
    public List<Product> units() {
        return lines.stream().flatMap(line -> Collections.nCopies(line.quantity(), line.product()).stream()).toList();
    }

    public int unitCount() {
        return lines.stream().mapToInt(OrderLine::quantity).sum();
    }
}

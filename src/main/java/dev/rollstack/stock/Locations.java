package dev.rollstack.stock;

import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * The location of every product in the synthetic catalogue. Invented, like the products:
 * drinks and cans in aisle A, dry goods in B, household in C, fresh and fragile in D.
 */
@Component
public class Locations {

    private static final Map<String, Location> BY_SKU = Map.ofEntries(
            at("WATER-6X1500", 'A', 2, 1, 1),
            at("SODA-24X330", 'A', 5, 1, 2),
            at("MILK-6X1000", 'A', 9, 2, 1),
            at("JUICE-6X1000", 'A', 12, 2, 3),
            at("WINE-6X750", 'A', 16, 1, 4),
            at("TOMATO-CAN-12", 'A', 21, 3, 2),
            at("BEANS-CAN-12", 'A', 23, 3, 3),
            at("FLOUR-5X1000", 'B', 3, 2, 2),
            at("RICE-4X1000", 'B', 4, 3, 1),
            at("PASTA-12X500", 'B', 8, 2, 4),
            at("COFFEE-8X500", 'B', 11, 4, 1),
            at("CEREAL-6", 'B', 15, 4, 2),
            at("BISCUIT-12", 'B', 18, 3, 3),
            at("CHIPS-10", 'B', 22, 4, 4),
            at("DETERGENT-2X3L", 'C', 2, 1, 3),
            at("CAT-LITTER-10L", 'C', 6, 1, 1),
            at("TOILET-ROLL-24", 'C', 10, 3, 1),
            at("KITCHEN-ROLL-8", 'C', 13, 3, 2),
            at("POTATO-10KG", 'D', 1, 1, 1),
            at("APPLE-CRATE", 'D', 4, 1, 3),
            at("TOMATO-CRATE", 'D', 7, 2, 1),
            at("EGGS-6X10", 'D', 11, 2, 2),
            at("BREAD-CRATE", 'D', 14, 3, 1),
            at("YOGURT-12", 'D', 17, 2, 4));

    public Location of(String sku) {
        Location location = BY_SKU.get(sku);
        if (location == null) {
            throw new IllegalArgumentException("No location is known for product " + sku);
        }
        return location;
    }

    private static Map.Entry<String, Location> at(String sku, char aisle, int bay, int shelf, int place) {
        return Map.entry(sku, new Location(aisle, bay, shelf, place));
    }
}

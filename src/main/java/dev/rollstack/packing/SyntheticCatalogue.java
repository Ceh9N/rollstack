package dev.rollstack.packing;

import java.util.List;

/**
 * Invented grocery cases for demos and tests. Sizes, weights and load limits are
 * plausible assumptions, not real data. Fragile cases carry a little weight, such
 * as one more tray or crate of the same kind; all other cases have no load limit.
 */
public final class SyntheticCatalogue {

    private SyntheticCatalogue() {
    }

    public static final List<Product> PRODUCTS = List.of(
            product("WATER-6X1500", "Still water 6 x 1.5 l", 270, 180, 330, 9_300, false),
            product("SODA-24X330", "Soda 24 x 330 ml", 400, 270, 125, 8_600, false),
            product("MILK-6X1000", "Milk 6 x 1 l", 285, 195, 200, 6_400, false),
            product("JUICE-6X1000", "Orange juice 6 x 1 l", 285, 195, 245, 6_500, false),
            product("WINE-6X750", "Red wine 6 x 75 cl", 270, 180, 330, 8_200, false),
            product("FLOUR-5X1000", "Flour 5 x 1 kg", 300, 200, 160, 5_100, false),
            product("RICE-4X1000", "Rice 4 x 1 kg", 260, 180, 150, 4_100, false),
            product("PASTA-12X500", "Pasta 12 x 500 g", 380, 250, 180, 6_200, false),
            product("TOMATO-CAN-12", "Chopped tomatoes 12 cans", 320, 240, 120, 5_400, false),
            product("BEANS-CAN-12", "Beans 12 cans", 310, 235, 115, 5_300, false),
            product("COFFEE-8X500", "Coffee beans 8 x 500 g", 300, 200, 150, 4_200, false),
            product("DETERGENT-2X3L", "Laundry detergent 2 x 3 l", 300, 150, 300, 6_300, false),
            product("CAT-LITTER-10L", "Cat litter 10 l", 350, 250, 200, 6_000, false),
            product("POTATO-10KG", "Potatoes 10 kg", 500, 350, 150, 10_000, false),
            product("APPLE-CRATE", "Apples crate", 400, 300, 150, 8_000, false),
            product("CEREAL-6", "Cereal 6 boxes", 380, 300, 300, 2_600, false),
            product("BISCUIT-12", "Biscuits 12 packs", 320, 220, 200, 2_400, false),
            product("TOILET-ROLL-24", "Toilet paper 24 rolls", 450, 340, 400, 3_800, false),
            product("KITCHEN-ROLL-8", "Kitchen roll 8 rolls", 400, 250, 260, 1_600, false),
            fragile("EGGS-6X10", "Eggs 6 x 10", 300, 200, 180, 3_800, 4_000),
            fragile("BREAD-CRATE", "Bread crate", 400, 300, 200, 3_300, 7_000),
            fragile("YOGURT-12", "Yogurt 12 cups", 300, 200, 140, 2_000, 4_000),
            fragile("TOMATO-CRATE", "Fresh tomatoes crate", 400, 300, 140, 5_000, 10_000),
            fragile("CHIPS-10", "Crisps 10 bags", 400, 300, 350, 1_500, 1_500));

    private static Product fragile(String sku, String name, int w, int d, int h, int grams, int maxLoadOnTop) {
        return new Product(sku, name, new Dimensions(w, d, h), grams, true, maxLoadOnTop);
    }

    private static Product product(String sku, String name, int w, int d, int h, int grams, boolean fragile) {
        return new Product(sku, name, new Dimensions(w, d, h), grams, fragile);
    }
}

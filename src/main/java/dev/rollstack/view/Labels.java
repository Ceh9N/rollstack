package dev.rollstack.view;

import dev.rollstack.packing.Dimensions;
import dev.rollstack.packing.Product;
import dev.rollstack.round.CloseReason;
import dev.rollstack.round.ContainerState;
import java.util.Locale;

/** Short texts for sizes, weights, load limits and container states. */
public final class Labels {

    private Labels() {
    }

    /** For example "300 × 200 × 160 mm". */
    public static String size(Dimensions size) {
        return size.width() + " × " + size.depth() + " × " + size.height() + " mm";
    }

    /** For example "6.3 kg". */
    public static String weight(long grams) {
        return String.format(Locale.ROOT, "%.1f kg", grams / 1000.0);
    }

    /** "nothing on top", "max 4 kg on top", or null when the product has no limit. */
    public static String loadLimit(Product product) {
        if (!product.limitsLoad()) {
            return null;
        }
        if (product.maxLoadOnTopGrams() == 0) {
            return "nothing on top";
        }
        int grams = product.maxLoadOnTopGrams();
        String kilos = grams % 1000 == 0 ? String.valueOf(grams / 1000) : String.format(Locale.ROOT, "%.1f", grams / 1000.0);
        return "max " + kilos + " kg on top";
    }

    /** "Open", "Marked full" or "Done". */
    public static String state(ContainerState state) {
        if (state.open()) {
            return "Open";
        }
        return state.closeReason() == CloseReason.MARKED_FULL ? "Marked full" : "Done";
    }
}

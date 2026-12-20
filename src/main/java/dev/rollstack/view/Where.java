package dev.rollstack.view;

import dev.rollstack.packing.Dimensions;
import dev.rollstack.packing.Placement;
import java.util.Collection;
import java.util.Comparator;
import java.util.Optional;

/** Describes a placement in words a picker can act on quickly. */
public final class Where {

    private Where() {
    }

    /** For example "back left" or "front, middle". The back is the side away from the picker. */
    public static String spot(Placement placement, Dimensions inner) {
        String depth = third(placement.y() + placement.size().depth() / 2.0, inner.depth(), "back", "middle", "front");
        String side = third(placement.x() + placement.size().width() / 2.0, inner.width(), "left", "middle", "right");
        if (depth.equals("middle") && side.equals("middle")) {
            return "centre";
        }
        if (side.equals("middle")) {
            return depth + ", middle";
        }
        return depth.equals("middle") ? "middle " + side : depth + " " + side;
    }

    /** "on the floor", or the unit it mostly rests on, with the height in millimetres. */
    public static String level(Placement placement, Collection<Placement> placed) {
        if (placement.z() == 0) {
            return "on the floor";
        }
        Optional<Placement> below = placed.stream()
                .filter(p -> p.container() == placement.container() && p.top() == placement.z())
                .filter(p -> overlap(p, placement) > 0)
                .max(Comparator.comparingLong(p -> overlap(p, placement)));
        return below.map(p -> "on " + p.product().name() + ", at " + placement.z() + " mm")
                .orElse("at " + placement.z() + " mm");
    }

    private static long overlap(Placement a, Placement b) {
        long w = Math.min(a.maxX(), b.maxX()) - Math.max(a.x(), b.x());
        long d = Math.min(a.maxY(), b.maxY()) - Math.max(a.y(), b.y());
        return w > 0 && d > 0 ? w * d : 0;
    }

    private static String third(double centre, int length, String low, String middle, String high) {
        if (centre < length / 3.0) {
            return low;
        }
        return centre > 2 * length / 3.0 ? high : middle;
    }
}

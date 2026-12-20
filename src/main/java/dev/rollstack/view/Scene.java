package dev.rollstack.view;

import dev.rollstack.packing.Dimensions;
import dev.rollstack.packing.Placement;
import java.util.List;

/**
 * One container for the 3D view, in millimetres: x from the left, y from the back, z up.
 * Sent to the browser as JSON; {@code static/js/rc-viewer.js} draws it.
 */
public record Scene(int width, int depth, int height, List<Block> blocks) {

    public Scene {
        blocks = List.copyOf(blocks);
    }

    public static Scene of(Dimensions inner, List<Block> blocks) {
        return new Scene(inner.width(), inner.depth(), inner.height(), blocks);
    }

    /**
     * A unit in the scene. {@code kind} sets its colour: "placed", "fragile" (has a load
     * limit), "target" (the unit to place now) or "planned" (a later step, drawn as a ghost).
     */
    public record Block(int x, int y, int z, int width, int depth, int height, String kind, String label) {

        public static Block of(Placement p, String kind, String label) {
            return new Block(p.x(), p.y(), p.z(), p.size().width(), p.size().depth(), p.size().height(), kind, label);
        }

        public static Block of(Placement p, String kind) {
            return of(p, kind, p.product().name());
        }
    }
}

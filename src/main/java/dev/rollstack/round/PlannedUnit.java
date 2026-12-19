package dev.rollstack.round;

import dev.rollstack.packing.Placement;
import dev.rollstack.packing.Product;

/**
 * One unit of a round as a plan version sees it.
 *
 * @param unitId    stable id of the physical unit, the same in every version
 * @param step      position in the picking sequence, or null when the unit fits nowhere
 * @param placement where it goes, with containers indexed from 0 as in the engine, or null
 * @param picked    true when the unit was picked before this version was replaced
 */
public record PlannedUnit(long unitId, Product product, Integer step, Placement placement, boolean picked) {

    public boolean placed() {
        return placement != null;
    }

    /** Container number as people see it, from 1. */
    public int containerNumber() {
        return placement.container() + 1;
    }
}

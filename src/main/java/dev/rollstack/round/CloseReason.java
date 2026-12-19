package dev.rollstack.round;

/** Why a container takes no more units. */
public enum CloseReason {
    /** The picker said the container is full. */
    MARKED_FULL,
    /** Every unit that had a place was picked. */
    ROUND_COMPLETED
}

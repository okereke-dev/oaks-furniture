package com.okereke.oaksfurniture;

/** A block position relative to the block a piece stands on. */
public record Cell(int x, int y, int z) {

    /** Turns the cell clockwise seen from above, the same way a growing yaw turns an entity. */
    public Cell rotate(int quarters) {
        return switch (Math.floorMod(quarters, 4)) {
            case 1 -> new Cell(-z, y, x);
            case 2 -> new Cell(-x, y, -z);
            case 3 -> new Cell(z, y, -x);
            default -> this;
        };
    }

    public boolean inCentreColumn() {
        return x == 0 && z == 0;
    }
}

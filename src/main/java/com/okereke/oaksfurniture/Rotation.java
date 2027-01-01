package com.okereke.oaksfurniture;

/** Maps between yaw and the directions a piece allows. */
public final class Rotation {

    private Rotation() {
    }

    public static int turnFor(float yaw, int steps) {
        return Math.floorMod(Math.round(yaw * steps / 360f), steps);
    }

    public static float yaw(int turn, int steps) {
        return Math.floorMod(turn, steps) * 360f / steps;
    }

    /** Quarter turns for the blocks. Pieces with more than four directions are one block wide, so it does not matter. */
    public static int quarters(float yaw) {
        return turnFor(yaw, 4);
    }

    /** Turns a horizontal offset by a yaw, consistently with {@link Cell#rotate(int)}. */
    public static double[] offset(double x, double z, float yaw) {
        double radians = Math.toRadians(yaw);
        double cos = Math.cos(radians);
        double sin = Math.sin(radians);
        return new double[] {x * cos - z * sin, x * sin + z * cos};
    }
}

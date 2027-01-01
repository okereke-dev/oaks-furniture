package com.okereke.oaksfurniture;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class RotationTest {

    @Test
    void blocksAndOffsetsTurnTheSameWay() {
        Cell cell = new Cell(2, 1, -3);
        for (int turn = 0; turn < 4; turn++) {
            float yaw = Rotation.yaw(turn, 4);
            Cell turned = cell.rotate(Rotation.quarters(yaw));
            double[] offset = Rotation.offset(cell.x(), cell.z(), yaw);
            assertEquals(turned.x(), offset[0], 1e-6, "x at " + yaw);
            assertEquals(turned.z(), offset[1], 1e-6, "z at " + yaw);
            assertEquals(cell.y(), turned.y());
        }
    }

    @Test
    void fourQuartersComeBackToTheStart() {
        Cell cell = new Cell(2, 1, -3);
        assertEquals(cell, cell.rotate(1).rotate(1).rotate(1).rotate(1));
        assertEquals(cell.rotate(3), cell.rotate(1).rotate(2));
    }

    @Test
    void everyTurnSurvivesBeingStoredAsYaw() {
        for (int steps : new int[] {1, 4, 8, 16}) {
            for (int turn = 0; turn < steps; turn++) {
                assertEquals(turn, Rotation.turnFor(Rotation.yaw(turn, steps), steps), turn + " of " + steps);
            }
        }
    }
}

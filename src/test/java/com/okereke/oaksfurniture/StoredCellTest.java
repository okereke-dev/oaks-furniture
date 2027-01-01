package com.okereke.oaksfurniture;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.List;
import org.junit.jupiter.api.Test;

class StoredCellTest {

    private static final List<StoredCell> CELLS = List.of(
            new StoredCell(new Cell(0, 0, 0), StoredCell.Kind.BARRIER, 3),
            new StoredCell(new Cell(-4, 12, 7), StoredCell.Kind.LIGHT, 0),
            new StoredCell(new Cell(1, -2, -16), StoredCell.Kind.PENDING, 8));

    @Test
    void readsBackWhatItWrote() {
        assertEquals(CELLS, StoredCell.decode(StoredCell.encode(CELLS)));
        assertEquals(List.of(), StoredCell.decode(new int[0]));
    }

    @Test
    void rejectsDamagedData() {
        int[] good = StoredCell.encode(CELLS.subList(0, 1));
        assertThrows(IllegalArgumentException.class, () -> StoredCell.decode(new int[good.length - 1]));
        for (int value : new int[] {-1, 99}) {
            int[] kind = good.clone();
            kind[3] = value;
            assertThrows(IllegalArgumentException.class, () -> StoredCell.decode(kind));
            int[] snow = good.clone();
            snow[4] = value;
            assertThrows(IllegalArgumentException.class, () -> StoredCell.decode(snow));
        }
    }
}

package com.okereke.oaksfurniture;

import java.util.ArrayList;
import java.util.List;

/**
 * A block a placed piece owns, as saved on its entity.
 *
 * @param snow snow layers that were there before, or 0
 */
public record StoredCell(Cell cell, Kind kind, int snow) {

    public enum Kind {
        /** Should become a barrier once nobody stands there. Nothing of ours is in the world yet. */
        PENDING,
        BARRIER,
        LIGHT
    }

    private static final int WIDTH = 5;

    public static int[] encode(List<StoredCell> cells) {
        int[] data = new int[cells.size() * WIDTH];
        int i = 0;
        for (StoredCell stored : cells) {
            data[i++] = stored.cell.x();
            data[i++] = stored.cell.y();
            data[i++] = stored.cell.z();
            data[i++] = stored.kind.ordinal();
            data[i++] = stored.snow;
        }
        return data;
    }

    /** @throws IllegalArgumentException if the data is damaged */
    public static List<StoredCell> decode(int[] data) {
        if (data.length % WIDTH != 0) {
            throw new IllegalArgumentException("unexpected length " + data.length);
        }
        Kind[] kinds = Kind.values();
        List<StoredCell> cells = new ArrayList<>(data.length / WIDTH);
        for (int i = 0; i < data.length; i += WIDTH) {
            int kind = data[i + 3];
            int snow = data[i + 4];
            if (kind < 0 || kind >= kinds.length || snow < 0 || snow > 8) {
                throw new IllegalArgumentException("unexpected cell at " + i);
            }
            cells.add(new StoredCell(new Cell(data[i], data[i + 1], data[i + 2]), kinds[kind], snow));
        }
        return cells;
    }
}

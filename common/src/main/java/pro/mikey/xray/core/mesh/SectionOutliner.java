package pro.mikey.xray.core.mesh;

import java.util.Arrays;

/// Turns the matching blocks of one 16x16x16 section into as few line segments as possible.
///
/// Drawing every block as its own 12 edge cube draws most of a vein several times over: neighbouring blocks share
/// edges, and edges in a row can be a single longer line. Blocks are kept as 16 bit rows along each axis, so both of
/// those fall out of a handful of ORs per lattice line instead of any per-block work. The result covers exactly the same
/// edges as the individual cubes would.
///
/// Not thread safe, each scanner thread has its own.
public final class SectionOutliner {
    // Rows are padded by one on every side so the edges around the outside don't need bounds checks
    private static final int PADDED = 18;
    private static final int ROWS = PADDED * PADDED;

    private static final int AXIS_X = 0;
    private static final int AXIS_Y = 1;
    private static final int AXIS_Z = 2;

    private int[] colors = new int[8];
    private int[][] rows = new int[8 * 3][];
    private int colorCount = 0;

    // Neighbouring blocks nearly always have the same color as the last one
    private int lastSlot = -1;

    /// @param index the block's index in the section, ordered y, z, x like the game's own storage
    public void add(int index, int color) {
        int slot = this.lastSlot;
        if (slot < 0 || this.colors[slot] != color) {
            slot = this.slotFor(color);
            this.lastSlot = slot;
        }

        int x = index & 15;
        int z = index >> 4 & 15;
        int y = index >> 8 & 15;

        this.rows[slot * 3 + AXIS_X][row(y, z)] |= 1 << x;
        this.rows[slot * 3 + AXIS_Y][row(z, x)] |= 1 << y;
        this.rows[slot * 3 + AXIS_Z][row(y, x)] |= 1 << z;
    }

    public boolean isEmpty() {
        return this.colorCount == 0;
    }

    /// Writes the lines for everything added since the last flush, offset by the section's origin, then resets
    public void flush(int originX, int originY, int originZ, LineSink sink) {
        for (int slot = 0; slot < this.colorCount; slot++) {
            int color = this.colors[slot];

            for (int axis = 0; axis < 3; axis++) {
                int[] cells = this.rows[slot * 3 + axis];

                // Each lattice line touches the four rows of blocks around it
                for (int a = 0; a <= 16; a++) {
                    int near = a * PADDED;
                    int far = near + PADDED;

                    for (int b = 0; b <= 16; b++) {
                        int edges = cells[near + b] | cells[near + b + 1] | cells[far + b] | cells[far + b + 1];

                        while (edges != 0) {
                            int start = Integer.numberOfTrailingZeros(edges);
                            int length = Integer.numberOfTrailingZeros(~(edges >>> start));
                            edges &= -1 << (start + length);

                            switch (axis) {
                                case AXIS_X -> sink.line(originX + start, originY + a, originZ + b, axis, length, color);
                                case AXIS_Y -> sink.line(originX + b, originY + start, originZ + a, axis, length, color);
                                default -> sink.line(originX + b, originY + a, originZ + start, axis, length, color);
                            }
                        }
                    }
                }

                Arrays.fill(cells, 0);
            }
        }

        this.colorCount = 0;
        this.lastSlot = -1;
    }

    private static int row(int a, int b) {
        return (a + 1) * PADDED + b + 1;
    }

    private int slotFor(int color) {
        for (int i = 0; i < this.colorCount; i++) {
            if (this.colors[i] == color) {
                return i;
            }
        }

        int slot = this.colorCount++;
        if (slot == this.colors.length) {
            this.colors = Arrays.copyOf(this.colors, slot * 2);
            this.rows = Arrays.copyOf(this.rows, slot * 2 * 3);
        }

        this.colors[slot] = color;
        if (this.rows[slot * 3] == null) {
            for (int axis = 0; axis < 3; axis++) {
                this.rows[slot * 3 + axis] = new int[ROWS];
            }
        }

        return slot;
    }

    @FunctionalInterface
    public interface LineSink {
        /// @param axis 0, 1 or 2 for a line running along x, y or z
        void line(int x, int y, int z, int axis, int length, int color);
    }
}

package pro.mikey.xray.core.mesh;

import java.util.Arrays;

/// Turns the matching blocks of one 16x16x16 section into as few line segments as possible.
///
/// Drawing every block as its own 12 edge cube draws most of a vein several times over: neighbouring blocks share
/// edges, and edges in a row can be a single longer line. Blocks are kept as 16 bit rows along each axis, so both of
/// those fall out of a handful of bit operations per lattice line instead of any per-block work.
///
/// Can also leave out the edges on flat surfaces between blocks, so a vein gets one outline around the whole shape. Only
/// knows about its own section, so a vein that crosses into the next one gets an outline in each.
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
    // Bit masks of the x, y and z coordinates each color was seen at. Veins are small, so this skips most of the section.
    private int[] extents = new int[8 * 3];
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

        int base = slot * 3;
        this.rows[base + AXIS_X][row(y, z)] |= 1 << x;
        this.rows[base + AXIS_Y][row(z, x)] |= 1 << y;
        this.rows[base + AXIS_Z][row(y, x)] |= 1 << z;
        this.extents[base + AXIS_X] |= 1 << x;
        this.extents[base + AXIS_Y] |= 1 << y;
        this.extents[base + AXIS_Z] |= 1 << z;
    }

    public boolean isEmpty() {
        return this.colorCount == 0;
    }

    /// Writes the lines for everything added since the last flush, offset by the section's origin, then resets
    ///
    /// @param joined true to outline touching blocks as one shape, false for every edge of every block
    public void flush(int originX, int originY, int originZ, boolean joined, LineSink sink) {
        for (int slot = 0; slot < this.colorCount; slot++) {
            int color = this.colors[slot];

            int extentX = this.extents[slot * 3 + AXIS_X];
            int extentY = this.extents[slot * 3 + AXIS_Y];
            int extentZ = this.extents[slot * 3 + AXIS_Z];
            this.extents[slot * 3 + AXIS_X] = 0;
            this.extents[slot * 3 + AXIS_Y] = 0;
            this.extents[slot * 3 + AXIS_Z] = 0;

            for (int axis = 0; axis < 3; axis++) {
                int[] cells = this.rows[slot * 3 + axis];
                int extentA = axis == AXIS_Y ? extentZ : extentY;
                int extentB = axis == AXIS_X ? extentZ : extentX;

                // The far side of the last block is one further
                int minA = Integer.numberOfTrailingZeros(extentA);
                int maxA = 32 - Integer.numberOfLeadingZeros(extentA);
                int minB = Integer.numberOfTrailingZeros(extentB);
                int maxB = 32 - Integer.numberOfLeadingZeros(extentB);

                // Each lattice line touches the four rows of blocks around it
                for (int a = minA; a <= maxA; a++) {
                    int near = a * PADDED;
                    int far = near + PADDED;

                    // The next line along shares two of its rows with this one
                    int near0 = cells[near + minB];
                    int far0 = cells[far + minB];
                    for (int b = minB; b <= maxB; b++) {
                        int near1 = cells[near + b + 1];
                        int far1 = cells[far + b + 1];

                        // The surface is flat, or there isn't one, when the rows match across the line in either direction
                        int edges = joined
                                ? (near0 ^ near1 | far0 ^ far1) & (near0 ^ far0 | near1 ^ far1)
                                : near0 | near1 | far0 | far1;
                        near0 = near1;
                        far0 = far1;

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

                for (int a = minA; a < maxA; a++) {
                    Arrays.fill(cells, row(a, minB), row(a, maxB), 0);
                }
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
            this.extents = Arrays.copyOf(this.extents, slot * 2 * 3);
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

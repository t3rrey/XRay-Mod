package pro.mikey.xray.core.mesh;

import org.lwjgl.system.MemoryUtil;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;

/// Growable list of lines in the layout of POSITION_COLOR_NORMAL_LINE_WIDTH. Written directly rather than with the
/// game's BufferBuilder so the scanner threads can build meshes without touching anything owned by the render thread.
///
/// Lines go into an array first and are copied out in one go. Every attribute is 4 bytes, and storing them one by one
/// off-heap took longer than the rest of the scan put together.
public final class LineBuffer {
    // Position, color, normal and width
    private static final int VERTEX_INTS = 6;
    // The line shader widens each line into a quad, so both ends are in there twice
    public static final int VERTICES_PER_LINE = 4;
    private static final int LINE_INTS = VERTEX_INTS * VERTICES_PER_LINE;
    public static final int LINE_BYTES = LINE_INTS * Integer.BYTES;
    public static final int INDICES_PER_LINE = 6;

    private static final boolean LITTLE_ENDIAN = ByteOrder.nativeOrder() == ByteOrder.LITTLE_ENDIAN;

    private int[] data;
    private int size = 0;

    public LineBuffer(int initialLines) {
        this.data = new int[Math.max(1, initialLines) * LINE_INTS];
    }

    public int lines() {
        return this.size / LINE_INTS;
    }

    public void reset() {
        this.size = 0;
    }

    public void axisLine(float x, float y, float z, int axis, float length, int argb, float width) {
        this.line(
                x, y, z,
                axis == 0 ? x + length : x, axis == 1 ? y + length : y, axis == 2 ? z + length : z,
                127 << (LITTLE_ENDIAN ? axis * 8 : 24 - axis * 8), toVertexColor(argb), width
        );
    }

    public void box(float minX, float minY, float minZ, float maxX, float maxY, float maxZ, int argb, float width) {
        for (int i = 0; i < 4; i++) {
            float a = (i & 1) == 0 ? 0 : 1;
            float b = (i & 2) == 0 ? 0 : 1;

            this.axisLine(minX, minY + a * (maxY - minY), minZ + b * (maxZ - minZ), 0, maxX - minX, argb, width);
            this.axisLine(minX + a * (maxX - minX), minY, minZ + b * (maxZ - minZ), 1, maxY - minY, argb, width);
            this.axisLine(minX + a * (maxX - minX), minY + b * (maxY - minY), minZ, 2, maxZ - minZ, argb, width);
        }
    }

    private void line(float x1, float y1, float z1, float x2, float y2, float z2, int normal, int color, float width) {
        if (this.size == this.data.length) {
            this.data = Arrays.copyOf(this.data, Math.multiplyExact(this.data.length, 2));
        }

        int[] data = this.data;
        int index = this.size;
        this.size = index + LINE_INTS;

        int widthBits = Float.floatToRawIntBits(width);
        vertex(data, index, x1, y1, z1, color, normal, widthBits);
        vertex(data, index + VERTEX_INTS, x1, y1, z1, color, normal, widthBits);
        vertex(data, index + VERTEX_INTS * 2, x2, y2, z2, color, normal, widthBits);
        vertex(data, index + VERTEX_INTS * 3, x2, y2, z2, color, normal, widthBits);
    }

    private static void vertex(int[] data, int index, float x, float y, float z, int color, int normal, int width) {
        data[index] = Float.floatToRawIntBits(x);
        data[index + 1] = Float.floatToRawIntBits(y);
        data[index + 2] = Float.floatToRawIntBits(z);
        data[index + 3] = color;
        data[index + 4] = normal;
        data[index + 5] = width;
    }

    /// The vertex attribute wants r, g, b, a in memory order
    private static int toVertexColor(int argb) {
        int rgba = argb << 8 | argb >>> 24;
        return LITTLE_ENDIAN ? Integer.reverseBytes(rgba) : rgba;
    }

    /// Off-heap copy of the lines, which can be handed to another thread. Has to be freed with [MemoryUtil#memFree].
    public ByteBuffer copy() {
        ByteBuffer copy = MemoryUtil.memAlloc(Math.multiplyExact(this.size, Integer.BYTES));
        copy.asIntBuffer().put(this.data, 0, this.size);
        return copy;
    }
}

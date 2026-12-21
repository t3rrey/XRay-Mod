package pro.mikey.xray.core.mesh;

import org.lwjgl.system.MemoryUtil;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/// Growable off-heap buffer of lines in the layout of POSITION_COLOR_NORMAL_LINE_WIDTH. Written directly rather than
/// with the game's BufferBuilder so the scanner threads can build meshes without touching anything owned by the render
/// thread.
public final class LineBuffer {
    public static final int VERTEX_BYTES = 24;
    // The line shader widens each line into a quad, so both ends are in there twice
    public static final int VERTICES_PER_LINE = 4;
    public static final int LINE_BYTES = VERTEX_BYTES * VERTICES_PER_LINE;
    public static final int INDICES_PER_LINE = 6;

    private static final boolean LITTLE_ENDIAN = ByteOrder.nativeOrder() == ByteOrder.LITTLE_ENDIAN;

    private long address;
    private int capacity;
    private int lines;

    public LineBuffer(int initialLines) {
        this.capacity = initialLines;
        this.address = MemoryUtil.nmemAllocChecked((long) initialLines * LINE_BYTES);
    }

    public int lines() {
        return this.lines;
    }

    public void reset() {
        this.lines = 0;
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
        if (this.lines == this.capacity) {
            this.capacity *= 2;
            this.address = MemoryUtil.nmemReallocChecked(this.address, (long) this.capacity * LINE_BYTES);
        }

        long pointer = this.address + (long) this.lines++ * LINE_BYTES;
        vertex(pointer, x1, y1, z1, color, normal, width);
        vertex(pointer + VERTEX_BYTES, x1, y1, z1, color, normal, width);
        vertex(pointer + VERTEX_BYTES * 2, x2, y2, z2, color, normal, width);
        vertex(pointer + VERTEX_BYTES * 3, x2, y2, z2, color, normal, width);
    }

    private static void vertex(long pointer, float x, float y, float z, int color, int normal, float width) {
        MemoryUtil.memPutFloat(pointer, x);
        MemoryUtil.memPutFloat(pointer + 4, y);
        MemoryUtil.memPutFloat(pointer + 8, z);
        MemoryUtil.memPutInt(pointer + 12, color);
        MemoryUtil.memPutInt(pointer + 16, normal);
        MemoryUtil.memPutFloat(pointer + 20, width);
    }

    /// The vertex attribute wants r, g, b, a in memory order
    private static int toVertexColor(int argb) {
        int rgba = argb << 8 | argb >>> 24;
        return LITTLE_ENDIAN ? Integer.reverseBytes(rgba) : rgba;
    }

    /// The lines written so far. Only valid until the next write.
    public ByteBuffer view() {
        return MemoryUtil.memByteBuffer(this.address, this.lines * LINE_BYTES);
    }

    /// Exactly sized copy that can be handed to another thread, which has to free it
    public ByteBuffer copy() {
        ByteBuffer copy = MemoryUtil.memAlloc(this.lines * LINE_BYTES);
        MemoryUtil.memCopy(this.address, MemoryUtil.memAddress(copy), copy.capacity());
        return copy;
    }

    public void free() {
        MemoryUtil.nmemFree(this.address);
        this.address = 0;
        this.capacity = 0;
    }
}

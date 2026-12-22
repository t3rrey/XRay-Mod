package pro.mikey.xray.core.mesh;

import org.lwjgl.system.MemoryUtil;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;

/// Growable list of vertices. Written directly rather than with the game's BufferBuilder so the scanner threads can
/// build meshes without touching anything owned by the render thread.
///
/// Vertices go into an array first and are copied out in one go. Every attribute is 4 bytes, and storing them one by one
/// off-heap took longer than the rest of the scan put together.
public abstract class MeshBuffer {
    protected static final boolean LITTLE_ENDIAN = ByteOrder.nativeOrder() == ByteOrder.LITTLE_ENDIAN;

    private final int lineInts;
    protected int[] data;
    private int size = 0;

    protected MeshBuffer(int initialLines, int lineInts) {
        this.lineInts = lineInts;
        this.data = new int[Math.max(1, initialLines) * lineInts];
    }

    public int lines() {
        return this.size / this.lineInts;
    }

    public void reset() {
        this.size = 0;
    }

    /// Adds a line a pixel wide
    ///
    /// @param axis 0, 1 or 2 for a line running along x, y or z
    public abstract void add(float x, float y, float z, int axis, float length, int argb);

    /// Makes room for one more line in the data
    ///
    /// @return where it starts
    protected final int addLine() {
        int start = this.size;
        this.size = start + this.lineInts;
        if (this.size > this.data.length) {
            this.data = Arrays.copyOf(this.data, Math.multiplyExact(this.data.length, 2));
        }

        return start;
    }

    /// The vertex attribute wants r, g, b, a in memory order
    protected static int toVertexColor(int argb) {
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

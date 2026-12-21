package pro.mikey.xray.core;

import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.systems.RenderSystem;
import org.jetbrains.annotations.Nullable;
import pro.mikey.xray.core.mesh.LineBuffer;
import pro.mikey.xray.core.mesh.RangeAllocator;

import java.nio.ByteBuffer;

/// One vertex buffer shared by every chunk's outlines. Switching vertex buffers is most of the cost of a small draw
/// call, and outlines sitting next to each other in here can be drawn together.
final class OutlineArena implements AutoCloseable {
    private static final int INITIAL_LINES = 1 << 15; // 3MB
    private static final int USAGE = GpuBuffer.USAGE_VERTEX | GpuBuffer.USAGE_COPY_DST | GpuBuffer.USAGE_COPY_SRC;

    @Nullable
    private GpuBuffer buffer;
    private RangeAllocator allocator = new RangeAllocator(INITIAL_LINES);

    /// @return the first line of the uploaded mesh in the buffer
    int upload(ByteBuffer mesh) {
        int lines = mesh.remaining() / LineBuffer.LINE_BYTES;
        if (this.buffer == null) {
            this.buffer = create(this.allocator.capacity());
        }

        int start = this.allocator.allocate(lines);
        while (start < 0) {
            this.grow();
            start = this.allocator.allocate(lines);
        }

        RenderSystem.getDevice().createCommandEncoder()
                .writeToBuffer(this.buffer.slice((long) start * LineBuffer.LINE_BYTES, mesh.remaining()), mesh);
        return start;
    }

    void release(int start, int lines) {
        this.allocator.release(start, lines);
    }

    private void grow() {
        GpuBuffer old = this.buffer;
        int oldLines = this.allocator.capacity();
        this.allocator.grow(Math.multiplyExact(oldLines, 2));
        this.buffer = create(this.allocator.capacity());

        long bytes = (long) oldLines * LineBuffer.LINE_BYTES;
        RenderSystem.getDevice().createCommandEncoder().copyToBuffer(old.slice(0, bytes), this.buffer.slice(0, bytes));
        old.close();
    }

    private static GpuBuffer create(int lines) {
        return RenderSystem.getDevice().createBuffer(() -> "XRay outlines", USAGE, (long) lines * LineBuffer.LINE_BYTES);
    }

    GpuBuffer buffer() {
        return this.buffer;
    }

    int usedLines() {
        return this.allocator.used();
    }

    @Override
    public void close() {
        if (this.buffer != null) {
            this.buffer.close();
            this.buffer = null;
        }

        this.allocator = new RangeAllocator(INITIAL_LINES);
    }
}

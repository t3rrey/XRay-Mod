package pro.mikey.xray.core;

import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.systems.RenderSystem;
import pro.mikey.xray.core.mesh.LineBuffer;
import pro.mikey.xray.core.mesh.RangeAllocator;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;

/// A few large vertex buffers shared by every chunk's outlines. Switching vertex buffers is most of the cost of a small
/// draw call, and outlines sitting next to each other in here can be drawn together.
///
/// Split into pages so running out of space never means copying everything into a larger buffer, which can be hundreds
/// of megabytes in dimensions that are mostly ore.
final class OutlineArena implements AutoCloseable {
    private static final int PAGE_LINES = 1 << 17; // 12MB
    private static final int USAGE = GpuBuffer.USAGE_VERTEX | GpuBuffer.USAGE_COPY_DST;

    private final List<Page> pages = new ArrayList<>();
    private int nextOrder = 0;
    private int used = 0;

    Slot upload(ByteBuffer mesh) {
        int lines = mesh.remaining() / LineBuffer.LINE_BYTES;
        Slot slot = this.allocate(lines);
        RenderSystem.getDevice().createCommandEncoder()
                .writeToBuffer(slot.page.buffer.slice((long) slot.start * LineBuffer.LINE_BYTES, mesh.remaining()), mesh);
        return slot;
    }

    private Slot allocate(int lines) {
        this.used += lines;
        for (Page page : this.pages) {
            int start = page.allocator.allocate(lines);
            if (start >= 0) {
                return new Slot(page, start, lines);
            }
        }

        Page page = new Page(this.nextOrder++, Math.max(PAGE_LINES, lines));
        this.pages.add(page);
        return new Slot(page, page.allocator.allocate(lines), lines);
    }

    void release(Slot slot) {
        this.used -= slot.lines;
        slot.page.allocator.release(slot.start, slot.lines);

        // The last one stays, it'll most likely be needed again right away
        if (slot.page.allocator.used() == 0 && this.pages.size() > 1) {
            this.pages.remove(slot.page);
            slot.page.buffer.close();
        }
    }

    int usedLines() {
        return this.used;
    }

    /// Lines there's room for, used or not
    int capacity() {
        return this.pages.stream().mapToInt(page -> page.allocator.capacity()).sum();
    }

    @Override
    public void close() {
        this.pages.forEach(page -> page.buffer.close());
        this.pages.clear();
        this.used = 0;
    }

    static final class Page {
        final int order;
        final GpuBuffer buffer;
        private final RangeAllocator allocator;

        private Page(int order, int lines) {
            this.order = order;
            this.buffer = RenderSystem.getDevice().createBuffer(() -> "XRay outlines", USAGE, (long) lines * LineBuffer.LINE_BYTES);
            this.allocator = new RangeAllocator(lines);
        }
    }

    /// Where a mesh is, in lines
    record Slot(Page page, int start, int lines) {
    }
}

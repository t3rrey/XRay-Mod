package pro.mikey.xray.core;

import net.minecraft.core.SectionPos;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.system.MemoryUtil;
import pro.mikey.xray.core.mesh.EdgeBuffer;
import pro.mikey.xray.core.mesh.LineBuffer;
import pro.mikey.xray.core.mesh.MeshBuffer;
import pro.mikey.xray.core.mesh.SectionOutliner;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;

/// Scans one chunk and builds its outlines, leaving nothing for the render thread to do but upload them
final class ChunkScanTask implements Runnable {
    // Short enough that most of a chunk above and below the screen gets skipped, without needing many more draws
    private static final int SECTIONS_PER_SLICE = 2;
    private static final ThreadLocal<Workspace> WORKSPACE = ThreadLocal.withInitial(Workspace::new);

    private final ScanSession session;
    private final LevelChunk chunk;
    private final int version;

    ChunkScanTask(ScanSession session, LevelChunk chunk, int version) {
        this.session = session;
        this.chunk = chunk;
        this.version = version;
    }

    @Override
    public void run() {
        ScanController controller = ScanController.INSTANCE;
        int chunkX = this.chunk.getPos().x();
        int chunkZ = this.chunk.getPos().z();

        try {
            // Don't let stale work hold up the chunks that matter
            controller.finished(controller.isWanted(this.session, chunkX, chunkZ) ? this.scan(chunkX, chunkZ) : this.result(chunkX, chunkZ, false, null, List.of()));
        } catch (RuntimeException e) {
            // The game changed the chunk in a way that couldn't be read half way through. Reported as not scanned so it's tried again.
            // The workspace still has blocks from this chunk in it, which would end up in the next one.
            WORKSPACE.remove();
            controller.finished(this.result(chunkX, chunkZ, false, null, List.of()));
        }
    }

    private Result scan(int chunkX, int chunkZ) {
        Workspace workspace = WORKSPACE.get();
        MeshBuffer lines = this.session.quads() ? workspace.quads : workspace.edges;
        workspace.lines = lines;
        SectionOutliner outliner = workspace.outliner;
        lines.reset();
        workspace.resetHeight();

        int originX = SectionPos.sectionToBlockCoord(chunkX - this.session.originX());
        int originZ = SectionPos.sectionToBlockCoord(chunkZ - this.session.originZ());

        LevelChunkSection[] sections = this.chunk.getSections();
        List<Slice> slices = new ArrayList<>();
        int sliceStart = 0;
        for (int i = 0; i < sections.length; i++) {
            LevelChunkSection section = sections[i];
            if (!section.hasOnlyAir()) {
                workspace.scanner.scan(section, this.session.table(), outliner);
                if (!outliner.isEmpty()) {
                    outliner.flush(originX, SectionPos.sectionToBlockCoord(this.chunk.getSectionYFromSectionIndex(i)), originZ, this.session.joined(), workspace);
                }
            }

            boolean sliceDone = (i + 1) % SECTIONS_PER_SLICE == 0 || i == sections.length - 1;
            if (sliceDone && lines.lines() > sliceStart) {
                slices.add(new Slice(sliceStart, lines.lines() - sliceStart, workspace.minY, workspace.maxY));
                sliceStart = lines.lines();
                workspace.resetHeight();
            }
        }

        return this.result(chunkX, chunkZ, true, slices.isEmpty() ? null : lines.copy(), slices);
    }

    private Result result(int chunkX, int chunkZ, boolean scanned, @Nullable ByteBuffer mesh, List<Slice> slices) {
        return new Result(this.session, chunkX, chunkZ, this.version, scanned, mesh, slices);
    }

    /// Part of a chunk's mesh that can be drawn on its own, and how high up it is
    record Slice(int start, int lines, int minY, int maxY) {
    }

    /// @param scanned false when the scan was skipped or failed, and has to be queued again if the chunk still matters
    /// @param mesh    off-heap, whoever takes the result has to free it
    record Result(ScanSession session, int chunkX, int chunkZ, int version, boolean scanned, @Nullable ByteBuffer mesh, List<Slice> slices) {
        void free() {
            if (this.mesh != null) {
                MemoryUtil.memFree(this.mesh);
            }
        }
    }

    /// Reused between scans so scanning a chunk allocates next to nothing
    private static final class Workspace implements SectionOutliner.LineSink {
        private final SectionScanner scanner = new SectionScanner();
        private final SectionOutliner outliner = new SectionOutliner();
        private final MeshBuffer edges = new EdgeBuffer(4096);
        private final MeshBuffer quads = new LineBuffer(256);
        private MeshBuffer lines = this.edges;
        private int minY;
        private int maxY;

        private void resetHeight() {
            this.minY = Integer.MAX_VALUE;
            this.maxY = Integer.MIN_VALUE;
        }

        @Override
        public void line(int x, int y, int z, int axis, int length, int color) {
            this.lines.add(x, y, z, axis, length, color);
            this.minY = Math.min(this.minY, y);
            this.maxY = Math.max(this.maxY, axis == 1 ? y + length : y);
        }
    }
}

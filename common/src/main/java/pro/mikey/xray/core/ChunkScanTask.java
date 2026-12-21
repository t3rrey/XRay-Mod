package pro.mikey.xray.core;

import net.minecraft.core.SectionPos;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.system.MemoryUtil;
import pro.mikey.xray.core.mesh.LineBuffer;
import pro.mikey.xray.core.mesh.SectionOutliner;

import java.nio.ByteBuffer;

/// Scans one chunk and builds its outlines, leaving nothing for the render thread to do but upload them
final class ChunkScanTask implements Runnable {
    private static final float LINE_WIDTH = 1F;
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
            controller.finished(controller.isWanted(this.session, chunkX, chunkZ) ? this.scan(chunkX, chunkZ) : this.result(chunkX, chunkZ, false, null, 0, 0));
        } catch (RuntimeException e) {
            // The game changed the chunk in a way that couldn't be read half way through. Reported as not scanned so it's tried again.
            controller.finished(this.result(chunkX, chunkZ, false, null, 0, 0));
        }
    }

    private Result scan(int chunkX, int chunkZ) {
        Workspace workspace = WORKSPACE.get();
        LineBuffer lines = workspace.lines;
        SectionOutliner outliner = workspace.outliner;
        lines.reset();
        workspace.minY = Integer.MAX_VALUE;
        workspace.maxY = Integer.MIN_VALUE;

        int originX = SectionPos.sectionToBlockCoord(chunkX - this.session.originX());
        int originZ = SectionPos.sectionToBlockCoord(chunkZ - this.session.originZ());

        LevelChunkSection[] sections = this.chunk.getSections();
        for (int i = 0; i < sections.length; i++) {
            LevelChunkSection section = sections[i];
            if (section.hasOnlyAir()) {
                continue;
            }

            workspace.scanner.scan(section, this.session.table(), outliner);
            if (!outliner.isEmpty()) {
                outliner.flush(originX, SectionPos.sectionToBlockCoord(this.chunk.getSectionYFromSectionIndex(i)), originZ, workspace);
            }
        }

        return this.result(chunkX, chunkZ, true, lines.lines() == 0 ? null : lines.copy(), workspace.minY, workspace.maxY);
    }

    private Result result(int chunkX, int chunkZ, boolean scanned, @Nullable ByteBuffer mesh, int minY, int maxY) {
        return new Result(this.session, chunkX, chunkZ, this.version, scanned, mesh, minY, maxY);
    }

    /// @param scanned false when the scan was skipped or failed, and has to be queued again if the chunk still matters
    /// @param mesh    off-heap, whoever takes the result has to free it
    record Result(ScanSession session, int chunkX, int chunkZ, int version, boolean scanned, @Nullable ByteBuffer mesh, int minY, int maxY) {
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
        private final LineBuffer lines = new LineBuffer(4096);
        private int minY;
        private int maxY;

        @Override
        public void line(int x, int y, int z, int axis, int length, int color) {
            this.lines.axisLine(x, y, z, axis, length, color, LINE_WIDTH);
            this.minY = Math.min(this.minY, y);
            this.maxY = Math.max(this.maxY, axis == 1 ? y + length : y);
        }
    }
}

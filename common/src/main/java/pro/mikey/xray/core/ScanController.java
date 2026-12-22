package pro.mikey.xray.core;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import org.jetbrains.annotations.Nullable;
import pro.mikey.xray.XRay;
import pro.mikey.xray.compat.Compatability;
import pro.mikey.xray.core.loot.LootTracker;
import pro.mikey.xray.core.scanner.ScanStore;

import java.util.Comparator;
import java.util.List;
import java.util.Queue;
import java.util.Set;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/// Decides which chunks need scanning. Everything in here belongs to the client thread, apart from the methods marked
/// as being for the scanner threads. They only get a chunk to read and hand back a finished mesh.
public enum ScanController {
    INSTANCE;

    // How far the camera can get from the origin, in chunks, before positions relative to it start to lose precision
    private static final int MAX_ORIGIN_DISTANCE = 128;

    // Finished chunks can land in bursts, so spread the uploads over a few frames
    private static final long UPLOAD_NANOS_PER_FRAME = TimeUnit.MILLISECONDS.toNanos(2);

    private final int maxStepsToScan = 5;

    // Block blackList
    // Todo: move this to a configurable thing
    public static final Set<Block> blackList = Set.of(
            Blocks.AIR,
            Blocks.BEDROCK,
            Blocks.STONE,
            Blocks.GRASS_BLOCK,
            Blocks.DIRT
    );

    private final ThreadPoolExecutor scanners = createScanners();
    private final Queue<ChunkScanTask.Result> finished = new ConcurrentLinkedQueue<>();

    // Read by the scanner threads to drop work that's no longer needed
    @Nullable
    private volatile ScanSession session = null;
    private volatile int centreX;
    private volatile int centreZ;
    private volatile int range;

    private final Long2ObjectOpenHashMap<TrackedChunk> chunks = new Long2ObjectOpenHashMap<>();
    // Chunks around the camera, nearest first
    private List<ChunkPos> chunksInRange = List.of();
    // Set when a chunk might need scanning, so ticks where nothing changed don't have to look
    private boolean sweepNeeded = false;
    private volatile boolean tableOutdated = false;
    @Nullable
    private ClientLevel lastLevel = null;

    public final ScanStore scanStore = new ScanStore();
    public final LootTracker loot = new LootTracker();
    private boolean xrayActive = false;

    private static ThreadPoolExecutor createScanners() {
        int threads = Mth.clamp(Runtime.getRuntime().availableProcessors() / 4, 1, 4);
        var executor = new ThreadPoolExecutor(threads, threads, 10, TimeUnit.SECONDS, new LinkedBlockingQueue<>(), runnable -> {
            Thread thread = new Thread(runnable, "XRay-Scanner");
            thread.setDaemon(true); // Daemon threads do not prevent the JVM from exiting
            thread.setPriority(Thread.NORM_PRIORITY - 2); // Frames come first
            return thread;
        });
        executor.allowCoreThreadTimeOut(true);
        return executor;
    }

    public void init() {
        this.scanStore.load();
    }

    public boolean isActive() {
        return this.xrayActive && Minecraft.getInstance().level != null && Minecraft.getInstance().player != null;
    }

    public void toggleXRay() {
        this.xrayActive = !this.xrayActive;

        if (this.xrayActive) {
            this.scanStore.createDefaultsIfMissing();
            this.requestBlockFinder(true);
        } else {
            this.reset();
        }

        if (!XRay.config().showOverlay.get() && Minecraft.getInstance().player != null) {
            Minecraft.getInstance().player.sendSystemMessage(Component.translatable(this.xrayActive ? "xray.toggle.activated" : "xray.toggle.deactivated"));
        }
    }

    public boolean isLavaActive() {
        return XRay.config().lavaActive.get();
    }

    public void toggleLava() {
        XRay.config().lavaActive.set(!XRay.config().lavaActive.get());
    }

    public boolean isOutliningVeins() {
        return XRay.config().joinedOutlines.get();
    }

    public void toggleOutlines() {
        XRay.config().joinedOutlines.set(!XRay.config().joinedOutlines.get());
    }

    public int getRadius() {
        return Mth.clamp(XRay.config().radius.get(), 0, maxStepsToScan) * 3;
    }

    public int getHalfRange() {
        return Math.max(0, getRadius() / 2);
    }

    public int getVisualRadius() {
        return Math.max(1, getRadius());
    }

    public void incrementCurrentDist() {
        if (XRay.config().radius.get() < maxStepsToScan)
            XRay.config().radius.set(XRay.config().radius.get() + 1);
        else
            XRay.config().radius.set(0);
    }

    public void decrementCurrentDist() {
        if (XRay.config().radius.get() > 0)
            XRay.config().radius.set(XRay.config().radius.get() - 1);
        else
            XRay.config().radius.set(maxStepsToScan);
    }

    /// Chunk the main camera is in, so freecam style mods scan around where you're looking from rather than the player
    private static ChunkPos scanCentre(Minecraft minecraft) {
        Camera camera = minecraft.gameRenderer.getMainCamera();
        if (camera.isInitialized()) {
            return ChunkPos.containing(camera.blockPosition());
        }

        return minecraft.player.chunkPosition();
    }

    /// Queues whatever needs scanning. Called every tick, and with force when the settings might have changed.
    public void requestBlockFinder(boolean force) {
        Minecraft minecraft = Minecraft.getInstance();
        ClientLevel level = minecraft.level;

        // Don't hold on to a level that's been left
        if (level != this.lastLevel) {
            this.reset();
            this.lastLevel = level;
        }

        if (!this.isActive()) {
            return;
        }

        ChunkPos centre = scanCentre(minecraft);
        ScanSession current = this.session;
        if (current != null && centre.getChessboardDistance(current.originX(), current.originZ()) > MAX_ORIGIN_DISTANCE) {
            this.reset();
            current = null;
        }

        // Shader packs can be switched at any time, and need the outlines in a different format
        boolean quads = Compatability.isShaderPackInUse();
        if (current != null && current.quads() != quads) {
            this.reset();
            current = null;
        }

        if (force || this.tableOutdated || current == null) {
            this.tableOutdated = false;

            // Chunks keep their current outlines until the new scan replaces them, so nothing flickers
            BlockColorTable table = BlockColorTable.build(this.scanStore.activeScanTargets(), this.isLavaActive());
            this.session = new ScanSession(table, this.isOutliningVeins(), quads, current == null ? centre.x() : current.originX(), current == null ? centre.z() : current.originZ());
            this.chunks.values().forEach(TrackedChunk::invalidate);
            if (current == null) {
                OutlineRender.setFormat(quads);
            }
            this.sweepNeeded = true;
        }

        int range = this.getHalfRange();
        if (this.chunksInRange.isEmpty() || centre.x() != this.centreX || centre.z() != this.centreZ || range != this.range) {
            this.centreX = centre.x();
            this.centreZ = centre.z();
            this.range = range;
            this.chunksInRange = ChunkPos.rangeClosed(centre, range)
                    .sorted(Comparator.comparingInt(chunk -> chunk.distanceSquared(centre)))
                    .toList();

            this.chunks.values().removeIf(chunk -> {
                if (this.isInRange(chunk.x, chunk.z)) {
                    return false;
                }

                OutlineRender.remove(chunk);
                return true;
            });
            this.sweepNeeded = true;
        }

        if (this.sweepNeeded) {
            this.sweepNeeded = false;
            this.queueOutdated(level);
        }

        this.loot.tick(level, minecraft.player, this.chunksInRange, force);
    }

    private void queueOutdated(ClientLevel level) {
        ScanSession session = this.session;
        if (session.table().isEmpty()) {
            this.chunks.values().forEach(OutlineRender::remove);
            this.chunks.clear();
            return;
        }

        for (ChunkPos pos : this.chunksInRange) {
            long key = pos.pack();
            TrackedChunk tracked = this.chunks.get(key);
            if (tracked != null && tracked.isUpToDate()) {
                continue;
            }

            LevelChunk chunk = level.getChunkSource().getChunk(pos.x(), pos.z(), ChunkStatus.FULL, false);
            if (chunk == null) {
                // Loading it asks for another sweep
                continue;
            }

            if (tracked == null) {
                tracked = new TrackedChunk(pos.x(), pos.z());
                this.chunks.put(key, tracked);
            }

            tracked.queuedVersion = tracked.version;
            this.scanners.execute(new ChunkScanTask(session, chunk, tracked.version));
        }
    }

    /// Uploads finished scans, called at the start of every frame
    void processFinished() {
        if (this.finished.isEmpty()) {
            return;
        }

        long start = System.nanoTime();
        ChunkScanTask.Result result;
        while (System.nanoTime() - start < UPLOAD_NANOS_PER_FRAME && (result = this.finished.poll()) != null) {
            try {
                TrackedChunk tracked = this.chunks.get(ChunkPos.pack(result.chunkX(), result.chunkZ()));
                if (tracked == null || result.session() != this.session) {
                    continue;
                }

                if (!result.scanned()) {
                    if (tracked.queuedVersion == result.version()) {
                        tracked.invalidate();
                        this.sweepNeeded = true;
                    }
                    continue;
                }

                // Two scans of the same chunk can finish in either order
                if (result.version() < tracked.shownVersion) {
                    continue;
                }

                tracked.shownVersion = result.version();
                OutlineRender.replace(tracked, result);
            } finally {
                result.free();
            }
        }
    }

    private void reset() {
        this.session = null;
        this.chunks.clear();
        this.chunksInRange = List.of();
        this.scanners.getQueue().clear();
        for (ChunkScanTask.Result result; (result = this.finished.poll()) != null; ) {
            result.free();
        }

        this.loot.clear();
        OutlineRender.clear();
    }

    private boolean isInRange(int chunkX, int chunkZ) {
        return Math.max(Math.abs(chunkX - this.centreX), Math.abs(chunkZ - this.centreZ)) <= this.range;
    }

    /// For the scanner threads. False once the settings have changed since the scan was queued, or the camera has moved too far away.
    boolean isWanted(ScanSession session, int chunkX, int chunkZ) {
        return session == this.session && this.isInRange(chunkX, chunkZ);
    }

    /// For the scanner threads
    void finished(ChunkScanTask.Result result) {
        this.finished.add(result);
    }

    @Nullable
    ScanSession session() {
        return this.session;
    }

    /// True when every loaded chunk in range has been scanned and is on screen
    public boolean isSettled() {
        return this.isActive() && !this.sweepNeeded && this.finished.isEmpty()
                && this.scanners.getActiveCount() == 0 && this.scanners.getQueue().isEmpty();
    }

    /// The blocks in a tag can change when joining a world or reloading datapacks. Can be called from any thread.
    public void onTagsUpdated() {
        this.tableOutdated = true;
    }

    public void onChunkLoaded(int chunkX, int chunkZ) {
        if (this.session == null || !this.isInRange(chunkX, chunkZ)) {
            return;
        }

        TrackedChunk tracked = this.chunks.get(ChunkPos.pack(chunkX, chunkZ));
        if (tracked != null) {
            tracked.invalidate();
        }

        this.sweepNeeded = true;
    }

    public void onChunkUnloaded(int chunkX, int chunkZ) {
        TrackedChunk tracked = this.chunks.remove(ChunkPos.pack(chunkX, chunkZ));
        if (tracked != null) {
            OutlineRender.remove(tracked);
        }
    }

    public void onBlockChanged(BlockPos pos, BlockState oldState, BlockState newState) {
        ScanSession session = this.session;
        if (session == null || session.table().color(oldState) == session.table().color(newState)) {
            return;
        }

        TrackedChunk tracked = this.chunks.get(ChunkPos.pack(pos));
        if (tracked != null) {
            tracked.invalidate();
            this.sweepNeeded = true;
        }
    }

    /// A chunk in range and what's drawn for it
    static final class TrackedChunk {
        final int x;
        final int z;

        // Goes up when the chunk changes. A scan of an older version still gets shown, but doesn't count as up to date.
        private int version = 0;
        private int queuedVersion = -1;
        private int shownVersion = -1;

        @Nullable
        OutlineRender.Outline outline = null;

        TrackedChunk(int x, int z) {
            this.x = x;
            this.z = z;
        }

        void invalidate() {
            this.version++;
        }

        boolean isUpToDate() {
            return this.queuedVersion == this.version;
        }
    }
}

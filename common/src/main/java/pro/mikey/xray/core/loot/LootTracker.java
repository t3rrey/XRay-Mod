package pro.mikey.xray.core.loot;

import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.phys.AABB;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.system.MemoryUtil;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import pro.mikey.xray.XRay;
import pro.mikey.xray.compat.Compatability;
import pro.mikey.xray.core.mesh.LineBuffer;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;

/// Keeps track of the loot containers around the camera and whether they've been looted.
///
/// Containers are block entities, which chunks already keep a list of, so none of this has to look through any blocks.
/// That makes it cheap enough to check again a few times a second, which picks up containers being looted, refreshed,
/// placed or removed without having to hook into any of it.
public final class LootTracker {
    private static final Logger LOGGER = LoggerFactory.getLogger(LootTracker.class);

    private static final int CHECK_INTERVAL = 5;
    // Thicker than the block outlines, so loot stands out among them
    private static final float LINE_WIDTH = 3F;

    @Nullable
    private LootSource source;
    private boolean sourceLoaded = false;

    private int ticksUntilCheck = 0;
    private List<Container> containers = List.of();
    private int unlootedCount = 0;

    @Nullable
    private Mesh mesh;
    private boolean meshOutdated = false;

    public boolean isSupported() {
        return this.source() != null;
    }

    public boolean isEnabled() {
        return XRay.config().lootActive.get() && this.isSupported();
    }

    public void toggle() {
        XRay.config().lootActive.set(!XRay.config().lootActive.get());
        this.ticksUntilCheck = 0;
    }

    public LootFilter filter() {
        return XRay.config().lootFilter.get();
    }

    public void cycleFilter() {
        XRay.config().lootFilter.set(this.filter().next());
        // Everything is tracked whatever the filter is, so there's no need to look again
        this.meshOutdated = true;
    }

    public int unlootedCount() {
        return this.unlootedCount;
    }

    public int lootedCount() {
        return this.containers.size() - this.unlootedCount;
    }

    public void tick(ClientLevel level, Player player, List<ChunkPos> chunks, boolean force) {
        if (!this.isEnabled()) {
            this.clear();
            return;
        }

        if (!force && --this.ticksUntilCheck > 0) {
            return;
        }

        this.ticksUntilCheck = CHECK_INTERVAL;
        if (force) {
            this.meshOutdated = true; // The colors might have changed
        }

        List<Container> found;
        try {
            found = this.find(this.source, level, player, chunks);
        } catch (LinkageError e) {
            LOGGER.error("This version of Lootr isn't supported, loot can't be shown", e);
            this.source = null;
            return;
        }

        if (!found.equals(this.containers)) {
            this.containers = found;
            this.unlootedCount = (int) found.stream().filter(container -> container.state() == LootState.UNLOOTED).count();
            this.meshOutdated = true;
        }
    }

    private List<Container> find(LootSource source, ClientLevel level, Player player, List<ChunkPos> chunks) {
        List<Container> found = new ArrayList<>(this.containers.size() + 8);
        if (chunks.isEmpty()) {
            return found;
        }

        for (ChunkPos pos : chunks) {
            LevelChunk chunk = level.getChunkSource().getChunk(pos.x(), pos.z(), ChunkStatus.FULL, false);
            if (chunk == null) {
                continue;
            }

            for (BlockEntity blockEntity : chunk.getBlockEntities().values()) {
                LootState state = source.stateOf(blockEntity, player);
                if (state != null) {
                    found.add(new Container(new AABB(blockEntity.getBlockPos()), state));
                }
            }
        }

        // The first chunk is the one the camera is in, and the last one is as far away from it as they get
        ChunkPos centre = chunks.getFirst();
        int range = centre.getChessboardDistance(chunks.getLast());

        for (Entity entity : level.entitiesForRendering()) {
            BlockPos pos = entity.blockPosition();
            if (centre.getChessboardDistance(SectionPos.blockToSectionCoord(pos.getX()), SectionPos.blockToSectionCoord(pos.getZ())) > range) {
                continue;
            }

            LootState state = source.stateOf(entity, player);
            if (state != null) {
                found.add(new Container(entity.getBoundingBox(), state));
            }
        }

        return found;
    }

    /// Outlines of the containers the filter lets through, or null if there aren't any
    ///
    /// @param originX chunk to position the outlines relative to
    @Nullable
    public Mesh mesh(int originX, int originZ) {
        if (this.meshOutdated || this.mesh != null && (this.mesh.originX != originX || this.mesh.originZ != originZ)) {
            this.meshOutdated = false;
            this.closeMesh();
            this.mesh = this.build(originX, originZ);
        }

        return this.mesh;
    }

    @Nullable
    private Mesh build(int originX, int originZ) {
        LootFilter filter = this.filter();
        int unlooted = XRay.config().lootUnlootedColor();
        int looted = XRay.config().lootLootedColor();
        int blockX = SectionPos.sectionToBlockCoord(originX);
        int blockZ = SectionPos.sectionToBlockCoord(originZ);

        LineBuffer lines = new LineBuffer(this.containers.size() * 12);
        for (Container container : this.containers) {
            if (!filter.shows(container.state())) {
                continue;
            }

            AABB box = container.box();
            lines.box(
                    (float) (box.minX - blockX), (float) box.minY, (float) (box.minZ - blockZ),
                    (float) (box.maxX - blockX), (float) box.maxY, (float) (box.maxZ - blockZ),
                    container.state() == LootState.UNLOOTED ? unlooted : looted, LINE_WIDTH
            );
        }

        if (lines.lines() == 0) {
            return null;
        }

        ByteBuffer vertices = lines.copy();
        try {
            GpuBuffer buffer = RenderSystem.getDevice().createBuffer(() -> "XRay loot", GpuBuffer.USAGE_VERTEX, vertices);
            return new Mesh(buffer, lines.lines(), originX, originZ);
        } finally {
            MemoryUtil.memFree(vertices);
        }
    }

    public void clear() {
        this.containers = List.of();
        this.unlootedCount = 0;
        this.ticksUntilCheck = 0;
        this.meshOutdated = false;
        this.closeMesh();
    }

    private void closeMesh() {
        if (this.mesh != null) {
            this.mesh.buffer.close();
            this.mesh = null;
        }
    }

    @Nullable
    private LootSource source() {
        if (!this.sourceLoaded) {
            this.sourceLoaded = true;
            this.source = Compatability.createLootSource();
        }

        return this.source;
    }

    private record Container(AABB box, LootState state) {
    }

    public record Mesh(GpuBuffer buffer, int lines, int originX, int originZ) {
    }
}

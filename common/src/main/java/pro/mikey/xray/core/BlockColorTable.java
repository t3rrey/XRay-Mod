package pro.mikey.xray.core;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluids;
import pro.mikey.xray.core.scanner.ScanType;

import java.util.Collection;

/// Outline color for every block state in the game, worked out once per scan so checking a block is an array read
/// however many blocks are on the list. Never modified once built, so it's safe to share with the scanner threads.
public final class BlockColorTable {
    /// Fully transparent, so it can't clash with a color anyone would be able to see
    public static final int NONE = 0;
    private static final int LAVA_COLOR = 0xFFFF0000;

    private final int[] colors;
    private final boolean empty;
    private final boolean translucent;

    private BlockColorTable(int[] colors, boolean empty, boolean translucent) {
        this.colors = colors;
        this.empty = empty;
        this.translucent = translucent;
    }

    public static BlockColorTable build(Collection<ScanType> targets, boolean lava) {
        int[] colors = new int[Block.BLOCK_STATE_REGISTRY.size()];
        boolean[] any = new boolean[1];
        boolean translucent = false;

        for (ScanType target : targets) {
            int color = target.colorInt();
            translucent |= color >>> 24 != 0xFF;
            target.forEachBlock(block -> {
                if (ScanController.blackList.contains(block)) {
                    return;
                }

                for (BlockState state : block.getStateDefinition().getPossibleStates()) {
                    int id = Block.BLOCK_STATE_REGISTRY.getId(state);
                    // When something is on the list more than once the first entry wins
                    if (id >= 0 && colors[id] == NONE) {
                        colors[id] = color;
                        any[0] = true;
                    }
                }
            });
        }

        if (lava) {
            for (BlockState state : Block.BLOCK_STATE_REGISTRY) {
                var fluid = state.getFluidState().getType();
                if (fluid == Fluids.LAVA || fluid == Fluids.FLOWING_LAVA) {
                    colors[Block.BLOCK_STATE_REGISTRY.getId(state)] = LAVA_COLOR;
                    any[0] = true;
                }
            }
        }

        return new BlockColorTable(colors, !any[0], translucent);
    }

    public int color(BlockState state) {
        return this.color(Block.BLOCK_STATE_REGISTRY.getId(state));
    }

    public int color(int stateId) {
        return stateId >= 0 && stateId < this.colors.length ? this.colors[stateId] : NONE;
    }

    /// Whether any of the colors can be seen through
    public boolean isTranslucent() {
        return this.translucent;
    }

    public boolean isEmpty() {
        return this.empty;
    }
}

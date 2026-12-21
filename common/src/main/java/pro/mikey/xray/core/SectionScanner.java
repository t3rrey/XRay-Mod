package pro.mikey.xray.core;

import net.minecraft.util.BitStorage;
import net.minecraft.util.SimpleBitStorage;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.GlobalPalette;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.Palette;
import net.minecraft.world.level.chunk.PalettedContainer;
import pro.mikey.xray.core.mesh.SectionOutliner;

/// Finds the blocks of a section that need an outline.
///
/// A section stores its blocks as indexes into a small palette of the block states used in it, so the palette alone
/// rules out most sections. For the rest the packed indexes are read directly, only resolving each palette entry once.
/// The game can be changing the section at the same time, a torn read is fine as the change queues another scan.
///
/// Not thread safe, each scanner thread has its own.
public final class SectionScanner {
    private static final int SECTION_BLOCKS = 16 * 16 * 16;

    private int[] paletteColors = new int[256];
    private final int[] unpacked = new int[SECTION_BLOCKS];

    public void scan(LevelChunkSection section, BlockColorTable table, SectionOutliner out) {
        PalettedContainer.Data<BlockState> data = section.getStates().data;
        Palette<BlockState> palette = data.palette();
        BitStorage storage = data.storage();

        boolean global = palette instanceof GlobalPalette;
        int[] colors = this.paletteColors;
        int size = 0;

        if (!global) {
            size = palette.getSize();
            if (size > colors.length) {
                colors = this.paletteColors = new int[size];
            }

            boolean any = false;
            for (int i = 0; i < size; i++) {
                colors[i] = table.color(palette.valueFor(i));
                any |= colors[i] != BlockColorTable.NONE;
            }

            if (!any) {
                return;
            }
        }

        if (!(storage instanceof SimpleBitStorage)) {
            storage.unpack(this.unpacked);
            for (int index = 0; index < SECTION_BLOCKS; index++) {
                int id = this.unpacked[index];
                int color = global ? table.color(id) : id < size ? colors[id] : BlockColorTable.NONE;
                if (color != BlockColorTable.NONE) {
                    out.add(index, color);
                }
            }
            return;
        }

        int bits = storage.getBits();
        int perLong = 64 / bits;
        long mask = (1L << bits) - 1;
        int index = 0;

        for (long packed : storage.getRaw()) {
            int end = Math.min(index + perLong, SECTION_BLOCKS);
            for (; index < end; index++) {
                int id = (int) (packed & mask);
                packed >>>= bits;

                int color = global ? table.color(id) : id < size ? colors[id] : BlockColorTable.NONE;
                if (color != BlockColorTable.NONE) {
                    out.add(index, color);
                }
            }
        }
    }
}

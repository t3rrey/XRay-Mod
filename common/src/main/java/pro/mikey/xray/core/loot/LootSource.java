package pro.mikey.xray.core.loot;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.jetbrains.annotations.Nullable;

/// Something that can tell loot containers apart from any other container. The base game never tells the client, so
/// this needs a mod that does.
public interface LootSource {
    /// @return null when the block isn't a loot container
    @Nullable
    LootState stateOf(BlockEntity blockEntity, Player player);

    /// @return null when the entity isn't a loot container
    @Nullable
    LootState stateOf(Entity entity, Player player);
}

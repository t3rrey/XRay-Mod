package pro.mikey.xray.compat;

import it.unimi.dsi.fastutil.objects.Reference2BooleanMap;
import it.unimi.dsi.fastutil.objects.Reference2BooleanOpenHashMap;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import noobanidus.mods.lootr.common.api.LootrAPI;
import noobanidus.mods.lootr.common.api.interfaces.IClientHasOpeners;
import org.jetbrains.annotations.Nullable;
import pro.mikey.xray.core.loot.LootSource;
import pro.mikey.xray.core.loot.LootState;

/// Lootr turns loot containers into its own and tells the client which of them the player has opened, on servers as
/// well. Going through its wrappers also covers containers other mods have added to it.
///
/// Only loaded when Lootr is installed, as it references Lootr classes directly
public final class LootrCompat implements LootSource {
    // Whether something is a Lootr container only depends on its type, and nearly nothing is
    private final Reference2BooleanMap<BlockEntityType<?>> blockEntityTypes = new Reference2BooleanOpenHashMap<>();
    private final Reference2BooleanMap<EntityType<?>> entityTypes = new Reference2BooleanOpenHashMap<>();

    @Override
    @Nullable
    public LootState stateOf(BlockEntity blockEntity, Player player) {
        if (!this.blockEntityTypes.computeIfAbsent(blockEntity.getType(), type -> LootrAPI.wrapBlockEntity(blockEntity) != null)) {
            return null;
        }

        return stateOf(LootrAPI.wrapBlockEntity(blockEntity), player);
    }

    @Override
    @Nullable
    public LootState stateOf(Entity entity, Player player) {
        if (!this.entityTypes.computeIfAbsent(entity.getType(), type -> LootrAPI.wrapEntity(entity) != null)) {
            return null;
        }

        return stateOf(LootrAPI.wrapEntity(entity), player);
    }

    @Nullable
    private static LootState stateOf(@Nullable IClientHasOpeners container, Player player) {
        if (container == null) {
            return null;
        }

        return container.hasClientOpened(player) ? LootState.LOOTED : LootState.UNLOOTED;
    }
}

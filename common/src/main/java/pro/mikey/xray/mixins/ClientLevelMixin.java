package pro.mikey.xray.mixins;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import pro.mikey.xray.core.ScanController;

@Mixin(ClientLevel.class)
public abstract class ClientLevelMixin {
    /// Called for every block that changes on the client. Unlike setBlock it isn't shared with the server, which runs on
    /// its own thread in singleplayer.
    @Inject(method = "setBlocksDirty", at = @At("HEAD"))
    private void xray$onBlockChanged(BlockPos pos, BlockState oldState, BlockState newState, CallbackInfo ci) {
        ScanController.INSTANCE.onBlockChanged(pos, oldState, newState);
    }
}

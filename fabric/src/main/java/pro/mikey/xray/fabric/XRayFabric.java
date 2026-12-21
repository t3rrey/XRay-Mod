package pro.mikey.xray.fabric;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientChunkEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.CommonLifecycleEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import pro.mikey.xray.ClientController;
import pro.mikey.xray.XRay;
import pro.mikey.xray.core.OutlineRender;
import pro.mikey.xray.screens.HudOverlay;
import pro.mikey.xray.core.ScanController;

public class XRayFabric implements ClientModInitializer {
    private static final Identifier HUD_ELEMENT_ID = XRay.id("xray_overlay");

    @Override
    public void onInitializeClient() {
        XRay.INSTANCE.init();

        XRay.KEYS.forEach(KeyMappingHelper::registerKeyMapping);

        ClientTickEvents.END_CLIENT_TICK.register(this::clientTickEvent);
        ClientChunkEvents.CHUNK_LOAD.register((level, chunk) -> ScanController.INSTANCE.onChunkLoaded(chunk.getPos().x(), chunk.getPos().z()));
        ClientChunkEvents.CHUNK_UNLOAD.register((level, chunk) -> ScanController.INSTANCE.onChunkUnloaded(chunk.getPos().x(), chunk.getPos().z()));
        CommonLifecycleEvents.TAGS_LOADED.register((registries, client) -> ScanController.INSTANCE.onTagsUpdated());
        ClientLifecycleEvents.CLIENT_STARTED.register((mc) -> ClientController.onSetup());
        LevelRenderEvents.AFTER_TRANSLUCENT_FEATURES.register(this::renderOverlay);

        HudElementRegistry.addLast(HUD_ELEMENT_ID, (guiGraphics, tickCounter) -> HudOverlay.renderGameOverlayEvent(guiGraphics));
    }

    private void renderOverlay(LevelRenderContext levelRenderContext) {
        OutlineRender.renderBlocks();
    }

    private void clientTickEvent(Minecraft mc) {
        XRay.INSTANCE.handleKeys();
        ScanController.INSTANCE.requestBlockFinder(false);
    }
}

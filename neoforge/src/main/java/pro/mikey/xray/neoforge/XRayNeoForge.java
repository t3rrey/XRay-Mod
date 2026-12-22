package pro.mikey.xray.neoforge;

import net.minecraft.resources.Identifier;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.client.event.*;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.TagsUpdatedEvent;
import net.neoforged.neoforge.event.level.ChunkEvent;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import pro.mikey.xray.ClientController;
import pro.mikey.xray.XRay;
import pro.mikey.xray.screens.HudOverlay;
import pro.mikey.xray.core.ScanController;
import pro.mikey.xray.core.OutlineRender;

@Mod(XRay.MOD_ID)
public class XRayNeoForge {
	private static final Identifier GUI_LAYER_ID = XRay.id("xray_overlay");

	public static final Logger LOGGER = LogManager.getLogger();

	public XRayNeoForge(IEventBus eventBus) {
		if (!FMLEnvironment.getDist().isClient()) {
			return;
		}

		XRay.INSTANCE.init();

		eventBus.addListener(this::registerKeyBinding);
		eventBus.addListener(this::registerPipeline);
		NeoForge.EVENT_BUS.addListener(this::tickEnd);
		NeoForge.EVENT_BUS.addListener(this::onChunkLoad);
		NeoForge.EVENT_BUS.addListener(this::onChunkUnload);
		NeoForge.EVENT_BUS.addListener(this::onTagsUpdated);
		eventBus.addListener(this::onClientSetup);

		NeoForge.EVENT_BUS.addListener(this::onWorldRenderLast);
		eventBus.addListener(this::registerGuiLayer);
	}

	private void registerGuiLayer(RegisterGuiLayersEvent event) {
		event.registerAboveAll(GUI_LAYER_ID, (guiGraphics, tickCounter) -> HudOverlay.renderGameOverlayEvent(guiGraphics));
	}

	private void onWorldRenderLast(RenderLevelStageEvent.AfterWeather event) {
		OutlineRender.renderBlocks();
	}

	public void onClientSetup(FMLClientSetupEvent event) {
		ClientController.onSetup();
	}

	public void registerKeyBinding(RegisterKeyMappingsEvent event) {
		XRay.KEYS.forEach(event::register);
	}

	public void registerPipeline(RegisterRenderPipelinesEvent event) {
		event.registerPipeline(OutlineRender.LINES_PIPELINE);
		event.registerPipeline(OutlineRender.EDGES_PIPELINE);
		event.registerPipeline(OutlineRender.TRANSLUCENT_EDGES_PIPELINE);
	}

	public void tickEnd(ClientTickEvent.Post event) {
		XRay.INSTANCE.handleKeys();
		ScanController.INSTANCE.requestBlockFinder(false);
	}

	private void onChunkLoad(ChunkEvent.Load event) {
		if (event.getLevel().isClientSide()) {
			ScanController.INSTANCE.onChunkLoaded(event.getChunk().getPos().x(), event.getChunk().getPos().z());
		}
	}

	private void onChunkUnload(ChunkEvent.Unload event) {
		if (event.getLevel().isClientSide()) {
			ScanController.INSTANCE.onChunkUnloaded(event.getChunk().getPos().x(), event.getChunk().getPos().z());
		}
	}

	private void onTagsUpdated(TagsUpdatedEvent event) {
		ScanController.INSTANCE.onTagsUpdated();
	}
}

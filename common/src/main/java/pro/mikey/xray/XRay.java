package pro.mikey.xray;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.lwjgl.glfw.GLFW;
import pro.mikey.xray.compat.Compatability;
import pro.mikey.xray.screens.ScanManageScreen;
import pro.mikey.xray.utils.XPlatShim;
import pro.mikey.xray.core.ScanController;
import pro.mikey.xray.core.loot.LootTracker;

import java.util.List;
import java.util.ServiceLoader;

public enum XRay {
	INSTANCE;

	public static final String MOD_ID = "xray";
	private static final Logger LOGGER = LogManager.getLogger();

	public static final XPlatShim XPLAT = ServiceLoader.load(XPlatShim.class).findFirst().orElseThrow();

    private static final KeyMapping.Category CATEGORY = KeyMapping.Category.register(XRay.id("category"));
	public static final KeyMapping TOGGLE_KEY = new KeyMapping(I18n.get("xray.config.toggle"), GLFW.GLFW_KEY_BACKSLASH, CATEGORY);
	public static final KeyMapping OPEN_GUI_KEY = new KeyMapping(I18n.get("xray.config.open"), GLFW.GLFW_KEY_G, CATEGORY);

	// Unbound in most packs, including All the Mods 11
	public static final KeyMapping TOGGLE_LOOT_KEY = new KeyMapping("xray.config.toggle_loot", GLFW.GLFW_KEY_SEMICOLON, CATEGORY);
	public static final KeyMapping LOOT_FILTER_KEY = new KeyMapping("xray.config.loot_filter", GLFW.GLFW_KEY_APOSTROPHE, CATEGORY);
	public static final List<KeyMapping> KEYS = List.of(TOGGLE_KEY, OPEN_GUI_KEY, TOGGLE_LOOT_KEY, LOOT_FILTER_KEY);

	public void init() {
		Compatability.init();
	}

	public void onToggleKeyPressed() {
		if (minecraftNotReady()) {
			LOGGER.warn("Cannot toggle X-Ray, Minecraft is not ready.");
			return;
		}

		ScanController.INSTANCE.toggleXRay();
	}

	/// Runs whatever the pressed keys are for, ignoring them while a screen is open
	public void handleKeys() {
		if (minecraftNotReady()) {
			return;
		}

		while (TOGGLE_KEY.consumeClick()) {
			onToggleKeyPressed();
		}

		while (TOGGLE_LOOT_KEY.consumeClick()) {
			onToggleLootKeyPressed();
		}

		while (LOOT_FILTER_KEY.consumeClick()) {
			onLootFilterKeyPressed();
		}

		if (OPEN_GUI_KEY.consumeClick()) {
			onOpenGuiKeyPressed();
		}
	}

	private void onToggleLootKeyPressed() {
		LootTracker loot = ScanController.INSTANCE.loot;
		if (!loot.isSupported()) {
			showMessage(Component.translatable("xray.loot.unsupported"));
			return;
		}

		// Loot is part of XRay, so asking for it while XRay is off should turn on both
		if (!ScanController.INSTANCE.isActive()) {
			if (!loot.isEnabled()) {
				loot.toggle();
			}

			ScanController.INSTANCE.toggleXRay();
		} else {
			loot.toggle();
		}

		showLootStatus(loot);
	}

	private void onLootFilterKeyPressed() {
		LootTracker loot = ScanController.INSTANCE.loot;
		if (!loot.isEnabled() || !ScanController.INSTANCE.isActive()) {
			return;
		}

		loot.cycleFilter();
		showLootStatus(loot);
	}

	private static void showLootStatus(LootTracker loot) {
		showMessage(loot.isEnabled()
				? Component.translatable("xray.loot.status", loot.filter().label())
				: Component.translatable("xray.loot.status", CommonComponents.OPTION_OFF));
	}

	private static void showMessage(Component message) {
		Minecraft.getInstance().player.sendOverlayMessage(message);
	}

	public void onOpenGuiKeyPressed() {
		if (minecraftNotReady()) {
			LOGGER.warn("Cannot open GUI, Minecraft is not ready.");
			return;
		}

		Minecraft.getInstance().setScreen(new ScanManageScreen());
	}

	private boolean minecraftNotReady() {
		Minecraft mc = Minecraft.getInstance();

		return mc.player == null || Minecraft.getInstance().screen != null || Minecraft.getInstance().level == null;
	}

	public static Identifier id(String path) {
		return Identifier.fromNamespaceAndPath(MOD_ID, path);
	}

	public static Identifier assetLocation(String path) {
		return Identifier.fromNamespaceAndPath(MOD_ID, "textures/" + path);
	}

	public static Configuration config() {
		return Configuration.INSTANCE;
	}
}

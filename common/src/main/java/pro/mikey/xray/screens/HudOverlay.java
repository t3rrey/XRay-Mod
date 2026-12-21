package pro.mikey.xray.screens;

import com.mojang.blaze3d.systems.GpuDevice;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import pro.mikey.xray.XRay;
import pro.mikey.xray.core.ScanController;
import pro.mikey.xray.core.loot.LootTracker;

public class HudOverlay {
    private static final Identifier CIRCLE = XRay.assetLocation("gui/circle.png");

    public static void renderGameOverlayEvent(GuiGraphicsExtractor graphics) {
        // Draw Indicator
        if(!ScanController.INSTANCE.isActive() || !XRay.config().showOverlay.get())
            return;

        GpuDevice gpuDevice = RenderSystem.tryGetDevice();
        boolean renderDebug = gpuDevice != null && gpuDevice.isDebuggingEnabled();

        int x = 5, y = 5;
        if (renderDebug) {
            x = Minecraft.getInstance().getWindow().getGuiScaledWidth() - 10;
            y = Minecraft.getInstance().getWindow().getGuiScaledHeight() - 10;
        }

        graphics.blit(RenderPipelines.GUI_TEXTURED, CIRCLE, x, y, 0f, 0f, 5, 5, 5, 5, 0xFF00FF00);

        int width = Minecraft.getInstance().font.width(I18n.get("xray.overlay"));
        graphics.text(Minecraft.getInstance().font, I18n.get("xray.overlay"), x + (!renderDebug ? 10 : -width - 5), y - (!renderDebug ? 1 : 2), 0xff00ff00);

        LootTracker loot = ScanController.INSTANCE.loot;
        if (loot.isEnabled()) {
            Font font = Minecraft.getInstance().font;
            Component text = Component.translatable("xray.overlay.loot", loot.filter().label(), loot.unlootedCount(), loot.lootedCount());
            int offset = font.lineHeight + 1;
            graphics.text(font, text, renderDebug ? x - font.width(text) - 5 : x + 10, renderDebug ? y - 2 - offset : y - 1 + offset, XRay.config().lootUnlootedColor() | 0xFF000000);
        }
    }
}

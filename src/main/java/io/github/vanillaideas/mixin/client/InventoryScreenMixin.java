package io.github.vanillaideas.mixin.client;

import io.github.vanillaideas.belt.ToolBelts;
import io.github.vanillaideas.client.ToolBeltSlotFrames;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.InventoryMenu;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;


@Mixin(InventoryScreen.class)
abstract class InventoryScreenMixin extends AbstractContainerScreen<InventoryMenu> {
    @Unique private static final Identifier vanillaIdeas$INVENTORY_TEXTURE =
        Identifier.withDefaultNamespace("textures/gui/container/inventory.png");

    private InventoryScreenMixin(InventoryMenu menu, Inventory inventory) {
        super(menu, inventory, null);
    }

    @Inject(method = "extractBackground", at = @At("TAIL"))
    private void vanillaIdeas$drawToolBeltInventoryBar(GuiGraphicsExtractor graphics, CallbackInfo ci) {
        int xo = this.leftPos;
        int yo = this.topPos;

        boolean detached = ToolBeltSlotFrames.usesRecolourful();
        if (detached) {
            // Use the pack's own two-slot armor frame and join it to the shield pedestal's bottom edge.
            graphics.blit(GuiPipeline.TEXTURED, vanillaIdeas$INVENTORY_TEXTURE,
                xo + 72, yo + 40, 3, 4, 25, 38, 256, 256);
        } else {
            // Sample the empty offhand frame from the same texture as the inventory background.
            graphics.blit(GuiPipeline.TEXTURED, vanillaIdeas$INVENTORY_TEXTURE,
                xo + 76, yo + 43, 76, 61, 18, 18, 256, 256);
        }

        if (this.minecraft == null || this.minecraft.player == null || ToolBelts.getEquippedBelt(this.minecraft.player).isEmpty()) {
            return;
        }

        // Centered raised vanilla GUI panel above inventory holding 6 utility slots
        int px = xo + 28;
        int py = yo - 31;
        int pw = 120;
        int ph = 28;

        graphics.fill(px + 1, py, px + pw - 1, py + ph, 0xFF000000);
        graphics.fill(px, py + 1, px + pw, py + ph - 1, 0xFF000000);
        graphics.fill(px + 1, py + 1, px + pw - 1, py + ph - 1, 0xFFC6C6C6);
        graphics.fill(px + 1, py + 1, px + pw - 2, py + 3, 0xFFFFFFFF);
        graphics.fill(px + 1, py + 1, px + 3, py + ph - 2, 0xFFFFFFFF);
        graphics.fill(px + 2, py + ph - 3, px + pw - 1, py + ph - 1, 0xFF555555);
        graphics.fill(px + pw - 3, py + 2, px + pw - 1, py + ph - 1, 0xFF555555);
        graphics.fill(px + 3, py + 3, px + pw - 3, py + ph - 3, 0xFFC6C6C6);

        ToolBeltSlotFrames.drawRow(graphics, xo + 33, yo - 27, detached);
    }
}

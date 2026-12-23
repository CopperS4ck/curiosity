package io.github.vanillaideas.mixin.client;

import io.github.vanillaideas.belt.ToolBeltContainer;
import io.github.vanillaideas.belt.ToolBelts;
import io.github.vanillaideas.client.ToolBeltSlotFrames;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.CreativeModeTab;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(CreativeModeInventoryScreen.class)
abstract class CreativeModeInventoryScreenMixin extends AbstractContainerScreen<CreativeModeInventoryScreen.ItemPickerMenu> {
    @Unique private static final Identifier vanillaIdeas$SLOT_SPRITE = Identifier.withDefaultNamespace("container/slot");

    @Shadow private static CreativeModeTab selectedTab;
    @Shadow private boolean hasClickedOutside;

    private CreativeModeInventoryScreenMixin(CreativeModeInventoryScreen.ItemPickerMenu menu, Inventory inventory) {
        super(menu, inventory, null);
    }

    @Inject(method = "updateSlotWidgets", at = @At("HEAD"))
    private void vanillaIdeas$repositionCreativeBeltSlots(CallbackInfo ci) {
        if (selectedTab.getType() != CreativeModeTab.Type.INVENTORY) {
            return;
        }
        int beltOrder = 0;
        for (Slot slot : this.menu.slots) {
            if (slot.container instanceof ToolBeltContainer) {
                SlotAccessor acc = (SlotAccessor) slot;
                if (beltOrder == 0) {
                    // Place Tool Belt slot cleanly on the right, mirroring shield slot (35, 20)
                    acc.vanillaIdeas$setX(127);
                    acc.vanillaIdeas$setY(20);
                } else {
                    // Place 6 utility slots centered above top creative tabs
                    acc.vanillaIdeas$setX(43 + (beltOrder - 1) * 18);
                    acc.vanillaIdeas$setY(-54);
                }
                beltOrder++;
            }
        }
    }

    @Inject(method = "extractBackground", at = @At("TAIL"))
    private void vanillaIdeas$drawCreativeBeltUi(GuiGraphicsExtractor graphics, CallbackInfo ci) {
        if (selectedTab.getType() != CreativeModeTab.Type.INVENTORY) {
            return;
        }
        int xo = this.leftPos;
        int yo = this.topPos;

        // Slot frame for Tool Belt on the right side
        graphics.blitSprite(GuiPipeline.TEXTURED, vanillaIdeas$SLOT_SPRITE, xo + 126, yo + 19, 18, 18);

        if (this.minecraft == null || this.minecraft.player == null || ToolBelts.getEquippedBelt(this.minecraft.player).isEmpty()) {
            return;
        }

        // Raised centered vanilla panel above creative tabs holding 6 utility slots
        int px = xo + 37;
        int py = yo - 59;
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

        ToolBeltSlotFrames.drawRow(graphics, xo + 42, yo - 55, ToolBeltSlotFrames.usesRecolourful());
    }

    @Inject(method = "hasClickedOutside", at = @At("RETURN"), cancellable = true)
    private void vanillaIdeas$keepCreativeBeltInsideBounds(
        double mx, double my, CallbackInfoReturnable<Boolean> cir
    ) {
        if (!cir.getReturnValue() || selectedTab.getType() != CreativeModeTab.Type.INVENTORY) {
            return;
        }
        if (this.minecraft == null || this.minecraft.player == null || ToolBelts.getEquippedBelt(this.minecraft.player).isEmpty()) {
            return;
        }
        int left = this.leftPos + 37;
        int top = this.topPos - 59;
        if (mx >= left && mx < left + 120 && my >= top && my < top + 28) {
            this.hasClickedOutside = false;
            cir.setReturnValue(false);
        }
    }
}

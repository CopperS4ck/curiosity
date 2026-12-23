package io.github.vanillaideas.mixin.client;

import io.github.vanillaideas.belt.ToolBeltContainer;
import io.github.vanillaideas.belt.ToolBelts;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.world.inventory.AbstractContainerMenu;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(AbstractContainerScreen.class)
abstract class AbstractContainerScreenBeltMixin {
    @Shadow protected AbstractContainerMenu menu;
    @Shadow protected int leftPos;
    @Shadow protected int topPos;

    @Inject(method = "hasClickedOutside", at = @At("HEAD"), cancellable = true)
    private void vanillaIdeas$keepBeltBarInsideBounds(
        double mx, double my, CallbackInfoReturnable<Boolean> cir
    ) {
        boolean creative = (Object) this instanceof CreativeModeInventoryScreen;
        if (!creative && !((Object) this instanceof InventoryScreen)) return;
        int left = this.leftPos + (creative ? 37 : 28);
        int top = this.topPos - (creative ? 59 : 31);
        if (mx < left || mx >= left + 120 || my < top || my >= top + 28) return;
        var player = Minecraft.getInstance().player;
        if (player == null || ToolBelts.getEquippedBelt(player).isEmpty()) return;
        if (!creative) {
            cir.setReturnValue(false);
            return;
        }
        for (int i = 0; i < menu.slots.size(); i++) {
            if (menu.slots.get(i).container instanceof ToolBeltContainer) {
                cir.setReturnValue(false);
                return;
            }
        }
    }
}

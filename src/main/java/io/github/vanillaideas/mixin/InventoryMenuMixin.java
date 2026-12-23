package io.github.vanillaideas.mixin;

import io.github.vanillaideas.belt.ToolBeltContainer;
import io.github.vanillaideas.belt.ToolBelts;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.inventory.RecipeBookMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(InventoryMenu.class)
abstract class InventoryMenuMixin extends RecipeBookMenu {
    @Shadow @Final private Player owner;

    @Unique private int vanillaIdeas$beltSlotIndex = -1;

    private InventoryMenuMixin() {
        super(null, 0);
    }

    @Inject(method = "<init>", at = @At("TAIL"))
    private void vanillaIdeas$addToolBeltSlots(Inventory inventory, boolean active, Player owner, CallbackInfo ci) {
        ToolBeltContainer beltContainer = new ToolBeltContainer(owner);
        this.vanillaIdeas$beltSlotIndex = this.slots.size();

        // Slot 0 of beltContainer: the Tool Belt itself, directly above offhand shield (77, 62) -> (77, 44)
        this.addSlot(new Slot(beltContainer, 0, 77, 44, Slot.Section.EQUIPMENT) {
            @Override
            public boolean mayPlace(ItemStack stack) {
                return stack.is(ToolBelts.TOOL_BELT);
            }

            @Override
            public int getMaxStackSize() {
                return 1;
            }

            @Override
            public void setByPlayer(ItemStack newStack, ItemStack oldStack) {
                if (!newStack.isEmpty() && !ItemStack.isSameItem(newStack, oldStack)) {
                    owner.level().playSound(null, owner.getX(), owner.getY(), owner.getZ(),
                        SoundEvents.ARMOR_EQUIP_LEATHER.value(), net.minecraft.sounds.SoundSource.PLAYERS, 1.0F, 1.0F);
                }
                super.setByPlayer(newStack, oldStack);
            }

            @Override
            public Identifier getNoItemIcon() {
                return ToolBelts.EMPTY_BELT_SLOT_ICON;
            }
        });

        // Slots 1..6 of beltContainer: 6 utility slots centered above inventory (x=34..124, y=-26)
        for (int i = 0; i < ToolBelts.BELT_SLOTS; i++) {
            final int beltIndex = i;
            this.addSlot(new Slot(beltContainer, 1 + i, 34 + i * 18, -26, Slot.Section.CONTAINER) {
                @Override
                public boolean isActive() {
                    return !ToolBelts.getEquippedBelt(owner).isEmpty();
                }

                @Override
                public boolean mayPlace(ItemStack stack) {
                    return ToolBelts.isValidForBeltSlot(owner, beltIndex, stack);
                }

                @Override
                public int getMaxStackSize() {
                    return 1;
                }

                @Override
                public Identifier getNoItemIcon() {
                    return ToolBelts.EMPTY_UTILITY_ICONS[beltIndex];
                }
            });
        }
    }

    @Inject(method = "quickMoveStack", at = @At("HEAD"), cancellable = true)
    private void vanillaIdeas$quickMoveBeltSlots(Player player, int slotIndex, CallbackInfoReturnable<ItemStack> cir) {
        if (this.vanillaIdeas$beltSlotIndex < 0) return;
        int firstUtility = this.vanillaIdeas$beltSlotIndex + 1;
        int endBelt = firstUtility + ToolBelts.BELT_SLOTS;

        if (slotIndex >= this.vanillaIdeas$beltSlotIndex && slotIndex < endBelt) {
            Slot slot = this.slots.get(slotIndex);
            if (!slot.hasItem()) {
                cir.setReturnValue(ItemStack.EMPTY);
                return;
            }
            ItemStack stack = slot.getItem();
            ItemStack copy = stack.copy();
            if (!this.moveItemStackTo(stack, 9, 45, false)) {
                cir.setReturnValue(ItemStack.EMPTY);
                return;
            }
            if (stack.isEmpty()) {
                slot.setByPlayer(ItemStack.EMPTY, copy);
            } else {
                slot.setChanged();
            }
            cir.setReturnValue(copy);
            return;
        }

        // Shift-click from player inventory into Tool Belt slot or active utility slots
        if (slotIndex >= 9 && slotIndex < 45) {
            Slot slot = this.slots.get(slotIndex);
            if (!slot.hasItem()) return;
            ItemStack stack = slot.getItem();
            if (stack.is(ToolBelts.TOOL_BELT) && !this.slots.get(this.vanillaIdeas$beltSlotIndex).hasItem()) {
                ItemStack copy = stack.copy();
                if (this.moveItemStackTo(stack, this.vanillaIdeas$beltSlotIndex, this.vanillaIdeas$beltSlotIndex + 1, false)) {
                    if (stack.isEmpty()) slot.setByPlayer(ItemStack.EMPTY, copy);
                    else slot.setChanged();
                    cir.setReturnValue(copy);
                }
                return;
            }
            if (!ToolBelts.getEquippedBelt(player).isEmpty()) {
                int target = ToolBelts.preferredSlotFor(player, stack);
                if (target >= 0) {
                    int menuTarget = firstUtility + target;
                    if (!this.slots.get(menuTarget).hasItem()) {
                        ItemStack copy = stack.copy();
                        if (this.moveItemStackTo(stack, menuTarget, menuTarget + 1, false)) {
                            if (stack.isEmpty()) slot.setByPlayer(ItemStack.EMPTY, copy);
                            else slot.setChanged();
                            cir.setReturnValue(copy);
                        }
                    }
                }
            }
        }
    }
}

package io.github.vanillaideas.mixin.client;

import net.minecraft.client.gui.screens.recipebook.GhostSlots;
import it.unimi.dsi.fastutil.objects.Reference2ObjectMap;
import org.spongepowered.asm.mixin.gen.Accessor;
import net.minecraft.util.context.ContextMap;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.crafting.display.SlotDisplay;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(GhostSlots.class)
public interface GhostSlotsAccessor {
    @Accessor("ingredients")
    Reference2ObjectMap<Slot, ?> vanillaIdeas$ingredients();

    @Invoker("setResult")
    void vanillaIdeas$setResult(Slot slot, ContextMap context, SlotDisplay contents);

    @Invoker("setInput")
    void vanillaIdeas$setInput(Slot slot, ContextMap context, SlotDisplay contents);
}

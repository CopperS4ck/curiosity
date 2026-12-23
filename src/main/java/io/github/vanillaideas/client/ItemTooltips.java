package io.github.vanillaideas.client;

import io.github.vanillaideas.config.IdeasConfig;
import io.github.vanillaideas.quiver.Quivers;
import net.minecraft.client.Minecraft;

import io.github.vanillaideas.arrow.ModArrows;
import io.github.vanillaideas.bracer.Bracers;
import io.github.vanillaideas.endersent.EndersentContent;
import io.github.vanillaideas.VanillaIdeas;
import io.github.vanillaideas.raider.RaiderContent;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.alchemy.PotionContents;

final class ItemTooltips {
    private static final boolean ENCHANTMENT_DESCRIPTIONS = FabricLoader.getInstance().isModLoaded("enchdesc");
    private static final Map<Item, List<String>> KEYS = Map.of(
        ModArrows.GALE, List.of("tooltip.vanilla_ideas.gale_arrow.1", "tooltip.vanilla_ideas.gale_arrow.2"),
        ModArrows.EXPLOSIVE, List.of("tooltip.vanilla_ideas.explosive_arrow.1", "tooltip.vanilla_ideas.explosive_arrow.2", "tooltip.vanilla_ideas.explosive_arrow.3"),
        ModArrows.TORCH, List.of("tooltip.vanilla_ideas.torch_arrow.1", "tooltip.vanilla_ideas.torch_arrow.2"),
        ModArrows.PRISMARINE, List.of("tooltip.vanilla_ideas.prismarine_arrow.1"),
        ModArrows.POUCH, List.of("tooltip.vanilla_ideas.pouch_arrow.1", "tooltip.vanilla_ideas.pouch_arrow.2"),
        ModArrows.SLIME, List.of("tooltip.vanilla_ideas.slime_arrow.1"),
        Bracers.GOLDEN_BRACER, List.of("tooltip.vanilla_ideas.golden_bracer.1", "tooltip.vanilla_ideas.golden_bracer.2"),
        io.github.vanillaideas.mimic.StoneMimics.HIDE, List.of(
            "tooltip.vanilla_ideas.mimic_hide.1",
            "tooltip.vanilla_ideas.mimic_hide.2"
        ),
        Quivers.QUIVER, List.of("tooltip.vanilla_ideas.quiver.cycle"),
        EndersentContent.ENDERSENT_EYE, List.of(
            "tooltip.vanilla_ideas.endersent_eye.1",
            "tooltip.vanilla_ideas.endersent_eye.2",
            "tooltip.vanilla_ideas.endersent_eye.3",
            "tooltip.vanilla_ideas.endersent_eye.4",
            "tooltip.vanilla_ideas.endersent_eye.search"
        )
    );

    private ItemTooltips() {}

    static void register() {
        ItemTooltipCallback.EVENT.register(ItemTooltips::append);
    }

    private static void addEnchantmentDescriptions(List<Component> lines, ItemEnchantments enchantments,
                                                   ItemEnchantments alreadyShown) {
        for (var holder : enchantments.keySet()) {
            var key = holder.unwrapKey().orElse(null);
            if (key == null || !key.identifier().getNamespace().equals(VanillaIdeas.ID)
                || alreadyShown.getLevel(holder) > 0) {
                continue;
            }
            lines.add(Component.translatable("enchantment.vanilla_ideas." + key.identifier().getPath() + ".desc")
                .withStyle(ChatFormatting.GRAY));
        }
    }

    private static void append(ItemStack stack, Item.TooltipContext context, TooltipFlag flag, List<Component> lines) {
        if (!IdeasConfig.client().itemTooltips) return;
        if (!ENCHANTMENT_DESCRIPTIONS) {
            var active = stack.getEnchantments();
            addEnchantmentDescriptions(lines, active, ItemEnchantments.EMPTY);
            addEnchantmentDescriptions(lines, stack.getOrDefault(DataComponents.STORED_ENCHANTMENTS, ItemEnchantments.EMPTY), active);
        }
        PotionContents potion = stack.get(DataComponents.POTION_CONTENTS);
        if (potion != null && potion.is(RaiderContent.RAGE)) {
            lines.add(Component.translatable("tooltip.vanilla_ideas.rage.incoming_damage").withStyle(ChatFormatting.RED));
        }
        List<String> keys = KEYS.get(stack.getItem());
        if (keys == null) {
            return;
        }
        int insertAt = Math.min(1, lines.size());
        for (int i = 0; i < keys.size(); i++) {
            String key = keys.get(i);
            var binding = switch (key) {
                case "tooltip.vanilla_ideas.quiver.cycle" -> QuiverHud.cycleKey();
                case "tooltip.vanilla_ideas.endersent_eye.2" -> Minecraft.getInstance().options.keyUse;
                case "tooltip.vanilla_ideas.endersent_eye.3" -> Minecraft.getInstance().options.keyAttack;
                case "tooltip.vanilla_ideas.endersent_eye.search" -> Minecraft.getInstance().options.keyShift;
                default -> null;
            };
            var text = binding == null ? Component.translatable(key)
                : Component.translatable(key, binding.getTranslatedKeyMessage());
            lines.add(insertAt + i, text.withStyle(style -> style.withColor(ChatFormatting.GRAY).withItalic(false)));
        }
    }
}

package io.github.vanillaideas.mixin.client;

import io.github.vanillaideas.VanillaIdeas;
import io.github.vanillaideas.raider.RaiderMerchantMenu;
import net.minecraft.client.gui.screens.inventory.MerchantScreen;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

import java.util.Map;

@Mixin(MerchantScreen.class)
abstract class RaiderMerchantScreenMixin {
    @Unique private static final Identifier vanillaIdeas$BACKGROUND = VanillaIdeas.id("textures/gui/container/raider_trade.png");
    @Unique private static final Map<Identifier, Identifier> vanillaIdeas$SPRITES = Map.ofEntries(
        vanillaIdeas$sprite("out_of_stock"), vanillaIdeas$sprite("scroller"), vanillaIdeas$sprite("scroller_disabled"),
        vanillaIdeas$sprite("trade_arrow"), vanillaIdeas$sprite("trade_arrow_out_of_stock"),
        vanillaIdeas$sprite("discount_strikethrough"), vanillaIdeas$sprite("experience_bar_background"),
        vanillaIdeas$sprite("experience_bar_current"), vanillaIdeas$sprite("experience_bar_result"));

    @Unique
    private static Map.Entry<Identifier, Identifier> vanillaIdeas$sprite(String name) {
        return Map.entry(Identifier.withDefaultNamespace("container/villager/" + name),
            VanillaIdeas.id("container/raider_trade/" + name));
    }

    @ModifyArg(method = "extractBackground", index = 1, at = @At(value = "INVOKE", target =
        "Lnet/minecraft/client/gui/GuiGraphicsExtractor;blit(Lnet/minecraft/client/gui/GuiPipeline;Lnet/minecraft/resources/Identifier;IIFFIIII)V"))
    private Identifier vanillaIdeas$background(Identifier original) {
        return ((MerchantScreen) (Object) this).getMenu() instanceof RaiderMerchantMenu ? vanillaIdeas$BACKGROUND : original;
    }

    @ModifyArg(method = {"extractBackground", "extractProgressBar"},
        index = 1, at = @At(value = "INVOKE", target =
        "Lnet/minecraft/client/gui/GuiGraphicsExtractor;blitSprite(Lnet/minecraft/client/gui/GuiPipeline;Lnet/minecraft/resources/Identifier;IIII)V"))
    private Identifier vanillaIdeas$tradeSprite(Identifier original) {
        return ((MerchantScreen) (Object) this).getMenu() instanceof RaiderMerchantMenu
            ? vanillaIdeas$SPRITES.getOrDefault(original, original) : original;
    }

    @ModifyArg(method = "extractProgressBar", index = 1, at = @At(value = "INVOKE", target =
        "Lnet/minecraft/client/gui/GuiGraphicsExtractor;blitSprite(Lnet/minecraft/client/gui/GuiPipeline;Lnet/minecraft/resources/Identifier;IIIIIIII)V"))
    private Identifier vanillaIdeas$progressSprite(Identifier original) {
        return vanillaIdeas$tradeSprite(original);
    }
}

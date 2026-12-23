package io.github.vanillaideas.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import io.github.vanillaideas.config.IdeasConfig;
import io.github.vanillaideas.config.IdeasConfig.Feature;
import java.util.stream.Stream;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.Consumable;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Consumable.class)
abstract class GoldenArmorFoodMixin {
    @Unique
    private static Item vanillaIdeas$goldenFood(LivingEntity eater, ItemStack food) {
        if (!(eater instanceof Player player) || !food.is(Items.APPLE) && !food.is(Items.CARROT)
            || !IdeasConfig.forPlayer(player, Feature.GOLDEN_ARMOR_FOOD)
            || !player.getItemBySlot(EquipmentSlot.HEAD).is(Items.GOLDEN_HELMET)
            || !player.getItemBySlot(EquipmentSlot.CHEST).is(Items.GOLDEN_CHESTPLATE)
            || !player.getItemBySlot(EquipmentSlot.LEGS).is(Items.GOLDEN_LEGGINGS)
            || !player.getItemBySlot(EquipmentSlot.FEET).is(Items.GOLDEN_BOOTS)) return null;
        return food.is(Items.APPLE) ? Items.GOLDEN_APPLE : Items.GOLDEN_CARROT;
    }

    @Inject(method = "canConsume", at = @At("HEAD"), cancellable = true)
    private void vanillaIdeas$allowGoldenAppleAtFullHunger(LivingEntity eater, ItemStack stack,
                                                           CallbackInfoReturnable<Boolean> callback) {
        if (stack.is(Items.APPLE) && vanillaIdeas$goldenFood(eater, stack) != null) callback.setReturnValue(true);
    }

    @WrapOperation(method = "onConsume", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/item/ItemStack;getAllOfType(Ljava/lang/Class;)Ljava/util/stream/Stream;"))
    private Stream<?> vanillaIdeas$replaceNutrition(ItemStack stack, Class<?> type, Operation<Stream<?>> original,
                                                    @Local(argsOnly = true) LivingEntity eater) {
        Stream<?> listeners = original.call(stack, type);
        Item golden = vanillaIdeas$goldenFood(eater, stack);
        if (golden == null) return listeners;
        FoodProperties properties = golden.components().get(DataComponents.FOOD);
        return listeners.map(listener -> listener instanceof FoodProperties ? properties : listener);
    }

    @Inject(method = "onConsume", at = @At("HEAD"))
    private void vanillaIdeas$applyGoldenEffects(Level level, LivingEntity eater, ItemStack stack,
                                                  CallbackInfoReturnable<ItemStack> callback) {
        if (level.isClientSide() || !stack.is(Items.APPLE)) return;
        Item golden = vanillaIdeas$goldenFood(eater, stack);
        if (golden != null) {
            var consumable = golden.components().get(DataComponents.CONSUMABLE);
            for (var effect : consumable.onConsumeEffects()) effect.apply(level, stack, eater);
        }
    }
}

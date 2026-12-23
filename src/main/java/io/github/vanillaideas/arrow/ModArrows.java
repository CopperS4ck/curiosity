package io.github.vanillaideas.arrow;

import io.github.vanillaideas.VanillaIdeas;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.core.dispenser.DispenseBehaviorIds;
import net.minecraft.world.level.block.DispenserBlock;

public final class ModArrows {
    public static final EntityType<SpecialArrow> GALE_TYPE = entityType("gale_arrow");
    public static final EntityType<SpecialArrow> EXPLOSIVE_TYPE = entityType("explosive_arrow");
    public static final EntityType<SpecialArrow> TORCH_TYPE = entityType("torch_arrow");
    public static final EntityType<SpecialArrow> PRISMARINE_TYPE = entityType("prismarine_arrow");
    public static final EntityType<SpecialArrow> POUCH_TYPE = entityType("pouch_arrow");
    public static final EntityType<SpecialArrow> SLIME_TYPE = entityType("slime_arrow");
    public static final Item GALE = item("gale_arrow", GALE_TYPE);
    public static final Item EXPLOSIVE = item("explosive_arrow", EXPLOSIVE_TYPE);
    public static final Item TORCH = item("torch_arrow", TORCH_TYPE);

    public static final Item PRISMARINE = item("prismarine_arrow", PRISMARINE_TYPE);
    public static final Item POUCH = item("pouch_arrow", POUCH_TYPE);
    public static final Item SLIME = item("slime_arrow", SLIME_TYPE);

    private ModArrows() {}

    private static EntityType<SpecialArrow> entityType(String path) {
        var key = ResourceKey.create(Registries.ENTITY_TYPE, VanillaIdeas.id(path));
        return Registry.register(BuiltInRegistries.ENTITY_TYPE, key,
            EntityType.Builder.<SpecialArrow>of(SpecialArrow::new, MobCategory.MISC)
                .sized(0.5F, 0.5F).clientTrackingRange(4).updateInterval(20).build(key));
    }

    private static Item item(String path, EntityType<SpecialArrow> type) {
        return VanillaIdeas.registerItem(path, properties -> {
            var dispensed = properties.dispensed(DispenseBehaviorIds.DEFAULT_PROJECTILE);
            return type == POUCH_TYPE ? new PouchArrowItem(dispensed) : new FletchedArrowItem(dispensed, type);
        });
    }

    public static void register() {
        // Projectile dispense behavior is attached via DataComponents.DISPENSE_BEHAVIOR on each arrow item.
    }
}

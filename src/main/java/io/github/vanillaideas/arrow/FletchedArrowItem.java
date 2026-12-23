package io.github.vanillaideas.arrow;

import io.github.vanillaideas.config.IdeasConfig;
import io.github.vanillaideas.config.IdeasConfig.Feature;

import net.minecraft.core.Direction;
import net.minecraft.core.Position;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.item.ArrowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

class FletchedArrowItem extends ArrowItem {
    private final EntityType<SpecialArrow> type;

    FletchedArrowItem(Properties properties, EntityType<SpecialArrow> type) {
        super(properties);
        this.type = type;
    }

    @Override
    public AbstractArrow createArrow(Level level, ItemStack ammo, LivingEntity owner, @Nullable ItemStack weapon) {
        ItemStack shot = ammo.copyWithCount(1);
        if (type == ModArrows.POUCH_TYPE && shot.has(DataComponents.INTANGIBLE_PROJECTILE)) {
            PouchArrowItem.clear(shot);
        }
        return IdeasConfig.enabled(Feature.SPECIAL_ARROWS) ? new SpecialArrow(type, level, owner, shot, weapon)
            : super.createArrow(level, shot, owner, weapon);
    }

    @Override
    public Projectile asProjectile(Level level, Position pos, ItemStack ammo, Direction direction) {
        if (!IdeasConfig.enabled(Feature.SPECIAL_ARROWS)) return super.asProjectile(level, pos, ammo, direction);
        var arrow = new SpecialArrow(type, level, pos, ammo.copyWithCount(1));
        arrow.pickup = type == ModArrows.EXPLOSIVE_TYPE ? AbstractArrow.Pickup.DISALLOWED : AbstractArrow.Pickup.ALLOWED;
        return arrow;
    }
}

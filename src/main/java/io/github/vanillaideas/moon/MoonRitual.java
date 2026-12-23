package io.github.vanillaideas.moon;

import io.github.vanillaideas.VanillaIdeas;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

@SuppressWarnings("UnstableApiUsage")
public final class MoonRitual {
    private static final String MESSAGE = "ritual.vanilla_ideas.";
    private static final AttachmentType<BlockPos> REJECTED = AttachmentRegistry.createPersistent(
        VanillaIdeas.id("rejected_lunar_offering"), BlockPos.CODEC);

    private MoonRitual() {}

    enum Result { SUCCESS, NIGHT, COOLDOWN }

    public static boolean handle(ServerLevel level, BlockPos fire, ItemEntity offering) {
        if (!io.github.vanillaideas.config.IdeasConfig.enabled(io.github.vanillaideas.config.IdeasConfig.Feature.MOON_RITUALS)
            || level.dimension() != Level.OVERWORLD || !offering.isAlive()) return false;
        var stack = offering.getItem();
        BloodMoon.Moon moon;
        Block torch;
        if (stack.is(ScarletLights.dust)) {
            moon = BloodMoon.Moon.BLOOD_MOON;
            torch = ScarletLights.standingTorch;
        } else if (stack.is(Items.LAPIS_LAZULI)) {
            moon = BloodMoon.Moon.AZURE_MOON;
            torch = Blocks.SOUL_TORCH;
        } else {
            return false;
        }
        if (!BloodMoon.enabled(moon) || !level.getBlockState(fire).is(Blocks.SOUL_FIRE) || !matches(level, fire, torch)) return false;

        offering.clearFire();
        // A rejected stack can be picked up and thrown again. A stack resting in the
        // fire should neither announce every tick nor start a ritual when the wait ends.
        if (fire.equals(offering.getAttached(REJECTED))) return true;
        Result result = BloodMoon.reserve(level, moon);
        if (result != Result.SUCCESS) {
            offering.setAttached(REJECTED, fire.immutable());
            var message = Component.translatable(MESSAGE + (result == Result.NIGHT ? "night" : "cooldown"));
            if (offering.getOwner() instanceof ServerPlayer player && player.level() == level) {
                player.sendOverlayMessage(message);
            } else {
                for (ServerPlayer player : level.players()) {
                    if (player.distanceToSqr(offering) <= 16 * 16) player.sendOverlayMessage(message);
                }
            }
            return true;
        }

        level.removeBlock(fire, false);
        if (stack.getCount() == 1) offering.discard();
        else offering.setItem(stack.copyWithCount(stack.getCount() - 1));

        var bolt = new RitualLightning(level);
        bolt.snapTo(fire.getX() + 0.5, fire.getY(), fire.getZ() + 0.5);
        level.addFreshEntity(bolt);
        var message = Component.translatable(MESSAGE + moon.key).withColor(moon.messageColor);
        for (ServerPlayer player : level.players()) player.sendOverlayMessage(message);
        return true;
    }

    private static boolean matches(ServerLevel level, BlockPos fire, Block torch) {
        return level.getBlockState(fire.north(2)).is(torch)
            && level.getBlockState(fire.south(2)).is(torch)
            && level.getBlockState(fire.west(2)).is(torch)
            && level.getBlockState(fire.east(2)).is(torch);
    }

    public static final class RitualLightning extends LightningBolt {
        private RitualLightning(Level level) {
            super(EntityTypes.LIGHTNING_BOLT, level);
            setVisualOnly(true);
        }
    }
}

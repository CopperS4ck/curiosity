package io.github.vanillaideas.raider;

import io.github.vanillaideas.VanillaIdeas;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.sounds.SoundEvent;

public final class AmuletSounds {
    public static final SoundEvent SOUL_PICKUP = sound("soul_pickup");

    private AmuletSounds() {}

    static void register() {}

    private static SoundEvent sound(String name) {
        var id = VanillaIdeas.id(name);
        return Registry.register(BuiltInRegistries.SOUND_EVENT, id, SoundEvent.createVariableRangeEvent(id));
    }
}

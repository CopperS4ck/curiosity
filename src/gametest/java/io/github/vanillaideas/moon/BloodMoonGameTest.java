package io.github.vanillaideas.moon;

import java.util.Random;
import java.util.concurrent.atomic.AtomicInteger;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;

public final class BloodMoonGameTest {
    @GameTest
    public void rollsOncePerNightAndEndsAtDawn(GameTestHelper test) {
        var rolls = new AtomicInteger();
        var initial = new BloodMoon.State(Long.MIN_VALUE, Long.MIN_VALUE, 0);
        var dusk = initial.advance(12999, 1, 0.03, () -> {
            rolls.incrementAndGet();
            return 0;
        });
        test.assertTrue(dusk.eventId() == 0 && rolls.get() == 0, "Daytime does not test the chance");

        var night = dusk.advance(13000, 2, 0.03, () -> {
            rolls.incrementAndGet();
            return 0.029;
        });
        test.assertTrue(night.eventId() == 2 && rolls.get() == 1, "The saved event starts on a winning roll");
        var loaded = new BloodMoon.State(night.lastNight(), night.activeNight(), night.eventId());
        var sameNight = loaded.advance(22999, 3, 0.03, () -> {
            throw new AssertionError("Loaded night must not reroll");
        });
        test.assertValueEqual(sameNight.eventId(), 2L, "One event runs until dawn");
        var dawn = sameNight.advance(23000, 4, 0.03, () -> 0);
        var rewound = dawn.advance(19000, 5, 0.03, () -> {
            throw new AssertionError("Rewound night must not reroll");
        });
        test.assertTrue(dawn.eventId() == 0 && rewound.eventId() == 0, "Dawn ends the event and rewinding cannot replay it");
        var nextNight = rewound.advance(37000, 6, 0.03, () -> 0.03);
        test.assertTrue(nextNight.eventId() == 0 && nextNight.lastNight() == 1, "The chance uses a strict 3% threshold");
        test.succeed();
    }

    @GameTest
    public void distributionMatchesConfiguredChance(GameTestHelper test) {
        var random = new Random(263);
        var state = new BloodMoon.State(Long.MIN_VALUE, Long.MIN_VALUE, 0);
        int events = 0;
        for (int night = 0; night < 10000; night++) {
            state = state.advance(night * 24000L + 13000, night + 1, 0.03, random::nextDouble);
            if (state.eventId() != 0) {
                events++;
            }
        }
        test.assertTrue(events >= 255 && events <= 345, "The seeded simulation yields about 3% Blood Moon nights");
        test.succeed();
    }
}

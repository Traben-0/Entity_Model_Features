package traben.entity_model_features.utils;

import org.junit.jupiter.api.Test;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class LivingLodTest {
    private final LivingLod lod = new LivingLod();
    private final UUID sheep = UUID.randomUUID();

    @Test
    void interleavedShadowAndMainLayersShareEveryDecision() {
        UUID wolf = UUID.randomUUID();
        for (int frame = 0; frame < 60; frame++) {
            boolean sheepSkip = frame % 3 != 0;
            boolean wolfSkip = frame % 2 != 0;
            assertEquals(sheepSkip, lod.skip(sheep, frame, 4, () -> 2));
            assertEquals(wolfSkip, lod.skip(wolf, frame, 2, () -> 1));
            for (int pass = 0; pass < 3; pass++) {
                assertEquals(wolfSkip, lod.skip(wolf, frame, 2, () -> fail("extra wolf tick")));
                assertEquals(sheepSkip, lod.skip(sheep, frame, 4, () -> fail("extra sheep tick")));
            }
        }
    }

    @Test
    void missingIdentityDoesNotShareATimer() {
        assertFalse(lod.skip(null, 1, 0, () -> fail("no key")));
        assertFalse(lod.skip(null, 2, 0, () -> fail("no key")));
    }

    @Test
    void bodyUndercoatAndWoolAdvanceOneCountdownPerFrame() {
        var calls = new AtomicInteger();
        var expected = new boolean[]{false, true, true, false, true};
        for (int frame = 0; frame < expected.length; frame++) {
            for (int layer = 0; layer < 3; layer++) {
                assertEquals(expected[frame], lod.skip(sheep, frame, 4, () -> {
                    calls.incrementAndGet();
                    return 2;
                }));
            }
        }
        assertEquals(2, calls.get());
    }

    @Test
    void interleavedSheepKeepIndependentDecisions() {
        var other = UUID.randomUUID();
        assertFalse(lod.skip(sheep, 0, 0, () -> 2));
        assertTrue(lod.skip(sheep, 1, 0, () -> 2));
        assertFalse(lod.skip(other, 1, 0, () -> 2));
        assertTrue(lod.skip(sheep, 1, 0, () -> fail("already evaluated")));
        assertFalse(lod.skip(other, 2, 0, () -> 0));
        assertFalse(lod.skip(sheep, 3, 0, () -> 2)); // culled for one frame
    }

    @Test
    void refreshesAfterLayerChangesGapsAndFrameCounterWrap() {
        assertFalse(lod.skip(sheep, 1, 4, () -> 3));
        assertTrue(lod.skip(sheep, 2, 4, () -> 3));
        assertFalse(lod.skip(sheep, 3, 6, () -> 3)); // sheared
        assertTrue(lod.skip(sheep, 4, 6, () -> 3));
        assertFalse(lod.skip(sheep, 5, 4, () -> 3)); // regrown
        assertFalse(lod.skip(sheep, 20, 4, () -> 3));
        assertTrue(lod.skip(sheep, 21, 4, () -> 3));
        assertFalse(lod.skip(sheep, 0, 4, () -> 3));
    }
}

package traben.entity_model_features.utils;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

// Claude Opus generated the tests, because ew

class EMFLODHandlerScheduleTest {

    private static boolean updates(int frame, int factor, int seed) {
        return EMFLODHandler.scheduledUpdateFrame(frame, factor, seed) == frame;
    }

    @Test
    void factorZeroAlwaysUpdates() {
        for (int frame = 0; frame < 50; frame++) {
            assertTrue(updates(frame, 0, 12345));
            assertTrue(updates(frame, -3, 12345));
        }
    }

    @Test
    void updatesOnceEveryFactorPlusOneFrames() {
        for (int factor = 1; factor < 8; factor++) {
            for (int seed : new int[]{0, 1, -1, 7, Integer.MIN_VALUE, Integer.MAX_VALUE}) {
                int last = -1;
                int count = 0;
                for (int frame = 0; frame < 200; frame++) {
                    if (updates(frame, factor, seed)) {
                        if (last >= 0) assertEquals(factor + 1, frame - last, "factor " + factor + " seed " + seed);
                        last = frame;
                        count++;
                    }
                }
                assertTrue(count >= 200 / (factor + 1));
            }
        }
    }

    @Test
    void lastUpdateIsMostRecentScheduledFrameAtOrBeforeNow() {
        int factor = 3;
        int seed = 42;
        int lastUpdate = -1;
        for (int frame = 0; frame < 100; frame++) {
            if (updates(frame, factor, seed)) lastUpdate = frame;
            int scheduled = EMFLODHandler.scheduledUpdateFrame(frame, factor, seed);
            assertTrue(scheduled <= frame && frame - scheduled <= factor);
            if (lastUpdate >= 0) assertEquals(lastUpdate, scheduled);
        }
    }

    @Test
    void decisionIsTheSameForEveryQueryInAFrame() {
        // Layers, repeated submits and shadow/main passes all ask with the same inputs, so they agree.
        for (int frame = 0; frame < 60; frame++) {
            int first = EMFLODHandler.scheduledUpdateFrame(frame, 2, 99);
            for (int pass = 0; pass < 4; pass++) {
                assertEquals(first, EMFLODHandler.scheduledUpdateFrame(frame, 2, 99));
            }
        }
    }

    @Test
    void differentEntitiesAreSpreadAcrossFrames() {
        int factor = 4;
        int[] perFrame = new int[factor + 1];
        for (int seed = 0; seed < 500; seed++) {
            for (int frame = 0; frame <= factor; frame++) {
                if (updates(frame, factor, seed)) perFrame[frame]++;
            }
        }
        for (int count : perFrame) assertEquals(100, count);
    }
}

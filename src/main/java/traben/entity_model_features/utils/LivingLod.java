package traben.entity_model_features.utils;

import it.unimi.dsi.fastutil.objects.Object2ObjectOpenHashMap;

import java.util.UUID;
import java.util.function.IntSupplier;

/** One LOD decision per living entity per frame across eligible render passes. Each model still owns its cached pose. */
final class LivingLod {
    private static final class Timer {
        int layers;
        int remaining;
    }

    private float frame = Float.NaN;
    private Object2ObjectOpenHashMap<UUID, Timer> current = new Object2ObjectOpenHashMap<>();
    private Object2ObjectOpenHashMap<UUID, Timer> previous = new Object2ObjectOpenHashMap<>();

    boolean skip(UUID id, float now, int layers, IntSupplier factor) {
        if (id == null) return false;
        if (now != frame) {
            // Reuse the tables and timers, retaining only the last two frames.
            var spare = previous;
            previous = current;
            current = spare;
            current.clear();
            if (now != frame + 1) previous.clear();
            frame = now;
        }

        Timer timer = current.get(id);
        if (timer != null) return timer.remaining > 0;

        timer = previous.get(id);
        if (timer == null) {
            timer = new Timer();
        } else if (timer.layers != layers) {
            // Prime the new model after shearing, regrowing wool or changing layers.
            timer.remaining = 0;
        } else {
            timer.remaining = timer.remaining > 0 ? timer.remaining - 1 : factor.getAsInt();
        }
        timer.layers = layers;
        current.put(id, timer);
        return timer.remaining > 0;
    }
}

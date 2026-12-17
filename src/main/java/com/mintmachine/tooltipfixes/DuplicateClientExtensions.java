package com.mintmachine.tooltipfixes;

import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Lets the game start when a mod registers a block's, item's, mob effect's or fluid type's client extensions (the
 * object NeoForge asks how to draw it) twice with the same class. NeoForge's
 * {@code ClientExtensionsManager.register} stops the game on any second registration
 * ("Duplicate client extensions registration for ...").
 * <p>
 * Seen with Create Aeronautics: Gadgets &amp; Gizmos 2.2.3 (the bundle with Create Thrusters) in the Create: Mint &amp;
 * Machine pack: Create's belt got its {@code BeltBlock.RenderProperties} registered twice, both times by Create's own
 * Registrate, so the two are interchangeable. When the earlier and the new object are of exactly the same class, the
 * earlier one is kept and a warning is logged. Any other duplicate (different classes, so it's not clear which is
 * right) still stops the game as before.
 */
public final class DuplicateClientExtensions {
    private static final AtomicBoolean ANNOUNCED = new AtomicBoolean();

    private DuplicateClientExtensions() {}

    /** Loaded on first use only, so the logic below runs without a logging library (unit tests). */
    private static final class Log {
        static final Logger LOGGER = LoggerFactory.getLogger("Tooltip Thread Fixes");
    }

    /**
     * Called by the mixin right after {@code ClientExtensionsManager.register} put {@code added} into {@code map} for
     * {@code target}. Logs to the game log.
     */
    public static <K, V> V afterPut(Map<K, V> map, K target, V previous, V added) {
        if (ANNOUNCED.compareAndSet(false, true)) {
            Log.LOGGER.info("Watching client extension registrations for same-class duplicates");
        }
        return afterPut(map, target, previous, added, Log.LOGGER::warn);
    }

    /**
     * @param previous what the put replaced (null when this is the first registration)
     * @param warn     where a skipped duplicate is reported
     * @return what {@code register} should see: null when there is nothing to report (first registration, or a
     *         same-class duplicate, after putting the earlier object back), otherwise {@code previous}, so NeoForge
     *         stops the game as before
     */
    public static <K, V> V afterPut(Map<K, V> map, K target, V previous, V added, Consumer<String> warn) {
        if (previous == null) {
            return null;
        }
        if (previous == added) {
            warn.accept(target + " got the same client extensions object registered twice; ignored the second one");
            return null;
        }
        if (added != null && previous.getClass() == added.getClass()) {
            map.put(target, previous);
            warn.accept(target + " got a second client extensions object of the same class ("
                    + previous.getClass().getName() + "); kept the first one. A mod registers it twice; this only stops"
                    + " the crash.");
            return null;
        }
        return previous;
    }
}

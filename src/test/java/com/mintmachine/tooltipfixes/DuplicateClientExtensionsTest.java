package com.mintmachine.tooltipfixes;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

class DuplicateClientExtensionsTest {
    /** Stands in for a block's client extensions class, such as Create's BeltBlock.RenderProperties. */
    static class RenderProperties {}

    /** Another mod's client extensions class. */
    static class OtherRenderProperties {}

    private final List<String> warnings = new ArrayList<>();

    /** Does what ClientExtensionsManager.register does for one target, with the mixin's wrap around the put. */
    private <K, V> V register(Map<K, V> map, K target, V extensions) {
        return DuplicateClientExtensions.afterPut(map, target, map.put(target, extensions), extensions, warnings::add);
    }

    @Test
    void firstRegistrationReportsNothing() {
        Map<String, Object> map = new HashMap<>();
        RenderProperties first = new RenderProperties();
        assertNull(register(map, "create:belt", first));
        assertSame(first, map.get("create:belt"));
        assertTrue(warnings.isEmpty());
    }

    @Test
    void sameClassDuplicateKeepsTheFirstAndReportsNothing() {
        Map<String, Object> map = new HashMap<>();
        RenderProperties first = new RenderProperties();
        register(map, "create:belt", first);
        assertNull(register(map, "create:belt", new RenderProperties()));
        assertSame(first, map.get("create:belt"));
        assertEquals(1, warnings.size());
        assertTrue(warnings.get(0).startsWith("create:belt got a second client extensions object of the same class ("
                + RenderProperties.class.getName() + ")"), warnings.get(0));
    }

    @Test
    void sameObjectTwiceReportsNothing() {
        Map<String, Object> map = new HashMap<>();
        RenderProperties first = new RenderProperties();
        register(map, "create:belt", first);
        assertNull(register(map, "create:belt", first));
        assertSame(first, map.get("create:belt"));
    }

    @Test
    void differentClassIsStillReported() {
        Map<String, Object> map = new HashMap<>();
        RenderProperties first = new RenderProperties();
        register(map, "create:belt", first);
        // NeoForge throws when register sees a non-null result, as it does without the fix
        assertSame(first, register(map, "create:belt", new OtherRenderProperties()));
        assertTrue(warnings.isEmpty());
    }

    @Test
    void otherTargetsAreUntouched() {
        Map<String, Object> map = new HashMap<>();
        RenderProperties belt = new RenderProperties();
        RenderProperties funnel = new RenderProperties();
        register(map, "create:belt", belt);
        assertNull(register(map, "create:andesite_funnel", funnel));
        assertSame(belt, map.get("create:belt"));
        assertSame(funnel, map.get("create:andesite_funnel"));
        assertTrue(warnings.isEmpty());
    }
}

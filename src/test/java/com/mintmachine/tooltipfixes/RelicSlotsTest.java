package com.mintmachine.tooltipfixes;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

class RelicSlotsTest {
    /** Stands in for an ItemStack. */
    public static class Stack {}

    /** Stands in for a LivingEntity. */
    public static class Wearer {}

    /** Stands in for Relics' RelicSlotModifier. */
    public static class Slots {
        private final Map<String, Integer> modifiers = new LinkedHashMap<>();

        Slots(String... names) {
            for (String name : names) {
                modifiers.put(name, 1);
            }
        }

        public Map<String, Integer> getModifiers() {
            return modifiers;
        }
    }

    /** Relics 0.10: asked with the stack alone. */
    public static class OldRelic {
        public Slots getSlotModifiers(Stack stack) {
            return new Slots("ring");
        }
    }

    /** Relics 0.12: asked with the wearer and the stack; this one answers without a wearer. */
    public static class NewRelic {
        public Slots getSlotModifiers(Wearer wearer, Stack stack) {
            return new Slots("charm", "belt");
        }
    }

    /** Relics 0.12's belts: they read the wearer's data, so they fail without one. */
    public static class NeedsWearer {
        public Slots getSlotModifiers(Wearer wearer, Stack stack) {
            return new Slots("talisman" + wearer.hashCode());
        }
    }

    public static class AddsNothing {
        public Slots getSlotModifiers(Wearer wearer, Stack stack) {
            return null;
        }
    }

    /** A relic from a version whose method this doesn't know. */
    public static class Unknown {
        public Slots slotModifiers() {
            return new Slots("necklace");
        }
    }

    private static RelicSlots.Found names(Object... relics) {
        return RelicSlots.names(List.of(relics), relic -> new Stack());
    }

    @Test
    void readsTheOldMethod() {
        RelicSlots.Found found = names(new OldRelic());
        assertEquals(List.of("ring"), found.names());
        assertEquals(1, found.withMethod());
    }

    @Test
    void readsTheNewMethodWithoutAWearer() {
        RelicSlots.Found found = names(new NewRelic());
        assertEquals(List.of("charm", "belt"), found.names());
        assertEquals(1, found.withMethod());
    }

    @Test
    void aRelicThatFailsDoesNotStopTheOthers() {
        RelicSlots.Found found = names(new OldRelic(), new NeedsWearer(), new AddsNothing(), new NewRelic());
        assertEquals(List.of("ring", "charm", "belt"), found.names());
        assertEquals(4, found.relics());
        assertEquals(4, found.withMethod());
    }

    @Test
    void countsRelicsWhoseMethodIsNotKnown() {
        RelicSlots.Found found = names(new Unknown(), new Unknown());
        assertEquals(List.of(), found.names());
        assertEquals(2, found.relics());
        assertEquals(0, found.withMethod());
    }

    @Test
    void noRelicsIsNotAProblem() {
        RelicSlots.Found found = names();
        assertEquals(List.of(), found.names());
        assertEquals(0, found.relics());
    }
}

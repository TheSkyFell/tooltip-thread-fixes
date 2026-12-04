package com.mintmachine.tooltipfixes;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

/**
 * The Curios slot names Relics' items add slots to ("+1 charm slot"), read from each relic by reflection. Relics has
 * moved the method: 0.10 has {@code getSlotModifiers(ItemStack)}, 0.12 has
 * {@code getSlotModifiers(LivingEntity, ItemStack)} (asked here with no entity). Either is used, whichever a relic has.
 */
final class RelicSlots {
    private RelicSlots() {}

    /**
     * @param names the slot names found
     * @param relics how many relics were asked
     * @param withMethod how many of them have a getSlotModifiers method this knows how to call
     */
    record Found(List<String> names, int relics, int withMethod) {}

    /**
     * @param relics the relic items
     * @param stackOf a stack of one of them, as its getSlotModifiers takes it
     */
    static Found names(Iterable<?> relics, Function<Object, Object> stackOf) {
        List<String> names = new ArrayList<>();
        int count = 0;
        int withMethod = 0;
        for (Object relic : relics) {
            count++;
            try {
                Object stack = stackOf.apply(relic);
                Method method = slotModifiers(relic.getClass(), stack);
                if (method == null) {
                    continue;
                }
                withMethod++;
                Object slots = method.getParameterCount() == 1
                        ? method.invoke(relic, stack)
                        : method.invoke(relic, null, stack);
                if (slots == null) {
                    continue;
                }
                Object modifiers = slots.getClass().getMethod("getModifiers").invoke(slots);
                for (Object key : keys(modifiers)) {
                    names.add(String.valueOf(key));
                }
            } catch (ReflectiveOperationException | RuntimeException | LinkageError ignored) {
                // One relic that can't say (some need the wearer to work it out) doesn't stop the others
            }
        }
        return new Found(names, count, withMethod);
    }

    /**
     * The slot names in a relic's modifiers: a Multimap of slot name to amount (a Map would do too). keySet() is
     * called through the interface that declares it, since the object's own class is often not public.
     */
    private static Iterable<?> keys(Object modifiers) throws ReflectiveOperationException {
        if (modifiers == null) {
            return List.of();
        }
        for (Class<?> c = modifiers.getClass(); c != null; c = c.getSuperclass()) {
            for (Class<?> declared : c.getInterfaces()) {
                try {
                    Object keys = declared.getMethod("keySet").invoke(modifiers);
                    if (keys instanceof Iterable<?> iterable) {
                        return iterable;
                    }
                } catch (NoSuchMethodException | IllegalAccessException ignored) {
                    // not the interface with keySet(), or not one that can be called from here
                }
            }
        }
        return List.of();
    }

    /** getSlotModifiers(stack) or getSlotModifiers(entity, stack), whichever this relic's class has. */
    private static Method slotModifiers(Class<?> relic, Object stack) {
        Method withEntity = null;
        for (Method m : relic.getMethods()) {
            if (!m.getName().equals("getSlotModifiers")) {
                continue;
            }
            Class<?>[] params = m.getParameterTypes();
            if (params.length == 1 && params[0].isInstance(stack)) {
                return m;
            }
            if (params.length == 2 && params[1].isInstance(stack) && !params[0].isPrimitive()) {
                withEntity = m;
            }
        }
        return withEntity;
    }
}

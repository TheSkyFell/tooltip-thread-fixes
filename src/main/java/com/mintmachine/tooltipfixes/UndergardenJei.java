package com.mintmachine.tooltipfixes;

import java.util.ArrayList;
import java.util.List;

/**
 * The Undergarden 0.9.7's JEI plugin hands JEI every recipe of its Infusing type for the Infuser category, but that
 * category only takes {@code InfuserConversionRecipe}. The pack's armor infusing recipe ({@code ItemInfusingRecipe})
 * makes JEI throw, and the Infuser then shows no recipes at all. The plugin's list is filtered here (by class name, so
 * nothing of The Undergarden is needed to build this mod) down to the recipes the category can draw.
 */
public final class UndergardenJei {
    private UndergardenJei() {}

    static final String CONVERSION = "quek.undergarden.recipe.InfuserConversionRecipe";

    /** {@code recipes} without the ones the Infuser category can't show (the mixin logs what was left out). */
    public static List<?> onlyConversion(List<?> recipes) {
        if (recipes == null) {
            return null;
        }
        List<Object> kept = new ArrayList<>(recipes.size());
        for (Object r : recipes) {
            if (r != null && isConversion(r.getClass())) {
                kept.add(r);
            }
        }
        return kept;
    }

    static boolean isConversion(Class<?> c) {
        for (Class<?> k = c; k != null; k = k.getSuperclass()) {
            if (CONVERSION.equals(k.getName())) {
                return true;
            }
        }
        return false;
    }
}

package com.mintmachine.tooltipfixes;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.List;
import org.junit.jupiter.api.Test;
import quek.undergarden.recipe.InfuserConversionRecipe;

class UndergardenJeiTest {
    @Test
    void keepsOnlyInfuserConversions() {
        Object conversion = new InfuserConversionRecipe();
        Object special = new InfuserConversionRecipe.Special();
        Object armorInfusing = new Object();
        assertEquals(List.of(conversion, special), UndergardenJei.onlyConversion(List.of(conversion, armorInfusing, special)));
    }

    @Test
    void anAllConversionListIsUnchanged() {
        Object a = new InfuserConversionRecipe();
        assertEquals(List.of(a), UndergardenJei.onlyConversion(List.of(a)));
    }

    @Test
    void nullStaysNull() {
        assertNull(UndergardenJei.onlyConversion(null));
    }
}

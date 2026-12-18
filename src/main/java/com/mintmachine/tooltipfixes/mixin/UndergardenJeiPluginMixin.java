package com.mintmachine.tooltipfixes.mixin;

import com.mintmachine.tooltipfixes.UndergardenJei;
import com.mojang.logging.LogUtils;
import java.util.List;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/**
 * Filters the list The Undergarden's JEI plugin passes to {@code IRecipeRegistration.addRecipes} for its Infuser
 * category. See {@link UndergardenJei}. Does nothing if The Undergarden or JEI isn't installed, or the plugin changes.
 */
@Pseudo
@Mixin(targets = "quek.undergarden.compat.jei.UGJEIPlugin", remap = false)
abstract class UndergardenJeiPluginMixin {
    @ModifyArg(method = "registerRecipes", require = 0, remap = false, index = 1,
            at = @At(value = "INVOKE", remap = false,
                    target = "Lmezz/jei/api/registration/IRecipeRegistration;addRecipes(Lmezz/jei/api/recipe/RecipeType;Ljava/util/List;)V"))
    private List<?> tooltip_thread_fixes$onlyInfuserConversions(List<?> recipes) {
        List<?> kept = UndergardenJei.onlyConversion(recipes);
        if (recipes != null && kept.size() != recipes.size()) {
            LogUtils.getLogger().info("[Tooltip Thread Fixes] The Undergarden's Infuser in JEI: kept {} of {} Infusing "
                    + "recipes (the rest aren't Infuser conversions, and JEI would reject the whole list)",
                    kept.size(), recipes.size());
        }
        return kept;
    }
}

package com.mintmachine.tooltipfixes.mixin;

import java.util.Map;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mintmachine.tooltipfixes.DuplicateClientExtensions;

import net.neoforged.neoforge.client.extensions.common.ClientExtensionsManager;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Wraps the one {@code Map.put} in {@code ClientExtensionsManager.register(E, Map<T, E>, T...)} (the same in NeoForge
 * 21.1.265 and 21.1.268), which throws when the put returns an earlier object. See
 * {@link DuplicateClientExtensions}.
 */
@Mixin(ClientExtensionsManager.class)
abstract class ClientExtensionsManagerMixin {
    @WrapOperation(method = "register", require = 0,
            at = @At(value = "INVOKE", target = "Ljava/util/Map;put(Ljava/lang/Object;Ljava/lang/Object;)Ljava/lang/Object;"))
    private static Object tooltip_thread_fixes$keepSameClassDuplicate(Map<Object, Object> map, Object target, Object added,
            Operation<Object> original) {
        return DuplicateClientExtensions.afterPut(map, target, original.call(map, target, added), added);
    }
}

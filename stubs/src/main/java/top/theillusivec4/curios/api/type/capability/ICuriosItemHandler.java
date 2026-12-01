package top.theillusivec4.curios.api.type.capability;

import java.util.Optional;

import net.minecraft.world.item.Item;

import top.theillusivec4.curios.api.type.inventory.ICurioStacksHandler;

/** Stub of Curios 9.5.1+1.21.1. */
public interface ICuriosItemHandler {
    Optional<ICurioStacksHandler> getStacksHandler(String identifier);

    /** A default method in Curios 9.6.1 (true if any slot holds this item). */
    default boolean isEquipped(Item item) {
        throw new AssertionError("stub");
    }
}

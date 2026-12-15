package com.createtiers.api;

import net.minecraft.world.item.ItemStack;
import java.util.List;

/** The exact, successfully extracted stack identities from the current shot. */
public interface TierSchematicPaymentAccess {
    List<ItemStack> createtiers$paidMaterials();
    void createtiers$detachRecovery();
    java.util.UUID createtiers$paymentTransaction();
}

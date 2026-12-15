package com.createtiers.mixin;

import com.createtiers.foundation.utility.TierSchematicJournal;
import net.minecraft.server.MinecraftServer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MinecraftServer.class)
public abstract class SchematicJournalServerMixin {
    @Inject(method = "stopServer", at = @At("RETURN"))
    private void createtiers$checkpointSchematicJournal(CallbackInfo ci) {
        TierSchematicJournal.checkpointAndClose((MinecraftServer) (Object) this);
    }
}

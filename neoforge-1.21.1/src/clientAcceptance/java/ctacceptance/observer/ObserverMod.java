package ctacceptance.observer;

import net.neoforged.fml.common.Mod;

/** Mixin discovery precedes mod construction; this entrypoint needs no events. */
@Mod("ct_acceptance_observer")
public final class ObserverMod {
    public ObserverMod() {}
}

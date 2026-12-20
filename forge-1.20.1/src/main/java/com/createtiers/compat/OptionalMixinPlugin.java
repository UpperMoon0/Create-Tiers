package com.createtiers.compat;

import net.minecraftforge.fml.loading.LoadingModList;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

import java.util.List;
import java.util.Set;

/** Skip all CAL hooks, including vanilla placement hooks, outside the tested version. */
public final class OptionalMixinPlugin implements IMixinConfigPlugin {
    @Override public boolean shouldApplyMixin(String target, String mixin) {
        if (!mixin.startsWith("com.createtiers.mixin.Lazy")) return true;
        return LoadingModList.get().getMods().stream().anyMatch(mod ->
                AdditionalLogistics.MOD.equals(mod.getModId())
                        && AdditionalLogistics.VERSION.equals(mod.getVersion().toString()));
    }

    @Override public void onLoad(String pkg) {}
    @Override public String getRefMapperConfig() { return null; }
    @Override public void acceptTargets(Set<String> mine, Set<String> others) {}
    @Override public List<String> getMixins() { return null; }
    @Override public void preApply(String name, ClassNode node, String mixin, IMixinInfo info) {}
    @Override public void postApply(String name, ClassNode node, String mixin, IMixinInfo info) {}
}

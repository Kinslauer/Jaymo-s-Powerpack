package com.jaymoskitchen.pw.client.camera;

import com.jaymoskitchen.freerun.KitchenFreerun;
import java.util.List;
import java.util.Set;
import net.fabricmc.loader.api.FabricLoader;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

/**
 * The over-the-shoulder view's mixins ({@link ShoulderCamera}) apply only in Kitchen's own freerunning-and-combat pack
 * (without Jaymo's Powers) and only without Shoulder Surfing Reloaded, whose camera Reason uses (Andy's pick: Kitchen's own
 * camera, standing aside where Shoulder Surfing is installed).
 */
public final class ShoulderMixins implements IMixinConfigPlugin {
	@Override
	public void onLoad(String mixinPackage) {
	}

	@Override
	public String getRefMapperConfig() {
		return null;
	}

	@Override
	public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
		return KitchenFreerun.enabled() && !FabricLoader.getInstance().isModLoaded("shouldersurfing");
	}

	@Override
	public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) {
	}

	@Override
	public List<String> getMixins() {
		return null;
	}

	@Override
	public void preApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
	}

	@Override
	public void postApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
	}
}

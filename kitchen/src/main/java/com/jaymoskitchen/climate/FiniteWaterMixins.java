package com.jaymoskitchen.climate;

import java.util.List;
import java.util.Set;
import net.fabricmc.loader.api.FabricLoader;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

/**
 * Kitchen's finite water mixins ({@link FiniteWater}) apply only without Flowing Fluids: with it installed, its own finite,
 * levelling water and rain refill run, and Kitchen's step aside (Andy's picks, 2026-12-10). Both add a random tick to
 * water, so leaving ours on would quietly replace one of the two.
 */
public final class FiniteWaterMixins implements IMixinConfigPlugin {
	/**
	 * Whether Kitchen's finite water runs: not when Flowing Fluids does the job. Kept here, free of game classes, so the
	 * mixin loader can ask it without loading any.
	 */
	public static boolean on() {
		return !FabricLoader.getInstance().isModLoaded("flowing_fluids");
	}

	@Override
	public void onLoad(String mixinPackage) {
	}

	@Override
	public String getRefMapperConfig() {
		return null;
	}

	@Override
	public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
		return on();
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

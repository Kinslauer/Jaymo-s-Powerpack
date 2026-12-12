package com.jaymospowers.mixin.lithostitched;

import com.bawnorton.mixinsquared.TargetHandler;
import com.jaymospowers.compat.LithostitchedTimelines;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import java.util.List;
import java.util.stream.Stream;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Lithostitched (MIT, nothing of it copied) splits its biome timeline layers out of an environment attribute's layers on
 * every positional read, twice (a stream, a filter and a new list each time): 1.2% of the Deck's server thread at sea, much
 * of it from mob spawning reading each spot's spawn list. A sampler's layers are a list made once ({@code List.copyOf}, in
 * a final field) and nothing changes them, and both of Lithostitched's filters only ask each layer's type, so the split is
 * made once per list and reused: the same layers in the same order, applied by Lithostitched's own code, so the same
 * values. Keyed on the list itself, so a different list is split anew. Without Lithostitched (the dev game) its hooks are
 * absent and this applies to nothing.
 * <p>
 * The timed list goes in where Lithostitched's own filter ends ({@code toList}), not as a replacement of its whole hook:
 * that hook takes the read's position and interpolator as MixinExtras {@code @Local}s, and MixinExtras strips those from
 * the hook's descriptor while the injectors are prepared, so a hook of ours that asked for them wouldn't match it.
 */
@Mixin(targets = "net.minecraft.world.attribute.EnvironmentAttributeSystem$ValueSampler", priority = 1500)
abstract class TimelineLayersOnceMixin {
	@Shadow
	@Final
	private List<?> layers;
	@Unique
	private LithostitchedTimelines.Split jaymospowers$split;

	/** Lithostitched's layers without its timeline ones, for the game's own pass over them. */
	@TargetHandler(mixin = "dev.worldgen.lithostitched.mixin.common.timeline.EnvironmentAttributeSystemValueSamplerMixin",
		name = "removeBiomeTimelineLayers")
	@Inject(method = "@MixinSquared:Handler", at = @At("HEAD"), cancellable = true)
	private void jaymospowers$untimedOnce(List<?> layers, CallbackInfoReturnable<List<?>> cir) {
		cir.setReturnValue(this.jaymospowers$split(layers).untimed());
	}

	/**
	 * Lithostitched's timeline layers, which it then applies after the game's: the split's list instead of collecting its
	 * filtered stream of {@code this.layers} into a new one (the stream is left unread).
	 */
	@TargetHandler(mixin = "dev.worldgen.lithostitched.mixin.common.timeline.EnvironmentAttributeSystemValueSamplerMixin",
		name = "applyBiomeTimelineLayers")
	@WrapOperation(method = "@MixinSquared:Handler", at = @At(value = "INVOKE", remap = false,
		target = "Ljava/util/stream/Stream;toList()Ljava/util/List;"))
	private List<?> jaymospowers$timedOnce(Stream<?> filtered, Operation<List<?>> original) {
		return this.jaymospowers$split(this.layers).timed();
	}

	/** The split of {@code layers}, made the first time this sampler is asked about that list. */
	@Unique
	private LithostitchedTimelines.Split jaymospowers$split(List<?> layers) {
		LithostitchedTimelines.Split split = this.jaymospowers$split;
		if (split == null || split.source() != layers) {
			split = LithostitchedTimelines.split(layers);
			this.jaymospowers$split = split;
		}
		return split;
	}
}

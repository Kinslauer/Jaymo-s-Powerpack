package com.jaymospowers.client.mixin;

import com.jaymospowers.client.KneeBend;
import com.jaymospowers.client.WornView;
import net.minecraft.client.model.geom.ModelPart;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

/** A part's bent boxes ({@link KneeBend}) and a worn model's views ({@link WornView}), on the part itself: they're asked for many times for every body in every picture. */
@Mixin(ModelPart.class)
abstract class ModelPartFoldedMixin implements KneeBend.Kept, WornView.Kept {
	@Unique
	private @Nullable Object jaymospowers$folded;

	@Override
	public @Nullable Object jaymospowers$folded() {
		return this.jaymospowers$folded;
	}

	@Override
	public void jaymospowers$folded(Object folded) {
		this.jaymospowers$folded = folded;
	}

	@Unique
	private WornView.@Nullable Views jaymospowers$views;

	@Override
	public WornView.@Nullable Views jaymospowers$views() {
		return this.jaymospowers$views;
	}

	@Override
	public void jaymospowers$views(WornView.Views views) {
		this.jaymospowers$views = views;
	}
}

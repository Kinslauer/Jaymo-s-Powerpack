package com.jaymoskitchen.pw.client.mixin.worn;

import com.jaymoskitchen.pw.client.WornView;
import net.minecraft.client.model.geom.ModelPart;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

/** A worn model's views ({@link WornView}), on its root itself: they're asked for with every such thing in every picture. */
@Mixin(ModelPart.class)
abstract class ModelPartViewsMixin implements WornView.Kept {
	@Unique
	private WornView.@Nullable Views jaymoskitchen$views;

	@Override
	public WornView.@Nullable Views jaymoskitchen$views() {
		return this.jaymoskitchen$views;
	}

	@Override
	public void jaymoskitchen$views(WornView.Views views) {
		this.jaymoskitchen$views = views;
	}
}

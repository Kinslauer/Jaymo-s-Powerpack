package com.jaymoskingdoms.client.mixin.tweaks;

import net.minecraft.client.model.animal.wolf.WolfModel;
import net.minecraft.client.model.geom.ModelPart;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** A wolf model's parts, for the dog's tricks ({@code DogTricksClient}) and what it carries in its mouth. */
@Mixin(WolfModel.class)
public interface WolfModelAccessor {
	@Accessor("head")
	ModelPart jaymoskingdoms$head();

	@Accessor("tail")
	ModelPart jaymoskingdoms$tail();

	@Accessor("rightHindLeg")
	ModelPart jaymoskingdoms$rightHindLeg();

	@Accessor("leftHindLeg")
	ModelPart jaymoskingdoms$leftHindLeg();

	@Accessor("rightFrontLeg")
	ModelPart jaymoskingdoms$rightFrontLeg();

	@Accessor("leftFrontLeg")
	ModelPart jaymoskingdoms$leftFrontLeg();
}

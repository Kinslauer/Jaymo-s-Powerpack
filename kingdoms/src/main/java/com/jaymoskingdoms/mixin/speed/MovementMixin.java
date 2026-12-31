package com.jaymoskingdoms.mixin.speed;

import com.jaymoskingdoms.speed.InsideBlocks;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

/** Lets {@link InsideBlocks} read where a creature moved from and to. */
@Mixin(targets = "net.minecraft.world.entity.Entity$Movement")
abstract class MovementMixin implements InsideBlocks.Step {
	@Override
	@Shadow
	public abstract Vec3 from();

	@Override
	@Shadow
	public abstract Vec3 to();
}

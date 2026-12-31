package com.jaymoskingdoms.mixin;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.decoration.BlockAttachedEntity;
import net.minecraft.world.entity.decoration.Cushion;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;

/**
 * A cushion nobody sees (a stair, a bench, a chair or a stump sat on: {@code GroundSeats}, {@code HearthFurniture},
 * {@code BenchSeats}) is no thickness to sit on: whoever's on it sits on what it lies on, not its own height above that
 * in the air. The cushion itself stays where it is, as the game breaks one that's sunk into solid blocks.
 */
@Mixin(Cushion.class)
abstract class CushionSeatMixin extends BlockAttachedEntity {
	private CushionSeatMixin(EntityType<? extends BlockAttachedEntity> type, Level level) {
		super(type, level);
	}

	@Override
	protected Vec3 getPassengerAttachmentPoint(Entity passenger, EntityDimensions dimensions, float scale) {
		Vec3 top = super.getPassengerAttachmentPoint(passenger, dimensions, scale);
		return this.isInvisible() ? top.subtract(0.0, dimensions.height() * scale, 0.0) : top;
	}
}

package com.jaymoskitchen.wok;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** A floor cushion in any colour (tea houses set them round their tables): soft to land on, with a small bounce. */
public class CushionBlock extends Block {
	private static final VoxelShape SHAPE = Block.box(1, 0, 1, 15, 4, 15);
	/** How much of the fall it gives back (a bed gives back two thirds). */
	static final double BOUNCE = 0.4;

	private final DyeColor color;

	public CushionBlock(DyeColor color, Properties properties) {
		super(properties);
		this.color = color;
	}

	public DyeColor color() {
		return color;
	}

	@Override
	protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return SHAPE;
	}

	@Override
	public void fallOn(Level level, BlockState state, BlockPos pos, Entity entity, double fallDistance) {
		super.fallOn(level, state, pos, entity, fallDistance * 0.5);
	}

	@Override
	public void bounceOn(Level level, BlockState state, BlockPos pos, Entity entity, double value) {
		if (entity.isSuppressingBounce()) {
			super.bounceOn(level, state, pos, entity, value);
			return;
		}
		Vec3 motion = entity.getDeltaMovement();
		if (motion.y < 0.0) {
			double give = entity instanceof LivingEntity ? 1.0 : 0.8;
			entity.setDeltaMovement(motion.x, -motion.y * BOUNCE * give, motion.z);
		}
	}
}

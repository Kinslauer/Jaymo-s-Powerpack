package com.jaymospowers.power.web.reef;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;

/** The crust of the star the Reef swallowed: it burns whoever stands on it, and what's chipped off it is the best fuel a pod can burn. */
public final class SwallowedStar extends Block {
	/** What standing on it does each half second, and how long it sets you alight (seconds). */
	private static final float BURNS = 3.0F;
	private static final float ALIGHT = 3.0F;

	public SwallowedStar(BlockBehaviour.Properties properties) {
		super(properties);
	}

	@Override
	public void stepOn(Level level, BlockPos pos, BlockState state, Entity entity) {
		if (level instanceof ServerLevel server && entity instanceof LivingEntity body && !body.fireImmune() && !body.hasEffect(MobEffects.FIRE_RESISTANCE) && body.tickCount % 10 == 0) {
			body.igniteForSeconds(ALIGHT);
			body.hurtServer(server, server.damageSources().hotFloor(), BURNS);
		}
		super.stepOn(level, pos, state, entity);
	}
}

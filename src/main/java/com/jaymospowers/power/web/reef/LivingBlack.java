package com.jaymospowers.power.web.reef;

import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.power.web.ReefWorld;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.InsideBlockEffectApplier;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * A pool of the living black (Andy's pick, 2026-12-29): it looks like water in the dark, and it takes hold of whoever steps in. It
 * drags at them and bites ({@link #BITE}) until they pull themselves out; a thing dropped in is gone. It can't bear fire: somebody
 * burning goes straight through it, and it shrinks from them. What belongs to the Reef, whoever wears the black, and
 * whoever has the white's light round them, walks in it freely.
 */
public final class LivingBlack extends Block {
	// ---- tuning ----
	/** The share of your speed it leaves you, along and up or down. */
	private static final Vec3 HOLD = new Vec3(0.22, 0.12, 0.22);
	/** What a bite does, and how often one comes (ticks). */
	private static final float BITE = 2.0F;
	private static final int EVERY = 20;
	private static final int VIOLET = 0x3A2A58;

	public LivingBlack(BlockBehaviour.Properties properties) {
		super(properties);
	}

	@Override
	protected void entityInside(BlockState state, Level level, BlockPos pos, Entity entity, InsideBlockEffectApplier applier, boolean intersects) {
		if (entity instanceof ItemEntity item) {
			if (level instanceof ServerLevel server && item.getAge() > 10) {
				ReefHunger.gulp(server, item.position());
				item.discard();
			}
			return;
		}
		if (!(entity instanceof LivingEntity body) || entity.isSpectator() || ReefWorld.belongs(entity) || com.jaymospowers.power.web.WhiteCapsule.on(entity)) {
			return;
		}
		if (entity.isOnFire()) {
			if (level instanceof ServerLevel server) {
				server.removeBlock(pos, false);
				server.playSound(null, pos, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 0.5F, 0.7F);
			}
			return;
		}
		entity.makeStuckInBlock(state, HOLD);
		if (level instanceof ServerLevel server && body.tickCount % EVERY == 0) {
			if (body.hurtServer(server, server.damageSources().magic(), BITE)) {
				MagicFx.pool(server, body.position().add(0.0, 0.1, 0.0), 1.4F, VIOLET, 16);
				server.playSound(null, pos, SoundEvents.HONEY_BLOCK_SLIDE, SoundSource.BLOCKS, 0.9F, 0.5F);
			}
		}
	}
}

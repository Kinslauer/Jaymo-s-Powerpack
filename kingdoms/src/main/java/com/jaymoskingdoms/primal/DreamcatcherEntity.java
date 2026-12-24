package com.jaymoskingdoms.primal;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.AnimationState;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Phantom;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

/**
 * A dreamcatcher at work: every {@link #STRIKE_EVERY} ticks it strikes one phantom within {@link #STRIKE_RANGE} blocks for
 * {@link #STRIKE} (Primal's numbers). Its web shivers while a monster is within {@link #NEAR} blocks, hard within
 * {@link #CLOSE}; that is only looked at by the players who can see it, once a second.
 */
public class DreamcatcherEntity extends BlockEntity {
	static final int STRIKE_EVERY = 40;
	static final double STRIKE_RANGE = 12.0, NEAR = 8.0, CLOSE = 4.0;
	static final float STRIKE = 4.0F;
	private static final int EVENT_STRIKE = 1, STRIKE_SHOWN = 10;

	/** (Client) its moves, and how fast it shivers (0 at rest). */
	public final AnimationState idle = new AnimationState(), shake = new AnimationState(), strike = new AnimationState();
	public float shakePace;
	public int age;
	private int striking;

	public DreamcatcherEntity(BlockPos pos, BlockState state) {
		super(PrimalDeer.DREAMCATCHER_ENTITY, pos, state);
	}

	static void serverTick(Level level, BlockPos pos, BlockState state, DreamcatcherEntity catcher) {
		if ((level.getGameTime() + (pos.asLong() & 31)) % STRIKE_EVERY != 0 || !(level instanceof ServerLevel server)) {
			return;
		}
		List<Phantom> phantoms = level.getEntitiesOfClass(Phantom.class, new AABB(pos).inflate(STRIKE_RANGE), Phantom::isAlive);
		if (phantoms.isEmpty()) {
			return;
		}
		Phantom phantom = phantoms.get(level.getRandom().nextInt(phantoms.size()));
		phantom.hurtServer(server, level.damageSources().magic(), STRIKE);
		level.playSound(null, phantom.getX(), phantom.getY(), phantom.getZ(), PrimalDeer.DREAMCATCHER_STRIKE, SoundSource.BLOCKS, 1.0F, 1.0F);
		server.sendParticles(ParticleTypes.ENCHANTED_HIT, phantom.getX(), phantom.getY(0.5), phantom.getZ(), 12, 0.4, 0.3, 0.4, 0.1);
		level.blockEvent(pos, state.getBlock(), EVENT_STRIKE, 0);
	}

	@Override
	public boolean triggerEvent(int id, int data) {
		if (id == EVENT_STRIKE) {
			this.striking = STRIKE_SHOWN;
			return true;
		}
		return super.triggerEvent(id, data);
	}

	static void clientTick(Level level, BlockPos pos, BlockState state, DreamcatcherEntity catcher) {
		catcher.age++;
		if (catcher.age % 20 == 1) {
			double near = Double.MAX_VALUE;
			AABB round = new AABB(pos).inflate(NEAR);
			for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, round, e -> e instanceof Enemy && e.isAlive())) {
				near = Math.min(near, e.distanceToSqr(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5));
			}
			catcher.shakePace = near <= CLOSE * CLOSE ? 1.0F : near <= NEAR * NEAR ? 0.6F : 0.0F;
		}
		if (catcher.striking > 0) {
			catcher.striking--;
		}
		catcher.strike.animateWhen(catcher.striking > 0, catcher.age);
		catcher.shake.animateWhen(catcher.shakePace > 0.0F, catcher.age);
		catcher.idle.animateWhen(catcher.shakePace <= 0.0F, catcher.age);
	}
}

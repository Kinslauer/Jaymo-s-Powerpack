package com.jaymoskingdoms.storm;

import com.jaymoskingdoms.Fx;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;
import net.spell_engine.entity.SummonedEntity;

/**
 * The Storm Elemental: a hovering storm spirit the Storm Elemental spell calls up. Its lifespan and its Lightning Bolts come
 * from the spell (Spell Engine's summon). Ported from Stormcaller's StormElementalEntity (MIT, Drehverschluss), with:
 * <ul>
 * <li>Its looks on the server: a strike from the sky where it forms, a flash at its core when it casts, a flash and arcs
 * when it goes.</li>
 * <li>It keeps by its caster as our thralls do ({@code Thralls}): every {@link #THINK_EVERY} ticks, with no foe of its own,
 * it takes up its caster's fight (who hurt them, or whom they hurt), else the nearest monster it can see within
 * {@link #SIGHT}, else it comes back to them past {@link #LEASH} blocks.</li>
 * <li>The client's state for its body ({@link #clientCast}, {@link #clientCoreBoost}, {@link #clientDespawnStart}), kept
 * here each client tick; {@code client.storm.StormElementalRenderer} draws it from cloud puffs.</li>
 * </ul>
 */
public class StormElementalEntity extends SummonedEntity {
	/** The glowing core's height over its feet (with the renderer's hover). */
	public static final double CORE_HEIGHT = 1.3;
	static final int THINK_EVERY = 10;
	static final double SIGHT = 16.0, LEASH = 10.0;
	private static final float CAST_SPEED = 0.3F, CORE_FADE = 0.12F;
	/** Saved, so a reloaded elemental doesn't strike down again. */
	private static final String SPAWN_FX_KEY = "StormSpawnFx";

	private boolean spawnFxDone, vanishFxDone;
	/** Client: arms reaching forward as it casts (0..1, smoothed), and last tick's. */
	public float clientCast, clientCastPrev;
	/** Client: the core's flare after a cast (0..1, fading), and last tick's. */
	public float clientCoreBoost, clientCoreBoostPrev;
	/** Client: the tick its going was first seen, -1 before. */
	public int clientDespawnStart = -1;
	private boolean clientReleaseSeen;

	public StormElementalEntity(EntityType<? extends StormElementalEntity> type, Level level) {
		super(type, level);
	}

	public Vec3 corePosition() {
		return position().add(0.0, CORE_HEIGHT * getScale(), 0.0);
	}

	@Override
	public void tick() {
		super.tick();
		if (isRemoved()) {
			return;
		}
		if (!(level() instanceof ServerLevel server)) {
			clientTick();
			return;
		}
		if (!this.spawnFxDone && this.behaviour != null) {
			this.spawnFxDone = true;
			Fx.spectacle("D1", server, position(), "nextsoft01/magicthunder", 0.32F, 22); // D1
			StormFx.strike(server, position(), 14.0F);
			StormFx.flash(server, corePosition(), 1.2F);
			StormFx.ring(server, position().add(0.0, 0.15, 0.0), 1.8F);
		}
		if (isDespawning()) {
			vanish(server);
		} else if (isActive() && this.tickCount % THINK_EVERY == 0) {
			think(server);
		}
	}

	/** Its caster's fight first, then the nearest monster in sight, else back to its caster. */
	private void think(ServerLevel level) {
		LivingEntity master = getOwner();
		if (master == null || !master.isAlive() || master.level() != level) {
			return;
		}
		LivingEntity target = getTarget();
		if (target != null && target.isAlive()) {
			return;
		}
		LivingEntity wanted = master.getLastHurtByMob() != null ? master.getLastHurtByMob() : master.getLastHurtMob();
		if (wanted != null && wanted.isAlive() && wanted != this && wanted != master && !master.isAlliedTo(wanted)
			&& wanted.distanceTo(this) < SIGHT * 2.0) {
			setTarget(wanted);
			return;
		}
		Mob monster = level.getEntitiesOfClass(Mob.class, getBoundingBox().inflate(SIGHT),
				m -> m.isAlive() && m instanceof Enemy && !master.isAlliedTo(m) && getSensing().hasLineOfSight(m)).stream()
			.min(java.util.Comparator.comparingDouble(this::distanceToSqr)).orElse(null);
		if (monster != null) {
			setTarget(monster);
			return;
		}
		if (distanceTo(master) > LEASH) {
			getNavigation().moveTo(master, 1.1);
		}
	}

	/** The client's state for the body: arms forward while casting, the core's flare, the start of its going. */
	private void clientTick() {
		boolean casting = this.spellCastAnimationState.isStarted() || this.spellReleaseAnimationState.isStarted();
		this.clientCastPrev = this.clientCast;
		this.clientCast += ((casting ? 1.0F : 0.0F) - this.clientCast) * CAST_SPEED;
		this.clientCoreBoostPrev = this.clientCoreBoost;
		this.clientCoreBoost = Math.max(0.0F, this.clientCoreBoost - CORE_FADE);
		if (this.spellReleaseAnimationState.isStarted()) {
			if (!this.clientReleaseSeen) {
				this.clientReleaseSeen = true;
				this.clientCoreBoost = 1.0F;
				this.clientCoreBoostPrev = 1.0F;
			}
		} else {
			this.clientReleaseSeen = false;
		}
		if (isDespawning() && this.clientDespawnStart < 0) {
			this.clientDespawnStart = this.tickCount;
		}
	}

	@Override
	public void onSpellReleased(int variant, int durationTicks) {
		super.onSpellReleased(variant, durationTicks);
		if (level() instanceof ServerLevel server) {
			StormFx.flash(server, corePosition(), 0.9F);
		}
	}

	@Override
	public void die(DamageSource source) {
		super.die(source);
		if (level() instanceof ServerLevel server) {
			vanish(server);
		}
	}

	private void vanish(ServerLevel server) {
		if (this.vanishFxDone) {
			return;
		}
		this.vanishFxDone = true;
		StormFx.flash(server, corePosition(), 1.6F);
		StormFx.impact(server, corePosition(), 1.4F, 5);
	}

	/** It hovers: no footsteps. */
	@Override
	protected void playStepSound(BlockPos pos, BlockState state) {
	}

	@Override
	public void addAdditionalSaveData(ValueOutput output) {
		super.addAdditionalSaveData(output);
		output.putBoolean(SPAWN_FX_KEY, this.spawnFxDone);
	}

	@Override
	public void readAdditionalSaveData(ValueInput input) {
		super.readAdditionalSaveData(input);
		this.spawnFxDone = input.getBooleanOr(SPAWN_FX_KEY, false);
	}
}

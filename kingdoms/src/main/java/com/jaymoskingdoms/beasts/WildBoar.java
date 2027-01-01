package com.jaymoskingdoms.beasts;

import com.jaymoskingdoms.Paddies;
import com.jaymoskingdoms.wild.WildBeast;
import java.util.EnumSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.util.DefaultRandomPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * (0.7.329) The wild boar, drawn as lukygive's Wild Boar (Blockbench Workshop, CC BY 4.0): a bristling tusker of the
 * forests, taiga and savanna that roots about in small sounders, and lowers its tusks and charges anyone who comes
 * within {@link #TEMPER_RANGE}. By night a
 * sounder within {@link #NOSE} of a blossom settlement's fields comes out of the woods and roots them up
 * ({@link Paddies}), and is back where it came from by day; a lit field or a fenced one it leaves,
 * and the folk too while it is out, unless they strike it. It takes Naturalist's boar's place (out of natural spawning and the encounters). Hunted
 * for pork and hide; Jaymo's Kitchen butchers it as any animal.
 */
public class WildBoar extends WildBeast implements Acting {
	static final double HEALTH = 24.0, SPEED = 0.28, DAMAGE = 3.0, ATTACK_KNOCKBACK = 1.2, KNOCKBACK_RESISTANCE = 0.3;
	/** How close a player can come before it charges (blocks). */
	static final double TEMPER_RANGE = 8.0;
	/** Its gore shows this long (ticks). */
	static final int GORE_TICKS = 20;
	public static final byte GORE = 61;
	/** How far off it smells a field (blocks), and how often it tries the wind by night (ticks). */
	static final int NOSE = 48, NOSE_EVERY = 200;
	/** How many plants it roots up before it has had enough, how long each takes (ticks), and how far it looks for the next. */
	static final int FILL = 4, ROOT_TICKS = 50, NEXT = 7;
	/** It gives up a way there or back after this long; having fed, it stays in the woods this long (ticks). */
	static final int WAY_TICKS = 1800;
	static final long REST = 48000L;
	static final double REACH = 2.2, HOME = 6.0;

	/** Where in the woods it set out from, while it is out; game time until which it stays there. */
	private @Nullable Vec3 woods;
	private long restUntil;

	/** (Client) the tick it last gored. */
	private int goredAt = -1000;

	public WildBoar(EntityType<? extends WildBoar> type, Level level) {
		super(type, level);
	}

	public static AttributeSupplier.Builder createAttributes() {
		return createAnimalAttributes().add(Attributes.MAX_HEALTH, HEALTH).add(Attributes.MOVEMENT_SPEED, SPEED).add(Attributes.ATTACK_DAMAGE, DAMAGE)
			.add(Attributes.ATTACK_KNOCKBACK, ATTACK_KNOCKBACK).add(Attributes.KNOCKBACK_RESISTANCE, KNOCKBACK_RESISTANCE).add(Attributes.FOLLOW_RANGE, 16.0);
	}

	@Override
	protected int variants() {
		return 1;
	}

	@Override
	protected void registerGoals() {
		super.registerGoals();
		this.goalSelector.addGoal(4, new Root());
	}

	@Override
	protected void addAdditionalSaveData(ValueOutput output) {
		super.addAdditionalSaveData(output);
		output.putLong("field_rest", this.restUntil);
		output.storeNullable("woods", Vec3.CODEC, this.woods);
	}

	@Override
	protected void readAdditionalSaveData(ValueInput input) {
		super.readAdditionalSaveData(input);
		this.restUntil = input.getLongOr("field_rest", 0L);
		this.woods = input.read("woods", Vec3.CODEC).orElse(null);
	}

	/** Out of the woods by night to the nearest field, rooting up what it likes there, and home again. */
	private final class Root extends Goal {
		private @Nullable BlockPos plant;
		private int had, rooting, left;

		Root() {
			this.setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
		}

		@Override
		public boolean canUse() {
			WildBoar me = WildBoar.this;
			if (me.getTarget() != null || !(me.level() instanceof ServerLevel level)) {
				return false;
			}
			if (me.woods != null && (!level.isDarkOutside() || level.getGameTime() < me.restUntil)) {
				return true;
			}
			if ((me.tickCount + me.getId()) % NOSE_EVERY > 1 || !level.isDarkOutside() || level.getGameTime() < me.restUntil || me.isBaby()) {
				return false;
			}
			this.plant = Paddies.nearest(level, me.blockPosition(), NOSE);
			return this.plant != null;
		}

		@Override
		public boolean canContinueToUse() {
			return this.left > 0 && WildBoar.this.getTarget() == null && WildBoar.this.woods != null;
		}

		@Override
		public void start() {
			WildBoar me = WildBoar.this;
			this.left = WAY_TICKS;
			this.had = 0;
			this.rooting = 0;
			if (me.woods == null) {
				me.woods = me.position();
			}
		}

		@Override
		public boolean requiresUpdateEveryTick() {
			return true;
		}

		@Override
		public void tick() {
			WildBoar me = WildBoar.this;
			this.left--;
			if (!(me.level() instanceof ServerLevel level) || me.woods == null) {
				return;
			}
			if (this.left == 0) {
				// (no way there, or none back: it lives where it is now)
				me.woods = null;
				me.restUntil = Math.max(me.restUntil, level.getGameTime() + NOSE_EVERY * 10L);
				return;
			}
			if (this.plant == null || !level.isDarkOutside()) {
				this.plant = null;
				if (me.position().distanceToSqr(me.woods) < HOME * HOME) {
					me.woods = null;
				} else {
					this.walk(me.woods);
				}
				return;
			}
			Vec3 at = Vec3.atCenterOf(this.plant);
			if (me.position().distanceTo(at) > REACH) {
				this.rooting = 0;
				this.walk(Vec3.atBottomCenterOf(this.plant));
				return;
			}
			me.getNavigation().stop();
			me.getLookControl().setLookAt(at);
			BlockState there = level.getBlockState(this.plant);
			if (there.getBlock() instanceof CropBlock) {
				if (this.rooting % GORE_TICKS == 0) {
					level.broadcastEntityEvent(me, GORE);
					BlockState earth = level.getBlockState(this.plant.below());
					level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, earth), at.x, this.plant.getY() + 0.2, at.z, 10, 0.3, 0.1, 0.3, 0.05);
					level.playSound(null, this.plant, SoundEvents.ROOTED_DIRT_BREAK, SoundSource.NEUTRAL, 0.9F, 0.7F);
				}
				if (++this.rooting < ROOT_TICKS) {
					return;
				}
				Paddies.dig(level, this.plant);
				this.had++;
				this.left = WAY_TICKS;
			}
			this.rooting = 0;
			this.plant = this.had < FILL ? Paddies.nearest(level, me.blockPosition(), NEXT) : null;
			if (this.plant == null) {
				me.restUntil = level.getGameTime() + REST;
			}
		}

		/** Straight there when it's near, by stages when it isn't (a path reaches no further than it can see). */
		private void walk(Vec3 to) {
			WildBoar me = WildBoar.this;
			if (!me.getNavigation().isDone()) {
				return;
			}
			Vec3 next = me.position().distanceTo(to) < 12.0 ? to : DefaultRandomPos.getPosTowards(me, 14, 7, to, Math.PI / 3.0);
			if (next != null) {
				me.getNavigation().moveTo(next.x, next.y, next.z, 1.0);
			}
		}

		@Override
		public void stop() {
			this.plant = null;
			WildBoar.this.getNavigation().stop();
		}
	}

	@Override
	protected double chaseSpeed() {
		return 1.6;
	}

	@Override
	protected boolean hunting(LivingEntity target) {
		// (out at a village's fields it has come for the rice: it goes for a player who walks up on it, not for the folk in their houses)
		return target.distanceTo(this) < TEMPER_RANGE && (this.woods == null || target instanceof Player);
	}

	@Override
	public boolean doHurtTarget(ServerLevel level, Entity target) {
		boolean hit = super.doHurtTarget(level, target);
		if (hit) {
			level.broadcastEntityEvent(this, GORE);
		}
		return hit;
	}

	@Override
	public void handleEntityEvent(byte id) {
		if (id == GORE) {
			this.goredAt = this.tickCount;
		} else {
			super.handleEntityEvent(id);
		}
	}

	@Override
	public @Nullable String action() {
		return this.tickCount - this.goredAt < GORE_TICKS ? "attack" : null;
	}

	@Override
	public int actionAge() {
		return this.tickCount - this.goredAt;
	}

	@Override
	protected SoundEvent getAmbientSound() {
		return SoundEvents.HOGLIN_AMBIENT;
	}

	@Override
	protected SoundEvent getHurtSound(DamageSource source) {
		return SoundEvents.HOGLIN_HURT;
	}

	@Override
	protected SoundEvent getDeathSound() {
		return SoundEvents.HOGLIN_DEATH;
	}

	@Override
	protected void playStepSound(BlockPos pos, BlockState state) {
		this.playSound(SoundEvents.PIG_STEP.value(), 0.3F, 0.8F);
	}

	@Override
	public float getVoicePitch() {
		return 1.25F;
	}

	@Override
	protected float getSoundVolume() {
		return 0.6F;
	}
}

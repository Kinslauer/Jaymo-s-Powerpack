package com.jaymospowers.power.zfighter.farshore.life;

import com.jaymospowers.core.Shakes;
import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.power.zfighter.farshore.ShoreWorld;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/** The beasts of the Far Shore that hunt on foot. Each tells you what it's about to do before it does it. */
public abstract class ShoreHunter extends ShoreBeast implements Enemy {
	private final ShoreKind kind;

	protected ShoreHunter(ShoreKind kind, EntityType<? extends ShoreBeast> type, Level level) {
		super(type, level);
		this.kind = kind;
	}

	@Override
	public final ShoreKind kind() {
		// (asked for once before it's set, as it's made)
		return this.kind == null ? ShoreKind.PALEHOUND : this.kind;
	}

	@Override
	protected void registerGoals() {
		this.goalSelector.addGoal(0, new FloatGoal(this));
		this.goalSelector.addGoal(2, new MeleeAttackGoal(this, 1.15, true) {
			@Override
			public boolean canUse() {
				return ShoreHunter.this.fights() && super.canUse();
			}

			@Override
			public boolean canContinueToUse() {
				return ShoreHunter.this.fights() && super.canContinueToUse();
			}
		});
		this.goalSelector.addGoal(6, new WaterAvoidingRandomStrollGoal(this, 0.7) {
			@Override
			public boolean canUse() {
				return ShoreHunter.this.roams() && super.canUse();
			}
		});
		this.goalSelector.addGoal(7, new LookAtPlayerGoal(this, Player.class, 10.0F));
		this.goalSelector.addGoal(8, new RandomLookAroundGoal(this));
		this.targetSelector.addGoal(1, new HurtByTargetGoal(this).setAlertOthers());
		this.targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, Player.class, 10, this.sees(), false, (target, level) -> this.notices(target)));
	}

	/** Whether it needs to see somebody to go for them. */
	protected boolean sees() {
		return true;
	}

	/** Whether it has noticed {@code target}. */
	protected boolean notices(LivingEntity target) {
		return true;
	}

	/** Whether it may go for its foe now, and whether it may wander. */
	protected boolean fights() {
		return true;
	}

	protected boolean roams() {
		return !this.special();
	}

	@Override
	public void aiStep() {
		super.aiStep();
		if (this.level() instanceof ServerLevel level && this.isAlive()) {
			this.lives(level);
		}
	}

	/** What it does each tick beyond hunting. */
	protected void lives(ServerLevel level) {
	}

	/** Held where it is. */
	protected final void still() {
		this.getNavigation().stop();
		this.setDeltaMovement(this.getDeltaMovement().multiply(0.3, 1.0, 0.3));
	}

	// ================================================================ Halfday

	/** A plated crawler from the burning side. Hurt enough, it shuts like an oven: nothing gets in, the heat builds, and then it opens. */
	public static final class Sunback extends ShoreHunter {
		private static final int SHUT = 70, RESTS = 240;
		private static final double HEAT = 5.0;
		private int shut, rests = 60;

		public Sunback(EntityType<? extends ShoreBeast> type, Level level) {
			super(ShoreKind.SUNBACK, type, level);
		}

		@Override
		public boolean fireImmune() {
			return true;
		}

		@Override
		protected boolean fights() {
			return this.shut <= 0;
		}

		@Override
		public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
			boolean hurt = super.hurtServer(level, source, this.shut > 0 ? amount * 0.15F : amount);
			if (this.shut > 0) {
				level.playSound(null, this.blockPosition(), SoundEvents.ANVIL_PLACE, SoundSource.HOSTILE, 0.5F, 1.5F);
			} else if (hurt && this.rests <= 0 && this.isAlive()) {
				this.shut = SHUT;
				this.special(true);
				level.playSound(null, this.blockPosition(), SoundEvents.IRON_DOOR_CLOSE, SoundSource.HOSTILE, 1.4F, 0.5F);
			}
			return hurt;
		}

		@Override
		protected void lives(ServerLevel level) {
			if (this.shut <= 0) {
				this.rests--;
				return;
			}
			this.still();
			this.shut--;
			double near = 1.0 - this.shut / (double) SHUT;
			if (this.shut % 4 == 0) {
				level.sendParticles(ParticleTypes.FLAME, this.getX(), this.getY() + 0.7, this.getZ(), 2 + (int) (near * 10), 0.7, 0.2, 0.7, 0.02);
			}
			if (this.shut % 20 == 0) {
				MagicFx.ring(level, this.position().add(0.0, 0.1, 0.0), new Vec3(0.0, 1.0, 0.0), (float) HEAT, 0xFF8420, 18);
				level.playSound(null, this.blockPosition(), SoundEvents.FURNACE_FIRE_CRACKLE, SoundSource.HOSTILE, 2.0F, (float) (0.6 + near));
			}
			if (this.shut == 0) {
				this.special(false);
				this.rests = RESTS;
				MagicFx.blast(level, this.position().add(0.0, 0.6, 0.0), (float) HEAT, 0xFF8420);
				level.playSound(null, this.blockPosition(), SoundEvents.BLAZE_SHOOT, SoundSource.HOSTILE, 1.6F, 0.5F);
				this.bursts(level, this.position(), HEAT, (float) this.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_DAMAGE), 0.9);
				for (LivingEntity near2 : level.getEntitiesOfClass(LivingEntity.class, this.getBoundingBox().inflate(HEAT), e -> !(e instanceof ShoreBeast) && fair(e))) {
					near2.igniteForSeconds(5.0F);
				}
			}
		}
	}

	/** Blind and white, in packs. They hunt by what they hear, and won't come into the light. */
	public static final class Palehound extends ShoreHunter {
		/** How far off they hear somebody walking, running, creeping, or standing still. */
		private static final double WALKS = 22.0, RUNS = 34.0, CREEPS = 5.0, STANDS = 3.0;
		private int howls;

		public Palehound(EntityType<? extends ShoreBeast> type, Level level) {
			super(ShoreKind.PALEHOUND, type, level);
		}

		@Override
		protected boolean sees() {
			return false;
		}

		static double loud(Entity one) {
			Vec3 go = one instanceof Player player ? player.getKnownMovement() : one.getDeltaMovement();
			double pace = go.horizontalDistance();
			return pace < 0.03 ? STANDS : one.isShiftKeyDown() ? CREEPS : one.isSprinting() || pace > 0.24 ? RUNS : WALKS;
		}

		private boolean dark(double x, double z) {
			return ShoreWorld.of(this.level()) != ShoreWorld.HALFDAY || ShoreWorld.day(x) < 0.4;
		}

		@Override
		protected boolean notices(LivingEntity target) {
			return this.distanceTo(target) < loud(target) && this.dark(target.getX(), target.getZ());
		}

		@Override
		public void setTarget(@Nullable LivingEntity target) {
			if (target != null && this.getTarget() == null && this.howls <= 0 && this.level() instanceof ServerLevel level) {
				this.howls = 400;
				level.playSound(null, this.blockPosition(), SoundEvents.WARDEN_AGITATED, SoundSource.HOSTILE, 2.0F, 1.6F);
				for (Palehound other : level.getEntitiesOfClass(Palehound.class, this.getBoundingBox().inflate(28.0), h -> h != this && h.getTarget() == null)) {
					other.howls = 400;
					other.setTarget(target);
				}
			}
			super.setTarget(target);
		}

		@Override
		protected void lives(ServerLevel level) {
			if (this.howls > 0) {
				this.howls--;
				this.special(this.howls > 378);
			}
			LivingEntity target = this.getTarget();
			if (this.tickCount % 20 == 0 && target != null && (!this.dark(target.getX(), target.getZ()) || this.distanceTo(target) > loud(target) + 14.0)) {
				// lost them, or they're standing in the light
				this.setTarget(null);
			}
			if (this.tickCount % 20 == 0 && !this.dark(this.getX(), this.getZ())) {
				this.setTarget(null);
				this.getNavigation().moveTo(this.getX() - 16.0, this.getY(), this.getZ(), 1.2);
			}
		}
	}

	// ================================================================ Twain

	/** A digger with too many hands. It hangs on the land overhead, and lets go when you're under it. */
	public static final class Underling extends ShoreHunter {
		private static final int HANGS = 50;
		private int hangs, dug;

		public Underling(EntityType<? extends ShoreBeast> type, Level level) {
			super(ShoreKind.UNDERLING, type, level);
		}

		/** Up there, over somebody, about to let go. */
		void hang() {
			this.hangs = HANGS;
			this.special(true);
			this.setNoGravity(true);
		}

		@Override
		protected boolean fights() {
			return !this.special();
		}

		@Override
		protected void lives(ServerLevel level) {
			if (!this.special()) {
				return;
			}
			if (this.hangs > 0) {
				this.hangs--;
				this.setDeltaMovement(Vec3.ZERO);
				Player under = this.nearest(200.0);
				if (under != null && this.hangs % 6 == 0) {
					// (crumbs of the other land come down first)
					BlockPos at = new BlockPos(this.getBlockX(), under.getBlockY() + 5, this.getBlockZ());
					level.sendParticles(new net.minecraft.core.particles.BlockParticleOption(ParticleTypes.BLOCK, net.minecraft.world.level.block.Blocks.DIRT.defaultBlockState()), at.getX() + 0.5, at.getY(), at.getZ() + 0.5, 14, 0.5, 0.5, 0.5, 0.0);
					level.playSound(null, at, SoundEvents.ROOTED_DIRT_BREAK, SoundSource.HOSTILE, 1.4F, 0.6F);
				}
				if (this.hangs == 0) {
					this.setNoGravity(false);
				}
				return;
			}
			this.setDeltaMovement(this.getDeltaMovement().x, Math.min(-0.9, this.getDeltaMovement().y), this.getDeltaMovement().z);
			this.dug++;
			if (this.onGround() || this.isInWater() || this.dug > 400) {
				this.special(false);
				level.playSound(null, this.blockPosition(), SoundEvents.MACE_SMASH_GROUND, SoundSource.HOSTILE, 1.2F, 0.8F);
				MagicFx.ring(level, this.position().add(0.0, 0.1, 0.0), new Vec3(0.0, 1.0, 0.0), 3.0F, 0x8A6A50, 12);
				this.bursts(level, this.position(), 2.6, 8.0F, 0.6);
			}
		}
	}

	// ================================================================ Cullet

	/** Glass all over: what you see first is the dark thing inside it. It lies still until you're near, and its sting carries the storm. */
	public static final class Shardback extends ShoreHunter {
		private static final double WAKES = 15.0;
		private int sting = 100;

		public Shardback(EntityType<? extends ShoreBeast> type, Level level) {
			super(ShoreKind.SHARDBACK, type, level);
		}

		@Override
		protected boolean notices(LivingEntity target) {
			return this.distanceTo(target) < WAKES;
		}

		@Override
		protected void lives(ServerLevel level) {
			LivingEntity target = this.getTarget();
			if (this.sting > 0) {
				this.sting--;
			}
			if (target == null || this.sting > 24 || this.sting > 0 && !this.special()) {
				return;
			}
			if (!this.special()) {
				if (this.distanceTo(target) < 5.5) {
					this.sting = 24;
					this.special(true);
					level.playSound(null, this.blockPosition(), SoundEvents.TRIDENT_THUNDER.value(), SoundSource.HOSTILE, 0.5F, 2.0F);
				}
				return;
			}
			this.still();
			level.sendParticles(ParticleTypes.ELECTRIC_SPARK, this.getX(), this.getY() + 2.4, this.getZ(), 4, 0.3, 0.3, 0.3, 0.1);
			if (this.sting == 0) {
				this.special(false);
				this.sting = 130;
				this.strikes();
				Vec3 at = this.position().add(target.position().subtract(this.position()).normalize().scale(2.6));
				MagicFx.bolt(level, this.position().add(0.0, 2.4, 0.0), at, 0.25F, 0xA8F0F8, 8);
				MagicFx.blast(level, at.add(0.0, 0.4, 0.0), 2.4F, 0xA8F0F8);
				level.playSound(null, BlockPos.containing(at), SoundEvents.LIGHTNING_BOLT_IMPACT, SoundSource.HOSTILE, 0.8F, 1.5F);
				this.bursts(level, at, 2.6, (float) this.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_DAMAGE) * 1.4F, 0.7);
			}
		}
	}

	// ================================================================ Longbone

	/** As big as a cow and mostly mouth. It sleeps half under the hide; tread softly. */
	public static final class Gorgetick extends ShoreHunter {
		private static final double WAKES = 7.0, CREEPS = 2.2;

		public Gorgetick(EntityType<? extends ShoreBeast> type, Level level) {
			super(ShoreKind.GORGETICK, type, level);
		}

		/** Asleep. */
		void sleeps() {
			this.special(true);
		}

		@Override
		protected boolean fights() {
			return !this.special();
		}

		@Override
		protected boolean notices(LivingEntity target) {
			return !this.special();
		}

		@Override
		public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
			this.wakes(level);
			return super.hurtServer(level, source, amount);
		}

		private void wakes(ServerLevel level) {
			if (this.special()) {
				this.special(false);
				this.strikes();
				level.playSound(null, this.blockPosition(), SoundEvents.HOGLIN_ANGRY, SoundSource.HOSTILE, 1.6F, 0.6F);
				Shakes.around(level, this.position(), 10.0, 0.4F);
			}
		}

		@Override
		protected void lives(ServerLevel level) {
			if (!this.special()) {
				if (this.getTarget() == null && this.tickCount % 1200 == 0) {
					this.special(true);
				}
				return;
			}
			this.still();
			Player near = this.tickCount % 5 == 0 ? this.nearest(WAKES) : null;
			if (near != null && (!near.isShiftKeyDown() || this.distanceTo(near) < CREEPS)) {
				this.wakes(level);
				this.setTarget(near);
			}
		}

		@Override
		public boolean doHurtTarget(ServerLevel level, Entity target) {
			boolean bit = super.doHurtTarget(level, target);
			if (bit && target instanceof LivingEntity one) {
				// (it doesn't let go at once)
				one.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 30, 3), this);
				this.heal(4.0F);
			}
			return bit;
		}
	}

	/** Pale and blind. They come if you dig, as they'd come to any splinter, and go again when it stops. */
	public static final class Whitecell extends ShoreHunter {
		private static final int STAYS = 1800;

		public Whitecell(EntityType<? extends ShoreBeast> type, Level level) {
			super(ShoreKind.WHITECELL, type, level);
		}

		@Override
		protected boolean sees() {
			return false;
		}

		@Override
		public boolean doHurtTarget(ServerLevel level, Entity target) {
			boolean hurt = super.doHurtTarget(level, target);
			if (hurt && target instanceof LivingEntity one) {
				one.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 80, 0), this);
			}
			return hurt;
		}

		@Override
		protected void lives(ServerLevel level) {
			if (this.tickCount > STAYS && this.getTarget() == null && !this.kept()) {
				level.sendParticles(ParticleTypes.ITEM_SLIME, this.getX(), this.getY() + 0.4, this.getZ(), 12, 0.4, 0.2, 0.4, 0.0);
				this.discard();
			}
		}
	}

	// ================================================================ the Works

	/** A lamp on three legs. What its light finds, everything else there finds. */
	public static final class Lamplegs extends ShoreHunter {
		private static final double SEES = 26.0, CALLS = 48.0, KEEPS = 9.0;
		private int warns;

		public Lamplegs(EntityType<? extends ShoreBeast> type, Level level) {
			super(ShoreKind.LAMPLEGS, type, level);
		}

		/** Only what's in its light: in front of it, in sight. */
		@Override
		protected boolean notices(LivingEntity target) {
			Vec3 to = target.position().subtract(this.position()).normalize();
			return this.distanceTo(target) < SEES && to.dot(this.getViewVector(1.0F)) > 0.55;
		}

		@Override
		protected boolean fights() {
			return false;
		}

		@Override
		protected void lives(ServerLevel level) {
			LivingEntity target = this.getTarget();
			this.special(target != null);
			if (target == null) {
				this.warns = 0;
				return;
			}
			this.getLookControl().setLookAt(target, 40.0F, 40.0F);
			if (this.hasLineOfSight(target) && this.tickCount % 2 == 0) {
				MagicFx.beam(level, this.getEyePosition(), target.position().add(0.0, target.getBbHeight() * 0.5, 0.0), 0.05F, 0xFFCC58, 3);
			}
			if (this.warns++ % 60 == 30) {
				level.playSound(null, this.blockPosition(), SoundEvents.BELL_BLOCK, SoundSource.HOSTILE, 3.0F, 0.6F);
				target.addEffect(new MobEffectInstance(MobEffects.GLOWING, 80, 0, false, false), this);
				for (ShoreBeast other : level.getEntitiesOfClass(ShoreBeast.class, this.getBoundingBox().inflate(CALLS), b -> b.kind().world == ShoreWorld.WORKS && b != this && b.kind().hostile)) {
					other.setTarget(target);
				}
			}
			double off = this.distanceTo(target);
			if (this.tickCount % 10 == 0) {
				Vec3 away = this.position().subtract(target.position()).normalize();
				if (off < KEEPS) {
					this.getNavigation().moveTo(this.getX() + away.x * 8.0, this.getY(), this.getZ() + away.z * 8.0, 1.2);
				} else if (off > KEEPS * 2.0) {
					this.getNavigation().moveTo(target, 1.0);
				}
			}
		}
	}

	/** A walking stamping press that guards the doors. It's slow until it isn't. */
	public static final class Dropforge extends ShoreHunter {
		private static final int WINDS = 26, RESTS = 60;
		private static final double REACH = 4.4, STAMP = 3.4;
		private int winds, rests;
		private boolean hot;
		private Vec3 marked = Vec3.ZERO;

		public Dropforge(EntityType<? extends ShoreBeast> type, Level level) {
			super(ShoreKind.DROPFORGE, type, level);
		}

		/** Its stamp is its only blow: it walks up, and then {@link #lives} has it. */
		@Override
		public boolean doHurtTarget(ServerLevel level, Entity target) {
			return false;
		}

		@Override
		protected boolean fights() {
			return this.winds <= 0;
		}

		@Override
		protected void lives(ServerLevel level) {
			if (!this.hot && this.getHealth() < this.getMaxHealth() * 0.5F) {
				// it isn't, now
				this.hot = true;
				this.special(true);
				var pace = this.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED);
				if (pace != null) {
					pace.setBaseValue(ShoreKind.DROPFORGE.speed * 2.4);
				}
				level.playSound(null, this.blockPosition(), SoundEvents.RAVAGER_ROAR, SoundSource.HOSTILE, 1.6F, 0.5F);
				MagicFx.blast(level, this.position().add(0.0, 1.6, 0.0), 3.0F, 0xFF9428);
			}
			if (this.hot && this.tickCount % 5 == 0) {
				level.sendParticles(ParticleTypes.LARGE_SMOKE, this.getX(), this.getY() + 3.2, this.getZ(), 3, 0.5, 0.1, 0.5, 0.02);
			}
			LivingEntity target = this.getTarget();
			if (this.winds > 0) {
				this.still();
				if (--this.winds == 0) {
					level.playSound(null, BlockPos.containing(this.marked), SoundEvents.ANVIL_LAND, SoundSource.HOSTILE, 1.6F, 0.5F);
					MagicFx.blast(level, this.marked.add(0.0, 0.3, 0.0), (float) STAMP, 0xFFC25C);
					Shakes.around(level, this.marked, 18.0, 0.9F);
					this.bursts(level, this.marked, STAMP, (float) this.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_DAMAGE), 1.1);
					this.rests = this.hot ? RESTS / 2 : RESTS;
				}
				return;
			}
			if (this.rests > 0) {
				this.rests--;
			} else if (target != null && this.distanceTo(target) < REACH) {
				this.marked = this.position().add(target.position().subtract(this.position()).normalize().scale(1.6));
				this.winds = this.hot ? WINDS * 2 / 3 : WINDS;
				// (its hammer goes up as the ring closes)
				this.strikes();
				MagicFx.ring(level, this.marked.add(0.0, 0.1, 0.0), new Vec3(0.0, 1.0, 0.0), (float) STAMP, 0xFF9428, this.winds);
				level.playSound(null, this.blockPosition(), SoundEvents.PISTON_EXTEND, SoundSource.HOSTILE, 1.8F, 0.4F);
			}
		}

		@Override
		protected void addAdditionalSaveData(net.minecraft.world.level.storage.ValueOutput output) {
			super.addAdditionalSaveData(output);
			output.putBoolean("guards", this.kept());
		}
	}
}

package com.jaymospowers.power.nanite.mob;

import java.util.EnumSet;
import com.jaymospowers.power.nanite.NanoDamage;
import com.jaymospowers.power.nanite.NanoSounds;
import com.jaymospowers.power.nanite.seed.SeedPayloads;
import com.jaymospowers.power.nanite.seed.SeedServer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.control.FlyingMoveControl;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomFlyingGoal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.ai.navigation.FlyingPathNavigation;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.pathfinder.PathType;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;
import org.jspecify.annotations.Nullable;

/**
 * A Nanite Swarm: a loose cloud of grey nanite cubes. It never comes into the world on its own: wild ones climb out of a
 * fallen star's crater (see wild.WildNanites, which also hunt, take players and spread through mobs), and the rest
 * come from spawn eggs. A plain one comes at you and picks at you, a little at a time and often. It's hard to hit with arrows (they mostly go through), fire burns it up
 * twice as fast, and water or rain breaks it apart. Some swarms, with nothing to chase, look for a plain mob nearby and
 * sink into it: that one's a nanite mob from then on (see NaniteMobs). It drops a Seed Nanite or two.
 */
public class NaniteSwarm extends Monster {
	/** Is it on someone (the cloud spreads out around them)? */
	private static final EntityDataAccessor<Boolean> SWARMING = SynchedEntityData.defineId(NaniteSwarm.class, EntityDataSerializers.BOOLEAN);

	/** How near its target it spreads out over them, and how much of a hit it takes from the things it's weak or strong against. */
	public static final double SWARMING_NEAR = 2.2;
	public static final float FIRE_HURTS = 2.0F;
	public static final float ARROWS_HURT = 0.5F;
	/** What a splash water bottle does to it (three of its five hearts; the game's own is half a heart for any mob water hurts). */
	public static final float SPLASH_WATER = 6.0F;
	/** On someone, it's this much easier to hit (blocks, all round): swinging at the cloud on you hits it. */
	public static final float PICK_ON_SOMEONE = 0.5F;
	/** How often it bites someone it's on (ticks), and how hard (half a heart). */
	public static final int BITE_EVERY = 10;
	public static final double BITE = 1.0;
	/** About this many swarms look for a mob to sink into. */
	public static final float SEEKERS = 0.35F;
	/** How far a seeker looks for one. */
	public static final double SEEK_RANGE = 12.0;

	/** Does this one look for a mob to sink into? */
	private boolean seeker;
	/** (Drawing: how spread out the cloud is, easing toward on-someone or not; and a tick ago.) */
	private float spread;
	private float spreadBefore;

	public NaniteSwarm(final EntityType<? extends NaniteSwarm> type, final Level level) {
		super(type, level);
		this.moveControl = new FlyingMoveControl(this, 20, true);
		this.setNoGravity(true);
		this.setPathfindingMalus(PathType.WATER, -1.0F);
		this.setPathfindingMalus(PathType.WATER_BORDER, 16.0F);
		this.setPathfindingMalus(PathType.LAVA, -1.0F);
		this.setPathfindingMalus(PathType.FIRE, -1.0F);
		this.setPathfindingMalus(PathType.FIRE_IN_NEIGHBOR, 8.0F);
		this.xpReward = 3;
		this.seeker = this.getRandom().nextFloat() < SEEKERS;
	}

	public static AttributeSupplier.Builder createAttributes() {
		return Monster.createMonsterAttributes()
			.add(Attributes.MAX_HEALTH, 10.0)
			.add(Attributes.FLYING_SPEED, 0.6)
			.add(Attributes.MOVEMENT_SPEED, 0.3)
			.add(Attributes.ATTACK_DAMAGE, BITE)
			.add(Attributes.FOLLOW_RANGE, 24.0);
	}

	/** Where one may be put (by a spawner, say): in the dark, as any monster. Never on its own (Andy's picks s1). */
	public static boolean canSpawn(final EntityType<NaniteSwarm> type, final ServerLevelAccessor level, final EntitySpawnReason reason, final BlockPos pos,
		final RandomSource random) {
		if (!Monster.checkMonsterSpawnRules(type, level, reason, pos, random)) {
			return false;
		}
		return reason != EntitySpawnReason.NATURAL; // (never on its own: wild nanites only fall from the sky)
	}

	@Override
	protected void defineSynchedData(final SynchedEntityData.Builder builder) {
		super.defineSynchedData(builder);
		builder.define(SWARMING, false);
	}

	/** Is it on someone (both sides)? */
	public boolean swarming() {
		return this.entityData.get(SWARMING);
	}

	public boolean seeker() {
		return this.seeker;
	}

	public void setSeeker(final boolean seeker) {
		this.seeker = seeker;
	}

	@Override
	protected PathNavigation createNavigation(final Level level) {
		final FlyingPathNavigation navigation = new FlyingPathNavigation(this, level);
		navigation.setCanOpenDoors(false);
		navigation.setCanFloat(true);
		return navigation;
	}

	@Override
	protected void registerGoals() {
		this.goalSelector.addGoal(0, new WildHuntGoal(this));
		this.goalSelector.addGoal(1, new BiteGoal(this));
		this.goalSelector.addGoal(3, new SinkIntoGoal(this));
		this.goalSelector.addGoal(6, new WaterAvoidingRandomFlyingGoal(this, 0.8) {
			@Override
			public boolean canUse() {
				// (a silver one stays where it fell, waiting to be found)
				return com.jaymospowers.power.nanite.wild.WildNanites.strain(NaniteSwarm.this) != com.jaymospowers.power.nanite.wild.WildStrain.SILVER && super.canUse();
			}
		});
		this.goalSelector.addGoal(7, new LookAtPlayerGoal(this, Player.class, 8.0F));
		this.goalSelector.addGoal(8, new RandomLookAroundGoal(this));
		this.targetSelector.addGoal(1, new HurtByTargetGoal(this).setAlertOthers());
		// (a wild one doesn't pick at players: it hunts them to take them, see WildHuntGoal)
		this.targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, Player.class, true, (target, level) -> !com.jaymospowers.power.nanite.wild.WildNanites.wild(this)));
	}

	@Override
	public boolean removeWhenFarAway(final double distance) {
		return !com.jaymospowers.power.nanite.wild.WildNanites.wild(this) && super.removeWhenFarAway(distance);
	}

	@Override
	public void tick() {
		super.tick();
		if (this.level().isClientSide()) {
			this.spreadBefore = this.spread;
			this.spread += ((this.swarming() ? 1.0F : 0.0F) - this.spread) * 0.18F;
		}
	}

	/** How spread out the cloud is to draw (0 a tight cloud, 1 all over someone). */
	public float spread(final float partialTicks) {
		return this.spreadBefore + (this.spread - this.spreadBefore) * partialTicks;
	}

	@Override
	public void aiStep() {
		super.aiStep();
		if (this.level() instanceof ServerLevel) {
			final LivingEntity target = this.getTarget();
			this.entityData.set(SWARMING, target != null && target.isAlive() && this.distanceTo(target) < SWARMING_NEAR);
		}
	}

	/** (Tests: how many bites swarms have taken.) */
	public static int bites;

	/** It picks at what it's on: little bites (its own kind of damage, with its own death message). */
	@Override
	public boolean doHurtTarget(final ServerLevel level, final Entity target) {
		final float damage = (float) this.getAttributeValue(Attributes.ATTACK_DAMAGE);
		final boolean hurt = target.hurtServer(level, NanoDamage.of(level, NanoDamage.NANITE_SWARM, this, this), damage);
		bites++;
		if (hurt) {
			this.setLastHurtMob(target);
			level.playSound(null, target.getX(), target.getY() + target.getBbHeight() * 0.5, target.getZ(), NanoSounds.NANITE_SWARM_STING, SoundSource.HOSTILE,
				0.6F, 1.3F + this.getRandom().nextFloat() * 0.3F);
		}
		return hurt;
	}

	@Override
	public boolean hurtServer(final ServerLevel level, final DamageSource source, final float amount) {
		float hurt = amount;
		if (source.is(DamageTypeTags.IS_FIRE)) {
			hurt *= FIRE_HURTS; // (the nanites burn up)
		} else if (source.is(DamageTypeTags.IS_PROJECTILE)) {
			hurt *= ARROWS_HURT; // (most of it goes through)
		} else if (splashedWithWater(source)) {
			hurt = SPLASH_WATER; // (water breaks it apart)
		}
		return super.hurtServer(level, source, hurt);
	}

	/** Is this a splash water bottle landing on it? */
	private static boolean splashedWithWater(final DamageSource source) {
		if (!(source.getDirectEntity() instanceof net.minecraft.world.entity.projectile.throwableitemprojectile.AbstractThrownPotion potion)) {
			return false;
		}
		final net.minecraft.world.item.alchemy.PotionContents contents = potion.getItem().get(net.minecraft.core.component.DataComponents.POTION_CONTENTS);
		return contents != null && contents.is(net.minecraft.world.item.alchemy.Potions.WATER);
	}

	/** On someone, swinging at the cloud round them hits it (it isn't just the little lump in the middle). */
	@Override
	public float getPickRadius() {
		return this.swarming() ? PICK_ON_SOMEONE : super.getPickRadius();
	}

	/** Water and rain break it apart (the way they hurt a blaze or an enderman). */
	@Override
	public boolean isSensitiveToWater() {
		return true;
	}

	@Override
	public boolean causeFallDamage(final double fallDistance, final float multiplier, final DamageSource source) {
		return false;
	}

	@Override
	protected void playStepSound(final BlockPos pos, final BlockState state) {
	}

	@Override
	protected @Nullable SoundEvent getAmbientSound() {
		return NanoSounds.NANITE_SWARM_AMBIENT;
	}

	@Override
	protected SoundEvent getHurtSound(final DamageSource source) {
		return NanoSounds.NANITE_SWARM_HURT;
	}

	@Override
	protected SoundEvent getDeathSound() {
		return NanoSounds.NANITE_SWARM_DEATH;
	}

	@Override
	protected float getSoundVolume() {
		return 0.6F;
	}

	@Override
	public int getAmbientSoundInterval() {
		return 100;
	}

	/** A Seed Nanite or two (more with Looting). */
	@Override
	protected void dropCustomDeathLoot(final ServerLevel level, final DamageSource source, final boolean recentlyHit) {
		super.dropCustomDeathLoot(level, source, recentlyHit);
		int looting = 0;
		if (source.getEntity() instanceof LivingEntity killer) {
			looting = net.minecraft.world.item.enchantment.EnchantmentHelper.getEnchantmentLevel(level.registryAccess()
				.lookupOrThrow(net.minecraft.core.registries.Registries.ENCHANTMENT).getOrThrow(net.minecraft.world.item.enchantment.Enchantments.LOOTING), killer);
		}
		this.spawnAtLocation(level, new ItemStack(com.jaymospowers.power.nanite.item.NanoItems.SEED_NANITES, 1 + this.getRandom().nextInt(2 + looting)));
	}

	@Override
	protected void addAdditionalSaveData(final ValueOutput output) {
		super.addAdditionalSaveData(output);
		output.putBoolean("Seeker", this.seeker);
	}

	@Override
	protected void readAdditionalSaveData(final ValueInput input) {
		super.readAdditionalSaveData(input);
		this.seeker = input.getBooleanOr("Seeker", this.seeker);
	}

	/** Can a swarm sink into this one? (Plain, alive, not a boss nor the warden, not someone's pet, not another swarm.) */
	public static boolean hostFor(final Mob mob) {
		return mob.isAlive() && !mob.isRemoved() && !NaniteMobs.is(mob) && NaniteMobs.canBe(mob)
			&& !(mob instanceof OwnableEntity pet && pet.getOwnerReference() != null);
	}

	/** It sinks into that mob: the mob's a nanite mob now, and whole again; the swarm's gone into it. */
	public void sinkInto(final ServerLevel level, final Mob host) {
		NaniteMobs.set(host, true);
		// (a wild one's strain goes with it: the mob pulses with it, and passes it on)
		com.jaymospowers.power.nanite.wild.WildNanites.setStrain(host, com.jaymospowers.power.nanite.wild.WildNanites.strain(this));
		host.setHealth(host.getMaxHealth());
		SeedServer.effect(level, BlockPos.containing(host.getBoundingBox().getCenter()), SeedPayloads.Effect.NANITEBALL_HIT, 0);
		level.playSound(null, host.getX(), host.getY(), host.getZ(), NanoSounds.GATHER, SoundSource.HOSTILE, 0.8F, 0.8F);
		this.discard();
	}

	/**
	 * A wild one hunts (see wild.WildNanites): it goes for a rival symbiote first (biting it, as any swarm bites), then for
	 * whoever its strain is after, all the way across the land if it has to, and pours into them when it gets there (a
	 * player) or sinks into it (a mob). A silver one only takes whoever finds it.
	 */
	static final class WildHuntGoal extends Goal {
		/** Farther than this (blocks), it flies straight over the land toward them instead of finding its way. */
		private static final double CROSS_COUNTRY = 24.0;
		private final NaniteSwarm swarm;
		private @Nullable LivingEntity prey;
		private int lookAgain;
		private int pathIn;

		WildHuntGoal(final NaniteSwarm swarm) {
			this.swarm = swarm;
			this.setFlags(EnumSet.of(Goal.Flag.MOVE, Goal.Flag.LOOK));
		}

		@Override
		public boolean canUse() {
			if (!(this.swarm.level() instanceof ServerLevel level) || this.swarm.getTarget() != null || --this.lookAgain > 0) {
				return false;
			}
			final com.jaymospowers.power.nanite.wild.WildStrain strain = com.jaymospowers.power.nanite.wild.WildNanites.strain(this.swarm);
			if (strain == null) {
				return false;
			}
			this.lookAgain = 20;
			if (strain == com.jaymospowers.power.nanite.wild.WildStrain.SILVER) {
				final net.minecraft.server.level.ServerPlayer finder = com.jaymospowers.power.nanite.wild.WildNanites.finder(level, this.swarm);
				if (finder != null) {
					com.jaymospowers.power.nanite.wild.WildNanites.take(level, this.swarm, finder);
				}
				return false;
			}
			final LivingEntity rival = com.jaymospowers.power.nanite.wild.WildRivals.rival(level, this.swarm);
			if (rival != null) {
				this.swarm.setTarget(rival);
				return false;
			}
			this.prey = com.jaymospowers.power.nanite.wild.WildNanites.prey(level, this.swarm);
			return this.prey != null;
		}

		private boolean stillAfter(final @Nullable LivingEntity prey) {
			if (prey == null || !prey.isAlive() || prey.isRemoved() || prey.level() != this.swarm.level() || this.swarm.getTarget() != null) {
				return false;
			}
			return prey instanceof Player player ? com.jaymospowers.power.nanite.wild.WildNanites.takeable(player) : prey instanceof Mob mob && hostFor(mob);
		}

		@Override
		public boolean canContinueToUse() {
			return this.stillAfter(this.prey) && this.swarm.distanceToSqr(this.prey) < (com.jaymospowers.power.nanite.wild.WildNanites.HUNT_RANGE + 16.0) * (com.jaymospowers.power.nanite.wild.WildNanites.HUNT_RANGE + 16.0);
		}

		@Override
		public void start() {
			this.pathIn = 0;
		}

		@Override
		public void stop() {
			this.prey = null;
			this.swarm.getNavigation().stop();
		}

		@Override
		public boolean requiresUpdateEveryTick() {
			return true;
		}

		@Override
		public void tick() {
			final LivingEntity prey = this.prey;
			if (prey == null || !(this.swarm.level() instanceof ServerLevel level)) {
				return;
			}
			this.swarm.getLookControl().setLookAt(prey, 30.0F, 30.0F);
			if (this.swarm.getBoundingBox().inflate(0.4).intersects(prey.getBoundingBox())
				|| this.swarm.distanceTo(prey) < com.jaymospowers.power.nanite.wild.WildNanites.TAKE_REACH) {
				if (prey instanceof net.minecraft.server.level.ServerPlayer player) {
					com.jaymospowers.power.nanite.wild.WildNanites.take(level, this.swarm, player);
				} else if (prey instanceof Mob mob) {
					this.swarm.sinkInto(level, mob);
				}
				this.prey = null;
				return;
			}
			final double distance = this.swarm.distanceTo(prey);
			if (distance > CROSS_COUNTRY) {
				// straight on, a little over the ground (or over them, whichever is higher)
				final net.minecraft.world.phys.Vec3 way = prey.position().subtract(this.swarm.position()).multiply(1.0, 0.0, 1.0).normalize();
				final double x = this.swarm.getX() + way.x * 12.0;
				final double z = this.swarm.getZ() + way.z * 12.0;
				final int ground = level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, (int) Math.floor(x), (int) Math.floor(z));
				this.swarm.getMoveControl().setWantedPosition(x, Math.max(ground + 3.0, prey.getY() + 2.0), z, 1.4);
			} else if (--this.pathIn <= 0) {
				this.pathIn = 5;
				this.swarm.getNavigation().moveTo(prey.getX(), prey.getY() + prey.getBbHeight() * 0.4, prey.getZ(), 1.4);
			}
		}
	}

	/** It goes for the middle of what it's after and bites it every so often while it's on it. */
	static final class BiteGoal extends Goal {
		private final NaniteSwarm swarm;
		private int biteIn;
		private int pathIn;

		BiteGoal(final NaniteSwarm swarm) {
			this.swarm = swarm;
			this.setFlags(EnumSet.of(Goal.Flag.MOVE, Goal.Flag.LOOK));
		}

		private boolean after(final @Nullable LivingEntity target) {
			return target != null && target.isAlive() && net.minecraft.world.entity.EntitySelector.NO_CREATIVE_OR_SPECTATOR.test(target);
		}

		@Override
		public boolean canUse() {
			return this.after(this.swarm.getTarget());
		}

		@Override
		public boolean canContinueToUse() {
			return this.after(this.swarm.getTarget());
		}

		@Override
		public void start() {
			this.pathIn = 0;
		}

		@Override
		public void stop() {
			this.swarm.getNavigation().stop();
		}

		@Override
		public boolean requiresUpdateEveryTick() {
			return true;
		}

		@Override
		public void tick() {
			final LivingEntity target = this.swarm.getTarget();
			if (target == null) {
				return;
			}
			this.swarm.getLookControl().setLookAt(target, 30.0F, 30.0F);
			if (--this.pathIn <= 0) {
				this.pathIn = 4 + this.swarm.getRandom().nextInt(4);
				this.swarm.getNavigation().moveTo(target.getX(), target.getY() + target.getBbHeight() * 0.35, target.getZ(), 1.3);
			}
			if (this.biteIn > 0) {
				this.biteIn--;
			} else if (this.swarm.getBoundingBox().inflate(0.4).intersects(target.getBoundingBox()) && this.swarm.getSensing().hasLineOfSight(target)
				&& this.swarm.level() instanceof ServerLevel level) {
				this.biteIn = BITE_EVERY;
				this.swarm.doHurtTarget(level, target);
			}
		}
	}

	/** A seeker with nothing to chase finds a plain mob near and flies into it. */
	static final class SinkIntoGoal extends Goal {
		private final NaniteSwarm swarm;
		private @Nullable Mob host;
		private int lookAgain;

		SinkIntoGoal(final NaniteSwarm swarm) {
			this.swarm = swarm;
			this.setFlags(EnumSet.of(Goal.Flag.MOVE, Goal.Flag.LOOK));
		}

		@Override
		public boolean canUse() {
			final com.jaymospowers.power.nanite.wild.WildStrain strain = com.jaymospowers.power.nanite.wild.WildNanites.strain(this.swarm);
			// (every wild one looks for a mob once it has no one to take; a silver one never does: it waits to be found)
			if (!this.swarm.seeker && strain == null || strain == com.jaymospowers.power.nanite.wild.WildStrain.SILVER || this.swarm.getTarget() != null || --this.lookAgain > 0) {
				return false;
			}
			this.lookAgain = 40 + this.swarm.getRandom().nextInt(40);
			Mob nearest = null;
			double best = SEEK_RANGE * SEEK_RANGE;
			for (Mob mob : this.swarm.level().getEntitiesOfClass(Mob.class, this.swarm.getBoundingBox().inflate(SEEK_RANGE),
				m -> m != this.swarm && hostFor(m) && this.swarm.hasLineOfSight(m))) {
				final double distance = this.swarm.distanceToSqr(mob);
				if (distance < best) {
					best = distance;
					nearest = mob;
				}
			}
			this.host = nearest;
			return nearest != null;
		}

		@Override
		public boolean canContinueToUse() {
			return this.host != null && hostFor(this.host) && this.swarm.getTarget() == null && this.swarm.distanceToSqr(this.host) < 20.0 * 20.0;
		}

		@Override
		public void start() {
			this.moveOn();
		}

		@Override
		public void stop() {
			this.host = null;
			this.swarm.getNavigation().stop();
		}

		@Override
		public boolean requiresUpdateEveryTick() {
			return true;
		}

		@Override
		public void tick() {
			final Mob host = this.host;
			if (host == null) {
				return;
			}
			this.swarm.getLookControl().setLookAt(host);
			if (this.swarm.getBoundingBox().inflate(0.35).intersects(host.getBoundingBox())) {
				if (this.swarm.level() instanceof ServerLevel level) {
					this.swarm.sinkInto(level, host);
				}
				this.host = null;
				return;
			}
			if (this.swarm.getNavigation().isDone() || this.swarm.tickCount % 10 == 0) {
				this.moveOn();
			}
		}

		private void moveOn() {
			if (this.host != null) {
				this.swarm.getNavigation().moveTo(this.host.getX(), this.host.getY() + this.host.getBbHeight() * 0.5, this.host.getZ(), 1.2);
			}
		}
	}
}

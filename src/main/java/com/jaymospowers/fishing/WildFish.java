package com.jaymospowers.fishing;

import java.util.EnumSet;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.animal.fish.AbstractSchoolingFish;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Track C: one of our fish, of whichever {@link Species} its entity type is ({@link FishSpecies#of}). A real fish in the
 * water (Andy: "they have to ACTUALLY be there"), so the living things rules hold:
 * <ul>
 * <li><b>sympathy</b>: it keeps to its own depth (a tench grubs on the bottom, a herring shoal near the top), schools as its
 * kind does, and its own weight, drawn on the size curve when it hatches, is the weight you land it at and how big you see
 * it swim;</li>
 * <li><b>feedback loops</b>: a hungry predator hunts smaller fish ({@link Hunt}), eats them, and is fed and lazy for a
 * while ({@link #FED_TICKS}): where predators are hunting the water boils and fish feed harder
 * ({@link FishSchools#frenzy}), and a fed one hardly looks at a lure;</li>
 * <li><b>stewardship</b>: a fish put back ({@link CatchRelease}) is the same fish, its weight kept, and grows on.</li>
 * </ul>
 * One water's legend ({@link FishLegends}) is a fish of this class too, only far bigger, wary, and never despawning.
 */
public class WildFish extends AbstractSchoolingFish {
	/** A predator that has eaten is fed for this long (ticks), and won't hunt or chase lures much. */
	static final int FED_TICKS = 3600;
	/** A hungry predator looks for prey this far off (blocks), prey at most this share of its weight. */
	static final double HUNT_RANGE = 8.0;
	static final float PREY_SHARE = 0.3F;
	/** How fast it chases (navigation speed). */
	static final double CHASE_SPEED = 1.6;
	/** A fish keeping to the top or bottom drifts back toward it this hard (blocks per tick). */
	static final double DEPTH_PULL = 0.012;
	/** A released fish grows this much heavier each day it lives on (a share of its weight). */
	static final float GROWTH_PER_DAY = 0.01F;
	/** A shark pup grows faster each day until it reaches adult weight. */
	static final float PUP_GROWTH_PER_DAY = 0.08F;
	/** Shark breeding: love duration and cooldown (ticks), and mate search radius (blocks). */
	static final int LOVE_TICKS = 600, BREED_COOLDOWN = 6000;
	static final double MATE_RANGE = 12.0;

	private static final EntityDataAccessor<Float> WEIGHT = SynchedEntityData.defineId(WildFish.class, EntityDataSerializers.FLOAT);
	private static final EntityDataAccessor<Boolean> LEGEND = SynchedEntityData.defineId(WildFish.class, EntityDataSerializers.BOOLEAN);
	private static final EntityDataAccessor<Boolean> PUP = SynchedEntityData.defineId(WildFish.class, EntityDataSerializers.BOOLEAN);

	private long fedUntil;
	private long bornDay = -1;
	private long loveUntil;
	private long breedCooldownUntil;
	private String legendName = "";
	private boolean released;

	public WildFish(EntityType<? extends WildFish> type, Level level) {
		super(type, level);
	}

	public Species species() {
		Species sp = FishSpecies.of(getType());
		return sp == null ? Species.OTHER : sp;
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder entityData) {
		super.defineSynchedData(entityData);
		entityData.define(WEIGHT, 0.0F);
		entityData.define(LEGEND, false);
		entityData.define(PUP, false);
	}

	@Override
	protected void registerGoals() {
		super.registerGoals();
		this.goalSelector.addGoal(2, new SharkBite(this));
		this.goalSelector.addGoal(3, new Hunt(this));
		this.targetSelector.addGoal(1, new HurtByTargetGoal(this));
	}

	/** Its weight in kg (drawn the first time it's asked for). */
	public float weight() {
		float kg = this.entityData.get(WEIGHT);
		if (kg <= 0.0F && !level().isClientSide()) {
			kg = FishCatch.deeper(species().rollKg(getRandom(), false), FishCatch.depth(level(), blockPosition()), species().kgMax);
			setWeight(kg);
		}
		return Math.max(0.01F, kg);
	}

	public void setWeight(float kg) {
		this.entityData.set(WEIGHT, kg);
		if (isPup() && kg >= adultThreshold(species())) {
			this.entityData.set(PUP, false);
		}
		AttributeInstance scale = getAttribute(Attributes.SCALE);
		if (scale != null) {
			scale.setBaseValue(species().scaleFor(kg));
		}
	}

	/** Starting weight (kg) of a newly born shark pup of {@code sp}. */
	public static float pupWeight(Species sp) {
		return Math.max(0.5F, Math.round(sp.kgMin * 0.15F * 10.0F) / 10.0F);
	}

	/** Weight (kg) at which a shark pup becomes a full-grown shark and can no longer be bucketed. */
	public static float adultThreshold(Species sp) {
		return Math.max(1.0F, sp.kgMin * 0.6F);
	}

	public boolean isPup() {
		return this.entityData.get(PUP);
	}

	/** Marks this shark as a newly born pup: small, bucketable, persistent, and growing each day. */
	public void makePup(ServerLevel level) {
		restorePup(level, pupWeight(species()));
	}

	/** Restores a shark pup with an exact saved weight (e.g. released from a {@link SharkPupBucketItem}). */
	public void restorePup(ServerLevel level, float kg) {
		this.entityData.set(PUP, kg < adultThreshold(species()));
		this.released = true;
		this.bornDay = level.getOverworldClockTime() / 24000L;
		setPersistenceRequired();
		setWeight(kg);
	}

	/** Advances growth by {@code days} in-game days (used by daily ticking and tests). */
	public void growDays(long days) {
		if (days <= 0) {
			return;
		}
		float rate = isPup() ? PUP_GROWTH_PER_DAY : GROWTH_PER_DAY;
		float grown = weight() * (float) Math.pow(1.0 + rate, days);
		setWeight(Math.min(species().kgMax * 1.2F, grown));
	}

	public boolean legend() {
		return this.entityData.get(LEGEND);
	}

	public String legendName() {
		return legendName;
	}

	/**
	 * Make this one its water's legend: named and huge. It isn't saved with the chunk: the water remembers it
	 * ({@link FishLegends}), and it comes up again when someone fishes there.
	 */
	public void makeLegend(String name, float kg) {
		this.legendName = name;
		this.entityData.set(LEGEND, true);
		setWeight(kg);
	}

	@Override
	public boolean shouldBeSaved() {
		return !legend() && super.shouldBeSaved();
	}

	/** It was caught and put back. */
	public void markReleased() {
		this.released = true;
		setPersistenceRequired();
	}

	public boolean released() {
		return released;
	}

	public boolean hungry() {
		return !species().predator() || level().getGameTime() >= fedUntil;
	}

	/** How keen it is on bait just now, beyond its kind's hours and seasons: a fed predator barely looks; a legend is wary. */
	public float appetite() {
		float f = 1.0F;
		if (species().predator()) {
			f *= hungry() ? 1.4F : 0.4F;
		}
		if (legend()) {
			f *= FishLegends.WARY;
		}
		return f;
	}

	@Override
	public boolean removeWhenFarAway(double distSqr) {
		return !legend() && !released && super.removeWhenFarAway(distSqr);
	}

	@Override
	public int getMaxSchoolSize() {
		return Math.max(1, species().schoolMax * 2);
	}

	@Override
	public boolean canBeFollowed() {
		return species().schoolMax > 1 && super.canBeFollowed();
	}

	@Override
	public boolean isFollower() {
		return species().schoolMax > 1 && super.isFollower();
	}

	@Override
	public void aiStep() {
		super.aiStep();
		if (legend() && level() instanceof ServerLevel server && tickCount % 100 == 0
			&& server.getNearestPlayer(this, FishLegends.STAY_RANGE) == null) {
			// nobody about: the old giant goes back down where no one sees it
			discard();
			return;
		}
		if (level() instanceof ServerLevel server && isInWater() && getTarget() == null) {
			weight();
			keepDepth(server);
			if ((released || isPup()) && bornDay >= 0 && tickCount % 1200 == 0) {
				// a released fish or shark pup grows on
				long day = server.getOverworldClockTime() / 24000L;
				if (day > bornDay) {
					growDays(day - bornDay);
					bornDay = day;
				}
			}
		}
	}

	/** Bottom fish drift down to the bed, surface fish up to the top. */
	private void keepDepth(ServerLevel level) {
		BlockPos at = blockPosition();
		switch (species().depth) {
			case BOTTOM -> {
				if (level.getFluidState(at.below()).is(FluidTags.WATER) && level.getFluidState(at.below(2)).is(FluidTags.WATER)) {
					addDeltaMovement(new net.minecraft.world.phys.Vec3(0.0, -DEPTH_PULL, 0.0));
				}
			}
			case SURFACE -> {
				if (level.getFluidState(at.above(2)).is(FluidTags.WATER)) {
					addDeltaMovement(new net.minecraft.world.phys.Vec3(0.0, DEPTH_PULL, 0.0));
				}
			}
			default -> {
			}
		}
	}

	private static boolean isFishBucket(ItemStack stack) {
		return stack.is(Items.COD_BUCKET) || stack.is(Items.SALMON_BUCKET)
			|| stack.is(Items.TROPICAL_FISH_BUCKET) || stack.is(Items.PUFFERFISH_BUCKET);
	}

	/**
	 * Shark pups can be scooped into a {@link SharkPupBucketItem} with a water bucket (preserving species and weight).
	 * Adult sharks fed a fish bucket enter love mode and breed a pup with a nearby mate of the same species.
	 */
	@Override
	protected InteractionResult mobInteract(Player player, InteractionHand hand) {
		ItemStack held = player.getItemInHand(hand);
		if (isPup() && held.is(Items.WATER_BUCKET)) {
			if (level() instanceof ServerLevel server) {
				ItemStack bucket = SharkPupBucketItem.of(this);
				server.playSound(null, blockPosition(), SoundEvents.BUCKET_FILL_FISH, SoundSource.NEUTRAL, 1.0F, 1.0F);
				if (!player.getAbilities().instabuild) {
					player.setItemInHand(hand, bucket);
				} else if (!player.getInventory().add(bucket)) {
					player.spawnAtLocation(server, bucket);
				}
				discard();
			}
			return InteractionResult.SUCCESS;
		}
		if (species().sharkish() && !isPup() && isFishBucket(held)) {
			if (level() instanceof ServerLevel server) {
				long now = server.getGameTime();
				if (now < breedCooldownUntil || now < loveUntil) {
					return InteractionResult.PASS;
				}
				this.loveUntil = now + LOVE_TICKS;
				server.sendParticles(ParticleTypes.HEART, getX(), getY() + getBbHeight(), getZ(), 5, 0.4, 0.3, 0.4, 0.02);
				if (!player.getAbilities().instabuild) {
					player.setItemInHand(hand, new ItemStack(Items.WATER_BUCKET));
				}
				tryBreedShark(server, now);
			}
			return InteractionResult.SUCCESS;
		}
		return InteractionResult.PASS;
	}

	private void tryBreedShark(ServerLevel server, long now) {
		List<WildFish> mates = server.getEntitiesOfClass(WildFish.class, getBoundingBox().inflate(MATE_RANGE),
			other -> other != this && other.isAlive() && other.getType() == getType()
				&& !other.isPup() && other.loveUntil > now && now >= other.breedCooldownUntil);
		if (mates.isEmpty()) {
			return;
		}
		WildFish mate = mates.get(0);
		this.loveUntil = 0L;
		mate.loveUntil = 0L;
		this.breedCooldownUntil = now + BREED_COOLDOWN;
		mate.breedCooldownUntil = now + BREED_COOLDOWN;
		EntityType<?> type = getType();
		if (type.create(server, net.minecraft.world.entity.EntitySpawnReason.BREEDING) instanceof WildFish pup) {
			Vec3 mid = position().lerp(mate.position(), 0.5);
			pup.snapTo(mid.x, mid.y, mid.z, getRandom().nextFloat() * 360.0F, 0.0F);
			pup.makePup(server);
			server.addFreshEntity(pup);
			server.sendParticles(ParticleTypes.HEART, mid.x, mid.y + 0.5, mid.z, 10, 0.5, 0.4, 0.5, 0.05);
		}
	}

	@Override
	public ItemStack getBucketItemStack() {
		return isPup() ? SharkPupBucketItem.of(this) : new ItemStack(Items.WATER_BUCKET);
	}

	@Override
	protected void addAdditionalSaveData(ValueOutput output) {
		super.addAdditionalSaveData(output);
		output.putFloat("Weight", this.entityData.get(WEIGHT));
		output.putBoolean("Legend", legend());
		output.putBoolean("Pup", isPup());
		output.putString("LegendName", legendName);
		output.putBoolean("Released", released);
		output.putLong("FedUntil", fedUntil);
		output.putLong("BornDay", bornDay);
		output.putLong("BreedCooldown", breedCooldownUntil);
	}

	@Override
	protected void readAdditionalSaveData(ValueInput input) {
		super.readAdditionalSaveData(input);
		this.entityData.set(PUP, input.getBooleanOr("Pup", false));
		float kg = input.getFloatOr("Weight", 0.0F);
		if (kg > 0.0F) {
			setWeight(kg);
		}
		this.entityData.set(LEGEND, input.getBooleanOr("Legend", false));
		legendName = input.getStringOr("LegendName", "");
		released = input.getBooleanOr("Released", false);
		fedUntil = input.getLongOr("FedUntil", 0L);
		bornDay = input.getLongOr("BornDay", -1L);
		breedCooldownUntil = input.getLongOr("BreedCooldown", 0L);
	}

	void setBornDay(long day) {
		this.bornDay = day;
	}

	@Override
	protected SoundEvent getAmbientSound() {
		return SoundEvents.COD_AMBIENT;
	}

	@Override
	protected SoundEvent getDeathSound() {
		return SoundEvents.COD_DEATH;
	}

	@Override
	protected SoundEvent getHurtSound(DamageSource source) {
		return SoundEvents.COD_HURT;
	}

	@Override
	protected SoundEvent getFlopSound() {
		return SoundEvents.COD_FLOP;
	}

	/** Prey for {@code hunter}: a smaller fish of another kind (ours, vanilla or a skipjack), free and in the water. */
	static boolean prey(WildFish hunter, LivingEntity e) {
		if (e == hunter || !e.isAlive() || !e.isInWater() || FishingReal.onLine(e)) {
			return false;
		}
		int kind = FishBites.kindOf(e);
		if (kind < 0 || kind == hunter.species().kind()) {
			return false;
		}
		Species sp = Species.of(kind);
		if (sp == null || sp == Species.JELLYFISH || sp.walker()) {
			return false;
		}
		float preyKg = e instanceof WildFish w ? w.weight() : sp.usualKg();
		return preyKg <= hunter.weight() * PREY_SHARE && !(e instanceof WildFish w && w.legend());
	}

	/** A hungry predator's hunt: chase a smaller fish, catch it, eat it, and be fed for a while. */
	static final class Hunt extends Goal {
		private final WildFish fish;
		private @Nullable LivingEntity prey;
		private int chased;

		Hunt(WildFish fish) {
			this.fish = fish;
			setFlags(EnumSet.of(Goal.Flag.MOVE));
		}

		@Override
		public boolean canUse() {
			if (!fish.species().predator() || !fish.hungry() || !fish.isInWater() || fish.getRandom().nextInt(40) != 0
				|| FishingReal.onLine(fish)) {
				return false;
			}
			List<LivingEntity> near = fish.level().getEntitiesOfClass(LivingEntity.class, fish.getBoundingBox().inflate(HUNT_RANGE),
				e -> prey(fish, e));
			if (near.isEmpty()) {
				return false;
			}
			prey = near.get(fish.getRandom().nextInt(near.size()));
			return true;
		}

		@Override
		public boolean canContinueToUse() {
			return prey != null && prey.isAlive() && prey.isInWater() && chased < 200 && fish.distanceTo(prey) < HUNT_RANGE * 2
				&& !FishingReal.onLine(fish);
		}

		@Override
		public void start() {
			chased = 0;
		}

		@Override
		public void stop() {
			prey = null;
		}

		@Override
		public void tick() {
			if (prey == null) {
				return;
			}
			chased++;
			fish.getNavigation().moveTo(prey, CHASE_SPEED);
			if (fish.level() instanceof ServerLevel level) {
				if (chased % 20 == 0) {
					// the shoal scatters at the top: a boil the angler can see
					FishSchools.frenzy(level, fish.blockPosition());
					level.sendParticles(ParticleTypes.SPLASH, prey.getX(), prey.getY() + 0.5, prey.getZ(), 6, 0.4, 0.1, 0.4, 0.1);
				}
				if (fish.distanceTo(prey) < 0.9 + fish.getBbWidth() / 2) {
					level.sendParticles(ParticleTypes.BUBBLE, prey.getX(), prey.getY(), prey.getZ(), 10, 0.2, 0.2, 0.2, 0.05);
					level.playSound(null, prey.getX(), prey.getY(), prey.getZ(), SoundEvents.GENERIC_EAT.value(), SoundSource.NEUTRAL, 0.4F, 1.4F);
					prey.discard();
					fish.fedUntil = level.getGameTime() + FED_TICKS;
					prey = null;
				}
			}
		}
	}

	/** Big sharks bite their combat target (from self-defense or Kingdoms' BloodScent), then peel off briefly before returning. */
	static final class SharkBite extends Goal {
		private final WildFish shark;
		private int retreatTicks;
		private int biteCooldown;

		SharkBite(WildFish shark) {
			this.shark = shark;
			setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
		}

		@Override
		public boolean canUse() {
			LivingEntity target = shark.getTarget();
			return shark.species().sharkish() && shark.species().big() && !shark.isPup()
				&& target != null && target.isAlive() && target.isInWater() && shark.isInWater()
				&& !FishingReal.onLine(shark);
		}

		@Override
		public boolean canContinueToUse() {
			return canUse() && shark.distanceToSqr(shark.getTarget()) <= 40.0 * 40.0;
		}

		@Override
		public void stop() {
			retreatTicks = 0;
			biteCooldown = 0;
		}

		@Override
		public void tick() {
			LivingEntity target = shark.getTarget();
			if (target == null) {
				return;
			}
			if (biteCooldown > 0) {
				biteCooldown--;
			}
			if (retreatTicks > 0) {
				retreatTicks--;
				if (retreatTicks == 39) {
					Vec3 away = shark.position().subtract(target.position());
					away = away.lengthSqr() < 1.0E-4 ? new Vec3(1.0, 0.0, 0.0) : away.normalize();
					Vec3 dest = shark.position().add(away.scale(8.0));
					shark.getNavigation().moveTo(dest.x, dest.y, dest.z, CHASE_SPEED);
				}
				return;
			}
			shark.getLookControl().setLookAt(target, 30.0F, 30.0F);
			shark.getNavigation().moveTo(target, CHASE_SPEED);
			double reach = 1.2 + shark.getBbWidth() * 0.6 + target.getBbWidth() * 0.5;
			if (biteCooldown <= 0 && shark.distanceToSqr(target) <= reach * reach && shark.level() instanceof ServerLevel server) {
				if (shark.doHurtTarget(server, target)) {
					server.playSound(null, shark.blockPosition(), SoundEvents.GENERIC_EAT.value(), SoundSource.HOSTILE, 1.0F, 0.65F);
					biteCooldown = 25;
					retreatTicks = 40;
				}
			}
		}
	}
}

package com.jaymoskingdoms.primal;

import com.jaymoskingdoms.world.animals.ShyDeer;
import java.util.EnumSet;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.AnimationState;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.SpawnGroupData;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.BreedGoal;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.FollowParentGoal;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.PanicGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.TemptGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LevelEvent;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.jspecify.annotations.Nullable;

/**
 * One of Primal's four deer ({@link DeerBreed}; Primal is MIT, see licenses/primal-MIT.txt). It lives by the pack's shy deer
 * rules ({@link ShyDeer}: who it runs from, whom it trusts, crops, homes) and joins the autumn rut; its own ways are grazing
 * (and growing its antlers back by it), looking up to listen, keeping with its herd, and its antlers
 * ({@link DeerAntlers}: about half carry a pair, any musk deer none). Apples breed it; a golden apple grows its antlers back
 * at once.
 */
public class BreedDeer extends Animal {
	/** Primal's numbers: health, pace, the step it takes without a jump and the fall it shrugs off (blocks). */
	static final double HEALTH = 15.0, SPEED = 0.24, STEP = 1.0, SAFE_FALL = 8.0;
	static final float ANTLERED = 0.5F, YOUNG = 0.25F;
	/** How long it grazes and looks up (ticks), when in grazing the bite comes, and how often (one in so many ticks) it starts. */
	static final int EAT_TICKS = 41, BITE_AT = 35, LOOK_TICKS = 41, GRAZE_ODDS = 260, REGROW_ODDS = 120, LOOK_ODDS = 400;
	/** A deer this far from the nearest of its herd (blocks, seen within the second) drifts back to it. */
	static final double HERD_FAR = 9.0, HERD_SIGHT = 28.0;
	private static final byte EVENT_EAT = 64, EVENT_LOOK = 65, EVENT_GROWN = 66, EVENT_SNAP = 67;

	private static final EntityDataAccessor<Boolean> LEAPING = SynchedEntityData.defineId(BreedDeer.class, EntityDataSerializers.BOOLEAN);
	private static final EntityDataAccessor<Boolean> LEFT = SynchedEntityData.defineId(BreedDeer.class, EntityDataSerializers.BOOLEAN);
	private static final EntityDataAccessor<Boolean> RIGHT = SynchedEntityData.defineId(BreedDeer.class, EntityDataSerializers.BOOLEAN);

	public final DeerBreed breed;
	/** One that grows antlers (a stag, or a reindeer that carries them): lost ones come back. */
	private boolean stag;

	/** (Client) its moves. */
	public final AnimationState eatAnim = new AnimationState(), lookAnim = new AnimationState(), leapAnim = new AnimationState();

	public BreedDeer(EntityType<? extends BreedDeer> type, Level level, DeerBreed breed) {
		super(type, level);
		this.breed = breed;
	}

	public static AttributeSupplier.Builder createAttributes(DeerBreed breed) {
		return createAnimalAttributes().add(Attributes.MAX_HEALTH, Math.round(HEALTH * breed.size)).add(Attributes.MOVEMENT_SPEED, SPEED)
			.add(Attributes.STEP_HEIGHT, STEP).add(Attributes.SAFE_FALL_DISTANCE, SAFE_FALL).add(Attributes.SCALE, breed.size);
	}

	/** Where one may come into the world: in the light, on turf or whatever its woods and hills have underfoot. */
	static boolean mayStand(EntityType<? extends BreedDeer> type, LevelAccessor level, EntitySpawnReason reason, BlockPos pos, RandomSource random) {
		BlockState ground = level.getBlockState(pos.below());
		return (ground.is(BlockTags.ANIMALS_SPAWNABLE_ON) || ground.is(Blocks.PODZOL) || ground.is(Blocks.COARSE_DIRT) || ground.is(Blocks.GRAVEL)
			|| ground.is(Blocks.SNOW_BLOCK)) && (EntitySpawnReason.ignoresLightRequirements(reason) || isBrightEnoughToSpawn(level, pos));
	}

	@Override
	protected void registerGoals() {
		this.goalSelector.addGoal(0, new FloatGoal(this));
		this.goalSelector.addGoal(1, new PanicGoal(this, 2.0));
		this.goalSelector.addGoal(2, new BreedGoal(this, 1.0));
		this.goalSelector.addGoal(3, new TemptGoal(this, 1.1, stack -> stack.is(Items.APPLE) || stack.is(Items.GOLDEN_APPLE), false));
		this.goalSelector.addGoal(4, new FollowParentGoal(this, 1.15));
		this.goalSelector.addGoal(5, new Still(EVENT_EAT));
		this.goalSelector.addGoal(6, new KeepWithHerd());
		this.goalSelector.addGoal(6, new Still(EVENT_LOOK));
		this.goalSelector.addGoal(7, new WaterAvoidingRandomStrollGoal(this, 0.9));
		this.goalSelector.addGoal(8, new LookAtPlayerGoal(this, Player.class, 10.0F));
		this.goalSelector.addGoal(9, new RandomLookAroundGoal(this));
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
		super.defineSynchedData(builder);
		builder.define(LEAPING, false);
		builder.define(LEFT, false);
		builder.define(RIGHT, false);
	}

	@Override
	public @Nullable SpawnGroupData finalizeSpawn(ServerLevelAccessor level, DifficultyInstance difficulty, EntitySpawnReason reason,
		@Nullable SpawnGroupData groupData) {
		this.grows(this.random.nextFloat() < ANTLERED);
		return super.finalizeSpawn(level, difficulty, reason, groupData == null ? new AgeableMob.AgeableMobGroupData(YOUNG) : groupData);
	}

	// ---- antlers -------------------------------------------------------------------------------------------------------

	/** Sets whether it's one that grows antlers, and gives it a full pair if so. */
	private void grows(boolean stag) {
		this.stag = stag && this.breed.antlered;
		this.setAntlers(this.stag, this.stag);
	}

	public boolean stag() {
		return this.stag;
	}

	public boolean leftAntler() {
		return this.entityData.get(LEFT);
	}

	public boolean rightAntler() {
		return this.entityData.get(RIGHT);
	}

	void setAntlers(boolean left, boolean right) {
		this.entityData.set(LEFT, left);
		this.entityData.set(RIGHT, right);
	}

	/** Whether it can go head to head with a rival: grown, with both antlers. */
	public boolean canClash() {
		return !this.isBaby() && this.leftAntler() && this.rightAntler();
	}

	/** An antler snaps off or falls: {@code left} or the right one. False if it hadn't one there. */
	boolean loseAntler(boolean left) {
		if (!(left ? this.leftAntler() : this.rightAntler())) {
			return false;
		}
		this.setAntlers(!left && this.leftAntler(), left && this.rightAntler());
		return true;
	}

	void snapped() {
		this.level().broadcastEntityEvent(this, EVENT_SNAP);
	}

	private boolean regrowing() {
		return this.stag && !this.isBaby() && !(this.leftAntler() && this.rightAntler()) && !DeerAntlers.shedding(this.level());
	}

	// ---- the day -------------------------------------------------------------------------------------------------------

	public boolean leaping() {
		return this.entityData.get(LEAPING);
	}

	void setLeaping(boolean leaping) {
		this.entityData.set(LEAPING, leaping);
	}

	@Override
	protected void customServerAiStep(ServerLevel level) {
		super.customServerAiStep(level);
		boolean run = ShyDeer.running(this) && !this.isInWater();
		if (run != this.isSprinting()) {
			this.setSprinting(run);
		}
	}

	@Override
	public void tick() {
		super.tick();
		if (this.level().isClientSide()) {
			this.leapAnim.animateWhen(this.leaping(), this.tickCount);
		}
	}

	@Override
	public void handleEntityEvent(byte id) {
		switch (id) {
			case EVENT_EAT -> this.eatAnim.start(this.tickCount);
			case EVENT_LOOK -> this.lookAnim.start(this.tickCount);
			case EVENT_GROWN -> this.burst(ParticleTypes.HAPPY_VILLAGER, 0.9);
			case EVENT_SNAP -> this.burst(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.BONE_BLOCK.defaultBlockState()), 1.0);
			default -> super.handleEntityEvent(id);
		}
	}

	private void burst(ParticleOptions particle, double high) {
		for (int i = 0; i < 12; i++) {
			this.level().addParticle(particle, this.getRandomX(0.8), this.getY() + this.getBbHeight() * (high - 0.15 + this.random.nextDouble() * 0.3),
				this.getRandomZ(0.8), 0.0, 0.05, 0.0);
		}
	}

	/** Grazing, or its head up to listen: it stands still for it. Grazing on turf grows lost antlers back (the turf goes to dirt). */
	private final class Still extends Goal {
		private final byte what;
		private int left;

		Still(byte what) {
			this.what = what;
			this.setFlags(EnumSet.of(Goal.Flag.MOVE, Goal.Flag.LOOK));
		}

		private boolean calm() {
			BreedDeer deer = BreedDeer.this;
			return deer.onGround() && !ShyDeer.running(deer) && !ShyDeer.watching(deer) && deer.getTarget() == null;
		}

		private boolean turf() {
			return BreedDeer.this.level().getBlockState(BreedDeer.this.getOnPos()).is(Blocks.GRASS_BLOCK);
		}

		@Override
		public boolean canUse() {
			BreedDeer deer = BreedDeer.this;
			int odds = this.what == EVENT_LOOK ? LOOK_ODDS : deer.regrowing() ? REGROW_ODDS : GRAZE_ODDS;
			return deer.getRandom().nextInt(this.adjustedTickDelay(odds)) == 0 && deer.getNavigation().isDone() && this.calm()
				&& (this.what == EVENT_LOOK || this.turf());
		}

		@Override
		public boolean canContinueToUse() {
			return this.left > 0 && this.calm();
		}

		@Override
		public boolean requiresUpdateEveryTick() {
			return true;
		}

		@Override
		public void start() {
			this.left = this.what == EVENT_LOOK ? LOOK_TICKS : EAT_TICKS;
			BreedDeer.this.getNavigation().stop();
			BreedDeer.this.level().broadcastEntityEvent(BreedDeer.this, this.what);
		}

		@Override
		public void tick() {
			this.left--;
			BreedDeer deer = BreedDeer.this;
			if (this.what != EVENT_EAT || this.left != EAT_TICKS - BITE_AT || !(deer.level() instanceof ServerLevel level)) {
				return;
			}
			deer.playEatingSound();
			deer.heal(1.0F);
			if (!deer.regrowing()) {
				return;
			}
			BlockPos turf = deer.getOnPos();
			if (this.turf() && level.getGameRules().get(GameRules.MOB_GRIEFING)) {
				level.levelEvent(LevelEvent.PARTICLES_DESTROY_BLOCK, turf, Block.getId(Blocks.GRASS_BLOCK.defaultBlockState()));
				level.setBlock(turf, Blocks.DIRT.defaultBlockState(), Block.UPDATE_CLIENTS);
			}
			// (one at a time: the left, then the right on another day's grazing)
			deer.setAntlers(true, deer.leftAntler() || deer.rightAntler());
			level.broadcastEntityEvent(deer, EVENT_GROWN);
		}
	}

	/** One that has wandered off walks back to the nearest of its own kind. */
	private final class KeepWithHerd extends Goal {
		private @Nullable BreedDeer mate;

		KeepWithHerd() {
			this.setFlags(EnumSet.of(Goal.Flag.MOVE));
		}

		@Override
		public boolean canUse() {
			BreedDeer deer = BreedDeer.this;
			if (deer.getRandom().nextInt(this.adjustedTickDelay(200)) != 0 || ShyDeer.running(deer)) {
				return false;
			}
			List<BreedDeer> herd = deer.level().getEntitiesOfClass(BreedDeer.class, deer.getBoundingBox().inflate(HERD_SIGHT, 8.0, HERD_SIGHT),
				o -> o != deer && o.getType() == deer.getType() && o.isAlive());
			this.mate = null;
			double near = Double.MAX_VALUE;
			for (BreedDeer o : herd) {
				double d = o.distanceToSqr(deer);
				if (d < near) {
					near = d;
					this.mate = o;
				}
			}
			return this.mate != null && near > HERD_FAR * HERD_FAR;
		}

		@Override
		public boolean canContinueToUse() {
			return this.mate != null && this.mate.isAlive() && !BreedDeer.this.getNavigation().isDone() && !BreedDeer.this.closerThan(this.mate, 4.0);
		}

		@Override
		public void start() {
			if (this.mate != null) {
				BreedDeer.this.getNavigation().moveTo(this.mate, 1.0);
			}
		}
	}

	// ---- people and young ---------------------------------------------------------------------------------------------

	@Override
	public InteractionResult mobInteract(Player player, InteractionHand hand) {
		ItemStack stack = player.getItemInHand(hand);
		if (stack.is(Items.GOLDEN_APPLE) && this.breed.antlered && !this.isBaby() && !(this.leftAntler() && this.rightAntler())) {
			if (this.level() instanceof ServerLevel level) {
				stack.consume(1, player);
				this.grows(true);
				ShyDeer.trust(this);
				level.broadcastEntityEvent(this, EVENT_GROWN);
				this.playEatingSound();
			}
			return InteractionResult.SUCCESS;
		}
		return super.mobInteract(player, hand);
	}

	@Override
	public boolean isFood(ItemStack stack) {
		return stack.is(Items.APPLE);
	}

	@Override
	public @Nullable AgeableMob getBreedOffspring(ServerLevel level, AgeableMob partner) {
		if (!(this.getType().create(level, EntitySpawnReason.BREEDING) instanceof BreedDeer fawn)) {
			return null;
		}
		fawn.grows(this.random.nextFloat() < ANTLERED);
		if (ShyDeer.trusts(this) && partner instanceof BreedDeer other && ShyDeer.trusts(other)) {
			ShyDeer.trust(fawn);
		}
		return fawn;
	}

	@Override
	protected void addAdditionalSaveData(ValueOutput output) {
		super.addAdditionalSaveData(output);
		output.putBoolean("stag", this.stag);
		output.putBoolean("left_antler", this.leftAntler());
		output.putBoolean("right_antler", this.rightAntler());
	}

	@Override
	protected void readAdditionalSaveData(ValueInput input) {
		super.readAdditionalSaveData(input);
		this.stag = input.getBooleanOr("stag", false);
		this.setAntlers(input.getBooleanOr("left_antler", false), input.getBooleanOr("right_antler", false));
	}

	/** Its leather is its loot table's; its meat is Naturalist's venison (mutton without it), and it leaves the antlers it wore. */
	@Override
	protected void dropCustomDeathLoot(ServerLevel level, DamageSource source, boolean byPlayer) {
		super.dropCustomDeathLoot(level, source, byPlayer);
		if (this.isBaby()) {
			return;
		}
		boolean cooked = this.isOnFire();
		Item meat = BuiltInRegistries.ITEM.getOptional(Identifier.fromNamespaceAndPath("naturalist", cooked ? "cooked_venison" : "venison"))
			.orElse(cooked ? Items.COOKED_MUTTON : Items.MUTTON);
		this.spawnAtLocation(level, new ItemStack(meat, 1 + this.random.nextInt(2)));
		int antlers = (this.leftAntler() ? 1 : 0) + (this.rightAntler() ? 1 : 0);
		if (antlers > 0) {
			this.spawnAtLocation(level, new ItemStack(PrimalDeer.antler(this.breed), antlers));
		}
	}

	// ---- its voice -----------------------------------------------------------------------------------------------------

	@Override
	protected SoundEvent getAmbientSound() {
		return PrimalDeer.IDLE;
	}

	@Override
	protected SoundEvent getHurtSound(DamageSource source) {
		return PrimalDeer.HURT;
	}

	@Override
	protected SoundEvent getDeathSound() {
		return PrimalDeer.DEATH;
	}

	@Override
	protected void playEatingSound() {
		this.playSound(PrimalDeer.EAT, 0.8F, this.getVoicePitch());
	}

	@Override
	public float getVoicePitch() {
		return super.getVoicePitch() * this.breed.voice;
	}

	@Override
	public int getAmbientSoundInterval() {
		return 400;
	}
}

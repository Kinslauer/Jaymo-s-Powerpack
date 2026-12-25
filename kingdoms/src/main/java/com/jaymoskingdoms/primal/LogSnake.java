package com.jaymoskingdoms.primal;

import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.wild.FedPredators;
import com.jaymoskingdoms.wild.SnakeWays;
import java.util.EnumSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.ItemTags;
import net.minecraft.tags.TagKey;
import net.minecraft.util.ProblemReporter;
import net.minecraft.util.RandomSource;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.AnimationState;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityProcessor;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.SpawnGroupData;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.control.MoveControl;
import net.minecraft.world.entity.ai.goal.BreedGoal;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.FollowOwnerGoal;
import net.minecraft.world.entity.ai.goal.FollowParentGoal;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.goal.PanicGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.RandomStrollGoal;
import net.minecraft.world.entity.ai.goal.SitWhenOrderedToGoal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.ai.goal.target.OwnerHurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.OwnerHurtTargetGoal;
import net.minecraft.world.entity.animal.fox.Fox;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUtils;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Primal's snake (MIT, see licenses/primal-MIT.txt), in eleven colours by the land. On open ground it lies down and slithers,
 * bending as it goes; near a stranger it rears, and bites only if they stay or come closer. Music holds it
 * ({@link SnakeWays}), and only then does it take a rabbit from a hand and grow tame. It sleeps the day, or the rain, in a
 * hollow log.
 */
public class LogSnake extends TamableAnimal {
	/** Primal's numbers: health, pace, bite and the step it takes. */
	static final double HEALTH = 20.0, SPEED = 0.20, BITE = 3.0, STEP = 1.0;
	static final float WIDE = 0.9375F, TALL = 0.75F, LOW = 0.3125F, YOUNG_WIDE = 0.5F;
	/** It hurries this much faster after somebody or behind its owner. */
	static final double HURRY = 1.8;
	/** A stranger this near makes it rear; at the closer, or having stayed that long (ticks), they're bitten. It lets go of one so far off (blocks). */
	static final double WARY = 4.0, TOO_NEAR = 2.0, LETS_GO = 6.0;
	static final int PATIENCE = 60;
	/** It stays up this long after something stopped it slithering (ticks), and turns this much at most a tick, lying down (degrees). */
	static final int UP_AGAIN = 10;
	static final float TURN = 12.0F;
	/** Its tongue, a bottle of venom, a skin, a log left behind and climbing up its owner (ticks). */
	static final int FLICK_LEAST = 60, FLICK_MORE = 140, REFILL = 600, SHEDS = 1200, OUT_FOR = 600, CLIMB = 10, DOWN_FOR = 60;
	static final int TAME_ODDS = 5;
	/** A fox's bite is this much worse. */
	static final float FOX = 6.0F;
	private static final TagKey<EntityType<?>> PREY = TagKey.create(Registries.ENTITY_TYPE, JaymosKingdoms.id("log_snake_prey")),
		PEOPLE = TagKey.create(Registries.ENTITY_TYPE, JaymosKingdoms.id("kind/people")), PREDATORS = TagKey.create(Registries.ENTITY_TYPE, JaymosKingdoms.id("predators"));
	private static final byte EVENT_FLICK = 64, EVENT_EAT = 65, EVENT_BITE = 66;

	private static final int SLITHERING = 1, REARED = 2, DANCING = 4, SHEDDING = 8;
	private static final EntityDataAccessor<Byte> LOOKS = SynchedEntityData.defineId(LogSnake.class, EntityDataSerializers.BYTE);
	private static final EntityDataAccessor<Integer> COLOUR = SynchedEntityData.defineId(LogSnake.class, EntityDataSerializers.INT);
	/** The colour of its marks, or -1. */
	private static final EntityDataAccessor<Integer> DYE = SynchedEntityData.defineId(LogSnake.class, EntityDataSerializers.INT);

	/** (Client) its moves. */
	public final AnimationState idle = new AnimationState(), flick = new AnimationState(), eat = new AnimationState(), bite = new AnimationState(),
		dance = new AnimationState(), sit = new AnimationState(), lie = new AnimationState(), rise = new AnimationState();
	private boolean wasLow;

	private SnakeVenom venom = SnakeVenom.POISON;
	private int upFor, flickIn = FLICK_LEAST, sheds, patience, touching;
	/** Till when (game time) its venom is spent, it leaves logs be, and it stays off its owner. */
	private long refilled, logsFrom, climbsFrom;
	/** It has just come out of a log or off a neck, and belongs where that was. */
	private boolean justOut;
	/** The stranger it bites for coming too near. */
	private @Nullable LivingEntity stranger;

	public LogSnake(EntityType<? extends LogSnake> type, Level level) {
		super(type, level);
		this.getNavigation().setCanFloat(true);
		this.moveControl = new Bends(this);
	}

	public static AttributeSupplier.Builder createAttributes() {
		return createAnimalAttributes().add(Attributes.MAX_HEALTH, HEALTH).add(Attributes.MOVEMENT_SPEED, SPEED).add(Attributes.ATTACK_DAMAGE, BITE)
			.add(Attributes.STEP_HEIGHT, STEP).add(Attributes.SAFE_FALL_DISTANCE, 8.0);
	}

	@Override
	protected void registerGoals() {
		this.goalSelector.addGoal(0, new FloatGoal(this));
		this.goalSelector.addGoal(1, new PanicGoal(this, HURRY) {
			@Override
			protected boolean shouldPanic() {
				return LogSnake.this.isOnFire() || LogSnake.this.isBaby() && super.shouldPanic();
			}
		});
		this.goalSelector.addGoal(2, new SitWhenOrderedToGoal(this));
		this.goalSelector.addGoal(3, new MeleeAttackGoal(this, HURRY, true) {
			@Override
			public boolean canUse() {
				return !LogSnake.this.isBaby() && super.canUse();
			}
		});
		this.goalSelector.addGoal(4, new ToLog());
		this.goalSelector.addGoal(5, new FollowOwnerGoal(this, HURRY, 6.0F, 2.0F));
		this.goalSelector.addGoal(6, new BreedGoal(this, 1.0));
		this.goalSelector.addGoal(7, new FollowParentGoal(this, 1.1));
		this.goalSelector.addGoal(8, new RandomStrollGoal(this, 1.0, 80));
		this.goalSelector.addGoal(9, new LookAtPlayerGoal(this, Player.class, 8.0F));
		this.goalSelector.addGoal(10, new RandomLookAroundGoal(this));
		this.targetSelector.addGoal(1, new OwnerHurtByTargetGoal(this));
		this.targetSelector.addGoal(2, new OwnerHurtTargetGoal(this));
		this.targetSelector.addGoal(3, new HurtByTargetGoal(this));
		this.targetSelector.addGoal(4, new NearestAttackableTargetGoal<>(this, LivingEntity.class, 20, true, false, (prey, level) -> prey.is(PREY)) {
			@Override
			public boolean canUse() {
				return !LogSnake.this.isTame() && !LogSnake.this.isBaby() && !FedPredators.fed(LogSnake.this) && super.canUse();
			}
		});
	}

	// ---- its looks -------------------------------------------------------------------------------------------------------

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
		super.defineSynchedData(builder);
		builder.define(LOOKS, (byte) 0);
		builder.define(COLOUR, 0);
		builder.define(DYE, -1);
	}

	private boolean looks(int what) {
		return (this.entityData.get(LOOKS) & what) != 0;
	}

	private void looks(int what, boolean on) {
		byte now = this.entityData.get(LOOKS);
		this.entityData.set(LOOKS, (byte) (on ? now | what : now & ~what));
	}

	public boolean slithering() {
		return this.looks(SLITHERING);
	}

	/** Whether it's reared up at somebody. */
	public boolean reared() {
		return this.looks(REARED);
	}

	public boolean dancing() {
		return this.looks(DANCING);
	}

	public boolean shedding() {
		return this.looks(SHEDDING);
	}

	public SnakeColour colour() {
		return SnakeColour.of(this.entityData.get(COLOUR));
	}

	void colour(SnakeColour colour) {
		this.entityData.set(COLOUR, colour.ordinal());
	}

	public NeckSnake.Look look() {
		return new NeckSnake.Look(this.colour(), this.entityData.get(DYE), this.isBaby(), this.shedding());
	}

	/** The colour of its marks, or -1. */
	public int marks() {
		return this.entityData.get(DYE);
	}

	/** It's of the country {@code home}, and has a venom of its own. */
	void born(Holder<Biome> home, RandomSource random) {
		this.colour(SnakeColour.of(home));
		this.venom = SnakeVenom.values()[random.nextInt(SnakeVenom.values().length)];
	}

	@Override
	public @Nullable SpawnGroupData finalizeSpawn(ServerLevelAccessor level, DifficultyInstance difficulty, EntitySpawnReason reason, @Nullable SpawnGroupData group) {
		this.born(level.getBiome(this.blockPosition()), level.getRandom());
		return super.finalizeSpawn(level, difficulty, reason, group);
	}

	/** Whether it lies flat. */
	private boolean low() {
		return this.slithering() || this.isInSittingPose();
	}

	@Override
	protected EntityDimensions getDefaultDimensions(Pose pose) {
		return this.low() ? EntityDimensions.scalable(this.isBaby() ? YOUNG_WIDE : WIDE, LOW).withEyeHeight(0.25F) : super.getDefaultDimensions(pose);
	}

	@Override
	public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
		if (LOOKS.equals(key) || DATA_FLAGS_ID.equals(key)) {
			this.refreshDimensions();
		}
		super.onSyncedDataUpdated(key);
	}

	@Override
	public void handleEntityEvent(byte id) {
		switch (id) {
			case EVENT_FLICK -> this.flick.start(this.tickCount);
			case EVENT_EAT -> this.eat.start(this.tickCount);
			case EVENT_BITE -> this.bite.start(this.tickCount);
			default -> super.handleEntityEvent(id);
		}
	}

	@Override
	public void tick() {
		super.tick();
		if (this.level().isClientSide()) {
			boolean low = this.slithering(), sits = this.isInSittingPose();
			this.idle.animateWhen(!low && !sits && !this.dancing(), this.tickCount);
			this.sit.animateWhen(sits, this.tickCount);
			this.dance.animateWhen(this.dancing(), this.tickCount);
			if (low != this.wasLow) {
				this.wasLow = low;
				(low ? this.rise : this.lie).stop();
				if (!sits) {
					(low ? this.lie : this.rise).start(this.tickCount);
				}
			}
		}
	}

	@Override
	protected @Nullable SoundEvent getAmbientSound() {
		return PrimalSnake.IDLE;
	}

	@Override
	protected SoundEvent getHurtSound(DamageSource source) {
		return PrimalSnake.HURT;
	}

	@Override
	protected SoundEvent getDeathSound() {
		return PrimalSnake.DEATH;
	}

	@Override
	protected void playEatingSound() {
		this.playSound(PrimalSnake.EAT, 1.0F, this.getVoicePitch());
		this.level().broadcastEntityEvent(this, EVENT_EAT);
	}

	// ---- how it goes -----------------------------------------------------------------------------------------------------

	/** Lying down it can't turn on the spot: it goes round in a bend. */
	private static final class Bends extends MoveControl<LogSnake> {
		Bends(LogSnake snake) {
			super(snake);
		}

		@Override
		protected float rotlerp(float from, float to, float most) {
			return super.rotlerp(from, to, this.mob.slithering() ? Math.min(most, TURN) : most);
		}
	}

	private boolean slithers() {
		if (this.isInWater()) {
			return !this.horizontalCollision;
		}
		return this.onGround() && !this.horizontalCollision && !this.reared() && this.getTarget() == null && this.getNavigation().isInProgress()
			&& this.flat(this.blockPosition()) && Direction.Plane.HORIZONTAL.stream().allMatch(d -> this.flat(this.blockPosition().relative(d)));
	}

	/** Whether there's floor at {@code at}, and nothing standing on it. */
	private boolean flat(BlockPos at) {
		BlockState there = this.level().getBlockState(at);
		return there.getCollisionShape(this.level(), at).isEmpty() && !this.level().getBlockState(at.below()).getCollisionShape(this.level(), at.below()).isEmpty();
	}

	/** It swims like it slithers. */
	@Override
	public void travel(Vec3 input) {
		if (this.isEffectiveAi() && this.isInWater()) {
			this.moveRelative(this.getSpeed() * 0.5F, input);
			this.move(MoverType.SELF, this.getDeltaMovement());
			this.setDeltaMovement(this.getDeltaMovement().scale(0.9));
			return;
		}
		super.travel(input);
	}

	@Override
	protected void customServerAiStep(ServerLevel level) {
		super.customServerAiStep(level);
		this.justOut = false;
		if (this.slithers()) {
			this.upFor = Math.max(0, this.upFor - 1);
		} else {
			this.upFor = UP_AGAIN;
		}
		this.looks(SLITHERING, this.upFor == 0);
		this.looks(DANCING, SnakeWays.swaying(this));
		if (--this.flickIn <= 0) {
			this.flickIn = FLICK_LEAST + this.random.nextInt(FLICK_MORE);
			if (!this.dancing()) {
				level.broadcastEntityEvent(this, EVENT_FLICK);
			}
		}
		if (this.shedding() && ++this.sheds >= SHEDS) {
			this.shed(level);
		}
		if ((this.tickCount + this.getId()) % 5 == 0) {
			this.wary(level);
		}
		this.climb(level);
	}

	// ---- strangers -------------------------------------------------------------------------------------------------------

	/** (Every 5 ticks) it rears at a stranger, and in the end bites them; one who backs off is let go. */
	private void wary(ServerLevel level) {
		if (this.isTame() || this.isBaby() || this.dancing()) {
			this.looks(REARED, false);
			this.patience = 0;
			this.stranger = null;
			return;
		}
		if (this.stranger != null && this.getTarget() == this.stranger && this.distanceToSqr(this.stranger) > LETS_GO * LETS_GO) {
			this.setTarget(null);
			this.stranger = null;
		}
		LivingEntity near = level.getNearestEntity(level.getEntitiesOfClass(LivingEntity.class, this.getBoundingBox().inflate(WARY, 2.0, WARY), this::strange),
			net.minecraft.world.entity.ai.targeting.TargetingConditions.forCombat().range(WARY), this, this.getX(), this.getY(), this.getZ());
		this.looks(REARED, near != null);
		if (near == null) {
			this.patience = 0;
			return;
		}
		if (this.getTarget() != null) {
			return;
		}
		this.getNavigation().stop();
		this.getLookControl().setLookAt(near, 30.0F, 30.0F);
		this.patience += 5;
		if (this.patience >= PATIENCE || this.distanceToSqr(near) < TOO_NEAR * TOO_NEAR) {
			this.patience = 0;
			this.stranger = near;
			this.setTarget(near);
		}
	}

	private boolean strange(LivingEntity e) {
		return e != this && !(e instanceof LogSnake) && (e.is(PEOPLE) || e.is(PREDATORS));
	}

	@Override
	public boolean doHurtTarget(ServerLevel level, Entity whom) {
		level.broadcastEntityEvent(this, EVENT_BITE);
		boolean hurt = super.doHurtTarget(level, whom);
		if (hurt && whom instanceof LivingEntity living) {
			living.addEffect(this.venom.bite(), this);
		}
		if (whom == this.stranger) {
			// (one bite is enough)
			this.stranger = null;
			this.setTarget(null);
		}
		return hurt;
	}

	@Override
	public boolean hurtServer(ServerLevel level, DamageSource source, float damage) {
		return super.hurtServer(level, source, source.getEntity() instanceof Fox ? damage * FOX : damage);
	}

	@Override
	public boolean wantsToAttack(LivingEntity target, LivingEntity owner) {
		return EagleBond.strikes(this, owner, target);
	}

	// ---- hands on it -----------------------------------------------------------------------------------------------------

	@Override
	public boolean isFood(ItemStack stack) {
		return stack.is(Items.FERMENTED_SPIDER_EYE);
	}

	static boolean meat(ItemStack stack) {
		return stack.is(Items.RABBIT) || stack.is(Items.CHICKEN);
	}

	@Override
	public InteractionResult mobInteract(Player player, InteractionHand hand) {
		ItemStack held = player.getItemInHand(hand);
		boolean mine = this.isTame() && this.isOwnedBy(player);
		if (!(this.level() instanceof ServerLevel level)) {
			// (the server says; from here it only has to look as if something's done)
			boolean does = mine && (held.isEmpty() || held.get(DataComponents.DYE) != null || held.is(Items.WATER_BUCKET) || held.is(ItemTags.EGGS))
				|| held.is(Items.RABBIT) || held.is(Items.GLASS_BOTTLE) || held.is(Items.SHEARS) && this.shedding() || this.isFood(held);
			return does ? InteractionResult.SUCCESS : InteractionResult.PASS;
		}
		DyeColor dye = held.get(DataComponents.DYE);
		if (mine && dye != null && this.marks() != dye.getId()) {
			held.consume(1, player);
			this.entityData.set(DYE, dye.getId());
			this.playSound(SoundEvents.DYE_USE, 1.0F, 1.0F);
			return InteractionResult.SUCCESS;
		}
		if (mine && held.is(Items.WATER_BUCKET) && this.marks() >= 0) {
			this.entityData.set(DYE, -1);
			this.playSound(SoundEvents.BUCKET_EMPTY, 0.7F, 1.2F);
			return InteractionResult.SUCCESS;
		}
		if (held.is(Items.GLASS_BOTTLE) && !this.isBaby() && level.getGameTime() >= this.refilled && this.getTarget() == null) {
			ItemStack full = new ItemStack(Items.POTION);
			full.set(DataComponents.POTION_CONTENTS, new PotionContents(this.venom.bottled));
			player.setItemInHand(hand, ItemUtils.createFilledResult(held, player, full));
			this.playSound(SoundEvents.BOTTLE_FILL, 1.0F, 1.0F);
			this.refilled = level.getGameTime() + REFILL;
			return InteractionResult.SUCCESS;
		}
		if (this.shedding() && held.is(Items.SHEARS) && (mine || !this.isTame())) {
			held.hurtAndBreak(1, player, hand);
			this.shed(level);
			return InteractionResult.SUCCESS;
		}
		if (mine && held.is(ItemTags.EGGS) && !this.shedding()) {
			held.consume(1, player);
			this.playEatingSound();
			this.sheds = 0;
			this.looks(SHEDDING, true);
			return InteractionResult.SUCCESS;
		}
		if (!this.isTame() && held.is(Items.RABBIT) && this.dancing()) {
			held.consume(1, player);
			this.playEatingSound();
			boolean won = this.random.nextInt(TAME_ODDS) == 0;
			if (won) {
				this.tame(player);
				this.setTarget(null);
				this.getNavigation().stop();
			}
			level.broadcastEntityEvent(this, won ? (byte) 7 : (byte) 6);
			return InteractionResult.SUCCESS;
		}
		if (mine && meat(held) && this.getHealth() < this.getMaxHealth()) {
			held.consume(1, player);
			this.playEatingSound();
			this.heal(3.0F);
			return InteractionResult.SUCCESS;
		}
		InteractionResult fed = super.mobInteract(player, hand);
		if (fed.consumesAction()) {
			return fed;
		}
		if (mine && held.isEmpty() && hand == InteractionHand.MAIN_HAND) {
			boolean sit = !this.isOrderedToSit();
			this.setOrderedToSit(sit);
			this.jumping = false;
			this.getNavigation().stop();
			this.setTarget(null);
			return InteractionResult.SUCCESS;
		}
		return InteractionResult.PASS;
	}

	/** The old skin comes off, and the new one is of the country it's in. */
	private void shed(ServerLevel level) {
		this.sheds = 0;
		this.looks(SHEDDING, false);
		this.colour(SnakeColour.of(level.getBiome(this.blockPosition())));
		this.playSound(PrimalSnake.SHED, 1.0F, 1.0F);
		level.sendParticles(ParticleTypes.WHITE_ASH, this.getX(), this.getY() + 0.3, this.getZ(), 20, 0.4, 0.2, 0.4, 0.01);
	}

	@Override
	public @Nullable AgeableMob getBreedOffspring(ServerLevel level, AgeableMob partner) {
		LogSnake young = PrimalSnake.SNAKE.create(level, EntitySpawnReason.BREEDING);
		if (young == null) {
			return null;
		}
		LogSnake from = this.random.nextBoolean() || !(partner instanceof LogSnake other) ? this : other;
		young.colour(from.colour());
		young.venom = from.venom;
		if (this.isTame()) {
			young.setOwnerReference(this.getOwnerReference());
			young.setTame(true, true);
		}
		return young;
	}

	// ---- round a neck ----------------------------------------------------------------------------------------------------

	private void climb(ServerLevel level) {
		if (!this.isTame() || this.isOrderedToSit() || this.isLeashed() || this.isPassenger() || level.getGameTime() < this.climbsFrom || !(this.getOwner() instanceof ServerPlayer owner)
			|| !this.getBoundingBox().intersects(owner.getBoundingBox()) || !NeckSnake.fits(owner)) {
			this.touching = 0;
		} else if (++this.touching > CLIMB) {
			this.touching = 0;
			NeckSnake.up(owner, this);
		}
	}

	void leftNeck() {
		this.justOut = true;
		this.climbsFrom = this.level().getGameTime() + DOWN_FOR;
	}

	// ---- in a log --------------------------------------------------------------------------------------------------------

	/** Whether it's a time for snakes to be in: morning to early afternoon, or rain. */
	static boolean resting(ServerLevel level) {
		return level.isRaining() || level.getOverworldClockTime() % 24000L < 8000L;
	}

	void leftLog() {
		this.justOut = true;
		this.restless();
	}

	/** Whether it has only now been put here, by its log or its owner. */
	public boolean justOut() {
		return this.justOut;
	}

	/** It leaves logs be for a while. */
	private void restless() {
		this.logsFrom = this.level().getGameTime() + OUT_FOR;
	}

	/** {@code snake} as it's kept in a log or round a neck. */
	static CompoundTag stow(LogSnake snake) {
		try (ProblemReporter.ScopedCollector problems = new ProblemReporter.ScopedCollector(snake.problemPath(), JaymosKingdoms.LOGGER)) {
			TagValueOutput output = TagValueOutput.createWithContext(problems, snake.registryAccess());
			snake.saveWithoutId(output);
			return output.buildResult();
		}
	}

	static @Nullable LogSnake unstow(ServerLevel level, CompoundTag tag) {
		return EntityType.loadEntityRecursive(PrimalSnake.SNAKE, tag, level, EntitySpawnReason.LOAD, EntityProcessor.NOP) instanceof LogSnake snake ? snake : null;
	}

	/** A wild one goes home to a hollow log. */
	private final class ToLog extends Goal {
		private @Nullable BlockPos log;
		private int tries;

		ToLog() {
			this.setFlags(EnumSet.of(Flag.MOVE));
		}

		@Override
		public boolean canUse() {
			LogSnake me = LogSnake.this;
			if (me.random.nextInt(reducedTickDelay(100)) != 0 || me.isTame() || me.getTarget() != null || me.isLeashed() || me.isInLove() || !(me.level() instanceof ServerLevel level)
				|| level.getGameTime() < me.logsFrom || !resting(level)) {
				return false;
			}
			this.log = HollowLogs.nearest(level, me.blockPosition());
			return this.log != null;
		}

		@Override
		public boolean canContinueToUse() {
			return this.log != null && this.tries < 30 && LogSnake.this.getTarget() == null;
		}

		@Override
		public void start() {
			this.tries = 0;
		}

		@Override
		public void stop() {
			if (this.tries >= 30) {
				// (it can't get to it)
				LogSnake.this.restless();
			}
			this.log = null;
			LogSnake.this.getNavigation().stop();
		}

		@Override
		public void tick() {
			LogSnake me = LogSnake.this;
			if (this.log == null || me.tickCount % 10 > 1) {
				return;
			}
			ServerLevel level = getServerLevel(me);
			if (!(level.getBlockEntity(this.log) instanceof HollowLogEntity inside) || !inside.room()) {
				this.log = null;
				return;
			}
			BlockPos front = this.log.relative(HollowLog.hole(inside.getBlockState()));
			if (Vec3.atCenterOf(this.log).distanceToSqr(me.position()) < 4.0) {
				inside.enter(level, me);
				this.log = null;
				return;
			}
			this.tries++;
			me.getNavigation().moveTo(front.getX() + 0.5, front.getY(), front.getZ() + 0.5, 1.2);
		}
	}

	// ---- kept ------------------------------------------------------------------------------------------------------------

	@Override
	protected void addAdditionalSaveData(ValueOutput output) {
		super.addAdditionalSaveData(output);
		output.store("colour", SnakeColour.CODEC, this.colour());
		output.store("venom", SnakeVenom.CODEC, this.venom);
		output.putInt("marks", this.marks());
		output.putInt("sheds", this.shedding() ? this.sheds + 1 : 0);
		output.putLong("refilled", this.refilled);
	}

	@Override
	protected void readAdditionalSaveData(ValueInput input) {
		super.readAdditionalSaveData(input);
		this.colour(input.read("colour", SnakeColour.CODEC).orElse(SnakeColour.PLAIN));
		this.venom = input.read("venom", SnakeVenom.CODEC).orElse(SnakeVenom.POISON);
		this.entityData.set(DYE, input.getIntOr("marks", -1));
		int sheds = input.getIntOr("sheds", 0);
		this.looks(SHEDDING, sheds > 0);
		this.sheds = Math.max(0, sheds - 1);
		this.refilled = input.getLongOr("refilled", 0L);
	}
}

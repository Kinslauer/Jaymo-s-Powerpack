package com.jaymoskingdoms.volcanic;

import com.geckolib.animatable.GeoEntity;
import com.geckolib.animatable.instance.AnimatableInstanceCache;
import com.geckolib.animatable.manager.AnimatableManager;
import com.geckolib.animation.AnimationController;
import com.geckolib.animation.RawAnimation;
import com.geckolib.animation.object.PlayState;
import com.geckolib.util.GeckoLibUtil;
import com.jaymoskingdoms.disasters.Disasters;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.ItemTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.BreedGoal;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.FollowParentGoal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.MoveToBlockGoal;
import net.minecraft.world.entity.ai.goal.PanicGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.TemptGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;
import org.jspecify.annotations.Nullable;

/**
 * The cinderfowl: a long-legged ground bird of the cinder country (Lore.md, "The cinder country"), after the megapodes of
 * real volcanic ground, which never sit on their eggs but bury them in warm earth and leave. Model, texture and animations:
 * kingdoms/art/cinderfowl.bbmodel (our own, made by kingdoms/tools/gen_volcanic.py).
 *
 * <p><b>Sympathy.</b> It scratches the ground for seed and grit, pecks pioneer plants, never broods: two fed fowl bury a
 * clutch ({@link CinderfowlEgg}) in the warm ground by a vent, which hatches far faster there than anywhere cold.
 * <p><b>Feedback loops.</b> Its scratching clears the ash off the coarse earth and drops seed in the scrape, so grass comes
 * up where it has worked ({@link Scratch}); the grass is what it eats ({@link Graze}); it only breeds while it is fed, there
 * is grass about it and the flock round it is not crowded ({@link #wantsEggs}). Graze a field bare and the fowl go thin and
 * stop laying until the scratching has brought the grass back.
 * <p><b>Stewardship.</b> Seed given by hand feeds it, and every {@link #GIFT_SEEDS} seeds it digs up a warm egg and leaves
 * it at the giver's feet. Nothing is ever taken from a player who leaves it alone: it panics only when struck.
 */
public class Cinderfowl extends Animal implements GeoEntity {
	static final double HEALTH = 8.0, SPEED = 0.26, PANIC_SPEED = 1.5, WORK_PACE = 0.9;
	/** What it has eaten, in meals (seed and grass): the most it holds, what a plant gives, what a seed from a hand gives. */
	static final int FED_MAX = 8, PLANT_MEAL = 1, SEED_MEAL = 2;
	/** A fed fowl this full wants to breed, and a clutch costs the buried-it parent this many meals. */
	static final int LOVE_FED = 5, CLUTCH_COST = 3;
	/** Its meals fall away this slowly (ticks per meal). */
	static final int HUNGER_TICKS = 2400;
	/** How often (ticks, on average) a fed fowl weighs whether to breed. */
	static final int LOVE_CHECK = 200;
	/** The grass it needs round it to breed: this many plants within {@link #FIELD_RADIUS}, and no more than {@link #FLOCK_MAX} fowl within {@link #FLOCK_RADIUS}. */
	static final int GRASS_NEEDED = 3, FIELD_RADIUS = 7, FLOCK_MAX = 6, FLOCK_RADIUS = 16;
	/** How far (blocks) it looks for ash to scratch, for something to graze, and for ground to bury a clutch in. */
	static final int SCRATCH_LOOK = 10, GRAZE_LOOK = 10, MOUND_LOOK = 12;
	/** How long (ticks) a scratch or a peck takes. */
	static final int SCRATCH_TIME = 40, PECK_TIME = 20;
	/** A scrape grows grass this often (1 in n); it finds something to eat in the scrape this often (1 in n). */
	static final int SOW_ONE_IN = 3, FIND_ONE_IN = 4;
	/** Seeds from one hand that earn a warm egg. */
	static final int GIFT_SEEDS = 3;
	public static final int SPAWN_WEIGHT = 14, SPAWN_MIN = 2, SPAWN_MAX = 4;

	static final RawAnimation IDLE = RawAnimation.begin().thenLoop("idle");
	static final RawAnimation WALK = RawAnimation.begin().thenLoop("walk");
	static final RawAnimation PECK = RawAnimation.begin().thenPlay("peck");
	static final RawAnimation SCRATCH = RawAnimation.begin().thenPlay("scratch");

	private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
	/** Meals in its belly, and seeds from hands since its last gift. */
	private int fed, seeds;

	public Cinderfowl(EntityType<? extends Cinderfowl> type, Level level) {
		super(type, level);
	}

	public static AttributeSupplier.Builder createAttributes() {
		return Animal.createAnimalAttributes().add(Attributes.MAX_HEALTH, HEALTH).add(Attributes.MOVEMENT_SPEED, SPEED);
	}

	/** It spawns on firm, dry ground. */
	public static boolean checkSpawn(EntityType<Cinderfowl> type, ServerLevelAccessor level, EntitySpawnReason reason, BlockPos pos, RandomSource random) {
		return EntitySpawnReason.isSpawner(reason) || level.getBlockState(pos.below()).isSolid() && level.getFluidState(pos).isEmpty();
	}

	@Override
	protected void registerGoals() {
		this.goalSelector.addGoal(0, new FloatGoal(this));
		this.goalSelector.addGoal(1, new PanicGoal(this, PANIC_SPEED));
		this.goalSelector.addGoal(2, new BreedGoal(this, 1.0));
		this.goalSelector.addGoal(3, new TemptGoal(this, 1.1, this::isFood, false));
		this.goalSelector.addGoal(4, new FollowParentGoal(this, 1.1));
		this.goalSelector.addGoal(5, new Graze());
		this.goalSelector.addGoal(6, new Scratch());
		this.goalSelector.addGoal(7, new WaterAvoidingRandomStrollGoal(this, 1.0));
		this.goalSelector.addGoal(8, new LookAtPlayerGoal(this, Player.class, 6.0F));
		this.goalSelector.addGoal(9, new RandomLookAroundGoal(this));
	}

	@Override
	public boolean isFood(ItemStack stack) {
		return stack.is(ItemTags.CHICKEN_FOOD);
	}

	@Override
	public @Nullable AgeableMob getBreedOffspring(ServerLevel level, AgeableMob partner) {
		return Volcanic.CINDERFOWL.create(level, EntitySpawnReason.BREEDING);
	}

	/**
	 * Two fowl in love do not bring a chick: the one that bred buries a clutch (a few eggs in one block's worth of warm ground,
	 * which hatch there on their own), or, with nowhere to bury, nothing comes of it.
	 */
	@Override
	public void spawnChildFromBreeding(ServerLevel level, Animal partner) {
		if (this.bury(level)) {
			this.fed = Math.max(0, this.fed - CLUTCH_COST);
			level.broadcastEntityEvent(this, (byte) 18);
		}
		this.setAge(PARENT_AGE_AFTER_BREEDING);
		partner.setAge(PARENT_AGE_AFTER_BREEDING);
		this.resetLove();
		partner.resetLove();
	}

	@Override
	public InteractionResult mobInteract(Player player, InteractionHand hand) {
		boolean seed = this.isFood(player.getItemInHand(hand));
		InteractionResult result = super.mobInteract(player, hand);
		if (seed && result.consumesAction() && this.level() instanceof ServerLevel level) {
			this.fed = Math.min(FED_MAX, this.fed + SEED_MEAL);
			if (++this.seeds >= GIFT_SEEDS) {
				this.seeds = 0;
				this.dig(level, player);
			}
		}
		return result;
	}

	/** It scratches up a warm egg and leaves it at the feet of the one who fed it. */
	private void dig(ServerLevel level, Player player) {
		this.triggerAnim("action", "scratch");
		this.playSound(SoundEvents.CHICKEN_EGG, 1.0F, 1.0F);
		net.minecraft.world.entity.item.ItemEntity egg = new net.minecraft.world.entity.item.ItemEntity(level, player.getX(), player.getY() + 0.3, player.getZ(),
			new ItemStack(Volcanic.WARM_EGG));
		egg.setDefaultPickUpDelay();
		level.addFreshEntity(egg);
	}

	@Override
	public void aiStep() {
		super.aiStep();
		if (this.level() instanceof ServerLevel level && this.isAlive()) {
			if (this.tickCount % HUNGER_TICKS == 0 && this.fed > 0) {
				this.fed--;
			}
			if (this.fed >= LOVE_FED && this.getAge() == 0 && !this.isInLove() && this.random.nextInt(LOVE_CHECK) == 0 && this.wantsEggs(level)) {
				this.setInLove(null);
			}
		}
	}

	/** Whether the ground about it can feed a new clutch's chicks: grass near, and a flock that is not already crowded. */
	private boolean wantsEggs(ServerLevel level) {
		int plants = 0;
		BlockPos at = this.blockPosition();
		for (BlockPos p : BlockPos.betweenClosed(at.offset(-FIELD_RADIUS, -2, -FIELD_RADIUS), at.offset(FIELD_RADIUS, 2, FIELD_RADIUS))) {
			if (graze(level.getBlockState(p)) && ++plants >= GRASS_NEEDED) {
				break;
			}
		}
		return plants >= GRASS_NEEDED
			&& level.getEntitiesOfClass(Cinderfowl.class, new AABB(at).inflate(FLOCK_RADIUS)).size() <= FLOCK_MAX;
	}

	/** Buries a clutch at the warmest firm ground it can find within {@link #MOUND_LOOK}; false when there is none or the mound is full. */
	private boolean bury(ServerLevel level) {
		BlockPos here = this.blockPosition(), best = null;
		int bestHeat = -1;
		BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
		for (int dx = -MOUND_LOOK; dx <= MOUND_LOOK; dx++) {
			for (int dz = -MOUND_LOOK; dz <= MOUND_LOOK; dz++) {
				for (int dy = 3; dy >= -4; dy--) {
					p.setWithOffset(here, dx, dy, dz);
					BlockState state = level.getBlockState(p);
					if (!(state.isAir() || state.is(Disasters.ASH_LAYER)) || !level.getBlockState(p.below()).isFaceSturdy(level, p.below(), net.minecraft.core.Direction.UP)
						|| !level.getFluidState(p).isEmpty()) {
						continue;
					}
					int heat = Volcanic.heat(level, p.immutable());
					if (heat > bestHeat || heat == bestHeat && best != null && this.random.nextInt(8) == 0) {
						best = p.immutable();
						bestHeat = heat;
					}
					break;
				}
			}
		}
		if (best == null || bestHeat <= 0 && this.random.nextInt(Volcanic.COLD_BURY_ONE_IN) != 0
			|| level.getBlockStatesIfLoaded(new AABB(best).inflate(Volcanic.CLUTCH_SPACING)).filter(s -> s.is(Volcanic.CINDERFOWL_EGG)).count() >= Volcanic.MOUND_MAX) {
			return false;
		}
		level.setBlock(best, Volcanic.CINDERFOWL_EGG.defaultBlockState(), Block.UPDATE_ALL);
		this.playSound(SoundEvents.CHICKEN_EGG, 0.6F, 0.8F);
		return true;
	}

	/** Whether it will eat what stands in {@code state}: the pioneer plants. */
	static boolean graze(BlockState state) {
		return state.is(Blocks.SHORT_GRASS) || state.is(Blocks.FERN) || state.is(Blocks.DEAD_BUSH);
	}

	@Override
	public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
		controllers.add(new AnimationController<Cinderfowl>("move", 3, test -> test.setAndContinue(test.isMoving() ? WALK : IDLE)));
		controllers.add(new AnimationController<Cinderfowl>("action", test -> PlayState.STOP).triggerableAnim("peck", PECK).triggerableAnim("scratch", SCRATCH));
	}

	@Override
	public AnimatableInstanceCache getAnimatableInstanceCache() {
		return this.cache;
	}

	@Override
	protected void addAdditionalSaveData(ValueOutput output) {
		super.addAdditionalSaveData(output);
		output.putInt("Fed", this.fed);
		output.putInt("Seeds", this.seeds);
	}

	@Override
	protected void readAdditionalSaveData(ValueInput input) {
		super.readAdditionalSaveData(input);
		this.fed = input.getIntOr("Fed", 0);
		this.seeds = input.getIntOr("Seeds", 0);
	}

	@Override
	protected SoundEvent getAmbientSound() {
		return SoundEvents.PARROT_AMBIENT;
	}

	@Override
	protected SoundEvent getHurtSound(DamageSource source) {
		return SoundEvents.PARROT_HURT;
	}

	@Override
	protected SoundEvent getDeathSound() {
		return SoundEvents.PARROT_DEATH;
	}

	@Override
	protected void playStepSound(BlockPos pos, BlockState state) {
		this.playSound(SoundEvents.CHICKEN_STEP.value(), 0.15F, 1.0F);
	}

	@Override
	public float getVoicePitch() {
		return super.getVoicePitch() * 0.75F;
	}

	/** Pecks the grass: walks to a plant, eats it. A meal each. */
	class Graze extends MoveToBlockGoal {
		private int eating;

		Graze() {
			super(Cinderfowl.this, WORK_PACE, GRAZE_LOOK, 2);
		}

		@Override
		public boolean canUse() {
			return Cinderfowl.this.fed < FED_MAX && Cinderfowl.this.level() instanceof ServerLevel sl && sl.getGameRules().get(GameRules.MOB_GRIEFING) && super.canUse();
		}

		@Override
		public void start() {
			super.start();
			this.eating = 0;
		}

		@Override
		protected boolean isValidTarget(LevelReader level, BlockPos pos) {
			return graze(level.getBlockState(pos.above()));
		}

		@Override
		public void tick() {
			super.tick();
			if (this.isReachedTarget() && Cinderfowl.this.level() instanceof ServerLevel level) {
				BlockPos plant = this.blockPos.above();
				if (this.eating == 0) {
					Cinderfowl.this.triggerAnim("action", "peck");
				}
				if (++this.eating >= PECK_TIME && graze(level.getBlockState(plant))) {
					level.destroyBlock(plant, false);
					Cinderfowl.this.fed = Math.min(FED_MAX, Cinderfowl.this.fed + PLANT_MEAL);
					Cinderfowl.this.playSound(SoundEvents.GENERIC_EAT.value(), 0.5F, 1.4F);
					this.stop();
				}
			}
		}
	}

	/**
	 * Scratches at earth: where ash lies on coarse earth or bare dirt it rakes the ash off and breaks the coarse earth to dirt,
	 * and a third of the scrapes get a seed dropped in them, which comes up as grass; it also turns up something to eat in a
	 * quarter of them.
	 */
	class Scratch extends MoveToBlockGoal {
		private int scratching;

		Scratch() {
			super(Cinderfowl.this, WORK_PACE, SCRATCH_LOOK, 2);
		}

		@Override
		public boolean canUse() {
			return Cinderfowl.this.level() instanceof ServerLevel sl && sl.getGameRules().get(GameRules.MOB_GRIEFING) && super.canUse();
		}

		@Override
		public void start() {
			super.start();
			this.scratching = 0;
		}

		@Override
		protected boolean isValidTarget(LevelReader level, BlockPos pos) {
			BlockState floor = level.getBlockState(pos);
			if (!floor.is(Blocks.COARSE_DIRT) && !floor.is(Blocks.DIRT)) {
				return false;
			}
			BlockState above = level.getBlockState(pos.above());
			return above.is(Disasters.ASH_LAYER) || floor.is(Blocks.DIRT) && above.isAir() && level.getBlockState(pos.above(2)).isAir();
		}

		@Override
		public void tick() {
			super.tick();
			if (!this.isReachedTarget() || !(Cinderfowl.this.level() instanceof ServerLevel level)) {
				return;
			}
			if (this.scratching == 0) {
				Cinderfowl.this.triggerAnim("action", "scratch");
			}
			if (this.scratching % 10 == 0) {
				level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, level.getBlockState(this.blockPos)), this.blockPos.getX() + 0.5,
					this.blockPos.getY() + 1.0, this.blockPos.getZ() + 0.5, 6, 0.25, 0.1, 0.25, 0.05);
			}
			if (++this.scratching >= SCRATCH_TIME) {
				this.scrape(level);
				this.stop();
			}
		}

		private void scrape(ServerLevel level) {
			BlockPos floor = this.blockPos, at = floor.above();
			if (level.getBlockState(at).is(Disasters.ASH_LAYER)) {
				level.removeBlock(at, false);
			}
			if (level.getBlockState(floor).is(Blocks.COARSE_DIRT)) {
				level.setBlock(floor, Blocks.DIRT.defaultBlockState(), Block.UPDATE_ALL);
			}
			if (level.getBlockState(at).isAir() && Cinderfowl.this.random.nextInt(SOW_ONE_IN) == 0) {
				level.setBlock(at, Blocks.SHORT_GRASS.defaultBlockState(), Block.UPDATE_ALL);
			}
			if (Cinderfowl.this.random.nextInt(FIND_ONE_IN) == 0) {
				Cinderfowl.this.fed = Math.min(FED_MAX, Cinderfowl.this.fed + PLANT_MEAL);
			}
		}
	}
}

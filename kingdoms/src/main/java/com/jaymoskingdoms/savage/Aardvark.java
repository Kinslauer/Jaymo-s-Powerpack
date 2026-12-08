package com.jaymoskingdoms.savage;

import com.geckolib.animatable.GeoEntity;
import com.geckolib.animatable.instance.AnimatableInstanceCache;
import com.geckolib.animatable.manager.AnimatableManager;
import com.geckolib.animation.AnimationController;
import com.geckolib.animation.RawAnimation;
import com.geckolib.animation.object.PlayState;
import com.geckolib.util.GeckoLibUtil;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.AvoidEntityGoal;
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
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;
import org.jspecify.annotations.Nullable;

/**
 * The aardvark: a stout, long-eared, night-minded digger of the savage lowlands (Lore.md, "The savage lowlands"), after the
 * real one, which tears open termite mounds with its forefeet and licks the colony out. Model, texture and animations:
 * kingdoms/art/aardvark.bbmodel (our own, made by kingdoms/tools/gen_savage.py).
 *
 * <p><b>Sympathy.</b> It eats termites out of mounds, shy and quick to bolt when struck, one pup at a time, and no herd.
 * <p><b>Feedback loops.</b> It follows the food: it opens only mounds with stock, which takes the stock down one step
 * ({@link TermiteMound}); the termites refill a mound only while dry plant lies near it, so an aardvark that eats a
 * veld's mounds hollow leaves it with nothing, goes hungry and stops breeding. It breeds only when fed, with at least
 * {@link #MOUNDS_NEEDED} stocked mounds near and not more than {@link #KIN_MAX} of its kind about ({@link #wantsPup}).
 * <p><b>Stewardship.</b> A mound set down by hand is food for it, and a mound taken from the hand feeds it: every
 * {@link #GIFT_FEEDINGS} feedings it digs something up (nuggets, flint, a shard) and leaves it at the giver's feet. It
 * panics only when struck; nothing is ever taken from a player who leaves it alone.
 */
public class Aardvark extends Animal implements GeoEntity {
	static final double HEALTH = 16.0, SPEED = 0.22, PANIC_SPEED = 1.6, WORK_PACE = 0.9;
	/** What it has eaten, in meals: the most it holds, what a mound gives, what a mound from a hand gives. */
	static final int FED_MAX = 8, MOUND_MEAL = 2, HAND_MEAL = 3;
	/** A fed aardvark this full wants to breed, and a pup costs the one that carries it this many meals. */
	static final int LOVE_FED = 5, PUP_COST = 3;
	/** Its meals fall away this slowly (ticks per meal), and how often (ticks, on average) a fed one weighs whether to breed. */
	static final int HUNGER_TICKS = 2400, LOVE_CHECK = 200;
	/** To breed: this many stocked mounds within {@link #MOUND_RADIUS}, and no more than this many of its kind within {@link #KIN_RADIUS}. */
	static final int MOUNDS_NEEDED = 2, MOUND_RADIUS = 10, KIN_MAX = 3, KIN_RADIUS = 24;
	/** How far (blocks) it looks for a mound, and how long (ticks) opening one takes. */
	static final int DIG_LOOK = 12, DIG_TIME = 50;
	/** Mounds from one hand that earn a dug-up gift. */
	static final int GIFT_FEEDINGS = 2;
	/** How far (blocks) it keeps from a hyena. */
	static final float HYENA_FEAR = 12.0F;
	/** What it digs up (a gift's pick, each with its count range). */
	static final Item[] GIFTS = {Items.IRON_NUGGET, Items.GOLD_NUGGET, Items.FLINT, Items.CLAY_BALL, Items.AMETHYST_SHARD, Items.RAW_COPPER};
	static final int GIFT_MIN = 1, GIFT_EXTRA = 3;
	public static final int SPAWN_WEIGHT = 10, SPAWN_MIN = 1, SPAWN_MAX = 2;

	static final RawAnimation IDLE = RawAnimation.begin().thenLoop("idle");
	static final RawAnimation WALK = RawAnimation.begin().thenLoop("walk");
	static final RawAnimation DIG = RawAnimation.begin().thenPlay("dig");

	private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
	/** Meals in its belly, and mounds from hands since its last gift. */
	private int fed, feedings;

	public Aardvark(EntityType<? extends Aardvark> type, Level level) {
		super(type, level);
	}

	public static AttributeSupplier.Builder createAttributes() {
		return Animal.createAnimalAttributes().add(Attributes.MAX_HEALTH, HEALTH).add(Attributes.MOVEMENT_SPEED, SPEED);
	}

	/** It spawns on firm, dry ground. */
	public static boolean checkSpawn(EntityType<Aardvark> type, ServerLevelAccessor level, EntitySpawnReason reason, BlockPos pos, RandomSource random) {
		return EntitySpawnReason.isSpawner(reason) || level.getBlockState(pos.below()).isSolid() && level.getFluidState(pos).isEmpty();
	}

	@Override
	protected void registerGoals() {
		this.goalSelector.addGoal(0, new FloatGoal(this));
		this.goalSelector.addGoal(1, new PanicGoal(this, PANIC_SPEED));
		this.goalSelector.addGoal(1, new AvoidEntityGoal<>(this, Hyena.class, HYENA_FEAR, 1.2, PANIC_SPEED));
		this.goalSelector.addGoal(2, new BreedGoal(this, 1.0));
		this.goalSelector.addGoal(3, new TemptGoal(this, 1.1, this::isFood, false));
		this.goalSelector.addGoal(4, new FollowParentGoal(this, 1.1));
		this.goalSelector.addGoal(5, new OpenMound());
		this.goalSelector.addGoal(7, new WaterAvoidingRandomStrollGoal(this, 1.0));
		this.goalSelector.addGoal(8, new LookAtPlayerGoal(this, Player.class, 6.0F));
		this.goalSelector.addGoal(9, new RandomLookAroundGoal(this));
	}

	@Override
	public boolean isFood(ItemStack stack) {
		return stack.is(Savage.TERMITE_MOUND.asItem());
	}

	@Override
	public @Nullable AgeableMob getBreedOffspring(ServerLevel level, AgeableMob partner) {
		return Savage.AARDVARK.create(level, EntitySpawnReason.BREEDING);
	}

	@Override
	public void spawnChildFromBreeding(ServerLevel level, Animal partner) {
		this.fed = Math.max(0, this.fed - PUP_COST);
		super.spawnChildFromBreeding(level, partner);
	}

	/** A grown one takes a mound from the hand as a meal (and never falls in love because of it: that is the land's say); a pup grows faster on it. */
	@Override
	public InteractionResult mobInteract(Player player, InteractionHand hand) {
		ItemStack held = player.getItemInHand(hand);
		if (!this.isFood(held) || this.isBaby()) {
			return super.mobInteract(player, hand);
		}
		if (this.fed >= FED_MAX) {
			return InteractionResult.PASS;
		}
		if (this.level() instanceof ServerLevel level) {
			this.usePlayerItem(player, hand, held);
			this.fed = Math.min(FED_MAX, this.fed + HAND_MEAL);
			this.playSound(SoundEvents.ARMADILLO_EAT, 1.0F, 1.0F);
			if (++this.feedings >= GIFT_FEEDINGS) {
				this.feedings = 0;
				this.dig(level, player);
			}
		}
		return InteractionResult.SUCCESS_SERVER;
	}

	/** It scrapes something up and leaves it at the feet of the one who fed it. */
	private void dig(ServerLevel level, Player player) {
		this.triggerAnim("action", "dig");
		Item gift = GIFTS[this.random.nextInt(GIFTS.length)];
		ItemEntity drop = new ItemEntity(level, player.getX(), player.getY() + 0.3, player.getZ(),
			new ItemStack(gift, GIFT_MIN + this.random.nextInt(GIFT_EXTRA + 1)));
		drop.setDefaultPickUpDelay();
		level.addFreshEntity(drop);
	}

	@Override
	public void aiStep() {
		super.aiStep();
		if (this.level() instanceof ServerLevel level && this.isAlive()) {
			if (this.tickCount % HUNGER_TICKS == 0 && this.fed > 0) {
				this.fed--;
			}
			if (this.fed >= LOVE_FED && this.getAge() == 0 && !this.isInLove() && this.random.nextInt(LOVE_CHECK) == 0 && this.wantsPup(level)) {
				this.setInLove(null);
			}
		}
	}

	/** Whether the ground about it can feed a pup: stocked mounds near, and not already crowded with its kind. */
	private boolean wantsPup(ServerLevel level) {
		BlockPos at = this.blockPosition();
		return TermiteMound.mounds(level, at, MOUND_RADIUS, 1) >= MOUNDS_NEEDED
			&& level.getEntitiesOfClass(Aardvark.class, new AABB(at).inflate(KIN_RADIUS)).size() <= KIN_MAX;
	}

	@Override
	public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
		controllers.add(new AnimationController<Aardvark>("move", 3, test -> test.setAndContinue(test.isMoving() ? WALK : IDLE)));
		controllers.add(new AnimationController<Aardvark>("action", test -> PlayState.STOP).triggerableAnim("dig", DIG));
	}

	@Override
	public AnimatableInstanceCache getAnimatableInstanceCache() {
		return this.cache;
	}

	@Override
	protected void addAdditionalSaveData(ValueOutput output) {
		super.addAdditionalSaveData(output);
		output.putInt("Fed", this.fed);
		output.putInt("Feedings", this.feedings);
	}

	@Override
	protected void readAdditionalSaveData(ValueInput input) {
		super.readAdditionalSaveData(input);
		this.fed = input.getIntOr("Fed", 0);
		this.feedings = input.getIntOr("Feedings", 0);
	}

	@Override
	protected SoundEvent getAmbientSound() {
		return SoundEvents.ARMADILLO_AMBIENT;
	}

	@Override
	protected SoundEvent getHurtSound(DamageSource source) {
		return SoundEvents.ARMADILLO_HURT;
	}

	@Override
	protected SoundEvent getDeathSound() {
		return SoundEvents.ARMADILLO_DEATH;
	}

	@Override
	protected void playStepSound(BlockPos pos, BlockState state) {
		this.playSound(SoundEvents.ARMADILLO_STEP, 0.15F, 0.8F);
	}

	/** Opens a mound that holds stock: walks to it, tears at it, takes a step off its stock. A meal each. */
	class OpenMound extends MoveToBlockGoal {
		private int digging;

		OpenMound() {
			super(Aardvark.this, WORK_PACE, DIG_LOOK, 3);
		}

		@Override
		public boolean canUse() {
			return Aardvark.this.fed < FED_MAX && Aardvark.this.level() instanceof ServerLevel sl && sl.getGameRules().get(GameRules.MOB_GRIEFING) && super.canUse();
		}

		@Override
		public void start() {
			super.start();
			this.digging = 0;
		}

		@Override
		public double acceptedDistance() {
			return 2.5;
		}

		@Override
		protected boolean isValidTarget(LevelReader level, BlockPos pos) {
			BlockState state = level.getBlockState(pos);
			return state.is(Savage.TERMITE_MOUND) && state.getValue(TermiteMound.STOCK) >= Savage.STOCK_RICH && level.getBlockState(pos.above()).isAir();
		}

		@Override
		public void tick() {
			super.tick();
			if (!this.isReachedTarget() || !(Aardvark.this.level() instanceof ServerLevel level)) {
				return;
			}
			if (this.digging == 0) {
				Aardvark.this.triggerAnim("action", "dig");
			}
			if (this.digging % 10 == 0) {
				level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, level.getBlockState(this.blockPos)), this.blockPos.getX() + 0.5,
					this.blockPos.getY() + 0.9, this.blockPos.getZ() + 0.5, 6, 0.25, 0.1, 0.25, 0.05);
			}
			if (++this.digging >= DIG_TIME) {
				BlockState state = level.getBlockState(this.blockPos);
				if (state.is(Savage.TERMITE_MOUND) && state.getValue(TermiteMound.STOCK) >= Savage.STOCK_RICH) {
					level.setBlock(this.blockPos, state.setValue(TermiteMound.STOCK, state.getValue(TermiteMound.STOCK) - 1), net.minecraft.world.level.block.Block.UPDATE_ALL);
					Aardvark.this.fed = Math.min(FED_MAX, Aardvark.this.fed + MOUND_MEAL);
					Aardvark.this.playSound(SoundEvents.ARMADILLO_EAT, 0.6F, 0.9F);
				}
				this.stop();
			}
		}
	}
}

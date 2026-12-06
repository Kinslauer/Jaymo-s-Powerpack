package com.jaymoskingdoms.savage;

import com.geckolib.animatable.GeoEntity;
import com.geckolib.animatable.instance.AnimatableInstanceCache;
import com.geckolib.animatable.manager.AnimatableManager;
import com.geckolib.animation.AnimationController;
import com.geckolib.animation.RawAnimation;
import com.geckolib.animation.object.PlayState;
import com.geckolib.util.GeckoLibUtil;
import java.util.EnumSet;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.ItemTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.BreedGoal;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.FollowParentGoal;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.TemptGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;
import org.jspecify.annotations.Nullable;

/**
 * The veld hyena: the savage lowlands' scavenger and, when it is hungry, its hunter (Lore.md, "The savage lowlands"), after
 * the real one. Model, texture and animations: kingdoms/art/hyena.bbmodel (our own, made by kingdoms/tools/gen_savage.py).
 *
 * <p><b>Sympathy.</b> Real hyenas are mostly scavengers: it comes to meat lying about (carrion, dropped meat) before it
 * hunts, runs down the small grazers and diggers of the veld only when it is hungry, and a pack's young are few.
 * <p><b>Feedback loops.</b> It hunts the aardvark and the armadillo ({@link #isPrey}) only while its belly is below
 * {@link #HUNGRY_BELOW}; a kill or a meal of carrion fills it and it gives up the chase at {@link #SATED_AT}. It breeds only
 * when well fed, with at least {@link #PREY_NEEDED} of its prey within {@link #PREY_RADIUS} and not more than {@link #KIN_MAX}
 * of its kind about ({@link #wantsPup}), so its numbers follow the aardvarks' (which, with the hyena near, keep away
 * from it, see {@link Aardvark}), and a veld stripped of prey loses its hyenas.
 * <p><b>Stewardship.</b> Meat held out to it is a meal; every {@link #GIFT_FEEDINGS} meals from one hand it leaves a gift
 * at that player's feet (bones, leather, a rabbit's foot, now and then an emerald) and remembers them: it will not hunt on
 * their side's grazing, and it runs at whatever last hurt them. It only turns on a player who strikes it; nothing is
 * taken from a player who leaves it alone.
 */
public class Hyena extends Animal implements GeoEntity {
	static final double HEALTH = 22.0, SPEED = 0.3, BITE = 5.0, CHASE_PACE = 1.25, FOLLOW = 24.0;
	/** Belly, in meals: the most it holds; hunts below the first, gives up the chase at the second. */
	static final int FED_MAX = 10, HUNGRY_BELOW = 4, SATED_AT = 7;
	/** What a kill, a scrap of carrion and meat from a hand give. */
	static final int KILL_MEAL = 5, CARRION_MEAL = 3, HAND_MEAL = 3;
	/** To breed: fed this full, it costs this many meals, it weighs the chance about this often (ticks). */
	static final int LOVE_FED = 8, PUP_COST = 5, LOVE_CHECK = 200;
	/** A meal falls away this slowly (ticks per meal). */
	static final int HUNGER_TICKS = 1800;
	/** To breed: this many of its prey within the radius, and no more than this many of its kind within the other. */
	static final int PREY_NEEDED = 2, PREY_RADIUS = 40, KIN_MAX = 3, KIN_RADIUS = 32;
	/** How far (blocks) it smells carrion. */
	static final double CARRION_LOOK = 14.0;
	/** Meals from one hand that earn a gift. */
	static final int GIFT_FEEDINGS = 2;
	static final Item[] GIFTS = {Items.BONE, Items.BONE, Items.LEATHER, Items.RABBIT_FOOT, Items.EMERALD};
	/** How near a friend it comes to the aid of, and how often (ticks) it looks. */
	static final double AID_RANGE = 16.0;
	static final int AID_CHECK = 20;
	/** A hyena looks for its den this often (ticks); without one it breeds this many times as slowly; with one it drifts back past the leash to within the home. */
	static final int DEN_LOOK = 200, DENLESS_SLOWER = 4, LEASH = 14, HOME = 5;
	public static final int SPAWN_WEIGHT = 3, SPAWN_MIN = 1, SPAWN_MAX = 2;

	static final RawAnimation IDLE = RawAnimation.begin().thenLoop("idle");
	static final RawAnimation WALK = RawAnimation.begin().thenLoop("walk");
	static final RawAnimation BITE_ANIM = RawAnimation.begin().thenPlay("bite");
	static final RawAnimation EAT = RawAnimation.begin().thenPlay("eat");

	private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
	/** Meals in its belly, meals from hands since its last gift, and the one it has come to know. */
	private int fed = FED_MAX / 2, feedings;
	private @Nullable UUID friend;
	/** The heart of the den it knows, found again every {@link #DEN_LOOK} ticks (not saved). */
	private @Nullable BlockPos den;

	public Hyena(EntityType<? extends Hyena> type, Level level) {
		super(type, level);
	}

	public static AttributeSupplier.Builder createAttributes() {
		return Animal.createAnimalAttributes().add(Attributes.MAX_HEALTH, HEALTH).add(Attributes.MOVEMENT_SPEED, SPEED)
			.add(Attributes.ATTACK_DAMAGE, BITE).add(Attributes.FOLLOW_RANGE, FOLLOW);
	}

	public static boolean checkSpawn(EntityType<Hyena> type, ServerLevelAccessor level, EntitySpawnReason reason, BlockPos pos, RandomSource random) {
		return EntitySpawnReason.isSpawner(reason) || level.getBlockState(pos.below()).isSolid() && level.getFluidState(pos).isEmpty();
	}

	/** The small things of the veld it runs down when hungry. */
	static boolean isPrey(LivingEntity target) {
		return target.getType() == Savage.AARDVARK || target.getType() == EntityTypes.ARMADILLO;
	}

	@Override
	protected void registerGoals() {
		this.goalSelector.addGoal(0, new FloatGoal(this));
		this.goalSelector.addGoal(2, new MeleeAttackGoal(this, CHASE_PACE, true));
		this.goalSelector.addGoal(3, new BreedGoal(this, 1.0));
		this.goalSelector.addGoal(4, new TemptGoal(this, 1.1, this::isFood, false));
		this.goalSelector.addGoal(5, new EatCarrion());
		this.goalSelector.addGoal(6, new GoHome());
		this.goalSelector.addGoal(6, new FollowParentGoal(this, 1.1));
		this.goalSelector.addGoal(7, new WaterAvoidingRandomStrollGoal(this, 1.0));
		this.goalSelector.addGoal(8, new LookAtPlayerGoal(this, Player.class, 6.0F));
		this.goalSelector.addGoal(9, new RandomLookAroundGoal(this));
		this.targetSelector.addGoal(1, new HurtByTargetGoal(this));
		this.targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, LivingEntity.class, 10, true, false,
			(target, level) -> !this.isBaby() && this.fed < HUNGRY_BELOW && isPrey(target)));
	}

	@Override
	public boolean isFood(ItemStack stack) {
		return stack.is(ItemTags.MEAT);
	}

	@Override
	public @Nullable AgeableMob getBreedOffspring(ServerLevel level, AgeableMob partner) {
		return Savage.HYENA.create(level, EntitySpawnReason.BREEDING);
	}

	@Override
	public void spawnChildFromBreeding(ServerLevel level, Animal partner) {
		this.fed = Math.max(0, this.fed - PUP_COST);
		super.spawnChildFromBreeding(level, partner);
		if (this.den != null) {
			HyenaDen.gift(level, this.den, this);
		}
	}

	/** A pup hurt at its den costs the player the clan's favour. */
	@Override
	public boolean hurtServer(ServerLevel level, DamageSource source, float damage) {
		if (this.isBaby() && this.den != null && source.getEntity() instanceof Player player) {
			if (player instanceof ServerPlayer sp) {
				HyenaDen.disturb(sp);
			}
		}
		return super.hurtServer(level, source, damage);
	}

	/** A grown one takes meat from the hand as a meal; the second meal from one hand is repaid with a gift, and that hand is remembered. */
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
			if (this.den != null) {
				HyenaDen.forgive(player);
			}
			this.fed = Math.min(FED_MAX, this.fed + HAND_MEAL);
			this.triggerAnim("action", "eat");
			this.playSound(SoundEvents.FOX_EAT, 1.0F, 1.0F);
			if (this.getTarget() != null && isPrey(this.getTarget()) && this.fed >= SATED_AT) {
				this.setTarget(null);
			}
			if (++this.feedings >= (this.den != null && HyenaDen.welcome(player) ? 1 : GIFT_FEEDINGS)) {
				this.feedings = 0;
				this.friend = player.getUUID();
				ItemEntity drop = new ItemEntity(level, player.getX(), player.getY() + 0.3, player.getZ(), new ItemStack(GIFTS[this.random.nextInt(GIFTS.length)]));
				drop.setDefaultPickUpDelay();
				level.addFreshEntity(drop);
			}
		}
		return InteractionResult.SUCCESS_SERVER;
	}

	@Override
	public boolean doHurtTarget(ServerLevel level, Entity target) {
		this.triggerAnim("action", "bite");
		boolean hit = super.doHurtTarget(level, target);
		if (hit && target instanceof LivingEntity living && !living.isAlive() && isPrey(living)) {
			this.fed = Math.min(FED_MAX, this.fed + KILL_MEAL);
		}
		return hit;
	}

	@Override
	public void aiStep() {
		super.aiStep();
		if (!(this.level() instanceof ServerLevel level) || !this.isAlive()) {
			return;
		}
		if (this.tickCount % HUNGER_TICKS == 0 && this.fed > 0) {
			this.fed--;
		}
		LivingEntity target = this.getTarget();
		if (target != null && isPrey(target) && this.fed >= SATED_AT) {
			this.setTarget(null);
		}
		if (this.tickCount % DEN_LOOK == this.getId() % DEN_LOOK) {
			this.den = HyenaDen.find(level, this.blockPosition(), HyenaDen.SEEK);
			if (this.den != null) {
				HyenaDen.watch(level, this.den);
			}
		}
		if (this.fed >= LOVE_FED && this.getAge() == 0 && !this.isInLove() && this.random.nextInt(this.den != null ? LOVE_CHECK : LOVE_CHECK * DENLESS_SLOWER) == 0 && this.wantsPup(level)) {
			this.setInLove(null);
		}
		if (this.friend != null && this.tickCount % AID_CHECK == 0 && this.getTarget() == null && level.getPlayerByUUID(this.friend) instanceof Player owner
			&& owner.distanceToSqr(this) < AID_RANGE * AID_RANGE) {
			LivingEntity foe = owner.getLastHurtByMob();
			if (foe != null && foe.isAlive() && foe != this && !(foe instanceof Player p && p.getUUID().equals(this.friend))) {
				this.setTarget(foe);
			}
		}
	}

	/** Whether the veld can feed a pup: prey to hunt near, and not already crowded with its kind. */
	private boolean wantsPup(ServerLevel level) {
		AABB near = new AABB(this.blockPosition());
		int prey = level.getEntitiesOfClass(LivingEntity.class, near.inflate(PREY_RADIUS), Hyena::isPrey).size();
		return prey >= PREY_NEEDED && level.getEntitiesOfClass(Hyena.class, near.inflate(KIN_RADIUS)).size() <= KIN_MAX;
	}

	@Override
	public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
		controllers.add(new AnimationController<Hyena>("move", 3, test -> test.setAndContinue(test.isMoving() ? WALK : IDLE)));
		controllers.add(new AnimationController<Hyena>("action", test -> PlayState.STOP).triggerableAnim("bite", BITE_ANIM).triggerableAnim("eat", EAT));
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
		if (this.friend != null) {
			output.putString("Friend", this.friend.toString());
		}
	}

	@Override
	protected void readAdditionalSaveData(ValueInput input) {
		super.readAdditionalSaveData(input);
		this.fed = input.getIntOr("Fed", FED_MAX / 2);
		this.feedings = input.getIntOr("Feedings", 0);
		this.friend = input.getString("Friend").map(Hyena::uuid).orElse(null);
	}

	private static @Nullable UUID uuid(String text) {
		try {
			return UUID.fromString(text);
		} catch (IllegalArgumentException e) {
			return null;
		}
	}

	@Override
	protected SoundEvent getAmbientSound() {
		return SoundEvents.FOX_AMBIENT;
	}

	@Override
	protected SoundEvent getHurtSound(DamageSource source) {
		return SoundEvents.FOX_HURT;
	}

	@Override
	protected SoundEvent getDeathSound() {
		return SoundEvents.FOX_DEATH;
	}

	@Override
	protected void playStepSound(BlockPos pos, BlockState state) {
		this.playSound(SoundEvents.ARMADILLO_STEP, 0.15F, 0.8F);
	}

	/** With a den, drifts back to it when it has strayed past the leash, so the clan stays about its pups. */
	class GoHome extends Goal {
		GoHome() {
			this.setFlags(EnumSet.of(Flag.MOVE));
		}

		@Override
		public boolean canUse() {
			BlockPos den = Hyena.this.den;
			return den != null && Hyena.this.getTarget() == null && Hyena.this.getRandom().nextInt(20) == 0
				&& Hyena.this.distanceToSqr(den.getX() + 0.5, den.getY(), den.getZ() + 0.5) > LEASH * LEASH;
		}

		@Override
		public boolean canContinueToUse() {
			BlockPos den = Hyena.this.den;
			return den != null && Hyena.this.getTarget() == null && !Hyena.this.getNavigation().isDone()
				&& Hyena.this.distanceToSqr(den.getX() + 0.5, den.getY(), den.getZ() + 0.5) > HOME * HOME;
		}

		@Override
		public void start() {
			BlockPos den = Hyena.this.den;
			Hyena.this.getNavigation().moveTo(den.getX() + 0.5, den.getY() + 1, den.getZ() + 0.5, 1.0);
		}
	}

	/** Comes to meat lying about (carrion and dropped meat) and eats a piece of it, when it is not full. */
	class EatCarrion extends Goal {
		private @Nullable ItemEntity meat;

		EatCarrion() {
			this.setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
		}

		@Override
		public boolean canUse() {
			if (Hyena.this.fed >= FED_MAX - 1 || Hyena.this.isBaby() || Hyena.this.getTarget() != null || Hyena.this.getRandom().nextInt(10) != 0) {
				return false;
			}
			List<ItemEntity> found = Hyena.this.level().getEntitiesOfClass(ItemEntity.class, Hyena.this.getBoundingBox().inflate(CARRION_LOOK),
				e -> e.isAlive() && e.getItem().is(ItemTags.MEAT));
			this.meat = found.isEmpty() ? null : found.getFirst();
			return this.meat != null;
		}

		@Override
		public boolean canContinueToUse() {
			return this.meat != null && this.meat.isAlive() && Hyena.this.fed < FED_MAX;
		}

		@Override
		public void tick() {
			if (this.meat == null) {
				return;
			}
			Hyena.this.getLookControl().setLookAt(this.meat);
			Hyena.this.getNavigation().moveTo(this.meat, 1.1);
			if (Hyena.this.distanceToSqr(this.meat) < 2.25) {
				if (Hyena.this.den != null && this.meat.getOwner() instanceof Player thrower && this.meat.distanceToSqr(Hyena.this.den.getX() + 0.5, Hyena.this.den.getY(), Hyena.this.den.getZ() + 0.5) <= HyenaDen.WATCH_RANGE * HyenaDen.WATCH_RANGE) {
					HyenaDen.forgive(thrower);
				}
				this.meat.getItem().shrink(1);
				if (this.meat.getItem().isEmpty()) {
					this.meat.discard();
				}
				Hyena.this.fed = Math.min(FED_MAX, Hyena.this.fed + CARRION_MEAL);
				Hyena.this.triggerAnim("action", "eat");
				Hyena.this.playSound(SoundEvents.FOX_EAT, 1.0F, 0.9F);
				this.meat = null;
			}
		}

		@Override
		public void stop() {
			this.meat = null;
		}
	}
}

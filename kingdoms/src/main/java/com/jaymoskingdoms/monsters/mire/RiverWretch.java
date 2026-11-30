package com.jaymoskingdoms.monsters.mire;

import com.geckolib.animatable.GeoEntity;
import com.geckolib.animatable.instance.AnimatableInstanceCache;
import com.geckolib.animatable.manager.AnimatableManager;
import com.geckolib.animation.AnimationController;
import com.geckolib.animation.RawAnimation;
import com.geckolib.animation.object.PlayState;
import com.geckolib.util.GeckoLibUtil;
import com.jaymoskingdoms.Downed;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.BiomeTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.control.MoveControl;
import net.minecraft.world.entity.ai.goal.LeapAtTargetGoal;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.RandomStrollGoal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.ai.navigation.AmphibiousPathNavigation;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.npc.villager.AbstractVillager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.pathfinder.PathType;
import net.minecraft.world.phys.Vec3;

/**
 * The river wretch (Hunter's Road 4, row B2): a corpse-eater of rivers and swamp water. It waits under the bank and comes out
 * at whoever is near in one leap: vanilla's {@link LeapAtTargetGoal}, which Jaymo's Powers tells with a gold glint and makes
 * unblockable (parry or dodge it; {@code LeapTellMixin}). In the water it is fast ({@link #SWIM_BOOST}); on land it lurches
 * at a fraction of its speed ({@link #LAND_SHARE}). Whoever it strikes in the water, or finds lying downed at the edge, it
 * drags under for a while ({@link #DRAG_TICKS}): pulled down and towards it, the air going out of them faster.
 *
 * <p>It spawns in river and swamp water after dark (and anywhere in the Overworld's water where someone has drowned lately,
 * or by a wreck: {@link MireMonsters#nearDrowning}, {@link MireMonsters#nearWreck}), and goes back to the water when it has
 * nothing to hunt.
 */
public class RiverWretch extends Monster implements GeoEntity {
	// ---- tuning ----
	static final double HEALTH = 22.0, SPEED = 0.26, DAMAGE = 4.0, ARMOR = 2.0, FOLLOW = 24.0;
	/** Its speed in the water, as a share more than its walk (its swimming is its strength). */
	static final double SWIM_BOOST = 2.6;
	/** Its speed on dry land, as a share of its walk (clumsy). */
	static final double LAND_SHARE = 0.55;
	/** The leap from the bank: its lift (blocks a tick, as vanilla's goal takes it). */
	static final float LEAP_LIFT = 0.42F;
	/** How long it drags someone under (ticks), how hard it pulls them down and towards it, and the air it takes a tick. */
	static final int DRAG_TICKS = 50;
	static final double DRAG_DOWN = 0.09, DRAG_IN = 0.05;
	static final int DRAG_AIR = 6;
	/** How far off it notices a downed body lying at the water's edge (blocks). */
	static final double DOWNED_REACH = 10.0;
	/** It only spawns this dark (0-15) in water at least this deep. */
	static final int MAX_LIGHT = 7, MIN_DEPTH = 2;

	static final RawAnimation IDLE = RawAnimation.begin().thenLoop("animation.river_drowned.idle");
	static final RawAnimation WALK = RawAnimation.begin().thenLoop("animation.river_drowned.walk");
	static final RawAnimation RUN = RawAnimation.begin().thenLoop("animation.river_drowned.run");
	static final RawAnimation SWIM = RawAnimation.begin().thenLoop("animation.river_drowned.swim");
	static final RawAnimation ATTACK = RawAnimation.begin().thenPlay("animation.river_drowned.attack");
	static final RawAnimation LUNGE = RawAnimation.begin().thenPlay("animation.river_drowned.bank_lunge");
	static final RawAnimation DRAG = RawAnimation.begin().thenPlay("animation.river_drowned.drag_under");
	static final RawAnimation EMERGE = RawAnimation.begin().thenPlay("animation.river_drowned.emerge");

	static final net.minecraft.resources.Identifier LAND_SLOW = com.jaymoskingdoms.JaymosKingdoms.id("river_wretch_on_land");

	private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
	/** Who it is dragging under, and for how many more ticks. */
	private LivingEntity dragging;
	private int dragLeft;
	private boolean wasInWater;

	public RiverWretch(EntityType<? extends RiverWretch> type, Level level) {
		super(type, level);
		this.xpReward = 8;
		this.setPathfindingMalus(PathType.WATER, 0.0F);
		this.moveControl = new SwimControl(this);
	}

	public static AttributeSupplier.Builder createAttributes() {
		return Monster.createMonsterAttributes().add(Attributes.MAX_HEALTH, HEALTH).add(Attributes.MOVEMENT_SPEED, SPEED)
			.add(Attributes.ATTACK_DAMAGE, DAMAGE).add(Attributes.ARMOR, ARMOR).add(Attributes.FOLLOW_RANGE, FOLLOW);
	}

	/** Its natural spawn: deep enough water, dark enough, in rivers and swamps; in other water only where someone drowned or by a wreck. */
	public static boolean checkSpawn(EntityType<RiverWretch> type, ServerLevelAccessor level, EntitySpawnReason reason, BlockPos pos,
		RandomSource random) {
		if (EntitySpawnReason.isSpawner(reason)) {
			return true;
		}
		if (!level.getFluidState(pos).is(FluidTags.WATER) || !level.getFluidState(pos.below(MIN_DEPTH - 1)).is(FluidTags.WATER)
			|| level.getMaxLocalRawBrightness(pos) > MAX_LIGHT) {
			return false;
		}
		var biome = level.getBiome(pos);
		boolean home = biome.is(BiomeTags.IS_RIVER) || biome.is(Biomes.SWAMP) || biome.is(Biomes.MANGROVE_SWAMP);
		ServerLevel server = level.getLevel();
		return home || MireMonsters.nearDrowning(pos, server.getGameTime()) || MireMonsters.nearWreck(server, pos);
	}

	@Override
	protected void registerGoals() {
		this.goalSelector.addGoal(1, new LeapAtTargetGoal(this, LEAP_LIFT) {
			@Override
			public boolean canUse() {
				// only from the water's edge or the shallows, at someone on the bank (it doesn't hop about on land)
				return RiverWretch.this.dragging == null && (RiverWretch.this.isInWater() || RiverWretch.this.wasInWater) && super.canUse();
			}

			@Override
			public void start() {
				super.start();
				RiverWretch.this.triggerAnim("action", "lunge");
			}
		});
		this.goalSelector.addGoal(2, new MeleeAttackGoal(this, 1.0, true));
		this.goalSelector.addGoal(5, new BackToWater());
		this.goalSelector.addGoal(6, new RandomStrollGoal(this, 0.8, 80));
		this.goalSelector.addGoal(7, new RandomLookAroundGoal(this));
		this.targetSelector.addGoal(1, new HurtByTargetGoal(this));
		this.targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, Player.class, true));
		this.targetSelector.addGoal(3, new NearestAttackableTargetGoal<>(this, AbstractVillager.class, true));
		this.targetSelector.addGoal(4, new NearestAttackableTargetGoal<>(this, LivingEntity.class, 10, true, false,
			(target, level) -> MireMonsters.isPerson(target) && !(target instanceof RiverWretch)));
	}

	@Override
	protected PathNavigation createNavigation(Level level) {
		return new AmphibiousPathNavigation(this, level);
	}

	@Override
	public boolean canBreatheUnderwater() {
		return true;
	}

	@Override
	public boolean isPushedByFluid() {
		return false;
	}

	@Override
	protected void travelInWater(Vec3 input, double gravity, boolean falling, double previousY) {
		// it swims where it means to, not where the current takes it
		if (this.isUnderWater() || this.getTarget() != null) {
			this.moveRelative(0.02F, input);
			this.move(MoverType.SELF, this.getDeltaMovement());
			this.setDeltaMovement(this.getDeltaMovement().scale(0.9));
		} else {
			super.travelInWater(input, gravity, falling, previousY);
		}
	}

	@Override
	public void aiStep() {
		super.aiStep();
		if (!(this.level() instanceof ServerLevel level)) {
			return;
		}
		boolean inWater = this.isInWater();
		if (inWater != this.wasInWater) {
			if (!inWater && this.getTarget() != null) {
				this.triggerAnim("action", "emerge");
			}
			this.wasInWater = inWater;
		}
		// clumsy on land
		var speed = this.getAttribute(Attributes.MOVEMENT_SPEED);
		if (speed != null) {
			if (inWater) {
				speed.removeModifier(LAND_SLOW);
			} else if (!speed.hasModifier(LAND_SLOW)) {
				speed.addTransientModifier(new AttributeModifier(LAND_SLOW, LAND_SHARE - 1.0, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
			}
		}
		this.dragTick(level);
		this.fetchDowned(level);
	}

	/** Holds whoever it caught under the water: down and towards it, their air going. */
	private void dragTick(ServerLevel level) {
		if (this.dragging == null) {
			return;
		}
		LivingEntity held = this.dragging;
		if (--this.dragLeft <= 0 || !held.isAlive() || !this.isAlive() || !this.isInWater() || held.distanceToSqr(this) > 9.0
			|| held instanceof Player p && (p.isCreative() || p.isSpectator())) {
			this.dragging = null;
			return;
		}
		Vec3 in = this.position().subtract(held.position());
		Vec3 pull = in.lengthSqr() > 1.0e-4 ? in.normalize().scale(DRAG_IN) : Vec3.ZERO;
		held.setDeltaMovement(held.getDeltaMovement().add(pull.x, -DRAG_DOWN, pull.z));
		held.syncVelocity = true;
		if (held.isUnderWater() && !held.canBreatheUnderwater()) {
			held.setAirSupply(Math.max(-19, held.getAirSupply() - DRAG_AIR));
		}
		// and it goes down with them
		this.setDeltaMovement(this.getDeltaMovement().add(0.0, -DRAG_DOWN * 0.5, 0.0));
	}

	/** A body lying downed at the water's edge is taken: it goes for it and pulls it in. */
	private void fetchDowned(ServerLevel level) {
		if (this.dragging != null || this.getTarget() != null || this.tickCount % 20 != 0) {
			return;
		}
		for (LivingEntity body : level.getEntitiesOfClass(LivingEntity.class, this.getBoundingBox().inflate(DOWNED_REACH),
			e -> e != this && Downed.isDowned(e) && (e.isInWater() || near(level, e.blockPosition())))) {
			this.setTarget(body);
			return;
		}
	}

	/** Whether there's water within a block of {@code pos} (the edge of the bank). */
	private static boolean near(ServerLevel level, BlockPos pos) {
		for (BlockPos p : BlockPos.betweenClosed(pos.offset(-1, -1, -1), pos.offset(1, 0, 1))) {
			if (level.getFluidState(p).is(FluidTags.WATER)) {
				return true;
			}
		}
		return false;
	}

	@Override
	public boolean doHurtTarget(ServerLevel level, Entity target) {
		boolean hit = super.doHurtTarget(level, target);
		if (hit) {
			this.triggerAnim("action", "attack");
			if (target instanceof LivingEntity living && this.dragging == null && (living.isInWater() || Downed.isDowned(living))) {
				this.dragging = living;
				this.dragLeft = DRAG_TICKS;
				this.triggerAnim("action", "drag");
				this.playSound(SoundEvents.DROWNED_SHOOT, 1.0F, 0.6F);
			}
		}
		return hit;
	}

	@Override
	public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
		controllers.add(new AnimationController<RiverWretch>("move", 4, test -> {
			RiverWretch w = test.animatable();
			if (w.isInWater()) {
				return test.setAndContinue(test.isMoving() ? SWIM : IDLE);
			}
			return test.setAndContinue(!test.isMoving() ? IDLE : w.isAggressive() ? RUN : WALK);
		}));
		controllers.add(new AnimationController<RiverWretch>("action", test -> PlayState.STOP).triggerableAnim("attack", ATTACK)
			.triggerableAnim("lunge", LUNGE).triggerableAnim("drag", DRAG).triggerableAnim("emerge", EMERGE));
	}

	@Override
	public AnimatableInstanceCache getAnimatableInstanceCache() {
		return this.cache;
	}

	@Override
	protected SoundEvent getAmbientSound() {
		return this.isInWater() ? SoundEvents.DROWNED_AMBIENT_WATER : SoundEvents.DROWNED_AMBIENT;
	}

	@Override
	protected SoundEvent getHurtSound(DamageSource source) {
		return this.isInWater() ? SoundEvents.DROWNED_HURT_WATER : SoundEvents.DROWNED_HURT;
	}

	@Override
	protected SoundEvent getDeathSound() {
		return this.isInWater() ? SoundEvents.DROWNED_DEATH_WATER : SoundEvents.DROWNED_DEATH;
	}

	@Override
	protected SoundEvent getSwimSound() {
		return SoundEvents.DROWNED_SWIM;
	}

	@Override
	public float getVoicePitch() {
		return super.getVoicePitch() * 0.8F;
	}

	/** With nothing to hunt it goes back to the water. */
	class BackToWater extends net.minecraft.world.entity.ai.goal.Goal {
		private BlockPos water;

		BackToWater() {
			this.setFlags(java.util.EnumSet.of(Flag.MOVE));
		}

		@Override
		public boolean canUse() {
			if (RiverWretch.this.isInWater() || RiverWretch.this.getTarget() != null || RiverWretch.this.getRandom().nextInt(20) != 0) {
				return false;
			}
			BlockPos at = RiverWretch.this.blockPosition();
			for (BlockPos p : BlockPos.betweenClosed(at.offset(-10, -4, -10), at.offset(10, 2, 10))) {
				if (RiverWretch.this.level().getFluidState(p).is(FluidTags.WATER)) {
					this.water = p.immutable();
					return true;
				}
			}
			return false;
		}

		@Override
		public void start() {
			RiverWretch.this.getNavigation().moveTo(this.water.getX() + 0.5, this.water.getY(), this.water.getZ() + 0.5, 1.0);
		}

		@Override
		public boolean canContinueToUse() {
			return !RiverWretch.this.isInWater() && !RiverWretch.this.getNavigation().isDone() && RiverWretch.this.getTarget() == null;
		}
	}

	/** In the water it swims straight at where it's going, fast, up and down too; on land it walks as anything does. */
	static final class SwimControl extends MoveControl<RiverWretch> {
		SwimControl(RiverWretch wretch) {
			super(wretch);
		}

		@Override
		public void tick() {
			if (!this.mob.isInWater() || this.operation != Operation.MOVE_TO || this.mob.getNavigation().isDone()) {
				if (this.mob.isInWater() && this.operation != Operation.MOVE_TO) {
					this.mob.setSpeed(0.0F);
				}
				super.tick();
				return;
			}
			Vec3 to = new Vec3(this.wantedX - this.mob.getX(), this.wantedY - this.mob.getY(), this.wantedZ - this.mob.getZ());
			double length = to.length();
			if (length < 1.0e-3) {
				this.mob.setSpeed(0.0F);
				return;
			}
			float yaw = (float)(Mth.atan2(to.z, to.x) * Mth.RAD_TO_DEG) - 90.0F;
			this.mob.setYRot(this.rotlerp(this.mob.getYRot(), yaw, 90.0F));
			this.mob.yBodyRot = this.mob.getYRot();
			float speed = (float)(this.speedModifier * this.mob.getAttributeValue(Attributes.MOVEMENT_SPEED) * SWIM_BOOST);
			float now = Mth.lerp(0.125F, this.mob.getSpeed(), speed);
			this.mob.setSpeed(now);
			this.mob.setDeltaMovement(this.mob.getDeltaMovement().add(to.x / length * now * 0.05, to.y / length * now * 0.1, to.z / length * now * 0.05));
		}
	}
}

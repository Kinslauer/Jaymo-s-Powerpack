package com.jaymoskingdoms.monsters.mire;

import com.geckolib.animatable.GeoEntity;
import com.geckolib.animatable.instance.AnimatableInstanceCache;
import com.geckolib.animatable.manager.AnimatableManager;
import com.geckolib.animation.AnimationController;
import com.geckolib.animation.RawAnimation;
import com.geckolib.animation.object.PlayState;
import com.geckolib.util.GeckoLibUtil;
import java.util.EnumSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.npc.villager.AbstractVillager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * The mire hag (Hunter's Road 4, row B3): a stooped swamp crone who eats what the swamp drowns. Close in she rakes with her
 * claws. Farther off ({@link #THROW_FROM} to {@link #THROW_TO} blocks) she fights with the swamp itself: she goes to a muddy
 * bank within {@link #MUD_REACH} blocks (mud, or dirt, clay or grass with water beside it), stoops, gouges a clump out and
 * throws it ({@link MudClump}). Where she dug the bank is left a raw scoop ({@link MudScoopBlock}). With no mud or water in
 * reach she has only her claws: no mud from nowhere.
 */
public class MireHag extends Monster implements GeoEntity {
	// ---- tuning ----
	static final double HEALTH = 30.0, SPEED = 0.24, DAMAGE = 5.0, ARMOR = 2.0, FOLLOW = 28.0;
	/** She throws at a foe this far off (blocks), from a bank no farther than this from her. */
	static final double THROW_FROM = 4.5, THROW_TO = 16.0, MUD_REACH = 6.0;
	/** The scoop-and-throw: its length (ticks, as its animation), when the clump comes out of the bank and when it leaves her hand. */
	static final int SCOOP_TICKS = 29, GOUGE_AT = 14, THROW_AT = 23;
	/** How soon she can throw again (ticks), and how fast the clump flies and how wide it strays. */
	static final int THROW_COOLDOWN = 50;
	static final float CLUMP_SPEED = 1.2F, CLUMP_SPREAD = 4.0F;
	/** She stoops for mud standing within this of the bank (blocks). */
	static final double STOOP_REACH = 2.4;
	/** She spawns only this dark (0-15). */
	static final int MAX_LIGHT = 7;

	static final RawAnimation IDLE = RawAnimation.begin().thenLoop("animation.mire_hag.idle");
	static final RawAnimation WALK = RawAnimation.begin().thenLoop("animation.mire_hag.walk");
	static final RawAnimation RUN = RawAnimation.begin().thenLoop("animation.mire_hag.run");
	static final RawAnimation ATTACK = RawAnimation.begin().thenPlay("animation.mire_hag.attack");
	static final RawAnimation SCOOP_AND_THROW = RawAnimation.begin().thenPlay("animation.mire_hag.scoop_and_throw");

	/** Whether she has a clump in her hand (the model's mud_clump bone shows it). */
	static final EntityDataAccessor<Boolean> HOLDING = SynchedEntityData.defineId(MireHag.class, EntityDataSerializers.BOOLEAN);

	private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
	private long throwReady;

	public MireHag(EntityType<? extends MireHag> type, Level level) {
		super(type, level);
		this.xpReward = 10;
	}

	public static AttributeSupplier.Builder createAttributes() {
		return Monster.createMonsterAttributes().add(Attributes.MAX_HEALTH, HEALTH).add(Attributes.MOVEMENT_SPEED, SPEED)
			.add(Attributes.ATTACK_DAMAGE, DAMAGE).add(Attributes.ARMOR, ARMOR).add(Attributes.FOLLOW_RANGE, FOLLOW);
	}

	/** Her natural spawn: the monsters' rules, in the dark, with water within a few blocks. */
	public static boolean checkSpawn(EntityType<MireHag> type, ServerLevelAccessor level, EntitySpawnReason reason, BlockPos pos, RandomSource random) {
		if (EntitySpawnReason.isSpawner(reason)) {
			return true;
		}
		if (!Monster.checkMonsterSpawnRules(type, level, reason, pos, random) || level.getMaxLocalRawBrightness(pos) > MAX_LIGHT) {
			return false;
		}
		for (BlockPos p : BlockPos.betweenClosed(pos.offset(-4, -2, -4), pos.offset(4, 1, 4))) {
			if (level.getFluidState(p).is(FluidTags.WATER)) {
				return true;
			}
		}
		return false;
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
		super.defineSynchedData(builder);
		builder.define(HOLDING, false);
	}

	public boolean holding() {
		return this.entityData.get(HOLDING);
	}

	@Override
	protected void registerGoals() {
		this.goalSelector.addGoal(0, new FloatGoal(this));
		this.goalSelector.addGoal(1, new ScoopAndThrow());
		this.goalSelector.addGoal(2, new MeleeAttackGoal(this, 1.1, true));
		this.goalSelector.addGoal(6, new WaterAvoidingRandomStrollGoal(this, 0.8));
		this.goalSelector.addGoal(7, new RandomLookAroundGoal(this));
		this.targetSelector.addGoal(1, new HurtByTargetGoal(this));
		this.targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, Player.class, true));
		this.targetSelector.addGoal(3, new NearestAttackableTargetGoal<>(this, AbstractVillager.class, true));
	}

	@Override
	public boolean doHurtTarget(ServerLevel level, Entity target) {
		boolean hit = super.doHurtTarget(level, target);
		if (hit) {
			this.triggerAnim("action", "attack");
		}
		return hit;
	}

	/** Whether {@code state} at {@code pos} is a bank she can gouge mud out of: mud, or wet earth (water beside it), open above. */
	static boolean muddy(Level level, BlockPos pos, BlockState state) {
		if (!level.getBlockState(pos.above()).isAir() && !level.getFluidState(pos.above()).is(FluidTags.WATER)) {
			return false;
		}
		if (state.is(Blocks.MUD)) {
			return true;
		}
		if (!(state.is(Blocks.DIRT) || state.is(Blocks.GRASS_BLOCK) || state.is(Blocks.CLAY) || state.is(Blocks.COARSE_DIRT)
			|| state.is(Blocks.MUDDY_MANGROVE_ROOTS))) {
			return false;
		}
		for (Direction d : Direction.values()) {
			if (d != Direction.DOWN && level.getFluidState(pos.relative(d)).is(FluidTags.WATER)) {
				return true;
			}
		}
		return false;
	}

	/** The nearest bank within reach of her, or null. */
	private BlockPos bank() {
		BlockPos at = this.blockPosition();
		int r = (int)Math.ceil(MUD_REACH);
		BlockPos best = null;
		double bestDist = Double.MAX_VALUE;
		for (BlockPos p : BlockPos.betweenClosed(at.offset(-r, -2, -r), at.offset(r, 1, r))) {
			double d = p.distToCenterSqr(this.position());
			if (d < bestDist && d <= MUD_REACH * MUD_REACH && muddy(this.level(), p, this.level().getBlockState(p))) {
				best = p.immutable();
				bestDist = d;
			}
		}
		return best;
	}

	@Override
	public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
		controllers.add(new AnimationController<MireHag>("move", 4,
			test -> test.setAndContinue(!test.isMoving() ? IDLE : test.animatable().isAggressive() ? RUN : WALK)));
		controllers.add(new AnimationController<MireHag>("action", test -> PlayState.STOP).triggerableAnim("attack", ATTACK)
			.triggerableAnim("scoop", SCOOP_AND_THROW));
	}

	@Override
	public AnimatableInstanceCache getAnimatableInstanceCache() {
		return this.cache;
	}

	@Override
	protected SoundEvent getAmbientSound() {
		return SoundEvents.WITCH_AMBIENT;
	}

	@Override
	protected SoundEvent getHurtSound(DamageSource source) {
		return SoundEvents.WITCH_HURT;
	}

	@Override
	protected SoundEvent getDeathSound() {
		return SoundEvents.WITCH_DEATH;
	}

	@Override
	public float getVoicePitch() {
		return super.getVoicePitch() * 0.75F;
	}

	/** Goes to the bank, stoops, gouges out a clump (leaving the scoop) and throws it at her foe. */
	class ScoopAndThrow extends Goal {
		private BlockPos bank;
		private int ticks;
		private boolean stooping;

		ScoopAndThrow() {
			this.setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
		}

		@Override
		public boolean canUse() {
			LivingEntity foe = MireHag.this.getTarget();
			if (foe == null || !foe.isAlive() || MireHag.this.level().getGameTime() < MireHag.this.throwReady) {
				return false;
			}
			double d = MireHag.this.distanceToSqr(foe);
			if (d < THROW_FROM * THROW_FROM || d > THROW_TO * THROW_TO || !MireHag.this.hasLineOfSight(foe)) {
				return false;
			}
			this.bank = MireHag.this.bank();
			return this.bank != null;
		}

		@Override
		public boolean canContinueToUse() {
			LivingEntity foe = MireHag.this.getTarget();
			return foe != null && foe.isAlive() && this.bank != null && (this.stooping ? this.ticks < SCOOP_TICKS
				: MireHag.this.distanceToSqr(foe) <= THROW_TO * THROW_TO);
		}

		@Override
		public void start() {
			this.ticks = 0;
			this.stooping = false;
			MireHag.this.getNavigation().moveTo(this.bank.getX() + 0.5, this.bank.getY() + 1, this.bank.getZ() + 0.5, 1.0);
		}

		@Override
		public void stop() {
			MireHag.this.entityData.set(HOLDING, false);
			MireHag.this.throwReady = MireHag.this.level().getGameTime() + THROW_COOLDOWN;
			this.bank = null;
		}

		@Override
		public boolean requiresUpdateEveryTick() {
			return true;
		}

		@Override
		public void tick() {
			LivingEntity foe = MireHag.this.getTarget();
			if (foe == null || !(MireHag.this.level() instanceof ServerLevel level)) {
				return;
			}
			if (!this.stooping) {
				if (Vec3.atCenterOf(this.bank).distanceToSqr(MireHag.this.position()) <= STOOP_REACH * STOOP_REACH) {
					this.stooping = true;
					MireHag.this.getNavigation().stop();
					MireHag.this.triggerAnim("action", "scoop");
				} else if (MireHag.this.getNavigation().isDone()) {
					this.bank = null;
				}
				return;
			}
			this.ticks++;
			if (this.ticks < GOUGE_AT) {
				MireHag.this.getLookControl().setLookAt(Vec3.atCenterOf(this.bank));
			} else {
				MireHag.this.getLookControl().setLookAt(foe, 30.0F, 30.0F);
			}
			if (this.ticks == GOUGE_AT) {
				BlockState was = level.getBlockState(this.bank);
				if (!muddy(level, this.bank, was)) {
					this.bank = null;
					return;
				}
				level.setBlockAndUpdate(this.bank, MireMonsters.MUD_SCOOP.defaultBlockState());
				level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.MUD.defaultBlockState()), this.bank.getX() + 0.5,
					this.bank.getY() + 0.9, this.bank.getZ() + 0.5, 12, 0.3, 0.1, 0.3, 0.05);
				MireHag.this.playSound(SoundEvents.MUD_BREAK, 1.0F, 0.7F);
				MireHag.this.entityData.set(HOLDING, true);
			}
			if (this.ticks == THROW_AT && MireHag.this.holding()) {
				MudClump clump = new MudClump(level, MireHag.this);
				Vec3 from = MireHag.this.getEyePosition();
				clump.setPos(from.x, from.y - 0.2, from.z);
				double dx = foe.getX() - from.x, dz = foe.getZ() - from.z;
				double dy = foe.getY(0.5) - (from.y - 0.2) + Math.sqrt(dx * dx + dz * dz) * 0.12;
				clump.shoot(dx, dy, dz, CLUMP_SPEED, CLUMP_SPREAD);
				level.addFreshEntity(clump);
				MireHag.this.playSound(SoundEvents.WITCH_THROW, 1.0F, 0.6F);
				MireHag.this.entityData.set(HOLDING, false);
			}
		}
	}
}

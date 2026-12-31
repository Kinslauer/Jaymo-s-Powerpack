package com.jaymoskingdoms.monsters.corpse;

import com.geckolib.animatable.GeoEntity;
import com.geckolib.animatable.instance.AnimatableInstanceCache;
import com.geckolib.animatable.manager.AnimatableManager;
import com.geckolib.animation.AnimationController;
import com.geckolib.animation.RawAnimation;
import com.geckolib.animation.object.PlayState;
import com.geckolib.util.GeckoLibUtil;
import com.jaymoskingdoms.KitchenCompat;
import com.jaymoskingdoms.Loaded;
import com.jaymoskingdoms.PowersCompat;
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
import net.minecraft.util.RandomSource;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.SpawnGroupData;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.LeapAtTargetGoal;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.npc.villager.AbstractVillager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.jspecify.annotations.Nullable;

/**
 * A grave-gnawer (Hunter's Road 3, row B1), and with its own type the spined pack leader: a hunched, long-armed corpse-eater
 * that runs in packs after dark. Kitchen leads it to the dead (it is in Kitchen's scavengers tag) and it tears into a body a
 * limb at a time; a pack comes in from the dark where bodies have lain a while ({@link CorpseEaters}). It leaps at its prey
 * from a few blocks off (vanilla's leap, which Powers tells with a gold glint and makes unblockable); one hurt calls the rest
 * of its pack onto whoever did it, and the pack keeps close to its leader.
 *
 * <p><b>Knitting back.</b> Brought low ({@link #KNIT_AT} of its health) but not killed, it is knocked down and wrenches its
 * bones back into place while it lies, then gets up mended ({@link #KNIT_TO}). With Jaymo's Kitchen it goes down as a ragdoll,
 * thrown away from the blow with its limbs flailing, and mends once it has got up ({@link GnawerRagdoll}); without, it drops
 * where it stands for {@link #KNIT_TICKS}. It won't if it is burning or
 * dusted with the hunters' stopper ({@link PowersCompat#unhealed}), fire or the dust during it stops it, and a blow while it
 * lies there can finish it. At most {@link #KNITS_MOST} times in its life.
 */
public class GraveGnawer extends Monster implements GeoEntity {
	// ---- tuning ----
	static final double HEALTH = 10.0, SPEED = 0.3, DAMAGE = 2.5, ARMOR = 0.0, FOLLOW = 32.0;
	static final double LEADER_HEALTH = 20.0, LEADER_DAMAGE = 4.0, LEADER_ARMOR = 2.0;
	/** Its leap: how high it throws itself (vanilla's leap, from up to its reach). */
	static final float LEAP_RISE = 0.4F;
	/** Hurt, it calls the pack within this far onto whoever hurt it; without a fight, it keeps within this far of its leader. */
	static final double CALL_REACH = 20.0, PACK_KEEP = 10.0, LEADER_SEEK = 32.0;
	/** Guarding corpses: corpses within attraction range draw it to attack any living thing within guard range of them. */
	static final double CORPSE_ATTRACTION_RANGE = 32.0, CORPSE_GUARD_RANGE = 16.0, CORPSE_SMELL_RANGE = 40.0;
	/** Patrol legs around its nest (blocks), and how far past {@link CorpseEaters#PATROL_RADIUS} it breaks off to return. */
	static final int PATROL_STEP_MIN = 20, PATROL_STEP_MAX = 36, PATROL_LEASH = CorpseEaters.PATROL_RADIUS + 24;
	/**
	 * Keeping to the open (Andy, 2026-12-31): it follows a chase at most this far (blocks) under a roof of rock from the last spot
	 * it stood out under the sky, then turns back; strayed (past its leash, deep underground, or out of its catacomb) for this many
	 * of its five-second looks running and out of every player's sight within {@link #SEEN_REACH}, it slinks off for good.
	 */
	static final int CAVE_CHASE = 16, STRAY_GIVE_UP = 18;
	static final double SEEN_REACH = 64.0;
	/** With no hive: how far out from a kingdom's land it lurks (blocks); by day it keeps to the outer half of that; how often it looks for its next spot (ticks). */
	static final int LURK_BAND = 100, LURK_IN = 8, LURK_LOOK = 20;
	/** Knitting back: below this share of its health, for this long (ticks), mended to this share, at most this often. */
	static final float KNIT_AT = 0.3F, KNIT_TO = 0.6F;
	static final int KNIT_TICKS = 70, KNITS_MOST = 2;
	/**
	 * Knocked down as a ragdoll: thrown this fast away from the blow and up (blocks a tick); its limbs flung about this
	 * hard every other tick for the first {@link #FLAIL_TICKS}, weakening, then twitching till {@link #TWITCH_TICKS}; up and
	 * mended by {@link #DOWN_MOST} whatever.
	 */
	static final double KNOCK_FLAT = 0.45, KNOCK_LIFT = 0.35, FLAIL = 0.28, TWITCH = 0.09;
	static final int FLAIL_TICKS = 18, TWITCH_TICKS = 50, DOWN_MOST = 240;

	static final EntityDataAccessor<Boolean> FEEDING = SynchedEntityData.defineId(GraveGnawer.class, EntityDataSerializers.BOOLEAN);
	static final EntityDataAccessor<Boolean> KNITTING = SynchedEntityData.defineId(GraveGnawer.class, EntityDataSerializers.BOOLEAN);

	private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
	private final RawAnimation idle, walk, run, feed, knit, attack, lunge, roar;
	private int knitTicks, knits;
	/** Knocked down as Kitchen's ragdoll (not its own lying-down), and how long since. */
	private boolean ragdolled;
	private int downTicks;
	private @Nullable BlockPos nestPos;
	/** The last spot it stood out under the sky ({@link CorpseEaters#underground}), and how many looks running it has been strayed. */
	private @Nullable BlockPos lastOpen;
	private int strayed;
	/** The catacomb it was put in (the maze's corner, {@link com.jaymoskingdoms.Catacombs#box}): it is its hive, and it never leaves. */
	private @Nullable BlockPos catacomb;

	public GraveGnawer(EntityType<? extends GraveGnawer> type, Level level) {
		super(type, level);
		this.xpReward = this.leader() ? 14 : 6;
		String a = "animation." + (this.leader() ? "grave_gnawer_leader" : "grave_gnawer") + ".";
		this.idle = RawAnimation.begin().thenLoop(a + "idle");
		this.walk = RawAnimation.begin().thenLoop(a + "walk");
		this.run = RawAnimation.begin().thenLoop(a + "run");
		this.feed = RawAnimation.begin().thenLoop(a + "feed");
		this.knit = RawAnimation.begin().thenPlayAndHold(a + "knit_back");
		this.attack = RawAnimation.begin().thenPlay(a + "attack");
		this.lunge = RawAnimation.begin().thenPlay(a + "lunge");
		this.roar = RawAnimation.begin().thenPlay(a + (this.leader() ? "roar" : "attack"));
	}

	public static AttributeSupplier.Builder createAttributes(boolean leader) {
		return Monster.createMonsterAttributes().add(Attributes.MAX_HEALTH, leader ? LEADER_HEALTH : HEALTH).add(Attributes.MOVEMENT_SPEED, SPEED)
			.add(Attributes.ATTACK_DAMAGE, leader ? LEADER_DAMAGE : DAMAGE).add(Attributes.ARMOR, leader ? LEADER_ARMOR : ARMOR)
			.add(Attributes.FOLLOW_RANGE, FOLLOW).add(Attributes.KNOCKBACK_RESISTANCE, leader ? 0.4 : 0.0);
	}

	/** Out at night on open ground within {@link CorpseEaters#PATROL_RADIUS} of a surface corpse nest. */
	public static boolean checkSpawn(EntityType<GraveGnawer> type, ServerLevelAccessor level, EntitySpawnReason reason, BlockPos pos, RandomSource random) {
		if (EntitySpawnReason.isSpawner(reason)) {
			return true;
		}
		return Monster.checkMonsterSpawnRules(type, level, reason, pos, random) && level.getLevel().isDarkOutside() && level.canSeeSky(pos)
			&& CorpseEaters.surfaceNestNear(level.getLevel(), pos, CorpseEaters.PATROL_RADIUS) != null;
	}

	/** The spined pack leader (its own type). */
	public boolean leader() {
		return this.getType() == CorpseEaters.GRAVE_GNAWER_LEADER;
	}

	/** The surface corpse nest this gnawer patrols around, or null if displaced/homeless. */
	public @Nullable BlockPos nest() {
		return this.nestPos;
	}

	/** Anchors this gnawer to patrol within {@link CorpseEaters#PATROL_RADIUS} of {@code pos} (never one of a catacomb's). */
	public void setNest(@Nullable BlockPos pos) {
		this.nestPos = pos == null || this.catacomb != null ? null : pos.immutable();
	}

	/** Binds it to the catacomb whose maze starts at {@code origin}: it keeps to it and takes no surface hive. */
	public void setCatacomb(@Nullable BlockPos origin) {
		this.catacomb = origin == null ? null : origin.immutable();
		if (origin != null) {
			this.nestPos = null;
		}
	}

	public @Nullable BlockPos catacomb() {
		return this.catacomb;
	}

	/** The last spot it stood out under the sky (set as it goes; settable for the game tests). */
	public @Nullable BlockPos lastOpen() {
		return this.lastOpen;
	}

	public void setLastOpen(@Nullable BlockPos pos) {
		this.lastOpen = pos == null ? null : pos.immutable();
	}

	/**
	 * Whether it may go after {@code target}: a catacomb's own only inside their catacomb; the rest anywhere out under the sky,
	 * and under a roof of rock only within {@link #CAVE_CHASE} of the last spot they stood in the open.
	 */
	public boolean mayChase(LivingEntity target) {
		if (this.catacomb != null) {
			return com.jaymoskingdoms.Catacombs.box(this.catacomb).inflate(1.0).contains(target.position());
		}
		if (!CorpseEaters.underground(target.level(), target.blockPosition())) {
			return true;
		}
		return this.lastOpen != null && target.blockPosition().distSqr(this.lastOpen) <= (double) CAVE_CHASE * CAVE_CHASE;
	}

	/** Whether it is further under a roof of rock than it goes: past {@link #CAVE_CHASE} from the open, or never out in it. */
	private boolean deepUnder(ServerLevel level) {
		BlockPos here = this.blockPosition();
		return CorpseEaters.underground(level, here) && (this.lastOpen == null || here.distSqr(this.lastOpen) > (double) CAVE_CHASE * CAVE_CHASE);
	}

	@Override
	public void setTarget(@Nullable LivingEntity target) {
		if (target != null && this.level() instanceof ServerLevel && !this.mayChase(target)) {
			return;
		}
		super.setTarget(target);
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
		super.defineSynchedData(builder);
		builder.define(FEEDING, false);
		builder.define(KNITTING, false);
	}

	public boolean feeding() {
		return this.entityData.get(FEEDING);
	}

	public boolean knitting() {
		return this.entityData.get(KNITTING);
	}

	@Override
	protected void registerGoals() {
		this.goalSelector.addGoal(0, new FloatGoal(this));
		this.goalSelector.addGoal(1, new LieKnitting());
		this.goalSelector.addGoal(1, new BackOut());
		this.goalSelector.addGoal(2, new Lunge());
		this.goalSelector.addGoal(3, new MeleeAttackGoal(this, 1.2, true));
		this.goalSelector.addGoal(5, new KeepToLeader());
		this.goalSelector.addGoal(6, new PatrolNestGoal());
		this.goalSelector.addGoal(6, new LurkRealmGoal());
		this.goalSelector.addGoal(7, new WaterAvoidingRandomStrollGoal(this, 0.8) {
			@Override
			public boolean canUse() {
				return GraveGnawer.this.nestPos == null && super.canUse();
			}
		});
		this.goalSelector.addGoal(8, new RandomLookAroundGoal(this));
		this.targetSelector.addGoal(1, new HurtByTargetGoal(this, GraveGnawer.class).setAlertOthers());
		this.targetSelector.addGoal(2, new CorpseGuardTargetGoal());
		this.targetSelector.addGoal(3, new NearestAttackableTargetGoal<>(this, Player.class, true));
		this.targetSelector.addGoal(4, new NearestAttackableTargetGoal<>(this, AbstractVillager.class, true));
	}

	@Override
	public @Nullable SpawnGroupData finalizeSpawn(ServerLevelAccessor level, DifficultyInstance difficulty, EntitySpawnReason reason,
		@Nullable SpawnGroupData data) {
		SpawnGroupData result = super.finalizeSpawn(level, difficulty, reason, data);
		if (this.nestPos == null && this.catacomb == null) {
			this.setNest(CorpseEaters.surfaceNestNear(level.getLevel(), this.blockPosition(), CorpseEaters.ADOPT_REACH));
		}
		if (!CorpseEaters.underground(level, this.blockPosition())) {
			this.lastOpen = this.blockPosition();
		}
		return result;
	}

	@Override
	protected void addAdditionalSaveData(ValueOutput output) {
		super.addAdditionalSaveData(output);
		if (this.nestPos != null) {
			output.putLong("NestPos", this.nestPos.asLong());
		}
		if (this.lastOpen != null) {
			output.putLong("LastOpen", this.lastOpen.asLong());
		}
		if (this.catacomb != null) {
			output.putLong("Catacomb", this.catacomb.asLong());
		}
	}

	@Override
	protected void readAdditionalSaveData(ValueInput input) {
		super.readAdditionalSaveData(input);
		this.nestPos = input.getLong("NestPos").map(BlockPos::of).orElse(null);
		this.lastOpen = input.getLong("LastOpen").map(BlockPos::of).orElse(null);
		this.catacomb = input.getLong("Catacomb").map(BlockPos::of).orElse(null);
	}

	@Override
	public void aiStep() {
		super.aiStep();
		if (!(this.level() instanceof ServerLevel level)) {
			return;
		}
		if (this.tickCount % 10 == 0) {
			this.entityData.set(FEEDING, CorpseEaters.feeding(this));
		}
		if (this.tickCount % 10 == 5 && !this.isNoAi()) {
			this.keepToOpen(level);
		}
		if (this.tickCount % 100 == 0) {
			if (this.catacomb == null && this.nestPos == null) {
				this.setNest(CorpseEaters.surfaceNestNear(level, this.blockPosition(), CorpseEaters.ADOPT_REACH));
			} else if (this.nestPos != null && Loaded.made(level, this.nestPos) && !level.getBlockState(this.nestPos).is(CorpseEaters.CORPSE_NEST)) {
				CorpseEaters.forgetNest(level, this.nestPos);
				this.nestPos = null;
			}
			if (!this.isNoAi() && this.straying(level)) {
				// strayed: it breaks off and makes for home; one that can't get back, with nobody to see, slinks off
				super.setTarget(null);
				if (++this.strayed >= STRAY_GIVE_UP && !this.seen(level)) {
					this.discard();
					return;
				}
			} else {
				this.strayed = 0;
			}
		}
		if (this.knitTicks > 0) {
			// fire or the stopper's dust and the bones won't take
			if (this.isOnFire() || PowersCompat.unhealed(this)) {
				this.knitTicks = 0;
				this.ragdolled = false;
				this.entityData.set(KNITTING, false);
				return;
			}
			if (this.tickCount % 8 == 0) {
				level.playSound(null, this.blockPosition(), SoundEvents.SKELETON_STEP, this.getSoundSource(), 0.8F, 0.5F + this.random.nextFloat() * 0.3F);
				level.sendParticles(PowersCompat.blood(0x4A1A12, 1.0F), this.getX(), this.getY() + 0.4, this.getZ(), 3, 0.3, 0.2, 0.3, 0.0);
			}
			if (this.ragdolled) {
				// thrown down limp: it flails as it goes, twitches as the bones take, and mends once it has got up
				this.downTicks++;
				if (this.downTicks <= FLAIL_TICKS && this.downTicks % 2 == 0) {
					GnawerRagdoll.thrash(this, FLAIL * (1.0 - 0.6 * this.downTicks / FLAIL_TICKS));
				} else if (this.downTicks <= TWITCH_TICKS && this.downTicks % 8 == 4) {
					GnawerRagdoll.thrash(this, TWITCH);
				}
				if ((this.downTicks > 2 && !GnawerRagdoll.down(this)) || this.downTicks >= DOWN_MOST) {
					this.mend();
				}
			} else if (--this.knitTicks == 0) {
				this.mend();
			}
		}
	}

	/**
	 * Every half second: notes where it last stood in the open; under a roof of rock it lets go of a chase it may not follow
	 * ({@link #mayChase}) or one that has drawn it in past {@link #CAVE_CHASE}, and {@link BackOut} takes it out again.
	 */
	private void keepToOpen(ServerLevel level) {
		LivingEntity target = this.getTarget();
		if (this.catacomb != null) {
			if (target != null && !this.mayChase(target)) {
				super.setTarget(null);
			}
			return;
		}
		BlockPos here = this.blockPosition();
		if (!CorpseEaters.underground(level, here)) {
			this.lastOpen = here;
			return;
		}
		boolean deep = this.deepUnder(level);
		if (target != null && (deep || !this.mayChase(target))) {
			super.setTarget(null);
		}
	}

	/**
	 * Whether it has strayed from its ground: a catacomb's own out of its catacomb (sent back to its middle), the rest deep under
	 * a roof of rock or more than {@link #PATROL_LEASH} across from their hive.
	 */
	private boolean straying(ServerLevel level) {
		if (this.catacomb != null) {
			net.minecraft.world.phys.AABB box = com.jaymoskingdoms.Catacombs.box(this.catacomb);
			if (box.contains(this.position())) {
				return false;
			}
			if (this.getNavigation().isDone()) {
				this.getNavigation().moveTo(box.getCenter().x, box.minY + 1.0, box.getCenter().z, 1.0);
			}
			return true;
		}
		return this.deepUnder(level)
			|| this.nestPos != null && CorpseEaters.horizontalSqr(this.blockPosition(), this.nestPos) > (long) PATROL_LEASH * PATROL_LEASH;
	}

	/** Whether a player (not watching as a spectator) within {@link #SEEN_REACH} can see it. */
	private boolean seen(ServerLevel level) {
		for (Player p : level.players()) {
			if (!p.isSpectator() && p.distanceToSqr(this) <= SEEN_REACH * SEEN_REACH && p.hasLineOfSight(this)) {
				return true;
			}
		}
		return false;
	}

	/** Its bones knit: up, and back to {@link #KNIT_TO} of its health. */
	private void mend() {
		this.knitTicks = 0;
		this.ragdolled = false;
		this.entityData.set(KNITTING, false);
		this.setHealth(Math.max(this.getHealth(), this.getMaxHealth() * KNIT_TO));
		this.playSound(SoundEvents.ZOMBIE_INFECT, 1.0F, 0.6F);
	}

	@Override
	public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
		boolean hurt = super.hurtServer(level, source, amount);
		if (hurt && this.isAlive() && this.knitTicks == 0 && this.knits < KNITS_MOST && this.getHealth() <= this.getMaxHealth() * KNIT_AT
			&& !this.isOnFire() && !PowersCompat.unhealed(this) && !source.is(net.minecraft.tags.DamageTypeTags.IS_FIRE)) {
			this.knits++;
			this.knitTicks = KNIT_TICKS;
			this.getNavigation().stop();
			this.downTicks = 0;
			this.ragdolled = GnawerRagdoll.throwDown(this, source.getSourcePosition(), KNOCK_FLAT, KNOCK_LIFT);
			if (!this.ragdolled) {
				this.entityData.set(KNITTING, true);
			}
			this.playSound(SoundEvents.SKELETON_HURT, 1.0F, 0.5F);
		}
		if (hurt && this.isAlive() && source.getEntity() instanceof LivingEntity by) {
			this.callPack(level, by);
		}
		return hurt;
	}

	/** The rest of its pack round it turn on {@code foe}. */
	private void callPack(ServerLevel level, LivingEntity foe) {
		for (GraveGnawer kin : level.getEntitiesOfClass(GraveGnawer.class, this.getBoundingBox().inflate(CALL_REACH), g -> g != this && g.isAlive())) {
			if (kin.getTarget() == null && !(foe instanceof GraveGnawer)) {
				kin.setTarget(foe);
			}
		}
	}

	@Override
	public boolean doHurtTarget(ServerLevel level, net.minecraft.world.entity.Entity target) {
		boolean hit = super.doHurtTarget(level, target);
		if (hit) {
			this.triggerAnim("action", "attack");
		}
		return hit;
	}

	@Override
	public boolean isImmobile() {
		return super.isImmobile() || this.knitting();
	}

	@Override
	public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
		controllers.add(new AnimationController<GraveGnawer>("move", 4, test -> {
			GraveGnawer g = test.animatable();
			if (g.knitting()) {
				return test.setAndContinue(g.knit);
			}
			if (g.feeding()) {
				return test.setAndContinue(g.feed);
			}
			return test.setAndContinue(!test.isMoving() ? g.idle : g.isAggressive() ? g.run : g.walk);
		}));
		controllers.add(new AnimationController<GraveGnawer>("action", test -> PlayState.STOP).triggerableAnim("attack", this.attack)
			.triggerableAnim("lunge", this.lunge).triggerableAnim("roar", this.roar));
	}

	@Override
	public AnimatableInstanceCache getAnimatableInstanceCache() {
		return this.cache;
	}

	@Override
	protected SoundEvent getAmbientSound() {
		return SoundEvents.HUSK_AMBIENT;
	}

	@Override
	protected SoundEvent getHurtSound(DamageSource source) {
		return SoundEvents.HUSK_HURT;
	}

	@Override
	protected SoundEvent getDeathSound() {
		return SoundEvents.HUSK_DEATH;
	}

	@Override
	public float getVoicePitch() {
		return super.getVoicePitch() * (this.leader() ? 0.6F : 0.85F);
	}

	/** Vanilla's leap (told gold and made unblockable by Powers), with the model's lunge. */
	class Lunge extends LeapAtTargetGoal {
		Lunge() {
			super(GraveGnawer.this, LEAP_RISE);
		}

		@Override
		public void start() {
			super.start();
			GraveGnawer.this.triggerAnim("action", "lunge");
		}
	}

	/** Lying where it fell while its bones knit: it does nothing else. */
	class LieKnitting extends Goal {
		LieKnitting() {
			this.setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK, Flag.JUMP));
		}

		@Override
		public boolean canUse() {
			return GraveGnawer.this.knitTicks > 0;
		}

		@Override
		public void start() {
			GraveGnawer.this.getNavigation().stop();
		}
	}

	/**
	 * Too far under a roof of rock ({@link #deepUnder}), whatever drew it there (a chase, a body Kitchen led it to): back to where
	 * it last stood in the open, before anything else it might do.
	 */
	class BackOut extends Goal {
		BackOut() {
			this.setFlags(EnumSet.of(Flag.MOVE));
		}

		@Override
		public boolean canUse() {
			GraveGnawer g = GraveGnawer.this;
			return g.catacomb == null && g.lastOpen != null && !g.knitting() && g.level() instanceof ServerLevel level && g.deepUnder(level);
		}

		@Override
		public boolean canContinueToUse() {
			return GraveGnawer.this.lastOpen != null && !GraveGnawer.this.getNavigation().isDone();
		}

		@Override
		public void start() {
			BlockPos out = GraveGnawer.this.lastOpen;
			GraveGnawer.this.getNavigation().moveTo(out.getX() + 0.5, out.getY(), out.getZ() + 0.5, 1.0);
		}
	}

	/** Whether {@code other} is a leader to keep to: of the same catacomb, or for those outside one, up in the open. */
	private boolean leads(GraveGnawer other) {
		return other.leader() && other.isAlive() && java.util.Objects.equals(this.catacomb, other.catacomb)
			&& (this.catacomb != null || !CorpseEaters.underground(other.level(), other.blockPosition()));
	}

	/** With nothing to fight or eat, a pack gnawer keeps near its nearest leader (a leader roars when it gathers them). */
	public class KeepToLeader extends Goal {
		private @Nullable GraveGnawer leader;
		private int nextLook;

		KeepToLeader() {
			this.setFlags(EnumSet.of(Flag.MOVE));
		}

		@Override
		public boolean canUse() {
			if (GraveGnawer.this.leader() || GraveGnawer.this.getTarget() != null || GraveGnawer.this.feeding() || GraveGnawer.this.tickCount < this.nextLook) {
				return false;
			}
			this.nextLook = GraveGnawer.this.tickCount + 20;
			this.leader = GraveGnawer.this.level().getEntitiesOfClass(GraveGnawer.class,
				GraveGnawer.this.getBoundingBox().inflate(LEADER_SEEK), GraveGnawer.this::leads).stream()
				.min(java.util.Comparator.comparingDouble(GraveGnawer.this::distanceToSqr)).orElse(null);
			return this.leader != null && GraveGnawer.this.distanceToSqr(this.leader) > PACK_KEEP * PACK_KEEP;
		}

		@Override
		public boolean canContinueToUse() {
			return this.leader != null && this.leader.isAlive() && GraveGnawer.this.getTarget() == null
				&& GraveGnawer.this.distanceToSqr(this.leader) > PACK_KEEP * PACK_KEEP * 0.4;
		}

		@Override
		public void start() {
			if (this.leader != null) {
				GraveGnawer.this.getNavigation().moveTo(this.leader, 1.0);
				if (GraveGnawer.this.random.nextInt(4) == 0 && GraveGnawer.this.level() instanceof ServerLevel level) {
					this.leader.triggerAnim("action", "roar");
					level.sendParticles(ParticleTypes.SMOKE, this.leader.getX(), this.leader.getEyeY(), this.leader.getZ(), 4, 0.2, 0.1, 0.2, 0.01);
				}
			}
		}

		@Override
		public void tick() {
			if (this.leader != null && GraveGnawer.this.getNavigation().isDone()) {
				GraveGnawer.this.getNavigation().moveTo(this.leader, 1.0);
			}
		}
	}

	/**
	 * Attacks any living creature (illagers, folk, monsters, beasts, players alike — never fellow gnawers) loitering around
	 * the corpses this gnawer is attracted to.
	 */
	class CorpseGuardTargetGoal extends NearestAttackableTargetGoal<LivingEntity> {
		private List<Entity> attractedCorpses = List.of();

		CorpseGuardTargetGoal() {
			super(GraveGnawer.this, LivingEntity.class, 5, true, false, null);
			this.targetConditions.selector((target, level) -> this.validAroundCorpse(target));
		}

		@Override
		protected void findTarget() {
			if (!KitchenCompat.corpsesExist() || !(GraveGnawer.this.level() instanceof ServerLevel level)) {
				this.target = null;
				return;
			}
			this.attractedCorpses = level.getEntities((Entity) null, GraveGnawer.this.getBoundingBox().inflate(CORPSE_ATTRACTION_RANGE),
				KitchenCompat::isFreeCorpse);
			if (this.attractedCorpses.isEmpty()) {
				this.target = null;
				return;
			}
			super.findTarget();
			this.attractedCorpses = List.of();
		}

		private boolean validAroundCorpse(LivingEntity candidate) {
			if (candidate instanceof GraveGnawer || candidate instanceof ArmorStand || candidate.isInvulnerable()) {
				return false;
			}
			if (candidate instanceof Player p && (p.isCreative() || p.isSpectator())) {
				return false;
			}
			double guardSqr = CORPSE_GUARD_RANGE * CORPSE_GUARD_RANGE;
			for (Entity corpse : this.attractedCorpses) {
				if (candidate.distanceToSqr(corpse) <= guardSqr) {
					return true;
				}
			}
			return false;
		}
	}

	/** Open footing about {@code dist} blocks from {@code from} along {@code angle}, out under the sky, or null. */
	static @Nullable BlockPos stepAlong(ServerLevel level, BlockPos from, double angle, int dist) {
		int x = from.getX() + (int) Math.round(Math.cos(angle) * dist);
		int z = from.getZ() + (int) Math.round(Math.sin(angle) * dist);
		return CorpseEaters.openGroundNear(level, new BlockPos(x, from.getY(), z));
	}

	/**
	 * With no hive within {@link CorpseEaters#ADOPT_REACH} (and no catacomb), it makes for the nearest kingdom or fiefdom still
	 * standing and lurks round its edge: out of any settlement's land, in the dark, under the sky, never in the lit streets or
	 * inside the walls, from {@link #LURK_IN} to {@link #LURK_BAND} blocks out from its land (by day only the outer half of that),
	 * circling it in legs. With no kingdom anywhere, it wanders as before.
	 */
	class LurkRealmGoal extends Goal {
		private @Nullable BlockPos waypoint;
		private double heading = Double.NaN;
		private int nextLook;

		LurkRealmGoal() {
			this.setFlags(EnumSet.of(Flag.MOVE));
		}

		@Override
		public boolean canUse() {
			GraveGnawer g = GraveGnawer.this;
			if (g.nestPos != null || g.catacomb != null || g.getTarget() != null || g.feeding() || g.knitting() || g.tickCount < this.nextLook) {
				return false;
			}
			// (by the clock, not every so many ticks: goals are only asked every other tick, which one going by the mob's id)
			this.nextLook = g.tickCount + LURK_LOOK;
			if (!(g.level() instanceof ServerLevel level)) {
				return false;
			}
			com.jaymoskingdoms.Faction realm = nearestRealm(level, g.blockPosition());
			this.waypoint = realm == null ? null : this.pick(level, realm);
			return this.waypoint != null;
		}

		@Override
		public boolean canContinueToUse() {
			GraveGnawer g = GraveGnawer.this;
			return this.waypoint != null && g.nestPos == null && g.getTarget() == null && !g.feeding() && !g.knitting() && !g.getNavigation().isDone();
		}

		@Override
		public void start() {
			if (this.waypoint != null) {
				GraveGnawer.this.getNavigation().moveTo(this.waypoint.getX() + 0.5, this.waypoint.getY(), this.waypoint.getZ() + 0.5, 0.9);
			}
		}

		@Override
		public void stop() {
			this.waypoint = null;
			this.nextLook = GraveGnawer.this.tickCount + LURK_LOOK + GraveGnawer.this.random.nextInt(60);
		}

		private @Nullable BlockPos pick(ServerLevel level, com.jaymoskingdoms.Faction realm) {
			BlockPos here = GraveGnawer.this.blockPosition(), seat = realm.seat();
			double land = landReach(realm);
			double from = Math.sqrt(CorpseEaters.horizontalSqr(here, seat));
			double toSeat = Math.atan2(seat.getZ() - here.getZ(), seat.getX() - here.getX());
			if (from > land + LURK_BAND) {
				// far off: it makes its way toward the kingdom, a leg at a time
				return stepAlong(level, here, toSeat + (GraveGnawer.this.random.nextDouble() - 0.5) * 0.8, PATROL_STEP_MAX);
			}
			boolean day = !level.isDarkOutside();
			double inner = land + (day ? LURK_BAND / 2.0 : LURK_IN), outer = land + LURK_BAND;
			if (Double.isNaN(this.heading)) {
				this.heading = GraveGnawer.this.random.nextBoolean() ? 1.0 : -1.0;
			}
			double round = Math.atan2(here.getZ() - seat.getZ(), here.getX() - seat.getX());
			for (int tries = 0; tries < 8; tries++) {
				// round the kingdom a little way (the way it was going), at a distance in its band
				double angle = round + this.heading * (0.05 + GraveGnawer.this.random.nextDouble() * 0.25);
				double r = inner + GraveGnawer.this.random.nextDouble() * (outer - inner);
				BlockPos goal = new BlockPos(seat.getX() + (int) Math.round(Math.cos(angle) * r), here.getY(), seat.getZ() + (int) Math.round(Math.sin(angle) * r));
				double far = Math.sqrt(CorpseEaters.horizontalSqr(here, goal));
				BlockPos ground = far <= PATROL_STEP_MAX ? CorpseEaters.openGroundNear(level, goal)
					: stepAlong(level, here, Math.atan2(goal.getZ() - here.getZ(), goal.getX() - here.getX()), PATROL_STEP_MAX);
				if (ground == null || level.getBrightness(net.minecraft.world.level.LightLayer.BLOCK, ground) > 7
					|| com.jaymoskingdoms.Factions.at(level.getServer(), level, ground) != null) {
					if (tries == 4) {
						this.heading = -this.heading;
					}
					continue;
				}
				return ground;
			}
			return null;
		}
	}

	/** The nearest kingdom or fiefdom still standing to {@code at}, across, in the same band of a stacked world, or null with none. */
	static com.jaymoskingdoms.@Nullable Faction nearestRealm(ServerLevel level, BlockPos at) {
		com.jaymoskingdoms.Faction best = null;
		long bestD = Long.MAX_VALUE;
		for (com.jaymoskingdoms.Faction f : com.jaymoskingdoms.Factions.all(level.getServer())) {
			if (f.fallen() || !f.type().isRealm()
				|| com.jaymoskingdoms.Stacked.band(level.getServer(), f.seat().getY()) != com.jaymoskingdoms.Stacked.band(level.getServer(), at.getY())) {
				continue;
			}
			long d = CorpseEaters.horizontalSqr(f.seat(), at);
			if (d < bestD) {
				bestD = d;
				best = f;
			}
		}
		return best;
	}

	/** How far a realm's land reaches from its seat, across (the furthest of its claimed chunks' middles, and half a chunk). */
	static double landReach(com.jaymoskingdoms.Faction realm) {
		long most = 0L;
		for (long packed : realm.claims()) {
			net.minecraft.world.level.ChunkPos c = net.minecraft.world.level.ChunkPos.unpack(packed);
			long dx = c.getMiddleBlockX() - realm.seat().getX(), dz = c.getMiddleBlockZ() - realm.seat().getZ();
			most = Math.max(most, dx * dx + dz * dz);
		}
		return Math.sqrt(most) + 8.0;
	}

	/**
	 * Patrols the 200-block territory around its surface corpse nest: sweeps in steady legs inside {@link CorpseEaters#PATROL_RADIUS},
	 * pulls back in if it nears or crosses the border, and turns toward unburied corpses within smell range inside its territory.
	 * Every leg ends on footing out under the sky ({@link CorpseEaters#openGroundNear}), so it never steps down into a cave.
	 */
	class PatrolNestGoal extends Goal {
		private @Nullable BlockPos waypoint;
		private double heading = Double.NaN;
		private int pauseTicks;

		PatrolNestGoal() {
			this.setFlags(EnumSet.of(Flag.MOVE));
		}

		@Override
		public boolean canUse() {
			if (GraveGnawer.this.nestPos == null || GraveGnawer.this.getTarget() != null || GraveGnawer.this.feeding() || GraveGnawer.this.knitting()) {
				return false;
			}
			if (this.pauseTicks > 0) {
				this.pauseTicks--;
				return false;
			}
			if (!(GraveGnawer.this.level() instanceof ServerLevel level)) {
				return false;
			}
			this.waypoint = pickWaypoint(level, GraveGnawer.this.nestPos);
			return this.waypoint != null;
		}

		@Override
		public boolean canContinueToUse() {
			return this.waypoint != null && GraveGnawer.this.nestPos != null && GraveGnawer.this.getTarget() == null
				&& !GraveGnawer.this.feeding() && !GraveGnawer.this.knitting() && !GraveGnawer.this.getNavigation().isDone();
		}

		@Override
		public void start() {
			if (this.waypoint != null) {
				GraveGnawer.this.getNavigation().moveTo(this.waypoint.getX() + 0.5, this.waypoint.getY(), this.waypoint.getZ() + 0.5, 0.9);
			}
		}

		@Override
		public void stop() {
			this.waypoint = null;
			this.pauseTicks = 20 + GraveGnawer.this.random.nextInt(40);
		}

		private @Nullable BlockPos pickWaypoint(ServerLevel level, BlockPos nest) {
			long radiusSqr = (long) CorpseEaters.PATROL_RADIUS * CorpseEaters.PATROL_RADIUS;
			BlockPos here = GraveGnawer.this.blockPosition();
			// Past the 200-block patrol edge: step straight back inside
			if (CorpseEaters.horizontalSqr(here, nest) > radiusSqr) {
				double back = Math.atan2(nest.getZ() - here.getZ(), nest.getX() - here.getX());
				this.heading = back;
				return stepAlong(level, here, back, PATROL_STEP_MAX);
			}
			// Drift toward an unburied corpse within smell range inside its territory
			if (KitchenCompat.corpsesExist()) {
				Entity nearest = null;
				double bestD = CORPSE_SMELL_RANGE * CORPSE_SMELL_RANGE;
				for (Entity corpse : level.getEntities((Entity) null, GraveGnawer.this.getBoundingBox().inflate(CORPSE_SMELL_RANGE),
					KitchenCompat::isFreeCorpse)) {
					if (CorpseEaters.horizontalSqr(corpse.blockPosition(), nest) > radiusSqr) {
						continue;
					}
					double d = corpse.distanceToSqr(GraveGnawer.this);
					if (d > 100.0 && d < bestD) {
						bestD = d;
						nearest = corpse;
					}
				}
				if (nearest != null) {
					double toward = Math.atan2(nearest.getZ() - here.getZ(), nearest.getX() - here.getX());
					this.heading = toward;
					BlockPos step = stepAlong(level, here, toward, Math.min(PATROL_STEP_MAX, (int) Math.sqrt(bestD)));
					if (step != null) {
						return step;
					}
				}
			}
			// Sweep steadily across the 200-block area around the nest
			if (Double.isNaN(this.heading)) {
				this.heading = GraveGnawer.this.random.nextDouble() * Math.PI * 2.0;
			}
			for (int tries = 0; tries < 6; tries++) {
				double candidateAngle = this.heading + (GraveGnawer.this.random.nextDouble() - 0.5) * 1.1;
				int dist = PATROL_STEP_MIN + GraveGnawer.this.random.nextInt(PATROL_STEP_MAX - PATROL_STEP_MIN + 1);
				int x = here.getX() + (int) Math.round(Math.cos(candidateAngle) * dist);
				int z = here.getZ() + (int) Math.round(Math.sin(candidateAngle) * dist);
				BlockPos target = new BlockPos(x, here.getY(), z);
				if (CorpseEaters.horizontalSqr(target, nest) > radiusSqr) {
					// Nearing the 200-block edge: steer back into the patrol zone
					this.heading = Math.atan2(nest.getZ() - here.getZ(), nest.getX() - here.getX())
						+ (GraveGnawer.this.random.nextDouble() - 0.5) * 1.2;
					continue;
				}
				BlockPos ground = CorpseEaters.openGroundNear(level, target);
				if (ground != null) {
					this.heading = candidateAngle;
					return ground;
				}
			}
			return null;
		}

		private @Nullable BlockPos stepAlong(ServerLevel level, BlockPos from, double angle, int dist) {
			return GraveGnawer.stepAlong(level, from, angle, dist);
		}
	}
}

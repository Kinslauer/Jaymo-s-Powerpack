package com.jaymoskingdoms.monsters.mire;

import com.geckolib.animatable.GeoEntity;
import com.geckolib.animatable.instance.AnimatableInstanceCache;
import com.geckolib.animatable.manager.AnimatableManager;
import com.geckolib.animation.AnimationController;
import com.geckolib.animation.RawAnimation;
import com.geckolib.animation.object.PlayState;
import com.geckolib.util.GeckoLibUtil;
import com.jaymoskingdoms.Downed;
import com.jaymoskingdoms.KitchenCompat;
import com.jaymoskingdoms.PowersCompat;
import java.util.EnumSet;
import net.minecraft.core.BlockPos;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.RandomSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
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
import net.minecraft.world.phys.Vec3;

/**
 * The grave hag (Hunter's Road 4, row B3): a gaunt thing in a mourning veil that comes to the graves at night to dig. Close in
 * she claws. A few blocks off ({@link #LASH_FROM} to {@link #LASH_TO}) her long barbed tongue lashes out, told first by a
 * white glint (it can be blocked, parried or dodged: Powers' tells), and what it catches is hurt and pulled in to her.
 *
 * <p>Every kill feeds her (a body that dies or goes down to her): she mends, and for a while she is quicker and harder, more
 * so with each kill close on the last, up to {@link #STREAK_MOST}; {@link #STREAK_KEPT} ticks without one and it is gone. Left
 * alone at night she goes to a body lying unburied (a Kitchen corpse) and feeds on it, mending, so burying the dead keeps her
 * hungry. She rises only near graves ({@link MireMonsters#graveNear}): our grave mounds, a tale's grave at a town's edge, or
 * The Graveyard mod's gravestones.
 */
public class GraveHag extends Monster implements GeoEntity {
	// ---- tuning ----
	static final double HEALTH = 34.0, SPEED = 0.25, DAMAGE = 5.0, ARMOR = 3.0, FOLLOW = 28.0;
	/** The tongue's reach (blocks), its wind-up and length (ticks: its animation), when it lands, and how soon again. */
	static final double LASH_FROM = 2.8, LASH_TO = 6.5;
	static final int LASH_TICKS = 17, LASH_HIT_AT = 9, LASH_COOLDOWN = 60;
	/** The tongue's harm (half hearts) and how hard it pulls its catch in (blocks a tick). */
	static final float LASH_DAMAGE = 4.0F;
	static final double LASH_PULL = 0.9, LASH_LIFT = 0.25;
	/** Kills in a row: the most that count, how long one holds (ticks), and what each gives (a share more harm and speed, and half hearts mended). */
	static final int STREAK_MOST = 4, STREAK_KEPT = 600;
	static final double STREAK_DAMAGE = 0.25, STREAK_SPEED = 0.08;
	static final float STREAK_HEAL = 6.0F;
	/** Feeding on a body: how far she smells one (blocks), how close she eats, and what she mends every second of it. */
	static final double FEED_REACH = 16.0, FEED_CLOSE = 1.8;
	static final float FEED_HEAL = 1.0F;

	static final RawAnimation IDLE = RawAnimation.begin().thenLoop("animation.grave_hag.idle");
	static final RawAnimation WALK = RawAnimation.begin().thenLoop("animation.grave_hag.walk");
	static final RawAnimation RUN = RawAnimation.begin().thenLoop("animation.grave_hag.run");
	static final RawAnimation FEED = RawAnimation.begin().thenLoop("animation.grave_hag.feed");
	static final RawAnimation ATTACK = RawAnimation.begin().thenPlay("animation.grave_hag.attack");
	static final RawAnimation LASH = RawAnimation.begin().thenPlay("animation.grave_hag.tongue_lash");
	static final RawAnimation SURGE = RawAnimation.begin().thenPlay("animation.grave_hag.kill_surge");

	static final Identifier STREAK_HARM = com.jaymoskingdoms.JaymosKingdoms.id("grave_hag_streak_harm");
	static final Identifier STREAK_PACE = com.jaymoskingdoms.JaymosKingdoms.id("grave_hag_streak_pace");

	/** Whether she is bent over a body, eating (drawn with her feed loop). */
	static final EntityDataAccessor<Boolean> FEEDING = SynchedEntityData.defineId(GraveHag.class, EntityDataSerializers.BOOLEAN);

	private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
	private int streak;
	private long streakUntil, lashReady;

	public GraveHag(EntityType<? extends GraveHag> type, Level level) {
		super(type, level);
		this.xpReward = 12;
	}

	public static AttributeSupplier.Builder createAttributes() {
		return Monster.createMonsterAttributes().add(Attributes.MAX_HEALTH, HEALTH).add(Attributes.MOVEMENT_SPEED, SPEED)
			.add(Attributes.ATTACK_DAMAGE, DAMAGE).add(Attributes.ARMOR, ARMOR).add(Attributes.FOLLOW_RANGE, FOLLOW);
	}

	/** Her natural spawn: the monsters' rules, at night, near a grave. */
	public static boolean checkSpawn(EntityType<GraveHag> type, ServerLevelAccessor level, EntitySpawnReason reason, BlockPos pos, RandomSource random) {
		if (EntitySpawnReason.isSpawner(reason)) {
			return true;
		}
		return Monster.checkMonsterSpawnRules(type, level, reason, pos, random) && level.getLevel().isDarkOutside()
			&& MireMonsters.graveNear(level, pos);
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
		super.defineSynchedData(builder);
		builder.define(FEEDING, false);
	}

	public boolean feeding() {
		return this.entityData.get(FEEDING);
	}

	@Override
	protected void registerGoals() {
		this.goalSelector.addGoal(0, new FloatGoal(this));
		this.goalSelector.addGoal(1, new Lash());
		this.goalSelector.addGoal(2, new MeleeAttackGoal(this, 1.1, true));
		this.goalSelector.addGoal(4, new Feed());
		this.goalSelector.addGoal(6, new WaterAvoidingRandomStrollGoal(this, 0.8));
		this.goalSelector.addGoal(7, new RandomLookAroundGoal(this));
		this.targetSelector.addGoal(1, new HurtByTargetGoal(this));
		this.targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, Player.class, true));
		this.targetSelector.addGoal(3, new NearestAttackableTargetGoal<>(this, AbstractVillager.class, true));
	}

	@Override
	public void aiStep() {
		super.aiStep();
		if (this.streak > 0 && this.level().getGameTime() > this.streakUntil) {
			this.streak = 0;
			this.applyStreak();
		}
	}

	@Override
	public boolean doHurtTarget(ServerLevel level, Entity target) {
		boolean down = target instanceof LivingEntity l && Downed.isDowned(l);
		boolean hit = super.doHurtTarget(level, target);
		if (hit) {
			this.triggerAnim("action", "attack");
			this.downedBy(target, down);
		}
		return hit;
	}

	/** A blow of hers that put {@code target} down (it wasn't before) counts as a kill: the folk go down, they don't die. */
	private void downedBy(Entity target, boolean wasDown) {
		if (!wasDown && target instanceof LivingEntity l && l.isAlive() && Downed.isDowned(l)) {
			this.fed();
		}
	}

	@Override
	public boolean killedEntity(ServerLevel level, LivingEntity killed, DamageSource source) {
		boolean result = super.killedEntity(level, killed, source);
		this.fed();
		return result;
	}

	/** A kill: one more in the row (up to the most), the row held a while longer, and she mends. */
	private void fed() {
		this.streak = Math.min(STREAK_MOST, this.streak + 1);
		this.streakUntil = this.level().getGameTime() + STREAK_KEPT;
		this.heal(STREAK_HEAL);
		this.applyStreak();
		this.triggerAnim("action", "surge");
		this.playSound(SoundEvents.RAVAGER_ROAR, 0.6F, 1.6F);
	}

	/** Her harm and speed for the kills in a row she has now. */
	private void applyStreak() {
		var harm = this.getAttribute(Attributes.ATTACK_DAMAGE);
		var pace = this.getAttribute(Attributes.MOVEMENT_SPEED);
		if (harm != null) {
			harm.removeModifier(STREAK_HARM);
			if (this.streak > 0) {
				harm.addTransientModifier(new AttributeModifier(STREAK_HARM, STREAK_DAMAGE * this.streak, AttributeModifier.Operation.ADD_MULTIPLIED_BASE));
			}
		}
		if (pace != null) {
			pace.removeModifier(STREAK_PACE);
			if (this.streak > 0) {
				pace.addTransientModifier(new AttributeModifier(STREAK_PACE, STREAK_SPEED * this.streak, AttributeModifier.Operation.ADD_MULTIPLIED_BASE));
			}
		}
	}

	@Override
	public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
		controllers.add(new AnimationController<GraveHag>("move", 4, test -> {
			GraveHag h = test.animatable();
			if (h.feeding()) {
				return test.setAndContinue(FEED);
			}
			return test.setAndContinue(!test.isMoving() ? IDLE : h.isAggressive() ? RUN : WALK);
		}));
		controllers.add(new AnimationController<GraveHag>("action", test -> PlayState.STOP).triggerableAnim("attack", ATTACK)
			.triggerableAnim("lash", LASH).triggerableAnim("surge", SURGE));
	}

	@Override
	public AnimatableInstanceCache getAnimatableInstanceCache() {
		return this.cache;
	}

	@Override
	protected SoundEvent getAmbientSound() {
		return SoundEvents.WITCH_CELEBRATE;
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
		return super.getVoicePitch() * 0.6F;
	}

	/** The tongue: a white glint, the lash, and whatever it catches pulled in to her. */
	class Lash extends Goal {
		private int ticks;

		Lash() {
			this.setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
		}

		@Override
		public boolean canUse() {
			LivingEntity foe = GraveHag.this.getTarget();
			if (foe == null || !foe.isAlive() || GraveHag.this.level().getGameTime() < GraveHag.this.lashReady) {
				return false;
			}
			double d = GraveHag.this.distanceToSqr(foe);
			return d >= LASH_FROM * LASH_FROM && d <= LASH_TO * LASH_TO && GraveHag.this.hasLineOfSight(foe);
		}

		@Override
		public boolean canContinueToUse() {
			return this.ticks < LASH_TICKS && GraveHag.this.getTarget() != null;
		}

		@Override
		public void start() {
			this.ticks = 0;
			GraveHag.this.getNavigation().stop();
			GraveHag.this.triggerAnim("action", "lash");
			if (GraveHag.this.level() instanceof ServerLevel level) {
				PowersCompat.tellGlint(level, GraveHag.this.getEyePosition(), false, LASH_HIT_AT, GraveHag.this);
			}
		}

		@Override
		public void stop() {
			GraveHag.this.lashReady = GraveHag.this.level().getGameTime() + LASH_COOLDOWN;
		}

		@Override
		public boolean requiresUpdateEveryTick() {
			return true;
		}

		@Override
		public void tick() {
			LivingEntity foe = GraveHag.this.getTarget();
			if (foe == null || !(GraveHag.this.level() instanceof ServerLevel level)) {
				return;
			}
			GraveHag.this.getLookControl().setLookAt(foe, 30.0F, 30.0F);
			if (++this.ticks != LASH_HIT_AT) {
				return;
			}
			double d = GraveHag.this.distanceToSqr(foe);
			if (d > (LASH_TO + 0.5) * (LASH_TO + 0.5) || !GraveHag.this.hasLineOfSight(foe)) {
				return;
			}
			boolean wasDown = Downed.isDowned(foe);
			GraveHag.this.playSound(SoundEvents.SLIME_ATTACK, 1.0F, 0.6F);
			if (foe.hurtServer(level, GraveHag.this.damageSources().mobAttack(GraveHag.this), LASH_DAMAGE)) {
				Vec3 in = GraveHag.this.position().subtract(foe.position());
				Vec3 flat = new Vec3(in.x, 0.0, in.z);
				if (flat.lengthSqr() > 1.0e-4) {
					flat = flat.normalize().scale(LASH_PULL);
					foe.setDeltaMovement(foe.getDeltaMovement().add(flat.x, LASH_LIFT, flat.z));
					foe.syncVelocity = true;
				}
				GraveHag.this.downedBy(foe, wasDown);
			}
		}
	}

	/** With nobody to hunt, she goes to a body lying unburied and eats, mending. */
	class Feed extends Goal {
		private Entity body;

		Feed() {
			this.setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
		}

		@Override
		public boolean canUse() {
			if (GraveHag.this.getTarget() != null || GraveHag.this.tickCount % 20 != 0) {
				return false;
			}
			this.body = null;
			double best = FEED_REACH * FEED_REACH;
			for (Entity e : GraveHag.this.level().getEntities(GraveHag.this, GraveHag.this.getBoundingBox().inflate(FEED_REACH), KitchenCompat::isCorpse)) {
				double d = e.distanceToSqr(GraveHag.this);
				if (d < best) {
					best = d;
					this.body = e;
				}
			}
			return this.body != null;
		}

		@Override
		public boolean canContinueToUse() {
			return this.body != null && this.body.isAlive() && GraveHag.this.getTarget() == null;
		}

		@Override
		public void start() {
			GraveHag.this.getNavigation().moveTo(this.body, 1.0);
		}

		@Override
		public void stop() {
			GraveHag.this.entityData.set(FEEDING, false);
			this.body = null;
		}

		@Override
		public void tick() {
			GraveHag.this.getLookControl().setLookAt(this.body);
			boolean close = GraveHag.this.distanceToSqr(this.body) <= FEED_CLOSE * FEED_CLOSE;
			GraveHag.this.entityData.set(FEEDING, close);
			if (!close) {
				if (GraveHag.this.getNavigation().isDone()) {
					GraveHag.this.getNavigation().moveTo(this.body, 1.0);
				}
				return;
			}
			GraveHag.this.getNavigation().stop();
			if (GraveHag.this.tickCount % 20 == 0) {
				GraveHag.this.heal(FEED_HEAL);
				GraveHag.this.playSound(SoundEvents.GENERIC_EAT.value(), 0.8F, 0.7F);
			}
		}
	}
}

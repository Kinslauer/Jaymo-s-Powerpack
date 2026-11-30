package com.jaymoskingdoms.monsters.mire;

import com.geckolib.animatable.GeoEntity;
import com.geckolib.animatable.instance.AnimatableInstanceCache;
import com.geckolib.animatable.manager.AnimatableManager;
import com.geckolib.animation.AnimationController;
import com.geckolib.animation.RawAnimation;
import com.geckolib.animation.object.PlayState;
import com.geckolib.util.GeckoLibUtil;
import com.jaymoskingdoms.Fields;
import com.jaymoskingdoms.PowersCompat;
import com.jaymoskingdoms.disasters.Mist;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.RandomSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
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
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;

/**
 * The fog-wight (Hunter's Road 4, row B4): a spirit of the low wet places, crowned with bog-wood, a cold light in its ribs.
 * It hunts only in fog or rain ({@link #weather}: the morning mist, {@link Mist#covers}, or rain where it stands); when that
 * lifts it fades away ({@link #GONE_AFTER}). While it hunts:
 * <ul>
 * <li>it draws fog in round itself ({@link #FOG_EVERY}): a fog field ({@link Fields.Kind#FOG}, the fog-cloud spell's), which
 * shortens everyone's sight inside;</li>
 * <li>inside fog (its own, or the mist; not rain alone) it can't be seen ({@link #unseenNow}), until it is hurt or strikes, for a moment;
 * the hunters' dust that stops healing (Powers' {@code jaymospowers:unhealing}) stops it hiding at all;</li>
 * <li>it throws out decoys of itself at whoever it hunts ({@link FogWisp}), and with nobody to hunt it sets a lure light out
 * in the fog, which draws villagers off the road towards it.</li>
 * </ul>
 * A spirit (kind/spirits): silver bites it.
 */
public class FogWight extends Monster implements GeoEntity {
	// ---- tuning ----
	static final double HEALTH = 36.0, SPEED = 0.26, DAMAGE = 6.0, FOLLOW = 32.0;
	/** It fades away after this long (ticks) out of fog and rain. */
	static final int GONE_AFTER = 200;
	/** How often it draws fog round itself (ticks), and the fog's size (blocks) and how long it lasts (ticks). */
	static final int FOG_EVERY = 320, FOG_TICKS = 20 * 22;
	static final double FOG_RADIUS = 7.0, FOG_LIFT = 2.6;
	/** How long it stays seen after it is hurt or strikes (ticks). */
	static final int SEEN_AFTER_HIT = 30;
	/** Decoys: how often (ticks), how many, how far off it sends them (blocks), and how near its foe must be. */
	static final int DECOY_EVERY = 260, DECOYS = 2;
	static final double DECOY_FROM = 2.5, DECOY_REACH = 20.0;
	/** The lure light: how often one is set out with nobody to hunt (ticks), how far from it, and how near a villager must be. */
	static final int LURE_EVERY = 400;
	static final double LURE_FROM = 10.0, LURE_REACH = 28.0;

	static final RawAnimation IDLE = RawAnimation.begin().thenLoop("animation.fog_wight.idle");
	static final RawAnimation WALK = RawAnimation.begin().thenLoop("animation.fog_wight.walk");
	static final RawAnimation RUN = RawAnimation.begin().thenLoop("animation.fog_wight.run");
	static final RawAnimation ATTACK = RawAnimation.begin().thenPlay("animation.fog_wight.attack");
	static final RawAnimation FOG_DRAW = RawAnimation.begin().thenPlay("animation.fog_wight.fog_draw");
	static final RawAnimation FADE = RawAnimation.begin().thenPlay("animation.fog_wight.fade");
	static final RawAnimation EMERGE = RawAnimation.begin().thenPlay("animation.fog_wight.emerge");
	static final RawAnimation DECOY = RawAnimation.begin().thenPlay("animation.fog_wight.decoy_wisp");

	private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
	private int dryTicks;
	private long seenUntil, fogReady, decoyReady, lureReady;

	public FogWight(EntityType<? extends FogWight> type, Level level) {
		super(type, level);
		this.xpReward = 14;
	}

	public static AttributeSupplier.Builder createAttributes() {
		return Monster.createMonsterAttributes().add(Attributes.MAX_HEALTH, HEALTH).add(Attributes.MOVEMENT_SPEED, SPEED)
			.add(Attributes.ATTACK_DAMAGE, DAMAGE).add(Attributes.FOLLOW_RANGE, FOLLOW);
	}

	/** Its natural spawn: on the ground of its swamps and dark woods, only in fog or rain (by day as well as by night). */
	public static boolean checkSpawn(EntityType<FogWight> type, ServerLevelAccessor level, EntitySpawnReason reason, BlockPos pos, RandomSource random) {
		if (EntitySpawnReason.isSpawner(reason)) {
			return true;
		}
		return Monster.checkAnyLightMonsterSpawnRules(type, level, reason, pos, random) && weather(level.getLevel(), pos);
	}

	/** Whether there is fog or rain at {@code pos} to hunt in. */
	static boolean weather(Level level, BlockPos pos) {
		return Mist.covers(level, Vec3.atCenterOf(pos)) || level.isRainingAt(pos.above());
	}

	/** Whether it stands in fog now: the mist, or a fog field (its own or anyone's). Rain alone lets it hunt but not hide. */
	boolean inFog() {
		return this.level() instanceof ServerLevel level && (Mist.covers(level, this.position())
			|| !Fields.at(level, this.position(), Fields.Kind.FOG).isEmpty());
	}

	@Override
	protected void registerGoals() {
		this.goalSelector.addGoal(0, new FloatGoal(this));
		this.goalSelector.addGoal(2, new MeleeAttackGoal(this, 1.1, false));
		this.goalSelector.addGoal(6, new WaterAvoidingRandomStrollGoal(this, 0.7));
		this.goalSelector.addGoal(7, new RandomLookAroundGoal(this));
		this.targetSelector.addGoal(1, new HurtByTargetGoal(this));
		this.targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, Player.class, true));
		this.targetSelector.addGoal(3, new NearestAttackableTargetGoal<>(this, AbstractVillager.class, true));
	}

	/** Whether it is hidden this tick: in fog, not lately hurt or striking, and not dusted. */
	private boolean unseenNow(ServerLevel level) {
		return this.inFog() && level.getGameTime() >= this.seenUntil && !PowersCompat.unhealed(this);
	}

	@Override
	public void aiStep() {
		super.aiStep();
		if (!(this.level() instanceof ServerLevel level) || !this.isAlive()) {
			return;
		}
		long now = level.getGameTime();
		// out of fog and rain it goes
		if (weather(level, this.blockPosition())) {
			this.dryTicks = 0;
		} else if (++this.dryTicks >= GONE_AFTER && !this.isPersistenceRequired()) {
			this.triggerAnim("action", "fade");
			this.playSound(SoundEvents.SOUL_ESCAPE.value(), 1.0F, 0.6F);
			this.discard();
			return;
		}
		boolean unseen = this.unseenNow(level);
		if (unseen != this.isInvisible()) {
			this.setInvisible(unseen);
			this.triggerAnim("action", unseen ? "fade" : "emerge");
		}
		LivingEntity foe = this.getTarget();
		if (foe != null && foe.isAlive()) {
			if (now >= this.fogReady) {
				this.fogReady = now + FOG_EVERY;
				this.triggerAnim("action", "fog_draw");
				this.playSound(SoundEvents.BREEZE_WIND_CHARGE_BURST.value(), 0.7F, 0.5F);
				Fields.add(Fields.Kind.FOG, level, this.position(), FOG_RADIUS, FOG_LIFT, FOG_TICKS, this.getUUID(), null);
			}
			if (now >= this.decoyReady && this.distanceToSqr(foe) <= DECOY_REACH * DECOY_REACH) {
				this.decoyReady = now + DECOY_EVERY;
				this.triggerAnim("action", "decoy");
				for (int i = 0; i < DECOYS; i++) {
					double a = this.getRandom().nextDouble() * Math.PI * 2.0;
					this.sendWisp(level, this.position().add(Math.cos(a) * DECOY_FROM, 0.4, Math.sin(a) * DECOY_FROM), foe, null);
				}
			}
		} else if (now >= this.lureReady) {
			this.lureReady = now + LURE_EVERY;
			this.setLure(level);
		}
	}

	/** With nobody to hunt: a lure light out in the fog, between it and a villager, to draw them in. */
	private void setLure(ServerLevel level) {
		if (!this.inFog()) {
			return;
		}
		AbstractVillager mark = level.getNearestEntity(AbstractVillager.class, net.minecraft.world.entity.ai.targeting.TargetingConditions.forNonCombat(),
			this, this.getX(), this.getY(), this.getZ(), this.getBoundingBox().inflate(LURE_REACH));
		if (mark == null) {
			return;
		}
		Vec3 toward = mark.position().subtract(this.position());
		Vec3 at = toward.lengthSqr() < LURE_FROM * LURE_FROM ? this.position().add(0, 1.2, 0)
			: this.position().add(toward.normalize().scale(LURE_FROM)).add(0.0, 1.2, 0.0);
		this.sendWisp(level, at, null, this.position());
	}

	/** A wisp of itself at {@code at}: a decoy drifting at {@code foe}, or a lure light that draws villagers to {@code home}. */
	private void sendWisp(ServerLevel level, Vec3 at, LivingEntity foe, Vec3 home) {
		FogWisp wisp = MireMonsters.FOG_WISP.create(level, EntitySpawnReason.MOB_SUMMONED);
		if (wisp == null) {
			return;
		}
		wisp.snapTo(at.x, at.y, at.z, this.getYRot(), 0.0F);
		wisp.setup(this, foe, home);
		level.addFreshEntity(wisp);
		this.playSound(SoundEvents.ALLAY_THROW, 0.6F, 0.4F);
	}

	@Override
	public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
		boolean hurt = super.hurtServer(level, source, amount);
		if (hurt) {
			this.seenUntil = level.getGameTime() + SEEN_AFTER_HIT;
		}
		return hurt;
	}

	@Override
	public boolean doHurtTarget(ServerLevel level, Entity target) {
		this.seenUntil = level.getGameTime() + SEEN_AFTER_HIT;
		boolean hit = super.doHurtTarget(level, target);
		if (hit) {
			this.triggerAnim("action", "attack");
		}
		return hit;
	}

	@Override
	public void remove(RemovalReason reason) {
		Fields.endOf(this.getUUID(), Fields.Kind.FOG);
		super.remove(reason);
	}

	@Override
	protected void addAdditionalSaveData(ValueOutput output) {
		super.addAdditionalSaveData(output);
		output.putInt("dry_ticks", this.dryTicks);
	}

	@Override
	protected void readAdditionalSaveData(ValueInput input) {
		super.readAdditionalSaveData(input);
		this.dryTicks = input.getIntOr("dry_ticks", 0);
	}

	@Override
	public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
		controllers.add(new AnimationController<FogWight>("move", 4,
			test -> test.setAndContinue(!test.isMoving() ? IDLE : test.animatable().isAggressive() ? RUN : WALK)));
		controllers.add(new AnimationController<FogWight>("action", test -> PlayState.STOP).triggerableAnim("attack", ATTACK)
			.triggerableAnim("fog_draw", FOG_DRAW).triggerableAnim("fade", FADE).triggerableAnim("emerge", EMERGE).triggerableAnim("decoy", DECOY));
	}

	@Override
	public AnimatableInstanceCache getAnimatableInstanceCache() {
		return this.cache;
	}

	@Override
	protected SoundEvent getAmbientSound() {
		return SoundEvents.VEX_AMBIENT;
	}

	@Override
	protected SoundEvent getHurtSound(DamageSource source) {
		return SoundEvents.VEX_HURT;
	}

	@Override
	protected SoundEvent getDeathSound() {
		return SoundEvents.VEX_DEATH;
	}

	@Override
	public float getVoicePitch() {
		return super.getVoicePitch() * 0.5F;
	}
}

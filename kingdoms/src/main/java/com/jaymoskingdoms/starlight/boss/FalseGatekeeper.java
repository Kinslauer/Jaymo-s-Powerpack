package com.jaymoskingdoms.starlight.boss;

import com.jaymoskingdoms.Fx;
import com.jaymoskingdoms.PowersCompat;
import java.util.Comparator;
import java.util.List;
import java.util.function.Predicate;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * A false Gatekeeper (Andy's pick: "You beat him, the mask falls off, and it was a machine. The real one steps out."): a machine in his
 * shape, with a lit seam down its hood. He calls two at a time once he fights in earnest ({@link TheGatekeeper#CALL}). Each goes for
 * whoever wears a sigil wreath, then for anybody he isn't fighting himself, so a friend who comes along has a fight too. It has some of
 * his swings and three moves of its own: a wave from its palms, a cry that dizzies, and eight seeking missiles.
 *
 * <p>It can't parry and it's no boss: no bar, no haul, and beating one isn't beating him. Beaten, its time up or its master done, its hood
 * splits open and it comes apart ({@link #breaks}).
 */
public class FalseGatekeeper extends TheGatekeeper {
	public static final int REPULSE = 21, SONIC = 22, MISSILES = 23;
	/** What's in it, and how long it lasts (ticks). */
	static final double HEALTH = 80.0;
	static final int LASTS = 2400;
	/** How long it takes to come apart (ticks), and how far off it finds somebody to fight (blocks, from him). */
	public static final int FALLS = 46;
	static final double SEEKS = 32.0;
	/** Between two of its moves it stands a moment (ticks, and up to as many again). */
	private static final int PAUSES = 24;
	/** The wave from its palms: when, how far, what it does. */
	public static final int REPULSE_OUT = 12;
	private static final double REPULSE_RANGE = 8.0;
	private static final float REPULSE_HURTS = 6.0F;
	/** The cry: when, how far, what it does, and how long they reel (ticks). */
	public static final int SONIC_OUT = 18;
	private static final double SONIC_RANGE = 12.0;
	private static final float SONIC_HURTS = 6.0F;
	private static final int REELS = 120, SLOWED = 40;
	/** The missiles: how many, from when, and how many ticks between. */
	static final int MISSILE_COUNT = 8;
	private static final int MISSILES_FROM = 8, MISSILES_EVERY = 3;
	/** The light in it. */
	static final int LIGHT = 0xFFA63D;
	private static final EntityDataAccessor<Boolean> BROKEN = SynchedEntityData.defineId(FalseGatekeeper.class, EntityDataSerializers.BOOLEAN);

	/** (Client) when its hood split (its age then). */
	public float brokeAt = -1000.0F;
	/** How long it has stood. */
	int age;
	private int fallen, pause;
	/** Whose it is. */
	@Nullable TheGatekeeper master;
	private final Behaviors<TheGatekeeper> own = new Behaviors<>(this,
		new Melee(SWORD, 41, 110, 2, SWORD_TAG, Items.IRON_SWORD, 0.3, 0.6, 13, 27), new Hammer(), new Dash(), new Teleport(), new Repulse(), new Sonic(), new Missiles());
	private final Behaviors<TheGatekeeper> still = new Behaviors<>(this);

	public FalseGatekeeper(EntityType<? extends FalseGatekeeper> type, Level level) {
		super(type, level);
		this.setActivated(true);
		this.xpReward = 0;
	}

	public static AttributeSupplier.Builder createAttributes() {
		return TheGatekeeper.createAttributes().add(Attributes.MAX_HEALTH, HEALTH).add(Attributes.ARMOR, 8.0).add(Attributes.ARMOR_TOUGHNESS, 0.0)
			.add(Attributes.ATTACK_DAMAGE, 0.5).add(Attributes.MOVEMENT_SPEED, 0.5);
	}

	/** Fights for {@code master}, till it's broken or he's done. */
	void serves(TheGatekeeper master) {
		this.master = master;
		this.pause = PAUSES;
	}

	@Override
	public boolean great() {
		return false;
	}

	@Override
	protected Behaviors<TheGatekeeper> behaviors() {
		return this.broken() || this.behaviorState() == 0 && this.pause > 0 ? this.still : this.own;
	}

	/** What's in its gauntlets: he has the same, for his combinations. */
	static List<TheGatekeeper.Move> gadgets() {
		return List.of(new Repulse(), new Sonic(), new Missiles());
	}

	@Override
	boolean geared() {
		return true;
	}

	/** Its own moves, whether or not it's standing a moment (the tests start one). */
	Behaviors<TheGatekeeper> moves() {
		return this.own;
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
		super.defineSynchedData(builder);
		builder.define(BROKEN, false);
	}

	@Override
	public void onSyncedDataUpdated(EntityDataAccessor<?> accessor) {
		super.onSyncedDataUpdated(accessor);
		if (BROKEN.equals(accessor) && this.level().isClientSide() && this.broken()) {
			this.brokeAt = this.tickCount;
		}
	}

	/** Whether its hood has split, and it's coming apart. */
	public boolean broken() {
		return this.entityData.get(BROKEN);
	}

	/** Its hood splits, and it comes apart where it stands. */
	void breaks() {
		if (this.broken()) {
			return;
		}
		this.setHealth(1.0F);
		this.entityData.set(BROKEN, true);
		this.setTarget(null);
		this.setBehaviorState(0);
		this.setBehaviorTicks(0);
		this.setDeltaMovement(Vec3.ZERO);
		if (this.level() instanceof ServerLevel level) {
			this.playSound(SoundEvents.IRON_GOLEM_DAMAGE, 1.5F, 0.6F);
			this.playSound(SoundEvents.PISTON_EXTEND, 1.2F, 1.4F);
			level.sendParticles(Fx.spark(LIGHT, 1.0F), this.getX(), this.getEyeY(), this.getZ(), 14, 0.25, 0.25, 0.25, 0.15);
		}
	}

	// ---- being fought ----

	@Override
	protected boolean parries(DamageSource source) {
		return false;
	}

	@Override
	public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
		return !this.broken() && !(source.getEntity() instanceof TheGatekeeper) && super.hurtServer(level, source, amount);
	}

	/** It has no haul and no trial to pass: it only breaks. */
	@Override
	public void die(DamageSource source) {
		this.breaks();
	}

	@Override
	protected @Nullable SoundEvent getHurtSound(DamageSource source) {
		return SoundEvents.IRON_GOLEM_HURT;
	}

	@Override
	protected @Nullable SoundEvent getDeathSound() {
		return SoundEvents.IRON_GOLEM_DEATH;
	}

	// ---- what it does ----

	@Override
	protected void customServerAiStep(ServerLevel level) {
		int was = this.behaviorState();
		super.customServerAiStep(level);
		if (was != 0 && this.behaviorState() == 0) {
			this.pause = PAUSES + this.getRandom().nextInt(PAUSES);
		} else if (this.behaviorState() == 0 && this.pause > 0) {
			this.pause--;
		}
	}

	@Override
	protected void watches(ServerLevel level) {
		if (this.broken()) {
			this.getNavigation().stop();
			if (this.fallen % 5 == 0) {
				level.sendParticles(Fx.spark(LIGHT, 0.9F), this.getX(), this.getEyeY() - 0.3, this.getZ(), 4, 0.25, 0.3, 0.25, 0.1);
			}
			if (++this.fallen >= FALLS) {
				this.playSound(SoundEvents.GENERIC_EXPLODE.value(), 0.6F, 1.4F);
				this.playSound(SoundEvents.ANVIL_LAND, 0.5F, 0.6F);
				level.sendParticles(ParticleTypes.LARGE_SMOKE, this.getX(), this.getY() + 0.6, this.getZ(), 16, 0.3, 0.4, 0.3, 0.02);
				level.sendParticles(Fx.spark(LIGHT, 1.1F), this.getX(), this.getY() + 0.7, this.getZ(), 18, 0.3, 0.4, 0.3, 0.25);
				this.discard();
			}
			return;
		}
		if (this.master == null || !this.master.isAlive() || !this.master.activated() || !this.master.earnest() || ++this.age > LASTS) {
			this.breaks();
			return;
		}
		LivingEntity target = this.getTarget();
		if (this.tickCount % 20 == 0 || target == null || !target.isAlive()) {
			this.setTarget(this.finds(level, this.master));
		}
		if (this.behaviorState() != 0) {
			this.getNavigation().stop();
		}
	}

	/** Who it goes for next, of those near its master that it may strike: one who's down, or otherwise spared, would only leave it standing idle. */
	private @Nullable ServerPlayer finds(ServerLevel level, TheGatekeeper master) {
		List<ServerPlayer> near = level.players().stream().filter(p -> fair(p) && p.distanceTo(master) <= SEEKS && this.canAttack(p)).toList();
		List<FalseGatekeeper> others = master.machines();
		return picks(near, this, p -> others.stream().anyMatch(m -> m != this && m.getTarget() == p), PowersCompat::wearsWreath, p -> p == master.getTarget());
	}

	/** Who of {@code near} it goes for: one no other machine is on, before that a wreath's wearer, before that not his own foe, and then the nearest. */
	static @Nullable ServerPlayer picks(List<ServerPlayer> near, LivingEntity from, Predicate<ServerPlayer> taken, Predicate<ServerPlayer> wears, Predicate<ServerPlayer> his) {
		return near.stream().min(Comparator.comparing((ServerPlayer p) -> taken.test(p)).thenComparing(p -> !wears.test(p)).thenComparing(p -> his.test(p))
			.thenComparingDouble(p -> from.distanceToSqr(p))).orElse(null);
	}

	/** Its swings reach any player in their way, not only the one it's after. */
	@Override
	public List<LivingEntity> strikeable(double range, boolean others, float maxAngle) {
		List<LivingEntity> out = super.strikeable(range, others, maxAngle);
		for (Player player : this.level().getEntitiesOfClass(Player.class, this.getBoundingBox().inflate(range), TheGatekeeper::fair)) {
			if (!out.contains(player) && this.faces(player, maxAngle)) {
				out.add(player);
			}
		}
		return out;
	}

	/** Both palms out: whoever's before it is thrown back. */
	private static final class Repulse extends Move {
		Repulse() {
			super(REPULSE, 1, 28, 160);
		}

		@Override
		public boolean canStart(TheGatekeeper g, boolean rested) {
			return rested && g.geared() && g.reaches(4.5);
		}

		@Override
		public void onStart(TheGatekeeper g) {
			g.playSound(SoundEvents.BEACON_POWER_SELECT, 0.8F, 1.7F);
		}

		@Override
		public void tick(TheGatekeeper g) {
			if (g.behaviorTicks() < REPULSE_OUT) {
				face(g);
			} else if (g.behaviorTicks() == REPULSE_OUT && g.level() instanceof ServerLevel level) {
				Vec3 look = g.getLookAngle(), ahead = new Vec3(look.x, 0.0, look.z).normalize();
				Fx.wave(level, g.position().add(ahead).add(0.0, 0.1, 0.0), ahead, REPULSE_RANGE, 3.0F, LIGHT, 8);
				Fx.blast(level, g.getEyePosition().add(ahead).subtract(0.0, 0.4, 0.0), 0.9F, LIGHT);
				g.playSound(SoundEvents.WIND_CHARGE_BURST.value(), 1.4F, 0.7F);
				for (LivingEntity e : g.strikeable(REPULSE_RANGE, true, 50.0F)) {
					if (g.distanceTo(e) <= REPULSE_RANGE + 0.5 && g.hasLineOfSight(e) && e.hurtServer(level, level.damageSources().mobAttack(g), REPULSE_HURTS)) {
						StarlightBoss.shove(e, ahead.scale(1.6).add(0.0, 0.45, 0.0));
						e.syncVelocity = true;
					}
				}
			}
		}
	}

	/** A cry that leaves whoever's before it reeling. */
	private static final class Sonic extends Move {
		Sonic() {
			super(SONIC, 1, 34, 280);
		}

		@Override
		public boolean canStart(TheGatekeeper g, boolean rested) {
			LivingEntity target = g.getTarget();
			return rested && g.geared() && target != null && g.reaches(10) && !g.reaches(1.5) && g.hasLineOfSight(target);
		}

		@Override
		public void onStart(TheGatekeeper g) {
			g.playSound(SoundEvents.WARDEN_SONIC_CHARGE, 0.8F, 1.6F);
		}

		@Override
		public void tick(TheGatekeeper g) {
			if (g.behaviorTicks() < SONIC_OUT) {
				face(g);
			} else if (g.behaviorTicks() == SONIC_OUT && g.level() instanceof ServerLevel level) {
				Vec3 look = g.getLookAngle(), from = g.getEyePosition();
				for (int i = 1; i <= 4; i++) {
					Vec3 at = from.add(look.scale(i * SONIC_RANGE / 4.5));
					level.sendParticles(ParticleTypes.SONIC_BOOM, at.x, at.y, at.z, 1, 0.0, 0.0, 0.0, 0.0);
				}
				g.playSound(SoundEvents.WARDEN_SONIC_BOOM, 1.0F, 1.5F);
				for (LivingEntity e : g.strikeable(SONIC_RANGE, true, 32.0F)) {
					if (g.distanceTo(e) <= SONIC_RANGE + 0.5 && g.hasLineOfSight(e) && e.hurtServer(level, level.damageSources().mobAttack(g), SONIC_HURTS)) {
						e.addEffect(new MobEffectInstance(MobEffects.NAUSEA, REELS, 0, false, false, true), g);
						e.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, SLOWED, 1, false, false, true), g);
					}
				}
			}
		}
	}

	/** Eight missiles from its gauntlets, one after another, that bend after whom it's fighting. */
	private static final class Missiles extends Move {
		Missiles() {
			super(MISSILES, 1, 44, 300);
		}

		@Override
		public boolean canStart(TheGatekeeper g, boolean rested) {
			LivingEntity target = g.getTarget();
			return rested && g.geared() && target != null && !g.reaches(6) && g.reaches(24) && g.hasLineOfSight(target);
		}

		@Override
		public void tick(TheGatekeeper g) {
			face(g);
			int t = g.behaviorTicks() - MISSILES_FROM;
			LivingEntity target = g.getTarget();
			if (t >= 0 && t % MISSILES_EVERY == 0 && t / MISSILES_EVERY < MISSILE_COUNT && target != null && g.level() instanceof ServerLevel level) {
				level.addFreshEntity(new GauntletMissile(level, g, target, t / MISSILES_EVERY));
				g.playSound(SoundEvents.FIREWORK_ROCKET_LAUNCH, 0.8F, 1.3F);
			}
		}
	}
}

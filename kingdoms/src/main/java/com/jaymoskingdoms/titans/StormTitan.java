package com.jaymoskingdoms.titans;

import com.jaymoskingdoms.Fx;
import com.jaymoskingdoms.Heritage;
import com.jaymoskingdoms.VillagerHeritage;
import com.jaymoskingdoms.bosses.BossAttack;
import com.jaymoskingdoms.bosses.StagedBoss;
import com.jaymoskingdoms.disasters.Storms;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The Storm Titan: a giant of cloud and lightning that wakes at a storm shrine on the high peaks when a storm sigil is laid
 * on its altar ({@link StormAltarBlock}). Ported from Celestial Ascent's {@code StormTitan} by lonitys (GNU GPL v3; see
 * {@code licenses/celestialascent/NOTICE}): its model, animations, textures and moves, on our {@link StagedBoss}.
 * <ul>
 * <li>First stage: <b>called lightning</b> (marks on the ground under everyone near, then bolts), a <b>wind gust</b> (a cone
 * that throws you back) and a <b>thunder clap</b> close in (a ring that dazes).</li>
 * <li>Second stage, <b>Gathering Storm</b>: a thunderstorm gathers over it ({@link Storms#over}), the sky strikes at everyone
 * near every few seconds, and it learns the <b>storm dash</b>.</li>
 * <li>Third stage, <b>Tempest</b>: its ultimate, a ring of lightning running out from it with two gaps that drift round;
 * stand in a gap as it passes (the hint says so on the action bar).</li>
 * </ul>
 * All its lightning is lightning damage, so it never hurts a Stormborn (Heritage and VillagerHeritage turn it aside, and it
 * charges a Stormborn player as any lightning does); the lightning's slowing and throwing pass a Stormborn by too.
 */
public class StormTitan extends StagedBoss {
	/** Its health before more players, and its colour (the veins, bar and banner). */
	public static final double HEALTH = 500.0;
	public static final int COLOR = 0xFFE45C;
	/** A thunderstorm over it from its second stage: radius (blocks) and how long it stays (ticks). */
	static final float STORM_RADIUS = 60.0F;
	static final int STORM_TICKS = 6000;
	/** The tempest ring's two gaps: half-width (radians); how fast they drift round (radians a tick). */
	static final double GAP_HALF = 0.45, GAP_DRIFT = 0.035;
	/** The tempest ring: starts this far out and runs out this fast (blocks a tick). */
	static final double RING_START = 3.0, RING_SPEED = 0.25;

	/** A bolt waiting to fall where its mark was laid. */
	private record Pending(long at, Vec3 pos, float damage, double radius) {
	}

	private final List<Pending> pending = new ArrayList<>();
	private final Set<UUID> tempestHits = new HashSet<>();
	private final Set<UUID> dashHits = new HashSet<>();
	private double tempestAngle;

	public StormTitan(EntityType<? extends Monster> type, Level level) {
		super(type, level);
	}

	public static AttributeSupplier.Builder createAttributes() {
		return Monster.createMonsterAttributes().add(Attributes.MAX_HEALTH, HEALTH).add(Attributes.ATTACK_DAMAGE, 15.0)
			.add(Attributes.MOVEMENT_SPEED, 0.27).add(Attributes.ARMOR, 12.0).add(Attributes.ARMOR_TOUGHNESS, 6.0)
			.add(Attributes.KNOCKBACK_RESISTANCE, 1.0).add(Attributes.FOLLOW_RANGE, 48.0).add(Attributes.STEP_HEIGHT, 1.6)
			.add(Attributes.ATTACK_KNOCKBACK, 1.5);
	}

	@Override
	public double baseMaxHealth() {
		return HEALTH;
	}

	@Override
	public int stageColor() {
		return COLOR;
	}

	/** Its vortex rings spin whole turns, so its loops aren't blended. */
	@Override
	protected int animTransition() {
		return 0;
	}

	/** Whether {@code e} is of the Stormborn blood (a player, or a villager or folk). */
	public static boolean stormborn(LivingEntity e) {
		return e instanceof Player p ? Heritage.is(p, Heritage.Kind.STORMBORN) : VillagerHeritage.of(e) == Heritage.Kind.STORMBORN;
	}

	private DamageSource lightning(ServerLevel level) {
		return new DamageSource(level.registryAccess().lookupOrThrow(Registries.DAMAGE_TYPE).getOrThrow(DamageTypes.LIGHTNING_BOLT), this);
	}

	/** A bolt for show (no fire, no blocks touched) and its own lightning damage to what stands under it. */
	private void strike(ServerLevel level, Vec3 at, float damage, double radius) {
		LightningBolt bolt = EntityTypes.LIGHTNING_BOLT.create(level, EntitySpawnReason.TRIGGERED);
		if (bolt != null) {
			bolt.setVisualOnly(true);
			bolt.setPos(at.x, at.y, at.z);
			level.addFreshEntity(bolt);
		}
		if (damage > 0) {
			for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(at, at).inflate(radius, 3, radius), e -> e != this && e.isAlive())) {
				e.hurtServer(level, this.lightning(level), damage);
			}
		}
		level.sendParticles(Fx.spark(COLOR, 1.0F), at.x, at.y + 0.5, at.z, 40, 0.8, 0.8, 0.8, 0.4);
	}

	/** A mark on the ground at {@code at}, and a bolt there {@code delay} ticks later. */
	private void callBolt(ServerLevel level, Vec3 at, int delay, float damage, double radius) {
		Fx.sigil(level, at.add(0, 0.05, 0), (float)radius * 1.4F, COLOR, delay);
		this.pending.add(new Pending(level.getGameTime() + delay, at, damage, radius));
	}

	/** The tempest ring's two gaps, opposite each other. */
	private boolean inTempestGap(double angle) {
		for (double gap : new double[] {this.tempestAngle, this.tempestAngle + Math.PI}) {
			if (Math.abs(Math.IEEEremainder(angle - gap, Math.PI * 2)) < GAP_HALF) {
				return true;
			}
		}
		return false;
	}

	private Vec3 flatDirTo(LivingEntity target) {
		Vec3 d = target.position().subtract(this.position());
		Vec3 flat = new Vec3(d.x, 0, d.z);
		return flat.lengthSqr() < 1.0E-4 ? Vec3.directionFromRotation(0, this.getYRot()) : flat.normalize();
	}

	/** Whether {@code e} is inside a cone from {@code origin} along {@code dir}. */
	private static boolean inCone(LivingEntity e, Vec3 origin, Vec3 dir, double halfAngleDeg, double length) {
		Vec3 to = e.position().add(0, e.getBbHeight() / 2, 0).subtract(origin);
		double dist = to.length();
		if (dist > length || dist < 0.01) {
			return dist < 0.01;
		}
		return to.normalize().dot(dir.normalize()) >= Math.cos(Math.toRadians(halfAngleDeg));
	}

	private static @Nullable ServerLevel server(StagedBoss boss) {
		return boss.level() instanceof ServerLevel level ? level : null;
	}

	@Override
	protected void registerAttacks() {
		this.attacks.add(BossAttack.of("lightning_call").range(0, 30).cooldown(90).duration(40).weight(13)
			.onStart((b, t, i) -> {
				ServerLevel level = server(b);
				if (level == null) {
					return;
				}
				List<Vec3> spots = new ArrayList<>();
				for (Player p : this.playersNear(30)) {
					spots.add(this.ground(p.getX(), p.getZ(), p.getY()));
				}
				for (int k = 0; k < 3 + this.stage() * 2; k++) {
					Vec3 c = t.position();
					spots.add(this.ground(c.x + this.random.nextGaussian() * 5, c.z + this.random.nextGaussian() * 5, c.y));
				}
				for (Vec3 s : spots) {
					this.callBolt(level, s, 25, 15.0F, 1.6);
				}
				this.playSound(SoundEvents.BEACON_ACTIVATE, 2.0F, 1.8F);
			}));

		this.attacks.add(BossAttack.of("wind_gust").range(0, 12).cooldown(70).duration(30).weight(11)
			.onTick((b, t, i) -> {
				ServerLevel level = server(b);
				if (i != 14 || level == null) {
					return;
				}
				Vec3 origin = this.front(1, 0.6);
				Vec3 dir = this.flatDirTo(t);
				Fx.wave(level, origin, dir, 12.0, 4.0F, 0xE8F4FF, 10);
				for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, this.getBoundingBox().inflate(13), e -> e != this && e.isAlive())) {
					if (inCone(e, origin, dir, 35, 12.5)) {
						this.hitTarget(e, 6.0F);
						e.push(dir.x * 2.6, 0.7, dir.z * 2.6);
						e.syncVelocity = true;
					}
				}
				this.playSound(SoundEvents.BREEZE_WIND_CHARGE_BURST.value(), 2.0F, 0.6F);
			}));

		this.attacks.add(BossAttack.of("thunder_clap").range(0, 6).cooldown(80).duration(30).weight(12)
			.onTick((b, t, i) -> {
				ServerLevel level = server(b);
				if (i != 16 || level == null) {
					return;
				}
				Vec3 c = this.position();
				this.hitArea(c, 5.5, 14.0F, 1.6);
				for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, this.getBoundingBox().inflate(5.5), e -> e != this)) {
					e.addEffect(new MobEffectInstance(MobEffects.NAUSEA, 80, 0), this);
				}
				Fx.blast(level, c.add(0, 2.5, 0), 2.5F, COLOR);
				Fx.ring(level, c.add(0, 0.3, 0), 5.5F, COLOR);
				this.playSound(SoundEvents.LIGHTNING_BOLT_THUNDER, 2.0F, 1.2F);
			}));

		this.attacks.add(BossAttack.of("storm_dash").stage(1).range(6, 24).cooldown(90).duration(24).weight(10).mobile()
			.onTick((b, t, i) -> {
				ServerLevel level = server(b);
				if (level == null) {
					return;
				}
				if (i == 6) {
					Vec3 dir = t.position().subtract(this.position()).normalize();
					this.setDeltaMovement(dir.x * 2.2, 0.15, dir.z * 2.2);
					this.syncVelocity = true;
					this.playSound(SoundEvents.TRIDENT_RIPTIDE_3.value(), 2.0F, 0.7F);
					this.dashHits.clear();
				}
				if (i >= 6 && i <= 20) {
					level.sendParticles(Fx.spark(COLOR, 1.0F), this.getX(), this.getY() + 2, this.getZ(), 12, 0.8, 1.2, 0.8, 0.2);
					for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, this.getBoundingBox().inflate(1.5), e -> e != this && e.isAlive())) {
						if (this.dashHits.add(e.getUUID())) {
							this.hitTarget(e, 13.0F);
							Vec3 push = e.position().subtract(this.position()).normalize();
							e.push(push.x * 1.5, 0.5, push.z * 1.5);
							e.syncVelocity = true;
						}
					}
				}
			})
			.onEnd((b, t, i) -> this.dashHits.clear()));

		// the third stage's ultimate: a ring of lightning runs out from it; two gaps drift round it; stand in one
		this.attacks.add(BossAttack.of("tempest").stage(2).range(0, 20).cooldown(360).duration(82).weight(9).animation("attack.lightning_call")
			.onStart((b, t, i) -> {
				this.hint("tempest");
				this.tempestHits.clear();
				this.tempestAngle = this.random.nextDouble() * Math.PI * 2;
				this.playSound(SoundEvents.LIGHTNING_BOLT_THUNDER, 3.0F, 0.6F);
			})
			.onTick((b, t, i) -> {
				ServerLevel level = server(b);
				if (level == null) {
					return;
				}
				this.tempest(level, i);
			}));
	}

	private void tempest(ServerLevel level, int i) {
		Vec3 c = this.position();
		if (i < 12) {
			if (i % 4 == 0) {
				Fx.ring(level, c.add(0, 0.3, 0), (float)RING_START, COLOR);
			}
			return;
		}
		double r = RING_START + (i - 12) * RING_SPEED;
		this.tempestAngle += GAP_DRIFT;
		var spark = Fx.spark(COLOR, 1.2F);
		for (int k = 0; k < 72; k++) {
			double a = Math.PI * 2 * k / 72;
			if (this.inTempestGap(a)) {
				continue;
			}
			Vec3 q = this.ground(c.x + Math.cos(a) * r, c.z + Math.sin(a) * r, c.y);
			level.sendParticles(spark, q.x, q.y + 0.4, q.z, 1, 0.05, 0.3, 0.05, 0.02);
		}
		if (i % 6 == 0) {
			for (int k = 0; k < 3; k++) {
				double a = this.random.nextDouble() * Math.PI * 2;
				if (!this.inTempestGap(a)) {
					this.strike(level, this.ground(c.x + Math.cos(a) * r, c.z + Math.sin(a) * r, c.y), 0.0F, 0.0);
				}
			}
		}
		for (Player p : this.playersNear(24)) {
			double d = Math.hypot(p.getX() - c.x, p.getZ() - c.z);
			double a = Math.atan2(p.getZ() - c.z, p.getX() - c.x);
			if (Math.abs(d - r) < 0.8 && !this.inTempestGap(a) && this.tempestHits.add(p.getUUID())) {
				p.hurtServer(level, this.lightning(level), 11.0F);
				if (!stormborn(p)) {
					p.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 40, 1), this);
				}
				level.sendParticles(spark, p.getX(), p.getY() + 1, p.getZ(), 30, 0.4, 0.8, 0.4, 0.3);
			}
		}
	}

	@Override
	protected void passiveTick(ServerLevel level, @Nullable LivingEntity target) {
		long now = level.getGameTime();
		for (Iterator<Pending> it = this.pending.iterator(); it.hasNext();) {
			Pending p = it.next();
			if (now >= p.at()) {
				it.remove();
				this.strike(level, p.pos(), p.damage(), p.radius());
			}
		}
		// the second stage on: the sky itself strikes at everyone near
		if (this.stage() >= 1 && this.tickCount % 50 == 0) {
			for (Player p : this.playersNear(24)) {
				Vec3 s = this.ground(p.getX() + this.random.nextGaussian() * 3, p.getZ() + this.random.nextGaussian() * 3, p.getY());
				this.callBolt(level, s, 20, 9.0F, 1.3);
			}
		}
	}

	@Override
	protected void onStageChange(int stage) {
		if (!(this.level() instanceof ServerLevel level)) {
			return;
		}
		Vec3 c = this.position();
		for (int k = 0; k < 8; k++) {
			double a = Math.PI * 2 * k / 8;
			this.callBolt(level, this.ground(c.x + Math.cos(a) * 7, c.z + Math.sin(a) * 7, c.y), 4 + k * 3, 8.0F, 1.5);
		}
		// the storm gathers over the fight
		Storms.over(level, c.x, c.z, STORM_RADIUS, STORM_TICKS);
	}

	@Override
	public void tick() {
		super.tick();
		if (this.level().isClientSide() && this.random.nextInt(2) == 0) {
			this.level().addParticle(ParticleTypes.ELECTRIC_SPARK, this.getRandomX(1.2), this.getRandomY(), this.getRandomZ(1.2), 0, 0.02, 0);
		}
	}
}

package com.jaymoskingdoms.titans;

import com.jaymoskingdoms.Fx;
import com.jaymoskingdoms.bosses.BossAttack;
import com.jaymoskingdoms.bosses.StagedBoss;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.monster.zombie.Drowned;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.entity.projectile.arrow.ThrownTrident;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The Tide Titan: a giant of the deep, coral-crowned and dripping, that wakes at a tide shrine on its sea stack when a tide
 * sigil is laid on its altar ({@link TitanAltarBlock}). Ported from Celestial Ascent's {@code TideTitan} by lonitys (GNU
 * GPL v3; see {@code licenses/celestialascent/NOTICE}): its model, animations, textures and moves, on our {@link StagedBoss}.
 * <ul>
 * <li>First stage: <b>trident throws</b> (three at once from the second stage), a <b>tidal wave</b> rolled at its target and a
 * <b>whirlpool</b> that drags everyone round and in.</li>
 * <li>Second stage, <b>Rising Tide</b>: three drowned guards rise beside it, and it learns the <b>water jet</b>.</li>
 * <li>Third stage, <b>Tsunami</b>: its ultimate, a wall of water across the arena rolling out from it. Only a jump clears it
 * (the hint says so on the action bar): anyone it catches on the ground is thrown, hurt and loses breath.</li>
 * </ul>
 * The waves are drawn as our wave ({@link Fx#wave}); the great disasters' real-water tsunami ({@code disasters.Tsunamis}) runs
 * inland from the sea for hundreds of blocks and floods what it meets, too big and too lasting for a fight on a sea stack.
 */
public class TideTitan extends StagedBoss {
	public static final double HEALTH = 450.0;
	public static final int COLOR = 0x3FA9FF;
	/** The tsunami: half its width (blocks), how far it runs (blocks), how fast (blocks a tick), and the ticks of warning first. */
	static final int TSUNAMI_HALF = 10;
	static final double TSUNAMI_RUN = 26.0, TSUNAMI_SPEED = 0.55;
	static final int TSUNAMI_WARN = 16;
	/** A trident it throws is taken away after this many ticks. */
	static final int TRIDENT_TICKS = 80;

	private final Set<UUID> waveHits = new HashSet<>();
	private @Nullable Vec3 waveOrigin, waveDir;

	public TideTitan(EntityType<? extends Monster> type, Level level) {
		super(type, level);
	}

	public static AttributeSupplier.Builder createAttributes() {
		return Monster.createMonsterAttributes().add(Attributes.MAX_HEALTH, HEALTH).add(Attributes.ATTACK_DAMAGE, 14.0)
			.add(Attributes.MOVEMENT_SPEED, 0.25).add(Attributes.ARMOR, 14.0).add(Attributes.ARMOR_TOUGHNESS, 6.0)
			.add(Attributes.KNOCKBACK_RESISTANCE, 1.0).add(Attributes.FOLLOW_RANGE, 48.0).add(Attributes.STEP_HEIGHT, 1.6)
			.add(Attributes.ATTACK_KNOCKBACK, 1.5).add(Attributes.WATER_MOVEMENT_EFFICIENCY, 1.0);
	}

	@Override
	public double baseMaxHealth() {
		return HEALTH;
	}

	@Override
	public int stageColor() {
		return COLOR;
	}

	@Override
	public boolean canBreatheUnderwater() {
		return true;
	}

	private static @Nullable ServerLevel server(StagedBoss boss) {
		return boss.level() instanceof ServerLevel level ? level : null;
	}

	/** Its own guards and itself are never caught in its water. */
	private boolean spared(LivingEntity e) {
		return e == this || e instanceof Drowned;
	}

	private void throwTrident(ServerLevel level, LivingEntity target, double spreadDeg) {
		Vec3 hand = this.front(0.8, 0.75).add(Vec3.directionFromRotation(0, this.getYRot() + 90).scale(1.1));
		ThrownTrident trident = new ThrownTrident(level, this, new ItemStack(Items.TRIDENT));
		trident.setPos(hand.x, hand.y, hand.z);
		trident.pickup = AbstractArrow.Pickup.DISALLOWED;
		Vec3 aim = target.getEyePosition().subtract(hand);
		double yaw = Math.atan2(aim.z, aim.x) + Math.toRadians(spreadDeg);
		double flat = Math.sqrt(aim.x * aim.x + aim.z * aim.z);
		trident.shoot(Math.cos(yaw) * flat, aim.y + flat * 0.08, Math.sin(yaw) * flat, 2.4F, 1.0F);
		level.addFreshEntity(trident);
		TitanFx.later(this, TRIDENT_TICKS, trident::discard);
	}

	@Override
	protected void registerAttacks() {
		this.attacks.add(BossAttack.of("trident_throw").range(4, 30).cooldown(60).duration(30).weight(12)
			.onTick((b, t, i) -> {
				ServerLevel level = server(b);
				if (i != 15 || level == null) {
					return;
				}
				this.throwTrident(level, t, 0);
				if (this.stage() >= 1) {
					this.throwTrident(level, t, -12);
					this.throwTrident(level, t, 12);
				}
				this.playSound(SoundEvents.TRIDENT_THROW.value(), 2.0F, 0.6F);
			}));

		this.attacks.add(BossAttack.of("tidal_wave").range(0, 14).cooldown(90).duration(40).weight(12)
			.onTick((b, t, i) -> {
				ServerLevel level = server(b);
				if (i != 16 || level == null) {
					return;
				}
				Vec3 dir = this.flatDirTo(t);
				Vec3 start = this.position();
				Set<UUID> hit = new HashSet<>();
				Fx.wave(level, start.add(dir.scale(1.5)), dir, 13.0, 6.0F, COLOR, 14);
				this.playSound(SoundEvents.GENERIC_SPLASH, 2.0F, 0.5F);
				for (int k = 1; k <= 12; k++) {
					int step = k;
					TitanFx.later(this, k, () -> {
						Vec3 crest = start.add(dir.scale(step * 1.1));
						level.sendParticles(ParticleTypes.SPLASH, crest.x, crest.y + 0.6, crest.z, 20, 2.4, 0.4, 2.4, 0.3);
						AABB box = new AABB(crest, crest).inflate(3.2, 2, 3.2);
						for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, box, e -> !this.spared(e) && e.isAlive())) {
							if (hit.add(e.getUUID())) {
								this.hitTarget(e, 9.0F);
								e.push(dir.x * 1.6, 0.55, dir.z * 1.6);
								e.needsSync = true;
								e.clearFire();
							}
						}
					});
				}
			}));

		this.attacks.add(BossAttack.of("whirlpool").range(0, 16).cooldown(160).duration(60).weight(9)
			.onTick((b, t, i) -> {
				ServerLevel level = server(b);
				if (level == null) {
					return;
				}
				Vec3 c = this.position();
				if (i % 20 == 0) {
					Fx.pool(level, c.add(0, 0.05, 0), 12.0F, COLOR, 22);
				}
				double r = 2 + (i % 20) * 0.6;
				for (int k = 0; k < 6; k++) {
					double a = i * 0.35 + k * Math.PI / 3;
					level.sendParticles(ParticleTypes.SPLASH, c.x + Math.cos(a) * r, c.y + 0.5, c.z + Math.sin(a) * r, 2, 0.1, 0.1, 0.1, 0);
				}
				for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, this.getBoundingBox().inflate(14), e -> !this.spared(e) && e.isAlive())) {
					Vec3 pull = c.subtract(e.position());
					double d = pull.length();
					if (d < 0.5) {
						continue;
					}
					Vec3 tangent = new Vec3(-pull.z, 0, pull.x).normalize().scale(0.06);
					Vec3 v = pull.normalize().scale(0.11).add(tangent);
					com.jaymoskingdoms.Tug.draw(e, new Vec3(v.x, 0.0, v.z));
					if (i % 10 == 0 && d < 3.5) {
						this.hitTarget(e, 4.0F);
					}
				}
				if (i % 15 == 0) {
					this.playSound(SoundEvents.BUBBLE_COLUMN_WHIRLPOOL_INSIDE, 2.0F, 0.7F);
				}
			}));

		this.attacks.add(BossAttack.of("water_jet").stage(1).range(2, 20).cooldown(100).duration(40).weight(10)
			.onTick((b, t, i) -> {
				ServerLevel level = server(b);
				if (i < 10 || i > 36 || level == null) {
					return;
				}
				this.faceTowards(t.position());
				Vec3 from = this.front(1.5, 0.7);
				Vec3 dir = t.getEyePosition().subtract(from).normalize();
				Vec3 to = from.add(dir.scale(20));
				if (i % 4 == 2) {
					Fx.beam(level, from, to, 0.45F, COLOR, 5);
				}
				if (i % 4 == 0) {
					for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(from, to).inflate(1.2), e -> !this.spared(e) && e.isAlive())) {
						Vec3 rel = e.position().add(0, e.getBbHeight() / 2, 0).subtract(from);
						double along = rel.dot(dir);
						if (along < 0 || rel.subtract(dir.scale(along)).length() > 1.3) {
							continue;
						}
						this.hitTarget(e, 3.5F);
						e.push(dir.x * 0.6, 0.15, dir.z * 0.6);
						e.needsSync = true;
						e.clearFire();
					}
				}
				if (i % 6 == 0) {
					this.playSound(SoundEvents.PLAYER_SPLASH_HIGH_SPEED, 1.5F, 0.6F);
				}
			}));

		// the third stage's ultimate: a wall of water rolls out across the arena; only a jump clears it
		this.attacks.add(BossAttack.of("tsunami").stage(2).range(0, 22).cooldown(360).duration(66).weight(9).animation("attack.tidal_wave")
			.onStart((b, t, i) -> {
				ServerLevel level = server(b);
				this.hint("tsunami");
				this.waveHits.clear();
				Vec3 origin = this.position();
				Vec3 dir = this.flatDirTo(t);
				this.waveOrigin = origin;
				this.waveDir = dir;
				if (level != null) {
					Vec3 side = new Vec3(-dir.z, 0, dir.x);
					for (int k = -TSUNAMI_HALF; k <= TSUNAMI_HALF; k += 2) {
						Fx.sigil(level, this.ground(origin.x + side.x * k + dir.x * 3, origin.z + side.z * k + dir.z * 3, this.getY()).add(0, 0.05, 0), 1.4F,
							COLOR, TSUNAMI_WARN);
					}
				}
				this.playSound(SoundEvents.ELDER_GUARDIAN_AMBIENT, 3.0F, 0.5F);
			})
			.onTick((b, t, i) -> {
				ServerLevel level = server(b);
				Vec3 origin = this.waveOrigin, dir = this.waveDir;
				if (level == null || origin == null || dir == null || i < TSUNAMI_WARN) {
					return;
				}
				if (i == TSUNAMI_WARN) {
					Fx.wave(level, origin, dir, TSUNAMI_RUN, TSUNAMI_HALF * 2 + 1, COLOR, (int)Math.ceil(TSUNAMI_RUN / TSUNAMI_SPEED));
				}
				double dist = (i - TSUNAMI_WARN) * TSUNAMI_SPEED;
				if (dist > TSUNAMI_RUN) {
					return;
				}
				Vec3 side = new Vec3(-dir.z, 0, dir.x);
				Vec3 front = origin.add(dir.scale(dist));
				for (int k = -TSUNAMI_HALF; k <= TSUNAMI_HALF; k += 2) {
					Vec3 q = this.ground(front.x + side.x * k, front.z + side.z * k, origin.y);
					level.sendParticles(ParticleTypes.SPLASH, q.x, q.y + 0.6, q.z, 4, 0.2, 0.5, 0.2, 0.1);
				}
				for (Player p : this.playersNear(30)) {
					Vec3 rel = p.position().subtract(origin);
					double along = rel.x * dir.x + rel.z * dir.z, across = rel.x * side.x + rel.z * side.z;
					if (Math.abs(along - dist) < 0.9 && Math.abs(across) <= TSUNAMI_HALF + 0.5 && p.onGround() && this.waveHits.add(p.getUUID())) {
						this.hitTarget(p, 12.0F);
						p.push(dir.x * 1.8, 0.55, dir.z * 1.8);
						p.needsSync = true;
						p.setAirSupply(Math.max(0, p.getAirSupply() - 100));
					}
				}
				if (i % 6 == 0) {
					this.playSound(SoundEvents.PLAYER_SPLASH_HIGH_SPEED, 2.0F, 0.5F);
				}
			})
			.onEnd((b, t, i) -> {
				this.waveOrigin = null;
				this.waveDir = null;
			}));
	}

	@Override
	protected void onStageChange(int stage) {
		if (!(this.level() instanceof ServerLevel level) || stage != 1) {
			return;
		}
		// Rising Tide: three drowned guards come up beside it
		for (int k = 0; k < 3; k++) {
			Drowned d = EntityTypes.DROWNED.create(level, EntitySpawnReason.MOB_SUMMONED);
			if (d == null) {
				continue;
			}
			double a = Math.PI * 2 * k / 3;
			Vec3 p = this.ground(this.getX() + Math.cos(a) * 4, this.getZ() + Math.sin(a) * 4, this.getY());
			d.snapTo(p.x, p.y, p.z, this.random.nextFloat() * 360.0F, 0.0F);
			d.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.TRIDENT));
			d.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.TURTLE_HELMET));
			d.setDropChance(EquipmentSlot.MAINHAND, 0.0F);
			d.setDropChance(EquipmentSlot.HEAD, 0.0F);
			d.setTarget(this.getTarget());
			level.addFreshEntity(d);
			level.sendParticles(ParticleTypes.SPLASH, p.x, p.y + 1, p.z, 30, 0.5, 1, 0.5, 0.3);
		}
		this.playSound(SoundEvents.ELDER_GUARDIAN_CURSE, 2.0F, 0.8F);
	}

	@Override
	public void tick() {
		super.tick();
		if (this.level().isClientSide() && this.random.nextInt(2) == 0) {
			this.level().addParticle(ParticleTypes.DRIPPING_WATER, this.getRandomX(1.0), this.getRandomY(), this.getRandomZ(1.0), 0, 0, 0);
		}
	}
}

package com.jaymoskingdoms.empire;

import com.jaymoskingdoms.Fx;
import com.jaymoskingdoms.bosses.BossAttack;
import com.jaymoskingdoms.bosses.BossRites;
import com.jaymoskingdoms.bosses.StagedBoss;
import com.jaymoskingdoms.titans.TitanFx;
import java.util.List;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ShulkerBullet;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The Throne Colossus: the Lost Ender Empire's last war machine, asleep before the Empty Throne in the Ruined Capital's
 * throne hall. Light the capital's three pylons ({@link PylonBlock}) to open the hall, then offer a Dragon Heart at the
 * throne ({@link ThroneBlock}). Celestial Ascent's Ender Colossus by lonitys (GNU GPL v3; see
 * {@code licenses/celestialascent/NOTICE}), renamed because our paladin already has a Colossus: its model, animations,
 * textures and moves, on our {@link StagedBoss}.
 * <ul>
 * <li>First stage: a <b>void slam</b> (obsidian and purpur spikes ring it), an <b>ender beam</b> swept across a quarter turn
 * and a <b>rift blink</b> behind its target and a blow.</li>
 * <li>Second stage, <b>Rift Walker</b>: shards and eyes break out of it, it calls sentinels to its side and learns the
 * <b>shulker barrage</b>.</li>
 * <li>Third stage, <b>Gravity Collapse</b>: its ultimate, a gravity well that drags everyone round it in (pure movement,
 * nothing struck while it pulls), lifts those it has drawn close and slams them down.</li>
 * </ul>
 */
public class ThroneColossus extends StagedBoss {
	public static final double HEALTH = 900.0;
	public static final int COLOR = 0x8E6BFF;
	/** The gravity well: how far it reaches, and how hard it pulls (blocks a tick, added each tick). */
	static final double WELL_REACH = 16.0, WELL_PULL = 0.12;

	private float sweepStartYaw;

	public ThroneColossus(EntityType<? extends Monster> type, Level level) {
		super(type, level);
		this.xpReward = 1500;
	}

	public static AttributeSupplier.Builder createAttributes() {
		return Monster.createMonsterAttributes().add(Attributes.MAX_HEALTH, HEALTH).add(Attributes.ATTACK_DAMAGE, 18.0)
			.add(Attributes.MOVEMENT_SPEED, 0.25).add(Attributes.ARMOR, 20.0).add(Attributes.ARMOR_TOUGHNESS, 10.0)
			.add(Attributes.KNOCKBACK_RESISTANCE, 1.0).add(Attributes.FOLLOW_RANGE, 64.0).add(Attributes.STEP_HEIGHT, 2.0);
	}

	@Override
	public double baseMaxHealth() {
		return HEALTH;
	}

	@Override
	public int stageColor() {
		return COLOR;
	}

	private static @Nullable ServerLevel server(StagedBoss boss) {
		return boss.level() instanceof ServerLevel level ? level : null;
	}

	@Override
	protected void registerAttacks() {
		this.attacks.add(BossAttack.of("void_slam").range(0, 6.5).cooldown(70).duration(32).weight(13)
			.onTick((b, t, i) -> {
				ServerLevel level = server(b);
				if (i != 18 || level == null) {
					return;
				}
				Vec3 c = this.position();
				this.hitArea(c, 6.5, 18.0F, 1.5);
				for (int k = 0; k < 14; k++) {
					double a = Math.PI * 2 * k / 14;
					TitanFx.spike(level, this.ground(c.x + Math.cos(a) * 4.5, c.z + Math.sin(a) * 4.5, c.y),
						(k % 2 == 0 ? Blocks.OBSIDIAN : Blocks.PURPUR_PILLAR).defaultBlockState(), 0.7F, 1.8F + this.random.nextFloat(), 20, 3, 26, false);
				}
				Fx.ring(level, c.add(0, 0.3, 0), 6.5F, COLOR);
				this.playSound(SoundEvents.GENERIC_EXPLODE.value(), 2.0F, 0.5F);
			}));

		this.attacks.add(BossAttack.of("ender_beam").range(4, 24).cooldown(110).duration(50).weight(11)
			.onStart((b, t, i) -> {
				this.faceTowards(t.position());
				this.sweepStartYaw = this.getYRot() - 45;
			})
			.onTick((b, t, i) -> {
				ServerLevel level = server(b);
				if (i < 10 || level == null) {
					return;
				}
				float yaw = this.sweepStartYaw + (i - 10) * (90.0F / 40.0F);
				this.setYRot(yaw);
				this.setYBodyRot(yaw);
				this.setYHeadRot(yaw);
				Vec3 eye = this.position().add(0, this.getBbHeight() * 0.8, 0);
				Vec3 dir = Vec3.directionFromRotation(10, yaw);
				Vec3 end = eye.add(dir.scale(24));
				if (i % 2 == 0) {
					Fx.beam(level, eye, end, 0.45F, COLOR, 3);
				}
				if (i % 3 == 0) {
					for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(eye, end).inflate(1.5),
						e -> e != this && !(e instanceof StagedBoss) && e.isAlive())) {
						Vec3 rel = e.position().add(0, e.getBbHeight() / 2, 0).subtract(eye);
						double along = rel.dot(dir);
						if (along > 0 && rel.subtract(dir.scale(along)).length() < 1.6) {
							this.hitTarget(e, 5.0F);
						}
					}
				}
				if (i % 10 == 0) {
					this.playSound(SoundEvents.ENDER_DRAGON_GROWL, 1.5F, 1.6F);
				}
			}));

		this.attacks.add(BossAttack.of("rift_blink").range(6, 30).cooldown(90).duration(28).weight(11)
			.onTick((b, t, i) -> {
				ServerLevel level = server(b);
				if (level == null) {
					return;
				}
				if (i == 6) {
					level.sendParticles(ParticleTypes.PORTAL, this.getX(), this.getY() + 2, this.getZ(), 80, 1, 2, 1, 0.5);
					Vec3 behind = t.position().subtract(Vec3.directionFromRotation(0, t.getYRot()).scale(3));
					Vec3 g = this.ground(behind.x, behind.z, t.getY());
					this.teleportTo(g.x, g.y, g.z);
					this.faceTowards(t.position());
					this.playSound(SoundEvents.ENDERMAN_TELEPORT, 2.0F, 0.5F);
				}
				if (i == 16) {
					this.hitArea(this.position(), 4.5, 15.0F, 1.4);
					Fx.ring(level, this.position().add(0, 0.3, 0), 4.5F, COLOR);
					this.playSound(SoundEvents.IRON_GOLEM_ATTACK, 2.0F, 0.4F);
				}
			}));

		this.attacks.add(BossAttack.of("shulker_barrage").stage(1).range(0, 30).cooldown(120).duration(40).weight(10)
			.onTick((b, t, i) -> {
				ServerLevel level = server(b);
				if (level == null || i < 8 || i % 5 != 0) {
					return;
				}
				List<Player> players = this.playersNear(30);
				LivingEntity victim = players.isEmpty() ? t : players.get(this.random.nextInt(players.size()));
				ShulkerBullet bullet = new ShulkerBullet(level, this, victim, Direction.Axis.Y);
				bullet.setPos(this.getX(), this.getY() + this.getBbHeight() * 0.85, this.getZ());
				level.addFreshEntity(bullet);
				this.playSound(SoundEvents.SHULKER_SHOOT, 2.0F, 0.7F);
			}));

		// the third stage's ultimate: a gravity well drags everyone in, lifts them and slams them down
		this.attacks.add(BossAttack.of("gravity_well").stage(2).range(0, 18).cooldown(160).duration(50).weight(10)
			.onStart((b, t, i) -> this.hint("gravity_collapse"))
			.onTick((b, t, i) -> {
				ServerLevel level = server(b);
				if (level == null) {
					return;
				}
				Vec3 c = this.position();
				if (i < 34) {
					for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, this.getBoundingBox().inflate(WELL_REACH),
						e -> e != this && !(e instanceof StagedBoss) && e.isAlive() && !(e instanceof Player p && (p.isCreative() || p.isSpectator())))) {
						Vec3 pull = c.subtract(e.position()).multiply(1, 0, 1);
						if (pull.lengthSqr() > 1.0E-4 && pull.length() <= WELL_REACH) {
							pull = pull.normalize().scale(WELL_PULL);
							e.push(pull.x, 0.04, pull.z);
							e.syncVelocity = true;
						}
					}
					if (i % 3 == 0) {
						Fx.ring(level, c.add(0, 0.5, 0), (float)Math.max(1.0, 14 - i * 0.35), COLOR);
					}
				}
				if (i == 34) {
					for (Player p : this.playersNear(7)) {
						p.addEffect(new MobEffectInstance(MobEffects.LEVITATION, 30, 2), this);
					}
					this.playSound(SoundEvents.ENDER_DRAGON_FLAP, 2.0F, 0.5F);
				}
				if (i == 46) {
					this.hitArea(c, 7, 20.0F, 1.0);
					Fx.blast(level, c.add(0, 1, 0), 4.0F, COLOR);
					level.sendParticles(ParticleTypes.EXPLOSION_EMITTER, c.x, c.y + 1, c.z, 1, 0, 0, 0, 0);
				}
			}));
	}

	/** As it changes stage it throws everyone back and calls sentinels to its side, one more each stage. */
	@Override
	protected void onStageChange(int stage) {
		if (!(this.level() instanceof ServerLevel level)) {
			return;
		}
		this.hitArea(this.position(), 8, 8.0F, 2.4);
		for (int k = 0; k < stage + 1; k++) {
			BossRites.later(level, 10 + k * 10, () -> {
				if (!this.isAlive()) {
					return;
				}
				SentinelConstruct guard = Empire.SENTINEL.create(level, EntitySpawnReason.MOB_SUMMONED);
				if (guard == null) {
					return;
				}
				Vec3 p = this.ground(this.getX() + this.random.nextGaussian() * 6, this.getZ() + this.random.nextGaussian() * 6, this.getY());
				guard.snapTo(p.x, p.y, p.z, this.random.nextFloat() * 360, 0);
				if (this.home() != null) {
					guard.setHome(this.home());
				}
				level.addFreshEntity(guard);
				level.sendParticles(ParticleTypes.REVERSE_PORTAL, p.x, p.y + 1.5, p.z, 60, 0.6, 1.2, 0.6, 0.1);
			});
		}
		this.playSound(SoundEvents.ENDER_DRAGON_GROWL, 3.0F, 0.5F);
	}

	@Override
	public void tick() {
		super.tick();
		if (this.level().isClientSide() && this.random.nextInt(2) == 0) {
			this.level().addParticle(ParticleTypes.REVERSE_PORTAL, this.getRandomX(1.2), this.getRandomY(), this.getRandomZ(1.2), 0, 0.02, 0);
		}
	}
}

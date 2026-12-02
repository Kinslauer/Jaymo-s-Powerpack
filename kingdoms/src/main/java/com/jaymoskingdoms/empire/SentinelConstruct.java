package com.jaymoskingdoms.empire;

import com.jaymoskingdoms.Fx;
import com.jaymoskingdoms.bosses.BossAttack;
import com.jaymoskingdoms.bosses.StagedBoss;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * A Sentinel Construct: one of the Lost Ender Empire's war machines that still guard the Ruined Capital on the outer End
 * islands. Each dark pylon there calls one out when a player comes near ({@link PylonBlock}), and no pylon can be lit
 * while one stands by it, so they guard the way to the Throne Colossus. Ported from Celestial Ascent's
 * {@code SentinelConstruct} by lonitys (GNU GPL v3; see {@code licenses/celestialascent/NOTICE}): its model, animations,
 * textures and moves, on our {@link StagedBoss}.
 * <ul>
 * <li>First stage: a <b>laser</b> held on its target (walls stop it) and a <b>stomp</b> close in.</li>
 * <li>Second stage, <b>Overclocked</b>: cannons and reactors grow on its arms and it learns the <b>charge</b>.</li>
 * <li>Third stage, <b>Overload</b>: its ultimate, it plants itself and sweeps a beam at ankle height once round the room;
 * jump it (the hint says so on the action bar). Only those standing on the ground as it passes are hit.</li>
 * </ul>
 */
public class SentinelConstruct extends StagedBoss {
	public static final double HEALTH = 300.0;
	public static final int COLOR = 0xC77DFF;
	/** The overload's beam: how far it reaches, how fast it turns (degrees a tick), and its half-width (grows with reach). */
	static final double SWEEP_REACH = 12.0;
	static final float SWEEP_TURN = 6.0F;

	private final Set<UUID> chargeHits = new HashSet<>();
	private final Set<UUID> sweepHits = new HashSet<>();
	private float sweepYaw;

	public SentinelConstruct(EntityType<? extends Monster> type, Level level) {
		super(type, level);
		this.xpReward = 150;
	}

	public static AttributeSupplier.Builder createAttributes() {
		return Monster.createMonsterAttributes().add(Attributes.MAX_HEALTH, HEALTH).add(Attributes.ATTACK_DAMAGE, 12.0)
			.add(Attributes.MOVEMENT_SPEED, 0.26).add(Attributes.ARMOR, 16.0).add(Attributes.ARMOR_TOUGHNESS, 6.0)
			.add(Attributes.KNOCKBACK_RESISTANCE, 1.0).add(Attributes.FOLLOW_RANGE, 40.0).add(Attributes.STEP_HEIGHT, 1.2);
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
		this.attacks.add(BossAttack.of("laser").range(3, 24).cooldown(70).duration(36).weight(12)
			.onTick((b, t, i) -> {
				ServerLevel level = server(b);
				if (level == null || i < 10 || i > 32) {
					return;
				}
				this.faceTowards(t.position());
				Vec3 eye = this.front(0.6, 0.78);
				Vec3 end = t.getEyePosition();
				HitResult hit = level.clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
				boolean blocked = hit.getType() == HitResult.Type.BLOCK;
				Vec3 stop = blocked ? hit.getLocation() : end;
				if (i % 4 == 0) {
					Fx.beam(level, eye, stop, 0.25F, COLOR, 5);
				}
				if (i % 4 == 0 && !blocked) {
					this.hitTarget(t, 3.5F);
				}
				if (i % 8 == 0) {
					this.playSound(SoundEvents.BEACON_AMBIENT, 1.5F, 1.8F);
				}
			}));

		this.attacks.add(BossAttack.of("stomp").range(0, 4.5).cooldown(60).duration(28).weight(12)
			.onTick((b, t, i) -> {
				ServerLevel level = server(b);
				if (i != 16 || level == null) {
					return;
				}
				this.hitArea(this.position(), 4.5, 12.0F, 1.3);
				Fx.ring(level, this.position().add(0, 0.2, 0), 4.0F, COLOR);
				this.playSound(SoundEvents.IRON_GOLEM_ATTACK, 2.0F, 0.5F);
			}));

		this.attacks.add(BossAttack.of("charge").stage(1).range(5, 18).cooldown(80).duration(26).weight(10).mobile()
			.onTick((b, t, i) -> {
				if (i == 8) {
					this.chargeHits.clear();
					Vec3 dir = t.position().subtract(this.position()).normalize();
					this.setDeltaMovement(dir.x * 1.8, 0.1, dir.z * 1.8);
					this.syncVelocity = true;
					this.playSound(SoundEvents.RAVAGER_ROAR, 1.5F, 1.2F);
				}
				if (i >= 8 && i <= 22) {
					for (LivingEntity e : this.level().getEntitiesOfClass(LivingEntity.class, this.getBoundingBox().inflate(1.2),
						e -> e != this && !(e instanceof StagedBoss) && e.isAlive())) {
						if (this.chargeHits.add(e.getUUID())) {
							this.hitTarget(e, 12.0F);
							Vec3 push = e.position().subtract(this.position()).normalize();
							e.push(push.x * 1.4, 0.5, push.z * 1.4);
							e.syncVelocity = true;
						}
					}
				}
			}));

		// the third stage's ultimate: it plants itself and sweeps an ankle-high beam once round; jump it
		this.attacks.add(BossAttack.of("overload").stage(2).range(0, 12).cooldown(320).duration(84).weight(9).animation("attack.laser")
			.onStart((b, t, i) -> {
				this.hint("overload");
				this.sweepHits.clear();
				this.sweepYaw = this.getYRot();
			})
			.onTick((b, t, i) -> {
				ServerLevel level = server(b);
				if (level == null) {
					return;
				}
				this.overload(level, i);
			}));
	}

	private void overload(ServerLevel level, int i) {
		Vec3 c = this.position();
		if (i < 20) {
			if (i % 4 == 0) {
				Fx.ring(level, c.add(0, 0.4, 0), (float)(1.5 + i * 0.1), COLOR);
			}
			if (i % 5 == 0) {
				this.playSound(SoundEvents.BEACON_POWER_SELECT, 1.5F, 1.5F + i * 0.02F);
			}
			return;
		}
		this.sweepYaw += SWEEP_TURN;
		this.setYRot(this.sweepYaw);
		this.setYBodyRot(this.sweepYaw);
		this.setYHeadRot(this.sweepYaw);
		Vec3 dir = Vec3.directionFromRotation(0, this.sweepYaw);
		Vec3 from = c.add(0, 0.6, 0), to = from.add(dir.scale(SWEEP_REACH));
		if (i % 2 == 0) {
			Fx.beam(level, from, to, 0.3F, COLOR, 3);
		}
		for (Player p : this.playersNear(SWEEP_REACH + 1)) {
			Vec3 rel = p.position().subtract(c);
			double along = rel.x * dir.x + rel.z * dir.z, across = Math.abs(rel.x * dir.z - rel.z * dir.x);
			if (along > 0 && along < SWEEP_REACH + 0.5 && across < 0.8 + 0.1 * along && p.onGround() && this.sweepHits.add(p.getUUID())) {
				this.hitTarget(p, 9.0F);
				p.push(dir.x * 0.8, 0.4, dir.z * 0.8);
				p.syncVelocity = true;
			}
		}
		if (i % 10 == 0) {
			this.playSound(SoundEvents.BEACON_AMBIENT, 2.0F, 2.0F);
		}
	}

	@Override
	public void tick() {
		super.tick();
		if (this.level().isClientSide() && this.random.nextInt(3) == 0) {
			this.level().addParticle(ParticleTypes.REVERSE_PORTAL, this.getRandomX(0.8), this.getRandomY(), this.getRandomZ(0.8), 0, 0.02, 0);
		}
	}
}

package com.jaymoskingdoms.stars;

import com.jaymoskingdoms.Fx;
import com.jaymoskingdoms.bosses.BossAttack;
import com.jaymoskingdoms.bosses.StagedBoss;
import com.jaymoskingdoms.titans.TitanFx;
import java.util.List;
import net.minecraft.core.BlockPos;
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
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The Void Sovereign: the last of the great foes, far beyond the Ender Dragon, called up on a crumbling island of abyssal
 * stone hanging over the End's void ({@code worldgen/structure/void_island}) with an {@link AbyssalBeaconItem Abyssal Beacon}
 * made of the void essence mined there, on a world played at Legend. Celestial Ascent's {@code VoidSovereign} by lonitys
 * (GNU GPL v3; see {@code licenses/celestialascent/NOTICE}): its model, animations, textures and moves, on our
 * {@link StagedBoss}. If it falls off its island it comes back to where it was called.
 * <ul>
 * <li>First stage: a <b>void cleave</b> (withers), <b>void meteors</b> (crying obsidian falling on everyone near, marked
 * first), a <b>black hole</b> that draws everyone near in, and an <b>abyssal rend</b> (a cone that darkens).</li>
 * <li>Second stage, <b>The Deep Calls</b>: it calls <b>void wraiths</b> ({@link VoidWraith}) and the island
 * <b>collapses</b> under everyone near, the stone round their feet cracking away.</li>
 * <li>Third stage, <b>The Unmaking</b>: its ultimate, it blinks from one of you to the next striking where it lands, while
 * the whole island falls apart round it, stone cracking everywhere; darkness lies on everyone near. Keep to solid ground
 * (the hint says so on the action bar).</li>
 * </ul>
 */
public class VoidSovereign extends StagedBoss {
	public static final double HEALTH = 3000.0;
	public static final int COLOR = 0x7A3FCF;
	/** How far round where it was called the Unmaking cracks the island, and how many blocks it tries a second. */
	static final int ARENA_RADIUS = 22, UNMAKING_CRACKS = 24;
	/** How far below where it was called it may fall before it comes back. */
	static final double FALL_BACK = 6.0;

	private @Nullable Vec3 hole;

	public VoidSovereign(EntityType<? extends Monster> type, Level level) {
		super(type, level);
		this.xpReward = 5000;
	}

	public static AttributeSupplier.Builder createAttributes() {
		return Monster.createMonsterAttributes().add(Attributes.MAX_HEALTH, HEALTH).add(Attributes.ATTACK_DAMAGE, 24.0)
			.add(Attributes.MOVEMENT_SPEED, 0.27).add(Attributes.ARMOR, 25.0).add(Attributes.ARMOR_TOUGHNESS, 15.0)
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

	/** Its halo and crown spin whole turns. */
	@Override
	protected int animTransition() {
		return 0;
	}

	private static @Nullable ServerLevel server(StagedBoss boss) {
		return boss.level() instanceof ServerLevel level ? level : null;
	}

	private boolean foe(LivingEntity e) {
		return e != this && !(e instanceof StagedBoss) && !(e instanceof VoidWraith) && e.isAlive();
	}

	private void meteor(ServerLevel level, Vec3 at) {
		Fx.sigil(level, at.add(0, 0.05, 0), 3.2F, COLOR, 22);
		TitanFx.fall(level, at, Blocks.CRYING_OBSIDIAN.defaultBlockState(), 1.8F, 24.0F, 20);
		TitanFx.later(this, 20, () -> {
			Fx.blast(level, at.add(0, 0.5, 0), 3.0F, COLOR);
			level.playSound(null, at.x, at.y, at.z, SoundEvents.GENERIC_EXPLODE.value(), this.getSoundSource(), 1.5F, 0.7F);
			for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(at, at).inflate(3, 2.5, 3), this::foe)) {
				this.hitTarget(e, 18.0F);
				e.addEffect(new MobEffectInstance(MobEffects.WITHER, 80, 1), this);
			}
		});
	}

	/** Cracks the abyssal stone in a square {@code r} out from {@code under}, a layer deep. */
	private void crackAround(ServerLevel level, BlockPos under, int r) {
		for (BlockPos q : BlockPos.betweenClosed(under.offset(-r, -1, -r), under.offset(r, 0, r))) {
			AbyssalStoneBlock.crack(level, q.immutable(), 4 + this.random.nextInt(10));
		}
	}

	@Override
	protected void registerAttacks() {
		this.attacks.add(BossAttack.of("void_cleave").range(0, 6.5).cooldown(60).duration(28).weight(14)
			.onTick((b, t, i) -> {
				ServerLevel level = server(b);
				if (level == null || i != 16) {
					return;
				}
				Vec3 dir = Vec3.directionFromRotation(0, this.getYRot());
				for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, this.getBoundingBox().inflate(6.5), this::foe)) {
					Vec3 to = e.position().subtract(this.position());
					if (to.length() < 6.5 && to.normalize().dot(dir) > 0.2) {
						this.hitTarget(e, 26.0F);
						e.addEffect(new MobEffectInstance(MobEffects.WITHER, 100, 1), this);
						e.push(dir.x * 1.2, 0.4, dir.z * 1.2);
						e.syncVelocity = true;
					}
				}
				Fx.wave(level, this.front(1, 0.3), dir, 6.5, 5.0F, COLOR, 8);
				this.playSound(SoundEvents.WARDEN_ATTACK_IMPACT, 2.0F, 0.5F);
			}));

		this.attacks.add(BossAttack.of("void_meteors").range(0, 40).cooldown(110).duration(50).weight(12)
			.onTick((b, t, i) -> {
				ServerLevel level = server(b);
				if (level == null || i < 12 || i % 6 != 0) {
					return;
				}
				List<Player> players = this.playersNear(40);
				LivingEntity v = players.isEmpty() ? t : players.get(this.random.nextInt(players.size()));
				this.meteor(level, this.ground(v.getX() + this.random.nextGaussian() * 2, v.getZ() + this.random.nextGaussian() * 2, v.getY()));
			}));

		this.attacks.add(BossAttack.of("black_hole").range(0, 24).cooldown(160).duration(60).weight(10)
			.onStart((b, t, i) -> this.hole = t.position().add(0, 1.5, 0))
			.onTick((b, t, i) -> {
				ServerLevel level = server(b);
				Vec3 c = this.hole;
				if (level == null || c == null) {
					return;
				}
				if (i % 4 == 0) {
					Fx.orb(level, c, 1.4F, COLOR, 5);
				}
				level.sendParticles(ParticleTypes.REVERSE_PORTAL, c.x, c.y, c.z, 12, 1.5, 1.5, 1.5, 0.3);
				for (Player p : this.playersNear(30)) {
					Vec3 to = c.subtract(p.position());
					double d = to.length();
					if (d < 14 && d > 0.01) {
						Vec3 pull = to.normalize().scale(0.09 + (14 - d) * 0.006);
						p.push(pull.x, pull.y * 0.5, pull.z);
						p.syncVelocity = true;
					}
					if (d < 2.2 && i % 5 == 0) {
						this.hitTarget(p, 8.0F);
					}
				}
				if (i % 20 == 0) {
					this.playSound(SoundEvents.PORTAL_AMBIENT, 3.0F, 0.5F);
				}
			})
			.onEnd((b, t, i) -> this.hole = null));

		this.attacks.add(BossAttack.of("abyssal_rend").range(0, 15).cooldown(100).duration(40).weight(11)
			.onTick((b, t, i) -> {
				ServerLevel level = server(b);
				if (level == null || i != 20) {
					return;
				}
				this.faceTowards(t.position());
				Vec3 o = this.front(1, 0.6);
				Vec3 dir = t.getEyePosition().subtract(o).normalize();
				Fx.wave(level, o, dir, 15, 6.0F, COLOR, 12);
				for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, this.getBoundingBox().inflate(16), this::foe)) {
					if (inCone(e, o, dir, 30, 15)) {
						this.hitTarget(e, 20.0F);
						e.addEffect(new MobEffectInstance(MobEffects.DARKNESS, 160, 0), this);
					}
				}
				this.playSound(SoundEvents.WARDEN_SONIC_BOOM, 3.0F, 0.6F);
			}));

		this.attacks.add(BossAttack.of("wraith_call").stage(1).range(0, 40).cooldown(240).duration(30).weight(8)
			.onTick((b, t, i) -> {
				ServerLevel level = server(b);
				if (level == null || i != 15) {
					return;
				}
				for (int k = 0; k < 2 + this.stage(); k++) {
					VoidWraith w = Stars.VOID_WRAITH.create(level, EntitySpawnReason.MOB_SUMMONED);
					if (w == null) {
						continue;
					}
					w.snapTo(this.getX() + this.random.nextGaussian() * 3, this.getY() + 3, this.getZ() + this.random.nextGaussian() * 3, 0, 0);
					w.setOwner(this);
					w.setLimitedLife(VoidWraith.LIFE_TICKS);
					w.setTarget(t);
					level.addFreshEntity(w);
					level.sendParticles(ParticleTypes.REVERSE_PORTAL, w.getX(), w.getY(), w.getZ(), 30, 0.4, 0.4, 0.4, 0.1);
				}
				this.playSound(SoundEvents.VEX_CHARGE, 3.0F, 0.5F);
			}));

		this.attacks.add(BossAttack.of("collapse").stage(1).range(0, 30).cooldown(180).duration(40).weight(9)
			.onTick((b, t, i) -> {
				ServerLevel level = server(b);
				if (level == null || i != 10) {
					return;
				}
				for (Player p : this.playersNear(30)) {
					BlockPos under = p.blockPosition().below();
					Fx.sigil(level, Vec3.atBottomCenterOf(under.above()).add(0, 0.05, 0), 3.0F, COLOR, 25);
					this.crackAround(level, under, 2);
					Vec3 was = Vec3.atCenterOf(under);
					TitanFx.later(this, 25, () -> {
						if (p.isAlive() && p.distanceToSqr(was) < 9) {
							this.hitTarget(p, 12.0F);
						}
					});
				}
				this.playSound(SoundEvents.DEEPSLATE_BREAK, 3.0F, 0.4F);
			}));

		// the third stage's ultimate: it blinks from one of you to the next while the island falls apart
		this.attacks.add(BossAttack.of("unmaking").stage(2).range(0, 40).cooldown(200).duration(60).weight(10).mobile()
			.onStart((b, t, i) -> {
				this.hint("unmaking");
				this.playSound(SoundEvents.WITHER_SPAWN, 3.0F, 0.4F);
			})
			.onTick((b, t, i) -> {
				ServerLevel level = server(b);
				if (level == null) {
					return;
				}
				if (i % 5 == 0) {
					this.unmake(level, UNMAKING_CRACKS / 2);
				}
				if (i % 18 != 4) {
					return;
				}
				List<Player> players = this.playersNear(40);
				LivingEntity v = players.isEmpty() ? t : players.get(this.random.nextInt(players.size()));
				level.sendParticles(ParticleTypes.REVERSE_PORTAL, this.getX(), this.getY() + 2, this.getZ(), 60, 1, 2, 1, 0.4);
				Vec3 g = this.ground(v.getX() + this.random.nextGaussian() * 2, v.getZ() + this.random.nextGaussian() * 2, v.getY());
				this.teleportTo(g.x, g.y, g.z);
				this.faceTowards(v.position());
				this.playSound(SoundEvents.ENDERMAN_TELEPORT, 2.0F, 0.4F);
				TitanFx.later(this, 8, () -> {
					this.hitArea(this.position(), 5, 22.0F, 1.6);
					Fx.ring(level, this.position().add(0, 0.3, 0), 5.0F, COLOR);
					this.crackAround(level, this.blockPosition().below(), 3);
					this.playSound(SoundEvents.GENERIC_EXPLODE.value(), 2.0F, 0.4F);
				});
			}));
	}

	/** The island falls apart: {@code tries} blocks picked about where it was called, each cracking if it is abyssal stone. */
	private void unmake(ServerLevel level, int tries) {
		BlockPos c = this.home() != null ? this.home() : this.blockPosition();
		for (int k = 0; k < tries; k++) {
			BlockPos p = c.offset(this.random.nextInt(ARENA_RADIUS * 2 + 1) - ARENA_RADIUS, -this.random.nextInt(4) - 1,
				this.random.nextInt(ARENA_RADIUS * 2 + 1) - ARENA_RADIUS);
			AbyssalStoneBlock.crack(level, p, 1 + this.random.nextInt(30));
		}
	}

	/** In its third stage darkness lies on everyone near, and the island keeps crumbling under it. */
	@Override
	protected void passiveTick(ServerLevel level, @Nullable LivingEntity target) {
		if (this.stage() < 2) {
			return;
		}
		if (this.tickCount % 40 == 0) {
			for (Player p : this.playersNear(32)) {
				p.addEffect(new MobEffectInstance(MobEffects.DARKNESS, 60, 0), this);
			}
		}
		if (this.tickCount % 20 == 0) {
			this.unmake(level, 4);
		}
	}

	@Override
	protected void customServerAiStep(ServerLevel level) {
		super.customServerAiStep(level);
		BlockPos home = this.home();
		if (home != null && this.getY() < home.getY() - FALL_BACK) {
			// fallen off its island: back to where it was called
			level.sendParticles(ParticleTypes.REVERSE_PORTAL, this.getX(), this.getY() + 2, this.getZ(), 60, 1, 2, 1, 0.4);
			this.teleportTo(home.getX() + 0.5, home.getY() + 1, home.getZ() + 0.5);
			this.setDeltaMovement(Vec3.ZERO);
			this.playSound(SoundEvents.ENDERMAN_TELEPORT, 2.0F, 0.4F);
		}
	}

	/** As it changes stage it throws everyone back; into the third, the island begins to break. */
	@Override
	protected void onStageChange(int stage) {
		if (this.level() instanceof ServerLevel level) {
			this.hitArea(this.position(), 9, 12.0F, 2.6);
			Fx.blast(level, this.position().add(0, 2, 0), 6.0F, COLOR);
			if (stage >= 2) {
				this.unmake(level, UNMAKING_CRACKS);
			}
		}
	}

	@Override
	public void tick() {
		super.tick();
		if (this.level().isClientSide() && this.random.nextInt(2) == 0) {
			this.level().addParticle(ParticleTypes.REVERSE_PORTAL, this.getRandomX(1.2), this.getRandomY(), this.getRandomZ(1.2), 0, 0.02, 0);
		}
	}
}

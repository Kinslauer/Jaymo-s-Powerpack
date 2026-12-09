package com.jaymoskingdoms.titans;

import com.jaymoskingdoms.Fx;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.bosses.BossAttack;
import com.jaymoskingdoms.bosses.StagedBoss;
import com.jaymoskingdoms.disasters.BlockBudget;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The Magma Titan: a giant of basalt split by molten seams that wakes at a magma shrine (in the Nether's wastes and basalt
 * deltas, or the ashlands' black sand) when a magma sigil is laid on its altar ({@link TitanAltarBlock}). Ported from Celestial
 * Ascent's {@code MagmaTitan} by lonitys (GNU GPL v3; see {@code licenses/celestialascent/NOTICE}): its model, animations,
 * textures and moves, on our {@link StagedBoss}.
 * <ul>
 * <li>First stage: <b>meteors</b> of magma onto marks round everyone near, an <b>eruption</b> close in (rings of basalt and
 * magma bursting up) and its <b>flame breath</b>.</li>
 * <li>Second stage, <b>Molten Core</b>: it learns the <b>lava pool</b> (a burning pool under each player for a few
 * seconds) and <b>Rain of Fire</b> (fire thrown into the sky that hangs, then falls round its foe: the Sorcerer's ultimate,
 * through Powers' storm).</li>
 * <li>Third stage, <b>Cataclysm</b>: it is quicker, and the ground within a few blocks of it burns. Its ultimate: six
 * glowing fissures run out from it, then erupt; then six more, turned a twelfth of a turn. Stay off the glowing cracks (the
 * hint says so on the action bar). Where a fissure erupts the bare rock under it is left as magma, as a volcano's flow leaves
 * the ground (through the great disasters' shared {@link BlockBudget}, only natural rock, never a shrine's stone).</li>
 * </ul>
 */
public class MagmaTitan extends StagedBoss {
	public static final double HEALTH = 600.0;
	public static final int COLOR = 0xFF7A2E;
	/** Ticks between its Rains of Fire. */
	static final int RAIN_COOLDOWN = 400;
	/** The third stage's quickening. */
	static final double ENRAGE = 0.25;
	/** Ashes the scorch marks cool to. */
	private static final int ASH = 0x2A2220;

	private final Set<UUID> fissureHits = new HashSet<>();
	private double fissureAngle;

	public MagmaTitan(EntityType<? extends Monster> type, Level level) {
		super(type, level);
	}

	public static AttributeSupplier.Builder createAttributes() {
		return Monster.createMonsterAttributes().add(Attributes.MAX_HEALTH, HEALTH).add(Attributes.ATTACK_DAMAGE, 16.0)
			.add(Attributes.MOVEMENT_SPEED, 0.23).add(Attributes.ARMOR, 18.0).add(Attributes.ARMOR_TOUGHNESS, 6.0)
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

	private static @Nullable ServerLevel server(StagedBoss boss) {
		return boss.level() instanceof ServerLevel level ? level : null;
	}

	private static void burn(LivingEntity e, int seconds) {
		if (!e.fireImmune()) {
			e.igniteForSeconds(seconds);
		}
	}

	private void meteorAt(ServerLevel level, Vec3 at) {
		Fx.sigil(level, at.add(0, 0.05, 0), 3.0F, COLOR, 22);
		TitanFx.fall(level, at, Blocks.MAGMA_BLOCK.defaultBlockState(), 1.6F, 22.0F, 20);
		TitanFx.later(this, 20, () -> {
			level.explode(this, at.x, at.y + 0.5, at.z, 0.0F, false, Level.ExplosionInteraction.NONE);
			Fx.blast(level, at.add(0, 0.6, 0), 2.4F, COLOR);
			level.sendParticles(ParticleTypes.LAVA, at.x, at.y + 0.3, at.z, 20, 1, 0.3, 1, 0.3);
			level.sendParticles(ParticleTypes.LARGE_SMOKE, at.x, at.y + 0.5, at.z, 20, 1, 0.5, 1, 0.05);
			for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(at, at).inflate(2.8, 2.5, 2.8), e -> e != this && e.isAlive())) {
				this.hitTarget(e, 13.0F);
				burn(e, 5);
				Vec3 push = e.position().subtract(at).normalize();
				e.push(push.x, 0.5, push.z);
				e.needsSync = true;
			}
		});
	}

	/** Natural rock the fissures leave as magma: never a shrine's or anyone's built stone. */
	private static boolean scarrable(BlockState state) {
		return state.is(BlockTags.BASE_STONE_OVERWORLD) || state.is(BlockTags.BASE_STONE_NETHER) || state.is(Blocks.NETHERRACK)
			|| state.is(Blocks.BLACKSTONE) || state.is(Blocks.SMOOTH_BASALT) || state.is(Blocks.MAGMA_BLOCK);
	}

	/** Six lines out from it: glowing marks first ({@code erupt} false), then erupting in magma. */
	private void fissures(ServerLevel level, double base, boolean erupt) {
		Vec3 c = this.position();
		this.fissureHits.clear();
		for (int line = 0; line < 6; line++) {
			double a = base + line * Math.PI / 3;
			for (double d = 2; d <= 16; d += 1.3) {
				Vec3 q = this.ground(c.x + Math.cos(a) * d, c.z + Math.sin(a) * d, c.y);
				if (!erupt) {
					Fx.scorch(level, q.add(0, 0.02, 0), null, 1.0F, COLOR, ASH, 22);
					continue;
				}
				TitanFx.spike(level, q, Blocks.MAGMA_BLOCK.defaultBlockState(), 0.9F, 1.4F + this.random.nextFloat(), 10, 3, 24, true);
				level.sendParticles(ParticleTypes.LAVA, q.x, q.y + 0.5, q.z, 3, 0.3, 0.3, 0.3, 0);
				level.sendParticles(ParticleTypes.FLAME, q.x, q.y + 0.5, q.z, 4, 0.3, 0.6, 0.3, 0.02);
				BlockPos under = BlockPos.containing(q.x, q.y - 0.5, q.z);
				if (scarrable(level.getBlockState(under)) && !level.getBlockState(under).is(Blocks.MAGMA_BLOCK)) {
					BlockBudget.set(BlockBudget.Of.VOLCANO, level, under, Blocks.MAGMA_BLOCK.defaultBlockState());
				}
				for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(q, q).inflate(1.0, 2, 1.0), e -> e != this && e.isAlive())) {
					if (this.fissureHits.add(e.getUUID())) {
						this.hitTarget(e, 14.0F);
						burn(e, 5);
					}
				}
			}
		}
		this.playSound(erupt ? SoundEvents.GENERIC_EXPLODE.value() : SoundEvents.LAVA_AMBIENT, 2.5F, 0.5F);
	}

	@Override
	protected void registerAttacks() {
		this.attacks.add(BossAttack.of("meteor").range(0, 32).cooldown(110).duration(50).weight(12)
			.onTick((b, t, i) -> {
				ServerLevel level = server(b);
				if (i < 15 || (i - 15) % 6 != 0 || level == null) {
					return;
				}
				List<Player> players = this.playersNear(32);
				LivingEntity victim = players.isEmpty() ? t : players.get(this.random.nextInt(players.size()));
				this.meteorAt(level, this.ground(victim.getX() + this.random.nextGaussian() * 2.5, victim.getZ() + this.random.nextGaussian() * 2.5,
					victim.getY()));
				if (i == 15) {
					this.playSound(SoundEvents.BLAZE_SHOOT, 2.0F, 0.5F);
				}
			}));

		this.attacks.add(BossAttack.of("eruption").range(0, 6.5).cooldown(80).duration(36).weight(13)
			.onTick((b, t, i) -> {
				ServerLevel level = server(b);
				if (i != 20 || level == null) {
					return;
				}
				Vec3 c = this.position();
				this.hitArea(c, 6, 16.0F, 1.4);
				for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, this.getBoundingBox().inflate(6), e -> e != this)) {
					burn(e, 5);
				}
				Fx.ring(level, c.add(0, 0.2, 0), 6.0F, COLOR);
				for (int ring = 1; ring <= 3; ring++) {
					int r = ring;
					TitanFx.later(this, ring * 3, () -> {
						int n = 6 + r * 4;
						for (int k = 0; k < n; k++) {
							double a = Math.PI * 2 * k / n + r;
							Vec3 p = this.ground(c.x + Math.cos(a) * r * 2, c.z + Math.sin(a) * r * 2, c.y);
							TitanFx.spike(level, p, (k % 3 == 0 ? Blocks.MAGMA_BLOCK : Blocks.BASALT).defaultBlockState(), 0.8F,
								1.2F + this.random.nextFloat() * 1.4F, 20, 3, 24, k % 3 == 0);
						}
					});
				}
				level.sendParticles(ParticleTypes.LAVA, c.x, c.y + 0.5, c.z, 60, 3, 0.4, 3, 0.4);
				this.playSound(SoundEvents.GENERIC_EXPLODE.value(), 2.0F, 0.6F);
			}));

		this.attacks.add(BossAttack.of("flame_breath").range(0, 10).cooldown(120).duration(50).weight(10)
			.onTick((b, t, i) -> {
				ServerLevel level = server(b);
				if (i < 10 || i > 45 || level == null) {
					return;
				}
				this.faceTowards(t.position());
				Vec3 mouth = this.front(1.4, 0.82);
				Vec3 dir = t.getEyePosition().subtract(mouth).normalize();
				for (int k = 0; k < 12; k++) {
					Vec3 d = dir.add(this.random.nextGaussian() * 0.15, this.random.nextGaussian() * 0.15, this.random.nextGaussian() * 0.15).normalize();
					level.sendParticles(k < 9 ? ParticleTypes.FLAME : ParticleTypes.SMOKE, mouth.x, mouth.y, mouth.z, 0, d.x, d.y, d.z,
						0.5 + this.random.nextDouble() * 0.35);
				}
				if (i % 2 == 0) {
					for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, this.getBoundingBox().inflate(11), e -> e != this && e.isAlive())) {
						if (inCone(e, mouth, dir, 28, 10.5)) {
							this.hitTarget(e, 2.5F);
							burn(e, 4);
						}
					}
				}
				if (i % 10 == 0) {
					this.playSound(SoundEvents.FIRECHARGE_USE, 2.0F, 0.5F);
				}
			}));

		this.attacks.add(BossAttack.of("lava_pool").stage(1).range(0, 20).cooldown(140).duration(30).weight(10)
			.onTick((b, t, i) -> {
				ServerLevel level = server(b);
				if (i != 16 || level == null) {
					return;
				}
				for (Player p : this.playersNear(20)) {
					Vec3 c = this.ground(p.getX(), p.getZ(), p.getY());
					Fx.pool(level, c.add(0, 0.05, 0), 2.2F, COLOR, 110);
					for (int k = 1; k <= 10; k++) {
						TitanFx.later(this, 10 + k * 10, () -> {
							level.sendParticles(ParticleTypes.FLAME, c.x, c.y + 0.2, c.z, 12, 1.4, 0.05, 1.4, 0.01);
							for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(c, c).inflate(2, 1.5, 2), e -> e != this && e.isAlive())) {
								this.hitTarget(e, 3.0F);
								burn(e, 3);
							}
						});
					}
				}
				this.playSound(SoundEvents.LAVA_POP, 2.0F, 0.5F);
			}));

		// (Andy, 2026-12-09: "bosses as well") Rain of Fire from the second stage: it throws fire into the sky, the hint warns,
		// the cloud hangs a moment, then it comes down round its foe (Powers' storm, com.jaymoskingdoms.RainOfFire)
		this.attacks.add(BossAttack.of("rain_of_fire").stage(1).range(0, 32).cooldown(RAIN_COOLDOWN).duration(50).weight(8).animation("attack.meteor")
			.onStart((b, t, i) -> this.hint("rain_of_fire"))
			.onTick((b, t, i) -> {
				if (i == 15 && server(b) != null) {
					com.jaymoskingdoms.RainOfFire.storm(this, "rain", 1.0F, false);
				}
			}));

		// the third stage's ultimate: six glowing fissures erupt, then six more, turned
		this.attacks.add(BossAttack.of("cataclysm").stage(2).range(0, 18).cooldown(380).duration(72).weight(9).animation("attack.eruption")
			.onStart((b, t, i) -> {
				this.hint("cataclysm");
				this.fissureAngle = this.random.nextDouble() * Math.PI * 2;
			})
			.onTick((b, t, i) -> {
				ServerLevel level = server(b);
				if (level == null) {
					return;
				}
				if (i == 0) {
					this.fissures(level, this.fissureAngle, false);
				} else if (i == 18) {
					this.fissures(level, this.fissureAngle, true);
				} else if (i == 30) {
					this.fissures(level, this.fissureAngle + Math.PI / 6, false);
				} else if (i == 48) {
					this.fissures(level, this.fissureAngle + Math.PI / 6, true);
				}
			}));
	}

	@Override
	protected void passiveTick(ServerLevel level, @Nullable LivingEntity target) {
		if (this.stage() >= 2 && this.tickCount % 20 == 0) {
			this.enrage();
			for (Player p : this.playersNear(4.5)) {
				burn(p, 3);
			}
			Fx.ring(level, this.position().add(0, 0.2, 0), 4.5F, COLOR);
		}
	}

	@Override
	protected void onStageChange(int stage) {
		if (!(this.level() instanceof ServerLevel level)) {
			return;
		}
		Vec3 c = this.position();
		this.hitArea(c, 7, 8.0F, 2.0);
		level.sendParticles(ParticleTypes.LAVA, c.x, c.y + 2, c.z, 120, 3, 2, 3, 0.5);
		if (stage == 2) {
			this.enrage();
		}
	}

	/** The third stage's quickening (also put back after a reload, from {@link #passiveTick}). */
	private void enrage() {
		AttributeInstance speed = this.getAttribute(Attributes.MOVEMENT_SPEED);
		if (speed != null) {
			speed.addOrUpdateTransientModifier(new AttributeModifier(JaymosKingdoms.id("magma_titan_enrage"), ENRAGE,
				AttributeModifier.Operation.ADD_MULTIPLIED_BASE));
		}
	}

	@Override
	public void tick() {
		super.tick();
		if (this.level().isClientSide() && this.random.nextInt(3) == 0) {
			this.level().addParticle(ParticleTypes.LAVA, this.getRandomX(1.2), this.getRandomY(), this.getRandomZ(1.2), 0, 0, 0);
		}
	}
}

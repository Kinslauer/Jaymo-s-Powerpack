package com.jaymoskingdoms.titans;

import com.jaymoskingdoms.Fx;
import com.jaymoskingdoms.bosses.BossAttack;
import com.jaymoskingdoms.bosses.StagedBoss;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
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
 * The Frost Titan: a giant of packed ice and old snow that wakes at a frost shrine on the frozen peaks when a frost sigil is
 * laid on its altar ({@link TitanAltarBlock}). Ported from Celestial Ascent's {@code FrostTitan} by lonitys (GNU GPL v3; see
 * {@code licenses/celestialascent/NOTICE}): its model, animations, textures and moves, on our {@link StagedBoss}.
 * <ul>
 * <li>First stage: a <b>slam</b> close in (a ring of ice spikes and a chill), a line of <b>ice spikes</b> along the ground
 * at its target (marked first), and its <b>frost breath</b>.</li>
 * <li>Second stage, <b>Glacial Wrath</b>: a ring of packed ice bursts up round it as it changes, and it learns the
 * <b>blizzard</b> (snow over everyone near, and spikes under their feet).</li>
 * <li>Third stage, <b>Absolute Zero</b>: its ultimate; the ground ices over, and anyone standing still is frozen solid
 * and hurt. Keep moving (the hint says so on the action bar).</li>
 * </ul>
 * Its cold is real cold: it frosts the body over as powder snow does (vanilla's freezing), and with Jaymo's Kitchen it
 * takes body heat ({@link #bodyHeat}, a weather of Kitchen's {@code BodyHeat}, so warm clothes and a fire help after).
 */
public class FrostTitan extends StagedBoss {
	public static final double HEALTH = 400.0;
	public static final int COLOR = 0x9FE8FF;
	/** Absolute Zero: a player who moved less than this (blocks) since the last check is frozen solid. */
	static final double STILL = 2.0;
	/** The body heat the titan's cold takes while it lasts (Kitchen's scale, -100 frozen to 100), at its hardest. */
	static final double FROZEN_SOLID = -90.0, BITTER = -45.0, CHILLED = -25.0;
	private static final BlockParticleOption ICE = new BlockParticleOption(ParticleTypes.BLOCK, Blocks.BLUE_ICE.defaultBlockState());
	private static final int COLD_SCORCH = 0xE8F6FF;

	/** By player: until when (game time) the titan's cold lies on them, and how hard. */
	private static final Map<UUID, double[]> COLD = new HashMap<>();

	/** Where each player stood at the last Absolute Zero check. */
	private final Map<UUID, Vec3> stillCheck = new HashMap<>();

	public FrostTitan(EntityType<? extends Monster> type, Level level) {
		super(type, level);
	}

	public static AttributeSupplier.Builder createAttributes() {
		return Monster.createMonsterAttributes().add(Attributes.MAX_HEALTH, HEALTH).add(Attributes.ATTACK_DAMAGE, 14.0)
			.add(Attributes.MOVEMENT_SPEED, 0.24).add(Attributes.ARMOR, 14.0).add(Attributes.ARMOR_TOUGHNESS, 6.0)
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

	@Override
	public boolean canFreeze() {
		return false;
	}

	/**
	 * What the titan's cold does to {@code player}'s body heat now (Kitchen's {@code BodyHeat} weather, registered by
	 * {@code KitchenCompat}): nothing once it has worn off.
	 */
	public static double bodyHeat(ServerPlayer player) {
		double[] cold = COLD.get(player.getUUID());
		if (cold == null) {
			return 0.0;
		}
		if (cold[0] < player.level().getGameTime()) {
			COLD.remove(player.getUUID());
			return 0.0;
		}
		return cold[1];
	}

	/** Frosts {@code e} over ({@code freezeTicks} more frozen ticks) and slows it; a player's body heat falls by {@code heat}. */
	private void chill(LivingEntity e, int freezeTicks, int slowAmp, double heat, int heatTicks) {
		if (!e.canFreeze()) {
			return;
		}
		e.setTicksFrozen(Math.min(e.getTicksFrozen() + freezeTicks, e.getTicksRequiredToFreeze() + 260));
		e.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 60, slowAmp), this);
		if (e instanceof ServerPlayer p) {
			long until = p.level().getGameTime() + heatTicks;
			COLD.merge(p.getUUID(), new double[] {until, heat}, (a, b) -> new double[] {Math.max(a[0], b[0]), Math.min(a[1], b[1])});
		}
	}

	private void hitCold(ServerLevel level, LivingEntity e, float damage) {
		e.hurtServer(level, this.damageSources().source(DamageTypes.FREEZE, this), damage);
	}

	private static @Nullable ServerLevel server(StagedBoss boss) {
		return boss.level() instanceof ServerLevel level ? level : null;
	}

	@Override
	protected void registerAttacks() {
		this.attacks.add(BossAttack.of("slam").range(0, 5.5).cooldown(70).duration(30).weight(14)
			.onTick((b, t, i) -> {
				ServerLevel level = server(b);
				if (i != 18 || level == null) {
					return;
				}
				Vec3 c = this.position();
				this.hitArea(c, 5.0, 14.0F, 1.2);
				for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(c, c).inflate(5), e -> e != this)) {
					this.chill(e, 80, 1, CHILLED, 60);
				}
				level.sendParticles(ICE, c.x, c.y + 0.2, c.z, 80, 2.5, 0.2, 2.5, 0.3);
				Fx.ring(level, c.add(0, 0.2, 0), 4.5F, COLOR);
				for (int k = 0; k < 10; k++) {
					double a = Math.PI * 2 * k / 10;
					TitanFx.spike(level, this.ground(c.x + Math.cos(a) * 3.5, c.z + Math.sin(a) * 3.5, c.y), Blocks.BLUE_ICE.defaultBlockState(),
						0.6F, 1.6F + this.random.nextFloat(), 25, 3, 26, false);
				}
				this.playSound(SoundEvents.GLASS_BREAK, 2.0F, 0.5F);
				this.playSound(SoundEvents.GENERIC_EXPLODE.value(), 1.2F, 0.7F);
			}));

		this.attacks.add(BossAttack.of("ice_spikes").range(3, 18).cooldown(80).duration(30).weight(12)
			.onStart((b, t, i) -> {
				ServerLevel level = server(b);
				if (level == null) {
					return;
				}
				Vec3 dir = this.flatDirTo(t);
				for (int k = 1; k <= 12; k++) {
					Vec3 p = this.position().add(dir.scale(k * 1.4));
					Fx.sigil(level, this.ground(p.x, p.z, this.getY()).add(0, 0.05, 0), 0.9F, COLOR, 12 + k * 2);
				}
			})
			.onTick((b, t, i) -> {
				ServerLevel level = server(b);
				if (i != 12 || level == null) {
					return;
				}
				Vec3 dir = this.flatDirTo(t);
				Vec3 start = this.position();
				this.playSound(SoundEvents.GLASS_BREAK, 2.0F, 0.7F);
				for (int k = 1; k <= 12; k++) {
					int step = k;
					TitanFx.later(this, k * 2, () -> {
						Vec3 p = this.ground(start.x + dir.x * step * 1.4, start.z + dir.z * step * 1.4, start.y);
						TitanFx.spike(level, p, (step % 2 == 0 ? Blocks.PACKED_ICE : Blocks.BLUE_ICE).defaultBlockState(), 0.9F,
							2.2F + this.random.nextFloat() * 1.3F, 18, 3, 34, false);
						level.sendParticles(ICE, p.x, p.y + 0.5, p.z, 12, 0.4, 0.4, 0.4, 0.2);
						for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(p, p).inflate(1.3, 2.5, 1.3), e -> e != this && e.isAlive())) {
							this.hitTarget(e, 11.0F);
							this.chill(e, 120, 2, BITTER, 80);
							e.push(0, 0.6, 0);
							e.needsSync = true;
						}
						this.playSound(SoundEvents.AMETHYST_BLOCK_BREAK, 1.2F, 0.6F);
					});
				}
			}));

		this.attacks.add(BossAttack.of("frost_breath").range(0, 9).cooldown(120).duration(50).weight(10)
			.onTick((b, t, i) -> {
				ServerLevel level = server(b);
				if (i < 10 || i > 45 || level == null) {
					return;
				}
				this.faceTowards(t.position());
				Vec3 mouth = this.front(1.2, 0.82);
				Vec3 dir = t.getEyePosition().subtract(mouth).normalize();
				for (int k = 0; k < 10; k++) {
					Vec3 d = dir.add(this.random.nextGaussian() * 0.15, this.random.nextGaussian() * 0.15, this.random.nextGaussian() * 0.15).normalize();
					level.sendParticles(k < 7 ? ParticleTypes.SNOWFLAKE : ParticleTypes.CLOUD, mouth.x, mouth.y, mouth.z, 0, d.x, d.y, d.z,
						0.45 + this.random.nextDouble() * 0.35);
				}
				if (i % 2 == 0) {
					for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, this.getBoundingBox().inflate(10), e -> e != this && e.isAlive())) {
						if (inCone(e, mouth, dir, 28, 9.5)) {
							this.hitCold(level, e, 2.5F);
							this.chill(e, 14, 2, BITTER, 40);
							e.clearFire();
						}
					}
				}
				if (i % 8 == 0) {
					this.playSound(SoundEvents.POWDER_SNOW_STEP, 2.0F, 0.5F);
				}
			}));

		this.attacks.add(BossAttack.of("blizzard").stage(1).range(0, 22).cooldown(200).duration(60).weight(9)
			.onTick((b, t, i) -> {
				ServerLevel level = server(b);
				if (level == null) {
					return;
				}
				Vec3 c = this.position();
				for (int k = 0; k < 6; k++) {
					double a = this.random.nextDouble() * Math.PI * 2, r = this.random.nextDouble() * 14;
					level.sendParticles(ParticleTypes.SNOWFLAKE, c.x + Math.cos(a) * r, c.y + 4 + this.random.nextDouble() * 4, c.z + Math.sin(a) * r, 2, 0.5,
						0.5, 0.5, 0.05);
				}
				if (i % 5 == 0) {
					for (Player p : this.playersNear(14)) {
						this.hitCold(level, p, 2.0F);
						this.chill(p, 12, 1, BITTER, 40);
					}
				}
				if (i % 12 == 6) {
					for (Player p : this.playersNear(16)) {
						Vec3 at = this.ground(p.getX() + this.random.nextGaussian() * 1.5, p.getZ() + this.random.nextGaussian() * 1.5, p.getY());
						Fx.sigil(level, at.add(0, 0.05, 0), 1.6F, COLOR, 14);
						TitanFx.later(this, 14, () -> {
							TitanFx.spike(level, at, Blocks.BLUE_ICE.defaultBlockState(), 1.0F, 3.2F, 10, 3, 30, false);
							for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(at, at).inflate(1.2, 3, 1.2), e -> e != this && e.isAlive())) {
								this.hitTarget(e, 10.0F);
								this.chill(e, 100, 2, BITTER, 80);
							}
							this.playSound(SoundEvents.GLASS_BREAK, 1.5F, 0.6F);
						});
					}
				}
				if (i % 20 == 0) {
					this.playSound(SoundEvents.ELYTRA_FLYING, 1.5F, 0.6F);
				}
			}));

		// the third stage's ultimate: the ground ices over; anyone who stands still is frozen solid
		this.attacks.add(BossAttack.of("absolute_zero").stage(2).range(0, 24).cooldown(400).duration(100).weight(9).animation("attack.blizzard")
			.onStart((b, t, i) -> {
				this.hint("absolute_zero");
				this.stillCheck.clear();
				for (Player p : this.playersNear(24)) {
					this.stillCheck.put(p.getUUID(), p.position());
				}
				this.playSound(SoundEvents.GLASS_BREAK, 3.0F, 0.3F);
			})
			.onTick((b, t, i) -> {
				ServerLevel level = server(b);
				if (level == null) {
					return;
				}
				Vec3 c = this.position();
				if (i % 4 == 0) {
					for (int k = 0; k < 6; k++) {
						double a = this.random.nextDouble() * Math.PI * 2, r = 2 + this.random.nextDouble() * 16;
						Fx.scorch(level, this.ground(c.x + Math.cos(a) * r, c.z + Math.sin(a) * r, c.y).add(0, 0.02, 0), null, 1.2F, COLOR, COLD_SCORCH, 30);
					}
				}
				level.sendParticles(ParticleTypes.SNOWFLAKE, c.x, c.y + 3, c.z, 20, 10, 2, 10, 0.02);
				if (i < 20 || i % 20 != 0) {
					return;
				}
				for (Player p : this.playersNear(24)) {
					Vec3 before = this.stillCheck.getOrDefault(p.getUUID(), p.position());
					if (p.position().distanceTo(before) < STILL) {
						// stood still: frozen solid
						p.setTicksFrozen(Math.min(p.getTicksRequiredToFreeze() + 160, p.getTicksFrozen() + 120));
						p.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 40, 3), this);
						this.hitCold(level, p, 7.0F);
						this.chill(p, 0, 3, FROZEN_SOLID, 100);
						TitanFx.spike(level, p.position(), Blocks.PACKED_ICE.defaultBlockState(), 1.4F, 2.4F, 8, 4, 30, false);
						this.playSound(SoundEvents.GLASS_BREAK, 1.5F, 0.5F);
					} else {
						this.chill(p, 20, 0, CHILLED, 30);
					}
					this.stillCheck.put(p.getUUID(), p.position());
				}
			}));
	}

	@Override
	protected void onStageChange(int stage) {
		if (!(this.level() instanceof ServerLevel level)) {
			return;
		}
		Vec3 c = this.position();
		for (int k = 0; k < 16; k++) {
			double a = Math.PI * 2 * k / 16;
			TitanFx.spike(level, this.ground(c.x + Math.cos(a) * 9, c.z + Math.sin(a) * 9, c.y), Blocks.PACKED_ICE.defaultBlockState(), 1.2F,
				4.0F + this.random.nextFloat() * 2, 10, 8, 200, false);
		}
		this.hitArea(c, 7, 6.0F, 2.2);
		level.sendParticles(ParticleTypes.SNOWFLAKE, c.x, c.y + 2, c.z, 200, 4, 2, 4, 0.2);
	}

	@Override
	public void tick() {
		super.tick();
		if (this.level().isClientSide() && this.random.nextInt(2) == 0) {
			this.level().addParticle(ParticleTypes.SNOWFLAKE, this.getRandomX(1.2), this.getRandomY(), this.getRandomZ(1.2), 0, -0.02, 0);
		}
	}
}

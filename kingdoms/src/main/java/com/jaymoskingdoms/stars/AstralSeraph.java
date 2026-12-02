package com.jaymoskingdoms.stars;

import com.jaymoskingdoms.Fx;
import com.jaymoskingdoms.bosses.BossAttack;
import com.jaymoskingdoms.bosses.FlyingStagedBoss;
import com.jaymoskingdoms.bosses.StagedBoss;
import com.jaymoskingdoms.titans.TitanFx;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The Astral Seraph: a winged thing of starlight that wakes at its sanctum, floating high in the Aether's open sky, when
 * sixteen stardust are offered at the altar there ({@link SanctumAltarBlock}). Celestial Ascent's {@code AstralSeraph} by
 * lonitys (GNU GPL v3; see {@code licenses/celestialascent/NOTICE}): its model, animations, textures and moves, on our
 * {@link FlyingStagedBoss}.
 * <ul>
 * <li>First stage: <b>light lances</b> (star crystals fall where everyone near is heading, marked first), a <b>wing gust</b>
 * that throws you back and a <b>dive</b>.</li>
 * <li>Second stage, <b>Radiant Wings</b>: a <b>radiant nova</b>, a ring of light running out over the ground (jump it).</li>
 * <li>Third stage, <b>Crystal Choir</b>: its ultimate, three star crystals rise from the ground round it and heal it for as
 * long as they stand; break them (the hint says so on the action bar).</li>
 * </ul>
 */
public class AstralSeraph extends FlyingStagedBoss {
	public static final double HEALTH = 1200.0;
	public static final int COLOR = 0xFFF4D6;
	/** Each choir crystal standing heals it this share of its health a second. */
	static final float CHOIR_HEAL = 0.015F;
	static final double CHOIR_RADIUS = 9.0;

	private final Set<UUID> diveHits = new HashSet<>();
	/** The Crystal Choir's star crystals, real blocks that anyone may break. */
	private final List<BlockPos> choir = new ArrayList<>();

	public AstralSeraph(EntityType<? extends Monster> type, Level level) {
		super(type, level);
		this.xpReward = 2000;
	}

	public static AttributeSupplier.Builder createAttributes() {
		return Monster.createMonsterAttributes().add(Attributes.MAX_HEALTH, HEALTH).add(Attributes.ATTACK_DAMAGE, 18.0)
			.add(Attributes.MOVEMENT_SPEED, 0.3).add(Attributes.FLYING_SPEED, 0.6).add(Attributes.ARMOR, 18.0).add(Attributes.ARMOR_TOUGHNESS, 10.0)
			.add(Attributes.KNOCKBACK_RESISTANCE, 1.0).add(Attributes.FOLLOW_RANGE, 64.0);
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

	/** A star crystal falls on {@code at}, marked a second before, and shatters. */
	private void lance(ServerLevel level, Vec3 at) {
		Fx.sigil(level, at.add(0, 0.05, 0), 1.8F, COLOR, 20);
		TitanFx.fall(level, at, Stars.STAR_CRYSTAL.defaultBlockState(), 1.6F, 18.0F, 18);
		TitanFx.later(this, 18, () -> {
			level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Stars.STAR_CRYSTAL.defaultBlockState()), at.x, at.y + 0.5, at.z, 40,
				0.6, 0.6, 0.6, 0.2);
			Fx.burst(level, at.x, at.y + 0.5, at.z, COLOR, 1.2F, 20, 0.8, 0.6, 0.8);
			for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(at, at).inflate(1.8, 2.5, 1.8),
				e -> e != this && !(e instanceof StagedBoss) && e.isAlive())) {
				this.hitTarget(e, 16.0F);
			}
			this.playSound(SoundEvents.AMETHYST_CLUSTER_BREAK, 2.0F, 0.8F);
		});
	}

	@Override
	protected void registerAttacks() {
		this.attacks.add(BossAttack.of("light_lances").range(0, 40).cooldown(80).duration(40).weight(13)
			.onTick((b, t, i) -> {
				ServerLevel level = server(b);
				if (level == null || i < 8 || i % 4 != 0) {
					return;
				}
				for (Player p : this.playersNear(40)) {
					Vec3 lead = p.position().add(p.getDeltaMovement().scale(10));
					this.lance(level, this.ground(lead.x + this.random.nextGaussian(), lead.z + this.random.nextGaussian(), p.getY()));
				}
			}));

		this.attacks.add(BossAttack.of("wing_gust").range(0, 16).cooldown(70).duration(30).weight(11)
			.onTick((b, t, i) -> {
				ServerLevel level = server(b);
				if (level == null || i != 14) {
					return;
				}
				Vec3 o = this.position().add(0, this.getBbHeight() / 2, 0);
				Vec3 dir = t.getEyePosition().subtract(o).normalize();
				Fx.wave(level, o, dir, 16, 4.0F, COLOR, 14);
				for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, this.getBoundingBox().inflate(17),
					e -> e != this && !(e instanceof StagedBoss) && e.isAlive())) {
					if (inCone(e, o, dir, 32, 16.5)) {
						this.hitTarget(e, 9.0F);
						e.push(dir.x * 2.2, 0.6, dir.z * 2.2);
						e.syncVelocity = true;
					}
				}
				this.playSound(SoundEvents.ENDER_DRAGON_FLAP, 2.0F, 1.3F);
			}));

		this.attacks.add(BossAttack.of("dive").range(4, 30).cooldown(90).duration(30).weight(11).mobile()
			.onTick((b, t, i) -> {
				ServerLevel level = server(b);
				if (level == null) {
					return;
				}
				if (i == 10) {
					this.diveHits.clear();
					Vec3 dir = t.position().add(0, 1, 0).subtract(this.position()).normalize();
					this.setDeltaMovement(dir.scale(2.4));
					this.faceTowards(t.position());
					this.playSound(SoundEvents.PHANTOM_SWOOP, 2.0F, 0.6F);
				}
				if (i >= 10 && i <= 24) {
					level.sendParticles(Fx.spark(COLOR, 1.0F), this.getX(), this.getY() + 1, this.getZ(), 6, 0.6, 0.6, 0.6, 0.05);
					for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, this.getBoundingBox().inflate(1.5),
						e -> e != this && !(e instanceof StagedBoss) && e.isAlive())) {
						if (this.diveHits.add(e.getUUID())) {
							this.hitTarget(e, 18.0F);
							e.push(0, 0.8, 0);
							e.syncVelocity = true;
						}
					}
				}
			}));

		this.attacks.add(BossAttack.of("radiant_nova").stage(1).range(0, 24).cooldown(160).duration(50).weight(10)
			.onTick((b, t, i) -> {
				ServerLevel level = server(b);
				if (level == null) {
					return;
				}
				if (i < 20) {
					level.sendParticles(Fx.spark(COLOR, 1.2F), this.getX(), this.getY() + this.getBbHeight() / 2, this.getZ(), 10, 1.5, 1.5, 1.5, 0.02);
					return;
				}
				double r = (i - 20) * 0.9;
				Vec3 c = this.ground(this.getX(), this.getZ(), this.getY() - 8).add(0, 0.6, 0);
				if (i % 3 == 0) {
					Fx.ring(level, c, (float)r, COLOR);
				}
				for (Player p : this.playersNear(30)) {
					double d = Math.hypot(p.getX() - c.x, p.getZ() - c.z);
					if (Math.abs(d - r) < 0.9 && p.getY() - c.y < 2.2) {
						this.hitTarget(p, 14.0F);
					}
				}
				if (i == 20) {
					this.playSound(SoundEvents.BEACON_DEACTIVATE, 3.0F, 1.6F);
				}
			}));

		// the third stage's ultimate: three star crystals rise round it and heal it until they are broken
		this.attacks.add(BossAttack.of("crystal_choir").stage(2).range(0, 30).cooldown(600).duration(30).weight(9).animation("attack.radiant_nova")
			.when((b, t) -> this.choir.isEmpty())
			.onTick((b, t, i) -> {
				ServerLevel level = server(b);
				if (level == null || i != 15) {
					return;
				}
				this.hint("crystal_choir");
				Vec3 c = this.ground(this.getX(), this.getZ(), this.getY() - 8);
				for (int k = 0; k < 3; k++) {
					double a = this.random.nextDouble() * 0.5 + k * Math.PI * 2 / 3;
					BlockPos pos = BlockPos.containing(this.ground(c.x + Math.cos(a) * CHOIR_RADIUS, c.z + Math.sin(a) * CHOIR_RADIUS, c.y));
					if (!level.getBlockState(pos).isAir() || !level.getBlockState(pos.below()).isFaceSturdy(level, pos.below(), Direction.UP)) {
						continue;
					}
					level.setBlockAndUpdate(pos, Stars.STAR_CRYSTAL.defaultBlockState());
					this.choir.add(pos);
					Fx.blast(level, Vec3.atCenterOf(pos), 1.5F, COLOR);
				}
				this.playSound(SoundEvents.AMETHYST_BLOCK_CHIME, 3.0F, 0.6F);
			}));
	}

	@Override
	protected void passiveTick(ServerLevel level, @Nullable LivingEntity target) {
		if (this.choir.isEmpty()) {
			return;
		}
		this.choir.removeIf(p -> !level.getBlockState(p).is(Stars.STAR_CRYSTAL));
		if (this.tickCount % 20 != 0 || this.choir.isEmpty()) {
			return;
		}
		Vec3 heart = this.position().add(0, this.getBbHeight() / 2, 0);
		for (BlockPos p : this.choir) {
			this.heal(this.getMaxHealth() * CHOIR_HEAL);
			Fx.beam(level, Vec3.atCenterOf(p), heart, 0.15F, COLOR, 12);
		}
		this.playSound(SoundEvents.AMETHYST_BLOCK_RESONATE, 1.5F, 1.4F);
	}

	/** On each change it throws a star crystal at everyone near. */
	@Override
	protected void onStageChange(int stage) {
		if (this.level() instanceof ServerLevel level) {
			level.sendParticles(Fx.spark(COLOR, 1.4F), this.getX(), this.getY() + 1.5, this.getZ(), 120, 3, 3, 3, 0.2);
			for (Player p : this.playersNear(40)) {
				this.lance(level, this.ground(p.getX(), p.getZ(), p.getY()));
			}
		}
	}

	/** Its choir falls silent with it: the crystals still standing shatter. */
	private void clearChoir() {
		for (BlockPos p : this.choir) {
			if (this.level().getBlockState(p).is(Stars.STAR_CRYSTAL)) {
				this.level().destroyBlock(p, false);
			}
		}
		this.choir.clear();
	}

	@Override
	public void die(DamageSource source) {
		this.clearChoir();
		super.die(source);
	}

	@Override
	protected void addAdditionalSaveData(ValueOutput output) {
		super.addAdditionalSaveData(output);
		output.store("choir", BlockPos.CODEC.listOf(), List.copyOf(this.choir));
	}

	@Override
	protected void readAdditionalSaveData(ValueInput input) {
		super.readAdditionalSaveData(input);
		this.choir.clear();
		input.read("choir", BlockPos.CODEC.listOf()).ifPresent(this.choir::addAll);
	}

	@Override
	public void tick() {
		super.tick();
		if (this.level().isClientSide() && this.random.nextInt(2) == 0) {
			this.level().addParticle(ParticleTypes.END_ROD, this.getRandomX(1.0), this.getRandomY(), this.getRandomZ(1.0), 0, -0.02, 0);
		}
	}
}

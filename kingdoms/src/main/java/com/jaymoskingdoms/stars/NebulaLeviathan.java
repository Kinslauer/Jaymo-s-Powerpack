package com.jaymoskingdoms.stars;

import com.jaymoskingdoms.Fx;
import com.jaymoskingdoms.bosses.BossAttack;
import com.jaymoskingdoms.bosses.FlyingStagedBoss;
import com.jaymoskingdoms.bosses.StagedBoss;
import com.jaymoskingdoms.titans.TitanFx;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The Nebula Leviathan: a star-serpent that swims the open sky under the Aether's islands, woken at its sanctum there when
 * sixteen stardust are offered at the altar ({@link SanctumAltarBlock}). Celestial Ascent's {@code NebulaLeviathan} by
 * lonitys (GNU GPL v3; see {@code licenses/celestialascent/NOTICE}): its model, animations, textures and moves, on our
 * {@link FlyingStagedBoss}. Its body trails far past its box, so its renderer draws it while any of it is on screen.
 * <ul>
 * <li>First stage: a lunging <b>void bite</b> (withers), <b>nebula breath</b> (a cone that darkens) and its <b>coils</b>
 * round its target (slows).</li>
 * <li>Second stage, <b>Starving Deep</b>: <b>star rain</b>, starstone falling where everyone near stands, marked first.</li>
 * <li>Third stage, <b>Devourer of Stars</b>: its ultimate, it holds still and draws everything near toward its mouth, the
 * living and the things they dropped alike (pure movement, nothing struck while it draws), then bites; get out of its reach
 * before it closes (the hint says so on the action bar).</li>
 * </ul>
 */
public class NebulaLeviathan extends FlyingStagedBoss {
	public static final double HEALTH = 1400.0;
	public static final int COLOR = 0xB45CFF;
	/** The devour: how far it draws from, how hard (blocks a tick, added each tick), when it bites and how wide. */
	static final double DEVOUR_REACH = 26.0, DEVOUR_PULL = 0.07, BITE_RADIUS = 5.0;
	static final int DEVOUR_DRAW_TICKS = 48, DEVOUR_BITE = 52;

	private final Set<UUID> biteHits = new HashSet<>();

	public NebulaLeviathan(EntityType<? extends Monster> type, Level level) {
		super(type, level);
		this.xpReward = 2200;
	}

	public static AttributeSupplier.Builder createAttributes() {
		return Monster.createMonsterAttributes().add(Attributes.MAX_HEALTH, HEALTH).add(Attributes.ATTACK_DAMAGE, 20.0)
			.add(Attributes.MOVEMENT_SPEED, 0.3).add(Attributes.FLYING_SPEED, 0.6).add(Attributes.ARMOR, 20.0).add(Attributes.ARMOR_TOUGHNESS, 10.0)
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

	@Override
	protected double hoverHeight() {
		return 4.0;
	}

	@Override
	protected double orbitRadius() {
		return 12.0;
	}

	@Override
	protected double flySpeed() {
		return 0.6;
	}

	private static @Nullable ServerLevel server(StagedBoss boss) {
		return boss.level() instanceof ServerLevel level ? level : null;
	}

	private boolean prey(LivingEntity e) {
		return e != this && !(e instanceof StagedBoss) && e.isAlive() && !(e instanceof Player p && (p.isCreative() || p.isSpectator()));
	}

	@Override
	protected void registerAttacks() {
		this.attacks.add(BossAttack.of("void_bite").range(3, 26).cooldown(60).duration(26).weight(13).mobile()
			.onTick((b, t, i) -> {
				if (i == 8) {
					this.biteHits.clear();
					this.faceTowards(t.position());
					this.setDeltaMovement(t.getEyePosition().subtract(this.position()).normalize().scale(2.2));
					this.playSound(SoundEvents.RAVAGER_ATTACK, 2.0F, 0.5F);
				}
				if (i >= 8 && i <= 20) {
					for (LivingEntity e : this.level().getEntitiesOfClass(LivingEntity.class, this.getBoundingBox().inflate(1.2), this::prey)) {
						if (this.biteHits.add(e.getUUID())) {
							this.hitTarget(e, 20.0F);
							e.addEffect(new MobEffectInstance(MobEffects.WITHER, 60, 1), this);
						}
					}
				}
			}));

		this.attacks.add(BossAttack.of("nebula_breath").range(0, 14).cooldown(110).duration(50).weight(11)
			.onTick((b, t, i) -> {
				ServerLevel level = server(b);
				if (level == null || i < 10 || i > 44) {
					return;
				}
				this.faceTowards(t.position());
				Vec3 mouth = this.front(2.0, 0.5);
				Vec3 dir = t.getEyePosition().subtract(mouth).normalize();
				if (i % 5 == 0) {
					Fx.wave(level, mouth, dir, 14, 3.0F, COLOR, 10);
				}
				level.sendParticles(Fx.miasma(COLOR, 1.6F), mouth.x + dir.x * 3, mouth.y + dir.y * 3, mouth.z + dir.z * 3, 8, 1.2, 0.8, 1.2, 0.05);
				if (i % 3 == 0) {
					for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, this.getBoundingBox().inflate(15), this::prey)) {
						if (inCone(e, mouth, dir, 25, 14)) {
							this.hitTarget(e, 4.0F);
							e.addEffect(new MobEffectInstance(MobEffects.DARKNESS, 80, 0), this);
						}
					}
				}
			}));

		this.attacks.add(BossAttack.of("coil").range(0, 18).cooldown(150).duration(60).weight(9).mobile()
			.onTick((b, t, i) -> {
				ServerLevel level = server(b);
				if (level == null) {
					return;
				}
				double a = i * 0.32;
				Vec3 desired = t.position().add(Math.cos(a) * 4, 1.2, Math.sin(a) * 4);
				this.setDeltaMovement(desired.subtract(this.position()).scale(0.5));
				this.faceTowards(desired.add(Math.cos(a + 0.5) * 4, 0, Math.sin(a + 0.5) * 4));
				level.sendParticles(Fx.miasma(COLOR, 1.2F), this.getX(), this.getY() + 1, this.getZ(), 4, 0.5, 0.5, 0.5, 0);
				if (i % 10 == 0) {
					for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, t.getBoundingBox().inflate(4.5), this::prey)) {
						this.hitTarget(e, 6.0F);
						e.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 40, 3), this);
					}
				}
			}));

		this.attacks.add(BossAttack.of("star_rain").stage(1).range(0, 40).cooldown(140).duration(50).weight(10)
			.onTick((b, t, i) -> {
				ServerLevel level = server(b);
				if (level == null || i < 10 || i % 5 != 0) {
					return;
				}
				for (Player p : this.playersNear(40)) {
					Vec3 at = this.ground(p.getX() + this.random.nextGaussian() * 3, p.getZ() + this.random.nextGaussian() * 3, p.getY());
					Fx.sigil(level, at.add(0, 0.05, 0), 2.4F, COLOR, 20);
					TitanFx.fall(level, at, Stars.STARSTONE.defaultBlockState(), 1.3F, 24.0F, 20);
					TitanFx.later(this, 20, () -> {
						Fx.blast(level, at.add(0, 0.5, 0), 2.4F, COLOR);
						level.playSound(null, at.x, at.y, at.z, SoundEvents.GENERIC_EXPLODE.value(), this.getSoundSource(), 1.5F, 0.9F);
						for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(at, at).inflate(2.4, 2.5, 2.4), this::prey)) {
							this.hitTarget(e, 14.0F);
						}
					});
				}
			}));

		// the third stage's ultimate: it holds still, draws everything near toward its mouth, then bites
		this.attacks.add(BossAttack.of("devour").stage(2).range(0, DEVOUR_REACH).cooldown(380).duration(70).weight(9).animation("attack.nebula_breath")
			.onStart((b, t, i) -> {
				this.hint("devour");
				this.faceTowards(t.position());
				this.playSound(SoundEvents.WARDEN_SONIC_CHARGE, 3.0F, 0.4F);
			})
			.onTick((b, t, i) -> {
				ServerLevel level = server(b);
				if (level == null) {
					return;
				}
				this.devour(level, i);
			}));
	}

	/** The devour's tick: drawing in, then the bite. */
	private void devour(ServerLevel level, int i) {
		Vec3 mouth = this.front(2.4, 0.5);
		if (i < DEVOUR_DRAW_TICKS) {
			this.setDeltaMovement(this.getDeltaMovement().scale(0.5));
			AABB reach = new AABB(mouth, mouth).inflate(DEVOUR_REACH);
			for (Entity e : level.getEntities(this, reach, e -> e instanceof ItemEntity || e instanceof LivingEntity l && this.prey(l))) {
				Vec3 pull = mouth.subtract(e.position());
				double d = pull.length();
				if (d <= 1.5 || d > DEVOUR_REACH) {
					continue;
				}
				// pure movement: drawn in, never struck while it draws
				e.push(pull.x / d * DEVOUR_PULL, pull.y / d * DEVOUR_PULL * 0.45, pull.z / d * DEVOUR_PULL);
				e.syncVelocity = true;
				if (e instanceof Player && i % 6 == 0) {
					Fx.beam(level, e.position().add(0, 1, 0), mouth, 0.08F, COLOR, 4);
				}
			}
			level.sendParticles(ParticleTypes.REVERSE_PORTAL, mouth.x, mouth.y, mouth.z, 20, 1.5, 1.5, 1.5, 0.3);
			return;
		}
		if (i == DEVOUR_BITE) {
			for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(mouth, mouth).inflate(BITE_RADIUS), this::prey)) {
				this.hitTarget(e, 24.0F);
				e.addEffect(new MobEffectInstance(MobEffects.WITHER, 80, 1), this);
				Vec3 away = e.position().subtract(mouth).normalize();
				e.push(away.x * 1.5, 0.8, away.z * 1.5);
				e.syncVelocity = true;
			}
			Fx.blast(level, mouth, (float)BITE_RADIUS, COLOR);
			this.playSound(SoundEvents.RAVAGER_ROAR, 3.0F, 0.4F);
		}
	}

	@Override
	public void tick() {
		super.tick();
		if (this.level().isClientSide() && this.random.nextInt(2) == 0) {
			this.level().addParticle(ParticleTypes.REVERSE_PORTAL, this.getRandomX(1.4), this.getRandomY(), this.getRandomZ(1.4), 0, 0.02, 0);
		}
	}
}

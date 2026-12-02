package com.jaymoskingdoms.stars;

import com.jaymoskingdoms.Fx;
import com.jaymoskingdoms.HeritageKits;
import com.jaymoskingdoms.bosses.BossAttack;
import com.jaymoskingdoms.bosses.StagedBoss;
import com.jaymoskingdoms.titans.TitanFx;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The Sun Herald: a burning herald of the sun that wakes at its sanctum in the Aether's open sky, on a world played at Dread
 * or harder, when sixteen stardust are offered at the altar there by one who has slain the Astral Seraph and the Nebula
 * Leviathan ({@link SanctumAltarBlock}). Celestial Ascent's {@code SunHerald} by lonitys (GNU GPL v3; see
 * {@code licenses/celestialascent/NOTICE}): its model, animations, textures and moves, on our {@link StagedBoss}. It drops
 * dormant star cores, which wake under the open night sky ({@link DormantStarCoreItem}).
 * <ul>
 * <li>First stage: a <b>solar flare</b> held on its target (walls stop it), a <b>sunburst</b> close in and a <b>corona
 * ring</b> running out over the ground (jump it). All of them set you alight.</li>
 * <li>Second stage, <b>Eclipse</b>: darkness falls on everyone near and pillars of sunfire rise where they stand, marked
 * first.</li>
 * <li>Third stage, <b>Supernova</b>: its ultimate, it gathers itself and bursts; find cover or burn (the hint says so on the
 * action bar). Cover is a roof over your head, checked as the undead's shelter from the sun is
 * ({@link HeritageKits#shaded}), or a wall between you and it.</li>
 * </ul>
 */
public class SunHerald extends StagedBoss {
	public static final double HEALTH = 1600.0;
	public static final int COLOR = 0xFFC93C;
	/** The supernova: how far it reaches, how long it gathers (ticks) and what it does to the uncovered. */
	static final double NOVA_REACH = 40.0;
	static final int NOVA_GATHER = 60;
	static final float NOVA_DAMAGE = 34.0F;

	public SunHerald(EntityType<? extends Monster> type, Level level) {
		super(type, level);
		this.xpReward = 2600;
	}

	public static AttributeSupplier.Builder createAttributes() {
		return Monster.createMonsterAttributes().add(Attributes.MAX_HEALTH, HEALTH).add(Attributes.ATTACK_DAMAGE, 20.0)
			.add(Attributes.MOVEMENT_SPEED, 0.27).add(Attributes.ARMOR, 22.0).add(Attributes.ARMOR_TOUGHNESS, 12.0)
			.add(Attributes.KNOCKBACK_RESISTANCE, 1.0).add(Attributes.FOLLOW_RANGE, 64.0).add(Attributes.STEP_HEIGHT, 1.5);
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

	private static void burn(LivingEntity e, int seconds) {
		if (!e.fireImmune()) {
			e.igniteForSeconds(seconds);
		}
	}

	private boolean foe(LivingEntity e) {
		return e != this && !(e instanceof StagedBoss) && e.isAlive();
	}

	/** Whether the supernova finds {@code p}: no roof over them and no wall between them and its heart. */
	boolean exposed(Player p, Vec3 core) {
		if (HeritageKits.shaded(p)) {
			return false;
		}
		HitResult hit = this.level().clip(new ClipContext(core, p.getEyePosition(), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
		return hit.getType() == HitResult.Type.MISS;
	}

	@Override
	protected void registerAttacks() {
		this.attacks.add(BossAttack.of("solar_flare").range(3, 28).cooldown(70).duration(40).weight(13)
			.onTick((b, t, i) -> {
				ServerLevel level = server(b);
				if (level == null || i < 10 || i > 36) {
					return;
				}
				this.faceTowards(t.position());
				Vec3 eye = this.front(0.5, 0.8);
				Vec3 end = t.getEyePosition();
				HitResult hit = level.clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
				boolean blocked = hit.getType() == HitResult.Type.BLOCK;
				Vec3 stop = blocked ? hit.getLocation() : end;
				if (i % 4 == 0) {
					Fx.beam(level, eye, stop, 0.3F, COLOR, 5);
				}
				if (i % 4 == 0 && !blocked) {
					this.hitTarget(t, 5.0F);
					burn(t, 4);
				}
			}));

		this.attacks.add(BossAttack.of("sunburst").range(0, 7).cooldown(70).duration(32).weight(13)
			.onTick((b, t, i) -> {
				ServerLevel level = server(b);
				if (level == null || i != 18) {
					return;
				}
				this.hitArea(this.position(), 7, 20.0F, 1.6);
				for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, this.getBoundingBox().inflate(7), this::foe)) {
					burn(e, 6);
				}
				Fx.blast(level, this.position().add(0, 1, 0), 7.0F, COLOR);
				level.sendParticles(ParticleTypes.FLAME, this.getX(), this.getY() + 1, this.getZ(), 120, 3, 1, 3, 0.2);
				this.playSound(SoundEvents.GENERIC_EXPLODE.value(), 2.0F, 0.8F);
			}));

		this.attacks.add(BossAttack.of("corona_ring").range(0, 30).cooldown(120).duration(60).weight(10)
			.onTick((b, t, i) -> {
				ServerLevel level = server(b);
				if (level == null || i < 10) {
					return;
				}
				double r = (i - 10) * 0.6;
				Vec3 c = this.position().add(0, 0.3, 0);
				if (i % 3 == 0) {
					Fx.ring(level, c, (float)r, COLOR);
				}
				for (Player p : this.playersNear(32)) {
					double d = Math.hypot(p.getX() - c.x, p.getZ() - c.z);
					if (Math.abs(d - r) < 0.8 && p.getY() - c.y < 1.5) {
						this.hitTarget(p, 12.0F);
						burn(p, 5);
					}
				}
			}));

		this.attacks.add(BossAttack.of("eclipse").stage(1).range(0, 32).cooldown(200).duration(60).weight(9)
			.onTick((b, t, i) -> {
				ServerLevel level = server(b);
				if (level == null) {
					return;
				}
				if (i == 0) {
					for (Player p : this.playersNear(40)) {
						p.addEffect(new MobEffectInstance(MobEffects.DARKNESS, 200, 0), this);
					}
					this.playSound(SoundEvents.WARDEN_SONIC_CHARGE, 3.0F, 0.5F);
				}
				if (i % 15 == 5) {
					for (Player p : this.playersNear(32)) {
						Vec3 at = this.ground(p.getX(), p.getZ(), p.getY());
						Fx.sigil(level, at.add(0, 0.05, 0), 2.6F, COLOR, 15);
						TitanFx.later(this, 15, () -> {
							TitanFx.spike(level, at, Blocks.SHROOMLIGHT.defaultBlockState(), 1.2F, 5.0F, 0, 3, 14, true);
							for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(at, at).inflate(1.4, 5, 1.4), this::foe)) {
								this.hitTarget(e, 15.0F);
								burn(e, 5);
							}
						});
					}
				}
			}));

		// the third stage's ultimate: it gathers itself and bursts; find cover or burn
		this.attacks.add(BossAttack.of("supernova").stage(2).range(0, NOVA_REACH).cooldown(320).duration(80).weight(8)
			.onStart((b, t, i) -> this.hint("supernova"))
			.onTick((b, t, i) -> {
				ServerLevel level = server(b);
				if (level == null) {
					return;
				}
				Vec3 core = this.position().add(0, this.getBbHeight() / 2, 0);
				if (i < NOVA_GATHER) {
					if (i % 4 == 0) {
						Fx.orb(level, core, (float)Math.max(0.6, 6 - i * 0.09), COLOR, 5);
					}
					if (i % 20 == 0) {
						this.playSound(SoundEvents.BEACON_POWER_SELECT, 3.0F, 0.5F + i / 60.0F);
					}
					return;
				}
				if (i == NOVA_GATHER) {
					for (Player p : this.playersNear(NOVA_REACH)) {
						if (this.exposed(p, core)) {
							this.hitTarget(p, NOVA_DAMAGE);
							burn(p, 8);
						}
					}
					Fx.blast(level, core, 12.0F, COLOR);
					level.sendParticles(ParticleTypes.FLAME, core.x, core.y, core.z, 300, 8, 4, 8, 0.4);
					this.playSound(SoundEvents.GENERIC_EXPLODE.value(), 4.0F, 0.4F);
				}
			}));
	}

	/** As it changes stage it throws everyone back in a burst of flame. */
	@Override
	protected void onStageChange(int stage) {
		if (this.level() instanceof ServerLevel level) {
			this.hitArea(this.position(), 8, 10.0F, 2.5);
			level.sendParticles(ParticleTypes.FLAME, this.getX(), this.getY() + 2, this.getZ(), 160, 3, 2, 3, 0.3);
		}
	}

	@Override
	public void tick() {
		super.tick();
		if (this.level().isClientSide() && this.random.nextInt(2) == 0) {
			this.level().addParticle(ParticleTypes.FLAME, this.getRandomX(0.9), this.getRandomY(), this.getRandomZ(0.9), 0, 0.03, 0);
		}
	}
}

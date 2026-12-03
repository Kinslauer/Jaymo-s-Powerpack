package com.jaymospowers.aether.halcyon;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier.Builder;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * (Evenfall patch 4) Malgrin, the Many-Eyed: what has taken root in Halcyon's back (Duskreach's parasite, credited in
 * {@code docs/licenses/Duskreach.md}). It sits rooted at {@link HalcyonBody#PARASITE_ROOT} and rides her wherever she goes.
 * <ul>
 * <li><b>Dormant</b> until someone steps onto her back, then the <b>reveal</b>: it rises out of her hide and speaks.</li>
 * <li><b>The eyes</b>: its hide turns every blow. Strike the eight glowing eyes ({@link #EYES}); each one put out costs
 * it health.</li>
 * <li><b>The whale fights</b>: with its eyes gone it makes Halcyon roll or dive ({@code Halcyon#startManeuver}); crouch to keep
 * your grip. Afterwards its great eye ({@link #BIG_EYE}) opens for a while: that is the only place it can be hurt now.</li>
 * <li><b>The crown</b>: under a third of its health it rains crystal on the deck, and every attack comes faster.</li>
 * <li>All through, it slams a tentacle where you'll be, spits crystal shards, and calls up its young ({@link Gloamling}).
 * Every blow is shown first by a ring on the deck ({@link HalcyonNet.Telegraph}).</li>
 * </ul>
 * It talks throughout (Andy, Q-W4: "keep and rewrite"); the lines are {@code message.jaymospowers.malgrin.*}.
 */
public class Malgrin extends Monster {
	public static final int DORMANT = 0;
	public static final int REVEAL = 1;
	public static final int PHASE_EYES = 2;
	public static final int PHASE_WHALE = 3;
	public static final int PHASE_CROWN = 4;
	public static final int DYING = 5;
	public static final int ATK_NONE = 0;
	public static final int ATK_SLAM = 1;
	public static final int ATK_BOLT = 2;
	public static final int ATK_SPAWN = 3;
	public static final int ATK_RAIN = 4;
	public static final int ATK_COMMAND = 5;
	public static final float MAX_HP = 300.0F;
	public static final Vec3[] EYES = new Vec3[]{
		new Vec3(1.8, 5.73, 1.74),
		new Vec3(0.75, 6.62, 1.97),
		new Vec3(-0.75, 6.62, 1.97),
		new Vec3(-1.8, 5.73, 1.74),
		new Vec3(-1.8, 4.47, 1.71),
		new Vec3(-0.75, 3.58, 1.89),
		new Vec3(0.75, 3.58, 1.89),
		new Vec3(1.8, 4.47, 1.71)
	};
	public static final Vec3 BIG_EYE = new Vec3(0.0, 5.1, 2.25);
	private static final EntityDataAccessor<Integer> PHASE = SynchedEntityData.defineId(Malgrin.class, EntityDataSerializers.INT);
	private static final EntityDataAccessor<Integer> EYES_ALIVE = SynchedEntityData.defineId(Malgrin.class, EntityDataSerializers.INT);
	private static final EntityDataAccessor<Boolean> BIG_OPEN = SynchedEntityData.defineId(Malgrin.class, EntityDataSerializers.BOOLEAN);
	private static final EntityDataAccessor<Integer> ATTACK = SynchedEntityData.defineId(Malgrin.class, EntityDataSerializers.INT);
	private static final EntityDataAccessor<Integer> ATTACK_TICKS = SynchedEntityData.defineId(Malgrin.class, EntityDataSerializers.INT);
	private static final EntityDataAccessor<Float> TARGET_X = SynchedEntityData.defineId(Malgrin.class, EntityDataSerializers.FLOAT);
	private static final EntityDataAccessor<Float> TARGET_Z = SynchedEntityData.defineId(Malgrin.class, EntityDataSerializers.FLOAT);
	private static final EntityDataAccessor<Integer> STATE_TICKS = SynchedEntityData.defineId(Malgrin.class, EntityDataSerializers.INT);
	private static final EntityDataAccessor<Integer> WHALE = SynchedEntityData.defineId(Malgrin.class, EntityDataSerializers.INT);
	private static final EntityDataAccessor<Integer> HURT_FLASH = SynchedEntityData.defineId(Malgrin.class, EntityDataSerializers.INT);
	private final float[] eyeHp = new float[8];
	private int attackCooldown = 60;
	private int commandCooldown = 220;
	private int bigEyeTimer;
	private int spawnCooldown = 240;
	private int clangLineCooldown;
	private int eyeLineIndex;
	private boolean saidPhase2;
	private boolean saidPhase3;
	private float lookYaw;
	private final float[] rainSpots = new float[12];
	private boolean commandRoll;

	/** Who struck it last, for the Eye of Malgrin. */
	private @Nullable UUID lastStriker;

	public Malgrin(EntityType<? extends Malgrin> type, Level level) {
		super(type, level);
		this.noPhysics = true;
		this.setNoGravity(true);
		this.setPersistenceRequired();

		for (int i = 0; i < 8; i++) {
			this.eyeHp[i] = 20.0F;
		}
	}

	public static Builder createAttributes() {
		return Monster.createMonsterAttributes()
			.add(Attributes.MAX_HEALTH, 300.0)
			.add(Attributes.ARMOR, 4.0)
			.add(Attributes.KNOCKBACK_RESISTANCE, 1.0)
			.add(Attributes.FOLLOW_RANGE, 64.0);
	}

	@Override
	protected void defineSynchedData(net.minecraft.network.syncher.SynchedEntityData.Builder b) {
		super.defineSynchedData(b);
		b.define(PHASE, 0);
		b.define(EYES_ALIVE, 255);
		b.define(BIG_OPEN, false);
		b.define(ATTACK, 0);
		b.define(ATTACK_TICKS, 0);
		b.define(TARGET_X, 0.0F);
		b.define(TARGET_Z, 0.0F);
		b.define(STATE_TICKS, 0);
		b.define(WHALE, -1);
		b.define(HURT_FLASH, 0);
	}

	public int phase() {
		return (Integer)this.entityData.get(PHASE);
	}

	public void setPhase(int p) {
		this.entityData.set(PHASE, p);
		this.entityData.set(STATE_TICKS, 0);
	}

	public int stateTicks() {
		return (Integer)this.entityData.get(STATE_TICKS);
	}

	public int eyesAlive() {
		return (Integer)this.entityData.get(EYES_ALIVE);
	}

	public boolean eyeAlive(int i) {
		return (this.eyesAlive() & 1 << i) != 0;
	}

	public boolean bigEyeOpen() {
		return (Boolean)this.entityData.get(BIG_OPEN);
	}

	public int attack() {
		return (Integer)this.entityData.get(ATTACK);
	}

	public int attackTicks() {
		return (Integer)this.entityData.get(ATTACK_TICKS);
	}

	public float targetX() {
		return (Float)this.entityData.get(TARGET_X);
	}

	public float targetZ() {
		return (Float)this.entityData.get(TARGET_Z);
	}

	public int hurtFlash() {
		return (Integer)this.entityData.get(HURT_FLASH);
	}

	public void bindWhale(Halcyon whale) {
		this.entityData.set(WHALE, whale.getId());
	}

	@Nullable
	public Halcyon whale() {
		return this.level().getEntity((Integer)this.entityData.get(WHALE)) instanceof Halcyon w ? w : null;
	}

	public float lookYaw() {
		return this.lookYaw;
	}

	public Vec3 local(Vec3 p) {
		Halcyon w = this.whale();
		double yaw = Math.toRadians(this.getYRot());
		double fx = -Math.sin(yaw);
		double fz = Math.cos(yaw);
		double rz = -fx;
		Vec3 base = this.position();
		return new Vec3(base.x + fx * p.z + fz * p.x, base.y + p.y, base.z + fz * p.z + rz * p.x);
	}

	@Override
	public void tick() {
		Halcyon whale = this.whale();
		if (whale != null) {
			float top = HalcyonBody.deckHeight((float)HalcyonBody.PARASITE_ROOT.x, 0.0F);
			Vec3 root = HalcyonBody.toWorldNow(whale, HalcyonBody.PARASITE_ROOT.x, top, 0.0);
			this.setPos(root.x, root.y, root.z);
			this.setDeltaMovement(Vec3.ZERO);
		}

		super.tick();
		if (this.level() instanceof ServerLevel server) {
			this.entityData.set(STATE_TICKS, this.stateTicks() + 1);
			if (this.hurtFlash() > 0) {
				this.entityData.set(HURT_FLASH, this.hurtFlash() - 1);
			}

			if (whale == null) {
				if (this.tickCount > 40) {
					this.discard();
				}

				return;
			}

			this.serverTick(server, whale);
		} else {
			this.clientTick();
		}
	}

	private void clientTick() {
		if (this.phase() >= 2 && this.random.nextInt(3) == 0) {
			Vec3 p = this.local(new Vec3((this.random.nextDouble() - 0.5) * 5.0, 2.0 + this.random.nextDouble() * 8.0, (this.random.nextDouble() - 0.5) * 3.0));
			this.level().addParticle(Halcyon.ROT, p.x, p.y, p.z, 0.0, 0.03, 0.0);
		}
	}

	@Nullable
	private Player target(ServerLevel level, Halcyon whale) {
		Player best = null;
		double bestD = 3600.0;

		for (Player p : level.players()) {
			if (!p.isSpectator() && !p.isCreative()) {
				double d = p.distanceToSqr(this);
				if (d < bestD && HalcyonDeck.under(p) == whale) {
					bestD = d;
					best = p;
				}
			}
		}

		if (best == null) {
			for (Player px : level.players()) {
				double d = px.distanceToSqr(this);
				if (!px.isSpectator() && d < bestD) {
					bestD = d;
					best = px;
				}
			}
		}

		return best;
	}

	private void serverTick(ServerLevel level, Halcyon whale) {
		Player target = this.target(level, whale);
		if (target != null) {
			float want = (float)(Mth.atan2(target.getZ() - this.getZ(), target.getX() - this.getX()) * 180.0F / (float)Math.PI) - 90.0F;
			this.lookYaw = Mth.approachDegrees(this.getYRot(), want, 4.0F);
			this.setYRot(this.lookYaw);
			this.yBodyRot = this.lookYaw;
			this.yHeadRot = this.lookYaw;
		}

		int phase = this.phase();
		if (phase != 0 && phase != 1) {
			if (phase == 5) {
				this.tickDying(level, whale);
			} else {
				if (this.bigEyeTimer > 0 && --this.bigEyeTimer == 0) {
					this.entityData.set(BIG_OPEN, false);
				}

				if (this.clangLineCooldown > 0) {
					this.clangLineCooldown--;
				}

				float hp = this.getHealth();
				if (phase == 2 && this.eyesAlive() == 0) {
					this.setPhase(3);
					this.say("phase2");
					this.roar(level);
					this.commandCooldown = 80;
				} else if (phase == 3 && hp <= 105.0F) {
					this.setPhase(4);
					this.say("phase3");
					this.roar(level);
					this.commandCooldown = 140;
				}

				this.tickAttacks(level, whale, target);
			}
		}
	}

	private void roar(ServerLevel level) {
		level.playSound(null, this.blockPosition(), HalcyonSounds.MALGRIN_ROAR, SoundSource.HOSTILE, 8.0F, 0.9F);
		HalcyonDirector.shake(level, this.position(), 80.0, 0.8F, 30);
	}

	private void tickAttacks(ServerLevel level, Halcyon whale, @Nullable Player target) {
		int atk = this.attack();
		if (atk != 0) {
			int t = this.attackTicks() + 1;
			this.entityData.set(ATTACK_TICKS, t);
			this.runAttack(level, whale, target, atk, t);
		} else if (target != null) {
			int phase = this.phase();
			if ((phase == 3 || phase == 4) && --this.commandCooldown <= 0 && !whale.maneuvering()) {
				this.commandCooldown = phase == 4 ? 360 : 420;
				this.begin(5, target, whale);
			} else if (--this.spawnCooldown <= 0) {
				this.spawnCooldown = phase == 2 ? 320 : 260;
				this.begin(3, target, whale);
			} else if (--this.attackCooldown <= 0) {
				float r = this.random.nextFloat();
				if (phase == 4 && r < 0.35F) {
					this.begin(4, target, whale);
				} else if (r < 0.62F) {
					this.begin(1, target, whale);
				} else {
					this.begin(2, target, whale);
				}

				this.attackCooldown = phase == 4 ? 45 : (phase == 3 ? 60 : 75);
			}
		}
	}

	private void begin(int atk, Player target, Halcyon whale) {
		this.entityData.set(ATTACK, atk);
		this.entityData.set(ATTACK_TICKS, 0);
		Vec3 l = HalcyonBody.toLocal(whale.position(), whale.getYRot(), target.position().add(target.getDeltaMovement().scale(8.0)));
		float lx = Mth.clamp((float)l.x, HalcyonBody.DECK_MIN_X + 1.0F, HalcyonBody.DECK_MAX_X - 1.0F);
		float lz = Mth.clamp((float)l.z, -5.0F * HalcyonBody.SCALE, 5.0F * HalcyonBody.SCALE);
		this.entityData.set(TARGET_X, lx);
		this.entityData.set(TARGET_Z, lz);
		ServerLevel level = (ServerLevel)this.level();
		switch (atk) {
			case 1:
				float top = HalcyonBody.deckHeight(lx, lz);
				HalcyonNet.near(level, this.position(), 96.0, new HalcyonNet.Telegraph(whale.getId(), lx, top, lz, 2.6F, 32));
				level.playSound(null, this.blockPosition(), HalcyonSounds.MALGRIN_CHARGE, SoundSource.HOSTILE, 3.0F, 0.6F);
				break;
			case 2:
				level.playSound(null, this.blockPosition(), HalcyonSounds.MALGRIN_CHARGE, SoundSource.HOSTILE, 4.0F, 1.2F);
				break;
			case 3:
				this.say(this.random.nextBoolean() ? "spawn1" : "spawn2");
				break;
			case 4:
				this.say("rain");

				for (int i = 0; i < 6; i++) {
					float rx = Mth.clamp(lx + (this.random.nextFloat() - 0.5F) * 14.0F * HalcyonBody.SCALE, HalcyonBody.DECK_MIN_X + 1.0F, HalcyonBody.DECK_MAX_X - 1.0F);
					float rz = Mth.clamp(lz + (this.random.nextFloat() - 0.5F) * 8.0F * HalcyonBody.SCALE, -5.0F * HalcyonBody.SCALE, 5.0F * HalcyonBody.SCALE);
					if (i == 0) {
						rx = lx;
						rz = lz;
					}

					HalcyonNet.near(level, this.position(), 96.0, new HalcyonNet.Telegraph(whale.getId(), rx, HalcyonBody.deckHeight(rx, rz), rz, 1.8F, 28));
					this.rainSpots[i * 2] = rx;
					this.rainSpots[i * 2 + 1] = rz;
				}
				break;
			case 5:
				boolean roll = this.random.nextBoolean() || this.phase() == 3 && this.random.nextFloat() < 0.4F;
				this.commandRoll = roll;
				this.say(roll ? "roll" : "dive");

				for (Player p : level.players()) {
					if (p instanceof ServerPlayer sp && p.distanceToSqr(this) < 3600.0) {
						HalcyonDirector.hint(sp, "hold_on");
					}
				}
		}
	}

	private void runAttack(ServerLevel level, Halcyon whale, @Nullable Player target, int atk, int t) {
		switch (atk) {
			case 1:
				if (t == 32) {
					float lx = this.targetX();
					float lz = this.targetZ();
					Vec3 hit = HalcyonBody.toWorld(whale.position(), whale.getYRot(), lx, HalcyonBody.deckHeight(lx, lz), lz);
					level.playSound(null, BlockPos.containing(hit), HalcyonSounds.MALGRIN_SLAM, SoundSource.HOSTILE, 4.0F, 0.8F + this.random.nextFloat() * 0.2F);
					level.sendParticles(Halcyon.ROT, hit.x, hit.y + 0.5, hit.z, 40, 1.5, 0.3, 1.5, 0.15);
					level.sendParticles(MalgrinShard.SPARK, hit.x, hit.y + 0.5, hit.z, 16, 1.0, 0.2, 1.0, 0.3);
					HalcyonDirector.shake(level, hit, 40.0, 0.6F, 12);

					for (Player p : level.getEntitiesOfClass(Player.class, new AABB(hit, hit).inflate(2.8, 3.0, 2.8))) {
						p.hurtServer(level, this.damageSources().mobAttack(this), 7.0F);
						Vec3 kb = p.position().subtract(hit).normalize().scale(0.9).add(0.0, 0.5, 0.0);
						p.push(kb.x, kb.y, kb.z);
						p.needsSync = true;
					}
				}

				if (t >= 44) {
					this.endAttack();
				}
				break;
			case 2:
				if (t == 22 && target != null) {
					Vec3 from = this.local(BIG_EYE.add(0.0, 0.0, 0.6));

					for (int i = -1; i <= 1; i++) {
						MalgrinShard shard = new MalgrinShard(level, this, from);
						Vec3 aim = target.getEyePosition().subtract(from).normalize();
						Vec3 side = aim.cross(new Vec3(0.0, 1.0, 0.0)).normalize().scale(i * 0.12);
						shard.shoot(aim.x + side.x, aim.y + 0.05, aim.z + side.z, 1.1F, 2.0F);
						level.addFreshEntity(shard);
					}

					level.playSound(null, this.blockPosition(), HalcyonSounds.SHARD, SoundSource.HOSTILE, 3.0F, 0.6F);
				}

				if (t == 30 && this.phase() != 2) {
					this.openBigEye(50, false);
				}

				if (t >= 34) {
					this.endAttack();
				}
				break;
			case 3:
				if (t == 20) {
					int n = this.phase() == 2 ? 2 : 3;

					for (int i = 0; i < n; i++) {
						Gloamling g = (Gloamling)HalcyonRegistry.GLOAMLING.create(level, EntitySpawnReason.MOB_SUMMONED);
						if (g != null) {
							double lx = HalcyonBody.PARASITE_ROOT.x + (this.random.nextDouble() - 0.5) * 6.0;
							double lz = (this.random.nextDouble() - 0.5) * 6.0;
							Vec3 p = HalcyonBody.toWorld(whale.position(), whale.getYRot(), lx, HalcyonBody.deckHeight((float)lx, (float)lz) + 0.2, lz);
							g.setPos(p.x, p.y, p.z);
							level.addFreshEntity(g);
							level.sendParticles(Halcyon.ROT, p.x, p.y + 0.5, p.z, 20, 0.4, 0.4, 0.4, 0.05);
						}
					}

					level.playSound(null, this.blockPosition(), HalcyonSounds.GLOAMLING_AMBIENT, SoundSource.HOSTILE, 3.0F, 0.7F);
				}

				if (t >= 30) {
					this.endAttack();
				}
				break;
			case 4:
				if (t == 28) {
					for (int ix = 0; ix < 6; ix++) {
						float rx = this.rainSpots[ix * 2];
						float rz = this.rainSpots[ix * 2 + 1];
						Vec3 hit = HalcyonBody.toWorld(whale.position(), whale.getYRot(), rx, HalcyonBody.deckHeight(rx, rz), rz);
						level.sendParticles(MalgrinShard.GLITTER, hit.x, hit.y + 0.5, hit.z, 20, 0.8, 0.8, 0.8, 0.1);
						level.sendParticles(MalgrinShard.SPARK, hit.x, hit.y + 0.3, hit.z, 8, 0.6, 0.1, 0.6, 0.2);

						for (Player p : level.getEntitiesOfClass(Player.class, new AABB(hit, hit).inflate(1.9, 3.0, 1.9))) {
							p.hurtServer(level, this.damageSources().mobAttack(this), 5.0F);
						}
					}

					level.playSound(null, this.blockPosition(), HalcyonSounds.SHARD, SoundSource.HOSTILE, 4.0F, 0.5F);
					HalcyonDirector.shake(level, this.position(), 60.0, 0.35F, 10);
				}

				if (t >= 36) {
					this.endAttack();
				}
				break;
			case 5:
				if (t == 30) {
					whale.startManeuver(this.commandRoll ? 1 : 2);
				}

				if (t > 40 && !whale.maneuvering()) {
					this.openBigEye(220, true);
					this.endAttack();
				}
				break;
			default:
				this.endAttack();
		}
	}

	private void endAttack() {
		this.entityData.set(ATTACK, 0);
		this.entityData.set(ATTACK_TICKS, 0);
	}

	private void openBigEye(int ticks, boolean announce) {
		this.entityData.set(BIG_OPEN, true);
		this.bigEyeTimer = ticks;
		if (announce && this.level() instanceof ServerLevel server) {
			this.say("bigeye");

			for (Player p : server.players()) {
				if (p instanceof ServerPlayer sp && p.distanceToSqr(this) < 3600.0) {
					HalcyonDirector.hint(sp, "big_eye");
				}
			}
		}
	}

	public void say(String line) {
		if (this.level() instanceof ServerLevel server) {
			HalcyonDirector.say(server, this, line);
		}
	}

	private Vec3 hitPoint(DamageSource source) {
		Entity direct = source.getDirectEntity();
		Entity attacker = source.getEntity();
		if (direct != null && direct != attacker) {
			return direct.position();
		} else if (!(attacker instanceof Player p)) {
			return this.position().add(0.0, 6.0, 0.0);
		} else {
			Vec3 eye = p.getEyePosition();
			Vec3 look = p.getViewVector(1.0F);
			AABB box = this.getBoundingBox();
			Optional<Vec3> clip = box.clip(eye, eye.add(look.scale(12.0)));
			if (!clip.isPresent()) {
				return eye.add(look.scale(3.0));
			} else {
				Vec3 best = clip.get();
				double bestD = Double.MAX_VALUE;

				for (int k = 0; k < 24; k++) {
					Vec3 pt = clip.get().add(look.scale(k * 0.25));

					for (int i = 0; i < 9; i++) {
						Vec3 eyePos = i < 8 ? this.local(EYES[i]) : this.local(BIG_EYE);
						double d = eyePos.distanceToSqr(pt);
						if (d < bestD) {
							bestD = d;
							best = pt;
						}
					}
				}

				return best;
			}
		}
	}

	@Override
	public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
		if (source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
			return super.hurtServer(level, source, amount);
		} else {
			int phase = this.phase();
			if (source.getEntity() instanceof ServerPlayer striker && phase >= 2 && phase != 5) {
				this.lastStriker = striker.getUUID();
			}
			if (phase >= 2 && phase != 5) {
				if (!(source.getEntity() instanceof Gloamling) && source.getEntity() != this) {
					Vec3 hit = this.hitPoint(source);
					int eye = -1;
					double best = 2.8899999999999997;

					for (int i = 0; i < 8; i++) {
						if (this.eyeAlive(i)) {
							double d = this.local(EYES[i]).distanceToSqr(hit);
							if (d < best) {
								best = d;
								eye = i;
							}
						}
					}

					if (eye >= 0) {
						this.eyeHp[eye] = this.eyeHp[eye] - amount;
						this.flashHurt(level, this.local(EYES[eye]));
						if (this.eyeHp[eye] <= 0.0F) {
							this.popEye(level, eye);
						}

						return true;
					} else {
						boolean nearBig = this.local(BIG_EYE).distanceToSqr(hit) < 5.76;
						if (nearBig && this.bigEyeOpen() && phase != 2) {
							float dealt = amount * 3.0F;
							float hp = this.getHealth() - dealt;
							this.flashHurt(level, this.local(BIG_EYE));
							level.playSound(null, this.blockPosition(), HalcyonSounds.MALGRIN_HURT, SoundSource.HOSTILE, 5.0F, 0.8F + this.random.nextFloat() * 0.3F);
							if (hp <= 1.0F) {
								this.setHealth(1.0F);
								this.beginDying(level);
							} else {
								this.setHealth(hp);
							}

							if (this.random.nextInt(4) == 0) {
								this.say("hurt" + (1 + this.random.nextInt(3)));
							}

							return true;
						} else {
							level.playSound(null, BlockPos.containing(hit), HalcyonSounds.MALGRIN_CLANG, SoundSource.HOSTILE, 2.0F, 0.9F + this.random.nextFloat() * 0.3F);
							level.sendParticles(MalgrinShard.SPARK, hit.x, hit.y, hit.z, 6, 0.1, 0.1, 0.1, 0.15);
							if (this.clangLineCooldown == 0 && source.getEntity() instanceof ServerPlayer sp) {
								this.clangLineCooldown = 200;
								this.say("clang");
								HalcyonDirector.hint(sp, phase == 2 ? "eyes" : "wait_eye");
							}

							return false;
						}
					}
				} else {
					return false;
				}
			} else {
				return false;
			}
		}
	}

	private void flashHurt(ServerLevel level, Vec3 at) {
		this.entityData.set(HURT_FLASH, 6);
		level.sendParticles(MalgrinShard.SPARK, at.x, at.y, at.z, 10, 0.2, 0.2, 0.2, 0.25);
		level.sendParticles(Halcyon.ROT, at.x, at.y, at.z, 8, 0.3, 0.3, 0.3, 0.1);
		level.playSound(null, BlockPos.containing(at), HalcyonSounds.MALGRIN_HURT, SoundSource.HOSTILE, 3.0F, 1.2F + this.random.nextFloat() * 0.2F);
	}

	private void popEye(ServerLevel level, int eye) {
		this.entityData.set(EYES_ALIVE, this.eyesAlive() & ~(1 << eye));
		this.setHealth(Math.max(180.0F, this.getHealth() - 20.0F));
		Vec3 at = this.local(EYES[eye]);
		level.playSound(null, BlockPos.containing(at), HalcyonSounds.MALGRIN_EYE_POP, SoundSource.HOSTILE, 5.0F, 1.0F);
		level.sendParticles(Halcyon.ROT, at.x, at.y, at.z, 40, 0.4, 0.4, 0.4, 0.2);
		level.sendParticles(MalgrinShard.GLITTER, at.x, at.y, at.z, 20, 0.3, 0.3, 0.3, 0.2);
		HalcyonDirector.shake(level, at, 60.0, 0.4F, 8);
		String[] lines = new String[]{"eye1", "eye2", "eye3", "eye4"};
		if (this.eyesAlive() != 0) {
			this.say(lines[this.eyeLineIndex++ % lines.length]);
		}
	}

	private void beginDying(ServerLevel level) {
		this.setPhase(5);
		this.entityData.set(BIG_OPEN, false);
		this.endAttack();
		this.say("death1");
		level.playSound(null, this.blockPosition(), HalcyonSounds.MALGRIN_DEATH, SoundSource.HOSTILE, 10.0F, 1.0F);

		for (Gloamling g : level.getEntitiesOfClass(Gloamling.class, this.getBoundingBox().inflate(40.0))) {
			g.kill(level);
		}

		HalcyonDirector.onMalgrinDying(level, this);
	}

	private void tickDying(ServerLevel level, Halcyon whale) {
		int t = this.stateTicks();
		if (t % 4 == 0) {
			Vec3 p = this.local(new Vec3((this.random.nextDouble() - 0.5) * 5.0, 2.0 + this.random.nextDouble() * 8.0, (this.random.nextDouble() - 0.5) * 4.0));
			level.sendParticles(Halcyon.ROT, p.x, p.y, p.z, 12, 0.5, 0.5, 0.5, 0.12);
		}

		if (t == 60) {
			this.say("death2");
		}

		if (t % 20 == 0) {
			HalcyonDirector.shake(level, this.position(), 80.0, 0.5F * (1.0F - t / 140.0F), 14);
		}

		if (t >= 140) {
			Vec3 c = this.local(new Vec3(0.0, 6.0, 0.0));
			level.sendParticles(Halcyon.ROT, c.x, c.y, c.z, 200, 2.5, 3.5, 2.5, 0.35);
			level.sendParticles(Halcyon.SUN_MOTE, c.x, c.y, c.z, 80, 3.0, 3.0, 3.0, 0.1);
			level.playSound(null, this.blockPosition(), HalcyonSounds.MALGRIN_EYE_POP, SoundSource.HOSTILE, 10.0F, 0.5F);
			HalcyonDirector.onMalgrinDead(level, this, whale, this.lastStriker == null ? null : level.getServer().getPlayerList().getPlayer(this.lastStriker));
			this.discard();
		}
	}

	public void beginFight() {
		this.setPhase(2);
		this.attackCooldown = 50;
		this.spawnCooldown = 200;
	}

	@Override
	public boolean isPushable() {
		return false;
	}

	@Override
	protected void doPush(Entity entity) {
	}

	@Override
	public boolean removeWhenFarAway(double distSqr) {
		return false;
	}

	@Override
	public boolean shouldRenderAtSqrDistance(double distance) {
		return distance < 409600.0;
	}

	@Override
	public boolean causeFallDamage(double fallDistance, float multiplier, DamageSource source) {
		return false;
	}

	@Override
	protected void addAdditionalSaveData(ValueOutput output) {
		super.addAdditionalSaveData(output);
		output.putInt("Eyes", this.eyesAlive());
	}

	@Override
	protected void readAdditionalSaveData(ValueInput input) {
		super.readAdditionalSaveData(input);
		this.entityData.set(EYES_ALIVE, input.getIntOr("Eyes", 255));
	}

	public static List<Malgrin> near(ServerLevel level, Vec3 pos) {
		return level.getEntitiesOfClass(Malgrin.class, new AABB(pos, pos).inflate(300.0));
	}
}

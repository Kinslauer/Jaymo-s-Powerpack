package com.jaymospowers.power.wind;

import com.jaymospowers.core.PickKit;
import com.jaymospowers.core.fx.AirFx;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Air Artillery and Wall Shot, from GlitchyTurtle's Avatar Addon (GPL-3.0, see {@code licenses/avatar-addon}). Andy's
 * pick (2026-12-09): Sneak + G outside the storm modes (Stormbound and Thunderhead keep Bolt Rush there).
 * <ul>
 * <li><b>Tap</b>: Air Artillery, a ball of packed air that homes on whatever was nearest the aim when it left
 * ({@link #HOME_RANGE}, {@link #HOME_CONE}) and bursts {@link #BURST_RADIUS} blocks round where it lands. With nothing to
 * home on it flies straight.</li>
 * <li><b>Hold</b> ({@link #HOLD} ticks or more, then let go): Wall Shot, a fast dart that glances off walls up to
 * {@link #BOUNCES} times and hits harder for each wall it has met ({@link #WALL_DAMAGE} + {@link #PER_BOUNCE} a bounce).</li>
 * </ul>
 */
public final class WindArtillery {
	/** Held this long (ticks), G makes a Wall Shot; held {@link #MAX_HOLD} it goes by itself. */
	public static final int HOLD = 8, MAX_HOLD = 40;
	/** Air Artillery: speed (blocks a tick), life (ticks), how far and in how wide a cone it looks for a mark, how hard it turns. */
	public static final double ART_SPEED = 1.6, HOME_RANGE = 32.0, HOME_CONE = 15.0, TURN = 0.15;
	public static final int ART_LIFE = 30;
	/** Its burst: radius, damage (more with mastery, up to {@link #BURST_MASTERY} more), knockback. */
	public static final double BURST_RADIUS = 3.0, BURST_PUSH = 0.9;
	public static final float BURST_DAMAGE = 5.0F, BURST_MASTERY = 3.0F;
	/** Wall Shot: speed, life, bounces, damage and what each bounce adds. */
	public static final double WALL_SPEED = 2.0;
	public static final int WALL_LIFE = 50, BOUNCES = 4;
	public static final float WALL_DAMAGE = 4.0F, PER_BOUNCE = 3.0F;
	/** Cooldowns (ticks). */
	public static final int ART_COOLDOWN = 60, WALL_COOLDOWN = 100;

	private static final String TABLE = "wind_artillery";
	private static final int ART = 0, WALL = 1;

	/** When each player began holding Sneak + G (game time), while held. */
	private static final Map<UUID, Long> HELD = new HashMap<>();
	private static final Map<UUID, List<Ball>> BALLS = new HashMap<>();

	private WindArtillery() {
	}

	/**
	 * G pressed or let go: true if it was Artillery's (and so the key does nothing else). Pressed with Sneak outside the
	 * storm modes, it begins; let go, the tap or the hold goes.
	 */
	static boolean key(ServerPlayer player, boolean down) {
		UUID id = player.getUUID();
		if (!down) {
			Long pressed = HELD.remove(id);
			if (pressed == null) {
				return false;
			}
			fire(player, player.level().getGameTime() - pressed >= HOLD);
			return true;
		}
		if (!player.isShiftKeyDown() || WindModes.storm(player) || player.isSpectator()) {
			return false;
		}
		HELD.put(id, player.level().getGameTime());
		return true;
	}

	/** Every tick for each Wind user: the hold, and the shots in flight. */
	static void tick(ServerPlayer player) {
		ServerLevel level = player.level();
		UUID id = player.getUUID();
		Long pressed = HELD.get(id);
		if (pressed != null) {
			long held = level.getGameTime() - pressed;
			if (held >= MAX_HOLD) {
				HELD.remove(id);
				fire(player, true);
			} else if (held >= HOLD && held % 3 == 0) {
				// gathering the dart in the palm
				Vec3 hand = player.getEyePosition().add(player.getLookAngle().scale(0.8)).add(0.0, -0.35, 0.0);
				AirFx.ring(level, hand, player.getLookAngle(), 0.35F + 0.25F * (held - HOLD) / (float)(MAX_HOLD - HOLD));
			}
		}
		List<Ball> balls = BALLS.get(id);
		if (balls == null) {
			return;
		}
		for (Iterator<Ball> it = balls.iterator(); it.hasNext();) {
			if (!it.next().tick(player, level)) {
				it.remove();
			}
		}
		if (balls.isEmpty()) {
			BALLS.remove(id);
		}
	}

	static void clear(ServerPlayer player) {
		HELD.remove(player.getUUID());
		BALLS.remove(player.getUUID());
	}

	private static void fire(ServerPlayer player, boolean wall) {
		ServerLevel level = player.level();
		int slot = wall ? WALL : ART;
		if (!PickKit.ready(TABLE, player, slot)) {
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.wind_artillery.cooling").withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
			return;
		}
		PickKit.spend(TABLE, player, slot, wall ? WALL_COOLDOWN : ART_COOLDOWN);
		Vec3 look = player.getLookAngle();
		Vec3 from = player.getEyePosition().add(look.scale(0.6)).add(0.0, -0.3, 0.0);
		Ball ball = new Ball(wall, from, look);
		if (!wall) {
			ball.mark = mark(player, level, look);
		}
		BALLS.computeIfAbsent(player.getUUID(), k -> new ArrayList<>()).add(ball);
		AirFx.ring(level, from, look, wall ? 0.5F : 0.8F);
		WindMoves.restart(player, WindMoves.PUSH);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), wall ? SoundEvents.BREEZE_SHOOT : SoundEvents.WIND_CHARGE_THROW,
			SoundSource.PLAYERS, 1.0F, wall ? 1.4F : 0.7F);
	}

	/** The creature nearest the aim within {@link #HOME_CONE} degrees and {@link #HOME_RANGE} blocks, or null. */
	private static @Nullable LivingEntity mark(ServerPlayer player, ServerLevel level, Vec3 look) {
		Vec3 eye = player.getEyePosition();
		double cos = Math.cos(Math.toRadians(HOME_CONE));
		LivingEntity best = null;
		double bestDot = cos;
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(HOME_RANGE), e -> PickKit.foe(player, e))) {
			Vec3 to = e.getBoundingBox().getCenter().subtract(eye);
			double d = to.length();
			if (d > HOME_RANGE || d < 1.0E-3) {
				continue;
			}
			double dot = to.scale(1.0 / d).dot(look);
			if (dot > bestDot && player.hasLineOfSight(e)) {
				bestDot = dot;
				best = e;
			}
		}
		return best;
	}

	/** Thrown along {@code way} by {@code strength}, less the knockback it shrugs off. */
	private static void push(LivingEntity e, Vec3 way, double strength) {
		double resist = 1.0 - e.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.KNOCKBACK_RESISTANCE);
		if (resist <= 0.0 || way.lengthSqr() < 1.0E-6) {
			return;
		}
		Vec3 v = way.normalize().scale(strength * resist);
		e.setDeltaMovement(e.getDeltaMovement().scale(0.4).add(v.x, Math.max(0.2 * resist, v.y), v.z));
		e.syncVelocity = true;
	}

	private static final class Ball {
		final boolean wall;
		Vec3 pos, dir;
		int age, bounces;
		@Nullable LivingEntity mark;
		final Set<Integer> hit = new HashSet<>();

		Ball(boolean wall, Vec3 pos, Vec3 dir) {
			this.wall = wall;
			this.pos = pos;
			this.dir = dir.normalize();
		}

		/** One tick; false once it's gone. */
		boolean tick(ServerPlayer owner, ServerLevel level) {
			this.age++;
			if (this.age > (this.wall ? WALL_LIFE : ART_LIFE)) {
				if (!this.wall) {
					this.burst(owner, level, this.pos);
				}
				return false;
			}
			if (!this.wall && this.mark != null && this.mark.isAlive()) {
				Vec3 want = this.mark.getBoundingBox().getCenter().subtract(this.pos).normalize();
				this.dir = this.dir.lerp(want, TURN).normalize();
			}
			double speed = this.wall ? WALL_SPEED : ART_SPEED;
			Vec3 next = this.pos.add(this.dir.scale(speed));
			BlockHitResult block = level.clip(new ClipContext(this.pos, next, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, owner));
			boolean wallHit = block.getType() != HitResult.Type.MISS;
			Vec3 end = wallHit ? block.getLocation() : next;
			LivingEntity struck = this.struck(owner, level, this.pos, end);
			if (struck != null) {
				Vec3 at = struck.getBoundingBox().getCenter();
				AirFx.rush(level, this.pos, at);
				if (this.wall) {
					float damage = WALL_DAMAGE + PER_BOUNCE * this.bounces;
					struck.hurtServer(level, owner.damageSources().windCharge(owner, owner), damage);
					push(struck, this.dir, 0.4 + 0.15 * this.bounces);
					AirFx.blast(level, at, 0.8F + 0.2F * this.bounces);
					level.playSound(null, at.x, at.y, at.z, SoundEvents.BREEZE_WIND_CHARGE_BURST, SoundSource.PLAYERS, 0.8F, 1.3F);
				} else {
					this.burst(owner, level, at);
				}
				return false;
			}
			AirFx.rush(level, this.pos, end);
			if (wallHit) {
				if (!this.wall) {
					this.burst(owner, level, end);
					return false;
				}
				if (this.bounces >= BOUNCES) {
					AirFx.blast(level, end, 0.6F);
					return false;
				}
				this.bounces++;
				// glances off: the part of the flight into the face turns back out of it
				Vec3 n = Vec3.atLowerCornerOf(block.getDirection().getUnitVec3i());
				this.dir = this.dir.subtract(n.scale(2.0 * this.dir.dot(n))).normalize();
				this.pos = end.add(n.scale(0.05));
				AirFx.ring(level, this.pos, n, 0.5F + 0.1F * this.bounces);
				level.playSound(null, end.x, end.y, end.z, SoundEvents.BREEZE_DEFLECT, SoundSource.PLAYERS, 0.7F, 1.0F + 0.15F * this.bounces);
				return true;
			}
			this.pos = end;
			return true;
		}

		/** The first foe along {@code from} to {@code to}, not struck before. */
		private @Nullable LivingEntity struck(ServerPlayer owner, ServerLevel level, Vec3 from, Vec3 to) {
			AABB sweep = new AABB(from, to).inflate(0.6);
			LivingEntity best = null;
			double bestD = Double.MAX_VALUE;
			for (Entity e : level.getEntities(owner, sweep, e -> PickKit.foe(owner, e) && !this.hit.contains(e.getId()))) {
				if (e.getBoundingBox().inflate(0.4).clip(from, to).isPresent() || e.getBoundingBox().inflate(0.4).contains(from)) {
					double d = e.distanceToSqr(from);
					if (d < bestD) {
						bestD = d;
						best = (LivingEntity)e;
					}
				}
			}
			if (best != null) {
				this.hit.add(best.getId());
			}
			return best;
		}

		/** Air Artillery bursts: everyone within {@link #BURST_RADIUS} is struck and thrown off. */
		private void burst(ServerPlayer owner, ServerLevel level, Vec3 at) {
			float damage = BURST_DAMAGE + BURST_MASTERY * (float)WindMoves.masteryShare(owner);
			for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(at, at).inflate(BURST_RADIUS), e -> PickKit.foe(owner, e))) {
				Vec3 c = e.getBoundingBox().getCenter();
				double d = c.distanceTo(at);
				if (d > BURST_RADIUS) {
					continue;
				}
				float share = (float)Mth.clamp(1.0 - d / BURST_RADIUS * 0.5, 0.5, 1.0);
				e.hurtServer(level, owner.damageSources().windCharge(owner, owner), damage * share);
				Vec3 away = c.subtract(at);
				if (away.lengthSqr() > 1.0E-4) {
					push(e, away.normalize().add(0.0, 0.4, 0.0), BURST_PUSH * share);
				}
			}
			AirFx.blast(level, at, (float)BURST_RADIUS * 0.6F);
			AirFx.shockwave(level, at, (float)BURST_RADIUS);
			level.playSound(null, at.x, at.y, at.z, SoundEvents.WIND_CHARGE_BURST, SoundSource.PLAYERS, 1.2F, 0.8F);
		}
	}
}

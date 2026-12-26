package com.jaymospowers.mortal.gravitas;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.combat.AttackTells;
import com.jaymospowers.core.Carry;
import com.jaymospowers.core.Shakes;
import com.jaymospowers.core.brawl.Spectacle;
import com.jaymospowers.core.fx.AirFx;
import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.core.wounds.Downed;
import com.jaymospowers.fight.VioletBlow;
import com.jaymospowers.power.zfighter.ZFighterImpact;
import com.jaymospowers.power.zfighter.ZFighterSenses;
import com.jaymospowers.power.zfighter.solmere.SolmereArms;
import io.netty.buffer.ByteBuf;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.Map;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The charged punch of the Solmeri blood (Andy's picks, 2026-12-26: "especially the charged punch animation"): Sonic Punch's key held
 * down. A tap is still the quick Sonic Punch; held, the arm is drawn back, and what it is let go as goes by how you stand then:
 * <ul>
 * <li><b>Coil</b>, standing: straight through whoever is ahead, who flies off flat and through walls.</li>
 * <li><b>Overhand</b>, in the air: over the top, and they are driven down into the ground.</li>
 * <li><b>Rising</b>, crouched: up from beside the knee, and they go up for a blow in the air.</li>
 * </ul>
 * Half drawn ({@link #TAP} ticks on) it is as hard as Sonic Punch; full ({@link #FULL}) twice that, violet (no held guard stops it; a
 * parry or a dodge does), and it lets Sonic Punch's shockwave go behind it. A full one that lands holds for a beat with the fist in
 * them, on black and white (each player's Flashes setting), and then they go. While the arm is back you walk at half speed, and a
 * hard blow ({@link #BREAKS}) knocks it loose.
 * <p>
 * It is as practised as Sonic Punch and practises it. The motions are ours ({@code tools/gen_charged_punch.py}), drawn by
 * {@code client.fight.ChargedPunchPose} from {@link #WIND}.
 */
public final class ChargedPunch {
	/** The three ways it is thrown. */
	public static final int COIL = 0, OVERHAND = 1, RISING = 2;
	/** Ticks: let go before this it's a tap; fully drawn; from letting go to the fist's landing; and to it going on through; and home. */
	public static final int TAP = 5, FULL = 30, HIT = 2, THROUGH = 7, HOME = 20;
	/** Harm (times {@link GravitasActs#BASE}): half drawn, and full. */
	static final float HALF_HARM = GravitasActs.PUNCH, FULL_HARM = 4.0F;
	/** What the shockwave behind a full one does to whoever else is in it, of its harm. */
	static final float WAVE = 0.5F;
	/** How far off the fist itself lands, half and full; the shockwave's length. */
	static final double REACH = 3.6, FULL_REACH = 4.6, WAVE_REACH = 9.0;
	/** The throw (blocks a tick at full strength): along, up, and down, and half drawn's share of it. */
	static final double ALONG = 2.3, UP = 1.3, DOWN = 2.0, HALF_THROW = 0.5;
	/** One blow at least this hard knocks the arm loose (half hearts, after armour). */
	static final float BREAKS = 6.0F;
	static final double PACE = -0.5;
	private static final Identifier SLOW = JaymosPowers.id("charged_punch_slow");
	private static final int VIOLET = 0xB57BFF;

	/**
	 * One punch as everyone sees it: when the arm went back, which way ({@code before}: the way it was held until {@code turned}),
	 * when it was let go (-1: not yet) and how far it was drawn then (0 half, 1 full).
	 */
	public record Wind(long start, int take, int before, long turned, long let, int stage) {
		static final StreamCodec<ByteBuf, Wind> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_LONG, Wind::start, ByteBufCodecs.VAR_INT, Wind::take,
			ByteBufCodecs.VAR_INT, Wind::before, ByteBufCodecs.VAR_LONG, Wind::turned, ByteBufCodecs.VAR_LONG, Wind::let, ByteBufCodecs.VAR_INT, Wind::stage, Wind::new);
	}

	/** The punch {@code entity} has drawn back or just thrown (not saved; everyone sees it). */
	public static final AttachmentType<Wind> WIND = AttachmentRegistry.create(JaymosPowers.id("charged_punch"),
		builder -> builder.syncWith(Wind.CODEC, AttachmentSyncPredicate.all()));

	/** One punch as the server runs it. */
	private static final class Live {
		final float strength;
		long let = -1;
		int stage, take;
		Vec3 way = Vec3.ZERO;
		/** Whom the fist is in, held for the beat after a full one lands, and where they go then. */
		final Map<LivingEntity, Vec3> held = new IdentityHashMap<>();
		boolean struck;

		Live(float strength) {
			this.strength = strength;
		}
	}

	private static final Map<LivingEntity, Live> LIVE = new IdentityHashMap<>();

	private ChargedPunch() {
	}

	static void init() {
		ServerTickEvents.END_SERVER_TICK.register(server -> tick());
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> LIVE.clear());
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, base, taken, blocked) -> {
			if (!LIVE.isEmpty() && !blocked && taken >= BREAKS && winding(entity)) {
				loose(entity);
			}
		});
	}

	// ---- drawing it back and letting it go ---------------------------------------------------------------------------

	/** Whether {@code user} has the arm drawn back now. */
	public static boolean winding(LivingEntity user) {
		Live live = LIVE.get(user);
		return live != null && live.let < 0;
	}

	/** How long {@code user}'s arm has been drawn back (ticks), or -1. */
	static long drawn(LivingEntity user) {
		Wind wind = winding(user) ? user.getAttached(WIND) : null;
		return wind == null ? -1L : user.level().getGameTime() - wind.start();
	}

	/** {@code user} draws the arm back; false if they can't now, or the last one isn't over. */
	static boolean start(ServerLevel level, LivingEntity user, float strength) {
		if (LIVE.containsKey(user) || GravitasActs.holding(user) || !able(user)) {
			return false;
		}
		LIVE.put(user, new Live(strength));
		long now = level.getGameTime();
		int take = take(user);
		user.setAttached(WIND, new Wind(now, take, take, now, -1L, 0));
		return true;
	}

	/** {@code user} lets go: true if a charged punch goes, false if it was only a tap (nothing thrown). */
	static boolean release(ServerLevel level, LivingEntity user) {
		Live live = LIVE.get(user);
		Wind wind = user.getAttached(WIND);
		if (live == null || live.let >= 0 || wind == null) {
			return false;
		}
		long now = level.getGameTime(), drawn = now - wind.start();
		if (drawn < TAP) {
			stop(user);
			return false;
		}
		live.let = now;
		live.stage = drawn >= FULL ? 1 : 0;
		live.take = take(user);
		slow(user, false);
		user.setAttached(WIND, new Wind(wind.start(), live.take, live.take == wind.take() ? wind.before() : wind.take(), live.take == wind.take() ? wind.turned() : now, now, live.stage));
		GravitasActs.spent(user, GravitasMove.SONIC_PUNCH);
		live.way = way(user, live.take);
		if (live.take == COIL && user.onGround()) {
			// (the step into it)
			user.push(live.way.x * 0.35, 0.0, live.way.z * 0.35);
			user.syncVelocity = true;
			user.needsSync = true;
		}
		sound(level, user.getEyePosition(), SoundEvents.PLAYER_ATTACK_SWEEP, 1.0F, live.stage == 0 ? 0.8F : 0.55F);
		return true;
	}

	/** The arm comes down with nothing thrown. */
	static void stop(LivingEntity user) {
		if (LIVE.remove(user) != null) {
			slow(user, false);
			user.removeAttached(WIND);
		}
	}

	/** A hard blow knocks it loose: gone, and the wait with it. */
	private static void loose(LivingEntity user) {
		stop(user);
		GravitasActs.spent(user, GravitasMove.SONIC_PUNCH);
		if (user.level() instanceof ServerLevel level) {
			sound(level, user.getEyePosition(), SoundEvents.PLAYER_ATTACK_WEAK, 1.0F, 0.6F);
		}
	}

	private static boolean able(LivingEntity user) {
		return user.isAlive() && !user.isRemoved() && !user.isSpectator() && !user.isSleeping() && !Downed.isDowned(user) && !VioletBlow.reeling(user)
			&& !SolmereArms.failing(user) && !Carry.isCarrying(user) && !Carry.isCarried(user);
	}

	/** Which way {@code user} would throw it as they stand now. */
	static int take(LivingEntity user) {
		boolean up = GravitasActs.flying(user) || !user.onGround() && !user.isInWater() && !user.isPassenger();
		return up ? OVERHAND : user.isCrouching() || user.isShiftKeyDown() ? RISING : COIL;
	}

	/** Where the fist goes: along the look; over the top never flatter than a little down; from low, level. */
	private static Vec3 way(LivingEntity user, int take) {
		Vec3 look = user.getLookAngle().normalize();
		return switch (take) {
			case RISING -> GravitasActs.forward(user);
			case OVERHAND -> new Vec3(look.x, Math.min(look.y, -0.15), look.z).normalize();
			default -> look;
		};
	}

	private static void slow(LivingEntity user, boolean on) {
		AttributeInstance speed = user.getAttribute(Attributes.MOVEMENT_SPEED);
		if (speed == null || speed.hasModifier(SLOW) == on) {
			return;
		}
		if (on) {
			speed.addTransientModifier(new AttributeModifier(SLOW, PACE, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
		} else {
			speed.removeModifier(SLOW);
		}
	}

	// ---- every tick --------------------------------------------------------------------------------------------------

	private static void tick() {
		if (LIVE.isEmpty()) {
			return;
		}
		for (Map.Entry<LivingEntity, Live> entry : new ArrayList<>(LIVE.entrySet())) {
			LivingEntity user = entry.getKey();
			Live live = entry.getValue();
			if (!(user.level() instanceof ServerLevel level) || user.isRemoved() || !user.isAlive()) {
				go(live, user);
				stop(user);
			} else if (live.let < 0) {
				wind(level, user);
			} else {
				thrown(level, user, live, level.getGameTime() - live.let);
			}
		}
	}

	private static void wind(ServerLevel level, LivingEntity user) {
		Wind wind = user.getAttached(WIND);
		if (wind == null || !able(user) || user instanceof Player player && !GravitasKit.has(player)) {
			stop(user);
			return;
		}
		long now = level.getGameTime(), drawn = now - wind.start();
		if (drawn == TAP) {
			slow(user, true);
			sound(level, user.getEyePosition(), SoundEvents.BREEZE_INHALE, 0.5F, 0.7F);
		}
		int take = take(user);
		if (take != wind.take()) {
			user.setAttached(WIND, new Wind(wind.start(), take, wind.take(), now, -1L, 0));
		}
		if (drawn == FULL) {
			AttackTells.yellow(level, fist(user, take), 8);
			AirFx.ring(level, fist(user, take), user.getLookAngle(), 0.8F);
			Shakes.around(level, user.position(), 5.0, 0.15F);
		} else if (drawn > FULL && drawn % 6 == 0) {
			Vec3 at = fist(user, take);
			level.sendParticles(MagicFx.mote(VIOLET, 0.8F), at.x, at.y, at.z, 2, 0.12, 0.12, 0.12, 0.01);
		}
	}

	/** About where the drawn-back fist is, for its glow. */
	private static Vec3 fist(LivingEntity user, int take) {
		Vec3 ahead = GravitasActs.forward(user);
		Vec3 right = new Vec3(-ahead.z, 0.0, ahead.x);
		double tall = user.getBbHeight();
		return user.position().add(right.scale(0.45)).add(ahead.scale(-0.4)).add(0.0, tall * (take == OVERHAND ? 1.0 : take == RISING ? 0.35 : 0.68), 0.0);
	}

	private static void thrown(ServerLevel level, LivingEntity user, Live live, long since) {
		if (since >= HIT && !live.struck) {
			live.struck = true;
			land(level, user, live);
		}
		if (since < THROUGH) {
			for (LivingEntity target : live.held.keySet()) {
				still(target);
			}
			if (!live.held.isEmpty()) {
				still(user);
			}
		} else {
			go(live, user);
		}
		if (since >= HOME) {
			stop(user);
		}
	}

	private static void still(LivingEntity body) {
		body.setDeltaMovement(Vec3.ZERO);
		body.syncVelocity = true;
		body.needsSync = true;
		body.resetFallDistance();
	}

	// ---- landing ------------------------------------------------------------------------------------------------------

	/** The fist lands: on the nearest ahead, and a full one's shockwave on everyone behind them. */
	private static void land(ServerLevel level, LivingEntity user, Live live) {
		boolean full = live.stage > 0;
		float harm = GravitasActs.BASE * (full ? FULL_HARM : HALF_HARM) * live.strength;
		double grown = GravitasActs.reach(live.strength);
		Vec3 eye = user.getEyePosition(), way = live.way;
		// (from low it comes up through whoever is close, whatever their height)
		Vec3 from = live.take == RISING ? user.position().add(0.0, user.getBbHeight() * 0.6, 0.0) : eye;
		LivingEntity first = nearest(level, user, from, way, full ? FULL_REACH : REACH);
		boolean landed = false;
		if (first != null) {
			VioletBlow.Met met = VioletBlow.strike(level, user, first, harm, full);
			if (met == VioletBlow.Met.PARRIED) {
				// (turned aside: nothing goes on behind it)
				return;
			}
			landed = met == VioletBlow.Met.LANDED;
			if (landed) {
				Vec3 throwing = throwing(live, way, grown);
				if (full && first.isAlive()) {
					live.held.put(first, throwing);
					still(first);
					ZFighterSenses.impactFrame(level, first.getBoundingBox().getCenter());
				} else {
					send(user, first, throwing, harm);
				}
			}
		} else {
			for (LivingEntity near : level.getEntitiesOfClass(LivingEntity.class, user.getBoundingBox().inflate(FULL_REACH), e -> e != user)) {
				VioletBlow.slipped(user, near);
			}
		}
		Vec3 at = first == null ? from.add(way.scale(1.6)) : first.getBoundingBox().getCenter();
		if (full) {
			for (LivingEntity other : GravitasActs.cone(level, user, from, way, WAVE_REACH * grown, 1.0)) {
				if (other == first) {
					continue;
				}
				Vec3 out = throwing(live, way, grown).scale(0.7);
				if (VioletBlow.strike(level, user, other, harm * WAVE, false) == VioletBlow.Met.LANDED) {
					landed = true;
					send(user, other, out, harm * WAVE);
				}
			}
			GravitasActs.breakCone(level, user, from, way, WAVE_REACH * 0.5 * grown, live.strength);
			AirFx.blast(level, at, (float)(1.2 + 1.4 * grown));
			AirFx.ring(level, at.add(way.scale(1.5)), way, (float)(1.5 + 2.5 * grown));
			if (live.take != COIL) {
				Spectacle.impact(level, live.take == OVERHAND ? at : user.position(), 0.4F + 0.5F * live.strength);
			}
		} else {
			AirFx.ring(level, at, way, (float)(0.8 + grown));
		}
		sound(level, at, SoundEvents.PLAYER_ATTACK_KNOCKBACK, 1.4F, full ? 0.5F : 0.7F);
		sound(level, at, SoundEvents.GENERIC_EXPLODE.value(), full ? 0.6F + 0.6F * (float)grown : 0.4F, full ? 1.0F : 1.5F);
		Shakes.around(level, at, full ? 24.0 : 10.0, full ? 0.6F + 1.0F * (float)grown : 0.4F);
		GravitasActs.practised(user, GravitasMove.SONIC_PUNCH, landed);
	}

	/** Whoever the fist meets first within {@code reach} along {@code way}: near its line, wider close in. */
	private static @Nullable LivingEntity nearest(ServerLevel level, LivingEntity user, Vec3 from, Vec3 way, double reach) {
		LivingEntity best = null;
		double bestD = Double.MAX_VALUE;
		AABB box = user.getBoundingBox().expandTowards(way.scale(reach)).inflate(1.0);
		for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, box, e -> !GravitasActs.spares(user, e))) {
			AABB body = target.getBoundingBox();
			Vec3 near = new Vec3(Mth.clamp(from.x, body.minX, body.maxX), Mth.clamp(from.y, body.minY, body.maxY), Mth.clamp(from.z, body.minZ, body.maxZ));
			double d = near.distanceTo(from);
			boolean along = body.inflate(0.6).clip(from, from.add(way.scale(reach))).isPresent() || body.inflate(0.6).contains(from);
			if (d <= reach && d < bestD && along && user.hasLineOfSight(target)) {
				best = target;
				bestD = d;
			}
		}
		return best;
	}

	/** Where someone hit goes, at full strength the whole of it. */
	private static Vec3 throwing(Live live, Vec3 way, double grown) {
		double share = grown * (live.stage > 0 ? 1.0 : HALF_THROW);
		Vec3 flat = new Vec3(way.x, 0.0, way.z);
		return switch (live.take) {
			case OVERHAND -> new Vec3(flat.x * 0.35, -DOWN, flat.z * 0.35).scale(share);
			case RISING -> new Vec3(flat.x * 0.15, UP, flat.z * 0.15).scale(share);
			default -> way.scale(ALONG).scale(share).add(0.0, 0.3, 0.0);
		};
	}

	/** The beat is over: whoever the fist was in goes. */
	private static void go(Live live, LivingEntity user) {
		if (live.held.isEmpty()) {
			return;
		}
		float harm = GravitasActs.BASE * FULL_HARM * live.strength;
		live.held.forEach((target, motion) -> {
			if (target.isAlive() && !target.isRemoved()) {
				send(user, target, motion, harm);
			}
		});
		live.held.clear();
	}

	/** {@code target} is thrown at {@code motion}, limp if they can be, and slams into what they meet; into the ground at once if they stand on it. */
	private static void send(LivingEntity user, LivingEntity target, Vec3 motion, float harm) {
		motion = motion.scale(1.0 - Math.min(1.0, target.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE)));
		if (motion.lengthSqr() < 1.0E-4) {
			return;
		}
		if (motion.y < -0.5 && target.onGround() && target.level() instanceof ServerLevel level) {
			// (already down there: the ground takes it, and they come up off it)
			Spectacle.impact(level, target.position(), (float)Math.min(1.0, -motion.y / DOWN));
			motion = new Vec3(motion.x, 0.45, motion.z);
		}
		boolean limp = target.isAlive() && motion.length() > 0.8 && VioletBlow.limp(target, motion);
		if (!limp) {
			target.setDeltaMovement(motion);
			target.syncVelocity = true;
			target.needsSync = true;
		}
		if (limp) {
			ZFighterImpact.flungLimp(target, user, harm * GravitasActs.SLAM);
		} else if (target.isAlive() && motion.length() > 0.8) {
			ZFighterImpact.flung(target, user, harm * GravitasActs.SLAM);
		}
	}

	private static void sound(ServerLevel level, Vec3 at, SoundEvent sound, float volume, float pitch) {
		level.playSound(null, at.x, at.y, at.z, sound, SoundSource.PLAYERS, volume, pitch);
	}
}

package com.jaymospowers.combat;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.LockOn;
import io.netty.buffer.ByteBuf;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Andy (2026-11-05): "is it possible to add an indicator for pvp? as of right now it is hard to parry or defend at all".
 * A player's swing gave no warning: monsters glint as they wind up ({@link AttackTells}), but a player's Better Combat
 * swing landed on its upswing with nothing but the animation to read. Now a blow coming at you is told to you alone:
 * <ul>
 * <li>A player's swing ({@code compat/mixin/IncomingSwingMixin}, as Better Combat's swing starts): everyone it's aimed at
 * (the one the swinger is locked onto, or anyone in the weapon's reach inside {@link #CONE} degrees of their look) sees
 * the white star at the swinger's weapon hand and hears the warning bell. Nobody else does, so PvE swings don't glint
 * at the whole server.</li>
 * <li>Every blow coming at you, a player's or a mob's ({@link AttackTells#windUp}, Kingdoms' fighters and gunners
 * through its {@code PowersCompat}), shows a cue round your crosshair ({@code IncomingBlowsClient}): an arc on the side
 * the blow comes from, closing on the crosshair as the blow comes in, white (parry it) or red (too heavy: block or dodge),
 * and gold in its last stretch: a guard raised while it's gold is a perfect parry.</li>
 * </ul>
 * Andy (2026-12-13): "we also need feedback on a succesful block on the indicators". When the blow meets your guard you
 * are told how it went ({@link Met}): blocked, past the guard (a stance on another line, or knocked aside), parried or
 * parried perfectly, and the cue shows it. A player's swing carries the line it's aimed at, so it forms its chevron too.
 * No chat text, no FOV change.
 */
public final class IncomingBlows {
	/** A player's swing is aimed at someone this far round the swinger's look (degrees each side). */
	public static final double CONE = 50.0;
	/** Reach slack (blocks) past the weapon's range, for a foe stepping in. */
	public static final double REACH_SLACK = 1.5;
	/** The cue's length is clamped to this (ticks). */
	public static final int MIN_TICKS = 3, MAX_TICKS = 30;
	/** {@link Incoming#line} when the blow's line isn't told (a mob's shows beside its star instead). */
	public static final int NO_LINE = 9;
	/** How a blow met your guard ({@link Met#result}): stopped, got past it, parried, parried perfectly. */
	public static final int BLOCKED = 0, PAST = 1, PARRIED = 2, PERFECT = 3;
	/** A blow the guard stopped no more of than this share got past it. */
	static final float PAST_SHARE = 0.15F;

	/**
	 * Server → the one a blow is coming at: from {@code attacker} (entity id), landing in {@code ticks}, too {@code heavy}
	 * to parry, or {@code yellow}: can't be blocked ({@link Guard#UNBLOCKABLE_TAG}); {@code tell}: the client draws the star and rings the bell itself (a player's swing, whose tell nobody else
	 * gets), otherwise the server already did (a mob's); {@code line}: the line it's aimed at ({@link GuardStances}), or
	 * {@link #NO_LINE}; {@code path}: the path its swing takes ({@link SwingPaths#pack}), which the cue draws on the swinger
	 * (Andy's picks c1-c7, 2026-12-22).
	 */
	public record Incoming(int attacker, int ticks, boolean heavy, boolean tell, boolean yellow, int line, int path) implements CustomPacketPayload {
		public static final Type<Incoming> TYPE = new Type<>(JaymosPowers.id("incoming_blow"));
		public static final StreamCodec<ByteBuf, Incoming> CODEC = StreamCodec.composite(
			ByteBufCodecs.VAR_INT, Incoming::attacker,
			ByteBufCodecs.VAR_INT, Incoming::ticks,
			ByteBufCodecs.BOOL, Incoming::heavy,
			ByteBufCodecs.BOOL, Incoming::tell,
			ByteBufCodecs.BOOL, Incoming::yellow,
			ByteBufCodecs.VAR_INT, Incoming::line,
			ByteBufCodecs.INT, Incoming::path,
			Incoming::new);

		@Override
		public Type<Incoming> type() {
			return TYPE;
		}
	}

	/** Server → the one whose guard {@code attacker}'s blow (entity id) just met: how it went ({@link #BLOCKED} and on). */
	public record Met(int attacker, int result) implements CustomPacketPayload {
		public static final Type<Met> TYPE = new Type<>(JaymosPowers.id("incoming_blow_met"));
		public static final StreamCodec<ByteBuf, Met> CODEC = StreamCodec.composite(
			ByteBufCodecs.VAR_INT, Met::attacker,
			ByteBufCodecs.VAR_INT, Met::result,
			Met::new);

		@Override
		public Type<Met> type() {
			return TYPE;
		}
	}

	private IncomingBlows() {
	}

	public static void init() {
		PayloadTypeRegistry.clientboundPlay().register(Incoming.TYPE, Incoming.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(Met.TYPE, Met.CODEC);
	}

	/** {@code attacker}'s blow met {@code player}'s guard, with {@code result} ({@link #BLOCKED} and on): their cue shows it. */
	public static void met(@Nullable Entity player, @Nullable Entity attacker, int result) {
		if (player instanceof ServerPlayer target && attacker != null && attacker != target && ServerPlayNetworking.canSend(target, Met.TYPE)) {
			ServerPlayNetworking.send(target, new Met(attacker.getId(), result));
		}
	}

	/**
	 * {@code source}'s blow of {@code damage} on {@code victim}'s raised guard or shield, of which it stopped {@code blocked}
	 * ({@code GuardStanceBlockMixin}): blocked, or past the guard when it stopped next to nothing.
	 */
	public static void blocked(LivingEntity victim, DamageSource source, float damage, float blocked) {
		if (damage > 0.0F && blocked > 0.0F) {
			boolean past = blocked <= damage * PAST_SHARE;
			met(victim, source.getEntity(), past ? PAST : BLOCKED);
			if (!past) {
				// (the Within) a blocked blow is a step toward learning it
				Learning.guarded(victim, source.getEntity());
			}
		}
	}

	/**
	 * A player's swing begins (Better Combat's attack animation): {@code upswing} ticks to the blow, {@code range} the
	 * weapon's reach (0 or less: the player's own). Told to every player it's aimed at.
	 */
	public static void swing(ServerPlayer attacker, int upswing, double range) {
		swing(attacker, upswing, range, null, false);
	}

	/**
	 * {@link #swing(ServerPlayer, int, double)} for a swing whose {@code animation} is known ({@code mirrored}: an off hand's
	 * blade): its path is noted ({@link SwingPaths#note}), so the cue draws it and the blow comes on its line and from its
	 * side (Andy's picks c6 and p3, 2026-12-22).
	 */
	public static void swing(ServerPlayer attacker, int upswing, double range, @Nullable String animation, boolean mirrored) {
		if (animation != null && !animation.isEmpty()) {
			SwingPaths.note(attacker, SwingPaths.of(animation, mirrored));
		}
		// (a blow thrown ends a long or hanging guard held lowered: Andy's pick, "you settle into your normal stance")
		GuardForms.release(attacker);
		if (!(attacker.level() instanceof ServerLevel level) || attacker.isSpectator() || !attacker.isAlive()) {
			return;
		}
		double reach = (range > 0.0 ? range : attacker.entityInteractionRange()) + REACH_SLACK;
		Vec3 eye = attacker.getEyePosition();
		Vec3 look = attacker.getLookAngle();
		LivingEntity locked = LockOn.target(attacker);
		double cos = Math.cos(Math.toRadians(CONE));
		for (ServerPlayer target : level.players()) {
			if (target == attacker || target.isSpectator() || !target.isAlive()) {
				continue;
			}
			if (target.getBoundingBox().distanceToSqr(eye) > reach * reach) {
				continue;
			}
			if (target != locked) {
				Vec3 to = target.getBoundingBox().getCenter().subtract(eye);
				if (to.lengthSqr() > 1.0E-4 && to.normalize().dot(look) < cos) {
					continue;
				}
			}
			// (the line it comes on: its swing's, else the part they aim at)
			send(target, attacker, upswing, false, false, true, GuardStances.playerLine(attacker, target));
		}
	}

	/**
	 * A blow from {@code attacker} at {@code target}, landing in {@code ticks}, its tell already shown by the caller. Public
	 * for Kingdoms (its {@code PowersCompat}): its fighters' swings and gunners' aims.
	 */
	public static void aimed(LivingEntity attacker, LivingEntity target, int ticks, boolean heavy) {
		aimed(attacker, target, ticks, heavy, false);
	}

	/** {@link #aimed(LivingEntity, LivingEntity, int, boolean)} for a blow that may be a yellow one: it can't be blocked. */
	public static void aimed(LivingEntity attacker, LivingEntity target, int ticks, boolean heavy, boolean yellow) {
		aimed(attacker, target, ticks, heavy, yellow, NO_LINE);
	}

	/**
	 * {@link #aimed(LivingEntity, LivingEntity, int, boolean, boolean)} for a blow coming on {@code line} ({@link GuardStances};
	 * {@link #NO_LINE}: not known): the cue round the lock's mark shows it from the start (an arc over the mark for a high
	 * blow, under it for a low one, a line through it for a middle one) and the edge glow its arrow. Andy (2026-12-17, a
	 * wither skeleton): "i am getting no indicator": a monster's blow and a fighter's were told with no line, so the mark
	 * only ever showed the middle one.
	 */
	public static void aimed(LivingEntity attacker, LivingEntity target, int ticks, boolean heavy, boolean yellow, int line) {
		if (target instanceof ServerPlayer player && player != attacker) {
			send(player, attacker, ticks, heavy, yellow, false, line);
			// ((0.21.20) for a parry to turn you toward, Crowds)
			Crowds.incoming(attacker, player, ticks);
		}
	}

	/**
	 * A veteran's feint: the blow {@code attacker} has coming at {@code target} turned to {@code line}, landing in {@code ticks}.
	 * The cue is told again with its new line (nothing else hears it twice: it's the same blow).
	 */
	public static void turned(LivingEntity attacker, LivingEntity target, int ticks, boolean heavy, int line) {
		if (!(target instanceof ServerPlayer player) || player == attacker) {
			return;
		}
		if (ServerPlayNetworking.canSend(player, Incoming.TYPE)) {
			ServerPlayNetworking.send(player, new Incoming(attacker.getId(), Mth.clamp(ticks, MIN_TICKS, MAX_TICKS), heavy, false, false, line,
				SwingPaths.pack(SwingPaths.current(attacker, line))));
		}
		MasterStrike.turned(player, attacker, line);
	}

	private static void send(ServerPlayer target, LivingEntity attacker, int ticks, boolean heavy, boolean yellow, boolean tell, int line) {
		if (ServerPlayNetworking.canSend(target, Incoming.TYPE)) {
			ServerPlayNetworking.send(target, new Incoming(attacker.getId(), Mth.clamp(ticks, MIN_TICKS, MAX_TICKS), heavy, tell, yellow, line,
				SwingPaths.pack(SwingPaths.current(attacker, line))));
		}
		// in Time Flow the blow is marked over its attacker from now, and met as it comes (docs/Crowd-Fights-Plan.md, steps 2 and 3)
		com.jaymospowers.power.chrono.ChronoFlow.coming(target, attacker, Mth.clamp(ticks, MIN_TICKS, MAX_TICKS), heavy);
		// (Andy's Kingdom Come pick t1) a coach marks how you meet it; in a real fight a companion may call it out
		Coaching.incoming(target, attacker, heavy, yellow);
		// (Andy's Kingdom Come pick m1) a guard raised early on its line may set up a master strike
		MasterStrike.coming(target, attacker, Mth.clamp(ticks, MIN_TICKS, MAX_TICKS), line, heavy, yellow);
		// (Andy's Kingdom Come pick m7) in lessons and the Within, a spark when the perfect-parry window opens
		ParryCue.coming(target, attacker, Mth.clamp(ticks, MIN_TICKS, MAX_TICKS));
	}
}

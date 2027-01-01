package com.jaymoskitchen.pw.combat;

import com.jaymoskitchen.pw.JaymosPowers;
import com.jaymoskitchen.pw.core.HitStop;
import com.jaymoskitchen.pw.core.fx.MagicFx;
import com.jaymoskitchen.pw.power.darktide.DarktideStatus;
import com.jaymoskitchen.pw.stamina.Feathers;
import io.netty.buffer.ByteBuf;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.phys.Vec3;

/**
 * A shove for everyone (Andy picked it from Hackers 'n Slashers, All Rights Reserved: the idea is its, the code, names and
 * effects are ours). The Shove key (default backslash, rebindable) strikes the one in front of you with whatever you
 * hold, and so does a quick tap of attack with the guard key (F) held ({@link Bash}: held, that tap becomes a charged
 * bash). A weapon in the main hand is a pommel strike, an empty main hand a two-handed push, anything else a shoulder
 * shove. You lunge half a step, what's in front of you within {@link #REACH} is struck and pushed back, and its guard is
 * broken for a moment (a raised shield or weapon guard is knocked aside, as the shield bash does).
 * <p>
 * Andy (2026-12-02): "a quick tap should just be a light interrupting shove and it becomes a push with fists ... if either
 * of them interrupt an attack the enemy is stunned". So the shove is light (a short push and a moment's check,
 * {@link #CHECK}), and only one that catches a foe's attack (its wind-up or its swing, {@link Bash#interrupt}) stuns it
 * ({@link Bash#INTERRUPT_STUN}). It costs {@link #FEATHERS} feathers and has its own {@link #COOLDOWN}, apart from the
 * shield bang and bash ({@link ShieldBang}), which a raised shield keeps. NPCs shove too ({@link Bash}'s fighters).
 */
public final class Shove {
	// ===== the knobs ================================================================================================
	/** Feathers a shove costs, and ticks before the next. */
	public static final int FEATHERS = 2, COOLDOWN = 20;
	/** How far in front (blocks) and how wide round the front (degrees each side) a shove reaches. */
	public static final double REACH = 2.4, ANGLE = 55.0;
	/** The pushed-back strength (blocks a tick) of a pommel strike, a shoulder shove and a two-handed push, and its lift. */
	public static final double POMMEL_SHOVE = 0.45, SHOULDER_SHOVE = 0.55, PUSH_SHOVE = 0.5, LIFT = 0.1;
	/** Damage of a pommel strike; a shoulder shove or a push does none. */
	public static final float POMMEL_DAMAGE = 1.5F;
	/** How long one shoved and not attacking is checked (ticks), and how long a guard it knocked aside stays down (seconds). */
	public static final int CHECK = 5;
	public static final float GUARD_BREAK = 1.5F;
	/** How far you lunge in (blocks a tick), the client's step. */
	public static final double LUNGE = 0.3;
	/** The hit-stop's length (ticks), and the ring's colour and size. */
	public static final int HOLD = 2;
	public static final int RING_COLOR = 0xD9D2C0;
	public static final float RING_SIZE = 0.9F;
	// ================================================================================================================

	/** Client → server: the Shove key was pressed. */
	public record Press() implements CustomPacketPayload {
		public static final Press INSTANCE = new Press();
		public static final Type<Press> TYPE = new Type<>(JaymosPowers.id("shove"));
		public static final StreamCodec<ByteBuf, Press> CODEC = StreamCodec.unit(INSTANCE);

		@Override
		public Type<Press> type() {
			return TYPE;
		}
	}

	private static final Map<UUID, Long> LAST = new HashMap<>();

	private Shove() {
	}

	public static void init() {
		PayloadTypeRegistry.serverboundPlay().register(Press.TYPE, Press.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Press.TYPE, (payload, context) -> {
			// (Vanilla+) the shove is a combat mode move: out of it, only vanilla's controls
			if (Fights.ours(context.player())) {
				shove(context.player());
			}
		});
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> LAST.remove(handler.player.getUUID()));
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> LAST.clear());
	}

	/** Whether {@code player} can shove just now (both sides): anything in hand, or nothing; a raised guard doesn't stop it. */
	public static boolean ready(Player player) {
		return !player.isSpectator() && (!player.isUsingItem() || Guard.raised(player));
	}

	/** Whether the shove is a pommel strike (a weapon in the main hand) rather than a shoulder shove or a push. */
	public static boolean pommel(LivingEntity user) {
		return Armed.kind(user.getMainHandItem()) != null;
	}

	/** Whether the shove is a two-handed push: nothing in the main hand. */
	public static boolean push(LivingEntity user) {
		return user.getMainHandItem().isEmpty();
	}

	/** The Shove key, or a tap of attack with the guard key held ({@link Bash}): the shove, if it's ready and paid for. */
	static void shove(ServerPlayer player) {
		ServerLevel level = player.level();
		long now = level.getGameTime();
		Long last = LAST.get(player.getUUID());
		// a couple of ticks' grace for network jitter
		if (!ready(player) || last != null && now - last < COOLDOWN - 2 || !Feathers.spend(player, FEATHERS)) {
			return;
		}
		LAST.put(player.getUUID(), now);
		strike(player);
	}

	/**
	 * {@code user} shoves (a player whose feathers are paid, or an NPC, {@link Bash}): everyone in front within reach is
	 * pushed back, a raised guard knocked aside, and one caught attacking stunned. True if it met anyone.
	 */
	public static boolean strike(LivingEntity user) {
		if (!(user.level() instanceof ServerLevel level)) {
			return false;
		}
		// (Hellish Quart picks, Andy 2026-12-12: "The shove up close checks their sword hand instead") armed, and an armed
		// foe inside arm's length: the off hand pushes their sword hand aside (Beat#handCheck)
		LivingEntity hand = Beat.handFor(user);
		if (hand != null) {
			Beat.handCheck(level, user, hand);
			return true;
		}
		boolean pommel = pommel(user), push = !pommel && push(user);
		Bash.pose(user, push ? Bash.SHOVE_HANDS : Bash.SHOVE);
		user.swing(pommel || push ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND, SwingAnimation.DEFAULT, true);
		boolean hit = false;
		for (LivingEntity target : Bash.inFront(user, REACH, ANGLE)) {
			hit = true;
			// (asked before the blow: the blow itself may spoil a wind-up)
			int caught = Bash.attack(target);
			Bash.breakGuard(level, target, GUARD_BREAK);
			if (pommel) {
				Bash.staggersOnly(target);
				target.hurtServer(level, Bash.source(user), POMMEL_DAMAGE);
			}
			if (!target.isAlive()) {
				continue;
			}
			Vec3 flat = new Vec3(target.getX() - user.getX(), 0.0, target.getZ() - user.getZ());
			Vec3 away = flat.lengthSqr() < 1.0E-4 ? Vec3.directionFromRotation(0.0F, user.getYRot()) : flat.normalize();
			double force = pommel ? POMMEL_SHOVE : push ? PUSH_SHOVE : SHOULDER_SHOVE;
			boolean interrupted = Bash.interrupt(user, target, caught, false);
			if (!interrupted) {
				// not attacking: only checked a moment
				DarktideStatus.stun(target, CHECK);
			}
			target.push(away.x * force, LIFT, away.z * force);
			Bash.offBalance(target, away, force, LIFT, interrupted ? Bash.INTERRUPT_STUN : 0);
			WallBang.knocked(target, user);
			target.needsSync = true;
			if (user instanceof Player player) {
				HitStop.hit(player, target, HOLD);
			}
			MagicFx.ring(level, target.getBoundingBox().getCenter(), RING_SIZE, RING_COLOR);
		}
		level.playSound(null, user.getX(), user.getEyeY(), user.getZ(), hit ? SoundEvents.PLAYER_ATTACK_KNOCKBACK : SoundEvents.PLAYER_ATTACK_SWEEP,
			user.getSoundSource(), 1.0F, pommel ? 0.9F : 0.7F);
		return hit;
	}
}

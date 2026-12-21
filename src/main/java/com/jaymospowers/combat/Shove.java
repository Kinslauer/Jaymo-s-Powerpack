package com.jaymospowers.combat;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.HitStop;
import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.power.darktide.DarktideStatus;
import com.jaymospowers.stamina.Feathers;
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
 * Players use Cleave's damage-free timed push on the Shove key. An armed opponent further out still gets a
 * blade beat. Guard + attack keeps the character's stance ability. NPCs retain their original pommel strike,
 * hand check and interrupt through {@link #strike}.
 */
public final class Shove {
	// ===== the knobs ================================================================================================
	/** Feathers a shove costs, and ticks before the next. */
	public static final int FEATHERS = 2, COOLDOWN = 20, CLEAVE_COOLDOWN = 40, CONTACT = 9, DURATION = 15;
	/** How far in front (blocks) and how wide round the front (degrees each side) a shove reaches. */
	public static final double REACH = 2.5, ANGLE = 55.0;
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

	private static final Map<ServerPlayer, Long> PENDING = new HashMap<>();

	private Shove() {
	}

	public static void init() {
		PayloadTypeRegistry.serverboundPlay().register(Press.TYPE, Press.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Press.TYPE, (payload, context) -> {
			// further out than a shove reaches, an armed press at an armed foe beats their blade aside (Beat); else the shove
			if (!Beat.tap(context.player())) {
				shove(context.player());
			}
		});
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			LAST.remove(handler.player.getUUID());
			PENDING.remove(handler.player);
		});
		net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (PENDING.isEmpty()) {
				return;
			}
			PENDING.entrySet().removeIf(entry -> {
				ServerPlayer player = entry.getKey();
				Bash.Move move = player.getAttached(Bash.MOVE);
				if (!player.isAlive() || player.isRemoved() || player.isSpectator() || Fighting.clashStunned(player)
					|| move == null || move.kind() != Bash.SHOVE && move.kind() != Bash.SHOVE_HANDS) {
					return true;
				}
				if (player.level().getGameTime() < entry.getValue()) {
					return false;
				}
				contact(player);
				return true;
			});
		});
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> PENDING.clear());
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

	/** The Shove key: the shove, if it's ready and paid for. */
	static void shove(ServerPlayer player) {
		ServerLevel level = player.level();
		long now = level.getGameTime();
		Long last = LAST.get(player.getUUID());
		if (!ready(player) || !player.isAlive() || Fighting.clashStunned(player)
			|| last != null && now - last < CLEAVE_COOLDOWN || !Feathers.spend(player, FEATHERS)) {
			return;
		}
		LAST.put(player.getUUID(), now);
		Bash.pose(player, push(player) ? Bash.SHOVE_HANDS : Bash.SHOVE);
		Fighting.readyAt(player, Math.max(Fighting.blowReady(player), now + DURATION));
		PENDING.put(player, now + CONTACT);
	}

	private static void contact(ServerPlayer player) {
		boolean hit = false;
		for (LivingEntity foe : Bash.inFront(player, REACH, 45.0)) {
			if (com.jaymospowers.mortal.AirCombo.spared(player, foe)) {
				continue;
			}
			double resistance = foe.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.KNOCKBACK_RESISTANCE);
			double force = Math.clamp(0.8 * (1.0 - resistance), 0.35, 0.8);
			Vec3 away = foe.position().subtract(player.position()).multiply(1, 0, 1).normalize();
			foe.push(away.x * force, LIFT, away.z * force);
			foe.needsSync = true;
			foe.syncVelocity = true;
			MagicFx.ring(player.level(), foe.getBoundingBox().getCenter(), RING_SIZE, RING_COLOR);
			hit = true;
		}
		if (hit) {
			com.jaymospowers.core.Shakes.send(player, 0.6F);
		}
		player.level().playSound(null, player.getX(), player.getEyeY(), player.getZ(),
			hit ? SoundEvents.PLAYER_ATTACK_KNOCKBACK : SoundEvents.PLAYER_ATTACK_SWEEP, player.getSoundSource(), 1.0F, 0.85F);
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
				target.hurtServer(level, Bash.source(user), POMMEL_DAMAGE);
			}
			if (!target.isAlive()) {
				continue;
			}
			Vec3 flat = new Vec3(target.getX() - user.getX(), 0.0, target.getZ() - user.getZ());
			Vec3 away = flat.lengthSqr() < 1.0E-4 ? Vec3.directionFromRotation(0.0F, user.getYRot()) : flat.normalize();
			double force = pommel ? POMMEL_SHOVE : push ? PUSH_SHOVE : SHOULDER_SHOVE;
			if (!Bash.interrupt(user, target, caught, false)) {
				// not attacking: only checked a moment
				DarktideStatus.stun(target, CHECK);
			}
			target.push(away.x * force, LIFT, away.z * force);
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

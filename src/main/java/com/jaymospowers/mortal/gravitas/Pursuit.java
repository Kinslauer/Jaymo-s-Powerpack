package com.jaymospowers.mortal.gravitas;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.Carry;
import com.jaymospowers.core.Shakes;
import com.jaymospowers.core.fx.AirFx;
import com.jaymospowers.core.wounds.Downed;
import com.jaymospowers.fight.VioletBlow;
import com.jaymospowers.power.zfighter.ZFighterImpact;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * A Solmeri goes after whoever they send flying (Andy's picks, 2026-12-26): while the body is still in the air, attack shoots them
 * after it for another blow, up to {@link #MOST} times, the first two knocking it on ahead and the last driving it into the ground.
 * It counts whatever threw them: a charged punch, Sonic Punch, a throw out of the arms ({@link ZFighterImpact} tells it).
 * <p>
 * The attack key is only taken while there is somebody to go after ({@link #QUARRY}, sent to that player alone) and they are out of
 * arm's reach ({@link #NEAR}); closer, attack is attack.
 */
public final class Pursuit {
	/** How many times, how long after a throw it can begin (ticks), how near is too near and how far too far (blocks). */
	public static final int MOST = 3, WINDOW = 50;
	public static final double NEAR = 3.5, FAR = 32.0;
	/** The rush: blocks a tick, the ticks it is given, how near it has to come. */
	private static final double SPEED = 2.4, REACH = 1.9;
	private static final int RUSH = 18;
	/** Each blow's harm (times {@link GravitasActs#BASE}). */
	private static final float[] HARM = {0.7F, 0.9F, 1.3F};
	/** The first two: along and up. The last: along and down. */
	private static final double ON = 1.7, UP = 0.45, DOWN = 1.9;
	/** A fall after one is caught for this long (ticks). */
	private static final int CAUGHT = 60;

	/** The entity id of whoever this player can go after now (absent: nobody). */
	public static final AttachmentType<Integer> QUARRY = AttachmentRegistry.create(JaymosPowers.id("gravitas_quarry"),
		builder -> builder.syncWith(ByteBufCodecs.VAR_INT, AttachmentSyncPredicate.targetOnly()));

	/** Client to server: attack pressed with somebody to go after, or somebody by the throat ({@link NeckGrab#punch}). */
	public record Go() implements CustomPacketPayload {
		public static final Type<Go> TYPE = new Type<>(JaymosPowers.id("gravitas_go_after"));
		public static final StreamCodec<io.netty.buffer.ByteBuf, Go> CODEC = StreamCodec.unit(new Go());

		@Override
		public Type<Go> type() {
			return TYPE;
		}
	}

	private static final class Chase {
		final LivingEntity quarry;
		long until;
		int blows;
		/** The game time the rush gives up, or -1 when there is none on. */
		long rush = -1;

		Chase(LivingEntity quarry) {
			this.quarry = quarry;
		}
	}

	private static final Map<UUID, Chase> CHASES = new HashMap<>();
	private static final Map<UUID, Long> FALLS = new HashMap<>();

	private Pursuit() {
	}

	static void init() {
		PayloadTypeRegistry.serverboundPlay().register(Go.TYPE, Go.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Go.TYPE, (payload, ctx) -> go(ctx.player()));
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (CHASES.isEmpty() && FALLS.isEmpty()) {
				return;
			}
			for (UUID id : new ArrayList<>(CHASES.keySet())) {
				ServerPlayer player = server.getPlayerList().getPlayer(id);
				if (player == null || !tick(player, CHASES.get(id))) {
					end(id, player);
				}
			}
			FALLS.entrySet().removeIf(fall -> {
				ServerPlayer player = server.getPlayerList().getPlayer(fall.getKey());
				if (player == null || player.level().getGameTime() > fall.getValue()) {
					return true;
				}
				player.resetFallDistance();
				return player.onGround() && !CHASES.containsKey(fall.getKey());
			});
		});
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			CHASES.remove(handler.player.getUUID());
			FALLS.remove(handler.player.getUUID());
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			CHASES.clear();
			FALLS.clear();
		});
	}

	/** ({@link ZFighterImpact}) {@code quarry} has just been sent flying by {@code by}. */
	public static void launched(LivingEntity quarry, @Nullable Entity by) {
		if (!(by instanceof ServerPlayer player) || quarry == player || !quarry.isAlive() || !GravitasKit.has(player)) {
			return;
		}
		Chase chase = CHASES.get(player.getUUID());
		if (chase == null || chase.quarry != quarry) {
			chase = new Chase(quarry);
			CHASES.put(player.getUUID(), chase);
		}
		chase.until = player.level().getGameTime() + WINDOW;
		if (chase.blows < MOST) {
			player.setAttached(QUARRY, quarry.getId());
		}
	}

	private static void end(UUID id, @Nullable ServerPlayer player) {
		CHASES.remove(id);
		if (player != null) {
			player.removeAttached(QUARRY);
		}
	}

	/** {@code player} shoots after whoever they sent flying; true if they do. */
	static boolean go(ServerPlayer player) {
		if (NeckGrab.punch(player)) {
			return true;
		}
		Chase chase = CHASES.get(player.getUUID());
		if (chase == null || chase.rush >= 0 || chase.blows >= MOST || !able(player) || !flying(chase.quarry)) {
			return false;
		}
		double gap = chase.quarry.distanceTo(player);
		if (gap < NEAR * 0.7 || gap > FAR) {
			return false;
		}
		chase.rush = player.level().getGameTime() + RUSH;
		FALLS.put(player.getUUID(), player.level().getGameTime() + CAUGHT);
		AirFx.vanish(player.level(), player.position());
		ZFighterImpact.rushSound(player);
		return true;
	}

	private static boolean able(ServerPlayer player) {
		return player.isAlive() && !player.isSpectator() && !player.isPassenger() && !Downed.isDowned(player) && !VioletBlow.reeling(player)
			&& !Carry.isCarried(player) && GravitasKit.has(player);
	}

	/** Whether {@code body} is still off the ground. */
	private static boolean flying(LivingEntity body) {
		return !body.onGround() && !body.isInWater();
	}

	private static boolean tick(ServerPlayer player, Chase chase) {
		LivingEntity quarry = chase.quarry;
		long now = player.level().getGameTime();
		if (!(player.level() instanceof ServerLevel level) || quarry.isRemoved() || !quarry.isAlive() || quarry.level() != level || !able(player)) {
			return false;
		}
		if (chase.rush < 0) {
			// (a moment's grace as it leaves the ground)
			return chase.blows < MOST && now <= chase.until && (flying(quarry) || now - (chase.until - WINDOW) < 5);
		}
		if (now > chase.rush) {
			return false;
		}
		FALLS.put(player.getUUID(), now + CAUGHT);
		AirFx.rush(level, player.getBoundingBox().getCenter(), player.getBoundingBox().getCenter().subtract(player.getDeltaMovement().scale(1.5)));
		if (ZFighterImpact.rush(player, quarry, SPEED, REACH)) {
			blow(level, player, chase);
		}
		return true;
	}

	/** Caught up: another blow, and on they go. */
	private static void blow(ServerLevel level, ServerPlayer player, Chase chase) {
		LivingEntity quarry = chase.quarry;
		int n = Math.min(chase.blows, HARM.length - 1);
		boolean last = n == HARM.length - 1;
		chase.blows++;
		chase.rush = -1;
		float strength = GravitasKit.strength(player, GravitasMove.SONIC_PUNCH), harm = GravitasActs.BASE * HARM[n] * strength;
		Vec3 way = quarry.getBoundingBox().getCenter().subtract(player.getBoundingBox().getCenter());
		way = way.lengthSqr() < 0.01 ? player.getLookAngle() : way.normalize();
		Vec3 flat = new Vec3(way.x, 0.0, way.z);
		player.swing(n % 2 == 0 ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND, SwingAnimation.DEFAULT, true);
		quarry.damageCooldownTime = 0;
		VioletBlow.Met met = VioletBlow.strike(level, player, quarry, harm, false);
		Vec3 at = quarry.getBoundingBox().getCenter();
		AirFx.ring(level, at, way, last ? 2.6F : 1.7F);
		AirFx.blast(level, at, last ? 1.6F : 1.0F);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.PLAYER_ATTACK_KNOCKBACK, SoundSource.PLAYERS, 1.3F, last ? 0.5F : 0.7F + 0.1F * n);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.PLAYERS, 0.5F, last ? 1.0F : 1.5F);
		Shakes.around(level, at, 14.0, last ? 0.9F : 0.5F);
		if (last) {
			com.jaymospowers.power.zfighter.ZFighterSenses.impactFrame(level, at);
		}
		if (met != VioletBlow.Met.LANDED || !quarry.isAlive()) {
			end(player.getUUID(), player);
			return;
		}
		double grown = GravitasActs.reach(strength);
		// (this throws it again, which is what opens the next one)
		ChargedPunch.send(player, quarry, last ? new Vec3(flat.x * 0.4, -DOWN, flat.z * 0.4).scale(grown) : flat.scale(ON * grown).add(0.0, UP, 0.0), harm);
		GravitasActs.practised(player, GravitasMove.SONIC_PUNCH, true);
		if (last) {
			end(player.getUUID(), player);
		}
	}
}

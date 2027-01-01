package com.jaymospowers.fight;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.HeavyBlood;
import com.jaymospowers.core.wounds.Downed;
import com.jaymospowers.core.wounds.Tripped;
import com.jaymospowers.mortal.gravitas.GravitasKit;
import com.mojang.serialization.Codec;
import io.netty.buffer.ByteBuf;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;

/**
 * Which grab F + left click does (Andy, 2026-12-27: "solmeri should get the grab and carry from the start, activated by their
 * f+M1. everyone else has the old grab to start. and they should all be able to swap"): the grapple ({@link Seize}) or Grab and
 * Carry ({@link GravitasKit#grab}). Picked on the Settings page and saved with the player; until they pick, their blood decides.
 * <p>
 * With a weapon in each hand there's none to grab with, and it's their own blow instead ({@link PairBlow}).
 * <p>
 * Combat mode only, where F is the guard key. The click just after a parry stays the riposte ({@link Ripostes}), and a raised
 * shield keeps its bash (the client doesn't send those here: {@code client.fight.GrabKeyClient}).
 */
public final class GrabPick {
	public static final int GRAPPLE = 0, CARRY = 1;

	/** What the player picked ({@link #GRAPPLE} or {@link #CARRY}); none: {@link #of} goes by their blood. */
	private static final AttachmentType<Integer> PICK = AttachmentRegistry.create(JaymosPowers.id("grab_pick"),
		builder -> builder.persistent(Codec.intRange(GRAPPLE, CARRY)).copyOnDeath().syncWith(ByteBufCodecs.VAR_INT, AttachmentSyncPredicate.targetOnly()));

	/** Client to server: the grab picked on the Settings page. */
	public record Pick(int grab) implements CustomPacketPayload {
		public static final Type<Pick> TYPE = new Type<>(JaymosPowers.id("grab_pick"));
		public static final StreamCodec<ByteBuf, Pick> CODEC = ByteBufCodecs.VAR_INT.map(Pick::new, Pick::grab);

		@Override
		public Type<Pick> type() {
			return TYPE;
		}
	}

	/**
	 * Client to server: attack with the guard key held went down ({@link #DOWN}; {@code direction}: the walk keys, for a riposte),
	 * came up ({@link #UP}), or was given up because a screen opened ({@link #DROP}).
	 */
	public record Key(int what, int direction) implements CustomPacketPayload {
		public static final int DOWN = 0, UP = 1, DROP = 2;
		public static final Type<Key> TYPE = new Type<>(JaymosPowers.id("grab_key"));
		public static final StreamCodec<ByteBuf, Key> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Key::what, ByteBufCodecs.VAR_INT, Key::direction,
			Key::new);

		@Override
		public Type<Key> type() {
			return TYPE;
		}
	}

	/** How long a press made in the middle of a stroke waits for it to be over (ticks). */
	static final int KEEP = 12;

	/** A press waiting for its fighter's stroke: the walk keys, the ticks left, and whether the button is up again (a tap). */
	private static final class Waiting {
		final int direction;
		int left = KEEP;
		boolean up;

		Waiting(int direction) {
			this.direction = direction;
		}
	}

	private static final java.util.Map<ServerPlayer, Waiting> WAITING = new java.util.HashMap<>();

	private GrabPick() {
	}

	public static void init() {
		PayloadTypeRegistry.serverboundPlay().register(Pick.TYPE, Pick.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Pick.TYPE, (payload, context) -> pick(context.player(), payload.grab()));
		PayloadTypeRegistry.serverboundPlay().register(Key.TYPE, Key.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Key.TYPE, (payload, context) -> key(context.player(), payload.what(), payload.direction()));
		Seize.init();
		net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents.END_SERVER_TICK.register(server -> tickAll());
		net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.SERVER_STOPPING.register(server -> WAITING.clear());
	}

	/** The grab {@code player}'s F + left click does. Either side. */
	public static int of(Player player) {
		Integer pick = player.getAttached(PICK);
		return pick != null ? pick : HeavyBlood.is(player) ? CARRY : GRAPPLE;
	}

	static void pick(ServerPlayer player, int grab) {
		if (grab == GRAPPLE || grab == CARRY) {
			player.setAttached(PICK, grab);
		}
	}

	static void key(ServerPlayer player, int what, int direction) {
		Waiting waiting = WAITING.get(player);
		if (waiting != null && what == Key.UP) {
			waiting.up = true;
			return;
		}
		WAITING.remove(player);
		if (what != Key.DOWN) {
			Hold.release(player); // (a riposte's button; nothing without one)
			Seize.keyUp(player, what == Key.UP);
			return;
		}
		if (!player.isAlive() || player.isSpectator() || !FightMode.on(player) || Downed.isDowned(player) || Tripped.tripped(player)) {
			return;
		}
		if (com.jaymospowers.power.arsenal.ArsenalClose.tap(player)) {
			return;
		}
		if (com.jaymospowers.armory.TwinGuns.brace(player)) {
			return; // (no hand to grab with: both pistols go off, on the client's say)
		}
		if (Ripostes.ready(player) && Fists.style(player) != null) {
			Swing.press(player, direction >= Byte.MIN_VALUE && direction <= Byte.MAX_VALUE ? direction : Strings.NONE);
			Hold.press(player);
			return;
		}
		Swing.cancelRecovery(player);
		if (Stagger.reeling(player)) {
			return;
		}
		if (Swing.busy(player)) {
			Swing.of(player).queued = false; // (the grab comes next, not another blow)
			WAITING.put(player, new Waiting(direction));
			return;
		}
		if (Wield.pair(player)) {
			PairBlow.press(player);
		} else if (of(player) == CARRY) {
			GravitasKit.grab(player);
		} else {
			Seize.keyDown(player);
		}
	}

	/** The presses waiting: each goes as its fighter's stroke is over, a tap as a tap and a hold as a hold. */
	static void tickAll() {
		if (WAITING.isEmpty()) {
			return;
		}
		for (ServerPlayer player : java.util.List.copyOf(WAITING.keySet())) {
			Waiting waiting = WAITING.get(player);
			if (player.isRemoved() || !player.isAlive() || Stagger.reeling(player) || --waiting.left < 0) {
				WAITING.remove(player);
				continue;
			}
			Swing.cancelRecovery(player);
			if (!Swing.busy(player)) {
				WAITING.remove(player);
				key(player, Key.DOWN, waiting.direction);
				if (waiting.up) {
					key(player, Key.UP, Strings.NONE);
				}
			}
		}
	}
}

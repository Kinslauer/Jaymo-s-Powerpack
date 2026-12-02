package com.jaymospowers.power.web;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.api.PowerKey;
import com.jaymospowers.core.Mastery;
import com.mojang.serialization.Codec;
import io.netty.buffer.ByteBuf;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.entity.player.Player;

/**
 * The V wheel (Andy, 2026-12-01: "what if V turned into a wheel with all those abilities, and it increases options when
 * the shooters are equipped?"; he picked Sneak + hold V to open it). Sneak + hold V, point at a move and let go: that
 * move is loaded on V ({@link #MOVE}, kept), and V then does it: a tap for a quick one, a hold for a charged one.
 * <ul>
 * <li>Always, your own web: {@link #SNATCH}, {@link #SNARE}, {@link #DRESS} ({@link WebOrganic}) and {@link #WEBLINE}
 * (weblines and tripwires, from {@link WebPower#WEBLINE_LEVEL}, before V itself unlocks).</li>
 * <li>Shooter web loaded adds {@link #PELLETS}, {@link #BLAST} and {@link #BOMB} (the cartridge's kind still changes them).</li>
 * <li>The suit (shown, or Living Armor) adds {@link #MASS} and the black {@link #BOMB}: the suit's mass needs no shooters.</li>
 * </ul>
 * A loaded move that isn't there now (the shooters ran dry, the suit came off) stands aside for {@link #fallback} until
 * it's back. The shock down a held Yank line comes before any of it.
 */
public final class WebWheel {
	public static final int SNATCH = 0, SNARE = 1, DRESS = 2, WEBLINE = 3, PELLETS = 4, BLAST = 5, BOMB = 6, MASS = 7;
	/** Lang ids of the moves, by number. */
	public static final String[] IDS = {"snatch", "snare", "dress", "webline", "pellets", "blast", "bomb", "mass"};

	/** The move loaded on V (-1 for none chosen yet): kept, and told to its player. */
	public static final AttachmentType<Integer> MOVE = AttachmentRegistry.create(JaymosPowers.id("web_v_move"),
		builder -> builder.persistent(Codec.INT).copyOnDeath().syncWith(ByteBufCodecs.VAR_INT, AttachmentSyncPredicate.targetOnly()));

	/** Client to server: load this move on V. */
	public record Pick(int move) implements CustomPacketPayload {
		public static final Type<Pick> TYPE = new Type<>(JaymosPowers.id("web_v_pick"));
		public static final StreamCodec<ByteBuf, Pick> CODEC = ByteBufCodecs.VAR_INT.map(Pick::new, Pick::move);

		@Override
		public Type<Pick> type() {
			return TYPE;
		}
	}

	private WebWheel() {
	}

	static void register() {
		PayloadTypeRegistry.serverboundPlay().register(Pick.TYPE, Pick.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Pick.TYPE, (payload, ctx) -> {
			if (available(ctx.player()).contains(payload.move())) {
				ctx.player().setAttached(MOVE, payload.move());
			}
		});
	}

	/** The moves on {@code player}'s wheel now, in the wheel's order (clockwise from the top). Both sides. */
	public static List<Integer> available(Player player) {
		List<Integer> moves = new ArrayList<>();
		boolean own = Mastery.isUnlocked(player, PowerKey.ABILITY_3);
		if (own) {
			moves.add(SNATCH);
			moves.add(SNARE);
			moves.add(DRESS);
		}
		if (Mastery.unlocked(player) >= WebPower.WEBLINE_LEVEL || own) {
			moves.add(WEBLINE);
		}
		if (!own) {
			return moves;
		}
		if (WebPower.darkShot(player)) {
			moves.add(MASS);
			moves.add(BOMB);
		} else if (WebShooters.shotHand(player) >= 0) {
			moves.add(PELLETS);
			moves.add(BLAST);
			moves.add(BOMB);
		}
		return moves;
	}

	/** What V does now: the loaded move, or {@link #fallback} while it isn't there. -1 if V does nothing yet. Both sides. */
	public static int current(Player player) {
		List<Integer> moves = available(player);
		Integer loaded = player.getAttached(MOVE);
		return loaded != null && moves.contains(loaded) ? loaded : fallback(moves);
	}

	/** In place of a loaded move that isn't there: the suit's mass, else the shooter's pellets, else the snare, else a webline. */
	static int fallback(List<Integer> moves) {
		for (int move : new int[] {MASS, PELLETS, SNARE, WEBLINE}) {
			if (moves.contains(move)) {
				return move;
			}
		}
		return -1;
	}

	/** Whether {@code move} charges while V is held (a bar fills). */
	public static boolean charged(int move) {
		return move == SNARE || move == BLAST || move == MASS;
	}

	/** Whether {@code move} shoots from the shooters or the suit's mass (Web Shot's own code) rather than your own web. */
	static boolean shot(int move) {
		return move == PELLETS || move == BLAST || move == BOMB || move == MASS;
	}
}

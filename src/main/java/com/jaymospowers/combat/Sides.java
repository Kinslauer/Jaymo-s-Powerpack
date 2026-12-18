package com.jaymospowers.combat;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.combat.strings.Steer;
import io.netty.buffer.ByteBuf;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;

/**
 * The side a locked-on fighter holds their weapon on (Andy, 2026-12-18, of KingdomCome: Combat - Continue: "This is the
 * combat feel i want almost exactly, I just like the system we have built"; the mod's ideas and numbers, our own code).
 * In combat mode with the lock on someone, the mouse no longer turns the view (the lock holds it): a short flick of it
 * puts the weapon up, left, right or down ({@code FlickStanceClient}), and the next blow comes from there. Andy's picks:
 * <ul>
 * <li>s1: flicks only while locked on in combat mode; unlocked, the movement keys steer the blows as before.</li>
 * <li>s3: up is the W blow and the high line, left the A blow, right the D blow (both the middle line), down the S blow and
 * the low line ({@link #place}, {@link #line}).</li>
 * <li>s5: after each blow the side flips, as a swing carries the weapon over: right to left, left to right, up to left,
 * down to right ({@link #flip}), so clicking on chains blows from alternate sides.</li>
 * </ul>
 * The side is the client's to pick (as the guard's line is, {@link GuardStances.Step}); it's synced to everyone so the
 * body shows it. {@link #NONE} (no attachment) when not flicking.
 */
public final class Sides {
	public static final int NONE = -1, UP = 0, LEFT = 1, RIGHT = 2, DOWN = 3;

	/** On a player flicking sides: {@link #UP}, {@link #LEFT}, {@link #RIGHT} or {@link #DOWN}. */
	public static final AttachmentType<Integer> SIDE = AttachmentRegistry.create(JaymosPowers.id("weapon_side"),
		builder -> builder.syncWith(ByteBufCodecs.VAR_INT, AttachmentSyncPredicate.all()));

	/** Client to server: the weapon is on this side now ({@link #NONE}: not flicking any more). */
	public record Pick(int side) implements CustomPacketPayload {
		public static final Type<Pick> TYPE = new Type<>(JaymosPowers.id("weapon_side"));
		public static final StreamCodec<ByteBuf, Pick> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Pick::side, Pick::new);

		@Override
		public Type<Pick> type() {
			return TYPE;
		}
	}

	private Sides() {
	}

	static void init() {
		PayloadTypeRegistry.serverboundPlay().register(Pick.TYPE, Pick.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Pick.TYPE, (payload, context) -> set(context.player(), payload.side()));
	}

	/** Whether {@code side} is one of the four. */
	public static boolean valid(int side) {
		return side >= UP && side <= DOWN;
	}

	/** {@code entity}'s side, or {@link #NONE}. */
	public static int of(@Nullable Entity entity) {
		Integer side = entity == null ? null : entity.getAttached(SIDE);
		return side == null || !valid(side) ? NONE : side;
	}

	/**
	 * Puts {@code player}'s weapon on {@code side} ({@link #NONE} or anything else takes it away), and their guard on its
	 * line if it isn't there already (a long or hanging guard on that line is kept). Both sides call it.
	 */
	public static void set(Player player, int side) {
		if (!valid(side)) {
			if (player.hasAttached(SIDE)) {
				player.removeAttached(SIDE);
			}
			return;
		}
		Integer now = player.getAttached(SIDE);
		if (now == null || now != side) {
			player.setAttached(SIDE, side);
		}
		int line = line(side);
		if (GuardStances.lineOf(GuardStances.form(player)) != line) {
			GuardStances.set(player, line);
		}
	}

	/** The guard line a side stands on: up the high, down the low, left and right the middle. */
	public static int line(int side) {
		return side == UP ? GuardStances.HIGH : side == DOWN ? GuardStances.LOW : GuardStances.MID;
	}

	/** The side a guard line is held on, for a fighter who starts flicking or steps the line by the wheel ({@code from}: the side held). */
	public static int fromLine(int line, int from) {
		if (line >= GuardStances.HIGH) {
			return UP;
		}
		if (line <= GuardStances.LOW) {
			return DOWN;
		}
		return from == LEFT || from == RIGHT ? from : RIGHT;
	}

	/** The string's place ({@link Steer}) a blow from {@code side} throws: up W, left A, right D, down S. */
	public static int place(int side) {
		return switch (side) {
			case UP -> Steer.W;
			case LEFT -> Steer.A;
			case RIGHT -> Steer.D;
			case DOWN -> Steer.S;
			default -> Steer.NONE;
		};
	}

	/** Where the weapon is after a blow from {@code side}: right to left, left to right, up to left, down to right. */
	public static int flip(int side) {
		return switch (side) {
			case RIGHT, UP -> LEFT;
			case LEFT, DOWN -> RIGHT;
			default -> NONE;
		};
	}
}

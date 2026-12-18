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
import net.minecraft.world.entity.LivingEntity;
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
 * body shows it. {@link #NONE} (no attachment) when not flicking. A perfect parry snaps it to the counter's side
 * ({@link #afterPerfect}, {@link Snap}; Andy's pick d4).
 * <p>Andy's pick d3: a perfect parry or a parry needs the guard to face the blow's side ({@link #meets}): their right is
 * your left, an overhead is up, a low cut is down; a blow on the middle line with no side told is met by either middle
 * side. A small shield meets any side but the opposite one; a great shield or a poleaxe any side ({@link #wide}).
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

	/** Server to client: a perfect parry snapped the weapon to this side ({@link #afterPerfect}). */
	public record Snap(int side) implements CustomPacketPayload {
		public static final Type<Snap> TYPE = new Type<>(JaymosPowers.id("weapon_side_snap"));
		public static final StreamCodec<ByteBuf, Snap> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Snap::side, Snap::new);

		@Override
		public Type<Snap> type() {
			return TYPE;
		}
	}

	/** A middle blow (or guard) with no side told: met by (or meeting) either middle side. */
	public static final int MIDDLE = -2;

	private Sides() {
	}

	static void init() {
		PayloadTypeRegistry.clientboundPlay().register(Snap.TYPE, Snap.CODEC);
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

	/** Where the weapon goes after a perfect parry from {@code side}, ready to counter: left stays left, right goes up, up and down go right. */
	public static int afterPerfect(int side) {
		return switch (side) {
			case LEFT -> LEFT;
			case RIGHT -> UP;
			case UP, DOWN -> RIGHT;
			default -> NONE;
		};
	}

	/** {@code side} seen from the one facing it: left and right swap, up and down stay. */
	public static int mirror(int side) {
		return side == LEFT ? RIGHT : side == RIGHT ? LEFT : side;
	}

	/** The side opposite {@code side}: up and down, left and right ({@link #MIDDLE} and {@link #NONE} have none). */
	static int opposite(int side) {
		return switch (side) {
			case UP -> DOWN;
			case DOWN -> UP;
			case LEFT -> RIGHT;
			case RIGHT -> LEFT;
			default -> NONE;
		};
	}

	/** The side a guard line faces, for someone not flicking: high up, low down, middle either middle side ({@link #MIDDLE}). */
	public static int ofLine(int line) {
		return line >= GuardStances.HIGH ? UP : line <= GuardStances.LOW ? DOWN : MIDDLE;
	}

	/** The side {@code defender} must face to meet {@code attacker}'s blow on {@code line}: theirs mirrored, else the line's. */
	public static int toMeet(LivingEntity attacker, int line) {
		int theirs = of(attacker);
		if (valid(theirs) && GuardStances.lineOf(line(theirs)) == GuardStances.lineOf(line)) {
			return mirror(theirs);
		}
		return ofLine(line);
	}

	/** The side {@code defender}'s guard faces: their flicked side, else their guard line's. */
	public static int facing(LivingEntity defender) {
		int side = of(defender);
		return valid(side) ? side : ofLine(GuardStances.stance(defender));
	}

	/** Whether a guard facing {@code have} meets a blow needing {@code need} ({@code wide}: a small shield, {@code any}: a great shield or poleaxe). */
	public static boolean meets(int have, int need, boolean wide, boolean any) {
		if (any || same(have, need)) {
			return true;
		}
		if (!wide) {
			return false;
		}
		// (a small shield: anything but the opposite side; a middle guard or a middle blow with no side has no opposite)
		return !(valid(have) && valid(need) && opposite(have) == need);
	}

	private static boolean same(int have, int need) {
		if (need == MIDDLE) {
			return have == MIDDLE || have == LEFT || have == RIGHT;
		}
		if (need == LEFT || need == RIGHT) {
			return have == need || have == MIDDLE;
		}
		return have == need;
	}

	/** A shield held: true if it's a small one (meets any side but the opposite). */
	public static boolean smallShield(net.minecraft.world.item.ItemStack held) {
		return ShieldCraft.isShield(held) && !greatShield(held);
	}

	/** A great shield (a tower, pavise or kite shield, by its name). */
	public static boolean greatShield(net.minecraft.world.item.ItemStack held) {
		if (!ShieldCraft.isShield(held)) {
			return false;
		}
		String path = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(held.getItem()).getPath();
		return path.contains("tower") || path.contains("pavise") || path.contains("kite") || path.contains("great");
	}

	/** A poleaxe (or pole hammer): its long haft meets any side. */
	public static boolean poleaxe(net.minecraft.world.item.ItemStack held) {
		String path = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(held.getItem()).getPath();
		return path.contains("poleaxe") || path.contains("pole_axe") || path.contains("polehammer") || path.contains("pole_hammer")
			|| WeaponKind.of(held) == WeaponKind.POLEHAMMER;
	}
}

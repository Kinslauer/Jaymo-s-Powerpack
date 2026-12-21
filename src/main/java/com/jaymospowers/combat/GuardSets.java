package com.jaymospowers.combat;

import com.jaymospowers.JaymosPowers;
import com.mojang.serialization.Codec;
import io.netty.buffer.ByteBuf;
import java.util.HashMap;
import java.util.Map;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * Which guards each kind of weapon holds (Andy, 2026-12-21: "all weapons should have a high middle low guard, with light
 * weapons and swords getting hanging and long guard, as well as the shield only having a middle guard by default, and
 * players can input their own stances from what we have now"). One rule for everything F raises, by what it raises
 * ({@link #of}):
 * <ul>
 * <li>{@link Group#SHIELD}: the middle guard.</li>
 * <li>{@link Group#BLADE}, light weapons and swords (daggers, claws, fist weapons, rapiers, swords, greatswords): the high,
 * middle and low guards, the hanging guard and the long guard.</li>
 * <li>{@link Group#WEAPON}, every other weapon or tool that guards (axes, maces, hammers, staves, polearms, spears, ...):
 * the high, middle and low guards.</li>
 * </ul>
 * Each player can change any group's set to any of the five guards ({@link #MASKS}, the character menu's Guards page),
 * keeping at least one. The guard wheel ({@link GuardStances#stepped}) steps only through the set, a raise starts on the
 * set's {@link #home} guard (the middle, if it's in it), and a guard the set doesn't hold falls to the {@link #nearest} one
 * it does ({@link GuardStances#set}, {@link GuardStances#form}). Bare fists aren't a group: their lines are the boxing
 * styles ({@link GuardForms#fits}).
 */
public final class GuardSets {
	/** What F raises, for its guards. */
	public enum Group {
		SHIELD("shield"), BLADE("blade"), WEAPON("weapon");

		public final String id;

		Group(String id) {
			this.id = id;
		}

		/** The guards this group holds unless a player changes it (Andy's defaults, 2026-12-21). */
		public int defaultMask() {
			return switch (this) {
				case SHIELD -> bit(GuardStances.MID);
				case BLADE -> ALL;
				case WEAPON -> LINES;
			};
		}

		public static @Nullable Group byId(String id) {
			for (Group group : values()) {
				if (group.id.equals(id)) {
					return group;
				}
			}
			return null;
		}
	}

	/** Every guard, low line to hanging guard, in the order the Guards page lists them. */
	public static final int[] GUARDS = {GuardStances.HIGH, GuardStances.MID, GuardStances.LOW, GuardStances.HANGING, GuardStances.LONG};
	/** The three lines, and all five guards, as masks. */
	public static final int LINES = bit(GuardStances.LOW) | bit(GuardStances.MID) | bit(GuardStances.HIGH);
	public static final int ALL = LINES | bit(GuardStances.LONG) | bit(GuardStances.HANGING);
	/** The wheel's order, as {@link GuardStances}' WHEEL: the long guard below the low line, the hanging guard above the high. */
	private static final int[] WHEEL = {GuardStances.LONG, GuardStances.LOW, GuardStances.MID, GuardStances.HIGH, GuardStances.HANGING};

	/** Each player's own sets, by {@link Group#id}: a mask of the guards it holds ({@link #bit}). A group not in it holds its default. Saved, kept through death; every client sees it, so others draw the guard its owner is in. */
	public static final AttachmentType<Map<String, Integer>> MASKS = AttachmentRegistry.create(JaymosPowers.id("guard_sets"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Codec.INT)).copyOnDeath()
			.syncWith(ByteBufCodecs.<ByteBuf, String, Integer, Map<String, Integer>>map(HashMap::new, ByteBufCodecs.STRING_UTF8, ByteBufCodecs.VAR_INT),
				AttachmentSyncPredicate.all()));

	/** Client to server: {@code group}'s set is {@code mask} now (a {@code mask} of 0 or the default puts it back to the default). */
	public record Edit(String group, int mask) implements CustomPacketPayload {
		public static final Type<Edit> TYPE = new Type<>(JaymosPowers.id("guard_set"));
		public static final StreamCodec<ByteBuf, Edit> CODEC = StreamCodec.composite(ByteBufCodecs.STRING_UTF8, Edit::group,
			ByteBufCodecs.VAR_INT, Edit::mask, Edit::new);

		@Override
		public Type<Edit> type() {
			return TYPE;
		}
	}

	private GuardSets() {
	}

	static void init() {
		PayloadTypeRegistry.serverboundPlay().register(Edit.TYPE, Edit.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Edit.TYPE, (payload, context) -> {
			Group group = Group.byId(payload.group());
			if (group != null) {
				edit(context.player(), group, payload.mask());
				// (a guard just taken out of the set in hand comes off it at once)
				GuardStances.set(context.player(), GuardStances.form(context.player()));
			}
		});
	}

	/** A guard's bit in a mask. */
	public static int bit(int stance) {
		return 1 << (stance - GuardStances.LOW);
	}

	/** Sets {@code group}'s guards for {@code player} to {@code mask} (both sides: the client shows it at once, the server keeps it). */
	public static void edit(Player player, Group group, int mask) {
		mask &= ALL;
		Map<String, Integer> all = new HashMap<>(player.getAttachedOrElse(MASKS, Map.of()));
		if (mask == 0 || mask == group.defaultMask()) {
			all.remove(group.id);
		} else {
			all.put(group.id, mask);
		}
		if (all.isEmpty()) {
			player.removeAttached(MASKS);
		} else {
			player.setAttached(MASKS, Map.copyOf(all));
		}
	}

	/** {@code group}'s guards for {@code player}: their own set, or the default. Never empty. */
	public static int mask(Player player, Group group) {
		Integer own = player.getAttachedOrElse(MASKS, Map.of()).get(group.id);
		int mask = own == null ? 0 : own & ALL;
		return mask == 0 ? group.defaultMask() : mask;
	}

	/** Whether {@code player} has changed {@code group}'s set from its default. */
	public static boolean changed(Player player, Group group) {
		return mask(player, group) != group.defaultMask();
	}

	/**
	 * The group of what F raises for {@code player} ({@link GuardKey#guardHand}): a shield, else a light weapon or a sword,
	 * else any other weapon; fists that box, null (their lines are the boxing styles); for nothing in hand that guards (a
	 * power's own guard), the main hand's weapon kind if it has one, else null (no set: every guard, as before).
	 */
	public static @Nullable Group of(Player player) {
		InteractionHand hand = GuardKey.guardHand(player);
		ItemStack guard = hand == null ? ItemStack.EMPTY : hand == InteractionHand.MAIN_HAND
			? com.jaymospowers.baubles.HandPlace.main(player) : player.getOffhandItem();
		if (!guard.isEmpty() && ShieldCraft.isShield(guard)) {
			return Group.SHIELD;
		}
		if (com.jaymospowers.boxing.Boxing.fists(player)) {
			// (fists box: each line is a boxing style, GuardForms#fits)
			return null;
		}
		ItemStack weapon = guard.isEmpty() ? player.getMainHandItem() : guard;
		WeaponKind kind = WeaponKind.of(weapon);
		if (kind != null) {
			return light(kind) ? Group.BLADE : Group.WEAPON;
		}
		return guard.isEmpty() ? null : Group.WEAPON;
	}

	/** A light weapon or a sword: the kinds that hold the hanging and long guards by default. */
	public static boolean light(WeaponKind kind) {
		return switch (kind) {
			case DAGGER, CLAW, FIST, RAPIER, SWORD, GREATSWORD -> true;
			default -> false;
		};
	}

	/** The guards {@code player} may hold just now, by what's in hand ({@link #of}); every guard without a group. */
	public static int mask(Player player) {
		Group group = of(player);
		return group == null ? ALL : mask(player, group);
	}

	/** Whether {@code player}'s set for what's in hand holds {@code stance}. */
	public static boolean allows(Player player, int stance) {
		return (mask(player) & bit(stance)) != 0;
	}

	/**
	 * {@code stance} if {@code mask} holds it, else the guard it holds nearest it: a form's own line first (the long guard
	 * the middle, the hanging guard the high), then the nearest on the wheel, toward the middle on a tie.
	 */
	public static int nearest(int mask, int stance) {
		if ((mask & bit(stance)) != 0) {
			return stance;
		}
		int line = GuardStances.lineOf(stance);
		if ((mask & bit(line)) != 0) {
			return line;
		}
		int at = indexOf(line);
		for (int d = 1; d < WHEEL.length; d++) {
			// (toward the middle first on a tie)
			int toward = at < 2 ? at + d : at - d, away = at < 2 ? at - d : at + d;
			if (toward >= 0 && toward < WHEEL.length && (mask & bit(WHEEL[toward])) != 0) {
				return WHEEL[toward];
			}
			if (away >= 0 && away < WHEEL.length && (mask & bit(WHEEL[away])) != 0) {
				return WHEEL[away];
			}
		}
		return GuardStances.MID;
	}

	/** Where a raise starts: the middle guard, or the guard {@code player}'s set holds nearest it. */
	public static int home(Player player) {
		return nearest(mask(player), GuardStances.MID);
	}

	private static int indexOf(int stance) {
		for (int i = 0; i < WHEEL.length; i++) {
			if (WHEEL[i] == stance) {
				return i;
			}
		}
		return 2;
	}
}

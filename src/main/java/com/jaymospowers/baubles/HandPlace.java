package com.jaymospowers.baubles;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.boxing.BoxingGear;
import com.jaymospowers.boxing.Wrists;
import com.jaymospowers.power.smoke.SmokeVapour;
import com.jaymospowers.power.web.WebShooters;
import com.jaymospowers.power.web.WebStrength;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.function.BiConsumer;
import java.util.function.BiPredicate;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.ToIntFunction;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Prediction;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/**
 * The hands' one place (Andy: "the gauntlet slot to work for all hand worn item/weapons ... this way you can always see
 * what is equipped and there is no clipping"): gauntlets, bracers, claws and gloves, web shooters, fist weapons and, with
 * Jaymo's Kingdoms, its gauntlets and hidden blades. One of them is worn at a time. It is one place seen over each
 * thing's own keeping, never a second copy: gloves and fist weapons are in the bauble slot {@link #SLOT}, shooters in
 * {@link WebShooters#WORN}, Kingdoms' pieces where it keeps them ({@link #theirs}, handed over by reflection). With
 * Kingdoms the harness tab's Hands place shows it, without Kingdoms the bauble slot does.
 * <p>
 * Fist weapons worn here are fought with while the main hand is empty ({@link #main}): their damage, enchantments, wear,
 * boxing and guard are the same as held.
 */
public final class HandPlace {
	/** The bauble slot that keeps gloves and fist weapons. */
	public static final int SLOT = 10;

	/** Kingdoms' own things on a player's hands (empty for none), what it takes, putting one on (or, empty, off). */
	public static Function<Player, ItemStack> theirs = player -> ItemStack.EMPTY;
	public static Predicate<ItemStack> theirsFits = stack -> false;
	public static BiConsumer<ServerPlayer, ItemStack> theirsSet = (player, stack) -> { };
	/** Whether a player hides the place's look in the harness tab, and whether armour of the harness covers their forearms. */
	public static Predicate<Player> theirsHidden = player -> false;
	public static Predicate<Player> theirsSleeved = player -> false;
	/** Whether a harness piece may be worn by this player. */
	public static BiPredicate<Player, ItemStack> theirsAllows = (player, stack) -> true;
	/**
	 * Kingdoms' hidden blades, which share the wrists with boxing's pieces ({@link Wrists}): the wrists they're on (1 the
	 * main, 2 the off), and whether a stack is one.
	 */
	public static ToIntFunction<Player> theirsWrists = player -> 0;
	public static Predicate<ItemStack> theirsWristItem = stack -> false;
	/** Kingdoms' harness: whether a slot is its Hands place (server side), and whether a menu is its screen's. */
	public static Predicate<net.minecraft.world.inventory.Slot> theirsSlot = slot -> false;
	public static Predicate<net.minecraft.world.inventory.AbstractContainerMenu> theirsMenu = menu -> false;

	/** Modifiers a player's worn fist weapon has on them now. */
	private static final Map<ServerPlayer, Map<Identifier, Holder<Attribute>>> APPLIED = new WeakHashMap<>();
	/** A player's worn fist weapon as it was last synced to them. */
	private static final Map<ServerPlayer, ItemStack> SENT = new WeakHashMap<>();

	private HandPlace() {
	}

	// ---- the place ---------------------------------------------------------------------------------------------------

	/**
	 * What {@code player}'s Hands place shows (server, and their own client; of others only what is seen): Kingdoms'
	 * gauntlets, else boxing's pieces on the wrists one at a time (the main wrist's first: {@link Wrists}), else Kingdoms'
	 * hidden blades, else a glove or fist weapon in the bauble slot, else web shooters. Pieces and blades may share the
	 * wrists; nothing else shares the place.
	 */
	public static ItemStack get(Player player) {
		ItemStack their = theirs.apply(player);
		boolean blades = theirsWrists.applyAsInt(player) != 0;
		if (!their.isEmpty() && !blades) {
			return their;
		}
		ItemStack piece = Wrists.get(player, Wrists.MAIN).isEmpty() ? Wrists.get(player, Wrists.OFF) : Wrists.get(player, Wrists.MAIN);
		if (!piece.isEmpty()) {
			// (a copy: a screen moving it out of the slot shrinks what it was given, then sets the slot, which takes it off)
			return piece.copy();
		}
		if (!their.isEmpty()) {
			return their;
		}
		ItemStack own = slot(player);
		return own.isEmpty() ? WebShooters.stack(player) : own;
	}

	/** How many things are on the wrists: boxing's pieces and Kingdoms' hidden blades (0 to 2). */
	public static int onWrists(Player player) {
		return Integer.bitCount(Wrists.bits(player) | theirsWrists.applyAsInt(player) & 3);
	}

	/**
	 * The count the Hands place's slot {@code slot} should show when it isn't the stack's own (a boxing piece beside
	 * another, or beside a hidden blade: each is one, but two are on), or null. Client, for the slot's number.
	 */
	public static @org.jspecify.annotations.Nullable String shownCount(Player player, net.minecraft.world.inventory.Slot slot) {
		if (!(player.containerMenu instanceof BaublesMenu || theirsMenu.test(player.containerMenu))
			|| slot.container instanceof net.minecraft.world.entity.player.Inventory) {
			return null;
		}
		ItemStack shown = slot.getItem();
		int count = onWrists(player);
		return count > shown.getCount() && Wrists.any(player) && ItemStack.matches(shown, get(player)) ? String.valueOf(count) : null;
	}

	/** The bauble slot's stack (live on the server and the wearer's client; others' clients know only the item). */
	private static ItemStack slot(Player player) {
		List<ItemStack> saved = Baubles.live(player);
		if (saved != null) {
			return SLOT < saved.size() ? saved.get(SLOT) : ItemStack.EMPTY;
		}
		List<Identifier> looks = Baubles.looks(player);
		if (!player.level().isClientSide() || SLOT >= looks.size()) {
			return ItemStack.EMPTY;
		}
		return BuiltInRegistries.ITEM.getOptional(looks.get(SLOT)).map(ItemStack::new).orElse(ItemStack.EMPTY);
	}

	/** Whether {@code stack} may go on {@code player}'s hands. */
	public static boolean fits(Player player, ItemStack stack) {
		if (stack.isEmpty() || BoxingGear.isGear(stack) && !BoxingGear.strapsOn(stack)) {
			// (fist gear a power conjured into the hands stays in them)
			return false;
		}
		if (theirsFits.test(stack)) {
			return theirsAllows.test(player, stack);
		}
		return Baubles.fits(SLOT, stack) && !(stack.is(WebShooters.SHOOTER) && SmokeVapour.active(player));
	}

	/** Whether what is on the hands won't come off (a clinging curse). */
	public static boolean locked(Player player) {
		return Bonds.clinging(player, get(player));
	}

	/**
	 * Whether {@code stack} (a boxing piece, or a Kingdoms hidden blade) would go on a free wrist beside what is on the
	 * wrists now, rather than in place of it (both sides).
	 */
	public static boolean wristRoom(Player player, ItemStack stack) {
		return (BoxingGear.isGear(stack) || theirsWristItem.test(stack)) && onWrists(player) > 0 && fits(player, stack)
			&& Wrists.free(player, Wrists.MAIN) >= 0;
	}

	/** Whether {@code slot} is a Hands place's slot (server side: a view of this place). */
	public static boolean isPlace(net.minecraft.world.inventory.Slot slot) {
		return slot.container instanceof BaublesContainer && slot.getContainerSlot() == SLOT || theirsSlot.test(slot);
	}

	/**
	 * The Hands place's slot is set to {@code stack}: what it showed is gone (the screen moved it: empty takes it off),
	 * and {@code stack} goes on in its place ({@link #wear}).
	 */
	public static void set(ServerPlayer player, ItemStack stack) {
		take(player);
		if (!stack.isEmpty()) {
			wear(player, stack);
		}
	}

	/** Takes off only what the place shows ({@link #get}), which is gone. */
	private static void take(ServerPlayer player) {
		boolean blades = theirsWrists.applyAsInt(player) != 0;
		if (!theirs.apply(player).isEmpty() && !blades) {
			theirsSet.accept(player, ItemStack.EMPTY);
		} else if (Wrists.any(player)) {
			Wrists.set(player, Wrists.get(player, Wrists.MAIN).isEmpty() ? Wrists.OFF : Wrists.MAIN, ItemStack.EMPTY);
		} else if (blades) {
			theirsSet.accept(player, ItemStack.EMPTY);
		} else if (!slot(player).isEmpty()) {
			List<ItemStack> worn = Baubles.worn(player);
			worn.set(SLOT, ItemStack.EMPTY);
			Baubles.setWorn(player, worn);
		} else if (WebShooters.worn(player) != null) {
			WebShooters.takeOff(player);
		}
	}

	/**
	 * Puts {@code stack} on beside what is there where it can share (a boxing piece or a hidden blade on a free wrist),
	 * else in place of what covers the hands, which goes to the pack. Anything that finds no room goes to the pack too, so
	 * nothing is lost. Server side; Kingdoms calls it for a blade put on beside a piece.
	 */
	public static void wear(ServerPlayer player, ItemStack stack) {
		if (stack.isEmpty()) {
			return;
		}
		if (BoxingGear.isGear(stack)) {
			clearCover(player);
			ItemStack rest = stack.copy();
			int wrist = Wrists.free(player, Wrists.MAIN);
			if (wrist >= 0 && !(theirsHasCover(player) || coverOn(player))) {
				Wrists.set(player, wrist, rest.split(1));
			}
			giveBack(player, rest);
			return;
		}
		boolean their = theirsFits.test(stack);
		if (their && theirsWristItem.test(stack)) {
			// hidden blades: on whichever wrists no piece wears, beside those already there
			clearCover(player);
			int blades = Integer.bitCount(theirsWrists.applyAsInt(player) & 3);
			int room = 2 - Integer.bitCount(Wrists.bits(player));
			int on = Math.min(room, blades + stack.getCount());
			if (on > blades) {
				theirsSet.accept(player, stack.copyWithCount(on));
			}
			giveBack(player, stack.copyWithCount(stack.getCount() - (on - blades)));
			return;
		}
		// what covers both hands: everything else comes off into the pack first
		clear(player);
		if (!get(player).isEmpty()) {
			giveBack(player, stack.copy());
			return;
		}
		if (their) {
			theirsSet.accept(player, stack);
		} else if (stack.is(WebShooters.SHOOTER)) {
			WebShooters.putOn(player, stack);
		} else {
			List<ItemStack> worn = Baubles.worn(player);
			worn.set(SLOT, stack);
			Baubles.setWorn(player, worn);
		}
	}

	/** Whether Kingdoms' gauntlets are on (not its blades, which share the wrists). */
	private static boolean theirsHasCover(Player player) {
		return !theirs.apply(player).isEmpty() && theirsWrists.applyAsInt(player) == 0;
	}

	/** Whether a glove or fist weapon in the bauble slot, or web shooters, are on. */
	private static boolean coverOn(Player player) {
		return !slot(player).isEmpty() || WebShooters.worn(player) != null;
	}

	/** Takes off whatever covers both hands (gauntlets, a glove, web shooters) into the pack. False if it won't come off. */
	public static boolean clearCover(ServerPlayer player) {
		for (int tries = 0; tries < 3 && (theirsHasCover(player) || coverOn(player)); tries++) {
			ItemStack was = get(player);
			if (Bonds.clinging(player, was)) {
				return false;
			}
			was = was.copy();
			take(player);
			giveBack(player, was);
		}
		return !theirsHasCover(player) && !coverOn(player);
	}

	private static void giveBack(ServerPlayer player, ItemStack stack) {
		if (!stack.isEmpty()) {
			player.getInventory().placeItemBackInInventory(stack, Prediction.SERVER_ONLY);
		}
	}

	/**
	 * Puts one of {@code stack} on; what it can't share the place with goes to the pack (a boxing piece goes on a free
	 * wrist, or in place of the main wrist's when both wear one). False (nothing done) if it may not.
	 */
	public static boolean swap(ServerPlayer player, ItemStack stack) {
		if (!fits(player, stack)) {
			return false;
		}
		boolean wrist = BoxingGear.isGear(stack) || theirsWristItem.test(stack);
		if (wrist) {
			if (onWrists(player) >= 2) {
				// both wrists full: the one shown comes off
				ItemStack was = get(player);
				if (Bonds.clinging(player, was)) {
					return false;
				}
				was = was.copy();
				take(player);
				giveBack(player, was);
			}
			if (!clearCover(player)) {
				return false;
			}
		} else if (!clear(player)) {
			return false;
		}
		wear(player, stack.copyWithCount(1));
		return true;
	}

	/** Takes everything on the hands off into the pack. False if something won't come off. */
	public static boolean clear(ServerPlayer player) {
		for (int tries = 0; tries < 4; tries++) {
			ItemStack was = get(player);
			if (was.isEmpty()) {
				return true;
			}
			if (Bonds.clinging(player, was)) {
				return false;
			}
			was = was.copy();
			take(player);
			giveBack(player, was);
		}
		return get(player).isEmpty();
	}

	/**
	 * Players who wore several hand things before they shared a place: the one that shows stays, the rest go to the pack;
	 * gloves still in the wrist slot come over, and boxing gear in the bauble slot (a pair, once) goes on a wrist. Not
	 * while the panel is open, which holds the bauble slots.
	 */
	static void settle(ServerPlayer player) {
		if (!player.isAlive() || player.containerMenu instanceof BaublesMenu) {
			return;
		}
		List<ItemStack> worn = Baubles.worn(player);
		for (int i = 0; i < Baubles.SIZE; i++) {
			ItemStack stack = worn.get(i);
			if (Baubles.SLOTS[i] == Baubles.Kind.WRIST && !stack.isEmpty() && !Baubles.fits(i, stack) && Baubles.fits(SLOT, stack)) {
				worn.set(i, ItemStack.EMPTY);
				Baubles.setWorn(player, worn);
				if (get(player).isEmpty()) {
					wear(player, stack);
				} else {
					giveBack(player, stack);
				}
				worn = Baubles.worn(player);
			}
		}
		ItemStack glove = slot(player);
		if (BoxingGear.isGear(glove)) {
			// boxing gear went in the bauble slot as a pair before it was worn a piece to a wrist
			worn.set(SLOT, ItemStack.EMPTY);
			Baubles.setWorn(player, worn);
			wear(player, glove);
			worn = Baubles.worn(player);
			glove = ItemStack.EMPTY;
		}
		if (theirsHasCover(player) && Wrists.any(player)) {
			for (int wrist = Wrists.MAIN; wrist <= Wrists.OFF; wrist++) {
				giveBack(player, Wrists.get(player, wrist).copy());
				Wrists.set(player, wrist, ItemStack.EMPTY);
			}
		}
		boolean their = !theirs.apply(player).isEmpty() || Wrists.any(player);
		if (their && !glove.isEmpty()) {
			worn.set(SLOT, ItemStack.EMPTY);
			Baubles.setWorn(player, worn);
			giveBack(player, glove);
		}
		if ((their || !slot(player).isEmpty()) && WebShooters.worn(player) != null) {
			giveBack(player, WebShooters.takeOff(player));
		}
	}

	// ---- how it looks ------------------------------------------------------------------------------------------------

	/** Whether {@code player} hides what is on their hands (both sides). */
	public static boolean hidden(Player player) {
		return theirsHidden.test(player) || Baubles.hidden(player, SLOT);
	}

	/**
	 * Whether what is worn on the hands is under something else just now (Fang Gauntlets held, webbed fists), so isn't
	 * drawn. Boxing's gear held isn't worn: it is an item in the hand like any other. Of the weapons worn over the fist
	 * ({@link com.jaymospowers.boxing.BoxingKit#overFist}), fighting knuckles cover nothing (a bar over the fingers: what the hand wears shows
	 * under them), and a one-handed piece (the Rimeclaw, the Glass Gauntlet: {@link com.jaymospowers.boxing.BoxingKit#oneHand}) only its own
	 * hand, drawn over what is worn there, so the other hand's piece still shows.
	 */
	public static boolean covered(Player player) {
		return covers(player, player.getMainHandItem()) || covers(player, player.getOffhandItem())
			|| Boolean.TRUE.equals(player.getAttached(WebStrength.FISTS));
	}

	private static boolean covers(Player player, ItemStack held) {
		return com.jaymospowers.boxing.BoxingKit.wornHeld(player, held) && !com.jaymospowers.boxing.BoxingKit.oneHand(held) && com.jaymospowers.boxing.BoxingKit.knuckles(held) < 0;
	}

	// ---- fist weapons worn -------------------------------------------------------------------------------------------

	/**
	 * The fist weapon on {@code player}'s main hand, or empty (both sides): the main wrist's boxing piece, else a fist
	 * weapon in the bauble slot (on both hands).
	 */
	public static ItemStack fists(Player player) {
		ItemStack piece = Wrists.get(player, Wrists.MAIN);
		if (!piece.isEmpty()) {
			return piece;
		}
		ItemStack stack = slot(player);
		return com.jaymospowers.boxing.BoxingKit.isGauntlet(stack) ? stack : ItemStack.EMPTY;
	}

	/** The boxing piece on {@code player}'s off wrist, or empty (both sides). */
	public static ItemStack offFists(Player player) {
		return Wrists.get(player, Wrists.OFF);
	}

	/** What an empty-handed guard raises: the main hand's fist weapon, else the off wrist's piece, or empty (both sides). */
	public static ItemStack guardFists(Player player) {
		ItemStack main = fists(player);
		return main.isEmpty() ? offFists(player) : main;
	}

	/** What {@code player} fights with: the main hand's item, or with that hand empty the fist weapon they wear. */
	public static ItemStack main(Player player) {
		ItemStack main = player.getMainHandItem();
		return main.isEmpty() ? fists(player) : main;
	}

	/**
	 * Each tick: the worn fist weapons' numbers are on the player (the main hand's damage and speed only while that hand
	 * is empty, each wrist's armour always: a lone piece guards only its own arm), and their wear is sent to them.
	 */
	static void tick(ServerPlayer player) {
		Wrists.tick(player);
		ItemStack fists = fists(player), off = offFists(player);
		Map<Identifier, Holder<Attribute>> had = APPLIED.getOrDefault(player, Map.of());
		if (fists.isEmpty() && off.isEmpty() && had.isEmpty() && !SENT.containsKey(player)) {
			return;
		}
		Map<Identifier, Holder<Attribute>> now = new HashMap<>();
		boolean fighting = player.getMainHandItem().isEmpty();
		if (!fists.isEmpty()) {
			fists.forEachModifier(EquipmentSlot.MAINHAND, (attribute, modifier) -> {
				boolean blow = attribute.equals(Attributes.ATTACK_DAMAGE) || attribute.equals(Attributes.ATTACK_SPEED);
				if (!fighting && (blow || !attribute.equals(Attributes.ARMOR))) {
					return;
				}
				apply(player, attribute, modifier, "worn_fists/", now);
			});
		}
		if (!off.isEmpty()) {
			off.forEachModifier(EquipmentSlot.OFFHAND, (attribute, modifier) -> {
				if (attribute.equals(Attributes.ARMOR)) {
					apply(player, attribute, modifier, "worn_off_fist/", now);
				}
			});
		}
		had.forEach((id, attribute) -> {
			AttributeInstance instance = player.getAttribute(attribute);
			if (!now.containsKey(id) && instance != null) {
				instance.removeModifier(id);
			}
		});
		if (now.isEmpty()) {
			APPLIED.remove(player);
		} else {
			APPLIED.put(player, now);
		}
		ItemStack glove = slot(player);
		ItemStack sent = SENT.get(player);
		if (sent == null ? !glove.isEmpty() : !ItemStack.matches(sent, glove)) {
			if (sent != null) {
				// (it wore in place, or broke: the list is set again so it is saved and sent)
				Baubles.setWorn(player, new ArrayList<>(Baubles.worn(player)));
			}
			if (glove.isEmpty()) {
				SENT.remove(player);
			} else {
				SENT.put(player, glove.copy());
			}
		}
	}

	private static void apply(ServerPlayer player, Holder<Attribute> attribute, AttributeModifier modifier, String prefix,
		Map<Identifier, Holder<Attribute>> now) {
		AttributeInstance instance = player.getAttribute(attribute);
		if (instance == null) {
			return;
		}
		Identifier id = JaymosPowers.id(prefix + modifier.id().getNamespace() + "/" + modifier.id().getPath());
		AttributeModifier ours = new AttributeModifier(id, modifier.amount(), modifier.operation());
		if (!ours.equals(instance.getModifier(id))) {
			instance.addOrUpdateTransientModifier(ours);
		}
		now.put(id, attribute);
	}
}

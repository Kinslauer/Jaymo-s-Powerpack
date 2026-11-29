package com.jaymospowers.baubles;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.boxing.OffhandPunch;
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

	/** Modifiers a player's worn fist weapon has on them now. */
	private static final Map<ServerPlayer, Map<Identifier, Holder<Attribute>>> APPLIED = new WeakHashMap<>();
	/** A player's worn fist weapon as it was last synced to them. */
	private static final Map<ServerPlayer, ItemStack> SENT = new WeakHashMap<>();

	private HandPlace() {
	}

	// ---- the place ---------------------------------------------------------------------------------------------------

	/** What {@code player} has on their hands (server, and their own client; of others only what is seen). */
	public static ItemStack get(Player player) {
		ItemStack their = theirs.apply(player);
		if (!their.isEmpty()) {
			return their;
		}
		ItemStack own = slot(player);
		return own.isEmpty() ? WebShooters.stack(player) : own;
	}

	/** The bauble slot's stack (live on the server and the wearer's client; others' clients know only the item). */
	private static ItemStack slot(Player player) {
		List<ItemStack> saved = player.getAttached(Baubles.WORN);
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
		if (stack.isEmpty()) {
			return false;
		}
		if (theirsFits.test(stack)) {
			return theirsAllows.test(player, stack);
		}
		return Baubles.fits(SLOT, stack) && !(stack.is(WebShooters.SHOOTER) && SmokeVapour.active(player));
	}

	/** Whether what is on the hands won't come off (a clinging curse). */
	public static boolean locked(Player player) {
		return Bonds.clinging(get(player));
	}

	/** Puts {@code stack} on the hands in place of whatever is there, which is gone: move it first (empty: takes it off). */
	public static void set(ServerPlayer player, ItemStack stack) {
		// (always: a piece a shift-click emptied where it lay still has to be told off)
		theirsSet.accept(player, ItemStack.EMPTY);
		if (WebShooters.worn(player) != null) {
			WebShooters.takeOff(player);
		}
		boolean their = !stack.isEmpty() && theirsFits.test(stack);
		boolean shooter = !their && stack.is(WebShooters.SHOOTER);
		ItemStack keep = their || shooter ? ItemStack.EMPTY : stack;
		if (slot(player) != keep || !keep.isEmpty()) {
			List<ItemStack> worn = Baubles.worn(player);
			worn.set(SLOT, keep);
			Baubles.setWorn(player, worn);
		}
		if (their) {
			theirsSet.accept(player, stack);
		} else if (shooter) {
			WebShooters.putOn(player, stack);
		}
	}

	/** Puts one of {@code stack} on; what was there goes to the pack. False (nothing done) if it may not. */
	public static boolean swap(ServerPlayer player, ItemStack stack) {
		if (!fits(player, stack) || !clear(player)) {
			return false;
		}
		set(player, stack.copyWithCount(1));
		return true;
	}

	/** Takes what is on the hands off into the pack. False if it won't come off. */
	public static boolean clear(ServerPlayer player) {
		ItemStack was = get(player);
		if (was.isEmpty()) {
			return true;
		}
		if (Bonds.clinging(was)) {
			return false;
		}
		was = was.copy();
		set(player, ItemStack.EMPTY);
		player.getInventory().placeItemBackInInventory(was, Prediction.SERVER_ONLY);
		return true;
	}

	/**
	 * Players who wore several hand things before they shared a place: the one that shows stays, the rest go to the pack;
	 * gloves still in the wrist slot come over. Not while the panel is open, which holds the bauble slots.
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
					set(player, stack);
				} else {
					player.getInventory().placeItemBackInInventory(stack, Prediction.SERVER_ONLY);
				}
				worn = Baubles.worn(player);
			}
		}
		ItemStack glove = slot(player);
		boolean their = !theirs.apply(player).isEmpty();
		if (their && !glove.isEmpty()) {
			worn.set(SLOT, ItemStack.EMPTY);
			Baubles.setWorn(player, worn);
			player.getInventory().placeItemBackInInventory(glove, Prediction.SERVER_ONLY);
		}
		if ((their || !slot(player).isEmpty()) && WebShooters.worn(player) != null) {
			player.getInventory().placeItemBackInInventory(WebShooters.takeOff(player), Prediction.SERVER_ONLY);
		}
	}

	// ---- how it looks ------------------------------------------------------------------------------------------------

	/** Whether {@code player} hides what is on their hands (both sides). */
	public static boolean hidden(Player player) {
		return theirsHidden.test(player) || Baubles.hidden(player, SLOT);
	}

	/** Whether what is worn on the hands is under something else just now (a gauntlet held, webbed fists), so isn't drawn. */
	public static boolean covered(Player player) {
		return OffhandPunch.isGauntlet(player.getMainHandItem()) || OffhandPunch.isGauntlet(player.getOffhandItem())
			|| Boolean.TRUE.equals(player.getAttached(WebStrength.FISTS));
	}

	// ---- fist weapons worn -------------------------------------------------------------------------------------------

	/** The fist weapon on {@code player}'s hands, or empty (both sides). */
	public static ItemStack fists(Player player) {
		ItemStack stack = slot(player);
		return OffhandPunch.isGauntlet(stack) ? stack : ItemStack.EMPTY;
	}

	/** What {@code player} fights with: the main hand's item, or with that hand empty the fist weapon they wear. */
	public static ItemStack main(Player player) {
		ItemStack main = player.getMainHandItem();
		return main.isEmpty() ? fists(player) : main;
	}

	/**
	 * Each tick: the worn fist weapon's numbers are on the player (its damage and speed only while the main hand is empty,
	 * its armour always), and its wear is sent to them.
	 */
	static void tick(ServerPlayer player) {
		ItemStack fists = fists(player);
		Map<Identifier, Holder<Attribute>> had = APPLIED.getOrDefault(player, Map.of());
		if (fists.isEmpty() && had.isEmpty() && !SENT.containsKey(player)) {
			return;
		}
		Map<Identifier, Holder<Attribute>> now = new HashMap<>();
		boolean fighting = player.getMainHandItem().isEmpty();
		if (!fists.isEmpty()) {
			fists.forEachModifier(EquipmentSlot.MAINHAND, (attribute, modifier) -> {
				boolean blow = attribute.equals(Attributes.ATTACK_DAMAGE) || attribute.equals(Attributes.ATTACK_SPEED);
				AttributeInstance instance = player.getAttribute(attribute);
				if (instance == null || !fighting && (blow || !attribute.equals(Attributes.ARMOR))) {
					return;
				}
				Identifier id = JaymosPowers.id("worn_fists/" + modifier.id().getNamespace() + "/" + modifier.id().getPath());
				AttributeModifier ours = new AttributeModifier(id, modifier.amount(), modifier.operation());
				if (!ours.equals(instance.getModifier(id))) {
					instance.addOrUpdateTransientModifier(ours);
				}
				now.put(id, attribute);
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
		ItemStack sent = SENT.get(player);
		if (sent == null ? !fists.isEmpty() : !ItemStack.matches(sent, fists)) {
			if (sent != null) {
				// (it wore in place, or broke: the list is set again so it is saved and sent)
				Baubles.setWorn(player, new ArrayList<>(Baubles.worn(player)));
			}
			if (fists.isEmpty()) {
				SENT.remove(player);
			} else {
				SENT.put(player, fists.copy());
			}
		}
	}
}

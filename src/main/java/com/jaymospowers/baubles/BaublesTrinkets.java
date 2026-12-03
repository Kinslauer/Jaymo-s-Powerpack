package com.jaymospowers.baubles;

import com.jaymospowers.JaymosPowers;
import eu.pb4.trinkets.api.TrinketAttachment;
import eu.pb4.trinkets.api.TrinketInventory;
import eu.pb4.trinkets.api.TrinketsApi;
import java.util.List;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * (Andy, 2026-12-03: "move baubles onto Trinkets Updated") Where the bauble slots are kept: each of {@link Baubles#SLOTS}
 * is a one-wide slot of Trinkets Updated (MIT, Patbox's fork of Emi's Trinkets), named as other accessory mods name them,
 * so what is worn is saved, dropped and kept by Trinkets and seen by any mod that reads Trinkets (Spell Engine's spell
 * rings and quivers).
 * <p>
 * Everything else stays ours: {@link Baubles} is still the way in (what fits, bonuses, looks, the belt and the back), and
 * the worn panel is still the only screen. The slots' data ({@code data/trinkets/slots}) hides them from Trinkets' own
 * inventory UI, keeps them through death so {@link Baubles} drops them as before, and asks {@link Baubles#fits} what goes
 * in ({@link #PREDICATE}).
 * <p>
 * Trinkets sends a player's slots to everyone watching them, but not to the player themself unless the slot is shown in
 * their inventory, which ours are not. So the wearer's client gets {@link Baubles#WORN} as before, and {@link #mirror}
 * copies it into their own Trinkets slots there, for the mods that read Trinkets on the client.
 */
public final class BaublesTrinkets {
	/** The Trinkets slot ({@code group/slot}) each of {@link Baubles#SLOTS} is kept in, in the same order. */
	static final String[] IDS = {
		"chest/necklace", // amulet
		"hand/ring", "offhand/ring", // the two rings
		"legs/belt",
		"head/hat",
		"chest/cape", // the body piece: cloaks, the lantern pole, quivers
		"charm/trinket", // the charm (Spell Engine's charm slot has the same name, so the two are one)
		"hand/wrist", // bracelets (ours: Trinkets has no wrist)
		"feet/shoes",
		"chest/back", // one weapon or tool on the back
		"hand/glove", // the hands (HandPlace)
	};
	/** Trinkets' item tag for each slot ({@code trinkets:<group>/<slot>}): what other mods tag to fit it. */
	static final List<TagKey<Item>> TAGS = java.util.Arrays.stream(IDS)
		.map(id -> TagKey.create(Registries.ITEM, Identifier.fromNamespaceAndPath("trinkets", id))).toList();
	/** The slot predicate our slot data names: {@link Baubles#fits} for that slot. */
	static final Identifier PREDICATE = JaymosPowers.id("bauble");

	private BaublesTrinkets() {
	}

	static void init() {
		if (IDS.length != Baubles.SIZE) {
			throw new IllegalStateException("Each bauble slot needs a Trinkets slot");
		}
		TrinketsApi.registerTrinketPredicate(PREDICATE, (stack, ref, entity) -> {
			int slot = slot(ref.slotType().getId());
			return slot >= 0 && Baubles.fits(slot, stack);
		});
	}

	/** Which bauble slot a Trinkets slot id is, or -1. */
	static int slot(String id) {
		for (int i = 0; i < IDS.length; i++) {
			if (IDS[i].equals(id)) {
				return i;
			}
		}
		return -1;
	}

	/** The Trinkets slot holding bauble slot {@code slot} on {@code player}, or null before Trinkets' slot data has given it one. */
	private static @Nullable TrinketInventory inventory(Player player, int slot) {
		TrinketAttachment attachment = TrinketsApi.getAttachment(player);
		TrinketInventory inventory = attachment == null ? null : attachment.getInventory(IDS[slot]);
		return inventory != null && inventory.getContainerSize() > 0 ? inventory : null;
	}

	/** What {@code player} wears in bauble slot {@code slot}: the live stack Trinkets keeps, or empty. */
	static ItemStack get(Player player, int slot) {
		TrinketInventory inventory = inventory(player, slot);
		return inventory == null ? ItemStack.EMPTY : inventory.getItem(0);
	}

	/**
	 * Puts {@code stack} itself (not a copy) in bauble slot {@code slot}. False if the slot isn't there (Trinkets' data
	 * failed to load), when the caller must give the stack back.
	 */
	static boolean set(Player player, int slot, ItemStack stack) {
		TrinketInventory inventory = inventory(player, slot);
		if (inventory == null) {
			return false;
		}
		if (inventory.getItem(0) != stack) {
			inventory.setItem(0, stack);
		}
		inventory.setChanged();
		return true;
	}

	/**
	 * (Client, the local player) Copies the synced {@link Baubles#WORN} into their own Trinkets slots, only where it
	 * differs, so Spell Engine (and any mod reading Trinkets) sees on the wearer's client what is worn.
	 */
	public static void mirror(Player player) {
		List<ItemStack> worn = player.getAttached(Baubles.WORN);
		for (int i = 0; i < Baubles.SIZE; i++) {
			TrinketInventory inventory = inventory(player, i);
			if (inventory == null) {
				continue;
			}
			ItemStack want = worn != null && i < worn.size() ? worn.get(i) : ItemStack.EMPTY;
			if (!ItemStack.matches(inventory.getItem(0), want)) {
				inventory.setItem(0, want.copy());
			}
		}
	}
}

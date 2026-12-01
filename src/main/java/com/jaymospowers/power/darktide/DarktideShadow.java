package com.jaymospowers.power.darktide;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.nbt.TagParser;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * One shadow a Darktide user holds, as it is kept in {@link DarktideState.Save#shadows()}. Three ways of writing one are read:
 * <ul>
 * <li>a plain entity type id ({@code minecraft:zombie}), as shadows were kept before they had records;</li>
 * <li>a villager's whole saved data ({@code {...}}), the same;</li>
 * <li>a record, {@link #MARK} and then its tag: a key of its own, the kind, the villager's look if it was one, its kills
 * (its rank), the name it was given, its order and temper, and the gear it was handed.</li>
 * </ul>
 * Every new shadow is written as a record, and {@link #upgrade} rewrites the older two. A record is matched by its
 * {@link #key}, never by its text, since the text changes as it earns kills.
 */
final class DarktideShadow {
	static final String MARK = "~";
	/** Kills that raise a shadow one rank (ranks 1, 2 and 3). */
	static final int[] RANK_KILLS = {5, 15, 40};
	/** Orders: follow you; hold the spot it rose at; guard that spot (hold, and go for any monster near it). */
	static final int FOLLOW = 0, HOLD = 1, GUARD = 2, ORDERS = 3;
	/** Tempers: fight what you fight (what hurt you, what you hit, what you send it at); go for any monster near you; never fight. */
	static final int DEFEND = 0, FIERCE = 1, CALM = 2, TEMPERS = 3;
	static final int MAX_NAME = 24;

	final String key;
	final String type;
	/** A villager's whole saved data, to rise as the same villager; null for anything else. */
	final @Nullable String look;
	int kills;
	String name;
	int order;
	int temper;
	/** What it was handed, by slot (saved as item tags). */
	final Map<EquipmentSlot, Tag> gear = new EnumMap<>(EquipmentSlot.class);

	private DarktideShadow(String key, String type, @Nullable String look) {
		this.key = key;
		this.type = type;
		this.look = look;
		this.name = "";
	}

	/** A new shadow of {@code type} (an entity type id), or of a villager by its saved data. */
	static DarktideShadow fresh(String type, @Nullable String look) {
		return new DarktideShadow(UUID.randomUUID().toString().substring(0, 8), type, look);
	}

	/** The shadow {@code stored} is, in any of the three ways of writing one. */
	static DarktideShadow read(String stored) {
		if (stored.startsWith(MARK)) {
			try {
				CompoundTag tag = TagParser.parseCompoundFully(stored.substring(MARK.length()));
				String look = tag.getStringOr("look", "");
				DarktideShadow shadow = new DarktideShadow(tag.getStringOr("key", stored), tag.getStringOr("type", "minecraft:pig"),
					look.isEmpty() ? null : look);
				shadow.kills = Math.max(0, tag.getIntOr("kills", 0));
				shadow.name = tag.getStringOr("name", "");
				shadow.order = Math.floorMod(tag.getIntOr("order", FOLLOW), ORDERS);
				shadow.temper = Math.floorMod(tag.getIntOr("temper", DEFEND), TEMPERS);
				CompoundTag gear = tag.getCompoundOrEmpty("gear");
				for (EquipmentSlot slot : EquipmentSlot.values()) {
					Tag item = gear.get(slot.getSerializedName());
					if (item != null) {
						shadow.gear.put(slot, item);
					}
				}
				return shadow;
			} catch (Exception e) {
				// an unreadable record still stands for something, so it keeps its place
				return new DarktideShadow(stored, "minecraft:pig", null);
			}
		}
		if (stored.startsWith("{")) {
			String type;
			try {
				type = TagParser.parseCompoundFully(stored).getStringOr("id", "minecraft:villager");
			} catch (Exception e) {
				type = "minecraft:villager";
			}
			return new DarktideShadow(stored, type, stored);
		}
		return new DarktideShadow(stored, stored, null);
	}

	/** How it is kept: always as a record. */
	String write() {
		CompoundTag tag = new CompoundTag();
		tag.putString("key", this.key);
		tag.putString("type", this.type);
		if (this.look != null) {
			tag.putString("look", this.look);
		}
		if (this.kills > 0) {
			tag.putInt("kills", this.kills);
		}
		if (!this.name.isEmpty()) {
			tag.putString("name", this.name);
		}
		if (this.order != FOLLOW) {
			tag.putInt("order", this.order);
		}
		if (this.temper != DEFEND) {
			tag.putInt("temper", this.temper);
		}
		if (!this.gear.isEmpty()) {
			CompoundTag gear = new CompoundTag();
			this.gear.forEach((slot, item) -> gear.put(slot.getSerializedName(), item));
			tag.put("gear", gear);
		}
		return MARK + tag;
	}

	/** 0 to 3, from its kills. */
	int rank() {
		int rank = 0;
		while (rank < RANK_KILLS.length && this.kills >= RANK_KILLS[rank]) {
			rank++;
		}
		return rank;
	}

	/** The gear it was handed, as items. */
	Map<EquipmentSlot, ItemStack> items(HolderLookup.Provider registries) {
		Map<EquipmentSlot, ItemStack> out = new EnumMap<>(EquipmentSlot.class);
		this.gear.forEach((slot, item) -> ItemStack.OPTIONAL_CODEC.parse(registries.createSerializationContext(NbtOps.INSTANCE), item).result()
			.filter(stack -> !stack.isEmpty()).ifPresent(stack -> out.put(slot, stack)));
		return out;
	}

	/** Keeps {@code stack} as what it holds in {@code slot} (nothing: the slot is let go). */
	void hold(EquipmentSlot slot, ItemStack stack, HolderLookup.Provider registries) {
		if (stack.isEmpty()) {
			this.gear.remove(slot);
			return;
		}
		ItemStack.OPTIONAL_CODEC.encodeStart(registries.createSerializationContext(NbtOps.INSTANCE), stack).result()
			.ifPresent(tag -> this.gear.put(slot, tag));
	}

	// ---- lists of stored shadows --------------------------------------------------------------------------------------

	/** Where the shadow with {@code key} is in {@code stored}, or -1. */
	static int find(List<String> stored, String key) {
		for (int i = 0; i < stored.size(); i++) {
			if (read(stored.get(i)).key.equals(key)) {
				return i;
			}
		}
		return -1;
	}

	/** The newest held shadow of {@code type} taken out of {@code stored}, or null if none is. */
	static @Nullable String removeType(List<String> stored, String type) {
		for (int i = stored.size() - 1; i >= 0; i--) {
			if (read(stored.get(i)).type.equals(type)) {
				return stored.remove(i);
			}
		}
		return null;
	}

	static boolean hasType(List<String> stored, String type) {
		for (String s : stored) {
			if (read(s).type.equals(type)) {
				return true;
			}
		}
		return false;
	}

	/** {@code stored} with every shadow written as a record (the same list back if none needed it). */
	static List<String> upgrade(List<String> stored) {
		boolean old = false;
		for (String s : stored) {
			old |= !s.startsWith(MARK);
		}
		if (!old) {
			return stored;
		}
		List<String> out = new ArrayList<>();
		for (String s : stored) {
			if (s.startsWith(MARK)) {
				out.add(s);
			} else {
				DarktideShadow shadow = read(s);
				out.add(fresh(shadow.type, shadow.look).write());
			}
		}
		return out;
	}
}

package com.jaymoskingdoms;

import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.ARGB;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.DyedItemColor;
import org.jspecify.annotations.Nullable;

/**
 * Epic Knights (mod id {@value #MOD}: "Epic Knights: Shields, Armor and Weapons", all rights reserved; nothing of it is
 * copied here) dresses each faction's people when it's loaded: kingdoms' guards in plate with their realm's colours on
 * the surcoat and shield, archers in quilted gambesons of that colour, kings in gothic plate under a crowned armet with a
 * mantle, fiefdoms in Norman mail and crusader harness, barbarians in rusted mail and lamellar with clubs and maces, the
 * chief under a horned helm. Everything is found by registry id when a folk is outfitted, so there's no dependency; a
 * piece that's missing (the mod absent, or an id renamed in a later build) is skipped and the role's vanilla gear stays.
 * <p>
 * How Epic Knights decorates armour (read from its 26.1.2 build): a surcoat is a banner's {@code base_color} and
 * {@code banner_patterns} components on the chestplate (its heraldry recipe), as on a shield; dyeable cloth (gambeson,
 * coif, crusader tabard) uses {@code dyed_color}; plumes, crowns, mantles and horns are entries
 * ({@code {name: "magistuarmory:<decoration>", dyeable, color}}) in the {@code Items} list of its
 * {@code magistuarmory:armor_decoration} component (custom data) on the helmet.
 * <p>
 * Desert and badlands realms ({@link Climate#arid}) wear Epic Knights: Slavic Armory's eastern harness instead when
 * that add-on ({@value #SLAVIC}) is loaded too, and every surcoat and shield bears the realm's arms from {@link Outfits}.
 */
public final class KnightsCompat {
	/** Epic Knights' mod id (and item namespace). */
	public static final String MOD = "magistuarmory";
	static final boolean LOADED = FabricLoader.getInstance().isModLoaded(MOD);
	/**
	 * Epic Knights: Slavic Armory's mod id and item namespace (all rights reserved; nothing of it copied, its items named
	 * by id only). Epic Knights ships in the pack. Slavic Armory still awaits a compatible build.
	 */
	public static final String SLAVIC = "slavicarmory";
	static final boolean SLAVIC_LOADED = FabricLoader.getInstance().isModLoaded(SLAVIC);

	/** Barbarians: chance of each piece of rough gear (else their furs stay), and of a round shield. */
	static final float BARBARIAN_HELM_CHANCE = 0.6F, BARBARIAN_ARMOUR_CHANCE = 0.7F, BARBARIAN_SHIELD_CHANCE = 0.3F;

	private static final Identifier DECORATION_COMPONENT = Identifier.fromNamespaceAndPath(MOD, "armor_decoration");

	/**
	 * One slot of a loadout: the first id that exists (or, {@code random}, any of them); whether it's dyed in the
	 * faction's colour ({@code dyed}) or wears its heraldry ({@code heraldry}, chests and shields); its decorations
	 * (helmets); and the chance it's worn at all.
	 */
	private record Piece(EquipmentSlot slot, List<String> ids, boolean random, boolean dyed, boolean heraldry, List<Decoration> decorations,
		float chance) {
	}

	/**
	 * A helmet decoration: its Epic Knights name, and its colour ({@link #FACTION_COLOUR} for the faction's; every
	 * decoration used here is a dyeable one).
	 */
	private record Decoration(String name, int color) {
	}

	/** A decoration in the faction's colour. */
	private static final int FACTION_COLOUR = -1;
	/** The chief's horns: old bone. */
	static final int HORN_COLOUR = 0xFFE3D8BC;

	/** Loadouts by faction type and role. */
	private static final Map<FactionType, Map<Integer, List<Piece>>> LOADOUTS = new HashMap<>();
	/**
	 * Arid realms' loadouts (desert and badlands seats, {@link Climate#arid}) when Epic Knights: Slavic Armory is loaded
	 * too: its eastern harness (Byzantine and steppe lamellar, scale, yushman and bahteretz, spired and gilded helmets,
	 * kaftans), with Epic Knights' pieces as the fallback for a slot. Ids written {@code namespace:path}.
	 */
	private static final Map<FactionType, Map<Integer, List<Piece>>> ARID_LOADOUTS = new HashMap<>();

	static {
		// a kingdom: knights in plate under their realm's colours
		loadout(FactionType.KINGDOM, Folk.GUARD,
			helm("bascinet", "sallet"),
			chest(true, "platemail_chestplate", "chainmail_chestplate"),
			piece(EquipmentSlot.LEGS, "platemail_leggings", "chainmail_leggings"),
			piece(EquipmentSlot.FEET, "platemail_boots", "chainmail_boots"),
			piece(EquipmentSlot.MAINHAND, "steel_bastardsword", "iron_bastardsword"),
			shield("steel_heatershield", "iron_heatershield"));
		loadout(FactionType.KINGDOM, Folk.ARCHER,
			helm("kettlehat"),
			dyed(EquipmentSlot.CHEST, "gambeson_chestplate"),
			dyed(EquipmentSlot.LEGS, "pantyhose"),
			dyed(EquipmentSlot.FEET, "gambeson_boots"),
			piece(EquipmentSlot.MAINHAND, "longbow"));
		List<Piece> king = List.of(
			helm("armet", List.of(new Decoration("torse_and_mantle", FACTION_COLOUR), new Decoration("crown", FACTION_COLOUR))),
			chest(true, "gothic_chestplate", "knight_chestplate"),
			piece(EquipmentSlot.LEGS, "gothic_leggings", "knight_leggings"),
			piece(EquipmentSlot.FEET, "gothic_boots", "knight_boots"),
			piece(EquipmentSlot.MAINHAND, "netherite_claymore", "noble_sword"));
		loadout(FactionType.KINGDOM, Folk.KING, king);
		loadout(FactionType.FIEFDOM, Folk.KING, king);
		loadout(FactionType.KINGDOM, Folk.LORD,
			helm("grand_bascinet", List.of(new Decoration("big_plume", FACTION_COLOUR))),
			chest(true, "maximilian_chestplate", "knight_chestplate"),
			piece(EquipmentSlot.LEGS, "maximilian_leggings", "knight_leggings"),
			piece(EquipmentSlot.FEET, "maximilian_boots", "knight_boots"),
			piece(EquipmentSlot.MAINHAND, "diamond_bastardsword"),
			shield("diamond_kiteshield"));
		// a fiefdom: older harness, Norman mail and kite shields, in its overlord's colours
		loadout(FactionType.FIEFDOM, Folk.GUARD,
			helm("norman_helmet", "chainmail_helmet"),
			chest(true, "chainmail_chestplate"),
			piece(EquipmentSlot.LEGS, "chainmail_leggings"),
			piece(EquipmentSlot.FEET, "chainmail_boots"),
			piece(EquipmentSlot.MAINHAND, "iron_morgenstern", "iron_shortsword"),
			shield("iron_kiteshield"));
		loadout(FactionType.FIEFDOM, Folk.ARCHER,
			new Piece(EquipmentSlot.HEAD, List.of("coif"), false, true, false, List.of(), 1.0F),
			dyed(EquipmentSlot.CHEST, "gambeson_chestplate"),
			dyed(EquipmentSlot.LEGS, "pantyhose"),
			dyed(EquipmentSlot.FEET, "gambeson_boots"),
			piece(EquipmentSlot.MAINHAND, "longbow"));
		loadout(FactionType.FIEFDOM, Folk.LORD,
			helm("greathelm", List.of(new Decoration("two_plumes", FACTION_COLOUR))),
			dyed(EquipmentSlot.CHEST, "crusader_chestplate"),
			piece(EquipmentSlot.LEGS, "crusader_leggings"),
			dyed(EquipmentSlot.FEET, "crusader_boots"),
			piece(EquipmentSlot.MAINHAND, "steel_bastardsword"),
			shield("steel_heatershield"));
		// barbarians: whatever they could scavenge, rusted and rough
		loadout(FactionType.BARBARIAN, Folk.BARBARIAN,
			new Piece(EquipmentSlot.HEAD, List.of("rustedkettlehat", "rustednorman_helmet", "rustedbarbute", "rustedchainmail_helmet"), true, false, false,
				List.of(), BARBARIAN_HELM_CHANCE),
			new Piece(EquipmentSlot.CHEST, List.of("rustedchainmail_chestplate", "rustedhalfarmor_chestplate", "lamellar_chestplate"), true, false, false,
				List.of(), BARBARIAN_ARMOUR_CHANCE),
			new Piece(EquipmentSlot.LEGS, List.of("rustedchainmail_leggings"), false, false, false, List.of(), BARBARIAN_ARMOUR_CHANCE),
			new Piece(EquipmentSlot.FEET, List.of("rustedchainmail_boots", "lamellar_boots"), true, false, false, List.of(), BARBARIAN_ARMOUR_CHANCE),
			new Piece(EquipmentSlot.MAINHAND, List.of("club", "barbedclub", "rusted_heavymace", "rusted_bastardsword", "stone_morgenstern",
				"iron_chainmorgenstern"), true, false, false, List.of(), 1.0F),
			new Piece(EquipmentSlot.OFFHAND, List.of("wood_roundshield"), false, false, false, List.of(), BARBARIAN_SHIELD_CHANCE));
		// the chief: a horned helm, lamellar, a great axe (his war-painted leggings stay)
		loadout(FactionType.BARBARIAN, Folk.CHIEF,
			helm("rustedgreathelm", List.of(new Decoration("viking_horns", HORN_COLOUR))),
			piece(EquipmentSlot.CHEST, "lamellar_chestplate"),
			piece(EquipmentSlot.FEET, "lamellar_boots"),
			piece(EquipmentSlot.MAINHAND, "diamond_lochaberaxe", "iron_lochaberaxe"));

		// the desert's realms, in Slavic Armory's eastern harness (ids read from its 1.21.1 build, 2.3)
		arid(FactionType.KINGDOM, Folk.GUARD,
			helm(SLAVIC + ":erikhonka", SLAVIC + ":bulgar_helmet", "bascinet"),
			chest(true, SLAVIC + ":bahteretz_chestplate", SLAVIC + ":byzantine_lamellar_chestplate", "platemail_chestplate"),
			piece(EquipmentSlot.LEGS, SLAVIC + ":rus_chainmail_leggings", "chainmail_leggings"),
			piece(EquipmentSlot.FEET, SLAVIC + ":bahteretz_boots", SLAVIC + ":byzantine_lamellar_boots", "platemail_boots"),
			piece(EquipmentSlot.MAINHAND, SLAVIC + ":steel_rus_sword", "steel_bastardsword"),
			shield("steel_heatershield", "iron_heatershield"));
		arid(FactionType.KINGDOM, Folk.ARCHER,
			helm(SLAVIC + ":eastern_kettlehat", "kettlehat"),
			dyed(EquipmentSlot.CHEST, SLAVIC + ":kaftan", "gambeson_chestplate"),
			dyed(EquipmentSlot.LEGS, "pantyhose"),
			dyed(EquipmentSlot.FEET, SLAVIC + ":kaftan_boots", "gambeson_boots"),
			piece(EquipmentSlot.MAINHAND, "longbow"));
		List<Piece> aridKing = List.of(
			helm(SLAVIC + ":gilded_shater_helmet", SLAVIC + ":gilded_erikhonka", "armet"),
			chest(true, SLAVIC + ":gilded_yushman_chestplate", SLAVIC + ":gilded_byzantine_scale_chestplate", "gothic_chestplate"),
			piece(EquipmentSlot.LEGS, SLAVIC + ":rus_chainmail_leggings", "gothic_leggings"),
			piece(EquipmentSlot.FEET, SLAVIC + ":gilded_byzantine_scale_boots", SLAVIC + ":gilded_rus_scale_boots", "gothic_boots"),
			piece(EquipmentSlot.MAINHAND, SLAVIC + ":steel_rus_sword", "netherite_claymore", "noble_sword"));
		arid(FactionType.KINGDOM, Folk.KING, aridKing);
		arid(FactionType.FIEFDOM, Folk.KING, aridKing);
		arid(FactionType.KINGDOM, Folk.LORD,
			helm(SLAVIC + ":gilded_erikhonka", SLAVIC + ":gilded_eastern_kettlehat", "grand_bascinet"),
			chest(true, SLAVIC + ":gilded_bahteretz_chestplate", SLAVIC + ":gilded_lamellar_mail_chestplate", "maximilian_chestplate"),
			piece(EquipmentSlot.LEGS, SLAVIC + ":rus_chainmail_leggings", "maximilian_leggings"),
			piece(EquipmentSlot.FEET, SLAVIC + ":gilded_byzantine_lamellar_boots", "maximilian_boots"),
			piece(EquipmentSlot.MAINHAND, SLAVIC + ":steel_bardiche", "diamond_bastardsword"),
			shield("diamond_kiteshield"));
		arid(FactionType.FIEFDOM, Folk.GUARD,
			helm(SLAVIC + ":bulgar_helmet", SLAVIC + ":eastern_kettlehat", "norman_helmet"),
			chest(true, SLAVIC + ":byzantine_scale_chestplate", SLAVIC + ":lamellar_mail_chestplate", "chainmail_chestplate"),
			piece(EquipmentSlot.LEGS, SLAVIC + ":rus_chainmail_leggings", "chainmail_leggings"),
			piece(EquipmentSlot.FEET, SLAVIC + ":byzantine_scale_boots", SLAVIC + ":lamellar_mail_boots", "chainmail_boots"),
			piece(EquipmentSlot.MAINHAND, SLAVIC + ":steel_rogatina", "iron_morgenstern"),
			shield("iron_kiteshield"));
		arid(FactionType.FIEFDOM, Folk.ARCHER,
			helm(SLAVIC + ":shapka", SLAVIC + ":eastern_kettlehat", "kettlehat"),
			dyed(EquipmentSlot.CHEST, SLAVIC + ":kaftan", "gambeson_chestplate"),
			dyed(EquipmentSlot.LEGS, "pantyhose"),
			dyed(EquipmentSlot.FEET, SLAVIC + ":kaftan_boots", "gambeson_boots"),
			piece(EquipmentSlot.MAINHAND, "longbow"));
		arid(FactionType.FIEFDOM, Folk.LORD,
			helm(SLAVIC + ":gilded_tagancha_helmet", SLAVIC + ":tagancha_helmet", "greathelm"),
			chest(true, SLAVIC + ":gilded_rus_scale_chestplate", SLAVIC + ":rus_scale_chestplate", "crusader_chestplate"),
			piece(EquipmentSlot.LEGS, SLAVIC + ":rus_chainmail_leggings", "crusader_leggings"),
			piece(EquipmentSlot.FEET, SLAVIC + ":gilded_rus_scale_boots", SLAVIC + ":rus_scale_boots", "crusader_boots"),
			piece(EquipmentSlot.MAINHAND, SLAVIC + ":steel_winged_rogatina", "steel_bastardsword"),
			shield("steel_heatershield"));
	}

	private KnightsCompat() {
	}

	/** Whether Epic Knights is loaded. */
	public static boolean loaded() {
		return LOADED;
	}

	/**
	 * Dresses {@code folk} (already in its role's vanilla gear) from Epic Knights, if it's loaded and has a loadout for
	 * the faction's type and the folk's role. Called by {@link Folk#setup} after the role's outfit.
	 */
	public static void dress(Folk folk, Faction faction, Climate climate) {
		if (!LOADED || climate == Climate.CHERRY && folk.role() == Folk.GUARD) {
			// (0.7.250) the Blossom land's guards keep their ronin harness ({@link Outfits})
			return;
		}
		List<Piece> loadout = SLAVIC_LOADED && climate.arid() ? ARID_LOADOUTS.getOrDefault(faction.type(), Map.of()).get(folk.role()) : null;
		if (loadout == null) {
			loadout = LOADOUTS.getOrDefault(faction.type(), Map.of()).get(folk.role());
		}
		if (loadout == null) {
			return;
		}
		MinecraftServer server = folk.level().getServer();
		Outfits.Heraldry arms = Outfits.heraldry(faction, server);
		DyeColor color = arms.field();
		RandomSource random = folk.getRandom();
		for (Piece piece : loadout) {
			try {
				if (piece.chance() < 1.0F && random.nextFloat() >= piece.chance()) {
					continue;
				}
				ItemStack stack = make(folk, arms, piece, color, random);
				if (stack != null) {
					folk.setItemSlot(piece.slot(), stack);
				}
			} catch (RuntimeException e) {
				// a renamed or reworked item in a later build: keep the vanilla piece
				JaymosKingdoms.LOGGER.debug("Epic Knights piece {} skipped", piece.ids(), e);
			}
		}
	}

	/** The piece's item, dyed and decorated, or null if none of its ids exists. */
	private static @Nullable ItemStack make(Folk folk, Outfits.Heraldry arms, Piece piece, DyeColor color, RandomSource random) {
		List<Item> found = new ArrayList<>();
		for (String id : piece.ids()) {
			Item item = item(id);
			if (item != null) {
				found.add(item);
				if (!piece.random()) {
					break;
				}
			}
		}
		if (found.isEmpty()) {
			return null;
		}
		ItemStack stack = new ItemStack(found.get(piece.random() ? random.nextInt(found.size()) : 0));
		int rgb = color.getTextureDiffuseColor() & 0xFFFFFF;
		if (piece.dyed()) {
			stack.set(DataComponents.DYED_COLOR, new DyedItemColor(rgb));
		}
		if (piece.heraldry()) {
			// the realm's arms ({@link Outfits}), as Epic Knights' heraldry recipe puts a banner on a surcoat or shield
			surcoat(stack, folk.level().registryAccess(), arms);
		}
		if (!piece.decorations().isEmpty()) {
			decorate(stack, piece.decorations(), ARGB.opaque(rgb));
		}
		return stack;
	}

	/** One of Epic Knights' pieces, or empty where it (or the mod) isn't there. */
	static ItemStack stack(String id) {
		Item item = item(id);
		return item == null ? ItemStack.EMPTY : new ItemStack(item);
	}

	/** {@code stack} is one of Epic Knights'. */
	static boolean is(ItemStack stack) {
		return !stack.isEmpty() && BuiltInRegistries.ITEM.getKey(stack.getItem()).getNamespace().equals(MOD);
	}

	/** {@code chest} (or a shield) with the realm's {@code arms} on it, as Epic Knights' heraldry recipe puts a banner on one. */
	static ItemStack surcoat(ItemStack chest, RegistryAccess access, Outfits.Heraldry arms) {
		chest.set(DataComponents.BASE_COLOR, arms.field());
		chest.set(DataComponents.BANNER_PATTERNS, Outfits.layers(access, arms));
		return chest;
	}

	/** {@code helm} with Epic Knights' {@code decorations} on it in {@code rgb}. */
	static ItemStack decorated(ItemStack helm, int rgb, String... decorations) {
		List<Decoration> on = new ArrayList<>();
		for (String name : decorations) {
			on.add(new Decoration(name, FACTION_COLOUR));
		}
		decorate(helm, on, ARGB.opaque(rgb));
		return helm;
	}

	/** An Epic Knights item by id (or another mod's, written {@code namespace:path}), or null if it isn't registered. */
	static @Nullable Item item(String id) {
		int colon = id.indexOf(':');
		Identifier key = colon < 0 ? Identifier.fromNamespaceAndPath(MOD, id) : Identifier.fromNamespaceAndPath(id.substring(0, colon), id.substring(colon + 1));
		if (!BuiltInRegistries.ITEM.containsKey(key)) {
			return null;
		}
		Item item = BuiltInRegistries.ITEM.getValue(key);
		return item == null || item == Items.AIR ? null : item;
	}

	/** Puts decorations on a helmet through Epic Knights' decoration component; skipped if it isn't (or no longer is) custom data. */
	@SuppressWarnings("unchecked")
	private static void decorate(ItemStack helmet, List<Decoration> decorations, int argb) {
		DataComponentType<?> type = BuiltInRegistries.DATA_COMPONENT_TYPE.getValue(DECORATION_COMPONENT);
		if (type == null) {
			return;
		}
		ListTag items = new ListTag();
		for (Decoration decoration : decorations) {
			CompoundTag entry = new CompoundTag();
			entry.putString("name", MOD + ":" + decoration.name());
			entry.putBoolean("dyeable", true);
			entry.putInt("color", decoration.color() == FACTION_COLOUR ? argb : decoration.color());
			items.add(entry);
		}
		CompoundTag tag = new CompoundTag();
		tag.put("Items", items);
		CustomData value = CustomData.of(tag);
		Codec<Object> codec = (Codec<Object>) type.codec();
		try {
			if (codec == null || codec.encodeStart(NbtOps.INSTANCE, value).isError()) {
				return;
			}
		} catch (ClassCastException e) {
			return;
		}
		helmet.set((DataComponentType<Object>) type, value);
	}

	private static void loadout(FactionType type, int role, Piece... pieces) {
		loadout(type, role, List.of(pieces));
	}

	private static void loadout(FactionType type, int role, List<Piece> pieces) {
		LOADOUTS.computeIfAbsent(type, t -> new HashMap<>()).put(role, pieces);
	}

	private static void arid(FactionType type, int role, Piece... pieces) {
		arid(type, role, List.of(pieces));
	}

	private static void arid(FactionType type, int role, List<Piece> pieces) {
		ARID_LOADOUTS.computeIfAbsent(type, t -> new HashMap<>()).put(role, pieces);
	}

	private static Piece piece(EquipmentSlot slot, String... ids) {
		return new Piece(slot, List.of(ids), false, false, false, List.of(), 1.0F);
	}

	private static Piece dyed(EquipmentSlot slot, String... ids) {
		return new Piece(slot, List.of(ids), false, true, false, List.of(), 1.0F);
	}

	private static Piece chest(boolean heraldry, String... ids) {
		return new Piece(EquipmentSlot.CHEST, List.of(ids), false, false, heraldry, List.of(), 1.0F);
	}

	private static Piece shield(String... ids) {
		return new Piece(EquipmentSlot.OFFHAND, List.of(ids), false, false, true, List.of(), 1.0F);
	}

	private static Piece helm(String... ids) {
		return new Piece(EquipmentSlot.HEAD, List.of(ids), false, false, false, List.of(), 1.0F);
	}

	private static Piece helm(String id, List<Decoration> decorations) {
		return new Piece(EquipmentSlot.HEAD, List.of(id), false, false, false, decorations, 1.0F);
	}
}

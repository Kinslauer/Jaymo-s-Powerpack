package com.jaymospowers.armory;

import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.Container;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jspecify.annotations.Nullable;

/**
 * (Andy, 2026-11-20: "please remove this armor set") Knight Armor and Weapons' armour (the Knight Helmet, Chestplate,
 * Leggings and Boots) is out of the pack; its weapons stay (forged at the Smithing Anvil, {@code KnightArmorForging}).
 * The mod is linked untouched, so its items are still registered (old saves load, and its client code expects them):
 * <ul>
 * <li>none of the four is in a creative tab (the mod's tab shows its long sword instead of the helmet,
 * {@code mixin/RetiredKnightTabIconMixin}), the search tab or JEI ({@code client/jei/RetiredGearJei}); their
 * grid recipes were already switched off in data ({@code data/knightarmorweapons/recipe});</li>
 * <li>a piece that's still somewhere becomes the iron piece for the same slot, keeping its wear (as a share of its
 * durability), enchantments, name and trim: in a player's inventory, armour slots and ender chest, in any container a
 * player opens, worn or held by any mob or villager when it loads or comes near a player, and lying on the ground.</li>
 * </ul>
 *
 * <p>Andy, 2026-12-29: "remove all diamond swords everywhere", then "remove those blades too". Every diamond blade in the pack
 * ({@link #BLADES}: swords, daggers and glaives, vanilla's, ours and other mods') goes the same way: out of the creative tabs and
 * JEI, and one that's still somewhere becomes the iron one of its kind. Loot and trades were already kept clear of diamond gear
 * ({@code tinkering/smithing/NoDiamondGear}); no recipe makes one ({@code tinkering/Uncraftable}), and what was smithed from one
 * (the netherite blades, the Sealing Sword, the Bloomreaver) starts from the iron one instead.
 */
public final class RetiredGear {
	/** Knight Armor and Weapons' mod id (and item namespace). */
	public static final String MOD = "knightarmorweapons";
	static final boolean LOADED = FabricLoader.getInstance().isModLoaded(MOD);

	/** The retired Knight pieces (by path in the mod's namespace) and what each becomes. */
	private static final Map<String, Item> KNIGHT = Map.of("knight_helmet", Items.IRON_HELMET, "knight_chestplate", Items.IRON_CHESTPLATE,
		"knight_leggings", Items.IRON_LEGGINGS, "knight_boots", Items.IRON_BOOTS);

	/**
	 * What a diamond blade is called: {@code diamond_katana}, or WeaponMod's {@code katana.diamond}. Diamond spears, axes, maces,
	 * scythes, tools and the kitchen's knife aren't blades to fight with, and Sora's Dagger keeps its diamond stage.
	 */
	private static final Pattern BLADES = Pattern.compile("diamond_(\\w*sword|katana|katana_blade|tachi|odachi|wakizashi|ninjato|jian|dao|dadao|sai"
		+ "|scimitar|saber|rapier|claymore|machete|cleaver|skewer|estoc|katzbalger|stylet|zweihander|dagger|glaive|naginata)|(katana|knife)\\.diamond");

	/** Every retired item and what it becomes; filled the first time it's asked for, when every mod's items are in. */
	private static @Nullable Map<Item, Item> replaced;

	/** The mod's creative tab, whose icon was the Knight Helmet, and the piece shown on it instead. */
	static final Identifier TAB = Identifier.fromNamespaceAndPath(MOD, "knight_armor_weapons_tab");
	static final Identifier TAB_ICON = Identifier.fromNamespaceAndPath(MOD, "knight_long_sword");
	private static @Nullable ItemStack tabIcon;

	/** How often (ticks) players' inventories, open containers and nearby mobs are looked over. */
	static final int SWEEP_TICKS = 40;
	/** How far (blocks) from a player mobs are looked over. */
	static final double SWEEP_RANGE = 48.0;

	private RetiredGear() {
	}

	public static void init() {
		CreativeModeTabEvents.MODIFY_OUTPUT_ALL.register((tab, output) -> {
			output.getDisplayStacks().removeIf(RetiredGear::retired);
			output.getSearchTabStacks().removeIf(RetiredGear::retired);
		});
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity instanceof LivingEntity living) {
				replaceWorn(living);
			} else if (entity instanceof ItemEntity item) {
				ItemStack instead = replacement(item.getItem());
				if (instead != null) {
					item.setItem(instead);
				}
			} else if (entity instanceof ItemFrame frame) {
				ItemStack instead = replacement(frame.getItem());
				if (instead != null) {
					frame.setItem(instead, false);
				}
			}
		});
		ServerTickEvents.END_SERVER_TICK.register(RetiredGear::sweep);
	}

	/** The icon {@code tab} shows instead of its own (the long sword on the mod's tab), or null to keep its own. */
	public static @Nullable ItemStack tabIcon(CreativeModeTab tab) {
		if (!LOADED || !TAB.equals(BuiltInRegistries.CREATIVE_MODE_TAB.getKey(tab))) {
			return null;
		}
		if (tabIcon == null) {
			tabIcon = BuiltInRegistries.ITEM.getOptional(TAB_ICON).map(ItemStack::new).orElse(null);
		}
		return tabIcon;
	}

	/** Whether {@code stack} is one of the retired Knight armour pieces, or a diamond blade. */
	public static boolean retired(ItemStack stack) {
		return !stack.isEmpty() && retired(stack.getItem());
	}

	public static boolean retired(Item item) {
		return replaced().containsKey(item);
	}

	/** Every retired item and what it becomes. */
	public static Map<Item, Item> replaced() {
		Map<Item, Item> all = replaced;
		if (all == null) {
			all = new IdentityHashMap<>();
			for (Item item : BuiltInRegistries.ITEM) {
				Identifier id = BuiltInRegistries.ITEM.getKey(item);
				if (LOADED && id.getNamespace().equals(MOD) && KNIGHT.containsKey(id.getPath())) {
					all.put(item, KNIGHT.get(id.getPath()));
				} else if (BLADES.matcher(id.getPath()).matches()) {
					// the saw sword's plain one has no metal in its name
					all.put(item, kin(id, "iron").or(() -> kin(id, "")).orElse(Items.IRON_SWORD));
				}
			}
			replaced = all;
		}
		return all;
	}

	private static Optional<Item> kin(Identifier id, String metal) {
		String path = metal.isEmpty() ? id.getPath().replaceFirst("diamond_|\\.diamond", "") : id.getPath().replaceFirst("diamond", metal);
		return BuiltInRegistries.ITEM.getOptional(Identifier.fromNamespaceAndPath(id.getNamespace(), path));
	}

	/** The iron piece {@code stack} becomes, or null if it isn't a retired piece. */
	public static @Nullable ItemStack replacement(ItemStack stack) {
		Item instead = stack.isEmpty() ? null : replaced().get(stack.getItem());
		return instead == null ? null : become(stack, instead);
	}

	/** {@code stack} as {@code instead}: its components carried over, its wear kept as a share of the new piece's durability. */
	public static ItemStack become(ItemStack stack, Item instead) {
		int oldMax = stack.getMaxDamage(), oldDamage = stack.getDamageValue();
		ItemStack out = stack.transmuteCopy(instead);
		int newMax = out.getMaxDamage();
		if (newMax > 0) {
			// never so worn that the next blow must break it, unless it was already
			int most = oldDamage >= oldMax - 1 ? newMax : newMax - 1;
			out.setDamageValue(oldMax > 0 && oldDamage > 0 ? Mth.clamp(Math.round((float) oldDamage / oldMax * newMax), 1, most) : 0);
		}
		return out;
	}

	/** Swaps any retired piece {@code living} wears or holds. */
	static void replaceWorn(LivingEntity living) {
		for (EquipmentSlot slot : EquipmentSlot.VALUES) {
			ItemStack instead = replacement(living.getItemBySlot(slot));
			if (instead != null) {
				living.setItemSlot(slot, instead);
			}
		}
	}

	/** Swaps any retired piece in {@code container}. */
	static void replaceIn(Container container) {
		for (int i = 0; i < container.getContainerSize(); i++) {
			ItemStack instead = replacement(container.getItem(i));
			if (instead != null) {
				container.setItem(i, instead);
			}
		}
	}

	private static void sweep(MinecraftServer server) {
		if (server.getTickCount() % SWEEP_TICKS != 0) {
			return;
		}
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			replaceIn(player.getInventory());
			replaceWorn(player);
			replaceIn(player.getEnderChestInventory());
			// whatever container the player has open (a chest, a barrel, a villager's or a horse's inventory)
			if (player.containerMenu != player.inventoryMenu) {
				for (Slot slot : player.containerMenu.slots) {
					ItemStack instead = replacement(slot.getItem());
					if (instead != null) {
						slot.set(instead);
					}
				}
			}
			ItemStack carried = replacement(player.containerMenu.getCarried());
			if (carried != null) {
				player.containerMenu.setCarried(carried);
			}
			for (LivingEntity living : player.level().getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(SWEEP_RANGE),
				living -> living != player)) {
				replaceWorn(living);
			}
		}
	}
}

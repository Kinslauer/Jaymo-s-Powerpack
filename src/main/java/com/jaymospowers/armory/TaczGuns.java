package com.jaymospowers.armory;

import com.jaymospowers.JaymosPowers;
import java.lang.reflect.Method;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.resource.v1.ResourceLoader;
import net.fabricmc.fabric.api.resource.v1.pack.PackActivationType;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;

/**
 * TaCZ in the pack: its modern guns, for the future only ({@link #trimDefaultPack}). Through reflection, so Jaymo's
 * Powers still runs without TaCZ. TaCZ's own modern guns, ammo and attachments are taken off its benches
 * ({@code tinkering/Uncraftable}). As TaCZ items the guns are {@code tacz:modern_kinetic_gun} with
 * {@code GunId: "tacz:ak47"} in their custom data.
 * <p>(0.10.43) Our flintlocks (musket, blunderbuss, flintlock pistol, the Void Armory's) were a TaCZ gunpack of our
 * own, crafted at the Gunsmith's Bench (TaCZ's gun smith table). (0.15.118) Andy: "i dont like the tacz flintlocks":
 * the gunpack is gone (its exported copy is deleted, {@link #OLD_PACK}) and so is the bench; the Void Armory has our
 * own Flintlock item again, Kingdoms hands out WeaponMod's musket and flintlock.
 * <p>Andy wanted them back, done properly (the hammer falling, the spark, the whole reload, held right): our gunpack
 * ({@link #PACK}, made by {@code tools/gen_tacz_flintlocks.py}) is handed to TaCZ again, which copies it into
 * {@code .minecraft/tacz} (and copies it afresh whenever it changes, so an old copy there is replaced, not kept). So far
 * the musket and the blunderbuss, with their musket balls and shot ({@link TaczFlintlocks}: WeaponMod's own become
 * these).
 */
public final class TaczGuns {
	public static final boolean LOADED = FabricLoader.getInstance().isModLoaded("tacz");
	/** Our flintlock gunpack, in our jar; TaCZ exports it as {@code .minecraft/tacz/jaymos_flintlocks}. */
	static final String PACK = "/assets/" + JaymosPowers.MOD_ID + "/custom/jaymos_flintlocks";
	/** TaCZ's own gunpack, all modern: for the future only (see trimDefaultPack). */
	static final String DEFAULT_PACK = "tacz_default_gun";
	/** What's left out of it: these would put it in the rest of the game. */
	static final String[] DEFAULT_PACK_LEFT_OUT = {"data/tacz/recipe", "data/tacz/tacz_loot_injectors"};

	private TaczGuns() {
	}

	public static void init() {
		if (!LOADED) {
			return;
		}
		// (0.10.66) TaCZ's gun smith table, statue, target and workbench loot tables use 1.21's block_state_property,
		// which 26.3 can't read or upgrade, so a server wouldn't load its data at all: 26.3-format copies in an
		// always-on pack
		ResourceLoader.registerBuiltinPack(JaymosPowers.id("tacz_fixes"),
			FabricLoader.getInstance().getModContainer(JaymosPowers.MOD_ID).orElseThrow(),
			Component.literal("Jaymo's Powers: TaCZ block drops"), PackActivationType.ALWAYS_ENABLED);
		try {
			Class.forName("com.tacz.guns.api.resource.ResourceManager")
				.getMethod("registerExportResource", Class.class, String.class)
				.invoke(null, JaymosPowers.class, PACK);
		} catch (ReflectiveOperationException | LinkageError e) {
			JaymosPowers.LOGGER.warn("Couldn't hand our flintlocks to TaCZ", e);
		}
		hideModern();
	}

	/**
	 * (0.10.85) Andy: nothing modern in the pack, so TaCZ's default gunpack was kept from loading at all. (0.10.111) Andy:
	 * the modern guns, but only in the future ({@code power/chrono/future}): the pack loads again (it can't load per
	 * dimension; outside the future its guns, ammo and attachments are kept out of every creative tab and JEI,
	 * {@link #hideModern}; one brought back from the future is yours to keep). We export it ourselves
	 * (TaCZ's entry comes off its export list, so it can't undo this) and then take out what would leak it into the rest
	 * of the game: its recipes (modern guns are never craftable) and its bonus-chest pistol. (0.15.118) Its gun smith
	 * table index stays (it was ours, the Gunsmith's Bench, until our flintlock gunpack went; a table already placed
	 * needs one, though nothing's crafted there now). TaCZ's art is CC BY-NC-ND: it's TaCZ's own copy, untouched apart
	 * from leaving those files out. Called from the client and dedicated-server entrypoints, which run after every mod's
	 * main one (where TaCZ adds its pack) and before resources load (where it would copy and read them).
	 */
	@SuppressWarnings("unchecked")
	public static void trimDefaultPack() {
		if (!LOADED) {
			return;
		}
		java.nio.file.Path root = FabricLoader.getInstance().getGameDir().resolve("tacz");
		try {
			Class<?> manager = Class.forName("com.tacz.guns.api.resource.ResourceManager");
			Method copy = Class.forName("com.tacz.guns.util.GetJarResources")
				.getMethod("copyModDirectory", Class.class, String.class, java.nio.file.Path.class, String.class);
			java.util.List<Object> entries = (java.util.List<Object>)manager.getField("EXTRA_ENTRIES").get(null);
			for (java.util.Iterator<Object> it = entries.iterator(); it.hasNext(); ) {
				Object entry = it.next();
				Class<?> type = entry.getClass();
				if (DEFAULT_PACK.equals(type.getMethod("extraDirName").invoke(entry))) {
					copy.invoke(null, type.getMethod("modMainClass").invoke(entry), type.getMethod("srcPath").invoke(entry), root, DEFAULT_PACK);
					it.remove();
				}
			}
		} catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
			JaymosPowers.LOGGER.warn("Couldn't export TaCZ's default (modern) gunpack ourselves; TaCZ will", e);
		}
		java.nio.file.Path pack = root.resolve(DEFAULT_PACK);
		for (java.nio.file.Path path : java.util.Arrays.stream(DEFAULT_PACK_LEFT_OUT).map(pack::resolve).toList()) {
			if (!java.nio.file.Files.exists(path)) {
				continue;
			}
			try (java.util.stream.Stream<java.nio.file.Path> walk = java.nio.file.Files.walk(path)) {
				for (java.nio.file.Path p : walk.sorted(java.util.Comparator.reverseOrder()).toList()) {
					java.nio.file.Files.delete(p);
				}
			} catch (java.io.IOException | RuntimeException e) {
				JaymosPowers.LOGGER.warn("Couldn't take {} out of TaCZ's default gunpack", path, e);
			}
		}
	}

	/** TaCZ's ids for a gun, ammo, an attachment (or an ammo box's ammo) in an item's custom data. */
	static final String[] ID_KEYS = {"GunId", "AmmoId", "AttachmentId"};

	/** Whether {@code stack} is one of TaCZ's own (modern) guns, its ammo, an ammo box of it, or an attachment. */
	public static boolean isModern(ItemStack stack) {
		if (!LOADED || stack.isEmpty() || !"tacz".equals(BuiltInRegistries.ITEM.getKey(stack.getItem()).getNamespace())) {
			return false;
		}
		CustomData data = stack.get(DataComponents.CUSTOM_DATA);
		if (data == null) {
			return false;
		}
		CompoundTag tag = data.copyTag();
		for (String key : ID_KEYS) {
			if (tag.getStringOr(key, "").startsWith("tacz:")) {
				return true;
			}
		}
		return false;
	}

	/**
	 * (0.10.111) TaCZ's modern guns, ammo and attachments are in no creative tab (JEI lists what the tabs hold). Andy,
	 * 2026-11-18: "Tacz should not be mentioned anywhere in jei or creative": none of its tabs is shown, and no item of
	 * its namespace is in any other tab or the search (JEI: {@code client/jei/TaczHiddenJei}).
	 */
	public static void hideModern() {
		if (!LOADED) {
			return;
		}
		CreativeModeTabEvents.MODIFY_OUTPUT_ALL.register((tab, output) -> {
			Identifier key = BuiltInRegistries.CREATIVE_MODE_TAB.getKey(tab);
			if (ZERO_TAB.equals(key) || key != null && NAMESPACE.equals(key.getNamespace())) {
				// an empty category tab isn't shown at all
				output.getDisplayStacks().clear();
				output.getSearchTabStacks().clear();
				return;
			}
			output.getDisplayStacks().removeIf(TaczGuns::hidden);
			output.getSearchTabStacks().removeIf(TaczGuns::hidden);
		});
	}

	/**
	 * (0.11.9) Andy: TaCZ's "Timeless & Classics Guns: Zero" tab goes (its benches, targets, statue and ammo boxes are
	 * uncraftable and modern anyway, {@code tinkering/Uncraftable}); the gun smith table (our Gunsmith's Bench) moved to
	 * Functional Blocks, until (0.15.118) it went with our flintlocks.
	 */
	static final Identifier ZERO_TAB = Identifier.fromNamespaceAndPath("tacz", "other");

	/** TaCZ's namespace (its items, tabs and JEI pages). */
	public static final String NAMESPACE = "tacz";

	/**
	 * Kept out of the creative tabs and JEI: a modern gun, ammo or attachment, any other TaCZ item, or a painting of one of
	 * TaCZ's variants (its collaboration painting is placeable, so vanilla lists it with the paintings). Our own flintlocks
	 * and their ammo are TaCZ items too, but they're ours and stay ({@link #ours}).
	 */
	public static boolean hidden(ItemStack stack) {
		if (ours(stack)) {
			return false;
		}
		if (isModern(stack) || NAMESPACE.equals(BuiltInRegistries.ITEM.getKey(stack.getItem()).getNamespace())) {
			return true;
		}
		var painting = stack.get(net.minecraft.core.component.DataComponents.PAINTING_VARIANT);
		return painting != null && painting.unwrapKey().map(k -> NAMESPACE.equals(k.identifier().getNamespace())).orElse(false);
	}

	/** Whether {@code stack} is one of our flintlocks or their ammo, from our gunpack ({@code jaymospowers:musket}). */
	public static boolean ours(ItemStack stack) {
		if (!LOADED || stack.isEmpty() || !NAMESPACE.equals(BuiltInRegistries.ITEM.getKey(stack.getItem()).getNamespace())) {
			return false;
		}
		CustomData data = stack.get(DataComponents.CUSTOM_DATA);
		if (data == null) {
			return false;
		}
		CompoundTag tag = data.copyTag();
		String prefix = JaymosPowers.MOD_ID + ":";
		return tag.getStringOr("GunId", "").startsWith(prefix) || tag.getStringOr("AmmoId", "").startsWith(prefix);
	}

	/** The name of our flintlock {@code stack} is ({@code musket}, {@code blunderbuss}), or "" if it isn't one. */
	public static String flintlockName(ItemStack stack) {
		String id = LOADED ? gunId(stack) : "";
		String prefix = JaymosPowers.MOD_ID + ":";
		return id.startsWith(prefix) && NAMESPACE.equals(BuiltInRegistries.ITEM.getKey(stack.getItem()).getNamespace())
			? id.substring(prefix.length()) : "";
	}

	/** Our flintlock {@code name} ({@code musket}, {@code blunderbuss}) with {@code rounds} in it; empty without TaCZ. */
	public static ItemStack flintlock(String name, int rounds) {
		return gun(JaymosPowers.id(name), rounds);
	}

	/**
	 * How many of each of our flintlock ammo stack, as in its gunpack index ({@code tools/gen_tacz_flintlocks.py}'s AMMO).
	 * TaCZ gives ammo that size only when it sets the ammo id itself; one made any other way (ours, a recipe) carries it
	 * too, or it wouldn't stack at all, nor with TaCZ's. Andy, 2026-12-15: musket balls stack to 16. The handgonne's and
	 * arquebus's powder and ball ({@code loose_ball}) stack as musket balls do.
	 */
	static final java.util.Map<String, Integer> AMMO_STACK = java.util.Map.of("musket_ball", TaczFlintlocks.BULLET_STACK, "shot", 24, "cannonball", 8,
		TaczFlintlocks.LOOSE_BALL, TaczFlintlocks.BULLET_STACK);

	/** {@code count} of our flintlock ammo {@code name} ({@code musket_ball}, {@code shot}); empty without TaCZ. */
	public static ItemStack flintlockAmmo(String name, int count) {
		ItemStack stack = modernAmmo(JaymosPowers.MOD_ID + ":" + name, count);
		Integer size = AMMO_STACK.get(name);
		if (!stack.isEmpty() && size != null) {
			stack.set(DataComponents.MAX_STACK_SIZE, size);
		}
		return stack;
	}

	/** The name of our flintlock ammo {@code stack} is ({@code musket_ball}), or "" if it isn't loose rounds of ours. */
	public static String flintlockAmmoName(ItemStack stack) {
		if (!LOADED || stack.isEmpty() || !BuiltInRegistries.ITEM.getKey(stack.getItem()).equals(Identifier.fromNamespaceAndPath(NAMESPACE, "ammo"))) {
			return "";
		}
		CustomData data = stack.get(DataComponents.CUSTOM_DATA);
		String id = data == null ? "" : data.copyTag().getStringOr("AmmoId", "");
		String prefix = JaymosPowers.MOD_ID + ":";
		return id.startsWith(prefix) ? id.substring(prefix.length()) : "";
	}

	/** How many of our flintlock ammo {@code name} stack, or 0 if it isn't one. */
	public static int flintlockAmmoStack(String name) {
		return AMMO_STACK.getOrDefault(name, 0);
	}

	/** One of TaCZ's own guns ({@code tacz:ak47}) with {@code rounds} in it; empty without TaCZ. */
	public static ItemStack modernGun(String name, int rounds) {
		return gun(Identifier.fromNamespaceAndPath("tacz", name), rounds);
	}

	/**
	 * {@code count} rounds of TaCZ ammo {@code id} ({@code tacz:9mm}, or ours: {@code jaymospowers:musket_ball}); empty
	 * without TaCZ. They stack as high as TaCZ's index says for that ammo ({@link #ammoStack}): TaCZ's ammo item stacks to
	 * 1 unless whoever makes the rounds sets it (Andy, 2026-12-18: the future's .308s each took a slot of their own).
	 */
	public static ItemStack modernAmmo(String id, int count) {
		Item item = LOADED ? BuiltInRegistries.ITEM.getValue(Identifier.fromNamespaceAndPath("tacz", "ammo")) : Items.AIR;
		if (item == Items.AIR) {
			return ItemStack.EMPTY;
		}
		CompoundTag tag = new CompoundTag();
		tag.putString("AmmoId", id);
		ItemStack stack = new ItemStack(item, count);
		stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
		int size = ammoStack(id);
		if (size > 0) {
			stack.set(DataComponents.MAX_STACK_SIZE, size);
		}
		return stack;
	}

	/** Stack sizes read from TaCZ's ammo index, by ammo id (0: none there). */
	private static final java.util.Map<String, Integer> INDEX_STACK = new java.util.concurrent.ConcurrentHashMap<>();
	private static @org.jspecify.annotations.Nullable Method commonAmmoIndex, indexStackSize;
	private static boolean indexLooked;

	/**
	 * How high TaCZ ammo {@code id} stacks: ours by {@link #AMMO_STACK}, the rest by TaCZ's own ammo index (its
	 * {@code stack_size}: the .308 48, 9mm 60, 12 gauge 36). 0 if it's in neither, or TaCZ's index can't be read yet
	 * (before its data loads), and then nothing's remembered, so it's asked again.
	 */
	public static int ammoStack(String id) {
		String prefix = JaymosPowers.MOD_ID + ":";
		if (id.startsWith(prefix)) {
			return AMMO_STACK.getOrDefault(id.substring(prefix.length()), 0);
		}
		Integer known = INDEX_STACK.get(id);
		if (known != null) {
			return known;
		}
		Identifier ammo = LOADED ? Identifier.tryParse(id) : null;
		if (ammo == null) {
			return 0;
		}
		try {
			if (!indexLooked) {
				indexLooked = true;
				Class<?> api = Class.forName("com.tacz.guns.api.TimelessAPI");
				commonAmmoIndex = api.getMethod("getCommonAmmoIndex", Identifier.class);
				indexStackSize = Class.forName("com.tacz.guns.resource.index.CommonAmmoIndex").getMethod("getStackSize");
			}
			if (commonAmmoIndex == null || indexStackSize == null) {
				return 0;
			}
			Object index = ((java.util.Optional<?>) commonAmmoIndex.invoke(null, ammo)).orElse(null);
			if (index == null) {
				return 0;
			}
			int size = Math.max(1, Math.min(99, (Integer) indexStackSize.invoke(index)));
			INDEX_STACK.put(id, size);
			return size;
		} catch (ReflectiveOperationException | LinkageError | RuntimeException e) {
			JaymosPowers.LOGGER.warn("Couldn't read TaCZ's stack size for {}; TaCZ's rounds made by us stack to 1", id, e);
			// (once: it won't read better next time)
			commonAmmoIndex = null;
			return 0;
		}
	}

	/** The ammo id of loose TaCZ rounds {@code stack} ({@code tacz:308}), or "" if it isn't loose TaCZ rounds. */
	public static String looseAmmoId(ItemStack stack) {
		if (!LOADED || stack.isEmpty() || !BuiltInRegistries.ITEM.getKey(stack.getItem()).equals(Identifier.fromNamespaceAndPath(NAMESPACE, "ammo"))) {
			return "";
		}
		CustomData data = stack.get(DataComponents.CUSTOM_DATA);
		return data == null ? "" : data.copyTag().getStringOr("AmmoId", "");
	}

	/** The TaCZ gun id in {@code stack}'s custom data, or "". */
	public static String gunId(ItemStack stack) {
		CustomData data = stack.isEmpty() ? null : stack.get(DataComponents.CUSTOM_DATA);
		return data == null ? "" : data.copyTag().getStringOr("GunId", "");
	}

	static ItemStack gun(Identifier id, int rounds) {
		Item item = LOADED ? BuiltInRegistries.ITEM.getValue(Identifier.fromNamespaceAndPath("tacz", "modern_kinetic_gun")) : Items.AIR;
		if (item == Items.AIR) {
			return ItemStack.EMPTY;
		}
		CompoundTag tag = new CompoundTag();
		tag.putString("GunId", id.toString());
		tag.putString("GunFireMode", "SEMI");
		tag.putInt("GunCurrentAmmoCount", rounds);
		ItemStack stack = new ItemStack(item);
		stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
		return stack;
	}

	/**
	 * (0.15.114) Takes one round out of a TaCZ gun (the one in the barrel first, else the magazine's). Returns false if it
	 * was empty.
	 */
	public static boolean spendRound(ItemStack stack) {
		if (ammo(stack) <= 0) {
			return false;
		}
		CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> {
			if (tag.getBooleanOr("HasBulletInBarrel", false)) {
				tag.putBoolean("HasBulletInBarrel", false);
			} else {
				tag.putInt("GunCurrentAmmoCount", Math.max(0, tag.getIntOr("GunCurrentAmmoCount", 0) - 1));
			}
		});
		return true;
	}

	/** Puts {@code rounds} more into a TaCZ gun's magazine (a mob's reload, power/chrono/future/FutureGuns). */
	public static void loadRounds(ItemStack stack, int rounds) {
		if (rounds > 0 && stack.has(DataComponents.CUSTOM_DATA)) {
			CustomData.update(DataComponents.CUSTOM_DATA, stack,
				tag -> tag.putInt("GunCurrentAmmoCount", tag.getIntOr("GunCurrentAmmoCount", 0) + rounds));
		}
	}

	private static boolean soundLooked;
	private static @org.jspecify.annotations.Nullable Method sendSound;

	/**
	 * (0.15.114) One of a TaCZ gun's own sounds ({@code shoot_3p}, {@code fire_select}, {@code flesh_hit}: the keys of its
	 * display's "sounds") heard by everyone within {@code range} of {@code from}, through TaCZ (by reflection, as
	 * {@code FutureGuns} does). Returns false if that couldn't be done.
	 */
	public static boolean gunSound(net.minecraft.world.entity.LivingEntity from, String gunId, String sound, int range, float volume, float pitch) {
		if (!LOADED || gunId.isEmpty()) {
			return false;
		}
		if (!soundLooked) {
			soundLooked = true;
			try {
				sendSound = Class.forName("com.tacz.guns.sound.SoundManager").getMethod("sendSoundToNearby", net.minecraft.world.entity.LivingEntity.class,
					int.class, Identifier.class, Identifier.class, String.class, float.class, float.class);
			} catch (ReflectiveOperationException | LinkageError e) {
				sendSound = null;
			}
		}
		Identifier id = Identifier.tryParse(gunId);
		if (sendSound == null || id == null) {
			return false;
		}
		try {
			sendSound.invoke(null, from, range, id, id.withSuffix("_display"), sound, volume, pitch);
			return true;
		} catch (ReflectiveOperationException | RuntimeException e) {
			sendSound = null;
			return false;
		}
	}

	/** (0.20.100) The fire mode a TaCZ gun is set to ({@code SEMI}, {@code AUTO}, {@code BURST}), or "". */
	public static String fireMode(ItemStack stack) {
		CustomData data = stack.isEmpty() ? null : stack.get(DataComponents.CUSTOM_DATA);
		return data == null ? "" : data.copyTag().getStringOr("GunFireMode", "");
	}

	/** Rounds in a TaCZ gun: its magazine plus the one in the barrel. */
	public static int ammo(ItemStack stack) {
		CustomData data = stack.get(DataComponents.CUSTOM_DATA);
		if (data == null) {
			return 0;
		}
		CompoundTag tag = data.copyTag();
		return tag.getIntOr("GunCurrentAmmoCount", 0) + (tag.getBooleanOr("HasBulletInBarrel", false) ? 1 : 0);
	}

	private static @org.jspecify.annotations.Nullable Method operatorOf, isAiming;
	private static boolean aimLooked;

	/** Whether {@code who} has a TaCZ gun up at the eye (aiming down it) now, as TaCZ has it on this side. */
	public static boolean aiming(net.minecraft.world.entity.LivingEntity who) {
		if (!LOADED) {
			return false;
		}
		try {
			if (!aimLooked) {
				aimLooked = true;
				Class<?> operator = Class.forName("com.tacz.guns.api.entity.IGunOperator");
				operatorOf = operator.getMethod("fromLivingEntity", net.minecraft.world.entity.LivingEntity.class);
				isAiming = operator.getMethod("getSynIsAiming");
			}
			return operatorOf != null && isAiming != null && Boolean.TRUE.equals(isAiming.invoke(operatorOf.invoke(null, who)));
		} catch (ReflectiveOperationException | LinkageError | RuntimeException e) {
			operatorOf = null;
			return false;
		}
	}
}

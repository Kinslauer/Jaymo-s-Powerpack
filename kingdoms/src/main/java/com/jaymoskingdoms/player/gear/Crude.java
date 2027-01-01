package com.jaymoskingdoms.player.gear;

import com.jaymoskingdoms.Barbarians;
import com.jaymoskingdoms.Dialects;
import com.jaymoskingdoms.Folk;
import com.jaymoskingdoms.Goblins;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.Orcs;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.List;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Predicate;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jspecify.annotations.Nullable;

/**
 * Stone and wooden tools are Jaymo's Powers' Tinkers tools (Andy, 2026-12-16: "any stone tools carried by mobs or anything
 * else should be the tinkers tools with the visible binding. the vanilla recipe and item should be off"). Powers swaps the
 * game's stone and wooden pickaxe, axe, shovel, hoe, sword and spear for its Tinkers ones wherever they turn up
 * ({@code CrudeTools}: pickaxe, hand axe, mattock for both the shovel and the hoe, sword, javelin); this is how the
 * settlement's own code makes them and knows them:
 * <ul>
 * <li>{@link #stack} makes one (the Tinkers tool, for whoever will carry it: its head from the ground under them, its
 * binding theirs: a goblin's vine, a barbarian's, orc's or pirate's leather);</li>
 * <li>{@link #is} and {@link #of} know one, the Tinkers tool as well as the game's (so folk who check what they hold, or
 * count what the stores hold, don't go looking for a stone shovel that's a mattock now).</li>
 * </ul>
 * Without Powers (or an older one) both are the game's items as before.
 */
public final class Crude {
	/** The game's stone and wooden tools, which Powers makes Tinkers ones of (a shovel before a hoe: a mattock reads as one). */
	private static final List<Item> ORDER = List.of(Items.STONE_PICKAXE, Items.STONE_AXE, Items.STONE_SHOVEL, Items.STONE_HOE, Items.STONE_SWORD,
		Items.STONE_SPEAR, Items.WOODEN_PICKAXE, Items.WOODEN_AXE, Items.WOODEN_SHOVEL, Items.WOODEN_HOE, Items.WOODEN_SWORD, Items.WOODEN_SPEAR);
	private static final Set<Item> CRUDE = Set.copyOf(ORDER);
	/** The Tinkers tools they are (filled the first time one is asked after). */
	private static @Nullable Set<Item> tinkers;

	/** Each one made for anyone, kept to copy (the figures in a story draw theirs every frame). */
	private static final java.util.Map<Item, ItemStack> MADE = new java.util.concurrent.ConcurrentHashMap<>();

	private static @Nullable MethodHandle make, is, tinker;
	private static boolean looked;

	private Crude() {
	}

	/** Registers with Powers what the settlement's folk bind their tools with. */
	@SuppressWarnings("unchecked")
	public static void register() {
		if (!FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			return;
		}
		try {
			List<Function<Entity, @Nullable String>> binders = (List<Function<Entity, @Nullable String>>)Class
				.forName("com.jaymospowers.tinkering.CrudeTools").getField("BINDERS").get(null);
			binders.add(Crude::binding);
		} catch (ReflectiveOperationException | LinkageError | ClassCastException e) {
			JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' crude tools (older Powers?)", e);
		}
	}

	/** What {@code e} binds a stone tool with: vine for a goblin, leather for a barbarian, orc or pirate, else null (string). */
	static @Nullable String binding(Entity e) {
		if (Dialects.goblin(e) || e instanceof LivingEntity living && Goblins.isGoblin(living)) {
			return "vine";
		}
		boolean camp = e instanceof Folk folk ? Barbarians.isBarbarian(folk) : Barbarians.isCampVillager(e);
		return camp || e instanceof LivingEntity living && Orcs.isOrc(living) ? "leather" : null;
	}

	private static void look() {
		if (looked) {
			return;
		}
		looked = true;
		if (!FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			return;
		}
		try {
			Class<?> tools = Class.forName("com.jaymospowers.tinkering.CrudeTools");
			MethodHandles.Lookup lookup = MethodHandles.publicLookup();
			make = lookup.findStatic(tools, "make", MethodType.methodType(ItemStack.class, Item.class, Entity.class));
			is = lookup.findStatic(tools, "is", MethodType.methodType(boolean.class, ItemStack.class, Item.class));
			tinker = lookup.findStatic(tools, "tinker", MethodType.methodType(Item.class, Item.class));
		} catch (ReflectiveOperationException | LinkageError e) {
			JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' crude tools (older Powers?)", e);
		}
	}

	/** {@code item} is the game's stone or wooden pickaxe, axe, shovel, hoe, sword or spear. */
	public static boolean crude(Item item) {
		return CRUDE.contains(item);
	}

	/** The item a stone or wooden {@code item} is now (its Tinkers tool's: a stone axe's hand axe), else {@code item}. */
	public static Item item(Item item) {
		if (!crude(item)) {
			return item;
		}
		look();
		if (tinker != null) {
			try {
				Item kin = (Item)tinker.invoke(item);
				if (kin != null) {
					return kin;
				}
			} catch (Throwable e) {
				JaymosKingdoms.LOGGER.warn("Couldn't find the Tinkers tool for {}", item, e);
			}
		}
		return item;
	}

	/** One {@code item}: the Tinkers tool for a stone or wooden one, made for anyone (a plain stone head, string). */
	public static ItemStack stack(Item item) {
		if (!crude(item)) {
			return new ItemStack(item);
		}
		ItemStack made = MADE.get(item);
		if (made == null) {
			made = stack(item, null);
			if (made.is(item)) {
				// (Powers not ready yet, or not here: not kept, so it's asked again)
				return made;
			}
			MADE.put(item, made);
		}
		return made.copy();
	}

	/** One {@code item}: the Tinkers tool for a stone or wooden one, made for {@code holder} (see the class note). */
	public static ItemStack stack(Item item, @Nullable Entity holder) {
		if (!crude(item)) {
			return new ItemStack(item);
		}
		look();
		if (make != null) {
			try {
				ItemStack made = (ItemStack)make.invoke(item, holder);
				if (made != null && !made.isEmpty()) {
					return made;
				}
			} catch (Throwable e) {
				JaymosKingdoms.LOGGER.warn("Couldn't make the Tinkers tool for {}", item, e);
			}
		}
		return new ItemStack(item);
	}

	/** {@code count} of {@code item} (a tool doesn't stack, so a tool is one whatever the count). */
	public static ItemStack stack(Item item, int count) {
		ItemStack one = stack(item);
		return one.copyWithCount(Math.min(count, one.getMaxStackSize()));
	}

	/** {@code stack} is {@code item}, or the Tinkers tool a stone or wooden {@code item} is now (a mattock is a shovel and a hoe). */
	public static boolean is(ItemStack stack, Item item) {
		if (stack.is(item)) {
			return true;
		}
		if (!crude(item)) {
			return false;
		}
		look();
		if (is == null) {
			return false;
		}
		try {
			return (boolean)is.invoke(stack, item);
		} catch (Throwable e) {
			return false;
		}
	}

	/**
	 * The game's stone or wooden tool {@code stack} stands for: itself if it's one, or the one a Tinkers pickaxe, hand axe,
	 * mattock (a shovel), sword or javelin with a stone or wooden head is now; null for anything else.
	 */
	public static @Nullable Item vanilla(ItemStack stack) {
		if (stack.isEmpty()) {
			return null;
		}
		if (crude(stack.getItem())) {
			return stack.getItem();
		}
		Set<Item> kin = tinkers;
		if (kin == null) {
			Set<Item> found = new java.util.HashSet<>();
			for (Item item : ORDER) {
				Item t = item(item);
				if (t != item) {
					found.add(t);
				}
			}
			tinkers = kin = Set.copyOf(found);
		}
		if (!kin.contains(stack.getItem())) {
			return null;
		}
		for (Item item : ORDER) {
			if (is(stack, item)) {
				return item;
			}
		}
		return null;
	}

	/** {@link #is} as a test, for counting and taking from the stores. */
	public static Predicate<ItemStack> of(Item item) {
		return stack -> is(stack, item);
	}
}

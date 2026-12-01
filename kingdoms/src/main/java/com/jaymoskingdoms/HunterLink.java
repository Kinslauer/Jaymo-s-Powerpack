package com.jaymoskingdoms;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.List;
import java.util.UUID;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * Hunter's Road: what Kingdoms asks of Jaymo's Powers' hunter's alchemy, reached by reflection so Kingdoms never needs Powers
 * (the same way {@link PowersCompat} does it): a hunter's eyes, a formula or a lean learned, a formula paper, silver, and
 * the blood a hunt follows. Each is false, empty or nothing without Powers.
 */
public final class HunterLink {
	/** The draughts a formula teaches, in the order a journal turns its pages: the plain ones (the monster brews wait on their own patches). */
	public static final List<String> DRAUGHTS = List.of("slow_mending", "grey_sight", "savagery", "keen_edge", "deep_breath", "thorned_blood", "thin_venom",
		"plenty", "cleanser");
	/** The six leans a poison leans one of (Powers' {@code Leans.Lean}). */
	public static final List<String> LEANS = List.of("heat", "sea", "decay", "cold", "forest", "nether");
	/** Blood as a hunt's trail is laid: its colour, how big a stain, and the delay (ticks) before it dries to a mark. */
	static final int BLOOD = 0x7A0B0B;
	static final float STAIN = 0.7F;

	private static boolean looked;
	private static @Nullable MethodHandle eyes, knows, learn, leanKnows, leanLearn, leanById, lay;

	private HunterLink() {
	}

	private static void look() {
		if (looked) {
			return;
		}
		looked = true;
		if (!FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			return;
		}
		MethodHandles.Lookup lookup = MethodHandles.publicLookup();
		try {
			eyes = lookup.findStatic(Class.forName("com.jaymospowers.alchemy.toxic.HunterEyes"), "has", MethodType.methodType(boolean.class, Player.class));
			Class<?> knowledge = Class.forName("com.jaymospowers.alchemy.Knowledge");
			knows = lookup.findStatic(knowledge, "knows", MethodType.methodType(boolean.class, Player.class, String.class));
			learn = lookup.findStatic(knowledge, "learn", MethodType.methodType(boolean.class, ServerPlayer.class, String.class));
			Class<?> leans = Class.forName("com.jaymospowers.alchemy.hunter.Leans");
			Class<?> lean = Class.forName("com.jaymospowers.alchemy.hunter.Leans$Lean");
			leanById = lookup.findStatic(lean, "byId", MethodType.methodType(lean, String.class));
			leanKnows = lookup.findStatic(leans, "knows", MethodType.methodType(boolean.class, Player.class, lean));
			leanLearn = lookup.findStatic(leans, "learn", MethodType.methodType(boolean.class, ServerPlayer.class, lean));
			lay = lookup.findStatic(Class.forName("com.jaymospowers.core.blood.BloodTrail"), "lay", MethodType.methodType(Class.forName("com.jaymospowers.core.blood.BloodTrail$Mark"),
				ServerLevel.class, UUID.class, int.class, double.class, double.class, double.class, float.class, int.class));
		} catch (ReflectiveOperationException | LinkageError e) {
			JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' hunter's alchemy; hunters' formulas, leans and blood trails are left out", e);
		}
	}

	/** Whether Powers' hunter's alchemy is there to ask. */
	public static boolean present() {
		look();
		return learn != null;
	}

	/** Whether {@code player} has a hunter's eyes ({@code HunterEyes}). */
	public static boolean eyes(Player player) {
		look();
		try {
			return eyes != null && (boolean)eyes.invoke(player);
		} catch (Throwable e) {
			return false;
		}
	}

	/** Whether {@code player} has read the formula (Codex entry) {@code research}. */
	public static boolean knows(Player player, String research) {
		look();
		try {
			return knows != null && (boolean)knows.invoke(player, research);
		} catch (Throwable e) {
			return false;
		}
	}

	/** The Codex entry that lets the crucible make {@code draught}. */
	public static String formulaId(String draught) {
		return "formula_" + draught;
	}

	/** Teaches {@code player} the formula of {@code draught} outright; whether it was new. */
	public static boolean learnFormula(ServerPlayer player, String draught) {
		look();
		try {
			return learn != null && (boolean)learn.invoke(player, formulaId(draught));
		} catch (Throwable e) {
			return false;
		}
	}

	/** Whether {@code player} has learned the lean {@code id} (one of {@link #LEANS}). */
	public static boolean knowsLean(Player player, String id) {
		look();
		try {
			Object lean = leanById == null ? null : leanById.invoke(id);
			return lean != null && (boolean)leanKnows.invoke(player, lean);
		} catch (Throwable e) {
			return false;
		}
	}

	/** Teaches {@code player} the lean {@code id}; whether it was new. */
	public static boolean learnLean(ServerPlayer player, String id) {
		look();
		try {
			Object lean = leanById == null ? null : leanById.invoke(id);
			return lean != null && (boolean)leanLearn.invoke(player, lean);
		} catch (Throwable e) {
			return false;
		}
	}

	/** A formula paper for {@code draught} (Powers' {@code Formulas.stack}), or empty without Powers. */
	@SuppressWarnings("unchecked")
	public static ItemStack formula(String draught) {
		Item item = BuiltInRegistries.ITEM.getOptional(Identifier.fromNamespaceAndPath("jaymospowers", "formula")).orElse(null);
		DataComponentType<?> type = BuiltInRegistries.DATA_COMPONENT_TYPE.getOptional(Identifier.fromNamespaceAndPath("jaymospowers", "formula")).orElse(null);
		if (item == null || type == null) {
			return ItemStack.EMPTY;
		}
		ItemStack stack = new ItemStack(item);
		stack.set((DataComponentType<String>)type, draught);
		return stack;
	}

	/** One of Powers' silver items by its path ({@code silver_ingot}, {@code raw_silver}, {@code silver_nugget}), or empty without Powers. */
	public static ItemStack silver(String path, int count) {
		return BuiltInRegistries.ITEM.getOptional(Identifier.fromNamespaceAndPath("jaymospowers", path)).map(i -> new ItemStack(i, count)).orElse(ItemStack.EMPTY);
	}

	/** Lays a stain of blood at {@code x, y, z} that a hunter can follow (Powers' {@code BloodTrail}); false without Powers. */
	public static boolean blood(ServerLevel level, double x, double y, double z) {
		look();
		try {
			if (lay != null) {
				lay.invoke(level, (UUID)null, BLOOD, x, y + 1.0, z, STAIN, 0);
				return true;
			}
		} catch (Throwable e) {
			JaymosKingdoms.LOGGER.debug("Couldn't lay a stain of blood: {}", e.toString());
		}
		return false;
	}
}

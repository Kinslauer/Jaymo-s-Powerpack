package com.jaymoskingdoms.world.hunters;

import com.jaymoskingdoms.JaymosKingdoms;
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
 * <p>
 * And what the Hunter's fighting ways ({@link HunterWays}) ask of Powers' fighting: a silver or a steel blade
 * ({@code SilverSear}), the tool belt's base slots ({@code Toolbelt.SLOTS}), the dodge as it starts ({@code Dodge.onDodge}),
 * a yellow attack tell ({@code AttackTells.yellow}) and the stains of blood near ({@code BloodTrail.stains}).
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

	private static boolean lookedFight;
	private static @Nullable MethodHandle silverBlade, steelBlade, yellowTell, redTell, shake, stains;
	private static net.fabricmc.fabric.api.attachment.v1.@Nullable AttachmentType<List<ItemStack>> belt;

	private HunterLink() {
	}

	@SuppressWarnings("unchecked")
	private static void lookFight() {
		if (lookedFight) {
			return;
		}
		lookedFight = true;
		if (!FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			return;
		}
		MethodHandles.Lookup lookup = MethodHandles.publicLookup();
		try {
			Class<?> sear = Class.forName("com.jaymospowers.core.damage.SilverSear");
			silverBlade = lookup.findStatic(sear, "silver", MethodType.methodType(boolean.class, ItemStack.class));
			steelBlade = lookup.findStatic(sear, "steel", MethodType.methodType(boolean.class, ItemStack.class));
			yellowTell = lookup.findStatic(Class.forName("com.jaymospowers.combat.AttackTells"), "yellow",
				MethodType.methodType(void.class, ServerLevel.class, net.minecraft.world.phys.Vec3.class, int.class));
			redTell = lookup.findStatic(Class.forName("com.jaymospowers.combat.AttackTells"), "red",
				MethodType.methodType(void.class, ServerLevel.class, net.minecraft.world.phys.Vec3.class, int.class));
			shake = lookup.findStatic(Class.forName("com.jaymospowers.core.Shakes"), "around",
				MethodType.methodType(void.class, ServerLevel.class, net.minecraft.world.phys.Vec3.class, double.class, float.class));
			stains = lookup.findStatic(Class.forName("com.jaymospowers.core.blood.BloodTrail"), "stains",
				MethodType.methodType(List.class, ServerLevel.class, net.minecraft.world.phys.Vec3.class, double.class, int.class));
			belt = (net.fabricmc.fabric.api.attachment.v1.AttachmentType<List<ItemStack>>) Class.forName("com.jaymospowers.armory.Toolbelt").getField("SLOTS").get(null);
		} catch (ReflectiveOperationException | LinkageError | ClassCastException e) {
			JaymosKingdoms.LOGGER.warn("Couldn't find all of Jaymo's Powers' fighting the Hunter uses; what's missing is left out", e);
		}
	}

	/** Whether {@code stack} is a silver blade (Powers' {@code SilverSear.silver}: silver steel among them); without Powers, a sword named for silver. */
	public static boolean silverBlade(ItemStack stack) {
		lookFight();
		if (silverBlade != null) {
			try {
				return (boolean) silverBlade.invoke(stack);
			} catch (Throwable e) {
				return false;
			}
		}
		return !stack.isEmpty() && stack.is(net.minecraft.tags.ItemTags.SWORDS) && BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath().contains("silver");
	}

	/** Whether {@code stack} is a steel blade (Powers' {@code SilverSear.steel}: iron or steel); without Powers, a sword named for either. */
	public static boolean steelBlade(ItemStack stack) {
		lookFight();
		if (steelBlade != null) {
			try {
				return (boolean) steelBlade.invoke(stack);
			} catch (Throwable e) {
				return false;
			}
		}
		String path = stack.isEmpty() ? "" : BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath();
		return stack.is(net.minecraft.tags.ItemTags.SWORDS) && (path.contains("iron") || path.contains("steel"));
	}

	/** The yellow tell (Powers' {@code AttackTells.yellow}: a gold star held {@code windup} ticks and its ping) at {@code at}; false without Powers. */
	public static boolean yellowTell(ServerLevel level, net.minecraft.world.phys.Vec3 at, int windup) {
		lookFight();
		if (yellowTell == null) {
			return false;
		}
		try {
			yellowTell.invoke(level, at, windup);
			return true;
		} catch (Throwable e) {
			return false;
		}
	}

	/** The red tell of a heavy blow (Powers' {@code AttackTells.red}) at {@code at}, held {@code windup} ticks; false without Powers. */
	public static boolean redTell(ServerLevel level, net.minecraft.world.phys.Vec3 at, int windup) {
		lookFight();
		if (redTell == null) {
			return false;
		}
		try {
			redTell.invoke(level, at, windup);
			return true;
		} catch (Throwable e) {
			return false;
		}
	}

	/** Shakes the view of everyone within {@code range} of {@code at}, weaker with distance (Powers' {@code Shakes.around}); nothing without Powers. */
	public static void shake(ServerLevel level, net.minecraft.world.phys.Vec3 at, double range, float strength) {
		lookFight();
		if (shake != null) {
			try {
				shake.invoke(level, at, range, strength);
			} catch (Throwable e) {
				shake = null;
			}
		}
	}

	/** Up to {@code most} stains of blood within {@code range} of {@code at} (Powers' {@code BloodTrail.stains}); empty without Powers. */
	@SuppressWarnings("unchecked")
	public static List<net.minecraft.world.phys.Vec3> stains(ServerLevel level, net.minecraft.world.phys.Vec3 at, double range, int most) {
		lookFight();
		if (stains == null) {
			return List.of();
		}
		try {
			return (List<net.minecraft.world.phys.Vec3>) stains.invoke(level, at, range, most);
		} catch (Throwable e) {
			return List.of();
		}
	}

	/** The tool belt's base slots everyone carries (Powers' {@code Toolbelt.SLOTS}), as a list to change; empty without Powers. */
	public static List<ItemStack> belt(Player player) {
		lookFight();
		List<ItemStack> saved = belt == null ? null : player.getAttached(belt);
		return saved == null ? new java.util.ArrayList<>() : new java.util.ArrayList<>(saved);
	}

	/** Puts {@code stacks} back as the tool belt's base slots (none of them empty: the attachment goes). Nothing without Powers. */
	public static void setBelt(ServerPlayer player, List<ItemStack> stacks) {
		lookFight();
		if (belt == null) {
			return;
		}
		if (stacks.stream().allMatch(ItemStack::isEmpty)) {
			player.removeAttached(belt);
		} else {
			player.setAttached(belt, java.util.Collections.unmodifiableList(new java.util.ArrayList<>(stacks)));
		}
	}

	/**
	 * Tells {@code listener} of every dodge (dash, roll or flip) the server lets through, with its way (Powers'
	 * {@code Dodge.onDodge}). Nothing happens without Powers.
	 */
	public static void onDodge(java.util.function.BiConsumer<ServerPlayer, net.minecraft.world.phys.Vec3> listener) {
		if (!FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			return;
		}
		try {
			Class<?> dodge = Class.forName("com.jaymospowers.fight.Dodge");
			Class<?> type = Class.forName("com.jaymospowers.fight.Dodge$Listener");
			Object proxy = java.lang.reflect.Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] {type}, (self, method, args) -> {
				if ("dodged".equals(method.getName()) && args != null && args.length == 2) {
					listener.accept((ServerPlayer) args[0], (net.minecraft.world.phys.Vec3) args[1]);
					return null;
				}
				return switch (method.getName()) {
					case "hashCode" -> System.identityHashCode(self);
					case "equals" -> self == args[0];
					case "toString" -> "Kingdoms dodge listener";
					default -> null;
				};
			});
			dodge.getMethod("onDodge", type).invoke(null, proxy);
		} catch (ReflectiveOperationException | LinkageError e) {
			JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' Dodge.onDodge (older Powers?)", e);
		}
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

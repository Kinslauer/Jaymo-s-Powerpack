package com.jaymospowers.armory;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.compat.KingdomsCompat;
import com.jaymospowers.core.TreeLocks;
import com.jaymospowers.gear.belt.Throwables;
import com.jaymospowers.tinkering.ranged.Ranged;
import dev.kkp.holddrop.mc.Throwing;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.ItemTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ItemSupplier;
import net.minecraft.world.item.ArrowItem;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * Skill-tree gating for Hold Drop to Throw KKP: throwing general melee weapons (swords, axes, hammers, etc.) requires
 * Kingdoms' Thrower skill ({@link TreeLocks#THROWER}). Spears, knives, daggers, and weapons with their own throw mechanics
 * remain throwable without the skill.
 * <p>
 * Only solid things hurt (Dege, a clip, 2026-12-12: a thrown slimeball aggroed a whole camp; "soft blocks should still
 * throw, but they shouldnt deal damage only place at the location ... i wouldnt be able to throw a feather far, but a
 * brick will hurt"). Everything still throws, but only {@link #hurts} things land a blow: weapons, arrows and bolts,
 * belt throwables, the {@link #HURTS} tag (sticks, bones, tools, rocks, flint, bricks, ingots) and solid blocks less the
 * {@link #SOFT_BLOCKS} tag (slime, honey, wool). The rest (slimeballs, feathers, food, soft blocks) fly
 * {@link #SOFT_RANGE} as far and do no harm where they land ({@code HoldDropThrowMixin}, {@code HoldDropSoftHitMixin});
 * blocks are still set down where they land, as KKP does.
 */
public final class WeaponThrowGate {
	/** Items hard enough to hurt when thrown with a held Q, beyond weapons, arrows, belt throwables and solid blocks. */
	public static final TagKey<Item> HURTS = TagKey.create(Registries.ITEM, JaymosPowers.id("q_throw_hurts"));
	/** Blocks too soft to hurt when thrown, though solid to stand on (slime, honey, wool, hay). */
	public static final TagKey<Item> SOFT_BLOCKS = TagKey.create(Registries.ITEM, JaymosPowers.id("q_soft_blocks"));

	/** How far a harmless throw goes, as a share of the charge: a feather or a slimeball doesn't carry. */
	public static final float SOFT_RANGE = 0.4F;
	/** The Kingdoms lasso, which KKP's lead toss throws at full reach. */
	private static final Identifier LASSO = Identifier.fromNamespaceAndPath("jaymoskingdoms", "lasso");

	private static final String[] INHERENT_WORDS = {
		"spear", "javelin", "knife", "knives", "dagger", "kunai", "shuriken",
		"throwing", "chakram", "boomerang", "tomahawk", "dart", "harpoon", "bolas"
	};

	private WeaponThrowGate() {
	}

	/** Whether {@code player} may throw {@code stack} through Hold Drop to Throw KKP. */
	public static boolean mayThrow(Player player, ItemStack stack) {
		if (stack.isEmpty()) {
			return true;
		}
		if (KingdomsCompat.clings(player, stack)) {
			return false;
		}
		if (TwinBatons.paired(player)) {
			return true;
		}
		if (Throwing.kindOf(stack) != Throwing.Kind.WEAPON) {
			return true;
		}
		if (inherentlyThrowable(stack)) {
			return true;
		}
		return TreeLocks.has(player, TreeLocks.THROWER);
	}

	/** Whether {@code stack}, thrown with a held Q, hurts what it hits: a brick does, a slimeball or a feather doesn't. */
	public static boolean hurts(ItemStack stack) {
		if (stack.isEmpty()) {
			return false;
		}
		Item item = stack.getItem();
		if (stack.is(HURTS) || item instanceof ArrowItem || item instanceof Throwables.ThrowableItem || inherentlyThrowable(stack)
			|| Throwing.kindOf(stack) == Throwing.Kind.WEAPON) {
			return true;
		}
		return item instanceof BlockItem block && !stack.is(SOFT_BLOCKS) && block.getBlock().defaultBlockState().isSolid();
	}

	/** The charge {@code stack} is thrown with: a harmless thing goes {@link #SOFT_RANGE} as far; leads keep their reach. */
	public static float power(ItemStack stack, float power) {
		if (hurts(stack) || stack.is(Items.LEAD) || BuiltInRegistries.ITEM.getKey(stack.getItem()).equals(LASSO)) {
			return power;
		}
		return power * SOFT_RANGE;
	}

	/**
	 * The item a KKP-thrown entity carries, or empty when it can't be told (then it's left to hurt as KKP says). KKP's
	 * jar isn't read here, so this tries the game's own carriers first, then any public no-argument getter of an
	 * {@link ItemStack} (KKP's own first), looked up once per class.
	 */
	public static ItemStack thrownItem(Entity entity) {
		if (entity instanceof ItemSupplier supplier) {
			return supplier.getItem();
		}
		if (entity instanceof ItemEntity item) {
			return item.getItem();
		}
		for (Method getter : GETTERS.computeIfAbsent(entity.getClass(), WeaponThrowGate::stackGetters)) {
			try {
				if (getter.invoke(entity) instanceof ItemStack stack && !stack.isEmpty()) {
					return stack;
				}
			} catch (ReflectiveOperationException | RuntimeException e) {
				// try the next one
			}
		}
		return ItemStack.EMPTY;
	}

	private static final Map<Class<?>, List<Method>> GETTERS = new ConcurrentHashMap<>();

	private static List<Method> stackGetters(Class<?> type) {
		List<Method> getters = new ArrayList<>();
		for (Method method : type.getMethods()) {
			if (method.getParameterCount() == 0 && !Modifier.isStatic(method.getModifiers())
				&& ItemStack.class.isAssignableFrom(method.getReturnType())) {
				getters.add(method);
			}
		}
		getters.sort(Comparator.comparingInt(m -> m.getDeclaringClass().getName().startsWith("dev.kkp.") ? 0 : 1));
		return List.copyOf(getters);
	}

	/** Spears, knives, daggers, and other weapons with their own throw skill stay throwable without Thrower. */
	private static boolean inherentlyThrowable(ItemStack stack) {
		if (stack.getItem() instanceof ThrowingWeaponItem
			|| Ranged.throwable(stack)
			|| TwinBatons.is(stack)
			|| KnifeGuard.isKnife(stack.getItem())
			|| KnifeGuard.isSpear(stack.getItem())
			|| stack.is(ItemTags.SPEARS)) {
			return true;
		}
		String path = BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath();
		for (String word : INHERENT_WORDS) {
			if (path.contains(word)) {
				return true;
			}
		}
		return false;
	}
}

package com.jaymospowers.power.nanite.form;

import net.minecraft.tags.BlockTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Nano tools: with nothing in your main hand, your hand reshapes into whatever tool the job needs.
 * Digging, it becomes the right tool for the block (pickaxe, axe, shovel or hoe); hitting a mob, it becomes a blade
 * (the blade part is an attribute boost the world side adds while your hand is empty, see NanoServer).
 *
 * How good they are depends on whether powers cost energy (see EnergyRules.fair). Where they do (survival), the
 * hand copies the best tool you carry (or have inside your nanites, see Inside) for the job, enchantments and all, and that tool wears down as if you'd used
 * it (never past its last use: one about to break isn't picked); with nothing better along, the nanites make a
 * stone-level tool of their own, which never wears. The blade copies the best sword you carry the same way (a stone
 * sword's with none). Where powers are free (creative, or a world with costs switched off), the hand works as well as
 * diamond and the blade hits like a netherite sword without slowing you down, the way it always did.
 *
 * It works in every form that keeps your hands: your normal body, on thrusters, while the grapple arm
 * pulls you, on the wall climber, squeezing through a gap and as a mob copy (see handsFree). While it's on, things you pick up don't go into your hand's slot
 * (see InventoryMixin), so the tool doesn't vanish when you walk over an item mid-fight.
 *
 * The same answers on both sides: your game predicts how fast a block breaks, the world checks it.
 */
public final class NanoTools {
	private NanoTools() {
	}

	/** Which shape the hand takes. */
	public enum Kind {
		NONE, PICKAXE, AXE, SHOVEL, HOE, SWORD
	}

	/** Diamond tools to measure against (made on first use, once the items exist). */
	private static ItemStack[] diamond;

	private static ItemStack[] diamond() {
		if (diamond == null) {
			diamond = new ItemStack[] {
				new ItemStack(Items.DIAMOND_PICKAXE),
				new ItemStack(Items.DIAMOND_AXE),
				new ItemStack(Items.DIAMOND_SHOVEL),
				new ItemStack(Items.DIAMOND_HOE),
				new ItemStack(Items.DIAMOND_SWORD)
			};
		}
		return diamond;
	}

	/** Stone tools: what the nanites make on their own where tools have to be earned. */
	private static ItemStack[] stone;
	private static ItemStack stoneSword;

	private static ItemStack[] stone() {
		if (stone == null) {
			stone = new ItemStack[] {
				new ItemStack(Items.STONE_PICKAXE),
				new ItemStack(Items.STONE_AXE),
				new ItemStack(Items.STONE_SHOVEL),
				new ItemStack(Items.STONE_HOE)
			};
			stoneSword = new ItemStack(Items.STONE_SWORD);
		}
		return stone;
	}

	/** Is this player's empty hand a nano tool right now? */
	public static boolean active(final Player player) {
		return !player.getMainHandItem().isEmpty() ? false : on(player);
	}

	/** Would an empty hand be a nano tool right now (whatever's in the hand)? */
	public static boolean on(final Player player) {
		if (player.isSpectator() || com.jaymospowers.power.nanite.unbound.Unbound.shaken(player)) {
			return false;
		}
		final NanoState state = NanoAttachments.get(player);
		return state.absorbed() && state.feature(NanoFeatures.TOOLS) && handsFree(state.form());
	}

	/**
	 * The forms that keep your hands (and so can use the tools): normal, thrusters, the grapple, the legs form (on the
	 * ground or risen: Andy's pick r7), squeezing through a gap (dig on ahead) and a mob copy (it's still you inside: you
	 * can still dig). Not a block, a boat, a glider, a swarm, or a body spread out into a wall, a bridge or letters.
	 */
	public static boolean handsFree(final NanoForm form) {
		return form == NanoForm.HUMAN || form == NanoForm.THRUST || form == NanoForm.GRAPPLE || form == NanoForm.LEGS || form == NanoForm.RISEN
			|| form == NanoForm.SQUEEZE || form == NanoForm.MOB;
	}

	/** How fast the hand digs this block for this player (1 = by hand), before the game's own effects and so on. */
	public static float digSpeed(final Player player, final BlockState state) {
		// the suit's Efficiency (on the hands): on the right tool for the block, the way the game adds a tool's own; where
		// the hand copies a tool with Efficiency of its own, the better of the two counts
		final float suit = SuitEnchants.handEfficiency(player);
		if (!EnergyRules.fair(player)) {
			final float speed = digSpeed(state);
			return speed > 1.0F ? speed + suit : speed;
		}
		final ItemStack tool = carriedTool(player, state);
		if (tool.isEmpty()) {
			final float speed = stoneSpeed(state);
			return speed > 1.0F ? speed + suit : speed;
		}
		return tool.getDestroySpeed(state) + Math.max(efficiency(tool), suit);
	}

	/** Does the hand get this block's drops for this player? */
	public static boolean getsDrops(final Player player, final BlockState state) {
		if (!EnergyRules.fair(player)) {
			return getsDrops(state);
		}
		final ItemStack tool = carriedTool(player, state);
		return stoneDrops(state) || !tool.isEmpty() && tool.isCorrectToolForDrops(state);
	}

	/**
	 * Where tools have to be earned: the tool you carry that the hand copies for this block, the best one for the
	 * job (EMPTY when nothing you carry beats the nanites' own stone-level tools). A tool that gets the block's drops
	 * beats one that doesn't, then the faster one wins (its Efficiency counts), then the one nearest the start of
	 * your hotbar. One about to break isn't picked: the hand never uses up a tool's last bit of wear.
	 */
	public static ItemStack carriedTool(final Player player, final BlockState state) {
		ItemStack best = ItemStack.EMPTY;
		float bestSpeed = stoneSpeed(state);
		boolean bestDrops = stoneDrops(state);
		for (ItemStack stack : candidates(player)) {
			if (stack.isEmpty() || stack.isDamageableItem() && stack.nextDamageWillBreak()) {
				continue;
			}
			final float raw = stack.getDestroySpeed(state);
			if (raw <= 1.0F) {
				continue; // not a tool for this
			}
			final float speed = raw + efficiency(stack);
			final boolean drops = !state.requiresCorrectToolForDrops() || stack.isCorrectToolForDrops(state);
			if (drops && !bestDrops || drops == bestDrops && speed > bestSpeed) {
				best = stack;
				bestSpeed = speed;
				bestDrops = drops;
			}
		}
		return best;
	}

	/**
	 * Where tools have to be earned: the sword the blade copies, the hardest-hitting one you carry (then the
	 * quickest; EMPTY when you carry none, and the blade is a stone sword). One about to break isn't picked.
	 */
	public static ItemStack carriedSword(final Player player) {
		ItemStack best = ItemStack.EMPTY;
		double bestDamage = Double.NEGATIVE_INFINITY;
		double bestSpeed = Double.NEGATIVE_INFINITY;
		// (one of the pack's blades inside counts too, tagged a sword or not: a thing goes in as its kind)
		final ItemStack within = Inside.of(player).get(InsideKind.SWORD);
		for (ItemStack stack : candidates(player)) {
			if (stack.isEmpty() || !stack.is(ItemTags.SWORDS) && stack != within || stack.isDamageableItem() && stack.nextDamageWillBreak()) {
				continue;
			}
			final double damage = added(stack, true);
			final double speed = added(stack, false);
			if (damage > bestDamage || damage == bestDamage && speed > bestSpeed) {
				best = stack;
				bestDamage = damage;
				bestSpeed = speed;
			}
		}
		return best;
	}

	/** The axe inside your nanites, if there's one there that isn't about to break (EMPTY if not). */
	public static ItemStack insideAxe(final Player player) {
		final ItemStack axe = InsideLook.of(player).out(InsideKind.AXE) ? ItemStack.EMPTY : Inside.of(player).get(InsideKind.AXE);
		return axe.isEmpty() || axe.isDamageableItem() && axe.nextDamageWillBreak() ? ItemStack.EMPTY : axe;
	}

	/**
	 * What the hand can copy from, in order: what's inside your nanites and not out (the very stacks, so wear lands on
	 * them), then the main inventory.
	 */
	private static java.util.List<ItemStack> candidates(final Player player) {
		final java.util.List<ItemStack> list = new java.util.ArrayList<>(Inventory.INVENTORY_SIZE + InsideKind.COUNT);
		final Inside inside = Inside.of(player);
		if (inside != Inside.EMPTY) {
			final InsideLook look = InsideLook.of(player);
			for (InsideKind kind : InsideKind.values()) {
				if (!look.out(kind)) {
					list.add(inside.get(kind));
				}
			}
		}
		final Inventory inventory = player.getInventory();
		for (int slot = 0; slot < Inventory.INVENTORY_SIZE; slot++) {
			list.add(inventory.getItem(slot));
		}
		return list;
	}

	/** The blade's damage on top of a fist's 1, for this player. */
	public static double bladeDamage(final Player player) {
		if (!EnergyRules.fair(player)) {
			return FREE_BLADE_DAMAGE;
		}
		final ItemStack sword = carriedSword(player);
		stone();
		return added(sword.isEmpty() ? stoneSword : sword, true);
	}

	/** The blade's attack speed change (0: a fist's speed, no wait between full-strength hits), for this player. */
	public static double bladeSpeed(final Player player) {
		if (!EnergyRules.fair(player)) {
			return 0.0;
		}
		final ItemStack sword = carriedSword(player);
		stone();
		return added(sword.isEmpty() ? stoneSword : sword, false);
	}

	/** Where powers are free: the blade's damage on top of a fist's 1 (8 in all, like a netherite sword). */
	public static final double FREE_BLADE_DAMAGE = 7.0;

	/** What a weapon in the main hand adds to attack damage (or to attack speed). */
	private static double added(final ItemStack stack, final boolean damage) {
		final double[] sum = {0.0};
		stack.forEachModifier(EquipmentSlot.MAINHAND, (attribute, modifier) -> {
			if (attribute.is(damage ? Attributes.ATTACK_DAMAGE : Attributes.ATTACK_SPEED) && modifier.operation() == AttributeModifier.Operation.ADD_VALUE) {
				sum[0] += modifier.amount();
			}
		});
		return sum[0];
	}

	/** What a tool's Efficiency (or anything else that speeds up digging) adds when it's in hand. */
	private static float efficiency(final ItemStack stack) {
		final double[] sum = {0.0};
		stack.forEachModifier(EquipmentSlot.MAINHAND, (attribute, modifier) -> {
			if (attribute.is(Attributes.MINING_EFFICIENCY) && modifier.operation() == AttributeModifier.Operation.ADD_VALUE) {
				sum[0] += modifier.amount();
			}
		});
		return (float) sum[0];
	}

	private static float stoneSpeed(final BlockState state) {
		float best = 1.0F;
		for (ItemStack tool : stone()) {
			best = Math.max(best, tool.getDestroySpeed(state));
		}
		return best;
	}

	private static boolean stoneDrops(final BlockState state) {
		if (!state.requiresCorrectToolForDrops()) {
			return true;
		}
		for (ItemStack tool : stone()) {
			if (tool.isCorrectToolForDrops(state)) {
				return true;
			}
		}
		return false;
	}

	/** How fast the best diamond tool would dig this block (1 = by hand). */
	public static float digSpeed(final BlockState state) {
		float best = 1.0F;
		for (ItemStack tool : diamond()) {
			best = Math.max(best, tool.getDestroySpeed(state));
		}
		return best;
	}

	/** Would any diamond tool get this block's drops? */
	public static boolean getsDrops(final BlockState state) {
		for (ItemStack tool : diamond()) {
			if (tool.isCorrectToolForDrops(state)) {
				return true;
			}
		}
		return false;
	}

	/** The tool shape for digging this block (NONE: a bare hand does just as well). */
	public static Kind kindFor(final BlockState state) {
		if (state.is(BlockTags.MINEABLE_WITH_PICKAXE)) {
			return Kind.PICKAXE;
		}
		if (state.is(BlockTags.MINEABLE_WITH_AXE)) {
			return Kind.AXE;
		}
		if (state.is(BlockTags.MINEABLE_WITH_SHOVEL)) {
			return Kind.SHOVEL;
		}
		if (state.is(BlockTags.MINEABLE_WITH_HOE)) {
			return Kind.HOE;
		}
		return Kind.NONE;
	}
}

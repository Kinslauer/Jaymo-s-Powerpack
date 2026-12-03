package com.jaymospowers.ground;

import com.jaymospowers.tinkering.TinkerMaterial;
import com.jaymospowers.tinkering.TinkerTool;
import com.jaymospowers.tinkering.ToolStats;
import java.util.List;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.loot.v3.LootTableEvents;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jspecify.annotations.Nullable;

/**
 * Andy (captive escapes, 2026-12-03): "Flint plus iron replaces the flint and steel item". Flint in one hand and iron in
 * the other strikes fire as flint and steel does, every time, at everything flint and steel lights (campfires, candles,
 * TNT, portals, and every block of ours or another mod's that wants flint and steel). The iron is an iron (or steel)
 * ingot, or any iron or steel tool or weapon; the tool wears by one a light, as flint and steel would, and an ingot never
 * does. The flint almost never breaks ({@link FirstTools#FLINT_CHIP_CHANCE}).
 * <p>
 * Which hands: flint in the main hand and the iron in the off hand, or an iron ingot in the main hand and flint in the off
 * hand. An iron tool in the main hand keeps its own use (an axe still strips, a sword still guards).
 * <p>
 * How: the server runs the click with a flint and steel standing in the clicking hand for that one call
 * ({@code mixin/FlintIronUseMixin}), so every check for flint and steel, ours, vanilla's and other mods', sees one; then
 * the hand gets its own item back and the stand-in's wear goes onto the iron. Flint and steel itself has no recipe
 * ({@code tinkering/Uncraftable}) and comes out of every loot table as plain flint; one already held still works.
 */
public final class FlintAndIron {
	private static final TagKey<Item> IRON_INGOTS = TagKey.create(Registries.ITEM, Identifier.fromNamespaceAndPath("c", "ingots/iron"));
	private static final TagKey<Item> STEEL_INGOTS = TagKey.create(Registries.ITEM, Identifier.fromNamespaceAndPath("c", "ingots/steel"));

	private FlintAndIron() {
	}

	public static void init() {
		// no flint and steel in any chest, barrel or drop: the flint is left
		LootTableEvents.MODIFY_DROPS.register((table, context, drops) -> drops.replaceAll(stack -> stack.is(Items.FLINT_AND_STEEL)
			? new ItemStack(Items.FLINT, stack.getCount()) : stack));
		// a creeper is lit as flint and steel lights one
		UseEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
			if (player.isSpectator() || !(entity instanceof Creeper creeper) || creeper.isIgnited() || ironHand(player, hand) == null) {
				return InteractionResult.PASS;
			}
			if (player instanceof ServerPlayer server) {
				level.playSound(null, creeper.getX(), creeper.getY(), creeper.getZ(), SoundEvents.FLINTANDSTEEL_USE, SoundSource.PLAYERS, 1.0F,
					0.9F + level.getRandom().nextFloat() * 0.2F);
				creeper.ignite();
				struck(server, 1);
			}
			player.swing(hand, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
			return InteractionResult.SUCCESS;
		});
	}

	/** An iron or steel ingot, or an iron or steel tool or weapon. */
	public static boolean iron(ItemStack stack) {
		if (stack.is(Items.IRON_INGOT) || stack.is(IRON_INGOTS) || stack.is(STEEL_INGOTS)) {
			return true;
		}
		if (stack.isEmpty() || !(stack.has(DataComponents.TOOL) || stack.has(DataComponents.WEAPON) || stack.is(Items.SHEARS)
			|| stack.getItem() instanceof TinkerTool)) {
			return false;
		}
		if (stack.getItem() instanceof TinkerTool) {
			// the head (the first part) is what strikes
			List<TinkerMaterial> materials = ToolStats.materials(stack);
			return !materials.isEmpty() && irony(materials.getFirst().id);
		}
		if (stack.is(Items.SHEARS)) {
			return true;
		}
		return irony(BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath());
	}

	/** A name with "iron" or "steel" as one of its words ({@code iron_axe}, {@code knife.iron}, {@code bog_iron}). */
	private static boolean irony(String name) {
		for (String word : name.split("[_./]")) {
			if (word.equals("iron") || word.equals("steel")) {
				return true;
			}
		}
		return false;
	}

	/** An iron ingot (or steel), not a tool: what may be held in the main hand to strike with flint in the off hand. */
	private static boolean ingot(ItemStack stack) {
		return stack.is(Items.IRON_INGOT) || stack.is(IRON_INGOTS) || stack.is(STEEL_INGOTS);
	}

	/** Flint and iron in the two hands, set to strike. */
	public static boolean striking(Player player) {
		ItemStack main = player.getMainHandItem(), off = player.getOffhandItem();
		return main.is(Items.FLINT) && iron(off) || ingot(main) && off.is(Items.FLINT);
	}

	/**
	 * If a click with {@code hand} strikes flint on iron, the hand that holds the iron (whose wear a light costs), else
	 * null. Only the main hand clicks to strike: the off hand's own click is left alone.
	 */
	public static @Nullable InteractionHand ironHand(Player player, InteractionHand hand) {
		if (hand != InteractionHand.MAIN_HAND || !striking(player)) {
			return null;
		}
		return player.getMainHandItem().is(Items.FLINT) ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
	}

	/**
	 * Runs {@code use} (the server's block click) with a flint and steel in {@code hand} if the player strikes flint on
	 * iron, else as it is. The hand's own stack comes back after; what the stand-in wore goes onto the iron.
	 */
	public static InteractionResult strike(ServerPlayer player, InteractionHand hand, ItemStack held,
		java.util.function.Function<ItemStack, InteractionResult> use) {
		if (ironHand(player, hand) == null || player.isSpectator()) {
			return use.apply(held);
		}
		ItemStack own = player.getItemInHand(hand);
		ItemStack steel = new ItemStack(Items.FLINT_AND_STEEL);
		player.setItemInHand(hand, steel);
		InteractionResult result;
		try {
			result = use.apply(steel);
		} finally {
			ItemStack now = player.getItemInHand(hand);
			if (now != steel && !now.isEmpty() && !now.is(Items.FLINT_AND_STEEL)) {
				// something swapped the hand for its own item: keep it
				player.getInventory().placeItemBackInInventory(now, net.minecraft.util.Prediction.SERVER_ONLY);
			}
			player.setItemInHand(hand, own);
		}
		int worn = steel.isEmpty() ? 1 : steel.getDamageValue();
		if (worn > 0) {
			struck(player, worn);
		}
		return result;
	}

	/** {@code player} lit something by flint on iron: the iron tool wears, and the flint very seldom splits. */
	private static void struck(ServerPlayer player, int wear) {
		if (player.getAbilities().instabuild) {
			return;
		}
		InteractionHand ironHand = player.getMainHandItem().is(Items.FLINT) ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
		ItemStack iron = player.getItemInHand(ironHand);
		if (iron.isDamageableItem()) {
			iron.hurtAndBreak(wear, player, ironHand);
		}
		ItemStack flint = player.getItemInHand(ironHand == InteractionHand.MAIN_HAND ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND);
		if (flint.is(Items.FLINT) && player.getRandom().nextFloat() < FirstTools.FLINT_CHIP_CHANCE) {
			flint.shrink(1);
			player.getInventory().placeItemBackInInventory(new ItemStack(FirstTools.FLINT_SHARD), net.minecraft.util.Prediction.SERVER_ONLY);
		}
	}
}

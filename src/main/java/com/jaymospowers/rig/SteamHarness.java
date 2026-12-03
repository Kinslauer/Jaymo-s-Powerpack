package com.jaymospowers.rig;

import com.jaymospowers.JaymosPowers;
import com.mojang.serialization.Codec;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.ChatFormatting;
import net.minecraft.core.NonNullList;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.SlotAccess;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.inventory.ClickAction;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.level.block.Block;

/**
 * The steam work harness (Andy's picks E2 and E3 from Adventurer's Harness, our own harness and code): the lesser
 * cousin of the Octo Core that the steam towns build for their own miners and builders. Two jointed brass arms on a
 * frame strapped to the back, round a little boiler slung on the spine. They only dig and build: no fighting, no
 * walking, no cables. Andy: "only steam, not sold by the tinkerer". It runs on steam alone (fuel burned in its firebox,
 * never the Rig's charge), and only the steam towns' engineers sell it (Jaymo's Kingdoms' SteamTrades); there's no
 * recipe and the Mad Tinkerer doesn't carry it. The steam towns' builders, miners and tinkers wear their own at work
 * (Kingdoms' SteamHarnesses), so a harness on a non-player is the one in its {@link EquipmentSlot#BODY} slot.
 * <ul>
 * <li><b>Worn</b> in the back slot (the worn panel, or the back-slot swap key), so it goes over any armour.</li>
 * <li><b>J</b> (with no Rig piece on): the arms out and to work, or folded away. <b>Sneak + J</b>: its hold (a tool, twelve
 * blocks, four fuel), with the build shapes and the switch on the hold's own panel. Someone wearing Rig pieces as well
 * finds the same in the Rig menu's arms (Work Arms, Core Hold, the shapes).</li>
 * <li><b>Work</b>: everything the Octo Core's Work Arms do (left click or drag a box to dig it with the hold's tool, right
 * click two corners to build a shape from the hold's blocks; RigOctoWork), with two arms, a shorter reach, a smaller
 * box, slower, and paid in steam. No torch-setter.</li>
 * <li><b>Steam</b>: right click the harness with fuel on the cursor and it goes into the hold; while it's worn the firebox
 * burns it into steam ({@link #STEAM_MAX} at most, a coal is about fifty blocks dug). Out of steam, the arms stop.</li>
 * </ul>
 */
public final class SteamHarness {
	// ---- tuning ----
	/** How many arms it has (the Octo Core's upper pair, RigOcto's arm order 0 and 1). */
	public static final int ARMS = 2;
	/** The most steam it holds, and what each block dug or laid costs. */
	public static final int STEAM_MAX = 600, DIG_STEAM = 3, BUILD_STEAM = 2;
	/** Its reach (blocks from your eyes) digging and building, and its biggest box: blocks a side, blocks in all. */
	public static final double DIG_REACH = 5.0, BUILD_REACH = 6.0;
	public static final int MAX_SIDE = 3, MAX_BOX = 27;
	/** How fast it digs beside the Octo Core's arms (they're the same tool in a slower grip). */
	static final float DIG_SPEED = 0.7F;
	/** The item bar: boiler brass. */
	static final int BAR_COLOR = 0xC89A4A;

	/** On a harness: how much steam it holds (0 to {@link #STEAM_MAX}). */
	public static DataComponentType<Integer> STEAM;
	public static Item HARNESS;
	/** The hold, as the harness has it (no weapon, no tank: RigOctoHoldMenu). */
	public static MenuType<RigOctoHoldMenu> MENU;

	/** Whether the wearer has the arms out and at work (synced to everyone, so the arms are drawn out). */
	public static final AttachmentType<Boolean> WORKING = AttachmentRegistry.create(JaymosPowers.id("steam_harness_working"),
		builder -> builder.syncWith(ByteBufCodecs.BOOL, AttachmentSyncPredicate.all()));

	private SteamHarness() {
	}

	static void init() {
		STEAM = Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, JaymosPowers.id("steam_harness_steam"),
			DataComponentType.<Integer>builder().persistent(Codec.INT).networkSynchronized(ByteBufCodecs.VAR_INT).build());
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, JaymosPowers.id("steam_harness"));
		HARNESS = Registry.register(BuiltInRegistries.ITEM, key, new HarnessItem(new Item.Properties().setId(key).stacksTo(1)));
		MENU = Registry.register(BuiltInRegistries.MENU, JaymosPowers.id("steam_harness_hold"),
			new MenuType<>((id, inventory) -> new RigOctoHoldMenu(id, inventory, true), FeatureFlags.VANILLA_SET));
		net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents.modifyOutputEvent(net.minecraft.world.item.CreativeModeTabs.TOOLS_AND_UTILITIES)
			.register(output -> {
				output.accept(HARNESS);
				ItemStack full = new ItemStack(HARNESS);
				full.set(STEAM, STEAM_MAX);
				output.accept(full);
			});
	}

	/** Whether {@code stack} is a steam harness. */
	public static boolean is(ItemStack stack) {
		return HARNESS != null && stack.is(HARNESS);
	}

	/** The harness {@code entity} wears (a player's in the back slot, anyone else's in the body slot), or empty. */
	public static ItemStack worn(LivingEntity entity) {
		ItemStack stack = entity instanceof Player player ? com.jaymospowers.baubles.Baubles.backOf(player) : entity.getItemBySlot(EquipmentSlot.BODY);
		return is(stack) ? stack : ItemStack.EMPTY;
	}

	/** Whether {@code entity} wears a harness (both sides). */
	public static boolean wears(LivingEntity entity) {
		return !worn(entity).isEmpty();
	}

	/** Whether the harness is what {@code player}'s arms work with: worn, and no Octo Core (which does it all) worn as well. */
	public static boolean in(Player player) {
		return wears(player) && !RigOcto.wears(player);
	}

	/** Whether {@code player}'s harness arms are out and at work (both sides). */
	public static boolean working(Player player) {
		return in(player) && player.getAttachedOrElse(WORKING, false);
	}

	/** How much steam {@code harness} holds. */
	public static int steam(ItemStack harness) {
		return is(harness) ? Mth.clamp(harness.getOrDefault(STEAM, 0), 0, STEAM_MAX) : 0;
	}

	/** The steam left in {@code player}'s harness, as a share of full (0..1). */
	public static float steamShare(Player player) {
		return steam(worn(player)) / (float)STEAM_MAX;
	}

	/** Takes {@code amount} steam from {@code player}'s harness (server); false, with a word, when there isn't that much. */
	static boolean spend(ServerPlayer player, int amount) {
		if (player.isCreative()) {
			return true;
		}
		ItemStack harness = worn(player);
		int have = steam(harness);
		if (have < amount) {
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.steam_harness.no_steam").withStyle(ChatFormatting.GRAY));
			return false;
		}
		harness.set(STEAM, have - amount);
		return true;
	}

	/**
	 * The harness's answer to a Rig menu or J pick when no Octo Core is worn (RigOcto#use): Work Arms (out or in), its hold,
	 * the build shapes. False when it isn't the harness's to answer.
	 */
	static boolean use(ServerPlayer player, int action) {
		if (!in(player)) {
			return false;
		}
		switch (action) {
			case RigOcto.WORK -> toggle(player);
			case RigOcto.HOLD -> openHold(player);
			case RigOcto.PLANE_ENTRY, RigOcto.HOLLOW_PLANE_ENTRY, RigOcto.CIRCLE_ENTRY, RigOcto.RING_ENTRY, RigOcto.STAIRS_ENTRY -> {
				if (!working(player)) {
					toggle(player);
				}
				RigOctoWork.pickShape(player, action - RigOcto.BUILD_BASE);
			}
			default -> {
				return false;
			}
		}
		return true;
	}

	/** The arms out and at work, or folded away. */
	static void toggle(ServerPlayer player) {
		boolean on = !working(player);
		if (on) {
			player.setAttached(WORKING, true);
		} else {
			player.removeAttached(WORKING);
			player.removeAttached(RigOctoWork.SHAPE);
			RigOctoWork.stop(player);
		}
		player.level().playSound(null, player.getX(), player.getY() + 1.0, player.getZ(), on ? SoundEvents.PISTON_EXTEND : SoundEvents.PISTON_CONTRACT,
			SoundSource.PLAYERS, 0.5F, on ? 1.2F : 0.7F);
		player.level().playSound(null, player.getX(), player.getY() + 1.0, player.getZ(), SoundEvents.FIRE_EXTINGUISH, SoundSource.PLAYERS, 0.25F, 1.6F);
		player.sendOverlayMessage(Component.translatable(on ? "message.jaymospowers.steam_harness.on" : "message.jaymospowers.steam_harness.off")
			.withStyle(ChatFormatting.GOLD));
		if (on && !RigOctoWork.isTool(RigOctoWork.hold(worn(player)).get(RigOctoWork.TOOL))) {
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.rig_octo.no_tool").withStyle(ChatFormatting.GRAY));
		}
	}

	/** Opens the worn harness's hold. */
	static void openHold(ServerPlayer player) {
		player.openMenu(new SimpleMenuProvider((id, inventory, p) -> new RigOctoHoldMenu(id, inventory, player, true),
			Component.translatable("gui.jaymospowers.steam_harness_hold")));
	}

	/** Every tick for every player (from RigOcto's tick): the arms put away when the harness comes off. */
	static void tick(ServerPlayer player) {
		if (player.hasAttached(WORKING) && !in(player)) {
			player.removeAttached(WORKING);
		}
	}

	/** The firebox: one fuel from the hold burned into steam, once there's room for all of it. */
	static void burn(ServerPlayer player) {
		ItemStack harness = worn(player);
		if (harness.isEmpty()) {
			return;
		}
		NonNullList<ItemStack> items = RigOctoWork.hold(harness);
		for (int i = RigOctoWork.FUEL; i < RigOctoWork.FUEL + RigOctoWork.FUEL_SLOTS; i++) {
			ItemStack fuel = items.get(i);
			if (fuel.isEmpty() || !RigOctoWork.isFuel(fuel)) {
				continue;
			}
			int steam = Math.min(RigOctoWork.fuelCharge(fuel), STEAM_MAX);
			if (steam(harness) + steam > STEAM_MAX) {
				return;
			}
			ItemStack left = fuel.getItem().getCraftingRemainder() == null ? ItemStack.EMPTY : fuel.getItem().getCraftingRemainder().create();
			fuel.shrink(1);
			RigOctoWork.setHold(harness, items);
			harness.set(STEAM, steam(harness) + steam);
			if (!left.isEmpty() && !player.getInventory().add(left)) {
				Block.popResource(player.level(), player.blockPosition(), left);
			}
			player.level().playSound(null, player.getX(), player.getY() + 1.0, player.getZ(), SoundEvents.FURNACE_FIRE_CRACKLE, SoundSource.PLAYERS, 0.6F, 1.0F);
			return;
		}
	}

	/** The harness: its steam shown as the item bar and in its tooltip; fuel right clicked onto it goes into its hold. */
	public static final class HarnessItem extends Item {
		HarnessItem(Properties properties) {
			super(properties);
		}

		@Override
		public boolean overrideOtherStackedOnMe(ItemStack stack, ItemStack other, Slot slot, ClickAction action, Player player, SlotAccess carried) {
			if (action != ClickAction.SECONDARY || !slot.allowModification(player)) {
				return false;
			}
			return RigOctoWork.isFuel(other) && RigOctoWork.loadFuel(stack, other);
		}

		@Override
		public boolean isBarVisible(ItemStack stack) {
			return true;
		}

		@Override
		public int getBarWidth(ItemStack stack) {
			return Math.round(13.0F * steam(stack) / STEAM_MAX);
		}

		@Override
		public int getBarColor(ItemStack stack) {
			return BAR_COLOR;
		}

		@Override
		public void appendHoverText(ItemStack stack, Item.TooltipContext context, TooltipDisplay display, Consumer<Component> builder, TooltipFlag flag) {
			builder.accept(Component.translatable("item.jaymospowers.steam_harness.steam", Math.round(steam(stack) * 100.0F / STEAM_MAX))
				.withStyle(ChatFormatting.GOLD));
			builder.accept(Component.translatable("item.jaymospowers.steam_harness.what").withStyle(ChatFormatting.GRAY));
			builder.accept(Component.translatable("item.jaymospowers.steam_harness.keys").withStyle(ChatFormatting.DARK_AQUA));
			builder.accept(Component.translatable("item.jaymospowers.steam_harness.fuel").withStyle(ChatFormatting.DARK_GRAY));
		}
	}
}

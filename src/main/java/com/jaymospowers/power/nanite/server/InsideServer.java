package com.jaymospowers.power.nanite.server;

import com.jaymoskitchen.corpse.PlayerCorpses;
import com.jaymospowers.core.ArmourWear;
import com.jaymospowers.power.nanite.NaniteBody;
import com.jaymospowers.power.nanite.Txt;
import com.jaymospowers.power.nanite.form.Inside;
import com.jaymospowers.power.nanite.form.InsideKind;
import com.jaymospowers.power.nanite.form.NanoAttachments;
import com.jaymospowers.power.nanite.form.NanoFeatures;
import com.jaymospowers.power.nanite.form.NanoState;
import com.jaymospowers.power.nanite.item.NanoItems;
import com.jaymospowers.power.nanite.net.NanoPayloads;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Prediction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.item.enchantment.EnchantmentEffectComponents;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.level.gamerules.GameRules;
import org.jspecify.annotations.Nullable;

/**
 * The world's side of taking things in (see {@link Inside}): in and out, swapping, the switch, what happens to it all when
 * the nanites come out or you die, and Mending on it. Forming it in a hand is {@link InsideHand}'s.
 */
public final class InsideServer {
	private InsideServer() {
	}

	/** Dying wears each thing inside by this share of its full durability, as the nanites rebuild you. */
	public static final int DEATH_WEAR = 10;

	public static void init() {
		ServerPlayNetworking.registerGlobalReceiver(NanoPayloads.InsideAct.TYPE, (payload, context) -> {
			final ServerPlayer player = context.player();
			switch (payload.act()) {
				case NanoPayloads.InsideAct.TAKE_IN -> takeIn(player);
				case NanoPayloads.InsideAct.TAKE_OUT -> takeOut(player, InsideKind.byOrdinal(payload.value()));
				case NanoPayloads.InsideAct.FORM -> InsideHand.form(player, InsideKind.byOrdinal(payload.value()));
				case NanoPayloads.InsideAct.KEEP -> keep(player, payload.value() != 0);
				case NanoPayloads.InsideAct.POCKET -> PocketServer.open(player);
				case NanoPayloads.InsideAct.KEY -> key(player);
				default -> {
				}
			}
		});
		InsideHand.init();
	}

	/**
	 * The suit key while crouching: something formed in a hand goes back in, a real thing held is taken in, an empty hand
	 * forms the last thing again; with none of those, it's the suit's key as ever.
	 */
	public static void key(final ServerPlayer player) {
		if (InsideHand.putAway(player)) {
			return;
		}
		final InteractionHand hand = takeable(player);
		if (hand != null) {
			takeIn(player);
		} else if (!player.getMainHandItem().isEmpty() || !InsideHand.again(player)) {
			NanoServer.act(player, NanoPayloads.Action.SUIT);
		}
	}

	/** The hand holding something the nanites can take in (the main hand first), or null. */
	private static @Nullable InteractionHand takeable(final Player player) {
		if (!player.getMainHandItem().isEmpty()) {
			return InsideKind.of(player.getMainHandItem()) != null ? InteractionHand.MAIN_HAND : null;
		}
		return InsideKind.of(player.getOffhandItem()) != null ? InteractionHand.OFF_HAND : null;
	}

	// ------------------------------------------------------------------ in

	/** The nanites take in what's held, or, with one of its kind inside already, swap the two (that one comes out into the hand). */
	public static void takeIn(final ServerPlayer player) {
		final NanoState state = NanoAttachments.get(player);
		if (player.isSpectator() || !state.absorbed() || com.jaymospowers.power.nanite.unbound.Unbound.shaken(player)) {
			return;
		}
		if (!state.feature(NanoFeatures.TOOLS)) {
			player.sendOverlayMessage(Txt.t("inside.tools_off", "Your nanites need their tools switched on to take things in"));
			return;
		}
		if (InsideHand.putAway(player)) {
			return; // (it's one of theirs already: back in it goes)
		}
		final InteractionHand hand = takeable(player);
		if (hand == null) {
			player.sendOverlayMessage(player.getMainHandItem().isEmpty()
				? Txt.t("inside.hold_something", "Hold a tool, weapon, shield, bow, shulker box, elytra or lightning rod for them to take in")
				: Txt.t("inside.cant_take", "Your nanites can't take that in"));
			return;
		}
		final ItemStack held = player.getItemInHand(hand);
		final InsideKind kind = InsideKind.of(held);
		if (player.isUsingItem() && player.getUsedItemHand() == hand) {
			player.stopUsingItem();
		}
		if (kind == InsideKind.SHULKER_BOX) {
			PocketServer.closeIfOpen(player);
		}
		InsideHand.recall(player, kind); // (one of its kind formed somewhere: home first, so it's whole when it comes out)
		final Inside inside = Inside.of(player);
		final ItemStack coming = held.split(1);
		final ItemStack going = inside.get(kind).copy();
		Inside.set(player, inside.with(kind, coming));
		final boolean toHand = !going.isEmpty() && held.isEmpty();
		if (toHand) {
			player.setItemInHand(hand, going);
		} else if (!going.isEmpty()) {
			give(player, going);
		}
		player.sendOverlayMessage(going.isEmpty() ? Txt.t("inside.took_in", "Your nanites took in %s", coming.getHoverName())
			: Txt.t("inside.swapped", "Your nanites took in %s and gave back %s", coming.getHoverName(), going.getHoverName()));
		fx(player, coming, going, hand == InteractionHand.OFF_HAND, toHand);
		NaniteBody.event("[nanotech] {} took in {}{}", player.getName().getString(), coming.getHoverName().getString(),
			going.isEmpty() ? "" : " (gave back " + going.getHoverName().getString() + ")");
	}

	// ------------------------------------------------------------------ out, one at a time

	/** This one out for real, into your hand if it's empty, or your inventory. */
	public static void takeOut(final ServerPlayer player, final InsideKind kind) {
		if (player.isSpectator() || !NanoAttachments.get(player).absorbed()) {
			return;
		}
		if (kind == InsideKind.SHULKER_BOX) {
			PocketServer.closeIfOpen(player);
		}
		InsideHand.recall(player, kind);
		final Inside inside = Inside.of(player);
		final ItemStack stack = inside.get(kind);
		if (stack.isEmpty()) {
			return;
		}
		final ItemStack out = stack.copy();
		final boolean toHand = player.getMainHandItem().isEmpty();
		if (toHand) {
			player.setItemInHand(InteractionHand.MAIN_HAND, out);
		} else if (!player.getInventory().add(out) || !out.isEmpty()) {
			player.sendOverlayMessage(Txt.t("inside.no_room", "No room in your inventory for %s", stack.getHoverName()));
			return;
		}
		Inside.set(player, inside.with(kind, ItemStack.EMPTY));
		player.sendOverlayMessage(Txt.t("inside.took_out", "Took out %s", stack.getHoverName()));
		fx(player, ItemStack.EMPTY, stack, false, toHand);
	}

	/** The "Keep things with nanites" switch. */
	public static void keep(final ServerPlayer player, final boolean on) {
		if (!NanoAttachments.get(player).absorbed()) {
			return;
		}
		Inside.set(player, Inside.of(player).withKeep(on));
		player.sendOverlayMessage(on
			? Txt.t("inside.keep_on", "Taking your nanites out, what's inside them now stays with them")
			: Txt.t("inside.keep_off", "Taking your nanites out, what's inside them now comes out into your inventory"));
	}

	// ------------------------------------------------------------------ the nanites come out (or go back in)

	/**
	 * The nanites are coming out as this item: what was inside comes out into the inventory, or stays with them on the item
	 * (the keep switch on, or no room for it). Nothing ever drops.
	 */
	public static void out(final ServerPlayer player, final ItemStack nanites) {
		PocketServer.closeIfOpen(player);
		InsideHand.recallAll(player);
		final Inside inside = Inside.of(player);
		if (inside.isEmpty()) {
			return;
		}
		Inside.set(player, inside.emptied());
		final List<ItemStack> kept = new ArrayList<>();
		// (one empty slot is left for the Nanites item itself, which goes in after)
		int room = Math.max(0, Inside.freeSlots(player) - 1);
		for (ItemStack stack : inside.nonEmpty()) {
			final ItemStack out = stack.copy();
			if (!inside.keep() && room > 0 && player.getInventory().add(out) && out.isEmpty()) {
				room--;
			} else {
				kept.add(out);
			}
		}
		carry(nanites, kept);
	}

	/** The nanites are gone for good (wild ones, starved out): what was inside comes out, at your feet if there's no room. */
	public static void handBack(final ServerPlayer player) {
		PocketServer.closeIfOpen(player);
		InsideHand.recallAll(player);
		final Inside inside = Inside.of(player);
		if (!inside.isEmpty()) {
			Inside.set(player, inside.emptied());
			for (ItemStack stack : inside.nonEmpty()) {
				give(player, stack.copy());
			}
		}
	}

	/** What a Nanites item carries from now on: none for an empty list. One that carries things never stacks. */
	public static void carry(final ItemStack nanites, final List<ItemStack> items) {
		if (items.isEmpty()) {
			nanites.remove(NanoItems.CARRIED);
			// (set to its own value, the item's override goes)
			nanites.set(DataComponents.MAX_STACK_SIZE, nanites.getItem().components().getOrDefault(DataComponents.MAX_STACK_SIZE, 1));
		} else {
			nanites.set(NanoItems.CARRIED, ItemContainerContents.fromItems(items));
			nanites.set(DataComponents.MAX_STACK_SIZE, 1);
		}
	}

	/** Is this a Nanites item carrying things? */
	public static boolean carries(final ItemStack stack) {
		return !carried(stack).isEmpty();
	}

	/** What a Nanites item carries (copies). */
	public static List<ItemStack> carried(final ItemStack nanites) {
		final ItemContainerContents contents = nanites.get(NanoItems.CARRIED);
		return contents == null ? List.of() : contents.nonEmptyItemCopyStream().toList();
	}

	/** Absorbing a Nanites item that carries things: they go back inside, each as its kind, and the item is left without them. */
	public static void absorbed(final ServerPlayer player, final ItemStack nanites) {
		final List<ItemStack> items = carried(nanites);
		if (items.isEmpty()) {
			return;
		}
		Inside inside = Inside.of(player);
		for (ItemStack stack : items) {
			final InsideKind kind = InsideKind.of(stack);
			if (kind == null || inside.has(kind)) {
				give(player, stack);
			} else {
				inside = inside.with(kind, stack);
			}
		}
		Inside.set(player, inside);
		carry(nanites, List.of());
	}

	// ------------------------------------------------------------------ dying

	/**
	 * About to drop what they carry, dying. What was formed goes back in. Where inventories drop, the tools inside stay inside
	 * and come back with you, each worn a tenth (never past its last use); anything with Curse of Vanishing is gone; and the
	 * shulker box comes out, for the cocoon or the body ({@link #box}, {@link #dropped}). Where inventories are kept, all stays.
	 */
	public static void dying(final ServerPlayer player) {
		PocketServer.closeIfOpen(player);
		InsideHand.recallAll(player);
		final Inside inside = Inside.of(player);
		if (inside.isEmpty() || player.level().getGameRules().get(GameRules.KEEP_INVENTORY)) {
			return;
		}
		Inside kept = inside;
		for (InsideKind kind : InsideKind.values()) {
			final ItemStack stack = inside.get(kind);
			if (stack.isEmpty()) {
				continue;
			}
			if (EnchantmentHelper.has(stack, EnchantmentEffectComponents.PREVENT_EQUIPMENT_DROP)) {
				kept = kept.with(kind, ItemStack.EMPTY);
			} else if (kind == InsideKind.SHULKER_BOX) {
				BOX.put(player.getUUID(), stack.copy());
				kept = kept.with(kind, ItemStack.EMPTY);
			} else if (stack.isDamageableItem()) {
				final ItemStack worn = stack.copy();
				final int most = worn.getMaxDamage();
				worn.setDamageValue(Math.max(worn.getDamageValue(), Math.min(most - 1, worn.getDamageValue() + Math.max(1, most / DEATH_WEAR))));
				kept = kept.with(kind, worn);
			}
		}
		Inside.set(player, kept);
	}

	/** The boxes of players dying this very moment, on their way out of them. */
	private static final Map<UUID, ItemStack> BOX = new HashMap<>();

	/** The box this dying player had inside, for a cocoon to take along (EMPTY: none, or it's gone somewhere already). */
	static ItemStack box(final ServerPlayer player) {
		return BOX.getOrDefault(player.getUUID(), ItemStack.EMPTY);
	}

	/** The cocoon took it. */
	static void boxTaken(final ServerPlayer player) {
		BOX.remove(player.getUUID());
	}

	/** Their things have gone where they go: the box that was inside follows them, onto the body (and so into its cocoon), or drops. */
	public static void dropped(final ServerPlayer player) {
		final ItemStack box = BOX.remove(player.getUUID());
		if (box == null || PlayerCorpses.keepWith(player, box, 0)) {
			return;
		}
		final ItemEntity item = player.createItemStackToDrop(box, true, false);
		if (item != null) {
			player.level().addFreshEntity(item);
		}
	}

	// ------------------------------------------------------------------ wear

	/** Something inside was just worn (or mended) where it lies: saved and sent like any other change. */
	public static void touched(final Player player) {
		if (player instanceof ServerPlayer server) {
			Inside.set(server, Inside.of(player).refreshed());
		}
	}

	/**
	 * Experience picked up: Mending on something inside mends it, the way Mending on something you wear does (a random one of
	 * those that need it; one formed in a hand mends there). Not in a fight, as with armor. Returns the experience left over.
	 */
	public static int mendWithExperience(final ServerPlayer player, final int amount) {
		if (amount <= 0 || !NanoAttachments.get(player).absorbed() || Inside.of(player).isEmpty() || ArmourWear.inCombat(player)) {
			return amount;
		}
		final int out = InsideHand.out(player);
		final Inside inside = Inside.of(player);
		final List<ItemStack> worn = new ArrayList<>();
		for (InsideKind kind : InsideKind.values()) {
			final ItemStack stack = inside.get(kind);
			if (stack.isDamaged() && (out & 1 << kind.ordinal()) == 0 && EnchantmentHelper.has(stack, EnchantmentEffectComponents.REPAIR_WITH_XP)) {
				worn.add(stack);
			}
		}
		if (worn.isEmpty()) {
			return amount;
		}
		final ServerLevel level = player.level();
		final ItemStack stack = worn.get(player.getRandom().nextInt(worn.size()));
		final int repair = EnchantmentHelper.modifyDurabilityToRepairFromXp(level, stack, amount);
		final int mended = Math.min(repair, stack.getDamageValue());
		if (mended <= 0) {
			return amount;
		}
		stack.setDamageValue(stack.getDamageValue() - mended);
		touched(player);
		return Math.max(0, amount - Math.max(1, mended * amount / repair));
	}

	// ------------------------------------------------------------------ helpers

	/** Tells this player's game and everyone's who can see them: a thing going in, coming out, or both (TakeLook). */
	static void fx(final ServerPlayer player, final ItemStack in, final ItemStack out, final boolean offHand, final boolean toHand) {
		final NanoPayloads.InsideFx fx = new NanoPayloads.InsideFx(player.getId(), in.isEmpty() ? ItemStack.EMPTY : Inside.lookOf(in),
			out.isEmpty() ? ItemStack.EMPTY : Inside.lookOf(out), offHand, toHand);
		final Set<ServerPlayer> watchers = new HashSet<>(PlayerLookup.tracking(player));
		watchers.add(player);
		for (ServerPlayer watcher : watchers) {
			if (ServerPlayNetworking.canSend(watcher, NanoPayloads.InsideFx.TYPE)) {
				ServerPlayNetworking.send(watcher, fx);
			}
		}
	}

	private static void give(final ServerPlayer player, final ItemStack stack) {
		if (!player.getInventory().add(stack) && !stack.isEmpty()) {
			player.drop(stack, false, Prediction.SERVER_ONLY);
		}
	}
}

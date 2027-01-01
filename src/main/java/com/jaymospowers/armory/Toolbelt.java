package com.jaymospowers.armory;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.baubles.Baubles;
import com.jaymospowers.compat.ToolBeltCompat;
import com.mojang.serialization.Codec;
import io.netty.buffer.ByteBuf;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Containers;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.gamerules.GameRules;

/**
 * The tool belt everyone has (Andy, 2026-12-01: "make the toolbelt a standard function, for a base of 2 items, so everyone
 * can store a sword and shield or bow, or give them a quick way to access bare hands for fighting"). Every player carries
 * {@link #BASE} slots at the belt with no belt item worn ({@link #SLOTS}, saved); a Traveler Tool Belt worn in the Baubles
 * belt slot adds its own slots after them ({@link ToolBeltCompat}). The toolbelt menu ({@code client/armory/ToolbeltScreen},
 * Tab held) shows bare hands and every slot; a pick ({@link Pick}) brings that slot's thing to hand, putting what's held
 * in its place, or puts what's held into an empty slot. A tap of Tab enters combat mode and draws for it ({@link #DRAW}),
 * and the next tap leaves it and puts what's held away ({@link #HANDS}). A shield comes out to the off hand. Bare hands put the held thing
 * (and an off-hand shield or weapon) back on the belt where there's room, else an empty hotbar slot is selected. What the
 * base slots hold is drawn on the body with the hotbar's weapons ({@link BodyWeapons}), weighs on the pack
 * ({@code PackWeight}) and drops where you die unless keepInventory holds, like the worn baubles.
 * <p>Slot numbers, on the wire and in {@link #all}: 0 and 1 the base slots, 2 on the worn belt's slots, {@link #HANDS} bare
 * hands, {@link #DRAW} arming for a fight.
 */
public final class Toolbelt {
	/** How many slots everyone's belt has with no belt worn. */
	public static final int BASE = 2;
	/** In a {@link Pick}: bare hands. */
	public static final int HANDS = -1;
	/** In a {@link Pick}: a tap of the key going into combat mode, the belt's weapon and shield to hand ({@link #draw}). */
	public static final int DRAW = -2;
	/** From {@link #drawSlot}: nothing to draw. */
	public static final int NONE = -3;

	/**
	 * On a player: the belt slot last drawn from or hung on (by the menu, a tap or the weapon wheel), which a tap draws from
	 * first. Saved, and synced to the wearer.
	 */
	public static final AttachmentType<Integer> LAST = AttachmentRegistry.create(JaymosPowers.id("toolbelt_last"),
		builder -> builder.persistent(Codec.INT).copyOnDeath().syncWith(ByteBufCodecs.VAR_INT, AttachmentSyncPredicate.targetOnly()));

	/** On a player: the base slots (saved, synced to the wearer, who sees them in the menu). Absent when both are empty. */
	public static final AttachmentType<List<ItemStack>> SLOTS = AttachmentRegistry.create(JaymosPowers.id("toolbelt"),
		builder -> builder.persistent(ItemStack.OPTIONAL_CODEC.listOf()).copyOnDeath()
			.syncWith(ItemStack.OPTIONAL_LIST_STREAM_CODEC, AttachmentSyncPredicate.targetOnly()));

	/** Client → server: bring belt slot {@code slot} to hand (or put what's held in it), or {@link #HANDS}, or {@link #DRAW}. */
	public record Pick(int slot) implements CustomPacketPayload {
		public static final Type<Pick> TYPE = new Type<>(JaymosPowers.id("toolbelt_pick"));
		public static final StreamCodec<ByteBuf, Pick> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Pick::slot, Pick::new);

		@Override
		public Type<Pick> type() {
			return TYPE;
		}
	}

	private Toolbelt() {
	}

	public static void init() {
		PayloadTypeRegistry.serverboundPlay().register(Pick.TYPE, Pick.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Pick.TYPE, (payload, context) -> pick(context.player(), payload.slot()));
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (entity instanceof ServerPlayer player && !player.level().getGameRules().get(GameRules.KEEP_INVENTORY)) {
				dropAll(player);
			}
		});
	}

	/** The base slots, always {@link #BASE} long (copies of the list, the stacks themselves). Server, and the wearer's client. */
	public static List<ItemStack> base(Player player) {
		List<ItemStack> saved = player.getAttached(SLOTS);
		List<ItemStack> out = new ArrayList<>(BASE);
		for (int i = 0; i < BASE; i++) {
			out.add(saved != null && i < saved.size() ? saved.get(i) : ItemStack.EMPTY);
		}
		return out;
	}

	/** Every belt slot in menu order: the base slots, then the worn belt's (a hip purse or lantern counts as empty). */
	public static List<ItemStack> all(Player player) {
		List<ItemStack> out = base(player);
		out.addAll(ToolBeltCompat.tools(player));
		return out;
	}

	private static void setBase(ServerPlayer player, List<ItemStack> stacks) {
		if (stacks.stream().allMatch(ItemStack::isEmpty)) {
			player.removeAttached(SLOTS);
		} else {
			player.setAttached(SLOTS, Collections.unmodifiableList(new ArrayList<>(stacks)));
		}
	}

	/**
	 * Whether a base slot takes {@code stack}: one thing that doesn't stack (a sword, a shield, a bow, a tool), or what a
	 * worn belt would take; never a belt, nor a hip purse or lantern (those work from a worn belt only).
	 */
	public static boolean fits(ItemStack stack) {
		return !stack.isEmpty() && !com.jaymospowers.power.nanite.server.InsideHand.is(stack) && !ToolBeltCompat.isBelt(stack) && !Baubles.hipItem(stack)
			&& (stack.getMaxStackSize() == 1 || ToolBeltCompat.holds(stack));
	}

	/** Whether {@code stack} comes out of the belt to the off hand: a shield. */
	public static boolean offHand(ItemStack stack) {
		return BodyWeapons.kind(stack) == BodyWeapons.Kind.SHIELD;
	}

	/** Whether {@code stack} is something to fight with in the main hand: a weapon the body carries, not a shield or a plain tool. */
	private static boolean arms(ItemStack stack) {
		BodyWeapons.Kind kind = BodyWeapons.kind(stack);
		return com.jaymospowers.fight.Swing.fights(stack) || kind != null && kind != BodyWeapons.Kind.SHIELD && kind != BodyWeapons.Kind.TOOL;
	}

	/** The belt slot a tap draws a weapon from: the one last used ({@link #LAST}) if it holds one, else the first that does, else {@link #NONE}. */
	public static int drawSlot(Player player) {
		List<ItemStack> all = all(player);
		Integer last = player.getAttached(LAST);
		if (last != null && last >= 0 && last < all.size() && arms(all.get(last))) {
			return last;
		}
		for (int i = 0; i < all.size(); i++) {
			if (arms(all.get(i))) {
				return i;
			}
		}
		return NONE;
	}

	/**
	 * Arming for a fight, what {@link #hands} puts away coming back: the belt's weapon to hand unless one is held already, and
	 * its shield to an empty off hand. With neither on the belt nothing changes: you fight with what you hold.
	 */
	private static void draw(ServerPlayer player) {
		int weapon = arms(player.getMainHandItem()) ? NONE : drawSlot(player);
		if (weapon != NONE) {
			pick(player, weapon);
		}
		if (!player.getOffhandItem().isEmpty()) {
			return;
		}
		List<ItemStack> all = all(player);
		for (int i = 0; i < all.size(); i++) {
			if (offHand(all.get(i))) {
				if (drawToOffHand(player, i) && weapon == NONE) {
					sound(player, true);
				}
				return;
			}
		}
	}

	static void pick(ServerPlayer player, int slot) {
		if (player.isSpectator() || !player.isAlive() || player.isUsingItem()) {
			return;
		}
		if (slot == DRAW) {
			draw(player);
			return;
		}
		if (slot == HANDS) {
			// (Andy, 2026-12-17) a weapon put away by bare hands with combat mode off is standing down (fight.StandDown)
			ItemStack had = !player.getMainHandItem().isEmpty() ? player.getMainHandItem().copy() : player.getOffhandItem().copy();
			hands(player);
			com.jaymospowers.fight.StandDown.holstered(player, had);
		} else if (slot >= 0 && slot < BASE) {
			baseSlot(player, slot);
		} else if (slot >= BASE) {
			wornSlot(player, slot - BASE);
		}
	}

	/**
	 * Puts {@code stack} in base slot {@code slot} and gives back what was there: the four-pistol string swapping a spent
	 * pistol in the hand for a loaded one from the belt ({@link FlintlockString}).
	 */
	static ItemStack exchangeBase(ServerPlayer player, int slot, ItemStack stack) {
		List<ItemStack> base = base(player);
		ItemStack stored = base.get(slot);
		base.set(slot, stack);
		setBase(player, base);
		return stored;
	}

	/**
	 * Takes belt slot {@code slot}'s thing (numbered as in {@link #all}) into {@code player}'s empty off hand: the partner the
	 * grip switch draws for a weapon too light for both hands ({@code combat.DualWield}; Andy, 2026-12-18: "GRIP switching
	 * doesnt account for weapons in the toolbelt"). False if the off hand isn't empty or the slot has nothing to give.
	 */
	public static boolean drawToOffHand(ServerPlayer player, int slot) {
		if (!player.getOffhandItem().isEmpty() || slot < 0) {
			return false;
		}
		if (slot < BASE) {
			List<ItemStack> base = base(player);
			ItemStack stored = base.get(slot);
			if (stored.isEmpty()) {
				return false;
			}
			base.set(slot, ItemStack.EMPTY);
			setBase(player, base);
			player.setItemInHand(InteractionHand.OFF_HAND, stored);
			player.containerMenu.broadcastChanges();
			return true;
		}
		List<ItemStack> tools = ToolBeltCompat.tools(player);
		if (slot - BASE >= tools.size() || tools.get(slot - BASE).isEmpty()) {
			return false;
		}
		// (the belt mod's own swap, into the off hand)
		ToolBeltCompat.swap(player, slot - BASE, InteractionHand.OFF_HAND);
		return !player.getOffhandItem().isEmpty();
	}

	/**
	 * Hangs {@code player}'s off-hand thing on the belt: on slot {@code prefer} (numbered as in {@link #all}; -1 for none) if
	 * that is empty and takes it, else on the first empty slot that does. The slot it went on, or -1 when nowhere.
	 */
	public static int stowOffHand(ServerPlayer player, int prefer) {
		ItemStack off = player.getOffhandItem();
		if (off.isEmpty()) {
			return -1;
		}
		List<ItemStack> all = all(player);
		if (prefer >= 0 && prefer < all.size() && all.get(prefer).isEmpty() && hangs(player, prefer, off)) {
			hangOff(player, prefer);
			return player.getOffhandItem().isEmpty() ? prefer : -1;
		}
		for (int i = 0; i < all.size(); i++) {
			if (all.get(i).isEmpty() && hangs(player, i, off)) {
				hangOff(player, i);
				return player.getOffhandItem().isEmpty() ? i : -1;
			}
		}
		return -1;
	}

	/** Whether empty belt slot {@code slot} would take {@code stack}. */
	private static boolean hangs(Player player, int slot, ItemStack stack) {
		return slot < BASE ? fits(stack) : ToolBeltCompat.holds(stack) && !Baubles.hipItem(stack) && !ToolBeltCompat.hipItemIn(player, slot - BASE);
	}

	/** Puts the off hand's thing on empty belt slot {@code slot}. */
	private static void hangOff(ServerPlayer player, int slot) {
		if (slot < BASE) {
			List<ItemStack> base = base(player);
			base.set(slot, player.getOffhandItem());
			player.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
			setBase(player, base);
			player.containerMenu.broadcastChanges();
		} else {
			ToolBeltCompat.swap(player, slot - BASE, InteractionHand.OFF_HAND);
		}
	}

	/** A base slot: its thing to hand (a shield to the off hand) and the held thing into it, or the held thing into it when empty. */
	private static void baseSlot(ServerPlayer player, int slot) {
		List<ItemStack> base = base(player);
		ItemStack stored = base.get(slot);
		if (stored.isEmpty()) {
			// put away: the main hand's, else an off-hand shield
			InteractionHand hand = !player.getMainHandItem().isEmpty() ? InteractionHand.MAIN_HAND
				: offHand(player.getOffhandItem()) ? InteractionHand.OFF_HAND : null;
			if (hand == null) {
				return;
			}
			ItemStack held = player.getItemInHand(hand);
			if (!fits(held)) {
				player.sendOverlayMessage(Component.translatable("message.jaymospowers.toolbelt.no_fit", held.getHoverName()));
				return;
			}
			base.set(slot, held);
			player.setItemInHand(hand, ItemStack.EMPTY);
			setBase(player, base);
			player.setAttached(LAST, slot);
			sound(player, false);
			return;
		}
		InteractionHand hand = offHand(stored) ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
		ItemStack held = player.getItemInHand(hand);
		if (!held.isEmpty() && !fits(held)) {
			// what's held can't go on the belt: the main hand moves to an empty hotbar slot, the off hand's goes into the pack
			boolean room = hand == InteractionHand.MAIN_HAND ? WeaponWheel.freeHand(player) : player.getInventory().add(held.copy());
			if (!room) {
				player.sendOverlayMessage(Component.translatable("message.jaymospowers.toolbelt.no_room"));
				return;
			}
			if (hand == InteractionHand.OFF_HAND) {
				player.setItemInHand(hand, ItemStack.EMPTY);
			}
			held = ItemStack.EMPTY;
		}
		base.set(slot, held);
		player.setItemInHand(hand, stored);
		setBase(player, base);
		player.setAttached(LAST, slot);
		sound(player, true);
	}

	/** A worn belt's slot, by the belt mod's own swap (it takes only an empty hand or what the belt holds). */
	private static void wornSlot(ServerPlayer player, int slot) {
		List<ItemStack> tools = ToolBeltCompat.tools(player);
		if (slot >= tools.size()) {
			return;
		}
		ItemStack hand = player.getMainHandItem();
		if (tools.get(slot).isEmpty()) {
			if (ToolBeltCompat.hipItemIn(player, slot)) {
				return;
			}
			if (!ToolBeltCompat.holds(hand)) {
				if (!hand.isEmpty()) {
					player.sendOverlayMessage(Component.translatable("message.jaymospowers.toolbelt.no_fit", hand.getHoverName()));
				}
				return;
			}
		} else if (!hand.isEmpty() && !ToolBeltCompat.holds(hand) && !WeaponWheel.freeHand(player)) {
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.toolbelt.no_room"));
			return;
		}
		ToolBeltCompat.swap(player, slot);
		player.setAttached(LAST, BASE + slot);
	}

	/**
	 * Bare hands: the held thing goes back on the belt (the first empty slot that takes it), else an empty hotbar slot is
	 * selected so it stays where it is; an off-hand shield or weapon goes on the belt too where there's room.
	 */
	private static void hands(ServerPlayer player) {
		int mainTo = -1;
		ItemStack main = player.getMainHandItem();
		if (!main.isEmpty()) {
			mainTo = stow(player, InteractionHand.MAIN_HAND);
			if (mainTo < 0 && !WeaponWheel.freeHand(player)) {
				player.sendOverlayMessage(Component.translatable("message.jaymospowers.toolbelt.no_room"));
				return;
			}
		}
		int offTo = -1;
		ItemStack off = player.getOffhandItem();
		if (BodyWeapons.kind(off) != null) {
			offTo = stow(player, InteractionHand.OFF_HAND);
		}
		// the next tap draws back what was put away (the main hand's, else the off hand's)
		int to = mainTo >= 0 ? mainTo : offTo;
		if (to >= 0) {
			player.setAttached(LAST, to);
			sound(player, false);
		}
	}

	/**
	 * Puts {@code hand}'s thing into the first empty base slot that takes it, else the worn belt's; the slot it went to
	 * (numbered as in {@link #all}), or -1 when nowhere.
	 */
	private static int stow(ServerPlayer player, InteractionHand hand) {
		ItemStack held = player.getItemInHand(hand);
		List<ItemStack> base = base(player);
		if (fits(held)) {
			for (int i = 0; i < BASE; i++) {
				if (base.get(i).isEmpty()) {
					base.set(i, held);
					player.setItemInHand(hand, ItemStack.EMPTY);
					setBase(player, base);
					return i;
				}
			}
		}
		// the worn belt's first empty slot (a hip purse or lantern's isn't), where its own stow puts it
		List<ItemStack> tools = ToolBeltCompat.tools(player);
		int into = -1;
		for (int i = 0; i < tools.size() && into < 0; i++) {
			if (tools.get(i).isEmpty() && !ToolBeltCompat.hipItemIn(player, i)) {
				into = i;
			}
		}
		return into >= 0 && ToolBeltCompat.stow(player, hand) ? BASE + into : -1;
	}

	private static void sound(ServerPlayer player, boolean drawn) {
		player.containerMenu.broadcastChanges();
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
			drawn ? SoundEvents.ARMOR_EQUIP_GENERIC.value() : SoundEvents.ARMOR_EQUIP_LEATHER.value(), SoundSource.PLAYERS, 0.6F, drawn ? 1.1F : 1.0F);
	}

	/** Drops the base slots where the player fell (on death, without keepInventory), or leaves them on the body (Jaymo's Kitchen). */
	private static void dropAll(ServerPlayer player) {
		List<ItemStack> base = base(player);
		player.removeAttached(SLOTS);
		for (ItemStack stack : base) {
			if (!stack.isEmpty() && !com.jaymospowers.power.web.KitchenCompat.keepOnBody(player, stack, 0)) {
				Containers.dropItemStack(player.level(), player.getX(), player.getY(), player.getZ(), stack);
			}
		}
	}
}

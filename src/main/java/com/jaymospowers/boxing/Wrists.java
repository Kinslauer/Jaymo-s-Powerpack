package com.jaymospowers.boxing;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.baubles.Bonds;
import com.jaymospowers.baubles.HandPlace;
import com.jaymospowers.power.web.KitchenCompat;
import io.netty.buffer.ByteBuf;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Containers;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.gamerules.GameRules;

/**
 * Boxing's fist gear worn one piece to a wrist (Andy, 2026-12-18: "the bracers should look like a glove overhand like the
 * hidden blade and you should need two of them, one per hand"; his picks, all of boxing's gear). Each piece (Hand Wrap, a
 * cestus, a bracer) is one hand's, so a pair is two, and the two may differ.
 * <ul>
 * <li><b>On</b>: hold a piece and use it to strap it on that hand's wrist (the other wrist if that one wears something
 * already), as the hidden blade goes on; or put it in the Hands place ({@link HandPlace}), which shows how many are on.</li>
 * <li><b>Off</b>: Sneak + use with that hand empty, aiming at nothing, takes it off into the hand; or take it from the
 * Hands place.</li>
 * <li><b>Beside</b>: a piece may be on one wrist and a Kingdoms hidden blade on the other. Gauntlets, gloves, claws and
 * web shooters cover both hands, so they still don't share the place with a piece.</li>
 * <li><b>Fighting</b>: each fist is its own piece's. The main hand's piece is the weapon of a left click while that hand
 * is empty ({@link HandPlace#fists}), the off hand's punches on a right click ({@code OffhandPunch}, out while the fight is rebuilt). Each wrist gets its
 * own piece's armour, and a lone piece blocks halfway between a bare fist and a pair ({@link BoxingGear#wornBlockCostShare}).</li>
 * </ul>
 * Kept in a synced player attachment ({@link #WORN}, the main wrist then the off), saved, and left on the body or
 * dropped where you die like armour, unless keepInventory holds. Anyone else with fist gear in the main hand (a monk,
 * a brawler) holds a second of it in the off hand, so they too wear a pair ({@link #pairUp}).
 */
public final class Wrists {
	/** The two wrists, as {@link #WORN} keeps them. */
	public static final int MAIN = 0, OFF = 1;

	/** What each wrist wears: {main, off}, either empty. */
	public static final AttachmentType<List<ItemStack>> WORN = AttachmentRegistry.create(JaymosPowers.id("wrists"),
		builder -> builder.persistent(ItemStack.OPTIONAL_CODEC.listOf()).copyOnDeath()
			.syncWith(ItemStack.OPTIONAL_LIST_STREAM_CODEC, AttachmentSyncPredicate.all()));

	/** Client → server: Sneak + use with this wrist's hand empty, at nothing: its piece comes off into the hand. */
	public record TakeOff(int wrist) implements CustomPacketPayload {
		public static final Type<TakeOff> TYPE = new Type<>(JaymosPowers.id("wrist_take_off"));
		public static final StreamCodec<ByteBuf, TakeOff> CODEC = ByteBufCodecs.VAR_INT.map(TakeOff::new, TakeOff::wrist);

		@Override
		public Type<TakeOff> type() {
			return TYPE;
		}
	}

	/** Each player's pieces as they were last sent (a piece wears in place: the attachment is set again so it is sent). */
	private static final Map<ServerPlayer, List<ItemStack>> SENT = new WeakHashMap<>();

	private Wrists() {
	}

	static void init() {
		PayloadTypeRegistry.serverboundPlay().register(TakeOff.TYPE, TakeOff.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(TakeOff.TYPE, (payload, context) -> takeOff(context.player(), payload.wrist()));
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (entity instanceof ServerPlayer player && any(player) && !player.level().getGameRules().get(GameRules.KEEP_INVENTORY)) {
				// left on their body (Jaymo's Kitchen, shed with the arm), else dropped like armour (kept with keepInventory:
				// the attachment is copied over)
				for (int wrist = MAIN; wrist <= OFF; wrist++) {
					ItemStack piece = get(player, wrist).copy();
					if (!piece.isEmpty() && !KitchenCompat.keepOnBody(player, piece, 2 | 4)) {
						Containers.dropItemStack(player.level(), player.getX(), player.getY(), player.getZ(), piece);
					}
				}
				player.removeAttached(WORN);
				SENT.remove(player);
			}
		});
		ServerEntityEvents.EQUIPMENT_CHANGE.register((entity, slot, previous, next) -> {
			if (slot == EquipmentSlot.MAINHAND && entity instanceof Mob mob) {
				pairUp(mob, next);
			}
		});
	}

	// ---- what is worn (both sides) -------------------------------------------------------------------------------------

	/** The piece on {@code wrist} ({@link #MAIN} or {@link #OFF}), or empty. Live: change it through {@link #set}. */
	public static ItemStack get(Player player, int wrist) {
		List<ItemStack> worn = player.getAttached(WORN);
		return worn == null || wrist < 0 || wrist >= worn.size() ? ItemStack.EMPTY : worn.get(wrist);
	}

	/** One bit for each wrist wearing a piece (1 the main, 2 the off). */
	public static int bits(Player player) {
		return (get(player, MAIN).isEmpty() ? 0 : 1) | (get(player, OFF).isEmpty() ? 0 : 2);
	}

	/** Whether either wrist wears a piece. */
	public static boolean any(Player player) {
		return bits(player) != 0;
	}

	/** The wrist of {@code hand}. */
	public static int wrist(InteractionHand hand) {
		return hand == InteractionHand.OFF_HAND ? OFF : MAIN;
	}

	/** The hand of {@code wrist}. */
	public static InteractionHand hand(int wrist) {
		return wrist == OFF ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
	}

	/** {@code wrist} now wears {@code stack} (empty: nothing). Server only. */
	public static void set(ServerPlayer player, int wrist, ItemStack stack) {
		List<ItemStack> worn = new ArrayList<>(List.of(get(player, MAIN), get(player, OFF)));
		worn.set(wrist, stack);
		if (worn.get(MAIN).isEmpty() && worn.get(OFF).isEmpty()) {
			player.removeAttached(WORN);
			SENT.remove(player);
		} else {
			player.setAttached(WORN, List.copyOf(worn));
			SENT.put(player, List.of(worn.get(MAIN).copy(), worn.get(OFF).copy()));
		}
	}

	/**
	 * The wrist a new piece would go on: {@code first} if it is free, else the other; -1 if neither is. A wrist is taken by
	 * a piece or by a Kingdoms hidden blade ({@link HandPlace#theirsWrists}).
	 */
	public static int free(Player player, int first) {
		int taken = bits(player) | HandPlace.theirsWrists.applyAsInt(player);
		return (taken & 1 << first) == 0 ? first : (taken & 1 << 1 - first) == 0 ? 1 - first : -1;
	}

	// ---- on and off (server) -------------------------------------------------------------------------------------------

	/**
	 * The piece in {@code held} goes on that hand's wrist (else the other's), one of the stack; whatever covers both hands
	 * (gauntlets, a glove, web shooters) comes off into the pack first. False, with a word why, if it can't.
	 */
	public static boolean putOn(ServerPlayer player, InteractionHand held) {
		ItemStack stack = player.getItemInHand(held);
		if (!BoxingGear.isGear(stack) || !HandPlace.fits(player, stack)) {
			return false;
		}
		int wrist = free(player, wrist(held));
		if (wrist < 0) {
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.wrists.full").withStyle(ChatFormatting.GRAY));
			return false;
		}
		if (!HandPlace.clearCover(player)) {
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.wrists.stuck").withStyle(ChatFormatting.GRAY));
			return false;
		}
		set(player, wrist, stack.copyWithCount(1));
		stack.shrink(1);
		sound(player, true);
		return true;
	}

	/** Sneak + use with {@code wrist}'s hand empty, from the client ({@link TakeOff}): its piece comes off into that hand. */
	private static void takeOff(ServerPlayer player, int wrist) {
		if (wrist != MAIN && wrist != OFF || !player.isAlive() || player.isSpectator() || !player.isShiftKeyDown()
			|| !player.getItemInHand(hand(wrist)).isEmpty()) {
			return;
		}
		ItemStack piece = get(player, wrist);
		if (piece.isEmpty()) {
			return;
		}
		if (Bonds.clinging(player, piece)) {
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.wrists.stuck").withStyle(ChatFormatting.GRAY));
			return;
		}
		piece = piece.copy();
		set(player, wrist, ItemStack.EMPTY);
		player.setItemInHand(hand(wrist), piece);
		sound(player, false);
	}

	/** A strap pulled tight, or let go. */
	public static void sound(ServerPlayer player, boolean on) {
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ARMOR_EQUIP_LEATHER, SoundSource.PLAYERS, 1.0F,
			on ? 1.1F : 1.3F);
	}

	/** Each tick (from {@link HandPlace}): a piece that wore or broke where it is is set again, so it is saved and sent. */
	public static void tick(ServerPlayer player) {
		List<ItemStack> sent = SENT.get(player);
		List<ItemStack> worn = player.getAttached(WORN);
		if (worn == null) {
			if (sent != null) {
				SENT.remove(player);
			}
			return;
		}
		if (sent == null || !ItemStack.matches(sent.get(MAIN), get(player, MAIN)) || !ItemStack.matches(sent.get(OFF), get(player, OFF))) {
			// (a broken piece is empty now: set keeps only what is left)
			set(player, MAIN, get(player, MAIN));
		}
	}

	// ---- everyone else -------------------------------------------------------------------------------------------------

	/**
	 * Andy's pick: anyone who isn't a player and fights with fist gear wears a pair. When {@code main} (what came into the
	 * main hand) is a piece and the off hand is empty, a second of the same goes in the off hand, so the body holds two.
	 */
	static void pairUp(Mob mob, ItemStack main) {
		if (BoxingGear.isGear(main) && mob.getOffhandItem().isEmpty() && mob.isAlive()) {
			mob.setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(main.getItem()));
		}
	}
}

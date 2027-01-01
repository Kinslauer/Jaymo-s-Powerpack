package com.jaymoskingdoms.world.hunters;

import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.player.skills.Rangers;
import io.netty.buffer.ByteBuf;
import java.util.List;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/**
 * A Hunter's two swords (RPG classes, patch 1, row W11; the two-sword idea after the Witcher add-on, nothing of it
 * copied): a steel sword for everything else and a silver one for monsters, both carried on the back. Jaymo's Powers
 * already draws them there: a silver blade rides in the twin harness, hilt over the shoulder, with the other blade beside
 * it ({@code BodyWeapons}), from the tool belt's base slots or the hotbar.
 * <ul>
 * <li>A key ({@code HunterWaysClient}, {@link Swap}) swaps the sword in hand for the other: silver for steel, anything
 * else for silver. The other is looked for on the tool belt first, then the hotbar, then the pack; the one put away
 * goes where it came from.</li>
 * <li>Silver ({@link #silver}: Hunter's Road 8's silver steel and any other silver blade) does {@link #SILVER_MONSTER}
 * more to the monsters a Hunter hunts ({@link Rangers#hunterQuarry}); steel ({@link #steel}) does {@link #STEEL_OTHER}
 * more to everything else. With silver drawn a sign is {@link #SILVER_SIGNS} stronger.</li>
 * </ul>
 */
public final class HunterBlades {
	/** Silver on a monster, and steel on anything else: this share more (a Hunter's only). */
	static final float SILVER_MONSTER = 0.30F, STEEL_OTHER = 0.10F;
	/** With silver drawn, a sign is this share stronger. */
	static final float SILVER_SIGNS = 0.10F;
	/** Hunter's Road 8's named blades and the alchemical forge's toxin blade: hunter's swords even with no silver or steel in the name. */
	static final List<String> NAMED = List.of("jaymospowers:armour_piercing_blade", "jaymospowers:bleeding_blade", "jaymospowers:bane_blade",
		"jaymospowers:freezing_blade", "jaymospowers:toxin_blade");

	/** Player → server: swap the swords. */
	public record Swap() implements CustomPacketPayload {
		public static final Type<Swap> TYPE = new Type<>(JaymosKingdoms.id("hunter_swap_blades"));
		public static final StreamCodec<ByteBuf, Swap> CODEC = StreamCodec.unit(new Swap());

		@Override
		public Type<Swap> type() {
			return TYPE;
		}
	}

	private HunterBlades() {
	}

	static void register() {
		PayloadTypeRegistry.serverboundPlay().register(Swap.TYPE, Swap.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Swap.TYPE, (payload, context) -> swap(context.player()));
	}

	/** Whether {@code stack} is a sword ({@link com.jaymoskingdoms.forms.Forms.Family#BLADE}). */
	static boolean sword(ItemStack stack) {
		return !stack.isEmpty() && com.jaymoskingdoms.forms.Forms.Family.BLADE.holds(stack);
	}

	/** A silver sword: silver steel, or any silver blade (Powers' {@code SilverSear.silver}). */
	public static boolean silver(ItemStack stack) {
		return sword(stack) && HunterLink.silverBlade(stack);
	}

	/** A steel sword: iron or steel, with no silver in it. */
	public static boolean steel(ItemStack stack) {
		return sword(stack) && !HunterLink.silverBlade(stack) && HunterLink.steelBlade(stack);
	}

	/** A hunter's sword (the reflexes need one in hand): silver, steel, or one of Hunter's Road 8's named and forged blades. */
	public static boolean hunters(ItemStack stack) {
		return silver(stack) || steel(stack) || sword(stack) && NAMED.contains(BuiltInRegistries.ITEM.getKey(stack.getItem()).toString());
	}

	/** A Hunter's blow on {@code target}: silver bites monsters, steel everything else. */
	static float dealt(ServerPlayer hunter, LivingEntity target, float amount) {
		ItemStack held = hunter.getMainHandItem();
		if (silver(held) && Rangers.hunterQuarry(target)) {
			return amount * (1.0F + SILVER_MONSTER);
		}
		if (steel(held) && !Rangers.hunterQuarry(target)) {
			return amount * (1.0F + STEEL_OTHER);
		}
		return amount;
	}

	/** The share silver drawn adds to a Hunter's sign. */
	static float signShare(Player player) {
		return silver(player.getMainHandItem()) ? SILVER_SIGNS : 0.0F;
	}

	/** The swap key: the sword in hand for the other one. */
	public static void swap(ServerPlayer player) {
		if (!player.isAlive() || player.isSpectator() || player.isUsingItem() || !Rangers.hunter(player)) {
			return;
		}
		ItemStack held = player.getMainHandItem();
		boolean wantSteel = silver(held);
		java.util.function.Predicate<ItemStack> other = wantSteel ? HunterBlades::steel : HunterBlades::silver;
		// the tool belt's base slots first: that's where the back's swords hang
		// (only when what's in hand may hang there: nothing, or one thing that doesn't stack, as Powers' belt slots take)
		List<ItemStack> belt = HunterLink.belt(player);
		boolean hangs = held.isEmpty() || held.getMaxStackSize() == 1;
		for (int i = 0; hangs && i < belt.size(); i++) {
			if (other.test(belt.get(i))) {
				ItemStack drawn = belt.get(i);
				belt.set(i, held);
				HunterLink.setBelt(player, belt);
				player.setItemInHand(InteractionHand.MAIN_HAND, drawn);
				drawn(player, wantSteel);
				return;
			}
		}
		Inventory inventory = player.getInventory();
		int selected = inventory.getSelectedSlot();
		for (int i = 0; i < inventory.getContainerSize(); i++) {
			if (i != selected && other.test(inventory.getItem(i)) && i < Inventory.INVENTORY_SIZE) {
				ItemStack drawn = inventory.getItem(i);
				inventory.setItem(i, held);
				player.setItemInHand(InteractionHand.MAIN_HAND, drawn);
				drawn(player, wantSteel);
				return;
			}
		}
		player.sendOverlayMessage(Component.translatable(wantSteel ? "message.jaymoskingdoms.hunter.no_steel" : "message.jaymoskingdoms.hunter.no_silver"));
	}

	private static void drawn(ServerPlayer player, boolean steel) {
		player.containerMenu.broadcastChanges();
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ARMOR_EQUIP_IRON.value(), SoundSource.PLAYERS, 0.7F,
			steel ? 0.9F : 1.3F);
	}
}

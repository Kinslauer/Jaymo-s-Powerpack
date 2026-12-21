package com.jaymospowers.core.wounds;

import com.jaymospowers.JaymosPowers;
import io.netty.buffer.ByteBuf;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/**
 * Tear a rag from your clothes (Andy's survival picks, 2026-12-21: the row "Tear a rag from your clothes", his note "It
 * should be in the utility wheel"). With an open cut and no dressing on you, Tear a rag on the ] wheel (Utility, and the
 * Downed ring while you lie there) tears a dirty rag from what you wear: a rag ({@link MedicineItems#RAG}), so it may make
 * the cut fester. Not again for {@link #COOLDOWN_TICKS}, so it is a way out of a bad spot, not a supply of rags.
 */
public final class TearRag {
	/** How long (ticks) before you can tear another (five minutes). */
	public static final long COOLDOWN_TICKS = 20L * 60 * 5;

	/** The ] wheel's Tear a rag. */
	public record Tear() implements CustomPacketPayload {
		public static final Type<Tear> TYPE = new Type<>(JaymosPowers.id("tear_rag"));
		public static final StreamCodec<ByteBuf, Tear> CODEC = StreamCodec.unit(new Tear());

		@Override
		public Type<Tear> type() {
			return TYPE;
		}
	}

	/** When each player last tore one (game time). Not saved: a restart lets them tear again. */
	private static final Map<UUID, Long> LAST = new HashMap<>();

	private TearRag() {
	}

	public static void init() {
		PayloadTypeRegistry.serverboundPlay().register(Tear.TYPE, Tear.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Tear.TYPE, (payload, ctx) -> tear(ctx.player()));
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> LAST.clear());
	}

	/** Whether {@code player} has an open cut and nothing to dress it with: the wheel offers the tearing (both sides). */
	public static boolean wanted(Player player) {
		return player.isAlive() && Bleeding.bleeding(player) != 0 && !hasDressing(player);
	}

	/** Whether {@code player} carries a dressing (a linen or grass bandage, a rag or a clean rag) or a healer's satchel. */
	static boolean hasDressing(Player player) {
		net.minecraft.world.entity.player.Inventory inventory = player.getInventory();
		for (int i = 0; i < inventory.getContainerSize(); i++) {
			ItemStack stack = inventory.getItem(i);
			if (stack.isEmpty()) {
				continue;
			}
			if (stack.getItem() instanceof Satchel.SatchelItem) {
				return true;
			}
			Treatment.Remedy remedy = Treatment.remedy(stack, player.level());
			if (remedy == Treatment.Remedy.BANDAGE || remedy == Treatment.Remedy.RAG || remedy == Treatment.Remedy.CLEAN_RAG) {
				return true;
			}
		}
		return false;
	}

	private static void tear(ServerPlayer player) {
		if (!wanted(player) || Downed.isDowned(player) && !Downed.awake(player) || MedicineItems.RAG == null) {
			return;
		}
		long now = player.level().getGameTime();
		Long last = LAST.get(player.getUUID());
		if (last != null && now - last < COOLDOWN_TICKS) {
			long seconds = (COOLDOWN_TICKS - (now - last) + 19) / 20;
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.tear_rag.wait", seconds).withStyle(ChatFormatting.GRAY));
			return;
		}
		LAST.put(player.getUUID(), now);
		ItemStack rag = new ItemStack(MedicineItems.RAG);
		if (player.getMainHandItem().isEmpty()) {
			player.setItemInHand(InteractionHand.MAIN_HAND, rag);
		} else {
			// (into the pack, or at their feet if it's full)
			player.getInventory().placeItemBackInInventory(rag, net.minecraft.util.Prediction.SERVER_ONLY);
		}
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.WOOL_BREAK, SoundSource.PLAYERS, 0.8F, 0.9F);
		player.sendOverlayMessage(Component.translatable("message.jaymospowers.tear_rag.torn").withStyle(ChatFormatting.YELLOW));
	}
}

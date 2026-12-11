package com.jaymoskitchen.pw.fishing;

import com.jaymoskitchen.pw.JaymosPowers;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jspecify.annotations.Nullable;

/**
 * Track D: the fishermen of a village (Reel to Fish and True Fishing's ideas, our own code), as Kitchen keeps them (Andy's
 * Vanilla+ pick m1): hand a vanilla fisherman a fish and his screen is the market. He buys fish by weight
 * ({@link Species#pricePerKg}), a live one for more ({@link #ALIVE_PRICE}); but a village only eats so much, and the more
 * fish one angler sells in a day, to any village, the less each fetches ({@link #GLUT_KG}). Paid in emeralds, the change
 * kept toward the next. Bait and lures he sells through his own trades. Powers' culture coin, village contests and the
 * water's legend stay in Powers.
 */
public final class Fishermen {
	static final float ALIVE_PRICE = 1.25F;
	static final float GLUT_KG = 40.0F;

	/** The kg of fish an angler has sold today, to every village's fishermen together (day is the in-game day it counts for). */
	public record Sold(int day, float kg) {
		public static final Codec<Sold> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.INT.optionalFieldOf("day", -1).forGetter(Sold::day),
			Codec.FLOAT.optionalFieldOf("kg", 0.0F).forGetter(Sold::kg)).apply(i, Sold::new));
	}

	/** Per player, not per village: the glut follows the angler to every market. Kept through death. */
	public static final AttachmentType<Sold> SOLD = AttachmentRegistry.create(JaymosPowers.id("fish_sold_today"),
		builder -> builder.persistent(Sold.CODEC).copyOnDeath());
	/** Without Kingdoms: the change (thousandths of an emerald) owed toward the next emerald. Kept through death. */
	public static final AttachmentType<Long> CHANGE = AttachmentRegistry.create(JaymosPowers.id("fish_change"),
		builder -> builder.persistent(Codec.LONG).copyOnDeath());

	private Fishermen() {
	}

	static void init() {
		PayloadTypeRegistry.clientboundPlay().register(View.TYPE, View.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(Action.TYPE, Action.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Action.TYPE, (payload, context) -> act(context.player(), payload));
		// without Kingdoms' talk menu: hand a fisherman a fish
		UseEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
			if (hand == InteractionHand.MAIN_HAND && is(entity) && !player.isShiftKeyDown() && sellable(player.getItemInHand(hand))) {
				if (player instanceof ServerPlayer sp) {
					open(sp, entity);
				}
				return InteractionResult.SUCCESS;
			}
			return InteractionResult.PASS;
		});
	}

	/** {@code e} is a grown fisherman. */
	static boolean is(Entity e) {
		return e instanceof Villager v && !v.isBaby() && v.getVillagerData().profession().is(VillagerProfession.FISHERMAN);
	}

	static long clock(ServerLevel level) {
		return level.getServer().overworld().getOverworldClockTime();
	}

	static int today(ServerLevel level) {
		return (int) (clock(level) / 24000L);
	}

	// ---- the market ----

	/** What a fisherman pays for {@code stack} (thousandths of an emerald), or 0 if they won't take it. */
	static long price(ServerLevel level, ServerPlayer player, ItemStack stack) {
		Species sp = speciesOf(stack);
		Float kg = kgOf(stack);
		if (sp == null || kg == null || sp.pricePerKg <= 0) {
			return 0L;
		}
		FishCatch.Info info = FishCatch.info(stack);
		float f = 1.0F;
		if (info != null && info.alive(level.getGameTime())) {
			f *= ALIVE_PRICE;
		}
		if ((sp == Species.SALMON || sp.runs()) && SalmonRun.runRiver(level, player.blockPosition())) {
			// (the run is in: salmon is everywhere this autumn)
			f *= SalmonRun.RUN_PRICE;
		}
		Sold today = player.getAttachedOrElse(SOLD, new Sold(-1, 0.0F));
		float sold = today.day() == today(level) ? today.kg() : 0.0F;
		f /= 1.0F + sold / GLUT_KG;
		return Math.max(1L, Math.round(sp.pricePerKg * kg * stack.getCount() * f));
	}

	static @Nullable Species speciesOf(ItemStack stack) {
		FishCatch.Info info = FishCatch.info(stack);
		if (info != null) {
			return info.kind();
		}
		if (stack.is(Items.COD)) {
			return Species.COD;
		}
		if (stack.is(Items.SALMON)) {
			return Species.SALMON;
		}
		if (stack.is(Items.PUFFERFISH)) {
			return Species.PUFFERFISH;
		}
		if (stack.is(Items.TROPICAL_FISH)) {
			return Species.TROPICAL;
		}
		if (FishCatch.TUNA != null && stack.is(FishCatch.TUNA)) {
			return Species.TUNA;
		}
		return FishSpecies.ofItem(stack.getItem());
	}

	static @Nullable Float kgOf(ItemStack stack) {
		FishCatch.Info info = FishCatch.info(stack);
		return info != null ? Float.valueOf(info.kg()) : FishCatch.weight(stack);
	}

	/** {@code stack} is a fish a fisherman would buy (a whole one, weighed; not a shark's jaw). */
	static boolean sellable(ItemStack stack) {
		return !stack.isEmpty() && (FishSpecies.SHARK_JAW == null || !stack.is(FishSpecies.SHARK_JAW)) && speciesOf(stack) != null
			&& kgOf(stack) != null;
	}

	private static void sell(ServerPlayer player, Entity villager, int slot) {
		if (slot < 0 || slot >= player.getInventory().getContainerSize() || !com.jaymoskitchen.pw.core.TreeLocks.has(player, com.jaymoskitchen.pw.core.TreeLocks.ANGLER)) {
			return;
		}
		ServerLevel level = (ServerLevel) player.level();
		ItemStack stack = player.getInventory().getItem(slot);
		if (!sellable(stack)) {
			return;
		}
		long milli = price(level, player, stack);
		Float kg = kgOf(stack);
		if (milli <= 0L || kg == null) {
			return;
		}
		float total = kg * stack.getCount();
		player.getInventory().setItem(slot, ItemStack.EMPTY);
		Sold before = player.getAttachedOrElse(SOLD, new Sold(-1, 0.0F));
		int day = today(level);
		player.setAttached(SOLD, new Sold(day, (before.day() == day ? before.kg() : 0.0F) + total));
		Component paid = pay(player, villager.blockPosition(), milli);
		level.playSound(null, villager.getX(), villager.getY(), villager.getZ(), SoundEvents.VILLAGER_YES, SoundSource.NEUTRAL, 0.8F, 1.0F);
		player.sendOverlayMessage(Component.translatable("message.jaymoskitchen.fishing.sold", paid).withStyle(ChatFormatting.GREEN));
	}

	/** Pay {@code player} {@code milli} in emeralds, the change kept toward the next. */
	private static Component pay(ServerPlayer player, BlockPos at, long milli) {
		long owed = player.getAttachedOrElse(CHANGE, 0L) + milli;
		int emeralds = (int) (owed / 1000L);
		player.setAttached(CHANGE, owed % 1000L);
		if (emeralds > 0) {
			ItemStack give = new ItemStack(Items.EMERALD, emeralds);
			if (!player.addItem(give)) {
				player.spawnAtLocation((ServerLevel) player.level(), give, 1.0F);
			}
		}
		return Component.translatable("message.jaymoskitchen.fishing.emeralds", emeralds, owed % 1000L);
	}

	// ---- the screen ----

	/** Open the fisherman screen for {@code player} with {@code villager} (also called by Kingdoms' "Talk about fishing"). */
	public static void open(ServerPlayer player, Entity villager) {
		if (!com.jaymoskitchen.pw.core.TreeLocks.check(player, com.jaymoskitchen.pw.core.TreeLocks.ANGLER)) {
			// (Andy's skill-tree locks) selling by weight is learned: Angler
			return;
		}
		ServerLevel level = (ServerLevel) player.level();
		List<Offer> offers = new ArrayList<>();
		for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
			ItemStack stack = player.getInventory().getItem(i);
			if (sellable(stack)) {
				offers.add(new Offer(i, stack.copy(), price(level, player, stack)));
			}
		}
		ServerPlayNetworking.send(player, new View(villager.getId(), offers));
	}

	private static void act(ServerPlayer player, Action action) {
		Entity villager = player.level().getEntity(action.villager);
		if (villager == null || !is(villager) || villager.distanceToSqr(player) > 64.0) {
			return;
		}
		switch (action.what) {
			case Action.SELL -> sell(player, villager, action.slot);
			case Action.SELL_ALL -> {
				for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
					if (sellable(player.getInventory().getItem(i))) {
						sell(player, villager, i);
					}
				}
			}
			default -> {
			}
		}
		open(player, villager);
	}

	// ---- payloads ----

	/** A fish {@code player} could sell: inventory slot, the fish, its price (thousandths of an emerald). */
	public record Offer(int slot, ItemStack stack, long milli) {
		static final StreamCodec<RegistryFriendlyByteBuf, Offer> CODEC = StreamCodec.of(
			(buf, o) -> {
				buf.writeVarInt(o.slot);
				ItemStack.STREAM_CODEC.encode(buf, o.stack);
				buf.writeVarLong(o.milli);
			},
			buf -> new Offer(buf.readVarInt(), ItemStack.STREAM_CODEC.decode(buf), buf.readVarLong()));
	}

	/** Server to client: the fisherman screen (the villager, and the fish the player could sell him). */
	public record View(int villager, List<Offer> offers) implements CustomPacketPayload {
		public static final Type<View> TYPE = new Type<>(JaymosPowers.id("fisherman_view"));
		public static final StreamCodec<RegistryFriendlyByteBuf, View> CODEC = CustomPacketPayload.codec(
			(v, buf) -> {
				buf.writeVarInt(v.villager);
				buf.writeVarInt(v.offers.size());
				v.offers.forEach(o -> Offer.CODEC.encode(buf, o));
			},
			buf -> {
				int villager = buf.readVarInt();
				int n = buf.readVarInt();
				List<Offer> offers = new ArrayList<>();
				for (int i = 0; i < n; i++) {
					offers.add(Offer.CODEC.decode(buf));
				}
				return new View(villager, offers);
			});

		@Override
		public Type<View> type() {
			return TYPE;
		}
	}

	/** Client to server: sell a slot, or sell every fish. */
	public record Action(int villager, int what, int slot) implements CustomPacketPayload {
		public static final int SELL = 0, SELL_ALL = 1;
		public static final Type<Action> TYPE = new Type<>(JaymosPowers.id("fisherman_action"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Action> CODEC = CustomPacketPayload.codec(
			(a, buf) -> {
				buf.writeVarInt(a.villager);
				buf.writeVarInt(a.what);
				buf.writeVarInt(a.slot);
			},
			buf -> new Action(buf.readVarInt(), buf.readVarInt(), buf.readVarInt()));

		@Override
		public Type<Action> type() {
			return TYPE;
		}
	}
}

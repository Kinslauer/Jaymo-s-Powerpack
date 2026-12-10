package com.jaymospowers.alchemy.hunter;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.compat.KingdomsCompat;
import io.netty.buffer.ByteBuf;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Prediction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import org.jspecify.annotations.Nullable;

/**
 * The draught window on the ] wheel (Andy, 2026-12-09: "add a window to the ] menu for hunters, so they can quick select any of
 * their crafted draughts and they refill at a fire or with at a stand or alembic like witcher 3"; his answers on the questions
 * page took every suggestion). The wheel's Draughts slice (the client's {@code ActionWheelScreen}) lists, for a Hunter (first or
 * second class, Kingdoms' {@code Rangers.hunter}), every hunter's brew they have <b>crafted</b> at least once ({@link #CRAFTED},
 * marked when a crucible makes one for them), and picking one drinks it at once ({@link Drink}, {@link #drink}): a sip from a
 * hunter's flask that holds it first (a sip works longer), else the best-graded bottle of it in the pack, which leaves its spent
 * phial as ever. The refilling itself is {@link Refills}': one bottle of strong spirit refills everything, at a campfire, the
 * alchemy bench, the Brewer's Alembic, a brewing stand ({@link #brewingStand}) or on waking.
 */
public final class QuickDraughts {
	/** The brews ({@link Draught#id}) a body has crafted: kept for good (through death too), synced to its owner for the wheel. */
	public static final AttachmentType<List<String>> CRAFTED = AttachmentRegistry.create(JaymosPowers.id("hunter_brews_crafted"),
		builder -> builder.persistent(com.mojang.serialization.Codec.STRING.listOf()).copyOnDeath().initializer(List::of)
			.syncWith(ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list()), AttachmentSyncPredicate.targetOnly()));

	/** Client to server: drink this brew ({@link Draught#id}) from the draught window. */
	public record Drink(String id) implements CustomPacketPayload {
		public static final Type<Drink> TYPE = new Type<>(JaymosPowers.id("quick_draught"));
		public static final StreamCodec<ByteBuf, Drink> CODEC = StreamCodec.composite(ByteBufCodecs.STRING_UTF8, Drink::id, Drink::new);

		@Override
		public Type<Drink> type() {
			return TYPE;
		}
	}

	private QuickDraughts() {
	}

	static void init() {
		PayloadTypeRegistry.serverboundPlay().register(Drink.TYPE, Drink.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Drink.TYPE, (payload, ctx) -> {
			Draught d = Draught.byId(payload.id());
			if (d != null) {
				drink(ctx.player(), d);
			}
		});
		UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
			if (hand != InteractionHand.MAIN_HAND || !level.getBlockState(hit.getBlockPos()).is(Blocks.BREWING_STAND)) {
				return InteractionResult.PASS;
			}
			return brewingStand(player);
		});
	}

	// ---- crafted ------------------------------------------------------------------------------------------------------

	/** Whether {@code player} has crafted {@code draught} (both sides). */
	public static boolean crafted(Player player, Draught draught) {
		List<String> list = player.getAttached(CRAFTED);
		return list != null && list.contains(draught.id);
	}

	/** A crucible made {@code made} for {@code player}: if it is a hunter's brew, it is theirs to pick from the wheel from now on. */
	public static void made(Player player, ItemStack made) {
		if (!(player instanceof ServerPlayer server) || !(made.getItem() instanceof DraughtItem item) || crafted(server, item.draught())) {
			return;
		}
		List<String> next = new ArrayList<>(server.getAttachedOrElse(CRAFTED, List.of()));
		next.add(item.draught().id);
		server.setAttached(CRAFTED, List.copyOf(next));
	}

	/** Whether {@code player} gets the draught window: a Hunter (first class or second), or anyone in creative. */
	public static boolean hunter(Player player) {
		return player.isCreative() || KingdomsCompat.hunter(player);
	}

	// ---- what the pack holds (both sides) ---------------------------------------------------------------------------

	/** Bottles of {@code draught} in the pack, every grade. */
	public static int bottles(Player player, Draught draught) {
		int n = 0;
		for (ItemStack stack : player.getInventory().getNonEquipmentItems()) {
			if (stack.getItem() instanceof DraughtItem item && item.draught() == draught) {
				n += stack.getCount();
			}
		}
		return n + (player.getOffhandItem().getItem() instanceof DraughtItem item && item.draught() == draught ? player.getOffhandItem().getCount() : 0);
	}

	/** Sips of {@code draught} in the pack's hunter's flasks. */
	public static int sips(Player player, Draught draught) {
		int n = 0;
		for (ItemStack stack : packAndOffhand(player)) {
			if (flaskOf(stack, draught)) {
				n += HuntersFlask.doses(stack);
			}
		}
		return n;
	}

	/** Spent phials in the pack that remember {@code draught}. */
	public static int spent(Player player, Draught draught) {
		Identifier id = BuiltInRegistries.ITEM.getKey(draught.item);
		int n = 0;
		for (ItemStack stack : packAndOffhand(player)) {
			Refills.Was was = stack.get(Refills.WAS);
			if (stack.is(Refills.SPENT_PHIAL) && was != null && was.item().equals(id)) {
				n += stack.getCount();
			}
		}
		return n;
	}

	/** The best grade (1 to 3) of {@code draught} the pack holds, in a flask or a bottle; 0 if none. */
	public static int bestTier(Player player, Draught draught) {
		int best = 0;
		for (ItemStack stack : packAndOffhand(player)) {
			if (stack.getItem() instanceof DraughtItem item && item.draught() == draught) {
				best = Math.max(best, Draughts.tier(stack));
			} else if (flaskOf(stack, draught)) {
				HuntersFlask.Contents c = stack.get(HuntersFlask.CONTENTS);
				best = Math.max(best, c == null ? 0 : Draughts.tier(c.bottle()));
			}
		}
		return best;
	}

	/** The load drinking {@code draught} of grade {@code tier} would put in {@code player} (after tolerance; both sides). */
	public static int load(Player player, Draught draught, int tier) {
		int t = Math.max(1, Math.min(3, tier));
		int strength = draught == Draught.CLEANSER ? Draughts.CLEANSER_AFTER[t - 1]
			: draught.monster() ? Draughts.MONSTER_STRENGTH : Draughts.STRENGTH[t - 1];
		return com.jaymospowers.alchemy.toxic.Toxicity.preview(player, strength);
	}

	private static boolean flaskOf(ItemStack stack, Draught draught) {
		if (!(stack.getItem() instanceof HuntersFlask)) {
			return false;
		}
		HuntersFlask.Contents c = stack.get(HuntersFlask.CONTENTS);
		return c != null && c.item().equals(BuiltInRegistries.ITEM.getKey(draught.item));
	}

	private static List<ItemStack> packAndOffhand(Player player) {
		List<ItemStack> out = new ArrayList<>(player.getInventory().getNonEquipmentItems());
		out.add(player.getOffhandItem());
		return out;
	}

	// ---- drinking -----------------------------------------------------------------------------------------------------

	/** Drinks {@code draught} from the window: a flask's sip first, else the best bottle. True if anything was drunk. */
	public static boolean drink(ServerPlayer player, Draught draught) {
		if (!player.isAlive() || player.isSpectator() || !hunter(player) || !crafted(player, draught)) {
			return false;
		}
		// a sip from a flask that holds it (the fullest, a sip lasting longer)
		ItemStack flask = null;
		for (ItemStack stack : packAndOffhand(player)) {
			if (flaskOf(stack, draught) && (flask == null || HuntersFlask.doses(stack) > HuntersFlask.doses(flask))) {
				flask = stack;
			}
		}
		if (flask != null && flask.getItem() instanceof HuntersFlask item) {
			item.sip(flask, player);
			return true;
		}
		// else the best-graded bottle in the pack
		ItemStack bottle = best(player, draught);
		if (bottle == null) {
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.quick_draught.none", draught.item.getName(new ItemStack(draught.item))));
			return false;
		}
		ItemStack drunk = bottle.copyWithCount(1);
		bottle.shrink(1);
		Draughts.drink(player, draught, Draughts.tier(drunk), 1.0, drunk);
		player.getInventory().placeItemBackInInventory(Refills.spentPhial(drunk), Prediction.SERVER_ONLY);
		return true;
	}

	private static @Nullable ItemStack best(Player player, Draught draught) {
		ItemStack best = null;
		for (ItemStack stack : packAndOffhand(player)) {
			if (stack.getItem() instanceof DraughtItem item && item.draught() == draught && !stack.isEmpty()
				&& (best == null || Draughts.tier(stack) > Draughts.tier(best))) {
				best = stack;
			}
		}
		return best;
	}

	// ---- the brewing stand --------------------------------------------------------------------------------------------

	/**
	 * A brewing stand used with strong spirit in hand, when anything on you needs refilling: refilled ({@link Refills#refill})
	 * instead of the stand's screen. Otherwise the stand opens as ever.
	 */
	private static InteractionResult brewingStand(Player player) {
		if (!player.getMainHandItem().is(Refills.SPIRIT) || player.isSpectator()) {
			return InteractionResult.PASS;
		}
		if (player.level().isClientSide()) {
			return Refills.needs(player) ? InteractionResult.SUCCESS : InteractionResult.PASS;
		}
		if (!(player instanceof ServerPlayer server) || !Refills.needs(server)) {
			return InteractionResult.PASS;
		}
		int n = Refills.refill(server);
		server.sendOverlayMessage(Component.translatable(n > 0 ? "message.jaymospowers.bench.refilled" : "message.jaymospowers.bench.nothing", n));
		return InteractionResult.SUCCESS;
	}
}

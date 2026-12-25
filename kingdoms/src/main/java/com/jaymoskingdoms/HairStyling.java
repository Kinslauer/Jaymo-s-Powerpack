package com.jaymoskingdoms;

import com.jaymoskingdoms.money.Money;
import java.util.List;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * Doing someone else's hair (Andy's hair salon pick B4): scissors or shears trim it, a hair tie ties it back, a razor
 * shaves their beard, on another player or a villager. A villager lets only family and good friends near their hair, or
 * anyone they don't dislike when it's grown past how they like it (a trim is then what they want, and they pay a coin for
 * it out of their own purse: {@link HairErrands}). Another player is asked first on a small talk card, never in chat. Sneaking still talks, and
 * someone who can't stop you (held, bound, downed or asleep) still only gives up a lock ({@link Hair}). MCA's comb on a
 * villager follows the same rule ({@link #letsComb}); on another player, once they agree, it combs their hair into its next
 * style (with Immersive Hair Growth; Andy: tools just quick-style), or opens MCA's comb screen for them without it (Andy:
 * "maybe it opens the screen for them"), restyling within their length as their own comb would.
 */
public final class HairStyling {
	/** MCA hearts that make a good friend. */
	static final int FRIEND_HEARTS = 40;
	/** What a villager pays for a trim they wanted (silver), and the hearts it wins. */
	static final int WANTED_PAY = 1, WANTED_HEARTS = 3;
	static final int CUT = 1, TIE = 2, SHAVE = 3;

	/** Server → client: your hair is being combed (by someone you agreed to): MCA's comb screen opens on it. */
	public record Comb() implements net.minecraft.network.protocol.common.custom.CustomPacketPayload {
		public static final Type<Comb> TYPE = new Type<>(JaymosKingdoms.id("hair_combed"));
		public static final net.minecraft.network.codec.StreamCodec<net.minecraft.network.RegistryFriendlyByteBuf, Comb> CODEC =
			net.minecraft.network.codec.StreamCodec.unit(new Comb());

		@Override
		public Type<Comb> type() {
			return TYPE;
		}
	}

	private HairStyling() {
	}

	static void register() {
		net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry.clientboundPlay().register(Comb.TYPE, Comb.CODEC);
		UseEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
			if (!(level instanceof ServerLevel server) || !(player instanceof ServerPlayer p) || !McaCompat.LOADED || p.isShiftKeyDown()
				|| !(entity instanceof LivingEntity who) || !(who instanceof Villager || who instanceof ServerPlayer) || !McaHair.has(who)) {
				return InteractionResult.PASS;
			}
			ItemStack stack = p.getItemInHand(hand);
			int tool = toolOf(stack);
			if (tool == 0 || tool == CUT && Hair.still(who)) {
				// (a lock from someone who can't stop you is Hair's)
				return InteractionResult.PASS;
			}
			if (p.getCooldowns().isOnCooldown(stack)) {
				return InteractionResult.SUCCESS;
			}
			if (who instanceof ServerPlayer other) {
				offer(server, p, other, tool);
			} else if (who instanceof Villager v) {
				boolean wants = HairErrands.wantsTrim(server, v) && tool == CUT && McaCompat.heartsOf(v, p) >= 0;
				if (!wants && !friendly(p, v)) {
					Speech.tell(server, v, p, Component.translatable("hair.jaymoskingdoms.style.refuse." + server.getRandom().nextInt(2)), Speech.WHITE);
					return InteractionResult.SUCCESS;
				}
				if (style(server, p, v, tool) && wants) {
					// what they wanted: they pay for it, and think the better of you
					HairErrands.done(v);
					long paid = NpcPockets.take(server, v, Money.worth(WANTED_PAY)).value();
					if (paid > 0L) {
						Money.pay(p, paid);
					}
					McaCompat.hearts(v, p, WANTED_HEARTS);
					Speech.tell(server, v, p, Component.translatable("hair.jaymoskingdoms.style.thanks"), Speech.WHITE);
				}
			}
			return InteractionResult.SUCCESS;
		});
	}

	private static int toolOf(ItemStack stack) {
		return stack.is(HairGrowth.SCISSORS) || stack.is(Items.SHEARS) ? CUT : stack.is(HairGrowth.HAIR_TIE) ? TIE : stack.is(HairGrowth.RAZOR) ? SHAVE : 0;
	}

	/** Whether {@code villager} lets {@code player} do their hair: family, or a good friend. */
	static boolean friendly(ServerPlayer player, Villager villager) {
		return McaCompat.family(villager, player) || McaCompat.heartsOf(villager, player) >= FRIEND_HEARTS;
	}

	/**
	 * MCA's comb on {@code target} ({@code McaCombMixin}): a villager who won't let you says so; another player is asked.
	 * With Immersive Hair Growth their hair is combed into its next style there and then (once they agree); without it,
	 * MCA's comb screen opens for them ({@link Comb}). False when MCA's own comb mustn't go on.
	 */
	public static boolean letsComb(ServerPlayer player, LivingEntity target) {
		if (McaCompat.LOADED && target instanceof ServerPlayer other && McaHair.has(other)) {
			Menus.ask(other, player, Component.translatable("hair.jaymoskingdoms.style.ask.comb"), List.of(
				Menus.Choice.of(Component.translatable("hair.jaymoskingdoms.style.yes"), p -> {
					if (HairGrowth.threeD(p)) {
						combed(player, HairGrowth.combOther(p.level(), p));
					} else if (net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.canSend(p, Comb.TYPE)) {
						HairGrowth.combing(p);
						net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.send(p, new Comb());
					}
				}),
				Menus.Choice.of(Component.translatable("hair.jaymoskingdoms.style.no"),
					p -> player.sendSystemMessage(Component.translatable("hair.jaymoskingdoms.style.declined"), true))));
			player.sendSystemMessage(Component.translatable("hair.jaymoskingdoms.style.asked"), true);
			return false;
		}
		if (!McaCompat.LOADED || !(target instanceof Villager v)) {
			return true;
		}
		if (!friendly(player, v)) {
			Speech.tell(player.level(), v, player, Component.translatable("hair.jaymoskingdoms.style.refuse." + player.getRandom().nextInt(2)), Speech.WHITE);
			return false;
		}
		if (!HairGrowth.IHG) {
			return true;
		}
		combed(player, HairGrowth.combOther(player.level(), v));
		return false;
	}

	/** Tells {@code styler} what they combed someone's hair into ({@code combedInto}; null: it couldn't be). */
	private static void combed(ServerPlayer styler, @org.jspecify.annotations.Nullable Component combedInto) {
		styler.sendSystemMessage(combedInto == null ? Component.translatable("hair.jaymoskingdoms.style.cant_comb")
			: Component.translatable("hair.jaymoskingdoms.style.combed", combedInto), true);
	}

	/** {@code styler} offers to do {@code other}'s hair: a card for {@code other} to agree to or not. */
	private static void offer(ServerLevel level, ServerPlayer styler, ServerPlayer other, int tool) {
		String what = tool == CUT ? "cut" : tool == TIE ? "tie" : "shave";
		Menus.ask(other, styler, Component.translatable("hair.jaymoskingdoms.style.ask." + what), List.of(
			Menus.Choice.of(Component.translatable("hair.jaymoskingdoms.style.yes"), p -> {
				if (!style(level, styler, p, tool)) {
					styler.sendSystemMessage(Component.translatable("hair.jaymoskingdoms.style.nothing"), true);
				}
			}),
			Menus.Choice.of(Component.translatable("hair.jaymoskingdoms.style.no"),
				p -> styler.sendSystemMessage(Component.translatable("hair.jaymoskingdoms.style.declined"), true))));
		styler.sendSystemMessage(Component.translatable("hair.jaymoskingdoms.style.asked"), true);
	}

	/** {@code styler} does {@code tool}'s work on {@code who}'s hair, with the tool still in hand; false if there was nothing to do. */
	private static boolean style(ServerLevel level, ServerPlayer styler, LivingEntity who, int tool) {
		InteractionHand hand = toolOf(styler.getMainHandItem()) == tool ? InteractionHand.MAIN_HAND
			: toolOf(styler.getOffhandItem()) == tool ? InteractionHand.OFF_HAND : null;
		if (hand == null) {
			return false;
		}
		ItemStack stack = styler.getItemInHand(hand);
		boolean done = switch (tool) {
			case CUT -> HairGrowth.cutOther(level, who, stack.is(Items.SHEARS) ? HairGrowth.SHEAR_CUT : HairGrowth.SCISSOR_CUT);
			case TIE -> HairGrowth.tieOther(level, who);
			default -> HairGrowth.shaveOther(level, who);
		};
		if (!done) {
			styler.sendSystemMessage(Component.translatable("hair.jaymoskingdoms.style.nothing"), true);
			return false;
		}
		if (tool == TIE) {
			if (!styler.isCreative()) {
				stack.shrink(1);
			}
			level.playSound(null, who.getX(), who.getY(), who.getZ(), SoundEvents.ARMOR_EQUIP_LEATHER.value(), SoundSource.PLAYERS, 0.5F, 1.3F);
		} else {
			stack.hurtAndBreak(1, styler, hand);
			styler.getCooldowns().addCooldown(stack, 10);
			level.playSound(null, who.getX(), who.getEyeY(), who.getZ(), SoundEvents.SHEEP_SHEAR, SoundSource.PLAYERS, 0.6F, tool == SHAVE ? 1.8F : 1.4F);
		}
		if (tool == CUT) {
			// the cut hair is the cutter's to keep
			ItemStack lock = Hair.lockOf(who.getUUID(), CharacterNames.nameOf(who).getString());
			if (!styler.getInventory().add(lock)) {
				styler.drop(lock, false, net.minecraft.util.Prediction.SERVER_ONLY);
			}
		}
		HairGrowth.State s = HairGrowth.state(level, who);
		styler.sendSystemMessage(tool == SHAVE ? Component.translatable("hair.jaymoskingdoms.style.beard_now", HairGrowth.beardName(s.beardStage()))
			: Component.translatable("hair.jaymoskingdoms.style.now", HairGrowth.lengthName(s.length())), true);
		return true;
	}
}

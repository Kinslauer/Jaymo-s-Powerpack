package com.jaymoskingdoms;

import com.jaymoskingdoms.money.Money;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.ItemStack;

/**
 * The tailor's chair (Andy: "tailors might be able to have a salon as well"). A tailor's Haircut button names a fee and
 * opens MCA's hair page in the chair (the client's {@code SalonScreen}): any style picked there is cut to, as far as the
 * hair reaches (it never adds length; {@link HairGrowth#afterEdit}). The chair also gives a trim, a close crop, and a dye
 * in a natural shade (walnut, soot, henna, chamomile) that washes out after {@link HairGrowth#dyeDays}, or a dye washed
 * out. The chair shaves too, or trims a beard back. The cut (a shave with it) costs the tailor's rate once a sitting
 * ({@link Tailors#price}, as clothes do), the dye a little more.
 * <p>
 * Nothing picked shows at once: when the chair's screen closes, the tailor walks round the chair snipping
 * ({@link BarberChair}) and the new look shows when they're done. What's cut off lies in the tailor's basket for a day
 * ({@link HairBasket}) unless a coin more has it burned; and the tailor sells a wig ({@link HairGrowth#WIG}), for less if
 * the sitting cut enough hair to make one from.
 */
public final class HairSalon {
	public static final String COMMAND = "haircut";
	/** The cheapest cut, and what a dye costs on top. */
	static final int CUT_BASE = 2, DYE_EXTRA = 2;
	/** How near the tailor must be for the chair's work (blocks). */
	static final double NEAR = 8.0;
	/** The chair's work: a trim, a close crop, the four dyes, a dye washed out, a shave, a beard trimmed. */
	public static final int TRIM = 0, CROP = 1, DYE_FIRST = 2, WASH = 6, SHAVE = 7, BEARD_TRIM = 8;
	/** Having what's cut burned, buying a wig, and the screen closed (the work begins). */
	public static final int BURN = 9, WIG = 10, DONE = 11;
	/** What burning the cut hair costs, and a wig on top of the cut (none if the sitting cut {@link #WIG_ROWS} or more off). */
	static final int BURN_FEE = 1, WIG_EXTRA = 6;
	static final float WIG_ROWS = 6.0F;
	/** The natural dyes (MCA's ARGB): walnut brown, soot black, henna red, chamomile fair. */
	public static final int[] DYES = {0xFF4A2E1C, 0xFF1E1A18, 0xFF7E3218, 0xFFCFB27C};
	/** What a trim takes off (rows). */
	static final float TRIM_ROWS = 2.0F;

	/** Server → client: the chair is open for {@code fee} silver a cut and {@code dyeFee} a dye. */
	public record Open(int fee, int dyeFee) implements CustomPacketPayload {
		public static final Type<Open> TYPE = new Type<>(JaymosKingdoms.id("salon_open"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Open> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Open::fee,
			ByteBufCodecs.VAR_INT, Open::dyeFee, Open::new);

		@Override
		public Type<Open> type() {
			return TYPE;
		}
	}

	/** Client → server: one of the chair's buttons ({@link #TRIM} to {@link #WIG}), or {@link #DONE}. */
	public record Act(int act) implements CustomPacketPayload {
		public static final Type<Act> TYPE = new Type<>(JaymosKingdoms.id("salon_act"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Act> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Act::act, Act::new);

		@Override
		public Type<Act> type() {
			return TYPE;
		}
	}

	private HairSalon() {
	}

	static void register() {
		PayloadTypeRegistry.clientboundPlay().register(Open.TYPE, Open.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(Act.TYPE, Act.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Act.TYPE, (payload, context) -> act(context.player(), payload.act()));
	}

	/** The Haircut button on {@code villager}: a tailor names the fee and seats {@code player} in the chair. */
	public static void ask(ServerPlayer player, Villager villager) {
		ServerLevel level = (ServerLevel)villager.level();
		if (!Tailors.is(villager)) {
			Speech.tell(level, villager, player, Component.translatable("tailor.jaymoskingdoms.not"), Speech.WHITE);
			return;
		}
		if (!McaCompat.LOADED || !McaHair.has(player) || !ServerPlayNetworking.canSend(player, Open.TYPE)) {
			return;
		}
		int fee = Tailors.price(villager, player, CUT_BASE);
		if (!Money.canPay(player, Money.worth(fee))) {
			Speech.tell(level, villager, player, Component.translatable("tailor.jaymoskingdoms.cant_pay", fee), Speech.WHITE);
			return;
		}
		HairGrowth.openSalon(player, villager.getUUID(), fee);
		BarberChair.seat(player, villager);
		Speech.tell(level, villager, player, Component.translatable("salon.jaymoskingdoms.fee", fee), Speech.WHITE);
		ServerPlayNetworking.send(player, new Open(fee, fee + DYE_EXTRA));
	}

	private static void act(ServerPlayer player, int act) {
		HairGrowth.Session session = HairGrowth.session(player);
		Entity tailor = session == null || session.kind() != HairGrowth.Session.SALON || session.tailor() == null ? null
			: player.level().getEntity(session.tailor());
		if (tailor == null || !tailor.isAlive() || tailor.distanceTo(player) > NEAR || !McaHair.has(player)) {
			return;
		}
		if (act == DONE) {
			// the chair's screen is closed: the tailor sets to work on whatever was picked
			if (HairGrowth.pending(player) && tailor instanceof Villager v && !BarberChair.cutting(player)) {
				BarberChair.begin(player, v);
			}
			return;
		}
		if (act == BURN) {
			if (!Money.canPay(player, Money.worth(BURN_FEE))) {
				Speech.tell(player.level(), tailor, player, Component.translatable("tailor.jaymoskingdoms.cant_pay", BURN_FEE), Speech.WHITE);
				return;
			}
			Money.chargeUpTo(player, Money.worth(BURN_FEE));
			HairBasket.burn(tailor.getUUID(), player.getUUID());
			HairGrowth.burnPending(player);
			Speech.tell(player.level(), tailor, player, Component.translatable("salon.jaymoskingdoms.burned"), Speech.WHITE);
			return;
		}
		if (act == WIG) {
			// made from the hair just cut, if enough came off; else from the tailor's own store, at a price
			boolean own = HairGrowth.pendingCut(player) >= WIG_ROWS;
			int fee = own ? session.fee() : session.fee() + WIG_EXTRA;
			if (!Money.canPay(player, Money.worth(fee))) {
				Speech.tell(player.level(), tailor, player, Component.translatable("tailor.jaymoskingdoms.cant_pay", fee), Speech.WHITE);
				return;
			}
			Money.chargeUpTo(player, Money.worth(fee));
			ItemStack wig = new ItemStack(HairGrowth.WIG);
			if (!player.getInventory().add(wig)) {
				player.drop(wig, false, net.minecraft.util.Prediction.SERVER_ONLY);
			}
			Speech.tell(player.level(), tailor, player, Component.translatable(own ? "salon.jaymoskingdoms.wig_own" : "salon.jaymoskingdoms.wig_sold"),
				Speech.WHITE);
			return;
		}
		if (act == SHAVE || act == BEARD_TRIM) {
			// a shave or a beard trim is part of the sitting: paid for with the cut
			if (!HairGrowth.shave(player, act == SHAVE)) {
				Speech.tell(player.level(), tailor, player, Component.translatable("salon.jaymoskingdoms.no_beard"), Speech.WHITE);
				return;
			}
			charge(player, session);
			player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.SHEEP_SHEAR, SoundSource.PLAYERS, 0.4F, 1.8F);
		} else if (act == TRIM || act == CROP) {
			if (act == TRIM) {
				HairGrowth.trimBy(player, TRIM_ROWS);
			} else {
				HairGrowth.crop(player);
			}
			charge(player, session);
			player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.SHEEP_SHEAR, SoundSource.PLAYERS, 0.6F, 1.5F);
		} else if (act >= DYE_FIRST && act < DYE_FIRST + DYES.length || act == WASH) {
			int fee = session.fee() + DYE_EXTRA;
			if (!Money.canPay(player, Money.worth(fee))) {
				Speech.tell(player.level(), tailor, player, Component.translatable("tailor.jaymoskingdoms.cant_pay", fee), Speech.WHITE);
				return;
			}
			HairGrowth.dye(player, act == WASH ? HairGrowth.UNDYED : DYES[act - DYE_FIRST]);
			Money.chargeUpTo(player, Money.worth(fee));
			player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BUCKET_EMPTY, SoundSource.PLAYERS, 0.4F, 1.4F);
			Speech.tell(player.level(), tailor, player, Component.translatable("salon.jaymoskingdoms.dyed"), Speech.WHITE);
		}
	}

	/** The cut is paid for, once a sitting (as much of the fee as {@code player} carries). */
	static void charge(ServerPlayer player, HairGrowth.Session session) {
		if (session.paid()) {
			return;
		}
		Money.chargeUpTo(player, Money.worth(session.fee()));
		HairGrowth.paid(player);
	}
}

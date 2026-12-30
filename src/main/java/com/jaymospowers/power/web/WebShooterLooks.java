package com.jaymospowers.power.web;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.costume.Costume;
import com.jaymospowers.costume.CostumeNet;
import io.netty.buffer.ByteBuf;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jspecify.annotations.Nullable;

/**
 * How a pair of web shooters looks: the plain steel cuffs they're made as, or one of four shapes, any of them in any dye.
 * Chosen at a Costume Table for the pair you wear, or else one you carry; it goes with the pair, on and off the wrists. It
 * changes nothing they do. A look is one number, so it fits in {@link WebShooters.Load}: the shape, plus 16 times one
 * more than the dye's id (0: bare steel).
 */
public final class WebShooterLooks {
	/** Another shape takes this many iron nuggets; another dye, one of that dye. Back to bare steel is free. */
	public static final int NUGGETS = 2;
	private static final int DYE = 16;

	/** The shapes, in the order saved: new ones only at the end. */
	public enum Shape {
		/** As they're made: a plain cuff. */
		CUFF,
		/** A plated bracer up the forearm, rimmed in steel. */
		BRACER,
		/** One thin band and a flat pad on the palm. */
		SLIM,
		/** Two barrels side by side along the palm. */
		TWIN,
		/** A round dial on the back of the forearm. */
		DIAL;

		public Component label() {
			return Component.translatable("item.jaymospowers.web_shooter.shape." + name().toLowerCase(Locale.ROOT));
		}
	}

	/** Client to server: this look for the pair, at the Costume Table at {@code pos}. */
	public record Fit(BlockPos pos, int look) implements CustomPacketPayload {
		public static final Type<Fit> TYPE = new Type<>(JaymosPowers.id("web_shooter_look"));
		public static final StreamCodec<ByteBuf, Fit> CODEC = StreamCodec.composite(BlockPos.STREAM_CODEC, Fit::pos,
			ByteBufCodecs.VAR_INT, Fit::look, Fit::new);

		@Override
		public Type<Fit> type() {
			return TYPE;
		}
	}

	private WebShooterLooks() {
	}

	static void register() {
		PayloadTypeRegistry.serverboundPlay().register(Fit.TYPE, Fit.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Fit.TYPE, (payload, context) -> {
			if (CostumeNet.atTable(context.player(), payload.pos())) {
				fit(context.player(), payload.look());
			}
		});
	}

	public static int of(Shape shape, @Nullable DyeColor dye) {
		return shape.ordinal() + (dye == null ? 0 : (dye.getId() + 1) * DYE);
	}

	/** The shape in a look (the plain cuff for one that isn't known here). */
	public static Shape shape(int look) {
		int i = look & DYE - 1;
		return i < Shape.values().length ? Shape.values()[i] : Shape.CUFF;
	}

	/** The dye in a look, or null for bare steel. */
	public static @Nullable DyeColor dye(int look) {
		int i = look / DYE;
		return i <= 0 || i > DyeColor.values().length ? null : DyeColor.byId(i - 1);
	}

	public static Component name(int look) {
		DyeColor dye = dye(look);
		return Component.translatable("item.jaymospowers.web_shooter.look", shape(look).label(),
			dye == null ? Component.translatable("item.jaymospowers.web_shooter.steel") : Costume.colourName(dye));
	}

	/** The pair a Costume Table would work on: the one worn, else one in hand, else the first carried; null with none. */
	public static WebShooters.@Nullable Load pair(Player player) {
		WebShooters.Load worn = WebShooters.worn(player);
		if (worn != null) {
			return worn;
		}
		ItemStack stack = carried(player);
		return stack.isEmpty() ? null : stack.getOrDefault(WebShooters.LOAD, WebShooters.Load.EMPTY);
	}

	private static ItemStack carried(Player player) {
		for (ItemStack held : new ItemStack[] {player.getMainHandItem(), player.getOffhandItem()}) {
			if (held.is(WebShooters.SHOOTER)) {
				return held;
			}
		}
		for (ItemStack stack : player.getInventory().getNonEquipmentItems()) {
			if (stack.is(WebShooters.SHOOTER)) {
				return stack;
			}
		}
		return ItemStack.EMPTY;
	}

	/** What going from one look to another takes. */
	public static List<CostumeNet.Need> cost(int from, int to) {
		List<CostumeNet.Need> out = new ArrayList<>();
		if (shape(from) != shape(to)) {
			out.add(new CostumeNet.Need(s -> s.is(Items.IRON_NUGGET), NUGGETS, new ItemStack(Items.IRON_NUGGET)));
		}
		DyeColor dye = dye(to);
		if (dye != null && dye != dye(from)) {
			out.add(CostumeNet.dye(dye));
		}
		return out;
	}

	/** Gives the player's pair {@code look}, for what it costs (nothing in creative). False if there's no pair, no change, or too little. */
	static boolean fit(ServerPlayer player, int look) {
		WebShooters.Load pair = pair(player);
		int wanted = of(shape(look), dye(look));
		if (pair == null || wanted == pair.look()) {
			return false;
		}
		List<CostumeNet.Need> cost = cost(pair.look(), wanted);
		if (!player.isCreative()) {
			for (CostumeNet.Need need : cost) {
				if (need.have(player) < need.count()) {
					player.sendOverlayMessage(Component.translatable("message.jaymospowers.costume.missing"));
					return false;
				}
			}
			for (CostumeNet.Need need : cost) {
				CostumeNet.take(player, need);
			}
		}
		if (WebShooters.worn(player) != null) {
			player.setAttached(WebShooters.WORN, pair.withLook(wanted));
		} else {
			carried(player).set(WebShooters.LOAD, pair.withLook(wanted));
		}
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ARMOR_EQUIP_IRON, SoundSource.PLAYERS, 0.8F, 1.4F);
		return true;
	}
}

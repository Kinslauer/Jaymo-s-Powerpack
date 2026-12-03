package com.jaymoskingdoms;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

/**
 * The card a trade city's market stall or order board shows ({@link ShopStalls}, {@link CityOrders}): what it says, the
 * thing it's about, and a button per thing to do (greyed out when it can't be done). Things in a city that nobody stands
 * behind (a stall whose holder is away, the board on the plaza) have a card of their own; the people (the bankers, the
 * titansmith) are talked to ({@link ZFighterFolk#ask}). The server keeps what each button does; the client only answers
 * which one was pressed ({@link Pick}).
 */
public final class CityCard {
	/** The card is answered only from this near its block (blocks). */
	static final double REACH = 8.0;

	/** Server → player: the card of the block at {@code pos}; {@code about} is the title's hover box (how the block works). */
	public record Show(BlockPos pos, Component title, ItemStack icon, List<Component> about, List<Component> lines, List<Component> options, List<Boolean> enabled)
		implements CustomPacketPayload {
		public static final Type<Show> TYPE = new Type<>(JaymosKingdoms.id("city_card"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Show> CODEC = CustomPacketPayload.codec(
			(p, buf) -> {
				buf.writeBlockPos(p.pos);
				ComponentSerialization.STREAM_CODEC.encode(buf, p.title);
				ItemStack.OPTIONAL_STREAM_CODEC.encode(buf, p.icon);
				buf.writeVarInt(p.about.size());
				for (Component c : p.about) {
					ComponentSerialization.STREAM_CODEC.encode(buf, c);
				}
				buf.writeVarInt(p.lines.size());
				for (Component c : p.lines) {
					ComponentSerialization.STREAM_CODEC.encode(buf, c);
				}
				buf.writeVarInt(p.options.size());
				for (int i = 0; i < p.options.size(); i++) {
					ComponentSerialization.STREAM_CODEC.encode(buf, p.options.get(i));
					buf.writeBoolean(p.enabled.get(i));
				}
			},
			buf -> {
				BlockPos pos = buf.readBlockPos();
				Component title = ComponentSerialization.STREAM_CODEC.decode(buf);
				ItemStack icon = ItemStack.OPTIONAL_STREAM_CODEC.decode(buf);
				int k = buf.readVarInt();
				List<Component> about = new ArrayList<>();
				for (int i = 0; i < k; i++) {
					about.add(ComponentSerialization.STREAM_CODEC.decode(buf));
				}
				int n = buf.readVarInt();
				List<Component> lines = new ArrayList<>();
				for (int i = 0; i < n; i++) {
					lines.add(ComponentSerialization.STREAM_CODEC.decode(buf));
				}
				int m = buf.readVarInt();
				List<Component> options = new ArrayList<>();
				List<Boolean> enabled = new ArrayList<>();
				for (int i = 0; i < m; i++) {
					options.add(ComponentSerialization.STREAM_CODEC.decode(buf));
					enabled.add(buf.readBoolean());
				}
				return new Show(pos, title, icon, about, lines, options, enabled);
			});

		@Override
		public Type<Show> type() {
			return TYPE;
		}
	}

	/** Player → server: they pressed button {@code option} on the card of the block at {@code pos} (-1: closed it). */
	public record Pick(BlockPos pos, int option) implements CustomPacketPayload {
		public static final Type<Pick> TYPE = new Type<>(JaymosKingdoms.id("city_card_pick"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Pick> CODEC = CustomPacketPayload.codec(
			(p, buf) -> {
				buf.writeBlockPos(p.pos);
				buf.writeVarInt(p.option + 1);
			},
			buf -> new Pick(buf.readBlockPos(), buf.readVarInt() - 1));

		@Override
		public Type<Pick> type() {
			return TYPE;
		}
	}

	/** What each player's open card does: its block, and what a press does. */
	private record Open(BlockPos pos, List<Runnable> picks) {
	}

	private static final Map<UUID, Open> OPEN = new HashMap<>();

	private CityCard() {
	}

	static void register() {
		PayloadTypeRegistry.clientboundPlay().register(Show.TYPE, Show.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(Pick.TYPE, Pick.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Pick.TYPE, (payload, context) -> pick(context.player(), payload));
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> OPEN.clear());
	}

	/** Builds a card: lines, then buttons (each with what it does). */
	static final class Builder {
		final BlockPos pos;
		final Component title;
		ItemStack icon = ItemStack.EMPTY;
		final List<Component> about = new ArrayList<>();
		final List<Component> lines = new ArrayList<>();
		final List<Component> options = new ArrayList<>();
		final List<Boolean> enabled = new ArrayList<>();
		final List<Runnable> picks = new ArrayList<>();

		Builder(BlockPos pos, Component title) {
			this.pos = pos.immutable();
			this.title = title;
		}

		Builder icon(ItemStack stack) {
			this.icon = stack.copy();
			return this;
		}

		/** A line of how the block works: the title's hover box, off the card. */
		Builder about(Component text) {
			this.about.add(text);
			return this;
		}

		Builder line(Component text) {
			this.lines.add(text);
			return this;
		}

		Builder option(Component label, boolean on, Runnable pick) {
			this.options.add(label);
			this.enabled.add(on);
			this.picks.add(pick);
			return this;
		}

		void show(ServerPlayer player) {
			if (!ServerPlayNetworking.canSend(player, Show.TYPE)) {
				return;
			}
			OPEN.put(player.getUUID(), new Open(this.pos, List.copyOf(this.picks)));
			ServerPlayNetworking.send(player, new Show(this.pos, this.title, this.icon, List.copyOf(this.about), List.copyOf(this.lines), List.copyOf(this.options),
				List.copyOf(this.enabled)));
		}
	}

	private static void pick(ServerPlayer player, Pick pick) {
		Open open = OPEN.remove(player.getUUID());
		if (open == null || !open.pos().equals(pick.pos()) || pick.option() < 0 || pick.option() >= open.picks().size()) {
			return;
		}
		if (player.distanceToSqr(net.minecraft.world.phys.Vec3.atCenterOf(pick.pos())) > REACH * REACH || !player.isAlive()) {
			return;
		}
		open.picks().get(pick.option()).run();
	}
}

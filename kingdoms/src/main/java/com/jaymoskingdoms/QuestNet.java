package com.jaymoskingdoms;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.item.ItemStack;

/**
 * (0.5.29) The quests' packets. The server is the authority: it sends a giver's quests as words and items to show
 * ({@link Open}), the player's log for their tracker and the givers' marks ({@link Log}), and takes the player's choice
 * back ({@link Act}).
 */
public final class QuestNet {
	/** A quest's state as shown: on offer, taken, ready to turn in. */
	public static final int OFFER = 0, ACTIVE = 1, READY = 2;
	/** What the player chose: take it, turn it in, give it up; or they closed the screen (the giver may go about their day). */
	public static final int ACCEPT = 0, TURN_IN = 1, ABANDON = 2, CLOSE = 3;
	/** (0.7.125) The "giver" a bounty board's screen is opened for ({@link Bounties}): no entity. */
	public static final int BOARD = -7;
	/** (0.7.256) The "giver" a board's merchant orders screen is opened for ({@link MerchantOrders}): no entity. */
	public static final int ORDERS = -8;
	/** (0.7.530) The "giver" a board's town works screen is opened for ({@link TownProjects}): no entity. */
	public static final int PROJECTS = -9;
	/** (0.7.530) What a player chose on the town works screen (in {@link Act#action}): give goods, give a coin, give five coins. */
	public static final int GIVE_GOODS = 4, GIVE_COIN = 5, GIVE_COINS = 6;
	/** (gb-haggle) The player asked for more ({@link Haggle}). */
	public static final int HAGGLE = 7;

	/** One quest as the giver's screen shows it; {@code haggle}: the player may ask for more pay ({@link Haggle}). */
	public record View(String id, int state, boolean royal, Component title, Component text, Component objective, List<ItemStack> rewards, List<Component> extras,
		boolean haggle) {
		public View(String id, int state, boolean royal, Component title, Component text, Component objective, List<ItemStack> rewards, List<Component> extras) {
			this(id, state, royal, title, text, objective, rewards, extras, false);
		}

		/** This view, with asking for more offered. */
		View haggling() {
			return new View(this.id, this.state, this.royal, this.title, this.text, this.objective, this.rewards, this.extras, true);
		}

		static void write(RegistryFriendlyByteBuf buf, View v) {
			buf.writeUtf(v.id);
			buf.writeVarInt(v.state);
			buf.writeBoolean(v.royal);
			ComponentSerialization.STREAM_CODEC.encode(buf, v.title);
			ComponentSerialization.STREAM_CODEC.encode(buf, v.text);
			ComponentSerialization.STREAM_CODEC.encode(buf, v.objective);
			buf.writeVarInt(v.rewards.size());
			for (ItemStack stack : v.rewards) {
				ItemStack.OPTIONAL_STREAM_CODEC.encode(buf, stack);
			}
			components(buf, v.extras);
			buf.writeBoolean(v.haggle);
		}

		static View read(RegistryFriendlyByteBuf buf) {
			String id = buf.readUtf();
			int state = buf.readVarInt();
			boolean royal = buf.readBoolean();
			Component title = ComponentSerialization.STREAM_CODEC.decode(buf);
			Component text = ComponentSerialization.STREAM_CODEC.decode(buf);
			Component objective = ComponentSerialization.STREAM_CODEC.decode(buf);
			int n = buf.readVarInt();
			List<ItemStack> rewards = new ArrayList<>();
			for (int i = 0; i < n; i++) {
				rewards.add(ItemStack.OPTIONAL_STREAM_CODEC.decode(buf));
			}
			List<Component> extras = components(buf);
			return new View(id, state, royal, title, text, objective, rewards, extras, buf.readBoolean());
		}
	}

	/** Server → player: open {@code entityId}'s quests ({@code note}, if not empty, says why there are none). */
	public record Open(int entityId, Component giver, List<View> views, Component note) implements CustomPacketPayload {
		public static final Type<Open> TYPE = new Type<>(JaymosKingdoms.id("quests_open"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Open> CODEC = CustomPacketPayload.codec(
			(p, buf) -> {
				buf.writeVarInt(p.entityId);
				ComponentSerialization.STREAM_CODEC.encode(buf, p.giver);
				buf.writeVarInt(p.views.size());
				for (View v : p.views) {
					View.write(buf, v);
				}
				ComponentSerialization.STREAM_CODEC.encode(buf, p.note);
			},
			buf -> {
				int entity = buf.readVarInt();
				Component giver = ComponentSerialization.STREAM_CODEC.decode(buf);
				int n = buf.readVarInt();
				List<View> views = new ArrayList<>();
				for (int i = 0; i < n; i++) {
					views.add(View.read(buf));
				}
				return new Open(entity, giver, views, ComponentSerialization.STREAM_CODEC.decode(buf));
			});

		@Override
		public Type<Open> type() {
			return TYPE;
		}
	}

	/**
	 * One quest in the tracker: its id, its giver (for their mark), title, what's left, whether it's ready, and where it leads; what a tale's
	 * steps are all for ({@code aim}), and whether its line is something seen on a watch ({@code watching}) and not a thing to do.
	 */
	public record Tracked(String id, UUID giver, boolean royal, Component title, Component objective, boolean ready, Optional<BlockPos> target,
		Optional<Component> aim, boolean watching) {
	}

	/** Server → player: their quest log, for the tracker and the givers' marks. {@code pinned}: the id of the one they track alone, or "" ({@link Journal.Pin}). */
	public record Log(List<Tracked> quests, String pinned) implements CustomPacketPayload {
		public static final Type<Log> TYPE = new Type<>(JaymosKingdoms.id("quests_log"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Log> CODEC = CustomPacketPayload.codec(
			(p, buf) -> {
				buf.writeVarInt(p.quests.size());
				for (Tracked t : p.quests) {
					buf.writeUtf(t.id);
					UUIDUtil.STREAM_CODEC.encode(buf, t.giver);
					buf.writeBoolean(t.royal);
					ComponentSerialization.STREAM_CODEC.encode(buf, t.title);
					ComponentSerialization.STREAM_CODEC.encode(buf, t.objective);
					buf.writeBoolean(t.ready);
					buf.writeBoolean(t.target.isPresent());
					t.target.ifPresent(buf::writeBlockPos);
					buf.writeBoolean(t.aim.isPresent());
					t.aim.ifPresent(a -> ComponentSerialization.STREAM_CODEC.encode(buf, a));
					buf.writeBoolean(t.watching);
				}
				buf.writeUtf(p.pinned);
			},
			buf -> {
				int n = buf.readVarInt();
				List<Tracked> quests = new ArrayList<>();
				for (int i = 0; i < n; i++) {
					String id = buf.readUtf();
					UUID giver = UUIDUtil.STREAM_CODEC.decode(buf);
					boolean royal = buf.readBoolean();
					Component title = ComponentSerialization.STREAM_CODEC.decode(buf);
					Component objective = ComponentSerialization.STREAM_CODEC.decode(buf);
					boolean ready = buf.readBoolean();
					Optional<BlockPos> target = buf.readBoolean() ? Optional.of(buf.readBlockPos()) : Optional.empty();
					Optional<Component> aim = buf.readBoolean() ? Optional.of(ComponentSerialization.STREAM_CODEC.decode(buf)) : Optional.empty();
					quests.add(new Tracked(id, giver, royal, title, objective, ready, target, aim, buf.readBoolean()));
				}
				return new Log(quests, buf.readUtf());
			});

		@Override
		public Type<Log> type() {
			return TYPE;
		}
	}

	/** Player → server: {@code action} on quest {@code questId} at giver {@code entityId}. */
	public record Act(int entityId, String questId, int action) implements CustomPacketPayload {
		public static final Type<Act> TYPE = new Type<>(JaymosKingdoms.id("quests_act"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Act> CODEC = CustomPacketPayload.codec(
			(p, buf) -> {
				buf.writeVarInt(p.entityId);
				buf.writeUtf(p.questId);
				buf.writeVarInt(p.action);
			},
			buf -> new Act(buf.readVarInt(), buf.readUtf(), buf.readVarInt()));

		@Override
		public Type<Act> type() {
			return TYPE;
		}
	}

	/** Server → player: {@code who}'s quest mark glows for this player for {@code ticks} (they were sent to them in talk, {@link TroubleTalk}). */
	public record Point(java.util.UUID who, int ticks) implements CustomPacketPayload {
		public static final Type<Point> TYPE = new Type<>(JaymosKingdoms.id("quests_point"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Point> CODEC = CustomPacketPayload.codec(
			(p, buf) -> {
				net.minecraft.core.UUIDUtil.STREAM_CODEC.encode(buf, p.who);
				buf.writeVarInt(p.ticks);
			},
			buf -> new Point(net.minecraft.core.UUIDUtil.STREAM_CODEC.decode(buf), buf.readVarInt()));

		@Override
		public Type<Point> type() {
			return TYPE;
		}
	}

	private QuestNet() {
	}

	static void register() {
		PayloadTypeRegistry.clientboundPlay().register(Open.TYPE, Open.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(Log.TYPE, Log.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(Act.TYPE, Act.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(Point.TYPE, Point.CODEC);
	}

	private static void components(RegistryFriendlyByteBuf buf, List<Component> list) {
		buf.writeVarInt(list.size());
		for (Component c : list) {
			ComponentSerialization.STREAM_CODEC.encode(buf, c);
		}
	}

	private static List<Component> components(RegistryFriendlyByteBuf buf) {
		int n = buf.readVarInt();
		List<Component> list = new ArrayList<>();
		for (int i = 0; i < n; i++) {
			list.add(ComponentSerialization.STREAM_CODEC.decode(buf));
		}
		return list;
	}
}

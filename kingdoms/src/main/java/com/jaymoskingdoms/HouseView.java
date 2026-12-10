package com.jaymoskingdoms;

import com.jaymoskingdoms.money.Money;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

/**
 * Seeing a building before you pay for it. The builders' hire screen ({@code HouseViewScreen} on the client) lists what a
 * town's crew can put up for you ({@link HouseOrders#designs}), each with its size and price, and shows the one picked as a
 * turnable model, cut open floor by floor; you hire it there, bringing the materials or having them bought. The mason's
 * table's screen shows a world design or a pattern book in the same view ({@link MasonNet#LOOK}). The server keeps what was
 * offered (a {@link Session}) and sends each model when it's asked for, so the list opens at once.
 */
public final class HouseView {
	/** What the hire screen asks for: a design's model, to hire it (bringing the materials, or bought), or the builders' menu again. */
	public static final int SHOW = 0, BRING = 1, BUY = 2, BACK = 3;
	/** The token of a model sent for the mason's table (no hire screen behind it). */
	public static final int LOOK = -1;
	/** The row index of the house drawn with the planner (its model, and hiring it). */
	public static final int PLANNED = -2;
	/** How many houses "Surprise me" rolls, looking for one the player can pay for. */
	static final int SURPRISE_ROLLS = 24;
	/** The most cells (width x height x depth) a model is sent with; a bigger building is shown by its name only. */
	public static final int MAX_CELLS = 64 * 64 * 64;
	/** How far the player may be from whoever offered the list when they hire from it (blocks). */
	static final double REACH = 24.0;

	/** One building on the hire screen: its name, size, the blocks it costs, the fee, and the two ways to pay for materials. */
	public record Row(Component name, int w, int d, int h, int blocks, Component fee, int wood, int stone, Component bought) {
		static void write(RegistryFriendlyByteBuf buf, Row r) {
			ComponentSerialization.STREAM_CODEC.encode(buf, r.name);
			buf.writeVarInt(r.w);
			buf.writeVarInt(r.d);
			buf.writeVarInt(r.h);
			buf.writeVarInt(r.blocks);
			ComponentSerialization.STREAM_CODEC.encode(buf, r.fee);
			buf.writeVarInt(r.wood);
			buf.writeVarInt(r.stone);
			ComponentSerialization.STREAM_CODEC.encode(buf, r.bought);
		}

		static Row read(RegistryFriendlyByteBuf buf) {
			return new Row(ComponentSerialization.STREAM_CODEC.decode(buf), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(),
				ComponentSerialization.STREAM_CODEC.decode(buf), buf.readVarInt(), buf.readVarInt(), ComponentSerialization.STREAM_CODEC.decode(buf));
		}
	}

	/**
	 * Server to client: open the hire screen. {@code token} names this offer; {@code title} heads it (the town), {@code words}
	 * are what the builder says over it; {@code gift}: the town pays (one button, no price); {@code wing}: it's added on.
	 */
	public record Hire(int token, Component title, Component words, boolean gift, boolean wing, List<Row> rows, List<String> styles, boolean miners)
		implements CustomPacketPayload {
		public static final Type<Hire> TYPE = new Type<>(JaymosKingdoms.id("house_hire"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Hire> CODEC = CustomPacketPayload.codec((p, buf) -> {
			buf.writeVarInt(p.token);
			ComponentSerialization.STREAM_CODEC.encode(buf, p.title);
			ComponentSerialization.STREAM_CODEC.encode(buf, p.words);
			buf.writeBoolean(p.gift);
			buf.writeBoolean(p.wing);
			buf.writeVarInt(p.rows.size());
			p.rows.forEach(r -> Row.write(buf, r));
			buf.writeVarInt(p.styles.size());
			p.styles.forEach(k -> buf.writeUtf(k, 64));
			buf.writeBoolean(p.miners);
		}, buf -> {
			int token = buf.readVarInt();
			Component title = ComponentSerialization.STREAM_CODEC.decode(buf), words = ComponentSerialization.STREAM_CODEC.decode(buf);
			boolean gift = buf.readBoolean(), wing = buf.readBoolean();
			int n = Math.min(buf.readVarInt(), HouseOrders.MAX_DESIGNS);
			List<Row> rows = new ArrayList<>();
			for (int i = 0; i < n; i++) {
				rows.add(Row.read(buf));
			}
			int ns = Math.min(buf.readVarInt(), HousePlanner.Style.values().length);
			List<String> styles = new ArrayList<>();
			for (int i = 0; i < ns; i++) {
				styles.add(buf.readUtf(64));
			}
			return new Hire(token, title, words, gift, wing, rows, styles, buf.readBoolean());
		});

		@Override
		public Type<Hire> type() {
			return TYPE;
		}
	}

	/**
	 * Server to client: a building's blocks. {@code token} and {@code index}: which offer and row it's for ({@link #LOOK} for
	 * the mason's table); {@code w}/{@code h}/{@code d}: its size; {@code palette}: block state ids ({@link Block#getId});
	 * {@code cells}: x fastest, then z, then y, each 0 for nothing or a palette index + 1. An empty palette: too big to send.
	 */
	public record Model(int token, int index, Component title, int w, int h, int d, int[] palette, int[] cells) implements CustomPacketPayload {
		public static final Type<Model> TYPE = new Type<>(JaymosKingdoms.id("house_model"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Model> CODEC = CustomPacketPayload.codec(Model::write, Model::read);

		private static void write(Model p, RegistryFriendlyByteBuf buf) {
			buf.writeVarInt(p.token);
			buf.writeVarInt(p.index);
			ComponentSerialization.STREAM_CODEC.encode(buf, p.title);
			buf.writeVarInt(p.w);
			buf.writeVarInt(p.h);
			buf.writeVarInt(p.d);
			buf.writeVarIntArray(p.palette);
			// (run-length: most of a house is air or long runs of wall)
			List<int[]> runs = new ArrayList<>();
			for (int i = 0; i < p.cells.length; ) {
				int v = p.cells[i], j = i + 1;
				while (j < p.cells.length && p.cells[j] == v) {
					j++;
				}
				runs.add(new int[] {j - i, v});
				i = j;
			}
			buf.writeVarInt(runs.size());
			for (int[] r : runs) {
				buf.writeVarInt(r[0]);
				buf.writeVarInt(r[1]);
			}
		}

		private static Model read(RegistryFriendlyByteBuf buf) {
			int token = buf.readVarInt(), index = buf.readVarInt();
			Component title = ComponentSerialization.STREAM_CODEC.decode(buf);
			int w = buf.readVarInt(), h = buf.readVarInt(), d = buf.readVarInt();
			int[] palette = buf.readVarIntArray(MAX_CELLS);
			long size = (long)w * h * d;
			int[] cells = new int[size > 0 && size <= MAX_CELLS ? (int)size : 0];
			int runs = buf.readVarInt(), at = 0;
			for (int r = 0; r < runs; r++) {
				int n = buf.readVarInt(), v = buf.readVarInt();
				for (int k = 0; k < n && at < cells.length; k++) {
					cells[at++] = v;
				}
			}
			return new Model(token, index, title, w, h, d, palette, cells);
		}

		@Override
		public Type<Model> type() {
			return TYPE;
		}
	}

	/** Client to server: {@code action} on row {@code index} of offer {@code token}. */
	public record Act(int token, int action, int index) implements CustomPacketPayload {
		public static final Type<Act> TYPE = new Type<>(JaymosKingdoms.id("house_act"));
		public static final StreamCodec<FriendlyByteBuf, Act> CODEC = CustomPacketPayload.codec((p, buf) -> {
			buf.writeVarInt(p.token);
			buf.writeVarInt(p.action);
			buf.writeVarInt(p.index);
		}, buf -> new Act(buf.readVarInt(), buf.readVarInt(), buf.readVarInt()));

		@Override
		public Type<Act> type() {
			return TYPE;
		}
	}

	/** Client to server: draw the house {@code spec} ({@link HousePlanner.Spec#id}) for offer {@code token}, or roll one ({@code surprise}). */
	public record Plan(int token, String spec, boolean surprise) implements CustomPacketPayload {
		public static final Type<Plan> TYPE = new Type<>(JaymosKingdoms.id("house_plan_ask"));
		public static final StreamCodec<FriendlyByteBuf, Plan> CODEC = CustomPacketPayload.codec((p, buf) -> {
			buf.writeVarInt(p.token);
			buf.writeUtf(p.spec, 128);
			buf.writeBoolean(p.surprise);
		}, buf -> new Plan(buf.readVarInt(), buf.readUtf(128), buf.readBoolean()));

		@Override
		public Type<Plan> type() {
			return TYPE;
		}
	}

	/**
	 * Server to client: the house drawn with the planner: its spec (a rolled one's too), its row (size, blocks, price) and
	 * what was left out ({@code note}, empty for nothing). Its model follows as row {@link #PLANNED}.
	 */
	public record Quote(int token, String spec, Row row, Component note) implements CustomPacketPayload {
		public static final Type<Quote> TYPE = new Type<>(JaymosKingdoms.id("house_quote"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Quote> CODEC = CustomPacketPayload.codec((p, buf) -> {
			buf.writeVarInt(p.token);
			buf.writeUtf(p.spec, 128);
			Row.write(buf, p.row);
			ComponentSerialization.STREAM_CODEC.encode(buf, p.note);
		}, buf -> new Quote(buf.readVarInt(), buf.readUtf(128), Row.read(buf), ComponentSerialization.STREAM_CODEC.decode(buf)));

		@Override
		public Type<Quote> type() {
			return TYPE;
		}
	}

	/** The house a player last drew with the planner, for offer {@code token}. */
	private record Planned(int token, HouseOrders.Design design, Blueprint blueprint) {
	}

	/** What a player was offered: by whom, for which town, what was asked for, and each building with its blueprint. */
	private record Session(int token, int speaker, int faction, HouseOrders.Ask ask, List<HouseOrders.Design> designs, List<Blueprint> blueprints) {
	}

	private static final Map<UUID, Session> SESSIONS = new HashMap<>();
	private static final Map<UUID, Planned> PLANNED_HOUSES = new HashMap<>();
	private static int nextToken = 1;

	private HouseView() {
	}

	static void register() {
		PayloadTypeRegistry.clientboundPlay().register(Hire.TYPE, Hire.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(Model.TYPE, Model.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(Quote.TYPE, Quote.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(Act.TYPE, Act.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(Plan.TYPE, Plan.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Act.TYPE, (payload, context) -> act(context.player(), payload));
		ServerPlayNetworking.registerGlobalReceiver(Plan.TYPE, (payload, context) -> plan(context.player(), payload));
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			SESSIONS.remove(handler.player.getUUID());
			PLANNED_HOUSES.remove(handler.player.getUUID());
		});
	}

	/** Whether {@code player}'s client shows the hire screen (else the builders list the designs in talk). */
	static boolean canShow(ServerPlayer player) {
		return ServerPlayNetworking.canSend(player, Hire.TYPE);
	}

	private static Component t(String key, Object... args) {
		return Component.translatable("house_orders.jaymoskingdoms." + key, args);
	}

	/** {@code speaker} offers {@code player} what {@code f}'s builders can put up, on the hire screen. */
	static void open(ServerLevel level, ServerPlayer player, LivingEntity speaker, Faction f, HouseOrders.Ask ask) {
		MinecraftServer server = level.getServer();
		List<HouseOrders.Design> designs = new ArrayList<>();
		List<Blueprint> blueprints = new ArrayList<>();
		List<Row> rows = new ArrayList<>();
		long perBlock = HouseOrders.perBlock(server, f, player);
		for (HouseOrders.Design d : HouseOrders.designs(level, player, f)) {
			if (rows.size() >= HouseOrders.MAX_DESIGNS) {
				break;
			}
			Blueprint bp = HouseOrders.blueprint(level, f, d.entry(), d.variant());
			if (bp == null) {
				continue;
			}
			designs.add(d);
			blueprints.add(bp);
			rows.add(row(level, f, d.name(), bp, perBlock).row());
		}
		int token = nextToken++;
		SESSIONS.put(player.getUUID(), new Session(token, speaker.getId(), f.id(), ask, designs, blueprints));
		PLANNED_HOUSES.remove(player.getUUID());
		List<String> styles = new ArrayList<>();
		if (ask.kind() != HouseOrders.WING) {
			for (HousePlanner.Style st : HousePlanner.styles(level, f)) {
				styles.add(st.key());
			}
		}
		Component words = t(rows.isEmpty() ? styles.isEmpty() ? "which.none" : "which.plan" : ask.kind() == HouseOrders.WING ? "which.wing"
			: "which." + level.getRandom().nextInt(2));
		Speech.sayTo(level, speaker, player, words, Speech.WHITE);
		ServerPlayNetworking.send(player, new Hire(token, t("view.title", f.name()), words, ask.gift(), ask.kind() == HouseOrders.WING, rows, styles,
			HouseMines.hasMiners(level.getServer(), f)));
	}

	/** A row, and what it costs in all: the fee and the materials bought ({@code total}, to weigh against a purse). */
	private record Priced(Row row, long total) {
	}

	/** Building {@code bp} for {@code f}'s builders as a row: its size, blocks, fee and both ways to pay for the materials. */
	private static Priced row(ServerLevel level, Faction f, Component name, Blueprint bp, long perBlock) {
		Map<Item, Integer> eighths = new LinkedHashMap<>();
		int blocks = HouseOrders.costed(level, f, bp, eighths);
		int wood = 0, stone = 0;
		for (var e : Materials.whole(eighths).entrySet()) {
			if (e.getKey() == Items.COBBLESTONE) {
				stone += e.getValue();
			} else {
				wood += e.getValue();
			}
		}
		// (a planned house's cellar and mine: the digging, as labour)
		long fee = (blocks + HousePlanner.labour(bp.id())) * perBlock, goods = HouseOrders.goods(level.getServer(), eighths);
		return new Priced(new Row(name, bp.width(), bp.depth(), bp.height(), blocks, Money.text(f, fee), wood, stone, Money.text(f, goods)), fee + goods);
	}

	/** The player's offer, if it's still good (the one who made it alive, near and of a town that stands). */
	private static @Nullable Session live(ServerPlayer player, int token) {
		Session s = SESSIONS.get(player.getUUID());
		if (s == null || s.token() != token) {
			return null;
		}
		Entity e = player.level().getEntity(s.speaker());
		Faction f = Factions.get(player.level().getServer(), s.faction());
		if (!(e instanceof LivingEntity speaker) || !speaker.isAlive() || f == null || speaker.distanceToSqr(player) > REACH * REACH) {
			SESSIONS.remove(player.getUUID());
			PLANNED_HOUSES.remove(player.getUUID());
			return null;
		}
		return s;
	}

	/** The planner: draws the house asked for (or rolls one the player can pay for), prices it and sends it with its model. */
	static void plan(ServerPlayer player, Plan p) {
		Session s = live(player, p.token());
		if (s == null || s.ask().kind() == HouseOrders.WING) {
			return;
		}
		ServerLevel level = player.level();
		Faction f = Factions.get(level.getServer(), s.faction());
		List<HousePlanner.Style> styles = HousePlanner.styles(level, f);
		if (styles.isEmpty()) {
			return;
		}
		long perBlock = HouseOrders.perBlock(level.getServer(), f, player);
		// (the same spec draws the same colours for the whole offer)
		long variant = HousePlanner.variant(p.token() * 0x9E3779B97F4A7C15L + player.getUUID().getMostSignificantBits(), player);
		HousePlanner.Spec spec = null;
		Blueprint bp = null;
		Priced priced = null;
		if (p.surprise()) {
			// a house that fits the purse (the town pays for a promised one): the first that does, else the cheapest rolled
			net.minecraft.util.RandomSource r = level.getRandom();
			for (int i = 0; i < SURPRISE_ROLLS; i++) {
				HousePlanner.Spec roll = HousePlanner.surprise(styles, r);
				Blueprint rolled = HouseOrders.blueprint(level, f, roll.id(), variant);
				if (rolled == null) {
					continue;
				}
				Priced pr = row(level, f, Component.empty(), rolled, perBlock);
				boolean fits = s.ask().gift() || Money.canPay(player, f, pr.total());
				if (fits || priced == null || pr.total() < priced.total()) {
					spec = roll;
					bp = rolled;
					priced = pr;
				}
				if (fits) {
					break;
				}
			}
		} else {
			spec = HousePlanner.Spec.parse(p.spec());
			if (spec != null && spec.mine() && !HouseMines.hasMiners(level.getServer(), f)) {
				// (no miners to send: the cellar alone)
				spec = new HousePlanner.Spec(spec.style(), spec.size(), spec.floors(), spec.rooms(), spec.garden(), true, false);
			}
			if (spec != null && styles.contains(spec.style())) {
				bp = HouseOrders.blueprint(level, f, spec.id(), variant);
				priced = bp == null ? null : row(level, f, Component.empty(), bp, perBlock);
			}
		}
		if (spec == null || bp == null || priced == null) {
			return;
		}
		Component name = t("design.planned", Component.translatable("house_planner.jaymoskingdoms.style." + spec.style().key()));
		HouseOrders.Design d = new HouseOrders.Design(spec.id(), variant, name);
		PLANNED_HOUSES.put(player.getUUID(), new Planned(p.token(), d, bp));
		List<HousePlanner.Room> out = HousePlanner.leftOut(spec);
		Component note = Component.empty();
		if (!out.isEmpty()) {
			net.minecraft.network.chat.MutableComponent names = Component.empty();
			for (int i = 0; i < out.size(); i++) {
				if (i > 0) {
					names.append(", ");
				}
				names.append(Component.translatable("house_planner.jaymoskingdoms.room." + out.get(i).key()));
			}
			note = Component.translatable("house_planner.jaymoskingdoms.left_out", names);
		}
		Row r = priced.row();
		ServerPlayNetworking.send(player, new Quote(p.token(), spec.id(), new Row(name, r.w(), r.d(), r.h(), r.blocks(), r.fee(), r.wood(), r.stone(), r.bought()),
			note));
		ServerPlayNetworking.send(player, model(p.token(), PLANNED, name, bp));
	}

	/** A choice from the hire screen. */
	static void act(ServerPlayer player, Act act) {
		Session s = live(player, act.token());
		if (s == null) {
			return;
		}
		ServerLevel level = player.level();
		LivingEntity speaker = (LivingEntity)level.getEntity(s.speaker());
		Faction f = Factions.get(level.getServer(), s.faction());
		int i = act.index();
		if (i == PLANNED && (act.action() == BRING || act.action() == BUY)) {
			Planned planned = PLANNED_HOUSES.get(player.getUUID());
			if (planned != null && planned.token() == s.token()) {
				SESSIONS.remove(player.getUUID());
				PLANNED_HOUSES.remove(player.getUUID());
				HouseOrders.order(level, player, speaker, f, s.ask(), planned.design(), act.action() == BUY);
			}
			return;
		}
		switch (act.action()) {
			case SHOW -> {
				if (i >= 0 && i < s.blueprints().size()) {
					ServerPlayNetworking.send(player, model(s.token(), i, s.designs().get(i).name(), s.blueprints().get(i)));
				}
			}
			case BRING, BUY -> {
				if (i >= 0 && i < s.designs().size()) {
					SESSIONS.remove(player.getUUID());
					HouseOrders.order(level, player, speaker, f, s.ask(), s.designs().get(i), act.action() == BUY);
				}
			}
			case BACK -> {
				SESSIONS.remove(player.getUUID());
				PLANNED_HOUSES.remove(player.getUUID());
				HouseOrders.menu(level, player, speaker, f);
			}
			default -> {
			}
		}
	}

	/** {@code bp} as a model for the client, under {@code title}. */
	static Model model(int token, int index, Component title, Blueprint bp) {
		int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE,
			maxZ = Integer.MIN_VALUE;
		for (Blueprint.Placement pl : bp.blocks()) {
			if (pl.state().isAir()) {
				continue;
			}
			minX = Math.min(minX, pl.offset().getX());
			minY = Math.min(minY, pl.offset().getY());
			minZ = Math.min(minZ, pl.offset().getZ());
			maxX = Math.max(maxX, pl.offset().getX());
			maxY = Math.max(maxY, pl.offset().getY());
			maxZ = Math.max(maxZ, pl.offset().getZ());
		}
		if (minX > maxX) {
			return new Model(token, index, title, 0, 0, 0, new int[0], new int[0]);
		}
		int w = maxX - minX + 1, h = maxY - minY + 1, d = maxZ - minZ + 1;
		if ((long)w * h * d > MAX_CELLS) {
			return new Model(token, index, title, w, h, d, new int[0], new int[0]);
		}
		Map<BlockState, Integer> palette = new LinkedHashMap<>();
		int[] cells = new int[w * h * d];
		for (Blueprint.Placement pl : bp.blocks()) {
			if (pl.state().isAir()) {
				continue;
			}
			int x = pl.offset().getX() - minX, y = pl.offset().getY() - minY, z = pl.offset().getZ() - minZ;
			cells[(y * d + z) * w + x] = palette.computeIfAbsent(pl.state(), st -> palette.size() + 1);
		}
		int[] ids = new int[palette.size()];
		for (var e : palette.entrySet()) {
			ids[e.getValue() - 1] = Block.getId(e.getKey());
		}
		return new Model(token, index, title, w, h, d, ids, cells);
	}

	/** The mason's table's Look: design or pattern book {@code name} ({@code book}) shown to {@code player} in the same view. */
	static void look(ServerPlayer player, String name, boolean book) {
		MinecraftServer server = player.level().getServer();
		Blueprint bp;
		Component title;
		if (book) {
			Library.Book b = Library.book(name);
			bp = b == null ? null : Library.whole(server, b);
			title = Component.literal(b == null ? name : b.name());
		} else {
			bp = Designs.blueprint(server, name.toLowerCase(java.util.Locale.ROOT));
			title = Component.literal(name);
		}
		if (bp == null) {
			MasonTable.tell(player, Component.translatable("message.jaymoskingdoms.library.unreadable", name).withStyle(net.minecraft.ChatFormatting.RED));
			return;
		}
		ServerPlayNetworking.send(player, model(LOOK, 0, title, bp));
	}
}

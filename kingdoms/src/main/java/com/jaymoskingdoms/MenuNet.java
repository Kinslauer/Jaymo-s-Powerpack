package com.jaymoskingdoms;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import com.jaymoskingdoms.money.Money;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import org.jspecify.annotations.Nullable;

/**
 * (0.7.649) What Jaymo's Powers' character menu needs from the server that the client doesn't already hold (the client
 * half is {@code MenuCompat}, {@code FactionScreen}): the realm you are sworn to, your rank and standing in it, its
 * relations, and the settlements you know, for the Map tab's pins. Asked for when the Faction or Map tab opens.
 */
public final class MenuNet {
	/** Settlements this far off (blocks) go on the map; further, only those that know your name. The most sent. */
	static final double PLACES_RANGE = 3000.0;
	static final int MAX_PLACES = 48;
	/** The most relations sent. */
	static final int MAX_RELATIONS = 16;
	/** The most names sent for your reputation, and wars for your realm's. */
	static final int MAX_REPUTATIONS = 24, MAX_FRONTS = 6;
	/** What the Faction tab asks of the server ({@link Act}): leave your realm, pay into its treasury, join its war party. */
	public static final int LEAVE = 0, DEPOSIT = 1, JOIN_WAR = 2;
	/** The amounts (silver) the Faction tab offers to pay into the treasury. */
	public static final int[] DEPOSITS = {10, 50, 100, 500};

	/** A settlement on the map: its name, colour (RGB) and seat. */
	public record Place(String name, int color, BlockPos seat) {
	}

	/** One stored relation: the other faction's name, colour and the relation's id ({@link Relation#id}). */
	public record Tie(String name, int color, String relation) {
	}

	/** What a faction thinks of you: its name, colour, and your reputation with it ({@link Reputation}). */
	public record Name(String name, int color, int reputation) {
	}

	/**
	 * One of your realm's wars: the enemy at the head of the other side, whether it's under way (else the warm-up), the
	 * minutes until it starts or at most until it ends, each side's score, and the peace offer standing
	 * ({@link DiplomacyNet#NO_OFFER}, {@link DiplomacyNet#OUR_OFFER}, {@link DiplomacyNet#THEIR_OFFER}).
	 */
	public record Front(String enemy, int color, boolean active, int minutes, int ours, int theirs, int offer) {
	}

	/**
	 * Server → player. {@code sworn}: whether the rest of the faction fields mean anything. {@code kind}: its
	 * {@link FactionType#key}; {@code rank}: your {@link Rank#key}; {@code next}: the standing the next rank takes (-1 at
	 * the top); {@code overlord}: the realm it answers to ("" none); {@code here}: you stand in the settlements' world.
	 * (Andy's pick w1) {@code names}: what the factions you know think of you (yours first); {@code fronts}: your realm's
	 * wars; {@code canJoin}: a war of your side is under way, so its war party may take you; {@code oath}: the horde you're
	 * sworn to, if any ("" none); {@code purse}: the coin you carry, worded. (Andy's pick p4, the Growth view)
	 * {@code ladder}: the lang key of your realm's tier names without the tier's number ("" none: no Growth view);
	 * {@code tier}: its tier now; {@code rungs}: how many tiers its ladder has (0: show the tier's name only);
	 * {@code needs}: what its next tier still needs ({@link Next}; null but for a player-ruled realm).
	 */
	public record Info(boolean sworn, String name, String kind, int color, String rank, int standing, int next, int members, int population,
		long treasury, String overlord, List<Tie> ties, List<Place> places, boolean here, long allowance, List<Name> names, List<Front> fronts,
		boolean canJoin, String oath, Component purse, String ladder, int tier, int rungs, @Nullable Next needs) implements CustomPacketPayload {
		public static final Type<Info> TYPE = new Type<>(JaymosKingdoms.id("menu_info"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Info> CODEC = CustomPacketPayload.codec(Info::write, Info::read);

		private void write(RegistryFriendlyByteBuf buf) {
			buf.writeBoolean(sworn);
			buf.writeUtf(name);
			buf.writeUtf(kind);
			buf.writeInt(color);
			buf.writeUtf(rank);
			buf.writeVarInt(standing);
			buf.writeVarInt(next);
			buf.writeVarInt(members);
			buf.writeVarInt(population);
			buf.writeVarLong(treasury);
			buf.writeUtf(overlord);
			buf.writeVarInt(ties.size());
			for (Tie t : ties) {
				buf.writeUtf(t.name);
				buf.writeInt(t.color);
				buf.writeUtf(t.relation);
			}
			buf.writeVarInt(places.size());
			for (Place p : places) {
				buf.writeUtf(p.name);
				buf.writeInt(p.color);
				buf.writeBlockPos(p.seat);
			}
			buf.writeBoolean(here);
			buf.writeVarLong(allowance);
			buf.writeVarInt(names.size());
			for (Name n : names) {
				buf.writeUtf(n.name);
				buf.writeInt(n.color);
				buf.writeVarInt(n.reputation + REPUTATION_SHIFT);
			}
			buf.writeVarInt(fronts.size());
			for (Front f : fronts) {
				buf.writeUtf(f.enemy);
				buf.writeInt(f.color);
				buf.writeBoolean(f.active);
				buf.writeVarInt(f.minutes);
				buf.writeVarInt(f.ours);
				buf.writeVarInt(f.theirs);
				buf.writeVarInt(f.offer);
			}
			buf.writeBoolean(canJoin);
			buf.writeUtf(oath);
			ComponentSerialization.STREAM_CODEC.encode(buf, purse);
			buf.writeUtf(ladder);
			buf.writeVarInt(tier);
			buf.writeVarInt(rungs);
			buf.writeBoolean(needs != null);
			if (needs != null) {
				buf.writeVarInt(needs.tier());
				buf.writeBoolean(needs.top());
				buf.writeVarInt(needs.folk());
				buf.writeVarInt(needs.folkNeeded());
				buf.writeVarInt(needs.buildings());
				buf.writeVarInt(needs.buildingsNeeded());
				buf.writeVarInt(needs.stone());
				buf.writeVarInt(needs.stoneNeeded());
				buf.writeBoolean(needs.wall());
				buf.writeBoolean(needs.off());
			}
		}

		private static Info read(RegistryFriendlyByteBuf buf) {
			boolean sworn = buf.readBoolean();
			String name = buf.readUtf(), kind = buf.readUtf();
			int color = buf.readInt();
			String rank = buf.readUtf();
			int standing = buf.readVarInt(), next = buf.readVarInt(), members = buf.readVarInt(), population = buf.readVarInt();
			long treasury = buf.readVarLong();
			String overlord = buf.readUtf();
			int n = buf.readVarInt();
			List<Tie> ties = new ArrayList<>();
			for (int i = 0; i < n; i++) {
				ties.add(new Tie(buf.readUtf(), buf.readInt(), buf.readUtf()));
			}
			n = buf.readVarInt();
			List<Place> places = new ArrayList<>();
			for (int i = 0; i < n; i++) {
				places.add(new Place(buf.readUtf(), buf.readInt(), buf.readBlockPos()));
			}
			boolean here = buf.readBoolean();
			long allowance = buf.readVarLong();
			n = buf.readVarInt();
			List<Name> names = new ArrayList<>();
			for (int i = 0; i < n; i++) {
				names.add(new Name(buf.readUtf(), buf.readInt(), buf.readVarInt() - REPUTATION_SHIFT));
			}
			n = buf.readVarInt();
			List<Front> fronts = new ArrayList<>();
			for (int i = 0; i < n; i++) {
				fronts.add(new Front(buf.readUtf(), buf.readInt(), buf.readBoolean(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt()));
			}
			boolean canJoin = buf.readBoolean();
			String oath = buf.readUtf();
			Component purse = ComponentSerialization.STREAM_CODEC.decode(buf);
			String ladder = buf.readUtf();
			int tier = buf.readVarInt(), rungs = buf.readVarInt();
			Next needs = null;
			if (buf.readBoolean()) {
				needs = new Next(buf.readVarInt(), buf.readBoolean(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(),
					buf.readVarInt(), buf.readVarInt(), buf.readBoolean(), buf.readBoolean());
			}
			return new Info(sworn, name, kind, color, rank, standing, next, members, population, treasury, overlord, ties, places, here, allowance, names, fronts,
				canJoin, oath, purse, ladder, tier, rungs, needs);
		}

		@Override
		public Type<Info> type() {
			return TYPE;
		}
	}

	/** Player → server: the Faction or Map tab opened. */
	public record Ask() implements CustomPacketPayload {
		public static final Type<Ask> TYPE = new Type<>(JaymosKingdoms.id("menu_ask"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Ask> CODEC = StreamCodec.unit(new Ask());

		@Override
		public Type<Ask> type() {
			return TYPE;
		}
	}

	/** Player → server: a lord draws {@code silver} from the treasury (nothing or less: all of today's allowance, {@link Withdrawals}). */
	public record Withdraw(int silver) implements CustomPacketPayload {
		public static final Type<Withdraw> TYPE = new Type<>(JaymosKingdoms.id("menu_withdraw"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Withdraw> CODEC = CustomPacketPayload.codec(
			(p, buf) -> buf.writeVarInt(p.silver), buf -> new Withdraw(buf.readVarInt()));

		@Override
		public Type<Withdraw> type() {
			return TYPE;
		}
	}

	/** Player → server: leave your realm ({@link #LEAVE}), pay {@code amount} silver into its treasury ({@link #DEPOSIT}), or join its war party ({@link #JOIN_WAR}). */
	public record Act(int action, int amount) implements CustomPacketPayload {
		public static final Type<Act> TYPE = new Type<>(JaymosKingdoms.id("menu_act"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Act> CODEC = CustomPacketPayload.codec(
			(p, buf) -> {
				buf.writeVarInt(p.action);
				buf.writeVarInt(p.amount);
			}, buf -> new Act(buf.readVarInt(), buf.readVarInt()));

		@Override
		public Type<Act> type() {
			return TYPE;
		}
	}

	/** Reputation runs from -1000; it's sent shifted to stay a small positive number. */
	static final int REPUTATION_SHIFT = 1000;

	private MenuNet() {
	}

	static void register() {
		PayloadTypeRegistry.clientboundPlay().register(Info.TYPE, Info.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(Ask.TYPE, Ask.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(Withdraw.TYPE, Withdraw.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(Act.TYPE, Act.CODEC);
		// (loads Withdrawals, so its saved attachment is registered before any world loads)
		Withdrawals.register();
		ServerPlayNetworking.registerGlobalReceiver(Ask.TYPE, (payload, context) -> send(context.player()));
		ServerPlayNetworking.registerGlobalReceiver(Withdraw.TYPE, (payload, context) -> {
			Withdrawals.draw(context.player(), payload.silver());
			send(context.player());
		});
		ServerPlayNetworking.registerGlobalReceiver(Act.TYPE, (payload, context) -> {
			act(context.player(), payload);
			send(context.player());
		});
	}

	/** (Andy's pick w1) What the Faction tab asked: the same as the operators' leave, deposit and war join commands do; the outcome on the action bar. */
	private static void act(ServerPlayer player, Act act) {
		Component said;
		if (act.action() == LEAVE) {
			said = KingdomCommands.leave(player).message();
		} else if (act.action() == DEPOSIT) {
			boolean offered = false;
			for (int d : DEPOSITS) {
				offered |= d == act.amount();
			}
			if (!offered) {
				return;
			}
			said = KingdomCommands.deposit(player, act.amount()).message();
		} else if (act.action() == JOIN_WAR) {
			said = WarParties.join(Factions.level(player.level().getServer()), player).message();
		} else {
			return;
		}
		player.sendSystemMessage(said, true);
	}

	private static void send(ServerPlayer player) {
		if (!ServerPlayNetworking.canSend(player, Info.TYPE)) {
			return;
		}
		MinecraftServer server = player.level().getServer();
		boolean here = player.level() == Factions.level(server);
		List<Place> places = new ArrayList<>();
		if (here) {
			Map<String, Integer> known = player.getAttachedOrElse(Reputation.REPUTATION, Map.of());
			for (Faction f : Factions.all(server).stream()
				.filter(f -> !f.fallen() && (known.containsKey(Integer.toString(f.id())) || f.seat().distToCenterSqr(player.position()) < PLACES_RANGE * PLACES_RANGE))
				.sorted(Comparator.comparingDouble(f -> f.seat().distToCenterSqr(player.position())))
				.limit(MAX_PLACES).toList()) {
				places.add(new Place(f.name(), f.styleColor(server).getTextureDiffuseColor() & 0xFFFFFF, f.seat()));
			}
		}
		Faction f = Factions.of(server, player.getUUID());
		List<Name> names = names(server, player, f);
		Faction oath = HordeCity.oathOf(server, player.getUUID());
		Component purse = Money.text(player, Money.count(player));
		boolean canJoin = WarParties.canJoin(server, player);
		if (f == null) {
			ServerPlayNetworking.send(player, new Info(false, "", "", 0, "", 0, -1, 0, 0, 0L, "", List.of(), places, here, 0L, names, List.of(), canJoin,
				oath == null ? "" : oath.name(), purse, "", 0, 0, null));
			return;
		}
		Faction.Member me = f.members().get(player.getUUID());
		int standing = me == null ? 0 : me.standing();
		// earned by standing, or set higher (a crowned lord)
		Rank rank = Rank.forStanding(standing);
		if (me != null && me.rank() > rank.ordinal() && me.rank() < Rank.values().length) {
			rank = Rank.values()[me.rank()];
		}
		int next = rank.ordinal() + 1 < Rank.values().length ? Rank.values()[rank.ordinal() + 1].standing : -1;
		Faction over = f.overlord() >= 0 ? Factions.get(server, f.overlord()) : null;
		List<Tie> ties = new ArrayList<>();
		for (Map.Entry<String, Relation> e : f.relations().entrySet()) {
			if (ties.size() >= MAX_RELATIONS) {
				break;
			}
			int other;
			try {
				other = Integer.parseInt(e.getKey());
			} catch (NumberFormatException ex) {
				continue;
			}
			Faction o = Factions.get(server, other);
			if (o == null || o.fallen()) {
				continue;
			}
			ties.add(new Tie(o.name(), o.styleColor(server).getTextureDiffuseColor() & 0xFFFFFF, Relations.between(f, o).id()));
		}
		Growth growth = growth(server, f);
		ServerPlayNetworking.send(player, new Info(true, f.name(), f.type().key(), f.styleColor(server).getTextureDiffuseColor() & 0xFFFFFF, rank.key(),
			standing, next, f.members().size(), f.holdings().population(), f.treasury(), over == null ? "" : over.name(), ties, places, here,
			me != null && Withdrawals.lord(me) ? Withdrawals.allowance(player, f) : 0L, names, fronts(server, f), canJoin, oath == null ? "" : oath.name(), purse,
			growth.ladder(), growth.tier(), growth.rungs(), growth.needs()));
	}

	/** (Andy's pick p4) What the Growth view shows of {@code f}: see {@link Info#ladder}. */
	private record Growth(String ladder, int tier, int rungs, @Nullable Next needs) {
	}

	/**
	 * (Andy's pick p4) What a player-ruled realm's next wall tier still needs, as {@link WalledTowns#nextNeeds} worked it
	 * out: its tier now, whether it's at the top, its folk, finished buildings and stored stone against what the next tier
	 * asks, whether its newest wall is closed (or it has none), and whether its ruler switched walling off.
	 */
	public record Next(int tier, boolean top, int folk, int folkNeeded, int buildings, int buildingsNeeded, int stone, int stoneNeeded, boolean wall,
		boolean off) {
		/** It climbs at its next day. */
		public boolean ready() {
			return !this.top && !this.off && this.wall && this.folk >= this.folkNeeded && this.buildings >= this.buildingsNeeded
				&& this.stone >= this.stoneNeeded;
		}
	}

	/**
	 * (Andy's pick p4) The Growth view of {@code f}: a player-ruled realm's ladder of wall tiers and what its next still
	 * needs; any other settlement's tier name if it has one ({@link WalledTowns#tierKey}), else none. Worked out only when
	 * the tab asks (its stores are counted then).
	 */
	private static Growth growth(MinecraftServer server, Faction f) {
		WalledTowns.Needs n = WalledTowns.nextNeeds(server, f);
		if (n != null) {
			return new Growth("camp.jaymoskingdoms.tier." + WalledTowns.Kind.REALM.id + ".", n.tier(), WalledTowns.Kind.REALM.tiers(),
				new Next(n.tier(), n.top(), n.folk(), n.folkNeeded(), n.buildings(), n.buildingsNeeded(), n.stone(), n.stoneNeeded(), n.wall(), n.off()));
		}
		String key = WalledTowns.tierKey(server, f);
		if (key == null || key.lastIndexOf('.') < 0) {
			return new Growth("", 0, 0, null);
		}
		return new Growth(key.substring(0, key.lastIndexOf('.') + 1), WalledTowns.tier(server, f), 0, null);
	}

	/** What the factions {@code player} has a name with think of them ({@code mine} first, then the strongest feelings), as {@code /kingdom reputation} listed it. */
	private static List<Name> names(MinecraftServer server, ServerPlayer player, @Nullable Faction mine) {
		List<Name> out = new ArrayList<>();
		Map<String, Integer> known = player.getAttachedOrElse(Reputation.REPUTATION, Map.of());
		List<Faction> factions = new ArrayList<>();
		for (String key : known.keySet()) {
			int id;
			try {
				id = Integer.parseInt(key);
			} catch (NumberFormatException ex) {
				continue;
			}
			Faction k = Factions.get(server, id);
			if (k != null && !k.fallen() && (mine == null || k.id() != mine.id())) {
				factions.add(k);
			}
		}
		factions.sort(Comparator.comparingInt(k -> -Math.abs(Reputation.get(player, k.id()))));
		if (mine != null) {
			factions.addFirst(mine);
		}
		for (Faction k : factions) {
			if (out.size() >= MAX_REPUTATIONS) {
				break;
			}
			out.add(new Name(k.name(), k.styleColor(server).getTextureDiffuseColor() & 0xFFFFFF, Reputation.get(player, k.id())));
		}
		return out;
	}

	/** {@code f}'s wars, as the war's status told them: the enemy, warm-up or under way, minutes, scores and any peace offer. */
	private static List<Front> fronts(MinecraftServer server, Faction f) {
		List<Front> out = new ArrayList<>();
		long now = Factions.level(server).getGameTime();
		for (WarData.War w : Wars.warsOf(server, f.id())) {
			if (out.size() >= MAX_FRONTS) {
				break;
			}
			int mine = Wars.sideOf(server, w, f.id());
			Faction enemy = Factions.get(server, Wars.otherSide(w, mine));
			if (enemy == null) {
				continue;
			}
			WarData.Side us = w.side(mine), them = w.other(mine);
			int minutes = (int)((w.active() ? Math.max(0L, w.startsAt() + Wars.maxTicks(server, w) - now) : Math.max(0L, w.startsAt() - now)) / 1200L);
			int offer = w.offerFrom() < 0 ? DiplomacyNet.NO_OFFER : w.offerFrom() == mine ? DiplomacyNet.OUR_OFFER : DiplomacyNet.THEIR_OFFER;
			out.add(new Front(enemy.name(), enemy.styleColor(server).getTextureDiffuseColor() & 0xFFFFFF, w.active(), minutes, us == null ? 0 : us.score(),
				them == null ? 0 : them.score(), offer));
		}
		return out;
	}
}

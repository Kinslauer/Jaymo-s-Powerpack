package com.jaymoskingdoms;

import com.jaymoskingdoms.FieldBattles.Battle;
import com.jaymoskingdoms.FieldBattles.Host;
import com.jaymoskingdoms.FieldBattles.Live;
import com.jaymoskingdoms.FieldBattles.Unit;
import com.jaymoskingdoms.equestrian.Breed;
import com.jaymoskingdoms.equestrian.Equestrian;
import com.jaymoskingdoms.fight.tactics.Comrades;
import com.jaymoskingdoms.fight.tactics.Formations;
import com.jaymoskingdoms.money.Money;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * (Andy's field-battle picks p1-p5, 2026-12-19) A player's part in a field battle.
 * <ul>
 * <li><b>Sworn</b> (p1): as their side musters (its camp the evening before, or drawing up on the field) a herald of
 * their host comes to them: take a place in the line, ride with the horse (a horse lent from the realm's stables if
 * they have none), or keep away, which costs a little standing ({@link #KEEP_AWAY}).</li>
 * <li><b>Unsworn</b> (p2): as at sieges, someone from each side comes in turn: sell your sword for pay now
 * ({@link #PAY}) and a share of the spoils, turn that side down (the other may still ask), or stay out and be left
 * alone.</li>
 * <li><b>Leading</b> (p3): a lord of the host's realm, or a ruler of one of its realms, may lead it. Then the orders
 * screen (the Orders key) shows the host's parts (foot, archers, horse, engines) and their orders (hold, advance,
 * loose, charge, fall back), and the formation keys give them: the shape key picks the next part, go-there advances
 * it (looses, for bows and engines), charge charges. A part never given an order is the captain's as before.</li>
 * <li><b>Your company</b> (p4): those who take your orders come with you and hold their own place at the end of the
 * line, under your orders as ever (a leader's on the screen's last row).</li>
 * <li><b>Rewards</b> (p5): for each who fought on the winning side, standing with it (reputation for a sellsword), a
 * share of the spoils from the loser's chest ({@link #SPOILS_PART}), a step up the ranks for one who fought well
 * ({@link #FOUGHT_WELL} downed, or the enemy commander), and the enemy's banner for the one who did most.</li>
 * </ul>
 * Who is on which side, as what, and the orders are kept with the battle ({@link Battle#players}); the rest is in memory.
 */
public final class FieldHeralds {
	/** Roles (in {@link Battle#players}, the low bits): none yet, in the line, with the horse, leading, out of it. */
	static final int NONE = 0, LINE = 1, HORSE = 2, LEAD = 3, OUT = 4;
	/** Flags: the side (host 1); asked by host 0, by host 1; paid as a sellsword. */
	static final int SIDE_1 = 8, ASKED_0 = 16, ASKED_1 = 32, SOLD = 64;
	/** The parts of a host and their orders (an order of -1: the captain's). */
	public static final int FOOT = 0, ARCHERS = 1, HORSES = 2, ENGINES = 3, PARTS = 4, ALL = -1, COMPANY = 4;
	public static final int HOLD = 0, ADVANCE = 1, LOOSE = 2, CHARGE = 3, FALL_BACK = 4, ORDERS = 5, CAPTAIN = -1;
	/** Players looked over this often (ticks); a herald goes to one within this of their camp or the field, from this far at most. */
	static final int SCAN = 40;
	static final double ASK_RANGE = 96.0, HERALD_RANGE = 96.0, ASK_REACH = 3.5;
	/** A herald walks this long at most, then asks from where he is if he's this near (else he gives up for now, and is tried again after this). */
	static final long WALK_MOST = 600L, AGAIN = 1200L;
	static final double ASK_FROM = 16.0;
	/** Keeping away costs this much standing; a sellsword is paid this many coins now (twice in a great war). */
	static final int KEEP_AWAY = 10, PAY = 6;
	/** Rewards: standing for a won field (more for its leader); reputation for a sellsword; downed to have fought well. */
	static final int WIN_STANDING = 20, LEAD_STANDING = 15, WIN_REPUTATION = 20, WELL_REPUTATION = 15, FOUGHT_WELL = 3;
	/** The spoils shared among the winning players: this part of the loser's chest, this much at most (twice in a great war). */
	static final float SPOILS_PART = 0.05F;
	static final long SPOILS_MOST = 60L;
	/** In the field: a player this near its middle while it's fought; on hand to hold off foes this near a player or their people. */
	static final double IN_FIELD = 96.0, AT_HAND = 6.0;
	/** A downing counts for whoever struck last within this long (ticks). */
	static final int CREDIT_TICKS = 100;
	/** A horse lent to a player for the field. */
	static final String LENT_TAG = "jaymoskingdoms.field_lent";

	/** Server → client: whether the player leads a host now, and its parts' orders (3 bits each, order + 1; -1 not leading). */
	public record Leading(int orders) implements CustomPacketPayload {
		public static final Type<Leading> TYPE = new Type<>(JaymosKingdoms.id("field_leading"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Leading> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, l -> l.orders() + 1,
			n -> new Leading(n - 1));

		@Override
		public Type<Leading> type() {
			return TYPE;
		}

		/** Part {@code part}'s order, or {@link #CAPTAIN}. */
		public int of(int part) {
			return ((this.orders >> (part * 3)) & 7) - 1;
		}
	}

	/** Client → server: part {@code part} ({@link #ALL} for all) of the host you lead is given {@code order} ({@link #CAPTAIN}: the captain takes it back). */
	public record Order(int part, int order) implements CustomPacketPayload {
		public static final Type<Order> TYPE = new Type<>(JaymosKingdoms.id("field_order"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Order> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, o -> o.part() + 1,
			ByteBufCodecs.VAR_INT, o -> o.order() + 1, (p, o) -> new Order(p - 1, o - 1));

		@Override
		public Type<Order> type() {
			return TYPE;
		}
	}

	/** The client's copy: what it was last told ({@code -1}: not leading). */
	public static volatile int clientLeading = -1;

	/** A herald on his way: to whom, for which battle and host, since when. */
	private record Ask(int battle, int host, UUID herald, long since) {
	}

	private static final Map<UUID, Ask> ASKS = new HashMap<>();
	/** Not to be asked again before (game time): a herald who couldn't reach them. */
	private static final Map<UUID, Long> NOT_BEFORE = new HashMap<>();
	/** The part a leading player's keys give orders to. */
	private static final Map<UUID, Integer> PART = new HashMap<>();
	/** What each leading player was last told. */
	private static final Map<UUID, Integer> SENT = new HashMap<>();
	/** Horses lent to players for a field: horse → battle. */
	private static final Map<UUID, Integer> LENT = new HashMap<>();

	private FieldHeralds() {
	}

	static void register() {
		PayloadTypeRegistry.clientboundPlay().register(Leading.TYPE, Leading.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(Order.TYPE, Order.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Order.TYPE, (payload, context) -> order(context.player(), payload.part(), payload.order(), true));
		ServerTickEvents.END_SERVER_TICK.register(FieldHeralds::lent);
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity instanceof AbstractHorse && entity.entityTags().contains(LENT_TAG) && !LENT.containsKey(entity.getUUID())) {
				// (lent for a field before a restart: its battle is over)
				LENT.put(entity.getUUID(), Integer.MIN_VALUE);
			}
		});
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			UUID id = handler.getPlayer().getUUID();
			ASKS.remove(id);
			NOT_BEFORE.remove(id);
			PART.remove(id);
			SENT.remove(id);
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			ASKS.clear();
			NOT_BEFORE.clear();
			PART.clear();
			SENT.clear();
			LENT.clear();
		});
	}

	// ---- who is who ----------------------------------------------------------------------------------------------------

	static int role(int v) {
		return v & 7;
	}

	static int side(int v) {
		return (v & SIDE_1) != 0 ? 1 : 0;
	}

	/** The host {@code player} is sworn to (a realm of its, or a vassal of one), or -1. */
	static int sworn(MinecraftServer server, Battle b, UUID player) {
		Faction f = Factions.of(server, player);
		if (f == null || f.fallen()) {
			return -1;
		}
		for (int h = 0; h < 2; h++) {
			if (sides(b.host(h)) && (in(b.host(h), f.id()) || f.overlord() >= 0 && in(b.host(h), f.overlord()))) {
				return h;
			}
		}
		return -1;
	}

	/** Whether a realm's sworn stand with {@code host} (not a rising against it, nor the dead come to its walls). */
	private static boolean sides(Host host) {
		return !host.has(FieldBattles.H_REBELS) && !host.has(FieldBattles.H_DEAD);
	}

	private static boolean in(Host host, int realm) {
		if (host.lead == realm) {
			return true;
		}
		for (FieldBattles.Band band : host.bands) {
			if (band.realm == realm) {
				return true;
			}
		}
		return false;
	}

	/** (p3) {@code player} may lead host {@code h}: a lord of its realm or the ruler of one of its realms, sworn to it. */
	static boolean mayLead(MinecraftServer server, Battle b, int h, UUID player) {
		Faction f = Factions.of(server, player);
		if (f == null || !sides(b.host(h)) || !in(b.host(h), f.id())) {
			return false;
		}
		return Crowns.rules(server, f, player) || Wars.isLord(f, player);
	}

	/** Who leads host {@code h} of {@code b} (a player), or null. */
	static @Nullable UUID leader(Battle b, int h) {
		for (Map.Entry<String, Integer> e : b.players.entrySet()) {
			if (e.getKey().length() > 8 && role(e.getValue()) == LEAD && side(e.getValue()) == h) {
				return UUID.fromString(e.getKey());
			}
		}
		return null;
	}

	/** Host {@code h}'s part {@code part}'s order now ({@link #CAPTAIN} unless a player leads it and has given one). */
	static int order(Live live, int h, int part) {
		return live.orders[h][part];
	}

	/** {@code e}'s host in {@code live}: a player who took a side, or one of their people; -1 if neither. */
	static int sideIn(Live live, UUID e) {
		Integer h = live.sides.get(e);
		if (h == null) {
			h = live.company.get(e);
		}
		return h == null ? -1 : h;
	}

	// ---- each battle -----------------------------------------------------------------------------------------------------

	/** (FieldBattles.drive) A battle in camp or in the field: its players asked, their people placed, its orders kept. */
	static void step(ServerLevel level, Battle b, @Nullable Live live, long now) {
		if (live == null) {
			return;
		}
		live.orders[0] = unpack(b.players.getOrDefault("o0", 0));
		live.orders[1] = unpack(b.players.getOrDefault("o1", 0));
		walk(level, b, live, now);
		if (now % SCAN != 3) {
			// (FieldBattles drives its battles on ticks 3 of each ten)
			return;
		}
		MinecraftServer server = level.getServer();
		NOT_BEFORE.values().removeIf(t -> t < now);
		live.sides.clear();
		for (Map.Entry<String, Integer> e : b.players.entrySet()) {
			int role = role(e.getValue());
			if (e.getKey().length() > 8 && (role == LINE || role == HORSE || role == LEAD)) {
				live.sides.put(UUID.fromString(e.getKey()), side(e.getValue()));
			}
		}
		boolean field = !live.camp && !live.done;
		Vec3 middle = Vec3.atBottomCenterOf(b.field);
		for (ServerPlayer p : level.players()) {
			if (p.isSpectator() || p.isCreative() || !p.isAlive()) {
				continue;
			}
			double fromField = horizontal(p.position(), middle);
			boolean near = fromField < ASK_RANGE + FieldBattles.HALF_GAP || horizontal(p.position(), b.camp(0)) < ASK_RANGE
				|| horizontal(p.position(), b.camp(1)) < ASK_RANGE;
			if (!near) {
				continue;
			}
			Integer side = live.sides.get(p.getUUID());
			if (side != null) {
				if (field && live.stage >= FieldBattles.VOLLEYS && live.stage < FieldBattles.AFTER && fromField < IN_FIELD) {
					// (p5) there while it was fought
					live.fought.add(p.getUUID());
				}
				if (field && !live.placed.contains(p.getUUID()) && live.front[side] != null) {
					company(level, b, live, p, side);
				}
				continue;
			}
			if (live.done || !live.camp && live.stage > FieldBattles.ADVANCE) {
				continue;
			}
			herald(level, b, live, p, now);
		}
		sync(server, b, live);
	}

	private static double horizontal(Vec3 a, Vec3 b) {
		return Math.hypot(a.x - b.x, a.z - b.z);
	}

	/** One of {@code p}'s side's (or, unsworn, the nearer side's that hasn't asked) sent to ask them, if none is on his way. */
	private static void herald(ServerLevel level, Battle b, Live live, ServerPlayer p, long now) {
		if (ASKS.containsKey(p.getUUID()) || now < NOT_BEFORE.getOrDefault(p.getUUID(), Long.MIN_VALUE)) {
			return;
		}
		int v = b.players.getOrDefault(p.getUUID().toString(), 0);
		if (role(v) != NONE) {
			return;
		}
		int sworn = sworn(level.getServer(), b, p.getUUID());
		int h;
		if (sworn >= 0) {
			h = sworn;
			if ((v & (h == 0 ? ASKED_0 : ASKED_1)) != 0) {
				return;
			}
		} else {
			boolean asked0 = (v & ASKED_0) != 0, asked1 = (v & ASKED_1) != 0;
			if (asked0 && asked1) {
				return;
			}
			h = asked0 ? 1 : asked1 ? 0 : horizontal(p.position(), b.camp(0)) <= horizontal(p.position(), b.camp(1)) ? 0 : 1;
			if (b.host(h).has(FieldBattles.H_DEAD)) {
				// ((Andy's o6) the dead send no heralds: only the living side asks)
				if ((v & (h == 0 ? ASKED_1 : ASKED_0)) != 0) {
					return;
				}
				h = 1 - h;
			}
		}
		Unit best = null;
		PathfinderMob bestMob = null;
		double bestD = HERALD_RANGE * HERALD_RANGE;
		for (Unit u : live.units) {
			if (u.host != h || u.fallen || u.leaving || u.charging || u.herald
				|| u.kind != FieldBattles.FOOT && u.kind != FieldBattles.SENTRY && u.kind != FieldBattles.RESERVE
				|| !(level.getEntity(u.id) instanceof PathfinderMob m) || Downed.isDowned(m) || Comrades.target(m) != null) {
				continue;
			}
			double d = m.distanceToSqr(p);
			if (d < bestD) {
				bestD = d;
				best = u;
				bestMob = m;
			}
		}
		if (best == null) {
			return;
		}
		best.herald = true;
		ASKS.put(p.getUUID(), new Ask(b.id, h, bestMob.getUUID(), now));
	}

	/** The heralds on their way walked over; once there (or out of time but near), they ask. */
	private static void walk(ServerLevel level, Battle b, Live live, long now) {
		for (Iterator<Map.Entry<UUID, Ask>> it = ASKS.entrySet().iterator(); it.hasNext(); ) {
			Map.Entry<UUID, Ask> e = it.next();
			Ask a = e.getValue();
			if (a.battle() != b.id) {
				continue;
			}
			ServerPlayer p = level.getServer().getPlayerList().getPlayer(e.getKey());
			Unit u = FieldBattles.unitOf(live, a.herald());
			Entity found = level.getEntity(a.herald());
			boolean late = now - a.since() > WALK_MOST;
			if (p == null || p.level() != level || u == null || u.fallen || u.leaving || !(found instanceof PathfinderMob herald) || !herald.isAlive()
				|| Downed.isDowned(herald) || late && herald.distanceTo(p) > ASK_FROM || live.done) {
				if (u != null) {
					u.herald = false;
				}
				if (late) {
					NOT_BEFORE.put(e.getKey(), now + AGAIN);
				}
				it.remove();
				continue;
			}
			if (herald.distanceTo(p) > ASK_REACH && !late) {
				// (held from his brain, so walked by his navigation)
				if (herald.getNavigation().isDone() || now % 20 == 0) {
					herald.getNavigation().moveTo(p, herald instanceof Villager ? 0.7 : 1.0);
				}
				continue;
			}
			it.remove();
			u.herald = false;
			herald.getNavigation().stop();
			ask(level, b, live, a.host(), herald, p);
		}
	}

	/** {@code herald} of host {@code h} puts it to {@code p}. */
	private static void ask(ServerLevel level, Battle b, Live live, int h, PathfinderMob herald, ServerPlayer p) {
		MinecraftServer server = level.getServer();
		herald.getLookControl().setLookAt(p, 30.0F, 30.0F);
		Faction realm = Factions.get(server, b.host(h).lead), other = Factions.get(server, b.host(1 - h).lead);
		if (realm == null || other == null) {
			return;
		}
		String key = p.getUUID().toString();
		int line = level.getRandom().nextInt(3);
		int bit = h == 0 ? ASKED_0 : ASKED_1;
		if (sworn(server, b, p.getUUID()) == h) {
			// (p1) sworn: your place
			Component words = Component.translatable("speech.jaymoskingdoms.field.herald.sworn." + line, realm.name(), other.name());
			Speech.tell(level, herald, p, words, Speech.GOLD);
			List<Menus.Choice> choices = new ArrayList<>();
			if (mayLead(server, b, h, p.getUUID())) {
				// (p3) a lord or ruler may lead it
				choices.add(Menus.Choice.of(Component.translatable("speech.jaymoskingdoms.field.answer.lead"), leader(b, h) == null, sp -> {
					take(level, b, sp, h, LEAD, 0);
					Speech.tell(level, herald, sp, Component.translatable("speech.jaymoskingdoms.field.reply.lead." + level.getRandom().nextInt(3)), Speech.GOLD);
				}));
			}
			choices.add(Menus.Choice.of(Component.translatable("speech.jaymoskingdoms.field.answer.line"), sp -> {
				take(level, b, sp, h, LINE, 0);
				Speech.tell(level, herald, sp, Component.translatable("speech.jaymoskingdoms.field.reply.line." + level.getRandom().nextInt(3)), Speech.GOLD);
			}));
			choices.add(Menus.Choice.of(Component.translatable("speech.jaymoskingdoms.field.answer.horse"), sp -> {
				take(level, b, sp, h, HORSE, 0);
				lend(level, b, sp, realm);
				Speech.tell(level, herald, sp, Component.translatable("speech.jaymoskingdoms.field.reply.horse." + level.getRandom().nextInt(3)), Speech.GOLD);
			}));
			choices.add(Menus.Choice.of(Component.translatable("speech.jaymoskingdoms.field.answer.away"), sp -> {
				b.players.put(key, OUT | (h == 1 ? SIDE_1 : 0) | bit);
				// (keeping away costs a little standing)
				Faction mine = Factions.of(server, sp.getUUID());
				Faction.Member member = mine == null ? null : mine.member(sp.getUUID());
				if (member != null) {
					KingdomEvents.standing(server, sp, mine, Math.max(0, member.standing() - KEEP_AWAY));
				}
				Speech.tell(level, herald, sp, Component.translatable("speech.jaymoskingdoms.field.reply.away." + level.getRandom().nextInt(3)), Speech.WHITE);
			}));
			b.players.put(key, b.players.getOrDefault(key, 0) | bit);
			Menus.ask(p, herald, words, choices);
			return;
		}
		// (p2) unsworn: sell your sword, turn this side down, or stay out of it
		long pay = Math.min(realm.treasury(), b.great() ? PAY * 2L : PAY);
		Component words = Component.translatable(pay > 0 ? "speech.jaymoskingdoms.field.herald.hire." + line : "speech.jaymoskingdoms.field.herald.hire_share." + line,
			realm.name(), other.name(), Money.text(realm, Money.worth(pay)));
		Speech.tell(level, herald, p, words, Speech.GOLD);
		b.players.put(key, b.players.getOrDefault(key, 0) | bit);
		Menus.ask(p, herald, words, List.of(
			Menus.Choice.of(Component.translatable("speech.jaymoskingdoms.field.answer.sell", realm.name()), sp -> {
				long paid = 0;
				Faction now = Factions.get(server, realm.id());
				if (now != null && pay > 0) {
					paid = Math.min(now.treasury(), pay);
					long owed = paid;
					Factions.update(server, realm.id(), f -> f.withTreasury(Math.max(0L, f.treasury() - owed)));
					Money.pay(sp, realm, Money.worth(paid));
				}
				take(level, b, sp, h, LINE, SOLD);
				Speech.tell(level, herald, sp, Component.translatable("speech.jaymoskingdoms.field.reply.sell." + level.getRandom().nextInt(3)), Speech.GOLD);
			}),
			Menus.Choice.of(Component.translatable("speech.jaymoskingdoms.field.answer.not_you", realm.name()), sp -> {
				// (the other side may still come and ask)
				Speech.tell(level, herald, sp, Component.translatable("speech.jaymoskingdoms.field.reply.not_you." + level.getRandom().nextInt(3)), Speech.WHITE);
			}),
			Menus.Choice.of(Component.translatable("speech.jaymoskingdoms.field.answer.out"), sp -> {
				b.players.put(key, OUT | ASKED_0 | ASKED_1);
				Speech.tell(level, herald, sp, Component.translatable("speech.jaymoskingdoms.field.reply.out." + level.getRandom().nextInt(3)), Speech.WHITE);
			})));
	}

	/** {@code p} takes {@code role} on host {@code h}'s side. */
	private static void take(ServerLevel level, Battle b, ServerPlayer p, int h, int role, int flags) {
		String key = p.getUUID().toString();
		int v = b.players.getOrDefault(key, 0) & (ASKED_0 | ASKED_1);
		b.players.put(key, v | role | flags | (h == 1 ? SIDE_1 : 0));
		Live live = FieldBattles.liveOf(b.id);
		if (live != null) {
			live.sides.put(p.getUUID(), h);
		}
		if (role == LEAD) {
			PART.put(p.getUUID(), ALL);
			p.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.field.leading").withStyle(ChatFormatting.GOLD));
			sync(level.getServer(), b, live);
		}
	}

	/** (p1) Riding with the horse and on foot: one of the realm's horses, saddled in its colours, lent for the field. */
	private static void lend(ServerLevel level, Battle b, ServerPlayer p, Faction realm) {
		if (p.isPassenger()) {
			return;
		}
		Breed breed = Climate.at(level, realm.seat()).arid() ? Breed.DESERT_HORSE : Breed.DESTRIER;
		AbstractHorse horse = Equestrian.create(level, breed, p.blockPosition(), EntitySpawnReason.MOB_SUMMONED);
		if (horse == null) {
			return;
		}
		Vec3 beside = p.position().add(Formations.facing(p.getYRot() + 90.0F).scale(1.5));
		horse.snapTo(beside.x, p.getY(), beside.z, p.getYRot(), 0.0F);
		Cavalry.dress(level.getServer(), horse, realm);
		horse.addTag(Cavalry.TAG);
		horse.addTag(Cavalry.OF + realm.id());
		horse.addTag(LENT_TAG);
		level.addFreshEntity(horse);
		LENT.put(horse.getUUID(), b.id);
	}

	/** Lent horses: once their field is over and nobody rides them, they go back (gone in a puff). */
	private static void lent(MinecraftServer server) {
		if (LENT.isEmpty() || server.getTickCount() % SCAN != 11) {
			return;
		}
		ServerLevel level = Factions.level(server);
		for (Iterator<Map.Entry<UUID, Integer>> it = LENT.entrySet().iterator(); it.hasNext(); ) {
			Map.Entry<UUID, Integer> e = it.next();
			Entity found = level.getEntity(e.getKey());
			if (found == null) {
				if (FieldBattles.liveOf(e.getValue()) == null) {
					it.remove();
				}
				continue;
			}
			Live live = FieldBattles.liveOf(e.getValue());
			if (live != null && !live.done || found.isVehicle()) {
				continue;
			}
			level.sendParticles(ParticleTypes.POOF, found.getX(), found.getY() + 1.0, found.getZ(), 10, 0.5, 0.5, 0.5, 0.02);
			found.discard();
			it.remove();
		}
	}

	/**
	 * (p4) {@code p}'s people near (who take their orders) fall in at their own place at the end of host {@code h}'s line,
	 * holding it, facing the enemy; theirs to order from then on.
	 */
	private static void company(ServerLevel level, Battle b, Live live, ServerPlayer p, int h) {
		live.placed.add(p.getUUID());
		int n = live.companies[h]++;
		double out = FieldBattles.halfWidth(live, h) + FieldBattles.BLOCK_WIDE * (0.5 + n / 2) + 2.0;
		FieldBattles.Slot slot = new FieldBattles.Slot(h, FieldBattles.FOOT, n % 2 == 0 ? out : -out, 0.0);
		Vec3 at = FieldBattles.anchor(b, live, slot);
		List<Villager> people = Formations.lineAt(level, p, at, b.facing(h));
		for (Villager v : people) {
			live.company.put(v.getUUID(), h);
		}
	}

	// ---- in the field ----------------------------------------------------------------------------------------------------

	/** (FieldBattles.look) Foes at a player who took a side, or at their people, go for them. */
	static void look(ServerLevel level, Live live, List<Unit> standing, List<Entity> bodies) {
		if (live.sides.isEmpty() && live.company.isEmpty()) {
			return;
		}
		List<LivingEntity> ours = new ArrayList<>();
		List<Integer> hosts = new ArrayList<>();
		for (Map.Entry<UUID, Integer> e : live.sides.entrySet()) {
			if (level.getEntity(e.getKey()) instanceof ServerPlayer p && p.isAlive() && !p.isSpectator()) {
				ours.add(p);
				hosts.add(e.getValue());
			}
		}
		for (Iterator<Map.Entry<UUID, Integer>> it = live.company.entrySet().iterator(); it.hasNext(); ) {
			Map.Entry<UUID, Integer> e = it.next();
			if (level.getEntity(e.getKey()) instanceof LivingEntity v && v.isAlive()) {
				if (!Downed.isDowned(v)) {
					ours.add(v);
					hosts.add(e.getValue());
				}
			} else {
				it.remove();
			}
		}
		for (int i = 0; i < standing.size(); i++) {
			Unit u = standing.get(i);
			if (!(bodies.get(i) instanceof PathfinderMob m)) {
				continue;
			}
			for (int j = 0; j < ours.size(); j++) {
				if (hosts.get(j) != u.host && ours.get(j).distanceToSqr(m) < AT_HAND * AT_HAND) {
					u.pressed = true;
					if (Comrades.target(m) == null) {
						Comrades.aim(m, ours.get(j));
					}
					break;
				}
			}
		}
	}

	/** (FieldBattles.volley) Players and their people on host {@code h}'s other side, in the field: marks for its archers too. */
	static void marks(ServerLevel level, Live live, int h, List<LivingEntity> marks) {
		Vec3 front = live.front[1 - h];
		if (front == null) {
			return;
		}
		for (Map.Entry<UUID, Integer> e : live.sides.entrySet()) {
			if (e.getValue() != h && level.getEntity(e.getKey()) instanceof ServerPlayer p && p.isAlive() && horizontal(p.position(), front) < IN_FIELD / 2) {
				marks.add(p);
			}
		}
		for (Map.Entry<UUID, Integer> e : live.company.entrySet()) {
			if (e.getValue() != h && level.getEntity(e.getKey()) instanceof LivingEntity v && v.isAlive() && horizontal(v.position(), front) < IN_FIELD / 2) {
				marks.add(v);
			}
		}
	}

	/** (FieldBattles.look) {@code u} fell: if a player who took a side struck him last, it counts for them. */
	static void credit(Live live, Unit u, @Nullable Entity e) {
		if (!(e instanceof LivingEntity body) || !(body.getLastHurtByMob() instanceof ServerPlayer p)
			|| body.tickCount - body.getLastHurtByMobTimestamp() > CREDIT_TICKS) {
			return;
		}
		Integer side = live.sides.get(p.getUUID());
		if (side == null || side == u.host) {
			return;
		}
		live.downs.merge(p.getUUID(), 1, Integer::sum);
		if (u.kind == FieldBattles.COMMANDER) {
			live.commanderBy[u.host] = p.getUUID();
		}
	}

	// ---- leading -------------------------------------------------------------------------------------------------------

	/**
	 * (FieldBattles.live) A host a player leads: its parts do as ordered. Foot hold, advance, charge (break ranks and go)
	 * or fall back; the horse charge when ordered and not before; archers and engines loose or hold (FieldBattles.volley,
	 * engineMark).
	 */
	static void apply(ServerLevel level, Battle b, Live live, long now) {
		for (int h = 0; h < 2; h++) {
			int foot = live.orders[h][FOOT];
			if (foot == CAPTAIN || live.stage < FieldBattles.VOLLEYS || live.stage >= FieldBattles.ROUT) {
				continue;
			}
			switch (foot) {
				case HOLD -> live.advancing[h] = false;
				case ADVANCE -> live.advancing[h] = true;
				case CHARGE -> {
					live.advancing[h] = true;
					live.closed[h] = true;
				}
				case FALL_BACK -> {
					live.advancing[h] = false;
					live.closed[h] = false;
					Vec3 ahead = Formations.facing(b.facing(h));
					Vec3 start = b.line(h), back = live.front[h].subtract(ahead.scale(FieldBattles.ADVANCE_STEP));
					if (back.subtract(start).dot(ahead) > -FieldBattles.HALF_GAP / 2) {
						live.front[h] = back;
					}
				}
				default -> {
				}
			}
			if ((foot == ADVANCE || foot == CHARGE) && live.stage == FieldBattles.VOLLEYS) {
				// (ordered forward before the volleys were done)
				live.stage = FieldBattles.ADVANCE;
				live.stageAt = now;
			}
		}
	}

	/** (FieldCavalry.wings) Host {@code h}'s horse: free to charge ({@code captain}: its own judgement, for the captain's). */
	static boolean horseGo(Live live, int h, boolean captain) {
		int o = live.orders[h][HORSES];
		return o == CAPTAIN ? captain : o == CHARGE || o == ADVANCE;
	}

	/** Host {@code h}'s archers (or engines) loose. */
	static boolean looses(Live live, int h, int part) {
		int o = live.orders[h][part];
		return o == CAPTAIN || o == LOOSE || o == ADVANCE;
	}

	/**
	 * (Formations.give) An order from the formation keys or screen, while {@code player} leads a host: true if it was the
	 * host's (the shape key picks the next part; go-there advances, or looses for bows and engines; charge, hold, break
	 * ranks to fall back; the auto toggle gives the part back to the captain). Their company's part: false, theirs as ever.
	 */
	public static boolean formationOrder(ServerPlayer player, int kind) {
		Battle b = leading(player);
		if (b == null) {
			return false;
		}
		int part = PART.getOrDefault(player.getUUID(), ALL);
		if (kind == Formations.CYCLE) {
			part = part == ALL ? FOOT : part == COMPANY ? ALL : part + 1;
			PART.put(player.getUUID(), part);
			player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.field.part", Component.translatable("gui.jaymoskingdoms.field.part." + part))
				.withStyle(ChatFormatting.GOLD));
			return true;
		}
		if (part == COMPANY) {
			return false;
		}
		int order = switch (kind) {
			case Formations.CHARGE -> CHARGE;
			case Formations.BREAK -> FALL_BACK;
			case Formations.SET_ON -> LOOSE;
			case Formations.PLACE, Formations.POINT, Formations.FOLLOW, Formations.WEDGE -> ADVANCE;
			case Formations.AUTO_TOGGLE -> CAPTAIN;
			default -> HOLD;
		};
		order(player, part, order, false);
		return true;
	}

	/** The battle {@code player} leads a host in, or null. */
	static @Nullable Battle leading(ServerPlayer player) {
		String key = player.getUUID().toString();
		for (Battle b : FieldBattles.battles(player.level().getServer())) {
			Integer v = b.players.get(key);
			if (v != null && role(v) == LEAD && b.phase == FieldBattles.FIGHT && b.winner < 0) {
				return b;
			}
		}
		return null;
	}

	/** {@code player}, leading, gives part {@code part} (or all) {@code order}. */
	private static void order(ServerPlayer player, int part, int order, boolean fromScreen) {
		if (part < ALL || part >= PARTS || order < CAPTAIN || order >= ORDERS) {
			return;
		}
		Battle b = leading(player);
		if (b == null) {
			return;
		}
		int h = side(b.players.get(player.getUUID().toString()));
		int[] orders = unpack(b.players.getOrDefault("o" + h, 0));
		for (int p = 0; p < PARTS; p++) {
			if (part == ALL || p == part) {
				orders[p] = fit(p, order);
			}
		}
		b.players.put("o" + h, pack(orders));
		Live live = FieldBattles.liveOf(b.id);
		if (live != null) {
			live.orders[h] = orders;
			if (part == ALL || part == HORSES) {
				if (order == FALL_BACK || order == HOLD) {
					// (the horse called back: they re-form on the wings)
					for (Unit u : live.units) {
						if (u.host == h && u.kind == FieldBattles.RIDER && !u.fallen && !u.leaving) {
							u.charging = false;
							u.ride = FieldCavalry.FORM;
						}
					}
				} else if (order == CHARGE || order == ADVANCE) {
					live.nextCharge[h] = Math.min(live.nextCharge[h], live.now);
				}
			}
			// its horn: the order heard down the line
			FieldBattles.horn(player.level(), live.front[h], order == CHARGE ? 0.6F : order == FALL_BACK ? 1.4F : 1.0F);
		}
		Component what = Component.translatable("gui.jaymoskingdoms.field.order." + order);
		player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.field.ordered", Component.translatable("gui.jaymoskingdoms.field.part." + part), what)
			.withStyle(ChatFormatting.GOLD));
		sync(player.level().getServer(), b, live);
	}

	/** What {@code order} means for part {@code p} (bows and engines advance by loosing; the foot and horse loose by advancing). */
	private static int fit(int p, int order) {
		if (order == CAPTAIN) {
			return CAPTAIN;
		}
		return switch (p) {
			case FOOT -> order == LOOSE ? ADVANCE : order;
			case HORSES -> order == LOOSE ? CHARGE : order;
			case ENGINES -> order == ADVANCE || order == CHARGE ? LOOSE : order;
			default -> order;
		};
	}

	static int[] unpack(int packed) {
		int[] orders = new int[PARTS];
		for (int p = 0; p < PARTS; p++) {
			orders[p] = ((packed >> (p * 3)) & 7) - 1;
		}
		return orders;
	}

	static int pack(int[] orders) {
		int packed = 0;
		for (int p = 0; p < PARTS; p++) {
			packed |= (orders[p] + 1) << (p * 3);
		}
		return packed;
	}

	/** Each leading player told their host's orders; those who no longer lead, that they don't. */
	private static void sync(MinecraftServer server, Battle b, @Nullable Live live) {
		Set<UUID> leaders = new HashSet<>();
		for (int h = 0; h < 2; h++) {
			UUID id = leader(b, h);
			if (id == null) {
				continue;
			}
			ServerPlayer p = server.getPlayerList().getPlayer(id);
			int state = b.phase == FieldBattles.FIGHT && b.winner < 0 && live != null && !live.done ? b.players.getOrDefault("o" + h, 0) : -1;
			if (p != null) {
				send(p, state);
				if (state >= 0) {
					leaders.add(id);
				}
			}
		}
		for (UUID id : List.copyOf(SENT.keySet())) {
			if (!leaders.contains(id) && b.players.containsKey(id.toString())) {
				ServerPlayer p = server.getPlayerList().getPlayer(id);
				if (p != null) {
					send(p, -1);
				}
				SENT.remove(id);
			}
		}
	}

	private static void send(ServerPlayer p, int state) {
		Integer was = SENT.get(p.getUUID());
		if (was != null && was == state || !ServerPlayNetworking.canSend(p, Leading.TYPE)) {
			return;
		}
		SENT.put(p.getUUID(), state);
		ServerPlayNetworking.send(p, new Leading(state));
	}

	/** (FieldBattles.end, decide) The battle's over: its leaders told they lead no longer. */
	static void over(MinecraftServer server, Battle b) {
		for (String key : b.players.keySet()) {
			if (key.length() <= 8) {
				continue;
			}
			UUID id = UUID.fromString(key);
			ASKS.remove(id);
			PART.remove(id);
			ServerPlayer p = server.getPlayerList().getPlayer(id);
			if (p != null && SENT.containsKey(id)) {
				send(p, -1);
			}
			SENT.remove(id);
		}
	}

	// ---- rewards -------------------------------------------------------------------------------------------------------

	/**
	 * (p5) The field won by host {@code winner}: each player who fought on its side there gets standing with it (a
	 * sellsword, reputation), a share of the spoils from the loser's chest, a step up the ranks if they fought well, and the
	 * one who did most the enemy's banner.
	 */
	static @Nullable String reward(ServerLevel level, Battle b, int winner, @Nullable Live live) {
		if (live == null || live.fought.isEmpty()) {
			return null;
		}
		MinecraftServer server = level.getServer();
		List<ServerPlayer> won = new ArrayList<>();
		for (Map.Entry<String, Integer> e : b.players.entrySet()) {
			int role = role(e.getValue());
			if (e.getKey().length() <= 8 || side(e.getValue()) != winner || role != LINE && role != HORSE && role != LEAD) {
				continue;
			}
			UUID id = UUID.fromString(e.getKey());
			ServerPlayer p = server.getPlayerList().getPlayer(id);
			if (p != null && live.fought.contains(id)) {
				won.add(p);
			}
		}
		if (won.isEmpty()) {
			return null;
		}
		Faction side = Factions.get(server, b.host(winner).lead), loser = Factions.get(server, b.host(1 - winner).lead);
		if (b.host(1 - winner).has(FieldBattles.H_DEAD) || b.kind() == FieldBattles.K_REBELLION) {
			// ((the dead have no chest nor banner; nor do risers, nor the realm itself against its own))
			loser = null;
		}
		long spoils = 0;
		if (loser != null) {
			spoils = Math.min((long)(loser.treasury() * SPOILS_PART), b.great() ? SPOILS_MOST * 2 : SPOILS_MOST);
			long taken = spoils;
			Factions.update(server, loser.id(), f -> f.withTreasury(Math.max(0L, f.treasury() - taken)));
		}
		long each = spoils / won.size();
		ServerPlayer best = null;
		int bestDowns = 0;
		UUID commanderBy = live.commanderBy[1 - winner];
		for (ServerPlayer p : won) {
			int downs = live.downs.getOrDefault(p.getUUID(), 0);
			boolean well = downs >= FOUGHT_WELL || p.getUUID().equals(commanderBy);
			int v = b.players.get(p.getUUID().toString());
			Faction mine = Factions.of(server, p.getUUID());
			Faction.Member member = mine == null || sworn(server, b, p.getUUID()) != winner ? null : mine.member(p.getUUID());
			Component step = Component.empty();
			if (member != null) {
				// standing with the side they served; a step up the ranks for one who fought well
				int to = member.standing() + WIN_STANDING + (role(v) == LEAD ? LEAD_STANDING : 0);
				Rank now = Rank.forStanding(member.standing());
				if (well && now.ordinal() + 1 < Rank.values().length) {
					to = Math.max(to, Rank.values()[now.ordinal() + 1].standing);
				}
				KingdomEvents.standing(server, p, mine, to);
			} else if (side != null) {
				// (a sellsword has no rank in it to step up: a better name with it instead)
				Reputation.change(p, side, WIN_REPUTATION + (well ? WELL_REPUTATION : 0));
			}
			if (each > 0) {
				Money.pay(p, side, Money.worth(each));
			}
			p.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.field.reward", side == null ? Component.empty() : Component.literal(side.name()),
				side == null ? Component.literal(Long.toString(each)) : Money.text(side, Money.worth(each))).withStyle(ChatFormatting.GOLD));
			level.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 0.8F, 1.0F);
			int score = downs + (p.getUUID().equals(commanderBy) ? 100 : 0);
			if (score > bestDowns) {
				bestDowns = score;
				best = p;
			}
		}
		if (best != null && loser != null) {
			// the enemy's banner, taken: a trophy for the one who did most
			ItemStack banner = Outfits.banner(level, loser);
			banner.set(DataComponents.CUSTOM_NAME, Component.translatable("item.jaymoskingdoms.field_banner", loser.name()).withStyle(ChatFormatting.GOLD));
			Quests.give(best, banner);
		}
		// (Andy's a2: the one the bards sing of)
		return best == null ? null : CharacterNames.nameOf(best).getString();
	}
}

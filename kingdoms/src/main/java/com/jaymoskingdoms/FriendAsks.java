package com.jaymoskingdoms;

import com.jaymoskingdoms.Likes.Group;
import com.jaymoskingdoms.Likes.Profile;
import com.jaymoskingdoms.Likes.Thing;
import com.mojang.serialization.Codec;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * A friend's asks (Andy's pick A12, after Fable II's relationship quests). At each quarter of MCA's hearts
 * ({@link #GATES}: 25, 50 and 75 of the 100 a marriage takes) someone's fondness stops climbing until you do the thing
 * they'll ask of you, and the ask comes to you as a hail within a day ({@link Menus#ask}; Andy: the talk box never pops
 * up by itself). What they ask: a gift of a kind they love ({@code BRING}, {@link Likes}), to be shown an expression of a
 * kind they like ({@code SHOW}, {@link Crowd}), to say hello to a neighbour of theirs ({@code MEET}), or a walk hand in
 * hand ({@code WALK}, {@link HandInHand}). Done, the gate opens, and they're two hearts fonder. Your own family never
 * asks.
 */
public final class FriendAsks {
	/** The hearts at which an ask stands in the way (MCA's hearts: a marriage takes 100). */
	static final int[] GATES = {25, 50, 75};
	/** Hearts for an ask done. */
	static final int THANKS_HEARTS = 2;
	/** The ask comes this long after the gate, at the earliest and at the latest (ticks: within a day). */
	static final int HAIL_SOONEST = 20 * 60, HAIL_SPREAD = 20 * 60 * 15;
	/** "Not now" puts it off this long (ticks). */
	static final int PUT_OFF = 20 * 60 * 5;
	/** How near (blocks) they must be to hail you; how far a neighbour they'd have you meet may live. */
	static final double HAIL_RANGE = 12.0, NEIGHBOUR_RANGE = 48.0;
	/** How far (blocks) a walk hand in hand takes. */
	static final double WALK_BLOCKS = 40.0;
	static final int LINES = 3;

	/** What can be asked. */
	enum Kind {
		BRING, SHOW, MEET, WALK;

		String key() {
			return this.name().toLowerCase(java.util.Locale.ROOT);
		}
	}

	/** On a player: each person's id → the gates done with them (bit i: {@link #GATES}[i]). Saved, kept through death. */
	static final AttachmentType<Map<String, Integer>> CLEARED = AttachmentRegistry.create(JaymosKingdoms.id("friend_asks"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Codec.INT)).copyOnDeath());
	static final int KEPT = 600;

	/** An ask waiting: at which gate, what, and how far along. */
	private static final class Ask {
		final UUID player;
		final UUID who;
		final int gate;
		final Kind kind;
		final @Nullable Thing want;
		final @Nullable UUID neighbour;
		final Component neighbourName;
		long hailAt;
		boolean asked;
		double walked;

		Ask(UUID player, UUID who, int gate, Kind kind, @Nullable Thing want, @Nullable UUID neighbour, Component neighbourName, long hailAt) {
			this.player = player;
			this.who = who;
			this.gate = gate;
			this.kind = kind;
			this.want = want;
			this.neighbour = neighbour;
			this.neighbourName = neighbourName;
			this.hailAt = hailAt;
		}
	}

	/** "player|person" → their ask. Not kept: one lost to a restart is made again the next time the gate holds them. */
	private static final Map<String, Ask> ASKS = new HashMap<>();

	private FriendAsks() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(FriendAsks::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> ASKS.clear());
	}

	private static String key(UUID player, UUID who) {
		return player + "|" + who;
	}

	private static int cleared(ServerPlayer player, LivingEntity who) {
		Map<String, Integer> m = player.getAttached(CLEARED);
		Integer bits = m == null ? null : m.get(who.getUUID().toString());
		return bits == null ? 0 : bits;
	}

	private static void clear(ServerPlayer player, LivingEntity who, int gateIndex) {
		Map<String, Integer> m = new HashMap<>(player.getAttachedOrElse(CLEARED, Map.of()));
		String id = who.getUUID().toString();
		if (m.size() >= KEPT && !m.containsKey(id)) {
			m.remove(m.keySet().iterator().next());
		}
		m.put(id, m.getOrDefault(id, 0) | 1 << gateIndex);
		player.setAttached(CLEARED, m);
	}

	/**
	 * (At the head of MCA's {@code Memories.modHearts}, {@code McaWarmthMixin}) {@code by} hearts are about to be added to
	 * {@code current} for {@code who} with {@code playerId}: held at a gate not yet done (and its ask made), or let through.
	 * Only a rise is ever held; family never are.
	 */
	public static int gate(@Nullable Mob who, UUID playerId, int current, int by) {
		if (by <= 0 || !(who instanceof Villager v) || !(v.level() instanceof ServerLevel level)) {
			return by;
		}
		ServerPlayer player = level.getServer().getPlayerList().getPlayer(playerId);
		if (player == null || McaCompat.family(v, player)) {
			return by;
		}
		int done = cleared(player, v);
		for (int i = 0; i < GATES.length; i++) {
			int g = GATES[i];
			if ((done & 1 << i) != 0 || current > g) {
				// (done, or well past it from before there were asks)
				continue;
			}
			if (current + by <= g && current < g) {
				return by;
			}
			// up to the gate, and no further till the ask is done
			make(level, player, v, i);
			return g - current;
		}
		return by;
	}

	/** The ask at gate {@code gateIndex}, if there isn't one waiting already. */
	private static void make(ServerLevel level, ServerPlayer player, Villager v, int gateIndex) {
		String key = key(player.getUUID(), v.getUUID());
		if (ASKS.containsKey(key)) {
			return;
		}
		RandomSource random = level.getRandom();
		Profile p = Likes.of(v);
		Thing liked = p == null ? null : p.like0().group == Group.EXPRESSION ? p.like0() : p.like1().group == Group.EXPRESSION ? p.like1() : null;
		Mob neighbour = neighbour(level, player, v);
		// what each gate leans toward: a show or a hello, then a gift or a hello, then a gift or a walk
		Kind kind = switch (gateIndex) {
			case 0 -> liked != null && (neighbour == null || random.nextBoolean()) ? Kind.SHOW : neighbour != null ? Kind.MEET : Kind.BRING;
			case 1 -> neighbour != null && random.nextInt(3) == 0 ? Kind.MEET : Kind.BRING;
			default -> random.nextBoolean() ? Kind.WALK : Kind.BRING;
		};
		Thing want = kind == Kind.SHOW ? liked : kind == Kind.BRING && p != null ? random.nextBoolean() ? p.gift0() : p.gift1() : null;
		if (kind == Kind.BRING && want == null) {
			kind = Kind.WALK;
		}
		ASKS.put(key, new Ask(player.getUUID(), v.getUUID(), gateIndex, kind, want, kind == Kind.MEET ? neighbour.getUUID() : null,
			kind == Kind.MEET ? neighbour.getName() : Component.empty(), level.getGameTime() + HAIL_SOONEST + random.nextInt(HAIL_SPREAD)));
	}

	/** A grown neighbour of {@code v}'s (the same realm, or none) whom {@code player} hasn't met, or anyone near if they know them all. */
	private static @Nullable Mob neighbour(ServerLevel level, ServerPlayer player, Villager v) {
		Faction here = Theft.lawAt(level, v.blockPosition());
		Mob known = null;
		for (Villager other : level.getEntitiesOfClass(Villager.class, v.getBoundingBox().inflate(NEIGHBOUR_RANGE),
			o -> o != v && o.isAlive() && !o.isBaby() && McaCompat.isMca(o))) {
			if (here != null && Theft.lawAt(level, other.blockPosition()) != here) {
				continue;
			}
			if (!Introductions.knows(player, other)) {
				return other;
			}
			known = known == null ? other : known;
		}
		return known;
	}

	// ---- what gets it done -------------------------------------------------------------------------------------------------

	/** (From {@link Likes#gifted}) {@code player} gave {@code who} {@code stack}. */
	static void gave(Villager who, ServerPlayer player, ItemStack stack) {
		Ask a = ASKS.get(key(player.getUUID(), who.getUUID()));
		if (a != null && a.kind == Kind.BRING && a.want != null && Likes.gift(stack) == a.want) {
			done(player.level(), player, who, a);
		}
	}

	/** (From {@link Crowd#expressed}) {@code player} showed {@code crowd} an expression of {@code kind}, and it didn't go wrong. */
	static void showed(ServerPlayer player, Thing kind, List<Mob> crowd) {
		for (Mob m : crowd) {
			Ask a = ASKS.get(key(player.getUUID(), m.getUUID()));
			if (a != null && a.kind == Kind.SHOW && a.want == kind && m instanceof Villager v) {
				done(player.level(), player, v, a);
			}
		}
	}

	/** (From {@link Hails}' greeting) {@code player} said hello to {@code mob}: a neighbour someone wanted them to meet? */
	static void greeted(ServerPlayer player, Mob mob) {
		for (Ask a : List.copyOf(ASKS.values())) {
			if (a.kind == Kind.MEET && mob.getUUID().equals(a.neighbour) && a.player.equals(player.getUUID())
				&& player.level().getEntity(a.who) instanceof Villager v) {
				done(player.level(), player, v, a);
			}
		}
	}

	/** (From {@link HandInHand}) {@code player} walked {@code blocks} hand in hand with {@code v}. */
	static void walked(Villager v, ServerPlayer player, double blocks) {
		Ask a = ASKS.get(key(player.getUUID(), v.getUUID()));
		if (a != null && a.kind == Kind.WALK) {
			a.walked += blocks;
			if (a.walked >= WALK_BLOCKS) {
				done(player.level(), player, v, a);
			}
		}
	}

	private static void done(ServerLevel level, ServerPlayer player, Villager v, Ask a) {
		ASKS.remove(key(player.getUUID(), v.getUUID()));
		clear(player, v, a.gate);
		McaCompat.hearts(v, player, THANKS_HEARTS);
		if (Recollections.rememberer(v)) {
			Recollections.remember(v, player, Recollections.Kind.KIND, Component.empty());
		}
		level.playSound(null, v.getX(), v.getY(), v.getZ(), SoundEvents.EXPERIENCE_ORB_PICKUP, SoundSource.NEUTRAL, 0.5F, 1.2F);
		if (v.distanceTo(player) <= 32.0F) {
			Speech.sayTo(level, v, player, Component.translatable("friendasks.jaymoskingdoms.thanks." + a.kind.key() + "." + level.getRandom().nextInt(LINES)), Speech.WHITE);
		}
	}

	// ---- the hail ----------------------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		if (ASKS.isEmpty() || server.overworld().getGameTime() % 20L != 0L) {
			return;
		}
		for (Iterator<Ask> it = ASKS.values().iterator(); it.hasNext();) {
			Ask a = it.next();
			ServerPlayer player = server.getPlayerList().getPlayer(a.player);
			if (player == null || a.asked) {
				continue;
			}
			ServerLevel level = player.level();
			if (level.getGameTime() < a.hailAt || !(level.getEntity(a.who) instanceof Villager v)) {
				continue;
			}
			if (!v.isAlive()) {
				it.remove();
				continue;
			}
			if (v.distanceTo(player) > HAIL_RANGE || !v.hasLineOfSight(player) || v.isSleeping() || Downed.isDowned(v) || TalkBusy.occupied(v)
				|| Crowd.fighting(player) || Conversations.talking(player, v) || Hails.foe(v, player)) {
				continue;
			}
			a.asked = true;
			v.getLookControl().setLookAt(player);
			Component words = Component.translatable("friendasks.jaymoskingdoms.ask." + a.kind.key() + "." + level.getRandom().nextInt(LINES), what(a));
			Menus.ask(player, v, words, List.of(
				Menus.Choice.of(Component.translatable("friendasks.jaymoskingdoms.yes"),
					p -> Speech.sayTo(p.level(), v, p, Component.translatable("friendasks.jaymoskingdoms.glad." + p.level().getRandom().nextInt(LINES)), Speech.WHITE)),
				Menus.Choice.of(Component.translatable("friendasks.jaymoskingdoms.later"), p -> {
					// put off: they'll ask again another time
					a.asked = false;
					a.hailAt = p.level().getGameTime() + PUT_OFF;
				})));
		}
	}

	/** What the ask is about, for its words: the kind of gift or expression, the neighbour, or the walk. */
	private static Component what(Ask a) {
		return switch (a.kind) {
			case BRING, SHOW -> Component.translatable("likes.jaymoskingdoms.thing." + (a.want == null ? "food" : a.want.key()));
			case MEET -> a.neighbourName;
			case WALK -> Component.literal(Integer.toString((int)WALK_BLOCKS));
		};
	}
}

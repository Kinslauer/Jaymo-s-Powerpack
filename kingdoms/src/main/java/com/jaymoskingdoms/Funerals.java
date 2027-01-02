package com.jaymoskingdoms;

import com.jaymoskingdoms.PeopleLedger.Person;
import com.jaymoskingdoms.fight.combat.BladeClash;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.behavior.BehaviorUtils;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Burials for the people you've dealt with (Andy's "Foes for every NPC" picks c1 to c4, after enRAGE's funerals and
 * Perpetuity's wakes: the ideas, our own code and words).
 * <ul>
 * <li><b>Who</b> (c1): anyone in the {@link PeopleLedger} who dies with family left, or one of a camp's side with their
 * own about them. One to three days after, in the morning, those who mourn them gather at their grave (the mound the town
 * dug them, {@link Graves}; failing that the newest grave near the seat, or the seat's own ground for a camp).</li>
 * <li><b>What you can do</b> (c2): stand by within {@link #BY} blocks for {@link #RESPECT_TICKS} with no weapon in hand to
 * pay your respects (every mourner who sees it thinks better of you), watch from further off, or strike one of them, which
 * every mourner holds against you. They remember which.</li>
 * <li><b>How you hear</b> (c3): the town's crier cries the day and it's on the boards ({@link Post#news}); one of the
 * family tells you when and where if you ask ({@link Hails.Act#ASK_BURIAL}); or you come across it.</li>
 * <li><b>After</b> (c4): a mourner who knows you killed them leaves the grave with more against you, and may come for you
 * ({@link Foes}).</li>
 * </ul>
 * Nothing happens at the grave unless a player is within {@link #SEEN} blocks of it on the day; unseen, it's held all the
 * same and only what the family holds against the killer changes. Looked at every {@link #EVERY} ticks.
 */
public final class Funerals {
	// ---- tuning ----
	static final int EVERY = 40;
	/** A burial is this many days after the death at the soonest, and up to this many more. */
	static final int SOONEST = 1, SPREAD = 3;
	/** The hours it's held (ticks of the day), and how long it lasts once the first mourner is there (ticks). */
	static final long FROM = 2000L, TO = 9000L;
	static final int LASTS = 20 * 100;
	/** A player this near on the day and it's held where they can see; mourners come from this far. */
	static final double SEEN = 64.0, CALL = 48.0;
	/** Standing by: within this far, this long, no weapon in hand. Watching: within this far, with the grave in sight. */
	static final double BY = 8.0, WATCH = 32.0;
	static final int RESPECT_TICKS = 20 * 20;
	/** The most who gather. */
	static final int MOST = 8;
	/** How long a kept burial waits for its day before it's dropped (days). */
	static final int KEPT = 6;
	static final int LINES = 3;
	/** What burying the one you killed adds to a mourner's grudge (c4; {@link Foes#WEIGH} has no entry for it: it's added here). */
	static final int BURIED_WEIGHT = 4;
	static final String BURIED = "buried";

	/** One burial to come: who, of what side, where they fell, the day, who killed them (a player's life, if a player did), who mourns. */
	record Burial(UUID dead, String name, String side, BlockPos at, String dim, long day, @Nullable UUID life, @Nullable UUID killer,
		List<UUID> mourners) {
		CompoundTag toNbt() {
			CompoundTag t = new CompoundTag();
			t.putString("dead", dead.toString());
			t.putString("name", name);
			t.putString("side", side);
			t.putLong("at", at.asLong());
			t.putString("dim", dim);
			t.putLong("day", day);
			if (life != null && killer != null) {
				t.putString("life", life.toString());
				t.putString("killer", killer.toString());
			}
			ListTag m = new ListTag();
			mourners.forEach(id -> m.add(StringTag.valueOf(id.toString())));
			t.put("mourners", m);
			return t;
		}

		static @Nullable Burial fromNbt(CompoundTag t) {
			try {
				List<UUID> mourners = new ArrayList<>();
				ListTag m = t.getListOrEmpty("mourners");
				for (int i = 0; i < m.size(); i++) {
					mourners.add(UUID.fromString(m.getStringOr(i, "")));
				}
				String life = t.getStringOr("life", ""), killer = t.getStringOr("killer", "");
				return new Burial(UUID.fromString(t.getStringOr("dead", "")), t.getStringOr("name", ""), t.getStringOr("side", ""),
					BlockPos.of(t.getLongOr("at", 0L)), t.getStringOr("dim", "minecraft:overworld"), t.getLongOr("day", 0L),
					life.isEmpty() ? null : UUID.fromString(life), killer.isEmpty() ? null : UUID.fromString(killer), List.copyOf(mourners));
			} catch (IllegalArgumentException bad) {
				return null;
			}
		}
	}

	/** A burial being held where a player can see it. */
	private static final class Held {
		final Burial burial;
		BlockPos grave;
		long until = -1L;
		final Set<UUID> there = new HashSet<>();
		final Map<UUID, Integer> stood = new HashMap<>(), watched = new HashMap<>();
		final Set<UUID> paid = new HashSet<>();
		boolean struck;
		long nextLine;

		Held(Burial burial, BlockPos grave) {
			this.burial = burial;
			this.grave = grave;
		}
	}

	private static final Map<UUID, Held> HELD = new HashMap<>();

	private Funerals() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(Funerals::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> HELD.clear());
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (entity.level() instanceof ServerLevel level && Recollections.rememberer(entity) && !Assassins.is(entity)) {
				died(level, entity, source.getEntity());
			}
		});
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, base, taken, blocked) -> {
			if (HELD.isEmpty() || !(source.getEntity() instanceof ServerPlayer player) || !(entity.level() instanceof ServerLevel level)) {
				return;
			}
			for (Held h : HELD.values()) {
				if (h.there.contains(entity.getUUID()) && !h.struck) {
					// (c2: it's attacked, and every mourner holds it against them)
					h.struck = true;
					for (UUID id : h.there) {
						if (level.getEntity(id) instanceof LivingEntity m && m.isAlive()) {
							Foes.wronged(m, player, Foes.DEFILED);
						}
					}
				}
			}
		});
	}

	/** {@code dead} has died: if they're in the ledger and leave family (or a camp of their own), a burial is set (c1). */
	private static void died(ServerLevel level, LivingEntity dead, @Nullable Entity by) {
		MinecraftServer server = level.getServer();
		PeopleLedger ledger = PeopleLedger.get(server);
		Person p = ledger.person(dead.getUUID());
		if (p == null) {
			return;
		}
		List<UUID> mourners = new ArrayList<>();
		for (String[] kin : McaCompat.family(dead)) {
			try {
				mourners.add(UUID.fromString(kin[0]));
			} catch (IllegalArgumentException bad) {
				// (not an id)
			}
		}
		if (dead instanceof Villager gone) {
			// (and the friends they had among the neighbours)
			for (Villager v : level.getEntitiesOfClass(Villager.class, dead.getBoundingBox().inflate(CALL), v -> v.isAlive() && v != dead && !v.isBaby())) {
				if (mourners.size() < MOST * 2 && !mourners.contains(v.getUUID()) && Neighbours.regard(v, gone) >= Foes.FRIEND_REGARD) {
					mourners.add(v.getUUID());
				}
			}
		}
		boolean camp = !p.side().isEmpty() && !p.side().startsWith("f:");
		if (mourners.isEmpty() && !camp) {
			return;
		}
		long day = Deeds.today(server) + SOONEST + level.getRandom().nextInt(SPREAD);
		ServerPlayer killer = by instanceof ServerPlayer sp ? sp : by instanceof net.minecraft.world.entity.OwnableEntity own && own.getOwner() instanceof ServerPlayer sp ? sp : null;
		UUID life = killer == null ? null : Recollections.key(killer, dead);
		ledger.burials().add(new Burial(dead.getUUID(), p.name(), p.side(), dead.blockPosition(), level.dimension().identifier().toString(), day, life,
			killer == null ? null : killer.getUUID(), List.copyOf(mourners)));
		ledger.setDirty();
		// (c3: the crier has it, and the boards)
		Faction f = Factions.at(server, level, dead.blockPosition());
		Component name = Component.literal(p.name());
		long inDays = day - Deeds.today(server);
		if (f != null && !camp) {
			TownCrier.town(level, f, "burial", name, Component.literal(Long.toString(inDays)));
			Post.news(server, Component.translatable("news.jaymoskingdoms.burial", name, f.name(), inDays));
		}
	}

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % EVERY != 0) {
			return;
		}
		PeopleLedger ledger = PeopleLedger.get(server);
		List<Burial> burials = ledger.burials();
		if (burials.isEmpty() && HELD.isEmpty()) {
			return;
		}
		long today = Deeds.today(server);
		long hour = Math.floorMod(server.overworld().getOverworldClockTime(), 24000L);
		for (Iterator<Burial> it = burials.iterator(); it.hasNext();) {
			Burial b = it.next();
			if (b.day() > today) {
				continue;
			}
			if (today - b.day() > KEPT) {
				it.remove();
				ledger.setDirty();
				continue;
			}
			if (HELD.containsKey(b.dead())) {
				continue;
			}
			if (b.day() == today && hour < FROM) {
				continue;
			}
			ServerLevel level = level(server, b.dim());
			ServerPlayer near = level == null ? null : (ServerPlayer)level.getNearestPlayer(b.at().getX(), b.at().getY(), b.at().getZ(), SEEN, false);
			if (near != null && b.day() == today && hour < TO) {
				HELD.put(b.dead(), new Held(b, ground(level, b)));
				it.remove();
				ledger.setDirty();
			} else if (b.day() < today || hour >= TO) {
				// (held unseen)
				it.remove();
				ledger.setDirty();
				after(server, ledger, b, null);
			}
		}
		long now = server.overworld().getGameTime();
		for (Iterator<Held> it = HELD.values().iterator(); it.hasNext();) {
			Held h = it.next();
			ServerLevel level = level(server, h.burial.dim());
			if (level == null || hold(level, ledger, h, now)) {
				it.remove();
			}
		}
	}

	private static @Nullable ServerLevel level(MinecraftServer server, String dim) {
		net.minecraft.resources.Identifier id = net.minecraft.resources.Identifier.tryParse(dim);
		return id == null ? server.overworld() : server.getLevel(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.DIMENSION, id));
	}

	/** Where {@code b} is held: their own mound if the town dug one, else the newest grave by the seat, else where they fell. */
	private static BlockPos ground(ServerLevel level, Burial b) {
		BlockPos own = Graves.graveOf(level, b.dead(), Vec3.atCenterOf(b.at()), CALL);
		if (own != null) {
			return own;
		}
		Faction f = Factions.at(level.getServer(), level, b.at());
		if (f != null && f.seat() != null) {
			List<BlockPos> near = Graves.fresh(level, Vec3.atCenterOf(f.seat()), CALL, 0L);
			if (!near.isEmpty()) {
				return near.getFirst();
			}
		}
		return b.at();
	}

	/** Whether {@code mob} mourns {@code b}: family, a friend among the neighbours, or one of the same camp. */
	private static boolean mourns(ServerLevel level, Burial b, Mob mob) {
		if (Downed.isDowned(mob) || mob.isSleeping()) {
			return false;
		}
		if (b.mourners().contains(mob.getUUID())) {
			return true;
		}
		if (!b.side().isEmpty() && !b.side().startsWith("f:")) {
			return b.side().equals(Rivals.of(mob));
		}
		return false;
	}

	/** One step of a burial in sight; true when it's over. */
	private static boolean hold(ServerLevel level, PeopleLedger ledger, Held h, long now) {
		Burial b = h.burial;
		Vec3 grave = Vec3.atCenterOf(h.grave);
		List<Mob> mourners = new ArrayList<>();
		for (Mob m : level.getEntitiesOfClass(Mob.class, new net.minecraft.world.phys.AABB(h.grave).inflate(CALL), m -> m.isAlive() && Recollections.rememberer(m))) {
			if (mourners.size() < MOST && mourns(level, b, m)) {
				mourners.add(m);
			}
		}
		if (mourners.isEmpty()) {
			// (nobody of theirs is about: nothing to see)
			after(level.getServer(), ledger, b, h);
			return true;
		}
		boolean any = false;
		for (Mob m : mourners) {
			if (m.distanceToSqr(grave) > 9.0) {
				if (m instanceof Villager v) {
					BehaviorUtils.setWalkAndLookTargetMemories(v, h.grave, 0.5F, 2);
				} else {
					m.getNavigation().moveTo(grave.x, grave.y, grave.z, 0.8);
				}
			} else {
				any = true;
				h.there.add(m.getUUID());
				m.getNavigation().stop();
				m.getLookControl().setLookAt(grave.x, grave.y, grave.z);
			}
		}
		if (h.until < 0L) {
			if (any) {
				h.until = now + LASTS;
			} else if (Math.floorMod(level.getOverworldClockTime(), 24000L) >= TO + 2000L) {
				after(level.getServer(), ledger, b, h);
				return true;
			}
			return false;
		}
		if (now >= h.nextLine && !h.there.isEmpty()) {
			h.nextLine = now + 20L * 12;
			Mob speaker = mourners.get(level.getRandom().nextInt(mourners.size()));
			if (h.there.contains(speaker.getUUID())) {
				Speech.say(level, speaker, Component.translatable("funeral.jaymoskingdoms.grief." + level.getRandom().nextInt(LINES), Component.literal(b.name())),
					Speech.WHITE, 12.0);
			}
		}
		// (c2: who stands by, who watches)
		for (ServerPlayer player : level.getPlayers(p -> p.isAlive() && !p.isSpectator() && p.distanceToSqr(grave) <= WATCH * WATCH)) {
			UUID id = player.getUUID();
			if (h.paid.contains(id) || h.struck) {
				continue;
			}
			boolean by = player.distanceToSqr(grave) <= BY * BY && !BladeClash.armed(player) && !player.isSprinting();
			if (by) {
				int stood = h.stood.merge(id, EVERY, Integer::sum);
				if (stood >= RESPECT_TICKS) {
					h.paid.add(id);
					respects(level, player, h, mourners);
				}
			} else {
				h.watched.merge(id, EVERY, Integer::sum);
			}
		}
		if (now < h.until && !h.struck) {
			return false;
		}
		// (it's over: those who only watched are remembered for that)
		for (Map.Entry<UUID, Integer> w : h.watched.entrySet()) {
			ServerPlayer player = level.getServer().getPlayerList().getPlayer(w.getKey());
			if (player == null || h.paid.contains(w.getKey()) || w.getValue() < RESPECT_TICKS || h.struck) {
				continue;
			}
			for (Mob m : mourners) {
				if (h.there.contains(m.getUUID()) && m.hasLineOfSight(player)) {
					PeopleLedger.dealt(m, player, Foes.WATCHED);
				}
			}
		}
		for (Mob m : mourners) {
			m.getNavigation().stop();
		}
		after(level.getServer(), ledger, b, h);
		return true;
	}

	/** {@code player} stood by with empty hands long enough: every mourner who sees it thinks better of them, and one says so. */
	private static void respects(ServerLevel level, ServerPlayer player, Held h, List<Mob> mourners) {
		Mob first = null;
		for (Mob m : mourners) {
			if (h.there.contains(m.getUUID()) && m.hasLineOfSight(player)) {
				PeopleLedger.dealt(m, player, Foes.RESPECTS);
				if (first == null) {
					first = m;
				}
			}
		}
		if (first != null) {
			boolean killer = h.burial.killer() != null && h.burial.killer().equals(player.getUUID());
			Speech.sayTo(level, first, player, Component.translatable("funeral.jaymoskingdoms." + (killer ? "killer_came." : "thanks.") + level.getRandom().nextInt(LINES),
				Component.literal(h.burial.name())), killer ? Speech.YELLOW : Speech.WHITE);
		}
	}

	/**
	 * (c4) {@code b} is done ({@code h}: held in sight; null: unseen). A mourner who knows who killed them goes home with
	 * more against the killer; one who saw the killer pay respects doesn't.
	 */
	private static void after(MinecraftServer server, PeopleLedger ledger, Burial b, @Nullable Held h) {
		if (b.life() == null || b.killer() == null || h != null && h.paid.contains(b.killer())) {
			return;
		}
		Set<UUID> who = new HashSet<>(b.mourners());
		if (h != null) {
			who.addAll(h.there);
		}
		long today = Deeds.today(server);
		for (UUID id : who) {
			Person p = ledger.person(id);
			PeopleLedger.Tie t = p == null ? null : p.ties().get(b.life());
			if (t == null || t.grudge() <= 0) {
				// (they don't know who did it, or hold nothing against them)
				continue;
			}
			int breaking = Foes.breaking(Foes.temper(p));
			ledger.change(id, b.life(), was -> Foes.weighed(was.dealt(BURIED, today, was.where(), was.dim()), BURIED_WEIGHT, breaking));
		}
	}

	// ---- asking the family (c3) ---------------------------------------------------------------------------------------

	/** The burial {@code who} is family to, if one's still to come. */
	private static @Nullable Burial of(LivingEntity who) {
		MinecraftServer server = who.level().getServer();
		if (server == null) {
			return null;
		}
		for (Burial b : PeopleLedger.get(server).burials()) {
			if (b.mourners().contains(who.getUUID())) {
				return b;
			}
		}
		return null;
	}

	/** Whether {@code player} can ask {@code who} when their dead are to be buried ({@link Hails.Act#ASK_BURIAL}). */
	static boolean offered(ServerPlayer player, LivingEntity who) {
		return Recollections.rememberer(who) && of(who) != null;
	}

	/** {@code mob}, one of the family, tells {@code player} when and where. */
	static void ask(ServerLevel level, ServerPlayer player, Mob mob) {
		Burial b = of(mob);
		if (b == null) {
			return;
		}
		long in = b.day() - Deeds.today(level.getServer());
		Faction f = Factions.at(level.getServer(), level, b.at());
		Component where = f != null ? Component.literal(f.name()) : Component.literal(b.at().getX() + ", " + b.at().getZ());
		boolean killer = b.killer() != null && b.killer().equals(player.getUUID()) && Foes.is(mob, player);
		String key = killer ? "ask.killer" : in <= 0 ? "ask.today" : in == 1 ? "ask.tomorrow" : "ask.days";
		Speech.sayTo(level, mob, player, Component.translatable("funeral.jaymoskingdoms." + key, Component.literal(b.name()), where, in),
			killer ? Speech.RED : Speech.WHITE);
		if (!killer) {
			Crumbs.person(player, b.dead().toString(), b.name(), Component.translatable("journal.jaymoskingdoms.people.burial", where, b.day()));
		}
	}
}

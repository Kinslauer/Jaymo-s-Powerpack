package com.jaymoskingdoms;

import com.jaymoskingdoms.bosses.BossBars;
import com.jaymoskingdoms.fight.tactics.Comrades;
import com.jaymoskingdoms.night.undead.ZombieHordes;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.WalkTarget;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.world.entity.monster.warden.Warden;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Scouts who report back (Andy's pick c4 from the Villager Legion list, the idea only). Your company's soldiers on a
 * Patrol order ({@link Followers#PATROL}, a group's standing order or given on the spot: {@link CompanyGroups}, the routes
 * the surveyor's rod marks) keep their eyes open as they walk. Each patrol (an owner's soldiers on Patrol in one group)
 * looks about it every {@link #LOOK} ticks or a little more, spread so no two look on the same tick, for what is within
 * {@link #SIGHT} blocks and in their line of sight:
 * <ul>
 * <li>a hostile camp (every kind {@link Camps} keeps: barbarian, bandit, illager, goblin, orc, pirate), seen over open
 * ground, or within {@link #CAMP_CLOSE} blocks whatever stands between (its smoke and noise give it away);</li>
 * <li>a raid on the march ({@link Raids}), a war party of a realm at war with the owner's or marching on their home
 * ({@link WarParties}), a horde of the dead ({@link ZombieHordes});</li>
 * <li>a great foe ({@link BossBars#boss}: a titan, a staged boss, a grave-captain..., or the Wither or a Warden), and the
 * guards and archers of a realm at war with the owner's.</li>
 * </ul>
 * The camps, raids, parties and hordes are found in their own registries (a few distance sums); only the great foes and
 * enemy soldiers take one entity search about one of the patrol. Something new (the same camp, party or foe within
 * {@link #SAME} ticks isn't) makes the patrol blow a horn heard {@link #HORN} blocks off, and when the owner is within
 * {@link #RUN_FROM} blocks in the same world one of them (a rider if there is one, else the nearest to the owner) runs to
 * them, says a line in a bubble ({@link Speech}) and the owner's action bar says what and where ("Bandit camp, 140 blocks
 * north-east"); then they go back to their round. Nothing goes to chat.
 * <p>
 * Every sighting is kept for its owner ({@link #MOST} of them, for {@link #KEEP} ticks), saved on the Overworld beside the
 * company's roll, shown on the Companions page ("Word from the patrol", {@link #send}) and as marks on the town plan of a
 * realm its owner belongs to ({@link TownPlan#addMarkers}).
 */
public final class ScoutReports {
	/** A patrol sees this far (blocks), this far up or down, and a camp this near whatever is in the way. */
	static final double SIGHT = 48.0, SIGHT_UP = 24.0, CAMP_CLOSE = 24.0;
	/** The horn is heard this far off (blocks); a runner goes to an owner this near, and has come to them this near. */
	static final double HORN = 160.0, RUN_FROM = 384.0, ARRIVED = 5.0;
	/** A runner is given the way this far ahead at a time (blocks), and their pace. */
	static final double STRETCH = 16.0;
	static final float RUN = 0.8F;
	/** Patrols are gathered this often (ticks); each looks about it every {@link #LOOK} ticks and up to {@link #LOOK_SPREAD} more. */
	static final int EVERY = 20, LOOK = 60, LOOK_SPREAD = 20;
	/** Runners are steered this often (ticks), and give up after this long. */
	static final int RUN_EVERY = 10, RUN_MOST = 20 * 150;
	/** The same thing seen again within this long isn't news; sightings are kept this long (ticks: four days). */
	static final long SAME = 24000L, KEEP = 24000L * 4;
	/** The most sightings kept for one player, and shown on the Companions page. */
	public static final int MOST = 12, SHOWN = 4;
	/** Line-of-sight looks at one party's members, at most, each look. */
	static final int PARTY_LOOKS = 6;
	/** The goat horn call the patrol blows ("seek"), and lines a runner has for each kind of news. */
	static final int CALL = 2, LINES = 3;

	/**
	 * One thing a patrol saw: its kind (camp_bandit, raid, war_party, horde, boss, soldiers...), what makes it the same
	 * thing seen again (a camp's id, a party's start...), a name (a realm's for a war party or soldiers, a great foe's
	 * kind as a lang key), where, in which world, and when (game time).
	 */
	public record Sighting(String kind, String key, String name, int x, int z, String dim, long time) {
		static final Codec<Sighting> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.STRING.fieldOf("kind").forGetter(Sighting::kind),
			Codec.STRING.optionalFieldOf("key", "").forGetter(Sighting::key),
			Codec.STRING.optionalFieldOf("name", "").forGetter(Sighting::name),
			Codec.INT.fieldOf("x").forGetter(Sighting::x),
			Codec.INT.fieldOf("z").forGetter(Sighting::z),
			Codec.STRING.optionalFieldOf("dim", "minecraft:overworld").forGetter(Sighting::dim),
			Codec.LONG.fieldOf("time").forGetter(Sighting::time)).apply(i, Sighting::new));
		/** To the client: everything but the key. */
		static final StreamCodec<RegistryFriendlyByteBuf, Sighting> STREAM = StreamCodec.of((buf, s) -> {
			buf.writeUtf(cut(s.kind, 32), 32);
			buf.writeUtf(cut(s.name, 128), 128);
			buf.writeVarInt(s.x);
			buf.writeVarInt(s.z);
			buf.writeUtf(cut(s.dim, 128), 128);
			buf.writeVarLong(s.time);
		}, buf -> new Sighting(buf.readUtf(32), "", buf.readUtf(128), buf.readVarInt(), buf.readVarInt(), buf.readUtf(128), buf.readVarLong()));
	}

	/** {@code s}, no longer than {@code most} characters. */
	private static String cut(String s, int most) {
		return s.length() <= most ? s : s.substring(0, most);
	}

	/** Every player's sightings (owner's id → oldest first), on the Overworld. */
	static final AttachmentType<Map<String, List<Sighting>>> SEEN = AttachmentRegistry.create(JaymosKingdoms.id("scout_reports"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Sighting.CODEC.listOf())));

	/** Server → client: your newest sightings for the Companions page, and the game time then. */
	public record Words(List<Sighting> words, long time) implements CustomPacketPayload {
		public static final Type<Words> TYPE = new Type<>(JaymosKingdoms.id("scout_words"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Words> CODEC = StreamCodec.of((buf, w) -> {
			buf.writeVarInt(w.words.size());
			for (Sighting s : w.words) {
				Sighting.STREAM.encode(buf, s);
			}
			buf.writeVarLong(w.time);
		}, buf -> {
			int n = buf.readVarInt();
			if (n < 0 || n > MOST) {
				throw new IllegalStateException("too many sightings: " + n);
			}
			List<Sighting> words = new ArrayList<>();
			for (int i = 0; i < n; i++) {
				words.add(Sighting.STREAM.decode(buf));
			}
			return new Words(List.copyOf(words), buf.readVarLong());
		});

		@Override
		public Type<Words> type() {
			return TYPE;
		}
	}

	/** A runner on their way to their owner with what the patrol saw. */
	private static final class Run {
		final Villager v;
		final UUID owner;
		final String patrol;
		final List<Sighting> news;
		final long until;

		Run(Villager v, UUID owner, String patrol, List<Sighting> news, long until) {
			this.v = v;
			this.owner = owner;
			this.patrol = patrol;
			this.news = new ArrayList<>(news);
			this.until = until;
		}
	}

	/** Runners on their way (runner's id → their run). */
	private static final Map<UUID, Run> RUNNERS = new HashMap<>();
	/** Each loaded patrol ("owner|group") → the server tick it next looks about it. */
	private static final Map<String, Long> NEXT = new HashMap<>();

	private ScoutReports() {
	}

	static void register() {
		JaymosKingdoms.LOGGER.debug("scout reports attachment: {}", SEEN);
		PayloadTypeRegistry.clientboundPlay().register(Words.TYPE, Words.CODEC);
		TownPlan.addMarkers(ScoutReports::markers);
		if (!McaCompat.LOADED) {
			return;
		}
		ServerTickEvents.END_SERVER_TICK.register(ScoutReports::tick);
		ServerEntityEvents.ENTITY_UNLOAD.register((entity, level) -> RUNNERS.remove(entity.getUUID()));
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> forget(handler.player.getUUID()));
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			RUNNERS.clear();
			NEXT.clear();
		});
	}

	/** {@code owner} left: their runners stop, and their patrols' timings are dropped. */
	private static void forget(UUID owner) {
		RUNNERS.values().removeIf(r -> r.owner.equals(owner));
		String prefix = owner + "|";
		NEXT.keySet().removeIf(k -> k.startsWith(prefix));
	}

	/** {@code v} is running word back to their owner, and still on Patrol: their order's own walking waits ({@link Followers}). */
	static boolean running(Villager v) {
		return RUNNERS.containsKey(v.getUUID()) && patrolling(v);
	}

	private static boolean patrolling(Villager v) {
		Followers.Order o = v.getAttached(Followers.ORDER);
		return o != null && o.kind() == Followers.PATROL;
	}

	// ---- the tick -----------------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		int t = server.getTickCount();
		if (!RUNNERS.isEmpty() && t % RUN_EVERY == 0) {
			runners(server);
		}
		if (t % EVERY != 0) {
			return;
		}
		if (Company.LOADED.isEmpty()) {
			NEXT.clear();
			return;
		}
		// the loaded patrols: soldiers on a Patrol order, by owner and group
		Map<String, List<Villager>> patrols = new HashMap<>();
		for (Villager v : Company.LOADED.values()) {
			Company.Soldier s = v.getAttached(Company.SOLDIER);
			if (s == null || !v.isAlive() || v.isRemoved() || v.isSleeping() || !patrolling(v) || RUNNERS.containsKey(v.getUUID())) {
				continue;
			}
			patrols.computeIfAbsent(s.owner() + "|" + s.group(), k -> new ArrayList<>()).add(v);
		}
		NEXT.keySet().retainAll(patrols.keySet());
		for (Map.Entry<String, List<Villager>> e : patrols.entrySet()) {
			String key = e.getKey();
			Long next = NEXT.get(key);
			if (next == null) {
				// a patrol newly loaded: its first look comes at a time of its own, so patrols don't all look at once
				NEXT.put(key, (long)t + EVERY + Math.floorMod(key.hashCode(), LOOK));
				continue;
			}
			if (t < next) {
				continue;
			}
			List<Villager> members = e.getValue();
			NEXT.put(key, (long)t + LOOK + members.getFirst().getRandom().nextInt(LOOK_SPREAD + 1));
			look(server, key, members);
		}
	}

	/** Patrol {@code key} ({@code members}, all loaded) looks about it; what's new is kept and reported. */
	private static void look(MinecraftServer server, String key, List<Villager> members) {
		Villager first = members.getFirst();
		if (!(first.level() instanceof ServerLevel level)) {
			return;
		}
		UUID owner;
		try {
			owner = UUID.fromString(key.substring(0, key.indexOf('|')));
		} catch (IllegalArgumentException | StringIndexOutOfBoundsException ex) {
			return;
		}
		List<Villager> here = new ArrayList<>();
		for (Villager v : members) {
			if (v.level() == level) {
				here.add(v);
			}
		}
		Faction realm = Factions.of(server, owner);
		long now = Factions.level(server).getGameTime();
		String dim = level.dimension().identifier().toString();
		Map<String, Sighting> found = new HashMap<>();
		boolean overworld = level == Factions.level(server);
		if (overworld) {
			camps(server, level, here, found, now, dim);
			raids(level, here, found, now, dim);
		}
		warParties(server, level, here, owner, realm, found, now, dim);
		hordes(level, here, found, now, dim);
		foes(server, level, here, realm, found, now, dim);
		if (found.isEmpty()) {
			return;
		}
		List<Sighting> fresh = keep(server, owner.toString(), new ArrayList<>(found.values()), now);
		if (!fresh.isEmpty()) {
			report(server, level, key, owner, here, fresh);
		}
	}

	/** The first of {@code here} who sees {@code e}: near enough, not too far up or down, and in their line of sight; or null. */
	private static @Nullable Villager seer(List<Villager> here, Entity e) {
		for (Villager v : here) {
			if (v.distanceToSqr(e) <= SIGHT * SIGHT && Math.abs(v.getY() - e.getY()) <= SIGHT_UP && v.hasLineOfSight(e)) {
				return v;
			}
		}
		return null;
	}

	/** Hostile camps near the patrol (from {@link Camps}' own list). */
	private static void camps(MinecraftServer server, ServerLevel level, List<Villager> here, Map<String, Sighting> found, long now, String dim) {
		for (Map.Entry<String, Camps.CampData> c : Camps.all(server).entrySet()) {
			Camps.CampData d = c.getValue();
			if (d.clearedAt() >= 0) {
				continue;
			}
			BlockPos at = d.center();
			for (Villager v : here) {
				double dx = v.getX() - (at.getX() + 0.5), dz = v.getZ() - (at.getZ() + 0.5);
				double h = dx * dx + dz * dz;
				if (h > SIGHT * SIGHT || Math.abs(v.getY() - at.getY()) > SIGHT_UP) {
					continue;
				}
				if (h <= CAMP_CLOSE * CAMP_CLOSE || Loaded.made(level, at) && clear(level, v, at)) {
					Faction camp;
					try {
						camp = Factions.get(server, Integer.parseInt(c.getKey()));
					} catch (NumberFormatException ex) {
						camp = null;
					}
					if (camp != null && !camp.fallen()) {
						String k = "camp:" + c.getKey();
						found.putIfAbsent(k, new Sighting(campKind(d.kind()), k, "", at.getX(), at.getZ(), dim, now));
					}
					break;
				}
			}
		}
	}

	/** Whether {@code v} sees open ground to the middle of a camp at {@code at} (its tents may stand in the way of the very middle). */
	private static boolean clear(ServerLevel level, Villager v, BlockPos at) {
		Vec3 to = Vec3.atCenterOf(at).add(0.0, 2.0, 0.0);
		BlockHitResult hit = level.clip(new ClipContext(v.getEyePosition(), to, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, v));
		return hit.getType() == HitResult.Type.MISS || hit.getLocation().distanceToSqr(to) < 16.0;
	}

	/** A camp's kind of sighting, by {@link Camps.CampData#kind}. */
	static String campKind(String kind) {
		return switch (kind) {
			case "barbarian", "bandit", "smuggler", "illager", "goblin", "orc", "pirate" -> "camp_" + kind;
			default -> "camp";
		};
	}

	/** Raids on the march (from {@link Raids}' own list). */
	private static void raids(ServerLevel level, List<Villager> here, Map<String, Sighting> found, long now, String dim) {
		for (Raids.Raid raid : Raids.active()) {
			Entity seen = party(level, here, raid.party);
			if (seen != null) {
				String k = "raid:" + raid.camp + ":" + raid.started;
				found.putIfAbsent(k, new Sighting("raid", k, "", seen.getBlockX(), seen.getBlockZ(), dim, now));
			}
		}
	}

	/** War parties of a realm at war with the owner's, or marching on the owner's home (from {@link WarParties}' own list). */
	private static void warParties(MinecraftServer server, ServerLevel level, List<Villager> here, UUID owner, @Nullable Faction realm,
		Map<String, Sighting> found, long now, String dim) {
		for (WarParties.Party p : WarParties.active()) {
			if (!owner.equals(p.homeOwner) && (realm == null || !Wars.enemies(server, realm.id(), p.faction))) {
				continue;
			}
			Entity seen = party(level, here, p.soldiers);
			if (seen != null) {
				Faction from = Factions.get(server, p.faction);
				String k = "war:" + p.war + ":" + p.side + ":" + p.started;
				found.putIfAbsent(k, new Sighting("war_party", k, from == null ? "" : from.name(), seen.getBlockX(), seen.getBlockZ(), dim, now));
			}
		}
	}

	/** One of {@code party} (ids) a member of the patrol sees, or null: distances first, then at most {@link #PARTY_LOOKS} looks. */
	private static @Nullable Entity party(ServerLevel level, List<Villager> here, List<UUID> party) {
		int looks = 0;
		for (UUID id : party) {
			Entity e = level.getEntity(id);
			if (e == null || !e.isAlive() || !near(here, e)) {
				continue;
			}
			if (seer(here, e) != null) {
				return e;
			}
			if (++looks >= PARTY_LOOKS) {
				return null;
			}
		}
		return null;
	}

	/** {@code e} is within sight range of one of {@code here} (no look yet). */
	private static boolean near(List<Villager> here, Entity e) {
		for (Villager v : here) {
			if (v.distanceToSqr(e) <= SIGHT * SIGHT) {
				return true;
			}
		}
		return false;
	}

	/** Hordes of the dead (from {@link ZombieHordes}' own list), but not a host a player called. */
	private static void hordes(ServerLevel level, List<Villager> here, Map<String, Sighting> found, long now, String dim) {
		for (ZombieHordes.Horde h : ZombieHordes.hordes()) {
			if (h.level != level || h.called) {
				continue;
			}
			int looks = 0;
			for (Mob m : h.members) {
				if (!m.isAlive() || m.isRemoved() || !near(here, m)) {
					continue;
				}
				if (seer(here, m) != null) {
					String k = "horde:" + h.hunted + ":" + h.born;
					found.putIfAbsent(k, new Sighting("horde", k, "", m.getBlockX(), m.getBlockZ(), dim, now));
					break;
				}
				if (++looks >= PARTY_LOOKS) {
					break;
				}
			}
		}
	}

	/** Great foes and enemy soldiers about one of the patrol (picked at random each look): the one entity search. */
	private static void foes(MinecraftServer server, ServerLevel level, List<Villager> here, @Nullable Faction realm, Map<String, Sighting> found,
		long now, String dim) {
		Villager looker = here.get(level.getRandom().nextInt(here.size()));
		for (Mob m : level.getEntitiesOfClass(Mob.class, looker.getBoundingBox().inflate(SIGHT, SIGHT_UP, SIGHT),
			e -> e.isAlive() && (great(e) || enemySoldier(server, e, realm)))) {
			boolean great = great(m);
			String k = great ? "boss:" + m.getUUID() : "soldiers:" + ((Folk)m).factionId();
			if (found.containsKey(k) || seer(here, m) == null) {
				continue;
			}
			if (great) {
				found.put(k, new Sighting("boss", k, m.getType().getDescriptionId(), m.getBlockX(), m.getBlockZ(), dim, now));
			} else {
				Faction f = Factions.get(server, ((Folk)m).factionId());
				found.put(k, new Sighting("soldiers", k, f == null ? "" : f.name(), m.getBlockX(), m.getBlockZ(), dim, now));
			}
		}
	}

	/** A great foe worth word: a boss, a titan, the Wither, a Warden; not a realm's own lords or a camp's chief (the camp is the news). */
	private static boolean great(Mob m) {
		if (m instanceof Folk || Rulers.is(m) || Illagers.isCampIllager(m) || Company.soldier(m)) {
			return false;
		}
		return BossBars.boss(m) || m instanceof WitherBoss || m instanceof Warden;
	}

	/** A guard or archer of a realm at war with {@code realm}, not marching with a war party (the party is the news then). */
	static boolean enemySoldier(MinecraftServer server, Mob m, @Nullable Faction realm) {
		return realm != null && m instanceof Folk f && (f.role() == Folk.GUARD || f.role() == Folk.ARCHER) && !WarParties.isSoldier(f)
			&& Wars.enemies(server, realm.id(), f.factionId());
	}

	// ---- keeping them -------------------------------------------------------------------------------------------------

	private static Map<String, List<Sighting>> all(MinecraftServer server) {
		return Factions.level(server).getAttachedOrElse(SEEN, Map.of());
	}

	/** {@code owner}'s sightings still kept at {@code now}, oldest first. */
	static List<Sighting> of(MinecraftServer server, String owner, long now) {
		List<Sighting> out = new ArrayList<>();
		for (Sighting s : all(server).getOrDefault(owner, List.of())) {
			if (now - s.time() <= KEEP) {
				out.add(s);
			}
		}
		return out;
	}

	/** {@code found} added to {@code owner}'s sightings (what was seen within {@link #SAME} before isn't); returns what was new. */
	private static List<Sighting> keep(MinecraftServer server, String owner, List<Sighting> found, long now) {
		List<Sighting> was = all(server).getOrDefault(owner, List.of());
		List<Sighting> kept = of(server, owner, now);
		List<Sighting> fresh = new ArrayList<>();
		for (Sighting s : found) {
			boolean known = false;
			for (Sighting k : kept) {
				if (k.key().equals(s.key()) && s.time() - k.time() < SAME) {
					known = true;
					break;
				}
			}
			if (known) {
				continue;
			}
			kept.removeIf(k -> k.key().equals(s.key()));
			kept.add(s);
			fresh.add(s);
		}
		while (kept.size() > MOST) {
			kept.removeFirst();
		}
		if (!fresh.isEmpty() || kept.size() != was.size()) {
			Map<String, List<Sighting>> map = new HashMap<>(all(server));
			if (kept.isEmpty()) {
				map.remove(owner);
			} else {
				map.put(owner, List.copyOf(kept));
			}
			Factions.level(server).setAttached(SEEN, Map.copyOf(map));
		}
		return fresh;
	}

	/**
	 * (Andy's pick m5, {@link CampRaids}) A raid's scout counted camp {@code camp} at {@code at} for {@code owner}: kept as a sighting
	 * of it (in place of any earlier one), named with the count ({@code count:fighters:held}), so the Companions page and the town
	 * plan show it.
	 */
	static void counted(MinecraftServer server, UUID owner, String kind, int camp, BlockPos at, int fighters, int held, String dim, long now) {
		String key = "camp:" + camp;
		List<Sighting> kept = new ArrayList<>(of(server, owner.toString(), now));
		kept.removeIf(k -> k.key().equals(key));
		kept.add(new Sighting(kind, key, COUNT + fighters + ":" + held, at.getX(), at.getZ(), dim, now));
		while (kept.size() > MOST) {
			kept.removeFirst();
		}
		Map<String, List<Sighting>> map = new HashMap<>(all(server));
		map.put(owner.toString(), List.copyOf(kept));
		Factions.level(server).setAttached(SEEN, Map.copyOf(map));
	}

	/** A counted camp's name: {@code count:} and then its fighters and those held. */
	private static final String COUNT = "count:";

	/** {@code player}'s newest sightings to their Companions page (with the roster: {@link CompanionRoster#send}). */
	static void send(ServerPlayer player) {
		if (!ServerPlayNetworking.canSend(player, Words.TYPE)) {
			return;
		}
		MinecraftServer server = player.level().getServer();
		long now = Factions.level(server).getGameTime();
		List<Sighting> kept = of(server, player.getUUID().toString(), now);
		List<Sighting> newest = new ArrayList<>();
		for (int i = kept.size() - 1; i >= 0 && newest.size() < SHOWN; i--) {
			newest.add(kept.get(i));
		}
		ServerPlayNetworking.send(player, new Words(List.copyOf(newest), now));
	}

	/** (the town plan) The sightings of everyone of {@code f} inside the plan's area, as marks. */
	private static void markers(ServerLevel level, Faction f, TownPlan.Area area, List<TownPlanNet.Marker> out) {
		MinecraftServer server = level.getServer();
		Map<String, List<Sighting>> all = all(server);
		if (all.isEmpty()) {
			return;
		}
		long now = Factions.level(server).getGameTime();
		String dim = level.dimension().identifier().toString();
		Set<UUID> who = new HashSet<>(f.members().keySet());
		f.leader().ifPresent(who::add);
		Set<String> shown = new HashSet<>();
		for (UUID id : who) {
			for (Sighting s : all.getOrDefault(id.toString(), List.of())) {
				if (now - s.time() <= KEEP && s.dim().equals(dim) && area.holds(s.x(), s.z()) && shown.add(s.key().isEmpty() ? s.kind() + s.x() + "," + s.z() : s.key())) {
					out.add(new TownPlanNet.Marker("scout_" + s.kind(), s.x(), s.z(), s.time()));
				}
			}
		}
	}

	// ---- the horn and the runner --------------------------------------------------------------------------------------

	/** Patrol {@code key} saw {@code fresh}: the horn, and a runner to the owner if they're near enough. */
	private static void report(MinecraftServer server, ServerLevel level, String key, UUID owner, List<Villager> here, List<Sighting> fresh) {
		Villager horn = here.getFirst();
		level.playSound(null, horn.getX(), horn.getY(), horn.getZ(), SoundEvents.GOAT_HORN_SOUND_VARIANTS.get(CALL).value(), SoundSource.NEUTRAL,
			(float)(HORN / 16.0), 1.1F);
		ServerPlayer player = server.getPlayerList().getPlayer(owner);
		if (player == null || player.level() != level || player.isSpectator()) {
			return;
		}
		for (Run r : RUNNERS.values()) {
			if (r.patrol.equals(key)) {
				// one already on the way takes this too
				r.news.addAll(fresh);
				return;
			}
		}
		Villager runner = runner(here, player);
		if (runner == null || runner.distanceToSqr(player) > RUN_FROM * RUN_FROM) {
			return;
		}
		RUNNERS.put(runner.getUUID(), new Run(runner, owner, key, fresh, level.getGameTime() + RUN_MOST));
		steer(level, runner, player);
	}

	/** Who runs: a rider if there's one, else the nearest to {@code player}; not one in a fight, downed or aboard. */
	private static @Nullable Villager runner(List<Villager> here, ServerPlayer player) {
		Villager best = null;
		double bestD = Double.MAX_VALUE;
		boolean bestRides = false;
		for (Villager v : here) {
			if (Comrades.target(v) != null || Downed.isDowned(v) || v.isPassenger() && !(v.getVehicle() instanceof AbstractHorse)) {
				continue;
			}
			boolean rides = v.getVehicle() instanceof AbstractHorse;
			double d = v.distanceToSqr(player);
			if (rides && !bestRides || rides == bestRides && d < bestD) {
				best = v;
				bestD = d;
				bestRides = rides;
			}
		}
		return best;
	}

	private static void runners(MinecraftServer server) {
		for (Iterator<Run> it = RUNNERS.values().iterator(); it.hasNext();) {
			Run r = it.next();
			Villager v = r.v;
			ServerPlayer player = server.getPlayerList().getPlayer(r.owner);
			if (player == null || !v.isAlive() || v.isRemoved() || v.level() != player.level() || !(v.level() instanceof ServerLevel level)
				|| level.getGameTime() >= r.until || !Company.ownedBy(v, player)) {
				// gone, or it took too long: the word is still kept for the page and the plan
				it.remove();
				continue;
			}
			if (v.distanceToSqr(player) <= ARRIVED * ARRIVED) {
				it.remove();
				arrive(level, v, player, r.news);
				continue;
			}
			if (!patrolling(v) || Comrades.target(v) != null || Downed.isDowned(v) || v.isSleeping()) {
				// given another order, or in a fight: not steered (they may still come)
				continue;
			}
			steer(level, v, player);
		}
	}

	/** The runner's next stretch toward {@code player}: their own spot when near, else a point {@link #STRETCH} blocks along. */
	private static void steer(ServerLevel level, Villager v, ServerPlayer player) {
		// (no teleport while they're on it: MCA's, to a walk target it can't reach)
		Attention.heed(v);
		double dx = player.getX() - v.getX(), dz = player.getZ() - v.getZ();
		double len = Math.sqrt(dx * dx + dz * dz);
		if (len <= STRETCH) {
			v.getBrain().setMemory(MemoryModuleType.WALK_TARGET, new WalkTarget(player, RUN, 2));
			return;
		}
		BlockPos column = BlockPos.containing(v.getX() + dx / len * STRETCH, v.getY(), v.getZ() + dz / len * STRETCH);
		BlockPos goal = column;
		if (Loaded.made(level, column)) {
			// on the open ground where it's near their own height; under a roof or in a cave, at their height
			BlockPos top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column);
			if (Math.abs(top.getY() - v.getY()) <= 6.0) {
				goal = top;
			}
		}
		v.getBrain().setMemory(MemoryModuleType.WALK_TARGET, new WalkTarget(Vec3.atBottomCenterOf(goal), RUN, 1));
	}

	/** The runner reached {@code player}: a line in a bubble, and what and where on the action bar. */
	private static void arrive(ServerLevel level, Villager v, ServerPlayer player, List<Sighting> news) {
		if (news.isEmpty()) {
			return;
		}
		Sighting newest = news.getLast();
		v.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
		v.getLookControl().setLookAt(player, 30.0F, 30.0F);
		Speech.sayTo(level, v, player, Component.translatable("speech.jaymoskingdoms.scout_reports." + category(newest.kind()) + "."
			+ level.getRandom().nextInt(LINES)), Speech.WHITE);
		player.sendOverlayMessage(word(newest, level.dimension().identifier().toString(), player.getX(), player.getZ(), news.size() - 1)
			.withStyle(ChatFormatting.GOLD));
	}

	/** The runner's kind of line for a kind of sighting. */
	static String category(String kind) {
		return kind.startsWith("camp") ? "camp" : switch (kind) {
			case "raid", "war_party", "horde", "boss", "soldiers" -> kind;
			default -> "camp";
		};
	}

	// ---- in words -------------------------------------------------------------------------------------------------------

	/** What was seen, in a few words: "Bandit camp", "Ashvale war party", "Wither". */
	public static MutableComponent label(Sighting s) {
		if (!s.name().isEmpty()) {
			switch (s.kind()) {
				case "boss" -> {
					return Component.translatable(s.name());
				}
				case "war_party" -> {
					return Component.translatable("menu.jaymoskingdoms.scout_reports.war_party_of", s.name());
				}
				case "soldiers" -> {
					return Component.translatable("menu.jaymoskingdoms.scout_reports.soldiers_of", s.name());
				}
				default -> {
					String[] count = s.name().startsWith(COUNT) ? s.name().substring(COUNT.length()).split(":") : new String[0];
					if (count.length == 2) {
						return Component.translatable("menu.jaymoskingdoms.scout_reports.counted", Component.translatable("menu.jaymoskingdoms.scout_reports.kind." + s.kind()),
							count[0], count[1]);
					}
				}
			}
		}
		return Component.translatable("menu.jaymoskingdoms.scout_reports.kind." + s.kind());
	}

	/**
	 * What and where, from ({@code x}, {@code z}) in world {@code dim}: "Bandit camp, 140 blocks north-east" (and how many
	 * more came with it, when {@code more} is above nought).
	 */
	public static MutableComponent word(Sighting s, String dim, double x, double z, int more) {
		Component where;
		if (!s.dim().equals(dim)) {
			where = Component.translatable("menu.jaymoskingdoms.scout_reports.elsewhere");
		} else {
			double dx = s.x() + 0.5 - x, dz = s.z() + 0.5 - z;
			double far = Math.sqrt(dx * dx + dz * dz);
			where = far < 8.0 ? Component.translatable("menu.jaymoskingdoms.scout_reports.here")
				: Component.translatable("menu.jaymoskingdoms.scout_reports.away", Math.round(far / 10.0) * 10L,
					Component.translatable("menu.jaymoskingdoms.companions.point." + point(dx, dz)));
		}
		return more > 0 ? Component.translatable("menu.jaymoskingdoms.scout_reports.word_more", label(s), where, more)
			: Component.translatable("menu.jaymoskingdoms.scout_reports.word", label(s), where);
	}

	/** Which way (dx, dz) points: north, north_east... (north is -z). */
	public static String point(double dx, double dz) {
		double angle = Math.toDegrees(Math.atan2(dx, -dz));
		String[] points = {"north", "north_east", "east", "south_east", "south", "south_west", "west", "north_west"};
		return points[Math.floorMod((int)Math.round(angle / 45.0), 8)];
	}
}

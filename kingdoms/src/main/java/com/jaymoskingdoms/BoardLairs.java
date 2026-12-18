package com.jaymoskingdoms;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Lairs and camps on the board (Andy's A-Life picks l1-l3, 2026-12-18, after STALKER's lairs that refill only far from
 * the player, and its bases that change hands).
 * <ul>
 * <li><b>Territory and hours</b> (l1): a pack of wolves or big cats ({@link #CATS}: Naturalist's lions and tigers,
 * Cube Animals' tiger, where they're in the pack) keeps to its territory, {@link #TERRITORY} blocks about its den, lies
 * up there by day and hunts from dusk; seen at dusk or by night, it sets on the game about it ({@link #HUNT_NEAR}). The
 * dead walk by night and hole up by day (as they did). In a thunderstorm the beasts go to ground in their den.</li>
 * <li><b>Lairs refill</b> (l2): a pack wiped out leaves its den empty for {@link #EMPTY_LEAST} to
 * {@link #EMPTY_LEAST}+{@link #EMPTY_MORE} days; after that a new pack takes it only with no player within
 * {@link #FAR}. A pack that lost some of its own makes them up the same way, one a day, up to what it was.</li>
 * <li><b>Camps</b> (l3): a cleared camp stays gone, but after {@link #CLAIM_LEAST} to {@link #CLAIM_LEAST}+{@link
 * #CLAIM_MORE} days a new band may claim its ground (built when the ground is next loaded with nobody within
 * {@link Board#APPEAR}) (most do: {@link #CLAIM_CHANCE}),
 * and that's word. A camp that lost people makes them up slowly while nobody's about, one a day ({@link #OWED}) with nobody within
 * {@link #FAR}, and they're there when the camp is next loaded (again with nobody within {@link Board#APPEAR}).</li>
 * </ul>
 * Cost: one look every {@link #EVERY} ticks over the board's monster packs and the camps; the packs in the world every
 * {@link #HUNT_EVERY}.
 */
final class BoardLairs {
	/** A beast pack's territory about its den (blocks). */
	static final double TERRITORY = 250.0;
	/** A pack in the world hunts game this near (blocks), this often (ticks). */
	static final double HUNT_NEAR = 20.0;
	static final int HUNT_EVERY = 40;
	/** An emptied den stays empty this long (ticks), and up to this much more. */
	static final long EMPTY_LEAST = 24000L * 3, EMPTY_MORE = 24000L * 4;
	/** Refilling (a lair, a camp) only with no player this near (blocks). */
	static final double FAR = 150.0;
	/** One made up this often (ticks). */
	static final long REGROW = 24000L;
	/** A cleared camp's ground may be claimed after this long (ticks), and up to this much more; at this chance per camp. */
	static final long CLAIM_LEAST = 24000L * 5, CLAIM_MORE = 24000L * 3;
	static final float CLAIM_CHANCE = 0.6F;
	/** Looked over this often (ticks). */
	static final int EVERY = 1200;
	/** Big cats, by id: whichever of them are in the pack. */
	static final String[] CATS = {"naturalist:lion", "naturalist:tiger", "cubeanimals:tiger"};
	/** The share of beast packs that are big cats (where there are any), of the rest wolves. */
	static final float CAT_SHARE = 0.3F;

	/** A den: how many its pack was, when it may be taken again (0: it's kept), when one was last made up. */
	record Lair(int cap, long emptyUntil, long lastGrow) {
		static final Codec<Lair> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.INT.optionalFieldOf("cap", 0).forGetter(Lair::cap),
				Codec.LONG.optionalFieldOf("empty_until", 0L).forGetter(Lair::emptyUntil),
				Codec.LONG.optionalFieldOf("last_grow", 0L).forGetter(Lair::lastGrow))
			.apply(i, Lair::new));
	}

	/** On the Overworld: the dens, by their place's key. Saved. */
	static final AttachmentType<Map<String, Lair>> LAIRS = AttachmentRegistry.create(JaymosKingdoms.id("board_lairs"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Lair.CODEC)));
	/** On the Overworld: people a camp has made up unseen, waiting for it to load (camp id → how many), and when the last was. Saved. */
	static final AttachmentType<Map<String, Integer>> OWED = AttachmentRegistry.create(JaymosKingdoms.id("camp_owed"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Codec.INT)));
	static final AttachmentType<Map<String, Long>> OWED_AT = AttachmentRegistry.create(JaymosKingdoms.id("camp_owed_at"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Codec.LONG)));

	private BoardLairs() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(BoardLairs::tick);
	}

	private static void tick(MinecraftServer server) {
		int t = server.getTickCount();
		ServerLevel level = Factions.level(server);
		if (t % HUNT_EVERY == 0) {
			hunt(level);
		}
		if (t % EVERY == 0) {
			regrow(level);
			camps(level);
		}
	}

	// ---- beasts (l1) -----------------------------------------------------------------------------------------------------

	/** A big cat's type, at random among those in the pack; null if there are none. */
	static @Nullable EntityType<?> cat(RandomSource random) {
		List<EntityType<?>> found = new ArrayList<>();
		for (String id : CATS) {
			BuiltInRegistries.ENTITY_TYPE.getOptional(Identifier.parse(id)).ifPresent(found::add);
		}
		return found.isEmpty() ? null : found.get(random.nextInt(found.size()));
	}

	/** (From {@link BandKits}) what a beast pack is: big cats now and then where there are any, else wolves. */
	static String beast(RandomSource random) {
		return random.nextFloat() < CAT_SHARE && cat(random) != null ? "cat" : "wolf";
	}

	/** (From {@link Bands#choose}) a beast pack keeps within its territory. */
	static boolean inTerritory(Bands.Band b, BoardPlaces.Place p) {
		return b.undead() || p.dist(b.homePos()) <= TERRITORY;
	}

	/** (From {@link Bands#choose}) beasts go to ground in a thunderstorm. */
	static boolean sheltering(ServerLevel level, Bands.Band b) {
		return !b.undead() && level.isThundering();
	}

	/** Beast packs in the world at dusk and by night set on the game about them. */
	private static void hunt(ServerLevel level) {
		if (!Bands.evening(level)) {
			return;
		}
		for (Bands.Band b : Bands.bands(level.getServer()).values()) {
			if (b.kindOf() != Bands.BandKind.MONSTERS || b.undead() || b.out()) {
				continue;
			}
			for (Bands.Member m : b.members()) {
				if (!m.inWorld() || !(level.getEntity(UUID.fromString(m.uuid())) instanceof Mob beast) || !beast.isAlive() || beast.getTarget() != null) {
					continue;
				}
				Animal prey = null;
				double best = HUNT_NEAR * HUNT_NEAR;
				for (Animal a : level.getEntitiesOfClass(Animal.class, new AABB(beast.blockPosition()).inflate(HUNT_NEAR),
					a -> a.isAlive() && a.getType() != beast.getType() && !(a instanceof OwnableEntity o && o.getOwnerReference() != null)
						&& !a.hasAttached(Bands.BAND_OF) && a.getBbWidth() < 1.6F)) {
					double d = a.distanceToSqr(beast);
					if (d < best) {
						best = d;
						prey = a;
					}
				}
				if (prey != null) {
					beast.setTarget(prey);
				}
			}
		}
	}

	// ---- lairs refill (l2) ---------------------------------------------------------------------------------------------

	private static Map<String, Lair> lairs(MinecraftServer server) {
		return Factions.level(server).getAttachedOrElse(LAIRS, Map.of());
	}

	private static void put(MinecraftServer server, String key, @Nullable Lair lair) {
		Map<String, Lair> all = new HashMap<>(lairs(server));
		if (lair == null) {
			all.remove(key);
		} else {
			all.put(key, lair);
		}
		Factions.level(server).setAttached(LAIRS, Map.copyOf(all));
	}

	/** (From {@link Bands#found}) whether a new pack may take den {@code home} now: not while it's left empty, nor with a player near. */
	static boolean mayFound(ServerLevel level, BoardPlaces.Place home) {
		Lair l = lairs(level.getServer()).get(home.key());
		return (l == null || level.getGameTime() >= l.emptyUntil()) && !Board.near(level, Vec3.atBottomCenterOf(home.pos()), FAR);
	}

	/** (From {@link Bands#found}) a pack of {@code size} took den {@code key}. */
	static void founded(MinecraftServer server, String key, int size) {
		put(server, key, new Lair(size, 0L, Factions.level(server).getGameTime()));
	}

	/** (From {@link Bands#drop}) a pack is no more: its den is left empty a while. */
	static void emptied(ServerLevel level, Bands.Band b) {
		if (b.kindOf() != Bands.BandKind.MONSTERS || b.homeKey().isEmpty()) {
			return;
		}
		Lair l = lairs(level.getServer()).get(b.homeKey());
		long until = level.getGameTime() + EMPTY_LEAST + (long)(level.getRandom().nextDouble() * EMPTY_MORE);
		put(level.getServer(), b.homeKey(), new Lair(l == null ? 0 : l.cap(), until, 0L));
		JaymosKingdoms.LOGGER.debug("[board] the den at {} is empty for {} days", b.homeKey(), (until - level.getGameTime()) / 24000L);
	}

	/** Packs short of what they were make one up a day, on paper, with nobody near. */
	private static void regrow(ServerLevel level) {
		MinecraftServer server = level.getServer();
		long now = level.getGameTime();
		Map<String, Lair> all = lairs(server);
		for (Bands.Band b : Bands.bands(server).values()) {
			Lair l = all.get(b.homeKey());
			if (b.kindOf() != Bands.BandKind.MONSTERS || l == null || !b.out() || b.members().isEmpty() || b.members().size() >= l.cap()
				|| now - l.lastGrow() < REGROW || Board.near(level, Vec3.atBottomCenterOf(b.at()), FAR)) {
				continue;
			}
			String kind = b.members().getFirst().kind();
			List<Bands.Member> next = new ArrayList<>(b.members());
			next.add(new Bands.Member(kind, "", new CompoundTag(), BandKits.power(kind)));
			Bands.put(server, b.members(next));
			put(server, b.homeKey(), new Lair(l.cap(), 0L, now));
		}
	}

	// ---- camps (l3) ------------------------------------------------------------------------------------------------------

	/** Camps make up who they lost while nobody's about, and a cleared camp's ground may be claimed by a new band. */
	private static void camps(ServerLevel level) {
		MinecraftServer server = level.getServer();
		long now = level.getGameTime();
		Map<String, Integer> owed = new HashMap<>(level.getAttachedOrElse(OWED, Map.of()));
		Map<String, Long> owedAt = new HashMap<>(level.getAttachedOrElse(OWED_AT, Map.of()));
		boolean changed = false;
		for (Map.Entry<String, Camps.CampData> e : Map.copyOf(Camps.all(server)).entrySet()) {
			int id;
			try {
				id = Integer.parseInt(e.getKey());
			} catch (NumberFormatException x) {
				continue;
			}
			Camps.CampData data = e.getValue();
			Faction camp = Factions.get(server, id);
			if (camp == null) {
				continue;
			}
			// (made up on paper only with nobody within FAR; shown when the ground is loaded but nobody's close enough to see:
			// past Board.APPEAR, where the board's unseen travellers walk in too)
			boolean near = Board.near(level, Vec3.atBottomCenterOf(data.center()), FAR);
			boolean seen = Board.near(level, Vec3.atBottomCenterOf(data.center()), Board.APPEAR);
			if (data.clearedAt() >= 0) {
				if (!seen && claim(level, id, data, now)) {
					changed |= owed.remove(e.getKey()) != null | owedAt.remove(e.getKey()) != null;
				}
				continue;
			}
			// (a plain camp's or a road bandits' own raiders: the other kinds raise their people their own ways)
			if (camp.fallen() || !(Camps.BARBARIAN.equals(data.kind()) || IllagerSites.BANDIT.equals(data.kind())) || IllagerSites.is(server, id)) {
				continue;
			}
			int vacant = camp.holdings().vacancies().getOrDefault(Folk.roleName(Folk.BARBARIAN), 0);
			int have = owed.getOrDefault(e.getKey(), 0);
			if (level.isPositionEntityTicking(camp.seat())) {
				if (have > 0 && !seen) {
					// (they're there when it's next loaded, before anyone's close enough to see them come)
					int n = Math.min(have, vacant);
					for (int i = 0; i < n; i++) {
						Faction now2 = Factions.get(server, id);
						if (now2 == null) {
							break;
						}
						Folk made = KingdomEvents.spawn(level, now2, Folk.BARBARIAN);
						if (made == null) {
							break;
						}
						McaCompat.handOver(level, made);
						Factions.update(server, id, f -> f.withHoldings(f.holdings().adjustVacancy(Folk.BARBARIAN, -1)));
					}
					owed.remove(e.getKey());
					changed = true;
				}
			} else if (!near && vacant > have && now - owedAt.getOrDefault(e.getKey(), 0L) >= REGROW) {
				owed.put(e.getKey(), have + 1);
				owedAt.put(e.getKey(), now);
				changed = true;
			}
		}
		if (changed) {
			level.setAttached(OWED, Map.copyOf(owed));
			level.setAttached(OWED_AT, Map.copyOf(owedAt));
		}
	}

	/** A cleared camp's ground claimed by a new band, if its time has come and the ground is loaded; true if it was. */
	private static boolean claim(ServerLevel level, int id, Camps.CampData data, long now) {
		RandomSource fixed = RandomSource.create(id * 31L + data.clearedAt());
		if (fixed.nextFloat() >= CLAIM_CHANCE || now - data.clearedAt() < CLAIM_LEAST + (long)(fixed.nextDouble() * CLAIM_MORE)
			|| !level.isPositionEntityTicking(data.center())) {
			return false;
		}
		MinecraftServer server = level.getServer();
		Faction old = Factions.get(server, id);
		Faction fresh;
		try {
			fresh = Camps.refound(level, data);
		} catch (RuntimeException e) {
			JaymosKingdoms.LOGGER.warn("[board] a new band couldn't claim the camp ground at {}", data.center(), e);
			fresh = null;
		}
		// (whether or not anyone could pitch there, the old camp's record is done with: it's tried once)
		Camps.putData(server, id, null);
		if (fresh != null) {
			RoadWord.word(level, "camp_claimed", "@" + fresh.name(), "", old == null ? "" : "@" + old.name(), "", data.center(), 0);
			JaymosKingdoms.LOGGER.info("[board] a new band, {}, claimed the ground of the cleared camp {}", fresh.name(), old == null ? id : old.name());
		}
		return true;
	}
}

package com.jaymoskingdoms;

import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.ai.behavior.BehaviorUtils;
import net.minecraft.world.entity.ai.village.poi.PoiManager;
import net.minecraft.world.entity.ai.village.poi.PoiRecord;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Newcomers: people who come to live in a town with room for them. Andy (2026-12-19, after 45 of Ardenstead's folk died of
 * old age at once): MCA couples have children, and {@link Emigrants} only takes people away. His pick a5: "When a third of a
 * town's beds lie empty, a family or a lone settler of the land's people moves in every few days until it's full", and his
 * note on it: "people should be traveling constantly, staying if there is room".
 * <ul>
 * <li><b>Settlers</b>: while a third of a town's beds are free, every {@link #GAP_DAYS} to {@code GAP_DAYS + GAP_MORE} days
 * a household comes in from the outskirts: a married couple with up to two children, or someone on their own. They're
 * given beds together in one house the moment they come (MCA's own "the free bed nearest here"), walk in to it, and say
 * why they came. Their blood is the land's, rolled where they turn up ({@link VillagerHeritage#roll}). A town left empty a
 * long while catches up a little: up to {@link #CATCH_UP} households, one at a time.</li>
 * <li><b>Travellers who stay</b>: a {@link Visitors} party setting off home stays for good when the town has a free bed for
 * each of them ({@link #STAY_CHANCE}, more when a third of the beds are free).</li>
 * <li><b>Always someone on the road</b>: every town at peace gets at least one party of travellers a day
 * ({@link Visitors#appeal}).</li>
 * </ul>
 * Nobody comes to a town at war, under attack, fallen, or a barbarian camp, nor while a player stands where they'd
 * appear. A line in the log ({@code [newcomers]}) says who came where.
 */
final class Newcomers {
	/** Looked at this often (ticks). */
	static final int EVERY = 600;
	/** A town needs this many beds before anyone moves in (a farmstead isn't a town). */
	static final int LEAST_BEDS = 4;
	/** Settlers come while at least this share of the beds is free. */
	static final float EMPTY_SHARE = 1.0F / 3.0F;
	/** Days between households (game days): this many, and up to this many more. */
	static final int GAP_DAYS = 2, GAP_MORE = 2;
	/** A town that's gone without this many households (while nobody was there) gets them, one each look. */
	static final int CATCH_UP = 3;
	/** The chance a household is a family (when there's room for two); the most children; the chance of each. */
	static final float FAMILY_CHANCE = 0.6F, CHILD_CHANCE = 0.6F;
	static final int CHILDREN_MOST = 2;
	/** Beds this close to each other are one house. */
	static final double HOUSE = 9.0;
	/** They come in from this far out; never where a player stands this close. */
	static final int FROM_MIN = 40, FROM_MORE = 16;
	static final double UNSEEN = 24.0;
	/** Their walk in: there this close; given up (their bed is theirs anyway) after this long (ticks). */
	static final double THERE = 4.0;
	static final long WALK_TICKS = 20L * 120;
	static final float WALK = 0.5F;
	/** A visiting party with a free bed each stays this often; when a third of the beds are free, this often. */
	static final float STAY_CHANCE = 0.25F, STAY_CHANCE_EMPTY = 0.6F;
	static final double SPEECH_RANGE = 12.0;
	static final int LINES = 4;
	/** The trades a lone settler may follow (else none). */
	static final List<net.minecraft.resources.ResourceKey<VillagerProfession>> TRADES = List.of(VillagerProfession.FARMER,
		VillagerProfession.FISHERMAN, VillagerProfession.SHEPHERD, VillagerProfession.FLETCHER, VillagerProfession.CLERIC,
		VillagerProfession.TOOLSMITH, VillagerProfession.BUTCHER, VillagerProfession.LEATHERWORKER, VillagerProfession.MASON);

	/** Per town, the game time the next household is due. Saved on the overworld. */
	static final AttachmentType<Map<String, Long>> NEXT = AttachmentRegistry.create(JaymosKingdoms.id("newcomers_next"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Codec.LONG)));

	private record Walk(int faction, BlockPos to, long since, String why) {
	}

	/** Who's walking in, and to where. Not saved: their bed is theirs from the start. */
	private static final Map<UUID, Walk> WALKING = new HashMap<>();
	/** The last look at each town. */
	private static final Map<Integer, Long> LOOKED = new HashMap<>();

	private Newcomers() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(Newcomers::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			WALKING.clear();
			LOOKED.clear();
		});
	}

	/** {@code f}'s beds within {@link HomelessNights#RANGE}: how many, and the free ones. */
	record Room(long beds, List<BlockPos> free) {
		boolean emptyish() {
			return beds >= LEAST_BEDS && free.size() >= Math.max(1, (int)Math.ceil(beds * EMPTY_SHARE));
		}
	}

	static Room room(ServerLevel level, Faction f) {
		int range = (int)HomelessNights.RANGE;
		long beds = Homes.loadedHomes(level, f.seat(), range, PoiManager.Occupancy.ANY).count();
		List<BlockPos> free = new ArrayList<>(Homes.loadedHomes(level, f.seat(), range, PoiManager.Occupancy.HAS_SPACE)
			.map(PoiRecord::getPos).map(BlockPos::immutable).toList());
		return new Room(beds, free);
	}

	/** {@code f} takes people in just now: standing, not a barbarian camp, at peace and not under attack. */
	static boolean open(MinecraftServer server, Faction f) {
		return !f.fallen() && f.type() != FactionType.BARBARIAN && !Economy.atWar(server, f) && !Economy.underAttack(server, f);
	}

	private static void tick(MinecraftServer server) {
		if (!McaCompat.LOADED) {
			return;
		}
		ServerLevel level = Factions.level(server);
		long now = level.getGameTime();
		if (server.getTickCount() % 20 == 0 && !WALKING.isEmpty()) {
			walks(level, now);
		}
		if (server.getTickCount() % EVERY != 0) {
			return;
		}
		for (Faction f : Factions.all(server)) {
			if (!level.isPositionEntityTicking(f.seat()) || !open(server, f)) {
				continue;
			}
			look(level, f, now);
		}
	}

	private static void look(ServerLevel level, Faction f, long now) {
		Long last = LOOKED.put(f.id(), now);
		if (last != null && now - last < EVERY) {
			return;
		}
		Room room = room(level, f);
		Map<String, Long> next = level.getAttachedOrElse(NEXT, Map.of());
		String key = Integer.toString(f.id());
		long gap = (long)GAP_DAYS * CourtWizards.DAY_TICKS;
		if (CastleCourts.halfEmpty(level.getServer(), f) && room.free().size() < room.beds() * CastleCourts.EMPTY_SHARE) {
			// (a town under a vampire court stays half empty: few come while it is so)
			return;
		}
		if (!room.emptyish()) {
			// (full enough: the clock starts again from the next time it empties)
			if (next.containsKey(key)) {
				put(level, key, null);
			}
			return;
		}
		Long due = next.get(key);
		if (due == null) {
			put(level, key, now + gap / 2 + level.getRandom().nextInt((int)Math.min(Integer.MAX_VALUE, gap)));
			return;
		}
		if (due > now) {
			return;
		}
		if (!household(level, f, room)) {
			return;
		}
		// (a town nobody's been near catches up on a few, no more)
		long from = Math.max(due, now - (long)CATCH_UP * gap);
		long after = gap + (long)(level.getRandom().nextDouble() * GAP_MORE * CourtWizards.DAY_TICKS);
		put(level, key, from + after);
	}

	private static void put(ServerLevel level, String key, @Nullable Long at) {
		Map<String, Long> map = new HashMap<>(level.getAttachedOrElse(NEXT, Map.of()));
		if (at == null) {
			map.remove(key);
		} else {
			map.put(key, at);
		}
		level.setAttached(NEXT, Map.copyOf(map));
	}

	/** A household comes in to {@code f} from the outskirts; whether one came. */
	static boolean household(ServerLevel level, Faction f, Room room) {
		RandomSource random = level.getRandom();
		BlockPos from = outskirts(level, f, random);
		if (from == null || room.free().isEmpty()) {
			return false;
		}
		BlockPos house = house(room.free(), from);
		int there = (int)room.free().stream().filter(p -> p.closerThan(house, HOUSE)).count();
		boolean family = there >= 2 && random.nextFloat() < FAMILY_CHANCE;
		List<Villager> came = new ArrayList<>();
		Vec3 at = Vec3.atBottomCenterOf(from);
		String why;
		if (family) {
			Villager mother = McaCompat.talePerson(level, near(at, random), null, true, "", false);
			Villager father = McaCompat.talePerson(level, near(at, random), null, false, "", false);
			if (mother != null) {
				came.add(mother);
			}
			if (father != null) {
				came.add(father);
			}
			if (mother != null && father != null) {
				McaCompat.marry(mother, father);
				int children = Math.min(there - 2, CHILDREN_MOST);
				for (int i = 0; i < children && random.nextFloat() < CHILD_CHANCE; i++) {
					Villager child = McaCompat.visitor(level, near(at, random), null, true);
					if (child != null) {
						McaCompat.parents(level, child, mother, father);
						came.add(child);
					}
				}
			}
			why = "family";
		} else {
			VillagerProfession job = random.nextBoolean() ? null
				: BuiltInRegistries.VILLAGER_PROFESSION.getOrThrow(TRADES.get(random.nextInt(TRADES.size()))).value();
			Villager one = McaCompat.visitor(level, near(at, random), job, false);
			if (one != null) {
				came.add(one);
			}
			why = "alone";
		}
		if (came.isEmpty()) {
			return false;
		}
		long now = level.getGameTime();
		int housed = 0;
		for (Villager v : came) {
			v.setPersistenceRequired();
			if (McaCompat.homeAt(v, level, house)) {
				housed++;
			}
			BlockPos to = McaCompat.home(v).map(h -> h.pos()).orElse(house);
			WALKING.put(v.getUUID(), new Walk(f.id(), to, now, why));
			walk(level, v, to);
		}
		JaymosKingdoms.LOGGER.info("[newcomers] {}: {} to settle ({} given a bed); {} beds, {} were free", f.name(),
			family ? "a family of " + came.size() + " come" : "one on their own comes", housed, room.beds(), room.free().size());
		VillagerDiary.recordTownNews(level, f, "news_settlers", f.name());
		return true;
	}

	/** The free bed with the most free beds about it (a whole house for a family), nearest {@code from} among those. */
	private static BlockPos house(List<BlockPos> free, BlockPos from) {
		return free.stream().max(Comparator.<BlockPos>comparingLong(b -> free.stream().filter(p -> p.closerThan(b, HOUSE)).count())
			.thenComparing(Comparator.<BlockPos>comparingDouble(b -> b.distSqr(from)).reversed())).orElseThrow();
	}

	/** Somewhere on {@code f}'s outskirts, loaded, dry and out of any player's sight close up; or null. */
	private static @Nullable BlockPos outskirts(ServerLevel level, Faction f, RandomSource random) {
		for (int tries = 0; tries < 10; tries++) {
			double angle = random.nextDouble() * Math.PI * 2;
			int r = FROM_MIN + random.nextInt(FROM_MORE);
			BlockPos column = f.seat().offset((int)(Math.cos(angle) * r), 0, (int)(Math.sin(angle) * r));
			if (!level.isPositionEntityTicking(column)) {
				continue;
			}
			BlockPos top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column);
			if (!level.getFluidState(top).isEmpty() || !level.getFluidState(top.below()).isEmpty()) {
				continue;
			}
			if (level.getNearestPlayer(top.getX() + 0.5, top.getY(), top.getZ() + 0.5, UNSEEN, false) != null) {
				continue;
			}
			return Construction.standable(level, top, 2);
		}
		return null;
	}

	private static Vec3 near(Vec3 at, RandomSource random) {
		return at.add(random.nextDouble() - 0.5, 0.0, random.nextDouble() - 0.5);
	}

	/** Those walking in: there, they say why they came; gone or too long, they're left to it. */
	private static void walks(ServerLevel level, long now) {
		for (Map.Entry<UUID, Walk> e : new ArrayList<>(WALKING.entrySet())) {
			Walk w = e.getValue();
			if (!(level.getEntity(e.getKey()) instanceof Villager v) || !v.isAlive()) {
				WALKING.remove(e.getKey());
				continue;
			}
			if (v.position().distanceToSqr(Vec3.atBottomCenterOf(w.to())) <= THERE * THERE) {
				WALKING.remove(e.getKey());
				if (!v.isBaby() && level.getRandom().nextInt(2) == 0) {
					say(level, v, "arrive_" + w.why(), level.getRandom());
				}
				continue;
			}
			if (now - w.since() > WALK_TICKS || Frights.threatened(v)) {
				WALKING.remove(e.getKey());
				continue;
			}
			if (v.getNavigation().isDone() && Routines.idle(v)) {
				walk(level, v, w.to());
			}
		}
	}

	private static void walk(ServerLevel level, Villager v, BlockPos to) {
		BehaviorUtils.setWalkAndLookTargetMemories(v, to, WALK, 1);
	}

	private static void say(ServerLevel level, Villager v, String kind, RandomSource random) {
		Speech.say(level, v, Component.translatable("newcomers.jaymoskingdoms." + kind + "." + random.nextInt(LINES)), Speech.WHITE,
			SPEECH_RANGE);
	}

	/**
	 * A {@link Visitors} party setting off home from {@code f}, of whom {@code v} is one: they stay for good if there's a free
	 * bed for each of them ({@link #STAY_CHANCE}). Whether {@code v} stays. Everyone of the party is settled at once.
	 */
	static boolean stays(ServerLevel level, Faction f, Villager v, List<Villager> party) {
		if (!McaCompat.LOADED || !open(level.getServer(), f)) {
			return false;
		}
		Room room = room(level, f);
		if (room.beds() < LEAST_BEDS || room.free().size() < party.size()) {
			return false;
		}
		if (level.getRandom().nextFloat() >= (room.emptyish() ? STAY_CHANCE_EMPTY : STAY_CHANCE)) {
			return false;
		}
		BlockPos house = house(room.free(), v.blockPosition());
		long now = level.getGameTime();
		for (Villager one : party) {
			one.setPersistenceRequired();
			McaCompat.homeAt(one, level, house);
			McaCompat.home(one).ifPresent(h -> WALKING.put(one.getUUID(), new Walk(f.id(), h.pos(), now, "stay")));
		}
		if (!v.isBaby()) {
			say(level, v, "stay", level.getRandom());
		}
		JaymosKingdoms.LOGGER.info("[newcomers] {}: {} travellers stay on to live there", f.name(), party.size());
		VillagerDiary.recordTownNews(level, f, "news_settlers", f.name());
		return true;
	}
}

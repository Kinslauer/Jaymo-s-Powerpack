package com.jaymoskingdoms;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import org.jspecify.annotations.Nullable;

/**
 * Andy's walled-city pick k2 (2026-12-22): "When a walled city falls and its realm ends, it becomes a ruin with a breached
 * wall that bandits or monsters move into, until a realm resettles it."
 * <ul>
 * <li><b>The ruin</b>: once a realm with a city wall has fallen ({@link Faction#fallen}: its ruler slain and no heir, or
 * its last people gone), the first time its city is loaded with nobody within {@link #UNSEEN} of its wall, {@link #BREACHES}
 * stretches of the wall come down (each as a siege's breach would, top to bottom: {@link CityWallPlan#breach}), every
 * gate's portcullis and doors are broken off, and the fallen realm gives up its land.</li>
 * <li><b>Who moves in</b>: either a band of outlaws, who take the old seat as their camp (a {@link IllagerSites#BANDIT}
 * camp: its chief in the old throne room, its bandits through the streets, the old stores theirs), or the city's dead,
 * ghouls and revenants risen through its streets ({@link #DEAD}, kept to them).</li>
 * <li><b>Cleared</b>: the band's chief slain (its camp cleared), or none of the dead left inside the wall.</li>
 * <li><b>Resettled</b>: once cleared, and nobody's near, the nearest standing kingdom within {@link GrimSites#RANGE} takes the
 * city as a fiefdom, seated in the old keep, with guards and archers, and its builders mend the breaches and hang the
 * gates again ({@link CityMending}). If nobody clears it, after {@link #HELD_DAYS} days that kingdom drives the band or
 * the dead out itself (when nobody is near) and resettles it the same way.</li>
 * </ul>
 * State per fallen realm in the Overworld attachment {@code fallen_cities}.
 */
final class FallenCities {
	static final int CHECK_TICKS = 200;
	/** Nobody this near the wall's middle (past its radius) when it's ruined, the dead driven out, or the city resettled. */
	static final double UNSEEN = 96.0;
	static final int BREACHES = 3, DEAD = 8, BANDITS = 6, HELD_DAYS = 7;
	/** The dead keep within this of where they rose; none within this of the wall (inside it) is cleared. */
	static final int DEAD_ROAM = 20;
	static final String DEAD_TAG = "jaymoskingdoms_fallen_city_dead";
	static final int FALLEN = 0, HELD = 1, CLEARED = 2, RESETTLED = 3;

	/** A fallen city: its realm, how it stands, the band in it (or -1), when it was taken, its breaches, its spokes and gates. */
	record Ruin(int city, int phase, int band, long since, Map<String, BlockState> broken, List<Integer> spokes, int gates) {
		static final Codec<Ruin> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.INT.fieldOf("city").forGetter(Ruin::city),
				Codec.INT.fieldOf("phase").forGetter(Ruin::phase),
				Codec.INT.optionalFieldOf("band", -1).forGetter(Ruin::band),
				Codec.LONG.optionalFieldOf("since", 0L).forGetter(Ruin::since),
				Codec.unboundedMap(Codec.STRING, BlockState.CODEC).optionalFieldOf("broken", Map.of()).forGetter(Ruin::broken),
				Codec.INT.listOf().optionalFieldOf("spokes", List.of()).forGetter(Ruin::spokes),
				Codec.INT.optionalFieldOf("gates", 0).forGetter(Ruin::gates))
			.apply(i, Ruin::new));

		Ruin at(int phase, long since) {
			return new Ruin(this.city, phase, this.band, since, this.broken, this.spokes, this.gates);
		}
	}

	static final AttachmentType<Map<String, Ruin>> BOOK = AttachmentRegistry.create(JaymosKingdoms.id("fallen_cities"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Ruin.CODEC)));

	private FallenCities() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			ServerLevel level = Factions.level(server);
			if (level.getGameTime() % CHECK_TICKS == 0 && !level.players().isEmpty()) {
				tick(level);
			}
		});
	}

	private static Map<String, Ruin> book(MinecraftServer server) {
		return Factions.level(server).getAttachedOrElse(BOOK, Map.of());
	}

	private static void put(MinecraftServer server, Ruin ruin) {
		Map<String, Ruin> book = new HashMap<>(book(server));
		book.put(Integer.toString(ruin.city()), ruin);
		Factions.level(server).setAttached(BOOK, Map.copyOf(book));
	}

	private static void tick(ServerLevel level) {
		MinecraftServer server = level.getServer();
		Map<String, Ruin> book = book(server);
		for (Faction f : Factions.all(server)) {
			if (!f.fallen() || !f.type().isRealm() || book.containsKey(Integer.toString(f.id()))
				|| !Loaded.made(level, f.seat())) {
				continue;
			}
			CityWalls.Wall wall = CityGates.wall(level, f);
			if (wall != null && unseen(level, wall.plan)) {
				ruin(level, f, wall.plan);
			}
		}
		for (Ruin r : List.copyOf(book(server).values())) {
			if (r.phase() == RESETTLED) {
				continue;
			}
			Faction city = Factions.get(server, r.city());
			if (city == null || !Loaded.made(level, city.seat())) {
				continue;
			}
			CityWalls.Wall wall = CityGates.wall(level, city);
			if (wall == null) {
				continue;
			}
			step(level, r, city, wall.plan);
		}
	}

	/** Nobody within {@link #UNSEEN} of {@code plan}'s wall. */
	private static boolean unseen(ServerLevel level, CityWallPlan plan) {
		for (var p : level.players()) {
			if (!p.isSpectator() && plan.offset(p.getBlockX(), p.getBlockZ()) < UNSEEN) {
				return false;
			}
		}
		return true;
	}

	// ---- falling into ruin ---------------------------------------------------------------------------------------------

	private static void ruin(ServerLevel level, Faction city, CityWallPlan plan) {
		MinecraftServer server = level.getServer();
		RandomSource random = level.getRandom();
		Map<String, BlockState> broken = new HashMap<>();
		List<Integer> spokes = new ArrayList<>();
		int guess = Loaded.made(level, plan.cx, plan.cz) ? level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, plan.cx, plan.cz) : level.getSeaLevel() + 1;
		CityWallPlan.Heights land = (x, z) -> Loaded.made(level, x, z) ? level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) : guess;
		// (breaches spread round the ring: each the lowest stretch near a random bearing, a quarter turn and more apart)
		for (int tries = 0; tries < BREACHES * 4 && spokes.size() < BREACHES; tries++) {
			int spoke = plan.frontSpoke(random.nextDouble() * Math.PI * 2.0, land);
			if (spoke < 0 || spokes.stream().anyMatch(s -> Math.min(Math.abs(s - spoke), CityWallPlan.SPOKES - Math.abs(s - spoke)) < CityWallPlan.SPOKES / 5)) {
				continue;
			}
			double[] mid = plan.out(spoke, 0.0);
			BlockPos at = BlockPos.containing(mid[0], 0, mid[1]);
			if (!Loaded.made(level, at.offset(-12, 0, -12), at.offset(12, 0, 12))) {
				continue;
			}
			CityWallPlan.Assault assault = plan.assault(spoke, CitySieges.BREACH_HALF, land);
			plan.breach(spoke, assault, 1.0, CitySieges.BREACH_HALF, CitySieges.BREACH_SLOPE, (x, y, z) -> {
				BlockPos p = new BlockPos(x, y, z);
				if (!Loaded.made(level, p)) {
					return;
				}
				BlockState state = level.getBlockState(p);
				if (state.isAir() || state.getDestroySpeed(level, p) < 0.0F || state.getBlock().getExplosionResistance() >= com.jaymoskingdoms.sailing.Bombardment.TOUGHEST) {
					return;
				}
				broken.putIfAbsent(Long.toString(p.asLong()), state);
				// (rubble left lying in the gap now and then)
				level.setBlock(p, random.nextFloat() < 0.12F && level.getBlockState(p.below()).isFaceSturdy(level, p.below(), Direction.UP)
					? Blocks.COBBLESTONE.defaultBlockState() : Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
			});
			spokes.add(spoke);
		}
		// (every gate's portcullis and doors broken off)
		for (int g = 0; g < plan.gateCount(); g++) {
			for (boolean doors : new boolean[] {false, true}) {
				int[] leaf = plan.gateLeaf(g, doors);
				for (int i = 0; i < leaf.length; i += 3) {
					BlockPos p = new BlockPos(leaf[i], leaf[i + 1], leaf[i + 2]);
					if (Loaded.made(level, p) && !level.getBlockState(p).isAir()) {
						level.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
					}
				}
			}
		}
		// (a ruin holds no land)
		Factions.update(server, city.id(), f -> f.withClaims(List.of()));
		int band = -1;
		if (level.getDifficulty() != Difficulty.PEACEFUL) {
			if (random.nextBoolean()) {
				Faction camp = band(level, city, plan);
				band = camp == null ? -1 : camp.id();
			}
			if (band < 0) {
				rise(level, plan);
			}
		}
		Ruin r = new Ruin(city.id(), level.getDifficulty() == Difficulty.PEACEFUL ? CLEARED : HELD, band, level.getGameTime(), broken, spokes, plan.gateCount());
		put(server, r);
		JaymosKingdoms.LOGGER.info("The walled city of {} fell into ruin: {} breaches, {} moved in", city.name(), spokes.size(),
			band >= 0 ? "a band of outlaws" : r.phase() == HELD ? "its dead" : "nobody");
	}

	/** A band of outlaws takes the fallen city's old seat as its camp: the chief in the throne room, the old stores theirs. */
	private static @Nullable Faction band(ServerLevel level, Faction city, CityWallPlan plan) {
		MinecraftServer server = level.getServer();
		RandomSource random = level.getRandom();
		Castle.Keep old = Factions.keep(server, city.id());
		BlockPos seat = city.seat();
		Faction camp = Faction.create(Factions.nextId(server), FactionType.BARBARIAN, IllagerSites.name(server, "bandits", random),
			DyeColor.values()[random.nextInt(DyeColor.values().length)], seat, KingdomEvents.claim(server, seat, GrimSites.CAMP_CLAIM));
		Factions.put(server, camp);
		int id = camp.id();
		Castle.Keep keep = old != null ? old : new Castle.Keep(seat, seat, seat, seat, List.of());
		Factions.putKeep(server, id, keep);
		long now = level.getGameTime();
		Direction gate = Direction.getApproximateNearest(keep.gate().getX() - keep.hall().getX(), 0, keep.gate().getZ() - keep.hall().getZ());
		Camps.putData(server, id, new Camps.CampData(seat, gate, now, now, Production.day(server), -1L, List.of(), 0L, Map.of(), IllagerSites.BANDIT, 0, 0));
		// (a hold in an old ruin, as a camp in a Grim ruin is: when it's cleared, nothing of the city rots with it)
		Holds.update(server, id, h -> h.withGrim(JaymosKingdoms.id("fallen_city").toString(), List.of()));
		if (!city.holdings().storage().isEmpty()) {
			Storage.register(server, id, city.holdings().storage(), city.holdings().depot().orElse(city.holdings().storage().getFirst()));
		}
		Camps.takeSides(server, id, IllagerSites.BANDIT);
		Faction crowned = KingdomEvents.crown(level, Factions.get(server, id));
		if (crowned.leader().isPresent() && level.getEntity(crowned.leader().get()) instanceof Folk chief) {
			chief.snapTo(keep.throne().getX() + 0.5, keep.throne().getY(), keep.throne().getZ() + 0.5, random.nextFloat() * 360.0F, 0.0F);
			chief.setHomeTo(keep.throne(), Camps.CHIEF_HOME_RADIUS);
			IllagerSites.dress(chief, id, true);
		}
		// (its bandits through the streets: the hall, the old gate of the keep, and spots about the town)
		List<BlockPos> spots = new ArrayList<>(List.of(keep.hall(), keep.gate()));
		for (int i = 0; i < BANDITS; i++) {
			BlockPos spot = i < spots.size() ? spots.get(i) : inside(level, plan, random);
			if (spot == null) {
				continue;
			}
			Folk bandit = KingdomEvents.spawn(level, Factions.get(server, id), Folk.BARBARIAN);
			if (bandit != null) {
				BlockPos at = Construction.standable(level, spot, 4);
				bandit.snapTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, random.nextFloat() * 360.0F, 0.0F);
				bandit.setHomeTo(at, GrimSites.RAIDER_ROAM);
				IllagerSites.dress(bandit, id, true);
				McaCompat.handOver(level, bandit);
			}
		}
		Camps.stock(level, Factions.get(server, id));
		return Factions.get(server, id);
	}

	/** The city's dead rise through its streets, each kept near where it rose. */
	private static void rise(ServerLevel level, CityWallPlan plan) {
		RandomSource random = level.getRandom();
		for (int i = 0; i < DEAD; i++) {
			BlockPos spot = inside(level, plan, random);
			if (spot == null) {
				continue;
			}
			EntityType<? extends Mob> type = i % 3 == 2 ? com.jaymoskingdoms.graveyard.init.TGEntities.GHOUL.get()
				: com.jaymoskingdoms.graveyard.init.TGEntities.REVENANT.get();
			Mob dead = type.spawn(level, spot, EntitySpawnReason.STRUCTURE);
			if (dead != null) {
				// (the city's shade keeps them: they don't burn in the sun, so the city isn't cleared by a sunny day)
				if (dead instanceof com.jaymoskingdoms.graveyard.entities.HostileGraveyardEntity g) {
					g.setCanBurnInSunlight(false);
				}
				dead.setPersistenceRequired();
				dead.addTag(DEAD_TAG);
				dead.setHomeTo(spot, DEAD_ROAM);
			}
		}
	}

	/** A random spot to stand on inside the wall, in loaded land, or null. */
	private static @Nullable BlockPos inside(ServerLevel level, CityWallPlan plan, RandomSource random) {
		for (int tries = 0; tries < 12; tries++) {
			int spoke = random.nextInt(CityWallPlan.SPOKES);
			double[] xz = plan.out(spoke, -4.0 - random.nextDouble() * Math.max(1.0, plan.radius(CityWallPlan.angle(spoke)) - 8.0));
			BlockPos column = BlockPos.containing(xz[0], 0, xz[1]);
			if (!Loaded.made(level, column)) {
				continue;
			}
			BlockPos top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column);
			if (level.getFluidState(top).isEmpty() && level.getFluidState(top.below()).isEmpty() && level.getBlockState(top.above()).isAir()) {
				return top;
			}
		}
		return null;
	}

	// ---- held, cleared, resettled ------------------------------------------------------------------------------------------

	private static void step(ServerLevel level, Ruin r, Faction city, CityWallPlan plan) {
		MinecraftServer server = level.getServer();
		long now = level.getGameTime();
		int reach = reach(plan);
		if (!Loaded.made(level, plan.cx - reach, plan.cz - reach, plan.cx + reach, plan.cz + reach)) {
			// (its dead may be in land not loaded: wait till the whole city is)
			return;
		}
		if (r.phase() == HELD) {
			if (r.band() >= 0) {
				Faction camp = Factions.get(server, r.band());
				Camps.CampData data = Camps.data(server, r.band());
				if (camp == null || camp.fallen() || data == null || data.clearedAt() >= 0) {
					put(server, r.at(CLEARED, now));
					return;
				}
			} else if (deadLeft(level, plan) == 0) {
				put(server, r.at(CLEARED, now));
				return;
			}
			if (now - r.since() < (long) HELD_DAYS * Camps.DAY_TICKS || !unseen(level, plan)) {
				return;
			}
			// (nobody's cleared it in all that time: the heirs drive them out themselves, out of anyone's sight)
			Faction heirs = heirs(server, city.seat());
			if (heirs == null) {
				return;
			}
			driveOut(level, r, plan);
			resettle(level, r, city, plan, heirs);
			return;
		}
		if (r.phase() == CLEARED && unseen(level, plan)) {
			Faction heirs = heirs(server, city.seat());
			if (heirs != null) {
				driveOut(level, r, plan);
				resettle(level, r, city, plan, heirs);
			}
		}
	}

	/** How far out from the wall's middle the city reaches, its dead's roam about it included. */
	private static int reach(CityWallPlan plan) {
		double most = 0.0;
		for (int k = 0; k < CityWallPlan.SPOKES; k += 10) {
			most = Math.max(most, plan.radius(CityWallPlan.angle(k)));
		}
		return (int)Math.ceil(most + CityWallPlan.BANK_OUT + DEAD_ROAM);
	}

	/** How many of the city's dead are still inside its wall (or about it). */
	private static int deadLeft(ServerLevel level, CityWallPlan plan) {
		double reach = reach(plan);
		AABB box = new AABB(plan.cx - reach, level.getMinY(), plan.cz - reach, plan.cx + reach, level.getMaxY(), plan.cz + reach);
		return level.getEntitiesOfClass(Mob.class, box, m -> m.isAlive() && m.entityTags().contains(DEAD_TAG)
			&& plan.offset(m.getBlockX(), m.getBlockZ()) < CityWallPlan.BANK_OUT + DEAD_ROAM).size();
	}

	/** Whoever still holds the city gone: the band's camp broken up and its people scattered, the dead laid to rest. */
	private static void driveOut(ServerLevel level, Ruin r, CityWallPlan plan) {
		MinecraftServer server = level.getServer();
		if (r.band() >= 0) {
			Faction camp = Factions.get(server, r.band());
			if (camp != null && !camp.fallen()) {
				Factions.update(server, camp.id(), f -> f.withFallen(true).withClaims(List.of())
					.withHoldings(f.holdings().withRoster(Map.of()).withVacancies(Map.of())));
				for (java.util.UUID id : camp.members().keySet()) {
					if (level.getEntity(id) instanceof Mob m) {
						m.discard();
					}
				}
				camp.leader().ifPresent(id -> {
					if (level.getEntity(id) instanceof Mob m) {
						m.discard();
					}
				});
			}
		}
		double reach = reach(plan);
		AABB box = new AABB(plan.cx - reach, level.getMinY(), plan.cz - reach, plan.cx + reach, level.getMaxY(), plan.cz + reach);
		for (Mob m : level.getEntitiesOfClass(Mob.class, box, m -> m.entityTags().contains(DEAD_TAG))) {
			m.discard();
		}
	}

	/** The nearest standing kingdom within {@link GrimSites#RANGE} of {@code at}, or null. */
	private static @Nullable Faction heirs(MinecraftServer server, BlockPos at) {
		Faction best = null;
		double bestD = GrimSites.RANGE * GrimSites.RANGE;
		for (Faction f : Factions.all(server)) {
			if (f.fallen() || f.type() != FactionType.KINGDOM) {
				continue;
			}
			double d = Raids.horizontal(f.seat(), at);
			if (d <= bestD) {
				best = f;
				bestD = d;
			}
		}
		return best;
	}

	/** {@code heirs} take the city as a fiefdom in the old keep; its builders mend the breaches and hang the gates again. */
	private static void resettle(ServerLevel level, Ruin r, Faction city, CityWallPlan plan, Faction heirs) {
		MinecraftServer server = level.getServer();
		RandomSource random = level.getRandom();
		Castle.Keep old = Factions.keep(server, city.id());
		BlockPos seat = city.seat();
		if (r.band() >= 0 && Factions.get(server, r.band()) != null) {
			// (the band's old land given up, cleared or driven out: the fief's now)
			Factions.update(server, r.band(), f -> f.withClaims(List.of()));
		}
		Faction fief = Faction.create(Factions.nextId(server), FactionType.FIEFDOM, Names.kingdom(server, random), heirs.color(), seat,
			KingdomEvents.claim(server, seat, GrimSites.FIEF_CLAIM));
		Factions.put(server, fief);
		int id = fief.id();
		Relations.vassalize(server, id, heirs.id());
		Wars.syncRelations(server);
		Castle.Keep keep = old != null ? old : new Castle.Keep(seat, seat, seat, seat, List.of());
		Factions.putKeep(server, id, keep);
		if (!city.holdings().storage().isEmpty()) {
			Storage.register(server, id, city.holdings().storage(), city.holdings().depot().orElse(city.holdings().storage().getFirst()));
		}
		KingdomEvents.crown(level, Factions.get(server, id));
		for (int i = 0; i < GrimSites.FIEF_GUARDS; i++) {
			KingdomEvents.spawn(level, Factions.get(server, id), Folk.GUARD);
		}
		for (int i = 0; i < keep.posts().size(); i++) {
			KingdomEvents.spawnArcher(level, Factions.get(server, id));
		}
		if (Builders.crewCount(Factions.get(server, id)) == 0) {
			Builders.spawnCrew(level, Factions.get(server, id));
		}
		Faction now = Factions.get(server, id);
		if (now != null && CityGates.wall(level, now) != null) {
			Map<Long, BlockState> broken = new HashMap<>();
			r.broken().forEach((k, v) -> {
				try {
					broken.put(Long.parseLong(k), v);
				} catch (NumberFormatException ex) {
					// (a bad line in the books: skipped)
				}
			});
			List<Integer> gates = new ArrayList<>();
			for (int g = 0; g < Math.min(r.gates(), plan.gateCount()); g++) {
				CityGates.broken(level, now, g);
				gates.add(g);
			}
			CityMending.after(level, now, plan, r.spokes().isEmpty() ? 0 : r.spokes().getFirst(), broken, gates);
		}
		put(server, r.at(RESETTLED, level.getGameTime()));
		KingdomEvents.announce(server, Component.translatable("message.jaymoskingdoms.fallen_city.resettled", city.name(), heirs.name(), fief.name())
			.withStyle(ChatFormatting.GOLD));
		JaymosKingdoms.LOGGER.info("{} resettled the fallen city of {} as the fiefdom of {}", heirs.name(), city.name(), fief.name());
	}
}

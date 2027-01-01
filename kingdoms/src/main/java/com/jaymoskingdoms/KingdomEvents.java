package com.jaymoskingdoms;

import com.jaymoskingdoms.player.faith.PatronChampions;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.village.poi.PoiManager;
import net.minecraft.world.entity.ai.village.poi.PoiTypes;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.phys.AABB;
import org.jspecify.annotations.Nullable;

/**
 * How factions come to be and what moves them: a village's bell becomes a capital the first time someone comes near
 * ({@link #FOUND_RANGE}) if no other capital is close ({@link #CAPITAL_SPACING}), with a king, guards, a banner, a
 * storehouse and land around it, its seat and storehouse in the village's own buildings ({@link Seats}); otherwise it
 * becomes a village ({@link Villages}). Only a bell inside a village the world generated founds anything. Deaths shift reputation and
 * standing, and leave places to fill; a fallen ruler's realm meets one of three fates (a successor, vassalage to the
 * victor's kingdom as a fiefdom, or ruin); crossing into a faction's land announces it. Also drives the other
 * systems' ticks (storehouses, production, hiring, villages).
 */
public final class KingdomEvents {
	/** A bell this close to a player becomes a capital, if no realm's seat is within {@code CAPITAL_SPACING}; else a village. */
	public static final int FOUND_RANGE = 48, CAPITAL_SPACING = 320;
	/** A bell this close to any faction's seat is part of that settlement (a town with several bells), not a new one. */
	public static final int TOWN_RADIUS = 64;
	/** Land claimed around a new capital: a square this many chunks out each way. */
	static final int CLAIM_RADIUS = 6;
	/** Land claimed round a castle raised beside a new capital's town (chunks out each way: The Lost Castle is 116 across). */
	static final int CASTLE_CLAIM = 4;
	/** Guards on foot (two in the hall, the rest at the gate and about the town); an archer on every post. */
	static final int GUARDS = 8;
	/** Reputation changes. */
	static final int REP_KILL_GUARD = -40, REP_KILL_BUILDER = -30, REP_KILL_KING = -400, REP_KILL_LORD = -250, REP_KILL_KING_RIVALS = 60,
		REP_KILL_MONSTER = 2;
	/** Standing a member earns for a monster killed on their faction's land. */
	static final int STANDING_KILL_MONSTER = 3;
	/** A successor takes the throne this long after the ruler falls (game ticks: one day). */
	static final long SUCCESSION_TICKS = 24000L;
	/** When a realm falls to ruin, its folk this close to the one who died scatter. */
	static final double RUIN_SCATTER = 96.0;

	/** A bell found outside any village is looked at again only after this long (ticks). */
	static final long NOT_VILLAGE_TICKS = 6000L;
	/** A village is founded only when it's loaded this far round its bell (its buildings further out aren't considered). */
	static final int LOAD_REACH = 112;

	/** Per player: the faction whose land they were last in (for the "entering" message). */
	private static final Map<UUID, Integer> WHERE = new HashMap<>();
	/** Bells outside any village (packed position → game time to look again). */
	private static final Map<Long, Long> NOT_VILLAGE = new HashMap<>();

	private KingdomEvents() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(KingdomEvents::tick);
		ServerLifecycleEvents.SERVER_STARTED.register(Factions::migrate);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			WHERE.clear();
			NOT_VILLAGE.clear();
			Economy.clear();
			Storehouse.clear();
		});
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, baseDamage, damage, blocked) -> Economy.hurt(entity, source.getEntity()));
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (!(entity.level() instanceof ServerLevel level)) {
				return;
			}
			ServerPlayer player = source.getEntity() instanceof ServerPlayer p ? p : null;
			// a monster cut down on a faction's land: they're grateful (members earn standing too)
			// (0.7.518) a patron champion and its adds earn no thanks
			if (entity instanceof Enemy && player != null && !PatronChampions.outsideTown(entity)) {
				Faction faction = Factions.at(level.getServer(), level, entity.blockPosition());
				if (faction != null) {
					Reputation.change(player, faction, REP_KILL_MONSTER);
					Faction.Member member = faction.member(player.getUUID());
					if (member != null) {
						standing(level.getServer(), player, faction, member.standing() + STANDING_KILL_MONSTER);
					}
				}
			}
			if (entity instanceof Villager villager) {
				Villages.villagerDied(level, villager, player);
			}
		});
	}

	private static void tick(MinecraftServer server) {
		ServerLevel overworld = server.overworld();
		long now = overworld.getGameTime();
		if (now % 100 == 0) {
			for (ServerPlayer player : server.getPlayerList().getPlayers()) {
				if (player.level() == overworld && !player.isSpectator()) {
					tryFound(overworld, player);
				}
			}
			for (Faction faction : Factions.all(server)) {
				if (faction.successionAt() >= 0 && now >= faction.successionAt() && !faction.fallen()) {
					// (0.7.519) the realm's custom decides who: an election, a moot, a regent for a child heir
					Elections.Choice choice = Elections.choose(overworld, faction);
					Faction crowned = crown(overworld, faction.withSuccessionAt(-1L), choice.villager());
					PathfinderMob heir = crowned == null ? null : Rulers.of(overworld, crowned);
					// (0.7.225) a player wears the crown: a steward, in their name
					java.util.UUID sovereign = crowned == null ? null : Crowns.sovereign(server, crowned);
					if (sovereign != null) {
						if (heir != null) {
							announce(server, Component.translatable("message.jaymoskingdoms.crown.new_steward", heir.getDisplayName(), faction.name())
								.withStyle(ChatFormatting.GOLD));
						}
						continue;
					}
					if (Elections.crowned(overworld, crowned, choice)) {
						continue;
					}
					// (0.7.171) a new queen (or lady), if the heir's a woman
					announce(server, Component.translatable(Rulers.her(faction.type() == FactionType.FIEFDOM ? "message.jaymoskingdoms.succession.lord"
						: "message.jaymoskingdoms.succession", heir != null && McaCompat.female(heir)), faction.name()).withStyle(ChatFormatting.GOLD));
					// (0.7.138) one of its own people, by name
					if (heir != null && !(heir instanceof Folk)) {
						announce(server, Component.translatable("message.jaymoskingdoms.succession.villager", heir.getDisplayName(), faction.name())
							.withStyle(ChatFormatting.GOLD));
					}
				}
			}
			Storehouse.tick(server);
		}
		Production.tick(server);
		Economy.tick(server);
		Villages.tick(server);
		if (now % 20 == 0) {
			for (ServerPlayer player : server.getPlayerList().getPlayers()) {
				Faction here = Factions.at(server, player.level(), player.blockPosition());
				int id = here == null ? -1 : here.id();
				Integer was = WHERE.put(player.getUUID(), id);
				if (was != null && was != id && here != null) {
					Component rep = Component.translatable("reputation.jaymoskingdoms." + Reputation.word(Reputation.get(player, here.id())));
					// ((0.7.475) a greenskin camp by its tier: "Entering Skullmaw, Horde town")
					String tier = Hordes.tierKey(server, here);
					net.minecraft.network.chat.MutableComponent illager = IllagerHolds.campEntering(server, player, here, rep);
					player.sendOverlayMessage((illager != null ? illager : tier != null
						? Component.translatable("message.jaymoskingdoms.entering_camp", here.name(), Component.translatable(tier), rep)
						: Component.translatable("message.jaymoskingdoms.entering", here.name(), rep))
						.withStyle(here.color().getTextColor() == 0 ? ChatFormatting.WHITE : ChatFormatting.GOLD));
				}
			}
		}
	}

	/**
	 * A village's bell near {@code player} that belongs to no settlement yet becomes a capital, or (near another capital) a
	 * village; but only a bell inside a village the world generated (0.5): anywhere else it founds nothing. While the
	 * village's pieces can't all be read yet (chunks not loaded), it waits.
	 */
	private static void tryFound(ServerLevel level, ServerPlayer player) {
		// the bell search reads POI data off disk for any chunk not loaded yet (a player just spawned or teleported): wait
		// till the land round them is in, the next check a few seconds on tries again
		if (!Loaded.poiReady(level, player.blockPosition(), FOUND_RANGE)) {
			return;
		}
		Optional<BlockPos> bell = level.getPoiManager().findClosest(holder -> holder.is(PoiTypes.MEETING), player.blockPosition(), FOUND_RANGE,
			PoiManager.Occupancy.ANY);
		MinecraftServer server = level.getServer();
		if (bell.isEmpty() || Factions.near(server, bell.get(), TOWN_RADIUS) != null) {
			return;
		}
		long now = level.getGameTime();
		long key = bell.get().asLong();
		if (NOT_VILLAGE.getOrDefault(key, Long.MIN_VALUE) > now) {
			return;
		}
		Seats.Found village = Seats.structureAt(level, bell.get(), SeatCompounds::settled);
		if (village.status() == Seats.Status.UNREADY) {
			return;
		}
		if (village.status() == Seats.Status.NONE || village.start() == null) {
			NOT_VILLAGE.put(key, now + NOT_VILLAGE_TICKS);
			return;
		}
		// (the village must be loaded round the bell to choose its buildings: a great town's far end may be left out)
		BoundingBox area = village.start().getBoundingBox();
		BlockPos b = bell.get();
		if (!Loaded.made(level, Math.max(area.minX(), b.getX() - LOAD_REACH), Math.max(area.minZ(), b.getZ() - LOAD_REACH),
			Math.min(area.maxX(), b.getX() + LOAD_REACH), Math.min(area.maxZ(), b.getZ() + LOAD_REACH))) {
			return;
		}
		Faction founded;
		// (0.7.598) only an Epic town becomes a capital; any other mod's village is a village, allied to the nearest kingdom
		// (on a small island an Epic town is a village too, and every village there free: Isles)
		if (SeatCompounds.is(village.id())) {
			// a seat compound: a kingdom in its castle far from any realm, else a fiefdom of the kingdom near, or a village ({@link SeatCompounds#found})
			founded = SeatCompounds.found(level, bell.get(), village.start());
		} else if (Seats.epic(village.id()) && Factions.realmNear(server, bell.get(), CAPITAL_SPACING) == null && !Isles.small(level, bell.get())) {
			if (!Loaded.startsRead(level, b, StoryGround.CITADEL_RADIUS)) {
				// (its castle's site is looked for among the buildings there: the next check finds them read)
				return;
			}
			founded = foundIn(level, bell.get(), village.start());
			// (walled-city pick c4) now and then a walled capital is a free city instead
			FreeCities.consider(level, founded);
			if (founded == null) {
				// no building there fit for a king: no lone castle either, so the town is left and a kingdom is looked for further out
				NOT_VILLAGE.put(key, now + NOT_VILLAGE_TICKS);
				EpicTowns.seek(level, bell.get());
			}
		} else if (HearthVillages.is(village.id())) {
			// a Hearthstead village: allied to the nearest kingdom, or (walled) its fief; its lots our buildings ({@link HearthVillages#found})
			founded = HearthVillages.found(level, bell.get(), village.start(), village.id());
		} else {
			founded = Villages.found(level, bell.get());
			Villages.ally(server, founded);
		}
		// (0.7.521) one of ChoiceTheorem's villages is a haven (Havens#ctov)
		if (founded != null && village.id().startsWith(Havens.CTOV)) {
			Havens.ctov(level, founded);
		}
		// (village mods patch 7) a Tidal Towns raft is the Tideborn's, moored to the sea's trade (TidalTowns)
		if (founded != null && village.id().equals(TidalTowns.ID)) {
			TidalTowns.found(level, founded);
		}
	}

	/** The chunks within {@code radius} of {@code center} that no standing faction holds (packed). */
	static List<Long> claim(MinecraftServer server, BlockPos center, int radius) {
		List<Long> claims = new ArrayList<>();
		ChunkPos middle = ChunkPos.containing(center);
		// (0.7.490) every claim held, gathered once, so each chunk is one lookup rather than a search of every faction's land
		java.util.Set<Long> taken = new java.util.HashSet<>();
		int band = Stacked.band(server, center.getY());
		for (Faction other : Factions.all(server)) {
			// (a sky kingdom and the realm under it each hold their own band of the same chunks)
			if (!other.fallen() && Stacked.band(server, other.seat().getY()) == band) {
				taken.addAll(other.claims());
			}
		}
		for (int dx = -radius; dx <= radius; dx++) {
			for (int dz = -radius; dz <= radius; dz++) {
				long chunk = new ChunkPos(middle.x() + dx, middle.z() + dz).pack();
				if (!taken.contains(chunk)) {
					claims.add(chunk);
				}
			}
		}
		return claims;
	}

	/**
	 * A kingdom where no village stands: an Epic town is raised there for it ({@link EpicTowns}), and if none will do, the
	 * nearest one further out is looked for, a try at a time ({@link EpicTowns#foundFar}). Never a lone castle: null if
	 * none stands ready yet or one is still being looked for in the background (asked again later), when
	 * {@link EpicTowns#farLeft} says if there is any left to look at: null alone never means there is none. While
	 * the town there is still being laid out ({@link EpicTowns#laying}) no further one is looked for.
	 */
	static @Nullable Faction foundTown(ServerLevel level, BlockPos at) {
		Faction town = EpicTowns.found(level, at);
		return town != null || EpicTowns.laying(at) ? town : EpicTowns.foundFar(level, at);
	}

	/** A new kingdom at {@code capital}: named, coloured, its land claimed, its banner raised, its king and guards. */
	static Faction found(ServerLevel level, BlockPos capital) {
		return found(level, capital, null);
	}

	/**
	 * (with {@code kind}, its seat is that kind of castle, built beside the village as before 0.5; without, it takes the
	 * village's own buildings if {@code capital} is in a village, else a castle of a random kind: operators only)
	 */
	public static Faction found(ServerLevel level, BlockPos capital, Castle.@Nullable Kind kind) {
		// a cleared lost castle claimed with a crown: its hall the throne room (LostCastles)
		StructureStart lost = kind == null ? LostCastles.claimable(level, capital) : null;
		if (lost != null) {
			LostCastles.settle(level, lost);
			Faction k = foundIn(level, capital, lost);
			if (k != null) {
				LostCastles.crowned(level, lost);
				return k;
			}
		}
		// a laid fen manor claimed with its deed: the house the seat (HauntedManors)
		StructureStart manor = kind == null ? HauntedManors.claimable(level, capital) : null;
		if (manor != null) {
			Faction k = foundIn(level, capital, manor);
			if (k != null) {
				HauntedManors.crowned(level, manor);
				return k;
			}
		}
		Seats.Found village = Seats.structureAt(level, capital, Seats::village);
		StructureStart start = village.status() == Seats.Status.FOUND ? village.start() : null;
		if (kind == null && start != null) {
			Faction k = foundIn(level, capital, start);
			if (k != null) {
				return k;
			}
		}
		MinecraftServer server = level.getServer();
		Faction kingdom = create(level, capital);
		// the keep, beside the village, its gate toward the bell
		Castle.Keep keep = Castle.build(level, kingdom, capital, kind);
		Factions.putKeep(server, kingdom.id(), keep);
		kingdom = man(level, kingdom, keep);
		// its storehouse (and its builders), its farm and farmer
		Storehouse.build(level, Factions.get(server, kingdom.id()));
		settle(level, Factions.get(server, kingdom.id()), start, capital);
		JaymosKingdoms.LOGGER.info("Kingdom of {} founded at {}; its keep's throne at {}, panic room at {}", kingdom.name(), capital, keep.throne(),
			keep.cellar());
		return Factions.get(server, kingdom.id());
	}

	/**
	 * A new kingdom at {@code bell} in its village's own buildings (0.5): its church (or largest house) is the seat, with
	 * a throne, a panic room and archers on the roofs round it ({@link Seats#keep}); another building is the storehouse
	 * ({@link Storehouse#adopt}; open ground if none will do). Both are kept from the builders ({@link Holds}), who grow
	 * the town from there. Null (and nothing founded) if no building in the village has a floor under a roof.
	 * <p>
	 * Since Andy's castle picks (2026-12-19), a real castle is raised beside the town for the seat instead
	 * ({@link GrandSeats#beside}: picked by the land, sized to the town), unless the town has one at its heart already (a
	 * castle town, {@link SeatCompounds}); the town's buildings stay as they are (its church a church), and its largest
	 * other than a church becomes the storehouse. Only where no castle will stand does the largest building take the seat.
	 */
	static @Nullable Faction foundIn(ServerLevel level, BlockPos bell, StructureStart village) {
		MinecraftServer server = level.getServer();
		// (0.5.1: the largest building is the king's, a church no more than any other)
		List<Seats.Building> buildings = Seats.buildings(village);
		Seats.Pick pick = Seats.pick(level, buildings, bell, false);
		if (pick == null) {
			JaymosKingdoms.LOGGER.info("The village at {} has no building fit for a seat", bell);
			return null;
		}
		Faction kingdom = create(level, bell);
		// (a castle town, a wild lost castle or a fen manor a player claims, a high citadel, a crown castle, a capital cut from a map: the castle, house or citadel there is the seat)
		boolean castleTown = village.getPieces().stream().anyMatch(p -> p instanceof SeatCompounds.Clean || p instanceof SeatCompounds.BookCastle)
			|| HauntedManors.manor(village) || HighCitadels.is(village) || CrownCastles.is(village) || MapBuilds.seat(village) != null;
		Castle.Keep keep = castleTown ? null : GrandSeats.beside(level, kingdom, bell, village.getBoundingBox());
		Seats.Room store = pick.store();
		String seatName;
		boolean raised = keep != null;
		if (raised) {
			// the town's own buildings all stay its own: the storehouse in its largest that isn't a church
			Seats.Pick plain = Seats.pick(level, buildings.stream().filter(b -> !b.church()).toList(), bell, false);
			store = plain != null ? plain.seat() : null;
			seatName = "castle beside it";
			// (the castle may stand past the town's own land: the land round it is the realm's too)
			List<Long> more = claim(server, keep.hall(), CASTLE_CLAIM);
			Factions.update(server, kingdom.id(), x -> {
				java.util.Set<Long> claims = new java.util.LinkedHashSet<>(x.claims());
				claims.addAll(more);
				return x.withClaims(List.copyOf(claims));
			});
			Faction claimed = Factions.get(server, kingdom.id());
			if (claimed != null) {
				kingdom = claimed;
			}
		} else {
			keep = Seats.keep(level, kingdom, pick.seat(), bell, true, true);
			Holds.guard(server, kingdom.id(), pick.seat().box());
			seatName = pick.seat().name();
		}
		Factions.putKeep(server, kingdom.id(), keep);
		kingdom = man(level, kingdom, keep);
		Faction stored = Factions.get(server, kingdom.id());
		BlockPos depot = store != null ? Storehouse.adopt(level, stored, store, null) : null;
		if (depot == null && !raised) {
			depot = Storehouse.adopt(level, stored, pick.seat(), keep.throne());
		}
		if (depot == null) {
			Storehouse.build(level, stored);
		}
		settle(level, Factions.get(server, kingdom.id()), village, bell);
		JaymosKingdoms.LOGGER.info("Kingdom of {} founded at {} in its village's {} (throne {}, panic room {}, {} archers' posts)", kingdom.name(), bell,
			seatName, keep.throne(), keep.cellar(), keep.posts().size());
		return Factions.get(server, kingdom.id());
	}

	/**
	 * (0.5.1) A new kingdom's farmer: he keeps the village's farm nearest the bell (a crop field first, else an animal
	 * pen), kept from the builders ({@link Holds}); with none, the builders put up a farm in the village's style there and
	 * then. Without a farm at all (nowhere to put one) there's no farmer yet: one is taken on when a farm goes up.
	 */
	static void settle(ServerLevel level, @Nullable Faction kingdom, @Nullable StructureStart village, BlockPos bell) {
		if (kingdom == null) {
			return;
		}
		MinecraftServer server = level.getServer();
		List<BoundingBox> farms = village == null ? List.of() : Seats.farms(village, bell);
		if (!farms.isEmpty()) {
			BoundingBox b = farms.getFirst();
			Farmers.adopt(server, kingdom, new BlockPos(b.minX(), b.minY(), b.minZ()), new BlockPos(b.maxX(), b.maxY(), b.maxZ()));
			Holds.guard(server, kingdom.id(), b);
		} else {
			Works.Project p = Planner.plan(level, kingdom, true, "farm");
			Faction now = Factions.get(server, kingdom.id());
			if (p != null && now != null) {
				Construction.finishOnceMade(level, now, p);
			}
		}
		Faction now = Factions.get(server, kingdom.id());
		// (a farm just built has its farmer already: {@link Gatherers#built})
		if (now != null && Farmers.wanted(server, now) && Farmers.spawn(level, now, null) != null) {
			JaymosKingdoms.LOGGER.info("{} has its farmer at {}", now.name(), farms.isEmpty() ? "a new farm" : farms.getFirst().getCenter());
		}
	}

	/** A new kingdom's faction at {@code capital}: named, coloured, its land claimed, its banner raised. */
	static Faction create(ServerLevel level, BlockPos capital) {
		MinecraftServer server = level.getServer();
		// (a realm stands again: a later fall of every realm may raise a capital once more)
		StoryGround.noRealm = false;
		var random = level.getRandom();
		DyeColor color = DyeColor.values()[random.nextInt(DyeColor.values().length)];
		Faction kingdom = Faction.create(Factions.nextId(server), FactionType.KINGDOM, Names.kingdom(server, random), color, capital,
			claim(server, capital, CLAIM_RADIUS)).withTreasury(Treasuries.start(random));
		Factions.put(server, kingdom);
		raiseBanner(level, kingdom);
		return kingdom;
	}

	/** Its king crowned, its guards and an archer on every post of {@code keep}. Returns it as stored. */
	static Faction man(ServerLevel level, Faction kingdom, Castle.Keep keep) {
		MinecraftServer server = level.getServer();
		kingdom = crown(level, kingdom);
		for (int i = 0; i < GUARDS; i++) {
			spawn(level, kingdom, Folk.GUARD);
		}
		for (int i = 0; i < keep.posts().size(); i++) {
			spawnArcher(level, Factions.get(server, kingdom.id()));
		}
		return Factions.get(server, kingdom.id());
	}

	/** The role that leads a faction of {@code type} (-1: a village's elder is a villager, not folk). */
	public static int leaderRole(FactionType type) {
		return switch (type) {
			case KINGDOM -> Folk.KING;
			case FIEFDOM -> Folk.LORD;
			case BARBARIAN -> Folk.CHIEF;
			case VILLAGE -> -1;
		};
	}

	/**
	 * A ruler takes the seat (a new kingdom's first king, a successor, a fiefdom's lord; a village chooses an elder).
	 * Returns the faction as stored, with him in it.
	 */
	static Faction crown(ServerLevel level, Faction faction) {
		return crown(level, faction, null);
	}

	/** (0.7.519) As above, with {@code chosen} (an election's winner, a regent, a ward come of age) first if they are about and grown enough. */
	static Faction crown(ServerLevel level, Faction faction, java.util.@Nullable UUID chosen) {
		MinecraftServer server = level.getServer();
		Factions.put(server, faction);
		int role = leaderRole(faction.type());
		if (role < 0) {
			Villages.chooseElder(level, faction);
			return Factions.get(server, faction.id());
		}
		if (Rulers.inPlace(faction)) {
			// (0.7.138) with MCA, one of its own villagers (the late ruler's family first)
			Faction crowned = Rulers.crown(level, faction, role, chosen);
			if (crowned != null) {
				return crowned;
			}
		}
		Folk ruler = spawn(level, faction, role);
		return Factions.update(server, faction.id(), f -> f.withLeader(ruler == null ? Optional.empty() : Optional.of(ruler.getUUID())));
	}

	/**
	 * One of the faction's people, where they belong (and counted in its roster, if not its ruler): the ruler on his
	 * throne (or, a third of the time, hiding in the panic room below it); guards two to the throne room, three at the
	 * gate, the rest about the town. Without a keep, by the seat.
	 */
	public static @Nullable Folk spawn(ServerLevel level, Faction faction, int role) {
		var random = level.getRandom();
		Castle.Keep keep = Factions.keep(level.getServer(), faction.id());
		Folk.Role spec = Folk.role(role);
		boolean ruler = spec != null && spec.leader();
		if (role == Folk.GUARD && keep != null && Workers.inPlace(faction, role)) {
			// (0.7.138) with MCA, a realm's guards are its villagers (MCA guards) at the same posts; none of its own (not
			// a folk) is returned
			BlockPos at = guardPost(level, faction, keep);
			int radius = at.closerThan(keep.hall(), 6.0) ? 5 : at.closerThan(keep.gate(), 4.0) ? 8 : 32;
			if (McaCompat.enlist(level, faction, role, at, at, radius) != null) {
				Factions.update(level.getServer(), faction.id(), f -> f.withHoldings(f.holdings().adjust(role, 1)));
				return null;
			}
		}
		Folk folk = null;
		if (keep != null) {
			folk = JaymosKingdoms.FOLK.create(level, EntitySpawnReason.STRUCTURE);
			if (folk == null) {
				return null;
			}
			BlockPos at;
			int radius;
			if (ruler) {
				boolean hiding = random.nextInt(3) == 0;
				at = hiding ? keep.cellar() : keep.throne();
				radius = hiding ? 2 : 3;
			} else {
				at = guardPost(level, faction, keep);
				radius = at.closerThan(keep.hall(), 6.0) ? 5 : at.closerThan(keep.gate(), 4.0) ? 8 : 32;
			}
			folk.snapTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, random.nextFloat() * 360.0F, 0.0F);
			folk.setup(role, faction, at, radius);
			level.addFreshEntity(folk);
		} else {
			for (int tries = 0; tries < 12 && folk == null; tries++) {
				BlockPos at = faction.seat().offset(random.nextInt(13) - 6, 0, random.nextInt(13) - 6);
				at = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, at);
				if (!level.getBlockState(at.below()).isSolid() || !level.getFluidState(at.below()).isEmpty()) {
					continue;
				}
				folk = JaymosKingdoms.FOLK.create(level, EntitySpawnReason.STRUCTURE);
				if (folk == null) {
					return null;
				}
				folk.snapTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, random.nextFloat() * 360.0F, 0.0F);
				folk.setup(role, faction, faction.seat(), Folk.HOME_RADIUS);
				level.addFreshEntity(folk);
			}
		}
		if (folk != null && !ruler) {
			Factions.update(level.getServer(), faction.id(), f -> f.withHoldings(f.holdings().adjust(role, 1)));
		}
		return folk;
	}

	/** Where a new guard is posted: two to the throne room, three at the gate, the rest about the town (folk and MCA guards counted). */
	private static BlockPos guardPost(ServerLevel level, Faction faction, Castle.Keep keep) {
		var random = level.getRandom();
		int inside = Rulers.guards(level, faction, new AABB(keep.hall()).inflate(8.0));
		int atGate = Rulers.guards(level, faction, new AABB(keep.gate()).inflate(6.0));
		if (inside < 2) {
			return keep.hall().offset(random.nextInt(5) - 2, 0, random.nextInt(3) - 1);
		} else if (atGate < 3) {
			return keep.gate().offset(random.nextInt(5) - 2, 0, 0);
		}
		// about the town
		return level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, faction.seat().offset(random.nextInt(41) - 20, 0, random.nextInt(41) - 20));
	}

	/** An archer on one of the faction's posts (walls, towers, watchtowers) that has none, counted in its roster. */
	public static @Nullable Worker spawnArcher(ServerLevel level, @Nullable Faction faction) {
		if (faction == null) {
			return null;
		}
		Castle.Keep keep = Factions.keep(level.getServer(), faction.id());
		if (keep == null || keep.posts().isEmpty()) {
			// (a Blossom village's archer is the lookout in its watch tower)
			Worker lookout = faction.type() == FactionType.VILLAGE && BlossomVillages.blossom(level, faction) ? TowerWatch.enlist(level, faction) : null;
			if (lookout != null) {
				return lookout;
			}
			return spawn(level, faction, Folk.GUARD);
		}
		if (Workers.inPlace(faction, Folk.ARCHER)) {
			// (0.7.293) with MCA, one of its villagers takes the post (WallArchers)
			Worker w = WallArchers.enlist(level, faction, keep);
			if (w != null) {
				return w;
			}
		}
		BlockPos post = WallArchers.freePost(level, keep);
		Folk archer = JaymosKingdoms.FOLK.create(level, EntitySpawnReason.STRUCTURE);
		if (archer == null) {
			return null;
		}
		archer.snapTo(post.getX() + 0.5, post.getY(), post.getZ() + 0.5, level.getRandom().nextFloat() * 360.0F, 0.0F);
		archer.setup(Folk.ARCHER, faction, post, 1);
		level.addFreshEntity(archer);
		Factions.update(level.getServer(), faction.id(), f -> f.withHoldings(f.holdings().adjust(Folk.ARCHER, 1)));
		// with MCA, an MCA archer of its blood at the post (if WallArchers had nobody to take it)
		return McaCompat.handOver(level, archer) instanceof Worker w ? w : archer;
	}

	/** The kingdom's banner, on the ground beside the bell. */
	private static void raiseBanner(ServerLevel level, Faction kingdom) {
		Block banner = BuiltInRegistries.BLOCK.getValue(Identifier.withDefaultNamespace(kingdom.color().getName() + "_banner"));
		for (int tries = 0; tries < 10; tries++) {
			BlockPos at = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
				kingdom.seat().offset(level.getRandom().nextInt(7) - 3, 0, level.getRandom().nextInt(7) - 3));
			if (level.getBlockState(at).isAir() && level.getBlockState(at.below()).isSolid()) {
				if (banner != Blocks.AIR) {
					level.setBlock(at, banner.defaultBlockState(), Block.UPDATE_ALL);
				}
				return;
			}
		}
	}

	/**
	 * One of a faction's people died: reputation for whoever did it, and a place to fill; a realm's ruler's death
	 * decides its fate.
	 */
	/** (0.5.21) One of a faction's MCA villagers in a job died ({@link Workers#died}). */
	static void workerDied(ServerLevel level, Worker w, DamageSource source) {
		MinecraftServer server = level.getServer();
		Faction faction = Factions.get(server, w.factionId());
		ServerPlayer killer = source.getEntity() instanceof ServerPlayer p ? p : null;
		if (faction != null && (Crewmen.tagged(w.mob()) || Pirates.offRoster(w.role()))) {
			// (0.7.242) one of a ship's crew, an MCA villager: never on a roster, as the folk crews; a cove's captain is
			// its leader, and his death clears it ((0.7.296) and the same ashore: a captain waiting for his ship, a
			// harbour's shipwright, a cove's gunners and bombardiers)
			if (faction.leader().map(w.getUUID()::equals).orElse(false)) {
				if (Pirates.isCoveCaptain(w.mob())) {
					Camps.chiefSlain(level, w.mob(), faction.id(), source);
				}
				Factions.update(server, faction.id(), f -> f.withLeader(Optional.empty()));
			}
			lostHand(server, faction, w.role(), killer, false);
			return;
		}
		if (faction != null && Rulers.leaderRole(w.role()) && faction.leader().map(w.getUUID()::equals).orElse(false)) {
			// (0.7.138) a villager ruler
			if (w.role() == Folk.KING) {
				Quests.regicide(level, w.mob(), faction.id(), source);
			}
			rulerDied(level, faction, w.mob(), w.role() == Folk.LORD, killer, source);
		} else if (faction != null && w.role() >= 0 && !Rulers.leaderRole(w.role())) {
			// ((0.7.294) a caravan's villagers were never on its roster; (0.7.295) a war party's loss is undone, as its folk's)
			WarParties.soldierDied(w);
			// (0.7.439) a border clash's man was never on a roster either; and cutting one down takes a side
			boolean clash = BorderClashes.died(level, w, killer);
			lostHand(server, faction, w.role(), killer, !Caravans.isCaravanFolk(w) && !clash && !CourtWitch.is(w.mob()));
		}
	}

	/** One of {@code faction}'s people (not its leader) is dead: a place to fill, and their killer remembered. */
	private static void lostHand(MinecraftServer server, Faction faction, int role, @Nullable ServerPlayer killer, boolean rostered) {
		if (rostered) {
			Economy.lost(server, faction.id(), role);
		}
		// a camp's hatred of you changes nothing (barbarians are at war with everyone already), but (0.7.148) a barbarian
		// camp's or pirate cove's: it's what keeps an outlaw welcome there ({@link Barbarians#spares})
		if (killer != null && (faction.type() != FactionType.BARBARIAN || Barbarians.sparingCamp(server, faction.id()))) {
			Reputation.change(killer, faction, Folk.isBuilder(role) ? REP_KILL_BUILDER : REP_KILL_GUARD);
		}
	}

	/** One of {@code faction}'s people (not its leader) has left it for good: a place to fill, nobody blamed. */
	static void departed(MinecraftServer server, Faction faction, int role) {
		lostHand(server, faction, role, null, true);
	}

	static void folkDied(ServerLevel level, Folk folk, DamageSource source) {
		MinecraftServer server = level.getServer();
		Faction faction = Factions.get(server, folk.factionId());
		if (faction == null) {
			return;
		}
		ServerPlayer killer = source.getEntity() instanceof ServerPlayer p ? p : null;
		if (Corsairs.isCrew(folk) || Pirates.offRoster(folk.role()) || folk.role() == Slaves.SLAVE) {
			// (0.7.42) a ship's crew, a harbour's shipwright, a pirate captain ashore: never on a roster; a cove's captain is its
			// leader (his cove is cleared: Camps)
			if (faction.leader().isPresent() && faction.leader().get().equals(folk.getUUID())) {
				Factions.update(server, faction.id(), f -> f.withLeader(Optional.empty()));
			}
			lostHand(server, faction, folk.role(), killer, false);
			return;
		}
		if (!folk.leader()) {
			// (0.5.14) a caravan's carters and guards were never on its roster
			lostHand(server, faction, folk.role(), killer, !Caravans.isCaravanFolk(folk));
			return;
		}
		rulerDied(level, faction, folk, folk.role() == Folk.LORD, killer, source);
	}

	/**
	 * A ruler died (a folk's, or (0.7.138) a villager's on the throne): old age, murder, or the fates (a successor,
	 * vassalage to the victor, or ruin).
	 */
	private static void rulerDied(ServerLevel level, Faction faction, LivingEntity ruler, boolean lord, @Nullable ServerPlayer killer, DamageSource source) {
		MinecraftServer server = level.getServer();
		boolean wasLeader = faction.leader().isPresent() && faction.leader().get().equals(ruler.getUUID());
		// (0.7.171) a queen, or a lady
		boolean female = McaCompat.female(ruler);
		Factions.update(server, faction.id(), f -> f.withLeader(Optional.empty()));
		if (!faction.type().isRealm()) {
			// (a camp's chief: the barbarians' own business)
			return;
		}
		// (0.7.546) their body is to be brought home, stripped of its armour and buried with the rites (RoyalRemains)
		RoyalRemains.fell(ruler.getUUID(), faction.id());
		// (0.7.225) a player wears its crown: only their steward fell
		if (wasLeader && Crowns.stewardFell(level, faction)) {
			return;
		}
		if (wasLeader) {
			// (a great house's sword may be left to someone)
			HouseBlades.leave(level, faction, ruler, killer);
		}
		if (OldAge.is(source)) {
			// (0.5.54) died in his bed, of old age: the realm mourns, and his heir is crowned (no war, no fate decides it);
			// (0.7.225) a player spouse first
			if (wasLeader && Crowns.inherited(level, faction, ruler, null)) {
				return;
			}
			if (wasLeader) {
				Factions.update(server, faction.id(), f -> f.withSuccessionAt(level.getGameTime() + SUCCESSION_TICKS));
				announce(server, Component.translatable(Rulers.her(Elections.deathKey(server, faction, lord ? "message.jaymoskingdoms.old_age.lord" : "message.jaymoskingdoms.old_age.king"), female),
					faction.name()).withStyle(ChatFormatting.YELLOW));
			}
			return;
		}
		if (wasLeader && Assassins.murdered(level, faction, ruler, lord, source)) {
			// (0.5.59) murdered by an assassin's blade or poison: mourned, and his heir crowned
			Wardens.rulerFell(level, faction);
			if (!Crowns.inherited(level, faction, ruler, null)) {
				Factions.update(server, faction.id(), f -> f.withSuccessionAt(level.getGameTime() + SUCCESSION_TICKS));
			}
			return;
		}
		if (killer != null) {
			// (0.7.519) whoever slew the ruler does not stand at the election after
			Elections.killed(faction.id(), killer.getUUID());
			DeedTitles.add(killer, DeedTitles.Deed.KEEPS, 1);
			Reputation.change(killer, faction, lord ? REP_KILL_LORD : REP_KILL_KING);
			// the realm's rivals are glad of it (every other standing realm that isn't its vassal or overlord)
			for (Faction other : Factions.all(server)) {
				if (other.id() != faction.id() && other.type().isRealm() && !other.fallen() && Relations.between(other, faction) != Relation.ALLIED) {
					Reputation.change(killer, other, REP_KILL_KING_RIVALS);
				}
			}
		}
		if (!wasLeader) {
			return;
		}
		// (Andy's pick A6) slain while the town rose against them: the crown is the rising's leader's
		if (Uprisings.slain(level, faction, ruler)) {
			Wardens.rulerFell(level, faction);
			return;
		}
		// (0.7.225) slain in his own hall by a lord of his realm: the crown is theirs
		if (Crowns.usurped(level, faction, ruler, killer)) {
			Wardens.rulerFell(level, faction);
			return;
		}
		// (0.5.1) his wardens failed him
		Wardens.rulerFell(level, faction);
		announce(server, Component.translatable(Rulers.her(lord ? "message.jaymoskingdoms.lord_fallen" : "message.jaymoskingdoms.king_fallen", female), faction.name(),
			killer == null ? Component.translatable("message.jaymoskingdoms.someone") : killer.getDisplayName()).withStyle(ChatFormatting.RED));
		// a ruler killed by the other side of a war: the war decides
		if (Wars.rulerFell(level, faction, source)) {
			// (0.7.225) and a lord who did it may claim the crown
			Crowns.offerConquest(server, faction, killer);
			return;
		}
		// (0.7.225) a player spouse takes the crown, whatever else
		if (Crowns.inherited(level, faction, ruler, killer)) {
			return;
		}
		// one of three fates, at random
		Faction victor = killer == null ? null : Factions.of(server, killer.getUUID());
		// (Honor City has always an heir)
		int fate = HonorCity.is(server, faction) ? 0 : level.getRandom().nextInt(3);
		long heir = level.getGameTime() + SUCCESSION_TICKS;
		if (fate == 1 && victor != null && victor.id() != faction.id() && victor.type().isRealm() && victor.id() != faction.overlord()) {
			if (faction.overlord() >= 0) {
				Relations.set(server, faction.id(), faction.overlord(), Relation.NEUTRAL);
			}
			Relations.vassalize(server, faction.id(), victor.id());
			Factions.update(server, faction.id(), f -> f.withSuccessionAt(heir));
			announce(server, Component.translatable("message.jaymoskingdoms.fate.vassal", faction.name(), victor.name()).withStyle(ChatFormatting.GOLD));
		} else if (fate == 2) {
			Factions.update(server, faction.id(), f -> f.withFallen(true).withHoldings(f.holdings().withRoster(Map.of()).withVacancies(Map.of())));
			for (Folk other : level.getEntitiesOfClass(Folk.class, ruler.getBoundingBox().inflate(RUIN_SCATTER), f -> f.factionId() == faction.id())) {
				// with nothing left to guard, they scatter
				other.discard();
			}
			announce(server, Component.translatable("message.jaymoskingdoms.fate.ruin", faction.name()).withStyle(ChatFormatting.DARK_RED));
		} else {
			Factions.update(server, faction.id(), f -> f.withSuccessionAt(heir));
			announce(server, Component.translatable(Rulers.her(Elections.deathKey(server, faction, lord ? "message.jaymoskingdoms.fate.successor_lord" : "message.jaymoskingdoms.fate.successor"), female),
				faction.name()).withStyle(ChatFormatting.YELLOW));
		}
	}

	/** An audience with one of a faction's people (right click): what they think of you, and (its ruler) an offer to pledge. */
	static boolean audience(ServerPlayer player, Folk folk) {
		return audience(player, folk, folk.factionId());
	}

	/** (0.7.138) An audience with {@code folk}, one of {@code factionId}'s people: a folk, or a villager ruler (MCA's menu). */
	static boolean audience(ServerPlayer player, LivingEntity folk, int factionId) {
		MinecraftServer server = player.level().getServer();
		Faction faction = Factions.get(server, factionId);
		// barbarians don't hold court
		if (faction == null || faction.type() == FactionType.BARBARIAN) {
			return false;
		}
		if (Rulers.is(folk) && !Crowns.rules(server, faction, player.getUUID())) {
			// (0.7.523) an audience with the ruler keeps a promise to speak for someone
			Promises.audience(player, factionId);
		}
		// (am-warchest) a besieged seat's ruler opens its war chest to those who defend it
		if (WarChest.audience(player, folk, faction)) {
			return true;
		}
		// (0.7.519) a sovereign's own steward opens the ruler's desk (the old audience stays if their game can't show it);
		// (Andy's pick w1) and so does a lord's own ruler, for war and peace
		if (Rulers.is(folk) && (Crowns.rules(server, faction, player.getUUID()) || RulersDesk.lord(server, faction, player.getUUID()))
			&& RulersDesk.open(player, faction)) {
			return true;
		}
		int rep = Reputation.get(player, faction.id());
		Faction.Member member = faction.member(player.getUUID());
		player.sendSystemMessage(Component.translatable("message.jaymoskingdoms.audience", faction.name(),
			Component.translatable("reputation.jaymoskingdoms." + Reputation.word(rep)), rep).withStyle(ChatFormatting.GOLD));
		// (0.7.72) a fiefdom's court owns whose land it holds
		Faction overlord = faction.type() == FactionType.FIEFDOM ? Relations.overlord(server, faction) : null;
		if (overlord != null) {
			player.sendSystemMessage(Component.translatable("message.jaymoskingdoms.audience.fief", faction.name(), overlord.name())
				.withStyle(ChatFormatting.GRAY));
		}
		// (0.7.138) whose blood they are
		Heritage.Kind blood = VillagerHeritage.of(folk);
		if (blood != null) {
			player.sendSystemMessage(Component.translatable("message.jaymoskingdoms.audience.blood", folk.getDisplayName(), Purists.name(blood))
				.withStyle(ChatFormatting.GRAY));
		}
		if (member != null) {
			Rank rank = Rank.forStanding(member.standing());
			player.sendSystemMessage(Component.translatable("message.jaymoskingdoms.audience.member", Component.translatable(rank.key()), member.standing())
				.withStyle(ChatFormatting.GRAY));
		} else if (Rulers.is(folk) && faction.type().isRealm() && rep >= Reputation.WELCOME && Factions.of(server, player.getUUID()) == null) {
			String command = "/kingdom pledge " + faction.name();
			player.sendSystemMessage(Component.translatable("message.jaymoskingdoms.audience.offer").withStyle(style -> style.withColor(ChatFormatting.GREEN)
				.withUnderlined(true).withClickEvent(new ClickEvent.RunCommand(command)).withHoverEvent(new HoverEvent.ShowText(Component.literal(command)))));
		}
		if (!Rulers.is(folk) && Audiences.canAsk(folk) && member == null) {
			// (0.7.184) a guard takes you to the ruler, if your name's good enough
			String command = "/kingdom audience";
			player.sendSystemMessage(Component.translatable("message.jaymoskingdoms.audience.ask").withStyle(style -> style.withColor(ChatFormatting.GREEN)
				.withUnderlined(true).withClickEvent(new ClickEvent.RunCommand(command)).withHoverEvent(new HoverEvent.ShowText(Component.literal(command)))));
		}
		// (0.5.1) a ruler short of guards keeps to his hall, and may ask for a sworn protector
		Wardens.audience(player.level(), player, faction, folk);
		player.level().playSound(null, folk.getX(), folk.getY(), folk.getZ(), SoundEvents.VILLAGER_AMBIENT, SoundSource.NEUTRAL, 1.0F, 0.7F);
		return false;
	}

	/** Sets a member's standing (and so their rank), telling them of a promotion. */
	static void standing(MinecraftServer server, ServerPlayer player, Faction faction, int standing) {
		Faction current = Factions.get(server, faction.id());
		Faction.Member member = current == null ? null : current.member(player.getUUID());
		if (member == null) {
			return;
		}
		Rank before = Rank.forStanding(member.standing());
		Rank after = Rank.forStanding(standing);
		Factions.update(server, faction.id(), f -> f.withMember(player.getUUID(), new Faction.Member(after.ordinal(), standing)));
		if (after.ordinal() > before.ordinal()) {
			player.sendSystemMessage(Component.translatable("message.jaymoskingdoms.promoted", Component.translatable(after.key()), faction.name())
				.withStyle(ChatFormatting.GOLD));
			player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 1.0F, 0.8F);
			if (after == Rank.LORD && current.type().isRealm()) {
				// (Andy's pick A5) made a lord: the realm's leaders ask their price for backing you (RulePledges)
				RulePledges.rising(server, player, current);
			}
		}
	}

	public static void announce(MinecraftServer server, Component message) {
		// (0.7.201) not in everyone's chat: the news, brought by a pigeon or a townsman
		Post.news(server, message);
	}

	static void forget(ServerPlayer player) {
		WHERE.remove(player.getUUID());
	}
}

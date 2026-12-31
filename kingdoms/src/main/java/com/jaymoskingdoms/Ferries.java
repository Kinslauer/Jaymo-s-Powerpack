package com.jaymoskingdoms;

import com.jaymoskingdoms.money.Money;
import com.jaymoskingdoms.sailing.Crew;
import com.jaymoskingdoms.sailing.Fleet;
import com.jaymoskingdoms.sailing.Ship;
import com.jaymoskingdoms.sailing.Ships;
import com.jaymoskingdoms.seas.Offshore;
import com.jaymoskingdoms.world.animals.AnimalTowns;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BiomeTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.MapItem;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.saveddata.maps.MapDecorationTypes;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Boats out to the Tideborn isles (Andy's ocean pick-list leftovers: "a boat/chart to Tideborn island villages", his
 * answers 2026-12-09). Every shore village has a boatman: its fisherman (or, where it has none, one of its folk), who on
 * MCA's Interact page ("Buy Passage") takes a player out to the nearest island village for {@link #FARE} emeralds'
 * worth. His smack is put out off the shore with the player on her deck and lies a few seconds for anyone else to come
 * aboard ({@link #WAIT}); then she really sails for the isle, out until the land is out of sight ({@link #outOfSight});
 * then the road screen comes up ({@link Journeys}, drawn as the open sea) and at its end everyone aboard is set down in
 * the island village. The smack is gone then (stowed: nobody is near to see her go).
 * <p>
 * <b>The way back.</b> On an island the boatman is one of its Tideborn (its fisherman first, as ashore): he takes a
 * player back to the harbour they came from ({@link #HOME}, the spot they bought passage at), for the same fare. One who
 * came some other way is taken to the nearest realm's harbour.
 * <p>
 * <b>The chart</b> ({@link #CHART_ACTION}): any Tideborn ashore on the mainland sells a chart of the nearest isle for
 * {@link #CHART_COST}: a map centred on its village, with a red cross on it. Held far off it shows which way it lies.
 * <p>
 * Turning back on the road screen sets a passenger down where they bought passage, with their fare back; so does
 * leaving the game on it. Nothing hurts a passenger while the screen is up. A smack lost on the way out (sunk, or
 * gone) gives everyone their fare back where they are.
 */
public final class Ferries {
	/** What the crossing costs, either way, and the chart (emeralds' worth). */
	static final int FARE = 12, CHART_COST = 10;
	/** The chart's scale (3: 1024 blocks across). */
	static final byte CHART_SCALE = 3;
	/** {@link Crew#flag}s: lying off the shore for passengers, sailing out, hove to while the road screen is up, done (going home or lying there till nobody is near). */
	static final String WAIT_FLAG = "ferry_wait", OUT_FLAG = "ferry", SCREEN_FLAG = "ferry_screen", DONE_FLAG = "ferry_done";
	public static final String CHART_ACTION = "isle_chart";
	/** She lies off the shore this long after putting out (ticks), for others to come aboard. */
	static final int WAIT = 200;
	/**
	 * Out of sight of the land: this far from where she put out (blocks) and at least this far out ({@link Offshore#far});
	 * or this far whatever the sea; or after this long under way (ticks), whatever.
	 */
	static final double SIGHT = 192.0, SIGHT_ANYWAY = 384.0;
	static final float SIGHT_FAR = 0.2F;
	static final int SAIL_MOST = 20 * 120;
	/** The road screen goes this fast (blocks a second), at least this long and at most this long (ticks). */
	static final double SEA_SPEED = 48.0;
	static final int LEAST_TICKS = 200, MOST_TICKS = 900;
	/** A boatman is any villager within this of the sea (blocks: an ocean's biome); his village is his folk within this. */
	static final int SHORE_REACH = 64, SHORE_STEP = 16, SHORE_POINTS = 8, VILLAGE_REACH = 64;
	/** Talking passage from this near; the smack is put out within this of him. */
	static final double NEAR = 8.0;
	static final int LAUNCH_REACH = 48;
	/** Isle villages are looked for out to this many rings of their spacing (6 chunks a ring: about 6000 blocks). */
	static final int RINGS = 64;
	/** A smack with nobody aboard and no player this near is gone (blocks). */
	static final double SEEN = 96.0;
	/** Closing the far shore before the land astern dropped out of sight (an isle lying near): the screen comes up this near it (blocks). */
	static final double LANDFALL = 64.0;
	static final String[] NAMES = {"Gull", "Herring Lass", "Kittiwake", "Fair Wind", "Sea Pink", "Tern", "Old Salt", "Merry Haul"};

	static final ResourceKey<Structure> ISLE = ResourceKey.create(Registries.STRUCTURE, JaymosKingdoms.id("isle_village")),
		CROSSING_ISLE = ResourceKey.create(Registries.STRUCTURE, JaymosKingdoms.id("crossing_isle_village"));

	/** Where a player last bought passage out to the isles (ashore, by the boatman), and his village's name. */
	public record Home(BlockPos at, String name) {
		static final Codec<Home> CODEC = RecordCodecBuilder.create(i -> i.group(
				BlockPos.CODEC.fieldOf("at").forGetter(Home::at),
				Codec.STRING.optionalFieldOf("name", "").forGetter(Home::name))
			.apply(i, Home::new));
	}

	public static final AttachmentType<Home> HOME = AttachmentRegistry.create(JaymosKingdoms.id("ferry_home"),
		builder -> builder.persistent(Home.CODEC).copyOnDeath());

	/** An island village: where, and its name if it's known as a settlement yet. */
	record Isle(BlockPos at, @Nullable String name) {
	}

	/** Where a crossing goes: the spot to be set down at, what the screen calls it, and whether it's out to an isle. */
	record Dest(BlockPos at, Component place, boolean toIsle, String fromName) {
	}

	/** One smack's crossing: who's aboard and paid, where from, where to. */
	private static final class Ferry {
		final UUID ship, boatman;
		final Dest dest;
		/** Where everyone aboard is set down on turning back: ashore by the boatman. */
		final BlockPos from;
		final Vec3 putOut;
		final long launched;
		/** Paid: fare by player (0: came aboard on someone else's hire). */
		final Map<UUID, Integer> paid = new LinkedHashMap<>();
		/** On the road screen (once it's up). */
		final List<UUID> riders = new ArrayList<>();
		long sailed = -1, arrives = -1;
		int blocks;

		Ferry(UUID ship, UUID boatman, Dest dest, BlockPos from, Vec3 putOut, long launched) {
			this.ship = ship;
			this.boatman = boatman;
			this.dest = dest;
			this.from = from;
			this.putOut = putOut;
			this.launched = launched;
		}
	}

	private record Asked(int entity, boolean chart, @Nullable Dest dest, @Nullable Isle isle) {
	}

	/** By ship. Not saved: a smack out after a restart turns for home with whoever's aboard ({@link #orphan}). */
	private static final Map<UUID, Ferry> FERRIES = new HashMap<>();
	private static final Map<UUID, Asked> ASKED = new HashMap<>();
	/** Per chunk: on an island; near the sea. Per 256-block cell: the nearest isle village (empty: none within reach). */
	private static final Map<Long, Boolean> ISLAND = new HashMap<>(), SHORE = new HashMap<>();
	private static final Map<Long, Optional<Isle>> NEAREST = new HashMap<>();

	private Ferries() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(Ferries::tick);
		ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> !(entity instanceof ServerPlayer p && onScreen(p)));
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			ASKED.remove(handler.player.getUUID());
			turnBack(handler.player, false);
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			FERRIES.clear();
			ASKED.clear();
			ISLAND.clear();
			SHORE.clear();
			NEAREST.clear();
		});
	}

	static boolean is(@Nullable Crew crew) {
		return crew != null && crew.flag.startsWith(OUT_FLAG);
	}

	/** She lies hove to: waiting for passengers, with the road screen up, or done and waiting for nobody to be near. */
	static boolean hoveTo(Crew crew) {
		return WAIT_FLAG.equals(crew.flag) || SCREEN_FLAG.equals(crew.flag) || DONE_FLAG.equals(crew.flag);
	}

	/** {@code player} is on a crossing's road screen. */
	public static boolean onScreen(ServerPlayer player) {
		for (Ferry f : FERRIES.values()) {
			if (f.riders.contains(player.getUUID())) {
				return true;
			}
		}
		return false;
	}

	// ---- where -------------------------------------------------------------------------------------------------------------

	/** Whether {@code level} is the Overworld's band (where the isles are). */
	private static boolean home(ServerLevel level, BlockPos pos) {
		return level == Factions.level(level.getServer()) && Stacked.band(level.getServer(), pos.getY()) == 0;
	}

	/** Whether {@code pos} is on an island (by the ground's shape: nothing loaded), kept per chunk. */
	static boolean island(ServerLevel level, BlockPos pos) {
		return home(level, pos) && ISLAND.computeIfAbsent(pos.getX() >> 4 & 0xFFFFFFFFL | (long)(pos.getZ() >> 4) << 32,
			k -> Offshore.island(level, pos.getX(), pos.getZ()));
	}

	/** Whether {@code pos} is within {@link #SHORE_REACH} of an ocean, kept per chunk. */
	static boolean shore(ServerLevel level, BlockPos pos) {
		return home(level, pos) && SHORE.computeIfAbsent(pos.getX() >> 4 & 0xFFFFFFFFL | (long)(pos.getZ() >> 4) << 32, k -> {
			for (int r = 0; r <= SHORE_REACH; r += SHORE_STEP) {
				for (int i = 0; i < (r == 0 ? 1 : SHORE_POINTS); i++) {
					double a = i * Math.PI * 2.0 / SHORE_POINTS;
					BlockPos p = new BlockPos(pos.getX() + (int)(Math.cos(a) * r), Stacked.seaLevel(level), pos.getZ() + (int)(Math.sin(a) * r));
					if (Loaded.biome(level, p).is(BiomeTags.IS_OCEAN)) {
						return true;
					}
				}
			}
			return false;
		});
	}

	/**
	 * The nearest island village to {@code from}: a settlement already known on an island, or an isle village's start
	 * not made yet ({@link Scout}, nothing loaded). Kept per 256-block cell. Null with none within {@link #RINGS}.
	 */
	static @Nullable Isle nearestIsle(ServerLevel level, BlockPos from) {
		long cell = from.getX() >> 8 & 0xFFFFFFFFL | (long)(from.getZ() >> 8) << 32;
		Optional<Isle> kept = NEAREST.get(cell);
		if (kept == null) {
			kept = Optional.ofNullable(findIsle(level, from));
			NEAREST.put(cell, kept);
		}
		return kept.orElse(null);
	}

	private static @Nullable Isle findIsle(ServerLevel level, BlockPos from) {
		MinecraftServer server = level.getServer();
		Faction known = null;
		double knownD = Double.MAX_VALUE;
		for (Faction f : Factions.all(server)) {
			if (f.fallen() || f.type() == FactionType.BARBARIAN || !island(level, f.seat())) {
				continue;
			}
			double d = Raids.horizontal(f.seat(), from);
			if (d < knownD) {
				known = f;
				knownD = d;
			}
		}
		List<Holder<Structure>> wanted = new ArrayList<>();
		var structures = level.registryAccess().lookupOrThrow(Registries.STRUCTURE);
		structures.get(ISLE).ifPresent(wanted::add);
		structures.get(CROSSING_ISLE).ifPresent(wanted::add);
		long t0 = System.nanoTime();
		BlockPos scouted = wanted.isEmpty() ? null : Scout.nearest(level, HolderSet.direct(wanted), from, RINGS);
		JaymosKingdoms.LOGGER.info("Looked for the nearest isle village from {} in {} ms: {}", from.toShortString(), (System.nanoTime() - t0) / 1000000L,
			scouted == null ? "none" : scouted.toShortString());
		if (scouted != null && (known == null || Raids.horizontal(scouted, from) < knownD)) {
			// (a settlement already standing there is named by its own name)
			Faction there = Factions.near(server, scouted, 128.0);
			return new Isle(scouted, there != null ? there.name() : null);
		}
		return known == null ? null : new Isle(known.seat(), known.name());
	}

	/** {@code /kingdom isle}: the nearest isle village to whoever asked (where a boatman here would go), and how long the search took. */
	static int isleHere(com.mojang.brigadier.context.CommandContext<net.minecraft.commands.CommandSourceStack> context) {
		net.minecraft.commands.CommandSourceStack source = context.getSource();
		ServerLevel level = source.getLevel();
		BlockPos from = BlockPos.containing(source.getPosition());
		long t0 = System.nanoTime();
		NEAREST.remove(from.getX() >> 8 & 0xFFFFFFFFL | (long)(from.getZ() >> 8) << 32);
		Isle isle = home(level, from) ? nearestIsle(level, from) : null;
		long ms = (System.nanoTime() - t0) / 1000000L;
		if (isle == null) {
			source.sendFailure(Component.translatable("command.jaymoskingdoms.isle.none", ms));
			return 0;
		}
		int blocks = (int)Math.sqrt(Raids.horizontal(isle.at(), from));
		source.sendSuccess(() -> Component.translatable("command.jaymoskingdoms.isle.found", isle.name() != null ? isle.name() : "?",
			isle.at().getX(), isle.at().getZ(), blocks, ms, island(level, from) ? "island" : shore(level, from) ? "shore" : "inland"), false);
		return 1;
	}

	/** Where an island's boatman takes {@code player}: home to where they bought passage, or the nearest realm's harbour. */
	private static @Nullable Dest back(ServerLevel level, ServerPlayer player, BlockPos from) {
		Home home = player.getAttached(HOME);
		if (home != null) {
			Component place = home.name().isEmpty() ? Component.translatable("place.jaymoskingdoms.ferry.mainland") : Component.literal(home.name());
			return new Dest(home.at(), place, false, "");
		}
		MinecraftServer server = level.getServer();
		Faction best = null;
		BlockPos bestAt = null;
		double bestD = Double.MAX_VALUE;
		for (Faction f : Factions.all(server)) {
			if (!f.type().isRealm() || f.fallen()) {
				continue;
			}
			Navies.Harbour h = Navies.harbour(server, f.id());
			if (h == null || island(level, h.shore())) {
				continue;
			}
			double d = Raids.horizontal(h.shore(), from);
			if (d < bestD) {
				best = f;
				bestAt = h.shore();
				bestD = d;
			}
		}
		return best == null ? null : new Dest(bestAt, Component.literal(best.name()), false, "");
	}

	// ---- the boatman -------------------------------------------------------------------------------------------------------

	/**
	 * Whether {@code v} is a boatman: a grown villager ashore (not aboard anything) on an island, or by the sea on the
	 * mainland, who's his village's fisherman, or (a village with no fisherman) the one of its folk it falls to.
	 */
	static boolean boatman(LivingEntity v) {
		if (!(v instanceof Villager villager) || villager.isBaby() || !villager.isAlive() || villager.isPassenger()
			|| !(villager.level() instanceof ServerLevel level) || Ships.aboard(villager) != null) {
			return false;
		}
		BlockPos pos = villager.blockPosition();
		if (!island(level, pos) && !shore(level, pos)) {
			return false;
		}
		if (fisher(villager)) {
			return true;
		}
		// (no fisherman in his village: it falls to whichever of its grown folk comes first, always the same one)
		List<Villager> folk = level.getEntitiesOfClass(Villager.class, villager.getBoundingBox().inflate(VILLAGE_REACH),
			o -> o.isAlive() && !o.isBaby() && !o.isPassenger());
		for (Villager o : folk) {
			if (fisher(o)) {
				return false;
			}
		}
		for (Villager o : folk) {
			if (o.getUUID().compareTo(villager.getUUID()) < 0) {
				return false;
			}
		}
		return true;
	}

	private static boolean fisher(Villager v) {
		return v.getVillagerData().profession().is(VillagerProfession.FISHERMAN);
	}

	/** "Buy Passage" shows on {@code v}'s Interact page: a boatman, near enough, and no crossing of his already out at sea. */
	static boolean offers(ServerPlayer player, LivingEntity v) {
		return v.distanceTo(player) <= NEAR && boatman(v);
	}

	/** {@code player} pressed "Buy Passage" on a boatman: where he'll take them, and his price. */
	static void talk(ServerPlayer player, LivingEntity v) {
		if (!offers(player, v) || !(player.level() instanceof ServerLevel level)) {
			return;
		}
		if (!level.getEntitiesOfClass(net.minecraft.world.entity.Mob.class, v.getBoundingBox().inflate(32),
			a -> AnimalTowns.animal(a).equals("hippo") && a.isInWater() && !Druids.standIn(a)
				&& !(a instanceof net.minecraft.world.entity.TamableAnimal t && t.isTame())).isEmpty()) {
			Speech.tell(level, v, player, Component.translatable("trades.jaymoskingdoms.passage"), Speech.WHITE);
		}
		Dest dest;
		if (island(level, v.blockPosition())) {
			dest = back(level, player, v.blockPosition());
		} else {
			Isle isle = nearestIsle(level, v.blockPosition());
			Faction village = Factions.around(level.getServer(), level, v.blockPosition(), 160.0);
			dest = isle == null ? null : new Dest(isle.at(), isle.name() != null ? Component.literal(isle.name())
				: Component.translatable("place.jaymoskingdoms.ferry.isle"), true, village != null ? village.name() : "");
		}
		if (dest == null) {
			Speech.tell(level, v, player, Component.translatable("talk.jaymoskingdoms.ferry.nowhere"), Speech.WHITE);
			return;
		}
		Component words = Component.translatable(dest.toIsle() ? "talk.jaymoskingdoms.ferry.ask" : "talk.jaymoskingdoms.ferry.ask.back", dest.place(), FARE);
		if (!ServerPlayNetworking.canSend(player, TalkNet.Ask.TYPE)) {
			Speech.tell(level, v, player, words, Speech.WHITE);
			return;
		}
		ASKED.put(player.getUUID(), new Asked(v.getId(), false, dest, null));
		ServerPlayNetworking.send(player, new TalkNet.Ask(v.getId(), Introductions.called(player, v), words,
			List.of(Component.translatable("talk.jaymoskingdoms.ferry.option.pay", FARE), Component.translatable("talk.jaymoskingdoms.work.close")),
			List.of(player.isCreative() || Money.canPay(player, Money.worth(FARE)), true)));
	}

	/** An answer to a boatman's or a chart seller's price; false when it wasn't one. */
	static boolean answer(ServerPlayer player, TalkNet.Answer answer) {
		Asked asked = ASKED.get(player.getUUID());
		if (asked == null || asked.entity() != answer.entityId()) {
			return false;
		}
		ASKED.remove(player.getUUID());
		if (answer.option() != 0 || !(player.level() instanceof ServerLevel level) || !(level.getEntity(answer.entityId()) instanceof LivingEntity v)) {
			return true;
		}
		if (asked.chart()) {
			if (offersChart(player, v) && asked.isle() != null && (player.isCreative() || Money.charge(player, Money.worth(CHART_COST)))) {
				chart(level, player, v, asked.isle());
			}
			return true;
		}
		if (offers(player, v) && asked.dest() != null) {
			hire(level, player, v, asked.dest());
		}
		return true;
	}

	/** {@code player} paid (or is about to): aboard his smack lying off the shore, or a new one put out. */
	private static void hire(ServerLevel level, ServerPlayer player, LivingEntity boatman, Dest dest) {
		// another passenger's hire of his still lying off the shore: aboard her too
		for (Ferry f : FERRIES.values()) {
			if (f.boatman.equals(boatman.getUUID()) && f.sailed < 0 && level.getEntity(f.ship) instanceof Ship ship && !ship.isRemoved()
				&& WAIT_FLAG.equals(ship.crew.flag)) {
				if (!player.isCreative() && !Money.charge(player, Money.worth(FARE))) {
					return;
				}
				f.paid.put(player.getUUID(), player.isCreative() ? 0 : FARE);
				board(level, player, ship);
				Introductions.learn(player, boatman);
				Speech.tell(level, boatman, player, Component.translatable("talk.jaymoskingdoms.ferry.paid"), Speech.WHITE);
				return;
			}
		}
		if (!player.isCreative() && !Money.canPay(player, Money.worth(FARE))) {
			return;
		}
		MinecraftServer server = level.getServer();
		Faction faction = Factions.around(server, level, boatman.blockPosition(), 160.0);
		if (faction == null) {
			double best = Double.MAX_VALUE;
			for (Faction f : Factions.all(server)) {
				double d = Raids.horizontal(f.seat(), boatman.blockPosition());
				if (!f.fallen() && d < best) {
					faction = f;
					best = d;
				}
			}
		}
		RandomSource random = level.getRandom();
		BlockPos water = faction == null ? null : Fleet.openSea(level, boatman.blockPosition(), LAUNCH_REACH, 8, random);
		if (water == null) {
			Speech.tell(level, boatman, player, Component.translatable("talk.jaymoskingdoms.ferry.no_water"), Speech.WHITE);
			return;
		}
		Crew crew = new Crew(Crew.Side.MERCHANT, faction.id(), "the " + NAMES[random.nextInt(NAMES.length)], water);
		crew.flag = WAIT_FLAG;
		crew.bound = new BlockPos(dest.at().getX(), water.getY(), dest.at().getZ());
		Fleet.Look look = new Fleet.Look(Blocks.SPRUCE_PLANKS, Blocks.SPRUCE_FENCE, Blocks.SPRUCE_LOG, Fleet.block("white_wool"), null);
		float yaw = (float)(Mth.atan2(dest.at().getZ() - water.getZ(), dest.at().getX() - water.getX()) * Mth.RAD_TO_DEG) - 90.0F;
		Ship ship = Corsairs.launch(level, Fleet.Rig.SMACK, look, water, Direction.fromYRot(yaw), crew, faction,
			new Corsairs.Complement(Pirates.SEA_CAPTAIN, Folk.GUARD, Folk.GUARD, 1, 0));
		if (ship == null) {
			Speech.tell(level, boatman, player, Component.translatable("talk.jaymoskingdoms.ferry.no_water"), Speech.WHITE);
			return;
		}
		if (!player.isCreative() && !Money.charge(player, Money.worth(FARE))) {
			Navies.stow(ship);
			return;
		}
		Ferry f = new Ferry(ship.getUUID(), boatman.getUUID(), dest, player.blockPosition(), ship.position(), level.getGameTime());
		f.paid.put(player.getUUID(), player.isCreative() ? 0 : FARE);
		FERRIES.put(ship.getUUID(), f);
		board(level, player, ship);
		Introductions.learn(player, boatman);
		Speech.tell(level, boatman, player, Component.translatable(dest.toIsle() ? "talk.jaymoskingdoms.ferry.paid" : "talk.jaymoskingdoms.ferry.paid.back"), Speech.WHITE);
		JaymosKingdoms.LOGGER.info("{} puts out with {} for {}", crew.name, player.getName().getString(), dest.place().getString());
	}

	/** {@code player} rowed out and set on {@code ship}'s deck, on a free spot of it. */
	private static void board(ServerLevel level, ServerPlayer player, Ship ship) {
		List<Vec3> deck = new ArrayList<>(Fleet.stations(ship).deck());
		Vec3 at = ship.helmStand();
		if (!deck.isEmpty()) {
			Vec3 spot = deck.get(level.getRandom().nextInt(deck.size()));
			at = ship.toWorld(spot.x, spot.y, spot.z);
		}
		player.teleportTo(level, at.x, at.y + 0.05, at.z, Set.of(), ship.getYRot(), player.getXRot(), false);
	}

	// ---- the crossing ------------------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		ServerLevel level = Factions.level(server);
		long now = level.getGameTime();
		boolean second = now % 20 == 0;
		for (Ferry f : new ArrayList<>(FERRIES.values())) {
			Ship ship = level.getEntity(f.ship) instanceof Ship s && !s.isRemoved() ? s : null;
			if (f.arrives >= 0) {
				// (lost from under them with the screen up, they're there all the same when it's time)
				if (now >= f.arrives) {
					arrive(level, f, ship);
				}
				continue;
			}
			if (second) {
				out(level, f, ship, now);
			}
		}
		if (second) {
			for (Ship ship : Ships.in(level)) {
				if (is(ship.crew) && !FERRIES.containsKey(ship.getUUID())) {
					orphan(level, ship, ship.crew);
				}
			}
		}
	}

	/** Each second while she's lying off the shore or sailing out. */
	private static void out(ServerLevel level, Ferry f, @Nullable Ship ship, long now) {
		MinecraftServer server = level.getServer();
		if (ship == null || ship.foundering()) {
			// lost on the way out: everyone's fare back, wherever they are
			FERRIES.remove(f.ship);
			for (Map.Entry<UUID, Integer> e : f.paid.entrySet()) {
				ServerPlayer p = server.getPlayerList().getPlayer(e.getKey());
				if (p != null) {
					if (e.getValue() > 0) {
						Money.pay(p, Money.worth(e.getValue()));
					}
					p.sendSystemMessage(Component.translatable("message.jaymoskingdoms.ferry.lost", e.getValue()).withStyle(ChatFormatting.GRAY));
				}
			}
			return;
		}
		List<ServerPlayer> aboard = aboard(level, ship);
		if (WAIT_FLAG.equals(ship.crew.flag)) {
			if (now - f.launched >= WAIT) {
				if (aboard.isEmpty()) {
					done(ship, f);
					return;
				}
				ship.crew.flag = OUT_FLAG;
				f.sailed = now;
				say(level, ship, "cast_off");
			}
			return;
		}
		if (aboard.isEmpty()) {
			// everyone got off (swam for it): she goes home
			done(ship, f);
			return;
		}
		double put = Math.sqrt(Raids.horizontal(ship.blockPosition(), BlockPos.containing(f.putOut)));
		double left = Math.sqrt(Raids.horizontal(ship.blockPosition(), f.dest.at()));
		// out of sight of the land (or already closing the far shore, where it lies near): the rest is the road screen
		if (left >= LANDFALL && !outOfSight(level, ship, put, now - f.sailed)) {
			return;
		}
		ship.crew.flag = SCREEN_FLAG;
		f.blocks = (int)left;
		int ticks = Math.clamp((int)Math.round(left / SEA_SPEED * 20.0), LEAST_TICKS, MOST_TICKS);
		f.arrives = now + ticks;
		int fromLand = Journeys.land(Loaded.biome(level, f.from)), toLand = Journeys.land(Loaded.biome(level, f.dest.at()));
		for (ServerPlayer p : aboard) {
			f.riders.add(p.getUUID());
			f.paid.putIfAbsent(p.getUUID(), 0);
			ServerPlayNetworking.send(p, new Journeys.Start(Journeys.BOAT, f.dest.place(), ticks, f.blocks, 0xEDE6D6, fromLand, toLand,
				(int)Royals.timeOfDay(level)));
		}
	}

	/** Out of sight of the land: far enough off, out in open water; or far enough whatever; or long enough under way. */
	static boolean outOfSight(ServerLevel level, Ship ship, double put, long under) {
		return put >= SIGHT && Offshore.far(level, ship.getBlockX(), ship.getBlockZ()) >= SIGHT_FAR || put >= SIGHT_ANYWAY || under >= SAIL_MOST;
	}

	/** The players standing on {@code ship}'s deck. */
	private static List<ServerPlayer> aboard(ServerLevel level, Ship ship) {
		List<ServerPlayer> out = new ArrayList<>();
		for (ServerPlayer p : level.players()) {
			if (!p.isSpectator() && p.isAlive() && Ships.aboard(p) == ship) {
				out.add(p);
			}
		}
		return out;
	}

	/** The screen's run out: everyone on it set down at the far end, and the smack gone. */
	private static void arrive(ServerLevel level, Ferry f, @Nullable Ship ship) {
		BlockPos top = Journeys.ground(level, f.dest.at());
		if (top == null) {
			// (the far end isn't made yet: it's asked for, and they wait a tick more)
			return;
		}
		FERRIES.remove(f.ship);
		BlockPos at = Construction.standable(level, top, 8);
		for (UUID id : f.riders) {
			ServerPlayer p = level.getServer().getPlayerList().getPlayer(id);
			if (p == null) {
				continue;
			}
			p.teleportTo(level, at.getX() + 0.5, at.getY(), at.getZ() + 0.5, Set.of(), p.getYRot(), p.getXRot(), false);
			ServerPlayNetworking.send(p, new Journeys.End(true));
			landed(p, f);
		}
		if (ship != null) {
			Navies.stow(ship);
		}
	}

	/** {@code player} is there: out at an isle, the island's boatman will know where they came from. */
	private static void landed(ServerPlayer player, Ferry f) {
		if (f.dest.toIsle()) {
			player.setAttached(HOME, new Home(f.from, f.dest.fromName()));
		}
		player.sendSystemMessage(Component.translatable("message.jaymoskingdoms.ferry.landed", f.dest.place()).withStyle(ChatFormatting.GRAY));
	}

	/** Her crossing's over (or never was): home to where she put out, gone once nobody's near. */
	private static void done(Ship ship, Ferry f) {
		FERRIES.remove(f.ship);
		ship.crew.flag = OUT_FLAG;
		ship.crew.bound = ship.crew.home;
	}

	/** A ferry with no crossing: home with whoever's aboard; gone once nobody's aboard or near. */
	private static void orphan(ServerLevel level, Ship ship, Crew crew) {
		if (!DONE_FLAG.equals(crew.flag) && (crew.bound == null || !crew.bound.equals(crew.home))) {
			crew.flag = OUT_FLAG;
			crew.bound = crew.home;
		}
		if (aboard(level, ship).isEmpty() && level.getNearestPlayer(ship, SEEN) == null) {
			Navies.stow(ship);
		}
	}

	/**
	 * She's made the place she was bound for under sail ({@code Corsairs}): home again with nobody's crossing (a crossing
	 * has its road screen well before this). She lies there till nobody's aboard or near.
	 */
	static void arrived(ServerLevel level, Ship ship, Crew crew) {
		if (!FERRIES.containsKey(ship.getUUID())) {
			crew.flag = DONE_FLAG;
		}
	}

	/**
	 * {@code player} turned back on the road screen (or left the game on it, {@code online} false): down where they bought
	 * passage, their fare back. False when they weren't on a crossing.
	 */
	public static boolean turnBack(ServerPlayer player, boolean online) {
		for (Ferry f : new ArrayList<>(FERRIES.values())) {
			if (!f.riders.remove(player.getUUID())) {
				continue;
			}
			int fare = f.paid.getOrDefault(player.getUUID(), 0);
			if (fare > 0) {
				Money.pay(player, Money.worth(fare));
			}
			if (player.level() instanceof ServerLevel level) {
				BlockPos top = Journeys.ground(level, f.from);
				BlockPos at = top == null ? f.from : Construction.standable(level, top, 4);
				player.teleportTo(level, at.getX() + 0.5, at.getY(), at.getZ() + 0.5, Set.of(), player.getYRot(), player.getXRot(), false);
				if (f.riders.isEmpty() && level.getEntity(f.ship) instanceof Ship ship) {
					FERRIES.remove(f.ship);
					Navies.stow(ship);
				}
			}
			if (online) {
				ServerPlayNetworking.send(player, new Journeys.End(false));
				player.sendSystemMessage(Component.translatable(fare > 0 ? "message.jaymoskingdoms.journey.turned_back" : "message.jaymoskingdoms.journey.turned_back_free",
					fare).withStyle(ChatFormatting.GRAY));
			}
			return true;
		}
		return false;
	}

	private static void say(ServerLevel level, Ship ship, String line) {
		for (LivingEntity hand : ship.crewAboard()) {
			if (hand.getUUID().equals(ship.crew.captain)) {
				Speech.say(level, hand, Component.translatable("talk.jaymoskingdoms.ferry." + line), Speech.WHITE, 24.0);
			}
		}
	}

	// ---- the chart ---------------------------------------------------------------------------------------------------------

	/** "Buy a Chart of the Isles" shows on {@code v}'s Interact page: a grown Tideborn villager ashore on the mainland. */
	static boolean offersChart(ServerPlayer player, LivingEntity v) {
		return v instanceof Villager villager && !villager.isBaby() && v.distanceTo(player) <= NEAR && villager.level() instanceof ServerLevel level
			&& VillagerHeritage.of(v) == Heritage.Kind.TIDEBORN && home(level, v.blockPosition()) && !island(level, v.blockPosition());
	}

	/** {@code player} asked a Tideborn for a chart: where the nearest isle is, and the price. */
	static void talkChart(ServerPlayer player, LivingEntity v) {
		if (!offersChart(player, v) || !(player.level() instanceof ServerLevel level)) {
			return;
		}
		Isle isle = nearestIsle(level, v.blockPosition());
		if (isle == null) {
			Speech.tell(level, v, player, Component.translatable("talk.jaymoskingdoms.ferry.chart.none"), Speech.WHITE);
			return;
		}
		Component words = Component.translatable("talk.jaymoskingdoms.ferry.chart.ask", CHART_COST);
		if (!ServerPlayNetworking.canSend(player, TalkNet.Ask.TYPE)) {
			Speech.tell(level, v, player, words, Speech.WHITE);
			return;
		}
		ASKED.put(player.getUUID(), new Asked(v.getId(), true, null, isle));
		ServerPlayNetworking.send(player, new TalkNet.Ask(v.getId(), Introductions.called(player, v), words,
			List.of(Component.translatable("talk.jaymoskingdoms.ferry.chart.option.pay", CHART_COST), Component.translatable("talk.jaymoskingdoms.work.close")),
			List.of(player.isCreative() || Money.canPay(player, Money.worth(CHART_COST)), true)));
	}

	/** A chart of the nearest isle: a map centred on its village, the village marked. */
	private static void chart(ServerLevel level, ServerPlayer player, LivingEntity seller, Isle isle) {
		BlockPos at = new BlockPos(isle.at().getX(), Stacked.seaLevel(level), isle.at().getZ());
		ItemStack map = MapItem.create(level, at.getX(), at.getZ(), CHART_SCALE, true, true);
		MapItem.renderBiomePreviewMap(level, map);
		MapItemSavedData.addTargetDecoration(map, at, "+", MapDecorationTypes.RED_X);
		map.set(DataComponents.CUSTOM_NAME, Component.translatable("item.jaymoskingdoms.isle_chart"));
		map.set(DataComponents.LORE, new ItemLore(List.of(isle.name() != null
			? Component.translatable("item.jaymoskingdoms.isle_chart.lore.named", isle.name(), seller.getDisplayName())
			: Component.translatable("item.jaymoskingdoms.isle_chart.lore", seller.getDisplayName()))));
		if (!player.getInventory().add(map)) {
			player.spawnAtLocation(level, map);
		}
		Introductions.learn(player, seller);
		Speech.tell(level, seller, player, Component.translatable("talk.jaymoskingdoms.ferry.chart.sold"), Speech.WHITE);
	}
}

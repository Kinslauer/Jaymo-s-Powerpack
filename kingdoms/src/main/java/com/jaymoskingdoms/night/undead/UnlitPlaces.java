package com.jaymoskingdoms.night.undead;

import com.jaymoskingdoms.CampBuildings;
import com.jaymoskingdoms.Captives;
import com.jaymoskingdoms.Downed;
import com.jaymoskingdoms.Faction;
import com.jaymoskingdoms.Factions;
import com.jaymoskingdoms.Healing;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.Loaded;
import com.jaymoskingdoms.LostPlaces;
import com.jaymoskingdoms.McaCompat;
import com.jaymoskingdoms.Outliers;
import com.jaymoskingdoms.Palette;
import com.jaymoskingdoms.PowersCompat;
import com.jaymoskingdoms.Raids;
import com.jaymoskingdoms.Roads;
import com.jaymoskingdoms.RopeLift;
import com.jaymoskingdoms.player.faith.Shrine;
import com.jaymoskingdoms.Stacked;
import com.jaymoskingdoms.VillageStyles;
import com.jaymoskingdoms.graveyard.blockentities.enums.SarcophagusPart;
import com.jaymoskingdoms.graveyard.blocks.GravestoneBlock;
import com.jaymoskingdoms.graveyard.blocks.SarcophagusBlock;
import com.jaymoskingdoms.graveyard.blocks.SmolderingWood;
import com.jaymoskingdoms.graveyard.init.TGBlocks;
import com.jaymoskingdoms.graveyard.init.TGOverrunVillage;
import com.jaymoskingdoms.world.animals.Crow;
import com.mojang.math.Transformation;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.Filterable;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Container;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.WrittenBookContent;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.AbstractFurnaceBlock;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.CandleBlock;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.block.LayeredCauldronBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.entity.SpawnerBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

/**
 * The Unlit's places out in the land (Andy's picks p1-p9 and b1-b3, 2026-12-18): small scenes that tell what the sect has been
 * doing without a word said, raised the way {@link Outliers} raises its buildings (now and then, near a player, out of sight,
 * on loaded ground, remembered in {@link Outliers#SITES} so they keep apart from the rest), and only within {@link #CRYPT_REACH}
 * of a crypt the sect holds ({@link UnlitCrypts#standing}): where they live, they leave marks (b3). Each is our own build,
 * in the land's own wood and stone ({@link Palette#at}), with a few variants (b1). About one every 1-2 km where they fit
 * ({@link #APART}); the bone mill and Gallows Hill rare, a few a world ({@link #RARE_MOST}, b2).
 * <ul>
 * <li><b>A broken procession</b> (p1): an overturned bier on a road at a wood's edge, the candles burnt down in a line, a dead
 * acolyte with arrows in him, cut ropes trailing off into the trees. Someone ambushed them, and the one they carried got away.</li>
 * <li><b>A scholar's last camp</b> (p2): a torn tent, a cold fire, a satchel turned out and ink spilled, the notebook gone.
 * Footprints lead off toward the crypt, and the scholar's last page is in the crypt's rite chest.</li>
 * <li><b>A robbed graveyard</b> (p3): a village's burying ground just outside its land, graves dug open, the coffins lifted out
 * empty, a shovel left standing, candle stubs and one smashed grave lantern.</li>
 * <li><b>A stopping house</b> (p4): a roadside barn where processions rest: shackles on posts, straw, a slop bucket, a child's
 * shoe, the guard's stool by the door, and under a hay bale the Deacon's ledger.</li>
 * <li><b>Gallows Hill</b> (p5): a row of gallows on high ground, trapdoors open, ropes cut, a kicked-over stool, crows; the
 * burnt shells of a hamlet below.</li>
 * <li><b>A bone mill</b> (p6): a brick house with a great chimney, bone furnaces and ash heaps, worked by wither skeletons at
 * night ({@link #tend}); a small dungeon under it.</li>
 * <li><b>A taken crypt door</b> (p7): a door into a hillside, the Lantern Warden's carvings chiselled off, his lanterns smashed,
 * the offerings left to rot.</li>
 * <li><b>The chapel that held out</b> (p8): a small Lantern Warden chapel, its windows boarded, still lit; its keeper dead at
 * the door, and someone inside still tending the candles ({@link #tend}).</li>
 * <li><b>A false shrine</b> (p9): a wayside shrine with candles burning to draw travellers in, and a hatch behind it down to a
 * holding pit (now and then with someone in it).</li>
 * </ul>
 * The same rising raises the quiet places that aren't the sect's (p10-p13, {@link LostPlaces}), anywhere they fit.
 */
public final class UnlitPlaces {
	/** How often (ticks) one may rise near a player, the chance each time, and how many kinds are tried. */
	static final int RISE_TICKS = 20 * 90;
	static final float RISE_CHANCE = 0.4F;
	static final int TRIES = 3;
	/** (b3) The sect's places stand no further than this from a crypt they hold (blocks). */
	static final double CRYPT_REACH = 420.0;
	/** (b2) Any two of these places at least this far apart, two of a kind further, a rare kind further still (blocks). */
	static final double APART = 700.0, APART_SAME = 1500.0, RARE_APART = 3000.0;
	/** (b2) At most this many of each rare kind in a world. */
	static final int RARE_MOST = 3;
	/** No player this near when one is raised (blocks). */
	static final double HIDE = 48.0;
	/** How often (ticks) the living places are looked after: the chapel's candles, the mill's night hands, a scholar's page. */
	static final int TEND_EVERY = 200;
	/** How far (blocks) from the road's middle a roadside place stands, and the tries along a road. */
	static final int ROAD_TRIES = 6;
	/** A false shrine's pit holds someone this often. */
	static final float PIT_CAPTIVE = 0.4F;
	/** The bone mill's night hands: at most this many, from this far round it (blocks). */
	static final int MILL_HANDS = 2;
	static final double MILL_REACH = 18.0;
	/** A scholar's footprints run this far toward the crypt (blocks). */
	static final int TRACKS = 26;
	/** Tags: a prop's display, the mill's hands, the chapel's tender. */
	static final String PROP_TAG = "jaymoskingdoms.unlit_prop", HAND_TAG = "jaymoskingdoms.unlit_mill_hand",
		TENDER_TAG = "jaymoskingdoms.chapel_tender";

	public enum Kind {
		BROKEN_PROCESSION("broken_procession", false), SCHOLAR_CAMP("scholar_camp", false), ROBBED_GRAVEYARD("robbed_graveyard", false),
		STOPPING_HOUSE("stopping_house", false), GALLOWS_HILL("gallows_hill", true), BONE_MILL("bone_mill", true),
		TAKEN_DOOR("taken_door", false), HELD_CHAPEL("held_chapel", false), FALSE_SHRINE("false_shrine", false),
		// (p10-p13: not the sect's, {@link LostPlaces}, anywhere they fit)
		LAST_STAND("last_stand", false, false), WASHED_BRIDGE("washed_bridge", false, false), FALLEN_DIG("fallen_dig", false, false),
		PLAGUE_HOUSE("plague_house", false, false);

		final String id;
		final boolean rare;
		/** One of the sect's (b3: only near their crypts). */
		final boolean sect;

		Kind(String id, boolean rare) {
			this(id, rare, true);
		}

		Kind(String id, boolean rare, boolean sect) {
			this.id = id;
			this.rare = rare;
			this.sect = sect;
		}

		static @Nullable Kind of(String id) {
			for (Kind k : values()) {
				if (k.id.equals(id)) {
					return k;
				}
			}
			return null;
		}
	}

	/** "x,y,z" of each place to its kind's id. */
	static final AttachmentType<Map<String, String>> SITES = AttachmentRegistry.create(JaymosKingdoms.id("unlit_places"),
		b -> b.persistent(Codec.unboundedMap(Codec.STRING, Codec.STRING)));
	/** (p2) A crypt's key (as text) to the scholars' pages waiting to be put in its chest when it is next loaded. */
	static final AttachmentType<Map<String, Integer>> PAGES = AttachmentRegistry.create(JaymosKingdoms.id("unlit_scholar_pages"),
		b -> b.persistent(Codec.unboundedMap(Codec.STRING, Codec.INT)));

	private UnlitPlaces() {
	}

	public static void register() {
		ServerTickEvents.END_SERVER_TICK.register(UnlitPlaces::tick);
	}

	private static void tick(MinecraftServer server) {
		ServerLevel level = Factions.level(server);
		long now = level.getGameTime();
		if (now % RISE_TICKS == 7 && level.getDifficulty() != Difficulty.PEACEFUL && level.getRandom().nextFloat() < RISE_CHANCE) {
			rise(level);
		}
		if (now % TEND_EVERY == 11) {
			tend(level);
		}
	}

	// ---- the record ----------------------------------------------------------------------------------------------------

	static Map<String, String> sites(ServerLevel level) {
		return level.getAttachedOrElse(SITES, Map.of());
	}

	private static BlockPos posOf(String key) {
		String[] p = key.split(",");
		return new BlockPos(Integer.parseInt(p[0]), Integer.parseInt(p[1]), Integer.parseInt(p[2]));
	}

	public static void mark(ServerLevel level, BlockPos at, Kind kind) {
		Map<String, String> next = new HashMap<>(sites(level));
		next.put(at.getX() + "," + at.getY() + "," + at.getZ(), kind.id);
		level.setAttached(SITES, Map.copyOf(next));
		Outliers.mark(level, at, Outliers.Kind.UNLIT_PLACE, -1);
	}

	/** {@code at} is free for {@code kind}: loaded, nobody near, no realm's land, no outlying building near, spaced from the rest. */
	public static boolean free(ServerLevel level, BlockPos at, Kind kind) {
		if (!level.isPositionEntityTicking(at) || Raids.playerNear(level, at, HIDE) || Outliers.near(level, at, null, Outliers.APART) > 0) {
			return false;
		}
		for (int[] d : new int[][] {{0, 0}, {12, 12}, {-12, 12}, {12, -12}, {-12, -12}}) {
			if (Factions.at(level.getServer(), level, at.offset(d[0], 0, d[1])) != null) {
				return false;
			}
		}
		int same = 0;
		for (var e : sites(level).entrySet()) {
			BlockPos p = posOf(e.getKey());
			double d = Raids.horizontal(p, at);
			boolean mine = kind.id.equals(e.getValue());
			same += mine ? 1 : 0;
			double apart = mine ? (kind.rare ? RARE_APART : APART_SAME) : APART;
			if (d < apart * apart) {
				return false;
			}
		}
		return !kind.rare || same < RARE_MOST;
	}

	/** (b3) The standing crypt nearest {@code at} within {@code reach}, or null. */
	static UnlitCrypts.@Nullable Held cryptNear(ServerLevel level, BlockPos at, double reach) {
		UnlitCrypts.Held best = null;
		double bestD = reach * reach;
		for (UnlitCrypts.Held h : UnlitCrypts.standing(level)) {
			double d = Raids.horizontal(h.rite(), at);
			if (d < bestD) {
				bestD = d;
				best = h;
			}
		}
		return best;
	}

	// ---- rising --------------------------------------------------------------------------------------------------------

	private static void rise(ServerLevel level) {
		List<ServerPlayer> players = level.players().stream().filter(p -> !p.isSpectator() && Stacked.at(level, p.blockPosition(), Level.OVERWORLD)).toList();
		if (players.isEmpty()) {
			return;
		}
		RandomSource random = level.getRandom();
		boolean crypts = !UnlitCrypts.standing(level).isEmpty();
		List<Kind> order = new ArrayList<>(List.of(Kind.values()).stream().filter(k -> crypts || !k.sect).toList());
		Collections.shuffle(order, new java.util.Random(random.nextLong()));
		ServerPlayer player = players.get(random.nextInt(players.size()));
		for (int i = 0; i < TRIES && i < order.size(); i++) {
			Kind kind = order.get(i);
			try {
				if (raise(level, player, random, kind)) {
					return;
				}
			} catch (RuntimeException e) {
				JaymosKingdoms.LOGGER.warn("The Unlit's {} could not be raised near {}", kind.id, player.blockPosition(), e);
			}
		}
	}

	/** Raises one {@code kind} near {@code player}, if a place for it is found; true if it was. */
	static boolean raise(ServerLevel level, ServerPlayer player, RandomSource random, Kind kind) {
		return switch (kind) {
			case BROKEN_PROCESSION -> brokenProcession(level, player, random);
			case SCHOLAR_CAMP -> scholarCamp(level, player, random);
			case ROBBED_GRAVEYARD -> robbedGraveyard(level, player, random);
			case STOPPING_HOUSE -> stoppingHouse(level, player, random);
			case GALLOWS_HILL -> gallowsHill(level, player, random);
			case BONE_MILL -> boneMill(level, player, random);
			case TAKEN_DOOR -> takenDoor(level, player, random);
			case HELD_CHAPEL -> heldChapel(level, player, random);
			case FALSE_SHRINE -> falseShrine(level, player, random);
			case LAST_STAND -> LostPlaces.lastStand(level, player, random);
			case WASHED_BRIDGE -> LostPlaces.washedBridge(level, player, random);
			case FALLEN_DIG -> LostPlaces.fallenDig(level, player, random);
			case PLAGUE_HOUSE -> LostPlaces.plagueHouse(level, player, random);
		};
	}

	/** A spot beside a road near {@code player}: where it stands, and its front toward the road. */
	private record Roadside(BlockPos at, Direction facing, Direction along) {
	}

	/** A spot {@code beside} blocks off a road within {@link Outliers#VILLAGE_REACH} of {@code player}, free for {@code kind}, near a crypt. */
	private static @Nullable Roadside roadside(ServerLevel level, ServerPlayer player, RandomSource random, Kind kind, int beside, int half, int spread) {
		List<Roads.Road> roads = new ArrayList<>(Roads.network(level.getServer()).roads().stream().filter(r -> r.points().size() >= 2).toList());
		Collections.shuffle(roads, new java.util.Random(random.nextLong()));
		for (Roads.Road road : roads) {
			Roads.Line line = Roads.line(road);
			if (line.length() < 80.0) {
				continue;
			}
			for (int t = 0; t < ROAD_TRIES; t++) {
				double s = 30.0 + random.nextDouble() * (line.length() - 60.0);
				Vec3 mid = line.at(s), next = line.at(s + 6.0);
				if (Math.hypot(mid.x - player.getX(), mid.z - player.getZ()) > Outliers.VILLAGE_REACH || !Loaded.made(level, BlockPos.containing(mid))) {
					continue;
				}
				double dx = next.x - mid.x, dz = next.z - mid.z, len = Math.max(1.0, Math.hypot(dx, dz));
				int side = random.nextBoolean() ? 1 : -1;
				BlockPos at = BlockPos.containing(mid.x - dz / len * beside * side, mid.y, mid.z + dx / len * beside * side);
				Direction facing = Direction.getApproximateNearest(mid.x - at.getX(), 0, mid.z - at.getZ());
				if (cryptNear(level, at, CRYPT_REACH) == null || !free(level, at, kind)
					|| !Outliers.flat(level, at.relative(facing.getOpposite(), half), half, spread)) {
					continue;
				}
				return new Roadside(at, facing, Direction.getApproximateNearest(dx, 0, dz));
			}
		}
		return null;
	}

	/** A spot in the ring round {@code player} ({@link VillageStyles#ring}), free for {@code kind}, within {@code reach} of a crypt. */
	private static @Nullable BlockPos wild(ServerLevel level, ServerPlayer player, RandomSource random, Kind kind, double reach) {
		BlockPos at = VillageStyles.ring(player, random);
		if (!Loaded.made(level, at) || cryptNear(level, at, reach) == null || !free(level, at, kind)) {
			return null;
		}
		return at.atY(VillageStyles.groundY(level, at.getX(), at.getZ()));
	}

	// ---- p1: a broken procession -----------------------------------------------------------------------------------------

	private static boolean brokenProcession(ServerLevel level, ServerPlayer player, RandomSource random) {
		Roadside r = roadside(level, player, random, Kind.BROKEN_PROCESSION, 4, 3, 2);
		if (r == null) {
			return false;
		}
		// (at a wood's edge: the trees are on the far side from the road, the way the ropes run)
		BlockPos into = r.at().relative(r.facing().getOpposite(), 10);
		if (Outliers.trees(level, into) < Outliers.TREES_WOOD - 1) {
			return false;
		}
		Draw d = Draw.at(level, r.at(), r.facing(), random);
		d.clear(-4, 4, -3, 3, 4);
		// the bier on its side or upside down: the board, the pall slid off it
		boolean onSide = random.nextBoolean();
		BlockState board = d.pal.trapdoor();
		for (int x = -1; x <= 1; x++) {
			if (onSide) {
				d.prop(x, 1, board.setValue(TrapDoorBlock.FACING, Direction.SOUTH).setValue(TrapDoorBlock.OPEN, true));
			} else {
				d.prop(x, 1, board.setValue(TrapDoorBlock.HALF, Half.TOP));
			}
			if (random.nextFloat() < 0.7F) {
				d.prop(x, 2, Blocks.CARPET.pick(DyeColor.BLACK).defaultBlockState());
			}
		}
		// the candles they carried, burnt down, in a line along the road; a few knocked over and gone
		for (int x = -7; x <= 7; x += 2) {
			if (random.nextFloat() < 0.75F) {
				d.prop(x, -2, candle(random, false));
			}
		}
		// the acolyte who fell, arrows in him; the shots that missed in the board and the ground
		Vec3 fell = d.top(2 + random.nextInt(2), random.nextInt(2));
		Villager v = Unlit.make(level, Unlit.Rank.ACOLYTE, BlockPos.containing(fell), 0L);
		if (v != null) {
			v.setArrowCount(2 + random.nextInt(2));
			v.removeAttached(Unlit.HOLDS);
			dead(level, v, EntityTypes.SKELETON);
		}
		d.lying(new ItemStack(Items.ARROW), d.top(0, 1).add(0.2, 0.35, 0.0), random.nextFloat() * 6.28F, 0.6F, 0.7F);
		d.lying(new ItemStack(Items.ARROW), d.top(-2, 0).add(0.0, 0.25, 0.3), random.nextFloat() * 6.28F, 0.9F, 0.7F);
		d.lying(new ItemStack(Items.ARROW), d.top(3, -2).add(0.0, 0.25, 0.0), random.nextFloat() * 6.28F, 1.0F, 0.7F);
		// the cut ropes, trailing off from the bier into the trees where the one they carried got away
		int x = 0;
		for (int z = -1; z >= -10; z--) {
			if (random.nextFloat() < 0.35F) {
				x += random.nextBoolean() ? 1 : -1;
			}
			if (random.nextFloat() < 0.85F) {
				d.prop(x, z, Blocks.TRIPWIRE.defaultBlockState());
			}
		}
		d.lying(new ItemStack(Items.IRON_CHAIN), d.top(x, -11).add(0.0, 0.04, 0.0), random.nextFloat() * 6.28F, 1.5708F, 0.6F);
		mark(level, r.at(), Kind.BROKEN_PROCESSION);
		JaymosKingdoms.LOGGER.info("A broken procession lies at {}: the Unlit were ambushed carrying someone off, and their captive got away into the trees", r.at());
		return true;
	}

	// ---- p2: a scholar's last camp ---------------------------------------------------------------------------------------

	private static boolean scholarCamp(ServerLevel level, ServerPlayer player, RandomSource random) {
		BlockPos at = wild(level, player, random, Kind.SCHOLAR_CAMP, CRYPT_REACH * 0.6);
		if (at == null || Outliers.trees(level, at) < 2 || !Outliers.flat(level, at, 4, 2)) {
			return false;
		}
		UnlitCrypts.Held crypt = cryptNear(level, at, CRYPT_REACH * 0.6);
		if (crypt == null) {
			return false;
		}
		Direction facing = Direction.Plane.HORIZONTAL.getRandomDirection(random);
		Draw d = Draw.at(level, at, facing, random);
		d.clear(-4, 4, -4, 5, 4);
		// the torn tent: a ridge of canvas over a bedroll, holes in it, its front pole down
		BlockState canvas = Blocks.WOOL.pick(random.nextBoolean() ? DyeColor.WHITE : random.nextBoolean() ? DyeColor.LIGHT_GRAY : DyeColor.BROWN).defaultBlockState();
		for (int z = 1; z <= 3; z++) {
			for (int x : new int[] {-1, 1}) {
				if (random.nextFloat() < 0.75F) {
					d.set(x, d.g(x, z) + 1, z, canvas);
				}
			}
			if (random.nextFloat() < 0.6F) {
				d.set(0, d.g(0, z) + 2, z, canvas);
			}
			d.prop(0, z, Blocks.CARPET.pick(DyeColor.LIGHT_GRAY).defaultBlockState());
		}
		d.prop(0, 4, d.pal.fence());
		d.lying(new ItemStack(Items.STICK), d.top(1, 0).add(0.0, 0.04, 0.0), random.nextFloat() * 6.28F, 1.5708F, 0.9F);
		// the cold fire, and the satchel turned out beside it: papers, a quill, an empty bottle; the ink spilled
		d.prop(0, -3, Blocks.CAMPFIRE.defaultBlockState().setValue(CampfireBlock.LIT, false));
		d.prop(2, -1, Blocks.CARPET.pick(DyeColor.BROWN).defaultBlockState());
		d.prop(3, -2, Blocks.CARPET.pick(DyeColor.BLACK).defaultBlockState());
		for (int i = 0; i < 4; i++) {
			d.lying(new ItemStack(Items.PAPER), d.top(1 + random.nextInt(4), -3 + random.nextInt(4)).add(random.nextDouble() - 0.5, 0.04, random.nextDouble() - 0.5),
				random.nextFloat() * 6.28F, 1.5708F, 0.5F);
		}
		d.lying(new ItemStack(Items.FEATHER), d.top(3, -1).add(0.0, 0.04, 0.0), random.nextFloat() * 6.28F, 1.5708F, 0.5F);
		d.lying(new ItemStack(Items.GLASS_BOTTLE), d.top(3, -2).add(0.0, 0.2, 0.0), random.nextFloat() * 6.28F, 1.5708F, 0.5F);
		// the scholar's box knocked on its side, what they didn't take still in it
		BlockPos box = d.prop(-2, -1, Blocks.BARREL.defaultBlockState().setValue(BarrelBlock.FACING, Direction.EAST));
		if (box != null && level.getBlockEntity(box) instanceof Container c) {
			fill(c, random, new ItemStack(Items.PAPER, 3 + random.nextInt(6)), new ItemStack(Items.BOOK, 1 + random.nextInt(2)),
				new ItemStack(Items.INK_SAC, 1 + random.nextInt(2)), new ItemStack(Items.CANDLE, 1 + random.nextInt(3)),
				random.nextFloat() < 0.4F ? new ItemStack(Items.COMPASS) : new ItemStack(Items.BREAD, 2));
		}
		// the footprints: off toward the crypt, two sets (theirs and the ones who took them)
		tracks(level, at, crypt.rite(), random);
		// (p2) the page turns up in the crypt
		page(level, crypt.key());
		mark(level, at, Kind.SCHOLAR_CAMP);
		JaymosKingdoms.LOGGER.info("A scholar's last camp is at {}: they were taken from it toward the crypt at {}, and their notebook with them", at, crypt.rite());
		return true;
	}

	/** Footprints worn into the ground from {@code from} toward {@code to}, for {@link #TRACKS} blocks. */
	private static void tracks(ServerLevel level, BlockPos from, BlockPos to, RandomSource random) {
		double dx = to.getX() - from.getX(), dz = to.getZ() - from.getZ(), len = Math.max(1.0, Math.hypot(dx, dz));
		dx /= len;
		dz /= len;
		for (int i = 4; i < TRACKS; i += 2) {
			for (int foot : new int[] {-1, 1}) {
				if (random.nextFloat() < 0.25F) {
					continue;
				}
				int x = (int) Math.round(from.getX() + dx * i - dz * foot * 0.8), z = (int) Math.round(from.getZ() + dz * i + dx * foot * 0.8);
				BlockPos column = new BlockPos(x, 0, z);
				if (!Loaded.made(level, column)) {
					return;
				}
				BlockPos ground = column.atY(VillageStyles.groundY(level, x, z));
				BlockState s = level.getBlockState(ground);
				if ((s.is(Blocks.GRASS_BLOCK) || s.is(Blocks.PODZOL) || s.is(Blocks.MYCELIUM)) && level.getBlockState(ground.above()).canBeReplaced()) {
					level.setBlock(ground.above(), Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
					level.setBlock(ground, (random.nextBoolean() ? Blocks.COARSE_DIRT : Blocks.DIRT_PATH).defaultBlockState(), Block.UPDATE_CLIENTS);
				} else if (s.is(Blocks.SNOW_BLOCK) || level.getBlockState(ground.above()).is(Blocks.SNOW)) {
					level.setBlock(ground.above(), Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
				}
			}
		}
	}

	/** (p2) A scholar's last page for the crypt {@code key}: put in its rite chest when it is next loaded ({@link #tend}). */
	private static void page(ServerLevel level, long key) {
		Map<String, Integer> next = new HashMap<>(level.getAttachedOrElse(PAGES, Map.of()));
		next.merge(Long.toString(key), 1, Integer::sum);
		level.setAttached(PAGES, Map.copyOf(next));
	}

	/** The scholar's last page: what they were writing when the Unlit came. */
	static ItemStack lastPage(RandomSource random) {
		return book("A torn page", "?", "book.jaymoskingdoms.unlit_page." + random.nextInt(3), 1);
	}

	// ---- p3: a robbed graveyard ------------------------------------------------------------------------------------------

	private static boolean robbedGraveyard(ServerLevel level, ServerPlayer player, RandomSource random) {
		Faction town = Outliers.settlementNear(level, player, random, Outliers.VILLAGE_REACH + 60);
		if (town == null || cryptNear(level, town.seat(), UnlitProcessions.DEST_MOST) == null) {
			return false;
		}
		double angle = random.nextDouble() * Math.PI * 2.0;
		int r = Outliers.HOME_MIN + random.nextInt(Outliers.HOME_MAX - Outliers.HOME_MIN);
		BlockPos at = town.seat().offset((int) Math.round(Math.cos(angle) * r), 0, (int) Math.round(Math.sin(angle) * r));
		if (!Loaded.made(level, at) || !free(level, at, Kind.ROBBED_GRAVEYARD)) {
			return false;
		}
		Direction facing = Direction.getApproximateNearest(town.seat().getX() - at.getX(), 0, town.seat().getZ() - at.getZ());
		if (!Outliers.flat(level, at.relative(facing.getOpposite(), 5), 5, 2)) {
			return false;
		}
		at = at.atY(VillageStyles.groundY(level, at.getX(), at.getZ()));
		Draw d = Draw.at(level, at, facing, random);
		d.level(-5, 5, 0, 10, null, 4);
		// the fence round it, a gate toward the town
		BlockState fence = d.pal.fence();
		for (int x = -5; x <= 5; x++) {
			for (int z = 0; z <= 10; z++) {
				if ((x == -5 || x == 5 || z == 0 || z == 10) && !(z == 0 && x == 0)) {
					d.set(x, 1, z, fence);
				}
			}
		}
		d.set(0, 1, 0, gate(d.pal).setValue(BlockStateProperties.OPEN, random.nextBoolean()));
		// the graves: two rows of three, a stone at each head; most dug open, the coffins dragged out empty beside them
		Block stone = gravestone(level, at);
		Block coffin = coffin(d.pal);
		int dug = 0;
		for (int row = 0; row < 2; row++) {
			int z = 3 + row * 4;
			for (int x : new int[] {-3, 0, 3}) {
				d.set(x, 1, z + 2, stone.defaultBlockState().setValue(GravestoneBlock.FACING, Direction.NORTH));
				boolean open = random.nextFloat() < 0.7F || dug == 0 && x == 3 && row == 1;
				if (!open) {
					d.set(x, 0, z, Blocks.PODZOL.defaultBlockState());
					d.set(x, 0, z + 1, Blocks.PODZOL.defaultBlockState());
					d.set(x, 1, z + 1, Blocks.CANDLE.defaultBlockState().setValue(CandleBlock.CANDLES, 1));
					continue;
				}
				dug++;
				for (int y = -2; y <= 0; y++) {
					d.set(x, y, z, Blocks.AIR.defaultBlockState());
					d.set(x, y, z + 1, Blocks.AIR.defaultBlockState());
				}
				// the earth thrown up beside, the coffin lifted out lid open
				int side = random.nextBoolean() ? 1 : -1;
				d.set(x + side, 1, z + 1, Blocks.COARSE_DIRT.defaultBlockState());
				if (random.nextBoolean()) {
					d.set(x + side, 1, z, Blocks.ROOTED_DIRT.defaultBlockState());
				}
				if (coffin != null && random.nextFloat() < 0.8F) {
					d.coffin(coffin, x - side, z, Direction.SOUTH);
				}
				if (random.nextFloat() < 0.6F) {
					d.prop(x - side, z - 1, candle(random, false));
				}
			}
		}
		// the shovel left standing in a heap
		d.lying(new ItemStack(random.nextBoolean() ? Items.IRON_SHOVEL : Items.STONE_SHOVEL), d.top(3 + 1, 8).add(0.0, 0.55, 0.0), random.nextFloat() * 6.28F, 0.25F, 0.9F);
		// the grave lanterns: one still on its post, one smashed, its chain hanging empty
		int lit = random.nextBoolean() ? -4 : 4;
		for (int x : new int[] {-4, 4}) {
			d.set(x, 1, 1, d.pal.fence());
			d.set(x, 2, 1, d.pal.fence());
			d.set(x, 3, 1, d.pal.log());
			d.set(x, 3, 2, d.pal.fence());
			d.set(x, 2, 2, x == lit ? Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, true) : Blocks.IRON_CHAIN.defaultBlockState());
		}
		d.lying(new ItemStack(Items.LANTERN), d.top(-lit, 3).add(0.1, 0.2, 0.0), random.nextFloat() * 6.28F, 1.5708F, 0.6F);
		d.lying(new ItemStack(Items.GLASS_PANE), d.top(-lit + Integer.signum(lit), 2).add(0.0, 0.04, 0.0), random.nextFloat() * 6.28F, 1.5708F, 0.3F);
		mark(level, at, Kind.ROBBED_GRAVEYARD);
		JaymosKingdoms.LOGGER.info("{}'s burying ground at {} has been robbed: {} graves dug open by night and the dead taken to the Unlit", town.name(), at, dug);
		return true;
	}

	// ---- p4: a stopping house --------------------------------------------------------------------------------------------

	private static boolean stoppingHouse(ServerLevel level, ServerPlayer player, RandomSource random) {
		Roadside r = roadside(level, player, random, Kind.STOPPING_HOUSE, 7, 5, 2);
		if (r == null) {
			return false;
		}
		BlockPos at = r.at().atY(VillageStyles.groundY(level, r.at().getX(), r.at().getZ()));
		Draw d = Draw.at(level, at, r.facing(), random);
		int w = random.nextBoolean() ? 3 : 4, deep = random.nextBoolean() ? 9 : 11;
		d.level(-w, w, 0, deep, Blocks.COARSE_DIRT.defaultBlockState(), 7);
		BlockState wall = d.pal.planks(), log = d.pal.log();
		for (int x = -w; x <= w; x++) {
			for (int z = 0; z <= deep; z++) {
				boolean side = x == -w || x == w, end = z == 0 || z == deep;
				if (!side && !end) {
					if (random.nextFloat() < 0.3F) {
						d.set(x, 0, z, Blocks.HAY_BLOCK.defaultBlockState());
					}
					continue;
				}
				boolean corner = side && end;
				boolean door = z == 0 && Math.abs(x) <= 1;
				for (int y = 1; y <= 4; y++) {
					if (door && y <= 3) {
						d.set(x, y, z, Blocks.AIR.defaultBlockState());
						continue;
					}
					// boards gone here and there: a barn nobody mends
					boolean gap = !corner && y >= 2 && y <= 3 && random.nextFloat() < 0.12F;
					d.set(x, y, z, corner ? log : gap ? Blocks.AIR.defaultBlockState() : wall);
				}
			}
		}
		// the roof: slabs over beams, a ridge down the middle
		for (int x = -w; x <= w; x++) {
			for (int z = 0; z <= deep; z++) {
				d.set(x, Math.abs(x) == w ? 5 : 6 - Math.max(0, Math.abs(x) - w + 2), z, d.pal.woodSlab());
			}
			d.set(x, 5, 0, log.trySetValue(BlockStateProperties.AXIS, Direction.Axis.X));
			d.set(x, 5, deep, log.trySetValue(BlockStateProperties.AXIS, Direction.Axis.X));
		}
		for (int z = 1; z < deep; z++) {
			d.set(0, 6, z, log.trySetValue(BlockStateProperties.AXIS, Direction.Axis.Z));
		}
		// the shackle posts down both sides, chains on them
		for (int z = 3; z < deep - 1; z += 2) {
			for (int x : new int[] {-w + 1, w - 1}) {
				d.set(x, 1, z, d.pal.fence());
				d.set(x, 2, z, d.pal.fence());
				d.set(x + (x < 0 ? 1 : -1), 1, z, Blocks.IRON_CHAIN.defaultBlockState().setValue(BlockStateProperties.AXIS, Direction.Axis.X));
			}
		}
		// straw, the slop bucket, the child's shoe
		for (int i = 0; i < 6; i++) {
			int x = -w + 1 + random.nextInt(2 * w - 1), z = 2 + random.nextInt(deep - 3);
			d.set(x, 1, z, Blocks.CARPET.pick(DyeColor.YELLOW).defaultBlockState(), true);
		}
		d.set(w - 1, 1, deep - 1, Blocks.WATER_CAULDRON.defaultBlockState().setValue(LayeredCauldronBlock.LEVEL, 1));
		d.lying(new ItemStack(Items.LEATHER_BOOTS), Vec3.atBottomCenterOf(d.at(-1 + random.nextInt(3), 1, deep - 3)).add(0.0, 0.08, 0.0),
			random.nextFloat() * 6.28F, 1.5708F, 0.45F);
		// the guard's stool by the door, his candle stub
		d.set(w - 1, 1, 1, d.pal.woodSlab());
		d.set(-w + 1, 1, 1, candle(random, false));
		// (p4) the Deacon's ledger, in a chest under a hay bale at the back
		int lx = -w + 1 + random.nextInt(2 * w - 1);
		d.set(lx, 0, deep - 1, Blocks.CHEST.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.NORTH));
		d.set(lx, 1, deep - 1, Blocks.HAY_BLOCK.defaultBlockState());
		if (level.getBlockEntity(d.at(lx, 0, deep - 1)) instanceof Container c) {
			fill(c, random, ledger(random), new ItemStack(Items.EMERALD, 2 + random.nextInt(5)), new ItemStack(Items.IRON_CHAIN, 1 + random.nextInt(3)),
				new ItemStack(Items.CANDLE, 2 + random.nextInt(4)));
		}
		mark(level, at, Kind.STOPPING_HOUSE);
		JaymosKingdoms.LOGGER.info("A stopping house stands at {} beside a road: the Unlit's processions rest their captives there on the way to the crypt", at);
		return true;
	}

	/** (p4) The Deacon's ledger: who was brought, what was paid, where they went. */
	static ItemStack ledger(RandomSource random) {
		return book("Ledger", "A Deacon", "book.jaymoskingdoms.unlit_ledger." + random.nextInt(2), 3);
	}

	// ---- p5: Gallows Hill ------------------------------------------------------------------------------------------------

	private static boolean gallowsHill(ServerLevel level, ServerPlayer player, RandomSource random) {
		BlockPos ring = wild(level, player, random, Kind.GALLOWS_HILL, CRYPT_REACH);
		if (ring == null) {
			return false;
		}
		BlockPos at = Outliers.high(level, ring);
		if (at == null || at.getY() < ring.getY() + 4 || !free(level, at, Kind.GALLOWS_HILL) || !Outliers.flat(level, at, 5, 2)) {
			return false;
		}
		// the burnt hamlet below: shells on lower ground round the hill
		List<BlockPos> below = new ArrayList<>();
		for (int i = 0; i < 12 && below.size() < 4; i++) {
			double a = random.nextDouble() * Math.PI * 2.0;
			int r = 16 + random.nextInt(14);
			BlockPos p = at.offset((int) Math.round(Math.cos(a) * r), 0, (int) Math.round(Math.sin(a) * r));
			if (!Loaded.made(level, p) || !Outliers.flat(level, p, 3, 2)) {
				continue;
			}
			p = p.atY(VillageStyles.groundY(level, p.getX(), p.getZ()));
			boolean apart = p.getY() <= at.getY() - 3;
			for (BlockPos o : below) {
				apart &= o.distSqr(p) > 100;
			}
			if (apart) {
				below.add(p);
			}
		}
		if (below.size() < 2) {
			return false;
		}
		BlockPos low = below.get(0);
		Direction facing = Direction.getApproximateNearest(low.getX() - at.getX(), 0, low.getZ() - at.getZ());
		Draw d = Draw.at(level, at, facing, random);
		int nooses = 2 + random.nextInt(3), half = nooses + 1;
		d.level(-half - 1, half + 1, -2, 3, null, 8);
		BlockState log = d.pal.log(), planks = d.pal.planks();
		// the posts, the platform, the beam over it
		for (int x : new int[] {-half, half}) {
			for (int y = 1; y <= 5; y++) {
				d.set(x, y, 1, log);
			}
		}
		for (int x = -half; x <= half; x++) {
			for (int z = 0; z <= 2; z++) {
				if (Math.abs(x) != half || z != 1) {
					d.set(x, 2, z, planks);
				}
			}
			d.set(x, 6, 1, log.trySetValue(BlockStateProperties.AXIS, Direction.Axis.X));
		}
		// the drops: trapdoors hanging open, a short cut rope over each
		for (int i = 0; i < nooses; i++) {
			int x = -half + 1 + i * (2 * half - 2) / (nooses - 1);
			d.set(x, 2, 1, d.pal.trapdoor().setValue(TrapDoorBlock.HALF, Half.TOP).setValue(TrapDoorBlock.OPEN, true).setValue(TrapDoorBlock.FACING, Direction.NORTH));
			d.set(x, 5, 1, d.pal.fence());
			if (RopeLift.ROPE != null && random.nextFloat() < 0.8F) {
				d.set(x, 4, 1, RopeLift.ROPE.defaultBlockState());
			}
			if (random.nextFloat() < 0.5F) {
				d.lying(RopeLift.ROPE_ITEM != null ? new ItemStack(RopeLift.ROPE_ITEM) : new ItemStack(Items.STRING), d.top(x, 1).add(0.0, 0.04, 0.0),
					random.nextFloat() * 6.28F, 1.5708F, 0.6F);
			}
		}
		// the steps up, the stool kicked over under the platform, a crow or two on the beam
		d.set(-half - 1, 1, 1, d.pal.woodSlab());
		d.set(-half - 1, 1, 0, d.pal.woodSlab());
		d.lying(new ItemStack(d.pal.woodSlab().getBlock().asItem()), d.top(1, -1).add(0.0, 0.25, 0.0), random.nextFloat() * 6.28F, 1.5708F, 0.8F);
		int crows = 1 + random.nextInt(3);
		for (int i = 0; i < crows; i++) {
			Crow crow = Crow.TYPE.create(level, EntitySpawnReason.STRUCTURE);
			if (crow == null) {
				continue;
			}
			BlockPos perch = d.at(-half + 1 + random.nextInt(2 * half - 1), 7, 1);
			crow.snapTo(perch.getX() + 0.5, perch.getY(), perch.getZ() + 0.5, random.nextFloat() * 360.0F, 0.0F);
			crow.settle(d.at(0, 4, 1), perch);
			level.addFreshEntity(crow);
		}
		for (BlockPos p : below) {
			burntShell(level, p, random);
		}
		mark(level, at, Kind.GALLOWS_HILL);
		JaymosKingdoms.LOGGER.info("Gallows Hill stands at {} over a burnt hamlet: the hanged were cut down and carried to the Unlit", at);
		return true;
	}

	/** A cottage burnt to its shell: charred posts and wall stumps, no roof, debris on the floor, a fallen beam. */
	private static void burntShell(ServerLevel level, BlockPos at, RandomSource random) {
		Draw d = Draw.at(level, at, Direction.Plane.HORIZONTAL.getRandomDirection(random), random);
		int w = 2 + random.nextInt(2), deep = 4 + random.nextInt(3);
		d.level(-w, w, 0, deep, Blocks.COARSE_DIRT.defaultBlockState(), 5);
		BlockState log = cold(TGOverrunVillage.CHARRED_LOG.get().defaultBlockState()), planks = cold(TGOverrunVillage.CHARRED_PLANKS.get().defaultBlockState());
		for (int x = -w; x <= w; x++) {
			for (int z = 0; z <= deep; z++) {
				boolean edge = Math.abs(x) == w || z == 0 || z == deep;
				boolean corner = Math.abs(x) == w && (z == 0 || z == deep);
				if (!edge) {
					if (random.nextFloat() < 0.15F) {
						d.set(x, 1, z, cold(TGOverrunVillage.SMOLDERING_DEBRIS.get().defaultBlockState()));
					}
					continue;
				}
				int high = corner ? 2 + random.nextInt(3) : random.nextInt(3);
				for (int y = 1; y <= high; y++) {
					d.set(x, y, z, corner ? log : planks);
				}
			}
		}
		if (random.nextBoolean()) {
			for (int x = -w + 1; x < w; x++) {
				d.set(x, 1, deep / 2, log.trySetValue(BlockStateProperties.AXIS, Direction.Axis.X));
			}
		}
	}

	// ---- p6: a bone mill -------------------------------------------------------------------------------------------------

	private static boolean boneMill(ServerLevel level, ServerPlayer player, RandomSource random) {
		BlockPos at = wild(level, player, random, Kind.BONE_MILL, CRYPT_REACH);
		if (at == null) {
			return false;
		}
		Direction facing = Direction.Plane.HORIZONTAL.getRandomDirection(random);
		if (!Outliers.flat(level, at.relative(facing.getOpposite(), 5), 6, 2)) {
			return false;
		}
		Draw d = Draw.at(level, at, facing, random);
		int w = 3, deep = random.nextBoolean() ? 9 : 10;
		d.level(-w - 4, w + 4, -4, deep + 2, null, 16);
		BlockState brick = Blocks.BRICKS.defaultBlockState(), floor = Blocks.POLISHED_BLACKSTONE_BRICKS.defaultBlockState();
		for (int x = -w; x <= w; x++) {
			for (int z = 0; z <= deep; z++) {
				d.set(x, 0, z, floor);
				boolean edge = Math.abs(x) == w || z == 0 || z == deep;
				for (int y = 1; y <= 4; y++) {
					BlockState put = Blocks.AIR.defaultBlockState();
					if (edge) {
						boolean door = z == 0 && x == 0 && y <= 2;
						boolean window = !door && y == 2 && (Math.abs(x) == w ? z % 3 == 1 : Math.abs(x) == 2);
						put = door ? Blocks.AIR.defaultBlockState() : window ? Blocks.IRON_BARS.defaultBlockState() : brick;
					}
					d.set(x, y, z, put);
				}
				d.set(x, 5, z, Blocks.BRICK_SLAB.defaultBlockState());
			}
		}
		// the great chimney at the back, the furnaces along it, a soul fire under the flue
		for (int x = -1; x <= 1; x++) {
			for (int z = deep - 2; z <= deep; z++) {
				for (int y = 1; y <= 15; y++) {
					boolean flue = x == 0 && z == deep - 1;
					if (y <= 4 && z < deep && !(flue)) {
						continue;
					}
					d.set(x, y, z, flue ? (y == 1 ? Blocks.SOUL_CAMPFIRE.defaultBlockState() : Blocks.AIR.defaultBlockState()) : brick);
				}
			}
		}
		for (int x : new int[] {-2, -1, 1, 2}) {
			d.set(x, 1, deep - 2, Blocks.FURNACE.defaultBlockState().setValue(AbstractFurnaceBlock.FACING, Direction.NORTH).setValue(AbstractFurnaceBlock.LIT, true));
			d.set(x, 2, deep - 2, Blocks.BLAST_FURNACE.defaultBlockState().setValue(AbstractFurnaceBlock.FACING, Direction.NORTH));
		}
		// bones heaped inside, bone meal sacks, the ash
		Block skulls = TGBlocks.WITHER_SKULL_PILE.get(), bones = TGBlocks.BONE_REMAINS.get();
		for (int i = 0; i < 5; i++) {
			int x = -w + 1 + random.nextInt(2 * w - 1), z = 1 + random.nextInt(deep - 4);
			d.set(x, 1, z, (random.nextBoolean() ? Blocks.BONE_BLOCK : random.nextBoolean() ? skulls : bones).defaultBlockState(), true);
		}
		// outside: the ash heaps and the bone piles waiting
		for (int i = 0; i < 6; i++) {
			int side = random.nextBoolean() ? 1 : -1;
			int x = side * (w + 2 + random.nextInt(2)), z = random.nextInt(deep);
			d.heap(x, z, random.nextBoolean() ? Blocks.CONCRETE_POWDER.pick(DyeColor.GRAY).defaultBlockState() : Blocks.BONE_BLOCK.defaultBlockState(), 1 + random.nextInt(2));
		}
		// the small dungeon under the floor: a hatch and a ladder down, a cage of the dead, a chest
		int hx = -w + 1;
		d.set(hx, 0, 2, d.pal.trapdoor().setValue(TrapDoorBlock.FACING, Direction.SOUTH));
		for (int x = -3; x <= 1; x++) {
			for (int z = 1; z <= 6; z++) {
				for (int y = -5; y <= -1; y++) {
					boolean edge = x == -3 || x == 1 || z == 1 || z == 6 || y == -5;
					d.set(x, y, z, edge ? (random.nextFloat() < 0.3F ? Blocks.MOSSY_COBBLESTONE : Blocks.COBBLESTONE).defaultBlockState() : Blocks.AIR.defaultBlockState());
				}
			}
		}
		for (int y = -4; y <= -1; y++) {
			d.set(hx, y, 2, Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING, Direction.SOUTH));
		}
		// (the ladder hangs on the dungeon's wall at z 1: its block is the wall behind it)
		BlockPos cage = d.at(-1, -4, 4);
		level.setBlock(cage, Blocks.SPAWNER.defaultBlockState(), Block.UPDATE_ALL);
		if (level.getBlockEntity(cage) instanceof SpawnerBlockEntity spawner) {
			spawner.setEntityId(EntityTypes.SKELETON, random);
		}
		d.set(0, -4, 5, Blocks.CHEST.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.NORTH));
		if (level.getBlockEntity(d.at(0, -4, 5)) instanceof Container c) {
			fill(c, random, new ItemStack(Items.BONE_MEAL, 8 + random.nextInt(17)), new ItemStack(Items.BONE, 4 + random.nextInt(9)),
				new ItemStack(Items.COAL, 4 + random.nextInt(8)), new ItemStack(Items.IRON_INGOT, 1 + random.nextInt(3)),
				new ItemStack(Items.SOUL_LANTERN), random.nextFloat() < 0.3F ? new ItemStack(Items.WITHER_SKELETON_SKULL) : new ItemStack(Items.SKELETON_SKULL));
		}
		d.set(-2, -4, 5, TGBlocks.LYING_SKELETON.get().defaultBlockState(), true);
		mark(level, at, Kind.BONE_MILL);
		JaymosKingdoms.LOGGER.info("A bone mill stands at {}: the Unlit grind the bones of the dead they cannot raise, and the wither-dead work its fires by night", at);
		return true;
	}

	// ---- p7: a taken crypt door -------------------------------------------------------------------------------------------

	private static boolean takenDoor(ServerLevel level, ServerPlayer player, RandomSource random) {
		BlockPos at = wild(level, player, random, Kind.TAKEN_DOOR, CRYPT_REACH * 0.5);
		if (at == null) {
			return false;
		}
		// a hillside: the ground rises at least four within five blocks one way, the way the door goes in
		Direction into = null;
		for (Direction dir : Direction.Plane.HORIZONTAL.shuffledCopy(random)) {
			BlockPos up = at.relative(dir, 5);
			if (Loaded.made(level, up) && VillageStyles.groundY(level, up.getX(), up.getZ()) >= at.getY() + 4
				&& Outliers.flat(level, at.relative(dir.getOpposite(), 2), 2, 1)) {
				into = dir;
				break;
			}
		}
		if (into == null) {
			return false;
		}
		Draw d = Draw.at(level, at, into.getOpposite(), random);
		BlockState wall = Blocks.STONE_BRICKS.defaultBlockState(), floor = Blocks.POLISHED_ANDESITE.defaultBlockState();
		for (int x = -2; x <= 2; x++) {
			for (int z = 0; z <= 4; z++) {
				for (int y = 0; y <= 5; y++) {
					boolean side = Math.abs(x) == 2, top = y == 5, back = z == 4;
					BlockState put;
					if (y == 0) {
						put = floor;
					} else if (back) {
						put = Blocks.DEEPSLATE_TILES.defaultBlockState();
					} else if (side || top) {
						// the carvings chiselled off: where the Warden's figures were, cracked and broken stone
						put = (z == 0 && (y == 3 || top)) ? (random.nextBoolean() ? Blocks.CRACKED_STONE_BRICKS : Blocks.COBBLESTONE).defaultBlockState()
							: random.nextFloat() < 0.25F ? Blocks.MOSSY_STONE_BRICKS.defaultBlockState() : wall;
					} else {
						put = Blocks.AIR.defaultBlockState();
					}
					d.set(x, y, z, put);
				}
			}
		}
		// the door in, shut: theirs now
		BlockState door = TGBlocks.DARK_IRON_DOOR.get().defaultBlockState().trySetValue(BlockStateProperties.HORIZONTAL_FACING, Direction.NORTH);
		d.set(0, 1, 4, door.trySetValue(BlockStateProperties.DOUBLE_BLOCK_HALF, DoubleBlockHalf.LOWER));
		d.set(0, 2, 4, door.trySetValue(BlockStateProperties.DOUBLE_BLOCK_HALF, DoubleBlockHalf.UPPER));
		// the Warden's lanterns smashed: chains hanging empty, the lanterns on the ground, the glass about
		for (int x : new int[] {-1, 1}) {
			d.set(x, 4, 0, Blocks.IRON_CHAIN.defaultBlockState());
			d.lying(new ItemStack(Items.LANTERN), Vec3.atBottomCenterOf(d.at(x, 1, -1 - random.nextInt(2))).add(0.0, 0.2, 0.0), random.nextFloat() * 6.28F, 1.5708F, 0.6F);
		}
		// the offerings left to rot on the step: withered flowers, spoiled food, candles burnt out, webs
		d.prop(-2, -1, Blocks.POTTED_DEAD_BUSH.defaultBlockState());
		d.prop(2, -1, Blocks.POTTED_WITHER_ROSE.defaultBlockState());
		d.prop(random.nextBoolean() ? -1 : 1, -2, candle(random, false));
		d.lying(new ItemStack(Items.ROTTEN_FLESH), d.top(0, -1).add(0.0, 0.04, 0.0), random.nextFloat() * 6.28F, 1.5708F, 0.5F);
		d.lying(new ItemStack(Items.POISONOUS_POTATO), d.top(1, -2).add(0.0, 0.04, 0.0), random.nextFloat() * 6.28F, 1.5708F, 0.4F);
		d.set(random.nextBoolean() ? -1 : 1, 4, 3, Blocks.COBWEB.defaultBlockState());
		mark(level, at, Kind.TAKEN_DOOR);
		JaymosKingdoms.LOGGER.info("A crypt door at {} was the Lantern Warden's: the Unlit took it, broke his lanterns and cut his carvings away", at);
		return true;
	}

	// ---- p8: the chapel that held out ------------------------------------------------------------------------------------

	private static boolean heldChapel(ServerLevel level, ServerPlayer player, RandomSource random) {
		BlockPos at = wild(level, player, random, Kind.HELD_CHAPEL, CRYPT_REACH);
		if (at == null) {
			return false;
		}
		Direction facing = Direction.Plane.HORIZONTAL.getRandomDirection(random);
		if (!Outliers.flat(level, at.relative(facing.getOpposite(), 5), 4, 1)) {
			return false;
		}
		Draw d = Draw.at(level, at, facing, random);
		int deep = random.nextBoolean() ? 9 : 11;
		d.level(-4, 4, -2, deep + 1, null, 9);
		BlockState wall = d.pal.wall(), floor = d.pal.planks();
		for (int x = -3; x <= 3; x++) {
			for (int z = 0; z <= deep; z++) {
				boolean edge = Math.abs(x) == 3 || z == 0 || z == deep;
				d.set(x, 0, z, edge ? wall : floor);
				for (int y = 1; y <= 4; y++) {
					boolean window = Math.abs(x) == 3 && (y == 2 || y == 3) && z % 3 == 2;
					d.set(x, y, z, edge && !window ? wall : Blocks.AIR.defaultBlockState());
				}
			}
		}
		// the windows boarded from inside: trapdoors shut over them
		for (int z = 2; z < deep; z += 3) {
			for (int x : new int[] {-3, 3}) {
				for (int y = 2; y <= 3; y++) {
					d.set(x - Integer.signum(x), y, z, d.pal.trapdoor().setValue(TrapDoorBlock.OPEN, true)
						.setValue(TrapDoorBlock.FACING, x > 0 ? Direction.WEST : Direction.EAST));
				}
			}
		}
		// the roof: stairs down both sides to a ridge
		for (int z = -1; z <= deep + 1; z++) {
			for (int i = 0; i <= 3; i++) {
				d.set(-4 + i, 4 + i, z, d.pal.stairs().trySetValue(BlockStateProperties.HORIZONTAL_FACING, Direction.EAST));
				d.set(4 - i, 4 + i, z, d.pal.stairs().trySetValue(BlockStateProperties.HORIZONTAL_FACING, Direction.WEST));
			}
			d.set(0, 8, z, d.pal.slab());
		}
		for (int x = -2; x <= 2; x++) {
			for (int y = 5; y <= 4 + 3 - Math.abs(x); y++) {
				d.set(x, y, 0, wall);
				d.set(x, y, deep, wall);
			}
		}
		// the door, shut, a barrel and the pews pushed against it inside
		BlockState door = woodDoor(d.pal).trySetValue(BlockStateProperties.HORIZONTAL_FACING, Direction.NORTH);
		d.set(0, 1, 0, door.trySetValue(BlockStateProperties.DOUBLE_BLOCK_HALF, DoubleBlockHalf.LOWER));
		d.set(0, 2, 0, door.trySetValue(BlockStateProperties.DOUBLE_BLOCK_HALF, DoubleBlockHalf.UPPER));
		d.set(0, 1, 1, Blocks.BARREL.defaultBlockState());
		d.set(-1, 1, 1, d.pal.stairs().trySetValue(BlockStateProperties.HORIZONTAL_FACING, Direction.SOUTH));
		for (int z = 3; z < deep - 2; z += 2) {
			for (int x : new int[] {-2, -1, 1, 2}) {
				d.set(x, 1, z, d.pal.stairs().trySetValue(BlockStateProperties.HORIZONTAL_FACING, Direction.SOUTH));
			}
		}
		// the Warden's shrine at the back, his lanterns lit, candles everywhere
		BlockState shrine = Healing.SHRINE.defaultBlockState().setValue(Shrine.DEDICATION, Shrine.Dedication.LANTERN_WARDEN);
		d.set(0, 1, deep - 1, shrine.trySetValue(BlockStateProperties.HORIZONTAL_FACING, Direction.NORTH));
		d.set(-2, 1, deep - 1, Blocks.LANTERN.defaultBlockState());
		d.set(2, 1, deep - 1, Blocks.LANTERN.defaultBlockState());
		for (int i = 0; i < 9; i++) {
			int x = -2 + random.nextInt(5), z = 2 + random.nextInt(deep - 3);
			if (d.free(x, 1, z)) {
				d.set(x, 1, z, candle(random, true));
			}
		}
		for (int x : new int[] {-2, 2}) {
			d.set(x, 5, deep / 2, Blocks.IRON_CHAIN.defaultBlockState());
			d.set(x, 4, deep / 2, Blocks.IRON_CHAIN.defaultBlockState());
			d.set(x, 3, deep / 2, Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, true));
		}
		// the keeper dead at the door, outside
		Villager keeper = McaCompat.talePerson(level, d.top(1, -1), null, null, "", false);
		if (keeper != null) {
			keeper.setVillagerData(keeper.getVillagerData().withProfession(level.registryAccess(), VillagerProfession.CLERIC));
			dead(level, keeper, EntityTypes.VINDICATOR);
		}
		// (p8) and someone inside who still tends the candles
		Villager tender = McaCompat.talePerson(level, Vec3.atBottomCenterOf(d.at(0, 1, deep / 2)), null, null, "", false);
		if (tender != null) {
			if (random.nextBoolean()) {
				tender.setVillagerData(tender.getVillagerData().withProfession(level.registryAccess(), VillagerProfession.CLERIC));
			}
			tender.addTag(TENDER_TAG);
			tender.setPersistenceRequired();
			McaCompat.rehome(tender, -1, -1, d.at(0, 1, deep / 2), 4);
		}
		mark(level, d.at(0, 0, deep / 2), Kind.HELD_CHAPEL);
		JaymosKingdoms.LOGGER.info("A Lantern Warden chapel at {} held out against the Unlit: its keeper died at the door, and someone still keeps its candles", at);
		return true;
	}

	// ---- p9: a false shrine ----------------------------------------------------------------------------------------------

	private static boolean falseShrine(ServerLevel level, ServerPlayer player, RandomSource random) {
		Roadside r = roadside(level, player, random, Kind.FALSE_SHRINE, 4, 2, 1);
		if (r == null) {
			return false;
		}
		BlockPos at = r.at().atY(VillageStyles.groundY(level, r.at().getX(), r.at().getZ()));
		Draw d = Draw.at(level, at, r.facing(), random);
		d.level(-2, 2, 0, 5, null, 4);
		// the shrine on its step, under a little roof on two posts; candles burning all round it
		d.set(0, 0, 0, d.pal.wall());
		d.set(-1, 0, 0, d.pal.wall());
		d.set(1, 0, 0, d.pal.wall());
		BlockState shrine = Healing.SHRINE.defaultBlockState().setValue(Shrine.DEDICATION, Shrine.Dedication.LANTERN_WARDEN);
		d.set(0, 1, 0, shrine.trySetValue(BlockStateProperties.HORIZONTAL_FACING, Direction.NORTH));
		for (int x : new int[] {-1, 1}) {
			d.set(x, 1, 1, d.pal.fence());
			d.set(x, 2, 1, d.pal.fence());
		}
		for (int x = -1; x <= 1; x++) {
			for (int z = -1; z <= 1; z++) {
				d.set(x, 3, z, d.pal.woodSlab());
			}
		}
		d.set(-1, 1, 0, candle(random, true));
		d.set(1, 1, 0, candle(random, true));
		for (int x = -2; x <= 2; x += 4) {
			d.prop(x, -1, candle(random, true));
		}
		// behind it, among the ferns, the hatch down to the pit
		for (int x = -1; x <= 1; x++) {
			for (int z = 2; z <= 4; z++) {
				for (int y = -5; y <= -1; y++) {
					d.set(x, y, z, Blocks.AIR.defaultBlockState());
				}
				d.set(x, -6, z, Blocks.COARSE_DIRT.defaultBlockState());
			}
		}
		for (int x = -2; x <= 2; x++) {
			for (int z = 1; z <= 5; z++) {
				if (Math.abs(x) == 2 || z == 1 || z == 5) {
					for (int y = -6; y <= -1; y++) {
						d.set(x, y, z, (random.nextFloat() < 0.3F ? Blocks.MOSSY_COBBLESTONE : Blocks.COBBLESTONE).defaultBlockState());
					}
				}
			}
		}
		for (int x = -1; x <= 1; x++) {
			for (int z = 2; z <= 4; z++) {
				d.set(x, 0, z, x == 0 && z == 2 ? d.pal.trapdoor().setValue(TrapDoorBlock.HALF, Half.TOP).setValue(TrapDoorBlock.FACING, Direction.SOUTH)
					: Blocks.GRASS_BLOCK.defaultBlockState());
				if (!(x == 0 && z == 2) && random.nextFloat() < 0.7F) {
					d.set(x, 1, z, (random.nextBoolean() ? Blocks.FERN : Blocks.SHORT_GRASS).defaultBlockState());
				}
			}
		}
		for (int y = -5; y <= -1; y++) {
			d.set(0, y, 2, Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING, Direction.SOUTH));
		}
		// the pit: chains from its roof, bones in the dirt
		d.set(-1, -1, 4, Blocks.IRON_CHAIN.defaultBlockState());
		d.set(-1, -2, 4, Blocks.IRON_CHAIN.defaultBlockState());
		d.set(1, -1, 4, Blocks.IRON_CHAIN.defaultBlockState());
		d.set(1, -5, 3, TGBlocks.BONE_REMAINS.get().defaultBlockState());
		d.set(-1, -5, 3, TGBlocks.SKULL_PILE.get().defaultBlockState());
		if (random.nextFloat() < PIT_CAPTIVE) {
			Faction home = Captives.nearestSettlement(level.getServer(), at);
			Villager v = Captives.take(level, d.at(0, -5, 4), home, false);
			if (v != null) {
				UnlitCrypts.missed(level, home, v);
			}
		}
		mark(level, at, Kind.FALSE_SHRINE);
		JaymosKingdoms.LOGGER.info("A false shrine stands at {} beside a road: the Unlit's candles draw travellers in, and a pit waits behind it", at);
		return true;
	}

	// ---- looking after them ----------------------------------------------------------------------------------------------

	/** The places that live on: the chapel's tender lights its candles, the mill's hands come at night, scholars' pages go in their crypts. */
	private static void tend(ServerLevel level) {
		for (var e : sites(level).entrySet()) {
			Kind kind = Kind.of(e.getValue());
			if (kind != Kind.HELD_CHAPEL && kind != Kind.BONE_MILL) {
				continue;
			}
			BlockPos at = posOf(e.getKey());
			if (!level.isPositionEntityTicking(at)) {
				continue;
			}
			if (kind == Kind.HELD_CHAPEL) {
				tendChapel(level, at);
			} else {
				millHands(level, at);
			}
		}
		Map<String, Integer> pages = level.getAttachedOrElse(PAGES, Map.of());
		if (!pages.isEmpty()) {
			Map<String, Integer> left = new HashMap<>(pages);
			for (UnlitCrypts.Held h : UnlitCrypts.held(level)) {
				Integer n = left.get(Long.toString(h.key()));
				if (n == null || !level.isLoaded(h.chest()) || !(level.getBlockEntity(h.chest()) instanceof Container c)) {
					continue;
				}
				for (int i = 0; i < n; i++) {
					fill(c, level.getRandom(), lastPage(level.getRandom()));
				}
				left.remove(Long.toString(h.key()));
			}
			level.setAttached(PAGES, Map.copyOf(left));
		}
	}

	/** (p8) Whoever keeps the chapel lights its candles again when they're out, while they're alive and there. */
	private static void tendChapel(ServerLevel level, BlockPos at) {
		AABB room = new AABB(at).inflate(7.0, 4.0, 7.0);
		List<Villager> tenders = level.getEntitiesOfClass(Villager.class, room, v -> v.isAlive() && v.entityTags().contains(TENDER_TAG) && !Downed.isDowned(v));
		if (tenders.isEmpty()) {
			return;
		}
		for (BlockPos p : BlockPos.betweenClosed(at.offset(-7, 0, -7), at.offset(7, 5, 7))) {
			BlockState s = level.getBlockState(p);
			if (s.is(BlockTags.CANDLES) && s.hasProperty(CandleBlock.LIT) && !s.getValue(CandleBlock.LIT) && !s.getValue(BlockStateProperties.WATERLOGGED)) {
				level.setBlock(p, s.setValue(CandleBlock.LIT, true), Block.UPDATE_ALL);
				net.minecraft.world.entity.ai.behavior.BehaviorUtils.setWalkAndLookTargetMemories(tenders.get(0), p.immutable(), 0.5F, 1);
				return;
			}
		}
	}

	/** (p6) At night two wither-dead work the mill's fires; by day they're gone (when nobody's there to see them go). */
	private static void millHands(ServerLevel level, BlockPos at) {
		long time = Math.floorMod(level.getOverworldClockTime(), 24000L);
		boolean night = time >= 13000L && time < 23000L;
		AABB yard = new AABB(at).inflate(MILL_REACH, 8.0, MILL_REACH);
		List<Mob> hands = level.getEntitiesOfClass(Mob.class, yard, m -> m.isAlive() && m.entityTags().contains(HAND_TAG));
		if (!night) {
			if (!Raids.playerNear(level, at, 32.0)) {
				hands.forEach(Mob::discard);
			}
			return;
		}
		if (hands.size() >= MILL_HANDS || Raids.playerNear(level, at, 20.0)) {
			return;
		}
		Mob hand = EntityTypes.WITHER_SKELETON.create(level, EntitySpawnReason.EVENT);
		if (hand == null) {
			return;
		}
		BlockPos stand = at.above();
		hand.snapTo(stand.getX() + 0.5, stand.getY(), stand.getZ() + 0.5, level.getRandom().nextFloat() * 360.0F, 0.0F);
		hand.finalizeSpawn(level, level.getCurrentDifficultyAt(stand), EntitySpawnReason.EVENT, null);
		hand.addTag(HAND_TAG);
		hand.setPersistenceRequired();
		hand.setHomeTo(stand, 8);
		level.addFreshEntity(hand);
	}

	// ---- helpers ---------------------------------------------------------------------------------------------------------

	/** {@code living} dead where it lies: finished by one of {@code by} (so it leaves a body, not a downed man), else plain dead. */
	static void dead(ServerLevel level, LivingEntity living, EntityType<? extends Mob> by) {
		Mob killer = by.create(level, EntitySpawnReason.EVENT);
		if (killer != null) {
			killer.snapTo(living.getX(), living.getY(), living.getZ(), 0.0F, 0.0F);
			PowersCompat.knockOut(level, living, 200);
			PowersCompat.executeBy(level, living, killer);
		}
		if (living.isAlive()) {
			living.kill(level);
		}
	}

	/** A candle stub: black or grey or white, lit or burnt out. */
	static BlockState candle(RandomSource random, boolean lit) {
		Block block = switch (random.nextInt(3)) {
			case 0 -> Blocks.DYED_CANDLE.pick(DyeColor.BLACK);
			case 1 -> Blocks.DYED_CANDLE.pick(DyeColor.GRAY);
			default -> Blocks.CANDLE;
		};
		return block.defaultBlockState().setValue(CandleBlock.CANDLES, 1 + random.nextInt(lit ? 4 : 2)).setValue(CandleBlock.LIT, lit);
	}

	/** {@code state} with its embers out, if it is a smouldering block. */
	static BlockState cold(BlockState state) {
		return state.trySetValue(SmolderingWood.SMOLDERING, false);
	}

	/** The land's gate, from its fence (a spruce fence: a spruce gate). */
	private static BlockState gate(Palette pal) {
		return named(pal.fence(), "_fence", "_fence_gate", Blocks.SPRUCE_FENCE_GATE);
	}

	/** The land's door, from its planks. */
	public static BlockState woodDoor(Palette pal) {
		return named(pal.planks(), "_planks", "_door", Blocks.SPRUCE_DOOR);
	}

	private static BlockState named(BlockState from, String suffix, String to, Block fallback) {
		Identifier id = BuiltInRegistries.BLOCK.getKey(from.getBlock());
		if (id.getPath().endsWith(suffix)) {
			Identifier other = Identifier.fromNamespaceAndPath(id.getNamespace(), id.getPath().substring(0, id.getPath().length() - suffix.length()) + to);
			Block b = BuiltInRegistries.BLOCK.getOptional(other).orElse(null);
			if (b != null) {
				return b.defaultBlockState();
			}
		}
		return fallback.defaultBlockState();
	}

	/** The coffin of the land's wood (The Graveyard's), or null if there isn't one. */
	private static @Nullable Block coffin(Palette pal) {
		Identifier planks = BuiltInRegistries.BLOCK.getKey(pal.planks().getBlock());
		String ns = BuiltInRegistries.BLOCK.getKey(TGBlocks.OAK_COFFIN.get()).getNamespace();
		String wood = planks.getPath().replace("_planks", "");
		return BuiltInRegistries.BLOCK.getOptional(Identifier.fromNamespaceAndPath(ns, wood + "_coffin"))
			.orElse(TGBlocks.SPRUCE_COFFIN.get());
	}

	/** The headstone a graveyard here would use: sandstone in the sands, mossy cobble in wet woods, plain stone elsewhere. */
	private static Block gravestone(ServerLevel level, BlockPos at) {
		String biome = VillageStyles.biome(level, at);
		if (VillageStyles.has(biome, "badlands", "mesa")) {
			return TGBlocks.RED_SANDSTONE_GRAVESTONE.get();
		}
		if (VillageStyles.has(biome, "desert", "beach")) {
			return TGBlocks.SANDSTONE_GRAVESTONE.get();
		}
		if (VillageStyles.has(biome, "jungle", "swamp", "dark", "old_growth")) {
			return TGBlocks.MOSSY_COBBLESTONE_GRAVESTONE.get();
		}
		return level.getRandom().nextBoolean() ? TGBlocks.GRAVESTONE.get() : TGBlocks.COBBLESTONE_GRAVESTONE.get();
	}

	/** A written book of {@code pages} pages, its text the lang lines {@code key}.0, .1, ... */
	static ItemStack book(String title, String author, String key, int pages) {
		ItemStack book = new ItemStack(Items.WRITTEN_BOOK);
		List<Filterable<Component>> text = new ArrayList<>();
		for (int i = 0; i < pages; i++) {
			text.add(Filterable.passThrough(Component.translatable(key + "." + i)));
		}
		book.set(DataComponents.WRITTEN_BOOK_CONTENT, new WrittenBookContent(Filterable.passThrough(title), author, 1, text, true));
		return book;
	}

	/** Puts {@code stacks} in empty slots of {@code c}, scattered. */
	public static void fill(Container c, RandomSource random, ItemStack... stacks) {
		List<Integer> slots = new ArrayList<>();
		for (int i = 0; i < c.getContainerSize(); i++) {
			if (c.getItem(i).isEmpty()) {
				slots.add(i);
			}
		}
		Collections.shuffle(slots, new java.util.Random(random.nextLong()));
		for (int i = 0; i < stacks.length && i < slots.size(); i++) {
			c.setItem(slots.get(i), stacks[i]);
		}
		c.setChanged();
	}

	/**
	 * Lays out one place: local x to the right, z back from its front (which faces {@code facing}), y up from the ground at its
	 * anchor; blocks turned to match ({@link CampBuildings.Placer}), in the land's {@link Palette}.
	 */
	public static final class Draw {
		final ServerLevel level;
		final CampBuildings.Placer p;
		final RandomSource random;
		public final Palette pal;

		private Draw(ServerLevel level, CampBuildings.Placer p, RandomSource random, Palette pal) {
			this.level = level;
			this.p = p;
			this.random = random;
			this.pal = pal;
		}

		public static Draw at(ServerLevel level, BlockPos at, Direction facing, RandomSource random) {
			return fixed(level, at.atY(VillageStyles.groundY(level, at.getX(), at.getZ())), facing, random);
		}

		/** As {@link #at}, its anchor {@code anchor} itself (not moved to the ground there). */
		public static Draw fixed(ServerLevel level, BlockPos anchor, Direction facing, RandomSource random) {
			return new Draw(level, new CampBuildings.Placer(anchor, facing, 0), random, Palette.at(level, anchor));
		}

		/** The world point at local (x, y, z), where block (0, 0, 0) spans 0..1 on each: its middle is (0.5, y, 0.5). */
		public Vec3 local(double x, double y, double z) {
			Direction right = this.p.facing().getClockWise(), back = this.p.facing().getOpposite();
			Vec3 c = Vec3.atBottomCenterOf(this.p.anchor());
			return c.add(right.getStepX() * (x - 0.5) + back.getStepX() * (z - 0.5), y, right.getStepZ() * (x - 0.5) + back.getStepZ() * (z - 0.5));
		}

		/** The world direction a local one points ({@code NORTH} is the front). */
		Direction world(Direction local) {
			return switch (local) {
				case EAST -> this.p.facing().getClockWise();
				case SOUTH -> this.p.facing().getOpposite();
				case WEST -> this.p.facing().getCounterClockWise();
				default -> this.p.facing();
			};
		}

		/** A display's turn (radians) to face local {@code dir}. */
		public float yaw(Direction dir) {
			return (float) Math.toRadians(-this.world(dir).toYRot());
		}

		/** An entity's turn (degrees) to face local {@code dir}. */
		public float yawDegrees(Direction dir) {
			return this.world(dir).toYRot();
		}

		public void stuck(ItemStack stack, Vec3 at, float yaw, float tilt) {
			this.lying(stack, at, yaw, tilt, 0.7F);
		}

		public void stuck(ItemStack stack, Vec3 at, float yaw, float tilt, float scale) {
			this.lying(stack, at, yaw, tilt, scale);
		}

		/** A board of {@code planks} nailed across at {@code at}, turned {@code yaw}, aslant by {@code roll}. */
		public void board(BlockState planks, Vec3 at, float yaw, float roll) {
			Display.BlockDisplay d = new Display.BlockDisplay(EntityTypes.BLOCK_DISPLAY, this.level);
			d.setBlockState(planks);
			Quaternionf turn = new Quaternionf().rotateY(yaw).rotateZ(roll);
			d.setTransformation(new Transformation(new Vector3f(-0.7F, -0.08F, -0.04F).rotate(turn), turn, new Vector3f(1.4F, 0.16F, 0.08F), new Quaternionf()));
			d.setPos(at.x, at.y, at.z);
			d.addTag(PROP_TAG);
			this.level.addFreshEntity(d);
		}

		/** A body wrapped in a white shroud, lying along {@code yaw} at {@code at}. */
		public void shroud(Vec3 at, float yaw) {
			Display.BlockDisplay d = new Display.BlockDisplay(EntityTypes.BLOCK_DISPLAY, this.level);
			d.setBlockState(Blocks.WOOL.pick(DyeColor.WHITE).defaultBlockState());
			Quaternionf turn = new Quaternionf().rotateY(yaw);
			d.setTransformation(new Transformation(new Vector3f(-0.3F, 0.0F, -0.85F).rotate(turn), turn, new Vector3f(0.6F, 0.3F, 1.7F), new Quaternionf()));
			d.setPos(at.x, at.y, at.z);
			d.addTag(PROP_TAG);
			this.level.addFreshEntity(d);
		}

		public BlockPos at(int x, int y, int z) {
			return this.p.at(x, y, z);
		}

		/** The ground's height at (x, z), from the anchor's. */
		public int g(int x, int z) {
			BlockPos c = this.at(x, 0, z);
			return VillageStyles.groundY(this.level, c.getX(), c.getZ()) - this.p.anchor().getY();
		}

		/** The middle of the top of the ground at (x, z). */
		public Vec3 top(int x, int z) {
			return Vec3.atBottomCenterOf(this.at(x, this.g(x, z) + 1, z));
		}

		boolean free(int x, int y, int z) {
			return this.level.getBlockState(this.at(x, y, z)).canBeReplaced();
		}

		public void set(int x, int y, int z, BlockState state) {
			this.set(x, y, z, state, false);
		}

		/** Sets {@code state} (turned) at (x, y, z); if {@code onlyFree}, only where nothing stands. */
		public void set(int x, int y, int z, BlockState state, boolean onlyFree) {
			BlockPos at = this.at(x, y, z);
			if (onlyFree && !this.level.getBlockState(at).canBeReplaced()) {
				return;
			}
			this.level.setBlock(at, this.p.turn(state), Block.UPDATE_ALL);
		}

		/** Sets {@code state} on the ground at (x, z), if the ground there is firm and nothing stands on it; where, or null. */
		@Nullable BlockPos prop(int x, int z, BlockState state) {
			BlockPos at = this.at(x, this.g(x, z) + 1, z);
			if (!this.level.getBlockState(at).canBeReplaced() || !this.level.getFluidState(at).isEmpty()
				|| !this.level.getBlockState(at.below()).isFaceSturdy(this.level, at.below(), Direction.UP)) {
				return null;
			}
			this.level.setBlock(at, this.p.turn(state), Block.UPDATE_ALL);
			return at;
		}

		/** Clears plants, trees and snow over the ground from x0..x1, z0..z1, up to {@code h}. */
		void clear(int x0, int x1, int z0, int z1, int h) {
			for (int x = x0; x <= x1; x++) {
				for (int z = z0; z <= z1; z++) {
					int g = this.g(x, z);
					for (int y = g + 1; y <= g + h; y++) {
						BlockPos at = this.at(x, y, z);
						BlockState s = this.level.getBlockState(at);
						if (!s.isAir() && (s.canBeReplaced() || s.is(BlockTags.LOGS) || s.is(BlockTags.LEAVES))) {
							this.level.setBlock(at, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
						}
					}
				}
			}
		}

		/**
		 * Levels x0..x1, z0..z1 to the anchor's height: the ground at y 0 ({@code floor}, or what's there), filled under where it
		 * is low, cut away above where it is high, cleared up to {@code h}.
		 */
		public void level(int x0, int x1, int z0, int z1, @Nullable BlockState floor, int h) {
			BlockState fill = Blocks.DIRT.defaultBlockState();
			for (int x = x0; x <= x1; x++) {
				for (int z = z0; z <= z1; z++) {
					BlockPos base = this.at(x, 0, z);
					BlockState top = this.level.getBlockState(this.at(x, this.g(x, z), z));
					for (int y = 1; y <= h; y++) {
						BlockPos at = base.above(y);
						if (!this.level.getBlockState(at).isAir()) {
							this.level.setBlock(at, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
						}
					}
					for (int y = -1; y >= -6; y--) {
						BlockPos at = base.above(y);
						BlockState s = this.level.getBlockState(at);
						if (!(s.isAir() || s.canBeReplaced() || !this.level.getFluidState(at).isEmpty() || s.is(BlockTags.LEAVES) || s.is(BlockTags.LOGS))) {
							break;
						}
						this.level.setBlock(at, fill, Block.UPDATE_CLIENTS);
					}
					BlockState ground = floor != null ? floor : top.isAir() || top.canBeReplaced() || top.is(BlockTags.LOGS) || top.is(BlockTags.LEAVES)
						? Blocks.GRASS_BLOCK.defaultBlockState() : top;
					this.level.setBlock(base, ground, Block.UPDATE_CLIENTS);
				}
			}
		}

		/** A heap of {@code state} on the ground at (x, z): {@code high} tall in the middle, a ring of one round it. */
		public void heap(int x, int z, BlockState state, int high) {
			for (int dx = -1; dx <= 1; dx++) {
				for (int dz = -1; dz <= 1; dz++) {
					int tall = dx == 0 && dz == 0 ? high : this.random.nextFloat() < 0.6F ? 1 : 0;
					int g = this.g(x + dx, z + dz);
					for (int y = 1; y <= tall; y++) {
						this.set(x + dx, g + y, z + dz, state, true);
					}
				}
			}
		}

		/** An open coffin of {@code block} lying on the ground, its foot at (x, z), its head toward {@code toward} (local). */
		void coffin(Block block, int x, int z, Direction toward) {
			int hx = x + toward.getStepX(), hz = z + toward.getStepZ();
			int y = Math.max(this.g(x, z), this.g(hx, hz)) + 1;
			if (!this.free(x, y, z) || !this.free(hx, y, hz)) {
				return;
			}
			BlockState s = block.defaultBlockState().trySetValue(SarcophagusBlock.FACING, toward).trySetValue(SarcophagusBlock.OPEN, true);
			this.set(x, y, z, s.trySetValue(SarcophagusBlock.PART, SarcophagusPart.FOOT));
			this.set(hx, y, hz, s.trySetValue(SarcophagusBlock.PART, SarcophagusPart.HEAD));
		}

		/** A prop that isn't a block: {@code stack} shown at {@code at}, turned {@code yaw}, tipped {@code tilt}, at {@code scale}. */
		void lying(ItemStack stack, Vec3 at, float yaw, float tilt, float scale) {
			Display.ItemDisplay d = new Display.ItemDisplay(EntityTypes.ITEM_DISPLAY, this.level);
			d.setItemStack(stack);
			d.setItemTransform(ItemDisplayContext.FIXED);
			d.setTransformation(new Transformation(new Vector3f(), new Quaternionf().rotateY(yaw).rotateX(tilt), new Vector3f(scale), new Quaternionf()));
			d.setPos(at.x, at.y, at.z);
			d.addTag(PROP_TAG);
			this.level.addFreshEntity(d);
		}
	}
}

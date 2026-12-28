package com.jaymoskingdoms;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.WallSignBlock;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.entity.SignText;
import net.minecraft.world.level.block.entity.SignTextSlot;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The great travelling shop (Andy's shop picks, 2026-12-27: counters and goods on show in every shop first, "then one great
 * travelling shop", a caravan hall on wheels that camps outside a town for a few days). A hall you climb into: a barrel
 * roof of striped canvas on a wagon's bed, a long counter down one side and four traders behind it, each with a trade of
 * the {@link StoreKind storefronts}' and {@link StoreStock a few things from far away} no town's shop has. All of it is
 * sold in the {@link ShopWindow}.
 *
 * <p>It pulls in by day outside a realm's town a player is in or near, on open flat ground beyond the walls and out of
 * sight, and a bell is heard. After {@link #STAY} it packs up when nobody's near, and turns up outside another town a few
 * days later. Nothing is dug or levelled for it, and only its own blocks go when it does. Townsfolk can be asked the way
 * to it, or to a trade their own town has no shop for ({@link Directions}).
 */
final class CaravanHall {
	/** How long it camps, and how long it's on the road between towns (ticks). */
	static final long STAY = 72000L, ROAD = 36000L, ROAD_MORE = 48000L;
	private static final int EVERY = 200;
	/** A player this near a town's seat brings it there; nobody comes or goes with a player this near the hall. */
	private static final double TOWN = 200.0, SEEN = 40.0;
	/** It camps this far beyond the town's outermost building or gate. */
	private static final int CLEAR = 14, TRIES = 16;
	/** Its size, before turning: the pole at x 0, the steps at x 17, the wheels at z 0 and 8. */
	private static final int W = 18, D = 9, H = 9, MID_X = 9, MID_Z = 4;
	static final String TAG = "jaymoskingdoms.caravan_hall";
	/** Its traders, along the counter: where each stands and what they deal in. */
	private static final StoreKind[] KINDS = {StoreKind.GENERAL, StoreKind.ARMS, StoreKind.PAWN, StoreKind.JEWELS};
	private static final int[] STANDS = {3, 6, 9, 12};
	private static final int QUIET = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS;

	/** The hall, camped: the town, its corner and turn, when it packs up, and each block of it. */
	record Visit(int town, BlockPos at, Rotation turn, long until, List<Long> blocks) {
		static final Codec<Visit> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.INT.fieldOf("town").forGetter(Visit::town),
				BlockPos.CODEC.fieldOf("at").forGetter(Visit::at),
				Rotation.CODEC.fieldOf("turn").forGetter(Visit::turn),
				Codec.LONG.fieldOf("until").forGetter(Visit::until),
				Codec.LONG.listOf().fieldOf("blocks").forGetter(Visit::blocks))
			.apply(i, Visit::new));

		BlockPos middle() {
			return spot(this.at, this.turn, MID_X, 3, MID_Z);
		}

		/** The ground before its steps. */
		BlockPos door() {
			return spot(this.at, this.turn, W, 0, MID_Z);
		}
	}

	/** Where it is (and any it couldn't take down yet, nobody having been back that way), the town it last left, when it next pulls in. */
	record Book(List<Visit> visits, int last, long next) {
		static final Book EMPTY = new Book(List.of(), -1, 0L);
		static final Codec<Book> CODEC = RecordCodecBuilder.create(i -> i.group(
				Visit.CODEC.listOf().optionalFieldOf("visits", List.of()).forGetter(Book::visits),
				Codec.INT.optionalFieldOf("last", -1).forGetter(Book::last),
				Codec.LONG.optionalFieldOf("next", 0L).forGetter(Book::next))
			.apply(i, Book::new));
	}

	private static final AttachmentType<Book> BOOK = AttachmentRegistry.create(JaymosKingdoms.id("caravan_hall"), b -> b.persistent(Book.CODEC));

	private CaravanHall() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(CaravanHall::tick);
	}

	/** {@code v} is one of the hall's traders. */
	static boolean is(Villager v) {
		return v.entityTags().contains(TAG);
	}

	/** The hall, if it's camped outside {@code f}'s town and trading, or null. */
	static @Nullable Visit at(ServerLevel level, Faction f) {
		long now = level.getGameTime();
		return level.getAttachedOrElse(BOOK, Book.EMPTY).visits().stream().filter(v -> v.town() == f.id() && v.until() > now).findFirst().orElse(null);
	}

	/** Whether one of its traders deals in {@code kind}. */
	static boolean deals(StoreKind kind) {
		return List.of(KINDS).contains(kind);
	}

	// ---- coming and going ---------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % EVERY != 0) {
			return;
		}
		ServerLevel level = server.overworld();
		Book book = level.getAttachedOrElse(BOOK, Book.EMPTY);
		long now = level.getGameTime();
		if (book.next() == 0L) {
			level.setAttached(BOOK, new Book(book.visits(), book.last(), now + ROAD / 2 + level.getRandom().nextInt((int)ROAD_MORE)));
			return;
		}
		boolean camped = false;
		for (Visit v : book.visits()) {
			if (v.until() > now) {
				camped = true;
				if (level.isPositionEntityTicking(v.middle())) {
					restock(level, v);
				}
			} else if (loaded(level, v.at(), v.turn()) && level.isPositionEntityTicking(v.middle()) && !seen(level, v.middle())) {
				strike(level, v);
				List<Visit> left = new ArrayList<>(book.visits());
				left.remove(v);
				level.setAttached(BOOK, new Book(List.copyOf(left), v.town(), Math.max(book.next(), now + ROAD + level.getRandom().nextInt((int)ROAD_MORE))));
				return;
			}
		}
		if (camped || now < book.next() || !level.isBrightOutside() || level.isThundering()) {
			return;
		}
		for (ServerPlayer player : level.players()) {
			Faction f = player.isSpectator() ? null : Factions.realmNear(server, player.blockPosition(), TOWN);
			if (f == null || f.fallen() || f.id() == book.last() || Economy.underAttack(server, f) || book.visits().stream().anyMatch(v -> v.town() == f.id())) {
				continue;
			}
			Visit v = pullIn(level, f, now + STAY);
			if (v != null) {
				List<Visit> more = new ArrayList<>(book.visits());
				more.add(v);
				level.setAttached(BOOK, new Book(List.copyOf(more), f.id(), now + STAY + ROAD));
				level.playSound(null, v.middle(), SoundEvents.BELL_BLOCK, SoundSource.NEUTRAL, 6.0F, 0.7F);
				return;
			}
		}
	}

	private static boolean seen(ServerLevel level, BlockPos pos) {
		return level.players().stream().anyMatch(p -> !p.isSpectator() && p.blockPosition().closerThan(pos, SEEN));
	}

	/** Somewhere to camp outside {@code f}'s town, and the hall put up there; null if there's no room just now. */
	private static @Nullable Visit pullIn(ServerLevel level, Faction f, long until) {
		RandomSource random = level.getRandom();
		float first = random.nextFloat() * Mth.TWO_PI;
		for (int i = 0; i < TRIES; i++) {
			double a = first + i * Mth.TWO_PI / TRIES, dx = Math.cos(a), dz = Math.sin(a);
			double out = edge(level, f, dx, dz) + CLEAR + MID_X;
			BlockPos mid = BlockPos.containing(f.seat().getX() + dx * out, f.seat().getY(), f.seat().getZ() + dz * out);
			// (its steps toward the town)
			Rotation turn = turn(Direction.getApproximateNearest(-dx, 0.0, -dz));
			BlockPos corner = mid.subtract(new BlockPos(MID_X, 0, MID_Z).rotate(turn));
			BlockPos at = seen(level, mid) ? null : site(level, f, corner, turn);
			if (at != null) {
				return pitch(level, f.id(), at, turn, until);
			}
		}
		return null;
	}

	/** How far {@code f}'s town reaches from its seat that way: past its buildings, and the end of a gate's causeway if a wall rings it. */
	private static double edge(ServerLevel level, Faction f, double dx, double dz) {
		double far = 32.0;
		for (Works.Built b : Works.of(level.getServer(), f.id()).built()) {
			for (int x : new int[] {b.min().getX(), b.max().getX()}) {
				for (int z : new int[] {b.min().getZ(), b.max().getZ()}) {
					double rx = x - f.seat().getX(), rz = z - f.seat().getZ();
					// (only what lies that way)
					if (Math.abs(rx * dz - rz * dx) < 24.0) {
						far = Math.max(far, rx * dx + rz * dz);
					}
				}
			}
		}
		BlockPos gate = CityWalls.gateway(level, f.seat(), BlockPos.containing(f.seat().getX() + dx * 200.0, f.seat().getY(), f.seat().getZ() + dz * 200.0));
		return Math.max(far, Math.sqrt(gate.distSqr(f.seat().atY(gate.getY()))));
	}

	/** {@code corner} at the height to pitch it, if its ground is loaded, open, natural, dry and all but level, and nobody's built there. */
	private static @Nullable BlockPos site(ServerLevel level, Faction f, BlockPos corner, Rotation turn) {
		if (!loaded(level, corner, turn) || !level.isPositionEntityTicking(spot(corner, turn, MID_X, 0, MID_Z))) {
			return null;
		}
		int low = Integer.MAX_VALUE, high = Integer.MIN_VALUE;
		for (int x = -1; x <= W; x++) {
			for (int z = -1; z <= D; z++) {
				BlockPos top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING, spot(corner, turn, x, 0, z));
				if (!WaysideInns.natural(level.getBlockState(top.below())) || !level.getFluidState(top.below()).isEmpty() || !level.getFluidState(top).isEmpty()) {
					return null;
				}
				low = Math.min(low, top.getY());
				high = Math.max(high, top.getY());
			}
		}
		BlockPos at = corner.atY(high);
		AABB room = AABB.encapsulatingFullBlocks(spot(at, turn, -3, -2, -3), spot(at, turn, W + 2, H, D + 2));
		return high - low > 1 || Works.of(level.getServer(), f.id()).built().stream().anyMatch(b -> AABB.encapsulatingFullBlocks(b.min(), b.max()).intersects(room)) ? null : at;
	}

	private static boolean loaded(ServerLevel level, BlockPos at, Rotation turn) {
		return Loaded.made(level, spot(at, turn, -2, 0, -2), spot(at, turn, W + 1, 0, D + 1));
	}

	/** A place in the hall as it's drawn, in the world. */
	private static BlockPos spot(BlockPos at, Rotation turn, int x, int y, int z) {
		return at.offset(new BlockPos(x, y, z).rotate(turn));
	}

	/** The turn that brings its steps (drawn to the east) round to {@code toward}. */
	private static Rotation turn(Direction toward) {
		for (Rotation r : Rotation.values()) {
			if (r.rotate(Direction.EAST) == toward) {
				return r;
			}
		}
		return Rotation.NONE;
	}

	/** Puts it up with its corner at {@code at}, and its traders behind the counter. */
	static Visit pitch(ServerLevel level, int town, BlockPos at, Rotation turn, long until) {
		List<Long> put = new ArrayList<>();
		List<BlockPos> joins = new ArrayList<>();
		// (the grass and flowers under it pressed flat, both halves of a tall one)
		for (int y = 1; y >= 0; y--) {
			for (int x = 0; x < W; x++) {
				for (int z = 0; z < D; z++) {
					BlockPos pos = spot(at, turn, x, y, z);
					if (!level.getBlockState(pos).isAir() && level.getBlockState(pos).canBeReplaced()) {
						level.setBlock(pos, Blocks.AIR.defaultBlockState(), QUIET);
					}
				}
			}
		}
		for (Blueprint.Placement p : design().blocks()) {
			BlockPos pos = at.offset(p.offset().rotate(turn));
			// (chocks and a mounting block where the ground's a step lower)
			if (p.offset().getY() == 0 && level.getBlockState(pos.below()).canBeReplaced()) {
				level.setBlock(pos.below(), Blocks.DARK_OAK_PLANKS.defaultBlockState(), QUIET);
				put.add(pos.below().asLong());
			}
			if (!level.getBlockState(pos).canBeReplaced()) {
				continue;
			}
			level.setBlock(pos, p.state().rotate(turn), QUIET);
			put.add(pos.asLong());
			if (p.state().hasProperty(BlockStateProperties.NORTH)) {
				joins.add(pos);
			}
		}
		for (BlockPos pos : joins) {
			level.setBlock(pos, Block.updateFromNeighbourShapes(level.getBlockState(pos), level, pos), Block.UPDATE_CLIENTS);
		}
		BlockPos board = spot(at, turn, 15, 4, 2);
		if (level.getBlockEntity(board) instanceof SignBlockEntity sign) {
			Component[] rows = {Component.empty(), Component.translatable("caravan_hall.jaymoskingdoms.sign.0"), Component.translatable("caravan_hall.jaymoskingdoms.sign.1"), Component.empty()};
			List<Component> text = List.of(rows);
			sign.setText(new SignText(text, text, DyeColor.YELLOW, false), SignTextSlot.FRONT);
			sign.setWaxed(true);
			level.sendBlockUpdated(board, sign.getBlockState(), sign.getBlockState(), Block.UPDATE_CLIENTS);
		}
		Visit visit = new Visit(town, at, turn, until, List.copyOf(put));
		for (int i = 0; i < KINDS.length; i++) {
			BlockPos stand = spot(at, turn, STANDS[i], 3, 6);
			var trade = BuiltInRegistries.VILLAGER_PROFESSION.getOrThrow(Storefronts.trade(KINDS[i]));
			Villager v = McaCompat.visitor(level, Vec3.atBottomCenterOf(stand), trade.value(), false);
			if (v == null) {
				continue;
			}
			HearthVillages.keepTrade(v, trade);
			v.addTag(TAG);
			v.setPersistenceRequired();
			v.setHomeTo(stand, 1);
			StoreStock.fill(level, null, KINDS[i], v);
		}
		return visit;
	}

	private static List<Villager> traders(ServerLevel level, Visit visit) {
		return level.getEntitiesOfClass(Villager.class, new AABB(visit.middle()).inflate(24.0), v -> v.isAlive() && is(v));
	}

	private static void restock(ServerLevel level, Visit visit) {
		for (Villager v : traders(level, visit)) {
			StoreKind kind = Storefronts.kind(v);
			if (kind != null && !v.isTrading()) {
				StoreStock.fill(level, null, kind, v);
			}
		}
	}

	/** Packs it up: its traders gone, and what of it still stands. */
	static void strike(ServerLevel level, Visit visit) {
		traders(level, visit).forEach(Villager::discard);
		Set<Block> own = new HashSet<>(Set.of(Blocks.DARK_OAK_PLANKS));
		design().blocks().forEach(p -> own.add(p.state().getBlock()));
		// (from the top down, so nothing hanging is left for a moment on nothing)
		for (int i = visit.blocks().size() - 1; i >= 0; i--) {
			BlockPos pos = BlockPos.of(visit.blocks().get(i));
			if (own.contains(level.getBlockState(pos).getBlock())) {
				level.setBlock(pos, Blocks.AIR.defaultBlockState(), QUIET);
			}
		}
	}

	// ---- what it looks like -------------------------------------------------------------------------------------------

	/** The hall, its pole to the west and its steps to the east: dark oak bed and wheels, spruce sides, a striped canvas roof. */
	static Blueprint design() {
		Buildings.Sketch s = new Buildings.Sketch("caravan_hall", W, D, H);
		BlockState beam = Blocks.STRIPPED_DARK_OAK_LOG.defaultBlockState(), plank = Blocks.SPRUCE_PLANKS.defaultBlockState();
		BlockState stripe = Blocks.WOOL.pick(DyeColor.CYAN).defaultBlockState(), pale = Blocks.WOOL.pick(DyeColor.YELLOW).defaultBlockState();
		// the bed: two beams, the pole, the floor, a gallery at the back
		for (int x = 1; x <= 14; x++) {
			s.set(x, 1, 2, Buildings.Sketch.lying(beam, Direction.Axis.X));
			s.set(x, 1, 6, Buildings.Sketch.lying(beam, Direction.Axis.X));
			for (int z = 1; z <= 7; z++) {
				s.set(x, 2, z, z == 1 || z == 7 ? Blocks.DARK_OAK_PLANKS.defaultBlockState() : plank);
			}
		}
		s.set(0, 1, MID_Z, Buildings.Sketch.lying(beam, Direction.Axis.X));
		for (int x : new int[] {4, 11}) {
			// (its axles)
			for (int z = 1; z <= 7; z++) {
				s.set(x, 1, z, Buildings.Sketch.lying(beam, Direction.Axis.Z));
			}
			wheel(s, x, 0);
			wheel(s, x, 8);
		}
		// its sides, and the two ends
		for (int x = 1; x <= 14; x++) {
			boolean post = x == 1 || x == 14 || x == 5 || x == 10;
			for (int z = 1; z <= 7; z++) {
				if (x > 1 && x < 14 && z > 1 && z < 7) {
					continue;
				}
				boolean side = z == 1 || z == 7;
				for (int y = 3; y <= (side ? 5 : 6); y++) {
					s.set(x, y, z, side && post ? beam : side && y == 4 && x % 5 >= 2 && x % 5 <= 3 ? Blocks.GLASS_PANE.defaultBlockState() : plank);
				}
			}
		}
		for (int x = 1; x <= 14; x++) {
			BlockState cloth = (x / 2) % 2 == 0 ? stripe : pale;
			for (int z = 1; z <= 7; z++) {
				s.set(x, z <= 2 || z >= 6 ? 6 : 7, z, cloth);
			}
			s.set(x, 7, 2, cloth);
			s.set(x, 7, 6, cloth);
		}
		// the way in, and its steps
		s.door(14, 3, MID_Z, Direction.EAST, Blocks.SPRUCE_DOOR);
		for (int z = 3; z <= 5; z++) {
			for (int step = 0; step < 3; step++) {
				s.set(15 + step, 2 - step, z, Buildings.Sketch.facing(Blocks.SPRUCE_STAIRS, Direction.WEST));
			}
		}
		s.set(15, 4, 2, Blocks.SPRUCE_WALL_SIGN.defaultBlockState().setValue(WallSignBlock.FACING, Direction.EAST));
		for (int z : new int[] {2, 6}) {
			s.set(17, 0, z, Blocks.DARK_OAK_FENCE.defaultBlockState());
			s.set(17, 1, z, Blocks.LANTERN.defaultBlockState());
		}
		// a canvas porch over the steps with a light under it, and the driver's bench at the front
		for (int z = 2; z <= 6; z++) {
			s.set(15, 6, z, stripe);
		}
		s.set(15, 5, 6, Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, true));
		for (int z = 3; z <= 5; z++) {
			s.set(0, 2, z, Buildings.Sketch.facing(Blocks.SPRUCE_STAIRS, Direction.EAST));
		}
		// the counter down the south side, the traders behind it, and the goods along the north
		for (int x = 2; x <= 13; x++) {
			s.set(x, 3, 5, x % 3 == 1 ? Blocks.CHISELED_BOOKSHELF.defaultBlockState() : Blocks.DARK_OAK_PLANKS.defaultBlockState());
			s.set(x, 3, 3, x == 13 ? Blocks.AIR.defaultBlockState() : Blocks.CARPET.pick(DyeColor.YELLOW).defaultBlockState());
			s.set(x, 3, 4, Blocks.CARPET.pick(DyeColor.CYAN).defaultBlockState());
		}
		s.set(5, 4, 5, Blocks.POTTED_FERN.defaultBlockState());
		s.set(8, 4, 5, Blocks.DECORATED_POT.defaultBlockState());
		s.set(11, 4, 5, Blocks.AMETHYST_CLUSTER.defaultBlockState());
		Block[] wares = {Blocks.HAY_BLOCK, Blocks.BOOKSHELF, Blocks.WOOL.pick(DyeColor.RED), Blocks.PUMPKIN, Blocks.BOOKSHELF, Blocks.HONEYCOMB_BLOCK, Blocks.WOOL.pick(DyeColor.PURPLE),
			Blocks.MELON, Blocks.BOOKSHELF, Blocks.HAY_BLOCK};
		for (int i = 0; i < wares.length; i++) {
			s.set(2 + i, 3, 2, wares[i].defaultBlockState());
		}
		for (int x : new int[] {4, 7, 10}) {
			s.set(x, 6, MID_Z, Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, true));
		}
		return s.done();
	}

	/** A spoked wheel three across, its hub at {@code x}. */
	private static void wheel(Buildings.Sketch s, int x, int z) {
		s.set(x, 1, z, Buildings.Sketch.lying(Blocks.STRIPPED_SPRUCE_LOG.defaultBlockState(), Direction.Axis.Z));
		for (int y = 0; y <= 2; y += 2) {
			s.set(x, y, z, Blocks.DARK_OAK_PLANKS.defaultBlockState());
			for (int k = -1; k <= 1; k += 2) {
				s.set(x + k, y, z, Buildings.Sketch.facing(Blocks.DARK_OAK_STAIRS, k < 0 ? Direction.EAST : Direction.WEST).setValue(StairBlock.HALF, y == 0 ? Half.TOP : Half.BOTTOM));
			}
		}
		s.set(x - 1, 1, z, Blocks.DARK_OAK_PLANKS.defaultBlockState());
		s.set(x + 1, 1, z, Blocks.DARK_OAK_PLANKS.defaultBlockState());
	}
}

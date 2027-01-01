package com.jaymoskingdoms.world.woodland;

import com.jaymoskingdoms.Careers;
import com.jaymoskingdoms.Factions;
import com.jaymoskingdoms.player.skills.FaithExtras;
import com.jaymoskingdoms.fight.blasts.FarHeard;
import com.jaymoskingdoms.Gatherers;
import com.jaymoskingdoms.Holds;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.Loaded;
import com.jaymoskingdoms.Placed;
import com.jaymoskingdoms.Works;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.AttackBlockCallback;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.SaplingBlock;
import net.minecraft.world.level.block.LevelEvent;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.levelgen.Heightmap;
import org.jspecify.annotations.Nullable;

/**
 * Living trees (0.5.4), our own take on the idea behind Dynamic Trees (none of its code or art): trees in the Overworld
 * <b>grow up</b>, <b>come down whole</b>, and <b>seed themselves</b>.
 * <ul>
 * <li><b>Growing</b>: a sapling ready to grow ({@code SaplingBlockMixin}) doesn't become a full tree at once. It sprouts
 * a sapling tree (a two-log stem and a tuft of leaves), which grows into a young tree (four logs, a small crown), and
 * only then into the full tree its kind grows (the game's own tree, so every kind keeps its shape). Each step takes
 * {@link #GROW_TICKS} or so in loaded land, and needs light and room. Two-by-two trees (dark oak, big spruce, big
 * jungle) and anything that isn't a plain {@code *_sapling} grow as before. Growing trees are kept on the Overworld.</li>
 * <li><b>Felling</b>: cut a log of a tree (a trunk under living leaves, not a building's logs) and everything above the
 * cut comes down, logs and the leaves they held, and (0.5.9) it topples over whole, away from the
 * cutter, breaking apart where it lands and giving its wood there ({@link FallingTree}). (0.5.25) As in HT's TreeChop,
 * it takes chops, not one break: each stroke at a log cracks it deeper ({@link ChoppedLog}), and the tree comes down on the
 * chop that makes up what its size needs ({@link #needed}); the axe takes a point of wear per chop. Sneak to break one
 * log only. Woodcutters chop and fell the same way ({@link Gatherers}). (0.7.11) As in Physical Falling Trees, it falls
 * to its heavier side (or away from the cutter if it's even), strikes what's in its way as hard as it's moving, angers
 * the bees of any nest in it, and comes to rest as real blocks lying on the ground: its logs on their side, its leaves
 * withering away ({@link FallingTree}).</li>
 * <li><b>Seeding</b>: now and then, round each player, a grown tree drops a sapling of its kind on open grass a few
 * blocks off, where the wood isn't already thick, so forests slowly spread (and grow up as above). Never in a
 * settlement's buildings or plots.</li>
 * </ul>
 * Sleeping through a night ({@link Nights}) grows them on as well.
 */
public final class Trees {
	/**
	 * A growing tree's step takes this long, and up to this much more at random (ticks). Twice what it was: farms grow at
	 * half speed (the GT New Horizons picks, with Kitchen's slow saplings).
	 */
	static final int GROW_TICKS = 12000, GROW_JITTER = 8000;
	/** How often growing trees are looked at, and the light one needs. */
	static final int CHECK_TICKS = 100, LIGHT = 9;
	/** Steps: a sapling tree, a young tree; after that, the full tree. */
	static final int SPROUT = 1, YOUNG = 2;
	/** A felled tree: the most logs, how far from the cut they spread, the most leaves. */
	static final int FELL_MOST = 200, FELL_SPREAD = 8, LEAVES_MOST = 600;
	/** Seeding: tried this often round each player, this far, with this chance; a sapling lands this far from its tree. */
	static final int SEED_TICKS = 400, SEED_RANGE = 32, SEED_NEAR = 3, SEED_FAR = 7;
	static final float SEED_CHANCE = 0.35F;
	/** No seedling where there are this many logs within {@link #CROWD_RANGE} already. */
	static final int CROWDED = 3, CROWD_RANGE = 3;
	/**
	 * (0.5.25) How steeply the chops a tree needs rise with its size (TreeChop's logarithmic count): bigger trees take
	 * more chops, but fewer per log. 0 would be one chop for any tree; very large, a chop per log.
	 */
	static final double CHOP_SCALE = 10.0;
	/** (0.5.59) Leaves broken by hand: the chance of a stick, for the first hand axe (3 flint and a stick). */
	static final float LEAF_STICK_CHANCE = 0.12F;
	/** (0.7.502) Nether wart blocks (the huge fungi's caps) broken by hand: the chance of a stick, so a Nether start can make its first tools. */
	static final float WART_STICK_CHANCE = 0.15F;

	/**
	 * (0.7.586) Andy: "explosions / heavy impacts can fell trees too". A blast of at least this radius fells trees within
	 * {@link #BLAST_REACH} times its radius (at most {@link #BLAST_REACH_MOST} blocks): one at its heart nearly always
	 * ({@link #BLAST_FELL}), less often further off, away from the blast; at most {@link #BLAST_MOST} trees, each of no more
	 * than {@link #BLAST_LOGS} logs per block of radius. A tree it leaves standing on nothing always falls.
	 */
	static final float BLAST_SMALLEST = 2.0F, BLAST_REACH = 2.0F, BLAST_REACH_MOST = 12.0F, BLAST_FELL = 0.9F;
	static final int BLAST_MOST = 6, BLAST_LOGS = 8;

	/** A growing tree: its foot, its sapling, its step, when it next grows. */
	record Growing(BlockPos pos, String sapling, int stage, long next) {
		static final Codec<Growing> CODEC = RecordCodecBuilder.create(i -> i.group(
				BlockPos.CODEC.fieldOf("pos").forGetter(Growing::pos),
				Codec.STRING.fieldOf("sapling").forGetter(Growing::sapling),
				Codec.INT.fieldOf("stage").forGetter(Growing::stage),
				Codec.LONG.fieldOf("next").forGetter(Growing::next))
			.apply(i, Growing::new));
	}

	public static final AttachmentType<List<Growing>> GROWING = AttachmentRegistry.create(JaymosKingdoms.id("growing_trees"),
		builder -> builder.persistent(Growing.CODEC.listOf()));

	/** (set while a grown-up sapling grows the game's own tree, so the mixin lets it) */
	private static boolean growingUp;

	private Trees() {
	}

	private static final Identifier CHOPPING = Identifier.fromNamespaceAndPath(JaymosKingdoms.MOD_ID, "chopping");

	public static void register() {
		ServerTickEvents.END_SERVER_TICK.register(Trees::tick);
		// (0.7.638) Felled's trees knock over the trees they fall into, as ours do
		FelledCompat.register();
		// (0.7.628) before anyone else's, so a chop in progress isn't taken for a log broken whole (Felled fells on those)
		PlayerBlockBreakEvents.BEFORE.register(CHOPPING, Trees::breaking);
		PlayerBlockBreakEvents.BEFORE.addPhaseOrdering(CHOPPING, net.fabricmc.fabric.api.event.Event.DEFAULT_PHASE);
		// (0.5.59) said as soon as a bare hand starts on wood, not after the long, empty punch
		AttackBlockCallback.EVENT.register((player, level, hand, pos, direction) -> {
			if (!level.isClientSide() && needsAxe(player, level.getBlockState(pos))) {
				player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.needs_axe").withStyle(ChatFormatting.GRAY));
			}
			return InteractionResult.PASS;
		});
		PlayerBlockBreakEvents.AFTER.register((level, player, pos, state, be) -> {
			// (0.7.586) the trunk's last log out from under a tree (broken whole, not chopped): it comes down by itself
			if (level instanceof ServerLevel server && state.is(BlockTags.LOGS)) {
				unsupported(server, pos, state);
			}
			if (level instanceof ServerLevel server && !player.isCreative() && state.getBlock() instanceof LeavesBlock
				&& !state.getValue(LeavesBlock.PERSISTENT) && player.getMainHandItem().isEmpty()
				&& server.getRandom().nextFloat() < LEAF_STICK_CHANCE) {
				Block.popResource(server, pos, new ItemStack(Items.STICK));
			} else if (level instanceof ServerLevel wart && !player.isCreative() && (state.is(Blocks.NETHER_WART_BLOCK) || state.is(Blocks.WARPED_WART_BLOCK))
				&& player.getMainHandItem().isEmpty() && wart.getRandom().nextFloat() < WART_STICK_CHANCE) {
				// (0.7.502) Andy: a start in the Nether could only go on by stealing a piglin's axe. The huge fungi's wart
				// caps are its leaves: torn by hand they give a dry stalk now and then, the stick a flint knife wants.
				Block.popResource(wart, pos, new ItemStack(Items.STICK));
			}
		});
	}

	// ---- the kinds --------------------------------------------------------------------------------------------------

	/** A sapling's wood ("oak" for oak_sapling), or null for one that isn't a plain {@code *_sapling}. */
	private static @Nullable String wood(Block sapling) {
		String name = BuiltInRegistries.BLOCK.getKey(sapling).getPath();
		return name.endsWith("_sapling") ? name.substring(0, name.length() - "_sapling".length()) : null;
	}

	private static Block named(String name) {
		return BuiltInRegistries.BLOCK.getValue(Identifier.withDefaultNamespace(name));
	}

	// ---- growing ----------------------------------------------------------------------------------------------------

	private static List<Growing> growing(MinecraftServer server) {
		return Factions.level(server).getAttachedOrElse(GROWING, List.<Growing>of());
	}

	private static void store(MinecraftServer server, List<Growing> list) {
		Factions.level(server).setAttached(GROWING, List.copyOf(list));
	}

	/** It's one of the trees still growing up (not to be felled for wood yet). */
	public static boolean young(MinecraftServer server, BlockPos foot) {
		for (Growing g : growing(server)) {
			if (g.pos().equals(foot)) {
				return true;
			}
		}
		return false;
	}

	/**
	 * A sapling is ready to grow ({@code SaplingBlockMixin}): in the Overworld, a plain single sapling sprouts a sapling
	 * tree instead (true: the game's growth is skipped). False lets the game grow it as ever.
	 */
	public static boolean sprout(ServerLevel level, BlockPos pos, BlockState state) {
		if (growingUp || level != Factions.level(level.getServer()) || !(state.getBlock() instanceof SaplingBlock)) {
			return false;
		}
		String wood = wood(state.getBlock());
		if (wood == null || wood.equals("dark_oak") || wood.equals("pale_oak") || named(wood + "_log") == Blocks.AIR || named(wood + "_leaves") == Blocks.AIR) {
			return false;
		}
		for (Direction d : Direction.Plane.HORIZONTAL) {
			if (level.getBlockState(pos.relative(d)).is(state.getBlock())) {
				// (two by two: a big tree, grown as ever)
				return false;
			}
		}
		if (!shape(level, pos, wood, SPROUT, true)) {
			return true;
		}
		List<Growing> list = new ArrayList<>(growing(level.getServer()));
		list.removeIf(g -> g.pos().equals(pos));
		list.add(new Growing(pos.immutable(), BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString(), SPROUT,
			level.getGameTime() + GROW_TICKS + level.getRandom().nextInt(GROW_JITTER)));
		store(level.getServer(), list);
		level.playSound(null, pos, SoundEvents.GRASS_PLACE, SoundSource.BLOCKS, 0.8F, 1.2F);
		return true;
	}

	/** Lays a growing tree's step at {@code foot} (true), or false if something's in the way (nothing laid then, when {@code check}). */
	private static boolean shape(ServerLevel level, BlockPos foot, String wood, int stage, boolean check) {
		BlockState log = named(wood + "_log").defaultBlockState();
		BlockState leaves = named(wood + "_leaves").defaultBlockState();
		int logs = stage == SPROUT ? 2 : 4;
		List<BlockPos> crown = crown(foot, stage);
		if (check) {
			for (int y = 1; y < logs; y++) {
				if (!room(level, foot.above(y))) {
					return false;
				}
			}
		}
		for (int y = 0; y < logs; y++) {
			level.setBlock(foot.above(y), log, Block.UPDATE_ALL);
		}
		// leaves nearest the trunk first, each knowing how far it is from wood (so none of them wither)
		crown.sort(Comparator.comparingDouble(p -> p.distSqr(foot.above(logs - 1))));
		for (BlockPos p : crown) {
			if (room(level, p)) {
				level.setBlock(p, leaves.setValue(LeavesBlock.DISTANCE, distance(level, p)), Block.UPDATE_ALL);
			}
		}
		return true;
	}

	/** A step's leaves: a sapling tree's tuft round and over its top; a young tree's small crown. */
	private static List<BlockPos> crown(BlockPos foot, int stage) {
		List<BlockPos> out = new ArrayList<>();
		if (stage == SPROUT) {
			BlockPos top = foot.above(1);
			for (Direction d : Direction.Plane.HORIZONTAL) {
				out.add(top.relative(d));
			}
			out.add(top.above());
			return out;
		}
		BlockPos top = foot.above(3);
		for (int dy = -1; dy <= 1; dy++) {
			int r = dy == 1 ? 1 : 2;
			for (int dx = -r; dx <= r; dx++) {
				for (int dz = -r; dz <= r; dz++) {
					if ((dx == 0 && dz == 0) || (Math.abs(dx) == 2 && Math.abs(dz) == 2) || (dy == -1 && Math.abs(dx) + Math.abs(dz) > 2)) {
						continue;
					}
					out.add(top.offset(dx, dy, dz));
				}
			}
		}
		out.add(top.above(2));
		return out;
	}

	private static boolean room(ServerLevel level, BlockPos p) {
		BlockState s = level.getBlockState(p);
		return s.isAir() || (s.canBeReplaced() && s.getFluidState().isEmpty());
	}

	private static int distance(ServerLevel level, BlockPos p) {
		int best = LeavesBlock.DECAY_DISTANCE;
		for (Direction d : Direction.values()) {
			BlockState n = level.getBlockState(p.relative(d));
			if (n.is(BlockTags.LOGS)) {
				return 1;
			}
			if (n.getBlock() instanceof LeavesBlock) {
				best = Math.min(best, n.getValue(LeavesBlock.DISTANCE) + 1);
			}
		}
		return best;
	}

	/** Clears a growing tree's step (its own logs and living leaves) from {@code foot}, the sapling left in its place. */
	private static void clear(ServerLevel level, BlockPos foot, int stage, BlockState sapling) {
		for (BlockPos p : crown(foot, stage)) {
			BlockState s = level.getBlockState(p);
			if (s.getBlock() instanceof LeavesBlock && !s.getValue(LeavesBlock.PERSISTENT)) {
				level.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
			}
		}
		for (int y = (stage == SPROUT ? 2 : 4) - 1; y >= 1; y--) {
			if (level.getBlockState(foot.above(y)).is(BlockTags.LOGS)) {
				level.setBlock(foot.above(y), Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
			}
		}
		level.setBlock(foot, sapling, Block.UPDATE_ALL);
	}

	/** Grows every growing tree whose time has come (loaded, lit, with room); {@code extra} ticks made up at once (sleep). */
	public static int grow(ServerLevel level, long extra) {
		MinecraftServer server = level.getServer();
		List<Growing> list = new ArrayList<>(growing(server));
		if (list.isEmpty()) {
			return 0;
		}
		// (time made up ages the trees: their next step comes that much sooner, still on the game's own clock)
		long now = level.getGameTime();
		boolean changed = false;
		int grown = 0;
		for (int i = 0; i < list.size(); i++) {
			Growing g = list.get(i);
			if (!com.jaymoskingdoms.Loaded.made(level, g.pos()) || !level.isPositionEntityTicking(g.pos())) {
				continue;
			}
			// (cut down, or dug up, meanwhile: forgotten)
			if (!level.getBlockState(g.pos()).is(BlockTags.LOGS)) {
				list.remove(i--);
				changed = true;
				continue;
			}
			if (extra > 0) {
				g = new Growing(g.pos(), g.sapling(), g.stage(), g.next() - extra);
				list.set(i, g);
				changed = true;
			}
			while (g != null && g.next() <= now) {
				Growing next = step(level, g);
				changed = true;
				if (next == null) {
					list.remove(i--);
					grown++;
				} else if (next.stage() == g.stage()) {
					list.set(i, next);
					break;
				} else {
					list.set(i, next);
					grown++;
				}
				g = next;
			}
		}
		if (changed) {
			store(server, list);
		}
		return grown;
	}

	/**
	 * Jaymo's Powers' Time Bloom (by reflection): the growing trees standing within {@code radius} of {@code centre} come
	 * {@code ticks} nearer their next step. They grow when next looked at.
	 */
	public static void hurry(ServerLevel level, BlockPos centre, double radius, long ticks) {
		if (level != Factions.level(level.getServer())) {
			return;
		}
		List<Growing> list = new ArrayList<>(growing(level.getServer()));
		boolean changed = false;
		for (int i = 0; i < list.size(); i++) {
			Growing g = list.get(i);
			if (g.pos().closerThan(centre, radius)) {
				list.set(i, new Growing(g.pos(), g.sapling(), g.stage(), g.next() - ticks));
				changed = true;
			}
		}
		if (changed) {
			store(level.getServer(), list);
		}
	}

	/** One step up: a sapling tree to a young one, a young one to its full tree (null: grown, no longer kept). */
	private static @Nullable Growing step(ServerLevel level, Growing g) {
		RandomSource random = level.getRandom();
		long later = g.next() + GROW_TICKS + random.nextInt(GROW_JITTER);
		Block block = BuiltInRegistries.BLOCK.getValue(Identifier.parse(g.sapling()));
		String wood = wood(block);
		if (!(block instanceof SaplingBlock sapling) || wood == null) {
			return null;
		}
		if (level.getMaxLocalRawBrightness(g.pos().above(g.stage() == SPROUT ? 2 : 4)) < LIGHT) {
			return new Growing(g.pos(), g.sapling(), g.stage(), later);
		}
		if (g.stage() == SPROUT) {
			for (int y = 2; y < 4; y++) {
				if (!room(level, g.pos().above(y)) && !level.getBlockState(g.pos().above(y)).is(BlockTags.LEAVES)) {
					return new Growing(g.pos(), g.sapling(), g.stage(), later);
				}
			}
			shape(level, g.pos(), wood, YOUNG, false);
			return new Growing(g.pos(), g.sapling(), YOUNG, later);
		}
		// grown: the young tree gives way to the full tree of its kind, the game's own
		BlockState ready = block.defaultBlockState().setValue(SaplingBlock.STAGE, 1);
		clear(level, g.pos(), YOUNG, ready);
		growingUp = true;
		try {
			sapling.advanceTree(level, g.pos(), ready, random);
		} finally {
			growingUp = false;
		}
		if (level.getBlockState(g.pos()).is(block)) {
			// (no room for it yet: young a while longer)
			shape(level, g.pos(), wood, YOUNG, false);
			return new Growing(g.pos(), g.sapling(), YOUNG, later);
		}
		return null;
	}

	/**
	 * (0.7.588) A chopped log the chopper's screen guessed broken: once the server's "no, it stands" reaches it, the
	 * screen puts back a bare chopped log that has forgotten which wood it was, and drew it as oak (Andy: "this tree
	 * turned into oak when i started breaking it"). So which log it was is sent again a tick after the chop.
	 */
	private record Resend(ServerPlayer player, BlockPos pos, int at) {
	}

	private static final List<Resend> RESEND = new ArrayList<>();

	private static void resend(MinecraftServer server) {
		int now = server.getTickCount();
		for (Iterator<Resend> it = RESEND.iterator(); it.hasNext();) {
			Resend r = it.next();
			if (now < r.at()) {
				continue;
			}
			it.remove();
			if (!r.player().hasDisconnected() && r.player().level().getBlockEntity(r.pos()) instanceof ChoppedLog.Entity log) {
				var packet = log.getUpdatePacket();
				if (packet != null) {
					r.player().connection.send(packet);
				}
			}
		}
	}

	private static void tick(MinecraftServer server) {
		resend(server);
		ServerLevel level = Factions.level(server);
		long now = level.getGameTime();
		if (now % CHECK_TICKS == 0) {
			grow(level, 0);
		}
		if (now % SEED_TICKS == 0) {
			for (ServerPlayer player : level.players()) {
				if (!player.isSpectator()) {
					seed(level, player.blockPosition());
				}
			}
		}
	}

	// ---- seeding ----------------------------------------------------------------------------------------------------

	/** Maybe a seedling from a grown tree round {@code near}. */
	private static void seed(ServerLevel level, BlockPos near) {
		RandomSource random = level.getRandom();
		if (random.nextFloat() >= SEED_CHANCE) {
			return;
		}
		for (int tries = 0; tries < 8; tries++) {
			BlockPos column = near.offset(random.nextInt(SEED_RANGE * 2 + 1) - SEED_RANGE, 0, random.nextInt(SEED_RANGE * 2 + 1) - SEED_RANGE);
			if (!com.jaymoskingdoms.Loaded.made(level, column)) {
				continue;
			}
			BlockPos top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column).below();
			BlockState log = level.getBlockState(top);
			if (!log.is(BlockTags.LOGS) || !natural(level, top)) {
				continue;
			}
			BlockState sapling = Gatherers.sapling(log);
			if (sapling == null || wood(sapling.getBlock()) == null) {
				return;
			}
			int d = SEED_NEAR + random.nextInt(SEED_FAR - SEED_NEAR + 1);
			Direction way = Direction.Plane.HORIZONTAL.getRandomDirection(random);
			BlockPos spot = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
				column.relative(way, d).relative(way.getClockWise(), random.nextInt(5) - 2));
			if (fit(level, spot, sapling)) {
				level.setBlock(spot, sapling, Block.UPDATE_ALL);
			}
			return;
		}
	}

	/** Open grass (or soil) with light and no wood crowding it, outside every settlement's buildings and plots. */
	private static boolean fit(ServerLevel level, BlockPos spot, BlockState sapling) {
		if (!level.getBlockState(spot).isAir() || !level.getBlockState(spot.below()).is(BlockTags.DIRT) || level.getBlockState(spot.below()).is(Blocks.FARMLAND)
			|| !sapling.canSurvive(level, spot) || level.getMaxLocalRawBrightness(spot) < LIGHT || Holds.guarded(level.getServer(), spot)) {
			return false;
		}
		int wood = 0;
		for (BlockPos p : BlockPos.betweenClosed(spot.offset(-CROWD_RANGE, -1, -CROWD_RANGE), spot.offset(CROWD_RANGE, 3, CROWD_RANGE))) {
			BlockState s = level.getBlockState(p);
			if (s.is(BlockTags.SAPLINGS) || (s.is(BlockTags.LOGS) && ++wood >= CROWDED)) {
				return false;
			}
		}
		for (Works.Site site : Works.all(level.getServer()).values()) {
			for (Works.Built b : site.built()) {
				if (spot.getX() >= b.min().getX() - 2 && spot.getX() <= b.max().getX() + 2 && spot.getZ() >= b.min().getZ() - 2 && spot.getZ() <= b.max().getZ() + 2) {
					return false;
				}
			}
			for (Works.Plot b : site.plots()) {
				if (spot.getX() >= b.min().getX() && spot.getX() <= b.max().getX() && spot.getZ() >= b.min().getZ() && spot.getZ() <= b.max().getZ()) {
					return false;
				}
			}
		}
		return true;
	}

	// ---- felling ----------------------------------------------------------------------------------------------------

	/** Living (not placed) leaves round a log: it's a tree, not a building. */
	public static boolean natural(ServerLevel level, BlockPos log) {
		if (SettledTrees.settled(level, log)) {
			return false;
		}
		for (BlockPos q : BlockPos.betweenClosed(log.offset(-2, -2, -2), log.offset(2, 2, 2))) {
			BlockState state = level.getBlockState(q);
			if (state.getBlock() instanceof LeavesBlock && !state.getValue(LeavesBlock.PERSISTENT)) {
				return true;
			}
		}
		return false;
	}

	/**
	 * (0.5.25) A player's axe stroke at a tree's log is a chop, not a break (unless they're in creative, or it isn't a
	 * tree): the log cracks deeper ({@link ChoppedLog}), and the tree comes down whole on the chop that makes up
	 * {@link #needed} for its size. False keeps the block (the chop was done here instead). Sneaking no longer breaks a
	 * standing tree's log outright (Timberrr's rule, Andy: the tree falls "only once you've chopped through the trunk ...
	 * not on the first log broken"); a build's logs, which aren't a tree, break as ever.
	 */
	private static boolean breaking(Level level, Player player, BlockPos pos, BlockState state, net.minecraft.world.level.block.entity.@Nullable BlockEntity be) {
		if (needsAxe(player, state)) {
			player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.needs_axe").withStyle(ChatFormatting.GRAY));
			return false;
		}
		if (!(level instanceof ServerLevel server) || player.isCreative() || !state.is(BlockTags.LOGS)) {
			return true;
		}
		ItemStack tool = player.getMainHandItem();
		int felled = chop(server, pos, player, tool, null);
		if (felled < 0) {
			return true;
		}
		if (felled == 0 && player instanceof ServerPlayer sp) {
			RESEND.add(new Resend(sp, pos.immutable(), server.getServer().getTickCount() + 2));
		}
		if (felled > 0 && player instanceof net.minecraft.server.level.ServerPlayer sp) {
			// (0.7.220) a woodcutter's felling, for their orders
			Careers.felled(server, sp, pos, felled);
			// an old forest cut hard wakes its eldest tree (ClearCuts)
			ClearCuts.cut(server, sp, pos, state, felled);
		}
		// (a chop costs what breaking the log would: a point of the axe's wear, and a little hunger)
		if (!tool.isEmpty() && tool.isDamageableItem()) {
			tool.hurtAndBreak(1, player, EquipmentSlot.MAINHAND);
		}
		player.causeFoodExhaustion(0.005F);
		return false;
	}

	/**
	 * (0.5.59) Andy: no punching trees, so the first tool is a flint hand axe. Wood (logs, and what's left of a chopped
	 * one) takes an axe: without one it's slow, drops nothing ({@code PlayerLogToolMixin}) and won't chop.
	 */
	public static boolean needsAxe(Player player, BlockState state) {
		return !player.isCreative() && (state.is(BlockTags.LOGS) || state.is(ChoppedLog.BLOCK)) && !isAxe(player.getMainHandItem())
			// (class trees) a Monk's Iron Palm is axe enough
			&& !FaithExtras.palm(player, state);
	}

	/** Anything that cuts wood faster than a hand: axes, the hand axe, mattocks. */
	static boolean isAxe(ItemStack tool) {
		return tool.getDestroySpeed(Blocks.OAK_LOG.defaultBlockState()) > 1.0F;
	}

	/** Chops a tree of {@code logs} logs needs to come down: 1 for one log, 4 for five, 12 for twenty, 25 for a hundred. */
	static int needed(int logs) {
		return Math.max(1, Math.round((float)(1.0 + CHOP_SCALE * Math.log(1.0 + (logs - 1) / CHOP_SCALE))));
	}

	/** One chop at the tree whose log is {@code cut}, from the side facing the cutter ({@link #chop(ServerLevel, BlockPos, Entity, ItemStack, Consumer, Direction)}). */
	static int chop(ServerLevel level, BlockPos cut, @Nullable Entity cutter, ItemStack tool, @Nullable Consumer<ItemStack> sink) {
		return chop(level, cut, cutter, tool, sink, null);
	}

	/**
	 * One axe stroke at the tree whose log is {@code cut}. Andy (Timber Tales): "you must cut through the trunk, so the
	 * tree is no longer connected, then it leaves a carved stump". The stroke bites into the trunk at the height it lands
	 * ({@link ChoppedLog}), deepening round it: each log of the trunk at that height ({@link Felling#ring}) takes its share
	 * of {@link #needed} for the tree's size to be cut through ({@link Felling#through}). Only when a log is cut through is
	 * it looked at whether anything still joins the tree above to the ground ({@link Felling#joined}); once nothing does,
	 * the cut logs become stumps ({@link TreeStump}) and the tree comes down ({@link #felling}), toward its notch if it was
	 * finished from the back ({@link Felling#way}). {@code side}: the side the stroke comes in from (null: where the cutter
	 * looks). Returns -1 if it isn't a tree (break it as ever), 0 for a stroke that left it standing, or how many logs came down.
	 */
	public static int chop(ServerLevel level, BlockPos cut, @Nullable Entity cutter, ItemStack tool, @Nullable Consumer<ItemStack> sink, @Nullable Direction side) {
		BlockState state = level.getBlockState(cut);
		if (!state.is(BlockTags.LOGS) || fallen(level, cut, state)) {
			return -1;
		}
		List<BlockPos> logs = trunk(level, cut);
		if (logs.isEmpty() || logs.stream().noneMatch(p -> natural(level, p))) {
			return -1;
		}
		List<BlockPos> ring = Felling.ring(level, cut);
		int per = Felling.through(logs.size(), ring.size());
		BlockState real = ChoppedLog.real(level, cut, state);
		level.levelEvent(LevelEvent.PARTICLES_DESTROY_BLOCK, cut, Block.getId(real));
		// the stroke: into the log it struck, and (0.7.220: a woodcutter's counts for more) what's past cutting that through
		// on round the trunk, into the nearest log at that height still joined
		int stroke = Careers.chop(cutter);
		boolean cutThrough = false;
		BlockPos at = ChoppedLog.through(state) ? Felling.nearestUncut(level, ring, cut) : cut;
		if (at == null) {
			// cut clean through all round and still it stands (caught on a neighbour's wood): the next stroke tears it free
			chips(level, cut, real, cutter);
			return felling(level, cut, ring, cutter, tool, sink);
		}
		BlockPos carved = at;
		while (stroke > 0 && at != null) {
			BlockState there = level.getBlockState(at);
			int chops = ChoppedLog.chops(there);
			int add = Math.min(stroke, Math.max(1, per - chops));
			boolean through = chops + add >= per;
			ChoppedLog.set(level, at, there, chops + add, through);
			stroke -= add;
			cutThrough |= through;
			at = through ? Felling.nearestUncut(level, ring, cut) : null;
		}
		carve(level, carved, cutter, side);
		chips(level, cut, real, cutter);
		Felling.chopped(level, cut, ring, per, logs.size());
		if (cutThrough && !Felling.joined(level, cut, ring)) {
			return felling(level, cut, ring, cutter, tool, sink);
		}
		return 0;
	}

	/** How far along its look a cutter's axe can land on the log (blocks). */
	static final double CARVE_REACH = 8.0;

	/**
	 * The stroke bites into the chopped log at {@code at} ({@link ChoppedLog#carve}): where the cutter is looking on it,
	 * or (looking elsewhere, or no cutter) the middle of the side that faces them.
	 */
	private static void carve(ServerLevel level, BlockPos at, @Nullable Entity cutter, @Nullable Direction side) {
		Direction face = side != null ? side : Direction.NORTH;
		Vec3 point = null;
		if (cutter != null && side == null) {
			Vec3 eye = cutter.getEyePosition();
			Vec3 hit = new AABB(at).clip(eye, eye.add(cutter.getLookAngle().scale(CARVE_REACH))).orElse(null);
			if (hit != null) {
				Vec3 in = hit.subtract(at.getX(), at.getY(), at.getZ());
				// the side the look came in through: the one the hit lies on
				double edge = 1.0E-4;
				Direction through = in.x <= edge ? Direction.WEST : in.x >= 1.0 - edge ? Direction.EAST : in.z <= edge ? Direction.NORTH
					: in.z >= 1.0 - edge ? Direction.SOUTH : in.y <= edge ? Direction.DOWN : in.y >= 1.0 - edge ? Direction.UP : null;
				if (through != null) {
					face = through;
					point = in;
				}
			}
			if (point == null) {
				double dx = cutter.getX() - (at.getX() + 0.5), dz = cutter.getZ() - (at.getZ() + 0.5);
				face = Math.abs(dx) > Math.abs(dz) ? (dx > 0.0 ? Direction.EAST : Direction.WEST) : (dz > 0.0 ? Direction.SOUTH : Direction.NORTH);
			}
		}
		if (point == null) {
			point = new Vec3(0.5 + 0.5 * face.getStepX(), 0.5, 0.5 + 0.5 * face.getStepZ());
		}
		ChoppedLog.carve(level, at, point, face);
	}

	/**
	 * The stroke that cut the trunk at {@code cut} through: its cut logs ({@code ring}) are stumps now, and what stood on
	 * them comes down the way {@link Felling#way} says. A player's goes to Felled when it's in the pack ({@link FelledCompat}),
	 * else ours. How many logs came down.
	 */
	private static int felling(ServerLevel level, BlockPos cut, List<BlockPos> ring, @Nullable Entity cutter, ItemStack tool, @Nullable Consumer<ItemStack> sink) {
		List<BlockPos> above = trunk(level, cut);
		above.remove(cut);
		List<BlockPos> leaves = leavesOf(level, above);
		Float way = Felling.way(level, cut, ring, above, leaves);
		Felling.felled(level, cut, ring);
		Felling.stumps(level, ring);
		if (above.isEmpty()) {
			// (the last log of a trunk: nothing stood on it but its leaves, which wither)
			return 1;
		}
		if (sink == null && cutter instanceof ServerPlayer feller) {
			TreeDeeds.felled(feller, cut, ring.size(), way != null);
		}
		if (sink == null && cutter instanceof ServerPlayer player && FelledCompat.loaded()) {
			int felled = FelledCompat.fell(level, cut, above, player, way);
			if (felled > 0) {
				// heard far off as it goes (FarHeard; its landing is FelledCompat's)
				FarHeard.crack(level, Vec3.atCenterOf(cut), above.size());
				return felled;
			}
		}
		return fell(level, cut, cutter, tool, sink, false, way);
	}

	/** (0.7.510) Wood chips flying off the face of {@code cut} toward whoever's chopping. */
	private static void chips(ServerLevel level, BlockPos cut, BlockState log, @Nullable Entity cutter) {
		double x = cut.getX() + 0.5, y = cut.getY() + 0.5, z = cut.getZ() + 0.5;
		if (cutter != null) {
			double dx = cutter.getX() - x, dz = cutter.getZ() - z, len = Math.sqrt(dx * dx + dz * dz);
			if (len > 0.01) {
				x += dx / len * 0.55;
				z += dz / len * 0.55;
			}
			y = Math.max(cut.getY() + 0.2, Math.min(cut.getY() + 0.8, cutter.getEyeY() - 0.4));
		}
		level.sendParticles(new net.minecraft.core.particles.BlockParticleOption(net.minecraft.core.particles.ParticleTypes.BLOCK, log),
			x, y, z, 10, 0.12, 0.12, 0.12, 0.12);
	}

	/**
	 * Brings down the tree standing above {@code cut} (its logs joined to it at or above that height, not far off, and
	 * the leaves only they held): nothing if they don't make a tree (no living leaves). What it gives goes to
	 * {@code sink} (null: where it lands). {@code wear}: the tool takes a point per log. Returns how many logs.
	 * (0.5.9) It topples over whole, away from the cutter ({@link FallingTree}), and breaks apart where it lands.
	 */
	public static int fell(ServerLevel level, BlockPos cut, @Nullable Entity cutter, ItemStack tool, @Nullable Consumer<ItemStack> sink, boolean wear) {
		return fell(level, cut, cutter, tool, sink, wear, null);
	}

	/** As {@link #fell(ServerLevel, BlockPos, Entity, ItemStack, Consumer, boolean)}, toward {@code way} (radians; null: its heavier side). */
	static int fell(ServerLevel level, BlockPos cut, @Nullable Entity cutter, ItemStack tool, @Nullable Consumer<ItemStack> sink, boolean wear,
		@Nullable Float way) {
		List<BlockPos> logs = trunk(level, cut);
		if (logs.isEmpty() || logs.stream().noneMatch(p -> natural(level, p))) {
			return 0;
		}
		List<BlockPos> leaves = leavesOf(level, logs);
		logs.sort(Comparator.comparingInt(BlockPos::getY));
		if (wear && cutter instanceof Player p && !tool.isEmpty() && tool.isDamageableItem()) {
			tool.hurtAndBreak(Math.max(0, logs.size() - (level.getBlockState(cut).isAir() ? 1 : 0)), p, EquipmentSlot.MAINHAND);
		}
		// (0.7.11) a nest in it comes down too, its bees out and angry at whoever cut it
		leaves.addAll(FallingTree.hives(level, logs, cutter));
		FallingTree.topple(level, cut, logs, leaves, way != null ? way : FallingTree.heavier(level, cut, logs, leaves, cutter), cutter, tool, sink);
		// (the growing-tree record, if it was one, is forgotten when its foot is gone)
		return logs.size();
	}

	/**
	 * ({@link Felling}) The half-cut tree on {@code cut} gives way by itself: the rest of its trunk at {@code ring} tears,
	 * leaving stumps, and it goes over toward {@code heading}, on whoever is under it.
	 */
	static void giveWay(ServerLevel level, BlockPos cut, List<BlockPos> ring, float heading) {
		Felling.felled(level, cut, ring);
		Felling.stumps(level, ring);
		level.playSound(null, cut, SoundEvents.WOOD_BREAK, SoundSource.BLOCKS, 1.6F, 0.5F);
		fell(level, cut, null, ItemStack.EMPTY, null, false, heading);
	}

	/**
	 * (0.7.258) Grimsby's axe form (Andy: "the axe should chop trees in a single blow"): the whole tree standing on
	 * {@code log} comes down at once, toppling away from {@code cutter}, its wood where it lands; a woodcutter's orders count
	 * it. How many logs, 0 if it isn't a natural tree.
	 */
	public static int fellAtOnce(ServerLevel level, BlockPos log, net.minecraft.server.level.ServerPlayer cutter) {
		BlockState state = level.getBlockState(log);
		if (!state.is(BlockTags.LOGS) || fallen(level, log, state)) {
			return 0;
		}
		int felled = fell(level, log, cutter, ItemStack.EMPTY, null, false);
		if (felled > 0) {
			Careers.felled(level, cutter, log, felled);
		}
		return felled;
	}

	/** (0.7.152) A Giant walks into the tree standing on {@code log}: it topples away from it, if it's a natural tree. */
	public static void trample(ServerLevel level, BlockPos log, Entity giant) {
		fell(level, log, giant, ItemStack.EMPTY, null, false);
	}

	/**
	 * (0.6.12) A tornado tears the tree standing on {@code foot} out of the ground whole and flings it off at
	 * {@code velocity} ({@link FallingTree#fling}). Null (and nothing happens) if it isn't a living tree rooted in the
	 * ground, or it has more than {@code mostLogs} logs.
	 */
	public static @Nullable FallingTree uproot(ServerLevel level, BlockPos foot, int mostLogs, net.minecraft.world.phys.Vec3 velocity, float heading, float tumble) {
		if (!level.getBlockState(foot.below()).is(BlockTags.DIRT)) {
			return null;
		}
		List<BlockPos> logs = trunk(level, foot);
		if (logs.isEmpty() || logs.size() > mostLogs || logs.size() >= FELL_MOST || logs.stream().noneMatch(p -> natural(level, p))) {
			return null;
		}
		return FallingTree.fling(level, foot, logs, leavesOf(level, logs), velocity, heading, tumble);
	}

	/**
	 * A tree too big to tear out whole snaps halfway up in a tornado's winds (Andy's Disasterpiece picks): from
	 * {@code struck} (any of its logs) the trunk is found down to its foot and up to its crown; everything from halfway up
	 * flies off at {@code velocity}, tumbling toward {@code heading}, and the stump left standing is stripped bare of its
	 * bark. Null if it isn't a natural tree, is too short to snap, or nothing came loose.
	 */
	public static @Nullable FallingTree snap(ServerLevel level, BlockPos struck, net.minecraft.world.phys.Vec3 velocity, float heading, float tumble) {
		if (!level.getBlockState(struck).is(BlockTags.LOGS) || !natural(level, struck)) {
			return null;
		}
		BlockPos foot = struck;
		while (foot.getY() > level.getMinY() && level.getBlockState(foot.below()).is(BlockTags.LOGS)) {
			foot = foot.below();
		}
		BlockPos top = struck;
		while (top.getY() < level.getMaxY() && level.getBlockState(top.above()).is(BlockTags.LOGS)) {
			top = top.above();
		}
		int tall = top.getY() - foot.getY() + 1;
		if (tall < SNAP_SHORTEST) {
			return null;
		}
		BlockPos cut = foot.above(Math.max(2, tall / 2));
		List<BlockPos> logs = trunk(level, cut);
		if (logs.isEmpty() || logs.size() >= FELL_MOST) {
			return null;
		}
		FallingTree tree = FallingTree.fling(level, cut, logs, leavesOf(level, logs), velocity, heading, tumble);
		if (tree == null) {
			return null;
		}
		// the stump: bare wood, its bark torn off
		for (BlockPos p = foot; p.getY() < cut.getY(); p = p.above()) {
			BlockState log = level.getBlockState(p);
			Block bare = stripped(log.getBlock());
			if (bare != null) {
				BlockState state = bare.defaultBlockState();
				if (log.hasProperty(BlockStateProperties.AXIS) && state.hasProperty(BlockStateProperties.AXIS)) {
					state = state.setValue(BlockStateProperties.AXIS, log.getValue(BlockStateProperties.AXIS));
				}
				level.setBlock(p, state, Block.UPDATE_ALL);
			}
		}
		return tree;
	}

	/** A tree this many logs tall or less is never snapped (blocks). */
	static final int SNAP_SHORTEST = 5;

	/** The stripped kind of a log ({@code minecraft:stripped_oak_log} for an oak log), or null if it has none. */
	static @Nullable Block stripped(Block log) {
		Identifier id = BuiltInRegistries.BLOCK.getKey(log);
		if (id.getPath().startsWith("stripped_")) {
			return null;
		}
		Identifier bare = Identifier.fromNamespaceAndPath(id.getNamespace(), "stripped_" + id.getPath());
		Block block = BuiltInRegistries.BLOCK.getValue(bare);
		return block == null || block == net.minecraft.world.level.block.Blocks.AIR || !BuiltInRegistries.BLOCK.getKey(block).equals(bare) ? null : block;
	}

	/**
	 * (0.7.586) Something struck the standing tree whose log is {@code struck} (another falling tree): it goes over toward
	 * {@code heading} (radians, along a compass line), whole from its foot, its wood where it lands. Nothing if it isn't a
	 * natural tree or has more than {@code mostLogs} logs. Returns how many logs came down.
	 */
	public static int knock(ServerLevel level, BlockPos struck, float heading, @Nullable Entity by, int mostLogs) {
		return knock(level, struck, heading, by, mostLogs, 0.0F);
	}

	/**
	 * As {@link #knock(ServerLevel, BlockPos, float, Entity, int)}, the knocked tree going over already turning
	 * {@code speed} degrees a tick (the tree that struck it carries it along); a branch struck takes its whole tree over.
	 */
	public static int knock(ServerLevel level, BlockPos struck, float heading, @Nullable Entity by, int mostLogs, float speed) {
		return knock(level, struck, heading, by, mostLogs, speed, false);
	}

	/** As above; {@code byPlayer}: a player caused it (FelledCompat: a tree they felled struck it), so it leaves drops (FallingTree#byPlayer). */
	public static int knock(ServerLevel level, BlockPos struck, float heading, @Nullable Entity by, int mostLogs, float speed, boolean byPlayer) {
		BlockState state = level.getBlockState(struck);
		if (!state.is(BlockTags.LOGS) || fallen(level, struck, state)) {
			return 0;
		}
		if (state.hasProperty(BlockStateProperties.AXIS) && state.getValue(BlockStateProperties.AXIS) != Direction.Axis.Y) {
			// a branch: the upright trunk it grows from
			struck = trunkOf(level, struck);
			if (struck == null) {
				return 0;
			}
		}
		BlockPos foot = foot(level, struck);
		List<BlockPos> logs = trunk(level, foot);
		if (logs.isEmpty() || logs.size() > mostLogs || logs.stream().noneMatch(p -> natural(level, p))) {
			return 0;
		}
		List<BlockPos> leaves = leavesOf(level, logs);
		logs.sort(Comparator.comparingInt(BlockPos::getY));
		leaves.addAll(FallingTree.hives(level, logs, by));
		FallingTree tree = FallingTree.topple(level, foot, logs, leaves, heading, by, ItemStack.EMPTY, null);
		if (tree != null) {
			tree.carried(speed);
			if (byPlayer) {
				tree.markByPlayer();
			}
			if (byPlayer || by instanceof FallingTree hitter && hitter.byPlayer()) {
				TreeDeeds.knocked(level, foot);
			}
		}
		return logs.size();
	}

	/** How far (blocks) round and below a branch to look for the upright trunk it grows from. */
	static final int BRANCH_REACH = 2, BRANCH_DROP = 4;

	/** The nearest upright log a branch at {@code branch} grows from (beside or below it), or null if none is near. */
	static @Nullable BlockPos trunkOf(ServerLevel level, BlockPos branch) {
		BlockPos best = null;
		int bestD = Integer.MAX_VALUE;
		for (BlockPos q : BlockPos.betweenClosed(branch.offset(-BRANCH_REACH, -BRANCH_DROP, -BRANCH_REACH), branch.offset(BRANCH_REACH, 0, BRANCH_REACH))) {
			BlockState there = level.getBlockState(q);
			if (!there.is(BlockTags.LOGS) || !there.hasProperty(BlockStateProperties.AXIS) || there.getValue(BlockStateProperties.AXIS) != Direction.Axis.Y) {
				continue;
			}
			int d = q.distManhattan(branch);
			if (d < bestD) {
				bestD = d;
				best = q.immutable();
			}
		}
		return best;
	}

	/** The lowest log of the upright run {@code log} is in. */
	static BlockPos foot(ServerLevel level, BlockPos log) {
		BlockPos p = log;
		while (log.getY() - p.getY() < FELL_SPREAD * 4 && level.getBlockState(p.below()).is(BlockTags.LOGS)) {
			p = p.below();
		}
		return p;
	}

	/** Whether the log at {@code foot} stands on something: the ground, or wood below it (beside it too, for a wide trunk). */
	private static boolean held(ServerLevel level, BlockPos foot) {
		if (level.getBlockState(foot.below()).isFaceSturdy(level, foot.below(), Direction.UP)) {
			return true;
		}
		for (BlockPos q : BlockPos.betweenClosed(foot.offset(-1, -1, -1), foot.offset(1, 0, 1))) {
			if (!q.equals(foot) && level.getBlockState(q).is(BlockTags.LOGS)) {
				return true;
			}
		}
		return false;
	}

	/**
	 * (0.7.586) The upright log {@code gone} is gone from under a tree (broken whole, or blown away): if the log above it now
	 * stands on nothing, that tree comes down by itself, to its heavier side.
	 */
	static void unsupported(ServerLevel level, BlockPos gone, BlockState was) {
		if (!was.hasProperty(BlockStateProperties.AXIS) || was.getValue(BlockStateProperties.AXIS) != Direction.Axis.Y) {
			return;
		}
		BlockPos above = gone.above();
		BlockState state = level.getBlockState(above);
		if (!state.is(BlockTags.LOGS) || !state.hasProperty(BlockStateProperties.AXIS) || state.getValue(BlockStateProperties.AXIS) != Direction.Axis.Y
			|| held(level, above)) {
			return;
		}
		fell(level, above, null, ItemStack.EMPTY, null, false);
	}

	/**
	 * (0.7.586) A blast of {@code radius} at {@code center} fells the trees round it ({@link #BLAST_FELL}), away from it;
	 * any it leaves standing on nothing come down as well.
	 */
	public static void blast(ServerLevel level, Vec3 center, float radius) {
		if (radius < BLAST_SMALLEST) {
			return;
		}
		double reach = Math.min(BLAST_REACH_MOST, radius * BLAST_REACH);
		int r = Mth.ceil(reach);
		BlockPos c = BlockPos.containing(center);
		Set<BlockPos> feet = new HashSet<>();
		int felled = 0;
		for (BlockPos n : BlockPos.betweenClosed(c.offset(-r, -r, -r), c.offset(r, r, r))) {
			if (felled >= BLAST_MOST) {
				return;
			}
			BlockState state = level.getBlockState(n);
			if (!state.is(BlockTags.LOGS) || !state.hasProperty(BlockStateProperties.AXIS) || state.getValue(BlockStateProperties.AXIS) != Direction.Axis.Y) {
				continue;
			}
			BlockPos foot = foot(level, n.immutable());
			if (!feet.add(foot)) {
				continue;
			}
			double d = Math.sqrt(foot.distToCenterSqr(center));
			boolean loose = !held(level, foot);
			if (!loose && (d > reach || level.getRandom().nextFloat() >= BLAST_FELL * (1.0 - d / reach))) {
				continue;
			}
			double dx = foot.getX() + 0.5 - center.x, dz = foot.getZ() + 0.5 - center.z;
			float away = dx * dx + dz * dz < 1.0E-4 ? level.getRandom().nextFloat() * Mth.TWO_PI : (float)Math.atan2(dz, dx);
			float heading = Math.round(away / Mth.HALF_PI) * Mth.HALF_PI;
			if (knock(level, foot, heading, null, loose ? FELL_MOST : Math.max(1, Math.round(radius * BLAST_LOGS))) > 0) {
				felled++;
			}
		}
	}

	/**
	 * (0.7.604) Andy: "when an explosion hits a tree that would break the block it should break and topple instead of
	 * breaking the blocks, and only the leaves that impact should break". Of the blocks a blast is about to break
	 * ({@code blown}), a living tree's wood and leaves are spared: every tree the blast reached comes down whole instead,
	 * away from it (its leaves break only where they strike, as any falling tree's). Returns what the blast still breaks.
	 */
	public static List<BlockPos> blastStruck(ServerLevel level, Vec3 center, List<BlockPos> blown) {
		List<BlockPos> rest = new ArrayList<>(blown.size());
		List<BlockPos> struck = new ArrayList<>();
		for (BlockPos pos : blown) {
			BlockState state = level.getBlockState(pos);
			if (state.getBlock() instanceof LeavesBlock && !state.getValue(LeavesBlock.PERSISTENT)) {
				continue;
			}
			if (state.is(BlockTags.LOGS) && !fallen(level, pos, state) && natural(level, pos)) {
				struck.add(pos);
				continue;
			}
			rest.add(pos);
		}
		Set<BlockPos> feet = new HashSet<>();
		for (BlockPos log : struck) {
			BlockPos foot = rootOf(level, log);
			if (!feet.add(foot) || !level.getBlockState(foot).is(BlockTags.LOGS)) {
				continue;
			}
			double dx = foot.getX() + 0.5 - center.x, dz = foot.getZ() + 0.5 - center.z;
			float away = dx * dx + dz * dz < 1.0E-4 ? level.getRandom().nextFloat() * Mth.TWO_PI : (float)Math.atan2(dz, dx);
			knock(level, foot, Math.round(away / Mth.HALF_PI) * Mth.HALF_PI, null, FELL_MOST);
		}
		return rest;
	}

	/** (0.7.604) The lowest log of the wood {@code log} is joined to (branches lead back to the trunk's foot). */
	private static BlockPos rootOf(ServerLevel level, BlockPos log) {
		BlockPos lowest = log;
		Set<BlockPos> seen = new HashSet<>();
		Deque<BlockPos> open = new ArrayDeque<>();
		open.add(log);
		seen.add(log);
		while (!open.isEmpty() && seen.size() < FELL_MOST) {
			BlockPos at = open.poll();
			if (at.getY() < lowest.getY()) {
				lowest = at;
			}
			for (BlockPos n : BlockPos.betweenClosed(at.offset(-1, -1, -1), at.offset(1, 0, 1))) {
				BlockPos q = n.immutable();
				if (Math.abs(q.getX() - log.getX()) <= FELL_SPREAD && Math.abs(q.getZ() - log.getZ()) <= FELL_SPREAD && seen.add(q)
					&& level.getBlockState(q).is(BlockTags.LOGS)) {
					open.add(q);
				}
			}
		}
		return foot(level, lowest);
	}

	/**
	 * (0.7.588) A giant's hand closes on the standing tree whose log is {@code log}: it's torn out whole from its foot
	 * ({@link FallingTree#fling}, not moving yet), if it's a natural tree of no more than {@code mostLogs} logs. Null otherwise.
	 */
	static @Nullable FallingTree pluck(ServerLevel level, BlockPos log, int mostLogs) {
		BlockState state = level.getBlockState(log);
		if (!state.is(BlockTags.LOGS) || fallen(level, log, state)) {
			return null;
		}
		BlockPos foot = foot(level, log);
		List<BlockPos> logs = trunk(level, foot);
		if (logs.isEmpty() || logs.size() > mostLogs || logs.stream().noneMatch(p -> natural(level, p))) {
			return null;
		}
		return FallingTree.fling(level, foot, logs, leavesOf(level, logs), Vec3.ZERO, 0.0F, 0.0F);
	}

	/**
	 * (0.7.11) A log lying on its side on the ground (a felled tree come to rest, {@link FallingTree}) is a fallen trunk,
	 * not a tree: it's broken log by log, not chopped.
	 */
	static boolean fallen(ServerLevel level, BlockPos pos, BlockState state) {
		if (!state.hasProperty(BlockStateProperties.AXIS) || state.getValue(BlockStateProperties.AXIS) == Direction.Axis.Y) {
			return false;
		}
		BlockState below = level.getBlockState(pos.below());
		if (below.is(BlockTags.LOGS)) {
			// (one fallen trunk across another)
			return below.hasProperty(BlockStateProperties.AXIS) && below.getValue(BlockStateProperties.AXIS) != Direction.Axis.Y;
		}
		return below.isFaceSturdy(level, pos.below(), Direction.UP);
	}

	/**
	 * The leaves these logs hold that no other wood does (PrimeTimber's pick, CC0): living leaves only, of the logs' own
	 * kind (oak leaves for an oak; leaves of no wood of their own, such as azalea's, go with any), each going with the
	 * wood nearest it. A leaf as near another tree's wood (or a build's, or the stump's) as these logs stays with it.
	 */
	static List<BlockPos> leavesOf(ServerLevel level, List<BlockPos> logs) {
		Set<BlockPos> wood = new HashSet<>(logs);
		Set<String> kinds = new HashSet<>();
		for (BlockPos p : logs) {
			kinds.add(kind(level, p, level.getBlockState(p)));
		}
		List<BlockPos> leaves = new ArrayList<>();
		Set<BlockPos> looked = new HashSet<>();
		Deque<BlockPos> grow = new ArrayDeque<>(logs);
		while (!grow.isEmpty() && leaves.size() < LEAVES_MOST) {
			BlockPos at = grow.poll();
			for (Direction d : Direction.values()) {
				BlockPos n = at.relative(d);
				if (!looked.add(n) || !Loaded.made(level, n)) {
					continue;
				}
				BlockState s = level.getBlockState(n);
				if (s.getBlock() instanceof LeavesBlock && !s.getValue(LeavesBlock.PERSISTENT) && leafOf(s, kinds) && !heldElsewhere(level, n, wood)) {
					leaves.add(n);
					grow.add(n);
				}
			}
		}
		return leaves;
	}

	/**
	 * The logs that come down when {@code cut} is cut: it and those joined to it above (not far off), lowest-found first.
	 * Only the tree's own (PrimeTimber's pick, CC0): logs of the cut one's kind of wood, none a player set, and none of
	 * another tree standing beside it (an upright run of its wood on ground of its own). Where two crowns' branches touch,
	 * each branch log goes with the trunk it's nearest by way of the wood; one as near to both stays.
	 */
	static List<BlockPos> trunk(ServerLevel level, BlockPos cut) {
		List<BlockPos> logs = new ArrayList<>();
		Set<BlockPos> seen = new HashSet<>();
		Deque<BlockPos> open = new ArrayDeque<>();
		// (0.5.10) from the logs over the cut: roots and the rest of a wide trunk at the cut's own height stay as a stump
		for (BlockPos n : BlockPos.betweenClosed(cut.offset(-1, 1, -1), cut.offset(1, 1, 1))) {
			BlockPos q = n.immutable();
			if (level.getBlockState(q).is(BlockTags.LOGS)) {
				seen.add(q);
				open.add(q);
			}
		}
		if (level.getBlockState(cut).is(BlockTags.LOGS)) {
			seen.add(cut);
			open.addFirst(cut);
		}
		String kind = null;
		for (BlockPos q : open) {
			kind = kind(level, q, level.getBlockState(q));
			if (kind != null) {
				break;
			}
		}
		final String own = kind;
		open.removeIf(q -> !ownWood(level, q, own));
		seen.retainAll(open);
		if (open.isEmpty()) {
			return logs;
		}
		Set<Long> columns = new HashSet<>();
		for (BlockPos q : open) {
			columns.add(BlockPos.asLong(q.getX(), 0, q.getZ()));
		}
		List<BlockPos> start = new ArrayList<>(open);
		// the trunks of the trees beside it this one's wood runs into
		Set<BlockPos> others = new HashSet<>();
		while (!open.isEmpty() && logs.size() < FELL_MOST) {
			BlockPos at = open.poll();
			logs.add(at);
			for (BlockPos n : BlockPos.betweenClosed(at.offset(-1, 0, -1), at.offset(1, 1, 1))) {
				if (n.getY() <= cut.getY() || Math.abs(n.getX() - cut.getX()) > FELL_SPREAD || Math.abs(n.getZ() - cut.getZ()) > FELL_SPREAD) {
					continue;
				}
				BlockPos q = n.immutable();
				if (seen.contains(q) || !ownWood(level, q, own)) {
					continue;
				}
				seen.add(q);
				if (!columns.contains(BlockPos.asLong(q.getX(), 0, q.getZ())) && standing(level, q, own)) {
					others.add(q);
				} else {
					open.add(q);
				}
			}
		}
		return others.isEmpty() ? logs : nearest(level, cut, start, others, new HashSet<>(logs), own);
	}

	/**
	 * Of {@code mine} (the logs found from {@code start}), those nearer by way of the wood to {@code start} than to any of
	 * the trunks beside it ({@code others}): both spread through the wood at once, a log going to whichever reaches it
	 * first, and one both reach together going to neither (PrimeTimber's split of touching trees).
	 */
	private static List<BlockPos> nearest(ServerLevel level, BlockPos cut, List<BlockPos> start, Set<BlockPos> others, Set<BlockPos> mine,
		@Nullable String own) {
		java.util.Map<BlockPos, Integer> owner = new java.util.HashMap<>(), dist = new java.util.HashMap<>();
		Deque<BlockPos> open = new ArrayDeque<>();
		for (BlockPos p : start) {
			owner.put(p, 0);
			dist.put(p, 0);
			open.add(p);
		}
		for (BlockPos p : others) {
			owner.put(p, 1);
			dist.put(p, 0);
			open.add(p);
		}
		int looked = 0;
		while (!open.isEmpty() && ++looked < FELL_MOST * 4) {
			BlockPos at = open.poll();
			int who = owner.get(at), d = dist.get(at) + 1;
			if (who < 0) {
				continue;
			}
			for (BlockPos n : BlockPos.betweenClosed(at.offset(-1, -1, -1), at.offset(1, 1, 1))) {
				if (n.getY() <= cut.getY() || Math.abs(n.getX() - cut.getX()) > FELL_SPREAD + 2 || Math.abs(n.getZ() - cut.getZ()) > FELL_SPREAD + 2) {
					continue;
				}
				BlockPos q = n.immutable();
				Integer had = dist.get(q);
				if (had == null) {
					if (!mine.contains(q) && !ownWood(level, q, own)) {
						continue;
					}
					owner.put(q, who);
					dist.put(q, d);
					open.add(q);
				} else if (had == d && owner.get(q) != who) {
					owner.put(q, -1);
				}
			}
		}
		List<BlockPos> logs = new ArrayList<>();
		for (BlockPos p : mine) {
			Integer who = owner.get(p);
			if (who != null && who == 0) {
				logs.add(p);
			}
		}
		logs.sort(Comparator.comparingInt(BlockPos::getY));
		return logs;
	}

	/** Wood of the tree's own kind ({@code own}; any kind when it's not known), and not a log a player set. */
	private static boolean ownWood(ServerLevel level, BlockPos pos, @Nullable String own) {
		BlockState state = level.getBlockState(pos);
		if (!state.is(BlockTags.LOGS) || Placed.any(level, pos)) {
			return false;
		}
		String kind = kind(level, pos, state);
		return own == null || kind == null || own.equals(kind);
	}

	/** Whether {@code pos} is in a trunk of its own: an upright run of {@code own} wood straight down to ground that isn't wood. */
	private static boolean standing(ServerLevel level, BlockPos pos, @Nullable String own) {
		BlockPos.MutableBlockPos at = pos.mutable();
		for (int i = 0; i < FELL_SPREAD * 4; i++) {
			BlockState state = level.getBlockState(at);
			if (!state.is(BlockTags.LOGS)) {
				return i > 0 && state.isFaceSturdy(level, at, Direction.UP);
			}
			if (state.hasProperty(BlockStateProperties.AXIS) && state.getValue(BlockStateProperties.AXIS) != Direction.Axis.Y
				|| !own(level, at.immutable(), state, own)) {
				return false;
			}
			at.move(Direction.DOWN);
		}
		return false;
	}

	private static boolean own(ServerLevel level, BlockPos pos, BlockState state, @Nullable String own) {
		String kind = kind(level, pos, state);
		return own == null || kind == null || own.equals(kind);
	}

	/**
	 * A log's kind of wood (PrimeTimber's family): {@code minecraft:oak} for an oak log or its wood, stripped or not;
	 * {@code minecraft:crimson} for a crimson stem or hyphae. A half-chopped log is the log it was. Null when its name
	 * doesn't say.
	 */
	static @Nullable String kind(ServerLevel level, BlockPos pos, BlockState state) {
		BlockState real = state.is(ChoppedLog.BLOCK) ? ChoppedLog.real(level, pos, state) : state;
		Identifier id = BuiltInRegistries.BLOCK.getKey(real.getBlock());
		String path = id.getPath();
		if (path.startsWith("stripped_")) {
			path = path.substring("stripped_".length());
		}
		for (String end : WOOD_ENDS) {
			if (path.endsWith(end) && path.length() > end.length()) {
				return id.getNamespace() + ":" + path.substring(0, path.length() - end.length());
			}
		}
		return null;
	}

	private static final String[] WOOD_ENDS = {"_log", "_wood", "_stem", "_hyphae"};

	/** Whether leaves {@code leaf} go with wood of these {@code kinds}: their own kind, or leaves of no wood of their own. */
	private static boolean leafOf(BlockState leaf, Set<String> kinds) {
		Identifier id = BuiltInRegistries.BLOCK.getKey(leaf.getBlock());
		String path = id.getPath();
		if (!path.endsWith("_leaves") || kinds.contains(null)) {
			return true;
		}
		String kind = id.getNamespace() + ":" + path.substring(0, path.length() - "_leaves".length());
		if (kinds.contains(kind)) {
			return true;
		}
		// azalea's leaves (on oak) and the like name no wood: they go with any tree
		Identifier ns = Identifier.fromNamespaceAndPath(id.getNamespace(), kind.substring(kind.indexOf(':') + 1) + "_log");
		Identifier stem = Identifier.fromNamespaceAndPath(id.getNamespace(), kind.substring(kind.indexOf(':') + 1) + "_stem");
		return !BuiltInRegistries.BLOCK.containsKey(ns) && !BuiltInRegistries.BLOCK.containsKey(stem);
	}

	/**
	 * Some other wood (not the felled tree's: a tree beside it, its stump, a build) is as near these leaves as the felled
	 * wood is, within reach: they stay with it. The leaf goes with the nearest wood, as PrimeTimber splits touching crowns.
	 */
	private static boolean heldElsewhere(ServerLevel level, BlockPos leaf, Set<BlockPos> felled) {
		int ours = Integer.MAX_VALUE, theirs = Integer.MAX_VALUE;
		// (land still being made is read as holding no wood: reading it would make the server wait for it)
		boolean made = Loaded.made(level, leaf.offset(-3, 0, -3), leaf.offset(3, 0, 3));
		for (BlockPos q : BlockPos.betweenClosed(leaf.offset(-3, -3, -3), leaf.offset(3, 3, 3))) {
			if (!made && !Loaded.made(level, q) || !level.getBlockState(q).is(BlockTags.LOGS)) {
				continue;
			}
			int d = Math.abs(q.getX() - leaf.getX()) + Math.abs(q.getY() - leaf.getY()) + Math.abs(q.getZ() - leaf.getZ());
			if (felled.contains(q)) {
				ours = Math.min(ours, d);
			} else {
				theirs = Math.min(theirs, d);
			}
		}
		return theirs != Integer.MAX_VALUE && theirs <= ours;
	}
}

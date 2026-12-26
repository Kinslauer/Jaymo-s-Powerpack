package com.jaymospowers.power.zfighter.wroth;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import org.jspecify.annotations.Nullable;

/**
 * What a hold of the {@link Wroth} puts up as it grows (Andy's picks: "Camp, then palisade, then hold, then stronghold, with new
 * huts, walls and people at each step"). A camp has its tents round a fire; then come a palisade and huts, then a stone wall and a
 * tower, and then more huts for as long as there's ground for them. The humans build in spruce and stone, the others in dark oak,
 * mud and bone.
 * <p>
 * Each is put up a few blocks at a time while somebody watches, and all but at once when nobody's near. Nothing's put where
 * anything already stands, and what a player knocks down stays down.
 */
final class WrothBuilds {
	// ---- tuning ----
	/** Blocks placed each time (every five ticks) with a player this near, and with none (blocks). */
	private static final int SLOW = 2, FAST = 90;
	private static final double WATCHED = 40.0;
	/** Only with a player this near its middle (blocks). */
	static final double NEAR = 120.0;
	/** How many places are tried for a thing at once, and how long before it's looked for again (ticks). */
	private static final int TRIES = 60, AGAIN = 2400;
	/** The most its ground can rise under one thing (blocks): what's under it is filled in. */
	private static final int SLOPE = 3;
	/** A ring wall is put up in so many pieces, with a way in this wide (blocks) at each quarter. */
	private static final int PARTS = 16;
	private static final double GATE = 2.6;

	/** One thing that stands: what, where its middle is, and how it's turned. */
	record Built(String what, BlockPos at, int turn) {
		static final com.mojang.serialization.Codec<Built> CODEC = com.mojang.serialization.codecs.RecordCodecBuilder.create(i -> i.group(
			com.mojang.serialization.Codec.STRING.fieldOf("what").forGetter(Built::what),
			BlockPos.CODEC.fieldOf("at").forGetter(Built::at),
			com.mojang.serialization.Codec.INT.optionalFieldOf("turn", 0).forGetter(Built::turn)).apply(i, Built::new));
	}

	/** Half how wide and how deep each is. */
	static int[] size(String what) {
		return switch (what) {
			case "fire" -> new int[] {2, 2};
			case "tent" -> new int[] {3, 3};
			case "hut" -> new int[] {4, 4};
			case "tower" -> new int[] {3, 3};
			case "cistern", "pen" -> new int[] {3, 3};
			case "basin" -> new int[] {1, 1};
			case "well", "racks", "nets", "icehouse" -> new int[] {2, 2};
			case "cellar" -> new int[] {3, 3};
			default -> new int[] {3, 3};
		};
	}

	private static final class Job {
		final Iterator<Map.Entry<BlockPos, BlockState>> left;

		Job(Map<BlockPos, BlockState> blocks) {
			this.left = blocks.entrySet().iterator();
		}
	}

	/** By a hold's middle: what's going up, and what found no room (and till when). */
	private static final Map<BlockPos, ArrayDeque<Job>> JOBS = new HashMap<>();
	private static final Map<String, Long> NO_ROOM = new HashMap<>();

	private WrothBuilds() {
	}

	static void clear() {
		JOBS.clear();
		NO_ROOM.clear();
	}

	/** Whether nothing's going up in {@code hold} just now. */
	static boolean done(WrothHolds.Hold hold) {
		ArrayDeque<Job> jobs = JOBS.get(hold.at());
		return jobs == null || jobs.isEmpty();
	}

	/** Everything a hold at {@code step} should have, in the order it's wanted. */
	static List<String> wanted(WrothHolds.Life life) {
		List<String> out = new ArrayList<>();
		int step = life.step();
		if (life.camp()) {
			out.addAll(List.of("fire", "tent", "basin"));
			out.addAll(WrothWays.builds(life));
			out.addAll(List.of("tent", "tent"));
		}
		if (step >= 1) {
			out.addAll(List.of("cistern", "pen"));
			if (!life.camp()) {
				out.addAll(WrothWays.builds(life));
			}
			ring(out, "palisade");
			out.add("hut");
		}
		if (step >= 2) {
			out.addAll(List.of("hut", "hut"));
		}
		if (step >= 3) {
			ring(out, "wall");
			out.add("tower");
		}
		for (int i = 4; i <= step; i++) {
			out.addAll(List.of("hut", "hut"));
		}
		return out;
	}

	private static void ring(List<String> out, String what) {
		for (int i = 0; i < PARTS; i++) {
			out.add(what + "_" + i);
		}
	}

	// ---------------------------------------------------------------- putting it up

	/** Every five ticks, for a hold with a player near: the next few blocks. */
	static void tick(ServerLevel level, WrothHolds.Hold hold) {
		ArrayDeque<Job> jobs = JOBS.get(hold.at());
		if (jobs == null || jobs.isEmpty()) {
			return;
		}
		Job job = jobs.peek();
		int left = -1;
		while (job.left.hasNext() && left != 0) {
			Map.Entry<BlockPos, BlockState> next = job.left.next();
			BlockPos at = next.getKey();
			if (!level.isLoaded(at) || level.getBlockState(at) == next.getValue()) {
				continue;
			}
			boolean watched = watched(level, at);
			if (left < 0) {
				left = watched ? SLOW : FAST;
			}
			level.setBlock(at, next.getValue(), Block.UPDATE_CLIENTS | Block.UPDATE_NEIGHBORS);
			if (watched && !next.getValue().isAir()) {
				level.playSound(null, at, next.getValue().getSoundType().getPlaceSound(), SoundSource.BLOCKS, 0.6F, 0.8F);
				level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, next.getValue()), at.getX() + 0.5, at.getY() + 0.5, at.getZ() + 0.5, 3, 0.25, 0.25, 0.25, 0.02);
			}
			left--;
		}
		if (!job.left.hasNext()) {
			jobs.poll();
		}
	}

	private static boolean watched(ServerLevel level, BlockPos at) {
		for (ServerPlayer player : level.players()) {
			if (!player.isSpectator() && player.blockPosition().closerThan(at, WATCHED)) {
				return true;
			}
		}
		return false;
	}

	/** Every couple of seconds, for a hold with a player near: starts the next thing it wants and hasn't got. {@code hold} with it added. */
	static WrothHolds.Hold mind(ServerLevel level, WrothHolds.Hold hold, long time) {
		ArrayDeque<Job> jobs = JOBS.computeIfAbsent(hold.at(), k -> new ArrayDeque<>());
		if (!jobs.isEmpty() || hold.people() == 0) {
			return hold;
		}
		WrothHolds.Life life = hold.life();
		List<String> has = new ArrayList<>(life.built().stream().map(Built::what).toList());
		for (String what : wanted(life)) {
			if (has.remove(what) || NO_ROOM.getOrDefault(hold.at().asLong() + what, 0L) > time) {
				continue;
			}
			Built built = start(level, hold, what, jobs);
			if (built == null) {
				NO_ROOM.put(hold.at().asLong() + what, time + AGAIN);
				continue;
			}
			List<Built> all = new ArrayList<>(life.built());
			all.add(built);
			return hold.living(life.built(all));
		}
		return hold;
	}

	private static @Nullable Built start(ServerLevel level, WrothHolds.Hold hold, String what, ArrayDeque<Job> jobs) {
		int part = what.indexOf('_');
		if (part > 0) {
			if (!hold.life().camp() && walled(level, hold)) {
				return new Built(what, hold.at(), 0);
			}
			Map<BlockPos, BlockState> blocks = ring(level, hold, what.substring(0, part), Integer.parseInt(what.substring(part + 1)));
			if (blocks == null) {
				return null;
			}
			jobs.add(new Job(blocks));
			return new Built(what, hold.at(), 0);
		}
		RandomSource random = level.getRandom();
		int turn = random.nextInt(4);
		BlockPos at = what.equals("fire") ? spot(level, hold.at(), size(what), 0) : find(level, hold, what, turn);
		if (at == null) {
			return null;
		}
		jobs.add(new Job(stands(level, at, what, turn, hold.life().human())));
		return new Built(what, at, turn);
	}

	/** Everything to place for {@code what} at {@code at}: its footing, the room it needs, and the thing itself. */
	private static Map<BlockPos, BlockState> stands(ServerLevel level, BlockPos at, String what, int turn, boolean human) {
		Rotation way = Rotation.values()[turn & 3];
		Map<BlockPos, BlockState> plan = plan(what, human).at(at, way);
		Map<BlockPos, BlockState> out = new java.util.LinkedHashMap<>();
		int[] size = size(what);
		int hx = (turn & 1) == 0 ? size[0] : size[1], hz = (turn & 1) == 0 ? size[1] : size[0];
		BlockState earth = WrothPlan.state("coarse_dirt"), air = WrothPlan.state("air");
		for (int x = -hx; x <= hx; x++) {
			for (int z = -hz; z <= hz; z++) {
				for (int y = -1; y >= -4; y--) {
					BlockPos under = at.offset(x, y, z);
					if (level.getBlockState(under).canBeReplaced() && !plan.containsKey(under)) {
						out.put(under, earth);
					}
				}
				for (int y = 0; y <= 3; y++) {
					BlockPos in = at.offset(x, y, z);
					if (!plan.containsKey(in) && !level.getBlockState(in).isAir()) {
						out.put(in, air);
					}
				}
			}
		}
		out.putAll(plan);
		return out;
	}

	// ---------------------------------------------------------------- finding room

	/** Level ground for {@code what} inside {@code hold}'s bounds and clear of everything it has, or null. */
	private static @Nullable BlockPos find(ServerLevel level, WrothHolds.Hold hold, String what, int turn) {
		RandomSource random = level.getRandom();
		int[] size = size(what);
		int wide = Math.max(size[0], size[1]), reach = hold.life().reach();
		for (int i = 0; i < TRIES; i++) {
			// (from the middle out)
			double a = random.nextDouble() * Math.PI * 2.0, r = Mth.lerp(Math.sqrt((i + 1.0) / TRIES), 7.0 + wide, Math.max(9.0 + wide, reach - wide - 2.0));
			BlockPos near = BlockPos.containing(hold.at().getX() + Math.cos(a) * r, hold.at().getY(), hold.at().getZ() + Math.sin(a) * r);
			boolean clear = hold.life().built().stream().noneMatch(b -> b.what().indexOf('_') < 0
				&& Math.max(Math.abs(b.at().getX() - near.getX()), Math.abs(b.at().getZ() - near.getZ())) < wide + Math.max(size(b.what())[0], size(b.what())[1]) + 2);
			BlockPos at = clear ? spot(level, near, size, turn) : null;
			if (at != null) {
				return at;
			}
		}
		return null;
	}

	/** The ground at (x, z) of {@code near}, if all of it for {@code size} is bare earth and nearly level; else null. */
	static @Nullable BlockPos spot(ServerLevel level, BlockPos near, int[] size, int turn) {
		int hx = (turn & 1) == 0 ? size[0] : size[1], hz = (turn & 1) == 0 ? size[1] : size[0];
		int least = Integer.MAX_VALUE, most = Integer.MIN_VALUE, sum = 0, n = 0;
		for (int x = -hx; x <= hx; x++) {
			for (int z = -hz; z <= hz; z++) {
				int bx = near.getX() + x, bz = near.getZ() + z;
				int y = ground(level, bx, bz);
				if (y == Integer.MIN_VALUE) {
					return null;
				}
				least = Math.min(least, y);
				most = Math.max(most, y);
				if (most - least > SLOPE) {
					return null;
				}
				sum += y;
				n++;
			}
		}
		return new BlockPos(near.getX(), Math.round(sum / (float) n), near.getZ());
	}

	/** The height to stand at on the bare burnt ground of (x, z); {@link Integer#MIN_VALUE} if it isn't made or burnt yet or anything's built there. */
	static int ground(ServerLevel level, int x, int z) {
		if (!level.hasChunk(x >> 4, z >> 4) || !level.getChunk(x >> 4, z >> 4).getAttachedOrElse(WrothLand.BURNT, false)) {
			return Integer.MIN_VALUE;
		}
		BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) - 1, z);
		return bare(level.getBlockState(at)) && level.getFluidState(at).isEmpty() ? at.getY() + 1 : Integer.MIN_VALUE;
	}

	/** Whether {@code state} is ground to build on there: earth, or what burning left of it. */
	static boolean bare(BlockState state) {
		return WrothLand.earth(state) || state.is(Blocks.SOUL_SOIL) || state.is(Blocks.BASALT) || state.is(Blocks.NETHERRACK) || state.is(Blocks.TUFF) || state.is(Blocks.BLACKSTONE);
	}

	/** Whether {@code hold} has a wall round it already, from before (many a town had one): something tall stands across most of the ways in. */
	private static boolean walled(ServerLevel level, WrothHolds.Hold hold) {
		int found = 0;
		for (int i = 0; i < PARTS; i++) {
			double a = (i + 0.5) * Math.PI * 2.0 / PARTS;
			int before = Integer.MIN_VALUE;
			for (int r = Math.max(12, hold.life().reach() - 14); r < hold.life().reach() + 18; r++) {
				int x = Mth.floor(hold.at().getX() + Math.cos(a) * r), z = Mth.floor(hold.at().getZ() + Math.sin(a) * r);
				if (!level.hasChunk(x >> 4, z >> 4)) {
					break;
				}
				BlockPos top = new BlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) - 1, z);
				if (bare(level.getBlockState(top))) {
					before = top.getY();
				} else if (before != Integer.MIN_VALUE && top.getY() - before >= 4 && WrothPlan.state(tip(hold.life().human())).getBlock() != level.getBlockState(top).getBlock()) {
					found++;
					break;
				}
			}
		}
		return found >= PARTS / 2;
	}

	/** One part of the ring wall round {@code hold}; null while its land isn't there. */
	private static @Nullable Map<BlockPos, BlockState> ring(ServerLevel level, WrothHolds.Hold hold, String what, int part) {
		Map<BlockPos, BlockState> low = new java.util.LinkedHashMap<>();
		int reach = hold.life().reach();
		boolean stone = what.equals("wall"), human = hold.life().human();
		double from = part * Math.PI * 2.0 / PARTS, to = from + Math.PI * 2.0 / PARTS;
		int around = Math.max(4, Mth.ceil((to - from) * reach * 2.0));
		boolean any = false;
		List<BlockPos> feet = new ArrayList<>();
		for (int i = 0; i <= around; i++) {
			double a = Mth.lerp(i / (double) around, from, to);
			for (int thick = 0; thick < (stone ? 2 : 1); thick++) {
				int x = Mth.floor(hold.at().getX() + Math.cos(a) * (reach + thick)), z = Mth.floor(hold.at().getZ() + Math.sin(a) * (reach + thick));
				if (!level.hasChunk(x >> 4, z >> 4) || !level.getChunk(x >> 4, z >> 4).getAttachedOrElse(WrothLand.BURNT, false)) {
					return null;
				}
				any = true;
				int dx = Math.abs(x - hold.at().getX()), dz = Math.abs(z - hold.at().getZ());
				if (dx < GATE || dz < GATE) {
					continue;
				}
				int y = foot(level, x, z, human);
				BlockPos foot = new BlockPos(x, y, z);
				if (y != Integer.MIN_VALUE && !feet.contains(foot)) {
					feet.add(foot);
				}
			}
		}
		if (!any) {
			return null;
		}
		int high = stone ? 6 : 4;
		for (int y = -1; y <= high; y++) {
			for (BlockPos foot : feet) {
				String block = stone ? stone(foot, y, high, human) : log(foot, y, high, human);
				if (block != null && (y >= 0 || level.getBlockState(foot.below()).canBeReplaced())) {
					low.put(foot.above(y), WrothPlan.state(block));
				}
			}
		}
		return low;
	}

	/** Where a wall's foot stands at (x, z): on the bare ground, or on the ground under the palisade it takes the place of. */
	private static int foot(ServerLevel level, int x, int z, boolean human) {
		int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
		BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos(x, y - 1, z);
		for (int i = 0; i < 6 && (level.getBlockState(at).is(WrothPlan.state(timber(human)).getBlock()) || level.getBlockState(at).is(WrothPlan.state(tip(human)).getBlock())); i++) {
			at.move(0, -1, 0);
		}
		return bare(level.getBlockState(at)) ? at.getY() + 1 : Integer.MIN_VALUE;
	}

	private static String timber(boolean human) {
		return human ? "spruce_log" : "dark_oak_log";
	}

	private static String tip(boolean human) {
		return human ? "spruce_fence" : "pointed_dripstone[vertical_direction=up,thickness=tip]";
	}

	private static @Nullable String log(BlockPos foot, int y, int high, boolean human) {
		int top = high - 2 + Math.floorMod(foot.getX() * 7 + foot.getZ() * 13, 2);
		return y < top ? timber(human) : y == top ? tip(human) : null;
	}

	private static @Nullable String stone(BlockPos foot, int y, int high, boolean human) {
		if (y == high) {
			return null;
		}
		if (y == high - 1) {
			// (merlons, two on and two off)
			return Math.floorMod(foot.getX() + foot.getZ(), 4) < 2 ? human ? "cobblestone" : "blackstone" : null;
		}
		int roll = Math.floorMod(foot.getX() * 31 + foot.getZ() * 17 + y * 7, 6);
		return human ? roll == 0 ? "andesite" : roll < 3 ? "stone_bricks" : "cobblestone" : roll == 0 ? "bone_block" : roll < 3 ? "cobbled_deepslate" : "blackstone";
	}

	// ---------------------------------------------------------------- what each looks like

	static WrothPlan plan(String what, boolean human) {
		WrothPlan p = new WrothPlan();
		switch (what) {
			case "fire" -> fire(p, human);
			case "tent" -> tent(p, human);
			case "hut" -> hut(p, human);
			case "tower" -> tower(p, human);
			case "cistern" -> cistern(p, human);
			case "basin" -> basin(p, human);
			case "pen" -> pen(p, human);
			case "well" -> well(p, human);
			case "racks" -> racks(p, human);
			case "nets" -> nets(p, human);
			case "icehouse" -> icehouse(p, human);
			case "cellar" -> cellar(p, human);
			default -> {
			}
		}
		return p;
	}

	private static void fire(WrothPlan p, boolean human) {
		p.put(0, 0, 0, human ? "campfire[lit=true]" : "soul_campfire[lit=true]");
		p.put(-2, 0, 0, "stripped_spruce_log[axis=z]").put(-2, 0, 1, "stripped_spruce_log[axis=z]");
		p.put(2, 0, -1, "stripped_spruce_log[axis=z]").put(2, 0, 0, "stripped_spruce_log[axis=z]");
		p.put(0, 0, 2, human ? "barrel[facing=up]" : "bone_block[axis=x]").put(1, 0, -2, "cobblestone_slab");
	}

	/** Kitchen's grates three by three, sunk in a stone lip under a gallows with two hooks; chains hang from its ends ({@link WrothBlood#posts}). */
	private static void cistern(WrothPlan p, boolean human) {
		String lip = human ? "cobblestone_slab" : "blackstone_slab", post = human ? "spruce_log" : "dark_oak_log", floor = human ? "cobblestone" : "blackstone";
		p.fill(-2, -1, -2, 2, -1, 2, floor);
		for (int x = -2; x <= 2; x++) {
			for (int z = -2; z <= 2; z++) {
				if (Math.abs(x) == 2 && Math.abs(z) == 2) {
					p.fill(x, 0, z, x, 3, z, post + "[axis=y]");
				} else if (Math.abs(x) == 2 || Math.abs(z) == 2) {
					p.put(x, 0, z, lip);
				} else {
					p.put(x, 0, z, "jaymoskitchen:blood_grate");
				}
			}
		}
		for (int s = -2; s <= 2; s += 4) {
			p.fill(-3, 4, s, 3, 4, s, post + "[axis=x]");
			p.fill(s, 4, -1, s, 4, 1, post + "[axis=z]");
			p.put(-3, 3, s, "iron_chain[axis=y]").put(3, 3, s, "iron_chain[axis=y]").put(-3, 2, s, "iron_chain[axis=y]").put(3, 2, s, "iron_chain[axis=y]");
		}
		p.fill(-1, 4, 0, 1, 4, 0, post + "[axis=x]");
		p.put(-1, 3, 0, "jaymoskitchen:meat_hook").put(1, 3, 0, "jaymoskitchen:meat_hook");
		if (!human) {
			p.put(-2, 5, -2, "skeleton_skull[rotation=2]").put(2, 5, 2, "skeleton_skull[rotation=10]");
		}
	}

	/** A camp's: one grate under one hook on two poles. */
	private static void basin(WrothPlan p, boolean human) {
		String post = human ? "spruce_fence" : "dark_oak_fence";
		p.put(0, -1, 0, "cobblestone").put(0, 0, 0, "jaymoskitchen:blood_grate");
		p.fill(-1, 0, 0, -1, 2, 0, post).fill(1, 0, 0, 1, 2, 0, post);
		p.fill(-1, 3, 0, 1, 3, 0, human ? "stripped_spruce_log[axis=x]" : "stripped_dark_oak_log[axis=x]").put(0, 2, 0, "jaymoskitchen:meat_hook");
	}

	/** A fenced pen with a gate on its near side. */
	private static void pen(WrothPlan p, boolean human) {
		String wood = human ? "spruce" : "dark_oak";
		for (int i = -3; i <= 3; i++) {
			String along = "[east=" + (i < 3) + ",west=" + (i > -3) + "]", across = "[north=" + (i > -3) + ",south=" + (i < 3) + "]";
			p.put(i, 0, -3, wood + "_fence" + along).put(i, 0, 3, wood + "_fence" + along);
			if (Math.abs(i) < 3) {
				p.put(-3, 0, i, wood + "_fence" + across).put(3, 0, i, wood + "_fence" + across);
			}
		}
		p.put(-3, 0, -3, wood + "_log").put(3, 0, -3, wood + "_log").put(-3, 0, 3, wood + "_log").put(3, 0, 3, wood + "_log");
		p.put(0, 0, 3, wood + "_fence_gate[facing=south]");
		p.fill(-2, 0, -2, 2, 0, 2, "air");
		p.put(-2, 0, -2, "hay_block[axis=x]").put(2, 0, -2, "composter[level=4]");
	}

	/** A stone lip round a shaft that goes down a long way, a winch over it, and what's been drawn standing by it. */
	private static void well(WrothPlan p, boolean human) {
		String lip = human ? "cobblestone" : "blackstone", post = human ? "spruce_fence" : "dark_oak_fence";
		for (int y = -20; y <= 0; y++) {
			for (int x = -1; x <= 1; x++) {
				for (int z = -1; z <= 1; z++) {
					p.put(x, y, z, x != 0 || z != 0 ? y == 0 ? lip + "_wall" : lip : y == -20 ? lip : y <= -18 ? "water" : "air");
				}
			}
		}
		p.fill(-1, 1, 0, -1, 2, 0, post).fill(1, 1, 0, 1, 2, 0, post).fill(-1, 3, 0, 1, 3, 0, human ? "stripped_spruce_log[axis=x]" : "stripped_dark_oak_log[axis=x]");
		p.fill(0, -2, 0, 0, 2, 0, "iron_chain[axis=y]");
		p.put(2, 0, 0, "water_cauldron[level=2]").put(-2, 0, 1, "barrel[facing=up]");
	}

	/** Three of Kitchen's drying racks and a smoker. */
	private static void racks(WrothPlan p, boolean human) {
		p.put(-1, 0, -1, "jaymoskitchen:drying_rack[facing=north]").put(1, 0, -1, "jaymoskitchen:drying_rack[facing=north]").put(0, 0, 1, "jaymoskitchen:drying_rack[facing=north]");
		p.put(0, 0, -1, "smoker[facing=south,lit=true]");
		p.put(-2, 0, 1, human ? "barrel[facing=up]" : "decorated_pot").put(2, 0, 1, "bone_block[axis=x]");
	}

	/** Cloth hung between poles, and what it drips into. */
	private static void nets(WrothPlan p, boolean human) {
		String post = human ? "stripped_spruce_log[axis=y]" : "stripped_dark_oak_log[axis=y]";
		p.put(-1, 0, 0, "cauldron").put(1, 0, 0, "cauldron");
		for (int x = -2; x <= 2; x += 2) {
			p.fill(x, 0, 0, x, 3, 0, post);
		}
		p.fill(-1, 1, 0, -1, 3, 0, "jaymospowers:mist_net[east=true,west=true]").fill(1, 1, 0, 1, 3, 0, "jaymospowers:mist_net[east=true,west=true]");
	}

	/** Ice from the peaks, stacked under a low roof of mud. */
	private static void icehouse(WrothPlan p, boolean human) {
		String wall = human ? "packed_mud" : "mud_bricks";
		for (int x = -2; x <= 2; x++) {
			for (int z = -2; z <= 2; z++) {
				boolean edge = Math.abs(x) == 2 || Math.abs(z) == 2, corner = Math.abs(x) == 2 && Math.abs(z) == 2;
				p.put(x, -1, z, "packed_mud");
				if (edge && !corner && (x != 0 || z != 2)) {
					p.fill(x, 0, z, x, 1, z, wall);
				} else {
					p.fill(x, 0, z, x, 1, z, "air");
				}
				if (!edge) {
					p.put(x, 2, z, wall);
				}
			}
		}
		p.put(0, 0, 0, "packed_ice").put(-1, 0, 0, "packed_ice").put(0, 0, -1, "packed_ice").put(0, 1, 0, "packed_ice");
	}

	/** A hatch and a ladder down to a damp room of glowing caps. */
	private static void cellar(WrothPlan p, boolean human) {
		String wall = human ? "mossy_cobblestone" : "packed_mud", roof = human ? "spruce_planks" : "mud_bricks";
		for (int x = -3; x <= 3; x++) {
			for (int z = -3; z <= 3; z++) {
				boolean edge = Math.abs(x) == 3 || Math.abs(z) == 3;
				p.put(x, -6, z, edge ? wall : Math.floorMod(x * 3 + z * 5, 7) == 0 ? "mud" : "podzol[snowy=false]");
				for (int y = -5; y <= -3; y++) {
					p.put(x, y, z, edge ? wall : "air");
				}
				p.put(x, -2, z, roof).put(x, -1, z, "coarse_dirt");
			}
		}
		p.put(-3, -1, 0, wall).put(-3, 0, 0, human ? "cobblestone" : "blackstone");
		for (int y = -5; y <= -1; y++) {
			p.put(-2, y, 0, "ladder[facing=east]");
		}
		p.put(-2, 0, 0, (human ? "spruce" : "dark_oak") + "_trapdoor[facing=east,half=bottom,open=false]");
		WrothWays.shelves("cellar").forEach((at, what) -> p.put(at.getX(), at.getY(), at.getZ(), what));
		p.put(-2, -5, -2, "water_cauldron[level=1]").put(0, -3, 0, human ? "lantern[hanging=true]" : "soul_lantern[hanging=true]");
	}

	/** Hides over a ridge pole, open at one end. */
	private static void tent(WrothPlan p, boolean human) {
		String hide = human ? "brown_wool" : "gray_wool", patch = human ? "white_terracotta" : "brown_wool";
		for (int z = -2; z <= 2; z++) {
			for (int s = -1; s <= 1; s += 2) {
				p.put(s * 2, 0, z, z == 1 && s == 1 ? patch : hide).put(s, 1, z, hide);
			}
			p.put(0, 2, z, z == -1 ? patch : hide);
		}
		p.put(-1, 0, -2, hide).put(0, 0, -2, hide).put(1, 0, -2, hide).put(0, 1, -2, hide);
		p.put(0, 0, 3, "air");
		p.put(-1, 0, 0, "hay_block[axis=z]").put(-1, 0, -1, "hay_block[axis=z]").put(1, 0, -1, human ? "barrel[facing=up]" : "decorated_pot");
	}

	/** One room, a door hole, a fire's light in the window. */
	private static void hut(WrothPlan p, boolean human) {
		String post = human ? "spruce_log" : "dark_oak_log", wall = human ? "spruce_planks" : "packed_mud", low = human ? "cobblestone" : "blackstone";
		String roof = human ? "dark_oak_stairs" : "mud_brick_stairs", ridge = human ? "dark_oak_slab" : "mud_brick_slab";
		p.fill(-3, -1, -3, 3, -1, 3, human ? "spruce_planks" : "packed_mud");
		for (int x = -3; x <= 3; x++) {
			for (int z = -3; z <= 3; z++) {
				boolean side = Math.abs(x) == 3, end = Math.abs(z) == 3;
				if (side && end) {
					p.fill(x, 0, z, x, 2, z, post);
				} else if (side || end) {
					p.put(x, 0, z, low).fill(x, 1, z, x, 2, z, wall);
				} else {
					p.fill(x, 0, z, x, 2, z, "air");
				}
			}
		}
		// the door hole, and a window each side
		p.fill(0, 0, 3, 0, 1, 3, "air");
		p.put(-3, 1, 0, human ? "spruce_fence" : "iron_bars").put(3, 1, 0, human ? "spruce_fence" : "iron_bars");
		// the roof, ridge along z
		for (int z = -4; z <= 4; z++) {
			for (int k = 0; k < 4; k++) {
				p.put(-4 + k, 2 + k, z, roof + "[facing=east,half=bottom]").put(4 - k, 2 + k, z, roof + "[facing=west,half=bottom]");
			}
			p.put(0, 5, z, human ? "dark_oak_planks" : "mud_bricks").put(0, 6, z, ridge);
		}
		for (int z = -3; z <= 3; z += 6) {
			p.fill(-2, 3, z, 2, 3, z, wall).fill(-1, 4, z, 1, 4, z, wall);
		}
		p.fill(-2, 3, -2, 2, 3, 2, "air").fill(-1, 4, -2, 1, 4, 2, "air");
		p.put(0, 4, 0, human ? "lantern[hanging=true]" : "soul_lantern[hanging=true]");
		// what's in it
		p.put(-2, 0, -2, "hay_block[axis=x]").put(-1, 0, -2, "hay_block[axis=x]").put(2, 0, -2, "hay_block[axis=z]").put(2, 0, -1, "hay_block[axis=z]");
		p.put(-2, 0, 1, human ? "barrel[facing=up]" : "decorated_pot").put(2, 0, 2, human ? "crafting_table" : "skeleton_skull[rotation=6]");
	}

	/** A square tower with a ladder up it and a fire on top. */
	private static void tower(WrothPlan p, boolean human) {
		String wall = human ? "stone_bricks" : "cobbled_deepslate", other = human ? "cobblestone" : "blackstone", floor = human ? "spruce_planks" : "dark_oak_planks";
		for (int y = -1; y <= 10; y++) {
			for (int x = -2; x <= 2; x++) {
				for (int z = -2; z <= 2; z++) {
					boolean edge = Math.abs(x) == 2 || Math.abs(z) == 2;
					if (edge || y == -1) {
						p.put(x, y, z, Math.floorMod(x * 5 + z * 3 + y * 7, 5) < 2 ? other : wall);
					} else {
						p.put(x, y, z, y == 5 || y == 10 ? floor : "air");
					}
				}
			}
		}
		p.fill(-3, 10, -3, 3, 10, -3, wall).fill(-3, 10, 3, 3, 10, 3, wall).fill(-3, 10, -2, -3, 10, 2, wall).fill(3, 10, -2, 3, 10, 2, wall);
		for (int i = -3; i <= 3; i += 2) {
			p.put(i, 11, -3, other).put(i, 11, 3, other).put(-3, 11, i, other).put(3, 11, i, other);
		}
		p.fill(0, 0, 2, 0, 1, 2, "air");
		for (int y = 0; y <= 10; y++) {
			p.put(0, y, -1, "ladder[facing=south]");
		}
		for (int y = 3; y <= 8; y += 5) {
			p.put(-2, y, 0, "iron_bars").put(2, y, 0, "iron_bars").put(0, y, 2, "iron_bars");
		}
		p.put(1, 11, 1, human ? "campfire[lit=true]" : "soul_campfire[lit=true]");
	}
}

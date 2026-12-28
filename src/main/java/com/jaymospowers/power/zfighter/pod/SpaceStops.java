package com.jaymospowers.power.zfighter.pod;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.compat.KingdomsCompat;
import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.power.zfighter.SpaceFlight;
import com.jaymospowers.power.zfighter.fuel.PodFuel;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.trading.ItemCost;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.MerchantOffers;
import net.minecraft.world.level.ItemLike;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The trade stops ({@link SpacePlaces.Kind#STOP}): stations of the Tinkerer's, built of blocks out in deep space itself, where a
 * ship really stands on a pad and you really walk about, with air and weight of their own ({@link SpaceDecks}). A round hall under
 * a glass roof with three counters in it, and three gangways out to three landing pads. Each is raised the first time a ship
 * comes near, and what players do to it stays done. The lost Wayfarer ({@link SpacePlaces.Kind#DERELICT}) is another, with two pads the
 * looters have laid out to her, and the Farwatch's post at the Far Shore ({@link SpacePlaces.Kind#WATCH}) a third, in rock.
 * <p>
 * Calling ahead (looking at it and pressing the autopilot key) gets a free pad lit for you; the autopilot sets down on it by itself.
 * By hand, slow beside the stop and hold sneak. The counters are the vanilla trade screen: fuel and stages, pod parts, and one that
 * buys what you dig out of the belts.
 */
public final class SpaceStops {
	// ---- tuning ----
	/** The hall's half width and how high its walls are, how far out the pads are, and a pad's half width. */
	static final int HALL = 9, WALLS = 5, PAD_OFF = 21, PAD = 4;
	/** Within this of its middle (flat, and up or down from the deck) there is air and weight (blocks). */
	static final double AIR = 28.0, AIR_UP = 16.0, AIR_DOWN = 3.5;
	/** It is raised with a ship this near (blocks). */
	static final double RAISES = 340.0;
	/** A pad is taken with a pod this near it (blocks). */
	static final double TAKEN = 3.5;
	/** How many of each trade before it's out of stock (each time the counter is opened it is full again, as the Patrol's is). */
	private static final int STOCK = 12;
	/** Which way each pad lies. */
	private static final Direction[] ARMS = {Direction.NORTH, Direction.EAST, Direction.WEST}, SIDES = {Direction.EAST, Direction.WEST};
	/** The lost Wayfarer's deck reaches this far out to where the gangways looters have laid to her begin. */
	private static final int HER_SIDE = 5;
	/** On deep space: the wrecks that have been put out, a bit for each place (what is taken out of one is gone for good). */
	private static final AttachmentType<Integer> WRECKED = AttachmentRegistry.create(JaymosPowers.id("space_wrecks_raised"), b -> b.persistent(Codec.INT));
	/** The light over a pad kept for somebody. */
	private static final int GUIDE_RGB = 0x9FE0C0;

	private SpaceStops() {
	}

	static void init() {
		UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
			if (!(player instanceof ServerPlayer server) || !(level instanceof ServerLevel space) || space.dimension() != SpaceFlight.DEEP_SPACE) {
				return InteractionResult.PASS;
			}
			SpacePlaces.Place stop = at(hit.getBlockPos());
			if (stop == null) {
				return InteractionResult.PASS;
			}
			BlockPos off = hit.getBlockPos().subtract(centre(stop));
			for (int i = 0; i < 3; i++) {
				if (off.equals(counter(i)) && !space.getBlockState(hit.getBlockPos()).isAir()) {
					trade(server, i, hit.getBlockPos());
					return InteractionResult.SUCCESS_SERVER;
				}
			}
			return InteractionResult.PASS;
		});
	}

	/** The middle of {@code stop}'s deck. */
	static BlockPos centre(SpacePlaces.Place stop) {
		return BlockPos.containing(stop.centre());
	}

	/** The stop whose deck {@code pos} is on or by, or null. */
	private static SpacePlaces.@Nullable Place at(BlockPos pos) {
		for (SpacePlaces.Place place : SpacePlaces.ALL) {
			if ((place.kind() == SpacePlaces.Kind.STOP || place.kind() == SpacePlaces.Kind.WATCH) && Math.abs(pos.getX() - place.centre().x) < AIR && Math.abs(pos.getZ() - place.centre().z) < AIR
				&& Math.abs(pos.getY() - place.centre().y) < AIR_UP) {
				return place;
			}
		}
		return null;
	}

	/** Whether {@code entity} is where a stop's air is. */
	static boolean inside(Entity entity) {
		if (entity.level().dimension() != SpaceFlight.DEEP_SPACE) {
			return false;
		}
		for (SpacePlaces.Place place : SpacePlaces.ALL) {
			if (!place.decked()) {
				continue;
			}
			Vec3 off = entity.position().subtract(Vec3.atCenterOf(centre(place)));
			if (off.horizontalDistanceSqr() < AIR * AIR && off.y > -AIR_DOWN && off.y < AIR_UP) {
				return true;
			}
		}
		return false;
	}

	// ---------------------------------------------------------------- the pads

	/** Pad {@code i}'s middle: the block a pod stands in. */
	static BlockPos pad(SpacePlaces.Place stop, int i) {
		return centre(stop).relative(arms(stop)[i], PAD_OFF).above();
	}

	private static Direction[] arms(SpacePlaces.Place stop) {
		return stop.kind() == SpacePlaces.Kind.DERELICT ? SIDES : ARMS;
	}

	/** A pad with nothing standing on it, the nearest {@code from} (any pad, when they are all taken). */
	static int freePad(ServerLevel space, SpacePlaces.Place stop, Vec3 from) {
		int found = 0;
		double best = Double.MAX_VALUE;
		for (int i = 0; i < arms(stop).length; i++) {
			BlockPos pad = pad(stop, i);
			double d = from.distanceTo(Vec3.atCenterOf(pad)) + (space.getEntitiesOfClass(PodEntity.class, new AABB(pad).inflate(TAKEN), pod -> true).isEmpty() ? 0.0 : 1.0E5);
			if (d < best) {
				best = d;
				found = i;
			}
		}
		return found;
	}

	/** The pad kept for a ship on its way in: its lamps lit, and a light standing over it; dark again with {@code on} false. */
	static void light(ServerLevel space, SpacePlaces.Place stop, int i, boolean on) {
		BlockPos pad = pad(stop, i).below();
		if (space.getChunkSource().getChunkNow(pad.getX() >> 4, pad.getZ() >> 4) == null) {
			return;
		}
		BlockState now = lamp(on);
		for (int[] at : LAMPS) {
			BlockPos lamp = pad.offset(at[0], 0, at[1]);
			BlockState was = space.getBlockState(lamp);
			// (only ever one of the two: whatever else somebody has put there stays)
			if ((was.is(Blocks.REDSTONE_LAMP) || was.is(Blocks.SEA_LANTERN)) && !was.is(now.getBlock())) {
				set(space, lamp, now);
			}
		}
		if (on) {
			Vec3 foot = Vec3.atCenterOf(pad).add(0.0, 1.0, 0.0);
			MagicFx.beam(space, foot, foot.add(0.0, 60.0, 0.0), 0.25F, GUIDE_RGB, 12);
		}
	}

	/** The lamps at a pad's corners. */
	private static final int[][] LAMPS = {{PAD - 1, PAD - 1}, {PAD - 1, 1 - PAD}, {1 - PAD, PAD - 1}, {1 - PAD, 1 - PAD}};

	private static BlockState lamp(boolean on) {
		return (on ? Blocks.SEA_LANTERN : Blocks.REDSTONE_LAMP).defaultBlockState();
	}

	// ---------------------------------------------------------------- the station

	/** Raises {@code stop} if it isn't there. */
	public static void ensure(ServerLevel space, SpacePlaces.Place stop) {
		BlockPos c = centre(stop);
		int reach = PAD_OFF + PAD + 2;
		for (int x = c.getX() - reach >> 4; x <= c.getX() + reach >> 4; x++) {
			for (int z = c.getZ() - reach >> 4; z <= c.getZ() + reach >> 4; z++) {
				space.getChunk(x, z);
			}
		}
		if (stop.kind() == SpacePlaces.Kind.DERELICT) {
			int bit = 1 << SpacePlaces.ALL.indexOf(stop), put = space.getAttachedOrElse(WRECKED, 0);
			if ((put & bit) == 0) {
				space.setAttached(WRECKED, put | bit);
				for (Direction side : SIDES) {
					arm(space, c, side, HER_SIDE);
				}
				KingdomsCompat.call("sailing.StarDesigns", "wreck", new Class<?>[] {ServerLevel.class, BlockPos.class}, null, space, c);
			}
			return;
		}
		// (its keystone, under the middle of the hall, says it has been built)
		if (space.getBlockState(c.below(4)).is(Blocks.LODESTONE)) {
			return;
		}
		if (stop.kind() == SpacePlaces.Kind.WATCH) {
			watch(space, c);
			return;
		}
		BlockState copper = Blocks.CUT_COPPER.waxed().unaffected().defaultBlockState(), green = Blocks.CUT_COPPER.waxed().weathered().defaultBlockState(),
			plank = Blocks.SPRUCE_PLANKS.defaultBlockState(), dark = Blocks.POLISHED_DEEPSLATE.defaultBlockState(),
			glass = Blocks.STAINED_GLASS.pick(DyeColor.LIGHT_BLUE).defaultBlockState(), brass = Blocks.GOLD_BLOCK.defaultBlockState(),
			log = Blocks.STRIPPED_DARK_OAK_LOG.defaultBlockState();
		// the hull under the hall, drawn in to a point, and the keystone
		for (int d = 1; d <= 6; d++) {
			int r = HALL - d;
			disc(space, c.below(d), r, d == 3 ? brass : d % 2 == 0 ? green : dark);
		}
		set(space, c.below(4), Blocks.LODESTONE.defaultBlockState());
		set(space, c.below(7), Blocks.SEA_LANTERN.defaultBlockState());
		// the hall: its floor, walls with windows between copper ribs, and a glass roof on a brass ring
		disc(space, c, HALL, plank);
		for (int x = -HALL; x <= HALL; x++) {
			for (int z = -HALL; z <= HALL; z++) {
				int d2 = x * x + z * z;
				boolean wall = d2 > (HALL - 1) * (HALL - 1) + 1 && d2 <= HALL * HALL + 1;
				if (!wall) {
					continue;
				}
				boolean rib = (x * 7 + z * 13 & 3) == 0;
				for (int y = 1; y <= WALLS; y++) {
					set(space, c.offset(x, y, z), y == 1 || y == WALLS ? copper : rib ? green : glass);
				}
				set(space, c.offset(x, 0, z), dark);
			}
		}
		for (int d = 0; d <= 4; d++) {
			int r = HALL - 1 - d * d / 2, inner = d == 4 ? -1 : HALL - 1 - (d + 1) * (d + 1) / 2;
			for (int x = -r; x <= r; x++) {
				for (int z = -r; z <= r; z++) {
					int d2 = x * x + z * z;
					if (d2 <= r * r + 1 && (inner < 0 || d2 > inner * inner + 1 || d2 > (r - 1) * (r - 1))) {
						set(space, c.offset(x, WALLS + 1 + d, z), x == 0 || z == 0 ? brassy(x, z) : glass);
					}
				}
			}
		}
		// a clock's great wheel let into the floor, and a light hung over it
		for (int x = -3; x <= 3; x++) {
			for (int z = -3; z <= 3; z++) {
				int d2 = x * x + z * z;
				if (d2 <= 10) {
					set(space, c.offset(x, 0, z), d2 == 0 ? brass : d2 >= 8 || x == 0 || z == 0 ? copper : dark);
				}
			}
		}
		for (int y = WALLS + 3; y <= WALLS + 4; y++) {
			set(space, c.offset(0, y, 0), Blocks.IRON_CHAIN.defaultBlockState());
		}
		set(space, c.offset(0, WALLS + 2, 0), Blocks.LANTERN.defaultBlockState().setValue(net.minecraft.world.level.block.LanternBlock.HANGING, true));
		// the gangways and the pads
		for (Direction arm : ARMS) {
			arm(space, c, arm, HALL - 1);
		}
		counters(space, c, log);
		// somewhere to sit
		for (int w : new int[] {-1, 1}) {
			set(space, c.offset(5 * w, 1, -4), Blocks.SPRUCE_STAIRS.defaultBlockState().setValue(StairBlock.FACING, w > 0 ? Direction.EAST : Direction.WEST));
			set(space, c.offset(4 * w, 1, -5), Blocks.SPRUCE_STAIRS.defaultBlockState().setValue(StairBlock.FACING, Direction.NORTH));
		}
	}

	/** The counters, each with what it deals in behind it. */
	private static void counters(ServerLevel space, BlockPos c, BlockState log) {
		for (int i = 0; i < 3; i++) {
			BlockPos at = c.offset(counter(i));
			set(space, at, (i == 0 ? Blocks.BLAST_FURNACE : i == 1 ? Blocks.SMITHING_TABLE : Blocks.CARTOGRAPHY_TABLE).defaultBlockState());
			Direction along = i == 0 ? Direction.EAST : Direction.SOUTH;
			for (int w : new int[] {-1, 1}) {
				set(space, at.relative(along, w), Blocks.BARREL.defaultBlockState());
			}
			set(space, at.relative(along, 1).above(), Blocks.LANTERN.defaultBlockState());
			set(space, at.relative(along, -1).above(), (i == 0 ? Blocks.CAULDRON : i == 1 ? Blocks.ANVIL : Blocks.LECTERN).defaultBlockState());
			Direction back = i == 0 ? Direction.SOUTH : i == 1 ? Direction.EAST : Direction.WEST;
			set(space, at.relative(back), i == 0 ? log.setValue(RotatedPillarBlock.AXIS, Direction.Axis.Y) : Blocks.BOOKSHELF.defaultBlockState());
		}
	}

	/**
	 * The Farwatch's post at the Far Shore: a lump of black rock like the one they live in, hollowed out, with one great window on the
	 * side the red sun is, the same three counters and pads as a stop has, and room for two to sleep.
	 */
	private static void watch(ServerLevel space, BlockPos c) {
		RandomSource random = RandomSource.create(c.asLong());
		BlockState floor = Blocks.POLISHED_DEEPSLATE.defaultBlockState(), glass = Blocks.STAINED_GLASS.pick(DyeColor.ORANGE).defaultBlockState();
		int out = HALL + 3, high = 9;
		for (int x = -out; x <= out; x++) {
			for (int z = -out; z <= out; z++) {
				for (int y = -8; y <= high; y++) {
					int flat = x * x + z * z;
					double bumps = 0.08 * Math.sin(x * 0.7) + 0.08 * Math.sin(z * 0.6 + 1.0) + 0.06 * Math.sin(y * 0.9 + x * 0.3);
					double rock = flat / (double) (out * out) + y * y / (double) (high * high);
					// (the bay the window's in stands out from the rock, which is too thin up there to hold it)
					boolean bay = x > 0 && Math.abs(z) <= 5 && y >= 1 && y <= 6 && flat <= (HALL + 1) * (HALL + 1);
					if (rock + bumps >= 1.0 && !bay && !(y == 0 && flat <= HALL * HALL)) {
						continue;
					}
					// (hollow over the floor, with a door toward each pad)
					boolean hall = y > 0 && flat / (double) (HALL * HALL) + y * y / 49.0 < 1.0;
					boolean door = y > 0 && y <= 3 && (z < 0 && Math.abs(x) <= 1 || Math.abs(z) <= 1 && x < 0 || Math.abs(z) <= 1 && x > 0 && y <= 3);
					if (hall || door) {
						continue;
					}
					// the window, over the door toward the sun and to both sides of it
					boolean pane = x > 0 && y >= 1 && y <= 5 && Math.abs(z) <= 4 && Math.abs(z) >= 2 || x > 0 && (y == 4 || y == 5) && Math.abs(z) <= 1;
					if (pane) {
						if (flat > HALL * HALL && flat <= (HALL + 1) * (HALL + 1)) {
							set(space, c.offset(x, y, z), glass);
						}
						continue;
					}
					BlockState stone = switch (random.nextInt(9)) {
						case 0 -> Blocks.BASALT.defaultBlockState();
						case 1, 2 -> Blocks.SMOOTH_BASALT.defaultBlockState();
						case 3 -> Blocks.TUFF.defaultBlockState();
						case 4 -> Blocks.COBBLED_DEEPSLATE.defaultBlockState();
						default -> Blocks.BLACKSTONE.defaultBlockState();
					};
					set(space, c.offset(x, y, z), y == 0 && flat <= HALL * HALL ? floor : stone);
				}
			}
		}
		// (its keystone, as a stop's)
		set(space, c.below(4), Blocks.LODESTONE.defaultBlockState());
		for (Direction arm : ARMS) {
			arm(space, c, arm, HALL - 1);
		}
		counters(space, c, Blocks.STRIPPED_DARK_OAK_LOG.defaultBlockState());
		// a small table with two seats, a lamp hung over it, two beds of hay and wool by the back wall, and their books
		set(space, c.offset(-3, 1, -5), Blocks.POLISHED_BLACKSTONE_SLAB.defaultBlockState());
		set(space, c.offset(-4, 1, -5), Blocks.DEEPSLATE_TILE_STAIRS.defaultBlockState().setValue(StairBlock.FACING, Direction.WEST));
		set(space, c.offset(-2, 1, -5), Blocks.DEEPSLATE_TILE_STAIRS.defaultBlockState().setValue(StairBlock.FACING, Direction.EAST));
		for (int side : new int[] {3, 5}) {
			set(space, c.offset(side, 1, -5), Blocks.HAY_BLOCK.defaultBlockState());
			set(space, c.offset(side, 1, -4), Blocks.HAY_BLOCK.defaultBlockState());
		}
		set(space, c.offset(4, 1, -5), Blocks.BOOKSHELF.defaultBlockState());
		set(space, c.offset(4, 2, -5), Blocks.LANTERN.defaultBlockState());
		for (int[] lamp : new int[][] {{0, 0}, {-5, -2}, {-2, 5}}) {
			for (int y = 4; y <= high; y++) {
				if (!space.getBlockState(c.offset(lamp[0], y, lamp[1])).isAir()) {
					set(space, c.offset(lamp[0], y - 1, lamp[1]), Blocks.LANTERN.defaultBlockState().setValue(net.minecraft.world.level.block.LanternBlock.HANGING, true));
					break;
				}
			}
		}
	}

	/** A gangway out {@code arm} from {@code from} blocks off {@code c}, and a landing pad at the end of it. */
	private static void arm(ServerLevel space, BlockPos c, Direction arm, int from) {
		BlockState copper = Blocks.CUT_COPPER.waxed().unaffected().defaultBlockState(), green = Blocks.CUT_COPPER.waxed().weathered().defaultBlockState(),
			iron = Blocks.POLISHED_ANDESITE.defaultBlockState(), dark = Blocks.POLISHED_DEEPSLATE.defaultBlockState(), bars = Blocks.IRON_BARS.defaultBlockState(),
			brass = Blocks.GOLD_BLOCK.defaultBlockState();
		Direction side = arm.getClockWise();
		for (int out = from; out < PAD_OFF - PAD; out++) {
			for (int w = -2; w <= 2; w++) {
				BlockPos at = c.relative(arm, out).relative(side, w);
				set(space, at, Math.abs(w) == 2 ? copper : iron);
				if (Math.abs(w) < 2 || out > from) {
					set(space, at.above(), Math.abs(w) == 2 ? bars : Blocks.AIR.defaultBlockState());
				}
				for (int y = 2; y <= 3; y++) {
					if (Math.abs(w) < 2) {
						set(space, at.above(y), Blocks.AIR.defaultBlockState());
					}
				}
			}
		}
		BlockPos pad = c.relative(arm, PAD_OFF);
		for (int x = -PAD; x <= PAD; x++) {
			for (int z = -PAD; z <= PAD; z++) {
				int edge = Math.max(Math.abs(x), Math.abs(z));
				if (Math.abs(x) + Math.abs(z) > PAD * 2 - 1) {
					continue;
				}
				set(space, pad.offset(x, 0, z), edge == PAD ? copper : edge == 2 && (x == 0 || z == 0) ? brass : iron);
				set(space, pad.offset(x, -1, z), edge < PAD ? dark : green);
				BlockPos rail = pad.offset(x, 1, z);
				boolean way = new BlockPos(x, 0, z).relative(arm).distManhattan(BlockPos.ZERO) < Math.abs(x) + Math.abs(z);
				if (edge == PAD && !(way && Math.abs(side.getAxis() == Direction.Axis.X ? x : z) <= 1)) {
					set(space, rail, bars);
				}
			}
		}
		for (int[] at : LAMPS) {
			set(space, pad.offset(at[0], 0, at[1]), lamp(false));
		}
		// two lamp posts where the gangway meets it
		for (int w : new int[] {-2, 2}) {
			BlockPos post = c.relative(arm, PAD_OFF - PAD - 1).relative(side, w);
			set(space, post.above(), Blocks.LIGHTNING_ROD.waxed().unaffected().defaultBlockState());
			set(space, post.above(2), Blocks.LANTERN.defaultBlockState());
		}
	}

	/** Where counter {@code i} is from the middle: fuel at the south, parts at the south-east, goods at the south-west. */
	private static BlockPos counter(int i) {
		return i == 0 ? new BlockPos(0, 1, 6) : i == 1 ? new BlockPos(5, 1, 4) : new BlockPos(-5, 1, 4);
	}

	private static BlockState brassy(int x, int z) {
		return (x == 0 && z == 0 ? Blocks.GOLD_BLOCK.defaultBlockState() : Blocks.CUT_COPPER.waxed().unaffected().defaultBlockState());
	}

	private static void disc(ServerLevel space, BlockPos c, int r, BlockState state) {
		for (int x = -r; x <= r; x++) {
			for (int z = -r; z <= r; z++) {
				if (x * x + z * z <= r * r + 1) {
					set(space, c.offset(x, 0, z), state);
				}
			}
		}
	}

	private static void set(ServerLevel space, BlockPos pos, BlockState state) {
		space.setBlock(pos, state, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
	}

	// ---------------------------------------------------------------- the counters

	private static void trade(ServerPlayer player, int counter, BlockPos at) {
		List<MerchantOffer> list = new ArrayList<>();
		String title;
		switch (counter) {
			case 0 -> {
				title = "fuel";
				list.add(sells(2, new ItemStack(PodFuel.FUEL_CAN)));
				list.add(sells(3, new ItemStack(Items.BLAZE_POWDER, 4)));
				list.add(sells(3, new ItemStack(PodReturn.STAGE)));
				list.add(sells(1, new ItemStack(Items.COOKED_BEEF, 6)));
				list.add(sells(1, new ItemStack(Items.TORCH, 24)));
			}
			case 1 -> {
				title = "parts";
				list.add(sells(9, PodParts.itemOf(PodPart.PLATE, false)));
				list.add(sells(5, PodParts.itemOf(PodPart.PLATE, true)));
				list.add(sells(12, PodParts.itemOf(PodPart.TANK, false)));
				list.add(sells(10, PodParts.itemOf(PodPart.FIN, false)));
				list.add(sells(14, PodParts.itemOf(PodPart.BELL, false)));
				list.add(sells(PodPost.cost(PodModules.Kind.SEAT) + 2, new ItemStack(PodModules.item(PodModules.Kind.SEAT))));
				list.add(sells(PodPost.cost(PodModules.Kind.HOLD) + 2, new ItemStack(PodModules.item(PodModules.Kind.HOLD))));
				list.add(sells(PodPost.cost(PodModules.Kind.MINING_BEAM) + 4, new ItemStack(PodModules.item(PodModules.Kind.MINING_BEAM))));
				list.add(sells(PodPost.cost(PodModules.Kind.KI_CANNON) + 6, new ItemStack(PodModules.item(PodModules.Kind.KI_CANNON))));
				// (for a ship of blocks: Kingdoms')
				kingdoms(list, 48, "star_engine");
				kingdoms(list, 16, "wayfarer_plans");
				kingdoms(list, 10, "star_gun");
				kingdoms(list, 8, "escape_hatch");
			}
			default -> {
				title = "goods";
				list.add(buys(Items.RAW_IRON, 12, 1));
				list.add(buys(Items.RAW_COPPER, 16, 1));
				list.add(buys(Items.RAW_GOLD, 6, 1));
				list.add(buys(Items.LAPIS_LAZULI, 12, 1));
				list.add(buys(Items.REDSTONE, 16, 1));
				list.add(buys(Items.DIAMOND, 1, 4));
				list.add(buys(Items.AMETHYST_SHARD, 10, 1));
				list.add(sells(1, new ItemStack(Items.LEAD, 2)));
				list.add(sells(4, new ItemStack(Items.SPYGLASS)));
				list.add(sells(8, new ItemStack(Items.ENDER_PEARL, 2)));
			}
		}
		MerchantOffers offers = new MerchantOffers();
		offers.addAll(list);
		player.level().playSound(null, at, SoundEvents.UI_CARTOGRAPHY_TABLE_TAKE_RESULT, SoundSource.BLOCKS, 1.0F, 1.1F);
		new PodPost.Counter(offers, at).openTradingScreen(player, Component.translatable("screen.jaymospowers.space_stop." + title), 1);
	}

	private static void kingdoms(List<MerchantOffer> list, int emeralds, String item) {
		net.minecraft.core.registries.BuiltInRegistries.ITEM.getOptional(net.minecraft.resources.Identifier.fromNamespaceAndPath("jaymoskingdoms", item))
			.ifPresent(found -> list.add(sells(emeralds, new ItemStack(found))));
	}

	private static MerchantOffer sells(int emeralds, ItemStack gives) {
		return new MerchantOffer(new ItemCost(Items.EMERALD, emeralds), gives, STOCK, 0, 0.0F);
	}

	private static MerchantOffer buys(Item what, int count, int emeralds) {
		return new MerchantOffer(new ItemCost((ItemLike) what, count), new ItemStack(Items.EMERALD, emeralds), STOCK, 0, 0.0F);
	}
}

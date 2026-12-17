package com.jaymospowers.power.chrono.future;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.Loaded;
import com.jaymospowers.power.zfighter.TinkererKeepsakes;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.List;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.DyedItemColor;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CopperBulbBlock;
import net.minecraft.world.level.block.LightningRodBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The Mad Tinkerer's ruined workshop in the future (Andy, 2026-12-03: the quest's "ruined workshop of the future", one per
 * world, a fixed spot in the city; the look, his yes to Claude's pick: "a gutted shop on a street corner with a dead clock
 * face over the door ... rusted benches, the burnt shell of his clock-machine and a skeleton in his coat at the desk").
 * <p>
 * <b>Where.</b> One spot per world, {@link #NEAR_MIN}-{@link #NEAR_MAX} blocks from the arrival point, picked from the
 * world's seed ({@link #spot}). Like a holdout ({@link FutureHoldouts}), it is raised the first time a player comes
 * within {@link #BUILD_NEAR} and the ruins round it are done: the ground floor of the building nearest the spot. If no
 * building there will do, the next spot from the seed is tried ({@link #TRIES} in all). Holdouts keep clear of it
 * ({@link #KEEP_CLEAR}).
 * <p>
 * <b>What's in it.</b> A doorway knocked through to the street with a dead clock face over it (both hands stopped at
 * three), rusted copper benches, the burnt shell of his clock-machine (a broken wheel over a cold core), soot, cobwebs, and
 * his remains in the coat at the desk ({@link #REMAINS_TAG}). Searching them gives each player a keepsake of his
 * ({@link TinkererKeepsakes#find}), until they've shown one to him.
 */
public final class TinkererWorkshop {
	/** Where the workshop is: the spot tried ({@code tried}), and once raised its desk ({@code core}) and the way out. */
	public record Site(int tried, boolean raised, BlockPos core, int out) {
		public static final Codec<Site> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.INT.fieldOf("tried").forGetter(Site::tried),
			Codec.BOOL.fieldOf("raised").forGetter(Site::raised),
			BlockPos.CODEC.fieldOf("core").forGetter(Site::core),
			Codec.INT.fieldOf("out").forGetter(Site::out)).apply(i, Site::new));

		Direction outward() {
			return Direction.from2DDataValue(out);
		}
	}

	/** On the future's level: the workshop's site. */
	public static final AttachmentType<Site> SITE = AttachmentRegistry.create(JaymosPowers.id("tinkerer_future_workshop"),
		builder -> builder.persistent(Site.CODEC));
	/** His remains at the desk. */
	public static final String REMAINS_TAG = "jaymospowers_tinkerer_remains";
	/** The seat they're held in. */
	static final String SEAT_TAG = "jaymospowers_tinkerer_seat";

	/** How far from the arrival point the spot is (blocks), and how many spots are tried before giving up. */
	static final int NEAR_MIN = 300, NEAR_MAX = 600, TRIES = 16;
	/** The spot keeps this far in from the city's edge (blocks). */
	static final int EDGE = 64;
	/** It's raised once a player is this near its spot (blocks). */
	static final double BUILD_NEAR = 96.0;
	/** No holdout is raised with its spot this near the workshop (blocks). */
	public static final double KEEP_CLEAR = 64.0;
	/** The door is looked for this far out from the desk (blocks); the room is this far round it. */
	static final int DOOR_SEARCH = 12, ROOM = 5;
	/** Remains are looked for this far round the desk, and put back if gone, while a player is this near. */
	static final double REMAINS_NEAR = 24.0;
	/** His coat: the lab coat's stained white. */
	static final int COAT = 0xD8D2C0;

	private TinkererWorkshop() {
	}

	static void init() {
		// searching his remains: a keepsake, once a player has none and hasn't shown him one yet
		UseEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
			if (!entity.entityTags().contains(REMAINS_TAG)) {
				return InteractionResult.PASS;
			}
			if (player instanceof ServerPlayer sp && level instanceof ServerLevel sl && hand == net.minecraft.world.InteractionHand.MAIN_HAND) {
				search(sl, sp, entity.position());
			}
			return InteractionResult.SUCCESS;
		});
	}

	// ---------------------------------------------------------------- where

	/** The {@code tried}-th spot for the workshop (y 0), inside the city. */
	static BlockPos spot(ServerLevel level, int tried) {
		RandomSource random = RandomSource.create(level.getSeed() ^ 0x54494E4B4552L ^ tried * 0x9E3779B97F4A7C15L);
		LosPerrito.CityMap map = LosPerrito.map();
		double angle = random.nextDouble() * Math.PI * 2.0;
		int dist = NEAR_MIN + random.nextInt(NEAR_MAX - NEAR_MIN + 1);
		int x = Mth.clamp((int)Math.round(map.spawnX() + Math.cos(angle) * dist), map.minX() + EDGE, map.maxX() - EDGE);
		int z = Mth.clamp((int)Math.round(map.spawnZ() + Math.sin(angle) * dist), map.minZ() + EDGE, map.maxZ() - EDGE);
		return new BlockPos(x, 0, z);
	}

	static Site site(ServerLevel level) {
		Site site = level.getAttached(SITE);
		return site != null ? site : new Site(0, false, BlockPos.ZERO, Direction.NORTH.get2DDataValue());
	}

	/** Where it is (its desk once raised, else the spot being tried), or null if every spot failed. */
	public static @Nullable BlockPos where(ServerLevel level) {
		Site site = site(level);
		return site.raised() ? site.core() : site.tried() < TRIES ? spot(level, site.tried()) : null;
	}

	/** Whether {@code pos} lies within {@code range} (flat) of the workshop. */
	static boolean near(ServerLevel level, BlockPos pos, double range) {
		BlockPos at = where(level);
		return at != null && Mth.square(at.getX() - pos.getX()) + Mth.square(at.getZ() - pos.getZ()) < range * range;
	}

	/** With the future's checks (every 2 s for each player there): raises it when someone comes near, and keeps his remains. */
	static void check(ServerLevel level, ServerPlayer player) {
		Site site = site(level);
		if (site.raised()) {
			if (player.distanceToSqr(Vec3.atBottomCenterOf(site.core())) < REMAINS_NEAR * REMAINS_NEAR) {
				keepRemains(level, site);
			}
			return;
		}
		if (site.tried() >= TRIES) {
			return;
		}
		BlockPos spot = spot(level, site.tried());
		if (Mth.square(spot.getX() + 0.5 - player.getX()) + Mth.square(spot.getZ() + 0.5 - player.getZ()) > BUILD_NEAR * BUILD_NEAR) {
			return;
		}
		ChunkPos pos = ChunkPos.containing(spot);
		if (level.getChunkSource().getChunkNow(pos.x(), pos.z()) == null || !LosPerrito.covers(pos) || !FutureHoldouts.ready(level, pos)) {
			return;
		}
		raise(level, site, spot);
	}

	/** Raises it at the building nearest {@code spot}, or moves on to the next spot if none will do. */
	private static void raise(ServerLevel level, Site site, BlockPos spot) {
		int street = FutureHoldouts.street(level, spot);
		BlockPos core = FutureHoldouts.core(level, spot, street);
		Direction out = core == null || holdoutNear(level, core) ? null : door(level, core, street);
		if (core == null || out == null) {
			level.setAttached(SITE, new Site(site.tried() + 1, false, BlockPos.ZERO, Direction.NORTH.get2DDataValue()));
			return;
		}
		Site raised = new Site(site.tried(), true, core, out.get2DDataValue());
		level.setAttached(SITE, raised);
		build(level, core, out, street, RandomSource.create(core.asLong() ^ level.getSeed()));
		keepRemains(level, raised);
	}

	/** A holdout or hive already raised near {@code core} (a player may have been there before this spot was tried). */
	private static boolean holdoutNear(ServerLevel level, BlockPos core) {
		ChunkPos c = ChunkPos.containing(core);
		int r = Mth.ceil(KEEP_CLEAR / 16.0);
		for (int dx = -r; dx <= r; dx++) {
			for (int dz = -r; dz <= r; dz++) {
				if (level.getChunkSource().getChunkNow(c.x() + dx, c.z() + dz) instanceof net.minecraft.world.level.chunk.LevelChunk chunk) {
					FutureHoldouts.Holdout h = chunk.getAttached(FutureHoldouts.HOLDOUT);
					if (h != null && h.core().distSqr(core) < KEEP_CLEAR * KEEP_CLEAR) {
						return true;
					}
					FutureHives.Hive hive = chunk.getAttached(FutureHives.HIVE);
					if (hive != null && hive.heart().distSqr(core) < KEEP_CLEAR * KEEP_CLEAR) {
						return true;
					}
				}
			}
		}
		return false;
	}

	/** The way out to the street from {@code core}: the side whose wall is nearest open street. */
	static @Nullable Direction door(ServerLevel level, BlockPos core, int street) {
		Direction best = null;
		int bestD = Integer.MAX_VALUE;
		for (Direction d : Direction.Plane.HORIZONTAL) {
			for (int i = 2; i <= DOOR_SEARCH && i < bestD; i++) {
				BlockPos at = core.relative(d, i);
				if (FutureHoldouts.open(level, at.getX(), at.getZ(), street)) {
					bestD = i;
					best = d;
					break;
				}
			}
		}
		return best;
	}

	// ---------------------------------------------------------------- building it

	private static void build(ServerLevel level, BlockPos core, Direction out, int street, RandomSource random) {
		Direction back = out.getOpposite(), side = out.getClockWise();
		// the doorway: from the desk out, through whatever wall is between, two wide and two high, and the clock over it
		BlockPos wall = null;
		for (int i = 1; i <= DOOR_SEARCH; i++) {
			BlockPos at = core.relative(out, i);
			if (FutureHoldouts.open(level, at.getX(), at.getZ(), street)) {
				clock(level, at, out, street);
				break;
			}
			if (!FutureHoldouts.inside(level, at.getX(), at.getZ(), street)) {
				wall = at;
				for (int w = 0; w <= 1; w++) {
					for (int h = 0; h <= 1; h++) {
						set(level, at.relative(side, w).above(h), Blocks.AIR.defaultBlockState());
					}
				}
				// (the door's long gone; a web in the top corner)
				set(level, at.relative(side, 1).above(1), Blocks.COBWEB.defaultBlockState());
			}
		}
		// the desk: two slabs, his chair before it (its back to the door), an old candle
		BlockState desk = Blocks.POLISHED_DEEPSLATE_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.TOP);
		set(level, core, desk);
		set(level, core.relative(side), desk);
		set(level, core.above(), Blocks.CANDLE.defaultBlockState());
		set(level, core.relative(out), Blocks.DARK_OAK_STAIRS.defaultBlockState().setValue(StairBlock.FACING, out));
		// the benches: rusted copper along the room's sides, a cracked anvil on one, a grindstone by the other
		BlockState bench = Blocks.CUT_COPPER_SLAB.waxed().oxidized().defaultBlockState().setValue(SlabBlock.TYPE, SlabType.TOP);
		for (int s = -1; s <= 1; s += 2) {
			for (int i = -1; i <= 1; i++) {
				BlockPos at = core.relative(side, s * 3).relative(back, i);
				if (room(level, at, street)) {
					set(level, at, bench);
				}
			}
		}
		BlockPos anvil = core.relative(side, 3).above();
		if (level.getBlockState(anvil).isAir() && level.getBlockState(anvil.below()).is(Blocks.CUT_COPPER_SLAB.waxed().oxidized())) {
			set(level, anvil, Blocks.DAMAGED_ANVIL.defaultBlockState());
		}
		BlockPos grind = core.relative(side, -3).relative(out);
		if (room(level, grind, street)) {
			set(level, grind, Blocks.GRINDSTONE.defaultBlockState());
		}
		// the clock-machine: behind the desk, or the nearest free 3x3 in the room
		BlockPos machine = machineSpot(level, core, back, street);
		if (machine != null) {
			machine(level, machine, random);
		}
		// soot and cobwebs
		for (int i = 0; i < 10; i++) {
			BlockPos at = core.offset(random.nextInt(ROOM * 2 + 1) - ROOM, 0, random.nextInt(ROOM * 2 + 1) - ROOM);
			if (at.equals(core) || at.equals(core.relative(out)) || !room(level, at, street)) {
				continue;
			}
			if (i < 6) {
				set(level, at, Blocks.CARPET.pick(net.minecraft.world.item.DyeColor.BLACK).defaultBlockState());
			} else {
				for (int h = 4; h >= 2; h--) {
					if (FutureHoldouts.clear(level, at.above(h)) && !FutureHoldouts.clear(level, at.above(h + 1))) {
						set(level, at.above(h), Blocks.COBWEB.defaultBlockState());
						break;
					}
				}
			}
		}
	}

	/** A free floor column of the room at street level, nothing standing in it. */
	private static boolean room(ServerLevel level, BlockPos at, int street) {
		return FutureHoldouts.inside(level, at.getX(), at.getZ(), street) && FutureHoldouts.clear(level, at) && FutureHoldouts.clear(level, at.above());
	}

	/**
	 * The dead clock over the door, hung on the front, a block out, where the air is free: a copper rim gone green, a pale
	 * face, and both hands stopped at three. Five across where the front is tall enough, else three (rim and hands only).
	 */
	private static void clock(ServerLevel level, BlockPos street, Direction out, int y) {
		Direction side = out.getClockWise();
		// (the door is two wide: the clock's middle sits over its first column)
		BlockPos centre = street;
		int front = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, street.relative(out.getOpposite()).getX(), street.relative(out.getOpposite()).getZ());
		boolean big = front >= y + 8;
		String[] rows = big
			? new String[] {" CCC ", "CWHWC", "CWHHC", "CWWWC", " CCC "}
			: new String[] {"CHC", "CHH", "CCC"};
		int half = rows.length / 2;
		int top = y + (big ? 7 : 4);
		for (int r = 0; r < rows.length; r++) {
			for (int c = 0; c < rows[r].length(); c++) {
				BlockState state = switch (rows[r].charAt(c)) {
					case 'C' -> Blocks.CUT_COPPER.waxed().oxidized().defaultBlockState();
					case 'W' -> Blocks.SMOOTH_QUARTZ.defaultBlockState();
					case 'H' -> Blocks.POLISHED_BLACKSTONE.defaultBlockState();
					default -> null;
				};
				BlockPos at = centre.relative(side, c - half).atY(top - r);
				if (state != null && level.getBlockState(at).isAir()) {
					set(level, at, state);
				}
			}
		}
	}

	/** A 3x3 of free room for the machine: straight behind the desk first, then anywhere nearest it. */
	private static @Nullable BlockPos machineSpot(ServerLevel level, BlockPos core, Direction back, int street) {
		BlockPos first = core.relative(back, 3);
		if (free3(level, first, street)) {
			return first;
		}
		BlockPos best = null;
		double bestD = Double.MAX_VALUE;
		for (int x = -ROOM; x <= ROOM; x++) {
			for (int z = -ROOM; z <= ROOM; z++) {
				BlockPos at = core.offset(x, 0, z);
				double d = x * x + z * z;
				if (d >= 9 && d < bestD && free3(level, at, street)) {
					bestD = d;
					best = at;
				}
			}
		}
		return best;
	}

	private static boolean free3(ServerLevel level, BlockPos centre, int street) {
		for (int x = -1; x <= 1; x++) {
			for (int z = -1; z <= 1; z++) {
				BlockPos at = centre.offset(x, 0, z);
				if (!room(level, at, street) || !FutureHoldouts.clear(level, at.above(2))) {
					return false;
				}
			}
		}
		return true;
	}

	/**
	 * The burnt shell of the clock-machine: a cold copper core on a spindle, blackened posts at the corners, and over them
	 * the great wheel, broken (two of its eight pieces gone).
	 */
	private static void machine(ServerLevel level, BlockPos centre, RandomSource random) {
		set(level, centre, Blocks.COPPER_BULB.waxed().oxidized().defaultBlockState().setValue(CopperBulbBlock.LIT, false));
		set(level, centre.above(), Blocks.LIGHTNING_ROD.waxed().oxidized().defaultBlockState().setValue(LightningRodBlock.FACING, Direction.UP));
		int gone1 = random.nextInt(8), gone2 = (gone1 + 2 + random.nextInt(5)) % 8;
		int n = 0;
		for (int x = -1; x <= 1; x++) {
			for (int z = -1; z <= 1; z++) {
				if (x == 0 && z == 0) {
					continue;
				}
				BlockPos at = centre.offset(x, 0, z);
				boolean corner = x != 0 && z != 0;
				set(level, at, corner ? Blocks.POLISHED_BLACKSTONE_WALL.defaultBlockState() : Blocks.CARPET.pick(net.minecraft.world.item.DyeColor.BLACK).defaultBlockState());
				if (corner) {
					set(level, at.above(), Blocks.POLISHED_BLACKSTONE_WALL.defaultBlockState());
				}
				if (n != gone1 && n != gone2) {
					set(level, at.above(2), Blocks.POLISHED_BLACKSTONE_SLAB.defaultBlockState());
				}
				n++;
			}
		}
		set(level, centre.above(2), Blocks.IRON_CHAIN.defaultBlockState());
	}

	private static void set(ServerLevel level, BlockPos pos, BlockState state) {
		level.setBlock(pos, state, Block.UPDATE_ALL);
	}

	// ---------------------------------------------------------------- his remains

	/** His remains are at the desk, seated (put back if anything took them away). */
	private static void keepRemains(ServerLevel level, Site site) {
		BlockPos core = site.core();
		Direction out = site.outward();
		BlockPos chair = core.relative(out);
		List<Mob> there = level.getEntitiesOfClass(Mob.class, new AABB(core).inflate(REMAINS_NEAR), m -> m.entityTags().contains(REMAINS_TAG));
		if (!there.isEmpty() || !Loaded.made(level, chair)) {
			return;
		}
		level.getEntitiesOfClass(Display.BlockDisplay.class, new AABB(chair).inflate(2.0), d -> d.entityTags().contains(SEAT_TAG)).forEach(d -> d.discard());
		Mob bones = EntityTypes.SKELETON.create(level, EntitySpawnReason.EVENT);
		if (bones == null) {
			return;
		}
		// facing the desk, head bowed over it
		float yaw = out.getOpposite().toYRot();
		bones.snapTo(chair.getX() + 0.5, chair.getY() + 0.5, chair.getZ() + 0.5, yaw, 50.0F);
		bones.setYHeadRot(yaw);
		bones.setYBodyRot(yaw);
		bones.addTag(REMAINS_TAG);
		bones.setNoAi(true);
		bones.setSilent(true);
		bones.setPermanentlyInvulnerable(true);
		bones.setPersistenceRequired();
		bones.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
		for (EquipmentSlot slot : EquipmentSlot.values()) {
			bones.setDropChance(slot, 0.0F);
		}
		ItemStack coat = new ItemStack(Items.LEATHER_CHESTPLATE);
		coat.set(DataComponents.DYED_COLOR, new DyedItemColor(COAT));
		bones.setItemSlot(EquipmentSlot.CHEST, coat);
		ItemStack legs = new ItemStack(Items.LEATHER_LEGGINGS);
		legs.set(DataComponents.DYED_COLOR, new DyedItemColor(COAT));
		bones.setItemSlot(EquipmentSlot.LEGS, legs);
		level.addFreshEntity(bones);
		// seated: on an empty block display at the chair (the seat's top), so he's drawn sitting
		Display.BlockDisplay seat = new Display.BlockDisplay(EntityTypes.BLOCK_DISPLAY, level);
		seat.snapTo(chair.getX() + 0.5, chair.getY() + 0.5, chair.getZ() + 0.5, yaw, 0.0F);
		seat.addTag(SEAT_TAG);
		if (level.addFreshEntity(seat)) {
			bones.startRiding(seat, true, false);
		}
	}

	/** {@code player} searches his remains: a keepsake if they may have one, else nothing more on him. */
	private static void search(ServerLevel level, ServerPlayer player, Vec3 at) {
		if (TinkererKeepsakes.find(player)) {
			level.playSound(null, at.x, at.y, at.z, SoundEvents.ARMOR_EQUIP_LEATHER.value(), SoundSource.PLAYERS, 0.8F, 0.8F);
		} else {
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.tinkerer_workshop.nothing").withStyle(ChatFormatting.GRAY));
		}
	}
}

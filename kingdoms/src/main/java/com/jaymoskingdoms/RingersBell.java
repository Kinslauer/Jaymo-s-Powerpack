package com.jaymoskingdoms;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BellBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityTypes;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BellAttachType;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.BlockHitResult;
import com.mojang.serialization.Codec;
import org.jspecify.annotations.Nullable;

/**
 * The ringer's bell (Andy's pick for the Hind's Men film): a bell a good deal bigger than a town's own, hung in a roofed
 * frame of timber ({@link #draw}) and rung by pulling its rope. It swings slow and heavy when it's rung, and is heard
 * {@link #CARRY} blocks off. Everything that listens for a bell hears it: the Hind's men from as far as it carries
 * ({@link HindsMen#rung}), and a Darktide dome it stands in (Powers).
 *
 * <p>A town that buries its dead, or keeps a temple or a chapel, has one put up beside the place, out of everybody's sight
 * ({@link #look}); and its builders put one up for a player who pays for it ({@link HouseOrders}).
 */
public final class RingersBell extends BellBlock {
	public static final String ID = "ringers_bell";
	/** How far off it's heard (blocks; the small bell's is 32), and how low it is beside the small one. */
	static final double CARRY = 160.0;
	private static final float DEEP = 0.55F;
	/** How many lengths of rope under it still ring it. */
	static final int ROPE_MOST = 12;
	/** How near a grave or a temple's walls it stands (blocks), and out of whose sight. */
	static final int NEAREST = 5, FARTHEST = 16;
	static final double UNSEEN = 40.0;
	static final int LOOK_TICKS = 200, ASK_AGAIN = 20 * 60 * 10;
	/** Its frame's size: {@link #W} square, and how high the bell hangs over the floor. */
	static final int W = 5, HANGS = 4;
	/** The town's buildings one stands beside. */
	private static final Set<String> TEMPLES = Set.of("great_temple", "chapel", "graveyard");

	public static Block BELL;
	public static Item ITEM;

	/** Saved: the places that have theirs: {@code town id|grave} or {@code town id|temple}, and where it hangs. */
	static final AttachmentType<Map<String, BlockPos>> STANDING = AttachmentRegistry.create(JaymosKingdoms.id("ringers_bells"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, BlockPos.CODEC)));
	private static final Map<String, Long> ASKED = new HashMap<>();

	private RingersBell(BlockBehaviour.Properties properties) {
		super(properties);
	}

	static void register() {
		ResourceKey<Block> key = ResourceKey.create(Registries.BLOCK, JaymosKingdoms.id(ID));
		BELL = Registry.register(BuiltInRegistries.BLOCK, key, new RingersBell(BlockBehaviour.Properties.of().setId(key).mapColor(MapColor.GOLD).forceSolidOn()
			.strength(5.0F).sound(SoundType.ANVIL).noOcclusion().pushReaction(PushReaction.POPPED)));
		BlockEntityTypes.BELL.addValidBlock(BELL);
		ResourceKey<Item> itemKey = ResourceKey.create(Registries.ITEM, JaymosKingdoms.id(ID));
		ITEM = Registry.register(BuiltInRegistries.ITEM, itemKey, new BlockItem(BELL, new Item.Properties().setId(itemKey).useBlockDescriptionPrefix()));
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.FUNCTIONAL_BLOCKS).register(output -> output.insertAfter(Items.BELL, ITEM));
		UseBlockCallback.EVENT.register(RingersBell::pull);
		ServerTickEvents.END_SERVER_TICK.register(RingersBell::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> ASKED.clear());
	}

	/** In every settlement's catalogue for its builders to draw, but never one they'd put up in the middle of town of themselves. */
	static void registerCatalogue() {
		for (FactionType type : new FactionType[] {FactionType.KINGDOM, FactionType.FIEFDOM, FactionType.VILLAGE}) {
			Blueprint.register(type, new Blueprint.Entry(ID, (level, faction, variant) -> draw(Buildings.Kit.of(level, faction, variant, variant)), 1,
				Integer.MAX_VALUE));
		}
	}

	// ---- ringing it --------------------------------------------------------------------------------------------------------

	@Override
	public boolean attemptToRing(@Nullable Entity by, Level level, BlockPos pos, @Nullable Direction from) {
		if (!super.attemptToRing(by, level, pos, from)) {
			return false;
		}
		// (under the small bell's voice, its own, low and a long way off)
		level.playSound(null, pos, SoundEvents.BELL_BLOCK, SoundSource.BLOCKS, (float)(CARRY / 16.0), DEEP);
		level.playSound(null, pos, SoundEvents.BELL_RESONATE, SoundSource.BLOCKS, 2.0F, DEEP);
		return true;
	}

	/** The ringer's bell the rope at {@code at} hangs from; null if it hangs from anything else. */
	static @Nullable BlockPos over(Level level, BlockPos at) {
		BlockPos.MutableBlockPos up = at.mutable();
		for (int i = 0; i <= ROPE_MOST; i++) {
			BlockState state = level.getBlockState(up);
			if (state.is(BELL)) {
				return up.immutable();
			}
			if (!state.is(RopeLift.ROPE)) {
				return null;
			}
			up.move(Direction.UP);
		}
		return null;
	}

	/** A hand on its rope: one stroke. */
	private static InteractionResult pull(Player player, Level level, InteractionHand hand, BlockHitResult hit) {
		BlockPos at = hit.getBlockPos();
		if (hand != InteractionHand.MAIN_HAND || player.isSpectator() || player.isShiftKeyDown() || !level.getBlockState(at).is(RopeLift.ROPE)
			|| player.getMainHandItem().is(RopeLift.ROPE_ITEM)) {
			return InteractionResult.PASS;
		}
		BlockPos bell = over(level, at);
		if (bell == null) {
			return InteractionResult.PASS;
		}
		if (!level.isClientSide()) {
			((BellBlock)BELL).attemptToRing(player, level, bell, player.getDirection());
			level.playSound(null, at, SoundEvents.WOOL_HIT, SoundSource.BLOCKS, 0.7F, 0.8F);
		}
		return InteractionResult.SUCCESS;
	}

	// ---- its frame ---------------------------------------------------------------------------------------------------------

	/** The frame: a stone floor, four posts and a beam between them, a pitched roof, a rail on three sides, the bell and its rope. */
	static Blueprint draw(Buildings.Kit k) {
		Buildings.Sketch s = new Buildings.Sketch(ID, W, W, 10);
		int last = W - 1, mid = W / 2;
		BlockState log = k.p.log(), fence = k.p.fence();
		for (int x = 0; x < W; x++) {
			for (int z = 0; z < W; z++) {
				boolean corner = (x == 0 || x == last) && (z == 0 || z == last);
				boolean rail = !corner && (x == 0 || x == last || z == last);
				s.set(x, 0, z, corner ? k.p.trim() : (x + z) % 3 == 0 ? k.p.cracked() : k.p.floor());
				for (int y = 1; y <= HANGS; y++) {
					s.set(x, y, z, corner ? log : rail && y == 1 ? fence : Blocks.AIR.defaultBlockState());
				}
			}
		}
		// the plates on the posts, and the beam it hangs from
		for (int i = 0; i < W; i++) {
			s.set(i, HANGS + 1, 0, Buildings.Sketch.lying(log, Direction.Axis.X));
			s.set(i, HANGS + 1, last, Buildings.Sketch.lying(log, Direction.Axis.X));
		}
		for (int z = 1; z < last; z++) {
			s.set(0, HANGS + 1, z, Buildings.Sketch.lying(log, Direction.Axis.Z));
			s.set(last, HANGS + 1, z, Buildings.Sketch.lying(log, Direction.Axis.Z));
			for (int x = 1; x < last; x++) {
				s.set(x, HANGS + 1, z, z == mid ? Buildings.Sketch.lying(log, Direction.Axis.X) : Blocks.AIR.defaultBlockState());
			}
		}
		s.gable(0, last, 0, last, HANGS + 2, k.roofStairs, k.p.woodSlab(), k.p.planks());
		s.set(mid, HANGS, mid, BELL.defaultBlockState().setValue(ATTACHMENT, BellAttachType.CEILING));
		for (int y = HANGS - 1; y >= 2; y--) {
			s.set(mid, y, mid, RopeLift.ROPE.defaultBlockState());
		}
		s.set(0, 2, mid, Blocks.LANTERN.defaultBlockState());
		return s.done();
	}

	// ---- where a town has one ----------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		ServerLevel level = Factions.level(server);
		if (level.getGameTime() % LOOK_TICKS == 131) {
			look(level);
		}
	}

	/** One town's graveyard or temple without a bell gets it, where nobody sees it go up. */
	static void look(ServerLevel level) {
		long now = level.getGameTime();
		Map<String, BlockPos> standing = level.getAttachedOrElse(STANDING, Map.of());
		for (Faction f : Factions.all(level.getServer())) {
			if (f.fallen() || f.is(FactionType.BARBARIAN) || f.seat() == null || !level.isPositionEntityTicking(f.seat())) {
				continue;
			}
			for (boolean temple : new boolean[] {false, true}) {
				String key = f.id() + (temple ? "|temple" : "|grave");
				if (standing.containsKey(key) || now < ASKED.getOrDefault(key, 0L)) {
					continue;
				}
				ASKED.put(key, now + ASK_AGAIN);
				int[] by = temple ? temple(level, f) : grave(level, f);
				BlockPos at = by == null ? null : site(level, f, by);
				if (at != null) {
					raise(level, f, key, at, by);
					return;
				}
			}
		}
	}

	/** The ground a town's first grave takes up ({@code x0, z0, x1, z1}); null with none near. */
	private static int @Nullable [] grave(ServerLevel level, Faction f) {
		BlockPos g = Bearers.firstGrave(level, f.id());
		return g == null || !Loaded.made(level, g) ? null : new int[] {g.getX(), g.getZ(), g.getX(), g.getZ()};
	}

	/** The ground its temple, chapel or raised graveyard takes up; null with none standing. */
	private static int @Nullable [] temple(ServerLevel level, Faction f) {
		for (Works.Built b : Works.of(level.getServer(), f.id()).built()) {
			if (b.ruined() == 0L && TEMPLES.contains(b.entry())) {
				return new int[] {b.min().getX(), b.min().getZ(), b.max().getX(), b.max().getZ()};
			}
		}
		return null;
	}

	/** The middle of the nearest open, level ground to {@code by} its frame fits on, at the height of the grass; null for none. */
	static @Nullable BlockPos site(ServerLevel level, Faction f, int[] by) {
		List<Works.Built> built = Works.of(level.getServer(), f.id()).built();
		Set<Long> tried = new HashSet<>();
		for (int r = NEAREST; r <= FARTHEST; r += 2) {
			List<BlockPos> ring = new ArrayList<>();
			for (int x = by[0] - r; x <= by[2] + r; x += 3) {
				ring.add(new BlockPos(x, 0, by[1] - r));
				ring.add(new BlockPos(x, 0, by[3] + r));
			}
			for (int z = by[1] - r; z <= by[3] + r; z += 3) {
				ring.add(new BlockPos(by[0] - r, 0, z));
				ring.add(new BlockPos(by[2] + r, 0, z));
			}
			for (BlockPos at : ring) {
				if (tried.add(at.asLong()) && built.stream().noneMatch(b -> at.getX() >= b.min().getX() - 4 && at.getX() <= b.max().getX() + 4
					&& at.getZ() >= b.min().getZ() - 4 && at.getZ() <= b.max().getZ() + 4)) {
					BlockPos ground = open(level, at);
					if (ground != null) {
						return ground;
					}
				}
			}
		}
		return null;
	}

	/** {@code at}'s own ground if it and all about it is level, natural and open to the sky; else null. */
	private static @Nullable BlockPos open(ServerLevel level, BlockPos at) {
		if (!Loaded.made(level, at.getX() - 3, at.getZ() - 3, at.getX() + 3, at.getZ() + 3)) {
			return null;
		}
		int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING, at.getX(), at.getZ()) - 1;
		for (int x = -3; x <= 3; x++) {
			for (int z = -3; z <= 3; z++) {
				BlockPos p = new BlockPos(at.getX() + x, level.getHeight(Heightmap.Types.MOTION_BLOCKING, at.getX() + x, at.getZ() + z) - 1, at.getZ() + z);
				BlockState top = level.getBlockState(p);
				if (Math.abs(p.getY() - y) > 1 || !(top.is(BlockTags.DIRT) || top.is(BlockTags.SAND) || top.is(Blocks.GRASS_BLOCK) || top.is(Blocks.SNOW_BLOCK))) {
					return null;
				}
			}
		}
		BlockPos ground = at.atY(y);
		return level.getNearestPlayer(at.getX(), y, at.getZ(), UNSEEN, false) == null ? ground : null;
	}

	private static void raise(ServerLevel level, Faction f, String key, BlockPos ground, int[] by) {
		// (its open side to the graves, or the temple)
		int dx = Math.clamp(ground.getX(), by[0], by[2]) - ground.getX(), dz = Math.clamp(ground.getZ(), by[1], by[3]) - ground.getZ();
		Direction front = Direction.getApproximateNearest(dx, 0, dz);
		stand(level, f, ground, front.getAxis().isVertical() ? Direction.SOUTH : front);
		Map<String, BlockPos> all = new HashMap<>(level.getAttachedOrElse(STANDING, Map.of()));
		all.put(key, ground.above(HANGS));
		level.setAttached(STANDING, Map.copyOf(all));
		JaymosKingdoms.LOGGER.debug("A ringer's bell for {} at {}", key, ground.toShortString());
	}

	/** Puts one up at once, its middle on {@code ground}, its open side to {@code front}. */
	static void stand(ServerLevel level, Faction f, BlockPos ground, Direction front) {
		Blueprint frame = draw(Buildings.Kit.of(level, f, 0L, 0L));
		// (a slope of a block is filled under its floor)
		for (BlockPos p : BlockPos.betweenClosed(ground.offset(-2, -1, -2), ground.offset(2, -1, 2))) {
			if (!level.getBlockState(p).isCollisionShapeFullBlock(level, p)) {
				level.setBlock(p, Blocks.DIRT.defaultBlockState(), Block.UPDATE_CLIENTS);
			}
		}
		CampBuildings.place(level, frame, new CampBuildings.Placer(ground.relative(front, W / 2), front, W));
	}
}

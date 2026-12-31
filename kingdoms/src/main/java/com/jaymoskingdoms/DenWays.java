package com.jaymoskingdoms;

import com.jaymoskingdoms.fight.blasts.Collapse;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.behavior.BehaviorUtils;
import net.minecraft.world.entity.ai.village.poi.PoiManager;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.ShelfBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.WallTorchBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Hidden ways into a speakeasy (Andy's picks, 2026-12-17, after a clip of Dracrest's frightened townsfolk packed onto
 * its den's hatch in an alley: "can we make different speakeasy entrances or something to prevent the crowding like
 * this?"). A den was a spruce hatch in the grass anywhere in town, streets and alleys too; now its way in is hidden:
 * <ul>
 * <li><b>Where.</b> Inside a building the town already has (a back room, an empty shop, a run-down house), against a
 * wall, clear of its doors, beds and work places; or under a woodshed the town's builders put up for it ({@link #SHED},
 * staked as its own project as the storm cellars are); or out in the open, but well off every street, path and door.
 * Which of the three is picked per den.</li>
 * <li><b>How it's hidden.</b> A mix, per den: a cellar trapdoor under a rug, a false wall of barrels, a wine rack, or a
 * wardrobe with shelves beside it. Opened ({@link #use}: right-click any part of it), its shut look parts like a curtain
 * (the secret hatches' look, drawn by Jaymo's Powers) and it stays open while anyone's near, then falls shut.</li>
 * <li><b>Stairs, or a ladder.</b> A stair runs down under it to a doorway in the den's wall wherever there's room
 * ({@link #STEPS} steps, lit by two torches); where there isn't, a ladder drops straight down as before.</li>
 * <li><b>Dens already dug</b> are moved once when they're next looked at with nobody near: the old one is filled in and
 * grassed over, the new one dug with the same hands, the fence's stock and its heat ({@link Underworld#move}).</li>
 * <li><b>Keeping the crowd off.</b> Nobody picks a spot within {@link #KEEP_OFF} of a way in (running from danger,
 * taking cover), and anyone who stops there a few seconds is moved on ({@link #keepOff}).</li>
 * <li><b>Found out.</b> A townsman or guard who sees into an open way in tells the watch: the den's heat goes up
 * ({@link #SEEN_HEAT}), and hot enough the watch comes for it ({@link #seen}).</li>
 * </ul>
 */
public final class DenWays {
	/** The builders' woodshed over a den's way in (a Works entry, staked only for a den). */
	static final String SHED = "den_shed";
	/** The stair's steps, from the floor's level down to the den's floor (the den's {@link Speakeasy#DEPTH}). */
	static final int STEPS = Speakeasy.DEPTH;
	/** How many of its steps open up through the floor (the hidden part: three blocks of head room over each step). */
	static final int MOUTH = 3;
	/** Nobody stops within this of a way in (blocks across); one stood there this many den checks running is moved on, this far. */
	static final double KEEP_OFF = 3.0;
	static final int MOVE_ON_CHECKS = 2;
	static final int MOVE_ON = 7;
	/** A townsman sees into an open way in from this near (blocks); the heat it costs; how often it can (ticks, a den). */
	static final double SEE_RANGE = 10.0;
	static final int SEEN_HEAT = 20;
	static final long SEEN_GAP = 2400L;
	static final int SEEN_LINES = 4;
	/** Sites are looked for in rings this far from the seat, this far apart. */
	static final int RING_MIN = 8, RING_MAX = 50, RING_STEP = 2;
	/** A den is moved only with no player this near either end (blocks). */
	static final double MOVE_HIDE = 48.0;
	/** Removing a way's shut look: no drops, no neighbours' shapes upset (a wardrobe's other half), nothing spilled. */
	private static final int LIFT = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SKIP_BLOCK_ENTITY_SIDEEFFECTS;
	private static final int PUT = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;

	/** Powers' wardrobe (a two-high block), and Kitchen's wines for the rack (bottled honey without them). */
	static final Identifier WARDROBE_ID = Identifier.fromNamespaceAndPath("jaymospowers", "wardrobe");
	static final Identifier[] WINES = {Identifier.fromNamespaceAndPath(KitchenCompat.MOD, "grape_wine"),
		Identifier.fromNamespaceAndPath(KitchenCompat.MOD, "berry_wine"), Identifier.fromNamespaceAndPath(KitchenCompat.MOD, "black_wine")};

	/** What a way in looks like shut. {@link #HATCH} is the plain hatch in the grass, a ladder under it. */
	enum Kind {
		HATCH, RUG, BARRELS, RACK, WARDROBE;

		static final Codec<Kind> CODEC = Codec.STRING.xmap(s -> Kind.valueOf(s.toUpperCase(Locale.ROOT)), k -> k.name().toLowerCase(Locale.ROOT));
	}

	/**
	 * A den's way in: how it looks, where its top is ({@code top}: for a ladder, its hatch; for a stair, the first step's
	 * block in the floor), which way the stair runs down ({@code run}), which way its shut look faces (out into the room,
	 * away from the wall it stands against), whether it's a stair, and whether it stands open.
	 */
	record Way(Kind kind, BlockPos top, Direction run, Direction face, boolean stairs, boolean open) {
		static final Codec<Way> CODEC = RecordCodecBuilder.create(i -> i.group(
			Kind.CODEC.fieldOf("kind").forGetter(Way::kind),
			BlockPos.CODEC.fieldOf("top").forGetter(Way::top),
			Direction.CODEC.fieldOf("run").forGetter(Way::run),
			Direction.CODEC.fieldOf("face").forGetter(Way::face),
			Codec.BOOL.fieldOf("stairs").forGetter(Way::stairs),
			Codec.BOOL.optionalFieldOf("open", false).forGetter(Way::open)).apply(i, Way::new));

		Way opened(boolean open) {
			return new Way(this.kind, this.top, this.run, this.face, this.stairs, open);
		}

		/** The stair's step {@code k} (from 1), as its column at the floor's level. */
		BlockPos cell(int k) {
			return this.top.relative(this.run, k - 1);
		}
	}

	/** Where to dig a den: its room measured from {@code base} ({@link Speakeasy#room}), entered by {@code way}. */
	record Plan(BlockPos base, Way way) {
	}

	/** A site looked for: one found, or none but a woodshed staked for one ({@code staked}: the den waits for it). */
	record Site(@Nullable Plan plan, boolean staked) {
		static final Site NONE = new Site(null, false);
	}

	/** Townsfolk found stood at a way in: how many checks running. */
	private static final Map<UUID, Integer> STOOD = new HashMap<>();
	/** Realm → when its den's way in was last seen into. */
	private static final Map<Integer, Long> SEEN = new HashMap<>();
	/** Every built den's way in (where folk mustn't stop), as of the last den check. */
	private static List<Vec3> spots = List.of();

	private DenWays() {
	}

	static void register() {
		net.fabricmc.fabric.api.event.player.UseBlockCallback.EVENT.register(DenWays::use);
		net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			STOOD.clear();
			SEEN.clear();
			spots = List.of();
		});
	}

	static void registerCatalogue() {
		for (FactionType type : new FactionType[] {FactionType.KINGDOM, FactionType.FIEFDOM}) {
			Blueprint.register(type, new Blueprint.Entry(SHED, (level, faction, variant) -> design(Buildings.Kit.of(level, faction, variant, variant)), 1,
				Integer.MAX_VALUE));
		}
	}

	// ---- measures ------------------------------------------------------------------------------------------------------

	/** The doorway the stair comes in by, cut through the den's wall (its lower block). */
	static BlockPos doorway(Way w) {
		return w.cell(STEPS + 1).atY(w.top().getY() - STEPS + 1);
	}

	/** Where the stair comes out in the room: the foot of the way down. */
	static Vec3 foot(Way w) {
		return Vec3.atBottomCenterOf(w.cell(STEPS + 2).atY(w.top().getY() - STEPS + 1));
	}

	/** Where one stands at the top, before going down: the floor beside the first step, up the way it runs. */
	static Vec3 landing(Way w) {
		return Vec3.atBottomCenterOf(w.top().relative(w.run().getOpposite()).above());
	}

	/** The room's measuring point for a stair coming in by {@code w}'s doorway ({@link Speakeasy#room}). */
	static BlockPos base(Way w) {
		BlockPos d = doorway(w);
		int y = w.top().getY();
		return switch (w.run()) {
			case EAST -> new BlockPos(d.getX() + 3, y, d.getZ() - 3);
			case NORTH -> new BlockPos(d.getX() - 2, y, d.getZ() - Speakeasy.LENGTH);
			default -> new BlockPos(d.getX(), y, d.getZ() + 1);
		};
	}

	/** The stair's whole way down: its steps, the hole in the floor and its shut look over it. */
	static AABB passage(Way w) {
		BlockPos a = w.cell(1), b = w.cell(STEPS);
		return new AABB(Math.min(a.getX(), b.getX()), w.top().getY() - STEPS + 1, Math.min(a.getZ(), b.getZ()),
			Math.max(a.getX(), b.getX()) + 1, w.top().getY() + 3, Math.max(a.getZ(), b.getZ()) + 1);
	}

	/** The middle of the way in, as folk see it from the street (or the room). */
	static Vec3 middle(Underworld.Den d) {
		DenWays.Way w = d.way().orElse(null);
		return w != null && w.stairs() ? Vec3.atBottomCenterOf(w.cell(2).above()) : Vec3.atCenterOf(d.door());
	}

	/** Standing room up top, a few steps off the way in (never on it). */
	static Vec3 topside(ServerLevel level, Underworld.Den d) {
		DenWays.Way w = d.way().orElse(null);
		if (w == null || !w.stairs()) {
			return Vec3.atBottomCenterOf(Construction.standable(level, d.door().offset(-2, 1, 0), 2));
		}
		return Vec3.atBottomCenterOf(Construction.standable(level, w.top().relative(w.run().getOpposite(), 3).above(), 2));
	}

	// ---- the shut look -----------------------------------------------------------------------------------------------------

	private record Piece(BlockPos pos, BlockState state) {
	}

	/** What stands over a way in when it's shut, bottom first. */
	private static List<Piece> look(Way w) {
		List<Piece> out = new ArrayList<>();
		BlockState carpet = carpet(w.top());
		if (!w.stairs()) {
			if (w.kind() == Kind.RUG) {
				out.add(new Piece(w.top().above(), carpet));
			}
			return out;
		}
		Direction face = w.face();
		for (int i = 1; i <= MOUTH; i++) {
			BlockPos floor = w.cell(i), low = floor.above(), high = low.above();
			boolean even = Math.floorMod(low.getX() + low.getZ(), 2) == 0;
			switch (w.kind()) {
				case RUG -> {
					out.add(new Piece(floor, Blocks.SPRUCE_TRAPDOOR.defaultBlockState().setValue(TrapDoorBlock.HALF, Half.TOP)
						.setValue(TrapDoorBlock.OPEN, false).setValue(TrapDoorBlock.FACING, face)));
					out.add(new Piece(low, carpet));
				}
				case RACK -> {
					out.add(new Piece(low, Blocks.BARREL.defaultBlockState().setValue(BarrelBlock.FACING, face)));
					out.add(new Piece(high, Blocks.SPRUCE_SHELF.defaultBlockState().setValue(ShelfBlock.FACING, face)));
				}
				case WARDROBE -> {
					Block wardrobe = BuiltInRegistries.BLOCK.getOptional(WARDROBE_ID).orElse(null);
					if (i == 1 && wardrobe != null && wardrobe.defaultBlockState().hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF)) {
						BlockState lower = wardrobe.defaultBlockState().trySetValue(BlockStateProperties.HORIZONTAL_FACING, face)
							.setValue(BlockStateProperties.DOUBLE_BLOCK_HALF, DoubleBlockHalf.LOWER);
						out.add(new Piece(low, lower));
						out.add(new Piece(high, lower.setValue(BlockStateProperties.DOUBLE_BLOCK_HALF, DoubleBlockHalf.UPPER)));
					} else {
						out.add(new Piece(low, Blocks.BOOKSHELF.defaultBlockState()));
						out.add(new Piece(high, Blocks.BOOKSHELF.defaultBlockState()));
					}
				}
				default -> {
					out.add(new Piece(low, Blocks.BARREL.defaultBlockState().setValue(BarrelBlock.FACING, even ? face : Direction.UP)));
					out.add(new Piece(high, Blocks.BARREL.defaultBlockState().setValue(BarrelBlock.FACING, even ? Direction.UP : face)));
				}
			}
		}
		return out;
	}

	/** A rug's colour, the same for a way every time it's put back. */
	private static BlockState carpet(BlockPos at) {
		String[] colours = {"red", "brown", "green", "blue", "cyan", "orange"};
		String name = colours[Math.floorMod(at.getX() * 31 + at.getZ() * 17, colours.length)] + "_carpet";
		return BuiltInRegistries.BLOCK.getValue(Identifier.withDefaultNamespace(name)).defaultBlockState();
	}

	/** The rack's shelves stocked with wine (Kitchen's, else honey in its bottles). */
	private static void stock(ServerLevel level, BlockPos pos) {
		if (!(level.getBlockEntity(pos) instanceof Container shelf)) {
			return;
		}
		RandomSource random = level.getRandom();
		for (int i = 0; i < shelf.getContainerSize(); i++) {
			Item wine = BuiltInRegistries.ITEM.getOptional(WINES[random.nextInt(WINES.length)]).orElse(Items.HONEY_BOTTLE);
			shelf.setItem(i, new ItemStack(wine));
		}
		shelf.setChanged();
		BlockState s = level.getBlockState(pos);
		level.sendBlockUpdated(pos, s, s, Block.UPDATE_CLIENTS);
	}

	/** {@code pos} is part of {@code w}'s shut look (its rug, its barrels, a trapdoor in the floor). */
	static boolean part(Way w, BlockPos pos) {
		for (Piece p : look(w)) {
			if (p.pos.equals(pos)) {
				return true;
			}
		}
		return false;
	}

	/** Puts {@code w}'s shut look in place (a den just dug). */
	static void dress(ServerLevel level, Way w) {
		for (Piece p : look(w)) {
			level.setBlock(p.pos, p.state, PUT);
			if (p.state.getBlock() instanceof ShelfBlock) {
				stock(level, p.pos);
			}
		}
	}

	private static SoundEvent sound(Kind kind, boolean open) {
		return switch (kind) {
			case BARRELS, RACK -> open ? SoundEvents.BARREL_OPEN : SoundEvents.BARREL_CLOSE;
			case WARDROBE -> open ? SoundEvents.WOODEN_DOOR_OPEN : SoundEvents.WOODEN_DOOR_CLOSE;
			default -> open ? SoundEvents.WOODEN_TRAPDOOR_OPEN : SoundEvents.WOODEN_TRAPDOOR_CLOSE;
		};
	}

	/** {@code d}'s way in stands open (a stair's look parted, or its hatch up). */
	static boolean isOpen(ServerLevel level, Underworld.Den d) {
		Way w = d.way().orElse(null);
		if (w != null && w.stairs()) {
			return w.open();
		}
		BlockState s = level.getBlockState(d.door());
		return s.getBlock() instanceof TrapDoorBlock && s.getValue(TrapDoorBlock.OPEN);
	}

	/** {@code d}'s way in opened: its look parts like a curtain (a hatch is thrown up; its rug comes off as it goes). */
	static void open(ServerLevel level, Underworld.Den d) {
		Way w = d.way().orElse(null);
		if (w == null || !w.stairs()) {
			BlockPos hatch = d.door();
			BlockState s = level.getBlockState(hatch);
			if (s.getBlock() instanceof TrapDoorBlock && !s.is(Blocks.IRON_TRAPDOOR) && !s.getValue(TrapDoorBlock.OPEN)) {
				level.setBlock(hatch, s.setValue(TrapDoorBlock.OPEN, true), Block.UPDATE_ALL);
				level.playSound(null, hatch, SoundEvents.WOODEN_TRAPDOOR_OPEN, SoundSource.BLOCKS, 0.8F, 1.0F);
				SecretHatches.moved(level, hatch, true);
			}
			return;
		}
		if (w.open()) {
			return;
		}
		List<Piece> pieces = look(w);
		Collections.reverse(pieces);
		for (Piece p : pieces) {
			BlockState now = level.getBlockState(p.pos);
			if (now.getBlock() instanceof TrapDoorBlock) {
				if (!now.is(Blocks.IRON_TRAPDOOR) && !now.getValue(TrapDoorBlock.OPEN)) {
					level.setBlock(p.pos, now.setValue(TrapDoorBlock.OPEN, true), Block.UPDATE_CLIENTS);
					PowersCompat.curtain(level, p.pos, now, true);
				}
			} else if (!now.isAir()) {
				PowersCompat.curtain(level, p.pos, now, true);
				level.setBlock(p.pos, Blocks.AIR.defaultBlockState(), LIFT);
			}
		}
		level.playSound(null, w.cell(2).above(), sound(w.kind(), true), SoundSource.BLOCKS, 0.9F, 0.8F);
		Underworld.put(level.getServer(), d.withWay(w.opened(true)));
	}

	/**
	 * {@code d}'s way in falls shut (its look flows back together; a hatch drops and its rug goes back over it); false if
	 * someone's standing in it, and it's tried again later.
	 */
	static boolean shut(ServerLevel level, Underworld.Den d) {
		Way w = d.way().orElse(null);
		if (w == null || !w.stairs()) {
			Speakeasy.shutHatch(level, d.door());
			return true;
		}
		if (!w.open()) {
			return true;
		}
		List<Piece> pieces = look(w);
		for (Piece p : pieces) {
			if (!level.getEntities((Entity)null, new AABB(p.pos), e -> !(e instanceof ItemEntity) && !e.isSpectator()).isEmpty()) {
				return false;
			}
		}
		for (Piece p : pieces) {
			BlockState now = level.getBlockState(p.pos);
			if (p.state.getBlock() instanceof TrapDoorBlock) {
				if (now.getBlock() instanceof TrapDoorBlock && now.getValue(TrapDoorBlock.OPEN)) {
					level.setBlock(p.pos, now.setValue(TrapDoorBlock.OPEN, false), Block.UPDATE_CLIENTS);
					PowersCompat.curtain(level, p.pos, now.setValue(TrapDoorBlock.OPEN, false), false);
				}
			} else if (now.isAir()) {
				level.setBlock(p.pos, p.state, PUT);
				PowersCompat.curtain(level, p.pos, p.state, false);
				if (p.state.getBlock() instanceof ShelfBlock) {
					stock(level, p.pos);
				}
			}
		}
		level.playSound(null, w.cell(2).above(), sound(w.kind(), false), SoundSource.BLOCKS, 0.9F, 0.8F);
		Underworld.put(level.getServer(), d.withWay(w.opened(false)));
		return true;
	}

	/**
	 * (From {@link SecretHatches#moved}, a trapdoor opening or shutting) the hatch of a den whose rug lies over it: the rug
	 * comes off as it opens (it would hang in the way of anyone climbing out) and goes back once it's shut.
	 */
	static void hatchMoved(ServerLevel level, BlockPos pos, boolean open) {
		MinecraftServer server = level.getServer();
		if (level != Factions.level(server)) {
			return;
		}
		for (Underworld.Den d : level.getAttachedOrElse(Underworld.DENS, Map.of()).values()) {
			Way w = d.way().orElse(null);
			if (!d.built() || w == null || w.stairs() || w.kind() != Kind.RUG || !w.top().equals(pos)) {
				continue;
			}
			BlockPos rug = pos.above();
			BlockState there = level.getBlockState(rug);
			if (open && there.is(BlockTags.WOOL_CARPETS)) {
				PowersCompat.curtain(level, rug, there, true);
				level.setBlock(rug, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
				Underworld.put(server, d.withWay(w.opened(true)));
			} else if (!open && w.open() && there.isAir()
				&& level.getEntities((Entity)null, new AABB(rug), e -> !(e instanceof ItemEntity)).isEmpty()) {
				BlockState carpet = carpet(pos);
				level.setBlock(rug, carpet, Block.UPDATE_ALL);
				PowersCompat.curtain(level, rug, carpet, false);
				Underworld.put(server, d.withWay(w.opened(false)));
			}
			return;
		}
	}

	/**
	 * A player right-clicks part of a den's way in: it opens (or, a stair's trapdoors standing open, shuts); nailed shut
	 * by the watch after a raid, it won't budge. A barrel, a shelf or a wardrobe that's part of one doesn't open as
	 * itself.
	 */
	private static InteractionResult use(Player player, Level world, InteractionHand hand, BlockHitResult hit) {
		if (!(world instanceof ServerLevel level) || player.isSpectator() || level != Factions.level(level.getServer())) {
			return InteractionResult.PASS;
		}
		BlockPos pos = hit.getBlockPos();
		for (Underworld.Den d : level.getAttachedOrElse(Underworld.DENS, Map.of()).values()) {
			Way w = d.way().orElse(null);
			if (!d.built() || w == null || w.kind() == Kind.HATCH || !w.top().closerThan(pos, 6.0) || !part(w, pos)) {
				continue;
			}
			if (d.shutAt(level.getGameTime())) {
				level.playSound(null, pos, SoundEvents.CHAIN_HIT, SoundSource.BLOCKS, 0.7F, 0.7F);
				return InteractionResult.FAIL;
			}
			if (!w.stairs()) {
				// (the rug over a hatch: lifting it throws the hatch up)
				open(level, d);
			} else if (w.open()) {
				shut(level, d);
			} else {
				open(level, d);
			}
			return InteractionResult.SUCCESS;
		}
		return InteractionResult.PASS;
	}

	/**
	 * (From {@link DenRaids}) a raided den's way in nailed shut ({@code shut}: nothing opens it but the watch, till the
	 * den opens again), or let be; a stair's trapdoors under a rug go to iron, as a hatch does.
	 */
	static void seal(ServerLevel level, Underworld.Den d, boolean shut) {
		Way w = d.way().orElse(null);
		if (w == null || !w.stairs()) {
			return;
		}
		if (shut) {
			shut(level, d);
		}
		if (w.kind() != Kind.RUG) {
			return;
		}
		for (Piece p : look(w)) {
			BlockState now = level.getBlockState(p.pos);
			if (now.getBlock() instanceof TrapDoorBlock && now.is(Blocks.IRON_TRAPDOOR) != shut) {
				BlockState put = (shut ? Blocks.IRON_TRAPDOOR : Blocks.SPRUCE_TRAPDOOR).defaultBlockState().setValue(TrapDoorBlock.HALF, Half.TOP)
					.setValue(TrapDoorBlock.OPEN, false).setValue(TrapDoorBlock.FACING, w.face());
				level.setBlock(p.pos, put, Block.UPDATE_CLIENTS);
			}
		}
	}

	// ---- digging ---------------------------------------------------------------------------------------------------------

	/** Digs the den {@code p} plans: its room, then its way down (a stair, or a ladder), and its shut look over the top. */
	static void dig(ServerLevel level, Plan p) {
		Speakeasy.buildRoom(level, p.base());
		Way w = p.way();
		if (w.stairs()) {
			stair(level, w);
		} else {
			Speakeasy.buildShaft(level, p.base(), w.kind() == Kind.HATCH);
		}
		dress(level, w);
		JaymosKingdoms.LOGGER.debug("a speakeasy dug at {}, its way in a {} at {}", p.base(), w.kind(), w.top());
	}

	/**
	 * The stair down: a step a block, its first {@link #MOUTH} open up through the floor (under the shut look), the rest
	 * roofed by the earth; stone where its sides or roof would be open; a torch on the wall twice on the way; a doorway
	 * through the den's wall at the foot.
	 */
	private static void stair(ServerLevel level, Way w) {
		RandomSource random = level.getRandom();
		int floorY = w.top().getY();
		BlockState step = Blocks.SPRUCE_STAIRS.defaultBlockState().setValue(StairBlock.FACING, w.run().getOpposite());
		Direction wall = w.face().getOpposite();
		for (int k = 1; k <= STEPS; k++) {
			BlockPos c = w.cell(k);
			int stand = floorY - k + 1, sy = stand - 1;
			setStone(level, c.atY(sy - 1), random);
			level.setBlock(c.atY(sy), k == STEPS ? Blocks.SPRUCE_PLANKS.defaultBlockState() : step, Block.UPDATE_CLIENTS);
			for (int y = stand; y <= stand + 2 && y <= floorY; y++) {
				level.setBlock(c.atY(y), Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
			}
			if (stand + 3 < floorY) {
				setStone(level, c.atY(stand + 3), random);
			}
			for (Direction side : new Direction[] {wall, w.face()}) {
				for (int y = sy; y <= stand + 2 && y < floorY; y++) {
					setStone(level, c.relative(side).atY(y), random);
				}
			}
			if (k == 4 || k == 7) {
				level.setBlock(c.atY(stand + 1), Blocks.WALL_TORCH.defaultBlockState().setValue(WallTorchBlock.FACING, w.face()), Block.UPDATE_CLIENTS);
			}
		}
		BlockPos door = doorway(w);
		level.setBlock(door, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
		level.setBlock(door.above(), Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
	}

	/** Stone at {@code pos} where nothing solid is (open earth, a cave), else left as it is. */
	private static void setStone(ServerLevel level, BlockPos pos, RandomSource random) {
		BlockState s = level.getBlockState(pos);
		if (!s.isCollisionShapeFullBlock(level, pos) || !s.getFluidState().isEmpty()) {
			level.setBlock(pos, Speakeasy.stone(random), Block.UPDATE_CLIENTS);
		}
	}

	// ---- finding a site ----------------------------------------------------------------------------------------------------

	private enum Form {
		BUILDING, SHED, OPEN
	}

	/**
	 * Where {@code f}'s den goes (Andy's s1: any of the three, per den): in one of the town's buildings, under a woodshed
	 * its builders put up for it (staked, and the den waits for it: {@link #built}), or out in the open off every path.
	 */
	static Site site(ServerLevel level, Faction f) {
		RandomSource random = level.getRandom();
		float roll = random.nextFloat();
		Form[] order = roll < 0.45F ? new Form[] {Form.BUILDING, Form.SHED, Form.OPEN}
			: roll < 0.75F ? new Form[] {Form.OPEN, Form.BUILDING, Form.SHED} : new Form[] {Form.SHED, Form.BUILDING, Form.OPEN};
		for (Form form : order) {
			switch (form) {
				case BUILDING -> {
					Plan p = inBuilding(level, f, null, random);
					if (p != null) {
						return new Site(p, false);
					}
				}
				case SHED -> {
					if (stakeShed(level, f)) {
						return new Site(null, true);
					}
				}
				default -> {
					Plan p = inTheOpen(level, f, random);
					if (p != null) {
						return new Site(p, false);
					}
				}
			}
		}
		return Site.NONE;
	}

	/** Columns round {@code f}'s seat, ring by ring from a random start, each once. */
	private static List<long[]> rings(ServerLevel level, Faction f, RandomSource random) {
		BlockPos seat = f.seat();
		double turn = random.nextDouble() * Math.PI * 2.0;
		LongOpenHashSet seen = new LongOpenHashSet();
		List<long[]> out = new ArrayList<>();
		for (int r = RING_MIN; r <= RING_MAX; r += RING_STEP) {
			int points = Math.max(12, (int)Math.round(r * 1.5));
			for (int k = 0; k < points; k++) {
				double angle = turn + k * Math.PI * 2.0 / points;
				int x = seat.getX() + (int)Math.round(Math.cos(angle) * r), z = seat.getZ() + (int)Math.round(Math.sin(angle) * r);
				if (seen.add(BlockPos.asLong(x, 0, z)) && com.jaymoskingdoms.Loaded.made(level, new BlockPos(x, 0, z))) {
					out.add(new long[] {x, z});
				}
			}
		}
		return out;
	}

	/**
	 * A spot in a building of {@code f}'s (within {@code within}, if given: the woodshed put up for it): a stair along a
	 * wall where there's room, else a hatch under a rug in a corner.
	 */
	static @Nullable Plan inBuilding(ServerLevel level, Faction f, @Nullable AABB within, RandomSource random) {
		List<BlockPos> floors = new ArrayList<>();
		if (within != null) {
			for (int x = (int)within.minX; x < (int)within.maxX; x++) {
				for (int z = (int)within.minZ; z < (int)within.maxZ; z++) {
					for (int y = (int)within.maxY; y >= (int)within.minY - 1; y--) {
						BlockPos p = new BlockPos(x, y, z);
						if (indoorFloor(level, p)) {
							floors.add(p);
							break;
						}
					}
				}
			}
			Collections.shuffle(floors, new java.util.Random(random.nextLong()));
		} else {
			for (long[] c : rings(level, f, random)) {
				int x = (int)c[0], z = (int)c[1];
				int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
				int found = 0;
				for (int y = top - 2; y >= top - 14 && found < 2; y--) {
					BlockPos p = new BlockPos(x, y, z);
					if (indoorFloor(level, p)) {
						floors.add(p);
						found++;
						y--;
					}
				}
			}
		}
		Kind[] kinds = {Kind.RUG, Kind.BARRELS, Kind.RACK, Kind.WARDROBE};
		for (BlockPos p : floors) {
			for (Direction run : runs(random)) {
				Way w = row(level, f, p, run, true, kinds[random.nextInt(kinds.length)], random);
				if (w != null) {
					BlockPos base = base(w);
					if (Speakeasy.roomFits(level, base)) {
						return new Plan(base, w);
					}
				}
			}
		}
		// no room for a stair anywhere: a hatch in a corner, under a rug, a ladder under it
		for (BlockPos p : floors) {
			if (corner(level, f, p) && Speakeasy.roomFits(level, p)) {
				return new Plan(p, new Way(Kind.RUG, p, Speakeasy.LADDER_FACING, Speakeasy.LADDER_FACING, false, false));
			}
		}
		return null;
	}

	/** Out in the open, well off every street, path and door: a false wall of barrels over a stair, else the old hatch. */
	static @Nullable Plan inTheOpen(ServerLevel level, Faction f, RandomSource random) {
		List<BlockPos> grounds = new ArrayList<>();
		for (long[] c : rings(level, f, random)) {
			BlockPos g = Speakeasy.ground(level, (int)c[0], (int)c[1]);
			if (g != null) {
				BlockState s = level.getBlockState(g);
				if ((s.is(BlockTags.DIRT) || s.is(BlockTags.SAND)) && offPath(level, g)) {
					grounds.add(g);
				}
			}
		}
		for (BlockPos g : grounds) {
			for (Direction run : runs(random)) {
				Way w = row(level, f, g, run, false, Kind.BARRELS, random);
				if (w != null) {
					BlockPos base = base(w);
					if (Speakeasy.roomFits(level, base)) {
						return new Plan(base, w);
					}
				}
			}
		}
		for (BlockPos g : grounds) {
			if (Speakeasy.fits(level, f, g) && Speakeasy.roomFits(level, g)) {
				return new Plan(g, new Way(Kind.HATCH, g, Speakeasy.LADDER_FACING, Speakeasy.LADDER_FACING, false, false));
			}
		}
		return null;
	}

	/** The ways a stair may run (never west: the bar's across the den's east end). */
	private static List<Direction> runs(RandomSource random) {
		List<Direction> runs = new ArrayList<>(List.of(Direction.SOUTH, Direction.EAST, Direction.NORTH));
		Collections.shuffle(runs, new java.util.Random(random.nextLong()));
		return runs;
	}

	/** {@code p} is a floor block under a man-made roof, with two blocks of room over it. */
	private static boolean indoorFloor(ServerLevel level, BlockPos p) {
		if (!level.getBlockState(p).isCollisionShapeFullBlock(level, p) || level.getBlockEntity(p) != null
			|| !level.getBlockState(p.above()).isAir() || !level.getBlockState(p.above(2)).isAir()) {
			return false;
		}
		for (int dy = 3; dy <= 10; dy++) {
			BlockPos up = p.above(dy);
			BlockState s = level.getBlockState(up);
			if (!s.isAir()) {
				return !s.is(BlockTags.LEAVES) && Collapse.built(level, up, s);
			}
		}
		return false;
	}

	/** Natural ground with nothing anyone built within {@link #KEEP_OFF} (no road, path, wall or door), nor anyone's work place, bed or meeting place. */
	private static boolean offPath(ServerLevel level, BlockPos g) {
		int r = (int)KEEP_OFF;
		for (int dx = -r; dx <= r; dx++) {
			for (int dz = -r; dz <= r; dz++) {
				BlockPos top = Speakeasy.ground(level, g.getX() + dx, g.getZ() + dz);
				if (top == null || Math.abs(top.getY() - g.getY()) > 2) {
					return false;
				}
				BlockState s = level.getBlockState(top);
				if (s.is(Blocks.DIRT_PATH) || s.is(Blocks.GRAVEL) || Collapse.built(level, top, s) || Collapse.built(level, top.above(), level.getBlockState(top.above()))) {
					return false;
				}
			}
		}
		return noneStopNear(level, g);
	}

	/** Nobody's bed, work place or meeting place within {@link #KEEP_OFF} of {@code at} (and the land's sites are to hand to look). */
	private static boolean noneStopNear(ServerLevel level, BlockPos at) {
		int r = (int)KEEP_OFF + 1;
		if (!com.jaymoskingdoms.Loaded.poiReady(level, at, r)) {
			return false;
		}
		return level.getPoiManager().getInRange(type -> true, at, r, PoiManager.Occupancy.ANY).findAny().isEmpty();
	}

	/**
	 * A stair's top at {@code top} running {@code run}: its {@link #MOUTH} steps' floor clear, with two blocks of room over
	 * each, and (in a building) a wall along their side to stand against; a floor to step on to it from; no door near;
	 * {@code f}'s ground; and room under it all the way down ({@link #runFits}). Null if not.
	 */
	private static @Nullable Way row(ServerLevel level, Faction f, BlockPos top, Direction run, boolean indoor, Kind kind, RandomSource random) {
		for (int i = 0; i < MOUTH; i++) {
			BlockPos c = top.relative(run, i);
			BlockState s = level.getBlockState(c);
			if (!s.isCollisionShapeFullBlock(level, c) || level.getBlockEntity(c) != null || !level.getBlockState(c.above()).isAir()
				|| !level.getBlockState(c.above(2)).isAir() || !level.getFluidState(c.above()).isEmpty()) {
				return null;
			}
			if (indoor ? !indoorFloor(level, c) : !(s.is(BlockTags.DIRT) || s.is(BlockTags.SAND)) || !Speakeasy.roofless(level, c.above())) {
				return null;
			}
		}
		BlockPos landing = top.relative(run.getOpposite());
		if (!level.getBlockState(landing).isCollisionShapeFullBlock(level, landing) || !clear(level, landing.above()) || !clear(level, landing.above(2))) {
			return null;
		}
		Direction face;
		if (indoor) {
			face = null;
			List<Direction> sides = new ArrayList<>(List.of(run.getClockWise(), run.getCounterClockWise()));
			Collections.shuffle(sides, new java.util.Random(random.nextLong()));
			for (Direction side : sides) {
				boolean wall = true;
				for (int i = 0; i < MOUTH && wall; i++) {
					BlockPos c = top.relative(run, i).relative(side);
					wall = level.getBlockState(c.above()).isCollisionShapeFullBlock(level, c.above())
						&& level.getBlockState(c.above(2)).isCollisionShapeFullBlock(level, c.above(2));
				}
				BlockPos front = top.relative(run).relative(side.getOpposite()).above();
				if (wall && clear(level, front)) {
					face = side.getOpposite();
					break;
				}
			}
			if (face == null) {
				return null;
			}
		} else {
			face = random.nextBoolean() ? run.getClockWise() : run.getCounterClockWise();
		}
		// no door within two of it (folk walk through doors, not past a false wall)
		BlockPos end = top.relative(run, MOUTH - 1);
		for (BlockPos p : BlockPos.betweenClosed(Math.min(top.getX(), end.getX()) - 2, top.getY() + 1, Math.min(top.getZ(), end.getZ()) - 2,
			Math.max(top.getX(), end.getX()) + 2, top.getY() + 2, Math.max(top.getZ(), end.getZ()) + 2)) {
			if (level.getBlockState(p).getBlock() instanceof DoorBlock) {
				return null;
			}
		}
		Faction law = Theft.lawAt(level, top.above());
		if (law == null || law.id() != f.id() || !noneStopNear(level, top.relative(run)) || !runFits(level, top, run)) {
			return null;
		}
		return new Way(kind, top.immutable(), run, face, true, false);
	}

	private static boolean clear(ServerLevel level, BlockPos p) {
		return level.getBlockState(p).getCollisionShape(level, p).isEmpty() && level.getFluidState(p).isEmpty();
	}

	/**
	 * Room for the stair under {@code top}: nothing anyone keeps there (a chest, water), nothing built deeper than the
	 * floor's own footing, and earth over every step past the mouth (it mustn't break out into a hillside or a cellar).
	 */
	private static boolean runFits(ServerLevel level, BlockPos top, Direction run) {
		int floorY = top.getY();
		for (int k = 1; k <= STEPS + 1; k++) {
			BlockPos c = top.relative(run, k - 1);
			if (!com.jaymoskingdoms.Loaded.made(level, c)) {
				return false;
			}
			int stand = floorY - k + 1, sy = stand - 1;
			for (int y = sy - 1; y <= stand + 2 && y < floorY; y++) {
				BlockPos p = c.atY(y);
				BlockState s = level.getBlockState(p);
				if (level.getBlockEntity(p) != null || !s.getFluidState().isEmpty() || y < floorY - 2 && !s.isAir() && Collapse.built(level, p, s)) {
					return false;
				}
				for (Direction side : new Direction[] {run.getClockWise(), run.getCounterClockWise()}) {
					BlockPos q = p.relative(side);
					if (level.getBlockEntity(q) != null || !level.getFluidState(q).isEmpty()) {
						return false;
					}
				}
			}
			if (k > MOUTH && k <= STEPS) {
				int ceiling = stand + 3;
				if (k == MOUTH + 1) {
					if (!level.getBlockState(c.atY(ceiling)).isCollisionShapeFullBlock(level, c.atY(ceiling))) {
						return false;
					}
				} else if (level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, c.getX(), c.getZ()) - 1 < ceiling) {
					return false;
				}
			}
		}
		return true;
	}

	/** {@code p}: a floor in a corner (walls on two sides), clear of doors and of where anyone stops, room to stand beside it, and room under it for the shaft. */
	private static boolean corner(ServerLevel level, Faction f, BlockPos p) {
		if (!indoorFloor(level, p)) {
			return false;
		}
		BlockPos at = p.above();
		boolean ns = solidAt(level, at.north()) || solidAt(level, at.south()), ew = solidAt(level, at.east()) || solidAt(level, at.west());
		boolean beside = false;
		for (Direction side : Direction.Plane.HORIZONTAL) {
			beside |= clear(level, at.relative(side)) && clear(level, at.relative(side).above());
		}
		if (!ns || !ew || !beside) {
			return false;
		}
		for (BlockPos q : BlockPos.betweenClosed(p.offset(-2, 1, -2), p.offset(2, 2, 2))) {
			if (level.getBlockState(q).getBlock() instanceof DoorBlock) {
				return false;
			}
		}
		Faction law = Theft.lawAt(level, at);
		if (law == null || law.id() != f.id() || !noneStopNear(level, p)) {
			return false;
		}
		int ceiling = Speakeasy.floor(p) + Speakeasy.HEIGHT + 1;
		for (int y = ceiling + 1; y < p.getY(); y++) {
			for (BlockPos q : new BlockPos[] {p.atY(y), p.atY(y).north(), p.atY(y).south(), p.atY(y).east(), p.atY(y).west()}) {
				BlockState s = level.getBlockState(q);
				if (level.getBlockEntity(q) != null || !s.getFluidState().isEmpty() || y < p.getY() - 2 && !s.isAir() && Collapse.built(level, q, s)) {
					return false;
				}
			}
		}
		return true;
	}

	private static boolean solidAt(ServerLevel level, BlockPos p) {
		return level.getBlockState(p).isCollisionShapeFullBlock(level, p);
	}

	// ---- the builders' woodshed (s4) ---------------------------------------------------------------------------------------

	/**
	 * A woodshed staked for {@code f}'s builders to put up over the den's way in, if it hasn't one under way or standing
	 * already (one that stands had no room for a den: not again); finished at once if no player's near, as a storm cellar
	 * is. False if there's no shed to be had.
	 */
	private static boolean stakeShed(ServerLevel level, Faction f) {
		Works.Site works = Works.of(level.getServer(), f.id());
		if (works.built().stream().anyMatch(b -> b.entry().equals(SHED))) {
			return false;
		}
		Works.Project project = null;
		for (Works.Project p : works.projects()) {
			if (p.entry().equals(SHED)) {
				project = p;
			}
		}
		if (project == null) {
			project = Planner.plan(level, f, true, SHED);
			if (project == null) {
				return false;
			}
			JaymosKingdoms.LOGGER.debug("{} staked a woodshed for its speakeasy at {}", f.name(), project.origin());
		}
		Planner.Layout l = Construction.layout(level, f, project);
		if (l != null && com.jaymoskingdoms.Loaded.made(level, l.min().getX() - 1, l.min().getZ() - 1, l.max().getX() + 1, l.max().getZ() + 1)
			&& !Raids.playerNear(level, l.min().offset(l.width() / 2, 0, l.depth() / 2), MOVE_HIDE)) {
			Construction.finishNow(level, f, project);
		}
		return true;
	}

	/**
	 * The woodshed (7 deep, 5 wide, its door north): a plank floor, plank walls on log corners, a gabled roof; logs stacked
	 * two high along one side with a lantern on them, the other side left clear (that's where the den's way in goes).
	 */
	static Blueprint design(Buildings.Kit k) {
		int w = 5, d = 8;
		Buildings.Sketch s = new Buildings.Sketch(SHED, w, d, 8);
		BlockState planks = k.p.planks(), log = k.p.log();
		for (int x = 0; x < w; x++) {
			for (int z = 0; z < d; z++) {
				s.set(x, 0, z, planks);
				boolean edge = x == 0 || x == w - 1 || z == 0 || z == d - 1;
				boolean corner = (x == 0 || x == w - 1) && (z == 0 || z == d - 1);
				for (int y = 1; y <= 3; y++) {
					s.set(x, y, z, edge ? corner ? log : planks : Blocks.AIR.defaultBlockState());
				}
			}
		}
		s.door(2, 1, 0, Direction.NORTH, k.door);
		for (int z = 3; z <= 5; z++) {
			s.set(3, 1, z, log);
			s.set(3, 2, z, log);
		}
		s.set(3, 3, 4, Blocks.LANTERN.defaultBlockState());
		s.gable(0, w - 1, 0, d - 1, 4, k.roofStairs, k.roofBlock, planks);
		return s.done();
	}

	/** The builders finished something ({@link Construction}): their woodshed, and the den is dug under it. */
	static void built(ServerLevel level, Faction f, String entry, BlockPos min, BlockPos max) {
		if (!entry.equals(SHED)) {
			return;
		}
		MinecraftServer server = level.getServer();
		Underworld.Den d = Underworld.den(server, f.id());
		if (d == null || !d.has() || d.built() && (d.way().isPresent() || Raids.playerNear(level, d.hatch(), MOVE_HIDE))) {
			// (an old den with a player by it is moved another day: the rings find this shed again then)
			return;
		}
		Plan p = inBuilding(level, f, new AABB(Vec3.atLowerCornerOf(min), Vec3.atLowerCornerOf(max).add(1.0, 1.0, 1.0)), level.getRandom());
		if (p == null) {
			JaymosKingdoms.LOGGER.info("{} put up a woodshed for its speakeasy at {} but there was no room under it", f.name(), min);
			return;
		}
		if (d.built()) {
			Underworld.move(level, f, d, p);
		} else {
			dig(level, p);
			Underworld.put(server, d.withWay(p.base(), p.way()));
		}
		JaymosKingdoms.LOGGER.info("{} dug its speakeasy under its woodshed at {}", f.name(), min);
	}

	// ---- keeping the crowd off (c1), and found out (c4) ---------------------------------------------------------------------

	/** (From {@link Underworld}'s den check) where every built den's way in is, for {@link #near}. */
	static void remember(List<Vec3> all) {
		spots = List.copyOf(all);
	}

	/** {@code pos} is within {@link #KEEP_OFF} of a den's way in: nobody picks it to run to, hide in or stand at. */
	static boolean near(BlockPos pos) {
		for (Vec3 s : spots) {
			double dx = pos.getX() + 0.5 - s.x, dz = pos.getZ() + 0.5 - s.z;
			if (dx * dx + dz * dz <= (KEEP_OFF + 0.5) * (KEEP_OFF + 0.5) && Math.abs(pos.getY() - s.y) <= 3.0) {
				return true;
			}
		}
		return false;
	}

	/**
	 * Townsfolk stood within {@link #KEEP_OFF} of {@code d}'s way in (idling, crowding, sheltering) for
	 * {@link #MOVE_ON_CHECKS} checks running are moved on, {@link #MOVE_ON} blocks away from it. The den's own hands, guards
	 * about an arrest or a raid, and sleepers are let be. {@code seen} gathers everyone counted.
	 */
	static void keepOff(ServerLevel level, Underworld.Den d, Set<UUID> seen) {
		Vec3 c = middle(d);
		AABB box = new AABB(c, c).inflate(KEEP_OFF + 0.5, 2.5, KEEP_OFF + 0.5);
		for (PathfinderMob m : level.getEntitiesOfClass(PathfinderMob.class, box,
			m -> m.isAlive() && !m.isPassenger() && !m.isSleeping() && (m instanceof Villager || m instanceof Folk))) {
			if (m instanceof Villager v && Underworld.hand(v) != null || Arrests.busy(m) || Arrests.held(m) || DenRaids.involved(m.getUUID())
				|| Downed.isDowned(m) || m.position().subtract(c).horizontalDistanceSqr() > (KEEP_OFF + 0.5) * (KEEP_OFF + 0.5)) {
				continue;
			}
			seen.add(m.getUUID());
			int n = STOOD.merge(m.getUUID(), 1, Integer::sum);
			if (n < MOVE_ON_CHECKS) {
				continue;
			}
			STOOD.remove(m.getUUID());
			Vec3 away = m.position().subtract(c).multiply(1.0, 0.0, 1.0);
			if (away.lengthSqr() < 0.01) {
				double a = m.getRandom().nextDouble() * Math.PI * 2.0;
				away = new Vec3(Math.cos(a), 0.0, Math.sin(a));
			}
			away = away.normalize().scale(MOVE_ON);
			BlockPos to = Construction.standable(level, BlockPos.containing(c.add(away)), 3);
			if (m instanceof Villager v) {
				BehaviorUtils.setWalkAndLookTargetMemories(v, to, 0.6F, 1);
			} else {
				m.getNavigation().moveTo(to.getX() + 0.5, to.getY(), to.getZ() + 0.5, 1.0);
			}
		}
	}

	/** Forgets who was stood where, but for {@code seen}. */
	static void retain(Set<UUID> seen) {
		STOOD.keySet().retainAll(seen);
	}

	/**
	 * {@code d}'s way in stands open: a townsman or guard (not the den's own, nor a crook) within {@link #SEE_RANGE} who
	 * can see into it ({@link #seen}).
	 */
	static void watch(ServerLevel level, Faction f, Underworld.Den d, long now) {
		if (!isOpen(level, d)) {
			return;
		}
		Long last = SEEN.get(f.id());
		if (last != null && now - last < SEEN_GAP) {
			return;
		}
		Vec3 in = middle(d).add(0.0, -0.4, 0.0);
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(in, in).inflate(SEE_RANGE),
			e -> e.isAlive() && !e.isSleeping() && !e.isBaby() && (FireAlarm.townsfolk(e) || Downed.isGuard(e)))) {
			if (e instanceof Villager v && Underworld.hand(v) != null || Crooks.isCrook(e) || DenRaids.involved(e.getUUID())
				|| e.distanceToSqr(in) > SEE_RANGE * SEE_RANGE || !sees(level, e, in)) {
				continue;
			}
			seen(level, f, e, now);
			return;
		}
	}

	private static boolean sees(ServerLevel level, LivingEntity e, Vec3 at) {
		HitResult hit = level.clip(new ClipContext(e.getEyePosition(), at, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, e));
		return hit.getType() == HitResult.Type.MISS || hit.getLocation().distanceToSqr(at) < 1.0;
	}

	/**
	 * {@code witness} has seen into {@code f}'s den (its open way in, or a body down there): it says so, and goes to the
	 * watch. The den's heat goes up by {@link #SEEN_HEAT}; hot enough for a raid, the watch comes for it.
	 */
	public static void seen(ServerLevel level, Faction f, LivingEntity witness, long now) {
		SEEN.put(f.id(), now);
		MinecraftServer server = level.getServer();
		Speech.say(level, witness, Component.translatable("underworld.jaymoskingdoms.way_seen." + level.getRandom().nextInt(SEEN_LINES)), Speech.RED,
			Underworld.DEN_SPEECH);
		Underworld.warm(server, f, SEEN_HEAT);
		Underworld.Den d = Underworld.den(server, f.id());
		if (d != null && d.heat() >= DenRaids.RAID_HEAT && d.raidAt() == 0L && !d.shutAt(now) && !DenRaids.live(f.id())) {
			Underworld.put(server, d.withRaidAt(now + DenRaids.WARNING));
			JaymosKingdoms.LOGGER.info("The watch of {} heard where its speakeasy is, and means to raid it", f.name());
		}
	}
}

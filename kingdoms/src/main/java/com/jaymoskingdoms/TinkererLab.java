package com.jaymoskingdoms;

import com.mojang.datafixers.util.Pair;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Util;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.MapItem;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.saveddata.maps.MapDecorationTypes;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;
import org.jspecify.annotations.Nullable;

/**
 * The Mad Tinkerer's lab under the Toxic Caves (Andy, 2026-12-03: "a higher tech lab underground in or near the toxic caves",
 * "he always has a copy there, working cloning experimenting", "the lab should have cryogenic stasis tubes with androids and
 * legendary super warrior born inside"). One per world, cut the first time it's wanted into the rock of the Toxic Caves
 * nearest the world's middle (Alex's Caves' biome; without Alex's Caves there's no lab): a hall of polished deepslate and
 * iron with a quartz floor and lantern light, a doorway and a short tunnel out of each wall, his bench, a Rig Forge, and
 * {@link #TUBES} stasis tubes along two walls ({@link #tube}: a quartz base lit from below, a column of lime glass full of
 * water with bubbles rising through it, an iron cap, hoses of chain and copper rod up to the ceiling) and, with Jaymo's Powers, strips of his nanite light panels on the
 * ceiling that stutter and buzz like dead neons ({@link #deadNeons}). Otherwise existing blocks only.
 * Jaymo's Powers puts the sleepers in the tubes and keeps his copy at {@link #post} ({@code TinkererLabs}).
 */
public final class TinkererLab {
	// ================================================================================================================
	// Tuning
	// ================================================================================================================
	/** The hall's half-width (x), half-depth (z) and inside height (blocks). */
	static final int HALF_X = 10, HALF_Z = 8, HIGH = 7;
	/** How far each tunnel runs out of its doorway (blocks), and the doorway's half-width. */
	static final int TUNNEL = 14, DOOR_HALF = 1;
	/** How far the Toxic Caves are looked for from the world's middle (blocks), and the search's steps (across, up). */
	static final int SEARCH = 6400, STEP_ACROSS = 32, STEP_UP = 64;
	/** The tubes' middles (x, z) from the hall's middle, in order: three on the north wall, three on the south. */
	static final int[][] TUBES = {{-6, -5}, {0, -5}, {6, -5}, {-6, 5}, {0, 5}, {6, 5}};
	/** Where his copy stands (from the hall's middle, on the floor), beside his bench. */
	static final BlockPos POST = new BlockPos(-2, 1, 1);
	static final Identifier FUTURE_WORKBENCH = Identifier.fromNamespaceAndPath("jaymospowers", "future_workbench");
	static final Identifier RIG_FORGE = Identifier.fromNamespaceAndPath("jaymospowers", "rig_forge");
	static final Identifier SYMBIOTE_INCUBATOR = Identifier.fromNamespaceAndPath("jaymospowers", "symbiote_incubator");
	static final Identifier SYMBIOTE_CONTAINMENT_TANK = Identifier.fromNamespaceAndPath("jaymospowers", "symbiote_containment_tank");
	static final Identifier SYMBIOTE_TRANSFER_CABLE = Identifier.fromNamespaceAndPath("jaymospowers", "symbiote_transfer_cable");
	/** On a legendary Warrior-born from his tubes; their health and size. */
	public static final String LEGENDARY_TAG = "jaymospowers_legendary";
	static final double LEGENDARY_HEALTH = 160.0, LEGENDARY_SCALE = 1.12;

	/** The world's lab: whether it's cut, and its middle (on the floor). Not done: the search found no Toxic Caves (no lab, ever). */
	public record Lab(boolean done, BlockPos centre) {
		static final Codec<Lab> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.BOOL.fieldOf("done").forGetter(Lab::done),
			BlockPos.CODEC.fieldOf("centre").forGetter(Lab::centre)
		).apply(i, Lab::new));
	}

	/** On the Overworld: the world's one lab (none until wanted). */
	public static final AttachmentType<Lab> LAB = AttachmentRegistry.create(JaymosKingdoms.id("tinkerer_lab"),
		builder -> builder.persistent(Lab.CODEC));

	private static boolean wanted, searched;

	private TinkererLab() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (wanted && server.getTickCount() % 20 == 0) {
				wanted = false;
				build(server.overworld());
			}
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			wanted = false;
			searched = false;
		});
	}

	// ---- for Jaymo's Powers (by reflection) ----------------------------------------------------------------------------

	/** Whether there can be a lab at all (Alex's Caves is here). */
	public static boolean possible() {
		return FabricLoader.getInstance().isModLoaded(AlexsCavesCompat.MOD_ID);
	}

	/** Sets the cutting going, if there's none yet. */
	public static void want(MinecraftServer server) {
		if (possible() && lab(server) == null && !searched) {
			wanted = true;
		}
	}

	/** Where his copy stands, once it's cut; null before. */
	public static @Nullable BlockPos post(MinecraftServer server) {
		Lab l = lab(server);
		return l != null && l.done() ? l.centre().offset(POST) : null;
	}

	/** The tubes' middles at their first water block (in order: {@link #TUBES}); empty before it's cut. */
	public static List<BlockPos> tubes(MinecraftServer server) {
		Lab l = lab(server);
		List<BlockPos> out = new ArrayList<>();
		if (l != null && l.done()) {
			for (int[] t : TUBES) {
				out.add(l.centre().offset(t[0], 1, t[1]));
			}
		}
		return out;
	}

	/** Whether the tube whose first water block is {@code water} still has all its glass. */
	public static boolean whole(ServerLevel level, BlockPos water) {
		BlockState glass = glass();
		for (int y = 0; y < 3; y++) {
			for (int dx = -1; dx <= 1; dx++) {
				for (int dz = -1; dz <= 1; dz++) {
					if ((dx != 0 || dz != 0) && !level.getBlockState(water.offset(dx, y, dz)).is(glass.getBlock())) {
						return false;
					}
				}
			}
		}
		return true;
	}

	/** A chart to the lab for {@code player}: marked with it, named; empty until it's cut (and the cutting set going). */
	public static ItemStack chart(ServerPlayer player) {
		MinecraftServer server = player.level().getServer();
		Lab l = lab(server);
		if (l == null || !l.done()) {
			want(server);
			return ItemStack.EMPTY;
		}
		ServerLevel level = server.overworld();
		ItemStack map = MapItem.create(level, l.centre().getX(), l.centre().getZ(), (byte) 2, true, true);
		MapItem.renderBiomePreviewMap(level, map);
		MapItemSavedData.addTargetDecoration(map, l.centre(), "+", MapDecorationTypes.RED_X);
		map.set(DataComponents.CUSTOM_NAME, Component.translatable("item.jaymoskingdoms.tinkerer_lab_chart"));
		return map;
	}

	/** Builds the tube whose first water block is {@code water} afresh (a broken one mended). */
	public static void tube(ServerLevel level, BlockPos water) {
		BlockPos base = water.below();
		BlockState quartz = Blocks.SMOOTH_QUARTZ.defaultBlockState(), lantern = Blocks.SEA_LANTERN.defaultBlockState();
		BlockState iron = Blocks.IRON_BLOCK.defaultBlockState(), glass = glass();
		for (int dx = -1; dx <= 1; dx++) {
			for (int dz = -1; dz <= 1; dz++) {
				boolean middle = dx == 0 && dz == 0, corner = dx != 0 && dz != 0;
				set(level, base.offset(dx, 0, dz), middle ? Blocks.SOUL_SAND.defaultBlockState() : corner ? lantern : quartz);
				for (int y = 0; y < 3; y++) {
					set(level, water.offset(dx, y, dz), middle ? Blocks.WATER.defaultBlockState() : glass);
				}
				set(level, water.offset(dx, 3, dz), iron);
				if (corner) {
					for (int y = 4; y < HIGH; y++) {
						set(level, water.offset(dx, y, dz), Blocks.IRON_CHAIN.defaultBlockState());
					}
				}
			}
		}
		set(level, water.above(4), Blocks.LIGHTNING_ROD.waxed().unaffected().defaultBlockState());
	}

	/**
	 * A legendary Warrior-born for one of the tubes (Andy: "legendary super warrior born inside"): an MCA villager of the
	 * Warrior-born, tail wrapped, tagged {@code tag} and {@link #LEGENDARY_TAG}, a head taller and harder than most; null
	 * without MCA. Jaymo's Powers holds them asleep, and gives them the Z Fighter's gift when they're let out.
	 */
	public static net.minecraft.world.entity.@Nullable LivingEntity warriorBorn(ServerLevel level, net.minecraft.world.phys.Vec3 at, float yaw,
		boolean female, String tag) {
		if (!McaCompat.LOADED) {
			return null;
		}
		net.minecraft.world.entity.PathfinderMob v = McaBridge.sleeper(level, at, yaw, female, tag);
		if (v == null) {
			return null;
		}
		VillagerHeritage.born(v, Heritage.Kind.WARRIORBORN, VillagerHeritage.TAIL_WRAPPED);
		v.addTag(LEGENDARY_TAG);
		var health = v.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH);
		if (health != null) {
			health.setBaseValue(LEGENDARY_HEALTH);
			v.setHealth(v.getMaxHealth());
		}
		var scale = v.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.SCALE);
		if (scale != null) {
			scale.setBaseValue(LEGENDARY_SCALE);
		}
		return v;
	}

	// ---- the cutting -----------------------------------------------------------------------------------------------

	private static @Nullable Lab lab(MinecraftServer server) {
		return server.overworld().getAttached(LAB);
	}

	private static BlockState glass() {
		return Blocks.STAINED_GLASS.pick(DyeColor.LIME).defaultBlockState();
	}

	/**
	 * Finds the Toxic Caves nearest the world's middle and cuts the lab there (once a world). The search samples about a
	 * million biome points, 10 s and more on the Deck (it froze the server, 2026-12-09), so it runs on a background thread:
	 * it only reads the biome noise and the world's height limits, as world generation does on its own threads. The
	 * answer comes back to the server thread, and "none here" is kept too ({@code Lab(false, ...)}), so a world without
	 * Toxic Caves isn't searched again after every restart.
	 */
	private static void build(ServerLevel level) {
		if (lab(level.getServer()) != null) {
			return;
		}
		searched = true;
		MinecraftServer server = level.getServer();
		CompletableFuture.supplyAsync(() -> level.findClosestBiome3d(b -> b.is(ToxicCaves.TOXIC_CAVES), new BlockPos(0, 0, 0), SEARCH,
				STEP_ACROSS, STEP_UP), Util.backgroundExecutor())
			.whenComplete((found, error) -> server.execute(() -> found(server, found, error)));
	}

	/** On the server thread: cut the lab where the search found the caves, or keep that there are none. */
	private static void found(MinecraftServer server, @Nullable Pair<BlockPos, Holder<Biome>> found, @Nullable Throwable error) {
		if (!server.isSameThread() || !server.isRunning()) {
			// the server stopped while the search ran (execute then runs it here, on the search's thread): drop it, the
			// next start searches again
			return;
		}
		ServerLevel level = server.overworld();
		if (error != null) {
			// (not kept: the next start tries again)
			JaymosKingdoms.LOGGER.warn("Couldn't look for the Toxic Caves for the Tinkerer's lab", error);
			return;
		}
		if (lab(server) != null) {
			return;
		}
		if (found == null) {
			level.setAttached(LAB, new Lab(false, BlockPos.ZERO));
			JaymosKingdoms.LOGGER.info("No Toxic Caves within {} blocks of the middle: the Tinkerer has no lab in this world", SEARCH);
			return;
		}
		BlockPos at = found.getFirst();
		// (well under the ground: the caves' own heights, else a good way down)
		int surface = level.getHeight(Heightmap.Types.WORLD_SURFACE, at.getX(), at.getZ());
		int y = Math.min(at.getY(), surface - HIGH - 12);
		y = Math.max(y, level.getMinY() + 8);
		BlockPos centre = new BlockPos(at.getX(), y, at.getZ());
		cut(level, centre);
		level.setAttached(LAB, new Lab(true, centre));
		JaymosKingdoms.LOGGER.info("The Tinkerer's lab is cut at {}", centre.toShortString());
	}

	private static void cut(ServerLevel level, BlockPos c) {
		BlockState air = Blocks.AIR.defaultBlockState(), wall = Blocks.POLISHED_DEEPSLATE.defaultBlockState();
		BlockState iron = Blocks.IRON_BLOCK.defaultBlockState(), floor = Blocks.SMOOTH_QUARTZ.defaultBlockState();
		BlockState rim = Blocks.POLISHED_DEEPSLATE.defaultBlockState(), ceiling = Blocks.SMOOTH_STONE.defaultBlockState();
		for (int x = -HALF_X; x <= HALF_X; x++) {
			for (int z = -HALF_Z; z <= HALF_Z; z++) {
				boolean edgeX = Math.abs(x) == HALF_X, edgeZ = Math.abs(z) == HALF_Z;
				boolean pillar = (edgeX || edgeZ) && (x % 5 == 0 && edgeZ || z % 4 == 0 && edgeX || edgeX && edgeZ);
				for (int y = 0; y <= HIGH + 1; y++) {
					BlockState s;
					if (y == 0) {
						s = edgeX || edgeZ || Math.abs(x) == HALF_X - 1 || Math.abs(z) == HALF_Z - 1 ? rim : floor;
					} else if (y == HIGH + 1) {
						s = (x == -6 || x == 0 || x == 6) && (z == -2 || z == 2) ? Blocks.SEA_LANTERN.defaultBlockState() : ceiling;
					} else if (edgeX || edgeZ) {
						s = pillar ? iron : wall;
					} else {
						s = air;
					}
					set(level, c.offset(x, y, z), s);
				}
			}
		}
		// a doorway and a tunnel out of each wall
		door(level, c, 1, 0);
		door(level, c, -1, 0);
		door(level, c, 0, 1);
		door(level, c, 0, -1);
		for (int[] t : TUBES) {
			tube(level, c.offset(t[0], 1, t[1]));
		}
		// his bench, the Forge, and the odds and ends of the work
		swap(level, c.offset(POST).offset(-1, 0, 0), FUTURE_WORKBENCH, Blocks.CRAFTING_TABLE.defaultBlockState());
		swap(level, c.offset(3, 1, 0), RIG_FORGE, Blocks.SMITHING_TABLE.defaultBlockState());
		set(level, c.offset(0, 1, -1), Blocks.LECTERN.defaultBlockState());
		set(level, c.offset(-9, 1, -7), Blocks.BARREL.defaultBlockState());
		set(level, c.offset(9, 1, -7), Blocks.BARREL.defaultBlockState());
		set(level, c.offset(-9, 1, 7), Blocks.BREWING_STAND.defaultBlockState());
		set(level, c.offset(9, 1, 7), Blocks.BLAST_FURNACE.defaultBlockState());
		set(level, c.offset(9, 1, 0), Blocks.ANVIL.defaultBlockState());
		// Symbiote containment benches: Incubators wired by glass transfer cables into Containment Tanks + stasis tubes
		swapFacing(level, c.offset(6, 1, -3), SYMBIOTE_INCUBATOR, net.minecraft.core.Direction.WEST, Blocks.GLASS.defaultBlockState());
		swapFacing(level, c.offset(7, 1, -3), SYMBIOTE_TRANSFER_CABLE, net.minecraft.core.Direction.EAST, Blocks.IRON_BARS.defaultBlockState());
		swapFacing(level, c.offset(8, 1, -3), SYMBIOTE_CONTAINMENT_TANK, net.minecraft.core.Direction.WEST, Blocks.GLASS.defaultBlockState());
		stockTank(level, c.offset(8, 1, -3), 0);
		swapFacing(level, c.offset(6, 1, 3), SYMBIOTE_INCUBATOR, net.minecraft.core.Direction.WEST, Blocks.GLASS.defaultBlockState());
		swapFacing(level, c.offset(7, 1, 3), SYMBIOTE_TRANSFER_CABLE, net.minecraft.core.Direction.EAST, Blocks.IRON_BARS.defaultBlockState());
		swapFacing(level, c.offset(8, 1, 3), SYMBIOTE_CONTAINMENT_TANK, net.minecraft.core.Direction.WEST, Blocks.GLASS.defaultBlockState());
		deadNeons(level, c);
	}

	/** Where his nanite light panels hang under the ceiling (x, z from the hall's middle), clear of the sea lanterns and hoses. */
	static final int[][] NEONS = {{-8, -5}, {-3, -5}, {3, -5}, {8, -5}, {-8, 0}, {-3, 0}, {3, 0}, {8, 0}, {-8, 5}, {-3, 5}, {3, 5}, {8, 5}};

	/**
	 * (Andy's pick Q10, Nanotech Body) Strips of his nanite light panels on the ceiling, wired up badly: they stutter, buzz and
	 * half work, like dead neons (Powers' {@code GlowNanitesBlock}, faulty). Without Jaymo's Powers there are none.
	 */
	private static void deadNeons(ServerLevel level, BlockPos c) {
		net.minecraft.world.level.block.Block panel = net.minecraft.core.registries.BuiltInRegistries.BLOCK
			.getOptional(net.minecraft.resources.Identifier.fromNamespaceAndPath("jaymosnanites", "glow_nanites")).orElse(null);
		if (panel == null) {
			return;
		}
		for (int[] n : NEONS) {
			BlockPos at = c.offset(n[0], HIGH, n[1]);
			if (!level.getBlockState(at).isAir()) {
				continue;
			}
			BlockState state = panel.defaultBlockState();
			for (net.minecraft.world.level.block.state.properties.Property<?> p : state.getProperties()) {
				if (p.getName().equals("up") || p.getName().equals("faulty")) {
					state = state.setValue((net.minecraft.world.level.block.state.properties.BooleanProperty) p, true);
				}
			}
			set(level, at, state);
		}
	}

	/** A doorway in the wall facing (dx, dz), three wide and three high, and a tunnel {@link #TUNNEL} long out of it. */
	private static void door(ServerLevel level, BlockPos c, int dx, int dz) {
		int reach = dx != 0 ? HALF_X : HALF_Z;
		BlockState air = Blocks.AIR.defaultBlockState(), floor = Blocks.COBBLED_DEEPSLATE.defaultBlockState();
		for (int out = reach; out <= reach + TUNNEL; out++) {
			for (int side = -DOOR_HALF; side <= DOOR_HALF; side++) {
				BlockPos foot = c.offset(dx != 0 ? dx * out : side, 0, dz != 0 ? dz * out : side);
				for (int y = 1; y <= 3; y++) {
					set(level, foot.above(y), air);
				}
				if (out > reach && (level.getBlockState(foot).isAir() || !level.getFluidState(foot).isEmpty())) {
					set(level, foot, floor);
				}
			}
		}
	}

	private static void swap(ServerLevel level, BlockPos pos, Identifier block, BlockState otherwise) {
		Block b = BuiltInRegistries.BLOCK.getOptional(block).orElse(null);
		set(level, pos, b != null && b != Blocks.AIR ? b.defaultBlockState() : otherwise);
	}

	private static void swapFacing(ServerLevel level, BlockPos pos, Identifier block, net.minecraft.core.Direction dir, BlockState otherwise) {
		Block b = BuiltInRegistries.BLOCK.getOptional(block).orElse(null);
		if (b != null && b != Blocks.AIR) {
			BlockState s = b.defaultBlockState();
			if (s.hasProperty(net.minecraft.world.level.block.HorizontalDirectionalBlock.FACING)) {
				s = s.setValue(net.minecraft.world.level.block.HorizontalDirectionalBlock.FACING, dir);
			}
			set(level, pos, s);
		} else {
			set(level, pos, otherwise);
		}
	}

	private static void stockTank(ServerLevel level, BlockPos pos, int strainId) {
		net.minecraft.world.level.block.entity.BlockEntity be = level.getBlockEntity(pos);
		if (be == null) {
			return;
		}
		try {
			Class<?> lab = Class.forName("com.jaymospowers.power.web.WebSymbioteLab");
			lab.getMethod("stockSample", net.minecraft.world.level.block.entity.BlockEntity.class, int.class).invoke(null, be, strainId);
		} catch (ReflectiveOperationException ignored) {
			// Powers not loaded
		}
	}

	private static void set(ServerLevel level, BlockPos pos, BlockState state) {
		level.setBlock(pos, state, Block.UPDATE_CLIENTS);
	}
}

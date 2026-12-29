package com.jaymospowers.power.web;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.power.web.reef.ReefBlocks;
import com.jaymospowers.power.web.reef.ReefLand;
import com.jaymospowers.power.zfighter.ZFighterSpace;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * The Black Reef (Black Panther port, row B7: after the Black Panther Mod's Klyntar, CC0 1.0, {@code licenses/black-panther-mod/};
 * its land's shape, the bone block's and blade's pictures, the drake's model and the rebreather's picture are ported, the rest is
 * ours): the black symbiote's own world, a place on the pod's star map ({@link ZFighterSpace#REEF}), alone in a galaxy with no star
 * (it ate it; Andy, 2026-12-29), reached through the Hollow ({@code zfighter.hollow.Hollow}), and with no air ({@code Breath.AIRLESS}).
 * <ul>
 * <li><b>The land</b> ({@code reef.ReefShape}, {@code reef.ReefLand}): its own, made whole by our own generator: hide and living stone,
 * the Throats, the bones, the pools, and the star burning in its belly. It eats what's put down on it ({@code reef.ReefHunger}), and
 * it's dark but for its heart's beat ({@link ReefHeart}, {@code reef.ReefSky}).</li>
 * <li><b>Its chart</b>: nobody reads it off a chart. A player near a hive's red one when it is beaten ({@link #chartAround}) finds
 * the Reef on the star map from then on ({@link #CHARTED}, kept through death), and the Hollow lets them through to it.</li>
 * <li><b>The throne</b>: in the belly, facing the star, put up the first time anybody comes near it; the
 * {@link ReefKing} rises on it when a player comes within {@link #RISE_RANGE}, and again {@link #KING_REST} after it is beaten.</li>
 * <li><b>Its drakes</b> ({@link ReefDrake}): up to {@link #DRAKES} near each player on the Reef.</li>
 * <li>Its things: the bone block, the drakes' scales (the rebreather is made with them: {@code Breath.REBREATHER}) and the
 * living blade ({@link LivingBlade}).</li>
 * </ul>
 */
public final class ReefWorld {
	// ---- tuning ----
	/** The throne goes up when a player comes this near where it stands (blocks). */
	static final double THRONE_NEAR = 130.0;
	/** The King rises when a player comes this near its throne (blocks), and again this long after it is beaten (ticks: seven days). */
	static final double RISE_RANGE = 24.0;
	static final long KING_REST = 168_000L;
	/** Drakes near each player on the Reef at most, within this (blocks); one is looked for this often (ticks), this far off and this high. */
	static final int DRAKES = 2;
	static final double DRAKE_NEAR = 96.0;
	static final int DRAKE_EVERY = 400;
	static final double DRAKE_AWAY_MIN = 40.0, DRAKE_AWAY_MAX = 56.0, DRAKE_HIGH = 20.0;
	/** Players this near a hive's red one when it is beaten find the Reef on their star map (blocks). */
	static final double CHART_RANGE = 64.0;

	/** On a player: the Reef is on their star map. */
	public static final AttachmentType<Boolean> CHARTED = AttachmentRegistry.create(JaymosPowers.id("black_reef_charted"),
		b -> b.persistent(Codec.BOOL).copyOnDeath());
	/** On the Reef: where the throne's seat is, and when its King may rise again (game time). */
	public static final AttachmentType<BlockPos> THRONE = AttachmentRegistry.create(JaymosPowers.id("black_reef_throne"),
		b -> b.persistent(BlockPos.CODEC));
	public static final AttachmentType<Long> KING_BACK = AttachmentRegistry.create(JaymosPowers.id("black_reef_king_back"),
		b -> b.persistent(Codec.LONG));

	public static Block BONE;
	public static Item SCALE, LIVING_BLADE;
	public static EntityType<ReefDrake> DRAKE;
	public static EntityType<Xenophage> XENOPHAGE;

	private ReefWorld() {
	}

	static void register() {
		ResourceKey<Block> boneKey = ResourceKey.create(Registries.BLOCK, JaymosPowers.id("reef_bone"));
		BONE = Registry.register(BuiltInRegistries.BLOCK, boneKey, new RotatedPillarBlock(BlockBehaviour.Properties.of().mapColor(MapColor.TERRACOTTA_WHITE)
			.strength(2.0F, 6.0F).requiresCorrectToolForDrops().sound(SoundType.BONE_BLOCK).setId(boneKey)));
		ResourceKey<Item> boneItem = ResourceKey.create(Registries.ITEM, JaymosPowers.id("reef_bone"));
		Registry.register(BuiltInRegistries.ITEM, boneItem, new BlockItem(BONE, new Item.Properties().setId(boneItem).useBlockDescriptionPrefix()));
		ResourceKey<Item> scaleKey = ResourceKey.create(Registries.ITEM, JaymosPowers.id("reef_drake_scale"));
		SCALE = Registry.register(BuiltInRegistries.ITEM, scaleKey, new Item(new Item.Properties().setId(scaleKey)));
		LIVING_BLADE = LivingBlade.register();
		ResourceKey<EntityType<?>> drakeKey = ResourceKey.create(Registries.ENTITY_TYPE, JaymosPowers.id("reef_drake"));
		DRAKE = Registry.register(BuiltInRegistries.ENTITY_TYPE, drakeKey, EntityType.Builder.<ReefDrake>of(ReefDrake::new, MobCategory.MONSTER)
			.sized(3.0F, 2.0F).eyeHeight(1.4F).clientTrackingRange(12).build(drakeKey));
		FabricDefaultAttributeRegistry.register(DRAKE, ReefDrake.createAttributes());
		ResourceKey<EntityType<?>> xenoKey = ResourceKey.create(Registries.ENTITY_TYPE, JaymosPowers.id("xenophage"));
		XENOPHAGE = Registry.register(BuiltInRegistries.ENTITY_TYPE, xenoKey, EntityType.Builder.<Xenophage>of(Xenophage::new, MobCategory.MONSTER)
			.sized(1.4F, 2.6F).eyeHeight(2.2F).clientTrackingRange(10).build(xenoKey));
		FabricDefaultAttributeRegistry.register(XENOPHAGE, Xenophage.createAttributes());
		ReefBlocks.register();
		Registry.register(BuiltInRegistries.FEATURE_TYPE, JaymosPowers.id("reef_bones"), Bones.CODEC);
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.NATURAL_BLOCKS).register(output -> output.accept(BONE));
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.INGREDIENTS).register(output -> output.accept(SCALE));
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.COMBAT).register(output -> output.accept(LIVING_BLADE));
		ReefKing.register();
		ServerTickEvents.END_SERVER_TICK.register(ReefWorld::tick);
	}

	/** Whether {@code level} is the Reef. */
	public static boolean is(Level level) {
		return level.dimension() == ZFighterSpace.DESTS[ZFighterSpace.REEF].level();
	}

	/** Whether the Reef takes {@code entity} for its own: what lives on it, its King, and whoever wears the black. */
	public static boolean belongs(Entity entity) {
		return entity instanceof ReefDrake || entity instanceof Xenophage || entity instanceof LivingEntity body && ReefKing.is(body)
			|| entity instanceof Player player && WebSymbiote.isBonded(player) && WebSymbioteStrains.of(player) == WebSymbioteStrain.BLACK;
	}

	// ---- its chart -------------------------------------------------------------------------------------------------

	public static boolean charted(ServerPlayer player) {
		return player.getAttachedOrElse(CHARTED, false);
	}

	/** Marks the Reef on {@code player}'s star map; true if it was new. */
	public static boolean chart(ServerPlayer player) {
		if (charted(player)) {
			return false;
		}
		player.setAttached(CHARTED, true);
		player.sendOverlayMessage(Component.translatable("message.jaymospowers.reef.charted").withStyle(ChatFormatting.DARK_PURPLE));
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.WARDEN_HEARTBEAT, SoundSource.PLAYERS, 1.0F, 0.6F);
		return true;
	}

	/** A hive's red one is beaten at {@code at}: everyone near finds the Reef on their star map. */
	static void chartAround(ServerLevel level, Vec3 at) {
		for (ServerPlayer player : level.players()) {
			if (player.isAlive() && !player.isSpectator() && player.position().distanceToSqr(at) <= CHART_RANGE * CHART_RANGE) {
				chart(player);
			}
		}
	}

	// ---- the throne ------------------------------------------------------------------------------------------------

	/** The throne goes up on the belly's floor, facing the star, once. */
	private static void build(ServerLevel level) {
		BlockPos foot = ReefLand.seat();
		int x = foot.getX(), z = foot.getZ(), ground = foot.getY();
		level.getChunk(x >> 4, z >> 4);
		BlockState stone = WebHive.STONE.defaultBlockState();
		BlockState upright = BONE.defaultBlockState();
		BlockState across = BONE.defaultBlockState().setValue(RotatedPillarBlock.AXIS, Direction.Axis.X);
		// clear the air over it, then three steps of stone and bone
		for (int dx = -6; dx <= 6; dx++) {
			for (int dz = -6; dz <= 6; dz++) {
				for (int dy = 0; dy <= 12; dy++) {
					level.setBlock(new BlockPos(x + dx, ground + dy, z + dz), Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
				}
				for (int dy = -3; dy < 0; dy++) {
					level.setBlock(new BlockPos(x + dx, ground + dy, z + dz), stone, Block.UPDATE_CLIENTS);
				}
			}
		}
		for (int step = 0; step < 3; step++) {
			int r = 4 - step;
			for (int dx = -r; dx <= r; dx++) {
				for (int dz = -r; dz <= r; dz++) {
					level.setBlock(new BlockPos(x + dx, ground + step, z + dz), step == 2 ? upright : stone, Block.UPDATE_CLIENTS);
				}
			}
		}
		int seatY = ground + 3;
		// the seat: a bone chair with a tall back, and two great ribs arched over it
		level.setBlock(new BlockPos(x, seatY, z), upright, Block.UPDATE_CLIENTS);
		for (int dy = 0; dy <= 4; dy++) {
			level.setBlock(new BlockPos(x, seatY + dy, z - 1), upright, Block.UPDATE_CLIENTS);
		}
		level.setBlock(new BlockPos(x - 1, seatY + 1, z), across, Block.UPDATE_CLIENTS);
		level.setBlock(new BlockPos(x + 1, seatY + 1, z), across, Block.UPDATE_CLIENTS);
		for (int side = -1; side <= 1; side += 2) {
			for (int a = 0; a <= 12; a++) {
				double angle = Math.PI * a / 24.0;
				int bx = x + side * (int)Math.round(Math.cos(angle) * 4.0);
				int by = seatY + (int)Math.round(Math.sin(angle) * 8.0);
				level.setBlock(new BlockPos(bx, by, z - 1), upright, Block.UPDATE_CLIENTS);
			}
		}
		level.setBlock(new BlockPos(x - 3, seatY, z + 2), Blocks.SHROOMLIGHT.defaultBlockState(), Block.UPDATE_CLIENTS);
		level.setBlock(new BlockPos(x + 3, seatY, z + 2), Blocks.SHROOMLIGHT.defaultBlockState(), Block.UPDATE_CLIENTS);
		level.setAttached(THRONE, new BlockPos(x, seatY + 1, z + 1));
	}

	// ---- every tick ------------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		ServerLevel level = server.getLevel(ZFighterSpace.DESTS[ZFighterSpace.REEF].level());
		if (level == null || level.players().isEmpty()) {
			return;
		}
		long now = level.getGameTime();
		if (ReefHeart.beats(now) || ReefHeart.second(now)) {
			beat(level, ReefHeart.beats(now) ? 1.0F : 0.7F);
		}
		if (now % 20 == 0) {
			if (!level.hasAttached(THRONE)) {
				Vec3 seat = Vec3.atBottomCenterOf(ReefLand.seat());
				for (ServerPlayer player : level.players()) {
					if (player.position().distanceToSqr(seat) < THRONE_NEAR * THRONE_NEAR) {
						build(level);
						break;
					}
				}
			}
			rise(level, now);
		}
		if (now % DRAKE_EVERY == 0) {
			for (ServerPlayer player : level.players()) {
				if (player.isAlive() && !player.isSpectator() && !ReefLand.inside(level, player.position())) {
					drakes(level, player);
					xenophages(level, player);
				}
			}
		}
	}

	/** Its heart is heard, and felt a little the nearer the belly you are. */
	private static void beat(ServerLevel level, float loud) {
		for (ServerPlayer player : level.players()) {
			float near = (float) Math.clamp(1.0 - player.position().distanceTo(ReefLand.STAR) / 420.0, 0.0, 1.0);
			level.playSound(null, player.getX(), player.getY() - 6.0, player.getZ(), SoundEvents.WARDEN_HEARTBEAT, SoundSource.AMBIENT, loud * (0.7F + 1.3F * near), 0.5F);
			if (near > 0.45F) {
				com.jaymospowers.core.Shakes.send(player, 0.25F * near * loud, ReefLand.STAR);
			}
		}
	}

	/** The King rises on its throne once someone comes near, unless it is up already or still resting. */
	private static void rise(ServerLevel level, long now) {
		BlockPos throne = level.getAttached(THRONE);
		if (throne == null || now < level.getAttachedOrElse(KING_BACK, 0L) || ReefKing.up(level)) {
			return;
		}
		Vec3 seat = Vec3.atBottomCenterOf(throne);
		for (ServerPlayer player : level.players()) {
			if (player.isAlive() && !player.isSpectator() && !player.isCreative() && player.position().distanceToSqr(seat) <= RISE_RANGE * RISE_RANGE) {
				ReefKing.rise(level, throne);
				return;
			}
		}
	}

	/** The King is beaten: it rests before it rises again. */
	static void kingBeaten(ServerLevel level) {
		if (is(level)) {
			level.setAttached(KING_BACK, level.getGameTime() + KING_REST);
		}
	}

	/** Tops up the drakes round {@code player}. */
	private static void drakes(ServerLevel level, ServerPlayer player) {
		if (level.getEntitiesOfClass(ReefDrake.class, new AABB(player.blockPosition()).inflate(DRAKE_NEAR)).size() >= DRAKES) {
			return;
		}
		spawnDrake(level, player.position(), level.getRandom());
	}

	/** Keeps at most one Xenophage prowling the Reef ground near {@code player}. */
	private static void xenophages(ServerLevel level, ServerPlayer player) {
		if (level.getEntitiesOfClass(Xenophage.class, new AABB(player.blockPosition()).inflate(DRAKE_NEAR)).size() >= 1) {
			return;
		}
		RandomSource random = level.getRandom();
		double angle = random.nextDouble() * Math.PI * 2.0;
		double away = 32.0 + random.nextDouble() * 24.0;
		int x = (int)Math.floor(player.getX() + Math.cos(angle) * away);
		int z = (int)Math.floor(player.getZ() + Math.sin(angle) * away);
		if (level.getChunkSource().getChunkNow(x >> 4, z >> 4) == null) {
			return;
		}
		int ground = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
		if (ground <= level.getMinY() + 2) {
			return;
		}
		Xenophage xeno = XENOPHAGE.create(level, EntitySpawnReason.NATURAL);
		if (xeno != null) {
			xeno.snapTo(x + 0.5, ground, z + 0.5, random.nextFloat() * 360.0F, 0.0F);
			level.addFreshEntity(xeno);
		}
	}

	/** A drake comes in high over the land some way off {@code near}. */
	public static void spawnDrake(ServerLevel level, Vec3 near, RandomSource random) {
		double angle = random.nextDouble() * Math.PI * 2.0;
		double away = DRAKE_AWAY_MIN + random.nextDouble() * (DRAKE_AWAY_MAX - DRAKE_AWAY_MIN);
		int x = (int)Math.floor(near.x + Math.cos(angle) * away), z = (int)Math.floor(near.z + Math.sin(angle) * away);
		if (level.getChunkSource().getChunkNow(x >> 4, z >> 4) == null) {
			return;
		}
		int ground = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
		ReefDrake drake = DRAKE.create(level, EntitySpawnReason.NATURAL);
		if (drake == null) {
			return;
		}
		drake.snapTo(x + 0.5, Math.max(ground, (int)near.y) + DRAKE_HIGH, z + 0.5, random.nextFloat() * 360.0F, 0.0F);
		level.addFreshEntity(drake);
	}

	/** The test hook's drake: right where it is asked for. */
	public static void spawnDrakeAt(ServerLevel level, Vec3 at) {
		ReefDrake drake = DRAKE.create(level, EntitySpawnReason.COMMAND);
		if (drake != null) {
			drake.snapTo(at.x, at.y, at.z, 0.0F, 0.0F);
			level.addFreshEntity(drake);
			MagicFx.blast(level, at, 1.5F, ReefKing.BONE_WHITE);
		}
	}

	// ---- the bones grown on it -------------------------------------------------------------------------------------

	/**
	 * The Reef's ribcages and spires (worldgen/placed_feature/reef_bones.json), after the Black Panther Mod's ribcage and spire
	 * features (CC0): a chunk grows a ribcage {@link #RIBCAGE_ONE_IN}, a spire {@link #SPIRE_ONE_IN}. Each keeps within
	 * {@link #REACH} of the chunk's middle, so it never writes past what is being made.
	 */
	public record Bones() implements Feature {
		public static final MapCodec<Bones> CODEC = MapCodec.unit(Bones::new);
		/** How often a chunk grows each (one in this many), and how far from the chunk's middle anything is set (blocks). */
		static final int RIBCAGE_ONE_IN = 7, SPIRE_ONE_IN = 9, REACH = 8;
		/** A ribcage's spine length, its ribs' reach out and up, the gap between ribs; a spire's height and base. */
		static final int SPINE_MIN = 8, SPINE_MAX = 14, RIB_OUT = 5, RIB_UP = 7, RIB_GAP = 2;
		static final int SPIRE_MIN = 10, SPIRE_MAX = 22, SPIRE_BASE = 3;

		@Override
		public MapCodec<Bones> codec() {
			return CODEC;
		}

		@Override
		public boolean place(WorldGenLevel level, ChunkGenerator generator, RandomSource random, BlockPos origin) {
			int cx = (origin.getX() & ~15) + 8, cz = (origin.getZ() & ~15) + 8;
			boolean placed = false;
			if (random.nextInt(RIBCAGE_ONE_IN) == 0) {
				placed |= ribcage(level, random, cx + random.nextInt(5) - 2, cz + random.nextInt(5) - 2);
			} else if (random.nextInt(SPIRE_ONE_IN) == 0) {
				placed |= spire(level, random, cx + random.nextInt(9) - 4, cz + random.nextInt(9) - 4);
			}
			return placed;
		}

		private static int ground(WorldGenLevel level, int x, int z) {
			return level.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x, z);
		}

		/** A spine laid along the ground with ribs arching up off both sides of it. */
		private static boolean ribcage(WorldGenLevel level, RandomSource random, int x, int z) {
			boolean alongX = random.nextBoolean();
			int length = SPINE_MIN + random.nextInt(SPINE_MAX - SPINE_MIN + 1);
			int y = ground(level, x, z);
			if (y <= level.getMinY() + 4) {
				return false;
			}
			BlockState spine = BONE.defaultBlockState().setValue(RotatedPillarBlock.AXIS, alongX ? Direction.Axis.X : Direction.Axis.Z);
			BlockState rib = BONE.defaultBlockState();
			for (int i = -length / 2; i <= length / 2; i++) {
				int sx = alongX ? x + i : x, sz = alongX ? z : z + i;
				level.setBlock(new BlockPos(sx, y, sz), spine, Block.UPDATE_CLIENTS);
				if (Math.floorMod(i, RIB_GAP) != 0 || Math.abs(i) > length / 2 - 1) {
					continue;
				}
				// the ribs shrink towards the ends
				double size = 1.0 - Math.abs(i) / (double)(length / 2 + 2);
				for (int side = -1; side <= 1; side += 2) {
					// out and up from the spine, curling back in at the top (a beast lying on its back)
					for (int a = 1; a <= 14; a++) {
						double t = Math.PI * 0.8 * a / 14.0;
						int out = (int)Math.round(Math.sin(t) * RIB_OUT * size);
						int up = (int)Math.round((1.0 - Math.cos(t)) * 0.5 * RIB_UP * size);
						int bx = alongX ? sx : sx + side * out, bz = alongX ? sz + side * out : sz;
						level.setBlock(new BlockPos(bx, y + up, bz), rib, Block.UPDATE_CLIENTS);
					}
				}
			}
			return true;
		}

		/** A tapering spire of living stone, bone at its tip. */
		private static boolean spire(WorldGenLevel level, RandomSource random, int x, int z) {
			int height = SPIRE_MIN + random.nextInt(SPIRE_MAX - SPIRE_MIN + 1);
			int y = ground(level, x, z) - 1;
			if (y <= level.getMinY() + 4) {
				return false;
			}
			BlockState stone = WebHive.STONE.defaultBlockState();
			BlockState bone = BONE.defaultBlockState();
			double lean = (random.nextDouble() - 0.5) * 0.3, leanZ = (random.nextDouble() - 0.5) * 0.3;
			for (int dy = 0; dy < height; dy++) {
				double left = 1.0 - dy / (double)height;
				double r = SPIRE_BASE * left;
				int ox = (int)Math.round(lean * dy), oz = (int)Math.round(leanZ * dy);
				int ri = (int)Math.ceil(r);
				for (int dx = -ri; dx <= ri; dx++) {
					for (int dz = -ri; dz <= ri; dz++) {
						if (dx * dx + dz * dz <= r * r + 0.5 && Math.abs(ox + dx) <= REACH && Math.abs(oz + dz) <= REACH) {
							level.setBlock(new BlockPos(x + ox + dx, y + dy, z + oz + dz), dy > height * 0.75 ? bone : stone, Block.UPDATE_CLIENTS);
						}
					}
				}
			}
			return true;
		}
	}
}

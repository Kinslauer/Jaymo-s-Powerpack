package com.jaymospowers.power.zfighter;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.compat.Stacked;
import com.jaymospowers.core.fx.MagicFx;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * The hellfire waste and the demon lord's throne (Black Panther port, rows C9 and D4): no new world, a region and a structure
 * in the Abyss, the deepest of the demons' country ({@link ZFighterDemonRealm}).
 * <ul>
 * <li><b>The waste</b>: one in some cells of {@link #CELL} blocks whose spot lies in the Abyss, built the first time a player
 * comes within {@link #BUILD_NEAR}: a round floor of blackstone, basalt and magma {@link #WASTE_RADIUS} across, cleared of
 * headroom, ringed by basalt spires with soul fire on top; a polished-blackstone dais with the throne on it at the middle.</li>
 * <li><b>The lord</b> ({@link DemonLord}, the Master of the Abyss) sits the throne whenever a player is within {@link #SEAT_NEAR},
 * none is there, and his return time has come. Put down, he sinks away and the throne stands empty for {@link #EMPTY_TICKS}.</li>
 * <li><b>Falling fire</b>: a player on the waste sees a mark on the floor near them every so often ({@link #AMBIENT_EVERY}),
 * and the fire falls on it {@link #METEOR_WARN} ticks later. In his second phase the lord calls it down on his foes.</li>
 * <li><b>Beaten</b> ({@link #BEATEN}): whoever hurt him when he went down keeps it, for the pacts that come after.</li>
 * </ul>
 */
public final class ZFighterDemonThrone {
	// ---- tuning ----
	/** One throne at most in a cell this wide, in this share of cells (whose spot is in the Abyss); built when a player is this near. */
	static final int CELL = 512;
	static final float THRONE_CHANCE = 0.6F;
	static final double BUILD_NEAR = 80.0;
	/** The waste floor's radius, the headroom cleared over it and how far it is propped up below. */
	static final int WASTE_RADIUS = 18;
	static final int HEADROOM = 10;
	static final int PROP_DEPTH = 10;
	/** The spires: how many round the edge, and their height. */
	static final int SPIRES = 7;
	static final int SPIRE_MIN = 6, SPIRE_MAX = 11;
	/** He is put on the throne when a player comes this near (blocks). */
	static final double SEAT_NEAR = 48.0;
	/** How long his throne stands empty after he goes down (ticks: a day). */
	static final long EMPTY_TICKS = 24000L;
	/** The falling fire: warned this many ticks ahead, falls from this high, bursts this big. */
	static final int METEOR_WARN = 30;
	static final double METEOR_FALL = 22.0;
	static final float METEOR_BURST = 2.2F, METEOR_MARK = 2.4F;
	/** A player on the waste gets a mark this often (ticks), this near and far (blocks) from where they stand. */
	static final int AMBIENT_EVERY = 160;
	static final double AMBIENT_MIN = 5.0, AMBIENT_MAX = 14.0;
	/** What he leaves: one nether star and this many netherite scraps, at most. */
	static final int SCRAP_MAX = 3;
	static final int HELLFIRE = 0xFF4A1A, EMBER = 0xFFB040;

	/** A throne: its seat (y 0 for a spot that had no floor, never retried), and the game time he may sit it again. */
	record Throne(BlockPos seat, long back) {
		static final Codec<Throne> CODEC = RecordCodecBuilder.create(i -> i.group(
			BlockPos.CODEC.fieldOf("seat").forGetter(Throne::seat),
			Codec.LONG.fieldOf("back").forGetter(Throne::back)).apply(i, Throne::new));
	}

	/** The thrones built in the Nether. Saved. */
	public static final AttachmentType<List<Throne>> THRONES = AttachmentRegistry.create(JaymosPowers.id("zfighter_demon_thrones"),
		builder -> builder.persistent(Throne.CODEC.listOf()));
	/** On a player: they hurt the Master of the Abyss when he went down. Saved, kept through death. */
	public static final AttachmentType<Boolean> BEATEN = AttachmentRegistry.create(JaymosPowers.id("zfighter_demon_lord_beaten"),
		builder -> builder.persistent(Codec.BOOL).copyOnDeath());

	public static EntityType<DemonLord> LORD;

	/** Fire on its way down: where, and the game time it lands. */
	private record Falling(ServerLevel level, Vec3 at, long lands) {
	}

	private static final List<Falling> FALLING = new ArrayList<>();

	private ZFighterDemonThrone() {
	}

	static void init() {
		ResourceKey<EntityType<?>> key = ResourceKey.create(Registries.ENTITY_TYPE, JaymosPowers.id("demon_lord"));
		LORD = Registry.register(BuiltInRegistries.ENTITY_TYPE, key,
			EntityType.Builder.<DemonLord>of(DemonLord::new, MobCategory.MONSTER)
				.sized(0.6F, 1.8F)
				.eyeHeight(1.62F)
				.clientTrackingRange(10)
				.fireImmune()
				.noLootTable()
				.build(key));
		FabricDefaultAttributeRegistry.register(LORD, DemonLord.createAttributes());
		ServerTickEvents.END_SERVER_TICK.register(ZFighterDemonThrone::tick);
		DemonLordPhases.init();
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> FALLING.clear());
	}

	/** Whether this player has beaten the Master of the Abyss. */
	public static boolean beaten(ServerPlayer player) {
		return player.getAttachedOrElse(BEATEN, false);
	}

	// ---------------------------------------------------------------- every tick

	private static void tick(MinecraftServer server) {
		long now = server.overworld().getGameTime();
		land(now);
		ServerLevel level = Stacked.level(server, Level.NETHER);
		if (level == null || now % 40 != 0) {
			return;
		}
		List<ServerPlayer> there = Stacked.players(server, Level.NETHER);
		if (there.isEmpty()) {
			return;
		}
		List<Throne> thrones = build(level, there);
		for (Throne throne : thrones) {
			if (throne.seat().getY() != 0 && throne.back() <= level.getGameTime()) {
				seat(level, throne);
			}
		}
		if (now % AMBIENT_EVERY == 0) {
			for (ServerPlayer player : there) {
				if (player.isAlive() && !player.isCreative() && !player.isSpectator() && onWaste(thrones, player.position())) {
					ambient(level, player);
				}
			}
		}
	}

	/** The throne a cell holds: its x and z, or null. Fixed by the cell alone. */
	static int[] throneAt(int cellX, int cellZ) {
		RandomSource random = RandomSource.create(cellX * 198491317L + cellZ * 6542989L + 0x7A3D11L);
		if (random.nextFloat() >= THRONE_CHANCE) {
			return null;
		}
		int margin = WASTE_RADIUS + 16;
		return new int[] {cellX * CELL + margin + random.nextInt(CELL - 2 * margin), cellZ * CELL + margin + random.nextInt(CELL - 2 * margin)};
	}

	/** Whether the waste round (x, z) lies wholly in the Abyss (its middle and four edge points). */
	private static boolean inAbyss(ServerLevel level, int x, int z) {
		int y = 64 + (level.dimension() == Level.NETHER ? 0 : Stacked.shift(level.getServer(), Level.NETHER));
		for (int[] at : new int[][] {{0, 0}, {WASTE_RADIUS, 0}, {-WASTE_RADIUS, 0}, {0, WASTE_RADIUS}, {0, -WASTE_RADIUS}}) {
			if (ZFighterDemonRealm.layerAt(level, new BlockPos(x + at[0], y, z + at[1])) != 2) {
				return false;
			}
		}
		return true;
	}

	/** Builds the wastes in the cells round each player who comes near. Returns every throne known. */
	private static List<Throne> build(ServerLevel level, List<ServerPlayer> there) {
		List<Throne> known = level.getAttachedOrElse(THRONES, List.of());
		List<Throne> thrones = known;
		for (ServerPlayer player : there) {
			int cx = Math.floorDiv(Mth.floor(player.getX()), CELL);
			int cz = Math.floorDiv(Mth.floor(player.getZ()), CELL);
			for (int dx = -1; dx <= 1; dx++) {
				for (int dz = -1; dz <= 1; dz++) {
					int[] spot = throneAt(cx + dx, cz + dz);
					if (spot == null) {
						continue;
					}
					int x = spot[0], z = spot[1];
					if (Math.hypot(player.getX() - x, player.getZ() - z) > BUILD_NEAR || has(thrones, x, z) || !inAbyss(level, x, z)) {
						continue;
					}
					int y = ZFighterDemonRealm.floorAt(level, x, z);
					if (thrones == known) {
						thrones = new ArrayList<>(known);
					}
					if (y < 0) {
						thrones.add(new Throne(new BlockPos(x, 0, z), 0L));
						continue;
					}
					waste(level, x, y, z);
					thrones.add(new Throne(new BlockPos(x, y + 2, z), 0L));
				}
			}
		}
		if (thrones != known) {
			level.setAttached(THRONES, thrones);
		}
		return thrones;
	}

	private static boolean has(List<Throne> thrones, int x, int z) {
		for (Throne throne : thrones) {
			if (throne.seat().getX() == x && throne.seat().getZ() == z) {
				return true;
			}
		}
		return false;
	}

	private static boolean onWaste(List<Throne> thrones, Vec3 at) {
		for (Throne throne : thrones) {
			BlockPos seat = throne.seat();
			if (seat.getY() != 0 && Math.abs(at.y - seat.getY()) < 24.0
				&& Math.hypot(at.x - seat.getX() - 0.5, at.z - seat.getZ() - 0.5) <= WASTE_RADIUS + 4) {
				return true;
			}
		}
		return false;
	}

	private static void set(ServerLevel level, int x, int y, int z, BlockState state) {
		level.setBlock(new BlockPos(x, y, z), state, Block.UPDATE_CLIENTS);
	}

	/**
	 * The waste at (x, z), standing at y: the round floor (blackstone, basalt, some magma), the headroom over it, the spires round
	 * its edge, and the dais (two steps of polished blackstone) with the throne on it facing south.
	 */
	private static void waste(ServerLevel level, int x, int y, int z) {
		RandomSource random = level.getRandom();
		for (int dx = -WASTE_RADIUS; dx <= WASTE_RADIUS; dx++) {
			for (int dz = -WASTE_RADIUS; dz <= WASTE_RADIUS; dz++) {
				if (dx * dx + dz * dz > WASTE_RADIUS * WASTE_RADIUS) {
					continue;
				}
				for (int down = 2; down <= PROP_DEPTH; down++) {
					BlockPos under = new BlockPos(x + dx, y - down, z + dz);
					BlockState below = level.getBlockState(under);
					if (below.isAir() || !below.getFluidState().isEmpty()) {
						level.setBlock(under, Blocks.BLACKSTONE.defaultBlockState(), Block.UPDATE_CLIENTS);
					} else {
						break;
					}
				}
				int roll = random.nextInt(10);
				set(level, x + dx, y - 1, z + dz, roll == 0 ? Blocks.MAGMA_BLOCK.defaultBlockState()
					: roll < 4 ? Blocks.BASALT.defaultBlockState() : roll < 6 ? Blocks.SMOOTH_BASALT.defaultBlockState() : Blocks.BLACKSTONE.defaultBlockState());
				for (int up = 0; up < HEADROOM; up++) {
					set(level, x + dx, y + up, z + dz, Blocks.AIR.defaultBlockState());
				}
			}
		}
		for (int i = 0; i < SPIRES; i++) {
			double angle = Math.PI * 2.0 * i / SPIRES + random.nextDouble() * 0.3;
			int sx = x + Mth.floor(Math.cos(angle) * (WASTE_RADIUS - 2));
			int sz = z + Mth.floor(Math.sin(angle) * (WASTE_RADIUS - 2));
			int height = SPIRE_MIN + random.nextInt(SPIRE_MAX - SPIRE_MIN + 1);
			for (int up = 0; up < height; up++) {
				set(level, sx, y + up, sz, up < height / 2 ? Blocks.BASALT.defaultBlockState() : Blocks.POLISHED_BASALT.defaultBlockState());
			}
			set(level, sx, y + height, sz, Blocks.SOUL_SOIL.defaultBlockState());
			set(level, sx, y + height + 1, sz, Blocks.SOUL_FIRE.defaultBlockState());
		}
		// the dais: a 7 by 7 step, a 5 by 5 step, the throne on top (its back to the north)
		for (int dx = -3; dx <= 3; dx++) {
			for (int dz = -3; dz <= 3; dz++) {
				set(level, x + dx, y, z + dz, Blocks.POLISHED_BLACKSTONE.defaultBlockState());
				if (Math.abs(dx) <= 2 && Math.abs(dz) <= 2) {
					set(level, x + dx, y + 1, z + dz, Blocks.POLISHED_BLACKSTONE_BRICKS.defaultBlockState());
				}
			}
		}
		set(level, x, y + 2, z, Blocks.POLISHED_BLACKSTONE_STAIRS.defaultBlockState().setValue(StairBlock.FACING, net.minecraft.core.Direction.NORTH));
		for (int up = 2; up <= 4; up++) {
			set(level, x, y + up, z - 1, Blocks.POLISHED_BLACKSTONE_BRICKS.defaultBlockState());
		}
		set(level, x - 1, y + 2, z, Blocks.POLISHED_BLACKSTONE_WALL.defaultBlockState());
		set(level, x + 1, y + 2, z, Blocks.POLISHED_BLACKSTONE_WALL.defaultBlockState());
		set(level, x, y + 5, z - 1, Blocks.GILDED_BLACKSTONE.defaultBlockState());
		for (int[] corner : new int[][] {{-3, -3}, {3, -3}, {-3, 3}, {3, 3}}) {
			set(level, x + corner[0], y + 1, z + corner[1], Blocks.CHISELED_POLISHED_BLACKSTONE.defaultBlockState());
			set(level, x + corner[0], y + 2, z + corner[1], Blocks.SOUL_LANTERN.defaultBlockState());
		}
	}

	/** Puts the lord on his throne if a player is near, its chunk is there, and he isn't about already. */
	private static void seat(ServerLevel level, Throne throne) {
		BlockPos seat = throne.seat();
		Vec3 at = new Vec3(seat.getX() + 0.5, seat.getY() + 0.5, seat.getZ() + 0.5);
		boolean near = false;
		for (ServerPlayer player : level.players()) {
			if (player.distanceToSqr(at) <= SEAT_NEAR * SEAT_NEAR) {
				near = true;
				break;
			}
		}
		if (!near || !com.jaymospowers.core.Loaded.made(level, seat)) {
			return;
		}
		AABB around = new AABB(seat).inflate(DemonLord.LEASH + 8.0);
		if (!level.getEntitiesOfClass(DemonLord.class, around, lord -> !lord.copy()).isEmpty()) {
			return;
		}
		DemonLord lord = LORD.create(level, EntitySpawnReason.STRUCTURE);
		if (lord == null) {
			return;
		}
		lord.seat(at, 0.0F);
		level.addFreshEntity(lord);
	}

	// ---------------------------------------------------------------- the falling fire

	/**
	 * Marks the floor at {@code at} and drops fire on it {@link #METEOR_WARN} ticks later: a burst that burns but breaks no
	 * blocks. {@code aimed}: called by the lord on a foe (a wider mark).
	 */
	static void meteor(ServerLevel level, Vec3 at, boolean aimed) {
		BlockPos.MutableBlockPos pos = BlockPos.containing(at).mutable();
		for (int i = 0; i < 8 && level.getBlockState(pos.below()).isAir(); i++) {
			pos.move(0, -1, 0);
		}
		Vec3 floor = new Vec3(at.x, pos.getY() + 0.05, at.z);
		float mark = aimed ? METEOR_MARK * 1.3F : METEOR_MARK;
		MagicFx.ring(level, floor, new Vec3(0.0, 1.0, 0.0), mark, HELLFIRE, METEOR_WARN);
		MagicFx.sigil(level, floor, mark * 0.6F, EMBER, METEOR_WARN);
		level.playSound(null, floor.x, floor.y, floor.z, SoundEvents.FIRECHARGE_USE, SoundSource.HOSTILE, 0.8F, 0.5F);
		FALLING.add(new Falling(level, floor, level.getServer().overworld().getGameTime() + METEOR_WARN));
	}

	private static void land(long now) {
		for (Iterator<Falling> it = FALLING.iterator(); it.hasNext(); ) {
			Falling fall = it.next();
			if (fall.lands() > now) {
				continue;
			}
			it.remove();
			ServerLevel level = fall.level();
			Vec3 at = fall.at();
			MagicFx.stroke(level, at.add(2.0, METEOR_FALL, -1.5), at, 0.6F, HELLFIRE);
			MagicFx.blast(level, at, METEOR_BURST * 1.4F, HELLFIRE);
			MagicFx.scorch(level, at, new Vec3(0.0, 1.0, 0.0), METEOR_BURST, HELLFIRE, 0x2A1A14, 200);
			level.explode(null, at.x, at.y + 0.2, at.z, METEOR_BURST, true, Level.ExplosionInteraction.NONE);
			// (Z Fighter beat sheet V4) and the spires round the waste flare
			ZFighterDemonBeats.flare(level, at);
		}
	}

	/** A mark near a player on the waste: never on them, somewhere they can step off. */
	private static void ambient(ServerLevel level, ServerPlayer player) {
		RandomSource random = level.getRandom();
		double angle = random.nextDouble() * Math.PI * 2.0;
		double far = AMBIENT_MIN + random.nextDouble() * (AMBIENT_MAX - AMBIENT_MIN);
		meteor(level, player.position().add(Math.cos(angle) * far, 1.0, Math.sin(angle) * far), false);
	}

	// ---------------------------------------------------------------- beaten

	/**
	 * He went down: everyone who hurt him has beaten him ({@link #BEATEN}), he leaves a nether star, some netherite scrap and his hellfire chains,
	 * and his throne stands empty for {@link #EMPTY_TICKS}.
	 */
	static void beaten(ServerLevel level, DemonLord lord) {
		if (lord.copy() || lord.throne == null) {
			return;
		}
		for (Map.Entry<UUID, Float> hurt : lord.hurtBy.entrySet()) {
			ServerPlayer player = level.getServer().getPlayerList().getPlayer(hurt.getKey());
			if (player != null && hurt.getValue() > 0.0F) {
				player.setAttached(BEATEN, true);
			}
		}
		lord.spawnAtLocation(level, new ItemStack(Items.NETHER_STAR));
		lord.spawnAtLocation(level, new ItemStack(Items.NETHERITE_SCRAP, 1 + level.getRandom().nextInt(SCRAP_MAX)));
		// and his chains (Black Panther r6: the hellfire chains, the pact's weapon)
		lord.spawnAtLocation(level, new ItemStack(com.jaymospowers.armory.Armory.HELLFIRE_CHAINS));
		level.playSound(null, lord.getX(), lord.getY(), lord.getZ(), SoundEvents.WITHER_DEATH, SoundSource.HOSTILE, 1.2F, 0.6F);
		left(level, lord);
	}

	/**
	 * His throne stands empty for {@link #EMPTY_TICKS}: he went down, or (Z Fighter beat sheet V5) his pact was taken and he
	 * sank away with no fight and no prize.
	 */
	static void left(ServerLevel level, DemonLord lord) {
		if (lord.copy() || lord.throne == null) {
			return;
		}
		List<Throne> thrones = new ArrayList<>(level.getAttachedOrElse(THRONES, List.of()));
		int nearest = -1;
		double best = Double.MAX_VALUE;
		for (int i = 0; i < thrones.size(); i++) {
			BlockPos seat = thrones.get(i).seat();
			double d = lord.throne.distanceToSqr(seat.getX() + 0.5, seat.getY() + 0.5, seat.getZ() + 0.5);
			if (d < best) {
				best = d;
				nearest = i;
			}
		}
		if (nearest >= 0 && best < 16.0) {
			thrones.set(nearest, new Throne(thrones.get(nearest).seat(), level.getGameTime() + EMPTY_TICKS));
			level.setAttached(THRONES, thrones);
		}
	}
}

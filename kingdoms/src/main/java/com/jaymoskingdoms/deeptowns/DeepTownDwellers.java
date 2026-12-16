package com.jaymoskingdoms.deeptowns;

import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.Loaded;
import com.jaymoskingdoms.Speech;
import com.jaymoskingdoms.beasts.Beasts;
import com.jaymoskingdoms.creatures.Digger;
import com.jaymoskingdoms.creatures.Warrens;
import com.jaymoskingdoms.oldage.DeepTombs;
import com.jaymoskingdoms.oldage.People;
import com.jaymoskingdoms.oldage.RuinFolk;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * (Andy's picks t6, t7, 2026-12-16) Who lives in the deep towns ({@link DeepTowns}), and the miners who talk of them.
 * The towns keep no monsters of their own (The Ancient Towns turns spawning off inside them), so ours are kept up round a
 * player in one, as the shafts' are ({@code mineshafts/ShaftDwellers}):
 * <ul>
 * <li><b>The deepslate town</b>: its dead, townsfolk and watchmen (zombies with their picks and axes, skeletons), in the
 * dark; and once, the first time a player walks in, the tomb under its middle with its ruler and guard asleep in it
 * ({@link DeepTombs}).</li>
 * <li><b>The dripstone town</b>: diggers, an elder now and then, and goblin scouts, who took it over.</li>
 * <li><b>The lush town</b>: the delvers' descendants, {@link #FOLK} of them, who come to its streets the first time a
 * player walks in and keep their stalls there like the old cities' keepers ({@link RuinFolk#settle}: their own tales,
 * maps to the next deep town). No monsters are kept up there.</li>
 * </ul>
 * And a miner a player passes close by (a settlement's, or one down a shaft) says once, to that player, that they broke
 * into old streets down there, if a deep town lies near ({@link DeepTowns#hint}); if the player goes, the town's film says
 * its name ({@code PlaceIntros#toldOf}).
 */
public final class DeepTownDwellers {
	// ---- tuning ----
	/** How often the players are looked at (ticks), and how often a town's dwellers are kept up round one. */
	static final int EVERY = 100, KEEP_EVERY = 300;
	/** At most this many foes about a player in a town; how far round counts (blocks). */
	static final int CAP = 5;
	static final double COUNT_RANGE = 32.0;
	/** How far from the player a dweller comes (blocks), and the block light the dead keep under. */
	static final int NEAR = 12, FAR = 26, LIGHT_BELOW = 8;
	/** How many descendants live in a lush town. */
	static final int FOLK = 3;
	/** The dead: the share that are skeletons (the watch), the chance a zombie carries an iron tool and wears a helm. */
	static final float SKELETON = 0.35F, IRON_TOOL = 0.4F, HELM = 0.3F;
	/** The dripstone town: the share of goblin scouts, and of diggers that are an elder (one about at a time). */
	static final float GOBLIN = 0.35F, ELDER = 0.08F;
	/** A miner tells a passing player of the old streets within this (blocks). */
	static final double MINER_RANGE = 6.0;

	/** On a level: the deep towns already peopled (their tomb dug, their descendants come), by start chunk. Saved. */
	static final AttachmentType<List<Long>> SETTLED = AttachmentRegistry.create(JaymosKingdoms.id("deep_towns_settled"),
		b -> b.persistent(Codec.LONG.listOf()));
	/** On a miner: the players they've told of the old streets (by UUID). Saved. */
	static final AttachmentType<List<String>> TOLD = AttachmentRegistry.create(JaymosKingdoms.id("deep_town_told"),
		b -> b.persistent(Codec.STRING.listOf()));

	private DeepTownDwellers() {
	}

	static void register() {
		ServerTickEvents.END_LEVEL_TICK.register(level -> {
			long now = level.getGameTime();
			if (now % EVERY != 0L || level.dimension() != Level.OVERWORLD || level.players().isEmpty()) {
				return;
			}
			boolean keep = now % KEEP_EVERY == 0L && level.getDifficulty() != Difficulty.PEACEFUL;
			for (ServerPlayer p : level.players()) {
				if (p.isSpectator()) {
					continue;
				}
				miners(level, p);
				StructureStart start = DeepTowns.at(level, p.blockPosition());
				DeepTowns.Kind kind = DeepTowns.kind(level, start);
				if (kind == null) {
					continue;
				}
				List<Long> settled = level.getAttachedOrElse(SETTLED, List.<Long>of());
				long key = start.getChunkPos().pack();
				if (!settled.contains(key) && settle(level, start, kind)) {
					List<Long> next = new ArrayList<>(settled);
					next.add(key);
					level.setAttached(SETTLED, next);
				}
				if (keep && kind != DeepTowns.Kind.LUSH) {
					keep(level, p, kind);
				}
			}
		});
	}

	// ---- the first time ----------------------------------------------------------------------------------------------

	/** Peoples the town the first time: false if its ground isn't all there yet (tried again next time). */
	private static boolean settle(ServerLevel level, StructureStart start, DeepTowns.Kind kind) {
		if (start.getPieces().isEmpty()) {
			return true;
		}
		return switch (kind) {
			case DEEPSLATE -> {
				BoundingBox middle = start.getPieces().get(0).getBoundingBox();
				if (!Loaded.made(level, new BlockPos(middle.minX(), 0, middle.minZ()), new BlockPos(middle.maxX(), 0, middle.maxZ()))) {
					yield false;
				}
				BlockPos mouth = mouth(level, middle);
				if (mouth == null) {
					// (no open floor in its middle: it keeps no tomb)
					yield true;
				}
				if (!DeepTombs.room(level, mouth)) {
					yield false;
				}
				DeepTombs.lay(level, mouth, People.ANVIL);
				JaymosKingdoms.LOGGER.debug("a deep town's tomb dug under {}", mouth);
				yield true;
			}
			case LUSH -> {
				RandomSource random = level.getRandom();
				List<StructurePiece> pieces = new ArrayList<>(start.getPieces());
				int come = 0;
				for (int tries = 0; tries < pieces.size() * 2 && come < FOLK; tries++) {
					BoundingBox box = pieces.get(random.nextInt(pieces.size())).getBoundingBox();
					if (!Loaded.made(level, new BlockPos(box.minX(), 0, box.minZ()), new BlockPos(box.maxX(), 0, box.maxZ()))) {
						continue;
					}
					BlockPos spot = floor(level, box, random);
					if (spot != null && RuinFolk.settle(level, Vec3.atBottomCenterOf(spot), People.ANVIL, spot, true) != null) {
						come++;
					}
				}
				yield come > 0;
			}
			case DRIPSTONE -> true;
		};
	}

	/**
	 * An open spot on the floor of the town's middle piece for the tomb's shaft: three blocks of room over it and solid
	 * floor round it, the nearest such to the middle; null if there's none.
	 */
	private static @Nullable BlockPos mouth(ServerLevel level, BoundingBox box) {
		BlockPos middle = box.getCenter();
		BlockPos best = null;
		double bestD = Double.MAX_VALUE;
		for (BlockPos at : BlockPos.betweenClosed(box.minX() + 2, box.minY() + 1, box.minZ() + 2, box.maxX() - 2, box.maxY() - 3, box.maxZ() - 2)) {
			double d = at.distSqr(middle);
			if (d >= bestD || !open(level, at) || !open(level, at.above()) || !open(level, at.above(2))) {
				continue;
			}
			boolean floor = true;
			for (int dx = -1; dx <= 1 && floor; dx++) {
				for (int dz = -1; dz <= 1 && floor; dz++) {
					floor = level.getBlockState(at.offset(dx, -1, dz)).isSolid() && open(level, at.offset(dx, 0, dz));
				}
			}
			if (floor) {
				best = at.immutable();
				bestD = d;
			}
		}
		return best;
	}

	/** Open floor in {@code start}'s pieces whose ground is made, the first (middle) piece first; null if none. */
	static @Nullable BlockPos floorIn(ServerLevel level, StructureStart start) {
		RandomSource random = level.getRandom();
		List<StructurePiece> pieces = start.getPieces();
		for (int i = 0; i < pieces.size() && i < 8; i++) {
			BoundingBox box = (i == 0 ? pieces.get(0) : pieces.get(random.nextInt(pieces.size()))).getBoundingBox();
			if (!Loaded.made(level, new BlockPos(box.minX(), 0, box.minZ()), new BlockPos(box.maxX(), 0, box.maxZ()))) {
				continue;
			}
			BlockPos spot = floor(level, box, random);
			if (spot != null) {
				return spot;
			}
		}
		return null;
	}

	/** A random open floor inside {@code box} (feet and head clear, footing under), or null. */
	private static @Nullable BlockPos floor(ServerLevel level, BoundingBox box, RandomSource random) {
		for (int tries = 0; tries < 24; tries++) {
			int x = box.minX() + random.nextInt(box.getXSpan()), z = box.minZ() + random.nextInt(box.getZSpan());
			for (int y = box.minY() + 1; y <= box.maxY() - 1; y++) {
				BlockPos at = new BlockPos(x, y, z);
				if (open(level, at) && open(level, at.above()) && level.getBlockState(at.below()).isSolid()) {
					return at;
				}
			}
		}
		return null;
	}

	private static boolean open(ServerLevel level, BlockPos at) {
		return level.getBlockState(at).getCollisionShape(level, at).isEmpty() && level.getFluidState(at).isEmpty();
	}

	// ---- kept up -------------------------------------------------------------------------------------------------------

	private static void keep(ServerLevel level, ServerPlayer p, DeepTowns.Kind kind) {
		RandomSource random = level.getRandom();
		if (level.getEntitiesOfClass(Mob.class, new AABB(p.blockPosition()).inflate(COUNT_RANGE), m -> m instanceof Enemy).size() >= CAP) {
			return;
		}
		BlockPos spot = spot(level, p.blockPosition(), random, kind == DeepTowns.Kind.DEEPSLATE);
		if (spot == null) {
			return;
		}
		if (kind == DeepTowns.Kind.DRIPSTONE) {
			if (random.nextFloat() >= GOBLIN) {
				boolean elder = level.getEntitiesOfClass(Digger.class, new AABB(spot).inflate(COUNT_RANGE), d -> d.isAlive() && d.kind() == Digger.ELDER).isEmpty()
					&& random.nextFloat() < ELDER;
				Warrens.digger(level, spot, spot, elder ? Digger.ELDER : random.nextInt(4) == 0 ? Digger.HAULER : Digger.COMMON, false);
				return;
			}
			spawn(level, Beasts.GOBLIN_SCOUT, spot, random);
			return;
		}
		// the deepslate town's dead
		Mob dead = spawn(level, random.nextFloat() < SKELETON ? EntityTypes.SKELETON : EntityTypes.ZOMBIE, spot, random);
		if (dead != null && dead.getType() == EntityTypes.ZOMBIE) {
			boolean iron = random.nextFloat() < IRON_TOOL;
			dead.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(random.nextBoolean()
				? (iron ? Items.IRON_PICKAXE : Items.STONE_PICKAXE) : (iron ? Items.IRON_AXE : Items.STONE_AXE)));
			if (random.nextFloat() < HELM) {
				dead.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
			}
		}
	}

	private static @Nullable Mob spawn(ServerLevel level, EntityType<? extends Mob> type, BlockPos spot, RandomSource random) {
		Mob mob = type.create(level, EntitySpawnReason.NATURAL);
		if (mob == null) {
			return null;
		}
		mob.snapTo(spot.getX() + 0.5, spot.getY(), spot.getZ() + 0.5, random.nextFloat() * 360.0F, 0.0F);
		mob.finalizeSpawn(level, level.getCurrentDifficultyAt(spot), EntitySpawnReason.NATURAL, null);
		level.addFreshEntityWithPassengers(mob);
		return mob;
	}

	/** A floor in the town {@link #NEAR} to {@link #FAR} from {@code from} (dark, for the dead), out of sight of the sky, or null. */
	private static @Nullable BlockPos spot(ServerLevel level, BlockPos from, RandomSource random, boolean dark) {
		for (int tries = 0; tries < 12; tries++) {
			double a = random.nextDouble() * Math.PI * 2.0, d = NEAR + random.nextDouble() * (FAR - NEAR);
			BlockPos column = from.offset((int) (Math.cos(a) * d), 0, (int) (Math.sin(a) * d));
			for (int dy = 4; dy >= -4; dy--) {
				BlockPos at = column.above(dy);
				if (Loaded.made(level, at) && open(level, at) && open(level, at.above()) && level.getBlockState(at.below()).isSolid()
					&& (!dark || level.getBrightness(LightLayer.BLOCK, at) < LIGHT_BELOW) && !level.canSeeSky(at) && DeepTowns.at(level, at).isValid()) {
					return at;
				}
			}
		}
		return null;
	}

	// ---- the miners' word ----------------------------------------------------------------------------------------------

	/** A miner close by {@code player} tells them once of the old streets they broke into, if a deep town lies near. */
	private static void miners(ServerLevel level, ServerPlayer player) {
		for (Villager v : level.getEntitiesOfClass(Villager.class, player.getBoundingBox().inflate(MINER_RANGE), DeepTowns::miner)) {
			List<String> told = v.getAttachedOrElse(TOLD, List.<String>of());
			String who = player.getUUID().toString();
			if (told.contains(who) || !v.hasLineOfSight(player)) {
				continue;
			}
			List<String> next = new ArrayList<>(told);
			next.add(who);
			v.setAttached(TOLD, next);
			BlockPos[] found = new BlockPos[1];
			Component said = DeepTowns.hint(level, v, found);
			if (said != null) {
				Speech.tell(level, v, player, said, Speech.GOLD);
				com.jaymoskingdoms.films.PlaceIntros.toldOf(player, found[0]);
			}
			return;
		}
	}
}

package com.jaymospowers.power.zfighter;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.Loaded;
import com.jaymospowers.power.chrono.future.FutureMachines;
import com.jaymospowers.power.chrono.future.FutureMech;
import com.mojang.serialization.Codec;
import it.unimi.dsi.fastutil.longs.LongSet;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureStart;

/**
 * Rustfall's factory (VarunaLLC's build, put down by Jaymo's Kingdoms as {@code jaymoskingdoms:rust_factory}). Andy's pick of
 * 2026-12-24: the Iron-Master's machines still run it, and it's a hard fight with the best salvage on the planet. The first time a
 * player comes near one, its machines are at their posts: {@link #HANDS} mechs of the smaller kind about its floors and yards, and
 * one big one, the foreman, near its middle. They're the pack's own mechs, tougher than those of the future's streets; they don't
 * wander off, and once they're broken nobody builds more. Only the foreman carries a bar.
 * <p>
 * Cost: every two seconds, for each player on Rustfall alone, the chunks within {@link #LOOK} are asked for a factory; once its
 * machines are out nothing more.
 */
public final class RustFactory {
	static final Identifier FACTORY = Identifier.fromNamespaceAndPath("jaymoskingdoms", "rust_factory");
	static final int EVERY = 40, LOOK = 6;
	public static final int HANDS = 8;
	static final double HAND_HEALTH = 160.0, FOREMAN_HEALTH = 440.0;
	/** Tries at a post for each machine, and how far apart they stand. */
	static final int TRIES = 240;
	static final double APART = 12.0;
	/** The factory's hands (no bar of their own). */
	public static final String HAND_TAG = FutureMech.QUIET_TAG;
	public static final String FOREMAN_TAG = "jaymospowers.factory_foreman";

	/** On Rustfall: the factories (by their start's chunk) whose machines are out. Saved. */
	static final AttachmentType<List<Long>> RUNNING = AttachmentRegistry.create(JaymosPowers.id("rust_factories"),
		builder -> builder.persistent(Codec.LONG.listOf()));

	private RustFactory() {
	}

	static void init() {
		ServerTickEvents.END_SERVER_TICK.register(RustFactory::tick);
	}

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % EVERY != 7) {
			return;
		}
		ServerLevel level = server.getLevel(ZFighterSpace.DESTS[ZFighterSpace.RUSTFALL].level());
		if (level == null || level.players().isEmpty()) {
			return;
		}
		Structure factory = level.registryAccess().lookupOrThrow(Registries.STRUCTURE).getOptional(FACTORY).orElse(null);
		if (factory == null) {
			return;
		}
		Set<Long> running = new HashSet<>(level.getAttachedOrElse(RUNNING, List.of()));
		for (ServerPlayer player : level.players()) {
			if (player.isSpectator()) {
				continue;
			}
			for (long at : near(level, player, factory)) {
				if (running.contains(at)) {
					continue;
				}
				LevelChunk chunk = level.getChunkSource().getChunkNow(ChunkPos.getX(at), ChunkPos.getZ(at));
				StructureStart start = chunk == null ? null : chunk.getStartForStructure(factory);
				if (start != null && start.isValid() && man(level, start.getBoundingBox())) {
					running.add(at);
					level.setAttached(RUNNING, List.copyOf(running));
				}
			}
		}
	}

	private static Set<Long> near(ServerLevel level, ServerPlayer player, Structure factory) {
		Set<Long> out = new HashSet<>();
		int px = player.getBlockX() >> 4, pz = player.getBlockZ() >> 4;
		for (int cx = px - LOOK; cx <= px + LOOK; cx++) {
			for (int cz = pz - LOOK; cz <= pz + LOOK; cz++) {
				LevelChunk chunk = level.getChunkSource().getChunkNow(cx, cz);
				LongSet starts = chunk == null ? null : chunk.getAllReferences().get(factory);
				if (starts != null) {
					out.addAll(starts);
				}
			}
		}
		return out;
	}

	/** The machines take their posts about {@code box}; false while part of it isn't loaded (looked at again). */
	public static boolean man(ServerLevel level, BoundingBox box) {
		if (!Loaded.made(level, box.minX(), box.minZ(), box.maxX(), box.maxZ()) || !level.isPositionEntityTicking(box.getCenter())) {
			return false;
		}
		List<BlockPos> posts = new ArrayList<>();
		BlockPos middle = box.getCenter();
		post(level, box, FutureMachines.MECH, middle, Math.max(8, Math.min(box.getXSpan(), box.getZSpan()) / 3), posts, true);
		for (int i = 0; i < HANDS; i++) {
			post(level, box, FutureMachines.ANDROID_MECH, middle, Math.max(box.getXSpan(), box.getZSpan()) / 2, posts, false);
		}
		JaymosPowers.LOGGER.info("The factory at {} has {} machines at their posts", middle, posts.size());
		return true;
	}

	private static void post(ServerLevel level, BoundingBox box, EntityType<FutureMech> type, BlockPos middle, int reach, List<BlockPos> posts, boolean foreman) {
		RandomSource random = level.getRandom();
		for (int i = 0; i < TRIES; i++) {
			int x = middle.getX() + random.nextInt(reach * 2 + 1) - reach, z = middle.getZ() + random.nextInt(reach * 2 + 1) - reach;
			if (x < box.minX() || x > box.maxX() || z < box.minZ() || z > box.maxZ()) {
				continue;
			}
			// (from a height somewhere in it down to the floor under that: halls and gangways as well as roofs and yards)
			BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos(x, box.minY() + random.nextInt(Math.max(1, box.getYSpan())), z);
			while (at.getY() > box.minY() && level.getBlockState(at.below()).isAir()) {
				at.move(Direction.DOWN);
			}
			BlockPos spot = at.immutable();
			if (!level.getBlockState(spot.below()).isFaceSturdy(level, spot.below(), Direction.UP) || !level.getFluidState(spot).isEmpty()
				|| posts.stream().anyMatch(p -> p.distSqr(spot) < APART * APART) || !level.noCollision(type.getSpawnAABB(x + 0.5, spot.getY(), z + 0.5))) {
				continue;
			}
			FutureMech mech = type.create(level, EntitySpawnReason.STRUCTURE);
			if (mech == null) {
				return;
			}
			mech.snapTo(x + 0.5, spot.getY(), z + 0.5, random.nextFloat() * 360.0F, 0.0F);
			mech.addTag(foreman ? FOREMAN_TAG : HAND_TAG);
			mech.setCustomName(Component.translatable("entity.jaymospowers.factory." + (foreman ? "foreman" : "hand")));
			mech.getAttribute(Attributes.MAX_HEALTH).setBaseValue(foreman ? FOREMAN_HEALTH : HAND_HEALTH);
			mech.setHealth(mech.getMaxHealth());
			mech.setPersistenceRequired();
			mech.setHomeTo(spot, foreman ? 24 : 16);
			level.addFreshEntity(mech);
			posts.add(spot);
			return;
		}
	}
}

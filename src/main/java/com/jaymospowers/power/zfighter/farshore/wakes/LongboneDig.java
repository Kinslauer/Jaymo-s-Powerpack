package com.jaymospowers.power.zfighter.farshore.wakes;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.compat.KingdomsCompat;
import com.jaymospowers.power.zfighter.farshore.ShoreLand;
import com.jaymospowers.power.zfighter.farshore.ShoreWorld;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Longbone wakes (docs/Longbone-Wakes-Plan.md; Andy, 2026-12-29: "the whole planet is involved with the cinematic"). Four people from home
 * ({@link LongboneCrew}) have come to drill into a world everyone takes for dead. Behind their camp is a hill that breathes. The first time
 * somebody starts the drill, or walks right up to that hill, the ground gives, the drill stops, and the hill opens ({@link LongboneEye}),
 * for everyone who's there. It happens once in a world; after that it opens for whoever comes near, and Lathe can take anyone back
 * through it.
 * <p>
 * The dig is part of the land ({@link ShoreLand}), laid as it's made ({@link #lay}). On a Longbone made before there was a dig, it's laid
 * the first time somebody's near enough for all of it to be loaded, but only if nobody has touched the ground there ({@link #late}).
 */
public final class LongboneDig {
	/** The camp's middle, its ground's top block, and the middle of the eye along the same line east. */
	public static final int X = 44, Z = -192, Y = 80, EYE_X = 84;
	/** How far from the line between camp and eye the ground is flat, and over how much more it comes back to what it was (blocks). */
	public static final int REACH = 23, EASES = 24;
	/** The middle of the drill. */
	static final BlockPos DRILL = new BlockPos(X + 18, Y + 1, Z - 8);
	/** The top of the drill: what's looked for to see whether the dig has been laid. */
	private static final BlockPos TOP = DRILL.above(13);
	/** (tools/gen_longbone_dig.py) The structure's middle and its ground, from its corner. */
	private static final int MIDDLE = 22, GROUND = 4;
	/** The middle of the scene, and which way it looks: east. */
	static final Vec3 STAGE = new Vec3(58.5, Y + 1.0, Z + 0.5);
	private static final float EAST = -90.0F;
	/** Who's there for it: everyone this near the stage (blocks). How near the eye somebody has to walk to wake it. */
	private static final double THERE = 72.0, TOUCHES = 11.0;
	/** How near somebody must be for it all to be about, and how far for it to go (blocks); for the dig to be laid late, how far they must be from it. */
	private static final double OUT = 110.0, GONE = 150.0, AWAY = 64.0;
	/** The scene's clock at which the ground gives: its dark moment (18) and {@code at_tick} 115 in story_scenes/longbone_wakes.json. Without a scene, this soon. */
	static final int GIVES = 133, GIVES_ALONE = 50;
	/** How many columns of ground are laid in a tick, when it's laid late. */
	private static final int COLUMNS = 48;

	/** On the Overworld: when it woke (the game's time); and whether the dig is known to be there (true), or can't be (false). */
	public static final AttachmentType<Long> WOKEN = AttachmentRegistry.create(JaymosPowers.id("longbone_woken"), b -> b.persistent(Codec.LONG));
	public static final AttachmentType<Boolean> LAID = AttachmentRegistry.create(JaymosPowers.id("longbone_dig_laid"), b -> b.persistent(Codec.BOOL));

	private static @Nullable LongboneEye eye;
	/** The columns still to be laid, when it's laid late. */
	private static @Nullable List<int[]> laying;

	private LongboneDig() {
	}

	public static void init() {
		LongboneSounds.init();
		LongboneEye.init();
		LongboneCrew.init();
		LongboneRun.init();
		LongboneShelter.init();
		LongboneSplinter.init();
		LongboneTurn.init();
		LongboneBook.init();
		ServerTickEvents.END_SERVER_TICK.register(LongboneDig::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			eye = null;
			laying = null;
			LongboneRun.stops();
			LongboneShelter.stops();
			LongboneSplinter.gone();
		});
	}

	// ---------------------------------------------------------------- the land

	/** How far ({@code x}, {@code z}) is from the line between the camp and the eye. */
	public static double off(int x, int z) {
		return Math.hypot(x - Math.clamp(x, X, EYE_X), z - Z);
	}

	private static double ease(double t) {
		double u = Math.clamp(t, 0.0, 1.0);
		return u * u * (3.0 - 2.0 * u);
	}

	/** Ground {@code h} high at a place on Longbone, brought to the dig's as it nears it, with the hill the eye's in. */
	public static double ground(double h, int x, int z) {
		double off = off(x, z);
		if (off >= REACH + EASES) {
			return h;
		}
		int dx = x - EYE_X, dz = z - Z;
		// (the eye's own place, open to the west, is left out of the hill)
		double hill = dx <= 1 && Math.abs(dz) <= 5 ? 0.0 : 13.0 * ease((1.0 - Math.hypot(dx - 6, dz) / 17.0) * 1.6);
		return h + (Y - h) * ease((REACH + EASES - off) / EASES) + hill;
	}

	/** Lays what of the camp is in the chunk {@code pos}. */
	public static void lay(WorldGenLevel level, ChunkPos pos) {
		if (pos.getMaxBlockX() < X - MIDDLE || pos.getMinBlockX() > X + MIDDLE || pos.getMaxBlockZ() < Z - MIDDLE || pos.getMinBlockZ() > Z + MIDDLE) {
			return;
		}
		StructureTemplate template = level.getLevel().getServer().getStructureTemplateManager().get(JaymosPowers.id("far_shore/longbone_dig")).orElse(null);
		if (template == null) {
			return;
		}
		BlockPos corner = new BlockPos(X - MIDDLE, Y - GROUND, Z - MIDDLE);
		StructurePlaceSettings place = new StructurePlaceSettings().setKnownShape(true)
			.setBoundingBox(new BoundingBox(pos.getMinBlockX(), level.getMinY(), pos.getMinBlockZ(), pos.getMaxBlockX(), level.getMaxY(), pos.getMaxBlockZ()));
		template.placeInWorld(level, corner, corner, place, level.getRandom(), Block.UPDATE_CLIENTS);
	}

	/** Whether all the ground the dig changes is loaded. */
	private static boolean loaded(ServerLevel level) {
		int r = REACH + EASES;
		for (int x = X - r >> 4; x <= EYE_X + r >> 4; x++) {
			for (int z = Z - r >> 4; z <= Z + r >> 4; z++) {
				if (level.getChunkSource().getChunkNow(x, z) == null) {
					return false;
				}
			}
		}
		return true;
	}

	/** Whether the ground the dig would take is just as the world was made: nothing dug, nothing built. */
	private static boolean untouched(ServerLevel level, ShoreLand land) {
		int r = REACH + EASES;
		for (int x = X - r; x <= EYE_X + r; x += 3) {
			for (int z = Z - r; z <= Z + r; z += 3) {
				if (off(x, z) >= r) {
					continue;
				}
				int top = land.before(x, z);
				BlockState over = level.getBlockState(new BlockPos(x, top + 2, z));
				if (level.getBlockState(new BlockPos(x, top, z)).isAir() || !over.isAir() && !over.is(Blocks.BONE_BLOCK)) {
					return false;
				}
			}
		}
		return true;
	}

	/** A Longbone from before there was a dig: it's laid now, a little at a time, while nobody's by. */
	private static void late(ServerLevel level) {
		MinecraftServer server = level.getServer();
		if (laying == null) {
			if (server.overworld().getAttached(LAID) != null || server.getTickCount() % 40 != 0 || level.players().isEmpty() || !loaded(level)) {
				return;
			}
			if (level.getBlockState(TOP).is(Blocks.COPPER_BLOCK.waxed().unaffected())) {
				server.overworld().setAttached(LAID, true);
				return;
			}
			// (asked before the ground is gone over, which is a few thousand blocks)
			if (nearest(level) < AWAY) {
				return;
			}
			if (!untouched(level, ShoreLand.of(ShoreWorld.LONGBONE, level.getSeed()))) {
				server.overworld().setAttached(LAID, false);
				JaymosPowers.LOGGER.info("Somebody has dug or built where Longbone's dig would go, so it isn't laid (/farshore dig lay lays it anyway)");
				return;
			}
			begin();
		}
		if (!loaded(level)) {
			return;
		}
		ShoreLand land = ShoreLand.of(ShoreWorld.LONGBONE, level.getSeed());
		for (int i = 0; i < COLUMNS && !laying.isEmpty(); i++) {
			int[] at = laying.removeLast();
			land.again(level, at[0], at[1]);
		}
		if (laying.isEmpty()) {
			for (int x = X - MIDDLE >> 4; x <= X + MIDDLE >> 4; x++) {
				for (int z = Z - MIDDLE >> 4; z <= Z + MIDDLE >> 4; z++) {
					lay(level, new ChunkPos(x, z));
				}
			}
			laying = null;
			server.overworld().setAttached(LAID, true);
		}
	}

	/** Every column the dig changes is to be laid again. */
	static void begin() {
		List<int[]> all = new ArrayList<>();
		int r = REACH + EASES;
		for (int x = X - r; x <= EYE_X + r; x++) {
			for (int z = Z - r; z <= Z + r; z++) {
				if (off(x, z) < r) {
					all.add(new int[] {x, z});
				}
			}
		}
		laying = all;
	}

	/** (an operator's) The dig laid whatever stands there. */
	public static void layAnyway() {
		begin();
	}

	// ---------------------------------------------------------------- what goes on there

	public static boolean woken(MinecraftServer server) {
		return server.overworld().getAttached(WOKEN) != null;
	}

	/** Whether it's waking now. */
	static boolean waking() {
		return eye != null && !eye.isRemoved() && eye.waking();
	}

	/** Whether anything at all is going on there that nothing else may begin in the middle of. */
	static boolean busy() {
		return waking() || LongboneRun.on() || LongboneShelter.on() || LongboneSplinter.on();
	}

	private static double nearest(ServerLevel level) {
		double near = Double.MAX_VALUE;
		for (ServerPlayer player : level.players()) {
			if (!player.isSpectator()) {
				near = Math.min(near, Math.hypot(player.getX() - STAGE.x, player.getZ() - STAGE.z));
			}
		}
		return near;
	}

	private static void tick(MinecraftServer server) {
		LongboneTurn.tick(server);
		ServerLevel level = server.getLevel(ShoreWorld.LONGBONE.level());
		if (level == null) {
			return;
		}
		late(level);
		LongboneRun.tick();
		LongboneShelter.tick();
		LongboneSplinter.tick();
		int now = server.getTickCount();
		if (now % 10 != 0) {
			return;
		}
		boolean there = laying == null && Boolean.TRUE.equals(server.overworld().getAttached(LAID));
		double near = there ? nearest(level) : Double.MAX_VALUE;
		LongboneCrew.tick(level, Math.min(near, LongboneRun.nearest()));
		LongboneSplinter.keeps(level, near < GONE);
		if (now % 20 == 0) {
			airs(level);
		}
		if (near > GONE) {
			if (eye != null) {
				eye.discard();
				eye = null;
			}
			return;
		}
		if (near > OUT || eye(level) == null || woken(server)) {
			return;
		}
		drills(level, now);
		for (ServerPlayer player : level.players()) {
			if (player.isAlive() && !player.isSpectator() && player.distanceToSqr(EYE_X + 0.5, Y + 1.0, Z + 0.5) < TOUCHES * TOUCHES) {
				wakes(player);
				return;
			}
		}
	}

	/** The eye, put there if it isn't; null while the ground there isn't loaded. */
	static @Nullable LongboneEye eye(ServerLevel level) {
		if (eye != null && !eye.isRemoved() && eye.level() == level) {
			return eye;
		}
		BlockPos at = new BlockPos(EYE_X, Y + 1, Z);
		if (!level.isLoaded(at) || !level.areEntitiesLoaded(ChunkPos.containing(at).pack())) {
			return null;
		}
		LongboneEye made = LongboneEye.TYPE.create(level, EntitySpawnReason.EVENT);
		if (made == null) {
			return null;
		}
		// (it looks west, over the camp)
		made.snapTo(EYE_X + 0.5, Y + 1.0, Z + 0.5, 90.0F, 0.0F);
		made.yBodyRot = made.yHeadRot = 90.0F;
		eye = level.addFreshEntity(made) ? made : null;
		return eye;
	}

	/** The drill at work, till it's stopped for good. */
	private static void drills(ServerLevel level, int now) {
		if (waking() || now % 20 != 0) {
			return;
		}
		Vec3 at = Vec3.atBottomCenterOf(DRILL);
		level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.NETHER_WART_BLOCK.defaultBlockState()), at.x, at.y + 0.2, at.z, 12, 0.7, 0.2, 0.7, 0.05);
		level.sendParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE, at.x - 5.0, at.y + 2.2, at.z - 4.0, 1, 0.1, 0.1, 0.1, 0.01);
		if (now % 40 == 0) {
			level.playSound(null, DRILL, SoundEvents.GRINDSTONE_USE, SoundSource.BLOCKS, 1.6F, 0.5F);
			level.playSound(null, DRILL, LongboneSounds.THUMP, SoundSource.BLOCKS, 1.4F, 0.8F);
		}
	}

	/** Out on the hide, now and then: the wind over it, and a rib somewhere taking the weight. */
	private static void airs(ServerLevel level) {
		for (ServerPlayer player : level.players()) {
			if (player.isSpectator() || player.getY() < 50.0) {
				continue;
			}
			int roll = level.getRandom().nextInt(110);
			if (roll == 0) {
				level.playSound(null, player.getX(), player.getY() + 14.0, player.getZ(), LongboneSounds.WIND, SoundSource.AMBIENT, 1.4F, 0.8F);
			} else if (roll < 3) {
				double turn = level.getRandom().nextDouble() * Math.PI * 2.0;
				level.playSound(null, player.getX() + Math.cos(turn) * 24.0, player.getY() + 18.0, player.getZ() + Math.sin(turn) * 24.0, LongboneSounds.CREAK, SoundSource.AMBIENT, 2.6F, 0.6F);
			}
		}
	}

	// ---------------------------------------------------------------- it wakes

	/** It wakes, for {@code first} and everyone who's there. False if it already has, or can't now. */
	static boolean wakes(ServerPlayer first) {
		ServerLevel level = first.level();
		if (level.dimension() != ShoreWorld.LONGBONE.level() || woken(level.getServer()) || busy()) {
			return false;
		}
		List<ServerPlayer> there = new ArrayList<>(List.of(first));
		for (ServerPlayer player : level.players()) {
			if (player != first && player.isAlive() && !player.isSpectator() && player.position().distanceTo(STAGE) < THERE) {
				there.add(player);
			}
		}
		if (!plays(level, there)) {
			return false;
		}
		level.getServer().overworld().setAttached(WOKEN, level.getServer().overworld().getGameTime());
		LongboneBook.marks(level.getServer(), there, LongboneBook.Deed.WOKE);
		return true;
	}

	/** {@code player} goes back through how it was, by themself. */
	static boolean again(ServerPlayer player) {
		return !busy() && plays(player.level(), List.of(player));
	}

	/** The scene, on whoever's in {@code watching}; without Kingdoms, what happens happens all the same. */
	private static boolean plays(ServerLevel level, List<ServerPlayer> watching) {
		LongboneEye opens = eye(level);
		if (opens == null) {
			return false;
		}
		Map<String, LivingEntity> cast = new HashMap<>();
		for (LongboneCrew.Who who : LongboneCrew.Who.values()) {
			LivingEntity one = LongboneCrew.about(who);
			if (one != null) {
				cast.put(who.key(), one);
			}
		}
		cast.put("eye", opens);
		BiConsumer<String, Boolean> ended = (result, finished) -> {
		};
		// (without all four of them there's nobody to say it; whoever has gone home is played by a stand-in)
		boolean all = Arrays.stream(LongboneCrew.Who.values()).allMatch(who -> cast.containsKey(who.key()) || who.goes && LongboneCrew.left(level.getServer()));
		boolean staged = all && Boolean.TRUE.equals(KingdomsCompat.call("StoryScenes", "playFor",
			new Class<?>[] {List.class, String.class, Vec3.class, float.class, Map.class, BiConsumer.class}, false, watching, "longbone_wakes", STAGE, EAST, cast, ended));
		opens.wakes(staged ? GIVES : GIVES_ALONE, watching.get(0), staged);
		return true;
	}

	/** (an operator's) As if it had never woken. */
	public static void forget(MinecraftServer server) {
		server.overworld().removeAttached(WOKEN);
		LongboneRun.forget(server);
		LongboneShelter.forget(server);
		LongboneSplinter.forget(server);
		LongboneTurn.forget(server);
		LongboneBook.forget(server);
		LongboneCrew.forget(server);
		if (eye != null) {
			eye.sleeps();
		}
	}

	/** (an operator's) It wakes for {@code player} now, whether or not it has before. */
	public static boolean wakesNow(ServerPlayer player) {
		return player.level().dimension() == ShoreWorld.LONGBONE.level() && (woken(player.level().getServer()) ? again(player) : wakes(player));
	}
}

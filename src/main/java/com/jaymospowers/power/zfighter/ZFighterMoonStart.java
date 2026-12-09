package com.jaymospowers.power.zfighter;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.compat.KingdomsCompat;
import com.jaymospowers.core.Carry;
import com.jaymospowers.core.Meditate;
import com.jaymospowers.core.wounds.Downed;
import com.jaymospowers.core.wounds.Tripped;
import com.jaymospowers.power.zfighter.breath.Breath;
import com.jaymospowers.power.zfighter.pod.PodEntity;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerEntityLevelChangeEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.Filterable;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.Prediction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enderman;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.WrittenBookContent;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.block.StandingSignBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.entity.SignText;
import net.minecraft.world.level.block.entity.SignTextSlot;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Stranded on the Pale Moon (Andy's Z Fighter beat sheet Y1, with his wave 6 answers, q5 to q11). What the start
 * ({@link ZFighterStarts}) lays down behind the loading screen, and what plays once they've begun:
 * <ul>
 * <li><b>The crash</b> (q5): a wide shot from up on the rim. The pod tumbles out of the black sky trailing smoke, hits,
 * digs its crater and skids, and the dust settles; the camera drifts down to them lying at the crater's edge, they heave
 * themselves up, and (q6) the last shot holds on their home world hanging in the sky before it flies back into their eyes
 * ({@link ZFighterOpenings}). Until it lands there's no wreck at all: the crater and the wreck are made by the fall.</li>
 * <li><b>Home in the sky</b> (q6): the Overworld always hangs in the moon's sky at {@link #HOME_DIR}, drawn by the client
 * ({@code MoonHomeSky}) in the star map's blocky pixel style, lit on the sun's side.</li>
 * <li><b>The log by lamplight</b> (q7): the kit has a lantern. At their first dusk near the wreck they sit by a lantern
 * (theirs if they set one down near, else one from their pack set down beside them) with the log in hand, and a short
 * shot frames them. The book is never opened for them.</li>
 * <li><b>Teo</b> (q8 to q11): the log's fourth page, a scrawl, says Teo ran for the shaft west of the big crater (the one
 * the pod made). {@link #CAVE_MIN}-{@link #CAVE_MAX} blocks west of it, a lamp at its mouth, Teo sits out the dark in a
 * moon cave behind a ring of lamps the tall ones won't cross. Teo's helm is nearly empty but holds while they're away; once
 * with them, there's {@link #AIR_TICKS} to reach the pod (or the wreck), where air refills. Run out, and Teo goes down and
 * can be carried. At the pod Teo waits for the first flight home, then settles in the nearest town (an MCA newcomer who
 * greets them as crew) and, the first time they meet there, says where Old Hask and Venn fell and gives them a scrawl of
 * it: two graves on the moon with a little of the crew's ore.</li>
 * </ul>
 */
public final class ZFighterMoonStart {
	// ---- tuning ----
	/** Where the Overworld hangs in the moon's sky (a fixed direction; the client draws it there). */
	public static final Vec3 HOME_DIR = new Vec3(-0.32, 0.55, -0.77).normalize();
	/** How big it looks (degrees across, half of it). */
	public static final float HOME_SIZE = 7.0F;
	/** The fall: how far out along the home world's side and how high the pod starts (blocks), and its timing (ticks). */
	static final double FALL_OUT = 70.0, FALL_UP = 90.0, SKID = 5.0;
	static final int PRE = 10, FALL = 60, SKID_TICKS = 14, SETTLE = 26;
	/** The crater the pod digs: its radius and its depth in the middle (blocks). */
	static final int CRATER = 6, CRATER_DEPTH = 3;
	/** Where they lie: this far from the wreck, on the side away from the fall (blocks). */
	static final double LIE_OUT = 6.5;
	/** The wide shot: how far out on the crater's side and how high over the ground there the camera stands (blocks). */
	static final double RIM_OUT = 24.0, RIM_UP = 7.0;
	/** The shots after the fall (ticks): down to them, them getting up, the hold on home, and the flight back into their eyes. */
	static final int DOWN_TICKS = 60, RISE_TICKS = 60, HOME_TICKS = 70, BACK_TICKS = 30;
	/** The dusk shot (ticks), how near the wreck it may come (blocks), and how near a lantern must be to sit by it. */
	static final int DUSK_TICKS = 100, DUSK_BACK = 25;
	static final double DUSK_NEAR = 48.0, LANTERN_NEAR = 6.0;
	/** Teo's cave: how far west of the crater (blocks), how deep its room lies, and its room's half-width. */
	static final int CAVE_MIN = 200, CAVE_MAX = 400, CAVE_DEEP = 6, ROOM = 3;
	/** How near someone must come for the cave to be dug out (blocks), and how near Teo to be met. */
	static final double CAVE_BUILD_NEAR = 112.0, MEET_NEAR = 4.0;
	/** The tall ones are kept this far from the lamps round Teo (blocks), and sent this far off. */
	static final double LAMPS_HOLD = 6.0, LAMPS_SEND = 20.0;
	/** Teo's air once with them (ticks), and when Teo says it's going. */
	static final int AIR_TICKS = 3600, AIR_LOW = 1200, AIR_LAST = 600;
	/** How near the pod (or the wreck) Teo must be for air (blocks); Teo keeps up from this far, and waits by the pod this near. */
	static final double POD_AIR = 5.0, KEEP_UP = 20.0, BY_POD = 3.0;
	/** Teo out cold from no air (ticks; brought round by the pod). */
	static final int OUT_TICKS = 20 * 60 * 20;
	/** Teo, in town, greets them within this much (blocks), once each time they've been this far away. */
	static final double GREET_NEAR = 6.0, GREET_AWAY = 24.0;
	/** Teo steps out at the town's seat once someone is this near it (blocks), within this much of it. */
	static final double SETTLE_NEAR = 48.0;
	static final int SETTLE_SPREAD = 6;
	/** The graves: how far from the wreck (blocks), how near someone must come for them to be laid. */
	static final int GRAVE_MIN = 80, GRAVE_MAX = 160;
	static final double GRAVE_BUILD_NEAR = 96.0;
	/** Lines said a little apart (ticks). */
	static final int LINE_GAP = 50;

	public static final String TEO_TAG = "jaymospowers_moon_teo";
	static final String TEO_NAME = "zfighter.jaymospowers.moon.teo";

	/** Where Teo is in the story. */
	static final int WAITING = 0, WITH = 1, SAVED = 2, SETTLED = 3;

	/** One stranded player's moon story. Kept on the player (and through death). */
	static final class Story {
		BlockPos site;
		boolean crashed, dusk;
		BlockPos cave;
		boolean caveBuilt;
		int stage, air;
		Optional<UUID> teo;
		String teoName;
		CompoundTag teoLook;
		/** In town: the seat Teo lives by, Teo not made there yet ({@code away}), and whether the graves have been told. */
		BlockPos town;
		boolean away, told;
		/** The graves (Old Hask's, Venn's) and which are laid (bits). */
		List<BlockPos> graves;
		int laid;

		static final Codec<Story> CODEC = RecordCodecBuilder.create(i -> i.group(
			BlockPos.CODEC.fieldOf("site").forGetter(s -> s.site),
			Codec.BOOL.fieldOf("crashed").forGetter(s -> s.crashed),
			Codec.BOOL.fieldOf("dusk").forGetter(s -> s.dusk),
			BlockPos.CODEC.fieldOf("cave").forGetter(s -> s.cave),
			Codec.BOOL.fieldOf("cave_built").forGetter(s -> s.caveBuilt),
			Codec.INT.fieldOf("stage").forGetter(s -> s.stage),
			Codec.INT.fieldOf("air").forGetter(s -> s.air),
			UUIDUtil.CODEC.optionalFieldOf("teo").forGetter(s -> s.teo),
			Codec.STRING.optionalFieldOf("teo_name", "").forGetter(s -> s.teoName),
			CompoundTag.CODEC.optionalFieldOf("teo_look", new CompoundTag()).forGetter(s -> s.teoLook),
			BlockPos.CODEC.optionalFieldOf("town", BlockPos.ZERO).forGetter(s -> s.town),
			Codec.BOOL.optionalFieldOf("away", false).forGetter(s -> s.away),
			Codec.BOOL.optionalFieldOf("told", false).forGetter(s -> s.told),
			BlockPos.CODEC.listOf().optionalFieldOf("graves", List.of()).forGetter(s -> s.graves),
			Codec.INT.optionalFieldOf("laid", 0).forGetter(s -> s.laid)).apply(i, Story::new));

		Story(BlockPos site, boolean crashed, boolean dusk, BlockPos cave, boolean caveBuilt, int stage, int air, Optional<UUID> teo,
			String teoName, CompoundTag teoLook, BlockPos town, boolean away, boolean told, List<BlockPos> graves, int laid) {
			this.site = site;
			this.crashed = crashed;
			this.dusk = dusk;
			this.cave = cave;
			this.caveBuilt = caveBuilt;
			this.stage = stage;
			this.air = air;
			this.teo = teo;
			this.teoName = teoName;
			this.teoLook = teoLook;
			this.town = town;
			this.away = away;
			this.told = told;
			this.graves = new ArrayList<>(graves);
			this.laid = laid;
		}
	}

	public static final AttachmentType<Story> STORY = AttachmentRegistry.create(JaymosPowers.id("zfighter_moon_story"),
		builder -> builder.persistent(Story.CODEC).copyOnDeath());

	/** A pod coming down in someone's opening: it, the line it falls on, where it comes to rest, and when it started. */
	private record Fall(UUID player, PodEntity pod, Vec3 start, Vec3 hit, Vec3 rest, long since) {
	}

	private static final List<Fall> FALLING = new ArrayList<>();
	/** Players whose crater the fall has dug already (the wreck still to come to rest in it). */
	private static final Set<UUID> DUG = new HashSet<>();
	/** Players Teo has greeted since they last were away. */
	private static final Set<UUID> GREETED = new HashSet<>();
	private static long now;

	private ZFighterMoonStart() {
	}

	static void init() {
		ServerTickEvents.END_SERVER_TICK.register(ZFighterMoonStart::tick);
		ServerEntityLevelChangeEvents.AFTER_PLAYER_CHANGE_LEVEL.register((player, origin, destination) -> {
			if (destination.dimension() == Level.OVERWORLD) {
				flownHome(player, origin);
			}
		});
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			GREETED.remove(handler.player.getUUID());
			landFalls(handler.player.getUUID());
		});
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			for (Fall f : List.copyOf(FALLING)) {
				landFalls(f.player());
			}
			GREETED.clear();
			DUG.clear();
		});
	}

	static ServerLevel moon(MinecraftServer server) {
		return server.getLevel(ZFighterSpace.DESTS[ZFighterSpace.MOON].level());
	}

	static boolean onMoon(Level level) {
		return level.dimension() == ZFighterSpace.DESTS[ZFighterSpace.MOON].level();
	}

	/** The way the pod came in (and the home world's side), flat. */
	static Vec3 across() {
		return new Vec3(HOME_DIR.x, 0.0, HOME_DIR.z).normalize();
	}

	// ---------------------------------------------------------------- landing (behind the loading screen)

	/**
	 * (From {@link ZFighterStarts}) {@code player} is stranded on the moon at {@code site}: where they'll lie, the story kept,
	 * and the crash played once they begin. Where they lie (at the crater's edge, away from the fall).
	 */
	static BlockPos landed(ServerPlayer player, ServerLevel moon, BlockPos site, RandomSource random) {
		Vec3 lie = Vec3.atBottomCenterOf(site).subtract(across().scale(LIE_OUT));
		BlockPos feet = moon.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, BlockPos.containing(lie));
		double angle = Math.PI + (random.nextDouble() - 0.5) * Math.toRadians(40.0);
		int out = CAVE_MIN + random.nextInt(CAVE_MAX - CAVE_MIN + 1);
		BlockPos cave = new BlockPos(site.getX() + Mth.floor(Math.cos(angle) * out), 0, site.getZ() + Mth.floor(Math.sin(angle) * out));
		player.setAttached(STORY, new Story(site, false, false, cave, false, WAITING, AIR_TICKS, Optional.empty(), "", new CompoundTag(),
			BlockPos.ZERO, false, false, List.of(), 0));
		ZFighterOpenings.afterBegin(player, () -> opening(player));
		return feet;
	}

	// ---------------------------------------------------------------- the crash (q5, q6)

	static void opening(ServerPlayer player) {
		Story s = player.getAttached(STORY);
		if (s == null || s.crashed || player.isRemoved()) {
			return;
		}
		ServerLevel level = player.level();
		if (!onMoon(level)) {
			crash(moon(level.getServer()), s, player);
			return;
		}
		Vec3 rest = Vec3.atBottomCenterOf(s.site);
		Vec3 across = across();
		Vec3 side = new Vec3(-across.z, 0.0, across.x);
		Vec3 start = rest.add(across.scale(FALL_OUT)).add(0.0, FALL_UP, 0.0);
		Vec3 hit = rest.add(across.scale(SKID));
		BlockPos rimGround = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, BlockPos.containing(rest.add(side.scale(RIM_OUT))));
		Vec3 rimA = new Vec3(rest.x + side.x * RIM_OUT, Math.max(rimGround.getY(), rest.y) + RIM_UP, rest.z + side.z * RIM_OUT);
		Vec3 rimB = rimA.add(across.scale(-2.0)).add(0.0, 1.0, 0.0);
		PodEntity pod = ZFighterStarts.wreckedPod(level, start, ZFighterOpenings.yaw(start, hit));
		pod.setHovering(true);
		FALLING.add(new Fall(player.getUUID(), pod, start, hit, rest, now));
		int fallTicks = PRE + FALL + SKID_TICKS + SETTLE;
		// lying where they were thrown, till the camera comes down to them: then up the heavy way (Kitchen's GetUp)
		Tripped.knockDown(player, fallTicks + DOWN_TICKS);
		Vec3 you = player.position();
		Vec3 near = you.add(side.scale(2.5)).add(across.scale(-1.0)).add(0.0, 2.0, 0.0);
		// (where their eyes will be once they're up: they lie on the ground now)
		Vec3 eye = you.add(0.0, player.getDimensions(net.minecraft.world.entity.Pose.STANDING).eyeHeight(), 0.0);
		Vec3 homeAt = eye.add(HOME_DIR.scale(200.0));
		Vec3 shoulder = eye.subtract(across.scale(2.2)).add(side.scale(0.6)).add(0.0, 0.4, 0.0);
		List<ZFighterOpenings.Cut> cuts = List.of(
			ZFighterOpenings.follow(rimA, rimB, pod, rest, fallTicks),
			ZFighterOpenings.follow(rimB, near, player, you, DOWN_TICKS),
			ZFighterOpenings.follow(near, near.add(side.scale(0.8)).add(0.0, 0.4, 0.0), player, you, RISE_TICKS),
			ZFighterOpenings.cut(shoulder, shoulder.subtract(across.scale(1.0)).add(0.0, 0.5, 0.0), homeAt, HOME_TICKS));
		if (ZFighterOpenings.play(player, cuts, BACK_TICKS, ZFighterOpenings.yaw(eye, homeAt), ZFighterOpenings.pitch(eye, homeAt)) == 0) {
			landFalls(player.getUUID());
		}
	}

	/** The fall, a tick at a time: down the line tumbling and smoking, the hit, the skid, then the wreck where it stops. */
	private static void falls(MinecraftServer server) {
		for (Iterator<Fall> it = FALLING.iterator(); it.hasNext(); ) {
			Fall f = it.next();
			ServerPlayer player = server.getPlayerList().getPlayer(f.player());
			PodEntity pod = f.pod();
			ServerLevel level = (ServerLevel)pod.level();
			long t = now - f.since();
			if (player == null || pod.isRemoved()) {
				it.remove();
				pod.discard();
				if (player != null) {
					land(player);
				}
				continue;
			}
			if (t < PRE) {
				continue;
			}
			if (t < PRE + FALL) {
				float k = (t - PRE) / (float)FALL;
				Vec3 at = f.start().lerp(f.hit(), Math.pow(k, 1.6));
				pod.setPos(at.x, at.y, at.z);
				pod.setYRot(pod.getYRot() + 23.0F);
				level.sendParticles(ParticleTypes.LARGE_SMOKE, true, true, at.x, at.y + 1.0, at.z, 4, 0.4, 0.4, 0.4, 0.02);
				level.sendParticles(ParticleTypes.FLAME, true, true, at.x, at.y + 0.8, at.z, 2, 0.3, 0.3, 0.3, 0.01);
				if (t % 12 == 0) {
					level.playSound(null, at.x, at.y, at.z, SoundEvents.FIRECHARGE_USE, SoundSource.AMBIENT, 2.5F, 0.5F);
				}
				continue;
			}
			if (t == PRE + FALL) {
				Vec3 at = f.hit();
				level.playSound(null, at.x, at.y, at.z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.AMBIENT, 3.0F, 0.6F);
				level.playSound(null, at.x, at.y, at.z, SoundEvents.ANVIL_LAND, SoundSource.AMBIENT, 2.0F, 0.5F);
				level.sendParticles(ParticleTypes.EXPLOSION, true, true, at.x, at.y + 0.5, at.z, 4, 1.5, 0.5, 1.5, 0.0);
				dust(level, at, 60);
				crater(level, BlockPos.containing(f.rest()));
				DUG.add(f.player());
				continue;
			}
			if (t < PRE + FALL + SKID_TICKS) {
				float k = (t - PRE - FALL) / (float)SKID_TICKS;
				k = k * (2.0F - k);
				BlockPos floor = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, BlockPos.containing(f.rest()));
				Vec3 rest = new Vec3(f.rest().x, floor.getY(), f.rest().z);
				Vec3 at = f.hit().lerp(rest, k);
				pod.setPos(at.x, Math.max(at.y, floor.getY()), at.z);
				level.sendParticles(ParticleTypes.CRIT, true, true, at.x, at.y + 0.2, at.z, 6, 0.5, 0.1, 0.5, 0.2);
				dust(level, at, 8);
				if (t % 4 == 0) {
					level.playSound(null, at.x, at.y, at.z, SoundEvents.GRINDSTONE_USE, SoundSource.AMBIENT, 1.5F, 0.6F);
				}
				continue;
			}
			// at rest: the dust settles round the wreck
			if (t == PRE + FALL + SKID_TICKS) {
				it.remove();
				pod.discard();
				land(player);
			}
		}
	}

	/** Any pod still falling for {@code player} lands at once (they left, the server stops). */
	private static void landFalls(UUID player) {
		for (Iterator<Fall> it = FALLING.iterator(); it.hasNext(); ) {
			Fall f = it.next();
			if (f.player().equals(player)) {
				it.remove();
				f.pod().discard();
				ServerPlayer p = f.pod().level().getServer().getPlayerList().getPlayer(player);
				if (p != null) {
					land(p);
				}
			}
		}
	}

	private static void land(ServerPlayer player) {
		Story s = player.getAttached(STORY);
		if (s != null && !s.crashed) {
			crash(moon(player.level().getServer()), s, player);
		}
	}

	/** The wreck comes to rest: the crater (if the fall hasn't dug it), the scorched ground, the wreck, its bits. */
	private static void crash(@Nullable ServerLevel moon, Story s, ServerPlayer player) {
		s.crashed = true;
		player.setAttached(STORY, s);
		if (moon == null) {
			return;
		}
		BlockPos floor = DUG.remove(player.getUUID()) ? moon.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, s.site)
			: crater(moon, s.site);
		ZFighterStarts.crashAt(moon, floor, moon.getRandom());
		s.site = floor;
		player.setAttached(STORY, s);
	}

	/**
	 * The crater the pod digs round {@code centre}: a bowl {@link #CRATER} across and {@link #CRATER_DEPTH} deep, its floor
	 * scorched. Where its middle's floor is.
	 */
	static BlockPos crater(ServerLevel level, BlockPos centre) {
		BlockPos middle = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, centre);
		RandomSource random = level.getRandom();
		for (int dx = -CRATER; dx <= CRATER; dx++) {
			for (int dz = -CRATER; dz <= CRATER; dz++) {
				double d = Math.sqrt(dx * dx + dz * dz) / CRATER;
				if (d > 1.0) {
					continue;
				}
				int depth = (int)Math.round(CRATER_DEPTH * (1.0 - d * d));
				BlockPos top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, centre.offset(dx, 0, dz));
				if (Math.abs(top.getY() - middle.getY()) > CRATER_DEPTH + 2) {
					continue;
				}
				for (int y = 1; y <= depth; y++) {
					level.setBlock(top.below(y), Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
				}
				BlockPos floor = top.below(depth + 1);
				if (depth > 0 && level.getBlockState(floor).isSolidRender() && random.nextInt(3) != 0) {
					level.setBlock(floor, (random.nextBoolean() ? Blocks.TUFF : Blocks.COBBLED_DEEPSLATE).defaultBlockState(), Block.UPDATE_CLIENTS);
				}
			}
		}
		return level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, centre);
	}

	private static void dust(ServerLevel level, Vec3 at, int count) {
		BlockState under = level.getBlockState(BlockPos.containing(at).below());
		if (!under.isAir()) {
			level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, under), true, true, at.x, at.y + 0.3, at.z, count, 2.0, 0.6, 2.0, 0.2);
		}
		level.sendParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE, true, true, at.x, at.y + 0.5, at.z, count / 4 + 1, 1.5, 0.4, 1.5, 0.02);
	}

	// ---------------------------------------------------------------- each tick

	private static void tick(MinecraftServer server) {
		now++;
		if (!FALLING.isEmpty()) {
			falls(server);
		}
		if (now % 5 != 0) {
			return;
		}
		ServerLevel moon = moon(server);
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			Story s = player.getAttached(STORY);
			if (s == null) {
				continue;
			}
			if (moon != null && player.level() == moon) {
				onTheMoon(moon, player, s);
			} else if (player.level().dimension() == Level.OVERWORLD && s.stage == SETTLED && now % 20 == 0) {
				inTown(player.level(), player, s);
			}
		}
	}

	private static void onTheMoon(ServerLevel moon, ServerPlayer player, Story s) {
		if (!s.crashed && !falling(player) && !waiting(player) && !ZFighterOpenings.playing(player)) {
			// (the opening never played: the wreck is there all the same)
			crash(moon, s, player);
		}
		if (s.stage == WITH || s.stage == SAVED) {
			teo(moon, player, s);
		}
		if (now % 20 != 0) {
			return;
		}
		if (s.crashed && !s.dusk) {
			dusk(moon, player, s);
		}
		if (s.stage == WAITING) {
			cave(moon, player, s);
		}
		if (!s.graves.isEmpty() && s.laid != (1 << s.graves.size()) - 1) {
			graves(moon, player, s);
		}
	}

	private static boolean falling(ServerPlayer player) {
		for (Fall f : FALLING) {
			if (f.player().equals(player.getUUID())) {
				return true;
			}
		}
		return false;
	}

	/** Still behind the loading screen, waiting on Begin Journey (Kingdoms' {@code StoryBegin}). */
	private static boolean waiting(ServerPlayer player) {
		return Boolean.TRUE.equals(KingdomsCompat.call("StoryBegin", "waiting", new Class<?>[] {ServerPlayer.class}, Boolean.FALSE, player));
	}

	// ---------------------------------------------------------------- the log by lamplight (q7)

	private static void dusk(ServerLevel moon, ServerPlayer player, Story s) {
		if (!ZFighterTales.dusk(moon) || ZFighterOpenings.playing(player) || !player.onGround() || player.isPassenger()
			|| player.distanceToSqr(Vec3.atCenterOf(s.site)) > DUSK_NEAR * DUSK_NEAR || Carry.isCarrying(player) || Downed.isDowned(player)
			|| !moon.getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(16.0), m -> m.isAlive() && m.getTarget() == player).isEmpty()) {
			return;
		}
		BlockPos lamp = lanternNear(moon, player.blockPosition());
		if (lamp == null) {
			lamp = setLanternDown(moon, player);
		}
		if (lamp == null || !Meditate.sitHere(player)) {
			return;
		}
		s.dusk = true;
		player.setAttached(STORY, s);
		logInHand(player);
		Vec3 you = player.position();
		Vec3 lampAt = Vec3.atCenterOf(lamp);
		Vec3 mid = you.add(0.0, 0.7, 0.0).lerp(lampAt, 0.35);
		float yaw = player.getYRot();
		Vec3 front = new Vec3(-Mth.sin(yaw * Mth.DEG_TO_RAD), 0.0, Mth.cos(yaw * Mth.DEG_TO_RAD));
		Vec3 right = new Vec3(-front.z, 0.0, front.x);
		Vec3 from = you.add(front.scale(2.6)).add(right.scale(-1.2)).add(0.0, 1.1, 0.0);
		Vec3 to = you.add(front.scale(2.4)).add(right.scale(1.2)).add(0.0, 1.3, 0.0);
		ZFighterOpenings.play(player, List.of(ZFighterOpenings.cut(from, to, mid, DUSK_TICKS)), DUSK_BACK, yaw, 35.0F);
	}

	private static @Nullable BlockPos lanternNear(ServerLevel level, BlockPos at) {
		int r = (int)Math.ceil(LANTERN_NEAR);
		BlockPos best = null;
		double bestD = LANTERN_NEAR * LANTERN_NEAR;
		for (BlockPos pos : BlockPos.betweenClosed(at.offset(-r, -2, -r), at.offset(r, 2, r))) {
			if (level.getBlockState(pos).getBlock() instanceof LanternBlock) {
				double d = pos.distSqr(at);
				if (d <= bestD) {
					bestD = d;
					best = pos.immutable();
				}
			}
		}
		return best;
	}

	/** A lantern from {@code player}'s pack set down on the ground beside them; null if they carry none or there's no room. */
	private static @Nullable BlockPos setLanternDown(ServerLevel level, ServerPlayer player) {
		Inventory inventory = player.getInventory();
		int slot = -1;
		for (int i = 0; i < inventory.getContainerSize(); i++) {
			if (inventory.getItem(i).getItem() instanceof net.minecraft.world.item.BlockItem block && block.getBlock() instanceof LanternBlock) {
				slot = i;
				break;
			}
		}
		if (slot < 0) {
			return null;
		}
		Direction facing = player.getDirection();
		for (Direction d : new Direction[] {facing.getClockWise(), facing.getCounterClockWise(), facing}) {
			BlockPos at = player.blockPosition().relative(d);
			if (level.getBlockState(at).isAir() && level.getBlockState(at.below()).isFaceSturdy(level, at.below(), Direction.UP)) {
				ItemStack stack = inventory.getItem(slot);
				Block block = ((net.minecraft.world.item.BlockItem)stack.getItem()).getBlock();
				level.setBlock(at, block.defaultBlockState(), Block.UPDATE_ALL);
				level.playSound(null, at, SoundEvents.LANTERN_PLACE, SoundSource.BLOCKS, 0.8F, 1.0F);
				stack.shrink(1);
				return at;
			}
		}
		return null;
	}

	/** The pod log into {@code player}'s hand (swapped with what was there, both kept), if they carry it. */
	private static void logInHand(ServerPlayer player) {
		Inventory inventory = player.getInventory();
		int held = inventory.getSelectedSlot();
		for (int i = 0; i < inventory.getContainerSize(); i++) {
			if (i != held && podLog(inventory.getItem(i))) {
				ItemStack log = inventory.getItem(i);
				inventory.setItem(i, inventory.getItem(held));
				inventory.setItem(held, log);
				return;
			}
		}
	}

	private static boolean podLog(ItemStack stack) {
		WrittenBookContent book = stack.get(DataComponents.WRITTEN_BOOK_CONTENT);
		return stack.is(Items.WRITTEN_BOOK) && book != null && ZFighterStarts.LOG_AUTHOR.equals(book.author());
	}

	// ---------------------------------------------------------------- Teo's cave (q8, q9)

	private static void cave(ServerLevel moon, ServerPlayer player, Story s) {
		double dx = player.getX() - s.cave.getX(), dz = player.getZ() - s.cave.getZ();
		if (dx * dx + dz * dz > CAVE_BUILD_NEAR * CAVE_BUILD_NEAR) {
			return;
		}
		if (!s.caveBuilt) {
			if (!com.jaymospowers.core.Loaded.made(moon, s.cave.offset(-12, 0, -12), s.cave.offset(12, 0, 12))) {
				return;
			}
			dig(moon, player, s);
			return;
		}
		LivingEntity teo = teoIn(moon, s);
		if (teo == null) {
			return;
		}
		lamps(moon, teo.blockPosition());
		if (player.distanceToSqr(teo) <= MEET_NEAR * MEET_NEAR && player.hasLineOfSight(teo)) {
			meet(moon, player, s, teo);
		}
	}

	/** The cave: a room {@link #CAVE_DEEP} down, a sloping way in from the east (the crater's side), a lamp at its mouth, Teo inside the ring. */
	private static void dig(ServerLevel moon, ServerPlayer player, Story s) {
		BlockPos top = moon.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, s.cave);
		BlockState rock = moon.getBlockState(top.below()).isSolidRender() ? moon.getBlockState(top.below()) : Blocks.STONE.defaultBlockState();
		BlockPos floor = top.below(CAVE_DEEP);
		// the shell first (moon caves run through the rock), then the room hollowed out of it
		for (int x = -ROOM - 1; x <= ROOM + 1; x++) {
			for (int z = -ROOM - 1; z <= ROOM + 1; z++) {
				for (int y = -1; y <= 4; y++) {
					BlockPos at = floor.offset(x, y, z);
					boolean inside = Math.abs(x) <= ROOM && Math.abs(z) <= ROOM && y >= 0 && y <= 3;
					moon.setBlock(at, inside ? Blocks.AIR.defaultBlockState() : rock, Block.UPDATE_CLIENTS);
				}
			}
		}
		// the way in: steps up east to the open
		BlockPos mouth = null;
		for (int i = 0; i <= CAVE_DEEP + 8; i++) {
			BlockPos step = floor.offset(ROOM + 1 + i, i, 0);
			for (int y = 0; y < 3; y++) {
				for (int z = -1; z <= 0; z++) {
					moon.setBlock(step.offset(0, y, z), Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
				}
			}
			if (!moon.getBlockState(step.below()).isFaceSturdy(moon, step.below(), Direction.UP)) {
				moon.setBlock(step.below(), rock, Block.UPDATE_CLIENTS);
				moon.setBlock(step.offset(0, -1, -1), rock, Block.UPDATE_CLIENTS);
			}
			if (moon.canSeeSky(step.above(2)) && i >= 2) {
				mouth = step;
				break;
			}
		}
		if (mouth != null) {
			// the lamp left at its mouth
			moon.setBlock(mouth.offset(0, 0, 1).above(moon.getBlockState(mouth.offset(0, 0, 1)).isAir() ? 0 : 1), Blocks.LANTERN.defaultBlockState(),
				Block.UPDATE_ALL);
		}
		// the ring of lamps round where Teo sits
		BlockPos middle = floor.offset(-1, 0, 0);
		for (int k = 0; k < 8; k++) {
			double a = Math.PI * 2.0 * k / 8.0;
			BlockPos lamp = middle.offset((int)Math.round(Math.cos(a) * 2.0), 0, (int)Math.round(Math.sin(a) * 2.0));
			moon.setBlock(lamp, Blocks.LANTERN.defaultBlockState(), Block.UPDATE_ALL);
		}
		boolean female = moon.getRandom().nextBoolean();
		LivingEntity teo = ZFighterNpcs.villager(moon, Vec3.atBottomCenterOf(middle), -90.0F, ZFighterEscorts.WARD_TAG, TEO_NAME, female);
		s.caveBuilt = true;
		if (teo != null) {
			teo.addTag(TEO_TAG);
			if (teo instanceof Mob mob) {
				mob.setPersistenceRequired();
			}
			if (Breath.SEALED_HELM != null) {
				teo.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Breath.SEALED_HELM));
			}
			s.teo = Optional.of(teo.getUUID());
			s.teoName = teo.getName().getString();
		}
		player.setAttached(STORY, s);
	}

	private static @Nullable LivingEntity teoIn(ServerLevel level, Story s) {
		if (s.teo.isEmpty()) {
			return null;
		}
		Entity e = level.getEntity(s.teo.get());
		return e instanceof LivingEntity living && living.isAlive() ? living : null;
	}

	/** The tall ones won't cross the lamps: any that come near Teo are sent off. */
	private static void lamps(ServerLevel level, BlockPos at) {
		for (Enderman tall : level.getEntitiesOfClass(Enderman.class, new AABB(at).inflate(LAMPS_HOLD))) {
			Vec3 out = tall.position().subtract(Vec3.atCenterOf(at)).multiply(1.0, 0.0, 1.0);
			out = out.lengthSqr() < 1.0E-4 ? new Vec3(1.0, 0.0, 0.0) : out.normalize();
			Vec3 to = Vec3.atCenterOf(at).add(out.scale(LAMPS_SEND));
			BlockPos ground = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, BlockPos.containing(to));
			tall.teleportTo(to.x, ground.getY(), to.z);
		}
	}

	private static void meet(ServerLevel moon, ServerPlayer player, Story s, LivingEntity teo) {
		s.stage = WITH;
		s.air = AIR_TICKS;
		player.setAttached(STORY, s);
		KingdomsCompat.call("Introductions", "learn", new Class<?>[] {ServerPlayer.class, Entity.class}, null, player, teo);
		teo.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, player.getEyePosition());
		say(player, teo, "meet", 3);
	}

	// ---------------------------------------------------------------- Teo's air, and the pod (q10)

	private static void teo(ServerLevel moon, ServerPlayer player, Story s) {
		LivingEntity teo = teoIn(moon, s);
		if (teo == null) {
			return;
		}
		if (s.stage == SAVED) {
			// waits by the pod for the flight home
			return;
		}
		lamps(moon, teo.blockPosition());
		boolean down = Downed.isDowned(teo);
		if (nearPod(moon, teo)) {
			if (down && !Carry.isCarried(teo)) {
				Downed.getUp(moon, teo);
			} else if (down) {
				return;
			}
			s.stage = SAVED;
			s.air = AIR_TICKS;
			player.setAttached(STORY, s);
			if (teo instanceof Mob mob) {
				mob.getNavigation().stop();
			}
			say(player, teo, "air", 2);
			return;
		}
		if (down) {
			return;
		}
		int before = s.air;
		s.air = Math.max(0, s.air - 5);
		if (before > AIR_LOW && s.air <= AIR_LOW) {
			say(player, teo, "air_low", 1);
		} else if (before > AIR_LAST && s.air <= AIR_LAST) {
			say(player, teo, "air_last", 1);
		}
		if (s.air == 0) {
			Downed.knockOut(moon, teo, OUT_TICKS, true, "message.jaymospowers.downed.knocked_out");
			moon.playSound(null, teo.getX(), teo.getY(), teo.getZ(), SoundEvents.PLAYER_BREATH, SoundSource.NEUTRAL, 1.0F, 0.6F);
		}
		if (now % 100 == 0) {
			player.setAttached(STORY, s);
		}
		if (teo instanceof Mob mob && !Downed.isDowned(teo)) {
			double d = mob.distanceTo(player);
			if (d > KEEP_UP && player.onGround()) {
				// (keeps up, as anyone following does)
				Vec3 behind = player.position().subtract(player.getLookAngle().multiply(2.0, 0.0, 2.0));
				mob.teleportTo(behind.x, player.getY(), behind.z);
			} else if (d > 3.0) {
				mob.getNavigation().moveTo(player, 1.1);
			} else {
				mob.getNavigation().stop();
				mob.getLookControl().setLookAt(player);
			}
		}
	}

	/** Teo is by a pod or the wreck: there's air there. */
	private static boolean nearPod(ServerLevel level, LivingEntity teo) {
		if (!level.getEntitiesOfClass(PodEntity.class, teo.getBoundingBox().inflate(POD_AIR)).isEmpty()) {
			return true;
		}
		int r = (int)POD_AIR;
		for (BlockPos pos : BlockPos.betweenClosed(teo.blockPosition().offset(-r, -2, -r), teo.blockPosition().offset(r, 2, r))) {
			if (level.getBlockState(pos).is(ZFighterStarts.WRECK)) {
				return true;
			}
		}
		return false;
	}

	/** {@code player} has crossed to the Overworld: if Teo was waiting at the pod, Teo came with them. */
	private static void flownHome(ServerPlayer player, ServerLevel from) {
		Story s = player.getAttached(STORY);
		if (s == null || s.stage != SAVED) {
			return;
		}
		ServerLevel moon = moon(player.level().getServer());
		LivingEntity teo = moon == null ? null : teoIn(moon, s);
		if (teo != null) {
			Object look = KingdomsCompat.call("ZFighterFolk", "look", new Class<?>[] {Entity.class}, null, teo);
			if (look instanceof CompoundTag tag) {
				s.teoLook = tag;
			}
			s.teoName = teo.getName().getString();
			teo.discard();
		}
		BlockPos seat = null;
		double best = Double.MAX_VALUE;
		for (ZFighterKingdoms.Settlement town : ZFighterKingdoms.settlements(player.level().getServer())) {
			double d = town.seat().distSqr(player.blockPosition());
			if (d < best) {
				best = d;
				seat = town.seat();
			}
		}
		s.town = seat != null ? seat : player.level().getServer().overworld().getRespawnData().pos();
		s.stage = SETTLED;
		s.away = true;
		s.teo = Optional.empty();
		player.setAttached(STORY, s);
		// Teo climbs out of the pod with them, and goes on to the town
		Entity pod = player.getVehicle();
		Entity speaker = pod != null ? pod : player;
		ZFighterSagaBeats.later(40, () -> {
			if (!speaker.isRemoved()) {
				ZFighterTales.tell(player, speaker, Component.translatable("moon.jaymospowers.teo.home.1"));
			}
		});
		ZFighterSagaBeats.later(40 + LINE_GAP, () -> {
			if (!speaker.isRemoved()) {
				ZFighterTales.tell(player, speaker, Component.translatable("moon.jaymospowers.teo.home.2"));
			}
		});
	}

	// ---------------------------------------------------------------- Teo in town (q11)

	private static void inTown(ServerLevel world, ServerPlayer player, Story s) {
		if (s.away) {
			if (player.distanceToSqr(Vec3.atCenterOf(s.town)) > SETTLE_NEAR * SETTLE_NEAR || !com.jaymospowers.core.Loaded.made(world, s.town)) {
				return;
			}
			RandomSource random = world.getRandom();
			BlockPos spot = world.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
				s.town.offset(random.nextInt(SETTLE_SPREAD * 2 + 1) - SETTLE_SPREAD, 0, random.nextInt(SETTLE_SPREAD * 2 + 1) - SETTLE_SPREAD));
			if (!com.jaymospowers.core.Loaded.made(world, spot)) {
				return;
			}
			Object made = KingdomsCompat.call("ZFighterFolk", "settler", new Class<?>[] {ServerLevel.class, Vec3.class, String.class, CompoundTag.class},
				null, world, Vec3.atBottomCenterOf(spot), s.teoName.isEmpty() ? Component.translatable(TEO_NAME).getString() : s.teoName, s.teoLook);
			if (!(made instanceof LivingEntity teo)) {
				return;
			}
			teo.addTag(TEO_TAG);
			s.teo = Optional.of(teo.getUUID());
			s.away = false;
			player.setAttached(STORY, s);
			KingdomsCompat.call("Introductions", "learn", new Class<?>[] {ServerPlayer.class, Entity.class}, null, player, teo);
			return;
		}
		LivingEntity teo = teoIn(world, s);
		if (teo == null) {
			return;
		}
		double d = player.distanceToSqr(teo);
		if (d > GREET_AWAY * GREET_AWAY) {
			GREETED.remove(player.getUUID());
			return;
		}
		if (d > GREET_NEAR * GREET_NEAR || GREETED.contains(player.getUUID()) || !player.hasLineOfSight(teo)) {
			return;
		}
		GREETED.add(player.getUUID());
		KingdomsCompat.call("Introductions", "learn", new Class<?>[] {ServerPlayer.class, Entity.class}, null, player, teo);
		ZFighterTales.tell(player, teo, Component.translatable("moon.jaymospowers.teo.crew." + (1 + world.getRandom().nextInt(3))));
		if (!s.told) {
			tellGraves(world, player, s, teo);
		}
	}

	/** Where Old Hask and Venn fell: two graves on the moon, told and written down for them. */
	private static void tellGraves(ServerLevel world, ServerPlayer player, Story s, LivingEntity teo) {
		RandomSource random = world.getRandom();
		double first = random.nextDouble() * Math.PI * 2.0;
		List<BlockPos> graves = new ArrayList<>();
		for (int i = 0; i < 2; i++) {
			double a = first + Math.PI * (0.6 + random.nextDouble() * 0.8) * i;
			int out = GRAVE_MIN + random.nextInt(GRAVE_MAX - GRAVE_MIN + 1);
			graves.add(new BlockPos(s.site.getX() + Mth.floor(Math.cos(a) * out), 0, s.site.getZ() + Mth.floor(Math.sin(a) * out)));
		}
		s.graves = graves;
		s.laid = 0;
		s.told = true;
		player.setAttached(STORY, s);
		Component hask = ZFighterEscortBeats.way(s.site, graves.get(0)), venn = ZFighterEscortBeats.way(s.site, graves.get(1));
		ZFighterSagaBeats.later(LINE_GAP, () -> {
			if (teo.isAlive()) {
				ZFighterTales.tell(player, teo, Component.translatable("moon.jaymospowers.teo.graves.1"));
			}
		});
		ZFighterSagaBeats.later(LINE_GAP * 2, () -> {
			if (teo.isAlive()) {
				ZFighterTales.tell(player, teo, Component.translatable("moon.jaymospowers.teo.graves.2", hask, venn));
			}
		});
		ZFighterSagaBeats.later(LINE_GAP * 3, () -> {
			if (teo.isAlive() && !player.isRemoved()) {
				ZFighterTales.tell(player, teo, Component.translatable("moon.jaymospowers.teo.graves.3"));
				player.getInventory().placeItemBackInInventory(scrawl(hask, venn), Prediction.SERVER_ONLY);
				player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BOOK_PAGE_TURN, SoundSource.PLAYERS, 0.8F, 1.0F);
			}
		});
	}

	/** Teo's scrawl of where the graves lie. */
	private static ItemStack scrawl(Component hask, Component venn) {
		ItemStack book = new ItemStack(Items.WRITTEN_BOOK);
		book.set(DataComponents.WRITTEN_BOOK_CONTENT, new WrittenBookContent(Filterable.passThrough("Teo's Scrawl"), "Teo", 0,
			List.of(Filterable.passThrough(Component.translatable("book.jaymospowers.teo_scrawl.page1", hask, venn))), true));
		return book;
	}

	/** The graves are laid once someone on the moon comes near them: a mound, a stone with the name, a little of the crew's ore. */
	private static void graves(ServerLevel moon, ServerPlayer player, Story s) {
		for (int i = 0; i < s.graves.size(); i++) {
			if ((s.laid & 1 << i) != 0) {
				continue;
			}
			BlockPos col = s.graves.get(i);
			double dx = player.getX() - col.getX(), dz = player.getZ() - col.getZ();
			if (dx * dx + dz * dz > GRAVE_BUILD_NEAR * GRAVE_BUILD_NEAR || !com.jaymospowers.core.Loaded.made(moon, col.offset(-2, 0, -2), col.offset(2, 0, 2))) {
				continue;
			}
			grave(moon, moon.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, col), i == 0 ? "Old Hask" : "Venn", moon.getRandom());
			s.laid |= 1 << i;
			player.setAttached(STORY, s);
		}
	}

	private static void grave(ServerLevel level, BlockPos at, String name, RandomSource random) {
		// the mound, the stone at its head, the sign with the name, and the ore in a chest at its foot
		for (int dz = 0; dz < 2; dz++) {
			level.setBlock(at.offset(0, -1, dz), Blocks.GRAVEL.defaultBlockState(), Block.UPDATE_ALL);
			level.setBlock(at.offset(0, 0, dz), Blocks.TUFF_SLAB.defaultBlockState(), Block.UPDATE_ALL);
		}
		level.setBlock(at.offset(0, 0, -1), Blocks.CHISELED_TUFF.defaultBlockState(), Block.UPDATE_ALL);
		BlockPos sign = at.offset(0, 1, -1);
		level.setBlock(sign, Blocks.OAK_SIGN.defaultBlockState().setValue(StandingSignBlock.ROTATION, 0), Block.UPDATE_ALL);
		if (level.getBlockEntity(sign) instanceof SignBlockEntity board) {
			List<Component> lines = List.of(Component.empty(), Component.literal(name), Component.translatable("moon.jaymospowers.grave.crew"),
				Component.empty());
			board.setText(new SignText(lines, lines, net.minecraft.world.item.DyeColor.BLACK, false), SignTextSlot.FRONT);
			board.setWaxed(true);
			board.setChanged();
			BlockState state = level.getBlockState(sign);
			level.sendBlockUpdated(sign, state, state, Block.UPDATE_ALL);
		}
		BlockPos chest = at.offset(0, 0, 2);
		level.setBlock(chest, Blocks.CHEST.defaultBlockState(), Block.UPDATE_ALL);
		BlockEntity box = level.getBlockEntity(chest);
		if (box instanceof ChestBlockEntity c) {
			c.setItem(0, new ItemStack(Items.RAW_IRON, 3 + random.nextInt(4)));
			c.setItem(1, new ItemStack(Items.RAW_GOLD, 1 + random.nextInt(3)));
			c.setItem(2, new ItemStack(Items.RAW_COPPER, 2 + random.nextInt(4)));
			c.setItem(3, new ItemStack(Items.QUARTZ, 2 + random.nextInt(3)));
		}
	}

	// ---------------------------------------------------------------- lines

	/** {@code count} lines of Teo's ({@code moon.jaymospowers.teo.<what>.<n>}), said a little apart. */
	private static void say(ServerPlayer player, LivingEntity teo, String what, int count) {
		for (int i = 1; i <= count; i++) {
			int n = i;
			ZFighterSagaBeats.later(1 + (i - 1) * LINE_GAP, () -> {
				if (teo.isAlive() && !player.isRemoved()) {
					ZFighterTales.tell(player, teo, Component.translatable("moon.jaymospowers.teo." + what + "." + n));
				}
			});
		}
	}

	/** Whether {@code e} is Teo (anyone's). */
	public static boolean teo(Entity e) {
		return e.entityTags().contains(TEO_TAG);
	}
}

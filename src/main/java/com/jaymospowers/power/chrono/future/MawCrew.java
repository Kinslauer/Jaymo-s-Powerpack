package com.jaymospowers.power.chrono.future;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.compat.KingdomsCompat;
import com.jaymospowers.power.zfighter.ZFighterOpenings;
import com.jaymospowers.power.zfighter.pod.PodEntity;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.UUIDUtil;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * A Maw salvager's crew (Andy's Z Fighter beat sheet Y4, wave 6 q23 to q25). The salvager start wakes by the pod after the
 * pull has taken their crew. Once they've begun ({@link ZFighterOpenings#afterBegin}), the pod's radio crackles and the
 * crew's last call plays, a line at a time over the pod while the camera holds on it: who was taken, and the last voice,
 * alive, giving its name, the way to its wreck and that it isn't the near one. On that wreck (one of the nine, not the
 * nearest to their deck) that crewmate is sealed in a pocket of hull behind a jammed iron hatch. Break the hatch, and
 * they follow; at a pod they fill their air, then go down to the holdout base nearest the pad and live there. That base
 * trusts the salvager from then on: the crew vouches for them ({@link #vouched}).
 */
public final class MawCrew {
	// ---- tuning ----
	/** The radio's lines: how many, how far apart (ticks), and the shot's hold after the last and its flight back. */
	static final int RADIO_LINES = 4, RADIO_GAP = 70, RADIO_TAIL = 40, RADIO_BACK = 25;
	/** Where the camera holds on the pod: how far out toward them and up, and to one side (blocks). */
	static final double SHOT_OUT = 3.6, SHOT_UP = 1.4, SHOT_SIDE = 1.6;
	/** How far round a wreck's middle a place for the pocket is looked for (blocks). */
	static final int POCKET_SEARCH = 6;
	/** Following: they keep up from this far (blocks), and walk to within this much. */
	static final double KEEP_UP = 16.0, CLOSE = 3.0;
	/** A pod within this much fills their air (blocks). */
	static final double POD_AIR = 5.0;
	/** They go down to the base once the salvager is this far from them (blocks), or this long after the air (ticks). */
	static final double LEFT_BEHIND = 32.0;
	static final int GO_AFTER = 20 * 60;
	/** Lines said a little apart (ticks), and the greeting at the base: within this much, once each time they've been this far off. */
	static final int LINE_GAP = 50;
	static final double GREET_NEAR = 6.0, GREET_AWAY = 24.0;

	/** The colour their words are drawn in over them (the radio's too). */
	static final int VOICE = 0xB8D8FF;

	public static final String LED_TAG = "jaymospowers_maw_crew";

	static final int SEALED = 0, FREED = 1, FILLED = 2, HOME = 3;

	/** A salvager's crewmate: where they're sealed, who they are, how far along, and the base they went to. */
	static final class Crew {
		BlockPos pocket;
		Optional<UUID> mate;
		String name;
		CompoundTag look;
		int stage;
		long filledAt;
		BlockPos base;
		boolean away, met;

		static final Codec<Crew> CODEC = RecordCodecBuilder.create(i -> i.group(
			BlockPos.CODEC.fieldOf("pocket").forGetter(c -> c.pocket),
			UUIDUtil.CODEC.optionalFieldOf("mate").forGetter(c -> c.mate),
			Codec.STRING.optionalFieldOf("name", "").forGetter(c -> c.name),
			CompoundTag.CODEC.optionalFieldOf("look", new CompoundTag()).forGetter(c -> c.look),
			Codec.INT.fieldOf("stage").forGetter(c -> c.stage),
			Codec.LONG.optionalFieldOf("filled_at", 0L).forGetter(c -> c.filledAt),
			BlockPos.CODEC.optionalFieldOf("base", BlockPos.ZERO).forGetter(c -> c.base),
			Codec.BOOL.optionalFieldOf("away", false).forGetter(c -> c.away),
			Codec.BOOL.optionalFieldOf("met", false).forGetter(c -> c.met)).apply(i, Crew::new));

		Crew(BlockPos pocket, Optional<UUID> mate, String name, CompoundTag look, int stage, long filledAt, BlockPos base, boolean away, boolean met) {
			this.pocket = pocket;
			this.mate = mate;
			this.name = name;
			this.look = look;
			this.stage = stage;
			this.filledAt = filledAt;
			this.base = base;
			this.away = away;
			this.met = met;
		}
	}

	public static final AttachmentType<Crew> CREW = AttachmentRegistry.create(JaymosPowers.id("maw_salvager_crew"),
		builder -> builder.persistent(Crew.CODEC).copyOnDeath());

	private static final java.util.Set<UUID> GREETED = new java.util.HashSet<>();

	private MawCrew() {
	}

	static void init() {
		ServerTickEvents.END_SERVER_TICK.register(MawCrew::tick);
		ServerTickEvents.END_SERVER_TICK.register(MawCrew::runLater);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			PENDING.clear();
			GREETED.clear();
		});
	}

	/** Whether {@code man} is a salvager's crewmate being led (to the pod) or waiting on the deck: we walk them, not the holdouts' step. */
	static boolean led(Mob man) {
		return man.entityTags().contains(LED_TAG);
	}

	// ---------------------------------------------------------------- landing (behind the loading screen)

	/**
	 * (From the salvager start) {@code player} wakes at {@code deck}; {@code wreck} is the wreck their crewmate is sealed in
	 * (chosen by the start: not the nearest). The pocket is made, the crewmate in it, and the call plays once they begin.
	 */
	public static void landed(ServerPlayer player, ServerLevel maw, BlockPos deck, BlockPos wreck) {
		BlockPos pocket = pocket(maw, wreck);
		Mob mate = pocket == null ? null : FutureSurvivors.make(maw, Vec3.atBottomCenterOf(pocket), 0.0F, pocket);
		if (mate == null) {
			return;
		}
		mate.addTag(LED_TAG);
		mate.setPersistenceRequired();
		Crew crew = new Crew(pocket, Optional.of(mate.getUUID()), mate.getName().getString(), new CompoundTag(), SEALED, 0L, BlockPos.ZERO, false, false);
		player.setAttached(CREW, crew);
		Component way = way(deck, wreck);
		ZFighterOpenings.afterBegin(player, () -> radio(player, deck, wreck, crew.name, way));
	}

	/** Which way {@code to} lies from {@code from}, in words. */
	static Component way(BlockPos from, BlockPos to) {
		double angle = Math.toDegrees(Math.atan2(to.getX() - from.getX(), -(to.getZ() - from.getZ())));
		int eighth = Math.floorMod((int)Math.round(angle / 45.0), 8);
		return Component.translatable("escort.jaymospowers.way." + eighth);
	}

	/**
	 * The pocket: a box of hull plate on the wreck's deck, one person high inside, with a jammed iron hatch (a door that
	 * only a pick opens) on its side. Where they stand inside; null if the wreck has no room.
	 */
	static @Nullable BlockPos pocket(ServerLevel level, BlockPos wreck) {
		BlockPos spot = null;
		search:
		for (int r = 0; r <= POCKET_SEARCH; r++) {
			for (int dx = -r; dx <= r; dx++) {
				for (int dz = -r; dz <= r; dz++) {
					if (Math.max(Math.abs(dx), Math.abs(dz)) != r) {
						continue;
					}
					for (int dy = 4; dy >= -4; dy--) {
						BlockPos base = wreck.offset(dx, dy, dz);
						if (fits(level, base)) {
							spot = base;
							break search;
						}
					}
				}
			}
		}
		if (spot == null) {
			return null;
		}
		BlockState plate = Blocks.CUT_COPPER.waxed().weathered().defaultBlockState();
		// a 3 x 3 box, three high: the inside one wide and two high, the hatch on its south side
		for (int x = -1; x <= 1; x++) {
			for (int z = -1; z <= 1; z++) {
				for (int y = 0; y <= 2; y++) {
					boolean inside = x == 0 && z == 0 && y <= 1;
					level.setBlock(spot.offset(x, y, z), inside ? Blocks.AIR.defaultBlockState() : plate, Block.UPDATE_CLIENTS);
				}
			}
		}
		BlockPos hatch = spot.offset(0, 0, 1);
		BlockState door = Blocks.IRON_DOOR.defaultBlockState().setValue(DoorBlock.FACING, Direction.NORTH);
		level.setBlock(hatch, door.setValue(DoorBlock.HALF, DoubleBlockHalf.LOWER), Block.UPDATE_CLIENTS);
		level.setBlock(hatch.above(), door.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER), Block.UPDATE_CLIENTS);
		level.setBlock(spot.offset(0, 0, 2), Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
		level.setBlock(spot.offset(0, 1, 2), Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
		return spot;
	}

	/** Room for the pocket with {@code at} its inside's floor: a sturdy deck under the 3 x 3 box and the step out, air over it. */
	private static boolean fits(ServerLevel level, BlockPos at) {
		for (int x = -1; x <= 1; x++) {
			for (int z = -1; z <= 2; z++) {
				BlockPos under = at.offset(x, -1, z);
				if (!level.getBlockState(under).isFaceSturdy(level, under, Direction.UP)) {
					return false;
				}
				for (int y = 0; y <= 2; y++) {
					if (!level.getBlockState(at.offset(x, y, z)).isAir()) {
						return false;
					}
				}
			}
		}
		return true;
	}

	// ---------------------------------------------------------------- the call (q23)

	private static void radio(ServerPlayer player, BlockPos deck, BlockPos wreck, String name, Component way) {
		ServerLevel level = player.level();
		if (!MawHoldouts.in(level) || player.isRemoved()) {
			return;
		}
		PodEntity pod = null;
		double best = 24.0 * 24.0;
		for (PodEntity p : level.getEntitiesOfClass(PodEntity.class, player.getBoundingBox().inflate(24.0))) {
			double d = p.distanceToSqr(player);
			if (d < best) {
				best = d;
				pod = p;
			}
		}
		Entity speaker = pod != null ? pod : player;
		Vec3 at = speaker.position();
		Vec3 eye = player.getEyePosition();
		Vec3 toYou = player.position().subtract(at).multiply(1.0, 0.0, 1.0);
		toYou = toYou.lengthSqr() < 1.0E-4 ? new Vec3(0.0, 0.0, 1.0) : toYou.normalize();
		Vec3 side = new Vec3(-toYou.z, 0.0, toYou.x);
		Vec3 from = at.add(toYou.scale(SHOT_OUT)).add(side.scale(SHOT_SIDE)).add(0.0, SHOT_UP, 0.0);
		Vec3 to = at.add(toYou.scale(SHOT_OUT * 0.7)).add(side.scale(SHOT_SIDE * 0.5)).add(0.0, SHOT_UP * 0.8, 0.0);
		Vec3 wreckAt = Vec3.atCenterOf(wreck);
		int hold = RADIO_GAP * RADIO_LINES + RADIO_TAIL;
		if (pod != null) {
			ZFighterOpenings.play(player, List.of(ZFighterOpenings.follow(from, to, pod, at, hold)), RADIO_BACK,
				ZFighterOpenings.yaw(eye, wreckAt), Mth.clamp(ZFighterOpenings.pitch(eye, wreckAt), -30.0F, 30.0F));
		}
		for (int i = 1; i <= RADIO_LINES; i++) {
			int n = i;
			later(level, 10 + (i - 1) * RADIO_GAP, () -> {
				if (speaker.isRemoved() || player.isRemoved()) {
					return;
				}
				level.playSound(null, speaker.getX(), speaker.getY() + 1.0, speaker.getZ(), SoundEvents.SCULK_CLICKING, SoundSource.NEUTRAL, 1.0F, 1.8F);
				level.playSound(null, speaker.getX(), speaker.getY() + 1.0, speaker.getZ(), SoundEvents.COPPER_BULB_TURN_ON, SoundSource.NEUTRAL, 0.5F, 0.6F);
				Component line = switch (n) {
					case 3 -> Component.translatable("maw.jaymospowers.radio.3", name, way);
					case 4 -> Component.translatable("maw.jaymospowers.radio.4", way);
					default -> Component.translatable("maw.jaymospowers.radio." + n);
				};
				say(player, speaker, line);
			});
		}
	}

	// ---------------------------------------------------------------- each tick

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % 5 != 0) {
			return;
		}
		ServerLevel maw = MawHoldouts.level(server);
		if (maw == null) {
			return;
		}
		for (ServerPlayer player : maw.players()) {
			Crew crew = player.getAttached(CREW);
			if (crew == null || crew.stage == HOME) {
				continue;
			}
			Mob mate = mate(maw, crew);
			switch (crew.stage) {
				case SEALED -> {
					if (mate != null && hatchBroken(maw, crew.pocket)) {
						crew.stage = FREED;
						player.setAttached(CREW, crew);
						KingdomsCompat.call("Introductions", "learn", new Class<?>[] {ServerPlayer.class, Entity.class}, null, player, mate);
						says(player, mate, "free", 2);
					} else if (mate != null) {
						// sealed in: kept in the pocket
						mate.getNavigation().stop();
					}
				}
				case FREED -> {
					if (mate == null) {
						continue;
					}
					if (!maw.getEntitiesOfClass(PodEntity.class, mate.getBoundingBox().inflate(POD_AIR)).isEmpty()) {
						crew.stage = FILLED;
						crew.filledAt = maw.getGameTime();
						crew.base = nearestBase(maw, mate.position());
						player.setAttached(CREW, crew);
						mate.getNavigation().stop();
						says(player, mate, "air", 2);
						continue;
					}
					follow(mate, player);
				}
				case FILLED -> {
					if (mate == null) {
						continue;
					}
					if (mate.distanceTo(player) > LEFT_BEHIND || maw.getGameTime() - crew.filledAt > GO_AFTER && !player.hasLineOfSight(mate)) {
						// gone down the line to the holdouts: made there once someone comes near the base
						Object look = KingdomsCompat.call("ZFighterFolk", "look", new Class<?>[] {Entity.class}, null, mate);
						crew.look = look instanceof CompoundTag tag ? tag : new CompoundTag();
						crew.name = mate.getName().getString();
						crew.away = true;
						crew.mate = Optional.empty();
						crew.stage = HOME;
						player.setAttached(CREW, crew);
						mate.discard();
					} else {
						mate.getNavigation().stop();
						mate.getLookControl().setLookAt(player);
					}
				}
				default -> {
				}
			}
		}
	}

	private static @Nullable Mob mate(ServerLevel level, Crew crew) {
		if (crew.mate.isEmpty()) {
			return null;
		}
		return level.getEntity(crew.mate.get()) instanceof Mob m && m.isAlive() ? m : null;
	}

	private static boolean hatchBroken(ServerLevel level, BlockPos pocket) {
		return !level.getBlockState(pocket.offset(0, 0, 1)).is(Blocks.IRON_DOOR) || !level.getBlockState(pocket.offset(0, 1, 1)).is(Blocks.IRON_DOOR);
	}

	private static void follow(Mob mate, ServerPlayer player) {
		double d = mate.distanceTo(player);
		if (d > KEEP_UP && player.onGround()) {
			// (across the gaps between the wrecks they keep to the salvager's plates)
			Vec3 behind = player.position().subtract(player.getLookAngle().multiply(1.5, 0.0, 1.5));
			mate.teleportTo(behind.x, player.getY(), behind.z);
		} else if (d > CLOSE) {
			mate.getNavigation().moveTo(player, 1.1);
		} else {
			mate.getNavigation().stop();
			mate.getLookControl().setLookAt(player);
		}
	}

	/** The base spot nearest {@code at}: the holdouts' squares searched outward. */
	static BlockPos nearestBase(ServerLevel level, Vec3 at) {
		int cx = Math.floorDiv(Mth.floor(at.x), MawHoldouts.CELL), cz = Math.floorDiv(Mth.floor(at.z), MawHoldouts.CELL);
		BlockPos best = MawHoldouts.WALKER_SPOT;
		double bestD = Mth.square(best.getX() - at.x) + Mth.square(best.getZ() - at.z);
		for (int r = 0; r <= 4; r++) {
			for (int dx = -r; dx <= r; dx++) {
				for (int dz = -r; dz <= r; dz++) {
					if (Math.max(Math.abs(dx), Math.abs(dz)) != r) {
						continue;
					}
					BlockPos spot = MawHoldouts.anchor(level, cx + dx, cz + dz);
					if (spot != null) {
						double d = Mth.square(spot.getX() - at.x) + Mth.square(spot.getZ() - at.z);
						if (d < bestD) {
							bestD = d;
							best = spot;
						}
					}
				}
			}
		}
		return best;
	}

	// ---------------------------------------------------------------- at the base (q25)

	/**
	 * (From a base's keeping, a player near it) {@code player}'s crewmate, gone down to this base (or to one that turned out to
	 * have no ground under it), steps out in its yard; and greets them when they come near.
	 */
	static void atBase(ServerLevel level, BlockPos yard, ServerPlayer player) {
		Crew crew = player.getAttached(CREW);
		if (crew == null || crew.stage != HOME) {
			return;
		}
		boolean ours = crew.base.getX() == yard.getX() && crew.base.getZ() == yard.getZ();
		if (crew.away) {
			if (!ours && !noGround(level, crew.base)) {
				return;
			}
			Object made = KingdomsCompat.call("ZFighterFolk", "survivor",
				new Class<?>[] {ServerLevel.class, Vec3.class, float.class, BlockPos.class, String.class, CompoundTag.class}, null,
				level, Vec3.atBottomCenterOf(yard).add(1.0, 0.0, 1.0), level.getRandom().nextFloat() * 360.0F, yard, crew.name, crew.look);
			Mob mate = made instanceof Mob m ? FutureSurvivors.taken(m) : FutureSurvivors.make(level, Vec3.atBottomCenterOf(yard), 0.0F, yard);
			if (mate == null) {
				return;
			}
			crew.base = new BlockPos(yard.getX(), 0, yard.getZ());
			crew.mate = Optional.of(mate.getUUID());
			crew.away = false;
			player.setAttached(CREW, crew);
			KingdomsCompat.call("Introductions", "learn", new Class<?>[] {ServerPlayer.class, Entity.class}, null, player, mate);
			return;
		}
		if (!ours) {
			return;
		}
		Mob mate = mate(level, crew);
		if (mate == null) {
			return;
		}
		double d = player.distanceToSqr(mate);
		if (d > GREET_AWAY * GREET_AWAY) {
			GREETED.remove(player.getUUID());
			return;
		}
		if (d > GREET_NEAR * GREET_NEAR || GREETED.contains(player.getUUID()) || !player.hasLineOfSight(mate)) {
			return;
		}
		GREETED.add(player.getUUID());
		if (!crew.met) {
			crew.met = true;
			player.setAttached(CREW, crew);
			says(player, mate, "home", 2);
		} else {
			say(player, mate, Component.translatable("maw.jaymospowers.crew.greet." + (1 + level.getRandom().nextInt(3))));
		}
	}

	/** The spot's chunk is loaded and was found to have nothing under it (no base could be raised there). */
	private static boolean noGround(ServerLevel level, BlockPos spot) {
		var chunk = level.getChunkSource().getChunkNow(Math.floorDiv(spot.getX(), 16), Math.floorDiv(spot.getZ(), 16));
		return chunk != null && Boolean.TRUE.equals(chunk.getAttached(MawHoldouts.NONE_FIT));
	}

	/** Whether the crew vouches for {@code player} at the base near them: that base trusts them, whatever their standing. */
	static boolean vouched(Player player) {
		Crew crew = player.getAttached(CREW);
		if (crew == null || crew.stage != HOME || crew.away) {
			return false;
		}
		return Mth.square(player.getX() - crew.base.getX()) + Mth.square(player.getZ() - crew.base.getZ()) < Mth.square(MawHoldouts.COUNT_RANGE);
	}

	// ---------------------------------------------------------------- lines

	private static void says(ServerPlayer player, Entity mate, String what, int count) {
		for (int i = 1; i <= count; i++) {
			int n = i;
			later(player.level(), 1 + (i - 1) * LINE_GAP, () -> {
				if (mate.isAlive() && !player.isRemoved()) {
					say(player, mate, Component.translatable("maw.jaymospowers.crew." + what + "." + n));
				}
			});
		}
	}

	private static void say(ServerPlayer player, Entity speaker, Component words) {
		KingdomsCompat.call("Speech", "say", new Class<?>[] {ServerLevel.class, Entity.class, Component.class, int.class, double.class}, null,
			player.level(), speaker, words, VOICE, 24.0);
	}

	private static final List<Pending> PENDING = new ArrayList<>();

	private record Pending(long at, Runnable run) {
	}

	private static void later(ServerLevel level, int ticks, Runnable run) {
		PENDING.add(new Pending(level.getServer().getTickCount() + ticks, run));
	}

	private static void runLater(MinecraftServer server) {
		if (PENDING.isEmpty()) {
			return;
		}
		long now = server.getTickCount();
		List<Pending> due = new ArrayList<>();
		PENDING.removeIf(p -> {
			if (p.at() <= now) {
				due.add(p);
				return true;
			}
			return false;
		});
		due.forEach(p -> p.run().run());
	}
}

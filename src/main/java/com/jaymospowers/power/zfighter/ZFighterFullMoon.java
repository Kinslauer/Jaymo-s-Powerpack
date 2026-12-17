package com.jaymospowers.power.zfighter;

import com.jaymospowers.core.Loaded;
import com.jaymospowers.core.Powers;
import com.jaymospowers.dino.Dino;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.BushBlock;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Under the Full Moon (Andy's Z Fighter beat sheet, FM1 to FM4): the Great Ape from the inside, for the lineage that
 * turns. A Kingdoms tale ({@code zf_moon}, told by finding its giver) that begins the first time a Warrior-born Z Fighter
 * loses a fit to the ape ({@link ApeRage}); its steps are the ops here.
 * <ul>
 * <li><b>FM1, the first lost fit</b>: when the ape lets go, the screen is black a while and you wake in a field of
 * flattened crops at the farm nearest where the fit took you ({@link #farm}). The damage is real: the crops round you
 * flattened, a run of the farm's fences knocked down, a hole torn in its barn's wall. {@code fm_trail}: follow it back to
 * the barn. The farm family has packed to leave; they don't know it was you, unless a villager saw the ape that night
 * ({@code zf:moon_seen}).</li>
 * <li><b>FM2, what was lost</b> (the tale's talk): tell them, and they're afraid, then angry, then ask you to help; or lie,
 * and if anyone saw, a witness comes to you about it later (Kingdoms' witnesses). Either way {@code fm_rebuild}: you put
 * every fence and the barn wall back yourself, and the town's guards keep a watch at the farm on full moons from then on
 * (Kingdoms' MoonWatch).</li>
 * <li><b>FM3, an old Warrior-born</b>: {@code fm_elder}: find a cave band wrestling a beast in the Primordial Caves and
 * stand by, not striking any of them, until their elder comes over. {@code fm_fire}: at his fire, sit still from midnight
 * until the sky goes grey (about five minutes) while the band drums; move and it's tomorrow night again.</li>
 * <li><b>FM4, the controlled night</b>: {@code fm_night}: the next full moon you let the ape come out where no one lives
 * ({@link #WILD} from any town), the elder watching from a rock nearby. The rage climbs faster the nearer you are to the
 * nearest town's lights ({@link #rageFactor}). Win the night's fits, lose none and never come within {@link #TOO_NEAR}
 * of the town, and at dawn, at the elder's fire with the band drumming, Primal Super opens.</li>
 * </ul>
 * Andy's answer: for a fighter on this saga the controlled night is the only way to Primal Super ({@link #holdsBack});
 * for everyone else the old count of fits won still opens it.
 */
public final class ZFighterFullMoon {
	static final String TALE = "zf_moon";
	/** Notes: the saga's state ("" none, "on", "done", "walked"); seen in the first fit; the farm and what was broken; the fire. */
	static final String STATE = "fm", SEEN = "fm_seen", FARM = "fm_farm", BARN = "fm_barn", BROKEN = "fm_broken", FIRE = "fm_fire",
		FIRE_FAILED = "fm_fire_failed", WITNESSED = "fm_witnessed";
	static final String ELDER_TAG = "jaymospowers_moon_elder", BAND_TAG = "jaymospowers_moon_band";
	static final int COLOR = 0xF06A30;

	// ---- FM1
	/** The farm is looked for this far from where the fit took you (round the nearest town's seat if there's one this near). */
	static final double FARM_FROM = 220.0;
	static final int FARM_SEARCH = 72, FARM_STEP = 3;
	/** A field: farmland this many blocks round the spot at least. */
	static final int FIELD_MIN = 6;
	/** Flattened round where you wake; fences knocked down this near the field (at most this many); the barn looked for this near. */
	static final int FLATTEN = 5, FENCE_NEAR = 16, FENCES = 6, BARN_NEAR = 24;
	/** The farm family: a villager this near the field gives the tale. */
	static final double FAMILY_NEAR = 48.0;
	/** A villager this near the ape, with it in sight, saw it. */
	static final double SAW = 32.0;
	/** Black this long when you come to (ticks). */
	static final int BLACK = 80;
	/** The trail's end: this near the torn barn. */
	static final double BARN_FOUND = 4.0;

	// ---- FM3
	/** Waiting to be noticed: this near a band fighting a beast, this many seconds, without striking one of them. */
	static final double NOTICE_NEAR = 24.0;
	static final int NOTICE_SECONDS = 12;
	/** The fire: set out from dusk once you're this near; sat by from midnight within this near; moving this far breaks it. */
	static final double FIRE_SEEN = 32.0, FIRE_SIT = 5.0, FIRE_MOVE = 0.5;
	/** Time of day: dusk, midnight, late to sit down, and the sky going grey. */
	static final long DUSK = 13000L, MIDNIGHT = 18000L, LATEST = 19000L, GREY = 23500L;

	// ---- FM4
	/** Out where no one lives: no town's seat this near when the ape comes; too near the lights: within this of one. */
	static final double WILD = 128.0, TOO_NEAR = 80.0;
	/** The lights pull from this far: the rage climbs up to {@link #PULL} times faster as you come in from {@link #LIGHTS_FAR} to {@link #TOO_NEAR}. */
	static final double LIGHTS_FAR = 480.0;
	static final float PULL = 2.0F;
	/** The elder's rock: this near and far from you. */
	static final int ROCK_NEAR = 10, ROCK_FAR = 20;
	/** The dawn fire: the band drums this long (ticks) before it opens, and stays this long after. */
	static final int DRUM_BEFORE = 80, DRUM_AFTER = 200;

	/** A beat one fighter is on. */
	private static final class Beat {
		final String op, arg;
		int seconds;
		@Nullable String result;
		/** (the fire) the spot sat on, and since when; (the night) its tally. */
		@Nullable Vec3 sat;
		@Nullable Night night;

		Beat(String op, String arg) {
			this.op = op;
			this.arg = arg;
		}
	}

	/** The controlled night: where the town is, the elder, and how the fits have gone. */
	private static final class Night {
		final @Nullable BlockPos town;
		final @Nullable LivingEntity elder;
		int won, lost;
		boolean tooNear;

		Night(@Nullable BlockPos town, @Nullable LivingEntity elder) {
			this.town = town;
			this.elder = elder;
		}
	}

	private static final Map<UUID, Beat> BEATS = new HashMap<>();
	/** A first fit lost: where, waiting for the ape to let go; and those a villager saw in it. */
	private static final Map<UUID, Vec3> LOST_AT = new HashMap<>();
	private static final Set<UUID> SEEN_IN_FIT = new HashSet<>();
	/** The band set out at a fire (elder and drummers), by the fighter; drumming until (game time). */
	private static final Map<UUID, List<ZFighterRogue>> BANDS = new HashMap<>();
	private static final Map<UUID, Long> DRUMMING = new HashMap<>();

	private ZFighterFullMoon() {
	}

	static void init() {
		ServerTickEvents.END_SERVER_TICK.register(ZFighterFullMoon::tick);
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			BEATS.clear();
			LOST_AT.clear();
			SEEN_IN_FIT.clear();
			BANDS.clear();
			DRUMMING.clear();
		});
	}

	static boolean op(String op) {
		return op.startsWith("fm_");
	}

	/** Whether {@code player} is on this saga (begun, not done): the fits alone don't open Primal Super for them. */
	static boolean holdsBack(ServerPlayer player) {
		return "on".equals(ZFighterMemory.note(player, STATE));
	}

	// ---- hooks in ApeRage -------------------------------------------------------------------------------------------

	/** (ApeRage#began) He's the ape: on the controlled night's step, the night begins (out where no one lives). */
	static void began(ServerPlayer player) {
		Beat b = BEATS.get(player.getUUID());
		if (b == null || !b.op.equals("fm_night") || b.result != null || player.level() != player.level().getServer().overworld()) {
			return;
		}
		BlockPos town = nearestTown(player, LIGHTS_FAR);
		if (town != null && Math.sqrt(town.distSqr(player.blockPosition())) < WILD) {
			// (too near a town: no elder comes, and nothing counts this moon)
			b.night = null;
			return;
		}
		LivingEntity elder = rock(player);
		b.night = new Night(town, elder);
		if (town != null) {
			// the town's lights, on the horizon
			ZFighterScenes.look(player, Vec3.atCenterOf(town).add(0.0, 8.0, 0.0), 60);
		}
		if (elder != null) {
			ZFighterSagaBeats.later(80, () -> ZFighterKingdoms.say(elder, Component.translatable("beats.jaymospowers.moon.night.watch"), 0xFFD966, 48.0));
		}
	}

	/** (ApeRage#tick, while a fit has him, each second) A villager who sees the ape now saw it. */
	static void inFit(ServerPlayer player) {
		if (SEEN_IN_FIT.contains(player.getUUID())) {
			return;
		}
		for (Villager v : player.level().getEntitiesOfClass(Villager.class, player.getBoundingBox().inflate(SAW))) {
			if (v.isAlive() && !v.isBaby() && v.hasLineOfSight(player)) {
				SEEN_IN_FIT.add(player.getUUID());
				return;
			}
		}
	}

	/** (ApeRage, as a fit ends) Won or lost: the controlled night keeps count; the first one lost begins the saga. */
	static void fitEnded(ServerPlayer player, boolean won) {
		Beat b = BEATS.get(player.getUUID());
		if (b != null && b.night != null) {
			if (won) {
				b.night.won++;
			} else {
				b.night.lost++;
			}
			return;
		}
		if (!won && ZFighterMemory.note(player, STATE).isEmpty() && ZFighterLineage.of(player) == ZFighterLineage.WARRIOR
			&& player.level() == player.level().getServer().overworld() && ZFighterKingdoms.present()) {
			LOST_AT.put(player.getUUID(), player.position());
		} else {
			SEEN_IN_FIT.remove(player.getUUID());
		}
	}

	/** (ApeRage, per second's rage) How much faster the rage climbs: on the controlled night, the nearer the town's lights, the faster. */
	static float rageFactor(ServerPlayer player) {
		Beat b = BEATS.get(player.getUUID());
		if (b == null || b.night == null || b.night.town == null) {
			return 1.0F;
		}
		double d = Math.sqrt(b.night.town.distSqr(player.blockPosition()));
		float near = (float)Math.clamp((LIGHTS_FAR - d) / (LIGHTS_FAR - TOO_NEAR), 0.0, 1.0);
		return 1.0F + (PULL - 1.0F) * near;
	}

	/** (ApeRage#ended) The ape lets go: a first lost fit wakes you in the field; the controlled night is weighed. */
	static void apeEnded(ServerPlayer player) {
		Vec3 lost = LOST_AT.remove(player.getUUID());
		boolean seen = SEEN_IN_FIT.remove(player.getUUID());
		if (lost != null) {
			// (the ape is still being put away this tick: come to a moment later)
			ZFighterSagaBeats.later(10, () -> wake(player, lost, seen));
		}
		Beat b = BEATS.get(player.getUUID());
		if (b != null && b.night != null && b.result == null) {
			Night night = b.night;
			b.night = null;
			if (night.won > 0 && night.lost == 0 && !night.tooNear) {
				dawnFire(player, night, b);
			} else if (night.elder != null) {
				ZFighterKingdoms.say(night.elder, Component.translatable("beats.jaymospowers.moon.night.again"), 0xFFD966, 48.0);
				LivingEntity elder = night.elder;
				ZFighterSagaBeats.later(120, elder::discard);
			}
		}
	}

	// ---- FM1: the field --------------------------------------------------------------------------------------------

	/** What a farm is: its field's middle, the family's farmer, the fences and the barn wall to break. */
	private record Farm(BlockPos field, LivingEntity family, List<BlockPos> fences, List<BlockPos> wall, BlockPos barn) {
	}

	/** You come to at dawn in a field of flattened crops; the farm is wrecked and the tale begins. */
	private static void wake(ServerPlayer player, Vec3 lost, boolean seen) {
		if (!player.isAlive() || player.isRemoved() || !ZFighterMemory.note(player, STATE).isEmpty()) {
			return;
		}
		ServerLevel level = player.level();
		Farm farm = farm(level, BlockPos.containing(lost));
		if (farm == null) {
			// (no farm near where it took you: the night is only lost, and the saga waits for another)
			return;
		}
		List<String> broken = new ArrayList<>();
		for (BlockPos fence : farm.fences()) {
			broken.add("f" + fence.asLong());
		}
		for (BlockPos plank : farm.wall()) {
			broken.add("w" + plank.asLong());
		}
		ZFighterMemory.note(player, FARM, Long.toString(farm.field().asLong()));
		ZFighterMemory.note(player, BARN, Long.toString(farm.barn().asLong()));
		ZFighterMemory.note(player, BROKEN, String.join(",", broken));
		ZFighterMemory.note(player, SEEN, seen ? "1" : "");
		if (!ZFighterKingdoms.foundTale(player, TALE, farm.family())) {
			// (the tale isn't for them now: nothing is broken, and the saga waits for another night)
			for (String key : List.of(FARM, BARN, BROKEN, SEEN)) {
				ZFighterMemory.note(player, key, "");
			}
			return;
		}
		ZFighterMemory.note(player, STATE, "on");
		for (BlockPos pos : farm.fences()) {
			smash(level, pos);
		}
		for (BlockPos pos : farm.wall()) {
			smash(level, pos);
		}
		flatten(level, farm.field());
		BlockPos at = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, farm.field());
		ZFighterScenes.wake(player, BLACK);
		player.teleportTo(level, at.getX() + 0.5, at.getY(), at.getZ() + 0.5, Set.of(), player.getYRot(), 30.0F, true);
		player.setDeltaMovement(Vec3.ZERO);
	}

	/** (the Tinkerer's Children) The middle of the field of the farm nearest {@code from} (see {@link #farm}), or null. */
	static @Nullable BlockPos fieldNear(ServerLevel level, BlockPos from) {
		Farm farm = farm(level, from);
		return farm == null ? null : farm.field();
	}

	/** The farm nearest {@code from}: a field of crops on farmland, its farmer, fences and a barn wall near it; or null. */
	private static @Nullable Farm farm(ServerLevel level, BlockPos from) {
		BlockPos town = null;
		double best = FARM_FROM * FARM_FROM;
		for (ZFighterKingdoms.Settlement s : ZFighterKingdoms.settlements(level.getServer())) {
			double d = s.seat().distSqr(from);
			if (d < best) {
				best = d;
				town = s.seat();
			}
		}
		BlockPos centre = town != null ? town : from;
		BlockPos field = null;
		double fieldD = Double.MAX_VALUE;
		for (int dx = -FARM_SEARCH; dx <= FARM_SEARCH; dx += FARM_STEP) {
			for (int dz = -FARM_SEARCH; dz <= FARM_SEARCH; dz += FARM_STEP) {
				BlockPos column = centre.offset(dx, 0, dz);
				if (!Loaded.made(level, column.getX(), column.getZ())) {
					continue;
				}
				BlockPos top = level.getHeightmapPos(Heightmap.Types.WORLD_SURFACE, column).below();
				if (crop(level.getBlockState(top)) && level.getBlockState(top.below()).is(Blocks.FARMLAND) && field(level, top.below())) {
					double d = column.distSqr(centre);
					if (d < fieldD) {
						fieldD = d;
						field = top;
					}
				}
			}
		}
		if (field == null) {
			return null;
		}
		LivingEntity family = null;
		double familyD = FAMILY_NEAR * FAMILY_NEAR;
		for (Villager v : level.getEntitiesOfClass(Villager.class, new net.minecraft.world.phys.AABB(field).inflate(FAMILY_NEAR),
			v -> v.isAlive() && !v.isBaby())) {
			double d = v.distanceToSqr(Vec3.atCenterOf(field));
			if (d < familyD) {
				familyD = d;
				family = v;
			}
		}
		if (family == null) {
			return null;
		}
		List<BlockPos> fences = new ArrayList<>();
		for (BlockPos pos : BlockPos.betweenClosed(field.offset(-FENCE_NEAR, -3, -FENCE_NEAR), field.offset(FENCE_NEAR, 3, FENCE_NEAR))) {
			if (level.getBlockState(pos).is(BlockTags.FENCES) || level.getBlockState(pos).is(BlockTags.FENCE_GATES)) {
				fences.add(pos.immutable());
			}
		}
		BlockPos f = field;
		fences.sort((a, c) -> Double.compare(a.distSqr(f), c.distSqr(f)));
		if (fences.size() > FENCES) {
			fences = new ArrayList<>(fences.subList(0, FENCES));
		}
		List<BlockPos> wall = new ArrayList<>();
		BlockPos barn = wall(level, field, wall);
		return new Farm(field, family, fences, wall, barn != null ? barn : field);
	}

	private static boolean crop(BlockState state) {
		return state.getBlock() instanceof CropBlock || state.getBlock() instanceof BushBlock && !state.isAir();
	}

	/** Farmland enough round {@code soil} to be a field. */
	private static boolean field(ServerLevel level, BlockPos soil) {
		int n = 0;
		for (BlockPos pos : BlockPos.betweenClosed(soil.offset(-3, 0, -3), soil.offset(3, 0, 3))) {
			if (level.getBlockState(pos).is(Blocks.FARMLAND) && ++n >= FIELD_MIN) {
				return true;
			}
		}
		return false;
	}

	/**
	 * The barn wall nearest the field: planks (or logs) with open air on one side, a block or two off the ground. The two
	 * by two of it to tear out go in {@code out}; its middle is returned, or null if there's no wall.
	 */
	private static @Nullable BlockPos wall(ServerLevel level, BlockPos field, List<BlockPos> out) {
		BlockPos best = null;
		Direction face = null;
		double bestD = Double.MAX_VALUE;
		for (BlockPos pos : BlockPos.betweenClosed(field.offset(-BARN_NEAR, -2, -BARN_NEAR), field.offset(BARN_NEAR, 4, BARN_NEAR))) {
			BlockState state = level.getBlockState(pos);
			if (!state.is(BlockTags.PLANKS) && !state.is(BlockTags.LOGS)) {
				continue;
			}
			double d = pos.distSqr(field);
			if (d >= bestD) {
				continue;
			}
			for (Direction dir : Direction.Plane.HORIZONTAL) {
				// a wall: open on this side, solid above and below, inside on the other
				if (level.getBlockState(pos.relative(dir)).isAir() && level.getBlockState(pos.relative(dir.getOpposite())).isAir()
					&& wallish(level.getBlockState(pos.above())) && wallish(level.getBlockState(pos.below()))) {
					best = pos.immutable();
					face = dir;
					bestD = d;
					break;
				}
			}
		}
		if (best == null) {
			return null;
		}
		Direction along = face.getClockWise();
		for (BlockPos pos : List.of(best, best.above(), best.relative(along), best.relative(along).above())) {
			if (wallish(level.getBlockState(pos))) {
				out.add(pos);
			}
		}
		return best;
	}

	private static boolean wallish(BlockState state) {
		return state.is(BlockTags.PLANKS) || state.is(BlockTags.LOGS);
	}

	/** Torn out, with the break's sound and dust. */
	private static void smash(ServerLevel level, BlockPos pos) {
		BlockState state = level.getBlockState(pos);
		if (state.isAir()) {
			return;
		}
		level.levelEvent(2001, pos, Block.getId(state));
		level.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
	}

	/** The crops round {@code middle} flattened (gone, the soil trampled bare in places). */
	private static void flatten(ServerLevel level, BlockPos middle) {
		for (BlockPos pos : BlockPos.betweenClosed(middle.offset(-FLATTEN, -2, -FLATTEN), middle.offset(FLATTEN, 2, FLATTEN))) {
			if (crop(level.getBlockState(pos)) && level.getBlockState(pos.below()).is(Blocks.FARMLAND)) {
				level.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
				if (level.getRandom().nextFloat() < 0.35F) {
					level.setBlockAndUpdate(pos.below(), Blocks.DIRT.defaultBlockState());
				}
			}
		}
	}

	// ---- the tale's steps ---------------------------------------------------------------------------------------------

	static void begin(ServerPlayer player, String op, String arg) {
		Beat b = new Beat(op, arg);
		BEATS.put(player.getUUID(), b);
		if (op.equals("fm_rebuild")) {
			ServerLevel level = player.level();
			BlockPos farm = noted(player, FARM);
			if (farm != null) {
				// (FM2) the town's guards keep a watch here on full moons from now on
				ZFighterKingdoms.moonWatch(level, farm);
			}
			if (arg.equals("lied") && !ZFighterMemory.note(player, SEEN).isEmpty() && ZFighterMemory.note(player, WITNESSED).isEmpty()) {
				// someone saw the ape that night: a witness knows it was you (once, however often the step begins again)
				ZFighterMemory.note(player, WITNESSED, "1");
				ZFighterKingdoms.witnessed(player, player, "moon_lie", Component.translatable("beats.jaymospowers.moon.lie_detail").getString());
			}
		}
	}

	static @Nullable String check(ServerPlayer player, String op, String arg) {
		Beat b = BEATS.get(player.getUUID());
		if (b == null || !b.op.equals(op) || !b.arg.equals(arg)) {
			begin(player, op, arg);
			b = BEATS.get(player.getUUID());
		}
		if (b.result == null) {
			b.result = switch (op) {
				case "fm_trail" -> trail(player);
				case "fm_rebuild" -> rebuilt(player) ? "rebuilt" : null;
				case "fm_elder" -> elder(player, b);
				case "fm_fire" -> fire(player, b);
				// (the night is weighed when the ape lets go: apeEnded)
				case "fm_night" -> null;
				// (walked away from the farm: the saga's over, and the fits alone open Primal Super again)
				case "fm_walk" -> {
					ZFighterMemory.note(player, STATE, "walked");
					yield "gone";
				}
				default -> "none";
			};
		}
		if (b.result != null) {
			BEATS.remove(player.getUUID());
			return b.result;
		}
		return null;
	}

	/** (FM1) Back along the damage to the torn barn. */
	private static @Nullable String trail(ServerPlayer player) {
		BlockPos barn = noted(player, BARN);
		if (barn == null) {
			return "found";
		}
		if (player.level() == player.level().getServer().overworld() && player.distanceToSqr(Vec3.atCenterOf(barn)) <= BARN_FOUND * BARN_FOUND) {
			ZFighterScenes.look(player, Vec3.atCenterOf(barn), 40);
			return "found";
		}
		return null;
	}

	/** (FM2) Every fence and the barn wall back where they were (any fence, any planks or logs). Shows what's left when near. */
	private static boolean rebuilt(ServerPlayer player) {
		ServerLevel level = player.level();
		if (level != level.getServer().overworld()) {
			return false;
		}
		String broken = ZFighterMemory.note(player, BROKEN);
		if (broken.isEmpty()) {
			return true;
		}
		boolean done = true;
		for (String part : broken.split(",")) {
			if (part.length() < 2) {
				continue;
			}
			BlockPos pos;
			try {
				pos = BlockPos.of(Long.parseLong(part.substring(1)));
			} catch (NumberFormatException e) {
				continue;
			}
			if (!Loaded.made(level, pos)) {
				return false;
			}
			BlockState state = level.getBlockState(pos);
			boolean back = part.charAt(0) == 'f' ? state.is(BlockTags.FENCES) || state.is(BlockTags.FENCE_GATES) : state.isSolid();
			if (!back) {
				done = false;
				if (player.distanceToSqr(Vec3.atCenterOf(pos)) < 32.0 * 32.0) {
					// (where it was: a faint mark, close up)
					level.sendParticles(player, com.jaymospowers.core.fx.MagicFx.mote(0xFFE8C0, 0.6F), true, false, pos.getX() + 0.5, pos.getY() + 0.5,
						pos.getZ() + 0.5, 3, 0.25, 0.25, 0.25, 0.0);
				}
			}
		}
		return done;
	}

	// ---- FM3: the elder ----------------------------------------------------------------------------------------------

	/** In the Primordial Caves near a band at a beast, standing by: after a while their elder comes over. */
	private static @Nullable String elder(ServerPlayer player, Beat b) {
		ServerLevel level = player.level();
		if (!level.getBiome(player.blockPosition()).is(Dino.PRIMORDIAL_CAVES)) {
			b.seconds = 0;
			return null;
		}
		List<ZFighterRogue> band = level.getEntitiesOfClass(ZFighterRogue.class, player.getBoundingBox().inflate(NOTICE_NEAR), ZFighterCaveBand::brute);
		ZFighterRogue wrestling = null;
		for (ZFighterRogue brute : band) {
			if (brute.getLastHurtByMob() == player) {
				// (struck one: not how it's done)
				b.seconds = 0;
				return null;
			}
			if (brute.getTarget() != null && ZFighterCaveBand.beast(brute.getTarget())) {
				wrestling = brute;
			}
		}
		if (wrestling == null || ++b.seconds < NOTICE_SECONDS) {
			return null;
		}
		ZFighterRogue elder = band.stream().filter(r -> r != null).min((x, y) -> Double.compare(x.distanceToSqr(player), y.distanceToSqr(player))).orElse(wrestling);
		elder.addTag(ZFighterCrown.CALM_TAG);
		elder.addTag(ELDER_TAG);
		elder.setTarget(null);
		elder.setCustomName(Component.translatable("entity.jaymospowers.cave_elder"));
		elder.getNavigation().moveTo(player, 0.8);
		ZFighterScenes.glance(player, elder);
		BlockPos fire = elder.blockPosition();
		ZFighterMemory.note(player, FIRE, fire.asLong() + "|" + level.dimension().identifier());
		ZFighterSagaBeats.later(60, () -> ZFighterKingdoms.say(elder, Component.translatable("beats.jaymospowers.moon.elder.0"), 0xFFD966, 24.0));
		ZFighterSagaBeats.later(150, () -> ZFighterKingdoms.say(elder, Component.translatable("beats.jaymospowers.moon.elder.1"), 0xFFD966, 24.0));
		return "noticed";
	}

	/** (FM3) The fire test: from midnight until the sky goes grey, still, by the elder's fire while the band drums. */
	private static @Nullable String fire(ServerPlayer player, Beat b) {
		ServerLevel level = player.level();
		String[] noted = ZFighterMemory.note(player, FIRE).split("\\|");
		if (noted.length != 2 || !level.dimension().identifier().toString().equals(noted[1])) {
			return null;
		}
		BlockPos fire;
		try {
			fire = BlockPos.of(Long.parseLong(noted[0]));
		} catch (NumberFormatException e) {
			return "none";
		}
		long time = ZFighterRival.time(level);
		long day = ZFighterRival.day(level);
		String failed = ZFighterMemory.note(player, FIRE_FAILED);
		boolean tried = !failed.isEmpty() && Long.parseLong(failed) == day;
		Vec3 middle = Vec3.atBottomCenterOf(fire);
		double d = player.position().distanceTo(middle);
		if (time >= DUSK && time < GREY && !tried && d <= FIRE_SEEN) {
			setOut(level, player, fire);
		}
		if (b.sat == null) {
			if (!tried && time >= MIDNIGHT && time < LATEST && d <= FIRE_SIT) {
				b.sat = player.position();
				player.sendOverlayMessage(Component.translatable("beats.jaymospowers.moon.fire.sit"));
				LivingEntity elder = elder(player);
				if (elder != null) {
					ZFighterKingdoms.say(elder, Component.translatable("beats.jaymospowers.moon.fire.begin"), 0xFFD966, 24.0);
				}
			}
			return null;
		}
		if (player.position().distanceTo(b.sat) > FIRE_MOVE || player.level() != level) {
			// moved: tomorrow night
			b.sat = null;
			ZFighterMemory.note(player, FIRE_FAILED, Long.toString(day));
			player.sendOverlayMessage(Component.translatable("beats.jaymospowers.moon.fire.moved"));
			LivingEntity elder = elder(player);
			if (elder != null) {
				ZFighterKingdoms.say(elder, Component.translatable("beats.jaymospowers.moon.fire.failed"), 0xFFD966, 24.0);
			}
			ZFighterSagaBeats.later(100, () -> putAway(player.getUUID()));
			return null;
		}
		if (time >= GREY || time < DUSK) {
			LivingEntity elder = elder(player);
			if (elder != null) {
				ZFighterKingdoms.say(elder, Component.translatable("beats.jaymospowers.moon.fire.passed"), 0xFFD966, 24.0);
			}
			ZFighterSagaBeats.hear(player, SoundEvents.NOTE_BLOCK_BASEDRUM.value(), SoundSource.AMBIENT, 1.0F, 0.6F);
			ZFighterSagaBeats.later(200, () -> putAway(player.getUUID()));
			return "passed";
		}
		return null;
	}

	/** The elder and two drummers round a fire at {@code fire}, set out once. */
	private static void setOut(ServerLevel level, ServerPlayer player, BlockPos fire) {
		List<ZFighterRogue> band = BANDS.get(player.getUUID());
		if (band != null && band.stream().allMatch(r -> r.isAlive() && !r.isRemoved())) {
			return;
		}
		putAway(player.getUUID());
		if (level.getBlockState(fire).isAir() && level.getBlockState(fire.below()).isFaceSturdy(level, fire.below(), Direction.UP)) {
			level.setBlockAndUpdate(fire, Blocks.CAMPFIRE.defaultBlockState());
		}
		List<ZFighterRogue> set = new ArrayList<>();
		for (int i = 0; i < 3; i++) {
			double a = Math.PI * 2.0 * i / 3.0 + 0.4;
			Vec3 at = Vec3.atBottomCenterOf(fire).add(Math.cos(a) * 2.5, 0.0, Math.sin(a) * 2.5);
			ZFighterRogue one = ZFighterCaveBand.fighter(level, at, BAND_TAG);
			if (one == null) {
				continue;
			}
			one.addTag(ZFighterCrown.CALM_TAG);
			one.setNoAi(true);
			one.setShiftKeyDown(i > 0);
			float yaw = (float)Math.toDegrees(Math.atan2(-(fire.getX() + 0.5 - at.x), fire.getZ() + 0.5 - at.z));
			one.setYRot(yaw);
			one.setYBodyRot(yaw);
			one.setYHeadRot(yaw);
			if (i == 0) {
				one.addTag(ELDER_TAG);
				one.setCustomName(Component.translatable("entity.jaymospowers.cave_elder"));
			}
			set.add(one);
		}
		BANDS.put(player.getUUID(), set);
		DRUMMING.put(player.getUUID(), Long.MAX_VALUE);
	}

	private static @Nullable LivingEntity elder(ServerPlayer player) {
		List<ZFighterRogue> band = BANDS.get(player.getUUID());
		return band == null || band.isEmpty() ? null : band.getFirst();
	}

	private static void putAway(UUID player) {
		List<ZFighterRogue> band = BANDS.remove(player);
		DRUMMING.remove(player);
		if (band != null) {
			for (ZFighterRogue one : band) {
				one.discard();
			}
		}
	}

	// ---- FM4: the controlled night ------------------------------------------------------------------------------------

	/** The elder on a rock above you, watching: the highest ground between {@link #ROCK_NEAR} and {@link #ROCK_FAR} off. */
	private static @Nullable LivingEntity rock(ServerPlayer player) {
		ServerLevel level = player.level();
		BlockPos best = null;
		for (int i = 0; i < 16; i++) {
			double a = Math.PI * 2.0 * i / 16.0;
			for (int r = ROCK_NEAR; r <= ROCK_FAR; r += 5) {
				BlockPos column = player.blockPosition().offset((int)Math.round(Math.cos(a) * r), 0, (int)Math.round(Math.sin(a) * r));
				if (!Loaded.made(level, column.getX(), column.getZ())) {
					continue;
				}
				BlockPos top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column);
				if (level.getFluidState(top.below()).isEmpty() && (best == null || top.getY() > best.getY())) {
					best = top;
				}
			}
		}
		if (best == null) {
			return null;
		}
		ZFighterRogue elder = ZFighterCaveBand.fighter(level, Vec3.atBottomCenterOf(best), ELDER_TAG);
		if (elder == null) {
			return null;
		}
		elder.addTag(ZFighterCrown.CALM_TAG);
		elder.setNoAi(true);
		elder.setShiftKeyDown(true);
		elder.setCustomName(Component.translatable("entity.jaymospowers.cave_elder"));
		Vec3 to = player.position().subtract(elder.position());
		float yaw = (float)Math.toDegrees(Math.atan2(-to.x, to.z));
		elder.setYRot(yaw);
		elder.setYBodyRot(yaw);
		elder.setYHeadRot(yaw);
		return elder;
	}

	/** (FM4) Dawn after a night held: at the elder's fire, the band drumming, Primal Super opens. */
	private static void dawnFire(ServerPlayer player, Night night, Beat b) {
		ServerLevel level = player.level();
		LivingEntity elder = night.elder;
		BlockPos fire = elder != null ? elder.blockPosition().relative(Direction.Plane.HORIZONTAL.getRandomDirection(level.getRandom()), 2)
			: player.blockPosition().relative(player.getDirection(), 2);
		fire = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, fire);
		if (elder != null) {
			elder.discard();
		}
		setOut(level, player, fire);
		LivingEntity at = elder(player);
		if (at != null) {
			ZFighterScenes.glance(player, at);
		}
		ZFighterSagaBeats.later(DRUM_BEFORE, () -> {
			if (!player.isAlive() || player.isRemoved()) {
				return;
			}
			ApeRage.openSuper4(player);
			LivingEntity e = elder(player);
			if (e != null) {
				ZFighterKingdoms.say(e, Component.translatable("beats.jaymospowers.moon.night.held"), 0xFFD966, 32.0);
			}
			ZFighterMemory.note(player, STATE, "done");
			b.result = "mastered";
		});
		ZFighterSagaBeats.later(DRUM_BEFORE + DRUM_AFTER, () -> putAway(player.getUUID()));
	}

	// ---- every tick ---------------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		long now = server.overworld().getGameTime();
		// the band drums: a heavy beat and a light one, over and over
		for (Iterator<Map.Entry<UUID, Long>> it = DRUMMING.entrySet().iterator(); it.hasNext();) {
			Map.Entry<UUID, Long> e = it.next();
			List<ZFighterRogue> band = BANDS.get(e.getKey());
			if (band == null || band.isEmpty() || now > e.getValue()) {
				it.remove();
				continue;
			}
			int beat = (int)(now % 40);
			if (beat == 0 || beat == 10 || beat == 25) {
				for (int i = 1; i < band.size(); i++) {
					ZFighterRogue drummer = band.get(i);
					if (drummer.isAlive()) {
						drummer.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
						drummer.level().playSound(null, drummer.getX(), drummer.getY(), drummer.getZ(), SoundEvents.NOTE_BLOCK_BASEDRUM.value(),
							SoundSource.AMBIENT, beat == 0 ? 1.6F : 0.9F, beat == 25 ? 0.7F : 0.5F);
					}
				}
			}
		}
		if (now % 20 != 0) {
			return;
		}
		// (FM4) too near the town's lights spoils the night
		for (Map.Entry<UUID, Beat> e : BEATS.entrySet()) {
			Night night = e.getValue().night;
			ServerPlayer player = server.getPlayerList().getPlayer(e.getKey());
			if (night != null && night.town != null && player != null && night.town.distSqr(player.blockPosition()) < TOO_NEAR * TOO_NEAR) {
				night.tooNear = true;
			}
		}
		// the band's drummers and elder go if their fighter's gone
		for (Iterator<UUID> it = BANDS.keySet().iterator(); it.hasNext();) {
			UUID id = it.next();
			if (server.getPlayerList().getPlayer(id) == null) {
				List<ZFighterRogue> band = BANDS.get(id);
				band.forEach(ZFighterRogue::discard);
				DRUMMING.remove(id);
				it.remove();
			}
		}
	}

	// ---- places -------------------------------------------------------------------------------------------------------

	/** The nearest town's seat within {@code range} of {@code player}, or null. */
	private static @Nullable BlockPos nearestTown(ServerPlayer player, double range) {
		BlockPos best = null;
		double bestD = range * range;
		for (ZFighterKingdoms.Settlement s : ZFighterKingdoms.settlements(player.level().getServer())) {
			double d = s.seat().distSqr(player.blockPosition());
			if (d < bestD) {
				bestD = d;
				best = s.seat();
			}
		}
		return best;
	}

	private static @Nullable BlockPos noted(ServerPlayer player, String key) {
		String note = ZFighterMemory.note(player, key);
		if (note.isEmpty()) {
			return null;
		}
		try {
			return BlockPos.of(Long.parseLong(note));
		} catch (NumberFormatException e) {
			return null;
		}
	}

	/** Whether {@code player} is a Warrior-born Z Fighter (the saga is theirs to have). */
	static boolean warrior(ServerPlayer player) {
		return Powers.has(player, ZFighterPower.INSTANCE) && ZFighterLineage.of(player) == ZFighterLineage.WARRIOR;
	}
}

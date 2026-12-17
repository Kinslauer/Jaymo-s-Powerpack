package com.jaymospowers.power.zfighter;

import com.jaymospowers.compat.KingdomsCompat;
import com.jaymospowers.core.Loaded;
import com.jaymospowers.core.Powers;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The Tinkerer's Children (Andy's Z Fighter beat sheet, TC1 to TC4; his answers of 2026-12-03): one of the Mad Tinkerer's
 * test units didn't stay scrap. Andy: the test unit is "A bio built", "A bio buikt mca who will absorb and evolve as time
 * goes on, and will mention that". A Kingdoms tale ({@code zf_children}), told by finding the Tinkerer once you've been
 * rebuilt by him ({@link ZFighterAndroid#android}) or held a town against his android legion ({@link #heldLegion}); its
 * steps are the ops here. The unit itself, a Bio-built MCA villager, lives by Kingdoms' {@code BioFarmhand}.
 * <ul>
 * <li><b>TC1</b> ({@code tc_spot}): he's embarrassed, and asks you to bring it back without breaking it. It's been seen
 * walking alone by the road near a town's farms ({@link #place}); you feel it now and then the way you feel any power,
 * until you see it.</li>
 * <li><b>TC2</b> ({@code tc_follow}): it goes to the farm and copies the farmer's work, badly. Follow it without being
 * seen ({@link #seen}: it stops still and stares, and you fall back) and see where it sleeps: a little house of scrap,
 * about 4 by 4, a lightning rod on top, built for real.</li>
 * <li><b>TC3</b> ({@code tc_meet}): the next day the Tinkerer turns up to hear it. Bring it in ({@code tc_bring}: a
 * friendly hail and it follows you; walk it away from its farm and he comes for it, and takes it back for its parts), or
 * tell him to leave it be ({@code tc_leave}: he grumbles; it stays at that farm, a villager of a sort, and grows).</li>
 * <li><b>TC4</b>: let be, it turns on his android legion when one lays siege near its farm ({@link #legion}). Brought
 * in, its parts go into your rebuild, and he tells you so with pride ({@link #rebuilt}).</li>
 * </ul>
 */
public final class ZFighterChildren {
	static final String TALE = "zf_children";
	/** Notes: the saga ("" none, "on"), the unit, its farm (field, house, road), how it ended, a legion held, his pride said. */
	static final String STATE = "tc", UNIT = "tc_unit", FIELD = "tc_field", HOUSE = "tc_house", ROAD = "tc_road", FATE = "tc_fate",
		LEGION = "tc_legion", PRIDE = "tc_pride";
	static final int COLOR = 0x9FD8E8;

	/** The Tinkerer asks you when you're this near him (by day, in the overworld). */
	static final double ASKS_NEAR = 6.0;
	/** The unit is set out once you're this near its farm (its chunks loaded); felt this often till then (ticks). */
	static final double SET_OUT_NEAR = 96.0;
	static final int FELT_EVERY = 20 * 60;
	/** Found: this near it with it in sight. */
	static final double FOUND_NEAR = 14.0;
	/** Seen following it: this near (half as near if you sneak), in front of it, in its sight; it stares this long (ticks). */
	static final double SEEN_NEAR = 16.0;
	static final float SEEN_ANGLE = 70.0F;
	static final int SPOOKED = 100;
	/** Home: you're this near its house at night, unseen for this long (seconds). */
	static final double HOME_NEAR = 32.0;
	static final int UNSEEN_SECONDS = 20;
	/** The Tinkerer turns up this far off, stays this long (ticks), and asks again this often (seconds) if not answered. */
	static final double TINKERER_OFF = 6.0;
	static final long TINKERER_STAYS = 3600L;
	static final int ASK_AGAIN = 30;
	/** Bringing it in: once it's this far from its house he comes for it; it's his once this near him; the handing over (ticks). */
	static final double AWAY_FROM_HOME = 40.0, HANDED = 3.0;
	static final int HANDING = 100;
	/** Lost: nowhere to be found this long (seconds) with you this near its house. */
	static final int LOST_SECONDS = 30;
	static final double LOST_NEAR = 48.0;

	/** A beat one fighter is on. */
	private static final class Beat {
		final String op;
		int seconds, lastSeen = -1000, asked = -1000, missing;
		@Nullable String result;
		@Nullable LivingEntity tinkerer;
		long handedAt = -1L;

		Beat(String op) {
			this.op = op;
		}
	}

	private static final Map<UUID, Beat> BEATS = new HashMap<>();

	private ZFighterChildren() {
	}

	static void init() {
		ServerTickEvents.END_SERVER_TICK.register(ZFighterChildren::tick);
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> BEATS.clear());
	}

	static boolean op(String op) {
		return op.startsWith("tc_");
	}

	// ---- the start ----------------------------------------------------------------------------------------------------

	/** (ZFighterInvasions) {@code player} held a town against the android legion: the Tinkerer may ask them, next time. */
	static void heldLegion(ServerPlayer player) {
		if (Powers.has(player, ZFighterPower.INSTANCE)) {
			ZFighterMemory.note(player, LEGION, "1");
		}
	}

	/** Every two seconds: a fighter he's rebuilt (or who held against his legion) near the Tinkerer by day is asked. */
	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % 40 != 0 || !ZFighterKingdoms.present()) {
			return;
		}
		ServerLevel level = server.overworld();
		if (level.isDarkOutside()) {
			return;
		}
		for (ServerPlayer player : level.players()) {
			if (!ZFighterMemory.note(player, STATE).isEmpty() || !Powers.has(player, ZFighterPower.INSTANCE)
				|| !ZFighterAndroid.android(player) && ZFighterMemory.note(player, LEGION).isEmpty()) {
				continue;
			}
			List<Mob> near = level.getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(ASKS_NEAR),
				e -> e.isAlive() && e.entityTags().contains(ZFighterAndroid.TAG));
			if (!near.isEmpty() && ZFighterKingdoms.foundTale(player, TALE, near.getFirst())) {
				ZFighterMemory.note(player, STATE, "on");
			}
		}
	}

	// ---- the tale's steps ---------------------------------------------------------------------------------------------

	static void begin(ServerPlayer player, String op, String arg) {
		Beat b = new Beat(op);
		BEATS.put(player.getUUID(), b);
		ServerLevel level = player.level();
		switch (op) {
			case "tc_spot" -> place(player);
			case "tc_follow" -> {
				Entity unit = unit(player);
				if (unit != null) {
					KingdomsCompat.call("BioFarmhand", "tailed", new Class<?>[] {Entity.class}, null, unit);
				}
			}
			case "tc_bring" -> {
				Entity unit = unit(player);
				if (unit != null) {
					KingdomsCompat.call("BioFarmhand", "callable", new Class<?>[] {Entity.class, UUID.class}, null, unit, player.getUUID());
				}
				player.sendOverlayMessage(Component.translatable("beats.jaymospowers.children.hail_it"));
			}
			case "tc_leave" -> {
				Entity unit = unit(player);
				if (unit != null) {
					KingdomsCompat.call("BioFarmhand", "settle", new Class<?>[] {Entity.class, UUID.class}, null, unit, player.getUUID());
				}
				LivingEntity tinkerer = nearestTinkerer(level, player.position(), 24.0);
				if (tinkerer != null) {
					ZFighterKingdoms.say(tinkerer, Component.translatable("beats.jaymospowers.children.grumble"), COLOR, 24.0);
				}
				ZFighterMemory.note(player, FATE, "left");
			}
			default -> {
			}
		}
	}

	static @Nullable String check(ServerPlayer player, String op, String arg) {
		Beat b = BEATS.get(player.getUUID());
		if (b == null || !b.op.equals(op)) {
			begin(player, op, arg);
			b = BEATS.get(player.getUUID());
		}
		b.seconds++;
		if (b.result == null) {
			b.result = switch (op) {
				case "tc_spot" -> spot(player, b);
				case "tc_follow" -> follow(player, b);
				case "tc_meet" -> meet(player, b);
				case "tc_bring" -> bring(player, b);
				case "tc_leave" -> "left";
				default -> "none";
			};
		}
		if (b.result != null) {
			BEATS.remove(player.getUUID());
			if (b.result.equals("left") || b.result.equals("brought") || b.result.equals("lost")) {
				// (told: the Tinkerer won't ask again)
				ZFighterMemory.note(player, STATE, "done");
			}
			return b.result;
		}
		return null;
	}

	// ---- TC1: by the road -----------------------------------------------------------------------------------------------

	/** Where it's been seen: a farm by the town nearest {@code player}, its spot by the road, and where its house will stand. */
	private static void place(ServerPlayer player) {
		if (!ZFighterMemory.note(player, FIELD).isEmpty()) {
			return;
		}
		ServerLevel level = player.level();
		BlockPos town = null;
		double best = Double.MAX_VALUE;
		for (ZFighterKingdoms.Settlement s : ZFighterKingdoms.settlements(level.getServer())) {
			double d = s.seat().distSqr(player.blockPosition());
			if (d < best) {
				best = d;
				town = s.seat();
			}
		}
		if (town == null || !Loaded.made(level, town)) {
			// (the town's land isn't there to read yet: looked at again as the step goes on)
			return;
		}
		BlockPos field = ZFighterFullMoon.fieldNear(level, town);
		if (field == null) {
			return;
		}
		BlockPos road = road(level, field, town);
		if (road == null) {
			// (the ground by the road isn't made yet: looked at again as the step goes on)
			return;
		}
		ZFighterMemory.note(player, FIELD, Long.toString(field.asLong()));
		ZFighterMemory.note(player, ROAD, Long.toString(road.asLong()));
	}

	/**
	 * Its spot by the road: the path nearest the field, or else partway from the field towards the town; null while that
	 * spot's land isn't made (its height can't be read yet, and the spot is kept for good).
	 */
	private static @Nullable BlockPos road(ServerLevel level, BlockPos field, BlockPos town) {
		BlockPos best = null;
		double bestD = Double.MAX_VALUE;
		for (int dx = -40; dx <= 40; dx += 2) {
			for (int dz = -40; dz <= 40; dz += 2) {
				BlockPos column = field.offset(dx, 0, dz);
				if (!Loaded.made(level, column)) {
					continue;
				}
				BlockPos top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column);
				double d = column.distSqr(field);
				if (level.getBlockState(top.below()).is(Blocks.DIRT_PATH) && d > 12 * 12 && d < bestD) {
					bestD = d;
					best = top;
				}
			}
		}
		if (best != null) {
			return best;
		}
		Vec3 dir = Vec3.atCenterOf(town).subtract(Vec3.atCenterOf(field));
		dir = dir.horizontalDistance() < 1.0 ? new Vec3(1.0, 0.0, 0.0) : new Vec3(dir.x, 0.0, dir.z).normalize();
		BlockPos partway = BlockPos.containing(Vec3.atCenterOf(field).add(dir.scale(20.0)));
		return Loaded.made(level, partway) ? level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, partway) : null;
	}

	/** Where its house stands: flat open ground 8 to 16 blocks from the field (the 4 by 4's corner), or null. */
	private static @Nullable BlockPos houseSpot(ServerLevel level, BlockPos field) {
		for (int r = 8; r <= 16; r += 2) {
			for (int i = 0; i < 16; i++) {
				double a = Math.PI * 2.0 * i / 16.0;
				BlockPos corner = Loaded.top(level, Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
					field.offset((int)Math.round(Math.cos(a) * r), 0, (int)Math.round(Math.sin(a) * r)));
				if (flat(level, corner)) {
					return corner;
				}
			}
		}
		return null;
	}

	/** A 4 by 4 of firm, dry, open ground at {@code corner}'s height (a block's give either way), no farmland or path. */
	private static boolean flat(ServerLevel level, BlockPos corner) {
		for (int x = 0; x < 4; x++) {
			for (int z = 0; z < 4; z++) {
				BlockPos column = corner.offset(x, 0, z);
				if (!Loaded.made(level, column)) {
					return false;
				}
				BlockPos top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column);
				if (Math.abs(top.getY() - corner.getY()) > 1 || !level.getFluidState(top.below()).isEmpty()
					|| !level.getBlockState(top.below()).isSolid() || level.getBlockState(top.below()).is(Blocks.FARMLAND)
					|| level.getBlockState(top.below()).is(Blocks.DIRT_PATH)) {
					return false;
				}
			}
		}
		return true;
	}

	/** (TC1) Out to find it: it's set out once you come near its farm, felt now and then until then, and found once seen. */
	private static @Nullable String spot(ServerPlayer player, Beat b) {
		ServerLevel level = player.level();
		if (level != level.getServer().overworld()) {
			return null;
		}
		BlockPos field = noted(player, FIELD), road = noted(player, ROAD);
		if (field == null || road == null) {
			if (b.seconds % 30 == 0) {
				place(player);
			}
			return null;
		}
		Entity unit = unit(player);
		if (unit == null && ZFighterMemory.note(player, UNIT).isEmpty() && player.blockPosition().distSqr(field) < SET_OUT_NEAR * SET_OUT_NEAR
			&& Loaded.made(level, road) && Loaded.made(level, field)) {
			BlockPos corner = houseSpot(level, field);
			if (corner != null && KingdomsCompat.call("BioFarmhand", "spawn", new Class<?>[] {ServerLevel.class, BlockPos.class, BlockPos.class, BlockPos.class},
				null, level, field, road, corner) instanceof LivingEntity made) {
				ZFighterMemory.note(player, UNIT, made.getUUID().toString());
				ZFighterMemory.note(player, HOUSE, Long.toString(corner.asLong()));
				unit = made;
			}
		}
		if (b.seconds % (FELT_EVERY / 20) == 1) {
			// (felt, the way any power is: a made thing of every blood but two)
			ZFighterScenes.sense(player, unit != null ? unit.position() : Vec3.atCenterOf(road), 0.35F, false);
		}
		if (unit != null && player.distanceTo(unit) <= FOUND_NEAR && player.hasLineOfSight(unit)) {
			ZFighterScenes.glance(player, unit);
			return "found";
		}
		return null;
	}

	// ---- TC2: following it --------------------------------------------------------------------------------------------

	/** (TC2) Following it unseen to where it sleeps. */
	private static @Nullable String follow(ServerPlayer player, Beat b) {
		Entity unit = unit(player);
		if (unit == null || unit.level() != player.level()) {
			return null;
		}
		if (seen(player, unit)) {
			if (b.seconds - b.lastSeen > SPOOKED / 20) {
				KingdomsCompat.call("BioFarmhand", "spooked", new Class<?>[] {Entity.class, net.minecraft.world.entity.player.Player.class, int.class}, null,
					unit, player, SPOOKED);
				player.sendOverlayMessage(Component.translatable("beats.jaymospowers.children.seen"));
			}
			b.lastSeen = b.seconds;
			return null;
		}
		BlockPos house = KingdomsCompat.call("BioFarmhand", "houseOf", new Class<?>[] {Entity.class}, null, unit) instanceof BlockPos p ? p : null;
		boolean home = Boolean.TRUE.equals(KingdomsCompat.call("BioFarmhand", "home", new Class<?>[] {Entity.class}, false, unit));
		if (home && house != null && player.level().isDarkOutside() && player.distanceToSqr(Vec3.atCenterOf(house)) <= HOME_NEAR * HOME_NEAR
			&& b.seconds - b.lastSeen >= UNSEEN_SECONDS) {
			ZFighterScenes.look(player, Vec3.atCenterOf(house).add(0.0, 4.0, 0.0), 60);
			return "home";
		}
		return null;
	}

	/** Whether the unit sees {@code player} following it: near, in front of it, in its sight (half as near if they sneak). */
	private static boolean seen(ServerPlayer player, Entity unit) {
		double near = player.isShiftKeyDown() ? SEEN_NEAR * 0.5 : SEEN_NEAR;
		if (player.distanceTo(unit) > near || !(unit instanceof LivingEntity living) || !living.hasLineOfSight(player)) {
			return false;
		}
		Vec3 facing = Vec3.directionFromRotation(0.0F, living.getYHeadRot());
		Vec3 to = player.position().subtract(unit.position());
		to = new Vec3(to.x, 0.0, to.z);
		if (to.lengthSqr() < 1.0E-4) {
			return true;
		}
		double cos = facing.dot(to.normalize());
		return cos >= Math.cos(Math.toRadians(SEEN_ANGLE));
	}

	// ---- TC3: the Tinkerer, and what's done with it -------------------------------------------------------------------

	/** (TC3) The Tinkerer turns up to hear it, and asks: bring it in, or leave it be? */
	private static @Nullable String meet(ServerPlayer player, Beat b) {
		ServerLevel level = player.level();
		if (level != level.getServer().overworld()) {
			return null;
		}
		if (b.tinkerer == null || !b.tinkerer.isAlive() || b.tinkerer.isRemoved()) {
			b.tinkerer = comes(player, TINKERER_OFF);
			b.asked = -1000;
			return null;
		}
		LivingEntity tinkerer = b.tinkerer;
		if (player.distanceTo(tinkerer) > ASKS_NEAR || b.seconds - b.asked < ASK_AGAIN) {
			return null;
		}
		b.asked = b.seconds;
		ZFighterNpcs.ask(player, tinkerer, Component.translatable("beats.jaymospowers.children.ask"), List.of(
			ZFighterNpcs.Option.of("beats.jaymospowers.children.ask.bring", true, () -> {
				ZFighterKingdoms.say(tinkerer, Component.translatable("beats.jaymospowers.children.bring"), COLOR, 24.0);
				b.result = "bring";
			}),
			ZFighterNpcs.Option.of("beats.jaymospowers.children.ask.leave", true, () -> {
				b.result = "leave";
			})));
		return null;
	}

	/** The Tinkerer, come by himself: set down {@code off} blocks in front of {@code player}, there a while, glanced at. */
	private static @Nullable LivingEntity comes(ServerPlayer player, double off) {
		ServerLevel level = player.level();
		Vec3 ahead = player.position().add(Vec3.directionFromRotation(0.0F, player.getYRot()).scale(off));
		BlockPos at = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, BlockPos.containing(ahead));
		float yaw = player.getYRot() + 180.0F;
		Entity made = ZFighterAndroid.tinkerer(level, Vec3.atBottomCenterOf(at), yaw);
		if (!(made instanceof LivingEntity tinkerer)) {
			return null;
		}
		tinkerer.addTag(ZFighterAndroid.UNTIL_TAG + (level.getGameTime() + TINKERER_STAYS));
		level.sendParticles(ParticleTypes.CLOUD, at.getX() + 0.5, at.getY() + 0.5, at.getZ() + 0.5, 12, 0.3, 0.4, 0.3, 0.02);
		ZFighterScenes.glance(player, tinkerer);
		return tinkerer;
	}

	/** (TC3) Bringing it in: once it follows you away from its farm, he comes for it, and takes it. */
	private static @Nullable String bring(ServerPlayer player, Beat b) {
		ServerLevel level = player.level();
		Entity unit = unit(player);
		BlockPos house = noted(player, HOUSE);
		if (unit == null) {
			// (gone: killed, or never to be found again)
			if (house != null && level.hasChunkAt(house) && player.distanceToSqr(Vec3.atCenterOf(house)) <= LOST_NEAR * LOST_NEAR && ++b.missing >= LOST_SECONDS) {
				ZFighterMemory.note(player, FATE, "lost");
				return "lost";
			}
			return null;
		}
		b.missing = 0;
		if (b.handedAt >= 0) {
			if (level.getGameTime() - b.handedAt < HANDING || b.tinkerer == null) {
				return null;
			}
			// handed over: he takes it back with him, for its parts
			LivingEntity tinkerer = b.tinkerer;
			level.sendParticles(ParticleTypes.CLOUD, unit.getX(), unit.getY() + 0.8, unit.getZ(), 16, 0.3, 0.5, 0.3, 0.02);
			level.playSound(null, unit.getX(), unit.getY(), unit.getZ(), SoundEvents.BEACON_DEACTIVATE, SoundSource.NEUTRAL, 0.8F, 1.2F);
			unit.discard();
			ZFighterKingdoms.say(tinkerer, Component.translatable("beats.jaymospowers.children.taken"), COLOR, 24.0);
			ZFighterMemory.note(player, FATE, "brought");
			if (ZFighterAndroid.android(player)) {
				// (already rebuilt: some of it goes into you now, and he says so)
				ZFighterSagaBeats.later(80, () -> pride(player, tinkerer));
			}
			return "brought";
		}
		Object led = KingdomsCompat.call("BioFarmhand", "following", new Class<?>[] {Entity.class}, null, unit);
		if (!player.getUUID().equals(led)) {
			return null;
		}
		if (b.tinkerer == null || !b.tinkerer.isAlive() || b.tinkerer.isRemoved()) {
			if (house == null || unit.distanceToSqr(Vec3.atCenterOf(house)) >= AWAY_FROM_HOME * AWAY_FROM_HOME) {
				b.tinkerer = comes(player, 10.0);
				if (b.tinkerer != null) {
					ZFighterKingdoms.say(b.tinkerer, Component.translatable("beats.jaymospowers.children.there"), COLOR, 24.0);
				}
			}
			return null;
		}
		if (unit.distanceTo(b.tinkerer) <= HANDED * 2.0) {
			KingdomsCompat.call("BioFarmhand", "taken", new Class<?>[] {Entity.class, Entity.class}, null, unit, b.tinkerer);
			b.handedAt = level.getGameTime();
		}
		return null;
	}

	// ---- TC4 -----------------------------------------------------------------------------------------------------------

	/** (ZFighterInvasions, the android legion's tyrant landing) every farmhand let be near {@code seat} turns on the legion. */
	static void legion(ServerLevel level, BlockPos seat, double line, List<UUID> invaders) {
		KingdomsCompat.call("BioFarmhand", "turn", new Class<?>[] {ServerLevel.class, BlockPos.class, double.class, List.class}, 0, level, seat, line,
			invaders);
	}

	/** (ZFighterAndroid, rebuilt) one brought in is in the rebuild: the Tinkerer near says so, with pride. */
	static void rebuilt(ServerPlayer player) {
		if (!"brought".equals(ZFighterMemory.note(player, FATE))) {
			return;
		}
		LivingEntity tinkerer = nearestTinkerer(player.level(), player.position(), 16.0);
		if (tinkerer != null) {
			ZFighterSagaBeats.later(60, () -> pride(player, tinkerer));
		}
	}

	private static void pride(ServerPlayer player, LivingEntity tinkerer) {
		if (!ZFighterMemory.note(player, PRIDE).isEmpty() || !tinkerer.isAlive()) {
			return;
		}
		ZFighterMemory.note(player, PRIDE, "1");
		ZFighterKingdoms.say(tinkerer, Component.translatable("beats.jaymospowers.children.pride"), COLOR, 24.0);
	}

	// ---- places and people --------------------------------------------------------------------------------------------

	private static @Nullable Entity unit(ServerPlayer player) {
		String id = ZFighterMemory.note(player, UNIT);
		if (id.isEmpty()) {
			return null;
		}
		try {
			Entity e = player.level().getServer().overworld().getEntity(UUID.fromString(id));
			return e != null && e.isAlive() ? e : null;
		} catch (IllegalArgumentException e) {
			return null;
		}
	}

	private static @Nullable LivingEntity nearestTinkerer(ServerLevel level, Vec3 at, double range) {
		LivingEntity best = null;
		double bestD = range * range;
		for (Mob m : level.getEntitiesOfClass(Mob.class, new AABB(BlockPos.containing(at)).inflate(range),
			e -> e.isAlive() && e.entityTags().contains(ZFighterAndroid.TAG))) {
			double d = m.distanceToSqr(at);
			if (d < bestD) {
				bestD = d;
				best = m;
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
}

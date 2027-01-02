package com.jaymoskingdoms;

import com.jaymoskingdoms.fight.tactics.Comrades;
import com.mojang.math.Transformation;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

/**
 * A town that has lost people, and a peaceful death (Andy's picks f1 and f2, 2026-12-19, after Ardenstead's dead lay where
 * they fell and life went on round them):
 * <ul>
 * <li><b>Shaken for a day</b> (f1): a townsperson killed in a town's land leaves it shaken till the same hour tomorrow
 * ({@link #SHAKEN_TICKS}). It's talked of: word of it ({@code town_bloodshed}, {@link RoadWord}) that anyone there knows at once
 * and gives on the hail wheel's "Any news?". Nobody comes over to a player with a bout, gossip or a deal within
 * {@link #HUSH} of where someone died that day, nor of a body ({@link #hushed}, {@link Approaches}).</li>
 * <li><b>The vigil</b> (f1, f2): the dead's family (MCA's tree; at most {@link #KIN_MOST}) come to the body once it's quiet
 * there, kneel by it a while ({@link #VIGIL_TICKS}) and weep; the bearers ({@link Bearers}) wait till they're done, or till
 * {@link #GATHER_TICKS} have passed with nobody come.</li>
 * <li><b>A peaceful death</b> (f2): one who died of their years ({@link OldAge}) in their bed is laid out on it; anywhere,
 * they're covered with a sheet ({@link #SHROUD_TAG}, a pale cloth shape over the body that goes when the body does). No
 * blood: nothing struck them. Their family gathers as above before the bearers come.</li>
 * </ul>
 * Nothing but the word is saved: a vigil or a sheet lasts while the town is about a player.
 */
final class Vigils {
	/** How long a town stays shaken (ticks: a day); nobody approaches a player this near a death of that day, or a body. */
	static final long SHAKEN_TICKS = 24000L;
	static final double HUSH = 32.0, BODY_HUSH = 24.0;
	/** The family: at most this many come, from this far. */
	static final int KIN_MOST = 4;
	static final double KIN_REACH = 96.0;
	/** How long they kneel; how long the bearers wait for them to come; the body is looked for this long after the death. */
	static final long VIGIL_TICKS = 20L * 40, GATHER_TICKS = 20L * 120, FIND_TICKS = 20L * 10;
	/** Looked at this often (ticks); a tear this often; a line once. */
	static final int EVERY = 10, TEAR_EVERY = 40;
	static final int LINES = 4;
	static final double SAY_RANGE = 12.0, BODY_FIND = 4.0, KNEEL_AT = 1.8;
	static final float WALK = 0.5F;
	/** The sheet over a peaceful death. */
	static final String SHROUD_TAG = "jaymoskingdoms.shroud";

	private record Death(ResourceKey<Level> dimension, Vec3 at, long until) {
	}

	private static final class Vigil {
		final UUID dead;
		final String name;
		final ResourceKey<Level> dimension;
		final Vec3 at;
		final List<UUID> kin;
		final long since;
		final boolean peaceful;
		final @Nullable BlockPos bed;
		@Nullable UUID body, shroud;
		@Nullable Vec3 laid;
		long firstKnelt = -1L;
		final Set<UUID> knelt = new HashSet<>();

		Vigil(UUID dead, String name, ResourceKey<Level> dimension, Vec3 at, List<UUID> kin, long since, boolean peaceful, @Nullable BlockPos bed) {
			this.dead = dead;
			this.name = name;
			this.dimension = dimension;
			this.at = at;
			this.kin = kin;
			this.since = since;
			this.peaceful = peaceful;
			this.bed = bed;
		}
	}

	private static final List<Death> DEATHS = new ArrayList<>();
	private static final Map<UUID, Vigil> VIGILS = new HashMap<>();
	/** Bodies whose vigil is on: the bearers wait. */
	private static final Map<UUID, Vigil> BY_BODY = new HashMap<>();
	private static final Set<UUID> SHROUDS = new HashSet<>();
	/** Who died peacefully, and in which bed (if any), noted just before they died. */
	private static final Map<UUID, @Nullable BlockPos> PEACEFUL = new HashMap<>();

	private Vigils() {
	}

	static void register() {
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (entity.level() instanceof ServerLevel level && entity instanceof Villager v && !Assassins.is(v)) {
				died(level, v, source.getEntity());
			}
		});
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			// (a sheet left from before a restart, its body's vigil gone with it)
			if (entity instanceof Display.BlockDisplay && entity.entityTags().contains(SHROUD_TAG) && !SHROUDS.contains(entity.getUUID())) {
				entity.discard();
			}
		});
		ServerTickEvents.END_SERVER_TICK.register(Vigils::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			DEATHS.clear();
			VIGILS.clear();
			BY_BODY.clear();
			SHROUDS.clear();
			PEACEFUL.clear();
		});
	}

	/** {@code mob} dies of their years now ({@link OldAge}): laid out on their bed if they're in it. Call just before they die. */
	static void peaceful(PathfinderMob mob) {
		PEACEFUL.put(mob.getUUID(), mob.getSleepingPos().orElse(null));
	}

	/** {@code who} is one of a family keeping a vigil by their dead, or on their way to. */
	static boolean attending(UUID who) {
		for (Vigil vg : BY_BODY.values()) {
			if (vg.kin.contains(who)) {
				return true;
			}
		}
		return false;
	}

	/** The bearers leave {@code body} be: its family are by it, or on their way. */
	static boolean keeping(UUID body) {
		return BY_BODY.containsKey(body);
	}

	/**
	 * (f1) Nobody comes over with a bout, gossip or a deal at {@code at}: someone of the town died near here today, or a body
	 * lies near.
	 */
	static boolean hushed(ServerLevel level, Vec3 at) {
		long now = level.getGameTime();
		for (Death d : DEATHS) {
			if (d.dimension().equals(level.dimension()) && d.until() > now && d.at().distanceToSqr(at) < HUSH * HUSH) {
				return true;
			}
		}
		return !level.getEntities((Entity)null, new AABB(BlockPos.containing(at)).inflate(BODY_HUSH),
			e -> e.isAlive() && DeadBodies.isVillagerBody(e) && !Panics.peacefulBody(e)).isEmpty();
	}

	private static void died(ServerLevel level, Villager v, @Nullable Entity by) {
		long now = level.getGameTime();
		boolean peaceful = PEACEFUL.containsKey(v.getUUID());
		BlockPos bed = PEACEFUL.remove(v.getUUID());
		if (!peaceful && by != null && Theft.lawAt(level, v.blockPosition()) instanceof Faction town) {
			// (f1) killed in a town's land: it's shaken for a day, and talked of
			DEATHS.removeIf(d -> d.until() < now);
			DEATHS.add(new Death(level.dimension(), v.position(), now + SHAKEN_TICKS));
			int fell = (int)DEATHS.stream().filter(d -> d.dimension().equals(level.dimension()) && d.at().distanceToSqr(v.position()) < HUSH * HUSH).count();
			if (fell == 1 || fell % 3 == 0) {
				RoadWord.word(level, "town_bloodshed", "", "", "", "", v.blockPosition(), fell);
			}
			JaymosKingdoms.LOGGER.info("[vigil] {} killed in {}'s land: the town is shaken ({} dead near today)", v.getName().getString(), town.name(), fell);
		}
		List<UUID> kin = new ArrayList<>();
		for (String[] f : McaCompat.family(v)) {
			if (kin.size() >= KIN_MOST) {
				break;
			}
			try {
				UUID id = UUID.fromString(f[0]);
				if (level.getEntity(id) instanceof Villager k && k.isAlive() && k.distanceToSqr(v) < KIN_REACH * KIN_REACH) {
					kin.add(id);
				}
			} catch (IllegalArgumentException ignored) {
				// (not one of the living, or no UUID)
			}
		}
		if (kin.isEmpty() && !peaceful) {
			return;
		}
		VIGILS.put(v.getUUID(), new Vigil(v.getUUID(), v.getName().getString(), level.dimension(), v.position(), kin, now, peaceful, bed));
	}

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % EVERY != 0 || VIGILS.isEmpty() && SHROUDS.isEmpty()) {
			return;
		}
		for (Vigil vg : new ArrayList<>(VIGILS.values())) {
			ServerLevel level = server.getLevel(vg.dimension);
			if (level == null) {
				end(null, vg);
				continue;
			}
			step(level, vg, level.getGameTime());
		}
	}

	private static void step(ServerLevel level, Vigil vg, long now) {
		Entity body = vg.body == null ? null : level.getEntity(vg.body);
		if (vg.body == null) {
			body = find(level, vg);
			if (body == null) {
				if (now - vg.since > FIND_TICKS) {
					end(level, vg);
				}
				return;
			}
			vg.body = body.getUUID();
			BY_BODY.put(vg.body, vg);
			if (vg.peaceful) {
				layOut(level, vg, body);
			}
		}
		if (body == null || !body.isAlive() || vg.kin.isEmpty() && !vg.peaceful) {
			// (taken up by the bearers, or gone)
			end(level, vg);
			return;
		}
		if (vg.laid != null && body.position().distanceToSqr(vg.laid) > 1.5 * 1.5) {
			// (taken up and carried off: the sheet is left with nobody under it, so it goes)
			end(level, vg);
			return;
		}
		boolean done = vg.firstKnelt >= 0 ? now - vg.firstKnelt >= VIGIL_TICKS : now - vg.since >= GATHER_TICKS;
		if (done || vg.kin.isEmpty()) {
			// (the bearers may come: the family are done, or nobody came; a sheet stays on till the body goes)
			BY_BODY.remove(vg.body);
			release(level, vg);
			if (vg.shroud == null) {
				VIGILS.remove(vg.dead);
			}
			vg.kin.clear();
			return;
		}
		if (!calm(level, body)) {
			return;
		}
		int n = 0;
		for (UUID id : vg.kin) {
			n++;
			if (!(level.getEntity(id) instanceof Villager k) || !k.isAlive() || k.isSleeping() || Downed.isDowned(k) || Frights.afraid(k.getUUID())
				|| Panics.hiding(k) || Comrades.target(k) != null || Captives.bound(k) || Arrests.held(k)) {
				continue;
			}
			Vec3 spot = body.position().add(Direction.from2DDataValue(n % 4).getUnitVec3().scale(1.2));
			if (k.position().distanceToSqr(spot) > KNEEL_AT * KNEEL_AT) {
				if (k.getNavigation().isDone() || level.getServer().getTickCount() % 40 == 0) {
					Undertakers.walk(k, BlockPos.containing(spot));
				}
				continue;
			}
			k.getNavigation().stop();
			k.setPose(Pose.CROUCHING);
			k.getLookControl().setLookAt(body.getX(), body.getY() + 0.2, body.getZ());
			if (vg.knelt.add(id)) {
				if (vg.firstKnelt < 0) {
					vg.firstKnelt = now;
				}
				Speech.say(level, k, Component.translatable("vigil.jaymoskingdoms." + (vg.peaceful ? "peaceful" : "killed") + "." + level.getRandom().nextInt(LINES),
					vg.name), Speech.WHITE, SAY_RANGE);
			}
			if (now % TEAR_EVERY < EVERY) {
				Vec3 eyes = k.getEyePosition();
				level.sendParticles(ParticleTypes.FALLING_WATER, eyes.x, eyes.y - 0.05, eyes.z, 2, 0.12, 0.02, 0.12, 0.0);
				level.playSound(null, k.blockPosition(), SoundEvents.VILLAGER_AMBIENT, SoundSource.NEUTRAL, 0.4F, 0.6F);
			}
		}
	}

	/** Quiet by the body: no panic, no monster near, no blood lately. */
	private static boolean calm(ServerLevel level, Entity body) {
		return !Panics.inPanic(level, body.position()) && !Frights.dangerAt(level, body.blockPosition(), 16.0);
	}

	private static @Nullable Entity find(ServerLevel level, Vigil vg) {
		for (Entity e : level.getEntities((Entity)null, new AABB(BlockPos.containing(vg.at)).inflate(BODY_FIND), e -> e.isAlive() && DeadBodies.isBody(e))) {
			if (DeadBodies.owner(e).map(vg.dead::equals).orElse(false)) {
				return e;
			}
		}
		return null;
	}

	/** (f2) On the bed they died in, if they did; and a sheet over them. */
	private static void layOut(ServerLevel level, Vigil vg, Entity body) {
		float yaw = body.getYRot();
		if (vg.bed != null) {
			BlockState bed = level.getBlockState(vg.bed);
			if (bed.getBlock() instanceof BedBlock) {
				Direction facing = bed.getValue(BedBlock.FACING);
				// (the head on the pillow, the body along the bed)
				Vec3 on = Vec3.atBottomCenterOf(vg.bed).add(facing.getOpposite().getUnitVec3().scale(0.5)).add(0.0, 0.5625, 0.0);
				yaw = facing.getOpposite().toYRot();
				body.snapTo(on.x, on.y, on.z, yaw, 0.0F);
			}
		}
		Display.BlockDisplay sheet = new Display.BlockDisplay(EntityTypes.BLOCK_DISPLAY, level);
		sheet.setBlockState(Blocks.WOOL.pick(DyeColor.WHITE).defaultBlockState());
		sheet.addTag(SHROUD_TAG);
		sheet.snapTo(body.getX(), body.getY(), body.getZ(), yaw, 0.0F);
		// (a pale cloth laid over a body lying down: low, as long as a person)
		Quaternionf turn = new Quaternionf().rotateY((float)Math.toRadians(-yaw));
		sheet.setTransformation(new Transformation(new Vector3f(-0.35F, 0.12F, -0.9F).rotate(turn), turn, new Vector3f(0.7F, 0.16F, 1.8F), new Quaternionf()));
		vg.laid = body.position();
		if (level.addFreshEntity(sheet)) {
			vg.shroud = sheet.getUUID();
			SHROUDS.add(sheet.getUUID());
		}
		level.sendParticles(ParticleTypes.END_ROD, body.getX(), body.getY() + 0.5, body.getZ(), 4, 0.3, 0.2, 0.3, 0.01);
	}

	private static void release(@Nullable ServerLevel level, Vigil vg) {
		if (level == null) {
			return;
		}
		for (UUID id : vg.knelt) {
			if (level.getEntity(id) instanceof Villager k && k.getPose() == Pose.CROUCHING) {
				k.setPose(Pose.STANDING);
			}
		}
		vg.knelt.clear();
	}

	private static void end(@Nullable ServerLevel level, Vigil vg) {
		VIGILS.remove(vg.dead);
		if (vg.body != null) {
			BY_BODY.remove(vg.body);
		}
		release(level, vg);
		if (vg.shroud != null) {
			SHROUDS.remove(vg.shroud);
			if (level != null && level.getEntity(vg.shroud) instanceof Display.BlockDisplay sheet) {
				sheet.discard();
			}
		}
	}
}

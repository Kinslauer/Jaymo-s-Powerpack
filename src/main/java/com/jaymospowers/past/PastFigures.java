package com.jaymospowers.past;

import com.jaymospowers.compat.KingdomsCompat;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.loot.v3.LootTableEvents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Who you meet in a past day (Andy's picks, 2026-12-29): the pale figures of the players, walking where they walked that day at that time of
 * day; the townspeople, going about it as they did; and at night, real monsters. The figures can't be talked to, traded with or hurt. The
 * monsters can kill you, and drop nothing.
 * <p>
 * Where everybody went is written down as the day goes by ({@link PastDays} for players, {@link #note} for townspeople, who are only seen while a
 * player's near).
 */
public final class PastFigures {
	// ---- tuning ----
	/** How often townspeople are noted (ticks), how far from a player (blocks), how far they must have gone, and how often their faces are looked at again. */
	private static final int NOTES = 100, FACES = 2400;
	private static final double NOTED = 64.0, WENT = 1.0;
	/** Figures are moved this often (ticks), seen from this far off (blocks), and there are this many at most in a day. */
	private static final int MOVES = 2, MOST = 48;
	private static final double SEEN = 72.0;
	/** Between two notes further apart than this they stood still until the last moment (ticks); and this long after their last, they're gone. */
	private static final int PLAYER_GAP = 60, FOLK_GAP = 400, LINGERS = 1200;
	private static final int DAY = 24000;

	/** Somebody of that day: where they went, in order of the clock. */
	private static final class Figure {
		final UUID id;
		/** A townsperson's face; null: a player. */
		final @Nullable CompoundTag face;
		final List<PastStore.Step> steps;
		int at;
		@Nullable LivingEntity body;

		Figure(UUID id, @Nullable CompoundTag face, List<PastStore.Step> steps) {
			this.id = id;
			this.face = face;
			this.steps = steps;
		}
	}

	private static final List<List<Figure>> CASTS = new ArrayList<>(List.of(List.of(), List.of()));
	/** Townspeople about now: when their face is looked at next, what it was, and where they were last noted. */
	private static final Map<UUID, Integer> LOOK_AGAIN = new HashMap<>();
	private static final Map<UUID, Vec3> LAST = new HashMap<>();
	/** The figure being put in the world right now. */
	private static boolean making;

	private PastFigures() {
	}

	static void init() {
		PastShade.init();
		UseEntityCallback.EVENT.register((player, level, hand, entity, hit) -> figure(entity) ? InteractionResult.FAIL : InteractionResult.PASS);
		AttackEntityCallback.EVENT.register((player, level, hand, entity, hit) -> figure(entity) ? InteractionResult.FAIL : InteractionResult.PASS);
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (!PastVisits.LEVELS.contains(level.dimension())) {
				return;
			}
			if (figure(entity) && !making) {
				// (one that was saved with its chunk: whoever it was is made again)
				level.getServer().execute(entity::discard);
			} else if (entity instanceof Mob mob && entity instanceof Enemy) {
				mob.skipDropExperience();
				for (EquipmentSlot slot : EquipmentSlot.values()) {
					mob.setDropChance(slot, 0.0F);
				}
			}
		});
		LootTableEvents.MODIFY_DROPS.register((table, context, drops) -> {
			if (PastVisits.LEVELS.contains(context.getLevel().dimension()) && context.getOptional(LootContextParams.THIS_ENTITY) instanceof Enemy) {
				drops.clear();
			}
		});
	}

	/** Whether {@code entity} is one of these. */
	public static boolean figure(Entity entity) {
		return entity instanceof PastShade || PastVisits.LEVELS.contains(entity.level().dimension()) && entity.entityTags().contains("jaymospowers_past_folk");
	}

	// ---------------------------------------------------------------- written down

	/** The townspeople near players, on {@code day}. */
	static void note(MinecraftServer server, PastStore store, int day) {
		int now = server.getTickCount();
		if (now % NOTES != 0) {
			return;
		}
		int clock = (int) server.overworld().getOverworldClockTime();
		Map<UUID, PastStore.Step> steps = new HashMap<>();
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (player.level() != server.overworld()) {
				continue;
			}
			for (Villager one : player.level().getEntitiesOfClass(Villager.class, player.getBoundingBox().inflate(NOTED), v -> v.isAlive() && !steps.containsKey(v.getUUID()))) {
				UUID id = one.getUUID();
				if (LOOK_AGAIN.getOrDefault(id, 0) <= now) {
					LOOK_AGAIN.put(id, now + FACES);
					if (KingdomsCompat.call("PastFolk", "face", new Class<?>[] {Entity.class}, null, one) instanceof CompoundTag face) {
						store.face(id, day, face);
						LAST.putIfAbsent(id, Vec3.ZERO);
					} else {
						LAST.remove(id);
					}
				}
				Vec3 last = LAST.get(id);
				if (last != null && last.distanceToSqr(one.position()) > WENT * WENT) {
					LAST.put(id, one.position());
					steps.put(id, new PastStore.Step(clock, (float) one.getX(), (float) one.getY(), (float) one.getZ(), (byte) Mth.floor(one.getYRot() * 256.0F / 360.0F), (byte) 0,
						(byte) (one.isSleeping() ? PastDays.SLEEPS : PastDays.GROUND)));
				}
			}
		}
		if (!steps.isEmpty()) {
			store.folk(day, steps);
		}
	}

	/** A new day: everybody is noted again, wherever they are. */
	static void turn() {
		LAST.replaceAll((id, last) -> Vec3.ZERO);
	}

	static void forget() {
		LOOK_AGAIN.clear();
		LAST.clear();
		forget(0);
		forget(1);
	}

	// ---------------------------------------------------------------- there again

	/** {@code day} has opened in world {@code slot}: whoever was about that day is looked up. */
	static void open(MinecraftServer server, int slot, int day) {
		PastDays.cast(day).thenAcceptAsync(cast -> {
			if (PastVisits.day(slot) == day) {
				List<Figure> all = new ArrayList<>();
				cast.players().forEach((id, steps) -> all.add(new Figure(id, null, steps)));
				cast.folk().forEach((id, steps) -> {
					CompoundTag face = cast.faces().get(id);
					if (face != null) {
						all.add(new Figure(id, face, steps));
					}
				});
				CASTS.set(slot, all);
			}
		}, server);
	}

	static void forget(int slot) {
		for (Figure figure : CASTS.get(slot)) {
			gone(figure);
		}
		CASTS.set(slot, List.of());
	}

	private static void gone(Figure figure) {
		if (figure.body != null) {
			figure.body.discard();
			figure.body = null;
		}
	}

	/** Everybody in world {@code slot} a step further. */
	static void tick(ServerLevel level, int slot, int shift) {
		if (level.getServer().getTickCount() % MOVES != 0) {
			return;
		}
		int clock = Math.floorMod(level.getServer().overworld().getOverworldClockTime(), DAY), bodies = 0;
		for (Figure figure : CASTS.get(slot)) {
			Vec3 at = where(figure.steps, seek(figure, clock), clock, figure.face == null ? PLAYER_GAP : FOLK_GAP);
			Vec3 here = at == null ? null : at.add(0.0, -16.0 * shift, 0.0);
			boolean seen = here != null && bodies < MOST && here.y >= level.getMinY() && here.y <= level.getMaxY()
				&& level.players().stream().anyMatch(player -> player.distanceToSqr(here) < SEEN * SEEN)
				&& level.getChunkSource().getChunkNow(Mth.floor(here.x) >> 4, Mth.floor(here.z) >> 4) != null;
			if (!seen) {
				gone(figure);
				continue;
			}
			bodies++;
			if (figure.body == null || figure.body.isRemoved()) {
				figure.body = body(level, figure, here);
			}
			if (figure.body != null) {
				move(figure.body, here, figure.steps.get(figure.at), figure.face != null);
			}
		}
	}

	private static @Nullable LivingEntity body(ServerLevel level, Figure figure, Vec3 at) {
		making = true;
		try {
			if (figure.face != null) {
				return KingdomsCompat.call("PastFolk", "figure", new Class<?>[] {ServerLevel.class, Vec3.class, float.class, CompoundTag.class}, null, level, at, 0.0F, figure.face) instanceof LivingEntity body ? body : null;
			}
			PastShade shade = new PastShade(PastShade.TYPE, level);
			shade.of(level.getServer(), figure.id);
			shade.snapTo(at.x, at.y, at.z, 0.0F, 0.0F);
			return level.addFreshEntity(shade) ? shade : null;
		} finally {
			making = false;
		}
	}

	private static void move(LivingEntity body, Vec3 to, PastStore.Step step, boolean ahead) {
		Vec3 way = to.subtract(body.position());
		// (a townsperson's way of looking is only noted now and then: walking, they look where they're going)
		float yaw = ahead && way.horizontalDistanceSqr() > 1.0E-4 ? (float) (Mth.atan2(way.z, way.x) * Mth.RAD_TO_DEG) - 90.0F : step.yaw() * 360.0F / 256.0F;
		body.setPos(to.x, to.y, to.z);
		body.setYRot(Mth.rotLerp(0.4F, body.getYRot(), yaw));
		body.setYHeadRot(body.getYRot());
		body.setYBodyRot(body.getYRot());
		body.setXRot(step.pitch() * 360.0F / 256.0F);
		Pose pose = (step.how() & PastDays.SLEEPS) != 0 ? Pose.SLEEPING : (step.how() & PastDays.SWIMS) != 0 ? Pose.SWIMMING : (step.how() & PastDays.SNEAKS) != 0 ? Pose.CROUCHING : Pose.STANDING;
		if (body.getPose() != pose) {
			body.setPose(pose);
		}
	}

	/** Which of its steps {@code figure} has taken last by {@code clock}, or -1. */
	private static int seek(Figure figure, int clock) {
		List<PastStore.Step> steps = figure.steps;
		if (figure.at < 0 || time(steps.get(figure.at)) > clock) {
			figure.at = 0;
		}
		while (figure.at + 1 < steps.size() && time(steps.get(figure.at + 1)) <= clock) {
			figure.at++;
		}
		if (time(steps.get(figure.at)) > clock) {
			return -1;
		}
		return figure.at;
	}

	private static int time(PastStore.Step step) {
		return Math.floorMod(step.time(), DAY);
	}

	/** Where somebody whose last step was the {@code at}th is at {@code clock}: on the way to the next, or stood still; null if they weren't about. */
	static @Nullable Vec3 where(List<PastStore.Step> steps, int at, int clock, int gap) {
		if (at < 0) {
			return null;
		}
		PastStore.Step last = steps.get(at);
		Vec3 from = new Vec3(last.x(), last.y(), last.z());
		if (at + 1 >= steps.size()) {
			return clock - time(last) > LINGERS ? null : from;
		}
		PastStore.Step next = steps.get(at + 1);
		// (they set off only just in time to be there)
		int leaves = Math.max(time(last), time(next) - gap);
		return clock <= leaves ? from : from.lerp(new Vec3(next.x(), next.y(), next.z()), (clock - leaves) / (double) Math.max(1, time(next) - leaves));
	}
}

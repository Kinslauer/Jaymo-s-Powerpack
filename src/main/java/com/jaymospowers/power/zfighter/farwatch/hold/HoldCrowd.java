package com.jaymospowers.power.zfighter.farwatch.hold;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.compat.KingdomsCompat;
import com.jaymospowers.core.Loaded;
import com.jaymospowers.power.zfighter.PatrolBaton;
import com.jaymospowers.power.zfighter.PatrolDress;
import com.jaymospowers.power.zfighter.ZFighterKingdoms;
import com.jaymospowers.power.zfighter.farwatch.Farwatch;
import com.jaymospowers.power.zfighter.farwatch.hold.HoldPlan.Spot;
import com.jaymospowers.power.zfighter.farwatch.hold.HoldPosts.Doing;
import com.jaymospowers.power.zfighter.farwatch.hold.HoldPosts.Post;
import com.jaymospowers.power.zfighter.farwatch.hold.HoldPosts.Role;
import com.jaymospowers.power.zfighter.incursion.Incursion;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.util.Util;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Everybody who works in the Farwatch's hold (Andy's pick, 2026-12-30: "Packed: up to 80 near you"): each of {@link HoldPosts} is there while you're near, the
 * same face at the same desk every time, and not while you're far off. They don't think: where somebody on their rounds is comes from the time
 * alone, so the hold is as busy as it would have been when you come into a room, and eighty of them cost next to nothing.
 */
public final class HoldCrowd {
	// ---- tuning ----
	/** How many people the hold shows at once, its sixteen, the Patrol and whoever's held counted. */
	static final int MOST = 80;
	/** They're there with a player this near, and gone with nobody this near (blocks); this many come in at a time, a second apart. */
	private static final double IN = 56.0, OUT = 72.0;
	private static final int COME = 8;
	/** How often who's in is looked at, and how often they move (ticks); how fast they walk (blocks a tick), and how long they stop at each place. */
	private static final int LOOKS = 10, MOVES = 2, STOPS = 120, STOPS_MORE = 280;
	private static final double PACE = 0.11;
	/** How fast they go when the bells ring: the Patrol to their ships, and the rest to the lamp (blocks a tick). */
	private static final double RUNS = 0.24, HURRIES = 0.16;
	/** They look up at somebody this near, and wait for whoever's in their way (blocks). */
	private static final double GREETS = 5.0, WAITS = 1.6;
	private static final int LINES = 5, COLOR = 0xFFE8E0D0;
	private static final String TAG = "jaymospowers_hold_folk", KEY = "talk.jaymospowers.hold.";

	/** On the hold: who each of them is, by which post is theirs. */
	static final AttachmentType<Map<String, CompoundTag>> FACES = AttachmentRegistry.create(JaymosPowers.id("farwatch_hold_faces"),
		b -> b.persistent(Codec.unboundedMap(Codec.STRING, CompoundTag.CODEC)));

	/** A round: the ways from each of its stops to the next, and how long it all takes (ticks). */
	private record Round(List<List<Vec3>> ways, int[] walks, int[] stops, int all) {
	}

	/** Where somebody is at a moment, which way they face, and whether they're walking. */
	private record Now(Vec3 at, float yaw, boolean walks) {
	}

	/** Somebody up from their desk because the bells are ringing: the way they go, and whether they leave at the end of it or stand there till it's quiet. */
	private static final class Up {
		final boolean leaves;
		/** When the bells began; when they set out, there and then back. */
		final int since;
		final float yaw;
		@Nullable CompletableFuture<List<Vec3>> asked;
		List<Vec3> way = List.of();
		int start;
		boolean back;

		Up(boolean leaves, int since, float yaw) {
			this.leaves = leaves;
			this.since = since;
			this.yaw = yaw;
		}
	}

	private static final class One {
		final LivingEntity body;
		boolean greets;
		@Nullable Up up;

		One(LivingEntity body) {
			this.body = body;
		}
	}

	private static final Map<Integer, One> HERE = new HashMap<>();
	/** How far behind their rounds somebody is, for having waited (ticks). */
	private static final Map<Integer, Integer> LATE = new HashMap<>();
	/** The world that's gone whose lamp a clerk stands by, or {@link Incursion#NONE}. */
	private static int mourned = Incursion.NONE;
	private static @Nullable CompletableFuture<Map<Integer, Round>> asked;
	private static @Nullable Map<Integer, Round> rounds;
	private static boolean making;

	private HoldCrowd() {
	}

	static void init() {
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (!making && entity.entityTags().contains(TAG)) {
				// (left by a save: whoever they were is put back at their post)
				level.getServer().execute(entity::discard);
			}
		});
	}

	static void forget() {
		HERE.clear();
		LATE.clear();
		mourned = Incursion.NONE;
	}

	/** Everyone goes: nobody's there to see. */
	public static void empty() {
		HERE.values().forEach(HoldCrowd::goes);
		HERE.clear();
	}

	private static void goes(One one) {
		KingdomsCompat.call("HoldFolk", "stand", new Class<?>[] {LivingEntity.class}, null, one.body);
		one.body.discard();
	}

	/** Whoever has post {@code i}, if they're in. */
	static @Nullable LivingEntity at(int i) {
		One one = HERE.get(i);
		return one == null || one.body.isRemoved() ? null : one.body;
	}

	/** How many of them are in. */
	static int many() {
		return HERE.size();
	}

	/** ({@code falling}: a world is, and the Patrol are out at it.) */
	static void tick(ServerLevel hold, int now, boolean falling) {
		if (hold.players().isEmpty()) {
			if (!HERE.isEmpty()) {
				empty();
			}
			return;
		}
		if (rounds == null && !ready()) {
			return;
		}
		if (now % LOOKS == 0) {
			mourned = HoldLamps.out(hold.getServer());
			looks(hold, now, falling);
		}
		if (now % MOVES == 0) {
			HERE.entrySet().removeIf(entry -> {
				One one = entry.getValue();
				if (one.up != null && !one.body.isRemoved()) {
					return up(hold, entry.getKey(), one, one.up, now);
				}
				moves(hold, entry.getKey(), one, now);
				return false;
			});
		}
	}

	// ---------------------------------------------------------------- their rounds

	/** Whether everybody's way round has been found (which takes a moment, away from the server's own thread). */
	private static boolean ready() {
		if (asked == null) {
			int places = Farwatch.Who.values().length;
			asked = CompletableFuture.supplyAsync(() -> find(HoldPlan.of(places)), Util.backgroundExecutor());
		}
		if (!asked.isDone()) {
			return false;
		}
		try {
			rounds = asked.join();
		} catch (RuntimeException e) {
			JaymosPowers.LOGGER.warn("Nobody in the Farwatch's hold knows their way round", e);
			rounds = Map.of();
		}
		return true;
	}

	private static Map<Integer, Round> find(HoldPlan plan) {
		Map<Integer, Round> found = new HashMap<>();
		List<Post> posts = HoldPosts.posts();
		for (int i = 0; i < posts.size(); i++) {
			List<Spot> stops = posts.get(i).round();
			if (stops.isEmpty()) {
				continue;
			}
			RandomSource random = RandomSource.create(i * 7919L + 17L);
			List<List<Vec3>> ways = new ArrayList<>();
			int[] walks = new int[stops.size()], waits = new int[stops.size()];
			int all = 0;
			for (int k = 0; k < stops.size(); k++) {
				List<Vec3> way = HoldWays.way(plan, stops.get(k), stops.get((k + 1) % stops.size()), false).stream()
					.map(step -> new Vec3(step.x() + 0.5, step.y() + HoldLand.BASE, step.z() + 0.5)).toList();
				if (way.isEmpty()) {
					break;
				}
				double far = 0.0;
				for (int s = 1; s < way.size(); s++) {
					far += way.get(s).distanceTo(way.get(s - 1));
				}
				ways.add(way);
				walks[k] = Math.max(1, (int) (far / PACE));
				waits[k] = STOPS + random.nextInt(STOPS_MORE);
				all += walks[k] + waits[k];
			}
			if (ways.size() == stops.size()) {
				found.put(i, new Round(List.copyOf(ways), walks, waits, all));
			}
		}
		return found;
	}

	/** Where whoever has post {@code i} is at {@code now}. */
	private static Now where(int i, int now) {
		Post post = HoldPosts.posts().get(i);
		if (i == HoldPosts.LAMPS && mourned != Incursion.NONE) {
			Spot by = HoldPlan.before(HoldLand.plan().niches().get(HoldLamps.lamp(mourned)));
			return new Now(FarwatchHold.at(by), by.yaw(), false);
		}
		Round round = rounds == null ? null : rounds.get(i);
		if (round == null) {
			return new Now(FarwatchHold.at(post.at()), post.at().yaw(), false);
		}
		int t = Math.floorMod(now - LATE.getOrDefault(i, 0) + i * 977, round.all);
		for (int k = 0; k < round.stops.length; k++) {
			List<Vec3> way = round.ways.get(k);
			if (t < round.stops[k]) {
				return new Now(way.getFirst(), post.round().get(k).yaw(), false);
			}
			t -= round.stops[k];
			if (t < round.walks[k]) {
				return along(way, t * PACE);
			}
			t -= round.walks[k];
		}
		return new Now(FarwatchHold.at(post.at()), post.at().yaw(), false);
	}

	private static Now along(List<Vec3> way, double far) {
		for (int s = 1; s < way.size(); s++) {
			Vec3 from = way.get(s - 1), to = way.get(s);
			double step = to.distanceTo(from);
			if (far <= step) {
				return new Now(from.lerp(to, far / step), yaw(from, to), true);
			}
			far -= step;
		}
		return new Now(way.getLast(), way.size() < 2 ? 0.0F : yaw(way.get(way.size() - 2), way.getLast()), false);
	}

	private static float yaw(Vec3 from, Vec3 to) {
		return (float) (Mth.atan2(to.z - from.z, to.x - from.x) * Mth.RAD_TO_DEG) - 90.0F;
	}

	// ---------------------------------------------------------------- who's in

	private static double nearest(ServerLevel hold, Vec3 at) {
		double least = Double.MAX_VALUE;
		for (ServerPlayer player : hold.players()) {
			if (!player.isSpectator()) {
				least = Math.min(least, player.position().distanceToSqr(at));
			}
		}
		return least;
	}

	/** Those a player's near come in, the nearest first, and those nobody's near go. */
	private static void looks(ServerLevel hold, int now, boolean falling) {
		HERE.entrySet().removeIf(entry -> {
			One one = entry.getValue();
			if (one.body.isRemoved()) {
				goes(one);
				return true;
			}
			if (nearest(hold, one.body.position()) < OUT * OUT && (!falling || one.up != null || !HoldPosts.posts().get(entry.getKey()).role().goes())) {
				return false;
			}
			goes(one);
			return true;
		});
		record Due(int post, double far, Now where) {
		}
		List<Due> due = new ArrayList<>();
		for (int i = 0; i < HoldPosts.posts().size(); i++) {
			if (!HERE.containsKey(i) && !(falling && HoldPosts.posts().get(i).role().goes())) {
				Now where = where(i, now);
				double far = nearest(hold, where.at);
				if (far < IN * IN && hold.isPositionEntityTicking(BlockPos.containing(where.at)) && Loaded.made(hold, BlockPos.containing(where.at))) {
					due.add(new Due(i, far, where));
				}
			}
		}
		if (due.isEmpty()) {
			return;
		}
		int people = 0;
		for (Entity entity : hold.getAllEntities()) {
			people += entity instanceof Mob ? 1 : 0;
		}
		due.sort(Comparator.comparingDouble(Due::far));
		for (int k = 0; k < Math.min(due.size(), Math.min(COME, MOST - people)); k++) {
			comes(hold, due.get(k).post, due.get(k).where);
		}
	}

	private static void comes(ServerLevel hold, int i, Now where) {
		Post post = HoldPosts.posts().get(i);
		Map<String, CompoundTag> faces = hold.getAttachedOrElse(FACES, Map.of());
		// (by what they do and where, so nobody's face moves if there's ever another post)
		String key = post.role().name().toLowerCase(java.util.Locale.ROOT) + "_" + BlockPos.containing(post.at().x(), post.at().y(), post.at().z()).toShortString().replace(", ", "_");
		CompoundTag face = faces.get(key);
		boolean patrol = post.role().rank >= 0;
		RandomSource random = RandomSource.create(key.hashCode());
		making = true;
		try {
			if (!(KingdomsCompat.call("HoldFolk", "make", new Class<?>[] {ServerLevel.class, Vec3.class, float.class, boolean.class, String.class, CompoundTag.class}, null,
				hold, where.at, where.yaw, random.nextBoolean(), patrol ? "" : "hold/" + post.role().clothes + "_" + random.nextInt(4), face == null ? new CompoundTag() : face) instanceof LivingEntity body)) {
				return;
			}
			if (patrol) {
				PatrolDress.issue(body, post.role().rank);
			}
			if (face == null && KingdomsCompat.call("HoldFolk", "face", new Class<?>[] {LivingEntity.class}, null, body) instanceof CompoundTag made && !made.isEmpty()) {
				Map<String, CompoundTag> more = new HashMap<>(faces);
				more.put(key, made);
				hold.setAttached(FACES, Map.copyOf(more));
			}
			Item held = held(post);
			if (held != null) {
				body.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(held));
			}
			sits(post, body);
			HERE.put(i, new One(body));
		} finally {
			making = false;
		}
	}

	/** They sit down, if theirs is a seat. */
	private static void sits(Post post, LivingEntity body) {
		if (post.doing() == Doing.SITS) {
			KingdomsCompat.call("HoldFolk", "sit", new Class<?>[] {LivingEntity.class, BlockPos.class, float.class}, null, body, BlockPos.containing(FarwatchHold.at(post.at())), post.at().yaw());
		}
	}

	private static @Nullable Item held(Post post) {
		return switch (post.role()) {
			case CLERK -> post.round().isEmpty() ? null : post.at().hashCode() % 2 == 0 ? Items.BOOK : Items.PAPER;
			case BENCH -> null;
			case HAND -> post.round().isEmpty() ? Items.IRON_AXE : null;
			case MEDIC -> Items.PAPER;
			case SNUFFER -> post.round().isEmpty() ? null : Items.CANDLE;
			case ROOKIE, OFFICER -> post.doing() == Doing.SPARS ? PatrolBaton.ITEM : null;
		};
	}

	// ---------------------------------------------------------------- what they're at

	private static void moves(ServerLevel hold, int i, One one, int now) {
		LivingEntity body = one.body;
		if (body.isRemoved()) {
			return;
		}
		Post post = HoldPosts.posts().get(i);
		Now where = where(i, now);
		ServerPlayer near = hold.getNearestPlayer(body, GREETS) instanceof ServerPlayer player && !player.isSpectator() ? player : null;
		if (where.walks && near != null) {
			Vec3 way = near.position().subtract(body.position());
			if (way.horizontalDistance() < WAITS && Math.abs(way.y) < 2.0 && way.dot(Vec3.directionFromRotation(0.0F, where.yaw)) > 0.0) {
				// (they wait for you to pass)
				LATE.merge(i, MOVES, Integer::sum);
				looksAt(body, near, where.yaw);
				return;
			}
		}
		if (post.doing() != Doing.SITS) {
			if (body.position().distanceToSqr(where.at) > 1.0E-6) {
				body.setPos(where.at.x, where.at.y, where.at.z);
			}
		}
		float yaw = Mth.rotLerp(0.3F, body.getYRot(), where.yaw);
		body.setYRot(yaw);
		body.setYBodyRot(yaw);
		if (near != null && !where.walks) {
			looksAt(body, near, yaw);
			if (!one.greets) {
				one.greets = true;
				if (i == HoldPosts.FRONT) {
					says(body, "front." + body.getRandom().nextInt(3));
				}
			}
		} else {
			body.setYHeadRot(yaw);
			body.setXRot(post.doing() == Doing.SITS || post.doing() == Doing.WORKS ? 28.0F : 0.0F);
			one.greets &= near != null;
		}
		if (post.doing() == Doing.WORKS) {
			works(hold, body, i, now);
		} else if (post.doing() == Doing.SPARS) {
			spars(hold, body, i, now);
		}
	}

	// ---------------------------------------------------------------- the bells

	/**
	 * The bells have begun to ring: {@code world} is falling. The Patrol and the hands run for the bay, and the clerks and medics get up and go to look at its lamp till
	 * it's quiet. (Not the Snuffers: they're wanted when it's over.)
	 */
	static void alarm(ServerLevel hold, int now, int world) {
		HoldPlan plan = HoldLand.plan();
		int[] niche = plan.niches().get(HoldLamps.lamp(world));
		double to = Math.atan2(niche[0], -niche[2]);
		HERE.forEach((i, one) -> {
			Role role = HoldPosts.posts().get(i).role();
			if (role == Role.SNUFFER || i == HoldPosts.READER || one.up != null || one.body.isRemoved()) {
				return;
			}
			RandomSource random = one.body.getRandom();
			double turn = to + (random.nextDouble() - 0.5) * 1.5, off = HoldPlan.WELL - 1.5 - random.nextDouble() * 2.0;
			Spot end = role.goes() ? new Spot(random.nextInt(19) - 8.5, 1.0, -150.5 - random.nextInt(14), 180.0F) : new Spot(Math.sin(turn) * off, 1.0, -Math.cos(turn) * off, 0.0F);
			Spot from = new Spot(one.body.getX(), one.body.getY() - HoldLand.BASE, one.body.getZ(), 0.0F);
			Vec3 lamp = Vec3.atCenterOf(FarwatchHold.pos(niche[0], niche[1], niche[2])), stands = FarwatchHold.at(end);
			Up up = new Up(role.goes(), now, yaw(stands, lamp));
			up.asked = CompletableFuture.supplyAsync(() -> HoldWays.way(plan, from, end, false).stream().map(step -> new Vec3(step.x() + 0.5, step.y() + HoldLand.BASE, step.z() + 0.5)).toList(),
				Util.backgroundExecutor());
			one.up = up;
			if (i == HoldPosts.FRONT) {
				says(one.body, "bells", HoldLamps.name(world));
			}
		});
	}

	/** They run, and stand, and in the end go back to their desk. True when they've left the hold. */
	private static boolean up(ServerLevel hold, int i, One one, Up up, int now) {
		LivingEntity body = one.body;
		if (up.asked != null) {
			if (!up.asked.isDone()) {
				return false;
			}
			up.way = up.asked.isCompletedExceptionally() ? List.of() : up.asked.join();
			up.asked = null;
			up.start = now;
			if (up.way.isEmpty()) {
				// (no way from where they are: they stay where they are)
				one.up = null;
				LATE.merge(i, now - up.since, Integer::sum);
				return false;
			}
			KingdomsCompat.call("HoldFolk", "stand", new Class<?>[] {LivingEntity.class}, null, body);
		}
		Now at = along(up.way, (now - up.start) * (up.back ? PACE : up.leaves ? RUNS : HURRIES));
		body.setPos(at.at.x, at.at.y, at.at.z);
		float yaw = Mth.rotLerp(0.3F, body.getYRot(), at.walks || up.back ? at.yaw : up.yaw);
		body.setYRot(yaw);
		body.setYBodyRot(yaw);
		body.setYHeadRot(yaw);
		body.setXRot(at.walks || up.back ? 0.0F : -12.0F);
		if (at.walks) {
			return false;
		}
		if (up.leaves) {
			goes(one);
			return true;
		}
		if (up.back) {
			// (their round goes on from where the bells broke into it)
			one.up = null;
			LATE.merge(i, now - up.since, Integer::sum);
			sits(HoldPosts.posts().get(i), body);
		} else if (now - up.since > HoldLamps.RINGS + i % 7 * 20) {
			up.back = true;
			up.start = now;
			up.way = up.way.reversed();
		}
		return false;
	}

	/** Their head turns to {@code player}, as far as a neck goes. */
	private static void looksAt(LivingEntity body, ServerPlayer player, float yaw) {
		Vec3 eyes = player.getEyePosition().subtract(body.getEyePosition());
		float to = (float) (Mth.atan2(eyes.z, eyes.x) * Mth.RAD_TO_DEG) - 90.0F;
		body.setYHeadRot(yaw + Mth.clamp(Mth.wrapDegrees(to - yaw), -75.0F, 75.0F));
		body.setXRot(Mth.clamp((float) -(Mth.atan2(eyes.y, eyes.horizontalDistance()) * Mth.RAD_TO_DEG), -40.0F, 40.0F));
	}

	/** Hammering: a few strokes, and a look at it. */
	private static void works(ServerLevel hold, LivingEntity body, int i, int now) {
		int t = Math.floorMod(now + i * 37, 200);
		if (t < 100 && t % 20 == 0) {
			body.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
			Vec3 at = body.position().add(Vec3.directionFromRotation(0.0F, body.getYRot()).scale(0.9)).add(0.0, 0.9, 0.0);
			hold.sendParticles(ParticleTypes.ELECTRIC_SPARK, at.x, at.y, at.z, 4, 0.1, 0.05, 0.1, 0.05);
			hold.playSound(null, at.x, at.y, at.z, SoundEvents.SMITHING_TABLE_USE, SoundSource.NEUTRAL, 0.25F, 1.2F + body.getRandom().nextFloat() * 0.3F);
		}
	}

	/** One swings and the other after them, and now and then they stop for breath. */
	private static void spars(ServerLevel hold, LivingEntity body, int i, int now) {
		int t = Math.floorMod(now + i / 2 * 131, 260);
		if (t < 180 && t % 28 == (i % 2 == 0 ? 0 : 14)) {
			body.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
			hold.playSound(null, body.getX(), body.getY(), body.getZ(), body.getRandom().nextBoolean() ? SoundEvents.PLAYER_ATTACK_WEAK : SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.NEUTRAL, 0.3F,
				1.1F + body.getRandom().nextFloat() * 0.3F);
		}
	}

	// ---------------------------------------------------------------- talk

	private static void says(LivingEntity body, String line, Object... about) {
		ZFighterKingdoms.say(body, Component.translatable(KEY + line, about), COLOR, 16.0);
	}

	/** {@code player} talks to {@code npc}: a word about their work, or what their desk is for. False if they aren't one of them. */
	public static boolean talk(ServerPlayer player, LivingEntity npc) {
		if (!npc.entityTags().contains(TAG)) {
			return false;
		}
		for (Map.Entry<Integer, One> entry : HERE.entrySet()) {
			if (entry.getValue().body == npc) {
				if (HoldDesks.talk(player, npc, entry.getKey())) {
					return true;
				}
				if (entry.getKey() == HoldPosts.LAMPS) {
					says(npc, mourned == Incursion.NONE ? "lamps." + npc.getRandom().nextInt(3) : "mourns." + npc.getRandom().nextInt(3), mourned == Incursion.NONE ? "" : HoldLamps.name(mourned));
				} else {
					Post post = HoldPosts.posts().get(entry.getKey());
					Role role = post.role();
					if (role == Role.MEDIC) {
						HoldSickBay.talk(player, npc);
						return true;
					}
					if (post.round().isEmpty() && post.at().y() == HoldPlan.TRAINING + 1) {
						HoldSpar.talk(player, npc);
						return true;
					}
					says(npc, (role.rank >= 0 ? "patrol" : role.clothes) + "." + npc.getRandom().nextInt(LINES));
				}
			}
		}
		return true;
	}
}

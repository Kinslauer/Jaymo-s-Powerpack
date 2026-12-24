package com.jaymoskitchen.snow;

import com.jaymoskitchen.snow.entity.BigSnowballEntity;
import com.jaymoskitchen.snow.entity.SnowmanEntity;
import com.jaymoskitchen.climate.BodyHeat;
import com.jaymoskitchen.snow.registry.ModBlocks;
import com.jaymoskitchen.snow.registry.ModEntities;
import com.jaymoskitchen.snow.util.SnowAngel;
import com.jaymoskitchen.snow.util.SnowClash;
import com.jaymoskitchen.snow.util.SnowmanBuilder;
import com.jaymoskitchen.snow.util.SnowEngulf;
import com.jaymoskitchen.snow.util.SnowFrost;
import com.jaymoskitchen.snow.util.TeamThrow;
import com.jaymoskitchen.JaymosKitchen;
import com.jaymoskitchen.snow.network.SnowNetworking;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BiConsumer;
import java.util.function.BiPredicate;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.function.ToDoubleFunction;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Where other mods change snow play. Every default is the everyday play everyone has; Jaymo's Powers (Cryo) and Kingdoms
 * (avalanches, harness gloves) set the rest when they load.
 * <p>
 * Andy's split (2026-12-24, "Middle"): everyone scoops, throws, packs, gets a snow coat that slows and chills, rolls balls
 * by hand up to {@link #EVERYDAY_MAX_SIZE} blocks across, and wakes a snowman with a pumpkin. Bigger balls, freezing
 * someone solid, riding a snowman and balls clashing in the air are Cryo's.
 */
public final class SnowHooks {
	/** How big anyone's ball grows, rolled, packed or fed: 2 blocks across. */
	public static final float EVERYDAY_MAX_SIZE = 2.0F;
	/** Snow on a body stops short of icing over (6 points) unless Cryo put it there. */
	public static final float EVERYDAY_MAX_POINTS = 5.9F;

	private static ToDoubleFunction<@Nullable Entity> maxSize = by -> EVERYDAY_MAX_SIZE;
	private static Predicate<@Nullable Entity> freezesSolid = by -> false;
	private static Predicate<Player> ridesSnowmen = rider -> false;
	private static Predicate<@Nullable LivingEntity> clashes = thrower -> false;
	private static BiPredicate<ServerLevel, Vec3> avalanche = (level, at) -> false;
	private static Predicate<Object[]> slope = asked -> false;
	private static final List<Predicate<Player>> COVERED_HANDS = new CopyOnWriteArrayList<>();

	/** What a struggle is against. */
	public enum Held {
		SWALLOWED, FROZEN
	}

	private static @Nullable BiConsumer<ServerPlayer, int[]> struggle;
	private static BiPredicate<ServerPlayer, LivingEntity> play = (thrower, target) -> false;

	private static BiConsumer<ServerLevel, Vec3> impact = (level, at) -> {
	};

	private SnowHooks() {
	}

	/**
	 * Whether a mod shows a struggle bar (Kingdoms' Struggles) and sends its heaves to {@link #heave}. Without one, a press
	 * of jump digs, as it did in Snownanigans.
	 */
	public static boolean hasStruggle() {
		return struggle != null;
	}

	/** Shows {@code player} how far out of the snow or ice they are: {@code heaves} of {@code needed} ({@code needed} 0: they're out). */
	public static void showStruggle(ServerPlayer player, Held held, int heaves, int needed) {
		if (struggle != null) {
			struggle.accept(player, new int[] {held.ordinal(), heaves, needed});
		}
	}

	/** For Kingdoms (Struggles): {@code player} heaved against what holds them. True if it was snow or ice. */
	public static boolean heave(ServerPlayer player) {
		return SnowEngulf.heave(player) || SnowFrost.heave(player);
	}

	/** Whether a hand-sized ball {@code thrower} hit {@code target} with is only play to them (no blow lands). */
	public static boolean play(@Nullable LivingEntity thrower, LivingEntity target) {
		return thrower instanceof ServerPlayer player && play.test(player, target);
	}

	/** For Kingdoms (Struggles): takes {{@link Held} ordinal, heaves, needed} for its bar, and calls {@link #heave} itself. */
	public static void setStruggle(BiConsumer<ServerPlayer, int[]> bar) {
		struggle = bar;
	}

	/** For Kingdoms (Splatted): townsfolk hit by a hand-sized ball take it as play, or grumble; true if no blow should land. */
	public static void setPlay(BiPredicate<ServerPlayer, LivingEntity> soft) {
		play = soft;
	}

	/** The biggest ball {@code by} can roll, pack or raise (null: nobody's, a ball rolling on its own). */
	public static float maxSize(@Nullable Entity by) {
		return Math.max(EVERYDAY_MAX_SIZE, (float) maxSize.applyAsDouble(by));
	}

	/** Whether snow from {@code by} can ice someone over and shut them in ice (null: snow from nobody, never). */
	public static boolean freezesSolid(@Nullable Entity by) {
		// (a snowman throws for whoever woke it)
		Entity whose = by instanceof SnowmanEntity snowman && snowman.maker() != null ? snowman.maker() : by;
		return whose != null && freezesSolid.test(whose);
	}

	/** Whether {@code rider} can climb onto a living snowman. */
	public static boolean ridesSnowmen(Player rider) {
		return ridesSnowmen.test(rider);
	}

	/** Whether a big ball {@code thrower} threw locks with another in the air instead of bursting into it. */
	public static boolean clashes(@Nullable LivingEntity thrower) {
		return thrower != null && clashes.test(thrower);
	}

	/** A big ball rolling down a snowy slope at {@code at}: sets off the world's avalanche there, if a mod has one. */
	public static boolean avalanche(ServerLevel level, Vec3 at) {
		return avalanche.test(level, at);
	}

	/** Whether {@code player}'s hands are covered (gloves, gauntlets), so scooping snow doesn't chill them. */
	public static boolean handsCovered(Player player) {
		for (Predicate<Player> covered : COVERED_HANDS) {
			if (covered.test(player)) {
				return true;
			}
		}
		return false;
	}

	/** For Powers (Cryo): how big a ball each body can make; never less than {@link #EVERYDAY_MAX_SIZE}. */
	public static void setMaxSize(ToDoubleFunction<@Nullable Entity> size) {
		maxSize = size;
	}

	/** For Powers (Cryo): whose snow freezes people solid. */
	public static void setFreezesSolid(Predicate<@Nullable Entity> who) {
		freezesSolid = who;
	}

	/** For Powers (Cryo): who can ride a living snowman. */
	public static void setRidesSnowmen(Predicate<Player> who) {
		ridesSnowmen = who;
	}

	/** For Powers (Cryo): whose thrown balls clash in the air. */
	public static void setClashes(Predicate<@Nullable LivingEntity> who) {
		clashes = who;
	}

	/** For Kingdoms (Avalanches): what a big ball rolling down a slope sets off; true if it started one. */
	public static void setAvalanche(BiPredicate<ServerLevel, Vec3> start) {
		avalanche = start;
	}

	/**
	 * For Kingdoms (Avalanches): given {who asks, whether the snow above them is to come down (or else what lies below), its
	 * strength from 1 to 5}, breaks a snowy slope loose; true if there was one.
	 */
	public static void setSlope(Predicate<Object[]> start) {
		slope = start;
	}

	/** {@code by} breaks a snowy slope loose: from {@code above} them, down past them, or away below. It passes them and their own by. */
	public static boolean loosen(ServerPlayer by, boolean above, int strength) {
		return slope.test(new Object[] {by, above, strength});
	}

	/** Thin snow at {@code pos}, one or two layers, is packed down into a track. True if it was. */
	public static boolean pack(ServerLevel level, net.minecraft.core.BlockPos pos) {
		net.minecraft.world.level.block.state.BlockState state = level.getBlockState(pos), track = ModBlocks.SNOW_TRACK.at(pos);
		if (!state.is(net.minecraft.world.level.block.Blocks.SNOW) || state.getValue(net.minecraft.world.level.block.SnowLayerBlock.LAYERS) > 2
			|| !track.canSurvive(level, pos)) {
			return false;
		}
		return level.setBlockAndUpdate(pos, track);
	}

	/** Whether {@code state} is snow packed flat: a track or a snow angel. */
	public static boolean packed(net.minecraft.world.level.block.state.BlockState state) {
		return ModBlocks.isPressedSnow(state);
	}

	/** Whether {@code player} lies in a snow angel, cold through. */
	public static boolean freezingInAngel(ServerPlayer player) {
		return SnowAngel.isLying(player) && (player.getTicksFrozen() > 0 || BodyHeat.body(player) <= BodyHeat.FREEZING);
	}

	/** For any mod with something worn on the hands (Powers' and Kingdoms' hand places): hands it covers. */
	public static void addCoveredHands(Predicate<Player> covered) {
		COVERED_HANDS.add(covered);
	}

	// ---- for Cryo (Jaymo's Powers) ----

	/** An entity tag on a thrown snowball whose thrower lays its snow (Cryo's shards): Kitchen adds none of its own. */
	public static final String OWN_SNOW = "jaymoskitchen.own_snow";
	/** The most ice {@link #setIce} shows. */
	public static final int MOST_ICE = 10;
	/** How much of Cryo's ice crusts a body (0 to {@link #MOST_ICE}), for every screen near to draw: ice only, no snow. */
	public static final AttachmentType<Integer> ICE = AttachmentRegistry.create(JaymosKitchen.id("snow_ice"),
		builder -> builder.syncWith(ByteBufCodecs.VAR_INT, AttachmentSyncPredicate.all()));

	/** Snow of {@code size} landing on {@code target} from {@code by}, in the face or not, as a thrown ball's would. */
	public static void hit(ServerLevel level, LivingEntity target, float size, boolean face, @Nullable Entity by) {
		SnowFrost.hit(level, target, size, face, by);
	}

	/** Whether {@code target} is frozen solid in snow-packed ice. */
	public static boolean frozen(LivingEntity target) {
		return SnowFrost.isFrozen(target);
	}

	/** Shows {@code ice} (0 to {@link #MOST_ICE}) of ice crusted on {@code target}. */
	public static void setIce(LivingEntity target, int ice) {
		int now = Math.clamp(ice, 0, MOST_ICE);
		if (now == target.getAttachedOrElse(ICE, 0)) {
			return;
		}
		if (now == 0) {
			target.removeAttached(ICE);
		} else {
			target.setAttached(ICE, now);
		}
	}

	/** For Cryo: told where every snowball bursts, so one that hits a shell of its ice packs it thicker. */
	public static void onImpact(BiConsumer<ServerLevel, Vec3> listener) {
		impact = listener;
	}

	/** A snowball burst at {@code at}. */
	public static void impacted(ServerLevel level, Vec3 at) {
		impact.accept(level, at);
	}

	/** {@code player} throws a hand-sized ball made of nothing, from that arm, that coats and never hurts (Cryo's barrage). */
	public static void conjureThrow(ServerPlayer player, boolean left, float size) {
		SnowNetworking.queueConjured(player, left, size);
	}

	// ---- the giant ball (Cryo: Jaymo's Powers holds, grows and throws it) ----

	private static BiConsumer<LivingEntity, @Nullable LivingEntity> swallow = (target, by) -> {
	};
	private static java.util.function.Consumer<Object[]> struck = hit -> {
	};
	private static BiPredicate<LivingEntity, LivingEntity> spared = (by, target) -> false;
	private static java.util.function.ToIntFunction<Player> helping = player -> 0;

	/** A ball made of cold rises over {@code player}'s head. False if they hold one already. */
	public static boolean raise(ServerPlayer player, float size, boolean packed) {
		if (BigSnowballEntity.heldBy(player) != null) {
			return false;
		}
		BigSnowballEntity.raise(player.level(), player, size, packed);
		return true;
	}

	/** The loose ball {@code player} looks at within {@code reach} goes up over their head, with whoever is in it. */
	public static boolean lift(ServerPlayer player, double reach) {
		if (BigSnowballEntity.heldBy(player) != null) {
			return false;
		}
		Vec3 eye = player.getEyePosition(), to = eye.add(player.getLookAngle().scale(reach));
		BigSnowballEntity best = null;
		double near = Double.MAX_VALUE;
		for (BigSnowballEntity ball : player.level().getEntitiesOfClass(BigSnowballEntity.class, player.getBoundingBox().inflate(reach + 1.0),
			b -> b.getSize() >= BigSnowballEntity.FORMED_SIZE && b.getSize() <= maxSize(player))) {
			Vec3 at = ball.getBoundingBox().contains(eye) ? eye : ball.getBoundingBox().clip(eye, to).orElse(null);
			if (at != null && at.distanceToSqr(eye) < near) {
				near = at.distanceToSqr(eye);
				best = ball;
			}
		}
		return best != null && best.lift(player);
	}

	/** How big the ball over {@code player}'s head is, 0 for none (either side). */
	public static float held(Player player) {
		BigSnowballEntity ball = BigSnowballEntity.heldBy(player);
		return ball == null ? 0.0F : ball.getSize();
	}

	/** The ball over {@code player}'s head grows by {@code by} to {@code most}, half a block more for each who helps. */
	public static boolean swell(ServerPlayer player, float by, float most) {
		BigSnowballEntity ball = BigSnowballEntity.heldBy(player);
		int help = Math.min(3, TeamThrow.helping(player) + helpers(player));
		if (ball == null) {
			return false;
		}
		ball.raiseSizeCap(most + help * 0.5F);
		return ball.swell(by * (1.0F + 0.25F * help), most + help * 0.5F);
	}

	/** {@code player} throws the ball over their head: {@code hard}, hurting up to {@code damage}, or soft and harmless. */
	public static boolean hurl(ServerPlayer player, boolean hard, float damage, double speed) {
		BigSnowballEntity ball = BigSnowballEntity.heldBy(player);
		if (ball == null) {
			return false;
		}
		ball.hurl(player.level(), player, hard, damage, speed);
		SnowNetworking.throwBothArms(player);
		return true;
	}

	/** {@code player} sets the ball over their head down in front of them. */
	public static boolean setDown(ServerPlayer player) {
		BigSnowballEntity ball = BigSnowballEntity.heldBy(player);
		if (ball == null) {
			return false;
		}
		ball.letGo();
		return true;
	}

	/** {@code skater}, moving {@code way} this tick, drives on a loose ball just ahead of them. True if there is one. */
	public static boolean skate(ServerPlayer skater, Vec3 way) {
		double speed = way.horizontalDistance();
		if (speed < 0.05) {
			return false;
		}
		Vec3 dir = new Vec3(way.x / speed, 0.0, way.z / speed), at = skater.position();
		for (BigSnowballEntity ball : skater.level().getEntitiesOfClass(BigSnowballEntity.class, skater.getBoundingBox().inflate(6.0, 1.5, 6.0),
			b -> b.getState() == BigSnowballEntity.STATE_FREE && !b.isStacked() && !b.isPile() && b.getSize() >= BigSnowballEntity.FORMED_SIZE)) {
			Vec3 to = new Vec3(ball.getX() - at.x, 0.0, ball.getZ() - at.z);
			double far = to.length();
			if (far <= 2.5 + ball.getSize() * 0.6 && (far < 0.3 || to.dot(dir) / far > 0.6)) {
				ball.skate(skater, way);
				return true;
			}
		}
		return false;
	}

	/** Whether {@code target} is rolled up in a snowball. */
	public static boolean inside(LivingEntity target) {
		return SnowEngulf.isEngulfed(target);
	}

	/** Told who a giant ball rolls up, and whose ball it was. */
	public static void onSwallowed(BiConsumer<LivingEntity, @Nullable LivingEntity> listener) {
		swallow = listener;
	}

	public static void swallowed(LivingEntity target, @Nullable LivingEntity by) {
		swallow.accept(target, by);
	}

	/** Told who a big packed ball strikes: the struck, the thrower (or null), its size and whether it hit them squarely. */
	public static void onStruck(java.util.function.Consumer<Object[]> listener) {
		struck = listener;
	}

	public static void struck(LivingEntity target, @Nullable LivingEntity by, float size, boolean direct) {
		struck.accept(new Object[] {target, by, size, direct});
	}

	/** Whom a thrower's giant ball passes over: their own side. */
	public static void setSpares(BiPredicate<LivingEntity, LivingEntity> who) {
		spared = who;
	}

	public static boolean spares(@Nullable LivingEntity by, LivingEntity target) {
		if (by instanceof SnowmanEntity snowman && snowman.maker() != null) {
			return !snowman.canAttack(target);
		}
		return by != null && by != target && spared.test(by, target);
	}

	// ---- snowmen (Cryo wakes them with no pumpkin) ----

	private static Predicate<Object[]> throwing = shot -> false;

	/** For Powers (Cryo): given {whoever woke it, the snowman, its target}, throws something of its own; true if it did. */
	public static void setThrows(Predicate<Object[]> shot) {
		throwing = shot;
	}

	public static boolean throwsFor(ServerPlayer maker, LivingEntity snowman, LivingEntity target) {
		return throwing.test(new Object[] {maker, snowman, target});
	}

	/** Whether snow lies at {@code pos} and stays: a snowman there keeps. */
	public static boolean snowLies(ServerLevel level, net.minecraft.core.BlockPos pos) {
		return level.getBiome(pos).value().coldEnoughToSnow(pos, level.getSeaLevel());
	}

	/** The snowmen {@code player}'s cold woke that are about, the oldest first; the Blizzard's own or the others. */
	private static List<SnowmanEntity> woken(ServerPlayer player, boolean storm) {
		return player.level().getEntities(ModEntities.SNOWMAN, s -> s.isAlive() && s.madeBy(player) && s.ofStorm() == storm).stream()
			.sorted(java.util.Comparator.comparingInt((SnowmanEntity s) -> -s.tickCount)).map(s -> (SnowmanEntity)s).toList();
	}

	public static int snowmen(ServerPlayer player) {
		return woken(player, false).size();
	}

	/** Room for one more of {@code most}: the oldest go back to snow. */
	private static void room(ServerPlayer player, int most) {
		List<SnowmanEntity> all = woken(player, false);
		for (int i = 0; i <= all.size() - most; i++) {
			all.get(i).melt(player.level());
		}
	}

	/** The built snowman {@code player} looks at within {@code reach} wakes with no pumpkin, and is theirs (no more than {@code most} at once). */
	public static boolean wake(ServerPlayer player, double reach, int most) {
		Vec3 eye = player.getEyePosition(), to = eye.add(player.getLookAngle().scale(reach));
		BigSnowballEntity best = null;
		double near = Double.MAX_VALUE;
		for (BigSnowballEntity ball : player.level().getEntitiesOfClass(BigSnowballEntity.class, player.getBoundingBox().inflate(reach + 1.0), BigSnowballEntity::isStacked)) {
			Vec3 at = ball.getBoundingBox().inflate(0.15).clip(eye, to).orElse(null);
			if (at != null && at.distanceToSqr(eye) < near) {
				near = at.distanceToSqr(eye);
				best = ball;
			}
		}
		if (best == null) {
			return false;
		}
		List<BigSnowballEntity> all = SnowmanBuilder.structure(player.level(), best);
		if (all.size() < 2) {
			return false;
		}
		room(player, most);
		SnowmanEntity snowman = SnowmanBuilder.awaken(player.level(), all, player, null, null, 0.0F);
		if (snowman == null) {
			return false;
		}
		snowman.wokenBy(player, false, false);
		return true;
	}

	/** A snowman of two balls, {@code base} across at the foot, stands up out of the snow at {@code at}, awake and {@code player}'s; a Blizzard's own aren't counted. */
	public static boolean raiseSnowman(ServerPlayer player, Vec3 at, float base, int most, boolean storm) {
		if (!player.level().noBlockCollision(null, SnowmanBuilder.ballBox(at, base * 1.72F).deflate(base * 0.4, 0.05, base * 0.4))) {
			return false;
		}
		if (!storm) {
			room(player, most);
		}
		Vec3 way = at.subtract(player.position());
		SnowmanEntity snowman = SnowmanBuilder.raise(player.level(), at, (float)(Math.atan2(way.z, way.x) * 180.0 / Math.PI) - 90.0F, base);
		if (snowman == null) {
			return false;
		}
		snowman.wokenBy(player, true, storm);
		return true;
	}

	/**
	 * Something big another mod flies by itself, not as an entity (an Ice Throw, a ki blast, a fireball), for {@link #meets} and
	 * {@link #clash}: who threw it, how big it is, where its middle is, and what's done to it while it's locked and after.
	 */
	public static Object clashThing(LivingEntity thrower, float size, Supplier<Vec3> at, Consumer<Vec3> place, BooleanSupplier gone, Runnable breaks,
		Consumer<LivingEntity> flies) {
		return new SnowClash.Thing() {
			@Override
			public LivingEntity thrower() {
				return thrower;
			}

			@Override
			public float size() {
				return size;
			}

			@Override
			public Vec3 at() {
				return at.get();
			}

			@Override
			public void place(Vec3 to) {
				place.accept(to);
			}

			@Override
			public boolean gone() {
				return gone.getAsBoolean();
			}

			@Override
			public void breaks() {
				breaks.run();
			}

			@Override
			public void flies(LivingEntity to) {
				flies.accept(to);
			}
		};
	}

	/** {@code thing} ({@link #clashThing}), crossing {@code from} to {@code to} this tick, locks with a big ball or shot coming at it. */
	public static boolean meets(ServerLevel level, Object thing, Vec3 from, Vec3 to) {
		return SnowClash.meets(level, (SnowClash.Thing)thing, from, to);
	}

	/** Two of them ({@link #clashThing}) have met: true if they locked. */
	public static boolean clash(ServerLevel level, Object a, Object b) {
		return SnowClash.tryStart(level, (SnowClash.Thing)a, (SnowClash.Thing)b);
	}

	/** Whether {@code who} is in a clash in the air. */
	public static boolean clashing(LivingEntity who) {
		return SnowClash.isClashing(who);
	}

	/** The Blizzard is over: the snowmen it raised go with it. */
	public static void endStorm(ServerPlayer player) {
		woken(player, true).forEach(s -> s.melt(player.level()));
	}

	/** {@code player}, riding a snowman, asks something of it with a key: Sneak held for it doesn't get them down. False if they ride none. */
	public static boolean ask(ServerPlayer player) {
		if (player.getVehicle() instanceof SnowmanEntity snowman) {
			snowman.asked();
			return true;
		}
		return false;
	}

	/** The snowman {@code player} rides grows by a ball, up to {@code most} across. */
	public static boolean growRidden(ServerPlayer player, float most) {
		return player.getVehicle() instanceof SnowmanEntity snowman && snowman.grow(player.level(), most);
	}

	/** Whether {@code entity} is a snowman {@code player} woke. */
	public static boolean theirs(ServerPlayer player, Entity entity) {
		return entity instanceof SnowmanEntity snowman && snowman.madeBy(player);
	}

	/** How many companions stand by to help {@code player} lift (Jaymo's Kingdoms). */
	public static void setHelpers(java.util.function.ToIntFunction<Player> count) {
		helping = count;
	}

	public static int helpers(Player player) {
		return helping.applyAsInt(player);
	}
}

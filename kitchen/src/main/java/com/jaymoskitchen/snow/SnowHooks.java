package com.jaymoskitchen.snow;

import com.jaymoskitchen.snow.util.SnowEngulf;
import com.jaymoskitchen.snow.util.SnowFrost;
import com.jaymoskitchen.JaymosKitchen;
import com.jaymoskitchen.snow.network.SnowNetworking;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BiConsumer;
import java.util.function.BiPredicate;
import java.util.function.Predicate;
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
		return by != null && freezesSolid.test(by);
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
}

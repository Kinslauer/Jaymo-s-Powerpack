package com.jaymoskingdoms.player.training;

import com.jaymoskingdoms.Downed;
import com.jaymoskingdoms.Heritage;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.PowersCompat;
import com.jaymoskingdoms.VillagerHeritage;
import com.jaymoskingdoms.forms.Forms;
import com.mojang.serialization.Codec;
import java.util.HashMap;
import java.util.Map;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Andy's pick C2 (q54, 2026-12-03): learning by watching. A move seen to land {@value #TIMES} times within {@value #RANGE}
 * blocks, in real fights, is learned, and (Andy's note on the pick) learned free:
 * <ul>
 * <li>a schooled guard's or a master's move ({@link com.jaymoskingdoms.forms.SchooledGuards}: a guard's fight, a duel, a
 * bout with a master): the weapon form it's drawn from ({@link #formOf});</li>
 * <li>an adventurer's ({@link AdventurerClasses}): a brute's smash teaches Ground Stomp, a thief's stab Marked Quarry;</li>
 * <li>a pit fighter's heavy blow ({@link FightPit}): their boxing style (Jaymo's Powers' boxing), by their people.</li>
 * </ul>
 * Seen means: on your feet, near enough, and in sight (the doer in front of you and nothing between), or the one it landed
 * on. Each move's count is kept (saved, kept through death) until it's learned. A boxing style that can't be learned yet
 * (Powers teaches one style at a time: the one you box in has to be mastered first) waits at the full count, and comes with
 * the next one seen once it can. Nothing is said before then; the lesson itself is told as a teacher's is.
 * <p>
 * (The Within, Andy's picks of 2026-12-14: "tie all Reason combat learning into one") With Jaymo's Powers here, these
 * moves are learnt in Powers' one ledger for every move ({@code combat.Learning}), on its points: seeing one land counts,
 * and so does blocking it, and stopping it (a parry, a dodge) counts double, about six to learn it. A form's move is told
 * to it as it starts ({@link #throwing}) so a stop of it counts, and as it lands ({@link #sawForm}); this class teaches
 * what's learnt there ({@link #register}). Its ring and silhouette show at the edge of the screen, with no name. Without
 * Powers, the old count of sightings here still teaches.
 */
public final class Watching {
	/** Sightings that teach a move; how near (blocks) the one watching must be. */
	static final int TIMES = 5;
	static final double RANGE = 16.0;
	/** How far off the line of your look the doer may be and still be seen (the cosine: about 70 degrees). */
	static final double SIGHT = 0.35;

	/** Each move seen and how often: "form:<id>" or "box:<style>". */
	public static final AttachmentType<Map<String, Integer>> SEEN = AttachmentRegistry.create(JaymosKingdoms.id("moves_watched"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Codec.INT)).copyOnDeath());

	private Watching() {
	}

	/**
	 * With Powers: hands its move learning the teachers of forms and boxing styles, and which weapons are of a school a
	 * player joined (for learning a school's moves by using its weapons).
	 */
	public static void register() {
		PowersCompat.learningTeachers(
			(player, id) -> learn(player, true, id), (player, id) -> Forms.knows(player, id),
			(player, id) -> learn(player, false, id), PowersCompat::boxingKnown,
			(player, stack) -> {
				for (com.jaymoskingdoms.forms.Schools.School school : com.jaymoskingdoms.forms.Schools.joined(player)) {
					if (school.family().holds(stack)) {
						return true;
					}
				}
				return false;
			});
	}

	/** {@code doer} starts a move of the form {@code formId}: with Powers, a block, parry or dodge of its blow counts toward it. */
	public static void throwing(LivingEntity doer, String formId) {
		if (Forms.get(formId) != null) {
			PowersCompat.learnThrown(doer, "form:" + formId, 0);
		}
	}

	/** A form landed by {@code doer} (on {@code on}, if one): everyone watching counts it. */
	public static void sawForm(ServerLevel level, LivingEntity doer, @Nullable LivingEntity on, String formId) {
		if (Forms.get(formId) != null) {
			saw(level, doer, on, "form:" + formId);
		}
	}

	/** {@code doer}'s heavy blow in the pit landed on {@code on}: everyone watching counts their boxing style. */
	public static void sawBoxing(ServerLevel level, LivingEntity doer, @Nullable LivingEntity on) {
		if (PowersCompat.boxing()) {
			saw(level, doer, on, "box:" + pitStyle(doer));
		}
	}

	/** The form a schooled guard's move of {@code family} is drawn from. */
	public static String formOf(Forms.Family family) {
		return switch (family) {
			case BLADE -> "crescent_sweep";
			case AXE -> "cleave";
			case SPEAR -> "spear_lunge";
			case FIST -> "ground_stomp";
			case KNIFE -> "marked_quarry";
			case CLAW -> "rending_claw";
			case BLUNT -> "guardbreaker";
			case SCYTHE -> "leg_reap";
		};
	}

	/**
	 * A pit fighter's boxing style: by their people, as a teacher's ({@link BoxingTeachers}): the Emberborn box inside, the
	 * Stoneborn at range, Earthlings on the counter, the Sylvans kick (Branching); anyone else fights in one of the four, the same one always.
	 */
	public static String pitStyle(LivingEntity who) {
		Heritage.Kind people = VillagerHeritage.of(who);
		if (people == Heritage.Kind.EMBERBORN) {
			return "arrow_slit";
		}
		if (people == Heritage.Kind.STONEBORN) {
			return "long_guard";
		}
		if (people == Heritage.Kind.EARTHLING) {
			return "bastion";
		}
		if (people == Heritage.Kind.SYLVAN) {
			// (the light-footed Sylvans kick: Branching)
			return "branching";
		}
		String[] styles = {"arrow_slit", "long_guard", "bastion", "branching"};
		return styles[Math.floorMod(who.getUUID().hashCode(), styles.length)];
	}

	private static void saw(ServerLevel level, LivingEntity doer, @Nullable LivingEntity on, String move) {
		if (PowersCompat.learning()) {
			// (the Within) counted with every other move, in Powers' one ledger
			PowersCompat.learnLanded(doer, on, move);
			return;
		}
		for (ServerPlayer player : level.players()) {
			if (player != doer && sees(player, doer, on)) {
				count(player, move);
			}
		}
	}

	/** Whether {@code player} saw {@code doer}'s move land. */
	static boolean sees(ServerPlayer player, LivingEntity doer, @Nullable LivingEntity on) {
		if (!player.isAlive() || player.isSpectator() || Downed.isDowned(player) || player.distanceToSqr(doer) > RANGE * RANGE) {
			return false;
		}
		if (player == on) {
			return true;
		}
		Vec3 to = doer.getEyePosition().subtract(player.getEyePosition());
		if (to.lengthSqr() < 1.0E-4) {
			return true;
		}
		return player.getViewVector(1.0F).dot(to.normalize()) >= SIGHT && player.hasLineOfSight(doer);
	}

	private static void count(ServerPlayer player, String move) {
		boolean form = move.startsWith("form:");
		String id = move.substring(move.indexOf(':') + 1);
		Map<String, Integer> seen = new HashMap<>(player.getAttachedOrElse(SEEN, Map.of()));
		if (form && Forms.knows(player, id)) {
			if (seen.remove(move) != null) {
				player.setAttached(SEEN, Map.copyOf(seen));
			}
			return;
		}
		int n = Math.min(TIMES, seen.getOrDefault(move, 0) + 1);
		seen.put(move, n);
		if (n >= TIMES && learn(player, form, id)) {
			seen.remove(move);
		}
		player.setAttached(SEEN, Map.copyOf(seen));
	}

	/** Teaches what was watched, free; false if it can't be learned yet. */
	private static boolean learn(ServerPlayer player, boolean form, String id) {
		if (form) {
			// (taught as any teacher teaches it, told on the action bar; its perk is marked taught on the skill web, free)
			return Forms.teach(player, id) || Forms.knows(player, id);
		}
		int got = PowersCompat.boxingWatched(player, id);
		if (got == 1) {
			player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.watching.boxing",
				Component.translatable("boxing.jaymospowers.style." + id)).withStyle(ChatFormatting.GOLD));
			player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 0.6F, 1.4F);
		}
		// (known already: nothing left to learn; can't yet: kept at the full count)
		return got != -1;
	}

	/** How often {@code player} has seen {@code move} land (for the tests and the menus). */
	public static int seen(Player player, String move) {
		return player.getAttachedOrElse(SEEN, Map.of()).getOrDefault(move, 0);
	}
}

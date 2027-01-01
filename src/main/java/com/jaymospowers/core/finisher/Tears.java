package com.jaymospowers.core.finisher;

import com.jaymospowers.core.BladeBlood;
import com.jaymospowers.core.Dismember;
import com.jaymospowers.core.Shakes;
import com.jaymospowers.core.wounds.BodyPlan;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;

/**
 * The raging Brute's and the orc's executions by hand (Andy, on Limb by Limb's head and spine: "it should also be an
 * execution for a raging brute or Orc"; on its split: "Split a body in half by hand ... as a raging brute or orc
 * execution"). Bare hands on a downed person, at their head, as the neck snap is:
 * <ul>
 * <li><b>Torn Off</b> ({@link Finishers.Kind#TEAR_HEAD}): the head hauled up in both hands and torn off with the whole spine
 * coming out after it ({@link Dismember#tearHeadWithSpine}, always a spine: no chance to it).</li>
 * <li><b>Torn in Two</b> ({@link Finishers.Kind#TEAR_SPLIT}): both hands on the skull, pulled apart from the crown down to the
 * groin, and the two halves go down to either side ({@link Dismember#tearInTwo}, the split's own look).</li>
 * </ul>
 * Who: one of orc blood, or a Brute while the rage burns (Kingdoms' {@code BruteTears}, by reflection: nobody without
 * Kingdoms). They're picked like any other bare-handed execution on the Within's Executions page (an orc or a Brute sees
 * them there, a Brute's only played in rage); with nothing picked, {@link #SHARE} of their bare-handed kills on a person
 * are one of the two at random, the rest the neck snap as before. The kill and the credit are the execution's own
 * ({@code Downed.execute}); the camera's shots are its beats', as every finisher's.
 */
public final class Tears {
	/** With nothing picked, the share of a raging Brute's or an orc's bare-handed kills on a person that tear (one of the two, at random). */
	public static final float SHARE = 0.5F;

	private Tears() {
	}

	/** Whether {@code player} may pick the tears on the Executions page: of orc blood, or a Brute (raging or not). */
	public static boolean may(Player player) {
		return com.jaymospowers.fight.FightModules.TEARS && Boolean.TRUE.equals(com.jaymospowers.compat.KingdomsCompat.call("fight.combat.BruteTears", "mayTear", new Class<?>[] {Player.class}, false,
			player));
	}

	/** Whether {@code player}'s bare hands tear now: of orc blood, or a Brute in a rage. */
	public static boolean able(Player player) {
		return com.jaymospowers.fight.FightModules.TEARS && Boolean.TRUE.equals(com.jaymospowers.compat.KingdomsCompat.call("fight.combat.BruteTears", "tearing", new Class<?>[] {Player.class}, false,
			player));
	}

	/** Whether {@code body} can take {@code kind}: built like a person, able to lose parts, its head still on (and for the split, both sides). */
	public static boolean tearable(LivingEntity body, Finishers.Kind kind) {
		if (BodyPlan.of(body) != BodyPlan.HUMANOID || !Dismember.canLoseParts(body) || Dismember.headless(body)) {
			return false;
		}
		return kind != Finishers.Kind.TEAR_SPLIT || (Dismember.missing(body) & Dismember.SIDES) == 0;
	}

	/** With nothing picked: one of the tears ({@link #SHARE} of the time, for one who {@link #able tears now}), or null for the usual. */
	static Finishers.@Nullable Kind usual(Player player, LivingEntity body, RandomSource random) {
		if (!able(player) || random.nextFloat() >= SHARE) {
			return null;
		}
		Finishers.Kind kind = random.nextBoolean() ? Finishers.Kind.TEAR_HEAD : Finishers.Kind.TEAR_SPLIT;
		if (!tearable(body, kind)) {
			kind = kind == Finishers.Kind.TEAR_SPLIT ? Finishers.Kind.TEAR_HEAD : Finishers.Kind.TEAR_SPLIT;
		}
		return tearable(body, kind) ? kind : null;
	}

	/**
	 * One of a tear's beats on {@code body}: the neck or the skull straining in the hands (bone creaking, flesh giving, a
	 * little blood), and at the last ({@code kill}) the wet rip and the crack of it giving way. The part itself comes off
	 * in the death ({@code Finishers#dies}).
	 */
	static void blow(ServerLevel level, LivingEntity body, Finishers.Kind kind, boolean kill) {
		double x = body.getX(), y = body.getY() + 0.3, z = body.getZ();
		RandomSource random = level.getRandom();
		if (kill) {
			level.playSound(null, x, y, z, SoundEvents.HONEY_BLOCK_BREAK, SoundSource.PLAYERS, 1.0F, 0.5F);
			level.playSound(null, x, y, z, SoundEvents.SLIME_SQUISH, SoundSource.PLAYERS, 1.2F, 0.4F);
			level.playSound(null, x, y, z, SoundEvents.BONE_BLOCK_BREAK, SoundSource.PLAYERS, 1.0F, kind == Finishers.Kind.TEAR_SPLIT ? 0.45F : 0.6F);
			BladeBlood.splash(body, kind == Finishers.Kind.TEAR_SPLIT ? 16.0F : 12.0F);
			Shakes.around(level, body.position(), Finishers.AROUND_RANGE, Finishers.AROUND_SHAKE);
			return;
		}
		// the strain: the hands haul, it holds
		level.playSound(null, x, y, z, SoundEvents.HONEY_BLOCK_SLIDE, SoundSource.PLAYERS, 0.9F, 0.5F + random.nextFloat() * 0.1F);
		level.playSound(null, x, y, z, SoundEvents.SKELETON_HURT, SoundSource.PLAYERS, 0.5F, 0.55F + random.nextFloat() * 0.1F);
		level.playSound(null, x, y, z, SoundEvents.ARMOR_EQUIP_LEATHER.value(), SoundSource.PLAYERS, 0.6F, 0.6F);
		BladeBlood.blunt(body, 4.0F);
	}
}

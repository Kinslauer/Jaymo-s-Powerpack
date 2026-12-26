package com.jaymospowers.fight;

import com.jaymospowers.baubles.HandPlace;
import com.jaymospowers.boxing.Boxing;
import com.jaymospowers.boxing.BoxingGear;
import com.jaymospowers.boxing.BoxingKit;
import com.jaymospowers.compat.KingdomsCompat;
import com.jaymospowers.core.Carry;
import com.jaymospowers.gear.WeaponKind;
import com.jaymospowers.implant.SpringBlades;
import com.jaymospowers.power.nanite.form.NanoTools;
import com.jaymospowers.power.zfighter.ZFighterLineage;
import com.jaymospowers.stamina.Feathers;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/**
 * Bare hands on the new core (CR-10): in combat mode a player's punches are strokes of {@link Style#FIST}, both hands taking
 * turns, the fist and forearm swept as a blade is. Fist weapons too, worn (their damage is on the player already) or over the
 * fist in the hand. Off with {@code fists} in {@code fight.properties}: a bare hand hits as the game has it.
 *
 * <p>Andy's pace (2026-12-18, doubled 2026-12-22): a punch every {@link #SLOWEST} ticks with no Finesse to {@link #QUICKEST}
 * at 100, slowed by armour past a full set of leather unless there's Might to carry it, and half as quick out of stamina.
 */
public final class Fists {
	/** Ticks a punch takes at Finesse 0 and at Finesse 100; never quicker than two (one to go out, one to land). */
	static final float SLOWEST = 3.5F, QUICKEST = 1.5F;
	static final int LEAST = 2;
	/** The Finesse taken without Kingdoms. */
	static final int NO_ATTRIBUTES = 25;
	/** Armour and toughness worn free of slowing, how much slower each point past it makes a punch, and the points a point of Might carries. */
	static final int FREE_ARMOUR = 7;
	static final float PER_ARMOUR = 0.02F, MIGHT_CARRIES = 0.5F;
	/** Out of stamina, this many times slower. */
	static final float GASSED = 2.0F;
	/** The share of a weapon's camera kick a punch gives. */
	static final float KICK = 0.35F;

	/** The three punches, each thrown by either hand ({@link #punch}). */
	static final int STRAIGHT = 0, HOOK = 1, UPPERCUT = 2;

	private Fists() {
	}

	/** The punch of that {@code shape} by the main hand or the off. */
	static Move punch(int shape, boolean main) {
		return Style.FIST.moves[switch (shape) {
			case HOOK -> main ? 5 : 2;
			case UPPERCUT -> main ? 3 : 4;
			default -> main ? 1 : 0;
		}];
	}

	/**
	 * The punch at {@code number} in the string: the hands in turn whatever way it's steered, the lead one first. A bare
	 * hand and the Arrow Slit: jab, cross, lead hook, and the uppercut to finish; steered to a side the straight ones are
	 * hooks, and forward or back straight. The Long Guard and the Bastion throw straight ones all the way, the Bastion
	 * southpaw, off its main hand.
	 */
	static Move choose(LivingEntity body, int number, int direction) {
		Boxing.Style style = FightModules.BOXING && body instanceof Player player ? Boxing.boxing(player) : null;
		boolean second = number % 2 == 0, main = style == Boxing.Style.BASTION ? !second : second;
		boolean steered = FightModules.STEERING && direction != Strings.NONE;
		boolean straight = style == Boxing.Style.LONG_GUARD || style == Boxing.Style.BASTION;
		boolean round = steered && number != Strings.FINISH ? direction == Strings.A || direction == Strings.D : !straight && number > 2;
		return punch(!round ? STRAIGHT : second ? UPPERCUT : HOOK, main);
	}

	/** The style {@code entity} fights in with what is in hand, or null; a player's empty hand is a fist. */
	public static @org.jspecify.annotations.Nullable Style style(LivingEntity entity) {
		ItemStack main = entity.getMainHandItem();
		return entity instanceof Player player && punches(player, main) ? Style.FIST : Style.of(main);
	}

	/**
	 * Whether {@code player} punches with {@code main} in hand: nothing, or a weapon worn over the fist. Not while the bare
	 * hand is something else's: a Nanite suit's tools, spring blades, a Great Ape's paws.
	 */
	private static boolean punches(Player player, ItemStack main) {
		if (!FightModules.FISTS) {
			return false;
		}
		if (!main.isEmpty()) {
			return WeaponKind.of(main) == WeaponKind.FIST && !BoxingGear.strapsOn(main) || BoxingKit.knuckles(main) >= 0;
		}
		return !NanoTools.active(player) && !SpringBlades.out(player) && !ZFighterLineage.ape(player);
	}

	/** Whether {@code now} is still what the fighter struck with: the same thing in hand, or the hand still empty. */
	static boolean same(ItemStack was, ItemStack now) {
		return was == now || was.isEmpty() && now.isEmpty();
	}

	/** The weapon whose enchantments and wear a blow is: what's held, or for an empty hand the fist weapon worn. */
	static ItemStack weapon(LivingEntity owner) {
		return owner instanceof Player player ? HandPlace.main(player) : owner.getMainHandItem();
	}

	/** Ticks {@code body}'s punches take, start to the next, before they're rounded ({@link #ticks}). */
	static float cycle(LivingEntity body) {
		if (!(body instanceof Player player)) {
			return SLOWEST;
		}
		int finesse = KingdomsCompat.finesse(player);
		float ticks = Mth.lerp(Mth.clamp((finesse < 0 ? NO_ATTRIBUTES : finesse) / 100.0F, 0.0F, 1.0F), SLOWEST, QUICKEST);
		if (player.isCreative()) {
			return ticks;
		}
		float over = Carry.armourWeight(player) - FREE_ARMOUR - Math.max(0, KingdomsCompat.might(player)) * MIGHT_CARRIES;
		ticks *= 1.0F + Math.max(0.0F, over) * PER_ARMOUR;
		return Feathers.view(player).exhausted() ? ticks * GASSED : ticks;
	}

	/** Whole ticks for the punch numbered {@code count}, so that many of them come to {@code cycle} each (3.5 is three, four, three, four). */
	static int ticks(float cycle, int count) {
		return Math.max(LEAST, Mth.floor(cycle * (count + 1)) - Mth.floor(cycle * count));
	}
}

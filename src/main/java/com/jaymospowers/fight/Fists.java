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
import java.util.HashSet;
import java.util.Set;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/**
 * Bare hands on the new core (CR-10): in combat mode a player's punches are strokes of {@link Style#FIST}, both hands taking
 * turns, the fist and forearm swept as a blade is. Fist weapons too, worn (their damage is on the player already) or over the
 * fist in the hand. Off with {@code fists} in {@code fight.properties}: a bare hand hits as the game has it.
 *
 * <p>Punch tempo: a punch every {@link #SLOWEST} ticks with no Finesse to {@link #QUICKEST}
 * at 100, slowed by armour past a full set of leather unless there's Might to carry it, and half as quick out of stamina.
 */
public final class Fists {
	/** Ticks a punch takes at Finesse 0 and at Finesse 100; special rushes still use their own minimum. */
	static final float SLOWEST = 9.0F, QUICKEST = 6.0F;
	static final int LEAST = 2;
	/** How many times harder a blow of the string lands, for its slower tempo; a rush, a launch or a plunge keeps its own pace and force. */
	static final float STRING_DAMAGE = 2.0F;
	/** World ticks per clip tick when drawing a blow back. */
	public static final int RETURN_STRETCH = 2;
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
	/** How many of {@link Style#FIST}'s strokes are those punches; then come the kicks and a power's strokes, by their place. */
	static final int PUNCHES = 6;
	public static final int ROUNDHOUSE = 6, REAR_ROUNDHOUSE = 7, BACK_KICK = 8, TORNADO_KICK = 9, FRONT_KICK = 10, SIDE_KICK = 11, AXE_KICK = 12, HOOK_KICK = 13,
		FLYING_SIDE_KICK = 14, KNEE = 15, LEG_SWEEP = 16, CRESCENT_KICK = 17, FLYING_DOUBLE_KICK = 18, ELBOW = 19, PALM = 20, DOUBLE_PALM = 21, DRAGON_FIST = 22,
		LEAD_ELBOW = 23, REAR_ELBOW = 24, BACKFIST = 25;
	/**
	 * Andy's Branching picks (2026-12-17): a kick hits harder and reaches half a block further than a punch ({@link #KICK_PAST}
	 * is what the leg doesn't make up of that), goes slower, and a blow taken mid-kick wears the kicker's posture double. Boots of
	 * iron and up hit a bit harder and slow it.
	 */
	static final float KICK_DAMAGE = 1.35F, KICK_PAST = 0.38F, KNEE_PAST = 0.25F, KICK_PACE = 1.25F, MID_KICK_POSTURE = 2.0F, BOOTS_DAMAGE = 1.15F, BOOTS_PACE = 1.1F;
	/** How much armour makes boots heavy, and how low over the ground a kick is swept (blocks). */
	static final double HEAVY_BOOTS = 2.0, SKIM = 0.06;
	/** A gassed boxer's blows: this share lost, and never more than this much damage (before {@link #weight}). */
	static final float GASSED_CUT = 0.45F, GASSED_CAP = 2.0F;
	/** The Arrow Slit's tight guard costs this many times the stamina a block takes. */
	static final float ARROW_SLIT_BLOCK = 1.5F;

	private Fists() {
	}

	/** Whether {@code move} of {@code style} is a kick. */
	public static boolean kick(@org.jspecify.annotations.Nullable Style style, @org.jspecify.annotations.Nullable Move move) {
		return style == Style.FIST && move != null && move.index() >= ROUNDHOUSE && move.index() <= FLYING_DOUBLE_KICK;
	}

	static boolean kick(@org.jspecify.annotations.Nullable Move move) {
		return kick(Style.FIST, move);
	}

	/** Whether {@code body} is in a kick, on one leg. */
	static boolean kicking(LivingEntity body) {
		Swing swing = Swing.of(body);
		return swing != null && swing.state == Swing.State.ATTACK && kick(swing.style, swing.move);
	}

	/** How much further than a punch {@code move} lands (blocks). */
	public static float reach(Style style, @org.jspecify.annotations.Nullable Move move) {
		return !kick(style, move) ? 0.0F : move.index() == KNEE ? KNEE_PAST : KICK_PAST;
	}

	/** Lays {@code rig}'s edge on what {@code move} strikes with: a fist, an elbow, a foot or a knee. */
	public static void strikeWith(com.jaymospowers.fight.anim.BodyRig rig, Move move) {
		if (move.index() == KNEE) {
			rig.kneeWith(move.off());
		} else if (kick(move)) {
			rig.kickWith(move.off());
		} else if (KinStrings.elbow(move)) {
			rig.elbowWith(move.off());
		} else {
			rig.strikeWith(move.off());
		}
	}

	/** How many times a punch's ticks {@code body}'s {@code move} takes. */
	static float slowness(LivingEntity body, Move move) {
		return !kick(move) ? KinStrings.slowness(move) : heavyBoots(body) ? KICK_PACE * BOOTS_PACE : KICK_PACE;
	}

	/** Whether {@code body} kicks in heavy boots: iron and up. */
	static boolean heavyBoots(LivingEntity body) {
		ItemStack feet = body.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.FEET);
		if (feet.isEmpty()) {
			return false;
		}
		double armour = 0.0;
		for (var entry : feet.getOrDefault(net.minecraft.core.component.DataComponents.ATTRIBUTE_MODIFIERS, net.minecraft.world.item.component.ItemAttributeModifiers.EMPTY).modifiers()) {
			if (entry.attribute().is(net.minecraft.world.entity.ai.attributes.Attributes.ARMOR)) {
				armour += entry.modifier().amount();
			}
		}
		return armour >= HEAVY_BOOTS;
	}

	/** Whether {@code body} is a boxer with no stamina left. */
	static boolean gassed(LivingEntity body) {
		return body instanceof Player player && FightModules.BOXING && Boxing.gassed(player);
	}

	/** How many times a block's stamina {@code body}'s guard costs. */
	static float blockCost(LivingEntity body) {
		return FightModules.BOXING && body instanceof Player player && Boxing.boxing(player) == Boxing.Style.ARROW_SLIT && Guard.bare(body) ? ARROW_SLIT_BLOCK : 1.0F;
	}

	/** What {@code swing}'s owner's boots and wind make of its blow. */
	static float force(Swing swing) {
		if (swing.style != Style.FIST) {
			return 1.0F;
		}
		return (kick(swing.move) && heavyBoots(swing.owner) ? BOOTS_DAMAGE : 1.0F) * (swing.gassed ? 1.0F - GASSED_CUT : 1.0F);
	}

	/** What {@code swing}'s tempo makes of its damage (not of its strength in a clash). */
	static float weight(Swing swing) {
		return swing.measured ? STRING_DAMAGE : 1.0F;
	}

	static float capped(Swing swing, float damage) {
		return swing.gassed ? Math.min(GASSED_CAP * weight(swing), damage) : damage;
	}

	/** The punch of that {@code shape} by the main hand or the off. */
	static Move punch(int shape, boolean main) {
		return Style.FIST.moves[switch (shape) {
			case HOOK -> main ? 5 : 2;
			case UPPERCUT -> main ? 3 : 4;
			default -> main ? 1 : 0;
		}];
	}

	/** Whether {@code body} has a fist weapon on each hand. */
	static boolean pair(LivingEntity body) {
		return style(body) == Style.FIST && BoxingKit.wornHeld(body, body.getMainHandItem()) && BoxingKit.wornHeld(body, body.getOffhandItem());
	}

	/** {@code move} thrown by {@code hand} ({@link Wield#MAIN}, {@link Wield#OFF}) if it's a punch and a hand was asked for. */
	static Move by(Move move, int hand) {
		return hand != Wield.MAIN && hand != Wield.OFF || move.index() >= PUNCHES ? move : punch(shape(move.index()), hand == Wield.MAIN);
	}

	/** Which of the three the punch at {@code index} is, whichever hand's. */
	static int shape(int index) {
		return index == 2 || index == 5 ? HOOK : index == 3 || index == 4 ? UPPERCUT : STRAIGHT;
	}

	/**
	 * The punch at {@code number} in the string: the hands in turn whatever way it's steered, the lead one first. A bare
	 * hand and the Arrow Slit: jab, cross, lead hook, and the uppercut to finish; steered to a side the straight ones are
	 * hooks, and forward or back straight. The Long Guard and the Bastion throw straight ones all the way, the Bastion
	 * southpaw, off its main hand. Branching kicks: the lead roundhouse, the rear one, the back kick, and the uppercut to
	 * finish (no style ends in a kick unless its owner sets one at the Within rack; {@link FrontKick} is on its own key); steered, a front kick ahead, a roundhouse from the side held, a side kick back; off the ground, the flying one.
	 * A power's own art comes before any of it ({@link FistArt}), then a Solmeri's strings ({@link KinStrings}).
	 */
	static Move choose(LivingEntity body, int number, int direction) {
		Move picked = body instanceof net.minecraft.server.level.ServerPlayer player ? picked(player, number, direction) : null;
		if (picked != null) {
			return picked;
		}
		return automatic(body, number, direction, FightModules.BOXING && body instanceof Player player ? Boxing.boxing(player) : null);
	}

	/** At the rack the fighter may have a weapon out or combat mode off. */
	public static Move preview(Player player, int slot) {
		return automatic(player, slot == Strings.FINISH ? Strings.FINISH : 1, slot == Strings.FINISH ? Strings.NONE : slot,
			FightModules.BOXING ? Boxing.style(player) : null);
	}

	private static Move automatic(LivingEntity body, int number, int direction, Boxing.@org.jspecify.annotations.Nullable Style style) {
		Move art = body instanceof net.minecraft.server.level.ServerPlayer player ? FistArt.pick(player, number, direction) : null;
		if (art != null) {
			return art;
		}
		Move kin = style == null ? KinStrings.choose(body, number, direction) : null;
		if (kin != null) {
			return kin;
		}
		boolean second = number % 2 == 0, main = style == Boxing.Style.BASTION ? !second : second;
		boolean steered = FightModules.STEERING && direction != Strings.NONE;
		if (style == Boxing.Style.BRANCHING) {
			boolean left = (direction == Strings.A) == (body.getMainArm() == net.minecraft.world.entity.HumanoidArm.RIGHT);
			if (number == Strings.FINISH) {
				return punch(UPPERCUT, true);
			}
			return Style.FIST.moves[!body.onGround() ? FLYING_SIDE_KICK
				: !steered ? number == 1 ? ROUNDHOUSE : number == 2 ? REAR_ROUNDHOUSE : BACK_KICK
				: direction == Strings.W ? FRONT_KICK : direction == Strings.S ? SIDE_KICK : left ? ROUNDHOUSE : REAR_ROUNDHOUSE];
		}
		boolean straight = style == Boxing.Style.LONG_GUARD || style == Boxing.Style.BASTION;
		boolean round = steered && number != Strings.FINISH ? direction == Strings.A || direction == Strings.D : !straight && number > 2;
		return punch(!round ? STRAIGHT : second ? UPPERCUT : HOOK, main);
	}

	/** The blow {@code player} set for that place of their string at the Within rack, as long as it's still theirs to throw; else null. */
	static @org.jspecify.annotations.Nullable Move picked(net.minecraft.server.level.ServerPlayer player, int number, int direction) {
		int pick = Strings.row(player, Style.FIST, player.getMainHandItem()).get(Strings.place(number, direction));
		return pick < 0 || !FistArt.offers(player).contains(pick) ? null : selected(pick, number);
	}

	public static Move selected(int pick, int number) {
		return pick < PUNCHES ? punch(shape(pick), number % 2 == 0) : Style.FIST.moves[pick];
	}

	/** The style {@code entity} fights in with what is in hand, or null; a player's empty hand is a fist. */
	public static @org.jspecify.annotations.Nullable Style style(LivingEntity entity) {
		ItemStack main = entity.getMainHandItem();
		return entity instanceof Player player && punches(player, main) || main.isEmpty() && entity instanceof com.jaymospowers.core.within.WithinShadow && FightModules.FISTS
			? Style.FIST : Style.of(main);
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
	/** Whether {@code swing} is the guard key's kick with a weapon in the hand: the weapon has no part in it. */
	static boolean armedKick(Swing swing) {
		return swing.guardKick && style(swing.owner) != Style.FIST;
	}

	/** The attack damage {@code swing} starts from: its owner's, without the held weapon's share if the blow is a kick. */
	static float base(Swing swing) {
		AttributeInstance damage = swing.owner.getAttribute(Attributes.ATTACK_DAMAGE);
		if (damage == null) {
			return 1.0F;
		}
		if (!armedKick(swing)) {
			return (float) damage.getValue();
		}
		Set<Identifier> held = new HashSet<>();
		swing.owner.getMainHandItem().forEachModifier(EquipmentSlot.MAINHAND, (attribute, modifier) -> {
			if (attribute.is(Attributes.ATTACK_DAMAGE)) {
				held.add(modifier.id());
			}
		});
		double flat = damage.getBaseValue(), share = 1.0, times = 1.0;
		for (AttributeModifier modifier : damage.getModifiers()) {
			if (held.contains(modifier.id())) {
				continue;
			}
			switch (modifier.operation()) {
				case ADD_VALUE -> flat += modifier.amount();
				case ADD_MULTIPLIED_BASE -> share += modifier.amount();
				case ADD_MULTIPLIED_TOTAL -> times *= 1.0 + modifier.amount();
			}
		}
		return (float) Math.max(0.0, flat * share * times);
	}


	/** Keep the stamina cost per blow independent of the longer animation. */
	public static float pace(Player player) {
		return cycle(player, 3.5F, 1.5F);
	}

	/** Ticks {@code body}'s punches take, start to the next, before they're rounded ({@link #ticks}). */
	static float cycle(LivingEntity body) {
		return cycle(body, SLOWEST, QUICKEST);
	}

	private static float cycle(LivingEntity body, float slowest, float quickest) {
		if (!(body instanceof Player player)) {
			return slowest;
		}
		int finesse = KingdomsCompat.finesse(player);
		float ticks = Mth.lerp(Mth.clamp((finesse < 0 ? NO_ATTRIBUTES : finesse) / 100.0F, 0.0F, 1.0F), slowest, quickest);
		if (player.isCreative()) {
			return ticks;
		}
		float over = Carry.armourWeight(player) - FREE_ARMOUR - Math.max(0, KingdomsCompat.might(player)) * MIGHT_CARRIES;
		ticks *= 1.0F + Math.max(0.0F, over) * PER_ARMOUR;
		return Feathers.view(player).exhausted() ? ticks * GASSED : ticks;
	}

	/** Whole ticks for the punch numbered {@code count}, so that many of them come to {@code cycle} each (7.5 alternates seven and eight). */
	static int ticks(float cycle, int count) {
		return Math.max(LEAST, Mth.floor(cycle * (count + 1)) - Mth.floor(cycle * count));
	}
}

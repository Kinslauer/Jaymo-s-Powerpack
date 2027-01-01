package com.jaymoskingdoms.fight.tactics;

import com.jaymoskingdoms.bosses.Duellists;
import com.jaymoskingdoms.BetterCombatBridge;
import com.jaymoskingdoms.Downed;
import com.jaymoskingdoms.McaCompat;
import com.jaymoskingdoms.PowersCompat;
import com.jaymoskingdoms.Rulers;
import com.jaymoskingdoms.night.undead.RisenBodies;
import java.util.ArrayList;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ProjectileWeaponItem;
import net.minecraft.world.item.component.AttackRange;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Patch 3 of the fighting AI (shields and blows; the ideas are Hostile Humans', none of its code): how a fighter times and spaces
 * its blows. For the humanoid melee fighters {@link MobCombat} knows ({@link MobCombat#humanoid}), whoever runs them: Better
 * Combat's swings ({@link MobCombat#attackTick}), the game's melee goal ({@code MeleeAttackGoalMixin}) or MCA's melee task
 * ({@code McaMeleeSwingMixin}, {@link #brainStep}).
 * <ul>
 * <li><b>Jump crits</b> (ml-crit): with a heavy weapon ({@link #heavy}: an axe, a great sword, a hammer or mace) it now and then
 * ({@link #JUMP_CHANCE}, {@link #JUMP_COOLDOWN} apart) jumps so the blow lands as it comes down ({@link #JUMP_LEAD} ticks after
 * leaving the ground): a falling blow hits {@link #CRIT_DAMAGE} times as hard, with a critical's sparks and sound
 * ({@code MobBlowMixin}). A Better Combat swing plans the jump from its wind-up; the game's blow and MCA's wait for the fall, and
 * jump only with the foe within its reach and a jump's carry ({@link #JUMP_TRAVEL}), never while chasing.</li>
 * <li><b>Full charge</b>: any weapon swings no sooner than its full charge after the last swing ({@link #fullCharge}, a player's
 * attack-strength time), so quick weapons never spam; but a blow in the counter window after a block ({@link MobShields#countering})
 * comes at once.</li>
 * <li><b>Spacing by reach</b> (ml-reach): each fighter knows its weapon's reach ({@link #reach}: Better Combat's range, else one
 * by kind of weapon). After a blow, a foe left inside {@link #CLOSE_SHARE} of it is stepped back from, facing it, to
 * {@link #HOLD_SHARE} of it, for at most {@link #BACK_MOST} ticks and never off a drop or into lava; so spears and long blades
 * hold off and daggers stay close. The step back never goes past the reach it can really strike from ({@link #hitReach}: a Better
 * Combat swing's start, else the game's own melee reach), and fists and things that aren't weapons ({@link #weapon}) never step back.
 * Where it strikes from is left as it was: the game's reach (and an item's own attack range) for its blow, Better Combat's for its
 * swing.</li>
 * </ul>
 * Never at a downed body, never from one making an arrest, falling back or otherwise busy ({@link Comrades#busy}).
 */
public final class Blows {
	/** ml-crit: the chance a heavy hitter times a jump for a blow, and the least time between two (ticks). */
	static final float JUMP_CHANCE = 0.3F;
	static final int JUMP_COOLDOWN = 60;
	/** Rolled no more often than this (ticks) where there's no wind-up to plan by. */
	static final int ROLL_GAP = 20;
	/** The blow lands this long after the jump (ticks: past the top, coming down); a wind-up shorter than the least gets no jump. */
	static final int JUMP_LEAD = 8, LEAST_LEAD = 6;
	/** A jump this recent (ticks) still counts for its blow. */
	static final int JUMP_WINDOW = 14;
	/** A little carry toward the foe on the jump (blocks a tick); without a wind-up it jumps only with the foe this much (blocks) past its reach. */
	static final double JUMP_CARRY = 0.12, JUMP_TRAVEL = 1.0;
	/** A falling blow's damage, as a player's critical. */
	static final float CRIT_DAMAGE = 1.5F;
	/** A charge never quicker than this (ticks), whatever the weapon. */
	static final int LEAST_CHARGE = 4;
	/**
	 * (Andy, 2026-12-22: "can you double the base fist attack speed?") Bare fists' charge (ticks): a punch, up and done, is
	 * two at the quickest, so MobCombat's own fist pace sets the rhythm (twice vanilla's, as players' fists).
	 */
	static final int FIST_CHARGE = 2;
	/** ml-reach: a foe this close (a share of its reach) after a blow is stepped back from, to this share; for at most this long (ticks), within this long of the blow. */
	static final double CLOSE_SHARE = 0.6, HOLD_SHARE = 0.85;
	static final int BACK_MOST = 12, BACK_WINDOW = 16;
	static final float BACK_SPEED = 1.0F;
	/** The step back stops this share of the way out to the reach it can really strike from, and needs at least this room (blocks). */
	static final double HIT_KEEP = 0.9, BACK_LEAST = 0.3;
	/**
	 * ({@link Duellists#stepsBack}) Right out of reach instead: this far past the reach it strikes from (blocks), for this long at
	 * most, at this pace (blocks a tick: under a person's {@link com.jaymoskingdoms.fight.pathing.TopSpeeds}), and not again for this long.
	 */
	static final double FAR_PAST = 1.6, FAR_PACE = 0.18;
	static final int FAR_MOST = 14, FAR_AGAIN = 60;
	/** A hard blow's taken puts its own off by this much (ticks), and not again for this long. */
	static final int PUT_OFF = 12, PUT_OFF_AGAIN = 60;
	/** The game's melee goal waits this long between blows (ticks). */
	private static final int GOAL_WAIT = 20;
	/** The game's own melee reach past a mob's box (blocks), as {@code Mob.isWithinMeleeAttackRange} has it with no attack range on the item. */
	static final double GAME_REACH = Math.sqrt(2.04F) - 0.6F;
	/** Without Better Combat: reach (blocks, from the eyes to the foe's body) by kind of weapon. */
	static final double REACH_SPEAR = 3.75, REACH_LONG = 3.25, REACH_SWORD = 3.0, REACH_HEAVY = 2.75, REACH_OTHER = 2.6, REACH_SHORT = 2.25;

	/** Better Combat's categories of heavy weapons, and the names of heavy weapons without it. */
	static final Set<String> HEAVY_CATEGORIES = Set.of("axe", "double_axe", "claymore", "hammer", "mace");
	static final String[] HEAVY_NAMES = {"hammer", "claymore", "greatsword", "great_sword", "greataxe", "great_axe", "battleaxe", "battle_axe", "maul", "kanabo"};
	/** Names of long and short weapons without Better Combat. */
	static final String[] LONG_NAMES = {"glaive", "halberd", "pike", "lance", "claymore", "greatsword", "great_sword", "zweihander"};
	static final String[] SHORT_NAMES = {"dagger", "knife", "dirk", "sai", "tanto"};
	/** Names of two-handed weapons without Better Combat (no shield with these). */
	static final String[] TWO_HANDED_NAMES = {"hammer", "maul", "claymore", "greatsword", "great_sword", "greataxe", "great_axe", "battleaxe", "battle_axe",
		"zweihander", "halberd", "glaive", "pike", "flamebladed", "lochaber", "ranseur", "guisarme", "ahlspiess", "naginata", "odachi", "dadao", "bardiche", "kanabo"};

	private static final class State {
		long jumpedAt = Long.MIN_VALUE / 2, nextJump, nextRoll, lastBlow = Long.MIN_VALUE / 2, critAt = Long.MIN_VALUE / 2;
		/** A Better Combat swing's planned jump (game time; 0 none) and its foe. */
		long jumpAt;
		@Nullable LivingEntity jumpFoe;
		/** The blow a step back was taken after, and stepping back until. */
		long backedFor = Long.MIN_VALUE / 2, backUntil;
		/** The blow it last made up its mind after whether to step right out of reach, whether it is doing so, and when it next may. */
		long rolledFor = Long.MIN_VALUE / 2, nextFar;
		/** Its blow done, still coming down from it or finishing its stroke, as of. */
		long stoodTo = Long.MIN_VALUE / 2;
		boolean far;
		/** A hard blow's taken: its own waits until, and when another may put it off again. */
		long heldUntil, nextPutOff;
	}

	private static final Map<Mob, State> STATES = new WeakHashMap<>();

	private Blows() {
	}

	/** From {@link MobShields#register}. */
	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(Blows::tick);
	}

	private static State state(Mob mob) {
		return STATES.computeIfAbsent(mob, m -> new State());
	}

	// ---- what it holds ---------------------------------------------------------------------------------------------------

	/** An axe, a great sword, a hammer or a mace: Powers' core if it knows the weapon, else the item's kind and name. */
	public static boolean heavy(ItemStack weapon) {
		if (weapon.isEmpty()) {
			return false;
		}
		Boolean core = BetterCombatBridge.heavy(weapon);
		if (core != null) {
			return core;
		}
		String category = MobCombat.ENABLED ? BetterCombatBridge.category(weapon) : null;
		if (category != null) {
			return HEAVY_CATEGORIES.contains(category);
		}
		return weapon.is(ItemTags.AXES) || weapon.is(Items.MACE) || named(weapon, HEAVY_NAMES);
	}

	/** Held in both hands: Powers' core if it knows the weapon, else a great sword, great axe, hammer or pole arm by name. */
	public static boolean twoHanded(ItemStack weapon) {
		if (weapon.isEmpty()) {
			return false;
		}
		Boolean core = BetterCombatBridge.twoHanded(weapon);
		if (core != null) {
			return core;
		}
		return named(weapon, TWO_HANDED_NAMES);
	}

	private static boolean named(ItemStack weapon, String[] names) {
		String path = BuiltInRegistries.ITEM.getKey(weapon.getItem()).getPath();
		for (String name : names) {
			if (path.contains(name)) {
				return true;
			}
		}
		return false;
	}

	/** A real weapon: a sword, an axe, a spear, a mace or a trident, anything the game counts as one, or one Powers' core knows. */
	public static boolean weapon(ItemStack held) {
		if (held.isEmpty()) {
			return false;
		}
		return Rearm.isMelee(held) || held.has(DataComponents.WEAPON) || BetterCombatBridge.styled(held);
	}

	/** Its weapon's reach (blocks, eyes to the foe's body): Powers' core range, else the item's own attack range, else by kind. */
	static double reach(Mob mob) {
		ItemStack weapon = mob.getMainHandItem();
		double core = BetterCombatBridge.reach(mob, weapon);
		if (core > 0.0) {
			return core;
		}
		AttackRange range = weapon.get(DataComponents.ATTACK_RANGE);
		if (range != null && range.effectiveMaxRange(mob) > REACH_SHORT) {
			return range.effectiveMaxRange(mob);
		}
		if (!weapon(weapon) || named(weapon, SHORT_NAMES)) {
			return REACH_SHORT;
		}
		if (weapon.is(ItemTags.SPEARS) || weapon.is(Items.TRIDENT)) {
			return REACH_SPEAR;
		}
		if (named(weapon, LONG_NAMES)) {
			return REACH_LONG;
		}
		if (weapon.is(ItemTags.SWORDS)) {
			return REACH_SWORD;
		}
		return heavy(weapon) ? REACH_HEAVY : REACH_OTHER;
	}

	/**
	 * How far (blocks, eyes to the foe's body) its blow can really be struck from: Powers' core strike reach when fighting on
	 * it, else the game's melee reach (its box grown by the item's own attack range, or by the game's short reach).
	 */
	public static double hitReach(Mob mob) {
		ItemStack held = mob.getMainHandItem();
		if (PowersCompat.armedFighter(mob)) {
			double core = BetterCombatBridge.reach(mob, held);
			if (core > 0.0) {
				return core;
			}
		}
		AttackRange range = held.get(DataComponents.ATTACK_RANGE);
		return mob.getBbWidth() / 2.0 + (range != null ? range.effectiveMaxRange(mob) : GAME_REACH) + RisenBodies.reach(mob);
	}

	/**
	 * Whether a swing may come {@code since} ticks after the last: a full charge since, or a counter after a block. Bare
	 * fists keep their own quick pace instead ({@link #FIST_CHARGE}, MobCombat's FIST_UPSWING and FIST_REST).
	 */
	static boolean charged(Mob mob, long since) {
		return since >= (mob.getMainHandItem().isEmpty() ? FIST_CHARGE : fullCharge(mob)) || MobShields.countering(mob);
	}

	/** A full charge with its weapon (ticks): a player's attack-strength time, 20 over the attack speed. */
	public static int fullCharge(Mob mob) {
		return Math.max(LEAST_CHARGE, (int) Math.ceil(20.0 / Math.max(0.5, MobCombat.attackSpeed(mob))));
	}

	/** A melee fighter this is for, at {@code foe}. */
	private static boolean fighter(Mob mob, @Nullable LivingEntity foe) {
		return foe != null && foe.isAlive() && !Downed.isDowned(foe) && mob.isAlive() && !mob.isPassenger() && !Downed.isDowned(mob)
			&& MobCombat.humanoid(mob) && !(mob.getMainHandItem().getItem() instanceof ProjectileWeaponItem) && !Comrades.busy(mob);
	}

	// ---- ml-crit ---------------------------------------------------------------------------------------------------------

	/** Whether it can jump for a blow now: a heavy weapon, on the ground, out of water, its last such jump long enough ago. */
	private static boolean canJump(Mob mob, State s, long now) {
		return heavy(mob.getMainHandItem()) && mob.onGround() && !mob.isInWater() && !mob.isInLava() && !mob.onClimbable() && now >= s.nextJump
			&& !mob.entityTags().contains(MobCombat.WAITING_TAG);
	}

	/** Up it goes, toward the foe a little. */
	private static void jump(Mob mob, State s, LivingEntity foe, long now) {
		s.jumpedAt = now;
		s.nextJump = now + JUMP_COOLDOWN;
		mob.getJumpControl().jump();
		Vec3 to = new Vec3(foe.getX() - mob.getX(), 0.0, foe.getZ() - mob.getZ());
		if (to.lengthSqr() > 1.0E-4) {
			mob.addDeltaMovement(to.normalize().scale(JUMP_CARRY));
		}
	}

	/**
	 * (from {@link MobCombat#attackTick}) A Better Combat swing has just started, its blow to land at {@code hitAt}: a heavy hitter
	 * may plan a jump {@link #JUMP_LEAD} before it.
	 */
	static void plan(Mob mob, LivingEntity foe, long hitAt, long now) {
		if (hitAt < 0 || !fighter(mob, foe)) {
			return;
		}
		State s = state(mob);
		long at = Math.max(now, hitAt - JUMP_LEAD);
		if (hitAt - at < LEAST_LEAD || !canJump(mob, s, now) || mob.getRandom().nextFloat() >= JUMP_CHANCE) {
			return;
		}
		s.jumpAt = at;
		s.jumpFoe = foe;
	}

	/**
	 * (the game's melee goal, MCA's melee task, with the blow ready and the foe in reach) Whether the blow waits: not yet a full charge
	 * since the last, or it is in the air from a jump for this blow and still going up. A heavy hitter may jump for it now (and
	 * the blow waits for the fall).
	 */
	public static boolean holds(Mob mob, LivingEntity foe) {
		if (!(mob.level() instanceof ServerLevel level) || !fighter(mob, foe)) {
			return false;
		}
		State s = state(mob);
		long now = level.getGameTime();
		if (now < s.heldUntil || !charged(mob, now - s.lastBlow)) {
			return true;
		}
		if (now - s.jumpedAt <= JUMP_WINDOW) {
			// up from a jump for this blow: it comes as it falls
			return !mob.onGround() && mob.getDeltaMovement().y >= 0.0;
		}
		// (only with the foe close enough for the jump to carry the blow onto it: no hopping along a chase)
		if (now >= s.nextRoll && canJump(mob, s, now) && MobCombat.gap(mob, foe) <= hitReach(mob) + JUMP_TRAVEL) {
			s.nextRoll = now + ROLL_GAP;
			if (mob.getRandom().nextFloat() < JUMP_CHANCE) {
				jump(mob, s, foe, now);
				return true;
			}
		}
		return false;
	}

	/**
	 * (st-heavy, {@link BandStyles}) A heavy hitter has just leapt in to strike: the leap counts as a jump for its blow (the blow waits
	 * for the fall, and a heavy weapon's lands as a falling critical), and for the jumps' cooldown.
	 */
	static void leapt(Mob mob, long now) {
		State s = state(mob);
		s.jumpedAt = now;
		s.nextJump = now + JUMP_COOLDOWN;
	}

	/** Whether {@code mob}'s blow now is a falling one from a jump for it. */
	private static boolean falling(Mob mob, State s, long now) {
		return now - s.jumpedAt <= JUMP_WINDOW && (s.critAt < s.jumpedAt || s.critAt == now) && !mob.onGround() && mob.getDeltaMovement().y < 0.0
			&& mob.fallDistance > 0.0 && !mob.isInWater() && !mob.onClimbable() && !mob.hasEffect(MobEffects.BLINDNESS) && heavy(mob.getMainHandItem());
	}

	/** (from {@code MobBlowMixin}, as {@code Mob.doHurtTarget} strikes) The blow's damage: a falling one is a critical. */
	public static float dealt(Mob mob, float damage) {
		if (!(mob.level() instanceof ServerLevel level)) {
			return damage;
		}
		long now = level.getGameTime();
		State s = STATES.get(mob);
		if (s == null) {
			if (!MobCombat.humanoid(mob)) {
				return damage;
			}
			s = state(mob);
		}
		s.lastBlow = now;
		// (an opening is good for one blow)
		MobShields.countered(mob);
		if (!falling(mob, s, now)) {
			return damage;
		}
		s.critAt = now;
		Vec3 at = mob.getEyePosition().add(Vec3.directionFromRotation(0.0F, mob.getYHeadRot()).scale(1.0)).add(0.0, -0.4, 0.0);
		level.sendParticles(ParticleTypes.CRIT, at.x, at.y, at.z, 12, 0.3, 0.3, 0.3, 0.3);
		level.playSound(null, mob.getX(), mob.getY(), mob.getZ(), SoundEvents.PLAYER_ATTACK_CRIT, mob.getSoundSource(), 1.0F, 0.9F);
		return damage * CRIT_DAMAGE;
	}

	/** (from {@link MobCombat}) A swing's blow has fallen, landed or not. */
	static void blown(Mob mob) {
		state(mob).lastBlow = mob.level().getGameTime();
	}

	/** When {@code mob} last struck (game time), landed or not; long ago if it hasn't. */
	public static long lastBlow(Mob mob) {
		State s = STATES.get(mob);
		return s == null ? Long.MIN_VALUE / 2 : s.lastBlow;
	}

	/** Whether {@code mob} is stepping back after a blow. */
	public static boolean backing(Mob mob) {
		State s = STATES.get(mob);
		return s != null && mob.level().getGameTime() < s.backUntil;
	}

	/** Whether a hard blow has put {@code mob}'s next off, and it isn't due yet. */
	public static boolean held(Mob mob) {
		State s = STATES.get(mob);
		return s != null && mob.level().getGameTime() < s.heldUntil;
	}

	/** A hard blow knocks {@code mob} off its rhythm: its next waits {@link #PUT_OFF} longer. False if one lately did. */
	public static boolean putOff(Mob mob) {
		State s = state(mob);
		long now = mob.level().getGameTime();
		if (now < s.nextPutOff) {
			return false;
		}
		s.nextPutOff = now + PUT_OFF_AGAIN;
		s.heldUntil = Math.max(now, s.lastBlow + Math.max(GOAL_WAIT, fullCharge(mob))) + PUT_OFF;
		return true;
	}

	// ---- ml-reach --------------------------------------------------------------------------------------------------------

	/**
	 * Every tick in a melee fight (the game's melee goal after its own tick; MCA's through {@link #brainStep}): after a blow, a foe
	 * left inside its weapon's reach is stepped back from toward that reach (never past where it can really strike from), facing
	 * it. Now and then it steps right out of reach instead ({@link Duellists#stepsBack}). True while it steps back. Never with fists or
	 * with something that isn't a weapon.
	 */
	public static boolean space(Mob mob, LivingEntity foe) {
		if (!(mob.level() instanceof ServerLevel level) || !weapon(mob.getMainHandItem()) || !fighter(mob, foe)) {
			return false;
		}
		State s = STATES.get(mob);
		if (s == null) {
			return false;
		}
		long now = level.getGameTime();
		if (MobCombat.blowWithin(mob, Integer.MAX_VALUE)) {
			// (a swing wound up: it stands to it)
			s.backUntil = 0;
			return false;
		}
		double reach = reach(mob), gap = MobCombat.gap(mob, foe);
		// (out to its weapon's reach, but never past where it can strike from; with no room between, no step back)
		double hold = Math.min(reach * HOLD_SHARE, hitReach(mob) * HIT_KEEP), close = Math.min(reach * CLOSE_SHARE, hold - BACK_LEAST);
		if (now >= s.backUntil) {
			if (now - Math.max(s.lastBlow, s.stoodTo) > BACK_WINDOW || s.backedFor == s.lastBlow) {
				return false;
			}
			if (s.rolledFor != s.lastBlow) {
				if (!mob.onGround() || PowersCompat.striking(mob)) {
					// one of Powers' strokes is stood to until it is over, and a falling blow until it lands
					s.stoodTo = now;
					return false;
				}
				s.rolledFor = s.lastBlow;
				s.far = now >= s.nextFar && Duellists.stepsBack(level, mob, foe);
			}
			if (!s.far && (close <= 0.0 || gap >= close)) {
				return false;
			}
			s.backedFor = s.lastBlow;
			s.backUntil = now + (s.far ? FAR_MOST : BACK_MOST);
			if (s.far) {
				s.nextFar = now + FAR_AGAIN;
			}
		}
		if (s.far) {
			hold = hitReach(mob) + FAR_PAST;
		} else if (close <= 0.0) {
			s.backUntil = 0;
			return false;
		}
		Vec3 back = new Vec3(mob.getX() - foe.getX(), 0.0, mob.getZ() - foe.getZ());
		if (gap >= hold || !mob.onGround() || back.lengthSqr() < 1.0E-4 || !footing(level, mob, back.normalize())
			|| s.far && !Duellists.footing(level, mob, back.normalize(), 1.0)) {
			s.backUntil = 0;
			return false;
		}
		mob.getNavigation().stop();
		mob.getLookControl().setLookAt(foe, 30.0F, 30.0F);
		// (squared to the foe, so the step back is straight away from it)
		float yaw = (float) Math.toDegrees(Math.atan2(-back.z, -back.x)) - 90.0F;
		mob.setYRot(yaw);
		mob.setYBodyRot(yaw);
		if (s.far) {
			Vec3 step = back.normalize().scale(FAR_PACE);
			mob.setDeltaMovement(step.x, mob.getDeltaMovement().y, step.z);
		} else {
			mob.getMoveControl().strafe(-BACK_SPEED, 0.0F);
		}
		return true;
	}

	/** A step of a block along {@code dir}: room to stand, floor under it no more than a block down, no lava. */
	static boolean footing(ServerLevel level, Mob mob, Vec3 dir) {
		BlockPos at = BlockPos.containing(mob.getX() + dir.x, mob.getY(), mob.getZ() + dir.z);
		if (!level.getBlockState(at).getCollisionShape(level, at).isEmpty() || !level.getBlockState(at.above()).getCollisionShape(level, at.above()).isEmpty()) {
			return false;
		}
		for (int dy = 0; dy <= 1; dy++) {
			if (level.getFluidState(at.below(dy)).is(FluidTags.LAVA)) {
				return false;
			}
		}
		return !level.getBlockState(at.below()).getCollisionShape(level, at.below()).isEmpty()
			|| !level.getBlockState(at.below(2)).getCollisionShape(level, at.below(2)).isEmpty();
	}

	/**
	 * A spot to come down on from a leap or a roll ({@code at}, the block its feet land in): room to stand, floor under it no more than
	 * two blocks down (no fall past a safe one), no lava or fire there or under it.
	 */
	static boolean landing(ServerLevel level, BlockPos at) {
		if (!level.getBlockState(at).getCollisionShape(level, at).isEmpty() || !level.getBlockState(at.above()).getCollisionShape(level, at.above()).isEmpty()) {
			return false;
		}
		for (int dy = 0; dy <= 1; dy++) {
			if (level.getFluidState(at.below(dy)).is(FluidTags.LAVA) || level.getBlockState(at.below(dy)).is(BlockTags.FIRE)) {
				return false;
			}
		}
		return !level.getBlockState(at.below()).getCollisionShape(level, at.below()).isEmpty()
			|| !level.getBlockState(at.below(2)).getCollisionShape(level, at.below(2)).isEmpty();
	}

	/**
	 * (from {@code Workers.step}, before an MCA villager's brain) Spacing for MCA's melee fighters: true while it steps back from its
	 * foe (its brain waits).
	 */
	public static boolean brainStep(Mob mob) {
		if (!McaCompat.isMca(mob)) {
			return false;
		}
		LivingEntity foe = Rulers.target(mob);
		return foe != null && space(mob, foe);
	}

	// ---- the planned jumps -----------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		if (STATES.isEmpty()) {
			return;
		}
		for (Map.Entry<Mob, State> e : new ArrayList<>(STATES.entrySet())) {
			Mob mob = e.getKey();
			State s = e.getValue();
			if (mob == null || !mob.isAlive() || mob.isRemoved()) {
				STATES.remove(mob);
				continue;
			}
			long now = mob.level().getGameTime();
			if (s.jumpAt > 0 && now >= s.jumpAt) {
				LivingEntity foe = s.jumpFoe;
				s.jumpAt = 0;
				s.jumpFoe = null;
				// (still wound up, the blow still to fall)
				if (fighter(mob, foe) && canJump(mob, s, now) && MobCombat.blowWithin(mob, JUMP_LEAD + 2)) {
					jump(mob, s, foe, now);
				}
			}
			if (s.jumpAt == 0 && now - s.lastBlow > 1200 && now - s.jumpedAt > 1200 && now > s.nextPutOff) {
				STATES.remove(mob);
			}
		}
	}
}

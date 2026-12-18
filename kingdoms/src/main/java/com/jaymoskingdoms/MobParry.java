package com.jaymoskingdoms;

import java.util.Map;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/**
 * (0.7.267) Fighters parry you back, the other half of Jaymo's Powers' guard (Andy: "Build those ideas too": enemies that
 * guard and parry). A mob fighting Better Combat's way ({@link MobCombat}) with a weapon or a shield:
 * <ul>
 * <li>A player's blow in the first {@link #GUARD_WINDOW} ticks of its raised guard ({@link MobShields}) is always parried,
 * as a player's own early guard is.</li>
 * <li>Caught with its guard down (and not mid-swing), it may still read the blow and snap the parry: {@link #CHANCE},
 * {@link #VETERAN_CHANCE} for {@link WeaponForms#experienced} fighters.</li>
 * <li>A parry: nothing taken, sparks and a ring of steel, your swing knocked out of rhythm (the attack timer starts over)
 * and you slowed {@link #STAGGER_TICKS}, and it answers at once ({@link MobCombat#hasten}). Then it can't parry again for
 * {@link #COOLDOWN_TICKS}.</li>
 * <li>A riposte is parried by fight skill alone ({@link #RIPOSTE_PARRY}), and answered with a riposte.</li>
 * <li>No parry from behind, nor against an axe (it knocks the guard aside), a two-handed weapon's blow, or the Combat
 * Arts' area blows.</li>
 * <li>(Andy's KingdomCome picks n1/n2, 2026-12-18) Its odds follow how its guard's side meets your blow's and how far it has
 * read a side you keep throwing from ({@link NpcSides}): a blow from a side beside its guard is parried in the raised
 * window only now and then, one from the opposite side seldom. A tired fighter parries less, a winded one not at all
 * ({@link NpcStamina#parryShare}), and each parry costs it wind.</li>
 * </ul>
 */
public final class MobParry {
	/** A blow this soon into a raised guard (ticks) is parried. */
	static final int GUARD_WINDOW = 8;
	/** With the guard down: the chance it snaps a parry anyway, plain and veteran. */
	static final float CHANCE = 0.12F, VETERAN_CHANCE = 0.3F;
	/** After a parry, none again for this long (ticks). */
	static final int COOLDOWN_TICKS = 60;
	/**
	 * (Andy's pick g5, 2026-12-17) A blow on the line a person's guard covers: its raised guard parries it this many ticks
	 * longer (as a player's covered line, Powers' {@code GuardStances}), and with its guard down it snaps a parry this much
	 * more often.
	 */
	static final int COVERED_WINDOW = 2;
	static final float COVERED_GAIN = 1.5F;
	/** The player parried: slowed this long (ticks), and pushed back this hard. */
	static final int STAGGER_TICKS = 14;
	static final double PUSH = 0.35;
	/** A parry's sparks off its blade or metal shield, or the chips off its wooden one (Jaymo's Powers' {@code ClashFx}). */
	static final int SPARKS = 16, CHIPS = 3;
	/**
	 * (Andy's riposte chains pick n1, 2026-12-17) A player's riposte is parried by fight skill ({@link FightSkill}): green
	 * never, trained now and then, veterans and masters often, guard up or down, stunned or swinging; a parried riposte is
	 * answered with a true riposte back (Powers' {@code RiposteChains}).
	 */
	static final float[] RIPOSTE_PARRY = {0.0F, 0.25F, 0.55F, 0.75F};
	/** Only blows from this far round its front (degrees each side). */
	static final double FRONT_DEGREES = 70.0;

	private static final Map<Mob, Long> LAST = new WeakHashMap<>();

	private MobParry() {
	}

	public static void register() {
		if (MobCombat.ENABLED) {
			ServerLivingEntityEvents.ALLOW_DAMAGE.register(MobParry::allowDamage);
			// (Andy's KingdomCome pick a4) a clean hit stops it blocking a moment
			HitStop.register();
		}
		// (defence disciplines) enemies' passive blocks
		MobBlocks.register();
	}

	private static boolean allowDamage(LivingEntity victim, DamageSource source, float amount) {
		if (!(victim instanceof Mob mob) || !(victim.level() instanceof ServerLevel level) || !(source.getEntity() instanceof Player player)
			|| source.getDirectEntity() != player || source.isCreativePlayer() || amount <= 0.0F || CombatArts.striking()) {
			return true;
		}
		boolean riposte = PowersCompat.riposting(player, mob);
		if (!mob.isAlive() || mob.isPassenger() || Downed.isDowned(mob) || FighterPosture.reeling(mob) || !riposte && MobCombat.swinging(mob)
			|| MobShields.guardHand(mob) == null || !MobCombat.handles(mob)) {
			return true;
		}
		long now = level.getGameTime();
		// (n1) one more blow from the side you threw from last, or a new side: read before anything can turn it
		NpcSides.blowAt(mob, player, now);
		Long last = LAST.get(mob);
		if (!riposte && last != null && now - last < COOLDOWN_TICKS || HitStop.stopped(mob)) {
			return true;
		}
		// (class trees: a Warlord's Perfect Form can't be parried, Discipline)
		if (player.getSecondsToDisableBlocking() > 0.0F || heavy(player) || !inFront(mob, player) || Discipline.perfect(player)) {
			return true;
		}
		// (Andy's picks g4/g5, 2026-12-17) a blow on the line its guard leaves open can't be parried (but a raised shield
		// still stops it, as a block); one on the line it covers is likelier to be (NpcGuardLines, Powers' GuardStances)
		int open = PowersCompat.lineOpenness(mob, player);
		if (open > 0 && MobShields.guardHand(mob) != net.minecraft.world.InteractionHand.OFF_HAND) {
			return true;
		}
		if (riposte) {
			if (player instanceof net.minecraft.server.level.ServerPlayer sp
				&& mob.getRandom().nextFloat() < RIPOSTE_PARRY[FightSkill.of(mob)] * NpcStamina.parryShare(mob)) {
				LAST.put(mob, now);
				parried(level, mob, player, true);
				PowersCompat.npcRiposte(mob, sp, true);
				return false;
			}
			return true;
		}
		long raised = MobShields.raisedFor(mob);
		// (n1) its guard's side against your blow's, and how far it has read you; (n2) its wind
		float side = NpcSides.share(mob, player), read = NpcSides.pressure(mob, now), wind = NpcStamina.parryShare(mob);
		boolean parry;
		if (raised >= 0 && raised <= GUARD_WINDOW + (open < 0 ? COVERED_WINDOW : 0)) {
			parry = mob.getRandom().nextFloat() < Math.min(1.0F, side + read) * wind;
		} else {
			parry = raised < 0 && mob.getRandom().nextFloat() < (chance(mob) * (open < 0 ? COVERED_GAIN : 1.0F) * side + read) * wind;
		}
		if (!parry) {
			return true;
		}
		LAST.put(mob, now);
		parried(level, mob, player, false);
		return false;
	}

	/** A two-handed weapon's blow is too heavy to turn aside with a blade or shield. */
	private static boolean heavy(Player player) {
		MobCombat.Moves moves = BetterCombatBridge.moves(player.getMainHandItem());
		return moves != null && moves.twoHanded();
	}

	private static boolean inFront(Mob mob, Player player) {
		Vec3 to = new Vec3(player.getX() - mob.getX(), 0.0, player.getZ() - mob.getZ());
		if (to.lengthSqr() < 1.0E-4) {
			return true;
		}
		Vec3 facing = Vec3.directionFromRotation(0.0F, mob.getYHeadRot());
		return to.normalize().dot(facing) >= Math.cos(Math.toRadians(FRONT_DEGREES));
	}

	/** {@code riposte}: it parried a riposte, and answers with its own (not its usual quick swing). */
	private static void parried(ServerLevel level, Mob mob, Player player, boolean riposte) {
		Vec3 at = mob.getEyePosition().add(player.getEyePosition().subtract(mob.getEyePosition()).normalize().scale(0.6)).add(0.0, -0.3, 0.0);
		net.minecraft.world.InteractionHand hand = MobShields.guardHand(mob);
		if (hand == null || !PowersCompat.guardMet(level, mob, mob.getItemInHand(hand), player, SPARKS, 1.0F, CHIPS)) {
			level.sendParticles(ParticleTypes.CRIT, at.x, at.y, at.z, 12, 0.15, 0.15, 0.15, 0.45);
			level.sendParticles(ParticleTypes.ELECTRIC_SPARK, at.x, at.y, at.z, 10, 0.1, 0.1, 0.1, 0.25);
		}
		level.playSound(null, mob.getX(), mob.getY(), mob.getZ(), SoundEvents.ANVIL_LAND, SoundSource.HOSTILE, 0.3F, 1.8F);
		level.playSound(null, mob.getX(), mob.getY(), mob.getZ(), SoundEvents.SHIELD_BLOCK, SoundSource.HOSTILE, 1.0F, 1.3F);
		mob.getLookControl().setLookAt(player, 30.0F, 30.0F);
		player.resetAttackStrengthTicker();
		player.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, STAGGER_TICKS, 1, false, false));
		if (player instanceof net.minecraft.server.level.ServerPlayer sp) {
			// (Andy's riposte chains r1) no attacking or stepping for the stagger, but the guard can come up at once
			PowersCompat.parriedSide(sp, STAGGER_TICKS);
		}
		Vec3 back = new Vec3(player.getX() - mob.getX(), 0.0, player.getZ() - mob.getZ());
		if (back.lengthSqr() > 1.0E-4) {
			back = back.normalize().scale(PUSH);
			player.push(back.x, 0.1, back.z);
			player.needsSync = true;
		}
		PowersCompat.fieryParry(mob, player, false);
		FighterPosture.parried(level, mob);
		// (Andy's KingdomCome pick n2) a parry costs it a little wind
		NpcStamina.spend(mob, NpcStamina.PARRY_COST);
		// (defence disciplines) its own parry gives its blocks back
		MobBlocks.parried(mob);
		MobShields.drop(mob);
		if (!riposte) {
			MobCombat.hasten(mob);
		}
	}

	/** (FightSkill) a person's chance grows with its step; anyone else's is {@link #CHANCE}, {@link #VETERAN_CHANCE} if experienced. */
	private static float chance(Mob mob) {
		if (FightStances.person(mob)) {
			return FightSkill.parryChance(mob);
		}
		return WeaponForms.experienced(mob) ? VETERAN_CHANCE : CHANCE;
	}
}

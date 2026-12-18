package com.jaymospowers.combat;

import com.jaymospowers.compat.KingdomsCompat;
import com.jaymospowers.core.wounds.BodyPlan;
import com.jaymospowers.power.web.KitchenCompat;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

/**
 * Andy (2026-12-12): "Heavy attack knockback is still too far the ragdoll should only happen if you interrupt an enemy heavy
 * attack or hit them during their get up animation. otherwise it should be a stronger stagger if landed, that pushes them
 * back up to 3 blocks scaling on might." What a player's heavy (held) blow does to what it lands on
 * ({@code Fighting#landed}):
 * <ul>
 * <li><b>Floored</b> ({@link #floors}): a mob winding up a red blow of its own ({@link AttackTells#windingUpHeavy}, or a
 * Kingdoms fighter's red swing), or anyone getting up off the ground (Kitchen's {@code GetUp}). It's thrown back as its
 * ragdoll, as every heavy used to throw.</li>
 * <li><b>Otherwise staggered</b>: the stronger stagger ({@link Stagger#heavy}) and a push back on its feet,
 * {@link #PUSH_LEAST} blocks at no Might up to {@link #PUSH_MOST} at full Might ({@link #pushSpeed}).</li>
 * </ul>
 * Kitchen's big-hit floor (its {@code HeavyHits}) leaves a heavy blow to this ({@link KitchenCompat#heavyBlow}). Kitchen's
 * copy is {@code com.jaymoskitchen.pw.combat.HeavyBlows}: keep the two the same.
 * <p>
 * Andy (2026-12-17): "heavy attacks on posture broken enemies or players should always ragdoll, heavy enough weapons or more
 * powerful characters (might stat) do it more often and on their finisher knockback". His picks (page "Ragdolls on broken
 * posture", db picks/andy):
 * <ul>
 * <li><b>A broken posture</b> ({@link Poise#brokenNow}): a player's held heavy always throws it limp, the heavy that breaks it
 * too (no kneel first), players included. It stays broken while it lies and gets up ({@link Poise}).</li>
 * <li><b>The chance</b> ({@link #chance}): anyone's heavy (a player's held one, an NPC's or monster's red blow) may throw a
 * foe limp whose posture still stands, by the weapon's heft ({@link #heft}) and the attacker's Might over the target's
 * ({@link #edge}): weaker never, an even match seldom, a big edge often. A player is thrown a fifth as often
 * ({@link #PLAYER_SHARE}). The string's finisher rolls it too, and pushes like a heavy for whoever has any chance at all
 * ({@code strings.StringEngine#finisherThrow}).</li>
 * <li><b>The throw</b> ({@link #limpThrow}): dropped where they stand, unless the attacker has {@link #THROW_MIGHT} Might or
 * knockback (an enchantment, or the knockback upgrades); then as far as a heavy that interrupts a foe's heavy throws.</li>
 * </ul>
 */
public final class HeavyBlows {
	/** How far (blocks) a heavy that doesn't floor its foe pushes it back: at no Might, and at full Might. */
	public static final double PUSH_LEAST = 1.0, PUSH_MOST = 3.0;
	/**
	 * A body sliding on the ground keeps this share of its speed each tick (a plain block's friction, 0.6, times 0.91), so
	 * a push of speed v slides v / (1 - GROUND_KEEP) blocks all told.
	 */
	static final double GROUND_KEEP = 0.546;
	/** In the air a body keeps this share of its speed along each tick; its speed up loses {@link #GRAVITY} and keeps {@link #AIR_DRAG_UP}. */
	static final double AIR_KEEP = 0.91, GRAVITY = 0.08, AIR_DRAG_UP = 0.98;
	/** A flight is worked out for this many ticks at most. */
	static final int FLIGHT_MOST = 100;
	/** Without Kingdoms, each point of brawn (Strength's level, size) stands for this much Might (as Grip has Strength II for its 50). */
	static final int MIGHT_PER_BRAWN = 25;
	/** Kingdoms' Might runs to this. */
	static final int MIGHT_MOST = 100;
	/**
	 * The chance a heavy throws a foe limp whose posture still stands, by the weapon's heft ({@link #heft}: none, a little,
	 * more, most), at an even match ({@link #EVEN}) and with a big Might edge ({@link #BIG}, {@link #BIG_EDGE} or more).
	 * Andy's pick: a hammer with a big edge about 1 in 2, a greatsword at an even match about 1 in 10, swords and fists only
	 * with a big edge, about 1 in 6.
	 */
	static final float[] EVEN = {0.0F, 0.05F, 0.1F, 0.15F}, BIG = {1.0F / 6.0F, 0.25F, 0.35F, 0.5F};
	/** Might points over the target's that make a big edge; and how far under it still counts as an even match. */
	static final int BIG_EDGE = 40, EVEN_SLACK = 5;
	/** A player on the receiving end is thrown this share as often (the knock-down rule: players 1 in 5). */
	static final float PLAYER_SHARE = 0.2F;
	/** Below this Might, with no knockback, a body thrown limp is dropped where it stands (Andy's note on the picks). */
	static final int THROW_MIGHT = 50;
	/** A beast's Might (it has no Kingdoms Might of its own): this much for each point of its attack damage. */
	static final float BEAST_MIGHT_PER_DAMAGE = 6.0F;
	/** Someone with no Might to read (no Kingdoms): an ordinary villager's. */
	static final int PLAIN_MIGHT = 25;

	private HeavyBlows() {
	}

	/**
	 * Whether a player's heavy blow landing now on {@code target} floors it as a ragdoll: it interrupts a heavy blow of its
	 * own being wound up, or catches it getting up. Asked before the blow lands, which spoils the wind-up.
	 */
	public static boolean floors(LivingEntity target) {
		if (KitchenCompat.isRising(target)) {
			return true;
		}
		return target instanceof Mob mob && (AttackTells.windingUpHeavy(mob)
			|| Boolean.TRUE.equals(KingdomsCompat.call("MobCombat", "redWindingUp", new Class<?>[] {Mob.class}, false, mob)));
	}

	/** The speed (blocks a tick along the ground) a heavy of {@code player}'s pushes its foe back at: {@link #PUSH_LEAST} to {@link #PUSH_MOST} blocks by Might. */
	public static double pushSpeed(Player player) {
		return pushSpeed(player, 0.0);
	}

	/**
	 * {@link #pushSpeed(Player)}, for a foe also lifted {@code lift} (blocks a tick up: a move set's, a held dragon fist's;
	 * Andy: "it should still do that"). In the air it keeps more of its speed ({@link #AIR_KEEP}), so the push along is cut
	 * to land it as far as it would have slid.
	 */
	public static double pushSpeed(Player player, double lift) {
		double share = Mth.clamp(might(player) / (double) MIGHT_MOST, 0.0, 1.0);
		return Mth.lerp(share, PUSH_LEAST, PUSH_MOST) / reach(lift);
	}

	/** How far (blocks) a body pushed at a speed of 1 along, and {@code lift} up, goes before it stops: its flight, then its slide. */
	static double reach(double lift) {
		double far = 0.0, along = 1.0, up = lift, height = 0.0;
		for (int tick = 0; lift > 0.0 && tick < FLIGHT_MOST; tick++) {
			height += up;
			far += along;
			along *= AIR_KEEP;
			up = (up - GRAVITY) * AIR_DRAG_UP;
			if (height <= 0.0) {
				break;
			}
		}
		return far + along / (1.0 - GROUND_KEEP);
	}

	/** Listens for NPCs' and monsters' red blows landing ({@link #redBlow}). */
	public static void init() {
		ServerLivingEntityEvents.AFTER_DAMAGE.register((victim, source, base, taken, blocked) -> {
			if (!blocked && taken > 0.0F && victim.isAlive() && source.getEntity() instanceof Mob mob && source.getDirectEntity() == mob
				&& mob != victim && mob.entityTags().contains(Guard.UNPARRYABLE_TAG)) {
				redBlow(mob, victim);
			}
		});
	}

	/**
	 * An NPC's or monster's red (heavy) blow landed on {@code victim} (the blow is tagged unparryable while it lands, ours and
	 * Kingdoms'): it rolls {@link #chance}, as a player's heavy does (Andy's pick: "everyone the same", NPCs on NPCs too).
	 */
	static void redBlow(Mob attacker, LivingEntity victim) {
		if (!(victim.level() instanceof ServerLevel) || KitchenCompat.limp(victim) || KitchenCompat.limpMob(victim)) {
			return;
		}
		if (victim.getRandom().nextFloat() >= chance(attacker, victim) || !throwLimp(attacker, victim, away(attacker, victim))) {
			// (Andy's Spirit of Fight pick h1) left on its feet: their heavy hit clip (combat.HitClips)
			HitClips.heavy(victim, attacker);
		}
	}

	/** Flat along the ground from {@code from} to {@code to} (one block long), or {@code from}'s facing if they stand together. */
	public static Vec3 away(LivingEntity from, LivingEntity to) {
		Vec3 away = to.position().subtract(from.position());
		away = new Vec3(away.x, 0.0, away.z);
		return away.lengthSqr() < 1.0E-4 ? Vec3.directionFromRotation(0.0F, from.getYRot()) : away.normalize();
	}

	/**
	 * How likely a heavy of {@code attacker}'s is to throw {@code target} limp when its posture still stands (0 to 1): by the
	 * weapon's heft ({@link #EVEN}, {@link #BIG}) and the attacker's Might over the target's ({@link #edge}); never from a
	 * weaker one; a player {@link #PLAYER_SHARE} as often.
	 */
	public static float chance(LivingEntity attacker, LivingEntity target) {
		float edge = edge(attacker, target);
		if (edge < 0.0F) {
			return 0.0F;
		}
		int heft = heft(attacker);
		float chance = Mth.lerp(edge, EVEN[heft], BIG[heft]);
		return target instanceof Player ? chance * PLAYER_SHARE : chance;
	}

	/** Whether a heavy of {@code attacker}'s throws {@code target} limp this time ({@link #chance}). */
	public static boolean rolls(LivingEntity attacker, LivingEntity target) {
		float chance = chance(attacker, target);
		return chance > 0.0F && attacker.getRandom().nextFloat() < chance;
	}

	/**
	 * The attacker's Might over the target's, as a share of a big edge ({@link #BIG_EDGE}): 0 for an even match (down to
	 * {@link #EVEN_SLACK} under), 1 for a big edge or more, below 0 for a weaker attacker.
	 */
	static float edge(LivingEntity attacker, LivingEntity target) {
		int gap = might(attacker) - might(target);
		if (gap < -EVEN_SLACK) {
			return -1.0F;
		}
		return Mth.clamp(gap / (float) BIG_EDGE, 0.0F, 1.0F);
	}

	/**
	 * How heavy {@code attacker}'s weapon is, as the posture bar weighs it ({@link Poise#impact}): 0 for swords, daggers, axes,
	 * spears, staves and fists, 1 for longswords and rapiers, 2 for greatswords and polearms, 3 for maces, hammers and
	 * polehammers. A beast with nothing in hand counts by its size: a wide or hard-hitting one ({@link AttackTells#heavy}) as
	 * a hammer.
	 */
	static int heft(LivingEntity attacker) {
		if (attacker instanceof Mob mob && mob.getMainHandItem().isEmpty()) {
			return AttackTells.heavy(mob) ? 3 : 0;
		}
		float impact = Poise.impact(attacker);
		return impact >= 8.0F ? 3 : impact >= 6.0F ? 2 : impact >= 3.0F ? 1 : 0;
	}

	/**
	 * Anyone's Might (0 to 100): a player's ({@link #might(Player)}), an NPC's or humanoid monster's own (Kingdoms'
	 * {@code NpcMight}), a beast's by how hard it hits ({@link #BEAST_MIGHT_PER_DAMAGE}).
	 */
	public static int might(LivingEntity body) {
		if (body instanceof Player player) {
			return might(player);
		}
		if (!(body instanceof Mob mob)) {
			return PLAIN_MIGHT;
		}
		if (BodyPlan.of(mob) == BodyPlan.HUMANOID) {
			return KingdomsCompat.call("NpcMight", "might", new Class<?>[] {Mob.class}, null, mob) instanceof Integer might ? might : PLAIN_MIGHT;
		}
		double damage = mob.getAttributes().hasAttribute(Attributes.ATTACK_DAMAGE) ? mob.getAttributeValue(Attributes.ATTACK_DAMAGE) : 0.0;
		return Mth.clamp(Math.round((float) damage * BEAST_MIGHT_PER_DAMAGE), 0, MIGHT_MOST);
	}

	/**
	 * How a body thrown limp by {@code attacker}'s blow flies (blocks a tick, before Kitchen's ragdoll share): dropped where it
	 * stands, unless the attacker has {@link #THROW_MIGHT} Might or knockback ({@link #knocksBack}); then a heavy's floor
	 * throw ({@link Fighting#HEAVY_ALONG}, more with the knockback upgrades). {@code away} is flat and one block long.
	 */
	public static Vec3 limpThrow(LivingEntity attacker, LivingEntity target, Vec3 away) {
		if (might(attacker) < THROW_MIGHT && !knocksBack(attacker, target)) {
			return Vec3.ZERO;
		}
		double upgrade = Mth.clamp(attacker.getAttributeValue(Attributes.ATTACK_KNOCKBACK) / Fighting.HEAVY_FULL, 0.0, 1.0);
		double along = Mth.lerp(upgrade, Fighting.HEAVY_ALONG, Fighting.HEAVY_ALONG_MOST);
		return new Vec3(away.x * along, Mth.lerp(upgrade, Fighting.HEAVY_UP, Fighting.HEAVY_UP_MOST), away.z * along);
	}

	/** Whether {@code attacker}'s blow on {@code target} carries knockback: the knockback upgrades, or a Knockback enchantment. */
	static boolean knocksBack(LivingEntity attacker, LivingEntity target) {
		if (attacker.getAttributes().hasAttribute(Attributes.ATTACK_KNOCKBACK) && attacker.getAttributeValue(Attributes.ATTACK_KNOCKBACK) > 0.0) {
			return true;
		}
		ItemStack weapon = attacker.getMainHandItem();
		if (weapon.isEmpty() || !(attacker.level() instanceof ServerLevel level)) {
			return false;
		}
		DamageSource source = attacker instanceof Player player ? level.damageSources().playerAttack(player) : level.damageSources().mobAttack(attacker);
		return net.minecraft.world.item.enchantment.EnchantmentHelper.modifyKnockback(level, weapon, target, source, 0.0F) > 0.0F;
	}

	/**
	 * Throws {@code target} limp off {@code attacker}'s blow ({@link #limpThrow}): a mob as its ragdoll
	 * ({@link KitchenCompat#knockBackLimp}), a player into Kitchen's living ragdoll. A broken posture's kneel ends there
	 * ({@link Poise#thrownDown}). False if it can't go limp (a boss, too big, in water or lava, riding, no Kitchen): the
	 * caller staggers it instead.
	 */
	public static boolean throwLimp(LivingEntity attacker, LivingEntity target, Vec3 away) {
		Vec3 thrown = limpThrow(attacker, target, away);
		boolean limp;
		if (target instanceof Mob mob) {
			limp = KitchenCompat.knockBackLimp(mob, thrown.x * Fighting.HEAVY_LIMP, thrown.y, thrown.z * Fighting.HEAVY_LIMP);
		} else if (target instanceof ServerPlayer player) {
			limp = KitchenCompat.knockedLimp(player, thrown.x * Fighting.HEAVY_LIMP, thrown.y, thrown.z * Fighting.HEAVY_LIMP);
		} else {
			limp = false;
		}
		if (limp) {
			Poise.thrownDown(target);
		}
		return limp;
	}

	/** {@code player}'s Might (0 to 100): Kingdoms' own, or without Kingdoms their brawn's ({@link #MIGHT_PER_BRAWN}). */
	public static int might(Player player) {
		int might = KingdomsCompat.might(player);
		return might >= 0 ? might : Math.min(MIGHT_MOST, KitchenCompat.brawn(player) * MIGHT_PER_BRAWN);
	}
}

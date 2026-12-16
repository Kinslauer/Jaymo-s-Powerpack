package com.jaymospowers.combat.moves;

import com.jaymospowers.combat.Bash;
import com.jaymospowers.combat.Poise;
import com.jaymospowers.combat.Stagger;
import com.jaymospowers.combat.Tempo;
import com.jaymospowers.combat.Vulnerable;
import com.jaymospowers.combat.WallBang;
import com.jaymospowers.compat.ComboClashCompat;
import com.jaymospowers.core.ArmourFace;
import com.jaymospowers.core.wounds.Bleeding;
import com.jaymospowers.core.wounds.BodyPart;
import com.jaymospowers.core.wounds.BodyPlan;
import com.jaymospowers.core.wounds.Disarms;
import com.jaymospowers.core.wounds.Tripped;
import com.jaymospowers.core.wounds.Wounds;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The Within's on-hit effects (Andy, 2026-12-14: "on-hit effects are built into each move"): a blow of Combo Clash's
 * string lands with the effects of the move its set threw ({@link MoveData#thrown}), each one the pack's own where it has
 * one. A move's {@code own} effects are left out: its code lands them already.
 *
 * <p>Properties: <b>armoured</b> carries the swing through a blow taken ({@code HyperArmor}), <b>stopping</b> cuts short a
 * foe's attack it meets ({@link Bash#interrupt}), <b>double</b> lands a second, lighter hit just after. Ducking, hopping and
 * sidestep move the fighter's body, so they wait for the string engine (docs/Within-Strings-Plan.md).
 */
public final class MoveEffects {
	/** How hard a move staggers (flinch strength, {@link Stagger#stagger}) by its speed: quick, medium, heavy. */
	static final float STAGGER_QUICK = 0.65F, STAGGER_MEDIUM = 0.75F, STAGGER_HEAVY = 0.9F;
	/** How long a move dazes (ticks) by its speed. */
	static final int DAZE_QUICK = 10, DAZE_MEDIUM = 14, DAZE_HEAVY = 20;
	/** How hard a launch throws the foe up (blocks a tick), a heavy one higher. */
	static final double LAUNCH = 0.35, LAUNCH_HEAVY = 0.5;
	/** How hard a drive pushes the foe back by speed. */
	static final double DRIVE_QUICK = 0.35, DRIVE_MEDIUM = 0.5, DRIVE_HEAVY = 0.8;
	/** How hard a hook pulls the foe in. */
	static final double HOOK = 0.4;
	/** A floor's knockdown, and a trip's sweep (ticks). */
	static final int FLOOR_TICKS = 30, TRIP_TICKS = 30;
	/** A guard break's length (seconds). */
	static final float GUARD_SECONDS = 1.5F;
	/** An opening's length (ticks). */
	static final int OPENING_TICKS = 20;
	/** A cracked limb's pool takes this share of the blow. */
	static final float LIMB_SHARE = 0.5F;
	/** The armour a dent wears (durability). */
	static final int DENT_WEAR = 4;
	/** Wind a blow drains: a player's stamina (half-feathers), a Kingdoms fighter's wind (out of its 20). */
	static final float WIND_PLAYER = 2.0F, WIND_NPC = 3.0F;
	/** A guard is cut through for this share of the blow. */
	static final float CHIP_SHARE = 0.35F;
	/** A double's second hit: this share of the blow, this many ticks after, if the foe is still this near. */
	static final float DOUBLE_SHARE = 0.5F;
	static final int DOUBLE_TICKS = 4;
	static final double DOUBLE_REACH = 4.5;

	/** The same effect lands on the same foe once in this many ticks at most, however fast the string. */
	private static final Map<String, Integer> COOLDOWN = Map.of("daze", 40, "floor", 60, "guard", 60, "trip", 40, "disarm", 60,
		"limb", 40, "dent", 40, "bleed", 20, "launch", 20, "opening", 20);
	private static final Map<LivingEntity, Map<String, Long>> LAST = new WeakHashMap<>();
	/** How far into an attack each foe was as a blow came at it ({@link #aimed}), for stopping and spoiling. */
	private static final Map<LivingEntity, Integer> CAUGHT = new WeakHashMap<>();
	/** Hits still to come: a double's second, a guard cut through. */
	private static final List<Later> LATER = new ArrayList<>();

	private record Later(ServerPlayer player, LivingEntity target, float damage, boolean magic, long at) {
	}

	private MoveEffects() {
	}

	public static void init() {
		ServerTickEvents.END_SERVER_TICK.register(MoveEffects::tick);
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			LATER.clear();
			LAST.clear();
			CAUGHT.clear();
		});
	}

	/** From {@code ComboClashCompat}, as a blow of {@code player}'s string is about to hurt {@code target}: what it was doing. */
	public static void aimed(ServerPlayer player, LivingEntity target) {
		MoveData.Thrown thrown = MoveData.current(player);
		if (thrown != null && target != player && (thrown.move.has("stopping") || thrown.move.lands("spoil"))) {
			CAUGHT.put(target, Bash.attack(target));
		}
	}

	/** From {@code ComboClashCompat}: a blow of {@code player}'s string, {@code damage} hard, landed on {@code target}. */
	public static void landed(ServerPlayer player, LivingEntity target, float damage) {
		MoveData.Thrown thrown = MoveData.current(player);
		Integer caught = CAUGHT.remove(target);
		if (thrown == null || target == player || !(target.level() instanceof ServerLevel level)) {
			return;
		}
		thrown.landed = true;
		if (!target.isAlive()) {
			return;
		}
		MoveData.Move move = thrown.move;
		boolean heavy = move.heavy() || ComboClashCompat.held(player);
		long now = level.getGameTime();
		Vec3 away = target.position().subtract(player.position());
		away = new Vec3(away.x, 0.0, away.z);
		away = away.lengthSqr() < 1.0E-4 ? Vec3.directionFromRotation(0.0F, player.getYRot()) : away.normalize();

		// ---- properties
		if (move.has("stopping") && caught != null && caught != Bash.NONE) {
			Bash.interrupt(player, target, caught, false);
			// (and it's stopped where it stands, coming on no further)
			Vec3 dir = away;
			ComboClashCompat.knock(target, v -> {
				double toward = -(v.x * dir.x + v.z * dir.z);
				return toward > 0.0 ? new Vec3(v.x + dir.x * toward, v.y, v.z + dir.z * toward) : v;
			});
		}
		if (move.has("double")) {
			LATER.add(new Later(player, target, damage * DOUBLE_SHARE, false, now + DOUBLE_TICKS));
		}

		// ---- on-hit effects
		if (move.lands("stagger")) {
			Stagger.stagger(level, target, player, player.position(), heavy ? STAGGER_HEAVY : move.quick() ? STAGGER_QUICK : STAGGER_MEDIUM, 0);
		}
		if (move.lands("daze") && ready(target, "daze", now)) {
			Tempo.daze(target, heavy ? DAZE_HEAVY : move.quick() ? DAZE_QUICK : DAZE_MEDIUM);
		}
		if (move.lands("posture")) {
			Poise.hit(target, player, false, heavy);
		}
		if (move.lands("spoil") && caught != null && caught == Bash.STARTUP) {
			if (target instanceof Mob mob) {
				Tempo.spoil(mob);
			} else if (target instanceof ServerPlayer foe) {
				ComboClashCompat.daze(foe, Tempo.FLINCH_ATTACK);
			}
		}
		if (move.lands("guard") && ready(target, "guard", now)) {
			Bash.breakGuard(level, target, GUARD_SECONDS);
		}
		if (move.lands("chip") && guarding(target)) {
			LATER.add(new Later(player, target, damage * CHIP_SHARE, true, now + 1));
		}
		if (move.lands("launch") && Stagger.staggerable(target) && !ComboClashCompat.steady(target) && ready(target, "launch", now)) {
			double up = heavy ? LAUNCH_HEAVY : LAUNCH;
			ComboClashCompat.knock(target, v -> new Vec3(v.x, Math.max(v.y, up), v.z));
		}
		if (move.lands("drive")) {
			double push = heavy ? DRIVE_HEAVY : move.quick() ? DRIVE_QUICK : DRIVE_MEDIUM;
			Vec3 pushed = away.scale(push);
			ComboClashCompat.knock(target, v -> new Vec3(v.x + pushed.x, v.y, v.z + pushed.z));
			WallBang.knocked(target, player);
		}
		if (move.lands("hook")) {
			Vec3 pulled = away.scale(-HOOK);
			ComboClashCompat.knock(target, v -> new Vec3(pulled.x, v.y, pulled.z));
		}
		if (move.lands("floor") && ready(target, "floor", now) && !Bash.knockDown(target, FLOOR_TICKS)) {
			Stagger.heavy(level, target, player, 0);
		}
		if (move.lands("trip") && ready(target, "trip", now)) {
			Tripped.sweep(target, TRIP_TICKS);
		}
		if (move.lands("disarm") && ready(target, "disarm", now)) {
			Disarms.handBlow(target, level.damageSources().playerAttack(player), damage);
		}
		if (move.lands("bleed") && ready(target, "bleed", now)) {
			Bleeding.openStruck(target, BodyPart.BODY, false);
		}
		if (move.lands("limb") && ready(target, "limb", now)) {
			BodyPart limb = limb(target, level.getRandom().nextInt(4));
			if (limb != null) {
				Wounds.hurtPart(target, limb, damage * LIMB_SHARE, player);
			}
		}
		if (move.lands("dent") && ready(target, "dent", now)) {
			// a helmet may be knocked off (as by a heavy head blow), and the body's armour takes a dent
			ArmourFace.knock(level, target, Math.max(damage, ArmourFace.OFF_DAMAGE));
			ItemStack chest = target.getItemBySlot(EquipmentSlot.CHEST);
			if (!chest.isEmpty() && chest.isDamageableItem()) {
				chest.hurtAndBreak(DENT_WEAR, target, EquipmentSlot.CHEST);
			}
		}
		if (move.lands("wind")) {
			if (target instanceof ServerPlayer foe) {
				com.jaymospowers.stamina.Feathers.drain(foe, WIND_PLAYER);
			} else if (target instanceof Mob mob) {
				com.jaymospowers.compat.KingdomsCompat.call("NpcStamina", "spend", new Class<?>[] {Mob.class, float.class}, null, mob, WIND_NPC);
			}
		}
		if (move.lands("opening") && ready(target, "opening", now)) {
			Vulnerable.mark(target, OPENING_TICKS, player);
		}
		// (execute: Killing Cleave's, kept as data for it)
	}

	/** Whether {@code target} has a guard up: a shield, a weapon's guard, Combo Clash's block. */
	private static boolean guarding(LivingEntity target) {
		if (com.jaymospowers.combat.Shields.raised(target)) {
			return true;
		}
		if (target instanceof Player player && com.jaymospowers.combat.Guard.raised(player)) {
			return true;
		}
		return target instanceof ServerPlayer player && ComboClashCompat.blocking(player);
	}

	/** One of {@code target}'s limbs, starting from {@code from} (arms then legs), that its body has; null if none. */
	private static @Nullable BodyPart limb(LivingEntity target, int from) {
		BodyPlan plan = BodyPlan.of(target);
		if (plan == null) {
			return null;
		}
		BodyPart[] limbs = {BodyPart.LEFT_ARM, BodyPart.RIGHT_ARM, BodyPart.LEFT_LEG, BodyPart.RIGHT_LEG};
		for (int i = 0; i < limbs.length; i++) {
			BodyPart part = limbs[(from + i) % limbs.length];
			if (plan.index(part) >= 0) {
				return part;
			}
		}
		return null;
	}

	/** Whether {@code effect} may land on {@code target} now (not under its cooldown); if so, its cooldown starts. */
	private static boolean ready(LivingEntity target, String effect, long now) {
		Integer wait = COOLDOWN.get(effect);
		if (wait == null) {
			return true;
		}
		Map<String, Long> last = LAST.computeIfAbsent(target, t -> new java.util.HashMap<>());
		Long was = last.get(effect);
		if (was != null && now - was < wait) {
			return false;
		}
		last.put(effect, now);
		return true;
	}

	private static void tick(MinecraftServer server) {
		if (LATER.isEmpty()) {
			return;
		}
		List<Later> due = new ArrayList<>();
		for (Iterator<Later> it = LATER.iterator(); it.hasNext(); ) {
			Later later = it.next();
			if (later.player.isRemoved() || !later.target.isAlive() || later.target.level() != later.player.level()) {
				it.remove();
			} else if (later.player.level().getGameTime() >= later.at) {
				it.remove();
				due.add(later);
			}
		}
		for (Later later : due) {
			if (!(later.target.level() instanceof ServerLevel level) || later.damage <= 0.0F) {
				continue;
			}
			if (!later.magic && later.player.distanceTo(later.target) > DOUBLE_REACH) {
				continue;
			}
			later.target.setInvulnerableTime(0);
			later.target.hurtServer(level, later.magic ? level.damageSources().indirectMagic(later.player, later.player)
				: level.damageSources().playerAttack(later.player), later.damage);
		}
	}
}

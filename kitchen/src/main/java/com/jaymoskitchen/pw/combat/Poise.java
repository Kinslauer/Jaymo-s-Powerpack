package com.jaymoskitchen.pw.combat;

import com.jaymoskitchen.pw.JaymosPowers;
import io.netty.buffer.ByteBuf;
import java.util.Map;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * Fiery Combat by fieryabyss: armour-backed poise, ported with permission (licenses/fiery-combat). One meter answers ordinary
 * melee, Combo Clash and a parry.
 * <p>
 * (2026-12-09) It is now the posture bar. Andy: "there should be a sekiro like posture bar that you can break to put them in
 * that mode", and on his pick page (db picks/andy, page "Posture Bar Questions"): this meter, made visible; it fills from
 * blows on a guard, parried blows (double) and clean hits taken standing, heavy blows more ({@link #HEAVY_MULTIPLIER}); it
 * drains from {@link #REGEN_DELAY} after the last blow, faster guarding or standing still and slower the lower the health
 * ({@link #tick}); skeletons and baby zombies have none (every blow breaks them), mutants, golems and machines far more
 * ({@link ClashPoise}). Broken, the body reels and sinks to a knee for {@link #BROKEN_TICKS}, open to anyone's crits and to a
 * finisher ({@link Vulnerable#breakOpen}); left alone, it comes back with the bar half full ({@link #RECOVERED}). Only the
 * locked-on foe's bar is drawn, and none of your own (the client's PostureBar).
 */
public final class Poise {
	public static final float BASE = 10.0F, PER_ARMOUR = 0.75F;
	/** Drain: two points a second at full health (per tick), times {@link #STILL_MULTIPLIER} guarding or still. */
	public static final float REGEN_PER_TICK = 0.1F, STILL_MULTIPLIER = 2.0F;
	/** Drain at the lowest health is this share of the full-health rate (Sekiro: a hurt body steadies slowly). */
	public static final float HURT_FLOOR = 0.3F;
	public static final int REGEN_DELAY = 40, STUN_TICKS = 20, PARRY_MULTIPLIER = 2;
	/** A heavy blow's share more: a heavy hitter's, or a player's falling (crit) blow. */
	public static final float HEAVY_MULTIPLIER = 1.5F;
	/** How long a broken body reels on its knee (ticks): 3 s, and 1.5 s from a Breaking Parry ({@link #PARRY_BREAK_TICKS}). */
	public static final int BROKEN_TICKS = 60, PARRY_BREAK_TICKS = 30;
	/** The share of the bar still filled when a broken body nobody finished gets up (Andy: "half full and their guard up"). */
	public static final float RECOVERED = 0.5F;
	/** Changes smaller than this (points) aren't sent to clients until the next bigger one, a break or the bar emptying. */
	static final float SYNC_STEP = 0.25F;

	/** What clients need to draw the bar: points left before it breaks, and the most it holds. Synced to everyone, not saved. */
	public record Posture(float left, float max) {
		public static final StreamCodec<ByteBuf, Posture> CODEC = StreamCodec.composite(ByteBufCodecs.FLOAT, Posture::left,
			ByteBufCodecs.FLOAT, Posture::max, Posture::new);

		/** How full the bar is: 0 untouched, 1 broken. */
		public float fill() {
			return this.max <= 0.0F ? 0.0F : net.minecraft.util.Mth.clamp(1.0F - this.left / this.max, 0.0F, 1.0F);
		}
	}

	public static final AttachmentType<Posture> POSTURE = AttachmentRegistry.create(JaymosPowers.id("posture"),
		builder -> builder.syncWith(Posture.CODEC, AttachmentSyncPredicate.all()));

	private static final class Bar {
		float left;
		long last;
		long brokeAt = Long.MIN_VALUE;
		long brokenUntil = Long.MIN_VALUE;
		java.util.UUID lastBy;
		float sent = -1.0F;

		Bar(float left) {
			this.left = left;
		}
	}

	private static final Map<LivingEntity, Bar> BARS = new WeakHashMap<>();

	private Poise() {
	}

	/** Loads the class, so the synced attachment is registered at start on both sides. */
	static void init() {
	}

	public static float maximum(LivingEntity body) {
		return BASE + (float) body.getAttributeValue(Attributes.ARMOR) * PER_ARMOUR;
	}

	public static float remaining(LivingEntity body) {
		Bar bar = BARS.get(body);
		return bar == null ? maximum(body) : bar.left;
	}

	/** How full {@code body}'s posture bar is (0 to 1), from synced state: both sides. */
	public static float fill(LivingEntity body) {
		Posture posture = body.getAttached(POSTURE);
		return posture == null ? 0.0F : posture.fill();
	}

	/** Whether one more blow of {@code attacker}'s would break {@code body}'s posture, from synced state: both sides. */
	public static boolean onEdge(LivingEntity body, LivingEntity attacker) {
		Posture posture = body.getAttached(POSTURE);
		return posture != null && posture.left() > 0.0F && posture.left() <= impact(attacker);
	}

	/** Whether the latest blow broke this body's poise on this tick. */
	public static boolean brokeNow(LivingEntity body) {
		Bar bar = BARS.get(body);
		return bar != null && bar.brokeAt == body.level().getGameTime();
	}

	/** Whether this attacker already spent poise on this body this tick (Combo Clash asks before AFTER_DAMAGE). */
	public static boolean handledNow(LivingEntity target, LivingEntity attacker) {
		Bar bar = BARS.get(target);
		return bar != null && bar.last == target.level().getGameTime() && attacker.getUUID().equals(bar.lastBy);
	}

	/** Whether this blow would leave poise standing, without spending it (Combo Clash asks before its flinch). */
	public static boolean wouldAbsorb(LivingEntity target, LivingEntity attacker) {
		return remaining(target) > impact(attacker);
	}
	/** Weapon impact: Fiery's two for a sword or fists, three for a rapier/longsword, six for a great weapon, eight for a mace. */
	public static float impact(LivingEntity attacker) {
		ItemStack held = attacker.getMainHandItem();
		WeaponKind kind = held.isEmpty() && attacker instanceof Player ? WeaponKind.FIST : WeaponKind.of(held);
		if (kind == null) {
			return 2.0F;
		}
		String path = BuiltInRegistries.ITEM.getKey(held.getItem()).getPath();
		if (path.contains("longsword") || path.contains("bastardsword")) {
			return 3.0F;
		}
		return switch (kind) {
			case RAPIER -> 3.0F;
			case GREATSWORD, POLEARM -> 6.0F;
			case MACE, HAMMER, POLEHAMMER -> 8.0F;
			default -> 2.0F;
		};
	}

	/** A direct blow or guarded blow lands. True when it breaks poise and opens the body to a counter. */
	public static boolean hit(LivingEntity target, LivingEntity attacker, boolean parry) {
		return hit(target, attacker, parry, heavy(attacker));
	}

	/** {@link #hit(LivingEntity, LivingEntity, boolean)}, saying whether the blow is a heavy one. */
	public static boolean hit(LivingEntity target, LivingEntity attacker, boolean parry, boolean heavy) {
		return hit(target, attacker, parry, heavy, 1.0F);
	}

	/** {@link #hit(LivingEntity, LivingEntity, boolean, boolean)}, the blow counting {@code share} times (a body shot's 2). */
	public static boolean hit(LivingEntity target, LivingEntity attacker, boolean parry, boolean heavy, float share) {
		// (Vanilla+) a vanilla fight has no posture: a player out of combat mode, or a mob's fight with a mob
		if (!(target.level() instanceof ServerLevel level) || !target.isAlive() || !Fights.lands(target, attacker)) {
			return false;
		}
		long now = level.getGameTime();
		float max = maximum(target);
		Bar bar = BARS.computeIfAbsent(target, body -> new Bar(max));
		if (now < bar.brokenUntil) {
			// (already broken and on its knee: the blow lands, as a crit, Vulnerable#damage)
			return true;
		}
		bar.left = Math.min(bar.left, max);
		bar.last = now;
		bar.lastBy = attacker.getUUID();
		// Andy's existing exceptions stay: skeletons and baby zombies have no poise to absorb a blow.
		float taken = target instanceof Mob && ClashPoise.of(target, attacker) <= 0 ? max
			: impact(attacker) * (parry ? PARRY_MULTIPLIER : 1.0F) * (heavy ? HEAVY_MULTIPLIER : 1.0F) * share;
		bar.left = Math.max(0.0F, bar.left - taken);
		if (bar.left > 0.0F) {
			sync(target, bar, max, false);
			return false;
		}
		breakNow(level, target, attacker, bar, BROKEN_TICKS);
		return true;
	}

	/**
	 * (2026-12-09) A Breaking Parry (Kingdoms' perk): {@code target}'s posture breaks at once, for
	 * {@link #PARRY_BREAK_TICKS}. Andy: "a skill should give you the perfect parry break, everyone else just fills bar".
	 */
	public static void breakByParry(LivingEntity target, LivingEntity parrier) {
		if (!(target.level() instanceof ServerLevel level) || !target.isAlive()) {
			return;
		}
		float max = maximum(target);
		Bar bar = BARS.computeIfAbsent(target, body -> new Bar(max));
		if (level.getGameTime() < bar.brokenUntil) {
			return;
		}
		bar.last = level.getGameTime();
		bar.lastBy = parrier.getUUID();
		breakNow(level, target, parrier, bar, PARRY_BREAK_TICKS);
	}

	/** (2026-12-09) Combo Clash's guard gauge ran out on {@code body}: folded into this bar, it breaks it. */
	public static void guardBroken(LivingEntity body, @Nullable LivingEntity by) {
		if (!(body.level() instanceof ServerLevel level) || !body.isAlive()) {
			return;
		}
		float max = maximum(body);
		Bar bar = BARS.computeIfAbsent(body, b -> new Bar(max));
		if (level.getGameTime() < bar.brokenUntil) {
			return;
		}
		bar.last = level.getGameTime();
		breakNow(level, body, by, bar, BROKEN_TICKS);
	}

	/** Whether {@code body} is reeling on its knee from a broken posture just now (server). */
	public static boolean brokenNow(LivingEntity body) {
		Bar bar = BARS.get(body);
		return bar != null && body.level().getGameTime() < bar.brokenUntil;
	}

	/** Kept broken while a finisher on it plays out: the bar stays empty, and it doesn't get up mid-blow. */
	public static void holdBroken(LivingEntity body, int ticks) {
		Bar bar = BARS.get(body);
		if (bar != null && body.level().getGameTime() < bar.brokenUntil) {
			bar.brokenUntil = Math.max(bar.brokenUntil, body.level().getGameTime() + ticks);
			Vulnerable.holdOpen(body, ticks);
			// (the same kneel held longer, not begun again: no second reel)
			FieryCombat.State pose = body.getAttached(FieryCombat.STATE);
			if (pose != null && pose.action().equals("posture_broken")) {
				body.setAttached(FieryCombat.STATE, new FieryCombat.State(pose.at(), (int) (bar.brokenUntil - pose.at()), pose.action()));
			}
		}
	}

	/**
	 * (2026-12-17) {@code body} was thrown limp while its posture is broken ({@link HeavyBlows#throwLimp}): the kneel ends (the
	 * ragdoll shows it now), and the bar stays broken while it lies and gets up ({@link #tick}). Andy's pick: "Still broken
	 * while they lie and get up: crits land and they can still be finished; once up, the bar comes back half full".
	 */
	public static void thrownDown(LivingEntity body) {
		if (!brokenNow(body)) {
			return;
		}
		FieryCombat.State pose = body.getAttached(FieryCombat.STATE);
		if (pose != null && pose.action().equals("posture_broken")) {
			// (a pose that ended a tick ago: no kneel left to play out after the ragdoll)
			body.setAttached(FieryCombat.STATE, new FieryCombat.State(body.level().getGameTime() - 1, 1, pose.action()));
		}
	}

	/** Whether {@code body} lies limp or is getting up off the ground (the ragdolls and the get-up). */
	static boolean down(LivingEntity body) {
		return com.jaymoskitchen.pw.power.web.KitchenCompat.limp(body) || com.jaymoskitchen.pw.power.web.KitchenCompat.limpMob(body)
			|| com.jaymoskitchen.pw.power.web.KitchenCompat.isRising(body);
	}

	private static void breakNow(ServerLevel level, LivingEntity target, @Nullable LivingEntity by, Bar bar, int ticks) {
		long now = level.getGameTime();
		bar.left = 0.0F;
		bar.brokeAt = now;
		bar.brokenUntil = now + ticks;
		sync(target, bar, maximum(target), true);
		// reeled back off the blow, then down on a knee, open to anyone (Andy: "they must be visibly in that mode")
		if (by != null) {
			Stagger.stagger(level, target, by, by.position(), 1.0F, 0);
		}
		Vulnerable.breakOpen(target, ticks);
		FieryCombat.stun(target, ticks, "posture_broken");
		level.playSound(null, target.getX(), target.getY() + target.getBbHeight() * 0.6, target.getZ(), SoundEvents.SHIELD_BREAK.value(),
			target.getSoundSource(), 0.9F, 0.75F + level.getRandom().nextFloat() * 0.1F);
		level.playSound(null, target.getX(), target.getY() + target.getBbHeight() * 0.6, target.getZ(), SoundEvents.ANVIL_LAND,
			SoundSource.PLAYERS, 0.35F, 1.6F);
		// (Andy: "MCA will take advantage of this state, and youll see them do executions too")
		if (!(target instanceof Player)) {
			com.jaymoskitchen.pw.core.wounds.MobExecutions.takeBroken(level, target);
		}
	}

	/** A heavy blow: a heavy hitter's (AttackTells), or a player's falling blow (vanilla's crit). */
	static boolean heavy(LivingEntity attacker) {
		if (attacker instanceof Mob mob) {
			return AttackTells.heavy(mob);
		}
		// (Hellish Quart picks) or a feint step's real cut (StepBlows)
		return attacker instanceof Player player && (player.fallDistance > 0.0F && !player.onGround() && !player.onClimbable()
			&& !player.isInWater() || StepBlows.realCut(player));
	}

	private static void sync(LivingEntity body, Bar bar, float max, boolean force) {
		if (!force && bar.sent >= 0.0F && Math.abs(bar.sent - bar.left) < SYNC_STEP && bar.left > 0.0F && bar.left < max) {
			return;
		}
		bar.sent = bar.left;
		body.setAttached(POSTURE, new Posture(bar.left, max));
	}

	/** Called for every living body on the server: the bar drains back, and a broken body gets up again. */
	static void tick(LivingEntity body) {
		Bar bar = BARS.get(body);
		if (bar == null) {
			return;
		}
		if (!body.isAlive() || body.isRemoved()) {
			BARS.remove(body);
			body.removeAttached(POSTURE);
			return;
		}
		float max = maximum(body);
		long now = body.level().getGameTime();
		if (bar.brokenUntil != Long.MIN_VALUE && now >= bar.brokenUntil - 1 && down(body)) {
			// broken and thrown down (a heavy's ragdoll, HeavyBlows): still broken while it lies and gets up, open to crits
			// and a finisher; the bar comes back once it's on its feet
			bar.brokenUntil = now + 2;
			Vulnerable.holdOpen(body, 2);
			return;
		}
		if (now < bar.brokenUntil) {
			return;
		}
		if (bar.brokenUntil != Long.MIN_VALUE) {
			// nobody finished it: up again, the bar half full and its guard up
			bar.brokenUntil = Long.MIN_VALUE;
			bar.left = max * (1.0F - RECOVERED);
			bar.last = now;
			sync(body, bar, max, true);
			return;
		}
		if (now - bar.last < REGEN_DELAY) {
			return;
		}
		if (bar.left < max) {
			boolean still = FieryCombat.guarding(body) || body.getDeltaMovement().horizontalDistanceSqr() < 0.0004;
			float health = body.getMaxHealth() <= 0.0F ? 1.0F : net.minecraft.util.Mth.clamp(body.getHealth() / body.getMaxHealth(), 0.0F, 1.0F);
			float rate = REGEN_PER_TICK * (still ? STILL_MULTIPLIER : 1.0F) * (HURT_FLOOR + (1.0F - HURT_FLOOR) * health);
			bar.left = Math.min(max, bar.left + rate);
			sync(body, bar, max, bar.left >= max);
		} else {
			BARS.remove(body);
			body.removeAttached(POSTURE);
		}
	}
}

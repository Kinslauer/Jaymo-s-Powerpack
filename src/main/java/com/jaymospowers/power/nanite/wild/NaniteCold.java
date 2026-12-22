package com.jaymospowers.power.nanite.wild;

import com.jaymospowers.combat.ColdHits;
import com.jaymospowers.power.nanite.NaniteBody;
import com.jaymospowers.power.nanite.mob.NaniteMobs;
import com.jaymospowers.power.nanite.mob.NaniteSwarm;
import com.jaymospowers.power.nanite.nest.NestMobs;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;

/**
 * Cold on nanites (Andy's nanite mob pick s7, 2026-12-22, by Nanotech Body's own rules): a snowball, a freezing hit or
 * powder snow freezes a Nanite Swarm, a nanite mob or one of a nest's creatures stiff for a moment. Frozen, it can't move,
 * think, bite or shoot, a flying one sinks to the ground, and the frost bites it as it bites anything frozen through. One
 * chill right after another is shorter, so a stack of snowballs can't hold one for ever; fire thaws it at once. Mobs that
 * never freeze (a stray, a snow golem, a polar bear) don't mind, nanites in them or not. A player's own
 * nanites chill their own way (see form.ChillRules).
 * <p>
 * Frozen means the game's own "frozen through" ({@link Entity#isFullyFrozen}): the frost is saved, synced (it shivers) and
 * thawed by fire the way the game does it, and any other cold that freezes a mob through stuns nanites too.
 */
public final class NaniteCold {
	private NaniteCold() {
	}

	/** How long a chill lasts (ticks): the first, then each one right after another. */
	public static final int[] CHAIN = {50, 30, 20};
	/** How long without a chill before the next one is a full one again (ticks). */
	public static final int CHAIN_RESET = 200;
	/** Out of powder snow, it stays frozen this much longer (ticks). */
	public static final int POWDER_SNOW = 20;
	/** How fast a frozen flyer sinks (added to its fall each tick), and what's left of its drift. */
	private static final double SINK = 0.05, DRIFT = 0.7;
	/** The game thaws this much frost off a tick. */
	private static final int THAW = 2;

	/** How many chills in the present run, and when the last one came. */
	private record Run(int chain, long at) {
	}

	/** On a chilled mob, till it's gone from the world (not worth saving: the frost itself is). */
	private static final AttachmentType<Run> RUN = AttachmentRegistry.create(Identifier.fromNamespaceAndPath(NaniteBody.MOD_ID, "nanite_chill"));

	static void init() {
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, base, taken, blocked) -> {
			// (not the frost's own bite: it would keep itself going)
			if (entity instanceof Mob mob && nanites(mob) && ColdHits.cold(mob, source) && !(source.is(DamageTypes.FREEZE) && source.getEntity() == null)) {
				chill((ServerLevel) mob.level(), mob);
			}
		});
	}

	/** Is this one nanites through and through, or carrying them (a swarm, a nanite mob, a nest's creature)? */
	public static boolean nanites(final Entity entity) {
		return entity instanceof NaniteSwarm || NestMobs.is(entity) || entity instanceof Mob && NaniteMobs.is(entity);
	}

	/** Frozen stiff right now? */
	public static boolean frozen(final Entity entity) {
		return entity.getTicksFrozen() > 0 && entity.isFullyFrozen() && nanites(entity);
	}

	/** Cold hits it: it freezes for a moment (shorter each time, one right after another). Returns whether it could. */
	public static boolean chill(final ServerLevel level, final Mob mob) {
		if (!mob.isAlive() || !mob.canFreeze() || !nanites(mob)) {
			return false;
		}
		final long now = level.getGameTime();
		final Run last = mob.getAttached(RUN);
		final int chain = last == null || now - last.at() > CHAIN_RESET ? 0 : Math.min(last.chain() + 1, CHAIN.length - 1);
		mob.setAttached(RUN, new Run(chain, now));
		final boolean fresh = !mob.isFullyFrozen();
		hold(mob, CHAIN[chain]);
		if (fresh) {
			level.sendParticles(ParticleTypes.SNOWFLAKE, mob.getX(), mob.getY() + mob.getBbHeight() * 0.55, mob.getZ(), 20,
				mob.getBbWidth() * 0.45, mob.getBbHeight() * 0.3, mob.getBbWidth() * 0.45, 0.02);
			level.playSound(null, mob.getX(), mob.getY(), mob.getZ(), SoundEvents.PLAYER_HURT_FREEZE, SoundSource.HOSTILE, 0.8F, 1.35F);
		}
		return true;
	}

	/** Frozen through for at least {@code ticks} more. */
	private static void hold(final Mob mob, final int ticks) {
		mob.setTicksFrozen(Math.max(mob.getTicksFrozen(), mob.getTicksRequiredToFreeze() + ticks * THAW));
	}

	/** Every tick of every mob (from NaniteMobTricks.mobTick): returns whether it's frozen stiff, and does no tricks this tick. */
	public static boolean tick(final ServerLevel level, final Mob mob) {
		if (mob.isInPowderSnow && mob.canFreeze() && nanites(mob)) {
			hold(mob, POWDER_SNOW);
		} else if (!frozen(mob)) {
			return false;
		}
		mob.getNavigation().stop();
		if (mob.isNoGravity()) {
			mob.setDeltaMovement(mob.getDeltaMovement().multiply(DRIFT, 1.0, DRIFT).add(0.0, mob.onGround() ? 0.0 : -SINK, 0.0));
		}
		if (mob.tickCount % 10 == 0) {
			level.sendParticles(ParticleTypes.SNOWFLAKE, mob.getX(), mob.getY() + mob.getBbHeight() * 0.6, mob.getZ(), 2,
				mob.getBbWidth() * 0.4, mob.getBbHeight() * 0.3, mob.getBbWidth() * 0.4, 0.01);
		}
		return true;
	}
}

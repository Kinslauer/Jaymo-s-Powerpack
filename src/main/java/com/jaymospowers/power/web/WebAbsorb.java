package com.jaymospowers.power.web;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * A symbiote killed by a rival one is absorbed by it (Andy, 2026-12-11, a red blob that lost to a white host lay there as a
 * corpse: "when symbiotes fight, the winner should absorb the other, not leaving a corpse"). A roaming one
 * ({@link WebSymbioteBlob}) is drawn in across the ground to the winner, shrinking as it goes, and leaves nothing; one in
 * a host ({@link WebInhabit}) or a risen body ({@link WebBehemoth}) streams out of the dead body into the winner instead of
 * crawling out to look again (the host's body is left as any dead person's is). The winner takes its strength: it heals,
 * and a bonded web slinger's own symbiote is fed and calmed.
 */
public final class WebAbsorb {
	/** How long a roaming one takes to be drawn in (ticks), and how close (blocks) it gets before it's gone into the winner. */
	static final int DRAW_TICKS = 16;
	static final double SWALLOWED = 0.8;
	/** Each tick of the draw it closes this share of the way to the winner. */
	static final double DRAW_SHARE = 0.3;
	/** The winner heals this share of what the loser had (its max health), at most this much. */
	static final float HEAL_SHARE = 0.5F, HEAL_MAX = 10.0F;
	/** A bonded web slinger's symbiote is fed this much satiety and calmed this much stress. */
	static final int FEED = WebSymbiote.SATIETY_MAX / 4, CALM = 10;
	/** A bonded web slinger's screen shakes this hard as theirs swallows the rival. */
	static final float ABSORB_SHAKE = 0.3F;

	private WebAbsorb() {
	}

	/** Who absorbs {@code loser} (a symbiote: roaming, a host or a risen body) dying of {@code source}: a rival symbiote that killed it, or null. */
	static @Nullable LivingEntity winner(Entity loser, DamageSource source) {
		Entity killer = source.getEntity();
		if (!(killer instanceof LivingEntity living) || !living.isAlive() || living.isRemoved() || living.level() != loser.level()
			|| killer instanceof Player player && player.isSpectator()) {
			return null;
		}
		return WebSymbioteStrains.rivals(loser, living) ? living : null;
	}

	/**
	 * One tick of {@code blob} being drawn into {@code winner} as it dies (from its {@code tickDeath}): it slides toward
	 * the winner's middle, its strain's goo stringing between them, and once there (or its time is up) it's gone into them.
	 */
	static void draw(ServerLevel level, WebSymbioteBlob blob, LivingEntity winner, WebSymbioteStrain strain) {
		blob.deathTime++;
		Vec3 to = winner.getBoundingBox().getCenter();
		Vec3 at = blob.position();
		Vec3 next = at.lerp(new Vec3(to.x, Math.min(to.y, Math.max(at.y, winner.getY())), to.z), DRAW_SHARE);
		blob.setPos(next.x, next.y, next.z);
		blob.setDeltaMovement(Vec3.ZERO);
		strand(level, next.add(0.0, 0.3, 0.0), to, strain, 4);
		if (blob.deathTime % 4 == 0) {
			level.playSound(null, next.x, next.y, next.z, SoundEvents.SLIME_SQUISH, SoundSource.HOSTILE, 0.9F, 0.5F + blob.getRandom().nextFloat() * 0.2F);
		}
		if (!winner.isAlive() || winner.isRemoved() || next.distanceTo(to) <= SWALLOWED + winner.getBbWidth() * 0.5 || blob.deathTime >= DRAW_TICKS) {
			if (winner.isAlive() && !winner.isRemoved()) {
				feeds(level, winner, blob.getMaxHealth());
			}
			blob.remove(Entity.RemovalReason.KILLED);
		}
	}

	/** A host's or a risen body's symbiote, at {@code from}, streams straight into {@code winner}. */
	static void stream(ServerLevel level, Vec3 from, LivingEntity winner, WebSymbioteStrain strain, float strength) {
		Vec3 to = winner.getBoundingBox().getCenter();
		level.sendParticles(ParticleTypes.SQUID_INK, from.x, from.y, from.z, 30, 0.3, 0.4, 0.3, 0.05);
		strand(level, from, to, strain, 24);
		level.playSound(null, from.x, from.y, from.z, SoundEvents.HONEY_BLOCK_SLIDE, SoundSource.HOSTILE, 1.0F, 0.5F);
		feeds(level, winner, strength);
	}

	/** The winner takes in what it absorbed: it heals, swells with a gulp, and a bonded one's symbiote is fed. */
	private static void feeds(ServerLevel level, LivingEntity winner, float strength) {
		winner.heal(Math.min(HEAL_MAX, strength * HEAL_SHARE));
		if (winner instanceof ServerPlayer player && WebSymbiote.isBonded(player)) {
			WebSymbiote.feed(player, FEED, CALM);
			// (it swallowed a rival of its own accord: its host feels it go down)
			com.jaymospowers.core.Shakes.send(player, ABSORB_SHAKE, null);
		}
		Vec3 at = winner.getBoundingBox().getCenter();
		level.sendParticles(WebSymbioteStrains.dust(winner, 1.6F), at.x, at.y, at.z, 24, winner.getBbWidth() * 0.4, winner.getBbHeight() * 0.3,
			winner.getBbWidth() * 0.4, 0.0);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.GENERIC_DRINK.value(), SoundSource.HOSTILE, 1.0F, 0.5F);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.SCULK_BLOCK_SPREAD, SoundSource.HOSTILE, 1.2F, 0.6F);
	}

	/** A string of the loser's goo, {@code points} flecks from {@code from} to {@code to}. */
	private static void strand(ServerLevel level, Vec3 from, Vec3 to, WebSymbioteStrain strain, int points) {
		net.minecraft.core.particles.DustParticleOptions goo = new net.minecraft.core.particles.DustParticleOptions(WebSymbioteStrains.color(strain), 1.2F);
		for (int i = 0; i < points; i++) {
			Vec3 p = from.lerp(to, (i + level.getRandom().nextDouble()) / points);
			level.sendParticles(goo, p.x, p.y, p.z, 1, 0.04, 0.04, 0.04, 0.0);
		}
	}
}

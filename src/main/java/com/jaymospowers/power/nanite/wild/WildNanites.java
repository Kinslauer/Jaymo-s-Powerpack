package com.jaymospowers.power.nanite.wild;

import com.jaymospowers.power.nanite.NaniteBody;
import com.jaymospowers.power.nanite.NanoDamage;
import com.jaymospowers.power.nanite.NanoSounds;
import com.jaymospowers.power.nanite.form.EnergyRules;
import com.jaymospowers.power.nanite.form.NanoAttachments;
import com.jaymospowers.power.nanite.form.NanoOpening;
import com.jaymospowers.power.nanite.form.NanoState;
import com.jaymospowers.power.nanite.mob.NaniteMobs;
import com.jaymospowers.power.nanite.mob.NaniteSwarm;
import com.jaymospowers.power.nanite.mob.Swarms;
import com.jaymospowers.power.nanite.server.NanoServer;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Wild nanites (Andy's nanite mob picks s1 to s8 and follow-ups f1 to f3, 2026-12-22): the technological symbiote. They
 * come down out of the sky in a falling star ({@link #fallen}, one star in six from the first day) and climb out of the
 * crater as a Nanite Swarm of one of three strains ({@link WildStrain}).
 * <ul>
 * <li><b>Hunting</b> (s3, f2): an amethyst swarm goes after the nearest player without nanites in them, searching
 * {@link #HUNT_RANGE} blocks; a crimson one after anything living near it; a silver one waits to be found. With no one to
 * take it sinks into a mob, which is a nanite mob of its strain from then on, and spreads mob to mob as nanite mobs do.</li>
 * <li><b>Taking a player</b> (s4): it pours into them. They have nanites now (the starter powers, as anyone who takes them
 * in), and if they die with them in, the Swarm wakes in them (Kingdoms' Swarms reads {@link NaniteBody#wild}).</li>
 * <li><b>Starving</b> (s5): a wild swarm in someone whose nanite energy stays empty for a whole day leaves them, and never
 * takes them again ({@link #SPARED}). It can't be shrugged off any other way (no expelling it).</li>
 * <li><b>Strains in a host</b> (f2): crimson pushes a player to rage in a fight and burns through a mob it's in; silver
 * slowly mends whoever it's in.</li>
 * <li><b>Weaknesses</b> (s7): the Nanite Swarm's own (fire burns it up, water breaks it apart, arrows mostly go through).</li>
 * <li><b>Rivals</b> (s8): wild nanites and symbiotes go for each other, and the winner takes in the loser
 * ({@link WildRivals}).</li>
 * </ul>
 */
public final class WildNanites {
	private WildNanites() {
	}

	// ---- tuning ----
	/** One falling star in this many carries wild nanites (s1). */
	public static final int ONE_IN = 6;
	/** How far an amethyst swarm searches for someone to take (blocks, s3), and a crimson one for anything living. */
	public static final double HUNT_RANGE = 250.0;
	public static final double CRIMSON_RANGE = 24.0;
	/** How near a silver one has to be found (blocks) before it takes you. */
	public static final double SILVER_FOUND = 2.5;
	/** How near (blocks) a swarm gets before it pours into whoever it's after. */
	public static final double TAKE_REACH = 1.6;
	/** A whole day (ticks) with empty nanite energy, and it leaves (s5). */
	public static final int STARVE_TICKS = 24000;
	/** How often (ticks) the hosts are looked over. */
	public static final int CHECK_EVERY = 20;
	/** Silver mends its host this much (health) this often (ticks), while they're hurt. */
	public static final float SILVER_MEND = 1.0F;
	public static final int SILVER_MEND_EVERY = 200;
	/** Crimson burns a mob it's in this much this often (ticks), until it dies and the nanites go on to the next. */
	public static final float CRIMSON_BURN = 1.0F;
	public static final int CRIMSON_BURN_EVERY = 100;
	/** A crimson host in a fight rages (strength and speed) this long (ticks) after each blow given or taken. */
	public static final int RAGE_TICKS = 100;

	/**
	 * The strain of wild nanites in a swarm, a mob or a player (its order in {@link WildStrain}); none for tame ones. Saved,
	 * and everyone's game knows (they draw the pulse and the footsteps). A player keeps it through death while the nanites
	 * stay in them.
	 */
	public static final AttachmentType<Integer> STRAIN = AttachmentRegistry.create(
		Identifier.fromNamespaceAndPath(NaniteBody.MOD_ID, "wild_strain"),
		builder -> builder
			.persistent(com.mojang.serialization.Codec.INT)
			.copyOnDeath()
			.syncWith(ByteBufCodecs.VAR_INT, AttachmentSyncPredicate.all())
	);
	/** A player wild nanites starved out of: they're never taken again (s5). Kept through death. */
	public static final AttachmentType<Boolean> SPARED = AttachmentRegistry.create(
		Identifier.fromNamespaceAndPath(NaniteBody.MOD_ID, "wild_spared"),
		builder -> builder.persistent(com.mojang.serialization.Codec.BOOL).copyOnDeath()
	);
	/** When (game time) a wild host's nanite energy ran out; none while they have some. */
	public static final AttachmentType<Long> STARVED = AttachmentRegistry.create(
		Identifier.fromNamespaceAndPath(NaniteBody.MOD_ID, "wild_starved"),
		builder -> builder.persistent(com.mojang.serialization.Codec.LONG).copyOnDeath()
	);

	public static void init() {
		ServerTickEvents.END_SERVER_TICK.register(WildNanites::tick);
		// crimson: a blow given or taken pushes its host to rage
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, base, taken, blocked) -> {
			if (taken <= 0.0F) {
				return;
			}
			if (strain(entity) == WildStrain.CRIMSON && entity instanceof Player) {
				rage((Player) entity);
			}
			if (source.getEntity() instanceof Player attacker && strain(attacker) == WildStrain.CRIMSON) {
				rage(attacker);
			}
		});
		WildRivals.init();
	}

	// ---------------------------------------------------------------- who carries which

	/** The strain of wild nanites in {@code entity}, or null (none, or tame ones). */
	public static @Nullable WildStrain strain(final @Nullable Entity entity) {
		return entity == null ? null : WildStrain.of(entity.getAttached(STRAIN));
	}

	public static boolean wild(final @Nullable Entity entity) {
		return strain(entity) != null;
	}

	public static void setStrain(final Entity entity, final @Nullable WildStrain strain) {
		if (strain == null) {
			entity.removeAttached(STRAIN);
		} else {
			entity.setAttached(STRAIN, strain.ordinal());
		}
	}

	/** Could wild nanites take this player now: alive, playing, no nanites in them yet, and never starved out of before? */
	public static boolean takeable(final Player player) {
		return player.isAlive() && !player.isSpectator() && !player.isCreative() && !NanoAttachments.get(player).absorbed()
			&& !Boolean.TRUE.equals(player.getAttached(SPARED));
	}

	// ---------------------------------------------------------------- out of the sky

	/**
	 * A falling star came down at {@code at} (its heart, in the crater: see FallingStars): one in {@link #ONE_IN} carries
	 * wild nanites, which climb out as a swarm of a strain rolled now. Returns whether one did.
	 */
	public static boolean fallen(final ServerLevel level, final BlockPos at) {
		if (level.dimension() != Level.OVERWORLD || level.getRandom().nextInt(ONE_IN) != 0) {
			return false;
		}
		return release(level, Vec3.atCenterOf(at).add(0.0, 1.0, 0.0), WildStrain.roll(level.getRandom())) != null;
	}

	/** A wild swarm of {@code strain} let loose at {@code at}, kept in the world (it never wanders off as monsters do). */
	public static @Nullable NaniteSwarm release(final ServerLevel level, final Vec3 at, final WildStrain strain) {
		final NaniteSwarm swarm = Swarms.NANITE_SWARM.create(level, EntitySpawnReason.EVENT);
		if (swarm == null) {
			return null;
		}
		swarm.snapTo(at.x, at.y, at.z, level.getRandom().nextFloat() * 360.0F, 0.0F);
		setStrain(swarm, strain);
		swarm.setPersistenceRequired();
		level.addFreshEntity(swarm);
		level.sendParticles(new DustParticleOptions(strain.color, 1.2F), at.x, at.y, at.z, 30, 0.6, 0.6, 0.6, 0.05);
		level.playSound(null, at.x, at.y, at.z, NanoSounds.SCATTER, SoundSource.HOSTILE, 1.2F, 0.7F);
		return swarm;
	}

	// ---------------------------------------------------------------- the hunt

	/**
	 * Who a wild swarm is after now: amethyst, the nearest player it could take within {@link #HUNT_RANGE}; crimson, the
	 * nearest player it could take or living creature that isn't nanites already within {@link #CRIMSON_RANGE}; silver, no one.
	 */
	public static @Nullable LivingEntity prey(final ServerLevel level, final NaniteSwarm swarm) {
		final WildStrain strain = strain(swarm);
		if (strain == null || strain == WildStrain.SILVER) {
			return null;
		}
		final double range = strain == WildStrain.AMETHYST ? HUNT_RANGE : CRIMSON_RANGE;
		LivingEntity best = null;
		double nearest = range * range;
		for (ServerPlayer player : level.players()) {
			final double distance = player.distanceToSqr(swarm);
			if (distance < nearest && takeable(player)) {
				best = player;
				nearest = distance;
			}
		}
		if (best != null || strain != WildStrain.CRIMSON) {
			return best;
		}
		for (Mob mob : level.getEntitiesOfClass(Mob.class, swarm.getBoundingBox().inflate(CRIMSON_RANGE), NaniteSwarm::hostFor)) {
			final double distance = mob.distanceToSqr(swarm);
			if (distance < nearest && swarm.hasLineOfSight(mob)) {
				best = mob;
				nearest = distance;
			}
		}
		return best;
	}

	/** A silver swarm found: the player it could take within {@link #SILVER_FOUND}, or null. */
	public static @Nullable ServerPlayer finder(final ServerLevel level, final NaniteSwarm swarm) {
		for (ServerPlayer player : level.players()) {
			if (player.distanceToSqr(swarm) <= SILVER_FOUND * SILVER_FOUND && takeable(player)) {
				return player;
			}
		}
		return null;
	}

	/** The swarm pours into {@code player}: they have nanites now (the starter powers), of its strain. */
	public static void take(final ServerLevel level, final NaniteSwarm swarm, final ServerPlayer player) {
		final WildStrain strain = strain(swarm);
		if (strain == null || !takeable(player)) {
			return;
		}
		NanoServer.setForm(player, NanoOpening.fresh(player, NanoAttachments.get(player).withAbsorbed(true)));
		setStrain(player, strain);
		player.removeAttached(STARVED);
		final Vec3 at = player.getBoundingBox().getCenter();
		level.sendParticles(new DustParticleOptions(strain.color, 1.0F), at.x, at.y, at.z, 40, 0.4, 0.8, 0.4, 0.02);
		level.sendParticles(new DustParticleOptions(NaniteMobs.BLACK, 1.0F), at.x, at.y, at.z, 30, 0.4, 0.8, 0.4, 0.02);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), NanoSounds.ABSORB, SoundSource.HOSTILE, 1.0F, 0.7F);
		if (player.connection != null) { // (the game tests' stand-in player has none to be told on)
			player.addEffect(new MobEffectInstance(MobEffects.NAUSEA, 120, 0, false, false));
		}
		NaniteBody.event("wild nanites ({}) took {}", strain, player.getName().getString());
		swarm.discard();
	}

	// ---------------------------------------------------------------- in a host

	private static void tick(final MinecraftServer server) {
		if (server.getTickCount() % CHECK_EVERY != 0) {
			return;
		}
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			look(player);
		}
	}

	/** One look over a player wild nanites may be in (every {@link #CHECK_EVERY} ticks): starving, and silver's mending. */
	public static void look(final ServerPlayer player) {
		final WildStrain strain = strain(player);
		if (strain == null) {
			return;
		}
		final NanoState state = NanoAttachments.get(player);
		if (!state.absorbed()) {
			// (gone some other way: tamed in a Nanite Chamber, or a new life)
			setStrain(player, null);
			player.removeAttached(STARVED);
			return;
		}
		if (!player.isAlive()) {
			return;
		}
		final long now = player.level().getGameTime();
		if (EnergyRules.fair(player) && EnergyRules.energy(player) <= 0.0F) {
			final Long since = player.getAttached(STARVED);
			if (since == null) {
				player.setAttached(STARVED, now);
			} else if (now - since >= STARVE_TICKS) {
				leave(player, strain);
				return;
			}
		} else if (player.hasAttached(STARVED)) {
			player.removeAttached(STARVED);
		}
		if (strain == WildStrain.SILVER && now % SILVER_MEND_EVERY < CHECK_EVERY && player.getHealth() < player.getMaxHealth()) {
			player.heal(SILVER_MEND);
			final Vec3 at = player.getBoundingBox().getCenter();
			((ServerLevel) player.level()).sendParticles(new DustParticleOptions(strain.color, 0.6F), at.x, at.y, at.z, 4, 0.3, 0.5, 0.3, 0.0);
		}
	}

	/** Each tick of a nanite mob (from NaniteMobTricks.mobTick): crimson burns through the mob it's in. */
	public static void mobTick(final ServerLevel level, final Mob mob) {
		if (strain(mob) == WildStrain.CRIMSON && mob.tickCount % CRIMSON_BURN_EVERY == 0 && mob.isAlive()) {
			mob.hurtServer(level, NanoDamage.of(level, NanoDamage.NANITES, null, null), CRIMSON_BURN);
		}
	}

	private static void rage(final Player player) {
		player.addEffect(new MobEffectInstance(MobEffects.STRENGTH, RAGE_TICKS, 0, false, false, true));
		player.addEffect(new MobEffectInstance(MobEffects.SPEED, RAGE_TICKS, 0, false, false, true));
	}

	/** Starved a whole day: the wild nanites leave {@code player} as a swarm, and never take them again. */
	public static void leave(final ServerPlayer player, final WildStrain strain) {
		final ServerLevel level = (ServerLevel) player.level();
		final NanoState state = NanoAttachments.get(player);
		NanoServer.setForm(player, state.withForm(com.jaymospowers.power.nanite.form.NanoForm.HUMAN).withSuited(false).withAbsorbed(false));
		setStrain(player, null);
		player.removeAttached(STARVED);
		player.setAttached(SPARED, true);
		final NaniteSwarm swarm = release(level, player.getBoundingBox().getCenter(), strain);
		if (swarm != null) {
			// it drifts off looking for something else to live in
			swarm.setDeltaMovement(player.getLookAngle().scale(-0.4).add(0.0, 0.2, 0.0));
		}
		level.playSound(null, player.getX(), player.getY(), player.getZ(), NanoSounds.EXPEL, SoundSource.PLAYERS, 1.0F, 0.6F);
		NaniteBody.event("wild nanites ({}) starved out of {}", strain, player.getName().getString());
	}
}

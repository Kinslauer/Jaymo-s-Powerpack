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
 * <li><b>Weaknesses</b> (s7): the Nanite Swarm's own (fire burns it up, water breaks it apart, arrows mostly go through), and cold, which freezes any
 * nanites stiff for a moment ({@link NaniteCold}).</li>
 * <li><b>A nest</b> (s6) takes root on the star they fell in ({@link com.jaymospowers.power.nanite.nest.NaniteNest}).</li>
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
	/**
	 * Where on a player the wild swarm went in ({@link #HEAD} to {@link #LEFT_LEG}): their suit pours over them from there
	 * (Andy's pick f6). Everyone's game knows it; kept as long as the strain.
	 */
	public static final AttachmentType<Integer> ENTRY = AttachmentRegistry.create(
		Identifier.fromNamespaceAndPath(NaniteBody.MOD_ID, "wild_entry"),
		builder -> builder
			.persistent(com.mojang.serialization.Codec.INT)
			.copyOnDeath()
			.syncWith(ByteBufCodecs.VAR_INT, AttachmentSyncPredicate.all())
	);
	/** The body's parts, for {@link #ENTRY}. */
	public static final int HEAD = 0, BODY = 1, RIGHT_ARM = 2, LEFT_ARM = 3, RIGHT_LEG = 4, LEFT_LEG = 5;
	/**
	 * Wild nanites the Mad Tinkerer settled in a Nanite Chamber (Andy's pick f7, {@link #settle}): tame now (no pulse, the
	 * plain Rig-plate suit, no starving out, they can be let out), but they came out of the sky, so the Swarm way stays
	 * open to whoever carries them ({@link NaniteBody#wild}). Kept with the nanites (it goes into a chamber and back with them).
	 */
	public static final AttachmentType<Boolean> SETTLED = AttachmentRegistry.create(
		Identifier.fromNamespaceAndPath(NaniteBody.MOD_ID, "wild_settled"),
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
		NaniteCold.init();
		com.jaymospowers.power.nanite.nest.NaniteNest.init();
	}

	// ---------------------------------------------------------------- who carries which

	/** The strain of wild nanites in {@code entity}, or null (none, or tame ones). */
	public static @Nullable WildStrain strain(final @Nullable Entity entity) {
		return entity == null ? null : WildStrain.of(entity.getAttached(STRAIN));
	}

	public static boolean wild(final @Nullable Entity entity) {
		return strain(entity) != null;
	}

	/** Whether the nanites in {@code player} came in wild: still wild, or settled by the Mad Tinkerer since. */
	public static boolean cameWild(final Player player) {
		return wild(player) || Boolean.TRUE.equals(player.getAttached(SETTLED));
	}

	/** Where on {@code player} the wild swarm went in ({@link #HEAD} to {@link #LEFT_LEG}; the body if nobody knows). */
	public static int entry(final Entity player) {
		final Integer part = player.getAttached(ENTRY);
		return part != null && part >= HEAD && part <= LEFT_LEG ? part : BODY;
	}

	/**
	 * The part of {@code player} nearest {@code from} (where the swarm came at them from), as {@link #ENTRY} keeps it: the
	 * head up top, the legs low down, an arm out to either side, the body in the middle.
	 */
	public static int partFacing(final Player player, final Vec3 from) {
		final double up = (from.y - player.getY()) / Math.max(0.1, player.getBbHeight());
		final double yaw = Math.toRadians(player.yBodyRot);
		// (the body's own right: facing +z at yaw 0, its right hand is toward -x)
		final double right = -(from.x - player.getX()) * Math.cos(yaw) - (from.z - player.getZ()) * Math.sin(yaw);
		if (up > 0.78) {
			return HEAD;
		}
		if (up < 0.4) {
			return right >= 0.0 ? RIGHT_LEG : LEFT_LEG;
		}
		if (Math.abs(right) > 0.3) {
			return right > 0.0 ? RIGHT_ARM : LEFT_ARM;
		}
		return BODY;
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
		// (s6) and a nest takes root on the star
		final boolean wreck = level.getBlockState(at.above()).is(com.jaymospowers.power.xenoform.StarWreckBlock.WRECK);
		com.jaymospowers.power.nanite.nest.NaniteNest.seed(level, wreck ? at.above() : at); // (or on what's left of its ship)
		// (beside the nest's heart, not in it)
		return release(level, Vec3.atCenterOf(at).add(2.0, 2.0, 0.0), WildStrain.roll(level.getRandom())) != null;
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
		// (where it went in and its strain first: the suit pours over them from there at once, f6)
		player.setAttached(ENTRY, partFacing(player, swarm.getBoundingBox().getCenter()));
		setStrain(player, strain);
		NanoServer.setForm(player, NanoOpening.fresh(player, NanoAttachments.get(player).withAbsorbed(true)).withSuited(true));
		player.removeAttached(STARVED);
		player.removeAttached(SETTLED);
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
		pourBack(server);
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
			if (player.hasAttached(SETTLED) && !NanoAttachments.get(player).absorbed()
				&& com.jaymospowers.power.nanite.chamber.NaniteChamber.status(player) == com.jaymospowers.power.nanite.chamber.NaniteChamber.NONE) {
				// settled nanites let out (as an item, or a new life): what goes back in is plain nanites
				// (resting in a chamber they keep it: it went in with them, and comes back out with them)
				player.removeAttached(SETTLED);
			}
			return;
		}
		final NanoState state = NanoAttachments.get(player);
		if (!state.absorbed()) {
			// (gone some other way, a new life)
			setStrain(player, null);
			player.removeAttached(ENTRY);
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
		com.jaymospowers.power.nanite.server.InsideServer.handBack(player);
		NanoServer.setForm(player, state.withForm(com.jaymospowers.power.nanite.form.NanoForm.HUMAN).withSuited(false).withAbsorbed(false));
		setStrain(player, null);
		player.removeAttached(ENTRY);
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

	// ---------------------------------------------------------------- settled by the Mad Tinkerer

	/**
	 * The Mad Tinkerer settles the wild nanites in {@code player} in the Nanite Chamber at {@code chamber} (Andy's pick f7):
	 * they stream out into it and back, tame. They stop pulsing and wear the plain Rig-plate suit from now on; the powers
	 * they've opened stay, and so does the Swarm way ({@link #SETTLED}). Returns whether there were wild nanites to settle.
	 */
	public static boolean settle(final ServerPlayer player, final BlockPos chamber) {
		final WildStrain strain = strain(player);
		if (strain == null || !NanoAttachments.get(player).absorbed()) {
			return false;
		}
		final ServerLevel level = (ServerLevel) player.level();
		final Vec3 at = Vec3.atCenterOf(chamber);
		// out into the chamber now, and back a moment later (pourBack), in the Rig plates if they had the suit on
		com.jaymospowers.power.nanite.chamber.NaniteChamber.stream(level, player, at, true);
		final NanoState state = NanoAttachments.get(player);
		POURING_BACK.put(player.getUUID(), new PourBack(level.dimension(), at, level.getServer().getTickCount() + POUR_BACK_TICKS, state.suited()));
		NanoServer.setForm(player, state.withSuited(false));
		setStrain(player, null);
		player.removeAttached(ENTRY);
		player.removeAttached(STARVED);
		player.setAttached(SETTLED, true);
		level.sendParticles(new DustParticleOptions(strain.color, 1.0F), at.x, at.y + 0.4, at.z, 24, 0.3, 0.4, 0.3, 0.02);
		level.playSound(null, chamber, NanoSounds.EXPEL, SoundSource.BLOCKS, 0.9F, 0.8F);
		NaniteBody.event("the Mad Tinkerer settled {}'s wild nanites ({})", player.getName().getString(), strain);
		return true;
	}

	/** How long (ticks) settled nanites rest in the chamber before they pour back. */
	public static final int POUR_BACK_TICKS = 30;

	/** Nanites being settled: the chamber they're in, when (server tick) they come back, and whether the suit goes back on. */
	private record PourBack(net.minecraft.resources.ResourceKey<Level> dimension, Vec3 at, int due, boolean suited) {
	}

	/** By player; each is taken off within {@link #POUR_BACK_TICKS}, whether they're still here or not. */
	private static final java.util.Map<java.util.UUID, PourBack> POURING_BACK = new java.util.HashMap<>();

	/** Settled nanites whose moment in the chamber is up stream back into their host. (Only the look: they never stopped being theirs.) */
	private static void pourBack(final MinecraftServer server) {
		if (POURING_BACK.isEmpty()) {
			return;
		}
		POURING_BACK.entrySet().removeIf(entry -> {
			final PourBack back = entry.getValue();
			if (server.getTickCount() < back.due()) {
				return false;
			}
			final ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
			if (player != null && player.isAlive() && player.level().dimension() == back.dimension()) {
				final ServerLevel level = (ServerLevel) player.level();
				final Vec3 at = back.at();
				com.jaymospowers.power.nanite.chamber.NaniteChamber.stream(level, player, at, false);
				level.sendParticles(new DustParticleOptions(NaniteMobs.AMETHYST, 1.0F), at.x, at.y + 0.4, at.z, 24, 0.3, 0.4, 0.3, 0.02);
				level.playSound(null, at.x, at.y, at.z, NanoSounds.ABSORB, SoundSource.BLOCKS, 1.0F, 1.2F);
				level.playSound(null, at.x, at.y, at.z, net.minecraft.sounds.SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.BLOCKS, 0.8F, 0.8F);
				final NanoState state = NanoAttachments.get(player);
				if (back.suited() && state.absorbed()) {
					NanoServer.setForm(player, state.withSuited(true));
				}
			}
			return true;
		});
	}

	/**
	 * Does the Mad Tinkerer trust {@code player} enough to let wild nanites near his chamber (f7: "his trust is needed
	 * first")? He does if they're a Tinkerer by calling, passed his test by turning down his Tock, were rebuilt by him, or (a
	 * villager of MCA's or the game's) he likes them well, the same trust a villager needs to fuse with a fighter.
	 */
	public static boolean tinkererTrusts(final ServerPlayer player, final @Nullable LivingEntity tinkerer) {
		return player.isCreative() || com.jaymospowers.compat.KingdomsCompat.tinkerer(player)
			|| com.jaymospowers.power.nanite.TockGift.passed(player)
			|| com.jaymospowers.power.zfighter.ZFighterAndroid.stage(player) >= com.jaymospowers.power.zfighter.ZFighterAndroid.DONE
			|| tinkerer instanceof net.minecraft.world.entity.npc.villager.Villager villager
				&& com.jaymospowers.power.zfighter.ZFighterVillagerFusion.trusts(villager, player);
	}
}

package com.jaymospowers.power.nanite.server;

import com.jaymospowers.power.nanite.NanoSounds;
import com.jaymospowers.power.nanite.form.LandingRules;
import com.jaymospowers.power.nanite.form.SuitColors;
import com.jaymospowers.power.nanite.net.NanoPayloads;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import com.jaymospowers.power.nanite.form.PunchRules;
import net.minecraft.world.entity.player.Player;

/**
 * The nanite folk who aren't players wear the forms too (Andy's nanite pick D9): the Mad Tinkerer and his copies (the
 * {@code jaymospowers_scientist} tag), and the Swarm folk ({@link #swarm}: of the Swarm heritage, or given {@link #SWARM_TAG}).
 * Their bodies land the nanites' way: a big fall comes down on one knee with the pack's one landing look in amethyst, a
 * smaller one gives at the knees, and neither hurts. The poses are drawn on their own (MCA) bodies by the same code as a player's (ThrustPoseMixin on every humanoid
 * model). His other works in the world (the swarm at his side, the wall, the bridge, the pulse and the decoy) are Tock's,
 * TockWorks.
 * <p>
 * Those who fight use the long punch and the barrage (Andy's nanite pick u4, 2026-12-10): a foe a few blocks off gets the
 * arm shot out at it ({@link NanoPunch#punch(Mob, LivingEntity)}), and a punch that lands near enough is followed by a barrage.
 * Swarm folk ({@link #swarm}) rise on six nanite legs to come over walls after you ({@link #RISEN}): drawn by the Octo
 * arms' code on any humanoid (RigOctoClient), they climb a wall in their way and settle once they're over it.
 */
public final class NanoNpcs {
	/** On a body that's nanites through, beside the Tinkerer's own tag. */
	public static final String SWARM_TAG = "jaymosnanites_swarm";
	/**
	 * The Swarm heritage's tag, which Jaymo's Kingdoms puts on everyone of it, folk as well as players (its villagers'
	 * {@code VillagerHeritage.born}; a Swarm player who lives on as their child leaves their old self a Swarm villager).
	 */
	public static final String SWARM_HERITAGE_TAG = com.jaymospowers.power.nanite.tock.TockMind.SWARM_TAG;
	/** From this far a fall is a knee landing (blocks): the pack's big-fall mark (LandingFx). */
	static final double KNEE_FALL = 8.0;

	/** A foe this far off or farther gets the long punch rather than a plain blow (blocks); one this near after it, the barrage. */
	static final double PUNCH_FROM = 2.6, BARRAGE_WITHIN = 4.5;
	/** The chance a landed long punch is followed by a barrage. */
	static final float BARRAGE_CHANCE = 0.5F;
	/** Rising: how fast the legs climb (blocks a tick), the push on toward the foe, how long they stay down on the ground before settling, the most it lasts (ticks). */
	static final double CLIMB = 0.32, ONWARD = 0.12;
	static final int SETTLE_AFTER = 15, LONGEST = 200;

	/** Risen on six legs since this game time (a Swarm body coming over a wall); seen by everyone, so the legs are drawn. */
	public static final net.fabricmc.fabric.api.attachment.v1.AttachmentType<Long> RISEN = net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry.create(
		net.minecraft.resources.Identifier.fromNamespaceAndPath(com.jaymospowers.power.nanite.NaniteBody.MOD_ID, "npc_risen"),
		builder -> builder.syncWith(net.minecraft.network.codec.ByteBufCodecs.VAR_LONG, net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate.all()));
	/** How long each risen body has been down on the ground, clear of walls (ticks). */
	private static final java.util.Map<Integer, Integer> GROUNDED = new java.util.HashMap<>();
	/**
	 * The nanite bodies loaded in any level, so the fighting tick needn't walk every entity: filled as they load (looked at
	 * at the end of the level's tick, once everything that tags a body as it comes in, such as Kingdoms' heritage, has had
	 * its turn), and by a look over the whole level every {@link #RESCAN_EVERY} ticks for those given a nanite tag later on.
	 */
	private static final java.util.Set<Mob> BODIES = java.util.Collections.newSetFromMap(new java.util.WeakHashMap<>());
	/** The mobs come into a level since its last tick, to be looked at for nanite tags. */
	private static final java.util.Set<Mob> FRESH = java.util.Collections.newSetFromMap(new java.util.WeakHashMap<>());
	/** How often the whole level is looked over for bodies tagged after they loaded (ticks). */
	static final int RESCAN_EVERY = 20;

	private NanoNpcs() {
	}

	public static void init() {
		net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity instanceof Mob mob) {
				FRESH.add(mob);
			}
		});
		net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents.ENTITY_UNLOAD.register((entity, level) -> {
			FRESH.remove(entity);
			BODIES.remove(entity);
		});
		net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents.END_LEVEL_TICK.register(level -> {
			if (!FRESH.isEmpty()) {
				for (java.util.Iterator<Mob> it = FRESH.iterator(); it.hasNext();) {
					final Mob mob = it.next();
					if (mob.level() == level) {
						it.remove();
						if (mob.isAlive() && nanite(mob)) {
							BODIES.add(mob);
						}
					}
				}
			}
			if (level.getGameTime() % RESCAN_EVERY == 0) {
				for (net.minecraft.world.entity.Entity entity : level.getAllEntities()) {
					if (entity instanceof Mob mob && mob.isAlive() && nanite(mob)) {
						BODIES.add(mob);
					}
				}
			}
			if (BODIES.isEmpty()) {
				return;
			}
			// gathered first: a blow that kills drops loot and experience, which joins the world mid-walk
			final java.util.List<Mob> fighters = new java.util.ArrayList<>();
			for (java.util.Iterator<Mob> it = BODIES.iterator(); it.hasNext();) {
				final Mob mob = it.next();
				if (mob.isRemoved() || !nanite(mob)) {
					it.remove();
				} else if (mob.level() == level && mob.isAlive()) {
					fighters.add(mob);
				}
			}
			for (Mob mob : fighters) {
				if (mob.isAlive() && !mob.isRemoved()) {
					fight(level, mob);
				}
			}
		});
		net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			GROUNDED.clear();
			BODIES.clear();
			FRESH.clear();
		});
	}

	/** One tick of a nanite body's fighting: the long punch, a barrage after it, and (Swarm folk) rising over a wall. */
	private static void fight(final ServerLevel level, final Mob mob) {
		if (com.jaymospowers.power.nanite.unbound.Unbound.shaken(mob)) {
			mob.removeAttached(RISEN); // (someone's Unbound close by: nothing but fists till it's past)
			return;
		}
		final LivingEntity foe = mob.getTarget();
		if (swarm(mob)) {
			rise(level, mob, foe);
		}
		if (foe == null || !foe.isAlive() || PunchRules.barraging(mob)) {
			return;
		}
		final double distance = mob.distanceTo(foe);
		if (distance < PUNCH_FROM || distance > PunchRules.RANGE || mob.isPassenger()) {
			return;
		}
		if (NanoPunch.punch(mob, foe) && distance <= BARRAGE_WITHIN && mob.getRandom().nextFloat() < BARRAGE_CHANCE) {
			NanoPunch.startBarrage(mob);
		}
	}

	/** A Swarm body after a foe, stopped by a wall: it rises on six legs and climbs, and settles once it's over and on the ground. */
	private static void rise(final ServerLevel level, final Mob mob, final LivingEntity foe) {
		final Long since = mob.getAttached(RISEN);
		final long now = level.getGameTime();
		if (since == null) {
			if (foe != null && foe.isAlive() && mob.horizontalCollision && !mob.isInWater() && !mob.isPassenger()
				&& foe.getY() > mob.getY() - 1.0 && mob.distanceTo(foe) < 32.0) {
				mob.setAttached(RISEN, now);
				GROUNDED.remove(mob.getId());
				level.playSound(null, mob.getX(), mob.getY(), mob.getZ(), NanoSounds.SHIFT, SoundSource.HOSTILE, 0.7F, 0.9F);
			}
			return;
		}
		if (mob.horizontalCollision) {
			// the legs walk it up the wall, on toward the foe
			final net.minecraft.world.phys.Vec3 v = mob.getDeltaMovement();
			net.minecraft.world.phys.Vec3 onward = foe != null ? foe.position().subtract(mob.position()).multiply(1.0, 0.0, 1.0) : net.minecraft.world.phys.Vec3.ZERO;
			onward = onward.lengthSqr() > 1.0E-4 ? onward.normalize().scale(ONWARD) : onward;
			mob.setDeltaMovement(onward.x, Math.max(v.y, CLIMB), onward.z);
			mob.resetFallDistance();
			GROUNDED.put(mob.getId(), 0);
		} else if (mob.onGround()) {
			GROUNDED.merge(mob.getId(), 1, Integer::sum);
		}
		if (GROUNDED.getOrDefault(mob.getId(), 0) > SETTLE_AFTER || now - since > LONGEST || mob.isInWater() || mob.isPassenger()) {
			mob.removeAttached(RISEN);
			GROUNDED.remove(mob.getId());
		}
	}

	/** Not a player, and nanites through. */
	public static boolean nanite(final LivingEntity entity) {
		return !(entity instanceof Player) && (entity.entityTags().contains(com.jaymospowers.power.zfighter.ZFighterAndroid.TAG) || swarm(entity));
	}

	/** Swarm folk: a body of the Swarm heritage (Jaymo's Kingdoms' tag), or one given {@link #SWARM_TAG}. */
	public static boolean swarm(final LivingEntity entity) {
		return entity.entityTags().contains(SWARM_HERITAGE_TAG) || entity.entityTags().contains(SWARM_TAG);
	}

	/** A nanite body landing a fall that would hurt {@code damage}: it lands the nanites' way and takes none. */
	public static int landed(final LivingEntity entity, final int damage) {
		if (damage <= 0 || !(entity.level() instanceof ServerLevel level) || entity.isPassenger() || !entity.isAlive()) {
			return damage;
		}
		final double fell = entity.fallDistance;
		if (fell >= KNEE_FALL) {
			final float power = LandingRules.power(fell);
			com.jaymospowers.core.fx.LandingFx.land(entity, power, SuitColors.OWN_LIGHTS);
			level.playSound(null, entity.getX(), entity.getY(), entity.getZ(), NanoSounds.LANDING_SLAM, SoundSource.NEUTRAL,
				0.9F + 0.6F * power, 1.05F - 0.2F * power);
			send(entity, new NanoPayloads.Slam(entity.getId(), power, 0.0F), NanoPayloads.Slam.TYPE);
		} else {
			send(entity, new NanoPayloads.SoftLanding(entity.getId(), LandingRules.softPower(fell)), NanoPayloads.SoftLanding.TYPE);
		}
		return 0;
	}

	private static void send(final LivingEntity entity, final net.minecraft.network.protocol.common.custom.CustomPacketPayload payload,
		final net.minecraft.network.protocol.common.custom.CustomPacketPayload.Type<?> type) {
		for (ServerPlayer watcher : PlayerLookup.tracking(entity)) {
			if (ServerPlayNetworking.canSend(watcher, type)) {
				ServerPlayNetworking.send(watcher, payload);
			}
		}
	}
}

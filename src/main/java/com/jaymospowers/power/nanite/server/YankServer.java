package com.jaymospowers.power.nanite.server;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import com.jaymospowers.power.nanite.NanoSounds;
import com.jaymospowers.power.nanite.NaniteBody;
import com.jaymospowers.power.nanite.Txt;
import com.jaymospowers.power.nanite.form.EnergyRules;
import com.jaymospowers.power.nanite.form.NanoAttachments;
import com.jaymospowers.power.nanite.form.NanoFeatures;
import com.jaymospowers.power.nanite.form.NanoForm;
import com.jaymospowers.power.nanite.form.NanoState;
import com.jaymospowers.power.nanite.form.YankRules;
import com.jaymospowers.power.nanite.net.NanoPayloads;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/**
 * The world's side of the grapple arm on a mob (see {@link YankRules}): it checks the grab (in reach, in plain sight,
 * a mob the arm may take) and tells everyone so they see the arm go out.
 * <p>
 * The arm has hold of the mob from the first click, and your game says a moment later which it is. One click, held:
 * the mob holds you, and you're put on its strand as the grapple arm, the way you'd be on a block's (see GrappleRules).
 * Two: it's pulled to you, quick while it's far and slowing as it gets close, a little up off the ground so it clears bumps
 * on the way, and let go of there; or, with the second click held, it stays in your grip as you turn and walk (that costs a
 * little energy). It's set down gently (no fall damage from the trip), and a hostile mob takes a little damage the whole
 * time the hand has it.
 */
public final class YankServer {
	private YankServer() {
	}

	/** The arm has hold of a mob. */
	private static final class Run {
		final int target;
		final long start;
		int ticks;
		/** A double-click: it's being pulled in, for this long now (ticks). Until your game says, it's just held. */
		boolean pull;
		int pulled;
		/** Is the button still held (then it isn't let go of once it's here)? And has it got here? */
		boolean held = true;
		boolean here;
		/** How fast it's moving the mob (follows the pull smoothly, so it doesn't jerk). */
		Vec3 speed = Vec3.ZERO;
		/** The closest it's been to the spot, and how many ticks since it last got closer (stuck behind something?). */
		double best = Double.MAX_VALUE;
		int stuck;
		/** How many times the hand has hurt the mob (a hostile one: see YankRules.hostile). */
		int squeezes;

		Run(final int target, final long start) {
			this.target = target;
			this.start = start;
		}
	}

	private static final Map<UUID, Run> RUNS = new HashMap<>();

	public static void init() {
		ServerPlayNetworking.registerGlobalReceiver(NanoPayloads.Yank.TYPE, (payload, context) -> start(context.player(), payload.entityId()));
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> RUNS.remove(handler.getPlayer().getUUID()));
	}

	/** It was a double-click: the mob's pulled to you. */
	public static void pull(final ServerPlayer player) {
		final Run run = RUNS.get(player.getUUID());
		if (run != null) {
			run.pull = true;
			run.held = true;
			NanoServer.grappleRefund(player); // (its first click went for the block behind the mob: a double-click pays once)
		}
	}

	/** It was one click, held: the mob holds you, and you're on its strand the way you'd be on a block's. */
	public static void hold(final ServerPlayer player) {
		final Run run = RUNS.get(player.getUUID());
		final Entity target = run == null ? null : player.level().getEntity(run.target);
		if (target == null || !target.isAlive()) {
			return;
		}
		final com.jaymospowers.power.nanite.form.GrappleHold hold = new com.jaymospowers.power.nanite.form.GrappleHold(target.getBoundingBox().getCenter(), target.blockPosition(),
			net.minecraft.core.Direction.UP, run.start, target.getId());
		if (NanoServer.holdMob(player, hold, run.ticks)) {
			RUNS.remove(player.getUUID());
			arm(player, -1, player.level().getGameTime());
		} else {
			end(player, run, target);
		}
	}

	/** You've let go of the button: the hand lets go of the mob (one still on its way to you, once it's here). */
	public static void letGo(final ServerPlayer player) {
		final Run run = RUNS.get(player.getUUID());
		if (run != null && run.pull && !run.here) {
			run.held = false;
		} else if (run != null) {
			end(player, run, player.level().getEntity(run.target));
		}
	}

	/**
	 * Is this player's arm free to grab a mob (the forms the grapple arm works in, but not while it's reeling you in)? In
	 * water too : a squid or a drowned is grabbed and pulled to you like anything else.
	 */
	private static boolean free(final ServerPlayer player, final NanoState state) {
		return state.feature(NanoFeatures.GRAPPLE) && !com.jaymospowers.power.nanite.unbound.Unbound.shaken(player) && !player.isSpectator() && !player.isPassenger() && !player.getAbilities().flying
			&& player.isAlive() && YankRules.from(state.form());
	}

	/** The arm goes out to this mob: checked, paid for, and everyone near sees it. */
	public static void start(final ServerPlayer player, final int entityId) {
		final NanoState state = NanoAttachments.get(player);
		if (!free(player, state)) {
			return;
		}
		final Entity target = player.level().getEntity(entityId);
		if (target == null || !YankRules.holdable(target)) {
			return;
		}
		final double distance = player.getEyePosition().distanceTo(target.getBoundingBox().getCenter());
		if (distance < 2.0 || distance > YankRules.range() + 2.0 || !player.hasLineOfSight(target)) {
			return;
		}
		// one mob at a time: the last one's let go of (free, when a double-click's second click locks on to another than its first)
		final Run before = RUNS.get(player.getUUID());
		if (!(before != null && !before.pull) && !NanoServer.spend(player, EnergyRules.GRAPPLE)) {
			return;
		}
		if (before != null) {
			end(player, before, player.level().getEntity(before.target));
		}
		if (target instanceof com.jaymospowers.power.nanite.nest.Lurker lurker) {
			// grabbed in its sleep, a Lurker wakes (it would have stayed rooted to its block)
			lurker.wakeUp(player);
		}
		final long now = player.level().getGameTime();
		final Run run = new Run(entityId, now);
		run.speed = target.getDeltaMovement();
		RUNS.put(player.getUUID(), run);
		arm(player, entityId, now);
		sound(player, player.position(), NanoSounds.GRAPPLE_SHOOT, 0.8F);
		NaniteBody.event("{} grabbed a {} with the grapple arm", player.getName().getString(), target.getType().getDescription().getString());
	}

	/** Every tick, for every player: the hand keeps hold of its mob, and pulls it in if that's what you're doing (or lets go). */
	public static void tick(final ServerPlayer player) {
		final Run run = RUNS.get(player.getUUID());
		if (run == null) {
			return;
		}
		run.ticks++;
		final Entity target = player.level().getEntity(run.target);
		if (target == null || !free(player, NanoAttachments.get(player)) || !YankRules.holdable(target)
			|| player.distanceTo(target) > YankRules.range() + 8.0) {
			end(player, run, target);
			return;
		}
		final int shoot = com.jaymospowers.power.nanite.form.GrappleRules.shoot(player);
		if (run.ticks < shoot) {
			return; // the arm is still on its way out
		}
		if (run.ticks == shoot) {
			// the hand grabs hold: a clank where it grabbed
			sound(player, target.getBoundingBox().getCenter(), NanoSounds.GRAPPLE_LATCH, 0.9F);
		}
		if (!run.pull) {
			if (run.ticks > YankRules.UNDECIDED) {
				run.pull = true;
				run.held = false;
			}
			return;
		}
		if (!YankRules.grabbable(target, player)) {
			player.sendOverlayMessage(Txt.t("nano_server.cant_pull", "Can't pull that one: hold right-click to go to it"));
			end(player, run, target);
			return;
		}
		if (YankRules.squeezes(run.pulled) && target instanceof LivingEntity living && YankRules.hostile(target, player)) {
			// the hand squeezes: a hostile mob takes a little damage the whole time it's held (no knockback: the hand has it)
			final Vec3 motion = living.getDeltaMovement();
			if (living.hurtServer(player.level(), com.jaymospowers.power.nanite.NanoDamage.of(player.level(), com.jaymospowers.power.nanite.NanoDamage.GRAPPLE_SQUEEZE, null, player), YankRules.SQUEEZE_DAMAGE)) {
				run.squeezes++;
				living.setDeltaMovement(motion);
			}
			if (!living.isAlive()) {
				end(player, run, living);
				return;
			}
		}
		run.pulled++;
		final double give = YankRules.give(target);
		if (give < 0.05) {
			// too big or too heavy to move: the hand holds on for a moment, then lets go
			if (run.pulled > YankRules.TUG) {
				player.sendOverlayMessage(Txt.t("nano_server.too_heavy2", "Too heavy to pull: hold right-click to go to it"));
				end(player, run, target);
			}
			return;
		}
		final Vec3 to = YankRules.spot(player).subtract(target.position());
		final double distance = to.length();
		run.here |= distance < YankRules.ARRIVE;
		if (!run.held) {
			if (run.here) {
				end(player, run, target);
				return;
			}
			if (distance < run.best - 0.05) {
				run.best = distance;
				run.stuck = 0;
			} else if (++run.stuck > YankRules.STUCK) {
				end(player, run, target); // something's in the way
				return;
			}
		} else if (run.here && !NanoServer.drain(player, com.jaymospowers.power.nanite.form.GrappleRules.REEL_COST)) {
			// keeping it in your grip costs a little energy as it goes (fair play), and out of it, it's let go
			player.sendOverlayMessage(Txt.t("energy.out", "Out of energy"));
			end(player, run, target);
			return;
		}
		// quick while it's far, slowing for the last few blocks; a little lift while it's still out there clears bumps
		final double most = YankRules.REEL * com.jaymospowers.power.nanite.form.GrappleRules.faster(player);
		final double speed = Math.min(most, run.here ? distance * 0.35 : 0.12 + distance * 0.18) * give;
		Vec3 want = distance < 1.0E-3 ? Vec3.ZERO : to.scale(speed / distance);
		if (distance > 2.5) {
			want = want.add(0.0, 0.1 * give, 0.0);
		}
		run.speed = run.speed.add(want.subtract(run.speed).scale(0.5));
		target.setDeltaMovement(run.speed);
		target.syncVelocity = true; // (sent to whoever it is too: a player moves themselves)
		target.resetFallDistance();
	}

	/** The arm lets go (you did, it's here, it's stuck, or you can't hold it any more). */
	private static void end(final ServerPlayer player, final Run run, final Entity target) {
		RUNS.remove(player.getUUID());
		if (target != null && target.isAlive()) {
			// set down gently where it is (most of its speed gone, nothing left over to fall from)
			if (run.pulled > 0) {
				target.setDeltaMovement(target.getDeltaMovement().scale(run.here ? 0.15 : 0.4));
				target.syncVelocity = true;
				target.resetFallDistance();
			}
		}
		arm(player, -1, player.level().getGameTime());
		if (run.ticks > YankRules.SHOOT && player.isAlive()) {
			sound(player, player.position(), NanoSounds.GRAPPLE_RELEASE, 0.7F);
		}
	}

	/** Tells everyone near (and the player) what the arm has hold of now, so they see it go out and pull. */
	private static void arm(final ServerPlayer player, final int entityId, final long start) {
		final NanoPayloads.YankArm arm = new NanoPayloads.YankArm(player.getId(), entityId, start);
		final Set<ServerPlayer> watchers = new HashSet<>(PlayerLookup.tracking(player));
		watchers.add(player);
		for (ServerPlayer watcher : watchers) {
			if (ServerPlayNetworking.canSend(watcher, NanoPayloads.YankArm.TYPE)) {
				ServerPlayNetworking.send(watcher, arm);
			}
		}
	}

	private static void sound(final ServerPlayer player, final Vec3 at, final SoundEvent sound, final float volume) {
		player.level().playSound(null, at.x, at.y, at.z, sound, SoundSource.PLAYERS, volume, 0.95F + player.getRandom().nextFloat() * 0.1F);
	}

	/** Has this player's arm got hold of a mob right now, to pull it in (or not known yet: see Run) (tests)? This one? */
	public static boolean pulling(final ServerPlayer player) {
		return RUNS.containsKey(player.getUUID());
	}

	public static boolean pulls(final ServerPlayer player, final Entity mob) {
		final Run run = RUNS.get(player.getUUID());
		return run != null && mob != null && run.target == mob.getId();
	}

	/** How many times the hand has hurt the mob it's holding now (tests), or -1 if it isn't holding one. */
	public static int squeezes(final ServerPlayer player) {
		final Run run = RUNS.get(player.getUUID());
		return run == null ? -1 : run.squeezes;
	}
}

package com.jaymospowers.power.nanite.form;

import com.jaymospowers.combat.Guard;
import com.jaymospowers.power.arsenal.entity.RiftBlade;
import com.jaymospowers.power.nanite.gadget.NaniteArrow;
import com.jaymospowers.power.nanite.gadget.TrackerArrow;
import com.jaymospowers.power.nanite.mixin.AbstractArrowAccessor;
import com.jaymospowers.power.nanite.server.ArrowServer;
import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.monster.skeleton.Stray;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ItemSupplier;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.entity.projectile.arrow.ThrownTrident;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Arrows slip through a nanite body the way the body slips through bars (see SlipRules; Andy's pick s2, from Nanotech Body):
 * the cubes open a hole as it reaches you, it flies on through at full speed and out the other side, and the hole closes up
 * behind it. It's the same knack, so it takes the same shapes, and cold stops it like the rest (see ChillRules). It only
 * works out of the suit: the suit's plates stop arrows as armour does, and are worth wearing for it. Each arrow costs a
 * little energy; out of energy, arrows hit you again. A shield or a weapon held up at the arrow takes it instead.
 *
 * Not everything shot at you is an arrow you can let through: a trident or a thrown weapon is too big, a Nanite Arrow or a
 * Tracker Arrow is nanites too (it catches hold), and a Stray's arrow is cold (it chills you, and hits).
 */
public final class ArrowRules {
	private ArrowRules() {
	}

	/** Energy each arrow takes to let through (where powers cost energy). */
	public static final float COST = 4.0F;

	/** Could this arrow slip through this player right now (energy aside)? */
	public static boolean slipsThrough(final Player player, final AbstractArrow arrow) {
		if (player.isSpectator() || player.isPassenger() || arrow instanceof ThrownTrident || arrow instanceof ItemSupplier || arrow instanceof RiftBlade
			|| arrow instanceof TrackerArrow || arrow instanceof NaniteArrow || strays(arrow)) {
			return false;
		}
		final NanoState state = NanoAttachments.get(player);
		return state.feature(NanoFeatures.ARROWS) && !state.suited() && SlipRules.slipForm(state.form()) && !caught(player, arrow);
	}

	/** In a player's own game: show an arrow slipping through someone (the hole in their cubes; set by the game's own side). */
	public static volatile Parted clientParted = (player, arrow, at) -> {
	};

	@FunctionalInterface
	public interface Parted {
		void parted(Player player, AbstractArrow arrow, Vec3 at);
	}

	/**
	 * This arrow, about to reach this player here: does it slip through instead (on the world's side, paid for)? If so it
	 * flies on as if they weren't there, and never hits them after.
	 */
	public static boolean passes(final AbstractArrow arrow, final Player player, final Vec3 at) {
		final boolean through;
		if (player instanceof ServerPlayer serverPlayer) {
			through = ArrowServer.through(serverPlayer, arrow, at);
		} else {
			through = arrow.level().isClientSide() && clientThinksThrough(player, arrow);
			if (through) {
				clientParted.parted(player, arrow, at);
			}
		}
		if (through) {
			final AbstractArrowAccessor access = (AbstractArrowAccessor) arrow;
			if (access.nanotech$ignored() == null) {
				access.nanotech$setIgnored(new IntOpenHashSet(2));
			}
			access.nanotech$ignored().add(player.getId());
		}
		return through;
	}

	/** In a player's own game (it flies on smoothly there too): your own energy counts; someone else's, the world decides. */
	private static boolean clientThinksThrough(final Player player, final AbstractArrow arrow) {
		if (!FormRules.clientHasPowers.getAsBoolean() || !slipsThrough(player, arrow)) {
			return false;
		}
		return !player.isLocalPlayer() || !EnergyRules.fair(player) || NanoAttachments.energy(player) >= COST - 1.0E-3F;
	}

	/** An arrow shot by a Stray (its arrows are cold)? */
	public static boolean strays(final @Nullable Entity shot) {
		return shot instanceof AbstractArrow arrow && arrow.getOwner() instanceof Stray;
	}

	/** Caught on a shield or a weapon held up toward it? */
	public static boolean caught(final Player player, final Projectile projectile) {
		if (!Guard.raised(player)) {
			return false;
		}
		// (from where it comes: it may already be at you)
		final Vec3 from = projectile.getDeltaMovement().multiply(-1.0, 0.0, -1.0);
		final Vec3 look = player.getViewVector(1.0F).multiply(1.0, 0.0, 1.0);
		return from.dot(look) > 0.0;
	}
}

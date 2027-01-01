package com.jaymoskingdoms;

import com.jaymoskingdoms.player.skills.ClassPerks;
import com.jaymoskingdoms.player.skills.Classes.PlayerClass;
import com.jaymoskingdoms.fight.tactics.BreakOff;
import com.jaymoskingdoms.fight.tactics.Callouts;
import com.jaymoskingdoms.fight.tactics.Comrades;
import com.jaymoskingdoms.player.skills.Classes;
import com.jaymoskingdoms.player.skills.Paths;
import com.jaymoskingdoms.player.skills.WarExtras;
import com.jaymoskingdoms.player.skills.Workshop;
import java.lang.reflect.Method;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The rules every TaCZ gun shares (Andy, 2026-12-18: every medieval gun on TaCZ, "so that it is consistent").
 * <ul>
 * <li><b>Reloads</b>: as a reload starts, the gun is told how many times as fast it goes ({@link Workshop#gunPace}: a
 * Marksman's reload and practice, the Ranger's harness, slower for someone short of what the gun asks), and Jaymo's Powers
 * runs it at that pace (its TaczReloadPace). Speed Load's reload, and a reload a weapon art does at once, go
 * {@link #RUSH} times as fast, the gun spun in the hand.</li>
 * <li><b>A wet pan</b>: one of our flintlocks fired in rain, standing in water or soaked through misfires one time in
 * {@link #WET_MISFIRE} (the pan flashes, the charge stays in); under water it never fires. A Marksman's Dry Powder takes in
 * the wet, not under water. Guards' muskets fail the same ({@link Muskets}).</li>
 * <li><b>The fire cannon</b>: its lance or blast is {@link FireCannon}'s, fired on TaCZ's shot.</li>
 * <li><b>The tuning key</b> (Andy's gun jam picks, 2026-12-18): a body whose guns Powers' tuning key jammed ({@link GunJams})
 * can't fire any TaCZ gun either till it wears off; each try clicks and puffs.</li>
 * <li><b>Clearing a jam</b> (the TaCZ Overhaul port's jams): a Marksman's quick hands clear it faster, a Gunslinger's
 * faster still ({@link #clearPace}).</li>
 * </ul>
 * Marksman perks for TaCZ guns are the Workshop's own ({@code #jaymoskingdoms:guns} takes in every TaCZ gun).
 */
public final class TaczPerks {
	/** A wet flintlock misfires one time in this many. */
	static final int WET_MISFIRE = 3;
	/** How many times as fast a rushed reload goes (Speed Load; a three-second reload in a quarter of a second). */
	static final double RUSH = 12.0;

	/** Players whose next TaCZ reload is rushed (a weapon art's at-once reload). */
	private static final Set<UUID> RUSHED = new HashSet<>();

	private TaczPerks() {
	}

	static void register() {
		if (!TaczGuns.LOADED) {
			return;
		}
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> RUSHED.clear());
		TaczGuns.listen("com.tacz.guns.api.event.common.GunReloadEvent", TaczPerks::reloading);
		TaczGuns.listen("com.tacz.guns.api.event.common.GunFireEvent", TaczPerks::firing);
		paceJams();
	}

	/**
	 * Tells the TaCZ Overhaul port's jams ({@code vn.taczdof.limb.Jams}) how fast each player clears one ({@code PACE}), and
	 * hears of each clear starting ({@code ON_CLEAR}: {@link #clearing}).
	 */
	private static void paceJams() {
		try {
			Class<?> jams = Class.forName("vn.taczdof.limb.Jams");
			jams.getField("PACE").set(null,
				(java.util.function.ToDoubleFunction<net.minecraft.world.entity.player.Player>) p -> p instanceof ServerPlayer sp ? clearPace(sp) : 1.0);
			jams.getField("ON_CLEAR").set(null,
				(java.util.function.BiConsumer<net.minecraft.world.entity.LivingEntity, Integer>) TaczPerks::clearing);
		} catch (ReflectiveOperationException | LinkageError | ClassCastException e) {
			// no Overhaul port (or an older one): no jams to clear, or none heard of
		}
	}

	/**
	 * (Andy's gun jam picks, 2026-12-18) {@code who} has started clearing a jammed gun, {@code ticks} long: they call
	 * "Jammed!" (a speech bubble, an NPC in its own voice), and friends near them step up to cover them till it's cleared
	 * ({@link BreakOff#coverJam}).
	 */
	static void clearing(net.minecraft.world.entity.LivingEntity who, int ticks) {
		if (!(who.level() instanceof net.minecraft.server.level.ServerLevel level)) {
			return;
		}
		if (who instanceof net.minecraft.world.entity.Mob mob) {
			Callouts.say(mob, "jammed", Comrades.target(mob), true);
		} else {
			Speech.say(level, who, net.minecraft.network.chat.Component.translatable("comrades.jaymoskingdoms.jammed.player"), Speech.WHITE, JAM_CALL_RANGE);
		}
		BreakOff.coverJam(level, who, ticks);
	}

	/**
	 * How many times as fast {@code player} clears a jammed gun: a Marksman by the class's quicker reload, a Gunslinger by
	 * its quicker loading on top.
	 */
	static double clearPace(ServerPlayer player) {
		double pace = Classes.is(player, PlayerClass.MARKSMAN) ? 1.0 / (1.0 - ClassPerks.MARKSMAN_RELOAD) : 1.0;
		float gunslinger = Paths.strength(player, PlayerClass.MARKSMAN, "gunslinger");
		return pace / Math.max(0.2, 1.0 - Paths.GUNSLINGER_LOAD * gunslinger);
	}

	/** How far a "Jammed!" call carries (blocks). */
	static final double JAM_CALL_RANGE = 24.0;

	private static @Nullable Method reloadEntity, reloadGun, reloadSide, fireShooter, fireGun, fireSide, fireCancel;

	/** A reload is starting, on the server: the gun is told its pace. */
	private static void reloading(Object event) {
		try {
			if (reloadEntity == null) {
				Class<?> type = event.getClass();
				reloadEntity = type.getMethod("getEntity");
				reloadGun = type.getMethod("getGunItemStack");
				reloadSide = type.getMethod("getLogicalSide");
			}
			if (!"SERVER".equals(String.valueOf(reloadSide.invoke(event))) || !(reloadEntity.invoke(event) instanceof ServerPlayer player)
				|| !(reloadGun.invoke(event) instanceof ItemStack gun)) {
				return;
			}
			double pace = Workshop.gunPace(player, gun);
			if (RUSHED.remove(player.getUUID())) {
				pace = RUSH;
			} else if (Workshop.primed(player)) {
				// (class trees) Speed Load: this reload is done at once, with a spin of the gun
				Workshop.spin(player);
				pace = RUSH;
			}
			TaczGuns.setPace(gun, pace);
		} catch (ReflectiveOperationException e) {
			JaymosKingdoms.LOGGER.warn("Couldn't read TaCZ's reload: {}", e.toString());
		}
	}

	/** A shot is going, on the server: a wet flintlock may flash in the pan instead (TaCZ is told to call it off). */
	private static void firing(Object event) {
		try {
			if (fireShooter == null) {
				Class<?> type = event.getClass();
				fireShooter = type.getMethod("getShooter");
				fireGun = type.getMethod("getGunItemStack");
				fireSide = type.getMethod("getLogicalSide");
				fireCancel = type.getMethod("setCanceled", boolean.class);
			}
			if (!"SERVER".equals(String.valueOf(fireSide.invoke(event))) || !(fireShooter.invoke(event) instanceof LivingEntity shooter)
				|| !(shooter.level() instanceof ServerLevel level) || !(fireGun.invoke(event) instanceof ItemStack gun)) {
				return;
			}
			if (GunJams.jammed(shooter)) {
				// (gun jam picks) the tuning key's jam holds every gun, TaCZ's too
				fireCancel.invoke(event, true);
				GunJams.misfire(level, shooter);
			} else if (TaczGuns.flintlock(gun) && wetMisfire(shooter)) {
				fireCancel.invoke(event, true);
				flash(level, shooter);
			} else if (TaczGuns.is(gun, FireCannon.TACZ) && shooter instanceof net.minecraft.world.entity.player.Player player) {
				// the fire cannon's lance or blast is Kingdoms' own, TaCZ's round only a puff
				FireCannon.taczFired(level, player, gun);
			}
		} catch (ReflectiveOperationException e) {
			JaymosKingdoms.LOGGER.warn("Couldn't read TaCZ's shot: {}", e.toString());
		}
	}

	/** Whether {@code shooter}'s flintlock misfires for the wet now: under water always, wet one time in {@link #WET_MISFIRE}. */
	static boolean wetMisfire(LivingEntity shooter) {
		if (shooter.isUnderWater()) {
			return true;
		}
		if (WarExtras.dryPowder(shooter)) {
			return false;
		}
		boolean wet = shooter.isInWaterOrRain() || PowersCompat.soaked(shooter);
		return wet && shooter.getRandom().nextInt(WET_MISFIRE) == 0;
	}

	/** A flash in the pan: a puff at the lock, the hiss, and (to a player) why. */
	static void flash(ServerLevel level, LivingEntity shooter) {
		Vec3 at = shooter.getEyePosition().add(shooter.getLookAngle().scale(0.5)).add(0.0, -0.25, 0.0);
		level.sendParticles(ParticleTypes.SMOKE, at.x, at.y, at.z, 6, 0.05, 0.05, 0.05, 0.01);
		level.sendParticles(ParticleTypes.SMALL_FLAME, at.x, at.y, at.z, 1, 0.02, 0.02, 0.02, 0.0);
		level.playSound(null, shooter.getX(), shooter.getY(), shooter.getZ(), SoundEvents.FIRE_EXTINGUISH, SoundSource.PLAYERS, 0.6F, 1.5F);
		if (shooter instanceof ServerPlayer player) {
			player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.flintlock.wet"));
		}
	}

	/**
	 * {@code player}'s TaCZ gun reloaded at once (a weapon art's): its reload started {@link #RUSH} times as fast, rounds
	 * taken from the pack as TaCZ takes them. False if it can't be.
	 */
	public static boolean rushReload(ServerPlayer player, ItemStack gun) {
		RUSHED.add(player.getUUID());
		if (TaczGuns.reload(player, gun)) {
			return true;
		}
		RUSHED.remove(player.getUUID());
		return false;
	}
}

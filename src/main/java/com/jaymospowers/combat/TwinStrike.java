package com.jaymospowers.combat;

import com.jaymospowers.core.Powers;
import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.mortal.AirCombo;
import com.jaymospowers.power.arsenal.ArsenalPower;
import com.jaymospowers.power.darktide.DarktidePower;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/**
 * The twin strike (stylish combat, Andy's pick {@code twin-strike}): "Two allies on the same foe: when one launches it,
 * the other's blow within a moment is a team blow, and both fill their meters. Works for any pair, with a special finisher
 * when it's Darktide and Arsenal: the ink step drops the foe into an open rift and the rift spits it back."
 * <ul>
 * <li>A foe thrown up by one player's launcher ({@link AirCombo#onLaunch}) and struck by an ally's blow within
 * {@link #WINDOW} ticks: that blow lands {@link #TEAM} times harder, and both fill their Flourish meter by
 * {@link #METER}.</li>
 * <li>When one of the two is Darktide and the other Arsenal, the foe drops into a rift opened under it, in a splash of ink,
 * and is spat back out {@link #SPIT_UP} blocks above; the blow lands {@link #PAIR} times harder instead.</li>
 * </ul>
 * Allies: a team, a Kingdoms party, or the same side ({@code TeamTime}).
 */
public final class TwinStrike {
	// ===== the knobs ================================================================================================
	public static final int WINDOW = 30, METER = 40;
	public static final float TEAM = 1.5F, PAIR = 2.0F;
	public static final double SPIT_UP = 5.0;
	// ================================================================================================================

	private record Launch(UUID by, long at) {
	}

	private static final Map<LivingEntity, Launch> LAUNCHES = new WeakHashMap<>();
	/** Foes to drop through a rift next tick (the pair's finisher). */
	private static final List<LivingEntity> SPIT = new ArrayList<>();

	private TwinStrike() {
	}

	public static void init() {
		AirCombo.onLaunch = (player, target) -> LAUNCHES.put(target, new Launch(player.getUUID(), player.level().getGameTime()));
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (SPIT.isEmpty()) {
				return;
			}
			for (LivingEntity foe : new ArrayList<>(SPIT)) {
				spit(foe);
			}
			SPIT.clear();
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			LAUNCHES.clear();
			SPIT.clear();
		});
	}

	/** (the damage hook, {@code GuardRiposteMixin}) An ally's blow on a foe just launched lands harder. */
	public static float modify(LivingEntity target, DamageSource source, float damage) {
		if (!source.is(DamageTypes.PLAYER_ATTACK) || !(source.getDirectEntity() instanceof ServerPlayer by) || !(target.level() instanceof ServerLevel level)) {
			return damage;
		}
		Launch launch = LAUNCHES.get(target);
		if (launch == null || launch.by().equals(by.getUUID()) || level.getGameTime() - launch.at() > WINDOW) {
			return damage;
		}
		ServerPlayer launcher = level.getServer().getPlayerList().getPlayer(launch.by());
		if (launcher == null || !allied(launcher, by)) {
			return damage;
		}
		LAUNCHES.remove(target);
		Flourish.add(launcher, METER);
		Flourish.add(by, METER);
		boolean pair = pair(launcher, by);
		Vec3 at = target.getBoundingBox().getCenter();
		ClashFx.sparks(level, at, null, ClashFx.PARRY_SPARKS, 1.0F);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.PLAYER_ATTACK_CRIT, SoundSource.PLAYERS, 1.2F, 0.8F);
		for (ServerPlayer p : new ServerPlayer[] {launcher, by}) {
			p.sendOverlayMessage(Component.translatable(pair ? "message.jaymospowers.twin_strike.pair" : "message.jaymospowers.twin_strike")
				.withStyle(ChatFormatting.GOLD));
		}
		if (pair && !SPIT.contains(target)) {
			SPIT.add(target);
		}
		return damage * (pair ? PAIR : TEAM);
	}

	/** Two players on the same side. */
	static boolean allied(ServerPlayer a, ServerPlayer b) {
		return a.isAlliedTo(b) || com.jaymospowers.core.TeamTime.allied(a, b);
	}

	/** One Darktide and one Arsenal. */
	private static boolean pair(ServerPlayer a, ServerPlayer b) {
		boolean darkA = Powers.has(a, DarktidePower.INSTANCE), darkB = Powers.has(b, DarktidePower.INSTANCE);
		boolean arsA = Powers.has(a, ArsenalPower.INSTANCE), arsB = Powers.has(b, ArsenalPower.INSTANCE);
		return darkA && arsB || darkB && arsA;
	}

	/** The pair's finisher: the foe drops into a rift in a splash of ink and is spat back out above. */
	private static void spit(LivingEntity foe) {
		if (!foe.isAlive() || !(foe.level() instanceof ServerLevel level)) {
			return;
		}
		Vec3 from = foe.position();
		level.sendParticles(MagicFx.VOID, from.x, from.y + 0.2, from.z, 40, 0.5, 0.1, 0.5, 0.05);
		level.sendParticles(net.minecraft.core.particles.ParticleTypes.SQUID_INK, from.x, from.y + 0.3, from.z, 24, 0.5, 0.2, 0.5, 0.05);
		Vec3 to = from;
		for (double up = SPIT_UP; up >= 1.0; up -= 1.0) {
			Vec3 spot = from.add(0.0, up, 0.0);
			if (level.noCollision(foe, foe.getBoundingBox().move(spot.subtract(from)))) {
				to = spot;
				break;
			}
		}
		foe.teleportTo(to.x, to.y, to.z);
		foe.setDeltaMovement(0.0, 0.3, 0.0);
		foe.syncVelocity = true;
		foe.resetFallDistance();
		level.sendParticles(MagicFx.VOID, to.x, to.y + foe.getBbHeight() * 0.5, to.z, 40, 0.5, 0.5, 0.5, 0.08);
		level.playSound(null, from.x, from.y, from.z, SoundEvents.PLAYER_SPLASH, SoundSource.PLAYERS, 0.8F, 0.6F);
		level.playSound(null, to.x, to.y, to.z, SoundEvents.ENDERMAN_TELEPORT, SoundSource.PLAYERS, 0.9F, 0.6F);
	}
}

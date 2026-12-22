package com.jaymospowers.power.nanite.server;

import com.jaymospowers.power.nanite.NaniteBody;
import com.jaymospowers.power.nanite.Txt;
import com.jaymospowers.power.nanite.form.EnergyRules;
import com.jaymospowers.power.nanite.form.FormRules;
import com.jaymospowers.power.nanite.form.Friendly;
import com.jaymospowers.power.nanite.form.SuitEnchants;
import com.jaymospowers.power.nanite.mixin.FireworkLifetimeAccessor;
import com.jaymospowers.power.nanite.net.NanoPayloads;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Set;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.FireworkRocketEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * An elytra inside your nanites (see FormRules.elytraInside): the glider flies the way an elytra does (fast, keeping its
 * speed in a dive), the elytra wearing as it would worn (the nanites' Unbreaking counts too); and a press of sprint in the
 * air is a boost: a push like a firework rocket's, and behind you, a moment later, a burst that hurts what's near it (never
 * you, your pets, townsfolk, or players you can't hurt). The burst is a digital firework: a stream of your cubes bursting
 * into a picture (see FireworkLook).
 */
public final class ElytraServer {
	private ElytraServer() {
	}

	/** How long the boost pushes (a one-gunpowder rocket's flight, ticks). */
	public static final int BOOST_TICKS = 25;
	/** The burst: how far behind where you boosted, how soon after, how far it reaches, and how hard it hits at its middle. */
	public static final double BURST_BEHIND = 5.0;
	public static final int BURST_AFTER = 10;
	public static final double BURST_REACH = 3.5;
	public static final float BURST_DAMAGE = 6.0F;

	private record Burst(ServerLevel level, ServerPlayer owner, FireworkRocketEntity rocket, Vec3 at, long when) {
	}

	private static final List<Burst> BURSTS = new ArrayList<>();

	/** A press of sprint while gliding with an elytra inside. */
	public static void boost(final ServerPlayer player) {
		if (!FormRules.elytraBoostable(player)) {
			return;
		}
		if (!NanoServer.spend(player, EnergyRules.ELYTRA_BOOST)) {
			return;
		}
		final ServerLevel level = player.level();
		// the push: an empty rocket on you (nothing to see of it; it pushes the way a rocket does, here and on your screen)
		final FireworkRocketEntity rocket = new FireworkRocketEntity(level, ItemStack.EMPTY, player);
		((FireworkLifetimeAccessor) rocket).nanotech$setLifetime(BOOST_TICKS);
		level.addFreshEntity(rocket);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.FIREWORK_ROCKET_LAUNCH, SoundSource.PLAYERS, 1.0F, 1.1F);
		// the burst, behind where you were
		final Vec3 heading = player.getDeltaMovement().lengthSqr() > 1.0E-4 ? player.getDeltaMovement().normalize() : player.getLookAngle();
		final Vec3 from = player.position().add(0.0, player.getBbHeight() * 0.5, 0.0);
		final Vec3 at = from.subtract(heading.scale(BURST_BEHIND));
		BURSTS.add(new Burst(level, player, rocket, at, level.getGameTime() + BURST_AFTER));
		// what everyone sees: a stream of your cubes shooting out behind, bursting into a picture (FireworkLook)
		final NanoPayloads.Firework show = new NanoPayloads.Firework(player.getId(), from, at, BURST_AFTER);
		final Set<ServerPlayer> watchers = new HashSet<>(PlayerLookup.tracking(player));
		watchers.add(player);
		for (ServerPlayer watcher : watchers) {
			if (ServerPlayNetworking.canSend(watcher, NanoPayloads.Firework.TYPE)) {
				ServerPlayNetworking.send(watcher, show);
			}
		}
		NaniteBody.event("[nanotech] {} boosted with the elytra inside", player.getName().getString());
	}

	/** Every tick: bursts that are due. */
	public static void tick(final MinecraftServer server) {
		for (Iterator<Burst> it = BURSTS.iterator(); it.hasNext(); ) {
			final Burst burst = it.next();
			if (burst.level().getGameTime() >= burst.when()) {
				it.remove();
				burst(burst);
			}
		}
	}

	private static void burst(final Burst burst) {
		final ServerLevel level = burst.level();
		final Vec3 at = burst.at();
		// (the picture itself is the booster's cubes, drawn by everyone's game: FireworkLook)
		level.sendParticles(ParticleTypes.END_ROD, at.x, at.y, at.z, 12, 0.3, 0.3, 0.3, 0.08);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.FIREWORK_ROCKET_BLAST, SoundSource.PLAYERS, 2.5F, 1.0F);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.FIREWORK_ROCKET_TWINKLE, SoundSource.PLAYERS, 1.5F, 1.2F);
		final ServerPlayer owner = burst.owner();
		for (LivingEntity near : level.getEntitiesOfClass(LivingEntity.class, new AABB(at, at).inflate(BURST_REACH))) {
			if (near == owner || !near.isAlive() || near instanceof OwnableEntity pet && pet.getOwner() == owner
				|| near instanceof Player other && !owner.canHarmPlayer(other) || Friendly.spared(near, owner)) {
				continue;
			}
			final double distance = near.getBoundingBox().distanceToSqr(at);
			if (distance > BURST_REACH * BURST_REACH) {
				continue;
			}
			final float share = (float) (1.0 - Math.sqrt(distance) / BURST_REACH);
			near.hurtServer(level, level.damageSources().fireworks(burst.rocket(), owner), BURST_DAMAGE * (0.4F + 0.6F * share));
		}
	}

	/**
	 * Every tick while gliding on the elytra inside: it wears a point a second, as one worn does (spared now and then by
	 * the nanites' Unbreaking), never its last.
	 */
	public static void wear(final ServerPlayer player) {
		final ItemStack elytra = FormRules.elytraInside(player);
		if (elytra.isEmpty() || (player.getFallFlyingTicks() + 1) % 20 != 0 || player.hasInfiniteMaterials()) {
			return;
		}
		if (!SuitEnchants.spares(player, player.getRandom(), elytra)) {
			elytra.hurtAndBreak(1, player, EquipmentSlot.CHEST);
			InsideServer.touched(player);
			if (FormRules.elytraInside(player).isEmpty()) {
				player.sendOverlayMessage(Txt.t("inside.elytra_worn_out", "The elytra inside you is worn out: mend it to fly on it again"));
			}
		}
	}

	/** Gone (logged out): bursts on the way stay, but nobody's left to own them. */
	public static void forget(final ServerPlayer player) {
		BURSTS.removeIf(burst -> burst.owner() == player);
	}
}

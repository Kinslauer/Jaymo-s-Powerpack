package com.jaymospowers.rig;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.fx.MagicFx;
import com.mojang.serialization.Codec;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.Vec3;

/**
 * The hex guard (Black Panther port, row A13): the plain Arms (no Octo Core) throw up a six-sided lattice of light, switched
 * on from the Rig menu. While it's up, every shot that isn't the wearer's and comes within {@link #REACH} blocks heading
 * their way is turned back at whoever sent it ({@link RigOcto#reflect}, the Octo Core's pinwheel's own), for
 * {@link #SHOT_COST} charge a shot, and the guard itself draws {@link #UPKEEP} every {@link #UPKEEP_EVERY} ticks. Out of
 * charge, it drops.
 */
public final class RigHex {
	/** The guard is up (synced to everyone, so its glow can be drawn). */
	public static final AttachmentType<Boolean> UP = AttachmentRegistry.create(JaymosPowers.id("rig_hex_guard"),
		builder -> builder.persistent(Codec.BOOL).syncWith(ByteBufCodecs.BOOL, AttachmentSyncPredicate.all()));

	/** How near a shot is caught (blocks); the charge each shot turned costs; the guard's own draw. */
	static final double REACH = 2.6;
	static final int SHOT_COST = 12, UPKEEP = 1, UPKEEP_EVERY = 20;
	/** How often the lattice shows while it's up (ticks), and its colour. */
	static final int SHIMMER_EVERY = 30;
	static final int COLOR = 0x5FE6FF;
	/** How straight at the wearer a shot must be headed to be caught (cosine). */
	static final double HEADED = 0.3;

	private RigHex() {
	}

	public static boolean up(Player player) {
		return Boolean.TRUE.equals(player.getAttached(UP));
	}

	/** Whether {@code player} has the plain Arms on and a Core to feed them. */
	public static boolean can(Player player) {
		return Rig.wears(player, Rig.Piece.ARMS) && !Rig.core(player).isEmpty() && !RigOcto.wears(player);
	}

	/** The menu's Hex Guard: up or down. */
	static void toggle(ServerPlayer player) {
		if (!can(player)) {
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.rig.hex_needs"));
			return;
		}
		boolean on = !up(player);
		if (on) {
			player.setAttached(UP, true);
			shimmer(player);
		} else {
			player.removeAttached(UP);
		}
		player.level().playSound(null, player.getX(), player.getY() + 1.0, player.getZ(), on ? SoundEvents.BEACON_ACTIVATE : SoundEvents.BEACON_DEACTIVATE,
			SoundSource.PLAYERS, 0.5F, 1.9F);
	}

	/** Every tick, for everyone. */
	static void tick(ServerPlayer player) {
		if (!up(player)) {
			return;
		}
		if (!can(player) || player.isSpectator()) {
			player.removeAttached(UP);
			return;
		}
		if (player.tickCount % UPKEEP_EVERY == 0 && !Rig.spend(player, UPKEEP)) {
			drop(player);
			return;
		}
		if (player.tickCount % SHIMMER_EVERY == 0) {
			shimmer(player);
		}
		ServerLevel level = player.level();
		Vec3 body = player.getBoundingBox().getCenter();
		for (Projectile p : level.getEntitiesOfClass(Projectile.class, player.getBoundingBox().inflate(REACH),
			p -> p.isAlive() && p.getOwner() != player && headed(p, body))) {
			if (!Rig.spend(player, SHOT_COST)) {
				drop(player);
				return;
			}
			Entity shooter = p.getOwner();
			Vec3 at = p.position();
			RigOcto.reflect(player, p);
			MagicFx.sigil(level, at, shooter == null ? null : shooter.position().subtract(at), 0.6F, RigFinish.fx(player, COLOR), 8);
		}
	}

	/** Whether {@code p} is coming at {@code body}. */
	private static boolean headed(Projectile p, Vec3 body) {
		Vec3 v = p.getDeltaMovement();
		Vec3 to = body.subtract(p.position());
		return v.lengthSqr() > 1.0E-4 && to.lengthSqr() > 1.0E-4 && v.normalize().dot(to.normalize()) >= HEADED;
	}

	/** The lattice shows for a moment round the wearer. */
	private static void shimmer(ServerPlayer player) {
		MagicFx.ring(player.level(), player.position().add(0.0, 1.0, 0.0), null, 0.9F, RigFinish.fx(player, COLOR), 10);
	}

	/** Out of charge: the guard drops. */
	private static void drop(ServerPlayer player) {
		player.removeAttached(UP);
		RigMind.empty(player);
		player.level().playSound(null, player.getX(), player.getY() + 1.0, player.getZ(), SoundEvents.BEACON_DEACTIVATE, SoundSource.PLAYERS, 0.5F, 1.4F);
	}
}

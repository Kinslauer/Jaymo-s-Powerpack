package com.jaymospowers.power.zfighter.farwatch.hold;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.Shakes;
import com.jaymospowers.power.zfighter.SpaceFlight;
import com.jaymospowers.power.zfighter.pod.PodEntity;
import com.jaymospowers.power.zfighter.pod.PodTow;
import com.jaymospowers.power.zfighter.pod.Wayfarers;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.portal.TeleportTransition;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The fold in time that hides the Farwatch's hold, out in deep space by our sun. Only a ship with a Waydial drive in it sees it or can be flown
 * into it: a pod comes to rest on a pad in the hold's bay with everyone in it, and lifts off from there back out of the fold. A ship you walk about
 * in is too big for the bay: she waits outside, everyone aboard is put down in the bay, and stepping off its end takes them back to her deck.
 */
public final class Fold {
	/** Where it is, how near its middle a ship goes in, and how far off a ship comes out of it (blocks). */
	public static final Vec3 AT = new Vec3(Math.sin(Math.toRadians(160.0)) * 640.0, 780.0, Math.cos(Math.toRadians(160.0)) * 640.0);
	public static final double MOUTH = 26.0, CLEAR = 90.0;
	/** Its light, and what is between its lips. */
	public static final int LIGHT = 0xE9BE62, DEEP = 0x20160A;
	private static final int PADS = 4;
	/** How near a ship is before the bay is called up. */
	private static final double NEAR = 3000.0;

	/** The ship of blocks somebody came by, and where she was left. */
	record By(UUID ship, Vec3 at) {
		static final Codec<By> CODEC = RecordCodecBuilder.create(i -> i.group(UUIDUtil.CODEC.fieldOf("ship").forGetter(By::ship), Vec3.CODEC.fieldOf("at").forGetter(By::at)).apply(i, By::new));
	}

	private static final AttachmentType<By> BY = AttachmentRegistry.create(JaymosPowers.id("farwatch_fold_by"), b -> b.persistent(By.CODEC));

	private Fold() {
	}

	/** (loads the class, so what is kept on a player is there before any world is) */
	public static void init() {
	}

	/** Whether what was at {@code at}, going {@code way} a tick, goes into it. */
	public static boolean into(Vec3 at, Vec3 way) {
		double far = way.lengthSqr(), along = far < 1.0E-6 ? 0.0 : Math.clamp(AT.subtract(at).dot(way) / far, 0.0, 1.0);
		return at.add(way.scale(along)).distanceToSqr(AT) < MOUTH * MOUTH;
	}

	/** Where a ship bound for {@code toward} comes out of it, {@code size} big. */
	public static Vec3 out(Vec3 toward, double size) {
		Vec3 way = toward.subtract(AT);
		return AT.add((way.lengthSqr() < 1.0 ? new Vec3(0.0, 1.0, 0.0) : way.normalize()).scale(MOUTH + CLEAR + size));
	}

	/** A ship with a drive is at {@code at}: near the fold the bay is called up, so what stands on its pads is there to be seen when she comes in. */
	public static void near(MinecraftServer server, Vec3 at) {
		if (at.distanceToSqr(AT) < NEAR * NEAR) {
			for (int i = 0; i < PADS; i++) {
				FarwatchHold.ready(server, HoldPlan.pad(i));
			}
		}
	}

	// ---------------------------------------------------------------- a pod

	/** {@code pod}, hanging in deep space with nobody in it, is set down in the bay, and what it had in tow, and {@code who} by it. False when it can't be. */
	public static boolean dock(MinecraftServer server, PodEntity pod, PodTow.@Nullable Towed towed, List<ServerPlayer> who) {
		ServerLevel hold = server.getLevel(FarwatchHold.LEVEL);
		if (hold == null) {
			return false;
		}
		int pad = pad(hold);
		HoldPlan.Spot spot = HoldPlan.pad(pad);
		FarwatchHold.ready(server, spot);
		hold.getChunk(BlockPos.containing(FarwatchHold.at(spot)));
		Vec3 at = FarwatchHold.at(spot);
		if (!(pod.teleport(new TeleportTransition(hold, at, Vec3.ZERO, spot.yaw(), 0.0F, TeleportTransition.DO_NOTHING)) instanceof PodEntity there)) {
			return false;
		}
		there.setHovering(false);
		if (towed != null) {
			PodTow.land(hold, FarwatchHold.at(HoldPlan.pad(pad ^ 1)), towed);
		}
		// (out on the side toward the middle of the bay)
		double side = (spot.x() > 0.0 ? -1.0 : 1.0) * (there.getBbWidth() * 0.5 + 1.6);
		for (int i = 0; i < who.size(); i++) {
			who.get(i).removeAttached(BY);
			arrive(hold, who.get(i), new Vec3(at.x + side, at.y, at.z + i * 1.4 - 0.7), spot.x() > 0.0 ? 90.0F : -90.0F);
		}
		return true;
	}

	/** A pad with no pod on it, or the first. */
	private static int pad(ServerLevel hold) {
		for (int i = 0; i < PADS; i++) {
			Vec3 at = FarwatchHold.at(HoldPlan.pad(i));
			hold.getChunk(BlockPos.containing(at));
			if (hold.getEntitiesOfClass(PodEntity.class, AABB.ofSize(at.add(0.0, 2.0, 0.0), 9.0, 8.0, 9.0)).isEmpty()) {
				return i;
			}
		}
		return 0;
	}

	private static void arrive(ServerLevel hold, ServerPlayer player, Vec3 at, float yaw) {
		player.stopRiding();
		player.teleportTo(hold, at.x, at.y, at.z, Set.of(), yaw, 0.0F, true);
		player.resetFallDistance();
		hold.playSound(null, at.x, at.y, at.z, SoundEvents.BELL_RESONATE, SoundSource.AMBIENT, 1.2F, 0.7F);
		Shakes.send(player, 0.5F, at);
	}

	// ---------------------------------------------------------------- a ship you walk about in

	/** Everyone aboard {@code ship}, which waits outside at {@code at}, is put down in the bay. */
	public static boolean cross(MinecraftServer server, Entity ship, Vec3 at, List<ServerPlayer> who) {
		ServerLevel hold = server.getLevel(FarwatchHold.LEVEL);
		if (hold == null) {
			return false;
		}
		Vec3 door = FarwatchHold.at(HoldPlan.door());
		FarwatchHold.ready(server, HoldPlan.door());
		for (int i = 0; i < who.size(); i++) {
			ServerPlayer player = who.get(i);
			player.setAttached(BY, new By(ship.getUUID(), at));
			arrive(hold, player, door.add(i % 2 == 0 ? i * 0.7 : -i * 0.7, 0.0, 0.0), HoldPlan.door().yaw());
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.fold.back").withStyle(ChatFormatting.GOLD));
		}
		return true;
	}

	/** {@code player} is in the hold: the ship they came by is kept near while they're in the bay, and once they've stepped off its end they're on her deck. True when they are. */
	static boolean leaves(ServerPlayer player) {
		By by = player.getAttached(BY);
		Vec3 at = player.position();
		if (by == null || at.z > -HoldPlan.Z + 50 || !(player.level().getServer().getLevel(SpaceFlight.DEEP_SPACE) instanceof ServerLevel space)) {
			return false;
		}
		space.getChunkSource().addTicketWithRadius(SpaceFlight.KEEP, ChunkPos.containing(BlockPos.containing(by.at())), 3);
		if (at.z > -HoldPlan.Z - 2 && at.y > HoldLand.BASE - 4) {
			return false;
		}
		Entity ship = space.getEntity(by.ship());
		if (ship == null) {
			// (still being called up, or somebody has flown off in her)
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.fold.no_ship").withStyle(ChatFormatting.GRAY));
			return false;
		}
		player.removeAttached(BY);
		player.teleportTo(space, ship.getX(), ship.getY() + 1.0, ship.getZ(), Set.of(), player.getYRot(), 0.0F, true);
		player.resetFallDistance();
		return Wayfarers.back(ship, player);
	}
}

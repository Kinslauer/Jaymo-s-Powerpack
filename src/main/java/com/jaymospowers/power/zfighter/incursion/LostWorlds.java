package com.jaymospowers.power.zfighter.incursion;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.compat.KingdomsCompat;
import com.jaymospowers.power.zfighter.SpaceFlight;
import com.jaymospowers.power.zfighter.ZFighterSpace;
import com.mojang.serialization.Codec;
import java.util.List;
import java.util.Set;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.phys.Vec3;

/**
 * The worlds that are gone (Andy's pick: "the planet is destroyed for good"). A falling world that nobody stopped takes the
 * one it falls on with it: from then on there is only wreckage there, drawn as the Maw is. Nobody can come down on it, no pod
 * will fly there, and whoever was on it is thrown out into the dark. The Overworld isn't lost so: there the world's ending
 * begins (Jaymo's Kingdoms' {@code Doomsday}).
 */
public final class LostWorlds {
	/** How often a lost world is looked over for anyone who still got in, by whatever way (ticks). */
	private static final int LOOK_EVERY = 10;
	/** Thrown out this far off its wreckage (blocks), this fast, and blinded for this long (ticks). */
	private static final double OUT = 24.0, THROWN = 1.4;
	private static final int BLIND = 60;

	/** A bit for each world gone (its destination index), kept with the world on the Overworld. */
	public static final AttachmentType<Integer> LOST = AttachmentRegistry.create(JaymosPowers.id("lost_worlds"), b -> b.persistent(Codec.INT));

	/** The client's, as the server last said. */
	private static volatile int seen;

	private LostWorlds() {
	}

	/** Every world gone, a bit each. */
	static int all(MinecraftServer server) {
		return server.overworld().getAttachedOrElse(LOST, 0);
	}

	/** Whether the world {@code index} (a pod destination) is gone. */
	public static boolean is(MinecraftServer server, int index) {
		return has(all(server), index);
	}

	/** (For Jaymo's Kingdoms, which asks by its key) whether the world {@code key} is gone. */
	public static boolean gone(MinecraftServer server, String key) {
		for (int i = 0; i < ZFighterSpace.DESTS.length; i++) {
			if (ZFighterSpace.DESTS[i].key().equals(key)) {
				return is(server, i);
			}
		}
		return false;
	}

	/** (Client) Whether the world {@code index} is gone. */
	public static boolean seen(int index) {
		return has(seen, index);
	}

	static void seenAll(int lost) {
		seen = lost;
	}

	private static boolean has(int lost, int index) {
		return index >= 0 && index < 31 && (lost & 1 << index) != 0;
	}

	/** The falling world is here, and {@code target} with it. */
	static void strike(MinecraftServer server, int target) {
		if (target == SpaceFlight.HOME) {
			KingdomsCompat.call("disasters.Doomsday", "struck", new Class<?>[] {MinecraftServer.class}, null, server);
			return;
		}
		server.overworld().setAttached(LOST, all(server) | 1 << target);
		throwOut(server, target);
	}

	/** The first of them that was lost is whole again, made of its own pieces. */
	static void mend(MinecraftServer server) {
		int lost = all(server);
		server.overworld().setAttached(LOST, lost & lost - 1);
		Incursion.set(server, Incursion.state(server));
	}

	/** (An operator's) it's whole again. */
	static void restore(MinecraftServer server) {
		server.overworld().removeAttached(LOST);
	}

	static void tick(MinecraftServer server) {
		int lost = server.getTickCount() % LOOK_EVERY == 0 ? all(server) : 0;
		for (int i = 0; lost != 0 && i < ZFighterSpace.DESTS.length; i++) {
			if (has(lost, i)) {
				throwOut(server, i);
			}
		}
	}

	/** Everyone on {@code index}, out into deep space beside what's left of it. */
	private static void throwOut(MinecraftServer server, int index) {
		ServerLevel level = Incursion.level(server, index);
		Vec3 centre = SpaceFlight.centre(index);
		if (level == null || centre == null) {
			return;
		}
		for (ServerPlayer player : List.copyOf(level.players())) {
			ServerPlayer.RespawnConfig bed = player.getRespawnConfig();
			if (bed != null && bed.respawnData().dimension() == level.dimension()) {
				// (or they'd wake there again each time, only to be thrown out)
				player.setRespawnPosition(null, false);
			}
			double a = player.getRandom().nextDouble() * Math.PI * 2.0;
			adrift(server, player, centre.add(new Vec3(Math.cos(a), 0.2, Math.sin(a)).normalize().scale(SpaceFlight.size(index) + OUT)));
		}
	}

	/** {@code player}, thrown clear of a world that's gone, at {@code at} in deep space. */
	static void adrift(MinecraftServer server, ServerPlayer player, Vec3 at) {
		ServerLevel space = server.getLevel(SpaceFlight.DEEP_SPACE);
		if (space == null) {
			return;
		}
		player.stopRiding();
		double a = player.getRandom().nextDouble() * Math.PI * 2.0;
		player.teleportTo(space, at.x, at.y, at.z, Set.of(), player.getYRot(), player.getXRot(), true);
		player.setDeltaMovement(new Vec3(Math.cos(a), 0.2, Math.sin(a)).normalize().scale(THROWN));
		player.syncVelocity = true;
		player.resetFallDistance();
		player.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, BLIND, 0, false, false, false));
	}
}

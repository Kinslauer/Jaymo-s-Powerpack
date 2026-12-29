package com.jaymospowers.power.zfighter.incursion;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.compat.KingdomsCompat;
import com.jaymospowers.power.zfighter.farshore.FarShore;
import com.jaymospowers.power.zfighter.farwatch.OskarsWay;
import com.jaymospowers.power.zfighter.pangaea.PangaeaWay;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import org.jspecify.annotations.Nullable;

/**
 * Who throws the worlds together (Andy: the hooded one who trades after a challenge "should be the incursion orchestrator, meaning
 * finding him after an incursion and defeating his challenge could free the world, without the chrono farwatch sacrifice"). It's the
 * Gatekeeper of Jaymo's Kingdoms ({@code starlight.boss.TheGatekeeper}), who asks and is asked through here.
 * <ul>
 * <li>Once there has been an incursion ({@link #known}) he can be faced with it, and then he fights in earnest.</li>
 * <li><b>Beaten and let live</b>, he undoes it ({@link #frees}): a world that was lost is whole again; and the joined land comes
 * apart, once everyone on the server has said yes, with nobody dying of it.</li>
 * <li><b>Beaten and killed</b>, he's gone for good, and what he took is whoever killed him's ({@link WorldPower}).</li>
 * <li>On the joined land he keeps a gate some way from its middle ({@link #gate}), put up as somebody comes near.</li>
 * </ul>
 */
public final class Orchestrator {
	/** What of his stands: nothing, a world lost, the lands joined; or it's past and mended. */
	public static final int NOTHING = 0, LOST = 1, JOINED = 2, PAST = 3;
	/** His gate: how far from the land's middle, how near somebody must be for it to go up (blocks), and how often that's looked at (ticks). */
	private static final int AWAY = 420, SEEKS = 110, LOOKS_EVERY = 40;

	/** He's dead. On the Overworld, as all of these are. */
	public static final AttachmentType<Boolean> GONE = AttachmentRegistry.create(JaymosPowers.id("orchestrator_gone"), b -> b.persistent(Codec.BOOL));
	/** There has been an incursion, however it ended. */
	public static final AttachmentType<Boolean> SEEN = AttachmentRegistry.create(JaymosPowers.id("orchestrator_seen"), b -> b.persistent(Codec.BOOL));
	/** Where his gate went up on the joined land. */
	public static final AttachmentType<BlockPos> GATE = AttachmentRegistry.create(JaymosPowers.id("orchestrator_gate"), b -> b.persistent(BlockPos.CODEC));
	/** Who has said yes to the old land coming back. */
	public static final AttachmentType<List<String>> YES = AttachmentRegistry.create(JaymosPowers.id("orchestrator_yes"), b -> b.persistent(Codec.STRING.listOf()));

	private Orchestrator() {
	}

	/** (Asked by the Gatekeeper) what of his stands now, or {@link #PAST} if there has only been an incursion once: he can be faced with that too. */
	public static int known(MinecraftServer server) {
		int wrong = wrong(server);
		return wrong == NOTHING && server.overworld().getAttachedOrElse(SEEN, false) ? PAST : wrong;
	}

	/** What of his stands now. Once the last incursion has sealed the joined land there's no undoing that; a lost world can still be mended. */
	public static int wrong(MinecraftServer server) {
		return PangaeaWay.open() && !LastIncursion.sealed(server) ? JOINED : LostWorlds.all(server) != 0 ? LOST : NOTHING;
	}

	/** (Asked by the Gatekeeper) whether he's dead already, wherever else he was. */
	public static boolean gone(MinecraftServer server) {
		return server.overworld().getAttachedOrElse(GONE, false);
	}

	/**
	 * He undoes what stands, for {@code player}, whose yes this is. Null once it's done; else who still has to say so (nobody's asked
	 * for a lost world: that takes nothing from anyone).
	 */
	public static @Nullable Component frees(ServerPlayer player) {
		MinecraftServer server = player.level().getServer();
		int wrong = wrong(server);
		if (wrong == LOST) {
			LostWorlds.mend(server);
			return null;
		}
		if (wrong != JOINED) {
			return null;
		}
		List<String> yes = new ArrayList<>(server.overworld().getAttachedOrElse(YES, List.of()));
		if (!yes.contains(player.getStringUUID())) {
			yes.add(player.getStringUUID());
			server.overworld().setAttached(YES, List.copyOf(yes));
		}
		for (ServerPlayer other : server.getPlayerList().getPlayers()) {
			if (!yes.contains(other.getStringUUID())) {
				return other.getDisplayName();
			}
		}
		undo(server);
		return null;
	}

	/** The old land comes back, and nobody has to die for it. */
	static void undo(MinecraftServer server) {
		server.overworld().removeAttached(YES);
		server.overworld().removeAttached(GATE);
		OskarsWay.freed(server);
		PangaeaWay.back(server);
		FarShore.closes(server);
	}

	/** {@code by} killed him: what he had comes out of him, and goes to them ({@link PatronPortion}). */
	public static void slain(ServerPlayer by) {
		MinecraftServer server = by.level().getServer();
		Pace.changing(server, () -> server.overworld().setAttached(GONE, true));
		PatronPortion.rises(by);
	}

	/** Where his gate is, or will be, on the joined land; null while there's none to be had. */
	public static int @Nullable [] gate(MinecraftServer server) {
		if (!PangaeaWay.open() || gone(server) || !KingdomsCompat.loaded()) {
			return null;
		}
		BlockPos up = server.overworld().getAttached(GATE);
		if (up != null) {
			return new int[] {up.getX(), up.getZ()};
		}
		int[] middle = PangaeaWay.middle(server);
		if (middle == null) {
			return null;
		}
		double a = Math.floorMod(server.overworld().getSeed(), 360L) * Mth.DEG_TO_RAD;
		return new int[] {middle[0] + (int) (Math.cos(a) * AWAY), middle[1] + (int) (Math.sin(a) * AWAY)};
	}

	static void tick(MinecraftServer server) {
		if (server.getTickCount() % LOOKS_EVERY != 0 || !PangaeaWay.open() || server.overworld().hasAttached(GATE)) {
			return;
		}
		int[] at = gate(server);
		ServerLevel level = server.overworld();
		if (at == null || level.players().stream().noneMatch(p -> Math.hypot(p.getX() - at[0], p.getZ() - at[1]) < SEEKS)) {
			return;
		}
		BlockPos ground = PangaeaWay.ground(level, at[0], at[1]);
		if (ground != null && Boolean.TRUE.equals(KingdomsCompat.call("starlight.boss.GatekeeperGate", "raise", new Class<?>[] {ServerLevel.class, BlockPos.class}, false, level, ground))) {
			level.setAttached(GATE, ground);
		}
	}
}

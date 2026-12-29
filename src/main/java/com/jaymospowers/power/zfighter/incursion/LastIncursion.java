package com.jaymospowers.power.zfighter.incursion;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.power.zfighter.SpaceFlight;
import com.jaymospowers.power.zfighter.pangaea.Pangaea;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/**
 * The last incursion (Andy's pick, 2026-12-28: "One final world, once enough have been lost. Its people know it's the
 * last too, and they throw everything at you. Win and no more ever come. Lose and the lands join for good.").
 * <ul>
 * <li>Once {@link #LOST_THRESHOLD} worlds are lost in {@link LostWorlds} (mending a world with World Making or a spared
 * Gatekeeper steps back from the threshold), the next incursion targeting the Overworld ({@link SpaceFlight#HOME}) before
 * the lands join is the last incursion.</li>
 * <li>No paired second incursion ever runs beside it. Its defenders throw everything at you (tougher to push or break,
 * fiercer champions, more street defenders, faster combined raids).</li>
 * <li><b>Win</b> (pushed away, broken, or stilled): {@link #over} becomes true and no more incursions ever come.</li>
 * <li><b>Lose</b> (lands on the Overworld): {@link #sealed} becomes true — the lands join for good, closing both
 * Oskar's way back ({@code farwatch.OskarsWay}) and the Gatekeeper's / World Making's way back ({@link Orchestrator},
 * {@link WorldPower}) for this ending only.</li>
 * </ul>
 */
public final class LastIncursion {
	// ---- tuning ----
	/** How many lost worlds trigger the last incursion on the next Overworld fall. */
	public static final int LOST_THRESHOLD = 4;
	/** Push/break resistance multiplier and champion max-health multiplier during the last incursion. */
	static final float HARDER = 1.4F, CHAMPION_HEALTH = 1.6F;

	record State(boolean active, boolean won, boolean sealed) {
		static final State NONE = new State(false, false, false);
		static final Codec<State> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.BOOL.optionalFieldOf("active", false).forGetter(State::active),
			Codec.BOOL.optionalFieldOf("won", false).forGetter(State::won),
			Codec.BOOL.optionalFieldOf("sealed", false).forGetter(State::sealed)).apply(i, State::new));
	}

	/** On the Overworld. */
	static final AttachmentType<State> STATE = AttachmentRegistry.create(JaymosPowers.id("incursion_last"),
		b -> b.persistent(State.CODEC));

	private LastIncursion() {
	}

	static void init() {
		// Ensures attachment registration on startup.
	}

	static State state(MinecraftServer server) {
		return server.overworld().getAttachedOrElse(STATE, State.NONE);
	}

	private static void set(MinecraftServer server, State s) {
		server.overworld().setAttached(STATE, s);
	}

	/** Whether enough worlds have been lost that the next Overworld incursion (before joining) is the last. */
	public static boolean due(MinecraftServer server) {
		return !over(server) && !Pangaea.joined() && Integer.bitCount(LostWorlds.all(server)) >= LOST_THRESHOLD;
	}

	/** Whether the last incursion is currently falling on the Overworld. */
	public static boolean active(MinecraftServer server) {
		return state(server).active();
	}

	/** Whether {@code world} is currently under the last incursion. */
	public static boolean active(MinecraftServer server, int world) {
		return world == SpaceFlight.HOME && active(server);
	}

	/** Whether the last incursion has been won (no more incursions ever come). */
	public static boolean won(MinecraftServer server) {
		return state(server).won();
	}

	/** Whether the last incursion was lost, sealing the joined land permanently (closing both ways back). */
	public static boolean sealed(MinecraftServer server) {
		return state(server).sealed();
	}

	/** Whether the last incursion has already resolved (either won or lost), so no further incursions will come. */
	public static boolean over(MinecraftServer server) {
		State s = state(server);
		return s.won() || s.sealed();
	}

	/** Effort multiplier for pushing or breaking {@code world}. */
	static float toughness(MinecraftServer server, int world) {
		return active(server, world) ? HARDER : 1.0F;
	}

	/** Marks the current Overworld incursion as the last incursion and warns everyone online. */
	static void begin(MinecraftServer server) {
		State s = state(server);
		set(server, new State(true, s.won(), s.sealed()));
		server.overworld().removeAttached(Comings.SECOND);
		tellAll(server, "message.jaymospowers.incursion.last.begun", ChatFormatting.GOLD, true);
	}

	/** Starts the last incursion directly (for operators' {@code /incursion start home last}). */
	static boolean start(MinecraftServer server) {
		if (Incursion.falling(server) || Pangaea.joined() || !Incursion.begin(server, SpaceFlight.HOME, Incursion.Kind.LIVING)) {
			return false;
		}
		begin(server);
		return true;
	}

	/** The last incursion was stopped: no more incursions ever come. */
	static void markWon(MinecraftServer server) {
		State s = state(server);
		if (!s.active()) {
			return;
		}
		set(server, new State(false, true, s.sealed()));
		tellAll(server, "message.jaymospowers.incursion.last.won", ChatFormatting.GOLD, false);
	}

	/** The last incursion struck the Overworld: the joined land stands for good, closing both ways back. */
	static void markLost(MinecraftServer server) {
		State s = state(server);
		if (!s.active()) {
			return;
		}
		set(server, new State(false, s.won(), true));
		tellAll(server, "message.jaymospowers.incursion.last.lost", ChatFormatting.DARK_RED, false);
	}

	/** Clears the active flag if stopped manually without winning or losing. */
	static void clearActive(MinecraftServer server) {
		State s = state(server);
		if (s.active()) {
			set(server, new State(false, s.won(), s.sealed()));
		}
	}

	private static void tellAll(MinecraftServer server, String key, ChatFormatting color, boolean overlay) {
		Component line = Component.translatable(key).withStyle(color);
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			player.sendSystemMessage(line);
			if (overlay) {
				player.sendOverlayMessage(line);
			}
		}
	}
}

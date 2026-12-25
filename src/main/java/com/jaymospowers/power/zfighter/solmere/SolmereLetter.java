package com.jaymospowers.power.zfighter.solmere;

import com.jaymospowers.JaymosPowers;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.Optional;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.core.UUIDUtil;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import org.jspecify.annotations.Nullable;

/**
 * What became of the letter that says why the Solmeri left, once for the whole world: whoever finds it reads it out to them,
 * gives it to their ruler to keep quiet, or burns it unread. Only read aloud do the Solmeri know the truth: then half of them
 * refuse to go out conquering, and one of them warns that player before each ship. {@link SolmereCampaign} and Kingdoms'
 * {@code SolmereConquests} ask here.
 */
public final class SolmereLetter {
	/** In the order Kingdoms knows them by. */
	public enum Fate {
		NOT_YET, READ_ALOUD, KEPT_QUIET, BURNT
	}

	private record State(int fate, Optional<UUID> by) {
		static final Codec<State> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.INT.fieldOf("fate").forGetter(State::fate),
			UUIDUtil.CODEC.optionalFieldOf("by").forGetter(State::by)).apply(i, State::new));
	}

	/** On the Overworld. */
	private static final AttachmentType<State> LETTER = AttachmentRegistry.create(JaymosPowers.id("solmere_letter"), builder -> builder.persistent(State.CODEC));

	private SolmereLetter() {
	}

	public static Fate fate(MinecraftServer server) {
		State s = server.overworld().getAttached(LETTER);
		return s == null ? Fate.NOT_YET : Fate.values()[Math.clamp(s.fate(), 0, Fate.values().length - 1)];
	}

	/** Who chose, or null while nobody has. */
	public static @Nullable UUID by(MinecraftServer server) {
		State s = server.overworld().getAttached(LETTER);
		return s == null ? null : s.by().orElse(null);
	}

	/** {@code player} did {@code fate} with it. The first choice stands: false if one was made before. */
	public static boolean choose(ServerPlayer player, Fate fate) {
		MinecraftServer server = player.level().getServer();
		if (fate == Fate.NOT_YET || fate(server) != Fate.NOT_YET) {
			return false;
		}
		set(server, player, fate);
		return true;
	}

	/** (An operator's, and the tests'.) It stands so, whatever was chosen before; {@link Fate#NOT_YET} forgets it. */
	static void set(MinecraftServer server, @Nullable ServerPlayer player, Fate fate) {
		if (fate == Fate.NOT_YET) {
			server.overworld().removeAttached(LETTER);
		} else {
			server.overworld().setAttached(LETTER, new State(fate.ordinal(), Optional.ofNullable(player).map(ServerPlayer::getUUID)));
		}
	}
}

package com.jaymospowers.power.zfighter.incursion;

import com.jaymospowers.JaymosPowers;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.UnaryOperator;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.core.UUIDUtil;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import org.jspecify.annotations.Nullable;

/**
 * Every world that's falling now, and all that's kept of each while it falls (Andy's pick: "two at once"). {@link #MOST} at most,
 * and never two on one world, so the world one falls on says which it is. When it ends everything here goes with it, and the
 * other's is untouched. Kept with the save, on the Overworld.
 */
final class Falls {
	/** How many may fall at once. */
	static final int MOST = 2;

	/**
	 * One of them: how it stands, the ground there is to come down on, what each player has done to it (shares of the whole), how
	 * much of the breaking each has done, and how many of its people have been got off it ({@link Ferry}).
	 */
	record Fall(Incursion.State state, Landing.Site site, Map<UUID, Float> deeds, Map<UUID, Float> breaking, int lifted, Parley.Talks talks, Map<UUID, Float> ferried) {
		private static final Codec<Map<UUID, Float>> SHARES = Codec.unboundedMap(UUIDUtil.STRING_CODEC, Codec.FLOAT);
		static final Codec<Fall> CODEC = RecordCodecBuilder.create(i -> i.group(
			Incursion.State.CODEC.fieldOf("state").forGetter(Fall::state),
			Landing.Site.CODEC.optionalFieldOf("site", Landing.Site.FIRST).forGetter(Fall::site),
			SHARES.optionalFieldOf("deeds", Map.of()).forGetter(Fall::deeds),
			SHARES.optionalFieldOf("breaking", Map.of()).forGetter(Fall::breaking),
			Codec.INT.optionalFieldOf("lifted", 0).forGetter(Fall::lifted),
			Parley.Talks.CODEC.optionalFieldOf("talks", Parley.Talks.NONE).forGetter(Fall::talks),
			SHARES.optionalFieldOf("ferried", Map.of()).forGetter(Fall::ferried)).apply(i, Fall::new));

		Fall with(Incursion.State state) {
			return new Fall(state, this.site, this.deeds, this.breaking, this.lifted, this.talks, this.ferried);
		}

		Fall with(Landing.Site site) {
			return new Fall(this.state, site, this.deeds, this.breaking, this.lifted, this.talks, this.ferried);
		}

		Fall with(Parley.Talks talks) {
			return new Fall(this.state, this.site, this.deeds, this.breaking, this.lifted, talks, this.ferried);
		}

		Fall deed(UUID by, float share) {
			return new Fall(this.state, this.site, more(this.deeds, by, share), this.breaking, this.lifted, this.talks, this.ferried);
		}

		Fall breaks(UUID by, float share) {
			return new Fall(this.state, this.site, this.deeds, more(this.breaking, by, share), this.lifted, this.talks, this.ferried);
		}

		Fall lift() {
			return new Fall(this.state, this.site, this.deeds, this.breaking, this.lifted + 1, this.talks, this.ferried);
		}

		/** One more is got off it, by {@code by}. */
		Fall lift(UUID by) {
			return new Fall(this.state, this.site, this.deeds, this.breaking, this.lifted + 1, this.talks, more(this.ferried, by, 1.0F));
		}

		private static Map<UUID, Float> more(Map<UUID, Float> shares, UUID by, float share) {
			Map<UUID, Float> next = new HashMap<>(shares);
			next.merge(by, share, Float::sum);
			return Map.copyOf(next);
		}
	}

	static final AttachmentType<List<Fall>> ALL = AttachmentRegistry.create(JaymosPowers.id("incursions"), b -> b.persistent(Fall.CODEC.listOf()));

	// (how a save from when only one could fall has it: read once, by #old)
	static final AttachmentType<Incursion.State> OLD_STATE = AttachmentRegistry.create(JaymosPowers.id("incursion"), b -> b.persistent(Incursion.State.CODEC));
	static final AttachmentType<Map<UUID, Float>> OLD_DEEDS = AttachmentRegistry.create(JaymosPowers.id("incursion_deeds"), b -> b.persistent(Fall.SHARES));
	static final AttachmentType<Map<UUID, Float>> OLD_BREAKERS = AttachmentRegistry.create(JaymosPowers.id("incursion_breakers"), b -> b.persistent(Fall.SHARES));
	static final AttachmentType<Integer> OLD_LIFTED = AttachmentRegistry.create(JaymosPowers.id("falling_world_lifted"), b -> b.persistent(Codec.INT));

	private Falls() {
	}

	/** Every one, the first to have come first. */
	static List<Fall> all(MinecraftServer server) {
		return server.overworld().getAttachedOrElse(ALL, List.of());
	}

	/** The one falling on {@code world}, or null. */
	static @Nullable Fall on(MinecraftServer server, int world) {
		for (Fall fall : all(server)) {
			if (fall.state().target() == world) {
				return fall;
			}
		}
		return null;
	}

	/** One more. */
	static void add(MinecraftServer server, Fall fall) {
		List<Fall> next = new ArrayList<>(all(server));
		next.add(fall);
		server.overworld().setAttached(ALL, List.copyOf(next));
	}

	/** {@code change} to the one falling on {@code world}, if there is one. */
	static void change(MinecraftServer server, int world, UnaryOperator<Fall> change) {
		if (on(server, world) != null) {
			server.overworld().setAttached(ALL, all(server).stream().map(f -> f.state().target() == world ? change.apply(f) : f).toList());
		}
	}

	/** The one falling on {@code world} is over. */
	static void remove(MinecraftServer server, int world) {
		List<Fall> left = all(server).stream().filter(f -> f.state().target() != world).toList();
		if (left.isEmpty()) {
			server.overworld().removeAttached(ALL);
		} else {
			server.overworld().setAttached(ALL, left);
		}
	}

	/** What each player has done to the one falling on {@code world}. */
	static Map<UUID, Float> deeds(MinecraftServer server, int world) {
		Fall fall = on(server, world);
		return fall == null ? Map.of() : fall.deeds();
	}

	/** A save from when only one could fall: what was falling then is the first of these. */
	static void old(MinecraftServer server) {
		ServerLevel home = server.overworld();
		Incursion.State state = home.removeAttached(OLD_STATE);
		Map<UUID, Float> deeds = home.removeAttached(OLD_DEEDS), breaking = home.removeAttached(OLD_BREAKERS);
		Integer lifted = home.removeAttached(OLD_LIFTED);
		if (state != null && state.on() && on(server, state.target()) == null) {
			add(server, new Fall(state, home.getAttachedOrElse(Landing.SITE, Landing.Site.FIRST), deeds == null ? Map.of() : deeds, breaking == null ? Map.of() : breaking,
				lifted == null ? 0 : lifted, Parley.Talks.NONE, Map.of()));
		}
	}
}

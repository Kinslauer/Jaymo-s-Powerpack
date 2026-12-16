package com.jaymoskingdoms.demontrials;

import com.jaymoskingdoms.JaymosKingdoms;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.AABB;
import com.jaymoskingdoms.soulslike.DecayingKing;
import org.jspecify.annotations.Nullable;

/**
 * The demon master's trials (Andy: "the demon master start in the nether [puts] you through trials ... a sort of boss rush
 * start"): a chain of trial chambers dug into the Nether under his hall, only for those he raised ({@link TrialHalls}
 * digs them). Powers' "Raised by a demon master" start calls {@link #begin} once he has his student in his hall.
 *
 * <p>One chain per hall, kept on the Nether ({@link #CHAINS}); each student's own place on his ladder is kept on them
 * ({@link #TRIALS}).
 */
public final class NetherTrials {
	private NetherTrials() {
	}

	/**
	 * One hall's chain of chambers: the hall (where he stands), the way the chain runs, the top of the stair down (on the
	 * hall's floor), how far down it goes, and how many units are dug.
	 */
	public record Chain(BlockPos hall, Direction way, BlockPos entrance, int depth, int built) {
		static final Codec<Chain> CODEC = RecordCodecBuilder.create(i -> i.group(
				BlockPos.CODEC.fieldOf("hall").forGetter(Chain::hall),
				Codec.INT.xmap(Direction::from2DDataValue, Direction::get2DDataValue).fieldOf("way").forGetter(Chain::way),
				BlockPos.CODEC.fieldOf("entrance").forGetter(Chain::entrance),
				Codec.INT.fieldOf("depth").forGetter(Chain::depth),
				Codec.INT.fieldOf("built").forGetter(Chain::built))
			.apply(i, Chain::new));

		/** The stair's foot, where the first unit starts. */
		public BlockPos bottom() {
			return TrialHalls.at(this.entrance, this.way, this.depth + 1, -this.depth, 0);
		}

		Chain withBuilt(int built) {
			return new Chain(this.hall, this.way, this.entrance, this.depth, built);
		}
	}

	/**
	 * A student's place on the ladder: whose hall, how many of his champions they've beaten, and, after a fall, when they
	 * may try again (the next night by the Overworld's clock, {@code retryDay}; or, if its days don't turn,
	 * {@code retryTick} by the game's).
	 */
	public record Trials(BlockPos hall, int beaten, long retryDay, long retryTick) {
		static final Codec<Trials> CODEC = RecordCodecBuilder.create(i -> i.group(
				BlockPos.CODEC.fieldOf("hall").forGetter(Trials::hall),
				Codec.INT.fieldOf("beaten").forGetter(Trials::beaten),
				Codec.LONG.optionalFieldOf("retry_day", 0L).forGetter(Trials::retryDay),
				Codec.LONG.optionalFieldOf("retry_tick", 0L).forGetter(Trials::retryTick))
			.apply(i, Trials::new));
	}

	/** On the Nether: every hall's chain. Saved. */
	static final AttachmentType<List<Chain>> CHAINS = AttachmentRegistry.create(JaymosKingdoms.id("demon_trial_chains"),
		b -> b.persistent(Chain.CODEC.listOf()));
	/** On a student: their place on the ladder. Saved, and kept through death. */
	public static final AttachmentType<Trials> TRIALS = AttachmentRegistry.create(JaymosKingdoms.id("demon_trials"),
		b -> b.persistent(Trials.CODEC).copyOnDeath());

	/** Two halls this near are the same hall. */
	static final double SAME_HALL = 16.0;
	/** The Decaying Kingdom's own king sleeps in the hall he now holds: within this of it, he's gone (blocks). */
	static final double KING_REACH = 48.0;
	/** On every champion his trials raise. */
	public static final String TRIAL_TAG = "jaymoskingdoms.demon_trial";

	public static void register() {
		// (the attachments register themselves when this class loads)
		TrialFights.register();
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			// the kingdom's king, loaded with the hall's chunks after he took it: the hall is the master's now
			if (entity instanceof DecayingKing && !entity.entityTags().contains(TRIAL_TAG)) {
				for (Chain c : chains(level)) {
					if (entity.blockPosition().distSqr(c.hall()) <= KING_REACH * KING_REACH) {
						entity.discard();
						return;
					}
				}
			}
		});
	}

	/**
	 * He has a new student in his hall at {@code hall} (where he stands): dig the stair and the first chamber if that hall
	 * has none yet, and put the student at the foot of his ladder. Returns the top of the stair down, or null if the
	 * player isn't in a level that can be dug.
	 */
	public static @Nullable BlockPos begin(ServerPlayer player, BlockPos hall) {
		if (!(player.level() instanceof ServerLevel level)) {
			return null;
		}
		unseat(level, hall);
		Chain chain = chain(level, hall);
		if (chain == null) {
			chain = TrialHalls.plan(level, hall);
			// the first unit before the stair, so the stair's foot is dug through the unit's wall and not walled up by it
			TrialHalls.unit(level, chain, 0);
			TrialHalls.stair(level, chain);
			chain = chain.withBuilt(1);
			save(level, chain);
		}
		Trials t = player.getAttached(TRIALS);
		if (t == null || t.hall().distSqr(chain.hall()) > SAME_HALL * SAME_HALL) {
			player.setAttached(TRIALS, new Trials(chain.hall(), 0, 0L, 0L));
		}
		return chain.entrance();
	}

	/** The Decaying Kingdom's sleeping king, if he's in the hall at {@code hall}: gone (the master holds it; his king is a trial). */
	private static void unseat(ServerLevel level, BlockPos hall) {
		for (DecayingKing king : level.getEntitiesOfClass(DecayingKing.class, new AABB(hall).inflate(KING_REACH))) {
			if (!king.entityTags().contains(TRIAL_TAG)) {
				king.discard();
			}
		}
	}

	/** Dig the next unit of {@code chain}, if the ladder has more rungs, and open the way to it. */
	static Chain dig(ServerLevel level, Chain chain) {
		if (chain.built() >= TrialMobs.RUNGS) {
			return chain;
		}
		TrialHalls.unit(level, chain, chain.built());
		TrialHalls.gate(level, chain, chain.built() - 1, TrialHalls.EXIT_GATE, false);
		Chain dug = chain.withBuilt(chain.built() + 1);
		save(level, dug);
		return dug;
	}

	/** The chain of the hall at (or near) {@code hall}, or null. */
	static @Nullable Chain chain(ServerLevel level, BlockPos hall) {
		for (Chain c : level.getAttachedOrElse(CHAINS, List.of())) {
			if (c.hall().distSqr(hall) <= SAME_HALL * SAME_HALL) {
				return c;
			}
		}
		return null;
	}

	static List<Chain> chains(ServerLevel level) {
		return level.getAttachedOrElse(CHAINS, List.of());
	}

	private static void save(ServerLevel level, Chain chain) {
		List<Chain> all = new ArrayList<>();
		for (Chain c : level.getAttachedOrElse(CHAINS, List.of())) {
			if (c.hall().distSqr(chain.hall()) > SAME_HALL * SAME_HALL) {
				all.add(c);
			}
		}
		all.add(chain);
		level.setAttached(CHAINS, all);
	}
}

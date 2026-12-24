package com.jaymoskingdoms.wild;

import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.mixin.MobAccessor;
import java.util.Collections;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.NeutralMob;
import net.minecraft.world.entity.ai.goal.Goal;
import org.jspecify.annotations.Nullable;

/**
 * How a beast holds itself when it isn't going about its business: a worn-out bear lying down, a snake swaying to music, a
 * walrus spinning. It works on any mod's animal, since the whole drawn body is turned ({@code client/wild/PostureDraw}),
 * and while one is held its own goals are kept from moving it ({@link StillGoal}). Nothing is saved.
 */
public final class Postures {
	public enum Kind {
		/** Over on its side. */
		DOWN,
		/** Getting up from that. */
		RISE,
		/** Swaying, a little from side to side. */
		SWAY,
		/** Turning over and over along its length. */
		SPIN,
		/** Forequarters pressed down on what it holds. */
		PIN,
		/** Reared up, then brought down at {@link #REAR_DOWN}. */
		REAR,
		/** Only standing still: nothing drawn. */
		STILL
	}

	/** What it's doing, and since when (game time). */
	public record Posture(Kind kind, long since) {
		static final StreamCodec<io.netty.buffer.ByteBuf, Posture> CODEC = StreamCodec.composite(
			ByteBufCodecs.VAR_INT.map(i -> Kind.values()[Math.floorMod(i, Kind.values().length)], Kind::ordinal), Posture::kind,
			ByteBufCodecs.VAR_LONG, Posture::since, Posture::new);
	}

	/** Ticks: going down, getting up, the rear until it comes down and until it's over, one turn of a spin. */
	public static final int FALL = 14, RISE = 16, REAR_DOWN = 14, REAR = 20, TURN = 9;

	/** Synced to every client. */
	public static final AttachmentType<Posture> POSTURE = AttachmentRegistry.create(JaymosKingdoms.id("beast_posture"),
		builder -> builder.syncWith(Posture.CODEC, AttachmentSyncPredicate.all()));

	private static final Map<Mob, Long> UNTIL = new WeakHashMap<>();
	private static final Set<Mob> GIVEN = Collections.newSetFromMap(new WeakHashMap<>());

	private Postures() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (UNTIL.isEmpty()) {
				return;
			}
			for (Mob m : UNTIL.keySet().toArray(Mob[]::new)) {
				if (m != null) {
					tick(m);
				}
			}
		});
	}

	/** Keeps {@code mob} as {@code kind} for {@code ticks} from now (one already so is only kept longer). */
	static void hold(Mob mob, Kind kind, int ticks) {
		long now = mob.level().getGameTime();
		if (kind(mob) != kind) {
			mob.setAttached(POSTURE, new Posture(kind, now));
			UNTIL.put(mob, now + ticks);
		} else {
			UNTIL.merge(mob, now + ticks, Math::max);
		}
	}

	/** Lets {@code mob} go about its business again (one lying down gets up first). */
	static void release(Mob mob) {
		Kind kind = kind(mob);
		if (kind == null || kind == Kind.RISE) {
			return;
		}
		if (kind == Kind.DOWN && mob.isAlive()) {
			hold(mob, Kind.RISE, RISE);
			return;
		}
		UNTIL.remove(mob);
		mob.removeAttached(POSTURE);
	}

	static @Nullable Kind kind(Mob mob) {
		Posture p = mob.getAttached(POSTURE);
		return p == null ? null : p.kind;
	}

	/** Whether {@code mob} is held in any posture. */
	static boolean held(Mob mob) {
		return !UNTIL.isEmpty() && UNTIL.containsKey(mob);
	}

	private static void tick(Mob mob) {
		if (mob.isRemoved() || !mob.isAlive()) {
			UNTIL.remove(mob);
			return;
		}
		if (GIVEN.add(mob)) {
			((MobAccessor) mob).jaymoskingdoms$goals().addGoal(StillGoal.FIRST, new StillGoal(mob));
		}
		Kind kind = kind(mob);
		if (kind == null || mob.level().getGameTime() >= UNTIL.getOrDefault(mob, 0L)) {
			if (kind == Kind.RISE) {
				UNTIL.remove(mob);
				mob.removeAttached(POSTURE);
			} else if (kind == null) {
				UNTIL.remove(mob);
			} else {
				release(mob);
			}
			return;
		}
		if (kind != Kind.SPIN) {
			mob.getNavigation().stop();
		}
		if (kind == Kind.DOWN || kind == Kind.SWAY || kind == Kind.RISE) {
			forget(mob);
		}
	}

	/** {@code mob} is after nobody any more. */
	static void forget(Mob mob) {
		if (mob.getTarget() != null) {
			mob.setTarget(null);
		}
		if (mob.getLastHurtByMob() != null) {
			mob.setLastHurtByMob(null);
		}
		if (mob instanceof NeutralMob angry) {
			angry.stopBeingAngry();
		}
	}

	/** Comes before all of a held animal's own goals, so none of them moves it. */
	private static final class StillGoal extends Goal {
		static final int FIRST = -10;
		private final Mob mob;

		StillGoal(Mob mob) {
			this.mob = mob;
			this.setFlags(EnumSet.of(Flag.MOVE, Flag.JUMP, Flag.LOOK));
		}

		@Override
		public boolean canUse() {
			return held(this.mob);
		}

		@Override
		public boolean isInterruptable() {
			return false;
		}
	}
}

package com.jaymoskingdoms.player.training;

import com.jaymoskingdoms.JaymosKingdoms;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.BiPredicate;
import java.util.function.ToDoubleFunction;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import org.jspecify.annotations.Nullable;

/**
 * Training on Jaymo's Powers' fight, by reflection: a partner's orders and the lesson box ({@code fight.Drill}), coaches'
 * lines and what a trained player did ({@code fight.Coaching}), and how hard folk push when blades lock
 * ({@code fight.BladeBind}). Without Powers, or with one too old, nobody coaches and no lesson can be taught.
 */
public final class DrillBridge {
	/** Powers' side, looked up once as it's first asked. */
	private static final class Core {
		static final @Nullable Class<?> DRILL = type("Drill"), COACHING = type("Coaching"), BIND = type("BladeBind");
		static final @Nullable MethodHandle
			ORDER = find(DRILL, "order", void.class, Mob.class, ServerPlayer.class, String.class, int.class, float.class, boolean.class),
			END = find(DRILL, "end", void.class, Mob.class),
			LINE = find(DRILL, "line", int.class, Mob.class, ServerPlayer.class, int.class),
			TEACHES = find(DRILL, "teaches", boolean.class, String.class),
			RIPOSTES = find(DRILL, "ripostes", boolean.class),
			CARD = find(DRILL, "card", void.class, ServerPlayer.class, Component.class, Component.class, int.class, int.class),
			COACH = find(COACHING, "coach", void.class, ServerPlayer.class, LivingEntity.class, int.class),
			DONE = find(COACHING, "done", void.class, ServerPlayer.class);

		private static @Nullable Class<?> type(String name) {
			if (!FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				return null;
			}
			try {
				return Class.forName("com.jaymospowers.fight." + name);
			} catch (ReflectiveOperationException | LinkageError e) {
				JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' {} (older Powers?)", name, e);
				return null;
			}
		}

		private static @Nullable MethodHandle find(@Nullable Class<?> owner, String name, Class<?> returns, Class<?>... takes) {
			if (owner == null) {
				return null;
			}
			try {
				return MethodHandles.publicLookup().findStatic(owner, name, MethodType.methodType(returns, takes));
			} catch (ReflectiveOperationException e) {
				JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' {}.{} (older Powers?)", owner.getSimpleName(), name, e);
				return null;
			}
		}
	}

	private DrillBridge() {
	}

	private static void failed(String what, Throwable e) {
		JaymosKingdoms.LOGGER.warn("Jaymo's Powers couldn't {}", what, e);
	}

	/** Whether Powers can give a training partner orders. */
	static boolean trains() {
		return Core.ORDER != null;
	}

	/** {@code partner} trains {@code student} the way named (Powers' {@code Drill.Way}), on {@code line} (1 high, 0 the middle, -1 low), {@code slow} times as slowly. */
	static void order(Mob partner, ServerPlayer student, String way, int line, float slow, boolean ripostes) {
		if (Core.ORDER != null) {
			try {
				Core.ORDER.invokeExact(partner, student, way, line, slow, ripostes);
			} catch (Throwable e) {
				failed("give a training partner orders", e);
			}
		}
	}

	/** {@code partner} is done training. */
	static void end(Mob partner) {
		if (Core.END != null) {
			try {
				Core.END.invokeExact(partner);
			} catch (Throwable e) {
				failed("end a training partner's orders", e);
			}
		}
	}

	/** A line {@code partner} can really come on, that {@code student}'s guard for it stops; another than {@code not} if there is one. */
	static int line(Mob partner, ServerPlayer student, int not) {
		if (Core.LINE != null) {
			try {
				return (int) Core.LINE.invokeExact(partner, student, not);
			} catch (Throwable e) {
				failed("pick a training partner's line", e);
			}
		}
		int line = partner.getRandom().nextInt(3) - 1;
		return line == not ? (line + 2) % 3 - 1 : line;
	}

	/** Whether a lesson that counts {@code what} (one of Powers' {@code Coaching.EVENTS}) can be taught as things are. */
	public static boolean teaches(String what) {
		if (Core.TEACHES != null) {
			try {
				return (boolean) Core.TEACHES.invokeExact(what);
			} catch (Throwable e) {
				failed("say what can be taught", e);
			}
		}
		return false;
	}

	/** Whether a partner can be asked to answer your parries. */
	static boolean ripostes() {
		if (Core.RIPOSTES != null) {
			try {
				return (boolean) Core.RIPOSTES.invokeExact();
			} catch (Throwable e) {
				failed("say whether partners riposte", e);
			}
		}
		return false;
	}

	/** Shows {@code player} the lesson's step in the lesson box; empty words take it down. */
	public static void card(ServerPlayer player, Component title, Component text, int count, int need) {
		if (Core.CARD != null) {
			try {
				Core.CARD.invokeExact(player, title, text, count, need);
			} catch (Throwable e) {
				failed("show a lesson's step", e);
			}
		}
	}

	/** {@code who} trains {@code player} for the next {@code ticks}: they call what goes wrong and right. */
	public static void coach(ServerPlayer player, LivingEntity who, int ticks) {
		if (Core.COACH != null) {
			try {
				Core.COACH.invokeExact(player, who, ticks);
			} catch (Throwable e) {
				failed("have a fight coached", e);
			}
		}
	}

	/** {@code player}'s training is over. */
	static void done(ServerPlayer player) {
		if (Core.DONE != null) {
			try {
				Core.DONE.invokeExact(player);
			} catch (Throwable e) {
				failed("end a player's coaching", e);
			}
		}
	}

	/** Who says a coach's line or a companion's warning (the player, and who with the cue). */
	public static void onCoach(BiPredicate<ServerPlayer, Map.Entry<LivingEntity, String>> speaker) {
		add(Core.COACHING, "SPEAKERS", speaker);
	}

	/** Tells {@code listener} what a trained player did, and with whom. */
	public static void onLesson(BiConsumer<ServerPlayer, Map.Entry<LivingEntity, String>> listener) {
		add(Core.COACHING, "EVENTS", listener);
	}

	/** How skilled anyone but a player is when blades lock ({@code skill}, 0 to 1), and what's added to anybody's push ({@code tip}). */
	public static void bladeBinders(ToDoubleFunction<LivingEntity> skill, ToDoubleFunction<LivingEntity> tip) {
		add(Core.BIND, "SKILL", skill);
		add(Core.BIND, "TIPS", tip);
	}

	@SuppressWarnings("unchecked")
	private static <T> void add(@Nullable Class<?> owner, String list, T entry) {
		if (owner != null) {
			try {
				((List<T>) owner.getField(list).get(null)).add(entry);
			} catch (ReflectiveOperationException | ClassCastException e) {
				failed("take a listener (" + list + ")", e);
			}
		}
	}
}

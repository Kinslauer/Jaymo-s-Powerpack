package com.jaymoskingdoms;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.world.entity.Entity;

/**
 * Andy (2026-12-13, the demon master's farewell): "when NPCs speak to you they should have a theme or mood to the
 * conversation and stick to it until given reason to do otherwise". His master had just said goodbye to the one he raised,
 * and a moment later the same man called out "Lovely day for it, stranger!" as anyone in a town would.
 * <p>
 * Someone who has just spoken a line of a story scene ({@link Speech#scene}: Jaymo's Powers' farewells, warnings, lessons)
 * is held in that scene's mood for {@link #HOLD}: the everyday talk that would break it (a passing greeting, a chat with a
 * neighbour, a pastime's remark) leaves them be meanwhile. Talking to them yourself is reason enough: your own talk and
 * hails go on as ever. Not saved: a restart ends every scene.
 */
public final class SceneMood {
	/** How long a scene's mood holds after its last line (ticks): long enough to walk away from it. */
	static final long HOLD = 20L * 60L * 3L;

	/** Who is held, to the game time it holds till. */
	private static final Map<UUID, Long> UNTIL = new HashMap<>();

	private SceneMood() {
	}

	static void register() {
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> UNTIL.clear());
	}

	/** {@code who} has just spoken in a scene: their mood holds for {@link #HOLD} from now. */
	public static void hold(Entity who) {
		if (!who.level().isClientSide()) {
			UNTIL.put(who.getUUID(), who.level().getGameTime() + HOLD);
		}
	}

	/** Whether {@code who} is still in a scene's mood (the everyday talk leaves them be). */
	public static boolean held(Entity who) {
		Long until = UNTIL.get(who.getUUID());
		if (until == null) {
			return false;
		}
		if (who.level().getGameTime() >= until) {
			UNTIL.remove(who.getUUID());
			return false;
		}
		return true;
	}
}

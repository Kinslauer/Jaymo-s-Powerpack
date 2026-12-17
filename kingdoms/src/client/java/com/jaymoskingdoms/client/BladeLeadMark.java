package com.jaymoskingdoms.client;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import org.jspecify.annotations.Nullable;

/**
 * Tells Jaymo's Powers which NPCs are swinging a melee blow this frame, so it turns the blade in their hand to lead with
 * its point as it does for players (Powers' client/combat/BladeLead#mark; Andy's swing picks, 2026-12-17: yours, NPCs'
 * and the editor figures' swings alike). By reflection: nothing happens without Powers.
 */
final class BladeLeadMark {
	private static @Nullable MethodHandle mark;
	private static boolean looked;

	private BladeLeadMark() {
	}

	static void mark(Object state, int entityId, boolean swinging) {
		if (!looked) {
			looked = true;
			try {
				mark = MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.client.combat.BladeLead"), "mark",
					MethodType.methodType(void.class, Object.class, int.class, boolean.class));
			} catch (ReflectiveOperationException | LinkageError e) {
				mark = null;
			}
		}
		if (mark == null) {
			return;
		}
		try {
			mark.invoke(state, entityId, swinging);
		} catch (Throwable e) {
			mark = null;
		}
	}
}

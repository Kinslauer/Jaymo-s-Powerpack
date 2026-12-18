package com.jaymoskingdoms.client;

import com.jaymoskingdoms.FightPit;
import com.jaymoskingdoms.JaymosKingdoms;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.model.Model;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.world.entity.LivingEntity;
import org.jspecify.annotations.Nullable;

/**
 * A pit fighter boxing in his style ({@link FightPit#BOXER}). Andy: "they still have to use various fighting styles so you
 * can learn from watching". Jaymo's Powers draws its boxers' stances, punches, covers and evades ({@code
 * client/boxing/BoxingPoses}); this hands it a pit fighter's, by name (Kingdoms never compiles against Powers), so a watcher
 * sees the same Arrow Slit, Long Guard or Bastion a player boxer stands in. Without Powers nothing is drawn here, and the
 * fighters' plain arm swings show as before.
 */
public final class PitBoxerPose {
	/** The style, the punch (-1 none), ticks since it was thrown, the evade (-1 none), ticks since it began, and 1 while covering. */
	static final RenderStateDataKey<float[]> KEY = RenderStateDataKey.create(() -> "jaymoskingdoms:pit_boxer");

	private static boolean looked, tracked;
	private static @Nullable MethodHandle npc, npcClear;

	private PitBoxerPose() {
	}

	public static void extract(LivingEntity entity, LivingEntityRenderState state, float partialTicks) {
		boolean was = state.getData(KEY) != null;
		FightPit.Boxer boxer = entity.getAttached(FightPit.BOXER);
		if (boxer == null || entity.isPassenger() || entity.isSleeping() || powers() == null) {
			if (was) {
				state.setData(KEY, null);
				// (this render state last drew a boxer: Powers' pose comes off it too)
				clear(state);
			}
			return;
		}
		float now = entity.level().getGameTime() + partialTicks;
		// (the last: the entity's id, its bits, so Powers eases its changes of stance as a player's)
		state.setData(KEY, new float[] {boxer.style(), boxer.punch(), now - boxer.punchAt(), boxer.move(), now - boxer.moveAt(),
			now - boxer.coverAt() < FightPit.COVER_TICKS ? 1.0F : 0.0F, Float.intBitsToFloat(entity.getId())});
	}

	/** As the model is posed (ModelPoses and the layers' pose): the boxer, through Powers. */
	public static void apply(Model<?> model, Object state) {
		if (!(state instanceof LivingEntityRenderState living)) {
			return;
		}
		float[] data = living.getData(KEY);
		MethodHandle handle = powers();
		if (data == null || handle == null) {
			return;
		}
		try {
			boolean unused = tracked
				? (boolean)handle.invoke((Object)model, state, (int)data[0], (int)data[1], data[2], (float)FightPit.PIT_WINDUP,
					(int)data[3], data[4], data[5] > 0.5F, Float.floatToRawIntBits(data[6]))
				: (boolean)handle.invoke((Object)model, state, (int)data[0], (int)data[1], data[2], (float)FightPit.PIT_WINDUP,
					(int)data[3], data[4], data[5] > 0.5F);
		} catch (Throwable e) {
			JaymosKingdoms.LOGGER.warn("Couldn't pose a pit fighter through Jaymo's Powers' boxing", e);
			npc = null;
		}
	}

	private static void clear(Object state) {
		MethodHandle handle = npcClear;
		if (handle != null) {
			try {
				handle.invoke(state);
			} catch (Throwable e) {
				npcClear = null;
			}
		}
	}

	private static @Nullable MethodHandle powers() {
		if (!looked) {
			looked = true;
			if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				try {
					Class<?> poses = Class.forName("com.jaymospowers.client.boxing.BoxingPoses");
					try {
						// (newer Powers: with the entity's id, for its easing)
						npc = MethodHandles.publicLookup().findStatic(poses, "npc", MethodType.methodType(boolean.class, Object.class, Object.class,
							int.class, int.class, float.class, float.class, int.class, float.class, boolean.class, int.class));
						tracked = true;
					} catch (NoSuchMethodException older) {
						npc = MethodHandles.publicLookup().findStatic(poses, "npc", MethodType.methodType(boolean.class, Object.class, Object.class,
							int.class, int.class, float.class, float.class, int.class, float.class, boolean.class));
						tracked = false;
					}
					npcClear = MethodHandles.publicLookup().findStatic(poses, "npcClear", MethodType.methodType(void.class, Object.class));
				} catch (ReflectiveOperationException | LinkageError e) {
					JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' boxing poses for pit fighters (older Powers?)", e);
					npc = null;
					npcClear = null;
				}
			}
		}
		return npc;
	}
}

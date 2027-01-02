package com.jaymoskitchen.client.ragdoll;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

/**
 * How one lying downed (Jaymo's Powers) was last drawn: the ragdoll it becomes, or its corpse does, starts with its head and limbs
 * turned that way. Its points say where a limb goes but not how it's rolled, nor which way a face is turned. Only for people.
 */
final class LastLook {
	/** The parts it remembers, in a person's ragdoll's own order. */
	private static final String[] PARTS = {"head", "right_arm", "left_arm", "right_leg", "left_leg"};
	/** One not drawn for so long (ticks) is somewhere else by now. */
	private static final double FRESH = 3.0;

	private static final @Nullable MethodHandle DOWNED = downed();
	private static final Map<LivingEntity, LastLook> LOOKS = new WeakHashMap<>();
	static final RenderStateDataKey<LastLook> KEY = RenderStateDataKey.create(() -> "jaymoskitchen:last_look");

	private final Quaternionf[] turns = new Quaternionf[PARTS.length];
	/** How far its head is off its neck (pixels). */
	private final Vector3f head = new Vector3f();
	private UUID who;
	private int id;
	/** The picture it has been taken from, and when that was ({@link ClientRagdolls#clock}). */
	private boolean taken, any;
	private double when;

	private LastLook() {
		for (int i = 0; i < this.turns.length; i++) {
			this.turns[i] = new Quaternionf();
		}
	}

	private static @Nullable MethodHandle downed() {
		if (!FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			return null;
		}
		try {
			return MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.core.wounds.Downed"), "isDowned",
				MethodType.methodType(boolean.class, Entity.class));
		} catch (ReflectiveOperationException | LinkageError e) {
			return null;
		}
	}

	private static boolean isDowned(LivingEntity entity) {
		try {
			return DOWNED != null && (boolean) DOWNED.invokeExact((Entity) entity);
		} catch (Throwable e) {
			return false;
		}
	}

	/** Once a body's render state is filled in. */
	static void extract(LivingEntity entity, LivingEntityRenderState state) {
		boolean down = isDowned(entity);
		LastLook look = down || !LOOKS.isEmpty() ? LOOKS.get(entity) : null;
		if (!down && (look == null || !entity.isDeadOrDying())) {
			// (killed where it lay, it's still drawn so until its corpse comes)
			if (look != null) {
				LOOKS.remove(entity);
			}
			BalanceDraw.clear(state, KEY);
			return;
		}
		if (look == null) {
			LOOKS.put(entity, look = new LastLook());
			look.who = entity.getUUID();
			look.id = entity.getId();
		}
		look.taken = false;
		state.setData(KEY, look);
	}

	/** Right before a model is drawn, with every pose on it: the first drawn for a body is the body itself. */
	static void take(Model<?> model, Object renderState) {
		LastLook look = renderState instanceof EntityRenderState state ? state.getData(KEY) : null;
		if (look == null || look.taken) {
			return;
		}
		look.taken = true;
		ModelPart root = model.root();
		look.any = false;
		for (int i = 0; i < PARTS.length; i++) {
			if (!root.hasChild(PARTS[i])) {
				return;
			}
			ModelPart part = root.getChild(PARTS[i]);
			look.turns[i].rotationZYX(part.zRot, part.yRot, part.xRot);
			if (i == 0) {
				var rest = part.getInitialPose();
				look.head.set(part.x - rest.x(), part.y - rest.y(), part.z - rest.z());
			}
		}
		look.any = true;
		look.when = ClientRagdolls.clock();
	}

	/** The look of the body {@code id}, or of the one called {@code who} that died; null if it wasn't drawn lying just now. */
	static @Nullable LastLook of(int id, @Nullable UUID who) {
		for (LastLook look : LOOKS.values()) {
			if (look.any && (look.id == id || look.who.equals(who)) && ClientRagdolls.clock() - look.when < FRESH) {
				return look;
			}
		}
		return null;
	}

	Quaternionf[] turns() {
		Quaternionf[] copy = new Quaternionf[this.turns.length];
		for (int i = 0; i < copy.length; i++) {
			copy[i] = new Quaternionf(this.turns[i]);
		}
		return copy;
	}

	Vector3f head() {
		return new Vector3f(this.head);
	}
}

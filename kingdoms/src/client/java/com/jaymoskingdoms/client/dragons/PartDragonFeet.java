package com.jaymoskingdoms.client.dragons;

import com.jaymoskingdoms.dragons.WindDragon;
import com.mojang.blaze3d.vertex.PoseStack;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

/**
 * Keeps a two-legged ModelPart dragon ({@link WindDragonRenderer}'s) on the ground it's really on: it walks on its feet and
 * the wrists of its wings by one {@link Gait}, as {@link DragonFeet} does the GeckoLib ones. Drawing only.
 */
final class PartDragonFeet {
	/** A model that can be walked so. */
	interface Walker extends WingLayer.Bearer {
		/** Where its legs stand as it stands on level ground: left, right. Measured once; leaves the model posed. */
		PartFeet.Stood[] stood();

		/** How far its legs swing in a stride (radians). */
		float swing();

		/** Whether it walks by swinging its legs in its own animation, its feet only set where they are as it stands and turns. */
		default boolean swings() {
			return false;
		}

		/** How high it lifts its feet, of its legs' height. */
		float lift();

		/** How far behind its middle its tail lies along the ground (pixels). */
		float tail();
	}

	/**
	 * What a dragon drawn now stands on: its feet (wrists first), how much of them is its gait's and not its own animation's (0 to 1),
	 * the spots its wrists are on, and the ground behind it over its own (model blocks).
	 */
	record Now(Gait gait, float held, Vec3[] wrists, float behind) {
	}

	private static final class Kept {
		final Gait gait = new Gait(4);
		float behind, seen, ridden;
		double time = Double.NaN;
		int looked = -1;
	}

	/** Walking harder than this (of its full step) a dragon that swings its legs is off its set feet. */
	private static final float WALKS = 0.1F;
	/** One foot is let go of in this share of the time both take; and how high it's picked up meanwhile (blocks). */
	private static final float LETS_GO = 0.85F, PICKED_UP = 0.15F;
	/** How wide a foot is looked for ground under, of the leg's height; and how long it takes its neck to come to a rider's hand (ticks). */
	private static final float WIDE = 0.08F, TAKEN = 8.0F;

	private final Map<WindDragon, Kept> kept = new WeakHashMap<>();
	private PartFeet.Stood @Nullable [] stood;
	private @Nullable Matrix4f bearer;

	/** From {@code extractRenderState}, last; {@code scale} is how big it's drawn before its own scale. */
	void extract(WindDragon dragon, WindDragonRenderer.State state, float partialTick, Walker model, GrownWings wings, float scale) {
		state.feet = null;
		boolean near = state.distanceToCameraSq <= DragonFeet.FAR * DragonFeet.FAR && !state.isInvisible && state.deathTime <= 0.0F;
		if (!near || state.wings == null) {
			this.kept.remove(dragon);
			state.taken = state.ridden ? 1.0F : 0.0F;
			return;
		}
		Kept mine = this.kept.computeIfAbsent(dragon, d -> new Kept());
		double now = PoseCarry.onward(dragon.tickCount + partialTick, mine.time), dt = now - mine.time;
		boolean fresh = !(dt >= 0.0 && dt < Gait.LOST);
		mine.time = now;
		mine.ridden = fresh ? state.ridden ? 1.0F : 0.0F : Mth.approach(mine.ridden, state.ridden ? 1.0F : 0.0F, (float) dt / TAKEN);
		state.taken = mine.ridden;
		if (state.fly >= 1.0F) {
			return;
		}
		if (this.stood == null || this.bearer == null) {
			this.stood = model.stood();
			PoseStack own = new PoseStack();
			own.scale(-1.0F, -1.0F, 1.0F);
			own.translate(0.0F, -1.501F, 0.0F);
			model.toWings(own);
			this.bearer = new Matrix4f(own.last().pose());
		}
		float s = scale * state.scale;
		mine.gait.lift = model.lift();
		mine.gait.soft = model.swings();
		Level level = dragon.level();
		boolean swings = model.swings();
		Gait.Home[] homes = homes(this.stood, this.bearer, model, wings, state.wings);
		mine.gait.update(now, state.x, state.y, state.z, state.bodyRot, s, homes, null, state.fly < 0.5F && state.swim < 0.5F && !(swings && state.step > WALKS), state.ridden,
			(x, y, z, wide) -> DragonFeet.top(level, dragon, x, y, z, wide, DragonFeet.UP, DragonFeet.DOWN));
		if (fresh || mine.looked != dragon.tickCount) {
			mine.looked = dragon.tickCount;
			float angle = (180.0F - state.bodyRot) * Mth.DEG_TO_RAD, far = model.tail() / 16.0F * s;
			double top = DragonFeet.top(level, dragon, state.x + far * Mth.sin(angle), state.y, state.z + far * Mth.cos(angle), 0.2F, DragonFeet.UP, DragonFeet.DOWN);
			mine.seen = Double.isNaN(top) ? (float) -DragonFeet.DOWN : (float) (top - state.y);
		}
		mine.behind += (mine.seen / s - mine.behind) * (fresh ? 1.0F : 1.0F - (float) Math.exp(-dt / 3.0));
		float held = swings ? mine.gait.weight : 1.0F;
		Vec3[] wrists = new Vec3[2];
		for (int i = 0; i < 2; i++) {
			wrists[i] = new Vec3(mine.gait.x[i], mine.gait.y[i], mine.gait.z[i]);
			if (held < 1.0F) {
				wrists[i] = wings.stepped(new Vec3(homes[i].x(), 0.0, homes[i].z()), i == 1, state.stride, state.step).lerp(wrists[i], held);
			}
		}
		state.feet = new Now(mine.gait, held, wrists, mine.behind);
	}

	static Gait.Home[] homes(PartFeet.Stood[] stood, Matrix4f bearer, Walker model, GrownWings wings, WingBoards.Stance stance) {
		Gait.Home[] homes = new Gait.Home[4];
		float tall = 0.0F;
		for (int i = 0; i < 2; i++) {
			Vector3f sole = stood[i].sole(), hip = stood[i].hip();
			tall = (sole.y - hip.y) / 16.0F;
			homes[i + 2] = new Gait.Home(-sole.x / 16.0F, sole.z / 16.0F, tall, tall * model.swing(), 0.0F, tall * WIDE, tall * WIDE, 0.0F);
		}
		Vec3[] wrists = wings.wrists(bearer, false, stance);
		for (int i = 0; i < 2; i++) {
			homes[i] = new Gait.Home((float) wrists[i].x, (float) wrists[i].z, tall, Math.min((float) wings.stride(), tall * model.swing()), 0.0F, tall * WIDE, tall * WIDE, 0.0F);
		}
		return homes;
	}

	/**
	 * Sets both legs of a body posed as {@code body} where its feet are, {@code amount} of the way; {@code soles} and
	 * {@code levels} are each foot's middle and its turn as it stands. Keeps how far the body has to settle to reach.
	 * {@code held}: how much of them is the gait's ({@link Now#held}); between all and nothing they're let go (or taken) one after the other, each
	 * picked up for it, or both would be dragged along under the body.
	 */
	static void legs(Matrix4f body, PartFeet.Leg[] legs, Vector3f[] soles, Quaternionf[] levels, Gait gait, float own, float held) {
		float need = -Float.MAX_VALUE;
		for (int i = 0; i < 2; i++) {
			float amount = Mth.clamp(i == 0 ? (held - 1.0F + LETS_GO) / LETS_GO : held / LETS_GO, 0.0F, 1.0F), y = gait.y[i + 2], up = Mth.sin(amount * Mth.PI);
			amount *= amount * (3.0F - 2.0F * amount);
			gait.y[i + 2] += PICKED_UP * up / Math.max(amount, 0.25F);
			float shy = PartFeet.set(body, legs[i], soles[i], levels[i], gait, i + 2, own * amount) / 16.0F;
			gait.y[i + 2] = y;
			if (!gait.up[i + 2] && amount > 0.5F) {
				need = Math.max(need, shy);
			}
		}
		if (need > -Float.MAX_VALUE) {
			gait.need = own * held > 0.0F ? Math.max(gait.sink + need, 0.0F) : 0.0F;
		}
	}
}

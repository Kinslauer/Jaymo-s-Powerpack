package com.jaymoskitchen.client.footing;

import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;

/**
 * Turns a GeckoLib mob's drawn body round by degrees where the mob's own is set round at once: one that stood with its body
 * turned from its head faces where it goes the moment it takes a step. A body that turns no faster than it might is drawn as
 * it stands. Drawing only: where the mob faces and what its blows reach are left alone, and its head looks where it did.
 * Dragons and the actors of a scene turn their own way, and one that's ridden or rides goes with whoever it's with.
 */
public final class GeoTurn {
	/** One mob's turn: how far its drawn body is from its own (degrees), and how fast that's being made up (degrees a tick). */
	static final class Turn {
		float last, off, speed;
		double time = Double.NaN;

		/** Where the body is drawn, when its own is at {@code yaw}. {@code follows}: it's drawn as it is, but for what it has still to make up. */
		float at(float yaw, double now, boolean follows) {
			float passed = (float) (now - this.time);
			if (!(passed >= 0.0F && passed < LOST)) {
				this.off = this.speed = 0.0F;
			} else if (passed > 0.0F) {
				float turned = Mth.wrapDegrees(yaw - this.last), most = TURNS * passed;
				if (!follows && Math.abs(turned) > most) {
					this.off = Mth.wrapDegrees(this.off + Mth.clamp(turned, -most, most) - turned);
				}
				if (this.off != 0.0F) {
					float want = Math.min(Math.abs(this.off) / SOON, MOST);
					this.speed = Math.min(want, this.speed + QUICKENS * passed);
					float by = Math.min(Math.abs(this.off), this.speed * passed);
					this.off = Math.abs(this.off) < 0.05F ? 0.0F : this.off - Math.copySign(by, this.off);
				} else {
					this.speed = 0.0F;
				}
			}
			this.last = yaw;
			this.time = now;
			return yaw + this.off;
		}
	}

	/** The fastest a body turns by itself (degrees a tick): what's over that is made up after. */
	private static final float TURNS = 10.0F;
	/** Ticks the rest is made up in, the fastest it is, and how fast that comes on. */
	private static final float SOON = 2.5F, MOST = 12.0F, QUICKENS = 4.0F;
	/** Not drawn for this long (ticks), it starts afresh. */
	private static final float LOST = 5.0F;
	/** Further off than this (blocks) it's drawn as it is. */
	private static final double FAR = 96.0;

	private static final Map<LivingEntity, Turn> TURNS_OF = new WeakHashMap<>();
	/** Mobs that are left alone, by the names of their classes: this mod doesn't know them. */
	private static final ClassValue<Boolean> OWN_WAY = new ClassValue<>() {
		@Override
		protected Boolean computeValue(Class<?> type) {
			for (Class<?> over = type; over != null; over = over.getSuperclass()) {
				if (over.getName().equals("com.jaymoskingdoms.dragons.WindDragon") || over.getName().equals("com.jaymoskingdoms.films.FilmActor")) {
					return true;
				}
			}
			return false;
		}
	};

	private GeoTurn() {
	}

	/** Once the state has the mob's own turn, before anything is worked out from it. */
	public static void extract(LivingEntity entity, LivingEntityRenderState state) {
		if (!GeoFootingSetting.on() || state.distanceToCameraSq > FAR * FAR || OWN_WAY.get(entity.getClass())) {
			return;
		}
		Turn turn = TURNS_OF.get(entity);
		if (turn == null) {
			TURNS_OF.put(entity, turn = new Turn());
		}
		float own = state.bodyRot, drawn = turn.at(own, state.ageInTicks, entity.isPassenger() || entity.isVehicle() || entity.isDeadOrDying());
		if (drawn != own) {
			state.bodyRot = drawn;
			state.yRot = Mth.wrapDegrees(state.yRot + (state.isUpsideDown ? drawn - own : own - drawn));
		}
	}
}

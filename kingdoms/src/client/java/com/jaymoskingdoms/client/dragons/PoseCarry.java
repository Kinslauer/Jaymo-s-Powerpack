package com.jaymoskingdoms.client.dragons;

import com.geckolib.animation.AnimationProcessor;
import com.geckolib.animation.object.LoopType;
import com.geckolib.animation.state.AnimationPoint;
import com.geckolib.animation.state.BoneSnapshot;
import com.geckolib.animation.state.ControllerState;
import com.geckolib.cache.animation.Animation;
import com.geckolib.cache.model.BakedGeoModel;
import com.geckolib.cache.model.GeoBone;
import com.geckolib.constant.DataTickets;
import com.geckolib.constant.dataticket.DataTicket;
import com.geckolib.loading.math.MathParser;
import com.geckolib.loading.math.value.Variable;
import com.geckolib.renderer.base.BoneSnapshots;
import com.geckolib.renderer.base.GeoRenderState;
import com.geckolib.renderer.base.RenderPassInfo;
import com.jaymoskingdoms.dragons.WindDragon;
import it.unimi.dsi.fastutil.objects.Reference2DoubleMap;
import it.unimi.dsi.fastutil.objects.Reference2DoubleOpenHashMap;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.util.Mth;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

/**
 * Carries a GeckoLib dragon's pose over from one animation into the next. GeckoLib blends a move that starts or ends by way
 * of the model's bind pose, and works out the animation it's leaving by the new one's clock, so the body sprang as a move
 * began and again as it was done. Here each bone keeps how it was last drawn: when what's playing changes, the
 * difference fades over {@link #TICKS} while the new animation runs on its own time under it, so a blow lands when it did.
 * Drawing only; one is kept by the client for each dragon it draws. Called before anything else touches the bones.
 */
final class PoseCarry {
	/** How long the last pose takes to fade, and how long ago it may have been drawn (ticks). */
	static final float TICKS = 6.0F, LOST = 3.0F;
	/** A bone that moves further than this at once (model pixels) is put away or brought out, not moved. */
	private static final float AWAY = 48.0F;
	private static final int MOST = 8;
	/** How far (of a stride) a walking animation may be from its feet before it's set to them. */
	private static final float OFF = 0.01F;
	private static final Variable CLOCK = MathParser.getVariableFor("query.anim_time");

	static final DataTicket<PoseCarry> CARRY = DataTicket.create("jaymoskingdoms_dragon_carry", PoseCarry.class);
	private static final Map<WindDragon, PoseCarry> KEPT = new WeakHashMap<>();

	private @Nullable BakedGeoModel model;
	private GeoBone[] bones = {};
	/** How each bone was last drawn, and how far that was from the animation now playing. */
	private Quaternionf[] last = {}, off = {};
	private float[] lastAt = {}, offAt = {};
	private final @Nullable Animation[] playing = new Animation[MOST], now = new Animation[MOST];
	private final Reference2DoubleMap<Variable> queries = new Reference2DoubleOpenHashMap<>();
	private final Quaternionf turn = new Quaternionf();
	private final Vector3f angles = new Vector3f();
	private @Nullable Animation going;
	private double time = Double.NaN, began;
	private boolean easing;

	/** From {@code addRenderData}: nothing for one too far off to see it. */
	static void extract(WindDragon dragon, LivingEntityRenderState state) {
		if (state.distanceToCameraSq <= DragonFeet.FAR * DragonFeet.FAR && !state.isInvisible) {
			state.addGeckolibData(CARRY, KEPT.computeIfAbsent(dragon, d -> new PoseCarry()));
		}
	}

	/** First of all from {@code adjustModelBonesForRender}, over what the animations have set. */
	static void apply(RenderPassInfo<LivingEntityRenderState> info, BoneSnapshots snapshots) {
		PoseCarry mine = info.getGeckolibData(CARRY);
		ControllerState[] states = info.getGeckolibData(DataTickets.ANIMATION_CONTROLLER_STATES);
		if (mine != null && states != null) {
			DragonFeet.Now now = info.getGeckolibData(DragonFeet.NOW);
			mine.update(info.model(), states, snapshots, info.renderState().getAnimatableAge(), now == null ? null : now.going(), now == null ? 0.0F : now.through());
		}
	}

	/** {@code going}: the animation it's walking in, drawn from {@code phase} (0 to 1) of the way through, where its feet are; or null. */
	void update(BakedGeoModel model, ControllerState[] states, BoneSnapshots snapshots, double age, @Nullable Animation going, float phase) {
		boolean fresh = this.model != model;
		if (fresh) {
			of(model);
		}
		double dt = age - this.time;
		fresh |= !(dt >= 0.0 && dt < LOST);
		this.time = age;
		boolean changed = plain(states, snapshots, going, phase);
		if (fresh) {
			this.easing = false;
		} else if (changed) {
			this.easing = true;
			this.began = age - Math.min(dt, 1.0);
		}
		float s = this.easing ? (float) (age - this.began) / TICKS : 1.0F, share = s >= 1.0F ? 0.0F : 1.0F - s * s * (3.0F - 2.0F * s);
		this.easing &= s < 1.0F;
		boolean start = this.easing && changed;
		for (int i = 0, o = 0; i < this.bones.length; i++, o += 3) {
			GeoBone bone = this.bones[i];
			BoneSnapshot snap = bone.frameSnapshot;
			float x = 0.0F, y = 0.0F, z = 0.0F;
			if (snap == null) {
				this.turn.rotationZYX(bone.baseRotZ(), bone.baseRotY(), bone.baseRotX());
			} else {
				this.turn.rotationZYX(bone.baseRotZ() + snap.getRotZ(), bone.baseRotY() + snap.getRotY(), bone.baseRotX() + snap.getRotX());
				x = snap.getTranslateX();
				y = snap.getTranslateY();
				z = snap.getTranslateZ();
			}
			Quaternionf off = this.off[i];
			if (start) {
				// what takes the new pose back to the one last drawn, the short way round
				this.turn.conjugate(off).premul(this.last[i]);
				if (off.w < 0.0F) {
					off.mul(-1.0F);
				}
				float dx = this.lastAt[o] - x, dy = this.lastAt[o + 1] - y, dz = this.lastAt[o + 2] - z;
				boolean away = dx * dx + dy * dy + dz * dz > AWAY * AWAY;
				this.offAt[o] = away ? 0.0F : dx;
				this.offAt[o + 1] = away ? 0.0F : dy;
				this.offAt[o + 2] = away ? 0.0F : dz;
			}
			if (this.easing) {
				boolean turned = off.w < 0.99999F, moved = Math.abs(this.offAt[o]) + Math.abs(this.offAt[o + 1]) + Math.abs(this.offAt[o + 2]) > 1.0E-2F;
				if ((turned || moved) && snap == null) {
					snap = snapshots.get(bone);
				}
				if (turned) {
					part(off, share, this.last[i]).mul(this.turn, this.turn).normalize();
					this.turn.getEulerAnglesZYX(this.angles);
					snap.setRotation(this.angles.x - bone.baseRotX(), this.angles.y - bone.baseRotY(), this.angles.z - bone.baseRotZ());
				}
				if (moved) {
					x += this.offAt[o] * share;
					y += this.offAt[o + 1] * share;
					z += this.offAt[o + 2] * share;
					snap.setTranslation(x, y, z);
				}
			}
			this.last[i].set(this.turn);
			this.lastAt[o] = x;
			this.lastAt[o + 1] = y;
			this.lastAt[o + 2] = z;
		}
	}

	/** {@code share} of the turn {@code of} (its {@code w} isn't less than nothing), into {@code to}. */
	private static Quaternionf part(Quaternionf of, float share, Quaternionf to) {
		float half = (float) Math.acos(Math.min(of.w, 1.0F)), by = Mth.sin(half * share) / Math.max(Mth.sin(half), 1.0E-6F);
		return to.set(of.x * by, of.y * by, of.z * by, Mth.cos(half * share));
	}

	/**
	 * Sets the bones to what the animations themselves have them at, where GeckoLib was blending one in or out, and says
	 * whether others are playing than last time. One that's being blended out no longer counts.
	 */
	private boolean plain(ControllerState[] states, BoneSnapshots snapshots, @Nullable Animation going, float phase) {
		boolean again = false;
		int n = 0;
		for (ControllerState state : states) {
			AnimationPoint point = state.animationPoint();
			again |= state.transitionTime() >= 0.0;
			if (point.animation() == going) {
				float off = phase - (float) (point.animTime() / going.length());
				again |= Math.abs(off - Math.round(off)) > OFF;
			}
			if (!ending(state) && n < MOST) {
				this.now[n++] = state.animationPoint().animation();
			}
		}
		// (and its walk is taken up, or let go, wherever its feet are in it)
		boolean changed = this.going != going;
		this.going = going;
		for (int i = 0; i < MOST; i++) {
			if (i >= n) {
				this.now[i] = null;
			}
			changed |= this.now[i] != this.playing[i];
			this.playing[i] = this.now[i];
		}
		if (again) {
			for (GeoBone bone : this.bones) {
				BoneSnapshot snap = bone.frameSnapshot;
				if (snap != null) {
					snap.setRotation(0.0F, 0.0F, 0.0F).setTranslation(0.0F, 0.0F, 0.0F).setScale(1.0F, 1.0F, 1.0F);
				}
			}
			for (ControllerState state : states) {
				if (ending(state)) {
					continue;
				}
				if (state.animationPoint().animation() == going) {
					this.queries.clear();
					this.queries.putAll(state.queryValues());
					state = at(going, going.length() * phase, state.renderState(), this.queries);
				} else if (state.transitionTime() >= 0.0) {
					state = new ControllerState(state.animationPoint(), null, -1.0, 0, state.additive(), state.easingOverride(), state.renderState(), state.queryValues());
				}
				AnimationProcessor.createBoneSnapshots(state, snapshots);
			}
		}
		return changed;
	}

	/** An animation as it is {@code time} seconds in, its sums worked out for then. */
	static ControllerState at(Animation animation, double time, GeoRenderState state, Reference2DoubleMap<Variable> queries) {
		queries.put(CLOCK, time);
		return new ControllerState(AnimationPoint.createFor(animation, null, LoopType.LOOP, time), null, -1.0, 0, false, null, state, queries);
	}

	/** At its first key a blend from nothing is a move starting; anywhere else it's done, and on its way out. */
	private static boolean ending(ControllerState state) {
		return state.transitionTime() >= 0.0 && state.prevAnimationPoint() == null && state.animationPoint().animTime() > 0.0;
	}

	private void of(BakedGeoModel model) {
		this.model = model;
		this.bones = model.boneLookup().get().values().toArray(GeoBone[]::new);
		this.last = new Quaternionf[this.bones.length];
		this.off = new Quaternionf[this.bones.length];
		for (int i = 0; i < this.bones.length; i++) {
			this.last[i] = new Quaternionf();
			this.off[i] = new Quaternionf();
		}
		this.lastAt = new float[this.bones.length * 3];
		this.offAt = new float[this.bones.length * 3];
	}
}

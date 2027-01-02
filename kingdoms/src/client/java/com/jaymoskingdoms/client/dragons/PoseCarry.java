package com.jaymoskingdoms.client.dragons;

import com.geckolib.animation.AnimationController;
import com.geckolib.animation.object.LoopType;
import com.geckolib.animation.state.AnimationPoint;
import com.geckolib.animation.state.AnimationTimeline;
import com.geckolib.animation.state.BoneSnapshot;
import com.geckolib.animation.state.ControllerState;
import com.geckolib.cache.animation.Animation;
import com.geckolib.cache.animation.BoneAnimation;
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
import java.util.Set;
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
	/** A bone smaller than this, of its own size, is hidden. */
	private static final float GONE = 0.05F;
	private static final int MOST = 8;
	private static final Variable CLOCK = MathParser.getVariableFor("query.anim_time");

	/** In place of an animation that's done. */
	static final ControllerState NOTHING = new ControllerState(AnimationPoint.createFor(new Animation("", 0.0, LoopType.PLAY_ONCE, new BoneAnimation[0], Set.of(), Animation.KeyframeMarkers.EMPTY), null, LoopType.PLAY_ONCE, 0.0),
		null, -1.0, 0, false, null, null, new Reference2DoubleOpenHashMap<>());

	static final DataTicket<PoseCarry> CARRY = DataTicket.create("jaymoskingdoms_dragon_carry", PoseCarry.class);
	private static final Map<WindDragon, PoseCarry> KEPT = new WeakHashMap<>();

	private @Nullable BakedGeoModel model;
	private GeoBone[] bones = {};
	/** How each bone was last drawn, and how far that was from the animation now playing. */
	private Quaternionf[] last = {}, off = {};
	private float[] lastAt = {}, offAt = {};
	/** The same for how big each bone is drawn. */
	private float[] lastSize = {}, offSize = {};
	private final @Nullable Animation[] playing = new Animation[MOST];
	private final Quaternionf turn = new Quaternionf();
	private final Vector3f angles = new Vector3f();
	private @Nullable Animation going;
	private double time = Double.NaN, began, asked = Double.NaN;
	private boolean easing;
	/** Its walk has just been set to where its feet are in it, from elsewhere in it. */
	boolean leaps;

	/** From {@code addRenderData}: nothing for one too far off to see it. */
	static void extract(WindDragon dragon, LivingEntityRenderState state) {
		if (state.distanceToCameraSq <= DragonFeet.FAR * DragonFeet.FAR && !state.isInvisible) {
			PoseCarry mine = KEPT.computeIfAbsent(dragon, d -> new PoseCarry());
			state.addGeckolibData(CARRY, mine);
			double age = state.getAnimatableAge();
			mine.asked = onward(age, mine.asked);
			if (mine.asked != age) {
				state.addGeckolibData(DataTickets.TICK, mine.asked);
			}
		}
	}

	/**
	 * The time {@code now}, or {@code last} if that was a part of a tick later: something else had asked how it looks at the tick's end
	 * (a screen, a camera). Gone back by a hair, all that eases would start afresh, and GeckoLib stops a clip it has just begun.
	 */
	static double onward(double now, double last) {
		return now < last && now > last - 1.0 ? last : now;
	}

	/** Its walk leaps to another part of itself: that's eased over as well. */
	static void leaps(WindDragon dragon) {
		PoseCarry mine = KEPT.get(dragon);
		if (mine != null) {
			mine.leaps = true;
		}
	}

	/** First of all from {@code adjustModelBonesForRender}, over what the animations have set. */
	static void apply(RenderPassInfo<LivingEntityRenderState> info, BoneSnapshots snapshots) {
		PoseCarry mine = info.getGeckolibData(CARRY);
		ControllerState[] states = info.getGeckolibData(DataTickets.ANIMATION_CONTROLLER_STATES);
		if (mine != null && states != null) {
			DragonFeet.Now now = info.getGeckolibData(DragonFeet.NOW);
			mine.update(info.model(), states, snapshots, info.renderState().getAnimatableAge(), now == null ? null : now.going());
		}
	}

	/** {@code going}: the animation it's walking in, or null. */
	void update(BakedGeoModel model, ControllerState[] states, BoneSnapshots snapshots, double age, @Nullable Animation going) {
		boolean fresh = this.model != model;
		if (fresh) {
			of(model);
		}
		double dt = age - this.time;
		fresh |= !(dt >= 0.0 && dt < LOST);
		this.time = age;
		boolean changed = others(states, going) | this.leaps;
		this.leaps = false;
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
			float x = 0.0F, y = 0.0F, z = 0.0F, wide = 1.0F, high = 1.0F, deep = 1.0F;
			if (snap == null) {
				this.turn.rotationZYX(bone.baseRotZ(), bone.baseRotY(), bone.baseRotX());
			} else {
				this.turn.rotationZYX(bone.baseRotZ() + snap.getRotZ(), bone.baseRotY() + snap.getRotY(), bone.baseRotX() + snap.getRotX());
				x = snap.getTranslateX();
				y = snap.getTranslateY();
				z = snap.getTranslateZ();
				wide = snap.getScaleX();
				high = snap.getScaleY();
				deep = snap.getScaleZ();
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
				// (what's made next to nothing is hidden, and shown again, at once)
				boolean hides = Math.min(wide, Math.min(high, deep)) < GONE || Math.min(this.lastSize[o], Math.min(this.lastSize[o + 1], this.lastSize[o + 2])) < GONE;
				this.offSize[o] = hides ? 0.0F : this.lastSize[o] - wide;
				this.offSize[o + 1] = hides ? 0.0F : this.lastSize[o + 1] - high;
				this.offSize[o + 2] = hides ? 0.0F : this.lastSize[o + 2] - deep;
			}
			if (this.easing) {
				boolean turned = off.w < 0.99999F, moved = Math.abs(this.offAt[o]) + Math.abs(this.offAt[o + 1]) + Math.abs(this.offAt[o + 2]) > 1.0E-2F;
				// (a folded wing's skin is drawn narrower: it's spread with the wing)
				boolean sized = Math.abs(this.offSize[o]) + Math.abs(this.offSize[o + 1]) + Math.abs(this.offSize[o + 2]) > 1.0E-3F;
				if ((turned || moved || sized) && snap == null) {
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
				if (sized) {
					wide += this.offSize[o] * share;
					high += this.offSize[o + 1] * share;
					deep += this.offSize[o + 2] * share;
					snap.setScale(wide, high, deep);
				}
			}
			this.last[i].set(this.turn);
			this.lastAt[o] = x;
			this.lastAt[o + 1] = y;
			this.lastAt[o + 2] = z;
			this.lastSize[o] = wide;
			this.lastSize[o + 1] = high;
			this.lastSize[o + 2] = deep;
		}
	}

	/** {@code share} of the turn {@code of} (its {@code w} isn't less than nothing), into {@code to}. */
	private static Quaternionf part(Quaternionf of, float share, Quaternionf to) {
		float half = (float) Math.acos(Math.min(of.w, 1.0F)), by = Mth.sin(half * share) / Math.max(Mth.sin(half), 1.0E-6F);
		return to.set(of.x * by, of.y * by, of.z * by, Mth.cos(half * share));
	}

	/** Whether others are playing than last time. */
	private boolean others(ControllerState[] states, @Nullable Animation going) {
		// (its walk is taken up, or let go, wherever its feet are in it)
		boolean changed = this.going != going;
		this.going = going;
		int n = 0;
		for (ControllerState state : states) {
			Animation animation = state.animationPoint().animation();
			if (animation != NOTHING.animationPoint().animation() && n < MOST) {
				changed |= this.playing[n] != animation;
				this.playing[n++] = animation;
			}
		}
		for (; n < MOST; n++) {
			changed |= this.playing[n] != null;
			this.playing[n] = null;
		}
		return changed;
	}

	/**
	 * Takes GeckoLib's own blends out of what it's about to work the bones out from: one that's being blended out no longer
	 * counts, and one that's blended in is there at once. Before the bones are posed, so each animation is worked out once.
	 */
	static void settle(ControllerState[] states) {
		for (int i = 0; i < states.length; i++) {
			ControllerState state = states[i];
			if (ending(state)) {
				states[i] = NOTHING;
			} else if (state.transitionTime() >= 0.0) {
				states[i] = new ControllerState(state.animationPoint(), null, -1.0, 0, state.additive(), state.easingOverride(), state.renderState(), state.queryValues());
			}
		}
	}

	/** From {@code extractRenderState}, after all else. */
	static void settle(LivingEntityRenderState state) {
		ControllerState[] states = state.getGeckolibData(DataTickets.ANIMATION_CONTROLLER_STATES);
		if (states != null && state.getGeckolibData(CARRY) != null) {
			settle(states);
		}
	}

	/**
	 * Has a walking animation's own controller come to {@code through} (0 to 1) of the way through it as it's next asked, {@code dt} ticks
	 * after it last was: it's then worked out once, where the feet are, and the sounds in it are heard as they're passed.
	 */
	static boolean keep(AnimationController<?> move, float through, double dt) {
		AnimationTimeline timeline = move.getTimeline();
		if (timeline == null || dt <= 0.0) {
			return false;
		}
		double now = move.getCurrentTimelineTime(), step = dt / 20.0;
		AnimationTimeline.Stage stage = timeline.getAnimationStage(now);
		double length = stage.animation().length(), by = stage.startTime() + through * length - now;
		if (now >= stage.startTime() && by < 0.0) {
			by += length;
		}
		boolean leaps = now < stage.startTime() || now > stage.endTime() || by > Math.max(length * 0.15, step * 3.0);
		if (leaps) {
			// it's blending, or its feet are elsewhere in it: {@link PoseCarry} eases over this
			by = Math.min(step, through * length);
			move.setTimelineTime(stage.startTime() + through * length - by);
		}
		move.setAnimationSpeed(by / step);
		return leaps;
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
		this.lastSize = new float[this.bones.length * 3];
		this.offSize = new float[this.bones.length * 3];
	}
}

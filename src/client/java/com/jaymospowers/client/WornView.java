package com.jaymospowers.client;

import com.jaymospowers.client.baubles.artifacts.worn.model.TransformCopyingHumanoidModel;
import com.jaymospowers.client.mixin.ModelPartCubesAccessor;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import org.jspecify.annotations.Nullable;

/**
 * Something worn whose model isn't a {@link HumanoidModel} itself but has the body it's on animated once more and goes where that went: the
 * game's own pose, for our poses are laid on humanoid models as they're drawn. It stood, walked and crouched in there while the one in it
 * fought, crawled or lay. Such a model is drawn as a humanoid one made of the very same parts, and gets all that other armour gets: every
 * pose, the guard over them, and its elbows and knees folded. It's told by what it has, not by whose it is.
 */
public final class WornView extends HumanoidModel<HumanoidRenderState> implements PosedCopy.Holder {
	private static final String[] PARTS = {"head", "body", "right_arm", "left_arm", "right_leg", "left_leg"};
	/** How many pictures a view may be waiting to be drawn, and how many of one model there are at most. */
	private static final int WAITS = 2, MOST = 64;
	private static final Field[] NONE = {};

	/** Of each kind of model, the humanoid models it has (none: it isn't of this kind). */
	private static final ClassValue<Field[]> BODIES = new ClassValue<>() {
		@Override
		protected Field[] computeValue(Class<?> type) {
			List<Field> found = new ArrayList<>();
			if (!HumanoidModel.class.isAssignableFrom(type)) {
				for (Class<?> c = type; c != null && c != Model.class && c != Object.class; c = c.getSuperclass()) {
					for (Field field : c.getDeclaredFields()) {
						if (!Modifier.isStatic(field.getModifiers()) && HumanoidModel.class.isAssignableFrom(field.getType()) && field.trySetAccessible()) {
							found.add(field);
						}
					}
				}
			}
			return found.isEmpty() ? NONE : found.toArray(NONE);
		}
	};

	/** The views of one model's parts, used in turn: it may be drawn on many bodies in a picture, each waiting for its own pose. */
	public static final class Views {
		private final List<WornView> all = new ArrayList<>();
		private int next;
		private boolean unfit;
		private final ModelPart[] bare = new ModelPart[1];
		/** The same for a coat that hangs over the thighs, used in turn like the views; null until it's known to be one. */
		private @Nullable List<HungCoat> coats;
		private final ModelPart[] coat = new ModelPart[1];
		private boolean stiff;
		private int nextCoat;
	}

	/** Where they're kept: on the model's root. */
	public interface Kept {
		@Nullable Views jaymospowers$views();

		void jaymospowers$views(Views views);
	}

	private static long picture;
	private static final float[] KNEES = new float[6], STRAIGHT = new float[6];

	private final ModelPart parts;
	private Model<Object> worn;
	private boolean posed;
	private long used;

	private WornView(ModelPart root, ModelPart parts, Model<Object> worn) {
		super(root);
		this.parts = parts;
		this.worn = worn;
	}

	static void init() {
		LevelRenderEvents.COLLECT_SUBMITS.register(context -> picture++);
	}

	/** What {@code model} is to be drawn as with {@code state}: a view of it, or itself. */
	public static Model<?> of(Model<?> model, @Nullable Object state) {
		if (!(state instanceof HumanoidRenderState) || model instanceof HumanoidModel<?>) {
			return model;
		}
		Field[] bodies = BODIES.get(model.getClass());
		HumanoidModel<?> body = bodies.length == 0 ? null : body(model, bodies);
		if (body == null) {
			return model;
		}
		WornView view = view(model);
		if (view == null) {
			return model;
		}
		view.used = picture;
		view.posed = PosedCopy.of(body);
		return view;
	}

	/** The body {@code model} goes by: a humanoid model that isn't of its own parts. */
	private static @Nullable HumanoidModel<?> body(Model<?> model, Field[] bodies) {
		try {
			for (Field field : bodies) {
				if (field.get(model) instanceof HumanoidModel<?> body && body.root() != model.root()) {
					return body;
				}
			}
		} catch (IllegalAccessException e) {
			// (left as it is)
		}
		return null;
	}

	/** What {@code part} is made of, without where it is: for one that's drawn later than it's posed, and posed for another body by then. */
	public static ModelPart[] bare(ModelPart part) {
		Views views = views(part);
		ModelPart bare = views.bare[0];
		if (bare == null) {
			ModelPartCubesAccessor access = (ModelPartCubesAccessor) (Object) part;
			bare = views.bare[0] = new ModelPart(access.jaymospowers$cubes(), access.jaymospowers$children());
		}
		bare.visible = part.visible;
		bare.skipDraw = part.skipDraw;
		return views.bare;
	}

	/** As {@link #bare}, on the trunk of {@code body}: a coat that hangs down over the legs hangs over them. */
	public static ModelPart[] worn(ModelPart part, @Nullable HumanoidModel<?> body, @Nullable HumanoidRenderState state) {
		ModelPart[] bare = bare(part);
		Views views = views(part);
		if (body == null || state == null || views.stiff) {
			return bare;
		}
		if (views.coats == null) {
			if (!HungCoat.is(part)) {
				views.stiff = true;
				return bare;
			}
			views.coats = new ArrayList<>();
		}
		int count = views.coats.size(), next = views.nextCoat < count ? views.nextCoat : 0;
		HungCoat coat = count == 0 ? null : views.coats.get(next);
		if (coat == null || picture - coat.used < WAITS && count < MOST) {
			next = Math.min(views.nextCoat, count);
			views.coats.add(next, coat = HungCoat.of(part));
		}
		views.nextCoat = next + 1;
		coat.used = picture;
		coat.hang(body.body, body.rightLeg, body.leftLeg, WornFolds.stiffLegs(state) ? STRAIGHT : LimbBends.legs(body, state, KNEES),
			!state.legsEquipment.isEmpty() || !state.feetEquipment.isEmpty());
		coat.part.visible = part.visible;
		coat.part.skipDraw = part.skipDraw;
		views.coat[0] = coat.part;
		return views.coat;
	}

	private static Views views(ModelPart part) {
		Kept kept = (Kept) (Object) part;
		Views views = kept.jaymospowers$views();
		if (views == null) {
			kept.jaymospowers$views(views = new Views());
		}
		return views;
	}

	@SuppressWarnings("unchecked")
	private static @Nullable WornView view(Model<?> model) {
		Views views = views(model.root());
		if (views.unfit) {
			return null;
		}
		Model<Object> worn = (Model<Object>) model;
		int count = views.all.size();
		if (count > 0) {
			int next = views.next < count ? views.next : 0;
			WornView view = views.all.get(next);
			if (picture - view.used >= WAITS || count >= MOST) {
				views.next = next + 1;
				view.worn = worn;
				return view;
			}
		}
		ModelPart root = root(model.root());
		if (root == null) {
			views.unfit = true;
			return null;
		}
		WornView view = new WornView(root, model.root(), worn);
		views.all.add(views.next = Math.min(views.next, count), view);
		views.next++;
		return view;
	}

	/** A root with all that {@code own} has, and something empty for each part of a body it hasn't; null if it has none, or can't have a hat. */
	private static @Nullable ModelPart root(ModelPart own) {
		ModelPartCubesAccessor access = (ModelPartCubesAccessor) (Object) own;
		Map<String, ModelPart> children = new LinkedHashMap<>(access.jaymospowers$children());
		boolean any = false;
		for (String name : PARTS) {
			any |= children.containsKey(name);
			children.computeIfAbsent(name, n -> new ModelPart(List.of(), new LinkedHashMap<>()));
		}
		ModelPart head = children.get("head");
		if (any && !head.hasChild("hat")) {
			try {
				((ModelPartCubesAccessor) (Object) head).jaymospowers$children().put("hat", new ModelPart(List.of(), new LinkedHashMap<>()));
			} catch (UnsupportedOperationException e) {
				return null;
			}
		}
		return any ? new ModelPart(access.jaymospowers$cubes(), children) : null;
	}

	@Override
	public void setupAnim(HumanoidRenderState state) {
		this.worn.setupAnim(state);
		ModelPart to = this.root(), from = this.parts;
		to.x = from.x;
		to.y = from.y;
		to.z = from.z;
		to.xRot = from.xRot;
		to.yRot = from.yRot;
		to.zRot = from.zRot;
		to.xScale = from.xScale;
		to.yScale = from.yScale;
		to.zScale = from.zScale;
		to.visible = from.visible;
		to.skipDraw = from.skipDraw;
		// (the trinkets' own model has seen to that)
		if (!this.posed && !(((Object) this.worn) instanceof TransformCopyingHumanoidModel<?>)) {
			WornPose.fit(this, state);
		}
	}

	/** Whether the body it goes by was left in our poses already. */
	@Override
	public boolean carriesPose() {
		return this.posed;
	}
}

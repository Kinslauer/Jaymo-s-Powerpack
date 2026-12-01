package com.jaymoskitchen.client.corpse;

import com.jaymoskitchen.JaymosKitchen;
import com.jaymoskitchen.client.ragdoll.LooseParts;
import com.jaymoskitchen.client.ragdoll.RagdollPose;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

/**
 * Andy: a dead seagull "did not look like it. the eyes were still open and it sat straight up". Alex's Mobs draws its
 * animals from boxes of its own and gives the game an empty model, so nothing done to a body's model or texture (the
 * ragdoll, the loose wings and neck, the shut eyes) ever reached one. Each of its models is copied once as the game's own
 * parts, never drawn: a body's pose is worked out on that copy, from how the animal stands, and put on Alex's boxes
 * just before they're drawn; its eyes are found on the copy too.
 * <p>
 * All by reflection: a model that can't be read is drawn as Alex draws it.
 */
public final class AlexBodies {
	/** The state being drawn by Alex's renderer, for its texture. Render thread only. */
	public static @Nullable EntityRenderState drawing;

	/** One box of Alex's and the part that copies it. */
	private record Pair(Object box, ModelPart part) {
	}

	/** A copied model; {@code model} null when it couldn't be copied. */
	private record Copy(@Nullable Model<Object> model, List<Pair> pairs) {
	}

	private static final class Parts extends Model<Object> {
		Parts(ModelPart root) {
			super(root, RenderTypes::entityCutout);
		}
	}

	private static final Map<Object, Copy> COPIES = new WeakHashMap<>();
	private static final Map<Class<?>, Map<String, Field>> FIELDS = new HashMap<>();

	private AlexBodies() {
	}

	/** On a just-animated Alex's model: posed as the body it's drawing, if it's one. */
	public static void pose(Object alex, EntityRenderState state) {
		if (state.getData(RagdollPose.KEY) == null && state.getData(LooseParts.KEY) == null && state.getData(Limp.KEY) == null
			&& state.getData(Pinned.KEY) == null) {
			return;
		}
		Copy copy = copy(alex);
		if (copy.model == null) {
			return;
		}
		for (Pair pair : copy.pairs) {
			pair.part.resetPose();
		}
		Limp.apply(copy.model, state);
		RagdollPose.apply(copy.model, state);
		try {
			for (Pair pair : copy.pairs) {
				ModelPart part = pair.part;
				set(pair.box, "rotationPointX", part.x);
				set(pair.box, "rotationPointY", part.y);
				set(pair.box, "rotationPointZ", part.z);
				set(pair.box, "rotateAngleX", part.xRot);
				set(pair.box, "rotateAngleY", part.yRot);
				set(pair.box, "rotateAngleZ", part.zRot);
			}
		} catch (ReflectiveOperationException e) {
			fail(alex, e);
		}
	}

	/** The texture to draw Alex's model with: its eyes shut (and skinned, gutted or weathered) if it's a body's. */
	public static Identifier texture(Object alex, Identifier texture) {
		EntityRenderState state = drawing;
		if (state == null || !ClosedEyes.closed(state)) {
			return texture;
		}
		Copy copy = copy(alex);
		return copy.model == null ? texture
			: Dressed.texture(copy.model, state, ClosedEyes.texture(copy.model, state, texture));
	}

	private static Copy copy(Object alex) {
		Copy copy = COPIES.get(alex);
		if (copy == null) {
			try {
				copy = read(alex);
				COPIES.put(alex, copy);
			} catch (ReflectiveOperationException | RuntimeException e) {
				copy = fail(alex, e);
			}
		}
		return copy;
	}

	private static Copy fail(Object alex, Exception e) {
		JaymosKitchen.LOGGER.warn("Couldn't pose a body of Alex's Mobs' {}", alex.getClass().getName(), e);
		Copy none = new Copy(null, List.of());
		COPIES.put(alex, none);
		return none;
	}

	private static Copy read(Object alex) throws ReflectiveOperationException {
		List<Pair> pairs = new ArrayList<>();
		java.lang.reflect.Method parts = alex.getClass().getMethod("parts");
		parts.setAccessible(true);
		Map<String, ModelPart> children = children((Iterable<?>) parts.invoke(alex), pairs);
		if (children.isEmpty()) {
			throw new NoSuchFieldException("no boxes");
		}
		return new Copy(new Parts(new ModelPart(List.of(), children)), pairs);
	}

	private static Map<String, ModelPart> children(Iterable<?> boxes, List<Pair> pairs) throws ReflectiveOperationException {
		Map<String, ModelPart> out = new LinkedHashMap<>();
		for (Object box : boxes) {
			if (field(box.getClass(), "boxName") == null) {
				// not one of its posable boxes
				continue;
			}
			String name = get(box, "boxName") instanceof String s && !s.isEmpty() ? s : "part";
			while (out.containsKey(name)) {
				name += "_";
			}
			out.put(name, part(box, pairs));
		}
		return out;
	}

	private static ModelPart part(Object box, List<Pair> pairs) throws ReflectiveOperationException {
		List<ModelPart.Cube> cubes = new ArrayList<>();
		for (Object cube : (Iterable<?>) get(box, "cubeList")) {
			cubes.add(cube(cube, number(box, "textureWidth"), number(box, "textureHeight")));
		}
		ModelPart part = new ModelPart(cubes, children((Iterable<?>) get(box, "childModels"), pairs));
		part.setInitialPose(PartPose.offsetAndRotation(number(box, "defaultPositionX"), number(box, "defaultPositionY"),
			number(box, "defaultPositionZ"), number(box, "defaultRotationX"), number(box, "defaultRotationY"), number(box, "defaultRotationZ")));
		part.resetPose();
		pairs.add(new Pair(box, part));
		return part;
	}

	/** A box as drawn, its place on the texture read back from its corners (the top left one any of its faces uses). */
	private static ModelPart.Cube cube(Object cube, float texWidth, float texHeight) throws ReflectiveOperationException {
		float u = Float.MAX_VALUE, v = Float.MAX_VALUE;
		for (Object quad : (Object[]) get(cube, "quads")) {
			for (Object vertex : (Object[]) get(quad, "vertexPositions")) {
				u = Math.min(u, number(vertex, "textureU"));
				v = Math.min(v, number(vertex, "textureV"));
			}
		}
		float x = number(cube, "posX1"), y = number(cube, "posY1"), z = number(cube, "posZ1");
		return new ModelPart.Cube(Math.round(u * texWidth), Math.round(v * texHeight), x, y, z, number(cube, "posX2") - x,
			number(cube, "posY2") - y, number(cube, "posZ2") - z, 0.0F, 0.0F, 0.0F, false, texWidth, texHeight,
			EnumSet.allOf(Direction.class));
	}

	private static float number(Object of, String name) throws ReflectiveOperationException {
		return ((Number) get(of, name)).floatValue();
	}

	private static Object get(Object of, String name) throws ReflectiveOperationException {
		Field field = field(of.getClass(), name);
		if (field == null) {
			throw new NoSuchFieldException(of.getClass().getName() + "." + name);
		}
		return field.get(of);
	}

	private static void set(Object of, String name, float value) throws ReflectiveOperationException {
		Field field = field(of.getClass(), name);
		if (field == null) {
			throw new NoSuchFieldException(of.getClass().getName() + "." + name);
		}
		field.setFloat(of, value);
	}

	/** The field called {@code name} nearest {@code type} (a box hides its parent class's own lists and size). */
	private static @Nullable Field field(Class<?> type, String name) {
		return FIELDS.computeIfAbsent(type, t -> new HashMap<>()).computeIfAbsent(name, n -> {
			for (Class<?> c = type; c != null; c = c.getSuperclass()) {
				try {
					Field field = c.getDeclaredField(n);
					field.setAccessible(true);
					return field;
				} catch (NoSuchFieldException e) {
					// further up
				}
			}
			return null;
		});
	}
}

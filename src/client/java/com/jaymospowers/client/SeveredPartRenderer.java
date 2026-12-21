package com.jaymospowers.client;

import com.jaymoskitchen.client.corpse.CorpseRenderer;
import com.jaymospowers.core.Dismember;
import com.jaymospowers.core.SeveredPart;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.TagParser;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.util.ProblemReporter;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.PlayerModelType;
import net.minecraft.world.entity.player.PlayerSkin;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

/**
 * A severed head or limb: the body it came off is drawn (by its own renderer, or a player's model in their skin) with
 * only that part showing (see {@link Dismembered#ONLY}), moved so the part's middle sits on this entity and turned
 * over as it tumbles, with its cut end capped by the body's cross-section ({@link Dismembered.CutKind}). Not drawn for
 * the player looking out from it.
 */
public final class SeveredPartRenderer extends EntityRenderer<SeveredPart, SeveredPartRenderer.State> {
	public static final class State extends EntityRenderState {
		@Nullable EntityRenderState body;
		@Nullable EntityRenderer<?, ?> bodyRenderer;
		boolean player;
		boolean hidden;
		/** The part itself, for the blood and dirt laid over a player's (BloodCoatLayer#submitSeveredPlayer). */
		@Nullable SeveredPart part;
		Dismembered.@Nullable CutKind cutKind;
		float yaw;
		float spin;
		float spinAxis;
		/** How far it has come to lie (0 to 1), and the snow lying over the ground it's on (blocks). */
		float lay, snow;
		/** How far it has sunk into the ground at the end of an untouched part's time (blocks, SeveredPart#sunk). */
		float sunk;
		/** Where the part's middle is, from the body's feet, as the body is drawn (blocks). */
		final Vector3f centre = new Vector3f();
		final AvatarRenderState avatar = new AvatarRenderState();
	}

	/** Severed part → the body it's drawn from (client only, never in the world). */
	private static final Map<SeveredPart, Entity> BODIES = new WeakHashMap<>();
	/** How far each limb's parents move it (model units), worked out once per model part. */
	private static final java.util.Map<ModelPart, Vector3f> HUNG_FROM = java.util.Collections.synchronizedMap(new java.util.WeakHashMap<>());
	private final PlayerModel wide;
	private final PlayerModel slim;

	public SeveredPartRenderer(EntityRendererProvider.Context context) {
		super(context);
		this.shadowRadius = 0.2F;
		// (0.11.39) Kitchen's player corpse layers, not the vanilla player ones: Fresh Animations would animate a dead
		// player's lost arm or head as if it were still on them
		this.wide = new PlayerModel(context.bakeLayer(CorpseRenderer.PLAYER_BODY), false);
		this.slim = new PlayerModel(context.bakeLayer(CorpseRenderer.PLAYER_BODY_SLIM), true);
	}

	@Override
	public State createRenderState() {
		return new State();
	}

	/** A head with its spine hanging from it is culled by the spine's reach too, not its own little box. */
	@Override
	protected net.minecraft.world.phys.AABB getBoundingBoxForCulling(SeveredPart entity, float partialTicks) {
		net.minecraft.world.phys.AABB box = super.getBoundingBoxForCulling(entity, partialTicks);
		return entity.hasSpine() ? box.inflate(1.0) : box;
	}

	@Override
	public void extractRenderState(SeveredPart entity, State state, float partialTicks) {
		super.extractRenderState(entity, state, partialTicks);
		state.displayFireAnimation = false;
		state.hidden = entity == Minecraft.getInstance().getCameraEntity();
		state.yaw = entity.getYRot() + Mth.rotLerp(partialTicks, entity.turnO, entity.turn);
		net.minecraft.world.entity.player.Player carrier = com.jaymospowers.core.Carry.carrierOf(entity);
		if (carrier != null) {
			// in a hand: where the hand is this frame, not lerped from where it was a tick ago (the part may tick before its
			// carrier does, and then trails it by a tick: see SeveredPart#heldAt)
			net.minecraft.world.phys.Vec3 at = entity.heldAt(carrier, partialTicks);
			state.x = at.x;
			state.y = at.y;
			state.z = at.z;
			state.yaw = Mth.rotLerp(partialTicks, carrier.yBodyRotO, carrier.yBodyRot);
		}
		state.lay = Mth.lerp(partialTicks, entity.layO, entity.lay);
		state.snow = snow(entity);
		state.sunk = entity.sunk(partialTicks);
		state.spin = Mth.lerp(partialTicks, entity.spinO, entity.spin);
		state.spinAxis = entity.axis();
		state.body = null;
		state.bodyRenderer = null;
		state.part = entity;
		state.cutKind = null;
		int part = entity.part();
		String first = Dismembered.names(part)[0];
		state.player = entity.owner().isPresent() || entity.look().contains("\"minecraft:player\"");
		// (0.11.79) a player's part comes off the villager MCA draws them as, when there is one (as their corpse does)
		Entity look = state.player ? com.jaymoskitchen.client.corpse.McaLooks.of(entity.owner()) : null;
		if (state.player && look == null) {
			AvatarRenderState avatar = state.avatar;
			avatar.skin = skin(entity.owner(), entity.look());
			avatar.showCape = false;
			avatar.lightCoords = state.lightCoords;
			avatar.outlineColor = state.outlineColor;
			avatar.walkAnimationPos = 0.0F;
			avatar.walkAnimationSpeed = 0.0F;
			avatar.yRot = 0.0F;
			avatar.xRot = 0.0F;
			avatar.nameTag = null;
			avatar.arrowCount = 0;
			avatar.stingerCount = 0;
			avatar.setData(Dismembered.ONLY, part);
			avatar.setData(com.jaymoskitchen.client.archery.StuckArrowsLayer.KEY, null);
			state.cutKind = Dismembered.markSevered(entity, null, avatar);
			dressAsBody(entity, avatar);
			PlayerModel model = avatar.skin.model() == PlayerModelType.SLIM ? this.slim : this.wide;
			// a player is drawn flipped and lifted (see submit): the part's middle, as it ends up
			Vector3f mid = middle(model.root(), first);
			state.centre.set(-mid.x / 16.0F, 1.501F - mid.y / 16.0F, mid.z / 16.0F).mul(0.9375F);
			return;
		}
		state.player = false;
		Entity body = look != null ? look : body(entity);
		if (body == null) {
			return;
		}
		body.setPos(entity.getX(), entity.getY(), entity.getZ());
		body.xo = entity.xo;
		body.yo = entity.yo;
		body.zo = entity.zo;
		body.xOld = entity.xOld;
		body.yOld = entity.yOld;
		body.zOld = entity.zOld;
		EntityRenderer<? super Entity, ?> renderer = this.entityRenderDispatcher.getRenderer(body);
		EntityRenderState bodyState = renderer.createRenderState(body, partialTicks);
		bodyState.nameTag = null;
		bodyState.displayFireAnimation = false;
		bodyState.setData(Dismembered.ONLY, part);
		bodyState.setData(com.jaymoskitchen.client.archery.StuckArrowsLayer.KEY, null);
		if (bodyState instanceof AvatarRenderState avatar) {
			avatar.arrowCount = 0;
			avatar.stingerCount = 0;
		}
		state.cutKind = Dismembered.markSevered(entity, body, bodyState);
		com.jaymospowers.client.blood.BloodCoatLayer.severed(entity, bodyState);
		dressAsBody(entity, bodyState);
		if (look != null) {
			// MCA's villager for the player isn't in the world: lit where the part lies
			bodyState.lightCoords = state.lightCoords;
		}
		float scale = 1.0F;
		if (bodyState instanceof LivingEntityRenderState living) {
			living.hasRedOverlay = false;
			living.deathTime = 0.0F;
			living.walkAnimationPos = 0.0F;
			living.walkAnimationSpeed = 0.0F;
			living.bodyRot = 0.0F;
			living.yRot = 0.0F;
			living.xRot = 0.0F;
			scale = living.scale;
		}
		// the first of the part's names this model has (a creature's arm isn't called "right_arm")
		ModelPart root = renderer instanceof LivingEntityRenderer<?, ?, ?> living ? living.getModel().root() : null;
		ModelPart own = root != null ? Dismembered.limb(root, part) : null;
		Vector3f mid = own != null ? middle(root, own) : null;
		Float geoHeight = mid == null ? geoHeight(renderer, bodyState, part) : null;
		if (mid != null) {
			// drawn turned round (facing 0), flipped and lifted: model units to blocks from its feet
			state.centre.set(mid.x / 16.0F, 1.501F - mid.y / 16.0F, -mid.z / 16.0F).mul(scale);
		} else if (geoHeight != null) {
			// a GeckoLib mob's bone (pivots measured up from its feet): at that height, on its middle line
			state.centre.set(0.0F, geoHeight / 16.0F * scale, 0.0F);
		} else {
			state.centre.set(0.0F, entity.bodyHeight() * 0.85F, 0.0F);
		}
		state.body = bodyState;
		state.bodyRenderer = renderer;
	}

	/**
	 * Off a body lying dead (Jaymo's Kitchen): drawn as that body is, rotted, charred, greyed or skinned (its Dressed
	 * paint, as Kitchen's corpse renderer marks it; with streamer safe on, no rotten patches or bare bone), eyes shut.
	 * Kitchen's paint is reached by name ({@link KitchenPaint}): Powers builds against an older Kitchen jar.
	 */
	private static void dressAsBody(SeveredPart entity, EntityRenderState bodyState) {
		int dressed = entity.dressed();
		if (dressed < 0) {
			return;
		}
		KitchenPaint.mark(bodyState, dressed, entity.wear(), com.jaymospowers.client.blood.BloodSettings.streamerSafe());
		com.jaymoskitchen.client.corpse.ClosedEyes.mark(bodyState);
	}

	/** Kitchen's {@code Dressed} and {@code Wear}, by name; with a Kitchen too old to have them, parts are drawn plain. */
	private static final class KitchenPaint {
		private static net.fabricmc.fabric.api.client.rendering.v1.@Nullable RenderStateDataKey<Integer> key;
		private static java.lang.reflect.@Nullable Method texture;
		private static int shift, paintMask, dark, bare;
		private static boolean ready;

		static {
			try {
				Class<?> dressed = Class.forName("com.jaymoskitchen.client.corpse.Dressed");
				Class<?> wear = Class.forName("com.jaymoskitchen.corpse.Wear");
				@SuppressWarnings("unchecked")
				var found = (net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey<Integer>) dressed.getField("KEY").get(null);
				key = found;
				texture = dressed.getMethod("texture", net.minecraft.client.model.Model.class, Object.class, Identifier.class);
				shift = dressed.getField("WEAR_SHIFT").getInt(null);
				paintMask = wear.getField("PAINT_MASK").getInt(null);
				dark = wear.getField("DARK").getInt(null);
				bare = wear.getField("BARE").getInt(null);
				ready = true;
			} catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
				ready = false;
			}
		}

		static void mark(EntityRenderState state, int dressed, int wear, boolean streamerSafe) {
			if (!ready || key == null) {
				return;
			}
			int paint = wear & paintMask;
			if (streamerSafe) {
				// the rot's dark patches and bare bone (three bits each) left off
				paint &= ~(7 << dark) & ~(7 << bare);
			}
			int value = dressed | paint << shift;
			state.setData(key, value == 0 ? null : value);
		}

		static Identifier texture(net.minecraft.client.model.Model<?> model, Object state, Identifier skin) {
			if (!ready || texture == null) {
				return skin;
			}
			try {
				return (Identifier) texture.invoke(null, model, state, skin);
			} catch (ReflectiveOperationException | RuntimeException e) {
				return skin;
			}
		}
	}

	/**
	 * How high up a GeckoLib mob's (an Imp's) bone for {@code part} sits as it rests (model units from its feet): halfway
	 * from the bone's pivot (a shoulder, a hip, the neck) to its first child's (an elbow, a knee), or a head's pivot a few
	 * units up. Null for any other renderer, or a model without that bone.
	 */
	private static @Nullable Float geoHeight(EntityRenderer<?, ?> renderer, EntityRenderState bodyState, int part) {
		if (!(renderer instanceof com.geckolib.renderer.GeoEntityRenderer<?, ?> geo) || !((Object)bodyState instanceof com.geckolib.renderer.base.GeoRenderState geoState)) {
			return null;
		}
		try {
			com.geckolib.cache.model.BakedGeoModel model = geo.getGeoModel().getBakedModel(geo.getGeoModel().getModelResource(geoState));
			for (String name : Dismembered.names(part)) {
				var found = model.getBone(name);
				if (found.isPresent()) {
					com.geckolib.cache.model.GeoBone bone = found.get();
					if (part == com.jaymospowers.core.Dismember.HEAD) {
						return bone.pivotY() + 4.0F;
					}
					com.geckolib.cache.model.GeoBone[] children = bone.children();
					return children.length > 0 ? (bone.pivotY() + children[0].pivotY()) / 2.0F : bone.pivotY() - 3.0F;
				}
			}
		} catch (RuntimeException e) {
			// a model that isn't loaded: the middle of the body
		}
		return null;
	}

	/** The middle of a part of the model as it rests (model units), from its pivot and its box. */
	private static @Nullable Vector3f middle(ModelPart root, String name) {
		ModelPart part = Dismembered.find(root, name);
		return part == null ? null : middle(part);
	}

	/**
	 * The middle of {@code part} of the model at {@code root} as it rests (model units): its own middle, moved by the pivots
	 * of the parts it hangs from (a creature's arm hangs off its body; the game's limbs hang off the root).
	 */
	private static Vector3f middle(ModelPart root, ModelPart part) {
		Vector3f mid = middle(part);
		Vector3f up = HUNG_FROM.computeIfAbsent(part, p -> {
			Vector3f sum = new Vector3f();
			for (ModelPart above : root.getAllParts()) {
				if (above != p && above.getAllParts().contains(p)) {
					var pose = above.getInitialPose();
					sum.add(pose.x(), pose.y(), pose.z());
				}
			}
			return sum;
		});
		return mid.add(up);
	}

	/** The middle of {@code part} as it rests (model units), from its pivot and its box. */
	private static Vector3f middle(ModelPart part) {
		var pose = part.getInitialPose();
		Vector3f mid = new Vector3f(pose.x(), pose.y(), pose.z());
		if (!part.isEmpty()) {
			ModelPart.Cube cube = part.getRandomCube(RandomSource.create(0L));
			mid.add((cube.minX + cube.maxX) / 2.0F, (cube.minY + cube.maxY) / 2.0F, (cube.minZ + cube.maxZ) / 2.0F);
		}
		return mid;
	}

	/**
	 * The box a severed part really fills, from the body's feet, as the body is drawn (blocks): its middle, half its size,
	 * and the turn that stands its longest side upright (an arm or leg made level is laid down like any other).
	 */
	private record Shape(Vector3f centre, Vector3f half, Quaternionf upright) {
	}

	/** Severed part → its box, worked out the first time it's drawn. */
	private static final Map<SeveredPart, Shape> SHAPES = new WeakHashMap<>();
	/** Worn over a part (they're a little bigger than it): no part of the box it lies on. */
	private static final String[] WORN = {"hat", "right_sleeve", "left_sleeve", "right_pants", "left_pants", "jacket"};
	/** Half the size of a part whose model has no boxes to measure (a GeckoLib mob's), and how far above the ground one lies. */
	private static final float GUESS_THICK = 0.12F, GUESS_LONG = 0.34F, GUESS_HEAD = 0.24F, OFF_GROUND = 0.01F;
	/** A longest side this much longer than the part is tall is stood upright. */
	private static final float LONGER = 1.2F;

	private Shape shape(State state, SeveredPart part, CameraRenderState camera) {
		Shape shape = SHAPES.get(part);
		if (shape != null) {
			return shape;
		}
		if (state.player) {
			PoseStack pose = new PoseStack();
			pose.scale(-0.9375F, -0.9375F, 0.9375F);
			pose.translate(0.0F, -1.501F, 0.0F);
			PlayerModel model = state.avatar.skin.model() == PlayerModelType.SLIM ? this.slim : this.wide;
			shape = measure(model.root(), part.part(), pose.last().pose());
		} else if (state.bodyRenderer instanceof LivingEntityRenderer<?, ?, ?>) {
			SeveredMeasure measure = new SeveredMeasure(root -> Dismembered.limb(root, part.part()) != null);
			try {
				submitBody(state.bodyRenderer, state.body, new PoseStack(), measure, camera);
				if (measure.model != null) {
					shape = measure(measure.model.root(), part.part(), measure.pose);
				}
			} catch (RuntimeException e) {
				// a renderer that won't be drawn this way: guessed
			}
		}
		if (shape == null) {
			float size = part.bodyHeight() / 1.8F;
			Vector3f half = part.part() == Dismember.HEAD ? new Vector3f(GUESS_HEAD) : new Vector3f(GUESS_THICK, GUESS_LONG, GUESS_THICK);
			shape = new Shape(new Vector3f(state.centre), half.mul(size), new Quaternionf());
		}
		SHAPES.put(part, shape);
		return shape;
	}

	/** The box {@code part} of the model at {@code root} fills at rest, drawn with {@code pose}; null if it has none. */
	private static @Nullable Shape measure(ModelPart root, int part, Matrix4f pose) {
		// at rest, as Dismembered#hide draws it (every draw poses the model anew first)
		for (ModelPart p : root.getAllParts()) {
			p.resetPose();
		}
		boolean side = (part & Dismember.CLEAVES) != 0;
		Set<ModelPart> parts = Collections.newSetFromMap(new IdentityHashMap<>());
		if (side) {
			// (its head and trunk only themselves: the other side's limbs may hang off the trunk)
			for (String name : Halves.CUT) {
				ModelPart found = Dismembered.find(root, name);
				if (found != null) {
					parts.add(found);
				}
			}
			for (int limb : Dismember.PARTS) {
				ModelPart found = (Dismembered.pieceParts(part) & limb) != 0 ? Dismembered.limb(root, limb) : null;
				if (found != null) {
					parts.addAll(found.getAllParts());
				}
			}
		} else {
			ModelPart found = Dismembered.limb(root, part);
			if (found == null) {
				return null;
			}
			found.xRot = 0.0F;
			found.yRot = 0.0F;
			found.zRot = 0.0F;
			parts.addAll(found.getAllParts());
		}
		for (String name : WORN) {
			ModelPart found = Dismembered.find(root, name);
			if (found != null) {
				found.getAllParts().forEach(parts::remove);
			}
		}
		Set<ModelPart.Cube> cubes = Collections.newSetFromMap(new IdentityHashMap<>());
		for (ModelPart p : parts) {
			if (p.visible) {
				p.visit(new PoseStack(), (at, path, i, cube) -> {
					if (path.isEmpty()) {
						cubes.add(cube);
					}
				});
			}
		}
		Vector3f min = new Vector3f(Float.MAX_VALUE), max = new Vector3f(-Float.MAX_VALUE), v = new Vector3f();
		root.visit(new PoseStack(), (at, path, i, cube) -> {
			if (!cubes.contains(cube)) {
				return;
			}
			for (int corner = 0; corner < 8; corner++) {
				v.set((corner & 1) == 0 ? cube.minX : cube.maxX, (corner & 2) == 0 ? cube.minY : cube.maxY,
					(corner & 4) == 0 ? cube.minZ : cube.maxZ).div(16.0F);
				at.pose().transformPosition(v);
				if ((part & Dismember.SIDES) != 0) {
					// cut down the middle: the body's right is at -x
					v.x = part == Dismember.RIGHT_SIDE ? Math.min(v.x, 0.0F) : Math.max(v.x, 0.0F);
				}
				pose.transformPosition(v);
				min.min(v);
				max.max(v);
			}
		});
		if (min.x > max.x) {
			return null;
		}
		Vector3f half = new Vector3f(max).sub(min).mul(0.5F);
		Quaternionf upright = new Quaternionf();
		if (!side && part != Dismember.HEAD && Math.max(half.x, half.z) > half.y * LONGER) {
			if (half.x >= half.z) {
				upright.rotationZ(Mth.HALF_PI);
			} else {
				upright.rotationX(Mth.HALF_PI);
			}
		}
		return new Shape(new Vector3f(max).add(min).mul(0.5F), half, upright);
	}

	/** How much of the snow it lies in is over the ground that holds it up (a snow layer's last bit holds nothing up). */
	private static float snow(SeveredPart entity) {
		BlockPos pos = entity.blockPosition();
		BlockState block = entity.level().getBlockState(pos);
		if (!block.is(Blocks.SNOW)) {
			return 0.0F;
		}
		return (float) Math.max(0.0, pos.getY() + block.getShape(entity.level(), pos).max(Direction.Axis.Y) - entity.getY());
	}

	private static @Nullable Entity body(SeveredPart entity) {
		Entity body = BODIES.get(entity);
		if (body != null) {
			return body;
		}
		CompoundTag tag;
		try {
			tag = TagParser.parseCompoundFully(entity.look());
		} catch (Exception e) {
			return null;
		}
		Identifier id = Identifier.tryParse(tag.getStringOr("id", ""));
		Optional<EntityType<?>> type = id == null ? Optional.empty() : BuiltInRegistries.ENTITY_TYPE.getOptional(id);
		if (type.isEmpty()) {
			return null;
		}
		body = type.get().create(entity.level(), EntitySpawnReason.LOAD);
		if (body == null) {
			return null;
		}
		try {
			body.load(TagValueInput.create(ProblemReporter.DISCARDING, entity.level().registryAccess(), tag));
		} catch (RuntimeException e) {
			// drawn as a fresh one of its kind
		}
		// never in the world, so no id of its own (negative: can't clash)
		body.setId(-2000 - entity.getId());
		body.setYRot(0.0F);
		body.yRotO = 0.0F;
		body.setXRot(0.0F);
		if (body instanceof LivingEntity living) {
			living.setYBodyRot(0.0F);
			living.yBodyRotO = 0.0F;
			living.setYHeadRot(0.0F);
			living.yHeadRotO = 0.0F;
		}
		BODIES.put(entity, body);
		return body;
	}

	private static PlayerSkin skin(Optional<UUID> owner, String look) {
		ClientPacketListener connection = Minecraft.getInstance().getConnection();
		if (owner.isPresent()) {
			PlayerInfo info = connection == null ? null : connection.getPlayerInfo(owner.get());
			return info != null ? info.getSkin() : DefaultPlayerSkin.get(owner.get());
		}
		return DefaultPlayerSkin.getDefaultSkin();
	}

	@Override
	public void submit(State state, PoseStack poseStack, SubmitNodeCollector collector, CameraRenderState camera) {
		super.submit(state, poseStack, collector, camera);
		// streamer safe: no severed parts drawn
		if (com.jaymospowers.client.blood.BloodSettings.streamerSafe()) {
			return;
		}
		if (state.hidden || !state.player && (state.body == null || state.bodyRenderer == null)) {
			return;
		}
		if (state.part == null) {
			return;
		}
		Shape shape = shape(state, state.part, camera);
		state.centre.set(shape.centre);
		poseStack.pushPose();
		// the part's middle on this entity's, turned its way and tumbling; on the ground, whatever its size and however it's
		// turned, its lowest corner is what touches
		float over = state.spinAxis * Mth.DEG_TO_RAD;
		Matrix3f turned = new Quaternionf().rotationAxis(state.spin * Mth.DEG_TO_RAD, Mth.cos(over), 0.0F, Mth.sin(over))
			.mul(shape.upright).get(new Matrix3f());
		float low = Math.abs(turned.m01) * shape.half.x + Math.abs(turned.m11) * shape.half.y + Math.abs(turned.m21) * shape.half.z;
		poseStack.translate(0.0F, Mth.lerp(state.lay, 0.17F, low + OFF_GROUND + state.snow) - state.sunk, 0.0F);
		poseStack.rotate(Axis.YP.rotationDegrees(-state.yaw));
		float axis = state.spinAxis * Mth.DEG_TO_RAD;
		poseStack.rotate(new Quaternionf().rotationAxis(state.spin * Mth.DEG_TO_RAD, Mth.cos(axis), 0.0F, Mth.sin(axis)));
		poseStack.rotate(shape.upright);
		poseStack.translate(-state.centre.x, -state.centre.y, -state.centre.z);
		if (state.player) {
			poseStack.scale(-0.9375F, -0.9375F, 0.9375F);
			poseStack.translate(0.0F, -1.501F, 0.0F);
			PlayerModel model = state.avatar.skin.model() == PlayerModelType.SLIM ? this.slim : this.wide;
			Identifier skin = state.avatar.skin.body().texturePath();
			collector.submitModel(model, state.avatar, poseStack, KitchenPaint.texture(model, state.avatar, skin),
				state.lightCoords, OverlayTexture.NO_OVERLAY, state.outlineColor);
			if (state.part != null) {
				com.jaymospowers.client.blood.BloodCoatLayer.submitSeveredPlayer(state.part, model, state.avatar, skin, poseStack, collector,
					state.lightCoords);
				if (state.cutKind != null) {
					Dismembered.submitSeveredPlayer(state.cutKind, model, state.avatar, poseStack, collector, state.lightCoords);
				}
			}
		} else {
			submitBody(state.bodyRenderer, state.body, poseStack, collector, camera);
			if (!(state.bodyRenderer instanceof LivingEntityRenderer<?, ?, ?>) && state.part != null && state.cutKind != null) {
				poseStack.pushPose();
				poseStack.translate(state.centre.x, state.centre.y, state.centre.z);
				Dismembered.submitLooseSevered(state.cutKind, state.part.part(), poseStack, collector, state.lightCoords);
				poseStack.popPose();
			}
		}
		poseStack.popPose();
	}

	@SuppressWarnings("unchecked")
	private static <S extends EntityRenderState> void submitBody(EntityRenderer<?, S> renderer, EntityRenderState state, PoseStack poseStack,
		SubmitNodeCollector collector, CameraRenderState camera) {
		renderer.submit((S) state, poseStack, collector, camera);
	}
}

package com.jaymoskingdoms.client.hair;

import com.jaymoskingdoms.HairCuts;
import com.jaymoskingdoms.HairGrowth;
import com.jaymoskingdoms.HairLooks;
import com.jaymoskingdoms.client.mixin.ihg.IhgLayerInvoker;
import com.mojang.blaze3d.vertex.PoseStack;
import de.immersivehairgrowth.client.ClientAppearanceSync;
import de.immersivehairgrowth.client.HairModelNames;
import de.immersivehairgrowth.client.HairPhysics;
import de.immersivehairgrowth.client.JsonHairModel;
import de.immersivehairgrowth.config.HairClientConfig;
import de.immersivehairgrowth.data.HairAppearance;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.conczin.mca.client.model.PlayerEntityExtendedModel;
import net.conczin.mca.client.model.VillagerEntityModelMCA;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.conczin.mca.client.gui.DestinyScreen;
import net.conczin.mca.client.render.VillagerVisuals;
import net.conczin.mca.resources.data.skin.LayeredHair;
import net.conczin.mca.client.model.CommonVillagerModel;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import org.jspecify.annotations.Nullable;

/**
 * Immersive Hair Growth's 3D hair drawn on an MCA look ({@link HairLooks}; {@code IhgMcaHairMixin}): on MCA's own hair
 * layer, on its head, in the colour MCA gives the hair (genes, an elder's grey, a tailor's dye), with the mod's sway on
 * a player. MCA's own hair textures are left off for it, but for a beard and a wig. A player who picked one of MCA's own
 * styles wears that instead ({@link #classic}). Its editor ({@link HairEditorScreen}) opens from the creator's Hair page and
 * in the tailor's chair. Only loaded with the mod and MCA.
 */
public final class IhgHair {
	private static final Identifier TEXTURE = Identifier.fromNamespaceAndPath("immersivehairgrowth", "textures/entity/hair.png");

	private IhgHair() {
	}

	/** Whom an MCA render {@code state} is of: someone in the world, or (the creator's own preview of you) yourself. */
	private static @Nullable Entity entity(HumanoidRenderState state) {
		Minecraft mc = Minecraft.getInstance();
		int id = VillagerVisuals.require(state).entityId();
		Entity e = mc.level == null ? null : mc.level.getEntity(id);
		if (e == null && mc.gui.screen() instanceof DestinyScreen creator && creator.getVillager() != null && creator.getVillager().getId() == id) {
			return mc.player;
		}
		if (e == null && HairEditorScreen.figureId() == id) {
			// the 3D editor's figure in the creator: you
			return mc.player;
		}
		return e;
	}

	/** The hair to draw for {@code state} (a preview in its editor, else what the server sent), or null: MCA's own hair shows. */
	public static @Nullable HairAppearance of(HumanoidRenderState state) {
		Entity e = entity(state);
		// (someone on MCA's own hair: MCA draws it, unless it's you in the 3D editor, trying the 3D hair on)
		HairAppearance a = e == null || classic(e.getUUID()) && !HairEditorScreen.previewing(e) ? null : ClientAppearanceSync.get(e);
		note(e, a);
		return a;
	}

	/** What the first player and first villager drawn in the world have to draw, once each, in the log (for a bug report). */
	private static void note(@Nullable Entity e, @Nullable HairAppearance a) {
		int kind = e instanceof net.minecraft.world.entity.player.Player ? 0 : e != null ? 1 : -1;
		if (kind < 0 || NOTED[kind] || Minecraft.getInstance().gui.screen() != null) {
			return;
		}
		NOTED[kind] = true;
		LOG.info("Immersive Hair Growth on MCA looks: {} {} has {}", kind == 0 ? "player" : "villager", e.getName().getString(),
			a == null ? "no hair from the server (MCA's own hair shows)" : "length " + a.length() + ", " + a.structure() + ", tie " + a.tie());
	}

	private static final org.slf4j.Logger LOG = org.slf4j.LoggerFactory.getLogger("jaymoskingdoms/hair");
	private static final boolean[] NOTED = new boolean[2];

	/**
	 * Whether MCA's hair layer {@code layer} (of {@code category}) still shows under Immersive Hair Growth's hair: a beard, a
	 * wig, or the base (the server sends a short one, cut to the head: painted hair under the 3D hair, {@code HairGrowth.scalp}).
	 */
	public static boolean keepsLayer(LayeredHair.Category category, @Nullable String layer) {
		return layer != null && !layer.isBlank()
			&& (category == LayeredHair.Category.BASE || HairCuts.beardOf(layer) >= 0 || HairGrowth.WIG_BACK.equals(layer));
	}

	/**
	 * The MCA layer to draw for {@code layer} (of {@code category}) under the 3D hair {@code a} on {@code state}, or null for
	 * none. In the 3D editor the figure is you as MCA has you now, so it still wears its old base: on a player on MCA's own
	 * hair that is the whole flat style, down the body (Andy's 2026-12-10 clip: a bald pick still showed long hair, long
	 * flat hair hung under every length, and a grey 3D afro sat over dark hair). There the base is shown as Done will leave
	 * it ({@code HairGrowth.scalp}): cut to the head, and nothing on a bald or cropped pick.
	 */
	public static @Nullable String keptLayer(HumanoidRenderState state, HairAppearance a, LayeredHair.Category category, @Nullable String layer) {
		if (category == LayeredHair.Category.BASE) {
			Entity e = entity(state);
			if (e != null && HairEditorScreen.previewing(e)) {
				return a.length() <= 0 ? null : HairGrowth.scalpOf(layer, e.getUUID());
			}
		}
		return keepsLayer(category, layer) ? layer : null;
	}

	/**
	 * The colour (ARGB) to draw the hair of {@code e} in: a colour being picked in its editor shows on the preview,
	 * on the 3D hair and on MCA's layers under it alike; else the colour MCA gives the hair ({@code mcaColor}).
	 */
	private static int tint(@Nullable Entity e, HairAppearance a, int mcaColor) {
		if (e == null || !HairEditorScreen.previewing(e)) {
			return mcaColor;
		}
		HairAppearance stored = ClientAppearanceSync.stored(e);
		return stored == null || stored.color() != a.color() ? 0xFF000000 | a.color() & 0xFFFFFF : mcaColor;
	}

	/** {@link #tint} for an MCA render {@code state}. */
	public static int layerColor(HumanoidRenderState state, HairAppearance a, int mcaColor) {
		return tint(entity(state), a, mcaColor);
	}

	private static boolean lookedFirstPerson;
	private static java.lang.invoke.MethodHandle fpCameraEntity;
	private static java.lang.invoke.MethodHandle palFirstPerson;

	/**
	 * Whether {@code state} is the local player's own body being drawn around the first-person camera (First-person
	 * Model or Player Animation Library): 3D hair must stay out of that pass or it clips straight across the FOV.
	 */
	private static boolean firstPersonCameraBody(HumanoidRenderState state) {
		if (!lookedFirstPerson) {
			lookedFirstPerson = true;
			try {
				Class<?> access = Class.forName("dev.tr7zw.firstperson.access.LivingEntityRenderStateAccess");
				fpCameraEntity = java.lang.invoke.MethodHandles.publicLookup()
					.findVirtual(access, "isCameraEntity", java.lang.invoke.MethodType.methodType(boolean.class))
					.asType(java.lang.invoke.MethodType.methodType(boolean.class, Object.class));
			} catch (Throwable ignored) {
				fpCameraEntity = null;
			}
			try {
				Class<?> mode = Class.forName("dev.kosmx.playerAnim.api.firstPerson.FirstPersonMode");
				palFirstPerson = java.lang.invoke.MethodHandles.publicLookup()
					.findStatic(mode, "isFirstPersonPass", java.lang.invoke.MethodType.methodType(boolean.class));
			} catch (Throwable ignored) {
				palFirstPerson = null;
			}
		}
		if (!Minecraft.getInstance().options.getCameraType().isFirstPerson()) {
			return false;
		}
		if (fpCameraEntity != null) {
			try {
				if ((boolean) fpCameraEntity.invokeExact((Object) state)) {
					return true;
				}
			} catch (ClassCastException ignored) {
			} catch (Throwable ignored) {
				fpCameraEntity = null;
			}
		}
		if (palFirstPerson != null) {
			try {
				if ((boolean) palFirstPerson.invokeExact()) {
					return true;
				}
			} catch (Throwable ignored) {
				palFirstPerson = null;
			}
		}
		return false;
	}

	/**
	 * Draws {@code a} on {@code model}'s head (MCA's hair layer model) in {@code mcaColor} (MCA's ARGB for the hair), or in the
	 * colour being picked in an open editor.
	 * <p>
	 * Andy (2026-12-08): "when his head tilts down the hair clips through". The head is posed twice: as the layers are handed
	 * out ({@code setupAnim}), then again as each model is drawn, when our stances, swings, hit reactions and the rest are laid
	 * on (the draw's {@code prepareModel}). MCA's hair texture takes the second; the 3D hair was placed on the first, so a
	 * head that dipped at draw time (a fighting stance's tucked chin) left the hair where the head had been and it cut
	 * through the face. Now the hair goes to the draw as a model of its own (a copy of MCA's hair model that draws nothing of
	 * itself, {@link #carrier}), posed with the rest, and is laid on its head there ({@link #drawPosed}). A model we can't
	 * copy falls back to the old way.
	 */
	public static void draw(HairAppearance a, HumanoidRenderState state, HumanoidModel<?> model, PoseStack pose, SubmitNodeCollector collector,
		int light, int mcaColor, boolean visible) {
		if (!visible || !model.head.visible || model.head.skipDraw || a.length() <= 0 || firstPersonCameraBody(state)) {
			return;
		}
		JsonHairModel hair = IhgLayerInvoker.jaymoskingdoms$resolve(HairModelNames.bodyChain(a), true);
		String bangsName = HairModelNames.bangs(a);
		JsonHairModel bangs = bangsName == null ? JsonHairModel.EMPTY : IhgLayerInvoker.jaymoskingdoms$resolve(List.of(bangsName), false);
		if (hair == JsonHairModel.EMPTY && bangs == JsonHairModel.EMPTY) {
			return;
		}
		Minecraft mc = Minecraft.getInstance();
		Entity e = entity(state);
		boolean previewing = e != null && HairEditorScreen.previewing(e);
		// a colour being picked shows on the preview; else the hair is the colour MCA gives it
		int rgb = tint(e, a, mcaColor);
		float r = (rgb >> 16 & 0xFF) / 255.0F, g = (rgb >> 8 & 0xFF) / 255.0F, b = (rgb & 0xFF) / 255.0F;
		// the mod's sway on a player in the world; else (a villager, or any preview) the hair at rest. Either way the hair
		// is kept out of the body as the head and body turn: without a frame it hangs straight through the shoulders and chest
		AbstractClientPlayer swaying = e instanceof AbstractClientPlayer player && HairClientConfig.ENABLE_PHYSICS.get() && !previewing ? player : null;
		boolean upright = upright(e);
		HumanoidModel<?> carrier = carrier(model);
		if (carrier != null && intoCloud(collector)) {
			// (Andy 2026-12-10, "everything equipped should morph") a nanite host in a form: Jaymo's Powers turns what's queued
			// here into the cloud's cubes, so the hair goes as a model built of cubes, in its own colour
			HumanoidModel<?> cubes = cubeHair(model instanceof PlayerEntityExtendedModel<?>, hair, bangs);
			submitCubes(collector, cubes, state, pose, light, 0xFF000000 | rgb & 0xFFFFFF);
			return;
		}
		if (carrier != null) {
			JOBS.put(state, new Job(hair, bangs, r, g, b, swaying, mc.getDeltaTracker().getGameTimeDeltaPartialTick(false), state.ageInTicks, upright,
				e == null ? 0 : e.getId()));
			submit(collector, carrier, state, pose, light);
			return;
		}
		HairPhysics.Pose sway = swaying != null
			? HairPhysics.update(swaying, mc.getDeltaTracker().getGameTimeDeltaPartialTick(false), state.ageInTicks, model.head.xRot)
			: new HairPhysics.Pose();
		HairFit.Frame frame = new HairFit.Frame(model, headScale(model), state);
		int who = e == null ? 0 : e.getId();
		float age = state.ageInTicks;
		pose.pushPose();
		onHead(model, pose, false);
		collector.submitCustomGeometry(pose, RenderTypes.entityCutout(TEXTURE), (p, consumer) -> {
			HairFit.render(hair, sway, frame, upright, who, age, p, consumer, light, OverlayTexture.NO_OVERLAY, r, g, b);
			bangs.render(p, consumer, light, OverlayTexture.NO_OVERLAY, r, g, b);
		});
		pose.popPose();
	}

	/**
	 * {@code pose} moved onto {@code model}'s head as MCA draws its heads ({@code CommonVillagerModel.renderCommon}): scaled by
	 * the body's head size about the neck (a child's big head), then the head's own place and turn. MCA leaves the model's
	 * root out, so the hair does too, unless {@code withRoot} and the model isn't one of MCA's.
	 */
	private static void onHead(HumanoidModel<?> model, PoseStack pose, boolean withRoot) {
		if (model instanceof CommonVillagerModel<?>) {
			float head = headScale(model);
			if (head != 1.0F) {
				pose.scale(head, head, head);
			}
		} else if (withRoot) {
			model.root().translateAndRotate(pose);
		}
		model.head.translateAndRotate(pose);
	}

	/** How much bigger than the body {@code model}'s head is drawn (MCA's child heads, {@link #onHead}). */
	private static float headScale(HumanoidModel<?> model) {
		float head = model instanceof CommonVillagerModel<?> mca ? mca.getDimensions().getHead() : 1.0F;
		return head > 0.0F ? head : 1.0F;
	}

	/**
	 * What one draw of the hair needs, kept for its model's turn to be drawn ({@link #drawPosed}). The sway of a player's hair
	 * is worked out there, once, from the head as it is drawn ({@link #sway}).
	 */
	private static final class Job {
		final JsonHairModel hair, bangs;
		final float r, g, b, partialTick, ageInTicks;
		final @Nullable AbstractClientPlayer swaying;
		final boolean upright;
		/** Whose hair (an entity id): how far it is swung clear of the body carries over between frames ({@link HairFit}). */
		final int who;
		HairPhysics.@Nullable Pose sway;

		Job(JsonHairModel hair, JsonHairModel bangs, float r, float g, float b, @Nullable AbstractClientPlayer swaying, float partialTick,
			float ageInTicks, boolean upright, int who) {
			this.hair = hair;
			this.bangs = bangs;
			this.r = r;
			this.g = g;
			this.b = b;
			this.swaying = swaying;
			this.partialTick = partialTick;
			this.ageInTicks = ageInTicks;
			this.upright = upright;
			this.who = who;
		}

		/**
		 * The sway for a head pitched {@code headPitch} as it is drawn. The mod hangs a player's locks against the head's
		 * pitch (so they fall, not stick out from the head as it nods); it was given the pitch from before our stances,
		 * swings, downed and ragdoll poses were laid on, so a head bowed at the draw had its locks lifted off the back of it
		 * (a bare patch) or pushed into it. Worked out once a frame (the mod's swing steps on with each call).
		 */
		HairPhysics.Pose sway(float headPitch) {
			if (this.sway == null) {
				this.sway = this.swaying != null ? HairPhysics.update(this.swaying, this.partialTick, this.ageInTicks, headPitch) : new HairPhysics.Pose();
			}
			return this.sway;
		}
	}

	/** Each render state's hair this frame (render thread only; a state no longer drawn lets its entry go). */
	private static final Map<Object, Job> JOBS = new WeakHashMap<>();
	private static @Nullable VillagerEntityModelMCA villagerCarrier;
	private static @Nullable PlayerEntityExtendedModel<?> playerCarrier;

	/**
	 * A copy of MCA's hair model of {@code model}'s kind that draws none of its own parts, for the hair to be posed on as MCA's
	 * own hair is when it's drawn (it takes the body's pose as MCA's layer models do), or null for a model of another kind.
	 */
	private static @Nullable HumanoidModel<?> carrier(HumanoidModel<?> model) {
		if (model instanceof PlayerEntityExtendedModel<?>) {
			if (playerCarrier == null) {
				PlayerEntityExtendedModel<?> made = new PlayerEntityExtendedModel<>(LayerDefinition.create(bones(),
					64, 64).bakeRoot());
				made.receiveDeferredAnimationPose();
				playerCarrier = hollow(made);
			}
			return playerCarrier;
		}
		if (model instanceof VillagerEntityModelMCA) {
			if (villagerCarrier == null) {
				VillagerEntityModelMCA made = new VillagerEntityModelMCA(LayerDefinition.create(bones(),
					64, 64).bakeRoot());
				made.receiveDeferredAnimationPose();
				villagerCarrier = hollow(made);
			}
			return villagerCarrier;
		}
		return null;
	}

	/**
	 * Whether {@code collector} is Jaymo's Powers' stand-in queue that turns models into a nanite cloud's cubes
	 * ({@code CloudCapture}, in Fabric's object share), not the real one.
	 */
	@SuppressWarnings("unchecked")
	private static boolean intoCloud(SubmitNodeCollector collector) {
		Object test = net.fabricmc.loader.api.FabricLoader.getInstance().getObjectShare().get("jaymospowers:cloud_capture");
		return test instanceof java.util.function.Predicate<?> p && ((java.util.function.Predicate<Object>) p).test(collector);
	}

	/** The hair as models of cubes, by look: each a hollow hair model with the cubes on its head. */
	private static final Map<List<Object>, HumanoidModel<?>> CUBE_HAIR = new java.util.HashMap<>();
	/** The hair's picture is 64 by 64. */
	private static final int TEXTURE_SIZE = 64;

	/**
	 * {@code hair} and {@code bangs} at rest as cubes of one texel each (the size of a nanite), on the head of a hollow copy of
	 * MCA's hair model ({@code player}: the player's kind), each cube cut from the texel of the hair's picture it stands on.
	 */
	private static HumanoidModel<?> cubeHair(boolean player, JsonHairModel hair, JsonHairModel bangs) {
		List<Object> key = List.of(player, hair, bangs);
		HumanoidModel<?> made = CUBE_HAIR.get(key);
		if (made != null) {
			return made;
		}
		if (CUBE_HAIR.size() > 64) {
			CUBE_HAIR.clear();
		}
		Texels texels = new Texels();
		PoseStack at = new PoseStack();
		hair.render(at.last(), texels, 0, OverlayTexture.NO_OVERLAY, 1.0F, 1.0F, 1.0F);
		bangs.render(at.last(), texels, 0, OverlayTexture.NO_OVERLAY, 1.0F, 1.0F, 1.0F);
		texels.end();
		var mesh = bones();
		var cubes = net.minecraft.client.model.geom.builders.CubeListBuilder.create();
		for (int[] t : texels.cells.values()) {
			// a 1x1x1 box shows texel (u, v) on its front face at texOffs (u - 1, v - 1)
			cubes.texOffs(t[3] - 1, t[4] - 1).addBox(t[0], t[1], t[2], 1.0F, 1.0F, 1.0F);
		}
		mesh.getRoot().getChild("head").addOrReplaceChild("ihg_cubes", cubes, net.minecraft.client.model.geom.PartPose.ZERO);
		ModelPart root = LayerDefinition.create(mesh, TEXTURE_SIZE, TEXTURE_SIZE).bakeRoot();
		HumanoidModel<?> model;
		if (player) {
			PlayerEntityExtendedModel<?> p = new PlayerEntityExtendedModel<>(root);
			p.receiveDeferredAnimationPose();
			model = p;
		} else {
			VillagerEntityModelMCA v = new VillagerEntityModelMCA(root);
			v.receiveDeferredAnimationPose();
			model = v;
		}
		// MCA's own hair parts draw nothing; only the cubes on the head do
		for (ModelPart part : model.root().getAllParts()) {
			part.skipDraw = true;
		}
		ModelPart on = model.head.getChild("ihg_cubes");
		on.skipDraw = false;
		CUBE_HAIR.put(key, model);
		return model;
	}

	@SuppressWarnings({"unchecked", "rawtypes"})
	private static void submitCubes(SubmitNodeCollector collector, HumanoidModel<?> cubes, HumanoidRenderState state, PoseStack pose, int light, int color) {
		collector.submitModel((Model) cubes, state, pose, RenderTypes.entityCutout(TEXTURE), light, OverlayTexture.NO_OVERLAY, color, null,
			state.outlineColor);
	}

	/**
	 * The hair's faces, as they are drawn, cut into one-texel cells of the head's space (in pixels): each cell keeps the
	 * texel of the picture at its middle. Cells both sides of a thin lock share one cube.
	 */
	private static final class Texels implements VertexConsumer {
		final Map<Long, int[]> cells = new java.util.LinkedHashMap<>();
		private final float[][] quad = new float[4][5];
		private int vertices = -1;

		@Override
		public VertexConsumer addVertex(float x, float y, float z) {
			if (++this.vertices == 4) {
				this.quad();
				this.vertices = 0;
			}
			// the hair is drawn in blocks; the head's boxes are in pixels
			this.quad[this.vertices][0] = x * 16.0F;
			this.quad[this.vertices][1] = y * 16.0F;
			this.quad[this.vertices][2] = z * 16.0F;
			return this;
		}

		@Override
		public VertexConsumer setUv(float u, float v) {
			if (this.vertices >= 0) {
				this.quad[this.vertices][3] = u;
				this.quad[this.vertices][4] = v;
			}
			return this;
		}

		void end() {
			if (this.vertices == 3) {
				this.quad();
			}
			this.vertices = -1;
		}

		private void quad() {
			float[] a = this.quad[0], b = this.quad[1], d = this.quad[3];
			float ab = (float) Math.sqrt(sq(b[0] - a[0]) + sq(b[1] - a[1]) + sq(b[2] - a[2]));
			float ad = (float) Math.sqrt(sq(d[0] - a[0]) + sq(d[1] - a[1]) + sq(d[2] - a[2]));
			int na = Math.max(1, Math.min(64, (int) Math.ceil(ab))), nd = Math.max(1, Math.min(64, (int) Math.ceil(ad)));
			for (int i = 0; i < na; i++) {
				for (int j = 0; j < nd; j++) {
					float s = (i + 0.5F) / na, t = (j + 0.5F) / nd;
					float[] p = new float[5];
					for (int k = 0; k < 5; k++) {
						// bilinear over the four corners (a parallelogram for the boxes the hair is made of)
						p[k] = (1 - s) * (1 - t) * a[k] + s * (1 - t) * b[k] + s * t * this.quad[2][k] + (1 - s) * t * d[k];
					}
					int cx = (int) Math.floor(p[0]), cy = (int) Math.floor(p[1]), cz = (int) Math.floor(p[2]);
					long cell = ((long) (cx & 0xFFFFF) << 40) | ((long) (cy & 0xFFFFF) << 20) | (cz & 0xFFFFF);
					int u = Math.clamp((int) Math.floor(p[3] * TEXTURE_SIZE), 1, TEXTURE_SIZE - 2);
					int v = Math.clamp((int) Math.floor(p[4] * TEXTURE_SIZE), 1, TEXTURE_SIZE - 2);
					this.cells.putIfAbsent(cell, new int[] {cx, cy, cz, u, v});
				}
			}
		}

		private static float sq(float f) {
			return f * f;
		}

		@Override
		public VertexConsumer setColor(int r, int g, int b, int a) {
			return this;
		}

		@Override
		public VertexConsumer setColor(int argb) {
			return this;
		}

		@Override
		public VertexConsumer setUv1(int u, int v) {
			return this;
		}

		@Override
		public VertexConsumer setUv2(int u, int v) {
			return this;
		}

		@Override
		public VertexConsumer setUv3(float u, float v) {
			return this;
		}

		@Override
		public VertexConsumer setNormal(float x, float y, float z) {
			return this;
		}

		@Override
		public VertexConsumer setLineWidth(float width) {
			return this;
		}
	}

	/**
	 * MCA's hair model's parts with no boxes on any of them: the carriers and the cube hair are built on these, so nothing of
	 * the body can ever be drawn with them. They were full copies of MCA's body with every part's hidden flag set, drawn
	 * with the hair's grey sheet and no tint, so any part shown again drew a plain grey box (Kitchen's ragdoll halves, for
	 * one, cut a limb's boxes into new parts that are drawn whatever the limb's flag says). Andy (2026-12-14): "what is this
	 * white on various npc and player legs?", a grey box over the right leg, even on MCA's character creator with nothing
	 * worn; and (2026-12-09) "why is everyone's right leg and head highlighted?".
	 */
	private static net.minecraft.client.model.geom.builders.MeshDefinition bones() {
		var mesh = VillagerEntityModelMCA.hairData(new CubeDeformation(0.125F));
		mesh.getRoot().clearRecursively();
		return mesh;
	}

	/** {@code model} with none of its parts drawn (their poses still taken). */
	private static <M extends HumanoidModel<?>> M hollow(M model) {
		for (ModelPart part : model.root().getAllParts()) {
			part.skipDraw = true;
		}
		return model;
	}

	/**
	 * The carrier goes to the draw as the body it is on: outlined only when that body is (a glowing one). The last number of
	 * this {@code submitModel} is the outline's colour, not a tint: it was -1 (white), and since the hair is drawn on the
	 * carrier in every pass ({@link #drawPosed}), every head of hair was outlined in white through walls (Andy, 2026-12-09:
	 * "why is everyone's right leg and head highlighted?", the head being the hair and the leg its hanging lock).
	 */
	@SuppressWarnings({"unchecked", "rawtypes"})
	private static void submit(SubmitNodeCollector collector, HumanoidModel<?> carrier, HumanoidRenderState state, PoseStack pose, int light) {
		collector.submitModel((Model) carrier, state, pose, RenderTypes.entityCutout(TEXTURE), light, OverlayTexture.NO_OVERLAY, state.outlineColor);
	}

	/**
	 * (From the draw, {@code IhgHairDrawMixin}, right after {@code model} is drawn posed for {@code state}) If it is a hair
	 * carrier, the hair kept for {@code state} goes on its head as it is posed now: {@code pose} at the model's place,
	 * {@code buffer} the hair's.
	 */
	public static void drawPosed(Model<?> model, Object state, PoseStack pose, VertexConsumer buffer, int light) {
		if (model != villagerCarrier && model != playerCarrier || !(model instanceof HumanoidModel<?> h)) {
			return;
		}
		Job job = JOBS.get(state);
		if (job == null || !h.root().visible || !h.head.visible) {
			return;
		}
		HairPhysics.Pose sway = job.sway(h.head.xRot);
		// the body as it is posed now: the hair is laid round it, not through it
		HairFit.Frame frame = new HairFit.Frame(h, headScale(h), state instanceof HumanoidRenderState humanoid ? humanoid : null);
		pose.pushPose();
		onHead(h, pose, true);
		HairFit.render(job.hair, sway, frame, job.upright, job.who, job.ageInTicks, pose.last(), buffer, light, OverlayTexture.NO_OVERLAY,
			job.r, job.g, job.b);
		job.bangs.render(pose.last(), buffer, light, OverlayTexture.NO_OVERLAY, job.r, job.g, job.b);
		pose.popPose();
	}

	/** Whether {@code e}'s hair hangs down its back (not lying, gliding, swimming or riding), as the mod has it for a player. */
	private static boolean upright(@Nullable Entity e) {
		return !(e instanceof net.minecraft.world.entity.LivingEntity living)
			|| !living.isSleeping() && !living.isFallFlying() && !living.isSwimming() && !living.isPassenger();
	}

	// ---- its editor ----------------------------------------------------------------------------------------------------

	/** The creator's 3D hair editor (its button on MCA's Hair page, {@code IhgMcaHairPageMixin}); back to {@code creator} after. */
	public static void openCreator(DestinyScreen creator, boolean man) {
		Minecraft.getInstance().gui.setScreen(HairEditorScreen.creator(creator, man));
	}

	/** The tailor's chair on 3D hair: the tailor cuts, ties and combs; nothing adds length. */
	public static void openSalon(int fee, int dyeFee) {
		Minecraft.getInstance().gui.setScreen(HairEditorScreen.salon(fee, dyeFee));
	}

	// ---- MCA's own hair or the 3D hair (HairLooks.Kind) ---------------------------------------------------------------------

	/** The players who wear MCA's own flat hair, as the server last said. */
	private static final Set<UUID> CLASSIC = ConcurrentHashMap.newKeySet();

	static void register() {
		ClientPlayNetworking.registerGlobalReceiver(HairLooks.Kind.TYPE, (payload, context) -> {
			if (payload.classic()) {
				CLASSIC.add(payload.who());
			} else {
				CLASSIC.remove(payload.who());
			}
		});
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> CLASSIC.clear());
	}

	/** Whether {@code who} wears MCA's own flat hair. */
	public static boolean classic(UUID who) {
		return CLASSIC.contains(who);
	}

	/** You picked one of MCA's styles for yourself: MCA's flat hair is yours (shown at once; the server makes it so). */
	public static void goClassic() {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null || !ClientPlayNetworking.canSend(HairLooks.GoClassic.TYPE) || classic(mc.player.getUUID())) {
			return;
		}
		CLASSIC.add(mc.player.getUUID());
		ClientPlayNetworking.send(new HairLooks.GoClassic());
	}

	private static boolean lookedFpAccess;
	private static Class<?> fpAccess;

	/**
	 * Tells First-person Model that {@code state} is not the camera body, so a GUI preview of your own player (the hair
	 * editor's) is drawn whole rather than with the head, arms and body it hides in first person.
	 */
	public static void notCameraBody(Object state) {
		if (!lookedFpAccess) {
			lookedFpAccess = true;
			try {
				fpAccess = Class.forName("dev.tr7zw.firstperson.access.LivingEntityRenderStateAccess");
			} catch (Throwable ignored) {
				fpAccess = null;
			}
		}
		if (fpAccess == null || !fpAccess.isInstance(state)) {
			return;
		}
		for (String setter : new String[] {"setIsCameraEntity", "setHideBody", "setHideLeftArm", "setHideRightArm"}) {
			try {
				fpAccess.getMethod(setter, boolean.class).invoke(state, false);
			} catch (Throwable ignored) {
			}
		}
	}
}

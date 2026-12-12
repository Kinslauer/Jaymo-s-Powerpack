package com.jaymoskingdoms.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.jaymoskingdoms.HeritageVariants;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.Mana;
import com.jaymoskingdoms.McaCompat;
import com.jaymoskingdoms.StoneGrowth;
import com.mojang.blaze3d.vertex.PoseStack;
import java.io.Reader;
import java.util.HashMap;
import java.util.Map;
import net.fabricmc.fabric.api.client.rendering.v1.LivingEntityRenderLayerRegistrationCallback;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.LivingEntity;
import org.jspecify.annotations.Nullable;

/**
 * Andy (2026-12-11): stones on the Stoneborn "like the thing from fantastic 4", which "grow like hair" and are trimmed
 * with a pickaxe, and "their whole body should get a rock layer, so the trimmed is level with everything".
 * <p>
 * The rock layer itself is the Stoneborn's marks texture (painted over the whole skin, under the clothes). This draws the
 * raised stones on top: craggy plates over the head and the arms, as real boxes, at the growth stage
 * {@link StoneGrowth#STAGE} the server syncs: just trimmed (one low even layer), grown in, grown long, overgrown (crags on
 * the crown and the shoulders). Two shapes, picked by the UUID, so two Stoneborn side by side differ.
 * <p>
 * The boxes and the art come from {@code tools/stoneborn_stones.py}: {@code heritage_faces/stone.json} lists every form's
 * boxes, {@code textures/entity/heritage/stone/<stone>_<shape>_<stage>.png} paints them (stone, obsidian or magma by the
 * look) and the {@code _glow} sheet lights the amethyst glints of an attuned one (a Magmavein's cracks glow at night).
 * <p>
 * The hair is hidden (the stones are the hair: {@link #hidesHair}). The head stones go under a helmet or a hood, the arm
 * stones under a chestplate; none on the invisible, on a Bio-built's form or under a Powers costume.
 */
public final class StoneLook {
	/** One look: which stone (0 stone, 1 obsidian, 2 magma), which shape, which stage, and whether its glints glow. */
	record Look(int stone, int shape, int stage, boolean glow) {
	}

	static final RenderStateDataKey<Look> KEY = RenderStateDataKey.create(() -> "jaymoskingdoms:stone_look");

	private static final String[] STONES = {"stone", "obsidian", "magma"};
	private static final Identifier FORMS = JaymosKingdoms.id("heritage_faces/stone.json");
	/** The baked forms by "shape_stage", each a root with head, right_arm and left_arm children. */
	private static @Nullable Map<String, ModelPart> forms;
	private static final Map<Identifier, Boolean> HAS = new HashMap<>();

	private StoneLook() {
	}

	static void register() {
		LivingEntityRenderLayerRegistrationCallback.EVENT.register((type, renderer, helper, context) -> {
			if (renderer.getModel() instanceof HumanoidModel<?>) {
				helper.register(create(renderer));
			}
		});
	}

	@SuppressWarnings({"unchecked", "rawtypes"})
	private static Layer<?> create(RenderLayerParent<?, ?> renderer) {
		return new Layer((RenderLayerParent) renderer);
	}

	/** From the living renderer's extractRenderState: {@code entity}'s stones, if it grows any. */
	public static void extract(LivingEntity entity, LivingEntityRenderState state) {
		if (!StoneGrowth.stone(entity)) {
			state.setData(KEY, null);
			return;
		}
		HeritageVariants.Variant variant = HeritageVariants.of(entity);
		int stone = variant == HeritageVariants.Variant.OBSIDIAN ? 1 : variant == HeritageVariants.Variant.MAGMAVEIN ? 2 : 0;
		boolean glow = stone == 2 ? entity.level().isDarkOutside() : Mana.attuned(entity);
		int shape = (int) (entity.getUUID().getLeastSignificantBits() & 1L);
		state.setData(KEY, new Look(stone, shape, StoneGrowth.stage(entity), glow));
	}

	/** Whether the one {@code state} draws has stones for hair (so the hair layers draw none). */
	public static boolean hidesHair(HumanoidRenderState state) {
		return state.getData(KEY) != null;
	}

	static final class Layer<S extends HumanoidRenderState> extends RenderLayer<S, HumanoidModel<S>> {
		Layer(RenderLayerParent<S, HumanoidModel<S>> renderer) {
			super(renderer);
		}

		@Override
		public void submit(PoseStack poseStack, SubmitNodeCollector collector, int lightCoords, S state, float yRot, float xRot) {
			Look look = state.getData(KEY);
			if (look == null || state.isInvisible || state.getData(BioForms.KEY) != null || PowersCover.costume(state)) {
				return;
			}
			ModelPart form = form(look.shape() + "_" + look.stage());
			if (form == null) {
				return;
			}
			HumanoidModel<S> model = this.getParentModel();
			HumanoidModel<?> posed = model;
			if (McaCompat.LOADED) {
				// on MCA's skin body, in the pose MCA gives it (the face parts and the fins do the same)
				HumanoidModel<?> mca = model instanceof PlayerModel player ? McaLookModels.playerMarks(player) : McaLookModels.marks(model);
				if (mca != null) {
					posed = mca;
				}
			}
			String name = STONES[look.stone()] + "_" + look.shape() + "_" + look.stage();
			Identifier tex = JaymosKingdoms.id("textures/entity/heritage/stone/" + name + ".png");
			Identifier glow = look.glow() ? JaymosKingdoms.id("textures/entity/heritage/stone/" + name + "_glow.png") : null;
			if (glow != null && !has(glow)) {
				glow = null;
			}
			// the head and arms as they'll be drawn: lost ones hidden, a severed one at rest (LostParts)
			try (LostParts.Held held = LostParts.settle(posed, state)) {
				boolean head = posed.head.visible && !HairCover.covered(state);
				boolean arms = state.chestEquipment.isEmpty() && !PowersCover.body(state);
				if (head) {
					part(poseStack, collector, lightCoords, posed.head, form.getChild("head"), tex, glow);
				}
				if (arms) {
					if (posed.rightArm.visible) {
						part(poseStack, collector, lightCoords, posed.rightArm, form.getChild("right_arm"), tex, glow);
					}
					if (posed.leftArm.visible) {
						part(poseStack, collector, lightCoords, posed.leftArm, form.getChild("left_arm"), tex, glow);
					}
				}
			}
		}

		private static void part(PoseStack poseStack, SubmitNodeCollector collector, int lightCoords, ModelPart on, ModelPart stones,
			Identifier tex, @Nullable Identifier glow) {
			poseStack.pushPose();
			on.translateAndRotate(poseStack);
			collector.order(1).submitModelPart(stones, poseStack, RenderTypes.entityCutout(tex), lightCoords, OverlayTexture.NO_OVERLAY, null, -1);
			if (glow != null) {
				collector.order(2).submitModelPart(stones, poseStack, RenderTypes.eyes(glow), lightCoords, OverlayTexture.NO_OVERLAY, null, -1);
			}
			poseStack.popPose();
		}
	}

	// ---- the forms

	private static @Nullable ModelPart form(String key) {
		if (forms == null) {
			forms = load();
		}
		return forms.get(key);
	}

	private static boolean has(Identifier id) {
		return HAS.computeIfAbsent(id, i -> Minecraft.getInstance().getResourceManager().getResource(i).isPresent());
	}

	/** Reads stone.json and bakes each form: its boxes cut a hair small, so they never flicker against each other. */
	private static Map<String, ModelPart> load() {
		Map<String, ModelPart> out = new HashMap<>();
		var resource = Minecraft.getInstance().getResourceManager().getResource(FORMS);
		if (resource.isEmpty()) {
			JaymosKingdoms.LOGGER.warn("StoneLook: no {}", FORMS);
			return out;
		}
		try (Reader reader = resource.get().openAsReader()) {
			JsonObject all = JsonParser.parseReader(reader).getAsJsonObject().getAsJsonObject("forms");
			CubeDeformation inset = new CubeDeformation(-0.02F);
			for (Map.Entry<String, JsonElement> entry : all.entrySet()) {
				JsonObject f = entry.getValue().getAsJsonObject();
				JsonArray sheet = f.getAsJsonArray("sheet");
				Map<String, CubeListBuilder> parts = new HashMap<>();
				for (String p : new String[] {"head", "right_arm", "left_arm"}) {
					parts.put(p, CubeListBuilder.create());
				}
				for (JsonElement e : f.getAsJsonArray("boxes")) {
					JsonArray b = e.getAsJsonArray();
					CubeListBuilder cubes = parts.get(b.get(0).getAsString());
					if (cubes == null) {
						continue;
					}
					cubes.texOffs(b.get(7).getAsInt(), b.get(8).getAsInt()).addBox(b.get(1).getAsFloat(), b.get(2).getAsFloat(),
						b.get(3).getAsFloat(), b.get(4).getAsFloat(), b.get(5).getAsFloat(), b.get(6).getAsFloat(), inset);
				}
				MeshDefinition mesh = new MeshDefinition();
				PartDefinition root = mesh.getRoot();
				for (Map.Entry<String, CubeListBuilder> p : parts.entrySet()) {
					root.addOrReplaceChild(p.getKey(), p.getValue(), PartPose.ZERO);
				}
				out.put(entry.getKey(), LayerDefinition.create(mesh, sheet.get(0).getAsInt(), sheet.get(1).getAsInt()).bakeRoot());
			}
		} catch (Exception e) {
			JaymosKingdoms.LOGGER.warn("StoneLook: couldn't read {}", FORMS, e);
		}
		return out;
	}
}

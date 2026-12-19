package com.jaymoskingdoms.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.jaymoskingdoms.Heritage;
import com.jaymoskingdoms.HeritageVariants;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.McaCompat;
import com.jaymoskingdoms.StoneGrowth;
import com.jaymoskingdoms.VillagerHeritage;
import com.mojang.blaze3d.vertex.PoseStack;
import java.io.Reader;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;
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
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import org.jspecify.annotations.Nullable;

/**
 * Andy (2026-12-11): "rework all heritage faces with raised features like the orc and biobuilt". Every heritage's look
 * (but the Stoneborn's, {@link StoneLook}) wears raised parts of its own, as real boxes on the head (and the Glowcap's caps
 * and the Emberborn's ember patches on the arms), drawn the way he approved them on the mockup pages: a Tideborn's sea
 * face, a Sylvan's ears and what grows on the brow, the Dragonblood's horns, the Beastfolk's muzzles and beaks, the
 * Hollow's dead faces, and so on.
 * <p>
 * The boxes and the art come from {@code tools/heritage_faces_game.py}: {@code heritage_faces/looks.json} lists each look's
 * forms (two shapes, picked by the UUID, where a look has a second) and {@code textures/entity/heritage/faces/} paints
 * them, with a {@code _glow} twin for the lit parts (lit always, at night, or in a storm, as the look's line says). A
 * box marked skin is drawn tinted by the wearer's own skin colour (MCA's, {@link #skinOf}), so an elf's ears are the
 * elf's skin. The Dryad's bark grows back in four stages, like the Stoneborn's stones ({@link StoneGrowth}).
 * <p>
 * The Emberborn's ember patches (Andy: "patches of the embers, very slightly raised off the skin") are raised on the head
 * and arms; on the body and legs they're painted on the skin, under the clothes.
 * <p>
 * Andy: "our zombie models should adopt this new head". The Zombie look's head goes on the game's zombies, husks and
 * drowned (wearing our skins, {@link OldDeadSkins}, and the future's dead) and on Jaymo's Kitchen's risen dead players.
 * <p>
 * Head parts hide under a helmet or a hood, arm parts under a chestplate; none on the invisible, on a Bio-built's form or
 * under a Powers costume.
 */
public final class HeritageFaces {
	/** One look drawn: its entry, which form, whether its lit parts glow now, and the wearer's skin colour. */
	record Look(Entry entry, int form, boolean glow, int skin) {
	}

	/** A look's forms and when they glow. */
	record Entry(String key, String glow, int stages, List<Form> forms, @Nullable Identifier body, @Nullable Identifier bodyGlow) {
	}

	/** One form: its sheet, its glow twin (or null), its boxes (head, right_arm, left_arm), and its skin boxes. */
	record Form(Identifier tex, @Nullable Identifier glow, ModelPart parts, @Nullable ModelPart skin) {
	}

	static final RenderStateDataKey<Look> KEY = RenderStateDataKey.create(() -> "jaymoskingdoms:heritage_faces");

	private static final Identifier LOOKS = JaymosKingdoms.id("heritage_faces/looks.json");
	private static final String[] PARTS = {"head", "right_arm", "left_arm"};
	/** The Zombie look, for the zombies that take its head. */
	private static final String ZOMBIE = "v:zombie";
	/** Jaymo's Kitchen's risen dead players. */
	private static final Identifier ZOMBIE_PLAYER = Identifier.fromNamespaceAndPath("jaymoskitchen", "zombie_player");
	/** A skin box's colour when MCA hasn't said one (a plain skin). */
	private static final int PLAIN_SKIN = 0xFFC69C7A;
	/** The Emberborn's looks: their patches are painted on the body too. */
	private static final Map<String, String> EMBER_BODY = Map.of("k:emberborn", "emberborn", "v:soulflame", "soulflame", "v:ashen", "ashen");

	private static @Nullable Map<String, Entry> looks;
	/** Each body's skin colour as MCA last drew it, by entity id. */
	private static final Map<Integer, Integer> SKIN = new ConcurrentHashMap<>();

	/** A body's look key as last worked out, and the heritage and variant it was worked out from. */
	private record Known(String heritage, @Nullable String variant, @Nullable String key) {
	}

	/** Each body's look key, worked out again only when its heritage or variant changes. */
	private static final Map<LivingEntity, Known> KEYS = new WeakHashMap<>();

	private HeritageFaces() {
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

	/** From MCA's skin layer: the colour it drew {@code entityId}'s skin in. */
	public static void skinOf(int entityId, int color) {
		SKIN.put(entityId, color);
	}

	/** From the living renderer's extractRenderState: the raised parts {@code entity}'s look wears, if any. */
	public static void extract(LivingEntity entity, LivingEntityRenderState state) {
		state.setData(KEY, null);
		if (StoneGrowth.stone(entity)) {
			// (the Stoneborn's stones are StoneLook's)
			return;
		}
		Entry entry = entry(key(entity));
		if (entry == null || entry.forms().isEmpty()) {
			return;
		}
		int shape = (int) (entity.getUUID().getLeastSignificantBits() & 1L);
		int form;
		if (entry.stages() > 0) {
			form = Math.min(entry.forms().size() - 1, shape * entry.stages() + StoneGrowth.stage(entity));
		} else {
			form = Math.min(entry.forms().size() - 1, shape);
		}
		boolean glow = switch (entry.glow()) {
			case "night" -> entity.level().isDarkOutside();
			case "storm" -> entity.level().isThundering();
			default -> true;
		};
		if (SKIN.size() > 4096) {
			SKIN.clear();
		}
		state.setData(KEY, new Look(entry, form, glow, SKIN.getOrDefault(entity.getId(), PLAIN_SKIN)));
	}

	/** Which look's parts {@code entity} wears: its variant's, its heritage's first look's, or a zombie's. */
	private static @Nullable String key(LivingEntity entity) {
		EntityType<?> type = entity.getType();
		if (type == EntityTypes.ZOMBIE || type == EntityTypes.HUSK || type == EntityTypes.DROWNED || ZOMBIE_PLAYER.equals(EntityType.getKey(type))) {
			return ZOMBIE;
		}
		String heritage = entity.getAttached(Heritage.HERITAGE);
		if (heritage == null) {
			// (a body drawn from saved data carries its blood in its tags, VillagerHeritage#of: worked out each time)
			return workOut(entity);
		}
		String variant = entity.getAttached(HeritageVariants.VARIANT);
		Known known = KEYS.get(entity);
		if (known == null || !heritage.equals(known.heritage()) || !Objects.equals(variant, known.variant())) {
			known = new Known(heritage, variant, workOut(entity));
			KEYS.put(entity, known);
		}
		return known.key();
	}

	/** {@link #key} from the heritage and variant themselves. */
	private static @Nullable String workOut(LivingEntity entity) {
		HeritageVariants.Variant variant = HeritageVariants.of(entity);
		if (variant != null) {
			return "v:" + variant.key();
		}
		Heritage.Kind kind = VillagerHeritage.of(entity);
		return kind == null ? null : "k:" + kind.key();
	}

	static final class Layer<S extends HumanoidRenderState> extends RenderLayer<S, HumanoidModel<S>> {
		Layer(RenderLayerParent<S, HumanoidModel<S>> renderer) {
			super(renderer);
		}

		@Override
		@SuppressWarnings({"unchecked", "rawtypes"})
		public void submit(PoseStack poseStack, SubmitNodeCollector collector, int lightCoords, S state, float yRot, float xRot) {
			Look look = state.getData(KEY);
			if (look == null || state.isInvisible || state.getData(BioForms.KEY) != null || PowersCover.costume(state)) {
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
			// the head and arms as they'll be drawn: lost ones hidden, a severed one at rest (LostParts)
			try (LostParts.Held held = LostParts.settle(posed, state)) {
				draw(poseStack, collector, lightCoords, state, model, posed, look);
			}
		}

		@SuppressWarnings({"unchecked", "rawtypes"})
		private static <S extends HumanoidRenderState> void draw(PoseStack poseStack, SubmitNodeCollector collector, int lightCoords, S state,
			HumanoidModel<S> model, HumanoidModel<?> posed, Look look) {
			Entry entry = look.entry();
			Form form = entry.forms().get(look.form());
			boolean head = posed.head.visible && !HairCover.covered(state) && !(state instanceof AvatarRenderState && PowersCover.face(state));
			boolean arms = state.chestEquipment.isEmpty() && !PowersCover.body(state);
			Identifier glow = look.glow() ? form.glow() : null;
			if (head) {
				part(poseStack, collector, lightCoords, posed.head, form, "head", glow, look.skin());
			}
			if (arms) {
				if (posed.rightArm.visible) {
					part(poseStack, collector, lightCoords, posed.rightArm, form, "right_arm", glow, look.skin());
				}
				if (posed.leftArm.visible) {
					part(poseStack, collector, lightCoords, posed.leftArm, form, "left_arm", glow, look.skin());
				}
			}
			if (entry.body() != null && posed != model) {
				// the patches painted on the body and legs, on MCA's skin body under the clothes
				collector.order(1).submitModel((HumanoidModel) posed, state, poseStack, RenderTypes.entityCutout(entry.body()), lightCoords,
					OverlayTexture.NO_OVERLAY, -1, null, state.outlineColor);
				if (look.glow() && entry.bodyGlow() != null) {
					collector.order(2).submitModel((HumanoidModel) posed, state, poseStack, RenderTypes.eyes(entry.bodyGlow()), lightCoords,
						OverlayTexture.NO_OVERLAY, -1, null, state.outlineColor);
				}
			}
		}

		private static void part(PoseStack poseStack, SubmitNodeCollector collector, int lightCoords, ModelPart on, Form form, String name,
			@Nullable Identifier glow, int skin) {
			ModelPart parts = form.parts().getChild(name);
			ModelPart skinParts = form.skin() != null ? form.skin().getChild(name) : null;
			poseStack.pushPose();
			on.translateAndRotate(poseStack);
			collector.order(1).submitModelPart(parts, poseStack, RenderTypes.entityCutout(form.tex()), lightCoords, OverlayTexture.NO_OVERLAY, null, -1);
			if (skinParts != null) {
				collector.order(1).submitModelPart(skinParts, poseStack, RenderTypes.entityCutout(form.tex()), lightCoords, OverlayTexture.NO_OVERLAY, null,
					0xFF000000 | skin);
			}
			if (glow != null) {
				collector.order(2).submitModelPart(parts, poseStack, RenderTypes.eyes(glow), lightCoords, OverlayTexture.NO_OVERLAY, null, -1);
			}
			poseStack.popPose();
		}
	}

	// ---- the looks

	private static @Nullable Entry entry(@Nullable String key) {
		if (key == null) {
			return null;
		}
		if (looks == null) {
			looks = load();
		}
		return looks.get(key);
	}

	private static Identifier texture(String name) {
		return JaymosKingdoms.id("textures/entity/heritage/faces/" + name + ".png");
	}

	/** Reads looks.json and bakes every form: its boxes cut a hair small, so they never flicker against the body's own. */
	private static Map<String, Entry> load() {
		Map<String, Entry> out = new HashMap<>();
		var resource = Minecraft.getInstance().getResourceManager().getResource(LOOKS);
		if (resource.isEmpty()) {
			JaymosKingdoms.LOGGER.warn("HeritageFaces: no {}", LOOKS);
			return out;
		}
		try (Reader reader = resource.get().openAsReader()) {
			JsonObject all = JsonParser.parseReader(reader).getAsJsonObject().getAsJsonObject("looks");
			for (Map.Entry<String, JsonElement> e : all.entrySet()) {
				JsonObject look = e.getValue().getAsJsonObject();
				List<Form> forms = new ArrayList<>();
				for (JsonElement f : look.getAsJsonArray("forms")) {
					if (f.isJsonObject()) {
						forms.add(form(f.getAsJsonObject()));
					}
				}
				String body = EMBER_BODY.get(e.getKey());
				Identifier bodyGlow = null;
				if (body != null && Minecraft.getInstance().getResourceManager().getResource(texture("ember_body_" + body + "_glow")).isPresent()) {
					bodyGlow = texture("ember_body_" + body + "_glow");
				}
				out.put(e.getKey(), new Entry(e.getKey(), look.get("glow").getAsString(), look.has("stages") ? look.get("stages").getAsInt() : 0,
					List.copyOf(forms), body == null ? null : texture("ember_body_" + body), bodyGlow));
			}
		} catch (Exception e) {
			JaymosKingdoms.LOGGER.warn("HeritageFaces: couldn't read {}", LOOKS, e);
		}
		return out;
	}

	/** One form: a root with head, right_arm and left_arm, each with its straight boxes and a child per turned box. */
	private static Form form(JsonObject f) {
		JsonArray sheet = f.getAsJsonArray("sheet");
		int w = sheet.get(0).getAsInt(), h = sheet.get(1).getAsInt();
		String tex = f.get("tex").getAsString();
		MeshDefinition main = new MeshDefinition(), skin = new MeshDefinition();
		Map<String, PartDefinition> mainParts = new HashMap<>(), skinParts = new HashMap<>();
		Map<String, CubeListBuilder> mainCubes = new HashMap<>(), skinCubes = new HashMap<>();
		for (String p : PARTS) {
			mainCubes.put(p, CubeListBuilder.create());
			skinCubes.put(p, CubeListBuilder.create());
		}
		CubeDeformation inset = new CubeDeformation(-0.02F);
		List<Object[]> turned = new ArrayList<>();
		boolean anySkin = false;
		for (JsonElement el : f.getAsJsonArray("boxes")) {
			JsonArray b = el.getAsJsonArray();
			String part = b.get(0).getAsString();
			if (!mainCubes.containsKey(part)) {
				continue;
			}
			boolean isSkin = b.get(9).getAsInt() != 0;
			anySkin |= isSkin;
			if (b.size() > 10) {
				turned.add(new Object[] {part, isSkin, b});
				continue;
			}
			(isSkin ? skinCubes : mainCubes).get(part).texOffs(b.get(7).getAsInt(), b.get(8).getAsInt()).addBox(b.get(1).getAsFloat(),
				b.get(2).getAsFloat(), b.get(3).getAsFloat(), b.get(4).getAsFloat(), b.get(5).getAsFloat(), b.get(6).getAsFloat(), inset);
		}
		for (String p : PARTS) {
			mainParts.put(p, main.getRoot().addOrReplaceChild(p, mainCubes.get(p), PartPose.ZERO));
			skinParts.put(p, skin.getRoot().addOrReplaceChild(p, skinCubes.get(p), PartPose.ZERO));
		}
		int n = 0;
		for (Object[] t : turned) {
			JsonArray b = (JsonArray) t[2];
			PartDefinition parent = ((Boolean) t[1] ? skinParts : mainParts).get((String) t[0]);
			parent.addOrReplaceChild("turned_" + n++, CubeListBuilder.create().texOffs(b.get(7).getAsInt(), b.get(8).getAsInt())
				.addBox(b.get(1).getAsFloat(), b.get(2).getAsFloat(), b.get(3).getAsFloat(), b.get(4).getAsFloat(), b.get(5).getAsFloat(),
					b.get(6).getAsFloat(), inset),
				PartPose.offsetAndRotation(b.get(10).getAsFloat(), b.get(11).getAsFloat(), b.get(12).getAsFloat(),
					b.get(13).getAsFloat() * Mth.DEG_TO_RAD, b.get(14).getAsFloat() * Mth.DEG_TO_RAD, b.get(15).getAsFloat() * Mth.DEG_TO_RAD));
		}
		Identifier glow = f.get("glow").getAsBoolean() ? texture(tex + "_glow") : null;
		return new Form(texture(tex), glow, LayerDefinition.create(main, w, h).bakeRoot(),
			anySkin ? LayerDefinition.create(skin, w, h).bakeRoot() : null);
	}
}

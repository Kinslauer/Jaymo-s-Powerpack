package com.jaymoskingdoms.client;

import com.jaymoskingdoms.Gravitas;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.McaCompat;
import com.jaymoskingdoms.Valor;
import com.mojang.blaze3d.vertex.PoseStack;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Supplier;
import net.fabricmc.fabric.api.client.rendering.v1.LivingEntityRenderLayerRegistrationCallback;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import org.jspecify.annotations.Nullable;

/**
 * (0.7.409) What a Valor's coating looks like on whoever has it up (Andy: "we only see particles"; until now the coat was
 * only a dark dust). Every part of a Valor shows:
 * <ul>
 * <li>its {@link Valor.Look}: the coat drawn over the arms, gunmetal bands, cracked stone, scales, flaking ash, a see-through
 * amber haze or black lacquer ({@code tools/gen_valor_coats.py});</li>
 * <li>its rank: the hands at Spark, half the forearm, the forearm, the whole arm, and at Unbroken over the shoulders;</li>
 * <li>its {@link Valor.Bent} (Tempered on): a mark round the wrist, a bracer, crossed slashes, claw stripes, runes or a scar;</li>
 * <li>King's Valor Coating: the coat's own lines (the scales' edges, the cracks, the bands) glow and beat in the soul colour;</li>
 * <li>(0.7.411) raised plates that grow up the arm with the coat, and grow in when it goes up ({@link ValorPlates});</li>
 * <li>a Hunter's eyes glint amber while coated (the other origins have their own particles, {@code Valor#coatParticles}).</li>
 * </ul>
 * Drawn on a shell just past the sleeves, or just past armour when a chestplate is worn, so armour never hides it; on players,
 * on MCA villagers and our own folk alike, and on your own first-person arm.
 */
public final class ValorLook {
	/**
	 * The shell's growth past the skin: bare (past the sleeves), over a chestplate (past armour). Bare is off 0.35, where a
	 * costume's suit sits ({@code CostumeModels.SUIT_GROW}) and the two fought, and clear of the Z Fighter's fur (0.36).
	 */
	static final float BARE = 0.38F, ARMOURED = 1.08F;
	/** The King's lines' beat: how fast, how deep; their least brightness (a dark soul colour still shows). */
	static final float BEAT_SPEED = 0.15F, BEAT = 0.25F, GLOW_FLOOR = 0.75F;
	/** The Solmeri's ruler's lines, and the light their plates catch. */
	static final int SOLMERI_LINES = 0xFFFFD98A, GLINT = 0xFFC9A86A;
	/** A Hunter's coated eyes. */
	static final int HUNTER_EYES = 0xFFFFB030;
	/** Each look's wrist-mark colour (iron, stone, scale, ash, haze, lacquer, concrete). */
	static final int[] BENT_TINT = {0xFFB8C0CC, 0xFFA89E8E, 0xFF7FC09A, 0xFFE0DCD4, 0xFFF0C890, 0xFFA0A0D8, 0xFFC8C6C0};

	/** On a render state: the coating up right now. */
	public static final RenderStateDataKey<Coat> KEY = RenderStateDataKey.create(() -> "jaymoskingdoms:valor_coat");

	/**
	 * A coating up: its look, rank, bent (-1 before Tempered), origin, whether King's, its soul colour, how far its plates have grown in
	 * (0-1). A Solmeri's {@link Gravitas} is one too: its {@code shape} (-1: a Valor), its reach the rank, its ruler's lines the
	 * King's, and whether the plates {@code glint} now; {@code whole}: how far the gold has spread over the rest of the body (0-1,
	 * {@link Gravitas#GOLDEN}); a lodestone's ({@code lode}) has dark red bands through its gold (Andy's pick,
	 * 2026-12-24).
	 */
	public record Coat(int look, int rank, int bent, int origin, boolean kings, int soul, float grow, int shape, boolean glint, boolean lode, float whole) {
		Identifier coat() {
			return this.gravitas() ? solmeri((lode ? "lode_" : "") + rank) : texture(look, "_" + rank);
		}

		Identifier veins() {
			return this.gravitas() ? solmeri((lode ? "lode_" : "") + "veins_" + rank) : texture(look, "_veins_" + rank);
		}

		boolean gravitas() {
			return shape >= 0;
		}

		/** The lines' colour now (0: none lit). */
		int glow(float age) {
			return kings ? ValorLook.glow(soul, age) : 0;
		}

		/** The plates' rims' colour now (0: none lit): the lines', or a glint's. */
		int rims(float age) {
			return kings ? this.glow(age) : whole > 0.0F ? ValorLook.glow(SOLMERI_LINES, age) : glint ? GLINT : 0;
		}

		@Nullable Identifier bentMark() {
			return bent < 0 || bent >= Valor.Bent.values().length ? null
				: JaymosKingdoms.id("textures/entity/valor/bent_" + Valor.Bent.values()[bent].key() + ".png");
		}

		boolean hunter() {
			return origin == Valor.Origin.HUNTER.ordinal();
		}
	}

	private static final Map<String, Identifier> TEXTURES = new HashMap<>();
	private static final Map<Identifier, Identifier> HUNTER_EYES_BY_SKIN = new HashMap<>();

	private ValorLook() {
	}

	static Identifier texture(int look, String suffix) {
		Valor.Look kind = Valor.Look.values()[Mth.clamp(look, 0, Valor.Look.values().length - 1)];
		return TEXTURES.computeIfAbsent(kind.artKey() + suffix, k -> JaymosKingdoms.id("textures/entity/valor/" + k + ".png"));
	}

	/** One of the Solmeri's coats. */
	private static Identifier solmeri(String suffix) {
		return TEXTURES.computeIfAbsent("solmeri_" + suffix, k -> JaymosKingdoms.id("textures/entity/valor/" + k + ".png"));
	}

	static void register() {
		LivingEntityRenderLayerRegistrationCallback.EVENT.register((type, renderer, helper, context) -> {
			if (renderer instanceof AvatarRenderer<?> avatar) {
				helper.register(new Players(avatar));
			} else if (renderer.getModel() instanceof HumanoidModel<?>) {
				helper.register(folk(renderer));
			}
		});
	}

	@SuppressWarnings({"unchecked", "rawtypes"})
	private static Folk<?> folk(RenderLayerParent<?, ?> renderer) {
		return new Folk((RenderLayerParent) renderer);
	}

	/** From the living renderer's extractRenderState: the coating, while Reinforcement or Armament is up. */
	public static void extract(LivingEntity entity, LivingEntityRenderState state) {
		state.setData(KEY, coatOf(entity));
	}

	static @Nullable Coat coatOf(LivingEntity entity) {
		int bits = Valor.state(entity);
		Valor.Data data = Valor.of(entity);
		boolean up = (bits & (Valor.REINFORCED | Valor.ARMED | Valor.KINGS)) != 0 && !entity.isInvisible() && data != null;
		Gravitas.Data gravitas = up ? null : Gravitas.of(entity);
		int shows = gravitas == null || entity.isInvisible() ? 0 : entity.getAttachedOrElse(Gravitas.STATE, 0);
		int left = (shows & Gravitas.UP) == 0 ? -1 : Gravitas.left(entity);
		float grow = ValorPlates.grow(entity, up || left >= 0);
		if (left >= 0) {
			return new Coat(0, left, -1, -1, (shows & Gravitas.RULES) != 0, SOLMERI_LINES, grow, gravitas.kind().ordinal(), (shows & Gravitas.GLINTS) != 0,
				Gravitas.lodestone(entity), ValorPlates.whole(entity, Gravitas.golden(entity)));
		}
		if (!up) {
			return null;
		}
		return new Coat(data.look(), Mth.clamp(data.rank(), 0, 4), data.rank() >= Valor.TEMPERED ? data.bent() : -1, data.origin(),
			(bits & Valor.KINGS) != 0, data.soulColor(), grow, -1, false, false, 0.0F);
	}

	/** The King's lines' colour now: the soul colour, lifted so a dark one still glows, beating. */
	static int glow(int soul, float age) {
		float r = ARGB.red(soul) / 255.0F, g = ARGB.green(soul) / 255.0F, b = ARGB.blue(soul) / 255.0F;
		float top = Math.max(r, Math.max(g, b));
		float lift = top <= 0.0F ? 1.0F : Math.max(1.0F, GLOW_FLOOR / top);
		float k = lift * (1.0F - BEAT + BEAT * Mth.sin(age * BEAT_SPEED));
		return ARGB.colorFromFloat(1.0F, Math.min(1.0F, r * k), Math.min(1.0F, g * k), Math.min(1.0F, b * k));
	}

	/** On players: the coat, and a Hunter's eyes found on their own skin. */
	static final class Players extends RenderLayer<AvatarRenderState, PlayerModel> {
		private final Shells shells;

		Players(RenderLayerParent<AvatarRenderState, PlayerModel> renderer) {
			super(renderer);
			this.shells = new Shells(this::getParentModel);
		}

		@Override
		public void submit(PoseStack poseStack, SubmitNodeCollector collector, int lightCoords, AvatarRenderState state, float yRot, float xRot) {
			Coat coat = state.getData(KEY);
			if (coat == null || state.isInvisible) {
				return;
			}
			// (the arms as they're drawn: MCA's look is wide whatever the skin)
			this.shells.submit(poseStack, collector, lightCoords, state, coat, BodyFit.slim(this.getParentModel(), state));
			if (coat.hunter() && !PowersCover.face(state)) {
				// (0.7.609) on MCA's face and pose when MCA draws the player (VampireLooks#faceEyes)
				Identifier eyes = VampireLooks.faceEyes(state, this.getParentModel(), HUNTER_EYES, McaEyes.Paint.WHOLE, () -> VampireLooks.glowingEyes(
					state.skin.body().texturePath(), HUNTER_EYES, EmberLook.EYES, "valor_hunter_eyes/", HUNTER_EYES_BY_SKIN));
				collector.order(2).submitModel(VampireLooks.glowBody(this.getParentModel()), state, poseStack, RenderTypes.eyes(eyes), lightCoords, OverlayTexture.NO_OVERLAY, -1,
					null, state.outlineColor);
			}
		}
	}

	/** On everyone else humanoid: MCA's villagers (rulers, guards, Valor teachers) and our own folk. */
	static final class Folk<S extends HumanoidRenderState> extends RenderLayer<S, HumanoidModel<S>> {
		private final Shells shells;

		Folk(RenderLayerParent<S, HumanoidModel<S>> renderer) {
			super(renderer);
			this.shells = new Shells(this::getParentModel);
		}

		@Override
		public void submit(PoseStack poseStack, SubmitNodeCollector collector, int lightCoords, S state, float yRot, float xRot) {
			Coat coat = state.getData(KEY);
			if (coat == null || state.isInvisible) {
				return;
			}
			this.shells.submit(poseStack, collector, lightCoords, state, coat, false);
			if (coat.hunter() && McaCompat.LOADED) {
				Identifier eyes = McaEyes.painted(state, HUNTER_EYES, McaEyes.Paint.WHOLE);
				HumanoidModel<?> glowing = McaLookModels.glow(this.getParentModel());
				if (eyes != null && glowing != null) {
					submitAny(collector, glowing, state, poseStack, RenderTypes.eyes(eyes), lightCoords, -1, state.outlineColor);
				}
			}
		}
	}

	@SuppressWarnings({"unchecked", "rawtypes"})
	private static void submitAny(SubmitNodeCollector collector, HumanoidModel model, HumanoidRenderState state, PoseStack poseStack,
		net.minecraft.client.renderer.rendertype.RenderType type, int light, int color, int outline) {
		collector.order(2).submitModel(model, state, poseStack, type, light, OverlayTexture.NO_OVERLAY, color, null, outline);
	}

	/** The coat's shells over one renderer's model: bare or armoured, classic or slim arms. */
	static final class Shells {
		private final Supplier<HumanoidModel<?>> wearer;
		/** [armoured][slim] */
		private final HumanoidModel<?>[][] models = new HumanoidModel<?>[2][2];

		Shells(Supplier<HumanoidModel<?>> wearer) {
			this.wearer = wearer;
		}

		private HumanoidModel<?> shell(boolean armoured, boolean slim) {
			int a = armoured ? 1 : 0, s = slim ? 1 : 0;
			if (this.models[a][s] == null) {
				CubeDeformation grow = new CubeDeformation(armoured ? ARMOURED : BARE);
				this.models[a][s] = new WornModel(LayerDefinition.create(PlayerModel.createMesh(grow, slim), 64, 64).bakeRoot(), this.wearer);
			}
			return this.models[a][s];
		}

		@SuppressWarnings({"unchecked", "rawtypes"})
		void submit(PoseStack poseStack, SubmitNodeCollector collector, int lightCoords, HumanoidRenderState state, Coat coat, boolean slim) {
			boolean armoured = !state.chestEquipment.isEmpty();
			HumanoidModel<?> wearer = this.wearer.get();
			// on MCA's own body when it draws them, as every other look is: laid down, swimming or mid-swing, its pose is one it
			// captures, and a body posed a second time on its own left the coat hanging in the air beside the arms
			HumanoidModel mca = McaCompat.LOADED ? McaLookModels.coat(wearer, armoured) : null;
			HumanoidModel model = mca != null ? mca : this.shell(armoured, slim);
			collector.order(1).submitModel(model, state, poseStack, RenderTypes.entityTranslucent(coat.coat()), lightCoords, OverlayTexture.NO_OVERLAY, -1,
				null, state.outlineColor);
			if (coat.whole() > 0.0F) {
				// the gold over all the rest of them, its edges alight
				collector.order(1).submitModel(model, state, poseStack, RenderTypes.entityTranslucent(solmeri((coat.lode() ? "lode_" : "") + "whole")), lightCoords,
					OverlayTexture.NO_OVERLAY, ARGB.white(coat.whole()), null, state.outlineColor);
				int lit = glow(SOLMERI_LINES, state.ageInTicks);
				collector.order(3).submitModel(model, state, poseStack, RenderTypes.eyes(solmeri("whole_glow")), lightCoords, OverlayTexture.NO_OVERLAY,
					ARGB.scaleRGB(lit, coat.whole() * 0.6F), null, state.outlineColor);
			}
			Identifier bent = coat.bentMark();
			if (bent != null) {
				collector.order(2).submitModel(model, state, poseStack, RenderTypes.entityTranslucent(bent), lightCoords, OverlayTexture.NO_OVERLAY,
					BENT_TINT[Mth.clamp(coat.look(), 0, BENT_TINT.length - 1)], null, state.outlineColor);
			}
			if (coat.kings()) {
				collector.order(3).submitModel(model, state, poseStack, RenderTypes.eyes(coat.veins()), lightCoords, OverlayTexture.NO_OVERLAY,
					coat.glow(state.ageInTicks), null, state.outlineColor);
			}
			// the raised plates, over the same arms the coat is on (BioForms' way)
			HumanoidModel posed = wearer;
			if (mca != null) {
				mca.setupAnim(state);
				posed = mca;
			}
			float out = armoured ? ValorPlates.OUT_ARMOURED : ValorPlates.OUT_BARE;
			int glow = coat.rims(state.ageInTicks);
			// (MCA's arms are always the wide ones)
			boolean slimArms = slim && mca == null;
			// (a lost arm hidden, a severed one at rest)
			try (LostParts.Held held = LostParts.settle(posed, state)) {
				float[] bends = ValorPlates.bends(posed, state);
				if (posed.rightArm.visible) {
					ValorPlates.submit(poseStack, collector, lightCoords, posed.rightArm, true, slimArms, coat, out, glow, bends);
				}
				if (posed.leftArm.visible) {
					ValorPlates.submit(poseStack, collector, lightCoords, posed.leftArm, false, slimArms, coat, out, glow, bends);
				}
			}
		}
	}

	// ---- your own arm in first person ------------------------------------------------------------------------------

	/** [slim]: the first-person arms' own shells (apart from the body's, which another mod may draw in first person). */
	private static final PlayerModel[] HANDS = new PlayerModel[2];

	/** After your own first-person arm is drawn (AvatarRenderer.renderHand): your coat over it. */
	public static void firstPersonHand(PoseStack poseStack, SubmitNodeCollector collector, int light, ModelPart arm, PlayerModel source) {
		LocalPlayer player = Minecraft.getInstance().player;
		if (player == null) {
			return;
		}
		Coat coat = coatOf(player);
		if (coat == null) {
			return;
		}
		// (your arm as it's drawn: MCA's villager arm, when it draws your hand, is wide whatever your skin)
		boolean slim = BodyFit.slimHand(player, arm, arm == source.rightArm);
		int s = slim ? 1 : 0;
		if (HANDS[s] == null) {
			HANDS[s] = new PlayerModel(LayerDefinition.create(PlayerModel.createMesh(new CubeDeformation(BARE), slim), 64, 64).bakeRoot(), slim);
		}
		ModelPart part = arm == source.rightArm ? HANDS[s].rightArm : HANDS[s].leftArm;
		part.loadPose(arm.storePose());
		part.xScale = arm.xScale;
		part.yScale = arm.yScale;
		part.zScale = arm.zScale;
		part.visible = true;
		collector.order(1).submitModelPart(part, poseStack, RenderTypes.entityTranslucent(coat.coat()), light, OverlayTexture.NO_OVERLAY, null, -1);
		Identifier bent = coat.bentMark();
		if (bent != null) {
			collector.order(2).submitModelPart(part, poseStack, RenderTypes.entityTranslucent(bent), light, OverlayTexture.NO_OVERLAY, null,
				BENT_TINT[Mth.clamp(coat.look(), 0, BENT_TINT.length - 1)]);
		}
		float age = player.tickCount + Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaPartialTick(false);
		if (coat.kings()) {
			collector.order(3).submitModelPart(part, poseStack, RenderTypes.eyes(coat.veins()), light, OverlayTexture.NO_OVERLAY, null, coat.glow(age));
		}
		ValorPlates.submit(poseStack, collector, light, arm, arm == source.rightArm, slim, coat, ValorPlates.OUT_BARE, coat.rims(age), null);
	}
}

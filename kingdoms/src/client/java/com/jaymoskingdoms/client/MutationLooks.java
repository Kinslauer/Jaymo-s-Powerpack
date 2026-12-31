package com.jaymoskingdoms.client;

import com.jaymoskingdoms.world.hunters.Mutagens;
import com.jaymoskingdoms.world.hunters.Mutagens.Kind;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.McaCompat;
import com.mojang.blaze3d.vertex.PoseStack;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.LivingEntityRenderLayerRegistrationCallback;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

/**
 * What a mutation ({@link Mutagens}) shows on the body, no screen text: for each mutation and each step a skin-shaped set of
 * marks laid over any skin (players, MCA's villagers and the folk; textures from {@code kingdoms/tools/gen_mutation_looks.py},
 * {@code textures/entity/mutation/<kind>_<step>.png}), the lit parts of them ({@code _glow}, which pulse slowly) and slit eyes in
 * the mutation's colour ({@code <kind>_eyes}, over a hunter's eyes). A little of the mutation's own colour drifts off the body
 * now and then. Everyone's client draws everyone's, from the synced state. On an MCA body the marks go on MCA's skin body as
 * heritage looks do ({@link McaLookModels}).
 */
public final class MutationLooks {
	/** One in this many ticks (at the first step; the deepest step doubles it) a particle drifts off a mutated body. */
	static final int DRIFT_EVERY = 14;
	/** The glow's slow pulse: ticks to a full breath, and the dimmest share of the glow. */
	static final float PULSE_TICKS = 70.0F, PULSE_LOW = 0.55F;

	/** On a render state: the mutation and step to draw, {@code step | kind << 2}, or null for none. */
	static final RenderStateDataKey<Integer> KEY = RenderStateDataKey.create(() -> "jaymoskingdoms:mutation_look");

	private MutationLooks() {
	}

	/** From the living renderer's extractRenderState: the body's mutation, from its synced state. */
	public static void extract(LivingEntity entity, LivingEntityRenderState state) {
		Kind kind = Mutagens.kind(entity);
		state.setData(KEY, kind == null ? null : Mutagens.step(entity) | kind.ordinal() << 2);
	}

	private static Identifier tex(Kind kind, String name) {
		return JaymosKingdoms.id("textures/entity/mutation/" + kind.key() + "_" + name + ".png");
	}

	private static final Identifier[][] SKIN = new Identifier[Kind.values().length][4], GLOW = new Identifier[Kind.values().length][4];
	private static final Identifier[] EYES = new Identifier[Kind.values().length];

	static {
		for (Kind kind : Kind.values()) {
			for (int step = 1; step <= Mutagens.MAX_STEP; step++) {
				SKIN[kind.ordinal()][step] = tex(kind, Integer.toString(step));
				GLOW[kind.ordinal()][step] = tex(kind, step + "_glow");
			}
			EYES[kind.ordinal()] = tex(kind, "eyes");
		}
	}

	static void register() {
		LivingEntityRenderLayerRegistrationCallback.EVENT.register((type, renderer, helper, context) -> {
			if (renderer.getModel() instanceof HumanoidModel<?>) {
				helper.register(create(renderer));
			}
		});
		ClientTickEvents.END_CLIENT_TICK.register(MutationLooks::tick);
	}

	@SuppressWarnings({"unchecked", "rawtypes"})
	private static Layer<?> create(RenderLayerParent<?, ?> renderer) {
		return new Layer((RenderLayerParent)renderer);
	}

	static final class Layer<S extends HumanoidRenderState> extends RenderLayer<S, HumanoidModel<S>> {
		Layer(RenderLayerParent<S, HumanoidModel<S>> renderer) {
			super(renderer);
		}

		@Override
		@SuppressWarnings("unchecked")
		public void submit(PoseStack poseStack, SubmitNodeCollector collector, int lightCoords, S state, float yRot, float xRot) {
			Integer code = state.getData(KEY);
			if (code == null || (code & 3) == 0 || state.isInvisible || PowersCover.face(state)) {
				return;
			}
			Kind kind = Kind.values()[code >> 2];
			int step = code & 3;
			HumanoidModel<S> model = this.getParentModel();
			HumanoidModel<S> marks = model, glowing = model;
			if (McaCompat.LOADED) {
				HumanoidModel<?> m, g;
				if (model instanceof PlayerModel player) {
					m = McaLookModels.playerMarks(player);
					g = McaLookModels.playerGlow(player);
				} else {
					m = McaLookModels.marks(model);
					g = McaLookModels.glow(model);
				}
				if (m != null && g != null) {
					marks = (HumanoidModel<S>)m;
					glowing = (HumanoidModel<S>)g;
				}
			}
			int i = kind.ordinal();
			float breath = 0.5F + 0.5F * Mth.sin((state.ageInTicks + (code >> 2) * 11) * Mth.TWO_PI / PULSE_TICKS);
			int g = Math.round(255 * (PULSE_LOW + (1.0F - PULSE_LOW) * breath));
			int tint = 0xFF000000 | g << 16 | g << 8 | g;
			collector.order(1).submitModel(marks, state, poseStack, RenderTypes.entityTranslucent(SKIN[i][step]), lightCoords, OverlayTexture.NO_OVERLAY, -1, null,
				state.outlineColor);
			collector.order(2).submitModel(glowing, state, poseStack, RenderTypes.eyes(GLOW[i][step]), lightCoords, OverlayTexture.NO_OVERLAY, tint, null,
				state.outlineColor);
			collector.order(3).submitModel(glowing, state, poseStack, RenderTypes.eyes(EYES[i]), lightCoords, OverlayTexture.NO_OVERLAY, -1, null, state.outlineColor);
		}
	}

	/** Each client tick: now and then a mote of the mutation's colour drifts off a mutated body (not your own first-person view's). */
	private static void tick(Minecraft minecraft) {
		ClientLevel level = minecraft.level;
		if (level == null || minecraft.isPaused()) {
			return;
		}
		for (Entity entity : level.entitiesForRendering()) {
			if (!(entity instanceof LivingEntity body) || body.isInvisible() || entity instanceof Player p && p.isSpectator()) {
				continue;
			}
			Kind kind = Mutagens.kind(body);
			int step = Mutagens.step(body);
			if (kind == null || step == 0 || entity == minecraft.player && minecraft.options.getCameraType().isFirstPerson()) {
				continue;
			}
			RandomSource random = body.getRandom();
			if (random.nextInt(Math.max(3, DRIFT_EVERY * 2 / (step + 1))) != 0) {
				continue;
			}
			double x = body.getX() + (random.nextDouble() - 0.5) * body.getBbWidth() * 1.4;
			double y = body.getY() + random.nextDouble() * body.getBbHeight();
			double z = body.getZ() + (random.nextDouble() - 0.5) * body.getBbWidth() * 1.4;
			boolean heavy = kind == Kind.NECROTIC || kind == Kind.HOLLOW || kind == Kind.SPIRIT;
			level.addParticle(heavy ? com.jaymoskingdoms.Fx.miasma(kind.color, 0.5F) : com.jaymoskingdoms.Fx.mote(kind.color, 0.5F), x, y, z, 0.0, kind == Kind.INFERNAL ? 0.04 : 0.01, 0.0);
		}
	}
}

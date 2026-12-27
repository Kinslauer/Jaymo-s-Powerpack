package com.jaymospowers.client.blood;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.client.wet.ArmourGrimeTextures;
import com.jaymospowers.core.blood.Bloodied;
import com.jaymospowers.client.wet.CharTextures;
import com.jaymospowers.core.wet.ArmourGrime;
import com.jaymospowers.core.wounds.WoundMarks;
import com.mojang.blaze3d.vertex.PoseStack;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.fabric.api.client.rendering.v1.LivingEntityRenderLayerRegistrationCallback;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import org.jspecify.annotations.Nullable;

/**
 * (0.20.41) Andy liked Hematic's blood on creatures (ideas only). A body splashed with blood ({@link Bloodied#COAT}) is
 * drawn with it over its skin: splotches from our own mask ({@code textures/blood/body_blood.png}), more as it gets
 * bloodier, laid only where the skin has pixels ({@link ArmourGrimeTextures#skin}), in its own blood's colour. It wears
 * off by itself and washes off in water.
 * <p>
 * (0.20.66) Andy: the blood "seemed to be under the skin". A body in the player's layout (players, MCA folk) has it on
 * its outer layer too (hat, jacket, sleeves, trousers), wherever that layer has pixels, so it lies on top of the clothes;
 * a player's downloaded skin is read for this (before, it was painted as a plain whole skin, base layer only).
 * <p>
 * (0.20.55) A corpse keeps the blood it died in ({@link Bloodied#CORPSE_BLOOD}), drying darker: Jaymo's Kitchen hands
 * each body's state to {@link #corpseBody} as it's drawn (its {@code CorpseDressing.BODY} hook, by name), and a dead
 * player drawn in their plain skin gets it through {@code EXTRACT} and {@code SUBMIT}.
 * <p>
 * Andy: the blood "needs to stay drawn on the MCA models". MCA draws a villager (and a player in an MCA body) with its own
 * layers, skin and clothes each on its own model, so blood laid on the body's model sat at the bare skin's depth, under
 * the clothes, and only showed through their gaps. On such a body the blood and dirt are painted over each of
 * MCA's skin and clothes textures and drawn on that layer's own model, after it ({@link McaBlood}).
 * <p>
 * The dirt on a body's own clothes and skin ({@link ArmourGrime#BODY}) is drawn here too, under its blood
 * ({@link ArmourGrimeTextures#body}).
 */
public final class BloodCoatLayer {
	static final RenderStateDataKey<Bloodied.Coat> KEY = RenderStateDataKey.create(() -> "jaymospowers:blood_coat");
	/** (0.20.55) A corpse's blood, drawn in place of a coat. */
	static final RenderStateDataKey<Bloodied.Blood> CORPSE = RenderStateDataKey.create(() -> "jaymospowers:corpse_blood");
	/** The grime on the body's own clothes and skin. */
	static final RenderStateDataKey<ArmourGrime.Grime> GRIME = RenderStateDataKey.create(() -> "jaymospowers:body_grime");
	/** Where the body's own blood runs from its wounds ({@link WoundBlood}), or null to lay it in the old pattern. */
	static final RenderStateDataKey<WoundBlood> WOUNDS = RenderStateDataKey.create(() -> "jaymospowers:wound_blood");
	private static final String DRESSING = "com.jaymoskitchen.client.corpse.CorpseDressing";
	private static final boolean MCA = FabricLoader.getInstance().isModLoaded("mca");
	/** Kitchen's parts a body has lost (its {@code Severed.KEY}, by name), or null without it. */
	private static @Nullable RenderStateDataKey<Integer> kitchenMissing;

	private BloodCoatLayer() {
	}

	@SuppressWarnings({"unchecked", "rawtypes"})
	public static void register() {
		LivingEntityRenderLayerRegistrationCallback.EVENT.register((entityType, renderer, helper, context) -> helper.register((RenderLayer) layer(renderer)));
		hookCorpses();
	}

	/** (0.20.55) Kitchen's corpse drawing hooks; an older Kitchen just draws bodies clean. */
	@SuppressWarnings("unchecked")
	private static void hookCorpses() {
		if (!FabricLoader.getInstance().isModLoaded("jaymoskitchen")) {
			return;
		}
		try {
			Class<?> dressing = Class.forName(DRESSING);
			((List<BiConsumer<Entity, EntityRenderState>>) dressing.getField("BODY").get(null)).add(BloodCoatLayer::corpseBody);
			((List<BiConsumer<Entity, AvatarRenderState>>) dressing.getField("EXTRACT").get(null)).add(BloodCoatLayer::corpseBody);
			((List<BiConsumer<AvatarRenderState, Object[]>>) dressing.getField("SUBMIT").get(null)).add(BloodCoatLayer::submitPlayerCorpse);
			kitchenMissing = (RenderStateDataKey<Integer>) Class.forName("com.jaymoskitchen.client.corpse.Severed").getField("KEY").get(null);
		} catch (ReflectiveOperationException | LinkageError | ClassCastException e) {
			JaymosPowers.LOGGER.warn("Jaymo's Kitchen has no body hook (older Kitchen?): corpses are drawn without their blood", e);
		}
	}

	/** (0.20.55) The body {@code corpse} is drawn as: its own blood, not whatever coat the stand-in body has. */
	private static void corpseBody(Entity corpse, EntityRenderState state) {
		state.setData(KEY, null);
		state.setData(GRIME, null);
		state.setData(CORPSE, BloodSettings.off() || BloodSettings.streamerSafe() ? null : Bloodied.corpseBlood(corpse));
		state.setData(WOUNDS, WoundBlood.of(WoundMarks.corpseMarks(corpse)));
	}

	/**
	 * Andy: severed limbs weren't "rendered with the proper blood and grime layers". A severed part's body
	 * ({@code bodyState}, rebuilt from its saved look) wears the blood and dirt the part itself carries, taken from the
	 * body it came off (a dead body's blood, or the living one's coat and grime), not whatever the rebuilt stand-in has.
	 * Left as it is for a part from before parts carried them.
	 */
	public static void severed(com.jaymospowers.core.SeveredPart part, EntityRenderState bodyState) {
		Bloodied.Blood blood = Bloodied.corpseBlood(part);
		ArmourGrime.Grime grime = part.getAttached(ArmourGrime.BODY);
		if (blood == null && grime == null && part.dressed() < 0) {
			return;
		}
		bodyState.setData(KEY, null);
		bodyState.setData(CORPSE, BloodSettings.off() || BloodSettings.streamerSafe() ? null : blood);
		bodyState.setData(GRIME, grime);
		// a part's wounds aren't kept: its blood lies in the old pattern
		bodyState.setData(WOUNDS, null);
	}

	/**
	 * The same for a player's severed part, drawn straight from their skin ({@code skin}) on {@code model}: its dirt and
	 * blood laid over it, after it.
	 */
	public static void submitSeveredPlayer(com.jaymospowers.core.SeveredPart part, PlayerModel model, AvatarRenderState avatar,
		Identifier skin, PoseStack poseStack, SubmitNodeCollector collector, int light) {
		Bloodied.Blood blood = BloodSettings.off() || BloodSettings.streamerSafe() ? null : Bloodied.corpseBlood(part);
		for (Identifier painted : paints(skin, null, blood, part.getAttached(ArmourGrime.BODY), true)) {
			collector.order(1).submitModel(model, avatar, poseStack, RenderTypes.entityCutout(painted), light, OverlayTexture.NO_OVERLAY,
				avatar.outlineColor);
		}
	}

	/** (0.20.55) Just after a dead player's plain body: its blood over it, in its pose. */
	private static void submitPlayerCorpse(AvatarRenderState avatar, Object[] args) {
		Bloodied.Blood blood = avatar.getData(CORPSE);
		if (blood == null || args.length < 4 || !(args[0] instanceof PlayerModel body) || !(args[1] instanceof PoseStack poseStack)
			|| !(args[2] instanceof SubmitNodeCollector collector) || !(args[3] instanceof Integer light) || avatar.skin == null) {
			return;
		}
		Identifier painted = ArmourGrimeTextures.skin(avatar.skin.body().texturePath(), blood, true, avatar.getData(WOUNDS));
		if (painted != null) {
			collector.order(1).submitModel(body, avatar, poseStack, RenderTypes.entityCutout(painted), light, OverlayTexture.NO_OVERLAY,
				avatar.outlineColor);
		}
	}

	@SuppressWarnings({"unchecked", "rawtypes"})
	private static RenderLayer layer(LivingEntityRenderer<?, ?, ?> renderer) {
		return new Layer(renderer);
	}

	/** From every living renderer's extractRenderState. */
	public static void extract(LivingEntity entity, LivingEntityRenderState state) {
		state.setData(KEY, BloodSettings.off() || BloodSettings.streamerSafe() ? null : Bloodied.coat(entity));
		state.setData(CORPSE, null);
		state.setData(GRIME, ArmourGrime.body(entity));
		int charred = com.jaymospowers.core.wet.Charred.of(entity);
		state.setData(CharTextures.KEY, charred > 0 ? charred : null);
		state.setData(WOUNDS, WoundBlood.of(WoundMarks.marks(entity)));
		// blood running down the side under a torn arm while its stump bleeds (Kitchen draws it, Limb by Limb's)
		KitchenTear.extract(entity, state);
	}

	static final class Layer<S extends LivingEntityRenderState, M extends EntityModel<? super S>> extends RenderLayer<S, M> {
		private final LivingEntityRenderer<?, S, M> renderer;

		Layer(LivingEntityRenderer<?, S, M> renderer) {
			super(renderer);
			this.renderer = renderer;
		}

		@Override
		public void submit(PoseStack poseStack, SubmitNodeCollector collector, int lightCoords, S state, float yRot, float xRot) {
			Bloodied.Coat coat = state.getData(KEY);
			Bloodied.Blood dead = state.getData(CORPSE);
			ArmourGrime.Grime grime = state.getData(GRIME);
			Integer burnt = state.getData(CharTextures.KEY);
			int charred = burnt == null || dead != null ? 0 : burnt;
			if (coat == null && dead == null && grime == null && charred == 0 || state.isInvisible) {
				return;
			}
			int gone = gone(state);
			WoundBlood wounds = state.getData(WOUNDS);
			// an MCA body is drawn by MCA's own layers: the dirt and blood go on those, over its skin and clothes
			if (MCA && McaBlood.submit(this.renderer, state, (texture, clothes) -> burnt(paints(texture, coat, dead, grime, true, gone, wounds),
				clothes ? CharTextures.clothes(texture, charred, true, true) : null, gone), poseStack, collector,
				lightCoords)) {
				return;
			}
			Identifier skin;
			try {
				skin = this.renderer.getTextureLocation(state);
			} catch (RuntimeException e) {
				return;
			}
			// (0.20.66) a body in the player's layout wears the blood over its outer layer too
			boolean layered = this.getParentModel() instanceof PlayerModel;
			List<Identifier> paints = burnt(paints(skin, coat, dead, grime, layered, layered ? gone : 0, wounds),
				layered ? CharTextures.clothes(skin, charred, true, false) : null, gone);
			for (Identifier painted : paints) {
				renderColoredCutoutModel(this.getParentModel(), painted, poseStack, collector, lightCoords, state, -1, 1);
			}
		}
	}

	/**
	 * The parts {@code state}'s body has lost ({@code Dismember} bits): a living one's ({@link
	 * com.jaymospowers.client.Dismembered#MISSING}) or a corpse's (Kitchen's, eaten or torn off or faded).
	 */
	public static int gone(LivingEntityRenderState state) {
		Integer living = state.getData(com.jaymospowers.client.Dismembered.MISSING);
		Integer dead = kitchenMissing == null ? null : state.getData(kitchenMissing);
		return (living == null ? 0 : living) | (dead == null ? 0 : dead);
	}

	/** {@code paints} with the burnt patches {@code charred} of its clothes (or null) under them, cut as they are. */
	private static List<Identifier> burnt(List<Identifier> paints, @Nullable Identifier charred, int gone) {
		if (charred == null) {
			return paints;
		}
		List<Identifier> all = new ArrayList<>(3);
		all.add(LimbCut.cut(charred, gone));
		all.addAll(paints);
		return all;
	}

	static List<Identifier> paints(@Nullable Identifier skin, Bloodied.@Nullable Coat coat, Bloodied.@Nullable Blood dead,
		ArmourGrime.@Nullable Grime grime, boolean layered) {
		return paints(skin, coat, dead, grime, layered, 0, null);
	}

	/**
	 * The pictures to lay over a body drawn from {@code skin}: its dirt, then its blood (a corpse's in place of a coat),
	 * with the parts in {@code gone} cut out of them ({@link LimbCut}), so no blood shows where a limb was eaten or torn off.
	 * With {@code wounds}, the body's own blood runs down from its wounds instead of lying in the old pattern.
	 */
	static List<Identifier> paints(@Nullable Identifier skin, Bloodied.@Nullable Coat coat, Bloodied.@Nullable Blood dead,
		ArmourGrime.@Nullable Grime grime, boolean layered, int gone, @Nullable WoundBlood wounds) {
		if (skin == null) {
			return List.of();
		}
		Identifier dirty = ArmourGrimeTextures.body(skin, grime, layered);
		Identifier painted = dead != null ? ArmourGrimeTextures.skin(skin, dead, layered, wounds)
			: coat != null ? ArmourGrimeTextures.skin(skin, coat, layered, wounds) : null;
		List<Identifier> paints = new ArrayList<>(2);
		if (dirty != null) {
			paints.add(LimbCut.cut(dirty, gone));
		}
		if (painted != null) {
			paints.add(LimbCut.cut(painted, gone));
		}
		return paints;
	}
}

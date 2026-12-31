package com.jaymoskingdoms.client;

import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.night.undead.RisenBodies;
import com.jaymoskingdoms.night.undead.RisenBodies.Body;
import com.jaymoskingdoms.night.undead.RisenLooks;
import com.mojang.blaze3d.vertex.PoseStack;
import java.util.EnumMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;
import net.fabricmc.fabric.api.client.rendering.v1.LivingEntityRenderLayerRegistrationCallback;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import org.jspecify.annotations.Nullable;

/**
 * The risen dead's own bodies ({@link RisenBodies}: Gravebound, Starveling, Fallen Soldier). The zombie's own body wears the
 * body's skin (through {@link OldDeadSkins}; where the Starveling is thin as bone the skin is clear), and this layer hangs
 * the rest on it: the coffin lid, the bare arms and shins, the hung jaw, the helm and half shield ({@link RisenBodyShapes},
 * drawn by kingdoms/tools/gen_risen_bodies.py). The pieces take the body's pose as armour does ({@link WornModel}), so
 * every walk, blow, fall and lost limb of a zombie's is theirs too. A piece gives way to real armour worn in its place.
 */
final class RisenBodyLayer<S extends HumanoidRenderState> extends RenderLayer<S, HumanoidModel<S>> {
	/** What this one is drawn as: its body, its skin, its pieces' sheet, and the pieces it goes without ({@link #HELM} and on). */
	record Look(Body body, Identifier skin, Identifier gear, int without) {
	}

	static final int HELM = 1, CHEST = 2, LEGS = 4, SHIELD = 8, LID = 16;
	/** The slow sway of the jaw and the lid (radians), the lid's knock with each step, and how much a hem gives with the legs. */
	static final float JAW_SWAY = 0.09F, LID_SWAY = 0.02F, LID_KNOCK = 0.07F, HEM = 0.65F;

	private static final RenderStateDataKey<Look> LOOK = RenderStateDataKey.create(() -> "jaymoskingdoms:risen_body");
	/** On a plain zombie: how it's drawn once its body has rotted or been eaten bare (Jaymo's Kitchen). */
	private static final RenderStateDataKey<Look> ROTTEN = RenderStateDataKey.create(() -> "jaymoskingdoms:risen_body_rotten");
	private static final Map<String, Identifier> TEXTURES = new ConcurrentHashMap<>();

	private final Map<Body, Pieces> models = new EnumMap<>(Body.class);

	private RisenBodyLayer(RenderLayerParent<S, HumanoidModel<S>> parent) {
		super(parent);
		this.models.put(Body.GRAVEBOUND, new Pieces(RisenBodyShapes.gravebound(), this::getParentModel));
		this.models.put(Body.STARVELING, new Pieces(RisenBodyShapes.starveling(), this::getParentModel));
		this.models.put(Body.SOLDIER, new Pieces(RisenBodyShapes.soldier(), this::getParentModel));
	}

	static void register() {
		LivingEntityRenderLayerRegistrationCallback.EVENT.register((type, renderer, helper, context) -> {
			if ((type == EntityTypes.ZOMBIE || type == EntityTypes.HUSK) && renderer.getModel() instanceof HumanoidModel<?>) {
				helper.register(layer(renderer));
			}
		});
	}

	@SuppressWarnings({"unchecked", "rawtypes"})
	private static RisenBodyLayer<?> layer(LivingEntityRenderer<?, ?, ?> renderer) {
		return new RisenBodyLayer((RenderLayerParent) renderer);
	}

	/** From OldDeadSkins.extract, for a grown zombie or husk of the present: where and in whose clothes it rose. */
	static void extract(LivingEntity zombie, LivingEntityRenderState state, RisenLooks.Place place, RisenLooks.Land land) {
		Body body = RisenBodies.of(zombie);
		if (body != Body.NONE) {
			state.setData(LOOK, look(zombie, body, place, land));
			if (body == Body.SOLDIER && state.getData(DeadEyes.TEXTURE) != null) {
				// (its eyes sit a row lower, under the helm's brim, as the future's dead's do)
				state.setData(DeadEyes.TEXTURE, DeadEyes.FUTURE);
			}
		} else if (zombie.getType() == EntityTypes.ZOMBIE) {
			state.setData(ROTTEN, look(zombie, Body.STARVELING, place, land));
		}
	}

	private static Look look(LivingEntity zombie, Body body, RisenLooks.Place place, RisenLooks.Land land) {
		int variant = Math.floorMod(zombie.getUUID().hashCode(), RisenBodies.VARIANTS);
		// (the Starveling's are drawn in every land's clothes, the others' only by where they rose)
		String name = body.id + "/" + place.id + (body == Body.STARVELING ? "/" + land.id : "");
		int without = (worn(zombie, EquipmentSlot.HEAD) ? HELM : 0) | (worn(zombie, EquipmentSlot.CHEST) ? CHEST : 0)
			| (worn(zombie, EquipmentSlot.LEGS) ? LEGS : 0) | (worn(zombie, EquipmentSlot.OFFHAND) ? SHIELD : 0)
			| (body == Body.GRAVEBOUND && !RisenBodies.lidOn(zombie) ? LID : 0);
		return new Look(body, texture(name + "_" + variant), texture(name + (body == Body.SOLDIER ? "_" + variant : "") + "_gear"), without);
	}

	private static boolean worn(LivingEntity zombie, EquipmentSlot slot) {
		return !zombie.getItemBySlot(slot).isEmpty();
	}

	private static Identifier texture(String name) {
		return TEXTURES.computeIfAbsent(name, n -> JaymosKingdoms.id("textures/entity/old_dead/bodies/" + n + ".png"));
	}

	private static @Nullable Look of(LivingEntityRenderState state) {
		Look look = state.getData(LOOK);
		return look == null && KitchenParts.bared(state) ? state.getData(ROTTEN) : look;
	}

	/** The skin of the body {@code state}'s zombie has, or {@code plain} for one that hasn't. */
	static @Nullable Identifier skin(LivingEntityRenderState state, @Nullable Identifier plain) {
		Look look = of(state);
		return look == null ? plain : look.skin();
	}

	@Override
	public void submit(PoseStack poseStack, SubmitNodeCollector collector, int lightCoords, S state, float yRot, float xRot) {
		Look look = of(state);
		if (look == null || state.isInvisible) {
			return;
		}
		collector.submitModel(this.models.get(look.body()), state, poseStack, RenderTypes.entityCutout(KitchenParts.dressed(state, look.gear())), lightCoords,
			LivingEntityRenderer.getOverlayCoords(state, 0.0F), -1, null, state.outlineColor);
	}

	/** One body's pieces, hung on the zombie's own head, body, arms and legs. */
	private static final class Pieces extends WornModel {
		private final @Nullable ModelPart cap, lid, ropes, jaw, front, back, helm, coat, tabFront, tabBack, plate, bracer, mail, shield, greave;

		Pieces(ModelPart root, Supplier<HumanoidModel<?>> wearer) {
			super(root, wearer);
			this.cap = child(this.head, "cap");
			this.jaw = child(this.head, "jaw");
			this.helm = child(this.head, "helm");
			this.lid = child(this.body, "lid");
			this.ropes = child(this.body, "ropes");
			this.front = child(this.body, "skirt_front");
			this.back = child(this.body, "skirt_back");
			this.coat = child(this.body, "coat");
			this.tabFront = child(this.coat, "tab_front");
			this.tabBack = child(this.coat, "tab_back");
			this.plate = child(this.rightArm, "plate");
			this.bracer = child(this.rightArm, "bracer");
			this.mail = child(this.leftArm, "mail");
			this.shield = child(this.leftArm, "shield");
			this.greave = child(this.rightLeg, "greave");
		}

		private static @Nullable ModelPart child(@Nullable ModelPart of, String name) {
			return of != null && of.hasChild(name) ? of.getChild(name) : null;
		}

		private static void show(boolean shown, @Nullable ModelPart... parts) {
			for (ModelPart part : parts) {
				if (part != null) {
					part.visible = shown;
				}
			}
		}

		@Override
		public void setupAnim(HumanoidRenderState state) {
			super.setupAnim(state);
			Look look = of(state);
			int without = look == null ? 0 : look.without();
			show((without & HELM) == 0, this.cap, this.helm);
			show((without & CHEST) == 0, this.coat, this.plate, this.bracer, this.mail);
			show((without & LEGS) == 0, this.greave);
			show((without & SHIELD) == 0, this.shield);
			show((without & LID) == 0, this.lid, this.ropes);
			float step = Mth.cos(state.walkAnimationPos * 0.6662F) * Math.min(1.0F, state.walkAnimationSpeed);
			if (this.jaw != null) {
				this.jaw.xRot += (Mth.sin(state.ageInTicks * 0.11F) + 1.0F) * JAW_SWAY;
				this.jaw.zRot += step * JAW_SWAY;
			}
			if (this.lid != null) {
				this.lid.zRot += Mth.sin(state.ageInTicks * 0.05F) * LID_SWAY + step * LID_KNOCK;
			}
			// the hems give way to the leg that swings out, forward or back
			float ahead = Math.min(0.0F, Math.min(this.rightLeg.xRot, this.leftLeg.xRot)) * HEM;
			float behind = Math.max(0.0F, Math.max(this.rightLeg.xRot, this.leftLeg.xRot)) * HEM;
			swing(this.front, ahead);
			swing(this.tabFront, ahead);
			swing(this.back, behind);
			swing(this.tabBack, behind);
		}

		private static void swing(@Nullable ModelPart hem, float by) {
			if (hem != null) {
				hem.xRot += by;
			}
		}
	}
}

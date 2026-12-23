package com.jaymospowers.client.power.nanite.look;

import com.mojang.blaze3d.vertex.PoseStack;
import java.util.List;
import com.jaymospowers.power.nanite.NaniteBody;
import com.jaymospowers.client.power.nanite.cloud.CloudRegistry;
import com.jaymospowers.client.power.nanite.mixin.ModelPartAccessor;
import com.jaymospowers.power.nanite.form.SuitRules;
import net.fabricmc.fabric.api.client.rendering.v1.FabricRenderState;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.ArmorModelSet;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.EquipmentLayerRenderer;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.resources.model.EquipmentClientInfo;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.equipment.EquipmentAsset;
import net.minecraft.world.item.equipment.EquipmentAssets;
import org.jspecify.annotations.Nullable;

/**
 * The nanite armor: while you're suited up, every armor slot you leave empty gets a nanite piece, drawn the way
 * the game draws any armor (same shapes, with its own pictures: graphite plates with lines of cyan light, or the
 * colors the player picked, see SuitColors),
 * so with the cube look on it's cubes too, and it ripples into place with the rest of the suit (see SuitRenderer).
 * It isn't an item and never touches your inventory: only the look is drawn here. What it protects is worked
 * out by the world (see SuitRules).
 */
public final class NaniteArmor extends RenderLayer<AvatarRenderState, PlayerModel> {
	public static final ResourceKey<EquipmentAsset> ASSET =
		ResourceKey.create(EquipmentAssets.ROOT_ID, Identifier.fromNamespaceAndPath(NaniteBody.MOD_ID, "nanite"));
	/** The light lines, drawn over the plates in a picture of their own, so each takes its own color (see SuitColors). */
	public static final ResourceKey<EquipmentAsset> LIGHTS =
		ResourceKey.create(EquipmentAssets.ROOT_ID, Identifier.fromNamespaceAndPath(NaniteBody.MOD_ID, "nanite_lights"));
	/** Drawn in the same order the game draws real armor. */
	private static final EquipmentSlot[] ORDER = {EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET, EquipmentSlot.HEAD};
	/** In the lights' picture: the chest's core (the brightest light); every other pixel there is a light line. */
	private static final int CORE = 0xFEFEFE;

	private final ArmorModelSet<PlayerModel> models;
	private final EquipmentLayerRenderer equipment;

	private NaniteArmor(final RenderLayerParent<AvatarRenderState, PlayerModel> parent, final ArmorModelSet<PlayerModel> models,
		final EquipmentLayerRenderer equipment) {
		super(parent);
		this.models = models;
		this.equipment = equipment;
	}

	/** The layer for one kind of player renderer (wide or slim arms, the same as the game's own armor). */
	public static NaniteArmor layer(final RenderLayerParent<AvatarRenderState, PlayerModel> parent, final EntityRendererProvider.Context context) {
		final List<ModelPart.Cube> arm = ((ModelPartAccessor) (Object) parent.getModel().rightArm).nanotech$getCubes();
		final boolean slim = !arm.isEmpty() && arm.get(0).maxX - arm.get(0).minX < 3.5F;
		return new NaniteArmor(parent,
			ArmorModelSet.bake(slim ? ModelLayers.PLAYER_SLIM_ARMOR : ModelLayers.PLAYER_ARMOR, context.getModelSet(), part -> new PlayerModel(part, slim)),
			context.getEquipmentRenderer());
	}

	@Override
	public void submit(
		final PoseStack poseStack, final SubmitNodeCollector collector, final int light, final AvatarRenderState state, final float yRot, final float xRot
	) {
		final Integer built = ((FabricRenderState) state).getData(CloudRegistry.NANITE_ARMOR);
		// the slots poured as the Rig's layered plates are drawn there (RigSuit, Andy's nanite pick D1), not as flat armour
		final int build = built == null ? 0 : built & ~com.jaymospowers.client.rig.RigSuit.pouredSlots((FabricRenderState) state);
		if (build == 0 || state.isInvisible) {
			return;
		}
		// pieces carrying suit enchantments glint: drawn as cubes, the suit's own violet shimmer does it (see SuitRenderer); with
		// the cube look off, the game's own enchantment glint
		final Integer glint = ((FabricRenderState) state).getData(CloudRegistry.SUIT_GLINT);
		final Boolean cubes = ((FabricRenderState) state).getData(CloudRegistry.CUBES);
		final boolean plain = cubes == null || !cubes;
		// the plates and the lights each in the player's own color (the pictures are shades of gray, painted the way dyed armor is)
		final Integer colors = ((FabricRenderState) state).getData(CloudRegistry.SUIT_COLORS);
		final int packed = colors != null ? colors : 0;
		final Integer looks = ((FabricRenderState) state).getData(CloudRegistry.LOOKS);
		final int style = com.jaymospowers.power.nanite.form.Looks.style(looks != null ? looks : 0);
		final ItemStack lights = paint(com.jaymospowers.power.nanite.form.SuitColors.lightPaint(packed, style), false);
		for (EquipmentSlot slot : ORDER) {
			if ((build & SuitRules.bit(slot)) != 0) {
				final boolean shines = plain && glint != null && (glint & SuitRules.bit(slot)) != 0;
				final EquipmentClientInfo.LayerType type =
					slot == EquipmentSlot.LEGS ? EquipmentClientInfo.LayerType.HUMANOID_LEGGINGS : EquipmentClientInfo.LayerType.HUMANOID;
				this.equipment.renderLayers(type, ASSET, this.models.get(slot), state,
					paint(com.jaymospowers.power.nanite.form.SuitColors.platePaint(packed, style), shines),
					poseStack, collector, light, null, state.outlineColor, 1);
				// the lights go on after the plates, so they win where they sit on the same spot
				this.equipment.renderLayers(type, LIGHTS, this.models.get(slot), state, lights, poseStack, collector, light, null, state.outlineColor, 3);
			}
		}
	}

	/** Stand-in items the game paints the pieces with (a dye color each, and a glint for an enchanted piece). */
	private static final java.util.Map<Long, ItemStack> PAINTS = new java.util.HashMap<>();

	private static ItemStack paint(final int rgb, final boolean glint) {
		return PAINTS.computeIfAbsent((long) rgb << 1 | (glint ? 1L : 0L), key -> {
			final ItemStack stack = new ItemStack(com.jaymospowers.power.nanite.item.NanoItems.NANITES);
			stack.set(net.minecraft.core.component.DataComponents.DYED_COLOR, new net.minecraft.world.item.component.DyedItemColor(rgb));
			if (glint) {
				stack.set(net.minecraft.core.component.DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true);
			}
			return stack;
		});
	}

	/** Is this one of the nanite armor's pictures? */
	public static boolean isNanite(final @Nullable Identifier texture) {
		return texture != null && NaniteBody.MOD_ID.equals(texture.getNamespace()) && texture.getPath().startsWith("textures/entity/equipment/");
	}

	/** Is this the lights' picture (not the plates')? */
	public static boolean isLights(final @Nullable Identifier texture) {
		return isNanite(texture) && texture.getPath().endsWith("/nanite_lights.png");
	}

	/**
	 * How much light a pixel of a nanite armor picture gives: 2 for the chest's core, 1 for a light line, 0 for plating
	 * (everything in the plates' picture).
	 */
	public static int light(final int argb, final boolean lights) {
		if (!lights || (argb >>> 24) < 128) {
			return 0;
		}
		return (argb & 0xFFFFFF) == CORE ? 2 : 1;
	}
}

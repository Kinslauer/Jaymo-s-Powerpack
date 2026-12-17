package com.jaymospowers.client;

import com.jaymospowers.client.mixin.LivingRendererScaleInvoker;
import com.mojang.blaze3d.vertex.PoseStack;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.component.ResolvableProfile;
import org.joml.Matrix4f;
import org.jspecify.annotations.Nullable;

/**
 * A player's head (the item, set down as a block, or worn: a captain's trophy, a bounty head) drawn as the villager MCA
 * draws that player as, instead of the skin on their account. Andy (2026-11-22): "looks like mob heads take the default
 * player skin instead of our MCA rewrites". The game draws every player head as a plain skull in the account's skin, so
 * the head a captain took off you wasn't your face. Only for a player MCA knows a look for ({@code McaLooks}); anyone
 * else's head is drawn as before.
 * <p>The skull is drawn in a player head's own model space (the neck at the origin, the head 8 units up from it), which is
 * where the villager's renderer puts its head too, once its turn, flip, scale and lift are undone: so the villager is drawn with
 * only its head showing ({@link Dismembered#ONLY}), on the skull's place.
 */
public final class McaPlayerHeads {
	private static final CameraRenderState NO_CAMERA = new CameraRenderState();
	/** A person's head taken into the pack (Powers' {@code SeveredPart#asItem}): their id → how they looked, from the head's profile. */
	private static final java.util.Map<UUID, String> LOOKS = new java.util.HashMap<>();
	/** Those people, made to be drawn (never in the world), for the level they were made in. */
	private static final java.util.Map<UUID, Entity> BODIES = new java.util.LinkedHashMap<>(16, 0.75F, true) {
		@Override
		protected boolean removeEldestEntry(java.util.Map.Entry<UUID, Entity> eldest) {
			return size() > 64;
		}
	};
	private static net.minecraft.world.level.@Nullable Level bodiesIn;

	private McaPlayerHeads() {
	}

	/** The id of the player {@code profile} is for, or null for none. */
	public static @Nullable UUID id(@Nullable ResolvableProfile profile) {
		if (profile == null) {
			return null;
		}
		return id(profile.partialProfile());
	}

	/** The id {@code profile} is for, or null; a severed person's head's look is kept by it, to draw it by. */
	public static @Nullable UUID id(com.mojang.authlib.GameProfile profile) {
		UUID id = profile.id();
		if (id == null || id.equals(net.minecraft.util.Util.NIL_UUID)) {
			return null;
		}
		for (com.mojang.authlib.properties.Property look : profile.properties().get(com.jaymospowers.core.SeveredPart.LOOK_PROPERTY)) {
			if (!look.value().equals(LOOKS.get(id))) {
				LOOKS.put(id, look.value());
				BODIES.remove(id);
			}
		}
		return id;
	}

	/** The person a severed head of {@code id} was, made from how they looked; null if it isn't one, or there's no level. */
	private static @Nullable Entity severed(UUID id) {
		String look = LOOKS.get(id);
		net.minecraft.client.multiplayer.ClientLevel level = Minecraft.getInstance().level;
		if (look == null || level == null) {
			return null;
		}
		if (bodiesIn != level) {
			BODIES.clear();
			bodiesIn = level;
		}
		Entity body = BODIES.get(id);
		if (body != null) {
			return body;
		}
		net.minecraft.nbt.CompoundTag tag;
		try {
			tag = net.minecraft.nbt.TagParser.parseCompoundFully(look);
		} catch (Exception e) {
			return null;
		}
		net.minecraft.resources.Identifier type = net.minecraft.resources.Identifier.tryParse(tag.getStringOr("id", ""));
		var entityType = type == null ? java.util.Optional.<net.minecraft.world.entity.EntityType<?>>empty()
			: net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getOptional(type);
		body = entityType.isEmpty() ? null : entityType.get().create(level, net.minecraft.world.entity.EntitySpawnReason.LOAD);
		if (body == null) {
			return null;
		}
		try {
			body.load(net.minecraft.world.level.storage.TagValueInput.create(net.minecraft.util.ProblemReporter.DISCARDING, level.registryAccess(), tag));
		} catch (RuntimeException e) {
			// drawn as a fresh one of its kind
		}
		// never in the world, so no id of its own (negative: can't clash)
		body.setId(-3000 - BODIES.size());
		BODIES.put(id, body);
		return body;
	}

	/**
	 * Draws the head of the villager MCA draws player {@code id} as, where a player head's skull would be drawn with this
	 * {@code poseStack}. False (nothing drawn) when there's no such villager: the caller draws the skull as usual.
	 */
	public static boolean submit(@Nullable UUID id, PoseStack poseStack, SubmitNodeCollector collector, int lightCoords, int outlineColor) {
		if (id == null) {
			return false;
		}
		Entity look = com.jaymoskitchen.client.corpse.McaLooks.of(Optional.of(id));
		if (!(look instanceof LivingEntity)) {
			// (Andy, 2026-12-16) a person's head taken into the pack: drawn as they looked
			look = severed(id);
		}
		if (!(look instanceof LivingEntity villager)) {
			return false;
		}
		Minecraft minecraft = Minecraft.getInstance();
		EntityRenderer<? super Entity, ?> renderer = minecraft.getEntityRenderDispatcher().getRenderer(villager);
		EntityRenderState state = renderer.createRenderState(villager, minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(false));
		state.nameTag = null;
		state.displayFireAnimation = false;
		state.lightCoords = lightCoords;
		state.outlineColor = outlineColor;
		state.setData(Dismembered.ONLY, com.jaymospowers.core.Dismember.HEAD);
		if (state instanceof LivingEntityRenderState living) {
			living.hasRedOverlay = false;
			living.deathTime = 0.0F;
			living.walkAnimationPos = 0.0F;
			living.walkAnimationSpeed = 0.0F;
			living.bodyRot = 0.0F;
			living.yRot = 0.0F;
			living.xRot = 0.0F;
			living.scale = 1.0F;
		}
		// the renderer's way from its feet to its model (LivingEntityRenderer#submit, facing 0): a half turn, the flip, its own
		// scale (MCA's genes) and the lift; undone, its head's model space lies on the skull's
		Matrix4f toModel = new Matrix4f().rotateY((float)Math.PI).scale(-1.0F, -1.0F, 1.0F);
		if (renderer instanceof LivingRendererScaleInvoker scaling && state instanceof LivingEntityRenderState living) {
			PoseStack own = new PoseStack();
			scaling.jaymospowers$scale(living, own);
			toModel.mul(own.last().pose());
		}
		toModel.translate(0.0F, -1.501F, 0.0F);
		poseStack.pushPose();
		poseStack.mulPose(toModel.invert());
		submitBody(renderer, state, poseStack, collector);
		poseStack.popPose();
		return true;
	}

	@SuppressWarnings("unchecked")
	private static <S extends EntityRenderState> void submitBody(EntityRenderer<?, S> renderer, EntityRenderState state, PoseStack poseStack,
		SubmitNodeCollector collector) {
		renderer.submit((S) state, poseStack, collector, NO_CAMERA);
	}
}

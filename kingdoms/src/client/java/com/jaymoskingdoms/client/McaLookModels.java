package com.jaymoskingdoms.client;

import net.conczin.mca.client.model.CommonVillagerModel;
import net.conczin.mca.client.model.PlayerEntityExtendedModel;
import net.conczin.mca.client.model.VillagerEntityModelMCA;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.player.PlayerModel;
import org.jspecify.annotations.Nullable;

/**
 * (0.7.92) The bodies a villager's heritage looks are drawn on when it's an MCA villager ({@link VillagerLooks}). MCA
 * doesn't skin the animated model: it draws the skin, face, clothes and hair each on its own copy of its body, inflated
 * a little more each time (skin 0, face 0.01, clothes 0.0625, hair 0.125). Drawn on the bare animated model, the marks
 * sat at the skin's own depth and fought it, so they get MCA's body too: the marks just over the skin
 * ({@link #MARKS_INFLATE}), the glow just over the face ({@link #GLOW_INFLATE}), both under the clothes, posed and
 * shown like the animated model the way MCA's own layers are. Only loaded with MCA.
 */
final class McaLookModels {
	/** How far past MCA's skin the marks sit, and the glow (marks, eyes) past MCA's face (0.01). */
	static final float MARKS_INFLATE = 0.005F, GLOW_INFLATE = 0.02F;

	private static @Nullable VillagerEntityModelMCA marks, glow;
	private static @Nullable PlayerEntityExtendedModel<?> playerMarks, playerGlow;
	/** The coats' bodies, bare and over a chestplate ({@link #coat}). */
	private static final @Nullable VillagerEntityModelMCA[] COATS = new VillagerEntityModelMCA[2];
	private static final @Nullable PlayerEntityExtendedModel<?>[] PLAYER_COATS = new PlayerEntityExtendedModel<?>[2];

	private McaLookModels() {
	}

	/** Per model class: its "receives the deferred pose" flag, or null when it has none. */
	private static final java.util.Map<Class<?>, java.util.Optional<java.lang.reflect.Field>> DEFERRED = new java.util.concurrent.ConcurrentHashMap<>();

	/**
	 * (0.7.457) Whether {@code model}, drawn for {@code state}, takes its whole pose from the one MCA captured off the
	 * renderer's model as it was posed for the layers: that pose already holds what {@link ModelPoses#after} laid on
	 * that model ({@code MobSwingLivingEntityRendererMixin}), so laying it on again doubles it.
	 */
	static boolean posedByMca(Object model, Object state) {
		if (!(state instanceof net.conczin.mca.client.render.VillagerStateHolder holder) || holder.mca$getHumanoidModelPose() == null) {
			return false;
		}
		if (model instanceof net.conczin.mca.client.model.PlayerArmorExtendedModel<?>) {
			// (0.7.507) MCA's armour on its bodies copies that pose too in its setupAnim, with no flag of its own (Andy: "armor
			// seems broken on the new races"): a Bio-built's hunch went on its armour twice
			return true;
		}
		java.lang.reflect.Field flag = DEFERRED.computeIfAbsent(model.getClass(), McaLookModels::deferredFlag).orElse(null);
		try {
			return flag != null && flag.getBoolean(model);
		} catch (IllegalAccessException e) {
			return false;
		}
	}

	/** Whether MCA draws the body with {@code state} as its villager look (its arms then always wide). */
	static boolean villagerBody(Object state) {
		return state instanceof net.conczin.mca.client.render.VillagerStateHolder holder && holder.mca$isVillagerRendererActive();
	}

	/** Whether MCA draws this player's own first-person hand (its wide villager arm), as its AvatarRenderer mixin decides. */
	static boolean drawsHand(java.util.UUID player, boolean right) {
		return net.conczin.mca.MCAClient.isPlayerRendererAllowed() && net.conczin.mca.MCAClient.renderArms(player, right ? "right_arm" : "left_arm")
			&& net.conczin.mca.MCAClient.getPlayerData(player).isPresent();
	}

	/** Whether the body drawn with {@code state} is a woman's, by MCA's genes (StrongBodyLook: a woman carries less bulk). */
	static boolean female(Object state) {
		if (!(state instanceof net.conczin.mca.client.render.VillagerStateHolder holder) || !holder.mca$isGeneticsRendererActive()) {
			return false;
		}
		net.conczin.mca.client.render.VillagerVisuals visuals = holder.mca$getVisuals();
		return visuals != null && visuals.female();
	}

	private static java.util.Optional<java.lang.reflect.Field> deferredFlag(Class<?> type) {
		for (Class<?> c = type; c != null; c = c.getSuperclass()) {
			try {
				java.lang.reflect.Field f = c.getDeclaredField("receivesDeferredAnimationPose");
				f.setAccessible(true);
				return java.util.Optional.of(f);
			} catch (NoSuchFieldException | RuntimeException ignored) {
				// (up the tree)
			}
		}
		return java.util.Optional.empty();
	}

	/** The body to draw the marks on, posed like {@code parent}; null when the parent isn't MCA's (folk, others). */
	static @Nullable HumanoidModel<?> marks(HumanoidModel<?> parent) {
		if (!(parent instanceof VillagerEntityModelMCA villager)) {
			return null;
		}
		if (marks == null) {
			marks = create(MARKS_INFLATE);
		}
		return pose(villager, marks);
	}

	/** The body to draw the glow (glowing marks and eyes) on, just over MCA's face; null when the parent isn't MCA's. */
	static @Nullable HumanoidModel<?> glow(HumanoidModel<?> parent) {
		if (!(parent instanceof VillagerEntityModelMCA villager)) {
			return null;
		}
		if (glow == null) {
			glow = create(GLOW_INFLATE);
		}
		return pose(villager, glow);
	}

	/**
	 * (0.7.219) The same for a player MCA draws ({@link HeritageLooks}): MCA's skin layer's body, posed by MCA's own pose
	 * for the player (the one its skin, clothes and hair take, and Touch'n Motion's over it). Drawn on the player's
	 * animated model instead, the marks were posed a second time on their own, and with Touch'n Motion the two came
	 * apart (Andy, 2026-10-26: the character stood still while the heritage marks moved). Null when MCA isn't drawing them.
	 */
	static @Nullable PlayerModel playerMarks(PlayerModel parent) {
		if (!(parent instanceof PlayerEntityExtendedModel<?> player)) {
			return null;
		}
		if (playerMarks == null) {
			playerMarks = createPlayer(MARKS_INFLATE);
		}
		return pose(player, playerMarks);
	}

	/** The player's body for the glow, just over MCA's face; null when MCA isn't drawing the player. */
	static @Nullable PlayerModel playerGlow(PlayerModel parent) {
		if (!(parent instanceof PlayerEntityExtendedModel<?> player)) {
			return null;
		}
		if (playerGlow == null) {
			playerGlow = createPlayer(GLOW_INFLATE);
		}
		return pose(player, playerGlow);
	}

	/**
	 * MCA's own body grown to where a Valor's coat or a Solmeri's Gravitas sits ({@link ValorLook#BARE}, or
	 * {@link ValorLook#ARMOURED} over a chestplate), a player's or a villager's: it takes MCA's pose and build as the skin,
	 * clothes and hair do, so the coat stays on the arms however they lie. Null when MCA isn't drawing them.
	 */
	static @Nullable HumanoidModel<?> coat(HumanoidModel<?> parent, boolean armoured) {
		int i = armoured ? 1 : 0;
		float grow = armoured ? ValorLook.ARMOURED : ValorLook.BARE;
		if (parent instanceof PlayerEntityExtendedModel<?> player) {
			if (PLAYER_COATS[i] == null) {
				PLAYER_COATS[i] = createPlayer(grow);
			}
			return pose(player, PLAYER_COATS[i]);
		}
		if (parent instanceof VillagerEntityModelMCA villager) {
			if (COATS[i] == null) {
				COATS[i] = create(grow);
			}
			return pose(villager, COATS[i]);
		}
		return null;
	}

	/** (0.7.609) Whether MCA draws this player (its body is MCA's), so their face, eyes and all, is MCA's. */
	static boolean drawsPlayer(PlayerModel parent) {
		return parent instanceof PlayerEntityExtendedModel<?>;
	}

	private static PlayerEntityExtendedModel<?> createPlayer(float inflate) {
		// as MCA builds a player's skin layer body: wide arms, the 64x64 skin, no wear parts
		PlayerEntityExtendedModel<?> model = new PlayerEntityExtendedModel<>(
			LayerDefinition.create(VillagerEntityModelMCA.bodyData(new CubeDeformation(inflate), false), 64, 64).bakeRoot(), false);
		return model.receiveDeferredAnimationPose().hideWears();
	}

	private static PlayerEntityExtendedModel<?> pose(PlayerEntityExtendedModel<?> parent, PlayerEntityExtendedModel<?> model) {
		parent.copyPropertiesTo(model);
		model.copyVisibility(parent);
		return model;
	}

	private static VillagerEntityModelMCA create(float inflate) {
		// as MCA builds its skin layer's body: the 64x64 skin, no wear parts
		VillagerEntityModelMCA model = new VillagerEntityModelMCA(
			LayerDefinition.create(VillagerEntityModelMCA.bodyData(new CubeDeformation(inflate)), 64, 64).bakeRoot());
		model.receiveDeferredAnimationPose();
		return model.hideWears();
	}

	private static VillagerEntityModelMCA pose(VillagerEntityModelMCA parent, VillagerEntityModelMCA model) {
		parent.copyPropertiesTo(model);
		model.copyVisibility(parent);
		return model;
	}

	/** An Ocellan has no chest of a woman's ({@link OcellanBody#apply}): MCA's extra parts for one, shrunk to nothing. */
	static void hideChest(HumanoidModel<?> model) {
		if (model instanceof CommonVillagerModel<?> villager) {
			for (net.minecraft.client.model.geom.ModelPart part : villager.getBreastParts()) {
				OcellanBody.hide(part);
			}
		}
	}

	/**
	 * (0.7.321) A goblin's breasts ({@link GoblinBody#apply}): MCA poses them as parts of their own off a man's chest
	 * (each time, from its own dimensions); they go onto the goblin's, scaled with its body and leant into its hunch.
	 */
	static void goblinChest(HumanoidModel<?> model, float[] body, float[] scale, float hunch) {
		if (!(model instanceof CommonVillagerModel<?> villager)) {
			return;
		}
		float cos = net.minecraft.util.Mth.cos(hunch), sin = net.minecraft.util.Mth.sin(hunch);
		for (net.minecraft.client.model.geom.ModelPart part : villager.getBreastParts()) {
			float x = part.x * scale[0], y = part.y * scale[1], z = part.z * scale[2];
			part.x = body[0] + x;
			part.y = body[1] + y * cos - z * sin;
			part.z = body[2] + y * sin + z * cos;
			part.xRot += hunch;
			part.xScale *= scale[0];
			part.yScale *= scale[1];
			part.zScale *= scale[2];
		}
	}

	/**
	 * A woman's breasts (parts of their own, placed off the body after it's posed) onto a chest broadened {@code broad} and
	 * deepened {@code deep} by Might ({@link StrongBodyLook}).
	 */
	static void strongChest(HumanoidModel<?> model, float broad, float deep) {
		if (!(model instanceof CommonVillagerModel<?> villager)) {
			return;
		}
		for (net.minecraft.client.model.geom.ModelPart part : villager.getBreastParts()) {
			part.x = model.body.x + (part.x - model.body.x) * broad;
			part.z = model.body.z + (part.z - model.body.z) * deep;
			part.xScale *= broad;
			part.zScale *= deep;
		}
	}
}

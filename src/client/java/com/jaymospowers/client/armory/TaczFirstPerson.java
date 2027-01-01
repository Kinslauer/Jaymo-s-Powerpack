package com.jaymospowers.client.armory;

import com.jaymospowers.JaymosPowers;
import java.util.Set;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * TaCZ guns (the future's modern ones) in first person beside First-person Model (tr7zw). Both hook the start of drawing the
 * first-person hand: TaCZ to draw the gun with its own arms, sights and animations, First-person Model to cancel the
 * vanilla hands and show your body instead. First-person Model went first, so TaCZ never drew: you saw the body's
 * third-person arm with the gun down at the hip, nothing animated and aiming couldn't bring it up. First-person Model
 * keeps a list of items that get the usual first-person hands ("autoVanillaHands", for maps and Create's potato cannon);
 * TaCZ's gun item goes on it, so with a gun in hand the body hides its arms and TaCZ draws the gun.
 * <p>
 * Reached by reflection, so neither is a compile dependency: {@code FirstPersonModelCore.instance.getConfig()
 * .autoVanillaHands} and {@code getLogicHandler().reloadAutoVanillaHandsSettings()}. The config set isn't saved unless
 * the player saves First-person Model's settings screen, and then keeping the gun on it is right anyway.
 * <p>
 * TaCZ draws its arms with the vanilla first-person hand (AvatarRenderer.renderHand), which Entity Model Features
 * animates with Fresh Animations' first-person arm moves. Those are made for the vanilla hand's spot; on arms TaCZ has
 * moved to the gun's grips they swung the arms off around the view. EmfCompat pauses them while a gun's in hand
 * ({@link #holdingGun}): the gun's own animations move the arms.
 */
public final class TaczFirstPerson {
	/** Every TaCZ gun is this one item, told apart by its GunId (armory/TaczGuns). */
	private static final String GUN_ITEM = "tacz:modern_kinetic_gun";

	private static final boolean LOADED = FabricLoader.getInstance().isModLoaded("tacz");
	private static Item gun;

	private TaczFirstPerson() {
	}

	/**
	 * With a gun in hand, the body First-person Model draws in your own view keeps its arms to itself: the gun is already in the
	 * arms TaCZ draws, and the body's pair showed in front of you besides, worst crouched or lying prone. An emote's arms still
	 * show ({@code EmoteBodyArmsMixin}). Right before the model is drawn.
	 */
	public static void hideBodyArms(net.minecraft.client.model.Model<?> model, @org.jspecify.annotations.Nullable Object state) {
		if (state instanceof net.minecraft.client.renderer.entity.state.AvatarRenderState avatar
			&& model instanceof net.minecraft.client.model.HumanoidModel<?> h
			&& com.jaymospowers.client.power.web.FirstPersonCompat.isCameraBody(avatar)
			&& holdingGun(net.minecraft.client.Minecraft.getInstance().player) && !GunOnBack.shown()
			&& !(com.jaymospowers.client.EmoteFirstPerson.hands(net.minecraft.client.Minecraft.getInstance().player, 0.0F)
				instanceof com.jaymospowers.client.EmoteFirstPerson.Hands hands && hands.k() > 0.0F)) {
			h.rightArm.visible = false;
			h.leftArm.visible = false;
		}
	}

	/** {@code entity} has a TaCZ gun in either hand. */
	public static boolean holdingGun(Object entity) {
		if (!LOADED || !(entity instanceof LivingEntity living)) {
			return false;
		}
		return isGun(living.getMainHandItem()) || isGun(living.getOffhandItem());
	}

	/** {@code stack} is a TaCZ gun. */
	public static boolean isGun(ItemStack stack) {
		if (!LOADED || stack.isEmpty()) {
			return false;
		}
		if (gun == null) {
			gun = BuiltInRegistries.ITEM.getValue(Identifier.parse(GUN_ITEM));
		}
		return gun != Items.AIR && stack.is(gun);
	}

	public static void init() {
		FabricLoader loader = FabricLoader.getInstance();
		if (loader.isModLoaded("tacz") && loader.isModLoaded("firstperson")) {
			// after First-person Model has loaded its config, before its first-tick reload of the list (which reads it)
			ClientLifecycleEvents.CLIENT_STARTED.register(client -> addToVanillaHands(GUN_ITEM));
		}
	}

	/** Puts {@code item} on First-person Model's vanilla-hands list (also the musket's, {@link MusketSights}, and the fishing rod's). */
	@SuppressWarnings("unchecked")
	public static void addToVanillaHands(String item) {
		try {
			Class<?> core = Class.forName("dev.tr7zw.firstperson.FirstPersonModelCore");
			Object instance = core.getField("instance").get(null);
			Object config = core.getMethod("getConfig").invoke(instance);
			Set<String> items = (Set<String>)config.getClass().getField("autoVanillaHands").get(config);
			if (items.add(item)) {
				Object logic = core.getMethod("getLogicHandler").invoke(instance);
				logic.getClass().getMethod("reloadAutoVanillaHandsSettings").invoke(logic);
			}
		} catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
			JaymosPowers.LOGGER.warn("Couldn't put {} on First-person Model's vanilla-hands list; it may sit low in first person", item, e);
		}
	}
}

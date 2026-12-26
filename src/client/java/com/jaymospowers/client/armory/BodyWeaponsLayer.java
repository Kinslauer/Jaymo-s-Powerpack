package com.jaymospowers.client.armory;

import com.jaymospowers.armory.BodyWeapons;
import com.jaymospowers.armory.BodyWeapons.Home;
import com.jaymospowers.client.BodyCover;
import com.jaymospowers.client.Dismembered;
import com.jaymospowers.client.backpack.BackpackClient;
import com.jaymospowers.client.menu.MenuTabs;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import java.util.List;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.LivingEntityRenderLayerRegistrationCallback;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.network.chat.Component;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.Avatar;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TridentItem;
import org.jspecify.annotations.Nullable;

/**
 * Weapons in their set places on the body ({@link BodyWeapons}), drawn on every player from what the server syncs. Each
 * item is drawn as if held in a hand placed at its home: a virtual arm at the home is turned (pitch, then twist about the
 * blade, then roll across the body) and the item drawn as the game draws it in that hand, so every weapon's own held model
 * is used (WeaponMod's guns, our flintlocks, swords). Over a chestplate, leggings or a costume each item sits further out
 * from the body; back items sit out over a worn backpack. The Character page (H) has the toggle for free placement.
 * <p>NPCs the same way, on any humanoid body (an MCA villager's, a guard's): what Jaymo's Kingdoms says they carry
 * ({@link BodyWeapons#carry}), extracted from the living renderer's state.
 */
public final class BodyWeaponsLayer {
	// ===== the knobs ================================================================================================
	/**
	 * Each home drawn in a hand, in {@link Home} order: where the grip sits (body pixels: x to the body's left, y down from
	 * the neck, z back), the virtual arm's pitch (degrees: 0 points the blade forward, 90 straight down, 115 down and back,
	 * -90 up), its twist about the blade (90 turns the flat of a gun or blade to face front or back), its roll across the
	 * body, the size, and which way "out" is (x, z) for armour and backpack clearance. The twin harness is only ever drawn
	 * flat ({@link #ICON_TWIN_OUTER}); its rows are unused.
	 */
	static final float[][] HOMES = {
		// x,     y,     z,    pitch, twist, roll, size, out x, out z
		{4.6F, 11.0F, -0.5F, 115.0F, 0.0F, 8.0F, 0.85F, 1.0F, 0.0F},     // HIP_LEFT: sword hung from the belt, hilt forward
		{-4.6F, 11.0F, -0.5F, 115.0F, 0.0F, -8.0F, 0.85F, -1.0F, 0.0F},  // HIP_RIGHT
		{2.2F, 3.5F, -2.7F, 90.0F, 90.0F, 55.0F, 0.6F, 0.0F, -1.0F},     // CHEST_LEFT: pistol on the strap, barrel down across
		{-2.2F, 3.5F, -2.7F, 90.0F, 90.0F, -55.0F, 0.6F, 0.0F, -1.0F},   // CHEST_RIGHT
		{2.4F, 10.0F, -2.7F, 90.0F, 90.0F, 25.0F, 0.6F, 0.0F, -1.0F},    // SASH_LEFT: pistol tucked in the sash at the front
		{-2.4F, 10.0F, -2.7F, 90.0F, 90.0F, -25.0F, 0.6F, 0.0F, -1.0F},  // SASH_RIGHT
		{1.5F, 7.0F, 2.8F, -90.0F, 90.0F, -30.0F, 0.9F, 0.0F, 1.0F},     // BACK_LEFT: long gun, muzzle up over the shoulder
		{-1.5F, 7.0F, 2.8F, -90.0F, 90.0F, 30.0F, 0.9F, 0.0F, 1.0F},     // BACK_RIGHT
		{0.0F, 6.0F, 3.6F, 90.0F, 90.0F, 0.0F, 0.9F, 0.0F, 1.0F},        // BACK_SHIELD: over everything else on the back
		{0.0F, 10.5F, 2.8F, 90.0F, 90.0F, 90.0F, 0.7F, 0.0F, 1.0F},      // BACK_TOOL (unused: tools are drawn flat)
		{-2.0F, -0.5F, 3.4F, 90.0F, 90.0F, -30.0F, 0.9F, 0.0F, 1.0F},    // TWIN_OUTER (unused)
		{-5.0F, 1.2F, 2.8F, 90.0F, 90.0F, -24.0F, 0.9F, 0.0F, 1.0F},     // TWIN_INNER (unused)
	};

	/*
	 * The back, drawn flat (Andy, 2026-12-17, with a Witcher picture: "the silver sword should be similar sized, the longsword
	 * only slightly longer, and all displayed on the back like so. the crossbow is clipping and the sword pngs are mis sized.
	 * reshape them all so there is room on every back for at least two swords or a sword and a shield, or crossbow"). Drawn
	 * in a hand, each weapon's model brings its own hand transform: the Armory longsword's is 1.7 times the size and 9 pixels
	 * out, so it stuck far off the back and clipped. Swords, bows, crossbows, spears and tools on the back are drawn instead
	 * as their inventory picture (ItemDisplayContext.GUI: every item's picture fits one 16-pixel square, the blade corner to
	 * corner), laid flat on the back, so every sword is the same size and a longsword is only {@link #LONGER} longer.
	 * Each lies in its own layer out from the back (a tool innermost, then a crossbow beside the swords, the twin harness's
	 * two swords, a large crossbow, a bow or spear, the shield outside them all), so nothing passes through anything else.
	 * Each place: x, y, z (body pixels, as HOMES; for a sword the pommel, else the picture's middle), roll (degrees about the
	 * back, from the picture as seen from behind turned upside down), size (body pixels per picture pixel), lean (degrees:
	 * negative tips the lower end in toward the back), and 1 when the place is the pommel.
	 * Seen from behind, the twin harness's pommels sit just beside the head over the left shoulder, the blades running down
	 * to the right hip at 24 degrees from upright, as in the picture; roll = 180 - (135 - 24).
	 */
	/*
	 * Andy, 2026-12-17, after the first go: "there is too much space, they should be held on back as if in a scabbard.
	 * drawing from the back requires clearance of the grip so the handles should clear the left or right shoulder (however
	 * they choose) and the crossbow should take the space on the right. the larger crossbows like the heavy are fine on the
	 * lower back like pictured." So the swords lie close along the back, the pommel only as far out as clears the back of
	 * the head (4 pixels) and leaning in to a pixel off the back at the tip, and the whole grip rises above the shoulder
	 * (the arm's top, 2 pixels above the neck). The places below are for grips over the left shoulder; over the right
	 * ({@link BodyWeapons#rightShoulder}) every flat place is mirrored ({@link #mirror}), the long arms with them.
	 */
	/** The first sword of the twin harness (the silver one), pommel over the left shoulder beside the head, 24 degrees from upright. */
	static final float[] ICON_TWIN_OUTER = {6.2F, -6.0F, 4.5F, 69.0F, 0.82F, -5.0F, 1.0F};
	/** The sword beside it: 2 pixels further out along the shoulder and 1.6 lower, just nearer the back. */
	static final float[] ICON_TWIN_INNER = {7.38F, -3.72F, 3.6F, 69.0F, 0.82F, -5.0F, 1.0F};
	/** A crossbow on the right of the back beside the swords, the prod across the right shoulder blade, the butt to the right hip. */
	static final float[] ICON_CROSSBOW = {-3.0F, 4.0F, 2.8F, 161.0F, 0.62F, -5.0F, 0.0F};
	/** A large crossbow (heavy, box-fed) slung low across the small of the back, the prod at the left hip, over the swords. */
	static final float[] ICON_LARGE_CROSSBOW = {0.0F, 8.6F, 4.4F, 225.0F, 0.66F, 0.0F, 0.0F};
	/** A bow, spear or trident from the right shoulder down to the left hip, across the swords and over them. */
	static final float[] ICON_LONG = {-0.5F, 4.5F, 4.7F, 195.0F, 0.8F, 0.0F, 0.0F};
	/** A second long arm in the same place as the first (BACK_LEFT under BACK_RIGHT's): moved this far (x, y, z) from it. */
	static final float[] SECOND_LONG = {2.2F, 1.2F, 0.8F}, SECOND_CROSSBOW = {1.0F, 2.6F, 0.8F}, SECOND_LARGE_CROSSBOW = {0.0F, -3.4F, 0.8F};
	/** A sheaf of javelins (a stack in one place): each this far along, out (pixels) and turned (degrees) from the last; at most so many. */
	static final float[] SHEAF = {1.3F, 0.35F, 12.0F};
	static final int SHEAF_MOST = 4;
	/** A tool or axe across the small of the back, head to the right, the innermost layer (under the swords' tips). */
	static final float[] ICON_TOOL = {0.0F, 10.4F, 2.4F, 135.0F, 0.62F, 0.0F, 0.0F};
	/** How much longer a longsword or claymore hangs than a sword. */
	static final float LONGER = 1.1F;
	/** How much further out a long gun (drawn in a hand) hangs when the twin harness is worn under it. */
	static final float GUN_OVER_SWORDS = 2.4F;
	/** The shield's home is this far from the back's own layer; it moves out past the outermost thing under it. */
	static final float SHIELD_BASE = 3.0F;

	/** How much further out (pixels) over a chestplate or leggings, over a costume's suit, and (back) over a backpack. */
	static final float OVER_ARMOUR = 1.2F, OVER_COSTUME = 0.5F, OVER_BACKPACK = 5.0F;
	/** A picture's pommel from its middle (blocks): the bottom-left corner, half a pixel in. */
	private static final float POMMEL = 0.5F - 0.5F / 16.0F;
	// ================================================================================================================

	/**
	 * One body's homes this frame: each home's item, ready to draw (null where empty), how each is laid flat (null where it
	 * is drawn in a hand), how many of it lie side by side (one of the Solmeri's javelins), how far out a long gun and the shield move to clear what is under them.
	 */
	record Shown(@Nullable ItemStackRenderState[] items, float[][] flat, int[] counts, float gunOut, float shieldOut) {
	}

	static final RenderStateDataKey<Shown> KEY = RenderStateDataKey.create(() -> "jaymospowers:body_weapons");

	private BodyWeaponsLayer() {
	}

	public static void init() {
		LivingEntityRenderLayerRegistrationCallback.EVENT.register((entityType, renderer, helper, context) -> {
			// (players' bodies, and every humanoid NPC's)
			if (renderer instanceof AvatarRenderer<?> || renderer.getModel() instanceof HumanoidModel<?>) {
				helper.register(layer(renderer));
			}
		});
		MenuTabs.characterLink(() -> {
			Player player = Minecraft.getInstance().player;
			return player == null ? null
				: Component.translatable(BodyWeapons.free(player) ? "menu.jaymospowers.body_weapons.free" : "menu.jaymospowers.body_weapons.set");
		}, () -> ClientPlayNetworking.send(new BodyWeapons.Toggle()));
		// where short swords go first, and which shoulder the back harness's grips rise over (each player's own)
		MenuTabs.characterLink(() -> {
			Player player = Minecraft.getInstance().player;
			return player == null ? null : Component.translatable(BodyWeapons.swordsOnBack(player)
				? "menu.jaymospowers.body_weapons.swords_back" : "menu.jaymospowers.body_weapons.swords_hip");
		}, () -> ClientPlayNetworking.send(new BodyWeapons.Carry((byte) 0)));
		MenuTabs.characterLink(() -> {
			Player player = Minecraft.getInstance().player;
			return player == null ? null : Component.translatable(BodyWeapons.rightShoulder(player)
				? "menu.jaymospowers.body_weapons.shoulder_right" : "menu.jaymospowers.body_weapons.shoulder_left");
		}, () -> ClientPlayNetworking.send(new BodyWeapons.Carry((byte) 1)));
	}

	@SuppressWarnings({"unchecked", "rawtypes"})
	private static Layer<?> layer(LivingEntityRenderer<?, ?, ?> renderer) {
		return new Layer((RenderLayerParent) renderer);
	}

	/** From the avatar renderer's extractRenderState: each home's item model. */
	public static void extract(Avatar entity, AvatarRenderState state) {
		extractBody(entity, state);
	}

	/** From the living renderer's extractRenderState, for an NPC's body (a player's is {@link #extract}'s). */
	public static void extractNpc(LivingEntity entity, LivingEntityRenderState state) {
		if (!(entity instanceof Avatar) && state instanceof HumanoidRenderState) {
			extractBody(entity, state);
		}
	}

	private static void extractBody(LivingEntity entity, LivingEntityRenderState state) {
		show(entity, state, BodyWeapons.shown(entity));
	}

	/** {@code homes} (one item per home) on {@code entity}'s state, to draw: what it carries, and (NpcHolsterClient) its holstered hands. */
	static void show(LivingEntity entity, LivingEntityRenderState state, List<ItemStack> homes) {
		if (homes.isEmpty()) {
			state.setData(KEY, null);
			return;
		}
		int count = Math.min(homes.size(), HOMES.length);
		ItemStackRenderState[] items = new ItemStackRenderState[count];
		float[][] flat = new float[count][];
		int[] counts = new int[count];
		boolean twin = false;
		for (Home home : new Home[] {Home.TWIN_OUTER, Home.TWIN_INNER}) {
			twin |= home.ordinal() < count && !homes.get(home.ordinal()).isEmpty();
		}
		ItemStack firstLong = Home.BACK_RIGHT.ordinal() < count ? homes.get(Home.BACK_RIGHT.ordinal()) : ItemStack.EMPTY;
		boolean right = BodyWeapons.rightShoulder(entity);
		float gunOut = twin ? GUN_OVER_SWORDS : 0.0F;
		// the outermost layer under the shield (the back's own surface when nothing is there)
		float outermost = 0.0F;
		boolean any = false;
		for (int i = 0; i < count; i++) {
			ItemStack stack = homes.get(i);
			if (stack.isEmpty()) {
				continue;
			}
			float[] lie = flat(i, stack, firstLong);
			if (lie != null && right && i != Home.BACK_TOOL.ordinal()) {
				mirror(lie, stack.getItem() instanceof CrossbowItem);
			}
			ItemStackRenderState item = new ItemStackRenderState();
			Minecraft.getInstance().getItemModelResolver().updateForLiving(item, stack, lie != null ? ItemDisplayContext.GUI : context(i), entity);
			if (item.isEmpty()) {
				continue;
			}
			items[i] = item;
			flat[i] = lie;
			counts[i] = Math.clamp(stack.getCount(), 1, SHEAF_MOST);
			any = true;
			if (lie != null) {
				outermost = Math.max(outermost, lie[2] + lie[4] * 0.5F);
			} else if (twin && (i == Home.BACK_LEFT.ordinal() || i == Home.BACK_RIGHT.ordinal())) {
				// (a long gun with nothing under it already hangs under the shield's own home)
				outermost = Math.max(outermost, HOMES[i][2] + gunOut + 0.8F);
			}
		}
		float shieldOut = Math.max(0.0F, outermost - SHIELD_BASE);
		state.setData(KEY, any ? new Shown(items, flat, counts, gunOut, shieldOut) : null);
	}

	/**
	 * How {@code stack} lies flat in home {@code home} ({@link #ICON_TWIN_OUTER}'s fields), or null when it is drawn in a
	 * hand (hips, chest, sash, the shield, long guns). {@code firstLong}: what BACK_RIGHT holds; a second long arm in
	 * BACK_LEFT that would lie in the same place (two crossbows, or two of bows and spears) moves aside.
	 */
	private static float @Nullable [] flat(int home, ItemStack stack, ItemStack firstLong) {
		Home[] homes = Home.values();
		float[] lie = switch (homes[home]) {
			case TWIN_OUTER -> ICON_TWIN_OUTER.clone();
			case TWIN_INNER -> ICON_TWIN_INNER.clone();
			case BACK_TOOL -> ICON_TOOL.clone();
			case BACK_LEFT, BACK_RIGHT -> longArm(stack);
			default -> null;
		};
		if (lie == null) {
			return null;
		}
		if (BodyWeapons.kind(stack) == BodyWeapons.Kind.GREATSWORD) {
			lie[4] *= LONGER;
		}
		float[] first = homes[home] == Home.BACK_LEFT && !firstLong.isEmpty() ? longArm(firstLong) : null;
		if (first != null && first[3] == lie[3]) {
			float[] move = !(stack.getItem() instanceof CrossbowItem) ? SECOND_LONG : large(stack) ? SECOND_LARGE_CROSSBOW : SECOND_CROSSBOW;
			lie[0] += move[0];
			lie[1] += move[1];
			lie[2] += move[2];
		}
		return lie;
	}

	/**
	 * How a long arm lies on the back: a crossbow on the right (a large one low across), a bow, spear or trident on the
	 * slant; a gun (null) in a hand.
	 */
	private static float @Nullable [] longArm(ItemStack stack) {
		if (stack.getItem() instanceof CrossbowItem) {
			return (large(stack) ? ICON_LARGE_CROSSBOW : ICON_CROSSBOW).clone();
		}
		if (stack.getItem() instanceof BowItem || stack.getItem() instanceof TridentItem || stack.is(ItemTags.SPEARS)
			|| com.jaymospowers.gear.WeaponKind.carry(stack) == com.jaymospowers.gear.WeaponKind.Carry.POLE) {
			return ICON_LONG.clone();
		}
		return null;
	}

	/** Whether {@code stack} is one of the larger crossbows (heavy, box-fed), slung low across the back. */
	private static boolean large(ItemStack stack) {
		return stack.getItem() instanceof com.jaymospowers.armory.HeavyCrossbowItem
			|| stack.getItem() instanceof com.jaymospowers.tinkering.ranged.BoxCrossbowItem;
	}

	/**
	 * {@code lie} for grips over the right shoulder: mirrored across the spine. The picture is turned, not flipped, so its
	 * main line mirrors: the corner-to-corner one (a blade, a bow) by 90 - roll, a crossbow's stock (the other diagonal)
	 * by 270 - roll.
	 */
	private static void mirror(float[] lie, boolean crossbow) {
		lie[0] = -lie[0];
		lie[3] = crossbow ? 270.0F - lie[3] : 90.0F - lie[3];
	}

	/** The hand a home's item is drawn in: the left hand's model for homes on the body's left (+x). */
	private static ItemDisplayContext context(int home) {
		return HOMES[home][0] > 0.0F ? ItemDisplayContext.THIRD_PERSON_LEFT_HAND : ItemDisplayContext.THIRD_PERSON_RIGHT_HAND;
	}

	static final class Layer<S extends HumanoidRenderState> extends RenderLayer<S, HumanoidModel<S>> {
		Layer(RenderLayerParent<S, HumanoidModel<S>> renderer) {
			super(renderer);
		}

		@Override
		public void submit(PoseStack poseStack, SubmitNodeCollector collector, int lightCoords, S state, float yRot, float xRot) {
			Shown shown = state.getData(KEY);
			// (nor on a severed head or limb, drawn as the whole body with only that part showing)
			if (shown == null || state.isInvisible || state.getData(Dismembered.ONLY) != null) {
				return;
			}
			HumanoidModel<S> body = this.getParentModel();
			boolean costume = BodyCover.body(state);
			boolean backpack = state instanceof AvatarRenderState avatar && BackpackClient.worn(avatar);
			poseStack.pushPose();
			body.root().translateAndRotate(poseStack);
			body.body.translateAndRotate(poseStack);
			for (int i = 0; i < shown.items().length; i++) {
				ItemStackRenderState item = shown.items()[i];
				if (item == null) {
					continue;
				}
				float[] lie = shown.flat()[i];
				float[] h = HOMES[i];
				float y = lie != null ? lie[1] : h[1];
				boolean back = lie != null || h[8] > 0.0F;
				boolean low = y >= 9.0F;
				boolean armour = low ? !state.legsEquipment.isEmpty() || !state.chestEquipment.isEmpty() : !state.chestEquipment.isEmpty();
				float out = (armour ? OVER_ARMOUR : 0.0F) + (costume ? OVER_COSTUME : 0.0F) + (back && backpack ? OVER_BACKPACK : 0.0F);
				if (lie != null && shown.counts()[i] > 1) {
					sheaf(poseStack, collector, lightCoords, state, item, lie, shown.counts()[i], out);
					continue;
				}
				poseStack.pushPose();
				if (lie != null) {
					poseStack.translate(lie[0] / 16.0F, lie[1] / 16.0F, (lie[2] + out) / 16.0F);
					strongBack(state, poseStack);
					// laid flat on the back, seen from behind: leaned, turned about the back, sized; a sword hangs from its pommel
					poseStack.rotateDegrees(Axis.XP, lie[5]);
					poseStack.rotateDegrees(Axis.ZP, lie[3]);
					poseStack.scale(lie[4], lie[4], lie[4]);
					if (lie[6] > 0.0F) {
						// the picture's pommel corner (half a pixel in from the bottom-left corner) to the place
						poseStack.translate(POMMEL, POMMEL, 0.0F);
					}
					item.submit(poseStack, collector, lightCoords, OverlayTexture.NO_OVERLAY, 0);
					poseStack.popPose();
					continue;
				}
				if (i == Home.BACK_SHIELD.ordinal()) {
					out += shown.shieldOut();
				} else if (i == Home.BACK_LEFT.ordinal() || i == Home.BACK_RIGHT.ordinal()) {
					out += shown.gunOut();
				}
				poseStack.translate((h[0] + h[7] * out) / 16.0F, h[1] / 16.0F, (h[2] + h[8] * out) / 16.0F);
				// on a back and chest broadened by Might (Jaymo's Kingdoms), a weapon keeps its own shape
				strongBack(state, poseStack);
				// the virtual arm: roll across the body, twist about the blade, pitch from forward to its lie
				poseStack.rotateDegrees(Axis.ZP, h[5]);
				poseStack.rotateDegrees(Axis.YP, h[4]);
				poseStack.rotateDegrees(Axis.XP, h[3]);
				// the game's own turn from an arm to the item in its hand (ItemInHandLayer), less the arm's length
				poseStack.rotateDegrees(Axis.XP, -90.0F);
				poseStack.rotateDegrees(Axis.YP, 180.0F);
				poseStack.translate((h[0] > 0.0F ? -1.0F : 1.0F) / 16.0F, 0.125F, 0.0F);
				poseStack.scale(h[6], h[6], h[6]);
				item.submit(poseStack, collector, lightCoords, OverlayTexture.NO_OVERLAY, 0);
				poseStack.popPose();
			}
			poseStack.popPose();
		}
	}

	/** {@code count} of the same long arm lying on the back in a sheaf: each beside the last, a little further out and fanned about the middle. */
	private static void sheaf(PoseStack poseStack, SubmitNodeCollector collector, int lightCoords, HumanoidRenderState state, ItemStackRenderState item,
		float[] lie, int count, float out) {
		for (int k = 0; k < count; k++) {
			float from = k - (count - 1) * 0.5F;
			poseStack.pushPose();
			poseStack.translate((lie[0] + from * SHEAF[0]) / 16.0F, lie[1] / 16.0F, (lie[2] + out + k * SHEAF[1]) / 16.0F);
			strongBack(state, poseStack);
			poseStack.rotateDegrees(Axis.XP, lie[5]);
			poseStack.rotateDegrees(Axis.ZP, lie[3] + from * SHEAF[2]);
			poseStack.scale(lie[4], lie[4], lie[4]);
			item.submit(poseStack, collector, lightCoords, OverlayTexture.NO_OVERLAY, 0);
			poseStack.popPose();
		}
	}

	/** Jaymo's Kingdoms' {@code StrongBodyLook.back(Object, PoseStack)}, found once (null without it). */
	private static java.lang.invoke.@Nullable MethodHandle strongBack;
	private static boolean strongBackLooked;

	/** What's carried on a body broadened by its Might back to its own shape (nothing without Jaymo's Kingdoms). */
	static void strongBack(Object state, PoseStack poseStack) {
		if (!strongBackLooked) {
			strongBackLooked = true;
			try {
				strongBack = java.lang.invoke.MethodHandles.publicLookup().findStatic(Class.forName("com.jaymoskingdoms.client.StrongBodyLook"), "back",
					java.lang.invoke.MethodType.methodType(void.class, Object.class, PoseStack.class));
			} catch (ReflectiveOperationException | LinkageError e) {
				strongBack = null;
			}
		}
		if (strongBack != null) {
			try {
				strongBack.invoke(state, poseStack);
			} catch (Throwable e) {
				strongBack = null;
			}
		}
	}
}

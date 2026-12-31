package com.jaymospowers.client.packlook;

import com.jaymospowers.client.UiStyle;
import com.mojang.blaze3d.platform.NativeImage;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.resources.Identifier;

/**
 * Andy's UI checklist, the other mods' screens he picked: Cooking for Blockheads and Pantry, the rune
 * altar, the spell binding table, the elephant's packs, the creeper minion tracker, Better Advancements' window and
 * Simple Voice Chat's panels are drawn in vanilla's light inventory grey, next to our dark screens.
 *
 * <p>Nothing of theirs is copied or shipped. When one of the textures in {@link #TEXTURES} is read from its own mod, the
 * pixels in vanilla's six inventory greys are swapped for {@link UiStyle}'s window tones ({@link #repaint}); every other
 * pixel (arrows, icons, their own art) is left as it is. Those screens write their labels in vanilla's dark grey, which
 * would vanish on the dark panel, so while one of {@link #SCREENS} is open that grey is drawn light ({@link #text}).
 * Screens of the same mods that use vanilla's own chest texture are not listed, and stay as vanilla as the inventory.
 *
 * <p>Andy: "can you do the same but in the vanilla grey, and allow us to swap between", then (2026-12-08) "a default
 * styled around vanilla, then another theme based on ours, following the texturelook logic and commands": the vanilla
 * texture look ({@code /texturelook vanilla}, {@link com.jaymospowers.client.TextureLook}) leaves those mods' screens
 * exactly as they ship them, the Reason look paints them dark. Switching reloads the textures, so they change at once.
 *
 * <p>The dark UI ({@code /uilook dark} on the vanilla look, {@link UiStyle#NIGHT}; Andy, 2026-12-10, "our UI is a bit
 * bright") paints them in its charcoal too, and with them vanilla's own container screens ({@link #NIGHT_TEXTURES}: chests,
 * furnaces, the crafting table, the anvil and the rest, the recipe book beside them), whose labels turn light the same
 * way. The creative inventory stays as vanilla draws it: its tabs are sprites this doesn't reach.
 *
 * <p>Andy's UI overhaul pick m1 (2026-12-30, other mods "into the kit wherever a mod lets us"): JEI's panels, slots and tabs
 * and Trinkets' slot pop-ups take the same swap, so they join the dark inventory, and on the Reason look Fancy Toasts' default
 * toast swaps its cold navy for the kit's warm plate and bronze rim. The window tones are the kit's since step 4a.
 */
public final class DarkPanels {
	/** Vanilla's inventory greys (panel, bevel light, bevel shade, slot, slot edge, a mid step) and what each becomes. */
	private static final int[][] SWAPS = {
		{0xC6C6C6, UiStyle.WINDOW_BODY}, {0xC7C7C7, UiStyle.WINDOW_BODY}, {0xFFFFFF, UiStyle.WINDOW_LIGHT}, {0x555555, UiStyle.WINDOW_SHADE},
		{0x8B8B8B, UiStyle.WINDOW_CANVAS}, {0x373737, UiStyle.WINDOW_EDGE}, {0x6F6F6F, UiStyle.NIGHT ? 0xFF1A1A1A : 0xFF13100C},
	};
	/** The crafter's own slot greys (its toggled-off frame), on the dark UI's vanilla screens only. */
	private static final int[][] NIGHT_SWAPS = {{0xADADAD, 0xFF3A3A3A}, {0x737373, 0xFF262626}, {0x383838, 0xFF0C0C0C}};
	/** Vanilla's label grey, and what it is drawn as on a repainted screen (the dark UI's a plain light grey). */
	private static final int LABEL = 0xFF404040, LABEL_LIGHT = UiStyle.NIGHT ? 0xFFE0E0E0 : 0xFFE6DDCA;
	/**
	 * JEI's own lighter greys (its recipe and tooltip boxes' inner edges, the recipe preview's shade), swapped along with
	 * {@link #SWAPS} so its panels join the dark inventory (Andy's UI overhaul pick m1, 2026-12-30).
	 */
	private static final int[][] JEI_SWAPS = {{0x999999, UiStyle.WINDOW_SHADE}, {0xD8D8D8, UiStyle.WINDOW_LIGHT}, {0xB3B3B3, UiStyle.WINDOW_LIGHT},
		{0x4C4C4C, UiStyle.WINDOW_SHADE}};
	/** JEI's sprites that are panels, slots, tabs or bars (its icons, arrows and buttons keep their own art). */
	private static final Set<String> JEI_PANELS = Set.of("bookmark_list_background", "bookmark_list_slot_background", "brewing_stand_background",
		"catalyst_tab", "gui_background", "ingredient_list_background", "ingredient_list_slot_background",
		"interactive_ingredient_tooltip_background", "output_slot", "recipe_catalyst_slot_background", "recipe_options_tab",
		"recipe_preview_background", "scrollbar_background", "scrollbar_marker", "single_recipe_background", "slot", "tab_selected",
		"tab_unselected");
	/**
	 * Fancy Toasts' default toast ({@code fancytoasts:textures/toast/vanilla.png}): its cold navy panel, inner panel, deep
	 * shade and blue-grey rim, and the HUD kit's plate tones they become on the Reason look (pick m1).
	 */
	private static final Identifier TOAST = Identifier.fromNamespaceAndPath("fancytoasts", "textures/toast/vanilla.png");
	private static final int[][] TOAST_SWAPS = {{0x0C0D13, 0xFF14100C}, {0x181922, 0xFF1F1912}, {0x040406, 0xFF0A0806}, {0x565B77, 0xFF846A3A}};

	private static final Set<Identifier> TEXTURES = Set.of(
		id("minecraft", "container/inventory"),
		id("cookingforblockheads", "gui"), id("cookingforblockheads", "oven"), id("cookingforblockheads", "spice_rack"),
		id("cookingforblockheads", "container/chicken_sink"), id("cookingforblockheads", "container/cookie_jar"),
		id("pantryforblockheads", "container/artisan_press"),
		id("runes", "crafting_altar"),
		id("mutantmonsters", "creeper_minion_tracker"),
		id("naturalist", "container/elephant"),
		id("spell_engine", "spell_binding"),
		id("betteradvancements", "window"), id("betteradvancements", "tabs"),
		// (Trinkets' slot pop-ups, beside the inventory: pick m1)
		id("trinkets", "more_slots"), id("trinkets", "blank_back"),
		id("voicechat", "gui_audio_devices"), id("voicechat", "gui_create_group"), id("voicechat", "gui_enter_password"),
		id("voicechat", "gui_group"), id("voicechat", "gui_join_group"), id("voicechat", "gui_voicechat"),
		id("voicechat", "gui_voicechat_settings"), id("voicechat", "gui_volumes"));

	/** Vanilla's container screens' textures, repainted on the dark UI only (the Reason look leaves them to its own packs). */
	private static final Set<Identifier> NIGHT_TEXTURES = Set.of(
		id("minecraft", "container/generic_54"), id("minecraft", "container/shulker_box"), id("minecraft", "container/furnace"),
		id("minecraft", "container/blast_furnace"), id("minecraft", "container/smoker"), id("minecraft", "container/crafting_table"),
		id("minecraft", "container/crafter"), id("minecraft", "container/dispenser"), id("minecraft", "container/hopper"),
		id("minecraft", "container/brewing_stand"), id("minecraft", "container/anvil"), id("minecraft", "container/smithing"),
		id("minecraft", "container/enchanting_table"), id("minecraft", "container/grindstone"), id("minecraft", "container/loom"),
		id("minecraft", "container/cartography_table"), id("minecraft", "container/stonecutter"), id("minecraft", "container/beacon"),
		id("minecraft", "container/horse"), id("minecraft", "container/nautilus"), id("minecraft", "container/villager"),
		id("minecraft", "recipe_book"));

	/** The vanilla screens that draw them (and every screen extending one, as a mod's chest often does). */
	private static final Set<String> NIGHT_SCREENS = Set.of(
		"net.minecraft.client.gui.screens.inventory.ContainerScreen",
		"net.minecraft.client.gui.screens.inventory.ShulkerBoxScreen",
		"net.minecraft.client.gui.screens.inventory.AbstractFurnaceScreen",
		"net.minecraft.client.gui.screens.inventory.CraftingScreen",
		"net.minecraft.client.gui.screens.inventory.CrafterScreen",
		"net.minecraft.client.gui.screens.inventory.DispenserScreen",
		"net.minecraft.client.gui.screens.inventory.HopperScreen",
		"net.minecraft.client.gui.screens.inventory.BrewingStandScreen",
		"net.minecraft.client.gui.screens.inventory.ItemCombinerScreen",
		"net.minecraft.client.gui.screens.inventory.EnchantmentScreen",
		"net.minecraft.client.gui.screens.inventory.GrindstoneScreen",
		"net.minecraft.client.gui.screens.inventory.LoomScreen",
		"net.minecraft.client.gui.screens.inventory.CartographyTableScreen",
		"net.minecraft.client.gui.screens.inventory.StonecutterScreen",
		"net.minecraft.client.gui.screens.inventory.BeaconScreen",
		"net.minecraft.client.gui.screens.inventory.AbstractMountInventoryScreen",
		"net.minecraft.client.gui.screens.inventory.MerchantScreen");

	/** The screens that draw those textures (a screen that extends one counts). */
	private static final Set<String> SCREENS = Set.of(
		"net.minecraft.client.gui.screens.inventory.InventoryScreen",
		"com.jaymospowers.client.baubles.BaublesScreen",
		"net.blay09.mods.cookingforblockheads.client.gui.screen.KitchenScreen",
		"net.blay09.mods.cookingforblockheads.client.gui.screen.OvenScreen",
		"net.blay09.mods.cookingforblockheads.client.gui.screen.SpiceRackScreen",
		"net.blay09.mods.cookingforblockheads.client.gui.screen.ChickenSinkScreen",
		"net.blay09.mods.cookingforblockheads.client.gui.screen.CookieJarScreen",
		"net.blay09.mods.pantryforblockheads.client.screen.ArtisanPressScreen",
		"net.runes.client.RuneCraftingScreen",
		"fuzs.mutantmonsters.common.client.gui.screens.CreeperMinionTrackerScreen",
		"com.crispytwig.naturalist.client.gui.screens.inventory.ElephantInventoryScreen",
		"net.spell_engine.spellbinding.SpellBindingScreen",
		"betteradvancements.common.gui.BetterAdvancementsScreen",
		"mezz.jei.gui.recipes.RecipesGui",
		"de.maxhenkel.voicechat.gui.CreateGroupScreen",
		"de.maxhenkel.voicechat.gui.EnterPasswordScreen",
		"de.maxhenkel.voicechat.gui.VoiceChatScreen",
		"de.maxhenkel.voicechat.gui.VoiceChatSettingsScreen",
		"de.maxhenkel.voicechat.gui.audiodevice.SelectDeviceScreen",
		"de.maxhenkel.voicechat.gui.group.GroupScreen",
		"de.maxhenkel.voicechat.gui.group.JoinGroupScreen",
		"de.maxhenkel.voicechat.gui.volume.AdjustVolumesScreen");

	private static final Map<Class<?>, Boolean> KNOWN = new ConcurrentHashMap<>();
	private DarkPanels() {
	}

	private static Identifier id(String namespace, String name) {
		return Identifier.fromNamespaceAndPath(namespace, "textures/gui/" + name + ".png");
	}

	/**
	 * True while the other mods' screens are painted dark: the Reason look, or the dark UI on the vanilla look (false: the
	 * light vanilla look leaves them grey).
	 */
	public static boolean dark() {
		return !com.jaymospowers.client.TextureLook.vanilla() || UiStyle.NIGHT;
	}

	/** Swaps vanilla's inventory greys in {@code image} for the dark window's, if {@code texture} is one of ours to repaint. */
	public static void repaint(Identifier texture, NativeImage image) {
		if (TOAST.equals(texture)) {
			// (the Reason look only: the vanilla looks keep the toast as Fancy Toasts ships it)
			if (!com.jaymospowers.client.TextureLook.vanilla()) {
				swapAll(image, TOAST_SWAPS);
			}
			return;
		}
		boolean night = UiStyle.NIGHT && NIGHT_TEXTURES.contains(texture);
		if (!dark() || !(night || TEXTURES.contains(texture))) {
			return;
		}
		for (int y = 0; y < image.getHeight(); y++) {
			for (int x = 0; x < image.getWidth(); x++) {
				int pixel = image.getPixel(x, y);
				if (pixel >>> 24 != 0xFF) {
					continue;
				}
				int to = swap(SWAPS, pixel);
				if (to == 0 && night) {
					to = swap(NIGHT_SWAPS, pixel);
				}
				if (to != 0) {
					image.setPixel(x, y, to);
				}
			}
		}
	}

	/**
	 * Trash Slot's frames ({@code minecraft:trashslot/...}, made to join the inventory's left, right, top or bottom edge) and
	 * its empty-slot trash can, GUI sprites read into the atlas ({@code mixin.DarkPanelsSpriteMixin}). Andy (2026-12-17): it
	 * "looks outside of the UI theme". While the inventory is painted dark its frame takes the same swap of greys as the
	 * inventory, so it joins the edge as part of the window, and the trash can, drawn near-black for a light slot, takes
	 * the grey of vanilla's empty armour slot outlines so it shows on the dark slot. Its red "can't take it back" can is
	 * left as it is. Nothing of Trash Slot's is copied or shipped: its own pictures are recoloured as they load.
	 */
	public static void repaintSprite(Identifier sprite, NativeImage image) {
		if (!dark()) {
			return;
		}
		String name = sprite.getPath().substring(sprite.getPath().lastIndexOf('/') + 1);
		if ("jei".equals(sprite.getNamespace()) && JEI_PANELS.contains(name)) {
			// (JEI's panels, slots and tabs, beside the dark inventory: pick m1)
			swapAll(image, SWAPS);
			swapAll(image, JEI_SWAPS);
			return;
		}
		if ("trinkets".equals(sprite.getNamespace()) && name.startsWith("more_slots_indicator")) {
			swapAll(image, SWAPS);
			return;
		}
		if (!"minecraft".equals(sprite.getNamespace())) {
			return;
		}
		String path = sprite.getPath();
		boolean frame = path.startsWith("trashslot/slot_");
		if (!frame && !path.equals("container/slot/trashslot")) {
			return;
		}
		for (int y = 0; y < image.getHeight(); y++) {
			for (int x = 0; x < image.getWidth(); x++) {
				int pixel = image.getPixel(x, y);
				if (pixel >>> 24 == 0) {
					continue;
				}
				if (frame) {
					int to = pixel >>> 24 == 0xFF ? swap(SWAPS, pixel) : 0;
					if (to != 0) {
						image.setPixel(x, y, to);
					}
				} else {
					// (the can's ink, its alpha kept, in the empty armour slots' outline grey)
					image.setPixel(x, y, pixel & 0xFF000000 | TRASH_INK);
				}
			}
		}
	}

	/** Vanilla's empty-slot outline grey (its helmet, chestplate, leggings and boots outlines). */
	private static final int TRASH_INK = 0x555555;

	/** Swaps every opaque pixel of {@code image} that is one of {@code swaps}' colours. */
	private static void swapAll(NativeImage image, int[][] swaps) {
		for (int y = 0; y < image.getHeight(); y++) {
			for (int x = 0; x < image.getWidth(); x++) {
				int pixel = image.getPixel(x, y);
				if (pixel >>> 24 != 0xFF) {
					continue;
				}
				int to = swap(swaps, pixel);
				if (to != 0) {
					image.setPixel(x, y, to);
				}
			}
		}
	}

	/** What {@code pixel} becomes under {@code swaps}, or 0 when it isn't one of their greys. */
	private static int swap(int[][] swaps, int pixel) {
		for (int[] swap : swaps) {
			if ((pixel & 0xFFFFFF) == swap[0]) {
				return swap[1];
			}
		}
		return 0;
	}

	/** The colour to draw text in: vanilla's label grey turned light while a repainted screen is open, else unchanged. */
	public static int text(int color) {
		if (color != LABEL || !dark()) {
			return color;
		}
		Screen screen = Minecraft.getInstance().gui.screen();
		return screen != null && KNOWN.computeIfAbsent(screen.getClass(), DarkPanels::repainted) ? LABEL_LIGHT : color;
	}

	private static boolean repainted(Class<?> type) {
		for (Class<?> c = type; c != null && c != Screen.class; c = c.getSuperclass()) {
			if (SCREENS.contains(c.getName()) || UiStyle.NIGHT && NIGHT_SCREENS.contains(c.getName())) {
				return true;
			}
		}
		return false;
	}
}

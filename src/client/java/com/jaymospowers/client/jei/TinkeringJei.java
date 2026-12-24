package com.jaymospowers.client.jei;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.client.PowerInventoryTab;
import com.jaymospowers.client.hud.TipCard;
import com.jaymospowers.client.menu.MenuTabs;
import com.jaymospowers.client.tinkering.TableAreas;
import com.jaymospowers.tinkering.Tinkering;
import com.jaymospowers.tinkering.WeaponParts;
import java.util.ArrayList;
import java.util.List;
import mezz.jei.api.IModPlugin;
import mezz.jei.api.gui.handlers.IGuiContainerHandler;
import mezz.jei.api.registration.IGuiHandlerRegistration;
import mezz.jei.api.registration.IRecipeRegistration;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

/**
 * JEI's odds and ends for our side of Tinkers': the screens it lays its list around, and where things that aren't made at
 * a table come from. The tables', casting and smeltery pages are Jaymo's Tinkering's own; our weapon heads, kits and casts
 * are on them ({@code tinkering/recipe}). Only loaded by JEI (the {@code jei_mod_plugin} entrypoint).
 */
public final class TinkeringJei implements IModPlugin {
	@Override
	public Identifier getPluginUid() {
		return JaymosPowers.id("tinkering");
	}

	@Override
	public void registerGuiHandlers(IGuiHandlerRegistration registration) {
		// the tables' side panels, the character menu bar/side list, active top-right tip cards and inventory edge tabs:
		// JEI's item list and search bar go around them, not over them
		registration.addGenericGuiContainerHandler(AbstractContainerScreen.class, new IGuiContainerHandler<AbstractContainerScreen<?>>() {
			@Override
			public List<Rect2i> getGuiExtraAreas(AbstractContainerScreen<?> screen) {
				List<Rect2i> areas = new ArrayList<>();
				if (screen instanceof TableAreas table) {
					areas.addAll(table.extraAreas());
				}
				areas.addAll(MenuTabs.jeiExclusionAreas(screen));
				if (TipCard.busy()) {
					int w = Math.min(168, screen.width);
					areas.add(new Rect2i(screen.width - w, 0, w, 88));
				}
				if (screen instanceof InventoryScreen) {
					for (AbstractWidget widget : Screens.getWidgets(screen)) {
						if (widget instanceof PowerInventoryTab && widget.visible) {
							areas.add(new Rect2i(widget.getX(), widget.getY(), widget.getWidth(), widget.getHeight()));
						}
					}
				}
				return areas;
			}
		});
	}

	@Override
	public void registerRecipes(IRecipeRegistration registration) {
		// (0.18.55) the far worlds' routes: the field anvil, and each world's first metal
		registration.addIngredientInfo(com.jaymospowers.power.zfighter.farworld.FarWorlds.FIELD_ANVIL, Component.translatable("jei.jaymospowers.field_anvil"));
		for (com.jaymospowers.power.zfighter.farworld.FarWorld world : com.jaymospowers.power.zfighter.farworld.FarWorld.values()) {
			registration.addIngredientInfo(world.ingot(), Component.translatable("jei.jaymospowers.first_metal." + world.molten.id));
		}
		// Andy's TFC Hardrock picks: the rock-and-ore tools (ground/Panning)
		registration.addIngredientInfo(com.jaymospowers.ground.Panning.PROSPECTOR_PICK, Component.translatable("jei.jaymospowers.prospector_pick"));
		registration.addIngredientInfo(com.jaymospowers.ground.Panning.PAN, Component.translatable("jei.jaymospowers.pan"));
		registration.addIngredientInfo(com.jaymospowers.ground.Panning.SLUICE, Component.translatable("jei.jaymospowers.sluice"));
		registration.addIngredientInfo(com.jaymospowers.ground.Panning.SUPPORT_BEAM, Component.translatable("jei.jaymospowers.support_beam"));
		// scrubbing in water (core/wet/Scrubbing)
		registration.addIngredientInfo(com.jaymospowers.core.wet.Scrubbing.STRAW_WISP, Component.translatable("jei.jaymospowers.straw_wisp"));
		// Hardrock parts left out of the first patch: rough travel, rumours, rivers
		registration.addIngredientInfo(com.jaymospowers.rough.SleepingBag.SLEEPING_BAG_ITEM, Component.translatable("jei.jaymospowers.sleeping_bag"));
		registration.addIngredientInfo(com.jaymospowers.rough.Hammock.HAMMOCK_ITEM, Component.translatable("jei.jaymospowers.hammock"));
		registration.addIngredientInfo(com.jaymospowers.rough.ParagliderItem.PARAGLIDER, Component.translatable("jei.jaymospowers.paraglider"));
		registration.addIngredientInfo(com.jaymospowers.rough.HotAirBalloon.ITEM, Component.translatable("jei.jaymospowers.hot_air_balloon"));
		registration.addIngredientInfo(net.minecraft.world.item.Items.ICE, Component.translatable("jei.jaymospowers.river_ice"));
		registration.addIngredientInfo(net.minecraft.world.item.Items.EMERALD, Component.translatable("jei.jaymospowers.vein_rumour"));
		// (Andy: "They all need jei info": the rest of Hardrock patches 6 and 7, dogs that learn and washing off the smell)
		registration.addIngredientInfo(net.minecraft.world.item.Items.BONE, Component.translatable("jei.jaymospowers.dogs_learn"));
		registration.addIngredientInfo(net.minecraft.world.item.Items.WATER_BUCKET, Component.translatable("jei.jaymospowers.smell"));
		registration.addIngredientInfo(net.minecraft.world.item.Items.CAULDRON, Component.translatable("jei.jaymospowers.smell"));
		registration.addIngredientInfo(net.minecraft.world.item.Items.DIAMOND, Component.translatable("jei.jaymospowers.old_world_diamond"));
		registration.addIngredientInfo(net.minecraft.world.item.Items.NETHERITE_SCRAP, Component.translatable("jei.jaymospowers.old_world_netherite"));
		// (Havens patch 5) the kings' weapon heads: where each is taken
		for (String part : WeaponParts.KINGS) {
			WeaponParts.Kind kind = WeaponParts.KINDS.get(part);
			if (kind != null && kind.loaded()) {
				registration.addItemStackInfo(WeaponParts.heads(kind).getFirst(), Component.translatable("jei.jaymospowers.king_head." + part));
			}
		}
		// (0.20.18) the patrons' weapon heads: which champion drops each
		for (String part : WeaponParts.PATRONS) {
			WeaponParts.Kind kind = WeaponParts.KINDS.get(part);
			if (kind != null && kind.loaded()) {
				registration.addItemStackInfo(WeaponParts.heads(kind).getFirst(), Component.translatable("jei.jaymospowers.patron_head." + part));
			}
		}
		// (0.21.19) the Banes' weapon heads: taken from a Bane ended with its marks
		for (String part : WeaponParts.BANES) {
			WeaponParts.Kind kind = WeaponParts.KINDS.get(part);
			if (kind != null && kind.loaded()) {
				registration.addItemStackInfo(WeaponParts.heads(kind).getFirst(), Component.translatable("jei.jaymospowers.bane_head." + part));
			}
		}
	}
}

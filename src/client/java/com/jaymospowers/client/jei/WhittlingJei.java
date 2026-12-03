package com.jaymospowers.client.jei;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.ground.FirstTools;
import com.jaymospowers.ground.whittling.Whittling;
import java.util.ArrayList;
import java.util.List;
import mezz.jei.api.IModPlugin;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.drawable.IDrawable;
import mezz.jei.api.gui.ingredient.IRecipeSlotsView;
import mezz.jei.api.gui.widgets.IRecipeExtrasBuilder;
import mezz.jei.api.recipe.IFocusGroup;
import mezz.jei.api.recipe.category.IRecipeCategory;
import mezz.jei.api.recipe.types.IRecipeType;
import mezz.jei.api.registration.IRecipeCategoryRegistration;
import mezz.jei.api.registration.IRecipeRegistration;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * JEI's Whittling page ({@link Whittling}): a stick, with a rock or flint in the off hand, shaved down to the pick's shape
 * (drawn as the grid shows it) gives two crude lockpicks. Only loaded by JEI, and only with Kingdoms (whose pick it is).
 */
public final class WhittlingJei implements IModPlugin {
	static final IRecipeType<Recipe> WHITTLING = IRecipeType.create(JaymosPowers.MOD_ID, "whittling", Recipe.class);

	/** The page's one recipe: the carvers (rocks and flint) and what comes of it. */
	record Recipe(List<ItemStack> carvers, ItemStack made) {
	}

	@Override
	public Identifier getPluginUid() {
		return JaymosPowers.id("whittling");
	}

	@Override
	public void registerCategories(IRecipeCategoryRegistration registration) {
		registration.addRecipeCategories(new Category(registration.getJeiHelpers().getGuiHelper().createDrawableItemLike(Items.STICK)));
	}

	@Override
	public void registerRecipes(IRecipeRegistration registration) {
		ItemStack made = Whittling.result();
		if (made.isEmpty()) {
			return;
		}
		List<ItemStack> carvers = new ArrayList<>();
		carvers.add(new ItemStack(Items.FLINT));
		for (Item item : BuiltInRegistries.ITEM) {
			ItemStack stack = new ItemStack(item);
			if (FirstTools.rock(stack)) {
				carvers.add(stack);
			}
		}
		registration.addRecipes(WHITTLING, List.of(new Recipe(carvers, made)));
	}

	private static final class Category implements IRecipeCategory<Recipe> {
		private static final int SLOT = 18, CELL = 10, GRID_X = 26, ARROW_X = GRID_X + Whittling.SIDE * CELL + 6, OUT_X = ARROW_X + 30,
			WIDTH = 160, TEXT_TOP = SLOT * 2 + 3, TEXT_LINE = 10;
		private static final int WOOD = Whittling.WOOD, CUT = 0xFF8B8B8B;
		private final IDrawable icon;

		Category(IDrawable icon) {
			this.icon = icon;
		}

		@Override
		public IRecipeType<Recipe> getRecipeType() {
			return WHITTLING;
		}

		@Override
		public Component getTitle() {
			return Component.translatable("jei.jaymospowers.whittling");
		}

		@Override
		public int getWidth() {
			return WIDTH;
		}

		@Override
		public int getHeight() {
			return TEXT_TOP + notes().size() * TEXT_LINE;
		}

		@Override
		public IDrawable getIcon() {
			return icon;
		}

		@Override
		public void setRecipe(IRecipeLayoutBuilder builder, Recipe recipe, IFocusGroup focuses) {
			builder.addInputSlot(1, 1).setStandardSlotBackground().addItemStacks(List.of(new ItemStack(Items.STICK)));
			builder.addInputSlot(1, 1 + SLOT).setStandardSlotBackground().addItemStacks(recipe.carvers());
			builder.addOutputSlot(OUT_X, 7).setOutputSlotBackground().addItemStacks(List.of(recipe.made()));
		}

		@Override
		public void createRecipeExtras(IRecipeExtrasBuilder builder, Recipe recipe, IFocusGroup focuses) {
			builder.addRecipeArrow().setPosition(ARROW_X, 7);
			int y = TEXT_TOP;
			for (FormattedText line : notes()) {
				builder.addText(line, WIDTH, TEXT_LINE).setPosition(0, y).setColor(0xFF404040);
				y += TEXT_LINE;
			}
		}

		@Override
		public void draw(Recipe recipe, IRecipeSlotsView slots, GuiGraphicsExtractor graphics, double mouseX, double mouseY) {
			// the shape: wood kept, the rest shaved away
			for (int cell = 0; cell < Whittling.CELLS; cell++) {
				int x = GRID_X + cell % Whittling.SIDE * CELL, y = 1 + cell / Whittling.SIDE * CELL;
				boolean kept = Whittling.SHAPE.charAt(cell) == '#';
				graphics.fill(x, y, x + CELL - 1, y + CELL - 1, kept ? WOOD : CUT);
			}
		}

		private static List<FormattedText> notes() {
			List<FormattedText> lines = new ArrayList<>();
			for (String key : new String[] {"jei.jaymospowers.whittling.how", "jei.jaymospowers.whittling.kept"}) {
				lines.addAll(Minecraft.getInstance().font.getSplitter().splitLines(Component.translatable(key), WIDTH, Style.EMPTY));
			}
			return lines;
		}
	}
}

package slimeknights.tconstruct.tables.client.inventory;

import slimeknights.mantle.client.screen.MouseButtons;
import com.google.common.collect.Lists;
import org.joml.Matrix3x2fStack;
import com.jaymostinkering.neo.network.PacketDistributor;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import com.mojang.blaze3d.systems.RenderSystem;
import lombok.Getter;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.input.InputQuirks;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.util.ARGB;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import com.mojang.blaze3d.platform.InputConstants;
import slimeknights.mantle.client.screen.element.TextureElement;
import slimeknights.mantle.client.screen.ModuleScreen;
import slimeknights.tconstruct.TConstruct;
import slimeknights.tconstruct.common.TinkerTags;
import slimeknights.tconstruct.common.network.TinkerNetwork;
import slimeknights.tconstruct.library.client.GuiUtil;
import slimeknights.tconstruct.library.recipe.partbuilder.Pattern;
import slimeknights.tconstruct.library.tools.layout.LayoutIcon;
import slimeknights.tconstruct.library.tools.layout.LayoutSlot;
import slimeknights.tconstruct.library.tools.layout.StationSlotLayout;
import slimeknights.tconstruct.library.tools.layout.StationSlotLayoutLoader;
import slimeknights.tconstruct.library.tools.stack.LazyToolStack;
import slimeknights.tconstruct.library.tools.stack.ToolStack;
import slimeknights.tconstruct.tables.block.entity.table.TinkerStationBlockEntity;
import slimeknights.tconstruct.tables.client.inventory.widget.SlotButtonItem;
import slimeknights.tconstruct.tables.client.inventory.widget.TinkerStationButtonsWidget;
import slimeknights.tconstruct.tables.menu.TinkerStationContainerMenu;
import slimeknights.tconstruct.tables.menu.slot.TinkerStationSlot;
import slimeknights.tconstruct.tables.network.TinkerStationRenamePacket;
import slimeknights.tconstruct.tables.network.TinkerStationSelectionPacket;

import javax.annotation.Nonnull;
import java.util.List;

import static slimeknights.tconstruct.tables.block.entity.table.TinkerStationBlockEntity.INPUT_SLOT;
import static slimeknights.tconstruct.tables.block.entity.table.TinkerStationBlockEntity.TINKER_SLOT;

public class TinkerStationScreen extends ToolTableScreen<TinkerStationBlockEntity,TinkerStationContainerMenu> {
  // titles to display
  private static final Component COMPONENTS_TEXT = TConstruct.makeTranslation("gui", "tinker_station.components");
 // fallback text for crafting with no named slots
  private static final Component ASCII_ANVIL = Component.literal("\n\n")
    .append("       .\n")
    .append("     /( _________\n")
    .append("     |  >:=========`\n")
    .append("     )(  \n")
    .append("     \"\"")
    .withStyle(ChatFormatting.DARK_GRAY);

  // parameters to display the still filled slots when changing layout
  private static final int STILL_FILLED_X = 112;
  private static final int STILL_FILLED_Y = 62;
  private static final int STILL_FILLED_SPACING = 18;

  // texture
  private static final Identifier TINKER_TEXTURE = TConstruct.getResource("textures/gui/tinker.png");
  // texture elements
  private static final TextureElement ACTIVE_TEXT_FIELD = new TextureElement(TINKER_TEXTURE, 0, 232, 90, 12, 256, 256);
  private static final TextureElement ITEM_COVER = ACTIVE_TEXT_FIELD.move(176, 18, 70, 64);
  // slots
  private static final TextureElement SLOT_BACKGROUND = ACTIVE_TEXT_FIELD.move(176, 0, 18, 18);
  private static final TextureElement SLOT_BORDER = ACTIVE_TEXT_FIELD.move(194, 0, 18, 18);
  private static final TextureElement SLOT_SPACE_TOP = ACTIVE_TEXT_FIELD.move(0, 198, 18, 2);
  private static final TextureElement SLOT_SPACE_BOTTOM = ACTIVE_TEXT_FIELD.move(0, 196, 18, 2);
  // panel
  private static final TextureElement PANEL_SPACE_LEFT = ACTIVE_TEXT_FIELD.move(0, 196, 5, 4);
  private static final TextureElement PANEL_SPACE_RIGHT = ACTIVE_TEXT_FIELD.move(9, 196, 9, 4);
  private static final TextureElement LEFT_BEAM = ACTIVE_TEXT_FIELD.move(0, 202, 2, 7);
  private static final TextureElement RIGHT_BEAM = ACTIVE_TEXT_FIELD.move(131, 202, 2, 7);
  private static final TextureElement CENTER_BEAM = new TextureElement(TINKER_TEXTURE, 2, 202, 129, 7, 256, 256);
  // text boxes
  private static final TextureElement TEXT_BOX = ACTIVE_TEXT_FIELD.move(0, 244, 90, 12);

  /** Number of button columns in the UI */
  public static final int COLUMN_COUNT = 6;
  // TODO: a scrollbar for this instead would be good
  /** If we have more than this many buttons, offset the armor stand down slightly */
  private static final int OFFSET_ARMOR_STAND_AFTER = COLUMN_COUNT * 5;
  /** If we have more than this many buttons, disable the armor stand preview */
  private static final int DISABLE_ARMOR_STAND_AFTER = COLUMN_COUNT * 6;

  // configurable elements
  protected TextureElement buttonDecorationTop = SLOT_SPACE_TOP;
  protected TextureElement buttonDecorationBot = SLOT_SPACE_BOTTOM;
  protected TextureElement panelDecorationL = PANEL_SPACE_LEFT;
  protected TextureElement panelDecorationR = PANEL_SPACE_RIGHT;

  protected TextureElement leftBeam = ACTIVE_TEXT_FIELD.move(0, 0, 0, 0);
  protected TextureElement rightBeam = ACTIVE_TEXT_FIELD.move(0, 0, 0, 0);
  protected TextureElement centerBeam = CENTER_BEAM.move(0, 0, 0, 0);

  /** Gets the default layout to apply, the "repair" button */
  @Nonnull @Getter
  private final StationSlotLayout defaultLayout;
  /** Currently selected tool */
  @Nonnull @Getter
  private StationSlotLayout currentLayout;

  // components
  protected EditBox textField;
  protected TinkerStationButtonsWidget buttonsScreen;

  /** Maximum available slots */
  @Getter
  private final int maxInputs;
  /** How many of the available input slots are active */
  protected int activeInputs;


  @SuppressWarnings("deprecation")
  public TinkerStationScreen(TinkerStationContainerMenu container, Inventory playerInventory, Component title) {
    super(container, playerInventory, title);

    this.tinkerInfo.yOffset = 5;
    this.modifierInfo.yOffset = this.tinkerInfo.imageHeight + 9;

    this.imageHeight = 184;

    // determine number of inputs
    int max = 5;
    TinkerStationBlockEntity te = container.getTile();
    if (te != null) {
      max = te.getInputCount(); // TODO: not station sensitive
    }
    this.maxInputs = max;

    // large if at least 4, todo can configure?
    if (max > 3) {
      this.metal();
    } else {
      this.wood();
    }
    // apply base slot information
    if (te == null) {
      this.defaultLayout = StationSlotLayout.EMPTY;
    } else {
      this.defaultLayout = StationSlotLayoutLoader.getInstance().get(BuiltInRegistries.BLOCK.getKey(te.getBlockState().getBlock()));
    }
    this.currentLayout = this.defaultLayout;
    this.activeInputs = Math.min(defaultLayout.getInputCount(), max);
  }

  @Override
  public void init() {

    assert this.minecraft != null;

    // workaround to line up the tabs on switching even though the GUI is a tad higher
    this.topPos += 4;
    this.cornerY += 4;

    this.tinkerInfo.xOffset = 2;
    this.tinkerInfo.yOffset = this.centerBeam.height() + this.panelDecorationL.height();
    this.modifierInfo.xOffset = this.tinkerInfo.xOffset;
    this.modifierInfo.yOffset = this.tinkerInfo.yOffset + this.tinkerInfo.imageHeight + 4;

    for (ModuleScreen<?,?> module : this.modules) {
      module.topPos += 4;
    }

    int x = (this.width - this.imageWidth) / 2;
    int y = (this.height - this.imageHeight) / 2;
    textField = new EditBox(this.font, x + 80, y + 7, 82, 9, Component.empty());
    textField.setCanLoseFocus(true);
    textField.setTextColor(-1);
    textField.setTextColorUneditable(-1);
    textField.setBordered(false);
    textField.setMaxLength(50);
    textField.setResponder(this::onNameChanged);
    textField.setValue("");
    addWidget(textField);
    textField.visible = false;
    textField.setEditable(false);

    int buttonsStyle = this.maxInputs > 3 ? TinkerStationButtonsWidget.METAL_STYLE : TinkerStationButtonsWidget.WOOD_STYLE;

    List<StationSlotLayout> layouts = Lists.newArrayList();
    // repair layout
    layouts.add(this.defaultLayout);
    // tool layouts
    layouts.addAll(StationSlotLayoutLoader.getInstance().getSortedSlots().stream()
      .filter(layout -> layout.getInputSlots().size() <= this.maxInputs).toList());

    // if we have more than 5 rows of buttons, offset armor stand down a bit
    // more than 6 rows causes us to just disable it fully
    int size = layouts.size();
    int armorY = 195;
    if (size > DISABLE_ARMOR_STAND_AFTER) {
      enableArmorStandPreview = false;
    } else if (size > OFFSET_ARMOR_STAND_AFTER) {
      armorY = 210;
    }

    // init after we set the enable boolean
    super.init();
    this.buttonsScreen = new TinkerStationButtonsWidget(this, this.cornerX - TinkerStationButtonsWidget.width(COLUMN_COUNT) - 2,
      this.cornerY + this.centerBeam.height() + this.buttonDecorationTop.height(), layouts, buttonsStyle);

    this.setupArmorStandPreview(-55, armorY, 35);

    this.updateLayout();
  }

  /** Updates all slots for the current slot layout */
  public void updateLayout() {
    int stillFilled = 0;
    for (int i = 0; i <= maxInputs; i++) {
      Slot slot = this.getMenu().getSlot(i);
      LayoutSlot layoutSlot = currentLayout.getSlot(i);
      if (layoutSlot.isHidden()) {
        // put the position in the still filled line
        slot.x = STILL_FILLED_X - STILL_FILLED_SPACING * stillFilled;
        slot.y = STILL_FILLED_Y;
        stillFilled++;
        if (slot instanceof TinkerStationSlot tinkerSlot) {
          tinkerSlot.deactivate();
        }
      } else {
        slot.x = layoutSlot.getX();
        slot.y = layoutSlot.getY();
        if (slot instanceof TinkerStationSlot tinkerSlot) {
          tinkerSlot.activate(layoutSlot);
        }
      }
    }

    this.updateDisplay();
  }

  @Override
  public void updateDisplay() {
    if (this.tile == null) {
      return;
    }

    // fetch the tool version of the result for the screen
    LazyToolStack lazyResult = tile.getResult();

    // if we have a message, display instead of refreshing the tool
    Component currentError = tile.getCurrentError();
    if (currentError != null) {
      error(currentError);
      return;
    }

    // only get to rename new tool in the station
    // anvil can rename on any tool change
    if (lazyResult == null || (tile.getInputCount() <= 4 && this.getMenu().getSlot(TINKER_SLOT).hasItem())) {
      textField.setEditable(false);
      textField.setValue("");
      textField.visible = false;
    } else if (!textField.visible) {
      textField.setEditable(true);
      textField.setValue("");
      textField.visible = true;
    } else {
      // ensure the text matches
      textField.setValue(tile.getItemName());
    }

    // if there is no result, use the input
    if (lazyResult == null) {
      lazyResult = tile.getTool();
    }
    updateArmorStandPreview(lazyResult.getStack());

    // if the contained stack is modifiable, display some information
    if (lazyResult.hasTag(TinkerTags.Items.MODIFIABLE)) {
      ToolStack tool = lazyResult.getTool();
      updateToolPanel(lazyResult);
      updateModifierPanel(tool);
    }
    // tool build info
    else {
      this.tinkerInfo.setCaption(this.currentLayout.getDisplayName());
      this.tinkerInfo.setText(this.currentLayout.getDescription());

      // for each named slot, color the slot if the slot is filled
      // typically all input slots should be named, or none of them
      MutableComponent fullText = Component.literal("");
      boolean hasComponents = false;
      for (int i = 0; i <= activeInputs; i++) {
        LayoutSlot layout = currentLayout.getSlot(i);
        String key = layout.getTranslationKey();
        if (!layout.isHidden() && !key.isEmpty()) {
          hasComponents = true;
          MutableComponent textComponent = Component.literal(" * ");
          ItemStack slotStack = this.getMenu().getSlot(i).getItem();
          if (!layout.isValid(slotStack)) {
            textComponent.withStyle(ChatFormatting.RED);
          }
          textComponent.append(Component.translatable(key)).append("\n");
          fullText.append(textComponent);
        }
      }
      // if we found any components, set the text, use the anvil if no components
      if (hasComponents) {
        this.modifierInfo.setCaption(COMPONENTS_TEXT);
        this.modifierInfo.setText(fullText);
      } else {
        this.modifierInfo.setCaption(Component.empty());
        this.modifierInfo.setText(ASCII_ANVIL);
      }
    }
  }

  @Override
  protected void drawContainerName(GuiGraphicsExtractor graphics) {
    GuiUtil.text(graphics, this.font, this.getTitle(), 8, 8, 4210752, false);
  }

  public static void renderIcon(GuiGraphicsExtractor graphics, LayoutIcon icon, int x, int y) {
    Pattern pattern = icon.getValue(Pattern.class);
    if (pattern != null) {
      // draw pattern sprite
      GuiUtil.renderPattern(graphics, pattern, x, y);
      return;
    }

    ItemStack stack = icon.getValue(ItemStack.class);
    if (stack != null) {
      graphics.item(stack, x, y);
    }
  }

  @Override
  protected void renderBg(GuiGraphicsExtractor graphics, float partialTicks, int mouseX, int mouseY) {
    this.drawBackground(graphics, TINKER_TEXTURE);

    int x = 0;
    int y = 0;

    // draw the item background
    final float scale = 3.7f;
    final float xOff = 12.5f;
    final float yOff = 22f;

    // render the background icon
    Matrix3x2fStack renderPose = graphics.pose();
    renderPose.pushMatrix();
    renderPose.translate(xOff, yOff);
    renderPose.scale(scale, scale);
    renderIcon(graphics, currentLayout.getIcon(), (int) (this.cornerX / scale), (int) (this.cornerY / scale));
    renderPose.popMatrix();

    // rebind gui texture since itemstack drawing sets it to something else
    //RenderSystem.enableAlphaTest();
    //RenderHelper.turnOff();
    ITEM_COVER.draw(graphics, this.cornerX + 7, this.cornerY + 18, 0, ARGB.white(0.82f));

    // slot backgrounds, are transparent
    if (!this.currentLayout.getToolSlot().isHidden()) {
      Slot slot = this.getMenu().getSlot(TINKER_SLOT);
      SLOT_BACKGROUND.draw(graphics, x + this.cornerX + slot.x - 1, y + this.cornerY + slot.y - 1, 0, ARGB.white(0.28f));
    }
    for (int i = 0; i < this.activeInputs; i++) {
      Slot slot = this.getMenu().getSlot(i + INPUT_SLOT);
      SLOT_BACKGROUND.draw(graphics, x + this.cornerX + slot.x - 1, y + this.cornerY + slot.y - 1, 0, ARGB.white(0.28f));
    }

    // slot borders, are opaque
    for (int i = 0; i <= maxInputs; i++) {
      Slot slot = this.getMenu().getSlot(i);
      if ((slot instanceof TinkerStationSlot tinkerSlot && (!tinkerSlot.isDormant() || slot.hasItem()))) {
        SLOT_BORDER.draw(graphics, x + this.cornerX + slot.x - 1, y + this.cornerY + slot.y - 1);
      }
    }

    // sidebar beams
    x = this.buttonsScreen.getLeftPos() - this.leftBeam.width();
    y = this.cornerY;
    // draw the beams at the top
    this.leftBeam.draw(graphics, x, y);
    x += this.leftBeam.width();
    this.centerBeam.drawScaledRight(graphics, x, y, 0, this.buttonsScreen.getImageWidth());
    x += this.buttonsScreen.getImageWidth();
    this.rightBeam.draw(graphics, x, y);

    x = tinkerInfo.leftPos - this.leftBeam.width();
    this.leftBeam.draw(graphics, x, y);
    x += this.leftBeam.width();
    this.centerBeam.drawScaledRight(graphics, x, y, 0, this.tinkerInfo.imageWidth);
    x += this.tinkerInfo.imageWidth;
    this.rightBeam.draw(graphics, x, y);

    // draw the decoration for the buttons
    for (SlotButtonItem button : this.buttonsScreen.getButtons()) {
      this.buttonDecorationTop.draw(graphics, button.getX(), button.getY() - this.buttonDecorationTop.height());
      // don't draw the bottom for the buttons in the last row
      if (button.buttonId < this.buttonsScreen.getButtons().size() - COLUMN_COUNT) {
        this.buttonDecorationBot.draw(graphics, button.getX(), button.getY() + button.getHeight());
      }
    }

    // draw the decorations for the panels
    this.panelDecorationL.draw(graphics, this.tinkerInfo.leftPos + 5, this.tinkerInfo.topPos - this.panelDecorationL.height());
    this.panelDecorationR.draw(graphics, this.tinkerInfo.guiRight() - 5 - this.panelDecorationR.width(), this.tinkerInfo.topPos - this.panelDecorationR.height());
    this.panelDecorationL.draw(graphics, this.modifierInfo.leftPos + 5, this.modifierInfo.topPos - this.panelDecorationL.height());
    this.panelDecorationR.draw(graphics, this.modifierInfo.guiRight() - 5 - this.panelDecorationR.width(), this.modifierInfo.topPos - this.panelDecorationR.height());

    // render slot background icons
    for (int i = 0; i <= maxInputs; i++) {
      Slot slot = this.getMenu().getSlot(i);
      if (!slot.hasItem()) {
        Pattern icon = currentLayout.getSlot(i).getIcon();
        if (icon != null) {
          GuiUtil.renderPattern(graphics, icon, this.cornerX + slot.x, this.cornerY + slot.y);
        }
      }
    }

    super.renderBg(graphics, partialTicks, mouseX, mouseY);

    this.buttonsScreen.extractRenderState(graphics, mouseX, mouseY, partialTicks);

    // text field
    if (textField != null && textField.visible) {
      TEXT_BOX.draw(graphics, this.cornerX + 79, this.cornerY + 5);
      this.textField.extractRenderState(graphics, mouseX, mouseY, partialTicks);
    }

    renderArmorStand(graphics);
  }



  @Override
  public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
    double mouseX = event.x();
    double mouseY = event.y();
    int mouseButton = MouseButtons.of(event);
    if (this.tinkerInfo.handleMouseClicked(mouseX, mouseY, mouseButton)) {
      return false;
    }

    if (this.modifierInfo.handleMouseClicked(mouseX, mouseY, mouseButton)) {
      return false;
    }
    
    if(this.buttonsScreen.handleMouseClicked(mouseX, mouseY, mouseButton)) {
      return false;
    }

    return super.mouseClicked(event, doubleClick);
  }

  @Override
  public boolean mouseDragged(MouseButtonEvent event, double dragX, double dragY) {
    double mouseX = event.x();
    double mouseY = event.y();
    int clickedMouseButton = MouseButtons.of(event);
    double timeSinceLastClick = dragX;
    double unkowwn = dragY;
    if (this.tinkerInfo.handleMouseClickMove(mouseX, mouseY, clickedMouseButton, timeSinceLastClick)) {
      return false;
    }

    if (this.modifierInfo.handleMouseClickMove(mouseX, mouseY, clickedMouseButton, timeSinceLastClick)) {
      return false;
    }

    return super.mouseDragged(event, dragX, dragY);
  }

  @Override
  public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double delta) {
    if (this.tinkerInfo.handleMouseScrolled(mouseX, mouseY, scrollX, delta)) {
      return false;
    }

    if (this.modifierInfo.handleMouseScrolled(mouseX, mouseY, scrollX, delta)) {
      return false;
    }

    return super.mouseScrolled(mouseX, mouseY, scrollX, delta);
  }

  @Override
  public boolean mouseReleased(MouseButtonEvent event) {
    double mouseX = event.x();
    double mouseY = event.y();
    int state = MouseButtons.of(event);
    if (this.tinkerInfo.handleMouseReleased(mouseX, mouseY, state)) {
      return false;
    }

    if (this.modifierInfo.handleMouseReleased(mouseX, mouseY, state)) {
      return false;
    }

    if (this.buttonsScreen.handleMouseReleased(mouseX, mouseY, state)) {
      return false;
    }

    return super.mouseReleased(event);
  }

  /** Returns true if a key changed that requires a display update */
  static boolean needsDisplayUpdate(int keyCode) {
    if (keyCode == InputConstants.KEY_LSHIFT || keyCode == InputConstants.KEY_RSHIFT) {
      return true;
    }
    if (InputQuirks.REPLACE_CTRL_KEY_WITH_CMD_KEY) {
      return keyCode == InputConstants.KEY_LGUI || keyCode == InputConstants.KEY_RGUI;
    }
    return keyCode == InputConstants.KEY_LCONTROL || keyCode == InputConstants.KEY_RCONTROL;
  }

  @Override
  public boolean keyPressed(KeyEvent event) {
    int keyCode = event.key();
    int scanCode = event.keycode();
    int modifiers = event.modifiers();
    if (keyCode == InputConstants.KEY_ESCAPE) {
      this.onClose();
      return true;
    }
    if (needsDisplayUpdate(keyCode)) {
      updateDisplay();
    }
    if (textField.canConsumeInput()) {
      textField.keyPressed(event);
      return true;
    }
    return super.keyPressed(event);
  }

  @Override
  public boolean keyReleased(KeyEvent event) {
    int keyCode = event.key();
    int scanCode = event.keycode();
    int modifiers = event.modifiers();
    if (needsDisplayUpdate(keyCode)) {
      updateDisplay();
    }
    return super.keyReleased(event);
  }

  @Override
  protected void extractSlot(GuiGraphicsExtractor graphics, Slot slotIn, int mouseX, int mouseY) {
    // don't draw dormant slots with no item
    if (slotIn instanceof TinkerStationSlot && ((TinkerStationSlot) slotIn).isDormant() && !slotIn.hasItem()) {
      return;
    }
    super.extractSlot(graphics, slotIn, mouseX, mouseY);
  }

  @Override
  public boolean isHovering(Slot slotIn, double mouseX, double mouseY) {
    if (slotIn instanceof TinkerStationSlot && ((TinkerStationSlot) slotIn).isDormant() && !slotIn.hasItem()) {
      return false;
    }
    return super.isHovering(slotIn, mouseX, mouseY);
  }

  protected void wood() {
    this.tinkerInfo.wood();
    this.modifierInfo.wood();

    this.buttonDecorationTop = SLOT_SPACE_TOP.shift(SLOT_SPACE_TOP.width(), 0);
    this.buttonDecorationBot = SLOT_SPACE_BOTTOM.shift(SLOT_SPACE_BOTTOM.width(), 0);
    this.panelDecorationL = PANEL_SPACE_LEFT.shift(18, 0);
    this.panelDecorationR = PANEL_SPACE_RIGHT.shift(18, 0);

    this.leftBeam = LEFT_BEAM;
    this.rightBeam = RIGHT_BEAM;
    this.centerBeam = CENTER_BEAM;
  }

  protected void metal() {
    this.tinkerInfo.metal();
    this.modifierInfo.metal();

    this.buttonDecorationTop = SLOT_SPACE_TOP.shift(SLOT_SPACE_TOP.width() * 2, 0);
    this.buttonDecorationBot = SLOT_SPACE_BOTTOM.shift(SLOT_SPACE_BOTTOM.width() * 2, 0);
    this.panelDecorationL = PANEL_SPACE_LEFT.shift(18 * 2, 0);
    this.panelDecorationR = PANEL_SPACE_RIGHT.shift(18 * 2, 0);

    this.leftBeam = LEFT_BEAM.shift(0, LEFT_BEAM.height());
    this.rightBeam = RIGHT_BEAM.shift(0, RIGHT_BEAM.height());
    this.centerBeam = CENTER_BEAM.shift(0, CENTER_BEAM.height());
  }

  @Override
  public void error(Component message) {
    this.tinkerInfo.setCaption(COMPONENT_ERROR);
    this.tinkerInfo.setText(message);
    this.modifierInfo.setCaption(Component.empty());
    this.modifierInfo.setText(Component.empty());
  }

  @Override
  public void warning(Component message) {
    this.tinkerInfo.setCaption(COMPONENT_WARNING);
    this.tinkerInfo.setText(message);
    this.modifierInfo.setCaption(Component.empty());
    this.modifierInfo.setText(Component.empty());
  }

  /**
   * Called when a tool button is pressed
   * @param layout      Data of the slot selected
   */
  public void onToolSelection(StationSlotLayout layout) {
    this.activeInputs = Math.min(layout.getInputCount(), maxInputs);
    this.currentLayout = layout;
    this.updateLayout();

    // update the active slots and filter in the container
    // this.container.setToolSelection(layout); TODO: needed?
    PacketDistributor.sendToServer(new TinkerStationSelectionPacket(layout.getName()));
  }

  @Override
  public List<Rect2i> getModuleAreas() {
    List<Rect2i> list = super.getModuleAreas();
    list.add(this.buttonsScreen.getArea());
    return list;
  }

  @Override
  protected boolean hasClickedOutside(double mouseX, double mouseY, int guiLeft, int guiTop) {
    return super.hasClickedOutside(mouseX, mouseY, guiLeft, guiTop)
      && !this.buttonsScreen.isMouseOver(mouseX, mouseY);
  }


  /* Text field stuff */

  private void onNameChanged(String name) {
    if (tile != null) {
      this.tile.setItemName(name);
      PacketDistributor.sendToServer(new TinkerStationRenamePacket(name));
    }
  }

  @Override
  public void resize(int pWidth, int pHeight) {
    String s = this.textField.getValue();
    super.resize(pWidth, pHeight);
    this.textField.setValue(s);
  }

  @Override
  public void removed() {
    super.removed();
    assert this.minecraft != null;
  }

  @Override
  public void onClose() {
    super.onClose();

    assert this.minecraft != null;
  }
}

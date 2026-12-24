package slimeknights.tconstruct.tools.client;

import com.mojang.blaze3d.vertex.PoseStack;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelExtractionContext;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.BlockBreakingRenderState;
import net.minecraft.client.renderer.state.level.BlockOutlineRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.util.ARGB;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.HitResult.Type;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import slimeknights.tconstruct.common.TinkerTags;
import slimeknights.tconstruct.library.tools.definition.module.mining.IsEffectiveToolHook;
import slimeknights.tconstruct.library.tools.definition.module.aoe.AreaOfEffectIterator.AOEMatchType;
import slimeknights.tconstruct.library.tools.helper.ToolHarvestLogic;
import slimeknights.tconstruct.library.tools.definition.module.ToolHooks;
import slimeknights.tconstruct.library.tools.stack.ToolStack;
import slimeknights.tconstruct.library.utils.BlockSideHitListener;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * Shows which extra blocks a wide tool will take: an outline on each while aiming, and the cracks spreading over all
 * of them while breaking. The level is read while the frame's state is gathered, and the outlines drawn from what was
 * kept.
 */
public class ToolRenderEvents {
  private ToolRenderEvents() {}

  /** Maximum number of blocks from the iterator to render */
  private static final int MAX_BLOCKS = 60;

  /** Outline of one extra block */
  private record Outline(BlockPos pos, VoxelShape shape) {}

  /** Outlines gathered for this frame */
  private static final List<Outline> OUTLINES = new ArrayList<>();
  /** Block the outlines were gathered around */
  @Nullable
  private static BlockPos outlineOrigin = null;

  /** Runs the client start-up of the wide tool overlays */
  public static void init() {
    LevelRenderEvents.AFTER_BLOCK_OUTLINE_EXTRACTION.register(ToolRenderEvents::extractBlockHighlights);
    LevelRenderEvents.BEFORE_BLOCK_OUTLINE.register(ToolRenderEvents::renderBlockHighlights);
    LevelRenderEvents.END_EXTRACTION.register(ToolRenderEvents::extractBlockDamageProgress);
  }

  /** Finds the extra blocks to outline around the block being aimed at */
  private static void extractBlockHighlights(LevelExtractionContext context, @Nullable HitResult hit) {
    OUTLINES.clear();
    outlineOrigin = null;
    Level world = context.level();
    Player player = Minecraft.getInstance().player;
    if (world == null || player == null) {
      return;
    }
    // must have the right tags
    ItemStack stack = player.getMainHandItem();
    if (stack.isEmpty() || !stack.is(TinkerTags.Items.MODIFIABLE)) {
      return;
    }
    // must be targeting a block
    if (!(hit instanceof BlockHitResult blockTrace) || hit.getType() != Type.BLOCK) {
      return;
    }
    // must not be broken, must be right interface
    ToolStack tool = ToolStack.from(stack);
    if (tool.isBroken()) {
      return;
    }
    BlockPos origin = blockTrace.getBlockPos();
    BlockState state = world.getBlockState(origin);
    AOEMatchType matchType = AOEMatchType.BREAKING;
    // if we have any modifier that has an AOE interaction, make our match type more liberal
    if (tool.getModifiers().has(TinkerTags.Modifiers.AOE_INTERACTION)) {
      matchType = AOEMatchType.DISPLAY;
    } else if (!IsEffectiveToolHook.isEffective(tool, state)) {
      return;
    }
    UseOnContext useContext = new UseOnContext(world, player, InteractionHand.MAIN_HAND, stack, blockTrace);
    Iterator<BlockPos> extraBlocks = tool.getHook(ToolHooks.AOE_ITERATOR).getBlocks(tool, useContext, state, matchType).iterator();
    if (!extraBlocks.hasNext()) {
      return;
    }
    CollisionContext collision = CollisionContext.of(context.camera().entity());
    int rendered = 0;
    do {
      BlockPos pos = extraBlocks.next();
      if (world.getWorldBorder().isWithinBounds(pos)) {
        BlockState extra = world.getBlockState(pos);
        if (!extra.isAir()) {
          rendered++;
          OUTLINES.add(new Outline(pos.immutable(), extra.getShape(world, pos, collision)));
        }
      }
    } while (rendered < MAX_BLOCKS && extraBlocks.hasNext());
    outlineOrigin = origin.immutable();
  }

  /**
   * Draws the outlines on the extra blocks, the same way the game draws the one on the aimed block
   * @return  True always, so the game draws its own outline too
   */
  private static boolean renderBlockHighlights(LevelRenderContext context, BlockOutlineRenderState state) {
    if (OUTLINES.isEmpty() || !state.pos().equals(outlineOrigin)) {
      return true;
    }
    PoseStack matrices = context.poseStack();
    SubmitNodeCollector collector = context.submitNodeCollector();
    Vec3 camera = context.levelState().cameraRenderState.pos;
    boolean highContrast = state.highContrast();
    int color = highContrast ? 0xFF57FFE1 : ARGB.black(102);
    RenderType type;
    if (highContrast) {
      type = RenderTypes.linesDepthBias();
    } else if (context.gameRenderer().useImprovedTransparency()) {
      type = RenderTypes.linesTranslucentNoDepthWrite();
    } else {
      type = RenderTypes.linesTranslucent();
    }
    float width = context.gameRenderer().gameRenderState().windowRenderState.appropriateLineWidth;
    for (Outline outline : OUTLINES) {
      BlockPos pos = outline.pos;
      matrices.pushPose();
      matrices.translate(pos.getX() - camera.x, pos.getY() - camera.y, pos.getZ() - camera.z);
      if (highContrast) {
        collector.submitShapeOutline(matrices, outline.shape, RenderTypes.secondaryBlockOutline(), 0xFF000000, 7.0F, state.isTranslucent());
      }
      collector.submitShapeOutline(matrices, outline.shape, type, color, width, state.isTranslucent());
      matrices.popPose();
    }
    return true;
  }

  /** Spreads the cracks of the block being broken over the extra blocks */
  private static void extractBlockDamageProgress(LevelExtractionContext context) {
    // validate required variables are set
    Minecraft minecraft = Minecraft.getInstance();
    MultiPlayerGameMode controller = minecraft.gameMode;
    if (controller == null || !controller.isDestroying()) {
      return;
    }
    int progress = controller.getDestroyStage();
    if (progress < 0) {
      return;
    }
    Level world = context.level();
    Player player = minecraft.player;
    if (world == null || player == null || minecraft.getCameraEntity() == null) {
      return;
    }
    // must have the right tags
    ItemStack stack = player.getMainHandItem();
    if (stack.isEmpty() || !stack.is(TinkerTags.Items.HARVEST)) {
      return;
    }
    // must be targeting a block
    HitResult result = minecraft.hitResult;
    if (!(result instanceof BlockHitResult blockTrace) || result.getType() != Type.BLOCK) {
      return;
    }
    // must not be broken, must be right interface
    ToolStack tool = ToolStack.from(stack);
    if (tool.isBroken()) {
      return;
    }
    // determine extra blocks to highlight
    BlockPos target = blockTrace.getBlockPos();
    BlockState state = world.getBlockState(target);
    // the tool definition must be effective
    if (!IsEffectiveToolHook.isEffective(tool, state)) {
      return;
    }
    UseOnContext useContext = new UseOnContext(world, player, InteractionHand.MAIN_HAND, stack, blockTrace.withDirection(BlockSideHitListener.getSideHit(player)));
    Iterator<BlockPos> extraBlocks = tool.getHook(ToolHooks.AOE_ITERATOR).getBlocks(tool, useContext, state, AOEMatchType.BREAKING).iterator();
    List<BlockBreakingRenderState> breaking = context.levelState().blockBreakingRenderStates;
    int rendered = 0;
    while (rendered < MAX_BLOCKS && extraBlocks.hasNext()) {
      BlockPos pos = extraBlocks.next().immutable();
      breaking.add(new BlockBreakingRenderState(pos, world.getBlockState(pos), progress));
      rendered++;
    }
  }
}

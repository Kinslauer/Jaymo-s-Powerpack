package com.jaymoskitchen.client.interact;

import com.jaymoskitchen.JaymosKitchen;
import com.jaymoskitchen.client.hud.HudStyle;
import com.jaymoskitchen.corpse.CorpseEntity;
import com.jaymoskitchen.interact.Interact;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Supplier;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.util.Mth;
import net.minecraft.world.Container;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/**
 * The interact key's client side ({@link Interact}): Andy's picks (2026-12-13). X by default, rebindable in Controls. As you
 * walk up, the nearest usable thing in front of you within reach ({@link #CONE_DEGREES} either side of where you look, in
 * plain sight) is the key's, outlined in gold; with the crosshair on something usable, that one is the key's instead. The
 * prompt ("X: Open") is the first line of Jaymo's Powers' list right of the crosshair (it reads {@link #PROMPT}); without
 * Powers (Vanilla+) this draws the list itself, with what right-click does to a body. A loot chest nobody opened is asked
 * about once ({@link Interact.Peek}) and says "Search".
 */
public final class InteractKey {
	// ===== the knobs ================================================================================================
	/** How far either side of where you look something may be and still be picked as you walk up. */
	static final double CONE_DEGREES = 35.0;
	/** Ticks between looks for the nearest thing (the crosshair's own target is read every tick). */
	static final int LOOK_EVERY = 2;
	/** Ticks the same target must hold before its prompt shows (a glance past it shows nothing). */
	static final int SETTLE_TICKS = 3;
	/** The outline's gold (ARGB) and how much wider than vanilla's block outline it is drawn. */
	static final int OUTLINE = 0xFFFFC83A;
	static final float OUTLINE_WIDTH = 1.6F;
	/** The list's line height, padding and gap right of the crosshair (Vanilla+ only). */
	static final int LINE = 10, PAD = 3, OFFSET = 14;
	// ================================================================================================================

	public static final String KEY_NAME = "key.jaymoskitchen.interact";
	/** Where Jaymo's Powers reads the prompt: a {@code Supplier<Object[]>} of {label, entity or null, aimed}, or null. */
	public static final String PROMPT = "jaymoskitchen:interact_prompt";
	private static final KeyMapping.Category CATEGORY = KeyMapping.Category.register(JaymosKitchen.id("interact"));
	private static final double CONE_COS = Math.cos(Math.toRadians(CONE_DEGREES));

	/** What the key works now. */
	record Target(@Nullable Entity entity, BlockPos pos, Direction face, Vec3 at, String label, boolean aimed) {
		boolean same(@Nullable Target other) {
			return other != null && other.label.equals(label) && (entity != null ? other.entity == entity : other.entity == null && other.pos.equals(pos));
		}
	}

	private static KeyMapping key;
	private static @Nullable Target target, near, shown;
	private static int ticks, steady;
	/** Containers already asked about. */
	private static final Set<BlockPos> PEEKED = new HashSet<>();

	private InteractKey() {
	}

	public static void register() {
		key = KeyMappingHelper.registerKeyMapping(new KeyMapping(KEY_NAME, InputConstants.KEY_X, CATEGORY));
		ClientTickEvents.END_CLIENT_TICK.register(InteractKey::tick);
		ClientPlayNetworking.registerGlobalReceiver(Interact.Sealed.TYPE, (payload, context) -> Interact.SEALED.put(payload.pos(), payload.sealed()));
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
			Interact.SEALED.clear();
			PEEKED.clear();
			target = near = shown = null;
		});
		LevelRenderEvents.COLLECT_SUBMITS.register(InteractKey::outline);
		Supplier<Object[]> prompt = () -> shown == null ? null : new Object[] {shown.label, shown.entity, shown.aimed};
		FabricLoader.getInstance().getObjectShare().put(PROMPT, prompt);
		if (!FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			HudElementRegistry.attachElementAfter(VanillaHudElements.CROSSHAIR, JaymosKitchen.id("interact_prompt"), InteractKey::draw);
		}
	}

	/** The key's bound name, for a prompt line ("X"). */
	public static Component keyName() {
		return key == null ? Component.literal("?") : key.getTranslatedKeyMessage();
	}

	private static void tick(Minecraft minecraft) {
		ticks++;
		LocalPlayer player = minecraft.player;
		boolean pressed = false;
		while (key.consumeClick()) {
			pressed = true;
		}
		if (player == null || minecraft.level == null || minecraft.gui.screen() != null || !player.isAlive() || player.isSpectator()
			|| CorpseEntity.carriedBy(player) != null || CorpseEntity.draggedBy(player) != null) {
			target = near = shown = null;
			steady = 0;
			return;
		}
		Target aimed = aimed(minecraft, player);
		// (Andy, 2026-12-13: "Yes add a guard there") the key bound to right-click, as Use is: only what's aimed at, never the
		// walk-up pick, and only what right-click doesn't already do ({@link #ON_USE})
		boolean onUse = key.same(minecraft.options.keyUse);
		if (onUse) {
			near = null;
		} else if (aimed == null && ticks % LOOK_EVERY == 0) {
			near = nearest(minecraft.level, player);
		} else if (aimed != null) {
			near = null;
		}
		Target now = aimed != null ? aimed : near;
		steady = now != null && now.same(target) ? steady + 1 : 0;
		target = now;
		shown = steady >= SETTLE_TICKS ? target : null;
		if (pressed && target != null && (!onUse || onUseDoes(target)) && ClientPlayNetworking.canSend(Interact.Use.TYPE)) {
			ClientPlayNetworking.send(new Interact.Use(target.entity == null ? -1 : target.entity.getId(), target.pos, target.face, target.at,
				player.isShiftKeyDown(), onUse ? target.label : ""));
		}
	}

	/**
	 * With the key on right-click, what it still does: lighting and snuffing, and picking up an item or a lantern; right-click
	 * itself opens, uses, rides and trades, and on a body its tap is the drag, so the key leaves those alone. The server
	 * also checks the prompt is still the one shown, so a candle right-click snuffed isn't lit again.
	 */
	static final java.util.Set<String> ON_USE = java.util.Set.of(Interact.PREFIX + "light", Interact.PREFIX + "snuff", Interact.PREFIX + "pick_up");

	private static boolean onUseDoes(Target target) {
		return ON_USE.contains(target.label) && (target.entity == null || target.entity instanceof net.minecraft.world.entity.item.ItemEntity);
	}

	/** The crosshair's own target, if the key does something to it. */
	private static @Nullable Target aimed(Minecraft minecraft, LocalPlayer player) {
		HitResult hit = minecraft.hitResult;
		if (hit instanceof EntityHitResult on) {
			String label = Interact.label(player, on.getEntity());
			return label == null ? null : new Target(on.getEntity(), on.getEntity().blockPosition(), Direction.UP, on.getLocation(), label, true);
		}
		if (hit instanceof BlockHitResult block && block.getType() == HitResult.Type.BLOCK) {
			BlockPos pos = block.getBlockPos();
			String label = blockLabel(player.level(), player, pos);
			return label == null ? null : new Target(null, pos, block.getDirection(), block.getLocation(), label, true);
		}
		return null;
	}

	/** The nearest thing in front within reach, in plain sight, that the key does something to. */
	private static @Nullable Target nearest(ClientLevel level, LocalPlayer player) {
		Vec3 eye = player.getEyePosition();
		Vec3 look = player.getViewVector(1.0F);
		Target best = null;
		double bestScore = Double.MAX_VALUE;
		double entityReach = player.entityInteractionRange();
		for (Entity entity : level.getEntities(player, player.getBoundingBox().inflate(entityReach), e -> !e.isSpectator())) {
			if (!player.isWithinEntityInteractionRange(entity, 0.0)) {
				continue;
			}
			Vec3 centre = entity.getBoundingBox().getCenter();
			double score = score(eye, look, centre);
			if (score >= bestScore || !inSight(level, player, eye, centre, null)) {
				continue;
			}
			String label = Interact.label(player, entity);
			if (label != null) {
				best = new Target(entity, entity.blockPosition(), Direction.UP, centre, label, false);
				bestScore = score;
			}
		}
		int reach = Mth.ceil(player.blockInteractionRange());
		BlockPos at = BlockPos.containing(eye);
		for (BlockPos pos : BlockPos.betweenClosed(at.offset(-reach, -reach, -reach), at.offset(reach, reach, reach))) {
			BlockState state = level.getBlockState(pos);
			if (state.isAir() || !player.isWithinBlockInteractionRange(pos, 0.0)) {
				continue;
			}
			VoxelShape shape = state.getShape(level, pos);
			Vec3 centre = shape.isEmpty() ? Vec3.atCenterOf(pos) : shape.bounds().getCenter().add(pos.getX(), pos.getY(), pos.getZ());
			double score = score(eye, look, centre);
			if (score >= bestScore) {
				continue;
			}
			String label = blockLabel(level, player, pos);
			if (label == null || !inSight(level, player, eye, centre, pos)) {
				continue;
			}
			Vec3 to = eye.subtract(centre);
			best = new Target(null, pos.immutable(), Direction.getApproximateNearest(to.x, to.y, to.z), centre, label, false);
			bestScore = score;
		}
		return best;
	}

	/** Lower is better: how far off where you look, then how far away; past the cone, never. */
	private static double score(Vec3 eye, Vec3 look, Vec3 centre) {
		Vec3 to = centre.subtract(eye);
		double distance = to.length();
		if (distance < 1.0E-4) {
			return 0.0;
		}
		double cos = to.dot(look) / distance;
		return cos < CONE_COS ? Double.MAX_VALUE : 1.0 - cos + distance * 0.02;
	}

	/** Nothing solid between the eye and it ({@code pos}: the block itself may be what's met). */
	private static boolean inSight(ClientLevel level, LocalPlayer player, Vec3 eye, Vec3 centre, @Nullable BlockPos pos) {
		BlockHitResult hit = level.clip(new ClipContext(eye, centre, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, player));
		return hit.getType() == HitResult.Type.MISS || pos != null && hit.getBlockPos().equals(pos);
	}

	/** The block's prompt, asking the server once whether a container is sealed loot. */
	private static @Nullable String blockLabel(net.minecraft.world.level.Level level, LocalPlayer player, BlockPos pos) {
		BlockState state = level.getBlockState(pos);
		BlockEntity entity = level.getBlockEntity(pos);
		Boolean sealed = null;
		if (entity instanceof Container) {
			sealed = Interact.SEALED.get(pos);
			if (sealed == null && PEEKED.add(pos.immutable()) && ClientPlayNetworking.canSend(Interact.Peek.TYPE)) {
				ClientPlayNetworking.send(new Interact.Peek(pos.immutable()));
			}
		}
		return Interact.label(player, level, pos, state, Boolean.TRUE.equals(sealed));
	}

	/** Forgets what the server said about a container once it's been opened (the screen closing asks again). */
	public static void opened(BlockPos pos) {
		Interact.SEALED.remove(pos);
		PEEKED.remove(pos);
	}

	// ---- the outline -------------------------------------------------------------------------------------------------

	private static void outline(LevelRenderContext context) {
		Target now = shown;
		Minecraft minecraft = Minecraft.getInstance();
		if (now == null || now.aimed || minecraft.level == null) {
			return;
		}
		AABB box;
		if (now.entity != null) {
			float partial = minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(false);
			Vec3 moved = now.entity.getPosition(partial).subtract(now.entity.position());
			box = now.entity.getBoundingBox().move(moved).inflate(0.05);
		} else {
			VoxelShape shape = minecraft.level.getBlockState(now.pos).getShape(minecraft.level, now.pos);
			box = (shape.isEmpty() ? new AABB(0, 0, 0, 1, 1, 1) : shape.bounds()).move(now.pos).inflate(0.004);
		}
		Vec3 camera = context.levelState().cameraRenderState.pos;
		AABB rel = box.move(camera.scale(-1.0));
		float width = minecraft.gameRenderer.gameRenderState().windowRenderState.appropriateLineWidth * OUTLINE_WIDTH;
		PoseStack poseStack = context.poseStack();
		context.submitNodeCollector().submitCustomGeometry(poseStack, RenderTypes.lines(), (pose, buffer) -> {
			double x0 = rel.minX, y0 = rel.minY, z0 = rel.minZ, x1 = rel.maxX, y1 = rel.maxY, z1 = rel.maxZ;
			edge(buffer, pose, x0, y0, z0, x1, y0, z0, width);
			edge(buffer, pose, x0, y0, z1, x1, y0, z1, width);
			edge(buffer, pose, x0, y1, z0, x1, y1, z0, width);
			edge(buffer, pose, x0, y1, z1, x1, y1, z1, width);
			edge(buffer, pose, x0, y0, z0, x0, y1, z0, width);
			edge(buffer, pose, x1, y0, z0, x1, y1, z0, width);
			edge(buffer, pose, x0, y0, z1, x0, y1, z1, width);
			edge(buffer, pose, x1, y0, z1, x1, y1, z1, width);
			edge(buffer, pose, x0, y0, z0, x0, y0, z1, width);
			edge(buffer, pose, x1, y0, z0, x1, y0, z1, width);
			edge(buffer, pose, x0, y1, z0, x0, y1, z1, width);
			edge(buffer, pose, x1, y1, z0, x1, y1, z1, width);
		});
	}

	private static void edge(VertexConsumer buffer, PoseStack.Pose pose, double ax, double ay, double az, double bx, double by, double bz, float width) {
		float nx = (float) (bx - ax), ny = (float) (by - ay), nz = (float) (bz - az);
		float length = Mth.sqrt(nx * nx + ny * ny + nz * nz);
		if (length < 1.0E-5F) {
			return;
		}
		nx /= length;
		ny /= length;
		nz /= length;
		buffer.addVertex(pose, (float) ax, (float) ay, (float) az).setColor(OUTLINE).setNormal(pose, nx, ny, nz).setLineWidth(width);
		buffer.addVertex(pose, (float) bx, (float) by, (float) bz).setColor(OUTLINE).setNormal(pose, nx, ny, nz).setLineWidth(width);
	}

	// ---- the list (Vanilla+) -----------------------------------------------------------------------------------------

	/** "X: Open": the key in gold, what it does in white. */
	public static Component line(Component keys, String label) {
		return Component.empty().append(keys.copy().withColor(HudStyle.GOLD & 0xFFFFFF))
			.append(Component.literal(": ").withColor(HudStyle.DIM & 0xFFFFFF)).append(Component.translatable(label).withColor(HudStyle.TEXT & 0xFFFFFF));
	}

	private static void draw(GuiGraphicsExtractor graphics, DeltaTracker delta) {
		Minecraft minecraft = Minecraft.getInstance();
		LocalPlayer player = minecraft.player;
		if (player == null) {
			return;
		}
		List<Component> lines = new ArrayList<>();
		Target now = shown;
		if (now != null) {
			lines.add(line(keyName(), now.label));
		}
		// (Vanilla+) what right-click does to the body under the crosshair, as it now works
		if (minecraft.hitResult instanceof EntityHitResult on && on.getEntity() instanceof CorpseEntity corpse && player.getMainHandItem().isEmpty()
			&& corpse.carrier() == null && corpse.dragger() == null && !corpse.handSized() && !corpse.isHeavy()) {
			Component use = minecraft.options.keyUse.getTranslatedKeyMessage();
			lines.add(line(use, "interact.jaymoskitchen.drag"));
			if (!corpse.tooBigToLift()) {
				MutableComponent hold = Component.translatable("interact.jaymoskitchen.hold").append(" ").append(use);
				lines.add(line(hold, "interact.jaymoskitchen.lift"));
			}
		}
		if (lines.isEmpty()) {
			return;
		}
		int width = 0;
		for (Component line : lines) {
			width = Math.max(width, minecraft.font.width(line));
		}
		int w = width + PAD * 2, h = lines.size() * LINE + PAD * 2 - 1;
		int x = graphics.guiWidth() / 2 + OFFSET, y = graphics.guiHeight() / 2 - h / 2;
		graphics.fill(x, y, x + w, y + h, HudStyle.PLATE_SOFT);
		int ty = y + PAD;
		for (Component line : lines) {
			graphics.text(minecraft.font, line, x + PAD, ty, 0xFFFFFFFF, true);
			ty += LINE;
		}
	}
}

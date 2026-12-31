package com.jaymoskingdoms.client;

import com.jaymoskingdoms.client.hud.HudStyle;
import com.jaymoskingdoms.world.woodland.FallingTree;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.world.woodland.LogCarry;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Carrying logs ({@link LogCarry}), on your screen. Right click held on a lying log (a fallen tree, one settled as blocks,
 * one the Felled mod brought down) with nothing in your main hand takes hold of it once the bar under the crosshair fills.
 * Holding one, your clicks are the log's ({@link HandsOff} keeps them from swinging or using anything): a tap of left click
 * sets it down, held it swings it (if you're strong enough; if not, you set it down); a tap of right click changes grip, held
 * it charges a heave (the bar again) let go to throw it. No sprinting while you hold one
 * ({@code mixin.tweaks.LogCarrySprintMixin}).
 * <p>
 * Every carried log is drawn where its carriers hold it now ({@link #place}, through {@link FallingTreeRenderer}), so it
 * keeps to their shoulders frame by frame; your own isn't aimed at ({@link FallingTree#pickable}).
 */
public final class LogCarryClient {
	/** The Felled mod's fallen tree (taken hold of as ours). */
	/** How far off a carried log's carriers are turned to face the way they look (blocks). */
	private static final double SEEN = 96.0;
	private static final String FELLED_TREE = "com.raiiiden.felled.entity.FallingTreeEntity";

	/** Ticks right click has been held on the same log, and which (entity id, or a block's place). */
	private static int grabTicks;
	private static long grabbing = Long.MIN_VALUE;
	/** Holding: ticks each button has been down, and whether one stays dead until it's let go. */
	private static int attackTicks, useTicks;
	private static boolean attackLatched, useLatched, held;

	/** Where each carried log lay when it was first seen lifted (it rises from there). */
	private static final Map<FallingTree, LogCarry.Place> LIFTED = new WeakHashMap<>();

	private LogCarryClient() {
	}

	public static void register() {
		ClientTickEvents.START_CLIENT_TICK.register(LogCarryClient::tick);
		ClientTickEvents.END_CLIENT_TICK.register(LogCarryClient::facing);
		HudElementRegistry.attachElementAfter(VanillaHudElements.CROSSHAIR, JaymosKingdoms.id("log_carry"), LogCarryClient::draw);
		// a log on your own shoulder isn't in the way of what you look at
		FallingTree.pickable = tree -> {
			LocalPlayer self = Minecraft.getInstance().player;
			LogCarry.Carried carried = tree.getAttached(LogCarry.CARRIED);
			if (self == null || carried == null) {
				return true;
			}
			for (LogCarry.Grip g : carried.grips()) {
				if (g.id() == self.getId()) {
					return false;
				}
			}
			return true;
		};
	}

	/** Whether you hold a log now (your clicks are its). */
	public static boolean holding() {
		LocalPlayer self = Minecraft.getInstance().player;
		return self != null && self.hasAttached(LogCarry.HOLDING);
	}

	private static void tick(Minecraft minecraft) {
		LocalPlayer self = minecraft.player;
		if (self == null || minecraft.level == null) {
			grabTicks = 0;
			held = false;
			return;
		}
		boolean holding = holding();
		if (held && !holding) {
			// (let go of it: a button still down stays dead until it's let go)
			HandsOff.latch();
		}
		if (holding != held) {
			attackTicks = useTicks = 0;
			attackLatched = HandsOff.raw(minecraft.options.keyAttack);
			useLatched = HandsOff.raw(minecraft.options.keyUse);
			held = holding;
		}
		if (minecraft.gui.screen() != null) {
			grabTicks = 0;
			attackTicks = useTicks = 0;
			return;
		}
		if (holding) {
			self.setSprinting(false);
			grabTicks = 0;
			hands(minecraft, self);
		} else {
			reach(minecraft, self);
		}
	}

	/** Not holding one: right click held long enough on a lying log, the main hand empty, takes hold of it. */
	private static void reach(Minecraft minecraft, LocalPlayer self) {
		boolean down = HandsOff.raw(minecraft.options.keyUse);
		Long aimed = down && self.getMainHandItem().isEmpty() && !self.isSpectator() && !self.isPassenger() ? aimed(minecraft) : null;
		if (aimed == null || aimed != grabbing) {
			grabTicks = aimed == null ? 0 : 1;
			grabbing = aimed == null ? Long.MIN_VALUE : aimed;
			return;
		}
		if (++grabTicks < LogCarry.GRAB_TICKS) {
			return;
		}
		grabTicks = 0;
		grabbing = Long.MIN_VALUE;
		HitResult hit = minecraft.hitResult;
		if (hit instanceof EntityHitResult e) {
			Vec3 at = e.getLocation();
			ClientPlayNetworking.send(new LogCarry.Grab(e.getEntity().getId(), at.x, at.y, at.z));
		} else if (hit instanceof BlockHitResult b) {
			// (the point a little into the block, so it's the block's own)
			Vec3 at = b.getLocation().subtract(Vec3.atLowerCornerOf(b.getDirection().getUnitVec3i()).scale(0.05));
			ClientPlayNetworking.send(new LogCarry.Grab(-1, at.x, at.y, at.z));
		}
	}

	/** What you aim at that could be a lying log: a tree's id, or a lying log block's place; null if nothing that could. */
	private static @Nullable Long aimed(Minecraft minecraft) {
		HitResult hit = minecraft.hitResult;
		LocalPlayer self = minecraft.player;
		if (hit == null || self == null || hit.getLocation().distanceTo(self.getEyePosition()) > LogCarry.GRAB_REACH) {
			return null;
		}
		if (hit instanceof EntityHitResult e) {
			Entity entity = e.getEntity();
			return entity instanceof FallingTree || FELLED_TREE.equals(entity.getClass().getName()) ? (long)entity.getId() : null;
		}
		if (hit instanceof BlockHitResult b && hit.getType() == HitResult.Type.BLOCK && minecraft.level != null) {
			BlockState state = minecraft.level.getBlockState(b.getBlockPos());
			// (a fallen tree that's settled into blocks lies on its side)
			if (state.is(BlockTags.LOGS) && state.getValueOrElse(BlockStateProperties.AXIS, Direction.Axis.Y) != Direction.Axis.Y) {
				return b.getBlockPos().asLong() ^ Long.MIN_VALUE >>> 1;
			}
		}
		return null;
	}

	/** Holding one: what the buttons do with it. */
	private static void hands(Minecraft minecraft, LocalPlayer self) {
		boolean attack = HandsOff.raw(minecraft.options.keyAttack), use = HandsOff.raw(minecraft.options.keyUse);
		if (attackLatched) {
			attackLatched = attack;
		} else if (attack) {
			if (++attackTicks == LogCarry.SWING_HOLD) {
				// held: a swing (or, not strong enough to swing it, it's set down)
				ClientPlayNetworking.send(new LogCarry.Act(LogCarry.SWING, 0.0F));
				attackLatched = true;
				attackTicks = 0;
			}
		} else if (attackTicks > 0) {
			ClientPlayNetworking.send(new LogCarry.Act(LogCarry.DROP, 0.0F));
			attackTicks = 0;
			useLatched = true;
		}
		if (useLatched) {
			useLatched = use;
			useTicks = 0;
		} else if (use) {
			useTicks++;
		} else if (useTicks > 0) {
			if (useTicks < LogCarry.TAP_TICKS) {
				ClientPlayNetworking.send(new LogCarry.Act(LogCarry.GRIP, 0.0F));
			} else if (heaves(self)) {
				ClientPlayNetworking.send(new LogCarry.Act(LogCarry.HEAVE, charge()));
			}
			useTicks = 0;
		}
	}

	/** How far a heave is charged (0..1). */
	private static float charge() {
		return Mth.clamp((useTicks - LogCarry.TAP_TICKS) / (float)LogCarry.HEAVE_FULL, 0.0F, 1.0F);
	}

	/** Whether you could heave yours: alone, on the shoulder or in the arms. */
	private static boolean heaves(LocalPlayer self) {
		LogCarry.Holding holding = self.getAttached(LogCarry.HOLDING);
		if (holding == null || holding.hold() == LogCarry.DRAG_BACK || holding.hold() == LogCarry.DRAG_OVER) {
			return false;
		}
		Entity tree = self.level().getEntity(holding.tree());
		LogCarry.Carried carried = tree == null ? null : tree.getAttached(LogCarry.CARRIED);
		return carried != null && carried.grips().size() == 1;
	}

	/** Those holding a log face the way they look, body and all (the log turns with them). */
	private static void facing(Minecraft minecraft) {
		ClientLevel level = minecraft.level;
		if (level == null) {
			return;
		}
		Entity camera = minecraft.getCameraEntity();
		if (camera == null) {
			return;
		}
		// (the logs near enough to be seen, and their carriers)
		for (FallingTree tree : level.getEntitiesOfClass(FallingTree.class, camera.getBoundingBox().inflate(SEEN), t -> t.hasAttached(LogCarry.CARRIED))) {
			for (LogCarry.Grip g : tree.getAttached(LogCarry.CARRIED).grips()) {
				if (level.getEntity(g.id()) instanceof LivingEntity who) {
					who.yBodyRot = who.getYRot();
					who.yHeadRot = who.getYRot();
				}
			}
		}
	}

	/** The bar under the crosshair: taking hold (it fills as right click is held), or a heave's charge. */
	private static void draw(GuiGraphicsExtractor graphics, DeltaTracker delta) {
		Minecraft minecraft = Minecraft.getInstance();
		LocalPlayer self = minecraft.player;
		if (self == null || minecraft.gui.screen() != null) {
			return;
		}
		float fill;
		int colour;
		if (held && useTicks >= LogCarry.TAP_TICKS && heaves(self)) {
			fill = charge();
			colour = ARGB.colorFromFloat(1.0F, 0.95F, 0.55F + 0.3F * (1.0F - fill), 0.15F);
		} else if (!held && grabTicks > 2) {
			fill = Mth.clamp(grabTicks / (float)LogCarry.GRAB_TICKS, 0.0F, 1.0F);
			colour = ARGB.colorFromFloat(1.0F, 0.78F, 0.62F, 0.4F);
		} else {
			return;
		}
		int width = 20, x = graphics.guiWidth() / 2 - width / 2, y = graphics.guiHeight() / 2 + 9;
		graphics.fill(x - 1, y - 1, x + width + 1, y + 3, HudStyle.PLATE);
		graphics.fill(x, y, x + Math.max(1, Math.round(width * fill)), y + 2, colour);
	}

	// ---- where a carried log is drawn ----------------------------------------------------------------------------------

	/** Where {@code tree} is drawn this frame if it's carried (from its carriers as they are now); null if it isn't. */
	public static LogCarry.@Nullable Place place(FallingTree tree, float partial) {
		LogCarry.Carried carried = tree.getAttached(LogCarry.CARRIED);
		if (carried == null || carried.grips().isEmpty()) {
			LIFTED.remove(tree);
			return null;
		}
		float lean = Mth.lerp(partial, tree.leanO, tree.lean());
		float heading = tree.headingO + Mth.wrapDegrees((tree.heading() - tree.headingO) * Mth.RAD_TO_DEG) * Mth.DEG_TO_RAD * partial;
		Vec3 at = tree.getPosition(partial);
		List<LogCarry.Grip> grips = carried.grips();
		Vec3 far = null;
		if (grips.size() == 1 && (grips.get(0).hold() == LogCarry.DRAG_BACK || grips.get(0).hold() == LogCarry.DRAG_OVER)) {
			// dragged: its far end lies where the world has it, its near end in the hands
			float[] span = LogCarry.span(tree.pieces());
			float t = grips.get(0).t(), farT = t - span[0] <= span[1] - t ? span[1] : span[0];
			far = at.add(LogCarry.axis(lean, heading).scale(farT));
		}
		Frame bodies = new Frame(tree.level(), partial);
		double time = tree.level().getGameTime() + partial;
		LogCarry.Place place = LogCarry.place(tree, grips, bodies, far, time);
		if (place == null) {
			return null;
		}
		LogCarry.Place from = LIFTED.computeIfAbsent(tree, t -> new LogCarry.Place(at, lean, heading));
		float lift = Mth.clamp((float)(time - carried.liftAt()) / LogCarry.LIFT_TICKS, 0.0F, 1.0F);
		return lift < 1.0F ? LogCarry.blend(from, place, lift * lift * (3.0F - 2.0F * lift)) : place;
	}

	/** Carriers as they stand this frame. */
	private record Frame(net.minecraft.world.level.Level level, float partial) implements LogCarry.Bodies {
		@Override
		public @Nullable Entity get(int id) {
			return this.level.getEntity(id);
		}

		@Override
		public Vec3 feet(LivingEntity who) {
			return who.getPosition(this.partial);
		}

		@Override
		public float yaw(LivingEntity who) {
			return who.getYRot(this.partial);
		}
	}

}

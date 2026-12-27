package com.jaymospowers.client.armory;

import com.jaymospowers.armory.Lash;
import com.jaymospowers.core.finisher.Finishers;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.Map;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import org.joml.Quaternionf;
import org.jspecify.annotations.Nullable;

/**
 * (0.15.148) Draws every flail's chain and ball and every whip's lash, from the hand to where {@link Lash#head} puts the
 * head (the synced {@link Lash.State}).
 * <p>
 * (0.16.11) Andy: "the flail chain is completley disconnected from the stick ... these weapons should be physics based so
 * the entire thing is accurately rendered in hand and in world. like this mod" (the Whip mod, MIT; nothing copied).
 * Each held flail and whip is now a rope of points on Verlet physics ({@link Rope}: gravity, drag, fixed links, resting
 * on and dragging over blocks), stepped every tick. Its first point is the handle's tip as the item was really drawn
 * ({@link LashSockets}); its last is the head, pinned to {@link Lash#head}'s path while the weapon is doing something
 * (so the game's timing and hits are unchanged) and free otherwise: an idle flail's ball hangs and swings off its
 * handle, an idle whip's lash trails from its grip, and a lash flying back or a ball let fall swings in on its own.
 * In the hand Balkon's flail is drawn as its bare handle and the whip as its grip, so nothing is painted on twice.
 * The chain is vanilla's iron chain (two crossed strips, as the chain block), the ball is spiked and made of what the
 * flail is made of (oak, cobblestone, copper, iron, gold, diamond, netherite).
 * <p>
 * (0.16.2) A flail's whirl is drawn from the moment you press use ({@link #shown}); {@link LashPose} holds the arm.
 */
public final class LashRenderer {
	/** The chain: as long as the whirl's reach plus a little; idle, hanging this long off the handle. */
	private static final double CHAIN_LENGTH = Lash.WHIRL_RADIUS + 0.25, CHAIN_IDLE = 0.55;
	/** One run of the iron chain texture (16 px of it) over this length; its strips are 3 px of that wide. */
	private static final double CHAIN_TILE = 0.42;
	private static final Identifier CHAIN_TEXTURE = Identifier.withDefaultNamespace("textures/block/iron_chain.png");
	/** The lash: its full length, thick at the grip and thin at the tip, leather brown with a pale popper at the end. */
	private static final double WHIP_LENGTH = Lash.WHIP_REACH + 0.6, WHIP_IDLE = 1.7, WHIP_BASE = 0.04, WHIP_TIP = 0.011;
	private static final int LEATHER_DARK = 0x3B2414, LEATHER_LIGHT = 0x7A4E2C, POPPER = 0xC9B48E;
	private static final int SIDES = 6;
	/** The ball: half its width, and its spikes' length. */
	private static final double BALL = 0.075, SPIKE = 0.06;
	/** The chain axe's head: the item model drawn on the chain's end, and its size (1: a block a model's 16 px). */
	private static final Identifier AXE_HEAD_MODEL = com.jaymospowers.JaymosPowers.id("chain_axe_swung");
	private static final float AXE_HEAD_SCALE = 0.8F;
	/**
	 * A dropped haft's chain: how far over the item's feet it leaves the haft, and how much longer it is than the straight
	 * line to the head (hung as a real chain, {@link ChainStrips#hang}: about the old twelfth-of-its-length sag on the level).
	 */
	private static final double DROPPED_HAFT_UP = 0.3, DROPPED_SLACK = 1.04;
	/** (0.15.148) Garrotte: how wide the lash's turn round the neck is. */
	private static final double NECK_LOOP = 0.13;
	/** (0.16.2) Ball and Chain: the arm straight up (raise, out) while it whirls, and the ball's circle round that hand. */
	private static final float EXEC_RAISE = 3.0F, EXEC_OUT = 0.35F;
	private static final double EXEC_RADIUS = 1.1, EXEC_DROOP = 0.1;

	// ---- (0.16.11) the physics ------------------------------------------------------------------------------------------
	/** Points along a flail's chain and a whip's lash. */
	private static final int CHAIN_POINTS = 14, LASH_POINTS = 26;
	/** Pull down (blocks a tick, a tick), what a point keeps of its speed each tick, and passes over the links. */
	private static final double GRAVITY = 0.045, DRAG = 0.9, LASH_DRAG = 0.86;
	private static final int PASSES = 16;
	/** The ball weighs this many links; a free line reels in or pays out this share of the way a tick. */
	private static final double BALL_WEIGHT = 4.0, REEL = 0.35;
	/** On a block a point keeps this share of its slide; one this far from its line is put back on it (a teleport). */
	private static final double FRICTION = 0.5, SNAP = 6.0;
	/** The first points take up the difference between the tick's handle and this frame's, fading out over this many. */
	private static final int HANDLE_BLEND = 6;
	/** No physics for players further off than this. */
	private static final double RANGE = 64.0;

	/** (0.16.2) Whirls this client has started drawing before the server's word came: per player, the whirl as guessed. */
	private static final Map<Player, Lash.State> GUESSED = new WeakHashMap<>();
	private static final Map<Player, Rope> ROPES = new WeakHashMap<>();
	/** (0.19.73) Your own look over the last ticks (yaw, pitch), newest first: how the mouse was moving as you swing. */
	private static final int TURN_TICKS = 3;
	private static final float[][] LOOKS = new float[TURN_TICKS + 1][];

	private LashRenderer() {
	}

	public static void init() {
		LevelRenderEvents.COLLECT_SUBMITS.register(LashRenderer::render);
		ClientTickEvents.END_CLIENT_TICK.register(minecraft -> {
			if (minecraft.level == null || minecraft.player == null) {
				ROPES.clear();
				LashSockets.clear();
				return;
			}
			if (!minecraft.isPaused()) {
				climb(minecraft.player);
				tick(minecraft, minecraft.level);
				System.arraycopy(LOOKS, 0, LOOKS, 1, TURN_TICKS);
				LOOKS[0] = new float[] {minecraft.player.getYRot(), minecraft.player.getXRot()};
			}
		});
		// (0.19.73) every swing starts from where the head really is, and goes the way the mouse was moving
		Lash.clientPress = (player, kind) -> press(player, kind == Lash.FLAIL);
		FlailSwingClient.init();
		net.fabricmc.fabric.api.event.client.player.ClientPreAttackCallback.EVENT.register(net.fabricmc.fabric.api.event.Event.DEFAULT_PHASE, (minecraft, player, clicks) -> {
			if (FlailSwingClient.takes(player)) {
				// Balkon's flail's left click is its wind-up and jab: no plain swing, hit or digging with it
				return true;
			}
			if (clicks > 0 && !player.isUsingItem() && holding(player) != 0) {
				Lash.State state = player.getAttached(Lash.STATE);
				if (state == null || state.phase() == Lash.RETURN) {
					aim(player, holding(player) == 1);
				}
			}
			return false;
		});
		ItemTooltipCallback.EVENT.register((stack, context, flag, lines) -> {
			if (Lash.isFlail(stack)) {
				lines.add(Component.translatable(Lash.isChainAxe(stack) ? "item.jaymospowers.chain_axe.whirl" : "item.jaymospowers.flail.whirl")
					.withStyle(ChatFormatting.GRAY));
				if (!Lash.isChainAxe(stack)) {
					lines.add(Component.translatable("item.jaymospowers.flail.swing").withStyle(ChatFormatting.GRAY));
				}
				if (Lash.isChainAxe(stack)) {
					lines.add(Component.translatable("item.jaymospowers.chain_axe.chop").withStyle(ChatFormatting.GRAY));
					lines.add(Component.translatable("item.jaymospowers.chain_axe.buried").withStyle(ChatFormatting.GRAY));
					lines.add(Component.translatable("item.jaymospowers.chain_axe.pull").withStyle(ChatFormatting.GRAY));
					lines.add(Component.translatable("item.jaymospowers.chain_axe.cyclone").withStyle(ChatFormatting.GRAY));
				}
			}
		});
	}

	// ---- what each player's flail or whip is doing --------------------------------------------------------------------

	/**
	 * (0.16.2) What a player's flail or whip is doing as drawn: the synced {@link Lash.State}, or, from the moment use is
	 * pressed with a flail, the whirl as it will be (kept until the server's whirl ends, so it doesn't jump when the
	 * server's word comes).
	 */
	public static Lash.@Nullable State shown(Player player, long gameTime) {
		Lash.State state = player.getAttached(Lash.STATE);
		boolean whirling = player.isUsingItem() && Lash.isFlail(player.getUseItem());
		Lash.State guess = GUESSED.get(player);
		if (guess == null) {
			return state;
		}
		// (0.19.73) a whirl the server stopped (a guard, something heavy) and wound up again is the server's from then on
		if (state != null && (state.phase() != Lash.WHIRL || state.shape().z != guess.shape().z) || state == null && !whirling) {
			GUESSED.remove(player);
			return state;
		}
		return guess;
	}

	/**
	 * (0.19.73) Your flail or whip pressed: the server's told where its head is and how the mouse was moving (before the
	 * press itself goes), and a flail's whirl is drawn at once, set off from there just as the server will.
	 */
	private static void press(Player player, boolean flail) {
		Lash.Aim aim = aim(player, flail);
		if (flail && aim != null) {
			GUESSED.put(player, Lash.whirlStart(player, player.level().getGameTime(), player.position().add(aim.head()), aim.turnYaw()));
		}
	}

	/** (0.19.73) Sends the server where your flail's or whip's head is and how the mouse has turned; what was sent. */
	static Lash.@Nullable Aim aim(Player player, boolean flail) {
		Minecraft minecraft = Minecraft.getInstance();
		if (player != minecraft.player) {
			return null;
		}
		Rope rope = ROPES.get(player);
		Vec3 head = rope != null && rope.flail == flail ? rope.now[rope.count] : null;
		if (head == null) {
			head = Lash.hand(player, 1.0F).add(0.0, -(flail ? CHAIN_IDLE : WHIP_IDLE * 0.7) * player.getScale(), 0.0);
		}
		float[] then = LOOKS[TURN_TICKS] != null ? LOOKS[TURN_TICKS] : new float[] {player.getYRot(), player.getXRot()};
		Lash.Aim aim = new Lash.Aim(head.subtract(player.position()), Mth.wrapDegrees(player.getYRot() - then[0]), player.getXRot() - then[1]);
		net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.send(aim);
		return aim;
	}

	/**
	 * (0.16.2) The flail arm at {@code time}: how far raised from hanging and out to the side (radians; null: no flail
	 * out), the wrist turning with the ball while it whirls.
	 */
	public static float @Nullable [] arm(Player player, double time) {
		if (Finishers.of(player) != null) {
			return null;
		}
		Lash.State state = shown(player, (long)Math.floor(time));
		if (state == null || state.kind() != Lash.FLAIL || state.phase() == Lash.SWEEP) {
			// (0.16.24) a swipe is the arm's own swing
			return null;
		}
		double t = Math.max(0.0, time - state.since());
		// (0.19.73) the whirling arm works up overhead and dips in front as the ball comes round
		return state.phase() == Lash.WHIRL ? Lash.whirlArm(state, t)
			: new float[] {Lash.armRaise(state, t), state.phase() == Lash.WIND ? Lash.WIND_OUT : Lash.ARM_OUT};
	}

	/** (0.16.11) A flail or whip out: where its head is held (null: free, the physics has it), and how long the line is. */
	private record Pull(@Nullable Vec3 head, double length, @Nullable Vec3 neck) {
	}

	/** What the head of {@code player}'s flail or whip ({@code flail}) is held to at {@code time}, from its handle at {@code handle}. */
	private static Pull pull(ClientLevel level, Player player, boolean flail, Vec3 handle, double time, float partialTick) {
		Finishers.Finish finish = Finishers.of(player);
		if (finish != null && finish.type() == (flail ? Finishers.Kind.FLAIL : Finishers.Kind.WHIP)
			&& level.getEntity(finish.target()) instanceof LivingEntity body) {
			double t = finish.at((long)Math.floor(time), (float)(time - Math.floor(time)));
			if (flail) {
				Vec3 ball = executionBall(player, body.getPosition(partialTick).add(0.0, 0.25, 0.0), t, partialTick);
				return new Pull(ball, ball == null ? CHAIN_IDLE : Math.max(CHAIN_LENGTH * 0.6, handle.distanceTo(ball) + 0.1), null);
			}
			Vec3 neck = Finishers.headAt(body);
			boolean round = t >= Finishers.Kind.WHIP_CRACK;
			Vec3 tip = round ? neck : handle.lerp(neck, Math.max(0.0, t) / Finishers.Kind.WHIP_CRACK);
			return new Pull(tip, Math.max(WHIP_IDLE, handle.distanceTo(tip) * 1.03), round ? neck : null);
		}
		Lash.State state = shown(player, (long)Math.floor(time));
		if (state == null || state.kind() != (flail ? Lash.FLAIL : Lash.WHIP)) {
			return new Pull(null, flail ? CHAIN_IDLE : WHIP_IDLE, null);
		}
		if (state.phase() == Lash.RETURN) {
			// let go: the head swings back in on its own as the line is taken in
			return new Pull(null, flail ? CHAIN_IDLE : WHIP_IDLE, null);
		}
		Vec3 head = Lash.head(player, state, time, partialTick);
		double gap = handle.distanceTo(head);
		if (flail) {
			return new Pull(head, Math.max(CHAIN_LENGTH, gap + 0.05), null);
		}
		// a crack snakes out with slack; wrapped round or hooked over, it's pulled nearly taut
		double slack = state.phase() == Lash.CRACK || state.phase() == Lash.SWEEP ? 1.08 : 1.02;
		return new Pull(head, Mth.clamp(gap * slack, WHIP_IDLE, WHIP_LENGTH), null);
	}

	/** (0.16.2) Ball and Chain's arm (FinisherPose's keys): up for the whirls, down for the blows. */
	private static float executionRaise(double t) {
		double[][] keys = {{0, 0.25}, {4, EXEC_RAISE}, {14, EXEC_RAISE}, {18, 0.45}, {22, 0.45}, {26, EXEC_RAISE}, {33, EXEC_RAISE},
			{36, 0.35}, {41, 0.4}, {46, 0.25}};
		for (int i = 1; i < keys.length; i++) {
			if (t < keys[i][0]) {
				double s = Math.max(0.0, (t - keys[i - 1][0]) / (keys[i][0] - keys[i - 1][0]));
				return (float)Mth.lerp(s, keys[i - 1][1], keys[i][1]);
			}
		}
		return 0.25F;
	}

	/**
	 * Ball and Chain's ball ({@link Finishers.Kind#FLAIL}), {@code t} ticks in: paid out and whirled round the raised
	 * hand, down on them at the first blow (18), up and round again, down at the kill (36), lying there; (0.16.11) then
	 * let go (null), to swing back to the handle on its chain.
	 */
	private static @Nullable Vec3 executionBall(Player player, Vec3 at, double t, float partialTick) {
		Vec3 over = Lash.armHand(player, partialTick, EXEC_RAISE, EXEC_OUT).add(0.0, -EXEC_DROOP, 0.0);
		java.util.function.DoubleFunction<Vec3> orbit = s -> over.add(Math.cos(s * 0.8) * EXEC_RADIUS, 0.0, Math.sin(s * 0.8) * EXEC_RADIUS);
		Vec3 hand = Lash.armHand(player, partialTick, executionRaise(t), 0.0);
		if (t < 3.0) {
			return hand.lerp(orbit.apply(t), Math.max(0.0, t) / 3.0);
		} else if (t < 14.0 || t >= 26.0 && t < 32.0) {
			return orbit.apply(t);
		} else if (t < 18.0) {
			double s = (t - 14.0) / 4.0;
			return orbit.apply(14.0).lerp(at, s * s);
		} else if (t < 23.0) {
			return at;
		} else if (t < 26.0) {
			return at.lerp(orbit.apply(26.0), (t - 23.0) / 3.0);
		} else if (t < 36.0) {
			double s = (t - 32.0) / 4.0;
			return orbit.apply(32.0).lerp(at, s * s);
		} else if (t < 42.0) {
			return at;
		}
		return null;
	}

	// ---- the handle ------------------------------------------------------------------------------------------------------

	private static boolean firstPerson(Minecraft minecraft, Player player) {
		return player == minecraft.player && minecraft.options.getCameraType().isFirstPerson();
	}

	/**
	 * Where the line leaves the handle this frame: its tip as the item was last drawn ({@link LashSockets}); before it's
	 * been drawn, the hand's screen corner in first person (as the fishing line does), else roughly the hand.
	 */
	private static Vec3 handle(Minecraft minecraft, Player player, float partialTick, double time) {
		boolean first = firstPerson(minecraft, player);
		Vec3 offset = LashSockets.offset(player, first);
		if (offset != null) {
			return player.getPosition(partialTick).add(offset);
		}
		if (first) {
			int side = player.getMainArm() == HumanoidArm.RIGHT ? 1 : -1;
			float fov = minecraft.options.fov().get().floatValue();
			Camera camera = minecraft.gameRenderer.mainCamera();
			return player.getEyePosition(partialTick).add(camera.getNearPlane(fov).getPointOnPlane(side * 0.525F, -0.1F).scale(960.0 / fov));
		}
		float[] arm = arm(player, time);
		return arm != null ? Lash.armHand(player, partialTick, arm[0], arm[1]) : Lash.hand(player, partialTick);
	}

	// ---- the physics ------------------------------------------------------------------------------------------------------

	/** (0.16.11) A flail's chain or a whip's lash: points that fall, drag, and stay one link apart. */
	private static final class Rope {
		final boolean flail;
		final int count;
		final Vec3[] now, then, drawn;
		double length;
		/** The head was held this tick (its point is placed exactly each frame, not left to the physics). */
		boolean held;

		Rope(boolean flail, Vec3 handle, double length) {
			this.flail = flail;
			this.count = flail ? CHAIN_POINTS : LASH_POINTS;
			this.now = new Vec3[this.count + 1];
			this.then = new Vec3[this.count + 1];
			this.drawn = new Vec3[this.count + 1];
			this.length = length;
			hang(handle);
		}

		/** Straight down from the handle, at rest. */
		void hang(Vec3 handle) {
			for (int i = 0; i <= this.count; i++) {
				Vec3 at = handle.add(0.0, -this.length * i / this.count, 0.0);
				this.now[i] = at;
				this.then[i] = at;
				this.drawn[i] = at;
			}
		}

		void step(Level level, Vec3 handle, Pull pull) {
			if (this.now[0].distanceToSqr(handle) > SNAP * SNAP) {
				hang(handle);
			}
			System.arraycopy(this.now, 0, this.drawn, 0, this.now.length);
			this.held = pull.head() != null;
			this.length = this.held ? pull.length() : Mth.lerp(REEL, this.length, pull.length());
			double link = this.length / this.count;
			double drag = this.flail ? DRAG : LASH_DRAG;
			this.then[0] = this.now[0];
			this.now[0] = handle;
			for (int i = 1; i <= this.count; i++) {
				if (i == this.count && this.held) {
					this.then[i] = this.now[i];
					this.now[i] = pull.head();
					continue;
				}
				Vec3 speed = this.now[i].subtract(this.then[i]).scale(drag);
				Vec3 next = this.now[i].add(speed).add(0.0, -GRAVITY, 0.0);
				this.then[i] = this.now[i];
				this.now[i] = settle(level, this.now[i], next, i);
			}
			// every link back to its length, the handle (and a held head) not moving, the ball heavier than a link
			for (int pass = 0; pass < PASSES; pass++) {
				for (int i = 0; i < this.count; i++) {
					Vec3 a = this.now[i], b = this.now[i + 1];
					Vec3 gap = b.subtract(a);
					double d = gap.length();
					if (d < 1.0E-7) {
						continue;
					}
					double wa = i == 0 ? 0.0 : 1.0;
					double wb = i + 1 == this.count ? (this.held ? 0.0 : this.flail ? 1.0 / BALL_WEIGHT : 1.0) : 1.0;
					if (wa + wb <= 0.0) {
						continue;
					}
					Vec3 fix = gap.scale((d - link) / d / (wa + wb));
					this.now[i] = a.add(fix.scale(wa));
					this.now[i + 1] = b.subtract(fix.scale(wb));
				}
			}
		}

		/** A point moving from {@code from} to {@code to}: stopped on whatever block it meets, sliding a little along it. */
		private Vec3 settle(Level level, Vec3 from, Vec3 to, int i) {
			BlockHitResult hit = level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, CollisionContext.empty()));
			if (hit.getType() == HitResult.Type.MISS) {
				return to;
			}
			Vec3 normal = Vec3.atLowerCornerOf(hit.getDirection().getUnitVec3i());
			Vec3 rest = hit.getLocation().add(normal.scale(0.02));
			// what's left of the move, along the face, and slowed by it
			Vec3 left = to.subtract(hit.getLocation());
			Vec3 along = left.subtract(normal.scale(left.dot(normal))).scale(FRICTION);
			Vec3 at = rest.add(along);
			this.then[i] = at.subtract(along);
			return at;
		}

		/** The points this frame: between last tick's and this tick's, the handle's end eased onto {@code handle}. */
		Vec3[] frame(Vec3 handle, @Nullable Vec3 head, float partialTick) {
			Vec3[] points = new Vec3[this.count + 1];
			Vec3 shift = handle.subtract(this.drawn[0].lerp(this.now[0], partialTick));
			for (int i = 0; i <= this.count; i++) {
				Vec3 at = this.drawn[i].lerp(this.now[i], partialTick);
				if (i < HANDLE_BLEND) {
					at = at.add(shift.scale(1.0 - i / (double)HANDLE_BLEND));
				}
				points[i] = at;
			}
			points[0] = handle;
			if (head != null) {
				// a held head is exactly where the game has it, and the last links ease onto it
				Vec3 off = head.subtract(points[this.count]);
				for (int i = Math.max(1, this.count - HANDLE_BLEND); i <= this.count; i++) {
					double s = (i - (this.count - HANDLE_BLEND)) / (double)HANDLE_BLEND;
					points[i] = points[i].add(off.scale(Mth.clamp(s, 0.0, 1.0)));
				}
			}
			return points;
		}
	}

	/** Which a player has out in their main hand: 1 a flail, 2 a whip, 0 neither. */
	private static int holding(Player player) {
		return Lash.isFlail(player.getMainHandItem()) ? 1 : Lash.isWhip(player.getMainHandItem()) ? 2 : 0;
	}

	private static void tick(Minecraft minecraft, ClientLevel level) {
		double time = level.getGameTime();
		Vec3 eye = minecraft.player.position();
		for (Player player : level.players()) {
			int held = holding(player);
			if (held == 0 || player.isRemoved() || player.isSpectator() || player.distanceToSqr(eye) > RANGE * RANGE) {
				ROPES.remove(player);
				continue;
			}
			boolean flail = held == 1;
			Vec3 handle = handle(minecraft, player, 1.0F, time);
			Pull pull = pull(level, player, flail, handle, time, 1.0F);
			Rope rope = ROPES.get(player);
			if (rope == null || rope.flail != flail) {
				rope = new Rope(flail, handle, pull.length());
				ROPES.put(player, rope);
			}
			rope.step(level, handle, pull);
		}
	}

	// ---- drawing -------------------------------------------------------------------------------------------------------

	private static void render(LevelRenderContext context) {
		Minecraft minecraft = Minecraft.getInstance();
		ClientLevel level = minecraft.level;
		if (level == null) {
			return;
		}
		float partialTick = minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(false);
		double time = level.getGameTime() + partialTick;
		Vec3 camera = context.levelState().cameraRenderState.pos;
		droppedHafts(context, level, camera, partialTick);
		npcFlails(context, level, camera, partialTick);
		for (Player player : level.players()) {
			Rope rope = ROPES.get(player);
			if (rope == null || player.isRemoved() || player.position().distanceToSqr(camera) > RANGE * RANGE) {
				continue;
			}
			Vec3 handle = handle(minecraft, player, partialTick, time);
			Pull pull = pull(level, player, rope.flail, handle, time, partialTick);
			Vec3[] line = rope.frame(handle, rope.held ? pull.head() : null, partialTick);
			int[] light = new int[line.length];
			for (int i = 0; i < line.length; i++) {
				light[i] = lightAt(level, line[i]);
				line[i] = line[i].subtract(camera);
			}
			if (rope.flail) {
				chain(context, line, light);
				Vec3 last = line[line.length - 1], before = line[line.length - 2];
				Lash.State state = shown(player, level.getGameTime());
				double turn = state != null && state.phase() == Lash.WHIRL ? Lash.spinAngle(time - state.since()) : 0.0;
				if (Lash.isChainAxe(player.getMainHandItem())) {
					axeHead(context, level, last, last.subtract(before), light[line.length - 1]);
					if (state != null && state.phase() == Lash.CYCLONE) {
						// second spinning chained blade 180 degrees opposite for the full cyclone around you
						Vec3 mirrorTip = Lash.cyclonePoint(player, Math.max(0.0, time - state.since()), partialTick, Math.PI);
						Vec3[] mirror = new Vec3[CHAIN_POINTS];
						int[] mLight = new int[CHAIN_POINTS];
						for (int i = 0; i < CHAIN_POINTS; i++) {
							Vec3 pt = handle.lerp(mirrorTip, i / (double)(CHAIN_POINTS - 1));
							mLight[i] = lightAt(level, pt);
							mirror[i] = pt.subtract(camera);
						}
						chain(context, mirror, mLight);
						axeHead(context, level, mirror[CHAIN_POINTS - 1], mirror[CHAIN_POINTS - 1].subtract(mirror[CHAIN_POINTS - 2]),
							mLight[CHAIN_POINTS - 1]);
					}
				} else {
					ball(context, last, last.subtract(before), turn, material(player), light[line.length - 1]);
				}
			} else if (Lash.isHellfireChains(player.getMainHandItem())) {
				// the hellfire chains: chain, not leather
				chain(context, line, light);
			} else {
				lash(context, line, light);
				if (pull.neck() != null) {
					neckLoop(context, handle, pull.neck(), camera, light[line.length - 1]);
				}
			}
		}
	}

	/**
	 * A chain axe's haft lying dropped with its head still in something ({@code Mortal.BURIED_IN}): the chain sags from
	 * the haft to the head where it is buried.
	 */
	private static void droppedHafts(LevelRenderContext context, ClientLevel level, Vec3 camera, float partialTick) {
		for (net.minecraft.world.entity.Entity entity : level.entitiesForRendering()) {
			if (!(entity instanceof net.minecraft.world.entity.item.ItemEntity haft) || !Lash.isChainAxe(haft.getItem())
				|| haft.position().distanceToSqr(camera) > RANGE * RANGE) {
				continue;
			}
			java.util.UUID in = haft.getItem().get(com.jaymospowers.mortal.Mortal.BURIED_IN);
			if (in == null || !(level.getEntity(in) instanceof LivingEntity target)) {
				continue;
			}
			Vec3 from = haft.getPosition(partialTick).add(0.0, DROPPED_HAFT_UP, 0.0), to = Lash.buriedAt(target, from, partialTick);
			Vec3[] line = ChainStrips.hang(from, to, from.distanceTo(to) * DROPPED_SLACK, CHAIN_POINTS);
			int[] light = new int[CHAIN_POINTS];
			for (int i = 0; i < CHAIN_POINTS; i++) {
				light[i] = lightAt(level, line[i]);
				line[i] = line[i].subtract(camera);
			}
			chain(context, line, light);
			axeHead(context, level, line[CHAIN_POINTS - 1], to.subtract(from), light[CHAIN_POINTS - 1]);
		}
	}

	/** (w11) An NPC's flail: the whirl's circle over its head (blocks, at its size), how fast it goes round (radians a tick), the chain's reach. */
	private static final double NPC_WHIRL = 1.0, NPC_WHIRL_UP = 0.3, NPC_SPIN = 0.8, NPC_CHAIN = 2.4;
	/** The whirl opens out over this many ticks; the ball comes down over this many. */
	private static final double NPC_OPEN_TICKS = 4.0, NPC_FALL_TICKS = 2.0;

	/**
	 * (Andy 2026-12-16, w11) A Kingdoms fighter's flail blow ({@link com.jaymospowers.armory.NpcFlail}): the ball whirls round over
	 * its raised hand through the wind-up, then comes down on its foe and lies there a moment. No physics: the path is set by the
	 * blow's times, as the server's blow is.
	 */
	private static void npcFlails(LevelRenderContext context, ClientLevel level, Vec3 camera, float partialTick) {
		double time = level.getGameTime() + partialTick;
		for (net.minecraft.world.entity.Entity entity : level.entitiesForRendering()) {
			if (!(entity instanceof LivingEntity mob) || entity instanceof Player || !Lash.isBallFlail(mob.getMainHandItem())
				|| mob.position().distanceToSqr(camera) > RANGE * RANGE) {
				continue;
			}
			com.jaymospowers.armory.NpcFlail.Swing swing = com.jaymospowers.armory.NpcFlail.shown(mob, level.getGameTime());
			if (swing == null) {
				continue;
			}
			double scale = mob.getScale();
			float yaw = Mth.lerp(partialTick, mob.yBodyRotO, mob.yBodyRot) * Mth.DEG_TO_RAD;
			Vec3 forward = new Vec3(-Mth.sin(yaw), 0.0, Mth.cos(yaw));
			Vec3 right = new Vec3(-Mth.cos(yaw), 0.0, -Mth.sin(yaw)).scale(mob.getMainArm() == HumanoidArm.RIGHT ? 1.0 : -1.0);
			Vec3 eye = mob.getEyePosition(partialTick);
			double t = time - swing.from();
			Vec3 hand, head;
			double turn;
			if (time < swing.hitAt()) {
				// the whirl: the hand up over the head, the ball round it
				hand = eye.add(0.0, 0.45 * scale, 0.0).add(right.scale(0.25 * scale)).add(forward.scale(0.1 * scale));
				double a = t * NPC_SPIN, r = NPC_WHIRL * scale * Math.min(1.0, t / NPC_OPEN_TICKS);
				head = hand.add(0.0, NPC_WHIRL_UP * scale, 0.0).add(forward.scale(Math.cos(a) * r)).add(right.scale(Math.sin(a) * r));
				turn = a;
			} else {
				// the slam: the hand forward and down, the ball from over the head onto the foe (as far as the chain goes)
				hand = eye.add(forward.scale(0.55 * scale)).add(right.scale(0.25 * scale)).add(0.0, -0.35 * scale, 0.0);
				net.minecraft.world.entity.Entity target = level.getEntity(swing.target());
				Vec3 aim = target != null ? target.getPosition(partialTick).add(0.0, target.getBbHeight() * 0.6, 0.0)
					: hand.add(forward.scale(2.2 * scale)).add(0.0, -1.2 * scale, 0.0);
				Vec3 reach = aim.subtract(hand);
				if (reach.length() > NPC_CHAIN * scale) {
					aim = hand.add(reach.normalize().scale(NPC_CHAIN * scale));
				}
				double s = Math.min(1.0, (time - swing.hitAt()) / NPC_FALL_TICKS);
				head = hand.add(0.0, NPC_WHIRL * scale, 0.0).lerp(aim, s * s);
				turn = 0.0;
			}
			Vec3[] line = ChainStrips.hang(hand, head, Math.max(hand.distanceTo(head), 0.05) * 1.02, CHAIN_POINTS);
			int[] light = new int[line.length];
			for (int i = 0; i < line.length; i++) {
				light[i] = lightAt(level, line[i]);
				line[i] = line[i].subtract(camera);
			}
			chain(context, line, light);
			Vec3 last = line[line.length - 1], before = line[line.length - 2];
			ball(context, last, last.subtract(before), turn, material(mob.getMainHandItem()), light[line.length - 1]);
		}
	}

	private static int lightAt(Level level, Vec3 at) {
		BlockPos pos = BlockPos.containing(at);
		return LightCoordsUtil.pack(level.getBrightness(LightLayer.BLOCK, pos), level.getBrightness(LightLayer.SKY, pos));
	}

	/**
	 * (0.16.11) The chain: vanilla's iron chain, two crossed strips of it (as the chain block) following the line, laid
	 * the way Connectible Chains lays its chains ({@link ChainStrips}).
	 */
	private static void chain(LevelRenderContext context, Vec3[] line, int[] light) {
		context.submitNodeCollector().submitCustomGeometry(context.poseStack(), RenderTypes.entityCutout(CHAIN_TEXTURE),
			(pose, buffer) -> ChainStrips.draw(buffer, pose, line, light, CHAIN_TILE));
	}

	private static void vertex(VertexConsumer buffer, PoseStack.Pose pose, Vec3 at, float u, float v, int light, Vec3 normal) {
		buffer.addVertex(pose, (float)at.x, (float)at.y, (float)at.z).setColor(0xFFFFFFFF).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY)
			.setLight(light).setNormal(pose, (float)normal.x, (float)normal.y, (float)normal.z);
	}

	/** The lash: tapering to the tip, the popper paler. */
	private static void lash(LevelRenderContext context, Vec3[] line, int[] light) {
		int last = line.length - 1;
		tube(context, line, i -> Mth.lerp(i / (double)last, WHIP_BASE, WHIP_TIP),
			i -> dim(i >= last - 1 ? POPPER : i % 3 == 0 ? LEATHER_DARK : LEATHER_LIGHT, light[i]));
	}

	/** (0.15.148) Garrotte: a turn of the lash round the neck, square to the lash. */
	private static void neckLoop(LevelRenderContext context, Vec3 handle, Vec3 neck, Vec3 camera, int light) {
		Vec3 axis = handle.subtract(neck).normalize();
		Vec3 u = Math.abs(axis.y) < 0.95 ? axis.cross(new Vec3(0.0, 1.0, 0.0)).normalize() : axis.cross(new Vec3(1.0, 0.0, 0.0)).normalize();
		Vec3 v = axis.cross(u).normalize();
		int segments = 18;
		Vec3[] loop = new Vec3[segments + 1];
		for (int i = 0; i <= segments; i++) {
			double a = i * Math.PI * 2.0 / segments;
			loop[i] = neck.add(u.scale(Math.cos(a) * NECK_LOOP)).add(v.scale(Math.sin(a) * NECK_LOOP)).subtract(camera);
		}
		tube(context, loop, i -> WHIP_BASE * 0.6, i -> dim(i % 3 == 0 ? LEATHER_DARK : LEATHER_LIGHT, light));
	}

	/**
	 * The rappel, on your own side (your movement is yours): the lash hooked over a wall's top ({@link Lash#HOOK}) and use
	 * held. (0.16.11) Andy: "the rappelling should only pull you up as you walk, so no auto gliding to the impact point".
	 * (0.16.24) Andy: "the whip tether should pull you taut, as if you were hanging from it. as of right now you still
	 * float. every jump should let you pull closer, still stopping after you land. like rappeling up or down the side of a
	 * building". The lash is a rope of a set length from the lip: off your feet, gravity has you and the lash holds you at
	 * its length, so you hang and swing in against the wall. Each jump (off the ground or off the wall) hauls in
	 * {@link #CLIMB_HAUL} of it with a kick out from the wall, and you swing up and in on the shorter rope; near the lip a
	 * jump (or walking into it) takes you over the top. Sneak pays the rope out to walk down the wall, Sneak and jump bounds
	 * down it. On the ground it never drags you: it's as long as you are from the lip.
	 */
	private static final double CLIMB_HAUL = 1.4, CLIMB_KICK_OUT = 0.22, CLIMB_KICK_UP = 0.42, CLIMB_BOUND = 2.2, CLIMB_TAUT = 0.35;
	/** Going over the top: up the last of the wall this fast, then in over the lip, for at most this many ticks. */
	private static final double VAULT_UP = 0.32;
	private static final int VAULT_TICKS = 20;
	private static double climbRope = -1.0;
	private static int vault;
	private static long ropeSince = Long.MIN_VALUE;
	private static boolean jumpWasDown;

	private static void climb(LocalPlayer player) {
		Lash.State state = player.getAttached(Lash.STATE);
		boolean jump = player.input.keyPresses.jump();
		boolean jumped = jump && !jumpWasDown;
		jumpWasDown = jump;
		if (state == null || state.phase() != Lash.HOOK || !player.isUsingItem()) {
			climbRope = -1.0;
			vault = 0;
			return;
		}
		Vec3 lip = state.aim();
		// you hold the lash up over your head
		Vec3 grip = player.position().add(0.0, player.getBbHeight() * 0.9, 0.0);
		double far = grip.distanceTo(lip);
		if (state.since() != ropeSince || climbRope < 0.0) {
			ropeSince = state.since();
			climbRope = far;
		}
		double below = lip.y - player.getY();
		Vec3 toWall = new Vec3(lip.x - player.getX(), 0.0, lip.z - player.getZ());
		double gap = toWall.horizontalDistance();
		Vec3 dir = gap < 1.0E-4 ? Vec3.ZERO : toWall.scale(1.0 / gap);
		Vec3 v = player.getDeltaMovement();
		if (player.onGround() && below > Lash.OVER_THE_TOP) {
			// stood on the ground: the lash comes with you, it doesn't drag you
			climbRope = Math.min(Lash.WHIP_REACH + 1.0, Math.max(climbRope, far));
		}
		// your hands at the lip: a jump (or walking into the wall) takes you up and over it
		boolean top = below <= player.getBbHeight() + 0.3 && below > -0.05 && gap < 1.6;
		if (vault == 0 && top && (jumped || player.input.keyPresses.forward())) {
			vault = VAULT_TICKS;
		}
		if (vault > 0) {
			vault--;
			v = below > -0.05 ? new Vec3(dir.x * 0.05, VAULT_UP, dir.z * 0.05) : new Vec3(dir.x * Lash.OVER_PUSH, Math.max(v.y, 0.05), dir.z * Lash.OVER_PUSH);
			climbRope = Math.max(0.5, far);
			player.setDeltaMovement(v);
			player.resetFallDistance();
			return;
		}
		if (jumped && player.isShiftKeyDown()) {
			// bound down: kick off the wall and let a length run
			climbRope = Math.min(Lash.WHIP_REACH + 1.0, climbRope + CLIMB_BOUND);
			v = new Vec3(-dir.x * CLIMB_KICK_OUT, Math.max(v.y, 0.15), -dir.z * CLIMB_KICK_OUT);
		} else if (jumped) {
			// haul in a length and kick out: you swing up and in on the shorter lash
			climbRope = Math.max(0.5, Math.min(climbRope, far) - CLIMB_HAUL);
			v = new Vec3(-dir.x * CLIMB_KICK_OUT, CLIMB_KICK_UP, -dir.z * CLIMB_KICK_OUT);
		} else if (player.isShiftKeyDown()) {
			climbRope = Math.min(Lash.WHIP_REACH + 1.0, climbRope + Lash.LOWER_SPEED);
		}
		// the lash holds you at its length: what would take you further from the lip is taken off (you hang, you swing),
		// and past it you're drawn back in
		Vec3 next = grip.add(v);
		Vec3 out = next.subtract(lip);
		double reach = out.length();
		if (reach > climbRope && reach > 1.0E-4) {
			Vec3 radial = out.scale(1.0 / reach);
			double away = v.dot(radial);
			if (away > 0.0) {
				v = v.subtract(radial.scale(away));
			}
			v = v.subtract(radial.scale(Math.min(CLIMB_TAUT, reach - climbRope)));
		}
		player.setDeltaMovement(v);
		player.resetFallDistance();
	}

	private interface Radius {
		double at(int i);
	}

	private interface Colour {
		int at(int i);
	}

	/** A tube through {@code line}: a ring of {@link #SIDES} at each point, quads between, lit from above. */
	private static void tube(LevelRenderContext context, Vec3[] line, Radius radius, Colour colour) {
		context.submitNodeCollector().submitCustomGeometry(context.poseStack(), RenderTypes.debugQuads(), (pose, buffer) -> {
			Vec3[] prev = null;
			for (int i = 0; i < line.length; i++) {
				Vec3 dir = line[Math.min(i + 1, line.length - 1)].subtract(line[Math.max(i - 1, 0)]);
				if (dir.lengthSqr() < 1.0E-8) {
					dir = new Vec3(0.0, 1.0, 0.0);
				}
				dir = dir.normalize();
				Vec3 u = Math.abs(dir.y) < 0.95 ? dir.cross(new Vec3(0.0, 1.0, 0.0)).normalize() : dir.cross(new Vec3(1.0, 0.0, 0.0)).normalize();
				Vec3 v = dir.cross(u).normalize();
				double r = radius.at(i);
				Vec3[] ring = new Vec3[SIDES];
				for (int j = 0; j < SIDES; j++) {
					double a = j * Math.PI * 2.0 / SIDES;
					ring[j] = line[i].add(u.scale(Math.cos(a) * r)).add(v.scale(Math.sin(a) * r));
				}
				if (prev != null) {
					int base = colour.at(i - 1);
					for (int j = 0; j < SIDES; j++) {
						int n = (j + 1) % SIDES;
						double a = (j + 0.5) * Math.PI * 2.0 / SIDES;
						double up = u.scale(Math.cos(a)).add(v.scale(Math.sin(a))).y;
						quad(buffer, pose, prev[j], prev[n], ring[n], ring[j], shade(base, up));
					}
				}
				prev = ring;
			}
		});
	}

	/**
	 * (0.16.11) The flail's head: a small spiked ball of what the flail is made of (its block's texture), hanging along
	 * the last link ({@code along}) and, while it whirls, turning as it goes.
	 */
	private static void ball(LevelRenderContext context, Vec3 at, Vec3 along, double turn, Identifier texture, int light) {
		Vec3 y = along.lengthSqr() < 1.0E-8 ? new Vec3(0.0, -1.0, 0.0) : along.normalize();
		Vec3 x0 = Math.abs(y.y) < 0.95 ? y.cross(new Vec3(0.0, 1.0, 0.0)).normalize() : y.cross(new Vec3(1.0, 0.0, 0.0)).normalize();
		Vec3 z0 = x0.cross(y).normalize();
		double c = Math.cos(turn), s = Math.sin(turn);
		Vec3 x = x0.scale(c).add(z0.scale(s)), z = z0.scale(c).subtract(x0.scale(s));
		// the ball hangs below the chain's end, not round it
		Vec3 centre = at.add(y.scale(BALL));
		context.submitNodeCollector().submitCustomGeometry(context.poseStack(), RenderTypes.entityCutout(texture), (pose, buffer) -> {
			Vec3[] axes = {x, y, z};
			for (int k = 0; k < 3; k++) {
				Vec3 a = axes[k], b = axes[(k + 1) % 3], n = axes[(k + 2) % 3];
				for (int sign = -1; sign <= 1; sign += 2) {
					Vec3 face = centre.add(n.scale(sign * BALL));
					Vec3 normal = n.scale(sign);
					Vec3 p0 = face.add(a.scale(-BALL)).add(b.scale(-BALL)), p1 = face.add(a.scale(BALL)).add(b.scale(-BALL));
					Vec3 p2 = face.add(a.scale(BALL)).add(b.scale(BALL)), p3 = face.add(a.scale(-BALL)).add(b.scale(BALL));
					// the middle of the block's face, so its pixels read at this size
					vertex(buffer, pose, p0, 0.25F, 0.25F, light, normal);
					vertex(buffer, pose, p1, 0.75F, 0.25F, light, normal);
					vertex(buffer, pose, p2, 0.75F, 0.75F, light, normal);
					vertex(buffer, pose, p3, 0.25F, 0.75F, light, normal);
					// a spike out of each face but the one on the chain: four sides meeting at the point
					if (n == y && sign < 0) {
						continue;
					}
					Vec3 tip = face.add(n.scale(sign * SPIKE));
					double w = BALL * 0.5;
					Vec3[] q = {face.add(a.scale(-w)).add(b.scale(-w)), face.add(a.scale(w)).add(b.scale(-w)), face.add(a.scale(w)).add(b.scale(w)),
						face.add(a.scale(-w)).add(b.scale(w))};
					for (int j = 0; j < 4; j++) {
						Vec3 e0 = q[j], e1 = q[(j + 1) % 4];
						Vec3 side = e1.subtract(e0).cross(tip.subtract(e0)).normalize().scale(sign);
						vertex(buffer, pose, e0, 0.4F, 0.6F, light, side);
						vertex(buffer, pose, e1, 0.6F, 0.6F, light, side);
						vertex(buffer, pose, tip, 0.5F, 0.4F, light, side);
						vertex(buffer, pose, tip, 0.5F, 0.4F, light, side);
					}
				}
			}
		});
	}

	/**
	 * The chain axe's head: its own model (item model chain_axe_swung, which hangs from the top middle of its box),
	 * hung along the last link ({@code along}).
	 */
	private static void axeHead(LevelRenderContext context, ClientLevel level, Vec3 at, Vec3 along, int light) {
		Vec3 down = along.lengthSqr() < 1.0E-8 ? new Vec3(0.0, -1.0, 0.0) : along.normalize();
		ItemStack head = new ItemStack(com.jaymospowers.mortal.Mortal.CHAIN_AXE);
		head.set(net.minecraft.core.component.DataComponents.ITEM_MODEL, AXE_HEAD_MODEL);
		// its own state each time: the frame keeps what it is handed until it is drawn
		ItemStackRenderState shown = new ItemStackRenderState();
		Minecraft.getInstance().getItemModelResolver().updateForTopItem(shown, head, ItemDisplayContext.NONE, level, null, 0);
		PoseStack poseStack = context.poseStack();
		poseStack.pushPose();
		poseStack.translate(at.x, at.y, at.z);
		poseStack.rotate(new Quaternionf().rotationTo(0.0F, -1.0F, 0.0F, (float)down.x, (float)down.y, (float)down.z));
		poseStack.scale(AXE_HEAD_SCALE, AXE_HEAD_SCALE, AXE_HEAD_SCALE);
		// an item model is drawn about the middle of its box: bring the top of it to the chain's end
		poseStack.translate(0.0F, -0.5F, 0.0F);
		shown.submit(poseStack, context.submitNodeCollector(), light, OverlayTexture.NO_OVERLAY, 0);
		poseStack.popPose();
	}

	/** The ball's material, by the flail's tier (Balkon's ids: flail.wood, flail.iron, ...): that block's texture. */
	private static Identifier material(Player player) {
		return material(player.getMainHandItem());
	}

	private static Identifier material(ItemStack flail) {
		String path = BuiltInRegistries.ITEM.getKey(flail.getItem()).getPath();
		String block = path.endsWith("wood") ? "oak_planks" : path.endsWith("stone") ? "cobblestone" : path.endsWith("copper") ? "copper_block"
			: path.endsWith("gold") ? "gold_block" : path.endsWith("diamond") ? "diamond_block" : path.endsWith("netherite") ? "netherite_block"
			: "iron_block";
		return Identifier.withDefaultNamespace("textures/block/" + block + ".png");
	}

	/** {@code rgb} darkened by the light where it is. */
	private static int dim(int rgb, int light) {
		float f = Math.max(0.2F, Math.max(LightCoordsUtil.block(light), LightCoordsUtil.sky(light)) / 15.0F);
		int r = (int)((rgb >> 16 & 0xFF) * f), g = (int)((rgb >> 8 & 0xFF) * f), b = (int)((rgb & 0xFF) * f);
		return r << 16 | g << 8 | b;
	}

	/** {@code rgb} shaded by how much its face looks up (-1 down, 1 up). */
	private static int shade(int rgb, double up) {
		float f = (float)(0.65 + 0.35 * up);
		int r = Mth.clamp((int)((rgb >> 16 & 0xFF) * f), 0, 255), g = Mth.clamp((int)((rgb >> 8 & 0xFF) * f), 0, 255);
		int b = Mth.clamp((int)((rgb & 0xFF) * f), 0, 255);
		return 0xFF000000 | r << 16 | g << 8 | b;
	}

	private static void quad(VertexConsumer buffer, PoseStack.Pose pose, Vec3 a, Vec3 b, Vec3 c, Vec3 d, int color) {
		buffer.addVertex(pose, (float)a.x, (float)a.y, (float)a.z).setColor(color);
		buffer.addVertex(pose, (float)b.x, (float)b.y, (float)b.z).setColor(color);
		buffer.addVertex(pose, (float)c.x, (float)c.y, (float)c.z).setColor(color);
		buffer.addVertex(pose, (float)d.x, (float)d.y, (float)d.z).setColor(color);
	}
}

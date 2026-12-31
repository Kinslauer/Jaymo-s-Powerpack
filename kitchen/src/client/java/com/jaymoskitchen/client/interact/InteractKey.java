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
 * prompt ("X: Open") is the first line of Jaymo's Powers' list right of the crosshair (it reads {@link #PROMPT}); the
 * outline only fades in and out once for each thing ({@link #AWAY_TICKS}), never round anything living in combat mode
 * ({@link #combatMode}), and someone you're fighting is never the key's at all, outline or prompt ({@link #fighting}); without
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
	/** The outline's gold (RGB) and how much wider than vanilla's block outline it is drawn. */
	static final int OUTLINE = 0xFFC83A;
	static final float OUTLINE_WIDTH = 1.6F;
	/**
	 * (Andy, 2026-12-14: "the yellow interact indicator should only appear for a second instead of staying stark like it
	 * does. it should fade in and out to be more subtle but still useful") The outline fades in over {@link #FADE_IN} ticks
	 * as a new thing becomes the key's, holds at {@link #OUTLINE_ALPHA} until {@link #FADE_FROM}, and is gone by
	 * {@link #FADE_GONE}; the prompt beside the crosshair stays. A new thing shows it again, and so does one back after
	 * {@link #AWAY_TICKS} out of the key's pick.
	 */
	static final float FADE_IN = 4.0F, FADE_FROM = 16.0F, FADE_GONE = 26.0F, OUTLINE_ALPHA = 0.75F;
	/**
	 * (Andy, 2026-12-15, sparring a guard: "the yellow interact highlight kept appearing") A thing flashes once; it can only
	 * flash again after it has been out of the key's pick this long (ticks, 30 s, Andy's pick). The crosshair sliding on and
	 * off it, or its prompt changing (talk to busy), is not "out of the pick".
	 */
	static final int AWAY_TICKS = 600;
	/** How long (ticks, 10 s) after a blow between you and someone they count as someone you're fighting: not the key's. */
	static final int FIGHT_TICKS = 200;
	/** Ticks between {@link Interact.Hold}s while the key stays down on someone after its press (as a held right-click repeats). */
	static final int HOLD_EVERY = 4;
	/** The list's line height, padding and gap right of the crosshair (Vanilla+ only). */
	static final int LINE = 10, PAD = 3, OFFSET = 14;
	// ================================================================================================================

	public static final String KEY_NAME = "key.jaymoskitchen.interact";
	/** Where Jaymo's Powers reads the prompt: a {@code Supplier<Object[]>} of {label, entity or null, aimed}, or null. */
	public static final String PROMPT = "jaymoskitchen:interact_prompt";
	/**
	 * Where Jaymo's Powers puts how a downed body lies ({@code LyingBox}): a {@code Function<Entity, double[]>} of {along the
	 * way it faces, across it, height} about where it stands, or null when it isn't lying down.
	 */
	static final String LYING = "jaymospowers:lying_box";
	/**
	 * Who you're fighting, each a {@code Predicate<Entity>}: Jaymo's Powers' (your fight's lock-on target), Kingdoms'
	 * (someone busy fighting you) and Kitchen's own combat's. While the fight is on they're never the key's: no outline, no
	 * prompt (Andy's pick, 2026-12-15).
	 */
	static final String[] FIGHTING = {"jaymospowers:interact_fighting", "jaymoskingdoms:interact_fighting", InteractKey.KITCHEN_FIGHTING};
	/** Kitchen's own (Vanilla+, without Powers): its fight's lock-on. */
	public static final String KITCHEN_FIGHTING = "jaymoskitchen:interact_fighting";
	/**
	 * Whether combat mode is on, each a {@code BooleanSupplier}: Jaymo's Powers' and Kitchen's own (Vanilla+). While it is,
	 * nothing living is outlined; doors, chests and items on the ground still are (Andy's pick, 2026-12-15).
	 */
	static final String[] COMBAT_MODE = {"jaymospowers:interact_combat_mode", InteractKey.KITCHEN_COMBAT_MODE};
	/** Kitchen's own (Vanilla+, without Powers): its combat mode. */
	public static final String KITCHEN_COMBAT_MODE = "jaymoskitchen:interact_combat_mode";
	private static final KeyMapping.Category CATEGORY = KeyMapping.Category.register(JaymosKitchen.id("interact"));
	private static final double CONE_COS = Math.cos(Math.toRadians(CONE_DEGREES));

	/** What the key works now. */
	record Target(@Nullable Entity entity, BlockPos pos, Direction face, Vec3 at, String label, boolean aimed) {
		boolean inReach(LocalPlayer player) {
			return entity != null ? entity.level() == player.level() && player.isWithinEntityInteractionRange(entity, 0.0)
				: player.isWithinBlockInteractionRange(pos, 0.0);
		}

		boolean same(@Nullable Target other) {
			return other != null && other.label.equals(label) && (entity != null ? other.entity == entity : other.entity == null && other.pos.equals(pos));
		}
	}

	private static KeyMapping key;
	private static @Nullable Target target, near, shown;
	private static int ticks, steady;
	/** Who the key was pressed on and is still held on ({@link Interact.Hold}), and when it last told the server. */
	private static @Nullable Entity heldOn;
	private static int heldAt;

	/** A thing's flash: the tick it began, and the last tick the thing was the key's. */
	private static final class Flash {
		final int start;
		int seen;

		Flash(int start) {
			this.start = start;
			this.seen = start;
		}
	}

	/** Each thing's flash, by entity id or block position ({@link #thing}), kept till it's been away {@link #AWAY_TICKS}. */
	private static final java.util.Map<Object, Flash> FLASHES = new java.util.HashMap<>();
	/** Entity id → the last tick you struck them or they struck you. */
	private static final java.util.Map<Integer, Integer> BLOWS = new java.util.HashMap<>();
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
			FLASHES.clear();
			BLOWS.clear();
		});
		// (a blow you strike: whoever it lands on is someone you're fighting a while)
		net.fabricmc.fabric.api.event.player.AttackEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
			if (level.isClientSide()) {
				struck(entity.getId());
			}
			return net.minecraft.world.InteractionResult.PASS;
		});
		LevelRenderEvents.COLLECT_SUBMITS.register(InteractKey::outline);
		Supplier<Object[]> prompt = () -> {
			Target now = visibleTarget(Minecraft.getInstance().player);
			return now == null ? null : new Object[] {now.label, now.entity, now.aimed};
		};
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
		if (player == null || minecraft.level == null || minecraft.gui.screen() != null || !player.isAlive() || player.isSpectator() || player.isSleeping()
			|| CorpseEntity.carriedBy(player) != null || CorpseEntity.draggedBy(player) != null) {
			target = near = shown = null;
			heldOn = null;
			steady = 0;
			return;
		}
		if (ticks % 40 == 0) {
			FLASHES.values().removeIf(f -> ticks - f.seen > AWAY_TICKS);
			BLOWS.values().removeIf(at -> ticks - at > FIGHT_TICKS);
		}
		// (Andy's pick, 2026-12-15) the crosshair on someone you're fighting: the key has nothing, not even what's past them
		boolean onFoe = minecraft.hitResult instanceof EntityHitResult on && fighting(on.getEntity());
		Target aimed = onFoe ? null : aimed(minecraft, player);
		// (Andy, 2026-12-13: "Yes add a guard there") the key bound to right-click, as Use is: only what's aimed at, never the
		// walk-up pick, and only what right-click doesn't already do ({@link #ON_USE})
		boolean onUse = key.same(minecraft.options.keyUse);
		if (onUse || onFoe) {
			near = null;
		} else if (aimed == null && ticks % LOOK_EVERY == 0) {
			near = nearest(minecraft.level, player);
		} else if (aimed != null) {
			near = null;
		} else if (near == null && target != null) {
			// (the crosshair just slid off what it was on: look now, not next look, so the key doesn't lose it for a tick)
			near = nearest(minecraft.level, player);
		}
		// The walk-up scan skips ticks. Don't keep a departing target for a press or a held action.
		if (near != null && !near.inReach(player)) {
			near = null;
		}
		Target now = aimed != null ? aimed : near;
		steady = now != null && now.same(target) ? steady + 1 : 0;
		target = now;
		shown = steady >= SETTLE_TICKS ? target : null;
		if (target != null) {
			Object thing = thing(target);
			Flash flash = FLASHES.get(thing);
			if (flash != null && ticks - flash.seen <= AWAY_TICKS) {
				flash.seen = ticks;
			} else if (shown != null) {
				FLASHES.put(thing, new Flash(ticks));
			}
		}
		if (pressed && target != null && (!onUse || onUseDoes(target)) && ClientPlayNetworking.canSend(Interact.Use.TYPE)) {
			ClientPlayNetworking.send(new Interact.Use(target.entity == null ? -1 : target.entity.getId(), target.pos, target.face, target.at,
				player.isShiftKeyDown(), onUse ? target.label : ""));
			// (Andy, 2026-12-21: a captive's chain said "Keep holding" and holding X did nothing) the key kept down on the one
			// it was pressed on tells the server so (Interact.Hold); right-click repeats on its own, so not when on it
			heldOn = onUse ? null : target.entity;
			heldAt = ticks;
		} else if (heldOn != null && (!key.isDown() || target == null || target.entity != heldOn)) {
			heldOn = null;
		} else if (heldOn != null && ticks - heldAt >= HOLD_EVERY && ClientPlayNetworking.canSend(Interact.Hold.TYPE)) {
			ClientPlayNetworking.send(new Interact.Hold(heldOn.getId()));
			heldAt = ticks;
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
		if (hit instanceof EntityHitResult on && player.isWithinEntityInteractionRange(on.getEntity(), 0.0)) {
			String label = Interact.label(player, on.getEntity());
			return label == null ? null : new Target(on.getEntity(), on.getEntity().blockPosition(), Direction.UP, on.getLocation(), label, true);
		}
		if (hit instanceof BlockHitResult block && block.getType() == HitResult.Type.BLOCK
			&& player.isWithinBlockInteractionRange(block.getBlockPos(), 0.0)) {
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
			if (!player.isWithinEntityInteractionRange(entity, 0.0) || fighting(entity)) {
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

	/** What a target is, whatever its prompt says just now: its entity's id, or its block's position. */
	private static Object thing(Target target) {
		return target.entity != null ? (Object) target.entity.getId() : target.pos;
	}

	/** {@code id} was struck by you, or struck you: someone you're fighting for {@link #FIGHT_TICKS}. */
	public static void struck(int id) {
		BLOWS.put(id, ticks);
	}

	/**
	 * Someone you're fighting: struck lately either way, or so other mods say ({@link #FIGHTING}). Never outlined. Not one
	 * beaten and lying down ({@link #LYING}): the fight with them is over, and the key opens their body menu (Andy,
	 * 2026-12-17: "I was unable to search this downed enemy", the blows of a moment ago and the lock-on still on him).
	 */
	@SuppressWarnings("unchecked")
	static boolean fighting(Entity entity) {
		if (FabricLoader.getInstance().getObjectShare().get(LYING) instanceof java.util.function.Function<?, ?> lying
			&& ((java.util.function.Function<Entity, double[]>) lying).apply(entity) != null) {
			return false;
		}
		Integer blow = BLOWS.get(entity.getId());
		if (blow != null && ticks - blow <= FIGHT_TICKS) {
			return true;
		}
		var share = FabricLoader.getInstance().getObjectShare();
		for (String key : FIGHTING) {
			if (share.get(key) instanceof java.util.function.Predicate<?> p) {
				try {
					if (((java.util.function.Predicate<Entity>) p).test(entity)) {
						return true;
					}
				} catch (RuntimeException e) {
					// (another mod's answer failed: go on without it)
				}
			}
		}
		return false;
	}

	/** Whether combat mode is on, so other mods say ({@link #COMBAT_MODE}): nothing living is outlined. */
	static boolean combatMode() {
		var share = FabricLoader.getInstance().getObjectShare();
		for (String key : COMBAT_MODE) {
			if (share.get(key) instanceof java.util.function.BooleanSupplier on) {
				try {
					if (on.getAsBoolean()) {
						return true;
					}
				} catch (RuntimeException e) {
					// (another mod's answer failed: go on without it)
				}
			}
		}
		return false;
	}

	// ---- the outline -------------------------------------------------------------------------------------------------

	/** Recheck the live hitbox at draw time, including while the gold outline is fading. */
	private static @Nullable Target visibleTarget(@Nullable LocalPlayer player) {
		return player != null && shown != null && shown.inReach(player) ? shown : null;
	}

	private static void outline(LevelRenderContext context) {
		Minecraft minecraft = Minecraft.getInstance();
		Target now = visibleTarget(minecraft.player);
		if (now == null || now.aimed || minecraft.level == null || now.entity != null && fighting(now.entity)
			|| now.entity instanceof net.minecraft.world.entity.LivingEntity && combatMode()) {
			return;
		}
		Flash flash = FLASHES.get(thing(now));
		if (flash == null) {
			return;
		}
		float partial = minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(false);
		float alpha = fade(ticks - flash.start + partial);
		if (alpha <= 0.01F) {
			return;
		}
		int colour = Math.round(alpha * OUTLINE_ALPHA * 255.0F) << 24 | OUTLINE;
		Vec3[] corners = now.entity != null ? corners(now.entity, partial) : null;
		if (corners == null) {
			VoxelShape shape = minecraft.level.getBlockState(now.pos).getShape(minecraft.level, now.pos);
			corners = corners((shape.isEmpty() ? new AABB(0, 0, 0, 1, 1, 1) : shape.bounds()).move(now.pos).inflate(0.004));
		}
		Vec3 camera = context.levelState().cameraRenderState.pos;
		for (int i = 0; i < corners.length; i++) {
			corners[i] = corners[i].subtract(camera);
		}
		Vec3[] c = corners;
		float width = minecraft.gameRenderer.gameRenderState().windowRenderState.appropriateLineWidth * OUTLINE_WIDTH;
		PoseStack poseStack = context.poseStack();
		context.submitNodeCollector().submitCustomGeometry(poseStack, RenderTypes.lines(), (pose, buffer) -> {
			// corners: bit 1 the far end along, bit 2 the far side across, bit 4 the top
			for (int i = 0; i < 8; i++) {
				for (int bit = 1; bit < 8; bit <<= 1) {
					if ((i & bit) == 0) {
						edge(buffer, pose, c[i], c[i | bit], width, colour);
					}
				}
			}
		});
	}

	/** How strong the outline is (0-1), {@code age} ticks after its thing was first shown: eased in, held, eased out. */
	static float fade(float age) {
		float in = Mth.clamp(age / FADE_IN, 0.0F, 1.0F);
		float out = Mth.clamp((age - FADE_FROM) / (FADE_GONE - FADE_FROM), 0.0F, 1.0F);
		return smooth(in) * (1.0F - smooth(out));
	}

	private static float smooth(float t) {
		return t * t * (3.0F - 2.0F * t);
	}

	/**
	 * An entity's eight corners, about the body as it's drawn: a limp ragdoll or a corpse by its bones, someone downed by
	 * how Jaymo's Powers lays them ({@link #LYING}: not their standing hitbox, a body's height above the grass), else
	 * the hitbox.
	 */
	@SuppressWarnings("unchecked")
	private static Vec3[] corners(Entity entity, float partial) {
		Vec3 moved = entity.getPosition(partial).subtract(entity.position());
		if (entity instanceof CorpseEntity || com.jaymoskitchen.ragdoll.MobRagdolls.isLimp(entity)) {
			com.jaymoskitchen.client.ragdoll.ClientRagdolls.Track track = com.jaymoskitchen.client.ragdoll.ClientRagdolls.get(entity.getId());
			if (track != null) {
				double[] b = track.bounds();
				AABB bones = new AABB(b[0], b[1], b[2], b[3], b[4], b[5]);
				// (the bones are where the server last sent them; one far off isn't this body's)
				if (b[0] <= b[3] && bones.getCenter().distanceToSqr(entity.getBoundingBox().getCenter()) < 16.0) {
					return corners(bones.move(moved));
				}
			}
		}
		if (entity instanceof net.minecraft.world.entity.LivingEntity living
			&& FabricLoader.getInstance().getObjectShare().get(LYING) instanceof java.util.function.Function<?, ?> lying
			&& ((java.util.function.Function<Entity, double[]>) lying).apply(entity) instanceof double[] size && size.length >= 3) {
			Vec3 at = entity.getPosition(partial);
			float yaw = Mth.rotLerp(partial, living.yBodyRotO, living.yBodyRot) * Mth.DEG_TO_RAD;
			Vec3 along = new Vec3(-Mth.sin(yaw), 0.0, Mth.cos(yaw)).scale(size[0] * 0.5 + 0.05);
			Vec3 across = new Vec3(Mth.cos(yaw), 0.0, Mth.sin(yaw)).scale(size[1] * 0.5 + 0.05);
			Vec3 up = new Vec3(0.0, size[2] + 0.05, 0.0);
			Vec3 base = at.subtract(along).subtract(across);
			Vec3[] out = new Vec3[8];
			for (int i = 0; i < 8; i++) {
				Vec3 p = base;
				if ((i & 1) != 0) {
					p = p.add(along.scale(2.0));
				}
				if ((i & 2) != 0) {
					p = p.add(across.scale(2.0));
				}
				if ((i & 4) != 0) {
					p = p.add(up);
				}
				out[i] = p;
			}
			return out;
		}
		return corners(entity.getBoundingBox().move(moved).inflate(0.05));
	}

	private static Vec3[] corners(AABB box) {
		Vec3[] out = new Vec3[8];
		for (int i = 0; i < 8; i++) {
			out[i] = new Vec3((i & 1) != 0 ? box.maxX : box.minX, (i & 4) != 0 ? box.maxY : box.minY, (i & 2) != 0 ? box.maxZ : box.minZ);
		}
		return out;
	}

	private static void edge(VertexConsumer buffer, PoseStack.Pose pose, Vec3 a, Vec3 b, float width, int colour) {
		edge(buffer, pose, a.x, a.y, a.z, b.x, b.y, b.z, width, colour);
	}

	private static void edge(VertexConsumer buffer, PoseStack.Pose pose, double ax, double ay, double az, double bx, double by, double bz, float width,
		int colour) {
		float nx = (float) (bx - ax), ny = (float) (by - ay), nz = (float) (bz - az);
		float length = Mth.sqrt(nx * nx + ny * ny + nz * nz);
		if (length < 1.0E-5F) {
			return;
		}
		nx /= length;
		ny /= length;
		nz /= length;
		buffer.addVertex(pose, (float) ax, (float) ay, (float) az).setColor(colour).setNormal(pose, nx, ny, nz).setLineWidth(width);
		buffer.addVertex(pose, (float) bx, (float) by, (float) bz).setColor(colour).setNormal(pose, nx, ny, nz).setLineWidth(width);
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
		Target now = visibleTarget(player);
		if (now != null) {
			lines.add(line(keyName(), now.label));
		}
		// (Vanilla+) what right-click does to the body under the crosshair, as it now works
		if (minecraft.hitResult instanceof EntityHitResult on && on.getEntity() instanceof CorpseEntity corpse && player.getMainHandItem().isEmpty()
			&& player.isWithinEntityInteractionRange(corpse, 0.0) && corpse.carrier() == null && corpse.dragger() == null && !corpse.handSized() && !corpse.isHeavy()) {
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
			graphics.text(minecraft.font, line, x + PAD, ty, HudStyle.TEXT, true);
			ty += LINE;
		}
	}
}

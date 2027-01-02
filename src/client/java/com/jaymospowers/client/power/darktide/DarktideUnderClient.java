package com.jaymospowers.client.power.darktide;

import com.jaymospowers.client.fx.MagicFxClient;
import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.power.darktide.DarktideLooks;
import com.jaymospowers.power.darktide.DarktideState;
import com.jaymospowers.power.darktide.DarktideUnder;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

/**
 * Undertow held, as it's seen ({@link DarktideUnder}): nobody under the water or in a bucket is drawn; a pool as dark as ink
 * lies where they are, opening as they sink, and drags a wet tail behind it when it runs, so it can be followed. In deep water
 * there's no ground to lie on: a cloud of ink marks them. Whoever is held (dragged under, or carried in a bucket) is kept at
 * their holder by their own game here, as a carried player is.
 */
public final class DarktideUnderClient {
	/** On the render state of someone out of sight. */
	private static final RenderStateDataKey<Boolean> GONE = RenderStateDataKey.create(() -> "jaymospowers:darktide_gone");
	/** How wide the pool is, how many marks its tail has and how far apart they lie (blocks), how solid it's drawn. */
	private static final float RADIUS = 1.15F, SOLID = 1.0F, TAIL_SOLID = 0.7F;
	private static final int TAIL = 7;
	private static final double TAIL_STEP = 0.45, RANGE = 64.0;
	/** A mark of the tail dries this long after the pool has left it (ticks). */
	private static final int TAIL_TICKS = 26;

	private record Mark(Vec3 at, long when) {
	}

	private static final Map<Integer, ArrayDeque<Mark>> TAILS = new HashMap<>();
	/** Players whose box is small now. */
	private static final Set<Integer> SMALL = new HashSet<>();

	private DarktideUnderClient() {
	}

	static void init() {
		ClientTickEvents.END_CLIENT_TICK.register(DarktideUnderClient::tick);
		LevelRenderEvents.COLLECT_SUBMITS.register(DarktideUnderClient::render);
	}

	/** From the avatar renderer's extractRenderState: nothing of them shows (a first-person body included). */
	public static void extract(Entity entity, AvatarRenderState state) {
		if (!DarktideUnder.hidden(entity)) {
			state.setData(GONE, null);
			return;
		}
		state.setData(GONE, Boolean.TRUE);
		state.isInvisible = true;
		state.isInvisibleToPlayer = true;
		state.headEquipment = ItemStack.EMPTY;
		state.chestEquipment = ItemStack.EMPTY;
		state.legsEquipment = ItemStack.EMPTY;
		state.feetEquipment = ItemStack.EMPTY;
		state.headItem.clear();
		state.rightHandItemState.clear();
		state.leftHandItemState.clear();
		state.showCape = false;
		state.parrotOnLeftShoulder = null;
		state.parrotOnRightShoulder = null;
	}

	/** The state is someone out of sight: first person draws no hands then. */
	public static boolean gone(AvatarRenderState state) {
		return state != null && state.getData(GONE) != null;
	}

	private static void tick(Minecraft minecraft) {
		ClientLevel level = minecraft.level;
		if (level == null || minecraft.player == null) {
			TAILS.clear();
			SMALL.clear();
			return;
		}
		if (minecraft.isPaused()) {
			return;
		}
		long now = level.getGameTime();
		for (Player player : level.players()) {
			boolean small = DarktideUnder.dimensions(player) != null;
			if (small ? SMALL.add(player.getId()) : SMALL.remove(player.getId())) {
				player.refreshDimensions();
			}
			DarktideUnder.Held held = DarktideUnder.heldBy(player);
			if (held != null && level.getEntity(held.by()) instanceof Entity holder) {
				follow(player, holder, held);
			}
			if (!DarktideUnder.formed(player)) {
				continue;
			}
			if (player.isInWater()) {
				if (now % 2 == 0) {
					level.addParticle(MagicFx.miasma(DarktideLooks.INK, 1.6F), player.getX(), player.getY() + 0.2, player.getZ(), 0.0, 0.0, 0.0);
				}
				continue;
			}
			ArrayDeque<Mark> tail = TAILS.computeIfAbsent(player.getId(), id -> new ArrayDeque<>());
			if (player.onGround() && (tail.isEmpty() || tail.getLast().at.distanceToSqr(player.position()) > TAIL_STEP * TAIL_STEP)) {
				tail.addLast(new Mark(player.position(), now));
				if (tail.size() > TAIL) {
					tail.removeFirst();
				}
			}
		}
		TAILS.values().forEach(tail -> tail.removeIf(mark -> now - mark.when > TAIL_TICKS || mark.when > now));
		TAILS.values().removeIf(ArrayDeque::isEmpty);
	}

	/** Keeps the held one where their holder has them, this tick and last, so the view goes smoothly along. */
	private static void follow(Player player, Entity holder, DarktideUnder.Held held) {
		Vec3 at = DarktideUnder.spot(holder, holder.position(), held);
		Vec3 was = DarktideUnder.spot(holder, new Vec3(holder.xo, holder.yo, holder.zo), held);
		player.setPos(at.x, at.y, at.z);
		player.setOldPosAndRot(was, player.yRotO, player.xRotO);
		player.setDeltaMovement(Vec3.ZERO);
		player.resetFallDistance();
	}

	private static void render(LevelRenderContext context) {
		Minecraft minecraft = Minecraft.getInstance();
		ClientLevel level = minecraft.level;
		if (level == null || minecraft.player == null) {
			return;
		}
		float partial = minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(false);
		Vec3 camera = context.levelState().cameraRenderState.pos;
		float time = level.getGameTime() % 4000L + partial;
		for (ArrayDeque<Mark> tail : TAILS.values()) {
			for (Mark mark : tail) {
				float left = 1.0F - Mth.clamp((level.getGameTime() - mark.when + partial) / TAIL_TICKS, 0.0F, 1.0F);
				if (mark.at.distanceToSqr(camera) < RANGE * RANGE) {
					MagicFxClient.drawPool(context.submitNodeCollector(), context.poseStack(), mark.at.subtract(camera).add(0.0, 0.004, 0.0),
						RADIUS * (0.35F + 0.4F * left), DarktideLooks.INK, time, TAIL_SOLID * left);
				}
			}
		}
		for (Player player : level.players()) {
			Long since = player.getAttached(DarktideState.UNDER);
			if (since == null || player.isInWater() || player.distanceToSqr(camera) > RANGE * RANGE) {
				continue;
			}
			// it opens as they go down, and never quite lies still
			float open = Mth.clamp((level.getGameTime() - since + partial) / (DarktideUnder.SINK_TICKS * 0.7F), 0.0F, 1.0F);
			float heave = 1.0F + 0.05F * Mth.sin(time * 0.21F);
			MagicFxClient.drawPool(context.submitNodeCollector(), context.poseStack(), player.getPosition(partial).subtract(camera).add(0.0, 0.01, 0.0),
				RADIUS * heave * open * (2.0F - open), DarktideLooks.INK, time, SOLID);
		}
	}
}

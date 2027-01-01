package com.jaymospowers.power.web;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.Powers;
import com.jaymospowers.core.wounds.Downed;
import com.jaymospowers.power.darktide.DarktideStatus;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Hanging upside down, and webbing up from there. A slinger who holds still on a swing line fixed above them (a
 * ceiling, a branch, an overhang) turns head down for everyone to see ({@link WebPower#UPSIDE}); Jump and Sneak reel
 * them up and down as on any hanging line. While they hang, B on a creature below, in reach, webs it up to the ceiling:
 * <ul>
 * <li><b>Downed</b> (or a corpse): snatched up and stuck flat against the ceiling in cobwebs, until the webs go.</li>
 * <li><b>Standing</b>: hauled up on a line and left hanging upright from the ceiling, wrapped in cobwebs ({@link
 * WebHitches}, {@link WebTraps}); a player so caught can still cut the line by swinging at it.</li>
 * </ul>
 */
public final class WebHanging {
	// ================================================================================================================
	// Tuning
	/** B's reach for a creature below (blocks), and how far above it a ceiling is looked for. */
	static final double REACH = 9.0, CEILING_SCAN = 10.0;
	/** The least height above the ground-floor creature the slinger's anchor must be, and a cooldown (ticks). */
	static final int COOLDOWN = 50;
	/** How long one strung up from the ground is held stunned (ticks). */
	static final int PIN_TICKS = 100;
	/** Hauled up at this speed (blocks/tick); gives up after this many ticks. */
	static final double HAUL_SPEED = 0.55;
	static final int HAUL_GIVE_UP = 60;
	/** An upright catch hangs this far (blocks) under the ceiling; a flat one is pressed to it. */
	static final double UPRIGHT_GAP = 0.5, FLAT_GAP = 0.05;
	/** How long the cobwebs round a catch last (ticks), and how long a flat catch stays stuck. */
	public static final int STUCK_TICKS = 1200;
	static final int WEB_TICKS = 1200;
	/** A catch bigger than this (width x width x height, blocks cubed) is too heavy to haul. */
	static final double MAX_VOLUME = 14.0;
	/** The least a slinger's line must be above them (blocks) for the server to believe they hang from it. */
	static final double MIN_ABOVE = 1.0;
	// ================================================================================================================

	private record Haul(ResourceKey<Level> dimension, UUID target, UUID by, BlockPos ceiling, double ceilingY, boolean flat, int[] age) {
	}

	/** {@code wall}: alive and stuck to a wall, held stunned for as long as the web is on them. */
	private record Stuck(ResourceKey<Level> dimension, UUID target, Vec3 at, long until, boolean wall) {
	}

	/** One being whipped off their feet to where they'll be stuck ({@link #whip}). */
	private record Whip(ServerLevel level, LivingEntity target, Vec3 to, float yaw, int[] age) {
	}

	/** Someone killed where they're to hang: their body is looked for there a moment, and tied. */
	private record Left(ServerLevel level, UUID by, Vec3 at, Vec3 anchor, BlockPos block, Direction face, long until) {
	}

	/** Stuck flat to a wall, back to it: the way out from the wall (a yaw). Drawn so for everyone ({@code client/finisher/ScenePose}). */
	public static final AttachmentType<Float> FLAT = AttachmentRegistry.create(JaymosPowers.id("web_flat"),
		builder -> builder.syncWith(ByteBufCodecs.FLOAT.cast(), AttachmentSyncPredicate.all()));
	/** On one whose weight a web has: taken off as they load, so nobody is left floating by a server that stopped. */
	static final String HELD_TAG = "jaymospowers.web_held";
	/** The tripwire's whip: how far it finds a wall, how fast it goes, and when it gives up (ticks). */
	static final double WHIP_REACH = 7.0, WHIP_SPEED = 0.9;
	/** How long one the tripwire sticks to a wall stays there (ticks): a mob, and a player. */
	static final int WHIPPED_TICKS = 300, WHIPPED_PLAYER = 80;
	static final int WHIP_GIVE_UP = 16, LEFT_TICKS = 20;
	/** How long a line someone killed up there is left on (blocks, to their middle). */
	static final double LEFT_LINE = 1.2;

	private static final List<Haul> HAULS = new ArrayList<>();
	private static final List<Stuck> STUCK = new ArrayList<>();
	private static final List<Whip> WHIPS = new ArrayList<>();
	private static final List<Left> LEFT = new ArrayList<>();
	private static final Map<ServerPlayer, Long> NEXT = new WeakHashMap<>();

	private WebHanging() {
	}

	static void register() {
		ServerPlayNetworking.registerGlobalReceiver(WebNet.Upside.TYPE, (payload, ctx) -> {
			ServerPlayer player = ctx.player();
			if (payload.on() && Powers.has(player, WebPower.INSTANCE) && player.isAlive() && !player.isSpectator() && WebPower.swingingNow(player)
				&& !player.onGround()) {
				player.setAttached(WebPower.UPSIDE, true);
			} else {
				player.removeAttached(WebPower.UPSIDE);
			}
		});
		ServerTickEvents.END_SERVER_TICK.register(WebHanging::tick);
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity.entityTags().contains(HELD_TAG) && !stuck(entity)) {
				free(entity);
			}
		});
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			HAULS.clear();
			STUCK.clear();
			WHIPS.clear();
			LEFT.clear();
		});
	}

	/** Whether {@code player} hangs head down right now. */
	public static boolean hanging(Entity entity) {
		return entity.getAttached(WebPower.UPSIDE) != null;
	}

	/** B while hanging head down: webs up the creature below. True if B was used up by it (so Yank doesn't also go). */
	static boolean webUp(ServerPlayer player) {
		if (!hanging(player)) {
			return false;
		}
		if (!WebPower.swingingNow(player) || player.onGround()) {
			player.removeAttached(WebPower.UPSIDE);
			return false;
		}
		ServerLevel level = player.level();
		long now = level.getGameTime();
		if (NEXT.getOrDefault(player, 0L) > now) {
			return true;
		}
		Entity target = pick(player);
		if (target == null) {
			return false;
		}
		boolean flat = !(target instanceof LivingEntity living) || Downed.isDowned(living) || com.jaymospowers.core.finisher.Finishers.helpless(living);
		// the ceiling over it
		double top = target.getBoundingBox().maxY;
		BlockPos from = BlockPos.containing(target.getX(), top + 0.1, target.getZ());
		BlockPos ceiling = null;
		for (int dy = 0; dy <= CEILING_SCAN; dy++) {
			BlockPos at = from.above(dy);
			if (!level.getBlockState(at).getCollisionShape(level, at).isEmpty()) {
				ceiling = at;
				break;
			}
		}
		if (ceiling == null) {
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.web_up.nothing"));
			return true;
		}
		NEXT.put(player, now + COOLDOWN);
		HAULS.add(new Haul(level.dimension(), target.getUUID(), player.getUUID(), ceiling, ceiling.getY(), flat, new int[1]));
		if (target instanceof Mob mob) {
			mob.getNavigation().stop();
		}
		if (target instanceof LivingEntity living) {
			// webbed up as it goes (Webbed), where it once left a cobweb at its feet
			Webbed.wrap(living, 40);
		} else {
			WebTraps.cling(level, BlockPos.containing(target.getX(), target.getY(), target.getZ()), WebSymbiote.suitShown(player), 40);
		}
		Vec3 from3 = player.getEyePosition();
		Vec3 to3 = target.getBoundingBox().getCenter();
		level.sendParticles(ParticleTypes.ITEM_COBWEB, to3.x, to3.y, to3.z, 14, 0.3, 0.5, 0.3, 0.03);
		level.playSound(null, from3.x, from3.y, from3.z, SoundEvents.FISHING_BOBBER_THROW, SoundSource.PLAYERS, 0.9F, 1.7F);
		level.playSound(null, to3.x, to3.y, to3.z, SoundEvents.LEAD_TIED, SoundSource.PLAYERS, 1.0F, 0.8F);
		player.swing(net.minecraft.world.InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
		return true;
	}

	/** The creature (or corpse) under the crosshair, else the nearest one below in reach. */
	private static @Nullable Entity pick(ServerPlayer player) {
		Entity seen = WebPower.entityInSight(player, REACH);
		if (valid(player, seen)) {
			return seen;
		}
		Entity best = null;
		double bestD = Double.MAX_VALUE;
		AABB box = player.getBoundingBox().inflate(4.0, REACH, 4.0).move(0.0, -REACH * 0.5, 0.0);
		for (Entity e : player.level().getEntities(player, box, e -> valid(player, e))) {
			if (e.getY() >= player.getY()) {
				continue;
			}
			double d = e.distanceToSqr(player);
			if (d < bestD) {
				best = e;
				bestD = d;
			}
		}
		return best;
	}

	private static boolean valid(ServerPlayer player, @Nullable Entity e) {
		if (e == null || e == player || !e.isAlive() || e.isSpectator() || e.hasPassenger(player) || e.getVehicle() != null) {
			return false;
		}
		if (!(e instanceof LivingEntity) && !com.jaymospowers.power.gravity.GravityPower.isCorpse(e)) {
			return false;
		}
		if (e instanceof Player other && !player.canHarmPlayer(other)) {
			return false;
		}
		if (e.getBbWidth() * e.getBbWidth() * e.getBbHeight() > MAX_VOLUME || e.distanceTo(player) > REACH + 2.0) {
			return false;
		}
		return !stuck(e) && !hitched(e);
	}

	private static boolean hitched(Entity e) {
		return e.hasAttached(WebPower.HITCH);
	}

	private static boolean stuck(Entity e) {
		for (Stuck s : STUCK) {
			if (s.target().equals(e.getUUID())) {
				return true;
			}
		}
		for (Haul h : HAULS) {
			if (h.target().equals(e.getUUID())) {
				return true;
			}
		}
		for (Whip w : WHIPS) {
			if (w.target() == e) {
				return true;
			}
		}
		return false;
	}

	/** Whether {@code e} is stuck flat on a ceiling or a wall, or being hauled to one. */
	public static boolean webbedUp(Entity e) {
		return stuck(e);
	}

	private static void tick(MinecraftServer server) {
		// a hanging slinger who no longer has a line out comes upright
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (hanging(player) && (!WebPower.swingingNow(player) || player.onGround() || !player.isAlive())) {
				player.removeAttached(WebPower.UPSIDE);
			}
		}
		for (Iterator<Haul> it = HAULS.iterator(); it.hasNext(); ) {
			Haul haul = it.next();
			ServerLevel level = server.getLevel(haul.dimension());
			Entity target = level == null ? null : level.getEntity(haul.target());
			ServerPlayer by = level == null ? null : level.getServer().getPlayerList().getPlayer(haul.by());
			if (target == null || !target.isAlive() || by == null || haul.age()[0]++ > HAUL_GIVE_UP) {
				it.remove();
				if (target != null) {
					target.setNoGravity(false);
				}
				continue;
			}
			double gap = haul.flat() ? FLAT_GAP : UPRIGHT_GAP;
			double goal = haul.ceilingY() - target.getBbHeight() - gap;
			double rise = goal - target.getY();
			if (rise <= 0.08 || target.getBoundingBox().maxY >= haul.ceilingY() - gap) {
				it.remove();
				arrive(level, by, target, haul);
				continue;
			}
			target.setNoGravity(true);
			Vec3 v = new Vec3(0.0, Math.min(HAUL_SPEED, rise), 0.0);
			target.setDeltaMovement(v);
			target.needsSync = true;
			target.syncVelocity = true;
			if (target instanceof ServerPlayer sp) {
				ServerPlayNetworking.send(sp, new WebNet.Nudge(v));
			}
			if (target instanceof Mob mob) {
				mob.getNavigation().stop();
			}
			if (target instanceof LivingEntity living) {
				DarktideStatus.stun(living, 10);
			}
			if (level.getGameTime() % 3 == 0) {
				Vec3 at = target.getBoundingBox().getCenter();
				level.sendParticles(ParticleTypes.ITEM_COBWEB, at.x, at.y, at.z, 2, 0.2, 0.4, 0.2, 0.01);
			}
		}
		if (!WHIPS.isEmpty()) {
			WHIPS.removeIf(WebHanging::whipped);
		}
		if (!LEFT.isEmpty()) {
			LEFT.removeIf(WebHanging::tied);
		}
		for (Iterator<Stuck> it = STUCK.iterator(); it.hasNext(); ) {
			Stuck s = it.next();
			ServerLevel level = server.getLevel(s.dimension());
			Entity target = level == null ? null : level.getEntity(s.target());
			if (target == null || !target.isAlive() || level.getGameTime() >= s.until() || s.wall() && !Webbed.held((LivingEntity) target)) {
				it.remove();
				if (target != null) {
					free(target);
				}
				continue;
			}
			// pinned flat where it was stuck
			hold(target);
			if (s.wall()) {
				DarktideStatus.stun((LivingEntity) target, 10);
				target.resetFallDistance();
			}
			target.setDeltaMovement(Vec3.ZERO);
			if (target.position().distanceToSqr(s.at()) > 0.01) {
				target.setPos(s.at());
			}
			if (target instanceof ServerPlayer sp && level.getGameTime() % 4 == 0) {
				ServerPlayNetworking.send(sp, new WebNet.Nudge(Vec3.ZERO));
			}
		}
	}

	private static void hold(Entity target) {
		target.setNoGravity(true);
		target.addTag(HELD_TAG);
	}

	private static void free(Entity target) {
		target.setNoGravity(false);
		target.removeTag(HELD_TAG);
		target.removeAttached(FLAT);
	}

	/** {@code body} stuck flat to a wall for {@code ticks}, its feet at {@code at}, {@code yaw} the way out from the wall. */
	public static void stick(ServerLevel level, LivingEntity body, Vec3 at, float yaw, int ticks) {
		STUCK.removeIf(s -> s.target().equals(body.getUUID()));
		Webbed.wrap(body, ticks, 2);
		place(body, at);
		if (!Webbed.held(body)) {
			// (burnt off them as it went on)
			free(body);
			return;
		}
		hold(body);
		if (body instanceof Player || WebFinishers.fits(body)) {
			body.setAttached(FLAT, yaw);
		}
		STUCK.add(new Stuck(level.dimension(), body.getUUID(), at, level.getGameTime() + ticks, true));
		DarktideStatus.stun(body, 10);
		WebFear.strungUp(level, body);
	}

	private static void place(LivingEntity body, Vec3 at) {
		if (body instanceof ServerPlayer player) {
			player.teleportTo(player.level(), at.x, at.y, at.z, java.util.Set.of(), player.getYRot(), player.getXRot(), false);
		} else {
			body.setPos(at);
			body.setDeltaMovement(Vec3.ZERO);
			body.needsSync = true;
		}
	}

	/** {@code body} left hanging upright from the ceiling, out of it for as long as the web holds. */
	public static void hang(ServerLevel level, ServerPlayer by, LivingEntity body, Vec3 anchor, BlockPos block) {
		free(body);
		WebHitches.hitch(level, by, body, anchor, block, Direction.DOWN);
		Webbed.wrap(body, WEB_TICKS, 2);
		DarktideStatus.stun(body, WEB_TICKS);
		WebFear.strungUp(level, body);
	}

	/** {@code body} has just been killed where it's to hang: what it leaves is tied there by a line. */
	public static void hangBody(ServerLevel level, ServerPlayer by, LivingEntity body, Vec3 anchor, BlockPos block, Direction face) {
		free(body);
		LEFT.add(new Left(level, by.getUUID(), body.position(), anchor, block, face, level.getGameTime() + LEFT_TICKS));
		WebFear.strungUp(level, body);
	}

	/** Looks for the body {@code left} speaks of; true once there's nothing more to do about it. */
	private static boolean tied(Left left) {
		ServerPlayer by = left.level().getServer().getPlayerList().getPlayer(left.by());
		if (by == null || left.level().getGameTime() > left.until()) {
			return true;
		}
		for (Entity corpse : left.level().getEntities((Entity) null, AABB.ofSize(left.at().add(0.0, 0.9, 0.0), 2.4, 3.0, 2.4),
			e -> e.tickCount <= LEFT_TICKS && com.jaymospowers.power.gravity.GravityPower.isCorpse(e) && !hitched(e))) {
			WebHitches.hitch(left.level(), by, corpse, left.anchor(), left.block(), left.face(), LEFT_LINE);
			return true;
		}
		return false;
	}

	/**
	 * {@code caught} whipped off their feet to the nearest wall and stuck there for {@code ticks}, or hauled up to hang if
	 * there's none near ({@code by} is who strung the line, null if they're away). False if they're too big for it, or
	 * there's nothing to stick them to.
	 */
	static boolean whip(ServerLevel level, LivingEntity caught, @Nullable ServerPlayer by) {
		if (caught.getBbWidth() * caught.getBbWidth() * caught.getBbHeight() > MAX_VOLUME || com.jaymospowers.core.wounds.Mortality.boss(caught)
			|| caught.isPassenger() || caught.isVehicle() || stuck(caught) || hitched(caught)) {
			return false;
		}
		Vec3 best = null;
		float yaw = 0.0F;
		double out = caught.getBbWidth() * 0.5 + 0.03, near = WHIP_REACH;
		for (Direction way : Direction.Plane.HORIZONTAL) {
			Vec3 dir = way.getUnitVec3(), low = caught.position().add(0.0, 0.5, 0.0);
			var hit = level.clip(new net.minecraft.world.level.ClipContext(low, low.add(dir.scale(WHIP_REACH)), net.minecraft.world.level.ClipContext.Block.COLLIDER,
				net.minecraft.world.level.ClipContext.Fluid.NONE, caught));
			double off = hit.getLocation().distanceTo(low);
			if (hit.getType() == net.minecraft.world.phys.HitResult.Type.MISS || off >= near) {
				continue;
			}
			for (double up : new double[] {0.7, 0.35, 0.0}) {
				// (off their feet if there's room, and wall behind the head as well as the heels)
				Vec3 at = caught.position().add(dir.scale(off - out)).add(0.0, up, 0.0), head = at.add(0.0, caught.getBbHeight() * 0.85, 0.0);
				var high = level.clip(new net.minecraft.world.level.ClipContext(head, head.add(dir.scale(out + 0.15)), net.minecraft.world.level.ClipContext.Block.COLLIDER,
					net.minecraft.world.level.ClipContext.Fluid.NONE, caught));
				if (high.getType() != net.minecraft.world.phys.HitResult.Type.MISS && level.noBlockCollision(caught, caught.getBoundingBox().move(at.subtract(caught.position())))) {
					best = at;
					near = off;
					yaw = way.getOpposite().toYRot();
					break;
				}
			}
		}
		if (best != null) {
			WHIPS.add(new Whip(level, caught, best, yaw, new int[1]));
			return true;
		}
		BlockPos from = BlockPos.containing(caught.getX(), caught.getBoundingBox().maxY + 0.1, caught.getZ());
		for (int dy = 1; by != null && dy <= CEILING_SCAN; dy++) {
			BlockPos at = from.above(dy);
			if (!level.getBlockState(at).getCollisionShape(level, at).isEmpty()) {
				HAULS.add(new Haul(level.dimension(), caught.getUUID(), by.getUUID(), at, at.getY(), false, new int[1]));
				return true;
			}
		}
		return false;
	}

	/** One tick of a whip: on towards the wall, and stuck to it. True once it's over. */
	private static boolean whipped(Whip whip) {
		LivingEntity target = whip.target();
		if (!target.isAlive() || target.isRemoved() || target.level() != whip.level()) {
			return true;
		}
		Vec3 left = whip.to().subtract(target.position());
		if (left.length() <= WHIP_SPEED || whip.age()[0]++ > WHIP_GIVE_UP) {
			if (left.length() > WHIP_SPEED * 2.0) {
				// (something in the way: dropped where they are, webbed all the same)
				return true;
			}
			stick(whip.level(), target, whip.to(), whip.yaw(), target instanceof Player ? WHIPPED_PLAYER : WHIPPED_TICKS);
			whip.level().playSound(null, whip.to().x, whip.to().y, whip.to().z, SoundEvents.SLIME_BLOCK_PLACE, SoundSource.PLAYERS, 1.2F, 0.6F);
			whip.level().sendParticles(ParticleTypes.ITEM_COBWEB, whip.to().x, whip.to().y + 0.9, whip.to().z, 20, 0.3, 0.5, 0.3, 0.05);
			return true;
		}
		Vec3 v = left.normalize().scale(WHIP_SPEED);
		target.setDeltaMovement(v);
		target.needsSync = true;
		target.syncVelocity = true;
		target.resetFallDistance();
		if (target instanceof ServerPlayer player) {
			ServerPlayNetworking.send(player, new WebNet.Nudge(v));
		}
		DarktideStatus.stun(target, 10);
		return false;
	}

	/** The catch has reached the ceiling: stuck flat in cobwebs, or left on a line, hanging upright. */
	private static void arrive(ServerLevel level, ServerPlayer by, Entity target, Haul haul) {
		boolean dark = WebSymbiote.suitShown(by);
		com.jaymospowers.core.trials.PowerTrials.count(by, "web.string_up", 1);
		target.setDeltaMovement(Vec3.ZERO);
		target.setNoGravity(false);
		Vec3 anchor = new Vec3(target.getX(), haul.ceilingY(), target.getZ());
		if (haul.flat()) {
			target.setNoGravity(true);
			STUCK.add(new Stuck(haul.dimension(), target.getUUID(), target.position(), level.getGameTime() + STUCK_TICKS, false));
			web(level, target, dark, WEB_TICKS);
		} else if (target instanceof LivingEntity living) {
			WebHitches.hitch(level, by, living, anchor, haul.ceiling(), Direction.DOWN);
			WebTraps.ensnare(level, living, WebBall.SLOWNESS_AMPLIFIER, WebBall.SLOWNESS_MAX_TICKS, dark);
			DarktideStatus.stun(living, PIN_TICKS);
			web(level, target, dark, WEB_TICKS);
		}
		WebFear.strungUp(level, target);
		Vec3 at = target.getBoundingBox().getCenter();
		level.sendParticles(dark ? WebSymbiote.dust(1.4F) : ParticleTypes.ITEM_COBWEB, at.x, at.y, at.z, 26, 0.4, 0.6, 0.4, 0.05);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.COBWEB_PLACE, SoundSource.PLAYERS, 1.2F, 0.6F);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.SLIME_BLOCK_PLACE, SoundSource.PLAYERS, 1.0F, 0.7F);
	}

	/**
	 * The catch is webbed up: a layer more web on anything living ({@link Webbed}, drawn wrapped round it), holding
	 * {@code ticks}; anything else, cobwebs in every open cell it fills, and round it.
	 */
	static void web(ServerLevel level, Entity target, boolean dark, int ticks) {
		if (target instanceof LivingEntity living) {
			Webbed.wrap(living, ticks);
			return;
		}
		AABB box = target.getBoundingBox();
		for (BlockPos pos : BlockPos.betweenClosed(BlockPos.containing(box.minX - 0.3, box.minY, box.minZ - 0.3),
			BlockPos.containing(box.maxX + 0.3, box.maxY, box.maxZ + 0.3))) {
			WebTraps.cling(level, pos.immutable(), dark, ticks);
		}
	}
}

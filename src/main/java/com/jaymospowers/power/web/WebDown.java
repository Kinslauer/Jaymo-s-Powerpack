package com.jaymospowers.power.web;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.Carry;
import com.jaymospowers.core.Roads;
import com.jaymospowers.core.wounds.Downed;
import com.jaymospowers.core.wounds.Mortality;
import com.jaymospowers.core.wounds.Tripped;
import com.jaymospowers.power.darktide.DarktideStatus;
import io.netty.buffer.ByteBuf;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Webbed to the ground (Andy, 2026-12-31: "the slinger should web them onto the ground, taking them out of the fight ...
 * leaving downed or tripped enemies prone to it"): a web shot, web bomb or cocoon that lands on a foe already lying there
 * (downed, tripped or limp in Kitchen's ragdoll) straps it to the floor. It wears every layer of {@link Webbed} at once and
 * stays down as long as any of them holds, neither getting up, crawling nor fighting from the floor. Whatever frees a body of
 * web frees it: a blade's cuts, fire, or the web wearing out ({@link #HOLD_TICKS}). Yanked, dragged or thrown off its spot, it
 * tears loose ({@link #tear}). Never a player (being floored and then webbed there would leave them nothing to do), a boss,
 * anything too big, a pet, or a friend of whoever's web it is.
 */
public final class WebDown {
	/** How long the top layer holds (ticks); the ones under it add {@link Webbed#UNDER_TICKS_MOB} each. */
	public static final int HOLD_TICKS = 400;
	/** Moved this far from where it was strapped down (blocks), it has torn loose. */
	static final double TORN = 1.5;
	/** The straps over it, and how far out from its middle each is stuck to the floor (blocks). */
	static final int STRAPS = 3;
	static final double REACH = 0.85;
	/** How far from its feet the middle of a body lying at full length is (blocks). */
	private static final double HALF_LENGTH = 0.85;
	/** Torn loose, a shred of web still clings this long (ticks): a tap of Yank can follow with the rising kick. */
	static final int SHRED_TICKS = 20;
	/** How often a tripped one's stun is put on again (ticks). */
	private static final int STUN_EVERY = 10;

	/** The straps, for everyone to draw: the body's middle, where each end is stuck (two by two, either side of it), and whether it's the suit's black web. */
	public record Straps(Vec3 middle, List<Vec3> ends, boolean dark) {
		public static final StreamCodec<ByteBuf, Straps> STREAM_CODEC = StreamCodec.composite(Vec3.STREAM_CODEC, Straps::middle,
			Vec3.STREAM_CODEC.apply(ByteBufCodecs.list(STRAPS * 2)), Straps::ends, ByteBufCodecs.BOOL, Straps::dark, Straps::new);
	}

	/** On a body webbed to the ground. Synced to everyone, not saved: a reload leaves it webbed, but free to get up. */
	public static final AttachmentType<Straps> STRAPPED = AttachmentRegistry.create(JaymosPowers.id("webbed_down"),
		builder -> builder.syncWith(Straps.STREAM_CODEC, AttachmentSyncPredicate.all()));

	/** Where a body lay as it was strapped down, and the trip it was down from, if it was one. */
	private record Hold(Vec3 at, Tripped.@Nullable Trip trip) {
	}

	private static final Map<LivingEntity, Hold> HELD = new IdentityHashMap<>();

	/** Bodies that came into a level since the last tick. */
	private static final List<Mob> ARRIVED = new ArrayList<>();

	private WebDown() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(server -> tick());
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			HELD.clear();
			ARRIVED.clear();
		});
		// (through a portal it's a new body, and nothing holds that one: the straps copied onto it come off, looked at a tick
		// after it arrives, when they have been)
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity instanceof Mob body) {
				ARRIVED.add(body);
			}
		});
	}

	/** Whether {@code body} is webbed to the ground (either side). */
	public static boolean held(Entity body) {
		return body.getAttached(STRAPPED) != null && (body.level().isClientSide() || body instanceof LivingEntity living && HELD.containsKey(living));
	}

	/** Whether {@code body} lies on the ground: downed, tripped or limp, with a floor under it (not stuck up on a ceiling, nor falling). */
	static boolean lying(LivingEntity body) {
		if (KitchenCompat.limpMob(body)) {
			return body.onGround();
		}
		return (Downed.isDowned(body) || Tripped.tripped(body)) && !body.level().noCollision(body, body.getBoundingBox().expandTowards(0.0, -0.3, 0.0));
	}

	/** {@code owner}'s web (null: nobody's) landed on {@code target}: straps it down if it's lying there. False if it isn't, or can't be. */
	static boolean stick(ServerLevel level, LivingEntity target, @Nullable Entity owner, boolean dark) {
		if (!(target instanceof Mob mob) || !target.isAlive() || !lying(target) || Mortality.boss(target) || !WebHaul.haulable(target)
			|| target.isPassenger() || target.isInWater() || Carry.isCarried(target) || KitchenCompat.heldLimp(target)
			|| target instanceof OwnableEntity pet && pet.getOwnerReference() != null || owner instanceof Player player && Roads.friend(player, target)) {
			return false;
		}
		if (!Webbed.wrap(target, HOLD_TICKS, Webbed.MOST)) {
			// (alight, an Emberborn, or only just torn free of the last)
			return false;
		}
		mob.getNavigation().stop();
		WebShotAim.lose(mob);
		Vec3 middle = middle(target);
		if (HELD.putIfAbsent(target, new Hold(target.position(), target.getAttached(Tripped.TRIP))) == null || target.getAttached(STRAPPED) == null) {
			target.setAttached(STRAPPED, new Straps(middle, ends(level, target, middle), dark));
		}
		hold(mob);
		level.sendParticles(dark ? WebSymbiote.dust(1.4F) : ParticleTypes.ITEM_COBWEB, middle.x, middle.y + 0.2, middle.z, 26, 0.6, 0.12, 0.6, 0.02);
		level.playSound(null, middle.x, middle.y, middle.z, SoundEvents.COBWEB_PLACE, SoundSource.PLAYERS, 1.0F, 0.6F);
		level.playSound(null, middle.x, middle.y, middle.z, SoundEvents.SLIME_BLOCK_PLACE, SoundSource.PLAYERS, 0.8F, 0.7F);
		return true;
	}

	/** The middle of the body as it's seen lying, on the floor. */
	private static Vec3 middle(LivingEntity body) {
		if (KitchenCompat.limpMob(body)) {
			// (its ragdoll's own middle is where it stands)
			return body.position();
		}
		Tripped.Trip trip = body.getAttached(Tripped.TRIP);
		float head = trip == null ? com.jaymospowers.core.wounds.DownedLie.lies(body)[1] : body.yBodyRot + (trip.back() ? 180.0F : 0.0F);
		Vec3 along = Vec3.directionFromRotation(0.0F, head).scale(HALF_LENGTH * body.getScale());
		// (lying up against a wall, no further than the wall)
		Vec3 from = body.position().add(0.0, 0.3, 0.0);
		BlockHitResult wall = body.level().clip(new ClipContext(from, from.add(along), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, body));
		if (wall.getType() == HitResult.Type.BLOCK) {
			along = along.scale(Math.max(0.0, wall.getLocation().distanceTo(from) / along.length() - 0.3));
		}
		return body.position().add(along);
	}

	private static List<Vec3> ends(ServerLevel level, LivingEntity body, Vec3 middle) {
		List<Vec3> ends = new ArrayList<>();
		double turn = body.getRandom().nextDouble() * Math.PI;
		for (int i = 0; i < STRAPS; i++) {
			double angle = turn + i * Math.PI / STRAPS;
			Vec3 out = new Vec3(Math.cos(angle), 0.0, Math.sin(angle)).scale(REACH);
			ends.add(floor(level, body, middle, middle.add(out)));
			ends.add(floor(level, body, middle, middle.subtract(out)));
		}
		return ends;
	}

	/** The floor at {@code at}, or the face of whatever stands between it and {@code middle}. */
	private static Vec3 floor(ServerLevel level, LivingEntity body, Vec3 middle, Vec3 at) {
		Vec3 over = middle.add(0.0, 0.5, 0.0), out = at.add(0.0, 0.5, 0.0);
		BlockHitResult side = level.clip(new ClipContext(over, out, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, body));
		if (side.getType() == HitResult.Type.BLOCK) {
			return side.getLocation();
		}
		BlockHitResult down = level.clip(new ClipContext(out, out.subtract(0.0, 2.0, 0.0), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, body));
		return down.getType() == HitResult.Type.BLOCK ? down.getLocation().add(0.0, 0.02, 0.0) : at;
	}

	private static void tick() {
		if (!ARRIVED.isEmpty()) {
			for (Mob body : ARRIVED) {
				if (body.hasAttached(STRAPPED) && !HELD.containsKey(body)) {
					body.removeAttached(STRAPPED);
				}
			}
			ARRIVED.clear();
		}
		for (Iterator<Map.Entry<LivingEntity, Hold>> it = HELD.entrySet().iterator(); it.hasNext(); ) {
			Map.Entry<LivingEntity, Hold> entry = it.next();
			LivingEntity body = entry.getKey();
			// (taken now: once removed, this map's entry can't be read)
			Hold hold = entry.getValue();
			boolean here = !body.isRemoved() && body.isAlive();
			if (here && Webbed.layers(body) > 0 && !Carry.isCarried(body) && !KitchenCompat.heldLimp(body)
				&& body.position().distanceToSqr(hold.at()) <= TORN * TORN && hold((Mob) body)) {
				continue;
			}
			it.remove();
			freed(body, hold);
		}
	}

	/** {@code body} is pulled, thrown or carried off the ground it was webbed to: loose, with only a shred of web left on it. */
	static void tear(LivingEntity body) {
		Hold hold = HELD.remove(body);
		if (hold != null) {
			freed(body, hold);
		}
	}

	private static void freed(LivingEntity body, Hold hold) {
		body.removeAttached(STRAPPED);
		if (body.isRemoved() || !body.isAlive()) {
			return;
		}
		KitchenCompat.keepLimp((Mob) body, false);
		Tripped.release(body, hold.trip());
		if (body.level() instanceof ServerLevel level) {
			Webbed.loosen(level, body, SHRED_TICKS);
		}
	}

	/** One tick more on the ground, however it came to lie there. False if it's on its feet after all. */
	private static boolean hold(Mob body) {
		if (KitchenCompat.keepLimp(body, true) || Downed.isDowned(body)) {
			// (the downed ask {@link #held} themselves: Downed.step)
			return true;
		}
		if (!Tripped.keep(body)) {
			return false;
		}
		if (body.tickCount % STUN_EVERY == 0) {
			DarktideStatus.stun(body, STUN_EVERY + Tripped.GET_UP_TICKS);
		}
		return true;
	}
}

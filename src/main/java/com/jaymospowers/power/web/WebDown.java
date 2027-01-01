package com.jaymospowers.power.web;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.Carry;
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
import net.minecraft.world.entity.TamableAnimal;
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
 * web frees it: a blade's cuts, fire, or the web wearing out ({@link #HOLD_TICKS}). Dragged or thrown off its spot, it tears
 * loose. Never a player (being floored and then webbed there would leave them nothing to do), a boss, or anything too big.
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
	/** How often a tripped one's stun is put on again (ticks). */
	private static final int STUN_EVERY = 10;

	/** The straps, for everyone to draw: where each end is stuck (two by two, either side of the body), and whether it's the suit's black web. */
	public record Straps(List<Vec3> ends, boolean dark) {
		public static final StreamCodec<ByteBuf, Straps> STREAM_CODEC = StreamCodec.composite(
			Vec3.STREAM_CODEC.apply(ByteBufCodecs.list(STRAPS * 2)), Straps::ends, ByteBufCodecs.BOOL, Straps::dark, Straps::new);
	}

	/** On a body webbed to the ground. Synced to everyone, not saved: a reload leaves it webbed, but free to get up. */
	public static final AttachmentType<Straps> STRAPPED = AttachmentRegistry.create(JaymosPowers.id("webbed_down"),
		builder -> builder.syncWith(Straps.STREAM_CODEC, AttachmentSyncPredicate.all()));

	/** Who is webbed down, and where they lay as it was done. */
	private static final Map<LivingEntity, Vec3> HELD = new IdentityHashMap<>();

	private WebDown() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(server -> tick());
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> HELD.clear());
	}

	/** Whether {@code body} is webbed to the ground. */
	public static boolean held(Entity body) {
		return body.getAttached(STRAPPED) != null;
	}

	/** Whether {@code body} lies on the ground: downed, tripped, or limp and come to land. */
	static boolean lying(LivingEntity body) {
		return Downed.isDowned(body) || Tripped.tripped(body) || KitchenCompat.limpMob(body) && body.onGround();
	}

	/** {@code owner}'s web (null: nobody's) landed on {@code target}: straps it down if it's lying there. False if it isn't, or can't be. */
	static boolean stick(ServerLevel level, LivingEntity target, @Nullable Entity owner, boolean dark) {
		if (!(target instanceof Mob mob) || !target.isAlive() || !lying(target) || Mortality.boss(target) || !WebHaul.haulable(target)
			|| target.isPassenger() || target.isInWater() || Carry.isCarried(target) || KitchenCompat.heldLimp(target)
			|| target instanceof TamableAnimal pet && owner instanceof LivingEntity master && pet.isOwnedBy(master)) {
			return false;
		}
		if (!Webbed.wrap(target, HOLD_TICKS, Webbed.MOST)) {
			// (alight, an Emberborn, or only just torn free of the last)
			return false;
		}
		mob.getNavigation().stop();
		mob.setTarget(null);
		Vec3 middle = middle(target);
		if (HELD.put(target, target.position()) == null || target.getAttached(STRAPPED) == null) {
			target.setAttached(STRAPPED, new Straps(ends(level, target, middle), dark));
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
		return body.position().add(Vec3.directionFromRotation(0.0F, head).scale(HALF_LENGTH * body.getScale()));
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
		for (Iterator<Map.Entry<LivingEntity, Vec3>> it = HELD.entrySet().iterator(); it.hasNext(); ) {
			Map.Entry<LivingEntity, Vec3> entry = it.next();
			LivingEntity body = entry.getKey();
			boolean here = !body.isRemoved() && body.isAlive();
			if (here && Webbed.layers(body) > 0 && !Carry.isCarried(body) && !KitchenCompat.heldLimp(body)
				&& body.position().distanceToSqr(entry.getValue()) <= TORN * TORN && hold((Mob) body)) {
				continue;
			}
			it.remove();
			body.removeAttached(STRAPPED);
			if (here) {
				KitchenCompat.keepLimp((Mob) body, false);
				Tripped.release(body);
			}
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

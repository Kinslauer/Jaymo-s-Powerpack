package com.jaymoskitchen.ragdoll;

import com.jaymoskitchen.JaymosKitchen;
import io.netty.buffer.ByteBuf;
import java.util.Map;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;

/**
 * Getting back up off the ground with weight, instead of standing straight up. Andy (2026-12-02, a clip of shotgunned
 * zombies in a car park): "this is the kind of get up animation i want, these enemies have real weight to their
 * animation". A body knocked down (a limp ragdoll, Powers' downed, tripped or swept) gets up over {@link #ticks}: on its
 * back it first rolls over onto its belly, then it plants its hands and pushes up (sagging once before it heaves), draws
 * its knees under it onto all fours, comes up onto one knee with a hand on it, gathers itself, leans over the knee and
 * heaves up onto its feet, and stands swaying and staggering a step before it has its balance. Every client draws it from
 * the synced {@link Rise} ({@code client/ragdoll/RisePose}).
 * <p>
 * While it rises a mob has no mind (no goals, no walking, no attacks: {@code LimpMobAiMixin}) and a player doesn't steer
 * ({@code LimpInputMixin}). A blow can still put it straight back down. Bodies not built like a person (an animal on its
 * side) scramble up in a shorter rise of their own.
 */
public final class GetUp {
	/** A person's rise from the belly (ticks), and the roll over first when it lies on its back. */
	public static final int PERSON_TICKS = 46, ROLL_TICKS = 14;
	/** Any other body's scramble up (ticks). */
	public static final int OTHER_TICKS = 24;
	/** A player still crawling or lying this long into the rise (ticks) has been kept down by something else: it's let go. */
	private static final int CRAWL_GRACE = 3;

	/** A hurried rise (Shift or the roll key pressed while down, {@link #hurry}) takes this share of the time. */
	public static final float QUICK = 0.5F;

	/**
	 * A rise: the game time it began, the body built like a person, lying face up (a person; another body: its right side
	 * up), the way the head points (degrees, a Minecraft yaw; the body ends up facing it, or turns to the entity's own
	 * facing as it stands), and hurried ({@link #QUICK} of the time).
	 */
	public record Rise(long start, boolean person, boolean faceUp, float yaw, boolean quick) {
		public static final StreamCodec<ByteBuf, Rise> CODEC = StreamCodec.composite(
			ByteBufCodecs.VAR_LONG, Rise::start,
			ByteBufCodecs.BOOL, Rise::person,
			ByteBufCodecs.BOOL, Rise::faceUp,
			ByteBufCodecs.FLOAT, Rise::yaw,
			ByteBufCodecs.BOOL, Rise::quick,
			Rise::new);

		public Rise(long start, boolean person, boolean faceUp, float yaw) {
			this(start, person, faceUp, yaw, false);
		}

		/** How long it takes in all (ticks). */
		public int ticks() {
			return pace(!this.person ? OTHER_TICKS : this.faceUp ? PERSON_TICKS + ROLL_TICKS : PERSON_TICKS);
		}

		/** The roll over onto the belly first (ticks; none if it lies face down, or isn't a person). */
		public int rollTicks() {
			return this.person && this.faceUp ? pace(ROLL_TICKS) : 0;
		}

		private int pace(int ticks) {
			return this.quick ? Math.max(1, Math.round(ticks * QUICK)) : ticks;
		}

		/**
		 * The same rise hurried from {@code now}: as far along as it was, the rest at {@link #QUICK} of the time. Itself if
		 * it's hurried already.
		 */
		public Rise hurried(long now) {
			if (this.quick) {
				return this;
			}
			Rise quick = new Rise(this.start, this.person, this.faceUp, this.yaw, true);
			long age = Math.max(0L, now - this.start);
			long scaled = Math.round(age * (double) quick.ticks() / this.ticks());
			return new Rise(now - scaled, this.person, this.faceUp, this.yaw, true);
		}
	}

	/** On a body getting up. Synced to everyone, not saved (a reload stands it up). */
	public static final AttachmentType<Rise> RISE = AttachmentRegistry.create(JaymosKitchen.id("getting_up"),
		builder -> builder.syncWith(Rise.CODEC.cast(), AttachmentSyncPredicate.all()));

	/** Server: everyone rising now. */
	private static final Map<LivingEntity, Boolean> RISING = new WeakHashMap<>();

	private GetUp() {
	}

	public static void register() {
		ServerTickEvents.END_SERVER_TICK.register(GetUp::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> RISING.clear());
	}

	/**
	 * Starts {@code body} getting up where it lies: {@code faceUp} (a person on its back; anything else, its right side
	 * up), its head pointing {@code headYaw}. A person is taken to be one if Kitchen's ragdoll would rig it as one. A mob
	 * is turned to face the way its head points, so it stands up facing it. False if it can't (dead, riding, gone).
	 */
	public static boolean start(LivingEntity body, boolean faceUp, float headYaw) {
		if (!(body.level() instanceof ServerLevel level) || !body.isAlive() || body.isPassenger() || body.isSpectator() || body.isInWater()) {
			return false;
		}
		boolean person = body instanceof Player || MobRagdolls.humanoid(body);
		if (body instanceof Mob mob) {
			mob.setYRot(headYaw);
			mob.setYBodyRot(headYaw);
			mob.setYHeadRot(headYaw);
			still(mob);
		}
		body.setAttached(RISE, new Rise(level.getGameTime(), person, faceUp, headYaw));
		RISING.put(body, Boolean.TRUE);
		// the scrape and the effort of it
		level.playSound(null, body.getX(), body.getY(), body.getZ(), SoundEvents.ARMOR_EQUIP_GENERIC.value(), SoundSource.NEUTRAL, 0.5F, 0.7F);
		return true;
	}

	/** The rise {@code entity} is in now, or null. */
	public static @Nullable Rise of(Entity entity) {
		Rise rise = entity.getAttached(RISE);
		if (rise == null) {
			return null;
		}
		long age = entity.level().getGameTime() - rise.start();
		return age < 0 || age >= rise.ticks() ? null : rise;
	}

	/** Whether {@code entity} is getting up just now (held: no mind, no walking of its own). */
	public static boolean rising(Entity entity) {
		return of(entity) != null;
	}

	/** Stops a rise outright (knocked back down, or something else has the body now). */
	public static void clear(Entity entity) {
		if (entity.hasAttached(RISE)) {
			entity.removeAttached(RISE);
		}
		if (entity instanceof LivingEntity living) {
			RISING.remove(living);
		}
	}

	/**
	 * Andy (Vanilla+, 2026-12-11): "when knocked down, a roll or pressing shift should get you to your feet quicker". A
	 * player getting up who presses either hurries the rest of it ({@link Rise#hurried}).
	 */
	public static void hurry(LivingEntity body) {
		Rise rise = of(body);
		if (rise != null && !rise.quick()) {
			body.setAttached(RISE, rise.hurried(body.level().getGameTime()));
		}
	}

	private static void still(Mob mob) {
		mob.getNavigation().stop();
		mob.setJumping(false);
		mob.setXxa(0.0F);
		mob.setZza(0.0F);
		mob.setSpeed(0.0F);
	}

	private static void tick(MinecraftServer server) {
		if (RISING.isEmpty()) {
			return;
		}
		var it = RISING.keySet().iterator();
		while (it.hasNext()) {
			LivingEntity body = it.next();
			Rise rise = body.getAttached(RISE);
			boolean over = rise == null || body.isRemoved() || !body.isAlive() || body.isPassenger()
				|| body.level().getGameTime() - rise.start() >= rise.ticks();
			if (!over && body.level().getGameTime() - rise.start() > CRAWL_GRACE) {
				// limp again, or crawling, downed or carried in another mod's hold: that has the body now
				over = MobRagdolls.isLimp(body) || LivingRagdolls.isLimp(body)
					|| body instanceof Player && body.getPose() == Pose.SWIMMING && !body.isInWater()
					|| body.entityTags().contains("jaymospowers_downed");
			}
			if (over) {
				it.remove();
				if (body.hasAttached(RISE)) {
					body.removeAttached(RISE);
				}
			} else if (body instanceof Mob mob) {
				still(mob);
			}
		}
	}
}

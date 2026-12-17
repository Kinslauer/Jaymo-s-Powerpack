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
 * <p>
 * Andy (2026-12-12): "our tekken getup option work should extend to players too ... it should actually let me roll
 * straight to my feet, and the other options as well". A player down picks how they get up ({@link #choose}, the keys in
 * {@code LimpController}), the same ground options a downed NPC has in Jaymo's Powers ({@code DownedFight}): up behind
 * their guard ({@link #GUARD}), or up with a low kick at the shins, a middle kick or a spring kick ({@link #LOW},
 * {@link #MID}, {@link #SPRING}); or they stay down and kick from the floor ({@link RiseMoves#floorKick}). The blows
 * themselves are {@link RiseMoves}. The roll to the feet is the pack's own dodge (Alt): Andy, "the alt dodge should be what
 * plays so it doesnt overlap", so the dodge key stands them up at once ({@link #STAND}) and the dodge plays from there.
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

	// ---- a player's ground options (Rise#option) ----
	/**
	 * The plain rise (hurried or not), up behind the guard, up with a low, a middle or a spring kick. {@link #STAND} is no
	 * rise: stood up at once for the dodge to take over ({@link #choose}).
	 */
	public static final int PLAIN = 0, STAND = 1, GUARD = 2, LOW = 3, MID = 4, SPRING = 5;
	/** A stand asked for while still limp counts for the getting up that follows within this long (ticks). */
	static final int STAND_WAIT = 40;
	/** A quick turn over first (ticks): onto the belly for the guard and the knee kicks, onto the back for the spring kick. */
	public static final int TURN_TICKS = 6;
	/** Up behind the guard (ticks). */
	public static final int GUARD_TICKS = 20;
	/** The knee kicks: up onto one knee (ticks), then the low kick and the stand after it, or the stand and the middle kick. */
	public static final int KNEE_TICKS = 10, LOW_KICK_TICKS = 9, LOW_UP_TICKS = 7, MID_STAND_TICKS = 6, MID_KICK_TICKS = 9;
	/** The spring kick off the back (ticks). */
	public static final int SPRING_TICKS = 16;
	/** How far into its kick (ticks) each kick lands: the low, the middle, the spring. */
	public static final int LOW_LANDS = 5, MID_LANDS = 4, SPRING_LANDS = 9;
	/**
	 * How far into a plain rise (its share from the belly, {@link Rise#up}) the ground options can still be chosen: the
	 * spring kick only while still near the ground, the knee kicks before the knee, the guard until nearly up.
	 */
	static final float LOW_CHOICE = 0.25F, KNEE_CHOICE = 0.55F, GUARD_CHOICE = 0.8F;
	/** A hoisted rise can still turn into a ground option until this share of it (the limbs planted, not yet lifting). */
	static final float HOIST_CHOICE = 0.2F;

	// ---- hoisted up by limbs of one's own (Rise#lift) ----
	/**
	 * Andy (2026-12-16, a clip of a body caught by spider legs and lifted on them): tendril, Octo arm and nanite leg users
	 * get up their own way. No limbs, tendrils, Octo arms, nanite back legs, or rough legs of nanite cubes poured out just
	 * for the get-up. Jaymo's Powers says which ({@link #SHARE_LIFTER}); {@code client/ragdoll/HoistPose} draws the body.
	 */
	public static final int NO_LIFT = 0, TENDRILS = 1, OCTO = 2, NANITE = 3, ROUGH_NANITE = 4;
	/** A hoisted rise at {@link Rise#pace} 1 (ticks): the plain rise from the belly. It never takes less than {@link #MIN_HOIST}. */
	public static final int HOIST_TICKS = PERSON_TICKS, MIN_HOIST = 8;
	/**
	 * The ObjectShare key Jaymo's Powers puts its say under: a {@code Function<LivingEntity, float[]>} giving the limbs a
	 * body getting up has ({@code {kind, pace}}: one of {@link #TENDRILS}..{@link #ROUGH_NANITE}, and its share of
	 * {@link #HOIST_TICKS}), or null for none. Asked on both sides (the local player's stand-in rise asks it too).
	 */
	public static final String SHARE_LIFTER = "jaymoskitchen:rise_lifter";

	/**
	 * A rise: the game time it began, the body built like a person, lying face up (a person; another body: its right side
	 * up), the way the head points (degrees, a Minecraft yaw; the body ends up facing it, or turns to the entity's own
	 * facing as it stands), hurried ({@link #QUICK} of the time), and a player's ground option ({@link #PLAIN} for the
	 * plain rise) with its way (a Minecraft yaw: where a kick or the guard faces).
	 */
	public record Rise(long start, boolean person, boolean faceUp, float yaw, boolean quick, int option, float way, int lift, float pace) {
		public static final StreamCodec<ByteBuf, Rise> CODEC = StreamCodec.composite(
			ByteBufCodecs.VAR_LONG, Rise::start,
			ByteBufCodecs.BOOL, Rise::person,
			ByteBufCodecs.BOOL, Rise::faceUp,
			ByteBufCodecs.FLOAT, Rise::yaw,
			ByteBufCodecs.BOOL, Rise::quick,
			ByteBufCodecs.VAR_INT, Rise::option,
			ByteBufCodecs.FLOAT, Rise::way,
			ByteBufCodecs.VAR_INT, Rise::lift,
			ByteBufCodecs.FLOAT, Rise::pace,
			Rise::new);

		public Rise(long start, boolean person, boolean faceUp, float yaw) {
			this(start, person, faceUp, yaw, false);
		}

		public Rise(long start, boolean person, boolean faceUp, float yaw, boolean quick) {
			this(start, person, faceUp, yaw, quick, PLAIN, yaw);
		}

		public Rise(long start, boolean person, boolean faceUp, float yaw, boolean quick, int option, float way) {
			this(start, person, faceUp, yaw, quick, option, way, NO_LIFT, 1.0F);
		}

		/** The same rise hoisted by limbs of its own ({@link #TENDRILS}..{@link #ROUGH_NANITE}) at {@code pace}. */
		public Rise lifted(int lift, float pace) {
			return new Rise(this.start, this.person, this.faceUp, this.yaw, this.quick, this.option, this.way, lift, pace);
		}

		/** Whether limbs of its own hoist it up (a person's plain rise; the ground options keep their own moves). */
		public boolean hoisted() {
			return this.lift != NO_LIFT && this.person && !this.chosen();
		}

		/** Whether this is one of a player's ground options, not the plain rise. */
		public boolean chosen() {
			return this.option != PLAIN && this.person;
		}

		/** How long it takes in all (ticks). */
		public int ticks() {
			if (this.chosen()) {
				return this.turnTicks() + switch (this.option) {
					case GUARD -> GUARD_TICKS;
					case LOW -> KNEE_TICKS + LOW_KICK_TICKS + LOW_UP_TICKS;
					case MID -> KNEE_TICKS + MID_STAND_TICKS + MID_KICK_TICKS;
					default -> SPRING_TICKS;
				};
			}
			if (this.hoisted()) {
				// no roll over: the limbs turn it as they lift it
				return pace(Math.max(MIN_HOIST, Math.round(HOIST_TICKS * this.pace)));
			}
			return pace(!this.person ? OTHER_TICKS : this.faceUp ? PERSON_TICKS + ROLL_TICKS : PERSON_TICKS);
		}

		/** The roll over onto the belly first (ticks; none if it lies face down, or isn't a person). Plain rises only. */
		public int rollTicks() {
			return this.person && this.faceUp && !this.chosen() && !this.hoisted() ? pace(ROLL_TICKS) : 0;
		}

		/**
		 * A ground option's quick turn over first (ticks): onto the belly from the back for the guard and the knee kicks,
		 * onto the back from the belly for the spring kick; none for a plain rise.
		 */
		public int turnTicks() {
			if (!this.chosen()) {
				return 0;
			}
			return (this.option == SPRING ? !this.faceUp : this.faceUp) ? TURN_TICKS : 0;
		}

		/** How far into the rise (ticks) its kick lands; -1 if it has none. */
		public int kickAt() {
			if (!this.chosen()) {
				return -1;
			}
			return switch (this.option) {
				case LOW -> this.turnTicks() + KNEE_TICKS + LOW_LANDS;
				case MID -> this.turnTicks() + KNEE_TICKS + MID_STAND_TICKS + MID_LANDS;
				case SPRING -> this.turnTicks() + SPRING_LANDS;
				default -> -1;
			};
		}

		/** A plain rise's share from the belly at {@code age} (0 all through the roll over), as {@code RisePose} draws it. */
		public float up(float age) {
			int ticks = this.ticks() - this.rollTicks();
			return Math.max(0.0F, Math.min(1.0F, (age - this.rollTicks()) / ticks));
		}

		private int pace(int ticks) {
			if (this.hoisted()) {
				return this.quick ? Math.max(MIN_HOIST, Math.round(ticks * QUICK)) : ticks;
			}
			return this.quick ? Math.max(1, Math.round(ticks * QUICK)) : ticks;
		}

		/**
		 * The same rise hurried from {@code now}: as far along as it was, the rest at {@link #QUICK} of the time. Itself if
		 * it's hurried already, or one of the ground options (they have their own pace).
		 */
		public Rise hurried(long now) {
			if (this.quick || this.chosen()) {
				return this;
			}
			Rise quick = new Rise(this.start, this.person, this.faceUp, this.yaw, true).lifted(this.lift, this.pace);
			long age = Math.max(0L, now - this.start);
			long scaled = Math.round(age * (double) quick.ticks() / this.ticks());
			return new Rise(now - scaled, this.person, this.faceUp, this.yaw, true).lifted(this.lift, this.pace);
		}

		/**
		 * This plain rise turned at {@code now} into ground option {@code option} going {@code way}, carried on from about
		 * where the body is: still on its back, on its belly, or part way up (the guard and the knee kicks keep the height
		 * it has; the spring kick goes from lying). Null if it's too late for that one, or this isn't a person's plain rise.
		 */
		public @Nullable Rise choose(long now, int option, float way) {
			if (!this.person || this.chosen() || option < GUARD || option > SPRING) {
				return null;
			}
			float age = Math.max(0L, now - this.start);
			if (this.hoisted()) {
				// only while the limbs are still reaching for the ground (the body not lifted yet): from where it lies, the
				// limbs kept for their part in it (the guard's crossed in front, the kicks' push off the ground)
				if (age / this.ticks() > HOIST_CHOICE) {
					return null;
				}
				return new Rise(now, true, this.faceUp, this.yaw, false, option, way, this.lift, this.pace);
			}
			int roll = this.rollTicks();
			boolean onBack = age < roll;
			float up = this.up(age);
			switch (option) {
				case SPRING -> {
					if (!onBack && up > LOW_CHOICE) {
						return null;
					}
					// still more than half on its back: from the back
					boolean faceUp = onBack && age < roll * 0.5F;
					return new Rise(now, true, faceUp, this.yaw, false, option, way, this.lift, this.pace);
				}
				case GUARD, LOW, MID -> {
					if (!onBack && up > (option == GUARD ? GUARD_CHOICE : KNEE_CHOICE)) {
						return null;
					}
					if (onBack) {
						// part way over: the quick turn takes it from there
						long done = Math.round(age / roll * TURN_TICKS);
						return new Rise(now - done, true, true, this.yaw, false, option, way, this.lift, this.pace);
					}
					// up from the belly: as high as it got (the knee kicks reach the knee at 0.6 of a plain rise)
					float share = option == GUARD ? up : Math.min(up / 0.6F, 1.0F);
					long done = Math.round(share * (option == GUARD ? GUARD_TICKS : KNEE_TICKS));
					return new Rise(now - done, true, false, this.yaw, false, option, way, this.lift, this.pace);
				}
				default -> {
					return null;
				}
			}
		}
	}

	/** On a body getting up. Synced to everyone, not saved (a reload stands it up). */
	public static final AttachmentType<Rise> RISE = AttachmentRegistry.create(JaymosKitchen.id("getting_up"),
		builder -> builder.syncWith(Rise.CODEC.cast(), AttachmentSyncPredicate.all()));

	/** Server: everyone rising now. */
	private static final Map<LivingEntity, Boolean> RISING = new WeakHashMap<>();
	/** Players who asked to stand at once ({@link #STAND}) while still limp: when they asked (game time). */
	private static final Map<Player, Long> STAND_NEXT = new WeakHashMap<>();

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
		Long stand = body instanceof Player player ? STAND_NEXT.remove(player) : null;
		if (stand != null && level.getGameTime() - stand <= STAND_WAIT) {
			// they're stood up at once, the dodge they pressed takes over
			return false;
		}
		boolean person = body instanceof Player || MobRagdolls.humanoid(body);
		if (body instanceof Mob mob) {
			mob.setYRot(headYaw);
			mob.setYBodyRot(headYaw);
			mob.setYHeadRot(headYaw);
			still(mob);
		}
		Rise rise = new Rise(level.getGameTime(), person, faceUp, headYaw);
		if (person) {
			float[] lift = lifter(body);
			if (lift != null) {
				rise = rise.lifted((int) lift[0], lift[1]);
			}
		}
		body.setAttached(RISE, rise);
		RISING.put(body, Boolean.TRUE);
		// the scrape and the effort of it
		level.playSound(null, body.getX(), body.getY(), body.getZ(), SoundEvents.ARMOR_EQUIP_GENERIC.value(), SoundSource.NEUTRAL, 0.5F, 0.7F);
		return true;
	}

	/**
	 * The limbs {@code body} would be hoisted up by ({@link #SHARE_LIFTER}: {@code {kind, pace}}), or null: none, or Jaymo's
	 * Powers isn't here.
	 */
	public static float @Nullable [] lifter(LivingEntity body) {
		Object share = net.fabricmc.loader.api.FabricLoader.getInstance().getObjectShare().get(SHARE_LIFTER);
		if (!(share instanceof java.util.function.Function<?, ?> function)) {
			return null;
		}
		try {
			@SuppressWarnings("unchecked")
			Object out = ((java.util.function.Function<LivingEntity, Object>) function).apply(body);
			if (out instanceof float[] lift && lift.length >= 2 && lift[0] > NO_LIFT && lift[0] <= ROUGH_NANITE && lift[1] > 0.0F) {
				return lift;
			}
		} catch (RuntimeException ignored) {
			// their say is only ever a look: the plain rise stands
		}
		return null;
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

	/**
	 * A player down picks how they get up ({@link Rise#choose}): their rise becomes that ground option, if it's still early
	 * enough for it. The kick lands from {@link #tick} ({@link RiseMoves#kick}). {@link #STAND} (the dodge key) stands them
	 * at once instead, still limp or part way up, so the dodge plays from their feet.
	 */
	public static boolean choose(Player player, int option, float way) {
		if (option == STAND) {
			if (LivingRagdolls.isLimp(player)) {
				STAND_NEXT.put(player, player.level().getGameTime());
			} else {
				clear(player);
			}
			return true;
		}
		Rise rise = of(player);
		if (rise == null || !player.isAlive() || player.isPassenger() || LivingRagdolls.isLimp(player)) {
			return false;
		}
		Rise chosen = rise.choose(player.level().getGameTime(), option, way);
		if (chosen == null) {
			return false;
		}
		player.setAttached(RISE, chosen);
		RISING.put(player, Boolean.TRUE);
		return true;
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
		java.util.List<LivingEntity> kicking = null;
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
			} else if (rise.kickAt() >= 0 && body.level().getGameTime() - rise.start() == rise.kickAt()) {
				if (kicking == null) {
					kicking = new java.util.ArrayList<>();
				}
				kicking.add(body);
			}
		}
		if (kicking != null) {
			// a player's rising kick lands (after the walk: a kick can floor someone else who was rising)
			for (LivingEntity body : kicking) {
				Rise rise = of(body);
				if (rise != null && body.level() instanceof ServerLevel level) {
					RiseMoves.kick(level, body, rise);
				}
			}
		}
	}
}

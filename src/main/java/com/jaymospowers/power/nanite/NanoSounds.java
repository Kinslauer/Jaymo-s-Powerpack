package com.jaymospowers.power.nanite;

import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;

/** The nanites' own sounds (made for this mod: little metallic pings, rushes of air, hums). */
public final class NanoSounds {
	private NanoSounds() {
	}

	/** Changing form: a rush of cubes and a snap as they lock in. */
	public static final SoundEvent SHIFT = register("shift");
	/** The glider wing opening. */
	public static final SoundEvent GLIDE = register("glide");
	/** The climber's strands grabbing a wall. */
	public static final SoundEvent GRAB = register("grab");
	/** One strand grabbing a new spot while climbing (quiet). */
	public static final SoundEvent STRAND = register("strand");
	/** Cubes knocked off by a hit. */
	public static final SoundEvent HIT = register("hit");
	/** Splatting against a wall. */
	public static final SoundEvent SPLAT = register("splat");
	/** Absorbing nanites, then the body booting up. */
	public static final SoundEvent ABSORB = register("absorb");
	/** Taking the nanites back out. */
	public static final SoundEvent EXPEL = register("expel");
	/** Dying: the light goes out. */
	public static final SoundEvent POWER_DOWN = register("powerdown");
	/** The ball bouncing off the ground or a wall. */
	public static final SoundEvent BOUNCE = register("bounce");
	/** The ball rolling along (a loop; loudness and pitch follow its speed). */
	public static final SoundEvent ROLL = register("roll");
	/** Coming apart into the swarm: a burst of cubes scattering into the air. */
	public static final SoundEvent SCATTER = register("scatter");
	/** Pulling back together out of the swarm. */
	public static final SoundEvent GATHER = register("gather");
	/** The swarm buzzing (a loop; louder and higher the faster it flies). */
	public static final SoundEvent SWARM = register("swarm");
	/** The shield wall spreading out and locking into place. */
	public static final SoundEvent WALL_UP = register("wall_up");
	/** Something hitting the shield wall (an arrow, a fist). */
	public static final SoundEvent WALL_HIT = register("wall_hit");
	/** The scan pulse: every cube pings at once, like sonar. */
	public static final SoundEvent SCAN = register("scan");
	/** Suiting up: plates locking into place from the chest out, then the helmet sealing. */
	public static final SoundEvent SUIT_UP = register("suit_up");
	/** Taking the suit off: the plates letting go. */
	public static final SoundEvent SUIT_DOWN = register("suit_down");
	/** The thrusters lighting: a deep thump, a rushing whoosh and a whine spinning up. */
	public static final SoundEvent THRUST_START = register("thrust_start");
	/** The jets burning (a loop; louder and higher the faster you fly). */
	public static final SoundEvent THRUST_LOOP = register("thrust_loop");
	/** The thrusters cutting out: the whine spinning down and the roar guttering out. */
	public static final SoundEvent THRUST_STOP = register("thrust_stop");
	/** Copying someone's skin: a shimmering wave running down the body as every cube changes color. */
	public static final SoundEvent MIMIC = register("mimic");
	/** Going back to your own skin: the same wave, running back up. */
	public static final SoundEvent UNMIMIC = register("unmimic");
	/** The grapple arm shooting out: a fast rising zip with a rattle of cubes. */
	public static final SoundEvent GRAPPLE_SHOOT = register("grapple_shoot");
	/** The grapple arm's hand grabbing hold: a sharp metal clank. */
	public static final SoundEvent GRAPPLE_LATCH = register("grapple_latch");
	/** Being reeled in (a loop; louder and higher the faster you go). */
	public static final SoundEvent GRAPPLE_REEL = register("grapple_reel");
	/** Letting go: the arm zipping back in. */
	public static final SoundEvent GRAPPLE_RELEASE = register("grapple_release");
	/** Blending in (the chameleon): a soft, rising shimmer that fades away. */
	public static final SoundEvent CHAMELEON_ON = register("chameleon_on");
	/** Coming back into view: a quick falling ripple. */
	public static final SoundEvent CHAMELEON_OFF = register("chameleon_off");
	/** A superhero landing: a heavy thud into the ground, then the rush of cubes bursting out across it. */
	public static final SoundEvent LANDING_SLAM = register("landing_slam");
	/** Kinetic charge: a hit soaking into the nanites. */
	public static final SoundEvent KINETIC_CHARGE = register("kinetic_charge");
	/** Kinetic charge: as full as it gets. */
	public static final SoundEvent KINETIC_FULL = register("kinetic_full");
	/** Kinetic charge let out: a punch of air and a violet crackle tearing outward. */
	public static final SoundEvent KINETIC_BLAST = register("kinetic_blast");
	/** Decoy: half your cubes stepping off as a copy of you. */
	public static final SoundEvent DECOY_SPLIT = register("decoy_split");
	/** Decoy: its cubes flying back to you. */
	public static final SoundEvent DECOY_RETURN = register("decoy_return");
	/** Giant: the cubes spreading out into a giant. */
	public static final SoundEvent SIZE_GROW = register("size_grow");
	/** Tiny (or back down from a giant): the cubes packing in. */
	public static final SoundEvent SIZE_SHRINK = register("size_shrink");
	/** Not enough energy for a power (only you hear it). */
	public static final SoundEvent ENERGY_LOW = register("energy_low");
	/** A power ending because the energy ran out. */
	public static final SoundEvent ENERGY_OUT = register("energy_out");
	/** The Nanite Swarm (mob.NaniteSwarm): its hum, a hit scattering it, its end, and its bite. */
	public static final SoundEvent NANITE_SWARM_AMBIENT = register("nanite_swarm.ambient");
	public static final SoundEvent NANITE_SWARM_HURT = register("nanite_swarm.hurt");
	public static final SoundEvent NANITE_SWARM_DEATH = register("nanite_swarm.death");
	public static final SoundEvent NANITE_SWARM_STING = register("nanite_swarm.sting");

	/** A nanite nest's creatures (nest.NestMobs) and its spire dimming. */
	public static final SoundEvent SHARDLING_AMBIENT = register("shardling_ambient");
	public static final SoundEvent SHARDLING_CHARGE = register("shardling_charge");
	public static final SoundEvent SHARDLING_VOLLEY = register("shardling_volley");
	public static final SoundEvent SHARDLING_HURT = register("shardling_hurt");
	public static final SoundEvent SHARDLING_DEATH = register("shardling_death");
	public static final SoundEvent SHARD_HIT = register("shard_hit");
	public static final SoundEvent SENTRY_HUM = register("sentry_hum");
	public static final SoundEvent SENTRY_ALARM = register("sentry_alarm");
	public static final SoundEvent SENTRY_HURT = register("sentry_hurt");
	public static final SoundEvent SENTRY_DEATH = register("sentry_death");
	public static final SoundEvent STORM_SENTRY_CHARGE = register("storm_sentry_charge");
	public static final SoundEvent LURKER_AMBIENT = register("lurker_ambient");
	public static final SoundEvent LURKER_OPEN = register("lurker_open");
	public static final SoundEvent LURKER_CLOSE = register("lurker_close");
	public static final SoundEvent LURKER_BITE = register("lurker_bite");
	public static final SoundEvent LURKER_HURT = register("lurker_hurt");
	public static final SoundEvent LURKER_HURT_CLOSED = register("lurker_hurt_closed");
	public static final SoundEvent LURKER_DEATH = register("lurker_death");
	public static final SoundEvent LATTICE_CHARGE = register("lattice_charge");
	public static final SoundEvent LATTICE_FADE = register("lattice_fade");
	public static final SoundEvent LATTICE_CRACKLE = register("lattice_crackle");
	/** An old nest's gentle creatures. */
	public static final SoundEvent GLIMMER_CHIME = register("glimmer_chime");
	public static final SoundEvent GLIMMER_HURT = register("glimmer_hurt");
	public static final SoundEvent GLIMMER_DEATH = register("glimmer_death");
	public static final SoundEvent TUMBLER_CLACK = register("tumbler_clack");
	public static final SoundEvent TUMBLER_HURT = register("tumbler_hurt");
	public static final SoundEvent TUMBLER_DEATH = register("tumbler_death");
	/** A Sentry Eye seeing something it watches for, and losing sight of it. */
	public static final SoundEvent SENTRY_EYE_ON = register("sentry_eye_on");
	public static final SoundEvent SENTRY_EYE_OFF = register("sentry_eye_off");
	/** A Moss Trap snapping open, and settling back down. */
	public static final SoundEvent MOSS_TRAP_SNAP = register("moss_trap_snap");
	public static final SoundEvent MOSS_TRAP_RESET = register("moss_trap_reset");

	// taking things in and out
	public static final SoundEvent INSIDE_IN = register("inside_in");
	public static final SoundEvent INSIDE_OUT = register("inside_out");

	// The Unbound (Nanotech Body's hive swarm)
	public static final SoundEvent UNBOUND_RISE = register("unbound_rise");
	public static final SoundEvent UNBOUND_ROAR = register("unbound_roar");
	public static final SoundEvent UNBOUND_HURT = register("unbound_hurt");
	public static final SoundEvent UNBOUND_DEATH = register("unbound_death");
	public static final SoundEvent UNBOUND_STREAM = register("unbound_stream");
	public static final SoundEvent UNBOUND_DIVE = register("unbound_dive");
	public static final SoundEvent UNBOUND_SPLIT = register("unbound_split");
	public static final SoundEvent UNBOUND_JOIN = register("unbound_join");
	public static final SoundEvent UNBOUND_AMBIENT = register("unbound_ambient");
	public static final SoundEvent UNBOUND_LANCE = register("unbound_lance");
	public static final SoundEvent UNBOUND_LANCE_CHARGE = register("unbound_lance_charge");
	public static final SoundEvent UNBOUND_SHAKEN = register("unbound_shaken");

	public static void init() {
		// the fields above register themselves when this class loads
	}

	private static SoundEvent register(final String name) {
		final Identifier id = Identifier.fromNamespaceAndPath(NaniteBody.MOD_ID, name);
		return Registry.register(BuiltInRegistries.SOUND_EVENT, id, SoundEvent.createVariableRangeEvent(id));
	}
}

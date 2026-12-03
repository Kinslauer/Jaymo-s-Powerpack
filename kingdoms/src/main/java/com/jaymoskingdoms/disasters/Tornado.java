package com.jaymoskingdoms.disasters;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.util.Mth;

/**
 * (0.6.12) A tornado: a dust devil, a tornado or a monster. It wanders under its storm (a dust devil has none),
 * forms over {@link Tornadoes#FORM_TICKS} and ropes out over its last ones. Held by the server ({@link Tornadoes}),
 * mirrored to clients ({@link StormNet}), which draw its funnel.
 */
public final class Tornado {
	public static final int DUST_DEVIL = 0, TORNADO = 1, MONSTER = 2;
	public static final String[] NAMES = {"dust_devil", "tornado", "monster"};

	public final int id;
	/** (0.7.34) Not final: a Smoke cloudshaper can unwind it a rank at a time ({@link SkyCalm}). */
	public int size;
	/** Its storm's id (-1 for a dust devil, which has none). */
	public final int storm;
	public double x, z, vx, vz;
	/** The ground under it. */
	public double y;
	public int age, life;
	/** A Wind user's shove (blocks per tick), wearing off. Server only. */
	double shoveX, shoveZ;
	/** (0.7.34) Seconds a Smoke cloudshaper has spent unwinding it ({@link SkyCalm}). Server only. */
	float unwound;
	/** (0.7.39) Whether a Smoke user with both fates has already finished it off (it's roping out). Server only. */
	boolean killed;
	/** A seed for its wander, so each one weaves its own way. */
	final float seed;
	/**
	 * Where the top of its funnel is (x, z): up in the cloud it trails the foot on a spring ({@link #follow}), so the
	 * funnel leans back along its track, bends as its foot turns, and stretches out into a snaking rope as it dies.
	 */
	public double topX, topZ;
	/**
	 * How strong it is on the damage scale, 0 (it strips leaves and knocks fences down) to 5 (it levels everything and
	 * scours the ground bare); rolled when it touches down ({@link Tornadoes#strength}). It sets its width, its winds and
	 * what it can tear up. A dust devil is 0.
	 */
	public int ef;
	/** A fire whirl: a whirl of flame and smoke off a great wildfire ({@link Tornadoes#fireWhirl}), lighting what it crosses. */
	public boolean fire;
	/** Its lean toward the herds and the houses in its storm's path (blocks a tick). Server only. */
	double huntX, huntZ;
	/** Whether its foot is on open water just now: a waterspout, its funnel pale with spray, tearing nothing up. */
	public boolean water;
	/** A fair-weather waterspout (one of the sea's own, under no storm): it dies as soon as it comes ashore. Server only. */
	boolean spout;

	public Tornado(int id, int size, int storm, double x, double y, double z, double vx, double vz, int age, int life, float seed) {
		this.id = id;
		this.size = size;
		this.storm = storm;
		this.x = x;
		this.y = y;
		this.z = z;
		this.vx = vx;
		this.vz = vz;
		this.age = age;
		this.life = life;
		this.seed = seed;
		this.topX = x;
		this.topZ = z;
	}

	/** Whether it is still gathering in the cloud: the sky closes over before the funnel comes down. */
	public boolean gathering() {
		return age < 0;
	}

	/** How far along its gathering is, 0..1 (1 once it has touched down). */
	public float gathered() {
		return age >= 0 ? 1.0F : Mth.clamp(1.0F + age / (float)Tornadoes.BUILDUP, 0.0F, 1.0F);
	}

	/**
	 * The top chases the foot a little each tick (run on the server and, between updates, on the client): a steady
	 * track leaves it leaning back along the way it came; as it ropes out the top lets go and the rope stretches.
	 */
	public void follow() {
		float hold = Tornadoes.FOLLOW[size] * (0.25F + 0.75F * formed());
		topX += (x - topX) * hold;
		topZ += (z - topZ) * hold;
		double dx = topX - x, dz = topZ - z, d = Math.sqrt(dx * dx + dz * dz), most = height() * Tornadoes.LEAN_MOST;
		if (d > most) {
			topX = x + dx / d * most;
			topZ = z + dz / d * most;
		}
	}

	/** How much of the lean is felt {@code h} blocks up: little near the ground, bending over toward the top. */
	public float bend(float h) {
		float s = Mth.clamp(h / height(), 0.0F, 1.0F);
		return (float)Math.pow(s, 1.6);
	}

	/** The middle of the funnel {@code h} blocks above its foot (x). */
	public double centreX(float h) {
		return x + (topX - x) * bend(h);
	}

	/** The middle of the funnel {@code h} blocks above its foot (z). */
	public double centreZ(float h) {
		return z + (topZ - z) * bend(h);
	}

	/** How formed it is, 0..1 (a thin rope as it touches down and as it dies). */
	public float formed() {
		float in = Math.min(1.0F, age / (float)Tornadoes.FORM_TICKS);
		float out = Math.min(1.0F, Math.max(0, life - age) / (float)Tornadoes.FORM_TICKS);
		return Mth.clamp(Math.min(in, out), 0.0F, 1.0F);
	}

	/** The radius of its core: inside, things are lifted. */
	public float core() {
		return Tornadoes.CORE[size] * (0.35F + 0.65F * formed()) * (size == DUST_DEVIL ? 1.0F : Tornadoes.WIDTH[ef]);
	}

	/** How far its winds pull things in. */
	public float pull() {
		return Tornadoes.PULL[size] * (0.5F + 0.5F * formed());
	}

	/** How tall its funnel stands. */
	public float height() {
		return Tornadoes.HEIGHT[size];
	}

	/** The funnel's radius {@code h} blocks above the ground (narrow at the foot, wide where it meets the cloud). */
	public float radiusAt(float h) {
		float t = Mth.clamp(h / height(), 0.0F, 1.0F);
		if (size == MONSTER) {
			// a wedge: broad right down to the ground, barely narrower there than up at the cloud
			return core() * (1.6F + 1.1F * t * t) * wedge();
		}
		return core() * (0.7F + 2.0F * t * t);
	}

	/** A monster only fills out into its wedge once fully down; touching down and roping out, it's a rope like any. */
	private float wedge() {
		float f = formed();
		return 0.45F + 0.55F * f * f;
	}

	void write(RegistryFriendlyByteBuf buf) {
		buf.writeVarInt(id);
		buf.writeVarInt(size);
		buf.writeVarInt(storm);
		buf.writeDouble(x);
		buf.writeDouble(y);
		buf.writeDouble(z);
		buf.writeFloat((float)vx);
		buf.writeFloat((float)vz);
		buf.writeVarInt(age);
		buf.writeVarInt(life);
		buf.writeFloat(seed);
		buf.writeBoolean(water);
		buf.writeDouble(topX);
		buf.writeDouble(topZ);
		buf.writeVarInt(ef);
		buf.writeBoolean(fire);
	}

	static Tornado read(RegistryFriendlyByteBuf buf) {
		Tornado t = new Tornado(buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readDouble(), buf.readDouble(), buf.readDouble(),
			buf.readFloat(), buf.readFloat(), buf.readVarInt(), buf.readVarInt(), buf.readFloat());
		t.water = buf.readBoolean();
		t.topX = buf.readDouble();
		t.topZ = buf.readDouble();
		t.ef = buf.readVarInt();
		t.fire = buf.readBoolean();
		return t;
	}
}

package com.jaymoskingdoms.client.blast;

/**
 * A conventional blast's cloud by Incoming's laws, without Minecraft (ported from Incoming: Air Strikes &amp; Nukes by
 * ZentixUA, GNU GPL v3: {@code client.fx.smoke.CloudModel}, {@code GroundDust.skirt}, {@code Ejecta}, cut down to what one
 * blast of TNT needs). Metres, seconds, kilograms; a block is a metre.
 * <ul>
 * <li><b>Fireball</b>: the detonation products' ball, radius 1.7 W^(1/3) m, shining 0.2 W^0.35 s.</li>
 * <li><b>Rise</b>: a Morton-Taylor-Turner thermal (1956) off the heat left in the gas ({@link #HE_HEAT} a kilogram, from
 * Church's measured cloud tops, Sandia 1969): it entrains air at alpha times its rise, accelerates on its buoyancy and loses
 * it in the standard atmosphere's stable air, climbing to (8F/(alpha^3 N^2))^(1/4) in pi/N seconds, and stays there.</li>
 * <li><b>Spread</b>: from then on the air's stir spreads it (Briggs' open-country Pasquill-Gifford sigma over the wind's
 * travel u t), in quadrature with the thermal's own radius, and the wind carries it, harder the higher it is.</li>
 * <li><b>What it's made of</b>: soot (TNT's free carbon, 0.185 a kilogram, a fifth of it surviving the afterburn) and
 * crater dust (a paraboloid bowl 0.65 W^(1/3) across and a quarter as deep, at 1600 kg a cubic metre, 2% of it fine enough to
 * fly, half of that rising with the hot gas and half carried out along the ground as the skirt).</li>
 * <li><b>How long it's seen</b>: while its optical depth across, (soot 10 000 m^2/kg + dust 108 m^2/kg) over its area,
 * is above {@link #SEEN} (the eye's contrast threshold).</li>
 * <li><b>Skirt</b> (base surge, Ebersole et al. 1980): the ground dust reaches 4 W^(1/3) m out in half a second, 2 W^(1/3)
 * high, then drifts with the wind near the ground and settles.</li>
 * </ul>
 */
public final class BlastCloud {
	static final double G = 9.80665, RHO = 1.225, CP = 1005.0, T_AIR = 288.15;
	/** Thermal entrainment (MTT 1956). */
	static final double ALPHA = 0.285;
	/** The standard atmosphere's stability (Brunt-Vaisala frequency, 1/s): lapse rate -6.5 K/km. */
	static final double N = Math.sqrt(G / T_AIR * (-0.0065 + G / CP));
	/** Heat left in the gas, J a kilogram of TNT (Church 1969 through the MTT law, as Incoming derives it: 0.31 of TNT's energy). */
	static final double HE_HEAT = 1.3e6;
	/** TNT's free carbon a kilogram (Kistiakowsky-Wilson), the share of it surviving as soot, soot's and dust's extinction (m^2/kg). */
	static final double FREE_CARBON = 0.185, SOOT_SURVIVES = 0.2, SOOT_K = 1.0e4, DUST_K = 108.0;
	/** Crater soil density, the share of it lofted as fine dust, and the share of that rising with the cloud. */
	static final double SOIL_DENSITY = 1600.0, DUST_LOFTED = 0.02, HOT_SHARE = 0.5;
	/** Rock, masonry and the like are crushed rather than lofted: this much less of them flies (est., Incoming's FINES_CRUSHED is per material). */
	static final double HARD_LOFTED = 0.4;
	/** The cloud is seen while its optical depth across is above this. */
	public static final double SEEN = 0.02;
	/** Wind grows with height by this power from its value at 10 m (open country). */
	static final double WIND_POWER = 0.14;
	/** The skirt: out at SKIRT_R0 * R0 after SKIRT_S seconds, R0 = 2 W^(1/3); its coarse dust settles out over SKIRT_SETTLE seconds (est.). */
	static final double SKIRT_S = 0.5, SKIRT_R0 = 2.0, SKIRT_SETTLE = 45.0;
	/** The thermal is worked out this often (seconds) and at most this long (it stays put after pi/N). */
	static final double STEP = 0.05;

	public final double kg;
	/** Fireball radius (m) and how long it shines (s). */
	public final double ball, shine;
	/** Crater radius (m). */
	public final double crater;
	/** Soot and hot dust in the cloud, dust in the skirt (kg). */
	double soot, dust;
	public final double skirtDust;
	/** The skirt's reach and height (m). */
	public final double skirtReach, skirtHeight;
	/** The thermal: height of its middle and radius (m), tick by tick (20 a second) until it stops climbing. */
	private final float[] height, radius;

	public BlastCloud(double kg, boolean hardGround) {
		this.kg = Math.max(0.05, kg);
		double w3 = Math.cbrt(this.kg);
		this.ball = 1.7 * w3;
		this.shine = 0.2 * Math.pow(this.kg, 0.35);
		double across = 0.65 * w3;
		this.crater = across / 2.0;
		// a paraboloid bowl a quarter as deep as it's across: half the cylinder's volume
		double bowl = Math.PI * this.crater * this.crater * (across / 4.0) / 2.0;
		double fines = bowl * SOIL_DENSITY * DUST_LOFTED * (hardGround ? HARD_LOFTED : 1.0);
		this.soot = this.kg * FREE_CARBON * SOOT_SURVIVES;
		this.dust = fines * HOT_SHARE;
		this.skirtDust = fines * (1.0 - HOT_SHARE);
		double r0 = 2.0 * w3;
		this.skirtReach = SKIRT_R0 * r0;
		this.skirtHeight = r0;
		// the thermal, from the ball at the end of its shine: d(R^3)/dt = 3 alpha R^2 W, d(R^3 W)/dt = R^3 g', d(R^3 g')/dt = -N^2 R^3 W
		double buoyancy = G * HE_HEAT * this.kg / (RHO * CP * T_AIR);
		double f = 3.0 * buoyancy / (4.0 * Math.PI);
		double v = this.ball * this.ball * this.ball, m = 0.0, b = f, z = this.ball;
		int ticks = (int) Math.ceil(Math.PI / N * 20.0);
		this.height = new float[ticks + 1];
		this.radius = new float[ticks + 1];
		int perTick = (int) Math.round(1.0 / 20.0 / STEP);
		for (int t = 0; t <= ticks; t++) {
			this.height[t] = (float) z;
			this.radius[t] = (float) Math.cbrt(v);
			for (int i = 0; i < perTick; i++) {
				double r = Math.cbrt(v), w = m / v;
				if (w < 0.0) {
					// past its top (overshoot): it settles back to where it's neutral, not below
					w = 0.0;
					m = 0.0;
				}
				v += 3.0 * ALPHA * r * r * w * STEP;
				m += b * STEP;
				b -= N * N * m * STEP;
				z += w * STEP;
			}
		}
	}

	/** Seconds into its life at {@code tick} ticks. */
	static double seconds(double ticks) {
		return ticks / 20.0;
	}

	/** Height of the cloud's middle over the blast (m) at {@code t} seconds. */
	public double height(double t) {
		return sample(this.height, t);
	}

	/** The thermal's own radius (m) at {@code t} seconds. */
	public double thermal(double t) {
		return sample(this.radius, t);
	}

	/** Its radius as seen (m): the thermal's, in quadrature with twice the air's spread over the wind's travel. */
	public double radius(double t, double wind) {
		double r = this.thermal(t);
		double s = spread(wind * t);
		return Math.sqrt(r * r + 4.0 * s * s);
	}

	/** Briggs' open-country sigma (m) at {@code x} metres downwind, neutral air (class D). */
	static double spread(double x) {
		return 0.08 * x / Math.sqrt(1.0 + 0.0001 * x);
	}

	/** The wind (m/s) at {@code z} metres up, from {@code wind10} at 10 m. */
	public static double windAt(double wind10, double z) {
		return wind10 * Math.pow(Math.max(2.0, z) / 10.0, WIND_POWER);
	}

	/** Its optical depth across (from soot and its hot dust) at {@code t} seconds, radius {@code r}. */
	public double depth(double r) {
		return (this.soot * SOOT_K + this.dust * DUST_K) / (Math.PI * Math.max(1.0, r * r));
	}

	/** Its soot's share of its darkness (0 dust only, 1 soot only). */
	public double sootShare() {
		double s = this.soot * SOOT_K, d = this.dust * DUST_K;
		return s / Math.max(1e-9, s + d);
	}

	/** Another blast's smoke joins this cloud (a TNT chain makes one cloud, not a hundred). */
	public void join(BlastCloud other) {
		this.soot += other.soot;
		this.dust += other.dust;
	}

	/** The skirt's reach (m) at {@code t} seconds: out to {@link #skirtReach} by {@link #SKIRT_S}, slowing. */
	public double skirtOut(double t) {
		return this.skirtReach * (1.0 - Math.exp(-t / (SKIRT_S / 3.0)));
	}

	/** The skirt's optical depth through it at {@code t} seconds over a ring of radius {@code r}: its dust settles out. */
	public double skirtDepth(double t, double r) {
		double left = this.skirtDust * Math.exp(-t / SKIRT_SETTLE);
		return left * DUST_K / (Math.PI * Math.max(1.0, r * r));
	}

	/** The ejecta law (Housen, Schmidt and Holsapple 1983, Incoming's {@code Ejecta}): speed (m/s) thrown from {@code out} of the crater's radius. */
	public double ejectSpeed(double out) {
		return 0.55 * Math.sqrt(G * this.crater) * Math.pow(Math.max(0.2, out), -1.0 / 0.41);
	}

	private static double sample(float[] values, double t) {
		double i = t * 20.0;
		if (i <= 0.0) {
			return values[0];
		}
		int lo = (int) i;
		if (lo >= values.length - 1) {
			return values[values.length - 1];
		}
		double f = i - lo;
		return values[lo] + (values[lo + 1] - values[lo]) * f;
	}
}

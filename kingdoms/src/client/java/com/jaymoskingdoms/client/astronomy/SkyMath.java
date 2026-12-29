package com.jaymoskingdoms.client.astronomy;

import com.jaymoskingdoms.astronomy.Celestial;
import java.util.List;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * Where a star is up: equatorial coordinates (right ascension, declination) to
 * a direction in the world, for the world's time of day, the date (the day
 * count shifts the sky through the year) and the observer's position
 * (longitude faked from block position, latitude fixed). The world has no real
 * globe, so "where you stand" shifts the sky by longitude and "when" shifts it
 * by time of day and day count.
 */
public final class SkyMath {
    /** Degrees of sky longitude per block traveled east ({@link Celestial}, shared with the server's readings). */
    static final double LON_DEG_PER_BLOCK = Celestial.LON_DEG_PER_BLOCK;
    /** The sun is overhead at turn 0, under the world at pi. */
    static final float DUSK_AT = 0.05F;
    static final float DUSK_SPAN = 0.25F;
    /** The sine and cosine of the observer's latitude ({@link Celestial#LATITUDE_DEG}). */
    private static final double SIN_LAT = Math.sin(Math.toRadians(Celestial.LATITUDE_DEG)),
        COS_LAT = Math.cos(Math.toRadians(Celestial.LATITUDE_DEG));

    private SkyMath() {
    }

    /** How dark the sky is (0: day, 1: night), dimmed by rain. */
    public static float night(ClientLevel level, float partial) {
        long time = Math.floorMod(level.getOverworldClockTime(), 24000L);
        double turn = Math.PI * 2.0 * ((time - 6000L + partial) / 24000.0);
        double below = -Math.cos(turn);
        return Mth.clamp((float) ((below - DUSK_AT) / DUSK_SPAN), 0.0F, 1.0F) * (1.0F - level.getRainLevel(partial));
    }

    /**
     * The unit direction to {@code star} now (y up). {@code lonDeg} is the
     * observer's sky-longitude and {@code days} the elapsed in-game day count.
     */
    public static Vec3 direction(Star star, long time, float partial, double lonDeg, int days) {
        // The same direction as Celestial's altitude and azimuth give (-cos alt sin az, sin alt, cos alt cos az), worked
        // out straight from the hour angle: cos alt sin az = cos dec sin ha, and cos alt cos az = cos dec cos ha sin lat
        // - sin dec cos lat. No asin or atan2, which in Andy's spark profile of 2026-12-06 were most of the 3% of the
        // game's thread the night sky's tick took (it runs this for every star not yet discovered, every tick).
        double ha = Math.toRadians(Celestial.lstDeg(time, partial, lonDeg, days) - star.ra());
        double dec = Math.toRadians(star.dec());
        double sinDec = Math.sin(dec), cosDec = Math.cos(dec), cosHa = Math.cos(ha);
        return new Vec3(-cosDec * Math.sin(ha), sinDec * SIN_LAT + cosDec * COS_LAT * cosHa,
            cosDec * cosHa * SIN_LAT - sinDec * COS_LAT);
    }

    /** The catalog the tables below were worked out for, and each of its stars' declination sine and cosine, by index. */
    private static List<Star> tabled;
    private static double[] sinDecs = new double[0], cosDecs = new double[0];

    /**
     * {@link #direction} for every star of {@code stars} at once, into {@code into} (x, y, z for each, by catalog index),
     * which is grown as needed and returned. The same numbers to the last bit, at a third of the trigonometry: the sidereal
     * time is worked out once rather than once a star, and each star's declination sine and cosine once for the catalog.
     * (2026-12-14: Andy's spark profile had the night sky's render as our heaviest own cost; it runs for all 8,870 stars a
     * frame.)
     */
    public static double[] directions(List<Star> stars, long time, float partial, double lonDeg, int days, double[] into) {
        int n = stars.size();
        table(stars);
        double[] out = into != null && into.length >= n * 3 ? into : new double[n * 3];
        double lst = Celestial.lstDeg(time, partial, lonDeg, days);
        double[] sinD = sinDecs, cosD = cosDecs;
        for (int i = 0; i < n; i++) {
            double ha = Math.toRadians(lst - stars.get(i).ra());
            double sinDec = sinD[i], cosDec = cosD[i], cosHa = Math.cos(ha);
            out[i * 3] = -cosDec * Math.sin(ha);
            out[i * 3 + 1] = sinDec * SIN_LAT + cosDec * COS_LAT * cosHa;
            out[i * 3 + 2] = cosDec * cosHa * SIN_LAT - sinDec * COS_LAT;
        }
        return out;
    }

    /**
     * Star {@code index} of {@code stars}' direction at sidereal time {@code lstDeg} ({@link Celestial#lstDeg}): the same as
     * {@link #direction}, for a loop that works the sidereal time out once and looks at only some of the stars.
     */
    public static Vec3 direction(List<Star> stars, int index, double lstDeg) {
        table(stars);
        double ha = Math.toRadians(lstDeg - stars.get(index).ra());
        double sinDec = sinDecs[index], cosDec = cosDecs[index], cosHa = Math.cos(ha);
        return new Vec3(-cosDec * Math.sin(ha), sinDec * SIN_LAT + cosDec * COS_LAT * cosHa,
            cosDec * cosHa * SIN_LAT - sinDec * COS_LAT);
    }

    /**
     * The sine of the declination the direction {@code dir} ({@link #direction}'s frame) points at: the inverse of the
     * formula above, so a loop can pass over every star too far north or south of it without working out where each one is.
     */
    static double declinationSine(Vec3 dir) {
        return Mth.clamp(dir.y * SIN_LAT - dir.z * COS_LAT, -1.0, 1.0);
    }

    /** Each star's declination sine, by its index in {@code stars}. */
    static double[] declinationSines(List<Star> stars) {
        table(stars);
        return sinDecs;
    }

    private static void table(List<Star> stars) {
        int n = stars.size();
        if (stars == tabled && sinDecs.length == n) {
            return;
        }
        double[] sin = new double[n], cos = new double[n];
        for (int i = 0; i < n; i++) {
            double dec = Math.toRadians(stars.get(i).dec());
            sin[i] = Math.sin(dec);
            cos[i] = Math.cos(dec);
        }
        sinDecs = sin;
        cosDecs = cos;
        tabled = stars;
    }
}

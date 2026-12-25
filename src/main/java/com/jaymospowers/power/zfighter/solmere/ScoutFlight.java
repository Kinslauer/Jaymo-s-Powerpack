package com.jaymospowers.power.zfighter.solmere;

import com.jaymospowers.JaymosPowers;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * The scouts' flight home, as both sides know it ({@link SolmereScouts} flies it on the server, {@code HomeFlightClient} films
 * it): four legs, each a way through its own world, flown to the same clock by the same sums, so the film never waits on the
 * network for where the three of them are.
 */
public final class ScoutFlight {
	/** The legs: up off the ground and through the clouds; away from the world left; in to Solmere; down over its sea to the city. */
	public static final int LIFT = 0, OUT = 1, IN = 2, DOWN = 3, LEGS = 4;
	/** How long each leg is flown (ticks), and how long it is dark before it (the crossing; the first is the blink they pick you up in). */
	public static final int[] TICKS = {200, 130, 180, 380}, DARK = {14, 24, 14, 30};
	/** The share of the lift spent on the ground, getting you up on a shoulder. */
	public static final double GROUNDED = 0.16;
	/** The last leg: over the landing by this share of it, this high and this far off it at least; the rest is straight down. */
	public static final double SETTLES = 0.78;
	private static final double HOVER = 16.0, HOVER_OFF = 2.0;
	/** How far the one who leads flies to the side of the one who carries you, ahead at speed, and above. */
	static final double LEAD_SIDE = 2.4, LEAD_AHEAD = 2.2, LEAD_UP = 0.3, LEAD_FULL = 0.8;

	/** Something one of them says on the way: from when in the leg, for how long (ticks), whose words. */
	public record Line(int at, int ticks, Component who, Component words) {
	}

	/**
	 * Server to client: one leg of the flight begins. {@code carrier} has you over a shoulder and {@code lead} flies ahead (entity
	 * ids); {@code way} is where the carrier is at equal steps of the leg; {@code mark} is what the leg is about (the world left,
	 * Solmere, the landing).
	 */
	public record Fly(int leg, int carrier, int lead, List<Vec3> way, Vec3 mark, List<Line> lines) implements CustomPacketPayload {
		public static final Type<Fly> TYPE = new Type<>(JaymosPowers.id("solmere_scout_flight"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Fly> CODEC = CustomPacketPayload.codec(
			(p, buf) -> {
				buf.writeVarInt(p.leg);
				buf.writeVarInt(p.carrier);
				buf.writeVarInt(p.lead);
				buf.writeVarInt(p.way.size());
				for (Vec3 at : p.way) {
					Vec3.STREAM_CODEC.encode(buf, at);
				}
				Vec3.STREAM_CODEC.encode(buf, p.mark);
				buf.writeVarInt(p.lines.size());
				for (Line line : p.lines) {
					buf.writeVarInt(line.at);
					buf.writeVarInt(line.ticks);
					ComponentSerialization.STREAM_CODEC.encode(buf, line.who);
					ComponentSerialization.STREAM_CODEC.encode(buf, line.words);
				}
			},
			buf -> {
				int leg = buf.readVarInt(), carrier = buf.readVarInt(), lead = buf.readVarInt(), n = buf.readVarInt();
				List<Vec3> way = new ArrayList<>();
				for (int i = 0; i < n; i++) {
					way.add(Vec3.STREAM_CODEC.decode(buf));
				}
				Vec3 mark = Vec3.STREAM_CODEC.decode(buf);
				int said = buf.readVarInt();
				List<Line> lines = new ArrayList<>();
				for (int i = 0; i < said; i++) {
					lines.add(new Line(buf.readVarInt(), buf.readVarInt(), ComponentSerialization.STREAM_CODEC.decode(buf), ComponentSerialization.STREAM_CODEC.decode(buf)));
				}
				return new Fly(leg, carrier, lead, List.copyOf(way), mark, List.copyOf(lines));
			});

		@Override
		public Type<Fly> type() {
			return TYPE;
		}
	}

	/** Server to client: set down; the film lets go ({@code eased}: from where it is, back into your eyes; else at once). */
	public record Down(boolean eased) implements CustomPacketPayload {
		public static final Type<Down> TYPE = new Type<>(JaymosPowers.id("solmere_scout_down"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Down> CODEC = CustomPacketPayload.codec(
			(p, buf) -> buf.writeBoolean(p.eased), buf -> new Down(buf.readBoolean()));

		@Override
		public Type<Down> type() {
			return TYPE;
		}
	}

	/** Client to server: the skip key (or the Films setting): straight to the city. */
	public record Skip() implements CustomPacketPayload {
		public static final Type<Skip> TYPE = new Type<>(JaymosPowers.id("solmere_scout_skip"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Skip> CODEC = StreamCodec.unit(new Skip());

		@Override
		public Type<Skip> type() {
			return TYPE;
		}
	}

	private ScoutFlight() {
	}

	/** Where along {@code way} (places at equal steps) {@code u} (0 to 1) of it is: a smooth line through them all. */
	public static Vec3 at(List<Vec3> way, double u) {
		int last = way.size() - 1;
		if (last < 1) {
			return last < 0 ? Vec3.ZERO : way.get(0);
		}
		double along = Mth.clamp(u, 0.0, 1.0) * last;
		int i = Math.min((int)along, last - 1);
		double t = along - i;
		Vec3 b = way.get(i), c = way.get(i + 1);
		// (either end goes on as it was going)
		Vec3 a = i > 0 ? way.get(i - 1) : b.scale(2.0).subtract(c), d = i + 2 <= last ? way.get(i + 2) : c.scale(2.0).subtract(b);
		return new Vec3(spline(a.x, b.x, c.x, d.x, t), spline(a.y, b.y, c.y, d.y, t), spline(a.z, b.z, c.z, d.z, t));
	}

	private static double spline(double a, double b, double c, double d, double t) {
		return 0.5 * (2.0 * b + (c - a) * t + (2.0 * a - 5.0 * b + 4.0 * c - d) * t * t + (3.0 * b - a - 3.0 * c + d) * t * t * t);
	}

	/** The way they are headed over the whole of {@code way}, level with the ground. */
	public static Vec3 heading(List<Vec3> way) {
		Vec3 flat = way.isEmpty() ? Vec3.ZERO : way.get(way.size() - 1).subtract(way.get(0)).horizontal();
		return flat.lengthSqr() < 1.0E-4 ? new Vec3(0.0, 0.0, 1.0) : flat.normalize();
	}

	/** Out to the right of {@code heading}. */
	public static Vec3 right(Vec3 heading) {
		return new Vec3(-heading.z, 0.0, heading.x);
	}

	/** How they move at {@code u} of a leg {@code ticks} long (blocks a tick). */
	public static Vec3 motion(List<Vec3> way, double u, int ticks) {
		double step = 1.0 / Math.max(1, ticks);
		double from = Mth.clamp(u - step, 0.0, 1.0), to = Mth.clamp(u + step, 0.0, 1.0);
		return to <= from ? Vec3.ZERO : at(way, to).subtract(at(way, from)).scale(step / (to - from));
	}

	/** Where the one who leads is, the carrier being {@code u} along: off to the side, and out ahead at speed. */
	public static Vec3 lead(List<Vec3> way, double u, int ticks) {
		Vec3 motion = motion(way, u, ticks);
		double speed = motion.length();
		Vec3 ahead = speed < 1.0E-4 ? Vec3.ZERO : motion.scale(Math.min(1.0, speed / LEAD_FULL) * LEAD_AHEAD / speed);
		double up = Math.min(1.0, speed / LEAD_FULL) * LEAD_UP;
		return at(way, u).add(right(heading(way)).scale(LEAD_SIDE)).add(ahead).add(0.0, up, 0.0);
	}

	// ---- the ways --------------------------------------------------------------------------------------------------------

	/** Up from {@code ground}: still while they shoulder you, then faster and faster, leaning out toward {@code heading}, {@code height} blocks. */
	public static List<Vec3> lift(Vec3 ground, Vec3 heading, double height) {
		List<Vec3> way = new ArrayList<>();
		int n = 30;
		for (int i = 0; i <= n; i++) {
			double t = Math.max(0.0, ((double)i / n - GROUNDED) / (1.0 - GROUNDED));
			way.add(ground.add(heading.scale(t * t * height * 0.2)).add(0.0, t * t * height, 0.0));
		}
		return List.copyOf(way);
	}

	/** Straight from {@code from} to {@code to} at one pace. */
	public static List<Vec3> straight(Vec3 from, Vec3 to) {
		return List.of(from, from.lerp(to, 1.0 / 3.0), from.lerp(to, 2.0 / 3.0), to);
	}

	/** How high the roofs reach at a place, or {@link Double#NaN} where nobody knows. */
	@FunctionalInterface
	public interface Roofs {
		double top(double x, double z);
	}

	/**
	 * Down from {@code from} (high out over the sea) to stand at {@code to}: in over the roofs, slowing and sinking, never nearer
	 * what stands below than {@code clear} blocks (less close in); then, from over the landing, straight down into it.
	 */
	public static List<Vec3> descent(Vec3 from, Vec3 to, Roofs roofs, double clear) {
		int n = 40, over = (int)Math.round(n * SETTLES);
		double far = to.subtract(from).horizontalDistance(), reach = Math.max(0.0, 1.0 - HOVER_OFF / Math.max(HOVER_OFF, far));
		double[] along = new double[n + 1], high = new double[n + 1], floor = new double[n + 1];
		double hover = to.y + HOVER;
		for (int i = 0; i <= over; i++) {
			double s = (double)i / over;
			along[i] = (1.0 - Math.pow(1.0 - s, 1.5)) * reach;
			Vec3 at = from.lerp(to, along[i]);
			double top = roofs.top(at.x, at.z), near = Mth.clamp((1.0 - along[i]) * far / 40.0, 0.0, 1.0);
			floor[i] = Double.isNaN(top) ? hover : Math.max(hover, top + clear * (0.4 + 0.6 * near));
			high[i] = Math.max(hover + (from.y - hover) * Math.pow(1.0 - s, 1.3), floor[i]);
		}
		// what stands ahead is cleared in good time, not all at once
		for (int pass = 0; pass < 8; pass++) {
			double[] was = high.clone();
			for (int i = 1; i <= over; i++) {
				high[i] = Math.max(floor[i], (was[i - 1] + 2.0 * was[i] + was[Math.min(over, i + 1)]) / 4.0);
			}
		}
		for (int i = over + 1; i <= n; i++) {
			double q = (double)(i - over) / (n - over);
			along[i] = reach + (1.0 - reach) * Math.min(1.0, q * 1.6);
			high[i] = to.y + (high[over] - to.y) * Math.pow(1.0 - q, 1.8);
		}
		List<Vec3> way = new ArrayList<>();
		for (int i = 0; i <= n; i++) {
			Vec3 at = from.lerp(to, along[i]);
			way.add(new Vec3(at.x, high[i], at.z));
		}
		return List.copyOf(way);
	}
}

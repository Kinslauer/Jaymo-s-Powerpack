package com.jaymospowers.power.zfighter.incursion;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.compat.Stacked;
import com.jaymospowers.power.gravity.GravityTrainingField;
import com.jaymospowers.power.zfighter.farwatch.FarwatchMeetings;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.particle.v1.FabricParticleTypes;
import net.minecraft.core.Registry;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Gravity turning over under an {@link Incursion} (Andy, 2026-12-26: "incursions should gradually cause the gravity to invert,
 * pulling lighter things off the ground and into each other, but starting with water/dust particles"). As the other world
 * comes, its pull beats the ground's, for the lightest things first ({@link Stage}). This says how far on that is, on both
 * sides; what each stage does is done elsewhere
 * (things and small animals: {@link Adrift}; you: {@link Footing}; the ground: {@link Upheaval}; water: {@link Globe};
 * people: {@link Swept}).
 * <ul>
 * <li>Only on the world being fallen on, and in a stacked world only in the Overworld's own band ({@link #reaches}).</li>
 * <li>When it ends (Andy: "It depends how you win"): a world pushed away lets go gently over {@link #SETTLE}; one broken, or
 * one that lands, lets go all at once.</li>
 * </ul>
 */
public final class Upfall {
	// ---- tuning ----
	/** How gently it lets go of everything once the other world is pushed away (ticks). */
	static final int SETTLE = 600;
	/** How much of its fall an arrow or a thrown thing has lost as the worlds touch. */
	private static final double SHOT_LIFT = 0.7;

	/** What the pull is strong enough for, by how much of its way the other world has come. */
	public enum Stage {
		/** Dust, and drops off anything wet. Rain falls up. */
		DROPS(0.0F),
		/** Leaves, feathers and light things lying about; globes of water off ponds. */
		LEAVES(0.25F),
		/** Closing in: small animals, loose ground, and all of it drawing together. You are lighter. */
		GATHERING(0.5F),
		/** People, and the ground itself. */
		FOLK(0.75F),
		/** The last few minutes: it surges, and takes you too. */
		SURGES(0.95F);

		final float from;

		Stage(float from) {
			this.from = from;
		}

		/** How much of its way the other world has come when this begins (0-1). */
		public float from() {
			return this.from;
		}

		static Stage at(float near) {
			Stage at = DROPS;
			for (Stage stage : values()) {
				if (near >= stage.from) {
					at = stage;
				}
			}
			return at;
		}
	}

	/** The pull as it is: how much of its way the other world has come, and how much of the pull is left (1, or less as it lets go). */
	public record Pull(float near, float left) {
		public Stage stage() {
			return Stage.at(this.near);
		}

		public boolean has(Stage stage) {
			return this.near >= stage.from;
		}

		/** How far through {@code stage} it is (0 as it begins, 1 at its end and after). */
		public float into(Stage stage) {
			float to = stage == Stage.SURGES ? 1.0F : Stage.values()[stage.ordinal() + 1].from;
			return Mth.clamp((this.near - stage.from) / (to - stage.from), 0.0F, 1.0F);
		}
	}

	/** The world still being let go of, how near the other had come, and how much longer (ticks). */
	private record Ease(int world, float near, int left) {
	}

	/** A drop on its way up, and a grain of dust; only clients make them. */
	public static final SimpleParticleType DROP = particle("rising_drop"), DUST = particle("rising_dust");

	/** Each side's own (in one player's game both sides are here at once). */
	private static volatile List<Ease> server = List.of(), client = List.of();

	private Upfall() {
	}

	private static SimpleParticleType particle(String name) {
		return Registry.register(BuiltInRegistries.PARTICLE_TYPE, JaymosPowers.id(name), FabricParticleTypes.simple(true));
	}

	static void init() {
		// (loading the class registers the particles)
		Adrift.init();
		Upheaval.init();
		Globe.init();
		Swept.init();
		Impact.init();
		WorldPower.init();
		PatronPortion.init();
	}

	static void forget() {
		server = List.of();
		Adrift.forget();
		Footing.forget();
		Upheaval.forget();
		Globe.forget();
		Swept.forget();
		Impact.forget();
		Scorch.forget();
	}

	/** The pull on {@code level}, or null where there is none. */
	public static @Nullable Pull on(Level level) {
		Incursion.State state = level instanceof ServerLevel here ? Incursion.on(here) : Incursion.seen(level);
		if (state.on()) {
			return new Pull(state.near(), 1.0F);
		}
		for (Ease ease : level.isClientSide() ? client : server) {
			if (FallingSky.on(level, ease.world())) {
				return new Pull(ease.near(), ease.left() / (float) SETTLE);
			}
		}
		return null;
	}

	/** Whether the pull reaches the height {@code y} of {@code level}: in a stacked world, the Overworld's band and no other. */
	public static boolean reaches(Level level, double y) {
		return level.dimension() != Level.OVERWORLD || Stacked.realm(level, y) == Level.OVERWORLD;
	}

	/** (Server) Whether something keeps the ground's own pull at {@code at}: an Immense Field, or Dunna of the Farwatch. */
	static boolean held(ServerLevel level, Vec3 at) {
		return GravityTrainingField.holds(level, at) || FarwatchMeetings.steadies(level, at);
	}

	/** What share of its fall a shot keeps on {@code level}: arrows and thrown things fly flatter as the pull grows. */
	public static double shotDrop(Level level, double y) {
		Pull pull = on(level);
		return pull == null || !reaches(level, y) ? 1.0 : 1.0 - SHOT_LIFT * pull.near() * pull.left();
	}

	/** {@code now}, and what's left of {@code state}'s once it's over. */
	private static List<Ease> after(List<Ease> now, Incursion.State state, boolean atOnce) {
		List<Ease> next = new ArrayList<>(now);
		next.removeIf(e -> e.world() == state.target());
		if (!atOnce && state.on()) {
			next.add(new Ease(state.target(), state.near(), SETTLE));
		}
		return List.copyOf(next);
	}

	/** A tick less of each. */
	private static List<Ease> less(List<Ease> now) {
		return now.isEmpty() ? now : now.stream().filter(e -> e.left() > 1).map(e -> new Ease(e.world(), e.near(), e.left() - 1)).toList();
	}

	/** (Server) It's over: the pull goes {@code atOnce}, or gently. */
	static void over(Incursion.State state, boolean atOnce) {
		server = after(server, state, atOnce);
	}

	/** (Client) The same, as the server said it. */
	public static void seenOver(Incursion.State state, boolean atOnce) {
		client = after(client, state, atOnce);
	}

	static void tick(MinecraftServer running) {
		server = less(server);
		Impact.tick(running);
		Scorch.tick(running);
		Orchestrator.tick(running);
		Adrift.tick(running);
		Footing.tick(running);
		Upheaval.tick(running);
		Globe.tick(running);
		Swept.tick(running);
	}

	/** (Client, every tick the game runs) A little less of it left. */
	public static void drift() {
		client = less(client);
	}

	/** (Client) Left the world: nothing is being let go of. */
	public static void unseen() {
		client = List.of();
	}
}

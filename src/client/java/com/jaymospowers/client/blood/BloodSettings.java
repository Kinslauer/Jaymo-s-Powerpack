package com.jaymospowers.client.blood;

import com.jaymospowers.JaymosPowers;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Properties;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.network.chat.Component;

/**
 * How much blood this player sees (a pick from Cruor's ideas): Off, Light, Normal or Heavy, a button in Video Settings
 * ({@code BloodVideoSettingsMixin}). It scales what the client draws: the drops a spray throws, how long pools and
 * lasting stains are drawn, and how many stains are drawn at once (the oldest go first). The server keeps its lasting
 * stains (tracking, blood magic) the same for everyone; only how this player sees them changes. The F3 screen
 * shows the setting and how much blood is out ({@code BloodDebugLineMixin}). Saved in {@code config/jaymospowers-blood.properties}.
 * <p>
 * Andy: "we can make a setting to turn all blood off". Off ({@link #off}) draws none of it for this player: no drops,
 * pools, stains, prints or wall marks, no blood on bodies, corpses or what's held, no drips or flies, and none of
 * Jaymo's Kitchen's chunks and insides of a body blown apart or eaten (it asks {@link #off} by name). The bodies
 * themselves, and everything the server does with blood, stay as they are.
 * <p>
 * Andy's sliders (2026-12-17): how much blood, 0 to 200% ({@link #percent}, 0 is off; the four amounts above are stops on
 * it), and how opaque its stains are, 30 to 100% ({@link #opacity}).
 */
public final class BloodSettings {
	/** The choices: the share of drops drawn, and of how long a passing pool lies. */
	public enum Amount {
		OFF(0.0F, 0.0F, 0), LIGHT(0.5F, 0.5F, 1500), NORMAL(1.0F, 1.0F, 3000), HEAVY(1.6F, 1.5F, 6000);

		/** Where it stands on the amount slider (percent). */
		public int percent() {
			return Math.round(this.drops * 100.0F);
		}

		/** The share of drops drawn, the share of how long pools and stains are drawn, and the most stains drawn at once. */
		public final float drops, life;
		public final int stains;

		Amount(float drops, float life, int stains) {
			this.drops = drops;
			this.life = life;
			this.stains = stains;
		}

		public Component label() {
			return Component.translatable("options.jaymospowers.blood." + this.name().toLowerCase(Locale.ROOT));
		}
	}

	/** How much gore this player sees: the share of the extras beyond plain blood (ceiling drips, screen spatter, water clouds). */
	public enum Gore {
		LOW(0.5F), MEDIUM(1.0F), HIGH(1.5F);

		public final float share;

		Gore(float share) {
			this.share = share;
		}
	}

	/** The gore presets by the Blood button: a blood amount and a gore level each. */
	public enum Preset {
		LIGHT(Amount.LIGHT, Gore.LOW), CINEMATIC(Amount.NORMAL, Gore.MEDIUM), BRUTAL(Amount.HEAVY, Gore.HIGH);

		public final Amount amount;
		public final Gore gore;

		Preset(Amount amount, Gore gore) {
			this.amount = amount;
			this.gore = gore;
		}

		public Component label() {
			return Component.translatable("options.jaymospowers.gore." + this.name().toLowerCase(Locale.ROOT));
		}
	}

	/** The grey streamer safe draws blood in. */
	static final int SAFE_GREY = 0x8C8C8C;

	private static final String FILE = "jaymospowers-blood.properties", KEY = "amount", GORE_KEY = "gore", SAFE_KEY = "streamer_safe",
		PERCENT_KEY = "percent", OPACITY_KEY = "opacity";
	/** The sliders' ends and steps (percent). */
	public static final int MOST = 200, OPACITY_LEAST = 30, OPACITY_MOST = 100, STEP = 5;
	private static Amount amount = Amount.NORMAL;
	private static int percent = 100, opacity = 100;
	private static Gore gore = Gore.MEDIUM;
	private static boolean streamerSafe;
	private static boolean loaded;

	private BloodSettings() {
	}

	/** The stop on the amount slider nearest where it is (Off only at 0). */
	public static Amount amount() {
		if (!loaded) {
			loaded = true;
			load();
		}
		return amount;
	}

	/** How much blood, 0 to {@link #MOST} percent. */
	public static int percent() {
		amount();
		return percent;
	}

	/** How opaque stains are, {@link #OPACITY_LEAST} to 100 percent. */
	public static int opacity() {
		amount();
		return opacity;
	}

	/** The share of drops drawn (0 to 2). */
	public static float share() {
		return percent() / 100.0F;
	}

	/** The share of how long pools and stains are drawn: as the stops have it, between them in step. */
	public static float lifeShare() {
		return scaled(a -> a.life);
	}

	/** The most stains drawn at once. */
	public static int stainCap() {
		return Math.round(scaled(a -> (float) a.stains));
	}

	/** A stop's value, worked out for where the slider is between the stops (past Heavy, on in step). */
	private static float scaled(java.util.function.ToDoubleFunction<Amount> of) {
		int p = percent();
		Amount[] stops = Amount.values();
		for (int i = 1; i < stops.length; i++) {
			if (p <= stops[i].percent() || i == stops.length - 1) {
				Amount lo = stops[i - 1], hi = stops[i];
				float t = (p - lo.percent()) / (float) (hi.percent() - lo.percent());
				return (float) Math.max(0.0, of.applyAsDouble(lo) + (of.applyAsDouble(hi) - of.applyAsDouble(lo)) * t);
			}
		}
		return (float) of.applyAsDouble(Amount.NORMAL);
	}

	/** Sets the amount slider ({@code to} percent, 0 to {@link #MOST}). */
	public static void setPercent(int to) {
		amount();
		percent = Math.clamp(to, 0, MOST);
		amount = nearest(percent);
		save();
	}

	/** Sets how opaque stains are ({@code to} percent). */
	public static void setOpacity(int to) {
		amount();
		opacity = Math.clamp(to, OPACITY_LEAST, OPACITY_MOST);
		save();
	}

	private static Amount nearest(int p) {
		if (p == 0) {
			return Amount.OFF;
		}
		Amount best = Amount.NORMAL;
		for (Amount a : Amount.values()) {
			if (a != Amount.OFF && Math.abs(a.percent() - p) < Math.abs(best.percent() - p)) {
				best = a;
			}
		}
		return best;
	}

	/** Whether this player has blood (and gore) turned off altogether. */
	public static boolean off() {
		return percent() == 0;
	}

	/** How much gore this player sees. */
	public static Gore gore() {
		amount();
		return gore;
	}

	/**
	 * Streamer safe: blood draws as grey dust ({@link #tint}), severed parts and gibs aren't drawn, living bodies are drawn
	 * whole and wound marks are hidden. Drawers ask this by name.
	 */
	public static boolean streamerSafe() {
		amount();
		return streamerSafe;
	}

	/** {@code color} (RGB) as this player sees blood of it: grey dust when streamer safe. */
	public static int tint(int color) {
		return streamerSafe() ? SAFE_GREY : color;
	}

	public static void set(Amount to) {
		amount();
		amount = to;
		percent = to.percent();
		save();
	}

	public static void setStreamerSafe(boolean on) {
		amount();
		streamerSafe = on;
		save();
	}

	/** The preset this player's blood and gore match, or null if they differ from all of them. */
	public static @org.jspecify.annotations.Nullable Preset preset() {
		for (Preset preset : Preset.values()) {
			if (preset.amount.percent() == percent() && preset.gore == gore) {
				return preset;
			}
		}
		return null;
	}

	/** Picks a gore preset: its blood amount and gore level, and its hit reaction strength ({@link #setHitReactionStrength}). */
	public static void set(Preset preset) {
		amount();
		amount = preset.amount;
		percent = preset.amount.percent();
		gore = preset.gore;
		save();
		setHitReactionStrength(preset);
	}

	/** How hard a preset makes hits move bodies (flinch, shove), as {@link com.jaymospowers.client.MotionSettings}' scale. */
	static final float LIGHT_REACTIONS = 0.6F, CINEMATIC_REACTIONS = 1.0F, BRUTAL_REACTIONS = 1.4F;

	/** Sets how hard hits make bodies react for {@code preset}: Light gentle, Cinematic normal, Brutal strong. */
	public static void setHitReactionStrength(Preset preset) {
		com.jaymospowers.client.MotionSettings.setReactionScale(switch (preset) {
			case LIGHT -> LIGHT_REACTIONS;
			case CINEMATIC -> CINEMATIC_REACTIONS;
			case BRUTAL -> BRUTAL_REACTIONS;
		});
	}

	private static void save() {
		loaded = true;
		Properties props = new Properties();
		props.setProperty(KEY, amount.name());
		props.setProperty(GORE_KEY, gore.name());
		props.setProperty(SAFE_KEY, Boolean.toString(streamerSafe));
		props.setProperty(PERCENT_KEY, Integer.toString(percent));
		props.setProperty(OPACITY_KEY, Integer.toString(opacity));
		try (OutputStream out = Files.newOutputStream(file())) {
			props.store(out, "Jaymo's Powers: how much blood you see (OFF, LIGHT, NORMAL, HEAVY; percent 0-200), stain opacity (30-100), the gore level (LOW, MEDIUM, HIGH) and streamer safe");
		} catch (IOException e) {
			JaymosPowers.LOGGER.warn("Couldn't save the blood setting", e);
		}
	}

	private static void load() {
		Path path = file();
		if (!Files.isRegularFile(path)) {
			return;
		}
		Properties props = new Properties();
		try (InputStream in = Files.newInputStream(path)) {
			props.load(in);
			amount = Amount.valueOf(props.getProperty(KEY, Amount.NORMAL.name()).trim().toUpperCase(Locale.ROOT));
			gore = Gore.valueOf(props.getProperty(GORE_KEY, Gore.MEDIUM.name()).trim().toUpperCase(Locale.ROOT));
			streamerSafe = Boolean.parseBoolean(props.getProperty(SAFE_KEY, "false").trim());
			// (an older file has only the amount: the slider stands at its stop)
			percent = Math.clamp(Integer.parseInt(props.getProperty(PERCENT_KEY, Integer.toString(amount.percent())).trim()), 0, MOST);
			opacity = Math.clamp(Integer.parseInt(props.getProperty(OPACITY_KEY, "100").trim()), OPACITY_LEAST, OPACITY_MOST);
			amount = nearest(percent);
		} catch (IOException | IllegalArgumentException e) {
			JaymosPowers.LOGGER.warn("Couldn't read the blood setting; using Normal", e);
			amount = Amount.NORMAL;
			gore = Gore.MEDIUM;
			streamerSafe = false;
			percent = 100;
			opacity = 100;
		}
	}

	private static Path file() {
		return FabricLoader.getInstance().getConfigDir().resolve(FILE);
	}
}

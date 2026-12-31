package com.jaymoskingdoms.world.hunters;

import com.jaymoskingdoms.Fx;
import com.jaymoskingdoms.JaymosKingdoms;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;

/**
 * Mutagens (Hunter's Road, patch 11, "T-A2"): hold enough toxin for long enough and the body crosses a threshold and
 * <i>mutates</i>, three steps deep, in the direction of the poison leans it has been taking. It lives on the body side
 * (heritage and blood), not as a Power: the state is an attachment of ours, kept for the life (a final death or a new life wipes
 * every attachment of ours, as it does a class and a heritage), and Powers' toxicity is only asked ({@link ToxinLink}).
 * <h2>The crossing</h2>
 * Each step has a load line ({@link #LINES}) and a time ({@link #HOLD_SECONDS}): the seconds spent with the load past the
 * line are counted (a second under it takes one back, so a dip doesn't lose it all) and when they are enough the body steps
 * deeper. The first step needs a direction: the lean taken most lately, at least {@link #MIN_LEAN} load units of it
 * (Powers' {@code Leans.leans}); the body keeps that direction through its steps. The deepest line is the harm line of an
 * untrained body, so the last step takes tolerance or a reckless body. Past the first step no lean can turn it.
 * <h2>The six leans onto the six mutations</h2>
 * forest to <b>beast</b> (the wild and living), sea to <b>water</b>, cold to <b>hollow</b> (the drained and the pale),
 * decay to <b>necrotic</b>, heat to <b>infernal</b>, and the Nether's (sulphur and shadow) to <b>spirit</b> (the unseen).
 * <h2>Changing back</h2>
 * Under {@link #KEEP_LOAD} the body begins to change back: {@link #FADE_SECONDS} of it loses a step. T-N1: a soak in a hot spring
 * or a seat by a fire (Powers calls {@link #sweat} each second of it) counts {@link #SWEAT_SECONDS} more, and that, below
 * {@link #SWEAT_LOAD}, even before the load is out.
 * <p>No screen text: the body shows it ({@code MutationLooks}), the sounds and particles of each gift show it, and the toxin
 * gauge lists it. The gifts are {@link MutationGifts}'. Changed hunters on the road ({@link ChangedHunters}) carry one too.
 */
public final class Mutagens {
	// ---- tuning ----
	/** The deepest step. */
	public static final int MAX_STEP = 3;
	/** The load (of 1000) to hold to reach each step, and for how many seconds. */
	static final int[] LINES = {550, 650, 750};
	static final int[] HOLD_SECONDS = {45, 90, 150};
	/** Load units of one lean that must have been taken lately to lean that way. */
	static final int MIN_LEAN = 60;
	/** Under this load a mutation begins to fade; a step is lost after this many seconds of it. */
	static final int KEEP_LOAD = 150;
	static final int FADE_SECONDS = 150;
	/** Sweating it out: each second of a soak or a fire counts this many fade seconds, while the load is under {@link #SWEAT_LOAD}. */
	static final int SWEAT_SECONDS = 4, SWEAT_LOAD = 400;
	/** A changed hunter on the road: its step by its kind (trader, teacher, hireling: the hireling has gone deepest); the mutation is by who it is. */
	static final int[] ROAD_STEPS = {1, 2, 3};

	/** The six mutations, and the poison lean (Powers' {@code Leans.Lean#id}) each follows. */
	public enum Kind {
		BEAST("forest", 0xC8A050), WATER("sea", 0x58C8D8), HOLLOW("cold", 0xB8D0E8), NECROTIC("decay", 0x7AA058), INFERNAL("heat", 0xFF7A20),
		SPIRIT("nether", 0xB48CFF);

		public final String lean;
		/** The colour of its sparks and sounds' particles. */
		public final int color;

		Kind(String lean, int color) {
			this.lean = lean;
			this.color = color;
		}

		public String key() {
			return this.name().toLowerCase(Locale.ROOT);
		}

		/** {@code mutagen.jaymoskingdoms.<key>}. */
		public String langKey() {
			return "mutagen.jaymoskingdoms." + key();
		}

		static @Nullable Kind ofLean(String lean) {
			for (Kind k : values()) {
				if (k.lean.equals(lean)) {
					return k;
				}
			}
			return null;
		}
	}

	/** The body's mutation: {@code step | kind ordinal << 2}; step 0 means none. Saved, kept through the life, synced to everyone (they see it). */
	public static final AttachmentType<Integer> BODY = AttachmentRegistry.create(JaymosKingdoms.id("mutation"),
		builder -> builder.persistent(Codec.INT).copyOnDeath().syncWith(ByteBufCodecs.VAR_INT, AttachmentSyncPredicate.all()));

	/** The seconds counted towards the next step and towards fading, kept for the life; not synced. */
	record Progress(int climb, int fade) {
		static final Progress NONE = new Progress(0, 0);
		static final Codec<Progress> CODEC = RecordCodecBuilder.create(i -> i.group(Codec.INT.fieldOf("climb").forGetter(Progress::climb),
			Codec.INT.fieldOf("fade").forGetter(Progress::fade)).apply(i, Progress::new));
	}

	static final AttachmentType<Progress> PROGRESS = AttachmentRegistry.create(JaymosKingdoms.id("mutation_progress"),
		builder -> builder.persistent(Progress.CODEC).copyOnDeath());

	/** The mutated that aren't players (a changed hunter), so their gifts are kept up. */
	private static final Set<LivingEntity> OTHERS = Collections.newSetFromMap(new WeakHashMap<>());

	private Mutagens() {
	}

	public static void register() {
		ServerTickEvents.END_SERVER_TICK.register(Mutagens::tick);
		ServerEntityEvents.ENTITY_LOAD.register((entity, world) -> {
			if (entity instanceof LivingEntity living && !(entity instanceof Player) && step(entity) > 0) {
				OTHERS.add(living);
			}
		});
		ServerEntityEvents.ENTITY_UNLOAD.register((entity, world) -> {
			if (entity instanceof LivingEntity living) {
				OTHERS.remove(living);
			}
		});
		MutationGifts.register();
		ToxinLink.onSweat(Mutagens::sweat);
		ToxinLink.onMutagens(player -> {
			Kind kind = kind(player);
			return kind == null ? List.of() : List.of(Component.translatable("mutagen.jaymoskingdoms.line", Component.translatable(kind.langKey()),
				Component.translatable("mutagen.jaymoskingdoms.step." + step(player))));
		});
		ToxinLink.onLongerBlack(MutationGifts::longerBlack);
		// the road's changed hunters carry a mutation that fits their kind
		ChangedHunters.addMark((hunter, kind) -> {
			Kind[] kinds = Kind.values();
			Kind mutation = kinds[Math.floorMod(hunter.getUUID().hashCode(), kinds.length)];
			give(hunter, mutation, ROAD_STEPS[Math.min(kind.ordinal(), ROAD_STEPS.length - 1)]);
		});
	}

	// ---- reading (both sides) ------------------------------------------------------------------------------------------------

	/** {@code entity}'s mutation, or null. */
	public static @Nullable Kind kind(@Nullable Entity entity) {
		Integer code = entity == null ? null : entity.getAttached(BODY);
		return code == null || (code & 3) == 0 ? null : Kind.values()[Math.min(Kind.values().length - 1, code >> 2)];
	}

	/** How deep {@code entity}'s mutation is, 0 to {@link #MAX_STEP} (0: none). */
	public static int step(@Nullable Entity entity) {
		Integer code = entity == null ? null : entity.getAttached(BODY);
		return code == null ? 0 : code & 3;
	}

	/** Whether {@code entity} has this mutation at {@code atLeast} or deeper. */
	public static boolean is(@Nullable Entity entity, Kind kind, int atLeast) {
		return kind(entity) == kind && step(entity) >= atLeast;
	}

	/** Whether {@code entity} sees in the dark as a mutation lets it (a hollow body, from its first step): {@link Darkvision}. */
	public static boolean nightSight(@Nullable Entity entity) {
		return is(entity, Kind.HOLLOW, 1);
	}

	// ---- changing it (server) ------------------------------------------------------------------------------------------------

	/** Puts {@code kind} at {@code step} on {@code entity} (a changed hunter on the road, or a player by command): its gifts and look at once. */
	public static void give(LivingEntity entity, Kind kind, int step) {
		int s = Math.max(0, Math.min(MAX_STEP, step));
		if (s == 0) {
			clear(entity);
			return;
		}
		entity.setAttached(BODY, s | kind.ordinal() << 2);
		if (!(entity instanceof Player)) {
			OTHERS.add(entity);
		}
		MutationGifts.refresh(entity);
	}

	/** Takes the mutation off {@code entity} (a new life, a command, a body gone back). */
	public static void clear(LivingEntity entity) {
		entity.removeAttached(BODY);
		entity.removeAttached(PROGRESS);
		OTHERS.remove(entity);
		MutationGifts.refresh(entity);
	}

	private static Progress progress(Entity e) {
		return e.getAttachedOrElse(PROGRESS, Progress.NONE);
	}

	private static void setProgress(Entity e, int climb, int fade) {
		Progress now = progress(e);
		if (now.climb() != climb || now.fade() != fade) {
			if (climb == 0 && fade == 0) {
				e.removeAttached(PROGRESS);
			} else {
				e.setAttached(PROGRESS, new Progress(climb, fade));
			}
		}
	}

	private static void tick(MinecraftServer server) {
		MutationGifts.tick(server);
		if (server.getTickCount() % 20 != 0) {
			return;
		}
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (!player.isAlive() || player.isSpectator()) {
				continue;
			}
			if (!player.isCreative() && ToxinLink.present()) {
				cross(player);
			}
			MutationGifts.refresh(player);
		}
		for (LivingEntity other : List.copyOf(OTHERS)) {
			if (!other.isAlive() || other.isRemoved()) {
				OTHERS.remove(other);
			} else {
				MutationGifts.refresh(other);
			}
		}
	}

	/** One second of {@code player}'s toxin against the crossing and the fading. */
	private static void cross(ServerPlayer player) {
		int total = ToxinLink.total(player);
		Progress p = progress(player);
		int step = step(player);
		Kind kind = kind(player);
		int climb = p.climb(), fade = p.fade();
		if (step < MAX_STEP) {
			Kind lean = kind != null ? kind : dominant(player);
			if (lean != null && total >= LINES[step]) {
				climb++;
			} else if (climb > 0) {
				climb--;
			}
			if (lean != null && climb >= HOLD_SECONDS[step]) {
				change(player, lean, step + 1);
				setProgress(player, 0, 0);
				return;
			}
		}
		if (step > 0 && total < KEEP_LOAD) {
			fade++;
		} else if (fade > 0 && total >= KEEP_LOAD) {
			fade = 0;
		}
		if (step > 0 && fade >= FADE_SECONDS) {
			change(player, kind, step - 1);
			setProgress(player, climb, 0);
			return;
		}
		setProgress(player, climb, fade);
	}

	/** The mutation the leans taken lately point to (the most taken, at least {@link #MIN_LEAN}), or null. */
	private static @Nullable Kind dominant(ServerPlayer player) {
		Kind best = null;
		int most = MIN_LEAN - 1;
		for (Map.Entry<String, Integer> e : ToxinLink.leans(player).entrySet()) {
			Kind k = Kind.ofLean(e.getKey());
			if (k != null && e.getValue() > most) {
				most = e.getValue();
				best = k;
			}
		}
		return best;
	}

	/** The body steps to {@code step} of {@code kind} (0: back to itself), with the sound and the cloud of it; a first change earns the hunter's eyes. */
	private static void change(ServerPlayer player, @Nullable Kind kind, int step) {
		int before = step(player);
		if (kind == null || step <= 0) {
			clear(player);
		} else {
			player.setAttached(BODY, step | kind.ordinal() << 2);
			if (before == 0) {
				ToxinLink.earnEyes(player);
			}
			MutationGifts.refresh(player);
		}
		if (player.level() instanceof ServerLevel level) {
			boolean deeper = step > before;
			level.playSound(null, player.getX(), player.getY(), player.getZ(), deeper ? SoundEvents.ZOMBIE_VILLAGER_CONVERTED : SoundEvents.ZOMBIE_VILLAGER_CURE,
				SoundSource.PLAYERS, 0.8F, deeper ? 0.6F + 0.1F * step : 1.2F);
			Kind shown = kind != null ? kind : Kind.NECROTIC;
			level.sendParticles(Fx.mote(shown.color, 0.8F), player.getX(), player.getY(0.6), player.getZ(), 16, 0.4, 0.6, 0.4, 0.04);
			level.sendParticles(Fx.miasma(shown.color, 0.9F), player.getX(), player.getY(0.5), player.getZ(), 6, 0.4, 0.5, 0.4, 0.01);
		}
	}

	/** From Powers, each second {@code player} sweats toxin out: a mutation fades sooner (T-N1). */
	private static void sweat(ServerPlayer player) {
		if (step(player) == 0 || ToxinLink.total(player) >= SWEAT_LOAD) {
			return;
		}
		Progress p = progress(player);
		setProgress(player, p.climb(), p.fade() + SWEAT_SECONDS);
	}
}

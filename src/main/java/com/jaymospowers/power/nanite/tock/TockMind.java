package com.jaymospowers.power.nanite.tock;

import com.jaymospowers.power.nanite.NaniteBody;
import com.jaymospowers.power.nanite.form.EnergyRules;
import com.jaymospowers.power.nanite.form.NanoAttachments;
import com.jaymospowers.power.nanite.form.NanoFeatures;
import com.jaymospowers.power.nanite.form.NanoForm;
import com.jaymospowers.power.nanite.form.NanoState;
import com.jaymospowers.power.nanite.net.NanoPayloads;
import com.jaymospowers.rig.RigMind;
import com.jaymospowers.rig.RigNet;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * Tock, the Mad Tinkerer's nanite AI, living in whoever took a copy in (Andy's nanite picks A4, A6, T1 to T7, R4; every line
 * approved 2026-12-09, lang part {@code nanite_tock.json}). Heard only by its host, on the action bar, said aloud in its own
 * voice where the line has a clip ({@link #voice}; lines with a number in them keep the amethyst chime):
 * <ul>
 * <li>warnings, from the same look as the Rig Mind's ({@link RigMind#dangers}), seeing further as it levels;</li>
 * <li>energy running low or out;</li>
 * <li>suggestions for the power that fits what's ahead (only powers you have), and the first time each is useful, a tip card
 * on how it works ({@link NanoPayloads.TockOrder#TEACH});</li>
 * <li>a remark when the cushion soaks a fall that would have hurt badly ({@link #caught});</li>
 * <li>levels as its warnings prove right; with a Rig Mind in you too it says hello once and takes the lead (the Mind keeps to
 * the reactor, see RigMind.tick).</li>
 * </ul>
 * Chat commands are {@link TockTalk}.
 */
public final class TockMind {
	/** How often it looks around (ticks); the fewest ticks between two lines; the same warning not again for this long. */
	static final int EVERY = 5, GAP = 60, REPEAT = 600, REPEAT_URGENT = 160;
	/** A suggestion of one kind not again for this long (ticks): five minutes. */
	static final int REPEAT_SUGGEST = 6000;
	/** Energy: low below this share; out below this much. */
	static final float LOW = 0.15F, OUT = 1.0F;
	/** A fall soaked by the cushion that would have cost this much (half hearts) gets remarked on. */
	public static final float CAUGHT = 6.0F;
	/** A danger warning counts as right if you're alive this long after (ticks). */
	static final int PROOF_TICKS = 200;
	/** Warnings proved right to reach levels 2, 3 and 4; how much further it looks at each level above 1. */
	static final int[] LEVELS = {0, 10, 30, 60};
	static final double REACH_PER_LEVEL = 0.25;

	/** How many of its warnings have proved right (its level comes from this), kept with you. */
	public static final AttachmentType<Integer> PROVED = AttachmentRegistry.create(Identifier.fromNamespaceAndPath(NaniteBody.MOD_ID, "tock_proved"),
		builder -> builder.initializer(() -> 0).persistent(com.mojang.serialization.Codec.INT).copyOnDeath());
	/** The powers it has already taught (feature bits). */
	public static final AttachmentType<Long> TAUGHT = AttachmentRegistry.create(Identifier.fromNamespaceAndPath(NaniteBody.MOD_ID, "tock_taught"),
		builder -> builder.initializer(() -> 0L).persistent(com.mojang.serialization.Codec.LONG).copyOnDeath());
	/** Whether it has said hello to a Rig Mind in you. */
	public static final AttachmentType<Boolean> MET_RIG = AttachmentRegistry.create(Identifier.fromNamespaceAndPath(NaniteBody.MOD_ID, "tock_met_rig"),
		builder -> builder.initializer(() -> false).persistent(com.mojang.serialization.Codec.BOOL).copyOnDeath());

	/**
	 * (Andy's nanite pick B6) Tock asleep in a Swarm: they were born with the nanites, but its voice stays quiet until they
	 * meet the Mad Tinkerer, who wakes it ({@link #WAKE_NEAR}).
	 */
	public static final AttachmentType<Boolean> ASLEEP = AttachmentRegistry.create(Identifier.fromNamespaceAndPath(NaniteBody.MOD_ID, "tock_asleep"),
		builder -> builder.initializer(() -> false).persistent(com.mojang.serialization.Codec.BOOL).copyOnDeath());
	/** How near the Mad Tinkerer (blocks) a Swarm's sleeping Tock wakes. */
	static final double WAKE_NEAR = 8.0;
	/** The Swarm heritage's tag (Jaymo's Kingdoms puts it on whoever is of it). */
	public static final String SWARM_TAG = "jaymoskingdoms_heritage_swarm";
	/** The Mad Tinkerer's tag. */
	static final String TINKERER_TAG = "jaymospowers_scientist";

	/** (Andy's nanite suit pick c2) Whether it has told you it guides the back legs (said once, their first strike with it awake). */
	public static final AttachmentType<Boolean> GUIDED_LEGS = AttachmentRegistry.create(Identifier.fromNamespaceAndPath(NaniteBody.MOD_ID, "tock_guided_legs"),
		builder -> builder.initializer(() -> false).persistent(com.mojang.serialization.Codec.BOOL).copyOnDeath());

	/** The warnings, most urgent first: their Rig warning bit and line key. */
	private enum Warning {
		EXPLOSION(RigNet.WARN_EXPLOSION, true), PROJECTILE(RigNet.WARN_PROJECTILE, true), LAVA(RigNet.WARN_LAVA, true),
		VOID(RigNet.WARN_VOID, true), BEHIND(RigNet.WARN_BEHIND, false), LOW_HEALTH(RigNet.WARN_LOW_HEALTH, false);

		final int bit;
		final boolean urgent;

		Warning(final int bit, final boolean urgent) {
			this.bit = bit;
			this.urgent = urgent;
		}
	}

	/** What's ahead that a power fits: its line key and the power (feature bit) it needs. */
	enum Hint {
		GAP("gap", NanoFeatures.BRIDGE), DROP("drop", NanoFeatures.GLIDER), BARS("bars", NanoFeatures.SLIP),
		WALL("wall", NanoFeatures.LEGS);

		final String key;
		final long feature;

		Hint(final String key, final long feature) {
			this.key = key;
			this.feature = feature;
		}
	}

	private static final class State {
		long lastLine = Long.MIN_VALUE / 2;
		long proofAt;
		long lastLow = Long.MIN_VALUE / 2;
		long lastOut = Long.MIN_VALUE / 2;
		final long[] lastWarned = new long[Warning.values().length];
		final long[] lastHint = new long[Hint.values().length];

		State() {
			java.util.Arrays.fill(this.lastWarned, Long.MIN_VALUE / 2);
			java.util.Arrays.fill(this.lastHint, Long.MIN_VALUE / 2);
		}
	}

	private static final Map<UUID, State> STATES = new HashMap<>();

	private TockMind() {
	}

	public static void init() {
		ServerTickEvents.END_SERVER_TICK.register(TockMind::tick);
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			STATES.remove(handler.player.getUUID());
			com.jaymospowers.rig.RigVoice.forget(handler.player.getUUID());
			final String mine = handler.player.getUUID() + "/";
			REMARKED.keySet().removeIf(k -> k.startsWith(mine));
		});
		TockTalk.init();
		TockPilot.init();
		TockRescue.init();
	}

	/** Whether Tock lives in {@code player}, awake. */
	public static boolean in(final ServerPlayer player) {
		return NanoAttachments.get(player).absorbed() && !player.getAttachedOrElse(ASLEEP, false);
	}

	/** Whether {@code player} is of the Swarm heritage (Jaymo's Kingdoms): born with the nanites. */
	public static boolean swarmBorn(final net.minecraft.world.entity.player.Player player) {
		return player.entityTags().contains(SWARM_TAG);
	}

	/**
	 * (Andy's nanite pick B6) A Swarm has the nanites from the start, without being a Tinkerer: the starter powers, the rest to
	 * grow into, and Tock asleep until they meet the Mad Tinkerer. Once he's near, it wakes.
	 */
	private static void swarm(final ServerPlayer player) {
		final com.jaymospowers.power.nanite.form.NanoState state = NanoAttachments.get(player);
		if (swarmBorn(player) && !state.absorbed()) {
			com.jaymospowers.power.nanite.server.NanoServer.setForm(player,
				com.jaymospowers.power.nanite.form.NanoOpening.fresh(player, state.withAbsorbed(true)));
			player.setAttached(ASLEEP, true);
			return;
		}
		if (player.getAttachedOrElse(ASLEEP, false) && state.absorbed() && !player.level().getEntities((net.minecraft.world.entity.Entity) null,
			player.getBoundingBox().inflate(WAKE_NEAR), e -> e.isAlive() && e.entityTags().contains(TINKERER_TAG)).isEmpty()) {
			player.setAttached(ASLEEP, false);
			player.sendOverlayMessage(Component.translatable("message.jaymosnanites.tock.wake"));
			if (!voice(player, "wake")) {
				ping(player, 1.0F);
			}
		}
	}

	/** Tock wakes in {@code player} and says so (the gift that came back by itself, Andy's nanite suit pick v3): its wake line, aloud. */
	public static void wake(final ServerPlayer player) {
		player.setAttached(ASLEEP, false);
		player.sendOverlayMessage(Component.translatable("message.jaymosnanites.tock.wake"));
		if (!voice(player, "wake")) {
			ping(player, 1.0F);
		}
	}

	/** A power just opened to {@code player} ({@code bit}): awake, Tock says so and shows it; asleep, the card alone. */
	public static void opened(final ServerPlayer player, final long bit) {
		player.setAttached(TAUGHT, player.getAttachedOrElse(TAUGHT, 0L) | bit);
		if (in(player)) {
			say(player, "teach");
			ServerPlayNetworking.send(player, new NanoPayloads.TockOrder(NanoPayloads.TockOrder.TEACH, bit));
		} else {
			ServerPlayNetworking.send(player, new NanoPayloads.TockOrder(NanoPayloads.TockOrder.OPENED, bit));
		}
	}

	/** Its level (1 to 4), from how many of its warnings proved right. */
	public static int level(final ServerPlayer player) {
		final int proved = player.getAttachedOrElse(PROVED, 0);
		int level = 1;
		for (int i = 1; i < LEVELS.length; i++) {
			if (proved >= LEVELS[i]) {
				level = i + 1;
			}
		}
		return level;
	}

	private static void tick(final MinecraftServer server) {
		if (!LATER.isEmpty()) {
			final long now = server.overworld().getGameTime();
			LATER.removeIf(l -> {
				if (now < l.at()) {
					return false;
				}
				final ServerPlayer player = server.getPlayerList().getPlayer(l.player());
				if (player != null && in(player)) {
					say(player, l.key());
				}
				return true;
			});
		}
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if ((player.tickCount + player.getId()) % EVERY != 0) {
				continue;
			}
			if (player.tickCount % 20 < EVERY && player.isAlive() && !player.isSpectator()) {
				swarm(player);
			}
			if (!in(player) || !player.isAlive() || player.isSpectator()) {
				STATES.remove(player.getUUID());
				continue;
			}
			think(player);
		}
	}

	private static void think(final ServerPlayer player) {
		final State state = STATES.computeIfAbsent(player.getUUID(), u -> new State());
		final long now = player.level().getGameTime();
		if (state.proofAt != 0 && now >= state.proofAt) {
			state.proofAt = 0;
			prove(player);
		}
		// a Rig Mind in you too: hello, once, and Tock leads from then on
		if (!player.getAttachedOrElse(MET_RIG, false) && RigMind.awake(player)) {
			player.setAttached(MET_RIG, true);
			sayNow(player, state, now, "meet_rig", 1.2F);
			return;
		}
		if (now - state.lastLine < GAP) {
			return;
		}
		final int dangers = RigMind.dangers(player, 1.0 + REACH_PER_LEVEL * (level(player) - 1));
		for (Warning warning : Warning.values()) {
			if ((dangers & warning.bit) == 0 || now - state.lastWarned[warning.ordinal()] < (warning.urgent ? REPEAT_URGENT : REPEAT)) {
				continue;
			}
			state.lastWarned[warning.ordinal()] = now;
			if (state.proofAt == 0) {
				state.proofAt = now + PROOF_TICKS;
			}
			sayNow(player, state, now, "warn." + warning.name().toLowerCase(java.util.Locale.ROOT), warning.urgent ? 1.8F : 1.2F);
			return;
		}
		if (EnergyRules.fair(player)) {
			final float energy = NanoAttachments.energy(player);
			if (energy < OUT) {
				if (now - state.lastOut >= REPEAT) {
					state.lastOut = now;
					sayNow(player, state, now, "energy.out", 0.9F);
					return;
				}
			} else if (energy < EnergyRules.max(player) * LOW && now - state.lastLow >= REPEAT) {
				state.lastLow = now;
				sayNow(player, state, now, "energy.low", 1.0F);
				return;
			}
		}
		final Hint hint = (player.tickCount % 20 < EVERY) ? ahead(player) : null;
		if (hint != null && now - state.lastHint[hint.ordinal()] >= REPEAT_SUGGEST) {
			state.lastHint[hint.ordinal()] = now;
			sayNow(player, state, now, "hint." + hint.key, 1.3F);
			final long taught = player.getAttachedOrElse(TAUGHT, 0L);
			if ((taught & hint.feature) == 0) {
				// the first time this power is useful: "New trick. Try this." and how it works, on a tip card
				player.setAttached(TAUGHT, taught | hint.feature);
				ServerPlayNetworking.send(player, new NanoPayloads.TockOrder(NanoPayloads.TockOrder.TEACH, hint.feature));
			}
		}
	}

	/** A warning proved right: it learns, and remarks on each new level. */
	private static void prove(final ServerPlayer player) {
		final int before = level(player);
		player.setAttached(PROVED, player.getAttachedOrElse(PROVED, 0) + 1);
		final int after = level(player);
		if (after > before) {
			say(player, "level." + after);
		}
	}

	/** The cushion just soaked a fall that would have hurt badly. */
	public static void caught(final ServerPlayer player) {
		if (in(player)) {
			final State state = STATES.computeIfAbsent(player.getUUID(), u -> new State());
			sayNow(player, state, player.level().getGameTime(), "caught", 1.4F);
		}
	}

	/** Remarks made outside the look-around (at a bench, studying): when each was last made, per host. */
	private static final Map<String, Long> REMARKED = new HashMap<>();
	/** The same remark not again for this long (ticks): ten minutes. */
	static final int REPEAT_REMARK = 12000;

	/**
	 * Tock remarks on what its host is doing ({@code key}: "bench.build" building at a bench, "bench.study" studying an
	 * ability), if it lives in them and hasn't said so lately. Jaymo's Kingdoms calls this through NaniteBody.
	 */
	public static void remark(final ServerPlayer player, final String key) {
		if (!in(player)) {
			return;
		}
		final long now = player.level().getGameTime();
		final String id = player.getUUID() + "/" + key;
		final Long last = REMARKED.get(id);
		if (last != null && now - last < REPEAT_REMARK && now >= last) {
			return;
		}
		REMARKED.put(id, now);
		// a moment later, so whatever the bench itself says ("Built ...") is read first
		LATER.add(new Later(player.getUUID(), key, now + REMARK_DELAY));
	}

	/** (Approved line T2) Its host fed the nanites a mineral ({@link com.jaymospowers.power.nanite.form.Minerals}): now and then. */
	public static void ate(final ServerPlayer player) {
		if (!in(player)) {
			return;
		}
		final long now = player.level().getGameTime();
		final String id = player.getUUID() + "/energy.ate";
		final Long last = REMARKED.get(id);
		if (last != null && now - last < REPEAT_REMARK && now >= last) {
			return;
		}
		REMARKED.put(id, now);
		say(player, "energy.ate");
	}

	/** A remark said a moment after what prompted it (ticks). */
	static final int REMARK_DELAY = 40;

	private record Later(UUID player, String key, long at) {
	}

	private static final java.util.List<Later> LATER = new java.util.ArrayList<>();

	/**
	 * (Andy's nanite suit pick c2) The back legs struck beside its host: the first time with Tock awake, it says that it
	 * guides them now (they act a beat sooner and pick the nearest foe first, BackLegsServer).
	 */
	public static void guidingLegs(final ServerPlayer player) {
		if (in(player) && !player.getAttachedOrElse(GUIDED_LEGS, false)) {
			player.setAttached(GUIDED_LEGS, true);
			if (player.connection != null) {
				say(player, "legs.guide");
			}
		}
	}

	/** A line on the action bar, now. */
	private static void sayNow(final ServerPlayer player, final State state, final long now, final String key, final float pitch) {
		state.lastLine = now;
		player.sendOverlayMessage(line(key));
		if (!voice(player, key)) {
			ping(player, pitch);
		}
	}

	/** A line in Tock's voice on the action bar (chat commands answer this way too). */
	static void say(final ServerPlayer player, final String key, final Object... args) {
		STATES.computeIfAbsent(player.getUUID(), u -> new State()).lastLine = player.level().getGameTime();
		player.sendOverlayMessage(line(key, args));
		if (args.length > 0 || !voice(player, key)) {
			ping(player, 1.2F);
		}
	}

	/**
	 * (Andy, 2026-12-16: "use tts for the lines like the other rig voice") {@code key} said aloud in Tock's own voice, heard
	 * only by its host ({@code tools/voices/google_voices.py --tock}); false if the line has no clip or a voice is mid-line.
	 */
	static boolean voice(final ServerPlayer player, final String key) {
		// (Andy, 2026-12-16) in combat mode its voice goes layered and low, a few wobbling takes a line (tools/voices/tock_combat.py)
		final boolean combat = com.jaymospowers.combat.CombatStance.on(player) && com.jaymospowers.rig.RigVoice.voiced("tock_combat", key);
		return com.jaymospowers.rig.RigVoice.speakAs(player, combat ? "tock_combat" : "tock", key);
	}

	/** Tock heard an order and does it, with no words: just its chime (for orders whose lines wait on Andy's OK). */
	public static void chime(final ServerPlayer player) {
		STATES.computeIfAbsent(player.getUUID(), u -> new State()).lastLine = player.level().getGameTime();
		ping(player, 1.2F);
	}

	static MutableComponent line(final String key, final Object... args) {
		return Component.translatable("tock.jaymosnanites.prefix").withStyle(ChatFormatting.DARK_PURPLE)
			.append(Component.translatable("tock.jaymosnanites." + key, args).withStyle(ChatFormatting.LIGHT_PURPLE));
	}

	/** A soft amethyst chime only the host hears. */
	private static void ping(final ServerPlayer player, final float pitch) {
		player.connection.send(new ClientboundSoundPacket(BuiltInRegistries.SOUND_EVENT.wrapAsHolder(SoundEvents.AMETHYST_BLOCK_CHIME),
			SoundSource.PLAYERS, player.getX(), player.getY(), player.getZ(), 0.6F, pitch, player.getRandom().nextLong()));
	}

	// ---- what's ahead ------------------------------------------------------------------------------------------------------

	/** What a power you have fits, just ahead of where you're heading on foot as yourself (or null). */
	static Hint ahead(final ServerPlayer player) {
		final NanoState state = NanoAttachments.get(player);
		if (state.form() != NanoForm.HUMAN || player.isPassenger() || player.isInWater()) {
			return null;
		}
		final Vec3 motion = player.getDeltaMovement().multiply(1.0, 0.0, 1.0);
		if (motion.lengthSqr() < 0.0025) {
			return null; // standing still: nothing to suggest
		}
		final Vec3 heading = motion.normalize();
		final ServerLevel level = player.level();
		if (player.horizontalCollision) {
			final BlockState facing = level.getBlockState(at(player, heading, 0.8, 0.5));
			if (has(state, Hint.BARS) && (facing.is(Blocks.IRON_BARS) || facing.is(BlockTags.FENCES) || facing.is(Blocks.IRON_DOOR))) {
				return Hint.BARS;
			}
			if (has(state, Hint.WALL) && solid(level, at(player, heading, 0.8, 0.5)) && solid(level, at(player, heading, 0.8, 1.5))
				&& solid(level, at(player, heading, 0.8, 2.5)) && solid(level, at(player, heading, 0.8, 3.5))) {
				return Hint.WALL;
			}
			return null;
		}
		if (!player.onGround()) {
			return null;
		}
		final int first = drop(level, at(player, heading, 1.2, -0.5), 12);
		if (first >= 3) {
			// a gap: ground again at your level within a few blocks?
			for (double far = 2.2; far <= 6.2; far += 1.0) {
				if (drop(level, at(player, heading, far, -0.5), 1) == 0) {
					return has(state, Hint.GAP) ? Hint.GAP : null;
				}
			}
			return first > 10 && has(state, Hint.DROP) ? Hint.DROP : null;
		}
		return null;
	}

	private static boolean has(final NanoState state, final Hint hint) {
		return state.feature(hint.feature) && com.jaymospowers.power.nanite.form.WorldPowers.allows(hint.feature);
	}

	private static BlockPos at(final ServerPlayer player, final Vec3 heading, final double ahead, final double up) {
		return BlockPos.containing(player.getX() + heading.x * ahead, player.getY() + up + 0.01, player.getZ() + heading.z * ahead);
	}

	private static boolean solid(final ServerLevel level, final BlockPos pos) {
		return !level.getBlockState(pos).getCollisionShape(level, pos).isEmpty();
	}

	/** How many empty blocks there are going down from {@code top} before something solid (more than {@code most}: most + 1). */
	private static int drop(final ServerLevel level, final BlockPos top, final int most) {
		for (int d = 0; d <= most; d++) {
			if (solid(level, top.below(d))) {
				return d;
			}
		}
		return most + 1;
	}
}

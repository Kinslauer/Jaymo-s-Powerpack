package com.jaymoskingdoms;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSoundEntityPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.animal.golem.IronGolem;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.level.block.DecoratedPotBlock;
import net.minecraft.world.level.block.FlowerPotBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Recorded lines townsfolk say at moments of play, voiced and over their heads. Andy (2026-12-30), on the voices of Vis's
 * Halfblade (used with permission, {@code licenses/halfblade}): "put the voice lines in game for now, where they fit". Those
 * that speak of its own people and places are left out.
 * <ul>
 * <li>Lifted by a power, they object ({@link #lifted}); seeing something else lifted, a man asks how long you've been able to.</li>
 * <li>A woman you strike without much harm isn't impressed; one you free from her chains is moved.</li>
 * <li>A pot or a pane broken by a man: he minds your feet. Leaving a man's talk where it snows: he minds your coat.</li>
 * <li>By an iron golem, a woman tells it off. Creeping about at night by a man's house, he knows somebody's there.</li>
 * </ul>
 * As every villager's voice, one line at a time ({@link VoiceGate}); a player hears the voice only if they know the speaker's
 * tongue ({@link Languages}), else only the bubble in it.
 */
public final class SpokenLines {
	/** A line: its clip's length (ticks), and how long before the same player hears it again (ticks). */
	enum Line {
		LIFT_MAN(77, 1200), LIFT_MAN_MM(30, 1200), LIFT_WOMAN(48, 1200), LIFT_CHILD(46, 1200), HOW_LONG(47, 24000), PUT_AWAY(50, 2400),
		YOU_CAME(65, 6000), YOUR_FEET(66, 6000), YOUR_COAT(72, 24000), LUMP_OF_TIN(71, 24000), SOMEBODY_THERE(96, 24000), THERE_YOU_ARE(33, 24000);

		final int ticks, again;

		Line(int ticks, int again) {
			this.ticks = ticks;
			this.again = again;
		}

		String key() {
			return this.name().toLowerCase(java.util.Locale.ROOT);
		}
	}

	/** How loud (between {@link VoiceGate}'s two: these clips are softer than the villagers' own), and how far they carry (blocks). */
	static final float VOLUME = 0.55F;
	static final double RANGE = 16.0;
	/** How near one must be to remark on a thing lifted, or broken (blocks). */
	static final double SEES = 12.0, BROKEN = 6.0;
	/** Struck for no more than this, and left with at least this share of their health, it's a poke and not an attack. */
	static final float POKE = 4.0F, WELL = 0.6F;
	/** How often idle moments are looked for (ticks); of those times, one in this many a golem's told off, a creeper-about called to. */
	static final int SWEEP = 100, GOLEM_ODDS = 20, CREEP_ODDS = 3;
	/** How near a golem, or somebody creeping about outside (blocks). */
	static final double GOLEM = 5.0, CREEP = 8.0;
	/** Called to, one found within this long is greeted (ticks). */
	static final int FOUND = 600;

	private static final Map<Line, Holder<SoundEvent>> SOUNDS = new HashMap<>();
	/** Player -> line -> game time they may hear it again. */
	private static final Map<UUID, Map<Line, Long>> AGAIN = new HashMap<>();

	/** {@code by} called out to somebody in the dark, till then. */
	private record Called(UUID by, long until) {
	}

	private static final Map<UUID, Called> CALLED = new HashMap<>();

	private SpokenLines() {
	}

	public static void register() {
		for (Line line : Line.values()) {
			Identifier id = JaymosKingdoms.id("voice.halfblade." + line.key());
			SOUNDS.put(line, Registry.registerForHolder(BuiltInRegistries.SOUND_EVENT, id, SoundEvent.createVariableRangeEvent(id)));
		}
		ServerLivingEntityEvents.AFTER_DAMAGE.register((hit, source, base, taken, blocked) -> {
			if (hit instanceof Villager v && source.getEntity() instanceof ServerPlayer player && source.getDirectEntity() == player && !blocked
				&& taken <= POKE && v.getHealth() >= v.getMaxHealth() * WELL && woman(v)) {
				say(v, player, Line.PUT_AWAY);
			}
		});
		PlayerBlockBreakEvents.AFTER.register((level, player, pos, state, entity) -> {
			if (level instanceof ServerLevel server && player instanceof ServerPlayer p && sharp(state)) {
				Villager near = near(server, p, BROKEN, v -> man(v) && v.hasLineOfSight(p));
				if (near != null) {
					say(near, p, Line.YOUR_FEET);
				}
			}
		});
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (server.getTickCount() % SWEEP == 0) {
				server.getPlayerList().getPlayers().forEach(SpokenLines::sweep);
			}
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			AGAIN.clear();
			CALLED.clear();
		});
	}

	/** (Jaymo's Powers' KingdomsCompat) {@code player} has taken hold of {@code what} with a power, and it leaves the ground. */
	public static void lifted(ServerPlayer player, Entity what) {
		if (what instanceof Villager v) {
			Line mans = v.getRandom().nextInt(4) == 0 ? Line.LIFT_MAN_MM : Line.LIFT_MAN;
			say(v, player, v.isBaby() ? Line.LIFT_CHILD : woman(v) ? Line.LIFT_WOMAN : mans);
			return;
		}
		Villager sees = near(player.level(), player, SEES, v -> man(v) && v.hasLineOfSight(what));
		if (sees != null) {
			say(sees, player, Line.HOW_LONG);
		}
	}

	/** {@code player} has broken {@code captive}'s chains. */
	static void freed(ServerPlayer player, Villager captive) {
		if (woman(captive)) {
			say(captive, player, Line.YOU_CAME);
		}
	}

	/** {@code player} leaves the talk of {@code speaker}. */
	public static void leftTalk(ServerPlayer player, Villager speaker) {
		BlockPos at = speaker.blockPosition();
		if (man(speaker) && speaker.getTradingPlayer() != player
			&& player.level().getBiome(at).value().coldEnoughToSnow(at, player.level().getSeaLevel())) {
			say(speaker, player, Line.YOUR_COAT);
		}
	}

	private static void sweep(ServerPlayer player) {
		ServerLevel level = player.level();
		if (player.isSpectator()) {
			return;
		}
		Called called = CALLED.get(player.getUUID());
		if (called != null) {
			if (level.getGameTime() > called.until) {
				CALLED.remove(player.getUUID());
			} else if (level.getEntity(called.by) instanceof Villager v && v.distanceToSqr(player) < CREEP * CREEP && v.hasLineOfSight(player)
				&& say(v, player, Line.THERE_YOU_ARE)) {
				CALLED.remove(player.getUUID());
			}
			return;
		}
		if (level.getRandom().nextInt(GOLEM_ODDS) == 0) {
			Villager by = near(level, player, SEES, v -> woman(v) && !level.getEntitiesOfClass(IronGolem.class, v.getBoundingBox().inflate(GOLEM)).isEmpty());
			if (by != null) {
				say(by, player, Line.LUMP_OF_TIN);
			}
		}
		if (player.isShiftKeyDown() && level.isDarkOutside() && level.canSeeSky(player.blockPosition()) && level.getRandom().nextInt(CREEP_ODDS) == 0) {
			Villager in = near(level, player, CREEP, v -> man(v) && !level.canSeeSky(v.blockPosition()) && !v.hasLineOfSight(player));
			if (in != null && say(in, player, Line.SOMEBODY_THERE)) {
				CALLED.put(player.getUUID(), new Called(in.getUUID(), level.getGameTime() + FOUND));
			}
		}
	}

	private static boolean sharp(BlockState state) {
		return state.getSoundType() == SoundType.GLASS || state.getBlock() instanceof FlowerPotBlock || state.getBlock() instanceof DecoratedPotBlock;
	}

	private static boolean woman(Villager v) {
		return !v.isBaby() && McaCompat.female(v);
	}

	private static boolean man(Villager v) {
		return !v.isBaby() && !McaCompat.female(v);
	}

	/** The nearest villager to {@code player} within {@code range} fit to speak whom {@code who} allows. */
	private static @org.jspecify.annotations.Nullable Villager near(ServerLevel level, ServerPlayer player, double range, Predicate<Villager> who) {
		return level.getEntitiesOfClass(Villager.class, player.getBoundingBox().inflate(range), v -> fit(v) && !Conversations.hushed(v) && who.test(v))
			.stream().min(java.util.Comparator.comparingDouble(player::distanceToSqr)).orElse(null);
	}

	private static boolean fit(Villager v) {
		return v.isAlive() && !v.isSleeping() && !v.isSilent() && !Downed.isDowned(v) && !CampNights.asleep(v) && !Hush.hushed(v);
	}

	/** {@code speaker} says {@code line} because of {@code player}, unless they've heard it lately or somebody is speaking. Whether it's said. */
	private static boolean say(Villager speaker, ServerPlayer player, Line line) {
		ServerLevel level = player.level();
		int now = level.getServer().getTickCount();
		Map<Line, Long> again = AGAIN.computeIfAbsent(player.getUUID(), k -> new HashMap<>());
		if (!fit(speaker) || speaker.level() != level || again.getOrDefault(line, 0L) > level.getGameTime() || VoiceGate.busy(speaker, now)
			|| VoiceGate.hearing(player, now)) {
			return false;
		}
		again.put(line, level.getGameTime() + line.again);
		VoiceGate.spoke(speaker, now, line.ticks);
		Speech.answer(level, speaker, Component.translatable("spoken.jaymoskingdoms." + line.key()), Speech.WHITE, RANGE);
		long seed = level.getRandom().nextLong();
		for (ServerPlayer p : level.players()) {
			if (p.distanceToSqr(speaker) <= RANGE * RANGE && !VoiceGate.hearing(p, now) && Languages.understands(p, speaker)) {
				VoiceGate.heard(p, now, line.ticks);
				// (from the speaker, not from where they were: they may be up in the air by the end of it)
				p.connection.send(new ClientboundSoundEntityPacket(SOUNDS.get(line), speaker.getSoundSource(), speaker, VOLUME, 1.0F, seed));
			}
		}
		return true;
	}
}

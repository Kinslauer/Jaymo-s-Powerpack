package com.jaymoskingdoms.night.vampires;

import com.jaymoskingdoms.Fx;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.Karma;
import com.jaymoskingdoms.Mana;
import com.jaymoskingdoms.night.undead.Reaper;
import com.jaymoskingdoms.spirits.Grue;
import com.jaymoskingdoms.spirits.Poses;
import com.jaymoskingdoms.spirits.SpiritState;
import com.jaymoskingdoms.spirits.SpiritVoice;
import com.jaymoskingdoms.spirits.Spirits;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;

/**
 * The noble keeper's fight against the blood. Andy (2026-12-02): "the vampires who do turn after having a noble spirit, one of
 * the 5, and gained from just killings, helping the people, and overall positive actions, will get aid in fighting off the evil
 * manifestations and ultimately become a dhamphir after multiple struggles and nights of fever, if you resist. Giving in will
 * ultimately manifest the grue in the same way it did before."
 * <ul>
 * <li><b>Who:</b> one turned (not half-turned by gold) who keeps one of the five, not in the Grue's hands, whose
 * {@link Karma#noble honour} is on the light side. Anyone else is turned as before; one who never met the spirits is answered
 * by the Grue ({@link Grue#bornTo}).</li>
 * <li><b>The aid:</b> every urge of the fever ({@link BloodFever#urge}) their spirit pulls with them: the break-free needs
 * {@link #AID} as many heaves, and the spirit speaks to them through it. The Grue's hold from giving in is halved while it
 * stands with them.</li>
 * <li><b>Resisting:</b> each urge torn free from is a struggle won. {@link #STRUGGLES} won over {@link #NIGHTS} different
 * nights of fever and the blood breaks: they wake a dhampir (no fever, no sun, no starving; the gifts kept), and the Grue's
 * hold from the fever is burnt off.</li>
 * <li><b>Giving in</b> (the fever's give-in key): the Grue's hold grows ({@link #GIVE_IN_HOLD}; a fight lost and fed anyway
 * {@link #FED_HOLD}). {@link #FALLS} times and the spirit can hold the door no longer: the struggle is over, they stay a vampire,
 * and the Grue goes on climbing toward them the way it always has, its trial and all.</li>
 * </ul>
 * The fever's Grue hold applies to every keeper, struggling or not: giving in to the blood is the dark.
 */
public final class DhampirStruggle {
	/** Struggles won, over this many nights, to wake a dhampir; falls that end it. */
	static final int STRUGGLES = 3, NIGHTS = 3, FALLS = 3;
	/** The share of the break-free heaves needed with the spirit pulling too. */
	static final float AID = 0.6F;
	/** The Grue's hold for giving in to the urge; for losing the fight and being fed anyway; taken off for tearing free. */
	static final float GIVE_IN_HOLD = 8.0F, FED_HOLD = 3.0F, FREE_EASE = 2.0F;
	/** While the struggle stands the fever's hold is this share. */
	static final float STRUGGLE_HOLD = 0.5F;
	/** Light for tearing free from the blood; for waking a dhampir. */
	static final float FREE_LIGHT = 1.0F, DHAMPIR_LIGHT = 5.0F;
	/** The hold burnt off when the blood breaks. */
	static final float BROKEN_EASE = 60.0F;

	/** Struggles won and given in to, the last night one was won, and the nights with one won. */
	public record State(int won, int fell, long lastNight, int nights) {
		static final Codec<State> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.INT.optionalFieldOf("won", 0).forGetter(State::won),
			Codec.INT.optionalFieldOf("fell", 0).forGetter(State::fell),
			Codec.LONG.optionalFieldOf("last_night", -1L).forGetter(State::lastNight),
			Codec.INT.optionalFieldOf("nights", 0).forGetter(State::nights)).apply(i, State::new));
	}

	/** On one struggling now. Saved, kept through death, never synced. */
	public static final AttachmentType<State> STRUGGLE = AttachmentRegistry.create(JaymosKingdoms.id("dhampir_struggle"),
		builder -> builder.persistent(State.CODEC).copyOnDeath());

	private DhampirStruggle() {
	}

	public static void register() {
		JaymosKingdoms.LOGGER.debug("dhampir struggle attachment: {}", STRUGGLE);
	}

	public static boolean struggling(Player player) {
		return player.hasAttached(STRUGGLE);
	}

	public static String describe(Player player) {
		State s = player.getAttached(STRUGGLE);
		return s == null ? "none" : "won " + s.won + " over " + s.nights + " nights, fell " + s.fell;
	}

	/** {@code player} has just turned ({@link VampirePlayers}; {@code half}: a dhampir already, by gold). Who stands with them, if anyone. */
	static void turned(ServerPlayer player, boolean half) {
		if (half) {
			return;
		}
		SpiritState spirit = Spirits.state(player);
		if (spirit != null && !Grue.born(spirit) && !Grue.taken(player) && Karma.noble(player)) {
			player.setAttached(STRUGGLE, new State(0, 0, -1L, 0));
			SpiritVoice.sayNow(player, spirit.kind(), "grue.turned");
			return;
		}
		if (spirit == null && !Reaper.has(player)) {
			// they never met the spirits: the Grue answers them
			Grue.bornTo(player);
		}
	}

	/** The fever's urge is on them: the heaves to break free, fewer with their spirit pulling too. */
	static int aid(ServerPlayer player, int needed) {
		SpiritState spirit = Spirits.state(player);
		if (!struggling(player) || spirit == null) {
			return needed;
		}
		Spirits.show(player, Poses.WARD);
		player.setAttached(Spirits.FLASH, player.level().getGameTime() * 8L + Spirits.FLASH_ACT);
		SpiritVoice.sayNow(player, spirit.kind(), "grue.aid");
		return Math.max(1, Math.round(needed * AID));
	}

	/** They tore free of an urge. */
	static void brokeFree(ServerPlayer player) {
		Grue.karma(player, -FREE_EASE, null);
		Karma.light(player, FREE_LIGHT, "restraint");
		State s = player.getAttached(STRUGGLE);
		SpiritState spirit = Spirits.state(player);
		if (s == null || spirit == null) {
			return;
		}
		long night = Vampires.nightIndex(player.level().getOverworldClockTime());
		State next = new State(s.won + 1, s.fell, night, s.nights + (night != s.lastNight ? 1 : 0));
		if (next.won >= STRUGGLES && next.nights >= NIGHTS) {
			broken(player, spirit);
			return;
		}
		player.setAttached(STRUGGLE, next);
		SpiritVoice.sayNow(player, spirit.kind(), "grue.held");
	}

	/** The fever was fed: {@code given}, they gave in to it; else they fought and lost. */
	static void fed(ServerPlayer player, boolean given) {
		State s = player.getAttached(STRUGGLE);
		float hold = (given ? GIVE_IN_HOLD : FED_HOLD) * (s != null ? STRUGGLE_HOLD : 1.0F);
		Grue.karma(player, hold, given ? "grue.fall" : null);
		if (s == null || !given) {
			return;
		}
		State next = new State(s.won, s.fell + 1, s.lastNight, s.nights);
		if (next.fell >= FALLS) {
			// the spirit can hold the door no longer
			player.removeAttached(STRUGGLE);
			Grue.lostStruggle(player);
			return;
		}
		player.setAttached(STRUGGLE, next);
	}

	/** The blood breaks: a dhampir wakes. */
	private static void broken(ServerPlayer player, SpiritState spirit) {
		player.removeAttached(STRUGGLE);
		Vampires.Vampire v = player.getAttached(Vampires.VAMPIRE);
		if (v == null) {
			return;
		}
		player.setAttached(Vampires.VAMPIRE, new Vampires.Vampire(Vampires.Kind.DHAMPIR.name().toLowerCase(java.util.Locale.ROOT), v.fedNight(), v.fedAt()));
		Grue.karma(player, -BROKEN_EASE, null);
		Karma.light(player, DHAMPIR_LIGHT, "dhampir");
		SpiritVoice.sayNow(player, spirit.kind(), "grue.dhampir");
		ServerLevel level = (ServerLevel)player.level();
		level.sendParticles(Fx.LIGHT, player.getX(), player.getY() + 1.0, player.getZ(), 40, 0.5, 0.8, 0.5, 0.06);
		level.sendParticles(Mana.MOTE, player.getX(), player.getY() + 1.0, player.getZ(), 30, 0.5, 0.8, 0.5, 0.04);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.PLAYERS, 1.2F, 0.8F);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BEACON_POWER_SELECT, SoundSource.PLAYERS, 0.8F, 0.6F);
		JaymosKingdoms.LOGGER.debug("{} fought the blood off with their spirit: a dhampir", player.getGameProfile().name());
	}
}

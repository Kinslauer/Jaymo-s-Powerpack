package com.jaymospowers.core;

import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.JaymosPowers;
import com.jaymospowers.api.Power;
import com.jaymospowers.api.PowerKey;
import com.jaymospowers.core.wounds.LimbUse;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.TextColor;
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.Permissions;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;

/** The power registry, who holds which power, and the survival awakening. */
public final class Powers {
	private static final Map<Identifier, Power> ALL = new LinkedHashMap<>();

	/** The player's own power, if they have one; ask {@link #of} or {@link #activeId} for the one in use, as a worn Xeno-Band isn't here. Saved, kept through death, and synced to every client (so others can see it). */
	public static final AttachmentType<Identifier> POWER = AttachmentRegistry.create(JaymosPowers.id("power"),
		builder -> builder.persistent(Identifier.CODEC).copyOnDeath().syncWith(Identifier.STREAM_CODEC, AttachmentSyncPredicate.all()));

	/** Survival ticks left until a powerless player awakens. Rolled the first time they're seen. */
	public static final AttachmentType<Integer> AWAKEN_IN = AttachmentRegistry.create(JaymosPowers.id("awaken_in"),
		builder -> builder.persistent(Codec.INT).copyOnDeath());

	/**
	 * Marks a countdown rolled with the 3-5 day timing. A countdown saved before it (rolled at 1-3 days) is stretched
	 * once by {@link #AWAKEN_STRETCH} so nobody awakens sooner than the new minimum.
	 */
	public static final AttachmentType<Boolean> AWAKEN_SLOW = AttachmentRegistry.create(JaymosPowers.id("awaken_slow"),
		builder -> builder.persistent(Codec.BOOL).copyOnDeath());

	/** Awakening comes after 3-5 Minecraft days (60-100 minutes) of survival play. */
	public static final int AWAKEN_MIN_TICKS = 72000;
	public static final int AWAKEN_MAX_TICKS = 120000;
	/** Added once to a countdown from the old 1-3 day timing (the difference between the old and new minimum). */
	private static final int AWAKEN_STRETCH = 48000;

	/**
	 * Checks that switch a player's power keys off for now (Resonance's Hush). Only presses are stopped: releases still
	 * go through, so nothing is left held.
	 */
	private static final List<java.util.function.Predicate<ServerPlayer>> SILENCERS = new ArrayList<>();

	/** Checks that pause a player's power altogether: its passive tick stops while one holds (Dampening). */
	private static final List<java.util.function.Predicate<ServerPlayer>> PAUSERS = new ArrayList<>();

	private Powers() {
	}

	/** Adds a check that pauses a player's power tick (see {@link #paused}). */
	public static void addPauser(java.util.function.Predicate<ServerPlayer> pauser) {
		PAUSERS.add(pauser);
	}

	/** Whether {@code player}'s power is shut away right now: no passive tick, and (with {@link #silenced}) no keys. */
	public static boolean paused(ServerPlayer player) {
		for (java.util.function.Predicate<ServerPlayer> pauser : PAUSERS) {
			if (pauser.test(player)) {
				return true;
			}
		}
		return false;
	}

	/** Lets go of every key the player's power was holding (a power being shut away mid-use). */
	public static void releaseKeys(ServerPlayer player) {
		for (PowerKey key : PowerKey.values()) {
			key(player, key, false);
		}
		mode(player, false);
		ultimate(player, false);
	}

	/** Adds a check that can switch a player's power keys off (see {@link #silenced}). */
	public static void addSilencer(java.util.function.Predicate<ServerPlayer> silencer) {
		SILENCERS.add(silencer);
	}

	/** Whether a press of {@code player}'s power keys (R G V B, Z, C) does nothing right now. */
	public static boolean silenced(ServerPlayer player) {
		for (java.util.function.Predicate<ServerPlayer> silencer : SILENCERS) {
			if (silencer.test(player)) {
				return true;
			}
		}
		return false;
	}

	public static <P extends Power> P register(P power) {
		if (ALL.putIfAbsent(power.id(), power) != null) {
			throw new IllegalStateException("power registered twice: " + power.id());
		}
		return power;
	}

	public static Collection<Power> all() {
		return Collections.unmodifiableCollection(ALL.values());
	}

	/** The powers fate can hand out ({@link Power#fated}): for random awakenings and the affinity choice. */
	public static List<Power> fated() {
		return ALL.values().stream().filter(Power::fated).toList();
	}

	public static @Nullable Power get(@Nullable Identifier id) {
		return id == null ? null : ALL.get(id);
	}

	/** By id path (e.g. "wind"), for commands. */
	public static @Nullable Power byName(String name) {
		return get(Identifier.tryParse(name.contains(":") ? name : JaymosPowers.MOD_ID + ":" + name));
	}

	/** The player's own power (apart from a worn Xeno-Band), or null. Works on both sides. */
	public static @Nullable Power own(Player player) {
		return get(player.getAttached(POWER));
	}

	/** The player's active power (a worn Xeno-Band while it is on, else their own), or null. Works on both sides. */
	public static @Nullable Power of(Player player) {
		if (com.jaymospowers.power.xenoform.XenoBands.wearing(player)) {
			return com.jaymospowers.power.xenoform.XenoformPower.INSTANCE;
		}
		return own(player);
	}

	/** The power {@code player}'s keys work: {@link #of}, or none while the Reef's star has put its own moves on them ({@code StarHost}). Both sides. */
	public static @Nullable Power keyed(Player player) {
		return com.jaymospowers.power.web.StarHost.keys(player) ? null : of(player);
	}

	/** The id of the player's active power ({@link #of}), even one this version doesn't know; null without one. Works on both sides. */
	public static @Nullable Identifier activeId(Player player) {
		return com.jaymospowers.power.xenoform.XenoBands.wearing(player) ? com.jaymospowers.power.xenoform.XenoformPower.ID : player.getAttached(POWER);
	}

	/** Whether {@code player} has {@code power}: their own, or one a Rubber-folk swallowed ({@link SwallowedPower}). */
	public static boolean has(Player player, Power power) {
		return of(player) == power || power != null && player.hasAttached(SwallowedPower.SWALLOWED) && SwallowedPower.swallowed(player) == power;
	}

	/** Gives the player {@code power} (or takes theirs away, for null). */
	public static void set(ServerPlayer player, @Nullable Power power) {
		if (power == null && com.jaymospowers.power.xenoform.XenoBands.wearing(player)) {
			com.jaymospowers.power.xenoform.XenoBands.unequipToInventory(player);
		}
		Power old = own(player);
		if (old == power) {
			return;
		}
		// (one holder per power, when the world asks for it)
		if (power != null && OneHolder.refuses(player, power)) {
			return;
		}
		// (a blood that takes no power: the Solmeri's, but for the Xeno-Band)
		if (HeavyBlood.refusesTold(player, power)) {
			return;
		}
		if (old != null) {
			old.onLost(player);
		} else if (power != null) {
			com.jaymospowers.power.xenoform.XenoBands.ownComes(player, power);
		}
		// a power given by hand (creative, /power set) comes complete; awaken() narrows it back to one ability
		Mastery.unlockAll(player);
		// a new power starts its fate fresh (not ascended, not corrupted)
		Fate.reset(player);
		if (power == null) {
			player.removeAttached(POWER);
		} else {
			player.setAttached(POWER, power.id());
			player.removeAttached(AWAKEN_IN);
			player.removeAttached(AWAKEN_SLOW);
			player.removeAttached(Callings.CALLING);
			player.removeAttached(Callings.WEAPON_KILLS);
			player.removeAttached(Callings.ARSENAL_KILLS);
			player.removeAttached(Callings.FIST_KILLS);
			power.onGained(player);
			if (com.jaymospowers.power.xenoform.XenoBands.besidePower(player)) {
				power.onDowned(player);
			}
		}
		OneHolder.record(player, power);
		Training.applyPerks(player);
	}

	/** Awakens a random power (a different one, if they already have one), with the full fanfare. */
	public static void awaken(ServerPlayer player) {
		List<Power> choices = new ArrayList<>(OneHolder.open(player, fated()));
		boolean negativeAlignment = com.jaymospowers.compat.KingdomsCompat.negativeAlignment(player);
		if (!negativeAlignment) {
			choices.remove(com.jaymospowers.power.darktide.DarktidePower.INSTANCE);
		}
		Power current = of(player);
		if (choices.size() > 1 && current != null) {
			choices.remove(current);
		}
		if (choices.isEmpty()) {
			// every power is held (one holder per power): try again in a while
			player.setAttached(AWAKEN_IN, AWAKEN_MIN_TICKS);
			return;
		}
		// a power that called them (Callings) always wins (the only way to an unfated power); then their affinity's,
		// almost always; otherwise fate decides
		Power called = Callings.power(player);
		if (called == com.jaymospowers.power.darktide.DarktidePower.INSTANCE && !negativeAlignment) {
			called = null;
		}
		Power leaning = Affinity.power(player);
		if (leaning == com.jaymospowers.power.darktide.DarktidePower.INSTANCE && !negativeAlignment) {
			leaning = null;
		}
		// (a power handed down by Kingdoms' Lineage is surer still)
		Power inherited = Affinity.inherited(player);
		player.removeAttached(Affinity.INHERITED);
		Power power = inherited != null && inherited != current ? inherited
			: called != null && called != current ? called
			: leaning != null && leaning != current && player.getRandom().nextFloat() < Affinity.CHANCE
			? leaning : choices.get(player.getRandom().nextInt(choices.size()));
		if (OneHolder.held(player, power)) {
			power = choices.get(player.getRandom().nextInt(choices.size()));
		}
		awakenAs(player, power);
	}

	/**
	 * (0.17.8) {@code player} awakens to {@code power}, starting small like any natural awakening (its first ability; the
	 * rest come with mastery), with the full fanfare. Jaymo's Kingdoms' "lost in time" life story calls this for Chrono.
	 */
	public static void awakenAs(ServerPlayer player, Power power) {
		if (OneHolder.refuses(player, power) || HeavyBlood.refusesTold(player, power)) {
			return;
		}
		set(player, power);
		// a natural awakening starts small: the rest of the abilities come with mastery
		Mastery.startFresh(player);
		Component name = power.name().copy().withStyle(style -> style.withColor(TextColor.fromRgb(power.color())).withBold(true));
		player.connection.send(new ClientboundSetTitlesAnimationPacket(10, 70, 20));
		player.connection.send(new ClientboundSetTitleTextPacket(Component.translatable("message.jaymospowers.awakened")));
		player.connection.send(new ClientboundSetSubtitleTextPacket(name));
		player.sendSystemMessage(Component.translatable("message.jaymospowers.awakened_chat", name)
			.append(" ").append(Component.translatable("message.jaymospowers.open_menu").withStyle(ChatFormatting.GRAY)));
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.TOTEM_USE, SoundSource.PLAYERS, 1.0F, 0.8F);
		player.level().sendParticles(MagicFx.LIGHT, player.getX(), player.getY() + 1.0, player.getZ(), 80, 0.4, 0.8, 0.4, 0.15);
	}

	static void tick(MinecraftServer server) {
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			Power power = of(player);
			// (0.19.29) the Mastery rank perks, kept in step (and taken off a player who lost their power)
			Training.tick(player);
			if (power != null) {
				// a fall is measured from its highest point: anything still moving up isn't falling yet (so a swing's or
				// a hover's ups and downs don't pile up into one huge fall)
				if (!player.onGround() && player.getY() > player.yo + 1.0E-3) {
					player.resetFallDistance();
				}
				// ((0.17.183) acting: what it moves of someone else is Will Over Flesh's to lessen)
				if (!paused(player)) {
					acting++;
					ServerPlayer was = actor;
					actor = player;
					try {
						com.jaymospowers.core.wounds.WillSkill.acting(player, () -> power.tick(player));
					} finally {
						acting--;
						actor = was;
					}
				}
				if (!com.jaymospowers.power.xenoform.XenoBands.besidePower(player)) {
					Mastery.tick(player);
				}
				continue;
			}
			// powerless: count down survival play towards the awakening
			if (player.isCreative() || player.isSpectator() || !player.isAlive()) {
				continue;
			}
			// one who gave their power up (the Draught of Release) does not wake another by themselves
			if (com.jaymospowers.alchemy.picks.GivingUp.settled(player)) {
				continue;
			}
			// nor one born to a blood that takes none (the Solmeri: Gravitas is theirs instead)
			if (HeavyBlood.is(player)) {
				continue;
			}
			Affinity.tick(player);
			Callings.tick(player);
			AwakeningDeeds.tick(player);
			if (of(player) != null) {
				continue;
			}
			Integer left = player.getAttached(AWAKEN_IN);
			if (left == null) {
				RandomSource random = player.getRandom();
				player.setAttached(AWAKEN_IN, AWAKEN_MIN_TICKS + random.nextInt(AWAKEN_MAX_TICKS - AWAKEN_MIN_TICKS + 1));
				player.setAttached(AWAKEN_SLOW, true);
				continue;
			}
			if (player.getAttached(AWAKEN_SLOW) == null) {
				// rolled under the old 1-3 day timing: stretch it once so it takes at least 3 days in all
				left += AWAKEN_STRETCH;
				player.setAttached(AWAKEN_SLOW, true);
			}
			left--;
			if (left <= 0) {
				awaken(player);
				continue;
			}
			player.setAttached(AWAKEN_IN, left);
			if (left == 6000 || left == 1200) {
				// foreshadowing: 5 minutes and 1 minute out
				player.sendOverlayMessage(Component.translatable(left == 6000 ? "message.jaymospowers.stirring" : "message.jaymospowers.stirring_soon")
					.withStyle(ChatFormatting.LIGHT_PURPLE, ChatFormatting.ITALIC));
				player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BEACON_POWER_SELECT, SoundSource.PLAYERS, 0.6F, 0.5F);
			}
		}
	}

	/** How deep the server is inside a power's own code (its tick, a key of its): harm dealt in there is the power's. */
	private static int acting;

	/** Whether a power's tick or key is running right now ({@code mortal/PvpCap}). */
	public static boolean actingNow() {
		return acting > 0;
	}

	/** (Awakening pick) Whose power is acting right now ({@link AbilityPower}), or null. */
	private static @Nullable ServerPlayer actor;

	public static @Nullable ServerPlayer actor() {
		return acting > 0 ? actor : null;
	}

	/** (Abilities in strings) A press of {@code key} made for {@code player} by a string's place, as if from the keyboard. */
	public static void press(ServerPlayer player, PowerKey key, boolean down) {
		key(player, key, down);
	}

	/** (Abilities in strings) The Power Mode key made for {@code player} by a string's place. */
	public static void pressMode(ServerPlayer player, boolean down) {
		mode(player, down);
	}

	static void key(ServerPlayer player, PowerKey key, boolean down) {
		if (down) {
			com.jaymospowers.fight.Swing.cancelRecovery(player);
		}
		// a Wind user's spirit, out of the body, touches nothing
		if (com.jaymospowers.core.wounds.OutOfBody.projecting(player.getUUID())) {
			return;
		}
		if (down) {
			com.jaymospowers.power.zfighter.parthenon.Moves.pressed(player, key);
		}
		Power power = keyed(player);
		// (0.17.108) no power of their own: R is a swallowed one's
		if (power == null && of(player) == null && key == PowerKey.ABILITY_1 && SwallowedPower.key(player, down)) {
			return;
		}
		// no power at all: the four keys are the moves anyone has
		if (power == null) {
			if (down) {
				// (Andy, 2026-11-28: "ways to cancel your string into combos using moves") a string gives way
			}
			if (com.jaymospowers.mortal.gravitas.GravitasKit.has(player)) {
				// (Andy's picks, 2026-12-24) the Solmeri blood: the Gravitas moves in their place
				com.jaymospowers.mortal.gravitas.GravitasKit.key(player, key, down);
			} else {
				com.jaymospowers.mortal.MortalKit.key(player, key, down);
			}
		}
		if (power != null && !Mastery.isUsable(player, key)) {
			if (down) {
				player.sendOverlayMessage(Component.translatable("message.jaymospowers.locked").withStyle(ChatFormatting.GRAY));
			}
			return;
		}
		if (down && power != null && silenced(player)) {
			return;
		}
		if (down && power != null) {
			// (Andy's Limb by Limb picks) a body that reforms itself stands up again on its next ability: its legs are back
			com.jaymospowers.core.handicap.Regenerators.abilityUsed(player);
		}
		// (0.15.136) a press the body can't make (a severed limb the ability is done with) never starts, and its release
		// is swallowed too
		int need = LimbUse.need(power, player, LimbUse.slot(key));
		if (refusedByLimbs(player, key.ordinal(), need, down)) {
			return;
		}
		if (down || PowerInput.isDown(player, key)) {
			com.jaymospowers.fight.FightMode.cast(player);
		}
		// (the Reef's star has the keys: their own power hears nothing of them)
		PowerInput.set(player, key, down && (power != null || of(player) == null));
		if (power != null) {
			// a power's key pressed or let go is a cast: in a fight no wind comes back for a moment (and none while it's held)
			com.jaymospowers.stamina.Feathers.act(player, 0);
		}
		if (down && power != null) {
			// a power's move cuts a string short, so it plays clean
		}
		if (power != null && player.isAlive() && !player.isSpectator()) {
			// a broken one throws the aim off
			acting++;
			ServerPlayer was = actor;
			actor = player;
			try {
				LimbUse.aimed(player, need, () -> com.jaymospowers.core.wounds.WillSkill.acting(player, () -> power.onKey(player, key, down)));
			} finally {
				acting--;
				actor = was;
			}
			if (down) {
				if (!com.jaymospowers.power.xenoform.XenoBands.besidePower(player)) {
					Mastery.used(player);
				}
				// (Awakening pick) an ability trial counts the press
				com.jaymospowers.core.trials.PowerTrials.used(player, key);
				Oddities.hold(player, Oddities.POWER + power.id().getPath(), Oddities.POWER_SEEN_TICKS);
			}
		}
	}

	/** The Power Mode key (Z): each power decides what it does (Web: Zip; Wind: its storm or tempest mode). */
	static void mode(ServerPlayer player, boolean down) {
		if (down) {
			com.jaymospowers.fight.Swing.cancelRecovery(player);
		}
		if (down) {
			com.jaymospowers.power.zfighter.parthenon.Moves.pressed(player, "mode");
		}
		// Z again calls a Wind user's spirit home
		if (com.jaymospowers.core.wounds.OutOfBody.projecting(player.getUUID())) {
			if (down) {
				com.jaymospowers.power.wind.WindSpirit.back(player);
			}
			return;
		}
		Power power = keyed(player);
		if (down && power != null && silenced(player)) {
			return;
		}
		if (down && power != null && player.isAlive()) {
			com.jaymospowers.core.handicap.Regenerators.abilityUsed(player);
		}
		int need = LimbUse.need(power, player, "mode");
		if (refusedByLimbs(player, MODE_BIT, need, down)) {
			return;
		}
		if (power != null && player.isAlive() && !player.isSpectator()) {
			// (a cast: a moment's wait for the wind in a fight)
			com.jaymospowers.stamina.Feathers.act(player, 0);
			LimbUse.aimed(player, need, () -> power.onMode(player, down));
			if (down) {
				Oddities.hold(player, Oddities.POWER + power.id().getPath(), Oddities.POWER_SEEN_TICKS);
			}
		}
	}

	/** The ascended ability's key: only an ascended power answers it (anyone else's press does nothing at all). */
	static void ultimate(ServerPlayer player, boolean down) {
		if (down) {
			com.jaymospowers.fight.Swing.cancelRecovery(player);
		}
		if (com.jaymospowers.core.wounds.OutOfBody.projecting(player.getUUID())) {
			return;
		}
		if (down) {
			com.jaymospowers.power.zfighter.parthenon.Moves.pressed(player, "ultimate");
		}
		Power power = keyed(player);
		if (power == null && com.jaymospowers.mortal.gravitas.GravitasKit.has(player)) {
			// (Andy's picks, 2026-12-24) the Solmeri blood: C is All of It once it has woken, and a lodestone's is Lodestar's pole
			if (down) {
				com.jaymospowers.fight.FightMode.cast(player);
			}
			com.jaymospowers.mortal.gravitas.WholeGold.key(player, down);
			return;
		}
		// (hold, wait, release) a single-press ultimate can be held charged and loosed on release
		if (power != null && power.ultimateHeld(player) && power.ultimateAnswers(player) && player.isAlive() && !player.isSpectator()
			&& !(down && silenced(player)) && UltimateHold.key(player, down, () -> {
				ultimateNow(player, true);
				ultimateNow(player, false);
			})) {
			return;
		}
		ultimateNow(player, down);
	}

	private static void ultimateNow(ServerPlayer player, boolean down) {
		Power power = keyed(player);
		if (down && power != null && silenced(player)) {
			return;
		}
		if (power != null && power.ultimateAnswers(player) && player.isAlive()
			&& !player.isSpectator()) {
			if (down) {
				com.jaymospowers.core.handicap.Regenerators.abilityUsed(player);
			}
			int need = LimbUse.need(power, player, "ultimate");
			if (refusedByLimbs(player, ULTIMATE_BIT, need, down)) {
				return;
			}
			// (a cast: a moment's wait for the wind in a fight)
			com.jaymospowers.stamina.Feathers.act(player, 0);
			if (down) {
				com.jaymospowers.fight.FightMode.cast(player);
			}
			LimbUse.aimed(player, need, () -> power.onUltimate(player, down));
			if (down) {
				Oddities.hold(player, Oddities.POWER + power.id().getPath(), Oddities.POWER_SEEN_TICKS);
			}
		}
	}

	/** (0.15.136) {@link #REFUSED}'s bits past the four ability keys. */
	private static final int MODE_BIT = 4, ULTIMATE_BIT = 5;
	/** (0.15.136) The keys each player pressed that their limbs refused (bits), so the release is swallowed as well. */
	private static final Map<java.util.UUID, Integer> REFUSED = new java.util.HashMap<>();

	/**
	 * (0.15.136) Whether this press (or its release) is refused because a limb {@code need} asks for is severed
	 * ({@link LimbUse}); a refused press says why.
	 */
	private static boolean refusedByLimbs(ServerPlayer player, int bit, int need, boolean down) {
		int refused = REFUSED.getOrDefault(player.getUUID(), 0);
		if (!down) {
			if ((refused & 1 << bit) == 0) {
				return false;
			}
			refused &= ~(1 << bit);
			if (refused == 0) {
				REFUSED.remove(player.getUUID());
			} else {
				REFUSED.put(player.getUUID(), refused);
			}
			return true;
		}
		if (LimbUse.usable(player, need)) {
			return false;
		}
		REFUSED.put(player.getUUID(), refused | 1 << bit);
		LimbUse.refuse(player, need);
		return true;
	}

	/** From the powers screen: creative players (and operators) may pick any power, or none. */
	static void choose(ServerPlayer player, String id) {
		// (/unlockall's pick of any power, for one who had none: every power, the legendary line too)
		if (player.getAttachedOrElse(TestUnlocks.PICK, false) && !id.isEmpty()) {
			boolean legendary = id.endsWith(TestUnlocks.LEGENDARY);
			Power picked = get(Identifier.tryParse(legendary ? id.substring(0, id.length() - TestUnlocks.LEGENDARY.length()) : id));
			if (picked != null) {
				TestUnlocks.picked(player, picked, legendary);
			}
			return;
		}
		if (!player.isCreative() && !player.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER)) {
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.creative_only"));
			return;
		}
		if (id.isEmpty()) {
			set(player, null);
			return;
		}
		// (an operator's own hand ignores one holder per power)
		Power power = get(Identifier.tryParse(id));
		// the screen doesn't offer a power fate can't give (the band only, for Xenoform); /power set still does
		if (power != null && power.fated()) {
			OneHolder.bypassed(() -> set(player, power));
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.chosen", power.name()));
		}
	}
}

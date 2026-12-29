package com.jaymoskingdoms;

import com.jaymoskingdoms.money.Money;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import org.jspecify.annotations.Nullable;

/**
 * The one who said no is made to forget (Andy's pick, 2026-12-28: "After a vote, the adviser who argued for another way
 * doesn't remember the meeting. You can find out who did it, and give it back. A short quest from the ruler's court.
 * Townsfolk only, never a player's memory.").
 * <ul>
 * <li><b>Starts after a council vote</b> ({@link SkyCouncil}): one NPC realm that attended has an adviser who argued against
 * the vote and returned home with no memory of the sitting.</li>
 * <li><b>Find out who did it:</b> speak to townsfolk or the adviser in that realm, then confront the court's caster (wizard
 * or necromancer) or the ruler to learn who ordered the silence and how to undo it.</li>
 * <li><b>Give it back:</b> return to the adviser with the counter-word or a Soul Lantern (Lantern Echoes lore) to restore
 * their memory — or choose to leave it buried. Townsfolk only; no player's memory is ever touched.</li>
 * </ul>
 * Kept in the Overworld attachment {@code forgotten_adviser}.
 */
final class ForgottenAdviser {
	// ---- tuning ----
	/** How many days an unfinished case stays open before fading. */
	static final long EXPIRES_DAYS = 20L;
	/** How far from the realm's seat we look for an adviser and court caster (blocks). */
	private static final double COURT_REACH = 72.0;
	/** Adviser's gratitude on having their memory restored: hearts, trust, coin (emeralds' worth) and XP levels. */
	static final int RESTORE_HEARTS = 15, RESTORE_TRUST = 25, RESTORE_COIN = 20, RESTORE_LEVELS = 3;
	private static final int LINES = 3;
	private static final String K = "talk.jaymoskingdoms.forgotten.";

	/** Stages of the short quest. */
	static final String NONE = "", OPEN = "open", SPOKEN = "spoken", FOUND = "found", RESTORED = "restored", BURIED = "buried";

	/**
	 * The current court case: which realm, whether the council voted to break it (the adviser argued the other way), the
	 * stage, the adviser's UUID and cached name, the court caster's UUID (empty if the realm has none), whether the player
	 * obtained the counter-word, and the day it started.
	 */
	record Case(int realm, boolean votedBreak, String stage, String adviser, String adviserName, String caster, boolean hasWord, long startedDay) {
		static final Case EMPTY = new Case(-1, false, NONE, "", "", "", false, -1L);
		static final Codec<Case> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.INT.optionalFieldOf("realm", -1).forGetter(Case::realm),
			Codec.BOOL.optionalFieldOf("voted_break", false).forGetter(Case::votedBreak),
			Codec.STRING.optionalFieldOf("stage", NONE).forGetter(Case::stage),
			Codec.STRING.optionalFieldOf("adviser", "").forGetter(Case::adviser),
			Codec.STRING.optionalFieldOf("adviser_name", "").forGetter(Case::adviserName),
			Codec.STRING.optionalFieldOf("caster", "").forGetter(Case::caster),
			Codec.BOOL.optionalFieldOf("has_word", false).forGetter(Case::hasWord),
			Codec.LONG.optionalFieldOf("started_day", -1L).forGetter(Case::startedDay)).apply(i, Case::new));

		boolean active() {
			return this.realm >= 0 && (this.stage.equals(OPEN) || this.stage.equals(SPOKEN) || this.stage.equals(FOUND));
		}

		Case withStage(String stage, boolean hasWord) {
			return new Case(this.realm, this.votedBreak, stage, this.adviser, this.adviserName, this.caster, this.hasWord || hasWord, this.startedDay);
		}

		Case bound(String adviser, String adviserName, String caster) {
			return new Case(this.realm, this.votedBreak, this.stage, adviser, adviserName, caster, this.hasWord, this.startedDay);
		}
	}

	static final AttachmentType<Case> STATE = AttachmentRegistry.create(JaymosKingdoms.id("forgotten_adviser"), b -> b.persistent(Case.CODEC));

	private ForgottenAdviser() {
	}

	static void register() {
		JaymosKingdoms.LOGGER.debug("forgotten adviser attachment: {}", STATE);
	}

	static Case state(MinecraftServer server) {
		return server.overworld().getAttachedOrElse(STATE, Case.EMPTY);
	}

	static void set(MinecraftServer server, Case c) {
		server.overworld().setAttached(STATE, c);
	}

	/** Starts a court case after an emergency council vote, unless one is already actively underway. */
	static boolean afterVote(MinecraftServer server, List<Faction> voters, boolean living, boolean votedBreak) {
		if (!living) {
			return false;
		}
		long day = Production.day(server);
		Case current = state(server);
		if (current.active() && day - current.startedDay() < EXPIRES_DAYS) {
			return false;
		}
		Faction chosen = pickRealm(server, voters, votedBreak);
		if (chosen == null) {
			return false;
		}
		Case next = new Case(chosen.id(), votedBreak, OPEN, "", "", "", false, day);
		ServerLevel level = Factions.level(server);
		if (level.isLoaded(chosen.seat())) {
			next = bind(level, chosen, next);
		}
		set(server, next);
		KingdomEvents.announce(server, Component.translatable("message.jaymoskingdoms.forgotten.rumour", chosen.name()).withStyle(ChatFormatting.GRAY));
		return true;
	}

	/** Picks an NPC realm from {@code voters}: prefers one whose ruler sided with {@code votedBreak}, else any NPC realm. */
	static @Nullable Faction pickRealm(MinecraftServer server, List<Faction> voters, boolean votedBreak) {
		Faction fallback = null;
		for (Faction f : voters) {
			if (f.fallen() || Crowns.sovereign(server, f) != null) {
				continue;
			}
			if (fallback == null) {
				fallback = f;
			}
			if (SkyCouncil.leansBreak(f, true) == votedBreak) {
				return f;
			}
		}
		return fallback;
	}

	/** Binds a real grown townsman in {@code f} as the forgotten adviser and locates any court caster. */
	static Case bind(ServerLevel level, Faction f, Case c) {
		if (!c.adviser().isEmpty() || !level.isLoaded(f.seat())) {
			return c;
		}
		PathfinderMob ruler = Rulers.of(level, f);
		Villager adviser = null, caster = null;
		for (Villager v : level.getEntitiesOfClass(Villager.class, new AABB(f.seat()).inflate(COURT_REACH), x -> x.isAlive() && !x.isBaby())) {
			if (v == ruler) {
				continue;
			}
			if (isCaster(v)) {
				if (caster == null) {
					caster = v;
				}
				continue;
			}
			if (adviser == null || isCourtierProfession(v) && !isCourtierProfession(adviser)) {
				adviser = v;
			}
		}
		if (adviser == null) {
			return c;
		}
		return c.bound(adviser.getStringUUID(), adviser.getDisplayName().getString(), caster == null ? "" : caster.getStringUUID());
	}

	private static boolean isCaster(Villager v) {
		VillagerProfession prof = v.getVillagerData().profession().value();
		return prof == Professions.WIZARD || prof == Professions.NECROMANCER;
	}

	private static boolean isCourtierProfession(Villager v) {
		VillagerProfession prof = v.getVillagerData().profession().value();
		return prof == TradeCities.STEWARD || v.getVillagerData().profession().is(VillagerProfession.LIBRARIAN)
			|| v.getVillagerData().profession().is(VillagerProfession.CLERIC) || v.getVillagerData().profession().is(VillagerProfession.CARTOGRAPHER);
	}

	static boolean isAdviser(Villager v, Case c) {
		return !c.adviser().isEmpty() && v.getStringUUID().equals(c.adviser());
	}

	static boolean holdsLantern(ServerPlayer player) {
		return player.getMainHandItem().is(Items.SOUL_LANTERN) || player.getOffhandItem().is(Items.SOUL_LANTERN);
	}

	// ---- talking in the ruler's court ----------------------------------------------------------------------------------

	/** Adds the relevant forgotten-adviser choice when talking to a villager in that realm ({@link AskTopics}). */
	static void offer(ServerPlayer player, Villager v, List<Menus.Choice> choices) {
		ServerLevel level = player.level();
		MinecraftServer server = level.getServer();
		Case c = state(server);
		if (!c.active()) {
			return;
		}
		if (Production.day(server) - c.startedDay() > EXPIRES_DAYS) {
			set(server, Case.EMPTY);
			return;
		}
		Faction f = Factions.get(server, c.realm());
		if (f == null || f.fallen()) {
			return;
		}
		Faction here = Factions.around(server, level, v.blockPosition(), Villages.VILLAGE_RADIUS);
		if (here == null || here.id() != f.id()) {
			return;
		}
		if (c.adviser().isEmpty()) {
			c = bind(level, f, c);
			set(server, c);
		}
		boolean adviser = isAdviser(v, c);
		boolean ruler = Rulers.of(level, f) == v;
		boolean caster = !c.caster().isEmpty() ? v.getStringUUID().equals(c.caster()) : isCaster(v);
		String name = c.adviserName().isEmpty() ? Component.translatable(K + "unnamed").getString() : c.adviserName();

		if (adviser) {
			if (c.stage().equals(FOUND)) {
				choices.add(Menus.Choice.of(Component.translatable(K + "q.restore"), p -> openRestore(p, v, f)));
			} else {
				choices.add(Menus.Choice.of(Component.translatable(K + "q.adviser"), p -> speakAdviser(p, v)));
			}
			return;
		}
		if (caster) {
			choices.add(Menus.Choice.of(Component.translatable(K + "q.confront", name), p -> confrontCaster(p, v, f)));
			return;
		}
		if (ruler) {
			choices.add(Menus.Choice.of(Component.translatable(K + "q.confront", name), p -> confrontRuler(p, v, f)));
			return;
		}
		boolean votedBreak = c.votedBreak();
		if (c.stage().equals(OPEN)) {
			choices.add(Menus.Choice.of(Component.translatable(K + "q.court"), p -> speakTownsman(p, v, name, votedBreak, false)));
		} else if (c.stage().equals(SPOKEN)) {
			choices.add(Menus.Choice.of(Component.translatable(K + "q.clue", name), p -> speakTownsman(p, v, name, votedBreak, true)));
		}
	}

	private static void speakTownsman(ServerPlayer player, Villager v, String adviserName, boolean votedBreak, boolean clue) {
		String argued = Component.translatable(K + (votedBreak ? "argued.push" : "argued.break")).getString();
		Component line = clue
			? Component.translatable(K + "clue." + v.getRandom().nextInt(LINES), adviserName)
			: Component.translatable(K + "court." + v.getRandom().nextInt(LINES), adviserName, argued);
		Menus.ask(player, v, line, List.of(Menus.Choice.of(Component.translatable("talk.jaymoskingdoms.ask.done"), p -> {
		})));
	}

	/** Step 1: the adviser draws a blank on the sitting. */
	static void speakAdviser(ServerPlayer player, Villager adviser) {
		MinecraftServer server = player.level().getServer();
		Case c = state(server);
		if (!c.active()) {
			return;
		}
		if (c.stage().equals(OPEN)) {
			set(server, c.withStage(SPOKEN, false));
		}
		Menus.ask(player, adviser, Component.translatable(K + "blank." + adviser.getRandom().nextInt(LINES)), List.of(
			Menus.Choice.of(Component.translatable("talk.jaymoskingdoms.ask.done"), p -> {
			})));
	}

	/** Step 2a: confronting the court wizard or necromancer who wiped the adviser's memory. */
	static void confrontCaster(ServerPlayer player, Villager caster, Faction f) {
		MinecraftServer server = player.level().getServer();
		Case c = state(server);
		if (!c.active()) {
			return;
		}
		set(server, c.withStage(FOUND, false));
		Menus.ask(player, caster, Component.translatable(K + "caster.admits." + caster.getRandom().nextInt(LINES), f.name()), List.of(
			Menus.Choice.of(Component.translatable(K + "opt.press"), p -> {
				set(server, state(server).withStage(FOUND, true));
				Menus.ask(p, caster, Component.translatable(K + "caster.word." + caster.getRandom().nextInt(LINES)), List.of(
					Menus.Choice.of(Component.translatable("talk.jaymoskingdoms.ask.done"), q -> {
					})));
			}),
			Menus.Choice.of(Component.translatable("talk.jaymoskingdoms.ask.done"), p -> {
			})));
	}

	/** Step 2b: confronting the ruler who ordered it. If the realm has no court caster, their own words unlock restoration. */
	static void confrontRuler(ServerPlayer player, Villager ruler, Faction f) {
		MinecraftServer server = player.level().getServer();
		Case c = state(server);
		if (!c.active()) {
			return;
		}
		boolean noCaster = c.caster().isEmpty();
		set(server, c.withStage(FOUND, noCaster));
		String key = noCaster ? "ruler.admits_plain." : "ruler.admits.";
		Menus.ask(player, ruler, Component.translatable(K + key + ruler.getRandom().nextInt(LINES), f.name()), List.of(
			Menus.Choice.of(Component.translatable("talk.jaymoskingdoms.ask.done"), p -> {
			})));
	}

	/** Step 3: returning to the adviser once you know who did it. */
	private static void openRestore(ServerPlayer player, Villager adviser, Faction f) {
		MinecraftServer server = player.level().getServer();
		Case c = state(server);
		if (!c.stage().equals(FOUND)) {
			return;
		}
		if (!c.hasWord() && !holdsLantern(player)) {
			Menus.ask(player, adviser, Component.translatable(K + "needs_key"), List.of(
				Menus.Choice.of(Component.translatable("talk.jaymoskingdoms.ask.done"), p -> {
				})));
			return;
		}
		List<Menus.Choice> choices = new ArrayList<>();
		choices.add(Menus.Choice.of(Component.translatable(K + "opt.give_back"), p -> restore(p, adviser, f)));
		choices.add(Menus.Choice.of(Component.translatable(K + "opt.bury"), p -> bury(p, adviser)));
		Menus.ask(player, adviser, Component.translatable(K + "ready"), choices);
	}

	/** Restores the adviser's memory of the sitting (never touches any player's memory). */
	static boolean restore(ServerPlayer player, Villager adviser, Faction f) {
		MinecraftServer server = player.level().getServer();
		Case c = state(server);
		if (!c.stage().equals(FOUND) || !c.hasWord() && !holdsLantern(player)) {
			return false;
		}
		set(server, c.withStage(RESTORED, true));
		ServerLevel level = player.level();
		level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, adviser.getX(), adviser.getY() + 1.4, adviser.getZ(), 16, 0.35, 0.4, 0.35, 0.02);
		level.sendParticles(ParticleTypes.END_ROD, adviser.getX(), adviser.getY() + 1.4, adviser.getZ(), 8, 0.25, 0.35, 0.25, 0.02);
		level.playSound(null, adviser.blockPosition(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.NEUTRAL, 1.4F, 1.0F);
		McaCompat.hearts(adviser, player, RESTORE_HEARTS);
		Recollections.bear(adviser, player, b -> new Recollections.Bearing(Math.min(100, b.trust() + RESTORE_TRUST), b.respect(), b.warmth(), b.settled(), b.talks(), b.quarrel()));
		Money.pay(player, f, Money.worth(RESTORE_COIN));
		player.giveExperienceLevels(RESTORE_LEVELS);
		String argued = Component.translatable(K + (c.votedBreak() ? "argued.push" : "argued.break")).getString();
		Menus.ask(player, adviser, Component.translatable(K + "restored." + adviser.getRandom().nextInt(LINES), argued), List.of(
			Menus.Choice.of(Component.translatable("talk.jaymoskingdoms.ask.done"), p -> {
			})));
		return true;
	}

	/** Chooses to leave the memory buried. */
	static boolean bury(ServerPlayer player, Villager adviser) {
		MinecraftServer server = player.level().getServer();
		Case c = state(server);
		if (!c.stage().equals(FOUND)) {
			return false;
		}
		set(server, c.withStage(BURIED, false));
		Menus.ask(player, adviser, Component.translatable(K + "buried." + adviser.getRandom().nextInt(LINES)), List.of(
			Menus.Choice.of(Component.translatable("talk.jaymoskingdoms.ask.done"), p -> {
			})));
		return true;
	}
}

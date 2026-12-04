package com.jaymoskingdoms;

import com.jaymoskingdoms.money.Money;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;

/**
 * Boasts (Andy's pick A9, after Fable's boasts; Andy's answer: "Up to two per job, each staking a quarter of the pay: kept, the
 * stake comes back doubled; failed, it's lost and the town laughs (funny scale)"). The Boast spoke on the hail wheel
 * ({@link Hails.Act#BOAST}), said to whoever gave you a job, or to anyone in a tavern about your newest one, stakes a quarter
 * of its pay ({@link #SHARE}) that you'll do it:
 * <ul>
 * <li>{@code bare}: with no armour on;</li>
 * <li>{@code unscathed}: without taking a scratch;</li>
 * <li>{@code sundown}: before the sun goes down;</li>
 * <li>{@code spared}: without killing anyone (any person, or player).</li>
 * </ul>
 * Each holds from the boast until the work is done. Kept, the stake comes back doubled when the job is handed in, and the town
 * talks about it; broken, the stake is lost there and then, and the town laughs (every one of its folk finds you a little funnier,
 * {@link Opinions#laughed}). A job given up or failed breaks its boasts too. The speakeasy's bookie ({@link Bookies}) takes a
 * side bet on a boast, once: the same stake again, paid the same way.
 */
final class Boasts {
	// ---- tuning ----
	/** At most this many boasts on one job; the share of a job's pay each stakes. */
	static final int MOST = 2;
	static final double SHARE = 0.25;
	/** What a boast kept pays back, against the stake. */
	static final int KEPT_PAYS = 2;
	/** How often boasts are watched (ticks); how many of the town find you funnier when one is broken. */
	static final int WATCH_TICKS = 20, LAUGHERS = 16;
	static final List<String> KINDS = List.of("bare", "unscathed", "sundown", "spared");
	/** A day, and the hour the sun goes down in it (clock ticks). */
	static final long DAY = 24000L, SUNDOWN = 12000L;
	/** Lines each way. */
	static final int LINES = 2;

	/** One boast: on which job, which, the stake (milli), when the sun goes down on it (clock time), whose town, a side bet on it. */
	record Boast(String quest, String kind, long stake, long sundown, int faction, boolean side) {
		static final Codec<Boast> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.STRING.fieldOf("quest").forGetter(Boast::quest),
				Codec.STRING.fieldOf("kind").forGetter(Boast::kind),
				Codec.LONG.fieldOf("stake").forGetter(Boast::stake),
				Codec.LONG.fieldOf("sundown").forGetter(Boast::sundown),
				Codec.INT.fieldOf("faction").forGetter(Boast::faction),
				Codec.BOOL.optionalFieldOf("side", false).forGetter(Boast::side))
			.apply(i, Boast::new));

		Boast backed() {
			return new Boast(quest, kind, stake, sundown, faction, true);
		}
	}

	/** On a player: the boasts they've made that are still open. Saved, kept through death. */
	static final AttachmentType<List<Boast>> BOASTS = AttachmentRegistry.create(JaymosKingdoms.id("boasts"),
		builder -> builder.persistent(Boast.CODEC.listOf()).copyOnDeath());

	private Boasts() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(Boasts::tick);
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, base, damage, blocked) -> {
			if (entity instanceof ServerPlayer player && damage > 0.0F && !blocked) {
				broken(player, "unscathed");
			}
		});
		ServerLivingEntityEvents.AFTER_DEATH.register(Boasts::died);
	}

	static List<Boast> of(ServerPlayer player) {
		return player.getAttachedOrElse(BOASTS, List.of());
	}

	private static void set(ServerPlayer player, List<Boast> list) {
		if (list.isEmpty()) {
			player.removeAttached(BOASTS);
		} else {
			player.setAttached(BOASTS, List.copyOf(list));
		}
	}

	// ---- making one ---------------------------------------------------------------------------------------------------------

	/** A job of {@code player}'s that can be boasted of: paid, not a tale's step, not done yet, with room for a boast. */
	private static boolean open(ServerPlayer player, Quest q) {
		return q.reward().milli() > 0 && !Tales.ofTale(q) && !Quests.ready(player, q) && of(player).stream().filter(b -> b.quest().equals(q.id())).count() < MOST;
	}

	/** The job {@code player} would boast of to {@code mob}: one {@code mob} gave them, else (in a tavern) their newest. */
	private static @Nullable Quest jobFor(ServerPlayer player, Mob mob) {
		Quest newest = null;
		for (Quest q : Quests.log(player)) {
			if (!open(player, q)) {
				continue;
			}
			if (q.giver().uuid().equals(mob.getUUID())) {
				return q;
			}
			newest = q;
		}
		return newest != null && mob instanceof Villager v && !v.isBaby() && player.level() instanceof ServerLevel level && Remedies.tavernAt(level, v.position())
			? newest : null;
	}

	/** (Hails) Whether {@code player} has a job to boast of to {@code mob}. */
	static boolean offered(ServerPlayer player, Mob mob) {
		return jobFor(player, mob) != null;
	}

	/** (Hails) {@code player} boasts to {@code mob}: which boast, on the hail wheel. */
	static void boast(ServerLevel level, ServerPlayer player, Mob mob) {
		Quest q = jobFor(player, mob);
		if (q == null) {
			return;
		}
		Faction f = town(level, q, mob);
		long stake = Math.max(1L, Math.round(q.reward().milli() * SHARE));
		List<String> made = of(player).stream().filter(b -> b.quest().equals(q.id())).map(Boast::kind).toList();
		List<Menus.Choice> choices = new ArrayList<>();
		for (String kind : KINDS) {
			if (made.contains(kind)) {
				continue;
			}
			choices.add(Menus.Choice.of(Component.translatable("boast.jaymoskingdoms.pick." + kind, Money.text(f, stake)), Money.canPay(player, f, stake),
				sp -> make(level, sp, mob, q.id(), kind, stake)));
		}
		choices.add(Menus.Choice.of(Component.translatable("boast.jaymoskingdoms.pick.none"), sp -> {
		}));
		Menus.ask(player, mob, Component.translatable("boast.jaymoskingdoms.ask", Quests.title(q)), choices);
	}

	/** The town a boast to {@code mob} about {@code q} is made in (its coin, its folk who'll talk): where they stand, else the job's. */
	private static @Nullable Faction town(ServerLevel level, Quest q, Mob mob) {
		Faction here = Theft.lawAt(level, mob.blockPosition());
		return here != null ? here : Factions.get(level.getServer(), q.giver().faction());
	}

	private static void make(ServerLevel level, ServerPlayer player, Mob mob, String quest, String kind, long stake) {
		Quest q = Quests.quest(player, quest);
		if (q == null || !open(player, q) || of(player).stream().anyMatch(b -> b.quest().equals(quest) && b.kind().equals(kind))) {
			return;
		}
		Faction f = town(level, q, mob);
		if (f == null || !Money.charge(player, f, stake)) {
			return;
		}
		long clock = level.getOverworldClockTime();
		long into = Math.floorMod(clock, DAY);
		long sundown = clock - into + SUNDOWN + (into >= SUNDOWN ? DAY : 0L);
		List<Boast> list = new ArrayList<>(of(player));
		list.add(new Boast(quest, kind, stake, sundown, f.id(), false));
		set(player, list);
		level.playSound(null, mob.blockPosition(), SoundEvents.VILLAGER_TRADE, SoundSource.NEUTRAL, 0.6F, 1.1F);
		Speech.tell(level, mob, player, Component.translatable("boast.jaymoskingdoms.heard." + kind), Speech.WHITE);
	}

	// ---- the bookie's side bet -----------------------------------------------------------------------------------------------

	/** (Bookies) The boasts the bookie {@code bookie} would take a side bet on, as hail choices: each once. */
	static void sideBets(ServerLevel level, ServerPlayer player, Villager bookie) {
		List<Menus.Choice> choices = new ArrayList<>();
		for (Boast b : of(player)) {
			Quest q = Quests.quest(player, b.quest());
			if (b.side() || q == null) {
				continue;
			}
			Faction f = Factions.get(level.getServer(), b.faction());
			choices.add(Menus.Choice.of(Component.translatable("boast.jaymoskingdoms.side", Component.translatable("boast.jaymoskingdoms.kind." + b.kind()),
				Quests.title(q), Money.text(f, b.stake())), Money.canPay(player, f, b.stake()), sp -> back(level, sp, bookie, b)));
		}
		if (choices.isEmpty()) {
			return;
		}
		choices.add(Menus.Choice.of(Component.translatable("boast.jaymoskingdoms.pick.none"), sp -> {
		}));
		Menus.ask(player, bookie, Component.translatable("boast.jaymoskingdoms.side.ask"), choices);
	}

	private static void back(ServerLevel level, ServerPlayer player, Villager bookie, Boast b) {
		List<Boast> list = new ArrayList<>(of(player));
		int i = list.indexOf(b);
		if (i < 0 || b.side() || !Money.charge(player, Factions.get(level.getServer(), b.faction()), b.stake())) {
			return;
		}
		list.set(i, b.backed());
		set(player, list);
		Speech.tell(level, bookie, player, Component.translatable("boast.jaymoskingdoms.side.taken"), Speech.GOLD);
	}

	// ---- watching ---------------------------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % WATCH_TICKS != 0) {
			return;
		}
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			List<Boast> list = of(player);
			if (list.isEmpty()) {
				continue;
			}
			ServerLevel level = Factions.level(server);
			long clock = level.getOverworldClockTime();
			boolean armoured = false;
			for (EquipmentSlot slot : new EquipmentSlot[] {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET}) {
				armoured |= !player.getItemBySlot(slot).isEmpty();
			}
			for (Boast b : List.copyOf(list)) {
				Quest q = Quests.quest(player, b.quest());
				if (q == null) {
					// (given up, or failed: nothing to keep a boast with)
					fail(player, b, "lapsed");
				} else if (!Quests.ready(player, q) && (b.kind().equals("bare") && armoured || b.kind().equals("sundown") && clock >= b.sundown())) {
					fail(player, b, b.kind());
				}
			}
		}
	}

	/** Someone was killed: a person, by a player who boasted they'd kill nobody. */
	private static void died(LivingEntity victim, DamageSource source) {
		if (source.getEntity() instanceof ServerPlayer killer && killer != victim && (victim instanceof Player || Temperaments.humanoid(victim))) {
			broken(killer, "spared");
		}
	}

	/** {@code player}'s boasts of {@code kind} on work not yet done are broken. */
	private static void broken(ServerPlayer player, String kind) {
		for (Boast b : List.copyOf(of(player))) {
			Quest q = b.kind().equals(kind) ? Quests.quest(player, b.quest()) : null;
			if (q != null && !Quests.ready(player, q)) {
				fail(player, b, kind);
			}
		}
	}

	/** {@code b} is broken ({@code why}: which way): the stake lost, and the town laughs. */
	private static void fail(ServerPlayer player, Boast b, String why) {
		List<Boast> list = new ArrayList<>(of(player));
		if (!list.remove(b)) {
			return;
		}
		set(player, list);
		player.sendOverlayMessage(Component.translatable("boast.jaymoskingdoms.broken." + why).withStyle(ChatFormatting.RED));
		MinecraftServer server = player.level().getServer();
		ServerLevel level = Factions.level(server);
		Faction town = Factions.get(server, b.faction());
		if (town == null) {
			return;
		}
		Component who = Post.nameOf(player);
		List<Component> said = new ArrayList<>();
		for (int i = 0; i < LINES; i++) {
			said.add(Component.translatable("gossip.jaymoskingdoms.boast.broken." + b.kind() + "." + i, who));
		}
		Overheard.gossip(server, town.id(), said);
		int n = 0;
		for (Villager v : Villages.people(level, town)) {
			if (n++ >= LAUGHERS) {
				break;
			}
			if (!v.isBaby()) {
				Opinions.laughed(v, player);
			}
		}
	}

	// ---- kept ---------------------------------------------------------------------------------------------------------------

	/** (Quests.complete) {@code q} handed in: its boasts still standing are kept, paid back doubled (a side bet too), and talked of. */
	static void settle(ServerLevel level, ServerPlayer player, Quest q) {
		List<Boast> list = new ArrayList<>(of(player));
		List<Boast> kept = list.stream().filter(b -> b.quest().equals(q.id())).toList();
		if (kept.isEmpty()) {
			return;
		}
		list.removeAll(kept);
		set(player, list);
		MinecraftServer server = level.getServer();
		Component who = Post.nameOf(player);
		for (Boast b : kept) {
			Faction f = Factions.get(server, b.faction());
			long pay = b.stake() * KEPT_PAYS * (b.side() ? 2 : 1);
			Money.pay(player, f, pay);
			player.sendSystemMessage(Component.translatable("boast.jaymoskingdoms.kept", Component.translatable("boast.jaymoskingdoms.kind." + b.kind()),
				Money.text(f, pay)).withStyle(ChatFormatting.GOLD));
			if (f != null) {
				List<Component> said = new ArrayList<>();
				for (int i = 0; i < LINES; i++) {
					said.add(Component.translatable("gossip.jaymoskingdoms.boast.kept." + b.kind() + "." + i, who));
				}
				Overheard.gossip(server, f.id(), said);
			}
		}
		level.playSound(null, player.blockPosition(), SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 0.6F, 1.3F);
	}
}

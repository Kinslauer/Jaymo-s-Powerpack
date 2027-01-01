package com.jaymoskingdoms.player.faith;

import com.jaymoskingdoms.Bounties;
import com.jaymoskingdoms.Crooks;
import com.jaymoskingdoms.ErrandScenes;
import com.jaymoskingdoms.Faction;
import com.jaymoskingdoms.Factions;
import com.jaymoskingdoms.Folk;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.Karma;
import com.jaymoskingdoms.Menus;
import com.jaymoskingdoms.Raids;
import com.jaymoskingdoms.Rulers;
import com.jaymoskingdoms.Speech;
import com.jaymoskingdoms.Tales;
import com.jaymoskingdoms.Theft;
import com.jaymoskingdoms.Worker;
import com.jaymoskingdoms.Workers;
import com.jaymoskingdoms.money.Money;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import org.jspecify.annotations.Nullable;

/**
 * Confession (Andy's pick C3; Andy's answer: "At any priest, a Confess spoke: alms by the crime's weight and a penance (a day
 * on bread alone, or a walk to the nearest patron shrine). It lifts the bounty in that realm only. A crooked priest tells the
 * guards about 1 in 3 times"). The Confess spoke on the hail wheel ({@link Hails.Act#CONFESS}) is there at any grown priest
 * (MCA's cleric) of a realm whose court has a bounty on you or whose guards hunt you. The priest asks alms by the crime's
 * weight ({@link #alms}: half what's on your head there, and more if you're hunted) and gives the penance you choose:
 * <ul>
 * <li>{@code bread}: a whole day ({@link #BREAD_TICKS}) eating nothing but bread; anything else eaten breaks it;</li>
 * <li>{@code walk}: a walk to a shrine away from that town ({@link #WALK_LEAST} blocks or more; the priest names the nearest
 * town to make for) and a prayer there, within {@link #WALK_DAYS} days.</li>
 * </ul>
 * Done, that realm's court lifts its bounty on you and its guards stop hunting you; no other realm's. It washes a little of
 * what's on your soul too ({@link Karma#atone}). A priest who's a crook ({@link Crooks#isCrook}) takes the alms all the same, and
 * about one time in three ({@link #TELLS_ONE_IN}) goes to the guards: they come for you.
 */
public final class Confessions {
	// ---- tuning ----
	/** Alms: at least this many emeralds' worth; a share of the bounty on you; more if hunted, more again if outlawed. */
	static final int ALMS_LEAST = 2, HUNTED = 4, OUTLAWED = 10;
	static final double ALMS_SHARE = 0.5;
	/** The day on bread (ticks); a walk's shrine at least this far from the town (blocks); the days a walk may take. */
	static final long BREAD_TICKS = 24000L;
	static final double WALK_LEAST = 96.0;
	static final long WALK_DAYS = 5L;
	/** A crooked priest tells the guards one time in this many, this long after (ticks); guards this near them come. */
	static final int TELLS_ONE_IN = 3, TELLS_AFTER = 100;
	static final double GUARDS_NEAR = 64.0;
	/** What the penance done washes off the soul. */
	static final float ATONE_MALICE = 2.0F, ATONE_BLOOD = 1.0F;
	static final int WATCH_TICKS = 40, LINES = 2;

	/** A penance set: whose court, which way, when it began (game time), the town it was given in. */
	record Penance(int court, String way, long since, BlockPos town) {
		static final Codec<Penance> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.INT.fieldOf("court").forGetter(Penance::court),
				Codec.STRING.fieldOf("way").forGetter(Penance::way),
				Codec.LONG.fieldOf("since").forGetter(Penance::since),
				BlockPos.CODEC.fieldOf("town").forGetter(Penance::town))
			.apply(i, Penance::new));
	}

	/** On a player: the penance they're doing. Saved, kept through death. */
	static final AttachmentType<Penance> PENANCE = AttachmentRegistry.create(JaymosKingdoms.id("penance"),
		builder -> builder.persistent(Penance.CODEC).copyOnDeath());

	private Confessions() {
	}

	public static void register() {
		ServerTickEvents.END_SERVER_TICK.register(Confessions::tick);
	}

	// ---- confessing ---------------------------------------------------------------------------------------------------------------

	private static boolean priest(Mob mob) {
		return mob instanceof Villager v && v.isAlive() && !v.isBaby() && v.getVillagerData().profession().is(VillagerProfession.CLERIC);
	}

	/** The court that answers for the law where {@code priest} stands, or null. */
	private static @Nullable Faction courtOf(ServerLevel level, Mob priest) {
		return Bounties.court(level.getServer(), Theft.lawAt(level, priest.blockPosition()));
	}

	/** What's on {@code player}'s head in {@code court}, in emeralds (every bounty on them or a mask of theirs). */
	private static int onHead(ServerPlayer player, Faction court) {
		int price = 0;
		java.util.Set<String> mine = Bounties.targets(player);
		for (Bounties.Bounty b : Bounties.all(player.level().getServer()).values()) {
			if (b.court() == court.id() && b.player() && !b.dead() && mine.contains(b.target())) {
				price += b.price();
			}
		}
		return price;
	}

	/** {@code player} has something to confess to {@code court}: a bounty there, or its guards after them. */
	private static boolean guilty(ServerPlayer player, Faction court) {
		return onHead(player, court) > 0 || Theft.wanted(player, court.id());
	}

	/** The alms by the crime's weight (emeralds). */
	static int alms(ServerPlayer player, Faction court) {
		int weight = (int)Math.round(onHead(player, court) * ALMS_SHARE);
		weight += Theft.outlaw(player, court.id()) ? OUTLAWED : Theft.wanted(player, court.id()) ? HUNTED : 0;
		return Math.max(ALMS_LEAST, weight);
	}

	/** (Hails) Whether {@code player} can confess to {@code mob}: a priest, of a court they've wronged, no penance under way. */
	public static boolean offered(ServerPlayer player, Mob mob) {
		if (!priest(mob) || !(player.level() instanceof ServerLevel level) || player.hasAttached(PENANCE)) {
			return false;
		}
		Faction court = courtOf(level, mob);
		return court != null && guilty(player, court);
	}

	/** (Hails) {@code player} confesses to the priest {@code mob}: the alms asked, and which penance, on the hail wheel. */
	public static void confess(ServerLevel level, ServerPlayer player, Mob mob) {
		Faction court = courtOf(level, mob);
		if (court == null || !priest(mob) || !guilty(player, court) || player.hasAttached(PENANCE)) {
			return;
		}
		long milli = Money.worth(alms(player, court));
		Faction to = Tales.nearest(level.getServer(), court.seat(), court, false);
		List<Menus.Choice> choices = new ArrayList<>();
		choices.add(Menus.Choice.of(Component.translatable("confess.jaymoskingdoms.bread", Money.text(court, milli)), Money.canPay(player, court, milli),
			sp -> penance(level, sp, mob, court, "bread", milli)));
		if (to != null) {
			choices.add(Menus.Choice.of(Component.translatable("confess.jaymoskingdoms.walk", to.name(), Money.text(court, milli)), Money.canPay(player, court, milli),
				sp -> penance(level, sp, mob, court, "walk", milli)));
		}
		choices.add(Menus.Choice.of(Component.translatable("confess.jaymoskingdoms.not_yet"), sp -> {
		}));
		Menus.ask(player, mob, Component.translatable("confess.jaymoskingdoms.ask." + level.getRandom().nextInt(LINES), Money.text(court, milli)), choices);
	}

	private static void penance(ServerLevel level, ServerPlayer player, Mob priest, Faction court, String way, long milli) {
		if (player.hasAttached(PENANCE) || !guilty(player, court) || !Money.charge(player, court, milli)) {
			return;
		}
		player.setAttached(PENANCE, new Penance(court.id(), way, level.getGameTime(), court.seat()));
		level.playSound(null, priest.blockPosition(), SoundEvents.BELL_BLOCK, SoundSource.NEUTRAL, 0.4F, 1.4F);
		Speech.tell(level, priest, player, Component.translatable("confess.jaymoskingdoms.given." + way), Speech.GOLD);
		if (Crooks.isCrook(priest) && level.getRandom().nextInt(TELLS_ONE_IN) == 0) {
			// (the alms in their pocket, and the guards told all the same)
			ErrandScenes.later(level, TELLS_AFTER, () -> tell(level, player, priest, court));
		}
	}

	/** A crooked priest tells the guards: those near come for {@code player}. */
	private static void tell(ServerLevel level, ServerPlayer player, Mob priest, Faction court) {
		if (!player.isAlive() || player.level() != level) {
			return;
		}
		if (priest.isAlive()) {
			Speech.say(level, priest, Component.translatable("confess.jaymoskingdoms.told"), Speech.RED, 16.0);
		}
		AABB box = priest.getBoundingBox().inflate(GUARDS_NEAR);
		for (Worker g : Workers.near(level, box, x -> x.factionId() == court.id() && (x instanceof Folk folk ? folk.combatant()
			: x.role() == Folk.GUARD || x.role() == Folk.ARCHER))) {
			if (Rulers.target(g.mob()) == null) {
				Rulers.charge(g.mob(), player);
			}
		}
	}

	// ---- the penance --------------------------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % WATCH_TICKS != 0) {
			return;
		}
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			Penance p = player.getAttached(PENANCE);
			if (p == null) {
				continue;
			}
			long since = player.level().getGameTime() - p.since();
			if (p.way().equals("bread") && since >= BREAD_TICKS) {
				absolve(player, p);
			} else if (p.way().equals("walk") && since > WALK_DAYS * BREAD_TICKS) {
				broken(player, "walk");
			}
		}
	}

	/** (Commandments' food hook) {@code player} ate {@code stack}: anything but bread breaks a day on bread. */
	static void ate(ServerPlayer player, ItemStack stack) {
		Penance p = player.getAttached(PENANCE);
		if (p != null && p.way().equals("bread") && stack.has(DataComponents.FOOD) && !stack.is(Items.BREAD)) {
			broken(player, "bread");
		}
	}

	/** (Shrine) Whether {@code player} has a walk to finish with a prayer at the shrine at {@code pos}: they may pray, even twice in a day. */
	static boolean walkEndsAt(ServerPlayer player, BlockPos pos) {
		Penance p = player.getAttached(PENANCE);
		return p != null && p.way().equals("walk") && Math.sqrt(Raids.horizontal(p.town(), pos)) >= WALK_LEAST;
	}

	/** (Shrine) {@code player}'s prayer at {@code pos} was answered: the end of a walk, if it's far enough from the town. */
	static void prayed(ServerPlayer player, BlockPos pos) {
		Penance p = player.getAttached(PENANCE);
		if (p != null && walkEndsAt(player, pos)) {
			absolve(player, p);
		}
	}

	private static void broken(ServerPlayer player, String way) {
		player.removeAttached(PENANCE);
		player.sendSystemMessage(Component.translatable("confess.jaymoskingdoms.broken." + way).withStyle(ChatFormatting.RED));
	}

	/** The penance done: {@code p}'s court lifts its bounty and calls off its guards, and the soul is a little lighter. */
	private static void absolve(ServerPlayer player, Penance p) {
		player.removeAttached(PENANCE);
		MinecraftServer server = player.level().getServer();
		Faction court = Factions.get(server, p.court());
		Bounties.lift(server, player, p.court());
		Theft.clearWanted(player, p.court());
		Karma.atone(player, ATONE_MALICE, ATONE_BLOOD, "confession");
		player.level().playSound(null, player.blockPosition(), SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.PLAYERS, 0.8F, 1.2F);
		player.sendSystemMessage(Component.translatable("confess.jaymoskingdoms.absolved", court == null ? Component.literal("?")
			: Component.literal(court.name())).withStyle(ChatFormatting.GOLD));
	}
}

package com.jaymoskingdoms.world.hunters;

import com.jaymoskingdoms.BoardWork;
import com.jaymoskingdoms.Construction;
import com.jaymoskingdoms.Faction;
import com.jaymoskingdoms.Factions;
import com.jaymoskingdoms.McaCompat;
import com.jaymoskingdoms.Menus;
import com.jaymoskingdoms.Quests;
import com.jaymoskingdoms.Speech;
import com.jaymoskingdoms.Works;
import com.jaymoskingdoms.money.Money;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * The old hunters' guild hall (Hunter's Road): a hall the bigger towns of a realm raise ({@link HunterDesigns#guildHall}), with its
 * guildmaster at the middle. The guildmaster is an MCA villager of no trade, kept at the hall the way a school master is
 * ({@link SchoolHalls}): none found by the spot means a new one, extras are let go. Spoken to, they post monster contracts
 * ({@link Contracts}: the same board work as a notice board's, one to three stars, four to a hunter of name), sell the
 * hunters' formulas the player has not learned and silver, in short menus and speech bubbles ({@link HuntTalk}).
 */
public final class GuildHall {
	public static final String ID = "hunters_guild";
	public static final String MASTER_TAG = "jaymoskingdoms_guildmaster";
	/** The smallest town (population) that raises one, how often halls are looked over (ticks), and how far a master is looked for. */
	public static final int MIN_SIZE = 30;
	static final int EVERY = 200;
	static final double SEARCH = 24.0, STRAY = 6.0;
	/** Prices (milli): a formula, an ingot and a lump of silver ore. */
	static final long FORMULA_PRICE = 24_000L, INGOT_PRICE = 8_000L, RAW_PRICE = 4_000L;
	/** A hunter with this score ({@link HunterDread#score}) is offered contracts of four stars. */
	static final int HARD_AT = 6;
	/** Contracts of this many stars or fewer are offered to anyone. */
	static final int EASY_STARS = 3;

	private GuildHall() {
	}

	public static void register() {
		ServerTickEvents.END_SERVER_TICK.register(GuildHall::tick);
	}

	private static void tick(MinecraftServer server) {
		if (!McaCompat.LOADED || server.getTickCount() % EVERY != 0) {
			return;
		}
		ServerLevel level = server.overworld();
		if (level.players().isEmpty()) {
			return;
		}
		for (Faction f : Factions.all(server)) {
			if (f.type().isRealm() && !f.fallen()) {
				keep(level, f);
			}
		}
	}

	/** The middle of each of {@code f}'s standing guild halls. */
	static List<BlockPos> halls(ServerLevel level, Faction f) {
		List<BlockPos> out = new ArrayList<>();
		for (Works.Built b : Works.of(level.getServer(), f.id()).built()) {
			if (b.ruined() == 0L && b.entry().equals(ID)) {
				out.add(new BlockPos((b.min().getX() + b.max().getX()) / 2, b.min().getY() + 1, (b.min().getZ() + b.max().getZ()) / 2));
			}
		}
		return out;
	}

	private static void keep(ServerLevel level, Faction f) {
		for (BlockPos hall : halls(level, f)) {
			if (!level.isPositionEntityTicking(hall)) {
				continue;
			}
			List<Villager> found = level.getEntitiesOfClass(Villager.class, new AABB(hall).inflate(SEARCH), e -> e.isAlive() && e.entityTags().contains(MASTER_TAG));
			Vec3 stand = Vec3.atBottomCenterOf(Construction.standable(level, hall, 2));
			if (!found.isEmpty()) {
				for (int i = 1; i < found.size(); i++) {
					found.get(i).discard();
				}
				Villager master = found.get(0);
				if (master.distanceToSqr(stand) > STRAY * STRAY) {
					master.teleportTo(stand.x, stand.y, stand.z);
				}
				continue;
			}
			Villager master = McaCompat.visitor(level, stand, null, false);
			if (master != null) {
				master.addTag(MASTER_TAG);
				master.setPersistenceRequired();
				master.setPermanentlyInvulnerable(true);
				master.setHomeTo(BlockPos.containing(stand), 1);
			}
		}
	}

	/** Whether {@code who} is a guildmaster. */
	static boolean is(LivingEntity who) {
		return who.entityTags().contains(MASTER_TAG);
	}

	/** The guildmaster speaks with {@code player}: contracts, formulas, silver. */
	static void talk(ServerLevel level, ServerPlayer player, LivingEntity who) {
		Faction f = Quests.settlement(level, who);
		List<Menus.Choice> choices = new ArrayList<>();
		int top = HunterDread.score(player) >= HARD_AT ? EASY_STARS + 1 : EASY_STARS;
		if (f != null) {
			for (int stars = 1; stars <= top; stars++) {
				int s = stars;
				choices.add(Menus.Choice.of(Component.translatable("guild.jaymoskingdoms.post." + s), p -> post(level, p, who, f, s)));
			}
		}
		if (HunterLink.present()) {
			choices.add(Menus.Choice.of(Component.translatable("guild.jaymoskingdoms.formula", Money.text(FORMULA_PRICE)), p -> formulas(level, p, who)));
			choices.add(Menus.Choice.of(Component.translatable("guild.jaymoskingdoms.ingot", Money.text(INGOT_PRICE)), Money.canPay(player, INGOT_PRICE),
				p -> buy(level, p, who, HunterLink.silver("silver_ingot", 1), INGOT_PRICE)));
			choices.add(Menus.Choice.of(Component.translatable("guild.jaymoskingdoms.raw", Money.text(RAW_PRICE)), Money.canPay(player, RAW_PRICE),
				p -> buy(level, p, who, HunterLink.silver("raw_silver", 1), RAW_PRICE)));
		}
		Menus.ask(player, who, Component.translatable("guild.jaymoskingdoms.hello." + level.getRandom().nextInt(3)), choices);
	}

	private static void post(ServerLevel level, ServerPlayer player, LivingEntity who, Faction f, int stars) {
		String key = f.id() + "|work.contract." + stars + "|" + who.getUUID() + "|" + level.getGameTime();
		boolean ok = BoardWork.take(level, player, who, f, key);
		Speech.tell(level, who, player, Component.translatable("guild.jaymoskingdoms.posted." + (ok ? "yes" : "no")), Speech.WHITE);
	}

	private static void formulas(ServerLevel level, ServerPlayer player, LivingEntity who) {
		List<Menus.Choice> choices = new ArrayList<>();
		for (String d : HunterLink.DRAUGHTS) {
			boolean knows = HunterLink.knows(player, HunterLink.formulaId(d));
			choices.add(Menus.Choice.of(Component.translatable("guild.jaymoskingdoms.draught." + d), !knows && Money.canPay(player, FORMULA_PRICE), p -> {
				if (!HunterLink.knows(p, HunterLink.formulaId(d)) && Money.charge(p, FORMULA_PRICE)) {
					HunterLink.learnFormula(p, d);
					Speech.tell(level, who, p, Component.translatable("guild.jaymoskingdoms.taught"), Speech.GOLD);
				}
			}));
		}
		Menus.ask(player, who, Component.translatable("guild.jaymoskingdoms.which"), choices);
	}

	private static void buy(ServerLevel level, ServerPlayer player, LivingEntity who, ItemStack stack, long price) {
		if (stack.isEmpty() || !Money.charge(player, price)) {
			return;
		}
		if (!player.getInventory().add(stack)) {
			player.drop(stack, false, net.minecraft.util.Prediction.SERVER_ONLY);
		}
		Speech.tell(level, who, player, Component.translatable("guild.jaymoskingdoms.sold"), Speech.WHITE);
	}
}

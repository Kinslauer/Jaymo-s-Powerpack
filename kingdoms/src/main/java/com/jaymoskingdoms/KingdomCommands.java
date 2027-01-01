package com.jaymoskingdoms;

import com.jaymoskingdoms.player.skills.Classes;
import com.jaymoskingdoms.player.skills.SkillCommands;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.tree.LiteralCommandNode;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import com.jaymoskingdoms.money.Money;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jspecify.annotations.Nullable;

/**
 * {@code /kingdom} (and its alias {@code /faction}, for villages and camps too): list, pledge, serve; and for operators: info,
 * leave, deposit, reputation (players have the Faction tab and a town's ledger for those), found (a kingdom or village at your feet), storage, produce,
 * storehouse, crew, hire, relation.
 */
final class KingdomCommands {
	/** How many kinds of item {@code /kingdom storage} lists. */
	static final int STORAGE_LINES = 12;
	/** The most silver paid into a treasury at once. */
	static final int DEPOSIT_MOST = 2304;

	/** What a player's act came to, and the words for it. */
	record Outcome(boolean ok, Component message) {
	}

	private KingdomCommands() {
	}

	static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
		LiteralCommandNode<CommandSourceStack> root = dispatcher.register(Commands.literal("kingdom")
			.then(Commands.literal("list").executes(KingdomCommands::list))
			// (Andy's pick w1) what players did with these is on the Faction tab (MenuNet) and in a town's ledger (TownLedger);
			// these stay for operators
			.then(Commands.literal("info").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS)).executes(c -> info(c, null))
				.then(Commands.argument("name", StringArgumentType.word()).executes(c -> info(c, StringArgumentType.getString(c, "name")))))
			.then(Commands.literal("pledge").then(Commands.argument("name", StringArgumentType.word()).executes(KingdomCommands::pledge)))
			.then(Commands.literal("serve").then(Commands.argument("name", StringArgumentType.word()).executes(KingdomCommands::serve)))
			.then(Commands.literal("leave").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS)).executes(KingdomCommands::leave))
			.then(Commands.literal("deposit").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
				.then(Commands.argument("silver", IntegerArgumentType.integer(1, DEPOSIT_MOST)).executes(KingdomCommands::deposit)))
			.then(Commands.literal("reputation").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS)).executes(KingdomCommands::reputation))
			// (0.7.184) asking the nearest guard to be taken to their ruler (what a folk guard's audience offers)
			.then(Commands.literal("audience").executes(c -> {
				if (!Audiences.ask(c.getSource().getPlayerOrException())) {
					c.getSource().sendFailure(Component.translatable("message.jaymoskingdoms.audience.no_guard"));
					return 0;
				}
				return 1;
			}))
			// (0.5.26) hiring a rickshaw: what a rickshaw's offer runs when clicked
			.then(Commands.literal("ride").then(Commands.argument("rickshaw", IntegerArgumentType.integer()).then(Commands.argument("to", IntegerArgumentType.integer(0))
				.executes(c -> Rickshaws.hire(c.getSource().getPlayerOrException(), IntegerArgumentType.getInteger(c, "rickshaw"),
					IntegerArgumentType.getInteger(c, "to"))))))
			// (0.5.47) a stable's stablehand and farrier: what their offers run when clicked
			.then(Stables.stableCommand()).then(Stables.farrierCommand())
			// (builders: plots and projects)
			.then(BuildCommands.plot()).then(BuildCommands.project())
			// (0.7.116) players' own designs, and work areas laid out with the surveyor's rod
			.then(Designs.command()).then(Library.command()).then(Areas.command())
			// (0.6.12) ops: call up a storm or a tornado, or clear them
			.then(com.jaymoskingdoms.disasters.Disasters.command())
			.then(Commands.literal("found").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS)).executes(c -> found(c, null))
				.then(Commands.literal("keep").executes(c -> found(c, Castle.Kind.KEEP)))
				.then(Commands.literal("castle").executes(c -> found(c, Castle.Kind.CASTLE)))
				.then(Commands.literal("tower").executes(c -> found(c, Castle.Kind.TOWER)))
				// (0.7.276) a grand seat (one of the structure mods' castles), or the old walled citadel
				.then(Commands.literal("grand").executes(c -> found(c, Castle.Kind.CITADEL)))
				.then(Commands.literal("citadel").executes(c -> found(c, Castle.Kind.WALLED)))
				.then(Commands.literal("village").executes(KingdomCommands::foundVillage))
				.then(Commands.literal("blossom").executes(BlossomVillages::foundHere))
				.then(Commands.literal("blossomtown").executes(BlossomVillages::foundTownHere)))
			.then(Crowns.command())
			.then(Camps.command())
			.then(WalledTowns.command())
			.then(FleetCommands.command())
			// ops: where Mohknee lies from here, and a picture of what the world makes of it
			.then(com.jaymoskingdoms.seas.Mohknee.command())
			// ops: a blossom trader comes to lie off the nearest realm harbour now
			.then(Commands.literal("blossomtrader").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS)).executes(BlossomTraders::callHere))
			.then(Commands.literal("isle").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS)).executes(Ferries::isleHere))
			.then(Roads.command())
			.then(RoamingCaravans.command())
			.then(Milestones.command())
			.then(QuestCommands.command())
			.then(Assassins.command())
			.then(Approaches.command())
			.then(Recollections.command())
			.then(Temperaments.command())
			.then(Identities.command())
			.then(CastleCourts.command())
			.then(Languages.command())
			.then(Neighbours.command())
			.then(WarCommands.command())
			.then(Classes.command())
			.then(LifeStory.command())
			.then(RoadLocks.command())
			.then(Heritage.command())
			.then(WorldTiers.command())
			.then(com.jaymoskingdoms.remnants.Monoliths.command())
			.then(SkillCommands.command())
			.then(Captives.command())
			.then(StolenCrowns.command())
			.then(Commands.literal("storage").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS)).executes(c -> storage(c, null))
				.then(Commands.argument("name", StringArgumentType.word()).executes(c -> storage(c, StringArgumentType.getString(c, "name")))))
			.then(Commands.literal("produce").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS)).executes(c -> produce(c, null))
				.then(Commands.argument("name", StringArgumentType.word()).executes(c -> produce(c, StringArgumentType.getString(c, "name")))))
			.then(Commands.literal("storehouse").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS)).executes(KingdomCommands::storehouse))
			.then(Commands.literal("crew").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS)).executes(KingdomCommands::crew))
			.then(Commands.literal("hire").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS)).executes(KingdomCommands::hire))
			// (0.5.14) caravans, carriages, riches and vassals, for operators
			.then(Commands.literal("caravan").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS)).executes(c -> caravan(c, null))
				.then(Commands.argument("name", StringArgumentType.word()).executes(c -> caravan(c, StringArgumentType.getString(c, "name")))))
			.then(Commands.literal("carriage").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS)).executes(KingdomCommands::carriage))
			.then(Commands.literal("treasury").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
				.then(Commands.argument("silver", IntegerArgumentType.integer(0, 100000)).executes(KingdomCommands::treasury)))
			.then(Commands.literal("vassal").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
				.then(Commands.argument("fief", StringArgumentType.word()).then(Commands.argument("overlord", StringArgumentType.word())
					.executes(KingdomCommands::vassal))))
			.then(Commands.literal("relation").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
				.then(Commands.argument("a", StringArgumentType.word()).then(Commands.argument("b", StringArgumentType.word())
					.then(Commands.literal("allied").executes(c -> relation(c, Relation.ALLIED)))
					.then(Commands.literal("neutral").executes(c -> relation(c, Relation.NEUTRAL)))
					.then(Commands.literal("rival").executes(c -> relation(c, Relation.RIVAL)))
					.then(Commands.literal("war").executes(c -> relation(c, Relation.WAR)))))));
		dispatcher.register(Commands.literal("faction").redirect(root));
	}

	private static int list(CommandContext<CommandSourceStack> c) {
		MinecraftServer server = c.getSource().getServer();
		if (Factions.all(server).isEmpty()) {
			c.getSource().sendSuccess(() -> Component.translatable("message.jaymoskingdoms.none"), false);
			return 0;
		}
		for (Faction f : Factions.all(server)) {
			c.getSource().sendSuccess(() -> line(server, f), false);
		}
		return Factions.all(server).size();
	}

	private static Component line(MinecraftServer server, Faction f) {
		Component state = f.fallen() ? Component.translatable("message.jaymoskingdoms.state.ruin")
			: f.leader().isEmpty() ? Component.translatable("message.jaymoskingdoms.state.leaderless")
			: f.overlord() >= 0 ? Component.translatable("message.jaymoskingdoms.state.vassal", nameOf(server, f.overlord()))
			: Component.translatable("message.jaymoskingdoms.state.standing");
		return Component.literal(f.name()).withStyle(ChatFormatting.GOLD)
			.append(Component.translatable("message.jaymoskingdoms.line", Hordes.kindName(server, f), f.color().getName(),
				f.seat().toShortString(), state, f.members().size(), f.treasury()).withStyle(ChatFormatting.GRAY))
			.append(clan(server, f));
	}

	/** (ck-3) Which of the Blossom clans it is of, or nothing. */
	private static Component clan(MinecraftServer server, Faction f) {
		BlossomClans.Clan clan = BlossomClans.of(server, f);
		return clan == null ? Component.empty() : Component.translatable("message.jaymoskingdoms.clan", clan.title()).withStyle(ChatFormatting.GRAY);
	}

	private static String nameOf(MinecraftServer server, int id) {
		Faction f = Factions.get(server, id);
		return f == null ? "?" : f.name();
	}

	/** The named faction; or the one whose land you stand in (or whose seat is near); or the one you're sworn to. */
	private static @Nullable Faction find(CommandContext<CommandSourceStack> c, @Nullable String name) {
		MinecraftServer server = c.getSource().getServer();
		if (name != null) {
			return Factions.byName(server, name);
		}
		ServerPlayer player = c.getSource().getPlayer();
		// (a command block, the console: the realm round where it runs)
		Faction f = Factions.around(server, c.getSource().getLevel(), net.minecraft.core.BlockPos.containing(c.getSource().getPosition()),
			Villages.VILLAGE_RADIUS);
		return f != null || player == null ? f : Factions.of(server, player.getUUID());
	}

	private static int info(CommandContext<CommandSourceStack> c, @Nullable String name) {
		MinecraftServer server = c.getSource().getServer();
		Faction found = find(c, name);
		if (found == null) {
			c.getSource().sendFailure(Component.translatable("message.jaymoskingdoms.no_such"));
			return 0;
		}
		Faction f = found;
		for (Component line : ledger(server, f)) {
			c.getSource().sendSuccess(() -> line, false);
		}
		return 1;
	}

	/** What {@code /kingdom info} says of {@code f}, line by line; (Andy, 2026-11-14) also the pages of its ledger ({@link TownLedger}). */
	static List<Component> ledger(MinecraftServer server, Faction f) {
		ServerLevel level = Factions.level(server);
		List<Component> lines = new ArrayList<>();
		lines.add(line(server, f));
		// (0.7.225) a player on its throne, the villager there their steward
		java.util.UUID sovereign = Crowns.sovereign(server, f);
		if (sovereign != null) {
			ServerPlayer p = server.getPlayerList().getPlayer(sovereign);
			Component who = p != null ? p.getDisplayName() : Component.translatable("message.jaymoskingdoms.crown.away");
			lines.add(Component.translatable("message.jaymoskingdoms.info.sovereign", who).withStyle(ChatFormatting.GOLD));
		}
		// (0.5.12) its ruler's temper
		Tempers.Temper temper = Tempers.of(f);
		if (temper != null) {
			lines.add(Component.translatable("message.jaymoskingdoms.info.temper", Tempers.describe(temper, f)).withStyle(ChatFormatting.GRAY));
		}
		// (0.7.224) its creed
		if (f.type().isRealm() && !f.fallen()) {
			GreatWars.Creed creed = GreatWars.creed(server, f);
			lines.add(Component.translatable("message.jaymoskingdoms.info.creed", creed.named(),
				Component.translatable("creed.jaymoskingdoms." + creed.key() + ".about")).withStyle(ChatFormatting.GRAY));
		}
		// (0.5.14) a fiefdom's focus, a kingdom's riches, caravans on the road
		Focus.Kind focus = Focus.of(server, f);
		if (focus != null) {
			lines.add(Component.translatable("message.jaymoskingdoms.info.focus", Focus.describe(focus)).withStyle(ChatFormatting.GRAY));
		}
		if (f.type() == FactionType.KINGDOM) {
			lines.add(Component.translatable("message.jaymoskingdoms.info.wealth", Wealth.describe(Wealth.of(server, f), f),
				Wealth.worth(server, f)).withStyle(ChatFormatting.GRAY));
		}
		long caravans = Caravans.all(server).stream().filter(x -> x.home() == f.id() || x.lord() == f.id()).count();
		if (caravans > 0) {
			lines.add(Component.translatable("message.jaymoskingdoms.info.caravans", caravans).withStyle(ChatFormatting.GRAY));
		}
		// relations
		List<String> relations = f.relations().entrySet().stream()
			.map(e -> nameOf(server, Integer.parseInt(e.getKey())) + " (" + e.getValue().id() + ")").toList();
		if (!relations.isEmpty() || f.overlord() >= 0) {
			lines.add(Component.translatable("message.jaymoskingdoms.info.relations", String.join(", ", relations))
				.withStyle(ChatFormatting.GRAY));
		}
		// the economy
		boolean loaded = Storage.loaded(level, f);
		if (f.holdings().storage().isEmpty()) {
			lines.add(Component.translatable("message.jaymoskingdoms.info.no_storage").withStyle(ChatFormatting.GRAY));
		} else if (!loaded) {
			lines.add(Component.translatable("message.jaymoskingdoms.info.storage_unloaded").withStyle(ChatFormatting.GRAY));
		} else {
			Map<Item, Integer> needs = Economy.nextNeeds.apply(level, f);
			Map<Item, Integer> missing = Storage.missing(level, f, needs);
			int food = Storage.food(level, f);
			boolean healthy = missing.isEmpty() && food >= Economy.FOOD_RESERVE;
			String short_ = missing.isEmpty() ? "-" : missing.entrySet().stream()
				.map(e -> e.getValue() + " " + new ItemStack(e.getKey()).getHoverName().getString()).collect(Collectors.joining(", "));
			lines.add(mark(healthy).append(Component.translatable("message.jaymoskingdoms.info.economy",
				food, Economy.FOOD_RESERVE, short_, Storage.freeSlots(level, f))));
		}
		boolean adequate = Economy.adequatePersonnel(f);
		lines.add(mark(adequate).append(Component.translatable("message.jaymoskingdoms.info.personnel", Economy.staff(f),
			Economy.needed(f), f.holdings().vacant(), f.holdings().population(), Builders.crewCount(f))));
		boolean peace = Economy.atPeace(server, f);
		Component why = Economy.underAttack(server, f) ? Component.translatable("message.jaymoskingdoms.info.attacked")
			: Economy.atWar(server, f) ? Component.translatable("message.jaymoskingdoms.info.war",
				Relations.enemies(server, f).stream().map(Faction::name).collect(Collectors.joining(", ")))
			: Component.translatable("message.jaymoskingdoms.info.calm");
		lines.add(mark(peace).append(Component.translatable("message.jaymoskingdoms.info.peace", why)));
		for (var entry : f.members().entrySet()) {
			ServerPlayer member = server.getPlayerList().getPlayer(entry.getKey());
			String who = member != null ? Identities.trueName(member).getString() : entry.getKey().toString().substring(0, 8);
			lines.add(Component.literal("  " + who + ": ").append(Component.translatable(Rank.forStanding(entry.getValue().standing()).key()))
				.append(" (" + entry.getValue().standing() + ")").withStyle(ChatFormatting.GRAY));
		}
		return lines;
	}

	private static MutableComponent mark(boolean good) {
		return Component.literal(good ? "  + " : "  - ").withStyle(good ? ChatFormatting.GREEN : ChatFormatting.RED);
	}

	private static int pledge(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
		ServerPlayer player = c.getSource().getPlayerOrException();
		MinecraftServer server = c.getSource().getServer();
		Faction k = Factions.byName(server, StringArgumentType.getString(c, "name"));
		if (k == null || k.fallen()) {
			c.getSource().sendFailure(Component.translatable("message.jaymoskingdoms.no_such"));
			return 0;
		}
		if (k.type() == FactionType.BARBARIAN && Hordes.realm(server, k.id())) {
			// (0.7.491) the horde oath: swearing to a greenskin king (HordeCity)
			String failure = HordeCity.swear(player, k);
			if (failure != null) {
				c.getSource().sendFailure(Component.translatable(failure, k.name()));
				return 0;
			}
			return 1;
		}
		if (!k.type().isRealm()) {
			c.getSource().sendFailure(Component.translatable("message.jaymoskingdoms.no_pledge", k.name()));
			return 0;
		}
		if (Factions.of(server, player.getUUID()) != null || HordeCity.oathOf(server, player.getUUID()) != null) {
			c.getSource().sendFailure(Component.translatable("message.jaymoskingdoms.already_sworn"));
			return 0;
		}
		if (CastleCourts.barred(k, player)) {
			c.getSource().sendFailure(Component.translatable("message.jaymoskingdoms.elves.barred"));
			return 0;
		}
		if (Reputation.get(player, k.id()) < Reputation.WELCOME) {
			c.getSource().sendFailure(Component.translatable("message.jaymoskingdoms.not_welcome", k.name()));
			return 0;
		}
		Factions.update(server, k.id(), f -> f.withMember(player.getUUID(), new Faction.Member(Rank.PEASANT.ordinal(), 0)));
		KingdomEvents.announce(server, Component.translatable("message.jaymoskingdoms.pledged", player.getDisplayName(), k.name()).withStyle(ChatFormatting.GOLD));
		Fanfare.title(player, Component.literal(k.name()), Component.translatable("message.jaymoskingdoms.pledged.title"));
		// (sworn before its ruler, if near: a knee, seen from the side, ErrandsAfield)
		if (player.level() instanceof ServerLevel here) {
			ErrandsAfield.sworn(here, player, k);
		}
		return 1;
	}

	/** (0.5.1) Takes up a ruler's offer to be his warden ({@link Wardens}). */
	private static int serve(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
		ServerPlayer player = c.getSource().getPlayerOrException();
		Faction k = Factions.byName(c.getSource().getServer(), StringArgumentType.getString(c, "name"));
		if (k == null || k.fallen()) {
			c.getSource().sendFailure(Component.translatable("message.jaymoskingdoms.no_such"));
			return 0;
		}
		String failure = Wardens.serve(player, k);
		if (failure != null) {
			c.getSource().sendFailure(Component.translatable(failure));
			return 0;
		}
		return 1;
	}

	private static int leave(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
		Outcome out = leave(c.getSource().getPlayerOrException());
		if (!out.ok()) {
			c.getSource().sendFailure(out.message());
			return 0;
		}
		c.getSource().sendSuccess(out::message, false);
		return 1;
	}

	/** {@code player} leaves the realm they're sworn to, or forswears their horde oath. The leave command and the Faction tab ({@link MenuNet}) both use it. */
	static Outcome leave(ServerPlayer player) {
		MinecraftServer server = player.level().getServer();
		Faction k = Factions.of(server, player.getUUID());
		if (k == null) {
			// (0.7.491) or a horde oath forsworn
			Faction horde = HordeCity.forswear(player);
			if (horde != null) {
				return new Outcome(true, Component.translatable("message.jaymoskingdoms.horde_oath.left", horde.name()));
			}
			return new Outcome(false, Component.translatable("message.jaymoskingdoms.not_sworn"));
		}
		// (0.7.225) a sovereign who leaves gives up the crown
		Crowns.abdicate(server, k);
		Factions.update(server, k.id(), f -> f.withMember(player.getUUID(), null));
		Wardens.dismiss(server, k.id(), player.getUUID());
		// leaving stings
		Reputation.change(player, k, -50);
		return new Outcome(true, Component.translatable("message.jaymoskingdoms.left", k.name()));
	}

	private static int deposit(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
		int want = IntegerArgumentType.getInteger(c, "silver");
		Outcome out = deposit(c.getSource().getPlayerOrException(), want);
		if (!out.ok()) {
			c.getSource().sendFailure(out.message());
			return 0;
		}
		c.getSource().sendSuccess(out::message, false);
		return want;
	}

	/** {@code player} pays {@code want} silver (1 to {@link #DEPOSIT_MOST}) into their realm's treasury. The deposit command and the Faction tab both use it. */
	static Outcome deposit(ServerPlayer player, int want) {
		MinecraftServer server = player.level().getServer();
		Faction k = Factions.of(server, player.getUUID());
		if (k == null) {
			return new Outcome(false, Component.translatable("message.jaymoskingdoms.not_sworn"));
		}
		if (want < 1 || want > DEPOSIT_MOST) {
			return new Outcome(false, Component.translatable("message.jaymoskingdoms.not_enough", Money.text(Money.count(player))));
		}
		// (0.7.498) silver is the treasury's unit; coins, coin stacks, purses (worn too) and bundles all count
		// creative players pay nothing, so they may not deposit (it would mint treasury)
		if (player.hasInfiniteMaterials() || !Money.charge(player, Money.worth(want))) {
			return new Outcome(false, Component.translatable("message.jaymoskingdoms.not_enough", Money.text(Money.count(player))));
		}
		Faction paid = Factions.update(server, k.id(), f -> f.withTreasury(f.treasury() + want));
		Reputation.change(player, paid, want / 4);
		KingdomEvents.standing(server, player, paid, paid.member(player.getUUID()).standing() + want);
		return new Outcome(true, Component.translatable("message.jaymoskingdoms.deposited", Money.text(Money.worth(want)), k.name(), paid.treasury()));
	}

	private static int reputation(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
		ServerPlayer player = c.getSource().getPlayerOrException();
		MinecraftServer server = c.getSource().getServer();
		for (Faction k : Factions.all(server)) {
			int rep = Reputation.get(player, k.id());
			c.getSource().sendSuccess(() -> Component.literal(k.name() + ": ").withStyle(ChatFormatting.GOLD)
				.append(Component.translatable("reputation.jaymoskingdoms." + Reputation.word(rep)).withStyle(ChatFormatting.WHITE))
				.append(Component.literal(" (" + rep + ")").withStyle(ChatFormatting.GRAY)), false);
		}
		return 1;
	}

	// ---- operators (debug: plain text) --------------------------------------------------------------------------

	private static int found(CommandContext<CommandSourceStack> c, Castle.Kind kind) throws CommandSyntaxException {
		ServerPlayer player = c.getSource().getPlayerOrException();
		Faction k = KingdomEvents.found(player.level(), player.blockPosition(), kind);
		c.getSource().sendSuccess(() -> Component.literal("Founded " + k.name()), true);
		return 1;
	}

	private static int foundVillage(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
		ServerPlayer player = c.getSource().getPlayerOrException();
		Faction v = Villages.found(player.level(), player.blockPosition());
		c.getSource().sendSuccess(() -> Component.literal("Founded the village of " + v.name()), true);
		return 1;
	}

	private static int caravan(CommandContext<CommandSourceStack> c, @Nullable String name) {
		Faction f = find(c, name);
		if (f == null || f.type() != FactionType.FIEFDOM) {
			c.getSource().sendFailure(Component.literal("Not a fiefdom"));
			return 0;
		}
		Caravans.Caravan sent = Caravans.start(Factions.level(c.getSource().getServer()), f, true);
		if (sent == null) {
			c.getSource().sendFailure(Component.literal(f.name() + " can't send a caravan now (no overlord, at war, or one already out)"));
			return 0;
		}
		c.getSource().sendSuccess(() -> Component.literal(f.name() + " sent caravan " + sent.id() + ": " + sent.carts().size() + " carts, " + sent.load()
			+ " goods, " + sent.guards() + " guards" + (sent.mounted() ? " (mounted)" : "")), true);
		return 1;
	}

	private static int carriage(CommandContext<CommandSourceStack> c) {
		Faction f = find(c, null);
		ServerLevel level = Factions.level(c.getSource().getServer());
		Castle.Keep keep = f == null ? null : Factions.keep(c.getSource().getServer(), f.id());
		if (f == null || keep == null) {
			c.getSource().sendFailure(Component.literal("No realm with a seat here"));
			return 0;
		}
		Wagon w = Carriages.build(level, f, keep);
		c.getSource().sendSuccess(() -> Component.literal(w == null ? "No carriage" : f.name() + "'s carriage waits at " + keep.gate().toShortString()), true);
		return w == null ? 0 : 1;
	}

	private static int treasury(CommandContext<CommandSourceStack> c) {
		Faction f = find(c, null);
		if (f == null) {
			c.getSource().sendFailure(Component.translatable("message.jaymoskingdoms.no_such"));
			return 0;
		}
		int n = IntegerArgumentType.getInteger(c, "silver");
		MinecraftServer server = c.getSource().getServer();
		Faction after = Factions.update(server, f.id(), x -> x.withTreasury(n));
		c.getSource().sendSuccess(() -> Component.literal(f.name() + "'s treasury: " + n + " (worth " + Wealth.worth(server, after) + ", "
			+ Wealth.of(server, after).key() + ")"), true);
		return 1;
	}

	private static int vassal(CommandContext<CommandSourceStack> c) {
		MinecraftServer server = c.getSource().getServer();
		Faction fief = Factions.byName(server, StringArgumentType.getString(c, "fief"));
		Faction lord = Factions.byName(server, StringArgumentType.getString(c, "overlord"));
		if (fief == null || lord == null || fief.id() == lord.id() || !fief.type().isRealm() || lord.type() != FactionType.KINGDOM) {
			c.getSource().sendFailure(Component.literal("Name a realm and the kingdom it's to serve"));
			return 0;
		}
		Relations.vassalize(server, fief.id(), lord.id());
		Wars.syncRelations(server);
		Focus.clear();
		Faction after = Factions.get(server, fief.id());
		c.getSource().sendSuccess(() -> Component.literal(fief.name() + " is now a fiefdom of " + lord.name() + " ("
			+ Focus.of(server, after).key() + ")"), true);
		return 1;
	}

	private static int storage(CommandContext<CommandSourceStack> c, @Nullable String name) {
		Faction f = find(c, name);
		if (f == null) {
			c.getSource().sendFailure(Component.translatable("message.jaymoskingdoms.no_such"));
			return 0;
		}
		ServerLevel level = Factions.level(c.getSource().getServer());
		Map<Item, Integer> totals = Storage.totals(level, f);
		c.getSource().sendSuccess(() -> Component.literal(f.name() + ": " + f.holdings().storage().size() + " containers ("
			+ (Storage.loaded(level, f) ? "loaded" : "not all loaded") + "), depot " + f.holdings().depot().map(p -> p.toShortString()).orElse("none")
			+ ", " + Storage.freeSlots(level, f) + " free slots").withStyle(ChatFormatting.GOLD), false);
		totals.entrySet().stream().sorted(Map.Entry.<Item, Integer>comparingByValue().reversed()).limit(STORAGE_LINES).forEach(e ->
			c.getSource().sendSuccess(() -> Component.literal("  " + e.getValue() + " ").append(new ItemStack(e.getKey()).getHoverName())
				.withStyle(ChatFormatting.GRAY), false));
		return totals.size();
	}

	private static int produce(CommandContext<CommandSourceStack> c, @Nullable String name) {
		Faction f = find(c, name);
		if (f == null) {
			c.getSource().sendFailure(Component.translatable("message.jaymoskingdoms.no_such"));
			return 0;
		}
		Production.produce(Factions.level(c.getSource().getServer()), f, 1);
		Faction after = Factions.get(c.getSource().getServer(), f.id());
		c.getSource().sendSuccess(() -> Component.literal(f.name() + " produced a day's worth (population " + after.holdings().population() + ", crops "
			+ after.holdings().farms() + ", woodland " + after.holdings().forest() + "%, treasury " + after.treasury() + ")"), true);
		return 1;
	}

	private static int storehouse(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
		ServerPlayer player = c.getSource().getPlayerOrException();
		Faction f = find(c, null);
		if (f == null) {
			c.getSource().sendFailure(Component.translatable("message.jaymoskingdoms.no_such"));
			return 0;
		}
		var depot = Storehouse.buildNow(player, f);
		c.getSource().sendSuccess(() -> Component.literal(depot == null ? f.name() + " found no open ground to build on"
			: f.name() + " built its storage at " + depot.toShortString()), true);
		return depot == null ? 0 : 1;
	}

	private static int crew(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
		ServerPlayer player = c.getSource().getPlayerOrException();
		Faction f = find(c, null);
		if (f == null) {
			c.getSource().sendFailure(Component.translatable("message.jaymoskingdoms.no_such"));
			return 0;
		}
		List<Worker> crew = Builders.spawnCrew(player.level(), f);
		c.getSource().sendSuccess(() -> Component.literal(f.name() + " took on a crew of " + crew.size()), true);
		return crew.size();
	}

	private static int hire(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
		ServerPlayer player = c.getSource().getPlayerOrException();
		Faction f = find(c, null);
		if (f == null) {
			c.getSource().sendFailure(Component.translatable("message.jaymoskingdoms.no_such"));
			return 0;
		}
		Worker hired = Economy.hire(player.level(), f);
		c.getSource().sendSuccess(() -> Component.literal(hired == null ? f.name() + " took no one on"
			: f.name() + " took on a " + Folk.roleName(hired.role())), true);
		return hired == null ? 0 : 1;
	}

	private static int relation(CommandContext<CommandSourceStack> c, Relation relation) {
		MinecraftServer server = c.getSource().getServer();
		Faction a = Factions.byName(server, StringArgumentType.getString(c, "a"));
		Faction b = Factions.byName(server, StringArgumentType.getString(c, "b"));
		if (a == null || b == null || a.id() == b.id()) {
			c.getSource().sendFailure(Component.translatable("message.jaymoskingdoms.no_such"));
			return 0;
		}
		Relations.set(server, a.id(), b.id(), relation);
		c.getSource().sendSuccess(() -> Component.literal(a.name() + " and " + b.name() + ": " + relation.id()), true);
		return 1;
	}
}

package com.jaymoskingdoms;

import com.jaymoskingdoms.player.gear.Crude;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.behavior.BehaviorUtils;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.entity.SignText;
import net.minecraft.world.level.block.entity.SignTextSlot;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.RotationSegment;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Holding court (Andy's pick A4, after Fable III's throne, and his answers q40 and q43, 2026-12-03). A player who wears a
 * crown ({@link Crowns}) sits its throne by day (use the throne with an empty hand) and holds court: petitioners come up
 * one at a time and ask, and the sovereign answers on the hail wheel (or right click: {@link Menus}). Two kinds come:
 * <ul>
 * <li><b>Pleas</b> ({@link Pleas}): a villager who can't pay for the job block its trade lacks. While a player wears the
 * crown the steward no longer answers these; they wait for the sovereign's court.</li>
 * <li><b>The steward's matters</b> ({@link Matter}): twelve paired judgements (the granary, the gibbet, the guild tax, the
 * marsh, the levy, the temple, the roads, the mine, the orphans, the militia, tolls, a feud). The kind way costs the
 * treasury, the hard one fills it; each moves the realm's mood (its villagers' MCA mood), its fiefs' loyalty (their
 * tension with it, {@link GreatWars}) and the sovereign's {@link Karma}, and leaves a sign in town that can be seen later:
 * the gibbet stands, the marsh stinks.</li>
 * </ul>
 * Two to four come each day. Skip court and they pile up: a dawn with {@link #PILE} or more waiting lowers everyone's
 * mood ({@link #PILE_GLOOM}). The steward says so when the sovereign walks into the throne room.
 */
final class Courts {
	/** How often court is gone over (ticks); how often the docket and the signs are (ticks). */
	static final int STEP = 20, EVERY = 100;
	/** Holding court: seated this close to the throne's foot (blocks); the steward speaks up to a sovereign this near it. */
	static final double ON_THRONE = 2.5, IN_HALL = 9.0;
	/** New petitions each day (pleas count toward it), the pile that sours the realm, and what it takes off each mood. */
	static final int NEW_LEAST = 2, NEW_MOST = 4, PILE = 6, PILE_GLOOM = 1, MOST_PENDING = 10;
	/** A matter judged doesn't come again for this many days. */
	static final long AGAIN_DAYS = 40L;
	/** Between petitioners; the longest a walk up may take; how long one waits for an answer (ticks). */
	static final long GAP = 200L, WALK_TICKS = 900L, WAIT_TICKS = 1200L;
	/** A petitioner asks this close to the throne. */
	static final double ASK_AT = 3.4;
	/** A sign is raised this far from the seat (blocks), and at least this far from another. */
	static final int SIGN_NEAR = 10, SIGN_FAR = 44, SIGN_APART = 9, SIGN_TRIES = 64;
	/** The marsh's stink reaches a player this near. */
	static final double STINK = 24.0;
	/** The steward's lines (lang {@code court.jaymoskingdoms.waiting.N}), and each matter's after-words ({@code ...done.<a|b>.N}). */
	static final int LINES = 3, DONE_LINES = 2;

	enum Karmic {
		LIGHT, MALICE, BLOOD
	}

	/** One way a matter can go: what it does to the treasury, the people's mood, the fiefs' loyalty and the sovereign, and its sign. */
	record Way(int treasury, int mood, int loyalty, Karmic karma, float weight, Consumer<StagedScenes.B> sign) {
	}

	/** The steward's twelve matters, each with its kind way ({@code a}) and its hard one ({@code b}). */
	enum Matter {
		GRANARY(new Way(-20, 2, 0, Karmic.LIGHT, 2.0F, Courts::dole), new Way(30, -2, 0, Karmic.MALICE, 2.0F, Courts::soldGrain)),
		GIBBET(new Way(0, 1, 0, Karmic.LIGHT, 2.0F, Courts::pardon), new Way(5, -1, 0, Karmic.BLOOD, 2.0F, Courts::gibbet)),
		GUILD_TAX(new Way(20, 1, -5, Karmic.LIGHT, 1.0F, Courts::shutStall), new Way(25, -2, 5, Karmic.MALICE, 2.0F, Courts::fallow)),
		MARSH(new Way(-25, 1, 0, Karmic.LIGHT, 1.0F, Courts::newFields), new Way(10, -1, 0, Karmic.MALICE, 1.0F, Courts::midden)),
		LEVY(new Way(-10, 1, 10, Karmic.LIGHT, 1.0F, Courts::levyHalved), new Way(15, -1, -10, Karmic.MALICE, 1.0F, Courts::muster)),
		TEMPLE(new Way(-20, 1, 0, Karmic.LIGHT, 2.0F, Courts::endowed), new Way(30, -2, 0, Karmic.MALICE, 3.0F, Courts::stripped)),
		ROADS(new Way(-20, 1, 5, Karmic.LIGHT, 1.0F, Courts::lanterns), new Way(0, -2, 0, Karmic.MALICE, 2.0F, Courts::roadGang)),
		MINE(new Way(-15, 1, 0, Karmic.LIGHT, 1.0F, Courts::shored), new Way(30, -2, 0, Karmic.BLOOD, 2.0F, Courts::minersGraves)),
		ORPHANS(new Way(-15, 1, 0, Karmic.LIGHT, 3.0F, Courts::foundlings), new Way(10, -1, 0, Karmic.MALICE, 3.0F, Courts::workhouse)),
		MILITIA(new Way(-15, 1, -5, Karmic.LIGHT, 1.0F, Courts::drillYard), new Way(5, -1, 5, Karmic.MALICE, 1.0F, Courts::surrendered)),
		TOLLS(new Way(-10, 1, 0, Karmic.LIGHT, 1.0F, Courts::openGate), new Way(20, -1, -5, Karmic.MALICE, 1.0F, Courts::tollBooth)),
		FEUD(new Way(-15, 1, 0, Karmic.LIGHT, 2.0F, Courts::peaceTable), new Way(25, -1, 0, Karmic.MALICE, 2.0F, Courts::brokenHouse));

		final Way a, b;

		Matter(Way a, Way b) {
			this.a = a;
			this.b = b;
		}

		String key() {
			return name().toLowerCase(Locale.ROOT);
		}

		Way way(int choice) {
			return choice == 0 ? this.a : this.b;
		}

		static @Nullable Matter of(String key) {
			for (Matter m : values()) {
				if (m.key().equals(key)) {
					return m;
				}
			}
			return null;
		}
	}

	/** A matter judged: which way ({@code 0} kind, {@code 1} hard), the day, and where its sign stands. */
	record Decided(String matter, int choice, long day, Optional<BlockPos> sign) {
		static final Codec<Decided> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.STRING.fieldOf("matter").forGetter(Decided::matter),
			Codec.INT.fieldOf("choice").forGetter(Decided::choice),
			Codec.LONG.fieldOf("day").forGetter(Decided::day),
			BlockPos.CODEC.optionalFieldOf("sign").forGetter(Decided::sign)
		).apply(i, Decided::new));
	}

	/** A realm's court: the last day petitions came, the matters waiting, and those judged. */
	record Docket(long day, List<String> pending, List<Decided> decided) {
		static final Codec<Docket> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.LONG.fieldOf("day").forGetter(Docket::day),
			Codec.STRING.listOf().fieldOf("pending").forGetter(Docket::pending),
			Decided.CODEC.listOf().fieldOf("decided").forGetter(Docket::decided)
		).apply(i, Docket::new));

		static final Docket EMPTY = new Docket(-1L, List.of(), List.of());
	}

	/** Realm id → its court. On the overworld. */
	static final AttachmentType<Map<String, Docket>> DOCKETS = AttachmentRegistry.create(JaymosKingdoms.id("court_dockets"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Docket.CODEC)));

	/** One petitioner coming up, or asking: who, what ({@code plea} or a matter's key), and how long they'll wait. */
	private static final class Hearing {
		final UUID player;
		final UUID who;
		final String what;
		boolean asked;
		long due;

		Hearing(UUID player, UUID who, String what, long due) {
			this.player = player;
			this.who = who;
			this.what = what;
			this.due = due;
		}
	}

	/** Realm id → the petitioner now; realm id → when the next may come; realm id → the day the steward last spoke up. */
	private static final Map<Integer, Hearing> HEARING = new HashMap<>();
	private static final Map<Integer, Long> NEXT = new HashMap<>(), TOLD = new HashMap<>();

	private Courts() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(Courts::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			HEARING.clear();
			NEXT.clear();
			TOLD.clear();
		});
		UseBlockCallback.EVENT.register((player, world, hand, hit) -> {
			if (world.isClientSide() || hand != InteractionHand.MAIN_HAND || !(player instanceof ServerPlayer sp) || !(world instanceof ServerLevel level)
				|| !sp.getMainHandItem().isEmpty() || sp.isShiftKeyDown()) {
				return InteractionResult.PASS;
			}
			return sit(level, sp, hit.getBlockPos()) ? InteractionResult.SUCCESS : InteractionResult.PASS;
		});
	}

	// ---- the throne -----------------------------------------------------------------------------------------------------

	/** The throne's own block beside where a ruler stands ({@code stand}, {@link Castle.Keep#throne}): a stair; null if none. */
	static @Nullable BlockPos seatOf(ServerLevel level, BlockPos stand) {
		for (Direction d : Direction.Plane.HORIZONTAL) {
			BlockPos p = stand.relative(d);
			if (level.getBlockState(p).getBlock() instanceof StairBlock) {
				return p;
			}
		}
		return null;
	}

	/** The way from the throne into the hall (toward its petitioners). */
	static Direction into(ServerLevel level, BlockPos stand) {
		BlockPos seat = seatOf(level, stand);
		if (seat != null) {
			BlockState s = level.getBlockState(seat);
			if (s.hasProperty(StairBlock.FACING)) {
				return s.getValue(StairBlock.FACING).getOpposite();
			}
		}
		return Direction.NORTH;
	}

	/** A sovereign uses their own throne: they sit it. */
	private static boolean sit(ServerLevel level, ServerPlayer player, BlockPos pos) {
		if (!(level.getBlockState(pos).getBlock() instanceof StairBlock) || player.isPassenger()) {
			return false;
		}
		Faction f = Crowns.crownOf(level.getServer(), player.getUUID());
		if (f == null || level != Factions.level(level.getServer())) {
			return false;
		}
		Castle.Keep keep = Factions.keep(level.getServer(), f.id());
		if (keep == null || !pos.equals(seatOf(level, keep.throne()))) {
			return false;
		}
		BlockState s = level.getBlockState(pos);
		Direction facing = s.hasProperty(StairBlock.FACING) ? s.getValue(StairBlock.FACING).getOpposite() : Direction.NORTH;
		return HearthFurniture.sit(level, pos, 0.5, facing, player);
	}

	/** The player holding {@code f}'s court just now (its sovereign, sat on its throne by day), or null. */
	static @Nullable ServerPlayer holding(MinecraftServer server, Faction f) {
		UUID id = Crowns.sovereign(server, f);
		ServerPlayer player = id == null ? null : server.getPlayerList().getPlayer(id);
		Castle.Keep keep = Factions.keep(server, f.id());
		if (player == null || keep == null || !player.isPassenger() || player.level() != Factions.level(server) || !Royals.daytime(player.level())) {
			return null;
		}
		return player.distanceToSqr(Vec3.atBottomCenterOf(keep.throne())) <= ON_THRONE * ON_THRONE ? player : null;
	}

	/** Whoever stands before {@code realm}'s throne asking just now (for the jester to mock, {@link CourtLife}), or null. */
	static @Nullable LivingEntity petitioner(ServerLevel level, int realm) {
		Hearing h = HEARING.get(realm);
		return h != null && level.getEntity(h.who) instanceof LivingEntity e && e.isAlive() ? e : null;
	}

	// ---- the docket -----------------------------------------------------------------------------------------------------

	static Docket docket(MinecraftServer server, int realm) {
		return Factions.level(server).getAttachedOrElse(DOCKETS, Map.of()).getOrDefault(Integer.toString(realm), Docket.EMPTY);
	}

	private static void put(MinecraftServer server, int realm, Docket d) {
		ServerLevel level = Factions.level(server);
		Map<String, Docket> all = new HashMap<>(level.getAttachedOrElse(DOCKETS, Map.of()));
		all.put(Integer.toString(realm), d);
		level.setAttached(DOCKETS, Map.copyOf(all));
	}

	/** A new day at {@code f}'s court: two to four new petitions (its pleas counted), and a pile too high sours the realm. */
	private static void dawn(ServerLevel level, Faction f, Docket d, long today) {
		RandomSource random = level.getRandom();
		List<Villager> pleas = Pleas.waiting(level, f.id());
		List<String> pending = new ArrayList<>(d.pending());
		if (pending.size() + pleas.size() >= PILE) {
			// (skipped court: the people feel it)
			for (Villager v : Villages.people(level, f)) {
				if (!v.isBaby()) {
					McaCompat.cheer(v, -PILE_GLOOM);
				}
			}
		}
		int coming = NEW_LEAST + random.nextInt(NEW_MOST - NEW_LEAST + 1) - Math.min(pleas.size(), NEW_LEAST);
		List<Matter> open = new ArrayList<>();
		for (Matter m : Matter.values()) {
			if ((m != Matter.GUILD_TAX || !SolmereConquests.held(level.getServer(), f.id())) && !pending.contains(m.key()) && d.decided().stream().noneMatch(x -> x.matter().equals(m.key()) && today - x.day() < AGAIN_DAYS)) {
				open.add(m);
			}
		}
		for (int i = 0; i < coming && !open.isEmpty() && pending.size() < MOST_PENDING; i++) {
			pending.add(open.remove(random.nextInt(open.size())).key());
		}
		put(level.getServer(), f.id(), new Docket(today, List.copyOf(pending), d.decided()));
	}

	// ---- court ------------------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		int t = server.getTickCount();
		if (t % STEP != 0) {
			return;
		}
		ServerLevel level = Factions.level(server);
		long now = level.getGameTime();
		long today = Quests.day(level);
		for (Faction f : Factions.all(server)) {
			if (!f.type().isRealm() || f.fallen()) {
				continue;
			}
			UUID sovereign = Crowns.sovereign(server, f);
			if (sovereign == null) {
				HEARING.remove(f.id());
				continue;
			}
			Docket d = docket(server, f.id());
			if (t % EVERY == 0 && d.day() < today) {
				dawn(level, f, d, today);
				d = docket(server, f.id());
			}
			if (t % EVERY == 0) {
				stink(level, d);
				speakUp(level, f, d, sovereign, today);
			}
			ServerPlayer player = holding(server, f);
			Hearing h = HEARING.get(f.id());
			if (player == null) {
				if (h != null) {
					dismiss(level, f.id(), h, now);
				}
				continue;
			}
			if (h == null) {
				if (now >= NEXT.getOrDefault(f.id(), 0L)) {
					call(level, f, d, player, now);
				}
				continue;
			}
			hear(level, f, d, player, h, now);
		}
	}

	/** The next petitioner is sent up: a plea first, then the steward with a matter. */
	private static void call(ServerLevel level, Faction f, Docket d, ServerPlayer player, long now) {
		NEXT.put(f.id(), now + GAP);
		for (Villager v : Pleas.waiting(level, f.id())) {
			if (Routines.idle(v) && !McaCompat.busy(v) && v.distanceToSqr(player) <= 96.0 * 96.0) {
				HEARING.put(f.id(), new Hearing(player.getUUID(), v.getUUID(), "plea", now + WALK_TICKS));
				return;
			}
		}
		if (d.pending().isEmpty()) {
			return;
		}
		PathfinderMob steward = steward(level, f, player);
		if (steward != null) {
			HEARING.put(f.id(), new Hearing(player.getUUID(), steward.getUUID(), d.pending().getFirst(), now + WALK_TICKS));
		}
	}

	/** Who brings the matters: the villager ruling in the sovereign's name, else a grown villager of the realm in the hall. */
	private static @Nullable PathfinderMob steward(ServerLevel level, Faction f, ServerPlayer player) {
		if (f.leader().isPresent() && level.getEntity(f.leader().get()) instanceof PathfinderMob s && s.isAlive() && !s.isPassenger()
			&& s.distanceToSqr(player) <= 64.0 * 64.0) {
			return s;
		}
		PathfinderMob best = null;
		double near = 48.0 * 48.0;
		for (Villager v : Villages.people(level, f)) {
			double dist = v.distanceToSqr(player);
			if (!v.isBaby() && dist < near && Routines.idle(v) && !Pleas.pleading(v)) {
				best = v;
				near = dist;
			}
		}
		return best;
	}

	/** The petitioner walks up, asks, and waits for the answer. */
	private static void hear(ServerLevel level, Faction f, Docket d, ServerPlayer player, Hearing h, long now) {
		if (!(level.getEntity(h.who) instanceof PathfinderMob who) || !who.isAlive() || !player.getUUID().equals(h.player) || now > h.due
			|| who.getTarget() != null) {
			if (h.asked) {
				// (no answer: back another time)
				NEXT.put(f.id(), now + GAP * 3L);
			}
			dismiss(level, f.id(), h, now);
			return;
		}
		if (!h.asked) {
			if (who.distanceToSqr(player) > ASK_AT * ASK_AT) {
				if (now % (STEP * 2L) == 0) {
					Castle.Keep keep = Factions.keep(level.getServer(), f.id());
					BlockPos before = keep == null ? player.blockPosition() : keep.throne().relative(into(level, keep.throne()), 2);
					walk(who, before);
				}
				return;
			}
			hold(who, player);
			h.asked = true;
			h.due = now + WAIT_TICKS;
			ask(level, f, d, player, who, h);
			return;
		}
		hold(who, player);
	}

	private static void ask(ServerLevel level, Faction f, Docket d, ServerPlayer player, PathfinderMob who, Hearing h) {
		RandomSource random = level.getRandom();
		List<Menus.Choice> choices = new ArrayList<>();
		Component words;
		if (h.what.equals("plea")) {
			Block want = who instanceof Villager v ? Pleas.wantOf(v) : null;
			if (!(who instanceof Villager v) || want == null) {
				dismiss(level, f.id(), h, level.getGameTime());
				return;
			}
			long cost = Pleas.emeraldsOf(v);
			words = Component.translatable("pleas.jaymoskingdoms.ask." + random.nextInt(Pleas.LINES), want.getName());
			choices.add(Menus.Choice.of(Component.translatable("court.jaymoskingdoms.plea.give", cost), f.treasury() >= cost,
				p -> judgedPlea(level, f.id(), v, true)));
			choices.add(Menus.Choice.of(Component.translatable("court.jaymoskingdoms.plea.refuse"), p -> judgedPlea(level, f.id(), v, false)));
		} else {
			Matter m = Matter.of(h.what);
			if (m == null) {
				put(level.getServer(), f.id(), new Docket(d.day(), d.pending().stream().filter(x -> !x.equals(h.what)).toList(), d.decided()));
				dismiss(level, f.id(), h, level.getGameTime());
				return;
			}
			words = Component.translatable("court.jaymoskingdoms.matter." + m.key() + ".ask");
			for (int choice = 0; choice < 2; choice++) {
				int c = choice;
				Way w = m.way(choice);
				Component label = Component.translatable("court.jaymoskingdoms.matter." + m.key() + "." + (choice == 0 ? "a" : "b"));
				if (w.treasury() != 0) {
					label = Component.translatable("court.jaymoskingdoms.choice", label, Component.translatable(
						w.treasury() < 0 ? "court.jaymoskingdoms.cost" : "court.jaymoskingdoms.gain", Math.abs(w.treasury())));
				}
				choices.add(Menus.Choice.of(label, w.treasury() >= 0 || f.treasury() >= -w.treasury(), p -> decide(p, f.id(), m, c, who)));
			}
		}
		choices.add(Menus.Choice.of(Component.translatable("court.jaymoskingdoms.later"), p -> {
			Hearing now = HEARING.get(f.id());
			if (now != null) {
				dismiss(level, f.id(), now, level.getGameTime());
			}
		}));
		who.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
		Menus.ask(player, who, words, choices);
	}

	private static void judgedPlea(ServerLevel level, int realm, Villager v, boolean given) {
		Pleas.judged(level, v, given);
		Hearing h = HEARING.remove(realm);
		NEXT.put(realm, level.getGameTime() + GAP);
		if (h != null) {
			release(v);
		}
	}

	/** The sovereign judges {@code m} the {@code choice} way: the treasury, the people, the fiefs, their soul, and a sign in town. */
	private static void decide(ServerPlayer player, int realm, Matter m, int choice, PathfinderMob steward) {
		ServerLevel level = Factions.level(player.level().getServer());
		MinecraftServer server = level.getServer();
		Faction f = Factions.get(server, realm);
		if (f == null || !Crowns.rules(server, f, player.getUUID())) {
			return;
		}
		Way w = m.way(choice);
		if (w.treasury() < 0 && f.treasury() < -w.treasury()) {
			return;
		}
		Factions.update(server, realm, x -> x.withTreasury(Math.max(0L, x.treasury() + w.treasury())));
		for (Villager v : Villages.people(level, f)) {
			if (!v.isBaby()) {
				McaCompat.cheer(v, w.mood());
			}
		}
		if (w.loyalty() != 0) {
			for (Faction fief : Factions.all(server, FactionType.FIEFDOM)) {
				if (!fief.fallen() && fief.overlord() == realm) {
					GreatWars.setTension(server, fief.id(), realm, Math.max(0.0F, GreatWars.tension(server, fief.id(), realm) - w.loyalty()));
				}
			}
		}
		String why = "court_" + m.key();
		switch (w.karma()) {
			case LIGHT -> Karma.light(player, w.weight(), why);
			case MALICE -> Karma.malice(player, w.weight(), why);
			case BLOOD -> Karma.blood(player, w.weight(), why);
		}
		// (a word given on the way up is kept or broken here)
		RulePledges.judged(player, realm, m.key(), choice);
		Docket d = docket(server, realm);
		BlockPos sign = raise(level, f, m, choice, d.decided());
		List<Decided> decided = new ArrayList<>(d.decided());
		decided.removeIf(x -> x.matter().equals(m.key()));
		decided.add(new Decided(m.key(), choice, Quests.day(level), Optional.ofNullable(sign)));
		put(server, realm, new Docket(d.day(), d.pending().stream().filter(x -> !x.equals(m.key())).toList(), List.copyOf(decided)));
		level.playSound(null, steward.blockPosition(), w.treasury() > 0 ? SoundEvents.ARMOR_EQUIP_GOLD.value() : SoundEvents.BOOK_PAGE_TURN,
			SoundSource.NEUTRAL, 0.7F, 1.0F);
		Speech.tell(level, steward, player, Component.translatable("court.jaymoskingdoms.matter." + m.key() + ".done." + (choice == 0 ? "a" : "b") + "."
			+ level.getRandom().nextInt(DONE_LINES)), Speech.GOLD);
		HEARING.remove(realm);
		NEXT.put(realm, level.getGameTime() + GAP);
		release(steward);
	}

	/** The petitioner turns away (back to their day) and the throne is free for the next. */
	private static void dismiss(ServerLevel level, int realm, Hearing h, long now) {
		HEARING.remove(realm);
		NEXT.put(realm, Math.max(NEXT.getOrDefault(realm, 0L), now + GAP));
		if (level.getEntity(h.who) instanceof PathfinderMob who) {
			release(who);
		}
	}

	private static void walk(PathfinderMob who, BlockPos to) {
		if (who instanceof Villager v) {
			BehaviorUtils.setWalkAndLookTargetMemories(v, to, Routines.WALK, 1);
		} else {
			who.getNavigation().moveTo(to.getX() + 0.5, to.getY(), to.getZ() + 0.5, 0.6);
		}
	}

	private static void hold(PathfinderMob who, ServerPlayer player) {
		who.getNavigation().stop();
		if (who instanceof Villager v) {
			v.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
		}
		who.getLookControl().setLookAt(player, 30.0F, 30.0F);
	}

	private static void release(PathfinderMob who) {
		if (who instanceof Villager v) {
			v.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
		}
	}

	/** Once a day, the steward tells a sovereign walking into the hall how many wait, if any do. */
	private static void speakUp(ServerLevel level, Faction f, Docket d, UUID sovereign, long today) {
		ServerPlayer player = level.getServer().getPlayerList().getPlayer(sovereign);
		Castle.Keep keep = Factions.keep(level.getServer(), f.id());
		if (player == null || keep == null || player.level() != level || player.isPassenger() || !Royals.daytime(level)
			|| TOLD.getOrDefault(f.id(), -1L) == today || player.distanceToSqr(Vec3.atBottomCenterOf(keep.throne())) > IN_HALL * IN_HALL) {
			return;
		}
		int waiting = d.pending().size() + Pleas.waiting(level, f.id()).size();
		if (waiting <= 0 || !(f.leader().isPresent() && level.getEntity(f.leader().get()) instanceof LivingEntity steward) || !steward.isAlive()) {
			return;
		}
		TOLD.put(f.id(), today);
		Speech.tell(level, steward, player, Component.translatable("court.jaymoskingdoms.waiting." + level.getRandom().nextInt(LINES), waiting), Speech.GOLD);
	}

	// ---- the signs --------------------------------------------------------------------------------------------------

	/** Raises {@code m}'s sign for its {@code choice} way on open ground in town; where it stands, or null if there was nowhere. */
	private static @Nullable BlockPos raise(ServerLevel level, Faction f, Matter m, int choice, List<Decided> others) {
		RandomSource random = level.getRandom();
		BlockPos seat = f.seat();
		for (int i = 0; i < SIGN_TRIES; i++) {
			double angle = random.nextDouble() * Math.PI * 2.0;
			int dist = SIGN_NEAR + random.nextInt(SIGN_FAR - SIGN_NEAR + 1);
			int x = seat.getX() + (int)Math.round(Math.cos(angle) * dist), z = seat.getZ() + (int)Math.round(Math.sin(angle) * dist);
			if (!Loaded.made(level, x - 2, z - 2, x + 2, z + 2)) {
				continue;
			}
			BlockPos ground = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, new BlockPos(x, 0, z)).below();
			BlockPos at = ground.above();
			if (others.stream().anyMatch(o -> o.sign().isPresent() && o.sign().get().distSqr(at) < SIGN_APART * SIGN_APART) || !open(level, ground)) {
				continue;
			}
			Direction facing = Direction.getApproximateNearest(seat.getX() - x, 0, seat.getZ() - z);
			StagedScenes.B b = new StagedScenes.B(level, at, facing.getAxis().isHorizontal() ? facing : Direction.NORTH, random, null);
			m.way(choice).sign().accept(b);
			notice(b, 0, 2, m.key() + "." + (choice == 0 ? "a" : "b"));
			level.playSound(null, at, SoundEvents.WOOD_PLACE, SoundSource.BLOCKS, 0.8F, 1.0F);
			return at.immutable();
		}
		return null;
	}

	/** A 5x5 patch of natural ground round {@code ground}: flat, dry, open to the sky, nothing built on it or standing over it. */
	private static boolean open(ServerLevel level, BlockPos ground) {
		for (int x = -2; x <= 2; x++) {
			for (int z = -2; z <= 2; z++) {
				BlockPos g = ground.offset(x, 0, z);
				BlockState s = level.getBlockState(g);
				if (level.getHeight(Heightmap.Types.MOTION_BLOCKING, g.getX(), g.getZ()) - 1 != ground.getY() || !s.getFluidState().isEmpty()
					|| level.getBlockEntity(g) != null || !(s.is(BlockTags.DIRT) || s.is(BlockTags.SAND) || s.is(Blocks.GRAVEL))) {
					return false;
				}
				for (int u = 1; u <= 3; u++) {
					if (!level.getBlockState(g.above(u)).isAir()) {
						return false;
					}
				}
			}
		}
		return level.getEntitiesOfClass(LivingEntity.class, new net.minecraft.world.phys.AABB(ground).inflate(3.0, 2.0, 3.0).move(0.0, 1.0, 0.0)).isEmpty();
	}

	/** A standing sign at the front ({@code ahead} toward the seat) carrying the matter's three lines. */
	private static void notice(StagedScenes.B b, int right, int ahead, String key) {
		BlockPos at = b.at(right, 0, ahead);
		if (!b.level.getBlockState(at).isAir()) {
			return;
		}
		b.level.setBlock(at, Blocks.SPRUCE_SIGN.defaultBlockState().setValue(BlockStateProperties.ROTATION_16, RotationSegment.convertToSegment(b.f)),
			Block.UPDATE_ALL);
		if (b.level.getBlockEntity(at) instanceof SignBlockEntity sign) {
			List<Component> rows = List.of(Component.translatable("court.jaymoskingdoms.sign." + key + ".0"),
				Component.translatable("court.jaymoskingdoms.sign." + key + ".1"), Component.translatable("court.jaymoskingdoms.sign." + key + ".2"),
				Component.empty());
			sign.setText(new SignText(rows, rows, DyeColor.BLACK, false), SignTextSlot.FRONT);
			sign.setWaxed(true);
		}
	}

	/** The midden in the marsh stinks for anyone near it. */
	private static void stink(ServerLevel level, Docket d) {
		for (Decided x : d.decided()) {
			if (!x.matter().equals(Matter.MARSH.key()) || x.choice() != 1 || x.sign().isEmpty()) {
				continue;
			}
			BlockPos at = x.sign().get();
			if (!level.hasChunkAt(at) || level.getNearestPlayer(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, STINK, false) == null) {
				continue;
			}
			level.sendParticles(ParticleTypes.SNEEZE, at.getX() + 0.5, at.getY() + 0.8, at.getZ() + 0.5, 6, 1.2, 0.3, 1.2, 0.01);
			level.sendParticles(ParticleTypes.MYCELIUM, at.getX() + 0.5, at.getY() + 1.2, at.getZ() + 0.5, 4, 1.0, 0.5, 1.0, 0.0);
			if (level.getRandom().nextInt(4) == 0) {
				level.playSound(null, at, SoundEvents.COMPOSTER_FILL, SoundSource.BLOCKS, 0.4F, 0.6F);
			}
		}
	}

	// The signs, each built as if facing north ("ahead" is toward the seat). The notice stands at (0, 0, 2).

	private static void dole(StagedScenes.B b) {
		b.log(-1, 0, 0, Blocks.HAY_BLOCK, Direction.Axis.Y).log(-1, 1, 0, Blocks.HAY_BLOCK, Direction.Axis.Y).log(1, 0, 0, Blocks.HAY_BLOCK, Direction.Axis.Y);
		b.put(0, 0, 0, Blocks.BARREL.defaultBlockState().setValue(BlockStateProperties.FACING, Direction.UP));
		b.put(0, 0, 1, Blocks.OAK_FENCE).put(0, 1, 1, Blocks.OAK_PRESSURE_PLATE);
	}

	private static void soldGrain(StagedScenes.B b) {
		for (int r = -1; r <= 1; r++) {
			b.put(r, 0, 0, Blocks.BARREL.defaultBlockState().setValue(BlockStateProperties.FACING, Direction.UP).setValue(BlockStateProperties.OPEN, true));
		}
		b.put(0, 1, 0, Blocks.BARREL.defaultBlockState().setValue(BlockStateProperties.FACING, Direction.UP).setValue(BlockStateProperties.OPEN, true));
		b.put(-2, 0, 1, Blocks.COMPOSTER);
	}

	private static void pardon(StagedScenes.B b) {
		// (the stocks stand empty, opened)
		b.put(-1, 0, 0, Blocks.SPRUCE_FENCE).put(1, 0, 0, Blocks.SPRUCE_FENCE);
		b.slab(-1, 1, 0, Blocks.SPRUCE_SLAB, false).slab(0, 1, 0, Blocks.SPRUCE_SLAB, false).slab(1, 1, 0, Blocks.SPRUCE_SLAB, false);
		b.facing(0, 0, 0, Blocks.SPRUCE_TRAPDOOR, Direction.SOUTH);
		b.candles(-1, 2, 0, Blocks.CANDLE, 2);
	}

	private static void gibbet(StagedScenes.B b) {
		for (int u = 0; u <= 3; u++) {
			b.put(-1, u, 0, Blocks.DARK_OAK_FENCE);
		}
		b.put(0, 3, 0, Blocks.DARK_OAK_FENCE);
		b.put(0, 2, 0, Blocks.IRON_CHAIN);
		b.put(0, 1, 0, Blocks.IRON_BARS);
		b.put(0, 0, 0, Blocks.SKELETON_SKULL.defaultBlockState().setValue(BlockStateProperties.ROTATION_16, 8));
		b.put(-1, -1, 0, Blocks.COBBLESTONE);
	}

	private static void shutStall(StagedScenes.B b) {
		b.put(-1, 0, 0, Blocks.SPRUCE_PLANKS).put(1, 0, 0, Blocks.SPRUCE_PLANKS);
		b.facing(0, 0, 0, Blocks.SPRUCE_TRAPDOOR, Direction.SOUTH);
		for (int r = -1; r <= 1; r++) {
			b.slab(r, 2, 0, Blocks.SPRUCE_SLAB, false);
		}
		b.put(-1, 1, 0, Blocks.SPRUCE_FENCE).put(1, 1, 0, Blocks.SPRUCE_FENCE);
		b.put(0, 1, 0, Blocks.CARPET.pick(DyeColor.GRAY));
	}

	private static void fallow(StagedScenes.B b) {
		for (int r = -2; r <= 2; r++) {
			for (int a = -2; a <= 0; a++) {
				b.put(r, -1, a, (r + a) % 2 == 0 ? Blocks.COARSE_DIRT : Blocks.DIRT);
			}
		}
		b.put(-1, 0, -1, Blocks.DEAD_BUSH).put(1, 0, -2, Blocks.DEAD_BUSH);
		b.put(2, 0, 0, Blocks.SPRUCE_FENCE).put(2, 1, 0, Blocks.CARVED_PUMPKIN.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING,
			Direction.SOUTH));
	}

	private static void newFields(StagedScenes.B b) {
		for (int r = -2; r <= 2; r++) {
			b.put(r, -1, -1, Blocks.FARMLAND);
			b.put(r, 0, -1, Blocks.WHEAT.defaultBlockState().setValue(BlockStateProperties.AGE_7, 3 + Math.abs(r)));
		}
		b.put(0, -1, -2, Blocks.WATER).put(0, 0, -2, Blocks.OAK_TRAPDOOR);
		b.log(-2, 0, 0, Blocks.HAY_BLOCK, Direction.Axis.Y);
	}

	private static void midden(StagedScenes.B b) {
		for (int r = -2; r <= 2; r++) {
			for (int a = -2; a <= 0; a++) {
				b.put(r, -1, a, b.chance(3) ? Blocks.MUD : Blocks.PODZOL);
			}
		}
		b.put(-1, 0, -1, Blocks.COMPOSTER.defaultBlockState().setValue(BlockStateProperties.LEVEL_COMPOSTER, 7));
		b.put(1, 0, -2, Blocks.COMPOSTER.defaultBlockState().setValue(BlockStateProperties.LEVEL_COMPOSTER, 5));
		b.put(0, 0, -1, Blocks.BROWN_MUSHROOM).put(2, 0, -1, Blocks.DEAD_BUSH);
	}

	private static void levyHalved(StagedScenes.B b) {
		b.put(0, 0, 0, Blocks.SPRUCE_FENCE).put(0, 1, 0, Blocks.SPRUCE_FENCE);
		b.put(-1, 0, 0, Blocks.BARREL.defaultBlockState().setValue(BlockStateProperties.FACING, Direction.UP));
		stand(b, 1, 0, Items.LEATHER_HELMET, ItemStack.EMPTY);
	}

	private static void muster(StagedScenes.B b) {
		stand(b, -2, 0, Items.IRON_HELMET, new ItemStack(Items.IRON_SPEAR));
		stand(b, 0, -1, Items.IRON_HELMET, new ItemStack(Items.IRON_SPEAR));
		stand(b, 2, 0, Items.CHAINMAIL_HELMET, new ItemStack(Items.IRON_SPEAR));
		b.log(1, 0, -2, Blocks.HAY_BLOCK, Direction.Axis.Y).put(1, 1, -2, Blocks.TARGET);
	}

	private static void endowed(StagedScenes.B b) {
		b.stairs(0, 0, -1, Blocks.POLISHED_ANDESITE_STAIRS, Direction.SOUTH, false);
		b.put(0, 0, -2, Blocks.CHISELED_STONE_BRICKS).put(0, 1, -2, Blocks.GOLD_BLOCK);
		b.put(-1, 0, -2, Blocks.STONE_BRICKS).put(1, 0, -2, Blocks.STONE_BRICKS);
		b.put(-1, 1, -2, Blocks.CANDLE.defaultBlockState().setValue(BlockStateProperties.CANDLES, 3).setValue(BlockStateProperties.LIT, true));
		b.put(1, 1, -2, Blocks.CANDLE.defaultBlockState().setValue(BlockStateProperties.CANDLES, 3).setValue(BlockStateProperties.LIT, true));
		b.put(0, 2, -2, Blocks.BANNER.pick(DyeColor.WHITE));
	}

	private static void stripped(StagedScenes.B b) {
		b.put(0, 0, -2, Blocks.CRACKED_STONE_BRICKS).put(-1, 0, -2, Blocks.MOSSY_STONE_BRICKS).put(1, 0, -2, Blocks.CRACKED_STONE_BRICKS);
		b.candles(-1, 1, -2, Blocks.CANDLE, 1).candles(1, 0, -1, Blocks.CANDLE, 1);
		b.put(0, 1, -2, Blocks.STONE_BRICK_WALL);
	}

	private static void lanterns(StagedScenes.B b) {
		for (int r : new int[] {-2, 2}) {
			b.put(r, 0, 0, Blocks.SPRUCE_FENCE).put(r, 1, 0, Blocks.SPRUCE_FENCE).put(r, 2, 0, Blocks.LANTERN);
		}
		for (int r = -1; r <= 1; r++) {
			b.put(r, -1, 0, Blocks.DIRT_PATH).put(r, -1, -1, Blocks.DIRT_PATH).put(r, -1, 1, Blocks.GRAVEL);
		}
	}

	private static void roadGang(StagedScenes.B b) {
		b.put(-1, 0, 0, Blocks.SPRUCE_FENCE).put(1, 0, 0, Blocks.SPRUCE_FENCE);
		b.put(-1, 1, 0, Blocks.IRON_CHAIN).put(1, 1, 0, Blocks.IRON_CHAIN);
		b.put(0, 0, -1, Blocks.GRAVEL).put(1, 0, -1, Blocks.COBBLESTONE).put(-1, 0, -2, Blocks.COBBLESTONE);
		b.put(0, 0, -2, Blocks.CAULDRON);
	}

	private static void shored(StagedScenes.B b) {
		b.log(-1, 0, -1, Blocks.STRIPPED_OAK_LOG, Direction.Axis.Y).log(-1, 1, -1, Blocks.STRIPPED_OAK_LOG, Direction.Axis.Y);
		b.log(1, 0, -1, Blocks.STRIPPED_OAK_LOG, Direction.Axis.Y).log(1, 1, -1, Blocks.STRIPPED_OAK_LOG, Direction.Axis.Y);
		b.log(-1, 2, -1, Blocks.STRIPPED_OAK_LOG, Direction.Axis.X).log(0, 2, -1, Blocks.STRIPPED_OAK_LOG, Direction.Axis.X)
			.log(1, 2, -1, Blocks.STRIPPED_OAK_LOG, Direction.Axis.X);
		b.put(0, 1, -1, Blocks.LANTERN.defaultBlockState().setValue(BlockStateProperties.HANGING, true));
		b.put(0, 0, -2, Blocks.RAIL);
	}

	private static void minersGraves(StagedScenes.B b) {
		for (int r : new int[] {-2, 0, 2}) {
			b.put(r, -1, -1, Blocks.COARSE_DIRT);
			b.put(r, 0, -2, Blocks.COBBLESTONE_WALL);
			b.candles(r, 1, -2, Blocks.CANDLE, 1);
		}
		b.put(1, 0, 0, Blocks.IRON_BARS);
	}

	private static void foundlings(StagedScenes.B b) {
		b.bed(-1, -1, Blocks.BED.pick(DyeColor.LIGHT_BLUE), Direction.NORTH);
		b.bed(1, -1, Blocks.BED.pick(DyeColor.YELLOW), Direction.NORTH);
		for (int r = -2; r <= 2; r++) {
			b.slab(r, 2, -1, Blocks.SPRUCE_SLAB, false).slab(r, 2, 0, Blocks.SPRUCE_SLAB, false);
		}
		b.put(-2, 0, 0, Blocks.SPRUCE_FENCE).put(-2, 1, 0, Blocks.SPRUCE_FENCE).put(2, 0, 0, Blocks.SPRUCE_FENCE).put(2, 1, 0, Blocks.SPRUCE_FENCE);
		b.put(0, 0, 0, Blocks.POTTED_POPPY);
	}

	private static void workhouse(StagedScenes.B b) {
		b.facing(-1, 0, -1, Blocks.LOOM, Direction.SOUTH).facing(1, 0, -1, Blocks.LOOM, Direction.SOUTH);
		for (int r = -2; r <= 2; r++) {
			b.put(r, 0, -2, Blocks.IRON_BARS);
		}
		b.put(0, 0, -1, Blocks.OAK_STAIRS.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.NORTH));
	}

	private static void drillYard(StagedScenes.B b) {
		b.log(-1, 0, -2, Blocks.HAY_BLOCK, Direction.Axis.Y).put(-1, 1, -2, Blocks.TARGET);
		b.log(1, 0, -2, Blocks.HAY_BLOCK, Direction.Axis.Y).put(1, 1, -2, Blocks.TARGET);
		stand(b, 0, 0, Items.LEATHER_HELMET, Crude.stack(Items.STONE_SPEAR));
	}

	private static void surrendered(StagedScenes.B b) {
		for (int r = -1; r <= 1; r++) {
			b.put(r, 0, -2, Blocks.IRON_BARS).put(r, 1, -2, Blocks.IRON_BARS);
		}
		b.put(-2, 0, -2, Blocks.STONE_BRICKS).put(2, 0, -2, Blocks.STONE_BRICKS).put(0, 0, -3, Blocks.CHEST.defaultBlockState()
			.setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.SOUTH));
	}

	private static void openGate(StagedScenes.B b) {
		b.put(-2, 0, 0, Blocks.SPRUCE_FENCE).put(2, 0, 0, Blocks.SPRUCE_FENCE).put(-1, 0, 0, Blocks.SPRUCE_FENCE).put(1, 0, 0, Blocks.SPRUCE_FENCE);
		b.put(0, 0, 0, Blocks.SPRUCE_FENCE_GATE.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.NORTH)
			.setValue(BlockStateProperties.OPEN, true));
	}

	private static void tollBooth(StagedScenes.B b) {
		b.put(-2, 0, 0, Blocks.SPRUCE_FENCE).put(2, 0, 0, Blocks.SPRUCE_FENCE).put(-1, 0, 0, Blocks.SPRUCE_FENCE).put(1, 0, 0, Blocks.SPRUCE_FENCE);
		b.put(0, 0, 0, Blocks.SPRUCE_FENCE_GATE.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.NORTH));
		b.put(-1, 0, -1, Blocks.CHEST.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.EAST));
		b.put(1, 0, -1, Blocks.LANTERN);
	}

	private static void peaceTable(StagedScenes.B b) {
		b.put(0, 0, -1, Blocks.OAK_FENCE).put(0, 1, -1, Blocks.OAK_PRESSURE_PLATE).put(1, 0, -1, Blocks.OAK_FENCE).put(1, 1, -1, Blocks.OAK_PRESSURE_PLATE);
		b.stairs(-1, 0, -1, Blocks.OAK_STAIRS, Direction.WEST, false).stairs(2, 0, -1, Blocks.OAK_STAIRS, Direction.EAST, false);
		b.candles(0, 2, -1, Blocks.CANDLE, 2);
	}

	private static void brokenHouse(StagedScenes.B b) {
		b.put(-2, 0, -2, Blocks.STRIPPED_DARK_OAK_LOG).put(-2, 1, -2, Blocks.STRIPPED_DARK_OAK_LOG).put(-1, 0, -2, Blocks.COAL_BLOCK);
		b.put(0, 0, -2, Blocks.DARK_OAK_FENCE).put(1, 0, -2, Blocks.COBBLESTONE).put(2, 0, -2, Blocks.DARK_OAK_FENCE);
		b.put(1, 0, -1, Blocks.CAMPFIRE.defaultBlockState().setValue(BlockStateProperties.LIT, false));
	}

	/** An armour stand at the spot, in a helmet, holding {@code held}. */
	private static void stand(StagedScenes.B b, int right, int ahead, net.minecraft.world.item.Item helmet, ItemStack held) {
		if (!(b.level instanceof ServerLevel level)) {
			return;
		}
		ArmorStand stand = net.minecraft.world.entity.EntityTypes.ARMOR_STAND.create(level, EntitySpawnReason.TRIGGERED);
		if (stand == null) {
			return;
		}
		BlockPos at = b.at(right, 0, ahead);
		stand.snapTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, b.f.toYRot() + 180.0F, 0.0F);
		stand.setItemSlot(EquipmentSlot.HEAD, new ItemStack(helmet));
		if (!held.isEmpty()) {
			stand.setItemSlot(EquipmentSlot.MAINHAND, held);
		}
		level.addFreshEntity(stand);
	}
}

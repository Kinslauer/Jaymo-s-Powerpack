package com.jaymoskingdoms;

import com.jaymoskingdoms.fight.tactics.Rearm;
import com.jaymoskingdoms.money.Money;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import org.jspecify.annotations.Nullable;

/**
 * Andy's pick b6 (2026-12-17): "Board work and branching talk asking for break-outs: kin begging you to free a son, a
 * speakeasy boss paying to get his man out (or quiet him), a wrongly held prisoner who asks you to clear their name by
 * finding the real thief or the lying witness, and a prisoner offering a hidden stash for their freedom."
 * <p>
 * Each is a {@link Quest#RESCUE} whose objective target is {@code breakout:<kind>} ({@link #is}), about the crook held
 * ({@code other}):
 * <ul>
 * <li><b>kin</b>: a held crook's family (MCA's tree) has the work to offer, their ! over them, the next day or so: get
 * them out (any way: a door opened, a fine paid, a pardon begged), and tell the one who asked.</li>
 * <li><b>boss</b> and <b>quiet</b>: the speakeasy's fixer has a word about his men in the cells: get one out, or make sure
 * one who knows too much never talks (he dies, in there or out); both handed in to him. The quiet one is dark work.</li>
 * <li><b>wronged</b>: some held for a theft didn't do it ({@link #held}): ask a prisoner what they're in for
 * ({@link Hails.Act#HEAR_PRISONER}) and they name who did, or the witness who lied. Press that one
 * ({@link Hails.Act#PRESS_CULPRIT}, once a day): by their temper they own up (they're taken, the prisoner's let go) or
 * brazen it out. Then the prisoner thanks you.</li>
 * <li><b>stash</b>: a crook of some note offers where they buried their take, for their freedom: get them out and they
 * tell you (the place is dug then, a chest under a patch of coarse dirt), and a scrawled note of it.</li>
 * </ul>
 */
final class JailQuests {
	static final String TARGET = "breakout:";
	static final String KIN = "kin", BOSS = "boss", QUIET = "quiet", WRONGED = "wronged", STASH = "stash";
	/** The share of crooks held for a theft who didn't do it. */
	static final float WRONGED_CHANCE = 0.25F;
	static final Set<String> WRONGABLE = Set.of("thief", "mugged", "stolen_goods", "robbing", "arson");
	/** A culprit is picked from the townsfolk this near the seat (blocks). */
	static final double TOWN = 96.0;
	/** What each pays (coins' worth): kin, and this more per point of notoriety; the fixer's two. Hearts from kin. */
	static final int KIN_PAY = 6, KIN_PER = 2, KIN_HEARTS = 30, BOSS_PAY = 15, QUIET_PAY = 12, WRONGED_PAY = 4, WRONGED_HEARTS = 20;
	/** The fixer's work on at most this many of his men at once; notoriety for his word on them; quieting, the one who knows that much. */
	static final int FIXER_MOST = 2, FIXER_FROM = 1, QUIET_FROM = 3;
	/** A stash is dug this far from the seat (blocks). */
	static final int STASH_LEAST = 60, STASH_SPREAD = 90;
	/** A culprit owns up by temperament; more facing a weapon. */
	static final float PRESS_ARMED = 0.2F;
	/** A prisoner of this much notoriety has a stash to offer. */
	static final int STASH_FROM = 2;
	/** Handed back to a freed prisoner this near (blocks). */
	static final double THANKS_NEAR = 8.0;
	static final int LINES = 3;
	static final float MALICE = 3.0F;

	/** Held wrongly: who really did it (or lied that they did), their name, whether it was a lie, for what. */
	record Wronged(UUID culprit, String name, boolean liar, String crime) {
		static final Codec<Wronged> CODEC = RecordCodecBuilder.create(i -> i.group(
			UUIDUtil.CODEC.fieldOf("culprit").forGetter(Wronged::culprit),
			Codec.STRING.fieldOf("name").forGetter(Wronged::name),
			Codec.BOOL.fieldOf("liar").forGetter(Wronged::liar),
			Codec.STRING.fieldOf("crime").forGetter(Wronged::crime)
		).apply(i, Wronged::new));
	}

	/** On the Overworld: held crook → who really did it. Saved. */
	static final AttachmentType<Map<String, Wronged>> WRONGED_HELD = AttachmentRegistry.create(JaymosKingdoms.id("wrongly_held"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Wronged.CODEC)));
	/** On a held crook: their kin have asked someone already. Saved. */
	static final AttachmentType<Boolean> KIN_ASKED = AttachmentRegistry.create(JaymosKingdoms.id("kin_asked_breakout"), builder -> builder.persistent(Codec.BOOL));

	/** Culprit → the day they were last pressed. */
	private static final Map<UUID, Long> PRESSED = new HashMap<>();

	private JailQuests() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(JailQuests::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> PRESSED.clear());
	}

	// ---- the quest -------------------------------------------------------------------------------------------------------

	/** {@code q} is a break-out's. */
	static boolean is(Quest q) {
		return q.kind() == Quest.RESCUE && q.objective().target().startsWith(TARGET);
	}

	/** Its kind: kin, boss, quiet, wronged, stash. */
	static String kind(Quest q) {
		String rest = q.objective().target().substring(TARGET.length());
		int bar = rest.indexOf('|');
		return bar < 0 ? rest : rest.substring(0, bar);
	}

	/** Dark work, paid in malice: having one quieted. */
	static boolean dark(Quest q) {
		return is(q) && QUIET.equals(kind(q));
	}

	/** The wronged one's culprit (their UUID, name, a liar or the thief), from the target; null for the rest. */
	private static @Nullable Wronged culprit(Quest q) {
		String[] parts = q.objective().target().split("\\|");
		if (parts.length < 4 || !WRONGED.equals(kind(q))) {
			return null;
		}
		try {
			return new Wronged(UUID.fromString(parts[1]), parts[2], parts[3].equals("1"), "");
		} catch (IllegalArgumentException e) {
			return null;
		}
	}

	/** (From {@link Quests}) What's left of {@code q}. */
	static Component objective(Quest q) {
		Quest.Objective o = q.objective();
		String kind = kind(q);
		if (q.counted()) {
			return WRONGED.equals(kind) ? Component.translatable("quest.jaymoskingdoms.objective.breakout.thanked", o.otherName())
				: Component.translatable("quest.jaymoskingdoms.objective.breakout.back", q.giver().name());
		}
		Wronged w = culprit(q);
		return switch (kind) {
			case QUIET -> Component.translatable("quest.jaymoskingdoms.objective.breakout.quiet", o.otherName(), o.place());
			case WRONGED -> Component.translatable(w != null && w.liar() ? "quest.jaymoskingdoms.objective.breakout.liar"
				: "quest.jaymoskingdoms.objective.breakout.thief", w == null ? "" : w.name(), o.otherName());
			default -> Component.translatable("quest.jaymoskingdoms.objective.breakout.free", o.otherName(), o.place());
		};
	}

	private static Quest make(LivingEntity giver, int faction, String kind, String extra, LivingEntity crook, Faction realm, int pay, int hearts) {
		Quest.Giver who = new Quest.Giver(giver.getUUID(), giver.getName().getString(), faction, false, QuestBoard.job(giver));
		Quest.Objective o = new Quest.Objective(TARGET + kind + extra, 1, 0, Optional.empty(), Optional.of(crook.getUUID()), crook.getName().getString(),
			realm.name(), false);
		Quest.Reward r = new Quest.Reward(pay, List.of(), Optional.empty(), Optional.empty(), hearts, 0, 0);
		return new Quest(UUID.randomUUID().toString(), Quest.RESCUE, "breakout." + kind, who, o, r, 0L);
	}

	/** {@code player}'s break-out quests about {@code crook}. */
	private static List<Quest> about(ServerPlayer player, UUID crook) {
		List<Quest> out = new ArrayList<>();
		for (Quest q : Quests.log(player)) {
			if (is(q) && q.objective().other().map(crook::equals).orElse(false)) {
				out.add(q);
			}
		}
		return out;
	}

	private static void progress(ServerLevel level, ServerPlayer player, Quest q) {
		Quest next = q.withProgress(q.objective().count());
		Quests.put(player, next);
		player.sendOverlayMessage(objective(next).copy().withStyle(ChatFormatting.GREEN));
		Quests.sync(player, true);
	}

	// ---- held, freed, dead -----------------------------------------------------------------------------------------------

	/** (From {@link Hearings#holdCrook}) {@code crook} is shut in {@code f}'s cells for {@code crime}: some held for a theft didn't do it. */
	static void held(ServerLevel level, PathfinderMob crook, Faction f, String crime, @Nullable UUID bringer) {
		RandomSource random = level.getRandom();
		if (!WRONGABLE.contains(crime) || Looters.is(crook) || random.nextFloat() >= WRONGED_CHANCE) {
			return;
		}
		List<Villager> folk = level.getEntitiesOfClass(Villager.class, new AABB(f.seat()).inflate(TOWN), v -> v.isAlive() && !v.isBaby() && v != crook
			&& !Downed.isGuard(v) && Rulers.of(level, f) != v && !Hearings.heldCrook(v) && !v.getUUID().equals(bringer));
		if (folk.isEmpty()) {
			return;
		}
		Villager culprit = folk.get(random.nextInt(folk.size()));
		ServerLevel overworld = Factions.level(level.getServer());
		Map<String, Wronged> all = new HashMap<>(overworld.getAttachedOrElse(WRONGED_HELD, Map.of()));
		all.put(crook.getStringUUID(), new Wronged(culprit.getUUID(), culprit.getName().getString(), random.nextFloat() < 0.4F, crime));
		overworld.setAttached(WRONGED_HELD, all);
	}

	private static @Nullable Wronged wronged(MinecraftServer server, UUID crook) {
		return Factions.level(server).getAttachedOrElse(WRONGED_HELD, Map.<String, Wronged>of()).get(crook.toString());
	}

	private static void cleared(MinecraftServer server, UUID crook) {
		ServerLevel overworld = Factions.level(server);
		Map<String, Wronged> all = overworld.getAttachedOrElse(WRONGED_HELD, Map.of());
		if (all.containsKey(crook.toString())) {
			Map<String, Wronged> next = new HashMap<>(all);
			next.remove(crook.toString());
			overworld.setAttached(WRONGED_HELD, next);
		}
	}

	/** (From {@link Breakouts}) {@code crook} is out of the cells, by {@code by}'s doing: their quests to free them are done (a stash told). */
	static void freed(ServerLevel level, PathfinderMob crook, @Nullable ServerPlayer by) {
		cleared(level.getServer(), crook.getUUID());
		if (by == null) {
			return;
		}
		for (Quest q : about(by, crook.getUUID())) {
			if (q.counted() || QUIET.equals(kind(q))) {
				continue;
			}
			progress(level, by, q);
			if (STASH.equals(kind(q))) {
				stash(level, by, crook, Quests.quest(by, q.id()));
			}
		}
	}

	/** One held (or let out) dies: one to be quieted is quiet. */
	static void died(LivingEntity entity, DamageSource source) {
		if (!(entity.level() instanceof ServerLevel level)) {
			return;
		}
		for (ServerPlayer p : level.getServer().getPlayerList().getPlayers()) {
			for (Quest q : about(p, entity.getUUID())) {
				if (QUIET.equals(kind(q)) && !q.counted()) {
					progress(level, p, q);
				}
			}
		}
	}

	// ---- the stash -------------------------------------------------------------------------------------------------------

	/** Out with {@code player}'s help: {@code crook} tells where their take is buried (dug now), and the quest is paid with it. */
	private static void stash(ServerLevel level, ServerPlayer player, PathfinderMob crook, @Nullable Quest q) {
		Faction f = q == null ? null : Factions.get(level.getServer(), q.giver().faction());
		if (q == null || f == null) {
			return;
		}
		RandomSource random = level.getRandom();
		BlockPos at = null;
		for (int tries = 0; tries < 6 && at == null; tries++) {
			double a = random.nextDouble() * Math.PI * 2.0;
			double d = STASH_LEAST + random.nextInt(STASH_SPREAD + 1);
			int x = f.seat().getX() + (int)Math.round(Math.cos(a) * d), z = f.seat().getZ() + (int)Math.round(Math.sin(a) * d);
			level.getChunk(x >> 4, z >> 4);
			int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
			BlockPos ground = new BlockPos(x, top - 1, z);
			if (level.getFluidState(ground).isEmpty() && level.getBlockState(ground).isSolid()) {
				at = ground.below();
			}
		}
		if (at == null) {
			return;
		}
		level.setBlockAndUpdate(at, Blocks.CHEST.defaultBlockState());
		level.setBlockAndUpdate(at.above(), Blocks.COARSE_DIRT.defaultBlockState());
		if (level.getBlockEntity(at) instanceof ChestBlockEntity chest) {
			List<ItemStack> loot = new ArrayList<>(Money.stacks(f, Money.worth(10 + random.nextInt(16))));
			loot.add(new ItemStack(Items.IRON_INGOT, 2 + random.nextInt(4)));
			loot.add(new ItemStack(Items.EMERALD, 1 + random.nextInt(2)));
			if (random.nextBoolean()) {
				loot.add(new ItemStack(Lockpicking.LOCKPICK));
			}
			for (int i = 0; i < loot.size() && i < chest.getContainerSize(); i++) {
				chest.setItem(i, loot.get(i));
			}
			chest.setChanged();
		}
		Speech.sayTo(level, crook, player, Component.translatable("breakout.jaymoskingdoms.stash." + random.nextInt(LINES), at.getX(), at.getZ()), Speech.GOLD);
		ItemStack note = new ItemStack(Items.PAPER);
		note.set(DataComponents.CUSTOM_NAME, Component.translatable("item.jaymoskingdoms.stash_note", crook.getName(), at.getX(), at.getZ())
			.withStyle(ChatFormatting.WHITE));
		if (!player.getInventory().add(note)) {
			player.spawnAtLocation(level, note);
		}
		Quests.handInHit(level, player, crook, f, q);
	}

	// ---- the hail wheel --------------------------------------------------------------------------------------------------

	/** The acts past the 64th {@code player} has for {@code who}: what a prisoner is in for, and pressing a culprit. */
	static long offered(ServerPlayer player, LivingEntity who) {
		long out = 0L;
		if (Hearings.heldCrook(who)) {
			out |= Hails.Act.HEAR_PRISONER.hiBit();
		}
		if (who instanceof Villager && PRESSED.getOrDefault(who.getUUID(), -1L) != day(player.level().getServer())) {
			for (Quest q : Quests.log(player)) {
				Wronged w = is(q) && !q.counted() ? culprit(q) : null;
				if (w != null && w.culprit().equals(who.getUUID())) {
					out |= Hails.Act.PRESS_CULPRIT.hiBit();
					break;
				}
			}
		}
		return out;
	}

	private static long day(MinecraftServer server) {
		return Math.floorDiv(server.overworld().getOverworldClockTime(), 24000L);
	}

	/** What are you in for? Their story, and work if they have it: clear their name, or a stash for their freedom. */
	static void hear(ServerLevel level, ServerPlayer player, Mob crook) {
		Hearings.Crook c = Hearings.crook(level.getServer(), crook.getUUID());
		Faction f = c == null ? null : Factions.get(level.getServer(), c.realm());
		if (c == null || f == null) {
			return;
		}
		RandomSource random = level.getRandom();
		Component crime = Component.translatable("crime.jaymoskingdoms." + c.crime());
		if (!about(player, crook.getUUID()).isEmpty()) {
			Speech.sayTo(level, crook, player, Component.translatable("breakout.jaymoskingdoms.story.again." + random.nextInt(LINES)), Speech.WHITE);
			return;
		}
		Wronged w = wronged(level.getServer(), crook.getUUID());
		Quest q;
		Component words;
		if (w != null) {
			words = Component.translatable("breakout.jaymoskingdoms.story." + (w.liar() ? "lied." : "framed.") + random.nextInt(LINES), crime, w.name());
			q = make(crook, f.id(), WRONGED, "|" + w.culprit() + "|" + w.name() + "|" + (w.liar() ? "1" : "0"), crook, f, WRONGED_PAY, WRONGED_HEARTS);
		} else if (c.notoriety() >= STASH_FROM) {
			words = Component.translatable("breakout.jaymoskingdoms.story.stash." + random.nextInt(LINES), crime);
			q = make(crook, f.id(), STASH, "", crook, f, 0, 0);
		} else {
			Speech.sayTo(level, crook, player, Component.translatable("breakout.jaymoskingdoms.story.plain." + random.nextInt(LINES), crime), Speech.WHITE);
			return;
		}
		Speech.sayTo(level, crook, player, words, Speech.WHITE);
		Quest offer = q;
		Menus.ask(player, crook, words, List.of(
			Menus.Choice.of(Component.translatable("speech.jaymoskingdoms.breakout.take_on"), sp -> take(sp, crook, offer)),
			Menus.Choice.of(Component.translatable("speech.jaymoskingdoms.breakout.not_now"), sp -> {
			})));
	}

	private static void take(ServerPlayer player, LivingEntity giver, Quest q) {
		UUID crook = q.objective().other().orElse(null);
		if (crook != null && !about(player, crook).isEmpty()) {
			return;
		}
		Quests.set(player, q.withGivenAt(player.level().getGameTime()));
		player.sendSystemMessage(Component.translatable("quest.jaymoskingdoms.accepted", Quests.title(q)).withStyle(ChatFormatting.YELLOW));
		player.level().playSound(null, player.blockPosition(), SoundEvents.BOOK_PAGE_TURN, SoundSource.PLAYERS, 1.0F, 1.0F);
		Quests.sync(player, true);
	}

	/** Press the one a prisoner named: they own up (taken, and the prisoner's let go) or brazen it out, by their temper. */
	static void press(ServerLevel level, ServerPlayer player, Mob mob) {
		if (!(mob instanceof Villager v)) {
			return;
		}
		Quest q = null;
		Wronged w = null;
		for (Quest each : Quests.log(player)) {
			Wronged cw = is(each) && !each.counted() ? culprit(each) : null;
			if (cw != null && cw.culprit().equals(v.getUUID())) {
				q = each;
				w = cw;
				break;
			}
		}
		if (q == null || PRESSED.getOrDefault(v.getUUID(), -1L) == day(level.getServer())) {
			return;
		}
		PRESSED.put(v.getUUID(), day(level.getServer()));
		Faction f = Factions.get(level.getServer(), q.giver().faction());
		RandomSource random = level.getRandom();
		Temperaments.Temperament t = Temperaments.of(v);
		float chance = t == null ? 0.5F : switch (t) {
			case TIMID -> 0.8F;
			case GLOOMY, DEVOUT, KINDHEARTED -> 0.7F;
			case DUTIFUL -> 0.6F;
			case CHEERFUL -> 0.5F;
			case GREEDY -> 0.4F;
			case PROUD, SUSPICIOUS, HOTHEADED -> 0.3F;
			case BRAVE -> 0.25F;
			case SPITEFUL -> 0.2F;
		};
		if (Rearm.isWeapon(player.getMainHandItem())) {
			chance += PRESS_ARMED;
		}
		if (f == null || random.nextFloat() >= chance) {
			Speech.say(level, v, Component.translatable("breakout.jaymoskingdoms.press.no." + random.nextInt(LINES), q.objective().otherName()), Speech.RED, 16.0);
			return;
		}
		// owned up, aloud, where the guards hear it
		Speech.say(level, v, Component.translatable("breakout.jaymoskingdoms.press." + (w.liar() ? "lied." : "took.") + random.nextInt(LINES),
			q.objective().otherName()), Speech.GOLD, 24.0);
		Wronged held = wronged(level.getServer(), q.objective().other().orElse(new UUID(0L, 0L)));
		Arrests.arrest(level, v, f, w.liar() ? "false_witness" : held != null ? held.crime() : "thief");
		UUID crookId = q.objective().other().orElse(null);
		if (crookId != null && level.getEntity(crookId) instanceof PathfinderMob crook && Hearings.heldCrook(crook)) {
			Breakouts.release(level, crook, f, player);
		} else if (crookId != null) {
			// (not loaded: let out when next they're about; the quest is done)
			Hearings.letGo(level.getServer(), crookId);
			cleared(level.getServer(), crookId);
			progress(level, player, q);
		}
	}

	// ---- the tick: kin asking, quests gone moot, thanks --------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		ServerLevel level = Factions.level(server);
		long now = level.getGameTime();
		if (now % 40 == 0) {
			thanks(level);
		}
		if (now % 200 != 0) {
			return;
		}
		for (Map.Entry<String, Hearings.Crook> e : Hearings.crooks(server).entrySet()) {
			UUID id;
			try {
				id = UUID.fromString(e.getKey());
			} catch (IllegalArgumentException ex) {
				continue;
			}
			if (level.getEntity(id) instanceof PathfinderMob crook && crook.isAlive() && !crook.hasAttached(KIN_ASKED)) {
				kinAsk(level, crook, e.getValue());
			}
		}
		for (ServerPlayer p : server.getPlayerList().getPlayers()) {
			moot(level, p);
		}
	}

	/** A held crook's family: one of them, about in the town, has work for whoever will get them out. */
	private static void kinAsk(ServerLevel level, PathfinderMob crook, Hearings.Crook c) {
		Faction f = Factions.get(level.getServer(), c.realm());
		if (f == null) {
			return;
		}
		for (String[] member : McaCompat.family(crook)) {
			UUID kinId;
			try {
				kinId = UUID.fromString(member[0]);
			} catch (IllegalArgumentException ex) {
				continue;
			}
			if (!(level.getEntity(kinId) instanceof Villager kin) || !kin.isAlive() || kin.isBaby() || Hearings.heldCrook(kin) || Quests.offering(kin)) {
				continue;
			}
			Faction home = Quests.settlement(level, kin);
			if (home == null) {
				continue;
			}
			Quests.offerNow(level, kin, make(kin, home.id(), KIN, "", crook, f, KIN_PAY + KIN_PER * c.notoriety(), KIN_HEARTS));
			crook.setAttached(KIN_ASKED, true);
			return;
		}
	}

	/** Work to free someone who's out of the cells some other way (served, heard and let go, gone) comes off the log. */
	private static void moot(ServerLevel level, ServerPlayer player) {
		for (Quest q : List.copyOf(Quests.log(player))) {
			if (!is(q) || q.counted() || QUIET.equals(kind(q))) {
				continue;
			}
			UUID id = q.objective().other().orElse(null);
			if (id == null || Hearings.crook(level.getServer(), id) != null || level.getEntity(id) instanceof Entity e && Arrests.held(e)) {
				continue;
			}
			Quests.drop(player, q.id());
			player.sendOverlayMessage(Component.translatable("quest.jaymoskingdoms.breakout.moot", q.objective().otherName()).withStyle(ChatFormatting.GRAY));
			Quests.sync(player, true);
		}
	}

	/** A prisoner whose name you cleared thanks you, once you're near them. */
	private static void thanks(ServerLevel level) {
		for (ServerPlayer p : level.getServer().getPlayerList().getPlayers()) {
			if (p.level() != level) {
				continue;
			}
			for (Quest q : List.copyOf(Quests.log(p))) {
				if (!is(q) || !q.counted() || !WRONGED.equals(kind(q))) {
					continue;
				}
				Faction f = Factions.get(level.getServer(), q.giver().faction());
				if (f != null && level.getEntity(q.giver().uuid()) instanceof LivingEntity giver && giver.isAlive() && giver.distanceTo(p) <= THANKS_NEAR
					&& !Hearings.heldCrook(giver)) {
					Quests.handInHit(level, p, giver, f, q);
				}
			}
		}
	}

	// ---- the town board -------------------------------------------------------------------------------------------------

	/** A town board notice's key part for a held crook: {@code jail.<kin|wronged>.<crook uuid>.<crook name>}. */
	static final String NOTICE = "jail.";
	/** The chance a notice going up is a family's plea for someone held, when there's one to make. */
	static final float NOTICE_CHANCE = 0.3F;
	private static final int UUID_LENGTH = 36;

	/**
	 * (Andy's pick b6, "Board work") A notice for the board {@code poster} is pinning in their town: someone in that town
	 * whose kin is held in the cells (and who isn't asking anyone face to face right now) begs for them to be freed, or cries
	 * out that they were wrongly held. Null if there's no one. Kept as {@code town|jail.<kind>.<crook>.<name>|<kin>|<now>}.
	 */
	static @Nullable String notice(ServerLevel level, Villager poster, Set<String> up, long now) {
		Faction town = Quests.settlement(level, poster);
		if (town == null) {
			return null;
		}
		MinecraftServer server = level.getServer();
		for (Map.Entry<String, Hearings.Crook> e : Hearings.crooks(server).entrySet()) {
			String id = e.getKey();
			if (up.stream().anyMatch(k -> k.contains(NOTICE) && k.contains(id))) {
				continue;
			}
			UUID crookId;
			try {
				crookId = UUID.fromString(id);
			} catch (IllegalArgumentException ex) {
				continue;
			}
			if (!(level.getEntity(crookId) instanceof PathfinderMob crook) || !crook.isAlive()) {
				continue;
			}
			for (String[] member : McaCompat.family(crook)) {
				UUID kinId;
				try {
					kinId = UUID.fromString(member[0]);
				} catch (IllegalArgumentException ex) {
					continue;
				}
				if (!(level.getEntity(kinId) instanceof Villager kin) || !kin.isAlive() || kin.isBaby() || Hearings.heldCrook(kin) || Quests.offering(kin)) {
					continue;
				}
				Faction home = Quests.settlement(level, kin);
				if (home == null || home.id() != town.id()) {
					continue;
				}
				String kind = wronged(server, crookId) != null ? WRONGED : KIN;
				String name = crook.getName().getString().replace("|", "");
				return "town|" + NOTICE + kind + "." + id + "." + name + "|" + kinId + "|" + now;
			}
		}
		return null;
	}

	/** Whether {@code part} (a notice key's second part) is a family's plea for someone held. */
	static boolean isNotice(String part) {
		if (!part.startsWith(NOTICE)) {
			return false;
		}
		String rest = part.substring(NOTICE.length());
		int dot = rest.indexOf('.');
		if (dot < 0 || rest.length() < dot + 1 + UUID_LENGTH) {
			return false;
		}
		String kind = rest.substring(0, dot);
		try {
			UUID.fromString(rest.substring(dot + 1, dot + 1 + UUID_LENGTH));
		} catch (IllegalArgumentException ex) {
			return false;
		}
		return KIN.equals(kind) || WRONGED.equals(kind);
	}

	private static String noticeKind(String part) {
		String rest = part.substring(NOTICE.length());
		return rest.substring(0, rest.indexOf('.'));
	}

	private static UUID noticeCrook(String part) {
		String rest = part.substring(NOTICE.length());
		int dot = rest.indexOf('.');
		return UUID.fromString(rest.substring(dot + 1, dot + 1 + UUID_LENGTH));
	}

	private static String noticeName(String part) {
		String rest = part.substring(NOTICE.length());
		int at = rest.indexOf('.') + 1 + UUID_LENGTH + 1;
		return at <= rest.length() ? rest.substring(at) : "";
	}

	/** The notice's title on the board. */
	static Component noticeTitle(String part) {
		return Component.translatable("quest.jaymoskingdoms.breakout.notice." + noticeKind(part) + ".title", noticeName(part));
	}

	/** The notice's words. */
	static Component noticeLore(String part) {
		return Component.translatable("quest.jaymoskingdoms.breakout.notice." + noticeKind(part) + ".text", noticeName(part));
	}

	/**
	 * {@code player} pulls the plea {@code part} off the board, posted by {@code kin} of the town {@code home}: theirs is the
	 * work of getting the prisoner out (or clearing their name), with the kin to see when it's done. False if it stays up
	 * (they've work about that prisoner already).
	 */
	static boolean pulled(ServerLevel level, ServerPlayer player, String part, LivingEntity kin, Faction home) {
		MinecraftServer server = level.getServer();
		UUID id = noticeCrook(part);
		Hearings.Crook c = Hearings.crook(server, id);
		Faction f = c == null ? null : Factions.get(server, c.realm());
		if (c == null || f == null || !(level.getEntity(id) instanceof PathfinderMob crook) || !crook.isAlive()) {
			player.sendOverlayMessage(Component.translatable("quest.jaymoskingdoms.breakout.notice.stale").withStyle(ChatFormatting.GRAY));
			return true;
		}
		if (!about(player, id).isEmpty()) {
			return false;
		}
		Wronged w = wronged(server, id);
		Quest q = w != null && WRONGED.equals(noticeKind(part))
			? make(kin, home.id(), WRONGED, "|" + w.culprit() + "|" + w.name() + "|" + (w.liar() ? "1" : "0"), crook, f, WRONGED_PAY, WRONGED_HEARTS)
			: make(kin, home.id(), KIN, "", crook, f, KIN_PAY + KIN_PER * c.notoriety(), KIN_HEARTS);
		take(player, kin, q);
		if (kin instanceof Mob poster) {
			// (as with a tale's notice: the one who posted it sees you took it and comes to find you)
			PrivateWords.begin(player, poster, PrivateWords.Why.POSTED, null);
		}
		return true;
	}

	// ---- the speakeasy's fixer ----------------------------------------------------------------------------------------

	/** (From {@link Fixers}) {@code player}'s break-out work for {@code fixer}, done, to hand in; or null. */
	static @Nullable Quest readyAt(ServerPlayer player, LivingEntity fixer) {
		for (Quest q : Quests.log(player)) {
			if (is(q) && q.counted() && q.giver().uuid().equals(fixer.getUUID())) {
				return q;
			}
		}
		return null;
	}

	/** (From {@link Fixers}) What the fixer of {@code den}'s speakeasy asks about his men in its cells: get one out, or quiet one. */
	static List<Menus.Choice> fixerChoices(ServerLevel level, ServerPlayer player, Villager fixer, Faction den) {
		List<Menus.Choice> out = new ArrayList<>();
		for (Map.Entry<String, Hearings.Crook> e : Hearings.crooks(level.getServer()).entrySet()) {
			Hearings.Crook c = e.getValue();
			if (out.size() >= FIXER_MOST || c.realm() != den.id() || c.notoriety() < FIXER_FROM) {
				continue;
			}
			UUID id;
			try {
				id = UUID.fromString(e.getKey());
			} catch (IllegalArgumentException ex) {
				continue;
			}
			if (!(level.getEntity(id) instanceof PathfinderMob crook) || !about(player, id).isEmpty()) {
				continue;
			}
			boolean quiet = c.notoriety() >= QUIET_FROM && Math.floorMod(id.hashCode(), 2) == 0;
			int pay = quiet ? QUIET_PAY : BOSS_PAY;
			Quest q = make(fixer, den.id(), quiet ? QUIET : BOSS, "", crook, den, pay, 0);
			out.add(Menus.Choice.of(Component.translatable(quiet ? "speech.jaymoskingdoms.breakout.fixer.quiet" : "speech.jaymoskingdoms.breakout.fixer.boss",
				crook.getDisplayName(), Money.text(den, Money.worth(pay))), sp -> {
				take(sp, fixer, q);
				Speech.tell(level, fixer, sp, Component.translatable("speech.jaymoskingdoms.breakout.fixer.taken." + level.getRandom().nextInt(LINES)), Speech.WHITE);
			}));
		}
		return out;
	}
}

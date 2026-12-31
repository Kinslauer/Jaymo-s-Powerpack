package com.jaymoskingdoms.world.hunters;

import com.jaymoskingdoms.Faction;
import com.jaymoskingdoms.Fx;
import com.jaymoskingdoms.Haggle;
import com.jaymoskingdoms.Liars;
import com.jaymoskingdoms.McaCompat;
import com.jaymoskingdoms.Menus;
import com.jaymoskingdoms.PrivateWords;
import com.jaymoskingdoms.Quest;
import com.jaymoskingdoms.QuestJobs;
import com.jaymoskingdoms.Quests;
import com.jaymoskingdoms.Raids;
import com.jaymoskingdoms.Reputation;
import com.jaymoskingdoms.SaidLines;
import com.jaymoskingdoms.player.skills.Skills;
import com.jaymoskingdoms.Speech;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.Random;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jspecify.annotations.Nullable;

/**
 * "About the hunt" in MCA's talk menu: everything a monster contract ({@link Contracts}) asks of a conversation, said in speech
 * bubbles and short menus, never in chat. Three kinds of talk, by who is spoken to:
 * <ul>
 * <li>any grown villager of the contract's town, while you are still asking around: they tell where, then how far, and a
 * liar ({@link Liars.Kind#LEAD}) points the wrong way;</li>
 * <li>the one who posted the notice, once you have followed the tracks to the lair: name the beast from your bestiary, then
 * hear the fee, which they may underplay ({@link Liars.Kind#FEE}), to take, haggle ({@link Haggle}) or call;</li>
 * <li>the cursed person at the lair (N4): tell them the truth, or say the rite.</li>
 * </ul>
 */
public final class HuntTalk {
	public static final String ANSWER = "jaymoskingdoms_hunt";
	/** What an attempt at the rite costs in silver (a gold ingot without Powers' silver). */
	static final int RITE_SILVER = 1;
	/** How far asking is heard (blocks) and how dear a wrong call on the fee is in hearts. */
	static final double HEARD = 12.0;
	static final int CALLED_HEARTS = 5, CALLED_REPUTATION = 1;

	private HuntTalk() {
	}

	/** Which contract of {@code player}'s {@code who} speaks to, and how. */
	private record Pick(@Nullable Quest q, int mode) {
	}

	private static final int ASKING = 0, POSTER = 1, PERSON = 2, SCHOLAR = 3, WATCH = 4, GUILD = 5, TRAVELLER = 6;
	/** How many lines the expelled alchemist has ({@code hunt.jaymoskingdoms.alchemist.*}). */
	static final int SCHOLAR_LINES = 3;

	private static @Nullable Pick relevant(ServerPlayer player, LivingEntity who) {
		if (!(player.level() instanceof ServerLevel level) || who.level().isClientSide()) {
			return null;
		}
		String personOf = Contracts.personOf(who);
		for (Quest q : Quests.log(player)) {
			if (q.kind() != Quest.CONTRACT || q.counted()) {
				continue;
			}
			Contracts.State s = Contracts.State.of(q);
			if (personOf != null && personOf.equals(q.id()) && s.stage() == Contracts.HUNT) {
				return new Pick(q, PERSON);
			}
			if (q.giver().uuid().equals(who.getUUID()) && (s.stage() == Contracts.NAME || s.stage() == Contracts.FEE)) {
				return new Pick(q, POSTER);
			}
			if (s.stage() == Contracts.ASK && who instanceof Villager v && !v.isBaby() && !told(s, who)) {
				Faction f = Quests.settlement(level, who);
				if (f != null && f.id() == q.giver().faction()) {
					return new Pick(q, ASKING);
				}
			}
		}
		if (who.entityTags().contains(HunterPlaces.ALCHEMIST_TAG)) {
			return new Pick(null, SCHOLAR);
		}
		if (who.entityTags().contains(HunterPlaces.WATCH_TAG)) {
			return new Pick(null, WATCH);
		}
		if (GuildHall.is(who)) {
			return new Pick(null, GUILD);
		}
		if (ChangedHunters.is(who)) {
			return new Pick(null, TRAVELLER);
		}
		return null;
	}

	/** Whether {@code player} has something to say to {@code who} about a hunt (MCA's menu shows the line). */
	public static boolean canAsk(ServerPlayer player, LivingEntity who) {
		return relevant(player, who) != null;
	}

	public static void open(ServerPlayer player, LivingEntity who) {
		Pick p = relevant(player, who);
		if (p == null || !(player.level() instanceof ServerLevel level)) {
			return;
		}
		switch (p.mode()) {
			case ASKING -> ask(level, player, who, p.q());
			case POSTER -> poster(level, player, who, p.q());
			case PERSON -> person(level, player, who, p.q());
			case SCHOLAR -> scholar(level, player, who);
			case WATCH -> watch(level, player, who);
			case GUILD -> GuildHall.talk(level, player, who);
			default -> ChangedHunters.talk(level, player, who);
		}
	}

	// ---- the places of Hunter's Road ---------------------------------------------------------------------------------------

	/** The expelled alchemist: why he was cast out, and where he keeps what he wrote (said in bubbles). */
	private static void scholar(ServerLevel level, ServerPlayer player, LivingEntity who) {
		Speech.tell(level, who, player, Component.translatable("hunt.jaymoskingdoms.alchemist." + level.getRandom().nextInt(SCHOLAR_LINES)), Speech.WHITE);
	}

	/** A watchtower's hunter: pick a kind of monster, and be told what one you have met of it fears. */
	private static void watch(ServerLevel level, ServerPlayer player, LivingEntity who) {
		List<Menus.Choice> choices = new ArrayList<>();
		for (String kind : MonsterKinds.ALL) {
			choices.add(Menus.Choice.of(Component.translatable("hunt.jaymoskingdoms.watch.kind." + kind), p -> {
				boolean told = Bestiary.toldOfKind(p, kind);
				Speech.tell(level, who, p, Component.translatable("hunt.jaymoskingdoms.watch." + (told ? "told" : "none")), told ? Speech.GOLD : Speech.WHITE);
			}));
		}
		Menus.ask(player, who, Component.translatable("hunt.jaymoskingdoms.watch.hello." + level.getRandom().nextInt(3)), choices);
	}

	// ---- asking around ---------------------------------------------------------------------------------------------------

	private static String tag(LivingEntity who) {
		return Integer.toHexString(who.getUUID().hashCode());
	}

	private static boolean told(Contracts.State s, LivingEntity who) {
		return List.of(s.by().split(",")).contains(tag(who));
	}

	/** One of the town tells what they know: first which way, then how far (and, of a person, what the town whispers of them). */
	private static void ask(ServerLevel level, ServerPlayer player, LivingEntity who, Quest q) {
		Contracts.State s = Contracts.State.of(q);
		Faction f = Contracts.town(level, q);
		if (f == null) {
			return;
		}
		boolean lie = Liars.lies(who, Liars.Kind.LEAD);
		BlockPos seat = f.seat(), v = BlockPos.of(s.vpos());
		Component line;
		if (s.asked() == 0) {
			int way = Contracts.way(seat, v);
			line = Component.translatable("contract.jaymoskingdoms.ask.way", Component.translatable("contract.jaymoskingdoms.dir." + (lie ? Math.floorMod(way + 4, 8) : way)),
				Component.translatable("contract.jaymoskingdoms.victim." + s.victim()));
		} else {
			double d = Math.sqrt(Raids.horizontal(seat, v));
			int tens = (int)Math.round((lie ? d * 1.7 : d) / 10.0) * 10;
			line = Component.translatable("contract.jaymoskingdoms.ask.far", tens);
		}
		Speech.tell(level, who, player, line, Speech.WHITE);
		if (lie) {
			Liars.tell(player, who, Liars.Kind.LEAD);
		}
		if (s.person() && s.asked() == 1) {
			// (the town's whisper of the wanderer: what the right truth is, said in passing)
			Speech.tell(level, who, player, Component.translatable("contract.jaymoskingdoms.rumour." + s.curse() + "." + s.truth()), Speech.YELLOW);
		}
		String by = s.by().isEmpty() ? tag(who) : s.by() + "," + tag(who);
		Contracts.State next = s.withAsked(s.asked() + 1, by, s.lead() || lie);
		Quest saved = Contracts.with(q, next);
		if (next.asked() >= Contracts.ASK_NEEDED) {
			BlockPos seatPos = next.lead() ? new BlockPos(seat.getX() * 2 - v.getX(), seat.getY(), seat.getZ() * 2 - v.getZ()) : v;
			saved = Contracts.at(Contracts.with(saved, next.withStage(Contracts.TRAIL)), seatPos);
			level.playSound(null, player.blockPosition(), SoundEvents.BOOK_PAGE_TURN, SoundSource.PLAYERS, 0.8F, 1.0F);
		}
		QuestJobs.save(player, saved);
	}

	// ---- the one who posted it ---------------------------------------------------------------------------------------------

	private static void poster(ServerLevel level, ServerPlayer player, LivingEntity who, Quest q) {
		Contracts.State s = Contracts.State.of(q);
		if (s.stage() == Contracts.NAME) {
			// (the fee's talked in private, at their own table: they lead you home first, if they can)
			if (!(who instanceof net.minecraft.world.entity.Mob mob) || !PrivateWords.begin(player, mob, PrivateWords.Why.ERRAND, p -> nameKind(level, p, who, q))) {
				nameKind(level, player, who, q);
			}
		} else {
			fee(level, player, who, q);
		}
	}

	/** Which kind of thing it was: its own and two others, in an order that doesn't change. */
	private static void nameKind(ServerLevel level, ServerPlayer player, LivingEntity who, Quest q) {
		String kind = Contracts.kindOf(q);
		List<String> others = new ArrayList<>(MonsterKinds.ALL);
		others.remove(kind);
		Random order = new Random(q.id().hashCode());
		Collections.shuffle(others, order);
		List<String> shown = new ArrayList<>(List.of(kind, others.get(0), others.get(1)));
		Collections.shuffle(shown, order);
		List<Menus.Choice> choices = new ArrayList<>();
		for (String k : shown) {
			choices.add(Menus.Choice.of(Component.translatable("contract.jaymoskingdoms.kind." + k), p -> nameMember(level, p, who, q, k)));
		}
		Menus.ask(player, who, Component.translatable("contract.jaymoskingdoms.name.kind"), choices);
	}

	/** Which of that kind: the pages of your bestiary you have met, or none that fit. */
	private static void nameMember(ServerLevel level, ServerPlayer player, LivingEntity who, Quest q, String kind) {
		List<Menus.Choice> choices = new ArrayList<>();
		for (String id : Bestiary.members(kind)) {
			if (Bestiary.met(player, id)) {
				choices.add(Menus.Choice.of(SaidLines.as(memberName(id), Component.translatable("contract.jaymoskingdoms.name.member.said_it", memberName(id))),
					p -> named(level, p, who, q, id)));
			}
		}
		choices.add(Menus.Choice.of(Component.translatable("contract.jaymoskingdoms.name.none"), p -> named(level, p, who, q, "")));
		Menus.ask(player, who, Component.translatable("contract.jaymoskingdoms.name.member"), choices);
	}

	/** A bestiary member's name: its entity's, or the vampire's. */
	private static Component memberName(String id) {
		if (id.equals(Bestiary.VAMPIRE)) {
			return Component.translatable("bestiary.jaymoskingdoms.vampire");
		}
		net.minecraft.resources.Identifier key = net.minecraft.resources.Identifier.tryParse(id);
		return key == null ? Component.literal(id) : net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getOptional(key)
			.map(net.minecraft.world.entity.EntityType::getDescription).orElse(Component.literal(id));
	}

	/** The beast is named: rightly, the fee rises; any other way, it falls. Then the fee is put. */
	private static void named(ServerLevel level, ServerPlayer player, LivingEntity who, Quest q, String id) {
		Quest now = Quests.quest(player, q.id());
		if (now == null || Contracts.State.of(now).stage() != Contracts.NAME) {
			return;
		}
		boolean right = id.equals(Contracts.member(now));
		Contracts.State s = Contracts.State.of(now).withNamed(right ? 1 : 2).withStage(Contracts.FEE);
		Quest next = Contracts.with(now, s);
		long fair = next.reward().milli();
		next = next.withReward(Contracts.scaled(next.reward(), right ? 1.0 + Contracts.NAMED_BONUS : 1.0 - Contracts.WRONG_CUT));
		fair = next.reward().milli();
		// (the poster names the fee, and may name it short)
		boolean lies = Liars.lies(who, Liars.Kind.FEE);
		if (lies) {
			next = next.withReward(Contracts.scaled(next.reward(), 1.0 - Contracts.UNDERPLAY));
			Liars.tell(player, who, Liars.Kind.FEE);
		}
		next = Contracts.with(next, s.withFee(lies ? 2 : 0, fair));
		QuestJobs.save(player, next);
		if (right) {
			Skills.grant(player, Skills.Pillar.SCHOLAR, 2);
		}
		Speech.tell(level, who, player, Component.translatable("contract.jaymoskingdoms.name." + (right ? "right" : "wrong") + "." + level.getRandom().nextInt(3)),
			right ? Speech.GOLD : Speech.WHITE);
		fee(level, player, who, next);
	}

	/** The fee: take it, ask for more, or (having seen the tell) say it is worth more. */
	private static void fee(ServerLevel level, ServerPlayer player, LivingEntity who, Quest q) {
		Quest now = Quests.quest(player, q.id());
		if (now == null || Contracts.State.of(now).stage() != Contracts.FEE) {
			return;
		}
		Contracts.State s = Contracts.State.of(now);
		List<Menus.Choice> choices = new ArrayList<>();
		choices.add(Menus.Choice.of(Component.translatable("contract.jaymoskingdoms.fee.take"), p -> settle(level, p, who, now.id(), false)));
		choices.add(Menus.Choice.of(Component.translatable("contract.jaymoskingdoms.fee.more"), Haggle.may(level, player, who, now, false), p -> {
			Faction f = Contracts.town(level, now);
			if (f != null) {
				Haggle.quest(level, p, who, f, now.id());
			}
			settle(level, p, who, now.id(), false);
		}));
		choices.add(Menus.Choice.of(Component.translatable("contract.jaymoskingdoms.fee.call"), p -> settle(level, p, who, now.id(), true)));
		Component said = Component.translatable("contract.jaymoskingdoms.fee.say", milliWords(now.reward().milli()));
		Menus.ask(player, who, said, choices);
	}

	private static Component milliWords(long milli) {
		return com.jaymoskingdoms.money.Money.text(milli);
	}

	/** The fee is settled, and the hunt is on. A call on a fee that was fair offends; on one that was short, the poster gives way. */
	private static void settle(ServerLevel level, ServerPlayer player, LivingEntity who, String id, boolean call) {
		Quest q = Quests.quest(player, id);
		if (q == null || Contracts.State.of(q).stage() != Contracts.FEE) {
			return;
		}
		Contracts.State s = Contracts.State.of(q);
		Faction f = Contracts.town(level, q);
		Quest next = q;
		if (call) {
			if (s.fee() == 2) {
				next = q.withReward(Contracts.scaled(q.reward(), 1.0 / (1.0 - Contracts.UNDERPLAY)));
				Speech.tell(level, who, player, Component.translatable("contract.jaymoskingdoms.fee.caught." + level.getRandom().nextInt(3)), Speech.WHITE);
				Skills.grant(player, Skills.Pillar.SCHOLAR, 2);
			} else {
				McaCompat.hearts(who, player, -CALLED_HEARTS);
				if (f != null) {
					Reputation.change(player, f, -CALLED_REPUTATION);
				}
				Speech.tell(level, who, player, Component.translatable("contract.jaymoskingdoms.fee.offence." + level.getRandom().nextInt(3)), Speech.RED);
			}
		}
		Quest after = Quests.quest(player, id);
		if (after != null && !call) {
			next = after;
		}
		BlockPos lair = BlockPos.of(s.lpos());
		next = Contracts.at(Contracts.with(next, Contracts.State.of(next).withStage(Contracts.HUNT).withFee(1, s.fair())), lair);
		QuestJobs.save(player, next);
		level.playSound(null, player.blockPosition(), SoundEvents.VILLAGER_YES, SoundSource.NEUTRAL, 0.8F, 1.0F);
	}

	// ---- the cursed person ---------------------------------------------------------------------------------------------------

	/** The truth, or the rite, said to the one who carries the curse. */
	private static void person(ServerLevel level, ServerPlayer player, LivingEntity who, Quest q) {
		Contracts.State s = Contracts.State.of(q);
		if (s.path().equals("lifted") || s.tries() >= Contracts.TRUTH_TRIES) {
			Speech.tell(level, who, player, Component.translatable("contract.jaymoskingdoms.person.shut." + level.getRandom().nextInt(3)), Speech.RED);
			return;
		}
		List<Menus.Choice> choices = new ArrayList<>();
		for (int i = 0; i < 3; i++) {
			int idx = i;
			choices.add(Menus.Choice.of(Component.translatable("contract.jaymoskingdoms.truth." + s.curse() + "." + i), p -> truth(level, p, who, q.id(), idx)));
		}
		choices.add(Menus.Choice.of(Component.translatable("contract.jaymoskingdoms.rite.say", Contracts.RITE_CANDLES), riteReady(player), p -> rite(level, p, who, q.id())));
		Menus.ask(player, who, Component.translatable("contract.jaymoskingdoms.person.ask." + s.curse()), choices);
	}

	private static void truth(ServerLevel level, ServerPlayer player, LivingEntity who, String id, int idx) {
		Quest q = Quests.quest(player, id);
		if (q == null || q.counted()) {
			return;
		}
		Contracts.State s = Contracts.State.of(q);
		if (idx == s.truth()) {
			Contracts.lift(level, player, q, s, who, "truth");
			return;
		}
		QuestJobs.save(player, Contracts.with(q, s.withTries(s.tries() + 1)));
		McaCompat.hearts(who, player, -CALLED_HEARTS);
		Speech.tell(level, who, player, Component.translatable("contract.jaymoskingdoms.truth.wrong." + level.getRandom().nextInt(3)), Speech.RED);
		level.playSound(null, who.blockPosition(), SoundEvents.VILLAGER_NO, SoundSource.NEUTRAL, 1.0F, 0.8F);
	}

	private static int candles(ServerPlayer player) {
		int n = 0;
		for (ItemStack stack : player.getInventory()) {
			if (stack.is(ItemTags.CANDLES)) {
				n += stack.getCount();
			}
		}
		return n;
	}

	private static boolean silver(ItemStack stack) {
		return stack.is(Items.GOLD_INGOT) || stack.getItem() == HunterLink.silver("silver_ingot", 1).getItem() && !stack.isEmpty();
	}

	private static boolean riteReady(ServerPlayer player) {
		if (candles(player) < Contracts.RITE_CANDLES) {
			return false;
		}
		for (ItemStack stack : player.getInventory()) {
			if (silver(stack)) {
				return true;
			}
		}
		return false;
	}

	/** The rite: candles lit round them and silver given up. */
	private static void rite(ServerLevel level, ServerPlayer player, LivingEntity who, String id) {
		Quest q = Quests.quest(player, id);
		if (q == null || q.counted() || !riteReady(player)) {
			return;
		}
		int need = Contracts.RITE_CANDLES;
		for (ItemStack stack : player.getInventory()) {
			if (need > 0 && stack.is(ItemTags.CANDLES)) {
				int n = Math.min(need, stack.getCount());
				stack.shrink(n);
				need -= n;
			}
		}
		for (ItemStack stack : player.getInventory()) {
			if (silver(stack)) {
				stack.shrink(RITE_SILVER);
				break;
			}
		}
		Fx.sigil(level, who.position(), 2.5F, 0xFFE9A8, 60);
		Contracts.lift(level, player, q, Contracts.State.of(q), who, "rite");
	}
}

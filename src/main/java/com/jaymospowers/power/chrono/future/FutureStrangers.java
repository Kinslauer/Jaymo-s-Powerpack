package com.jaymospowers.power.chrono.future;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.armory.TaczGuns;
import com.jaymospowers.power.zfighter.ZFighterNpcs;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jspecify.annotations.Nullable;

/**
 * A stranger out of their time, as the rooftop crews see one (Andy, 2026-12-18: "the npcs are confused as to why you dont
 * know anything until you tell them you're from the past. They all expect you to know"; his picks on the future tags and
 * talk page, t rows).
 * <ul>
 * <li><b>Questions</b> ({@link #QUESTIONS}): what the place is, what happened to the city, where the dead come from, who
 * the ones in white plate are, what the machines are, who the other crews are, what year it is. Anyone from the city
 * could answer them, so until you tell a camp you're from the past, its people only give a puzzled answer
 * ({@code ask.<q>.puzzled}) and nothing more. Once it knows, the trusted answer properly ({@code ask.<q>.real}; the place,
 * with the old {@code place} lines), and those who don't trust you yet answer short and guarded ({@code ask.<q>.guarded}).
 * Trade and work still wait for trust ({@link FutureSurvivors#talk}).</li>
 * <li><b>Telling them</b>: "I'm not from here" is there from the first talk. After two puzzled answers from one person
 * ({@link #PUZZLED}) they ask where you even came from: "The past" tells them, "Around." dodges and leaves them puzzled.</li>
 * <li><b>How they take it</b>, by crew ({@code told.<crew>}): the militia doubt it but stay practical, the raiders laugh
 * and wonder what old stashes you know of, the holdouts are stunned and curious. All of them believe you; trust doesn't
 * change.</li>
 * <li><b>Who knows</b> ({@link #TOLD}, on the player): everyone at the camp you told, since they talk; other camps still
 * expect you to know.</li>
 * <li><b>Once they know</b>, about half of them ({@link #curious}) ask what the world was like before, and remember what
 * you told them ({@link #HEARD}).</li>
 * <li><b>Before they know</b>, now and then ({@link #KIT_CHANCE}) they say how odd your old-world kit looks (plate, a
 * blade, a bow, a flintlock), without guessing why.</li>
 * </ul>
 * The Omen pilots ({@link FutureOmenPilots}) and the Maw's holdouts ({@link MawHoldouts}), who already know you're out of
 * place, stay as they were; so do the troopers, who only bark.
 */
public final class FutureStrangers {
	/** On a player: the camps that know they're from the past, as {@code r<camp key>} or, off a roof, {@code p<crew>,<x>,<z>}. */
	public static final AttachmentType<List<String>> TOLD = AttachmentRegistry.create(JaymosPowers.id("future_told"),
		builder -> builder.persistent(Codec.STRING.listOf()).copyOnDeath());
	/** On a survivor: how many puzzled answers they've given a stranger since they last asked where they came from. */
	public static final AttachmentType<Integer> PUZZLED = AttachmentRegistry.create(JaymosPowers.id("future_puzzled"),
		builder -> builder.persistent(Codec.INT));
	/** On a survivor: they've heard what the world was like before. */
	public static final AttachmentType<Boolean> HEARD = AttachmentRegistry.create(JaymosPowers.id("future_heard_before"),
		builder -> builder.persistent(Codec.BOOL));

	/** What can be asked, in the order the questions are listed ({@code place} is also on the talk's first page). */
	static final List<String> QUESTIONS = List.of("city", "dead", "white", "machines", "crews", "year");
	/** Puzzled answers from one person before they ask where you came from. */
	static final int ASK_WHERE_AFTER = 2;
	/** Wordings of each new line. */
	static final int LINES = 2, TOLD_LINES = 3;
	/** How often, before they know, a greeting is a remark on your old-world kit; and after they've heard, a memory of it. */
	static final float KIT_CHANCE = 0.35F, REMEMBER_CHANCE = 0.3F;
	/** How near (blocks) a camp off the roofs counts as the same camp. */
	static final double SAME_CAMP = 48.0;

	private static final String KEY = "talk.jaymospowers.future_stranger.";

	private FutureStrangers() {
	}

	// ---------------------------------------------------------------- who

	/** The crew whose talk this is, or null for those who stay as they were (troopers, pilots, the Maw's holdouts). */
	static FutureCrews.@Nullable Crew crew(ServerLevel level, LivingEntity survivor) {
		if (MawHoldouts.in(level) || FutureOmenPilots.pilot(survivor)) {
			return null;
		}
		FutureCrews.Crew crew = FutureCrews.of(survivor);
		return crew != null && crew.people() ? crew : null;
	}

	/** The lang voice of {@code crew}: the holdouts speak as the old survivors. */
	private static String voice(FutureCrews.Crew crew) {
		return crew == FutureCrews.Crew.HOLDOUT ? "survivor" : crew.id;
	}

	/** {@code survivor}'s camp, as kept in {@link #TOLD}. */
	private static String campOf(LivingEntity survivor, FutureCrews.Crew crew) {
		BlockPos pos = survivor.blockPosition();
		FutureRoofs.Roof roof = FutureRoofs.at(pos);
		Long key = roof == null ? null : FutureRoofs.keyOf(roof.fire());
		return key != null ? "r" + key : "p" + crew.id + "," + pos.getX() + "," + pos.getZ();
	}

	/** {@code survivor}'s camp knows {@code player} is from the past. */
	static boolean knows(Player player, LivingEntity survivor, FutureCrews.Crew crew) {
		List<String> told = player.getAttachedOrElse(TOLD, List.of());
		if (told.isEmpty()) {
			return false;
		}
		String camp = campOf(survivor, crew);
		if (told.contains(camp)) {
			return true;
		}
		if (camp.startsWith("r")) {
			return false;
		}
		// (a camp off the roofs: anyone of the same crew told near here)
		String prefix = "p" + crew.id + ",";
		for (String t : told) {
			if (t.startsWith(prefix)) {
				String[] xz = t.substring(prefix.length()).split(",");
				try {
					double dx = Integer.parseInt(xz[0]) - survivor.getX(), dz = Integer.parseInt(xz[1]) - survivor.getZ();
					if (dx * dx + dz * dz <= SAME_CAMP * SAME_CAMP) {
						return true;
					}
				} catch (RuntimeException ignored) {
					// (a bad entry: skip it)
				}
			}
		}
		return false;
	}

	/** Half of them want to hear about before, by who they are (the same each time). */
	static boolean curious(LivingEntity survivor) {
		return (survivor.getUUID().getLeastSignificantBits() & 1L) == 0L;
	}

	/** {@code player} carries something nobody here has used in an age: plate or mail, a blade, a bow, a flintlock. */
	static boolean oldKit(Player player) {
		ItemStack held = player.getMainHandItem();
		if (!held.isEmpty() && (held.is(ItemTags.SWORDS) || held.getItem() instanceof BowItem || held.getItem() instanceof CrossbowItem
			|| !TaczGuns.flintlockName(held).isEmpty())) {
			return true;
		}
		ItemStack chest = player.getItemBySlot(EquipmentSlot.CHEST);
		if (chest.isEmpty() || chest.is(Items.ELYTRA)) {
			return false;
		}
		String ns = BuiltInRegistries.ITEM.getKey(chest.getItem()).getNamespace();
		return "minecraft".equals(ns) || "jaymoskingdoms".equals(ns);
	}

	// ---------------------------------------------------------------- talk

	/** What a crew's person greets {@code player} with: a question about before, a memory of it, a word on old kit, or {@code greet}. */
	static Component greeting(ServerLevel level, ServerPlayer player, LivingEntity survivor, FutureCrews.Crew crew, Component greet) {
		boolean knows = knows(player, survivor, crew);
		if (knows && curious(survivor)) {
			if (!survivor.getAttachedOrElse(HEARD, false)) {
				return line(level, crew, "before.ask", LINES);
			}
			if (level.getRandom().nextFloat() < REMEMBER_CHANCE) {
				return line(level, crew, "before.remember", LINES);
			}
		}
		if (!knows && oldKit(player) && level.getRandom().nextFloat() < KIT_CHANCE) {
			return line(level, crew, "kit", TOLD_LINES);
		}
		return greet;
	}

	/** The options this adds to a crew's talk: about before (if they'd like to hear), the questions, telling them. */
	static void options(ServerLevel level, ServerPlayer player, LivingEntity survivor, FutureCrews.Crew crew, boolean trusted, List<ZFighterNpcs.Option> options) {
		boolean knows = knows(player, survivor, crew);
		if (knows && curious(survivor) && !survivor.getAttachedOrElse(HEARD, false)) {
			options.add(0, ZFighterNpcs.Option.of(KEY + "option.before", true, () -> before(level, player, survivor, crew, trusted)));
		}
		options.add(ZFighterNpcs.Option.of(KEY + "option.questions", true, () -> questions(level, player, survivor, crew, trusted,
			line(level, crew, "questions", LINES))));
		if (!knows) {
			options.add(ZFighterNpcs.Option.of(KEY + "option.tell", true, () -> tell(level, player, survivor, crew, trusted)));
		}
	}

	/** The list of questions, with {@code words} from them over it. */
	static void questions(ServerLevel level, ServerPlayer player, LivingEntity survivor, FutureCrews.Crew crew, boolean trusted, Component words) {
		List<ZFighterNpcs.Option> options = new ArrayList<>();
		for (String q : QUESTIONS) {
			options.add(ZFighterNpcs.Option.of(KEY + "q." + q, true, () -> answer(level, player, survivor, crew, trusted, q)));
		}
		if (!knows(player, survivor, crew)) {
			options.add(ZFighterNpcs.Option.of(KEY + "option.tell", true, () -> tell(level, player, survivor, crew, trusted)));
		}
		options.add(ZFighterNpcs.Option.of(KEY + "option.back", true, () -> FutureSurvivors.talk(player, survivor)));
		ZFighterNpcs.ask(player, survivor, words, options);
	}

	/**
	 * Their answer to question {@code q} ({@code place} or one of {@link #QUESTIONS}): puzzled if their camp doesn't know
	 * (and, at the second puzzled answer, where did you even come from?), else a real answer, guarded if they don't trust you.
	 */
	static void answer(ServerLevel level, ServerPlayer player, LivingEntity survivor, FutureCrews.Crew crew, boolean trusted, String q) {
		if (!survivor.isAlive() || survivor.distanceTo(player) > 8.0F) {
			return;
		}
		if (knows(player, survivor, crew)) {
			Component words = !trusted ? line(level, crew, "ask." + q + ".guarded", LINES)
				: "place".equals(q) ? FutureSurvivors.line(level, survivor, "place") : line(level, crew, "ask." + q + ".real", LINES);
			questions(level, player, survivor, crew, trusted, words);
			return;
		}
		int puzzled = survivor.getAttachedOrElse(PUZZLED, 0) + 1;
		Component puzzledWords = line(level, crew, "ask." + q + ".puzzled", LINES);
		if (puzzled < ASK_WHERE_AFTER) {
			survivor.setAttached(PUZZLED, puzzled);
			questions(level, player, survivor, crew, trusted, puzzledWords);
			return;
		}
		survivor.removeAttached(PUZZLED);
		MutableComponent words = Component.empty().append(puzzledWords).append(" ").append(line(level, crew, "where", LINES));
		ZFighterNpcs.ask(player, survivor, words, List.of(
			ZFighterNpcs.Option.of(KEY + "option.past", true, () -> tell(level, player, survivor, crew, trusted)),
			ZFighterNpcs.Option.of(KEY + "option.dodge", true, () -> questions(level, player, survivor, crew, trusted,
				line(level, crew, "dodged", LINES)))));
	}

	/** {@code player} tells them they're from the past: the camp knows from now on; their crew's reaction. */
	static void tell(ServerLevel level, ServerPlayer player, LivingEntity survivor, FutureCrews.Crew crew, boolean trusted) {
		if (!survivor.isAlive() || survivor.distanceTo(player) > 8.0F) {
			return;
		}
		if (!knows(player, survivor, crew)) {
			List<String> told = new ArrayList<>(player.getAttachedOrElse(TOLD, List.of()));
			told.add(campOf(survivor, crew));
			player.setAttached(TOLD, told);
		}
		survivor.removeAttached(PUZZLED);
		List<ZFighterNpcs.Option> options = new ArrayList<>();
		if (curious(survivor) && !survivor.getAttachedOrElse(HEARD, false)) {
			options.add(ZFighterNpcs.Option.of(KEY + "option.before", true, () -> before(level, player, survivor, crew, trusted)));
		}
		options.add(ZFighterNpcs.Option.of(KEY + "option.questions", true, () -> questions(level, player, survivor, crew, trusted,
			line(level, crew, "questions.known", LINES))));
		options.add(ZFighterNpcs.Option.of(KEY + "option.back", true, () -> FutureSurvivors.talk(player, survivor)));
		ZFighterNpcs.ask(player, survivor, line(level, crew, "told", TOLD_LINES), options);
	}

	/** {@code player} tells them what the world was like before; they keep it. */
	static void before(ServerLevel level, ServerPlayer player, LivingEntity survivor, FutureCrews.Crew crew, boolean trusted) {
		if (!survivor.isAlive() || survivor.distanceTo(player) > 8.0F) {
			return;
		}
		survivor.setAttached(HEARD, true);
		questions(level, player, survivor, crew, trusted, line(level, crew, "before.heard", LINES));
	}

	/** One of {@code count} wordings of {@code key} in {@code crew}'s voice. */
	private static Component line(ServerLevel level, FutureCrews.Crew crew, String key, int count) {
		return Component.translatable(KEY + voice(crew) + "." + key + "." + (1 + level.getRandom().nextInt(count)));
	}
}

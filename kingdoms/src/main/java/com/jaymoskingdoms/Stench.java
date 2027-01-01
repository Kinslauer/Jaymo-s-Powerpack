package com.jaymoskingdoms;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.npc.Npc;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.monster.illager.AbstractIllager;

/**
 * Being smelt (Andy's TFC Hardrock picks: "if you stink you'll be caught, especially among non humans with better noses.
 * Villagers will comment on this"). How bad a player smells is Jaymo's Powers' ({@code core/wet/Smell}, 0 to 100,
 * through {@link PowersCompat#smell}). In {@link Senses#factor} a mob notices a smelly player from further off: a keen
 * nose ({@link #KEEN}: beasts, monsters, goblins and orcs, vampires and werewolves) up to twice as far, a person's
 * ({@link #DULL}) a little. And villagers who catch a whiff say so ({@link #tick}).
 * <p>
 * Andy, on blood that lingers: "EVERYONE will comment on it". Blood a player wears (Powers' {@code Bloodied.noticed}:
 * their own coat, or bloodied armour or weapons) is remarked on before any smell, by everyone who sees it, one after
 * another, each once a while ({@link #BLOOD_COOLDOWN}): fresh blood alarms people, dried blood is
 * frowned at, rotten blood disgusts them. Goblins and orcs have their own lines.
 * <p>
 * Andy: "MCA should take note of their cleanliness and so will others". Dirt a player wears where people can see it
 * (Powers' {@code ArmourGrime.noticed}: on their armour or their own clothes) is remarked on the same way, after blood
 * and before smell: dust gets a word, mud a frown, a filthy, caked player a recoil; goblins and orcs approve. And the MCA
 * folk warm to a muddy or filthy player slower ({@link #hearts}): a share of the hearts a chat, joke, story or flirt wins is lost.
 * Keeping clean costs nothing and is never punished; only the dirt is.
 * <p>
 * Andy's Kingdom Come pick w3: looking filthy or bloodied, folk greet you colder ({@link #unkempt}, {@code Hails}' greeting:
 * a cool word, and the greeting doesn't ease them) and traders charge more ({@link #prices}).
 */
public final class Stench {
	/** How much further a keen nose and a person's notice you at the worst smell. */
	static final double KEEN = 1.0, DULL = 0.25;
	/** Smell below this goes unnoticed; above {@link #REMARK} villagers say so. */
	static final float FAINT = 15.0F, REMARK = 45.0F;
	/** How near a villager must be to remark, how often it's checked (ticks), the chance, and the wait before another. */
	static final double REMARK_RANGE = 5.0;
	static final int REMARK_TICKS = 100, REMARK_COOLDOWN = 2400, REMARK_LINES = 6, GREEN_LINES = 3;
	static final float REMARK_CHANCE = 0.25F;
	/**
	 * Blood on a player: everyone in sight remarks, one a check (the nearest who hasn't yet), and each says it again only
	 * after {@link #BLOOD_COOLDOWN} ticks. Lines per stage below.
	 */
	static final int BLOOD_COOLDOWN = 6000, SAID_BLOOD_MAX = 2000;
	static final String[] BLOOD_STAGES = {"fresh", "dried", "rotten"};
	static final int BLOOD_LINES = 6, GREEN_BLOOD_LINES = 3;
	/** Dirt on a player: remarked on like blood (each person once in this many ticks), lines per stage. */
	static final int DIRT_COOLDOWN = 9600;
	static final String[] DIRT_STAGES = {"dusty", "muddy", "filthy"};
	static final int DIRT_LINES = 5, GREEN_DIRT_LINES = 3;
	/**
	 * (Andy's Kingdom Come pick w3: "folk greet you colder and price higher when you look filthy or bloodied") What a trader
	 * adds to every price for a muddy, a filthy or stinking, and a bloodied player (people, not goblins or orcs), at most
	 * {@link #PRICE_MOST} in all.
	 */
	static final float MUDDY_PRICE = 0.08F, FILTHY_PRICE = 0.15F, BLOODIED_PRICE = 0.15F, PRICE_MOST = 0.25F;
	/** The share of hearts won that a muddy, and a filthy, player loses (people, not goblins or orcs). */
	static final float MUDDY_HEARTS = 0.25F, FILTHY_HEARTS = 0.5F;

	private static final Map<UUID, Long> LAST_REMARK = new HashMap<>();
	/** When each person last remarked on each player's blood (key: speaker|player). */
	private static final Map<String, Long> SAID_BLOOD = new HashMap<>();
	/** And on their dirt. */
	private static final Map<String, Long> SAID_DIRT = new HashMap<>();
	/**
	 * (Andy's passing lines: "a second one, if you still haven't washed") When each person first spoke of the state a player is
	 * in now (key: speaker|player), and when each player was last seen clean. A day of it, and they only ask if it's still so.
	 */
	private static final Map<String, Long> FIRST_SAID = new HashMap<>();
	private static final Map<UUID, Long> LAST_CLEAN = new HashMap<>();
	static final long STILL_AFTER = 24000L;

	private Stench() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(Stench::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			LAST_REMARK.clear();
			SAID_BLOOD.clear();
			SAID_DIRT.clear();
			FIRST_SAID.clear();
			LAST_CLEAN.clear();
		});
	}

	/** People: villagers and illagers (not goblins or orcs). Everyone else has a keener nose. */
	static boolean dullNose(Mob mob) {
		Heritage.Kind kind = VillagerHeritage.of(mob);
		if (kind == Heritage.Kind.GOBLIN || kind == Heritage.Kind.ORC) {
			return false;
		}
		return mob instanceof Npc || mob instanceof AbstractIllager;
	}

	/** How much further {@code looker} notices {@code player} for their smell (1: not at all). */
	public static double factor(ServerPlayer player, Mob looker) {
		float smell = PowersCompat.smell(player);
		if (smell < FAINT) {
			return 1.0;
		}
		return 1.0 + (smell - FAINT) / (100.0F - FAINT) * (dullNose(looker) ? DULL : KEEN);
	}

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % REMARK_TICKS != 0) {
			return;
		}
		long now = server.overworld().getGameTime();
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			long since = now - LAST_REMARK.getOrDefault(player.getUUID(), Long.MIN_VALUE / 2);
			if (player.isSpectator() || player.isInvisible()) {
				continue;
			}
			PassingLines.look(player, now);
			int blood = PowersCompat.bloodSeen(player);
			if (blood >= 0) {
				// everyone who sees it says so, one at a time (a check apart), each once a while
				if (remarkBlood(player, Math.min(blood, BLOOD_STAGES.length - 1), now)) {
					LAST_REMARK.put(player.getUUID(), now);
				}
				continue;
			}
			int dirt = PowersCompat.grimeSeen(player);
			if (dirt < 0 && PowersCompat.smell(player) < REMARK) {
				LAST_CLEAN.put(player.getUUID(), now);
			}
			if (dirt >= 0 && remark(player, SAID_DIRT, DIRT_COOLDOWN, "speech.jaymoskingdoms.dirt." + DIRT_STAGES[Math.min(dirt, DIRT_STAGES.length - 1)],
				DIRT_LINES, GREEN_DIRT_LINES, now)) {
				LAST_REMARK.put(player.getUUID(), now);
				continue;
			}
			if (since < REMARK_COOLDOWN || PowersCompat.smell(player) < REMARK || player.getRandom().nextFloat() >= REMARK_CHANCE) {
				continue;
			}
			ServerLevel level = player.level();
			List<Villager> near = level.getEntitiesOfClass(Villager.class, player.getBoundingBox().inflate(REMARK_RANGE),
				v -> v.isAlive() && !v.isBaby() && !v.isSleeping() && v.hasLineOfSight(player) && calm(v, player) && !TalkThreads.holdsRemarks(v, player));
			if (near.isEmpty()) {
				continue;
			}
			Villager speaker = near.get(player.getRandom().nextInt(near.size()));
			// (one thing at a time: a remark waits on the last one's answer, Mentions)
			if (!Mentions.may(level, speaker, player)) {
				continue;
			}
			Heritage.Kind kind = VillagerHeritage.of(speaker);
			boolean green = kind == Heritage.Kind.GOBLIN || kind == Heritage.Kind.ORC;
			String key = green ? "speech.jaymoskingdoms.stench.green." + player.getRandom().nextInt(GREEN_LINES)
				: "speech.jaymoskingdoms.stench." + player.getRandom().nextInt(REMARK_LINES);
			// (Andy's passing lines) a smell that comes from what you were just at is named for it
			Component work = green ? null : PassingLines.workSmell(player, player.getRandom());
			Component words = still(speaker, player, work != null && !Mentions.again(player, work) ? work : Component.translatable(key), now);
			if (Mentions.again(player, words)) {
				continue;
			}
			noticed(speaker, player, now);
			Speech.sayTo(level, speaker, player, words, Speech.WHITE);
			Mentions.made(level, speaker, player, words);
			LastWords.slighted(speaker, player);
			LAST_REMARK.put(player.getUUID(), now);
		}
	}

	/**
	 * Someone who can see {@code player} and hasn't yet said so remarks on the blood on them ({@code stage}: 0 fresh, 1
	 * dried, 2 rotten): the nearest of them, so over a few checks everyone in sight has had their say.
	 */
	private static boolean remarkBlood(ServerPlayer player, int stage, long now) {
		return remark(player, SAID_BLOOD, BLOOD_COOLDOWN, "speech.jaymoskingdoms.blood." + BLOOD_STAGES[stage], BLOOD_LINES, GREEN_BLOOD_LINES, now);
	}

	/**
	 * The nearest person who can see {@code player} and hasn't said so within {@code cooldown} ticks ({@code said}) says one
	 * of the lines {@code prefix}.0.. ({@code lines} of them; goblins and orcs {@code prefix}.green.0.., {@code green} of
	 * them). False if nobody did.
	 */
	static boolean remark(ServerPlayer player, Map<String, Long> said, int cooldown, String prefix, int lines, int green, long now) {
		ServerLevel level = player.level();
		UUID who = player.getUUID();
		if (Conversations.busy(player)) {
			// (in a talk: a remark now lands in its box as the reply to whatever was asked; it waits till the talk's over)
			return false;
		}
		List<Mob> near = level.getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(REMARK_RANGE),
			m -> (m instanceof Villager || m instanceof Npc) && m.isAlive() && !m.isBaby() && !m.isSleeping() && m.hasLineOfSight(player)
				&& !Conversations.busy(m) && !TalkThreads.holdsRemarks(m, player)
				&& calm(m, player) && now - said.getOrDefault(pair(m.getUUID(), who), Long.MIN_VALUE / 2) >= cooldown);
		if (near.isEmpty()) {
			return false;
		}
		Mob speaker = near.stream().min(java.util.Comparator.comparingDouble(m -> m.distanceToSqr(player))).orElseThrow();
		String key = prefix + (green(speaker) ? ".green." + player.getRandom().nextInt(green) : "." + player.getRandom().nextInt(lines));
		Component words = said == SAID_DIRT ? still(speaker, player, Component.translatable(key), now) : Component.translatable(key);
		// (Andy's story picks: one limit for every remark together, and never the same words twice in a day)
		if (!Mentions.may(level, speaker, player) || Mentions.again(player, words)) {
			return false;
		}
		said.put(pair(speaker.getUUID(), who), now);
		if (said == SAID_DIRT) {
			noticed(speaker, player, now);
		}
		if (said.size() > SAID_BLOOD_MAX) {
			said.values().removeIf(at -> now - at >= cooldown);
		}
		Speech.sayTo(level, speaker, player, words, Speech.WHITE);
		Mentions.made(level, speaker, player, words);
		LastWords.slighted(speaker, player);
		return true;
	}

	/** {@code speaker} has spoken of the state {@code player} is in: when they first did, since the last wash. */
	private static void noticed(Mob speaker, ServerPlayer player, long now) {
		String pair = pair(speaker.getUUID(), player.getUUID());
		Long first = FIRST_SAID.get(pair);
		if (first == null || first < LAST_CLEAN.getOrDefault(player.getUUID(), Long.MIN_VALUE)) {
			FIRST_SAID.put(pair, now);
		}
		if (FIRST_SAID.size() > SAID_BLOOD_MAX) {
			FIRST_SAID.values().removeIf(at -> now - at >= 7L * STILL_AFTER);
		}
	}

	/** "Still?", from someone who spoke of it a day ago or more and hasn't seen {@code player} clean since; else {@code words}. */
	static Component still(Mob speaker, ServerPlayer player, Component words, long now) {
		Long first = green(speaker) ? null : FIRST_SAID.get(pair(speaker.getUUID(), player.getUUID()));
		if (first == null || now - first < STILL_AFTER || first < LAST_CLEAN.getOrDefault(player.getUUID(), Long.MIN_VALUE)) {
			return words;
		}
		Component still = Component.translatable("speech.jaymoskingdoms.stench.still");
		return Mentions.again(player, still) ? words : still;
	}

	/**
	 * (Andy's pick w3) How {@code mob} sees {@code player} as they're greeted: "bloodied", "filthy" (caked dirt, or a stink
	 * past {@link #REMARK}), or null for neither. Goblins and orcs don't mind either.
	 */
	static @Nullable String unkempt(Mob mob, ServerPlayer player) {
		if (green(mob)) {
			return null;
		}
		if (PowersCompat.bloodSeen(player) >= 0) {
			return "bloodied";
		}
		return PowersCompat.grimeSeen(player) >= 2 || PowersCompat.smell(player) >= REMARK ? "filthy" : null;
	}

	/** (VillagerPriceMixin, Andy's pick w3) A trader charges a muddy, filthy, stinking or bloodied player more. */
	public static void prices(Villager villager, Player player) {
		if (!(villager.level() instanceof ServerLevel) || !(player instanceof ServerPlayer p) || green(villager)) {
			return;
		}
		int dirt = PowersCompat.grimeSeen(p);
		float up = dirt >= 2 || PowersCompat.smell(p) >= REMARK ? FILTHY_PRICE : dirt == 1 ? MUDDY_PRICE : 0.0F;
		if (PowersCompat.bloodSeen(p) >= 0) {
			up += BLOODIED_PRICE;
		}
		up = Math.min(PRICE_MOST, up);
		if (up <= 0.0F) {
			return;
		}
		for (net.minecraft.world.item.trading.MerchantOffer offer : villager.getOffers()) {
			int cost = offer.getBaseCostA().getCount();
			offer.addToSpecialPriceDiff(Math.max(1, Math.round(cost * up)));
		}
	}

	private static boolean green(Mob mob) {
		Heritage.Kind kind = VillagerHeritage.of(mob);
		return kind == Heritage.Kind.GOBLIN || kind == Heritage.Kind.ORC;
	}

	/**
	 * Of {@code gained} hearts, how many {@code villager} takes back for the dirt they see on {@code player}: a share when
	 * they're muddy ({@link #MUDDY_HEARTS}) or filthy ({@link #FILTHY_HEARTS}); none for dust, and none from goblins or orcs.
	 */
	public static int hearts(Mob villager, ServerPlayer player, int gained) {
		if (gained <= 0 || green(villager)) {
			return 0;
		}
		int dirt = PowersCompat.grimeSeen(player);
		float share = dirt >= 2 ? FILTHY_HEARTS : dirt == 1 ? MUDDY_HEARTS : 0.0F;
		return share <= 0.0F ? 0 : Math.max(1, Math.round(gained * share));
	}

	/**
	 * Whether {@code m} is in a state to remark on {@code player}'s blood or smell: not fighting them, not down, and not one
	 * of a camp's raiders or another outlaw (Andy, 2026-11-14: a raider who had just put him down asked "Gods, you're covered
	 * in blood. What happened?").
	 */
	private static boolean calm(Mob m, ServerPlayer player) {
		// (Andy, 2026-12-01: "Get away! I'll lose my supper" with the village burning) and nobody minds a smell with danger about
		return m.getTarget() != player && !Downed.isDowned(m) && !Outlaws.is(m) && !Emergencies.in(m);
	}

	private static String pair(UUID speaker, UUID player) {
		return speaker + "|" + player;
	}
}

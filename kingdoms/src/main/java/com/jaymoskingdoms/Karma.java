package com.jaymoskingdoms;

import com.jaymoskingdoms.night.undead.Reaper;
import com.jaymoskingdoms.night.vampires.DhampirStruggle;
import com.jaymoskingdoms.player.faith.Patron;
import com.jaymoskingdoms.player.faith.Patrons;
import com.jaymoskingdoms.spirits.Grue;
import com.jaymoskingdoms.spirits.SpiritState;
import com.jaymoskingdoms.spirits.Spirits;
import com.mojang.brigadier.arguments.FloatArgumentType;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;

/**
 * Karma: the hidden meter under everything a player does. Andy (2026-12-02): "Mana spirits should be tied to an invisible
 * karma meter, like in red dead redemption. Your actions should now have consequences and this should all tie into the
 * patrons as well. Actions like wanton murder and unjust killings will weight you toward manifesting the reaper spirit or
 * infusing death with your valor if you have no attunement. Evil actions such as lying cheating stealing and overall chaos,
 * will manifest the grue". No bar and no number shows it, and nothing
 * is said in chat. (Andy, 2026-12-27) A deed that really weighs gets a few words on the screen, kind or cruel, never how much
 * or which dark it was ({@link DeedWords}), and the replies that would are tinted before you pick them ({@link Weighs}).
 * The rest players learn from what answers them.
 *
 * <p>Three weights are kept (each 0 to {@link #MOST}), because the two kinds of darkness call different things:
 * <ul>
 * <li><b>Light</b>: just and kind deeds. A fire put out, a life saved, a captive brought home ({@link Deeds}), a promise
 * kept ({@link Promises}), a quest done ({@link Quests}), a true accusation ({@link Accusations}), a sentence taken and
 * served ({@link Busts}). Each also washes some of the dark off ({@link #WASH_MALICE}, {@link #WASH_BLOOD}).</li>
 * <li><b>Blood</b>: wanton murder and unjust killing, judged by {@link Justice}: who started it, whether the dead were fair
 * game (a known criminal, an outlaw, a vampire, a realm at war with you), whether they lay downed and helpless, whether they
 * were a child, asleep, or a guard doing his duty by one he hunted.</li>
 * <li><b>Malice</b>: lying, cheating, stealing and chaos. Every crime ({@link Theft} through {@link Commandments#crime}),
 * a lie told to someone's face ({@link Persuasion}, a tale's lie, {@link TaleWays}), a loaded die ({@link Tables}), a word
 * broken, a bribe, a fire set, a child struck.</li>
 * </ul>
 * The dark ebbs slowly on clean days ({@link #BLOOD_EBB}, {@link #MALICE_EBB}); light is never lost, only outweighed.
 *
 * <p><b>What answers</b>:
 * <ul>
 * <li>An attuned player with no spirit, at death's door ({@code SpiritSickness}): heavy blood and the Reaper comes instead of
 * the five ({@link #reaperBound}); heavy malice and the spirit that comes already has the Grue in it; light makes it likelier
 * anything answers at all, and the one that does comes warmer.</li>
 * <li>A keeper of one of the five: malice feeds the Grue's hold ({@link Grue#karma}), blood feeds it less but costs the bond
 * (the five abhor a murderer), light eases the hold and deepens the bond. Heavy malice keeps the hold from ebbing at all.</li>
 * <li>A Reaper's keeper: every unjust death pays its Toll.</li>
 * <li>No attunement, but Valor: heavy blood infuses the Valor with death ({@link #deathValor}): its soul goes black-red,
 * coated blows wither and land harder with the dead near, and a coated kill heals. It lifts only when the blood has ebbed.</li>
 * <li>Patrons: the light gods (The Truth, the Crowned Sun, the Hearthkeeper, the Lantern Warden) take favour from their sworn
 * one's light and turn their faces from a dark one each day; the Ash Whisperer takes favour from mischief and tires of saints.</li>
 * <li>Vampires: a noble keeper who is turned fights the fever with their spirit at their side ({@link DhampirStruggle}); one
 * who never met the spirits is answered by the Grue ({@link Grue#born}).</li>
 * <li>Powers: blood and malice push the power's corruption meter up, light eases it (Powers' {@code KarmaFeed}, Andy's
 * pick D1), never past where the power's own doing has to finish it.</li>
 * </ul>
 * And though nothing shows the meter, its stages show on you (Andy's pick A1): on your face and hands, in the crows over a
 * killer and the calm of beasts near a kind one, and in how folk read you before you speak ({@link KarmaMarks}).
 * Ops can read and set it with {@code /kingdom karma} (and purity, {@link Purity}, with {@code /kingdom karma purity}).
 */
public final class Karma {
	// ---- tuning ----------------------------------------------------------------------------------------------------

	/** The most each weight holds. */
	public static final float MOST = 100.0F;
	/** Each clean day (no dark act that day or the day before) blood and malice ebb this much. */
	static final float BLOOD_EBB = 1.0F, MALICE_EBB = 2.0F;
	/** Each point of light washes this much malice and blood off. */
	static final float WASH_MALICE = 0.5F, WASH_BLOOD = 0.25F;
	/** The same act counts again for the same player only after this long (ticks): ten things lifted from one chest are one theft. */
	static final int ACT_GAP = 200;

	/** Blood at which the Reaper answers a brush with death (and outweighs malice); malice at which the Grue rides the answer in. */
	public static final float REAPER_AT = 30.0F, GRUE_AT = 30.0F;
	/** Light that makes a spirit likelier to answer: the odds (1 in {@code SpiritSickness.BRUSH_CHANCE}) shorten by one per this much light or blood, to {@link #BRUSH_MOST}. */
	public static final float BRUSH_PER = 10.0F;
	public static final int BRUSH_MOST = 6;
	/** A spirit that answers a noble one starts this much warmer per point of light. */
	public static final float WARM_BOND = 0.2F;
	/** A Grue-touched answer: the hold it starts at, as a share of malice (never past {@code Grue.ASSAULT}). */
	public static final float GRUE_START = 0.6F;

	/** On a keeper: hold per point of malice, per point of blood; hold eased per point of light. */
	static final float MALICE_HOLD = 0.6F, BLOOD_HOLD = 0.3F, LIGHT_EASE = 0.5F;
	/** Malice at which the Grue's hold no longer ebbs on its own. */
	public static final float HOLD_STAYS = 50.0F;
	/** Bond lost per this much blood (rounded up); bond gained per this much light, at most this much a day. */
	static final float BLOOD_PER_BOND = 3.0F, LIGHT_PER_BOND = 2.0F;
	static final int BOND_DAILY = 5;
	/** A Reaper's keeper: Toll per this much blood (at least one). */
	static final float BLOOD_PER_TOLL = 4.0F;

	/** Valor: blood at which it is infused with death, and the blood it must ebb under to lift. The soul it shows then (black-red). */
	static final float VALOR_DEATH_AT = 40.0F, VALOR_LIFT_AT = 10.0F;
	static final int DEATH_SOUL = 6;
	/** Death-infused Valor: each of the dead near (Reaper's count) adds this to a coated blow; the wither it lays (ticks); a kill heals this much. */
	static final float DEATH_PER_DEAD = 0.04F, DEATH_KILL_HEAL = 2.0F;
	static final int DEATH_WITHER = 60;

	/** Honour at or under which a light god turns their face each day, favour lost; honour at or over which the Ash Whisperer tires. */
	static final float FROWN_AT = -30.0F, SAINT_AT = 50.0F;
	static final int FROWN_LOSS = 2, SAINT_LOSS = 1;

	/** What every {@link Commandments#act} weighs. Acts not here weigh nothing (eating raw meat, walking under the sky). */
	private enum Weight {
		BLOOD, MALICE
	}

	private record Act(Weight weight, float amount) {
	}

	private static final Map<String, Act> ACTS = new HashMap<>();

	static {
		// (killing people is judged whole by Justice: who started it, who they were. These are the rest.)
		blood("kill_tame", 3.0F);
		blood("kill_young", 1.0F);
		malice("theft", 3.0F);
		malice("lockpick", 2.0F);
		malice("rob_dead", 2.0F);
		malice("arson", 8.0F);
		malice("wildfire", 3.0F);
		malice("vandal", 2.0F);
		// (Andy's water pick a1) a town's well fouled with filth, seen or not
		malice("foul_well", 6.0F);
		malice("crop", 1.0F);
		malice("livestock", 2.0F);
		malice("trespass", 1.0F);
		malice("assault", 3.0F);
		malice("hurt_child", 6.0F);
		malice("hit_family", 3.0F);
		malice("bribe", 2.0F);
		malice("broken_word", 6.0F);
		malice("rude", 1.0F);
		malice("outlawed", 3.0F);
	}

	private static void blood(String act, float n) {
		ACTS.put(act, new Act(Weight.BLOOD, n));
	}

	private static void malice(String act, float n) {
		ACTS.put(act, new Act(Weight.MALICE, n));
	}

	/** Malice for a lie told to someone's face; for a tale's lie; for a loaded throw or a marked card. */
	public static final float LIE = 3.0F, TALE_LIE = 4.0F, CHEAT = 4.0F;
	/** Malice for breaking out of the cells. */
	static final float ESCAPE = 5.0F;
	/** Light for a fire put out, a life saved, a captive freed or brought home, a promise kept, a quest done, a true accusation. */
	public static final float FIRE = 1.0F, SAVE = 4.0F, RESCUE = 6.0F, KEPT_WORD = 3.0F, QUEST = 2.0F, ACCUSATION = 3.0F;
	/** Atonement: giving yourself up (malice, blood off), taking the sentence, serving it out. */
	static final float YIELD_MALICE = 10.0F, YIELD_BLOOD = 4.0F, SENTENCED_MALICE = 6.0F, SENTENCED_BLOOD = 2.0F, SERVED_MALICE = 15.0F,
		SERVED_BLOOD = 8.0F;

	// ---- what's kept -------------------------------------------------------------------------------------------------

	/**
	 * A player's karma: {@code light}, {@code blood} and {@code malice} (0 to {@link #MOST}); {@code darkDay}, the last day a dark
	 * act was done; {@code ebbDay}, the last day the dark ebbed; {@code reaper}, that the Reaper answered them at death's door;
	 * {@code soul}, their Valor's own soul colour while it is infused with death (-1 when it isn't).
	 */
	public record State(float light, float blood, float malice, long darkDay, long ebbDay, boolean reaper, int soul) {
		public static final State EMPTY = new State(0.0F, 0.0F, 0.0F, -1L, -1L, false, -1);
		public static final Codec<State> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.FLOAT.optionalFieldOf("light", 0.0F).forGetter(State::light),
			Codec.FLOAT.optionalFieldOf("blood", 0.0F).forGetter(State::blood),
			Codec.FLOAT.optionalFieldOf("malice", 0.0F).forGetter(State::malice),
			Codec.LONG.optionalFieldOf("dark_day", -1L).forGetter(State::darkDay),
			Codec.LONG.optionalFieldOf("ebb_day", -1L).forGetter(State::ebbDay),
			Codec.BOOL.optionalFieldOf("reaper", false).forGetter(State::reaper),
			Codec.INT.optionalFieldOf("soul", -1).forGetter(State::soul)).apply(i, State::new));

		State with(float light, float blood, float malice) {
			return new State(clamp(light), clamp(blood), clamp(malice), darkDay, ebbDay, reaper, soul);
		}

		State darkOn(long day) {
			return new State(light, blood, malice, day, ebbDay, reaper, soul);
		}

		State ebbedOn(long day) {
			return new State(light, blood, malice, darkDay, day, reaper, soul);
		}

		State withReaper(boolean on) {
			return new State(light, blood, malice, darkDay, ebbDay, on, soul);
		}

		State withSoul(int value) {
			return new State(light, blood, malice, darkDay, ebbDay, reaper, value);
		}

		/** Honour, as Red Dead keeps it: the light less the dark (-100 to 100). */
		public float honour() {
			return Math.clamp(light - blood - malice, -MOST, MOST);
		}

		private static float clamp(float v) {
			return Math.clamp(v, 0.0F, MOST);
		}
	}

	/** Saved, kept through death, never synced: nobody, the player included, can read it (only its stages show, {@link KarmaMarks}). */
	public static final AttachmentType<State> KARMA = AttachmentRegistry.create(JaymosKingdoms.id("karma"),
		builder -> builder.persistent(State.CODEC).copyOnDeath());

	/** Game time each player's act last counted (key: id + act). */
	private static final Map<String, Long> ACTED = new HashMap<>();
	/** Bond each player's light has given today (key: id; the day kept alongside). */
	private static final Map<UUID, long[]> BONDED = new HashMap<>();

	private Karma() {
	}

	static void register() {
		JaymosKingdoms.LOGGER.debug("karma attachment: {}", KARMA);
		Justice.register();
		DhampirStruggle.register();
		ServerTickEvents.END_SERVER_TICK.register(Karma::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			ACTED.clear();
			BONDED.clear();
		});
		// a coated kill by death-infused Valor heals its striker
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (source.getEntity() instanceof ServerPlayer killer && killer != entity && deathValor(killer) && Valor.armed(killer)) {
				killer.heal(DEATH_KILL_HEAL);
				if (killer.level() instanceof ServerLevel level) {
					level.sendParticles(PowersCompat.blood(Grue.BLOOD, 1.0F), entity.getX(), entity.getY(0.6), entity.getZ(), 10, 0.3, 0.4, 0.3, 0.05);
					level.sendParticles(ParticleTypes.SMOKE, killer.getX(), killer.getY(0.6), killer.getZ(), 8, 0.3, 0.4, 0.3, 0.01);
				}
			}
		});
		CommandRegistrationCallback.EVENT.register((dispatcher, access, environment) -> dispatcher.register(Commands.literal("kingdom")
			.then(Commands.literal("karma").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
				.executes(c -> show(c.getSource()))
				.then(Commands.literal("light").then(Commands.argument("n", FloatArgumentType.floatArg(0.0F, MOST))
					.executes(c -> set(c.getSource(), 0, FloatArgumentType.getFloat(c, "n")))))
				.then(Commands.literal("blood").then(Commands.argument("n", FloatArgumentType.floatArg(0.0F, MOST))
					.executes(c -> set(c.getSource(), 1, FloatArgumentType.getFloat(c, "n")))))
				.then(Commands.literal("malice").then(Commands.argument("n", FloatArgumentType.floatArg(0.0F, MOST))
					.executes(c -> set(c.getSource(), 2, FloatArgumentType.getFloat(c, "n")))))
				.then(Commands.literal("purity").then(Commands.argument("n", FloatArgumentType.floatArg(0.0F, Purity.MOST))
					.executes(c -> {
						Purity.set(c.getSource().getPlayerOrException(), FloatArgumentType.getFloat(c, "n"));
						return show(c.getSource());
					})))
				.then(Commands.literal("clear").executes(c -> {
					ServerPlayer p = c.getSource().getPlayerOrException();
					State s = state(p);
					p.setAttached(KARMA, State.EMPTY.withReaper(s.reaper).withSoul(s.soul));
					valor(p);
					c.getSource().sendSuccess(() -> Component.literal("Karma cleared (a Reaper that answered stays)"), true);
					return 1;
				})))));
	}

	// ---- queries -------------------------------------------------------------------------------------------------------

	public static State state(Player player) {
		return player.getAttachedOrElse(KARMA, State.EMPTY);
	}

	public static float light(Player player) {
		return state(player).light;
	}

	public static float blood(Player player) {
		return state(player).blood;
	}

	public static float malice(Player player) {
		return state(player).malice;
	}

	public static float honour(Player player) {
		return state(player).honour();
	}

	/** What a brush with death calls for {@code player}: the Reaper, a Grue-touched spirit, or one of the five as ever. */
	public enum Answer {
		FIVE, GRUE, REAPER
	}

	public static Answer answer(Player player) {
		State s = state(player);
		if (s.blood >= REAPER_AT && s.blood >= s.malice) {
			return Answer.REAPER;
		}
		return s.malice >= GRUE_AT ? Answer.GRUE : Answer.FIVE;
	}

	/** The odds (1 in this) a brush with death is answered at all: shorter with light, and with blood (death stands near a killer). */
	public static int brushOdds(Player player, int base) {
		State s = state(player);
		return Math.max(BRUSH_MOST, base - Math.round((s.light + s.blood) / BRUSH_PER));
	}

	/** The Reaper answered {@code player} at death's door: it stands behind them for good ({@code Reaper#called}). */
	public static boolean reaperBound(Player player) {
		return state(player).reaper;
	}

	/** {@code player}'s Reaper came for their killing: it is theirs from now on. */
	public static void bindReaper(ServerPlayer player) {
		player.setAttached(KARMA, state(player).withReaper(true));
	}

	/** {@code e}'s Valor is infused with death. */
	public static boolean deathValor(@Nullable Entity e) {
		State s = e == null ? null : e.getAttached(KARMA);
		return s != null && s.soul >= 0;
	}

	/** Honourable enough that a spirit stands with them against the blood ({@link DhampirStruggle}): more light than dark. */
	public static boolean noble(Player player) {
		return honour(player) > 0.0F;
	}

	// ---- the acts ------------------------------------------------------------------------------------------------------

	/** {@code player} did {@code act} ({@link Commandments#act}, which every act passes through, sworn or not). */
	public static void act(ServerPlayer player, String act) {
		Act a = ACTS.get(act);
		if (a == null || !counts(player, act)) {
			return;
		}
		if (a.weight == Weight.BLOOD) {
			blood(player, a.amount, act);
		} else {
			malice(player, a.amount, act);
		}
	}

	/** Whether {@code act} counts now for {@code player} (once each {@link #ACT_GAP}); and it's marked as counted. */
	private static boolean counts(ServerPlayer player, String act) {
		long now = player.level().getGameTime();
		String key = player.getUUID() + act;
		Long last = ACTED.get(key);
		if (last != null && now - last < ACT_GAP) {
			return false;
		}
		ACTED.put(key, now);
		return true;
	}

	private static boolean judged(@Nullable Player player) {
		return player instanceof ServerPlayer sp && !sp.isCreative() && !sp.isSpectator();
	}

	/** Blood on {@code player}'s hands: {@code n}, for {@code why}. */
	public static void blood(@Nullable Player player, float n, String why) {
		if (!judged(player) || n <= 0.0F) {
			return;
		}
		ServerPlayer sp = (ServerPlayer)player;
		State s = state(sp);
		sp.setAttached(KARMA, s.with(s.light, s.blood + n, s.malice).darkOn(today(sp)));
		JaymosKingdoms.LOGGER.debug("{} karma blood +{} ({})", sp.getGameProfile().name(), n, why);
		DeedWords.blood(sp, n, why);
		// (Andy's pick D1) a power's corruption answers it too (Powers' KarmaFeed)
		PowersCompat.karma(sp, 1, n);
		SpiritState spirit = Spirits.state(sp);
		if (spirit != null) {
			// the five recoil from a murderer, and the Grue is fed
			Spirits.addBond(sp, -(int)Math.ceil(n / BLOOD_PER_BOND));
			Grue.karma(sp, n * BLOOD_HOLD, "grue.blood");
		}
		if (Reaper.has(sp)) {
			Reaper.feed(sp, Math.max(1, Math.round(n / BLOOD_PER_TOLL)));
		}
		valor(sp);
	}

	/** Malice: {@code n}, for {@code why}. */
	public static void malice(@Nullable Player player, float n, String why) {
		if (!judged(player) || n <= 0.0F) {
			return;
		}
		ServerPlayer sp = (ServerPlayer)player;
		State s = state(sp);
		sp.setAttached(KARMA, s.with(s.light, s.blood, s.malice + n).darkOn(today(sp)));
		JaymosKingdoms.LOGGER.debug("{} karma malice +{} ({})", sp.getGameProfile().name(), n, why);
		DeedWords.malice(sp, n, why);
		// (Andy's pick D1) a power's corruption answers it too (Powers' KarmaFeed)
		PowersCompat.karma(sp, 2, n);
		if (Spirits.state(sp) != null) {
			Grue.karma(sp, n * MALICE_HOLD, "grue.wicked");
		}
		// the Ash Whisperer loves a trick (his own commandments still forbid being caught at one)
		Patrons.deed(sp, Patron.ASH_WHISPERER, Patrons.DEED_SMALL, "mischief");
	}

	/** Light: {@code n}, for {@code why}. It washes some of the dark off too. */
	public static void light(@Nullable Player player, float n, String why) {
		if (!judged(player) || n <= 0.0F) {
			return;
		}
		ServerPlayer sp = (ServerPlayer)player;
		State s = state(sp);
		sp.setAttached(KARMA, s.with(s.light + n, s.blood - n * WASH_BLOOD, s.malice - n * WASH_MALICE));
		JaymosKingdoms.LOGGER.debug("{} karma light +{} ({})", sp.getGameProfile().name(), n, why);
		DeedWords.light(sp, n, why);
		// (Andy's pick D1) a power's corruption answers it too (Powers' KarmaFeed)
		PowersCompat.karma(sp, 0, n);
		if (Spirits.state(sp) != null) {
			Grue.karma(sp, -n * LIGHT_EASE, null);
			bond(sp, n);
		}
		Patron p = Patrons.of(sp);
		if (p != null && lightGod(p)) {
			Patrons.deed(sp, p, Patrons.DEED_SMALL, "honour");
		}
		valor(sp);
	}

	/** Atonement: the law's due taken. Malice and blood come off (no light: a debt paid is not a kindness). */
	public static void atone(@Nullable Player player, float malice, float blood, String why) {
		if (!judged(player)) {
			return;
		}
		ServerPlayer sp = (ServerPlayer)player;
		State s = state(sp);
		sp.setAttached(KARMA, s.with(s.light, s.blood - blood, s.malice - malice));
		JaymosKingdoms.LOGGER.debug("{} karma atoned -{} malice -{} blood ({})", sp.getGameProfile().name(), malice, blood, why);
		valor(sp);
	}

	/** The light gods: The Truth, the Crowned Sun, the Hearthkeeper, the Lantern Warden. */
	public static boolean lightGod(Patron p) {
		return p == Patron.TRUTH || p == Patron.CROWNED_SUN || p == Patron.HEARTHKEEPER || p == Patron.LANTERN_WARDEN;
	}

	/** Light deepens a keeper's bond: one for each {@link #LIGHT_PER_BOND}, up to {@link #BOND_DAILY} a day. */
	private static void bond(ServerPlayer sp, float light) {
		long day = today(sp);
		long[] got = BONDED.computeIfAbsent(sp.getUUID(), k -> new long[] {day, 0L});
		if (got[0] != day) {
			got[0] = day;
			got[1] = 0L;
		}
		int n = (int)Math.min(BOND_DAILY - got[1], Math.floor(light / LIGHT_PER_BOND));
		if (n > 0) {
			got[1] += n;
			Spirits.addBond(sp, n);
		}
	}

	// ---- every so often -------------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		long tick = server.getTickCount();
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if ((tick + player.getId()) % 200L != 0L || player.isSpectator()) {
				continue;
			}
			State s = player.getAttached(KARMA);
			if (s == null) {
				continue;
			}
			long today = today(player);
			if (s.ebbDay < 0L) {
				player.setAttached(KARMA, s.ebbedOn(today));
				continue;
			}
			if (today <= s.ebbDay) {
				continue;
			}
			long days = today - s.ebbDay;
			// (the day of a dark act, and the day after, are not clean)
			long clean = Math.max(0L, Math.min(days, today - s.darkDay - 1L));
			State next = s.with(s.light, s.blood - BLOOD_EBB * clean, s.malice - MALICE_EBB * clean).ebbedOn(today);
			player.setAttached(KARMA, next);
			frown(player, next, (int)Math.min(days, 7L));
			valor(player);
		}
	}

	/** Once a day: a light god turns their face from a dark sworn one, and the Ash Whisperer tires of a saint. */
	private static void frown(ServerPlayer player, State s, int days) {
		Patron p = Patrons.of(player);
		if (p == null || days <= 0) {
			return;
		}
		if (lightGod(p) && s.honour() <= FROWN_AT) {
			Patrons.lose(player, FROWN_LOSS * days);
		} else if (p == Patron.ASH_WHISPERER && s.honour() >= SAINT_AT) {
			Patrons.lose(player, SAINT_LOSS * days);
		}
	}

	// ---- Valor infused with death ---------------------------------------------------------------------------------------

	/** Infuses {@code player}'s Valor with death when the blood is heavy (and they have no attunement), and lifts it when it has ebbed. */
	static void valor(ServerPlayer player) {
		Valor.Data data = player.getAttached(Valor.VALOR);
		State s = state(player);
		if (data == null) {
			return;
		}
		if (s.soul < 0 && s.blood >= VALOR_DEATH_AT && !Mana.attuned(player)) {
			player.setAttached(KARMA, s.withSoul(data.soul()));
			player.setAttached(Valor.VALOR, data.withSoul(DEATH_SOUL));
			if (player.level() instanceof ServerLevel level) {
				// a heartbeat and a pulse of black-red, no words (as Valor itself woke)
				level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.WARDEN_HEARTBEAT, SoundSource.PLAYERS, 1.2F, 0.5F);
				level.sendParticles(Fx.wisp(Valor.SOUL[DEATH_SOUL], 1.4F), player.getX(), player.getY(1.0), player.getZ(), 30, 0.5, 0.7, 0.5, 0.02);
				level.sendParticles(ParticleTypes.SMOKE, player.getX(), player.getY(0.5), player.getZ(), 20, 0.4, 0.5, 0.4, 0.01);
			}
			JaymosKingdoms.LOGGER.debug("{}'s Valor is infused with death", player.getGameProfile().name());
		} else if (s.soul >= 0 && s.blood < VALOR_LIFT_AT) {
			player.setAttached(Valor.VALOR, data.withSoul(s.soul));
			player.setAttached(KARMA, s.withSoul(-1));
			JaymosKingdoms.LOGGER.debug("{}'s Valor is free of death", player.getGameProfile().name());
		}
	}

	/** A blow by death-infused Valor's coating ({@link Valor#dealt}): harder for each of the dead near, and it withers. */
	static float deathBlow(ServerPlayer striker, LivingEntity target, float amount) {
		if (!(striker.level() instanceof ServerLevel level)) {
			return amount;
		}
		int dead = Reaper.dead(striker, level);
		target.addEffect(new MobEffectInstance(MobEffects.WITHER, DEATH_WITHER, 0), striker);
		level.sendParticles(ParticleTypes.SMOKE, target.getX(), target.getY(0.6), target.getZ(), 6, 0.2, 0.3, 0.2, 0.01);
		return amount * (1.0F + DEATH_PER_DEAD * dead);
	}

	/** The coating's sign when it is infused with death: smoke and a drop of black blood off the forearms ({@link Valor#coatParticles}). */
	static void deathCoat(ServerLevel level, LivingEntity e) {
		if (e.getRandom().nextInt(3) == 0) {
			level.sendParticles(ParticleTypes.SMOKE, e.getX(), e.getY(0.5), e.getZ(), 2, 0.3, 0.2, 0.3, 0.005);
		}
		if (e.getRandom().nextInt(6) == 0) {
			level.sendParticles(PowersCompat.blood(Valor.SOUL[DEATH_SOUL], 0.8F), e.getX(), e.getY(0.45), e.getZ(), 1, 0.3, 0.1, 0.3, 0.0);
		}
	}

	// ---- helpers ---------------------------------------------------------------------------------------------------------

	static long today(ServerPlayer player) {
		return Production.day(player.level().getServer());
	}

	private static int show(CommandSourceStack source) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
		ServerPlayer p = source.getPlayerOrException();
		State s = state(p);
		source.sendSuccess(() -> Component.literal(String.format(Locale.ROOT,
			"Karma: light %.1f, blood %.1f, malice %.1f, honour %.1f; answers %s; Reaper bound %s; Valor of death %s; struggle %s; marks (light/blood/malice/coarse) %d/%d/%d/%d; %s",
			s.light, s.blood, s.malice, s.honour(), answer(p).name().toLowerCase(Locale.ROOT), s.reaper, s.soul >= 0, DhampirStruggle.describe(p),
			KarmaMarks.stage(s.light), KarmaMarks.stage(s.blood), KarmaMarks.stage(s.malice), KarmaMarks.stage(Purity.MOST - Purity.purity(p)),
			Purity.describe(p))), false);
		return 1;
	}

	private static int set(CommandSourceStack source, int which, float n) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
		ServerPlayer p = source.getPlayerOrException();
		State s = state(p);
		p.setAttached(KARMA, which == 0 ? s.with(n, s.blood, s.malice) : which == 1 ? s.with(s.light, n, s.malice) : s.with(s.light, s.blood, n));
		valor(p);
		return show(source);
	}
}

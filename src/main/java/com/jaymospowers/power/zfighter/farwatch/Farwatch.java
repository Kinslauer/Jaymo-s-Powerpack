package com.jaymospowers.power.zfighter.farwatch;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.compat.KingdomsCompat;
import com.jaymospowers.core.gifted.Gifted;
import com.jaymospowers.power.zfighter.solmere.Solmeri;
import com.jaymospowers.wreaths.SigilWreath;
import com.jaymospowers.wreaths.WreathKeepers;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The Farwatch (Andy, 2026-12-25: "a single group of Solmeri went around gathering the strongest warriors, and they protect the
 * universe from things like these, there is a small chance you can meet them"). Sixteen of them, each here for a reason of
 * their own: three Solmeri founders, people of our worlds with powers of theirs, a druid and a mage who each wear one of the sigil
 * wreaths ({@link WreathKeepers}), and one with nothing at all.
 * <p>
 * There's one of each. Whoever dies is gone for good, and {@link #HEIR_DAYS} days later somebody new has their place ({@link
 * Roll}). They're met out flying and at falling worlds ({@link FarwatchMeetings}), and talked to ({@link FarwatchTalk}). Their
 * bodies are MCA villagers of Jaymo's Kingdoms ({@code FarwatchFolk}): without MCA nobody ever meets them.
 */
public final class Farwatch {
	// ---- tuning ----
	/** How tough they are, and how hard they hit. */
	private static final double HEALTH = 180.0, ARMOR = 8.0;
	static final float BLOW = 11.0F;
	/** How long an empty place stays empty (days). */
	static final int HEIR_DAYS = 30;
	private static final long DAY = 24000L;
	/** Names there are for whoever comes after each of them. */
	private static final int HEIRS = 2;

	/** Which of them. {@code gift} is the power they're given ({@link Gifted}), {@code often} how much likelier they are to be about than the rest. */
	public enum Who {
		SERRAT(null, "solmeri", false, 1),
		ONDRIC(null, "solmeri", false, 1),
		TARROW(null, "solmeri", false, 3),
		KARROW("zfighter", "warriorborn", false, 1),
		DUNNA("gravity", "", true, 1),
		NERIN("darktide", "tideborn", true, 1),
		HALLA("wind", "stormborn", true, 1),
		SISSEL("cryo", "frostborn", true, 1),
		TOBIN("web", "", false, 1),
		PELL("arsenal", "", false, 1),
		LOWEN("resonance", "", false, 1),
		IDRIS("smoke", "", false, 1),
		OSKAR(null, "earthling", false, 1),
		VESNA(null, "", true, 1),
		// (new ones go last: their places at the table and their days away go by their number)
		BRYONY(SigilWreath.RESOLVE, true),
		CAEL(SigilWreath.HOPE, false);

		private final @Nullable SigilWreath wreath;
		final @Nullable String gift;
		final String blood;
		final boolean female;
		final int often;

		/** One with a wreath in place of a gift. */
		Who(SigilWreath wreath, boolean female) {
			this(wreath, null, "", female, 1);
		}

		Who(@Nullable String gift, String blood, boolean female, int often) {
			this(null, gift, blood, female, often);
		}

		Who(@Nullable SigilWreath wreath, @Nullable String gift, String blood, boolean female, int often) {
			this.wreath = wreath;
			this.gift = gift;
			this.blood = blood;
			this.female = female;
			this.often = often;
		}

		public String key() {
			return this.name().toLowerCase(Locale.ROOT);
		}

		public static @Nullable Who byKey(String key) {
			for (Who who : values()) {
				if (who.key().equals(key)) {
					return who;
				}
			}
			return null;
		}

		/** The sigil wreath they have to begin with, or null ({@link WreathKeepers} knows whether they have it still). */
		public @Nullable SigilWreath wreath() {
			return this.wreath;
		}

		boolean solmeri() {
			return this.blood.equals("solmeri");
		}

		/** Whether they fight. */
		boolean fights() {
			return this != VESNA;
		}
	}

	/** On each of them, and with who after it ({@code FarwatchFolk} in Kingdoms has the first). */
	public static final String TAG = "jaymospowers_farwatch";
	private static final String PLACE = "jaymospowers_farwatch_place_";

	/**
	 * Who's left: when each empty place fell empty (the game's time), how many have held each place before now, and who has
	 * spent a strength they have only once or twice ({@link FarwatchMeetings}).
	 */
	record Roll(Map<String, Long> fell, Map<String, Integer> before, Map<String, Integer> spent) {
		static final Roll FULL = new Roll(Map.of(), Map.of(), Map.of());
		static final Codec<Roll> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.unboundedMap(Codec.STRING, Codec.LONG).optionalFieldOf("fell", Map.of()).forGetter(Roll::fell),
			Codec.unboundedMap(Codec.STRING, Codec.INT).optionalFieldOf("before", Map.of()).forGetter(Roll::before),
			Codec.unboundedMap(Codec.STRING, Codec.INT).optionalFieldOf("spent", Map.of()).forGetter(Roll::spent)).apply(i, Roll::new));

		boolean gone(Who who) {
			return this.fell.containsKey(who.key());
		}

		/** Whoever has {@code who}'s place now: 0 for {@code who} themselves. */
		int holder(Who who) {
			return this.before.getOrDefault(who.key(), 0);
		}

		Roll fell(Who who, long now) {
			Map<String, Long> fell = new HashMap<>(this.fell);
			fell.put(who.key(), now);
			return new Roll(Map.copyOf(fell), this.before, this.spent);
		}

		/** Somebody new has {@code who}'s place. */
		Roll heir(Who who) {
			Map<String, Long> fell = new HashMap<>(this.fell);
			fell.remove(who.key());
			Map<String, Integer> before = new HashMap<>(this.before), spent = new HashMap<>(this.spent);
			before.merge(who.key(), 1, Integer::sum);
			spent.remove(who.key());
			return new Roll(Map.copyOf(fell), Map.copyOf(before), Map.copyOf(spent));
		}

		Roll spend(Who who) {
			Map<String, Integer> spent = new HashMap<>(this.spent);
			spent.merge(who.key(), 1, Integer::sum);
			return new Roll(this.fell, this.before, Map.copyOf(spent));
		}
	}

	public static final AttachmentType<Roll> ROLL = AttachmentRegistry.create(JaymosPowers.id("farwatch_roll"), b -> b.persistent(Roll.CODEC));

	/** The faces of those who came after ("serrat.1"). */
	public static final AttachmentType<Map<String, CompoundTag>> FACES = AttachmentRegistry.create(JaymosPowers.id("farwatch_faces"),
		b -> b.persistent(Codec.unboundedMap(Codec.STRING, CompoundTag.CODEC)));

	/** Those about just now. */
	static final Map<Who, PathfinderMob> ABOUT = new EnumMap<>(Who.class);

	private Farwatch() {
	}

	public static void init() {
		ServerTickEvents.END_SERVER_TICK.register(Farwatch::tick);
		FarwatchJoining.init();
		FarwatchRecovers.init();
		FarwatchTrial.init();
		PatrolQuarters.init();
		PatrolCells.init();
		KarrowPaper.init();
		StarIronToken.init();
		com.jaymospowers.power.zfighter.farwatch.hold.FarwatchHold.init();
		CommandRegistrationCallback.EVENT.register((dispatcher, registries, environment) -> FarwatchCommand.register(dispatcher));
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			Who who = who(entity);
			if (who != null && entity.level() instanceof ServerLevel level) {
				ABOUT.remove(who);
				if (who.wreath() != null) {
					WreathKeepers.died(entity, who.wreath());
				}
				died(level.getServer(), who);
			}
		});
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			// (one left standing when the world was last saved: they've long since gone)
			Who who = who(entity);
			if (who != null && ABOUT.get(who) != entity) {
				FarwatchMeetings.stale(entity);
			}
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			ABOUT.clear();
			FarwatchMeetings.forget();
			OskarsWay.clear();
			FarwatchHunting.forget();
		});
	}

	private static void tick(MinecraftServer server) {
		ABOUT.values().removeIf(Entity::isRemoved);
		FarwatchMeetings.tick(server);
		PassTheBread.tick(server);
		FarwatchHunting.tick(server);
		OskarsWay.tick(server);
		if (server.getTickCount() % 1200 == 0) {
			Roll roll = roll(server);
			long now = server.overworld().getGameTime();
			for (Who who : Who.values()) {
				if (roll.gone(who) && now - roll.fell().get(who.key()) > HEIR_DAYS * DAY) {
					set(server, roll = roll.heir(who));
				}
			}
		}
	}

	static Roll roll(MinecraftServer server) {
		return server.overworld().getAttachedOrElse(ROLL, Roll.FULL);
	}

	static void set(MinecraftServer server, Roll roll) {
		server.overworld().setAttached(ROLL, roll);
	}

	/** {@code who} is dead, for good. */
	public static void died(MinecraftServer server, Who who) {
		Roll roll = roll(server);
		if (!roll.gone(who)) {
			set(server, roll.fell(who, server.overworld().getGameTime()));
		}
	}

	/** Whether {@code who} themselves is alive: not dead, and nobody else in their place. */
	public static boolean first(MinecraftServer server, Who who) {
		Roll roll = roll(server);
		return !roll.gone(who) && roll.holder(who) == 0;
	}

	/** Which of them {@code e} is, or null. */
	public static @Nullable Who who(Entity e) {
		for (String tag : e.entityTags()) {
			if (tag.startsWith(PLACE)) {
				return Who.byKey(tag.substring(PLACE.length()));
			}
		}
		return null;
	}

	/** What whoever has {@code who}'s place is called. */
	static Component name(MinecraftServer server, Who who) {
		int holder = roll(server).holder(who);
		FarwatchJoining.Chosen chosen = FarwatchJoining.chosen(server, who);
		if (chosen != null) {
			return Component.literal(chosen.name());
		}
		String key = "entity.jaymospowers.farwatch." + who.key();
		return Component.translatable(holder == 0 ? key : key + "." + (1 + (holder - 1) % HEIRS));
	}

	/** Everyone alive and not about just now, each as often over as they're likelier to turn up. */
	static List<Who> free(MinecraftServer server) {
		Roll roll = roll(server);
		List<Who> free = new ArrayList<>();
		for (Who who : Who.values()) {
			if (!roll.gone(who) && !ABOUT.containsKey(who) && !PassTheBread.away(server, who)) {
				for (int i = 0; i < who.often; i++) {
					free.add(who);
				}
			}
		}
		return free;
	}

	/** Puts {@code who} at {@code at}; them, or null (without MCA, or they're about somewhere already). */
	static @Nullable PathfinderMob come(ServerLevel level, Who who, Vec3 at, float yaw) {
		if (ABOUT.containsKey(who) || roll(level.getServer()).gone(who)) {
			return null;
		}
		int holder = roll(level.getServer()).holder(who);
		// (whoever comes after has a face of their own, and may be anyone)
		boolean female = holder == 0 ? who.female : (who.ordinal() + holder) % 2 == 0;
		Object body = KingdomsCompat.call("FarwatchFolk", "spawn",
			new Class<?>[] {ServerLevel.class, Vec3.class, float.class, String.class, String.class, boolean.class, String.class}, null,
			level, at, yaw, holder == 0 ? who.key() : "", name(level.getServer(), who).getString(), female, FarwatchJoining.chosen(level.getServer(), who) == null ? who.blood : "");
		if (!(body instanceof PathfinderMob mob)) {
			return null;
		}
		mob.addTag(PLACE + who.key());
		ABOUT.put(who, mob);
		FarwatchJoining.Chosen chosen = FarwatchJoining.chosen(level.getServer(), who);
		String gift = chosen == null ? who.gift : Gifted.giftable().contains(plain(chosen.gift())) ? plain(chosen.gift()) : null;
		if (chosen != null) {
			KingdomsCompat.call("ZFighterFolk", "dress", new Class<?>[] {LivingEntity.class, String.class, CompoundTag.class}, null, mob, chosen.name(), chosen.look());
		} else if (holder > 0) {
			ownFace(level.getServer(), who, holder, mob);
		}
		if (who.solmeri() && chosen == null) {
			mob.setAttached(Solmeri.STANDING, Solmeri.WARRIOR);
		}
		if (gift != null) {
			Gifted.give(mob, gift, Gifted.BOLD, true, true);
		}
		if (who.wreath() != null) {
			WreathKeepers.wear(mob, who.wreath());
		}
		if (who.fights()) {
			var health = mob.getAttribute(Attributes.MAX_HEALTH);
			if (health != null) {
				health.setBaseValue(HEALTH);
				mob.setHealth(mob.getMaxHealth());
			}
			var armour = mob.getAttribute(Attributes.ARMOR);
			if (armour != null) {
				armour.setBaseValue(ARMOR);
			}
		}
		return mob;
	}

	private static String plain(String power) {
		return power.substring(power.indexOf(':') + 1);
	}

	/** Whoever came after somebody looks the same every time: the face MCA gave them the first time is kept. */
	private static void ownFace(MinecraftServer server, Who who, int holder, PathfinderMob mob) {
		Map<String, CompoundTag> faces = server.overworld().getAttachedOrElse(FACES, Map.of());
		CompoundTag face = faces.get(who.key() + "." + holder);
		if (face != null) {
			KingdomsCompat.call("ZFighterFolk", "dress", new Class<?>[] {LivingEntity.class, String.class, CompoundTag.class}, null, mob, name(server, who).getString(), face);
		} else if (KingdomsCompat.call("ZFighterFolk", "look", new Class<?>[] {Entity.class}, null, mob) instanceof CompoundTag look) {
			Map<String, CompoundTag> more = new HashMap<>(faces);
			more.put(who.key() + "." + holder, look);
			server.overworld().setAttached(FACES, Map.copyOf(more));
		}
	}

	// ---------------------------------------------------------------- how well a player knows them

	/** On a player: how many times they've met each of them. */
	public static final AttachmentType<Map<String, Integer>> MET = AttachmentRegistry.create(JaymosPowers.id("farwatch_met"),
		b -> b.persistent(Codec.unboundedMap(Codec.STRING, Codec.INT)).copyOnDeath());

	static int met(ServerPlayer player, Who who) {
		return player.getAttachedOrElse(MET, Map.of()).getOrDefault(place(player, who), 0);
	}

	/** {@code player} has met {@code who} (once a meeting). */
	static void meet(ServerPlayer player, Who who) {
		Map<String, Integer> met = new HashMap<>(player.getAttachedOrElse(MET, Map.of()));
		met.merge(place(player, who), 1, Integer::sum);
		player.setAttached(MET, Map.copyOf(met));
	}

	/** (whoever comes after somebody is a stranger again) */
	private static String place(ServerPlayer player, Who who) {
		return who.key() + "." + roll(player.level().getServer()).holder(who);
	}
}

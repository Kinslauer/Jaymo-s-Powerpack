package com.jaymoskingdoms;

import com.jaymoskingdoms.nether.Hornkin;
import com.jaymoskingdoms.player.skills.Skills;
import com.jaymoskingdoms.reaped.Reaped;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.illager.AbstractIllager;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;

/**
 * (Andy 2026-12-11: "all nonhumans should get a start like the orc and goblin now. and unlock the start when you meet one in
 * game") The peoples a story can be raised among, and the havens one can be born in.
 * <ul>
 * <li><b>Raised by another people</b> ({@link LifeStory.Start#GREENSKIN}, the old greenskin road on a card of its own): a
 * page after the card picks the people ({@link People}). A half-orc or a goblin-raised human keeps the blood of the first
 * page (one who passes for human, as ever); the rest are born to the people, and their blood replaces the first page's
 * (Andy's b1): an orc, a goblin, a Hornkin of the Nether ({@link HornkinBlood}), an illager ({@link IllagerBlood}), or a
 * Scalebound (a Beastfolk of the Scalebound look) raised by the scalebane sellswords.</li>
 * <li><b>Born in a haven</b> ({@link LifeStory.Start#HAVEN}): for the eight bloods that keep havens ({@link #HAVEN_KINDS}).
 * Hard, no coin; the haven takes you in, and a haven of your blood is made where none stands.</li>
 * <li><b>Meeting one opens it</b> (Andy's u1 to u5): a hail or a talk with one of a people ({@link #meet}) is a road deed
 * ({@link RoadDeeds}) for the player and their group, {@code met.<people>}, or {@code met.blood.<blood>} for one of a haven
 * blood. It opens that people on the card's page (and the card), earns the road's advancement, and comes up as a toast the
 * next time they wake from a death, as a woken blood does ({@link Heritage#unlock}). The orc and goblin road opens the same way
 * (u3): meeting an orc or a goblin, or the old deed of sitting at an orc's fire as a friend ({@link TribePacts#FRIEND_DEED}).</li>
 * </ul>
 * Who you were raised among is kept on you ({@link #PEOPLE}): the people, and the camp that raised a Scalebound.
 */
public final class RaisedPeoples {
	// ================================================================================================================
	// Tuning
	/** A born orc's body: this much bigger than a man (Andy's o1: "a bigger, tusked greenskin"). */
	static final double ORC_SCALE = 0.15;
	/** How far from a camp's fire a Scalebound raised by its sellswords wakes (blocks). */
	static final int SELLSWORD_WAKE_MIN = 10, SELLSWORD_WAKE_MAX = 18;
	/** How far from an illager camp or outpost an illager-born wakes (blocks). */
	static final int ILLAGER_WAKE_MIN = 8, ILLAGER_WAKE_MAX = 16;
	// ================================================================================================================

	/** The deeds that open a people ({@code met.<met>}) and a haven ({@code met.blood.<blood>}). */
	public static final String MET = "met.", MET_BLOOD = "met.blood.";
	/** The keys the story screen is sent for the peoples ({@code people.<people>}) and havens ({@code haven.<blood>}) open to a player. */
	public static final String PEOPLE_KEY = "people.", HAVEN_KEY = "haven.";

	/** The peoples on the card's page, in its order. Saved by key; sent by ordinal: append only. */
	public enum People {
		/** A human (or any who passes for one) raised in an orc camp: keeps their blood (GreenskinLife). */
		HALF_ORC("orc", null, true),
		/** Born an orc: a bigger, tusked greenskin. */
		ORC("orc", Heritage.Kind.ORC, false),
		/** A human raised in a goblin village: keeps their blood. */
		GOBLIN_RAISED("goblin", null, true),
		/** Born a goblin: the goblin's body, as the monster-born wear it. */
		GOBLIN("goblin", Heritage.Kind.GOBLIN, false),
		/** Born a Hornkin: wakes at a Hornkin war fort in the Nether. */
		HORNKIN("hornkin", Heritage.Kind.HORNKIN, false),
		/** Born an illager: wakes by an illager camp or outpost. */
		ILLAGER("illager", Heritage.Kind.ILLAGER, false),
		/** Born Scalebound (a Beastfolk), raised by the scalebane sellswords at a camp that keeps them. */
		SCALEBANE("scalebane", Heritage.Kind.BEASTFOLK, false),
		/** (Andy 2026-12-26) Yourself, as the Wroth made you: your own blood, woken at the bottom of a hold's crew there (WrothSoul). */
		WROTH("wroth", null, false);

		/** Who has to be met to open it. */
		public final String met;
		/** The blood it makes you (null: you keep the first page's). */
		public final Heritage.@Nullable Kind makes;
		/** Only for those who pass for human ({@link LifeStory#GREENSKIN_KINDS}). */
		public final boolean passing;

		People(String met, Heritage.@Nullable Kind makes, boolean passing) {
			this.met = met;
			this.makes = makes;
			this.passing = passing;
		}

		public String key() {
			return name().toLowerCase(Locale.ROOT);
		}

		/** The road deed that opens it. */
		public String deed() {
			return MET + this.met;
		}

		/** Whether one born {@code kind} (the first page's blood) may take it. */
		public boolean fits(Heritage.@Nullable Kind kind) {
			return !this.passing || kind != null && LifeStory.GREENSKIN_KINDS.contains(kind);
		}

		/**
		 * (Andy 2026-12-12, "raised=trim") Born to a monstrous people: an orc, a goblin, a Hornkin, an illager. They are left
		 * off the "Raised by another people" card's page and off the birthplace page; the card keeps the half-orc, the
		 * goblin-raised and the Scalebound.
		 */
		public boolean vile() {
			return this == ORC || this == GOBLIN || this == HORNKIN || this == ILLAGER || this == WROTH;
		}

		/** A greenskin people: the orc camp's or the goblin village's. */
		public boolean greenskin() {
			return this == HALF_ORC || this == ORC || this == GOBLIN_RAISED || this == GOBLIN;
		}

		public static @Nullable People of(int ordinal) {
			return ordinal >= 0 && ordinal < values().length ? values()[ordinal] : null;
		}

		public static @Nullable People byKey(@Nullable String key) {
			for (People p : values()) {
				if (p.key().equals(key)) {
					return p;
				}
			}
			return null;
		}
	}

	/** (Andy's h1) The bloods that keep havens, and so can be born in one: never the earned bloods (h4). */
	public static final Set<Heritage.Kind> HAVEN_KINDS = java.util.Collections.unmodifiableSet(EnumSet.of(Heritage.Kind.TIDEBORN,
		Heritage.Kind.STONEBORN, Heritage.Kind.WARRIORBORN, Heritage.Kind.SYLVAN, Heritage.Kind.BEASTFOLK, Heritage.Kind.EMBERBORN,
		Heritage.Kind.FROSTBORN, Heritage.Kind.RUBBERFOLK));

	/**
	 * On a player: the people they were raised among ({@link People#key}), and for a Scalebound "|" the camp whose sellswords
	 * raised them. Saved, kept through death, synced to everyone.
	 */
	public static final AttachmentType<String> PEOPLE = AttachmentRegistry.create(JaymosKingdoms.id("raised_people"),
		builder -> builder.persistent(Codec.STRING).copyOnDeath().syncWith(ByteBufCodecs.STRING_UTF8, AttachmentSyncPredicate.all()));

	private RaisedPeoples() {
	}

	static void register() {
		JaymosKingdoms.LOGGER.debug("raised people attachment: {}", PEOPLE);
	}

	/** The road deed one of haven blood {@code kind} opens. */
	public static String bloodDeed(Heritage.Kind kind) {
		return MET_BLOOD + kind.key();
	}

	/**
	 * (Andy 2026-12-12) The bloods no birthplace makes any more: the orc, the goblin, the Hornkin and the illager. They are
	 * left off the birthplace page, and the server refuses one sent as a birthplace or picked over it.
	 */
	public static boolean vileBlood(Heritage.@Nullable Kind kind) {
		return kind == Heritage.Kind.ORC || kind == Heritage.Kind.GOBLIN || kind == Heritage.Kind.HORNKIN || kind == Heritage.Kind.ILLAGER;
	}

	/** Every deed that opens the card (one of its peoples met, or the old orc friendship). */
	static String[] peopleDeeds() {
		List<String> out = new ArrayList<>();
		out.add(TribePacts.FRIEND_DEED);
		for (People p : People.values()) {
			if (!p.vile() && !out.contains(p.deed())) {
				out.add(p.deed());
			}
		}
		return out.toArray(String[]::new);
	}

	/** Every deed that opens the haven card (one of any haven blood met). */
	static String[] havenDeeds() {
		return HAVEN_KINDS.stream().map(RaisedPeoples::bloodDeed).toArray(String[]::new);
	}

	// ---- who you were raised among ---------------------------------------------------------------------------------------

	/** The people {@code p} was raised among on this road, or null. */
	public static @Nullable People of(@Nullable Entity p) {
		String s = p instanceof Player ? p.getAttached(PEOPLE) : null;
		if (s == null) {
			return null;
		}
		int bar = s.indexOf('|');
		return People.byKey(bar < 0 ? s : s.substring(0, bar));
	}

	/** The camp whose sellswords raised {@code p} (a Scalebound), or -1. */
	static int sellswordCamp(@Nullable Entity p) {
		String s = p instanceof Player ? p.getAttached(PEOPLE) : null;
		int bar = s == null ? -1 : s.indexOf('|');
		if (bar < 0) {
			return -1;
		}
		try {
			return Integer.parseInt(s.substring(bar + 1));
		} catch (NumberFormatException e) {
			return -1;
		}
	}

	/** {@code p} was raised by the scalebane sellswords. */
	public static boolean sellswordRaised(@Nullable Entity p) {
		return of(p) == People.SCALEBANE;
	}

	/** {@code p} was born to the people that raised them (an orc, a goblin, a Hornkin, an illager, a Scalebound). */
	public static boolean bornOne(@Nullable Entity p) {
		People people = of(p);
		return people != null && people.makes != null;
	}

	// ---- meeting them --------------------------------------------------------------------------------------------------

	/** Who {@code who} is, for the deed of meeting them: a people's {@link People#met}, or null. */
	static @Nullable String people(Entity who) {
		if (who instanceof Hornkin h) {
			return h.zombified() ? null : People.HORNKIN.met;
		}
		if (who instanceof ScalebaneArcher) {
			return People.SCALEBANE.met;
		}
		if (who instanceof AbstractIllager && !(who instanceof Reaped)) {
			return People.ILLAGER.met;
		}
		if (who instanceof LivingEntity living && Goblins.isGoblin(living)) {
			return People.GOBLIN.met;
		}
		if (who instanceof LivingEntity living && Orcs.isOrc(living)) {
			return People.ORC.met;
		}
		Heritage.Kind kind = who instanceof Player p ? Heritage.of(p) : VillagerHeritage.of(who);
		if (kind == Heritage.Kind.ORC) {
			return People.ORC.met;
		}
		if (kind == Heritage.Kind.GOBLIN) {
			return People.GOBLIN.met;
		}
		if (kind == Heritage.Kind.HORNKIN) {
			return People.HORNKIN.met;
		}
		if (kind == Heritage.Kind.ILLAGER) {
			return People.ILLAGER.met;
		}
		if (kind == Heritage.Kind.BEASTFOLK && HeritageVariants.of(who) == HeritageVariants.Variant.SCALEBOUND) {
			return People.SCALEBANE.met;
		}
		return null;
	}

	/** The haven blood {@code who} is of (a villager's, or a player's), or null. */
	static Heritage.@Nullable Kind havenBlood(Entity who) {
		Heritage.Kind kind = who instanceof Player p ? Heritage.of(p) : VillagerHeritage.of(who);
		return kind != null && HAVEN_KINDS.contains(kind) ? kind : null;
	}

	/**
	 * (From a hail, {@link Hails}, or a talk begun, {@link Conversations#begin} and {@link IllagerTalk}) {@code player} has
	 * spoken with {@code who}: meeting one of a people, or one of a haven's blood, is a deed for them and their group. Each first
	 * meeting comes up as a toast the next time they wake from a death (no chat line), with the chime of a road opened.
	 */
	public static void meet(ServerPlayer player, Entity who) {
		if (who == player || player.isSpectator()) {
			return;
		}
		// (Andy 2026-12-11) one of a haven's own folk wakes the Stoneborn, Tideborn or Beastfolk blood
		BloodWakes.met(player, who);
		String met = people(who);
		if (met != null && RoadDeeds.done(player, MET + met) && onCard(met)) {
			unshown(player, PEOPLE_KEY + met);
		}
		// (Andy 2026-12-11, round 3 "havenmeet") "Born in a haven" opens only on one of that blood met in a haven of theirs
		Heritage.Kind blood = havenBlood(who);
		if (blood != null && BloodWakes.inOwnHaven(player, who, blood) && RoadDeeds.done(player, bloodDeed(blood))) {
			unshown(player, HAVEN_KEY + blood.key());
		}
	}

	/** Whether meeting {@code met} opens a people on the card's page (a Hornkin or an illager met opens none now: no toast). */
	private static boolean onCard(String met) {
		for (People p : People.values()) {
			if (!p.vile() && p.met.equals(met)) {
				return true;
			}
		}
		return false;
	}

	/** A new start opened for {@code player}: shown with the woken bloods' toast when they next wake from a death. */
	private static void unshown(ServerPlayer player, String key) {
		List<String> unshown = new ArrayList<>(player.getAttachedOrElse(Heritage.UNSHOWN, List.of()));
		if (!unshown.contains(key)) {
			unshown.add(key);
			player.setAttached(Heritage.UNSHOWN, List.copyOf(unshown));
		}
		player.level().playSound(null, player.blockPosition(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.5F, 1.2F);
	}

	/** (From {@link Hails#within}) beyond the humanoids, the peoples a hail reaches: a Hornkin of the wastes, a sellsword. */
	public static boolean hailable(Mob mob) {
		return mob instanceof Hornkin h && !h.zombified() || mob instanceof ScalebaneArcher;
	}

	// ---- what's open -----------------------------------------------------------------------------------------------------

	/** Whether {@code people} is open to {@code player}: the card forced open (/kingdom roads unlock), the people met, or the road taken so. */
	public static boolean open(MinecraftServer server, @Nullable Player player, People people) {
		if (RoadDeeds.has(server, RoadLocks.FORCE_OPEN + RoadLocks.key(LifeStory.Start.GREENSKIN)) || player != null && TestUnlocks.everything(player)) {
			return true;
		}
		if (!(player instanceof ServerPlayer sp)) {
			return false;
		}
		Set<String> done = RoadDeeds.of(sp);
		return done.contains(people.deed()) || people.greenskin() && done.contains(TribePacts.FRIEND_DEED) || of(sp) == people;
	}

	/** Whether a haven of {@code kind} is open to {@code player}: the card forced open (/kingdom roads unlock), one of that blood met, or the road taken. */
	public static boolean havenOpen(MinecraftServer server, @Nullable Player player, Heritage.@Nullable Kind kind) {
		if (kind == null || !HAVEN_KINDS.contains(kind)) {
			return false;
		}
		if (RoadDeeds.has(server, RoadLocks.FORCE_OPEN + RoadLocks.key(LifeStory.Start.HAVEN)) || player != null && TestUnlocks.everything(player)) {
			return true;
		}
		return player instanceof ServerPlayer sp && (RoadDeeds.of(sp).contains(bloodDeed(kind))
			|| LifeStory.startedAs(sp, LifeStory.Start.HAVEN) && Heritage.of(sp) == kind);
	}

	/**
	 * Whether {@code player} may be born {@code kind} on the birthplace page: a blood open to them ({@link Heritage#unlocked}).
	 * (Andy 2026-12-11, round 3 "peoplebirth", "gobbirth2") a people's met (an orc, a Hornkin, an illager) and the goblin's
	 * warren opened here once; (Andy 2026-12-12, "hide=monsters") those four bloods have no birthplace now.
	 */
	public static boolean bornOpen(MinecraftServer server, @Nullable Player player, Heritage.@Nullable Kind kind) {
		// (Andy 2026-12-12) never the orc's, the goblin's, the Hornkin's or the illager's any more ({@link #vileBlood})
		return kind != null && player != null && !vileBlood(kind) && Heritage.unlocked(player, kind);
	}

	/** The peoples and havens open to {@code player}, as the story screen is sent them ({@link #PEOPLE_KEY}, {@link #HAVEN_KEY}). */
	static List<String> opened(MinecraftServer server, @Nullable Player player) {
		List<String> out = new ArrayList<>();
		for (People p : People.values()) {
			if (open(server, player, p)) {
				out.add(PEOPLE_KEY + p.key());
			}
		}
		for (Heritage.Kind k : HAVEN_KINDS) {
			if (havenOpen(server, player, k)) {
				out.add(HAVEN_KEY + k.key());
			}
		}
		return out;
	}

	/**
	 * The people picked on the card's page ({@code ordinal}) for one born {@code bornAs}, if {@code player} may take it; null
	 * if not. The server is not trusting the screen with it.
	 */
	static @Nullable People pick(MinecraftServer server, ServerPlayer player, int ordinal, Heritage.@Nullable Kind bornAs) {
		People people = People.of(ordinal);
		return people != null && !people.vile() && people.fits(bornAs) && open(server, player, people) ? people : null;
	}

	/**
	 * (Andy 2026-12-12, "list=open") The people picked on the Vile soul's page ({@code ordinal}): one of the four born to a
	 * monstrous people ({@link People#vile}), open to everyone from the start; null for any other.
	 */
	static @Nullable People pickVile(int ordinal) {
		People people = People.of(ordinal);
		return people != null && people.vile() ? people : null;
	}

	/** (Andy 2026-12-12, "random=look") A look of {@code kind} drawn at random, for a Vile soul whose looks were never shown. */
	static int anyLook(ServerPlayer player, Heritage.Kind kind) {
		return player.getRandom().nextInt(HeritageVariants.looks(kind) + 1);
	}

	/** The blood a road makes {@code road}'s taker with {@code people} picked on its page: the road's own, else the people's; null for none. */
	static Heritage.@Nullable Kind made(LifeStory.Answer road, @Nullable People people) {
		Heritage.Kind own = road.makes();
		boolean paged = road.start() == LifeStory.Start.GREENSKIN || road.start() == LifeStory.Start.VILE_SOUL;
		return own != null ? own : paged && people != null ? people.makes : null;
	}

	/** The look of {@code kind} to take: a Scalebound raised by the sellswords wears the Scalebound's, whatever was picked. */
	static int look(@Nullable People people, Heritage.Kind kind, int look) {
		if (people == People.SCALEBANE && kind == Heritage.Kind.BEASTFOLK) {
			int scalebound = HeritageVariants.of(kind).indexOf(HeritageVariants.Variant.SCALEBOUND);
			return scalebound >= 0 ? scalebound : look;
		}
		return look;
	}

	/** Notes the people {@code player} was raised among (null: none; the camp of a Scalebound's sellswords is added on waking). */
	static void raised(ServerPlayer player, @Nullable People people) {
		if (people == null) {
			player.removeAttached(PEOPLE);
		} else {
			player.setAttached(PEOPLE, people.key());
		}
	}

	/** The Scalebound raised by {@code camp}'s sellswords: it's theirs, and in its tribe's favour if it has one. */
	static void raisedBy(ServerPlayer player, Faction camp) {
		player.setAttached(PEOPLE, People.SCALEBANE.key() + "|" + camp.id());
		MinecraftServer server = player.level().getServer();
		String tribe = Tribes.of(server, camp.id());
		if (tribe != null) {
			Tribes.add(server, player.getUUID(), tribe, -GreenskinLife.HOME_FAVOUR);
		}
	}

	// ---- their bodies and their camps ------------------------------------------------------------------------------------

	/** (From {@link Heritage#attributes}) a born orc is bigger than a man. */
	static void attributes(ServerPlayer player, Heritage.@Nullable Kind kind) {
		Skills.modifier(player, Attributes.SCALE, "heritage_orc_scale", kind == Heritage.Kind.ORC ? ORC_SCALE : 0.0,
			AttributeModifier.Operation.ADD_MULTIPLIED_BASE);
	}

	/**
	 * (From {@link ScalebaneArcher} and {@link Barbarians#spares}) the sellswords leave one of the Scalebound they raised be, and so
	 * does the camp that raised them, unless struck.
	 */
	static boolean sellswordSpares(LivingEntity by, @Nullable LivingEntity target) {
		return target instanceof Player p && sellswordRaised(p) && by.getLastHurtByMob() != target;
	}

	/** The camp {@code player}, a Scalebound raised by the sellswords, calls home. */
	static boolean raisedAt(Player player, int camp) {
		return sellswordRaised(player) && sellswordCamp(player) == camp;
	}
}

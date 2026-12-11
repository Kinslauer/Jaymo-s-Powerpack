package com.jaymoskingdoms;

import com.mojang.serialization.Codec;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;

/**
 * (0.7.443) Havens patch 7b, a greenskin life. Andy: "unlockable by reaching good rep with the orcs". A life-story road
 * ({@link LifeStory.Start#GREENSKIN}, opened for the world once anyone stands well with an orc tribe,
 * {@link TribePacts#FRIEND_DEED}) for one of human-passing blood: raised in the nearest orc camp (a half-orc) or goblin
 * village (a goblin-raised human), you wake just outside it.
 * <ul>
 * <li><b>The camps take you as one of their own</b> ({@link #spares}): no goblin or orc of any tribe sets on you unless you
 * strike it first, your grudge with every tribe rises at {@link #GRUDGE_SHARE} of the usual, and you start in your home
 * tribe's favour ({@link #HOME_FAVOUR}, enough to call on it).</li>
 * <li><b>Human towns take you for the far end of non-human</b> ({@link #minds}): the townsfolk who mind blood mind you at
 * {@link #DEGREE}, as hard as any blood but the Bio-built's, and the tolerant at {@link #TOLERANT} of it. A goblin-raised
 * human can hide it under a full mask; a half-orc can't. Non-humans and the havens don't hold it against you.</li>
 * </ul>
 */
public final class GreenskinLife {
	// ================================================================================================================
	// Tuning
	/** Their grudge with any tribe rises at this share of the usual. */
	static final float GRUDGE_SHARE = 0.25F;
	/** How far from human the townsfolk who mind take them for (the Bio-built are 6), and what the tolerant still mind (a share). */
	static final int DEGREE = 5;
	static final float TOLERANT = 0.4F;
	/** The favour their home tribe starts them with. */
	static final int HOME_FAVOUR = 30;
	/** How far from the camp's fire they wake (blocks). */
	static final int WAKE_MIN = 10, WAKE_MAX = 18;
	// ================================================================================================================

	public static final String ORC = "orc", GOBLIN = "goblin";

	/** On a player: "orc" (a half-orc) or "goblin" (goblin-raised), "|", and their home tribe. Saved, kept through death. */
	static final AttachmentType<String> RAISED = AttachmentRegistry.create(JaymosKingdoms.id("greenskin_raised"),
		builder -> builder.persistent(Codec.STRING).copyOnDeath().syncWith(ByteBufCodecs.STRING_UTF8, AttachmentSyncPredicate.all()));
	/** (0.7.474) On a player: a half-orc's skin, picked on the life story's slider (0 to 1 along {@link #TONES}). Saved, synced, kept through death. */
	public static final AttachmentType<Float> TONE = AttachmentRegistry.create(JaymosKingdoms.id("half_orc_tone"),
		builder -> builder.persistent(Codec.FLOAT).copyOnDeath().syncWith(ByteBufCodecs.FLOAT, AttachmentSyncPredicate.all()));
	/**
	 * (0.7.474) Andy: "half orcs should look just like these green skins, just with a skin color slider that includes more
	 * than green". The slider's skins, end to end (blended between): ash-pale, sallow, lime, orc green, moss, grey-green,
	 * slate, ruddy brown, umber, charcoal.
	 */
	static final int[] TONES = {0xC2C6A8, 0xB3A275, 0x93B256, 0x6F8C45, 0x56703A, 0x7C8572, 0x676D70, 0x845A3E, 0x5C4430, 0x3A3633};
	/** Where the slider sits for one who never moved it. */
	public static final float TONE_DEFAULT = 0.33F;

	private GreenskinLife() {
	}

	static void register() {
		JaymosKingdoms.LOGGER.debug("greenskin life attachment: {}", RAISED);
	}

	/** {@code p} was raised among the goblins or orcs. */
	public static boolean raised(@Nullable Entity p) {
		return p instanceof Player && p.hasAttached(RAISED);
	}

	/** {@code p} is a half-orc (raised in an orc camp; (Andy 2026-12-11) not one born an orc, who wears the orc's own look). */
	public static boolean halfOrc(@Nullable Entity p) {
		String r = p instanceof Player ? p.getAttached(RAISED) : null;
		return r != null && r.startsWith(ORC + "|") && VillagerHeritage.of(p) != Heritage.Kind.ORC;
	}

	/** (Andy 2026-12-11) {@code p} was born a goblin or an orc: no mask hides the brood's own body. */
	static boolean bornBrood(@Nullable Entity p) {
		return p instanceof Player && Greenskins.of(p) != null;
	}

	/** (0.7.474) A half-orc's skin at {@code tone} (0 to 1) along the slider (opaque ARGB). */
	public static int toneColor(float tone) {
		float at = Mth.clamp(tone, 0.0F, 1.0F) * (TONES.length - 1);
		int i = Math.min((int)at, TONES.length - 2);
		float t = at - i;
		int a = TONES[i], b = TONES[i + 1];
		return ARGB.color(255, Math.round(Mth.lerp(t, ARGB.red(a), ARGB.red(b))), Math.round(Mth.lerp(t, ARGB.green(a), ARGB.green(b))),
			Math.round(Mth.lerp(t, ARGB.blue(a), ARGB.blue(b))));
	}

	/** (0.7.474) {@code p}'s half-orc skin (opaque ARGB), as they set it on the slider. */
	public static int skin(Entity p) {
		return toneColor(p.getAttachedOrElse(TONE, TONE_DEFAULT));
	}

	/** The standing goblin village or orc camp nearest {@code from} that is {@code free} (LifeStory: nobody else's start), or null. */
	static @Nullable Faction home(MinecraftServer server, BlockPos from, java.util.function.Predicate<Faction> free) {
		Faction best = null;
		double bestD = Double.MAX_VALUE;
		for (Faction f : Factions.all(server, FactionType.BARBARIAN)) {
			Camps.CampData data = f.fallen() ? null : Camps.data(server, f.id());
			if (data == null || data.clearedAt() >= 0 || Tribes.of(server, f.id()) == null || !free.test(f)) {
				continue;
			}
			double d = f.seat().distSqr(from);
			if (d < bestD) {
				best = f;
				bestD = d;
			}
		}
		return best;
	}

	/** (From the life story) {@code player} was raised in {@code camp}: they're one of its tribe's own, and in its favour. */
	static void raise(ServerPlayer player, Faction camp) {
		MinecraftServer server = player.level().getServer();
		String tribe = Tribes.of(server, camp.id());
		if (tribe == null) {
			return;
		}
		player.setAttached(RAISED, (Camps.orc(server, camp.id()) ? ORC : GOBLIN) + "|" + tribe);
		Tribes.add(server, player.getUUID(), tribe, -HOME_FAVOUR);
	}

	/** (From {@link Tribes#spares}, the folk goblins' and orcs' prey) a goblin or orc leaves {@code target} be: one raised among them, unless struck. */
	static boolean spares(LivingEntity mob, @Nullable LivingEntity target) {
		return raised(target) && mob.getLastHurtByMob() != target;
	}

	/**
	 * (From {@link Prejudice#minds}) how much {@code who} holds {@code whom}'s greenskin upbringing against them, or -1 if
	 * {@code whom} wasn't raised so (or hides it under a mask) and their blood decides as ever.
	 */
	static float minds(LivingEntity who, Entity whom) {
		if (!(whom instanceof Player p) || !raised(p) || !halfOrc(p) && !bornBrood(p) && Prejudice.masked(p)) {
			return -1.0F;
		}
		if (!(who.level() instanceof ServerLevel level)) {
			return 0.0F;
		}
		Heritage.Kind raisedAs = halfOrc(p) || Greenskins.of(p) == Heritage.Kind.ORC ? Heritage.Kind.ORC : Heritage.Kind.GOBLIN;
		Heritage.Kind brood = Greenskins.of(who);
		if (brood != null) {
			// (their own kind; (0.7.490) the other brood minds them as it minds its own kind of greenskin: Peoples)
			return brood == raisedAs ? 0.0F : Peoples.minds(who, brood, raisedAs, 1.0F);
		}
		Faction haven = Havens.home(who);
		if (Havens.greenskin(level.getServer(), haven)) {
			// ((0.7.490) a haven that lives alongside the tribes minds no one for being raised among them)
			return 0.0F;
		}
		if (haven != null || Prejudice.degree(VillagerHeritage.of(who)) > 0) {
			// ((0.7.490) the havens and anyone not plainly human mind a half-orc or a goblin-raised one as they'd mind an orc or a goblin: Peoples)
			return Peoples.minds(who, VillagerHeritage.of(who), raisedAs, Prejudice.edict(who));
		}
		Faction f = Banners.owner(level.getServer(), net.minecraft.world.level.ChunkPos.containing(who.blockPosition()));
		if (Purists.is(f)) {
			return DEGREE * Prejudice.PURIST_HARSH;
		}
		return Prejudice.tolerant(who) ? DEGREE * TOLERANT : DEGREE;
	}

	/** (From {@link Prejudice#degree(Entity)}) how far from human {@code p} is seen to be by their upbringing (0: not raised so, or masked). */
	static int degree(Player p) {
		return !raised(p) && !bornBrood(p) || !halfOrc(p) && !bornBrood(p) && Prejudice.masked(p) ? 0 : DEGREE;
	}
}

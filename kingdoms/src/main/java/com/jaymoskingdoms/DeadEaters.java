package com.jaymoskingdoms;

import com.jaymoskingdoms.night.vampires.Suspicion;
import com.jaymoskingdoms.night.vampires.VampirePlayers;
import com.jaymoskingdoms.night.vampires.Vampires;
import com.jaymoskingdoms.player.faith.Blessings;
import com.jaymoskingdoms.player.faith.Commandments;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.EntityTypeTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * What folk make of a player who drinks from the dead or eats them (Jaymo's Powers' {@code FeedOnDead}). Andy, 2026-12-27:
 * "everyone outside of the wroth and vampires look down on this vehemently, and will think you are a monster or possessed".
 * <ul>
 * <li><b>One of the people</b> (villagers, players, raiders, the walking dead): whoever sees it cries out that you're a monster, or that
 * something has got into you. They run (guards and the brave stand their ground), like you a great deal less, remember it for
 * months, talk of you behind your back ({@link Suspicion#FIEND}), and won't speak or trade with you for a day, longer if they
 * see it again. Where a realm's law holds it's a crime too, unless the body was a monster's ({@link Theft.Crime#DESECRATION}), and it
 * goes into your story, so other towns hear.</li>
 * <li><b>A beast:</b> they're sickened, say so, and like you a little less. No crime, and nobody runs.</li>
 * <li><b>Who doesn't mind:</b> the Wroth's own, vampires, and everyone on a vampire court's land.</li>
 * </ul>
 * "Possessed" is only what they believe: nothing here possesses anyone. It goes by the name they know you by, so a mask fools them.
 */
public final class DeadEaters {
	// ---- tuning --------------------------------------------------------------------------------------------------------
	/** How far off it's seen (blocks, in sight), how far the cry carries, and how far a realm's folk run. */
	static final double SEEN_RANGE = 16.0, CRY_RANGE = 24.0, RUN = 14.0, RUN_SPEED = 1.3;
	/** One reaction to all of a meal: the ticks before they react again, before it's another crime, and before it's another tale. */
	static final long REACT_GAP = 160L, CRIME_GAP = 2400L, STORY_GAP = 24000L;
	/** What it costs in hearts with each who sees it: the dead, and a beast. */
	static final int HEARTS = -15, HEARTS_BEAST = -4;
	/** What it adds to their suspicions. */
	static final int SUSPECT = 2;
	/** How long they'll have nothing to do with you (ticks), each time adding to it, up to the most. */
	static final long SHUN = 24000L, SHUN_MOST = 72000L;
	/** Lines of each cry, of the disgusted, and of those who won't talk to you. */
	static final int CRIES = 6, SICKENED = 4, REFUSALS = 4;

	/** On a villager or folk: the players (by the id they know them by) they'll have nothing to do with, and until when (game time). */
	static final AttachmentType<Map<UUID, Long>> SHUNNED = AttachmentRegistry.create(JaymosKingdoms.id("shunned_dead_eaters"),
		builder -> builder.persistent(Codec.unboundedMap(UUIDUtil.STRING_CODEC, Codec.LONG)));

	/** When folk last reacted to each player, and when it was last a crime (game time). */
	private static final Map<UUID, Long> REACTED = new HashMap<>(), CRIME = new HashMap<>();

	private DeadEaters() {
	}

	static void register() {
		PowersCompat.feedOnDead(DeadEaters::lives, DeadEaters::told);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			REACTED.clear();
			CRIME.clear();
		});
		UseEntityCallback.EVENT.register((player, world, hand, entity, hit) -> {
			// (sneaking hands are their own business, as with the cast out)
			if (world.isClientSide() || !(player instanceof ServerPlayer sp) || sp.isShiftKeyDown() || !(entity instanceof LivingEntity who) || !shuns(who, sp)) {
				return InteractionResult.PASS;
			}
			if (hand == InteractionHand.MAIN_HAND) {
				Speech.tell(sp.level(), who, sp, Component.translatable("speech.jaymoskingdoms.dead_eater.refuse." + who.getRandom().nextInt(REFUSALS)), Speech.RED);
				sp.level().playSound(null, who.getX(), who.getY(), who.getZ(), SoundEvents.VILLAGER_NO, SoundSource.NEUTRAL, 1.0F, 0.9F);
			}
			return InteractionResult.FAIL;
		});
	}

	/** Whether blood is {@code player}'s food: a vampire's, who has just had {@code blood} of it (0: only asked). */
	private static boolean lives(ServerPlayer player, Float blood) {
		if (!Vampires.isVampire(player)) {
			return false;
		}
		if (blood > 0.0F) {
			VampirePlayers.drank(player, blood);
		}
		return true;
	}

	/** From Powers: {player, body or part, "drink" or "eat", its {@link EntityType} or null, whether it's one of the people}. */
	private static void told(Object[] what) {
		if (what.length >= 5 && what[0] instanceof ServerPlayer player && what[2] instanceof String how) {
			fed(player, how.equals("eat"), what[3] instanceof EntityType<?> type ? type : null, Boolean.TRUE.equals(what[4]));
		}
	}

	/** {@code player} has had a mouthful of the dead ({@code eaten}, or drunk), whatever {@code type} it was: {@code person}, one of the people, or a beast. */
	static void fed(ServerPlayer player, boolean eaten, @Nullable EntityType<?> type, boolean person) {
		if (player.isCreative() || player.isSpectator()) {
			return;
		}
		ServerLevel level = player.level();
		long now = level.getGameTime();
		if (now - REACTED.getOrDefault(player.getUUID(), Long.MIN_VALUE / 2) < REACT_GAP) {
			return;
		}
		REACTED.put(player.getUUID(), now);
		if (person) {
			Commandments.act(player, eaten ? "eat_raw" : "blood");
		}
		if (CastleCourts.refuge(player) || Blessings.unseen(player)) {
			return;
		}
		List<LivingEntity> seen = new ArrayList<>(level.getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(SEEN_RANGE),
			e -> minds(e) && !Downed.isDowned(e) && e.distanceTo(player) <= SEEN_RANGE && e.hasLineOfSight(player)));
		if (seen.isEmpty()) {
			return;
		}
		seen.sort((a, b) -> Double.compare(a.distanceToSqr(player), b.distanceToSqr(player)));
		if (!person) {
			sickened(level, player, seen);
			return;
		}
		String line = "speech.jaymoskingdoms.dead_eater.cry." + (eaten ? "eat." : "drink.");
		boolean cried = false;
		for (LivingEntity w : seen) {
			if (!cried) {
				Speech.urgent(level, w, Component.translatable(line + level.getRandom().nextInt(CRIES), Recollections.nameTo(player, w)), Speech.RED, CRY_RANGE, CutTalks.Cause.ALARM);
				cried = true;
			}
			McaCompat.hearts(w, player, HEARTS);
			Recollections.remember(w, player, Recollections.Kind.ATE_DEAD, Component.empty());
			Suspicion.saw(w, player, !eaten && Vampires.isVampire(player) ? Suspicion.VAMPIRE : Suspicion.FIEND, SUSPECT);
			if (!stands(w)) {
				shun(w, player, now);
				run(level, w, player.position());
			}
		}
		Faction law = Theft.lawAt(level, player.blockPosition());
		if (law != null && ofThePeople(type) && now - CRIME.getOrDefault(player.getUUID(), Long.MIN_VALUE / 2) >= CRIME_GAP) {
			List<LivingEntity> theirs = new ArrayList<>(Theft.crimeWitnesses(level, law, player));
			theirs.removeIf(e -> Vampires.isVampire(e) || wroth(e));
			if (!theirs.isEmpty()) {
				CRIME.put(player.getUUID(), now);
				Theft.commit(player, level, law, Theft.Crime.DESECRATION, null, false, theirs);
			}
		}
		if (PlayerStory.of(player).stream().noneMatch(c -> c.kind().equals(PlayerStory.Kind.ATE_DEAD.key()) && now - c.time() < STORY_GAP)) {
			PlayerStory.add(player, PlayerStory.Kind.ATE_DEAD, "", law);
		}
	}

	/** A beast's blood or raw meat: the nearest says what they think of it, and they all like {@code player} a little less. */
	private static void sickened(ServerLevel level, ServerPlayer player, List<LivingEntity> seen) {
		LivingEntity first = seen.getFirst();
		Speech.say(level, first, Component.translatable("speech.jaymoskingdoms.dead_eater.beast." + level.getRandom().nextInt(SICKENED), Recollections.nameTo(player, first)),
			Speech.YELLOW, CRY_RANGE);
		for (LivingEntity w : seen) {
			McaCompat.hearts(w, player, HEARTS_BEAST);
		}
	}

	/** One of the world's people who'd be horrified: awake, not a vampire nor one of the Wroth's own. */
	static boolean minds(LivingEntity e) {
		return Recollections.rememberer(e) && e.isAlive() && !e.isSleeping() && !Vampires.isVampire(e) && !wroth(e) && !CastleCourts.known(e);
	}

	private static boolean wroth(Entity e) {
		return e.entityTags().contains(WrothFolk.TAG) || e.entityTags().contains(WrothSoul.TWIN_TAG);
	}

	/** Whether the law minds what's done to a body of {@code type}: not a monster's, nor one that had already got up once. */
	private static boolean ofThePeople(@Nullable EntityType<?> type) {
		return type != null && type.getCategory() != MobCategory.MONSTER && !type.builtInRegistryHolder().is(EntityTypeTags.UNDEAD);
	}

	/** Those who don't run from it: guards, a realm's fighting folk, the brave. */
	private static boolean stands(LivingEntity e) {
		return Downed.isGuard(e) || e instanceof Folk f && f.combatant() || Temperaments.fearless(e);
	}

	private static void run(ServerLevel level, LivingEntity who, Vec3 from) {
		if (who instanceof Villager v) {
			Frights.scare(level, v, from);
		} else if (who instanceof PathfinderMob folk) {
			Vec3 away = folk.position().subtract(from).multiply(1.0, 0.0, 1.0);
			away = away.lengthSqr() < 1.0E-4 ? Vec3.ZERO : away.normalize().scale(RUN);
			folk.getNavigation().moveTo(folk.getX() + away.x, folk.getY(), folk.getZ() + away.z, RUN_SPEED);
		}
	}

	// ---- having nothing to do with you -------------------------------------------------------------------------------------

	private static void shun(LivingEntity who, ServerPlayer player, long now) {
		if (who instanceof Villager v && CompanionRoster.companion(v, player)) {
			// (your own companions are horrified, but they'll still take your word)
			return;
		}
		Map<UUID, Long> all = new HashMap<>(who.getAttachedOrElse(SHUNNED, Map.of()));
		all.values().removeIf(until -> until <= now);
		all.merge(Recollections.key(player, who), now + SHUN, (was, is) -> Math.min(now + SHUN_MOST, was + SHUN));
		who.setAttached(SHUNNED, Map.copyOf(all));
	}

	/** Whether {@code who} will have nothing to do with {@code player} for now. */
	static boolean shuns(LivingEntity who, ServerPlayer player) {
		Map<UUID, Long> all = who.getAttached(SHUNNED);
		Long until = all == null ? null : all.get(Recollections.key(player, who));
		return until != null && until > who.level().getGameTime() && !Downed.isDowned(who);
	}
}

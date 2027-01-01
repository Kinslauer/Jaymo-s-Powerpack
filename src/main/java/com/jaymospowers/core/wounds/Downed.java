package com.jaymospowers.core.wounds;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.Carry;
import com.jaymospowers.api.Power;
import com.jaymospowers.core.Crawl;
import com.jaymospowers.core.Dismember;
import com.jaymospowers.core.HoldProgress;
import com.jaymospowers.core.HudBar;
import com.jaymospowers.core.Powers;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.function.BiConsumer;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.AttackBlockCallback;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jspecify.annotations.Nullable;

/**
 * Wounds, phase 2 (0.14.1): the downed state, for everyone. Andy (2026-10-19): "remove our downed system for a universal
 * one". Kingdoms' guards were the first to go down instead of dying (Kingdoms 0.7.73, every villager from 0.7.84, the
 * food revive from 0.7.93); that system now lives here, and Kingdoms only reads it (the scoreboard tag
 * {@link #DOWNED_TAG}) for what only it knows: villagers tending the downed, disarming a downed guard, and its folk
 * skipping the downed in their routines.
 * <p>
 * <b>Who goes down</b> ({@link #downable}): players (not in creative or spectator), villagers, (0.15.41) every humanoid
 * (monsters too: zombies, skeletons, illagers), anything carrying {@link #DOWNABLE_TAG} (Kingdoms marks its folk), and
 * tamed animals. Other monsters, wild animals and bosses die; so does
 * anything that loses its head, and anything killed by what ignores invulnerability (the void, {@code /kill}).
 * <p>
 * <b>Down:</b> at {@link #DOWNED_HEALTH} (a player at {@link #DOWNED_PLAYER_HEALTH}), head and body given a little back ({@link Wounds#settle}). Mobs lose their AI
 * ({@code DownedMobMixin}); some ({@link #CRAWLER_CHANCE}, most people) drag themselves away from the fight or to a friend
 * who'll bind them, and all groan now and then ({@link DownedCrawl}). Players are held
 * in a slow crawl ({@link Crawl}) with their hands empty of use: no attacking, using, building or breaking. (0.15.31) Nor
 * powers: whatever was running ends as they fall ({@link Power#onDowned}), their keys are dead (a silencer, and the client
 * lets go of every key but moving and sneak: {@code DownedKeysMixin}), and nothing heals them ({@code DownedHealMixin}). Fire, falls
 * and mobs still hurt, out of what's left, and can kill (that death counts); so does a player's blow on a downed player.
 * A player's blow on a downed mob is a wound instead ({@link #MAX_WOUNDS}th kills); once a player has hit one, a mob or tamed animal won't get up by itself
 * ({@link #RECOVER_TICKS}) and bleeds out {@link #BLEED_OUT_TICKS} after the last hit.
 * <p>
 * <b>Players don't bleed out into a respawn</b> (Andy: "Lie until roused or give up"): after {@link #BLEED_OUT_TICKS}
 * they pass out and lie still ({@link #OUT}) until someone brings them round, or they hold sneak for
 * {@link #GIVE_UP_TICKS} to give up (a death credited to whoever felled them). Logging out keeps it.
 * <p>
 * <b>Bringing one round</b> (Kingdoms' 0.7.93 revive, for everyone): (0.17.7) hold use on a downed one, standing (Andy: "when
 * going for a revive you often pick up the player instead": sneak + use held is only the lift now, {@link Carry}, and
 * executions are left-click, {@code Finishers}). Held for {@link #REVIVE_TICKS}, it gets them up, for the least filling food you carry (a tamed animal
 * takes one of its own treats instead, {@link #TREATS}). Kingdoms' villagers tend the downed too, and ask for the
 * getting up with the tag {@link #REVIVE_TAG}. Andy (2026-11-14): "kneeling ... unlocks a context where you can use right click
 * to interact, for lockpicking, reviving, lifting, this should help free up some binds": the revive's hold was made from a
 * kneel at their side. Andy (2026-11-20): "right click hold should always be drag, tap can loot. and shift should revive.
 * the binds got confusing". So now, on anyone downed: a hold of use standing drags them ({@link Carry#liftDowned}; sneak +
 * right-click while dragging lifts them into your arms), a tap opens the body menu ({@link com.jaymospowers.core.BodyMenu}:
 * revive, drag, lift, their weapons, a blade stuck in them), and sneak + a hold of use brings them round. Executions stay
 * sneak + held attack ({@code Finishers}).
 * <p>
 * (0.18.5) Andy (2026-10-29): "while downed, any attack that would deal 3 hearts or more of damage kills instantly ... if
 * anyone goes down without red damage or worse to limbs, they can stand themselves up with shift instead. if they are too
 * wounded to get up shift will give up. the animation takes longer but animates them rising to their feet, and is
 * interrupted after 2 hits." A blow of {@link #KILL_BLOW} or more on anyone downed is their death ({@link #attack}). A downed
 * player whose head, body and arms are all above red on the wounds screen ({@link #TOO_HURT_FRACTION}, unbroken, there;
 * (0.18.68) as the screen shows them now, legs and feet left out: {@link #blocksRise}) holds sneak for {@link #RISE_TICKS} to get up by themselves
 * ({@link #RISING}, drawn by {@code CrawlPose}), at {@link #RISE_HEALTH}; the {@link #HOLD_HITS}th hit meanwhile knocks
 * them back down (Kingdoms' Unflinching: more, {@link WillSkill#holdHits}), as it breaks off a revive or Second Wind's
 * eating. Too wounded, or passed out, sneak gives up as before. The crippled (off their feet, not downed) are as they were.
 * <p>
 * Andy (2026-11-16): "players should also stay seated when recovering to their feet, and they can recover with blacked
 * limbs this way, it just takes longer." Sat against a wall ({@link DownedLie#satAgainst}), the wall lets even the too
 * wounded rise, over {@link #WALL_RISE_SLOW} times as long ({@link #RISE_LENGTH}); {@code WallSit} draws them pushing up
 * the wall to their feet, and sliding back down it if they let go.
 */
public final class Downed {
	/** On someone for the moment their wounds' death is let through (they gave up, or bled out): no save may turn it away. */
	public static final String FINISHING_TAG = "jaymospowers.finishing";
	/**
	 * Animals that never harm anything living: the owls (Andy, 2026-11-25: "owls should no longer finish downed players";
	 * 2026-12-07: "An owl killed me. they should never, only ever scavenge the already dead").
	 */
	public static final net.minecraft.tags.TagKey<net.minecraft.world.entity.EntityType<?>> SPARE_DOWNED =
		net.minecraft.tags.TagKey.create(net.minecraft.core.registries.Registries.ENTITY_TYPE, JaymosPowers.id("spare_downed"));
	/** A downed one's health: what mobs, fire and falls have left to take. */
	public static final float DOWNED_HEALTH = 6.0F;
	/**
	 * (0.15.33) A downed player's health instead (10 hearts; Andy: "dealing that much damage would kill them, not strictly
	 * 10 hits"): every blow takes it as damage, a player's too, and running it out is their death.
	 */
	public static final float DOWNED_PLAYER_HEALTH = 20.0F;
	/** How long a downed mob or tamed animal no player has hit lies there before getting back up (ticks), and the health it, or anyone brought round, gets up with (share of its most). */
	public static final int RECOVER_TICKS = 1200;
	public static final float RECOVER_HEALTH = 0.3F;
	/**
	 * Andy's survival picks (2026-12-21, "At least 3 points, and a short breath"): a player who gets up from being downed has
	 * at least this much health (an empty stomach's 30% was under 2), and for {@link #BREATH_TICKS} after their cuts don't
	 * bleed ({@link #breathing}, {@link WoundHold#share}): long enough to tie a bandage.
	 */
	public static final float RISE_FLOOR = 3.0F;
	public static final int BREATH_TICKS = 160;
	/** How long after a player's last hit a downed mob bleeds out (ticks), and how long a downed player crawls before passing out. */
	public static final int BLEED_OUT_TICKS = 2400;
	/** The player's hit that kills a downed mob outright (a downed player has {@link #DOWNED_PLAYER_HEALTH} instead). */
	public static final int MAX_WOUNDS = Downed.DOWNED_BLOWS;
	/** A player's blow on a downed body ({@link #blowLands}): the thud of the hit, and the body's own hurt cry. */
	static final float STRUCK_THUD_VOLUME = 0.9F, STRUCK_CRY_VOLUME = 1.0F;
	/**
	 * The share of downed mobs who drag themselves along (the rest lie still, flailing now and then), and (0.15.142) of
	 * downed people (Andy: "Humanoids should especially have a tendency to crawl away from the fight").
	 */
	public static final float CRAWLER_CHANCE = 0.5F, PERSON_CRAWLER_CHANCE = 0.85F;
	/** A crawling mob's pace, as a share of its walking speed (where it crawls to: {@link DownedCrawl}). */
	public static final double CRAWL_SPEED = 0.3;
	/** A downed player's crawl, slower than a crawl (share of speed lost), and passed out: none at all. */
	public static final double PLAYER_CRAWL_SLOW = -0.5, PASSED_OUT_SLOW = -1.0;
	/**
	 * (0.19.55) Andy liked Death Engine's crawl (ideas only: it's All Rights Reserved), where you only crawl well for the
	 * first moments. Going down, a downed one has {@link #ADRENALINE_TICKS} of adrenaline, crawling at
	 * {@link #ADRENALINE_SLOW} (a player) or {@link #ADRENALINE_PACE} times a mob's crawl; then their strength
	 * ({@link #strength}) fades steadily until they pass out at {@link #BLEED_OUT_TICKS}, the crawl slowing from
	 * {@link #PLAYER_CRAWL_SLOW} to {@link #SPENT_CRAWL_SLOW} (a mob's to {@link #SPENT_PACE} of its crawl). CrawlPose draws the
	 * strokes weakening with it.
	 */
	public static final int ADRENALINE_TICKS = 200;
	public static final double ADRENALINE_SLOW = -0.3, SPENT_CRAWL_SLOW = -0.85, ADRENALINE_PACE = 1.4, SPENT_PACE = 0.35;
	/**
	 * (0.21.49) A downed player who hasn't passed out can still work blocks with the main hand (doors, trapdoors, gates,
	 * buttons, levers, chests), as with an empty hand; items, attacks and powers stay dead. False: no use at all, as before.
	 */
	public static final boolean DOWNED_USE_BLOCKS = true;
	/** How long a downed player holds sneak to give up (ticks). */
	public static final int GIVE_UP_TICKS = 100;
	/** (0.18.5) A blow this hard (health points: three hearts) on anyone downed kills them outright. */
	public static final float KILL_BLOW = 6.0F;
	/**
	 * The weaker blow on anyone downed that kills them all the same, counted from when they went down ({@link #lastBlow});
	 * a player's blows on a downed mob are its wounds ({@link #MAX_WOUNDS}), the same three.
	 */
	public static final int DOWNED_BLOWS = 3;
	/**
	 * Andy (2026-11-22): "make the downed players and mobs go unconcious after a hit, then 3 hits while downed kills them,
	 * or any execution or unblockable (red) attack". A blow on someone already down lays them out cold for this long
	 * (ticks; sneak mashes them round sooner, a friend can still revive them). The blow that put them down doesn't count.
	 */
	public static final int HIT_OUT_TICKS = 20 * 30;
	/**
	 * Andy's survival picks (2026-12-21, "A blow on the downed knocks you out for 15 seconds, not 30"): how long a blow, or
	 * fire, on a downed player lays them out cold. Mobs keep {@link #HIT_OUT_TICKS}.
	 */
	public static final int PLAYER_HIT_OUT_TICKS = 20 * 15;
	/**
	 * Andy (2026-11-24): "falls and bleeding dont count, fire knocks unconcious instantly ... they die after burning for
	 * 6s". Anyone downed who burns passes out at the first touch of fire and dies once they've burned this long (ticks);
	 * put out for {@link #BURN_GAP} ticks and the count starts again.
	 */
	public static final int BURN_KILL_TICKS = 20 * 6, BURN_GAP = 40;
	/** (0.18.5) How long a downed player holds sneak to get up by themselves (ticks), and the share of their most health they rise with. */
	public static final int RISE_TICKS = 160;
	/** Sat against a wall too wounded to rise otherwise, the rise takes this many times as long. */
	public static final float WALL_RISE_SLOW = 2.0F;
	public static final float RISE_HEALTH = 0.3F;
	/** (0.18.5) The head, body or an arm (0.18.68: not legs or feet) this whole or less (the wounds screen's red) leaves a downed player too wounded to rise. */
	public static final float TOO_HURT_FRACTION = 0.25F;
	/** (0.18.5) The hit that breaks off a held action (rising, a revive, Second Wind's eating), before Unflinching. */
	public static final int HOLD_HITS = 2;
	/**
	 * (0.18.84) Andy: "Players see a black screen and can mash to wake faster." Andy (2026-11-13): presses count from the
	 * first, and it takes "closer to 3-5". Each press of sneak while knocked out takes an even share off what's left, so a
	 * knock-out of up to {@link #MASH_SHORT} ticks takes {@link #MASH_LEAST} presses, up to {@link #MASH_LONG} one more,
	 * and anything longer {@link #MASH_MOST}. The bar measures the whole knock-out, so it moves
	 * from the first press and as time passes. Not for a scene's black (a death turned away, a turning, the descent below:
	 * {@code Mortality.WAKE_LINE}), which runs its own time.
	 */
	public static final int MASH_LEAST = 3, MASH_MOST = 5, MASH_SHORT = 300, MASH_LONG = 1200;
	/** How often a downed player is reminded they can give up (ticks). */
	static final int HINT_TICKS = 20;
	/** (0.7.93) A revive: how long use is held to get them up (ticks), and how long before the bar shows (a tap is Kingdoms' disarm). */
	public static final int REVIVE_TICKS = 60, TAP_TICKS = 4;
	/**
	 * A Rider (Jaymo's Kingdoms' class, which tags them {@link #RIDER_TAG}) brings a downed horse round in this share of
	 * the time, and needs no treat for it.
	 */
	static final float RIDER_HORSE_REVIVE = 0.5F;
	static final String RIDER_TAG = "jaymoskingdoms.rider";
	/** Holding use repeats every 4 ticks: no repeat for this long and you've let go. */
	static final int REVIVE_GRACE = 8;
	/** How often (ticks) a held use comes again (vanilla's own right-click repeat). */
	static final int USE_REPEAT = 4;
	/** How far past your reach you may lean while reviving, and how often your hands work at it (a swing, a sound). */
	static final double REVIVE_SLACK = 0.5;
	static final int REVIVE_WORK_TICKS = 15;

	/** The scoreboard tag on everyone downed (what Kingdoms reads: it never compiles against Powers). */
	public static final String DOWNED_TAG = "jaymospowers_downed";
	/** The scoreboard tag on an NPC knocked unconscious (Kitchen holds its ragdoll limp while present). */
	public static final String KNOCKED_TAG = "jaymospowers_knocked_out";
	/** The scoreboard tag that lets anything else go down (Kingdoms puts it on its folk when they're hurt). */
	public static final String DOWNABLE_TAG = "jaymospowers_downable";
	/** Put on a downed one by someone else (Kingdoms' tending villagers): its next tick here gets it up. */
	public static final String REVIVE_TAG = "jaymospowers_revive";

	/**
	 * Someone downed: the game time they went down, shifted up one bit, the low bit set for a mob that crawls. Saved (they
	 * stay down through a reload or a relog) and synced to everyone (who draw them on the ground).
	 */
	public static final AttachmentType<Long> DOWNED = AttachmentRegistry.create(JaymosPowers.id("downed"),
		builder -> builder.persistent(Codec.LONG).syncWith(ByteBufCodecs.VAR_LONG.cast(), AttachmentSyncPredicate.all()));
	/** A downed one players have hit: when the last hit landed, shifted up 4 bits, with how many hits in the low bits. Saved. */
	public static final AttachmentType<Long> WOUNDS = AttachmentRegistry.create(JaymosPowers.id("downed_wounds"),
		builder -> builder.persistent(Codec.LONG));
	/** A downed player who has passed out (lies still, the screen darker). Saved, synced to everyone. */
	public static final AttachmentType<Boolean> OUT = AttachmentRegistry.create(JaymosPowers.id("downed_out"),
		builder -> builder.persistent(Codec.BOOL).syncWith(ByteBufCodecs.BOOL, AttachmentSyncPredicate.all()));
	/**
	 * (0.14.4) Knocked out for a while (too much poppy): when they come round (game time), shifted up one bit, the low bit set
	 * if they were down before it (they come round still down). Saved; (0.18.84) synced to the one knocked out, whose
	 * screen goes black ({@code DownedHud}).
	 */
	public static final AttachmentType<Long> KNOCKED = AttachmentRegistry.create(JaymosPowers.id("downed_knocked"),
		builder -> builder.persistent(Codec.LONG).syncWith(ByteBufCodecs.VAR_LONG.cast(), AttachmentSyncPredicate.all()));
	/**
	 * (0.15.130) A player who has died and not yet respawned (set as they die; the body that respawns starts without it).
	 * Saved, so one who quits on the death screen isn't taken for one stuck at no health ({@link #limbo}) when they're back.
	 */
	static final AttachmentType<Boolean> DIED = AttachmentRegistry.create(JaymosPowers.id("downed_died"),
		builder -> builder.persistent(Codec.BOOL));

	/**
	 * (0.18.5) A downed player getting up by themselves: the game time they started (sneak held). Synced to everyone (who
	 * draw them rising, {@code CrawlPose}); not saved.
	 */
	public static final AttachmentType<Long> RISING = AttachmentRegistry.create(JaymosPowers.id("downed_rising"),
		builder -> builder.syncWith(ByteBufCodecs.VAR_LONG.cast(), AttachmentSyncPredicate.all()));
	/** How long this rise takes (ticks), when it isn't {@link #RISE_TICKS} (up a wall, too wounded otherwise). Synced; not saved. */
	public static final AttachmentType<Integer> RISE_LENGTH = AttachmentRegistry.create(JaymosPowers.id("downed_rise_ticks"),
		builder -> builder.syncWith(ByteBufCodecs.VAR_INT.cast(), AttachmentSyncPredicate.all()));
	/**
	 * (0.18.5) Downed with an arm, leg or foot at red or worse as they fell. (0.18.68) No longer set or read (the downed
	 * health fills every part back up to the bruise line, so the wounds screen showed yellow while this said red); only
	 * cleared, off old saves.
	 */
	static final AttachmentType<Boolean> TOO_HURT = AttachmentRegistry.create(JaymosPowers.id("downed_too_hurt"),
		builder -> builder.persistent(Codec.BOOL));

	/** A downed player's slow crawl. */
	static final Identifier SLOW_ID = JaymosPowers.id("downed_slow");
	/** Revive and the downed's empty hands run before every other mod's right-click on them (trades, quests, pockets, carrying). */
	static final Identifier FIRST = JaymosPowers.id("downed_first");
	/** Going down is the last say on a death (every other mod's save comes first), and on a right-click on the downed. */
	static final Identifier LAST = JaymosPowers.id("downed_last");
	/** After Downed's verdict: a player dying flat is marked to lie ({@link DownedLie#markPlayer}). */
	static final Identifier LIE_PHASE = JaymosPowers.id("downed_lie");

	/** The phase its own clicks come in, before every other mod's. */
	public static Identifier firstPhase() {
		return FIRST;
	}

	/** (0.20.67) The death event's phase Downed decides in (others that must see its verdict order after it). */
	public static Identifier lastPhase() {
		return LAST;
	}

	/**
	 * What a tamed animal is brought round with, by its type's name: its own taming and breeding food. Anything tamed not
	 * here takes any food.
	 */
	static final Map<String, Set<String>> TREATS = Map.of(
		"wolf", Set.of("bone", "beef", "cooked_beef", "porkchop", "cooked_porkchop", "chicken", "cooked_chicken", "mutton", "cooked_mutton",
			"rabbit", "cooked_rabbit", "rotten_flesh"),
		"cat", Set.of("cod", "salmon"),
		"ocelot", Set.of("cod", "salmon"),
		"parrot", Set.of("wheat_seeds", "melon_seeds", "pumpkin_seeds", "beetroot_seeds", "torchflower_seeds", "pitcher_pod"),
		"horse", Set.of("golden_carrot", "golden_apple", "apple", "hay_block", "carrot", "wheat", "sugar"),
		"donkey", Set.of("golden_carrot", "golden_apple", "apple", "hay_block", "carrot", "wheat", "sugar"),
		"mule", Set.of("golden_carrot", "golden_apple", "apple", "hay_block", "carrot", "wheat", "sugar"),
		"llama", Set.of("hay_block", "wheat"),
		"trader_llama", Set.of("hay_block", "wheat"),
		"camel", Set.of("cactus"));

	/** The blow that put each down: whose kill it is when it dies (not saved; after a reload it dies unclaimed). */
	private static final Map<LivingEntity, DamageSource> FELLED_BY = new WeakHashMap<>();
	/** Weaker blows on each downed body: when they went down ({@link #since}) and how many since. */
	private static final Map<LivingEntity, long[]> BLOWS = new WeakHashMap<>();
	/** Each downed body burning: when it caught and when fire last hurt it (game time). */
	private static final Map<LivingEntity, long[]> BURNING = new WeakHashMap<>();
	/** Those being finished off just now (their death let through as it comes). */
	static final Set<LivingEntity> FINISHING = Collections.newSetFromMap(new WeakHashMap<>());
	/** A downed player → how long they've held sneak to give up (ticks). */
	private static final Map<UUID, Integer> GIVING_UP = new HashMap<>();

	/** (0.7.93) A player's use held on a downed one: since when, when use last came, how full the bar is, and whether it's over (use still swallowed till let go). */
	private static final class Revive {
		final LivingEntity body;
		final long start;
		long held;
		int ticks, hits;
		boolean begun, over;
		/** (0.21.39) Whether its bar has been carried on from the last hold on this body ({@link HoldProgress}). */
		boolean resumed;
		/**
		 * Andy (2026-11-20): "right click hold should always be drag, tap can loot. and shift should revive". Begun sneaking: a
		 * hold brings them round. Begun standing: a hold drags them ({@link Carry#liftDowned}), a tap takes what they hold.
		 */
		final boolean sneaking;
		/** Chosen from the body menu ({@link #reviveChosen}): it goes on with no sneak held. */
		boolean chosen;
		/** Told already, this hold, to get down on a knee first. */
		boolean toldKneel;

		Revive(LivingEntity body, long start, boolean sneaking) {
			this.body = body;
			this.start = start;
			this.held = start;
			this.sneaking = sneaking;
		}
	}

	/**
	 * (0.18.45) Told of every downed body a player gets back up (a revive, or smelling salts). Jaymo's Kingdoms adds one (by
	 * reflection) so the villager remembers who got them up, and says so.
	 */
	public static final List<BiConsumer<ServerPlayer, LivingEntity>> BROUGHT_ROUND_LISTENERS = new ArrayList<>();
	/**
	 * Told of every player who goes down from a blow, a fall, drowning or the like (the {@code DamageSource} that felled them):
	 * the nanites' Tock seals its host in when they black out (Andy's nanite suit pick a4).
	 */
	public static final List<BiConsumer<ServerPlayer, DamageSource>> WENT_DOWN_LISTENERS = new ArrayList<>();
	/**
	 * Andy (2026-12-15, pick f1: the revive fed a vegetarian his raw beef): what a downed one won't be fed. Kingdoms adds its
	 * own (MCA's vegetarians and meat).
	 */
	public static final List<java.util.function.BiPredicate<LivingEntity, ItemStack>> REFUSES_FOOD = new ArrayList<>();

	/**
	 * Uses on a body that another mod takes for its own, so no drag, revive or body menu starts from them: Kingdoms adds the
	 * lasso's (Andy, 2026-11-20, hogtying: "way too many prompts", the drag's bar came up under the tying's).
	 */
	public static final List<java.util.function.BiPredicate<Player, Entity>> CLAIMED_USES = new ArrayList<>();

	/** Whether another mod takes {@code player}'s use on {@code entity} for its own ({@link #CLAIMED_USES}). */
	public static boolean claimed(Player player, Entity entity) {
		for (java.util.function.BiPredicate<Player, Entity> check : CLAIMED_USES) {
			if (check.test(player, entity)) {
				return true;
			}
		}
		return false;
	}

	/**
	 * Revive chosen from the body menu ({@link com.jaymospowers.core.BodyMenu}): one tick of it, as a sneak + hold of use
	 * would be, with nothing held. True while it goes on.
	 */
	public static boolean reviveChosen(ServerPlayer player, LivingEntity body) {
		if (!isDowned(body) || isDowned(player)) {
			return false;
		}
		long now = player.level().getGameTime();
		Revive r = REVIVING.get(player.getUUID());
		if (r == null || r.body != body || !r.chosen) {
			// (from the menu: no tap to wait out)
			r = new Revive(body, now - TAP_TICKS, true);
			r.chosen = true;
			REVIVING.put(player.getUUID(), r);
		}
		if (r.over) {
			return false;
		}
		r.held = now;
		return true;
	}

	/**
	 * (0.21.39) A revive's job in {@link HoldProgress}: this body, this time down (a bar left half full stays with that
	 * downing, not the next).
	 */
	static String reviveJob(LivingEntity body) {
		return "revive:" + body.getUUID() + ":" + since(body);
	}

	/** Player → their revive. Not saved. */
	private static final Map<UUID, Revive> REVIVING = new HashMap<>();

	/**
	 * Server: {@code player} is still holding the use that began on {@code entity} while it was down (a revive, a drag, a tap
	 * not yet let go), even if they're up now. Carry won't take that hold for a lift (Andy, 2026-11-20: "i revived then
	 * instantly tossed her, no struggle to pickup at all").
	 */
	public static boolean handOn(Player player, Entity entity) {
		Revive r = REVIVING.get(player.getUUID());
		return r != null && r.body == entity;
	}

	/** (0.18.5) A downed player getting up by themselves: how far along, the hits taken, and knocked back (sneak let go first). */
	private static final class Rise {
		int ticks, hits, length = RISE_TICKS;
		boolean knocked;
		/** (Andy, 2026-12-16) Hoisted up by limbs of their own (core/limbs/LimbLift): the limbs plant while held, then lift. */
		boolean lifted;
	}

	/**
	 * (0.21.39) Let go part way up: how long the drop back to the ground takes (ticks, as {@code CrawlPose.SINK_TICKS}
	 * draws it), and how long after the body hits the ground before they can try again (Andy: "unable to restart the
	 * getup until a second after you hit the ground").
	 */
	static final int SINK_TICKS = 7, SINK_WAIT = 20;
	/** (0.21.39) Dust thrown up as a body thuds down: puffs and spread for a man-sized body (more for a bigger one). */
	static final int THUD_DUST = 6;
	static final double THUD_SPREAD = 0.3;
	/** (0.21.39) Downed player → when their sunk body hits the ground (game time); dust then, and the wait after. Not saved. */
	private static final Map<UUID, Long> SINKING = new HashMap<>();

	/** (0.18.5) Downed player → their rise. Not saved. */
	private static final Map<UUID, Rise> RISES = new HashMap<>();
	/** Knocked-out players holding sneak: a press is sneak coming down, and held on it counts as steady presses ({@link com.jaymospowers.core.HeldMash}). Not saved. */
	private static final com.jaymospowers.core.HeldMash MASH_HELD = new com.jaymospowers.core.HeldMash();
	/** Knocked-out player → how long their knock-out was in all (ticks), for the presses it takes and the bar. Not saved. */
	private static final Map<UUID, Integer> MASH_LENGTH = new HashMap<>();
	/** Downed players whose own time runs fast (Chrono's Time Bloom, {@link #timeMend}): the game time they last were. */
	private static final Map<UUID, Long> HASTENED = new HashMap<>();
	/** Downed players whose parts time has mended: they rise with what those parts hold, as from a rest in bed. */
	private static final Set<UUID> TIME_MENDED = new java.util.HashSet<>();

	private Downed() {
	}

	static void register() {
		// last: every other save (Darktide's shade, Xenoform, a Z Fighter's spar, Kingdoms' Last Stand...) goes first
		ServerLivingEntityEvents.ALLOW_DEATH.addPhaseOrdering(Event.DEFAULT_PHASE, LAST);
		ServerLivingEntityEvents.ALLOW_DEATH.register(LAST, (entity, source, amount) -> {
			if (!(entity.level() instanceof ServerLevel level) || FINISHING.contains(entity)) {
				return true;
			}
			// Non-lethal blunt knockout on an NPC: knock them out cold (ragdoll + sleep Zs) instead of killing
			if (!isDowned(entity) && Knockout.nonLethalHit(entity, source) && (downable(entity) || stunnable(entity))) {
				entity.setHealth(Math.min(DOWNED_HEALTH, entity.getMaxHealth()));
				if (knockOut(level, entity, Knockout.npcTicks(level.getRandom()), true, "message.jaymospowers.downed.knocked_out", true,
					source.getSourcePosition())) {
					level.playSound(null, entity.getX(), entity.getEyeY(), entity.getZ(), SoundEvents.PLAYER_ATTACK_KNOCKBACK, SoundSource.NEUTRAL, 0.9F, 0.7F);
					return false;
				}
			}
			// (gore 6) vaporized: a gib, unmade where it stands (downed or not), never downed
			boolean vaporized = com.jaymospowers.core.Vaporize.takes(entity, source, amount, Wounds.landed(entity, source));
			if (isDowned(entity)) {
				// (a mob, fire, a fall, the void: they die as anyone would, body and all; no second downing)
				// ((0.20.26) what downed them is the cause the death is rolled on, Mortality)
				Mortality.felled(entity, FELLED_BY.get(entity));
				// (Andy, 2026-11-18: a downed pillager burning to death "pops into the air when it dies because it defaults back
				// to standing") whatever ends them, the body starts lying where and how they lay
				DownedLie.markBody(entity);
				forget(entity);
				return true;
			}
			if (vaporized || BrainShot.killed(entity) || !downable(entity) || !spared(entity, source)) {
				return true;
			}
			// (gore 4) split head to toe by a blow that wasn't killing (Dismember ends them a tick later): a gib, nothing
			// to get up; Rubber-folk go down and mend, as from a halving
			if (Dismember.cleft(entity)) {
				if (!Dismember.rubber(entity)) {
					return true;
				}
				goDown(level, entity, source, false);
				Dismember.split(entity);
				return false;
			}
			// (gore 4) split head to toe: a gib, nothing left to get up (Rubber-folk go down and mend, as from a halving)
			if (Dismember.splitHeadToToe(entity, source, amount, null)) {
				if (!Dismember.rubber(entity)) {
					return true;
				}
				goDown(level, entity, source, false);
				Dismember.split(entity);
				return false;
			}
			// (0.20.67) blown apart by a blast, by how close it was: nothing left to get up either
			if (com.jaymospowers.core.BlastGore.gibs(entity, source, amount)) {
				if (!Dismember.rubber(entity) || !com.jaymospowers.core.BlastGore.tearLimbs(entity, source)) {
					return true;
				}
				// (Rubber-folk: every limb gone but the head kept; they mend as from a halving, with a swallow in time)
				goDown(level, entity, source, false);
				Dismember.split(entity);
				return false;
			}
			// (0.20.61) cut in half at the waist: nothing left to get up, as with a beheading
			if (Dismember.halve(entity, source, amount, null)) {
				if (entity instanceof ServerPlayer && !Dismember.rubber(entity)) {
					// (Andy, 2026-11-14: "drag myself along ... even for a little after the torso is severed") a player cut in
					// two lies on the upper half and may drag it by the arms, till the bleed-out ends them (Dismember#halvedDown)
					goDown(level, entity, source, false);
					Dismember.halvedDown(entity, source);
					return false;
				}
				if (!Dismember.rubber(entity)) {
					return true;
				}
				// (Andy: Rubber-folk survive it, if they swallow something in time)
				goDown(level, entity, source, false);
				Dismember.split(entity);
				return false;
			}
			// (Andy, 2026-11-16) a hit that would have killed a humanoid takes a part off; a head (half the time) ends them
			int lethal = Dismember.lethalPart(entity, source, Wounds.landed(entity, source));
			// (a head taken off or crushed in ends them)
			if ((lethal & ~Dismember.LETHAL_CRUSH) == Dismember.HEAD) {
				Dismember.lethalSever(entity, lethal, source);
				return true;
			}
			goDown(level, entity, source, false);
			Dismember.lethalSever(entity, lethal, source);
			// a zombie downed by an ordinary blow gets back up (fifth edition's Undead Fortitude)
			UndeadFortitude.downed(entity, source);
			return false;
		});
		// (Andy, 2026-11-18) a player who dies lying flat (crawling, crippled, under a low ceiling; the downed are marked as
		// they're finished) starts their body lying too: after every save, so only a death that goes through is marked
		ServerLivingEntityEvents.ALLOW_DEATH.addPhaseOrdering(LAST, LIE_PHASE);
		ServerLivingEntityEvents.ALLOW_DEATH.register(LIE_PHASE, (entity, source, amount) -> {
			if (entity instanceof Player player && entity.level() instanceof ServerLevel) {
				DownedLie.markPlayer(player);
			}
			return true;
		});
		// (and a mark their body didn't use isn't kept for their next death)
		net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents.AFTER_RESPAWN.register((oldPlayer, newPlayer, alive) -> DownedLie.clearBody(newPlayer));
		ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> {
			if (source.getEntity() instanceof Mob attacker && attacker.getType().builtInRegistryHolder().is(SPARE_DOWNED)) {
				// (Andy, 2026-12-07) owls "only ever scavenge the already dead": no blow of theirs lands on the living
				if (attacker.getTarget() == entity) {
					attacker.setTarget(null);
				}
				return false;
			}
			// (Andy, 2026-11-18) a crushing blow (a mutant's slam) on the downed: "theres just simply no place else for that
			// force to go, so obviously they get gibbed"; knocked out cold or not
			boolean crushed = isDowned(entity) && com.jaymospowers.core.BlastGore.crushedNow(entity);
			if (isDowned(entity) && source.is(DamageTypeTags.IS_FIRE) && entity.level() instanceof ServerLevel level
				&& burns(level, entity, source)) {
				return false;
			}
			if (isDowned(entity) && Knockout.nonLethalHit(entity, source) && entity.level() instanceof ServerLevel level) {
				if (!outCold(entity)) {
					entity.removeAttached(WOUNDS);
					knockOut(level, entity, Knockout.npcTicks(level.getRandom()), true, "message.jaymospowers.downed.knocked_out", true,
						source.getSourcePosition());
					level.playSound(null, entity.getX(), entity.getEyeY(), entity.getZ(), SoundEvents.PLAYER_ATTACK_KNOCKBACK, SoundSource.NEUTRAL, 0.9F, 0.7F);
				}
				return false;
			}
			if (isDowned(entity) && !FINISHING.contains(entity) && attack(source) && (!outCold(entity) || crushed)
				&& (amount >= KILL_BLOW || lastBlow(entity) || red(source))
				&& !source.is(DamageTypeTags.BYPASSES_INVULNERABILITY) && entity.level() instanceof ServerLevel level) {
				boolean burst = crushed && com.jaymospowers.core.BlastGore.gibs(entity, source, amount);
				if (burst && Dismember.rubber(entity) && com.jaymospowers.core.BlastGore.tearLimbs(entity, source)) {
					// (Rubber-folk: every limb gone but the head kept; they stay down to mend, as from a blast)
					Dismember.split(entity);
					return false;
				}
				// (0.18.5) three hearts or more on the downed: that's the end of them
				FELLED_BY.put(entity, source);
				// (the blow still lands with its thud; the death cry is its own)
				if (!(entity instanceof Player)) {
					blowLands(level, entity, source, false);
				}
				// (Andy, 2026-11-19) a player's finishing blow to the head takes it off or crushes it before they die, so the
				// death is a beheading: no reviving it, a reincarnation (Mortality)
				boolean headGone = !burst && Dismember.playerHeadBlow(entity, source, Wounds.landed(entity, source));
				finish(level, entity);
				// (Andy, 2026-11-16) the killing hit takes a part off the body (a burst one has none left to take)
				if (entity.isDeadOrDying() && !burst && !headGone) {
					Dismember.lethalBlow(entity, source, null);
				}
				return false;
			}
			if (isDowned(entity) && source.is(DamageTypeTags.IS_EXPLOSION) && entity.level() instanceof ServerLevel) {
				// (Andy, 2026-11-24) "blasts on downed enemies should blow limbs off", whether or not the blow is a wound
				com.jaymospowers.core.BlastGore.downedBlast(entity, source, amount);
			}
			if (!isDowned(entity) || source.is(DamageTypeTags.BYPASSES_INVULNERABILITY) || !(source.getEntity() instanceof Player)
				|| entity instanceof Player || outCold(entity)) {
				// ((0.18.84) and on one knocked out from standing, unhurt: blows land as on anyone awake)
				// (mobs, fire, falls: real harm, out of what's left; (0.15.33) on a downed player, a player's blow too)
				return true;
			}
			// a player's blow (or arrow) on a downed mob: a wound, the tenth kills
			if (entity.level() instanceof ServerLevel level) {
				wound(level, entity, source);
			}
			return false;
		});
		// (0.18.5) a hit breaks off a held action: rising, a revive, Second Wind's eating
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, base, taken, blocked) -> {
			if (taken > 0.0F && attack(source) && entity.isAlive() && isDowned(entity) && !outCold(entity)
				&& entity.level() instanceof ServerLevel level && level.getGameTime() != since(entity)) {
				blowLanded(entity);
				hitOut(level, entity);
			}
			if (entity instanceof ServerPlayer player && taken > 0.0F && attack(source) && player.isAlive()) {
				struck(player);
			}
		});
		UseEntityCallback.EVENT.addPhaseOrdering(FIRST, Event.DEFAULT_PHASE);
		UseEntityCallback.EVENT.register(FIRST, Downed::onUseEntity);
		// bled dry: the brink and the coma ({@link BleedComa})
		BleedComa.register();
		// and whatever right-click on a downed mob nobody else took (Kingdoms takes a guard's weapons) does nothing: no
		// trading with a downed villager, no saddling a downed horse
		UseEntityCallback.EVENT.addPhaseOrdering(Event.DEFAULT_PHASE, LAST);
		UseEntityCallback.EVENT.register(LAST, (player, world, hand, entity, hit) ->
			// ((0.15.98) and a click on a downed player, sneaking or not, is a drag's or a revive's hold, not a bow drawn or a meal eaten)
			(entity instanceof Mob || entity instanceof Player) && isDowned(entity)
				? InteractionResult.SUCCESS
				: InteractionResult.PASS);
		// a downed player's hands are gone slack: no attacking, using, building or breaking
		AttackEntityCallback.EVENT.register((player, level, hand, entity, hit) -> isDowned(player) ? InteractionResult.FAIL : InteractionResult.PASS);
		AttackBlockCallback.EVENT.register((player, level, hand, pos, direction) -> isDowned(player) ? InteractionResult.FAIL : InteractionResult.PASS);
		// (0.21.49) Andy: "while downed, you cannot interact with doors or other right-clickable things". A downed player who is
		// still awake works blocks again (doors, trapdoors, gates, buttons, levers, chests), with the main hand only and never
		// with what it holds: first every other mod's say (locks, lockpicking, knowledge gates), then, last, the block's own
		// empty-hand use. Passed out or knocked out, nothing.
		UseBlockCallback.EVENT.addPhaseOrdering(FIRST, Event.DEFAULT_PHASE);
		UseBlockCallback.EVENT.register(FIRST, (player, level, hand, hit) -> {
			if (!isDowned(player)) {
				return InteractionResult.PASS;
			}
			// (0.15.49) lying face down, use lands on the ground: Second Wind's eating still counts ({@link SelfRevive})
			InteractionResult eat = SelfRevive.use(player, hand);
			if (eat != null) {
				return eat;
			}
			// and the struggle up with a healing item, too hurt to rise ({@link HealStruggle})
			InteractionResult heal = HealStruggle.use(player, hand);
			if (heal != null) {
				return heal;
			}
			// (Andy, 2026-12-09) and anyone's eating or drinking, lying there ({@link DownedEating})
			InteractionResult bite = DownedEating.use(player, hand);
			if (bite != null) {
				return bite;
			}
			// (Andy's survival picks, 2026-12-21) and dressing their own wounds ({@link Treatment#downedUse})
			InteractionResult dress = Treatment.downedUse(player, hand);
			if (dress != null) {
				return dress;
			}
			return DOWNED_USE_BLOCKS && hand == InteractionHand.MAIN_HAND && awake(player) ? InteractionResult.PASS : InteractionResult.FAIL;
		});
		UseBlockCallback.EVENT.addPhaseOrdering(Event.DEFAULT_PHASE, LAST);
		UseBlockCallback.EVENT.register(LAST, (player, level, hand, hit) -> {
			if (!isDowned(player) || !DOWNED_USE_BLOCKS || hand != InteractionHand.MAIN_HAND || !awake(player)) {
				// (anyone not down, or the FIRST phase's FAIL already ended it for the off hand and the passed out)
				return InteractionResult.PASS;
			}
			if (level.isClientSide()) {
				// (SUCCESS on the client sends the click without predicting it, nor using the held item: the server decides)
				return InteractionResult.SUCCESS;
			}
			// (0.21.49) a struggle, then the block as if the hand were empty; a bed hauls them into it ({@link DownedStruggle})
			return player instanceof ServerPlayer server && level instanceof ServerLevel world
				? DownedStruggle.use(server, world, hit) : InteractionResult.FAIL;
		});
		UseItemCallback.EVENT.register((player, level, hand) -> {
			if (!isDowned(player)) {
				return InteractionResult.PASS;
			}
			// (0.15.49) but Second Wind's eating to rise ({@link SelfRevive})
			InteractionResult eat = SelfRevive.use(player, hand);
			if (eat == null) {
				// and the struggle up with a healing item ({@link HealStruggle})
				eat = HealStruggle.use(player, hand);
			}
			if (eat == null) {
				// (Andy, 2026-12-09: "I also died here because i couldnt eat the food while downed") anyone's bite ({@link DownedEating})
				eat = DownedEating.use(player, hand);
			}
			if (eat == null) {
				// (Andy's survival picks, 2026-12-21) dressing their own wounds ({@link Treatment#downedUse})
				eat = Treatment.downedUse(player, hand);
			}
			return eat != null ? eat : InteractionResult.FAIL;
		});
		PlayerBlockBreakEvents.BEFORE.register((level, player, pos, state, blockEntity) -> !isDowned(player));
		// (0.15.31) and no powers: every check that asks whether a player's power keys are live says no
		Powers.addSilencer(Downed::isDowned);
		ServerTickEvents.END_SERVER_TICK.register(server -> {
				limbo(server);
				players(server);
				revives(server);
				DownedLie.tickPropped();
			});
			// the body that comes back is whole and on its feet (out of the End, still down if they went in down)
			ServerPlayerEvents.AFTER_RESPAWN.register((oldPlayer, newPlayer, alive) -> {
				if (!alive) {
					forget(newPlayer);
				} else if (!isDowned(newPlayer)) {
					newPlayer.removeTag(DOWNED_TAG);
				}
				HeartCrystals.onRespawn(newPlayer);
			});
			ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (entity instanceof ServerPlayer) {
				entity.setAttached(DIED, true);
			}
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			REVIVING.clear();
			GIVING_UP.clear();
			RISES.clear();
			SINKING.clear();
			MASH_HELD.clear();
			MASH_LENGTH.clear();
		});
	}

	// ---- queries (both sides: the attachment is synced) ------------------------------------------------------------------

	public static boolean isDowned(Entity entity) {
		return entity.hasAttached(DOWNED);
	}

	/** Whether this downed mob drags itself along (rather than lying still). */
	public static boolean crawls(Entity entity) {
		Long downed = entity.getAttached(DOWNED);
		return downed != null && (downed & 1L) != 0L;
	}

	/** The game time it went down. */
	public static long since(Entity entity) {
		Long downed = entity.getAttached(DOWNED);
		return downed == null ? 0L : downed >> 1;
	}

	/**
	 * (0.18.84) Knocked out from standing (a rock, too much poppy), not downed by their wounds: no three-heart blow ends
	 * them and a player's blows are real harm, as on anyone. Server side.
	 */
	public static boolean outCold(Entity entity) {
		Long knocked = entity.getAttached(KNOCKED);
		return knocked != null && (knocked & 1L) == 0L;
	}

	/**
	 * (0.19.55) How much strength a downed one has left (1 down to 0): full through the {@link #ADRENALINE_TICKS} after
	 * going down, then fading steadily to nothing at {@link #BLEED_OUT_TICKS} (when a player passes out). 0 passed out or
	 * knocked out; 1 if not downed. Both sides (it's read from the synced time they went down).
	 */
	public static float strength(Entity entity) {
		return strength(entity, entity.level().getGameTime() - since(entity));
	}

	/** (0.19.55) As {@link #strength(Entity)}, {@code down} ticks after going down. */
	public static float strength(Entity entity, float down) {
		if (!isDowned(entity)) {
			return 1.0F;
		}
		if (passedOut(entity) || entity.hasAttached(KNOCKED)) {
			return 0.0F;
		}
		if (down <= ADRENALINE_TICKS) {
			return 1.0F;
		}
		float clock = net.minecraft.util.Mth.clamp(1.0F - (down - ADRENALINE_TICKS) / (float) (BLEED_OUT_TICKS - ADRENALINE_TICKS), 0.0F, 1.0F);
		Float share = entity.getAttached(com.jaymospowers.core.blood.BleedOut.DOWN_SHARE);
		if (share == null) {
			return clock;
		}
		// (Dege's pick: the crawl slows and the red edge closes in by the Bleeding out meter, to nothing at 30%; one who isn't
		// bleeding, a player with every cut bound, still fades on the clock)
		float out = com.jaymospowers.core.blood.BleedOut.OUT_SHARE;
		float blood = net.minecraft.util.Mth.clamp((share - out) / (1.0F - out), 0.0F, 1.0F);
		return !(entity instanceof Player) || Bleeding.bleeding(entity) != 0 ? blood : Math.min(clock, blood);
	}

	/**
	 * Dege (2026-12-12): "they should pass out and not be able to crawl at 30%". Downed, with no more than
	 * {@code BleedOut.OUT_SHARE} of their blood left: out cold, and nothing but a revive (or smelling salts) brings them
	 * round. Both sides.
	 */
	public static boolean drained(Entity entity) {
		return isDowned(entity) && com.jaymospowers.core.blood.BleedOut.downShare(entity) <= com.jaymospowers.core.blood.BleedOut.OUT_SHARE;
	}

	/** (0.19.55) Still in the first rush of adrenaline after going down (the quick crawl). */
	public static boolean adrenaline(Entity entity) {
		return isDowned(entity) && !passedOut(entity) && entity.level().getGameTime() - since(entity) <= ADRENALINE_TICKS;
	}

	/** (0.19.55) A downed mob's crawl pace: a share of {@link #CRAWL_SPEED}, quick on adrenaline, fading with its strength. */
	public static double crawlPace(Entity entity) {
		return CRAWL_SPEED * (adrenaline(entity) ? ADRENALINE_PACE : net.minecraft.util.Mth.lerp(strength(entity), SPENT_PACE, 1.0));
	}

	/**
	 * (0.21.49) Holds a resting downed player's clock (every second) just past their adrenaline: their strength stays and
	 * they don't bleed out toward passing out ({@link DownedStruggle}).
	 */
	static void holdClock(ServerPlayer player, long now) {
		Long downed = player.getAttached(DOWNED);
		if (downed != null && now % 20 == 0) {
			player.setAttached(DOWNED, (now - ADRENALINE_TICKS - 1) << 1 | (downed & 1L));
		}
	}

	/**
	 * Andy (2026-11-17): "bloom will wake them faster as they heal". A downed player's own time run fast, this tick (Chrono's
	 * Time Bloom, and Overclock's quicker mending): their most hurt part mends {@code amount} (a bed's mend, {@link
	 * DownedStruggle}) and the bleed-out clock holds; with {@code hasten} (the Bloom) a passed-out one comes round and a
	 * rise started now takes half as long. They rise with what the mended parts hold. Server side; nothing for one who isn't down.
	 */
	public static void timeMend(ServerPlayer player, float amount, boolean hasten) {
		if (!isDowned(player) || player.hasAttached(KNOCKED)) {
			return;
		}
		long now = player.level().getGameTime();
		if (hasten && passedOut(player)) {
			wake(player, false);
		}
		if (now - since(player) > ADRENALINE_TICKS) {
			// (held past the rush only: one still on adrenaline keeps it)
			holdClock(player, now);
		}
		if (amount > 0.0F && DownedStruggle.mendWorst(player, amount)) {
			TIME_MENDED.add(player.getUUID());
		}
		if (hasten) {
			HASTENED.put(player.getUUID(), now);
		}
	}

	/** Whether {@code player}'s time ran fast last tick or this one ({@link #timeMend}). */
	private static boolean hastened(ServerPlayer player, long now) {
		Long at = HASTENED.get(player.getUUID());
		return at != null && now - at <= 1L;
	}

	/** A downed player who has passed out. */
	public static boolean passedOut(Entity entity) {
		return entity.hasAttached(OUT);
	}

	/**
	 * (0.21.49) Down but awake: not passed out and not knocked out. Only then can a downed player still work blocks
	 * ({@link #DOWNED_USE_BLOCKS}). Both sides for the player themselves (OUT is synced to all, KNOCKED to its owner).
	 */
	public static boolean awake(Entity entity) {
		return !passedOut(entity) && !entity.hasAttached(KNOCKED);
	}

	/**
	 * (0.15.89) In water, or floating just over it (a limp body bobbing at the surface): a downed player here can't swim
	 * and floats limp ({@code DownedKeysMixin}, {@code KitchenCompat.registerRagdollHolds}).
	 */
	public static boolean adrift(Entity entity) {
		return entity.isInWater() || entity.level().getFluidState(entity.blockPosition().below()).is(net.minecraft.tags.FluidTags.WATER)
			&& entity.level().getFluidState(entity.blockPosition()).isEmpty() && !entity.onGround();
	}

	/**
	 * Whether the blow coming is the {@link #DOWNED_BLOWS}th on anyone downed since they went down (the weaker ones that
	 * landed are counted by {@link #blowLanded}), which kills as a {@link #KILL_BLOW} does. Andy (2026-11-23), cut down on
	 * the ground in a fight: "either one blow of 3 hearts or more, or 3 weaker blows total, not this infinite cap."
	 */
	private static boolean lastBlow(LivingEntity entity) {
		long[] had = BLOWS.get(entity);
		return had != null && had[0] == since(entity) && had[1] >= DOWNED_BLOWS - 1;
	}

	/**
	 * A red blow (too heavy to parry: {@link com.jaymospowers.fight.Unparryable#TAG} on whoever swung or shot it),
	 * which kills anyone downed at once.
	 */
	private static boolean red(DamageSource source) {
		String tag = com.jaymospowers.fight.Unparryable.TAG;
		return source.getEntity() != null && source.getEntity().entityTags().contains(tag)
			|| source.getDirectEntity() != null && source.getDirectEntity().entityTags().contains(tag);
	}

	/** A blow on someone downed and still awake lays them out cold ({@link #hitOutTicks}). */
	private static void hitOut(ServerLevel level, LivingEntity entity) {
		if (awake(entity)) {
			knockOut(level, entity, hitOutTicks(entity), false, "message.jaymospowers.downed.hit_out");
		}
	}

	/**
	 * Fire on someone downed ({@link #BURN_KILL_TICKS}): the first touch lays them out cold, and once they've burned that
	 * long it's their death. True if it killed them (the fire's harm is then not dealt again).
	 */
	private static boolean burns(ServerLevel level, LivingEntity entity, DamageSource source) {
		if (FINISHING.contains(entity) || entity.fireImmune() || entity.hasEffect(net.minecraft.world.effect.MobEffects.FIRE_RESISTANCE)
			|| entity instanceof Player player && (player.isCreative() || player.isSpectator())) {
			return false;
		}
		long now = level.getGameTime();
		long[] had = BURNING.get(entity);
		if (had == null || now - had[1] > BURN_GAP) {
			had = new long[] {now, now};
			BURNING.put(entity, had);
		}
		had[1] = now;
		if (now - had[0] >= BURN_KILL_TICKS) {
			BURNING.remove(entity);
			FELLED_BY.put(entity, source);
			finish(level, entity);
			return true;
		}
		if (awake(entity)) {
			knockOut(level, entity, hitOutTicks(entity), false, "message.jaymospowers.downed.burn_out");
		}
		return false;
	}

	/** How long a blow or fire on {@code entity}, downed, lays it out cold: a player {@link #PLAYER_HIT_OUT_TICKS}, else {@link #HIT_OUT_TICKS}. */
	private static int hitOutTicks(LivingEntity entity) {
		return entity instanceof Player ? PLAYER_HIT_OUT_TICKS : HIT_OUT_TICKS;
	}

	/** A weaker blow landed on someone downed: counted toward {@link #lastBlow}. */
	private static void blowLanded(LivingEntity entity) {
		long since = since(entity);
		long[] had = BLOWS.get(entity);
		BLOWS.put(entity, new long[] {since, had != null && had[0] == since ? had[1] + 1 : 1});
	}

	/** It's being finished off now (an execution), which nothing should save it from. */
	public static boolean finishing(Entity entity) {
		return FINISHING.contains(entity);
	}

	/** (0.18.5) A blow someone or something dealt (a swing, an arrow, a bite, a blast), not fire, a fall, hunger or drowning. */
	public static boolean attack(DamageSource source) {
		return source.getEntity() != null || source.getDirectEntity() != null || source.is(DamageTypeTags.IS_EXPLOSION);
	}

	/**
	 * (0.18.68) The part that keeps a downed player from rising: the head, body or an arm at red or worse on the wounds
	 * screen ({@link #TOO_HURT_FRACTION}), broken, or gone; null if none does. Andy (2026-10-30): "you should still be able
	 * to get up if your arms torso and head arent red", so legs and feet don't count, and it's what the screen shows now.
	 */
	public static @Nullable BodyPart blocksRise(LivingEntity entity) {
		BodyPlan plan = BodyPlan.of(entity);
		if (plan == null || plan == BodyPlan.SIMPLE) {
			return null;
		}
		// (0.20.110) on adrenaline only the head and body hold them down
		boolean arms = !Adrenaline.active(entity);
		for (int i = 0; i < plan.size(); i++) {
			BodyPart part = plan.part(i);
			boolean counts = part.vital() || arms && (part == BodyPart.LEFT_ARM || part == BodyPart.RIGHT_ARM);
			if (counts && (Wounds.isBroken(entity, part) || Wounds.fraction(entity, part) <= TOO_HURT_FRACTION)) {
				return part;
			}
		}
		return null;
	}

	/** How long {@code entity}'s rise takes (ticks): {@link #RISE_TICKS}, or longer up a wall ({@link #RISE_LENGTH}). */
	public static int riseTicks(Entity entity) {
		return entity.getAttachedOrElse(RISE_LENGTH, RISE_TICKS);
	}

	/** (0.18.5) Whether this downed player is too wounded to get up by themselves ({@link #blocksRise}). */
	public static boolean tooHurt(LivingEntity entity) {
		return blocksRise(entity) != null;
	}

	/**
	 * Andy (2026-11-14): "it still said i could get to my feet, and animated a struggle. the struggles should make sense
	 * dependent on the context". Nothing to stand on: a leg gone with no cane, crutch or fitted leg, both gone, or both
	 * broken off adrenaline ({@link Breaks#crawlOnly}). Coming round is then pulling themselves together where they lie
	 * (a push up onto the arms, never onto the feet), and they crawl on after it. Both sides (all of it is synced).
	 */
	public static boolean standless(Entity entity) {
		return Breaks.crawlOnly(entity);
	}

	/** {@code key}, or its {@code _crawl} form (no feet in it) for one with nothing to stand on ({@link #standless}). */
	public static String feet(Entity entity, String key) {
		return standless(entity) ? key + "_crawl" : key;
	}

	/** The Parthenon's works have the shape of a man and nothing else of one: they run till they stop, and are never hurt and down, or out cold. */
	private static boolean scrap(LivingEntity entity) {
		return entity instanceof com.jaymospowers.power.zfighter.parthenon.IronCopy || entity instanceof com.jaymospowers.power.zfighter.parthenon.LampSoldier;
	}

	/**
	 * Whether the blow that would kill {@code entity} downs it instead: a player (not creative or spectator), (0.15.41) any
	 * humanoid ({@link BodyPlan#HUMANOID}: villagers, folk, illagers, witches, piglins, zombies, skeletons...), one of
	 * Kingdoms' folk ({@link #DOWNABLE_TAG}), or a tamed animal. Never a boss.
	 */
	public static boolean downable(LivingEntity entity) {
		if (entity instanceof Player player) {
			return !player.isCreative() && !player.isSpectator();
		}
		BodyPlan plan = BodyPlan.of(entity);
		if (!(entity instanceof Mob) || plan == null
			// (snow doesn't lie wounded: it melts or falls apart)
			|| entity instanceof net.minecraft.world.entity.animal.golem.SnowGolem || scrap(entity)) {
			return false;
		}
		// (0.15.41) Andy: "ALL HUMANOIDS go down, if they werent decapitated or otherwise prevented from the downstate"
		if (plan == BodyPlan.HUMANOID || entity instanceof Villager || entity.entityTags().contains(DOWNABLE_TAG)) {
			return true;
		}
		return entity instanceof TamableAnimal tame && tame.isTame() || entity instanceof AbstractHorse horse && horse.isTamed();
	}

	/**
	 * Whether this blow leaves anything to get up: not one that ignores invulnerability, nor a beheading (or a body already
	 * headless). And a totem in hand, worn or carried (WornTotems) is left to do its work (this event comes before it).
	 */
	static boolean spared(LivingEntity entity, DamageSource source) {
		// ((survival picks) Andy: "the only time you arent downed is if a hit does enough damage to your head while you are
		// standing": a blow that blacked out the head, Wounds#headKilled)
		return !source.is(DamageTypeTags.BYPASSES_INVULNERABILITY) && !source.is(Dismember.DECAPITATION) && !Dismember.headless(entity)
			&& !Wounds.headKilled(entity)
			&& !entity.entityTags().contains(Dismember.tag(Dismember.HEAD))
			&& !com.jaymospowers.baubles.WornTotems.ready(entity)
			// (0.17.183) Kingdoms' Will: No Mercy for the weaker ({@link WillSkill#noMercy})
			&& !WillSkill.noMercy(entity, source);
	}

	// ---- going down, getting up ------------------------------------------------------------------------------------------

	/** Down they go; {@code source}: what felled them (null: nothing did, a knock-out); {@code keepHealth}: (0.14.4) a knock-out takes none. */
	private static void goDown(ServerLevel level, LivingEntity entity, @Nullable DamageSource source, boolean keepHealth) {
		goDown(level, entity, source, keepHealth, true);
	}

	private static void goDown(ServerLevel level, LivingEntity entity, @Nullable DamageSource source, boolean keepHealth, boolean dropArms) {
		if (entity instanceof com.jaymospowers.core.within.WithinShadow shadow) {
			shadow.finish();
			return;
		}
		// ((0.19.32) a machine never crawls: it shorts out where it fell, Malfunction)
		// (a zombie always drags itself on: all it wants is to get at you, DownedCrawl)
		boolean crawler = !(entity instanceof Player) && !Malfunction.is(entity) && (DownedCrawl.brainless(entity)
			|| level.getRandom().nextFloat() < (BodyPlan.of(entity) == BodyPlan.HUMANOID ? PERSON_CRAWLER_CHANCE : CRAWLER_CHANCE));
		entity.removeAttached(TOO_HURT);
		entity.removeAttached(RISING);
		if (!keepHealth) {
			entity.setHealth(Math.min(entity instanceof Player ? DOWNED_PLAYER_HEALTH : DOWNED_HEALTH, entity.getMaxHealth()));
		}
		entity.setAttached(DOWNED, level.getGameTime() << 1 | (crawler ? 1L : 0L));
		entity.removeAttached(WOUNDS);
		entity.removeAttached(OUT);
		// (gone down afresh: lying however this fall leaves it, not as it was last rolled)
		entity.removeAttached(DownedLie.ROLLED);
		if (!keepHealth && entity instanceof ServerPlayer player) {
			// going down is a rush of adrenaline, if it hasn't had one lately (a knock-out isn't)
			Adrenaline.wentDown(player);
		}
		entity.addTag(DOWNED_TAG);
		entity.removeTag(REVIVE_TAG);
		if (source != null) {
			FELLED_BY.put(entity, source);
		} else {
			FELLED_BY.remove(entity);
		}
		// head and body hold on to a little (the rest is spread as Wounds keeps it)
		Wounds.settle(entity);
		entity.stopUsingItem();
		// (0.18.118) most let go of their weapons as they fall
		if (dropArms) {
			DroppedArms.fell(level, entity);
		}
		if (entity.isSleeping()) {
			entity.stopSleeping();
		}
		entity.stopRiding();
		entity.ejectPassengers();
		entity.clearFire();
		if (entity instanceof Mob mob) {
			mob.setTarget(null);
			mob.setAggressive(false);
			mob.getNavigation().stop();
		}
		if (entity instanceof ServerPlayer player) {
			// (Andy, 2026-12-01) down on their back or on their face, by chance
			DownedTurn.fell(level, player);
			// whatever they carried falls from their arms
			Carry.slip(player);
			player.setSprinting(false);
			// (0.15.31) whatever power was running ends: a flight, a hold, a grab
			Power power = Powers.of(player);
			if (power != null) {
				power.onDowned(player);
			}
			GIVING_UP.remove(player.getUUID());
			RISES.remove(player.getUUID());
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.downed.down").withStyle(ChatFormatting.RED));
			if (source != null && !keepHealth) {
				// a lethal blow downed them: the Stubborn perk's fast-mending window
				Stubborn.downed(player, level);
			}
			if (source != null) {
				for (BiConsumer<ServerPlayer, DamageSource> listener : WENT_DOWN_LISTENERS) {
					listener.accept(player, source);
				}
			}
		}
		level.playSound(null, entity.getX(), entity.getY(), entity.getZ(), SoundEvents.PLAYER_BIG_FALL, SoundSource.NEUTRAL, 0.9F, 0.8F);
	}

	/** No longer down (up again, dying, or respawned): its marks gone, a player's crawl and slowness with them. */
	private static void forget(LivingEntity entity) {
		FELLED_BY.remove(entity);
		DownedCrawl.forget(entity);
		DownedFight.forget(entity);
		boolean was = entity.hasAttached(DOWNED);
		entity.removeAttached(DOWNED);
		entity.removeAttached(WOUNDS);
		entity.removeAttached(OUT);
		entity.removeAttached(KNOCKED);
		entity.removeAttached(RISING);
		entity.removeAttached(TOO_HURT);
		entity.removeAttached(DownedLie.ROLLED);
		entity.removeTag(DOWNED_TAG);
		entity.removeTag(KNOCKED_TAG);
		entity.removeTag(REVIVE_TAG);
		BleedComa.forget(entity);
		com.jaymospowers.core.blood.BleedOut.upAgain(entity);
		if (entity instanceof Player player) {
			GIVING_UP.remove(player.getUUID());
			RISES.remove(player.getUUID());
			SINKING.remove(player.getUUID());
			HASTENED.remove(player.getUUID());
			TIME_MENDED.remove(player.getUUID());
			if (player instanceof ServerPlayer server) {
				DownedStruggle.forget(server);
			}
			AttributeInstance speed = player.getAttribute(Attributes.MOVEMENT_SPEED);
			if (speed != null) {
				speed.removeModifier(SLOW_ID);
			}
			DownedTurn.forget(player);
			if (was) {
				// (the crawl was the downed state's, on the back or the belly; they get up off the ground)
				player.removeAttached(Crawl.CRAWLING);
				player.removeAttached(Crawl.SUPINE);
			}
		}
	}

	/**
	 * Brought round (or left long enough): back on its feet, hurt, and a mob back to its post (its AI takes up again).
	 * (0.15.82) A player gets up battered ({@link Battered}).
	 */
	public static void getUp(ServerLevel level, LivingEntity entity) {
		if (isDowned(entity)) {
			com.jaymospowers.core.Lessons.did(entity, "down.rise");
		}
		getUp(level, entity, true, true);
	}

	/** (0.15.83) Undone rather than got over (Chrono's Rewind back to before the fall): up, and not battered by it. */
	public static void undo(ServerLevel level, LivingEntity entity) {
		getUp(level, entity, false, false);
	}

	/**
	 * {@code battered}: (0.15.82) false for a knock-out from standing, which was no downing. {@code heave}: they get up off
	 * the ground with weight (Kitchen's GetUp: Andy, 2026-12-02, "these enemies have real weight to their animation"),
	 * rather than stood straight up: not for a rewind, creative, or a player who has just pushed themselves up (that rise
	 * was drawn already).
	 */
	private static void getUp(ServerLevel level, LivingEntity entity, boolean battered, boolean heave) {
		if (!isDowned(entity)) {
			return;
		}
		// bled dry, on the brink or in the coma after: only BleedComa gets them up ({@link BleedComa})
		if (battered && BleedComa.holds(entity)) {
			return;
		}
		// (0.17.183) Kingdoms' Will: No Getting Up while a player with it stands near ({@link WillSkill#heldDown})
		DamageSource felled = FELLED_BY.get(entity);
		if (battered && WillSkill.heldDown(level, entity, felled == null ? null : felled.getEntity())) {
			return;
		}
		// (0.20.61) a Rubber-folk cut in half stays down till their legs have grown back
		if (battered && Dismember.pulledApart(entity)) {
			return;
		}
		// (Andy, 2026-11-14) and nobody gets up from being cut in two: they drag themselves till they bleed out
		if (battered && Dismember.halved(entity)) {
			return;
		}
		if (Carry.carrierOf(entity) instanceof ServerPlayer carrier) {
			// (out of the arms that held them)
			Carry.slip(carrier);
		}
		// how they lie, asked before it's forgotten; not sat against a wall (they stand up off it as before)
		float[] lies = heave && !DownedLie.satAgainst(entity) && !entity.isInWater() ? DownedLie.lies(entity) : null;
		forget(entity);
		entity.stopRiding();
		entity.setHealth(Math.max(entity.getHealth(), entity instanceof Player ? riseHealth(entity, RECOVER_HEALTH)
			: Math.max(1.0F, entity.getMaxHealth() * RECOVER_HEALTH)));
		if (lies != null) {
			com.jaymospowers.power.web.KitchenCompat.rise(entity, lies[0] > 0.0F, lies[1]);
		}
		Wounds.reconcile(entity);
		level.playSound(null, entity.getX(), entity.getY(), entity.getZ(), SoundEvents.ARMOR_EQUIP_GENERIC.value(), SoundSource.NEUTRAL, 0.8F, 0.9F);
		if (entity instanceof ServerPlayer player) {
			player.sendOverlayMessage(Component.translatable(feet(player, "message.jaymospowers.downed.up")).withStyle(ChatFormatting.GREEN));
		}
		if (battered) {
			Battered.gotUp(entity);
			if (entity instanceof Player) {
				BREATH.put(entity.getUUID(), level.getGameTime() + BREATH_TICKS);
			}
		}
	}

	/** Who just got up and until when (game time) their cuts hold off ({@link #BREATH_TICKS}). Not saved. */
	private static final Map<java.util.UUID, Long> BREATH = new java.util.concurrent.ConcurrentHashMap<>();

	/** Whether {@code entity} has just got up and its cuts hold off a moment ({@link #BREATH_TICKS}; server side). */
	public static boolean breathing(Entity entity) {
		if (BREATH.isEmpty() || entity.level().isClientSide()) {
			return false;
		}
		Long until = BREATH.get(entity.getUUID());
		if (until == null) {
			return false;
		}
		if (entity.level().getGameTime() >= until) {
			BREATH.remove(entity.getUUID());
			return false;
		}
		return true;
	}

	/**
	 * Andy's survival picks (2026-12-21, "Tell you once how to hold your wounds"): bleeding and not holding their cuts,
	 * the downed's hint line also says Hold wound on ] slows it, until they've held their wounds once
	 * ({@link WoundHold#TOLD_TAG}).
	 */
	static net.minecraft.network.chat.MutableComponent holdTip(ServerPlayer player, Component hint) {
		net.minecraft.network.chat.MutableComponent line = hint.copy();
		if (Bleeding.bleeding(player) != 0 && !WoundHold.holding(player) && !player.entityTags().contains(WoundHold.TOLD_TAG)) {
			line.append(Component.translatable("message.jaymospowers.downed.hold_tip", Component.keybind("key.jaymospowers.sit")));
		}
		return line;
	}

	/** A player's health getting up at {@code share} of their most: never under {@link #RISE_FLOOR}, nor over the most. */
	static float riseHealth(LivingEntity entity, float share) {
		return Math.min(entity.getMaxHealth(), Math.max(RISE_FLOOR, entity.getMaxHealth() * share));
	}

	/**
	 * (0.14.4) Brings a downed one round, or knocks them out: {@code passedOut} false, they come round (a passed-out player
	 * crawls again, their bleeding-out clock started afresh; a mob drags itself along); true, they pass out where they lie.
	 * Nothing for one who isn't down.
	 */
	public static void wake(LivingEntity entity, boolean passedOut) {
		if (!isDowned(entity) || !(entity.level() instanceof ServerLevel level)) {
			return;
		}
		if (passedOut) {
			entity.setAttached(OUT, true);
			return;
		}
		if (BleedComa.holds(entity)) {
			// (bled dry: no fire, Bloom or knock-out's end brings them round, {@link BleedComa})
			return;
		}
		if (drained(entity)) {
			// (down to 30% of their blood: out cold till someone gets them up, {@link #drained})
			if (!passedOut(entity)) {
				entity.setAttached(OUT, true);
			}
			return;
		}
		boolean wasOut = passedOut(entity);
		entity.removeAttached(OUT);
		entity.removeAttached(KNOCKED);
		if (!(entity instanceof Player)) {
			// (a mob drags itself along from here; its own clock runs on)
			entity.setAttached(DOWNED, since(entity) << 1 | 1L);
		} else if (wasOut) {
			// (a player who'd passed out crawls again, a fresh while before they pass out again)
			entity.setAttached(DOWNED, level.getGameTime() << 1);
		}
		if (wasOut && entity instanceof ServerPlayer player) {
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.downed.come_round").withStyle(ChatFormatting.YELLOW));
			// (Andy's wake rule, h2) the eyes open (still down, the downed state's crawl holds them)
			WakeUp.woke(player);
		}
	}

	/**
	 * (0.14.4) Smelling salts: a downed one is up on the spot, with only {@code vital} health points (head and body share
	 * them; the rest is as it was). True if they were down.
	 */
	public static boolean rouse(ServerLevel level, LivingEntity entity, float vital) {
		if (!isDowned(entity) || BleedComa.holds(entity)) {
			// (bled dry: salts and the like can't put the blood back, {@link BleedComa})
			return false;
		}
		if (Carry.carrierOf(entity) instanceof ServerPlayer carrier) {
			Carry.slip(carrier);
		}
		forget(entity);
		entity.stopRiding();
		entity.setHealth(Math.min(entity.getMaxHealth(), Math.max(entity.getHealth(), vital)));
		// (head and body hold on to a little: the rest follows the health)
		Wounds.settle(entity);
		level.playSound(null, entity.getX(), entity.getY(), entity.getZ(), SoundEvents.WARDEN_SNIFF, SoundSource.NEUTRAL, 0.8F, 1.6F);
		if (entity instanceof ServerPlayer player) {
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.downed.roused").withStyle(ChatFormatting.GREEN));
		}
		// (0.15.82) up, but battered
		Battered.gotUp(entity);
		return true;
	}

	/**
	 * How likely a blow to the head is to knock {@code victim} out cold, against anyone else (1): a thrown rock's and a blunt
	 * arrow's chance is multiplied by it. Jaymo's Kingdoms sets this at server start (its {@code PowersCompat}, a Brute's
	 * Thick Skull); without Kingdoms every skull is 1.
	 */
	public static java.util.function.ToDoubleFunction<LivingEntity> headKnock = victim -> 1.0;

	/** {@link #headKnock} for {@code victim}, safely. */
	public static float headKnock(LivingEntity victim) {
		try {
			return (float) headKnock.applyAsDouble(victim);
		} catch (RuntimeException e) {
			return 1.0F;
		}
	}

	/**
	 * (0.14.4) Knocked out for {@code ticks} (too much poppy): one who's up goes down where they stand (no health lost) and
	 * passes out, and gets up again by themselves after; one already down passes out, and comes round still down. Only
	 * those who can go down ({@link #downable}) or already are. True if they were knocked out.
	 */
	public static boolean knockOut(ServerLevel level, LivingEntity entity, int ticks) {
		return knockOut(level, entity, ticks, false, "message.jaymospowers.downed.knocked_out");
	}

	/**
	 * (0.18.84) Knocked out, as {@link #knockOut(ServerLevel, LivingEntity, int)}; {@code anyBody}: a mob that couldn't
	 * otherwise go down (a wild animal, a spider) is laid out too ({@link #stunnable}); {@code message}: what a player
	 * knocked out is told.
	 */
	public static boolean knockOut(ServerLevel level, LivingEntity entity, int ticks, boolean anyBody, String message) {
		return knockOut(level, entity, ticks, anyBody, message, true);
	}

	/** (0.20.26) {@code dropArms}: false, they keep hold of what they carry (one left for dead, laid out again where they wake). */
	static boolean knockOut(ServerLevel level, LivingEntity entity, int ticks, boolean anyBody, String message, boolean dropArms) {
		return knockOut(level, entity, ticks, anyBody, message, dropArms, null);
	}

	/** Knocked out with an optional impact position {@code from} so an NPC ragdolls away from the blow. */
	public static boolean knockOut(ServerLevel level, LivingEntity entity, int ticks, boolean anyBody, String message, boolean dropArms,
		net.minecraft.world.phys.@Nullable Vec3 from) {
		if (entity instanceof com.jaymospowers.core.within.WithinShadow shadow) {
			shadow.finish();
			return true;
		}
		// (one tended where they were taken comes round on their feet, not still down: TakenCare)
		boolean was = isDowned(entity) && !TakenCare.takeStandUp(entity);
		if (!isDowned(entity) && !downable(entity) && !(anyBody && stunnable(entity))) {
			return false;
		}
		if (!isDowned(entity)) {
			goDown(level, entity, null, true, dropArms);
		}
		// (out cold: no crawling away)
		entity.setAttached(DOWNED, since(entity) << 1);
		entity.setAttached(OUT, true);
		entity.setAttached(KNOCKED, (level.getGameTime() + ticks) << 1 | (was ? 1L : 0L));
		if (entity instanceof Mob mob) {
			mob.addTag(KNOCKED_TAG);
			com.jaymospowers.power.web.KitchenCompat.knockOutLimp(mob, from);
		}
		if (entity instanceof ServerPlayer player) {
			// (sneak already down as they drop isn't a press now: held on, it counts as steady presses from here)
			MASH_HELD.hold(player.getUUID(), level.getGameTime());
			MASH_LENGTH.put(player.getUUID(), Math.max(1, ticks));
			// (a scene's black, a death turned away and the like, draws its line large itself: not again on the action bar)
			if (!player.hasAttached(Mortality.WAKE_LINE)) {
				player.sendOverlayMessage(Component.translatable(message).withStyle(ChatFormatting.DARK_PURPLE));
			}
		}
		return true;
	}

	/**
	 * (0.18.84) A mob that can be knocked out though it wouldn't go down for dying: anything with a body ({@link BodyPlan})
	 * that isn't a boss, nor wider than 2 blocks or taller than 3 (an ogre, a ravager).
	 */
	public static boolean stunnable(LivingEntity entity) {
		if (!(entity instanceof Mob) || BodyPlan.of(entity) == null || scrap(entity) || !com.jaymospowers.power.gravity.GravityWeight.liftable(entity)) {
			return false;
		}
		var size = entity.getType().getDimensions();
		return size.width() <= 2.0F && size.height() <= 3.0F;
	}

	/** How many presses of sneak bring round one knocked out for {@code length} ticks in all ({@link #MASH_LEAST} to {@link #MASH_MOST}). */
	public static int mashPresses(int length) {
		return length <= MASH_SHORT ? MASH_LEAST : length <= MASH_LONG ? (MASH_LEAST + MASH_MOST) / 2 : MASH_MOST;
	}

	/**
	 * What's left of a knock-out ({@code left} ticks of {@code length} in all) after one more press: an even share of it
	 * comes off for each press still to go, so the last one brings them round there and then.
	 */
	static long mashedLeft(long left, int length) {
		return mashedLeft(left, length, mashPresses(length));
	}

	/** {@link #mashedLeft(long, int)}, taking {@code need} presses in all. */
	static long mashedLeft(long left, int length, int need) {
		if (left <= 0L) {
			return 0L;
		}
		// presses still to go, from how far the bar has come (time passing counts toward it too)
		int toGo = Math.max(1, (int) Math.ceil(need * Math.min(1.0, left / (double) length) - 1.0E-6));
		return left * (toGo - 1) / toGo;
	}

	/** Out cold {@code ticks} from now, however long was left ({@link CarriedOut}: lengthened for a carry, cut short on a set-down). */
	static void knockFor(ServerPlayer player, int ticks) {
		Long knocked = player.getAttached(KNOCKED);
		if (knocked == null) {
			return;
		}
		player.setAttached(KNOCKED, (player.level().getGameTime() + ticks) << 1 | (knocked & 1L));
		MASH_LENGTH.put(player.getUUID(), Math.max(1, ticks));
	}

	/** (0.14.4) A knock-out's end: they come round (still down if they were before it, else up). True if it ended just now. */
	private static boolean comeRound(ServerLevel level, LivingEntity entity) {
		Long knocked = entity.getAttached(KNOCKED);
		if (knocked == null || level.getGameTime() < knocked >> 1) {
			return false;
		}
		entity.removeAttached(KNOCKED);
		entity.removeTag(KNOCKED_TAG);
		if ((knocked & 1L) != 0L) {
			wake(entity, false);
		} else {
			// (a knock-out from standing is no rest cure: they get up as hurt as they went down)
			float health = entity.getHealth();
			getUp(level, entity, false, true);
			entity.setHealth(health);
		}
		if (entity instanceof ServerPlayer player) {
			// (Andy's wake rule, h2) carried in out cold, they come round still on the carrier's shoulder; and the eyes open,
			// lying on their back if they're on the ground ({@link WakeUp})
			WakeUp.stillCarried(player);
			WakeUp.woke(player);
		}
		return true;
	}

	/**
	 * Its death, at last, by its wounds and credited to whoever felled it (or last struck it). It dies as anyone would:
	 * its body (Kitchen's corpse) and what it had left behind.
	 */
	private static void finish(ServerLevel level, LivingEntity entity) {
		if (entity.isRemoved() || entity.isDeadOrDying()) {
			return;
		}
		DamageSource felled = FELLED_BY.get(entity);
		Entity by = felled == null ? null : felled.getEntity();
		// ((0.20.26) and what downed it is the cause its death is rolled on, Mortality)
		Mortality.felled(entity, felled);
		// (dying where it lies: its body starts lying too, not on its feet)
		DownedLie.markBody(entity);
		forget(entity);
		DamageSource source = new DamageSource(level.registryAccess().lookupOrThrow(Registries.DAMAGE_TYPE).getOrThrow(Wounds.WOUNDS_DAMAGE), by);
		FINISHING.add(entity);
		// (and Wounds doesn't route the blow, should something else cancel this death)
		Wounds.FINISHING.add(entity);
		// (Andy, 2026-11-12) a death let come (given up, bled out): Kingdoms' Last Stand reads the tag and lets it be
		entity.addTag(FINISHING_TAG);
		try {
			entity.damageCooldownTime = 0;
			if (!entity.hurtServer(level, source, Float.MAX_VALUE) && entity.isAlive()) {
				// (Andy, 2026-12-17: gave up three times "and nothing happened") something refused the blow outright: say what,
				// so a death that won't come can be found in the log (Kingdoms' captors holding their blows was this)
				JaymosPowers.LOGGER.warn("{}'s last blow (by {}) was refused: still alive and down", entity.getName().getString(),
					by == null ? "nobody" : by.getName().getString());
			}
		} finally {
			entity.removeTag(FINISHING_TAG);
			FINISHING.remove(entity);
			Wounds.FINISHING.remove(entity);
			if (entity.isAlive()) {
				DownedLie.clearBody(entity);
			}
		}
	}

	/**
	 * (0.15.98) A finisher's last blow ({@code Finishers}): its death now, credited to {@code by}. Nothing if it's dead
	 * already (an axe's beheading). (0.15.114) Downed or only crippled, it dies the same way.
	 */
	public static void execute(ServerLevel level, LivingEntity entity, Player by) {
		if (!entity.isAlive()) {
			return;
		}
		FELLED_BY.put(entity, level.damageSources().playerAttack(by));
		if (by instanceof net.minecraft.server.level.ServerPlayer sp) {
			com.jaymospowers.core.PackAdvancements.award(sp, "executioner");
		}
		// ((0.20.26) Andy: an execution is final when a player does it)
		Mortality.executed(entity, true);
		try {
			finish(level, entity);
		} finally {
			Mortality.doneExecuting(entity);
		}
	}

	/**
	 * (0.19.20) A hostile's execution of a downed player ({@link MobExecutions}): their death now, credited to {@code by}.
	 */
	public static void execute(ServerLevel level, LivingEntity entity, Mob by) {
		if (!entity.isAlive()) {
			return;
		}
		FELLED_BY.put(entity, level.damageSources().mobAttack(by));
		// ((0.20.26) and when a boss does; any other mob's is rolled on as what it is)
		Mortality.executed(entity, Mortality.boss(by));
		try {
			finish(level, entity);
		} finally {
			Mortality.doneExecuting(entity);
		}
	}

	/** (0.20.26) A timer ran out ({@link Afflictions}): their death now, by their wounds, with no going down first. */
	static void succumb(ServerLevel level, LivingEntity entity) {
		finish(level, entity);
	}

	/**
	 * (0.20.50) A death held back a moment (Chrono's, unanswered) goes ahead now, as it was coming: by its wounds, credited
	 * to whoever dealt {@code felled}, with no going down first; death by cause rolls on {@code felled}.
	 */
	public static void letDie(ServerLevel level, LivingEntity entity, @Nullable DamageSource felled) {
		if (felled != null) {
			FELLED_BY.put(entity, felled);
		}
		finish(level, entity);
	}

	/**
	 * Bled dry and nobody brought them back in time ({@link BleedComa}): their death now, by bleeding, credited to whoever
	 * felled them; death by cause rolls on the bleeding ({@link Mortality}).
	 */
	static void bledOut(ServerLevel level, LivingEntity entity) {
		DamageSource felled = FELLED_BY.get(entity);
		FELLED_BY.put(entity, new DamageSource(level.registryAccess().lookupOrThrow(Registries.DAMAGE_TYPE).getOrThrow(Bleeding.BLEEDING_DAMAGE),
			felled == null ? null : felled.getEntity()));
		finish(level, entity);
	}

	/** (0.20.26) No longer down, quietly (Mortality moves one left for dead before laying them out again where they wake). */
	static void forgetQuietly(LivingEntity entity) {
		forget(entity);
	}

	/** A player hit a downed one: one more wound; the {@link #MAX_WOUNDS}th is its death. */
	private static void wound(ServerLevel level, LivingEntity entity, DamageSource source) {
		Long wounds = entity.getAttached(WOUNDS);
		int count = (wounds == null ? 0 : (int) (wounds & 0xF)) + 1;
		FELLED_BY.put(entity, source);
		// ((0.15.142) and whoever was binding it starts over)
		DownedCrawl.hit(entity);
		if (count >= MAX_WOUNDS || red(source)) {
			blowLands(level, entity, source, false);
			finish(level, entity);
			return;
		}
		entity.setAttached(WOUNDS, level.getGameTime() << 4 | count);
		hitOut(level, entity);
		level.sendParticles(ParticleTypes.DAMAGE_INDICATOR, entity.getX(), entity.getY() + 0.3, entity.getZ(), 3, 0.3, 0.1, 0.3, 0.1);
		blowLands(level, entity, source, true);
	}

	/**
	 * A player's blow landing on a downed body, which takes no health (the wound is counted instead): it still lands like a
	 * hit. Andy (2026-11-12): "attacking the vindicator didnt have any impact or reaction sounds". Vanilla only plays its
	 * no-damage swish when a blow takes nothing, so here: the red flash and flinch every client draws for a hurt
	 * ({@code broadcastDamageEvent}), the thud of a full blow for a swing (an arrow has its own), and the body's own hurt
	 * cry at its own voice (a person's grunt for a body without one; none with {@code cry} false: a killing blow, whose
	 * death cry follows).
	 */
	private static void blowLands(ServerLevel level, LivingEntity entity, DamageSource source, boolean cry) {
		level.broadcastDamageEvent(entity, source);
		Entity by = source.getEntity();
		if (by != null && source.getDirectEntity() == by) {
			level.playSound(null, entity.getX(), entity.getY(), entity.getZ(), SoundEvents.PLAYER_ATTACK_STRONG, by.getSoundSource(),
				STRUCK_THUD_VOLUME, 0.9F + level.getRandom().nextFloat() * 0.2F);
		}
		if (!cry || entity.isSilent()) {
			return;
		}
		net.minecraft.sounds.SoundEvent own = ((com.jaymospowers.mixin.LivingEntityVoiceAccessor) entity).jaymospowers$hurtSound(source);
		if (own != null) {
			level.playSound(null, entity.getX(), entity.getY(), entity.getZ(), own, entity.getSoundSource(), STRUCK_CRY_VOLUME,
				entity.getVoicePitch());
		} else {
			level.playSound(null, entity.getX(), entity.getY(), entity.getZ(), SoundEvents.PLAYER_HURT, entity.getSoundSource(), STRUCK_CRY_VOLUME, 0.8F);
		}
	}

	// ---- downed mobs ------------------------------------------------------------------------------------------------------

	/**
	 * A downed mob's tick, in place of its AI: it gets up or bleeds out, and (0.15.142) groans, and a crawler hauls itself
	 * away from the fight or to a friend ({@link DownedCrawl}). Called by {@code DownedMobMixin} on the server.
	 */
	public static void step(Mob mob) {
		if (!(mob.level() instanceof ServerLevel level)) {
			return;
		}
		// (0.14.4) Kingdoms' villagers bandaged it
		Bleeding.tended(mob);
		// (webbed to the ground: it can't get up, crawl or fight till it's out of the web)
		boolean stuck = com.jaymospowers.power.web.WebDown.held(mob);
		if (!stuck && comeRound(level, mob)) {
			return;
		}
		if (mob.entityTags().contains(REVIVE_TAG)) {
			// (tended back on its feet by someone else's hands: Kingdoms' villagers)
			getUp(level, mob);
			return;
		}
		if (!mob.entityTags().contains(DOWNED_TAG)) {
			mob.addTag(DOWNED_TAG);
		}
		// (0.15.92) lying downed, not also knocked flat by a leg shot (that turned it over twice, head into the ground)
		com.jaymospowers.power.web.KitchenCompat.endLegCrawl(mob);
		long now = level.getGameTime();
		Long wounds = mob.getAttached(WOUNDS);
		if (!stuck && wounds == null && now - since(mob) >= RECOVER_TICKS && !mob.hasAttached(KNOCKED)) {
			getUp(level, mob);
			return;
		}
		if (wounds != null && Carry.isCarried(mob)) {
			// (Andy, 2026-11-27: "i was trying to save this prisoner and he died") in someone's arms, dragged to safety or
			// slung over a horse, the bleeding-out clock holds: the last hit moves on with every tick they're held
			wounds += 1L << 4;
			mob.setAttached(WOUNDS, wounds);
		}
		if (wounds != null && now - (wounds >> 4) >= BLEED_OUT_TICKS) {
			finish(level, mob);
			return;
		}
		mob.setTarget(null);
		mob.setJumping(false);
		mob.setXxa(0.0F);
		mob.setSpeed(0.0F);
		// (0.19.55) crawling or dragged, it smears its blood along the ground
		com.jaymospowers.core.blood.BloodSmears.downed(level, mob);
		if (drained(mob) && !passedOut(mob)) {
			// (Dege's pick: down to 30% of its blood, it lies still, no crawl and no fight, till its clock runs out)
			mob.setAttached(OUT, true);
		}
		if (Carry.isCarried(mob) || com.jaymospowers.core.finisher.Finishers.targeted(mob)) {
			// ((0.15.98) and lying still under a finisher)
			mob.removeTag(KNOCKED_TAG);
			mob.getNavigation().stop();
			return;
		}
		// Keep an unconscious NPC ragdolled on the ground (including after being set down or after a chunk reload)
		if (mob.hasAttached(KNOCKED)) {
			if (!mob.entityTags().contains(KNOCKED_TAG)) {
				mob.addTag(KNOCKED_TAG);
			}
			if (!mob.isPassenger() && !mob.isInWater() && !mob.isInLava() && !com.jaymospowers.power.web.KitchenCompat.limpMob(mob)) {
				com.jaymospowers.power.web.KitchenCompat.knockOutLimp(mob, null);
			}
		}
		if (stuck) {
			if (DownedFight.act(mob) != null) {
				// (a bow half drawn, a kick begun)
				DownedFight.forget(mob);
			}
			mob.getNavigation().stop();
			return;
		}
		// (Andy 2026-12-03) not lying through another of the fallen
		DownedSpacing.step(level, mob);
		// (0.15.142) groaning, and a crawler crawling: away from the fight, or to a friend who'll see to it
		DamageSource source = FELLED_BY.get(mob);
		// (Andy, 2026-12-05) or fighting from the floor: a trained one kicking you back a step, a shooter taking aim
		if (DownedFight.tick(level, mob, source == null ? null : source.getEntity())) {
			return;
		}
		DownedCrawl.tick(level, mob, source == null ? null : source.getEntity());
	}

	// ---- downed players ---------------------------------------------------------------------------------------------------

	private static void players(MinecraftServer server) {
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (isDowned(player) && player.isAlive()) {
				tickPlayer(player.level(), player);
			}
		}
	}

	/** A downed player's tick: the crawl held, passing out, giving up, and the getting up someone else asked for. */
	private static void tickPlayer(ServerLevel level, ServerPlayer player) {
		// (0.14.4) Kingdoms' villagers bandaged them
		Bleeding.tended(player);
		if (player.isCreative() || player.isSpectator()) {
			// (0.18.73) straight up, not battered, and no Will holds them down (creative heals the rest, Wounds#creativeHeal)
			getUp(level, player, false, false);
			return;
		}
		if (player.entityTags().contains(REVIVE_TAG)) {
			if (!BleedComa.holds(player)) {
				getUp(level, player);
				return;
			}
			// (bled dry: Kingdoms' villagers tending them count as the revive; in the coma, (Dege, 2026-12-12) as its food,
			// drink and bed, so they can wake when they choose)
			player.removeTag(REVIVE_TAG);
			if (BleedComa.inComa(player)) {
				BleedComa.tended(level, player);
			} else {
				BleedComa.revive(level, null, player);
			}
		}
		// (0.14.4) a knock-out over: up, or still down if they were before it
		if (comeRound(level, player) && !isDowned(player)) {
			return;
		}
		if (!player.entityTags().contains(DOWNED_TAG)) {
			// (the tag Kingdoms reads goes with the state, wherever the state went)
			player.addTag(DOWNED_TAG);
		}
		long now = level.getGameTime();
		// bled dry: the brink (a minute for a friend to bring them back) and the coma after ({@link BleedComa})
		boolean coma = BleedComa.tick(level, player, now);
		if (!player.isAlive() || !isDowned(player)) {
			return;
		}
		// (0.21.49) lying in a bed they struggled into, mending: never bleeding out ({@link DownedStruggle})
		boolean resting = DownedStruggle.tick(level, player, now);
		// (Andy, 2026-11-12) or lying still by a lit fire, which mends them till they can rise ({@link Resting#downed})
		resting |= Resting.downed(level, player, now);
		boolean out = passedOut(player);
		// (Dege's picks: bleeding, they pass out when the Bleeding out meter is down to 30%, resting or not; not bleeding,
		// on the clock as before)
		if (!out && (drained(player) || !resting && Bleeding.bleeding(player) == 0 && now - since(player) >= BLEED_OUT_TICKS)) {
			// (Andy: "Lie until roused or give up": no respawn for bleeding out)
			player.setAttached(OUT, true);
			out = true;
			level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PLAYER_HURT, SoundSource.PLAYERS, 0.6F, 0.5F);
		}
		// (0.19.55) crawling or dragged, they smear their blood along the ground
		com.jaymospowers.core.blood.BloodSmears.downed(level, player);
		// flat on the ground (but limp in the arms of whoever carries them)
		if (Carry.isCarried(player) && !Carry.isDragged(player)) {
			if (player.hasAttached(Crawl.CRAWLING)) {
				player.removeAttached(Crawl.CRAWLING);
			}
		} else if (!player.hasAttached(Crawl.CRAWLING) && Crawl.canCrawl(player)) {
			player.setAttached(Crawl.CRAWLING, true);
		}
		if (Carry.isDragged(player) && !player.hasAttached(Crawl.SUPINE)) {
			// dragged by the shoulder on their back, they're left lying on it
			player.setAttached(Crawl.SUPINE, true);
		}
		// (Andy, 2026-11-19) crawled into a wall, they sit up against it ({@link DownedLie#crawlInto})
		DownedLie.crawlInto(player);
		player.setSprinting(false);
		AttributeInstance speed = player.getAttribute(Attributes.MOVEMENT_SPEED);
		// (0.19.55) quick on adrenaline, then slower as their strength fades (in hundredths, so it isn't resent every tick)
		double slow = out ? PASSED_OUT_SLOW : adrenaline(player) ? ADRENALINE_SLOW
			: Math.round(net.minecraft.util.Mth.lerp(strength(player), SPENT_CRAWL_SLOW, PLAYER_CRAWL_SLOW) * 100.0) / 100.0;
		// (Andy's nanite pick F7) a nanite body pours itself along faster than any downed crawl, and mends as it lies
		slow = com.jaymospowers.power.nanite.form.SwarmDown.crawlSlow(player, slow, out);
		if (!out) {
			com.jaymospowers.power.nanite.form.SwarmDown.mend(player, level.getGameTime());
		}
		if (speed != null) {
			AttributeModifier current = speed.getModifier(SLOW_ID);
			if (current == null || current.amount() != slow) {
				speed.addOrUpdateTransientModifier(new AttributeModifier(SLOW_ID, slow, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
			}
		}
		if (coma) {
			// (in the coma: no giving up and no mashing; a hold of sneak wakes them once they're ready, BleedComa)
			GIVING_UP.remove(player.getUUID());
			MASH_HELD.remove(player.getUUID());
			DownedTurn.reset(player);
			return;
		}
		Long knocked = player.getAttached(KNOCKED);
		if (knocked != null) {
			// (0.14.4) knocked out, not dying: nothing to give up, they'll come round
			GIVING_UP.remove(player.getUUID());
			DownedTurn.reset(player);
			if (Mortality.lying(player)) {
				// (0.21.7) left for dead where they fell: sneak held is coming to by themselves, not mashing
				MASH_HELD.remove(player.getUUID());
				Mortality.lie(player, now);
				return;
			}
			if (player.hasAttached(Mortality.WAKE_LINE)) {
				if (CarriedOut.carried(player)) {
					// (Andy, 2026-12-17: "it shouldnt be said anywhere but you can spam shift while carried to wake up") carried
					// off out cold, spamming sneak brings them round sooner: no bar, no line
					boolean press = MASH_HELD.press(player.getUUID(), player.isShiftKeyDown(), now);
					if (press) {
						long until = knocked >> 1;
						long left = until - now;
						int length = MASH_LENGTH.computeIfAbsent(player.getUUID(), id -> (int) Math.max(1L, Math.min(Integer.MAX_VALUE, left)));
						player.setAttached(KNOCKED, now + mashedLeft(left, length, CarriedOut.MASH) << 1 | (knocked & 1L));
					}
					return;
				}
				// a scene's black (a death turned away, a turning, the descent below): its own time, its own line, no mashing
				MASH_HELD.remove(player.getUUID());
				return;
			}
			// (0.18.84) and mashing sneak brings them round sooner: each press counts, 3 to 5 of them in all
			// (Andy's accessibility pick i1: sneak held counts as steady presses, HeldMash)
			boolean press = MASH_HELD.press(player.getUUID(), player.isShiftKeyDown(), now);
			long until = knocked >> 1;
			// (after a reload or relog the length isn't known: what's left is taken for all of it)
			long left = until - now;
			int length = MASH_LENGTH.computeIfAbsent(player.getUUID(), id -> (int) Math.max(1L, Math.min(Integer.MAX_VALUE, left)));
			if (press) {
				until = now + mashedLeft(until - now, length);
				player.setAttached(KNOCKED, until << 1 | (knocked & 1L));
			}
			if (press || now % HINT_TICKS == 0) {
				HudBar.hold(player, "knocked", 1.0F - Math.min(1.0F, (until - now) / (float) length), HudBar.PURPLE,
					Component.translatable("bar.jaymospowers.knocked"), true);
			}
			return;
		}
		MASH_HELD.remove(player.getUUID());
		MASH_LENGTH.remove(player.getUUID());
		// (Andy, 2026-12-01) a tap of sneak rolls them over (DownedTurn); held past the tap, it's the getting up or the giving up
		boolean held = DownedTurn.held(level, player, now, DownedTurn.canTurn(player, out));
		// (0.18.5) not too wounded: sneak gets them up instead (carried or adrift, they can't)
		// (Andy, 2026-11-16) sat against a wall, the wall gets even the too wounded up, slower
		if (!out && (!tooHurt(player) || DownedLie.satAgainst(player)) && !Dismember.halved(player) && !Carry.isCarried(player) && !adrift(player)) {
			rise(level, player, now, held);
			return;
		}
		stopRising(player);
		if (CarriedOut.carried(player)) {
			// (carried off by a captor, a guard or a spider: their keys are struggles on the shoulder, CarriedOut, never a giving up)
			GIVING_UP.remove(player.getUUID());
			return;
		}
		// giving up: sneak held (server side, from the player's input). (0.21.39) Let go, the bar stays where it is (Andy:
		// "every meter should work this way"); it's only emptied when they're up again or gone
		boolean sneaking = held;
		int givingUp = sneaking ? GIVING_UP.merge(player.getUUID(), 1, Integer::sum) : GIVING_UP.getOrDefault(player.getUUID(), 0);
		if (givingUp >= GIVE_UP_TICKS) {
			GIVING_UP.remove(player.getUUID());
			finish(level, player);
			return;
		}
		if (sneaking ? givingUp % 2 == 0 : now % HINT_TICKS == 0) {
			// (0.18.68) why they can't get up: the part at red, or being carried or in the water
			BodyPart blocking = blocksRise(player);
			Component message = out ? Component.translatable("message.jaymospowers.downed.give_up_out")
				// (Andy, 2026-11-14) cut in two, nothing will get them up: only the drag and the bleed-out
				: Dismember.halved(player) ? Component.translatable("message.jaymospowers.downed.give_up_halved")
				: blocking != null ? Component.translatable(feet(player, "message.jaymospowers.downed.give_up_hurt"), blocking.displayName())
				: Component.translatable("message.jaymospowers.downed.give_up");
			player.sendOverlayMessage((out ? message.copy() : holdTip(player, message)).withStyle(sneaking ? ChatFormatting.RED : ChatFormatting.GRAY));
			if (givingUp > 0) {
				HudBar.hold(player, "give_up", givingUp / (float) GIVE_UP_TICKS, HudBar.DARK_RED, Component.translatable("bar.jaymospowers.give_up"), true);
			}
		}
	}

	/**
	 * (0.18.5) A downed player able to rise, this tick: sneak held fills the bar and, full, gets them up by themselves.
	 * (0.21.39) The one bar that doesn't keep its progress (Andy: "they fall everytime they let go, that one should restart
	 * the meter because the animation would break if not"): let go part way up and they drop back to the ground (the
	 * client draws the fall, {@code CrawlPose}), and the next hold starts from the ground.
	 */
	private static void rise(ServerLevel level, ServerPlayer player, long now, boolean held) {
		Rise r = RISES.get(player.getUUID());
		// (Andy, 2026-11-26: an execution should finish) pinned under an executioner's blow, they can't get up either
		// ((Andy, 2026-12-01) sneak counts as held only past a tap, which rolls them over: DownedTurn)
		if (!held || MobExecutions.pinned(player) || com.jaymospowers.core.finisher.ExecutionLock.locked(player)) {
			if (r != null && r.ticks > 0 && !r.knocked && !DownedLie.satAgainst(player)) {
				// (0.21.39) the body drops back down (up a wall, it slides back down it instead); it lands (the thud and the dust) as the drawing does
				SINKING.put(player.getUUID(), now + SINK_TICKS);
				player.sendOverlayMessage(Component.translatable("message.jaymospowers.downed.rise_stopped").withStyle(ChatFormatting.GRAY));
			}
			landing(level, player, now);
			stopRising(player);
			if (now % HINT_TICKS == 0) {
				player.sendOverlayMessage(holdTip(player, Component.translatable(feet(player, "message.jaymospowers.downed.rise_hint"))).withStyle(ChatFormatting.GRAY));
			}
			return;
		}
		landing(level, player, now);
		Long sunk = SINKING.get(player.getUUID());
		if (sunk != null && now < sunk + SINK_WAIT) {
			// (0.21.39) still falling, or just hit the ground: a moment before they can try again
			if (now % 4 == 0) {
				player.sendOverlayMessage(Component.translatable("message.jaymospowers.downed.rise_winded").withStyle(ChatFormatting.GRAY));
			}
			return;
		}
		SINKING.remove(player.getUUID());
		if (r == null && !DownedTurn.readyToRise(level, player, now)) {
			// (Andy, 2026-12-01) on their back: over onto the belly first, then the push up
			return;
		}
		if (r == null) {
			r = new Rise();
			RISES.put(player.getUUID(), r);
		}
		if (r.knocked) {
			// (knocked back down: let go of sneak and try again)
			return;
		}
		if (r.ticks++ == 0) {
			r.length = tooHurt(player) ? Math.round(RISE_TICKS * WALL_RISE_SLOW) : RISE_TICKS;
			// (Andy's nanite pick F7) a nanite body gathers itself first: twice as long
			float[] lift = com.jaymospowers.core.limbs.LimbLift.lift(player);
			if (lift != null) {
				// (Andy, 2026-12-17) tendrils, Octo arms or nanite legs hoist them: half the time, down to a quarter with Endurance
				r.lifted = true;
				r.length = Math.max(10, Math.round(r.length * lift[1]));
			} else {
				r.length = com.jaymospowers.power.nanite.form.SwarmDown.riseLength(player, r.length);
			}
			if (hastened(player, now)) {
				// (Andy, 2026-11-17) their own time running fast under a Time Bloom: up in half the time
				r.length = Math.max(1, r.length / 2);
			}
			if (r.length != RISE_TICKS) {
				player.setAttached(RISE_LENGTH, r.length);
			} else if (player.hasAttached(RISE_LENGTH)) {
				player.removeAttached(RISE_LENGTH);
			}
			player.setAttached(RISING, now);
		}
		if (r.ticks % 20 == 10) {
			// straining with it
			level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ARMOR_EQUIP_LEATHER.value(), SoundSource.PLAYERS, 0.5F,
				0.7F + level.getRandom().nextFloat() * 0.3F);
		}
		if (r.ticks < r.length) {
			if (r.ticks % 2 == 0) {
				HudBar.hold(player, "rising", r.ticks / (float) r.length, HudBar.YELLOW, Component.translatable(feet(player, "bar.jaymospowers.rising")), true);
			}
			return;
		}
		RISES.remove(player.getUUID());
		// (0.21.49) what a rest in bed mended, they rise with
		float rested = DownedStruggle.resting(player) || TIME_MENDED.contains(player.getUUID()) ? Wounds.restedHealth(player) : 0.0F;
		// (asked before the getting up: a cane picked up after doesn't change what they did)
		String risen = feet(player, "message.jaymospowers.downed.risen");
		// (their own push up was the rise: drawn already, CrawlPose; hoisted on their limbs, Kitchen's get-up draws the lift)
		getUp(level, player, true, r.lifted);
		if (!isDowned(player)) {
			// (on their own legs, not a friend's arm: less in them than a revive leaves)
			player.setHealth(Math.max(rested, Math.min(player.getHealth(), riseHealth(player, RISE_HEALTH))));
			Wounds.reconcile(player);
			player.sendOverlayMessage(Component.translatable(risen).withStyle(ChatFormatting.GREEN));
		}
	}

	/** (0.21.39) A body let go part way up hits the ground this tick: a thud, and dust as big as it is. */
	private static void landing(ServerLevel level, ServerPlayer player, long now) {
		Long sunk = SINKING.get(player.getUUID());
		if (sunk == null || now != sunk) {
			return;
		}
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PLAYER_SMALL_FALL, SoundSource.PLAYERS, 0.8F, 0.9F);
		thud(level, player);
	}

	/**
	 * (0.21.39) Andy: "slight particle dust as you thud into the ground, larger dust for larger characters (apes, giants
	 * etc)". A puff of the ground's own dust along the body, more and wider the bigger the body (by its width against a
	 * man's, squared: a great ape's or a giant's raises a cloud).
	 */
	public static void thud(ServerLevel level, LivingEntity body) {
		net.minecraft.world.level.block.state.BlockState ground = level.getBlockState(body.blockPosition().below());
		if (ground.isAir()) {
			ground = level.getBlockState(body.blockPosition());
		}
		if (ground.isAir() || !ground.getFluidState().isEmpty()) {
			return;
		}
		double size = Math.max(1.0, body.getBbWidth() / 0.6);
		int count = (int) Math.min(120, Math.round(THUD_DUST * size * size));
		double spread = THUD_SPREAD * size;
		level.sendParticles(new net.minecraft.core.particles.BlockParticleOption(ParticleTypes.BLOCK, ground), body.getX(), body.getY() + 0.1,
			body.getZ(), count, spread * 1.6, 0.05, spread * 1.6, 0.05);
		level.sendParticles(ParticleTypes.POOF, body.getX(), body.getY() + 0.1, body.getZ(), Math.max(1, count / 6), spread, 0.02, spread, 0.01);
	}

	/** (0.18.5) No longer rising (let go, or can't now): the bar and the drawing gone. */
	private static void stopRising(ServerPlayer player) {
		RISES.remove(player.getUUID());
		if (player.hasAttached(RISING)) {
			player.removeAttached(RISING);
		}
	}

	/**
	 * (0.18.5) {@code player} took a hit: the {@link #HOLD_HITS}th (Unflinching: more) breaks off whatever they were holding
	 * at, their rise (back down they go), their revive, or Second Wind's eating.
	 */
	private static void struck(ServerPlayer player) {
		int most = WillSkill.holdHits(player, HOLD_HITS);
		Rise rise = RISES.get(player.getUUID());
		if (rise != null && rise.ticks > 0 && !rise.knocked && ++rise.hits >= most) {
			rise.knocked = true;
			rise.ticks = 0;
			rise.hits = 0;
			player.removeAttached(RISING);
			player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PLAYER_BIG_FALL, SoundSource.PLAYERS, 0.8F, 0.9F);
			if (player.level() instanceof ServerLevel thrown) {
				thud(thrown, player);
			}
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.downed.rise_knocked").withStyle(ChatFormatting.RED));
		}
		Revive revive = REVIVING.get(player.getUUID());
		// (Andy's pick, 2026-12-27) one hit is enough to break a revive off (Unflinching still shrugs off as many more as it
		// does for the rest), but the progress made is kept: hold again and it goes on from there
		boolean kept = com.jaymospowers.fight.FightModules.REVIVE_BREAK;
		if (revive != null && revive.begun && !revive.over && ++revive.hits >= (kept ? 1 + most - HOLD_HITS : most)) {
			revive.over = true;
			if (!kept) {
				HoldProgress.forget(player.getUUID(), reviveJob(revive.body));
			}
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.downed.revive_broken", revive.body.getDisplayName())
				.withStyle(ChatFormatting.RED));
		}
		SelfRevive.struck(player, most);
		HealStruggle.struck(player);
		DownedEating.struck(player, most);
	}

	/**
	 * (0.15.130) A player out of health who never died: something turned their death away and gave no health back (Fabric
	 * leaves it at none), and a body at no health can't be hurt, so giving up and {@code /kill} pass it by and they lie
	 * there for good, through a relog too. Andy (2026-10-22): Jung, after a meteor. Caught as the blow lands
	 * ({@code DownedLimboMixin}) or, for any other way in (a save loaded at none), here each tick.
	 */
	private static void limbo(MinecraftServer server) {
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (player.getHealth() > 0.0F) {
				// ((0.15.140) alive after all: whatever death it marked is over)
				if (player.hasAttached(DIED)) {
					player.removeAttached(DIED);
				}
			} else if (!player.isSpectator() && !player.hasAttached(DIED)) {
				limbo(player.level(), player, player.getLastDamageSource());
			}
		}
	}

	/**
	 * (0.15.130) {@code entity} is out of health but never died ({@link #limbo(MinecraftServer)}): a player who could go down
	 * and wasn't goes down now (only straight after the blow, before their body starts to fall); anyone else gets the
	 * death they were owed, rolled by {@link Mortality} as any death is (left for dead, a wake going on, or final with the
	 * death screen and all).
	 */
	public static void limbo(ServerLevel level, LivingEntity entity, @Nullable DamageSource source) {
		// ((0.15.140) one who died properly is left to respawn: a player's die never sets vanilla's dead flag, so 0.15.130's
		// check took every death for this and stood them back up, alive but turned away from the respawn)
		if (!(entity instanceof ServerPlayer player) || player.isSpectator() || player.hasAttached(DIED)) {
			return;
		}
		DamageSource cause = source != null ? source : FELLED_BY.getOrDefault(player, level.damageSources().generic());
		// (Andy, 2026-12-17, a captive at Yrskrot: a Scalebane sellsword's execution and his own give-up each left him at none,
		// and he was put down again a dozen times over) a death being let come (given up, bled out, an execution: finish) is
		// never turned into another downing: whatever turned it away, it's Mortality's to roll, as any death is
		boolean finishing = FINISHING.contains(player);
		boolean down = !finishing && !isDowned(player) && downable(player) && spared(player, cause) && player.deathTime == 0 && !player.isRemoved();
		// (so the next one can be traced: whatever turned this death away left it at none)
		JaymosPowers.LOGGER.warn("{} was left at no health without dying (hit by {}, downed: {}); {}", player.getScoreboardName(),
			cause.getMsgId(), isDowned(player), down ? "putting them down" : finishing ? "a last blow: Mortality decides" : "Mortality decides");
		if (down) {
			goDown(level, player, cause, false);
			return;
		}
		forget(player);
		// (Andy, 2026-12-18: "my body was cloned when i respawned") every death caught here is Mortality's to roll, not only a
		// last blow: dying straight skipped the roll, so one already lying left for dead, struck again by the Acolyte that put
		// them there, died for real. Their body fell with everything they carried while they got up again as themselves, a
		// copy of them lying beside it. Rolled, a body on its way to waking wakes on (Mortality#stillWaking), and any other
		// death is left for dead or final as every death is
		if (!Mortality.lets(player, cause)) {
			// (turned away: Mortality has laid them out to wake, health and all)
			return;
		}
		player.die(cause);
	}

	// ---- bringing one round -----------------------------------------------------------------------------------------------

	private static InteractionResult onUseEntity(Player player, net.minecraft.world.level.Level world, InteractionHand hand, Entity entity,
		net.minecraft.world.phys.@Nullable EntityHitResult hit) {
		if (isDowned(player)) {
			return InteractionResult.FAIL;
		}
		if (world.isClientSide() || hand != InteractionHand.MAIN_HAND) {
			return InteractionResult.PASS;
		}
		if (Treatment.claimsDowned(player, hand, entity) || Treatment.treatsOnPlainUse(player.getMainHandItem(), world)) {
			// (0.14.4) medicine in hand: Treatment's, not a revive
			return InteractionResult.PASS;
		}
		if (com.jaymospowers.core.Prosthetics.fitsOn(player.getMainHandItem(), entity) != 0) {
			// a limb in hand that they lack: it's fitted to them (Prosthetics), not a revive
			return InteractionResult.PASS;
		}
		// food or a drink given to one in the coma after bleeding dry, before the body menu ({@link BleedComa#feed})
		InteractionResult fed = player instanceof ServerPlayer giver ? BleedComa.feed(giver, hand, entity) : null;
		if (fed != null) {
			return fed;
		}
		// Andy (2026-11-20): "right click hold should always be drag, tap can loot. and shift should revive. the binds got
		// confusing". Standing, a hold of use drags them (Carry#liftDowned) and a tap takes what's in their hands (Kingdoms) or
		// stuck in them (Lodged); sneaking, a hold brings them round. No low crouch or kneel needed first any more. Medicine
		// that wants sneak is Treatment's (above)
		if (claimed(player, entity)) {
			return InteractionResult.PASS;
		}
		boolean sneaking = player.isShiftKeyDown();
		Revive held = REVIVING.get(player.getUUID());
		if (held != null && held.body == entity) {
			// still holding use: the bar keeps filling, or, once it's over (they're up, or taken hold of), nothing more till let go
			held.held = world.getGameTime();
		} else if (entity instanceof LivingEntity body && isDowned(body) && !player.isSpectator()) {
			REVIVING.put(player.getUUID(), new Revive(body, world.getGameTime(), sneaking));
		}
		// (only watching: the tap and the holds are worked out in revives(); Downed's catch-all swallows the click)
		return InteractionResult.PASS;
	}

	/** (0.7.93) Each player's use held on a downed one: a hold fills the bar and gets them up. */
	private static void revives(MinecraftServer server) {
		if (REVIVING.isEmpty()) {
			return;
		}
		for (Iterator<Map.Entry<UUID, Revive>> it = REVIVING.entrySet().iterator(); it.hasNext();) {
			var e = it.next();
			Revive r = e.getValue();
			ServerPlayer player = server.getPlayerList().getPlayer(e.getKey());
			LivingEntity body = r.body;
			if (player == null || !(player.level() instanceof ServerLevel level) || !player.isAlive() || isDowned(player) || !body.isAlive()
				|| body.isRemoved() || body.level() != level) {
				it.remove();
				continue;
			}
			if (!isDowned(body)) {
				// (up already, by someone else's hand)
				r.over = true;
			}
			long now = level.getGameTime();
			if (now - r.held > REVIVE_GRACE) {
				// let go
				it.remove();
				// (a tap standing opens the body menu, BodyMenu: their weapons and a blade in them are taken from there)
				if (r.begun && !r.over) {
					player.sendOverlayMessage(Component.translatable("message.jaymospowers.downed.revive_stopped", body.getDisplayName()).withStyle(ChatFormatting.GRAY));
				}
				continue;
			}
			if (r.over) {
				continue;
			}
			if (!r.sneaking) {
				// (Andy, 2026-11-20) "right click hold should always be drag": held standing, they're taken by the shoulder
				// (by the arms, if they can't be dragged: a small animal), from the shore too if they lie in the water.
				// (Andy, 2026-12-04: "a [right] click hold for .8s starts the drag, the bar should reflect that much quicker
				// speed") Timed from the press, a tick at a time, so the bar fills evenly and is full as they're taken hold of;
				// only while use is still coming (a repeat within its own beat), so a press let go doesn't run on into a drag
				// in the grace after it
				if (now - r.held > USE_REPEAT + 1) {
					continue;
				}
				long holding = now - r.start;
				if (holding >= Carry.DRAG_HOLD_TICKS) {
					r.over = true;
					if (!Carry.liftDowned(player, body)) {
						player.sendOverlayMessage(Component.translatable("message.jaymospowers.downed.cant_take_hold", body.getDisplayName())
							.withStyle(ChatFormatting.GRAY));
					}
				}
				// (Andy, 2026-12-08: "no more progress bars": the body shows it, no bar)
				continue;
			}
			if (r.held - r.start < TAP_TICKS) {
				continue;
			}
			// Andy (2026-11-20): "the revive needs to be on knees", and he picked kneeling down for it: a sneak + hold brings
			// them round only from a kneel at their side (the low crouch, held still: Kneel). The menu's Revive kneels you itself
			if (!r.chosen && !com.jaymospowers.core.Kneel.kneeling(player)) {
				if (!r.toldKneel) {
					r.toldKneel = true;
					player.sendOverlayMessage(Component.translatable("message.jaymospowers.downed.kneel_first", body.getDisplayName()).withStyle(ChatFormatting.GRAY));
				}
				continue;
			}
			if (!r.begun) {
				r.begun = true;
				// bled dry: in the coma a revive does nothing (food, drink and a bed do); on the brink, once is enough
				if (BleedComa.inComa(body) || BleedComa.revived(body)) {
					r.over = true;
					player.sendOverlayMessage(Component.translatable(BleedComa.inComa(body) ? "message.jaymospowers.bleed_coma.no_revive_coma"
						: "message.jaymospowers.bleed_coma.no_revive_bind", body.getDisplayName()).withStyle(ChatFormatting.GRAY));
					continue;
				}
				// (0.21.7) one left for dead is brought round only once they're somewhere safe: no hostile near
				if (body instanceof Player lying && Mortality.lying(lying) && Mortality.unsafe(body)) {
					r.over = true;
					player.sendOverlayMessage(Component.translatable("message.jaymospowers.mortality.not_safe", body.getDisplayName())
						.withStyle(ChatFormatting.GRAY));
					continue;
				}
				if (!riderHorse(player, body) && cost(player, body) < 0) {
					r.over = true;
					player.sendOverlayMessage(Component.translatable(tamed(body) ? "message.jaymospowers.downed.no_treat" : "message.jaymospowers.downed.no_food",
						body.getDisplayName()).withStyle(ChatFormatting.GRAY));
					continue;
				}
			}
			if (!r.chosen && !player.isShiftKeyDown() || Carry.isCarried(body) || !player.isWithinEntityInteractionRange(body, REVIVE_SLACK)) {
				r.over = true;
				player.sendOverlayMessage(Component.translatable("message.jaymospowers.downed.revive_stopped", body.getDisplayName()).withStyle(ChatFormatting.GRAY));
				continue;
			}
			// (0.15.99) down at their side; (Andy, 2026-11-20: "the revive needs to be on knees") on both knees
			Tending.keep(player, body, true);
			String job = reviveJob(body);
			if (!r.resumed) {
				// (0.21.39) let go before: the bar carries on where it stopped
				r.resumed = true;
				r.ticks = HoldProgress.get(player.getUUID(), job);
			}
			HoldProgress.set(player.getUUID(), job, r.ticks + 1);
			if (++r.ticks % REVIVE_WORK_TICKS == 0) {
				// kneeling at their side, hands at work
				player.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
				level.playSound(null, body.getX(), body.getY(), body.getZ(), SoundEvents.ARMOR_EQUIP_LEATHER.value(), SoundSource.PLAYERS, 0.5F,
					0.8F + level.getRandom().nextFloat() * 0.4F);
				level.sendParticles(ParticleTypes.HEART, body.getX(), body.getY() + 0.6, body.getZ(), 1, 0.3, 0.1, 0.3, 0.0);
			}
			// (0.15.49) Steady Hands: quicker ({@link MedicineSkill})
			int need = MedicineSkill.ticks(player, REVIVE_TICKS);
			if (riderHorse(player, body)) {
				need = Math.max(TAP_TICKS + 1, Math.round(need * RIDER_HORSE_REVIVE));
			}
			if (r.ticks < need) {
				if (r.ticks % 2 == 0) {
					HudBar.hold(player, "reviving", r.ticks / (float) need, HudBar.GREY, Component.translatable("bar.jaymospowers.reviving", com.jaymospowers.core.BodyMenu.known(player, body)), true);
				}
				continue;
			}
			r.over = true;
			HoldProgress.forget(player.getUUID(), job);
			boolean bare = riderHorse(player, body);
			int slot = bare ? -1 : cost(player, body);
			if (!bare && slot < 0 && person(body)) {
				// (Andy's pick f1) a person you carry nothing for that they'd eat is got up all the same, unfed
				bare = true;
			}
			if (!bare && slot < 0) {
				player.sendOverlayMessage(Component.translatable(tamed(body) ? "message.jaymospowers.downed.no_treat" : "message.jaymospowers.downed.no_food",
					body.getDisplayName()).withStyle(ChatFormatting.GRAY));
				continue;
			}
			// (0.17.183) held down by someone else's Will (No Getting Up): no getting them up while that one stands near
			DamageSource felled = FELLED_BY.get(body);
			WillSkill.reviver = player;
			try {
				if (WillSkill.heldDown(level, body, felled == null ? null : felled.getEntity())) {
					player.sendOverlayMessage(Component.translatable("message.jaymospowers.downed.held_down", body.getDisplayName()).withStyle(ChatFormatting.GRAY));
					continue;
				}
				ItemStack eaten = ItemStack.EMPTY;
				if (!bare) {
					ItemStack stack = player.getInventory().getItem(slot);
					eaten = stack.copyWithCount(1);
					stack.consume(1, player);
					player.getInventory().setChanged();
				}
				if (BleedComa.onBrink(body)) {
					// bled dry: breathing again, not up; bound as well, the coma starts ({@link BleedComa})
					BleedComa.revive(level, player, body);
					MedicineSkill.treated(player);
					continue;
				}
				if (body instanceof ServerPlayer patient) {
					// (Andy, 2026-11-17) the limbs they carry, or that lie by them, are strapped on as they're got up
					com.jaymospowers.core.Prosthetics.fitFrom(patient, player);
				}
				getUp(level, body);
				MedicineSkill.broughtRound(player, body);
				Karma.broughtRound(player, body);
				MedicineSkill.treated(player);
				level.playSound(null, body.getX(), body.getY(), body.getZ(), SoundEvents.GENERIC_EAT.value(), SoundSource.NEUTRAL, 0.8F, 1.0F);
				if (!eaten.isEmpty()) {
					// what you gave them, crumbs from their mouth as they eat it
					level.sendParticles(new net.minecraft.core.particles.ItemParticleOption(net.minecraft.core.particles.ParticleTypes.ITEM, eaten.getItem()),
						body.getX(), body.getEyeY() - 0.1, body.getZ(), 8, 0.15, 0.1, 0.15, 0.05);
				}
				level.sendParticles(ParticleTypes.HAPPY_VILLAGER, body.getX(), body.getY() + 0.8, body.getZ(), 10, 0.4, 0.4, 0.4, 0.0);
				// (Andy's pick f5, 2026-12-17) no line on screen: you see them take what you gave and eat it, and a person thanks
				// you in their own words (Kingdoms' RescueTalk)
				for (BiConsumer<ServerPlayer, LivingEntity> listener : BROUGHT_ROUND_LISTENERS) {
					listener.accept(player, body);
				}
			} finally {
				WillSkill.reviver = null;
			}
		}
	}

	/** A Rider at a downed horse: quicker, and no treat. */
	private static boolean riderHorse(Player player, LivingEntity body) {
		return body instanceof AbstractHorse && player.entityTags().contains(RIDER_TAG);
	}

	private static boolean tamed(LivingEntity body) {
		return body instanceof TamableAnimal || body instanceof AbstractHorse;
	}

	/** The inventory slot of what bringing {@code body} round costs {@code player}: a tamed animal's own treat, else food. -1 if none. */
	private static int cost(Player player, LivingEntity body) {
		if (tamed(body)) {
			Set<String> treats = TREATS.get(BuiltInRegistries.ENTITY_TYPE.getKey(body.getType()).getPath());
			if (treats != null) {
				for (int slot = 0; slot < player.getInventory().getContainerSize(); slot++) {
					ItemStack stack = player.getInventory().getItem(slot);
					if (!stack.isEmpty() && treats.contains(BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath())) {
						return slot;
					}
				}
				return -1;
			}
		}
		return food(player, body);
	}

	/** Someone (a player, or one of the folk) rather than an animal or a monster: fed only what a person would eat. */
	private static boolean person(LivingEntity body) {
		return body instanceof Player || body instanceof net.minecraft.world.entity.npc.Npc
			|| body instanceof net.minecraft.world.entity.npc.villager.AbstractVillager;
	}

	/** Raw meat or fish, or what's spoiled: no one is fed that to get them up (Andy's pick f1). */
	private static boolean raw(ItemStack stack) {
		return stack.is(Items.BEEF) || stack.is(Items.PORKCHOP) || stack.is(Items.CHICKEN) || stack.is(Items.MUTTON) || stack.is(Items.RABBIT)
			|| stack.is(Items.COD) || stack.is(Items.SALMON) || stack.is(Items.TROPICAL_FISH) || stack.is(Items.PUFFERFISH)
			|| stack.is(Items.ROTTEN_FLESH) || stack.is(Items.SPIDER_EYE) || stack.is(Items.POISONOUS_POTATO);
	}

	/**
	 * (0.7.93) The inventory slot of the least filling thing {@code player} has to eat (the first of equals), or -1. A person
	 * is never fed raw meat, nor what they won't eat ({@link #REFUSES_FOOD}).
	 */
	private static int food(Player player, LivingEntity body) {
		boolean person = person(body);
		int best = -1;
		FoodProperties least = null;
		for (int slot = 0; slot < player.getInventory().getContainerSize(); slot++) {
			ItemStack stack = player.getInventory().getItem(slot);
			FoodProperties food = stack.get(DataComponents.FOOD);
			if (food != null && person && (raw(stack) || REFUSES_FOOD.stream().anyMatch(r -> r.test(body, stack)))) {
				continue;
			}
			if (food != null && (least == null || food.nutrition() < least.nutrition()
				|| food.nutrition() == least.nutrition() && food.saturation() < least.saturation())) {
				best = slot;
				least = food;
			}
		}
		return best;
	}
}

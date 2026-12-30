package com.jaymospowers.power.zfighter;

import com.jaymospowers.JaymosPowers;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import org.jspecify.annotations.Nullable;

/**
 * Words before the fight (Andy's Z Fighter beat sheet, Z4): a story foe doesn't attack the moment he lands. He comes to
 * a few blocks off ({@link #STOP}), stops and talks: a line in a bubble, and the hails wheel reaches him (Jaymo's
 * Kingdoms' Hails, which hands his answers here: {@link #hailed}).
 * <ul>
 * <li><b>Taunt him</b> (a mean act) and he opens in a rage: stronger and faster, but his guard is open ({@link #RAGE_ARMOR}).</li>
 * <li><b>Ask why</b> (a greeting or a compliment) and he says a line of his story before he comes on.</li>
 * <li><b>Stay calm</b> (defuse, apologise, stand down) and he waits for you: you get the first move, and he's slow to
 * answer it.</li>
 * <li>Say nothing for {@link #ANSWER_TICKS} and the fight starts. Strike him and it starts at once.</li>
 * </ul>
 * The Hollow King has his own ending here (Andy's beat sheet, H3 and his note on it): hold out his first training band
 * while he talks ({@link ZFighterCrown#showsBand}) and he stops; strike him then and he's slow to answer (a free
 * opening), or don't, and he gives up the fight and goes home with you ({@link #HOME}). Staying calm with him and never
 * striking ends the same way.
 * <p>
 * Some fights end here: a foe you've beaten before backs down if you've grown much stronger since ({@link #OUTGROWN}),
 * and one with a grievance you've answered (you spared his kin) walks away. Without Kingdoms there's no wheel, so the
 * wait runs out or a blow starts it.
 */
public final class ZFighterWords {
	/** On a foe while he talks: Jaymo's Kingdoms' hails reach him (its {@code PowersCompat.WORDS_TAG}). */
	public static final String TAG = "jaymospowers_words";
	/** He stops this far off (blocks), and comes on at most this long before he talks anyway (ticks). */
	static final double STOP = 5.0;
	static final int APPROACH_TICKS = 140;
	/** How long the wheel is open before the fight starts unanswered; after asking why, how long his story takes. */
	static final int ANSWER_TICKS = 120, STORY_TICKS = 50;
	/** Staying calm: he waits this long for your first move, and is slowed this long when it comes. */
	static final int CALM_WAIT = 200, CALM_SLOW = 40;
	/** The band shown: he stands still this long (ticks), and a blow in it slows him this long. */
	static final int BAND_WAIT = 160, BAND_SLOW = 70;
	/** A rage: how long it lasts (ticks) and how much armour it costs him. */
	static final int RAGE_TICKS = 600;
	static final double RAGE_ARMOR = -6.0;
	/** You've outgrown a foe once you're this many times as trained as when you last beat him. */
	static final float OUTGROWN = 1.6F;
	/** How far a bubble carries. */
	static final double HEARD = 24.0;
	static final int RED = 0xFF6655, WHITE = 0xFFFFFF, GOLD = 0xFFD966;
	private static final Identifier RAGE_ID = JaymosPowers.id("zfighter_words_rage");

	/** How the words ended: the fight is on, or there's no fight ({@link #BACKED_DOWN}, {@link #WALKED}). */
	public static final String FIGHT = "fight", BACKED_DOWN = "backed_down", WALKED = "walked";
	/** The Hollow King gave the fight up and goes home with you to the master. */
	public static final String HOME = "home";

	private enum Phase { COMING, TALKING, STORY, CALM, BAND }

	private static final class Talk {
		final UUID player;
		final LivingEntity foe;
		final String key;
		final @Nullable String grievance;
		final Consumer<String> ended;
		Phase phase = Phase.COMING;
		int ticks;
		float healthBefore;

		Talk(UUID player, LivingEntity foe, String key, @Nullable String grievance, Consumer<String> ended) {
			this.player = player;
			this.foe = foe;
			this.key = key;
			this.grievance = grievance;
			this.ended = ended;
			this.healthBefore = foe.getHealth();
		}
	}

	private static final Map<UUID, Talk> TALKS = new HashMap<>();

	private ZFighterWords() {
	}

	static void init() {
		ServerTickEvents.END_SERVER_TICK.register(ZFighterWords::tick);
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> TALKS.clear());
	}

	/**
	 * {@code foe} (the story foe {@code key}) holds off to talk to {@code player} before they fight. {@code grievance}: the
	 * key of a foe whose sparing answers his grievance (he walks away if {@code player} spared that one), or null.
	 * {@code ended} hears how it ended ({@link #FIGHT}, {@link #BACKED_DOWN}, {@link #WALKED}).
	 */
	public static void begin(ServerPlayer player, LivingEntity foe, String key, @Nullable String grievance, Consumer<String> ended) {
		foe.addTag(TAG);
		hold(foe);
		TALKS.put(foe.getUUID(), new Talk(player.getUUID(), foe, key, grievance, ended));
		ZFighterScenes.words(player, foe, true);
	}

	/** Whether {@code foe} is holding off to talk. */
	public static boolean talking(LivingEntity foe) {
		return foe.entityTags().contains(TAG) && TALKS.containsKey(foe.getUUID());
	}

	/**
	 * Jaymo's Kingdoms' hails wheel: {@code player} said {@code act} (a Hails act's key) to {@code foe}. True when it was
	 * his words before a fight, answered here.
	 */
	public static boolean hailed(ServerPlayer player, LivingEntity foe, String act) {
		if (ZFighterEscortBeats.hailed(player, foe, act)) {
			// (an escort's ward: the courier on the road, the pupil talking down from the stone, their midnight wobble)
			return true;
		}
		if (ZFighterRebuildBeats.hailed(player, foe, act)) {
			// (the Android rebuild, D4 and D5) a word to the Tinkerer from his table, or your name when he asks it
			return true;
		}
		if (ZFighterOldFace.hailed(player, foe, act)) {
			// (Fresh off the bench, D6) a word to the one at the farm who knew your face
			return true;
		}
		if (ZFighterOrbHunt.hailed(player, foe, act)) {
			// (the wish orbs, W2 and W3) a word to a shrine's keeper, or to the hunters' leader
			return true;
		}
		if (ZFighterPatrolBeats.hailed(player, foe, act)) {
			// (the Farwatch's Patrol, GP3 and GP4) where a wanted man was seen, or a word with your partner
			return true;
		}
		if (ZFighterLookoutBoss.hailed(player, foe, act)) {
			// (The Chamber-Worn's Years, CW3) a calm word to the Keeper's pupil while he's spent
			return true;
		}
		Talk talk = TALKS.get(foe.getUUID());
		if (talk == null || !talk.player.equals(player.getUUID()) || talk.phase == Phase.COMING) {
			return false;
		}
		switch (act) {
			case "antagonize", "mock", "rude_gesture", "tease" -> {
				say(talk, "rage", RED);
				rage(foe);
				TALKS.remove(foe.getUUID());
				end(talk, player, FIGHT);
			}
			case "greet", "compliment" -> {
				if (talk.phase == Phase.TALKING) {
					say(talk, "why", WHITE);
					talk.phase = Phase.STORY;
					talk.ticks = 0;
				}
			}
			case "defuse", "apologise", "stand_down" -> {
				if (talk.phase == Phase.BAND) {
					// (he takes it as a yes: home)
					if (end(talk, player, HOME)) {
						TALKS.remove(foe.getUUID());
					}
				} else if (talk.phase == Phase.TALKING) {
					say(talk, "calm", GOLD);
					talk.phase = Phase.CALM;
					talk.ticks = 0;
				}
			}
			default -> {
				return false;
			}
		}
		return true;
	}

	private static void tick(MinecraftServer server) {
		Iterator<Talk> it = TALKS.values().iterator();
		while (it.hasNext()) {
			Talk talk = it.next();
			LivingEntity foe = talk.foe;
			ServerPlayer player = server.getPlayerList().getPlayer(talk.player);
			if (!foe.isAlive() || foe.isRemoved() || player == null || player.level() != foe.level() || !player.isAlive()) {
				foe.removeTag(TAG);
				if (player != null) {
					ZFighterScenes.words(player, foe, false);
				}
				it.remove();
				continue;
			}
			talk.ticks++;
			// struck while he talks: you took the first move, and it's on
			if (foe.getHealth() < talk.healthBefore - 0.01F || foe.getLastHurtByMob() == player && foe.hurtTime > 0) {
				if (talk.phase == Phase.CALM) {
					foe.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, CALM_SLOW, 2));
				} else if (talk.phase == Phase.BAND) {
					// (he was looking at the band: a free opening)
					foe.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, BAND_SLOW, 4));
					foe.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, BAND_SLOW, 1));
				}
				if (end(talk, player, FIGHT)) {
					it.remove();
				}
				continue;
			}
			talk.healthBefore = foe.getHealth();
			hold(foe);
			if (foe instanceof Mob mob) {
				mob.getLookControl().setLookAt(player);
			}
			String ending = null;
			switch (talk.phase) {
				case COMING -> {
					if (foe instanceof Mob mob && foe.distanceTo(player) > STOP && talk.ticks < APPROACH_TICKS) {
						if (talk.ticks % 10 == 1) {
							mob.getNavigation().moveTo(player, 1.0);
						}
					} else {
						if (foe instanceof Mob mob) {
							mob.getNavigation().stop();
						}
						ending = opening(talk, player);
					}
				}
				case TALKING -> {
					if (band(talk, player)) {
						say(talk, "band", GOLD);
						talk.phase = Phase.BAND;
						talk.ticks = 0;
					} else if (talk.ticks >= ANSWER_TICKS) {
						ending = FIGHT;
					}
				}
				case BAND -> {
					if (talk.ticks >= BAND_WAIT) {
						ending = HOME;
					}
				}
				case STORY -> {
					if (talk.ticks >= STORY_TICKS) {
						ending = FIGHT;
					}
				}
				case CALM -> {
					if (band(talk, player)) {
						say(talk, "band", GOLD);
						talk.phase = Phase.BAND;
						talk.ticks = 0;
					} else if (talk.ticks >= CALM_WAIT) {
						// (Andy's note on H3: never strike the Hollow King, and he'll go home with you)
						ending = "hollow".equals(talk.key) ? HOME : FIGHT;
					}
				}
			}
			if (foe instanceof Mob mob && talk.phase != Phase.COMING) {
				mob.getNavigation().stop();
			}
			if (ending != null && end(talk, player, ending)) {
				it.remove();
			}
		}
	}

	/** He's close: some walk away here; the rest say their piece and wait for an answer. */
	private static @Nullable String opening(Talk talk, ServerPlayer player) {
		if (talk.grievance != null && ZFighterMemory.SPARED.equals(ZFighterMemory.fate(player, talk.grievance))) {
			say(talk, "grievance", GOLD);
			return WALKED;
		}
		int beaten = ZFighterMemory.beatenAt(player, talk.key);
		if (beaten > 0 && ZFighterTraining.of(player).totalLevels() >= beaten * OUTGROWN) {
			say(talk, "back_down", GOLD);
			return BACKED_DOWN;
		}
		say(talk, "open", RED);
		talk.phase = Phase.TALKING;
		talk.ticks = 0;
		return null;
	}

	/** The Hollow King sees his first training band in your hand. */
	private static boolean band(Talk talk, ServerPlayer player) {
		return "hollow".equals(talk.key) && ZFighterCrown.showsBand(player);
	}

	/** The words are over. True if the talk is done with (always, here; kept a boolean for the caller's iterator). */
	private static boolean end(Talk talk, ServerPlayer player, String how) {
		talk.foe.removeTag(TAG);
		ZFighterScenes.words(player, talk.foe, false);
		if (FIGHT.equals(how)) {
			fight(talk, player);
		} else if (HOME.equals(how)) {
			say(talk, "home", GOLD);
			if (talk.foe instanceof Mob mob) {
				mob.setTarget(null);
			}
		} else if (talk.foe instanceof Mob mob) {
			mob.setTarget(null);
		}
		talk.ended.accept(how);
		return true;
	}

	private static void fight(Talk talk, ServerPlayer player) {
		talk.foe.removeTag(TAG);
		if (talk.foe instanceof Mob mob) {
			mob.setTarget(player);
		}
		if (!talk.foe.isRemoved()) {
			talk.foe.level().playSound(null, talk.foe.getX(), talk.foe.getY(), talk.foe.getZ(), SoundEvents.WARDEN_ROAR, SoundSource.HOSTILE, 0.5F, 1.6F);
		}
	}

	/** Taunted: he comes on harder and faster, his guard open. */
	private static void rage(LivingEntity foe) {
		foe.addEffect(new MobEffectInstance(MobEffects.STRENGTH, RAGE_TICKS, 0));
		foe.addEffect(new MobEffectInstance(MobEffects.SPEED, RAGE_TICKS, 0));
		AttributeInstance armour = foe.getAttribute(Attributes.ARMOR);
		if (armour != null) {
			armour.removeModifier(RAGE_ID);
			armour.addTransientModifier(new AttributeModifier(RAGE_ID, RAGE_ARMOR, AttributeModifier.Operation.ADD_VALUE));
		}
		if (foe.level() instanceof ServerLevel level) {
			level.sendParticles(net.minecraft.core.particles.ParticleTypes.ANGRY_VILLAGER, foe.getX(), foe.getY() + foe.getBbHeight() + 0.3, foe.getZ(), 4, 0.3, 0.1, 0.3, 0.0);
		}
	}

	private static void hold(LivingEntity foe) {
		if (foe instanceof Mob mob) {
			mob.setTarget(null);
		}
	}

	/** He says {@code part} of his words: his own line if he has one, else a fighter's. In a bubble with Kingdoms, else over your bar. */
	private static void say(Talk talk, String part, int color) {
		String own = "words.jaymospowers." + talk.key + "." + part;
		Component line = Component.translatable(Language.getInstance().has(own) ? own : "words.jaymospowers.foe." + part);
		if (!ZFighterKingdoms.say(talk.foe, line, color, HEARD) && talk.foe.level() instanceof ServerLevel level) {
			for (ServerPlayer near : level.players()) {
				if (near.distanceToSqr(talk.foe) <= HEARD * HEARD) {
					near.sendOverlayMessage(Component.translatable("words.jaymospowers.said", talk.foe.getDisplayName(), line));
				}
			}
		}
	}
}

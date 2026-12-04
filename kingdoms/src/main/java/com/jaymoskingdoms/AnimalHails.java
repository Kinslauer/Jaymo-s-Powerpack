package com.jaymoskingdoms;

import com.jaymoskingdoms.Hails.Act;
import com.jaymoskingdoms.equestrian.Bonding;
import com.jaymoskingdoms.equestrian.Riders;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.ai.behavior.BehaviorUtils;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.MemoryStatus;
import net.minecraft.world.entity.ambient.AmbientCreature;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import net.minecraft.world.entity.animal.feline.Cat;
import net.minecraft.world.entity.animal.feline.Ocelot;
import net.minecraft.world.entity.animal.fish.WaterAnimal;
import net.minecraft.world.entity.animal.parrot.Parrot;
import net.minecraft.world.entity.animal.wolf.Wolf;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.SwingAnimation;
import org.jspecify.annotations.Nullable;

/**
 * Andy (2026-12-04, on the Jade-on-hails page, animals hailed like people): "you can speak to them too, and pet your
 * pets from there." The hail wheel ({@link Hails}) on an animal: any creature that isn't a monster or a person
 * ({@link #animal}). Animals never talk: your words show in your bubble as with people, and a moment later the animal
 * turns to you, makes its own sound, and a small bubble says what it does ("*flicks an ear*").
 * <ul>
 * <li><b>Speak softly</b> ({@link Act#SOOTHE}): it settles, and its herd near with it: one running stops, and none of them
 * spooks at your racket or scent for a minute ({@link Herds#settle}). One that knows you for a hunter bolts instead.</li>
 * <li><b>Shoo</b> ({@link Act#SHOO}, never your own): it trots off from you ({@link Herds#shoo}).</li>
 * <li><b>Hold out food</b> ({@link Act#OFFER_FOOD}, while you hold what it eats): it comes to you and eats from your hand,
 * as a right click with that food would feed it (familiarity, a horse's trust, breeding all count).</li>
 * <li><b>Pet</b> ({@link Act#PET}, your own pets and horses): your hand reaches out, hearts, its sound; it settles; your
 * horse trusts you a little more, once a day ({@link Bonding#petted}). Out of arm's reach it comes to you first; one
 * you've told to sit stays put.</li>
 * <li><b>Your pet</b> ({@link Hails.Topic#PET}): <b>Sit</b> or <b>Stand up</b>, and <b>Come</b> (to you; a horse comes
 * only if it trusts you enough to come to your whistle, {@link Bonding#WHISTLE_TRUST}).</li>
 * </ul>
 * Right click on an animal stays what it always was, wheel or no (ride, feed, milk, sit: {@code client.HailsClient#back}).
 */
public final class AnimalHails {
	/** How near (blocks, between you) for a petting or a feed from your hand. */
	static final double HAND_REACH = 2.2;
	/** How long one walks to you (for a petting, food, or a call) before it gives up (ticks), and how fast. */
	static final int WALK_TICKS = 20 * 12;
	static final double COME_SPEED = 1.2, LURE_SPEED = 1.0;
	/** How often a walk to you is re-aimed (ticks). */
	static final int REAIM = 10;
	/** Lines for each answer. */
	static final int LINES = 3;
	/** An animal's answer: its colour, and how far it's seen. */
	static final int COLOUR = 0xD8CFC0;
	static final double SAY_RANGE = 12.0;

	/** The {@code known} bits of the wheel's offer for an animal ({@link #packed}), clear of what Likes#packed uses: an animal, yours or another's, its mood. */
	public static final long ANIMAL = 1L << 56, YOURS = 1L << 57, THEIRS = 1L << 58, WARY = 1L << 59, FRIGHTENED = 1L << 60;

	/** One walking to a player to be petted, to eat from their hand, or because they called it. */
	private record Walk(UUID player, Act act, long until) {
	}

	private static final Map<Mob, Walk> WALKS = new WeakHashMap<>();
	/** "player|animal" → the day a petting last gave trust. */
	private static final Map<String, Long> PETTED = new HashMap<>();

	private AnimalHails() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(AnimalHails::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			WALKS.clear();
			PETTED.clear();
		});
	}

	// ---- who ----------------------------------------------------------------------------------------------------------

	/** {@code e} is an animal the hail wheel speaks to: a land, sky or water creature that isn't a monster or a person. Either side. */
	public static boolean animal(Entity e) {
		return (e instanceof Animal || e instanceof AmbientCreature || e instanceof WaterAnimal) && !(e instanceof Enemy)
			&& !Temperaments.humanoid(e) && !e.entityTags().contains(PowersCompat.WORDS_TAG);
	}

	/** {@code mob}, an animal, can take in what {@code player} says: awake, with its wits, not down. */
	static boolean hears(Mob mob) {
		return !mob.isSleeping() && !mob.isNoAi() && !Downed.isDowned(mob);
	}

	/** {@code mob} is {@code player}'s own: tamed by them (a horse too). */
	public static boolean own(Mob mob, Player player) {
		if (mob instanceof AbstractHorse h && !h.isTamed()) {
			return false;
		}
		return mob instanceof OwnableEntity o && o.getOwnerReference() != null && player.getUUID().equals(o.getOwnerReference().getUUID());
	}

	/** {@code mob} belongs to someone. */
	static boolean owned(Mob mob) {
		return mob instanceof OwnableEntity o && o.getOwnerReference() != null && (!(mob instanceof AbstractHorse h) || h.isTamed());
	}

	/** The hand {@code player} holds something {@code mob} eats in, or null. */
	private static @Nullable InteractionHand foodHand(Mob mob, Player player) {
		if (!(mob instanceof Animal a)) {
			return null;
		}
		for (InteractionHand hand : InteractionHand.values()) {
			ItemStack held = player.getItemInHand(hand);
			if (!held.isEmpty() && a.isFood(held)) {
				return hand;
			}
		}
		return null;
	}

	/** What {@code player} can say to {@code mob}, an animal ({@link Act#bit}s); nothing while it's set on them. */
	static long acts(ServerPlayer player, Mob mob) {
		if (mob.getTarget() == player || Comrades.target(mob) == player) {
			return 0;
		}
		boolean mine = own(mob, player);
		long acts = Act.SOOTHE.bit();
		if (!mine) {
			acts |= Act.SHOO.bit();
		}
		if (foodHand(mob, player) != null) {
			acts |= Act.OFFER_FOOD.bit();
		}
		if (mine) {
			acts |= Act.PET.bit() | Act.COME.bit();
			if (mob instanceof TamableAnimal) {
				acts |= Act.SIT.bit();
			}
		}
		return acts;
	}

	/** Your own words for {@code act} to {@code who} (a lang key's middle): Sit to one told to sit is Stand up. */
	static String said(Entity who, Act act) {
		return act == Act.SIT && who instanceof TamableAnimal t && t.isOrderedToSit() ? "sit.up" : act.key();
	}

	/** For the wheel's middle (the offer's {@code known}): {@link #ANIMAL}, whose it is, and how it feels about {@code player}. */
	static long packed(ServerPlayer player, Mob mob) {
		long bits = ANIMAL;
		if (own(mob, player)) {
			bits |= YOURS;
		} else if (owned(mob)) {
			bits |= THEIRS;
		}
		int feeling = mob instanceof PathfinderMob pm ? Herds.feeling(pm, player) : 0;
		return bits | (feeling >= 2 ? FRIGHTENED : feeling == 1 ? WARY : 0L);
	}

	// ---- answers ------------------------------------------------------------------------------------------------------

	/** {@code mob}, an animal, answers {@code act} from {@code player}. */
	static void answer(ServerLevel level, ServerPlayer player, Mob mob, Act act) {
		if (!hears(mob)) {
			return;
		}
		mob.getLookControl().setLookAt(player);
		switch (act) {
			case SOOTHE -> soothe(level, player, mob);
			case SHOO -> shoo(level, player, mob);
			case OFFER_FOOD -> offerFood(level, player, mob);
			case PET -> pet(level, player, mob);
			case SIT -> sit(level, mob);
			case COME -> come(level, player, mob);
			default -> {
				// (nothing else is offered to an animal)
			}
		}
	}

	private static void soothe(ServerLevel level, ServerPlayer player, Mob mob) {
		if (mob instanceof PathfinderMob pm && !Herds.settle(level, pm, player, true, own(mob, player))) {
			// (it knows you for a hunter: it bolted)
			say(level, mob, "shy");
			return;
		}
		mob.playAmbientSound();
		say(level, mob, "soothe");
	}

	private static void shoo(ServerLevel level, ServerPlayer player, Mob mob) {
		WALKS.remove(mob);
		if (mob instanceof PathfinderMob pm) {
			Herds.shoo(level, pm, player);
		}
		mob.playAmbientSound();
		say(level, mob, "shoo");
	}

	private static void offerFood(ServerLevel level, ServerPlayer player, Mob mob) {
		if (foodHand(mob, player) == null) {
			return;
		}
		if (mob instanceof PathfinderMob pm && !own(mob, player) && Herds.knows(pm, player)) {
			Herds.settle(level, pm, player, false, false);
			say(level, mob, "shy");
			return;
		}
		if (near(mob, player)) {
			feed(level, player, mob);
		} else if (sitting(mob)) {
			say(level, mob, "stays");
		} else {
			walk(level, player, mob, Act.OFFER_FOOD, LURE_SPEED);
			say(level, mob, "lured");
		}
	}

	private static void pet(ServerLevel level, ServerPlayer player, Mob mob) {
		if (near(mob, player)) {
			petNow(level, player, mob);
		} else if (sitting(mob)) {
			// (told to sit: it stays where it is, glad all the same)
			mob.playAmbientSound();
			say(level, mob, "stays");
		} else {
			walk(level, player, mob, Act.PET, COME_SPEED);
			mob.playAmbientSound();
		}
	}

	private static void sit(ServerLevel level, Mob mob) {
		if (!(mob instanceof TamableAnimal t)) {
			return;
		}
		boolean sit = !t.isOrderedToSit();
		WALKS.remove(t);
		t.setOrderedToSit(sit);
		t.setInSittingPose(sit);
		t.setJumping(false);
		t.getNavigation().stop();
		t.setTarget(null);
		say(level, mob, sit ? "sit" : "up");
	}

	private static void come(ServerLevel level, ServerPlayer player, Mob mob) {
		if (mob.isLeashed() || mob.isPassenger() || Stables.boarded(mob)) {
			say(level, mob, "tied");
			return;
		}
		if (mob instanceof AbstractHorse horse && !Riders.heeds(horse, player, Bonding.WHISTLE_TRUST)) {
			// (as with the whistle: a horse comes only to one it trusts enough)
			mob.playAmbientSound();
			say(level, mob, "come_shy");
			return;
		}
		if (mob instanceof TamableAnimal t && t.isOrderedToSit()) {
			t.setOrderedToSit(false);
			t.setInSittingPose(false);
		}
		mob.playAmbientSound();
		if (near(mob, player)) {
			say(level, mob, "come");
			return;
		}
		walk(level, player, mob, Act.COME, COME_SPEED);
		say(level, mob, "come");
	}

	/** The petting itself: your hand reaches out, hearts, its sound; it settles; your horse trusts you a little more, once a day. */
	private static void petNow(ServerLevel level, ServerPlayer player, Mob mob) {
		player.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
		mob.getNavigation().stop();
		mob.getLookControl().setLookAt(player);
		level.sendParticles(ParticleTypes.HEART, mob.getX(), mob.getY() + mob.getBbHeight() + 0.2, mob.getZ(), 4, 0.3, 0.2, 0.3, 0.0);
		mob.playAmbientSound();
		if (mob instanceof PathfinderMob pm) {
			Herds.settle(level, pm, player, false, true);
		}
		if (mob instanceof AbstractHorse horse) {
			long day = Deeds.today(level.getServer());
			Long was = PETTED.put(player.getUUID() + "|" + horse.getUUID(), day);
			if (was == null || was != day) {
				Bonding.petted(horse, player);
			}
			if (PETTED.size() > 2048) {
				PETTED.values().removeIf(d -> d < day);
			}
		}
		say(level, mob, "pet." + kind(mob));
	}

	/** It eats from {@code player}'s hand: as a right click with the food would feed it, Kitchen's familiarity and all. */
	private static void feed(ServerLevel level, ServerPlayer player, Mob mob) {
		InteractionHand hand = foodHand(mob, player);
		if (hand == null) {
			return;
		}
		player.swing(hand, SwingAnimation.DEFAULT, true);
		mob.getNavigation().stop();
		InteractionResult result = UseEntityCallback.EVENT.invoker().interact(player, level, hand, mob, null);
		if (result == InteractionResult.PASS) {
			result = player.interactOn(mob, hand, mob.position().add(0.0, mob.getBbHeight() * 0.5, 0.0));
		}
		if (result.consumesAction()) {
			say(level, mob, "eat");
		} else {
			// (full, or not for breeding just now: it sniffs and leaves it)
			say(level, mob, "sniff");
		}
	}

	// ---- walking to you ---------------------------------------------------------------------------------------------

	private static boolean near(Mob mob, Player player) {
		double reach = HAND_REACH + mob.getBbWidth() * 0.5;
		return mob.distanceToSqr(player) <= reach * reach;
	}

	private static boolean sitting(Mob mob) {
		return mob instanceof TamableAnimal t && t.isOrderedToSit();
	}

	private static void walk(ServerLevel level, ServerPlayer player, Mob mob, Act act, double speed) {
		WALKS.put(mob, new Walk(player.getUUID(), act, level.getGameTime() + WALK_TICKS));
		toward(mob, player, speed);
	}

	/** It heads for {@code player}: through its brain if it has one that walks, else its navigation. */
	private static void toward(Mob mob, Player player, double speed) {
		if (mob.getBrain().checkMemory(MemoryModuleType.WALK_TARGET, MemoryStatus.REGISTERED)) {
			BehaviorUtils.setWalkAndLookTargetMemories(mob, player, (float)speed, 1);
		} else {
			mob.getNavigation().moveTo(player, speed);
		}
	}

	private static void tick(MinecraftServer server) {
		if (WALKS.isEmpty()) {
			return;
		}
		for (Iterator<Map.Entry<Mob, Walk>> it = WALKS.entrySet().iterator(); it.hasNext();) {
			Map.Entry<Mob, Walk> e = it.next();
			Mob mob = e.getKey();
			Walk w = e.getValue();
			ServerPlayer player = server.getPlayerList().getPlayer(w.player());
			if (player == null || !mob.isAlive() || mob.isRemoved() || mob.level() != player.level() || mob.level().getGameTime() > w.until()
				|| !hears(mob) || sitting(mob) || mob.getTarget() != null) {
				it.remove();
				continue;
			}
			ServerLevel level = player.level();
			if (near(mob, player)) {
				it.remove();
				mob.getLookControl().setLookAt(player);
				switch (w.act()) {
					case PET -> petNow(level, player, mob);
					case OFFER_FOOD -> feed(level, player, mob);
					default -> mob.getNavigation().stop();
				}
			} else if (mob.tickCount % REAIM == 0) {
				toward(mob, player, w.act() == Act.OFFER_FOOD ? LURE_SPEED : COME_SPEED);
			}
		}
	}

	// ---- what it does -------------------------------------------------------------------------------------------------

	/** Which of the petting answers fits it: a cat's, a dog's, a horse's, a bird's, or any beast's. */
	private static String kind(Mob mob) {
		if (mob instanceof Cat || mob instanceof Ocelot) {
			return "cat";
		}
		if (mob instanceof Wolf) {
			return "dog";
		}
		if (mob instanceof AbstractHorse) {
			return "horse";
		}
		if (mob instanceof Parrot) {
			return "bird";
		}
		return "any";
	}

	/** What it does, in a small bubble over it (never words). */
	private static void say(ServerLevel level, Mob mob, String key) {
		Speech.say(level, mob, Component.translatable("hail.jaymoskingdoms.animal." + key + "." + level.getRandom().nextInt(LINES)), COLOUR, SAY_RANGE);
	}
}

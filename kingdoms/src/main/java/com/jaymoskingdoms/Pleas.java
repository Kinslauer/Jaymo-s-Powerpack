package com.jaymoskingdoms;

import com.jaymoskingdoms.money.PurseContents;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.behavior.BehaviorUtils;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Pleading to the crown (Andy, 2026-12-03, of a villager that can't pay for the job block its trade lacks: "it should
 * grumble about not being able to afford it, and plead to the king, either at the court during the day, or whenever
 * they encounter in the street"). {@link Homemaking} grumbles and hands the want over here ({@link #want}); from then on,
 * by day, the villager goes to the throne while its ruler holds court there, or walks up to him when he passes on his
 * round within {@link #STREET}. They stop face to face, it asks, and after a beat he answers by his temper
 * ({@link Tempers}): a noble ruler mostly gives, a tyrant mostly sends it off. Given, what it lacked comes out of the
 * treasury (whole emeralds, rounded up) into its purse as silver, and {@link Homemaking} tries again at once; refused,
 * it grumbles and asks again a day later. Both sides of the exchange share one colour over their heads
 * ({@link Chats#colour}).
 */
final class Pleas {
	/** How often wants are gone over (ticks); how often an exchange under way is (ticks). */
	static final int EVERY = 20, STEP = 2;
	/** He's met in the street this near; at court, wants this near the throne go to it; he's "at court" this near it. */
	static final double STREET = 16.0, TO_COURT = 128.0, AT_COURT = 12.0;
	/** Close enough to ask; the longest the walk may take (ticks); the beat between asking and the answer (ticks). */
	static final double CLOSE = 2.6;
	static final long WALK_TICKS = 1200L, BEAT = 50L, AFTER = 45L;
	/** Refused: asked again this much later (ticks); a want is dropped after this many refusals. */
	static final long AGAIN = 24000L;
	static final int MOST_REFUSALS = 3;
	/** What a refusal takes off its MCA mood. */
	static final int REFUSED_GLOOM = 2;
	/** The chance he gives, by temper (TYRANT, NOBLE, WARLORD, PARANOID, REVELER, PURIST, NOBLE_TYRANT); with no temper known. */
	static final float[] GIVES = {0.1F, 0.85F, 0.4F, 0.25F, 0.7F, 0.5F, 0.7F};
	static final float GIVES_UNKNOWN = 0.5F;
	/** Lines each (lang {@code pleas.jaymoskingdoms.<ask|thanks|sulk>.N}, {@code ...<yes|no>.<temper>.N}). */
	static final int LINES = 3, RULER_LINES = 2;
	static final long EMERALD = 1000L;

	private enum Phase { WAITING, GOING, ASKED, ANSWERED }

	private static final class Plea {
		final int faction;
		final Block block;
		final long need;
		Phase phase = Phase.WAITING;
		long next;
		long due;
		long answerAt;
		int refusals;
		int colour;
		boolean given;
		@Nullable UUID ruler;

		Plea(int faction, Block block, long need) {
			this.faction = faction;
			this.block = block;
			this.need = need;
		}
	}

	private static final Map<UUID, Plea> PLEAS = new HashMap<>();

	private Pleas() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(Pleas::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> PLEAS.clear());
	}

	/** {@code v} can't pay the {@code need} (thousandths of an emerald) its {@code block} costs: it'll ask its ruler. */
	static void want(ServerLevel level, Villager v, Block block, long need) {
		Faction realm = Factions.realmNear(level.getServer(), v.blockPosition(), Routines.WATCHED);
		if (realm == null || realm.fallen() || realm.leader().isEmpty() || need <= 0L) {
			return;
		}
		Plea old = PLEAS.get(v.getUUID());
		if (old != null && old.faction == realm.id()) {
			return;
		}
		PLEAS.put(v.getUUID(), new Plea(realm.id(), block, need));
	}

	/** {@code v} has a want it means to take to its ruler. */
	static boolean wants(Villager v) {
		return PLEAS.containsKey(v.getUUID());
	}

	/** {@code e} is on its way to its ruler, or at him asking (or his answer's just been given). */
	static boolean pleading(Entity e) {
		Plea p = PLEAS.get(e.getUUID());
		return p != null && p.phase != Phase.WAITING;
	}

	/** {@code e} is a ruler being asked something just now (he stands for it). */
	static boolean asked(Entity e) {
		for (Plea p : PLEAS.values()) {
			if (p.phase != Phase.WAITING && e.getUUID().equals(p.ruler)) {
				return true;
			}
		}
		return false;
	}

	/** {@code faction}'s loaded villagers with a want waiting: while a player wears its crown, they're heard at court ({@link Courts}). */
	static java.util.List<Villager> waiting(ServerLevel level, int faction) {
		java.util.List<Villager> out = new java.util.ArrayList<>();
		for (Map.Entry<UUID, Plea> e : PLEAS.entrySet()) {
			Plea p = e.getValue();
			if (p.faction == faction && p.phase == Phase.WAITING && p.refusals < MOST_REFUSALS && level.getEntity(e.getKey()) instanceof Villager v
				&& v.isAlive()) {
				out.add(v);
			}
		}
		return out;
	}

	/** What {@code v} wants (the job block it can't pay for), or null. */
	static @Nullable Block wantOf(Villager v) {
		Plea p = PLEAS.get(v.getUUID());
		return p == null ? null : p.block;
	}

	/** What {@code v}'s want costs the treasury, in whole emeralds (0 with none). */
	static long emeraldsOf(Villager v) {
		Plea p = PLEAS.get(v.getUUID());
		return p == null ? 0L : (p.need + EMERALD - 1L) / EMERALD;
	}

	/** A sovereign answered {@code v} at court ({@link Courts}): given, paid from the treasury; refused, it grumbles and asks again tomorrow. */
	static void judged(ServerLevel level, Villager v, boolean given) {
		Plea p = PLEAS.get(v.getUUID());
		if (p == null) {
			return;
		}
		long now = level.getGameTime();
		if (given) {
			long emeralds = (p.need + EMERALD - 1L) / EMERALD;
			Faction f = Factions.get(level.getServer(), p.faction);
			if (f == null || f.treasury() < emeralds) {
				return;
			}
			Factions.update(level.getServer(), p.faction, x -> x.withTreasury(Math.max(0L, x.treasury() - emeralds)));
			NpcPockets.receive(level, v, PurseContents.contentsOf(Currency.SILVER, emeralds * EMERALD));
			level.playSound(null, v.blockPosition(), SoundEvents.ARMOR_EQUIP_GOLD.value(), SoundSource.NEUTRAL, 0.6F, 1.2F);
			level.sendParticles(ParticleTypes.HAPPY_VILLAGER, v.getX(), v.getEyeY() + 0.3, v.getZ(), 5, 0.3, 0.2, 0.3, 0.0);
			PLEAS.remove(v.getUUID());
			Chats.later(level, v, Component.translatable("pleas.jaymoskingdoms.thanks." + v.getRandom().nextInt(LINES)), Chats.colour(v.getRandom()), 20,
				Chats.Emote.CLAP);
			Homemaking.tryAgain(v);
		} else {
			p.refusals++;
			p.next = now + AGAIN;
			boolean wept = Chats.sorrow(level, v, REFUSED_GLOOM);
			Chats.later(level, v, Component.translatable("pleas.jaymoskingdoms.sulk." + v.getRandom().nextInt(LINES)), Chats.colour(v.getRandom()), 20,
				wept ? null : Chats.Emote.RUB_HEAD);
		}
	}

	/** Whoever is asking {@code ruler} something just now (walked up, or answered a moment ago), or null. */
	static @Nullable Villager asking(ServerLevel level, Entity ruler) {
		for (Map.Entry<UUID, Plea> e : PLEAS.entrySet()) {
			Plea p = e.getValue();
			if ((p.phase == Phase.ASKED || p.phase == Phase.ANSWERED) && ruler.getUUID().equals(p.ruler) && level.getEntity(e.getKey()) instanceof Villager v) {
				return v;
			}
		}
		return null;
	}

	/** For the scanner's dev view: what {@code v}'s want is doing, or null. */
	static @Nullable String doing(Villager v) {
		Plea p = PLEAS.get(v.getUUID());
		return p == null ? null : "plea " + p.phase.name().toLowerCase(java.util.Locale.ROOT) + " (" + p.refusals + " refused)";
	}

	private static void tick(MinecraftServer server) {
		int t = server.getTickCount();
		if (t % STEP != 0 || PLEAS.isEmpty()) {
			return;
		}
		boolean look = t % EVERY == 0;
		for (Iterator<Map.Entry<UUID, Plea>> it = PLEAS.entrySet().iterator(); it.hasNext();) {
			Map.Entry<UUID, Plea> e = it.next();
			Plea p = e.getValue();
			Villager v = null;
			ServerLevel level = null;
			for (ServerLevel l : server.getAllLevels()) {
				if (l.getEntity(e.getKey()) instanceof Villager found) {
					v = found;
					level = l;
					break;
				}
			}
			if (v == null || level == null) {
				if (look && p.phase != Phase.WAITING) {
					p.phase = Phase.WAITING;
				}
				continue;
			}
			if (!v.isAlive() || p.refusals >= MOST_REFUSALS || Homemaking.hasJobSite(v)) {
				it.remove();
				continue;
			}
			long now = level.getGameTime();
			if (p.phase == Phase.WAITING) {
				if (look && p.next <= now) {
					seek(level, v, p, now);
				}
				continue;
			}
			PathfinderMob ruler = ruler(level, p);
			if (ruler == null || !Royals.daytime(level) || now > p.due || p.phase == Phase.GOING && !Routines.idle(v)) {
				p.phase = Phase.WAITING;
				p.ruler = null;
				p.next = now + EVERY * 10L;
				continue;
			}
			switch (p.phase) {
				case GOING -> going(level, v, ruler, p, now);
				case ASKED -> {
					hold(v, ruler);
					if (now >= p.answerAt) {
						answer(level, v, ruler, p, now);
					}
				}
				case ANSWERED -> {
					hold(v, ruler);
					if (now >= p.due) {
						if (p.given) {
							it.remove();
							Homemaking.tryAgain(v);
						} else {
							p.phase = Phase.WAITING;
							p.ruler = null;
							p.next = now + AGAIN;
						}
					}
				}
				default -> {
				}
			}
		}
	}

	/** {@code v}'s ruler, if he's alive, on foot, and in this level. */
	private static @Nullable PathfinderMob ruler(ServerLevel level, Plea p) {
		Faction f = Factions.get(level.getServer(), p.faction);
		if (f == null || f.fallen() || f.leader().isEmpty()) {
			return null;
		}
		return level.getEntity(f.leader().get()) instanceof PathfinderMob r && r.isAlive() && !r.isPassenger() && Rulers.is(r) ? r : null;
	}

	/** By day: off to him if he's passing in the street, or holding court and the throne's not far. */
	private static void seek(ServerLevel level, Villager v, Plea p, long now) {
		if (!Royals.daytime(level) || !Routines.idle(v) || Routines.busy(v) || Homemaking.busy(v)) {
			return;
		}
		Faction realm = Factions.get(level.getServer(), p.faction);
		if (realm != null && Crowns.sovereign(level.getServer(), realm) != null) {
			// (a player wears the crown: the want waits for their court, Courts)
			p.next = now + EVERY * 30L;
			return;
		}
		PathfinderMob ruler = ruler(level, p);
		if (ruler == null || asked(ruler) || ruler.getTarget() != null) {
			p.next = now + EVERY * 10L;
			return;
		}
		boolean street = ruler.distanceToSqr(v) <= STREET * STREET;
		Castle.Keep keep = Factions.keep(level.getServer(), p.faction);
		boolean court = keep != null && ruler.distanceToSqr(Vec3.atBottomCenterOf(keep.throne())) <= AT_COURT * AT_COURT
			&& v.distanceToSqr(Vec3.atBottomCenterOf(keep.throne())) <= TO_COURT * TO_COURT;
		if (!street && !court) {
			p.next = now + EVERY * 5L;
			return;
		}
		p.phase = Phase.GOING;
		p.ruler = ruler.getUUID();
		p.due = now + WALK_TICKS;
		p.colour = Chats.colour(v.getRandom());
		BehaviorUtils.setWalkAndLookTargetMemories(v, ruler, Routines.WALK, 1);
	}

	private static void going(ServerLevel level, Villager v, PathfinderMob ruler, Plea p, long now) {
		if (v.distanceToSqr(ruler) > CLOSE * CLOSE) {
			if (now % EVERY == 0) {
				BehaviorUtils.setWalkAndLookTargetMemories(v, ruler, Routines.WALK, 1);
			}
			return;
		}
		hold(v, ruler);
		v.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
		Chats.say(level, v, Component.translatable("pleas.jaymoskingdoms.ask." + v.getRandom().nextInt(LINES), p.block.getName()), p.colour,
			Chats.Emote.PLEAD);
		p.phase = Phase.ASKED;
		p.answerAt = now + BEAT;
		p.due = now + BEAT + AFTER * 4L;
	}

	/** He answers by his temper (and what's in the treasury); given, the coin is counted into its purse. */
	private static void answer(ServerLevel level, Villager v, PathfinderMob ruler, Plea p, long now) {
		Faction f = Factions.get(level.getServer(), p.faction);
		Tempers.Temper temper = Tempers.of(f);
		long emeralds = (p.need + EMERALD - 1L) / EMERALD;
		float chance = temper == null ? GIVES_UNKNOWN : GIVES[temper.ordinal()];
		boolean given = f != null && f.treasury() >= emeralds && v.getRandom().nextFloat() < chance;
		String key = temper == null ? "noble" : temper.key();
		if (given) {
			Factions.update(level.getServer(), p.faction, x -> x.withTreasury(Math.max(0L, x.treasury() - emeralds)));
			NpcPockets.receive(level, v, PurseContents.contentsOf(Currency.SILVER, emeralds * EMERALD));
			level.playSound(null, v.blockPosition(), SoundEvents.ARMOR_EQUIP_GOLD.value(), SoundSource.NEUTRAL, 0.6F, 1.2F);
			level.sendParticles(ParticleTypes.HAPPY_VILLAGER, v.getX(), v.getEyeY() + 0.3, v.getZ(), 5, 0.3, 0.2, 0.3, 0.0);
			Chats.say(level, ruler, Component.translatable("pleas.jaymoskingdoms.yes." + key + "." + v.getRandom().nextInt(RULER_LINES)), p.colour,
				Chats.Emote.GESTURE);
		} else {
			p.refusals++;
			Chats.say(level, ruler, Component.translatable("pleas.jaymoskingdoms.no." + key + "." + v.getRandom().nextInt(RULER_LINES)), p.colour,
				temper == Tempers.Temper.TYRANT ? Chats.Emote.POINT : Chats.Emote.SHAKE);
		}
		p.given = given;
		p.phase = Phase.ANSWERED;
		p.due = now + AFTER + 10L;
		// (turned away, it's hurt by it: brought low enough, it weeps there and then)
		boolean wept = !given && Chats.sorrow(level, v, REFUSED_GLOOM);
		// (its own word back a moment later, in the same colour)
		Chats.later(level, v, Component.translatable("pleas.jaymoskingdoms." + (given ? "thanks." : "sulk.") + v.getRandom().nextInt(LINES)),
			p.colour, (int) (AFTER - 10L), given ? Chats.Emote.CLAP : wept ? null : Chats.Emote.RUB_HEAD);
	}

	/** Both stand where they are, turned to each other. */
	private static void hold(Villager v, PathfinderMob ruler) {
		v.getNavigation().stop();
		v.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
		ruler.getNavigation().stop();
		v.getLookControl().setLookAt(ruler, 30.0F, 30.0F);
		ruler.getLookControl().setLookAt(v, 30.0F, 30.0F);
	}
}

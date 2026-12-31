package com.jaymoskingdoms;

import com.jaymoskingdoms.fight.stealth.Notice;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.WalkTarget;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * A word in private (Andy's beat sheet, 2026-12-02: "npcs should be able to seek you out for a word with YOU in private,
 * asking you first then leading you to their home or a secluded area ... or for ambushes"). Someone with something for
 * the player alone comes to find them:
 * <ul>
 * <li><b>Catching your eye</b>: a few blocks off they look up and see you; your view is drawn to them for a moment, a
 * startled "!" pops over their head and a sting sounds (the client half, {@code PrivateWordsClient}), so it isn't missed.</li>
 * <li><b>Asking first</b>: up close they ask, on the talk card, for a word somewhere quieter: lead on, or not now.</li>
 * <li><b>Leading you there</b>: home, if it's near and quiet (the door shut behind you), else the quietest spot about;
 * they wait and look back when you fall behind, and give it up if you wander off.</li>
 * <li><b>Then the word</b>: a tale's giver tells their tale; one whose tale has woken has the next of it.</li>
 * <li><b>The lure</b> (the dark side of it): with a price on the player's head, by day, a stranger runs up and grabs
 * their arm (the view letterboxed, the camera swinging onto their face), begging for help just round the corner. Their
 * glances back, the sweat on them and a rustle of hidden mail can be noticed ({@link Notice}); someone who knows the
 * player may warn them off. At the spot the stranger says sorry and runs, and the men waiting there come out
 * ({@link TaleCast#ambush}). Followed through, the price on the player is paid out ({@link Assassins#lured}).</li>
 * </ul>
 * The mark over a head is now only for everyday side work ({@link Quests}): a tale's giver comes for you this way instead.
 */
public final class PrivateWords {
	// ---- tuning ----
	/** How often to look for someone with a word (ticks), and the chance each look that one comes. */
	static final int SCAN_TICKS = 40;
	static final float WORD_CHANCE = 0.3F;
	/** How far they may be to set out (blocks), how near they catch your eye, and how near they come to ask. */
	static final double SEEK_RANGE = 28.0, EYE_RANGE = 9.0, ARRIVE_RANGE = 2.6;
	/** Walking: a villager's speed (of their own), one in a hurry (a lure), anyone else. */
	static final float WALK_SPEED = 0.6F, HURRY_SPEED = 0.85F, FOLK_SPEED = 0.9F;
	/** How long they try to reach you, how long they wait for an answer, how long a lead may take (ticks). */
	static final int SEEK_TICKS = 20 * 60, ASK_TICKS = 20 * 30, LEAD_TICKS = 20 * 90;
	/** You stepping this far off while they ask is "not now" (blocks). */
	static final double ASK_LEAVE = 10.0;
	/** Leading: they stop and look back when you're this far behind; this far and they give up, after this long (ticks). */
	static final double WAIT_RANGE = 8.0, LOST_RANGE = 32.0;
	static final int LOST_TICKS = 20 * 30, NUDGE_TICKS = 20 * 10;
	/** Home is used if it's this near (blocks) and no more than this many others are about it. */
	static final double HOME_RANGE = 48.0, QUIET_RADIUS = 6.0;
	static final int QUIET_MOST = 1;
	/** Else a spot this far from where they stand (blocks), the one with the fewest about it. */
	static final int SPOT_NEAR = 10, SPOT_FAR = 22;
	/** There: they're there within this (blocks), you're with them within this, and they glance about this long (ticks). */
	static final double THERE_RANGE = 2.2, WITH_RANGE = 4.5;
	static final int GLANCE_TICKS = 25;
	/** Doors this near (blocks) are shut once you're both in. */
	static final int DOOR_REACH = 4;
	/** After "not now", or a word given up, they don't come again for this long (ticks; half a day). */
	static final int AGAIN_TICKS = 12000;
	/** The lure: its chance a look (by day, in a settlement, with a price on you), how long the arm grab's swing lasts, quick or slow (ticks). */
	static final float LURE_CHANCE = 0.01F;
	static final int GRAB_QUICK = 10, GRAB_SLOW = 28;
	/** The lure comes from this far off (blocks); its men wait this far from you, behind; how many. */
	static final int LURE_NEAR = 16, LURE_FAR = 24;
	static final double AMBUSH_NEAR = 5.0, AMBUSH_FAR = 8.0;
	static final int AMBUSH_LEAST = 2, AMBUSH_MOST = 3;
	/** Day for a lure (time of day, ticks). */
	static final long DAY_FROM = 1000, DAY_TO = 11500;
	/** How often a lure looks back at you while leading, and the chance of a drop of sweat when it does (ticks, 0-1). */
	static final int GLANCE_BACK_TICKS = 30;
	static final float SWEAT_CHANCE = 0.5F;
	/** The chance someone near who knows you warns you off a lure, and how near they must be (blocks). */
	static final float WARN_CHANCE = 0.5F;
	static final double WARN_RANGE = 14.0;
	/** Companions this near when you get there are "not with them here": they wait this long for them to go (ticks), then speak anyway. */
	static final double COMPANION_RANGE = 10.0;
	static final int COMPANION_WAIT = 20 * 40;
	/** A spot near a guard is worth this many people about it; one past the last house (a lure's) is worth this many fewer. */
	static final int GUARD_WEIGHT = 5, OUTSIDE_BONUS = 6;
	/** The poster of a notice you took comes from this far (blocks), and looks for you this long (ticks). */
	static final double POSTED_RANGE = 96.0;
	static final int POSTED_TICKS = 20 * 180;
	/** The chance a parent sends their child to fetch you, how near the child must be to them, and how near you come before the child's done (blocks). */
	static final float MESSENGER_CHANCE = 0.5F;
	static final double MESSENGER_RANGE = 24.0, FETCHED_NEAR = 6.0;
	/** How long the gift's unwrapping shot lasts (ticks). */
	public static final int UNWRAP_TICKS = 34;
	/** Held by the arm: your walking and jumping taken (as a talk's hold). */
	static final Identifier GRAB = JaymosKingdoms.id("private_word_grab");

	/** Server → the one player: {@code entityId} catches their eye ({@link #EYE}), or grabs their arm ({@link #GRAB_ARM}) over {@code ticks}. */
	public record Look(int entityId, int kind, int ticks) implements CustomPacketPayload {
		public static final int EYE = 0, GRAB_ARM = 1, UNWRAP = 2;
		public static final Type<Look> TYPE = new Type<>(JaymosKingdoms.id("private_word_look"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Look> CODEC = CustomPacketPayload.codec(
			(p, buf) -> {
				buf.writeVarInt(p.entityId);
				buf.writeVarInt(p.kind);
				buf.writeVarInt(p.ticks);
			},
			buf -> new Look(buf.readVarInt(), buf.readVarInt(), buf.readVarInt()));

		@Override
		public Type<Look> type() {
			return TYPE;
		}
	}

	public enum Why {
		/** A tale on offer, to be told. */
		TALE,
		/** A tale of the player's has woken, and it's this one's to speak. */
		WAKE,
		/** A stranger drawing the player into an ambush. */
		LURE,
		/** One who saw what the player did in a tale ({@link Witnesses}). */
		WITNESS,
		/** The asker of a tale that ended well, to take them home to supper ({@link Suppers}). */
		SUPPER,
		/** Whoever pinned up a tale's notice, come to find the one who took it down ({@link TownNotices}). */
		POSTED,
		/** Something personal a passer-by came over about, said away from the others ({@link Approaches}); it goes on in {@code then}. */
		ERRAND
	}

	enum Stage {
		SEEK, GRAB, ASK, LEAD, THERE, DONE
	}

	private static final class Word {
		final UUID player;
		final Mob mob;
		final Why why;
		Stage stage = Stage.SEEK;
		long since, until;
		boolean eyed, warned, home, waited;
		long lostSince = -1L, nextNudge;
		@Nullable BlockPos spot;
		Witnesses.@Nullable Seen seen;
		/** (An {@link Why#ERRAND}) what they say once you're both there. */
		@Nullable Consumer<ServerPlayer> then;
		/** Their child, sent to fetch you first ("my mother wants you"), and whether they've found you yet. */
		@Nullable Villager messenger;
		boolean fetched;

		Word(UUID player, Mob mob, Why why, long now) {
			this.player = player;
			this.mob = mob;
			this.why = why;
			this.since = now;
			this.until = now + SEEK_TICKS;
		}
	}

	/** Player → the word under way with them. */
	private static final Map<UUID, Word> ACTIVE = new HashMap<>();
	/** "mob|player" → when they may come again. */
	private static final Map<String, Long> AGAIN = new HashMap<>();
	/** Lurers whose part is played, running off: mob → when they're gone. */
	private static final Map<Mob, Long> FLEEING = new HashMap<>();

	private PrivateWords() {
	}

	static void register() {
		PayloadTypeRegistry.clientboundPlay().register(Look.TYPE, Look.CODEC);
		ServerTickEvents.END_SERVER_TICK.register(PrivateWords::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			ACTIVE.clear();
			AGAIN.clear();
			FLEEING.clear();
		});
		// (the lure's tells: noticed, they give themselves away to that player alone)
		Notice.add((player, into) -> {
			Word w = ACTIVE.get(player.getUUID());
			if (w != null && w.why == Why.LURE && w.stage == Stage.LEAD) {
				into.add(new Notice.Spot(w.mob.getUUID().getLeastSignificantBits() ^ 0x5EC12E7L, w.mob.getEyePosition(),
					SoundEvents.ARMOR_EQUIP_CHAIN.value()));
			}
		});
	}

	/**
	 * {@code mob} wants a word with {@code player} now ({@code then}: what's said once you're both there, for an
	 * {@link Why#ERRAND}): they ask, and lead you off. False if either is taken already.
	 */
	public static boolean begin(ServerPlayer player, Mob mob, Why why, @Nullable Consumer<ServerPlayer> then) {
		if (busy(player.getUUID()) || taken(mob) || !(player.level() instanceof ServerLevel level)) {
			return false;
		}
		Word w = new Word(player.getUUID(), mob, why, level.getGameTime());
		w.then = then;
		if (why == Why.POSTED) {
			w.until = level.getGameTime() + POSTED_TICKS;
		}
		ACTIVE.put(player.getUUID(), w);
		return true;
	}

	/** Someone has {@code player} aside for a word, or is on their way to. */
	static boolean busy(UUID player) {
		return ACTIVE.containsKey(player);
	}

	/** {@code mob} is on its way to someone for a word, leading them, or has them aside. */
	static boolean taken(Mob mob) {
		for (Word w : ACTIVE.values()) {
			if (w.mob == mob || w.messenger == mob) {
				return true;
			}
		}
		return FLEEING.containsKey(mob);
	}

	// ---- the tick ----------------------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		if (ACTIVE.isEmpty() && FLEEING.isEmpty() && server.getTickCount() % SCAN_TICKS != 0) {
			return;
		}
		ServerLevel level = Factions.level(server);
		long now = level.getGameTime();
		for (Iterator<Word> it = ACTIVE.values().iterator(); it.hasNext();) {
			Word w = it.next();
			if (!step(server, level, w, now)) {
				end(w);
				it.remove();
			}
		}
		FLEEING.entrySet().removeIf(e -> {
			Mob m = e.getKey();
			if (!m.isAlive() || m.isRemoved()) {
				return true;
			}
			if (now >= e.getValue()) {
				McaCompat.vanish(m);
				return true;
			}
			return false;
		});
		if (server.getTickCount() % SCAN_TICKS == 0) {
			for (ServerPlayer player : level.players()) {
				seek(level, player, now);
			}
			if (server.getTickCount() % (SCAN_TICKS * 150) == 0) {
				AGAIN.values().removeIf(t -> now > t);
			}
		}
	}

	/** Whether {@code player} may be drawn aside just now. */
	private static boolean free(ServerLevel level, ServerPlayer player) {
		return player.isAlive() && !player.isSpectator() && !player.isSleeping() && player.level() == level && !busy(player.getUUID())
			&& !Approaches.engaged(player.getUUID()) && !Approaches.unreachable(player) && !Approaches.fighting(player) && !Handshakes.awaited(player)
			&& player.containerMenu == player.inventoryMenu && !Emergencies.near(level, player.position());
	}

	/** Maybe someone near has a word for {@code player}: they set out to find them. */
	private static void seek(ServerLevel level, ServerPlayer player, long now) {
		if (!free(level, player)) {
			return;
		}
		RandomSource random = level.getRandom();
		if (lure(level, player, now, random)) {
			return;
		}
		if (random.nextFloat() >= WORD_CHANCE) {
			return;
		}
		Mob best = null;
		Why why = null;
		Witnesses.Seen bestSeen = null;
		double bestD = Double.MAX_VALUE;
		boolean witnesses = Witnesses.any(level, player);
		boolean supper = Suppers.tonight(level, player);
		for (Villager v : level.getEntitiesOfClass(Villager.class, player.getBoundingBox().inflate(SEEK_RANGE))) {
			boolean host = supper && Suppers.hosts(level, player, v);
			if (v.isBaby() || !Approaches.free(v) || TaleCast.away(v) || !host && AGAIN.getOrDefault(key(v, player), Long.MIN_VALUE) > now
				|| !Languages.understands(player, v)) {
				continue;
			}
			Why has = null;
			Witnesses.Seen seen = witnesses ? Witnesses.due(level, player, v) : null;
			if (host) {
				has = Why.SUPPER;
			} else if (Tales.wantsWord(v, player)) {
				has = Why.WAKE;
			} else if (seen != null) {
				has = Why.WITNESS;
			} else {
				Quest offer = Quests.taleOffered(v);
				Faction f = offer == null ? null : Quests.settlement(level, v);
				// (and only once you've seen them fret over it a while: TaleWorries)
				if (offer != null && f != null && Reputation.get(player, f.id()) > Reputation.HOSTILE && Tales.tellsTo(player, offer)
					&& TaleWorries.shown(v, player)) {
					has = Why.TALE;
				}
			}
			double d = v.distanceToSqr(player);
			if (has != null && d < bestD) {
				best = v;
				why = has;
				bestSeen = has == Why.WITNESS ? seen : null;
				bestD = d;
			}
		}
		if (best != null) {
			Word w = new Word(player.getUUID(), best, why, now);
			w.seen = bestSeen;
			if (best.distanceTo(player) > EYE_RANGE && random.nextFloat() < MESSENGER_CHANCE) {
				w.messenger = child(level, best);
			}
			ACTIVE.put(player.getUUID(), w);
		}
	}

	/** A child of {@code parent}'s about them, up and free, to send for you; or null. */
	private static @Nullable Villager child(ServerLevel level, Mob parent) {
		java.util.UUID id = parent.getUUID();
		for (Villager v : level.getEntitiesOfClass(Villager.class, parent.getBoundingBox().inflate(MESSENGER_RANGE))) {
			if (v.isBaby() && v.isAlive() && !v.isSleeping() && !taken(v) && McaCompat.parents(v).contains(id)) {
				return v;
			}
		}
		return null;
	}

	/**
	 * Their child runs to fetch you ("my mother wants you") and leads you back, while they wait where they are. True while
	 * that's still going on.
	 */
	private static boolean fetching(ServerLevel level, Word w, Mob mob, ServerPlayer player, long now) {
		Villager kid = w.messenger;
		if (kid == null) {
			return false;
		}
		if (!kid.isAlive() || kid.isRemoved() || kid.level() != level) {
			w.messenger = null;
			return false;
		}
		double toYou = kid.distanceTo(player);
		if (!w.fetched) {
			mob.getNavigation().stop();
			if (toYou <= ARRIVE_RANGE + 0.5) {
				w.fetched = true;
				Approaches.hold(kid, player);
				Component parent = Component.translatable("privateword.jaymoskingdoms.fetch." + (McaCompat.female(mob) ? "mother" : "father"));
				Speech.tell(level, kid, player, Component.translatable("privateword.jaymoskingdoms.fetch." + level.getRandom().nextInt(3), parent, mob.getName()), Speech.WHITE);
			} else if (now % 10 == 0) {
				walkTo(kid, player.blockPosition(), HURRY_SPEED, player);
			}
			return true;
		}
		if (mob.distanceTo(player) <= FETCHED_NEAR) {
			// (you're with them: the child's part is done)
			kid.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
			w.messenger = null;
			return false;
		}
		mob.getNavigation().stop();
		mob.getLookControl().setLookAt(player, 30.0F, 30.0F);
		if (now % 10 == 0) {
			// (the child leads you back, looking round to see you're coming)
			if (toYou > WAIT_RANGE) {
				Approaches.hold(kid, player);
			} else {
				walkTo(kid, mob.blockPosition(), WALK_SPEED + 0.2F, null);
			}
		}
		return true;
	}

	/** By day, in a settlement, with a price on {@code player}: maybe a stranger comes running to draw them off. */
	private static boolean lure(ServerLevel level, ServerPlayer player, long now, RandomSource random) {
		long t = Royals.timeOfDay(level);
		if (t < DAY_FROM || t >= DAY_TO || player.isCreative() || random.nextFloat() >= LURE_CHANCE || !Assassins.lureable(player)
			|| Factions.around(level.getServer(), level, player.blockPosition(), Villages.VILLAGE_RADIUS) == null) {
			return false;
		}
		BlockPos at = open(level, player.blockPosition(), LURE_NEAR, LURE_FAR, random);
		Villager stranger = at == null ? null : McaCompat.talePerson(level, Vec3.atBottomCenterOf(at), null, null, "", false);
		if (stranger == null) {
			return false;
		}
		Assassins.disguise(stranger);
		Word w = new Word(player.getUUID(), stranger, Why.LURE, now);
		ACTIVE.put(player.getUUID(), w);
		return true;
	}

	/** One tick of a word; false when it's over. */
	private static boolean step(MinecraftServer server, ServerLevel level, Word w, long now) {
		ServerPlayer player = server.getPlayerList().getPlayer(w.player);
		Mob mob = w.mob;
		if (player == null || !player.isAlive() || player.level() != level || !mob.isAlive() || mob.isRemoved() || mob.level() != level
			|| mob.getTarget() != null || PowersCompat.outOfPlay(mob) || Captives.bound(mob) || Emergencies.in(mob) || Approaches.unreachable(player)) {
			return false;
		}
		double d = mob.distanceTo(player);
		switch (w.stage) {
			case SEEK -> {
				if (now > w.until || d > (w.why == Why.POSTED ? POSTED_RANGE : SEEK_RANGE * 1.5) || mob.isSleeping() || Approaches.fighting(player)) {
					return false;
				}
				if (fetching(level, w, mob, player, now)) {
					return true;
				}
				if (!w.eyed && w.why != Why.LURE && d <= EYE_RANGE && mob.hasLineOfSight(player)) {
					// (they look up and see you: the moment you can't miss)
					w.eyed = true;
					Approaches.hold(mob, player);
					send(player, new Look(mob.getId(), Look.EYE, 0));
				}
				if (d <= ARRIVE_RANGE) {
					Approaches.hold(mob, player);
					if (w.why == Why.LURE) {
						grab(level, w, mob, player, now);
					} else {
						ask(level, w, mob, player, now);
					}
				} else if (now % 10 == 0) {
					walkTo(mob, player.blockPosition(), w.why == Why.LURE ? HURRY_SPEED : WALK_SPEED, player);
				}
			}
			case GRAB -> {
				// (your arm held while the view swings onto them; then they ask)
				Approaches.hold(mob, player);
				if (now >= w.until) {
					held(player, false);
					ask(level, w, mob, player, now);
				}
			}
			case ASK -> {
				Approaches.hold(mob, player);
				if (now > w.until || d > ASK_LEAVE) {
					later(level, w, mob, player, now, false);
					return false;
				}
			}
			case LEAD -> {
				return lead(level, w, mob, player, now, d);
			}
			case THERE -> {
				Approaches.hold(mob, player);
				if (now >= w.until && w.why != Why.LURE && w.why != Why.SUPPER && !Bonds.companions(player, COMPANION_RANGE).isEmpty() && now - w.since < COMPANION_WAIT) {
					// (someone tagged along: "not with them here"; it waits for them to go, a while)
					if (!w.waited) {
						w.waited = true;
						Speech.tell(level, mob, player, Component.translatable("privateword.jaymoskingdoms.alone." + level.getRandom().nextInt(3)), Speech.WHITE);
					}
					return true;
				}
				if (now >= w.until) {
					if (w.waited && !Bonds.companions(player, COMPANION_RANGE).isEmpty()) {
						Speech.tell(level, mob, player, Component.translatable("privateword.jaymoskingdoms.alone.anyway"), Speech.WHITE);
					}
					speak(level, w, mob, player, now);
					return false;
				}
				// (a glance about, to be sure nobody's listening)
				float turn = (now - w.since) % 20 < 10 ? 70.0F : -70.0F;
				Vec3 side = Vec3.directionFromRotation(0.0F, mob.getYHeadRot() + turn);
				mob.getLookControl().setLookAt(mob.getX() + side.x * 4.0, mob.getEyeY(), mob.getZ() + side.z * 4.0, 20.0F, 20.0F);
			}
			case DONE -> {
				return false;
			}
		}
		return true;
	}

	/** Up close: they ask for a word, on the talk card. */
	private static void ask(ServerLevel level, Word w, Mob mob, ServerPlayer player, long now) {
		w.stage = Stage.ASK;
		w.until = now + ASK_TICKS;
		RandomSource random = level.getRandom();
		String why = w.why.name().toLowerCase(java.util.Locale.ROOT);
		Component words = Component.translatable("privateword.jaymoskingdoms.ask." + why + "." + random.nextInt(4));
		Menus.ask(player, mob, words, List.of(
			Menus.Choice.of(Component.translatable("privateword.jaymoskingdoms.lead"), p -> {
				if (ACTIVE.get(p.getUUID()) == w && w.stage == Stage.ASK) {
					follow(level, w, mob, p, level.getGameTime());
				}
			}),
			Menus.Choice.of(Component.translatable("privateword.jaymoskingdoms.later"), p -> {
				if (ACTIVE.get(p.getUUID()) == w && w.stage == Stage.ASK) {
					later(level, w, mob, p, level.getGameTime(), true);
					w.stage = Stage.DONE;
				}
			})));
	}

	/** The lure: a stranger grabs your arm, and the view swings onto them. */
	private static void grab(ServerLevel level, Word w, Mob mob, ServerPlayer player, long now) {
		int ticks = level.getRandom().nextBoolean() ? GRAB_QUICK : GRAB_SLOW;
		w.stage = Stage.GRAB;
		w.until = now + ticks;
		mob.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
		held(player, true);
		// (pulled half a step toward them)
		Vec3 pull = mob.position().subtract(player.position()).multiply(1.0, 0.0, 1.0).normalize().scale(0.25);
		player.push(pull.x, 0.05, pull.z);
		player.connection.send(new net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket(player));
		level.playSound(null, player.blockPosition(), SoundEvents.ARMOR_EQUIP_LEATHER.value(), net.minecraft.sounds.SoundSource.PLAYERS, 0.8F, 1.2F);
		send(player, new Look(mob.getId(), Look.GRAB_ARM, ticks));
	}

	/** "Not now": they take it well (a lure pleads, then goes off); not again for a while. */
	private static void later(ServerLevel level, Word w, Mob mob, ServerPlayer player, long now, boolean said) {
		AGAIN.put(key(mob, player), now + AGAIN_TICKS);
		String line = w.why == Why.LURE ? "privateword.jaymoskingdoms.later.lure." : "privateword.jaymoskingdoms.later.said.";
		if (said || w.why == Why.LURE) {
			Speech.tell(level, mob, player, Component.translatable(line + level.getRandom().nextInt(3)), Speech.WHITE);
		}
		if (w.why == Why.LURE) {
			flee(level, mob, player, now);
		}
	}

	/** "Lead on": they pick the place, say so, and set off. */
	private static void follow(ServerLevel level, Word w, Mob mob, ServerPlayer player, long now) {
		BlockPos home = w.why == Why.LURE ? null : w.why == Why.SUPPER ? Suppers.home(level, mob) : quietHome(level, mob);
		w.home = home != null;
		w.spot = home != null ? home : quietSpot(level, mob, player, w.why == Why.LURE, level.getRandom());
		if (w.spot == null) {
			// (nowhere better about: here will do)
			w.spot = mob.blockPosition();
		}
		w.stage = Stage.LEAD;
		w.since = now;
		w.until = now + LEAD_TICKS;
		w.nextNudge = now + NUDGE_TICKS;
		Speech.tell(level, mob, player, Component.translatable("privateword.jaymoskingdoms.follow." + (w.why == Why.SUPPER ? "supper" : w.home ? "home" : w.why == Why.LURE ? "lure" : "spot")
			+ "." + level.getRandom().nextInt(3)), Speech.WHITE);
	}

	/** Leading the way; false when it's over. */
	private static boolean lead(ServerLevel level, Word w, Mob mob, ServerPlayer player, long now, double d) {
		if (d > LOST_RANGE) {
			if (w.lostSince < 0) {
				w.lostSince = now;
			} else if (now - w.lostSince > LOST_TICKS) {
				// (you never followed: they give it up)
				AGAIN.put(key(mob, player), now + AGAIN_TICKS);
				if (w.why == Why.LURE) {
					flee(level, mob, player, now);
				}
				return false;
			}
		} else {
			w.lostSince = -1L;
		}
		BlockPos spot = w.spot;
		boolean there = spot != null && mob.position().distanceTo(Vec3.atBottomCenterOf(spot)) <= THERE_RANGE || now > w.until;
		if (there) {
			if (d <= WITH_RANGE) {
				arrive(level, w, mob, player, now);
			} else {
				Approaches.hold(mob, player);
			}
			return true;
		}
		if (d > WAIT_RANGE) {
			// (you've fallen behind: they stop, look back, and wait)
			Approaches.hold(mob, player);
			if (now >= w.nextNudge) {
				w.nextNudge = now + NUDGE_TICKS;
				Speech.tell(level, mob, player, Component.translatable("privateword.jaymoskingdoms.nudge." + level.getRandom().nextInt(3)), Speech.WHITE);
			}
		} else if (now % 10 == 0) {
			walkTo(mob, spot, w.why == Why.LURE ? HURRY_SPEED : WALK_SPEED, null);
		}
		if (w.why == Why.LURE) {
			tells(level, w, mob, player, now);
		}
		return true;
	}

	/** A lure gives itself away, to anyone watching: glances back, sweat; and someone who knows you may warn you off. */
	private static void tells(ServerLevel level, Word w, Mob mob, ServerPlayer player, long now) {
		RandomSource random = level.getRandom();
		if ((now - w.since) % GLANCE_BACK_TICKS == 0) {
			mob.getLookControl().setLookAt(player, 40.0F, 40.0F);
			if (random.nextFloat() < SWEAT_CHANCE) {
				level.sendParticles(ParticleTypes.FALLING_WATER, mob.getX(), mob.getEyeY() + 0.1, mob.getZ(), 2, 0.15, 0.05, 0.15, 0.0);
			}
		}
		if (!w.warned && now - w.since > 40) {
			w.warned = true;
			if (random.nextFloat() < WARN_CHANCE) {
				for (Villager v : level.getEntitiesOfClass(Villager.class, player.getBoundingBox().inflate(WARN_RANGE))) {
					if (v != mob && !v.isBaby() && Approaches.free(v) && McaCompat.heartsOf(v, player) >= 0 && v.hasLineOfSight(player)) {
						v.getLookControl().setLookAt(player, 30.0F, 30.0F);
						Speech.sayTo(level, v, player, Component.translatable("privateword.jaymoskingdoms.warn." + random.nextInt(3)), Speech.YELLOW);
						break;
					}
				}
			}
		}
	}

	/** Both there: a home's door is shut behind you; they glance about, then speak. */
	private static void arrive(ServerLevel level, Word w, Mob mob, ServerPlayer player, long now) {
		w.stage = Stage.THERE;
		w.since = now;
		w.until = now + GLANCE_TICKS;
		Approaches.hold(mob, player);
		if (w.home) {
			BlockPos door = shutDoors(level, mob);
			if (door != null) {
				// (the door closing behind you, noticed or not: Glimpses)
				Glimpses.roll(player, null, Vec3.atCenterOf(door), Glimpses.TICKS);
			}
		}
	}

	/** The word itself. */
	private static void speak(ServerLevel level, Word w, Mob mob, ServerPlayer player, long now) {
		w.stage = Stage.DONE;
		AGAIN.put(key(mob, player), now + AGAIN_TICKS);
		mob.getLookControl().setLookAt(player, 30.0F, 30.0F);
		if (w.why == Why.LURE) {
			// (the stranger's sorry; the men come out from where they waited)
			Speech.tell(level, mob, player, Component.translatable("privateword.jaymoskingdoms.sorry." + level.getRandom().nextInt(3)), Speech.RED);
			List<BlockPos> spots = ambushSpots(level, player, level.getRandom());
			if (TaleCast.ambush(level, player, spots) > 0) {
				Assassins.lured(player);
			}
			flee(level, mob, player, now);
			return;
		}
		if (w.why == Why.SUPPER) {
			Suppers.sit(level, player, mob);
			return;
		}
		if (w.why == Why.WITNESS && w.seen != null) {
			Witnesses.speak(level, player, mob, w.seen);
			return;
		}
		if (w.then != null) {
			w.then.accept(player);
			return;
		}
		// (a tale's giver tells it; one whose tale woke has the next of it: as if the player had asked them)
		Quests.open(player, mob);
	}

	/** A lurer's part is over: they run off, and are gone. */
	private static void flee(ServerLevel level, Mob mob, ServerPlayer player, long now) {
		Vec3 away = mob.position().subtract(player.position()).multiply(1.0, 0.0, 1.0);
		away = away.lengthSqr() < 1.0E-4 ? new Vec3(1.0, 0.0, 0.0) : away.normalize();
		BlockPos to = BlockPos.containing(mob.position().add(away.scale(24.0)));
		walkTo(mob, to, 1.0F, null);
		FLEEING.put(mob, now + 20 * 12);
	}

	/** A word over: the mob's walk is let go, and the player's arm. */
	private static void end(Word w) {
		if (w.mob instanceof Villager v && v.isAlive() && !FLEEING.containsKey(w.mob)) {
			v.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
		}
		if (w.messenger != null && w.messenger.isAlive()) {
			w.messenger.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
		}
		ServerPlayer player = w.mob.level().getServer() == null ? null : w.mob.level().getServer().getPlayerList().getPlayer(w.player);
		if (player != null) {
			held(player, false);
		}
		if (w.why == Why.LURE && !FLEEING.containsKey(w.mob) && w.mob.isAlive() && w.mob.level() instanceof ServerLevel level) {
			// (a lure broken off by anything else slips away too)
			FLEEING.put(w.mob, level.getGameTime() + 20 * 8);
		}
	}

	// ---- places ------------------------------------------------------------------------------------------------------------

	/** {@code mob}'s home (their bed), if it's near and nobody much is about it; else null. */
	private static @Nullable BlockPos quietHome(ServerLevel level, Mob mob) {
		if (!(mob instanceof Villager v)) {
			return null;
		}
		GlobalPos home = McaCompat.home(v).orElse(null);
		if (home == null || home.dimension() != level.dimension() || !Loaded.made(level, home.pos())
			|| home.pos().distSqr(mob.blockPosition()) > HOME_RANGE * HOME_RANGE) {
			return null;
		}
		int about = level.getEntitiesOfClass(Villager.class, new AABB(home.pos()).inflate(QUIET_RADIUS), o -> o != mob && !o.isBaby()).size();
		return about <= QUIET_MOST ? home.pos() : null;
	}

	/** The quietest open ground a short walk from {@code mob}: the fewest people about it. Null if there's none. */
	private static @Nullable BlockPos quietSpot(ServerLevel level, Mob mob, ServerPlayer player, boolean outside, RandomSource random) {
		BlockPos best = null;
		int fewest = Integer.MAX_VALUE;
		for (int i = 0; i < 16; i++) {
			BlockPos at = open(level, mob.blockPosition(), SPOT_NEAR, SPOT_FAR, random);
			if (at == null) {
				continue;
			}
			AABB around = new AABB(at).inflate(10.0);
			// (out of the guards' sight above all; a lure would have you past the last house)
			int people = level.getEntitiesOfClass(Villager.class, around, v -> v != mob).size()
				+ 3 * level.getEntitiesOfClass(ServerPlayer.class, around, p -> p != player).size()
				+ GUARD_WEIGHT * level.getEntitiesOfClass(Mob.class, around.inflate(6.0), Downed::isGuard).size();
			if (outside && Factions.around(level.getServer(), level, at, Villages.VILLAGE_RADIUS / 2) == null) {
				people -= OUTSIDE_BONUS;
			}
			if (people < fewest) {
				fewest = people;
				best = at;
			}
		}
		return best;
	}

	/** Open, dry ground {@code least}-{@code most} blocks from {@code from}, not far above or below it; null if none was found. */
	private static @Nullable BlockPos open(ServerLevel level, BlockPos from, int least, int most, RandomSource random) {
		for (int i = 0; i < 12; i++) {
			double a = random.nextDouble() * Math.PI * 2.0;
			int r = least + random.nextInt(most - least + 1);
			BlockPos top = Loaded.top(level, Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
				BlockPos.containing(from.getX() + Math.cos(a) * r, from.getY(), from.getZ() + Math.sin(a) * r));
			if (Loaded.made(level, top) && level.getFluidState(top).isEmpty() && level.getFluidState(top.below()).isEmpty() && Math.abs(top.getY() - from.getY()) <= 6
				&& !level.getBlockState(top.below()).getCollisionShape(level, top.below()).isEmpty()) {
				return top;
			}
		}
		return null;
	}

	/** Where a lure's men wait: behind {@code player} and to the sides, a few blocks off. */
	private static List<BlockPos> ambushSpots(ServerLevel level, ServerPlayer player, RandomSource random) {
		int n = AMBUSH_LEAST + random.nextInt(AMBUSH_MOST - AMBUSH_LEAST + 1);
		List<BlockPos> out = new ArrayList<>();
		float back = player.getYRot() + 180.0F;
		for (int i = 0; i < n * 3 && out.size() < n; i++) {
			float yaw = back + (random.nextFloat() - 0.5F) * 150.0F;
			Vec3 dir = Vec3.directionFromRotation(0.0F, yaw);
			double r = AMBUSH_NEAR + random.nextDouble() * (AMBUSH_FAR - AMBUSH_NEAR);
			BlockPos at = Construction.standable(level, BlockPos.containing(player.position().add(dir.scale(r))), 3);
			if (Math.abs(at.getY() - player.getBlockY()) <= 4 && level.getFluidState(at).isEmpty()) {
				out.add(at);
			}
		}
		return out;
	}

	private static @Nullable BlockPos shutDoors(ServerLevel level, Mob mob) {
		BlockPos shut = null;
		BlockPos c = mob.blockPosition();
		for (BlockPos p : BlockPos.betweenClosed(c.offset(-DOOR_REACH, -1, -DOOR_REACH), c.offset(DOOR_REACH, 1, DOOR_REACH))) {
			BlockState s = level.getBlockState(p);
			if (s.getBlock() instanceof DoorBlock door && s.getValue(DoorBlock.OPEN) && s.getValue(DoorBlock.HALF) == DoubleBlockHalf.LOWER) {
				door.setOpen(mob, level, s, p.immutable(), false);
				shut = p.immutable();
			}
		}
		return shut;
	}

	// ---- bits --------------------------------------------------------------------------------------------------------------

	private static void walkTo(Mob mob, BlockPos to, float speed, @Nullable ServerPlayer lookAt) {
		if (mob instanceof Villager v) {
			v.getBrain().setMemory(MemoryModuleType.WALK_TARGET, new WalkTarget(to, speed, 1));
		} else {
			mob.getNavigation().moveTo(to.getX() + 0.5, to.getY(), to.getZ() + 0.5, FOLK_SPEED);
		}
		if (lookAt != null) {
			mob.getLookControl().setLookAt(lookAt, 30.0F, 30.0F);
		}
	}

	/** {@code player} held by the arm (no walking or jumping), or let go. */
	private static void held(ServerPlayer player, boolean on) {
		for (AttributeInstance a : new AttributeInstance[] {player.getAttribute(Attributes.MOVEMENT_SPEED), player.getAttribute(Attributes.JUMP_STRENGTH)}) {
			if (a == null) {
				continue;
			}
			if (on) {
				a.addOrUpdateTransientModifier(new AttributeModifier(GRAB, -1.0, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
			} else {
				a.removeModifier(GRAB);
			}
		}
	}

	/** {@code player} unwraps a gift handed to them: a short close shot on their hands ({@link TaleCast}). */
	static void unwrap(ServerPlayer player, Mob giver) {
		send(player, new Look(giver.getId(), Look.UNWRAP, UNWRAP_TICKS));
	}

	private static void send(ServerPlayer player, Look look) {
		if (ServerPlayNetworking.canSend(player, Look.TYPE)) {
			ServerPlayNetworking.send(player, look);
		}
	}

	private static String key(Mob mob, ServerPlayer player) {
		return mob.getUUID() + "|" + player.getUUID();
	}
}

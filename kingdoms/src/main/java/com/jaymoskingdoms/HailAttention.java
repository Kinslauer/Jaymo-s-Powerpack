package com.jaymoskingdoms;

import com.jaymoskingdoms.Hails.Act;
import com.jaymoskingdoms.Hails.Topic;
import com.jaymoskingdoms.fight.stealth.Footsteps;
import com.jaymoskingdoms.fight.stealth.Hearing;
import com.jaymoskingdoms.fight.stealth.Senses;
import com.jaymoskingdoms.fight.tactics.Comrades;
import com.jaymoskingdoms.night.undead.Thralls;
import com.jaymoskingdoms.player.training.TrainingPartners;
import com.jaymoskingdoms.world.animals.AnimalHails;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.MemoryStatus;
import net.minecraft.world.entity.ai.memory.WalkTarget;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Whoever you hail stops for you, and right click gets the attention of one who hasn't. Andy (2026-12-31), of the hails:
 * "They stop and face you", and "while holding the hail, right clicking should "get their attention" ie waving if they can see
 * you, stopping to face you or saying hey to attract a guard or enemy or npc period".
 * <ul>
 * <li><b>Hailed</b> ({@link #tick}): one of the people ({@link #stops}) in earshot stands where they are, turned to you, for
 * {@link #STAY_TICKS}, and for as long again after each thing you say to them ({@link #said}); then they go on with their
 * day, though you still hold them. Let go of, they go on at once. Sneaking, you only stop one who can see you: the dot on
 * someone's back gives nothing away.</li>
 * <li><b>Right click</b> ({@link #call}): to one who can see you ({@link #sees}, within {@link #WAVE_RANGE}) you wave, which
 * makes no sound; to anyone else in {@link #HEY} blocks, walls taking their share ({@link Sightlines#hears}), you say "Hey!".
 * They stop and face you (again, if they'd gone on), with a nod; one with no clear line to you comes over to see who it is
 * ({@link #come}). Someone too busy to stop says why, as to any hail ({@link TalkBusy#hailed}).</li>
 * <li><b>A foe</b> who isn't after you yet stops and looks your way at a wave, and comes to look for whoever said "Hey!"
 * ({@link Senses#hear}); so does a guard you're hidden from. The "Hey!" is a noise as well ({@link Hearing}): others near
 * hear it. One in a truce with you only looks.</li>
 * </ul>
 * Nobody stops for a hail in a fight, in chains, down, asleep, in the water, hand in hand with someone or while something
 * can't wait ({@link TalkBusy#why}); whatever of that begins while they stand there sends them on. Animals are
 * {@link AnimalHails}', whose right click stays what it was.
 */
public final class HailAttention {
	/** How long one you hail stands and faces you (ticks), and how long they'll try to get to you when you're out of sight. */
	static final int STAY_TICKS = 20 * 8, COME_TICKS = 20 * 15;
	/** How far off a wave is seen, and how far "Hey!" carries in the open (blocks). */
	static final double WAVE_RANGE = 24.0, HEY = 14.0;
	/** The least time between two calls (ticks). */
	static final int CALL_GAP = 20;
	/** One coming to see who called stops this near once they see you (blocks); how often their way is set again (ticks). */
	static final double THERE = 6.0;
	static final int WALK_EVERY = 10;
	static final float WALK = 0.55F;
	/** The lock is lost for a moment behind a corner (Powers drops one unseen and takes it up again): still the same hail this long (ticks). */
	static final int GRACE = 30;
	/** How often (ticks) it's looked at whether something else has come up for them. */
	static final int LOOK_EVERY = 5;
	/** Past this (blocks) they don't stand waiting on you. */
	static final double LEFT = WAVE_RANGE + 4.0;
	/** What sets them to something (come along, a lesson, a job): said, they're let go to it. */
	private static final Set<Act> SETS_OFF = EnumSet.of(Act.TAKE_HAND, Act.GIVE_HAND, Act.ASK_JOIN, Act.COME_TO_BED, Act.PARTY_WALK, Act.PARTY_PART,
		Act.RIDE_ALONG, Act.RIDE_LEAVE, Act.WAYFARER_TREAT, Act.WAYFARER_RAISE, Act.WAYFARER_HUNT, Act.MOMENT_HELP, Act.MOMENT_TAKE, Act.CALL_GUARD,
		Act.REPORT_PLOT, Act.STAND_DOWN);

	/** Client to server: get the attention of entity {@code id}, the one the social lock holds. */
	public record Call(int id) implements CustomPacketPayload {
		public static final Type<Call> TYPE = new Type<>(JaymosKingdoms.id("hail_call"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Call> CODEC = CustomPacketPayload.codec(
			(p, buf) -> buf.writeVarInt(p.id), buf -> new Call(buf.readVarInt()));

		@Override
		public Type<Call> type() {
			return TYPE;
		}
	}

	private static final Identifier HOLD = JaymosKingdoms.id("hail_hold");

	/** Whom a player holds: them, when the lock was last on them, and until when they stand for the player or are on their way. */
	private static final class Held {
		final LivingEntity who;
		long seen, until;
		boolean coming;

		Held(LivingEntity who) {
			this.who = who;
		}
	}

	/** Player → whom they hold with the social lock. */
	private static final Map<UUID, Held> HELD = new HashMap<>();
	/** Player → when they last called. */
	private static final Map<UUID, Long> CALLED = new HashMap<>();

	private HailAttention() {
	}

	static void register() {
		PayloadTypeRegistry.serverboundPlay().register(Call.TYPE, Call.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Call.TYPE, (payload, context) -> call(context.player(), payload.id()));
		ServerTickEvents.END_SERVER_TICK.register(HailAttention::tick);
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			CALLED.remove(handler.player.getUUID());
			end(HELD.remove(handler.player.getUUID()));
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			HELD.clear();
			CALLED.clear();
		});
	}

	// ---- who ---------------------------------------------------------------------------------------------------------

	/** {@code mob} would stop for {@code player}'s hail: one of the people, no foe, on their feet, with nothing that can't wait. */
	static boolean stops(ServerPlayer player, Mob mob) {
		if (!mob.isAlive() || mob.isRemoved() || mob.level() != player.level() || mob.isNoAi() || mob.isSleeping() || mob.isInWater() || mob.isInLava()
			|| mob.isOnFire() || AnimalHails.animal(mob) || !Temperaments.humanoid(mob) && !RaisedPeoples.hailable(mob)) {
			return false;
		}
		if (Hails.foe(mob, player) || Engaged.with(mob, player) || Captives.bound(mob) || mob.hasAttached(Captives.CAPTIVE) || Downed.isDowned(mob)
			|| Thralls.isThrall(mob) || mob.entityTags().contains(PowersCompat.WORDS_TAG) || CaptorTalk.holds(player, mob)) {
			return false;
		}
		// (a talk holds them already, Conversations; hand in hand, at a lesson or on the way to someone, they've somewhere to be)
		if (Conversations.talking(player, mob) || Approaches.talking(mob) || HandInHand.held(mob) || TrainingPartners.busy(mob.getUUID())) {
			return false;
		}
		return !(mob instanceof PathfinderMob pm) || TalkBusy.why(pm, player) == null && !TalkBusy.occupied(pm, player);
	}

	/** {@code who} can see {@code player} wave: in front of them, in a clear line, and not too far for the light. */
	static boolean sees(LivingEntity who, ServerPlayer player) {
		if (who.isSleeping() || who.distanceTo(player) > WAVE_RANGE || !Senses.inCone(who, player) || !who.hasLineOfSight(player)) {
			return false;
		}
		// (in creative no one's senses are asked, Senses: their eyes on you are enough)
		return !(who instanceof Mob mob) || player.isCreative() || Senses.notices(mob, player, WAVE_RANGE);
	}

	// ---- stopping ----------------------------------------------------------------------------------------------------

	/** {@code player} said {@code act} to {@code who}: they stay to hear more, or go to what it set them to. */
	static void said(ServerPlayer player, LivingEntity who, Act act) {
		Held held = HELD.get(player.getUUID());
		if (held == null || held.who != who || act.mean()) {
			return;
		}
		if (SETS_OFF.contains(act) || act.topic == Topic.TRAIN) {
			end(held);
		} else if (who instanceof Mob mob && stops(player, mob)) {
			stay(player, held, mob);
		}
	}

	/** {@code who} has somewhere to go (backing off, running): nobody's hail keeps them. */
	static void let(LivingEntity who) {
		for (Held held : HELD.values()) {
			if (held.who == who) {
				end(held);
			}
		}
	}

	/** {@code mob} is stopped for {@code player}'s hail just now. */
	static boolean waiting(Mob mob, ServerPlayer player) {
		Held held = HELD.get(player.getUUID());
		return held != null && held.who == mob && held.until > 0 && !held.coming;
	}

	private static void stay(ServerPlayer player, Held held, Mob mob) {
		held.coming = false;
		held.until = mob.level().getGameTime() + STAY_TICKS;
		hold(mob, true);
		Conversations.still(mob, player);
	}

	/** They go on with their day. */
	private static void end(@Nullable Held held) {
		if (held == null || held.until == 0) {
			return;
		}
		boolean coming = held.coming;
		held.until = 0;
		held.coming = false;
		if (coming && held.who instanceof Mob mob) {
			mob.getNavigation().stop();
			if (mob.getBrain().checkMemory(MemoryModuleType.WALK_TARGET, MemoryStatus.REGISTERED)) {
				mob.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
			}
		}
		for (Held other : HELD.values()) {
			if (other != held && other.who == held.who && other.until > 0 && !other.coming) {
				// (someone else has them stopped too)
				return;
			}
		}
		hold(held.who, false);
	}

	/** Its own hold, not the talk's ({@link Conversations#hold}): one begun or ended meanwhile minds its own. */
	private static void hold(LivingEntity who, boolean on) {
		for (AttributeInstance a : new AttributeInstance[] {who.getAttribute(Attributes.MOVEMENT_SPEED), who.getAttribute(Attributes.JUMP_STRENGTH)}) {
			if (a == null) {
				continue;
			}
			if (on) {
				a.addOrUpdateTransientModifier(new AttributeModifier(HOLD, -1.0, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
			} else {
				a.removeModifier(HOLD);
			}
		}
	}

	/** On their way to see who called, or there. */
	private static void come(ServerPlayer player, Held held, Mob mob, long now) {
		if (mob.distanceTo(player) <= THERE && mob.hasLineOfSight(player)) {
			stay(player, held, mob);
			return;
		}
		if (now % WALK_EVERY != 0L) {
			return;
		}
		if (mob.getBrain().checkMemory(MemoryModuleType.WALK_TARGET, MemoryStatus.REGISTERED)) {
			mob.getBrain().setMemory(MemoryModuleType.WALK_TARGET, new WalkTarget(player.blockPosition(), WALK, 2));
		} else {
			mob.getNavigation().moveTo(player, 1.0);
		}
	}

	private static void tick(MinecraftServer server) {
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			UUID id = player.getUUID();
			LivingEntity who = PowersCompat.lockTarget(player) == null ? PowersCompat.lockFocus(player) : null;
			Held held = HELD.get(id);
			long now = player.level().getGameTime();
			if (who != null && (held == null || held.who != who)) {
				end(held);
				held = new Held(who);
				HELD.put(id, held);
				held.seen = now;
				if (who instanceof Mob mob && stops(player, mob) && Hails.hears(player, mob) && (!player.isShiftKeyDown() || sees(mob, player))) {
					stay(player, held, mob);
				}
				continue;
			}
			if (held == null) {
				continue;
			}
			if (who != null) {
				held.seen = now;
			} else if (now - held.seen > GRACE || now < held.seen) {
				HELD.remove(id);
				end(held);
				continue;
			}
			if (held.until == 0 || !(held.who instanceof Mob mob)) {
				continue;
			}
			if (now >= held.until || !player.isAlive() || mob.distanceTo(player) > LEFT || now % LOOK_EVERY == 0L && !stops(player, mob)) {
				end(held);
			} else if (held.coming) {
				come(player, held, mob, now);
			} else {
				Conversations.still(mob, player);
			}
		}
	}

	// ---- getting their attention -------------------------------------------------------------------------------------

	/** {@code player} right clicked with entity {@code id} held: a wave to one who can see them, else "Hey!". */
	static void call(ServerPlayer player, int id) {
		if (!player.isAlive() || player.isSpectator() || Downed.isDowned(player) || PowersCompat.lockTarget(player) != null) {
			return;
		}
		LivingEntity who = PowersCompat.lockFocus(player);
		ServerLevel level = player.level();
		long now = level.getGameTime();
		Long last = CALLED.get(player.getUUID());
		if (who == null || who.getId() != id || last != null && now >= last && now - last < CALL_GAP) {
			return;
		}
		if (who instanceof Mob mob && (AnimalHails.animal(mob) || Engaged.with(mob, player) || Comrades.target(mob) == player)) {
			// (an animal's right click is its own; one coming for you needs no telling)
			return;
		}
		boolean seen = sees(who, player);
		if (!seen && Gags.gagged(player)) {
			return;
		}
		CALLED.put(player.getUUID(), now);
		if (seen) {
			// (seen by everyone, heard by no one)
			PowersCompat.emote(player, PowersCompat.WAVE_EMOTE);
			Speech.say(level, player, Component.translatable("hail.jaymoskingdoms.you.wave." + level.getRandom().nextInt(Hails.YOU_LINES)), Speech.WHITE,
				Hails.SPEECH_RANGE);
		} else {
			Speech.say(level, player, Component.translatable("hail.jaymoskingdoms.you.hey"), Speech.WHITE, Hails.SPEECH_RANGE);
		}
		if (who instanceof Mob mob) {
			called(level, player, mob, seen);
		}
	}

	/** {@code mob} is waved at ({@code seen}), or "Hey!" is said to them. */
	private static void called(ServerLevel level, ServerPlayer player, Mob mob, boolean seen) {
		Vec3 from = player.getEyePosition();
		boolean heard = seen || !mob.isSleeping() && !mob.isNoAi() && Sightlines.hears(level, mob, from, HEY * Hearing.weather(level, from));
		boolean foe = Hails.foe(mob, player);
		boolean guard = Footsteps.guard(mob);
		// (glass and bars between don't hide you; a wall does)
		boolean hidden = PowersCompat.hailSight(mob, player) != PowersCompat.SIGHT_CLEAR;
		if (foe && heard) {
			// (a wave, or a word from one they've made peace with: they only stop and look)
			if (Senses.hear(mob, from, player.getUUID(), HEY, seen || player.isCreative() || Hails.truce(mob, player)) == Senses.UNHEARD) {
				mob.getLookControl().setLookAt(player);
			}
		}
		if (!seen && !player.isCreative()) {
			// (a voice like any other to whoever else is near; a call to a foe, or to a guard who can't see who it is)
			Hearing.noise(level, from, HEY, player.getUUID(), foe || guard && hidden ? Hearing.Kind.CALL : Hearing.Kind.VOICE);
		}
		if (foe || !heard) {
			return;
		}
		if (!Downed.isDowned(mob) && !Captives.bound(mob) && mob instanceof PathfinderMob pm && TalkBusy.turnsAway(pm, player)) {
			TalkBusy.hailed(level, player, pm);
			return;
		}
		Held held = HELD.get(player.getUUID());
		if (held == null || held.who != mob || !stops(player, mob)) {
			if (!mob.isNoAi() && !mob.isSleeping()) {
				mob.getLookControl().setLookAt(player, 30.0F, 30.0F);
			}
			return;
		}
		if (hidden) {
			held.coming = true;
			held.until = level.getGameTime() + COME_TICKS;
			hold(mob, false);
			come(player, held, mob, 0L);
			return;
		}
		stay(player, held, mob);
		Chats.emote(level, mob, Chats.Emote.NOD);
	}
}

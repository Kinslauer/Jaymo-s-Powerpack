package com.jaymoskingdoms;

import com.jaymoskingdoms.player.faith.Vows;
import com.jaymoskingdoms.player.skills.Renown;
import com.jaymoskingdoms.player.skills.RogueExtras;
import com.jaymoskingdoms.player.skills.RogueGambits;
import com.jaymoskingdoms.player.skills.Skills;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.Prediction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * (0.5.50) Pickpocketing: sneak up close behind a villager (MCA's too) or one of a settlement's civilians or guards, empty
 * handed, and hold use on them. Your hand goes into their pocket ({@link Reach}: the arm reaches in, for everyone to see)
 * for a while ({@link #holdTicks}): up to {@value #BASE_MAX_TICKS} ticks to start with, longer in bright light, the
 * more armour they wear, and the better their mood (an MCA villager's; a sad or crying one notices less, so does one
 * running scared), shorter in the dark or asleep. Stay behind them, matching their pace, and keep holding till it's done,
 * and you lift some of what is really in their pockets ({@link NpcPockets}: a purse, a bite to eat, their trade's things)
 * or else of what a villager carries (a farmer's wheat and bread). Andy: "nothing comes from nothing": with nothing on them
 * you're told their pockets are empty. Let go early and you just draw your hand back; fall out of reach and they slip away
 * from you.
 *
 * <p>If they turn round on you while your hand's in their pocket, you're caught: they cry thief, and where a faction's
 * law holds it's a theft seen ({@link Theft.Crime#PICKPOCKET}): reputation, and its guards after you. Done clean, anyone
 * else who sees you still counts as a witness; with no one, the mark may miss their purse later
 * ({@link Theft#NOTICE_CHANCE}). A sleeping mark can be robbed from any side.
 *
 * <p>Andy (2026-11-27): "you should be able to steal as much as they have, it just becomes easier and easier to get caught
 * as you continue on the same person. stealth level will reduce it further". A mark can be picked again and again till
 * their pockets are bare, but each lift they've already lost that day ({@link #LIFTS}) makes the next hold longer
 * ({@link #AGAIN_HOLD}) and gives them a chance to feel the hand as it comes out ({@link #feelChance}), which Stealth
 * levels take off.
 *
 * <p>(0.5.52) Every pocket picked clean is Stealth experience ({@link Skills}): the more you do it, the shorter the hold,
 * and Stealth's perks take more and reach in from the side.
 */
public final class Pickpocket {
	/** The hand stays in the pocket a random while between these (ticks), before light, armour and mood. */
	static final int BASE_MIN_TICKS = 20, BASE_MAX_TICKS = 60;
	/** Light: in pitch dark the while is this share of it, in full light this much (straight line between). */
	static final float DARK_FACTOR = 0.6F, BRIGHT_FACTOR = 1.4F;
	/** Each point of the mark's armour makes it this share longer (full iron, 15: +45%). */
	static final float ARMOR_FACTOR = 0.03F;
	/** An MCA villager's mood (-15 depressed .. +15 overjoyed): each point makes it this share longer (or shorter). */
	static final float MOOD_FACTOR = 0.025F;
	/** A mark running scared, asleep, or a guard (on top of their armour). */
	static final float PANIC_FACTOR = 0.6F, ASLEEP_FACTOR = 0.5F, GUARD_FACTOR = 1.25F;
	/** It never takes less than this (ticks). */
	static final int MIN_TICKS = 10;
	/** You're behind them when their body faces and the line to you are at least this far apart (the cosine of the angle). */
	static final double BEHIND_COS = -0.2;
	/** Once your hand's in, they must turn this far toward you to catch you (a little leeway as they walk). */
	static final double TURN_COS = 0.1;
	/** You must be this close to reach in; your hand's out of their pocket past this. */
	static final double ATTACH_RANGE = 2.0, HOLD_RANGE = 2.75;
	/** Holding use repeats every 4 ticks: no repeat for this long and you've let go. */
	static final int HOLD_GRACE = 8;
	/** How soon after one try a player may try again (ticks). */
	static final long TRY_TICKS = 20L;
	/** A mark forgets the lifts they've lost after this long with no more (ticks: a day). */
	static final long LIFTS_FORGOTTEN = 24000L;
	/** Each lift a mark has already lost makes the next hold this share longer. */
	static final float AGAIN_HOLD = 0.2F;
	/**
	 * Each lift a mark has already lost: this chance they feel the next hand come out (at most {@link #FEEL_MAX}), over
	 * {@link #FEEL_FIRST} on any lift. Andy (captive escapes, 2026-12-03): everyone can pick a pocket now (no Light Fingers
	 * lock), and Stealth levels lower the chance of being caught, so even a first lift by a green hand is sometimes felt.
	 */
	static final float FEEL_PER_LIFT = 0.15F, FEEL_MAX = 0.9F, FEEL_FIRST = 0.1F;
	/** Each Stealth level takes this share off that chance (the first page's 15 levels: 60% off at the top). */
	static final float FEEL_STEALTH = 0.04F;
	/** From what a mark carries, take this share of a stack (at least one). */
	static final float CARRIED_SHARE = 0.5F;

	/** (0.7.498) A guard's or a merchant's purse holds this many times a farmer's ({@link NpcPockets#fill}). */
	static final int RICH_FACTOR = 2;
	/** (0.7.498) Villagers in these jobs carry a fuller purse (the money changer, and the trades that sell for coin). */
	private static final Set<String> MERCHANTS = Set.of("changer", "cartographer", "librarian", "butcher", "leatherworker");

	/**
	 * Server → players who can see them: {@code playerId}'s hand is in {@code markId}'s pocket (-1: drawn back).
	 * {@code playerId} may be a crook villager's ({@code Crooks}). (0.7.568) {@code purse}: the mark wears a coin purse on
	 * the hip, so the hand goes for that.
	 */
	public record Reach(int playerId, int markId, boolean purse) implements CustomPacketPayload {
		public static final Type<Reach> TYPE = new Type<>(JaymosKingdoms.id("pickpocket_reach"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Reach> CODEC = CustomPacketPayload.codec(
			(p, buf) -> {
				buf.writeVarInt(p.playerId);
				buf.writeVarInt(p.markId + 1);
				buf.writeBoolean(p.purse);
			},
			buf -> new Reach(buf.readVarInt(), buf.readVarInt() - 1, buf.readBoolean()));

		@Override
		public Type<Reach> type() {
			return TYPE;
		}
	}

	/**
	 * (Andy's crouch overlay pick x2) Server → player: crouched and set to go through {@code markId}'s pockets, the chance
	 * they'd feel the hand come out (percent, {@link #feelPercent}); {@code markId} -1: nobody to lift from.
	 */
	public record Odds(int markId, int percent) implements CustomPacketPayload {
		public static final Type<Odds> TYPE = new Type<>(JaymosKingdoms.id("pickpocket_odds"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Odds> CODEC = CustomPacketPayload.codec(
			(p, buf) -> {
				buf.writeVarInt(p.markId + 1);
				buf.writeByte(p.percent);
			},
			buf -> new Odds(buf.readVarInt() - 1, buf.readByte() & 0xFF));

		@Override
		public Type<Odds> type() {
			return TYPE;
		}
	}

	/** A hand in a pocket: whose, since and until when, and when use was last held. */
	private static final class Lift {
		final LivingEntity mark;
		final long start, until;
		long held;
		/** A helpless mark's (downed or hogtied, from the body menu): they can't turn and catch the hand. */
		boolean helpless;

		Lift(LivingEntity mark, long start, long until) {
			this.mark = mark;
			this.start = start;
			this.until = until;
			this.held = start;
		}
	}

	/** A try just over: the mark it was on (still holding use on them does nothing more), and till when. */
	private record Rest(UUID mark, long until) {
	}

	/** Player → the pocket their hand is in. */
	private static final Map<UUID, Lift> LIFTING = new HashMap<>();
	/** How many lifts a mark has lost, and when the last was (game time). */
	record Lifts(int count, long last) {
	}

	/** Mark → the lifts they've lost lately ({@link #liftsOn}). */
	private static final Map<UUID, Lifts> LIFTS = new HashMap<>();
	/** Player → their last try. */
	private static final Map<UUID, Rest> RESTING = new HashMap<>();

	/**
	 * (0.7.642) A lift let go of (or slipped away from) before the end: whose pocket, how far the hand got and how long the
	 * whole lift was (ticks). Andy: "the bar should stay where it is even after you stop ... every meter should work this
	 * way". The next lift on the same mark carries on there; caught, done, or another mark tried, it's forgotten.
	 */
	private record Kept(UUID mark, long done, long total) {
	}

	private static final Map<UUID, Kept> KEPT = new HashMap<>();
	/** Player → the {@link Odds} they were last sent (mark id and percent). */
	private static final Map<UUID, Long> ODDS = new HashMap<>();
	/** How often (ticks) the odds of a lift are worked out for a crouched player. */
	static final int ODDS_TICKS = 5;

	private Pickpocket() {
	}

	static void register() {
		PayloadTypeRegistry.clientboundPlay().register(Reach.TYPE, Reach.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(Odds.TYPE, Odds.CODEC);
		// (registered before Quests, whose sneak-use on a plain villager opens its quests: from behind, it's a pickpocket)
		UseEntityCallback.EVENT.register((player, world, hand, entity, hit) -> {
			if (world.isClientSide() || hand != InteractionHand.MAIN_HAND || !(player instanceof ServerPlayer sp) || !(world instanceof ServerLevel level)
				|| !(entity instanceof LivingEntity mark)) {
				return InteractionResult.PASS;
			}
			long now = level.getGameTime();
			Lift lift = LIFTING.get(sp.getUUID());
			if (lift != null && lift.mark == mark) {
				// (still holding use: the hand stays in)
				lift.held = now;
				return InteractionResult.SUCCESS;
			}
			Rest rest = RESTING.get(sp.getUUID());
			if (rest != null && rest.until() > now && rest.mark().equals(mark.getUUID())) {
				// (still holding use after a try: no quests or trades popping up)
				RESTING.put(sp.getUUID(), new Rest(rest.mark(), Math.max(rest.until(), now + HOLD_GRACE)));
				return InteractionResult.SUCCESS;
			}
			if (lift != null || !markable(mark) || !sp.isShiftKeyDown() || !sp.getMainHandItem().isEmpty() || sp.isSpectator()
				|| sp.distanceTo(mark) > ATTACH_RANGE || !(asleep(mark) || FeignSick.leaning(mark, sp) || behind(sp, mark, Skills.behindCos(sp, BEHIND_COS)))) {
				return InteractionResult.PASS;
			}
			if (rest != null && rest.until() > now) {
				return InteractionResult.SUCCESS;
			}
			if (!Vows.allows(sp, "pickpocket")) {
				// (an oath or a pact that forbids it)
				return InteractionResult.SUCCESS;
			}
			start(sp, level, mark, now);
			return InteractionResult.SUCCESS;
		});
		// (someone downed or hogtied has their belt and pockets gone through on a screen from Powers' body menu: NpcPockets)
		ServerTickEvents.END_SERVER_TICK.register(Pickpocket::tick);
		ServerTickEvents.END_SERVER_TICK.register(Pickpocket::odds);
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> ODDS.remove(handler.player.getUUID()));
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			ODDS.clear();
			LIFTING.clear();
			LIFTS.clear();
			RESTING.clear();
			KEPT.clear();
		});
	}

	/** {@code player}'s hand is in {@code mark}'s pocket just now. */
	static boolean handIn(ServerPlayer player, LivingEntity mark) {
		Lift lift = LIFTING.get(player.getUUID());
		return lift != null && lift.mark == mark;
	}

	/** Has pockets worth picking: a grown villager, or a settlement's folk short of its ruler. */
	public static boolean markable(LivingEntity e) {
		// (0.7.141: not a wind dragon in disguise, whose pockets hold nothing a thief could carry)
		if (!e.isAlive() || e.isBaby() || Downed.isDowned(e) || e.getAttached(com.jaymoskingdoms.dragons.Disguises.DISGUISE) != null) {
			return false;
		}
		// ((Andy, 2026-12-03) and the one who keeps a camp's chains, with the key on him: CampNights; and a camp's chief with
		// the key to the chest a captive's gear is locked in: CampLoot)
		// ((Andy, 2026-12-03) and one leaning over a captive faking sick, his knife at his belt: FeignSick)
		return e instanceof Villager || e instanceof Folk folk && !folk.leader() || CampNights.keyOn(e) || CampLoot.keyOn(e) || FeignSick.knifeOn(e);
	}

	/** {@code player} is set to go through {@code mark}'s pockets (or is at it): sneaking, empty-handed, close, and behind them or by their bed. */
	static boolean poised(ServerPlayer player, LivingEntity mark) {
		return handIn(player, mark) || markable(mark) && player.isShiftKeyDown() && player.getMainHandItem().isEmpty()
			&& player.distanceTo(mark) <= ATTACH_RANGE && (asleep(mark) || behind(player, mark, Skills.behindCos(player, BEHIND_COS)));
	}

	/** {@code mark} is asleep: in a bed, or lying (or dozing) at a camp's night ({@link CampNights}). */
	private static boolean asleep(LivingEntity mark) {
		return mark.isSleeping() || CampNights.asleep(mark);
	}

	/** Has pockets to go through as they lie: a grown villager or a settlement's folk (not its ruler), downed or hogtied. */
	static boolean searchable(LivingEntity e) {
		if (!e.isAlive() || e.isBaby() || e.getAttached(com.jaymoskingdoms.dragons.Disguises.DISGUISE) != null
			|| !NpcPockets.has(e)) {
			return false;
		}
		return Downed.isDowned(e) || com.jaymoskingdoms.forms.Lasso.hogtied(e);
	}

	/** {@code player} is behind {@code mark}: the way its body faces and the line to them are at least this far apart. */
	private static boolean behind(ServerPlayer player, LivingEntity mark, double behindCos) {
		Vec3 facing = Vec3.directionFromRotation(0.0F, mark.yBodyRot);
		Vec3 to = player.position().subtract(mark.position()).multiply(1.0, 0.0, 1.0);
		if (to.lengthSqr() < 1.0E-6) {
			return true;
		}
		return facing.dot(to.normalize()) <= behindCos;
	}

	/**
	 * How long {@code player}'s hand must stay in {@code mark}'s pocket (ticks): a random while, longer in the light, on
	 * an armoured mark, a guard or a cheerful one, shorter in the dark, on a sad, scared or sleeping one.
	 */
	static int holdTicks(ServerPlayer player, ServerLevel level, LivingEntity mark, RandomSource random) {
		float ticks = BASE_MIN_TICKS + random.nextInt(BASE_MAX_TICKS - BASE_MIN_TICKS + 1);
		int light = level.getMaxLocalRawBrightness(mark.blockPosition());
		ticks *= Mth.lerp(light / 15.0F, DARK_FACTOR, BRIGHT_FACTOR);
		ticks *= 1.0F + ARMOR_FACTOR * mark.getArmorValue();
		if (mark instanceof Villager v) {
			ticks *= 1.0F + MOOD_FACTOR * McaCompat.mood(v);
			if (v.getBrain().hasMemoryValue(MemoryModuleType.IS_PANICKING) || McaCompat.panicking(v)) {
				ticks *= PANIC_FACTOR;
			}
		}
		if (mark instanceof Folk folk && folk.combatant() && !Skills.ghost(player)) {
			ticks *= GUARD_FACTOR;
		}
		if (asleep(mark)) {
			ticks *= ASLEEP_FACTOR;
		}
		// (0.5.52) the more pockets you've picked, the lighter your hand (Skills: practice, Light Fingers); where they know
		// you for a Rogue, they keep a hand on their purses (Renown)
		ticks = Skills.holdTicks(player, ticks);
		// (class trees) Nimble Fingers; and a mark a Cutpurse King fumbled keeps a hand on their purse
		ticks *= RogueExtras.fingers(player);
		if (RogueExtras.wary(mark, level.getGameTime())) {
			ticks *= RogueExtras.WARY_FACTOR;
		}
		// (Andy) each lift they've already lost today, they keep a hand nearer their pockets
		ticks *= 1.0F + AGAIN_HOLD * liftsOn(mark, level.getGameTime());
		if (Renown.knownRogue(player, law(level, mark))) {
			ticks *= Renown.ROGUE_WARY;
		}
		return Math.max(MIN_TICKS, Math.round(ticks));
	}

	private static void start(ServerPlayer player, ServerLevel level, LivingEntity mark, long now) {
		Kept kept = KEPT.remove(player.getUUID());
		Lift lift;
		if (kept != null && kept.mark().equals(mark.getUUID())) {
			// (0.7.642) the hand goes back in as deep as it got
			lift = new Lift(mark, now - kept.done(), now - kept.done() + kept.total());
			lift.held = now;
		} else {
			lift = new Lift(mark, now, now + holdTicks(player, level, mark, level.getRandom()));
		}
		LIFTING.put(player.getUUID(), lift);
		// the hand goes for the purse on their hip, if they wear one (NpcPockets#showPurse)
		reach(player, mark.getId(), mark instanceof Mob m && NpcPockets.has(m) && NpcPockets.wearsPurse(level, m));
	}

	/** Tells everyone who can see {@code player} where their hand is ({@code markId}, or -1: drawn back). */
	private static void reach(ServerPlayer player, int markId) {
		reach(player, markId, false);
	}

	/**
	 * (0.7.568) Tells everyone who can see {@code who} (a player, or a crook) where their hand is ({@code markId}, or -1:
	 * drawn back), and whether it goes for a purse on the mark's hip.
	 */
	public static void reach(Entity who, int markId, boolean purse) {
		Reach packet = new Reach(who.getId(), markId, purse);
		List<ServerPlayer> to = new ArrayList<>(PlayerLookup.tracking(who));
		if (who instanceof ServerPlayer self) {
			to.add(self);
		}
		for (ServerPlayer p : to) {
			if (ServerPlayNetworking.canSend(p, Reach.TYPE)) {
				ServerPlayNetworking.send(p, packet);
			}
		}
	}

	private static void tick(MinecraftServer server) {
		if (LIFTING.isEmpty()) {
			return;
		}
		for (Iterator<Map.Entry<UUID, Lift>> it = LIFTING.entrySet().iterator(); it.hasNext();) {
			var e = it.next();
			Lift lift = e.getValue();
			ServerPlayer player = server.getPlayerList().getPlayer(e.getKey());
			if (player == null) {
				it.remove();
				continue;
			}
			LivingEntity mark = lift.mark;
			if (!(player.level() instanceof ServerLevel level) || !player.isAlive() || !mark.isAlive() || mark.isRemoved() || mark.level() != level) {
				it.remove();
				end(player, mark, 0L);
				continue;
			}
			long now = level.getGameTime();
			if (now - lift.held > HOLD_GRACE) {
				it.remove();
				keep(player, lift);
				end(player, mark, now);
				player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.pickpocket.let_go").withStyle(ChatFormatting.GRAY));
			} else if (player.distanceTo(mark) > HOLD_RANGE) {
				it.remove();
				keep(player, lift);
				end(player, mark, now);
				player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.pickpocket.slipped_away", mark.getDisplayName())
					.withStyle(ChatFormatting.GRAY));
			} else if (!lift.helpless && !asleep(mark) && !FeignSick.leaning(mark, player) && !behind(player, mark, Skills.turnCos(player, TURN_COS))) {
				it.remove();
				end(player, mark, now);
				caught(player, level, mark, law(level, mark));
			} else if (now >= lift.until) {
				it.remove();
				end(player, mark, now);
				// ((Andy, 2026-12-03) a hand at the knife of one leaning over you is felt more often: FeignSick)
				float feel = FeignSick.leaning(mark, player) ? FeignSick.grabFeel(player) : feelChance(player, mark, now);
				if (!lift.helpless && !asleep(mark) && level.getRandom().nextFloat() < feel) {
					// (Andy) picked again and again, they feel the hand come out this time
					caught(player, level, mark, law(level, mark));
				} else {
					pick(player, level, mark, now);
				}
			} else if ((now - lift.start) % 2 == 0) {
				HudBars.hold(player, "pickpocket", (now - lift.start) / (float)(lift.until - lift.start), HudBars.GREY,
					Component.translatable("bar.jaymoskingdoms.pickpocket", mark.getDisplayName()), true);
			}
		}
	}

	/** (0.7.642) A lift stopped short: how far it got is kept for the next try on that mark ({@link Kept}). */
	private static void keep(ServerPlayer player, Lift lift) {
		long done = Math.min(lift.held - lift.start, lift.until - lift.start - 1);
		if (done > 0) {
			KEPT.put(player.getUUID(), new Kept(lift.mark.getUUID(), done, lift.until - lift.start));
		}
	}

	/**
	 * (Andy's crouch overlay pick x2) Tells each crouched player whose pocket their hand would go in, and the chance they'd
	 * feel it ({@link Odds}): of the ones they're set to rob ({@link #poised}, or one leaning over them faking sick), the one
	 * they look at most. Sent only when it changes.
	 */
	private static void odds(MinecraftServer server) {
		if (server.getTickCount() % ODDS_TICKS != 0) {
			return;
		}
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			LivingEntity best = null;
			int percent = 0;
			if (player.isShiftKeyDown() && player.getMainHandItem().isEmpty() && player.isAlive() && !player.isSpectator()) {
				Vec3 look = player.getLookAngle();
				double most = -2.0;
				for (LivingEntity mark : player.level().getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(HOLD_RANGE),
					e -> e != player && (poised(player, e) || FeignSick.leaning(e, player) && markable(e)))) {
					Vec3 to = mark.getBoundingBox().getCenter().subtract(player.getEyePosition());
					double dot = to.lengthSqr() < 1.0E-6 ? 1.0 : look.dot(to.normalize());
					if (dot > most) {
						most = dot;
						best = mark;
					}
				}
				if (best != null) {
					percent = feelPercent(player, best, player.level().getGameTime());
				}
			}
			int id = best == null ? -1 : best.getId();
			long key = (long) id << 8 | percent;
			Long last = ODDS.put(player.getUUID(), key);
			if ((last == null ? (long) -1 << 8 : last) != key && ServerPlayNetworking.canSend(player, Odds.TYPE)) {
				ServerPlayNetworking.send(player, new Odds(id, percent));
			}
		}
	}

	/** The chance {@code mark} feels {@code player}'s hand come out this lift, as a percent: none asleep or helpless. */
	static int feelPercent(ServerPlayer player, LivingEntity mark, long now) {
		Lift lift = LIFTING.get(player.getUUID());
		if (asleep(mark) || lift != null && lift.mark == mark && lift.helpless || searchable(mark)) {
			return 0;
		}
		float feel = FeignSick.leaning(mark, player) ? FeignSick.grabFeel(player) : feelChance(player, mark, now);
		return Mth.clamp(Math.round(feel * 100.0F), 0, 100);
	}

	/** {@code player}'s hand is out of {@code mark}'s pocket. */
	private static void end(ServerPlayer player, LivingEntity mark, long now) {
		RESTING.put(player.getUUID(), new Rest(mark.getUUID(), now + TRY_TICKS));
		reach(player, -1);
	}

	/** Whose law holds over {@code mark} (null: none, or a camp's). */
	public static @Nullable Faction law(ServerLevel level, LivingEntity mark) {
		Faction f = mark instanceof Folk folk ? Factions.get(level.getServer(), folk.factionId()) : Theft.lawAt(level, mark.blockPosition());
		return f == null || f.fallen() || f.type() == FactionType.BARBARIAN ? null : f;
	}

	/** How many lifts {@code mark} has lost lately (forgotten a day after the last). */
	static int liftsOn(LivingEntity mark, long now) {
		Lifts lifts = LIFTS.get(mark.getUUID());
		return lifts == null || now - lifts.last() > LIFTS_FORGOTTEN || now < lifts.last() ? 0 : lifts.count();
	}

	/**
	 * The chance {@code mark} feels {@code player}'s hand come out of their pocket: nothing the first time, more with each lift
	 * they've already lost, less the higher {@code player}'s Stealth.
	 */
	static float feelChance(ServerPlayer player, LivingEntity mark, long now) {
		int lifts = Math.max(0, liftsOn(mark, now));
		int stealth = Skills.level(Skills.of(player).xp(Skills.Pillar.STEALTH), Skills.MAX_LEVEL);
		return Math.min(FEEL_MAX, FEEL_FIRST + FEEL_PER_LIFT * lifts) * Math.max(0.0F, 1.0F - FEEL_STEALTH * stealth);
	}

	/** Whether anything is left to lift from {@code mark}: their pockets, or what a villager carries. */
	public static boolean hasAnything(ServerLevel level, LivingEntity mark) {
		if (CampNights.keyOn(mark) || CampLoot.keyOn(mark) || FeignSick.knifeOn(mark)) {
			return true;
		}
		if (mark instanceof net.minecraft.world.entity.Mob mob && NpcPockets.pockets(level, mob).stream().anyMatch(s -> !s.isEmpty())) {
			return true;
		}
		return mark instanceof Villager v && !v.getInventory().isEmpty();
	}

	/** Held long enough and never seen by the mark: something lifted (or told they have nothing). Returns whether anything was. */
	private static boolean pick(ServerPlayer player, ServerLevel level, LivingEntity mark, long now) {
		RandomSource random = level.getRandom();
		Faction f = law(level, mark);
		int before = liftsOn(mark, now);
		ItemStack loot = loot(player, mark, random);
		if (!loot.isEmpty()) {
			LIFTS.put(mark.getUUID(), new Lifts(before + 1, now));
		}
		// (0.5.52) a pocket picked is Stealth practice: one found empty teaches only the first time
		int xp = !loot.isEmpty() || before == 0 ? Skills.pickedClean(player, !loot.isEmpty(), mark instanceof Folk folk && folk.combatant(), asleep(mark)) : 0;
		Component gained = xp > 0 ? Component.translatable("message.jaymoskingdoms.pickpocket.xp", xp).withStyle(ChatFormatting.DARK_GREEN) : Component.empty();
		if (loot.isEmpty()) {
			player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.pickpocket.empty", mark.getDisplayName()).withStyle(ChatFormatting.GRAY).append(gained));
		} else {
			player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.pickpocket.lifted", loot.getCount(), loot.getHoverName(),
				mark.getDisplayName()).withStyle(ChatFormatting.GRAY).append(gained));
			level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ITEM_PICKUP, SoundSource.PLAYERS, 0.2F, 1.4F);
			StoryRoads.thief(player, "lift");
			// (a dark master of Jaymo's Powers may have asked for this: take something from a beggar)
			PowersCompat.lifted(player, mark, Drifters.is(mark));
			if (f != null) {
				// (lifted where a realm's law holds: its merchants and guards will know it)
				StolenGoods.mark(level, loot, f, player, false);
			}
			if (!player.getInventory().add(loot) && !loot.isEmpty()) {
				player.drop(loot, false, Prediction.SERVER_ONLY);
			}
		}
		if (f != null) {
			// (the mark didn't feel it, but anyone else watching did; unseen, they may miss it later)
			List<LivingEntity> seen = new ArrayList<>(Theft.crimeWitnesses(level, f, player));
			seen.remove(mark);
			Theft.commit(player, level, f, Theft.Crime.PICKPOCKET, null, true, seen);
		}
		return !loot.isEmpty();
	}

	/**
	 * (0.7.245) A mana spirit's hand in {@code mark}'s pocket (Thessaly's unseen hand): the mark never feels it, so it is as a
	 * pocket picked clean. A villager or a settlement's folk (not its ruler) with something on them; false if not.
	 */
	public static boolean liftBySpirit(ServerPlayer player, LivingEntity mark) {
		if (!markable(mark) || !(player.level() instanceof ServerLevel level) || !hasAnything(level, mark)) {
			return false;
		}
		return pick(player, level, mark, level.getGameTime());
	}

	/** The mark turned and saw: they round on {@code player}, and where a faction's law holds, it's a theft they saw. */
	private static void caught(ServerPlayer player, ServerLevel level, LivingEntity mark, @Nullable Faction f) {
		if (mark.isSleeping()) {
			mark.stopSleeping();
		}
		if (CampNights.asleep(mark)) {
			CampNights.noise(level, mark.position(), true);
		}
		if (StoryHard.shackled(player) && mark instanceof Mob captor && CaptiveConduct.captor(captor, StoryHard.shackleCamp(player))) {
			// ((Andy, 2026-12-03) a captive's hand in a captor's coat, the keeper's after his key: that's acting up, CampNights)
			captor.getLookControl().setLookAt(player);
			CaptiveConduct.actUp(player, "lifted");
			return;
		}
		if (mark instanceof Mob mob) {
			mob.getLookControl().setLookAt(player);
		}
		// (class trees) a Cutpurse King's fumble only makes the mark wary
		if (RogueExtras.fumbled(player, level, mark)) {
			return;
		}
		player.sendSystemMessage(Component.translatable("message.jaymoskingdoms.pickpocket.caught", mark.getDisplayName()).withStyle(ChatFormatting.RED));
		// (0.7.109) they won't forget the hand in their pocket
		Recollections.remember(mark, player, Recollections.Kind.ROBBED, Component.empty());
		if (TemperamentWays.caught(player, level, mark)) {
			// (temperament picks) a greedy one's cut to keep quiet, a kindhearted one asking why: no cry, no law
			return;
		}
		if (f != null && !Wars.enemy(player, f)) {
			List<LivingEntity> seen = new ArrayList<>(Theft.crimeWitnesses(level, f, player));
			seen.remove(mark);
			seen.addFirst(mark);
			// (0.7.102) the mark turned and looked: close enough, a hood doesn't hide whose hand it was
			Identities.recognise(level, player, f, seen, mark);
			Theft.commit(player, level, f, Theft.Crime.PICKPOCKET, null, false, seen);
		} else {
			// (no law here: they only shout)
			Speech.say(level, mark, Component.translatable("message.jaymoskingdoms.theft.cry.pickpocket." + level.getRandom().nextInt(Theft.SHOUT_VARIANTS)),
				Speech.RED, Theft.SHOUT_RANGE);
			level.playSound(null, mark.getX(), mark.getY(), mark.getZ(), SoundEvents.VILLAGER_NO, SoundSource.NEUTRAL, 1.2F, 1.0F);
		}
	}

	/** (0.7.498) A guard or a merchant carries more coin than a farmer. */
	public static boolean rich(LivingEntity mark) {
		if (Downed.isGuard(mark)) {
			return true;
		}
		return mark instanceof Villager v && MERCHANTS.contains(
			net.minecraft.core.registries.BuiltInRegistries.VILLAGER_PROFESSION.getKey(v.getVillagerData().profession().value()).getPath());
	}

	/**
	 * What {@code mark} has on them: their held weapon (Lift Weapon), a share of a stack from their pockets, or else of what a
	 * villager carries; nothing if they have nothing (Andy: "nothing comes from nothing").
	 */
	private static ItemStack loot(ServerPlayer player, LivingEntity mark, RandomSource random) {
		// (Lift Weapon: what they hold in their hand comes first)
		// (the knife at the belt of one leaning over a captive faking sick: FeignSick)
		ItemStack knife = FeignSick.liftKnife(player, mark);
		if (!knife.isEmpty()) {
			return knife;
		}
		// (the keeper's key to the camp's chains is what a hand in his coat is after: CampNights)
		ItemStack key = CampNights.liftKey(mark);
		if (!key.isEmpty()) {
			return key;
		}
		// (and the chief's, to the chest a captive's gear is locked in: CampLoot)
		key = CampLoot.liftKey(mark);
		if (!key.isEmpty()) {
			return key;
		}
		ItemStack weapon = RogueGambits.lifted(player, mark);
		if (!weapon.isEmpty()) {
			return weapon;
		}
		// what is really in their pockets (NpcPockets: a purse, a bite to eat, their trade's things, their house key)
		if (mark instanceof net.minecraft.world.entity.Mob mob && NpcPockets.has(mob) && mark.level() instanceof ServerLevel level) {
			ItemStack pocketed = NpcPockets.lift(level, mob, random, Skills.carriedShare(player, CARRIED_SHARE));
			if (!pocketed.isEmpty()) {
				return pocketed;
			}
		}
		if (mark instanceof Villager v) {
			SimpleContainer bag = v.getInventory();
			List<Integer> full = new ArrayList<>();
			for (int slot = 0; slot < bag.getContainerSize(); slot++) {
				if (!bag.getItem(slot).isEmpty()) {
					full.add(slot);
				}
			}
			if (!full.isEmpty()) {
				ItemStack stack = bag.getItem(full.get(random.nextInt(full.size())));
				int take = Math.max(1, Math.round(stack.getCount() * Skills.carriedShare(player, CARRIED_SHARE)));
				bag.setChanged();
				return stack.split(take);
			}
		}
		return ItemStack.EMPTY;
	}
}

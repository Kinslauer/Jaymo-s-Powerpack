package com.jaymoskingdoms;

import com.jaymoskingdoms.fight.stealth.ScentTrails;
import com.jaymoskingdoms.night.vampires.Vampires;
import com.jaymoskingdoms.player.skills.Skills;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.parrot.Parrot;
import net.minecraft.world.entity.animal.wolf.Wolf;
import net.minecraft.world.entity.animal.wolf.WolfSoundVariants;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Andy (2026-12-03, the captive-escape picks, wave 6): the chase. When a camp misses a captive who got loose
 * ({@link LifeStory#startHunt}), a tracking party goes after them.
 * <ul>
 * <li><b>Who</b>: {@link #LEAST} to {@link #MOST} of its band (as a hunting party is picked: not its chief nor its keeper),
 * led by the camp's watch beast ({@link CampNights#beastOf}), let off its post. A pirate cove's parrot stays.</li>
 * <li><b>Following</b>: they follow your real footsteps ({@link ScentTrails#trail}), the beast at a fast walk. Steps older
 * than {@link ScentTrails#HELD_TICKS} (five minutes) are gone; rain thins the scent to {@link #RAIN_AGE}; a carried body
 * bleeds, and its trail stays.</li>
 * <li><b>Breaking the scent</b>: water leaves none, so they lose you at the bank and cast up and down it
 * ({@link #CAST_TICKS}); then they search about the last step a few minutes more ({@link #SEARCH_TICKS}) before giving up.</li>
 * <li><b>Hiding</b> ({@link #hidden}): crouched in tall grass, bushes or leaves, or in the dark, you're passed by: no tracker
 * sees you. A good Stealth ({@link #STEALTH_ANYWHERE}) hides you crouched anywhere but close by. Only the beast, within
 * {@link #SNIFF_OUT}, sniffs you out, unless you've been through water since it last had your scent.</li>
 * <li><b>Giving up</b>: the trail lost and searched for in vain, or the day out ({@link LifeStory#HUNT_TICKS}): they go home
 * grumbling, and the beast to its post.</li>
 * <li><b>Caught</b>: out cold from the slap, and carried back over a shoulder as a hunting party carries a captive
 * ({@link TakenAlive}: a black screen with the march heard through it), to the chains again. Anyone who got out with you
 * and is still at your side is chained again too ({@link PrisonTalk#caughtWith}).</li>
 * <li><b>Warning</b>: the beast bays when it picks your trail up again (heard far), and at night they carry torches.</li>
 * </ul>
 * Chases aren't saved: after a restart the beast is back at its post and the band at home.
 */
final class CampChase {
	/** The tracking party's size. */
	static final int LEAST = 3, MOST = 5;
	/** Its band is picked from this near the camp's middle. */
	static final double CAMP_REACH = 48.0;
	/** The beast smells a footstep this far from it; a tracker sees you this far. */
	static final double SNIFF = 12.0, SIGHT = 32.0;
	/** Rain thins a scent to this age (ticks). */
	static final int RAIN_AGE = 1800;
	/** The beast sniffs out one hiding this near. */
	static final double SNIFF_OUT = 4.0;
	/** Light at or under this is dark enough to hide in. */
	static final int DARK = 4;
	/** A Stealth level at which crouching anywhere hides you, but from one within {@link #CLOSE}. */
	static final int STEALTH_ANYWHERE = 3;
	static final double CLOSE = 8.0;
	/** Casting about the lost trail (ticks), then searching about the last step, then home; how wide they cast (blocks). */
	static final long CAST_TICKS = 1200L, SEARCH_TICKS = 3600L;
	static final int CAST_WIDE = 16, CAST_EVERY = 60;
	/** Within reach to catch you; how long you're out cold (ticks); how long they wait over you before going home (ticks). */
	static final double CATCH = 1.8;
	static final int OUT_TICKS = 200, HOLD_TICKS = 300;
	/** Speeds: the beast's fast walk on a trail, running at one seen, walking home. */
	static final double TRAIL_SPEED = 1.0, RUN_SPEED = 1.25, HOME_SPEED = 0.6;
	/** A tracker keeps this near the lead. */
	static final double FOLLOW = 4.0;
	/** The beast is back at its post this near; or put back there after this long with nobody near (ticks). */
	static final double POST_NEAR = 1.5;
	static final long POST_TICKS = 1200L;
	static final double VANISH_RANGE = 32.0;
	/** Driven this often (ticks); how far their words carry. */
	static final int TICK = 10;
	static final double SPEECH = 32.0;
	static final int LINES = 2;

	enum Phase {
		/** On the trail, or after one in sight. */
		TRAIL,
		/** Lost at the last step: casting about, then searching. */
		LOST,
		/** Caught them: standing over them while they're taken. */
		CAUGHT
	}

	private static final class Chase {
		final UUID quarry;
		final int camp;
		final BlockPos center;
		final List<Mob> men = new ArrayList<>();
		final Set<Mob> torched = new HashSet<>();
		@Nullable Mob beast;
		@Nullable BlockPos post;
		Phase phase = Phase.TRAIL;
		/** Where the trail was last had, and when that step was made; when it was lost; when they last saw water. */
		Vec3 last;
		long scentTime = Long.MIN_VALUE;
		long lostAt = -1L, wetAt = Long.MIN_VALUE, caughtAt;
		final long until;
		long nextCast;

		Chase(UUID quarry, int camp, BlockPos center, Vec3 last, long until) {
			this.quarry = quarry;
			this.camp = camp;
			this.center = center;
			this.last = last;
			this.until = until;
		}

		@Nullable Mob lead() {
			if (this.beast != null) {
				return this.beast;
			}
			return this.men.isEmpty() ? null : this.men.getFirst();
		}
	}

	/** A beast walking back to its post, to be tied up there again. */
	private record Return(Mob beast, BlockPos post, long since) {
	}

	private static final Map<UUID, Chase> CHASES = new HashMap<>();
	private static final List<Return> RETURNS = new ArrayList<>();

	private CampChase() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(CampChase::tick);
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			// (the beasts are tied up again before the world's saved)
			for (Chase c : CHASES.values()) {
				untorch(c);
				if (c.beast != null && c.post != null) {
					tie(c.beast, c.post);
				}
			}
			for (Return r : RETURNS) {
				tie(r.beast(), r.post());
			}
			CHASES.clear();
			RETURNS.clear();
		});
	}

	/** {@code m} is on an escaped captive's trail. */
	static boolean tracking(Mob m) {
		for (Chase c : CHASES.values()) {
			if (c.men.contains(m) || c.beast == m) {
				return true;
			}
		}
		return false;
	}

	/**
	 * Whether {@code m} sees {@code player}: in sight, in front, within {@link #SIGHT}, and not {@link #hidden} from it. Also
	 * the camp's raiders hunting a loose captive go by this ({@link LifeStory}).
	 */
	static boolean spots(Mob m, ServerPlayer player) {
		return Exposure.sees(m, player, SIGHT) && !hidden(player, m.distanceTo(player));
	}

	/**
	 * {@code player} is hidden from one {@code distance} off: crouched in tall grass, bushes or leaves, or in the dark; or,
	 * with a good Stealth, crouched anywhere but close.
	 */
	static boolean hidden(ServerPlayer player, double distance) {
		if (!player.isShiftKeyDown() && !player.isCrouching()) {
			return false;
		}
		ServerLevel level = player.level();
		BlockPos feet = player.blockPosition();
		if (cover(level.getBlockState(feet)) || cover(level.getBlockState(feet.above()))) {
			return true;
		}
		if (level.getMaxLocalRawBrightness(feet) <= DARK) {
			return true;
		}
		return distance >= CLOSE && Skills.of(player).level(Skills.Pillar.STEALTH) >= STEALTH_ANYWHERE;
	}

	private static boolean cover(BlockState state) {
		return state.is(BlockTags.LEAVES) || state.is(BlockTags.REPLACEABLE_BY_TREES) || state.is(Blocks.SWEET_BERRY_BUSH)
			|| state.is(BlockTags.SAPLINGS);
	}

	// ---- setting out --------------------------------------------------------------------------------------------------

	/** Camp {@code camp} misses {@code player}: a tracking party sets out on their trail, led by its beast. */
	static void start(ServerPlayer player, int camp) {
		if (CHASES.containsKey(player.getUUID()) || !player.isAlive()) {
			return;
		}
		ServerLevel level = player.level();
		MinecraftServer server = level.getServer();
		Faction f = Factions.get(server, camp);
		if (f == null || f.fallen()) {
			return;
		}
		Camps.CampData data = Camps.data(server, camp);
		BlockPos center = data != null ? data.center() : f.seat();
		RandomSource random = level.getRandom();
		long now = level.getGameTime();
		Chase c = new Chase(player.getUUID(), camp, center, Vec3.atCenterOf(center), now + LifeStory.HUNT_TICKS);
		int size = LEAST + random.nextInt(MOST - LEAST + 1);
		level.getEntitiesOfClass(Mob.class, new AABB(center).inflate(CAMP_REACH), m -> HuntingParties.member(m, f) && !CallForHelp.member(m))
			.stream().sorted(Comparator.comparingDouble(m -> m.distanceToSqr(Vec3.atCenterOf(center)))).limit(size).forEach(c.men::add);
		Mob beast = CampNights.beastOf(level, camp, center);
		if (beast != null && !(beast instanceof Parrot) && !Downed.isDowned(beast)) {
			c.beast = beast;
			c.post = beast.blockPosition();
			c.last = beast.position();
			// (let off its post to lead them)
			beast.setNoAi(false);
		}
		if (c.men.isEmpty() && c.beast == null) {
			return;
		}
		if (Vampires.night(level.getOverworldClockTime())) {
			for (Mob m : c.men) {
				if (m.getItemBySlot(EquipmentSlot.OFFHAND).isEmpty()) {
					m.setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(Items.TORCH));
					c.torched.add(m);
				}
			}
		}
		CHASES.put(player.getUUID(), c);
		say(level, c.men, "out");
		bay(level, c);
		JaymosKingdoms.LOGGER.info("Camp {} sends {} trackers{} after {}", camp, c.men.size(), c.beast != null ? " and its beast" : "", player.getScoreboardName());
	}

	// ---- the chase ----------------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		if (CHASES.isEmpty() && RETURNS.isEmpty()) {
			return;
		}
		long now = Factions.level(server).getGameTime();
		for (Chase c : CHASES.values()) {
			ServerPlayer p = server.getPlayerList().getPlayer(c.quarry);
			if (p != null && p.isInWater()) {
				c.wetAt = now;
			}
		}
		if (now % TICK != 0) {
			return;
		}
		for (Chase c : List.copyOf(CHASES.values())) {
			drive(server, c, now);
		}
		for (Iterator<Return> it = RETURNS.iterator(); it.hasNext();) {
			Return r = it.next();
			Mob b = r.beast();
			if (!b.isAlive() || b.isRemoved()) {
				it.remove();
				continue;
			}
			boolean there = b.position().distanceToSqr(Vec3.atBottomCenterOf(r.post())) <= POST_NEAR * POST_NEAR;
			if (there || now - r.since() > POST_TICKS
				&& b.level().getNearestPlayer(b.getX(), b.getY(), b.getZ(), VANISH_RANGE, false) == null) {
				tie(b, r.post());
				it.remove();
			} else if (b.getNavigation().isDone() || now % 40L == 0L) {
				b.getNavigation().moveTo(r.post().getX() + 0.5, r.post().getY(), r.post().getZ() + 0.5, HOME_SPEED);
			}
		}
	}

	private static void drive(MinecraftServer server, Chase c, long now) {
		ServerPlayer player = server.getPlayerList().getPlayer(c.quarry);
		c.men.removeIf(m -> !m.isAlive() || m.isRemoved() || Downed.isDowned(m) || player != null && m.level() != player.level());
		if (c.beast != null && (!c.beast.isAlive() || c.beast.isRemoved() || Downed.isDowned(c.beast))) {
			c.beast = null;
		}
		if (player == null || !player.isAlive() || player.isSpectator() || StoryHard.shackled(player) || c.lead() == null
			|| c.lead().level() != player.level()) {
			end(c);
			return;
		}
		ServerLevel level = player.level();
		if (c.phase == Phase.CAUGHT) {
			if (now - c.caughtAt > HOLD_TICKS) {
				end(c);
			}
			return;
		}
		if (Downed.isDowned(player)) {
			// (down some other way, with them about: theirs to take back)
			caught(level, c, null, player, now);
			return;
		}
		if (now > c.until) {
			giveUp(level, c, player);
			return;
		}
		Mob lead = c.lead();
		// seen? (or, hiding, sniffed out by the beast when it's close, unless they've been through water since it had their scent)
		boolean seen = false;
		for (Mob m : c.men) {
			if (spots(m, player)) {
				seen = true;
				break;
			}
		}
		if (!seen && c.beast != null) {
			double d = c.beast.distanceTo(player);
			seen = Exposure.sees(c.beast, player, SIGHT) && !hidden(player, d) || d <= SNIFF_OUT && c.wetAt <= c.scentTime;
		}
		if (seen) {
			if (c.phase == Phase.LOST) {
				bay(level, c);
				say(level, c.men, "found");
			}
			c.phase = Phase.TRAIL;
			c.lostAt = -1L;
			c.last = player.position();
			c.scentTime = now;
			for (Mob m : c.men) {
				if (m.distanceTo(player) <= CATCH) {
					caught(level, c, m, player, now);
					return;
				}
				m.getNavigation().moveTo(player, RUN_SPEED);
			}
			if (c.beast != null) {
				if (c.beast.distanceTo(player) > 2.0) {
					c.beast.getNavigation().moveTo(player, RUN_SPEED);
				} else {
					c.beast.getNavigation().stop();
				}
			}
			return;
		}
		// the trail
		ScentTrails.Scent s = ScentTrails.trail(c.quarry, level, lead.position(), SNIFF, c.scentTime, ScentTrails.HELD_TICKS, RAIN_AGE);
		if (s != null) {
			if (c.phase == Phase.LOST) {
				// (picked it up again)
				bay(level, c);
				say(level, c.men, "found");
			}
			c.phase = Phase.TRAIL;
			c.lostAt = -1L;
			c.last = s.at();
			c.scentTime = s.time();
			go(lead, s.at(), TRAIL_SPEED);
		} else if (lead.position().distanceToSqr(c.last) > FOLLOW * FOLLOW && c.phase == Phase.TRAIL) {
			// (to where it was last had)
			go(lead, c.last, TRAIL_SPEED);
		} else {
			if (c.phase != Phase.LOST) {
				c.phase = Phase.LOST;
				c.lostAt = now;
				say(level, c.men, "lost");
			}
			if (now - c.lostAt > CAST_TICKS + SEARCH_TICKS) {
				giveUp(level, c, player);
				return;
			}
			if (now >= c.nextCast || lead.getNavigation().isDone()) {
				// casting up and down the bank, then searching about the last step
				RandomSource random = level.getRandom();
				c.nextCast = now + CAST_EVERY + random.nextInt(CAST_EVERY);
				int wide = now - c.lostAt <= CAST_TICKS ? CAST_WIDE : CAST_WIDE * 2;
				go(lead, c.last.add(random.nextInt(wide * 2 + 1) - wide, 0.0, random.nextInt(wide * 2 + 1) - wide), TRAIL_SPEED * 0.8);
			}
		}
		for (Mob m : c.men) {
			if (m != lead && m.distanceTo(lead) > FOLLOW && (m.getNavigation().isDone() || now % 40L == 0L)) {
				m.getNavigation().moveTo(lead, TRAIL_SPEED);
			}
		}
	}

	private static void go(Mob m, Vec3 to, double speed) {
		BlockPos at = BlockPos.containing(to);
		if (m.level() instanceof ServerLevel level && !Loaded.made(level, at)) {
			return;
		}
		m.getNavigation().moveTo(to.x, to.y, to.z, speed);
	}

	/**
	 * Caught: {@code by} slaps {@code player} out cold (if they aren't down already), the camp's people take them back over
	 * a shoulder ({@link TakenAlive}), and whoever got out with them is chained again.
	 */
	private static void caught(ServerLevel level, Chase c, @Nullable Mob by, ServerPlayer player, long now) {
		c.phase = Phase.CAUGHT;
		c.caughtAt = now;
		if (by != null) {
			by.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
			level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PLAYER_ATTACK_KNOCKBACK, SoundSource.PLAYERS, 1.0F, 1.3F);
			Speech.say(level, by, Dialects.trShared(by, "speech.jaymoskingdoms.chase.caught." + level.getRandom().nextInt(LINES)), Speech.RED, SPEECH);
			if (!PowersCompat.knockOut(level, player, OUT_TICKS)) {
				// (without Jaymo's Powers' downing: they beat them down)
				for (Mob m : c.men) {
					m.setTarget(player);
				}
			}
		}
		for (Mob m : c.men) {
			m.getNavigation().stop();
		}
		if (c.beast != null) {
			c.beast.getNavigation().stop();
		}
		PrisonTalk.caughtWith(level, player, c.camp);
		JaymosKingdoms.LOGGER.info("{} was caught by camp {}'s trackers", player.getScoreboardName(), c.camp);
	}

	/** They lost them: home, grumbling. */
	private static void giveUp(ServerLevel level, Chase c, ServerPlayer player) {
		say(level, c.men, "giveup");
		LifeStory.endHunt(player);
		end(c);
	}

	/** The chase is over: the band walks home, the beast back to its post. */
	private static void end(Chase c) {
		CHASES.remove(c.quarry);
		untorch(c);
		for (Mob m : c.men) {
			if (m.isAlive() && !Downed.isDowned(m) && m.getTarget() == null) {
				m.getNavigation().moveTo(c.center.getX() + 0.5, c.center.getY(), c.center.getZ() + 0.5, HOME_SPEED);
			}
		}
		if (c.beast != null && c.post != null) {
			c.beast.getNavigation().moveTo(c.post.getX() + 0.5, c.post.getY(), c.post.getZ() + 0.5, HOME_SPEED);
			RETURNS.add(new Return(c.beast, c.post, c.beast.level().getGameTime()));
		}
	}

	private static void untorch(Chase c) {
		for (Mob m : c.torched) {
			if (m.isAlive() && m.getItemBySlot(EquipmentSlot.OFFHAND).is(Items.TORCH)) {
				m.setItemSlot(EquipmentSlot.OFFHAND, ItemStack.EMPTY);
			}
		}
		c.torched.clear();
	}

	/** {@code beast} tied up at its post again, as {@link CampNights} keeps it. */
	private static void tie(Mob beast, BlockPos post) {
		if (!beast.isAlive() || beast.isRemoved()) {
			return;
		}
		beast.getNavigation().stop();
		beast.setTarget(null);
		beast.snapTo(post.getX() + 0.5, post.getY(), post.getZ() + 0.5, beast.getYRot(), 0.0F);
		beast.setNoAi(true);
	}

	/** The beast bays: it has the trail (heard far off). */
	private static void bay(ServerLevel level, Chase c) {
		Mob b = c.beast;
		if (b == null) {
			return;
		}
		if (b instanceof Wolf) {
			level.playSound(null, b.getX(), b.getY(), b.getZ(), SoundEvents.WOLF_SOUNDS.get(WolfSoundVariants.SoundSet.BIG).adultSounds().growlSound().value(),
				SoundSource.HOSTILE, 4.0F, 0.6F);
			level.playSound(null, b.getX(), b.getY(), b.getZ(), SoundEvents.WOLF_SOUNDS.get(WolfSoundVariants.SoundSet.BIG).adultSounds().ambientSound().value(),
				SoundSource.HOSTILE, 4.0F, 0.7F);
		} else {
			for (int i = 0; i < 3; i++) {
				b.playAmbientSound();
			}
		}
	}

	private static void say(ServerLevel level, List<Mob> men, String kind) {
		if (!men.isEmpty()) {
			Mob m = men.getFirst();
			Speech.say(level, m, Dialects.trShared(m, "speech.jaymoskingdoms.chase." + kind + "." + level.getRandom().nextInt(LINES)), Speech.YELLOW, SPEECH);
		}
	}
}

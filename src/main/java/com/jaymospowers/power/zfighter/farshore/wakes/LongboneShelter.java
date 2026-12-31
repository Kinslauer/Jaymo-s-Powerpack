package com.jaymospowers.power.zfighter.farshore.wakes;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.Shakes;
import com.jaymospowers.power.zfighter.farshore.ShoreLand;
import com.jaymospowers.power.zfighter.farshore.ShoreWorld;
import com.jaymospowers.power.zfighter.farshore.land.LandHand;
import com.jaymospowers.power.zfighter.farshore.life.ShoreBeast;
import com.jaymospowers.power.zfighter.farshore.life.ShoreKind;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The hand (docs/Longbone-Wakes-Plan.md, step 4). Hauling didn't work, so Tatter, who can feel it, asks it to let go of the bit instead, with
 * you beside them on the bare ground south of the drill. It does. What was shut in behind the bit comes up out of the wound all at once: first
 * rock, and Longbone puts a hand up round you and shuts it ({@link LandHand}) to keep that off, and then what has been living in there,
 * which comes in between its fingers. The last and oldest of those it sees to itself.
 * <p>
 * Whoever goes down goes down as anywhere else. If nobody's left the hand goes back under, and it can be asked again.
 */
public final class LongboneShelter {
	/** The middle of the palm: flat, bare, and clear of the camp and of the eye's hill. */
	static final int X = 68, Z = -172;
	/** Who's in it: everyone this near the dig's stage. How far from the palm is given up on; how near counts as under the hand (blocks). */
	private static final double THERE = 72.0, LOST = 70.0, UNDER = LandHand.RING;
	/** It's given up on after this long (ticks). */
	private static final int GIVEN_UP = 12000;
	/** How it goes, on its own clock (ticks): they're all out there; Tatter asks; it listens; it lets go; the rocks and the hand come; they see what it's doing; what else there is. */
	private static final int GATHER = 20, ASKS = 60, LISTENS = 130, LETS_GO = 190, BLOWS = 220, HAND = 230, SHUT = HAND + LandHand.SHUT, SEES = SHUT + 50, COMING = SHUT + 140, FIGHT = SHUT + 200;
	/** How many come each time; the last time the old one is with them. For each more who's there, one more each time, up to so many more. */
	private static final int[] COME = {2, 3, 2};
	private static final int MORE = 3;
	/** How long one is on its way under the hide from the wound; how far apart they come; how long it's quiet between (ticks). */
	private static final int BURROWS = 44, APART = 26, QUIET = 70;
	/** How far in from the fingers they come up (blocks). */
	private static final double COMES_UP = 8.5;
	/** The old one: how much bigger than the others, how much tougher, and how hurt it is when the hand has it (of all its health). */
	private static final double OLD = 1.45, TOUGH = 0.8, SPENT = 0.35;
	/** How long it's given to get under the finger (ticks). */
	private static final int DRAGS = 50;

	/** On the Overworld: it has held somebody, and let them go. */
	public static final AttachmentType<Boolean> HELD = AttachmentRegistry.create(JaymosPowers.id("longbone_held"), b -> b.persistent(Codec.BOOL));

	/** One on its way in: which gap it's making for, when it's up, and whether it's the old one. */
	private record Burrow(int gap, int up, boolean old) {
	}

	private static final Set<UUID> IN = new LinkedHashSet<>();
	private static final List<Burrow> BURROWING = new ArrayList<>();
	private static final List<ShoreBeast> TICKS = new ArrayList<>();
	private static @Nullable ServerLevel level;
	private static @Nullable LandHand hand;
	private static @Nullable ShoreBeast old;
	private static Vec3 palm = Vec3.ZERO;
	private static int clock, wave, next, pressing, digit, over;

	private LongboneShelter() {
	}

	static void init() {
		// (what it keeps is registered as this class loads)
	}

	static void stops() {
		IN.clear();
		BURROWING.clear();
		TICKS.forEach(ShoreBeast::discard);
		TICKS.clear();
		if (hand != null && level != null && !hand.isRemoved()) {
			hand.lull();
			hand.opens();
		}
		if (level != null) {
			LongboneCrew.home();
		}
		hand = null;
		old = null;
		level = null;
	}

	/** Whether one's going on. */
	public static boolean on() {
		return level != null;
	}

	static boolean held(MinecraftServer server) {
		return Boolean.TRUE.equals(server.overworld().getAttached(HELD));
	}

	static void forget(MinecraftServer server) {
		server.overworld().removeAttached(HELD);
	}

	/** Tatter asks it, for {@code first} and everyone at the dig, or for {@code first} {@code alone}. False if they can't now. */
	public static boolean begins(ServerPlayer first, boolean alone) {
		ServerLevel here = first.level();
		if (LongboneDig.busy() || here.dimension() != ShoreWorld.LONGBONE.level() || first.position().distanceTo(LongboneDig.STAGE) > THERE) {
			return false;
		}
		List<ServerPlayer> there = here.players().stream()
			.filter(p -> p == first || !alone && p.isAlive() && !p.isSpectator() && p.position().distanceTo(LongboneDig.STAGE) < THERE).toList();
		begins(here, there, new Vec3(X + 0.5, ShoreLand.of(ShoreWorld.LONGBONE, here.getSeed()).ground(X, Z) + 1.0, Z + 0.5));
		return true;
	}

	/** For {@code there}, round the ground at {@code at}. */
	static void begins(ServerLevel here, List<ServerPlayer> there, Vec3 at) {
		for (ServerPlayer player : there) {
			IN.add(player.getUUID());
			player.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, 45, 0, true, false, false));
		}
		level = here;
		palm = at;
		clock = wave = next = over = 0;
		pressing = -1;
	}

	/** (game tests) What it has sent in that's still about, and whether the hand is on the old one. */
	static List<ShoreBeast> about() {
		return TICKS;
	}

	static boolean pressing() {
		return pressing >= 0;
	}

	/** Every tick. */
	static void tick() {
		if (level == null) {
			return;
		}
		clock++;
		// (nobody's lost before they've been brought together)
		IN.removeIf(id -> {
			ServerPlayer player = player(id);
			return player == null || !player.isAlive() || player.isSpectator() || clock > GATHER && player.position().distanceTo(palm) > LOST;
		});
		if (IN.isEmpty() || clock > GIVEN_UP) {
			stops();
			return;
		}
		if (clock <= FIGHT) {
			asks();
		} else if (over > 0) {
			ends();
		} else {
			fights();
		}
	}

	private static @Nullable ServerPlayer player(UUID id) {
		ServerPlayer player = level.getServer().getPlayerList().getPlayer(id);
		return player == null || player.level() != level ? null : player;
	}

	private static List<ServerPlayer> players() {
		List<ServerPlayer> out = new ArrayList<>();
		for (UUID id : IN) {
			ServerPlayer player = player(id);
			if (player != null) {
				out.add(player);
			}
		}
		return out;
	}

	// ---------------------------------------------------------------- before

	private static void asks() {
		Vec3 wound = Vec3.atBottomCenterOf(LongboneDig.DRILL);
		switch (clock) {
			case GATHER -> gathers();
			case ASKS -> says(LongboneCrew.Who.TATTER, "ask");
			case LISTENS -> {
				sounds(new Vec3(LongboneDig.EYE_X, LongboneDig.Y + 1.0, LongboneDig.Z), LongboneSounds.LOOK, 5.0F, 0.9F);
				says(LongboneCrew.Who.TATTER, "listens");
			}
			case LETS_GO -> {
				sounds(wound, LongboneSounds.CLICK, 3.0F, 0.8F);
				shakes(1.0F);
				says(LongboneCrew.Who.TATTER, "lets");
			}
			case BLOWS -> {
				sounds(wound, LongboneSounds.THUMP, 4.0F, 0.6F);
				sounds(wound, LongboneSounds.RUBBLE, 4.0F, 0.6F);
				level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.NETHERRACK.defaultBlockState()), wound.x, wound.y + 1.0, wound.z, 90, 1.2, 2.5, 1.2, 0.3);
				level.sendParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE, wound.x, wound.y + 1.0, wound.z, 24, 1.4, 1.0, 1.4, 0.06);
				shakes(2.0F);
			}
			case HAND -> {
				hand = LandHand.rises(level, palm, LongboneDig.DRILL);
				sounds(palm, LongboneSounds.CLOSE, 3.0F, 0.8F);
				for (int i = 0; i < LandHand.COUNT; i++) {
					// (the hide breaks where each finger comes up)
					Vec3 at = palm.add(LandHand.root(i));
					level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.PACKED_MUD.defaultBlockState()), at.x, palm.y + 0.4, at.z, 40, 1.6, 0.6, 1.6, 0.2);
				}
				says(LongboneCrew.Who.TATTER, "up");
			}
			case SHUT -> {
				sounds(palm, LongboneSounds.THUMP, 3.0F, 0.7F);
				shakes(3.0F);
			}
			case SEES -> says(LongboneCrew.Who.TATTER, "hand");
			case COMING -> {
				says(LongboneCrew.Who.TATTER, "others");
				sounds(wound, LongboneSounds.CREAK, 3.0F, 0.5F);
			}
			default -> {
			}
		}
	}

	/** Everyone round the middle of the palm, with Tatter; the other three at the nearest rib, where it doesn't move. */
	private static void gathers() {
		List<ServerPlayer> all = players();
		for (int i = 0; i < all.size(); i++) {
			ServerPlayer player = all.get(i);
			double turn = Math.PI * 2.0 * i / all.size() + LandHand.FACING + Math.PI * 0.5, off = 3.0 + i / 8;
			player.stopRiding();
			player.setDeltaMovement(Vec3.ZERO);
			// (looking at the drill)
			player.teleportTo(level, palm.x + Math.cos(turn) * off, palm.y, palm.z + Math.sin(turn) * off, Set.of(), (float) Math.toDegrees(LandHand.FACING) - 90.0F, 0.0F, true);
			player.resetFallDistance();
		}
		ShoreLand land = ShoreLand.of(ShoreWorld.LONGBONE, level.getSeed());
		BlockPos foot = land.foot(LongboneRun.PASSED);
		Map<LongboneCrew.Who, BlockPos> out = new EnumMap<>(LongboneCrew.Who.class);
		LongboneRun.HOLDING.forEach((who, off) -> {
			int x = foot.getX() + off[0], z = foot.getZ() + off[1];
			out.put(who, new BlockPos(x, land.ground(x, z) + 1, z));
		});
		out.put(LongboneCrew.Who.TATTER, BlockPos.containing(palm));
		LongboneCrew.out(level, out);
	}

	// ---------------------------------------------------------------- what lived in there

	private static void fights() {
		burrows();
		TICKS.removeIf(tick -> tick != old && (tick.isRemoved() || !tick.isAlive()));
		if (old != null) {
			olds();
		}
		if (clock % 40 == 0) {
			strays();
		}
		if (!TICKS.isEmpty() || !BURROWING.isEmpty()) {
			next = clock + QUIET;
			return;
		}
		if (wave == COME.length) {
			over = 1;
			hand.lull();
			return;
		}
		if (clock < next) {
			return;
		}
		int many = COME[wave] + Math.min(MORE, IN.size() - 1);
		for (int i = 0; i < many; i++) {
			BURROWING.add(new Burrow(gap(i), clock + BURROWS + i * APART, false));
		}
		if (++wave == COME.length) {
			BURROWING.add(new Burrow(1, clock + BURROWS + many * APART, true));
			says(LongboneCrew.Who.TATTER, "old");
		} else {
			sounds(palm, LongboneSounds.RUBBLE, 1.6F, 1.2F);
		}
	}

	/** Which gap the {@code i}th comes by: the three between the fingers, on the wound's side, before the wide ones by the thumb. */
	private static int gap(int i) {
		return new int[] {1, 0, 2, 4, 3}[(i + wave) % LandHand.COUNT];
	}

	/** Those on their way: the hide heaves along from the wound to where each comes up. */
	private static void burrows() {
		Vec3 wound = Vec3.atBottomCenterOf(LongboneDig.DRILL);
		for (Burrow burrow : List.copyOf(BURROWING)) {
			int left = burrow.up - clock;
			Vec3 to = palm.add(LandHand.gap(burrow.gap, COMES_UP));
			if (left <= 0) {
				BURROWING.remove(burrow);
				comesUp(burrow, to);
			} else if (left <= BURROWS && left % 2 == 0) {
				double t = Math.min(1.0, 1.25 * (1.0 - left / (double) BURROWS));
				Vec3 at = wound.lerp(to, t);
				level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.PACKED_MUD.defaultBlockState()), at.x, palm.y + 0.15, at.z, burrow.old ? 16 : 8, burrow.old ? 0.9 : 0.5, 0.1, burrow.old ? 0.9 : 0.5, 0.05);
				if (left % 10 == 0) {
					sounds(at, LongboneSounds.RUBBLE, 0.8F, burrow.old ? 0.8F : 1.3F);
				}
			}
		}
	}

	private static void comesUp(Burrow burrow, Vec3 at) {
		ShoreBeast tick = ShoreKind.GORGETICK.type().create(level, EntitySpawnReason.EVENT);
		ServerPlayer near = players().stream().min(java.util.Comparator.comparingDouble(p -> p.position().distanceToSqr(at))).orElse(null);
		if (tick == null || near == null) {
			return;
		}
		tick.snapTo(at.x, palm.y + 0.1, at.z, (float) Math.toDegrees(Math.atan2(palm.z - at.z, palm.x - at.x)) - 90.0F, 0.0F);
		tick.grow(near);
		if (burrow.old) {
			more(tick.getAttribute(Attributes.SCALE), OLD - 1.0);
			more(tick.getAttribute(Attributes.MAX_HEALTH), TOUGH);
			tick.setHealth(tick.getMaxHealth());
			old = tick;
		}
		if (!level.addFreshEntity(tick)) {
			old = burrow.old ? null : old;
			return;
		}
		tick.setDeltaMovement(palm.subtract(at).normalize().scale(0.25).add(0.0, 0.45, 0.0));
		tick.setTarget(near);
		TICKS.add(tick);
		level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.PACKED_MUD.defaultBlockState()), at.x, at.y + 0.4, at.z, 40, 0.9, 0.4, 0.9, 0.2);
		sounds(at, LongboneSounds.THUMP, 1.4F, burrow.old ? 0.7F : 1.2F);
		Shakes.around(level, at, 14.0, burrow.old ? 1.2F : 0.5F);
	}

	private static void more(@Nullable AttributeInstance attribute, double by) {
		if (attribute != null) {
			attribute.addOrReplacePermanentModifier(new net.minecraft.world.entity.ai.attributes.AttributeModifier(JaymosPowers.id("longbone_old_one"), by,
				net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
		}
	}

	/** One that has got out from under the hand goes back in by the nearest gap: nobody has to go out in the rocks after it. */
	private static void strays() {
		for (ShoreBeast tick : TICKS) {
			if (tick.isAlive() && !(tick == old && pressing >= 0) && Math.hypot(tick.getX() - palm.x, tick.getZ() - palm.z) > UNDER + 3.0) {
				Vec3 to = palm;
				double least = Double.MAX_VALUE;
				for (int i = 0; i < LandHand.COUNT; i++) {
					Vec3 gap = palm.add(LandHand.gap(i, COMES_UP));
					if (gap.distanceToSqr(tick.position()) < least) {
						least = gap.distanceToSqr(tick.position());
						to = gap;
					}
				}
				tick.snapTo(to.x, palm.y + 0.1, to.z, tick.getYRot(), 0.0F);
				level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.PACKED_MUD.defaultBlockState()), to.x, to.y + 0.4, to.z, 30, 0.8, 0.3, 0.8, 0.1);
			}
		}
	}

	/** The old one: once it's nearly done for, a finger draws back, and comes down on it. */
	private static void olds() {
		if (pressing < 0) {
			if (old.isRemoved() || !old.isAlive()) {
				// (they were quicker than the hand)
				TICKS.remove(old);
				old = null;
			} else if (old.getHealth() <= old.getMaxHealth() * SPENT) {
				pressing = 0;
				digit = nearest(old.position());
				old.setPermanentlyInvulnerable(true);
				says(LongboneCrew.Who.TATTER, "back");
				sounds(palm, LongboneSounds.CREAK, 3.0F, 0.7F);
			}
			return;
		}
		if (old.isRemoved()) {
			TICKS.remove(old);
			old = null;
			return;
		}
		pressing++;
		Vec3 under = palm.add(LandHand.underneath(digit));
		old.setTarget(null);
		if (pressing < DRAGS) {
			// it makes off for the wound, and gets as far as this
			if (old.position().distanceTo(under) < 1.2) {
				pressing = DRAGS - 1;
			} else {
				Vec3 to = under.subtract(old.position()).multiply(1.0, 0.0, 1.0);
				old.setDeltaMovement(to.normalize().scale(Math.min(0.32, to.length())).add(0.0, old.getDeltaMovement().y, 0.0));
			}
			return;
		}
		if (pressing == DRAGS) {
			old.snapTo(under.x, palm.y, under.z, old.getYRot(), 0.0F);
			hand.presses(digit);
		}
		// (held there: the finger would shove it aside)
		old.setPos(under.x, palm.y, under.z);
		old.setDeltaMovement(Vec3.ZERO);
		if (pressing == DRAGS + LandHand.DOWN) {
			sounds(under, LongboneSounds.FLICK, 2.5F, 0.6F);
			sounds(under, LongboneSounds.THUMP, 3.0F, 0.6F);
			shakes(3.0F);
			level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.NETHER_WART_BLOCK.defaultBlockState()), under.x, palm.y + 0.5, under.z, 90, 1.4, 0.5, 1.4, 0.3);
			old.setPermanentlyInvulnerable(false);
			old.kill(level);
			TICKS.remove(old);
			old = null;
		}
	}

	private static int nearest(Vec3 at) {
		int best = 0;
		for (int i = 1; i < LandHand.COUNT; i++) {
			if (palm.add(LandHand.underneath(i)).distanceToSqr(at) < palm.add(LandHand.underneath(best)).distanceToSqr(at)) {
				best = i;
			}
		}
		return best;
	}

	// ---------------------------------------------------------------- after

	/** The last of the rocks come down, and it opens, and what they say of it. */
	private static void ends() {
		over++;
		int opens = LandHand.FLIES + 30;
		if (over == 50) {
			says(LongboneCrew.Who.TATTER, "still");
		} else if (over == opens) {
			sounds(palm, LongboneSounds.OPEN, 3.0F, 0.8F);
			shakes(0.8F);
			hand.opens();
			if (!held(level.getServer())) {
				LongboneBook.marks(level.getServer(), players(), LongboneBook.Deed.HELD);
			}
			level.getServer().overworld().setAttached(HELD, true);
		} else if (over == opens + 60) {
			says(LongboneCrew.Who.KERREC, "cold");
		} else if (over == opens + LandHand.GONE) {
			says(LongboneCrew.Who.TATTER, "loose");
		} else if (over == opens + LandHand.GONE + 60) {
			stops();
		}
	}

	static List<String> lines() {
		return List.of("tatter.ask", "tatter.listens", "tatter.lets", "tatter.up", "tatter.hand", "tatter.others", "tatter.old", "tatter.back", "tatter.still", "kerrec.cold", "tatter.loose");
	}

	private static void says(LongboneCrew.Who who, String what) {
		Component line = Component.translatable("chat.type.text", Component.literal(who.name), Component.translatable(LongboneTalk.KEY + "hand." + who.key() + "." + what));
		players().forEach(player -> player.sendSystemMessage(line));
	}

	private static void shakes(float strength) {
		players().forEach(player -> Shakes.send(player, strength));
	}

	private static void sounds(Vec3 at, SoundEvent sound, float loud, float pitch) {
		level.playSound(null, at.x, at.y, at.z, sound, SoundSource.AMBIENT, loud, pitch);
	}
}

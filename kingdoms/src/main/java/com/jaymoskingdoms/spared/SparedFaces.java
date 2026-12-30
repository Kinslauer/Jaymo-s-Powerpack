package com.jaymoskingdoms.spared;

import com.jaymoskingdoms.PowersCompat;
import com.jaymoskingdoms.SparedPeople;
import com.jaymoskingdoms.Speech;
import com.jaymoskingdoms.spared.Spared.Side;
import com.jaymoskingdoms.spared.SparedBook.Standing;
import com.jaymoskingdoms.spared.SparedFolk.Post;
import com.jaymoskingdoms.spared.SparedFolk.Role;
import com.jaymoskingdoms.spared.SparedPlan.Country;
import com.jaymoskingdoms.spared.SparedPlan.Place;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Who has really kept the war going, and why. The world that was broken came down on their woods, and they've lived in the dark under it
 * since, coming up in other people's faces: only ever faces of that land, the two in charge and a few round them.
 * <ul>
 * <li><b>The reports</b> ({@link #REPORTS}): four things that can't be true, pinned one after another to the board behind the free town's
 * war table. Each only comes once something's happened. With three of them read and the shot's letter shown to both leaders
 * ({@link SparedParley#KNOWN}), either can be asked who else was there when the line came down ({@link #GUESSED}).</li>
 * <li><b>Being looked into</b>: nobody goes along with anything until they know who they're talking to. You let the city's seer into your
 * head, with nothing to keep them out, and the leader of the free town, who has more cause to be afraid of it, does the same
 * ({@link #SURE}).</li>
 * <li><b>The feint</b>: both armies put on a battle over the crater ({@link #FEINT}), and most of those below come up to watch it.</li>
 * <li><b>Under the line</b>: a few are left, in faces you know, and the eldest, who has {@link SparedStill the one thing} that silences a
 * gift and knows how to use it ({@link #aims}). Beaten, they'll talk ({@link #OVER}). They want their trees back.</li>
 * </ul>
 */
public final class SparedFaces {
	// ---- tuning ----
	/** How many of the reports have to be read, and after how many jobs done the first two turn up. */
	static final int REPORTS = 4, READ = 3;
	/** How long the armies keep the battle up (ticks). */
	private static final long LASTS = 9600L;
	/** How many are below, and how many of those are left there while there's a battle to watch. */
	private static final int BELOW = 7, LEFT = 3;
	/** The eldest with the Still: how long it's aimed, how long before it that it stops following, and how long between (ticks); how far it reaches, and how far off the line is a miss (blocks). */
	private static final int AIMS = 36, LOCKED = 14, WAITS = 170;
	static final double REACH = 16.0;
	private static final double MISS = 1.1;
	/** The eldest gives up, and the rest lose the face they've on, at this much of their health. */
	static final float GIVES_UP = 0.3F, SLIPS = 0.6F;

	/** How far it's got. */
	static final int NONE = 0, GUESSED = 1, SURE = 2, FEINT = 3, OVER = 4;
	/** Whose faces they wear. */
	private static final List<String> WEARS = List.of(SparedFolk.LORD, SparedFolk.HEAD, "captain", "healer", "clerk", "greeter", "hunter_0");

	static final String ELDER = "elder";
	private static final String STAGE = "faces", READS = "reports_read", LOOKED = "head_looked", EAST = "feint_east", WEST = "feint_west", UNTIL = "feint_until", TREES = "trees", YIELDED = "elder_yields";
	private static final String VOUCHED = "vouched", SLIPPED = "jaymoskingdoms_spared_slipped";

	private static @Nullable Vec3 aim;
	private static int aimed;
	private static long ready;

	private SparedFaces() {
	}

	static void register() {
		UseBlockCallback.EVENT.register(SparedFaces::board);
	}

	static void clear() {
		aim = null;
		aimed = 0;
		ready = 0L;
	}

	static int stage(ServerLevel level) {
		return SparedBook.read(level).getIntOr(STAGE, NONE);
	}

	private static void stage(ServerLevel level, int stage) {
		SparedBook.write(level, book -> book.putInt(STAGE, stage));
	}

	// ---------------------------------------------------------------- the reports

	/** Whether report {@code n} has come in. */
	static boolean came(ServerLevel level, Standing now, int n) {
		int jobs = now.east + now.west, shots = SparedParley.stage(level);
		return switch (n) {
			case 0 -> jobs >= 1 || shots >= SparedParley.SHOTS;
			case 1 -> jobs >= 2 || shots >= SparedParley.SHOTS;
			case 2 -> shots >= SparedParley.SHOTS;
			default -> shots >= SparedParley.TOLD;
		};
	}

	/** How many of them anybody's read. */
	static int read(ServerLevel level) {
		return Integer.bitCount(SparedBook.read(level).getIntOr(READS, 0));
	}

	static void read(ServerLevel level, int n) {
		SparedBook.write(level, book -> book.putInt(READS, book.getIntOr(READS, 0) | 1 << n));
	}

	/** The board behind the war table. */
	private static InteractionResult board(Player who, Level level, InteractionHand hand, BlockHitResult hit) {
		if (hand != InteractionHand.MAIN_HAND || !(who instanceof ServerPlayer player) || !(level instanceof ServerLevel server) || !Spared.in(level)
			|| !level.getBlockState(hit.getBlockPos()).is(Blocks.STRIPPED_SPRUCE_WOOD) && !level.getBlockState(hit.getBlockPos()).is(Blocks.CARTOGRAPHY_TABLE)) {
			return InteractionResult.PASS;
		}
		Country land = SparedPlan.now();
		BlockPos town = land == null ? null : land.at(Place.TOWN);
		if (town == null || Math.abs(hit.getBlockPos().getX() - town.getX()) > 8 || Math.abs(hit.getBlockPos().getZ() - town.getZ() + 38) > 8) {
			return InteractionResult.PASS;
		}
		SparedTalk.reports(server, player);
		return InteractionResult.SUCCESS;
	}

	/** Whether either leader can be asked who else it could be. */
	static boolean guesses(ServerLevel level) {
		return stage(level) == NONE && SparedParley.stage(level) == SparedParley.KNOWN && read(level) >= READ;
	}

	static void guess(ServerLevel level) {
		if (guesses(level)) {
			stage(level, GUESSED);
		}
	}

	// ---------------------------------------------------------------- being looked into

	static boolean vouched(Standing now) {
		return now.rest().getBooleanOr(VOUCHED, false);
	}

	/** {@code player} lets the seer in. False with something keeping them out. */
	static boolean vouch(ServerLevel level, ServerPlayer player) {
		if (PowersCompat.mindClosed(player)) {
			PowersCompat.mindRefused(level, player);
			return false;
		}
		Standing now = SparedBook.of(player);
		now.rest().putBoolean(VOUCHED, true);
		now.save(player);
		return true;
	}

	/** Whether the seer has looked into the head of the free town's leader. */
	static boolean looked(ServerLevel level) {
		return SparedBook.read(level).getBooleanOr(LOOKED, false);
	}

	/** They let the seer look. */
	static void look(ServerLevel level) {
		SparedBook.write(level, book -> book.putBoolean(LOOKED, true));
		if (stage(level) == GUESSED) {
			stage(level, SURE);
		}
	}

	// ---------------------------------------------------------------- the feint

	/** Whether {@code side}'s leader has said they'll put on a battle. */
	static boolean agreed(ServerLevel level, Side side) {
		return SparedBook.read(level).getBooleanOr(side == Side.EAST ? EAST : WEST, false);
	}

	static void agree(ServerLevel level, Side side) {
		SparedBook.write(level, book -> book.putBoolean(side == Side.EAST ? EAST : WEST, true));
		if (stage(level) == SURE && agreed(level, Side.EAST) && agreed(level, Side.WEST)) {
			feint(level);
		}
	}

	/** They'll keep it up for a while from now, and again if it wasn't enough. */
	static void feint(ServerLevel level) {
		stage(level, FEINT);
		SparedBook.write(level, book -> book.putLong(UNTIL, level.getGameTime() + LASTS));
	}

	/** Whether there's a battle to watch just now. */
	static boolean feinting(ServerLevel level) {
		return stage(level) == FEINT && SparedBook.read(level).getLongOr(UNTIL, 0L) > level.getGameTime();
	}

	/** Those up there making a show of it. */
	private static boolean shows(Post post) {
		return post.id().startsWith("feint_");
	}

	/** Two of them at it: a great deal of noise and nobody hurt. */
	private static void show(ServerLevel level, Post post, PathfinderMob mob, long time) {
		String[] one = post.id().split("_");
		PathfinderMob other = SparedFolk.about("feint_" + (one[1].equals("east") ? "west" : "east") + "_" + one[2]);
		if (other == null) {
			return;
		}
		mob.getLookControl().setLookAt(other, 40.0F, 40.0F);
		if (mob.distanceToSqr(other) > 5.0) {
			mob.getNavigation().moveTo(other, 0.9);
		} else if (mob.getRandom().nextInt(3) == 0) {
			mob.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
			level.playSound(null, mob.blockPosition(), mob.getRandom().nextBoolean() ? SoundEvents.SHIELD_BLOCK.value() : SoundEvents.PLAYER_ATTACK_KNOCKBACK, SoundSource.HOSTILE, 0.9F, 0.8F + mob.getRandom().nextFloat() * 0.4F);
			level.sendParticles(ParticleTypes.CRIT, mob.getX(), mob.getY(0.7), mob.getZ(), 3, 0.3, 0.3, 0.3, 0.1);
			Vec3 back = other.position().subtract(mob.position()).multiply(1.0, 0.0, 1.0).normalize().scale(0.3);
			other.push(back.x, 0.12, back.z);
			if (mob.getRandom().nextInt(60) == 0) {
				Speech.say(level, mob, Component.translatable("speech.jaymoskingdoms.spared.feint." + mob.getRandom().nextInt(3)), Speech.WHITE, 30.0);
			}
		}
	}

	// ---------------------------------------------------------------- those below

	/** Who there is because of all this. */
	static void posts(ServerLevel level, List<Post> all) {
		boolean feint = feinting(level);
		if (feint) {
			for (int i = 0; i < 5; i++) {
				all.add(new Post("feint_east_" + i, Role.GUARD, Place.UNDER, -52 + i * 4, 9 + i % 2 * 5, 2));
				all.add(new Post("feint_west_" + i, Role.HUNTER, Place.UNDER, -53 + i * 4, 11 + i % 2 * 5, 2));
			}
		}
		if (stage(level) != OVER) {
			for (int i = 0; i < (feint ? LEFT : BELOW); i++) {
				double a = i * 2.4 + 0.4;
				all.add(new Post("face_" + i, Role.FACE, Place.UNDER, (int) Math.round(Math.cos(a) * 8.0), (int) Math.round(Math.sin(a) * 8.0), 3));
			}
		}
		if (stage(level) != OVER || !SparedBook.read(level).getBooleanOr("still_taken", false)) {
			all.add(new Post(ELDER, Role.ELDER, Place.UNDER, 3, 0, 2));
		}
	}

	/** Whose place, and face, {@code post} is wearing, or null for nobody's. */
	static @Nullable String wears(Post post) {
		return post.role() == Role.FACE ? WEARS.get(Math.floorMod(Integer.parseInt(post.id().substring(5)), WEARS.size())) : null;
	}

	/** One of these has something of their own to do just now, and does it. */
	static boolean think(ServerLevel level, Post post, PathfinderMob mob, long time) {
		if (shows(post)) {
			show(level, post, mob, time);
			return true;
		}
		if (post.role() == Role.ELDER) {
			if (mob.getOffhandItem().isEmpty() && !SparedBook.read(level).getBooleanOr("still_taken", false)) {
				mob.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(SparedStill.ITEM));
				mob.setDropChance(net.minecraft.world.entity.EquipmentSlot.OFFHAND, 0.0F);
				slip(level, mob, true);
			}
			if (yielded(level)) {
				mob.setTarget(null);
				mob.getNavigation().stop();
				return true;
			}
			return aims(level, mob, time);
		}
		if (post.role() == Role.FACE && yielded(level)) {
			mob.setTarget(null);
			return true;
		}
		return false;
	}

	/** The face comes off {@code mob}, and there's bark under it. */
	static void slip(ServerLevel level, LivingEntity mob, boolean quietly) {
		if (mob.entityTags().contains(SLIPPED) || !(mob instanceof Villager v)) {
			return;
		}
		mob.addTag(SLIPPED);
		SparedPeople.slip(v);
		if (!quietly) {
			level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.PALE_OAK_WOOD.defaultBlockState()), mob.getX(), mob.getEyeY(), mob.getZ(), 40, 0.25, 0.3, 0.25, 0.05);
			level.playSound(null, mob.blockPosition(), SoundEvents.WOOD_BREAK, SoundSource.HOSTILE, 1.2F, 0.6F);
			Speech.say(level, mob, Component.translatable("speech.jaymoskingdoms.spared.slip." + mob.getRandom().nextInt(3)), Speech.RED, 24.0);
		}
	}

	/** One of them has been hurt. */
	static void struck(ServerLevel level, Post post, LivingEntity hurt) {
		if (!hurt.isAlive()) {
			return;
		}
		float left = hurt.getHealth() / hurt.getMaxHealth();
		if (post.role() == Role.ELDER && left < GIVES_UP && !yielded(level)) {
			SparedBook.write(level, book -> book.putBoolean(YIELDED, true));
			aim = null;
			Speech.say(level, hurt, Component.translatable("speech.jaymoskingdoms.spared.elder_yields"), Speech.YELLOW, 30.0);
		} else if (left < SLIPS) {
			slip(level, hurt, false);
		}
	}

	static boolean yielded(ServerLevel level) {
		return SparedBook.read(level).getBooleanOr(YIELDED, false);
	}

	/** The eldest turns the Still on whoever's nearest: a pale line, and then not. Whether they're at it. */
	private static boolean aims(ServerLevel level, PathfinderMob mob, long time) {
		if (mob.getOffhandItem().isEmpty()) {
			return false;
		}
		ServerPlayer prey = null;
		for (ServerPlayer player : level.players()) {
			if (!player.isCreative() && !player.isSpectator() && player.isAlive() && player.distanceToSqr(mob) < REACH * REACH && !PowersCompat.silenced(player) && PowersCompat.power(player) != null
				&& mob.hasLineOfSight(player) && (prey == null || player.distanceToSqr(mob) < prey.distanceToSqr(mob))) {
				prey = player;
			}
		}
		if (aim == null) {
			if (prey == null || time < ready) {
				return false;
			}
			aimed = 0;
			level.playSound(null, mob.blockPosition(), SoundEvents.BEACON_POWER_SELECT, SoundSource.HOSTILE, 1.5F, 0.6F);
		}
		aimed += 5;
		if (prey != null && (aim == null || aimed <= AIMS - LOCKED)) {
			aim = prey.getBoundingBox().getCenter();
		}
		mob.getNavigation().stop();
		mob.getLookControl().setLookAt(aim.x, aim.y, aim.z);
		SparedStill.line(level, mob.getEyePosition(), aim, aimed > AIMS - LOCKED);
		if (aimed >= AIMS) {
			SparedStill.fire(level, mob, aim, MISS);
			aim = null;
			ready = time + WAITS;
		}
		return true;
	}

	/** The eldest hands over the Still, or it's taken off them: it's over, one way or the other. */
	static void over(ServerLevel level, @Nullable ServerPlayer to, Vec3 at) {
		if (stage(level) == OVER) {
			return;
		}
		stage(level, OVER);
		aim = null;
		SparedBook.write(level, book -> book.putBoolean("still_taken", true));
		PathfinderMob elder = SparedFolk.about(ELDER);
		if (elder != null) {
			elder.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
		}
		ItemStack still = new ItemStack(SparedStill.ITEM);
		if (to == null || !to.getInventory().add(still)) {
			net.minecraft.world.entity.item.ItemEntity left = new net.minecraft.world.entity.item.ItemEntity(level, at.x, at.y + 0.5, at.z, still);
			left.setUnlimitedLifetime();
			level.addFreshEntity(left);
		}
		for (ServerPlayer player : level.players()) {
			SparedLaw.say(player, "under_over", ChatFormatting.GOLD);
		}
	}

	/** Somebody's said they'll have their trees back. */
	static void trees(ServerLevel level) {
		SparedBook.write(level, book -> book.putBoolean(TREES, true));
	}

	static boolean promised(ServerLevel level) {
		return SparedBook.read(level).getBooleanOr(TREES, false);
	}

	/** The names of those whose faces are about down there, for the tests. */
	static Set<String> faces() {
		return new HashSet<>(new ArrayList<>(WEARS));
	}
}

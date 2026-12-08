package com.jaymoskingdoms;

import com.jaymoskingdoms.nightfall.Nightfall;
import java.util.Map;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.behavior.BehaviorUtils;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

/**
 * What a settled wayfarer does at one of their host's landmarks ({@link Wayfarers}; Andy's picks: "idle activities (reading,
 * running, squats, sitting)", "personality picks the activity", "musician NPCs play music"). On reaching a landmark they
 * take up one pastime for the outing:
 * <ul>
 * <li>{@link #READ}: sat on the ground with a book open in their hands, turning a page now and then.</li>
 * <li>{@link #JOG}: running laps round the post.</li>
 * <li>{@link #SQUAT}: squats on the spot, down and up.</li>
 * <li>{@link #SIT}: sat on the ground, looking about.</li>
 * <li>{@link #PLAY}: a lute in hand, playing a tune (notes rising); only at a music hall, where everyone plays.</li>
 * </ul>
 * The kind of place leans the pick (a library to reading, a training yard to squats and laps, a garden or lookout to
 * sitting), and their voice does the rest ({@link #weights}). A book or lute is only put in an empty hand and taken back
 * after. Drawn by the client's {@code PastimePose} from {@link #DOING}.
 */
public final class WayfarerDays {
	/** What a wayfarer is doing just now, for the client to draw (0: nothing of ours). Not kept. */
	public static final int NONE = 0, READ = 1, JOG = 2, SQUAT = 3, SIT = 4, PLAY = 5;
	public static final AttachmentType<Integer> DOING = AttachmentRegistry.create(JaymosKingdoms.id("wayfarer_doing"),
		builder -> builder.syncWith(ByteBufCodecs.VAR_INT, AttachmentSyncPredicate.all()));

	/** How wide a lap is round the post (blocks), and how far round it goes each step (radians, a step a second). */
	static final double LAP_RADIUS = 5.0, LAP_STEP = 0.9;
	/** How fast they run their laps. */
	static final float JOG_SPEED = 0.75F;
	/** One step in this many, a reader turns a page. */
	static final int PAGE_ODDS = 5;
	/** A tune for the lute: pitches on the note block scale (0 to 24), a note a step. */
	static final int[] TUNE = {12, 16, 19, 16, 17, 14, 12, 14, 16, 12, 11, 12, 7, 9, 11, 12};

	/** Each wayfarer at it now: what, where, how far through, and whether we put the thing in their hand. */
	private static final class Doing {
		final int what;
		final BlockPos post;
		int beat;
		double angle;
		boolean gaveItem;

		Doing(int what, BlockPos post, double angle) {
			this.what = what;
			this.post = post;
			this.angle = angle;
		}
	}

	private static final Map<Villager, Doing> AT = new WeakHashMap<>();

	private WayfarerDays() {
	}

	/** (loads {@link #DOING}) */
	static void init() {
	}

	/** The pastime picked for a wayfarer of {@code voice} at a landmark of {@code kind}. */
	static int pick(RandomSource random, Wayfarers.Voice voice, Landmarks.Kind kind) {
		if (kind == Landmarks.Kind.MUSIC_HALL) {
			return PLAY;
		}
		int[] w = weights(voice).clone();
		switch (kind) {
			case LIBRARY -> w[READ] += 8;
			case TRAINING_YARD -> {
				w[SQUAT] += 5;
				w[JOG] += 5;
			}
			case GARDEN, LOOKOUT, SHRINE, GRAVEYARD -> w[SIT] += 4;
			case TAVERN, SQUARE -> w[SIT] += 2;
			default -> {
			}
		}
		int total = 0;
		for (int x : w) {
			total += x;
		}
		int roll = random.nextInt(Math.max(1, total));
		for (int i = 1; i < w.length; i++) {
			roll -= w[i];
			if (roll < 0) {
				return i;
			}
		}
		return SIT;
	}

	/** How likely each pastime is for a voice, by {@link #READ}, {@link #JOG}, {@link #SQUAT}, {@link #SIT} (index 0 unused). */
	static int[] weights(Wayfarers.Voice voice) {
		return switch (voice) {
			case TOUGH -> new int[] {0, 1, 3, 5, 2};
			case SUNNY -> new int[] {0, 2, 3, 1, 3};
			case ENERGETIC -> new int[] {0, 1, 5, 3, 1};
			case ELEGANT -> new int[] {0, 5, 1, 0, 3};
			case NIGHT_OWL -> new int[] {0, 3, 1, 1, 4};
			case SASSY -> new int[] {0, 3, 1, 1, 3};
			case STUPID -> new int[] {0, 0, 2, 2, 3};
		};
	}

	/** {@code v} takes up a pastime at the landmark at {@code post}. */
	static void start(ServerLevel level, Villager v, Wayfarers.Voice voice, Landmarks.Kind kind, BlockPos post) {
		stop(v);
		RandomSource random = level.getRandom();
		int what = pick(random, voice, kind);
		Doing d = new Doing(what, post, random.nextDouble() * Math.PI * 2.0);
		if ((what == READ || what == PLAY) && v.getItemBySlot(EquipmentSlot.MAINHAND).isEmpty()) {
			v.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(what == READ ? Items.BOOK : Nightfall.LUTE));
			v.setDropChance(EquipmentSlot.MAINHAND, 0.0F);
			d.gaveItem = true;
		}
		AT.put(v, d);
		v.setAttached(DOING, what);
	}

	/** What {@code v} is doing at a landmark now, or {@link #NONE}. */
	static int doing(Villager v) {
		Doing d = AT.get(v);
		return d == null ? NONE : d.what;
	}

	/** One step (a second) of {@code v}'s pastime; false if they have none. */
	static boolean step(ServerLevel level, Villager v) {
		Doing d = AT.get(v);
		if (d == null) {
			return false;
		}
		RandomSource random = level.getRandom();
		d.beat++;
		Vec3 post = Vec3.atBottomCenterOf(d.post);
		switch (d.what) {
			case READ -> {
				if (!GroundSeats.sitting(v)) {
					GroundSeats.sitDown(v, post);
				}
				if (random.nextInt(PAGE_ODDS) == 0) {
					level.playSound(null, v.blockPosition(), SoundEvents.BOOK_PAGE_TURN, SoundSource.NEUTRAL, 0.6F, 0.9F + random.nextFloat() * 0.2F);
				}
			}
			case SIT -> {
				if (!GroundSeats.sitting(v)) {
					GroundSeats.sitDown(v, post);
				}
				if (random.nextInt(3) == 0) {
					v.getLookControl().setLookAt(v.getX() + random.nextInt(13) - 6, v.getEyeY(), v.getZ() + random.nextInt(13) - 6);
				}
			}
			case JOG -> {
				d.angle += LAP_STEP;
				BlockPos to = BlockPos.containing(post.x + Math.cos(d.angle) * LAP_RADIUS, post.y, post.z + Math.sin(d.angle) * LAP_RADIUS);
				BehaviorUtils.setWalkAndLookTargetMemories(v, Construction.standable(level, to, 2), JOG_SPEED, 0);
			}
			case SQUAT -> {
				v.getNavigation().stop();
				if (d.beat % 12 == 0) {
					level.playSound(null, v.blockPosition(), SoundEvents.PLAYER_BREATH, SoundSource.NEUTRAL, 0.4F, 0.9F);
				}
			}
			case PLAY -> {
				v.getNavigation().stop();
				v.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
				int pitch = TUNE[d.beat % TUNE.length];
				if (!WayfarerCallings.musician(v)) {
					// (a Musician plays the hall's real song instead: WayfarerCallings, the client's PlaceMusic)
					SoundEvent sound = SoundEvents.NOTE_BLOCK_GUITAR.value();
					level.playSound(null, v.getX(), v.getY(), v.getZ(), sound, SoundSource.NEUTRAL, 0.9F, (float) Math.pow(2.0, (pitch - 12) / 12.0));
				}
				level.sendParticles(ParticleTypes.NOTE, v.getX(), v.getEyeY() + 0.6, v.getZ(), 0, pitch / 24.0, 0.0, 0.0, 1.0);
			}
			default -> {
			}
		}
		return true;
	}

	/** {@code v} leaves off: gets up, and gives back the book or lute we put in their hand. */
	static void stop(Villager v) {
		Doing d = AT.remove(v);
		if (v.getAttachedOrElse(DOING, NONE) != NONE) {
			v.removeAttached(DOING);
		}
		if (d == null) {
			return;
		}
		if (d.what == READ || d.what == SIT) {
			GroundSeats.standUp(v);
		}
		if (d.gaveItem) {
			takeBack(v);
		}
	}

	/** A book or lute left in a wayfarer's hand (the world closed mid-pastime) is taken back as they load. */
	static void tidy(Villager v) {
		if (AT.get(v) == null) {
			takeBack(v);
		}
	}

	private static void takeBack(Villager v) {
		ItemStack held = v.getItemBySlot(EquipmentSlot.MAINHAND);
		if (held.is(Items.BOOK) || held.is(Nightfall.LUTE)) {
			v.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
		}
	}
}

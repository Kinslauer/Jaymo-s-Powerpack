package com.jaymospowers.power.nanite.form;

import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The nanite long punch and the nanite barrage (Andy 2026-12-10: "a long distance punch attack available at all times to the
 * nanite ... and a nanite barrage similar to the jojo stand attack with both arms forming into nanites and a serious damage
 * flurry"; picks p1 to p7, b1 to b7). Both sides read these rules; the world runs them ({@code server.NanoPunch}).
 * <ul>
 * <li><b>Long punch</b>: left mouse held (bare-handed or with a weapon, never at a block), or Sneak + left hold where a plain
 * hold is something else's (combat mode, another power's hold). The arm shoots out as a strand of nanite cubes, fist (or weapon)
 * first, up to {@link #RANGE} blocks along your aim: it strikes the first creature with your own blow and a little push,
 * snatches an item back to your hand, or takes hold of a ledge and pulls you up onto it. Out and back in {@link #OUT} ticks, then
 * {@link #WAIT} ticks before the next ({@link #WAIT_MASTERED} once every nanite power is open). Free.</li>
 * <li><b>Barrage</b>: keep holding after a long punch lands. Both arms turn to nanites and pound everything in a narrow cone
 * ahead ({@link #BARRAGE_REACH} blocks, {@link #CONE_COS}) every {@link #EVERY} ticks for up to {@link #BARRAGE_TICKS}, each blow
 * your full punch plus {@link #PLUS}; the last one throws. What it pounds is rooted; a raised shield or guard takes the blows
 * and breaks after {@link #GUARD_BREAK} ticks; another barrage meeting it starts a barrage clash. You can turn and walk slowly.
 * {@link #COST} energy, then {@link #REST} ticks before the next.</li>
 * </ul>
 */
public final class PunchRules {
	private PunchRules() {
	}

	/** How far the arm reaches (blocks, from the eyes). */
	public static final double RANGE = 8.0;
	/** Out and back (ticks: under half a second). */
	public static final int OUT = 8;
	/** The wait before the next long punch (ticks): 2 seconds, 1 once every nanite power is open. */
	public static final int WAIT = 40, WAIT_MASTERED = 20;
	/** The push a long punch adds to the blow's own knockback. */
	public static final double PUSH = 0.35;

	/** How long a barrage runs at most (ticks), a blow every this many ticks, each this much over a full punch. */
	public static final int BARRAGE_TICKS = 40, EVERY = 3;
	public static final float PLUS = 1.0F;
	/** How far ahead the barrage's arms reach (blocks), and how narrow its cone is (the cosine of its half-width). */
	public static final double BARRAGE_REACH = 5.0, CONE_COS = 0.92;
	/** A barrage can follow a long punch that landed this recently (ticks). */
	public static final int FOLLOW_UP = 20;
	/** A raised shield or guard holds this long under the blows (ticks: about a second), then breaks. */
	public static final int GUARD_BREAK = 20;
	/** The guard's break: how long it stays down (seconds). */
	public static final float GUARD_DOWN = 3.0F;
	/** What a barrage costs to start, and the rest after it (ticks). */
	public static final float COST = 15.0F;
	public static final int REST = 120;
	/** How fast you walk while it runs (a share of your speed taken off). */
	public static final double SLOW = 0.7;
	/** The last blow's throw. */
	public static final double THROW = 1.6, THROW_UP = 0.45;

	/** The forms where your arms are arms (pick p2): your own body, the legs form on the ground or up on six legs, thrusters, the glider. */
	public static boolean armsFree(final NanoForm form) {
		return form == NanoForm.HUMAN || form == NanoForm.LEGS || form == NanoForm.RISEN || form == NanoForm.THRUST || form == NanoForm.GLIDER;
	}

	/** Whether {@code player} can throw the long punch now, by the rules both sides know (the wait is the world's). */
	public static boolean canPunch(final Player player) {
		final NanoState state = NanoAttachments.get(player);
		return state.absorbed() && state.feature(NanoFeatures.PUNCH) && armsFree(state.form()) && !player.isSpectator() && !player.isPassenger()
			&& !player.isSleeping() && player.isAlive();
	}

	/** Whether {@code player} can start a barrage by the rules both sides know (switch, form, the last punch landing). */
	public static boolean canBarrage(final Player player) {
		final NanoState state = NanoAttachments.get(player);
		return canPunch(player) && state.feature(NanoFeatures.BARRAGE);
	}

	// ------------------------------------------------------------------ what everyone sees

	/**
	 * A long punch under way, on anyone who throws one (players and nanite folk): when it began (game time), how far it reaches
	 * (blocks), where the fist goes (world), and whom it struck (entity id, -1: nothing; -2: it took hold of a ledge).
	 */
	public record Punch(long start, float reach, Vec3 end, int target) {
		public static final StreamCodec<RegistryFriendlyByteBuf, Punch> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_LONG, Punch::start,
			ByteBufCodecs.FLOAT, Punch::reach, Vec3.STREAM_CODEC, Punch::end, ByteBufCodecs.VAR_INT, Punch::target, Punch::new);

		/** Whether it struck something living. */
		public boolean landed() {
			return this.target >= 0;
		}
	}

	/** A barrage under way: from {@code start} to {@code end} (game time); {@code ring} is where its last blow went off, at {@code ringAt} (-1: not yet). */
	public record Rush(long start, long end, Vec3 ring, long ringAt) {
		public static final StreamCodec<RegistryFriendlyByteBuf, Rush> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_LONG, Rush::start,
			ByteBufCodecs.VAR_LONG, Rush::end, Vec3.STREAM_CODEC, Rush::ring, ByteBufCodecs.VAR_LONG, Rush::ringAt, Rush::new);
	}

	public static final AttachmentType<Punch> PUNCH = AttachmentRegistry.create(Identifier.fromNamespaceAndPath("jaymosnanites", "long_punch"),
		builder -> builder.syncWith(Punch.CODEC, AttachmentSyncPredicate.all()));
	public static final AttachmentType<Rush> RUSH = AttachmentRegistry.create(Identifier.fromNamespaceAndPath("jaymosnanites", "barrage"),
		builder -> builder.syncWith(Rush.CODEC, AttachmentSyncPredicate.all()));

	/** How far out a long punch is now, 0 to 1 of its reach (out, then back), or -1 when it isn't out. */
	public static float out(final Punch punch, final long now, final float partial) {
		final float t = (now - punch.start() + partial) / OUT;
		if (t < 0.0F || t >= 1.0F) {
			return -1.0F;
		}
		// quick out, a beat at full reach, back
		return t < 0.35F ? t / 0.35F : t < 0.55F ? 1.0F : 1.0F - (t - 0.55F) / 0.45F;
	}

	/** {@code entity}'s long punch, while it's out (null otherwise). */
	public static @Nullable Punch punching(final Entity entity, final float partial) {
		final Punch punch = entity.getAttached(PUNCH);
		return punch != null && out(punch, entity.level().getGameTime(), partial) > 0.0F ? punch : null;
	}

	/** Whether {@code entity} is pounding away in a barrage now. */
	public static boolean barraging(final Entity entity) {
		final Rush rush = entity.getAttached(RUSH);
		if (rush == null) {
			return false;
		}
		final long now = entity.level().getGameTime();
		return now >= rush.start() && now < rush.end();
	}

	/** {@code entity}'s barrage, while it runs or its last blow's ring still shows (null otherwise). */
	public static @Nullable Rush rush(final Entity entity) {
		return entity.getAttached(RUSH);
	}

	/** Whether {@code target} is ahead of {@code from} along {@code look} (unit length), within the barrage's cone and reach. */
	public static boolean inCone(final LivingEntity from, final Vec3 eye, final Vec3 look, final Entity target) {
		final Vec3 to = target.getBoundingBox().getCenter().subtract(eye);
		final double distance = to.length();
		return distance <= BARRAGE_REACH + target.getBbWidth() * 0.5 && distance > 1.0E-3 && to.scale(1.0 / distance).dot(look) >= CONE_COS
			|| target.getBoundingBox().inflate(0.3).clip(eye, eye.add(look.scale(BARRAGE_REACH))).isPresent();
	}

	public static void init() {
		// (the attachment types register as this class loads)
	}
}

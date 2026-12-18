package com.jaymospowers.combat;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.combat.HammerSet.Swing;
import com.jaymospowers.compat.ClashMoveSet;
import com.mojang.serialization.Codec;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Fighting up close with a bow (Andy's bow picks, 2026-12-18, from Spirit of Fight's bow set; its clips are GPL and live in
 * Jaymo's Kingdoms, {@code tools/sof_clips.py}, so the set is only there when Kingdoms is). In combat mode a bow's click is
 * the string's, as any weapon's:
 * <ul>
 * <li><b>The string</b> (b1): a spin that looses an arrow halfway round, a jab with the bow's limb, a spinning kick, and as
 * the finisher a second spin and a long shot. The movement keys steer it as any string's: W the spin shot, A the jab, D the
 * kick, S the jab.</li>
 * <li><b>Shots</b> (b2): each is the bow fully drawn at once, an arrow from the quiver or pack spent as a normal shot
 * ({@link #loose}); with no arrow to hand the blow is a limb jab instead. A shot strikes nothing up close.</li>
 * <li><b>The jab and the kick</b> (b3): light blows that shove the foe back to make room ({@link #JAB_SHOVE},
 * {@link #KICK_SHOVE}).</li>
 * <li><b>Timing</b> (b4): their own, slow, at Finesse 0, quickening evenly to the string's usual pace at Finesse 100 (as
 * Might does for {@link HammerSet}).</li>
 * <li><b>The aimed stance</b> (s1): the grip key ({@code Grip#toggle}) takes it up with their hop and a puff of smoke, which
 * also shoots; its string is three shots, each with a longer wind-up (an aimed shot, a cartwheel with a shot, then a turn
 * with a shot as the finisher). The grip key again backflips you out of it, shooting. Kept on {@link #AIMED}, which the
 * carry poses read.</li>
 * <li><b>In the air</b> (s2): a blow thrown in the air with {@link #AGILITY} Agility or more is a backflip that shoots at
 * its top.</li>
 * <li><b>At a run</b> (s3): the sprint attack is a low slide that shoots, the run carrying you on ({@code SprintAttacks}).</li>
 * </ul>
 * <b>Picks</b> (h1): the bow's own four blows ({@link #OWN}) and, once learnt by watching an archer throw them or stopping
 * them ({@code Learning}), the aimed stance's shots, the backflip and the slide ({@link #LEARNT}) can be put in the bow's
 * string in the Within, as the hammer's extras ({@code StringPicks}, {@code BetterCombatClash#attacks}). A place left on
 * default throws the stance's own blow.
 * <p>
 * Crossbows aren't bows here: they keep the string's plain blows.
 */
public final class BowSet {
	private static final String NS = "jaymoskingdoms:";
	/** Their timing read from each clip's own timeline (ticks: seconds x 20): where it lands or shoots, its length, its recovery. */
	public static final Swing SPIN_SHOT = new Swing(NS + "sof_bow_spin_shot", 8.33F, 29.17F, 7.5F, 1.0F, new float[0]);
	public static final Swing JAB = new Swing(NS + "sof_bow_jab", 4.17F, 24.17F, 5.0F, 1.0F, new float[0]);
	public static final Swing KICK = new Swing(NS + "sof_bow_kick", 5.83F, 28.33F, 5.0F, 1.0F, new float[0]);
	public static final Swing LONG_SHOT = new Swing(NS + "sof_bow_long_shot", 23.33F, 40.0F, 10.0F, 1.0F, new float[0]);
	public static final Swing AIMED_SHOT = new Swing(NS + "sof_bow_aimed_shot", 15.83F, 28.33F, 5.0F, 1.0F, new float[0]);
	public static final Swing CARTWHEEL_SHOT = new Swing(NS + "sof_bow_cartwheel_shot", 21.67F, 40.0F, 5.0F, 1.0F, new float[0]);
	public static final Swing TURN_SHOT = new Swing(NS + "sof_bow_turn_shot", 34.17F, 52.5F, 5.0F, 1.0F, new float[0]);
	public static final Swing BACKFLIP_SHOT = new Swing(NS + "sof_bow_backflip_shot", 17.5F, 32.5F, 10.0F, 1.0F, new float[0]);
	public static final Swing SLIDE_SHOT = new Swing(NS + "sof_bow_slide_shot", 18.33F, 33.33F, 10.0F, 1.0F, new float[0]);
	/** Taking up the aimed stance (the hop and the smoke, then a shot) and leaving it (the backflip and a shot). */
	public static final Swing TAKE_AIM = new Swing(NS + "sof_bow_take_aim", 27.5F, 47.5F, 13.33F, 1.0F, new float[0]);
	public static final Swing FLIP_OUT = new Swing(NS + "sof_bow_flip_out", 25.0F, 35.0F, 6.67F, 1.0F, new float[0]);
	/** When the smoke puffs in each (ticks into the clip at its own pace). */
	static final float TAKE_AIM_SMOKE = 5.0F, FLIP_OUT_SMOKE = 4.17F;

	/** The string's places by key (W, A, D, S: {@code Steer}), then the finisher; in order with no key, W, A, D. */
	public static final List<Swing> STRING = List.of(SPIN_SHOT, JAB, KICK, JAB, LONG_SHOT);
	public static final List<Swing> AIMED_STRING = List.of(AIMED_SHOT, CARTWHEEL_SHOT, AIMED_SHOT, AIMED_SHOT, TURN_SHOT);
	/** The bow's own blows, its picks' first places ({@code BetterCombatClash#attacks}): always open. */
	public static final List<Swing> OWN = List.of(SPIN_SHOT, JAB, KICK, LONG_SHOT);
	/** The moves learnt and put in a string (Andy's h1), offered after {@link #OWN}. */
	public static final List<Swing> LEARNT = List.of(AIMED_SHOT, CARTWHEEL_SHOT, TURN_SHOT, BACKFLIP_SHOT, SLIDE_SHOT);
	/** Every pick's animation, in pick order: {@link #OWN}, then {@link #LEARNT}. */
	public static final List<String> PICKS = java.util.stream.Stream.concat(OWN.stream(), LEARNT.stream()).map(Swing::clip).toList();
	/** The picks key every bow's string is kept under ({@code StringPicks#kind}). */
	public static final String KIND = "bow";
	/** The blows that loose an arrow rather than strike. */
	static final List<Swing> SHOTS = List.of(SPIN_SHOT, LONG_SHOT, AIMED_SHOT, CARTWHEEL_SHOT, TURN_SHOT, BACKFLIP_SHOT, SLIDE_SHOT,
		TAKE_AIM, FLIP_OUT);

	/** The Agility it takes to backflip-shoot in the air (Andy's s2, as the near miss's). */
	public static final int AGILITY = 20;
	/** How hard the jab and the kick shove what they land on back (blocks a tick, along the ground). */
	static final double JAB_SHOVE = 0.7, KICK_SHOVE = 0.3;
	/** The backflip's lift as it starts and the aimed stance's hop (blocks a tick, up). */
	static final double FLIP_LIFT = 0.3, HOP = 0.25;
	/** How far the jab and kick reach, for the swing's warning (blocks); a shot warns nobody up close. */
	static final double REACH = 2.5, SHOT_REACH = 0.5;
	/** Finesse at which the set goes at the string's usual pace (Andy's b4). */
	static final float FULL_FINESSE = 100.0F;

	/** On a player in the aimed stance. Saved, and told to everyone (the carry poses read it). */
	public static final AttachmentType<Boolean> AIMED = AttachmentRegistry.create(JaymosPowers.id("bow_aimed"),
		builder -> builder.persistent(Codec.BOOL).syncWith(ByteBufCodecs.BOOL, AttachmentSyncPredicate.all()));

	private static final boolean KINGDOMS = FabricLoader.getInstance().isModLoaded("jaymoskingdoms");

	/** A shot or a puff of smoke still to come from a stance change (not a blow of the string): when (game time), and what. */
	private record Due(long at, boolean shot, boolean aimed) {
	}

	private static final Map<UUID, List<Due>> DUE = new HashMap<>();
	/** The blow under way per player: the set's swing, for its landing. */
	private static final Map<UUID, Swing> THROWN = new HashMap<>();

	public static final ClashMoveSet SET = new ClashMoveSet() {
		@Override
		public int swing(ServerPlayer player, Blow blow) {
			if (!carries(player)) {
				THROWN.remove(player.getUUID());
				return Fighting.NOT_OURS;
			}
			Swing swing = pick(player, blow.fourth());
			THROWN.put(player.getUUID(), swing);
			if (swing == BACKFLIP_SHOT) {
				player.push(0.0, FLIP_LIFT, 0.0);
				player.needsSync = true;
			}
			throwSwing(player, swing, blow.impact(), blow.fourth());
			return blow.outOfDash() && player.onGround() ? Fighting.LUNGE : Fighting.THROWN;
		}

		@Override
		public void cancelled(ServerPlayer player) {
			THROWN.remove(player.getUUID());
		}

		@Override
		public float damage(ServerPlayer player, LivingEntity target, int variant, float damage, boolean held) {
			Swing swing = THROWN.get(player.getUUID());
			return swing == null ? damage : damage * swing.share();
		}

		@Override
		public void landed(ServerPlayer player, LivingEntity target, int variant, float damage) {
			Swing swing = THROWN.get(player.getUUID());
			if (swing == JAB || swing == KICK) {
				shove(player, target, swing == JAB ? JAB_SHOVE : KICK_SHOVE);
			}
		}
	};

	private BowSet() {
	}

	public static void init() {
		ServerTickEvents.END_SERVER_TICK.register(BowSet::tick);
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			DUE.remove(handler.player.getUUID());
			THROWN.remove(handler.player.getUUID());
		});
	}

	/** Whether {@code holder} fights with the bow set just now: a bow (not a crossbow) in the main hand, with Kingdoms there. */
	public static boolean carries(LivingEntity holder) {
		return KINGDOMS && holder.getMainHandItem().getItem() instanceof BowItem;
	}

	/** Whether {@code stack} is a bow the set fights with (not a crossbow), with Kingdoms there. Either side. */
	public static boolean bowItem(ItemStack stack) {
		return KINGDOMS && stack.getItem() instanceof BowItem;
	}

	/** Whether {@code body} is in the aimed stance (either side). */
	public static boolean aimed(LivingEntity body) {
		return Boolean.TRUE.equals(body.getAttached(AIMED));
	}

	/** Whether {@code swing} is one of the bow set's blows. */
	public static boolean bow(@Nullable Swing swing) {
		return swing != null && swing.clip().startsWith(NS + "sof_bow_");
	}

	/** Whether {@code swing} looses an arrow rather than striking ({@code StringEngine.land}). */
	public static boolean shot(@Nullable Swing swing) {
		return swing != null && SHOTS.contains(swing);
	}

	/** {@code player}'s sprint attack with a bow (s3): the sliding shot, or a jab with no arrow to hand; null without the set. */
	public static @Nullable Swing sprint(ServerPlayer player) {
		return !carries(player) ? null : armed(player) ? SLIDE_SHOT : JAB;
	}

	/** The blow {@code player}'s string throws now: by their stance, the key held, in the air or not, and arrows to hand. */
	static Swing pick(ServerPlayer player, boolean fourth) {
		if (!fourth && !player.onGround() && !player.isInWater() && !player.isPassenger() && !player.getAbilities().flying
			&& com.jaymospowers.core.Agility.points(player) >= AGILITY && armed(player)) {
			return BACKFLIP_SHOT;
		}
		List<Swing> string = aimed(player) ? AIMED_STRING : STRING;
		int place;
		if (fourth) {
			place = string.size() - 1;
		} else {
			int keyed = com.jaymospowers.combat.strings.StringEngine.steeredPlace(player);
			place = keyed >= 0 ? keyed : Math.floorMod(Fighting.blowNumber(player) - 1, 3);
		}
		Swing swing = string.get(Math.clamp(place, 0, string.size() - 1));
		// (Andy's h1) a move picked for this place of the bow's string, if it's theirs to throw (StringPicks#open)
		Integer picked = StringPicks.picked(player, player.getMainHandItem(), Fighting.blowNumber(player), fourth, PICKS.size());
		if (picked != null) {
			Swing chosen = picked < OWN.size() ? OWN.get(picked) : LEARNT.get(picked - OWN.size());
			// (a backflip shot still asks for the Agility the air's does, s2)
			if (chosen != BACKFLIP_SHOT || com.jaymospowers.core.Agility.points(player) >= AGILITY) {
				swing = chosen;
			}
		}
		// (Andy's b2) no arrow to hand: the shot is a limb jab instead
		return shot(swing) && !armed(player) ? JAB : swing;
	}

	/** Whether {@code player} has an arrow to loose (creative always). */
	static boolean armed(Player player) {
		ItemStack bow = player.getMainHandItem();
		return player.getAbilities().instabuild || !player.getProjectile(bow).isEmpty();
	}

	/**
	 * Throws {@code swing} as the string's blow being started: at their timing quickened by Finesse (b4), the clip played
	 * whole so it lands or shoots as the blow does.
	 */
	static void throwSwing(ServerPlayer player, Swing swing, int blowImpact, boolean fourth) {
		int ourImpact = Math.max(1, blowImpact);
		long start = Fighting.blowStart(player);
		int ourRecovery = start == Long.MIN_VALUE ? ourImpact : (int) Math.max(1L, Fighting.blowReady(player) - start - ourImpact);
		float pace = paced(player, swing, ourImpact, ourRecovery);
		int impact = Math.max(1, Math.round(swing.hit() * pace));
		int recovery = Math.max(1, Math.round(swing.recover() * pace));
		com.jaymospowers.combat.strings.StringEngine.retime(player, swing, impact, recovery, pace);
		// (h1) a learnt move thrown is told to Learning, so those watching count it toward it as they would an archer's
		Learning.swung(player, LEARNT.contains(swing) ? swing.clip() : null, fourth, impact, Math.round(swing.hit()));
		com.jaymospowers.compat.BetterCombatClash.launcher(player, swing.clip(), impact, swing.upswing(), shot(swing) ? SHOT_REACH : REACH);
	}

	/**
	 * The share of their own pace {@code swing} goes at for {@code body} (1 at Finesse 0, smaller is quicker), given the
	 * string's own wind-up and recovery for the blow: Andy's b4, quickening evenly to the usual pace at Finesse 100.
	 */
	static float paced(LivingEntity body, Swing swing, int ourImpact, int ourRecovery) {
		float theirs = swing.hit() + swing.recover();
		float quickest = Math.min(1.0F, Math.max(1, ourImpact + ourRecovery) / theirs);
		int finesse = body instanceof Player player ? com.jaymospowers.compat.KingdomsCompat.finesse(player) : 0;
		float k = Mth.clamp(Math.max(0, finesse) / FULL_FINESSE, 0.0F, 1.0F);
		return 1.0F - (1.0F - quickest) * k;
	}

	/**
	 * Looses an arrow from {@code body}'s bow as a full draw (Andy's b2): the bow's own shot, its arrow spent as any shot's.
	 * Nothing if the bow is gone from the hand or no arrow is to hand.
	 */
	public static void loose(LivingEntity body) {
		ItemStack bow = body.getMainHandItem();
		if (bow.getItem() instanceof BowItem item && body.level() instanceof ServerLevel level) {
			item.releaseUsing(bow, level, body, 0);
		}
	}

	/**
	 * The grip key with a bow in hand ({@code Grip#toggle}, Andy's s1): takes up the aimed stance with their hop and smoke,
	 * shooting, or backflips out of it, shooting. In a lull of combat mode the move plays whole; out of a fight, or in the
	 * middle of a blow, the stance only changes. False if no bow is in hand (the grip key does as ever).
	 */
	public static boolean toggle(ServerPlayer player) {
		if (!carries(player)) {
			return false;
		}
		boolean now = !aimed(player);
		if (now) {
			player.setAttached(AIMED, true);
		} else {
			player.removeAttached(AIMED);
		}
		player.sendOverlayMessage(Component.translatable(now ? "message.jaymospowers.bow.aimed" : "message.jaymospowers.bow.loose"));
		if (!CombatStance.on(player) || com.jaymospowers.combat.strings.StringEngine.busy(player) || Fighting.cantFight(player)) {
			return true;
		}
		Swing swing = now ? TAKE_AIM : FLIP_OUT;
		float pace = paced(player, swing, 0, 0);
		int impact = Math.max(1, Math.round(swing.hit() * pace));
		long time = player.level().getGameTime();
		List<Due> due = DUE.computeIfAbsent(player.getUUID(), k -> new java.util.ArrayList<>());
		due.clear();
		due.add(new Due(time + Math.round((now ? TAKE_AIM_SMOKE : FLIP_OUT_SMOKE) * pace), false, now));
		if (armed(player)) {
			due.add(new Due(time + impact, true, now));
		}
		// (the next blow waits for the move to be done)
		Fighting.readyAt(player, Fighting.clashNow(player) + impact + Math.max(1, Math.round(swing.recover() * pace)));
		com.jaymospowers.compat.BetterCombatClash.launcher(player, swing.clip(), impact, swing.upswing(), SHOT_REACH);
		player.push(0.0, now ? HOP : FLIP_LIFT, 0.0);
		player.needsSync = true;
		return true;
	}

	private static void tick(MinecraftServer server) {
		if (DUE.isEmpty()) {
			return;
		}
		for (Iterator<Map.Entry<UUID, List<Due>>> it = DUE.entrySet().iterator(); it.hasNext();) {
			Map.Entry<UUID, List<Due>> entry = it.next();
			ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
			if (player == null || !player.isAlive() || !carries(player)) {
				it.remove();
				continue;
			}
			long time = player.level().getGameTime();
			for (Iterator<Due> each = entry.getValue().iterator(); each.hasNext();) {
				Due due = each.next();
				if (time < due.at()) {
					continue;
				}
				each.remove();
				if (due.shot()) {
					loose(player);
				} else {
					smoke(player);
				}
			}
			if (entry.getValue().isEmpty()) {
				it.remove();
			}
		}
	}

	/** Their puff as the stance changes: a ring of smoke along the ground and their slash's hiss. */
	private static void smoke(ServerPlayer player) {
		ServerLevel level = player.level();
		for (int i = 0; i < 24; i++) {
			double a = i * Math.PI * 2.0 / 24.0;
			level.sendParticles(ParticleTypes.SMOKE, player.getX() + Math.cos(a) * 0.6, player.getY() + 0.1, player.getZ() + Math.sin(a) * 0.6, 0,
				Math.cos(a), 0.02, Math.sin(a), 0.12);
		}
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 0.5F, 1.6F);
	}

	private static void shove(ServerPlayer player, LivingEntity target, double strength) {
		if (Fighting.steady(target)) {
			return;
		}
		Vec3 away = target.position().subtract(player.position()).multiply(1.0, 0.0, 1.0);
		if (away.lengthSqr() < 1.0E-4) {
			away = Vec3.directionFromRotation(0.0F, player.getYRot());
		}
		Vec3 dir = away.normalize();
		target.push(dir.x * strength, 0.1 * strength, dir.z * strength);
		target.needsSync = true;
	}
}

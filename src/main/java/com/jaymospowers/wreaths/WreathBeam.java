package com.jaymospowers.wreaths;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.compat.KingdomsCompat;
import com.jaymospowers.core.BeamClash;
import com.jaymospowers.core.BeamScars;
import com.jaymospowers.core.Dismember;
import com.jaymospowers.core.HudBar;
import com.jaymospowers.core.Shakes;
import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.core.wounds.Downed;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The sigil wreath's Shoulder Beam ({@link #MOVE}), toggled from the skill bar: a 48-block beam of the wreath's own
 * light fired from the wearer's shoulder for as long as its charge holds (about 25 seconds from full).
 * <ul>
 * <li><b>Merged beam (solo):</b> sneaking while the wreath's suit ({@link WreathSuit}) is up channels the chest sigil
 * into the shoulder beam as well, widening and strengthening it for extra charge.</li>
 * <li><b>Merged beam (allies):</b> two allied wreath bearers within {@link #MERGE_RANGE} blocks firing along roughly the
 * same line lock their streams into a single thicker, twin-coloured merged beam.</li>
 * <li><b>Clashes:</b> registered with {@link BeamClash}, so meeting an enemy's beam head-on starts a beam struggle.</li>
 * </ul>
 */
public final class WreathBeam {
	/** The Shoulder Beam on the skill bar, whichever wreath is worn. */
	public static final String MOVE = "wreath_beam";

	// ---- tuning ----
	/** Maximum reach (blocks) and half-width of the beam's hit box (plain vs merged). */
	public static final double RANGE = 48.0;
	static final double WIDTH = 0.55, MERGED_WIDTH = 0.9;
	/** Minimum charge to start, drain every {@link #DRAIN_EVERY} ticks (~25 s from 1000 charge), and suit-merge drain. */
	static final int START_COST = 16, DRAIN_EVERY = 2, DRAIN = 4, SUIT_MERGE_DRAIN = 6;
	/** Damage tick interval, base damage per hit, and multipliers for suit-merge and ally-merge. */
	static final int HIT_EVERY = 4;
	static final float BASE_DAMAGE = 2.4F, SUIT_MERGE_MULT = 1.35F, ALLY_MERGE_MULT = 1.65F;
	/** Allied bearers within this distance aiming within {@link #MERGE_COS} (cosine, ~45 deg) merge their beams. */
	static final double MERGE_RANGE = 10.0, MERGE_COS = 0.7;
	/** What each hit takes from a ship out in deep space (a raider's hunter has 5). */
	static final float SHIP_SHARE = 0.25F;
	/** Knockback along the beam per hit (blocks/tick). */
	static final double PUSH = 0.14;
	/** Core width for laser dismemberment when merged. */
	static final double MERGED_CUT = 0.25;

	/** Synced beam state on a player: wreath ordinal and merge mode (0 plain, 1 suit-merged, 2 ally-merged). */
	public record State(int wreath, int merge) {
		static final StreamCodec<RegistryFriendlyByteBuf, State> CODEC = StreamCodec.composite(
			ByteBufCodecs.VAR_INT, State::wreath,
			ByteBufCodecs.VAR_INT, State::merge,
			State::new);
	}

	public static final AttachmentType<State> STATE = AttachmentRegistry.create(JaymosPowers.id("wreath_beam"),
		builder -> builder.syncWith(State.CODEC, AttachmentSyncPredicate.all()));

	/** Active beams on the server: player UUID -> ticks active. */
	private static final Map<UUID, Integer> ACTIVE = new HashMap<>();

	private WreathBeam() {
	}

	static void init() {
		BeamClash.register(new BeamClash.Beam(WreathBeam::clashKind, p -> ACTIVE.containsKey(p.getUUID()), RANGE, WreathBeam::stop));
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (entity instanceof ServerPlayer player) {
				stop(player);
			}
		});
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> stop(handler.getPlayer()));
	}

	static void clear() {
		ACTIVE.clear();
	}

	/** Whether {@code player} is currently firing their Shoulder Beam (either side). */
	public static boolean active(Player player) {
		return player.getAttached(STATE) != null;
	}

	/** Merge mode (0 plain, 1 suit-merged, 2 ally-merged), or -1 if not firing. */
	public static int mergeMode(Player player) {
		State state = player.getAttached(STATE);
		return state == null ? -1 : state.merge();
	}

	private static int clashKind(ServerPlayer player) {
		SigilWreath wreath = SigilWreaths.working(player);
		if (wreath == SigilWreath.WRATH) {
			return BeamClash.KIND_FIRE;
		}
		if (wreath == SigilWreath.DEVOTION) {
			return BeamClash.KIND_FROST;
		}
		return BeamClash.KIND_KI;
	}

	/** Toggles the Shoulder Beam from the skill bar, or shoves the knot if already locked in a {@link BeamClash}. */
	static boolean toggle(ServerPlayer player, SigilWreath wreath, ItemStack stack) {
		if (ACTIVE.containsKey(player.getUUID())) {
			if (BeamClash.isClashing(player)) {
				BeamClash.input(player, false);
				BeamClash.input(player, true);
				return true;
			}
			stop(player);
			return true;
		}
		if (BeamClash.resting(player)) {
			return false;
		}
		if (!player.isCreative()) {
			if (SigilWreaths.charge(stack) < START_COST) {
				SigilWreaths.tooLow(player, stack);
				return false;
			}
			SigilWreaths.addCharge(stack, -START_COST);
		}
		ACTIVE.put(player.getUUID(), 0);
		int merge = suitMerged(player) ? 1 : 0;
		player.setAttached(STATE, new State(wreath.ordinal(), merge));
		ServerLevel level = player.level();
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BEACON_ACTIVATE, SoundSource.PLAYERS, 0.9F, 1.45F);
		Shakes.send(player, 0.6F);
		if (wreath == SigilWreath.AVARICE || wreath == SigilWreath.ECLIPSE) {
			KingdomsCompat.call("ForbiddenArts", "wreath", new Class<?>[] {ServerPlayer.class, boolean.class}, null, player, wreath == SigilWreath.AVARICE);
		}
		return true;
	}

	/** Stops {@code player}'s Shoulder Beam cleanly. */
	public static void stop(ServerPlayer player) {
		boolean was = ACTIVE.remove(player.getUUID()) != null;
		if (player.getAttached(STATE) != null) {
			player.removeAttached(STATE);
		}
		if (was && player.isAlive()) {
			player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BEACON_DEACTIVATE, SoundSource.PLAYERS, 0.5F, 1.3F);
		}
	}

	/** Finds an online player by UUID, falling back to level player lists (e.g. FakePlayers in game tests). */
	static @Nullable ServerPlayer find(MinecraftServer server, UUID id) {
		ServerPlayer player = server.getPlayerList().getPlayer(id);
		if (player != null) {
			return player;
		}
		for (ServerLevel level : server.getAllLevels()) {
			if (level.getPlayerByUUID(id) instanceof ServerPlayer found) {
				return found;
			}
		}
		return null;
	}

	/** Every server tick: nothing at all while nobody is firing a Shoulder Beam. */
	static void tick(MinecraftServer server) {
		if (ACTIVE.isEmpty()) {
			return;
		}
		List<ServerPlayer> firing = new ArrayList<>();
		for (Iterator<Map.Entry<UUID, Integer>> it = ACTIVE.entrySet().iterator(); it.hasNext(); ) {
			Map.Entry<UUID, Integer> entry = it.next();
			ServerPlayer player = find(server, entry.getKey());
			if (player == null || !valid(player)) {
				if (player != null) {
					player.removeAttached(STATE);
				}
				it.remove();
				continue;
			}
			firing.add(player);
		}
		for (ServerPlayer player : firing) {
			if (!ACTIVE.containsKey(player.getUUID())) {
				continue;
			}
			step(player, firing);
		}
	}

	private static boolean valid(ServerPlayer player) {
		return !player.isRemoved() && player.isAlive() && !player.isSpectator() && !player.isSleeping()
			&& !Downed.isDowned(player) && !WreathHolds.is(player, WreathHolds.Kind.CRYSTAL)
			&& SigilWreaths.working(player) != null;
	}

	private static boolean suitMerged(ServerPlayer player) {
		return player.isShiftKeyDown() && WreathSuit.on(player);
	}

	/** Finds an allied wreath bearer also firing nearby along roughly the same aim, or null. */
	private static @Nullable ServerPlayer allyPartner(ServerPlayer player, List<ServerPlayer> firing) {
		Vec3 look = player.getLookAngle();
		ServerPlayer best = null;
		double bestDist = MERGE_RANGE * MERGE_RANGE;
		for (ServerPlayer other : firing) {
			if (other == player || other.level() != player.level() || !WreathWork.friend(player, other)) {
				continue;
			}
			double d2 = player.distanceToSqr(other);
			if (d2 <= bestDist && look.dot(other.getLookAngle()) >= MERGE_COS) {
				bestDist = d2;
				best = other;
			}
		}
		return best;
	}

	private static void step(ServerPlayer player, List<ServerPlayer> firing) {
		SigilWreath wreath = SigilWreaths.working(player);
		if (wreath == null) {
			stop(player);
			return;
		}
		ItemStack stack = SigilWreaths.worn(player, wreath);
		int t = ACTIVE.merge(player.getUUID(), 1, Integer::sum);

		@Nullable ServerPlayer partner = allyPartner(player, firing);
		boolean allyMerge = partner != null;
		boolean suitMerge = !allyMerge && suitMerged(player);
		int merge = allyMerge ? 2 : suitMerge ? 1 : 0;

		State was = player.getAttached(STATE);
		if (was == null || was.wreath != wreath.ordinal() || was.merge != merge) {
			player.setAttached(STATE, new State(wreath.ordinal(), merge));
		}

		// drain charge
		if (t % DRAIN_EVERY == 0 && !player.isCreative()) {
			int baseDrain = suitMerge ? SUIT_MERGE_DRAIN : DRAIN;
			int cost = Math.max(1, SigilWreaths.price(player, wreath, baseDrain));
			SigilWreaths.addCharge(stack, -cost);
			if (SigilWreaths.charge(stack) == 0) {
				player.sendOverlayMessage(Component.translatable("message.jaymospowers.sigil_wreath.beam_spent", stack.getHoverName()).withStyle(ChatFormatting.GRAY));
				stop(player);
				return;
			}
		}

		// HUD gauge showing remaining charge and merge state
		if (t % 4 == 0) {
			float fill = SigilWreaths.charge(stack) / (float) SigilWreaths.CAPACITY;
			Component label = Component.translatable(merge > 0 ? "hud.jaymospowers.wreath_beam.merged" : "hud.jaymospowers.wreath_beam.plain");
			Component pct = Component.literal(SigilWreathItem.percent(stack) + "%");
			HudBar.gauge(player, "wreath_beam", fill, tintFor(wreath), label, pct);
		}

		// while locked in a BeamClash, the clash owns the stream and knot
		if (BeamClash.isClashing(player)) {
			return;
		}

		ServerLevel level = player.level();
		Vec3 from = shoulder(player);
		Vec3 look = player.getLookAngle();
		Vec3 end = from.add(look.scale(RANGE));
		BlockHitResult block = level.clip(new ClipContext(from, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
		if (block.getType() != HitResult.Type.MISS) {
			end = block.getLocation();
			if (merge > 0 || wreath == SigilWreath.WRATH || wreath == SigilWreath.DREAD || wreath == SigilWreath.ECLIPSE || wreath == SigilWreath.DAWN) {
				BeamScars.touch(player, block, merge > 0 ? 0.9 : 0.45);
			}
		}

		// visuals (typed MagicFx beams, never redstone dust)
		if (t % 2 == 0) {
			if (allyMerge && partner != null) {
				SigilWreath otherWreath = SigilWreaths.working(partner);
				int otherColor = otherWreath != null ? otherWreath.color : wreath.color;
				Vec3 junction = from.lerp(shoulder(partner), 0.5).add(look.scale(2.0));
				MagicFx.beam(level, from, junction, 0.14F, wreath.color, 3);
				// only the lower-UUID bearer draws the shared merged trunk so it isn't doubled
				if (player.getUUID().compareTo(partner.getUUID()) < 0) {
					Vec3 sharedDir = look.add(partner.getLookAngle()).normalize();
					Vec3 sharedEnd = junction.add(sharedDir.scale(RANGE));
					BlockHitResult sharedBlock = level.clip(new ClipContext(junction, sharedEnd, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
					if (sharedBlock.getType() != HitResult.Type.MISS) {
						sharedEnd = sharedBlock.getLocation();
					}
					MagicFx.beam(level, junction, sharedEnd, 0.32F, wreath.color, 3);
					MagicFx.beam(level, junction, sharedEnd, 0.18F, otherColor, 3);
					if (t % 4 == 0) {
						MagicFx.orb(level, junction, 0.4F, wreath.color, 5);
						MagicFx.ring(level, junction, sharedDir, 0.9F, otherColor, 5);
					}
				}
			} else if (suitMerge) {
				Vec3 focus = from.add(look.scale(1.5));
				MagicFx.beam(level, from, focus, 0.13F, wreath.color, 3);
				MagicFx.beam(level, WreathWork.chest(player), focus, 0.13F, wreath.color, 3);
				MagicFx.beam(level, focus, end, 0.26F, wreath.color, 3);
				if (t % 4 == 0) {
					MagicFx.orb(level, focus, 0.3F, wreath.color, 5);
				}
			} else {
				MagicFx.beam(level, from, end, 0.16F, wreath.color, 3);
			}
		}
		if (t % 4 == 0) {
			MagicFx.orb(level, from, 0.2F, wreath.color, 4);
			level.sendParticles(MagicFx.wisp(wreath.color, merge > 0 ? 1.1F : 0.8F), end.x, end.y, end.z, merge > 0 ? 3 : 2, 0.15, 0.15, 0.15, 0.03);
		}
		if (t % 8 == 0) {
			level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BEACON_AMBIENT, SoundSource.PLAYERS, 0.45F, merge > 0 ? 1.25F : 1.55F);
			Shakes.send(player, merge > 0 ? 0.55F : 0.3F);
		}

		if (t % HIT_EVERY != 0) {
			return;
		}

		double width = merge > 0 ? MERGED_WIDTH : WIDTH;
		float mult = allyMerge ? ALLY_MERGE_MULT : suitMerge ? SUIT_MERGE_MULT : 1.0F;
		float strength = SigilWreaths.strength(player);
		float damage = BASE_DAMAGE * strength * mult;

		com.jaymospowers.power.zfighter.pod.SpaceSolo.beam(player, from, end, SHIP_SHARE * strength * mult);
		for (LivingEntity target : caught(player, from, end, width)) {
			if (WreathWork.friend(player, target)) {
				// Azure Hope's beam extinguishes burning allies instead of harming them
				if (wreath == SigilWreath.HOPE && target.isOnFire()) {
					target.clearFire();
				}
				continue;
			}
			if (!WreathWork.fair(player, target)) {
				continue;
			}
			if (merge > 0) {
				Dismember.laser(target, player, from, end, MERGED_CUT);
			}
			float hitDamage = wreath == SigilWreath.DAWN && WreathWork.undead(target) ? damage + 1.5F * strength * mult : damage;
			if (target.hurtServer(level, WreathWork.magic(player), hitDamage)) {
				double push = (wreath == SigilWreath.RESOLVE ? PUSH * 1.6 : PUSH) * (merge > 0 ? 1.3 : 1.0);
				WreathWork.push(target, new Vec3(look.x * push, look.y * push * 0.4 + 0.04, look.z * push));
				elementTouch(player, wreath, target);
			}
		}
	}

	private static void elementTouch(ServerPlayer by, SigilWreath wreath, LivingEntity target) {
		switch (wreath) {
			case WRATH -> target.igniteForSeconds(2.0F);
			case DREAD -> WreathWork.give(target, by, MobEffects.WEAKNESS, 30, 0);
			case DEVOTION -> WreathWork.give(target, by, MobEffects.SLOWNESS, 30, 0);
			case ECLIPSE -> WreathWork.give(target, by, MobEffects.WITHER, 40, 0);
			default -> {
			}
		}
	}

	/** Where the beam leaves: just over the player's main-arm shoulder. */
	static Vec3 shoulder(ServerPlayer player) {
		Vec3 eye = player.getEyePosition();
		Vec3 look = player.getLookAngle();
		float yaw = player.getYRot() * Mth.DEG_TO_RAD;
		double sideSign = player.getMainArm() == HumanoidArm.LEFT ? -1.0 : 1.0;
		double rightX = -Math.cos(yaw) * sideSign;
		double rightZ = -Math.sin(yaw) * sideSign;
		return eye.add(rightX * 0.42 + look.x * 0.25, -0.2 + look.y * 0.25, rightZ * 0.42 + look.z * 0.25);
	}

	private static List<LivingEntity> caught(ServerPlayer player, Vec3 from, Vec3 to, double width) {
		List<LivingEntity> out = new ArrayList<>();
		for (LivingEntity entity : player.level().getEntitiesOfClass(LivingEntity.class, new AABB(from, to).inflate(width + 1.0),
			e -> e != player && e.isAlive() && !e.isSpectator())) {
			AABB box = entity.getBoundingBox().inflate(width);
			if (box.contains(from) || box.clip(from, to).isPresent()) {
				out.add(entity);
			}
		}
		return out;
	}

	private static int tintFor(SigilWreath wreath) {
		return switch (wreath) {
			case RESOLVE -> HudBar.GREEN;
			case HOPE -> HudBar.AQUA;
			case WRATH -> HudBar.RED;
			case DREAD -> HudBar.YELLOW;
			case AVARICE -> HudBar.GOLD;
			case MERCY, DEVOTION -> HudBar.PURPLE;
			case ECLIPSE -> HudBar.DARK_RED;
			case DAWN -> HudBar.GREY;
		};
	}
}

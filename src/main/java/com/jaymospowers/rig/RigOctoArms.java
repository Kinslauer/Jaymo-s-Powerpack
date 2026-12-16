package com.jaymospowers.rig;

import com.jaymospowers.JaymosPowers;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.npc.villager.AbstractVillager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The Octo Core's arms as legs, and their wear (Andy's nanite suit picks f2, f4 and his note on x8, 2026-12-16). The Core is
 * built with these in (no crisis opens them, x9's note): with the arms out ({@link RigOcto#out}) they do what a nanite host's
 * four back legs do ({@code power.nanite.form.BackLegs}), paid from the Core's charge:
 * <ul>
 * <li>brace you against knockback, blasts, currents and outside shoves ({@link #holds}, {@link #BRACE_COST} a hold);</li>
 * <li>strike beside you and go all out: the Core's own flurry and arm watch already do both ({@link RigOcto});</li>
 * <li>catch your falls, and whoever you carry ({@link #FALL_COST} a block past the first three);</li>
 * <li>hold attack on a foe in reach: the upper claws take hold of what it holds and pull, a tug the stronger side wins, or
 * drag it to you ({@link #TUG_COST} a pull);</li>
 * <li>Sneak against a wall or under a ceiling: they hold you there, hands free ({@link #HANG_COST} a second);</li>
 * <li>push you up off the ground after a knock-down in half the time.</li>
 * </ul>
 * Unlike nanites they're all mechanical and CAN break (x8's note, f4): blows on you with the arms out wear the arm on that
 * side ({@link #WEAR}, kept on the Core), and past {@link #TOUGHNESS} it's broken: it hangs limp and does nothing until it's
 * mended. Mended at a Rig Forge with Rig Salvage (one salvage an arm, scrap a share of one), with iron ingots in hand
 * (slower: {@link #IRON_MENDS} an ingot), or by a Tinkerer for coin (Kingdoms, through {@link #mendAll}).
 */
public final class RigOctoArms {
	// ===== the knobs ================================================================================================
	/** What an arm takes before it breaks (f4: "about as much as a big monster's grip can take"). */
	public static final int TOUGHNESS = 40;
	/** A hold against a push (charge), and how soon another costs again (ticks). */
	public static final int BRACE_COST = 3, BRACE_EVERY = 10;
	/** A caught fall: free up to this far (blocks), then this much charge a block. */
	public static final int FALL_FREE = 3, FALL_COST = 1;
	/** The tug: how often a held tug pulls (ticks), how many pulls a disarm takes at even strength, and each pull's cost. */
	public static final int TUG_EVERY = 10, TUG_PULLS = 3, TUG_COST = 2;
	/** How far the arms reach round you for the tug (blocks). */
	public static final double REACH = 4.5;
	/** Hanging on a wall or ceiling: charge every second. */
	public static final int HANG_COST = 1;
	/** Mending: an iron ingot's worth, how soon the next (ticks); a Fallen Rig Scrap's worth at the Forge. */
	public static final int IRON_MENDS = 8, IRON_EVERY = 20, SCRAP_MENDS = 15;
	/** The Mad Tinkerer's fee to mend, for each worn arm: Kingdoms' silver in the coin of the place, or emeralds without Kingdoms. */
	public static final int TINKER_SILVER = 3, TINKER_EMERALDS = 1;
	/** How many working arms a hold or a caught fall takes. */
	static final int TO_HOLD = 2;

	/** Each arm's wear, on the Octo Core (0 whole, {@link #TOUGHNESS} or more broken); missing = all whole. */
	public static DataComponentType<List<Integer>> WEAR;

	/** Hanging on a wall or under a ceiling on the arms (your game says so; movement is yours). Synced to all, to draw it. */
	public static final AttachmentType<Boolean> HANGING = AttachmentRegistry.create(JaymosPowers.id("rig_octo_hanging"),
		builder -> builder.syncWith(ByteBufCodecs.BOOL, AttachmentSyncPredicate.all()));

	/** Client to server: attack held on a foe in reach (the tug), or Sneak against a wall (the hang), started or let go. */
	public record Hold(int what, boolean on) implements CustomPacketPayload {
		public static final int TUG = 0, HANG = 1;
		public static final Type<Hold> TYPE = new Type<>(JaymosPowers.id("rig_octo_arms_hold"));
		public static final StreamCodec<io.netty.buffer.ByteBuf, Hold> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Hold::what, ByteBufCodecs.BOOL,
			Hold::on, Hold::new);

		@Override
		public Type<Hold> type() {
			return TYPE;
		}
	}

	private static final class State {
		long lastBrace = -100L;
		int tugTarget = -1, tugPulls;
		long tugNext;
		boolean hurried;
		long ironReady;
	}

	private static final Map<UUID, State> STATES = new HashMap<>();

	private RigOctoArms() {
	}

	static void init() {
		WEAR = Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, JaymosPowers.id("rig_octo_wear"),
			DataComponentType.<List<Integer>>builder().persistent(Codec.INT.listOf()).networkSynchronized(ByteBufCodecs.VAR_INT.apply(ByteBufCodecs.list()))
				.build());
		PayloadTypeRegistry.serverboundPlay().register(Hold.TYPE, Hold.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Hold.TYPE, (payload, context) -> hold(context.player(), payload.what(), payload.on()));
		ServerTickEvents.END_SERVER_TICK.register(RigOctoArms::tick);
		ServerLivingEntityEvents.ALLOW_DAMAGE.register(RigOctoArms::allowDamage);
		UseItemCallback.EVENT.register((player, level, hand) -> {
			if (level.isClientSide() || hand != InteractionHand.MAIN_HAND || !(player instanceof ServerPlayer server)) {
				return InteractionResult.PASS;
			}
			return ironMend(server, player.getItemInHand(hand)) ? InteractionResult.SUCCESS : InteractionResult.PASS;
		});
	}

	private static State state(final Player player) {
		return STATES.computeIfAbsent(player.getUUID(), k -> new State());
	}

	// ---------------------------------------------------------------- wear (x8's note, f4)

	/** Arm {@code arm}'s wear on {@code core} (0 for whole). */
	public static int wear(final ItemStack core, final int arm) {
		if (WEAR == null || core.isEmpty()) {
			return 0;
		}
		final List<Integer> wear = core.get(WEAR);
		return wear == null || arm < 0 || arm >= wear.size() ? 0 : wear.get(arm);
	}

	/** Whether arm {@code arm} of {@code core} is broken. */
	public static boolean broken(final ItemStack core, final int arm) {
		return wear(core, arm) >= TOUGHNESS;
	}

	/** Whether arm {@code arm} of {@code player}'s worn Octo Core is broken (both sides). */
	public static boolean broken(final Player player, final int arm) {
		return RigOcto.wears(player) && broken(Rig.core(player), arm);
	}

	/** How many of {@code player}'s arms work (both sides): all of them with none broken; 0 with no Octo Core. */
	public static int working(final Player player) {
		if (!RigOcto.wears(player)) {
			return 0;
		}
		int n = 0;
		for (int i = 0; i < RigOcto.arms(player); i++) {
			if (!broken(player, i)) {
				n++;
			}
		}
		return n;
	}

	/** How many of {@code player}'s arms are broken (both sides). */
	public static int brokenCount(final Player player) {
		return RigOcto.wears(player) ? RigOcto.arms(player) - working(player) : 0;
	}

	/** Whether one of the upper pair (the claws that grab: R the right, G the left) works. */
	public static boolean upperWorks(final Player player) {
		return !broken(player, 0) || !broken(player, 1);
	}

	/** Whether one of the lower pair works. */
	public static boolean lowerWorks(final Player player) {
		return !broken(player, 2) || !broken(player, 3);
	}

	/** Whether any arm of {@code core} is worn at all (a Forge or a Tinkerer has something to mend). */
	public static boolean anyWorn(final ItemStack core) {
		final List<Integer> wear = WEAR == null || core.isEmpty() ? null : core.get(WEAR);
		if (wear != null) {
			for (int w : wear) {
				if (w > 0) {
					return true;
				}
			}
		}
		return false;
	}

	/** Whether {@code player}'s worn Octo Core has a worn arm. */
	public static boolean anyWorn(final Player player) {
		return RigOcto.wears(player) && anyWorn(Rig.core(player));
	}

	private static void setWear(final ItemStack core, final int arm, final int value) {
		final List<Integer> old = core.get(WEAR);
		final List<Integer> wear = new ArrayList<>(old == null ? List.of() : old);
		while (wear.size() <= arm) {
			wear.add(0);
		}
		wear.set(arm, Mth.clamp(value, 0, TOUGHNESS));
		boolean any = false;
		for (int w : wear) {
			any |= w > 0;
		}
		if (any) {
			core.set(WEAR, List.copyOf(wear));
		} else {
			core.remove(WEAR);
		}
	}

	/** Wears arm {@code arm} by {@code amount}; past its toughness it breaks (and lets go of whatever it held). */
	public static void wearArm(final ServerPlayer player, final int arm, final float amount) {
		if (!RigOcto.wears(player) || player.isCreative() || arm < 0 || arm >= RigOcto.arms(player) || amount <= 0.0F) {
			return;
		}
		final ItemStack core = Rig.core(player);
		final boolean was = broken(core, arm);
		setWear(core, arm, wear(core, arm) + Mth.ceil(amount));
		if (!was && broken(core, arm)) {
			snapped(player, arm);
		}
	}

	/** An arm breaks: a crack of metal and sparks, and it goes limp. */
	private static void snapped(final ServerPlayer player, final int arm) {
		final ServerLevel level = player.level();
		level.playSound(null, player.getX(), player.getY() + 1.2, player.getZ(), SoundEvents.ANVIL_LAND, SoundSource.PLAYERS, 0.6F, 1.6F);
		level.playSound(null, player.getX(), player.getY() + 1.2, player.getZ(), SoundEvents.CHAIN_BREAK, SoundSource.PLAYERS, 1.0F, 0.7F);
		level.sendParticles(ParticleTypes.ELECTRIC_SPARK, player.getX(), player.getY() + 1.3, player.getZ(), 14, 0.4, 0.3, 0.4, 0.15);
		if (player.connection != null) {
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.rig_octo.arm_broken", working(player)).withStyle(ChatFormatting.RED));
		}
		if (arm < 2 && !upperWorks(player)) {
			// the claws that held something are gone
			RigOcto.release(player);
		}
		if (working(player) == 0) {
			RigOcto.armsBroken(player);
		}
	}

	/** Mends {@code amount} on the most worn arm of {@code core}; true if there was wear to mend. */
	public static boolean mendWorst(final ItemStack core, final int amount) {
		int worst = -1, most = 0;
		for (int i = 0; i < RigOcto.MAX_ARMS; i++) {
			final int w = wear(core, i);
			if (w > most) {
				most = w;
				worst = i;
			}
		}
		if (worst < 0) {
			return false;
		}
		setWear(core, worst, most - amount);
		return true;
	}

	/** Every arm of {@code core} whole again (a Rig Forge's refit, a Tinkerer's work). */
	public static void mendAll(final ItemStack core) {
		if (WEAR != null && !core.isEmpty()) {
			core.remove(WEAR);
		}
	}

	/** (the Mad Tinkerer, for coin) Every arm of {@code player}'s worn Octo Core whole again; false if none was worn. */
	public static boolean mendAll(final ServerPlayer player) {
		if (!anyWorn(player)) {
			return false;
		}
		mendAll(Rig.core(player));
		mendFx(player);
		return true;
	}

	/** How many arms of {@code player}'s worn Octo Core are worn (the Mad Tinkerer charges for each). */
	public static int wornArms(final Player player) {
		if (!RigOcto.wears(player)) {
			return 0;
		}
		int n = 0;
		for (int i = 0; i < RigOcto.MAX_ARMS; i++) {
			if (wear(Rig.core(player), i) > 0) {
				n++;
			}
		}
		return n;
	}

	private static void mendFx(final ServerPlayer player) {
		player.level().playSound(null, player.getX(), player.getY() + 1.2, player.getZ(), SoundEvents.SMITHING_TABLE_USE, SoundSource.PLAYERS, 0.8F, 1.1F);
		player.level().playSound(null, player.getX(), player.getY() + 1.2, player.getZ(), SoundEvents.PISTON_EXTEND, SoundSource.PLAYERS, 0.6F, 1.3F);
	}

	/** At a Rig Forge, Rig Salvage (or Fallen Rig Scrap) in hand with a worn arm on the worn Octo Core: mended first. */
	static boolean forgeMend(final ServerPlayer player, final ItemStack held) {
		if (!anyWorn(player) || !(held.is(Rig.SALVAGE) || held.is(Rig.SCRAP))) {
			return false;
		}
		mendWorst(Rig.core(player), held.is(Rig.SALVAGE) ? TOUGHNESS : SCRAP_MENDS);
		if (!player.isCreative()) {
			held.shrink(1);
		}
		mendFx(player);
		player.sendOverlayMessage(Component.translatable("message.jaymospowers.rig_octo.arm_mended", working(player)).withStyle(ChatFormatting.AQUA));
		return true;
	}

	/** An iron ingot in hand with a worn arm: hammered and bent back into shape a little at a time (slower than the Forge). */
	private static boolean ironMend(final ServerPlayer player, final ItemStack held) {
		if (!held.is(Items.IRON_INGOT) || !anyWorn(player) || RigOcto.heldId(player) >= 0) {
			return false;
		}
		final State state = state(player);
		final long now = player.level().getGameTime();
		if (now < state.ironReady) {
			return true;
		}
		state.ironReady = now + IRON_EVERY;
		mendWorst(Rig.core(player), IRON_MENDS);
		if (!player.isCreative()) {
			held.shrink(1);
		}
		player.level().playSound(null, player.getX(), player.getY() + 1.2, player.getZ(), SoundEvents.ANVIL_USE, SoundSource.PLAYERS, 0.5F, 1.4F);
		player.getCooldowns().addCooldown(held, IRON_EVERY);
		if (!anyWorn(player)) {
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.rig_octo.arms_whole").withStyle(ChatFormatting.AQUA));
		}
		return true;
	}

	// ---------------------------------------------------------------- the legs' work

	/** Whether {@code player}'s arms are out with enough of them working to hold you (both sides). */
	public static boolean bracing(final Player player) {
		return RigOcto.out(player) && working(player) >= TO_HOLD;
	}

	/** Whether {@code player} hangs on the arms on a wall or under a ceiling (both sides). */
	public static boolean hanging(final Player player) {
		return bracing(player) && Boolean.TRUE.equals(player.getAttached(HANGING));
	}

	/**
	 * Something tried to push or pull {@code entity} ({@code strength} as the game's knockback has it): with the arms out
	 * they hold, digging in (for {@link #BRACE_COST}, and the push wears an arm); true when held.
	 */
	public static boolean holds(final LivingEntity entity, final double strength) {
		if (!(entity instanceof ServerPlayer player) || strength <= 0.0 || !bracing(player)) {
			return false;
		}
		final State state = state(player);
		final long now = player.level().getGameTime();
		if (now - state.lastBrace >= BRACE_EVERY) {
			if (!Rig.spend(player, BRACE_COST)) {
				return false; // out of charge: the push takes you
			}
			state.lastBrace = now;
			player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ANVIL_STEP, SoundSource.PLAYERS, 0.7F, 0.6F);
			wearArm(player, 2 + player.getRandom().nextInt(2), (float) Math.min(4.0, strength * 4.0));
		}
		return true;
	}

	private static void hold(final ServerPlayer player, final int what, final boolean on) {
		final State state = state(player);
		if (what == Hold.TUG) {
			if (!on || !RigOcto.out(player) || !upperWorks(player)) {
				state.tugTarget = -1;
				return;
			}
			final LivingEntity target = aimed(player);
			if (target == null || !mayGrab(player, target)) {
				state.tugTarget = -1;
				return;
			}
			if (state.tugTarget != target.getId()) {
				state.tugTarget = target.getId();
				state.tugPulls = 0;
				state.tugNext = player.level().getGameTime();
			}
		} else if (what == Hold.HANG) {
			if (on && bracing(player) && !RigOcto.walking(player)) {
				if (player.getAttached(HANGING) == null) {
					player.setAttached(HANGING, true);
					player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.CHAIN_PLACE, SoundSource.PLAYERS, 0.7F, 0.9F);
				}
				player.resetFallDistance();
			} else {
				player.removeAttached(HANGING);
			}
		}
	}

	/** Whether the claws may take hold of {@code target}: never a villager, someone downed, your own pet or a friend. */
	public static boolean mayGrab(final ServerPlayer player, final LivingEntity target) {
		if (target == player || !target.isAlive() || target instanceof AbstractVillager || com.jaymospowers.core.wounds.Downed.isDowned(target)) {
			return false;
		}
		if (target instanceof OwnableEntity pet && pet.getOwner() == player) {
			return false;
		}
		if (target instanceof ServerPlayer other && com.jaymospowers.core.TeamTime.allied(player, other) || player.isAlliedTo(target)) {
			return false;
		}
		return com.jaymospowers.combat.StrayBlows.fighting(player, target) || target instanceof Enemy;
	}

	/** The creature under {@code player}'s crosshair within the arms' reach, or null. */
	private static @Nullable LivingEntity aimed(final ServerPlayer player) {
		final Vec3 eye = player.getEyePosition();
		final Vec3 look = player.getViewVector(1.0F);
		final Vec3 end = eye.add(look.scale(REACH));
		final AABB box = player.getBoundingBox().expandTowards(look.scale(REACH)).inflate(1.0);
		final net.minecraft.world.phys.EntityHitResult hit = net.minecraft.world.entity.projectile.ProjectileUtil.getEntityHitResult(player, eye, end, box,
			e -> e instanceof LivingEntity && e.isAlive() && !e.isSpectator(), REACH * REACH);
		return hit != null && hit.getEntity() instanceof LivingEntity living ? living : null;
	}

	// ---------------------------------------------------------------- every tick

	private static void tick(final MinecraftServer server) {
		final Set<UUID> online = new HashSet<>();
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			online.add(player.getUUID());
			tickPlayer(player);
		}
		STATES.keySet().retainAll(online);
	}

	/** One tick of {@code player}'s arms as legs (the server runs it for everyone online; the game tests call it directly). */
	public static void tickPlayer(final ServerPlayer player) {
		final boolean out = bracing(player);
		final State state = state(player);
		if (!out || RigOcto.walking(player)) {
			if (player.getAttached(HANGING) != null && (!out || RigOcto.walking(player))) {
				player.removeAttached(HANGING);
			}
		}
		if (!RigOcto.out(player) || !upperWorks(player)) {
			state.tugTarget = -1;
		}
		if (!out) {
			state.hurried = false;
			return;
		}
		final long now = player.level().getGameTime();
		if (hanging(player)) {
			player.resetFallDistance();
			if (now % 20 == 0 && !Rig.spend(player, HANG_COST)) {
				player.removeAttached(HANGING); // out of charge: they let go
				RigMind.empty(player);
			}
		}
		for (Entity carried : player.getPassengers()) {
			if (player.fallDistance <= FALL_FREE || Rig.power(player) >= FALL_COST) {
				carried.resetFallDistance(); // (x6) whoever you carry lands with you
			}
		}
		tugTick(player, state, now);
		// (r3) up off the ground after a knock-down in half the time: a quick push-up on the arms
		if (com.jaymospowers.power.web.KitchenCompat.isRising(player)) {
			if (!state.hurried) {
				state.hurried = true;
				com.jaymospowers.power.web.KitchenCompat.hurryRise(player);
			}
		} else {
			state.hurried = false;
		}
	}

	private static void tugTick(final ServerPlayer player, final State state, final long now) {
		if (state.tugTarget < 0 || now < state.tugNext) {
			return;
		}
		if (!(player.level().getEntity(state.tugTarget) instanceof LivingEntity target) || !target.isAlive()
			|| target.distanceToSqr(player) > (REACH + target.getBbWidth()) * (REACH + target.getBbWidth()) || !mayGrab(player, target)) {
			state.tugTarget = -1;
			return;
		}
		if (!Rig.spend(player, TUG_COST)) {
			state.tugTarget = -1;
			RigMind.empty(player);
			return;
		}
		state.tugNext = now + TUG_EVERY;
		RigMoves.start(player, RigOcto.MOVE_CLAMP);
		final ItemStack held = target.getMainHandItem();
		if (!held.isEmpty()) {
			// a tug the stronger side wins: the claws against its grip (a bigger, tougher body holds on longer)
			state.tugPulls++;
			final float grip = target.getMaxHealth() / Math.max(1.0F, player.getMaxHealth());
			final int needs = Math.max(1, Mth.ceil(TUG_PULLS * grip));
			player.level().playSound(null, target.getX(), target.getY(0.6), target.getZ(), SoundEvents.CHAIN_HIT, SoundSource.PLAYERS, 0.7F, 1.0F);
			if (state.tugPulls >= needs && !(target instanceof Player victim && victim.isCreative())) {
				final ItemStack taken = held.copy();
				target.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
				final Vec3 from = target.position().add(0.0, target.getBbHeight() * 0.6, 0.0);
				final ItemEntity drop = new ItemEntity(player.level(), from.x, from.y, from.z, taken);
				final Vec3 toward = player.position().add(0.0, 1.0, 0.0).subtract(from).normalize().scale(0.35);
				drop.setDeltaMovement(toward.x, 0.25, toward.z);
				drop.setPickUpDelay(10);
				player.level().addFreshEntity(drop);
				player.level().playSound(null, target.getX(), target.getY(), target.getZ(), SoundEvents.ITEM_PICKUP, SoundSource.PLAYERS, 0.8F, 0.6F);
				state.tugPulls = 0;
				state.tugTarget = -1;
			}
		} else if (!(target instanceof Player) || com.jaymospowers.combat.StrayBlows.fighting(player, target)) {
			// nothing in its hands: dragged closer (a big beast barely moves)
			final Vec3 toward = player.position().subtract(target.position());
			final double dist = toward.length();
			if (dist > 1.6) {
				final double pull = 0.5 / Math.max(1.0, target.getBbWidth() * target.getBbHeight());
				final Vec3 v = toward.scale(pull / dist);
				target.push(v.x, 0.08, v.z);
				target.syncVelocity = true;
			}
		}
	}

	// ---------------------------------------------------------------- hits and falls

	/** (the game asks before a hit lands; public for the game tests) */
	public static boolean allowDamage(final LivingEntity entity, final DamageSource source, final float amount) {
		if (!(entity instanceof ServerPlayer player) || !RigOcto.out(player)) {
			return true;
		}
		if (source.is(DamageTypeTags.IS_FALL)) {
			// (x6) the arms reach the ground first
			if (!bracing(player)) {
				return true;
			}
			final int cost = Math.max(0, Mth.ceil(player.fallDistance) - FALL_FREE) * FALL_COST;
			if (cost > 0 && !Rig.spend(player, cost)) {
				return true;
			}
			player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ANVIL_STEP, SoundSource.PLAYERS, 0.9F, 0.7F);
			return false;
		}
		if (source.getEntity() != null || source.is(DamageTypeTags.IS_EXPLOSION) || source.is(DamageTypeTags.IS_PROJECTILE)) {
			// a blow on you wears the arm on that side: from above the waist an upper one, below it a lower one
			wearArm(player, armFacing(player, source), amount);
		}
		return true;
	}

	/** The arm on the side {@code source} came from (an upper arm for blows from above the waist), skipping broken ones. */
	private static int armFacing(final ServerPlayer player, final DamageSource source) {
		final Vec3 from = source.getSourcePosition();
		int arm = 2;
		if (from != null) {
			final float yaw = player.yBodyRot * Mth.DEG_TO_RAD;
			final double rx = -Mth.cos(yaw), rz = -Mth.sin(yaw);
			final double right = (from.x - player.getX()) * rx + (from.z - player.getZ()) * rz;
			final boolean high = from.y > player.getY() + player.getBbHeight() * 0.5;
			arm = (high ? 0 : 2) + (right >= 0.0 ? 0 : 1);
		}
		final int arms = RigOcto.arms(player);
		for (int k = 0; k < arms; k++) {
			final int i = (arm + k) % arms;
			if (!broken(player, i)) {
				return i;
			}
		}
		return arm;
	}
}

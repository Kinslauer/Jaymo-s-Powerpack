package vn.taczdof.limb;

import com.tacz.guns.api.TimelessAPI;
import com.tacz.guns.api.item.IGun;
import com.tacz.guns.resource.index.CommonGunIndex;
import com.tacz.guns.resource.pojo.data.gun.Bolt;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.function.BiConsumer;
import java.util.function.Predicate;
import java.util.function.ToDoubleFunction;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;
import vn.taczdof.mag.FeedProfiles;
import vn.taczdof.port.StackTag;

/**
 * The pack's gun jams (Andy's gun jam picks, 2026-12-18), on top of the condition Overhaul keeps on every gun.
 * <ul>
 * <li><b>Which guns</b>: every TaCZ gun but the pack's own old-world guns (the gunpack {@code jaymospowers:}: muskets,
 * flintlocks, the handgonne and arquebus, the fire cannon, the repeaters), which keep their own failures (wet misfires,
 * fizzles). A gun missing from Overhaul's catalog wears at its kind's rate like the rest.</li>
 * <li><b>How often</b>: Overhaul's numbers (nothing above 80% condition, 5% a shot at 50 to 80%, up to 10% near broken),
 * doubled while the gun is wet ({@link #wet}): rain or standing water, the shooter soaked through, or the gun under water or
 * dragged through mud while you crawl in the last {@link #DAMP_TICKS}. Doubling nothing is nothing, so a gun in good
 * condition never jams.</li>
 * <li><b>Three kinds</b> ({@link #MISFIRE}, {@link #EJECT}, {@link #FEED}), picked at random with feed jams rarest. A gun
 * worked by hand (bolt, pump, lever, break-open) or a revolver only ever misfires: working the action once clears it.</li>
 * <li><b>Clearing</b>: R on a jammed gun ({@link ClearJam}) clears it in the kind's time ({@link #CLEAR_TICKS}), quicker by
 * the pace the pack gives ({@link #PACE}: a Marksman, a Gunslinger). Inspect no longer clears.</li>
 * <li><b>NPCs</b> firing a TaCZ gun through the pack's own code wear it and jam with the same odds ({@link #npcShot}), and
 * take the same time to clear it ({@link #beginNpcClear}).</li>
 * <li><b>Seen and heard</b>: each clear is sent to whoever can see the one clearing ({@link ClearShown}), whose clients draw
 * the shared clear move (JamPose, first and third person) and play the gun's rack, the magazine out and in, and the
 * stuck case flipping out. Others hear the dry click of the shot that jammed; you hear yours when you pull the trigger
 * on the jammed gun. The pack hears of each clear starting ({@link #ON_CLEAR}: Jaymo's Kingdoms calls "Jammed!" and has
 * companions cover you).</li>
 * </ul>
 * The jam lives on the gun ({@code TaCZOverhaulJam173}: 0 none, else its kind), so a jammed gun picked up stays jammed.
 */
public final class Jams {
	/** The kinds of jam, as kept on the gun. */
	public static final int NONE = 0, MISFIRE = 1, EJECT = 2, FEED = 3;
	/** How long each kind takes to clear (ticks): a misfire 0.8 s, a failure to eject 1.2 s, a feed jam 2.5 s. */
	static final int[] CLEAR_TICKS = {0, 16, 24, 50};
	/** Shares of the jams that are failures to eject and feed jams (out of 100); the rest are misfires. */
	static final int EJECT_SHARE = 35, FEED_SHARE = 15;
	/** A gun under water, or dragged through mud, stays wet this long after (ticks): two minutes. */
	public static final int DAMP_TICKS = 20 * 120;
	/** How often a player's guns are looked at for water and mud (ticks). */
	static final int DAMP_CHECK = 10;
	/** The quickest any clear goes (ticks), however fast the hands. */
	static final int FASTEST_CLEAR = 4;
	static final String DAMP = "TaCZOverhaulDamp";

	/**
	 * How many times as fast {@code player} clears a jam (1 as it comes). Jaymo's Kingdoms sets it by reflection (its
	 * TaczPerks): a Marksman's quick hands, more for a Gunslinger.
	 */
	public static volatile ToDoubleFunction<Player> PACE = player -> 1.0;
	/**
	 * Told when someone starts clearing a jam, with how long it takes (ticks). Jaymo's Kingdoms sets it by reflection (its
	 * TaczPerks): the "Jammed!" call and companions stepping up to cover.
	 */
	public static volatile @Nullable BiConsumer<LivingEntity, Integer> ON_CLEAR;
	/** More ways a shooter counts as wet, set by the pack (null: none). */
	public static volatile @Nullable Predicate<LivingEntity> WET;

	/** Players clearing a jam: which gun, in which slot, done at what game time. */
	private static final Map<Player, Clearing> CLEARING = new WeakHashMap<>();
	private static @Nullable Holder<MobEffect> soaked;
	private static boolean lookedForSoaked;

	private Jams() {
	}

	static void init() {
		PayloadTypeRegistry.serverboundPlay().register(ClearJam.TYPE, ClearJam.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(ClearJam.TYPE, (payload, context) -> start(context.player()));
		PayloadTypeRegistry.clientboundPlay().register(ClearShown.TYPE, ClearShown.CODEC);
	}

	/** The TaCZ gun id of {@code stack}, or "". */
	public static String id(ItemStack stack) {
		return GunJamRev173.id(stack);
	}

	/** The pack's own old-world guns (its gunpack), which don't wear-jam. */
	public static boolean oldWorld(String id) {
		return id.startsWith("jaymospowers:");
	}

	/** Whether {@code stack} is a gun that can jam. */
	public static boolean eligible(@Nullable ItemStack stack) {
		if (stack == null || stack.isEmpty()) {
			return false;
		}
		String id = id(stack);
		return !id.isEmpty() && !oldWorld(id) && !WeaponConditionRev172.external(stack);
	}

	/** The kind of jam {@code stack} has ({@link #NONE} if none). */
	public static int kind(@Nullable ItemStack stack) {
		if (stack == null || stack.isEmpty()) {
			return NONE;
		}
		try {
			var tag = StackTag.get(stack);
			int kind = tag == null ? NONE : tag.getIntOr(GunJamRev173.TAG, NONE);
			return kind < NONE || kind > FEED ? MISFIRE : kind;
		} catch (RuntimeException | LinkageError e) {
			return NONE;
		}
	}

	/** Whether {@code stack} is worked by hand between shots or is a revolver: it only ever misfires. */
	public static boolean actionOnly(ItemStack stack) {
		try {
			IGun gun = IGun.getIGunOrNull(stack);
			if (gun == null) {
				return false;
			}
			Identifier id = gun.getGunId(stack);
			if (FeedProfiles.revolver(id)) {
				return true;
			}
			CommonGunIndex index = TimelessAPI.getCommonGunIndex(id).orElse(null);
			return index != null && index.getGunData().getBolt() == Bolt.MANUAL_ACTION;
		} catch (RuntimeException | LinkageError e) {
			return false;
		}
	}

	/** Whether {@code gun}, in {@code shooter}'s hands, is wet just now. */
	public static boolean wet(LivingEntity shooter, ItemStack gun) {
		if (shooter.isInWaterOrRain() || soaked(shooter)) {
			return true;
		}
		Predicate<LivingEntity> more = WET;
		if (more != null) {
			try {
				if (more.test(shooter)) {
					return true;
				}
			} catch (RuntimeException e) {
				WET = null;
			}
		}
		var tag = StackTag.get(gun);
		return tag != null && tag.getLongOr(DAMP, 0L) > shooter.level().getGameTime();
	}

	/** Whether {@code body} carries Jaymo's Powers' Soaked (wet through); false without Powers. */
	private static boolean soaked(LivingEntity body) {
		if (!lookedForSoaked) {
			lookedForSoaked = true;
			soaked = BuiltInRegistries.MOB_EFFECT.get(Identifier.fromNamespaceAndPath("jaymospowers", "soaked")).orElse(null);
		}
		return soaked != null && body.hasEffect(soaked);
	}

	/** The chance a shot from {@code gun} in {@code shooter}'s hands jams it. */
	public static float risk(LivingEntity shooter, ItemStack gun) {
		float risk = ConditionMathRev172.jamRisk(ConditionMathRev172.fraction(WeaponConditionRev172.wear(gun)));
		return wet(shooter, gun) ? Math.min(1.0F, risk * 2.0F) : risk;
	}

	/** A kind of jam for {@code gun}, at random. */
	static int pick(ItemStack gun, RandomSource random) {
		if (actionOnly(gun)) {
			return MISFIRE;
		}
		int roll = random.nextInt(100);
		return roll < FEED_SHARE ? FEED : roll < FEED_SHARE + EJECT_SHARE ? EJECT : MISFIRE;
	}

	/** {@code shooter} has just fired {@code gun}: it may jam. Answers the kind of jam it took ({@link #NONE} if none). */
	public static int afterShot(LivingEntity shooter, ItemStack gun) {
		if (!eligible(gun) || kind(gun) != NONE) {
			return NONE;
		}
		float risk = risk(shooter, gun);
		RandomSource random = shooter.getRandom();
		if (risk <= 0.0F || random.nextFloat() >= risk) {
			return NONE;
		}
		int kind = pick(gun, random);
		StackTag.putInt(gun, GunJamRev173.TAG, kind);
		if (shooter.level() instanceof ServerLevel level) {
			// the dry click of a gun that didn't cycle, for everyone else (a player hears their own on the next pull)
			level.playSound(shooter instanceof Player player ? player : null, shooter.getX(), shooter.getEyeY(), shooter.getZ(),
				SoundEvents.DISPENSER_FAIL, SoundSource.PLAYERS, 0.6F, 1.6F);
		}
		return kind;
	}

	/**
	 * An NPC's shot from {@code gun}, fired by the pack's own code (a mob can't pull a TaCZ trigger): it wears as a player's
	 * shot does, then may jam. Answers the kind of jam ({@link #NONE} if none). Jaymo's Powers calls it by reflection.
	 */
	public static int npcShot(LivingEntity shooter, ItemStack gun) {
		if (!eligible(gun)) {
			return NONE;
		}
		WeaponConditionRev172.spend(gun, WeaponWearProfileRev177.units(gun));
		return afterShot(shooter, gun);
	}

	/** How long {@code who} takes to clear {@code gun}'s jam (ticks; 0 if it isn't jammed). */
	public static int clearTicks(LivingEntity who, ItemStack gun) {
		int kind = kind(gun);
		if (kind == NONE) {
			return 0;
		}
		double pace = 1.0;
		if (who instanceof Player player) {
			try {
				pace = Math.max(0.2, PACE.applyAsDouble(player));
			} catch (RuntimeException e) {
				PACE = p -> 1.0;
			}
		}
		return Math.max(FASTEST_CLEAR, (int) Math.round(CLEAR_TICKS[kind] / pace));
	}

	/**
	 * An NPC starts clearing {@code gun}: shown to those nearby as a player's clear is, and the pack told. Answers how long it
	 * takes (ticks; 0 if it isn't jammed); the NPC clears it ({@link #clear}) when that's up. Jaymo's Powers calls it by
	 * reflection.
	 */
	public static int beginNpcClear(LivingEntity who, ItemStack gun) {
		int ticks = clearTicks(who, gun);
		if (ticks > 0) {
			began(who, kind(gun), ticks);
		}
		return ticks;
	}

	/** A clear of a jam of {@code kind} begun by {@code who}, taking {@code ticks}: shown, and the pack told. */
	private static void began(LivingEntity who, int kind, int ticks) {
		show(who, kind, ticks);
		BiConsumer<LivingEntity, Integer> hook = ON_CLEAR;
		if (hook != null) {
			try {
				hook.accept(who, ticks);
			} catch (RuntimeException | LinkageError e) {
				ON_CLEAR = null;
			}
		}
	}

	/** {@code who}'s clear (a jam of {@code kind}, {@code ticks} long; 0 ticks: called off) sent to everyone who can see it. */
	static void show(LivingEntity who, int kind, int ticks) {
		if (who.level().isClientSide()) {
			return;
		}
		ClearShown shown = new ClearShown(who.getId(), kind, ticks);
		for (ServerPlayer watcher : PlayerLookup.tracking(who)) {
			if (watcher != who && ServerPlayNetworking.canSend(watcher, ClearShown.TYPE)) {
				ServerPlayNetworking.send(watcher, shown);
			}
		}
		if (who instanceof ServerPlayer self && ServerPlayNetworking.canSend(self, ClearShown.TYPE)) {
			ServerPlayNetworking.send(self, shown);
		}
	}

	/** {@code gun}'s jam cleared, by {@code by}: the rack of the action (heard on the clients, with the clear move). */
	public static void clear(LivingEntity by, ItemStack gun) {
		if (kind(gun) == NONE) {
			return;
		}
		StackTag.putInt(gun, GunJamRev173.TAG, NONE);
		if (by instanceof Player player) {
			player.getInventory().setChanged();
		}
	}

	/** Whether {@code player} is clearing a jam just now. */
	public static boolean clearing(Player player) {
		return CLEARING.containsKey(player);
	}

	/** {@code player} pressed R on a jammed gun: the clear starts, unless one is going. */
	static synchronized void start(ServerPlayer player) {
		ItemStack gun = player.getMainHandItem();
		if (!player.isAlive() || kind(gun) == NONE || CLEARING.containsKey(player)) {
			return;
		}
		long now = player.level().getGameTime();
		int ticks = clearTicks(player, gun);
		CLEARING.put(player, new Clearing(gun, player.getInventory().getSelectedSlot(), now + ticks));
		began(player, kind(gun), ticks);
	}

	/** Each server tick of a player: a clear going on, and water or mud on the guns in hand. */
	static synchronized void serverTick(Player player) {
		long now = player.level().getGameTime();
		Clearing going = CLEARING.get(player);
		if (going != null) {
			if (!player.isAlive() || player.getMainHandItem() != going.gun || player.getInventory().getSelectedSlot() != going.slot) {
				// put away or dropped mid-clear: it's still jammed
				CLEARING.remove(player);
				show(player, NONE, 0);
			} else if (now >= going.done) {
				CLEARING.remove(player);
				clear(player, going.gun);
			}
		}
		if (player.tickCount % DAMP_CHECK == 0 && (player.isUnderWater() || crawlingInMud(player))) {
			for (ItemStack held : new ItemStack[] {player.getMainHandItem(), player.getOffhandItem()}) {
				if (eligible(held)) {
					StackTag.putLong(held, DAMP, now + DAMP_TICKS);
				}
			}
		}
	}

	/** Whether {@code body} is crawling (prone, out of water) on or in mud. */
	static boolean crawlingInMud(LivingEntity body) {
		if (body.getPose() != Pose.SWIMMING || body.isInWater()) {
			return false;
		}
		BlockPos at = body.blockPosition();
		return mud(body.level().getBlockState(at)) || mud(body.level().getBlockState(at.below()));
	}

	private static boolean mud(BlockState state) {
		String path = BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath();
		return path.equals("mud") || path.equals("muddy_mangrove_roots") || path.contains("mud") && !path.contains("brick");
	}

	private record Clearing(ItemStack gun, int slot, long done) {
	}

	/** {@code entity} clearing a jam of {@code kind} over {@code ticks} from now; 0 ticks: the clear called off (server to client). */
	public record ClearShown(int entity, int kind, int ticks) implements CustomPacketPayload {
		public static final Type<ClearShown> TYPE = new Type<>(Identifier.parse("taczoverhaul:clear_shown"));
		public static final StreamCodec<RegistryFriendlyByteBuf, ClearShown> CODEC = StreamCodec.composite(
			ByteBufCodecs.VAR_INT, ClearShown::entity, ByteBufCodecs.VAR_INT, ClearShown::kind, ByteBufCodecs.VAR_INT, ClearShown::ticks,
			ClearShown::new);

		@Override
		public Type<ClearShown> type() {
			return TYPE;
		}
	}

	/** R pressed on a jammed gun (client to server). */
	public record ClearJam() implements CustomPacketPayload {
		public static final Type<ClearJam> TYPE = new Type<>(Identifier.parse("taczoverhaul:clear_jam"));
		public static final StreamCodec<RegistryFriendlyByteBuf, ClearJam> CODEC = StreamCodec.unit(new ClearJam());

		@Override
		public Type<ClearJam> type() {
			return TYPE;
		}
	}
}

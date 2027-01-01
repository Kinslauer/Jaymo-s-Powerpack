package com.jaymospowers.rig;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.BlockCluster;
import com.jaymospowers.core.Powers;
import com.jaymospowers.core.fx.MagicFx;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The Octo Core (Andy: "adapt the octopus arms to another rig chestpiece, available through the tinkerer ... and to web
 * tinkerers who find a rig and use the forge. they can fashion tendril like abilities through the 4 mechanical limbs rather
 * than biological ones through the symbiote"; the arms are an idea from the Black Panther mod's waldo harness, CC0, our own
 * build). A Rig Core built at the Forge with four jointed arms folded down its spine ({@link #OCTO} on the Core). Frostborn Rig
 * tech, the Mad Tinkerer's copy of what a symbiote's tendrils do: plates and pistons, nothing grown or alive.
 * <p>Only a Tinkerer (Kingdoms' calling) or a web slinger can set the Forge to build one ({@link #canBuild}). Everything it does
 * is a Rig menu entry (Sneak + J, then J), shown only while one is worn; each needs the Octo Core worn (not the whole set:
 * the arms carry themselves) and costs the Core's charge:
 * <ul>
 * <li><b>Arms out</b> ({@link #ARMS}): unfold the four arms, or fold them away (all the way in, nothing left out). While
 * they are out every full-strength blow you land is followed by one of the arms ({@link #flurry}: lance, crescent, clamp,
 * launch in turn, the tendril whip's combo), and R and G are the upper arms, worked as the symbiote's tendrils are (Andy:
 * "they should be the same as the tendrils"; the grips, tears, throws and combos are the tendrils' own, run in
 * {@code WebTendrils}): hold R (upper right) or G (upper left) on a creature, a player, an item or a corpse and the claw
 * takes it and holds it up ahead, until you press the key again (a toggle); right click draws it back and hurls it where you look ({@link #wind}). Sneak + R or G at a wall or the ground tears a
 * chunk loose. Each arm holds its own, so two at once, and left click with them full is a combo (clap, crush, shatter,
 * thrash, barrage). Rig hover and the palm blast stay in the Rig menu.</li>
 * <li><b>Core only</b> ({@link #CORE_ONLY}): every other Rig piece worn blasts off and parks, leaving the Core and its arms
 * (Andy: "choose to have only the chest piece equipped, and still use the arms"); again, they're called back.</li>
 * <li><b>Arm grab</b> ({@link #GRAB}): the upper arms snatch what you look at (a creature, a player, an item, a corpse) and
 * hold it up in front of you; pressed again, they set it down, and right click hurls it, and it hurts what it hits. With Sneak, aimed at a wall or the
 * ground, they tear a chunk loose to hold and throw instead (the symbiote's rip). Someone downed (Andy's pick from the
 * Black Panther list: "Octo arms carry a downed body") is slung on your back instead, held there by the upper arms with
 * your hands free, for as long as you like: pressed again, they lay them down behind you (right click hurls them).
 * They let go if whoever it is comes to.</li>
 * <li><b>Skewer and hoist</b> ({@link #SKEWER}): the lower arms run the foe through, lift it over your head and slam it
 * down.</li>
 * <li><b>Pinwheel</b> ({@link #PINWHEEL}): all four spin round you: arrows and other shots are batted back at whoever sent
 * them, and whatever stands in reach is struck again and again (the symbiote's reflexes).</li>
 * <li><b>Arm vault</b> ({@link #VAULT}): the lower arms plant and fling you forward and up; pressed again in the air, you
 * come down arms first on what's below (the skewer dive).</li>
 * <li><b>Arm anchor</b> ({@link #ANCHOR}): one arm shoots out on its telescoping struts: at a wall it hauls you there, at a
 * creature it hauls it to you (the tendril zip).</li>
 * <li><b>Arm watch</b> ({@link #WATCH}): a switch: the arms fight on their own, striking the nearest monster in reach and
 * batting away shots, each for a little charge, until the Core runs low. The watch and the flurry strike with a weapon in
 * the Core Hold, and a shield there guards your back ({@link RigOctoWield}).</li>
 * <li><b>Arm walk</b> ({@link #WALK}): a switch, the arms' Wall Crawl (Andy: "they can do wall climbing and walking like the
 * tendrils"): the four arms telescope out to the ground, walls and ceilings round you and carry you along between them,
 * the way the symbiote's Wall Crawl strides (client RigOctoWalk), and on a wall or a ceiling they hold you on it in
 * a free climb (client RigOctoClient; Andy's pick from Adventurer's Harness): they keep holds on whatever is in reach and
 * you go wherever you look and steer, Jump up, Sneak down, forward into a wall up it, never further than they can hold
 * you from, so corners, pillars, overhangs and edges need nothing of their own. Sneak at a wall slams you onto it, Jump
 * or Sneak under a ceiling sticks you there and Sneak again drops you; over the top they haul you onto the ledge.
 * Walking, Jump climbs, Sneak lowers, Sneak on the ground stands you on your feet, and holding Jump in the open (or
 * sprinting) coils them for a leap you let go of. Water doesn't stop them. It drains a little charge while it holds you
 * up; out of charge the arms let go one at a time ({@link #SLIP_EVERY}), and you slip lower with each.</li>
 * <li><b>Jab, cross, blast</b> ({@link #COMBO}; Andy: "a strong jab cross and blast combo"): the upper right arm telescopes
 * out in a jab, the upper left follows with a heavier cross, then all four claws close on one point and fire a focused
 * blast down the look (an instant beam, like the palm blast, paid for in charge).</li>
 * </ul>
 * Mind levels and costs are below. Menu entries and moves are numbered clear of the other Rig patches'.
 */
public final class RigOcto {
	// ---- tuning ----
	/** Rig menu entries ({@link RigPicks}). */
	public static final int ARMS = 80, GRAB = 81, SKEWER = 82, PINWHEEL = 83, VAULT = 84, ANCHOR = 85, WATCH = 86, WALK = 87, COMBO = 88, CORE_ONLY = 89;
	/** The work entries ({@link RigOctoWork}): the Work Arms switch and the Core's hold. */
	public static final int WORK = 90, HOLD = 91;
	/** Arm Build's shapes ({@link RigOctoShapes}): the entry less {@link #BUILD_BASE} is the shape. */
	public static final int BUILD_BASE = 91, PLANE_ENTRY = 92, HOLLOW_PLANE_ENTRY = 93, CIRCLE_ENTRY = 94, RING_ENTRY = 95, STAIRS_ENTRY = 96;
	/** The Arm Slingshot ({@link RigOctoCable}): worked on the wearer's own client, so the server's use of it does nothing. */
	public static final int SLING = 97;
	/** Synced moves ({@link RigMoves}). */
	public static final int MOVE_GRAB = 80, MOVE_HOLD = 81, MOVE_HURL = 82, MOVE_SKEWER = 83, MOVE_PINWHEEL = 84, MOVE_VAULT = 85,
		MOVE_DIVE = 86, MOVE_ANCHOR = 87, MOVE_LANCE = 88, MOVE_CRESCENT = 89, MOVE_CLAMP = 90, MOVE_LAUNCH = 91, MOVE_WATCH = 92,
		MOVE_JAB = 93, MOVE_CROSS = 94, MOVE_BLAST = 95, MOVE_WIND = 96, MOVE_HAMMER = 97;
	public static final int GRAB_TICKS = 8, HOLD_TICKS = 300, HURL_TICKS = 8, SKEWER_TICKS = 22, PINWHEEL_TICKS = 50, VAULT_TICKS = 14,
		DIVE_TICKS = 30, ANCHOR_TICKS = 16, STRIKE_TICKS = 8, WATCH_STRIKE_TICKS = 6, JAB_TICKS = 7, CROSS_TICKS = 8, BLAST_TICKS = 16;
	/**
	 * The arms' throw (Andy: "the throw should again be a right click or hold, whatever is free. with a quick windup, and
	 * powerful toss"): right click with anything in the arms draws it back over your shoulder for this many ticks, then it's
	 * flung the way you look this hard, this much upward. Let go of right click before it's drawn back and it still goes once it is.
	 */
	public static final int WIND_TICKS = 6;
	static final double TOSS_SPEED = 3.2, TOSS_LIFT = 0.25;
	/** How far back (blocks, behind the eyes) and up the wind-up draws what the arms hold. */
	static final double WIND_BACK = 2.6, WIND_UP = 1.4;
	/** Mind levels. */
	public static final int ARMS_LEVEL = 1, GRAB_LEVEL = 1, SKEWER_LEVEL = 2, PINWHEEL_LEVEL = 3, VAULT_LEVEL = 2, ANCHOR_LEVEL = 2, WATCH_LEVEL = 3, WALK_LEVEL = 1,
		COMBO_LEVEL = 2, WORK_LEVEL = 1, HOLD_LEVEL = 1, BUILD_LEVEL = 1, SLING_LEVEL = 2;
	/** Charge each costs (the flurry and the watch per blow or shot). */
	static final int GRAB_COST = 20, RIP_COST = 30, SKEWER_COST = 45, PINWHEEL_COST = 50, VAULT_COST = 20, DIVE_COST = 25, ANCHOR_COST = 20,
		FLURRY_COST = 4, WATCH_COST = 3, COMBO_COST = 50;
	/** Arm grab: reach (blocks), how far ahead it is held and how far down, the steer toward that spot; the rip. */
	static final double GRAB_RANGE = 14.0, HOLD_FORWARD = 2.1, HOLD_DROP = 0.4, HOLD_STEER = 0.45, HOLD_MAX_SPEED = 1.4;
	/** Someone downed carried on your back: this far behind you and this high (blocks, at your size), steered there this hard. */
	static final double BACK_BEHIND = 0.6, BACK_UP = 1.2, BACK_STEER = 0.7;
	/** Who can be slung on your back: no wider or taller than this (blocks), a person's size. */
	static final double BACK_WIDEST = 1.0, BACK_TALLEST = 2.2;
	static final int RIP_PIECES = 6;
	static final float RIP_HARDEST = 4.0F;
	/** What the arms can't lift: anything with more health than this. */
	static final float MOST_HEALTH = 100.0F;
	/** A hurled body: hurt by its speed when it first hits something (at least the minimum), for this long after the throw. */
	static final float IMPACT_MIN = 4.0F, IMPACT_PER_SPEED = 6.0F;
	static final int THROWN_TICKS = 40;
	/** Skewer: reach on the look and round the front (blocks), the stab, the slam, the splash and its reach; what counts as too big to lift. */
	static final double SKEWER_REACH = 12.0, SKEWER_NEAR = 7.0, SPLASH_REACH = 3.5, LIFT_HEIGHT = 3.5;
	static final float STAB_DAMAGE = 8.0F, SLAM_DAMAGE = 14.0F, SPLASH_DAMAGE = 6.0F;
	static final int LIFT_TICKS = 10;
	/** Pinwheel: reach for shots and blows (blocks), the blow and how often. */
	static final double SPIN_SHOT_REACH = 3.0, SPIN_REACH = 2.8;
	static final float SPIN_DAMAGE = 3.0F;
	static final int SPIN_EVERY = 5;
	/** Vault: the fling (forward, up), the window to dive in (ticks); the dive's fall, its reach and blow. */
	static final double VAULT_FORWARD = 1.5, VAULT_UP = 1.0, DIVE_FALL = 2.2, DIVE_REACH = 5.0;
	static final int VAULT_WINDOW = 40;
	static final float DIVE_DAMAGE = 14.0F;
	/** Anchor: reach (blocks) and pull (blocks a tick). */
	public static final double ANCHOR_RANGE = 20.0, ANCHOR_PULL = 1.4;
	/** The flurry: a step's blow on top of yours, the reach round the front; how long the chain waits for your next blow (ticks). */
	static final float LANCE_DAMAGE = 4.0F, CRESCENT_DAMAGE = 4.0F, CLAMP_DAMAGE = 5.0F, LAUNCH_DAMAGE = 6.0F;
	static final double FLURRY_REACH = 4.5;
	static final int FLURRY_GAP = 24, CLAMP_TICKS = 30;
	/** The watch: its reach, its blow, how often it strikes (ticks), and when it switches off (charge). */
	static final double WATCH_REACH = 4.5, WATCH_SHOT_REACH = 3.0;
	public static final float WATCH_DAMAGE = 5.0F;
	static final int WATCH_EVERY = 10, WATCH_LOW = 40;
	/** Climbing: how close a wall must be (blocks). */
	public static final double WALL_GAP = 0.35;
	/** Arm walk: the charge it drains while it holds you off the ground, every this many ticks. */
	static final int WALK_COST = 1, WALK_DRAIN_EVERY = 20;
	/**
	 * Arm walk out of charge: instead of all four letting go at once, one arm loses its grip every this many ticks (the
	 * upper pair first), so you slip and have time to find a ledge; charge coming back (fuel burned in) takes them all back.
	 */
	public static final int SLIP_EVERY = 15;
	/**
	 * Jab, cross, blast: how far the jab and cross telescope out (blocks), their blows and knockback; when the cross and the
	 * blast start after the jab (ticks) and when in the blast it fires; the blast's reach, blow, knockback and kick; the
	 * wait before the combo can go again (ticks).
	 */
	public static final double COMBO_REACH = 7.0, JAB_KNOCK = 0.3, CROSS_KNOCK = 0.9, BLAST_RANGE = 24.0, BLAST_KNOCK = 1.6;
	static final float JAB_DAMAGE = 6.0F, CROSS_DAMAGE = 9.0F, BLAST_DAMAGE = 14.0F, BLAST_SHAKE = 0.6F;
	static final int CROSS_AT = 7, BLAST_AT = 15, BLAST_FIRE = 8, COMBO_COOLDOWN = 40;
	/** Ticks from a jab or cross starting to its claw landing (a quarter of the punch: out fast, then held). */
	static final int PUNCH_LAND = 2;
	/** The Forge's price for the Octo Core in the standard frame: salvage points, iron, pistons. */
	static final int OCTO_POINTS = 15, OCTO_IRON = 8, OCTO_PISTONS = 4;
	public static final int FX = 0x5FE6FF;

	/** On a Rig Core: it is an Octo Core. */
	public static DataComponentType<Boolean> OCTO;

	/** What the arms are doing, synced to everyone (client RigOctoClient): {@link #OUT} and {@link #WATCHING} bits. */
	public static final AttachmentType<Integer> STATE = AttachmentRegistry.create(JaymosPowers.id("rig_octo"),
		builder -> builder.persistent(Codec.INT).syncWith(ByteBufCodecs.VAR_INT, AttachmentSyncPredicate.all()));
	public static final int OUT = 1, WATCHING = 2, WALKING = 4, WORKING = 8;
	/** Bits 4 to 6 of the state: how many arms have let go on the arm walk for want of charge ({@link #SLIP_EVERY}). */
	static final int SLIP_SHIFT = 4, SLIP_MASK = 7 << SLIP_SHIFT;
	/** Who the arms hold (entity id), synced to everyone so the arms are drawn reaching for it; -1 for nothing. */
	public static final AttachmentType<Integer> HELD = AttachmentRegistry.create(JaymosPowers.id("rig_octo_held"),
		builder -> builder.syncWith(ByteBufCodecs.VAR_INT, AttachmentSyncPredicate.all()));

	private static final class Hoist {
		final UUID target;
		int tick;

		Hoist(UUID target) {
			this.target = target;
		}
	}

	private static final class Chain {
		int step;
		long last;
	}

	private record Thrown(UUID entity, UUID thrower, long until) {
	}

	private static final Map<UUID, Hoist> HOISTS = new HashMap<>();
	private static final Map<UUID, Integer> SPINS = new HashMap<>();
	/** Vaulted: the game time the dive window closes; diving: the dive's end. */
	private static final Map<UUID, Long> VAULTED = new HashMap<>(), DIVING = new HashMap<>();
	private static final Map<UUID, Chain> CHAINS = new HashMap<>();
	private static final Map<UUID, Long> HOLD_SINCE = new HashMap<>();
	/** Wearers carrying someone downed on their back (not held up ahead). */
	private static final Set<UUID> ON_BACK = new HashSet<>();
	private static final List<Thrown> THROWN = new ArrayList<>();
	/** When each wearer's combo may go again (game time). */
	private static final Map<UUID, Long> COMBO_READY = new HashMap<>();
	/** Wearers drawing the arms back for a throw (since when), and those who let go of right click before it was drawn back. */
	private static final Map<UUID, Long> WINDING = new HashMap<>();
	private static final Set<UUID> TOSS_READY = new HashSet<>();

	/** Client to server: right click pressed ({@code down}) or let go with something in the arms: the throw's wind-up and toss. */
	public record Wind(boolean down) implements net.minecraft.network.protocol.common.custom.CustomPacketPayload {
		public static final Type<Wind> TYPE = new Type<>(JaymosPowers.id("rig_octo_wind"));
		public static final net.minecraft.network.codec.StreamCodec<io.netty.buffer.ByteBuf, Wind> CODEC =
			net.minecraft.network.codec.StreamCodec.composite(ByteBufCodecs.BOOL, Wind::down, Wind::new);

		@Override
		public Type<Wind> type() {
			return TYPE;
		}
	}

	private RigOcto() {
	}

	static void init() {
		OCTO = Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, JaymosPowers.id("rig_octo"),
			DataComponentType.<Boolean>builder().persistent(Codec.BOOL).networkSynchronized(ByteBufCodecs.BOOL).build());
		AttackEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
			if (!level.isClientSide() && player instanceof ServerPlayer server && entity instanceof LivingEntity target && out(server)
				&& player.getAttackStrengthScale(0.5F) >= 0.9F) {
				// the blow lands first; the arm follows it in
				RigActives.later(server, 2, () -> flurry(server, target));
			}
			return InteractionResult.PASS;
		});
		RigOctoWork.init();
		RigOctoArms.init();
		RigOctoChip.init();
		RigOctoCable.init();
		RigOctoTank.init();
		RigOctoWield.init();
		RigOctoPlate.init();
		SteamHarness.init();
		net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry.serverboundPlay().register(Wind.TYPE, Wind.CODEC);
		net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.registerGlobalReceiver(Wind.TYPE, (payload, context) -> wind(context.player(), payload.down()));
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			WINDING.clear();
			TOSS_READY.clear();
			HOISTS.clear();
			SPINS.clear();
			VAULTED.clear();
			DIVING.clear();
			CHAINS.clear();
			HOLD_SINCE.clear();
			ON_BACK.clear();
			THROWN.clear();
		});
	}

	// ---- the Core ---------------------------------------------------------------------------------------------------------

	/** Whether {@code stack} is an Octo Core. */
	public static boolean is(ItemStack stack) {
		return OCTO != null && !stack.isEmpty() && stack.is(Rig.CORE) && stack.getOrDefault(OCTO, false);
	}

	/**
	 * Forge grades (Andy's pick E1): an Octo Core's grade is its Rig Forge tier ({@link RigTiers}, 1 to 5; refitting it at a
	 * higher Forge raises it). Each grade past the first adds arm reach, dig speed and box size (RigOctoWork) and
	 * {@code GRADE_CHARGE} charge held ({@link Rig#maxCharge}); at {@code SIX_ARMS_GRADE} a fifth and sixth arm come out of
	 * the middle of the spine and work with the rest ({@link #arms}). {@code MAX_ARMS} is the most any Core has.
	 */
	public static final int GRADE_CHARGE = 150, SIX_ARMS_GRADE = RigTiers.MAX_TIER, MAX_ARMS = 6;

	/** {@code core}'s grade: its Forge tier for an Octo Core, else 1. */
	public static int grade(ItemStack core) {
		return is(core) ? RigTiers.of(core) : 1;
	}

	/** The grade of {@code player}'s worn Octo Core (1 with none; both sides). */
	public static int grade(Player player) {
		return grade(Rig.core(player));
	}

	/** How many arms {@code player}'s Octo Core has: four, six at the top grade (both sides). */
	public static int arms(Player player) {
		return grade(player) >= SIX_ARMS_GRADE ? MAX_ARMS : 4;
	}

	/** Whether {@code player} wears an Octo Core (both sides). */
	public static boolean wears(Player player) {
		return is(Rig.core(player));
	}

	/**
	 * The Octo Core strapped on in the Baubles back slot (Andy's pick B5), or empty: worn so, it works as in the chest
	 * slot and leaves that free for a chestplate (both sides).
	 */
	public static ItemStack onBack(Player player) {
		if (RigImplant.in(player)) {
			// a Reactor Implant refuses a second Core
			return ItemStack.EMPTY;
		}
		ItemStack back = com.jaymospowers.baubles.Baubles.backOf(player);
		return is(back) ? back : ItemStack.EMPTY;
	}

	/** Whether {@code player}'s Octo Core is the one strapped on in the back slot (none in the chest slot). */
	public static boolean strapped(Player player) {
		return !player.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.CHEST).is(Rig.CORE) && !onBack(player).isEmpty();
	}

	/** Makes a freshly built Core an Octo Core: the flag, its own name and its own icon. */
	static void make(ItemStack core) {
		core.set(OCTO, true);
		core.set(DataComponents.ITEM_NAME, Component.translatable("item.jaymospowers.rig_octo_core"));
		core.set(DataComponents.ITEM_MODEL, JaymosPowers.id("rig_octo_core"));
	}

	/** An Octo Core, ready to wear (the Tinkerer's lab sells them). */
	public static ItemStack stack() {
		return creativeStack();
	}

	/** An Octo Core as the creative tab shows it. */
	static ItemStack creativeStack() {
		ItemStack core = new ItemStack(Rig.CORE);
		make(core);
		return core;
	}

	/**
	 * Who may set the Forge to build one: a Tinkerer (Kingdoms' calling, who learned the trade from the Mad Tinkerer's
	 * drawings) or a web slinger (who knows what a tendril does from the inside), and anyone in creative.
	 */
	public static boolean canBuild(ServerPlayer player) {
		var power = Powers.of(player);
		return player.isCreative() || com.jaymospowers.compat.KingdomsCompat.tinkerer(player)
			|| power != null && com.jaymospowers.power.web.WebPower.ID.equals(power.id());
	}

	/** Its price at the Forge in {@code frame}: the Core's frame scaling, more salvage and iron, and pistons for the joints. */
	public static RigForgeBlock.Cost cost(RigFrame frame) {
		return new RigForgeBlock.Cost(frame.points(OCTO_POINTS), net.minecraft.world.item.Items.IRON_INGOT, frame.iron(OCTO_IRON),
			net.minecraft.world.item.Items.PISTON, frame == RigFrame.SCRAP ? OCTO_PISTONS / 2 : OCTO_PISTONS);
	}

	// ---- state ------------------------------------------------------------------------------------------------------------

	private static int bits(Player player) {
		Integer state = player.getAttached(STATE);
		return state == null ? 0 : state;
	}

	/** Whether the arms are out (both sides). */
	public static boolean out(Player player) {
		return (bits(player) & OUT) != 0 && wears(player);
	}

	/** Whether the arm watch is on (both sides). */
	public static boolean watching(Player player) {
		return (bits(player) & WATCHING) != 0 && out(player);
	}

	/** Whether the arm walk is on (both sides): the arms carry you when they have something to grab. */
	public static boolean walking(Player player) {
		return (bits(player) & WALKING) != 0 && out(player);
	}

	/**
	 * Whether arms walk {@code player} (both sides): the Octo Core's arm walk, or the nanites' six arms (Andy's nanite pick
	 * Q6: the same arm walk rules, {@code NanoArms}).
	 */
	public static boolean armWalk(Player player) {
		return walking(player) || com.jaymospowers.power.nanite.form.NanoArms.out(player);
	}

	/** How many of the arms have let go on the arm walk for want of charge, 0 to 3 (both sides; the upper pair goes first). */
	public static int slipped(Player player) {
		// (Andy's nanite suit pick f4) a broken arm holds nothing either
		return walking(player) ? Math.min(3, Math.max((bits(player) & SLIP_MASK) >> SLIP_SHIFT, RigOctoArms.brokenCount(player))) : 0;
	}

	/** Held up off the ground on the walking arms (server: no kick for floating, no fall to take). */
	public static boolean carried(Player player) {
		return armWalk(player) && !player.onGround() && !player.isPassenger() && !player.isFallFlying() && !player.isSpectator();
	}

	/** Whether {@code bit} of the arms' state is set (both sides). */
	static boolean has(Player player, int bit) {
		return (bits(player) & bit) != 0;
	}

	/** Sets or clears {@code bit} of the arms' state (server). */
	static void flag(ServerPlayer player, int bit, boolean on) {
		setBits(player, on ? bits(player) | bit : bits(player) & ~bit);
	}

	/** Whether the upper pair is busy (both sides): holding what the grab took, or what R or G took. */
	public static boolean busyUpper(Player player) {
		return heldId(player) >= 0 || gripping(player);
	}

	private static void setBits(ServerPlayer player, int bits) {
		if (bits == 0) {
			player.removeAttached(STATE);
		} else if (bits(player) != bits) {
			player.setAttached(STATE, bits);
		}
	}

	/** The entity the arms hold (both sides), or -1. */
	public static int heldId(Player player) {
		Integer id = player.getAttached(HELD);
		return id == null ? -1 : id;
	}

	/** Whether the arms have a wall to crawl on: the arm walk on and a wall within {@link #WALL_GAP} to the side. */
	public static boolean clinging(Player player) {
		if (!armWalk(player) || player.onGround() || player.isPassenger()) {
			return false;
		}
		AABB box = player.getBoundingBox();
		return !player.level().noCollision(player, box.inflate(WALL_GAP, -0.1, 0.0)) || !player.level().noCollision(player, box.inflate(0.0, -0.1, WALL_GAP));
	}

	/** Whether the arms are crawling you along a ceiling: the arm walk on, off the ground, a ceiling right over your head. */
	public static boolean onCeiling(Player player) {
		if (!armWalk(player) || player.onGround() || player.isPassenger()) {
			return false;
		}
		return !player.level().noCollision(player, player.getBoundingBox().move(0.0, 0.15, 0.0).deflate(0.05, 0.0, 0.05));
	}

	/** Whether only the Octo Core is worn of the Rig (the "Core only" switch is on). */
	public static boolean coreOnly(Player player) {
		if (!wears(player)) {
			return false;
		}
		for (Rig.Piece piece : Rig.Piece.values()) {
			if (piece != Rig.Piece.CORE && Rig.wears(player, piece)) {
				return false;
			}
		}
		return true;
	}

	/** Whether R or G's arms hold anything (or are tearing at a wall). */
	private static boolean gripping(Player player) {
		com.jaymospowers.power.web.WebTendrils.Grips grips = player.getAttached(com.jaymospowers.power.web.WebTendrils.GRIPS);
		return grips != null && (grips.right() >= 0 || grips.left() >= 0) || player.getAttached(com.jaymospowers.power.web.WebTendrils.TUG) != null;
	}

	// ---- the menu ---------------------------------------------------------------------------------------------------------

	/** Whether {@code action} is one of these menu entries. */
	public static boolean is(int action) {
		return action >= ARMS && action <= SLING;
	}

	/** How long one of these moves plays (ticks), or 0. */
	static int length(int kind) {
		return switch (kind) {
			case MOVE_GRAB -> GRAB_TICKS;
			case MOVE_HOLD -> HOLD_TICKS;
			case MOVE_HURL -> HURL_TICKS;
			case MOVE_WIND -> HOLD_TICKS;
			case MOVE_SKEWER, MOVE_HAMMER -> SKEWER_TICKS;
			case MOVE_PINWHEEL -> PINWHEEL_TICKS;
			case MOVE_VAULT -> VAULT_TICKS;
			case MOVE_DIVE -> DIVE_TICKS;
			case MOVE_ANCHOR -> ANCHOR_TICKS;
			case MOVE_LANCE, MOVE_CRESCENT, MOVE_CLAMP, MOVE_LAUNCH -> STRIKE_TICKS;
			case MOVE_WATCH -> WATCH_STRIKE_TICKS;
			case MOVE_JAB -> JAB_TICKS;
			case MOVE_CROSS -> CROSS_TICKS;
			case MOVE_BLAST -> BLAST_TICKS;
			default -> 0;
		};
	}

	static void use(ServerPlayer player, int action) {
		if (!wears(player)) {
			// a steam work harness answers its own: the arms out, the hold, the shapes (SteamHarness)
			if (SteamHarness.use(player, action)) {
				return;
			}
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.rig_octo.needs_core").withStyle(ChatFormatting.GRAY));
			return;
		}
		if (RigOctoChip.disobeys(player)) {
			// (Andy's nanite suit picks c3, c4) a burnt chip, or someone's nanites in the arms: they won't answer
			RigOctoChip.refuse(player);
			return;
		}
		int level = switch (action) {
			case ARMS -> ARMS_LEVEL;
			case GRAB -> GRAB_LEVEL;
			case SKEWER -> SKEWER_LEVEL;
			case PINWHEEL -> PINWHEEL_LEVEL;
			case VAULT -> VAULT_LEVEL;
			case ANCHOR -> ANCHOR_LEVEL;
			case WALK -> WALK_LEVEL;
			case CORE_ONLY -> 1;
			case COMBO -> COMBO_LEVEL;
			case WORK -> WORK_LEVEL;
			case HOLD -> HOLD_LEVEL;
			case PLANE_ENTRY, HOLLOW_PLANE_ENTRY, CIRCLE_ENTRY, RING_ENTRY, STAIRS_ENTRY -> BUILD_LEVEL;
			case SLING -> SLING_LEVEL;
			default -> WATCH_LEVEL;
		};
		if (!RigActives.needs(player, level)) {
			return;
		}
		if (action == ARMS) {
			toggleArms(player);
			return;
		}
		if (action == CORE_ONLY) {
			RigCall.coreOnly(player);
			return;
		}
		if (action == HOLD) {
			// the Core's hold opens with the arms in or out
			RigOctoWork.openHold(player);
			return;
		}
		if (!out(player)) {
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.rig_octo.arms_in").withStyle(ChatFormatting.GRAY));
			return;
		}
		if (!armsFor(player, action)) {
			// (Andy's nanite suit pick f4) a broken arm hangs limp and does nothing until it's mended
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.rig_octo.arms_broken").withStyle(ChatFormatting.RED));
			return;
		}
		switch (action) {
			case GRAB -> grabOrHurl(player);
			case SKEWER -> {
				if (pay(player, SKEWER_COST)) {
					skewer(player);
				}
			}
			case PINWHEEL -> {
				if (pay(player, PINWHEEL_COST)) {
					pinwheel(player);
				}
			}
			case VAULT -> vaultOrDive(player);
			case ANCHOR -> {
				if (pay(player, ANCHOR_COST)) {
					anchor(player);
				}
			}
			case WATCH -> toggleWatch(player);
			case WALK -> toggleWalk(player);
			case COMBO -> combo(player);
			case WORK -> RigOctoWork.toggle(player);
			case PLANE_ENTRY, HOLLOW_PLANE_ENTRY, CIRCLE_ENTRY, RING_ENTRY, STAIRS_ENTRY -> RigOctoWork.pickShape(player, action - BUILD_BASE);
			default -> {
			}
		}
	}

	/**
	 * Whether enough of {@code player}'s arms work for {@code action} (pick f4): the grab, the anchor and the combo need an
	 * upper claw, the skewer and the vault a lower one, the pinwheel, the watch and the walk two arms, the rest any arm.
	 */
	static boolean armsFor(ServerPlayer player, int action) {
		return switch (action) {
			case GRAB, ANCHOR, COMBO -> RigOctoArms.upperWorks(player);
			case SKEWER, VAULT -> RigOctoArms.lowerWorks(player);
			case PINWHEEL -> RigOctoArms.working(player) >= 2;
			// (switching them off always works)
			case WATCH -> RigOctoArms.working(player) >= 2 || watching(player);
			case WALK -> RigOctoArms.working(player) >= 2 || walking(player);
			default -> RigOctoArms.working(player) >= 1;
		};
	}

	/** Every arm broken (pick f4): the watch and the walk stop, and whatever the arms held is let go. */
	static void armsBroken(ServerPlayer player) {
		setBits(player, bits(player) & ~(WATCHING | WALKING | SLIP_MASK));
		release(player);
	}

	/** Whatever the arms hold is let go (dropped, not thrown). */
	static void release(ServerPlayer player) {
		letGo(player, true);
		com.jaymospowers.power.web.WebTendrils.letGoAll(player);
	}

	static boolean pay(ServerPlayer player, int cost) {
		if (Rig.spend(player, cost)) {
			return true;
		}
		RigMind.empty(player);
		return false;
	}

	/** The arms come out by themselves (a burnt chip, or someone else's nanites in them: RigOctoChip). */
	static void forceOut(ServerPlayer player) {
		if (!out(player)) {
			setBits(player, bits(player) | OUT);
			servo(player, 1.3F);
		}
	}

	private static void toggleArms(ServerPlayer player) {
		boolean out = !out(player);
		if (!out) {
			letGo(player, false);
		}
		setBits(player, out ? OUT : 0);
		servo(player, out ? 1.3F : 0.8F);
		player.sendOverlayMessage(Component.translatable(out ? "message.jaymospowers.rig_octo.out" : "message.jaymospowers.rig_octo.in")
			.withStyle(ChatFormatting.AQUA));
	}

	private static void toggleWatch(ServerPlayer player) {
		boolean on = !watching(player);
		if (on && Rig.power(player) < WATCH_LOW && !player.isCreative()) {
			RigMind.empty(player);
			return;
		}
		setBits(player, on ? bits(player) | WATCHING : bits(player) & ~WATCHING);
		servo(player, on ? 1.6F : 0.9F);
		player.sendOverlayMessage(Component.translatable(on ? "message.jaymospowers.rig_octo.watch_on" : "message.jaymospowers.rig_octo.watch_off")
			.withStyle(ChatFormatting.AQUA));
	}

	private static void toggleWalk(ServerPlayer player) {
		boolean on = !walking(player);
		if (on && Rig.power(player) < WALK_COST * 10 && !player.isCreative()) {
			RigMind.empty(player);
			return;
		}
		setBits(player, on ? bits(player) | WALKING : bits(player) & ~(WALKING | SLIP_MASK));
		servo(player, on ? 0.9F : 0.7F);
		player.sendOverlayMessage(Component.translatable(on ? "message.jaymospowers.rig_octo.walk_on" : "message.jaymospowers.rig_octo.walk_off")
			.withStyle(ChatFormatting.AQUA));
	}

	private static void servo(ServerPlayer player, float pitch) {
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PISTON_EXTEND, SoundSource.PLAYERS, 0.6F, pitch);
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ARMOR_EQUIP_NETHERITE.value(), SoundSource.PLAYERS, 0.8F, pitch);
	}

	// ---- arm grab ---------------------------------------------------------------------------------------------------------

	private static void grabOrHurl(ServerPlayer player) {
		if (com.jaymospowers.power.web.WebTendrils.machine(player) && gripping(player)) {
			// R and G's claws are busy
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.rig_octo.full").withStyle(ChatFormatting.GRAY));
			return;
		}
		Entity held = held(player);
		if (held != null) {
			// the grab is a toggle (Andy): pressed again, the arms set it down; right click throws it (wind)
			layDown(player, held);
			return;
		}
		if (player.isShiftKeyDown()) {
			rip(player);
			return;
		}
		Entity target = aimed(player, GRAB_RANGE, e -> com.jaymospowers.power.web.WebTendrils.grabbable(player, e)
			&& !(e instanceof LivingEntity l && l.getMaxHealth() > MOST_HEALTH));
		if (target == null) {
			RigMind.say(player, "octo_none", 1.0F);
			return;
		}
		if (!pay(player, GRAB_COST)) {
			return;
		}
		take(player, target);
		if (target instanceof ServerPlayer wearer && !backCarried(target) && com.jaymospowers.power.nanite.server.SuitSkin.grab(wearer)) {
			// (pick c3) the claws that tore the plate off carry its nanites: they pair
			RigOctoChip.pair(player, wearer);
		}
		if (backCarried(target)) {
			ON_BACK.add(player.getUUID());
			RigMind.say(player, "octo_back", 1.0F);
		}
		player.level().playSound(null, target.getX(), target.getY(), target.getZ(), SoundEvents.IRON_DOOR_CLOSE, SoundSource.PLAYERS, 1.0F, 1.4F);
	}

	/** Someone downed and person-sized, nobody else carrying them: slung on your back rather than held up ahead. */
	private static boolean backCarried(Entity target) {
		return target instanceof LivingEntity && com.jaymospowers.core.wounds.Downed.isDowned(target) && !com.jaymospowers.core.Carry.isCarried(target)
			&& target.getBbWidth() <= BACK_WIDEST && target.getBbHeight() <= BACK_TALLEST;
	}

	/** The grab again: the arms set down what they hold (someone on your back, behind you). */
	private static void layDown(ServerPlayer player, Entity held) {
		letGo(player, true);
		RigMoves.start(player, MOVE_GRAB);
		held.setDeltaMovement(0.0, -0.1, 0.0);
		held.needsSync = true;
		held.syncVelocity = true;
		held.resetFallDistance();
		player.level().playSound(null, held.getX(), held.getY(), held.getZ(), SoundEvents.ARMOR_EQUIP_LEATHER.value(), SoundSource.PLAYERS, 0.8F, 0.7F);
		servo(player, 0.8F);
	}

	private static void take(ServerPlayer player, Entity target) {
		player.setAttached(HELD, target.getId());
		HOLD_SINCE.put(player.getUUID(), player.level().getGameTime());
		RigMoves.start(player, MOVE_GRAB);
		servo(player, 1.2F);
	}

	/** Sneak + grab at a wall or the ground: a chunk torn loose, held like anything else. */
	private static void rip(ServerPlayer player) {
		ServerLevel level = player.level();
		Vec3 eye = player.getEyePosition();
		BlockHitResult hit = level.clip(new ClipContext(eye, eye.add(player.getLookAngle().scale(GRAB_RANGE)), ClipContext.Block.COLLIDER,
			ClipContext.Fluid.NONE, player));
		if (hit.getType() != HitResult.Type.BLOCK) {
			RigMind.say(player, "octo_none", 1.0F);
			return;
		}
		if (Rig.power(player) < RIP_COST && !player.isCreative()) {
			RigMind.empty(player);
			return;
		}
		BlockCluster chunk = BlockCluster.rip(level, hit, RIP_PIECES, RIP_HARDEST, player);
		if (chunk == null) {
			RigMind.say(player, "octo_none", 1.0F);
			return;
		}
		Rig.spend(player, RIP_COST);
		take(player, chunk);
		level.playSound(null, hit.getLocation().x, hit.getLocation().y, hit.getLocation().z, SoundEvents.STONE_BREAK, SoundSource.PLAYERS, 1.0F, 0.7F);
	}

	private static @Nullable Entity held(ServerPlayer player) {
		int id = heldId(player);
		if (id < 0) {
			return null;
		}
		Entity e = player.level().getEntity(id);
		return e != null && e.isAlive() ? e : null;
	}

	private static void hurl(ServerPlayer player, Entity held, Vec3 velocity) {
		letGo(player, false);
		RigMoves.start(player, MOVE_HURL);
		held.setDeltaMovement(velocity);
		held.needsSync = true;
		held.syncVelocity = true;
		if (held instanceof LivingEntity) {
			THROWN.add(new Thrown(held.getUUID(), player.getUUID(), player.level().getGameTime() + THROWN_TICKS));
		}
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PLAYER_ATTACK_KNOCKBACK, SoundSource.PLAYERS, 1.0F, 0.6F);
	}

	// ---- the throw: right click, a quick wind-up, a hard toss ----------------------------------------------------------------

	/** Whether the arms hold anything to throw: the Rig menu's grab, or R or G's claws. */
	private static boolean holdsAny(ServerPlayer player) {
		com.jaymospowers.power.web.WebTendrils.Grips grips = player.getAttached(com.jaymospowers.power.web.WebTendrils.GRIPS);
		return held(player) != null || grips != null && (grips.right() >= 0 || grips.left() >= 0);
	}

	/** Right click pressed or let go: the wind-up starts, and the toss goes once it's drawn back and right click is up. */
	static void wind(ServerPlayer player, boolean down) {
		UUID id = player.getUUID();
		long now = player.level().getGameTime();
		if (down) {
			if (WINDING.containsKey(id) || !wears(player) || !holdsAny(player)) {
				return;
			}
			WINDING.put(id, now);
			TOSS_READY.remove(id);
			RigMoves.start(player, MOVE_WIND);
			servo(player, 0.7F);
			player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PISTON_EXTEND, SoundSource.PLAYERS, 0.8F, 0.6F);
			return;
		}
		Long since = WINDING.get(id);
		if (since == null) {
			return;
		}
		if (now - since >= WIND_TICKS) {
			toss(player);
		} else {
			TOSS_READY.add(id);
		}
	}

	/** Every tick while winding: what's held lets go, or the toss goes once drawn back if right click was already let go. */
	private static void tickWind(ServerPlayer player, long now) {
		UUID id = player.getUUID();
		Long since = WINDING.get(id);
		if (since == null) {
			return;
		}
		if (!holdsAny(player)) {
			// nothing left to throw: the arms come back from the wind-up
			WINDING.remove(id);
			TOSS_READY.remove(id);
			RigMoves.Move move = RigMoves.get(player);
			if (move != null && move.kind() == MOVE_WIND) {
				player.removeAttached(RigMoves.MOVE);
			}
			return;
		}
		if (TOSS_READY.contains(id) && now - since >= WIND_TICKS) {
			toss(player);
		}
	}

	/** Everything in the arms flung the way you look, hard. */
	private static void toss(ServerPlayer player) {
		WINDING.remove(player.getUUID());
		TOSS_READY.remove(player.getUUID());
		Vec3 velocity = player.getLookAngle().scale(TOSS_SPEED).add(0.0, TOSS_LIFT, 0.0);
		com.jaymospowers.power.web.WebTendrils.Grips grips = player.getAttached(com.jaymospowers.power.web.WebTendrils.GRIPS);
		if (grips != null) {
			for (int hand = com.jaymospowers.power.web.WebNet.MAIN; hand <= com.jaymospowers.power.web.WebNet.OFF; hand++) {
				if (grips.get(hand) >= 0) {
					com.jaymospowers.power.web.WebTendrils.fling(player, hand, velocity);
				}
			}
		}
		Entity held = held(player);
		if (held != null) {
			hurl(player, held, velocity);
		}
		RigMoves.start(player, MOVE_HURL);
		com.jaymospowers.core.Shakes.send(player, 0.35F, player.position());
	}

	/**
	 * While winding, how far what the arms hold is drawn back and up from where it's held (null when not winding): back over
	 * the shoulder through {@link #WIND_TICKS}. For R and G's holds (WebTendrils) and the menu grab's.
	 */
	public static @Nullable Vec3 drawnBack(Player player, long now) {
		Long since = WINDING.get(player.getUUID());
		if (since == null) {
			return null;
		}
		float k = Mth.clamp((now - since) / (float) WIND_TICKS, 0.0F, 1.0F);
		k = 1.0F - (1.0F - k) * (1.0F - k);
		Vec3 flat = player.getLookAngle().horizontal();
		flat = flat.lengthSqr() < 1.0E-4 ? Vec3.ZERO : flat.normalize();
		double scale = player.getScale();
		return flat.scale(-WIND_BACK * k * scale).add(0.0, WIND_UP * k * scale, 0.0);
	}

	/** Lets go of what's held (it drops where it is). */
	private static void letGo(ServerPlayer player, boolean drop) {
		if (player.getAttached(HELD) != null) {
			player.removeAttached(HELD);
		}
		HOLD_SINCE.remove(player.getUUID());
		ON_BACK.remove(player.getUUID());
	}

	private static void tickHeld(ServerPlayer player, long now) {
		Entity held = held(player);
		Long since = HOLD_SINCE.get(player.getUUID());
		boolean back = ON_BACK.contains(player.getUUID());
		// on your back there's no limit, but they're let go the moment they come to
		if (held == null || held.level() != player.level() || held.distanceTo(player) > GRAB_RANGE * 2.0 || since == null
			|| (back ? !com.jaymospowers.core.wounds.Downed.isDowned(held) : now - since > HOLD_TICKS) || held instanceof Player p && p.isSpectator()) {
			letGo(player, true);
			return;
		}
		RigMoves.Move move = RigMoves.get(player);
		if (move == null || move.kind() != MOVE_GRAB && move.kind() != MOVE_HOLD && move.kind() != MOVE_WIND) {
			RigMoves.start(player, MOVE_HOLD);
		}
		if (now - since < 3) {
			// still reaching for it
			return;
		}
		Vec3 point;
		if (back) {
			// across your shoulders, behind you whichever way you turn
			double yaw = player.yBodyRot * Mth.DEG_TO_RAD, scale = player.getScale();
			point = player.position().add(Math.sin(yaw) * BACK_BEHIND * scale, BACK_UP * scale, -Math.cos(yaw) * BACK_BEHIND * scale);
		} else {
			point = player.getEyePosition().add(player.getLookAngle().scale(HOLD_FORWARD + held.getBbWidth() * 0.5)).subtract(0.0, HOLD_DROP, 0.0);
		}
		Vec3 drawn = drawnBack(player, now);
		if (drawn != null) {
			point = point.add(drawn);
		}
		Vec3 v = point.subtract(held.getBoundingBox().getCenter()).scale(back ? BACK_STEER : HOLD_STEER);
		if (v.length() > HOLD_MAX_SPEED) {
			v = v.normalize().scale(HOLD_MAX_SPEED);
		}
		held.setDeltaMovement(v);
		held.needsSync = true;
		held.syncVelocity = true;
		held.resetFallDistance();
		if (held instanceof Mob mob) {
			mob.getNavigation().stop();
		}
	}

	/** Hurled bodies: the first hard knock hurts by how fast they were going. */
	private static void tickThrown(MinecraftServer server) {
		for (Iterator<Thrown> it = THROWN.iterator(); it.hasNext(); ) {
			Thrown t = it.next();
			ServerPlayer thrower = server.getPlayerList().getPlayer(t.thrower());
			Entity e = thrower == null ? null : thrower.level().getEntity(t.entity());
			if (!(e instanceof LivingEntity body) || !body.isAlive() || thrower.level().getGameTime() >= t.until()) {
				it.remove();
				continue;
			}
			if (body.horizontalCollision || body.verticalCollision && body.getDeltaMovement().y <= 0.0 && thrower.level().getGameTime() + THROWN_TICKS - t.until() > 3) {
				it.remove();
				double speed = body.getDeltaMovement().length();
				ServerLevel level = thrower.level();
				body.hurtServer(level, level.damageSources().playerAttack(thrower), (float)Math.max(IMPACT_MIN, speed * IMPACT_PER_SPEED));
				level.playSound(null, body.getX(), body.getY(), body.getZ(), SoundEvents.PLAYER_BIG_FALL, SoundSource.PLAYERS, 1.0F, 0.8F);
			}
		}
	}

	// ---- skewer and hoist -------------------------------------------------------------------------------------------------

	private static void skewer(ServerPlayer player) {
		LivingEntity target = aimed(player, SKEWER_REACH, e -> e instanceof LivingEntity) instanceof LivingEntity l ? l : nearestInFront(player, SKEWER_NEAR);
		if (target == null) {
			// paid: the arms stab at nothing
			RigMoves.start(player, MOVE_SKEWER);
			RigMind.say(player, "octo_none", 1.0F);
			return;
		}
		ServerLevel level = player.level();
		RigMoves.start(player, MOVE_SKEWER);
		target.hurtServer(level, level.damageSources().playerAttack(player), STAB_DAMAGE * RigActives.levelDamage(player));
		MagicFx.stroke(level, player.getEyePosition().subtract(0.0, 0.4, 0.0), target.getBoundingBox().getCenter(), 0.12F, RigFinish.fx(player, FX));
		level.playSound(null, target.getX(), target.getY(), target.getZ(), SoundEvents.TRIDENT_HIT, SoundSource.PLAYERS, 1.2F, 0.8F);
		servo(player, 1.0F);
		HOISTS.put(player.getUUID(), new Hoist(target.getUUID()));
	}

	/** What the arms hold lifted over your head and slammed down ahead, the once (a Shift + held left click with someone in them). */
	static void hammer(ServerPlayer player, LivingEntity held) {
		RigMoves.start(player, MOVE_HAMMER);
		servo(player, 1.0F);
		HOISTS.put(player.getUUID(), new Hoist(held.getUUID()));
	}

	private static void tickHoist(ServerPlayer player, Hoist hoist) {
		ServerLevel level = player.level();
		Entity e = level.getEntity(hoist.target);
		int tick = hoist.tick++;
		if (!(e instanceof LivingEntity t) || !t.isAlive() || tick > LIFT_TICKS + 8) {
			HOISTS.remove(player.getUUID());
			return;
		}
		boolean heavy = heavy(t);
		if (tick < LIFT_TICKS && !heavy) {
			Vec3 flat = player.getLookAngle().multiply(1.0, 0.0, 1.0);
			flat = flat.lengthSqr() < 1.0E-4 ? Vec3.ZERO : flat.normalize();
			Vec3 anchor = player.position().add(flat.scale(2.4)).add(0.0, LIFT_HEIGHT, 0.0);
			Vec3 at = t.position().lerp(anchor, 0.35);
			t.teleportTo(at.x, at.y, at.z);
			t.setDeltaMovement(Vec3.ZERO);
			t.resetFallDistance();
			return;
		}
		if (tick == LIFT_TICKS && !heavy) {
			t.setDeltaMovement(0.0, -2.6, 0.0);
			t.syncVelocity = true;
			level.playSound(null, t.getX(), t.getY(), t.getZ(), SoundEvents.PISTON_CONTRACT, SoundSource.PLAYERS, 1.0F, 0.7F);
			return;
		}
		if (heavy || t.onGround() || tick >= LIFT_TICKS + 6) {
			HOISTS.remove(player.getUUID());
			float mul = RigActives.levelDamage(player);
			Vec3 at = t.position();
			t.hurtServer(level, level.damageSources().playerAttack(player), SLAM_DAMAGE * mul);
			com.jaymospowers.core.wounds.Tripped.lay(t, com.jaymospowers.core.wounds.Tripped.MIN_TICKS);
			for (LivingEntity o : around(player, at, SPLASH_REACH)) {
				if (o != t) {
					o.hurtServer(level, level.damageSources().playerAttack(player), SPLASH_DAMAGE * mul);
					launchAway(o, at, 0.9, 0.5);
				}
			}
			MagicFx.ring(level, at.add(0.0, 0.2, 0.0), (float)SPLASH_REACH, RigFinish.fx(player, FX));
			level.playSound(null, at.x, at.y, at.z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.PLAYERS, 0.7F, 0.8F);
		}
	}

	private static boolean heavy(LivingEntity e) {
		return e.getBbHeight() > 3.4F || e.getMaxHealth() >= 300.0F;
	}

	// ---- pinwheel ---------------------------------------------------------------------------------------------------------

	private static void pinwheel(ServerPlayer player) {
		SPINS.put(player.getUUID(), PINWHEEL_TICKS);
		RigMoves.start(player, MOVE_PINWHEEL);
		servo(player, 1.8F);
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.TRIDENT_RIPTIDE_1.value(), SoundSource.PLAYERS, 1.0F, 1.4F);
	}

	private static void tickSpin(ServerPlayer player, int left) {
		ServerLevel level = player.level();
		player.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 5, 1, true, false, false));
		for (Projectile p : level.getEntitiesOfClass(Projectile.class, player.getBoundingBox().inflate(SPIN_SHOT_REACH),
			p -> p.isAlive() && p.getOwner() != player)) {
			reflect(player, p);
		}
		if (left % SPIN_EVERY == 0) {
			float damage = SPIN_DAMAGE * RigActives.levelDamage(player);
			for (LivingEntity e : around(player, player.position(), SPIN_REACH)) {
				e.hurtServer(level, level.damageSources().playerAttack(player), damage);
				launchAway(e, player.position(), 0.5, 0.15);
			}
			level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 0.6F, 1.8F);
		}
		if (left <= 1) {
			SPINS.remove(player.getUUID());
		} else {
			SPINS.put(player.getUUID(), left - 1);
		}
	}

	/** A shot batted back the way it came: at whoever sent it, else straight away from you (the hex guard's too, {@link RigHex}). */
	static void reflect(ServerPlayer player, Projectile p) {
		Entity shooter = p.getOwner();
		Vec3 dir = shooter != null && shooter.isAlive() ? shooter.position().add(0.0, shooter.getBbHeight() * 0.6, 0.0).subtract(p.position())
			: p.position().subtract(player.position().add(0.0, 1.0, 0.0));
		dir = dir.lengthSqr() < 1.0E-4 ? player.getLookAngle() : dir.normalize();
		p.setDeltaMovement(dir.scale(Math.max(1.0, p.getDeltaMovement().length()) * 1.2));
		p.setOwner(player);
		p.needsSync = true;
		p.syncVelocity = true;
		player.level().playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.ANVIL_LAND, SoundSource.PLAYERS, 0.4F, 1.8F);
	}

	// ---- vault and dive ---------------------------------------------------------------------------------------------------

	private static void vaultOrDive(ServerPlayer player) {
		long now = player.level().getGameTime();
		Long window = VAULTED.get(player.getUUID());
		if (window != null && now <= window && !player.onGround()) {
			if (!pay(player, DIVE_COST)) {
				return;
			}
			VAULTED.remove(player.getUUID());
			DIVING.put(player.getUUID(), now + DIVE_TICKS);
			Vec3 look = player.getLookAngle();
			player.setDeltaMovement(look.x * 0.7, -DIVE_FALL, look.z * 0.7);
			player.syncVelocity = true;
			RigMoves.start(player, MOVE_DIVE);
			servo(player, 0.8F);
			return;
		}
		if (!pay(player, VAULT_COST)) {
			return;
		}
		Vec3 flat = player.getLookAngle().multiply(1.0, 0.0, 1.0);
		flat = flat.lengthSqr() < 1.0E-4 ? Vec3.ZERO : flat.normalize();
		player.setDeltaMovement(flat.x * VAULT_FORWARD, VAULT_UP, flat.z * VAULT_FORWARD);
		player.syncVelocity = true;
		player.resetFallDistance();
		VAULTED.put(player.getUUID(), now + VAULT_WINDOW);
		RigMoves.start(player, MOVE_VAULT);
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PISTON_EXTEND, SoundSource.PLAYERS, 1.2F, 0.7F);
	}

	private static void tickDive(ServerPlayer player, long until, long now) {
		player.resetFallDistance();
		boolean down = player.onGround() || !around(player, player.position(), 1.4).isEmpty();
		if (!down && now < until) {
			Vec3 v = player.getDeltaMovement();
			if (v.y > -1.6) {
				player.setDeltaMovement(v.x, -DIVE_FALL, v.z);
				player.syncVelocity = true;
			}
			return;
		}
		DIVING.remove(player.getUUID());
		ServerLevel level = player.level();
		Vec3 at = player.position();
		float damage = DIVE_DAMAGE * RigActives.levelDamage(player);
		for (LivingEntity e : around(player, at, DIVE_REACH)) {
			e.hurtServer(level, level.damageSources().playerAttack(player), damage);
			launchAway(e, at, 1.1, 0.7);
		}
		MagicFx.ring(level, at.add(0.0, 0.2, 0.0), (float)DIVE_REACH, RigFinish.fx(player, FX));
		MagicFx.blast(level, at.add(0.0, 0.5, 0.0), 1.2F, RigFinish.fx(player, FX));
		level.playSound(null, at.x, at.y, at.z, SoundEvents.MACE_SMASH_GROUND_HEAVY, SoundSource.PLAYERS, 1.0F, 1.0F);
	}

	// ---- anchor -----------------------------------------------------------------------------------------------------------

	private static void anchor(ServerPlayer player) {
		ServerLevel level = player.level();
		Vec3 eye = player.getEyePosition(), end = eye.add(player.getLookAngle().scale(ANCHOR_RANGE));
		BlockHitResult block = level.clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
		if (block.getType() != HitResult.Type.MISS) {
			end = block.getLocation();
		}
		EntityHitResult hit = ProjectileUtil.getEntityHitResult(player, eye, end, player.getBoundingBox().expandTowards(end.subtract(eye)).inflate(1.0),
			e -> e instanceof LivingEntity && e.isAlive() && e != player, eye.distanceToSqr(end));
		RigMoves.start(player, MOVE_ANCHOR);
		Vec3 from = eye.subtract(0.0, 0.5, 0.0);
		if (hit != null && hit.getEntity() instanceof LivingEntity caught && !heavy(caught)) {
			Vec3 pull = eye.subtract(caught.position()).normalize().scale(ANCHOR_PULL);
			caught.setDeltaMovement(pull.x, Math.max(0.3, pull.y), pull.z);
			caught.syncVelocity = true;
			MagicFx.beam(level, from, caught.getBoundingBox().getCenter(), 0.05F, RigFinish.fx(player, FX), 8);
		} else if (block.getType() != HitResult.Type.MISS) {
			Vec3 pull = block.getLocation().subtract(player.position()).normalize().scale(ANCHOR_PULL);
			player.setDeltaMovement(pull.x, Math.max(0.35, pull.y + 0.2), pull.z);
			player.syncVelocity = true;
			player.resetFallDistance();
			MagicFx.beam(level, from, block.getLocation(), 0.05F, RigFinish.fx(player, FX), 8);
		} else {
			MagicFx.beam(level, from, end, 0.05F, RigFinish.fx(player, FX), 4);
		}
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.CHAIN_PLACE, SoundSource.PLAYERS, 1.0F, 0.7F);
		servo(player, 1.1F);
	}

	// ---- the flurry -------------------------------------------------------------------------------------------------------

	/** After a full-strength blow with the arms out: the next arm in the chain follows it (lance, crescent, clamp, launch). */
	static void flurry(ServerPlayer player, LivingEntity target) {
		if (!out(player) || !target.isAlive() || player.isSpectator() || held(player) != null || gripping(player) || RigOctoArms.working(player) == 0) {
			return;
		}
		if (!Rig.spend(player, FLURRY_COST)) {
			return;
		}
		long now = player.level().getGameTime();
		Chain chain = CHAINS.computeIfAbsent(player.getUUID(), k -> new Chain());
		int step = now - chain.last <= FLURRY_GAP ? chain.step : 0;
		chain.step = (step + 1) % 4;
		chain.last = step == 3 ? 0L : now;
		ServerLevel level = player.level();
		float mul = RigActives.levelDamage(player);
		Vec3 hitAt = target.getBoundingBox().getCenter();
		switch (step) {
			case 0 -> {
				// the lance: straight through, and anything just behind it
				RigMoves.start(player, MOVE_LANCE);
				strike(player, target, LANCE_DAMAGE * mul);
				for (LivingEntity e : inArc(player, RigOctoWield.reach(player, FLURRY_REACH), 0.8)) {
					if (e != target) {
						strike(player, e, LANCE_DAMAGE * mul);
					}
				}
				level.playSound(null, hitAt.x, hitAt.y, hitAt.z, SoundEvents.TRIDENT_HIT, SoundSource.PLAYERS, 0.9F, 1.4F);
			}
			case 1 -> {
				// the crescent: a wide sweep that throws them back
				RigMoves.start(player, MOVE_CRESCENT);
				for (LivingEntity e : inArc(player, RigOctoWield.reach(player, FLURRY_REACH), -0.2)) {
					strike(player, e, CRESCENT_DAMAGE * mul);
					launchAway(e, player.position(), 0.6, 0.2);
				}
				level.playSound(null, hitAt.x, hitAt.y, hitAt.z, SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 1.0F, 1.3F);
			}
			case 2 -> {
				// the clamp: two arms close on it and hold it where it stands
				RigMoves.start(player, MOVE_CLAMP);
				strike(player, target, CLAMP_DAMAGE * mul);
				target.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, CLAMP_TICKS, 9, false, false, true), player);
				level.playSound(null, hitAt.x, hitAt.y, hitAt.z, SoundEvents.IRON_DOOR_CLOSE, SoundSource.PLAYERS, 0.8F, 1.6F);
			}
			default -> {
				// the launch: up it goes, and those round it are thrown off
				RigMoves.start(player, MOVE_LAUNCH);
				strike(player, target, LAUNCH_DAMAGE * mul);
				if (!heavy(target)) {
					target.setDeltaMovement(target.getDeltaMovement().multiply(0.3, 0.0, 0.3).add(0.0, 1.1, 0.0));
					target.syncVelocity = true;
				}
				for (LivingEntity e : around(player, target.position(), 3.0)) {
					if (e != target) {
						strike(player, e, LAUNCH_DAMAGE * 0.6F * mul);
						launchAway(e, target.position(), 0.8, 0.5);
					}
				}
				MagicFx.ring(level, target.position().add(0.0, 0.2, 0.0), 2.5F, RigFinish.fx(player, FX));
				level.playSound(null, hitAt.x, hitAt.y, hitAt.z, SoundEvents.PISTON_EXTEND, SoundSource.PLAYERS, 1.0F, 1.1F);
			}
		}
	}

	/** An arm's blow: with the hold's weapon if there is one ({@link RigOctoWield#strike}), else the bare claw. */
	private static void strike(ServerPlayer player, LivingEntity e, float damage) {
		RigOctoWield.strike(player, e, damage);
	}

	// ---- jab, cross, blast -------------------------------------------------------------------------------------------------

	private static void combo(ServerPlayer player) {
		long now = player.level().getGameTime();
		Long ready = COMBO_READY.get(player.getUUID());
		if (ready != null && now < ready || held(player) != null) {
			return;
		}
		if (!pay(player, COMBO_COST)) {
			return;
		}
		COMBO_READY.put(player.getUUID(), now + BLAST_AT + BLAST_TICKS + COMBO_COOLDOWN);
		punch(player, MOVE_JAB, JAB_DAMAGE, JAB_KNOCK, 1.5F);
		RigActives.later(player, CROSS_AT, () -> {
			if (out(player)) {
				punch(player, MOVE_CROSS, CROSS_DAMAGE, CROSS_KNOCK, 1.1F);
			}
		});
		RigActives.later(player, BLAST_AT, () -> {
			if (out(player)) {
				RigMoves.start(player, MOVE_BLAST);
				player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BEACON_ACTIVATE, SoundSource.PLAYERS, 0.7F, 1.8F);
				RigActives.later(player, BLAST_FIRE, () -> {
					if (out(player)) {
						blast(player);
					}
				});
			}
		});
	}

	/** One telescoping punch down the look: the arm sets off now and lands a moment later ({@link #land}). */
	private static void punch(ServerPlayer player, int move, float damage, double knock, float pitch) {
		RigMoves.start(player, move);
		ServerLevel level = player.level();
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PISTON_EXTEND, SoundSource.PLAYERS, 0.9F, pitch);
		// the blow lands when the claw gets there, not as it sets off
		RigActives.later(player, PUNCH_LAND, () -> {
			if (out(player)) {
				land(player, damage, knock, pitch);
			}
		});
	}

	/** A punch's claw arriving: the first thing in reach takes the blow. */
	private static void land(ServerPlayer player, float damage, double knock, float pitch) {
		ServerLevel level = player.level();
		Entity aimed = aimed(player, COMBO_REACH, e -> e instanceof LivingEntity);
		LivingEntity target = aimed instanceof LivingEntity l ? l : nearestInFront(player, COMBO_REACH * 0.5);
		if (target == null) {
			return;
		}
		float blow = damage * RigActives.levelDamage(player);
		strike(player, target, blow);
		Vec3 look = player.getLookAngle();
		if (!heavy(target)) {
			target.knockback(knock, -look.x, -look.z, level.damageSources().playerAttack(player), blow);
			target.syncVelocity = true;
		}
		Vec3 at = target.getBoundingBox().getCenter();
		level.playSound(null, at.x, at.y, at.z, SoundEvents.PLAYER_ATTACK_STRONG, SoundSource.PLAYERS, 1.0F, pitch * 0.7F);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.ANVIL_LAND, SoundSource.PLAYERS, 0.35F, 1.6F);
	}

	/** The four claws on one point: a focused blast down the look. */
	private static void blast(ServerPlayer player) {
		ServerLevel level = player.level();
		Vec3 eye = player.getEyePosition(), look = player.getLookAngle();
		Vec3 end = eye.add(look.scale(BLAST_RANGE));
		BlockHitResult block = level.clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
		if (block.getType() != HitResult.Type.MISS) {
			end = block.getLocation();
		}
		EntityHitResult hit = ProjectileUtil.getEntityHitResult(player, eye, end, player.getBoundingBox().expandTowards(end.subtract(eye)).inflate(1.0),
			e -> e instanceof LivingEntity && e.isAlive() && !e.isSpectator() && e != player, eye.distanceToSqr(end));
		if (hit != null) {
			end = hit.getLocation();
		}
		// from where the claws meet, a little ahead of the chest
		Vec3 from = eye.add(look.scale(1.6)).subtract(0.0, 0.3, 0.0);
		MagicFx.beam(level, from, end, 0.14F, RigFinish.fx(player, FX), 6);
		MagicFx.blast(level, end, 0.9F, RigFinish.fx(player, FX));
		MagicFx.ring(level, from, 0.8F, RigFinish.fx(player, FX));
		com.jaymospowers.core.Shakes.send(player, BLAST_SHAKE, end);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BEACON_POWER_SELECT, SoundSource.PLAYERS, 1.0F, 1.2F);
		level.playSound(null, end.x, end.y, end.z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.PLAYERS, 0.5F, 1.6F);
		if (hit != null && hit.getEntity() instanceof LivingEntity target) {
			float blow = BLAST_DAMAGE * RigActives.levelDamage(player);
			strike(player, target, blow);
			if (!heavy(target)) {
				target.knockback(BLAST_KNOCK, -look.x, -look.z, level.damageSources().playerAttack(player), blow);
				target.syncVelocity = true;
			}
		}
	}

	// ---- the watch --------------------------------------------------------------------------------------------------------

	private static void tickWatch(ServerPlayer player, long now) {
		if (RigOctoArms.working(player) < 2) {
			// (pick f4) not enough arms left whole to fight on their own
			setBits(player, bits(player) & ~WATCHING);
			return;
		}
		if (!player.isCreative() && Rig.power(player) < WATCH_LOW) {
			setBits(player, bits(player) & ~WATCHING);
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.rig_octo.watch_low").withStyle(ChatFormatting.GRAY));
			return;
		}
		ServerLevel level = player.level();
		for (Projectile p : level.getEntitiesOfClass(Projectile.class, player.getBoundingBox().inflate(WATCH_SHOT_REACH),
			p -> p.isAlive() && p.getOwner() != player && p.getDeltaMovement().dot(player.getBoundingBox().getCenter().subtract(p.position())) > 0.0)) {
			if (!Rig.spend(player, WATCH_COST)) {
				return;
			}
			reflect(player, p);
		}
		if (now % WATCH_EVERY != 0) {
			return;
		}
		LivingEntity foe = null;
		double reach = RigOctoWield.reach(player, WATCH_REACH);
		double best = reach * reach;
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(reach),
			e -> e instanceof Enemy && e.isAlive() && !e.isSpectator() && player.hasLineOfSight(e))) {
			double d = e.distanceToSqr(player);
			if (d < best) {
				best = d;
				foe = e;
			}
		}
		if (foe == null || !Rig.spend(player, WATCH_COST)) {
			return;
		}
		RigMoves.start(player, MOVE_WATCH);
		strike(player, foe, WATCH_DAMAGE * RigActives.levelDamage(player));
		level.playSound(null, foe.getX(), foe.getY(), foe.getZ(), SoundEvents.TRIDENT_HIT, SoundSource.PLAYERS, 0.7F, 1.5F + player.getRandom().nextFloat() * 0.2F);
	}

	// ---- shared -----------------------------------------------------------------------------------------------------------

	private static @Nullable Entity aimed(ServerPlayer player, double reach, java.util.function.Predicate<Entity> which) {
		Vec3 eye = player.getEyePosition(), end = eye.add(player.getLookAngle().scale(reach));
		BlockHitResult wall = player.level().clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
		if (wall.getType() != HitResult.Type.MISS) {
			end = wall.getLocation();
		}
		EntityHitResult hit = ProjectileUtil.getEntityHitResult(player, eye, end, player.getBoundingBox().expandTowards(end.subtract(eye)).inflate(1.0),
			e -> e != player && e.isAlive() && !e.isSpectator() && which.test(e), eye.distanceToSqr(end));
		return hit != null ? hit.getEntity() : null;
	}

	private static @Nullable LivingEntity nearestInFront(ServerPlayer player, double reach) {
		LivingEntity best = null;
		double bestD = Double.MAX_VALUE;
		for (LivingEntity e : inArc(player, reach, 0.4)) {
			double d = e.distanceToSqr(player);
			if (d < bestD) {
				bestD = d;
				best = e;
			}
		}
		return best;
	}

	/** Living things within {@code reach} of {@code player} whose direction from them is within the arc ({@code dot} of the flat look). */
	private static List<LivingEntity> inArc(ServerPlayer player, double reach, double dot) {
		Vec3 look = player.getLookAngle().multiply(1.0, 0.0, 1.0);
		Vec3 flat = look.lengthSqr() < 1.0E-4 ? new Vec3(0.0, 0.0, 1.0) : look.normalize();
		List<LivingEntity> out = new ArrayList<>();
		for (LivingEntity e : around(player, player.position(), reach)) {
			Vec3 to = e.position().subtract(player.position()).multiply(1.0, 0.0, 1.0);
			if (to.lengthSqr() < 1.0E-4 || to.normalize().dot(flat) >= dot) {
				out.add(e);
			}
		}
		return out;
	}

	private static List<LivingEntity> around(ServerPlayer player, Vec3 at, double reach) {
		return player.level().getEntitiesOfClass(LivingEntity.class, new AABB(at, at).inflate(reach),
			e -> e != player && e.isAlive() && !e.isSpectator() && e.position().distanceToSqr(at) <= reach * reach
				&& !(e instanceof Player p && (p.isCreative() || p.isSpectator())));
	}

	private static void launchAway(LivingEntity e, Vec3 from, double push, double lift) {
		Vec3 out = e.position().subtract(from).multiply(1.0, 0.0, 1.0);
		out = out.lengthSqr() < 1.0E-4 ? Vec3.ZERO : out.normalize();
		e.setDeltaMovement(e.getDeltaMovement().add(out.x * push, lift, out.z * push));
		e.syncVelocity = true;
	}

	/** Every tick, for every player: the arms' moves under way, the hold, the watch, the wall grip. */
	static void tick(ServerPlayer player) {
		UUID id = player.getUUID();
		// the work arms' digging and the spine's furnace (RigOctoWork), a steam harness's as well
		SteamHarness.tick(player);
		RigOctoWork.tick(player);
		RigOctoWork.tickWorn(player);
		if (!wears(player) || !player.isAlive() || player.isSpectator()) {
			if (player.getAttached(STATE) != null && !wears(player)) {
				// the Core came off: the arms went with it
				player.removeAttached(STATE);
			}
			if (player.getAttached(HELD) != null) {
				letGo(player, true);
			}
			if (gripping(player)) {
				// what R and G's claws held drops (the tendrils' tick lets go once the arms are gone)
				com.jaymospowers.power.web.WebTendrils.tickArms(player);
			}
			HOISTS.remove(id);
			SPINS.remove(id);
			COMBO_READY.remove(id);
			DIVING.remove(id);
			return;
		}
		long now = player.level().getGameTime();
		// the cables (RigOctoCable)
		RigOctoCable.tick(player, now);
		if (player.getAttached(HELD) != null) {
			tickHeld(player, now);
		}
		tickWind(player, now);
		if (out(player) || gripping(player)) {
			// R and G's holds, tears, throws and combos (the tendrils' own; once a tick, however many ask)
			com.jaymospowers.power.web.WebTendrils.tickArms(player);
		}
		Hoist hoist = HOISTS.get(id);
		if (hoist != null) {
			tickHoist(player, hoist);
		}
		Integer spin = SPINS.get(id);
		if (spin != null) {
			tickSpin(player, spin);
		}
		Long dive = DIVING.get(id);
		if (dive != null) {
			tickDive(player, dive, now);
		}
		if (watching(player)) {
			tickWatch(player, now);
		}
		if (clinging(player) || carried(player)) {
			// the arms have the wall, or hold you up: no fall to take
			player.resetFallDistance();
		}
		tickSlip(player, now);
	}

	/**
	 * The arm walk's drain while it holds you off the ground; out of charge, the arms let go one at a time
	 * ({@link #SLIP_EVERY}), and with the last you're down. Back on the ground, or with charge again, they all grip.
	 */
	private static void tickSlip(ServerPlayer player, long now) {
		int slip = slipped(player);
		if (!carried(player) || player.isCreative()) {
			if (slip > 0) {
				setSlip(player, 0);
			}
			return;
		}
		if (slip == 0) {
			if (now % WALK_DRAIN_EVERY == 0 && !Rig.spend(player, WALK_COST)) {
				// out of charge: the first arm's grip goes
				setSlip(player, 1);
				slipFx(player, 1);
				RigMind.empty(player);
			}
			return;
		}
		if (now % SLIP_EVERY != 0) {
			return;
		}
		if (Rig.spend(player, WALK_COST)) {
			// charge again: they all take hold
			setSlip(player, 0);
			servo(player, 1.2F);
			return;
		}
		if (slip + 1 >= 4) {
			// the last one lets go: you're down
			setBits(player, bits(player) & ~(WALKING | SLIP_MASK));
			slipFx(player, 4);
			return;
		}
		setSlip(player, slip + 1);
		slipFx(player, slip + 1);
	}

	private static void setSlip(ServerPlayer player, int slip) {
		setBits(player, bits(player) & ~SLIP_MASK | slip << SLIP_SHIFT);
	}

	/** An arm loses its grip: a hiss of spent pistons and a scrape, lower each time. */
	private static void slipFx(ServerPlayer player, int slip) {
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PISTON_CONTRACT, SoundSource.PLAYERS, 0.7F,
			1.0F - slip * 0.12F);
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.CHAIN_BREAK, SoundSource.PLAYERS, 0.5F,
			0.8F + slip * 0.1F);
	}

	/** Every tick, once: hurled bodies. */
	static void serverTick(MinecraftServer server) {
		if (!THROWN.isEmpty()) {
			tickThrown(server);
		}
	}
}

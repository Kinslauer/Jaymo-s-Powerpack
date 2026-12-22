package com.jaymospowers.combat;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.armory.HammerSlam;
import com.jaymospowers.armory.KnifeGuard;
import com.jaymospowers.armory.PatronWeaponItem;
import com.jaymospowers.core.LockOn;
import com.jaymospowers.power.darktide.DarktidePower;
import com.jaymospowers.power.darktide.DarktideStatus;
import com.jaymospowers.power.darktide.DarktideWeapons;
import com.jaymospowers.power.wind.SorasDagger;
import com.jaymospowers.core.wounds.Downed;
import com.jaymospowers.stamina.Feathers;
import com.jaymospowers.tinkering.TinkerTool;
import com.jaymospowers.tinkering.TinkerToolItem;
import com.jaymospowers.tinkering.ToolType;
import com.jaymospowers.tinkering.Trait;
import io.netty.buffer.ByteBuf;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.EventFactory;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.fabricmc.fabric.api.item.v1.DefaultItemComponentEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.core.Holder;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.npc.Npc;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.BlocksAttacks;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * (0.17.67) The guard and the parry, for everyone. Andy: "I want parries to be more possible than the system we have, and
 * make combat more dynamic now that we have lockons". Our own after Mallard Guard's idea (zeli-024, All Rights Reserved,
 * NeoForge 1.21.1 only: nothing of it is copied): one button, and how long the guard has been up decides what a blow
 * meets. See {@code docs/guard.md}.
 * <ul>
 * <li>Every melee weapon and tool that does nothing on right click (swords, axes, maces, pickaxes, other mods' blades)
 * now raises a guard on it: vanilla's own blocking ({@link #WEAPON_GUARD}), so the arm comes up for everyone and axes
 * knock it aside as they do a shield. It takes {@link #GUARD_SHARE} of a blow from the front and costs feathers
 * ({@link #BLOCK_COST_PER_DAMAGE}); with none left the guard breaks ({@link #BREAK_SECONDS}, a short stagger).</li>
 * <li>Shields (and anything else that blocks) keep their full block and gain the same parry.</li>
 * <li>The first {@link #PERFECT_TICKS} of a raise are the perfect parry: nothing taken, the attacker thrown back and
 * stunned {@link #PERFECT_STUN}, a player's weapon knocked out of rhythm, feathers back, and your next blow on them
 * within {@link #PERFECT_RIPOSTE_TICKS} is a riposte ({@link #PERFECT_RIPOSTE}x). Arrows too.</li>
 * <li>Up to {@link #PARRY_TICKS} it's a parry: nothing taken, a smaller shove and stun, a lighter riposte.</li>
 * <li>(Andy's KingdomCome picks d1-d3) the windows are the same for everyone ({@link #PERFECT_TICKS}), a shield's longer
 * ({@link #SHIELD_PERFECT_BONUS}), with no lock-on bonus, and the guard must face the blow's side to parry it at all
 * ({@link #facesBlow}). Since Andy's pick p1 (2026-12-22) that's by closeness ({@link #apart}): the guard on the blow's
 * line has the whole perfect window, on the line beside it a shorter one ({@link #BESIDE_SHARE}), on the opposite line
 * none, and it only blocks.</li>
 * <li>A heavy blow (a fighter's, warned of by a red glint as it winds up: see Kingdoms' MobCombat) is parried only on a
 * raise timed tight to it ({@link #RED_PARRY_TICKS}, a perfect parry); any later and the guard only blocks it.</li>
 * <li>A yellow blow ({@link #UNBLOCKABLE_TAG}: a zombie's lunge, a spider's pounce) can't be blocked, only parried (the
 * windows above) or dodged: a raised guard is knocked aside and the hit lands.</li>
 * <li>Mashing doesn't work: a raise within {@link #EAGER_TICKS} of the last one, when that one parried nothing, is only
 * a block. A parry clears it, so a combo can be parried blow by blow.</li>
 * </ul>
 * (0.17.98) Balkon's warhammer carries it too, raised while its smash cools down ({@link HammerSlam}).
 * (0.17.169) And Sora's Dagger, every stage, raised while its Flurry cools down ({@link SorasDagger#use}).
 * (0.18.64) And Balkon's knife, on a plain right click; sneak + right click still throws it ({@link KnifeGuard}).
 * The powers' own guards (Darktide's, a Z Fighter's bare hands) stay theirs: the weapon guard stands aside for them.
 * <p>
 * (0.18.24) Power guards keep their own parry windows. Andy later ruled out the timing bar: no timing state is published.
 * Every parry, any kind, fires {@link #PARRIED}.
 * <p>
 * (0.20.76) Andy: "parry doesnt seem possible with weapons anymore". Two holes, both closed:
 * <ul>
 * <li>Right click on a foe in reach talked to it instead: orcs, guards and bandits are MCA villagers now, and MCA opens
 * its chat on right click before the item gets its turn. With a guarding weapon in hand, right click on a foe (a
 * monster, a mob that's swinging at you, the one you're locked onto) raises the guard ({@link #guardsAgainst},
 * {@code GuardOverTalkMixin}); sneak to talk to them anyway. Only the mob's own answer (MCA's chat, a trade) stands
 * aside: everyone's right-click-on-someone handlers (executions, reviving, paying off) still come first.</li>
 * <li>Weapons forged at the Tool Station never had the guard (their item has its own right click, for the dual-wield
 * dagger and thrown blades). Their melee kinds get it now ({@link #guardable}, {@code ToolStats}); a dual-wield dagger
 * in the off hand still swings on right click.</li>
 * </ul>
 */
public final class Guard {
	/**
	 * (defence disciplines) A blow in the first this-many ticks of a raise is a perfect parry; up to the second, a parry; by
	 * Keen Timing's rank ({@link PassiveBlocks#keenTiming}). Andy's KingdomCome: Combat - Continue picks d1/d2 (2026-12-18):
	 * "Theirs as the base for everyone" (0.4 s perfect, then 0.5 s parry), "Rank adds up to 0.1 s on top, a shield adds
	 * 0.4 s ({@link #SHIELD_PERFECT_BONUS}), and the lock-on bonus goes". A tap of the guard key opens them as a hold does
	 * ({@code GuardKeyClient#TAP_TICKS}); held on past them, the guard blocks plainly.
	 */
	public static final int[] PERFECT_TICKS = {8, 9, 9, 10}, PARRY_TICKS = {18, 19, 19, 20};
	/** A shield's perfect window (and the parry window after it) this much longer (ticks; Andy's pick d2). */
	public static final int SHIELD_PERFECT_BONUS = 8;
	/**
	 * Andy (2026-12-12): "can you make red attacks parryable with percise timing?" A red blow ({@link #UNPARRYABLE_TAG})
	 * is parried only when it lands within this many ticks of the raise, by Keen Timing's rank: no more than the perfect
	 * window, tighter for the trained, and no lock-on bonus. Caught there it's a perfect parry; any later the guard only
	 * blocks it, as before. Gunshots are never parried or blocked ({@link #shot(DamageSource)}).
	 */
	public static final int[] RED_PARRY_TICKS = {2, 2, 3, 4};
	/** A raise this soon after the last one's start, when that one parried nothing, has no parry window. */
	public static final int EAGER_TICKS = 15;
	/** Fallback share of a frontal blow a weapon guard takes; each weapon's own share comes from {@link #guardShare}. */
	public static final float GUARD_SHARE = 0.6F, GUARD_ANGLE = 90.0F;
	/** Feathers (halves) a blocked blow costs per point of damage, at least {@link #BLOCK_COST_MIN}; shields cost none. */
	public static final float BLOCK_COST_PER_DAMAGE = 0.6F;
	/** (defence disciplines) With Iron Guard (a Strength skill), this instead. */
	public static final float IRON_GUARD_COST = 0.4F;
	public static final int BLOCK_COST_MIN = 1;
	/** A broken guard: how long the weapon can't guard (seconds), and how long you reel (ticks). */
	public static final float BREAK_SECONDS = 2.0F;
	public static final int BREAK_STAGGER = 15;
	/** Parries only meet what comes from this far round your front (degrees each side). */
	public static final double PARRY_ANGLE = 75.0;
	public static final int SHIELD_REPEL_TICKS = 20;
	/** Perfect parry: attacker's stun (ticks), shove, a player attacker's weapon cooldown (ticks), feathers back, riposte. */
	public static final int PERFECT_STUN = 30, PERFECT_DISARM_TICKS = 20, PERFECT_REFUND = 4, PERFECT_RIPOSTE_TICKS = 40;
	public static final double PERFECT_SHOVE = 0.8;
	public static final float PERFECT_RIPOSTE = 1.5F;
	/** Parry: the same, lighter. */
	public static final int PARRY_STUN = 12, PARRY_RIPOSTE_TICKS = 25;
	/** A perfect parry: feathers' units the parried player loses (3 feathers; Andy's KingdomCome pick d4). */
	public static final int PERFECT_DRAIN = 3 * Feathers.SCALE;
	/** (defence disciplines) A plain parry's feathers back. */
	public static final int PARRY_REFUND = 2;
	/** Feathers (halves) a shield block on its stance's line gives back ({@link #shieldMatched}). */
	public static final int SHIELD_MATCH_REFUND = 2;
	public static final double PARRY_SHOVE = 0.45;
	public static final float PARRY_RIPOSTE = 1.25F;
	/**
	 * A riposte lands by the weapon in hand (Hackers 'n Slashers' idea, ours): a great weapon staggers and slows ({@code RIPOSTE_STAGGER},
	 * {@code RIPOSTE_SLOW} ticks), a one-handed blade cuts deeper (a bleed), a knife lands a second hit {@code KNIFE_ECHO_TICKS} later for
	 * {@code KNIFE_ECHO_SHARE} of the blow, a polearm shoves {@code POLE_SHOVE} back.
	 */
	public static final int RIPOSTE_STAGGER = 24, RIPOSTE_SLOW = 40, KNIFE_ECHO_TICKS = 4;
	public static final float KNIFE_ECHO_SHARE = 0.6F;
	public static final double POLE_SHOVE = 0.9;
	/**
	 * (0.17.67) An attacker carrying this tag while its blow lands is a red blow (Kingdoms puts it on a fighter's heavy
	 * blows, the ones its red glint warns of): blocked or dodged, or parried only inside {@link #RED_PARRY_TICKS}.
	 */
	public static final String UNPARRYABLE_TAG = "jaymospowers.unparryable";
	/**
	 * Andy (2026-11-26): "you should dodge or parry, but you cant block. so now there will be three teirs of attack, white,
	 * yellow and red". An attacker carrying this tag while its blow lands can't be blocked: a raised guard or shield is
	 * knocked aside ({@link #knockAside}) and the hit lands, unless it lands inside the parry window, which parries it as
	 * ever (a perfect parry throws the attacker down). Rolling or stepping out of the way dodges it. Yellow glint
	 * ({@link AttackTells#YELLOW_TELL_COLOR}); {@link #unblockable(LivingEntity, java.util.function.BooleanSupplier)} puts
	 * it on for one blow.
	 */
	public static final String UNBLOCKABLE_TAG = "jaymospowers.unblockable";
	/** How long (seconds) a raised guard or shield stays knocked aside after an unblockable blow lands on it. */
	public static final float KNOCK_ASIDE_SECONDS = 1.5F;
	/**
	 * Andy (2026-12-08, after Deepwoken's parry): for this many ticks after any parry, every melee blow and arrow that
	 * reaches you is parried for you, from any side and with your guard up or down (a plain parry, never a perfect one;
	 * red blows and gun shots still land). A parry made this way doesn't open the window again, so it can't run on forever.
	 */
	public static final int AUTO_PARRY_TICKS = 6;
	/**
	 * Andy (2026-12-08, after Deepwoken's posture damage): what a blocked blow costs goes by how heavy the weapon swung
	 * at you is ({@link #blowWeight}), times this much more when it's swung two-handed ({@link Grip#twoHanded}).
	 */
	public static final float TWO_HANDED_WEIGHT = 1.1F;

	/** (0.18.24) What a blow on a raised guard meets. */
	public enum Timing {
		/** Too late, too eager, or a blow that can't be parried: the guard only blocks. */
		BLOCK,
		PARRY,
		PERFECT;

		public boolean parried() {
			return this != BLOCK;
		}
	}

	/**
	 * (0.18.24) Fired on the server for every parry, whatever parried it (a weapon, a shield, a Z Fighter's arms, Darktide's
	 * guard or Gedan): for drills and quests that count parries. {@code attacker} is null for an arrow.
	 */
	@FunctionalInterface
	public interface Parry {
		void parried(ServerPlayer player, @Nullable LivingEntity attacker, boolean perfect);
	}

	public static final Event<Parry> PARRIED = EventFactory.createArrayBacked(Parry.class, listeners -> (player, attacker, perfect) -> {
		for (Parry listener : listeners) {
			listener.parried(player, attacker, perfect);
		}
	});

	/**
	 * (0.18.24) The guard's raise, for the owner's timing bar: when it went up and whether it was too eager to parry; for a
	 * power's own guard, its single parry {@code window} (ticks from the raise; 0 for a weapon or shield, which use this
	 * class's windows) and when its parry is ready again after the last one ({@code readyAt}, game time).
	 */
	public record Shown(long start, boolean eager, int window, long readyAt, int keen) {
		public static final StreamCodec<ByteBuf, Shown> CODEC = StreamCodec.composite(
			ByteBufCodecs.VAR_LONG, Shown::start,
			ByteBufCodecs.BOOL, Shown::eager,
			ByteBufCodecs.VAR_INT, Shown::window,
			ByteBufCodecs.VAR_LONG, Shown::readyAt,
			ByteBufCodecs.VAR_INT, Shown::keen,
			Shown::new);
	}

	/** Legacy timing payload retained for client compatibility; never published: Andy ruled out the parry timing bar. */
	public static final AttachmentType<Shown> SHOWN = AttachmentRegistry.create(JaymosPowers.id("guard_shown"),
		builder -> builder.syncWith(Shown.CODEC, AttachmentSyncPredicate.targetOnly()));

	/** Server → the one who parried: draw the cue ({@code perfect}: the bright one). */
	public record Parried(boolean perfect) implements CustomPacketPayload {
		public static final Type<Parried> TYPE = new Type<>(JaymosPowers.id("parried"));
		public static final StreamCodec<ByteBuf, Parried> CODEC = ByteBufCodecs.BOOL.map(Parried::new, Parried::perfect);

		@Override
		public Type<Parried> type() {
			return TYPE;
		}
	}

	/** One player's raises: when the current one started, whether it's up, whether it parried, whether it was too eager. */
	private static final class Raise {
		long start = Long.MIN_VALUE / 2;
		boolean up, parried, eager;
		/** A raise starting up to this game time is rushed ({@link #rush}): it blocks, but has no parry window. */
		long rushedUntil = Long.MIN_VALUE / 2;
	}

	/** A riposte owed: on whom, until when, how much harder. */
	private record Riposte(UUID target, long until, float factor) {
	}

	/** A knife's second hit owed: by whom, on whom, when, how hard. */
	private record Echo(UUID attacker, UUID victim, long at, float damage) {
	}

	private static final List<Echo> ECHOES = new java.util.ArrayList<>();
	private static final Map<UUID, Raise> RAISES = new HashMap<>();
	private static final Map<UUID, Riposte> RIPOSTES = new HashMap<>();

	private static final int DODGE_COUNTER_TICKS = 12;
	private static final float DODGE_COUNTER_FACTOR = 1.15F;

	/** One melee counter against the attacker. A dodge cannot displace a stronger parry reward. */
	public static void dodgeCounter(ServerPlayer player, LivingEntity foe) {
		long now = player.level().getGameTime();
		Riposte prior = RIPOSTES.get(player.getUUID());
		if (prior == null || prior.until() < now || prior.factor() <= DODGE_COUNTER_FACTOR) {
			RIPOSTES.put(player.getUUID(), new Riposte(foe.getUUID(), now + DODGE_COUNTER_TICKS, DODGE_COUNTER_FACTOR));
		}
	}
	/** Until when (game time) each player parries everything that reaches them ({@link #AUTO_PARRY_TICKS}). */
	private static final Map<UUID, Long> AUTO_PARRY = new HashMap<>();
	/** Set while an auto-parry is being made, so it doesn't open its own window again. */
	private static boolean autoParrying;

	private Guard() {
	}

	public static void init() {
		GuardStances.init();
		Sides.init();
		BlowLunge.init();
		TiredArmour.init();
		PayloadTypeRegistry.clientboundPlay().register(Parried.TYPE, Parried.CODEC);
		DefaultItemComponentEvents.MODIFY.register(context -> context.modify(item -> guardable(item) || HammerSlam.isWarhammer(item) || KnifeGuard.guards(item) || item instanceof SorasDagger
			|| item instanceof com.jaymospowers.power.arsenal.GlassGauntlet.GauntletItem, (builder, lookup, item) ->
			builder.set(DataComponents.BLOCKS_ATTACKS, new BlocksAttacks(0.0F, 1.0F,
				// (boxing's fist gear blocks by its own share, more the better the gear: BoxingGear.blockShare)
				List.of(new BlocksAttacks.DamageReduction(GUARD_ANGLE, Optional.empty(), 0.0F,
					com.jaymospowers.boxing.BoxingGear.blockShare(item, guardShare(item)))),
				new BlocksAttacks.ItemDamageFunction(3.0F, 0.0F, 0.5F),
				Optional.of(lookup.lookupOrThrow(Registries.DAMAGE_TYPE).getOrThrow(DamageTypeTags.BYPASSES_SHIELD)),
				// (Andy, 2026-12-17) no block sound of the item's own: vanilla's trident hit sounded like a blow landing; a
				// weapon's block is ClashFx's, by its material (BlockSounds)
				Optional.empty(),
				Optional.of(SoundEvents.SHIELD_BREAK)))));
		// (a sneaking join or parting of a Twinblade comes before a raised guard)
		com.jaymospowers.armory.Twinblade.init();
		// (and a twin batons move, aimed at something it fits, before the guard)
		com.jaymospowers.armory.TwinBatons.init();
		UseItemCallback.EVENT.register(Guard::use);
		ServerTickEvents.END_SERVER_TICK.register(Guard::echoes);
		Swat.init();
		PassiveBlocks.init();
		ShieldCraft.init();
		BladeStyle.init();
		TwoBlades.init();
		Stances.init();
		ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> !(entity instanceof ServerPlayer player && met(player, source, amount)));
		// (every parry, any kind, opens the auto-parry window: a weapon's, a shield's, a power's own guard)
		PARRIED.register((player, attacker, perfect) -> {
			if (!autoParrying) {
				AUTO_PARRY.put(player.getUUID(), player.level().getGameTime() + AUTO_PARRY_TICKS);
			}
		});
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			for (ServerPlayer player : server.getPlayerList().getPlayers()) {
				boolean up = raised(player);
				Raise raise = RAISES.get(player.getUUID());
				if (up && (raise == null || !raise.up)) {
					raise(player);
				} else if (!up && raise != null && raise.up) {
					raise.up = false;
					player.removeAttached(SHOWN);
					// (let down in the long or hanging guard, the form is held: GuardForms.HELD)
					GuardForms.lowered(player);
				}
			}
		});
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			handler.player.removeAttached(SHOWN);
			RAISES.remove(handler.player.getUUID());
			RIPOSTES.remove(handler.player.getUUID());
			AUTO_PARRY.remove(handler.player.getUUID());
		});
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			RAISES.clear();
			RIPOSTES.clear();
			AUTO_PARRY.clear();
		});
	}

	/**
	 * An item that gets the weapon guard: a weapon (or a tool, which vanilla counts as one) with nothing else on right
	 * click: no block of its own, no eating, no spear's charge, no {@code use} of its own class (tridents, bows, staves).
	 */
	private static boolean guardable(Item item) {
		if (item instanceof com.jaymospowers.armory.ThrowingWeaponItem thrown) {
			// (Andy, 2026-12-21, his hatchet raised nothing on F) a held throwing weapon (dagger, hatchet, spear) guards on F;
			// its right click is still the throw's draw, which blocks nothing (ThrowingWeaponItem#drawing)
			DataComponentMap components = item.components();
			return thrown.held() && components.has(DataComponents.WEAPON) && !components.has(DataComponents.BLOCKS_ATTACKS)
				&& !components.has(DataComponents.KINETIC_WEAPON);
		}
		if (item instanceof PatronWeaponItem patron) {
			// (0.20.118) a patron weapon struck with (not one whose right click is its gift) guards like any other
			return !patron.active();
		}
		if (item instanceof TinkerTool tool) {
			// (0.20.76) a Tool Station sword, weapon or tool: its own right click is only for the off hand or a throw
			ToolType.Style style = tool.type().style;
			return style == ToolType.Style.SWORD || style == ToolType.Style.WEAPON || style == ToolType.Style.TOOL;
		}
		DataComponentMap components = item.components();
		if (!components.has(DataComponents.WEAPON) || components.has(DataComponents.BLOCKS_ATTACKS) || components.has(DataComponents.CONSUMABLE)
			|| components.has(DataComponents.KINETIC_WEAPON) || components.has(DataComponents.EQUIPPABLE)) {
			return false;
		}
		try {
			return item.getClass().getMethod("use", Level.class, Player.class, InteractionHand.class).getDeclaringClass() == Item.class;
		} catch (NoSuchMethodException | SecurityException e) {
			return false;
		}
	}

	/** A weapon held up as a guard (ours, or a modded weapon that blocks), as opposed to a shield. */
	public static boolean weaponGuard(ItemStack stack) {
		return stack.has(DataComponents.BLOCKS_ATTACKS) && stack.has(DataComponents.WEAPON);
	}

	/** Fiery Combat by fieryabyss: the share of a blow this weapon takes on its guard (its reduction table, inverted). */
	public static float guardShare(Item item) {
		String path = BuiltInRegistries.ITEM.getKey(item).getPath();
		if (path.contains("longsword") || path.contains("bastardsword")) {
			return 0.45F;
		}
		WeaponKind kind = WeaponKind.of(new ItemStack(item));
		if (kind == null) {
			return GUARD_SHARE;
		}
		return switch (kind) {
			case DAGGER, RAPIER -> 0.6F;
			case SWORD, AXE, FIST, CLAW -> 0.5F;
			case MACE -> 0.45F;
			case GREATSWORD, HAMMER, POLEARM, POLEHAMMER -> 0.35F;
			default -> GUARD_SHARE;
		};
	}

	/**
	 * Right click (both sides), and the guard key's raise ({@link GuardKey}, asked first). Andy (2026-11-28): "move
	 * blocking to f". With the guard key held, the hand it chose raises its guard. Without it, nothing that blocks comes
	 * up on right click: a shield stands aside, and so does a guarding weapon whose only right click was the guard, so the
	 * other hand gets its turn (a torch, food, a bow). A blocking item with a right click of its own (a warhammer's smash,
	 * Sora's Dagger, the glass gauntlet's turn, a knife's sneaking throw, a lance's couch) keeps it; a guard that comes up
	 * from one is let down again ({@link GuardKey#strayGuard}). A Darktide's own guard stands aside as before.
	 */
	private static InteractionResult use(Player player, Level level, InteractionHand hand) {
		InteractionResult keyed = GuardKey.use(player, hand);
		if (keyed != null) {
			return keyed;
		}
		ItemStack inHand = player.getItemInHand(hand);
		if (com.jaymospowers.boxing.BoxingGear.strapsOn(inHand)) {
			// boxing's fist gear: its own use straps it on the wrist (boxing/Wrists), whatever the other hand holds
			return InteractionResult.PASS;
		}
		if (inHand.getItem() instanceof com.jaymospowers.armory.ThrowingWeaponItem) {
			// a throwing weapon's right click is its throw, as before it could guard (its guard is the guard key's)
			return InteractionResult.PASS;
		}
		if (!player.isSpectator() && GuardKey.blocks(inHand) && !ownUse(inHand.getItem()) && !HammerSlam.isWarhammer(inHand.getItem())) {
			// a shield, or a weapon whose only right click is the guard, in either hand: it comes up on the guard key only
			return InteractionResult.FAIL;
		}
		if (com.jaymospowers.armory.LanceCouch.couches(player, hand)) {
			// a lance from the saddle couches (LanceCouch), whatever is in the off hand: a rider's shield mustn't stop it
			return InteractionResult.PASS;
		}
		// (0.20.118) every guarding WeaponMod weapon (knife, katana, battleaxe, halberd, spear) goes through KnifeGuard
		boolean knife = hand == InteractionHand.MAIN_HAND && !player.isSpectator() && KnifeGuard.guards(player.getMainHandItem().getItem());
		if (!knife && (hand != InteractionHand.MAIN_HAND || !weaponGuard(player.getMainHandItem()) || player.isSpectator()
			|| HammerSlam.isWarhammer(player.getMainHandItem().getItem()))) {
			return InteractionResult.PASS;
		}
		if (player.isShiftKeyDown() && com.jaymospowers.power.arsenal.GlassGauntlet.is(player.getMainHandItem())) {
			// sneak + use turns the glass gauntlet from claws to open hand and back (GlassGauntlet.GauntletItem#use)
			return InteractionResult.PASS;
		}
		if (player.isShiftKeyDown() && player.getMainHandItem().getItem() instanceof SorasDagger) {
			// (0.17.186) sneak + use turns Sora's Dagger in the hand, whatever's in the other ({@link SorasDagger#use})
			return InteractionResult.PASS;
		}
		if (knife && player.isShiftKeyDown() && KnifeGuard.ownUse(player.getMainHandItem().getItem())) {
			// (0.18.64) sneak + use throws a WeaponMod knife, as it always did ({@link KnifeGuard#use}); (0.20.118) a spear
			// too, and switches a halberd's reach
			return KnifeGuard.use(player, hand);
		}
		ItemStack off = player.getOffhandItem();
		if (!off.isEmpty() && !off.has(DataComponents.WEAPON)) {
			return InteractionResult.FAIL;
		}
		if (off.getItem() instanceof TinkerToolItem dagger && dagger.type.traits.containsKey(Trait.OFFHAND)) {
			// (0.20.76) a Tool Station dagger in the off hand swings on right click (Dual Wield), as before
			return InteractionResult.FAIL;
		}
		if (DarktidePower.has(player) && DarktideWeapons.canGuard(player)) {
			return InteractionResult.FAIL;
		}
		if (knife) {
			// (0.18.64) a WeaponMod knife's own use throws it (sneaking, above); its guard is the guard key's now
			return InteractionResult.FAIL;
		}
		// a weapon whose only right click was the guard stands aside; one with its own (Sora's Dagger, the gauntlet) keeps it
		return ownUse(player.getMainHandItem().getItem()) ? InteractionResult.PASS : InteractionResult.FAIL;
	}

	/** Whether {@code item}'s class has a right click of its own (not just vanilla's, which for a blocking item is the block). */
	private static boolean ownUse(Item item) {
		try {
			return item.getClass().getMethod("use", Level.class, Player.class, InteractionHand.class).getDeclaringClass() != Item.class;
		} catch (NoSuchMethodException | SecurityException e) {
			return true;
		}
	}

	/**
	 * (0.20.76) Right click on {@code mob} (both sides) should raise {@code player}'s guard rather than reach the mob
	 * (MCA's chat, a trade): a foe under the crosshair, and either something that blocks in hand (a guarding weapon, a
	 * shield in either hand) or a foe who talks (an {@link Npc}: its talk menu never opens mid-fight, so a mid-duel click
	 * never lands in the chat). Sneaking talks as before.
	 */
	public static boolean guardsAgainst(Player player, Mob mob) {
		if (player.isSpectator() || player.isShiftKeyDown() || !mob.isAlive() || Downed.isDowned(mob)) {
			return false;
		}
		if (!foe(player, mob)) {
			return false;
		}
		// someone who talks (MCA's villagers, guards, orcs, bandits) never opens their talk mid-fight, whatever is in
		// hand: the click goes to the hand (a guard, a shield, a fist), and sneak still talks
		if (mob instanceof Npc) {
			return true;
		}
		ItemStack main = player.getMainHandItem();
		// a guarding weapon or a shield in the main hand (not a warhammer: its right click is the smash), a shield in the off
		return KnifeGuard.guards(main.getItem()) || main.has(DataComponents.BLOCKS_ATTACKS) && !HammerSlam.isWarhammer(main.getItem())
			|| player.getOffhandItem().has(DataComponents.BLOCKS_ATTACKS);
	}

	/**
	 * (0.20.76) Someone {@code player} is fighting, judged only by what both sides know alike (so the client and server
	 * agree): a monster, a mob mid-fight (its synced aggressive flag: Kingdoms raises it on every swing), the locked foe.
	 */
	private static boolean foe(Player player, Mob mob) {
		return mob instanceof Enemy || mob.isAggressive() || LockOn.target(player) == mob;
	}

	/** Whether {@code player} holds anything up that blocks (a shield or a weapon's guard; not a warhammer's smash charge). */
	public static boolean raised(Player player) {
		return player.isUsingItem() && player.getUseItem().has(DataComponents.BLOCKS_ATTACKS) && !HammerSlam.charging(player)
			&& !com.jaymospowers.armory.ThrowingWeaponItem.drawing(player);
	}

	/**
	 * Andy (2026-12-14): "defense needs to be more responsive". A guard rushed up, pressed in the moment after a blow
	 * landed ({@code Tempo}'s panic) or held through a swing or a flinch ({@code GuardKey}), still comes up and blocks
	 * as soon as it can, but it can't parry: a raise by {@code player} starting within {@code ticks} from now is too eager.
	 */
	public static void rush(ServerPlayer player, int ticks) {
		Raise raise = RAISES.computeIfAbsent(player.getUUID(), id -> new Raise());
		raise.rushedUntil = Math.max(raise.rushedUntil, player.level().getGameTime() + ticks);
	}

	private static Raise raise(ServerPlayer player) {
		Raise raise = RAISES.computeIfAbsent(player.getUUID(), id -> new Raise());
		long now = player.level().getGameTime();
		raise.eager = now - raise.start < EAGER_TICKS / CombatAttrs.of(player, CombatAttrs.PARRY_RECHARGE) && !raise.parried
			|| now <= raise.rushedUntil;
		raise.start = now;
		raise.parried = false;
		raise.up = true;
		player.removeAttached(SHOWN);
		return raise;
	}

	/**
	 * A power's own guard (a Z Fighter's crossed arms, Darktide's) keeps its own parry window and cooldown. No timing bar is shown.
	 */
	public static void showPower(ServerPlayer player, long start, int window, long readyAt) {
		// Andy: no parry timing bar. The windows still run; no timing state is published.
		player.removeAttached(SHOWN);
	}

	/** (0.18.24) A power's own guard came down. */
	public static void hidePower(ServerPlayer player) {
		player.removeAttached(SHOWN);
	}

	/**
	 * (0.18.24) What a blow from {@code source} meets on {@code player}'s weapon or shield guard, up {@code held} ticks. A perfect parry in the first {@link #PERFECT_TICKS} (arrows too), a parry up to {@link #PARRY_TICKS}
	 * (melee only), both longer against the one you're locked onto; never for a too-eager raise or a gun's shot. A red
	 * blow ({@link #UNPARRYABLE_TAG}) only meets a perfect parry, inside {@link #RED_PARRY_TICKS}, and only in melee.
	 */
	public static Timing timing(ServerPlayer player, DamageSource source, int held) {
		Entity direct = source.getDirectEntity();
		boolean projectile = direct instanceof Projectile || source.is(DamageTypeTags.IS_PROJECTILE);
		LivingEntity attacker = source.getEntity() instanceof LivingEntity living && living != player ? living : null;
		// (guard stances: a longer window on the line the stance covers, a shorter one on the line it leaves open)
		// (a blade stuck in an arm makes the guard slower: the parry comes late, LodgedHurts)
		return timing(player, attacker, projectile, shot(direct), held - GuardStances.parryShift(player, source)
			+ com.jaymospowers.armory.LodgedHurts.guardLag(player));
	}

	/** {@link #timing(ServerPlayer, DamageSource, int)} for a blow known by its parts ({@code shot}: a gun's, never parried). */
	public static Timing timing(ServerPlayer player, @Nullable LivingEntity attacker, boolean projectile, boolean shot, int held) {
		Raise raise = RAISES.get(player.getUUID());
		if (raise == null || !raise.up) {
			raise = raise(player);
		}
		boolean red = attacker != null && attacker.entityTags().contains(UNPARRYABLE_TAG);
		if (raise.eager || shot || red && projectile) {
			return Timing.BLOCK;
		}
		// (Andy's pick p1, 2026-12-22) how far the guard's line is from the blow's: the opposite line only blocks it, however
		// well timed; the line beside it has a shorter perfect parry
		int apart = projectile || attacker == null ? 0 : apart(player, attacker, player.getUseItem());
		if (apart >= 2) {
			return Timing.BLOCK;
		}
		int keen = PassiveBlocks.keenTiming(player);
		if (red) {
			// a red blow: only a raise timed tight to it parries it, and then perfectly; otherwise it's blocked as ever
			return held <= perfectTicks(RED_PARRY_TICKS[keen], apart) ? Timing.PERFECT : Timing.BLOCK;
		}
		int shield = ShieldCraft.isShield(player.getUseItem()) ? SHIELD_PERFECT_BONUS : 0;
		if (held <= perfectTicks(PERFECT_TICKS[keen] + shield, apart)) {
			return Timing.PERFECT;
		}
		if (!projectile && held <= PARRY_TICKS[keen] + shield) {
			return Timing.PARRY;
		}
		return Timing.BLOCK;
	}

	/**
	 * (Andy's KingdomCome pick d3) Whether {@code defender}'s guard, raised with {@code held}, faces the side {@code attacker}'s
	 * blow comes from ({@link Sides#meets}): a small shield meets any side but the opposite, a great shield or a poleaxe any.
	 */
	public static boolean facesBlow(LivingEntity defender, LivingEntity attacker, ItemStack held) {
		return apart(defender, attacker, held) < 2;
	}

	/**
	 * Andy's pick p1 (2026-12-22, of KenshiCraft, wanting clear directions but not rigid ones): how far {@code defender}'s
	 * guard is from {@code attacker}'s blow, with {@code held} raised: 0 on its line, 1 on the line beside it (a high guard
	 * against a middle cut; or the right line but a flicked side that doesn't face it), 2 the opposite line (high against
	 * low). A small shield sits one closer; a great shield or a poleaxe meets anything. The raised guard still blocks the
	 * blow whole; this only sets the perfect parry ({@link #perfectTicks}), and the opposite line has none.
	 */
	public static int apart(LivingEntity defender, LivingEntity attacker, ItemStack held) {
		if (Sides.greatShield(held) || Sides.poleaxe(held)) {
			return 0;
		}
		int blow = GuardStances.lineOf(GuardStances.against(defender, attacker));
		int flicked = Sides.of(defender);
		int guard = Sides.valid(flicked) ? Sides.line(flicked) : GuardStances.lineOf(GuardStances.stance(defender));
		int apart = apart(guard, blow);
		if (apart == 0 && Sides.valid(flicked)
			&& !Sides.meets(flicked, Sides.toMeet(attacker, GuardStances.against(defender, attacker)), false, false)) {
			// (Andy's pick d3, when flicking sides) the right line but the other side: beside it
			apart = 1;
		}
		return Sides.smallShield(held) ? Math.max(0, apart - 1) : apart;
	}

	/** How far apart a guard on {@code guardLine} and a blow on {@code blowLine} are: 0 the same line, 1 beside, 2 opposite. */
	public static int apart(int guardLine, int blowLine) {
		return Math.min(2, Math.abs(GuardStances.lineOf(guardLine) - GuardStances.lineOf(blowLine)));
	}

	/** The share of the perfect parry's window a guard on the line beside the blow's gets (Andy's pick p1). */
	public static final float BESIDE_SHARE = 0.5F;

	/** A perfect parry's window of {@code ticks}, for a guard {@code apart} from the blow ({@link #apart}): whole, shorter, none. */
	public static int perfectTicks(int ticks, int apart) {
		return apart <= 0 ? ticks : apart == 1 ? Math.max(1, Math.round(ticks * BESIDE_SHARE)) : 0;
	}

	/**
	 * Asked when a melee block missed its parry window: a {@code true} (Jaymo's Kingdoms' spark, spent) makes it a parry. Set by
	 * Kingdoms; nothing is turned by default.
	 */
	public static volatile java.util.function.Predicate<ServerPlayer> SPARK = p -> false;

	/** (0.17.67) A gun's ball or bullet (tagged by whoever fired it, or any of TaCZ's): never blocked or parried ({@link #shot(DamageSource)}). */
	public static boolean shot(@Nullable Entity direct) {
		return direct instanceof Projectile && (direct.entityTags().contains(UNPARRYABLE_TAG)
			|| "tacz".equals(net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(direct.getType()).getNamespace()));
	}

	/**
	 * Andy (2026-12-12): "gunshots should be unblockable". Whether {@code source} is a gunshot: a gun's ball or bullet
	 * ({@link #shot(Entity)}), or a gunman's hitscan shot (a projectile hit thrown by an attacker carrying
	 * {@link #UNPARRYABLE_TAG}). It passes every weapon guard and shield whole, and the guard stays up
	 * ({@link #knockAside}).
	 */
	public static boolean shot(DamageSource source) {
		Entity direct = source.getDirectEntity();
		return shot(direct) || !(direct instanceof Projectile) && source.is(DamageTypeTags.IS_PROJECTILE)
			&& source.getEntity() != null && source.getEntity().entityTags().contains(UNPARRYABLE_TAG);
	}

	/** Damage on its way to {@code player}: true when the guard met it whole (a parry), so none of it lands. */
	private static boolean met(ServerPlayer player, DamageSource source, float amount) {
		if (dealingThrough) {
			return false;
		}
		if (deflected(player, source, amount) || autoParried(player, source, amount) || heldParried(player, source, amount)) {
			return true;
		}
		if (!raised(player) || amount <= 0.0F || source.is(DamageTypeTags.BYPASSES_SHIELD) || source.is(DamageTypeTags.IS_EXPLOSION)) {
			return false;
		}
		if (com.jaymospowers.power.smoke.SmokeAmbush.unseen(player, source)) {
			return false; // struck from inside a Smoke user's smoke: never seen, so never met
		}
		Entity direct = source.getDirectEntity();
		// (0.17.67) a gunman's hitscan shot comes as the gunman himself: a projectile all the same
		boolean projectile = direct instanceof Projectile || source.is(DamageTypeTags.IS_PROJECTILE);
		boolean melee = !projectile && direct instanceof LivingEntity && direct == source.getEntity();
		if (!projectile && !melee) {
			return false;
		}
		Vec3 from = source.getSourcePosition();
		if (from == null || !inFront(player, from, PARRY_ANGLE)) {
			return false;
		}
		Timing timing = timing(player, source, player.getTicksUsingItem());
		if (timing == Timing.BLOCK && melee && !(source.getEntity() instanceof LivingEntity foe && foe.entityTags().contains(UNPARRYABLE_TAG)) && SPARK.test(player)) {
			// a spark of Jaymo's Kingdoms (held for playing true) turns a missed parry into one
			timing = Timing.PARRY;
		}
		if (timing.parried()) {
			LivingEntity attacker = source.getEntity() instanceof LivingEntity living && living != player ? living : null;
			if (melee && !RiposteChains.pay(player, attacker)) {
				// (Andy's riposte chains c2) a parry deep in a chain costs feathers: with none left the guard breaks and it lands
				guardBreak(player, player.getUseItem());
				return false;
			}
			// a power's or a spell's hit parried: the block flash in its colour
			BlockFlash.blocked(player, source);
			com.jaymospowers.rig.RigField.noteBlow(player, amount);
			parried(player, melee ? attacker : null, from, timing == Timing.PERFECT,
				melee && ShieldCraft.isShield(player.getUseItem()) && GuardStances.stance(player) == GuardStances.line(player, source));
			// a parry is Spell Engine's shield block: the class trees' upgrades that wait on one (Kingdoms' Vitality, Revenge) fire
			com.jaymospowers.compat.SpellEngineCompat.shieldBlock(player, source, amount);
			if (melee) {
				Stances.handBack(player, attacker, amount, timing == Timing.PERFECT);
				// a Barbed shield bites whoever struck it, parried or not (ShieldCraft)
				ShieldCraft.barbs(player, attacker);
			}
			// a perfect parry with a blade bats an arrow back at whoever loosed it (never a ball: timing() only blocks those)
			if (timing == Timing.PERFECT && direct instanceof net.minecraft.world.entity.projectile.arrow.AbstractArrow arrow
				&& Armed.kind(player.getUseItem()) != null && com.jaymospowers.core.TreeLocks.check(player, com.jaymospowers.core.TreeLocks.SWAT)) {
				// ((Andy's skill-tree locks) learned: Bat It Back, on Strength's Will page; the arrow is parried all the same)
				Swat.back(player, arrow);
			}
			return true;
		}
		ItemStack guard = player.getUseItem();
		if (unblockable(source) || shot(source)) {
			// a yellow blow passes the guard whole: it costs nothing to hold, and it is knocked aside as the blow lands
			// (a gunshot passes it whole too, and the guard stays up: knockAside)
			return false;
		}
		// (a boxer's block costs by the blow, not by its weight: Boxing.blockCost)
		if (melee && weaponGuard(guard) && player.isBlocking() && !(com.jaymospowers.boxing.Boxing.boxing(player)
			? com.jaymospowers.boxing.Boxing.spend(player, com.jaymospowers.boxing.Boxing.blockCost(player))
			: Feathers.spend(player, blockCost(player, source.getEntity(), guard, amount)))) {
			guardBreak(player, guard);
			// (Andy's KingdomCome pick d5) run dry, the guard breaks and the blow comes through it at a share of its weight
			return dryThrough(player, source, amount);
		}
		if (melee && weaponGuard(guard) && player.isBlocking() && source.getEntity() instanceof LivingEntity attacker
			&& facesBlow(player, attacker, guard)) {
			com.jaymospowers.core.Shakes.send(player, Math.min(1.2F, amount * 0.1F), attacker.position());
			if (amount > 6.0F) {
				Vec3 away = player.position().subtract(attacker.position()).multiply(1, 0, 1).normalize();
				player.push(away.x * 0.2, 0.0, away.z * 0.2);
				player.syncVelocity = true;
			}
		}
		return false;
	}

	/**
	 * (Andy's KingdomCome pick d5, 2026-12-18: "Theirs, through feathers: heavy blows cost more, and longswords and shields
	 * block better than daggers") What blocking {@code attacker}'s blow of {@code amount} on {@code guard} costs
	 * (feathers' units): the blow's weight ({@link #blowWeight}) times what the guard lets through to the arms
	 * ({@code 1 - }{@link #blockQuality}), {@link #BLOCK_COST_SCALE} a point; Iron Guard and the blade style ease it as before.
	 */
	public static int blockCost(ServerPlayer player, @Nullable Entity attacker, ItemStack guard, float amount) {
		float per = BLOCK_COST_SCALE * (PassiveBlocks.ironGuard(player) ? IRON_GUARD_COST / BLOCK_COST_PER_DAMAGE : 1.0F);
		return Math.max(BLOCK_COST_MIN, Mth.ceil(amount * blowWeight(attacker) * (1.0F - blockQuality(guard)) * per * BladeStyle.block(player)));
	}

	/** Feathers' units a point of a blow costs blocked, before the guard's quality (a sword's, at 0.5, costs 0.6 a point as it always did). */
	public static final float BLOCK_COST_SCALE = 1.2F;
	/** Share of a blow (0-1) that comes through a dry guard (Andy's pick d5). */
	public static final float DRY_THROUGH = 0.55F;

	/**
	 * How well {@code guard} takes a blow on the arms (0-1; Andy's pick d5): a shield whole, a longsword best of the blades, a
	 * dagger or bare fists least. A first guess, unplayed.
	 */
	public static float blockQuality(ItemStack guard) {
		if (ShieldCraft.isShield(guard)) {
			return 1.0F;
		}
		String path = BuiltInRegistries.ITEM.getKey(guard.getItem()).getPath();
		if (path.contains("longsword") || path.contains("bastardsword")) {
			return 0.62F;
		}
		WeaponKind kind = guard.isEmpty() ? WeaponKind.FIST : WeaponKind.of(guard);
		if (kind == null) {
			return 0.5F;
		}
		return switch (kind) {
			case GREATSWORD, POLEARM, POLEHAMMER -> 0.58F;
			case SWORD, AXE, MACE, HAMMER -> 0.5F;
			case RAPIER -> 0.45F;
			case FIST, CLAW -> 0.35F;
			case DAGGER -> 0.3F;
			default -> 0.5F;
		};
	}

	/** {@link #dryThrough} for a blow from {@code attacker} known only by its parts (bare fists' guard, {@code BareGuard}). True: dealt. */
	public static boolean dryThrough(ServerPlayer player, LivingEntity attacker, float amount) {
		DamageSource source = attacker instanceof Player p ? player.damageSources().playerAttack(p) : player.damageSources().mobAttack(attacker);
		return dryThrough(player, source, amount);
	}

	/** While set, a dry guard's share of a blow is being dealt: {@link #met} lets it through. */
	private static boolean dealingThrough;

	/**
	 * A blow on {@code player}'s guard as it ran dry: the blow itself is stopped (true), and {@link #DRY_THROUGH} of it dealt
	 * again at once, past the broken guard.
	 */
	private static boolean dryThrough(ServerPlayer player, DamageSource source, float amount) {
		if (dealingThrough) {
			return false;
		}
		dealingThrough = true;
		try {
			player.hurtServer(player.level(), source, amount * DRY_THROUGH);
		} finally {
			dealingThrough = false;
		}
		return true;
	}

	/**
	 * Kingdoms' Deflection (a Ranger's tree upgrade): while it holds, a melee blow on {@code player} is parried for them,
	 * guard up or not, spending one of its charges.
	 */
	private static boolean deflected(ServerPlayer player, DamageSource source, float amount) {
		if (amount <= 0.0F || source.is(DamageTypeTags.BYPASSES_SHIELD) || !(source.getEntity() instanceof LivingEntity attacker)
			|| source.getDirectEntity() != attacker || attacker == player || unblockable(source)
			|| !com.jaymospowers.compat.KingdomsCompat.spendEffect(player, "deflection")) {
			return false;
		}
		parried(player, attacker, source.getSourcePosition(), false);
		BlockFlash.blocked(player, source);
		com.jaymospowers.compat.SpellEngineCompat.shieldBlock(player, source, amount);
		return true;
	}

	/**
	 * Inside {@link #AUTO_PARRY_TICKS} of a parry, a melee blow or an arrow reaching {@code player} is parried for them,
	 * from any side, guard up or not. Red blows, gun shots and anything that passes shields land as ever.
	 */
	private static boolean autoParried(ServerPlayer player, DamageSource source, float amount) {
		Long until = AUTO_PARRY.get(player.getUUID());
		if (until == null) {
			return false;
		}
		if (player.level().getGameTime() > until) {
			AUTO_PARRY.remove(player.getUUID());
			return false;
		}
		if (amount <= 0.0F || source.is(DamageTypeTags.BYPASSES_SHIELD) || source.is(DamageTypeTags.IS_EXPLOSION)) {
			return false;
		}
		Entity direct = source.getDirectEntity();
		boolean projectile = direct instanceof Projectile || source.is(DamageTypeTags.IS_PROJECTILE);
		LivingEntity attacker = source.getEntity() instanceof LivingEntity living && living != player ? living : null;
		boolean melee = !projectile && direct instanceof LivingEntity && direct == attacker;
		if (!projectile && !melee || shot(direct) || attacker != null && attacker.entityTags().contains(UNPARRYABLE_TAG)) {
			return false;
		}
		if (melee && !RiposteChains.pay(player, attacker)) {
			return false;
		}
		autoParrying = true;
		try {
			parried(player, melee ? attacker : null, source.getSourcePosition(), false);
		} finally {
			autoParrying = false;
		}
		BlockFlash.blocked(player, source);
		com.jaymospowers.compat.SpellEngineCompat.shieldBlock(player, source, amount);
		return true;
	}

	/**
	 * (2026-12-15, Andy's held guard picks) A long or hanging guard held lowered ({@link GuardForms#HELD}) parries the first
	 * blow from the front that would land, a melee blow or an arrow, and is spent by it. A red blow, a yellow one, a gunshot
	 * and anything that passes shields land as ever, and leave the form held.
	 */
	private static boolean heldParried(ServerPlayer player, DamageSource source, float amount) {
		if (!GuardForms.held(player) || raised(player) || amount <= 0.0F || source.is(DamageTypeTags.BYPASSES_SHIELD)
			|| source.is(DamageTypeTags.IS_EXPLOSION) || unblockable(source) || shot(source)) {
			return false;
		}
		Entity direct = source.getDirectEntity();
		boolean projectile = direct instanceof Projectile || source.is(DamageTypeTags.IS_PROJECTILE);
		LivingEntity attacker = source.getEntity() instanceof LivingEntity living && living != player ? living : null;
		boolean melee = !projectile && direct instanceof LivingEntity && direct == attacker;
		if (!projectile && !melee || attacker != null && attacker.entityTags().contains(UNPARRYABLE_TAG)) {
			return false;
		}
		Vec3 from = source.getSourcePosition();
		if (from == null || !GuardForms.ahead(player, from) || melee && !RiposteChains.pay(player, attacker)) {
			return false;
		}
		GuardForms.release(player);
		parried(player, melee ? attacker : null, from, false);
		BlockFlash.blocked(player, source);
		com.jaymospowers.compat.SpellEngineCompat.shieldBlock(player, source, amount);
		return true;
	}

	/** Whether {@code player} is in the moment after a parry when every blow is turned for them ({@link #AUTO_PARRY_TICKS}). */
	public static boolean countering(ServerPlayer player) {
		Long until = AUTO_PARRY.get(player.getUUID());
		return until != null && player.level().getGameTime() <= until;
	}

	/**
	 * How heavy the blow of {@code attacker}'s weapon falls on a guard (1 a sword's): a dagger or a fist far lighter, a
	 * great weapon or a hammer far heavier ({@link WeaponKind#weight}), and {@link #TWO_HANDED_WEIGHT} more swung in both
	 * hands. A beast's own claws and teeth weigh as a sword; a player's bare hands as fists.
	 */
	public static float blowWeight(@Nullable Entity attacker) {
		if (!(attacker instanceof LivingEntity living)) {
			return 1.0F;
		}
		ItemStack weapon = living.getMainHandItem();
		WeaponKind kind = weapon.isEmpty() && living instanceof Player ? WeaponKind.FIST : WeaponKind.of(weapon);
		float weight = kind == null ? 1.0F : kind.weight();
		return Grip.twoHanded(living) ? weight * TWO_HANDED_WEIGHT : weight;
	}

	/** Whether {@code source} is a blow thrown with {@link #UNBLOCKABLE_TAG} on its attacker (or its projectile). */
	public static boolean unblockable(DamageSource source) {
		Entity attacker = source.getEntity();
		Entity direct = source.getDirectEntity();
		return attacker != null && attacker.entityTags().contains(UNBLOCKABLE_TAG)
			|| direct != null && direct.entityTags().contains(UNBLOCKABLE_TAG);
	}

	/**
	 * Runs {@code blow} (a call to {@code doHurtTarget}) with {@code attacker} tagged {@link #UNBLOCKABLE_TAG}: whatever it
	 * lands on passes a guard. Public for the monsters that throw yellow blows.
	 */
	public static boolean unblockable(LivingEntity attacker, java.util.function.BooleanSupplier blow) {
		boolean tagged = attacker.addTag(UNBLOCKABLE_TAG);
		try {
			return blow.getAsBoolean();
		} finally {
			if (tagged) {
				attacker.removeTag(UNBLOCKABLE_TAG);
			}
		}
	}

	/**
	 * An unblockable blow reached {@code victim}'s raised guard (from {@code LivingEntity.applyItemBlocking}, see
	 * {@code UnblockableMixin}): the guard is knocked aside for {@link #KNOCK_ASIDE_SECONDS} and the blow lands whole.
	 * True when {@code source} is such a blow. A gunshot ({@link #shot(DamageSource)}) lands whole too, but leaves the guard up.
	 */
	public static boolean knockAside(ServerLevel level, LivingEntity victim, DamageSource source) {
		if (shot(source)) {
			// a gunshot goes through the guard or shield whole, and the guard stays up for the next blow
			return true;
		}
		if (!unblockable(source) && !com.jaymospowers.power.smoke.SmokeAmbush.unseen(victim, source)) {
			return false;
		}
		ItemStack guard = victim.getItemBlockingWith();
		if (guard != null && !guard.isEmpty()) {
			BlocksAttacks blocks = guard.get(DataComponents.BLOCKS_ATTACKS);
			if (blocks != null) {
				blocks.disable(level, victim, KNOCK_ASIDE_SECONDS, guard);
			}
			victim.stopUsingItem();
			level.sendParticles(ParticleTypes.CRIT, victim.getX(), victim.getEyeY() - 0.3, victim.getZ(), 6, 0.3, 0.2, 0.3, 0.15);
			// the incoming-blow cue shows it got past
			IncomingBlows.met(victim, source.getEntity(), IncomingBlows.PAST);
		}
		return true;
	}

	/** A directed attack arriving in the horizontal half-circle covered by a raised shield. */
	public static boolean shieldFaces(ServerPlayer player, DamageSource source) {
		Vec3 from = source.getSourcePosition();
		return from != null && source.getDirectEntity() != player
			&& (source.getDirectEntity() != null || source.getEntity() != null || source.is(DamageTypeTags.IS_EXPLOSION))
			&& inFront(player, from, 90.0);
	}

	/**
	 * A shield met {@code source}'s blow from the front. Andy (2026-12-13): "Shields should block all lines and restore lost
	 * resources for matching". It stops every line whole; on the line {@code player}'s stance covers it is true, and the
	 * block takes no wear off the shield and gives back {@link #SHIELD_MATCH_REFUND} feathers (halves).
	 */
	public static boolean shieldMatched(ServerPlayer player, DamageSource source) {
		if (GuardStances.stance(player) != GuardStances.line(player, source)) {
			return false;
		}
		Feathers.refund(player, SHIELD_MATCH_REFUND);
		return true;
	}

	public static void repelShieldBlow(ServerPlayer player, LivingEntity attacker, DamageSource source) {
		if (GuardStances.stance(player) == GuardStances.line(player, source)) {
			stagger(attacker, SHIELD_REPEL_TICKS);
		}
	}

	private static boolean inFront(ServerPlayer player, Vec3 from, double degrees) {
		Vec3 to = from.subtract(player.position());
		Vec3 flat = new Vec3(to.x, 0.0, to.z);
		if (flat.lengthSqr() < 1.0E-4) {
			return true;
		}
		Vec3 look = Vec3.directionFromRotation(0.0F, player.getYRot());
		return flat.normalize().dot(look) >= Math.cos(Math.toRadians(degrees));
	}

	private static final Holder<SoundEvent> PARRY_SOUND = Holder.direct(SoundEvent.createVariableRangeEvent(JaymosPowers.id("guard.parry")));

	/**
	 * A parry landed, by any guard: the sparks and ring, a perfect one's feathers back, and the attacker (null for an arrow)
	 * shoved, staggered, a player's weapon knocked out of rhythm on a perfect one, and your riposte owed.
	 * {@code from}: where the blow came from.
	 */
	public static void parried(ServerPlayer player, @Nullable LivingEntity attacker, @Nullable Vec3 from, boolean perfect) {
		parried(player, attacker, from, perfect, false);
	}

	private static void parried(ServerPlayer player, @Nullable LivingEntity attacker, @Nullable Vec3 from, boolean perfect, boolean shieldMatch) {
		ServerLevel level = player.level();
		long now = level.getGameTime();
		if (from == null) {
			from = attacker != null ? attacker.getEyePosition() : player.getEyePosition().add(player.getLookAngle());
		}
		// (Andy's riposte chains) a parry of a riposte is the next link of the chain between the two: it rings a little higher
		// each time, and only the first gives feathers back (the later ones were paid for, RiposteChains.pay)
		int link = RiposteChains.link(player, attacker);
		float rise = RiposteChains.pitch(link);
		// sparks off the two blades (or shards off a wooden shield), thrown from where they met
		ItemStack guard = raised(player) ? player.getUseItem() : player.getMainHandItem();
		ClashFx.met(level, player, guard, attacker, from, perfect ? ClashFx.CLASH_SPARKS : ClashFx.PARRY_SPARKS,
			perfect ? ClashFx.CLASH_SCALE : ClashFx.PARRY_SCALE, perfect ? 4 : 3);
		// Steel ring: "Updated Parry Sound" (MIT), from Eelke's CC0 freesound 523521.
		level.playSound(null, player.getX(), player.getY(), player.getZ(), PARRY_SOUND, SoundSource.PLAYERS, perfect ? 1.0F : 0.8F, (perfect ? 1.1F : 0.95F) + rise + (player.getRandom().nextFloat() - 0.5F) * 0.1F);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.SHIELD_BLOCK, SoundSource.PLAYERS, 0.35F, perfect ? 1.5F : 1.2F);
		cue(player, attacker, perfect);
		if (perfect) {
			Vec3 eye = player.getEyePosition();
			Vec3 toward = from.subtract(eye);
			toward = toward.lengthSqr() > 1.0E-4 ? toward.normalize() : player.getLookAngle();
			CritCue.cue(level, eye.add(toward.scale(0.7)).add(0.0, -0.3, 0.0), null);
		}
		// ((0.21.20) turned to the next blow coming; a chain of parries makes the riposte harder, Crowds)
		float chain = Crowds.counter(player, attacker);
		// the jolt of it, by what the guard is made of
		ParryImpact impact = ParryImpact.felt(player, guard, attacker, from, perfect);
		if (link <= 1) {
			Feathers.refund(player, perfect ? PERFECT_REFUND : PARRY_REFUND);
		}
		if (perfect) {
			// (Andy's KingdomCome pick d4) the weapon snaps round to the counter's side
			snapSide(player);
		}
		if (attacker == null || !attacker.isAlive()) {
			return;
		}
		if (perfect && attacker instanceof ServerPlayer foe) {
			// (Andy's KingdomCome pick d4) a perfect parry takes the wind out of the one parried (an NPC's own wind: Kingdoms)
			Feathers.drain(foe, PERFECT_DRAIN);
		}
		Vec3 away = attacker.position().subtract(player.position()).multiply(1.0, 0.0, 1.0);
		if (away.lengthSqr() > 1.0E-4) {
			// (a raised shield's Pummelling shoves much harder: ShieldCraft)
			double shove = ShieldCraft.shove(player, perfect ? PERFECT_SHOVE : PARRY_SHOVE) * impact.shove;
			away = away.normalize();
			attacker.push(away.x * shove, impact.lift, away.z * shove);
			WallBang.knocked(attacker, player);
		}
		attacker.needsSync = true;
		// (Andy's Hellish Quart pick, 2026-12-12: "Thrusts get their own parry") a thrust met on a weapon guard is turned aside
		// with a small circle of the blade, and leaves its thrower open longer (GuardForms)
		boolean thrust = !shieldMatch && GuardForms.thrustParry(player, attacker);
		if (thrust) {
			circle(level, player, from);
		}
		int reel = shieldMatch ? SHIELD_REPEL_TICKS
			: Math.round((perfect ? PERFECT_STUN : PARRY_STUN) * impact.stun * (thrust ? GuardForms.THRUST_PARRY_STUN : 1.0F));
		if (attacker instanceof ServerPlayer foe) {
			// (Andy's riposte chains r1) a parried player can't attack or step for the stun, but their guard is free at
			// once, so your riposte can be parried back (a perfect parry no longer puts their weapon on a cooldown, which
			// held the guard down too)
			if (!Stances.immovable(foe)) {
				DarktideStatus.stun(foe, reel);
				foe.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, reel, 2, false, false));
				RiposteChains.parriedSide(foe, reel);
			}
		} else {
			stagger(attacker, reel);
		}
		// (defence disciplines) a fist parry knocks the weapon out of the attacker's hand (Snatch: into yours)
		PassiveBlocks.disarm(player, attacker, perfect);
		PassiveBlocks.foeParried(attacker);
		if (perfect && attacker instanceof Player foe && !(foe instanceof ServerPlayer) && !foe.getMainHandItem().isEmpty()) {
			// (a player's own: the stun above holds their attacks; only a fake player keeps the old cooldown)
			foe.getCooldowns().addCooldown(foe.getMainHandItem(), PERFECT_DISARM_TICKS);
		}
		RIPOSTES.put(player.getUUID(), new Riposte(attacker.getUUID(), now + (perfect ? PERFECT_RIPOSTE_TICKS : PARRY_RIPOSTE_TICKS),
			(perfect ? PERFECT_RIPOSTE : PARRY_RIPOSTE) * chain));
		if (attacker instanceof Mob mob && !RiposteChains.ANSWERS.isEmpty()) {
			// (a spar partner told to riposte when you parry it: Kingdoms' TrainingPartners)
			for (java.util.function.BiPredicate<LivingEntity, ServerPlayer> answers : RiposteChains.ANSWERS) {
				if (answers.test(mob, player)) {
					RiposteChains.npcRiposte(mob, player, false);
					break;
				}
			}
		}
	}

	/** (Andy's KingdomCome pick d4) A flicking player's weapon snaps to the counter's side after a perfect parry ({@link Sides#afterPerfect}). */
	private static void snapSide(ServerPlayer player) {
		int side = Sides.of(player);
		if (!Sides.valid(side)) {
			return;
		}
		int to = Sides.afterPerfect(side);
		Sides.set(player, to);
		if (ServerPlayNetworking.canSend(player, Sides.Snap.TYPE)) {
			ServerPlayNetworking.send(player, new Sides.Snap(to));
		}
	}

	/** The thrust parry's small circle: sparks round where the point was turned, and the scrape of it. */
	private static void circle(ServerLevel level, ServerPlayer player, Vec3 from) {
		Vec3 eye = player.getEyePosition();
		Vec3 toward = from.subtract(eye);
		toward = toward.lengthSqr() > 1.0E-4 ? toward.normalize() : player.getLookAngle();
		Vec3 at = eye.add(toward.scale(0.8)).add(0.0, -0.25, 0.0);
		Vec3 side = toward.cross(new Vec3(0.0, 1.0, 0.0));
		side = side.lengthSqr() > 1.0E-4 ? side.normalize() : new Vec3(1.0, 0.0, 0.0);
		Vec3 up = side.cross(toward).normalize();
		for (int i = 0; i < 8; i++) {
			double a = i * Math.PI / 4.0;
			Vec3 p = at.add(side.scale(Math.cos(a) * 0.18)).add(up.scale(Math.sin(a) * 0.18));
			level.sendParticles(ParticleTypes.CRIT, p.x, p.y, p.z, 1, 0.0, 0.0, 0.0, 0.0);
		}
		level.playSound(null, at.x, at.y, at.z, SoundEvents.TRIDENT_HIT, SoundSource.PLAYERS, 0.5F, 1.7F);
	}

	/** Only the cue of a parry and {@link #PARRIED}; the raise counts as having parried so the next raise isn't too eager.
	 * For a parry that answers in its own way (Darktide's Gedan).
	 */
	public static void cue(ServerPlayer player, @Nullable LivingEntity attacker, boolean perfect) {
		Raise raise = RAISES.get(player.getUUID());
		if (raise != null) {
			raise.parried = true;
		}
		ServerPlayNetworking.send(player, new Parried(perfect));
		// the incoming-blow cue shows the parry
		IncomingBlows.met(player, attacker, perfect ? IncomingBlows.PERFECT : IncomingBlows.PARRIED);
		PARRIED.invoker().parried(player, attacker, perfect);
	}

	/**
	 * Raised bare fists beaten down for want of feathers ({@code BareGuard}): the same short stagger as a broken weapon guard,
	 * with nothing in hand to disable.
	 */
	public static void breakBare(ServerPlayer player) {
		stagger(player, BREAK_STAGGER);
		Vulnerable.down(player, BREAK_STAGGER);
		FieryCombat.event(player, "stunned", BREAK_STAGGER);
		PassiveBlocks.broken(player, Math.round(BREAK_SECONDS * 20.0F));
		player.level().sendParticles(ParticleTypes.CRIT, player.getX(), player.getEyeY() - 0.3, player.getZ(), 8, 0.3, 0.2, 0.3, 0.2);
	}

	private static void guardBreak(ServerPlayer player, ItemStack guard) {
		BlocksAttacks blocks = guard.get(DataComponents.BLOCKS_ATTACKS);
		if (blocks != null) {
			blocks.disable(player.level(), player, BREAK_SECONDS, guard);
		}
		player.stopUsingItem();
		// (Andy's pick b-part) the block is heard, then the blow that broke through it
		BlockSounds.guard(player, guard, 0.0F, false);
		stagger(player, BREAK_STAGGER);
		Vulnerable.down(player, BREAK_STAGGER);
		FieryCombat.event(player, "stunned", BREAK_STAGGER);
		// (defence disciplines) and no passive blocks until it mends
		PassiveBlocks.broken(player, Math.round(BREAK_SECONDS * 20.0F));
		player.level().sendParticles(ParticleTypes.CRIT, player.getX(), player.getEyeY() - 0.3, player.getZ(), 8, 0.3, 0.2, 0.3, 0.2);
		ClashFx.sparks(player.level(), player.getEyePosition().add(player.getLookAngle().scale(0.6)).add(0.0, -0.3, 0.0), null, ClashFx.PARRY_SPARKS, ClashFx.BLOCK_SCALE);
	}

	/** Reeling: a mob's mind stops (Darktide's stun), a player is slowed and weakened for as long. */
	private static void stagger(LivingEntity target, int ticks) {
		if (Stances.immovable(target)) {
			return;
		}
		DarktideStatus.stun(target, ticks);
		if (target instanceof Player) {
			target.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, ticks, 2, false, false));
			target.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, ticks, 1, false, false));
		}
	}

	/**
	 * The attacker side of every hit (LivingEntity.hurtServer's damage): a riposte owed by {@code victim} to the player
	 * striking lands harder, once.
	 */
	public static float riposte(LivingEntity victim, DamageSource source, float damage) {
		// (defence disciplines) a passive block catches it first
		damage = PassiveBlocks.caught(victim, source, damage);
		damage = Stances.adjust(victim, source, damage);
		// (every flail's build-up on the guard key, and the Morning Star's weak unbuilt blow)
		damage = com.jaymospowers.armory.FlailBuildUp.adjust(victim, source, damage);
		if (!(source.getEntity() instanceof ServerPlayer player) || source.getDirectEntity() != player || RIPOSTES.isEmpty()) {
			return damage;
		}
		Riposte owed = RIPOSTES.get(player.getUUID());
		if (owed == null || !owed.target().equals(victim.getUUID())) {
			return damage;
		}
		RIPOSTES.remove(player.getUUID());
		ServerLevel level = player.level();
		if (level.getGameTime() > owed.until()) {
			return damage;
		}
		Vec3 at = victim.getBoundingBox().getCenter();
		level.sendParticles(ParticleTypes.ENCHANTED_HIT, at.x, at.y, at.z, 16, 0.3, 0.4, 0.3, 0.4);
		level.sendParticles(ParticleTypes.CRIT, at.x, at.y, at.z, 12, 0.3, 0.4, 0.3, 0.5);
		level.playSound(null, victim.getX(), victim.getY(), victim.getZ(), SoundEvents.PLAYER_ATTACK_CRIT, SoundSource.PLAYERS, 1.0F, 0.8F);
		CritCue.cue(level, at, player);
		Coaching.riposted(player, victim);
		riposteKind(level, player, victim, damage);
		return damage * owed.factor() * (float) CombatAttrs.of(player, CombatAttrs.RIPOSTE_POWER);
	}

	/** Who {@code player} owes a riposte just now (a parry's), or null. */
	public static @Nullable UUID owedTo(ServerPlayer player) {
		Riposte owed = RIPOSTES.isEmpty() ? null : RIPOSTES.get(player.getUUID());
		return owed != null && player.level().getGameTime() <= owed.until() ? owed.target() : null;
	}

	/** What the weapon in {@code player}'s hand adds to a riposte (see {@link #RIPOSTE_STAGGER}). */
	private static void riposteKind(ServerLevel level, ServerPlayer player, LivingEntity victim, float damage) {
		ItemStack weapon = player.getMainHandItem();
		// (as it's gripped: a sword in both hands ripostes as a great weapon does, Grip)
		Armed.Kind kind = Grip.kind(player);
		if (kind == null) {
			return;
		}
		if (isKnife(weapon)) {
			ECHOES.add(new Echo(player.getUUID(), victim.getUUID(), level.getGameTime() + KNIFE_ECHO_TICKS, damage * KNIFE_ECHO_SHARE));
		} else if (kind == Armed.Kind.TWO_HAND) {
			stagger(victim, RIPOSTE_STAGGER);
			if (!Stances.immovable(victim)) {
				victim.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, RIPOSTE_SLOW, 1, false, false));
			}
		} else if (kind == Armed.Kind.POLE) {
			Vec3 away = victim.position().subtract(player.position()).multiply(1.0, 0.0, 1.0);
			if (away.lengthSqr() > 1.0E-4 && !Stances.immovable(victim)) {
				away = away.normalize().scale(POLE_SHOVE);
				victim.push(away.x, 0.2, away.z);
				victim.needsSync = true;
			}
		} else {
			com.jaymospowers.core.wounds.Bleeding.openStruck(victim, com.jaymospowers.core.wounds.BodyPart.BODY, false);
		}
	}

	/** A knife or dagger, ours or WeaponMod's. */
	private static boolean isKnife(ItemStack weapon) {
		String path = BuiltInRegistries.ITEM.getKey(weapon.getItem()).getPath();
		return KnifeGuard.isKnife(weapon.getItem()) || path.endsWith("_dagger") || path.equals("dagger");
	}

	/** The second hits knives owe, once their moment comes. */
	private static void echoes(net.minecraft.server.MinecraftServer server) {
		if (ECHOES.isEmpty()) {
			return;
		}
		for (Echo echo : List.copyOf(ECHOES)) {
			ServerPlayer player = server.getPlayerList().getPlayer(echo.attacker());
			if (player == null) {
				ECHOES.remove(echo);
			} else if (player.level().getGameTime() >= echo.at()) {
				ECHOES.remove(echo);
				if (player.level().getEntity(echo.victim()) instanceof LivingEntity victim && victim.isAlive()) {
					victim.setInvulnerableTime(0);
					victim.hurtServer(player.level(), player.damageSources().playerAttack(player), echo.damage());
				}
			}
		}
	}
}

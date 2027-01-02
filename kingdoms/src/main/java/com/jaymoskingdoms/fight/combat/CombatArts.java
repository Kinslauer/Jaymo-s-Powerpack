package com.jaymoskingdoms.fight.combat;

import com.jaymoskingdoms.player.skills.ClassPerks;
import com.jaymoskingdoms.fight.stealth.HiddenBlade;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.PowersCompat;
import com.jaymoskingdoms.player.skills.Sigils;
import com.jaymoskingdoms.player.skills.Skills;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * (0.6.5) The Combat Arts: the second page of the Strength tree ({@link StrengthSkill}). Every melee blow that lands within
 * {@link #CHAIN_TICKS} of the last is a link in a chain (one link a swing, however many a sweep hits), and the perks work on
 * that chain:
 *
 * <ul>
 * <li>Momentum: each link makes the next blow heavier, up to {@link #MOMENTUM_LINKS} links.
 * <li>Cleave: a full-strength blow carries part of its weight into the foes beside what it hit.
 * <li>Finishers, on every {@link #FINISHER_LINK}th link when it's a full-strength blow: Earthsplitter (axes, maces, two-handed
 * and blunt weapons: the ground cracks and throws the foes round the target into the air), Rend (swords, knives and
 * spears: the target bleeds). (0.7.170) Executioner no longer lands a combo's finisher harder: Andy, "make all the other
 * executions unlocked in the combat arts tree replacing the current executioner function". It unlocks Jaymo's Powers'
 * weapon finishers on the downed instead (Powers reads the rank: {@code Finishers.weaponsUnlocked}).
 * <li>Active skills on the {@code Y} key: Charge (shoulder into the first foe ahead) and War Cry (sneak and {@code Y}, or
 * {@code Y} alone if it's the only one you know: foes round you are cowed, you and your friends emboldened).
 * <li>Bladestorm: every {@link #BLADESTORM_LINK}th link, you whirl and strike every foe round you.
 * <li>(0.7.3) Shield Throw on {@code Y} with a shield in hand ({@link ShieldThrow}).
 * <li>Killing Cleave (under Charge): every charged heavy is the cleave, and its kill goes straight into an execution. It's
 * all Jaymo's Powers' ({@code core.finisher.KillingCleave} reads the rank by key); Kingdoms only says who is raging for
 * its second blow ({@link BruteRage#raging}).
 * </ul>
 *
 * <p>Area blows (Cleave, Earthsplitter, Bladestorm, War Cry, Charge) only ever touch foes: monsters, and whatever is
 * fighting you. Bystanders and other players are left alone, so a fight in a town doesn't turn into a crime.
 */
public final class CombatArts {
	/** A blow landing within this many ticks of the last keeps the chain going. */
	public static final long CHAIN_TICKS = 40L;
	/** A blow at least this charged is a full-strength one. */
	static final float FULL_STRENGTH = 0.9F;
	/** Momentum: per rank, each link adds this share to the next blow, counting at most this many links. */
	static final float MOMENTUM = 0.04F;
	static final int MOMENTUM_LINKS = 5;
	/** Cleave: per rank, this share of a full-strength blow carries into at most this many foes within this reach of the target. */
	static final float CLEAVE = 0.2F;
	static final int CLEAVE_FOES = 3;
	static final double CLEAVE_REACH = 2.5;
	/** Finishers land on every this-many-th link. */
	public static final int FINISHER_LINK = 4;
	/** Earthsplitter: foes this near the target take this share of the blow and are thrown up this hard. */
	public static final double EARTHSPLITTER_REACH = 3.5, EARTHSPLITTER_LIFT = 0.55;
	public static final float EARTHSPLITTER_SHARE = 0.5F;
	/** Rend: the target bleeds this much every second, for this many seconds. */
	public static final float REND_DAMAGE = 1.5F;
	public static final int REND_SECONDS = 5;
	/** Charge: how fast you go (blocks a tick, kept up the whole way), for how long (ticks), what it deals (times your attack damage), how hard it shoves, its wait (ticks). */
	public static final double CHARGE_SPEED = 0.8, CHARGE_LIFT = 0.12, CHARGE_SHOVE = 1.2, CHARGE_SHOVE_UP = 0.35, CHARGE_FALL = 0.08;
	public static final int CHARGE_TICKS = 10, CHARGE_COOLDOWN = 240, CHARGE_STUN_TICKS = 40;
	public static final float CHARGE_DAMAGE = 1.5F, CHARGE_HUNGER = 2.0F;
	/** War Cry: how far it carries, how long foes are cowed and friends emboldened (ticks), its wait (ticks). */
	public static final double WAR_CRY_REACH = 10.0;
	public static final int WAR_CRY_COWED = 120, WAR_CRY_BOLD = 160, WAR_CRY_COOLDOWN = 900;
	static final float WAR_CRY_HUNGER = 3.0F;
	/** Bladestorm: every this-many-th link, every foe within this reach takes this share of the blow. */
	public static final int BLADESTORM_LINK = 8;
	public static final double BLADESTORM_REACH = 3.5;
	public static final float BLADESTORM_SHARE = 1.0F;
	/** The colour of blood. */
	public static final int BLOOD = 0x8A0303;

	/** Player → server: use a Combat Art ({@code Y}); sneaking picks War Cry when both are known. */
	public record Use(boolean sneaking) implements CustomPacketPayload {
		public static final Type<Use> TYPE = new Type<>(JaymosKingdoms.id("combat_art"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Use> CODEC = CustomPacketPayload.codec(
			(p, buf) -> buf.writeBoolean(p.sneaking), buf -> new Use(buf.readBoolean()));

		@Override
		public Type<Use> type() {
			return TYPE;
		}
	}

	/** A player's chain: how many links, when the last landed, and the tick a finisher was last struck (so a sweep strikes it once). */
	private static final class Chain {
		int links;
		long last = Long.MIN_VALUE / 2, linkTick = -1L, finisherTick = -1L, finishedTick = -1L;
		boolean execute;
	}

	/** A foe bleeding from Rend. */
	private record Bleed(LivingEntity target, UUID by, int[] left) {
	}

	private static final Map<UUID, Chain> CHAINS = new HashMap<>();
	/** Player → how charged their last swing was, and the tick of it (the swing resets the charge before the blow lands). */
	private static final Map<UUID, Float> SWING_CHARGE = new HashMap<>();
	private static final Map<UUID, Long> SWING_TICK = new HashMap<>();
	/** Player → game time each art is ready again. */
	private static final Map<UUID, Long> CHARGE_READY = new HashMap<>(), WAR_CRY_READY = new HashMap<>();
	/** Player → ticks left on a Charge under way. */
	private static final Map<UUID, Integer> CHARGING = new HashMap<>();
	private static final List<Bleed> BLEEDS = new ArrayList<>();
	/** While true, a blow is one of ours (a cleave, a shockwave, a bleed): it feeds no chain and strikes no finisher. */
	private static boolean striking;
	/** While true, the blow under way is a bleed's tick, not a blow anyone swung ({@link #bleedTick}). */
	private static boolean bleedTick;

	private CombatArts() {
	}

	public static void register() {
		PayloadTypeRegistry.serverboundPlay().register(Use.TYPE, Use.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Use.TYPE, (payload, context) -> gate(context.player(), () -> use(context.player(), payload.sneaking())));
		ServerLivingEntityEvents.AFTER_DAMAGE.register(CombatArts::landed);
		ServerTickEvents.END_SERVER_TICK.register(CombatArts::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			CHAINS.clear();
			SWING_CHARGE.clear();
			SWING_TICK.clear();
			CHARGE_READY.clear();
			WAR_CRY_READY.clear();
			CHARGING.clear();
			BLEEDS.clear();
		});
	}

	/** A player swings at something (from {@code Player.attack}, so Better Combat's swings count too): how charged it was. */
	public static void swing(Player player) {
		if (player instanceof ServerPlayer sp) {
			SWING_CHARGE.put(sp.getUUID(), sp.getAttackStrengthScale(0.5F));
			SWING_TICK.put(sp.getUUID(), sp.level().getGameTime());
		}
	}

	/** Whether {@code sp}'s blow landing at {@code now} is a full-strength one (its swing that tick charged at least {@link #FULL_STRENGTH}). */
	public static boolean fullStrength(ServerPlayer sp, long now) {
		return SWING_TICK.getOrDefault(sp.getUUID(), -1L) == now && SWING_CHARGE.getOrDefault(sp.getUUID(), 0.0F) >= FULL_STRENGTH;
	}

	/** (0.7.102) Whether a blow under way is one of ours (a cleave, a bleed, a leap: {@link #strike}), not a swing. */
	public static boolean striking() {
		return striking;
	}

	/** Whether the blow under way is a bleed's tick (a bleed must not feed what a blow does, such as another bleed). */
	public static boolean bleedTick() {
		return bleedTick;
	}

	/** A player's own melee blow (not one of ours), or null. */
	private static ServerPlayer melee(DamageSource source) {
		return !striking && source.getEntity() instanceof ServerPlayer sp && source.getDirectEntity() == sp && source.is(DamageTypes.PLAYER_ATTACK)
			&& !sp.isSpectator() ? sp : null;
	}

	/** How many links {@code chain} has at {@code now}, or 0 if it has run out. */
	private static int links(Chain chain, long now) {
		return now - chain.last <= CHAIN_TICKS ? chain.links : 0;
	}

	/** (0.7.381) Ticks since {@code player}'s last landed blow kept a chain going, or {@link Long#MAX_VALUE} if they have no chain running (Form Cancels). */
	public static long sinceLanded(ServerPlayer player) {
		Chain chain = CHAINS.get(player.getUUID());
		long since = chain == null ? Long.MAX_VALUE : player.level().getGameTime() - chain.last;
		return since > CHAIN_TICKS ? Long.MAX_VALUE : since;
	}

	/** What a blow deals, from {@code amount} (from LivingEntity.hurtServer): Momentum. */
	public static float dealt(LivingEntity target, DamageSource source, float amount) {
		ServerPlayer sp = melee(source);
		if (sp == null || target == sp) {
			return amount;
		}
		Skills.Progress p = Skills.of(sp);
		if (p.rank(Skills.Perk.MOMENTUM) == 0 && p.rank(Skills.Perk.EARTHSPLITTER) == 0
			&& p.rank(Skills.Perk.REND) == 0 && p.rank(Skills.Perk.BLADESTORM) == 0) {
			return amount;
		}
		long now = sp.level().getGameTime();
		Chain chain = CHAINS.computeIfAbsent(sp.getUUID(), id -> new Chain());
		int before = links(chain, now);
		// (a sweep that hits several is still one link: the first blow this tick already counted it)
		int link = chain.linkTick == now ? before : before + 1;
		int built = Math.min(MOMENTUM_LINKS, link - 1);
		float factor = 1.0F + MOMENTUM * p.rank(Skills.Perk.MOMENTUM) * built;
		if (chain.finisherTick != now && link % FINISHER_LINK == 0 && fullStrength(sp, now)) {
			chain.finisherTick = now;
			chain.execute = false;
		}
		return amount * factor;
	}

	/** A blow landed: the chain grows, and a finisher, Cleave or Bladestorm strikes. */
	private static void landed(LivingEntity target, DamageSource source, float baseDamage, float damageTaken, boolean blocked) {
		ServerPlayer sp = melee(source);
		if (sp == null || target == sp || damageTaken <= 0.0F || !(sp.level() instanceof ServerLevel level)) {
			return;
		}
		Skills.Progress p = Skills.of(sp);
		long now = level.getGameTime();
		Chain chain = CHAINS.computeIfAbsent(sp.getUUID(), id -> new Chain());
		boolean newLink = chain.linkTick != now;
		if (newLink) {
			chain.links = links(chain, now) + 1;
			chain.linkTick = now;
			chain.last = now;
			// (0.7.381) the chain counter by the crosshair ({@code forms.Forms}) shows the links now, in place of the old "Combo xN" line
			com.jaymoskingdoms.forms.Forms.chained(sp, chain.links);
			// (class trees) Etched Blade: a free sigil now and then off an imbued blade
			Sigils.linked(sp, chain.links);
		}
		boolean full = fullStrength(sp, now);
		if (newLink && full && p.rank(Skills.Perk.CLEAVE) > 0) {
			float share = CLEAVE * p.rank(Skills.Perk.CLEAVE);
			int n = 0;
			for (LivingEntity foe : foes(level, sp, target.getBoundingBox().inflate(CLEAVE_REACH))) {
				if (foe != target && n++ < CLEAVE_FOES) {
					strike(level, sp, foe, damageTaken * share);
					level.sendParticles(ParticleTypes.SWEEP_ATTACK, foe.getX(), foe.getY(0.5), foe.getZ(), 1, 0.0, 0.0, 0.0, 0.0);
				}
			}
		}
		if (chain.finisherTick == now && chain.finishedTick != now) {
			chain.finishedTick = now;
			finisher(level, sp, p, target, damageTaken, chain.execute);
		}
		if (newLink && full && p.rank(Skills.Perk.BLADESTORM) > 0 && chain.links % BLADESTORM_LINK == 0) {
			bladestorm(level, sp, target, damageTaken);
		}
	}

	/** The finisher for the weapon in hand. */
	private static void finisher(ServerLevel level, ServerPlayer sp, Skills.Progress p, LivingEntity target, float dealt, boolean executed) {
		ItemStack weapon = HiddenBlade.weapon(sp);
		if (executed) {
			level.sendParticles(ParticleTypes.CRIT, target.getX(), target.getY(0.6), target.getZ(), 20, 0.3, 0.4, 0.3, 0.3);
			level.playSound(null, target.getX(), target.getY(), target.getZ(), SoundEvents.PLAYER_ATTACK_CRIT, SoundSource.PLAYERS, 1.0F, 0.6F);
			sp.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.combo.executioner").withStyle(ChatFormatting.DARK_RED));
		}
		if (heavy(weapon) && p.rank(Skills.Perk.EARTHSPLITTER) > 0) {
			earthsplitter(level, sp, target, dealt);
		} else if (blade(weapon) && p.rank(Skills.Perk.REND) > 0 && target.isAlive()) {
			BLEEDS.removeIf(b -> b.target() == target);
			BLEEDS.add(new Bleed(target, sp.getUUID(), new int[] {REND_SECONDS * 20}));
			level.sendParticles(PowersCompat.blood(BLOOD, 1.2F), target.getX(), target.getY(0.6), target.getZ(), 16, 0.3, 0.3, 0.3, 0.0);
			level.playSound(null, target.getX(), target.getY(), target.getZ(), SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 0.8F, 0.6F);
			if (!executed) {
				sp.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.combo.rend").withStyle(ChatFormatting.RED));
			}
		}
	}

	/**
	 * (0.7.383) Sets {@code target} bleeding as Rend does (a claw's rake, say): {@link #REND_DAMAGE} a second for
	 * {@code seconds}, in {@code sp}'s name, replacing a bleed already on it.
	 */
	public static void bleed(ServerLevel level, ServerPlayer sp, LivingEntity target, int seconds) {
		if (!target.isAlive() || seconds <= 0) {
			return;
		}
		BLEEDS.removeIf(b -> b.target() == target);
		BLEEDS.add(new Bleed(target, sp.getUUID(), new int[] {seconds * 20}));
		level.sendParticles(PowersCompat.blood(BLOOD, 1.2F), target.getX(), target.getY(0.6), target.getZ(), 16, 0.3, 0.3, 0.3, 0.0);
		level.playSound(null, target.getX(), target.getY(), target.getZ(), SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 0.8F, 0.6F);
	}

	/** Axes, maces, two-handed and blunt weapons. */
	public static boolean heavy(ItemStack weapon) {
		return weapon.is(ItemTags.AXES) || weapon.is(Items.MACE) || weapon.is(ClassPerks.TWO_HANDED) || weapon.is(ClassPerks.BLUDGEONS);
	}

	/** Swords, knives and spears. */
	public static boolean blade(ItemStack weapon) {
		return weapon.is(ItemTags.SWORDS) || weapon.is(ItemTags.SPEARS) || weapon.is(ClassPerks.LIGHT_BLADES);
	}

	private static void earthsplitter(ServerLevel level, ServerPlayer sp, LivingEntity target, float dealt) {
		BlockState ground = level.getBlockState(target.blockPosition().below());
		if (!ground.isAir()) {
			level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, ground), target.getX(), target.getY() + 0.1, target.getZ(), 60,
				EARTHSPLITTER_REACH / 2, 0.1, EARTHSPLITTER_REACH / 2, 0.15);
		}
		level.sendParticles(ParticleTypes.DUST_PLUME, target.getX(), target.getY() + 0.1, target.getZ(), 30, EARTHSPLITTER_REACH / 2, 0.1, EARTHSPLITTER_REACH / 2, 0.05);
		level.playSound(null, target.getX(), target.getY(), target.getZ(), SoundEvents.MACE_SMASH_GROUND_HEAVY, SoundSource.PLAYERS, 1.0F, 0.8F);
		for (LivingEntity foe : foes(level, sp, target.getBoundingBox().inflate(EARTHSPLITTER_REACH, 1.0, EARTHSPLITTER_REACH))) {
			if (foe != target) {
				strike(level, sp, foe, dealt * EARTHSPLITTER_SHARE);
			}
			Vec3 out = foe.position().subtract(target.position()).multiply(1.0, 0.0, 1.0);
			Vec3 push = out.lengthSqr() < 1.0E-4 ? Vec3.ZERO : out.normalize().scale(0.3);
			foe.setDeltaMovement(foe.getDeltaMovement().add(push.x, EARTHSPLITTER_LIFT, push.z));
			foe.needsSync = true;
		}
		sp.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.combo.earthsplitter").withStyle(ChatFormatting.GOLD));
	}

	private static void bladestorm(ServerLevel level, ServerPlayer sp, LivingEntity target, float dealt) {
		for (int i = 0; i < 8; i++) {
			double a = Math.PI * 2 * i / 8;
			level.sendParticles(ParticleTypes.SWEEP_ATTACK, sp.getX() + Math.cos(a) * 1.8, sp.getY(0.6), sp.getZ() + Math.sin(a) * 1.8, 1, 0.0, 0.0, 0.0, 0.0);
		}
		level.playSound(null, sp.getX(), sp.getY(), sp.getZ(), SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 1.0F, 0.7F);
		level.playSound(null, sp.getX(), sp.getY(), sp.getZ(), SoundEvents.PLAYER_ATTACK_STRONG, SoundSource.PLAYERS, 1.0F, 0.8F);
		for (LivingEntity foe : foes(level, sp, sp.getBoundingBox().inflate(BLADESTORM_REACH, 1.0, BLADESTORM_REACH))) {
			if (foe != target) {
				strike(level, sp, foe, dealt * BLADESTORM_SHARE);
			}
		}
		sp.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.combo.bladestorm").withStyle(ChatFormatting.GOLD));
	}

	/**
	 * The foes in {@code box}: monsters, and anything whose target is {@code player}. Never another player, and never a
	 * bystander, so area blows don't drag townsfolk or friends into it.
	 */
	public static List<LivingEntity> foes(ServerLevel level, ServerPlayer player, AABB box) {
		return level.getEntitiesOfClass(LivingEntity.class, box, e -> e != player && e.isAlive() && !(e instanceof Player)
			&& (e instanceof Enemy || e instanceof Mob mob && mob.getTarget() == player));
	}

	/**
	 * One of our own blows: counted as {@code player}'s, but not as a link in their chain, and through the hurt cooldown.
	 * Locked on (Powers' lock-on), it lands only on the locked foe, unless a flail or the chain axe is in hand
	 * ({@link #strikesOnly}).
	 */
	public static void strike(ServerLevel level, ServerPlayer player, LivingEntity target, float amount) {
		if (amount <= 0.0F || !target.isAlive() || !strikesOnly(player, target)) {
			return;
		}
		striking = true;
		try {
			target.damageCooldownTime = 0;
			target.hurtServer(level, player.damageSources().playerAttack(player), amount);
		} finally {
			striking = false;
		}
	}

	/**
	 * Andy (2026-11-27): locked on, attacks hit only the locked foe, "with the exception of flails and chain axe, as they
	 * swing in a wide area regardless". Whether {@code player}'s blow may land on {@code target}: not locked on, a flail or
	 * the chain axe in hand, or {@code target} is the locked foe.
	 */
	public static boolean strikesOnly(ServerPlayer player, LivingEntity target) {
		LivingEntity lock = PowersCompat.lockTarget(player);
		return lock == null || target == lock || wide(player.getMainHandItem());
	}

	/** A flail (Balkon's, by id) or Powers' chain axe: they sweep wide whatever the lock. */
	public static boolean wide(net.minecraft.world.item.ItemStack held) {
		if (held.isEmpty()) {
			return false;
		}
		net.minecraft.resources.Identifier id = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(held.getItem());
		return id.getNamespace().equals("weaponmod") && id.getPath().startsWith("flail") || id.toString().equals("jaymospowers:chain_axe");
	}

	// ---- active skills ---------------------------------------------------------------------------------------------

	/** The {@code Y} key: Charge, or War Cry (sneaking, or when it's the only one known). */
	/** Powers' {@code Fighting.giveWay}, by reflection (null: not found). */
	private static java.lang.reflect.@org.jspecify.annotations.Nullable Method giveWay;
	private static boolean giveWayLooked;

	/** A string's blow under way for {@code sp} (Powers' fight, {@code combat.Fighting}) gives way at once, so a move made now plays clean. */
	public static void comboClashGiveWay(ServerPlayer sp) {
		if (!giveWayLooked) {
			giveWayLooked = true;
			try {
				giveWay = Class.forName("com.jaymospowers.combat.Fighting").getMethod("giveWay", ServerPlayer.class);
			} catch (ReflectiveOperationException | LinkageError e) {
				JaymosKingdoms.LOGGER.warn("Couldn't reach Powers' giveWay; combat arts won't cut strings short", e);
			}
		}
		if (giveWay == null) {
			return;
		}
		try {
			giveWay.invoke(null, sp);
		} catch (ReflectiveOperationException | RuntimeException e) {
			giveWay = null;
		}
	}

	static void use(ServerPlayer sp, boolean sneaking) {
		if (!(sp.level() instanceof ServerLevel level) || sp.isSpectator() || !sp.isAlive()) {
			return;
		}
		// (Andy, 2026-11-28: "ways to cancel your string into combos using moves") a combat art cuts a string short
		comboClashGiveWay(sp);
		// (0.7.550) a spear out pinning a foe: the tap tugs it back (its forms are on the skill bar, so there's no stance to tap in)
		if (com.jaymoskingdoms.forms.Forms.tug(sp)) {
			return;
		}
		boolean charge = Skills.rank(sp, Skills.Perk.CHARGE) > 0, cry = Skills.rank(sp, Skills.Perk.WAR_CRY) > 0;
		// with a shield in hand, Y throws it (sneak still roars)
		if (ShieldThrow.wanted(sp) && !(sneaking && cry)) {
			ShieldThrow.use(level, sp);
			return;
		}
		if (!charge && !cry) {
			sp.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.combat_art.none").withStyle(ChatFormatting.GRAY));
			return;
		}
		go(level, sp, cry && (sneaking || !charge));
	}

	/** War Cry or Charge, if it's ready: true if it went. */
	private static boolean go(ServerLevel level, ServerPlayer sp, boolean cry) {
		long now = level.getGameTime();
		if (cry) {
			if (ready(sp, WAR_CRY_READY, now, "war_cry")) {
				warCry(level, sp);
				WAR_CRY_READY.put(sp.getUUID(), now + linked(sp, WAR_CRY_COOLDOWN));
				return true;
			}
			return false;
		}
		if (!ready(sp, CHARGE_READY, now, "charge") || sp.isPassenger() || sp.isFallFlying()) {
			return false;
		}
		Vec3 look = sp.getLookAngle().multiply(1.0, 0.0, 1.0);
		if (look.lengthSqr() < 1.0E-4) {
			return false;
		}
		look = look.normalize();
		sp.setDeltaMovement(look.x * CHARGE_SPEED, CHARGE_LIFT, look.z * CHARGE_SPEED);
		sp.needsSync = true;
		sp.syncVelocity = true;
		sp.causeFoodExhaustion(CHARGE_HUNGER);
		CHARGING.put(sp.getUUID(), CHARGE_TICKS);
		CHARGE_READY.put(sp.getUUID(), now + linked(sp, CHARGE_COOLDOWN));
		level.playSound(null, sp.getX(), sp.getY(), sp.getZ(), SoundEvents.PLAYER_ATTACK_KNOCKBACK, SoundSource.PLAYERS, 1.0F, 0.6F);
		return true;
	}

	/** Whether {@code sp} has learnt War Cry ({@code cry}) or Charge: Powers' string editor asks, by reflection. */
	public static boolean knows(ServerPlayer sp, boolean cry) {
		return Skills.rank(sp, cry ? Skills.Perk.WAR_CRY : Skills.Perk.CHARGE) > 0;
	}

	/** Powers' strings throw an art from a string's place (by reflection): true if it went. */
	public static boolean art(ServerPlayer sp, boolean cry) {
		if (!(sp.level() instanceof ServerLevel level) || sp.isSpectator() || !sp.isAlive() || !knows(sp, cry)) {
			return false;
		}
		return go(level, sp, cry);
	}

	private static java.lang.reflect.Method linksGate, linksCooldown;
	private static boolean linksLooked;

	private static void lookLinks() {
		if (linksLooked) {
			return;
		}
		linksLooked = true;
		try {
			Class<?> links = Class.forName("com.jaymospowers.combat.strings.AbilityLinks");
			linksGate = links.getMethod("links", ServerPlayer.class, boolean.class, Runnable.class);
			linksCooldown = links.getMethod("cooldown", ServerPlayer.class, int.class);
		} catch (ReflectiveOperationException | LinkageError e) {
			// Powers without its strings: the arts go straight away, as before
		}
	}

	/** The Y key through Powers' string gate: linked off a blow's recovery, or after it, never through it. */
	private static void gate(ServerPlayer sp, Runnable run) {
		lookLinks();
		if (linksGate != null) {
			try {
				linksGate.invoke(null, sp, true, run);
				return;
			} catch (ReflectiveOperationException e) {
				linksGate = null;
			}
		}
		run.run();
	}

	/** An art's cooldown, told to Powers' strings (so a linked art is marked gone). */
	private static int linked(ServerPlayer sp, int ticks) {
		lookLinks();
		if (linksCooldown != null) {
			try {
				return (int) linksCooldown.invoke(null, sp, ticks);
			} catch (ReflectiveOperationException e) {
				linksCooldown = null;
			}
		}
		return ticks;
	}

	/** Whether {@code player}'s art is ready; if not, says how long it has to go. */
	private static boolean ready(ServerPlayer player, Map<UUID, Long> readyAt, long now, String art) {
		long left = readyAt.getOrDefault(player.getUUID(), 0L) - now;
		if (left <= 0) {
			return true;
		}
		player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.combat_art.wait",
			Component.translatable("skill.jaymoskingdoms.perk." + art), (left + 19) / 20).withStyle(ChatFormatting.GRAY));
		return false;
	}

	private static void warCry(ServerLevel level, ServerPlayer sp) {
		level.playSound(null, sp.getX(), sp.getY(), sp.getZ(), SoundEvents.RAVAGER_ROAR, SoundSource.PLAYERS, 1.2F, 1.3F);
		level.sendParticles(ParticleTypes.POOF, sp.getX(), sp.getY(0.5), sp.getZ(), 30, 1.5, 0.3, 1.5, 0.05);
		sp.causeFoodExhaustion(WAR_CRY_HUNGER);
		AABB box = sp.getBoundingBox().inflate(WAR_CRY_REACH, 3.0, WAR_CRY_REACH);
		for (LivingEntity foe : foes(level, sp, box)) {
			foe.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, WAR_CRY_COWED, 0), sp);
			foe.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, WAR_CRY_COWED, 1), sp);
			level.sendParticles(ParticleTypes.ANGRY_VILLAGER, foe.getX(), foe.getY(1.0) + 0.3, foe.getZ(), 2, 0.2, 0.1, 0.2, 0.0);
		}
		sp.addEffect(new MobEffectInstance(MobEffects.STRENGTH, WAR_CRY_BOLD, 0), sp);
		for (ServerPlayer friend : level.getEntitiesOfClass(ServerPlayer.class, box, e -> e != sp && e.isAlive() && !e.isSpectator())) {
			friend.addEffect(new MobEffectInstance(MobEffects.STRENGTH, WAR_CRY_BOLD, 0), sp);
		}
		sp.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.combat_art.war_cry").withStyle(ChatFormatting.GOLD));
	}

	private static void tick(MinecraftServer server) {
		// charges under way: the first foe in the way takes the blow
		for (Iterator<Map.Entry<UUID, Integer>> it = CHARGING.entrySet().iterator(); it.hasNext(); ) {
			Map.Entry<UUID, Integer> e = it.next();
			ServerPlayer sp = server.getPlayerList().getPlayer(e.getKey());
			if (sp == null || !sp.isAlive() || !(sp.level() instanceof ServerLevel level)) {
				it.remove();
				continue;
			}
			level.sendParticles(ParticleTypes.CLOUD, sp.getX(), sp.getY() + 0.1, sp.getZ(), 2, 0.2, 0.0, 0.2, 0.0);
			List<LivingEntity> hit = foes(level, sp, sp.getBoundingBox().inflate(0.8));
			if (!hit.isEmpty()) {
				LivingEntity foe = hit.get(0);
				Vec3 dir = sp.getKnownMovement().multiply(1.0, 0.0, 1.0);
				dir = dir.lengthSqr() < 1.0E-4 ? sp.getLookAngle().multiply(1.0, 0.0, 1.0) : dir;
				strike(level, sp, foe, (float) sp.getAttributeValue(Attributes.ATTACK_DAMAGE) * CHARGE_DAMAGE);
				Vec3 shove = dir.normalize().scale(CHARGE_SHOVE);
				foe.setDeltaMovement(foe.getDeltaMovement().add(shove.x, CHARGE_SHOVE_UP, shove.z));
				foe.needsSync = true;
				foe.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, CHARGE_STUN_TICKS, 3), sp);
				sp.setDeltaMovement(sp.getKnownMovement().multiply(0.2, 1.0, 0.2));
				sp.needsSync = true;
				sp.syncVelocity = true;
				level.playSound(null, foe.getX(), foe.getY(), foe.getZ(), SoundEvents.PLAYER_ATTACK_STRONG, SoundSource.PLAYERS, 1.0F, 0.7F);
				level.sendParticles(ParticleTypes.CRIT, foe.getX(), foe.getY(0.5), foe.getZ(), 12, 0.3, 0.3, 0.3, 0.2);
				it.remove();
				continue;
			}
			if (e.getValue() <= 1 || sp.horizontalCollision) {
				it.remove();
			} else {
				e.setValue(e.getValue() - 1);
				// (kept up against the ground's drag, and steered by where you look)
				Vec3 look = sp.getLookAngle().multiply(1.0, 0.0, 1.0);
				if (look.lengthSqr() > 1.0E-4) {
					look = look.normalize().scale(CHARGE_SPEED);
					// (and falling as anyone falls: a charge off a ledge drops)
					sp.setDeltaMovement(look.x, sp.getDeltaMovement().y - CHARGE_FALL, look.z);
					sp.needsSync = true;
					sp.syncVelocity = true;
				}
			}
		}
		// Rend: bleeding once a second
		for (Iterator<Bleed> it = BLEEDS.iterator(); it.hasNext(); ) {
			Bleed b = it.next();
			LivingEntity target = b.target();
			ServerPlayer by = server.getPlayerList().getPlayer(b.by());
			if (!target.isAlive() || target.isRemoved() || by == null || !(target.level() instanceof ServerLevel level) || --b.left()[0] <= 0) {
				it.remove();
				continue;
			}
			if (b.left()[0] % 20 == 0) {
				bleedTick = true;
				try {
					strike(level, by, target, REND_DAMAGE);
				} finally {
					bleedTick = false;
				}
				level.sendParticles(PowersCompat.blood(BLOOD, 1.0F), target.getX(), target.getY(0.5), target.getZ(), 6, 0.25, 0.3, 0.25, 0.0);
			}
		}
	}
}

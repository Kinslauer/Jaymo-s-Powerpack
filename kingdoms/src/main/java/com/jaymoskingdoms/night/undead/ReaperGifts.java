package com.jaymoskingdoms.night.undead;

import com.jaymoskingdoms.ArtKeys;
import com.jaymoskingdoms.Fx;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.Mana;
import com.jaymoskingdoms.Necromancy;
import com.jaymoskingdoms.PowersCompat;
import com.jaymoskingdoms.SoulArts;
import com.jaymoskingdoms.blossomland.Unburied;
import com.jaymoskingdoms.bosses.Legendary;
import com.jaymoskingdoms.forms.FriendlyBouts;
import com.jaymoskingdoms.graveyard.entities.LichEntity;
import com.jaymoskingdoms.graveyard.init.TGEntities;
import com.jaymoskingdoms.harvest.HarvestLich;
import com.jaymoskingdoms.inhabitants.RaidKing;
import com.jaymoskingdoms.player.skills.BarAbilities;
import com.jaymoskingdoms.player.training.TrainingPartners;
import com.jaymoskingdoms.soulslike.FrenziedShade;
import com.jaymoskingdoms.spirits.ReaperStand;
import com.jaymoskingdoms.spirits.SpiritStance;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.function.BiPredicate;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * What the Reaper takes from the dead (Andy, 2027-01-01: Dark Scythe's moves go to the Reaper, and "each move should be gained from
 * killing an enemy in world"; the enemies are his picks). Its keeper lands the killing blow on the right enemy, by their own hand, by the
 * Reaper's or by one of their risen, and the Reaper has that enemy's move from then on. A kill before the Reaper came counts for nothing.
 * <table>
 * <tr><td>{@link #RUSH} Grave Rush</td><td>the small Reapers of the dark forests</td></tr>
 * <tr><td>{@link #THROW} Thrown Scythe</td><td>the Harvest Lich</td></tr>
 * <tr><td>{@link #WITHER} Withering Sweep</td><td>a wither skeleton</td></tr>
 * <tr><td>{@link #MARK} Death's Mark</td><td>the Headless Rider</td></tr>
 * <tr><td>{@link #SHADE} Shade</td><td>the Frenzied Shade, or anyone with the Smoke power</td></tr>
 * <tr><td>{@link #SOUL} A Soul for Yours</td><td>Halvard the Hollow</td></tr>
 * <tr><td>{@link #HANDS} Bone Hands</td><td>a ghoul</td></tr>
 * <tr><td>{@link #RISEN} The Risen</td><td>the Skeleton Lord</td></tr>
 * <tr><td>{@link #GIANT} The Giant</td><td>the Unburied</td></tr>
 * <tr><td>{@link #HOUR} The Last Hour</td><td>the Raid-King</td></tr>
 * <tr><td>{@link #PEACE} Monsters Hold Back</td><td>the Corrupted Champion</td></tr>
 * </table>
 * {@link #TERROR} is won from nobody: villagers run from a Reaper that is out to fight ("this should happen when you have the death spirit
 * active"), so from its Reach on, in every stance but the work stance.
 * <p>
 * All but the sweep, the mark and the soul are done by the Dark Scythe mod's own code ({@code com.wope.darkscythe.Lent}), reached through
 * the object share, so without that mod in the pack none of those is offered. They need the Reaper grown to its Reach, as its hands do.
 */
public final class ReaperGifts {
	public static final String RUSH = "rush", THROW = "throw", WITHER = "wither", MARK = "mark", SHADE = "shade", SOUL = "soul", HANDS = "hands",
		RISEN = "risen", GIANT = "giant", HOUR = "hour", PEACE = "peace", TERROR = "terror";

	/** A move: what it costs (mana), how long it waits (ticks), whether it's one you do, and whose death wins it. */
	private record Gift(float mana, int rest, boolean use, Predicate<LivingEntity> from) {
	}

	/** Every move that is won by a kill, in the order of Andy's picks. */
	private static final Map<String, Gift> GIFTS = new LinkedHashMap<>();
	/** {@link #WITHER}: how long it blinds and withers (ticks), the share of a cut that heals you, and the most it heals (two hearts). */
	static final int WITHER_TICKS = 240;
	static final float WITHER_DRINKS = 0.25F, WITHER_MOST = 4.0F;
	/** {@link #SOUL}: the souls a saved life costs, the health it leaves you, and the wait before the next (ticks). */
	static final int SOUL_COST = 100, SOUL_REST = 20 * 30;
	static final float SOUL_HEALTH = 10.0F;

	static {
		GIFTS.put(RUSH, new Gift(8.0F, 20 * 7, true, e -> e.getType() == TGEntities.REAPER.get()));
		GIFTS.put(THROW, new Gift(10.0F, 20 * 6, true, e -> e instanceof HarvestLich));
		GIFTS.put(WITHER, new Gift(0.0F, 0, false, e -> e.getType() == EntityTypes.WITHER_SKELETON));
		GIFTS.put(MARK, new Gift(0.0F, 0, false, e -> e.entityTags().contains(HeadlessRider.TAG)));
		GIFTS.put(SHADE, new Gift(15.0F, 20 * 12, true, e -> e instanceof FrenziedShade || smoke(e)));
		GIFTS.put(SOUL, new Gift(0.0F, 0, false, e -> e instanceof GreatNecromancer));
		GIFTS.put(HANDS, new Gift(18.0F, 20 * 16, true, e -> e.getType() == TGEntities.GHOUL.get()));
		GIFTS.put(RISEN, new Gift(30.0F, 20 * 90, true, e -> e instanceof SkeletonLord));
		GIFTS.put(GIANT, new Gift(45.0F, 20 * 300, true, e -> e instanceof Unburied));
		GIFTS.put(HOUR, new Gift(20.0F, 0, true, e -> e instanceof RaidKing));
		GIFTS.put(PEACE, new Gift(0.0F, 0, false, e -> e instanceof LichEntity));
	}

	/** The moves a keeper's Reaper has taken. Saved, kept through death; sent to its keeper alone (the skull over the weak is drawn there). */
	static final AttachmentType<List<String>> TAKEN = AttachmentRegistry.create(JaymosKingdoms.id("reaper_gifts"),
		b -> b.persistent(Codec.STRING.listOf()).copyOnDeath().syncWith(ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list()), AttachmentSyncPredicate.targetOnly()));

	private static final Map<UUID, Map<String, Long>> READY = new HashMap<>();
	/** Keepers holding the hands' key, aiming. */
	private static final Set<UUID> AIMING = new HashSet<>();
	/** Who bore a keeper's mark as their blow came in, and when: it takes them once the blow has landed. */
	private static final Map<LivingEntity, Long> MARKED = new WeakHashMap<>();
	private static boolean taking;

	private ReaperGifts() {
	}

	static void register() {
		var share = FabricLoader.getInstance().getObjectShare();
		share.put("jaymoskingdoms:reaper_has", (BiPredicate<LivingEntity, String>) (e, gift) -> e instanceof Player p && has(p, gift));
		share.put("jaymoskingdoms:reaper_spares", (BiPredicate<Player, LivingEntity>) ReaperGifts::spares);
		ServerLivingEntityEvents.AFTER_DAMAGE.register((victim, source, base, taken, blocked) -> {
			Long at = MARKED.remove(victim);
			if (!blocked && !taking && at != null && at == victim.level().getGameTime() && victim.isAlive() && victim.level() instanceof ServerLevel level
				&& source.getEntity() instanceof ServerPlayer keeper) {
				take(level, keeper, victim);
			}
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			READY.clear();
			AIMING.clear();
			MARKED.clear();
		});
	}

	// ---- reading (both sides) ------------------------------------------------------------------------------------------

	/** Whether the Dark Scythe mod is there to do them. */
	static boolean there() {
		return FabricLoader.getInstance().getObjectShare().get("darkscythe:use") != null;
	}

	/** Every move that is won by a kill. */
	public static List<String> all() {
		return List.copyOf(GIFTS.keySet());
	}

	/** Whether {@code player}'s Reaper has taken {@code gift}, grown to use it or not. */
	public static boolean taken(Player player, String gift) {
		return player.getAttachedOrElse(TAKEN, List.of()).contains(gift);
	}

	/** Whether {@code player} has {@code gift} to use now: taken, and the Reaper at their side grown to its Reach. */
	public static boolean has(Player player, String gift) {
		if (!ReaperStand.out(player)) {
			return false;
		}
		return gift.equals(TERROR) ? SpiritStance.stance(player) != SpiritStance.WORK : taken(player, gift);
	}

	/** Whether {@code player} can do {@code gift} from the skill bar or the ] wheel. */
	public static boolean offered(Player player, String gift) {
		Gift g = GIFTS.get(gift);
		return g != null && g.use() && has(player, gift) && there();
	}

	/** One of a keeper's own, whom none of it touches. */
	private static boolean spares(Player player, LivingEntity e) {
		return Thralls.isThrall(e) || player instanceof ServerPlayer keeper && (ArtKeys.mine(keeper, e) || ReaperStand.spares(keeper, e));
	}

	private static boolean smoke(LivingEntity e) {
		return "smoke".equals(e instanceof Player p ? PowersCompat.power(p) : PowersCompat.gift(e));
	}

	// ---- winning them ----------------------------------------------------------------------------------------------------

	/** {@code dead} has died by {@code source}: whoever landed that blow has its move, if they carry a Reaper. */
	static void died(LivingEntity dead, DamageSource source) {
		if (!(dead.level() instanceof ServerLevel level) || !(killer(level, source) instanceof ServerPlayer keeper) || keeper == dead || !Reaper.has(keeper)) {
			return;
		}
		GIFTS.forEach((id, gift) -> {
			if (!taken(keeper, id) && gift.from().test(dead)) {
				win(keeper, id, dead.getName());
			}
		});
	}

	/** Whose killing blow it was: a player's own (the Reaper's blows are its keeper's), or a player's risen's. */
	private static @Nullable ServerPlayer killer(ServerLevel level, DamageSource source) {
		Entity by = source.getEntity();
		if (by instanceof ServerPlayer player) {
			return player;
		}
		UUID master = null;
		if (by != null && Thralls.tag(by) instanceof Thralls.Tag tag && tag.player()) {
			master = tag.master();
		} else if (by instanceof OwnableEntity servant && servant.getOwnerReference() != null
			&& BuiltInRegistries.ENTITY_TYPE.getKey(by.getType()).getNamespace().equals("darkscythe")) {
			master = servant.getOwnerReference().getUUID();
		}
		return master == null ? null : level.getServer().getPlayerList().getPlayer(master);
	}

	/** {@code keeper}'s Reaper takes {@code gift}. */
	static void win(ServerPlayer keeper, String gift, Component from) {
		List<String> now = new ArrayList<>(keeper.getAttachedOrElse(TAKEN, List.of()));
		now.add(gift);
		keeper.setAttached(TAKEN, List.copyOf(now));
		String key = "message.jaymoskingdoms.reaper.gift";
		Component name = Component.translatable(key + "." + gift).withStyle(s -> s.withColor(Reaper.RED));
		keeper.sendSystemMessage(Component.translatable(key, from, name).withStyle(s -> s.withItalic(true)));
		keeper.sendSystemMessage(Component.translatable(ReaperStand.out(keeper) ? key + "." + gift + ".how" : key + ".later")
			.withStyle(s -> s.withColor(0x9A8F98)));
		if (keeper.level() instanceof ServerLevel level) {
			level.sendParticles(ParticleTypes.SCULK_SOUL, keeper.getX(), keeper.getY() + 1.0, keeper.getZ(), 24, 0.5, 0.8, 0.5, 0.04);
			level.playSound(null, keeper.getX(), keeper.getY(), keeper.getZ(), SoundEvents.SOUL_ESCAPE.value(), SoundSource.PLAYERS, 1.5F, 0.6F);
			level.playSound(null, keeper.getX(), keeper.getY(), keeper.getZ(), SoundEvents.BELL_RESONATE, SoundSource.PLAYERS, 0.6F, 0.6F);
		}
		BarAbilities.refresh(keeper);
	}

	/** For the command: every move, none, or one more. False when there is no such move. */
	public static boolean set(ServerPlayer player, String which) {
		if (which.equals("none")) {
			player.removeAttached(TAKEN);
		} else if (which.equals("all")) {
			player.setAttached(TAKEN, all());
		} else if (!GIFTS.containsKey(which)) {
			return false;
		} else if (!taken(player, which)) {
			win(player, which, player.getName());
		}
		READY.remove(player.getUUID());
		BarAbilities.refresh(player);
		return true;
	}

	// ---- doing them --------------------------------------------------------------------------------------------------------

	/** {@code player} does {@code gift}: from the skill bar, or the ] wheel. */
	@SuppressWarnings("unchecked")
	public static void use(ServerPlayer player, String gift) {
		if (!offered(player, gift) || !ArtKeys.able(player)
			|| !(FabricLoader.getInstance().getObjectShare().get("darkscythe:use") instanceof BiPredicate<?, ?> does)) {
			return;
		}
		BiPredicate<ServerPlayer, String> act = (BiPredicate<ServerPlayer, String>) does;
		Gift g = GIFTS.get(gift);
		long now = player.level().getGameTime();
		if (gift.equals(SHADE) && is("darkscythe:shade", player)) {
			// out of the smoke with a cut all round, for nothing
			act.test(player, gift);
			Reaper.acted(player);
			return;
		}
		if (gift.equals(HOUR) && !is("darkscythe:giant", player)) {
			player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.reaper.gift.no_giant").withStyle(s -> s.withColor(Reaper.RED)));
			return;
		}
		Map<String, Long> ready = READY.computeIfAbsent(player.getUUID(), id -> new HashMap<>());
		long wait = ready.getOrDefault(gift, 0L) - now;
		if (wait > 0L && !player.isCreative()) {
			player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.restoration.cooldown",
				Component.translatable("message.jaymoskingdoms.reaper.gift." + gift), (wait + 19L) / 20L));
			return;
		}
		if (!Mana.canPay(player, g.mana())) {
			// (says why)
			Mana.pay(player, g.mana(), Mana.HARM);
			return;
		}
		if (!act.test(player, gift)) {
			return;
		}
		Mana.pay(player, g.mana(), Mana.HARM);
		ready.put(gift, now + g.rest());
		Reaper.acted(player);
		ReaperStand.art(player);
	}

	/** The hands' key, held to aim and let go to call them up. */
	public static void hands(ServerPlayer player, boolean down) {
		if (down) {
			AIMING.add(player.getUUID());
		} else if (AIMING.remove(player.getUUID())) {
			use(player, HANDS);
		}
	}

	/** What the Dark Scythe mod says of {@code player}: in the smoke, or their giant up. */
	@SuppressWarnings("unchecked")
	private static boolean is(String what, Player player) {
		return FabricLoader.getInstance().getObjectShare().get(what) instanceof Predicate<?> p && ((Predicate<Player>) p).test(player);
	}

	/** Every tick ({@link Reaper}'s): the ring where the hands would come up. */
	@SuppressWarnings("unchecked")
	static void tick(MinecraftServer server) {
		if (AIMING.isEmpty() || server.getTickCount() % 4 != 0) {
			return;
		}
		AIMING.removeIf(id -> {
			ServerPlayer player = server.getPlayerList().getPlayer(id);
			if (player == null || !offered(player, HANDS) || !ArtKeys.able(player)) {
				return true;
			}
			if (player.level() instanceof ServerLevel level
				&& FabricLoader.getInstance().getObjectShare().get("darkscythe:aims") instanceof Function<?, ?> f) {
				Vec3 at = ((Function<ServerPlayer, Vec3>) f).apply(player);
				Fx.sigil(level, at.add(0.0, 0.06, 0.0), 4.5F, Reaper.RED, 6);
			}
			return false;
		});
	}

	// ---- the sweep, the mark and the soul ------------------------------------------------------------------------------------

	/** The Reap has cut {@code target} ({@code first}: the first of this sweep, which is what heals): it is blinded and withers. */
	static void reaped(ServerPlayer keeper, LivingEntity target, float cut, boolean first) {
		if (!has(keeper, WITHER)) {
			return;
		}
		if (target.isAlive()) {
			target.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, WITHER_TICKS, 0), keeper);
			target.addEffect(new MobEffectInstance(MobEffects.WITHER, WITHER_TICKS, 0), keeper);
		}
		if (first) {
			keeper.heal(Math.min(WITHER_MOST, cut * WITHER_DRINKS));
		}
	}

	/** A blow by {@code source} is coming in on {@code victim} ({@link Reaper#dealt}): if their keeper's skull burns over them, it is their last. */
	@SuppressWarnings("unchecked")
	static void touched(LivingEntity victim, DamageSource source) {
		if (!taking && source.getEntity() instanceof ServerPlayer keeper && has(keeper, MARK)
			&& FabricLoader.getInstance().getObjectShare().get("darkscythe:marked") instanceof BiPredicate<?, ?> marked
			&& ((BiPredicate<Player, LivingEntity>) marked).test(keeper, victim) && !Legendary.boss(victim)
			&& !FriendlyBouts.between(keeper, victim) && !TrainingPartners.active(keeper, victim)) {
			MARKED.put(victim, victim.level().getGameTime());
		}
	}

	/** The mark comes down: {@code victim} dies of it, a person too (Andy's pick: "It kills people outright"). Nobody is only downed by it. */
	@SuppressWarnings("unchecked")
	private static void take(ServerLevel level, ServerPlayer keeper, LivingEntity victim) {
		taking = true;
		try {
			if (FabricLoader.getInstance().getObjectShare().get("darkscythe:taken") instanceof Consumer<?> shows) {
				((Consumer<LivingEntity>) shows).accept(victim);
			}
			ReaperStand.seen(keeper, victim, ReaperStand.SEEN_TICKS);
			Reaper.acted(keeper);
			if (!Necromancy.execute(level, victim, keeper) || victim.isAlive()) {
				victim.damageCooldownTime = 0;
				victim.hurtServer(level, level.damageSources().indirectMagic(keeper, keeper), Float.MAX_VALUE);
			}
		} finally {
			taking = false;
		}
	}

	/** A killing blow on {@code player} ({@link Reaper}'s, after the one it refuses each day): {@link #SOUL_COST} souls go in their place. True if they did. */
	public static boolean spared(ServerPlayer player, DamageSource source) {
		if (source.is(DamageTypeTags.BYPASSES_INVULNERABILITY) || !has(player, SOUL) || SoulArts.souls(player) < SOUL_COST) {
			return false;
		}
		Map<String, Long> ready = READY.computeIfAbsent(player.getUUID(), id -> new HashMap<>());
		long now = player.level().getGameTime();
		if (now < ready.getOrDefault(SOUL, 0L)) {
			return false;
		}
		ready.put(SOUL, now + SOUL_REST);
		SoulArts.spend(player, SOUL_COST);
		player.setHealth(Math.min(player.getMaxHealth(), SOUL_HEALTH));
		player.clearFire();
		player.damageCooldownTime = 40;
		if (player.level() instanceof ServerLevel level) {
			level.sendParticles(ParticleTypes.SOUL, player.getX(), player.getY() + 1.0, player.getZ(), 40, 0.5, 0.8, 0.5, 0.08);
			level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, player.getX(), player.getY() + 1.0, player.getZ(), 40, 0.3, 0.6, 0.3, 0.12);
			level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.TOTEM_USE, SoundSource.PLAYERS, 0.8F, 0.6F);
		}
		player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.reaper.gift.spared", SOUL_COST, SoulArts.souls(player))
			.withStyle(s -> s.withColor(Reaper.RED)));
		return true;
	}
}

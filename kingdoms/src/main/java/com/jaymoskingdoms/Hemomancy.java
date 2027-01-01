package com.jaymoskingdoms;

import com.jaymoskingdoms.player.skills.Classes.PlayerClass;
import com.jaymoskingdoms.night.undead.Thralls;
import com.jaymoskingdoms.night.vampires.BloodFever;
import com.jaymoskingdoms.night.vampires.BloodRequests;
import com.jaymoskingdoms.night.vampires.BloodTaste;
import com.jaymoskingdoms.night.vampires.VampireBlood;
import com.jaymoskingdoms.night.vampires.VampirePlayers;
import com.jaymoskingdoms.player.faith.PatronChampion;
import com.jaymoskingdoms.player.gear.WornGear;
import com.jaymoskingdoms.player.skills.Classes;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

/**
 * (0.7.231) Blood magic, the ninth Sorcerer element ({@link ForbiddenArts}). It's paid in blood, not mana: first from
 * the blood it has drunk ({@link #pool}), then from the caster's own health; casting too deep opens a cut on them (Jaymo's
 * Powers' wounds). It feeds on the bleeding and bursts their cuts.
 * <ul>
 * <li><b>The Blood Sorcerer:</b> {@code J} imbues their blade (four health), and every blow it lands opens a cut; a burst
 * bursts every cut on it at once. <b>Drink the bleeding:</b> anything bleeding near them feeds their pool. Sneak and
 * {@code J}: at the bleeding, <b>Blood Grip</b> (dragged to you, a mob's weapon torn from its hand, a player weakened);
 * at the living, a blood bolt that opens a cut; at nothing, <b>Hemorrhage</b> (every cut round you bursts). Bleeding
 * hurts them half as much ({@link ClassPerks}).</li>
 * <li><b>Spells</b> for scrolls and staffs ({@link Arcana#cast}; a staff casts them for blood too): <b>Hemorrhage</b>,
 * <b>Blood Grip</b>, and <b>Frenzy</b> (a cut on you for strength a while, and every blow you land heals you a little).</li>
 * <li><b>Vampires</b> ({@link VampirePlayers}) cast it cheaper and harder, but every cast stokes their blood fever.</li>
 * <li>A camp's <b>blood witch</b> ({@link Sorcery#BLOOD_WITCH}) casts the same: bolts that cut, grips, hemorrhages, and
 * she drinks the bleeding round her to heal.</li>
 * <li>(0.7.481) Andy: "Blood magic should draw from stains on ground". Both also draw the spilt blood out of the stains
 * round them (Jaymo's Powers' blood trail, {@link PowersCompat#drawStains}): it rises to them in a thread of red and the
 * stain shrinks and fades, gone once drawn dry (a trail drawn up can't be followed any more).</li>
 * </ul>
 */
public final class Hemomancy {
	/** What each costs in health: the Sorcerer's imbue and bolt; Hemorrhage, Blood Grip, Frenzy (the Sorcerer's keys and the spells). */
	static final Map<String, Float> COST = Map.of("imbue", 4.0F, "bolt", 2.0F, "hemorrhage", 4.0F, "blood_grip", 3.0F, "frenzy", 6.0F);
	/** Never casts you below this much health. */
	static final float MIN_LEFT = 2.0F;
	/** Below this share of health, a cast opens a cut on you. */
	static final float CUT_BELOW = 0.5F;
	/** The pool: the most it holds; what each bleeding cut near feeds it a second (and the most a second); how near. */
	public static final float POOL_MAX = 20.0F, DRINK_PER_CUT = 0.25F, DRINK_MOST = 2.0F;
	static final double DRINK_RANGE = 8.0;
	/**
	 * (0.7.481) Drawing from the stains on the ground: how near; how much of each stain a second (stain size: a drip's is
	 * about 0.2, a pool 1 to 3); the pool (or a witch's health) each unit of stain is worth. The pool still fills at most
	 * {@link #DRINK_MOST} a second, the bleeding first.
	 */
	static final double STAIN_RANGE = 6.0;
	static final float STAIN_EACH = 0.12F, STAIN_BLOOD = 4.0F;
	/**
	 * (0.7.481) Jaymo's Kitchen's blood grates (under a meat hook): how near, the most levels drawn a second, what each
	 * level (250 mB) is worth to the pool. A bottle of that blood, drunk: what it gives a Blood Sorcerer's pool, and a
	 * vampire's heal and food.
	 */
	static final int GRATE_RANGE = 6, GRATE_MOST = 1;
	static final float GRATE_BLOOD = 3.0F, BOTTLE_POOL = 6.0F, BOTTLE_HEAL = 2.0F;
	static final int BOTTLE_FOOD = 3;
	/** A vampire's costs and power. */
	static final float VAMPIRE_COST = 0.75F, VAMPIRE_POWER = 1.5F, VAMPIRE_FEVER = 3.0F;
	/** Hemorrhage: how far, how many bleed ticks each cut bursts for. */
	static final double HEMORRHAGE_RANGE = 8.0;
	static final float HEMORRHAGE_TIMES = 4.0F;
	/** A blood burst on a blade's blow or a bolt: how many bleed ticks it bursts the target's cuts for. */
	static final float BURST_TIMES = 3.0F;
	/** Blood Grip: how hard it drags, its weakness and slow on a player (ticks). */
	static final double GRIP_PULL = 1.1;
	static final int GRIP_WEAKEN = 80;
	/** Frenzy: how long (ticks), the heal per blow. */
	static final int FRENZY_TICKS = 20 * 30;
	static final float FRENZY_HEAL = 1.0F;
	/** The blood witch: her bolt, how often she drinks (ticks) and what each bleeding foe near gives her, her spells' cooldowns. */
	static final float WITCH_BOLT = 4.0F, WITCH_DRINK = 1.0F;
	static final int WITCH_DRINK_EVERY = 40, WITCH_HEMORRHAGE_COOLDOWN = 20 * 12, WITCH_GRIP_COOLDOWN = 20 * 10;

	public static final int CRIMSON = 0x8A0F14, DARK = 0x4A0508;
	static final ParticleOptions DARK_MOTE = Fx.wisp(DARK, 1.2F);

	/** (0.7.646) Andy: "no redstone textures": the blood drawn out is Powers' blood fleck, not red dust. */
	public static ParticleOptions bloodMote() {
		return PowersCompat.blood(CRIMSON, 1.0F);
	}

	/**
	 * The blood a Sorcerer has drunk, their reservoir (0.7.554: kept on the player and shown on their own screen,
	 * client/BloodReservoirHud; {@link BloodBlasts} gathers it by the handful and throws it). Not kept over a restart.
	 */
	public static final AttachmentType<Float> RESERVOIR = AttachmentRegistry.create(JaymosKingdoms.id("blood_reservoir"),
		builder -> builder.syncWith(ByteBufCodecs.FLOAT, AttachmentSyncPredicate.targetOnly()));
	/** Frenzied until (game time), by player. */
	private static final Map<UUID, Long> FRENZY = new HashMap<>();

	private Hemomancy() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(Hemomancy::serverTick);
		BloodBlasts.register();
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			FRENZY.clear();
		});
		// Frenzy: your blows heal you
		// (0.7.481) a bottle of Kitchen's blood: a vampire's thirst and a Blood Sorcerer's pool take it; anyone else retches
		// a bottle that remembers whose blood it is is handed to the hook with it
		if (!KitchenCompat.onBloodBottleDrunk(Hemomancy::drankBottle)) {
			KitchenCompat.onBloodDrunk(Hemomancy::drankBottle);
		}
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, baseDamage, damageTaken, blocked) -> {
			if (source.getEntity() instanceof ServerPlayer player && source.getDirectEntity() == player && entity != player && damageTaken > 0.0F
				&& !blocked && frenzied(player)) {
				player.heal(FRENZY_HEAL);
			}
		});
	}

	// ---- who and what it costs -----------------------------------------------------------------------------------------

	/** A Blood Sorcerer. */
	public static boolean bloodMage(Player player) {
		return "blood".equals(Classes.optionOf(player, PlayerClass.SORCERER));
	}

	/** The reservoir, on either side. */
	public static float pool(Player player) {
		Float f = player.getAttached(RESERVOIR);
		return f == null ? 0.0F : f;
	}

	static void setPool(Player player, float pool) {
		if (pool <= 0.0F) {
			player.removeAttached(RESERVOIR);
		} else {
			player.setAttached(RESERVOIR, Math.min(POOL_MAX, pool));
		}
	}

	static float cost(String what) {
		// (blood's four arts have their own prices, SevenArts)
		return COST.getOrDefault(what, SevenArts.BLOOD_COST.getOrDefault(what, 3.0F));
	}

	/** How hard {@code player}'s blood magic hits: a vampire's harder. */
	static float power(Player player) {
		return VampirePlayers.vampire(player) ? VAMPIRE_POWER : 1.0F;
	}

	/**
	 * Pays {@code cost} health for a blood spell: the pool first, then the body. False (and a word on the screen) if it
	 * would leave them under {@link #MIN_LEFT}. Casting deep opens a cut; a vampire's fever climbs.
	 */
	static boolean pay(ServerPlayer player, float cost) {
		if (player.isCreative()) {
			return true;
		}
		boolean vampire = VampirePlayers.vampire(player);
		if (vampire) {
			cost *= VAMPIRE_COST;
		}
		float pool = pool(player);
		float fromPool = Math.min(pool, cost);
		float rest = cost - fromPool;
		if (rest > 0.0F && player.getHealth() - rest < MIN_LEFT) {
			player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.blood.too_little").withStyle(ChatFormatting.DARK_RED));
			return false;
		}
		setPool(player, pool - fromPool);
		if (rest > 0.0F) {
			player.setHealth(player.getHealth() - rest);
			if (player.getHealth() < player.getMaxHealth() * CUT_BELOW && PowersCompat.cut(player)) {
				player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.blood.too_deep").withStyle(ChatFormatting.DARK_RED));
			}
		}
		if (vampire) {
			BloodFever.stoke(player, VAMPIRE_FEVER);
		}
		return true;
	}

	/** Bleeding now (Jaymo's Powers' cuts). */
	static boolean bleeding(LivingEntity e) {
		return PowersCompat.cuts(e) > 0;
	}

	// ---- the blade, the bolt and the keys -------------------------------------------------------------------------------

	/** A blood blade's blow: a cut. */
	static void bladeBlow(LivingEntity target) {
		PowersCompat.cut(target);
	}

	/** A blood burst on {@code target} (a blade's, or a bolt's): a cut, and every cut on it bursts. */
	static void burst(ServerLevel level, LivingEntity by, LivingEntity target) {
		PowersCompat.cut(target);
		PowersCompat.hemorrhage(target, by, BURST_TIMES * (by instanceof Player p ? power(p) : 1.0F));
		splash(level, target, 10);
	}

	/** Sneak and {@code J}: grip the bleeding, Hemorrhage at nothing; false for a bolt ({@link Spellcraft} throws it). */
	static boolean key(ServerPlayer player, ServerLevel level) {
		LivingEntity target = Arcana.sighted(player);
		if (target != null && !bleeding(target)) {
			return false;
		}
		work(player, level, target);
		return true;
	}

	/** The skill bar's Blood Grip ({@link BarAbilities}): the bleeding one in sight, or a word that there is none. */
	public static void gripKey(ServerPlayer player, ServerLevel level) {
		LivingEntity target = Arcana.sighted(player);
		if (target == null || !bleeding(target)) {
			player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.blood.none_bleeding"));
			return;
		}
		work(player, level, target);
	}

	/** Grips {@code target}, or with none Hemorrhage, once the wait is over. */
	public static void work(ServerPlayer player, ServerLevel level, @org.jspecify.annotations.Nullable LivingEntity target) {
		net.minecraft.world.item.ItemStack key = Arcana.BONE_STAFF.getDefaultInstance();
		if (player.getCooldowns().isOnCooldown(key)) {
			return;
		}
		// (0.7.465) the spirit stays your hand (the Grue is near)
		if (ForbiddenArts.stayed(player)) {
			return;
		}
		boolean cast = target != null ? grip(level, player, target, power(player), true) : hemorrhage(level, player, power(player), true);
		if (cast) {
			// (a scroll's or a staff's cast is counted where it's read or cast, Spellcraft.afterCast)
			ForbiddenArts.cast(player, level, true, 0);
			player.getCooldowns().addCooldown(key, Spellcraft.BOLT_COOLDOWN);
			Casting.gesture(player, target != null ? Casting.Gesture.DRAW : Casting.Gesture.SWEEP, Casting.BLOOD);
		}
	}

	// ---- the spells ----------------------------------------------------------------------------------------------------

	/** Hemorrhage: every bleeding thing round you (not you) has its cuts burst. {@code pay}: the caster pays here (a key or a staff's own cost aside). */
	static boolean hemorrhage(ServerLevel level, LivingEntity player, float power, boolean pay) {
		List<LivingEntity> bleeding = level.getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(HEMORRHAGE_RANGE),
			e -> e != player && e.isAlive() && !Thralls.refuses(player, e) && bleeding(e));
		if (bleeding.isEmpty()) {
			if (player instanceof ServerPlayer sp) {
				sp.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.blood.none_bleeding"));
			}
			return false;
		}
		if (pay && player instanceof ServerPlayer sp && !pay(sp, cost("hemorrhage"))) {
			return false;
		}
		for (LivingEntity e : bleeding) {
			Sorcery.beam(level, player, e.getBoundingBox().getCenter(), bloodMote());
			PowersCompat.hemorrhage(e, player, HEMORRHAGE_TIMES * power);
			splash(level, e, 14);
		}
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.WARDEN_HEARTBEAT, SoundSource.PLAYERS, 1.4F, 0.8F);
		Fx.spectacle("D4", level, player.position(), "pierre02/lossofblood", 0.12F, 24); // D4
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.HONEY_BLOCK_BREAK, SoundSource.PLAYERS, 1.0F, 0.6F);
		return true;
	}

	/** Blood Grip: who you look at (bleeding or not, from a scroll) is dragged to you; a mob drops its weapon, a player is weakened. */
	static boolean grip(ServerLevel level, LivingEntity player, LivingEntity target, float power, boolean pay) {
		if (pay && player instanceof ServerPlayer sp && !pay(sp, cost("blood_grip"))) {
			return false;
		}
		Sorcery.beam(level, player, target.getBoundingBox().getCenter(), DARK);
		Vec3 to = player.position().subtract(target.position());
		Vec3 pull = to.lengthSqr() < 1.0E-4 ? Vec3.ZERO : to.normalize().scale(GRIP_PULL * power);
		target.setDeltaMovement(target.getDeltaMovement().add(pull.x, 0.35, pull.z));
		target.syncVelocity = true;
		if (target instanceof Player) {
			target.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, (int) (GRIP_WEAKEN * power), 0), player);
			target.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, (int) (GRIP_WEAKEN * power), 1), player);
		} else if (target instanceof Mob mob && !(mob instanceof PatronChampion)) {
			ItemStack held = mob.getMainHandItem();
			if (!held.isEmpty()) {
				if (!WornGear.pickedUp(mob, EquipmentSlot.MAINHAND)) {
					WornGear.wear(held, mob.getRandom());
				}
				mob.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
				mob.spawnAtLocation(level, held);
			}
		}
		Fx.spectacle("D4", level, target.getBoundingBox().getCenter(), "pierre02/bloodlance", 0.028F, 20); // D4
		splash(level, target, 8);
		level.playSound(null, target.getX(), target.getY(), target.getZ(), SoundEvents.WARDEN_HEARTBEAT, SoundSource.PLAYERS, 1.2F, 1.2F);
		return true;
	}

	/** Blood Grip off a scroll or a staff: at who you look at. */
	static boolean gripSpell(ServerLevel level, LivingEntity player, float power) {
		LivingEntity target = Arcana.sighted(player);
		return target != null && grip(level, player, target, power, false);
	}

	/** Frenzy: a cut on you for strength a while, and your blows heal you. */
	static boolean frenzy(ServerLevel level, Player player, float power) {
		if (!(player instanceof ServerPlayer sp)) {
			return false;
		}
		int ticks = (int) (FRENZY_TICKS * power);
		PowersCompat.cut(sp);
		sp.addEffect(new MobEffectInstance(MobEffects.STRENGTH, ticks, 0), sp);
		FRENZY.put(sp.getUUID(), level.getGameTime() + ticks);
		splash(level, sp, 16);
		level.playSound(null, sp.getX(), sp.getY(), sp.getZ(), SoundEvents.RAVAGER_ROAR, SoundSource.PLAYERS, 0.6F, 1.3F);
		sp.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.blood.frenzy").withStyle(ChatFormatting.DARK_RED));
		return true;
	}

	static boolean frenzied(Player player) {
		Long until = FRENZY.get(player.getUUID());
		return until != null && until > player.level().getGameTime();
	}

	public static void splash(ServerLevel level, LivingEntity at, int count) {
		level.sendParticles(bloodMote(), at.getX(), at.getY(0.6), at.getZ(), count, 0.3, 0.4, 0.3, 0.05);
		level.sendParticles(PowersCompat.blood(CRIMSON, 1.0F), at.getX(), at.getY(0.5), at.getZ(), count / 2, 0.25, 0.3, 0.25, 0.1);
	}

	// ---- the blood witch -----------------------------------------------------------------------------------------------

	/** Her spell at {@code target} ({@link Sorcery#cast}): a hemorrhage when foes near bleed, a grip, else a bolt that cuts. */
	static void witchCast(ServerLevel level, Sorcery.Caster caster, LivingEntity target, int[] timers) {
		// ((0.7.291) one of our folk, or a villager in the office: Casters)
		LivingEntity witch = caster.mob();
		Mana.ripple(witch, Mana.HARM);
		if (timers[Sorcery.T_SPIKES] <= 0 && bleeding(target)) {
			timers[Sorcery.T_SPIKES] = WITCH_HEMORRHAGE_COOLDOWN;
			for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, witch.getBoundingBox().inflate(HEMORRHAGE_RANGE),
				e -> caster.foe(e) && bleeding(e))) {
				Sorcery.beam(level, witch, e.getBoundingBox().getCenter(), bloodMote());
				PowersCompat.hemorrhage(e, witch, HEMORRHAGE_TIMES);
				splash(level, e, 12);
			}
			Fx.spectacle("D4", level, witch.position(), "pierre02/lossofblood", 0.12F, 24); // D4
			level.playSound(null, witch.getX(), witch.getY(), witch.getZ(), SoundEvents.WARDEN_HEARTBEAT, SoundSource.HOSTILE, 1.4F, 0.8F);
			return;
		}
		if (timers[Sorcery.T_HEX] <= 0 && witch.distanceTo(target) > Sorcery.CLOSE) {
			timers[Sorcery.T_HEX] = WITCH_GRIP_COOLDOWN;
			Sorcery.beam(level, witch, target.getBoundingBox().getCenter(), DARK);
			Vec3 pull = witch.position().subtract(target.position()).normalize().scale(GRIP_PULL);
			target.setDeltaMovement(target.getDeltaMovement().add(pull.x, 0.35, pull.z));
			target.syncVelocity = true;
			target.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, GRIP_WEAKEN, 0), witch);
			Fx.spectacle("D4", level, target.getBoundingBox().getCenter(), "pierre02/bloodlance", 0.028F, 20); // D4
			level.playSound(null, target.getX(), target.getY(), target.getZ(), SoundEvents.WARDEN_HEARTBEAT, SoundSource.HOSTILE, 1.2F, 1.2F);
			return;
		}
		Sorcery.beam(level, witch, target.getBoundingBox().getCenter(), bloodMote());
		if (target.hurtServer(level, level.damageSources().indirectMagic(witch, witch), WITCH_BOLT)) {
			PowersCompat.cut(target);
			splash(level, target, 6);
		}
		level.playSound(null, witch.getX(), witch.getY(), witch.getZ(), SoundEvents.EVOKER_CAST_SPELL, SoundSource.HOSTILE, 0.8F, 0.5F);
	}

	/** Her own tick ({@link Sorcery#tick}): she drinks from the bleeding foes round her. */
	static void witchTick(ServerLevel level, Sorcery.Caster caster) {
		LivingEntity witch = caster.mob();
		if (witch.tickCount % WITCH_DRINK_EVERY != 0 || witch.getHealth() >= witch.getMaxHealth()) {
			return;
		}
		int drank = 0;
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, witch.getBoundingBox().inflate(DRINK_RANGE),
			e -> caster.foe(e) && bleeding(e))) {
			Sorcery.beam(level, e, witch.getBoundingBox().getCenter(), bloodMote());
			drank++;
		}
		float heal = WITCH_DRINK * drank;
		// (0.7.481) and the spilt blood round her (every two seconds: two seconds' worth)
		float room = witch.getMaxHealth() - witch.getHealth() - heal;
		if (room > 0.0F) {
			float seconds = WITCH_DRINK_EVERY / 20.0F;
			heal += STAIN_BLOOD * PowersCompat.drawStains(level, witch.position(), STAIN_RANGE, STAIN_EACH * seconds,
				Math.min(room, DRINK_MOST * seconds) / STAIN_BLOOD, at -> rise(level, at, witch));
		}
		if (heal > 0.0F) {
			witch.heal(heal);
		}
	}

	// ---- every tick: the Blood Sorcerers drink -------------------------------------------------------------------------

	private static void serverTick(MinecraftServer server) {
		if (server.getTickCount() % 20 != 0) {
			return;
		}
		FRENZY.values().removeIf(until -> until < Factions.level(server).getGameTime());
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			// ((0.7.554) one holding J gathers it faster, BloodBlasts)
			if (!bloodMage(player) || !player.isAlive() || !(player.level() instanceof ServerLevel level) || BloodBlasts.holding(player)) {
				continue;
			}
			float pool = pool(player);
			if (pool >= POOL_MAX) {
				continue;
			}
			float drank = 0.0F;
			for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(DRINK_RANGE), e -> e != player && e.isAlive())) {
				int cuts = PowersCompat.cuts(e);
				if (cuts > 0) {
					drank += cuts * DRINK_PER_CUT;
					Vec3 from = e.getBoundingBox().getCenter();
					Vec3 mid = from.add(player.getEyePosition().subtract(from).scale(0.5));
					level.sendParticles(bloodMote(), mid.x, mid.y, mid.z, 2, 0.15, 0.15, 0.15, 0.0);
				}
			}
			drank = Math.min(DRINK_MOST, drank);
			// (0.7.481) and the spilt blood on the ground round them, as much as the pool has room for this second
			float room = Math.min(DRINK_MOST - drank, POOL_MAX - pool - drank);
			if (room > 0.0F) {
				drank += STAIN_BLOOD * PowersCompat.drawStains(level, player.position(), STAIN_RANGE, STAIN_EACH, room / STAIN_BLOOD,
					at -> rise(level, at, player));
			}
			// (0.7.481) and the blood caught in grates round them (Jaymo's Kitchen's butchery)
			// (a level at a time, over and above what the bleeding and the stains gave this second)
			room = POOL_MAX - pool - drank;
			if (room >= GRATE_BLOOD) {
				drank += GRATE_BLOOD * KitchenCompat.drawGrates(level, player.position(), GRATE_RANGE, Math.min(GRATE_MOST, (int) (room / GRATE_BLOOD)),
					at -> rise(level, at, player));
			}
			if (drank > 0.0F) {
				setPool(player, pool + drank);
			}
		}
	}

	/** (0.7.481) {@code player} drank a bottle of blood: theirs if they're a vampire (fed, the fever eased) or a Blood Sorcerer (into the pool). */
	static boolean drankBottle(ServerPlayer player) {
		return drankBottle(player, net.minecraft.world.item.ItemStack.EMPTY);
	}

	/**
	 * As {@link #drankBottle(ServerPlayer)}, for the bottle {@code bottle}: a full vampire's reserve takes its 250 mB, doubled if
	 * the blood was a king's or lord's, halved if a Verdant's, and tastes of the donor's people ({@link BloodTaste}); a bottle
	 * from a grate is plain blood. The donor's blood may be the one the blood asks for ({@link BloodRequests#drankOf}).
	 */
	static boolean drankBottle(ServerPlayer player, net.minecraft.world.item.ItemStack bottle) {
		boolean used = false;
		if (VampirePlayers.vampire(player)) {
			player.heal(BOTTLE_HEAL);
			KitchenCompat.BottleBlood blood = KitchenCompat.bottleBlood(bottle);
			Heritage.Kind kind = blood == null ? null : BloodTaste.kindOf(blood.taste());
			if (VampireBlood.full(player)) {
				// (a full vampire's reserve takes the bottle's own 250 mB, as its blood is worth)
				BloodTaste.drank(player, BloodTaste.scaled(VampireBlood.BOTTLE_MB, kind, blood != null && blood.great()), kind, true);
				if (blood != null && blood.id() != null) {
					BloodRequests.drankOf(player, blood.id());
				}
			} else {
				// (a dhampir eats it as food)
				VampireBlood.feedMb(player, VampireBlood.BOTTLE_MB, BOTTLE_FOOD, 0.6F);
			}
			// (0.7.635) and quenches their thirst
			KitchenCompat.drink(player, VampirePlayers.BOTTLE_WATER);
			BloodFever.bit(player);
			// (0.7.615) it holds off starving, too
			VampirePlayers.fedFromBottle(player);
			used = true;
		}
		if (bloodMage(player)) {
			setPool(player, pool(player) + BOTTLE_POOL);
			splash((ServerLevel) player.level(), player, 6);
			used = true;
		}
		return used;
	}

	/** (0.7.481) Blood drawn up out of a stain at {@code from}: a thread of red motes rising from the ground to {@code to}. */
	public static void rise(ServerLevel level, Vec3 from, LivingEntity to) {
		rise(level, from, to.getBoundingBox().getCenter());
	}

	/** (0.7.554) The same thread of red, rising to a point (a Blood Sorcerer's hands, {@link BloodBlasts}). */
	public static void rise(ServerLevel level, Vec3 from, Vec3 end) {
		Vec3 step = end.subtract(from);
		int n = Math.max(2, (int) (step.length() * 2.0));
		for (int i = 0; i <= n; i += 2) {
			Vec3 p = from.add(step.scale(i / (double) n)).add(0.0, 0.1, 0.0);
			level.sendParticles(bloodMote(), p.x, p.y, p.z, 1, 0.04, 0.04, 0.04, 0.0);
		}
		level.sendParticles(DARK_MOTE, from.x, from.y + 0.05, from.z, 3, 0.2, 0.02, 0.2, 0.0);
	}
}

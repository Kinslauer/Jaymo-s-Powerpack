package com.jaymoskingdoms;

import com.jaymoskingdoms.glowwood.creatures.Mycosis;
import com.jaymoskingdoms.inhabitants.fts.Fts;
import com.jaymoskingdoms.inhabitants.fts.PlagueOutfit;
import com.jaymoskingdoms.night.undead.BlightSigns;
import com.jaymoskingdoms.night.undead.HollowBlight;
import com.jaymoskingdoms.nightfall.Nightfall;
import com.mojang.serialization.Codec;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.WalkTarget;
import net.minecraft.world.entity.ai.util.DefaultRandomPos;
import net.minecraft.world.entity.npc.villager.AbstractVillager;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Shunned while you show a catching sickness (after Andy's Legacy of Iberia pick s1). Before this only the blight's cough
 * made a town's guards act ({@link BlightQuarantine}); now any catching sickness that shows on you ({@link #shows}: the
 * Hollow's blight once its signs show, {@link BlightSigns#SIGN}; the night plague, {@code Atrophy}, a Night Bleeder's bite;
 * the spore-rot, {@link Mycosis}) makes villagers keep their distance:
 * <ul>
 * <li>They won't talk or trade with you: the click is turned away with a line over their head ({@link #refusesTalk}, from
 * {@code McaTalkHoldMixin}; {@link #refusesTrade}, from {@code VillagerCoinMixin}, which also covers the game's own
 * villagers and the wandering trader).</li>
 * <li>Those within {@link #STEP_RANGE} of you step back a few paces ({@link #tick}).</li>
 * </ul>
 * Not shunned: one wearing a plague doctor's mask or the plague doctor's hood ({@link #covered}), or one a healer treated
 * in the last {@link #TREATED_FOR} ticks ({@link #treated}). Those who deal with the sick still do ({@link #dealsWithSick}:
 * a town's healer, a cleric or priest, a herbalist, a court wizard, a plague doctor), so you can always get treated. The
 * guards keep to {@link BlightQuarantine}, and your own family and companions still talk to you. Speech bubbles only,
 * never chat.
 */
public final class SickShunning {
	// ---- tuning ----
	/** Villagers this near a sick player step back (blocks), this far (blocks), at this pace. */
	static final double STEP_RANGE = 4.0;
	static final int STEP_AWAY = 5;
	static final float STEP_SPEED = 0.6F;
	/** Each shunned player's neighbours are looked at once in this many ticks (spread over players by their id). */
	static final int SCAN = 30;
	/** A healer's treatment keeps you from being shunned this long (ticks: a day). */
	static final long TREATED_FOR = 24000L;
	/** One turning-away line to a player at most this often (ticks); a click between is still turned away, silently. */
	static final int REFUSE_GAP = 40;
	/** One stepping back says something at most this often for one player (ticks). */
	static final int REMARK_GAP = 20 * 120;
	/** Lines each: talk turned away, trade turned away, stepping back ({@code sick_shunning.jaymoskingdoms.<key>.<n>}). */
	static final int TALK_LINES = 5, TRADE_LINES = 4, BACK_LINES = 4;
	static final double REMARK_RANGE = 10.0;

	/** On a player a healer treated: the game time until which they aren't shunned. Saved. */
	public static final AttachmentType<Long> TREATED = AttachmentRegistry.create(JaymosKingdoms.id("sick_treated"),
		builder -> builder.persistent(Codec.LONG));

	/** When each player was last turned away with a line, and last remarked on by one stepping back (game time). Not kept. */
	private static final Map<UUID, Long> REFUSED = new HashMap<>(), REMARKED = new HashMap<>();

	private SickShunning() {
	}

	public static void register() {
		ServerTickEvents.END_SERVER_TICK.register(SickShunning::tick);
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			REFUSED.remove(handler.player.getUUID());
			REMARKED.remove(handler.player.getUUID());
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			REFUSED.clear();
			REMARKED.clear();
		});
	}

	// ---- who shows it ------------------------------------------------------------------------------------------------

	/**
	 * Whether a catching sickness shows on {@code player}: the Hollow's blight once its signs show (its grey skin and cough,
	 * {@link BlightSigns#SIGN}), the night plague ({@code Atrophy}) or the spore-rot ({@link Mycosis}) while their motes
	 * show. Never what doesn't pass from one to another (poison, Powers' afflictions, a parasite, mana sickness).
	 */
	public static boolean shows(Player player) {
		return player.hasAttached(BlightSigns.SIGN) || visible(player, Nightfall.ATROPHY) || visible(player, Mycosis.holder());
	}

	private static boolean visible(LivingEntity body, @Nullable Holder<MobEffect> effect) {
		if (effect == null) {
			return false;
		}
		MobEffectInstance on = body.getEffect(effect);
		return on != null && on.isVisible();
	}

	/** Whether {@code body} wears a plague doctor's mask, or the plague doctor's hood (either grade), whole. */
	public static boolean covered(LivingEntity body) {
		ItemStack head = body.getItemBySlot(EquipmentSlot.HEAD);
		if (head.isEmpty() || head.isBroken()) {
			return false;
		}
		Item item = head.getItem();
		return item == Fts.PLAGUE_DOCTOR_MASK || item == PlagueOutfit.LEATHER[0] || item == PlagueOutfit.NETHERITE[0];
	}

	/** Whether a healer treated {@code player} recently enough that folk take them for seen to. */
	static boolean treatedLately(Player player) {
		Long until = player.getAttached(TREATED);
		return until != null && player.level().getGameTime() < until;
	}

	/** Whether villagers shun {@code player} just now: a catching sickness shows, and neither mask nor treatment covers it. */
	public static boolean shunned(Player player) {
		return !player.isCreative() && !player.isSpectator() && shows(player) && !covered(player) && !treatedLately(player);
	}

	/** A healer has treated {@code player} (paid treatment, healing, or an infirmary with a healer by): if sick, a day's grace. */
	static void treated(ServerPlayer player) {
		if (shows(player)) {
			player.setAttached(TREATED, player.level().getGameTime() + TREATED_FOR);
		}
	}

	// ---- who shuns ---------------------------------------------------------------------------------------------------

	/**
	 * Whether {@code who} is one who deals with the sick: a town's healer, a cleric or priest, a herbalist, a court wizard,
	 * or a plague doctor (by trade, or any villager going about in a plague doctor's mask).
	 */
	public static boolean dealsWithSick(LivingEntity who) {
		if (CourtWizards.is(who)) {
			return true;
		}
		if (!(who instanceof Villager v) || v.isBaby()) {
			return false;
		}
		if (Restoration.cleric(v) || TownTrades.healer(v) || v.getVillagerData().profession().value() == Professions.HERBALIST || covered(v)) {
			return true;
		}
		return BuiltInRegistries.VILLAGER_PROFESSION.getKey(v.getVillagerData().profession().value()).getPath().contains("plague_doctor");
	}

	/**
	 * Whether {@code who} shuns {@code player} (who shows it): any villager or wandering trader, but not those who deal with
	 * the sick, the guards ({@link BlightQuarantine} is theirs), their own family and companions, the bound or downed, or one
	 * with the blight themselves.
	 */
	static boolean shuns(LivingEntity who, ServerPlayer player) {
		if (!(who instanceof AbstractVillager) || !who.isAlive() || dealsWithSick(who) || Downed.isGuard(who)
			|| who instanceof PathfinderMob mob && McaCompat.isGuard(mob) || Downed.isDowned(who) || Captives.bound(who) || HollowBlight.blighted(who)) {
			return false;
		}
		if (who instanceof Villager v) {
			return !McaCompat.family(v, player) && !CompanionRoster.companion(v, player) && !Company.ownedBy(v, player)
				&& !SwornCaptains.takesOrders(player, v);
		}
		return true;
	}

	// ---- turned away -------------------------------------------------------------------------------------------------

	/**
	 * ({@code McaTalkHoldMixin}) {@code player} right-clicks {@code entity} to talk: turned away if they show a sickness
	 * that one shuns, with a line over their head, and the talk stays shut.
	 */
	public static boolean refusesTalk(ServerPlayer player, Entity entity) {
		if (!(entity instanceof AbstractVillager who) || !(who.level() instanceof ServerLevel level) || !shunned(player) || !shuns(who, player)) {
			return false;
		}
		turnAway(level, who, player, "talk", TALK_LINES);
		return true;
	}

	/**
	 * ({@code VillagerCoinMixin}, a trade opening) {@code merchant} won't trade with {@code player}, who shows a sickness:
	 * they say so, and the trade is closed again as it opens.
	 */
	public static boolean refusesTrade(AbstractVillager merchant, ServerPlayer player) {
		if (!(merchant.level() instanceof ServerLevel level) || !shunned(player) || !shuns(merchant, player)) {
			return false;
		}
		turnAway(level, merchant, player, "trade", TRADE_LINES);
		level.getServer().execute(player::closeContainer);
		return true;
	}

	private static void turnAway(ServerLevel level, AbstractVillager who, ServerPlayer player, String key, int lines) {
		long now = level.getGameTime();
		who.getLookControl().setLookAt(player, 30.0F, 30.0F);
		Long last = REFUSED.get(player.getUUID());
		if (last != null && now - last < REFUSE_GAP && now >= last) {
			return;
		}
		REFUSED.put(player.getUUID(), now);
		level.playSound(null, who.getX(), who.getY(), who.getZ(), SoundEvents.VILLAGER_NO, SoundSource.NEUTRAL, 0.7F, 0.9F + level.getRandom().nextFloat() * 0.2F);
		Speech.tell(level, who, player, Component.translatable("sick_shunning.jaymoskingdoms." + key + "." + level.getRandom().nextInt(lines)), Speech.WHITE);
		if (who instanceof Villager v) {
			stepBack(v, player);
		}
	}

	// ---- stepping back -----------------------------------------------------------------------------------------------

	/** Each shunned player, once in {@link #SCAN} ticks (spread by id): the villagers near them step back. */
	private static void tick(MinecraftServer server) {
		int t = server.getTickCount();
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if ((t + player.getId()) % SCAN != 0) {
				continue;
			}
			if (!shunned(player)) {
				Long until = player.getAttached(TREATED);
				if (until != null && player.level().getGameTime() >= until) {
					player.removeAttached(TREATED);
				}
				continue;
			}
			ServerLevel level = player.level();
			double r2 = STEP_RANGE * STEP_RANGE;
			List<Villager> near = level.getEntitiesOfClass(Villager.class, player.getBoundingBox().inflate(STEP_RANGE),
				v -> v.isAlive() && !v.isSleeping() && !v.isPassenger() && v.getTarget() == null && v.distanceToSqr(player) <= r2
					&& !Conversations.busy(v) && shuns(v, player));
			if (near.isEmpty()) {
				continue;
			}
			for (Villager v : near) {
				stepBack(v, player);
			}
			long now = level.getGameTime();
			Long last = REMARKED.get(player.getUUID());
			if (last == null || now - last >= REMARK_GAP || now < last) {
				REMARKED.put(player.getUUID(), now);
				Villager by = near.get(level.getRandom().nextInt(near.size()));
				Speech.say(level, by, Component.translatable("sick_shunning.jaymoskingdoms.back." + level.getRandom().nextInt(BACK_LINES)),
					Speech.WHITE, REMARK_RANGE);
			}
		}
	}

	/** {@code v} steps a few paces back from {@code from}, at a walk, keeping an eye on them. */
	static void stepBack(Villager v, Entity from) {
		Vec3 to = DefaultRandomPos.getPosAway(v, STEP_AWAY, 3, from.position());
		if (to == null) {
			Vec3 away = v.position().subtract(from.position()).multiply(1.0, 0.0, 1.0);
			if (away.lengthSqr() < 1.0E-4) {
				return;
			}
			to = v.position().add(away.normalize().scale(STEP_AWAY));
		}
		v.getBrain().setMemory(MemoryModuleType.WALK_TARGET, new WalkTarget(to, STEP_SPEED, 1));
		v.getLookControl().setLookAt(from, 30.0F, 30.0F);
	}
}

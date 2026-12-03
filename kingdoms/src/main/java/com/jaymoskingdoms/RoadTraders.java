package com.jaymoskingdoms;

import com.jaymoskingdoms.mixin.ChestedHorseInvoker;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.equine.AbstractChestedHorse;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import net.minecraft.world.entity.animal.equine.TraderLlama;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.wanderingtrader.WanderingTrader;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.item.trading.ItemCost;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.MerchantOffers;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Andy (2026-12-03): "The wandering trader should no longer be a villager, he should path the same way but be an mca, and
 * ride or lead the mule along with his llama caravan. The caravan's goods should reflect what is really in the chests
 * ... The traders are either very skilled sorcerers or swordsmen and will usually best you in combat if you try, or run
 * away with clever escape tactics, as they have been doing this a loooong time."
 * <p>With MCA, every wandering trader the game sends ({@code WanderingTraderSpawnerMixin}) and every merchant of a
 * roaming caravan ({@link RoamingCaravans}) is a <b>road trader</b>: an MCA man of no settlement, on a saddled mule with a
 * loaded chest, two trader llamas with chests on his leads. He goes where the game's trader went (the village bell near
 * a player, or the player's own spot), strolls round it the same {@link #ROAM} blocks, and leaves when the game's trader
 * would have ({@link State#leaveAt}). Half of them ride the mule, half walk and lead it.
 * <ul>
 * <li><b>His goods are what he carries</b> ({@link #trade}, on the Interact page's "Show me your wares"). His wares are
 * the game's own wandering-trader wares, plus a few of the land's goods, and each lies in his packs as real items. An
 * offer is made only for what the packs still hold, and only as many times as they hold it. When you buy, the goods leave
 * his packs and what you paid goes into them ({@link #settle}), so killing him or stealing a llama gets you exactly what
 * his counter showed, plus his takings.</li>
 * <li><b>He is an old hand of the road</b>, a {@link Style#SWORD swordsman} (a merchant master's coat and a diamond blade,
 * Better Combat's full combo when it's there) or a {@link Style#SORCERY sorcerer} (blue robes and a wizard's staff: arcane
 * bolts, a ring of force when you close in, a ward on himself, a short blink out of reach). Strike him or his animals, or
 * let a monster near, and he fights, far tougher than a guard ({@link #SWORD_HEALTH}, {@link #SORCERY_HEALTH}). He stops
 * when his foe is down: he bests you, he doesn't kill you.</li>
 * <li><b>He gets away</b> when a fight goes against him ({@link #ESCAPE_SHARE} of his health): a smoke bank over him and
 * his animals, a drink of invisibility (the game's trader's own trick), then the swordsman is up on his mule and gone at
 * a gallop, the sorcerer blinks off down the road; once nobody is near, the whole caravan is gone with its goods.</li>
 * <li>Killed outright, his animals are let go with their chests (tame one to open it).</li>
 * </ul>
 * Without MCA nothing changes: the game's wandering trader comes as ever.
 */
public final class RoadTraders {
	// ================================================================================================================
	// Tuning
	/** How far round the spot he was sent to he strolls (the game's trader's home radius). */
	static final int ROAM = 16;
	/** His walking and riding pace, and a sorcerer's pace in a fight; a swordsman's when he closes. */
	static final double PACE = 0.5, FIGHT_PACE = 0.7, CHARGE_PACE = 0.85;
	/** Swordsman: health, armour, damage; sorcerer: health, armour (his bolts are {@link Sorcery}'s). */
	static final double SWORD_HEALTH = 80.0, SWORD_ARMOUR = 10.0, SWORD_DAMAGE = 9.0, SORCERY_HEALTH = 60.0, SORCERY_ARMOUR = 4.0;
	/** A sorcerer keeps this far from his foe, casts every this many ticks, blinks from one closer than this (ticks between blinks). */
	static final double KEEP_AWAY = 7.0, BLINK_WHEN = 2.5;
	static final int CAST_EVERY = 30, BLINK_COOLDOWN = 100;
	/** A swordsman without Better Combat: his reach, and ticks between blows. */
	static final double REACH = 2.8;
	static final int BLOW_EVERY = 16;
	/** Under this share of his health he gets away. */
	static final float ESCAPE_SHARE = 0.35F;
	/** The smoke's radius and how long it hangs (ticks); how long he stays invisible; how long an escape may take before he is gone anyway. */
	static final double SMOKE_RADIUS = 5.0;
	static final int SMOKE_TICKS = 160, HIDDEN_TICKS = 240, ESCAPE_TICKS = 260;
	/** He is gone from his escape once no player is this near (blocks). */
	static final double GONE_RANGE = 28.0;
	/** A monster this near him or his animals is a foe; a foe further than this (or one he lost) is let go. */
	static final double MONSTER_NEAR = 8.0, FOE_RANGE = 32.0;
	/** Out of a fight he mends this much every second. */
	static final float MEND = 1.0F;
	/** Pack animals further than this from him are brought back. */
	static final double LEASH_SNAP = 8.0;
	/** The land's goods he carries besides the game's trader wares: rolls; and the emeralds in his purse (least, most). */
	static final int LAND_ROLLS = 4, PURSE_MIN = 3, PURSE_MAX = 10;
	/** Share of road traders who are sorcerers (the rest swordsmen), and who ride rather than lead the mule. */
	static final float SORCERY_SHARE = 0.5F, RIDE_SHARE = 0.5F;
	// ================================================================================================================

	/** Tags: a road trader, his calling, a pack animal of his, and (with his id after it) whose. */
	public static final String TAG = "jaymoskingdoms.road_trader", SORCERER_TAG = "jaymoskingdoms.road_sorcerer",
		SWORD_TAG = "jaymoskingdoms.road_swordsman", PACK_TAG = "jaymoskingdoms.road_pack", PACK_OF = "jaymoskingdoms.road_pack_of.";

	enum Style {
		SWORD, SORCERY
	}

	/** One of his wares: the thing (count 1), how many to a lot, and its price in emeralds (the town's coin when the counter opens). */
	record Ware(ItemStack item, int lot, int price) {
		static final Codec<Ware> CODEC = RecordCodecBuilder.create(i -> i.group(
				ItemStack.CODEC.fieldOf("item").forGetter(Ware::item),
				Codec.INT.fieldOf("lot").forGetter(Ware::lot),
				Codec.INT.fieldOf("price").forGetter(Ware::price))
			.apply(i, Ware::new));
	}

	/**
	 * A road trader's lot, kept on him: his calling (0 sword, 1 sorcery), when he leaves (game time), where he's going,
	 * his mule, his pack animals, his wares, whether he rides, and whether a {@link RoamingCaravans roaming caravan} leads him
	 * (then it says when he goes).
	 */
	record State(int style, long leaveAt, Optional<BlockPos> target, BlockPos home, Optional<UUID> mule, List<UUID> packs, List<Ware> wares,
		boolean rides, boolean managed) {
		static final Codec<State> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.INT.fieldOf("style").forGetter(State::style),
				Codec.LONG.fieldOf("leave_at").forGetter(State::leaveAt),
				BlockPos.CODEC.optionalFieldOf("target").forGetter(State::target),
				BlockPos.CODEC.fieldOf("home").forGetter(State::home),
				UUIDUtil.CODEC.optionalFieldOf("mule").forGetter(State::mule),
				UUIDUtil.CODEC.listOf().optionalFieldOf("packs", List.of()).forGetter(State::packs),
				Ware.CODEC.listOf().optionalFieldOf("wares", List.of()).forGetter(State::wares),
				Codec.BOOL.optionalFieldOf("rides", false).forGetter(State::rides),
				Codec.BOOL.optionalFieldOf("managed", false).forGetter(State::managed))
			.apply(i, State::new));

		Style calling() {
			return this.style == 1 ? Style.SORCERY : Style.SWORD;
		}

		/** All his animals: the mule first. */
		List<UUID> animals() {
			List<UUID> all = new ArrayList<>();
			this.mule.ifPresent(all::add);
			all.addAll(this.packs);
			return all;
		}

		State withTarget(@Nullable BlockPos to) {
			return new State(this.style, this.leaveAt, Optional.ofNullable(to), to == null ? this.home : to, this.mule, this.packs, this.wares, this.rides,
				this.managed);
		}
	}

	public static final AttachmentType<State> STATE = AttachmentRegistry.create(JaymosKingdoms.id("road_trader"),
		builder -> builder.persistent(State.CODEC));

	/** What's going on with him now (not saved: a fight or an escape ends with a restart). */
	private static final class Doing {
		@Nullable UUID foe;
		long escapeAt = -1L;
		long nextCast, nextBlink, nextBlow, nextStroll;
		final int[] timers = new int[Sorcery.TIMERS];
	}

	private static final Map<UUID, Doing> DOING = new HashMap<>();
	/** The game's wandering traders just sent ({@code WanderingTraderSpawnerMixin}), made road traders at the end of the tick. */
	private static final List<WanderingTrader> FRESH = new ArrayList<>();

	/** An open counter: whose, and each offer's uses when last booked. */
	private record Session(Villager merchant, List<Integer> booked) {
	}

	private static final Map<UUID, Session> SESSIONS = new HashMap<>();

	private RoadTraders() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (!FRESH.isEmpty()) {
				List<WanderingTrader> sent = List.copyOf(FRESH);
				FRESH.clear();
				sent.forEach(RoadTraders::replace);
			}
			if (server.getTickCount() % 20 == 0 && !SESSIONS.isEmpty()) {
				settleAll(false);
			}
		});
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, base, taken, blocked) -> struck(entity, source));
		ServerLivingEntityEvents.AFTER_DEATH.register(RoadTraders::died);
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> settleAll(true));
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			FRESH.clear();
			DOING.clear();
			SESSIONS.clear();
		});
	}

	/** {@code e} is a road trader. */
	public static boolean is(@Nullable Entity e) {
		return e != null && e.entityTags().contains(TAG);
	}

	/** {@code e} is one of a road trader's animals. */
	static boolean pack(Entity e) {
		return e.entityTags().contains(PACK_TAG);
	}

	/** The outfits he wears ({@link Uniforms}): a sorcerer's blue robes (the game's trader's blue), a swordsman's master's coat; null if he's none. */
	static @Nullable List<String> outfits(Entity e) {
		if (e.entityTags().contains(SORCERER_TAG)) {
			return Uniforms.ids("caster/wizard/blue");
		}
		if (e.entityTags().contains(SWORD_TAG)) {
			return Uniforms.MASTERS;
		}
		return null;
	}

	/** His animals (mule and pack animals), for a roaming caravan to tag as its own. */
	static List<UUID> animals(Entity e) {
		State s = e.getAttached(STATE);
		return s == null ? List.of() : s.animals();
	}

	/** (A roaming caravan) where he is to go next. */
	static void head(Entity e, BlockPos to) {
		State s = e.getAttached(STATE);
		if (s != null && !to.equals(s.target().orElse(null))) {
			e.setAttached(STATE, s.withTarget(to));
		}
	}

	// ---- the game's trader, swapped --------------------------------------------------------------------------------------

	/** (From {@code WanderingTraderSpawnerMixin}) the game just sent {@code trader}: with MCA he becomes a road trader once it has set him up. */
	public static void sent(@Nullable Entity trader) {
		if (McaCompat.LOADED && trader instanceof WanderingTrader t) {
			FRESH.add(t);
		}
	}

	/** {@code trader} (and his trader llamas) made a road trader, his wares, his spot and his time kept. */
	private static void replace(WanderingTrader trader) {
		if (!trader.isAlive() || !(trader.level() instanceof ServerLevel level)) {
			return;
		}
		BlockPos target = trader.hasHome() ? trader.getHomePosition() : trader.blockPosition();
		int left = trader.getDespawnDelay() > 0 ? trader.getDespawnDelay() : 48000;
		PathfinderMob man = arrive(level, trader.position(), trader.getYRot(), trader.getOffers(), target, left, false);
		if (man == null) {
			// (no MCA villager could be had: the game's trader stays)
			return;
		}
		for (TraderLlama llama : level.getEntitiesOfClass(TraderLlama.class, trader.getBoundingBox().inflate(12.0), l -> l.getLeashHolder() == trader)) {
			llama.discard();
		}
		trader.discard();
		JaymosKingdoms.LOGGER.info("A road trader ({}) comes in place of the wandering trader at {}", man.getAttached(STATE).calling(),
			man.blockPosition().toShortString());
	}

	/**
	 * A road trader at {@code at} facing {@code yaw}, with his mule and llamas loaded with {@code wares} (the game's
	 * wandering-trader offers; null: a fresh set is drawn) and a few of the land's goods; bound for {@code target}, in the
	 * world {@code stays} ticks ({@code managed}: a roaming caravan sends him on and says when he goes). Null without MCA.
	 */
	static @Nullable PathfinderMob arrive(ServerLevel level, Vec3 at, float yaw, @Nullable MerchantOffers wares, BlockPos target, long stays, boolean managed) {
		if (!McaCompat.LOADED) {
			return null;
		}
		RandomSource random = level.getRandom();
		Style style = random.nextFloat() < SORCERY_SHARE ? Style.SORCERY : Style.SWORD;
		PathfinderMob man = McaCompat.roadTrader(level, at, yaw, List.of(TAG, style == Style.SORCERY ? SORCERER_TAG : SWORD_TAG));
		if (man == null) {
			return null;
		}
		arm(man, style);
		// his goods: the game's trader wares, then the land's
		List<Ware> list = new ArrayList<>();
		List<ItemStack> load = new ArrayList<>();
		MerchantOffers offers = wares != null ? wares : freshWares(level);
		for (MerchantOffer o : offers) {
			ItemStack result = o.getResult();
			if (result.isEmpty() || result.is(Items.EMERALD) || !o.getItemCostA().item().value().equals(Items.EMERALD)) {
				// (the game's trader buys a few things too: a road trader only sells)
				continue;
			}
			list.add(new Ware(result.copyWithCount(1), result.getCount(), Math.max(1, o.getItemCostA().count())));
			load.add(result.copyWithCount(result.getCount() * Math.max(1, o.getMaxUses())));
		}
		Climate climate = Climate.at(level, BlockPos.containing(at));
		for (int i = 0; i < LAND_ROLLS; i++) {
			List<ItemStack> roll = RoamingCaravans.cargo(random, climate, RoamingCaravans.Kind.MERCHANT, false);
			ItemStack g = roll.get(random.nextInt(roll.size()));
			if (g.is(Items.EMERALD) || list.stream().anyMatch(w -> ItemStack.isSameItemSameComponents(w.item(), g))) {
				continue;
			}
			int lot = Math.max(1, g.getCount() / 3);
			list.add(new Ware(g.copyWithCount(1), lot, 1 + random.nextInt(3)));
			load.add(g.copy());
		}
		// his purse, carried in the mule's chest with the rest
		List<ItemStack> purse = List.of(new ItemStack(Items.EMERALD, PURSE_MIN + random.nextInt(PURSE_MAX - PURSE_MIN + 1)));
		AbstractChestedHorse mule = animal(level, man, EntityTypes.MULE, true);
		List<UUID> packs = new ArrayList<>();
		List<AbstractChestedHorse> carriers = new ArrayList<>();
		for (int i = 0; i < 2; i++) {
			AbstractChestedHorse llama = animal(level, man, EntityTypes.TRADER_LLAMA, false);
			if (llama != null) {
				packs.add(llama.getUUID());
				carriers.add(llama);
			}
		}
		if (mule != null) {
			carriers.add(mule);
			stow(List.of(mule), purse);
		}
		// (what won't fit isn't carried, so it isn't sold either)
		stow(carriers, load);
		boolean rides = mule != null && random.nextFloat() < RIDE_SHARE;
		man.setAttached(STATE, new State(style.ordinal(), level.getGameTime() + stays, Optional.of(target), target,
			Optional.ofNullable(mule == null ? null : mule.getUUID()), packs, list, rides, managed));
		man.setHomeTo(target, ROAM);
		if (rides) {
			man.startRiding(mule);
		}
		return man;
	}

	/** The game's own wandering-trader wares, drawn for a trader the game didn't send (a roaming caravan's). */
	private static MerchantOffers freshWares(ServerLevel level) {
		WanderingTrader t = EntityTypes.WANDERING_TRADER.create(level, EntitySpawnReason.EVENT);
		if (t == null) {
			return new MerchantOffers();
		}
		MerchantOffers offers = t.getOffers();
		t.discard();
		return offers;
	}

	/** His calling's strength, gear and skill: a road veteran's grade (the fighting AI's "skilled"), a knight's at that. */
	private static void arm(PathfinderMob man, Style style) {
		boolean sword = style == Style.SWORD;
		set(man, Attributes.MAX_HEALTH, sword ? SWORD_HEALTH : SORCERY_HEALTH);
		set(man, Attributes.ARMOR, sword ? SWORD_ARMOUR : SORCERY_ARMOUR);
		if (sword) {
			set(man, Attributes.ATTACK_DAMAGE, SWORD_DAMAGE);
		}
		man.setHealth(man.getMaxHealth());
		man.setAttached(Veterans.GRADE, Veterans.KNIGHT);
		equip(man, style);
	}

	/** His blade or his staff back in his hand. */
	private static void equip(PathfinderMob man, Style style) {
		man.setItemSlot(EquipmentSlot.MAINHAND, style == Style.SWORD ? new ItemStack(Items.DIAMOND_SWORD) : new ItemStack(Arcana.WIZARD_STAFF));
		man.setDropChance(EquipmentSlot.MAINHAND, 0.0F);
	}

	private static void set(LivingEntity e, net.minecraft.core.Holder<net.minecraft.world.entity.ai.attributes.Attribute> attribute, double value) {
		AttributeInstance a = e.getAttribute(attribute);
		if (a != null) {
			a.setBaseValue(value);
		}
	}

	/** One of his animals, with an empty chest: the mule saddled and tame (his), the llamas on his lead. */
	private static @Nullable AbstractChestedHorse animal(ServerLevel level, PathfinderMob man, EntityType<? extends AbstractChestedHorse> type, boolean mule) {
		AbstractChestedHorse a = type.create(level, EntitySpawnReason.EVENT);
		if (a == null) {
			return null;
		}
		RandomSource random = level.getRandom();
		BlockPos at = Caravans.ground(level, man.position().add(random.nextDouble() * 3.0 - 1.5, 0.0, random.nextDouble() * 3.0 - 1.5));
		a.snapTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, man.getYRot(), 0.0F);
		a.finalizeSpawn(level, level.getCurrentDifficultyAt(at), EntitySpawnReason.EVENT, null);
		a.setPersistenceRequired();
		a.setChest(true);
		((ChestedHorseInvoker)a).jaymoskingdoms$createInventory();
		if (mule) {
			a.setTamed(true);
			a.setItemSlot(EquipmentSlot.SADDLE, new ItemStack(Items.SADDLE));
			a.setDropChance(EquipmentSlot.SADDLE, 1.0F);
		}
		a.addTag(PACK_TAG);
		a.addTag(PACK_OF + man.getUUID());
		level.addFreshEntity(a);
		a.setLeashedTo(man, true);
		return a;
	}

	/** {@code goods} put into the first chests with room; what doesn't fit is left behind. */
	private static void stow(List<AbstractChestedHorse> into, List<ItemStack> goods) {
		for (ItemStack g : goods) {
			ItemStack rest = g.copy();
			for (AbstractChestedHorse a : into) {
				rest = put(a, rest);
				if (rest.isEmpty()) {
					break;
				}
			}
		}
	}

	/** {@code stack} into {@code a}'s chest, topping up like stacks first; what didn't fit comes back. */
	private static ItemStack put(AbstractChestedHorse a, ItemStack stack) {
		int size = a.getInventorySize();
		for (int pass = 0; pass < 2 && !stack.isEmpty(); pass++) {
			for (int i = 0; i < size && !stack.isEmpty(); i++) {
				var slot = a.getSlot(AbstractHorse.INVENTORY_SLOT_OFFSET + i);
				ItemStack in = slot.get();
				if (pass == 0 && !in.isEmpty() && ItemStack.isSameItemSameComponents(in, stack) && in.getCount() < in.getMaxStackSize()) {
					int n = Math.min(stack.getCount(), in.getMaxStackSize() - in.getCount());
					in.grow(n);
					stack.shrink(n);
					slot.set(in);
				} else if (pass == 1 && in.isEmpty()) {
					int n = Math.min(stack.getCount(), stack.getMaxStackSize());
					slot.set(stack.copyWithCount(n));
					stack.shrink(n);
				}
			}
		}
		return stack;
	}

	/** His animals still about. */
	private static List<AbstractChestedHorse> carriers(ServerLevel level, State s) {
		List<AbstractChestedHorse> out = new ArrayList<>();
		for (UUID id : s.animals()) {
			if (level.getEntity(id) instanceof AbstractChestedHorse a && a.isAlive() && a.hasChest()) {
				out.add(a);
			}
		}
		return out;
	}

	/** How many like {@code like} his packs hold. */
	private static int count(List<AbstractChestedHorse> carriers, ItemStack like) {
		int n = 0;
		for (AbstractChestedHorse a : carriers) {
			for (int i = 0; i < a.getInventorySize(); i++) {
				ItemStack in = a.getSlot(AbstractHorse.INVENTORY_SLOT_OFFSET + i).get();
				if (ItemStack.isSameItemSameComponents(in, like)) {
					n += in.getCount();
				}
			}
		}
		return n;
	}

	/** Up to {@code n} like {@code like} taken out of his packs. */
	private static void take(List<AbstractChestedHorse> carriers, ItemStack like, int n) {
		for (AbstractChestedHorse a : carriers) {
			for (int i = 0; i < a.getInventorySize() && n > 0; i++) {
				var slot = a.getSlot(AbstractHorse.INVENTORY_SLOT_OFFSET + i);
				ItemStack in = slot.get();
				if (ItemStack.isSameItemSameComponents(in, like)) {
					int k = Math.min(n, in.getCount());
					in.shrink(k);
					slot.set(in.isEmpty() ? ItemStack.EMPTY : in);
					n -= k;
				}
			}
		}
	}

	// ---- his counter ---------------------------------------------------------------------------------------------------

	/**
	 * (The Interact page's "Show me your wares") his counter: one offer for each of his wares his packs still hold a lot
	 * of, good for as many lots as they hold, priced in the coin of where he stands ({@link Currencies#localize}).
	 */
	static void trade(ServerPlayer player, LivingEntity e) {
		if (!(e instanceof Villager v) || v.getTradingPlayer() != null || !(v.level() instanceof ServerLevel level)) {
			return;
		}
		State s = v.getAttached(STATE);
		if (s == null) {
			return;
		}
		List<AbstractChestedHorse> carriers = carriers(level, s);
		MerchantOffers offers = v.getOffers();
		offers.clear();
		for (Ware w : s.wares()) {
			int lots = count(carriers, w.item()) / w.lot();
			if (lots > 0) {
				offers.add(new MerchantOffer(new ItemCost(Items.EMERALD, w.price()), w.item().copyWithCount(w.lot()), lots, 0, 0.05F));
			}
		}
		Currencies.localize(v, player);
		// (the town's coin may have changed how many make a lot: each offer is still good only for what the packs hold)
		for (int i = offers.size() - 1; i >= 0; i--) {
			MerchantOffer o = offers.get(i);
			int lots = count(carriers, o.getResult()) / Math.max(1, o.getResult().getCount());
			if (lots <= 0) {
				offers.remove(i);
			} else if (lots != o.getMaxUses()) {
				offers.set(i, new MerchantOffer(o.getItemCostA(), o.getItemCostB(), o.getResult(), 0, lots, 0, 0.05F));
			}
		}
		if (offers.isEmpty()) {
			Speech.sayTo(level, v, player, Component.translatable("speech.jaymoskingdoms.road_trader.sold_out"), Speech.YELLOW);
			return;
		}
		List<Integer> booked = new ArrayList<>();
		offers.forEach(o -> booked.add(o.getUses()));
		SESSIONS.put(v.getUUID(), new Session(v, booked));
		v.setTradingPlayer(player);
		v.openTradingScreen(player, v.getDisplayName(), 1);
	}

	/** Every open counter booked: what was sold leaves his packs, what was paid goes in; one closed (or {@code all}) is done. */
	private static void settleAll(boolean all) {
		for (var it = SESSIONS.entrySet().iterator(); it.hasNext();) {
			Session s = it.next().getValue();
			settle(s);
			if (all || !s.merchant().isAlive() || s.merchant().getTradingPlayer() == null) {
				// (the counter is shut: no offer is left standing for another screen to sell from unbooked)
				s.merchant().getOffers().clear();
				it.remove();
			}
		}
	}

	private static void settle(Session session) {
		Villager v = session.merchant();
		State s = v.getAttached(STATE);
		if (s == null || !(v.level() instanceof ServerLevel level)) {
			return;
		}
		List<AbstractChestedHorse> carriers = carriers(level, s);
		MerchantOffers offers = v.getOffers();
		for (int i = 0; i < offers.size() && i < session.booked().size(); i++) {
			MerchantOffer o = offers.get(i);
			int sold = o.getUses() - session.booked().get(i);
			if (sold <= 0) {
				continue;
			}
			session.booked().set(i, o.getUses());
			take(carriers, o.getResult(), o.getResult().getCount() * sold);
			List<ItemStack> paid = new ArrayList<>();
			paid.add(o.getItemCostA().itemStack().copyWithCount(o.getItemCostA().count() * sold));
			o.getItemCostB().ifPresent(b -> paid.add(b.itemStack().copyWithCount(b.count() * sold)));
			for (ItemStack p : paid) {
				ItemStack rest = p;
				for (AbstractChestedHorse a : carriers) {
					rest = put(a, rest);
					if (rest.isEmpty()) {
						break;
					}
				}
				if (!rest.isEmpty()) {
					// (his packs are full: it goes in his own pockets)
					McaCompat.stow(v, rest);
				}
			}
		}
	}

	// ---- on the road ---------------------------------------------------------------------------------------------------

	/**
	 * (From {@code Workers.step}) his step in place of his brain: fighting, getting away, minding a customer, else on to
	 * where he was sent and strolling round it, his animals at his side; gone when his time is up and nobody is near.
	 * False lets his brain have him (a talk, being down).
	 */
	static boolean step(ServerLevel level, Worker w) {
		PathfinderMob man = w.mob();
		State s = man.getAttached(STATE);
		if (s == null || Downed.isDowned(man)) {
			return false;
		}
		long now = level.getGameTime();
		Doing d = DOING.computeIfAbsent(man.getUUID(), k -> new Doing());
		for (int i = 0; i < d.timers.length; i++) {
			if (d.timers[i] > 0) {
				d.timers[i]--;
			}
		}
		if (man.tickCount % 5 == 0) {
			tend(level, man, s, d.escapeAt >= 0);
		}
		if (d.escapeAt >= 0) {
			fleeStep(level, man, s, d, now);
			return true;
		}
		LivingEntity foe = foe(level, man, s, d);
		if (foe != null) {
			if (man.getHealth() < man.getMaxHealth() * ESCAPE_SHARE) {
				escape(level, man, s, d, foe, now);
			} else {
				fight(level, man, s, d, foe, now);
			}
			return true;
		}
		if (man.getTarget() != null) {
			man.setTarget(null);
		}
		if (man.tickCount % 20 == 0 && man.getHealth() < man.getMaxHealth()) {
			man.heal(MEND);
		}
		if (!holdsTool(man, s)) {
			equip(man, s.calling());
		}
		if (McaCompat.busy(man)) {
			return false;
		}
		if (!s.managed() && now >= s.leaveAt() && man instanceof Villager v && v.getTradingPlayer() == null
			&& level.getNearestPlayer(man, GONE_RANGE) == null) {
			// (his time here is up, as the game's trader's would be: on his way, unseen)
			gone(level, man, s);
			return true;
		}
		Player near = level.getNearestPlayer(man, 4.0);
		if (near != null || man instanceof Villager v && v.getTradingPlayer() != null) {
			// (a customer: he stops and faces them)
			man.getNavigation().stop();
			if (near != null) {
				man.getLookControl().setLookAt(near, 30.0F, 30.0F);
			}
			return true;
		}
		mount(man, s);
		travel(level, man, s, d, now);
		return true;
	}

	private static boolean holdsTool(PathfinderMob man, State s) {
		return s.calling() == Style.SWORD ? man.getMainHandItem().is(Items.DIAMOND_SWORD) : CourtWizards.isStaff(man.getMainHandItem());
	}

	/** On toward where he was sent ({@link #PACE}), and once there a stroll round it now and then, as the game's trader does. */
	private static void travel(ServerLevel level, PathfinderMob man, State s, Doing d, long now) {
		BlockPos to = s.target().orElse(null);
		if (to != null) {
			double dist = Math.sqrt(to.distToCenterSqr(man.getX(), to.getY() + 0.5, man.getZ()));
			if (dist > 3.0) {
				if (man.getNavigation().isDone() || man.tickCount % 40 == 0) {
					Vec3 at = man.position(), toward = Vec3.atBottomCenterOf(to).subtract(at);
					// (a leg at a time: the whole way may be past what a path reaches)
					Vec3 leg = toward.length() > 32.0 ? at.add(toward.normalize().scale(32.0)) : Vec3.atBottomCenterOf(to);
					man.getNavigation().moveTo(leg.x, leg.y, leg.z, PACE);
				}
				return;
			}
			if (!s.managed()) {
				// (there: from now on he strolls round it)
				man.setAttached(STATE, s.withTarget(null));
			}
			return;
		}
		if (now >= d.nextStroll && man.getNavigation().isDone()) {
			d.nextStroll = now + 100 + level.getRandom().nextInt(200);
			RandomSource random = level.getRandom();
			BlockPos column = s.home().offset(random.nextInt(ROAM * 2 + 1) - ROAM, 0, random.nextInt(ROAM * 2 + 1) - ROAM);
			if (Loaded.made(level, column)) {
				BlockPos ground = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column);
				if (level.getFluidState(ground.below()).isEmpty()) {
					man.getNavigation().moveTo(ground.getX() + 0.5, ground.getY(), ground.getZ() + 0.5, PACE);
				}
			}
		}
	}

	/** One who rides is put back in the saddle once his mule is near and he isn't fighting; one who leads walks with it on his lead. */
	private static void mount(PathfinderMob man, State s) {
		if (!s.rides() || man.isPassenger() || s.mule().isEmpty() || !(man.level() instanceof ServerLevel level)) {
			return;
		}
		if (level.getEntity(s.mule().get()) instanceof AbstractHorse mule && mule.isAlive() && mule.getPassengers().isEmpty()) {
			if (man.distanceTo(mule) < 2.5) {
				if (mule.isLeashed()) {
					mule.dropLeash();
				}
				man.startRiding(mule);
			} else if (man.getNavigation().isDone() || man.tickCount % 20 == 0) {
				man.getNavigation().moveTo(mule, PACE);
			}
		}
	}

	/** His animals kept by him: one too far is brought back, one off its lead put back on (the ridden mule needs none). */
	private static void tend(ServerLevel level, PathfinderMob man, State s, boolean fleeing) {
		for (UUID id : s.animals()) {
			if (!(level.getEntity(id) instanceof Mob a) || !a.isAlive() || a.hasPassenger(man)) {
				continue;
			}
			if (!fleeing && a.distanceTo(man) > LEASH_SNAP) {
				a.teleportTo(man.getX(), man.getY(), man.getZ());
				a.getNavigation().stop();
			}
			if (!a.isLeashed()) {
				a.setLeashedTo(man, true);
			}
		}
	}

	// ---- trouble -------------------------------------------------------------------------------------------------------

	/** Whoever struck him or one of his animals is his foe (a player, or anything else). */
	private static void struck(LivingEntity victim, DamageSource source) {
		if (!(source.getEntity() instanceof LivingEntity attacker) || !(victim.level() instanceof ServerLevel level)) {
			return;
		}
		UUID owner = null;
		if (is(victim)) {
			owner = victim.getUUID();
		} else if (pack(victim)) {
			owner = ownerOf(victim);
		}
		if (owner == null || attacker.getUUID().equals(owner) || pack(attacker)) {
			return;
		}
		Doing d = DOING.computeIfAbsent(owner, k -> new Doing());
		if (d.foe == null || !(level.getEntity(d.foe) instanceof LivingEntity f) || !f.isAlive()) {
			d.foe = attacker.getUUID();
		}
	}

	private static @Nullable UUID ownerOf(Entity animal) {
		for (String t : animal.entityTags()) {
			if (t.startsWith(PACK_OF)) {
				try {
					return UUID.fromString(t.substring(PACK_OF.length()));
				} catch (IllegalArgumentException ignored) {
					return null;
				}
			}
		}
		return null;
	}

	/** His foe: one who struck him or his animals, still up and near; else a monster at him or his animals. */
	private static @Nullable LivingEntity foe(ServerLevel level, PathfinderMob man, State s, Doing d) {
		if (d.foe != null) {
			if (level.getEntity(d.foe) instanceof LivingEntity f && f.isAlive() && !Downed.isDowned(f) && f.distanceTo(man) < FOE_RANGE
				&& !(f instanceof Player p && (p.isCreative() || p.isSpectator()))) {
				return f;
			}
			// (down, gone or lost: he has bested them, and leaves them be)
			d.foe = null;
		}
		if (man.tickCount % 10 != 0) {
			return null;
		}
		List<Entity> guarded = new ArrayList<>(List.of(man));
		for (UUID id : s.animals()) {
			Entity a = level.getEntity(id);
			if (a != null) {
				guarded.add(a);
			}
		}
		for (Mob m : level.getEntitiesOfClass(Mob.class, man.getBoundingBox().inflate(MONSTER_NEAR),
			m -> m instanceof Enemy && m.isAlive() && !Downed.isDowned(m))) {
			if (guarded.contains(m.getTarget()) || m.distanceTo(man) < MONSTER_NEAR * 0.5) {
				d.foe = m.getUUID();
				return m;
			}
		}
		return null;
	}

	/** A fight: the swordsman off his mule and at them with his blade; the sorcerer keeps his distance and casts. */
	private static void fight(ServerLevel level, PathfinderMob man, State s, Doing d, LivingEntity foe, long now) {
		if (!holdsTool(man, s)) {
			equip(man, s.calling());
		}
		man.setTarget(foe);
		man.getLookControl().setLookAt(foe, 30.0F, 30.0F);
		double dist = man.distanceTo(foe);
		if (s.calling() == Style.SWORD) {
			if (man.isPassenger()) {
				man.stopRiding();
			}
			if (man.getNavigation().isDone() || man.tickCount % 10 == 0) {
				man.getNavigation().moveTo(foe, CHARGE_PACE);
			}
			if (MobCombat.handles(man)) {
				MobCombat.attackTick(man, foe);
			} else if (dist <= REACH && now >= d.nextBlow && man.getSensing().hasLineOfSight(foe)) {
				d.nextBlow = now + BLOW_EVERY;
				man.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
				man.doHurtTarget(level, foe);
			}
			return;
		}
		// the sorcerer
		if (dist < BLINK_WHEN && now >= d.nextBlink) {
			d.nextBlink = now + BLINK_COOLDOWN;
			blink(level, man, foe, KEEP_AWAY + 2.0);
			return;
		}
		boolean sees = man.getSensing().hasLineOfSight(foe);
		if (!sees || dist > Sorcery.RANGE) {
			man.getNavigation().moveTo(foe, FIGHT_PACE);
		} else if (dist < KEEP_AWAY) {
			Vec3 away = man.position().subtract(foe.position()).multiply(1.0, 0.0, 1.0);
			away = away.lengthSqr() < 1.0E-4 ? man.getLookAngle().reverse() : away.normalize();
			Vec3 to = man.position().add(away.scale(KEEP_AWAY));
			man.getNavigation().moveTo(to.x, to.y, to.z, FIGHT_PACE);
		} else {
			man.getNavigation().stop();
		}
		if (!sees || now < d.nextCast) {
			return;
		}
		d.nextCast = now + CAST_EVERY;
		man.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
		if (d.timers[Sorcery.T_WARD] <= 0) {
			Sorcery.ward(level, man, d.timers, List.of(man));
		} else if (dist <= Sorcery.CLOSE && d.timers[Sorcery.T_REPULSE] <= 0) {
			Sorcery.repulse(level, man, d.timers, e -> e == foe || e instanceof Enemy);
		} else {
			Sorcery.arcaneBolt(level, man, foe);
		}
	}

	/** The sorcerer's blink: a sigil where he stood, and he stands {@code far} off from {@code from}, on ground, a sigil there too. */
	private static void blink(ServerLevel level, PathfinderMob man, LivingEntity from, double far) {
		Vec3 away = man.position().subtract(from.position()).multiply(1.0, 0.0, 1.0);
		RandomSource random = level.getRandom();
		away = away.lengthSqr() < 1.0E-4 ? new Vec3(random.nextDouble() - 0.5, 0.0, random.nextDouble() - 0.5).normalize() : away.normalize();
		for (int tries = 0; tries < 6; tries++) {
			double turn = (random.nextDouble() - 0.5) * (tries + 1) * 0.5;
			Vec3 dir = new Vec3(away.x * Math.cos(turn) - away.z * Math.sin(turn), 0.0, away.x * Math.sin(turn) + away.z * Math.cos(turn));
			BlockPos column = BlockPos.containing(man.position().add(dir.scale(far)));
			if (!Loaded.made(level, column)) {
				continue;
			}
			BlockPos ground = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column);
			if (!level.getFluidState(ground.below()).isEmpty() || Math.abs(ground.getY() - man.getY()) > 6) {
				continue;
			}
			Fx.sigil(level, man.position().add(0.0, 0.05, 0.0), 1.2F, Sorcery.BOLT_COLOUR, 20);
			if (man.isPassenger()) {
				man.stopRiding();
			}
			man.teleportTo(ground.getX() + 0.5, ground.getY(), ground.getZ() + 0.5);
			man.getNavigation().stop();
			Fx.sigil(level, man.position().add(0.0, 0.05, 0.0), 1.2F, Sorcery.BOLT_COLOUR, 20);
			level.playSound(null, man.getX(), man.getY(), man.getZ(), SoundEvents.ILLUSIONER_MIRROR_MOVE, SoundSource.NEUTRAL, 1.0F, 1.1F);
			return;
		}
	}

	/**
	 * He gets away: smoke over him and his animals, invisibility; the swordsman onto his mule (it gallops), the
	 * sorcerer blinks off down the road. From then on he only runs ({@link #fleeStep}).
	 */
	private static void escape(ServerLevel level, PathfinderMob man, State s, Doing d, LivingEntity foe, long now) {
		d.escapeAt = now;
		man.setTarget(null);
		Fields.add(Fields.Kind.FOG, level, man.position(), SMOKE_RADIUS, 3.0, SMOKE_TICKS, man.getUUID(), null);
		for (UUID id : s.animals()) {
			if (level.getEntity(id) instanceof LivingEntity a && a.isAlive() && a.distanceTo(man) > SMOKE_RADIUS) {
				Fields.add(Fields.Kind.FOG, level, a.position(), SMOKE_RADIUS * 0.6, 3.0, SMOKE_TICKS, man.getUUID(), null);
			}
		}
		level.playSound(null, man.getX(), man.getY(), man.getZ(), SoundEvents.GENERIC_EXTINGUISH_FIRE, SoundSource.NEUTRAL, 1.2F, 0.6F);
		man.addEffect(new MobEffectInstance(MobEffects.INVISIBILITY, HIDDEN_TICKS, 0, false, false));
		Speech.say(level, man, Component.translatable(s.calling() == Style.SORCERY ? "speech.jaymoskingdoms.road_trader.vanish"
			: "speech.jaymoskingdoms.road_trader.ride_off"), Speech.YELLOW, 16.0);
		if (s.calling() == Style.SORCERY) {
			blink(level, man, foe, 14.0);
		} else if (s.mule().isPresent() && level.getEntity(s.mule().get()) instanceof AbstractHorse mule && mule.isAlive()) {
			if (mule.isLeashed()) {
				mule.dropLeash();
			}
			mule.ejectPassengers();
			man.teleportTo(mule.getX(), mule.getY(), mule.getZ());
			man.startRiding(mule);
			mule.addEffect(new MobEffectInstance(MobEffects.SPEED, ESCAPE_TICKS, 2, false, false));
			mule.addEffect(new MobEffectInstance(MobEffects.INVISIBILITY, HIDDEN_TICKS, 0, false, false));
		}
		for (UUID id : s.packs()) {
			if (level.getEntity(id) instanceof LivingEntity a) {
				a.addEffect(new MobEffectInstance(MobEffects.INVISIBILITY, HIDDEN_TICKS, 0, false, false));
				a.addEffect(new MobEffectInstance(MobEffects.SPEED, ESCAPE_TICKS, 2, false, false));
			}
		}
		Vec3 away = man.position().subtract(foe.position()).multiply(1.0, 0.0, 1.0);
		d.foe = foe.getUUID();
		run(man, away);
	}

	/** On the run: away from his foe, and gone once nobody is near or his escape has run its time. */
	private static void fleeStep(ServerLevel level, PathfinderMob man, State s, Doing d, long now) {
		if (now - d.escapeAt > ESCAPE_TICKS || level.getNearestPlayer(man, GONE_RANGE) == null) {
			level.sendParticles(ParticleTypes.CLOUD, man.getX(), man.getY() + 1.0, man.getZ(), 20, 0.6, 0.6, 0.6, 0.02);
			gone(level, man, s);
			return;
		}
		if (man.tickCount % 10 == 0) {
			Entity foe = d.foe == null ? null : level.getEntity(d.foe);
			Vec3 away = foe == null ? man.getLookAngle() : man.position().subtract(foe.position()).multiply(1.0, 0.0, 1.0);
			run(man, away);
		}
	}

	private static void run(PathfinderMob man, Vec3 away) {
		Vec3 dir = away.lengthSqr() < 1.0E-4 ? man.getLookAngle() : away.normalize();
		Vec3 to = man.position().add(dir.scale(16.0));
		man.getNavigation().moveTo(to.x, to.y, to.z, 1.0);
	}

	/** He's on his way, unseen: him, his mule and his animals with all they carry gone from the world. */
	private static void gone(ServerLevel level, PathfinderMob man, State s) {
		for (UUID id : s.animals()) {
			Entity a = level.getEntity(id);
			if (a != null) {
				a.discard();
			}
		}
		DOING.remove(man.getUUID());
		SESSIONS.remove(man.getUUID());
		McaCompat.vanish(man);
	}

	/** Killed: his animals let go with their chests (and the llamas no longer count down to go, as a released trader llama does). */
	private static void died(LivingEntity entity, DamageSource source) {
		if (!is(entity) || !(entity.level() instanceof ServerLevel level)) {
			return;
		}
		State s = entity.getAttached(STATE);
		DOING.remove(entity.getUUID());
		Session open = SESSIONS.remove(entity.getUUID());
		if (open != null) {
			settle(open);
		}
		if (s == null) {
			return;
		}
		for (UUID id : s.animals()) {
			if (level.getEntity(id) instanceof Mob a && a.isAlive()) {
				release(a);
			}
		}
	}

	/** One of his animals let go: no longer his, off his lead, and the world's to keep. */
	static void release(Mob a) {
		for (String t : List.copyOf(a.entityTags())) {
			if (t.equals(PACK_TAG) || t.startsWith(PACK_OF)) {
				a.removeTag(t);
			}
		}
		if (a.isLeashed()) {
			a.dropLeash();
		}
		if (a instanceof TraderLlama llama) {
			llama.setDespawnDelay(Integer.MAX_VALUE / 2);
		}
	}
}

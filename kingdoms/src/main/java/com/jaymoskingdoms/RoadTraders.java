package com.jaymoskingdoms;

import com.jaymoskingdoms.fight.combat.Cover;
import com.jaymoskingdoms.fight.tactics.MobCombat;
import com.jaymoskingdoms.mixin.ChestedHorseInvoker;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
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
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectCategory;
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
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.item.trading.ItemCost;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.MerchantOffers;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.BlockHitResult;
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
 * his counter showed, plus his takings. Andy: "he should retain all vanilla trade functionality too": he buys what the
 * game's trader buys ({@link Buy}), but pays only out of the coin in his packs (his purse and his takings), so he can run
 * dry; what he buys goes into his packs and is on his counter next time, at a mark-up ({@link #RESALE}). Prices are in the
 * town's coin, as every trader's ({@link Currencies#localize}).</li>
 * <li><b>He is an old hand of the road</b>, a {@link Style#SWORD swordsman} or a {@link Style#SORCERY sorcerer}. The
 * swordsman wears a doublet and mail under his coat (harness, fitted so nothing clips: {@code HarnessFit}), maybe a cloak,
 * and carries a blade of his own choosing, graded by the smith who made it ({@link #BLADE_GRADES}): a forged iron sword,
 * a rapier, a folded-steel katana from Mohknee, or one like those he deals in (he has spares in his packs). Better
 * Combat's full combo when it's there. The sorcerer is of any element but death and blood ({@link #ELEMENTS}), with its
 * staff: bolts of his element, a ring of force when you close in, a ward on himself (a restoration sorcerer mends
 * himself), a short blink out of reach. Strike him or his animals, or let a monster near, and he fights, far tougher than
 * a guard ({@link #SWORD_HEALTH}, {@link #SORCERY_HEALTH}). He stops when his foe is down: he bests you, he doesn't kill
 * you.</li>
 * <li><b>He gets away</b> when a fight goes against him ({@link #ESCAPE_SHARE} of his health): a smoke bank over him and
 * his animals, then he drinks from his kit (the game's trader's own potions, carried in his packs): milk first if he's
 * been slowed, poisoned or the like, then invisibility. The swordsman is up on his mule and gone at a gallop, the
 * sorcerer blinks off down the road; once nobody is near, the whole caravan is gone with its goods.</li>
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
	static final double SWORD_HEALTH = 80.0, SWORD_ARMOUR = 7.0, SWORD_DAMAGE = 9.0, SORCERY_HEALTH = 60.0, SORCERY_ARMOUR = 4.0;
	/** A sorcerer keeps this far from his foe, casts every this many ticks, blinks from one closer than this (ticks between blinks). */
	static final double KEEP_AWAY = 7.0, BLINK_WHEN = 2.5;
	static final int CAST_EVERY = 30, BLINK_COOLDOWN = 100;
	/** A swordsman without Better Combat: his reach, and ticks between blows. */
	static final double REACH = 2.8;
	static final int BLOW_EVERY = 16;
	/** Under this share of his health he gets away. */
	static final float ESCAPE_SHARE = 0.35F;
	/** The smoke's radius and how long it hangs (ticks); how long an escape may take before he is gone anyway. */
	static final double SMOKE_RADIUS = 5.0;
	static final int SMOKE_TICKS = 160, ESCAPE_TICKS = 260;
	/** He is gone from his escape once no player is this near (blocks). */
	static final double GONE_RANGE = 28.0;
	/** A monster this near him or his animals is a foe; a foe further than this (or one he lost) is let go. */
	static final double MONSTER_NEAR = 8.0, FOE_RANGE = 32.0;
	/** Out of a fight he mends this much every second. */
	static final float MEND = 1.0F;
	/** Pack animals further than this from him are brought back. */
	static final double LEASH_SNAP = 8.0;
	/** The land's goods he carries besides the game's trader wares: rolls; and the emeralds in his purse (least, most). */
	static final int LAND_ROLLS = 4, PURSE_MIN = 8, PURSE_MAX = 16;
	/** What he asks for a lot he bought: what he paid for it, and this share more (at least one emerald more). */
	static final float RESALE = 0.5F;
	/** His blade's grade, drawn by these weights (poor, well, expert, perfect, masterwork): an old hand carries a good one. */
	static final int[] BLADE_GRADES = {0, 30, 45, 20, 5};
	/** One who deals in blades: how many spares he carries (least, most), and what one costs (emeralds, and more for each grade up). */
	static final int SPARES_MIN = 1, SPARES_MAX = 2, BLADE_PRICE = 10, BLADE_PRICE_GRADE = 4;
	/** His kit (not for sale): potions of invisibility and buckets of milk; how long a drink takes him (ticks). */
	static final int KIT_INVISIBILITY = 2, KIT_MILK = 1, DRINK_TICKS = 16;
	/** Share of road traders who are sorcerers (the rest swordsmen), and who ride rather than lead the mule. */
	static final float SORCERY_SHARE = 0.5F, RIDE_SHARE = 0.5F;
	/** (Mythos p4) What a sorcerer asks for one of his element's explosives blueprints, and how many he carries. */
	static final int BLUEPRINT_PRICE = 6, BLUEPRINT_STOCK = 2;
	// ================================================================================================================

	/** Tags: a road trader, his calling, a pack animal of his, and (with his id after it) whose. */
	public static final String TAG = "jaymoskingdoms.road_trader", SORCERER_TAG = "jaymoskingdoms.road_sorcerer",
		SWORD_TAG = "jaymoskingdoms.road_swordsman", PACK_TAG = "jaymoskingdoms.road_pack", PACK_OF = "jaymoskingdoms.road_pack_of.";

	enum Style {
		SWORD, SORCERY
	}

	/** A sorcerer's elements (Andy: "he should vary between them all. just no blood or death magic"); arcane is the wizard's own. */
	static final String ARCANE = "arcane", RESTORATION = "restoration";
	static final List<String> ELEMENTS = List.of(ARCANE, "fire", "water", "earth", "air", "lightning", "ice", RESTORATION);
	/** The blades: the iron sword, Powers' rapier and longsword, WeaponMod's katana (each only where its mod is). */
	static final String RAPIER = "jaymospowers:iron_rapier", LONGSWORD = "jaymospowers:iron_longsword", KATANA = "weaponmod:katana.iron";

	/** One of his wares: the thing (count 1), how many to a lot, and its price in emeralds (the town's coin when the counter opens). */
	record Ware(ItemStack item, int lot, int price) {
		static final Codec<Ware> CODEC = RecordCodecBuilder.create(i -> i.group(
				ItemStack.CODEC.fieldOf("item").forGetter(Ware::item),
				Codec.INT.fieldOf("lot").forGetter(Ware::lot),
				Codec.INT.fieldOf("price").forGetter(Ware::price))
			.apply(i, Ware::new));
	}

	/** One thing he buys, as the game's trader does: what he asks for (a lot of it), what he pays (emeralds), how many lots more he'll take. */
	record Buy(ItemCost cost, int pay, int left) {
		static final Codec<Buy> CODEC = RecordCodecBuilder.create(i -> i.group(
				ItemCost.CODEC.fieldOf("cost").forGetter(Buy::cost),
				Codec.INT.fieldOf("pay").forGetter(Buy::pay),
				Codec.INT.fieldOf("left").forGetter(Buy::left))
			.apply(i, Buy::new));

		/** One of the thing, as it goes into his packs. */
		ItemStack item() {
			return this.cost.itemStack().copyWithCount(1);
		}
	}

	/**
	 * A road trader's lot, kept on him: his calling (0 sword, 1 sorcery), when he leaves (game time), where he's going,
	 * his mule, his pack animals, his wares, whether he rides, whether a {@link RoamingCaravans roaming caravan} leads him
	 * (then it says when he goes), his blade or staff, a sorcerer's element, and what he buys.
	 */
	record State(int style, long leaveAt, Optional<BlockPos> target, BlockPos home, Optional<UUID> mule, List<UUID> packs, List<Ware> wares,
		boolean rides, boolean managed, ItemStack tool, String element, List<Buy> buys) {
		static final Codec<State> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.INT.fieldOf("style").forGetter(State::style),
				Codec.LONG.fieldOf("leave_at").forGetter(State::leaveAt),
				BlockPos.CODEC.optionalFieldOf("target").forGetter(State::target),
				BlockPos.CODEC.fieldOf("home").forGetter(State::home),
				UUIDUtil.CODEC.optionalFieldOf("mule").forGetter(State::mule),
				UUIDUtil.CODEC.listOf().optionalFieldOf("packs", List.of()).forGetter(State::packs),
				Ware.CODEC.listOf().optionalFieldOf("wares", List.of()).forGetter(State::wares),
				Codec.BOOL.optionalFieldOf("rides", false).forGetter(State::rides),
				Codec.BOOL.optionalFieldOf("managed", false).forGetter(State::managed),
				ItemStack.OPTIONAL_CODEC.optionalFieldOf("tool", ItemStack.EMPTY).forGetter(State::tool),
				Codec.STRING.optionalFieldOf("element", ARCANE).forGetter(State::element),
				Buy.CODEC.listOf().optionalFieldOf("buys", List.of()).forGetter(State::buys))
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
				this.managed, this.tool, this.element, this.buys);
		}

		State withGoods(List<Ware> wares, List<Buy> buys) {
			return new State(this.style, this.leaveAt, this.target, this.home, this.mule, this.packs, List.copyOf(wares), this.rides, this.managed,
				this.tool, this.element, List.copyOf(buys));
		}

		/** What he fights with: his blade or staff (an old save without one: an iron sword or a wizard's staff). */
		ItemStack weapon() {
			if (!this.tool.isEmpty()) {
				return this.tool.copy();
			}
			return this.calling() == Style.SWORD ? new ItemStack(Items.IRON_SWORD) : new ItemStack(Arcana.WIZARD_STAFF);
		}
	}

	public static final AttachmentType<State> STATE = AttachmentRegistry.create(JaymosKingdoms.id("road_trader"),
		builder -> builder.persistent(State.CODEC));
	/**
	 * The packs a raft trader keeps by him aboard ({@link TraderRafts}), in place of a mule and llamas: his wares, his
	 * purse and his kit, slot by slot ({@link #CARRIED_SLOTS}, as much as a mule and two llamas carry).
	 */
	static final AttachmentType<List<ItemStack>> CARRIED = AttachmentRegistry.create(JaymosKingdoms.id("road_trader_carried"),
		builder -> builder.persistent(ItemStack.OPTIONAL_CODEC.listOf()));
	static final int CARRIED_SLOTS = 45;
	/** A raft trader's time aboard: he never goes of himself while his raft is his ({@link State#leaveAt}). */
	static final long NEVER = Long.MAX_VALUE / 4;
	/** Set ashore at last ({@link #ashore}), he stays about the landing this long before he's on his way (a day). */
	static final long ASHORE_STAYS = 24000L;

	/** What's going on with him now (not saved: a fight or an escape ends with a restart). */
	private static final class Doing {
		@Nullable UUID foe;
		long escapeAt = -1L;
		long nextCast, nextBlink, nextBlow, nextStroll;
		final int[] timers = new int[Sorcery.TIMERS];
		/** On the run: what he still means to drink from his kit, and when the one in his hand is down. */
		final List<ItemStack> drinks = new ArrayList<>();
		long drunkAt = -1L;
	}

	private static final Map<UUID, Doing> DOING = new HashMap<>();
	/** The game's wandering traders just sent ({@code WanderingTraderSpawnerMixin}), made road traders at the end of the tick. */
	private static final List<WanderingTrader> FRESH = new ArrayList<>();

	/**
	 * An open counter: whose, each offer's uses when last booked, and what each offer is: one of his wares (its place in
	 * {@link State#wares}) or, as {@code -1 - n}, the {@code n}th thing he buys.
	 */
	private record Session(Villager merchant, List<Integer> booked, List<Integer> source) {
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
		return arrive(level, at, yaw, wares, target, stays, managed, false);
	}

	/**
	 * A raft trader ({@link TraderRafts}): a road trader in all but his animals, who keeps his packs by him aboard
	 * ({@link #CARRIED}) and never goes of himself. {@code wares}: the game trader's he stands in for (null: a fresh set).
	 * Null without MCA.
	 */
	static @Nullable PathfinderMob afloat(ServerLevel level, Vec3 at, float yaw, @Nullable MerchantOffers wares) {
		return arrive(level, at, yaw, wares, BlockPos.containing(at), NEVER, false, true);
	}

	private static @Nullable PathfinderMob arrive(ServerLevel level, Vec3 at, float yaw, @Nullable MerchantOffers wares, BlockPos target, long stays,
		boolean managed, boolean afloat) {
		if (!McaCompat.LOADED) {
			return null;
		}
		RandomSource random = level.getRandom();
		Style style = random.nextFloat() < SORCERY_SHARE ? Style.SORCERY : Style.SWORD;
		PathfinderMob man = McaCompat.roadTrader(level, at, yaw, List.of(TAG, style == Style.SORCERY ? SORCERER_TAG : SWORD_TAG));
		if (man == null) {
			return null;
		}
		// his goods: the game's trader wares (what it sells, and what it buys), then the land's
		List<Ware> list = new ArrayList<>();
		List<Buy> buys = new ArrayList<>();
		List<ItemStack> load = new ArrayList<>();
		MerchantOffers offers = wares != null ? wares : freshWares(level);
		for (MerchantOffer o : offers) {
			ItemStack result = o.getResult();
			ItemStack cost = o.getItemCostA().itemStack();
			if (result.isEmpty() || cost.isEmpty() || o.getItemCostB().isPresent()) {
				continue;
			}
			if (result.is(Items.EMERALD) && !cost.is(Items.EMERALD)) {
				// (what the game's trader buys: he pays out of his packs)
				buys.add(new Buy(o.getItemCostA(), result.getCount(), Math.max(1, o.getMaxUses())));
			} else if (cost.is(Items.EMERALD) && !result.is(Items.EMERALD)) {
				list.add(new Ware(result.copyWithCount(1), result.getCount(), Math.max(1, cost.getCount())));
				load.add(result.copyWithCount(result.getCount() * Math.max(1, o.getMaxUses())));
			}
		}
		// his blade or staff (a swordsman who deals in blades has spares of his own among his wares)
		String element = style == Style.SORCERY ? ELEMENTS.get(random.nextInt(ELEMENTS.size())) : ARCANE;
		ItemStack tool = style == Style.SORCERY ? staff(element) : blade(random, list, load);
		arm(man, style, tool);
		// (Mythos p4) a sorcerer of one of the blueprint elements has a few of his element's blueprints to sell
		if (style == Style.SORCERY && com.jaymoskingdoms.powder.Explosives.BLUEPRINTS.get(element) instanceof net.minecraft.world.item.Item print) {
			list.add(new Ware(new ItemStack(print), 1, BLUEPRINT_PRICE));
			load.add(new ItemStack(print, BLUEPRINT_STOCK));
		}
		if (style == Style.SWORD) {
			harness(man, random);
		}
		Climate climate = Climate.at(level, BlockPos.containing(at));
		// (a pedlar of Mohknee, or a caravan's man there, dresses for its roads)
		if (climate == Climate.CHERRY || com.jaymoskingdoms.seas.Mohknee.on(level, BlockPos.containing(at))) {
			TownWear.traveller(man);
		}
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
		// his purse and his kit, carried in the mule's chest with the rest
		List<ItemStack> purse = List.of(new ItemStack(Items.EMERALD, PURSE_MIN + random.nextInt(PURSE_MAX - PURSE_MIN + 1)),
			PotionContents.createItemStack(Items.POTION, Potions.INVISIBILITY).copyWithCount(KIT_INVISIBILITY), new ItemStack(Items.MILK_BUCKET, KIT_MILK));
		AbstractChestedHorse mule = afloat ? null : animal(level, man, EntityTypes.MULE, true);
		List<UUID> packs = new ArrayList<>();
		List<AbstractChestedHorse> carriers = new ArrayList<>();
		for (int i = 0; i < (afloat ? 0 : 2); i++) {
			AbstractChestedHorse llama = animal(level, man, EntityTypes.TRADER_LLAMA, false);
			if (llama != null) {
				packs.add(llama.getUUID());
				carriers.add(llama);
			}
		}
		if (afloat) {
			// (no animals aboard a raft: he keeps his packs by him)
			man.setAttached(CARRIED, List.copyOf(java.util.Collections.nCopies(CARRIED_SLOTS, ItemStack.EMPTY)));
			List<Pack> his = List.of(new CarriedPack(man));
			stow(his, purse);
			stow(his, load);
		} else if (mule != null) {
			carriers.add(mule);
			stow(packs(List.of(mule)), purse);
		} else {
			stow(packs(carriers), purse);
		}
		// (what won't fit isn't carried, so it isn't sold either)
		if (!afloat) {
			stow(packs(carriers), load);
		}
		boolean rides = mule != null && random.nextFloat() < RIDE_SHARE;
		man.setAttached(STATE, new State(style.ordinal(), stays >= NEVER ? NEVER : level.getGameTime() + stays, Optional.of(target), target,
			Optional.ofNullable(mule == null ? null : mule.getUUID()), packs, list, rides, managed, tool, element, buys));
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
	private static void arm(PathfinderMob man, Style style, ItemStack tool) {
		boolean sword = style == Style.SWORD;
		set(man, Attributes.MAX_HEALTH, sword ? SWORD_HEALTH : SORCERY_HEALTH);
		set(man, Attributes.ARMOR, sword ? SWORD_ARMOUR : SORCERY_ARMOUR);
		if (sword) {
			set(man, Attributes.ATTACK_DAMAGE, SWORD_DAMAGE);
		}
		man.setHealth(man.getMaxHealth());
		man.setAttached(Veterans.GRADE, Veterans.KNIGHT);
		man.setItemSlot(EquipmentSlot.MAINHAND, tool.copy());
		man.setDropChance(EquipmentSlot.MAINHAND, 0.0F);
	}

	/** His blade or his staff back in his hand. */
	private static void equip(PathfinderMob man, State s) {
		man.setItemSlot(EquipmentSlot.MAINHAND, s.weapon());
		man.setDropChance(EquipmentSlot.MAINHAND, 0.0F);
	}

	/** A sorcerer's staff: his element's iron staff (with Spell Engine), else a wizard's. */
	private static ItemStack staff(String element) {
		if (!element.equals(ARCANE)) {
			var item = BuiltInRegistries.ITEM.getOptional(JaymosKingdoms.id("iron_" + element + "_staff"));
			if (item.isPresent()) {
				return new ItemStack(item.get());
			}
		}
		return new ItemStack(Arcana.WIZARD_STAFF);
	}

	/**
	 * A swordsman's blade, one of four ways (Andy: "all these"): a forged iron sword, a rapier, a folded-steel katana, or a
	 * blade like the ones he deals in, with {@link #SPARES_MIN}-{@link #SPARES_MAX} spares put among his wares ({@code wares},
	 * {@code load}). A way whose mod isn't here falls to the iron sword. Each blade is graded ({@link #BLADE_GRADES}).
	 */
	private static ItemStack blade(RandomSource random, List<Ware> wares, List<ItemStack> load) {
		ItemStack rapier = item(RAPIER), katana = item(KATANA), longsword = item(LONGSWORD);
		ItemStack blade = switch (random.nextInt(4)) {
			case 1 -> rapier;
			case 2 -> katana;
			case 3 -> {
				List<ItemStack> kinds = new ArrayList<>(List.of(new ItemStack(Items.IRON_SWORD)));
				for (ItemStack k : List.of(rapier, katana, longsword)) {
					if (!k.isEmpty()) {
						kinds.add(k);
					}
				}
				ItemStack kind = kinds.get(random.nextInt(kinds.size()));
				int spares = SPARES_MIN + random.nextInt(SPARES_MAX - SPARES_MIN + 1);
				for (int i = 0; i < spares; i++) {
					ItemStack spare = kind.copy();
					int grade = grade(spare, random);
					wares.add(new Ware(spare.copy(), 1, BLADE_PRICE + Math.max(0, grade - 1) * BLADE_PRICE_GRADE));
					load.add(spare);
				}
				yield kind.copy();
			}
			default -> ItemStack.EMPTY;
		};
		if (blade.isEmpty()) {
			blade = new ItemStack(Items.IRON_SWORD);
		}
		grade(blade, random);
		return blade;
	}

	/** One of {@code id}, or empty where its mod isn't here. */
	private static ItemStack item(String id) {
		return BuiltInRegistries.ITEM.getOptional(Identifier.parse(id)).map(ItemStack::new).orElse(ItemStack.EMPTY);
	}

	private static boolean lookedForGrades;
	private static @Nullable MethodHandle rollGrade, setGrade;

	/** Jaymo's Tinkering's grade on {@code stack}, drawn by {@link #BLADE_GRADES} (by reflection): its place (0 poor .. 4 masterwork), or -1 without Powers. */
	private static int grade(ItemStack stack, RandomSource random) {
		if (!lookedForGrades) {
			lookedForGrades = true;
			if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				try {
					Class<?> grade = Class.forName("com.jaymospowers.tinkering.smithing.Grade");
					rollGrade = MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.tinkering.smithing.GradedLoot"), "roll",
						MethodType.methodType(grade, RandomSource.class, int[].class));
					setGrade = MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.tinkering.smithing.Grades"), "set",
						MethodType.methodType(void.class, ItemStack.class, grade));
				} catch (ReflectiveOperationException | LinkageError e) {
					JaymosKingdoms.LOGGER.warn("RoadTraders: couldn't reach Jaymo's Tinkering's grades; road traders' blades go ungraded", e);
				}
			}
		}
		if (rollGrade == null || setGrade == null) {
			return -1;
		}
		try {
			Object g = rollGrade.invoke(random, BLADE_GRADES);
			setGrade.invoke(stack, g);
			return ((Enum<?>)g).ordinal();
		} catch (Throwable e) {
			JaymosKingdoms.LOGGER.warn("RoadTraders: couldn't grade a blade", e);
			return -1;
		}
	}

	/**
	 * A swordsman's harness under his coat (Andy: "yes, with no clipping"): a padded doublet and mail, maybe a cloak, all
	 * harness pieces, which {@code HarnessFit} and {@code McaUnderArmour} fit to his body and to each other.
	 */
	private static void harness(PathfinderMob man, RandomSource random) {
		List<ItemStack> on = new ArrayList<>();
		on.add(HeraldryArmour.stack(random.nextBoolean() ? "arming_doublet" : "aketon"));
		on.add(HeraldryArmour.stack(random.nextBoolean() ? "mail_haubergeon" : "jazerant"));
		if (random.nextFloat() < 0.6F) {
			on.add(HeraldryArmour.stack("cloak"));
		}
		on.removeIf(ItemStack::isEmpty);
		Harness.dress(man, on.toArray(ItemStack[]::new));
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

	/**
	 * One of his packs: a chest on one of his animals, or (a raft trader's, {@link TraderRafts}) the packs he keeps by
	 * him aboard ({@link #CARRIED}), slot by slot.
	 */
	interface Pack {
		int size();

		ItemStack get(int i);

		void set(int i, ItemStack stack);
	}

	/** A pack animal's chest. */
	private record AnimalPack(AbstractChestedHorse a) implements Pack {
		@Override
		public int size() {
			return this.a.getInventorySize();
		}

		@Override
		public ItemStack get(int i) {
			return this.a.getSlot(AbstractHorse.INVENTORY_SLOT_OFFSET + i).get();
		}

		@Override
		public void set(int i, ItemStack stack) {
			this.a.getSlot(AbstractHorse.INVENTORY_SLOT_OFFSET + i).set(stack);
		}
	}

	/** The packs he keeps by him ({@link #CARRIED}), written back to him as they change. */
	private record CarriedPack(LivingEntity man) implements Pack {
		@Override
		public int size() {
			return CARRIED_SLOTS;
		}

		@Override
		public ItemStack get(int i) {
			List<ItemStack> all = this.man.getAttachedOrElse(CARRIED, List.of());
			return i < all.size() ? all.get(i) : ItemStack.EMPTY;
		}

		@Override
		public void set(int i, ItemStack stack) {
			List<ItemStack> all = new ArrayList<>(this.man.getAttachedOrElse(CARRIED, List.of()));
			while (all.size() < CARRIED_SLOTS) {
				all.add(ItemStack.EMPTY);
			}
			all.set(i, stack);
			this.man.setAttached(CARRIED, List.copyOf(all));
		}
	}

	private static List<Pack> packs(List<AbstractChestedHorse> animals) {
		List<Pack> out = new ArrayList<>();
		for (AbstractChestedHorse a : animals) {
			out.add(new AnimalPack(a));
		}
		return out;
	}

	/** {@code goods} put into the first packs with room; what doesn't fit is left behind. */
	private static void stow(List<Pack> into, List<ItemStack> goods) {
		for (ItemStack g : goods) {
			ItemStack rest = g.copy();
			for (Pack a : into) {
				rest = put(a, rest);
				if (rest.isEmpty()) {
					break;
				}
			}
		}
	}

	/** {@code stack} into {@code a}, topping up like stacks first; what didn't fit comes back. */
	private static ItemStack put(Pack a, ItemStack stack) {
		int size = a.size();
		for (int pass = 0; pass < 2 && !stack.isEmpty(); pass++) {
			for (int i = 0; i < size && !stack.isEmpty(); i++) {
				ItemStack in = a.get(i).copy();
				if (pass == 0 && !in.isEmpty() && ItemStack.isSameItemSameComponents(in, stack) && in.getCount() < in.getMaxStackSize()) {
					int n = Math.min(stack.getCount(), in.getMaxStackSize() - in.getCount());
					in.grow(n);
					stack.shrink(n);
					a.set(i, in);
				} else if (pass == 1 && in.isEmpty()) {
					int n = Math.min(stack.getCount(), stack.getMaxStackSize());
					a.set(i, stack.copyWithCount(n));
					stack.shrink(n);
				}
			}
		}
		return stack;
	}

	/** His packs: his animals' chests (those still about), and what he keeps by him aboard a raft ({@link #CARRIED}). */
	private static List<Pack> carriers(ServerLevel level, LivingEntity man, State s) {
		List<Pack> out = new ArrayList<>();
		for (UUID id : s.animals()) {
			if (level.getEntity(id) instanceof AbstractChestedHorse a && a.isAlive() && a.hasChest()) {
				out.add(new AnimalPack(a));
			}
		}
		if (man.hasAttached(CARRIED)) {
			out.add(new CarriedPack(man));
		}
		return out;
	}

	/** How many like {@code like} his packs hold. */
	private static int count(List<Pack> carriers, ItemStack like) {
		int n = 0;
		for (Pack a : carriers) {
			for (int i = 0; i < a.size(); i++) {
				ItemStack in = a.get(i);
				if (ItemStack.isSameItemSameComponents(in, like)) {
					n += in.getCount();
				}
			}
		}
		return n;
	}

	/** Up to {@code n} like {@code like} taken out of his packs. */
	private static void take(List<Pack> carriers, ItemStack like, int n) {
		for (Pack a : carriers) {
			for (int i = 0; i < a.size() && n > 0; i++) {
				ItemStack in = a.get(i).copy();
				if (ItemStack.isSameItemSameComponents(in, like)) {
					int k = Math.min(n, in.getCount());
					in.shrink(k);
					a.set(i, in.isEmpty() ? ItemStack.EMPTY : in);
					n -= k;
				}
			}
		}
	}

	// ---- his counter ---------------------------------------------------------------------------------------------------

	/**
	 * (The Interact page's "Show me your wares") his counter: one offer for each of his wares his packs still hold a lot
	 * of, good for as many lots as they hold; then what he buys, each good for as many lots as he has asked for and the
	 * coin in his packs still covers (shared out in order, so all of them together never come to more than he holds).
	 * Everything priced in the coin of where he stands ({@link Currencies#localize}).
	 */
	static void trade(ServerPlayer player, LivingEntity e) {
		if (!(e instanceof Villager v) || v.getTradingPlayer() != null || !(v.level() instanceof ServerLevel level)) {
			return;
		}
		State s = v.getAttached(STATE);
		if (s == null) {
			return;
		}
		List<Pack> carriers = carriers(level, v, s);
		MerchantOffers offers = v.getOffers();
		offers.clear();
		List<Integer> source = new ArrayList<>();
		for (int i = 0; i < s.wares().size(); i++) {
			Ware w = s.wares().get(i);
			int lots = count(carriers, w.item()) / w.lot();
			if (lots > 0) {
				offers.add(new MerchantOffer(new ItemCost(Items.EMERALD, w.price()), w.item().copyWithCount(w.lot()), lots, 0, 0.05F));
				source.add(i);
			}
		}
		for (int i = 0; i < s.buys().size(); i++) {
			Buy b = s.buys().get(i);
			if (b.left() > 0) {
				offers.add(new MerchantOffer(b.cost(), new ItemStack(Items.EMERALD, b.pay()), b.left(), 0, 0.05F));
				source.add(-1 - i);
			}
		}
		Currencies.localize(v, player);
		// (the town's coin may have changed how many make a lot: each offer is still good only for what the packs hold)
		long purse = purse(carriers);
		for (int i = offers.size() - 1; i >= 0; i--) {
			MerchantOffer o = offers.get(i);
			int from = source.get(i);
			if (from >= 0) {
				int lots = count(carriers, o.getResult()) / Math.max(1, o.getResult().getCount());
				if (lots <= 0) {
					offers.remove(i);
					source.remove(i);
				} else if (lots != o.getMaxUses()) {
					offers.set(i, new MerchantOffer(o.getItemCostA(), o.getItemCostB(), o.getResult(), 0, lots, 0, 0.05F));
				}
			}
		}
		// (what he buys, in order: each takes what it may pay of the coin that's left; none left, it shows as closed)
		for (int i = 0; i < offers.size(); i++) {
			MerchantOffer o = offers.get(i);
			int from = source.get(i);
			if (from >= 0) {
				continue;
			}
			long each = milli(o.getResult());
			int lots = each <= 0L ? 0 : (int)Math.min(s.buys().get(-1 - from).left(), purse / each);
			purse -= lots * each;
			offers.set(i, new MerchantOffer(o.getItemCostA(), o.getItemCostB(), o.getResult(), 0, lots, 0, 0.05F));
		}
		if (offers.isEmpty()) {
			Speech.sayTo(level, v, player, Component.translatable("speech.jaymoskingdoms.road_trader.sold_out"), Speech.YELLOW);
			return;
		}
		List<Integer> booked = new ArrayList<>();
		offers.forEach(o -> booked.add(o.getUses()));
		SESSIONS.put(v.getUUID(), new Session(v, booked, source));
		v.setTradingPlayer(player);
		v.openTradingScreen(player, v.getDisplayName(), 1);
	}

	/** {@code stack}'s worth in thousandths of an emerald, if it's a coin a town takes (the emerald too); else 0. */
	private static long milli(ItemStack stack) {
		Currency c = stack.isEmpty() ? null : Currency.byItem(stack.getItem());
		return c != null && c.human() ? (long)stack.getCount() * c.base : 0L;
	}

	/** The worth of the coin in his packs (thousandths of an emerald). */
	private static long purse(List<Pack> carriers) {
		long milli = 0L;
		for (Pack a : carriers) {
			for (int i = 0; i < a.size(); i++) {
				milli += milli(a.get(i));
			}
		}
		return milli;
	}

	/**
	 * {@code milli} of coin taken out of his packs (what he paid out across the counter): the coin he paid in first, then
	 * any other, the smallest first; what he took over the sum comes back as change in {@code change}'s coin.
	 */
	private static void spend(List<Pack> carriers, long milli, ItemStack paidIn, PathfinderMob v) {
		long need = milli;
		Currency in = Currency.byItem(paidIn.getItem());
		List<Currency> order = new ArrayList<>();
		if (in != null) {
			order.add(in);
		}
		List<Currency> rest = new ArrayList<>(List.of(Currency.values()));
		rest.sort(java.util.Comparator.comparingInt(c -> c.base));
		for (Currency c : rest) {
			if (c.human() && !order.contains(c)) {
				order.add(c);
			}
		}
		for (Currency c : order) {
			for (Pack a : carriers) {
				for (int i = 0; i < a.size() && need > 0L; i++) {
					ItemStack coin = a.get(i).copy();
					if (coin.isEmpty() || !coin.is(c.item())) {
						continue;
					}
					int k = (int)Math.min(coin.getCount(), (need + c.base - 1L) / c.base);
					coin.shrink(k);
					a.set(i, coin.isEmpty() ? ItemStack.EMPTY : coin);
					need -= (long)k * c.base;
				}
			}
		}
		if (need < 0L && in != null) {
			for (ItemStack change : Currencies.pay(in, -need).stacks()) {
				keep(carriers, change, v);
			}
		}
	}

	/** {@code stack} into his packs; what won't fit, into his own pockets. */
	private static void keep(List<Pack> carriers, ItemStack stack, PathfinderMob v) {
		ItemStack rest = stack;
		for (Pack a : carriers) {
			rest = put(a, rest);
			if (rest.isEmpty()) {
				return;
			}
		}
		McaCompat.stow(v, rest);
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

	/**
	 * What went over his counter since last booked: a ware sold leaves his packs and the coin goes in; a thing he bought
	 * goes into his packs (and onto his wares, if it isn't one already, at {@link #RESALE} over what he paid), and the coin
	 * he paid comes out of them.
	 */
	private static void settle(Session session) {
		Villager v = session.merchant();
		State s = v.getAttached(STATE);
		if (s == null || !(v.level() instanceof ServerLevel level)) {
			return;
		}
		List<Pack> carriers = carriers(level, v, s);
		MerchantOffers offers = v.getOffers();
		List<Ware> wares = new ArrayList<>(s.wares());
		List<Buy> buys = new ArrayList<>(s.buys());
		boolean changed = false;
		for (int i = 0; i < offers.size() && i < session.booked().size() && i < session.source().size(); i++) {
			MerchantOffer o = offers.get(i);
			int sold = o.getUses() - session.booked().get(i);
			if (sold <= 0) {
				continue;
			}
			session.booked().set(i, o.getUses());
			List<ItemStack> paid = new ArrayList<>();
			paid.add(o.getItemCostA().itemStack().copyWithCount(o.getItemCostA().count() * sold));
			o.getItemCostB().ifPresent(b -> paid.add(b.itemStack().copyWithCount(b.count() * sold)));
			int from = session.source().get(i);
			if (from >= 0) {
				take(carriers, o.getResult(), o.getResult().getCount() * sold);
			} else {
				spend(carriers, milli(o.getResult()) * sold, o.getResult(), v);
				int n = -1 - from;
				Buy b = buys.get(n);
				buys.set(n, new Buy(b.cost(), b.pay(), Math.max(0, b.left() - sold)));
				if (wares.stream().noneMatch(w -> ItemStack.isSameItemSameComponents(w.item(), b.item()))) {
					wares.add(new Ware(b.item(), b.cost().count(), b.pay() + Math.max(1, Math.round(b.pay() * RESALE))));
				}
				changed = true;
			}
			for (ItemStack p : paid) {
				keep(carriers, p, v);
			}
		}
		if (changed) {
			v.setAttached(STATE, s.withGoods(wares, buys));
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
			equip(man, s);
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
		if (man.getVehicle() instanceof com.jaymoskingdoms.sailing.Ship) {
			// (a raft trader at his helm: his raft takes him where he goes, TraderRafts)
			return true;
		}
		mount(man, s);
		travel(level, man, s, d, now);
		return true;
	}

	/**
	 * A raft trader who sold his raft ({@link TraderRafts}) set ashore at {@code at}: a road trader of the land from now on,
	 * strolling round where he landed with his packs by him, and on his way after {@link #ASHORE_STAYS}.
	 */
	static void ashore(ServerLevel level, PathfinderMob man, BlockPos at) {
		State s = man.getAttached(STATE);
		if (s == null) {
			return;
		}
		man.setAttached(STATE, new State(s.style(), level.getGameTime() + ASHORE_STAYS, Optional.empty(), at, s.mule(), s.packs(), s.wares(), s.rides(),
			s.managed(), s.tool(), s.element(), s.buys()));
		man.setHomeTo(at, ROAM);
	}

	private static boolean holdsTool(PathfinderMob man, State s) {
		return ItemStack.isSameItem(man.getMainHandItem(), s.weapon());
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
			equip(man, s);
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
			if (com.jaymoskingdoms.BetterCombatBridge.fight(man, foe, now >= d.nextBlow)) {
				return;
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
		if (s.element().equals(RESTORATION) && d.timers[Sorcery.T_MEND] <= 0 && man.getHealth() < man.getMaxHealth() * 0.7F) {
			Sorcery.mend(level, man, d.timers, List.of(man));
		} else if (d.timers[Sorcery.T_WARD] <= 0) {
			Sorcery.ward(level, man, d.timers, List.of(man));
		} else if (dist <= Sorcery.CLOSE && d.timers[Sorcery.T_REPULSE] <= 0) {
			Sorcery.repulse(level, man, d.timers, e -> e == foe || e instanceof Enemy);
		} else {
			bolt(level, man, s, foe);
		}
	}

	/**
	 * A bolt of his element: the wizard's arcane bolt, else a beam in the element's look that strikes as a Sorcerer's sigil
	 * does ({@link Spellcraft#strike}: fire sets alight, ice freezes, lightning chains...); restoration's burns the undead
	 * twice over. Where his own animals stand near the foe, the element's spread is held back (only the bolt lands).
	 */
	private static void bolt(ServerLevel level, PathfinderMob man, State s, LivingEntity foe) {
		String element = s.element();
		if (element.equals(ARCANE)) {
			Sorcery.arcaneBolt(level, man, foe);
			return;
		}
		Mana.ripple(man, Mana.HARM);
		level.playSound(null, man.getX(), man.getY(), man.getZ(), Spellcraft.sound(element), SoundSource.NEUTRAL, 0.9F, 1.1F);
		BlockHitResult cover = Cover.takesBolt(level, man, foe);
		if (cover != null) {
			Sorcery.beam(level, man, cover.getLocation(), Spellcraft.particle(element));
			Cover.stuck(level, cover, foe);
			return;
		}
		Sorcery.beam(level, man, foe.getBoundingBox().getCenter(), Spellcraft.particle(element));
		boolean undead = element.equals(RESTORATION) && Restoration.undead(foe);
		foe.hurtServer(level, level.damageSources().indirectMagic(man, man), undead ? Sorcery.BOLT_DAMAGE * 2.0F : Sorcery.BOLT_DAMAGE);
		boolean ownNear = false;
		for (UUID id : s.animals()) {
			if (level.getEntity(id) instanceof LivingEntity a && a.distanceTo(foe) < 6.0F) {
				ownNear = true;
				break;
			}
		}
		if (!element.equals(RESTORATION) && !ownNear) {
			Spellcraft.strike(level, man, foe, element, true);
		} else {
			level.sendParticles(Spellcraft.particle(element), foe.getX(), foe.getY(0.6), foe.getZ(), 12, 0.3, 0.3, 0.3, 0.05);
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
	 * He gets away: smoke over him and his animals, a drink from his kit ({@link #drink}); the swordsman onto his mule (it
	 * gallops), the sorcerer blinks off down the road. From then on he only runs ({@link #fleeStep}).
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
		// his kit, drunk in the smoke: milk first if he's been hampered (it would wash the invisibility off after), then invisibility
		d.drinks.clear();
		d.drunkAt = -1L;
		List<Pack> carriers = carriers(level, man, s);
		boolean hampered = man.getActiveEffects().stream().anyMatch(e -> e.getEffect().value().getCategory() == MobEffectCategory.HARMFUL);
		ItemStack milk = new ItemStack(Items.MILK_BUCKET), potion = PotionContents.createItemStack(Items.POTION, Potions.INVISIBILITY);
		if (hampered && count(carriers, milk) > 0) {
			d.drinks.add(milk);
		}
		if (count(carriers, potion) > 0) {
			d.drinks.add(potion);
		}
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
		}
		drink(level, man, s, d, now);
		for (UUID id : s.packs()) {
			if (level.getEntity(id) instanceof LivingEntity a) {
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
		drink(level, man, s, d, now);
		if (man.tickCount % 10 == 0) {
			Entity foe = d.foe == null ? null : level.getEntity(d.foe);
			Vec3 away = foe == null ? man.getLookAngle() : man.position().subtract(foe.position()).multiply(1.0, 0.0, 1.0);
			run(man, away);
		}
	}

	/**
	 * His kit, one drink at a time ({@link #DRINK_TICKS} each, the bottle at his lips, the game's drinking sound): when one
	 * is down it does what it does (milk washes every effect off, a potion gives its own), it leaves his packs and the
	 * empty bottle or bucket goes back in, as the game's trader keeps his.
	 */
	private static void drink(ServerLevel level, PathfinderMob man, State s, Doing d, long now) {
		if (d.drinks.isEmpty()) {
			return;
		}
		ItemStack sip = d.drinks.getFirst();
		if (d.drunkAt < 0L) {
			d.drunkAt = now + DRINK_TICKS;
			man.setItemSlot(EquipmentSlot.MAINHAND, sip.copy());
		}
		if ((now - d.drunkAt) % 4 == 0) {
			level.playSound(null, man.getX(), man.getY(), man.getZ(), SoundEvents.GENERIC_DRINK.value(), SoundSource.NEUTRAL, 0.6F, 1.0F + (level.getRandom().nextFloat() - 0.5F) * 0.2F);
		}
		if (now < d.drunkAt) {
			return;
		}
		d.drinks.removeFirst();
		d.drunkAt = -1L;
		List<Pack> carriers = carriers(level, man, s);
		if (count(carriers, sip) > 0) {
			take(carriers, sip, 1);
			if (sip.is(Items.MILK_BUCKET)) {
				man.removeAllEffects();
				keep(carriers, new ItemStack(Items.BUCKET), man);
			} else {
				PotionContents contents = sip.get(net.minecraft.core.component.DataComponents.POTION_CONTENTS);
				if (contents != null) {
					contents.forEachEffect(man::addEffect, 1.0F);
				}
				keep(carriers, new ItemStack(Items.GLASS_BOTTLE), man);
			}
		}
		if (d.drinks.isEmpty()) {
			equip(man, s);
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
		// (a raft trader's packs were on him: they fall where he fell)
		for (ItemStack stack : entity.getAttachedOrElse(CARRIED, List.<ItemStack>of())) {
			if (!stack.isEmpty()) {
				entity.spawnAtLocation(level, stack.copy());
			}
		}
		entity.removeAttached(CARRIED);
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

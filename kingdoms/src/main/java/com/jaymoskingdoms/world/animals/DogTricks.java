package com.jaymoskingdoms.world.animals;

import com.jaymoskingdoms.Crowd;
import com.jaymoskingdoms.Downed;
import com.jaymoskingdoms.JaymosKingdoms;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.animal.wolf.Wolf;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.trading.ItemCost;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.MerchantOffers;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

/**
 * The dog's tricks (Andy's pick E12, after Fable II): sit, beg, roll over, play dead, backflip and fetch. Called on the
 * small whistle wheel (the ] wheel's Dog slot), each to your nearest dog within {@link #CALL_RANGE}.
 * <ul>
 * <li><b>Taught by practice</b>: call a trick it doesn't know and it has a go and gets it wrong; give it a treat (any meat it
 * eats) within {@link #TREAT_TICKS} and that's a lesson. {@link #LESSONS} lessons and it knows it.</li>
 * <li><b>Or from a book</b>: a {@link #BOOK} (a librarian or a shepherd sells a few) read beside your dog teaches it the
 * trick in it at once.</li>
 * <li>A trick done in front of folk makes them laugh ({@link Crowd}, the funny scale); a botched one, a little.</li>
 * </ul>
 * Fetch: it runs for the nearest thing lying on the ground (the newest first), brings it back in its mouth and drops it at
 * your feet.
 */
public final class DogTricks {
	/** The tricks, in the wheel's order. */
	public enum Trick {
		SIT(60), BEG(60), ROLL_OVER(26), PLAY_DEAD(90), BACKFLIP(20), FETCH(20 * 20);

		public final int ticks;

		Trick(int ticks) {
			this.ticks = ticks;
		}

		public String key() {
			return name().toLowerCase(Locale.ROOT);
		}

		public static @Nullable Trick of(String key) {
			for (Trick t : values()) {
				if (t.key().equals(key)) {
					return t;
				}
			}
			return null;
		}
	}

	static final double CALL_RANGE = 24.0, FETCH_RANGE = 16.0, READ_RANGE = 8.0, MOUTH = 1.4;
	/** Lessons to learn a trick; a botched try lasts this long, and a treat counts this long after it (ticks). */
	public static final int LESSONS = 10;
	static final int BOTCH_TICKS = 30, TREAT_TICKS = 20 * 8;
	/** Books: who sells them, how many, for how much. */
	static final java.util.Set<String> SELLERS = java.util.Set.of("librarian", "shepherd");
	static final int STOCKED = 2, PRICE = 3, USES = 3, XP = 2;
	static final float PRICE_MULTIPLIER = 0.05F;
	static final String KEY = "trick";
	static final int LINES = 3;

	/** A dog's lessons per trick (known at {@link #LESSONS}). Kept, and seen by everyone (the wheel shows what yours knows). */
	public static final AttachmentType<Map<String, Integer>> LESSONS_DONE = AttachmentRegistry.create(JaymosKingdoms.id("dog_tricks"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Codec.INT))
			.syncWith(ByteBufCodecs.<io.netty.buffer.ByteBuf, String, Integer, Map<String, Integer>>map(HashMap::new, ByteBufCodecs.STRING_UTF8, ByteBufCodecs.VAR_INT),
				AttachmentSyncPredicate.all()));
	/** The trick a dog is doing: its start (game time) times 16, plus the trick, plus 8 for a botched one. Seen, not kept. */
	public static final AttachmentType<Long> DOING = AttachmentRegistry.create(JaymosKingdoms.id("dog_trick"),
		builder -> builder.syncWith(ByteBufCodecs.VAR_LONG, AttachmentSyncPredicate.all()));
	/** What a fetching dog has in its mouth. Seen, not kept (dropped if it dies or stops). */
	public static final AttachmentType<ItemStack> CARRIED = AttachmentRegistry.create(JaymosKingdoms.id("dog_carried"),
		builder -> builder.syncWith(ItemStack.OPTIONAL_STREAM_CODEC, AttachmentSyncPredicate.all()));

	public static Item BOOK;

	/** A lesson waiting on a treat: the dog, the trick, until when. Not kept. */
	private record Lesson(UUID dog, Trick trick, long until) {
	}

	private static final Map<UUID, Lesson> WAITING = new HashMap<>();
	private static final Map<Wolf, Boolean> GIVEN = new WeakHashMap<>();

	/** The whistle wheel's pick: a trick for the nearest dog. */
	public record Call(int trick) implements CustomPacketPayload {
		public static final Type<Call> TYPE = new Type<>(JaymosKingdoms.id("dog_trick_call"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Call> CODEC = CustomPacketPayload.codec(
			(p, buf) -> buf.writeVarInt(p.trick), buf -> new Call(buf.readVarInt()));

		@Override
		public Type<? extends CustomPacketPayload> type() {
			return TYPE;
		}
	}

	private DogTricks() {
	}

	/** A book teaching one trick: read it beside your dog and it knows it. */
	static final class Book extends Item {
		Book(Properties properties) {
			super(properties);
		}

		@Override
		public Component getName(ItemStack stack) {
			Trick t = trickOf(stack);
			return t == null ? super.getName(stack)
				: Component.translatable("item.jaymoskingdoms.hound_schooling.of", Component.translatable("dog.jaymoskingdoms.trick." + t.key()));
		}

		@Override
		public InteractionResult use(Level level, Player player, InteractionHand hand) {
			ItemStack held = player.getItemInHand(hand);
			Trick t = trickOf(held);
			if (t == null) {
				return InteractionResult.PASS;
			}
			if (player instanceof ServerPlayer sp) {
				Wolf dog = nearestDog(sp, READ_RANGE);
				level.playSound(null, sp.blockPosition(), SoundEvents.BOOK_PAGE_TURN, SoundSource.PLAYERS, 1.0F, 1.0F);
				if (dog != null && !knows(dog, t)) {
					learn(sp.level(), dog, t);
					if (!sp.hasInfiniteMaterials()) {
						held.shrink(1);
					}
				}
			}
			return InteractionResult.SUCCESS;
		}
	}

	public static void register() {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, JaymosKingdoms.id("hound_schooling"));
		BOOK = Registry.register(BuiltInRegistries.ITEM, key, new Book(new Item.Properties().setId(key).stacksTo(1)));
		PayloadTypeRegistry.serverboundPlay().register(Call.TYPE, Call.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Call.TYPE, (payload, context) -> call(context.player(), payload.trick()));
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity instanceof Wolf wolf && !GIVEN.containsKey(wolf)) {
				GIVEN.put(wolf, true);
				((com.jaymoskingdoms.mixin.MobAccessor)wolf).jaymoskingdoms$goals().addGoal(1, new Perform(wolf));
			}
		});
		UseEntityCallback.EVENT.register((player, world, hand, entity, hit) -> {
			if (world.isClientSide() || !(player instanceof ServerPlayer sp)) {
				return InteractionResult.PASS;
			}
			if (hand == InteractionHand.MAIN_HAND && entity instanceof Villager v && v.isAlive() && !v.isBaby() && v.getTradingPlayer() == null) {
				stock(v);
				return InteractionResult.PASS;
			}
			if (entity instanceof Wolf wolf && wolf.isOwnedBy(sp) && treat(sp, wolf, player.getItemInHand(hand))) {
				return InteractionResult.SUCCESS;
			}
			return InteractionResult.PASS;
		});
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (entity instanceof Wolf wolf) {
				drop(wolf);
			}
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> WAITING.clear());
	}

	// ---- what a dog knows ----------------------------------------------------------------------------------------------

	public static int lessons(Wolf dog, Trick t) {
		return dog.getAttachedOrElse(LESSONS_DONE, Map.of()).getOrDefault(t.key(), 0);
	}

	public static boolean knows(Wolf dog, Trick t) {
		return lessons(dog, t) >= LESSONS;
	}

	private static void learn(ServerLevel level, Wolf dog, Trick t) {
		Map<String, Integer> m = new HashMap<>(dog.getAttachedOrElse(LESSONS_DONE, Map.of()));
		m.put(t.key(), LESSONS);
		dog.setAttached(LESSONS_DONE, Map.copyOf(m));
		level.sendParticles(ParticleTypes.HEART, dog.getX(), dog.getY() + 0.8, dog.getZ(), 4, 0.3, 0.2, 0.3, 0.0);
		Hounds.bark(level, dog);
	}

	/** Your nearest dog, grown, on its feet and free. */
	static @Nullable Wolf nearestDog(ServerPlayer player, double range) {
		Wolf best = null;
		double bestD = range * range;
		for (Wolf w : player.level().getEntitiesOfClass(Wolf.class, player.getBoundingBox().inflate(range),
			w -> w.isAlive() && w.isOwnedBy(player) && !w.isBaby() && !Downed.isDowned(w) && !w.isPassenger())) {
			double d = w.distanceToSqr(player);
			if (d < bestD) {
				best = w;
				bestD = d;
			}
		}
		return best;
	}

	/** Whether {@code dog} is in the middle of a trick. */
	public static boolean busy(Wolf dog) {
		return dog.hasAttached(DOING);
	}

	public static @Nullable Trick doing(Wolf dog) {
		Long v = dog.getAttached(DOING);
		return v == null ? null : Trick.values()[(int)(v & 7) % Trick.values().length];
	}

	public static boolean botched(long v) {
		return (v & 8) != 0;
	}

	// ---- calling one ---------------------------------------------------------------------------------------------------

	private static void call(ServerPlayer player, int index) {
		if (index < 0 || index >= Trick.values().length || !player.isAlive() || player.isSpectator()) {
			return;
		}
		Trick t = Trick.values()[index];
		ServerLevel level = player.level();
		whistle(level, player);
		Wolf dog = nearestDog(player, CALL_RANGE);
		if (dog == null) {
			return;
		}
		boolean knows = knows(dog, t);
		drop(dog);
		dog.setOrderedToSit(false);
		dog.setInSittingPose(false);
		dog.getNavigation().stop();
		dog.setAttached(DOING, level.getGameTime() * 16L + t.ordinal() + (knows ? 0 : 8));
		if (!knows) {
			// it has a go and gets it wrong: now a treat makes it a lesson
			WAITING.put(player.getUUID(), new Lesson(dog.getUUID(), t, level.getGameTime() + TREAT_TICKS));
			dog.setIsInterested(true);
		} else if (t == Trick.BACKFLIP && dog.onGround()) {
			dog.setDeltaMovement(dog.getDeltaMovement().add(0.0, 0.62, 0.0));
			dog.needsSync = true;
		}
		if (t != Trick.FETCH || !knows) {
			// folk watching laugh: a trick done is a turn played to the crowd
			Crowd.expressed(player, "dog_" + t.key(), "funny", knows ? 1 : 0);
		}
	}

	/** The whistle: Jaymo's Powers' own, or a high flute without it. */
	private static void whistle(ServerLevel level, ServerPlayer player) {
		SoundEvent s = BuiltInRegistries.SOUND_EVENT.getValue(Identifier.fromNamespaceAndPath("jaymospowers", "emote.whistle"));
		if (s != null) {
			level.playSound(null, player.blockPosition(), s, SoundSource.PLAYERS, 0.8F, 1.3F);
		} else {
			level.playSound(null, player.blockPosition(), SoundEvents.NOTE_BLOCK_FLUTE.value(), SoundSource.PLAYERS, 0.8F, 1.8F);
		}
	}

	/** A treat for {@code dog} just after a botched try: a lesson. True if it was one (the treat is eaten). */
	private static boolean treat(ServerPlayer player, Wolf dog, ItemStack held) {
		Lesson l = WAITING.get(player.getUUID());
		if (l == null || !l.dog.equals(dog.getUUID()) || player.level().getGameTime() > l.until || held.isEmpty() || !dog.isFood(held)) {
			return false;
		}
		WAITING.remove(player.getUUID());
		ServerLevel level = player.level();
		if (!player.hasInfiniteMaterials()) {
			held.shrink(1);
		}
		dog.heal(1.0F);
		level.playSound(null, dog.blockPosition(), SoundEvents.GENERIC_EAT.value(), SoundSource.NEUTRAL, 0.7F, 1.2F);
		Map<String, Integer> m = new HashMap<>(dog.getAttachedOrElse(LESSONS_DONE, Map.of()));
		int done = m.merge(l.trick.key(), 1, Integer::sum);
		dog.setAttached(LESSONS_DONE, Map.copyOf(m));
		if (done >= LESSONS) {
			learn(level, dog, l.trick);
		} else {
			level.sendParticles(ParticleTypes.HAPPY_VILLAGER, dog.getX(), dog.getY() + 0.8, dog.getZ(), 3, 0.3, 0.2, 0.3, 0.0);
		}
		return true;
	}

	/** Puts down what a fetching dog has in its mouth. */
	static void drop(Wolf dog) {
		ItemStack carried = dog.getAttached(CARRIED);
		if (carried != null && !carried.isEmpty() && dog.level() instanceof ServerLevel level) {
			ItemEntity item = new ItemEntity(level, dog.getX(), dog.getY() + 0.3, dog.getZ(), carried.copy());
			item.setDefaultPickUpDelay();
			level.addFreshEntity(item);
		}
		dog.removeAttached(CARRIED);
	}

	/** Doing the trick: still for the poses (they're drawn on the client), running about for fetch. */
	static final class Perform extends Goal {
		private final Wolf dog;
		private @Nullable ItemEntity target;
		private int ticks;

		Perform(Wolf dog) {
			this.dog = dog;
			this.setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK, Flag.JUMP));
		}

		@Override
		public boolean canUse() {
			return busy(dog);
		}

		@Override
		public boolean canContinueToUse() {
			return busy(dog) && dog.isAlive() && !Downed.isDowned(dog);
		}

		@Override
		public void start() {
			ticks = 0;
			target = null;
		}

		@Override
		public void stop() {
			dog.removeAttached(DOING);
			dog.setIsInterested(false);
			if (dog.hasAttached(CARRIED)) {
				drop(dog);
			}
			dog.getNavigation().stop();
		}

		@Override
		public boolean requiresUpdateEveryTick() {
			return true;
		}

		@Override
		public void tick() {
			Long v = dog.getAttached(DOING);
			if (v == null || !(dog.level() instanceof ServerLevel level)) {
				return;
			}
			ticks++;
			Trick t = doing(dog);
			boolean botch = botched(v);
			ServerPlayer owner = Hounds.owner(dog);
			if (botch || t != Trick.FETCH) {
				if (owner != null) {
					dog.getLookControl().setLookAt(owner, 30.0F, 30.0F);
				}
				dog.getNavigation().stop();
				if (ticks >= (botch ? BOTCH_TICKS : t.ticks)) {
					dog.removeAttached(DOING);
				}
				return;
			}
			fetch(level, owner);
		}

		private void fetch(ServerLevel level, @Nullable ServerPlayer owner) {
			if (owner == null || ticks > Trick.FETCH.ticks) {
				dog.removeAttached(DOING);
				return;
			}
			ItemStack carried = dog.getAttached(CARRIED);
			if (carried != null && !carried.isEmpty()) {
				// back to you, and down at your feet
				if (dog.distanceToSqr(owner) <= 2.2 * 2.2) {
					ItemEntity item = new ItemEntity(level, owner.getX(), owner.getY() + 0.2, owner.getZ(), carried.copy());
					item.setNoPickUpDelay();
					level.addFreshEntity(item);
					dog.removeAttached(CARRIED);
					Hounds.bark(level, dog);
					Crowd.expressed(owner, "dog_fetch", "funny", 1);
					dog.removeAttached(DOING);
				} else if (ticks % 10 == 0) {
					dog.getNavigation().moveTo(owner, 1.3);
				}
				return;
			}
			if (target == null || !target.isAlive()) {
				target = null;
				ItemEntity newest = null;
				for (ItemEntity e : level.getEntitiesOfClass(ItemEntity.class, dog.getBoundingBox().inflate(FETCH_RANGE),
					e -> e.isAlive() && !e.getItem().isEmpty() && e.distanceToSqr(owner) > 3.0 * 3.0)) {
					if (newest == null || e.getAge() < newest.getAge()) {
						newest = e;
					}
				}
				if (newest == null) {
					// nothing to fetch: it looks about, and gives up
					dog.setIsInterested(true);
					if (ticks > 40) {
						dog.removeAttached(DOING);
					}
					return;
				}
				target = newest;
			}
			if (dog.distanceToSqr(target) <= MOUTH * MOUTH) {
				ItemStack one = target.getItem().split(1);
				if (target.getItem().isEmpty()) {
					target.discard();
				}
				dog.setAttached(CARRIED, one);
				level.playSound(null, dog.blockPosition(), SoundEvents.ITEM_PICKUP, SoundSource.NEUTRAL, 0.4F, 1.4F);
				target = null;
			} else if (ticks % 10 == 0) {
				dog.getNavigation().moveTo(target, 1.4);
			}
		}
	}

	// ---- books ---------------------------------------------------------------------------------------------------------

	static @Nullable Trick trickOf(ItemStack stack) {
		if (BOOK == null || !stack.is(BOOK)) {
			return null;
		}
		CustomData data = stack.get(DataComponents.CUSTOM_DATA);
		return data == null ? null : Trick.of(data.copyTag().getStringOr(KEY, ""));
	}

	static ItemStack book(Trick t) {
		ItemStack stack = new ItemStack(BOOK);
		CompoundTag tag = new CompoundTag();
		tag.putString(KEY, t.key());
		stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
		return stack;
	}

	/** Puts {@code v}'s books on their trades, once, if they sell them. */
	private static void stock(Villager v) {
		String job = BuiltInRegistries.VILLAGER_PROFESSION.getKey(v.getVillagerData().profession().value()).getPath();
		if (!SELLERS.contains(job)) {
			return;
		}
		MerchantOffers offers = v.getOffers();
		for (MerchantOffer offer : offers) {
			if (offer.getResult().is(BOOK)) {
				return;
			}
		}
		List<Trick> tricks = new ArrayList<>(List.of(Trick.values()));
		Collections.shuffle(tricks, new Random(v.getUUID().getMostSignificantBits()));
		for (Trick t : tricks.subList(0, STOCKED)) {
			offers.add(new MerchantOffer(new ItemCost(Items.EMERALD, PRICE), book(t), USES, XP, PRICE_MULTIPLIER));
		}
	}
}

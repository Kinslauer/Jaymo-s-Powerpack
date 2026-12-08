package com.jaymoskingdoms;

import com.mojang.serialization.Codec;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.Filterable;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.WrittenBookContent;

/** A subject comes first. The second movement asks the way or asks what came before. */
final class DeepbornSigns {
	private static final String PREFIX = "deepborn.jaymoskingdoms.";
	private static final int BEAT = Casting.TICKS + 3;
	private static final Map<UUID, Exchange> ACTIVE = new HashMap<>();

	private enum Subject {
		HOUSE("house", Items.BED.pick(DyeColor.CYAN), Casting.Gesture.DRAW),
		ROAD("road", Items.WOOL.pick(DyeColor.GRAY), Casting.Gesture.SWEEP),
		WATCH("watch", Items.ECHO_SHARD, Casting.Gesture.WARD);

		final String key;
		final Item icon;
		final Casting.Gesture gesture;

		Subject(String key, Item icon, Casting.Gesture gesture) {
			this.key = key;
			this.icon = icon;
			this.gesture = gesture;
		}
	}

	private enum Ending {
		WHERE("where", Casting.Gesture.GIVE, Casting.Gesture.PUSH),
		PAST("past", Casting.Gesture.GROUND, Casting.Gesture.DRAW),
		TELL("tell", Casting.Gesture.RAISE, Casting.Gesture.GIVE);

		final String key;
		final Casting.Gesture sign, reply;

		Ending(String key, Casting.Gesture sign, Casting.Gesture reply) {
			this.key = key;
			this.sign = sign;
			this.reply = reply;
		}
	}

	private static final AttachmentType<Long> LEARNED = AttachmentRegistry.create(JaymosKingdoms.id("learned_deepborn_signs"),
		builder -> builder.persistent(Codec.LONG).copyOnDeath());

	private enum Phrase {
		SIGN_HOUSE_WHERE(Subject.HOUSE, Ending.WHERE, Hails.Act.SIGN_HOUSE_WHERE),
		SIGN_HOUSE_PAST(Subject.HOUSE, Ending.PAST, Hails.Act.SIGN_HOUSE_PAST),
		SIGN_HOUSE_TELL(Subject.HOUSE, Ending.TELL, Hails.Act.SIGN_HOUSE_TELL),
		SIGN_ROAD_WHERE(Subject.ROAD, Ending.WHERE, Hails.Act.SIGN_ROAD_WHERE),
		SIGN_ROAD_PAST(Subject.ROAD, Ending.PAST, Hails.Act.SIGN_ROAD_PAST),
		SIGN_ROAD_TELL(Subject.ROAD, Ending.TELL, Hails.Act.SIGN_ROAD_TELL),
		SIGN_WATCH_WHERE(Subject.WATCH, Ending.WHERE, Hails.Act.SIGN_WATCH_WHERE),
		SIGN_WATCH_PAST(Subject.WATCH, Ending.PAST, Hails.Act.SIGN_WATCH_PAST),
		SIGN_WATCH_TELL(Subject.WATCH, Ending.TELL, Hails.Act.SIGN_WATCH_TELL);

		final Subject topic;
		final Ending ending;
		final Hails.Act act;

		Phrase(Subject topic, Ending ending, Hails.Act act) {
			this.topic = topic;
			this.ending = ending;
			this.act = act;
		}

		static Phrase of(Subject topic, Ending ending) {
			for (Phrase phrase : values()) {
				if (phrase.topic == topic && phrase.ending == ending) {
					return phrase;
				}
			}
			throw new IllegalArgumentException("Unknown sign " + topic + " " + ending);
		}
	}

	static long knownActs(ServerPlayer player) {
		return player.getAttachedOrElse(LEARNED, 0L);
	}

	static void perform(ServerPlayer player, LivingEntity listener, Hails.Act act) {
		for (Phrase phrase : Phrase.values()) {
			if (phrase.act == act && (knownActs(player) & act.bit()) != 0) {
				if (busy(player) || busy(listener)) {
					player.sendOverlayMessage(words("busy"));
				} else {
					begin(player, listener, phrase.topic, phrase.ending);
				}
				return;
			}
		}
	}

	private record Exchange(LivingEntity asker, LivingEntity listener, Subject topic, Ending ending, long start) {
		boolean together() {
			return asker.isAlive() && listener.isAlive() && asker.level() == listener.level()
				&& asker.distanceToSqr(listener) <= 64 && asker.hasLineOfSight(listener);
		}

		void beat(int index) {
			LivingEntity signer = index < 2 ? asker : listener;
			LivingEntity facing = index < 2 ? listener : asker;
			if (signer instanceof Folk folk) {
				folk.getNavigation().stop();
				folk.getLookControl().setLookAt(facing, 90, 90);
			}
			Casting.Gesture motion = switch (index) {
				case 0, 2 -> topic.gesture;
				case 1 -> ending.sign;
				default -> ending.reply;
			};
			Casting.hands(signer, motion, index == 3);
			if (index == 1 || index == 3) {
				String line = (index == 1 ? "ask." : "answer.") + topic.key + "." + ending.key;
				for (ServerPlayer watcher : ((ServerLevel) signer.level()).players()) {
					if (watcher.distanceToSqr(signer) <= 100 && (watcher == signer || watcher.hasLineOfSight(signer))) {
						Component caption = words(line);
						if (resident(signer) && !watcher.isSpectator() && (index == 1 || watcher == asker)) {
							Hails.Act act = Phrase.of(topic, ending).act;
							long known = knownActs(watcher);
							if ((known & act.bit()) == 0) {
								watcher.setAttached(LEARNED, known | act.bit());
								caption = Component.translatable(PREFIX + "learned", caption);
							}
						}
						watcher.sendOverlayMessage(caption);
					}
				}
			}
		}
	}

	static boolean resident(LivingEntity entity) {
		return entity instanceof Folk && entity.entityTags().contains("deepborn_landing");
	}

	static void atHome(Folk folk, ServerLevel level) {
		if (!folk.hasHome()) {
			folk.setHomeTo(folk.blockPosition(), 8);
		}
		if ((folk.tickCount + folk.getId()) % 400 != 0 || busy(folk) || level.getNearestPlayer(folk, 12) == null) {
			return;
		}
		for (Folk neighbour : level.getEntitiesOfClass(Folk.class, folk.getBoundingBox().inflate(6), DeepbornSigns::resident)) {
			if (neighbour != folk && folk.hasLineOfSight(neighbour) && !busy(neighbour)) {
				begin(folk, neighbour, Subject.values()[folk.getRandom().nextInt(Subject.values().length)], Ending.values()[folk.getRandom().nextInt(Ending.values().length)]);
				return;
			}
		}
	}

	private static boolean busy(LivingEntity entity) {
		return ACTIVE.containsKey(entity.getUUID()) || ACTIVE.values().stream().anyMatch(e -> e.listener == entity);
	}

	private static void begin(LivingEntity asker, LivingEntity listener, Subject topic, Ending ending) {
		Exchange exchange = new Exchange(asker, listener, topic, ending, asker.level().getGameTime());
		ACTIVE.put(asker.getUUID(), exchange);
		exchange.beat(0);
	}

	static void register() {
		var first = JaymosKingdoms.id("deepborn_signs");
		UseEntityCallback.EVENT.addPhaseOrdering(first, Event.DEFAULT_PHASE);
		UseEntityCallback.EVENT.register(first, (player, level, hand, entity, hit) -> {
			if (!(player instanceof ServerPlayer sp) || hand != InteractionHand.MAIN_HAND || player.isSpectator()
				|| !(entity instanceof LivingEntity listener) || !player.hasLineOfSight(entity)) {
				return InteractionResult.PASS;
			}
			boolean local = resident(listener);
			boolean signPartner = VillagerHeritage.of(listener) == Heritage.Kind.DEEPBORN
				|| listener instanceof Player && Heritage.is(sp, Heritage.Kind.DEEPBORN);
			if (!local && (!sp.isShiftKeyDown() || !signPartner)) {
				return InteractionResult.PASS;
			}
			if (local && player.getMainHandItem().is(Items.FRIEND_POTTERY_SHERD)) {
				givePlan(sp);
			} else if (player.getMainHandItem().isEmpty()) {
				if (!local && knownActs(sp) == 0) {
					sp.sendOverlayMessage(words("needs_lesson"));
					return InteractionResult.SUCCESS;
				}
				sp.openMenu(new SimpleMenuProvider((id, inventory, p) -> new SignsMenu(id, inventory, listener, knownActs(sp)), words("menu")));
			} else {
				return InteractionResult.PASS;
			}
			return InteractionResult.SUCCESS;
		});
		ServerTickEvents.END_SERVER_TICK.register(server -> ACTIVE.values().removeIf(exchange -> {
			long age = exchange.asker.level().getGameTime() - exchange.start;
			if (!exchange.together() || age < 0 || age >= BEAT * 4) {
				return true;
			}
			if (age > 0 && age % BEAT == 0) {
				int index = (int) (age / BEAT);
				// Another player chooses their own reply.
				if (index >= 2 && (exchange.listener instanceof Player || VillagerHeritage.of(exchange.listener) != Heritage.Kind.DEEPBORN)) {
					return true;
				}
				exchange.beat(index);
			}
			return false;
		}));
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> ACTIVE.clear());
	}

	private static Component words(String key) {
		return Component.translatable(PREFIX + key);
	}

	private static void givePlan(ServerPlayer player) {
		ItemStack book = new ItemStack(Items.WRITTEN_BOOK);
		book.set(DataComponents.WRITTEN_BOOK_CONTENT, new WrittenBookContent(Filterable.passThrough("The Listening Streets"),
			"The upper landing", 0, List.of(Filterable.passThrough(words("plan.street")), Filterable.passThrough(words("plan.signs"))), true));
		player.getMainHandItem().consume(1, player);
		if (!player.getInventory().add(book)) {
			player.drop(book, false, net.minecraft.util.Prediction.SERVER_ONLY);
		}
	}

	private static final class SignsMenu extends ChestMenu {
		private final LivingEntity listener;
		private final SimpleContainer signs;
		private Subject subject;

		SignsMenu(int id, Inventory inventory, LivingEntity listener, long known) {
			this(id, inventory, listener, known, new SimpleContainer(9));
		}

		private SignsMenu(int id, Inventory inventory, LivingEntity listener, long known, SimpleContainer signs) {
			super(MenuType.GENERIC_9x1, id, inventory, signs, 1);
			this.listener = listener;
			this.signs = signs;
			for (Phrase phrase : Phrase.values()) {
				if (resident(listener) || (known & phrase.act.bit()) != 0) {
					Subject topic = phrase.topic;
					option(topic.ordinal(), topic.icon, topic.key);
				}
			}
		}

		private void option(int slot, Item item, String label) {
			ItemStack icon = new ItemStack(item);
			icon.set(DataComponents.CUSTOM_NAME, words(label));
			signs.setItem(slot, icon);
		}

		@Override
		public void clicked(int slot, int button, ContainerInput input, Player player) {
			if (!(player instanceof ServerPlayer sp) || input != ContainerInput.PICKUP || !stillValid(player)
				|| slot < 0 || slot >= signs.getContainerSize() || signs.getItem(slot).isEmpty()) {
				return;
			}
			if (subject == null && slot >= 0 && slot < Subject.values().length) {
				subject = Subject.values()[slot];
				signs.clearContent();
				for (Phrase phrase : Phrase.values()) {
					if (phrase.topic == subject && (resident(listener) || (knownActs(sp) & phrase.act.bit()) != 0)) {
						switch (phrase.ending) {
							case WHERE -> option(3, Items.COMPASS, "where");
							case TELL -> option(4, Items.OPEN_EYEBLOSSOM, "tell." + subject.key);
							case PAST -> option(5, Items.BOOK, "past");
						}
					}
				}
			} else if (subject != null && slot >= 3 && slot <= 5) {
				sp.closeContainer();
				if (busy(player) || busy(listener)) {
					sp.sendOverlayMessage(words("busy"));
				} else {
					Ending ending = switch (slot) {
						case 3 -> Ending.WHERE;
						case 4 -> Ending.TELL;
						default -> Ending.PAST;
					};
					if (resident(listener)) {
						begin(sp, listener, subject, ending);
					} else {
						Hails.Act act = Phrase.of(subject, ending).act;
						if ((knownActs(sp) & act.bit()) == 0) {
							sp.sendOverlayMessage(words("needs_lesson"));
						} else {
							perform(sp, listener, act);
						}
					}
				}
			}
		}

		@Override
		public ItemStack quickMoveStack(Player player, int slot) {
			return ItemStack.EMPTY;
		}

		@Override
		public boolean stillValid(Player player) {
			return listener.isAlive() && listener.level() == player.level() && player.distanceToSqr(listener) <= 64 && player.hasLineOfSight(listener);
		}
	}

	private DeepbornSigns() {
	}
}

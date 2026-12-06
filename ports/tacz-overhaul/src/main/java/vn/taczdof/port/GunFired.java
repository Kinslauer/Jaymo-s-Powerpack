package vn.taczdof.port;

import cn.sh1rocu.tacz.api.LogicalSide;
import com.tacz.guns.api.event.common.GunFireEvent;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.EventFactory;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;

/**
 * A shot that went off. TaCZ 1.1 posted a {@code GunFirePostEvent} after the bullets left; TaCZ: Refabricated only posts
 * {@link GunFireEvent} before them, and a listener may still cancel it. So each fire event is noted, and once the tick is
 * over the ones nobody cancelled are handed to {@link #SERVER} or {@link #CLIENT} listeners, by the side that fired.
 */
public final class GunFired {
	public static final Event<Consumer<GunFireEvent>> SERVER = event();
	public static final Event<Consumer<GunFireEvent>> CLIENT = event();
	private static final List<GunFireEvent> serverShots = new ArrayList<>();
	private static final List<GunFireEvent> clientShots = new ArrayList<>();
	private static boolean registered;

	private GunFired() {
	}

	private static Event<Consumer<GunFireEvent>> event() {
		return EventFactory.createArrayBacked(Consumer.class, listeners -> fired -> {
			for (Consumer<GunFireEvent> listener : listeners) {
				listener.accept(fired);
			}
		});
	}

	public static void register() {
		if (registered) {
			return;
		}
		registered = true;
		GunFireEvent.CALLBACK.register(fired -> {
			List<GunFireEvent> shots = fired.getLogicalSide() == LogicalSide.SERVER ? serverShots : clientShots;
			synchronized (shots) {
				if (shots.size() < 1024) {
					shots.add(fired);
				}
			}
		});
		ServerTickEvents.END_SERVER_TICK.register(server -> drain(serverShots, SERVER));
	}

	/** Called at the end of each client tick by the client entrypoint. */
	public static void drainClient() {
		drain(clientShots, CLIENT);
	}

	private static void drain(List<GunFireEvent> shots, Event<Consumer<GunFireEvent>> to) {
		List<GunFireEvent> batch;
		synchronized (shots) {
			if (shots.isEmpty()) {
				return;
			}
			batch = new ArrayList<>(shots);
			shots.clear();
		}
		for (GunFireEvent fired : batch) {
			if (!fired.isCanceled()) {
				to.invoker().accept(fired);
			}
		}
	}
}

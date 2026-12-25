package com.jaymostinkering.neo.bus;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

/**
 * Stands in for NeoForge's event buses. {@link #MOD} gets the start-up events (registration, setup, packets,
 * capabilities), posted once by the mod initializer; {@link com.jaymostinkering.neo.common.NeoForge#EVENT_BUS} gets the
 * game events, posted from Fabric callbacks and mixins. Listeners name the event class they want; a listener for a
 * class also hears its subclasses.
 */
public final class IEventBus {
  /** The start-up bus of this mod */
  public static final IEventBus MOD = new IEventBus("mod");

  private record Listener(Class<?> type, EventPriority priority, boolean receiveCanceled, Consumer<Object> consumer, long order) {}

  private final String name;
  private final List<Listener> listeners = new CopyOnWriteArrayList<>();
  private final Map<Class<?>, List<Listener>> byType = new ConcurrentHashMap<>();
  private final List<Runnable> afterRegistration = new ArrayList<>();
  private long nextOrder;

  public IEventBus(String name) {
    this.name = name;
  }

  /** Listens for an event of the given class */
  public <T> void addListener(Class<T> type, Consumer<? super T> listener) {
    addListener(EventPriority.NORMAL, false, type, listener);
  }

  /** Listens for an event of the given class at a priority */
  public <T> void addListener(EventPriority priority, Class<T> type, Consumer<? super T> listener) {
    addListener(priority, false, type, listener);
  }

  /** Listens for an event of the given class at a priority, optionally hearing it after it was cancelled */
  @SuppressWarnings("unchecked")
  public synchronized <T> void addListener(EventPriority priority, boolean receiveCanceled, Class<T> type, Consumer<? super T> listener) {
    listeners.add(new Listener(type, priority, receiveCanceled, (Consumer<Object>) listener, nextOrder++));
    byType.clear();
  }

  /** Runs a job once registration is done */
  public void addListener(Runnable job) {
    afterRegistration.add(job);
  }

  /** Runs a job once registration is done, with a value */
  public <T> void addListener(Consumer<T> job, T value) {
    afterRegistration.add(() -> job.accept(value));
  }

  /** Runs the jobs added with {@link #addListener(Runnable)} */
  public void runAfterRegistration() {
    List<Runnable> jobs = List.copyOf(afterRegistration);
    afterRegistration.clear();
    jobs.forEach(Runnable::run);
  }

  /** Adds every static method marked {@link SubscribeEvent} in the class that takes one event */
  @SuppressWarnings("unchecked")
  public void register(Class<?> holder) {
    for (Method method : holder.getDeclaredMethods()) {
      SubscribeEvent subscribe = method.getAnnotation(SubscribeEvent.class);
      if (subscribe == null || !Modifier.isStatic(method.getModifiers()) || method.getParameterCount() != 1) {
        continue;
      }
      method.setAccessible(true);
      Class<Object> type = (Class<Object>) method.getParameterTypes()[0];
      addListener(subscribe.priority(), subscribe.receiveCanceled(), type, event -> {
        try {
          method.invoke(null, event);
        } catch (ReflectiveOperationException e) {
          throw new RuntimeException("Failed to run listener " + method, e);
        }
      });
    }
  }

  /** Adds every instance method marked {@link SubscribeEvent} on the object (and its superclasses) that takes one event */
  @SuppressWarnings("unchecked")
  public void register(Object instance) {
    if (instance instanceof Class<?> holder) {
      register(holder);
      return;
    }
    for (Class<?> type = instance.getClass(); type != null && type != Object.class; type = type.getSuperclass()) {
      for (Method method : type.getDeclaredMethods()) {
        SubscribeEvent subscribe = method.getAnnotation(SubscribeEvent.class);
        if (subscribe == null || Modifier.isStatic(method.getModifiers()) || method.getParameterCount() != 1) {
          continue;
        }
        method.setAccessible(true);
        Class<Object> eventType = (Class<Object>) method.getParameterTypes()[0];
        addListener(subscribe.priority(), subscribe.receiveCanceled(), eventType, event -> {
          try {
            method.invoke(instance, event);
          } catch (ReflectiveOperationException e) {
            throw new RuntimeException("Failed to run listener " + method, e);
          }
        });
      }
    }
  }

  /** Sends the event to its listeners; returns it */
  public <T> T post(T event) {
    List<Listener> forType = byType.computeIfAbsent(event.getClass(), this::listenersFor);
    for (Listener listener : forType) {
      if (!listener.receiveCanceled && event instanceof ICancellableEvent cancellable && cancellable.isCanceled()) {
        continue;
      }
      listener.consumer.accept(event);
    }
    return event;
  }

  /** Whether anything listens for this class of event */
  public boolean hasListeners(Class<?> type) {
    return !byType.computeIfAbsent(type, this::listenersFor).isEmpty();
  }

  private List<Listener> listenersFor(Class<?> type) {
    return listeners.stream()
      .filter(listener -> listener.type.isAssignableFrom(type))
      .sorted(Comparator.comparing(Listener::priority).thenComparingLong(Listener::order))
      .toList();
  }

  @Override
  public String toString() {
    return "IEventBus[" + name + "]";
  }
}

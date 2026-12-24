package com.jaymoskitchen.client.snow;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;

public final class FlashbackCompat {
    private static final MethodHandle IN_REPLAY = FlashbackCompat.find();

    private FlashbackCompat() {
    }

    private static MethodHandle find() {
        try {
            Class<?> c = Class.forName("com.moulberry.flashback.Flashback");
            return MethodHandles.publicLookup().findStatic(c, "isInReplay", MethodType.methodType(Boolean.TYPE));
        }
        catch (Throwable t) {
            return null;
        }
    }

    public static boolean inReplay() {
        if (IN_REPLAY == null) {
            return false;
        }
        try {
            return (boolean)IN_REPLAY.invokeExact();
        }
        catch (Throwable t) {
            return false;
        }
    }
}


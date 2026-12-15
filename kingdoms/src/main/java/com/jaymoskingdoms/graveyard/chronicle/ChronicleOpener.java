// From The Graveyard by finallion (GPL-3.0; github.com/finallion/The_Graveyard, commit cfb1cc2), folded into Jaymo's
// Kingdoms (GPL-3.0). Licence: kingdoms/src/main/resources/licenses/the-graveyard/.
package com.jaymoskingdoms.graveyard.chronicle;

import java.util.function.Consumer;

public final class ChronicleOpener {
    private static Consumer<String> opener = page -> {};

    private ChronicleOpener() {}

    public static void install(Consumer<String> consumer) {
        opener = consumer;
    }

    public static void open(String page) {
        opener.accept(page);
    }
}

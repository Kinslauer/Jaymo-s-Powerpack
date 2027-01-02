# A helmet on the ground no longer closes the game

Since hats and helmets came off heads (#4662), a helmet lying in view closed the game of whoever saw it: it's drawn on an unseen body, and the hurt poses took that body's owner for a living thing when it was the helmet. Anybody who went back in beside one was thrown out again. The hurt poses leave it alone now (`HitReactionsClient`).

Shown in the test game: the old build closes on entering a world where one lies; the new one goes in and plays on before an iron, a golden and a turtle helmet (the scene `helmet-on-the-ground`).
